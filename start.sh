#!/usr/bin/env bash
# 云端/本地一键启动（local profile：H2 + 内存网关/Broker，前端由后端托管）
set -e
cd "$(dirname "$0")"
export JAVA_HOME="${JAVA_HOME:-$HOME/tools/jdk-17.0.21.1+2}"
export PATH="$JAVA_HOME/bin:$HOME/tools/apache-maven-3.9.9/bin:$PATH"
M2="${MAVEN_REPO:-$HOME/workspace/proactivity/env-setup/m2repo}"
if [ ! -d src/main/resources/static/assets ]; then
  echo "构建前端..."
  (cd frontend && npm ci --registry=https://registry.npmjs.org/ && npm run build)
fi
echo "构建后端..."
mvn -o -Dmaven.repo.local="$M2" -DskipTests package
echo "启动 http://localhost:${SERVER_PORT:-8080}  体验账号 admin/admin123 user/user123"
exec java -Dfile.encoding=UTF-8 -jar target/pinduotuan-trade-1.0.0.jar
