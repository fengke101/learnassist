# LearnAssist · 学习助手

> AI 说的每句话都能点回原文；且在学生该自己思考的时候主动降低帮助强度。

## 是什么

面向大学生的学习助手。把课件、课堂录音、板书照片整理成**每个结论都能点回原文**的笔记；在你该自己思考时，AI 主动从"直接给答案"降为"给提示"或"反问引导"。

- **有依据**：每条要点带证据锚点，点击跳回 PDF 页码 / 录音时间点
- **有节制**：按学习状态分三级干预（L1 直答 / L2 提示 / L3 引导），并追踪"用了帮助后是否独立做对"
- **自带模型**：用户填自己的 API Key，资料不经我们服务器

## 目录结构

```
learnassist/
├── frontend/          Vue 3 + TypeScript + Vite
├── backend/           Spring Boot 4 + Java 17 + Maven
└── scripts/           fetch-models.sh 等脚本
```

## 快速开始

### 数据库

```bash
docker compose up -d          # PostgreSQL(pgvector) 55432 + Redis 56379
```

### 后端

```bash
cd backend
mvn spring-boot:run           # http://localhost:9090
```

### 前端

```bash
unset NPM_CONFIG_ALLOW_SCRIPTS npm_config_allow_scripts
npm install
npm run dev                   # http://localhost:5273（5173 常被占用）
```

### 浏览器端本地模型（可选）

在设置页可以把**语音识别 / 图片 OCR / 向量检索**切到本地模型。模型权重与运行时不在仓库里，
首次使用前拉一次（全部落到同源 `public/` 下，之后离线可用）：

```bash
scripts/fetch-models.sh
```

| 资源 | 用途 | 体积 |
|---|---|---|
| Xenova/whisper-tiny (q8) | 语音转写（Web Worker） | ~40 MB |
| @tesseract.js-data/chi_sim | 中文 OCR 语言包 | ~1.7 MB |
| tesseract.js-core（3 套 wasm） | OCR 运行时 | ~20 MB |
| Xenova/all-MiniLM-L6-v2 | 句向量（已下载，检索链路未接） | ~23 MB |
| onnxruntime-web wasm + glue | 推理运行时 | ~83 MB |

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
| 后端 | Java 17 · Spring Boot 3.2 · MyBatis-Plus · PostgreSQL 16 + pgvector · Maven |
| 开发库 | H2 内存库（dev profile） |
