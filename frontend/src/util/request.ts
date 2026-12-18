import axios, { type AxiosRequestConfig, type AxiosResponse } from 'axios'

import router from '@/router'
import { useTokenStore } from '@/store/token'

/**
 * 业务状态码，与后端 cn.qiufengluoyue.common.ResultCode 一一对应。
 * 后端只在响应体的 code 里表达业务结果，HTTP 状态码保持默认的 200，
 * 因此判定成功与否必须看 body.code，不能看 response.status。
 */
export const ApiCode = {
  OK: 200,
  /** 业务校验失败：账号或密码错误、参数不合法、账号重复等 */
  BIZ_ERROR: 400,
  /** 未登录 / token 失效，请求层会清 token 并跳登录页 */
  UNAUTHORIZED: 401,
  /** 角色或权限码不足 */
  FORBIDDEN: 403,
  /** 后端未预期异常 */
  SERVER_ERROR: 500,
  /** 前端本地错误：网络不通、超时等，不是后端返回的码 */
  NETWORK_ERROR: -1,
} as const

/** 后端统一响应体（cn.qiufengluoyue.common.Result） */
export interface ApiResult<T = unknown> {
  code: number
  msg: string
  data: T
}

/** 后端通用分页出参（cn.qiufengluoyue.vo.PageResult） */
export interface PageResult<T> {
  records: T[]
  total: number
  current: number
  size: number
}

/** 业务/网络错误统一抛出的类型，调用方可以按需捕获 code */
export class RequestError extends Error {
  readonly code: number

  constructor(code: number, message: string) {
    super(message)
    this.name = 'RequestError'
    this.code = code
  }
}

const service = axios.create({
  // 开发环境由 vite 代理转发到后端；随后端一起打包时通过 .env.production 置空直接请求同源接口
  baseURL: import.meta.env.VITE_API_BASE_URL ?? '/api',
  timeout: 10_000,
})

/**
 * 本轮登录失效是否已经处理过。并发的多个请求会各自返回 401，
 * 清 token、跳登录、弹提示只需要由第一个 401 做一次，后面几个静默 reject。
 */
let handledUnauthorized = false

service.interceptors.request.use(
  (config) => {
    const tokenStore = useTokenStore()
    if (tokenStore.isLogin) {
      // 本地还带着 token，说明用户已经重新登录过，下一轮失效要能重新提示一次
      handledUnauthorized = false
      config.headers[tokenStore.tokenName] = tokenStore.tokenValue
    }
    return config
  },
  (error: unknown) => Promise.reject(error),
)

// ElMessage 由 unplugin-auto-import 自动注入（含样式），不要在这里手写 import

/** 相同文案的合并窗口：一页里多个请求同时失败时只留一条提示 */
const DEDUPE_WINDOW_MS = 3_000
const recentNotices = new Map<string, number>()

/**
 * 唯一的失败提示出口：同一条文案在 DEDUPE_WINDOW_MS 内只弹一次。
 * 一个页面往往会并发发好几个请求（列表、下拉、me()），token 失效时它们会各自
 * 走到这里，不去重就会出现一模一样的提示叠在一起。
 */
function notify(message: string) {
  const now = Date.now()
  recentNotices.forEach((at, key) => {
    if (now - at > DEDUPE_WINDOW_MS) {
      recentNotices.delete(key)
    }
  })
  const last = recentNotices.get(message)
  if (last !== undefined && now - last < DEDUPE_WINDOW_MS) {
    return
  }
  recentNotices.set(message, now)
  ElMessage.error(message)
}

function isApiResult(value: unknown): value is ApiResult {
  return (
    typeof value === 'object' &&
    value !== null &&
    'code' in value &&
    typeof (value as ApiResult).code === 'number'
  )
}

/** 登录态失效：清掉本地 token，并把用户送回登录页（带上原地址，登录成功后回跳） */
function redirectToLogin() {
  useTokenStore().clearToken()
  const current = router.currentRoute.value
  if (current.name !== 'login') {
    void router.replace({ name: 'login', query: { redirect: current.fullPath } })
  }
}

/**
 * 统一的失败出口：401 先跳登录，再弹提示并生成 RequestError。
 * 提示只在这里弹一次，调用方拿到 reject 后不需要再提示。
 */
function fail(code: number, message: string): RequestError {
  if (code === ApiCode.UNAUTHORIZED) {
    // 已经处理过一轮失效了（同一批并发请求里后面回来的那几个），不再清跳弹
    if (handledUnauthorized) {
      return new RequestError(code, message)
    }
    handledUnauthorized = true
    redirectToLogin()
    notify(message)
    return new RequestError(code, message)
  }
  notify(message)
  return new RequestError(code, message)
}

/**
 * HTTP 层错误：只可能来自框架默认行为（404 未匹配路由、405 方法不符、容器级 5xx）
 * 或网络问题；业务失败现在都是 HTTP 200，走响应拦截器的成功分支。
 */
function toRequestError(error: unknown): RequestError {
  if (!axios.isAxiosError(error)) {
    return fail(ApiCode.NETWORK_ERROR, String(error))
  }
  if (error.code === 'ECONNABORTED') {
    return fail(ApiCode.NETWORK_ERROR, '请求超时，请稍后重试')
  }
  const response: AxiosResponse<ApiResult> | undefined = error.response
  if (!response) {
    return fail(ApiCode.NETWORK_ERROR, '网络异常或服务未启动，无法连接后端')
  }
  // 万一是带 code 的响应体，仍以业务码为准
  const body = response.data
  if (isApiResult(body) && body.code !== ApiCode.OK) {
    return fail(body.code, body.msg || '请求失败')
  }
  const status = response.status
  if (status === ApiCode.UNAUTHORIZED) {
    return fail(ApiCode.UNAUTHORIZED, '未登录或登录已过期')
  }
  return fail(status, `请求失败（HTTP ${status}）`)
}

service.interceptors.response.use(
  (response: AxiosResponse<ApiResult>) => {
    const body = response.data
    // 非 Result 结构（静态资源、后端直出文件等）原样透出
    if (!isApiResult(body)) {
      return response
    }
    if (body.code === ApiCode.OK) {
      return response
    }
    return Promise.reject(fail(body.code, body.msg || '请求失败'))
  },
  (error: unknown) => Promise.reject(toRequestError(error)),
)

/** 只取业务数据，调用方拿到的是 Result.data */
function unwrap<T>(response: AxiosResponse<ApiResult<T>>): T {
  return response.data.data
}

export function get<T>(
  url: string,
  params?: Record<string, unknown>,
  config?: AxiosRequestConfig,
): Promise<T> {
  return service.get<ApiResult<T>>(url, { params, ...config }).then(unwrap)
}

export function post<T>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<T> {
  return service.post<ApiResult<T>>(url, data, config).then(unwrap)
}

export function put<T>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<T> {
  return service.put<ApiResult<T>>(url, data, config).then(unwrap)
}

/** 名字与 HTTP 方法对齐；del 是保留字，所以不叫 delete */
export function del<T>(url: string, config?: AxiosRequestConfig): Promise<T> {
  return service.delete<ApiResult<T>>(url, config).then(unwrap)
}
