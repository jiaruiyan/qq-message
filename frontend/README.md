# QQ Message 前端

Vue 3 + TypeScript + Vite + Element Plus + Vue Router + Pinia + axios，包管理器为 pnpm。

## 环境要求

- Node.js ≥ 20（开发使用 v22）
- pnpm ≥ 10

## 常用命令

```bash
pnpm install      # 安装依赖
pnpm dev          # 开发服务器，默认 http://localhost:5173
pnpm typecheck    # 只做类型检查（vue-tsc；依赖已生成的 src/types/*.d.ts）
pnpm build        # 类型检查 + 生产构建，产物在 dist/
pnpm preview      # 本地预览构建产物
```

## 目录结构

```
frontend/
├─ index.html
├─ vite.config.ts          # @ 别名、开发端口、/api 代理（含 rewrite）
├─ tsconfig.app.json       # 与 vite 别名对应的 paths 配置
└─ src/
   ├─ main.ts              # 装配 pinia（+ 持久化插件）与 router
   ├─ App.vue              # 默认布局（顶栏 + router-view + 页脚），登录页走 blank 布局
   ├─ router/index.ts      # 路由表、requiresAuth 守卫、标题设置
   ├─ views/
   │  ├─ home/index.vue    # 首页
   │  ├─ login/index.vue   # 登录页
   │  └─ common/           # 通用页面：about/、not-found/
   ├─ api/
   │  ├─ login/index.ts    # 登录页专用接口（与 views/login 对应）
   │  └─ common/auth.ts    # 通用接口：me/logout/status
   ├─ util/request.ts      # axios 实例：baseURL、token 请求头、统一错误处理、401 跳登录
   ├─ store/token.ts       # token store，持久化到 localStorage
   ├─ styles/global.css    # 全局样式
   └─ types/               # unplugin 生成的类型声明，需要提交到仓库
```

页面与接口目录一一对应：`views/<页面>/index.vue` ↔ `api/<页面>/index.ts`；不属于某个具体页面的（通用接口、关于/404 页）放各自的 `common/` 下。新增页面时按同样的形状建目录；出现可复用组件时再新建 `src/components/`（目前没有，故未列出）。

## 与后端联调

`vite.config.ts` 把 `/api` 代理到 `http://localhost:8080`，并用 `rewrite` 去掉 `/api` 前缀——后端 controller 直接挂在 `/auth`、`/user` 下且没有配 `server.servlet.context-path`，不 rewrite 会变成 `/api/auth/login` 而 404。生产环境由部署侧（Nginx 等）做同样的转发。

请求统一走 `src/util/request.ts`（axios 实例，`baseURL: '/api'`，超时 10s）：

```ts
import { get, post } from '@/util/request'

const list = await get<UserVO[]>('/user/list', { page: 1 })
await post<LoginResult>('/auth/login', { account, password })
```

业务接口按 controller 收敛到 `src/api/*.ts`，页面只 import 这些函数，例如首页的自检卡片用的就是 `@/api/auth`。

拦截器约定（后端 `Result` 的 `code` 与 HTTP 状态码一致，所以非 200 会从 error 分支进来）：

- 请求拦截：`tokenStore.isLogin` 时把 token 塞进 `satoken` 请求头（头名取自后端 `sa-token.token-name`，登录响应里的 `tokenName` 会覆盖默认值）。
- 响应拦截：弹出 `ElMessage.error(msg)` 并抛出 `RequestError`；401 时 `clearToken()` 并 `router.replace('/login?redirect=原地址')`，超时和断网分别给中文提示。
- 页面里想区分具体错误可 `catch` 后读 `err.code`；不关心就不处理，提示已经给过了。

## Pinia 与 token 持久化

`main.ts` 里 `createPinia().use(piniaPluginPersistedstate)`，且必须在 `app.use(router)` 之前，方便守卫使用 store。

`src/store/token.ts` 用 options 风格定义，`persist: { key: 'qq-message:token', storage: localStorage }`：

```ts
const tokenStore = useTokenStore()
tokenStore.setToken(loginResult.tokenValue, loginResult.tokenName) // 登录后写入，自动落 localStorage
tokenStore.isLogin          // getter
tokenStore.clearToken()     // 退出登录，localStorage 同步清空
```

刷新页面时插件会把 localStorage 里的 state 注回 store，所以请求头里的 token 不会丢。注意 token 存在 localStorage 意味着 XSS 可以直接读取，后端已把 `active-timeout` 设为 -1（不自动过期），真要收紧可以改成 sessionStorage 或后端下发 HttpOnly Cookie。

## Element Plus 按需引入

官方推荐的方案：`unplugin-vue-components` 负责模板里的 `<el-xxx>` 组件，`unplugin-auto-import` 负责 `ElMessage` / `ElMessageBox` 这类函数式 API，两者都配 `ElementPlusResolver` 自动注入对应样式，因此 `main.ts` 里不再 `app.use(ElementPlus)`，也不再引 `element-plus/dist/index.css`。

体积对比（`pnpm build`）：

| 方案 | JS 总量 | CSS 总量 |
| --- | --- | --- |
| 全量引入 | 1163 kB / gzip 366 kB | 361 kB / gzip 48 kB |
| 按需引入 | 511 kB / gzip 182 kB（含 axios + pinia，含懒加载页） | 167 kB / gzip 22 kB |

写代码时注意三点：

1. 模板里直接用 `el-*`，不要手写 `import { ElButton }`；`src/types/components.d.ts` 由插件生成，为 IDE 和 `vue-tsc` 提供类型，首次运行 `pnpm dev` 或 `pnpm build` 后才会出现，需提交。
2. `ElMessage`、`ElMessageBox` 同样**不要显式 import**，交给 auto-import 才能带上样式；只需类型时写 `import type { FormInstance, FormRules } from 'element-plus'`（类型导入会被擦除，不影响产物）。
3. 图标 `@element-plus/icons-vue` 不走这套 resolver，按需在文件里 `import { Promotion } from '@element-plus/icons-vue'` 使用，不要全量注册成全局组件（那会把整套图标打进首屏）。

中文语言包通过 `App.vue` 根节点的 `<el-config-provider :locale="zhCn">` 提供，`zhCn` 从 `element-plus/es/locale/lang/zh-cn` 引入。

## 路由与登录

HTML5 history 模式，所有路由都是懒加载（既按页面拆 chunk，也避免路由表和请求层互相 import 形成循环）。

- `meta.requiresAuth`：未登录访问会被送到 `/login?redirect=原地址`，登录成功后 `router.replace` 回跳。目前首页和关于页设了该标记，404 页保持公开；不想鉴权就把对应路由的标记去掉。
- `meta.layout`：`blank` 时 `App.vue` 只渲染 `router-view`（登录页不带顶栏页脚），默认走带导航的布局。
- 已登录再访问 `/login` 会直接回首页。
- 部署到子目录时改 `vite.config.ts` 的 `base`，`createWebHistory(import.meta.env.BASE_URL)` 会自动跟随；服务端需要把未匹配的路径回退到 `index.html`。
