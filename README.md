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
└── backend/           Spring Boot 3 + Java 17 + Maven
```

## 快速开始

### 前端

```bash
cd frontend
npm install
npm run dev          # http://localhost:5173
```

### 后端

```bash
cd backend
mvn spring-boot:run  # http://localhost:8080
```

后端默认使用 `dev` profile（H2 内存库），无需安装数据库即可启动：

```bash
curl http://localhost:8080/api/health
# {"code":0,"message":"ok","data":{"status":"UP"},...}
```

切换 PostgreSQL：`mvn spring-boot:run -Dspring-boot.run.profiles=prod`（需先在 `application-prod.yml` 配好连接信息）。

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
