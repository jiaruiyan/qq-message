# QQ-Message（CS2 服务器换图 QQ 群推送系统）

基于 Spring Boot 4 + Vue 3 的 CS2 服务器地图监控与 QQ 群定时推送平台。Docker 镜像采用前后端一体化构建，启动容器后直接访问 `8080` 端口即可使用管理后台与全部后端接口，无需额外配置 Nginx。

## 一、数据库准备（支持内置 MySQL 与外部 MySQL）

Docker 镜像已内置 **最新版 MySQL（`mysql:latest`）** 与 **Flyway** 自动迁移，支持两种运行模式：

1. **内置 MySQL 模式（默认，推荐快速部署）**
   - **不配置 `DB_URL` 环境变量**时，容器启动会自动拉起内置 MySQL、创建 `qq_message` 数据库，并由 Flyway 自动执行建表及初始化默认管理员账号。
   - 务必通过 `-v 宿主机目录:/var/lib/mysql` 将数据库数据目录映射出来持久化，避免容器重建后数据丢失。
2. **外部 MySQL 模式**
   - 当环境变量中配置了 **`DB_URL`** 时，容器**不会启动内置 MySQL**，而是直接连接你指定的外部 MySQL 8+ 数据库。
   - 你只需提前在外部 MySQL 中创建一个空库（例如 `qq_message`，字符集 `utf8mb4`），启动应用时 Flyway 会自动完成建表与升级，并写入 `flyway_schema_history` 版本记录。

> QQ 机器人的 `AppId` 与 `AppSecret` 在登录网页端后于「机器人配置」页面录入即可，无需通过环境变量配置，申请入口：[QQ 开放平台](https://q.qq.com/)。

---

## 二、Docker 启动方式

### 方式 1：`docker run` 启动

先拉取镜像（或本地构建 `docker build -t qq-message:latest .`），再挂载日志与 MySQL 数据目录并传入环境变量启动。

**使用内置 MySQL（不传 `DB_URL`，映射 `/var/lib/mysql`）：**

```bash
docker run -d \
  --name qq-message \
  --restart unless-stopped \
  -p 8080:8080 \
  -v $(pwd)/logs:/app/logs \
  -v $(pwd)/mysql:/var/lib/mysql \
  qiufengluoyue/qq-message:latest
```

**使用外部 MySQL（配置 `DB_URL` 后不会启动内置 MySQL）：**

```bash
docker run -d \
  --name qq-message \
  --restart unless-stopped \
  -p 8080:8080 \
  -v $(pwd)/logs:/app/logs \
  -e DB_URL="jdbc:mysql://你的数据库IP:3306/qq_message?serverTimezone=Asia/Shanghai&useUnicode=true&characterEncoding=utf-8&nullCatalogMeansCurrent=true" \
  -e DB_USERNAME="root" \
  -e DB_PASSWORD="你的数据库密码" \
  qiufengluoyue/qq-message:latest
```

### 方式 2：`docker-compose.yml` 启动（推荐）

```yaml
services:
  qq-message:
    image: qiufengluoyue/qq-message:latest
    container_name: qq-message
    restart: unless-stopped
    ports:
      - "8080:8080"
    volumes:
      - ./logs:/app/logs
      - ./mysql:/var/lib/mysql
    environment:
      TZ: Asia/Shanghai
      # 不配置 DB_URL 时自动启动并使用内置 MySQL；配置 DB_URL 后则连接外部数据库且不启动内置 MySQL
      # DB_URL: "jdbc:mysql://你的数据库IP:3306/qq_message?serverTimezone=Asia/Shanghai&useUnicode=true&characterEncoding=utf-8&nullCatalogMeansCurrent=true"
      # DB_USERNAME: "root"
      # DB_PASSWORD: "你的数据库密码"
```

启动与查看日志：

```bash
docker compose up -d
docker compose logs -f
```

启动成功后，浏览器访问 `http://服务器IP:8080` 即可进入系统。宿主机 `./logs/qq-message.log` 会持久保存运行日志。

> **默认管理员账号**：首次初始化数据库时会自动创建管理员账号 `admin`，默认密码为 `admin`（由 [V0.0.4__init_admin.sql](src/main/resources/db/migration/V0.0.4__init_admin.sql) 自动写入）。登录后请点击页面右上角头像，通过**修改密码**及时修改默认密码。

> **重要升级提示（跨版本升级必读）**：
> `v0.0.7` 版本起对数据库中的密钥字段（机器人 `AppSecret`、腾讯云 `SecretId` / `SecretKey`、`Steam API Key`）启用了 AES-GCM 加密存储，并**仅在 `v0.0.7` 版本内置了启动自动迁移任务**（启动时自动将历史明文密钥加密落库）。
> **如果你是从 `v0.0.7` 之前的版本（如 `v0.0.6` 及更早版本）升级，务必先升级到 `v0.0.7` 并启动运行一次完成历史数据加密迁移，再继续升级到 `v1.0.0` 及更高版本**。

### 首次使用流程

1. **配置个人参数（配置设置）**：进入左侧菜单 **「配置设置」**，按需填写当前账号的 **Steam Web API**（API 基地址默认 `https://api.steampowered.com`，支持自建反代与 HTTP 代理）、**UDP A2S_INFO 直连查服**（超时默认 `3000` 毫秒、重试次数默认 `2` 次）及可选的 **腾讯云 COS** 参数。密钥类字段只写不回显，留空保存将保留原值；任务执行时会按任务创建人各自的配置查服与展示图片。
2. **管理用户（仅管理员）**：管理员可在左侧菜单 **「用户管理」** 中查看用户列表、新建用户、启停账号、切换管理员权限或重置密码。
3. **配置机器人与服务器组**：在 **「机器人配置」** 录入 QQ 开放平台的 `AppId` 与 `AppSecret` 并启用；在 **「服务器组配置」** 按 `ip:port` 格式维护需要监控的 CS2 服务器地址，并可为每条地址单独指定查询模式（`优先 Steam API → A2S_INFO`、`单 Steam API` 或 `单 A2S_INFO`）。
4. **维护地图字典与创建任务**：在 **「地图信息」** 录入目标地图（未配置腾讯云 COS 时无法上传图片但不影响保存，推送时不展示图片）；最后在 **「任务」** 中绑定机器人、服务器组/IP、目标地图与推送群即可。

---

## 三、环境变量说明

### 1. 数据库配置（使用外部数据库时填写，不填则自动使用内置 MySQL）

| 变量名 | 是否必填 | 默认值 | 说明 |
| --- | --- | --- | --- |
| `DB_URL` | 否 | 空（自动使用内置 MySQL） | 外部 MySQL JDBC 连接串。配置后容器将**不会启动内置 MySQL**；未配置时自动启动内置 MySQL 并持久化到 `/var/lib/mysql` |
| `DB_USERNAME` | 否 | `root` | 数据库用户名 |
| `DB_PASSWORD` | 否 | 空 | 数据库密码（内置 MySQL 首次初始化时若配置了此值，会同步设为内置 `root` 密码） |

### 2. Steam Web API、UDP A2S_INFO 与腾讯云 COS 配置（页面「配置设置」中按用户维护）

> 已迁移至系统页面 **「配置设置」** 中按登录用户独立配置，不再通过环境变量全局配置（密钥类字段只写不回显，留空保存保留原值）：
> - **Steam Web API**：在 [Steam 官方申请页面](https://steamcommunity.com/dev/apikey) 获取 `Steam API Key`，`API 基地址` 默认为 `https://api.steampowered.com`（支持填入自建反代域名及可选 HTTP 代理）。若服务器全部使用 `单 A2S_INFO` 模式，可不配置 Steam API Key。
> - **UDP A2S_INFO 直连查服**：用于 `单 A2S_INFO` 直连或 `优先 Steam API → A2S_INFO` 未命中时的兜底查询，支持按用户设置单次超时时间（默认 `3000` 毫秒）与失败重试次数（默认 `2` 次）。
> - **为什么配置了高防 / BGP 转发 IP 时 Steam Web API 查不到数据？**
>   Steam Web API（`GetServerList`）只记录游戏服务器向 Valve Master Server 上报心跳时的**后端源站出网 IP**；当服务器接入高防 IP、BGP 转发或端口转发时，玩家连接使用的是转发入口 IP，与源站上报给 Steam 的出网 IP 不一致，导致按高防 IP 调 Steam Web API 查不到结果。此时只需将该地址设为 **「优先 Steam API → A2S_INFO」** 或 **「单 A2S_INFO」**，系统即可直接向高防 `ip:port` 发送 UDP `A2S_INFO` 查询（需高防节点放行对应端口的 UDP 转发）。
> - **腾讯云 COS**：可选配置；未配置时在「地图信息」页面无法上传图片，但不影响正常保存地图与定时推送（推送时不展示图片）。

**腾讯云 COS 获取与配置步骤：**

1. **创建存储桶并获取「存储桶名称 / 所属地域 / 公网访问域名」**
   - 登录 [腾讯云 COS 控制台](https://console.cloud.tencent.com/cos) → **存储桶列表** → **创建存储桶**。
   - **访问权限**建议选择 **公有读私有写**（用于前端预览与 QQ 群消息推送展示地图图片）。
   - 创建后进入存储桶 **概览** 页：
     - **存储桶名称**：格式为「桶名-APPID」，例如 `cos-1256088358`。
     - **所属地域**：括号内的英文标识，例如 `ap-beijing`、`ap-shanghai`、`ap-guangzhou`。
     - **公网访问域名**：`https://<存储桶名称>.cos.<地域>.myqcloud.com`，或你绑定的自定义 CDN 域名（**末尾不要带 `/`**）。
2. **配置跨域访问 CORS（重要，否则前端上传图片会失败）**
   - 在存储桶左侧菜单进入 **安全管理 → 跨域访问 CORS 设置 → 添加规则**：
     - **来源 Origin**：填写你的系统访问域名/地址（例如 `http://你的服务器IP:8080`，或测试阶段填 `*`）。
     - **操作 Methods**：至少勾选 `GET`、`PUT`、`HEAD`。
     - **Allow-Headers**：填 `*`。
     - **Expose-Headers**：填 `ETag`。
3. **获取「SecretId」与「SecretKey」**
   - 登录 [腾讯云访问管理 CAM](https://console.cloud.tencent.com/cam/capi) → **API 密钥管理**，查看或新建密钥获取 `SecretId` 与 `SecretKey`。
   - 生产环境建议在 CAM 新建子用户，仅授予 COS 对应存储桶的读写权限后再生成子用户密钥。

### 3. QQ 机器人与运行参数（可选）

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
