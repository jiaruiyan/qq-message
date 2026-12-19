<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessageBox } from 'element-plus'
import 'element-plus/es/components/message-box/style/css'
import { Delete, Refresh, RefreshRight, Search, View } from '@element-plus/icons-vue'
import {
  pushFailLogApi,
  type PushFailLogBotOption,
  type PushFailLogItem,
  type PushFailLogTaskOption,
  type PushFailLogUserOption,
} from '@/api/push-fail-log'
import { authApi, type UserInfo } from '@/api/common/auth'

const loading = ref(false)
const clearing = ref(false)
const rows = ref<PushFailLogItem[]>([])
const total = ref(0)

const currentUser = ref<UserInfo | null>(null)
const isAdmin = computed(() => currentUser.value?.admin === true)

const userOptions = ref<PushFailLogUserOption[]>([])
const botOptions = ref<PushFailLogBotOption[]>([])
const taskOptions = ref<PushFailLogTaskOption[]>([])

const query = reactive<{
  userId: number | undefined
  botId: number | undefined
  taskId: number | undefined
  pushType: string
  keyword: string
  current: number
  size: number
}>({
  userId: undefined,
  botId: undefined,
  taskId: undefined,
  pushType: '',
  keyword: '',
  current: 1,
  size: 10,
})

const PUSH_TYPE_OPTIONS = [
  { label: '定时推送', value: 'TASK' },
  { label: '测试推送', value: 'TEST' },
]

/** 管理员选定人员后，机器人下拉自动收窄到该人员名下的机器人 */
const filteredBotOptions = computed(() => {
  if (query.userId === undefined) {
    return botOptions.value
  }
  return botOptions.value.filter((bot) => bot.createUserId === query.userId)
})

/** 任务下拉随已选人员和已选机器人联动收窄 */
const filteredTaskOptions = computed(() => {
  return taskOptions.value.filter((task) => {
    if (query.userId !== undefined && task.createUserId !== query.userId) {
      return false
    }
    if (query.botId !== undefined && task.botId !== null && task.botId !== query.botId) {
      return false
    }
    return true
  })
})

const hasActiveFilter = computed(() => {
  return (
    query.userId !== undefined ||
    query.botId !== undefined ||
    query.taskId !== undefined ||
    Boolean(query.pushType) ||
    Boolean(query.keyword.trim())
  )
})

async function load() {
  loading.value = true
  const page = await pushFailLogApi.page(query).catch(() => null)
  loading.value = false
  if (!page) return

  rows.value = page.records
  total.value = page.total

  if (page.records.length === 0 && query.current > 1) {
    query.current -= 1
    await load()
  }
}

async function loadOptions() {
  const res = await pushFailLogApi.options().catch(() => null)
  if (!res) return
  userOptions.value = res.users ?? []
  botOptions.value = res.bots ?? []
  taskOptions.value = res.tasks ?? []
}

async function refreshAll() {
  await Promise.all([load(), loadOptions()])
}

function onUserChange() {
  if (
    query.botId !== undefined &&
    !filteredBotOptions.value.some((bot) => bot.id === query.botId)
  ) {
    query.botId = undefined
  }
  if (
    query.taskId !== undefined &&
    !filteredTaskOptions.value.some((task) => task.id === query.taskId)
  ) {
    query.taskId = undefined
  }
  search()
}

function onBotChange() {
  if (
    query.taskId !== undefined &&
    !filteredTaskOptions.value.some((task) => task.id === query.taskId)
  ) {
    query.taskId = undefined
  }
  search()
}

function search() {
  query.current = 1
  void load()
}

function reset() {
  query.userId = undefined
  query.botId = undefined
  query.taskId = undefined
  query.pushType = ''
  query.keyword = ''
  query.current = 1
  void load()
}

function userOptionLabel(user: PushFailLogUserOption): string {
  if (user.name && user.name !== user.account) {
    return `${user.name}（${user.account}）#${user.id}`
  }
  return `${user.account} #${user.id}`
}

function botOptionLabel(bot: PushFailLogBotOption): string {
  const suffix = bot.deleted ? '（已删除）' : ''
  return `${bot.name} #${bot.id}${suffix}`
}

function taskOptionLabel(task: PushFailLogTaskOption): string {
  const suffix = task.deleted ? '（已删除）' : ''
  return `${task.name} #${task.id}${suffix}`
}

function userCellText(row: PushFailLogItem): string {
  if (row.userName && row.userAccount && row.userName !== row.userAccount) {
    return `${row.userName}（${row.userAccount}）`
  }
  if (row.userName || row.userAccount) {
    return (row.userName || row.userAccount) as string
  }
  return `#${row.createUserId}`
}

function botCellText(row: PushFailLogItem): string {
  return row.botName ? `${row.botName} #${row.botId}` : `#${row.botId}`
}

function taskCellText(row: PushFailLogItem): string {
  if (row.taskName && row.taskId !== null) {
    return `${row.taskName} #${row.taskId}`
  }
  if (row.taskId !== null) {
    return `#${row.taskId}`
  }
  return '—'
}

function groupCellText(row: PushFailLogItem): string {
  return row.groupName ? `${row.groupName}（${row.groupOpenid}）` : row.groupOpenid
}

function serverMapCellText(row: PushFailLogItem): string {
  const parts: string[] = []
  if (row.serverAddr) parts.push(row.serverAddr)
  if (row.mapName) parts.push(row.mapName)
  return parts.length ? parts.join(' · ') : '—'
}

function pushTypeText(type: string): string {
  return type === 'TEST' ? '测试推送' : '定时推送'
}

function formatTime(value: string | null): string {
  if (!value) return '-'
  return value.replace('T', ' ').slice(0, 19)
}

/* ---------------- 详情弹窗 ---------------- */

const detailVisible = ref(false)
const currentDetail = ref<PushFailLogItem | null>(null)

function openDetail(row: PushFailLogItem) {
  currentDetail.value = row
  detailVisible.value = true
}

/* ---------------- 删除与清理 ---------------- */

async function removeRow(row: PushFailLogItem) {
  const confirmed = await ElMessageBox.confirm(
    `确认删除这条推送失败日志（ID: ${row.id}）吗？`,
    '删除确认',
    { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
  ).catch(() => false)
  if (!confirmed) return

  const done = await pushFailLogApi
    .remove(row.id)
    .then(() => true)
    .catch(() => false)
  if (!done) return

  ElMessage.success('已删除')
  void refreshAll()
}

async function clearLogs() {
  if (total.value === 0) return
  const tip = hasActiveFilter.value
    ? `确认清理当前筛选条件下的 ${total.value} 条推送失败日志吗？该操作不可恢复。`
    : `确认清空当前可见的全部 ${total.value} 条推送失败日志吗？该操作不可恢复。`

  const confirmed = await ElMessageBox.confirm(tip, '清理日志确认', {
    type: 'warning',
    confirmButtonText: '确认清理',
    cancelButtonText: '取消',
  }).catch(() => false)
  if (!confirmed) return

  clearing.value = true
  const count = await pushFailLogApi
    .clear({
      userId: query.userId,
      botId: query.botId,
      taskId: query.taskId,
      pushType: query.pushType,
      keyword: query.keyword,
    })
    .catch(() => null)
  clearing.value = false
  if (count === null) return

  ElMessage.success(`已清理 ${count} 条失败日志`)
  query.current = 1
  void refreshAll()
}

onMounted(async () => {
  await Promise.all([
    load(),
    loadOptions(),
    authApi.me().then(
      (u) => {
        currentUser.value = u
      },
      () => null,
    ),
  ])
})
</script>

<template>
  <div class="fail-log">
    <el-card shadow="never" class="fail-log__card">
      <template #header>
        <div class="fail-log__header">
          <span class="fail-log__title">推送失败日志</span>
          <div class="fail-log__actions">
            <el-button :icon="RefreshRight" :loading="loading" @click="refreshAll">刷新</el-button>
            <el-button
              type="danger"
              plain
              :icon="Delete"
              :loading="clearing"
              :disabled="total === 0"
              @click="clearLogs"
            >
              {{ hasActiveFilter ? '清理筛选日志' : '清空日志' }}
            </el-button>
          </div>
        </div>
      </template>

      <el-form :inline="true" :model="query" class="fail-log__search" @submit.prevent>
        <el-form-item v-if="isAdmin" label="人员">
          <el-select
            v-model="query.userId"
            placeholder="全部人员"
            clearable
            filterable
            class="fail-log__select--user"
            @change="onUserChange"
          >
            <el-option
              v-for="user in userOptions"
              :key="user.id"
              :label="userOptionLabel(user)"
              :value="user.id"
            />
          </el-select>
        </el-form-item>

        <el-form-item label="机器人">
          <el-select
            v-model="query.botId"
            placeholder="全部机器人"
            clearable
            filterable
            class="fail-log__select--bot"
            @change="onBotChange"
          >
            <el-option
              v-for="bot in filteredBotOptions"
              :key="bot.id"
              :label="botOptionLabel(bot)"
              :value="bot.id"
            />
          </el-select>
        </el-form-item>

        <el-form-item label="任务">
          <el-select
            v-model="query.taskId"
            placeholder="全部任务"
            clearable
            filterable
            class="fail-log__select--task"
            @change="search"
          >
            <el-option
              v-for="task in filteredTaskOptions"
              :key="task.id"
              :label="taskOptionLabel(task)"
              :value="task.id"
            />
          </el-select>
        </el-form-item>

        <el-form-item label="类型">
          <el-select
            v-model="query.pushType"
            placeholder="全部类型"
            clearable
            class="fail-log__select--type"
            @change="search"
          >
            <el-option
              v-for="item in PUSH_TYPE_OPTIONS"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </el-form-item>

        <el-form-item label="关键词">
          <el-input
            v-model="query.keyword"
            placeholder="失败原因 / 群 / 服务器 / 地图"
            clearable
            class="fail-log__input--keyword"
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

      <el-table v-loading="loading" :data="rows" border stripe class="fail-log__table">
        <el-table-column prop="id" label="ID" width="76" />
        <el-table-column label="类型" width="96">
          <template #default="{ row }">
            <el-tag
              :type="(row as PushFailLogItem).pushType === 'TEST' ? 'info' : 'warning'"
              size="small"
              disable-transitions
            >
              {{ pushTypeText((row as PushFailLogItem).pushType) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column v-if="isAdmin" label="所属人员" min-width="135" show-overflow-tooltip>
          <template #default="{ row }">{{ userCellText(row as PushFailLogItem) }}</template>
        </el-table-column>
        <el-table-column label="任务" min-width="145" show-overflow-tooltip>
          <template #default="{ row }">{{ taskCellText(row as PushFailLogItem) }}</template>
        </el-table-column>
        <el-table-column label="机器人" min-width="145" show-overflow-tooltip>
          <template #default="{ row }">{{ botCellText(row as PushFailLogItem) }}</template>
        </el-table-column>
        <el-table-column label="目标群" min-width="165" show-overflow-tooltip>
          <template #default="{ row }">{{ groupCellText(row as PushFailLogItem) }}</template>
        </el-table-column>
        <el-table-column label="服务器 / 地图" min-width="175" show-overflow-tooltip>
          <template #default="{ row }">{{ serverMapCellText(row as PushFailLogItem) }}</template>
        </el-table-column>
        <el-table-column label="失败原因" min-width="260" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="fail-log__error-cell">{{ (row as PushFailLogItem).errorMsg }}</span>
          </template>
        </el-table-column>
        <el-table-column label="失败时间" width="168">
          <template #default="{ row }">
            {{ formatTime((row as PushFailLogItem).createTime) }}
          </template>
        </el-table-column>
        <el-table-column label="操作" width="130" fixed="right">
          <template #default="{ row }">
            <el-button
              link
              type="primary"
              :icon="View"
              @click="openDetail(row as PushFailLogItem)"
            >
              详情
            </el-button>
            <el-button
              link
              type="danger"
              :icon="Delete"
              @click="removeRow(row as PushFailLogItem)"
            >
              删除
            </el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无推送失败记录" :image-size="72" />
        </template>
      </el-table>

      <el-pagination
        v-model:current-page="query.current"
        v-model:page-size="query.size"
        :total="total"
        :page-sizes="[10, 20, 50]"
        layout="total, sizes, prev, pager, next"
        background
        class="fail-log__pager"
        @current-change="load"
        @size-change="search"
      />
    </el-card>

    <el-dialog
      v-model="detailVisible"
      title="推送失败详情"
      width="640px"
      :close-on-click-modal="true"
    >
      <el-descriptions v-if="currentDetail" :column="1" border size="default">
        <el-descriptions-item label="日志 ID">{{ currentDetail.id }}</el-descriptions-item>
        <el-descriptions-item label="推送类型">
          <el-tag
            :type="currentDetail.pushType === 'TEST' ? 'info' : 'warning'"
            size="small"
            disable-transitions
          >
            {{ pushTypeText(currentDetail.pushType) }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item v-if="isAdmin" label="所属人员">
          {{ userCellText(currentDetail) }}（ID: {{ currentDetail.createUserId }}）
        </el-descriptions-item>
        <el-descriptions-item label="关联任务">
          {{ taskCellText(currentDetail) }}
        </el-descriptions-item>
        <el-descriptions-item label="关联机器人">
          {{ botCellText(currentDetail) }}
        </el-descriptions-item>
        <el-descriptions-item label="目标群名称">
          {{ currentDetail.groupName || '—' }}
        </el-descriptions-item>
        <el-descriptions-item label="群 group_openid">
          <code class="fail-log__code">{{ currentDetail.groupOpenid }}</code>
        </el-descriptions-item>
        <el-descriptions-item v-if="currentDetail.serverAddr || currentDetail.serverName" label="服务器">
          <span v-if="currentDetail.serverName">{{ currentDetail.serverName }}（{{ currentDetail.serverAddr || '—' }}）</span>
          <span v-else>{{ currentDetail.serverAddr }}</span>
        </el-descriptions-item>
        <el-descriptions-item v-if="currentDetail.mapName" label="触发地图">
          {{ currentDetail.mapName }}
        </el-descriptions-item>
        <el-descriptions-item label="失败时间">
          {{ formatTime(currentDetail.createTime) }}
        </el-descriptions-item>
        <el-descriptions-item label="失败原因">
          <div class="fail-log__detail-error">{{ currentDetail.errorMsg }}</div>
        </el-descriptions-item>
      </el-descriptions>

      <template #footer>
        <el-button @click="detailVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.fail-log {
  padding-bottom: 24px;
}

.fail-log__card {
  border-radius: 12px;
}

.fail-log__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

.fail-log__title {
  font-size: 15px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}

.fail-log__actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.fail-log__search {
  margin-bottom: 4px;
}

.fail-log__select--user {
  width: 180px;
}

.fail-log__select--bot {
  width: 180px;
}

.fail-log__select--task {
  width: 180px;
}

.fail-log__select--type {
  width: 130px;
}

.fail-log__input--keyword {
  width: 220px;
}

.fail-log__error-cell {
  color: var(--el-color-danger);
}

.fail-log__code {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 12px;
  word-break: break-all;
}

.fail-log__detail-error {
  max-height: 220px;
  overflow-y: auto;
  line-height: 1.6;
  color: var(--el-color-danger);
  white-space: pre-wrap;
  word-break: break-word;
}

.fail-log__pager {
  justify-content: flex-end;
  margin-top: 16px;
}
</style>
