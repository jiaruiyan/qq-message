# QQ-Message（CS2 服务器换图 QQ 群推送系统）

基于 Spring Boot 4 + Vue 3 的 CS2 服务器地图监控与 QQ 群定时推送平台。Docker 镜像采用前后端一体化构建，启动容器后直接访问 `8080` 端口即可使用管理后台与全部后端接口，无需额外配置 Nginx。

## 一、数据库准备

本项目已接入 **Flyway** 自动数据库迁移，**无需手动执行建表 SQL**：

1. 只需在 MySQL 8 中创建一个空数据库（例如 `qq_message`，字符集 `utf8mb4`）。
2. 启动应用（或 Docker 容器）时，Flyway 会自动执行 [V0.0.1__init.sql](src/main/resources/db/migration/V0.0.1__init.sql) 完成全部 6 张表（`user`、`bot_config`、`bot_group`、`map_info`、`task`、`task_push_state`）的创建，并写入 `flyway_schema_history` 版本记录。
3. 后续新增表结构变更只需在 `src/main/resources/db/migration/` 下按版本号递增脚本（如 `V0.0.2__xxx.sql`）即可自动升级。

> QQ 机器人的 `AppId` 与 `AppSecret` 在登录网页端后于「机器人配置」页面录入即可，无需通过环境变量配置，申请入口：[QQ 开放平台](https://q.qq.com/)。

---

## 二、Docker 启动方式

### 方式 1：`docker run` 启动

先拉取镜像（或本地构建 `docker build -t qq-message:latest .`），再挂载日志目录并传入环境变量启动：

```bash
docker run -d \
  --name qq-message \
  --restart unless-stopped \
  -p 8080:8080 \
  -v $(pwd)/logs:/app/logs \
  -e DB_URL="jdbc:mysql://你的数据库IP:3306/qq_message?serverTimezone=Asia/Shanghai&useUnicode=true&characterEncoding=utf-8&nullCatalogMeansCurrent=true" \
  -e DB_USERNAME="root" \
  -e DB_PASSWORD="你的数据库密码" \
  -e STEAM_API_KEY="你的SteamApiKey" \
  -e COS_BUCKET="你的存储桶名称" \
  -e COS_REGION="ap-beijing" \
  -e COS_SECRET_ID="你的腾讯云SecretId" \
  -e COS_SECRET_KEY="你的腾讯云SecretKey" \
  -e COS_BASE_URL="https://你的图片访问域名" \
  你的DockerHub用户名/qq-message:latest
```

### 方式 2：`docker-compose.yml` 启动（推荐）

```yaml
services:
  qq-message:
    image: 你的DockerHub用户名/qq-message:latest
    container_name: qq-message
    restart: unless-stopped
    ports:
      - "8080:8080"
    volumes:
      - ./logs:/app/logs
    environment:
      TZ: Asia/Shanghai
      DB_URL: "jdbc:mysql://你的数据库IP:3306/qq_message?serverTimezone=Asia/Shanghai&useUnicode=true&characterEncoding=utf-8&nullCatalogMeansCurrent=true"
      DB_USERNAME: "root"
      DB_PASSWORD: "你的数据库密码"
      STEAM_API_KEY: "你的SteamApiKey"
      COS_BUCKET: "你的存储桶名称"
      COS_REGION: "ap-beijing"
      COS_SECRET_ID: "你的腾讯云SecretId"
      COS_SECRET_KEY: "你的腾讯云SecretKey"
      COS_BASE_URL: "https://你的图片访问域名"
```

启动与查看日志：

```bash
docker compose up -d
docker compose logs -f
```

启动成功后，浏览器访问 `http://服务器IP:8080` 即可进入系统。宿主机 `./logs/qq-message.log` 会持久保存运行日志。

> **默认管理员账号**：首次初始化数据库时会自动创建管理员账号 `admin`，默认密码为 `admin`（由 [V0.0.4__init_admin.sql](src/main/resources/db/migration/V0.0.4__init_admin.sql) 自动写入）。登录后请点击页面右上角头像，通过**修改密码**及时修改默认密码。

---

## 三、环境变量说明

### 1. 数据库配置（必填）

| 变量名 | 是否必填 | 默认值 | 说明 |
| --- | --- | --- | --- |
| `DB_URL` | 是 | `jdbc:mysql://localhost:3306/qq_message?...` | MySQL 8 JDBC 连接串（容器内不要填 `localhost`，应填宿主机/数据库内网 IP 或容器服务名） |
| `DB_USERNAME` | 是 | `root` | 数据库用户名 |
| `DB_PASSWORD` | 是 | 空 | 数据库密码 |

### 2. Steam Web API 配置（定时查服必填）

| 变量名 | 是否必填 | 默认值 | 说明与获取入口 |
| --- | --- | --- | --- |
| `STEAM_API_KEY` | 是 | 空 | Steam Web API 密钥；[前往 Steam 官方申请页面](https://steamcommunity.com/dev/apikey) |
| `STEAM_API_BASE_URL` | 否 | `https://api.steampowered.com` | Steam API 基地址；若部署机器无法直连，可替换为自建反代域名 |
| `STEAM_API_TIMEOUT_MS` | 否 | `30000` | 单次查服 HTTP 请求超时（毫秒） |
| `STEAM_PROXY_HOST` | 否 | 空 | 可选：仅给 Steam 请求单独走 HTTP 代理的主机地址（不影响 QQ 机器人直连） |
| `STEAM_PROXY_PORT` | 否 | 空 | 可选：HTTP 代理端口（与 `STEAM_PROXY_HOST` 同时配置生效） |

### 3. 腾讯云 COS 配置（地图图片上传与展示必填）

| 变量名 | 是否必填 | 默认值 | 说明与获取入口 |
| --- | --- | --- | --- |
| `COS_BUCKET` | 是 | 空 | 对象存储桶名称（格式如 `xxx-1250000000`）；需在桶内配置 CORS 允许前端域名 `PUT`；[前往腾讯云 COS 控制台](https://console.cloud.tencent.com/cos) |
| `COS_REGION` | 否 | `ap-beijing` | 存储桶所属地域（如 `ap-beijing`、`ap-guangzhou`）；[查看地域列表](https://console.cloud.tencent.com/cos) |
| `COS_SECRET_ID` | 是 | 空 | 腾讯云 API 密钥 SecretId；[前往腾讯云访问管理 CAM](https://console.cloud.tencent.com/cam/capi) |
| `COS_SECRET_KEY` | 是 | 空 | 腾讯云 API 密钥 SecretKey；[前往腾讯云访问管理 CAM](https://console.cloud.tencent.com/cam/capi) |
| `COS_BASE_URL` | 是 | 空 | 图片公网访问域名（自定义 CDN 域名或桶默认域名，末尾不要带 `/`） |
| `COS_KEY_PREFIX` | 否 | `qq-message` | 上传到 COS 的对象路径前缀 |
| `COS_UPLOAD_EXPIRE_SECONDS` | 否 | `600` | 前端直传预签名 URL 有效期（秒，后端上限 3600） |

### 4. QQ 机器人与运行参数（可选）

| 变量名 | 是否必填 | 默认值 | 说明 |
| --- | --- | --- | --- |
| `QQ_BOT_TIMEOUT_MS` | 否 | `10000` | QQ 开放平台接口单次调用超时（毫秒） |
| `QQ_BOT_WS_ENABLED` | 否 | `true` | 是否开启 QQ 机器人 WebSocket 长连接（用于接收群事件维护群列表） |
| `QQ_BOT_WS_INTENTS` | 否 | `33554432` | WebSocket 事件订阅位标记（默认 `1<<25`，即 `GROUP_AND_C2C_EVENT`） |
| `LOG_FILE` | 否 | `/app/logs/qq-message.log` | 容器内日志文件路径（配合 `-v ./logs:/app/logs` 持久化） |
| `JAVA_OPTS` | 否 | 空 | 传递给 JVM 的额外启动参数，例如 `-Xms256m -Xmx512m` |
| `TZ` | 否 | `Asia/Shanghai` | 容器时区，影响定时任务 Cron 与日志时间 |

---

## 四、GitHub Actions 自动打包上传 Docker Hub

仓库已提供工作流 [docker-publish.yml](.github/workflows/docker-publish.yml)（仅支持在 `main` 分支手动触发），构建后会同时推送 `latest` 与 `pom.xml` 中 `<version>` 对应的标签到 [Docker Hub](https://hub.docker.com/)。

使用前需在 GitHub 仓库 **Settings → Secrets and variables → Actions** 中配置两个 Secret：

- `DOCKERHUB_USERNAME`：Docker Hub 用户名
- `DOCKERHUB_TOKEN`：Docker Hub Access Token（在 [Docker Hub 安全设置](https://hub.docker.com/settings/security) 生成，需 Read & Write 权限）

触发方式：进入 GitHub 仓库 **Actions → 构建并推送 Docker 镜像 → Run workflow**（选择 `main` 分支）即可。

---

## 五、本地开发说明

- **后端**：在 `src/main/resources/application-local.yml` 中填写本地开发配置（已加入 `.gitignore` 与 `.dockerignore`），IDEA 运行配置中将 **Active profiles** 设为 `local` 后启动即可。
- **前端**：进入 `frontend/` 目录执行 `pnpm install` 与 `pnpm dev`（默认端口 `5173`，通过 Vite 代理将 `/api` 转发至本地 `8080`）。
