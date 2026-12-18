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
# 阶段 3：JRE 21 精简运行镜像
# ========================
FROM eclipse-temurin:21-jre
WORKDIR /app

ENV TZ=Asia/Shanghai \
    JAVA_OPTS="" \
    LOG_FILE=/app/logs/qq-message.log \
    STEAM_API_BASE_URL="https://api.steampowered.com" \
    STEAM_API_TIMEOUT_MS="30000" \
    COS_REGION="ap-beijing" \
    COS_KEY_PREFIX="qq-message" \
    COS_UPLOAD_EXPIRE_SECONDS="600"

# 单独创建 logs 目录，便于宿主机挂载持久化日志
RUN mkdir -p /app/logs
VOLUME ["/app/logs"]

COPY --from=builder /build/target/*.jar /app/app.jar

EXPOSE 8080

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar /app/app.jar"]
