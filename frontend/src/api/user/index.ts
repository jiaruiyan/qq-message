import { get, post, put } from '@/util/request'

export interface PageResult<T> {
  records: T[]
  total: number
  current: number
  size: number
}

/** 与后端 cn.qiufengluoyue.vo.UserVO 对应 */
export interface UserItem {
  id: number
  account: string
  name: string | null
  qq: string | null
  phone: string | null
  admin: boolean
  enabled: boolean
  createTime: string | null
}

export interface UserQuery {
  keyword?: string
  current: number
  size: number
}

/** 与后端 cn.qiufengluoyue.dto.CreateUserRequest 对应 */
export interface CreateUserPayload {
  account: string
  password: string
  name?: string | null
  qq?: string | null
  phone?: string | null
  isAdmin: boolean
}

export const userApi = {
  page: (params: UserQuery) => get<PageResult<UserItem>>('/user/page', { params }),
  create: (payload: CreateUserPayload) => post<UserItem>('/user', payload),
  updateStatus: (id: number, enabled: boolean) =>
    put<void>(`/user/${id}/status`, undefined, { params: { enabled } }),
  updateRole: (id: number, admin: boolean) =>
    put<void>(`/user/${id}/role`, undefined, { params: { admin } }),
  resetPassword: (id: number, newPassword: string) =>
    put<void>(`/user/${id}/password`, { newPassword }),
}
