# syntax=docker/dockerfile:1.7
# 仅后端镜像（配合 deploy/docker-compose.yml 使用，前端由 nginx 容器托管）
#   docker build -t astra-pm-backend:0.1.0 backend/
FROM maven:3.9-eclipse-temurin-17 AS build
ARG MAVEN_MIRROR_URL=https://maven.aliyun.com/repository/public
WORKDIR /app
# 在镜像内生成 settings.xml，不依赖仓库里的额外文件（构建上下文里少文件也不会挂）
RUN mkdir -p /root/.m2 && printf '%s%s%s' \
      '<settings xmlns="http://maven.apache.org/SETTINGS/1.2.0"><mirrors><mirror><id>mirror</id><name>mirror</name><url>' \
      "$MAVEN_MIRROR_URL" \
      '</url><mirrorOf>central</mirrorOf></mirror></mirrors></settings>' \
    > /root/.m2/settings.xml
COPY pom.xml ./
RUN --mount=type=cache,target=/root/.m2/repository \
    mvn -B -q -DskipTests dependency:go-offline
COPY src ./src
RUN --mount=type=cache,target=/root/.m2/repository \
    mvn -B -q -DskipTests package

FROM eclipse-temurin:17-jre-jammy
WORKDIR /app
ENV TZ=Asia/Shanghai \
    JAVA_OPTS="-Xms256m -Xmx1g" \
    SPRING_PROFILES_ACTIVE=prod \
    SEED_ENABLED=false

RUN apt-get update \
 && apt-get install -y --no-install-recommends curl ca-certificates tzdata \
 && rm -rf /var/lib/apt/lists/* \
 && ln -snf /usr/share/zoneinfo/$TZ /etc/localtime && echo $TZ > /etc/timezone

COPY --from=build /app/target/*.jar app.jar
RUN mkdir -p /app/data/uploads

VOLUME ["/app/data"]
EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
  CMD curl -fsS http://127.0.0.1:8080/api/actuator/health || exit 1

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
