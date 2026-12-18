# ========================
# 阶段 1：构建前端静态资源（Vue 3 + Vite + pnpm）
# ========================
FROM node:22-alpine AS frontend-builder
WORKDIR /frontend

RUN corepack enable
COPY frontend/package.json frontend/pnpm-lock.yaml ./
RUN pnpm install --frozen-lockfile

COPY frontend/ ./
RUN pnpm build

# ========================
# 阶段 2：构建后端并把前端 dist 打进 resources/static（不包含敏感配置）
# ========================
FROM maven:3.9-eclipse-temurin-21 AS builder
WORKDIR /build

COPY pom.xml .
RUN mvn -B dependency:go-offline -DskipTests

COPY src ./src
COPY --from=frontend-builder /frontend/dist ./src/main/resources/static
RUN mvn -B clean package -DskipTests

# ========================
# 阶段 3：内置最新 MySQL + JRE 21 运行镜像
# ========================
FROM mysql:latest
WORKDIR /app

RUN microdnf install -y java-21-openjdk-headless && microdnf clean all

ENV TZ=Asia/Shanghai \
    JAVA_OPTS="" \
    LOG_FILE=/app/logs/qq-message.log \
    STEAM_API_BASE_URL="https://api.steampowered.com" \
    STEAM_API_TIMEOUT_MS="30000" \
    COS_REGION="ap-beijing" \
    COS_KEY_PREFIX="qq-message" \
    COS_UPLOAD_EXPIRE_SECONDS="600"

# 单独创建 logs 目录，便于宿主机挂载持久化日志；内置 MySQL 数据目录为 /var/lib/mysql
RUN mkdir -p /app/logs /var/lib/mysql /var/run/mysqld
VOLUME ["/app/logs", "/var/lib/mysql"]

COPY --from=builder /build/target/*.jar /app/app.jar
COPY docker-entrypoint.sh /app/docker-entrypoint.sh
RUN sed -i 's/\r$//' /app/docker-entrypoint.sh && chmod +x /app/docker-entrypoint.sh

EXPOSE 8080

ENTRYPOINT ["/app/docker-entrypoint.sh"]
CMD []
