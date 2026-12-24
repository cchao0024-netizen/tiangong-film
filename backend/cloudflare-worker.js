/**
 * TianGong Film metadata gateway (Cloudflare Workers)
 *
 * Configure secret TMDB_READ_TOKEN in the Worker environment.
 * The token stays server-side; Android clients never receive it.
 *
 * Routes:
 *   GET /health
 *   GET /v1/search/movie?q=<query>&page=1
 *   GET /v1/movie/<tmdb-id>
 */
const JSON_HEADERS = {
  "content-type": "application/json; charset=utf-8",
  "access-control-allow-origin": "*",
  "access-control-allow-methods": "GET, OPTIONS",
  "access-control-allow-headers": "Content-Type",
  "cache-control": "public, max-age=60"
};

function json(data, status = 200, headers = {}) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { ...JSON_HEADERS, ...headers }
  });
}

async function readEdgeCache(key) {
  try { return await caches.default.match(key); } catch { return undefined; }
}

async function writeEdgeCache(key, response) {
  if (response.ok) {
    try { await caches.default.put(key, response.clone()); } catch { /* Cache API may be unavailable in local tests. */ }
  }
  return response;
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: JSON_HEADERS });
    }
    if (request.method !== "GET") return json({ error: "method_not_allowed" }, 405);
    if (url.pathname === "/health") {
      return json({ ok: true, service: "tiangong-film-metadata", credentialConfigured: Boolean(env.TMDB_READ_TOKEN) });
    }
    if (!env.TMDB_READ_TOKEN) return json({ error: "metadata_service_not_configured" }, 503);
    if (url.pathname === "/v1/search/movie") {
      const query = (url.searchParams.get("q") || "").trim().replace(/\s+/g, " ");
      const normalizedQuery = query.toLowerCase();
      const page = Math.max(1, Math.min(500, Number.parseInt(url.searchParams.get("page") || "1", 10) || 1));
      if (query.length < 1 || query.length > 120) return json({ error: "invalid_query", message: "q must be 1-120 characters" }, 400);
      const cacheUrl = new URL(url.origin + url.pathname);
      cacheUrl.searchParams.set("q", normalizedQuery);
      cacheUrl.searchParams.set("page", String(page));
      const cacheKey = new Request(cacheUrl.toString(), { method: "GET" });
      const cached = await readEdgeCache(cacheKey);
      if (cached) return cached;
      const target = new URL("https://api.themoviedb.org/3/search/movie");
      target.search = new URLSearchParams({ query, include_adult: "true", language: "zh-CN", page: String(page) });
      let upstream;
      try {
        upstream = await fetch(target, { headers: { Authorization: `Bearer ${env.TMDB_READ_TOKEN}`, Accept: "application/json" }, signal: AbortSignal.timeout(12000) });
      } catch {
        return json({ error: "metadata_upstream_unavailable" }, 502, { "cache-control": "no-store" });
      }
      const body = await upstream.text();
      if (!upstream.ok) return json({ error: "metadata_upstream_error", upstreamStatus: upstream.status }, upstream.status === 429 ? 429 : 502, { "cache-control": "no-store" });
      let payload;
      try { payload = JSON.parse(body); } catch { return json({ error: "invalid_upstream_response" }, 502, { "cache-control": "no-store" }); }
      if (!payload || !Array.isArray(payload.results)) return json({ error: "invalid_upstream_response" }, 502, { "cache-control": "no-store" });
      const results = payload.results.filter(item =>
        item && item.adult === true && Array.isArray(item.genre_ids) && !item.genre_ids.includes(16)
      );
      return writeEdgeCache(cacheKey, json({ page: payload.page || page, total_pages: payload.total_pages || 1, total_results: payload.total_results ?? results.length, results }, 200, { "cache-control": "public, max-age=300, s-maxage=300" }));
    }
    const match = url.pathname.match(/^\/v1\/movie\/(\d+)$/);
    if (match) {
      const cacheKey = new Request(url.toString(), { method: "GET" });
      const cached = await readEdgeCache(cacheKey);
      if (cached) return cached;
      const target = new URL(`https://api.themoviedb.org/3/movie/${match[1]}`);
      target.search = new URLSearchParams({ language: "zh-CN", append_to_response: "release_dates" });
      let upstream;
      try {
        upstream = await fetch(target, { headers: { Authorization: `Bearer ${env.TMDB_READ_TOKEN}`, Accept: "application/json" }, signal: AbortSignal.timeout(12000) });
      } catch {
        return json({ error: "metadata_upstream_unavailable" }, 502, { "cache-control": "no-store" });
      }
      const body = await upstream.text();
      if (!upstream.ok) return json({ error: "metadata_upstream_error", upstreamStatus: upstream.status }, upstream.status === 429 ? 429 : 502, { "cache-control": "no-store" });
      let movie;
      try { movie = JSON.parse(body); } catch { return json({ error: "invalid_upstream_response" }, 502, { "cache-control": "no-store" }); }
      if (!movie || movie.adult !== true || (movie.genres || []).some(genre => genre && genre.id === 16)) {
        return json({ error: "movie_not_in_adult_catalog" }, 404, { "cache-control": "no-store" });
      }
      return writeEdgeCache(cacheKey, json(movie, 200, { "cache-control": "public, max-age=300, s-maxage=300" }));
    }
    return json({ error: "not_found" }, 404);
  }
};
