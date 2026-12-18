import { del, get, post, put, type PageResult } from '@/util/request'

/** 刷新凭证要后端真的去打一次 QQ 接口，超时按外网调用的量级给 */
const RELOAD_TIMEOUT = 30_000

/** 与后端 cn.qiufengluoyue.vo.BotConfigVO 对应；出参没有 appSecret，密钥只写不读 */
export interface BotConfigItem {
  id: number
  name: string
  appId: string
  remark: string | null
  createUserId: number | null
  /** LocalDateTime 序列化后的 ISO 字符串，如 2026-10-12T17:20:30 */
  createTime: string | null
}

/** 与后端 cn.qiufengluoyue.dto.BotConfigRequest 对应；id 为空表示新增 */
export interface BotConfigPayload {
  id?: number | null
  name: string
  appId: string
  /** 新增必填；编辑时留空表示沿用原值，所以这里可选 */
  appSecret?: string
  remark?: string
}

/** 列表查询条件：id 精确、name 模糊 */
export interface BotConfigQuery {
  id?: string
  name?: string
  current?: number
  size?: number
}

/** 与后端 cn.qiufengluoyue.vo.BotInstanceVO 对应：机器人运行期实例的状态，同样不带 AppSecret */
export interface BotInstanceItem {
  botId: number
  name: string
  appId: string
  /** READY 就绪 / NOT_READY 未就绪（凭证有问题或取 token 失败）/ NOT_RUNNING 进程里还没有实例 */
  status: 'READY' | 'NOT_READY' | 'NOT_RUNNING'
  statusText: string
  /** 最近一次失败原因，就绪时为 null */
  lastError: string | null
  /** 手上 access_token 的过期时间，没取到 token 时为 null */
  tokenExpireTime: string | null
  lastRefreshTime: string | null
  registeredTime: string | null
}

/** 空串和 undefined 都不该出现在 query 里，否则后端会当成条件或多一个空参数 */
function toParams(query: BotConfigQuery): Record<string, unknown> {
  const id = (query.id ?? '').trim()
  const name = (query.name ?? '').trim()
  // ID 输入框允许边打字边过滤，非纯数字就当没填，避免后端类型转换报错
  const idNumber = /^\d+$/.test(id) ? Number(id) : undefined
  return {
    id: idNumber,
    name: name || undefined,
    current: query.current ?? 1,
    size: query.size ?? 10,
  }
}

export const botConfigApi = {
  page: (query: BotConfigQuery) =>
    get<PageResult<BotConfigItem>>('/bot-config/page', toParams(query)),
  create: (payload: BotConfigPayload) => post<BotConfigItem>('/bot-config', payload),
  update: (payload: BotConfigPayload) => put<BotConfigItem>('/bot-config', payload),
  remove: (id: number) => del<void>(`/bot-config/${id}`),
  /** 只读进程内注册表，后端不会因此打 QQ，所以用默认超时 */
  instances: () => get<BotInstanceItem[]>('/bot-config/instances'),
  /** 刷新凭证会真的去取一次 token，给足超时，别让默认值把请求掐了 */
  reloadInstance: (id: number) =>
    post<BotInstanceItem>(`/bot-config/${id}/instance/reload`, undefined, { timeout: RELOAD_TIMEOUT }),
}
