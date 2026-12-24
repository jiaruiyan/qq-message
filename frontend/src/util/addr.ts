export type ServerQueryMode = 'STEAM_THEN_A2S' | 'STEAM_ONLY' | 'A2S_ONLY'

export const SERVER_QUERY_MODE_OPTIONS: ReadonlyArray<{
  value: ServerQueryMode
  label: string
}> = [
  { value: 'STEAM_THEN_A2S', label: '优先 Steam API → A2S_INFO' },
  { value: 'STEAM_ONLY', label: '单 Steam API' },
  { value: 'A2S_ONLY', label: '单 A2S_INFO' },
]

export interface ServerTargetItem {
  addr: string
  /** 查询模式：默认 STEAM_THEN_A2S（优先走 Steam API，未命中走 A2S_INFO） */
  queryMode: ServerQueryMode
}

export function emptyServerTarget(): ServerTargetItem {
  return { addr: '', queryMode: 'STEAM_THEN_A2S' }
}

export function normalizeQueryMode(raw: unknown, legacyUseSteamApi?: unknown): ServerQueryMode {
  if (raw === 'STEAM_THEN_A2S' || raw === 'STEAM_ONLY' || raw === 'A2S_ONLY') {
    return raw
  }
  if (legacyUseSteamApi === false) {
    return 'A2S_ONLY'
  }
  return 'STEAM_THEN_A2S'
}

/**
 * 严格校验 IPv4:Port 格式（IP 各段 0~255 且不为 0.0.0.0，端口 1~65535 且无前导 0）
 */
const IPV4_PORT_RE =
  /^((?:25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)(?:\.(?:25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)){3}):([1-9]\d{0,4})$/

export function isValidIpPort(raw: string): boolean {
  const trimmed = raw.trim()
  const match = IPV4_PORT_RE.exec(trimmed)
  if (!match) return false
  if (match[1] === '0.0.0.0') return false
  const port = Number(match[2])
  return Number.isInteger(port) && port >= 1 && port <= 65535
}

/**
 * 兼容后端出参（新版对象、过渡字段或历史纯字符串）并拷贝一份新数组供表单安全编辑
 */
export function normalizeServerTargets(
  raw: ReadonlyArray<ServerTargetItem | { addr?: string; queryMode?: string; useSteamApi?: boolean } | string> | null | undefined,
): ServerTargetItem[] {
  if (!raw || raw.length === 0) return []
  return raw.map((item) => {
    if (typeof item === 'string') {
      return { addr: item, queryMode: 'STEAM_THEN_A2S' }
    }
    return {
      addr: item.addr ?? '',
      queryMode: normalizeQueryMode(item.queryMode, 'useSteamApi' in item ? item.useSteamApi : undefined),
    }
  })
}

/**
 * 去空白、过滤空行并按 addr 保序去重
 */
export function cleanServerTargets(items: ReadonlyArray<ServerTargetItem>): ServerTargetItem[] {
  const map = new Map<string, ServerTargetItem>()
  for (const item of items) {
    const trimmed = (item?.addr ?? '').trim()
    if (!trimmed) continue
    const key = trimmed.toLowerCase()
    if (!map.has(key)) {
      map.set(key, {
        addr: trimmed,
        queryMode: normalizeQueryMode(item.queryMode),
      })
    }
  }
  return [...map.values()]
}

/**
 * 返回列表中第一条不满足 ip:port 格式的地址（均合法时返回 null）
 */
export function findInvalidServerTarget(items: ReadonlyArray<ServerTargetItem>): string | null {
  for (const item of items) {
    const trimmed = (item?.addr ?? '').trim()
    if (!trimmed) continue
    if (!isValidIpPort(trimmed)) {
      return trimmed
    }
  }
  return null
}

/**
 * 表格展示文本：非默认模式时附带（单Steam）或（单A2S）后缀便于直观区分
 */
export function formatServerTargetLabel(item: ServerTargetItem | string): string {
  if (typeof item === 'string') return item
  if (item.queryMode === 'STEAM_ONLY') return `${item.addr}（单Steam）`
  if (item.queryMode === 'A2S_ONLY') return `${item.addr}（单A2S）`
  return item.addr
}
