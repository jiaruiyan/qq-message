import { del, get, post, put, type PageResult } from '@/util/request'
import type { ServerTargetItem } from '@/util/addr'

/** 与后端 cn.qiufengluoyue.vo.ServerGroupVO 对应 */
export interface ServerGroupItem {
  id: number
  name: string
  serverIpList: ServerTargetItem[]
  remark: string | null
  createUserId: number
  createTime: string | null
  updateTime: string | null
}

/** 与后端 cn.qiufengluoyue.dto.ServerGroupRequest 对应；id 为空表示新增 */
export interface ServerGroupPayload {
  id?: number | null
  name: string
  serverIpList: ServerTargetItem[]
  remark?: string
}

export interface ServerGroupQuery {
  keyword?: string
  current?: number
  size?: number
}

function toParams(query: ServerGroupQuery): Record<string, unknown> {
  const keyword = (query.keyword ?? '').trim()
  return {
    keyword: keyword || undefined,
    current: query.current ?? 1,
    size: query.size ?? 10,
  }
}

export const serverGroupApi = {
  page: (query: ServerGroupQuery) =>
    get<PageResult<ServerGroupItem>>('/server-group/page', toParams(query)),
  options: () => get<ServerGroupItem[]>('/server-group/options'),
  create: (payload: ServerGroupPayload) => post<ServerGroupItem>('/server-group', payload),
  update: (payload: ServerGroupPayload) => put<ServerGroupItem>('/server-group', payload),
  remove: (id: number) => del<void>(`/server-group/${id}`),
}
