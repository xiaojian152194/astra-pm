# syntax=docker/dockerfile:1

# ============================================================================
# Astra PM 一体化镜像：前端静态资源 + Spring Boot 后端 + nginx，单容器单命令启动
#   docker build -t astra-pm:0.1.0 .
#   docker run -d --name astra-pm -p 8080:80 -v astra-data:/app/data \
#     -e JWT_SECRET=xxx -e LLM_API_KEY=sk-xxx astra-pm:0.1.0
# 打开 http://localhost:8080
# ============================================================================

# ---------- 1. 构建前端 ----------
FROM node:22-alpine AS web
WORKDIR /web
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund || npm install --no-audit --no-fund
COPY frontend/ ./
RUN npm run build

# ---------- 2. 构建后端 ----------
FROM maven:3.9-eclipse-temurin-17 AS api
WORKDIR /src
COPY backend/pom.xml ./
RUN mvn -B -q dependency:go-offline
COPY backend/src ./src
RUN mvn -B -q -DskipTests package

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
