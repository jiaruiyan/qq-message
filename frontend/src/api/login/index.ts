import { post } from '@/util/request'
import type { UserInfo } from '@/api/common/auth'

/** 与后端 cn.qiufengluoyue.dto.LoginRequest 对应 */
export interface LoginPayload {
  account: string
  password: string
}

/** 与后端 cn.qiufengluoyue.vo.LoginVO 对应 */
export interface LoginResult {
  /** 后端 sa-token.token-name，前端按此名称回传 token */
  tokenName: string
  tokenValue: string
  user: UserInfo
  needChangePassword?: boolean
}

/** 登录页（views/login/index.vue）专用接口 */
export const loginApi = {
  /** POST /auth/login —— 后端白名单接口，无需登录态 */
  login: (payload: LoginPayload) => post<LoginResult>('/auth/login', payload),
}
