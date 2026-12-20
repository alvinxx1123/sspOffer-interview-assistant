#!/usr/bin/env bash
# 一键启动本地开发环境：构建并启动后端，等待健康检查，再启动前端 Vite。
set -euo pipefail
cd "$(dirname "$0")/.."

for command in java mvn npm curl; do
  if ! command -v "$command" >/dev/null 2>&1; then
    echo "缺少依赖: $command" >&2
    exit 1
  fi
done

if [ ! -d frontend/node_modules ]; then
  echo "==> 安装前端依赖"
  npm --prefix frontend ci
fi

echo "==> 构建后端"
mvn -q -DskipTests package

JAR=$(ls -t target/interview-assistant-*.jar 2>/dev/null | head -1)
if [ -z "$JAR" ]; then
  echo "未找到 target/interview-assistant-*.jar" >&2
  exit 1
fi

echo "==> 启动后端 $JAR"
java -jar "$JAR" &
BACKEND_PID=$!
cleanup() {
  if kill -0 "$BACKEND_PID" 2>/dev/null; then
    kill "$BACKEND_PID" 2>/dev/null || true
    wait "$BACKEND_PID" 2>/dev/null || true
  fi
}
trap cleanup EXIT INT TERM

for _ in $(seq 1 90); do
  if curl -fsS http://127.0.0.1:8080/api/system/capabilities >/dev/null 2>&1; then
    echo "==> 后端已就绪: http://127.0.0.1:8080"
    echo "==> 启动前端: http://localhost:5173"
    npm --prefix frontend run dev
    exit 0
  fi
  if ! kill -0 "$BACKEND_PID" 2>/dev/null; then
    echo "后端启动失败，请检查端口占用或上方日志。" >&2
    exit 1
  fi
  sleep 1
done

echo "后端在 90 秒内未就绪，请检查日志。" >&2
exit 1
