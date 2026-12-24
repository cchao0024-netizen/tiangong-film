import test from "node:test";
import assert from "node:assert/strict";
import worker from "../cloudflare-worker.js";

function request(path, method = "GET") {
  return new Request("https://gateway.test" + path, { method });
}

test("health reports missing credential without exposing a secret", async () => {
  const response = await worker.fetch(request("/health"), {});
  assert.equal(response.status, 200);
  const body = await response.json();
  assert.equal(body.ok, true);
  assert.equal(body.credentialConfigured, false);
  assert.equal(JSON.stringify(body).includes("TOKEN"), false);
});

test("search rejects blank query", async () => {
  const response = await worker.fetch(request("/v1/search/movie?q=%20"), { TMDB_READ_TOKEN: "test-token" });
  assert.equal(response.status, 400);
});

test("search only returns adult-tagged non-animation movie results", async () => {
  const originalFetch = globalThis.fetch;
  globalThis.fetch = async (url, options) => {
    assert.match(String(url), /search\/movie/);
    assert.match(options.headers.Authorization, /^Bearer /);
    return Response.json({ page: 1, total_pages: 4, results: [
      { id: 1, adult: true, genre_ids: [18] },
      { id: 2, adult: false, genre_ids: [18] },
      { id: 3, adult: true, genre_ids: [16] }
    ] });
  };
  try {
    const response = await worker.fetch(request("/v1/search/movie?q=test&page=1"), { TMDB_READ_TOKEN: "test-token" });
    assert.equal(response.status, 200);
    const body = await response.json();
    assert.deepEqual(body.results.map(x => x.id), [1]);
    assert.equal(body.total_pages, 4);
  } finally {
    globalThis.fetch = originalFetch;
  }
});

test("details route proxies release date metadata", async () => {
  const originalFetch = globalThis.fetch;
  globalThis.fetch = async (url) => {
    assert.match(String(url), /movie\/123/);
    return Response.json({ id: 123, adult: true, genres: [{ id: 18 }], release_dates: { results: [] } });
  };
  try {
    const response = await worker.fetch(request("/v1/movie/123"), { TMDB_READ_TOKEN: "test-token" });
    assert.equal(response.status, 200);
    assert.equal((await response.json()).id, 123);
  } finally {
    globalThis.fetch = originalFetch;
  }
});

test("unknown route and unsupported method are rejected", async () => {
  assert.equal((await worker.fetch(request("/missing"), { TMDB_READ_TOKEN: "x" })).status, 404);
  assert.equal((await worker.fetch(request("/health", "POST"), {})).status, 405);
});

test("upstream network failure returns a controlled 502 without cache", async () => {
  const originalFetch = globalThis.fetch;
  globalThis.fetch = async () => { throw new Error("socket details must not leak"); };
  try {
    const response = await worker.fetch(request("/v1/search/movie?q=test"), { TMDB_READ_TOKEN: "test-token" });
    assert.equal(response.status, 502);
    assert.equal(response.headers.get("cache-control"), "no-store");
    const body = await response.json();
    assert.equal(body.error, "metadata_upstream_unavailable");
    assert.equal(JSON.stringify(body).includes("socket details"), false);
  } finally {
    globalThis.fetch = originalFetch;
  }
});

test("upstream rate limit is surfaced as 429 and not cached", async () => {
  const originalFetch = globalThis.fetch;
  globalThis.fetch = async () => new Response("rate limited", { status: 429 });
  try {
    const response = await worker.fetch(request("/v1/search/movie?q=test"), { TMDB_READ_TOKEN: "test-token" });
    assert.equal(response.status, 429);
    assert.equal(response.headers.get("cache-control"), "no-store");
  } finally {
    globalThis.fetch = originalFetch;
  }
});

test("detail upstream network failure returns controlled 502", async () => { const originalFetch=globalThis.fetch; globalThis.fetch=async()=>{ throw new Error("private network detail"); }; try { const response=await worker.fetch(request("/v1/movie/123"),{TMDB_READ_TOKEN:"test-token"}); assert.equal(response.status,502); assert.equal((await response.json()).error,"metadata_upstream_unavailable"); } finally { globalThis.fetch=originalFetch; } });
test("invalid upstream JSON is rejected without leaking body", async () => {
  const originalFetch = globalThis.fetch;
  globalThis.fetch = async () => new Response("not-json-secret", { status: 200 });
  try {
    const response = await worker.fetch(request("/v1/search/movie?q=test"), { TMDB_READ_TOKEN: "test-token" });
    assert.equal(response.status, 502);
    assert.equal((await response.json()).error, "invalid_upstream_response");
  } finally { globalThis.fetch = originalFetch; }
});

test("upstream authorization failure is normalized and not cached", async () => {
  const originalFetch = globalThis.fetch;
  globalThis.fetch = async () => new Response("private token diagnostic", { status: 401 });
  try {
    const response = await worker.fetch(request("/v1/search/movie?q=test"), { TMDB_READ_TOKEN: "test-token" });
    assert.equal(response.status, 502);
    assert.equal(response.headers.get("cache-control"), "no-store");
    const body = await response.json();
    assert.equal(body.error, "metadata_upstream_error");
    assert.equal(JSON.stringify(body).includes("private token"), false);
  } finally { globalThis.fetch = originalFetch; }
});

test("details rejects non-adult or animation entries", async () => {
  const originalFetch = globalThis.fetch;
  globalThis.fetch = async () => Response.json({ id: 456, adult: false, genres: [{ id: 18 }] });
  try {
    const response = await worker.fetch(request("/v1/movie/456"), { TMDB_READ_TOKEN: "test-token" });
    assert.equal(response.status, 404);
    assert.equal((await response.json()).error, "movie_not_in_adult_catalog");
  } finally { globalThis.fetch = originalFetch; }
});

test("details rejects animation entries even when adult flag is true", async () => {
  const originalFetch = globalThis.fetch;
  globalThis.fetch = async () => Response.json({ id: 457, adult: true, genres: [{ id: 16 }] });
  try {
    const response = await worker.fetch(request("/v1/movie/457"), { TMDB_READ_TOKEN: "test-token" });
    assert.equal(response.status, 404);
  } finally { globalThis.fetch = originalFetch; }
});

test("search rejects malformed results payload instead of returning empty list", async () => {
  const originalFetch = globalThis.fetch;
  globalThis.fetch = async () => Response.json({ page: 1, results: {} });
  try {
    const response = await worker.fetch(request("/v1/search/movie?q=test"), { TMDB_READ_TOKEN: "test-token" });
    assert.equal(response.status, 502);
    assert.equal(response.headers.get("cache-control"), "no-store");
    assert.equal((await response.json()).error, "invalid_upstream_response");
  } finally { globalThis.fetch = originalFetch; }
});

test("search responses are cached at the edge and preserve upstream total_results", async () => {
  const originalFetch = globalThis.fetch;
  const originalCaches = globalThis.caches;
  const store = new Map();
  let upstreamCalls = 0;
  globalThis.caches = { default: {
    async match(key) { const value = store.get(key.url); return value ? value.clone() : undefined; },
    async put(key, value) { store.set(key.url, value.clone()); }
  }};
  globalThis.fetch = async () => {
    upstreamCalls++;
    return Response.json({ page: 1, total_pages: 9, total_results: 321, results: [
      { id: 9, adult: true, genre_ids: [18] }
    ] });
  };
  try {
    const first = await worker.fetch(request("/v1/search/movie?q=Cache%20Test"), { TMDB_READ_TOKEN: "test-token" });
    const second = await worker.fetch(request("/v1/search/movie?q=%20cache%20test%20"), { TMDB_READ_TOKEN: "test-token" });
    assert.equal(first.status, 200);
    assert.equal(second.status, 200);
    assert.equal(upstreamCalls, 1);
    assert.equal(first.headers.get("cache-control"), "public, max-age=300, s-maxage=300");
    assert.equal((await second.json()).total_results, 321);
  } finally {
    globalThis.fetch = originalFetch;
    if (originalCaches === undefined) delete globalThis.caches;
    else globalThis.caches = originalCaches;
  }
});

test("movie detail responses are cached at the edge", async () => {
  const originalFetch = globalThis.fetch;
  const originalCaches = globalThis.caches;
  const store = new Map();
  let upstreamCalls = 0;
  globalThis.caches = { default: {
    async match(key) { const value = store.get(key.url); return value ? value.clone() : undefined; },
    async put(key, value) { store.set(key.url, value.clone()); }
  }};
  globalThis.fetch = async () => {
    upstreamCalls++;
    return Response.json({ id: 123, adult: true, genres: [{ id: 18 }], release_dates: { results: [] } });
  };
  try {
    const first = await worker.fetch(request("/v1/movie/123"), { TMDB_READ_TOKEN: "test-token" });
    const second = await worker.fetch(request("/v1/movie/123"), { TMDB_READ_TOKEN: "test-token" });
    assert.equal(first.status, 200);
    assert.equal(second.status, 200);
    assert.equal(upstreamCalls, 1);
    assert.equal(second.headers.get("cache-control"), "public, max-age=300, s-maxage=300");
    assert.equal((await second.json()).id, 123);
  } finally {
    globalThis.fetch = originalFetch;
    if (originalCaches === undefined) delete globalThis.caches;
    else globalThis.caches = originalCaches;
  }
});
