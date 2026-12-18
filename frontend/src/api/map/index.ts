import { del, get, post, put, type PageResult } from '@/util/request'

/** 与后端 cn.qiufengluoyue.vo.MapInfoVO 对应 */
export interface MapInfoItem {
  id: number
  name: string
  englishName: string
  /** COS 对象 key */
  imageKey: string
  /** COS 上的公网访问地址（由后端按当前域名拼接，用于展示） */
  imageUrl: string
  /** 与 task.game_type 取值一致（cs2:1） */
  gameType: number
  createTime: string | null
  updateTime: string | null
}

/** 与后端 cn.qiufengluoyue.dto.MapInfoRequest 对应；id 为空表示新增 */
export interface MapInfoPayload {
  id?: number | null
  name: string
  englishName: string
  imageKey: string
  gameType: number
}

/** 列表查询条件：关键词同时模糊匹配名称和英文名 */
export interface MapInfoQuery {
  keyword?: string
  gameType?: number
  current?: number
  size?: number
}

/** 与后端 cn.qiufengluoyue.vo.MapImageUploadVO 对应 */
export interface MapImageUploadSign {
  /** 预签名 PUT 地址 */
  uploadUrl: string
  /** 上传成功后的公网访问地址，仅用于前端即时预览 */
  accessUrl: string
  /** 上传成功后的对象 key，提交时填进 imageKey */
  key: string
}

function toParams(query: MapInfoQuery): Record<string, unknown> {
  const keyword = (query.keyword ?? '').trim()
  return {
    keyword: keyword || undefined,
    gameType: query.gameType,
    current: query.current ?? 1,
    size: query.size ?? 10,
  }
}

export const mapInfoApi = {
  page: (query: MapInfoQuery) => get<PageResult<MapInfoItem>>('/map/page', toParams(query)),
  /** 任务表单按游戏取下拉选项 */
  options: (gameType?: number) =>
    get<MapInfoItem[]>('/map/options', gameType === undefined ? undefined : { gameType }),
  create: (payload: MapInfoPayload) => post<MapInfoItem>('/map', payload),
  update: (payload: MapInfoPayload) => put<MapInfoItem>('/map', payload),
  remove: (id: number) => del<void>(`/map/${id}`),
  /** 管理员拿预签名后浏览器直接 PUT 到 COS，文件不经过后端 */
  uploadSign: (fileName: string, contentType: string) =>
    post<MapImageUploadSign>('/map/upload-sign', undefined, {
      params: { fileName, contentType },
    }),
}

/**
 * 直传 COS：签名只绑了 PUT 和对象 key，Content-Type 由浏览器按文件类型带。
 * 返回对象 key 与预览地址，失败抛 Error 给调用方提示。
 */
export async function uploadImageToCos(
  sign: MapImageUploadSign,
  file: File,
): Promise<{ key: string; accessUrl: string }> {
  const response = await fetch(sign.uploadUrl, {
    method: 'PUT',
    headers: { 'Content-Type': file.type || 'application/octet-stream' },
    body: file,
    signal: AbortSignal.timeout(60_000),
  })
  if (!response.ok) {
    throw new Error(`图片上传失败（HTTP ${response.status}）`)
  }
  return { key: sign.key, accessUrl: sign.accessUrl }
}
