# 多阶段构建：Node 构建前端 → Maven 打包（含前端静态资源）→ JRE 运行（非 root 用户）
FROM node:22-alpine AS frontend
WORKDIR /build/frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --registry=https://registry.npmjs.org/
COPY frontend/index.html frontend/vite.config.ts frontend/vitest.config.ts frontend/eslint.config.js ./
COPY frontend/tsconfig.json frontend/tsconfig.app.json frontend/tsconfig.node.json ./
COPY frontend/public ./public
COPY frontend/src ./src
RUN npm run build

FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /build
COPY pom.xml .
RUN mvn -B -q dependency:go-offline -DskipTests || true
COPY src ./src
COPY --from=frontend /build/src/main/resources/static ./src/main/resources/static
RUN mvn -B -q -DskipTests package

FROM eclipse-temurin:17-jre
WORKDIR /app
RUN useradd -r -u 10001 trade
COPY --from=build /build/target/pinduotuan-trade-1.0.0.jar app.jar
USER trade
EXPOSE 8080
ENV SPRING_PROFILES_ACTIVE=prod SERVER_PORT=8080
ENTRYPOINT ["java", "-jar", "app.jar"]
