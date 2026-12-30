# LearnAssist · 学习助手

> AI 说的每句话都能点回原文；且在学生该自己思考的时候主动降低帮助强度。

## 是什么

面向大学生的学习助手。把课件、课堂录音、板书照片整理成**每个结论都能点回原文**的笔记；在你该自己思考时，AI 主动从"直接给答案"降为"给提示"或"反问引导"。

- **有依据**：每条要点带证据锚点，点击跳回 PDF 页码 / 录音时间点
- **有节制**：按学习状态分三级干预（L1 直答 / L2 提示 / L3 引导），并追踪"用了帮助后是否独立做对"
- **自带模型**：用户填自己的 API Key；语音/OCR/句向量都能切到浏览器端本地模型

## 功能一览（2026-12 更新）

- **文档库与阅读器**：PDF / PPTX / DOCX / DOC / Markdown / 文本 / 图片 OCR / 音频转写；解析出知识块与页码/毫秒锚点；概念标签；阅读器保真渲染（PDF 用 legacy 构建兼容旧手机内核、DOCX 手机重排）；按**课程 / 概念 / 类型 / 状态 / 关键词**真实筛选；上传可归入当前筛选课程。
- **学伴对话**：流式回答 + 引用回跳原文；**AI 回复按 Markdown 渲染（标题/加粗/列表/表格/代码/链接，表格气泡内横向滚动；用户消息保持纯文本）**；默认输出上限 4096 token，DeepSeek/思考模式自动预留 2048 隐藏推理头寸，`finish_reason=length` 时自动续写最多 2 轮（仍不全则明确提示，不静默半截）；帮助强度 L1 直答 / L2 提示 / L3 引导（规则链 + 手动）；提示词优化 → 回答计划 → 检索 → 工具循环 → 生成；对话内生成文件/总结/练习卷产物；对话页可选「模型 + 推理等级」。
- **模型配置**：一条「链接」= Base URL + API Key + 用途，可挂多个模型并设默认模型、标视觉模型；同 URL + Key 自动合并；编辑回填密钥（仅本人）；云端 ASR/OCR/EMBED 直接选用已配端点；支持视觉模型直接识图；连接测试与远程模型列表。
- **课程与复习**：课程 = **资料组 + 对话组 + 题库**；按课程筛选复习队列并显示来源资料；AI 按资料**动态出题**（单选/多选/判断/填空 + **简答/论述/算法** 共 7 种题型，可多选轮流出题、换一题保持题型）；同一课程多份资料时**按资料公平轮流抽块**（不会永远只出第一份资料）；客观题程序判分，主观题提交后由 **AI 对照参考答案与评分要点评分（0~100，≥60 视为答对）+ 评语**，并展示参考答案与评分要点；旧演示固定题取题时按资料重新生成替代。
- **出卷**：按课程资料生成整张试卷（单选/多选/判断/填空/简答/论述/算法 7 种题型），可上传或粘贴一份**参考试卷**参考其风格/难度/表述；试卷与参考答案与解析分开保存、查看与下载（`/papers`；试卷里的简答/论述/算法提供参考答案与评分要点，不自动判分）。
- **本地模型与离线**：Whisper / all-MiniLM / Tesseract 可在浏览器本地运行；PWA Service Worker；单机/在线两种模型投递方式。
- **移动端**：<768px 全站响应式（底部 8 格导航、44px 触控热区、底部模型选择面板、阅读器/对话/工作台/个人中心/帮助/文档/课程/复习/出卷适配），390/360 宽无横向溢出。

## 项目文档与在线演示

| 项 | 地址 |
|---|---|
| 在线演示 | https://111.228.17.185:8443 （演示账号 `root` / `123456`，仅演示数据） |
| 项目文档仓库（public） | https://github.com/fengke101/learnassist-docs |
| 项目文档（文档仓） | **`docs/00`–`06`**：项目总览与产品设计、系统架构与技术选型、核心机制与工作流程、功能汇总与页面设计、数据库设计、API 接口文档、开发部署与质量验收（https://github.com/fengke101/learnassist-docs ） |

## 目录结构

```
learnassist/
├── frontend/          Vue 3 + TypeScript + Vite（构建产物打进后端 jar）
├── backend/           Spring Boot 4 + Java 17 + Maven（含静态前端，单端口 9090）
├── scripts/           fetch-models.sh（拉本地模型权重）
├── desktop/           Windows 桌面版（Electron + 内置 JRE + 便携 PostgreSQL/pgvector，见 desktop/README.md）
├── relay/             内置公网中继（Node WebSocket 转发，见 relay/README.md）
├── README-ANDROID.md  Android App（Capacitor + 扫码连接电脑/公网切换，工程在 frontend/android）
├── Dockerfile         多阶段构建：node 编前端 → maven 打 jar → JRE 运行
├── docker-compose.yml 单机版：app + PostgreSQL(pgvector)
└── start.ps1          Windows 一键启动（docker compose up -d --build 后打开浏览器）
```

## 桌面版（Windows）

不需要 Docker / JDK / PostgreSQL：桌面安装包内置 JRE、便携 PostgreSQL 16（pgvector + pg_trgm）与已打包的前后端 jar，支持离线资料库与本地模型。构建与运行说明见 [desktop/README.md](desktop/README.md)。

## 单机一键启动（推荐）

只需要 **Docker Desktop**，不用装 JDK / Node / PostgreSQL：

```bash
docker compose up -d --build      # 等镜像构建完，起 app + postgres
# 打开 http://localhost:9090
```

Windows 上也可以直接运行 `start.ps1`（先 `Set-ExecutionPolicy -Scope Process Bypass`）。

- 前端（Vue）由 Vite 编译成静态文件打进 jar 的 `static/`，由 Spring Boot 在 **9090 单端口**提供页面与 `/api`；
  刷新 `/chat` 这类前端路由会回退到 `index.html`（SPA fallback）。
- **本地免登录**：打开页面自动以本地账号进入（`POST /api/auth/local-login`）；库里已有老用户时优先接管资料最多的那位。
  在线多用户部署可在配置里设 `learnassist.local-user.enabled: false` 关闭它。
- 不再需要 Redis：登录态、登录失败计数、找回密码验证码都在进程内（Sa-Token 内存会话 + Caffeine）。
- 数据持久化在 Docker 卷：`la-pgdata`（数据库）、`la-appdata`（上传的资料 + 本地模型）。
- 基础镜像默认走**国内镜像站**（`docker.m.daocloud.io`）；换官方源或别的源在 `.env` 写
  `NODE_IMAGE` / `MAVEN_IMAGE` / `JRE_IMAGE` / `PG_IMAGE`，或 `docker compose build --build-arg ...`。
- 构建缓存不会自动删除：构建完想省盘可 `docker builder prune -f && docker image prune -f`；
  不再重新构建时还可 `docker rmi node:22-alpine maven:3.9-eclipse-temurin-17`（或对应的国内名）。

## 多用户在线部署（服务器）

同一套镜像可以切回多用户模式：关掉本地免登录，所有人走注册 / 登录，数据按 `user_id` 隔离。

```bash
SPRING_PROFILES_ACTIVE=prod docker compose up -d --build
```

- `SPRING_PROFILES_ACTIVE=prod`（不带 `single`）：`local-login` 接口拒绝（「当前部署未启用本地免登录」），
  前端未登录会跳到 `/login`。
- 每个账号的文档、会话、复习、统计、模型配置、预设都按 `user_id` 隔离；拿别人的文档 id 会返回「文档不存在」。
- 建议前面加 HTTPS 反向代理；同源单端口部署不需要改 CORS，反代换了域名时设 `learnassist.cors.allowed-origins`。
- 语音识别 / OCR / 向量检索的处理方式与 ASR 端点**按用户存储**（`user_config`，没设过回退 `app_config`
  的全局默认）；解析音频时按文档所属用户取 ASR 端点，互不影响。
- 本地模型（Whisper / MiniLM）在在线模式下**不落服务端磁盘**：设置页点「下载到浏览器缓存」，
  经后端透传代理 `/api/local-models/proxy/**`（只转发、不保存）拉取，写进各浏览器自己的 Cache Storage。
  （`learnassist.local-models.delivery`：`client` 多用户在线 / `server` 单机，dev 与 single profile 为 server。）

## 演示账号与演示数据（种子）

带上 `LEARNASSIST_DEMO_SEED_ENABLED=true` 启动时，后端会**幂等地**保证一套演示数据存在
（`learnassist.demo-seed.enabled`；`dev` profile 默认开启，Docker 部署在 `.env` 里打开）：

- 账号：`root` / `123456`
- 四份演示资料（按真实解析链路并写本地向量）：
  操作系统 · 进程与线程（PDF，4 页）、计算机网络 · TCP 与拥塞控制（DOCX）、高等数学 · 极限与连续（Markdown）、
  课堂录音 · 进程与线程（AUDIO，系统中文语音合成的 32 秒 wav，带毫秒时间戳转写分段）
- 四个演示会话：分级回答 **L1 / L2 / L3** 与证据引用（`p.1`~`p.3`；音频引用是 `0:21` 这样的时间点，可跳回录音）
- 三条复习项（含题目与选项）+ 一次历史作答（3 题答对 2）
- 最近 7 天的 `help_event` 历史（理解度曲线有数据）、两条待办

注意：

- 重复启动不会重复灌入（按账号 / 文档标题 / 对话标题 / 复习项 / 历史样本分别判重）；
- `root` 已存在时不会改动其密码，避免覆盖演示期间手动改过的密码；
- 演示资料源文件在 `backend/src/main/resources/demo/`，由 `scripts/make-demo-assets.py` 生成；
- **生产环境不要开启**，`root` 是固定弱密码账号。

## HTTPS、PWA 与浏览器采集

线上 HTTPS 入口：`https://111.228.17.185:8443`（Let's Encrypt IP 证书，8443 经 nginx 反代到 9090）。
HTTPS 安全上下文才提供 `getUserMedia` / Service Worker / Cache API，以下能力只在 HTTPS（或 localhost）可用：

- **PWA**：`frontend/public/manifest.json` + `icons/*`（`scripts/make-pwa-icons.py` 生成）+ `public/sw.js`。
  Service Worker 导航请求 network-first（离线回退应用壳），带哈希的 `/assets/`、`/icons/` cache-first；
  不拦截 `/api`、`/models`、`/ort`、`/tesseract`、`/hf`。`main.ts` 在生产构建且 `window.isSecureContext` 时注册。
- **录音上传**（文档库页头🎤）：`MediaRecorder` 采集 → 16k 单声道 PCM → WAV（后端支持 mp3/wav/m4a），
  之后复用上传与本地 Whisper 预转写链路，时间锚点照常落库。
- **拍照上传**（文档库页头🖼）：`getUserMedia(video)` 取一帧 → JPEG，之后复用图片 OCR 与上传链路。
  只有浏览器支持且为安全上下文时才显示这两个按钮。
- **移动端**：窄屏下页头操作换行（`.page-head__actions { flex: 1 1 100% }`），图标按钮 44px 热区（`--tap`）。

## 本地开发

```bash
docker compose up -d postgres    # 只起 PostgreSQL/pgvector（宿主机 55432）

cd backend && mvn spring-boot:run       # http://localhost:9090
cd frontend && npm install && npm run dev   # http://localhost:5273（经 Vite 代理 /api 与 /models）
```

### 手动打单机 jar（不用 Docker 时）

```bash
cd frontend && npm run build
cd ../backend && mvn -q -DskipTests package
java -jar target/learnassist-backend-0.1.0-SNAPSHOT.jar --spring.profiles.active=prod
# 需要 PostgreSQL：DB_HOST / DB_PORT / DB_NAME / DB_USER / DB_PASSWORD 环境变量
```

（Maven 的 `process-resources` 会把 `../frontend/dist` 复制进 jar 的 `static/`。）

## 浏览器端本地模型（可选）

设置页可以把**语音识别 / 图片 OCR / 向量检索**切到本地模型；权重与运行时都不进仓库：

- 模型权重放在后端数据目录 `backend/data/models`（单机容器里是 `/app/data/models`），
  由后端的 `/models/**` 静态映射提供。设置页检测到缺失时可以直接点**一键下载**（服务端从 hf-mirror 拉取）。
- 运行期（onnxruntime wasm / tesseract worker+core+语言包）由 `scripts/fetch-models.sh` 从 node_modules 复制到
  `frontend/public/`（Docker 构建时在 Dockerfile 里自动做）。

| 资源 | 用途 | 体积 | 放哪 |
|---|---|---|---|
| Xenova/whisper-tiny (q8) | 语音转写（Web Worker） | ~40 MB | data/models |
| Xenova/all-MiniLM-L6-v2 | 句向量 384 维（本地语义检索） | ~23 MB | data/models |
| @tesseract.js-data/chi_sim | 中文 OCR 语言包 | ~1.7 MB | public/tesseract → dist |
| tesseract.js-core（3 套 wasm） | OCR 运行时 | ~20 MB | public/tesseract → dist |
| onnxruntime-web wasm + glue | 推理运行时 | ~83 MB | public/ort → dist |

也可以跑 `scripts/fetch-models.sh` 一次拉齐（从 node_modules 复制运行时 + 从 hf-mirror 下权重到 `backend/data/models`）。

投递方式（`learnassist.local-models.delivery`）：

| 部署 | delivery | 模型去哪 | 一键下载按钮 |
|---|---|---|---|
| 单机（dev / single / Docker 默认） | `server` | 服务端 `data/models`，由 `/models/**` 提供 | 「一键下载 Whisper 模型 / MiniLM」→ 服务端拉 |
| 多用户在线（`SPRING_PROFILES_ACTIVE=prod`） | `client` | 各浏览器 Cache Storage（服务端不落盘） | 「下载到浏览器缓存」→ 浏览器经 `/api/local-models/proxy/**` 透传拉取 |

## 团队协作约定

| 项 | 约定 |
|---|---|
| 分支 | `main` 只接受 PR；日常在 `feat/xxx`、`fix/xxx` |
| 提交信息 | 遵循 Conventional Commits：`feat(chat): 支持证据锚点回跳` |
| 提交粒度 | **小步提交**，一个功能一次。不要攒到最后一次性推送 |
| 代码检查 | 提交前跑 `npm run typecheck`（前端）或 `mvn -q compile`（后端） |

## 技术栈

| 层 | 选型 |
|---|---|
| 前端 | Vue 3.4 · TypeScript 5.4 · Vite 5 · Pinia · Vue Router 4 · Element Plus · Axios |
| 后端 | Java 17 · Spring Boot 4.2 · MyBatis-Plus · Spring AI · Sa-Token（内存会话）· Caffeine |
| 数据库 | PostgreSQL 16 + pgvector（Docker） |
| 本地模型 | transformers.js（Whisper / MiniLM，Web Worker）· Tesseract.js |
