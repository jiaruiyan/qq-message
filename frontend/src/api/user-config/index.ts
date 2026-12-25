import { get, put } from '@/util/request'

/** 与后端 cn.qiufengluoyue.vo.UserConfigVO 对应（密钥只返回是否已设置标记） */
export interface UserConfigInfo {
  cosBucket: string | null
  cosRegion: string | null
  cosSecretIdSet: boolean
  cosSecretKeySet: boolean
  cosConfigured: boolean
  cosBaseUrl: string | null
  cosKeyPrefix: string | null
  cosUploadExpireSeconds: number | null
  steamApiKeySet: boolean
  steamApiBaseUrl: string | null
  steamApiTimeoutMs: number | null
  steamProxyHost: string | null
  steamProxyPort: number | null
  a2sTimeoutMs: number | null
  a2sRetryCount: number | null
}

/** 与后端 cn.qiufengluoyue.dto.UserConfigRequest 对应 */
export interface UserConfigPayload {
  cosBucket?: string | null
  cosRegion?: string | null
  cosSecretId?: string | null
  cosSecretKey?: string | null
  clearCosSecretId?: boolean
  clearCosSecretKey?: boolean
  cosBaseUrl?: string | null
  cosKeyPrefix?: string | null
  cosUploadExpireSeconds?: number | null
  steamApiKey?: string | null
  clearSteamApiKey?: boolean
  steamApiBaseUrl?: string | null
  steamApiTimeoutMs?: number | null
  steamProxyHost?: string | null
  steamProxyPort?: number | null
  a2sTimeoutMs?: number | null
  a2sRetryCount?: number | null
}

export const userConfigApi = {
  current: () => get<UserConfigInfo>('/user-config'),
  save: (payload: UserConfigPayload) => put<UserConfigInfo>('/user-config', payload),
}
