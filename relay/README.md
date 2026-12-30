# LearnAssist 内置公网中继（la-relay）

电脑端「掌上服务」开启后，桌面应用会主动通过 WSS 连接到线上中继（`wss://111.228.17.185:8443/relay/agent`），
获得一个临时公网地址 `https://111.228.17.185:8443/relay/<sessionId>/<secret>`；
手机 App 扫二维码后，所有 API 请求经该地址（Nginx → la-relay → WebSocket）转发到电脑本地后端 `127.0.0.1:19090`。
不依赖 Cloudflare Quick Tunnel / frp / ngrok，也不需要在家庭宽带上做端口映射。

## 部署位置（线上 111.228.17.185）

```text
/www/app/learnassist/relay/                    # 源码 + node_modules（server.js、ws）
/www/server/panel/vhost/nginx/extension/learnassist/relay.conf   # nginx location /relay/
容器 la-relay（node:22-alpine，127.0.0.1:19443，restart unless-stopped，memory 256m）
```

服务端环境变量：

| 变量 | 默认 | 说明 |
|---|---|---|
| `RELAY_PORT` | `19443` | 容器内监听端口（仅在 127.0.0.1 暴露给 nginx） |
| `RELAY_HOST` | `0.0.0.0` | 容器内监听地址 |
| `RELAY_PUBLIC_BASE` | `https://111.228.17.185:8443` | 生成二维码/公网地址使用的对外基址 |
| `RELAY_MAX_BODY_MB` | `100` | 单次请求体上限（与后端 multipart 100MB 对齐） |
| `RELAY_MAX_SESSIONS` | `100` | 最大并发电脑会话数 |
| `RELAY_SESSION_TTL_MS` | `120000` | 电脑断线后保留会话等待重连的时间 |

## 运行与部署命令

```bash
# 在服务器上启动（镜像 node:22-alpine 已存在）
docker rm -f la-relay 2>/dev/null || true
docker run -d --name la-relay --restart unless-stopped --memory=256m \
  -p 127.0.0.1:19443:19443 \
  -e RELAY_PUBLIC_BASE=https://111.228.17.185:8443 \
  -v /www/app/learnassist/relay:/app:ro -w /app \
  node:22-alpine node server.js

# nginx 片段（/www/server/panel/vhost/nginx/extension/learnassist/relay.conf）
location /relay/ {
    proxy_pass http://127.0.0.1:19443;
    proxy_http_version 1.1;
    proxy_set_header Upgrade $http_upgrade;
    proxy_set_header Connection "upgrade";
    proxy_set_header Host $host;
    proxy_set_header X-Real-IP $remote_addr;
    proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
    proxy_set_header X-Forwarded-Proto $scheme;
    proxy_buffering off;
    proxy_request_buffering off;
    proxy_read_timeout 3600s;
    proxy_send_timeout 3600s;
    proxy_connect_timeout 10s;
}
# 校验并重载
/www/server/nginx/sbin/nginx -t && /www/server/nginx/sbin/nginx -s reload
```

## 协议

- **电脑 → 中继（WSS）** 路径 `/relay/agent`：
  - 电脑发送 `{"type":"register","resume":{"sessionId":"...","secret":"..."}}`（首次无 resume），中继返回 `{"type":"registered","sessionId","secret","publicUrl"}`；
  - 中继下发 `request`（方法/路径/请求头）→ `requestChunk`（base64 分块）→ `requestEnd`；电脑回传 `responseStart` / `responseChunk` / `responseEnd` / `responseError`；客户端断开时下发 `abort`；
  - 断线后电脑使用同一 sessionId/secret 恢复，120 秒未恢复则会话过期。
- **手机 → 中继（HTTPS）** 路径 `/relay/<sessionId>/<secret>/...`：
  - 校验 session + secret；转发到电脑端本地后端，自动处理 CORS（允许 `http://localhost` / `https://localhost` 等 Capacitor 来源的预检）；
  - 支持分块请求/响应（multipart 上传、CSV 导出、SSE 流式），只转发必需请求头，不转发/记录 token 与请求体。

## 安全模型

- 中继不保存业务数据，不记录请求体与 token；
- 公网地址包含随机会话 secret；二维码另含 6 位一次性配对码（5 分钟有效、单次使用）；
- 电脑端转发请求到本地后端时会附带 `X-Forwarded-For: relay`：后端看到的是回环连接 + 转发头，会将其按**非本机请求**处理——未配对请求无法调用业务接口，`/api/lan/` 管理接口与 `/api/auth/local-login` 对经中继的请求都会被拒绝；
- 未注册的 session / 过期 / 电脑离线时返回 502；服务端限制会话数与请求体体积。

## 验证记录（2026-12-30）

- 线上容器与 nginx：`la-relay` Up；`https://111.228.17.185:8443/relay/ping` 返回中继 JSON 404（说明已路由到中继）。
- 本机与线上端到端（桌面开发者版 + 打包版）：开启掌上服务 → 中继自动就绪 → 二维码默认使用公网中继地址；经中继实测 CORS 预检、`/api/health`、未配对 `/api/courses` 403、配对成功、设备令牌访问业务接口 200、管理接口/本地免登录被拒（20003）、multipart 上传→解析 READY→删除、CSV 导出、SSE `text/event-stream` 均通过；关闭掌上服务后中继返回 502。
- 雷电模拟器 9（Android 9 / WebView 91）：调试版扫码选中「公网中继二维码」→ 自动配对 → `la-server-url` 为 `https://111.228.17.185:8443/relay/...` → 进入电脑工作台；电脑端设备列表显示 `Android 手机 / ip=relay`。
