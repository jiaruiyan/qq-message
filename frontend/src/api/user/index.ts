import { get, post } from '@/util/request'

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
}
