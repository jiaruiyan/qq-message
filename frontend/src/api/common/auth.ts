import { get, post } from '@/util/request'

/** 对应后端 cn.qiufengluoyue.vo.LoginUserVO，多个页面都会用到，放在通用目录 */
export interface UserInfo {
  id: number
  account: string
  name: string
  admin: boolean
}

/** 对应后端 cn.qiufengluoyue.dto.ChangePasswordRequest */
export interface ChangePasswordPayload {
  oldPassword: string
  newPassword: string
}

/**
 * 通用鉴权接口（对应后端 AuthController 中除登录外的部分）。
 * 这些接口不专属某个页面，因此放在 api/common 下。
 * 注意：后端 HTTP 状态码恒为 200，未登录时由响应体 code=401 表示，
 * request.ts 会统一清 token 并跳登录页。
 */
export const authApi = {
  /** 当前登录用户，未登录时响应体 code 为 401（ApiCode.UNAUTHORIZED） */
  me: () => get<UserInfo>('/auth/me'),
  logout: () => post<void>('/auth/logout'),
  changePassword: (payload: ChangePasswordPayload) => post<void>('/auth/change-password', payload),
}
