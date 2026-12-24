import { del, get, post, put, type PageResult } from '@/util/request'
import type { ServerTargetItem } from '@/util/addr'

/** 一条通知配置，与后端 cn.qiufengluoyue.dto.NotificationTarget 对应 */
export interface NotificationTarget {
  /** 群标识：QQ 开放平台的 group_openid，不是群号 */
  notificationGroup: string
  /** 群名快照，只用于回显 */
  groupName: string | null
  /** 是否通知全员：1-是 0-否 */
  notification: number
  /** 要 @ 的群成员 member_openid */
  notificationUser: string[]
  /** 与 notificationUser 对应的昵称快照，只用于回显 */
  notificationUserName: string[]
}

/** 与后端 cn.qiufengluoyue.vo.QqGroupVO 对应 */
export interface QqGroupItem {
  groupOpenid: string
  /** 群信息接口没开权限时可能拿不到 */
  groupName: string | null
  memberCount: number | null
}

/** 与后端 cn.qiufengluoyue.vo.QqMemberVO 对应 */
export interface QqMemberItem {
  memberOpenid: string
  username: string | null
  memberRole: string | null
  bot: boolean
}

/** 与后端 cn.qiufengluoyue.vo.QqPushResultVO 对应 */
export interface QqPushResult {
  groupOpenid: string
  groupName: string | null
  success: boolean
  messageId: string | null
  errCode: number | null
  message: string
}

/** 与后端 cn.qiufengluoyue.vo.TaskVO 对应；botName 是后端按 botId 反查 bot_config 补的名字 */
export interface TaskItem {
  id: number
  name: string
  enable: boolean
  /** 定时执行表达式；库里这列本来就叫 corn（建表时拼错了），这里沿用 */
  corn: string
  /** 所属游戏，cs2 = 1 */
  gameType: number
  /** 库里存 JSON 数组，出参已还原成 { addr, useSteamApi } 对象数组 */
  serverIpList: ServerTargetItem[]
  serverGroupIdList: number[]
  serverGroupNameList: string[]
  mapNameList: string[]
  notificationList: NotificationTarget[]
  botId: number
  /** 机器人被删掉后为 null，列表显示占位符 */
  botName: string | null
  createUserId: number | null
  /** LocalDateTime 序列化后的 ISO 字符串，如 2026-10-12T17:20:30 */
  createTime: string | null
  lastRunTime: string | null
  lastRunStatus: 'SUCCESS' | 'WARN' | 'ERROR' | null
  lastRunMsg: string | null
}

/** 与后端 cn.qiufengluoyue.dto.TaskRequest 对应；id 为空表示新增 */
export interface TaskPayload {
  id?: number | null
  name: string
  enable: boolean
  corn: string
  gameType: number
  serverIpList: ServerTargetItem[]
  serverGroupIdList: number[]
  mapNameList: string[]
  notificationList: NotificationTarget[]
  botId: number
}

/** 测试推送入参，与 cn.qiufengluoyue.dto.NotificationTestRequest 对应 */
export interface NotificationTestPayload {
  botId: number
  /** 编辑已有任务时传入，测试失败日志可顺带关联到该任务 */
  taskId?: number
  notificationList: NotificationTarget[]
  /** 留空则后端用默认文案 */
  content?: string
}

/** 列表查询条件：id 精确、name 模糊 */
export interface TaskQuery {
  id?: string
  name?: string
  current?: number
  size?: number
}

/** 空串和 undefined 都不该出现在 query 里，否则后端会当成条件或多一个空参数 */
function toParams(query: TaskQuery): Record<string, unknown> {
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

/**
 * 群、群成员、测试推送这三类请求要后端去调 QQ 开放平台，
 * 网络往返比查库慢得多，超时单独放宽到 30 秒（默认 10 秒经常不够）。
 */
const QQ_TIMEOUT = 30_000

export const taskApi = {
  page: (query: TaskQuery) => get<PageResult<TaskItem>>('/task/page', toParams(query)),
  create: (payload: TaskPayload) => post<TaskItem>('/task', payload),
  update: (payload: TaskPayload) => put<TaskItem>('/task', payload),
  remove: (id: number) => del<void>(`/task/${id}`),
  /** 该机器人可选的群：来自它名下已保存的任务，QQ 没有“机器人在哪些群”的接口 */
  groups: (botId: number) => get<QqGroupItem[]>('/task/groups', { botId }, { timeout: QQ_TIMEOUT }),
  /** 校验一个 group_openid 对这个机器人是否可用，顺带取群名 */
  checkGroup: (botId: number, groupOpenid: string) =>
    get<QqGroupItem>('/task/group/check', { botId, groupOpenid }, { timeout: QQ_TIMEOUT }),
  /** 群成员，作为 @ 人员候选；refresh=true 时强制从 QQ 同步最新列表并落库 */
  groupMembers: (botId: number, groupOpenid: string, refresh = false) =>
    get<QqMemberItem[]>('/task/group/members', { botId, groupOpenid, refresh }, { timeout: QQ_TIMEOUT }),
  /** 测试推送：逐群发送，返回每个群的成功/失败 */
  testNotification: (payload: NotificationTestPayload) =>
    post<QqPushResult[]>('/task/notification/test', payload, { timeout: QQ_TIMEOUT }),
}

/** 造一条空通知配置，弹窗里“添加群”和选中机器人后的初始行都用它 */
export function emptyNotificationTarget(): NotificationTarget {
  return {
    notificationGroup: '',
    groupName: null,
    notification: 0,
    notificationUser: [],
    notificationUserName: [],
  }
}
