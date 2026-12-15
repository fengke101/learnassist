# 学习助手 · 单机 / 在线镜像（多阶段：node 编前端 → maven 打 jar → JRE 运行）
# 启动：docker compose up -d --build  →  http://localhost:9090
# 前端（Vue）在第一个阶段编译成静态文件，随后打进 Spring Boot jar 的 static 目录，
# 运行期只有 JRE + jar 一个进程，同端口提供页面与接口。
#
# 基础镜像默认走国内镜像站（docker.m.daocloud.io）。切回官方源：
#   docker compose build \
#     --build-arg NODE_IMAGE=node:22-alpine \
#     --build-arg MAVEN_IMAGE=maven:3.9-eclipse-temurin-17 \
#     --build-arg JRE_IMAGE=eclipse-temurin:17-jre

ARG NODE_IMAGE=docker.m.daocloud.io/library/node:22-alpine
ARG MAVEN_IMAGE=docker.m.daocloud.io/library/maven:3.9-eclipse-temurin-17
ARG JRE_IMAGE=docker.m.daocloud.io/library/eclipse-temurin:17-jre

# ---------- 1) 前端：Vue + Vite → dist ----------
FROM ${NODE_IMAGE} AS web
WORKDIR /src/frontend

COPY frontend/package*.json ./
# --ignore-scripts：onnxruntime-node 的 postinstall 会去下载原生构建清单（国内网络 302 失败）；
# 浏览器端只用 onnxruntime-web 的 wasm，不需要那个原生二进制
RUN npm ci --no-audit --no-fund --ignore-scripts --registry=https://registry.npmmirror.com

COPY frontend ./
# 本地推理运行时来自 npm 包（二进制不进仓库）：onnxruntime wasm + tesseract 中文包
RUN set -e; \
    mkdir -p public/ort src/ort public/tesseract/core public/tesseract/lang; \
    cp node_modules/onnxruntime-web/dist/*.wasm public/ort/; \
    cp node_modules/onnxruntime-web/dist/ort-wasm-simd-threaded.mjs public/ort/; \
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
FROM ${MAVEN_IMAGE} AS api
WORKDIR /src
# 容器里用阿里云镜像加速依赖下载（和本机 maven-settings.xml 一致）
RUN mkdir -p /root/.m2 && printf '%s' '<settings><mirrors><mirror><id>aliyun</id><mirrorOf>central</mirrorOf><url>https://maven.aliyun.com/repository/public</url></mirror></mirrors></settings>' > /root/.m2/settings.xml
COPY backend backend
COPY --from=web /src/frontend/dist frontend/dist
RUN mvn -q -f backend/pom.xml -DskipTests package

# ---------- 3) 运行时 ----------
FROM ${JRE_IMAGE}
WORKDIR /app
COPY --from=api /src/backend/target/learnassist-backend-0.1.0-SNAPSHOT.jar /app/app.jar
ENV SPRING_PROFILES_ACTIVE=prod \
    LEARNASSIST_STORAGE_ROOT=/app/data/uploads \
    LEARNASSIST_LOCAL_MODELS_DIR=/app/data/models
EXPOSE 9090
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
