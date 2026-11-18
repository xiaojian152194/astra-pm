# syntax=docker/dockerfile:1.7

# ============================================================================
# Astra PM 一体化镜像：前端静态资源 + Spring Boot 后端 + nginx，单容器单命令启动
#   docker build -t astra-pm:0.1.0 .
#   docker run -d --name astra-pm -p 8080:80 -v astra-data:/app/data \
#     -e JWT_SECRET=xxx -e LLM_API_KEY=sk-xxx astra-pm:0.1.0
# 打开 http://localhost:8080
#
# 构建加速：依赖缓存挂载 + 国内镜像源，第二次构建通常 30~60s（详见 README 6.6）
# ============================================================================

# ---------- 1. 构建前端 ----------
FROM node:22-alpine AS web
ARG NPM_REGISTRY=https://registry.npmmirror.com
WORKDIR /web
COPY frontend/package.json frontend/package-lock.json ./
RUN --mount=type=cache,target=/root/.npm \
    npm ci --registry=$NPM_REGISTRY --no-audit --no-fund \
 || npm install --registry=$NPM_REGISTRY --no-audit --no-fund
COPY frontend/ ./
RUN npm run build

# ---------- 2. 构建后端 ----------
FROM maven:3.9-eclipse-temurin-17 AS api
ARG MAVEN_MIRROR_URL=https://maven.aliyun.com/repository/public
WORKDIR /src
# 直接在镜像里生成 settings.xml：不依赖仓库里的额外文件，
# 避免“构建上下文里少个文件导致 COPY 失败”这类问题
RUN mkdir -p /root/.m2 && printf '%s%s%s' \
      '<settings xmlns="http://maven.apache.org/SETTINGS/1.2.0"><mirrors><mirror><id>mirror</id><name>mirror</name><url>' \
      "$MAVEN_MIRROR_URL" \
      '</url><mirrorOf>central</mirrorOf></mirror></mirrors></settings>' \
    > /root/.m2/settings.xml
COPY backend/pom.xml ./
RUN --mount=type=cache,target=/root/.m2/repository \
    mvn -B -q -DskipTests dependency:go-offline
COPY backend/src ./src
RUN --mount=type=cache,target=/root/.m2/repository \
    mvn -B -q -DskipTests package

# ---------- 3. 运行时：JRE + nginx ----------
FROM eclipse-temurin:17-jre-jammy

ENV TZ=Asia/Shanghai \
    JAVA_OPTS="-Xms256m -Xmx1g" \
    SERVER_PORT=8081 \
    SPRING_PROFILES_ACTIVE=prod \
    SEED_ENABLED=false \
    DB_URL="jdbc:h2:file:/app/data/astra-pm;AUTO_SERVER=TRUE" \
    STORAGE_DIR=/app/data/uploads \
    STORAGE_TYPE=local

RUN apt-get update \
 && apt-get install -y --no-install-recommends nginx curl ca-certificates tzdata \
 && rm -rf /var/lib/apt/lists/* \
 && ln -snf /usr/share/zoneinfo/$TZ /etc/localtime && echo $TZ > /etc/timezone

COPY --from=api /src/target/*.jar /app/app.jar
COPY --from=web /web/dist /usr/share/nginx/html
COPY deploy/nginx-allinone.conf /etc/nginx/conf.d/default.conf
COPY deploy/entrypoint.sh /app/entrypoint.sh
RUN chmod +x /app/entrypoint.sh && mkdir -p /app/data/uploads && rm -f /etc/nginx/sites-enabled/default

VOLUME ["/app/data"]
EXPOSE 80

HEALTHCHECK --interval=30s --timeout=5s --start-period=90s --retries=3 \
  CMD curl -fsS http://127.0.0.1:80/api/actuator/health || exit 1

ENTRYPOINT ["/app/entrypoint.sh"]
