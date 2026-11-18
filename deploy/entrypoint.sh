#!/bin/sh
# 一体化镜像入口：先起后端，等它就绪再起 nginx（nginx 反代 /api 到 127.0.0.1:8081）
set -e

echo "[entrypoint] 启动后端 SERVER_PORT=${SERVER_PORT:-8081} ..."
java ${JAVA_OPTS} -jar /app/app.jar &
JAVA_PID=$!

# 等后端健康（首次启动要建表 + 播种演示数据，给足 120 秒）
READY=0
i=0
while [ $i -lt 120 ]; do
  if curl -fsS "http://127.0.0.1:${SERVER_PORT:-8081}/api/actuator/health" >/dev/null 2>&1; then
    READY=1
    break
  fi
  if ! kill -0 "$JAVA_PID" 2>/dev/null; then
    echo "[entrypoint] 后端进程已退出，容器不再启动 nginx" >&2
    wait "$JAVA_PID" || true
    exit 1
  fi
  i=$((i + 1))
  sleep 1
done

if [ "$READY" = "1" ]; then
  echo "[entrypoint] 后端就绪，启动 nginx"
else
  echo "[entrypoint] 等待后端超时，仍然启动 nginx（健康检查会标红）" >&2
fi

trap 'kill -TERM "$JAVA_PID" 2>/dev/null || true' TERM INT
nginx -g 'daemon off;' &
NGINX_PID=$!

wait "$NGINX_PID"
kill -TERM "$JAVA_PID" 2>/dev/null || true
wait "$JAVA_PID" 2>/dev/null || true
