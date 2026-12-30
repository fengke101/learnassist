# 问渠智学桌面版（LearnAssist Desktop）

Windows x64 桌面封装：**Electron 外壳 + 内置 Java 后端 + 内置 JRE 17 + 便携 PostgreSQL 16（pgvector 1.0.0、pg_trgm 1.6）+ 本地模型**。

与现有在线/Docker 单机版共用同一套前后端代码。桌面模式以 `prod,single` 启动：自动生成本地免登录会话，本地模型由 `/models/**` 提供，全部数据保存在用户目录，不依赖 Docker。

## 启动流程

```text
Electron 主进程
  ├─ 单实例锁；数据目录、端口选择（仅 127.0.0.1）
  ├─ 首次启动：initdb → 创建 learnassist 数据库
  ├─ 启动便携 PostgreSQL（随机回环端口）
  ├─ 启动 jlink JRE：java -jar runtime/learnassist.jar --server.port=19090
  │     SPRING_PROFILES_ACTIVE=prod,single
  │     DB_HOST / DB_PORT / DB_NAME / DB_USER / DB_PASSWORD
  │     LEARNASSIST_STORAGE_ROOT / LEARNASSIST_LOCAL_MODELS_DIR
  └─ 轮询 GET /api/health → 加载 http://127.0.0.1:19090/
```

- 数据目录默认 `%APPDATA%\LearnAssist`（可用环境变量 `LA_DESKTOP_DATA_DIR` 覆盖，便于测试）：
  - `pgdata/` PostgreSQL 数据
  - `data/uploads/` 上传资料；`data/models/` 本地模型（首次从 `runtime/models` 复制）
  - `config/db.json` 自动生成的数据库密码（仅本机回环使用）
  - `logs/`：`desktop.log`、`backend.log`、`postgres.log`、`initdb.log` 等
- 端口：HTTP 从 19090 起选择空闲端口（通常即 19090）；PostgreSQL 使用随机空闲端口；均只监听 `127.0.0.1`。
- 页面、API 与模型同源，前端 `VITE_API_BASE` 保持空；复用单机免登录 `/api/auth/local-login`。

## 目录

```text
desktop/
  src/            Electron 主进程（main.js）、进程编排（runtime.js）、preload.js、logger.js
  renderer/       启动页（startup.html/css/js）
  scripts/        prepare-runtime.mjs（生成运行时）、after-pack.cjs（写入 exe 图标/版本）、smoke-runtime.cjs
  assets/         托盘图标（icon-192.png）
  build/          icon.ico、打包图标资源
  vendor/         运行时下载物（gitignore）：zp.jar、vector-pg16.zip
  runtime/        生成的运行时（gitignore）：jre/、pgsql/、models/、learnassist.jar、manifest.json
  release/        打包产物（gitignore）：win-unpacked/、LearnAssist-Setup-1.0.0-x64.exe
```

## 构建前置

- Node.js 20+ 与 npm
- JDK 17（需要 `jlink`，例如 `D:/java/java17`）
- Python 3（脚本用它解压 PostgreSQL 的 `.txz` 与 pgvector 的 zip）
- `cd desktop && npm ci`（Electron 33.4.11、electron-builder 24.13.3）

### 1. 构建后端 jar 与本地模型

```bash
cd learnassist/frontend && npm ci && npm run build
cd ../backend && mvn -DskipTests package
```

前端 `dist` 由 `backend/pom.xml` 在 process-resources 阶段复制进 jar 的 `classpath:/static/`。本地模型（`Xenova/all-MiniLM-L6-v2` 与 `Xenova/whisper-tiny`，约 64MB）位于 `backend/data/models`；首次缺少时在 `learnassist/` 下运行 `bash scripts/fetch-models.sh` 准备（脚本从 hf-mirror 下载权重，并把 onnxruntime/tesseract 运行文件复制到 `frontend/public/`）。

### 2. 准备 vendor（体积较大，不入 git）

```bash
cd learnassist/desktop && mkdir -p vendor
# PostgreSQL 16.16 Windows x64（zonky embedded-postgres-binaries，内含 pg_trgm）
curl -sS -o vendor/zp.jar https://maven.aliyun.com/repository/public/io/zonky/test/postgres/embedded-postgres-binaries-windows-amd64/16.16.0/embedded-postgres-binaries-windows-amd64-16.16.0.jar
# pgvector 1.0.0 for PG16（社区 Windows 预编译：andreiramani/pgvector_pgsql_windows）
curl -sSL -o vendor/vector-pg16.zip https://ghproxy.net/https://github.com/andreiramani/pgvector_pgsql_windows/releases/download/1.0.0/vector.v1.0.0-pg16.zip
```

本次使用的校验值：
- `vendor/zp.jar`：sha256 `f9244f7a47415f8b777b6113b59209033de598965340926d992a70dcf3f557ad`
- `vendor/vector-pg16.zip`：sha256 `aff04de77ead3b4b86be0f40e35f9dfefc1f0192bfd0802eea97cb43484bac1d`

> pgvector 的 Windows 二进制来自社区非官方预编译仓库（上游没有官方 Windows Release）。它提供 `lib/vector.dll` 与 `share/extension/vector*`；项目在 PostgreSQL 16 上验证 `CREATE EXTENSION vector` 成功（1.0.0）。

### 3. 生成运行时

```bash
npm run prepare:runtime -- --jdk "D:/java/java17"
```

生成 `desktop/runtime/`：`jre/`（jlink 约 54MB）、`pgsql/`（约 76MB）、`models/`（约 64MB）、`learnassist.jar`（约 250MB），合计约 444MB；`runtime/manifest.json` 记录来源、体积与哈希。可用 `--out`、`--jar`、`--models`、`--pg-jar`、`--vector-zip` 覆盖默认值。

### 4. 开发运行

```bash
npm start
```

首次启动会初始化数据库并执行 Flyway（20 个迁移），页面先显示启动页，健康检查通过后进入工作台。

在受限的自动化/服务会话中，Electron 可能因沙箱初始化失败而退出；此时可用：

```bash
npx electron . --no-sandbox
```

普通桌面用户双击不需要该参数。不启动窗口、仅验证进程编排：

```bash
node scripts/smoke-runtime.cjs <数据目录>
```

### 5. 打包

```bash
npm run dist:dir     # release/win-unpacked/（免安装目录）
npm run dist:nsis    # release/LearnAssist-Setup-1.0.0-x64.exe
```

说明：

- 应用代码（`src/`、`renderer/`、`assets/`、`package.json`）打进 `app.asar`；`runtime/` 通过 `extraResources` 复制到 `resources/runtime`。
- `build.win.signAndEditExecutable` 设为 `false`（避开受限环境解压 winCodeSign 失败）；图标与版本信息由 `scripts/after-pack.cjs` 在打包后调用 `rcedit` 写入（优先 `scripts/tools/rcedit-x64.exe`，其次 electron-builder 缓存中的 `winCodeSign/*/rcedit-x64.exe`）。
- 受限环境的 `electron-builder` 可能还需要把缓存和临时目录指向可写位置：

```bash
export ELECTRON_BUILDER_CACHE='E:/path/eb-cache'
export TEMP='E:/path/eb-tmp' TMP='E:/path/eb-tmp'
```

- 未配置代码签名；未签名安装包在 Windows 上可能触发 SmartScreen 提示。

## 桌面行为

- 单实例锁；关闭窗口缩到系统托盘；托盘和菜单提供“显示主界面 / 打开数据目录 / 打开日志目录 / 退出”。
- 退出顺序：停止 Java 后端 → `pg_ctl stop -m fast` → 退出。异常退出后会在下次启动清理残留的 `postmaster.pid` 并继续使用原有数据。
- 启动失败时停留在启动页，显示错误、数据与日志目录，可“重试 / 打开日志目录 / 退出”；失败时会清理已拉起的后端与数据库进程。
- 只对本地源放行媒体（录音/拍照）等权限；外部链接用系统浏览器打开；下载走保存对话框。
- 桌面模式不注册 PWA Service Worker（preload 暴露 `window.learnassistDesktop`，前端 `main.ts` 据此跳过注册），避免应用更新后旧缓存残留。
- 单机 profile 自动登录；仅监听 `127.0.0.1`；数据库密码首次启动随机生成并保存在 `config/db.json`。

## 掌上服务（手机扫码连接电脑）

入口：应用菜单「文件 → 掌上服务…」或系统托盘菜单「掌上服务…」。窗口显示：

- 一次性二维码 + 6 位配对码（5 分钟有效；一台设备配对后立即失效）；
- 连接地址下拉框：自动识别局域网 IPv4，优先物理 WLAN/以太网（默认路由地址优先），VMware/WSL/VPN 等虚拟网卡排在后面；
- 已连接设备列表（名称、IP、配对时间）与「断开」按钮；
- 「刷新二维码」「关闭服务」按钮；
- 「公网地址（可选）」输入框：如果已为电脑配置 Cloudflare Tunnel / frp / ngrok 等 HTTPS 隧道，填入后点击「用公网地址生成二维码」，手机在外网也能扫码连接（二维码内为公网 HTTPS 地址 + 配对码）。
- **内置公网中继（自动连接）**：开启掌上服务后桌面自动通过 WSS 连接 `wss://111.228.17.185:8443/relay/agent`；连接成功后地址下拉自动出现并默认选中「公网中继」，二维码使用 `https://111.228.17.185:8443/relay/<sessionId>/<secret>` 公网 HTTPS 地址（手机在任何网络都能扫码）；下拉可随时切回某个局域网地址。中继掉线自动回退局域网二维码，可点「重连公网中继」。

工作方式与安全：

- 内置后端提供 `/api/lan/status|start|refresh|stop|devices/{id}/revoke`（仅本机回环可调用）与 `/api/lan/pair`（校验配对码）。
- 手机与电脑在同一局域网时，App 扫码后调用 `POST /api/lan/pair` 换取设备令牌，后续 `/api/**` 请求携带 `la-token`。
- 掌上服务默认关闭。关闭时来自非回环地址的除 `/api/health` 外全部拒绝；开启后除 `/api/health`、`/api/lan/pair` 外必须携带已配对设备令牌。
- `/api/auth/local-login` 仅限本机回环；并强制检查代理/隧道头（`CF-Connecting-IP`、`X-Forwarded-For`、`X-Real-IP`、`Forwarded`），即使回环直连的请求带了转发头也按外部请求处理。
- 设备令牌使用 Sa-Token 会话，配对时把有效期延长到 7 天；关闭服务时全部注销；电脑退出应用或重启后状态清空，需要重新扫码。
- CORS 默认允许 `http://localhost`、`https://localhost`、`http://localhost:*`、`http://127.0.0.1:*`（App WebView 的 Origin）。线上部署需设置 `LEARNASSIST_CORS_ALLOWED_ORIGINS` 或配置 `learnassist.cors.allowed-origins` 为同样白名单。
- 手机通过掌上服务读写的是**电脑上的数据库**，与公网服务器数据彼此独立，不自动同步。

常见问题：

- 手机扫码连不上：确认同一 Wi-Fi（校园网可能开启 AP 隔离），或改让电脑/手机开热点；也可以在电脑窗口切换其它网卡地址后重新生成二维码。
- Windows 防火墙可能拦截 Java 入站：首次开启时在防火墙提示中允许「专用网络」，或在 Windows Defender 防火墙中为 Java 放行。
- 内置公网中继不可用（例如中继服务维护）时，仍可回退到局域网二维码，或把自己的 HTTPS 隧道地址填入「公网地址」作为备用。经中继的请求仍受一次性配对码、设备令牌与回环限制保护；中继本身不存储业务数据。


## 验证记录（2026-12-30，Windows 11 22631）

| 项目 | 结果 |
|---|---|
| `node scripts/smoke-runtime.cjs` | 首次 initdb → 创建 `learnassist` 库 → PostgreSQL 就绪 → Java 启动 → `/api/health` 200 → `POST /api/auth/local-login` 200 → 首页 HTML 返回 |
| 数据库结构 | pgvector 1.0.0、pg_trgm 1.6；public 表 36 张（业务 35 + flyway_schema_history）；HNSW 索引 `idx_embedding_hnsw`；20 个 Flyway 迁移成功 |
| Electron 开发模式（全新数据目录） | 启动日志阶段完整；窗口加载 `http://127.0.0.1:19090/`，标题“工作台 · 学习助手”；`window.learnassistDesktop` 可用；本地免登录落地；Service Worker 注册数为 0 |
| 业务冒烟 | `POST /api/data/export` 200（`learnassist.data/v1`）；`GET /api/stats/export?range=7d` 200（CSV）；上传 Markdown → `PARSING` → `READY`（1 chunk）；`/content` 含测试标记；全局搜索命中 `desktop-smoke.md`；删除成功 |
| 优雅退出 | 日志记录停止后端与 PostgreSQL；19090 端口关闭；`postmaster.pid` 清理；无残留 electron/java/postgres 进程 |
| 二次启动 | 复用已有 pgdata（不重新 initdb），约 11 秒就绪 |
| 打包版 `release/win-unpacked/LearnAssist.exe` | 首次启动、免登录、桌面桥、Service Worker 未注册、健康检查全部通过 |
| 崩溃恢复 | 模拟上次被强杀留下 `postmaster.pid` 后再次启动成功；关闭时正常清理 |
| NSIS 安装包 | `LearnAssist-Setup-1.0.0-x64.exe`（425,231,752 字节；SHA-256 `f3c25120525b3cdd9441b25af7b9a7c5413bd0a703317e34c4490271f689ddec`）生成；静默安装到临时目录后运行安装版，首次启动与优雅退出通过 |
| 打包体积 | runtime 约 444MB（jre 54 + pgsql 76 + models 64 + jar 250）；NSIS 安装包约 405MiB |
| 受限环境说明 | 本次自动化会话启动 Electron 需要 `--no-sandbox`（同一环境中 esbuild/NSIS 的临时目录与 winCodeSign 解压也受到写权限/符号链接特权限制）；这是执行环境限制，普通桌面双击预期无需该参数 |

### 2026-12-30 掌上服务与 Android 配套验证

- 后端掌上服务矩阵（PASS）：CORS 预检（`http://localhost`）、关闭时 LAN 访问被拒、回环本地免登录保持可用、配对码 6 位生成、错误配对码拒绝、配对成功并返回设备令牌、配对码单次使用、带设备令牌访问业务接口、LAN 调管理接口被拒、刷新二维码保留已连设备、第二台设备配对、按设备断开后旧令牌失效、另一台设备不受影响、关闭服务后全部设备令牌失效、回环请求带 `X-Forwarded-For: 127.0.0.1` 仍按外部处理。
- 桌面窗口（CDP，开发版 + 打包版）：开启/关闭、默认选中 `http://10.45.10.83:19090（WLAN）`、二维码 data URL 生成、模拟手机配对后设备列表出现、刷新二维码、断开设备、关闭服务，全部正常。截图：`E:\project\rcporject\_desktop_build\lan-window-on.png`、`lan-window-connected.png`。
- 桌面「公网地址」：填入测试地址 `https://demo.example.test` 后，地址下拉显示「公网通道」，二维码载荷为 `learnassist://pair?url=https%3A%2F%2Fdemo.example.test&code=...`。
- 前端运行时服务器切换：用 Electron 渲染页打开 `/mobile-connect`，手动输入 LAN 地址与配对码完成配对 → `la-server-url` 写入、`la-token` 写入、路由进入工作台、`GET /api/courses` 经 LAN 基址返回 200。
- 线上公网服务：通过 SSH 在 `/www/app/learnassist/docker-compose.yml` 为 `la-app` 增加 `LEARNASSIST_CORS_ALLOWED_ORIGINS`（原文件已备份为 `docker-compose.yml.bak.*`），重启后 `http://localhost` 与 `https://localhost` 的 OPTIONS 预检均返回 200 且回显 `Access-Control-Allow-Origin`，`GET /api/health` 200。
- Android：雷电模拟器 9（Android 9 / WebView 91）实测通过——debug/release 安装启动、手机端从登录页进入 `/mobile-connect`、手动地址+配对码连接电脑（设备列表出现 `Android 手机`）、从相册选二维码完成解码/配对、切换公网并用 `root/123456` 登录成功；修复了旧版 WebView 解析 `learnassist://pair` 自定义 scheme 的兼容问题；签名 release APK 与详细记录见 `README-ANDROID.md`。
- 内置公网中继已上线并验证（la-relay 容器 + nginx `/relay/`；本机、公网、模拟器扫码全链路通过）；剩余：实时相机扫码在实体机复测、跨服务器数据导入（保持不改业务逻辑约束）。


## 已知限制

- 仅提供 Windows x64 打包配置；macOS/Linux 需要另行验证。
- 未做自动更新与代码签名。
- 离线边界：应用、数据库、本地模型与检索都在本机；AI 对话仍需联网调用用户自己配置的模型 API（BYOK）。后端支持自定义 `baseUrl`，可填本机 OpenAI 兼容服务，但未纳入自动验证。
- 打包与 UI 自动化（CDP）验证脚本位于本次构建的临时目录，不随仓库提交；仓库保留 `scripts/smoke-runtime.cjs` 供日常验证。
