<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
// ElMessage 由 unplugin-auto-import 注入（含样式）；ElMessageBox 不在注入清单里，
// 只能显式引入，顺带把它需要的样式也手动带上，否则确认框没有样式
import { ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import 'element-plus/es/components/message-box/style/css'
import { Delete, EditPen, Plus, Refresh, Search } from '@element-plus/icons-vue'
import {
  emptyNotificationTarget,
  taskApi,
  type NotificationTarget,
  type TaskItem,
  type TaskPayload,
} from '@/api/task'
import { botConfigApi, type BotConfigItem } from '@/api/bot-config'
import { mapInfoApi, type MapInfoItem } from '@/api/map'
import { serverGroupApi, type ServerGroupItem } from '@/api/server-group'
import { GAME_TYPES, gameLabel } from '@/util/game'
import {
  cleanServerTargets,
  emptyServerTarget,
  findInvalidServerTarget,
  formatServerTargetLabel,
  normalizeServerTargets,
  type ServerTargetItem,
} from '@/util/addr'
import { authApi, type UserInfo } from '@/api/common/auth'
import CronInput from '@/components/CronInput.vue'
import ServerAddrListInput from '@/components/ServerAddrListInput.vue'
import NotificationTargets from '@/components/NotificationTargets.vue'

const loading = ref(false)
const rows = ref<TaskItem[]>([])
const total = ref(0)

/** 当前登录人；管理员要多了"创建人"一列，所以进页面先问一次 */
const currentUser = ref<UserInfo | null>(null)
const isAdmin = computed(() => currentUser.value?.admin === true)

/** 机器人下拉的选项：接口按登录人收口，所以普通用户只会列出自己创建的那些 */
const botOptions = ref<BotConfigItem[]>([])

/** 地图下拉的选项：来自「地图信息」里为当前游戏配置的地图，不允许手输新名字 */
const mapOptions = ref<MapInfoItem[]>([])
const mapOptionsLoading = ref(false)

/** 服务器组选项：可直接绑定到任务上，修改服务器组时关联任务自动生效 */
const serverGroupOptions = ref<ServerGroupItem[]>([])

/** 查询条件 + 分页，全部放一个对象里方便整体传给 api 层 */
const query = reactive({
  id: '',
  name: '',
  current: 1,
  size: 10,
})

async function load() {
  loading.value = true
  const page = await taskApi.page(query).catch(() => null)
  loading.value = false
  if (!page) return

  rows.value = page.records
  total.value = page.total

  // 删掉当前页最后一条后页码会越界，往前退一页再取
  if (page.records.length === 0 && query.current > 1) {
    query.current -= 1
    await load()
  }
}

async function loadBots() {
  // size 上限是后端的 100，够用就好；真要多了再加远程搜索
  const page = await botConfigApi.page({ current: 1, size: 100 }).catch(() => null)
  botOptions.value = page?.records ?? []
}

/** 地图选项跟着「所属游戏」走；没选游戏时清空，避免把别的游戏的地图带进来 */
async function loadMapOptions(gameType: number | undefined) {
  if (gameType === undefined) {
    mapOptions.value = []
    return
  }
  mapOptionsLoading.value = true
  const list = await mapInfoApi.options(gameType).catch(() => null)
  mapOptionsLoading.value = false
  mapOptions.value = list ?? []
}

async function loadServerGroups() {
  const list = await serverGroupApi.options().catch(() => null)
  serverGroupOptions.value = list ?? []
}

function ipOrGroupText(row: TaskItem) {
  const parts: string[] = []
  if (row.serverGroupNameList?.length) {
    parts.push(...row.serverGroupNameList.map((name) => `[组]${name}`))
  }
  if (row.serverIpList?.length) {
    parts.push(...row.serverIpList.map(formatServerTargetLabel))
  }
  return parts.length ? parts.join('，') : '—'
}

function search() {
  query.current = 1
  void load()
}

function reset() {
  query.id = ''
  query.name = ''
  query.current = 1
  void load()
}

/** 机器人被删掉时后端给的是 null，这里带上 id 方便对着库排查 */
function botLabel(row: TaskItem): string {
  return row.botName ? `${row.botName} #${row.botId}` : `#${row.botId}（机器人已删除）`
}

/** 列表里两个列表列的显示：数组拼成一串，空列表用占位符 */
function listText(values: string[]): string {
  return values?.length ? values.join('、') : '-'
}

/** 通知列只显示规模和最靠前的群名，openid 太长会把表格撑爆 */
function notifyText(row: TaskItem): string {
  const targets = row.notificationList ?? []
  if (!targets.length) return '-'
  const first = targets[0].groupName || targets[0].notificationGroup
  return targets.length > 1 ? `${first} 等 ${targets.length} 个群` : first
}

/* ---------------- 列表里的启用开关 ---------------- */

/** 同一时刻只让一个开关转圈，避免连点把后面的请求盖掉 */
const togglingId = ref<number | null>(null)

/**
 * 开关直接走整条记录的修改接口：后端 update 的入参是全字段的，
 * 所以拿列表行里的值原样回填，只把 enable 取反。
 */
async function toggleEnable(row: TaskItem, next: boolean) {
  togglingId.value = row.id
  const saved = await taskApi
    .update({
      id: row.id,
      name: row.name,
      enable: next,
      corn: row.corn,
      gameType: row.gameType,
      serverIpList: normalizeServerTargets(row.serverIpList),
      serverGroupIdList: row.serverGroupIdList ?? [],
      mapNameList: row.mapNameList,
      notificationList: row.notificationList,
      botId: row.botId,
    })
    .then(() => true)
    .catch(() => false)
  togglingId.value = null

  if (!saved) {
    // 失败（越权、机器人已被删等）时开关要退回原状态，重新拉一次最省事
    void load()
    return
  }
  ElMessage.success(next ? '已启用' : '已停用')
  void load()
}

/* ---------------- 新增 / 编辑弹窗 ---------------- */

const dialogVisible = ref(false)
const submitting = ref(false)
const formRef = ref<FormInstance>()
const editingId = ref<number | null>(null)

/** 弹窗表单：botId / gameType 用 undefined 表达"还没选"，好让必填校验生效 */
interface TaskForm {
  name: string
  enable: boolean
  corn: string
  gameType: number | undefined
  /** 三个列表都是结构化数组，具体输入交给子组件 */
  serverIpList: ServerTargetItem[]
  serverGroupIdList: number[]
  mapNameList: string[]
  notificationList: NotificationTarget[]
  botId: number | undefined
}

/** 新建时的默认列表：IP 留一条空输入框（默认开启 Steam API）；地图改成下拉后从空开始选 */
function emptyForm(): TaskForm {
  return {
    name: '',
    enable: true,
    corn: '',
    gameType: 1,
    serverIpList: [emptyServerTarget()],
    serverGroupIdList: [],
    mapNameList: [],
    // 通知配置要选了机器人才出现，先给空数组，选中机器人时再补一行
    notificationList: [],
    botId: undefined,
  }
}

const form = reactive<TaskForm>(emptyForm())

/**
 * 地图穿梭框选项：已配置的地图带图片和「中文名（英文名）」，英文名做 key；
 * 老任务里存着但没在「地图信息」里登记的名字也保留成选项，编辑时不至于被吞掉。
 */
const taskMapOptions = computed(() => {
  const configured = mapOptions.value.map((item) => ({
    value: item.englishName,
    label: `${item.name}（${item.englishName}）`,
    imageUrl: item.imageUrl,
  }))
  const known = new Set(configured.map((item) => item.value))
  const legacy = form.mapNameList
    .filter((name) => name && !known.has(name))
    .map((name) => ({ value: name, label: `${name}（未登记）`, imageUrl: '' }))
  return [...configured, ...legacy]
})

/** 英文名 -> 中文名，供表单标签展示（没有中文名时回退显示英文名） */
const mapChineseNameMap = computed(() => {
  const map = new Map<string, string>()
  for (const item of mapOptions.value) {
    if (item.englishName && item.name) {
      map.set(item.englishName, item.name)
    }
  }
  return map
})

function mapTagLabel(englishName: string) {
  return mapChineseNameMap.value.get(englishName) || englishName
}

function removeMapTag(englishName: string) {
  form.mapNameList = form.mapNameList.filter((item) => item !== englishName)
  formRef.value?.validateField('mapNameList').catch(() => undefined)
}

/* ---------------- 选择地图穿梭框弹窗 ---------------- */

const mapPickerVisible = ref(false)
const mapPickerSelected = ref<string[]>([])

function openMapPicker() {
  mapPickerSelected.value = [...form.mapNameList]
  if (form.gameType && mapOptions.value.length === 0 && !mapOptionsLoading.value) {
    void loadMapOptions(form.gameType)
  }
  mapPickerVisible.value = true
}

function confirmMapPicker() {
  form.mapNameList = [...mapPickerSelected.value]
  mapPickerVisible.value = false
  formRef.value?.validateField('mapNameList').catch(() => undefined)
}

/** 游戏切了就清掉旧游戏的地图，再拉新游戏的选项；编辑打开时由调用方直接拉，不动已选值 */
function onGameTypeChange(gameType: number) {
  form.mapNameList = []
  void loadMapOptions(gameType)
}

/**
 * 长度上限和 task 建表语句的列宽一致，超了后端也会返回 400。
 * corn 只在前端做"六段"这一层形状检查，真正的可解析性交给后端 Spring 的 CronExpression，
 * 免得两边规则漂移（比如 "?" 前端放行、后端换成 "*" 再判）。
 * <p>
 * 三个列表字段是数组，el-form 的常规规则判不了，统一用 validator：
 * 判"至少一条且非空"，具体长度/条数上限由后端的 requireItemList / requireTargets 兜。
 * </p>
 */
function validateServerGroup(_rule: unknown, _value: unknown, callback: (error?: Error) => void) {
  const hasIp = cleanServerTargets(form.serverIpList).length > 0
  const hasGroup = form.serverGroupIdList.length > 0
  if (!hasIp && !hasGroup) {
    callback(new Error('IP 列表和服务器组至少填写一项'))
    return
  }
  callback()
}

function validateServerIpList(_rule: unknown, _value: unknown, callback: (error?: Error) => void) {
  const cleaned = cleanServerTargets(form.serverIpList)
  const hasIp = cleaned.length > 0
  const hasGroup = form.serverGroupIdList.length > 0
  if (!hasIp && !hasGroup) {
    callback(new Error('IP 列表和服务器组至少填写一项'))
    return
  }
  if (cleaned.length > 50) {
    callback(new Error('IP 列表最多 50 条'))
    return
  }
  if (cleaned.some((item) => item.addr.length > 200)) {
    callback(new Error('每条服务器地址不能超过 200 个字符'))
    return
  }
  const invalid = findInvalidServerTarget(cleaned)
  if (invalid) {
    callback(new Error(`地址「${invalid}」格式不正确，须为 ip:port（端口 1-65535，如 127.0.0.1:27015）`))
    return
  }
  callback()
}

const rules = computed<FormRules<TaskForm>>(() => ({
  name: [
    { required: true, message: '请输入任务名字', trigger: 'blur' },
    { max: 200, message: '任务名字不能超过 200 个字符', trigger: 'blur' },
  ],
  corn: [
    { required: true, message: '请选择执行频率', trigger: 'blur' },
    {
      pattern: /^(@\w+|\S+(\s+\S+){5})$/,
      message: '需要六段（秒 分 时 日 月 周），如 0 0/10 * * * ?；或用 @daily 这类宏',
      trigger: 'blur',
    },
    { max: 20, message: 'corn 不能超过 20 个字符（列宽限制）', trigger: 'blur' },
  ],
  gameType: [{ required: true, message: '请选择所属游戏', trigger: 'change' }],
  botId: [{ required: true, message: '请选择要绑定的机器人', trigger: 'change' }],
  serverIpList: [{ validator: validateServerIpList, trigger: ['blur', 'change'] }],
  serverGroupIdList: [{ validator: validateServerGroup, trigger: 'change' }],
  mapNameList: [
    {
      validator: (_rule: unknown, value: unknown, callback: (error?: Error) => void) => {
        const items = Array.isArray(value) ? value : []
        if (!items.length) {
          callback(new Error('请至少选择一张地图'))
          return
        }
        callback()
      },
      trigger: 'change',
    },
  ],
  notificationList: [
    {
      validator: (_rule: unknown, value: unknown, callback: (error?: Error) => void) => {
        const targets = Array.isArray(value) ? (value as NotificationTarget[]) : []
        if (!targets.some((target) => target.notificationGroup?.trim())) {
          callback(new Error('请至少配置一个通知群'))
          return
        }
        callback()
      },
      trigger: 'change',
    },
  ],
}))

const dialogTitle = computed(() => (editingId.value === null ? '新增任务' : '编辑任务'))

/**
 * 通知配置只在选定机器人之后才出现：群列表、群成员、测试推送都要用这个机器人的凭证去问 QQ，
 * 没机器人时这一段没有任何数据来源。这里补一行空配置，界面一上来就是"至少一个群"的样子。
 */
watch(
  () => form.botId,
  (botId) => {
    if (botId && !form.notificationList.length) {
      form.notificationList = [emptyNotificationTarget()]
    }
  },
)

function resetForm() {
  Object.assign(form, emptyForm())
  formRef.value?.clearValidate()
}

function openCreate() {
  editingId.value = null
  resetForm()
  // 机器人、服务器组和地图都是这个弹窗里的选项，顺手刷新一次，刚在别的页面加的也能选到
  void loadBots()
  void loadServerGroups()
  void loadMapOptions(form.gameType)
  dialogVisible.value = true
}

function openEdit(row: TaskItem) {
  editingId.value = row.id
  Object.assign(form, {
    name: row.name,
    enable: row.enable,
    corn: row.corn,
    gameType: row.gameType,
    // 数组要拷一份，编辑过程不该直接改到列表行上
    serverIpList: normalizeServerTargets(row.serverIpList),
    serverGroupIdList: row.serverGroupIdList?.length ? [...row.serverGroupIdList] : [],
    mapNameList: row.mapNameList?.length ? [...row.mapNameList] : [],
    notificationList: row.notificationList?.length
      ? row.notificationList.map((target) => ({
          ...target,
          notificationUser: [...(target.notificationUser ?? [])],
          notificationUserName: [...(target.notificationUserName ?? [])],
        }))
      : [emptyNotificationTarget()],
    botId: row.botId,
  })
  void loadBots()
  void loadServerGroups()
  void loadMapOptions(row.gameType)
  dialogVisible.value = true
}

async function submit() {
  const instance = formRef.value
  if (!instance) return
  const valid = await instance.validate().catch(() => false)
  if (!valid) return

  // 校验已经保证这两个字段有值，这里再收窄一次类型，省掉向下的 as
  if (form.botId === undefined || form.gameType === undefined) return

  submitting.value = true
  const editing = editingId.value === null ? null : editingId.value
  const payload: TaskPayload = {
    id: editing ?? undefined,
    name: form.name,
    enable: form.enable,
    corn: form.corn,
    gameType: form.gameType,
    // 提交前把空行去掉：输入框留白是常态，不该因为它报"IP 列表里有空的输入项"
    serverIpList: cleanServerTargets(form.serverIpList),
    serverGroupIdList: [...form.serverGroupIdList],
    mapNameList: cleanList(form.mapNameList),
    notificationList: form.notificationList
      .filter((target) => target.notificationGroup?.trim())
      .map((target) => ({
        ...target,
        notificationGroup: target.notificationGroup.trim(),
        notificationUser: target.notificationUser ?? [],
        notificationUserName: target.notificationUserName ?? [],
      })),
    botId: form.botId,
  }

  const saved = await (editing === null ? taskApi.create(payload) : taskApi.update(payload))
    .catch(() => null)
  submitting.value = false

  // 失败时 request.ts 已经把后端 msg 弹出来了
  if (!saved) return
  ElMessage.success(editing === null ? '新增成功' : '保存成功')
  dialogVisible.value = false
  // 新增时若还带着 ID 精确条件，新记录会被过滤掉看起来像"没生效"，所以清空条件回到第一页
  if (editing === null) {
    query.id = ''
    query.name = ''
    query.current = 1
  }
  void load()
}

function cleanList(values: string[]): string[] {
  const cleaned = values.map((value) => value.trim()).filter((value) => value)
  // 去重保序：后端也会去重，但前端先去掉能让"50 条上限"判的是用户真正想填的条数
  return [...new Set(cleaned)]
}

async function remove(row: TaskItem) {
  const confirmed = await ElMessageBox.confirm(
    `确认删除任务「${row.name}」吗？删除后这条记录不再出现在列表里。`,
    '删除确认',
    { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
  ).catch(() => false)
  if (!confirmed) return

  const done = await taskApi
    .remove(row.id)
    .then(() => true)
    .catch(() => false)
  if (!done) return

  ElMessage.success('已删除')
  void load()
}

/** 后端返回 ISO 字符串，列表里显示成 "年-月-日 时:分:秒" 更省眼位 */
function formatTime(value: string | null): string {
  if (!value) return '-'
  return value.replace('T', ' ').slice(0, 19)
}

onMounted(async () => {
  // 列表、机器人下拉、"我是谁"互不依赖，一起发出去省两个来回
  await Promise.all([
    load(),
    loadBots(),
    authApi.me().then((u) => {
      currentUser.value = u
    }, () => null),
  ])
})
</script>

<template>
  <div class="task">
    <el-card shadow="never" class="task__card">
      <template #header>
        <div class="task__header">
          <span class="task__title">任务</span>
          <el-button type="primary" :icon="Plus" @click="openCreate">新增任务</el-button>
        </div>
      </template>

      <el-form :inline="true" :model="query" class="task__search" @submit.prevent>
        <el-form-item label="ID">
          <el-input
            v-model="query.id"
            placeholder="精确查询"
            clearable
            class="task__input--id"
            @keyup.enter="search"
            @clear="search"
          />
        </el-form-item>
        <el-form-item label="名字">
          <el-input
            v-model="query.name"
            placeholder="模糊查询"
            clearable
            class="task__input--name"
            @keyup.enter="search"
            @clear="search"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :icon="Search" :loading="loading" @click="search">
            查询
          </el-button>
          <el-button :icon="Refresh" @click="reset">重置</el-button>
        </el-form-item>
      </el-form>

      <!-- 列多，窄屏下靠 fixed 的操作列 + 横向滚动兜住；min-width 都收到了刚好能看清的量级 -->
      <el-table v-loading="loading" :data="rows" border stripe class="task__table">
        <el-table-column prop="id" label="ID" width="72" />
        <el-table-column prop="name" label="名字" min-width="120" show-overflow-tooltip />
        <el-table-column label="启用" width="72">
          <!-- el-table 的插槽 row 是 DefaultRow，这里断言回业务类型，避免处理函数签名变成 any -->
          <template #default="{ row }">
            <el-switch
              :model-value="row.enable"
              :loading="togglingId === row.id"
              @change="toggleEnable(row as TaskItem, $event as boolean)"
            />
          </template>
        </el-table-column>
        <el-table-column prop="corn" label="corn" min-width="120" show-overflow-tooltip />
        <el-table-column label="游戏" width="80">
          <template #default="{ row }">{{ gameLabel(row.gameType) }}</template>
        </el-table-column>
        <el-table-column label="绑定机器人" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">{{ botLabel(row as TaskItem) }}</template>
        </el-table-column>
        <el-table-column label="通知群" min-width="140" show-overflow-tooltip>
          <template #default="{ row }">{{ notifyText(row as TaskItem) }}</template>
        </el-table-column>
        <el-table-column label="服务器 / IP" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">{{ ipOrGroupText(row as TaskItem) }}</template>
        </el-table-column>
        <el-table-column label="地图" min-width="130" show-overflow-tooltip>
          <template #default="{ row }">{{ listText(row.mapNameList) }}</template>
        </el-table-column>
        <el-table-column label="最近执行" min-width="150">
          <template #default="{ row }">
            <el-tooltip
              v-if="row.lastRunStatus"
              :content="`${formatTime(row.lastRunTime)}：${row.lastRunMsg || '-'}`"
              placement="top"
            >
              <el-tag
                :type="row.lastRunStatus === 'SUCCESS' ? 'success' : row.lastRunStatus === 'WARN' ? 'warning' : 'danger'"
                size="small"
                effect="plain"
              >
                {{ row.lastRunStatus === 'SUCCESS' ? '正常' : row.lastRunStatus === 'WARN' ? '部分异常' : '异常' }}
              </el-tag>
            </el-tooltip>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column v-if="isAdmin" label="创建人" width="90">
          <template #default="{ row }">#{{ row.createUserId ?? '-' }}</template>
        </el-table-column>
        <el-table-column label="创建时间" width="160">
          <template #default="{ row }">{{ formatTime(row.createTime) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="140" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" :icon="EditPen" @click="openEdit(row as TaskItem)">
              编辑
            </el-button>
            <el-button link type="danger" :icon="Delete" @click="remove(row as TaskItem)">
              删除
            </el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="没有匹配的任务" :image-size="72" />
        </template>
      </el-table>

      <el-pagination
        v-model:current-page="query.current"
        v-model:page-size="query.size"
        :total="total"
        :page-sizes="[10, 20, 50]"
        layout="total, sizes, prev, pager, next"
        background
        class="task__pager"
        @current-change="load"
        @size-change="search"
      />
    </el-card>

    <!-- 通知配置一行就是一个群，宽度给足才放得下群下拉 + @ 人员下拉 -->
    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="760px" :close-on-click-modal="false">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="100px">
        <el-form-item label="名字" prop="name">
          <el-input v-model="form.name" maxlength="200" placeholder="任务名字" show-word-limit />
        </el-form-item>
        <el-form-item label="是否启用" prop="enable">
          <el-switch v-model="form.enable" />
        </el-form-item>
        <el-form-item label="执行频率" prop="corn">
          <!-- 频率用挑的，不再让用户手敲六段；挑不出来还能切"自定义"直接改字符串 -->
          <CronInput v-model="form.corn" :max-length="20" />
        </el-form-item>
        <el-form-item label="所属游戏" prop="gameType">
          <el-select
            v-model="form.gameType"
            placeholder="请选择"
            class="task__select"
            @change="onGameTypeChange"
          >
            <el-option
              v-for="item in GAME_TYPES"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="绑定机器人" prop="botId">
          <el-select
            v-model="form.botId"
            placeholder="选择机器人"
            filterable
            :no-data-text="botOptions.length ? '暂无匹配' : '先到机器人配置里新增'"
            class="task__select"
          >
            <el-option
              v-for="bot in botOptions"
              :key="bot.id"
              :label="`${bot.name}（${bot.appId}）`"
              :value="bot.id"
            />
          </el-select>
        </el-form-item>

        <!-- 通知配置的数据源是所选机器人的 QQ 凭证，所以没选机器人之前这一段整个不出现 -->
        <el-form-item v-if="form.botId" label="通知配置" prop="notificationList">
          <NotificationTargets
            v-model="form.notificationList"
            :bot-id="form.botId"
            :task-id="editingId"
          />
        </el-form-item>

        <el-form-item label="服务器组" prop="serverGroupIdList">
          <el-select
            v-model="form.serverGroupIdList"
            placeholder="选择要绑定的服务器组（可多选，与下方 IP 列表取并集）"
            multiple
            filterable
            clearable
            :no-data-text="serverGroupOptions.length ? '暂无匹配' : '暂无服务器组，可先到「服务器组配置」新增'"
            class="task__select"
            @change="() => formRef?.validateField(['serverGroupIdList', 'serverIpList']).catch(() => undefined)"
          >
            <el-option
              v-for="group in serverGroupOptions"
              :key="group.id"
              :label="`${group.name}（${group.serverIpList?.length ?? 0} 个 IP）`"
              :value="group.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="IP 列表" prop="serverIpList">
          <ServerAddrListInput
            v-model="form.serverIpList"
            :min-items="0"
            placeholder="格式 ip:port，如 202.189.10.196:27002"
            @update:model-value="() => formRef?.validateField(['serverGroupIdList', 'serverIpList']).catch(() => undefined)"
          />
          <div class="task__hint">
            请按 ip:port 格式填写；每条可单独选择「优先 Steam API → A2S_INFO」（默认）、「单 Steam API」或「单 A2S_INFO」。执行时取服务器组与 IP 列表的并集。
          </div>
        </el-form-item>
        <el-form-item label="地图列表" prop="mapNameList">
          <div v-if="form.mapNameList.length" class="task__map-tags">
            <el-tag
              v-for="name in form.mapNameList"
              :key="name"
              closable
              @close="removeMapTag(name)"
            >
              {{ mapTagLabel(name) }}
            </el-tag>
          </div>
          <div class="task__map-actions">
            <el-button :disabled="!form.gameType" @click="openMapPicker">
              选择地图
            </el-button>
          </div>
          <div class="task__hint">
            {{
              !form.gameType
                ? '请先选择所属游戏。'
                : '展示地图中文名（未登记则显示英文名），点击「选择地图」可搜索并批量勾选。'
            }}
          </div>
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submit">
          {{ editingId === null ? '新增' : '保存' }}
        </el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="mapPickerVisible" title="选择地图" width="820px" :close-on-click-modal="false">
      <el-transfer
        v-model="mapPickerSelected"
        v-loading="mapOptionsLoading"
        :data="taskMapOptions"
        :props="{ key: 'value', label: 'label' }"
        :titles="['可选地图', '已选地图']"
        filterable
        filter-placeholder="搜索地图中文或英文名"
        class="task__transfer"
      >
        <template #default="{ option }">
          <span class="task__transfer-item">
            <img
              v-if="option.imageUrl"
              :src="option.imageUrl"
              alt=""
              class="task__transfer-thumb"
            />
            <span v-else class="task__transfer-thumb task__transfer-thumb--empty">无图</span>
            <span class="task__transfer-label">{{ option.label }}</span>
          </span>
        </template>
      </el-transfer>
      <template #footer>
        <el-button @click="mapPickerVisible = false">取消</el-button>
        <el-button type="primary" @click="confirmMapPicker">确定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
/* 内容区不限宽居中，卡片直接铺满 el-main，列多一点也放得下 */
.task {
  padding-bottom: 24px;
}

.task__card {
  border-radius: 12px;
}

.task__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

.task__title {
  font-size: 15px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}

.task__search {
  margin-bottom: 4px;
}

.task__input--id {
  width: 120px;
}

.task__input--name {
  width: 180px;
}

.task__select {
  width: 100%;
}

.task__ip-group {
  width: 100%;
  margin-bottom: 8px;
}

.task__map-tags {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  width: 100%;
  margin-bottom: 8px;
}

.task__map-actions {
  width: 100%;
  margin-bottom: 6px;
}

.task__transfer {
  width: 100%;
  display: flex;
  align-items: center;
}

.task__transfer :deep(.el-transfer-panel) {
  flex: 1;
  min-width: 0;
}

.task__transfer :deep(.el-transfer-panel__item) {
  height: auto;
  min-height: 40px;
  line-height: 1.4;
  display: flex;
  align-items: center;
}

.task__transfer-item {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 4px 0;
  min-width: 0;
}

.task__transfer-thumb {
  width: 40px;
  height: 26px;
  border-radius: 4px;
  object-fit: cover;
  flex-shrink: 0;
  border: 1px solid var(--el-border-color-lighter);
}

.task__transfer-thumb--empty {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 11px;
  color: var(--el-text-color-placeholder);
  background: var(--el-fill-color-light);
}

.task__transfer-label {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.task__hint {
  width: 100%;
  font-size: 12px;
  line-height: 1.6;
  color: var(--el-text-color-secondary);
}

.task__pager {
  justify-content: flex-end;
  margin-top: 16px;
}
</style>
