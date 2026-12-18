import { defineStore } from 'pinia'

/**
 * 后端 sa-token.token-name 配置为 satoken，前端默认用同名请求头携带 token。
 * 登录接口会把真实的 tokenName 返回，存下来即可兼容后端改名。
 */
const DEFAULT_TOKEN_NAME = 'satoken'

interface TokenState {
  /** 携带 token 的请求头名称 */
  tokenName: string
  /** 登录返回的 token 值，空串表示未登录 */
  tokenValue: string
}

export const useTokenStore = defineStore('token', {
  state: (): TokenState => ({
    tokenName: DEFAULT_TOKEN_NAME,
    tokenValue: '',
  }),

  getters: {
    isLogin: (state): boolean => state.tokenValue.length > 0,
    /** 调试用：token 前 8 位，避免把完整 token 显示到界面上 */
    tokenPreview: (state): string =>
      state.tokenValue ? `${state.tokenValue.slice(0, 8)}…(${state.tokenValue.length})` : '无',
  },

  actions: {
    setToken(tokenValue: string, tokenName: string = DEFAULT_TOKEN_NAME) {
      this.tokenName = tokenName
      this.tokenValue = tokenValue
    },

    clearToken() {
      this.tokenName = DEFAULT_TOKEN_NAME
      this.tokenValue = ''
    },
  },

  // pinia-plugin-persistedstate：整个 state 写入 localStorage，刷新页面后仍在
  persist: {
    key: 'qq-message:token',
    storage: localStorage,
  },
})
