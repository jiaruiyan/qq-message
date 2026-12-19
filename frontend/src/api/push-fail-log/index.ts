import { del, get, type PageResult } from '@/util/request'

/** 与后端 cn.qiufengluoyue.vo.PushFailLogVO 对应 */
export interface PushFailLogItem {
  id: number
  createUserId: number
  userAccount: string | null
  userName: string | null
  botId: number
  botName: string | null
  taskId: number | null
  taskName: string | null
  /** TASK = 定时推送，TEST = 测试推送 */
  pushType: 'TASK' | 'TEST' | string
  groupOpenid: string
  groupName: string | null
  serverAddr: string | null
  serverName: string | null
  mapName: string | null
  errorMsg: string
  createTime: string | null
}

export interface PushFailLogUserOption {
  id: number
  account: string
  name: string | null
}

export interface PushFailLogBotOption {
  id: number
  name: string
  appId: string | null
  createUserId: number
  deleted: boolean
}

export interface PushFailLogTaskOption {
  id: number
  name: string
  botId: number | null
  createUserId: number
  deleted: boolean
}

export interface PushFailLogOptions {
  users: PushFailLogUserOption[]
  bots: PushFailLogBotOption[]
  tasks: PushFailLogTaskOption[]
}

export interface PushFailLogFilter {
  userId?: number
  botId?: number
  taskId?: number
  pushType?: string
  keyword?: string
}

export interface PushFailLogQuery extends PushFailLogFilter {
  current?: number
  size?: number
}

function toFilterParams(filter: PushFailLogFilter): Record<string, unknown> {
  const keyword = (filter.keyword ?? '').trim()
  const pushType = (filter.pushType ?? '').trim()
  return {
    userId: filter.userId ?? undefined,
    botId: filter.botId ?? undefined,
    taskId: filter.taskId ?? undefined,
    pushType: pushType || undefined,
    keyword: keyword || undefined,
  }
}

function toPageParams(query: PushFailLogQuery): Record<string, unknown> {
  return {
    ...toFilterParams(query),
    current: query.current ?? 1,
    size: query.size ?? 10,
  }
}

export const pushFailLogApi = {
  page: (query: PushFailLogQuery) =>
    get<PageResult<PushFailLogItem>>('/push-fail-log/page', toPageParams(query)),
  options: () => get<PushFailLogOptions>('/push-fail-log/options'),
  remove: (id: number) => del<void>(`/push-fail-log/${id}`),
  clear: (filter: PushFailLogFilter) =>
    del<number>('/push-fail-log/clear', { params: toFilterParams(filter) }),
}
