# 学习助手 · 单机版镜像
# 启动：docker compose up -d --build  →  http://localhost:9090
# 前端（Vue）在第一个阶段编译成静态文件，随后打进 Spring Boot jar 的 static 目录，
# 运行期只有 JRE + jar 一个进程，同端口提供页面与接口。

# ---------- 1) 前端：Vue + Vite → dist ----------
FROM node:22-alpine AS web
WORKDIR /src/frontend

COPY frontend/package*.json ./
RUN npm ci --no-audit --no-fund --registry=https://registry.npmmirror.com

COPY frontend ./
# 本地推理运行时来自 npm 包（二进制不进仓库）：onnxruntime wasm + tesseract 中文包
RUN set -e; \
    mkdir -p public/ort src/ort public/tesseract/core public/tesseract/lang; \
    cp node_modules/onnxruntime-web/dist/*.wasm public/ort/; \
    cp node_modules/onnxruntime-web/dist/ort-wasm-simd-threaded.asyncify.mjs src/ort/; \
    cp node_modules/onnxruntime-web/dist/ort-wasm-simd-threaded.mjs src/ort/; \
    cp node_modules/tesseract.js/dist/worker.min.js public/tesseract/; \
    for f in tesseract-core-relaxedsimd-lstm tesseract-core-simd-lstm tesseract-core-lstm; do \
      cp "node_modules/tesseract.js-core/${f}.wasm.js" public/tesseract/core/; \
      cp "node_modules/tesseract.js-core/${f}.wasm" public/tesseract/core/; \
    done; \
    cp node_modules/@tesseract.js-data/chi_sim/4.0.0_best_int/chi_sim.traineddata.gz public/tesseract/lang/

RUN npm run build

# ---------- 2) 后端：Maven 打包（前端 dist 复制进 jar 的 static） ----------
FROM maven:3.9-eclipse-temurin-17 AS api
WORKDIR /src
# 容器里用阿里云镜像加速依赖下载（和本机 maven-settings.xml 一致）
RUN mkdir -p /root/.m2 && printf '%s' '<settings><mirrors><mirror><id>aliyun</id><mirrorOf>central</mirrorOf><url>https://maven.aliyun.com/repository/public</url></mirror></mirrors></settings>' > /root/.m2/settings.xml
COPY backend backend
COPY --from=web /src/frontend/dist frontend/dist
RUN mvn -q -f backend/pom.xml -DskipTests package

# ---------- 3) 运行时 ----------
FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=api /src/backend/target/learnassist-backend-0.1.0-SNAPSHOT.jar /app/app.jar
ENV SPRING_PROFILES_ACTIVE=prod \
    LEARNASSIST_STORAGE_ROOT=/app/data/uploads \
    LEARNASSIST_LOCAL_MODELS_DIR=/app/data/models
EXPOSE 9090
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
