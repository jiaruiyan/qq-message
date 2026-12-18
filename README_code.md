# SpringBoot 模板项目

个人 Spring Boot 后端模板，开箱即用，包含常用基础设施配置。

## 技术栈

- Java 21 + Spring Boot 4.1.x（Web MVC，容器使用 Jetty）
- Sa-Token 1.46（登录鉴权，Header 传 token）+ BCrypt 密码哈希
- MyBatis-Plus 3.5.x（分页插件 + 乐观锁插件 + 逻辑删除）
- MySQL（mysql-connector-j）+ HikariCP 连接池
- fastjson2 2.0.x（只用于项目内部的 JSON 读写：库里那几列文本 + 群成员接口报文解析；接口出参仍由 Boot 的 Jackson 序列化）
- Simple Robot 5.0.0-Alpha2（simbot Core + QQ 组件，负责 QQ 开放平台的鉴权、HTTP 调用与 WebSocket 网关）
- Lombok

## 目录结构

```
src/main/java/cn/qiufengluoyue
├── Application.java          # 启动类（@MapperScan 扫描 mapper 包）
├── common                    # Result 统一响应、BizException、RoleConstant
├── config
│   ├── MyBatisPlusConfig.java  # 分页/乐观锁插件、MyBatis 配置
│   ├── MyConfig.java           # 全局 CORS 配置（可通过 app.cors.allowed-origins 配置）
│   ├── PasswordConfig.java     # BCrypt PasswordEncoder
│   ├── SaTokenConfigure.java   # Sa-Token 拦截器与放行白名单
│   └── StpInterfaceImpl.java   # Sa-Token 角色/权限数据源（查 user 表）
├── controller
│   ├── AuthController.java      # 登录/登出/me（注册接口已注释掉）
│   ├── BotConfigController.java # 机器人配置增删改查（按登录人收口数据范围）
│   ├── BotGroupController.java  # 机器人所在群的查询、群信息重拉、网关连接状态
│   └── TaskController.java      # 定时任务增删改查 + 通知配置的群/成员/测试推送（corn 只校验不调度）
├── bot                       # 机器人运行对象：注册表、单台运行对象（simbot Application/QGBot + 状态）、
│                             #   QQ 群信息/成员/发消息出口、群事件监听
├── handler
│   └── GlobalExceptionHandler.java  # 鉴权/业务异常统一转成 HTTP 200 + body code
├── service
│   ├── QqBotApiService(.Impl)   # QQ 开放平台业务出口：群信息、群成员、发群消息（转调 bot 里的运行对象）
│   └── BotGroupService(.Impl)   # bot_group 表：群事件写状态（先查再改、撞唯一索引就回读再改）+ 列表查询
├── util
│   └── JsonUtil.java            # fastjson2 门面：库里那几列 JSON 文本的读写 + 群成员报文解析（Web 层出参仍是 Boot 的 Jackson）
└── po / mapper / dto / vo
src/main/resources/application.yml  # 主配置文件（含 sa-token 配置）
src/test/java/cn/qiufengluoyue
├── ApplicationTests.java       # 上下文加载测试
└── MyBatisPlusGenerator.java   # MyBatis-Plus 代码生成器（test 目录下运行 main 方法）
```

## 快速开始

1. 准备一个 MySQL 数据库。（Redis/Redisson 依赖当前在 `pom.xml` 里是注释状态，`util/DistributedLockUtil` 也已删除，本地不需要起 Redis；要用分布式锁时再放开依赖并补回工具类。）
2. 通过环境变量注入连接信息（不要写进配置文件提交到仓库）：

```bash
# Windows (PowerShell)
$env:DB_URL="jdbc:mysql://localhost:3306/your_db?serverTimezone=Asia/Shanghai&useUnicode=true&characterEncoding=utf-8&nullCatalogMeansCurrent=true"
$env:DB_USERNAME="root"
$env:DB_PASSWORD="your_password"

# Linux / macOS
export DB_URL="jdbc:mysql://localhost:3306/your_db?serverTimezone=Asia/Shanghai&useUnicode=true&characterEncoding=utf-8&nullCatalogMeansCurrent=true"
export DB_USERNAME="root"
export DB_PASSWORD="your_password"
```

3. 启动：

```bash
./mvnw spring-boot:run
```

## 登录鉴权（Sa-Token）

用 `sa-token-spring-boot4-starter` 做登录态与角色校验，鉴权入口是 `SaTokenConfigure` 注册的 `SaInterceptor`：除白名单（`/auth/login`、`/auth/register`、`/error`）外的接口都要求携带有效 token。密码用 BCrypt（`spring-security-crypto`，未引入 Spring Security 全家桶）。

| 接口 | 方法 | 说明 |
| --- | --- | --- |
| `/auth/register` | POST | 注册普通用户；**当前已在 `AuthController` 里注释掉，不对外提供** |
| `/auth/login` | POST | 账号密码登录，返回 `tokenName` / `tokenValue` |
| `/auth/me` | GET | 当前登录用户 |
| `/auth/logout` | POST | 退出，当前 token 立即失效 |
| `/auth/status` | GET | 登录态自查 |
| `/bot-config/page` | GET | 分页查询机器人配置，条件 `id`（精确）/ `name`（模糊）/ `current` / `size` |
| `/bot-config` | POST | 新增机器人配置，创建人记为当前登录用户 |
| `/bot-config` | PUT | 按 `id` 修改机器人配置 |
| `/bot-config/{id}` | DELETE | 逻辑删除（把 `del` 置 1，不物理删行） |
| `/task/page` | GET | 分页查询定时任务，条件 `id`（精确）/ `name`（模糊）/ `current` / `size` |
| `/task` | POST | 新增任务，创建人记为当前登录用户 |
| `/task` | PUT | 按 `id` 修改任务（创建人、创建时间不动） |
| `/task/{id}` | DELETE | 逻辑删除（把 `del` 置 1，不物理删行） |
| `/task/groups` | GET | 某个机器人可选的通知群，参数 `botId`；不写库，只读该机器人已存任务里配过的群 |
| `/task/group/check` | GET | 校验一个 `groupOpenid` 对这个机器人是否可用，并取回群名，参数 `botId` / `groupOpenid` |
| `/task/group/members` | GET | 群成员列表，作为 @ 人员候选，参数 `botId` / `groupOpenid` / `limit`（选填，默认 60，上限 300） |
| `/task/notification/test` | POST | 按传入的通知目标逐群发一条测试消息，**不落库**，逐群返回成功/失败 |
| `/bot-group/page` | GET | 分页查询机器人所在群，条件 `botId`（精确）/ `keyword`（群名模糊）/ `status`（true 在群、false 已退群） |
| `/bot-group/list` | GET | 这台机器人当前在的群（只读库、不查 QQ），给「选择通知群」的下拉当候选，参数 `botId` |
| `/bot-group/{id}/refresh` | POST | 对一行群记录重打一次群信息接口，把事件到达时缺的群名/成员数补上 |
| `/bot-group/gateway-states` | GET | WebSocket 网关状态：开关、订阅的 intents、每台机器人连接的状态与最后一次事件 |

机器人配置**登录即可访问，数据范围按登录人收口**：管理员看全部、能改删任意记录；普通用户只看得到自己创建的（`create_user_id`），改删别人的拿到 code 403。
建表脚本 `docs/sql/bot_config_mysql.sql`。校验规则见 `BotConfigServiceImpl`：名字与 AppId 必填（新增时 AppSecret 也必填），长度按列宽限制（100/60/60），备注选填最长 300；
**出参 `BotConfigVO` 里没有 appSecret**，密钥只写不读，编辑时 AppSecret 留空表示沿用原值、填了才覆盖；
未删除记录里 AppId 唯一（修改时排除自己），逻辑删除后同一个 AppId 可以重新添加，所以库里不加唯一索引。

任务（定时任务表 `task`）**同样是登录即可访问、数据范围按登录人收口**：管理员看全部、能改删任意任务；普通用户只看得到自己创建的（`create_user_id`），改删别人的拿到 code 403。
建表脚本 `docs/sql/task_mysql.sql`（列名沿用库里已有的 `corn`，那是 `cron` 的历史拼写）。校验规则见 `TaskServiceImpl`：
名字必填最长 200、`enable`/`gameType`/`botId` 必填；
`corn` 先按列宽限到 20 字符，再交给 Spring 的 `CronExpression` 判能否解析（Quartz 写法的 `?` 校验前换成 `*`，入库仍存原串）；
`botId` 必须指向存在的机器人，**非管理员只能绑自己创建的机器人**，否则等于把别人名下的机器人挂到自己任务上跑。

**三列列表在库里都是文本、在接口上都是结构化对象**，转换集中在 `util/JsonUtil`：
`server_ip_list` / `map_name_list` 存 JSON 数组（如 `["1.2.3.4:27015"]`），入参是 `List<String>`，必填、至少一条、每条去掉首尾空白后非空且不超 200 字符、去重后不超 50 条；
`notification_list` 存 JSON 数组，元素是 `dto/NotificationTarget`：`notificationGroup`（群 openid，必填，≤64）、`notification`（1 通知全员 / 0 不通知，只认这两个值，不传按 0）、
`notificationUser`（要 @ 的 `member_openid`，选填，最多 50 个），另有 `groupName` / `notificationUserName` 两个**纯回显**的快照字段（openid 人眼读不出来，QQ 的成员接口又在内邀阶段，把当时的群名和昵称一起存下才敢保证下次打开还能看懂配的是谁）；
同一个任务里**同一个群只能配一条**，最多 20 个群，整列 JSON 超过 2 万字符直接 400。
读取时容错：库里万一是历史的手工文本（一行一个或逗号分隔），`JsonUtil` 会按分隔符拆开返回，通知列解析不出来就当空配置，不让列表接口 500。
出参 `TaskVO` 里带了 `botName`（服务层按 `botId` 批量反查 `bot_config` 的名字，只取名字这一列，AppSecret 依旧不外泄）；机器人被删掉后 `botName` 为 null，前端显示"机器人已删除"。
连带效果：机器人是逻辑删除，删掉之后它名下任务再改（包括列表里的启用开关，走的也是整条修改接口）会拿到"绑定的机器人不存在"，得先把任务改绑到别的机器人。
这一组接口只做任务记录的增删改查，**没有调度执行**：`corn` 只校验合法性，不会真的按表达式跑起来。
前端的 corn 输入是 `frontend/src/components/CronInput.vue`：先选频率（每 N 秒 / 每 N 分钟 / 每小时 / 每天 / 每周 / 每月 / 自定义），再挑时间点，组件按六段拼好并实时显示字符数，超过 20 字（`task.corn` 列宽）当场标红。
秒级写成 `0/30 * * * * ?`、分钟级写成 `0 0/10 * * * ?`，两者都已验证 Spring 的 `CronExpression` 能解析（`?` 归一成 `*` 之后）。
它会试着把已有表达式反解回对应选项（编辑任务时能接着改），反解不回去的（`MON-FRI` 这种范围写法、`@daily` 宏、`0 0 12 1,15 * ?` 多选几号）一律落到"自定义"并原样保留，绝不偷偷改写用户给的值；能生成的写法里"日/周"永远只有一个被指定（另一个写 `?`），和后端 `?`→`*` 的归一化对得上。
任务弹窗里的另外几块也拆成了组件：`frontend/src/components/StringListInput.vue` 管 IP 列表和地图列表（一行一个输入框，可加可删，只剩一条时删除按钮点不动，v-model 就是 `string[]`）；
`frontend/src/components/NotificationTargets.vue` 管通知配置（一个群一行：选群 → 拉群成员 → 勾 @ 人员 → 可以先试发一条），**只有选了机器人之后才渲染**，因为群和成员都得拿这台机器人的凭证去 QQ 那边问。
行的增删都靠 emit 新数组给父表单，组件自己不改 `props.modelValue`；行的 v-for 用自增 key（`StringListInput`），删中间行不会出现"删掉的是上面那条"的错位。

## QQ 机器人开放平台对接

QQ 开放平台这一侧不再自己实现，统一交给 **Simple Robot（simbot）5.0.0-Alpha2**：
`simbot-core-jvm` + `simbot-component-qq-core-jvm` 负责取 access_token、所有 HTTP 接口和 WebSocket 网关，
`io.ktor:ktor-client-cio-jvm` 是它的 HTTP 引擎。本项目只保留 `bot/QqBotRuntime` 这一层薄封装，
`service/QqBotApiService` 对上层仍只暴露「群信息 / 群成员 / 发群消息」三个业务方法，入参只有 botId。

> 为什么不用 starter：simbot 的 Spring Boot starter 面向 Boot 3，本项目是 Boot 4.1，所以直接用
> `Applications.launchApplicationBlocking(Simple.INSTANCE, ...)` 手动安装 QQ 组件和 BotManager，
> 每台机器人起一个 Application（原因见下一节）。

配置只剩调用超时和网关开关，域名、取 token 的路径都收在 SDK 里：

```yaml
qq:
  bot:
    timeout-ms: ${QQ_BOT_TIMEOUT_MS:10000}
```

实际用到的 QQ 能力（都在 `bot/QqBotRuntime`）：

1. **取 access_token / 续期**：simbot 内部完成，本项目不再保存 token，也没有「提前 60 秒过期」的逻辑；
   页面上的 `tokenExpireTime` / `lastRefreshTime` 因此恒为 null，悬停提示写的是「token 由 SDK 自动维护」。
2. `GET /v2/groups/{group_openid}/info`：`bot.getGroupRelation().groupInfoBlocking(openid)`，拿群名和成员数。
3. `GET /v2/groups/{group_openid}/members`：simbot 这一版没有成员列表 API，本项目继承 `GetQQGuildApi<String>`
   拼同一路径、在 `buildUrl` 里追加 `cursor`，再 `bot.executeTextBlocking(api)` 取原始 JSON 交给 fastjson2 解析
   （`members[].member_openid/username/member_role/bot` + `next_cursor`；单页 30，最多翻 20 页防死循环）。
4. `bot.sendToBlocking(groupOpenid, 文本)`：主动发群消息。simbot 的消息回执没有消息 id，所以 `sendGroupText` 返回 null
   （前端不展示消息 id；按事件被动回复的 `msg_id` 窗口本项目没有用到）。
5. **错误翻译**在 `QqBotRuntime#describe/describeCode`：simbot 抛 `QQGuildApiException` 时取 `value`（错误码）和
   `description`，常见码翻成中文（10004 AppId 不对、100007 AppId 不合法、11253 无接口权限/白名单未开、
   40034101 机器人不在群、40034005 msg_id 过期、40054007 内容超长、40054010 含被禁链接、40011201 群 openid 不合法），
   其余保留官方 description 和错误码。异常统一转 `BizException`，所以 QQ 的失败也是 HTTP 200 + body code 400，前端照常弹提示。

**日志口径**：simbot 自己的日志会打网关连接/鉴权/事件派发；本项目的 INFO 只记业务节点
（运行对象已创建、网关会话已建立、入群/退群/群信息回查、发消息成功、启动失败原因），
AppSecret、`Authorization`、请求体、access_token 都不进日志，也不在任何出参里。
需要更细的排查时把 `logging.level.love.forte.simbot` 调成 DEBUG。

**@ 人怎么写**：发送接口的请求体没有单独的 at 字段，官方是「文本内嵌标签」——
`<qqbot-at-user id="member_openid" />`（`<@userid>` 那种写法官方标了即将弃用），通知全员是 `<qqbot-at-everyone />`，
拼正文的逻辑在 `TaskServiceImpl#buildContent`。要注意文档里明确 @ 全员"仅在文字子频道可用"，所以群聊里这个标签可能只是普通文本，
真要保证触达还得靠逐个 @。

**已知限制，别当成 bug**：

- QQ **没有**「获取机器人所在群列表」这种接口 —— 群相关的每个接口都得先知道 `group_openid`。
  所以弹窗里"选择群"的下拉候选来自**这台机器人已经保存的任务里配过的群**（`/task/groups`），
  第一次配某个群只能把 `group_openid` 粘进下拉（`allow-create`），回车后调群信息接口校验并补群名。
  自动累积群 openid 的来源也已经接上：下一节的 WebSocket 群事件写 `bot_group` 表，前端「选择通知群」的下拉
  读 `GET /bot-group/list`（机器人在群的行）排在前面，后面补这台机器人已保存任务里配过的群（`/task/groups`），
  按 `group_openid` 去重 —— 群事件还没收到、`bot_group` 还是空表时，行为和改之前一致。
  **第一次把机器人拉进一个新群时仍然要手粘 `group_openid`**：QQ 那边没有群列表接口，事件也没法先于入群发生。
- `group_openid` 是 QQ 给的 32 位串，**不是群号**，群里肉眼复制不到；填错就是 QQ 报错，前端会原样把错误码和 QQ 的提示弹出来。
- 「获取群成员列表」官方标注**内邀/白名单**（有的机器人拿 11253）；「获取机器人群内状态」同样白名单。
  拉不到成员时不拦配置，@ 人员的下拉允许手输 `member_openid`。
- 主动消息有频控（官方给的量级：单机器人 60/30 QPM、单群 20/QPM），测试按钮一次点很多群要留意。

## 机器人运行对象

每台配置好的机器人在进程内有一个**运行对象** `bot/QqBotRuntime`，由 `bot/QqBotRuntimeManager` 用
`ConcurrentHashMap<Integer botId, QqBotRuntime>` 管起来。运行对象内部是一整套 simbot Application + QGBot，
持有 appId/appSecret、当前状态、最后一次失败原因、网关连接信息和事件计数。

**为什么一台机器人一个 Application**：simbot 的 `QQGuildBotManager` 没有注销能力，同一个 manager 里重复注册
同一个 AppId 会留下互相打架的旧连接；所以换凭证、删配置时直接把整个 Application 取消，旧 token/session 一起消失。

生命周期四个点：

| 时机 | 行为 |
| --- | --- |
| 服务启动 | `@EventListener(ApplicationReadyEvent)` + 虚拟线程扫 `bot_config` 全量有效行，逐台建运行对象并异步启动；失败只记「未就绪」，不抛异常、不拖住启动。完成后打 `机器人运行对象注册表：已拉起 N 个，其中 M 个启动失败` |
| 新增/修改配置 | `BotConfigServiceImpl#create/update` 落库后调 `syncOnSaved`。凭证（appId + appSecret）没变就只更新名字，连接不动；凭证一变就停止旧 Application、新建并重启 —— 不需要等 token 自然过期 |
| 删除配置 | `unregister` 从注册表移除并 cancel Application |
| 调用时 | `require(botId)` 命中缓存直接用；缓存里没有（配置在别的进程里新建、或本进程还没扫到）就回源查库补建，查不到才报「机器人配置不存在或已被删除」 |

状态见 `bot/QqBotRunState`，接口出参里给的是 code：

| code | 含义 |
| --- | --- |
| `STARTING` | 启动中，Application 已建、正在连网关 |
| `READY` | 就绪，收到 simbot 的 `BotStartedEvent`（网关 READY/RESUMED） |
| `NOT_READY` | 未就绪，启动抛异常或连接失败，`lastError` 里是翻译过的原因 |
| `STOPPED` | 已被主动停止（换凭证、删配置） |
| `NOT_RUNNING` | 库里这台机器人当前进程还没有运行对象，下次调用会自动补建 |

接口两个，都在 `BotConfigController` 末尾，数据范围和其他 bot-config 接口一致（管理员看全部，普通用户只看自己创建的）：

- `GET /bot-config/instances` —— 列出运行状态，出参 `vo/BotInstanceVO`：`botId/name/appId/status/statusText/lastError/tokenExpireTime/lastRefreshTime/registeredTime`。
  名字和 appId 取库里的最新值，**没有 appSecret、也没有 access_token**；`tokenExpireTime`/`lastRefreshTime` 恒为 null（SDK 管理 token）。
  前端机器人列表用它渲染「实例状态」列（悬停看原因）和「刷新凭证」按钮。
- `POST /bot-config/{id}/instance/reload` —— 强制重建运行对象并重新连一次，接口内部最多等 15 秒拿启动结果；
  前端这个请求单独放宽到 30 秒超时。非本人创建的返回 403。

两条要注意的：

- 运行对象只在**本进程内存**里，多实例部署时各自互不共享、也不落库。更重要的是：同一个 AppId 在多个进程里各建一条
  网关长连接会互相抢会话，所以这套服务目前按**单实例**部署，扩容前要先解决机器人归属问题。
- AppSecret 明文只在运行对象内存里留一份（SDK 调用要它）。出参和日志的口径见上一节：`BotConfigVO` 和 `BotInstanceVO`
  都没有 appSecret 字段（密钥只写不读，改配置时留空表示沿用原来的），运行对象日志只打 botId、名字、状态和错误原因。

## 群事件接收（simbot 网关）与 bot_group 表

机器人**加入群之后拿不到群名**：QQ 没有「列出机器人在的群」这种接口（见上一节的已知限制）。
这一节解决的就是这件事 —— 机器人被拉进群时 QQ 会推一个 `GROUP_ADD_ROBOT` 事件，服务端收下事件、
按 `group_openid` 回打一次群信息接口，把「这台机器人在这个群里」的现状落到 `bot_group` 表。
事件通道是 **WebSocket 长连接**；握手、Identify、心跳、Resume、断线重连全部由 simbot 负责，
本项目不再手写网关报文（也就不用再操心 JDK WebSocket 的 `request(1)` 那类收帧问题）。

**事件监听**（`bot/QqBotEventBinder`）：每建好一个 Application，就给它注册一组**强类型监听**
（`EventListeners.block(事件类, (ctx, event) -> ...)`），并把这台机器人的 `QqBotRuntime` 直接带进闭包，
所以不需要再按机器人 id 分发：

| 监听的事件 | 作用 |
| --- | --- |
| `BotStartedEvent` | 网关 READY/RESUMED，状态从 `STARTING` 置为 `READY`，记 `connectedAt` |
| `QGGroupAddRobotEvent` | 入群，落 `bot_group` 并回查群名/成员数 |
| `QGGroupDelRobotEvent` | 退群，置 `status=0` |
| `QGGroupMsgReceiveEvent` / `QGGroupMsgRejectEvent` | 群消息接收开/关 |
| `QGGroupAtMessageCreateEvent` | @ 机器人消息，顺带发现群 |
| `QGGroupMemberAddEvent` / `QGGroupMemberRemoveEvent` | 成员变化，触发成员数回查（不在本地加减） |

每个处理器都先 `runtime.markEvent(事件名)` 记一笔，供 `gateway-states` 显示最后事件；业务处理抛出的异常一律吃掉，
只打 warn，不让单条事件弄断 SDK 的派发循环。

**intents / 分片**：simbot 通过 `botConfig.setIntentsValue(intents)` 和 `setShard(Shard.FULL)` 配置。
默认只订 `GROUP_AND_C2C_EVENT (1<<25)`，包含本项目要的 `GROUP_ADD_ROBOT`、`GROUP_DEL_ROBOT`、
`GROUP_MSG_RECEIVE`、`GROUP_MSG_REJECT`、`GROUP_AT_MESSAGE_CREATE`；
群成员进出（`GROUP_MEMBER_ADD` / `GROUP_MEMBER_REMOVE`）挂在 `GROUP_MEMBER_EVENT (1<<24)`，
不在默认订阅位里，需要时把 `qq.bot.ws.intents` 配成 `50331648`（两位或起来）。

`Shard.FULL` 就是单连接必须报的 `[0,1]`：如果报 `[0,4]` 却只连第 0 片，QQ 只会把第 0 片的事件推过来，
其余分片的事件永远收不到 —— 不报错、不丢连接，只是静默少事件。

`GROUP_ADD_ROBOT` 是**拉群那一刻推一次**，QQ 没有补拉接口。连接还没 READY，或者群不在服务范围（个人认证只支持自己当群主的群）时，
这次事件就永久丢了；验证时要先确认 `gateway-states` 里那台机器人是 `READY`，再把机器人移出群、重新拉进群。

**事件 → 表**的对应关系（`bot/QqBotEventBinder` 读事件，`service/impl/BotGroupServiceImpl` 落库，建表脚本 `docs/sql/bot_group_mysql.sql`）：

| 事件 | 事件体 | 落到 bot_group |
| --- | --- | --- |
| `GROUP_ADD_ROBOT` | `group_openid` / `op_member_openid` / `timestamp`(Unix 秒) | 没这行就插一行，有就把 `status` 置回 1、刷 `join_time`，并**清掉上一次的 `quit_time`**；随后回打群信息补 `group_name`/`member_count` |
| `GROUP_DEL_ROBOT` | 同上 | `status=0` + `quit_time`，**不删行**（重新被拉进群复用同一行，所以这张表没有 del 列） |
| `GROUP_MSG_RECEIVE` / `GROUP_MSG_REJECT` | 同上 | `msg_receive` 置 1/0；这两个事件也可能早于入群事件到达，所以顺带建行、补群名 |
| `GROUP_AT_MESSAGE_CREATE` | `group_openid`、消息正文等 | 顺带发现群：没这行就按 `source=MESSAGE` 补一行，群名等回查再补 |
| `GROUP_MEMBER_ADD` / `GROUP_MEMBER_REMOVE` | `group_openid` / `member_openid` | 本地加减数字会漂，所以收到就**重新回查一次群信息**；库里没这行就不凭空建 |

`(bot_id, group_openid)` 上有唯一索引，所有写入走「先查再改、找不到就插、撞唯一索引就回读再改」
（`BotGroupServiceImpl#touch`）—— QQ 文档明确同一消息可能重复推送，Resume 还会补发漏掉的事件，幂等必须做在写入这一层。
事件体里**只有 openid，没有群名**，群名和成员数靠 `GET /v2/groups/{group_openid}/info` 回查；
这个接口是白名单能力，拿 11253 时只打一行 warn、群名留空，页面据此显示「群名未同步」而不是报错。

**生命周期与开关**：一台机器人一条连接，跟着运行对象走 —— 运行对象建好（或页面点了「刷新凭证」）就启动，
配置删除就 cancel，服务退出用 `@PreDestroy` 逐个 stop。配置在 `application.yml`：

```yaml
qq:
  bot:
    ws:
      enabled: ${QQ_BOT_WS_ENABLED:true}     # 关掉只建 REST 客户端，bot_group 不再自己长数据
      intents: ${QQ_BOT_WS_INTENTS:33554432} # 1<<25 = GROUP_AND_C2C_EVENT
```

AppId/AppSecret 不完整的配置（比如开发库里那台还没补密钥的）仍会建运行对象，只是启动失败、停在 `NOT_READY`，
`lastError` 里给出原因，不会反复空跑重连刷日志。
连接状态看 `GET /bot-group/gateway-states`（`vo/QqGatewayStateVO`）：`enabled` / `intents` / `intentNames` 说明订了什么，
`connectionCount` + `connections[]` 每台机器人给 `status`（`STARTING/READY/NOT_READY/STOPPED`）、`lastError`、
`connectedAt`、`lastEventType`、`lastEventAt`、`receivedEvents`。**这里没有 token、没有 session_id、也没有事件正文**。

**断线重连由 simbot 负责**，本项目不再维护退避表、也不手写心跳。如果状态一直停在 `STARTING` 或变成 `NOT_READY`，
按顺序查：

1. `qq.bot.ws.enabled` 是否为 true，日志里有没有「运行对象已创建」和 simbot 的连接/鉴权日志；
2. 库里那台机器人的 AppId/AppSecret 是否完整（开发库里 id=1 可能还没补 secret，会直接失败）；
3. intents 里是否混进了无权限的位 —— 鉴权时传无权限的 intents，QQ 会直接关闭连接；
4. 开放平台后台「事件订阅与回调」是否选的 WebSocket（见下表）。

后台「事件订阅与回调」选 **WebSocket**：选 Webhook 时事件走回调地址，本项目没有实现回调入口，
表现是能拿到 READY 但收不到事件，而不是鉴权失败。

**开放平台后台的入口和要看的地方**（照官方「QQ Bot介绍与接入指南」，2026-12-02 按当前这版控制台核对）：

| 要看什么 | 在哪 | 和这个项目的关系 |
| --- | --- | --- |
| 事件接收方式 | 开发设置 →「事件订阅与回调」，直链 `https://q.qq.com/qqbot/#/developer/webhook-setting` | **必须选 WebSocket**。选 Webhook 就是把事件推到填写的 HTTPS 回调地址，本项目没有回调入口，等于什么都收不到；官方写明"切换后立刻生效" |
| 主体认证 / 服务范围 | `https://q.qq.com/#/apps` → 选中机器人 →「服务范围」 | 官方规则：**未认证**只能加到自己是群主/管理员的群；**个人认证**暂不支持公开服务、机器人进群上限 2000；**企业认证**才能把「允许被添加到任意群聊使用」打开。所以个人开发者测试时，测试群必须是你自己建的/当群主的群，加别人的群不生效 |
| 白名单群聊 | 「服务范围」→ 群聊 →「管理白名单群」 | 「允许机器人被添加到任意群聊使用」关闭时，只有白名单里的群能使用。开发期最省事的是把测试群加进白名单，或直接用自己当群主的群 |
| 内部体验号码 | 开发设置 →「内部体验号码」，最多 20 个 QQ 号 | 配置后不受服务范围限制。测试用的 QQ 号（群主、要 @ 机器人的人）建议先加进来 |
| 服务器 IP 白名单 | 开发设置 →「服务器 IP 白名单」，单个 IPv4、最多 50 条 | 只影响**别人能不能调你的服务 / 你的出口 IP 能不能调 OpenAPI**。设了白名单但本机出口 IP 不在里面时，ws 可能连不上、群信息回查也会失败；不设置则是全部允许（开发期更省事） |
| 事件订阅权限 | 当前控制台**没有这个入口，也不需要单独申请** | `1<<25` 随 QQ 群场景可用。只有收帧、连接都正常仍拿不到 READY 时才走「QQ 机器人反馈助手」 |

**迁移前后已经验证过的**：迁移前（2026-10-13 假凭证 + 2026-12-02 真凭证）用手写连接打过
`GET /gateway`、WebSocket 握手，第一条帧是 `{"op":10,"d":{"heartbeat_interval":41250}}`（心跳间隔现算，**不能写死 45 秒**），
并用 botId=1 的真凭证拿到过 `t=READY`；这段历史只用于说明平台侧行为，相关手写实现已在迁移中删除。
迁移到 simbot 后，生产代码由 `BotStartedEvent` 驱动进入 `READY`，**运行时复核还没做**：
2026-12-02 本机连不上开发库（`192.168.2.8:3306` 不可达），启动扫描直接失败，
需要回到能连库的网络后再确认「运行对象已创建 → 网关会话已建立 → 移出/拉进群落 `bot_group`」这条链路。

**发消息仍然走 HTTP**：QQ 的机器人网关不提供通过 websocket 发消息，所以发消息走 simbot 的 REST 通道
（`sendToBlocking`）；按事件被动回复要用事件体里的 `id` 当 `msg_id`，本项目目前只用主动消息。

## 统一响应约定

所有接口都由 `Result` 包装：`{ "code": 200, "msg": "success", "data": ... }`。

**项目里有两套 JSON 处理，分工是刻意的**：接口出参的序列化走 Spring Boot 自带的 Jackson（没有注册 fastjson2 的
`HttpMessageConverter`），所以 `Result` 的结构、`LocalDateTime` 的 ISO 格式（`2026-10-13T11:42:58`）都是框架默认行为，
前端按这个格式切字符串的逻辑不用改；而**项目自己手写的 JSON 读写全部走 fastjson2**，收在 `util/JsonUtil` 一个门面上 ——
包括库里那三列文本（`server_ip_list` / `map_name_list` / `notification_list`）的绑定，以及群成员接口的报文解析
（simbot 只把原始 JSON 交回来，`members` / `next_cursor` 由本项目读）。
两边不要混用：新代码别再手写 `ObjectMapper`/`JsonNode`，直接调 `JsonUtil`。
一个可观察的差别：fastjson2 默认**不写值为 null 的字段**（Jackson 会写成 `"x":null`），所以存进库的 JSON 更短，
读回来缺字段就是 null，行为等价；但要是哪天把 Web 层也换成 fastjson2，前端对 null 字段和时间格式的解析得一起过一遍。

**HTTP 状态码保持默认的 200，业务结果只看响应体的 `code`**（取值见 `common/ResultCode.java`，沿用 HTTP 语义数字便于阅读）：

| body code | 含义 | 触发场景 | 前端行为 |
| --- | --- | --- | --- |
| 200 | 成功 | 正常返回 | 取 `data` |
| 400 | 业务校验失败 | 账号或密码错误、参数不合法、账号重复、请求体 JSON 解析失败 | 弹出 `msg` |
| 401 | 未登录 / token 失效 | Sa-Token `NotLoginException` | 清 token 并跳登录页（带 `redirect`） |
| 403 | 权限不足 | `@SaCheckRole` / `@SaCheckPermission` 未通过 | 弹出 `msg` |
| 500 | 服务异常 | 未预期异常，`msg` 不透出内部信息 | 弹出 `msg` |

框架自身的行为不做改写：请求方法不符保留 **HTTP 405**（响应体仍是 `Result`，code=405），未匹配到路由保留 **HTTP 404**（响应体同样是 `Result`，code=404，由 `NoResourceFoundException` 分支给出，避免被兜底分支误报成 500）。这类非 200 的 HTTP 状态码由前端 `util/request.ts` 按状态码兜底提示。

前端用法（当前配置为**只从请求头读 token，不读 cookie**）：

```bash
# 1. 注册
curl -X POST localhost:8080/auth/register -H 'Content-Type: application/json' \
     -d '{"account":"alice","password":"Passw0rd123","name":"爱丽丝"}'

# 2. 登录，取 data.tokenValue
curl -X POST localhost:8080/auth/login -H 'Content-Type: application/json' \
     -d '{"account":"alice","password":"Passw0rd123"}'

# 3. 后续请求把头名（默认 satoken）带上
curl localhost:8080/auth/me -H 'satoken: <tokenValue>'
```

要点：

- 角色数据来自 `StpInterfaceImpl`：`user.is_admin = 1` 才有 `admin` 角色，所有人都有 `user` 角色。注册接口不接收 `isAdmin`，管理员只能在库里置位，否则任何人都能自提权。
- 密码列必须是 BCrypt 哈希（60 字符），建表脚本见 `docs/sql/user_mysql.sql`；`password` 列至少 `VARCHAR(60)`。历史明文密码无法转换，需要走重置密码。
- 登录失败统一返回"账号或密码错误"，不区分账号是否存在，避免账号枚举。
- 未引入 Redis 集成包时会话存在**进程内存**：重启即失效，多实例之间不共享。多实例部署需补 `sa-token-redis-*` / redisson 集成（配置项 `sa-token.*` 见 `application.yml`）。
- 前端 `frontend/vite.config.ts` 的代理默认打到 `http://localhost:8080`，要把页面连到别的端口（比如另一个测试后端）时用环境变量覆盖，不用改代码：`API_TARGET=http://localhost:8090 pnpm dev`。
- 鉴权链路没有自动化测试，改动后按上面的 curl 流程对本机启动的后端手工回归（`/auth/login` → `/auth/me` → 非管理员访问受限接口拿 403）。

## 代码生成器

运行 `src/test/java` 下的 `MyBatisPlusGenerator.main()`，按提示输入表名（多个用英文逗号分隔，输入 `all` 生成全部表）。连接信息同样读取 `DB_URL / DB_USERNAME / DB_PASSWORD` 环境变量。

生成内容：`po`（实体）、`mapper`（含 XML）、`service`、`controller`，启用 Lombok、链式模型、逻辑删除（`is_delete`）、字段自动填充（`created_time` / `updated_time`）。

## 配置说明

| 配置项 | 说明 |
| --- | --- |
| `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` | 数据库连接，均通过环境变量注入 |
| `app.cors.allowed-origins` | 允许跨域的前端来源，逗号分隔；默认 `*`（开发用），生产必须改为具体域名 |
| `mybatis-plus.global-config.db-config.logic-delete-field` | 逻辑删除字段（`is_delete`） |

## 测试

```bash
./mvnw test
```

注意：上下文加载测试需要能连上真实的 MySQL（通过环境变量提供连接信息）。
