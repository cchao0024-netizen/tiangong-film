# 天工影视在线资料服务部署

本目录提供 Cloudflare Worker 元数据代理。它的目的只是把 TMDB 凭据保存在服务端，让 Android 用户不必各自申请或填写 API Key；它不会提供视频流，也不会绕过任何付费或访问控制。

## 一次性部署（维护者操作）

注意：仓库中的 Worker 文件名为 `backend/cloudflare-worker.js`，不要按旧版示例寻找 `worker.js`。

1. 在 Cloudflare 创建一个 Worker，名称例如 `tiangong-film-metadata`。
2. 将 `backend/cloudflare-worker.js` 全部内容粘贴到 Worker 编辑器并部署。
3. 在 Worker 的 Settings → Variables and Secrets 中新增 **Secret**：
   - 名称：`TMDB_READ_TOKEN`
   - 值：TMDB 账户生成的 API Read Access Token（不要放进 Android、GitHub 源码或公开变量）。
4. 重新部署 Worker。
5. 打开 `https://<你的-worker 域名>/health`，确认返回 `ok:true` 和 `credentialConfigured:true`。

## API

- `GET /health`：健康状态。
- `GET /v1/search/movie?q=关键词&page=1`：电影资料搜索。只返回 TMDB 明确标记为 adult 的电影，并排除 TMDB 动画类型（genre 16）。
- `GET /v1/movie/<id>`：影片详情和地区发行分级。

## 安全与限制

- Worker 只代理 TMDB 元数据，不返回可播放视频地址。
- TMDB 标记 adult 不等于“露骨色情影片目录”，也不能证明某影片含有何种内容。
- 成人标记和类型信息取决于上游资料完整度；不得据此宣称覆盖全部影片。
- 示例使用宽松 CORS 以便 Android 客户端调用。若同时部署 Web 前端，应将其收紧为实际域名。
- 上线前应在 Cloudflare 配置用量/速率限制与监控。不要将 TMDB token 作为查询参数传给客户端。
- Android 客户端已改为通过 `METADATA_BASE_URL` 调用 Worker；只有在构建时配置该地址，APK 才能使用在线搜索。


## GitHub Actions 部署（可选）

仓库新增手动工作流 `.github/workflows/deploy-metadata-worker.yml`。在 GitHub 仓库 Settings → Secrets and variables → Actions 添加：

- `CF_API_TOKEN`：具有 Workers Scripts 编辑权限，以及读取 Workers 子域名所需读取权限的 Cloudflare API Token。
- `CF_ACCOUNT_ID`：Cloudflare Account ID。
- `TMDB_READ_TOKEN`：TMDB API Read Access Token。

然后在 Actions 中运行 **Deploy TianGong Film metadata Worker**。工作流会部署 Worker 并把 TMDB token 写入 Cloudflare Worker Secret，不会写入仓库文件或日志。

部署成功后，Cloudflare 会显示 Worker URL，例如 `https://tiangong-film-metadata.<你的账号子域>.workers.dev`。把这个完整 URL 保存为 GitHub Actions Secret：`METADATA_BASE_URL`，再运行 Android build 工作流，APK 才会将搜索请求发往自己的后台。

如果尚未设置 `METADATA_BASE_URL`，APK 仍可播放本地视频和导入的授权播放列表，但在线资料搜索会显示“在线资料服务尚未部署”。
## 部署成功后的自动验证与客户端接通

更新后的部署工作流会在部署前通过 Cloudflare API 读取账户的 `workers.dev` 子域名，并自动拼出 Worker 地址；部署完成后：

1. 使用账户子域名自动生成 `https://tiangong-film-metadata.<subdomain>.workers.dev` 地址。
2. 将 `TMDB_READ_TOKEN` 写入 Worker Secret。
3. 请求 Worker 的 `/health`，要求同时返回 `ok: true` 和 `credentialConfigured: true`。
4. 将 `METADATA_BASE_URL` 地址写入该次 GitHub Actions 运行的 Summary。

复制 Summary 中的 `METADATA_BASE_URL` 完整地址，进入仓库 Settings → Secrets and variables → Actions → New repository secret，名称填写 `METADATA_BASE_URL`，值填写该地址。然后重新运行 Android 工作流。Android 工作流会在打包前再次请求 `/health`；只有服务真实可用且密钥已配置，才会把交付包标记为在线资料服务已接通。

如果 GitHub Actions 尚未配置 `CF_API_TOKEN`、`CF_ACCOUNT_ID`、`TMDB_READ_TOKEN`，部署任务会在凭据检查步骤停止，不会生成虚假的线上服务地址。