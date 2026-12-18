import { get, type PageResult } from '@/util/request'

/**
 * 与后端 cn.qiufengluoyue.vo.BotGroupVO 对应，一行 = 「这台机器人在这个群里的现状」。
 *
 * 这张表的数据全部来自 QQ 网关下行的群事件（机器人被拉进群 / 被移出 / 群里 @ 到机器人），
 * 后端没有新增和删除接口，所以前端也只能读和「重新拉一次群信息」。
 * 群名和成员数是回查群信息接口得到的**快照**，那个接口是白名单能力，拿不到时是 null。
 */
export interface BotGroupItem {
  id: number
  botId: number
  /** 服务层按 botId 反查 bot_config 得到的名字，机器人被删后为 null */
  botName: string | null
  /** QQ 给的 group_openid，不是群号 */
  groupOpenid: string
  /** 群名快照，null 表示还没同步到，页面显示「群名未同步」而不是空串 */
  groupName: string | null
  memberCount: number | null
  /** true-机器人在群 false-已退群；/bot-group/list 只返回 true 的那些 */
  status: boolean
  statusText: string
  joinTime: string | null
  quitTime: string | null
  /** 最近一次把机器人加进群/移出群的操作人 openid */
  opMemberOpenid: string | null
  /** 群消息接收开关：true-开启 false-关闭 null-没收到过那两个事件 */
  msgReceive: boolean | null
  /** 这行怎么来的：EVENT-群事件 MESSAGE-群消息顺带记录 REFRESH-手动补录 */
  source: string
  /** 最后一次成功回查到群信息的时间，null 表示从没同步过 */
  infoSyncTime: string | null
  lastEventType: string | null
  createTime: string | null
  updateTime: string | null
}

/** 列表查询条件：botId 精确、keyword 群名模糊、status true 在群 / false 已退群、undefined 表示不限 */
export interface BotGroupQuery {
  botId?: number
  keyword?: string
  status?: boolean
  current?: number
  size?: number
}

/** 空串和 undefined 都不该出现在 query 里，否则后端会当成条件或多一个空参数 */
function toParams(query: BotGroupQuery): Record<string, unknown> {
  const keyword = (query.keyword ?? '').trim()
  return {
    botId: query.botId,
    keyword: keyword || undefined,
    // status 是 boolean，false 也是有效条件，绝不能按"假值就不传"处理
    status: query.status,
    current: query.current ?? 1,
    size: query.size ?? 20,
  }
}

export const botGroupApi = {
  /** 分页查看这台机器人记下的群（含已退群的），后台排查「机器人在不在群里」用 */
  page: (query: BotGroupQuery) => get<PageResult<BotGroupItem>>('/bot-group/page', toParams(query)),
  /**
   * 这台机器人当前在的群，给「选择通知群」的下拉当候选。
   * 后端只读库、不打下 QQ 接口，所以用默认超时即可（和 task/groups 那种要外网往返的不同）。
   */
  list: (botId: number) => get<BotGroupItem[]>('/bot-group/list', { botId }),
}
