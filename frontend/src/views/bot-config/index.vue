<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
// ElMessage 由 unplugin-auto-import 注入（含样式）；ElMessageBox 不在注入清单里，
// 只能显式引入，顺带把它需要的样式也手动带上，否则确认框没有样式
import { ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import 'element-plus/es/components/message-box/style/css'
import { Delete, EditPen, Plus, Refresh, RefreshRight, Search } from '@element-plus/icons-vue'
import {
  botConfigApi,
  type BotConfigItem,
  type BotConfigPayload,
  type BotInstanceItem,
} from '@/api/bot-config'
import { authApi, type UserInfo } from '@/api/common/auth'

const loading = ref(false)
const rows = ref<BotConfigItem[]>([])
const total = ref(0)

/** 机器人运行期实例的状态，key 是机器人 id；实例状态是进程内的，页面每次拉列表都顺带刷一次 */
const instances = ref<BotInstanceItem[]>([])
const instanceMap = computed(() => new Map(instances.value.map((item) => [item.botId, item])))
const reloadingId = ref<number | null>(null)

/** 当前登录人；管理员要多了"创建人"一列，所以进页面先问一次 */
const currentUser = ref<UserInfo | null>(null)
const isAdmin = computed(() => currentUser.value?.admin === true)

/** 查询条件 + 分页，全部放一个对象里方便整体传给 api 层 */
const query = reactive({
  id: '',
  name: '',
  current: 1,
  size: 10,
})

async function load() {
  loading.value = true
  const page = await botConfigApi.page(query).catch(() => null)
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

async function loadInstances() {
  // 状态接口只读后端注册表，不会去打 QQ，失败了就退回"未启动"显示，不拦列表
  const list = await botConfigApi.instances().catch(() => null)
  if (list) instances.value = list
}

function instanceOf(row: BotConfigItem): BotInstanceItem | null {
  return instanceMap.value.get(row.id) ?? null
}

/** 注册表里查不到就是 NOT_RUNNING：可能这台机器人是在另一个进程里新建的，或者启动扫描时库还没连上 */
function statusOf(row: BotConfigItem): { text: string; type: 'success' | 'danger' | 'info' } {
  const item = instanceOf(row)
  if (!item) return { text: '未启动', type: 'info' }
  if (item.status === 'READY') return { text: item.statusText, type: 'success' }
  if (item.status === 'NOT_READY') return { text: item.statusText, type: 'danger' }
  return { text: item.statusText, type: 'info' }
}

/** 悬浮把失败原因和 token 有效期一起给出，排查时不用再去看后端日志 */
function statusDetail(row: BotConfigItem): string {
  const item = instanceOf(row)
  if (!item) return '当前进程里还没有它的实例，点「刷新凭证」可以立即建一个'
  const parts: string[] = []
  if (item.lastError) parts.push(`原因：${item.lastError}`)
  parts.push(item.tokenExpireTime ? `token 过期于 ${formatTime(item.tokenExpireTime)}` : 'token 由 SDK 自动维护')
  if (item.registeredTime) parts.push(`实例建于 ${formatTime(item.registeredTime)}`)
  return parts.join('\n')
}

async function reloadInstance(row: BotConfigItem) {
  reloadingId.value = row.id
  // 这个按钮会真的取一次凭证，所以慢一点是预期的
  const state = await botConfigApi.reloadInstance(row.id).catch(() => null)
  reloadingId.value = null
  if (!state) return
  upsertInstance(state)
  if (state.status === 'READY') {
    ElMessage.success(`「${row.name}」实例已就绪`)
  } else {
    ElMessage.warning(`「${row.name}」仍未就绪：${state.lastError ?? '原因未知'}`)
  }
}

function upsertInstance(state: BotInstanceItem) {
  const index = instances.value.findIndex((item) => item.botId === state.botId)
  if (index === -1) instances.value.push(state)
  else instances.value.splice(index, 1, state)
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

/* ---------------- 新增 / 编辑弹窗 ---------------- */

const dialogVisible = ref(false)
const submitting = ref(false)
const formRef = ref<FormInstance>()
const editingId = ref<number | null>(null)

const form = reactive<BotConfigPayload>({
  name: '',
  appId: '',
  appSecret: '',
  remark: '',
})

/**
 * 长度上限和 bot_config 建表语句的列宽一致，超了后端也会返回 400。
 * AppSecret 只在新增时必填：接口不回显 secret，编辑时留空就是沿用原值。
 */
const rules = computed<FormRules<BotConfigPayload>>(() => ({
  name: [
    { required: true, message: '请输入机器人名字', trigger: 'blur' },
    { max: 100, message: '名字不能超过 100 个字符', trigger: 'blur' },
  ],
  appId: [
    { required: true, message: '请输入 AppId', trigger: 'blur' },
    { max: 60, message: 'AppId 不能超过 60 个字符', trigger: 'blur' },
  ],
  appSecret: [
    { required: editingId.value === null, message: '请输入 AppSecret', trigger: 'blur' },
    { max: 60, message: 'AppSecret 不能超过 60 个字符', trigger: 'blur' },
  ],
}))

const dialogTitle = computed(() => (editingId.value === null ? '新增机器人' : '编辑机器人'))

function resetForm() {
  Object.assign(form, { name: '', appId: '', appSecret: '', remark: '' })
  formRef.value?.clearValidate()
}

function openCreate() {
  editingId.value = null
  resetForm()
  dialogVisible.value = true
}

function openEdit(row: BotConfigItem) {
  editingId.value = row.id
  Object.assign(form, {
    name: row.name,
    appId: row.appId,
    // 接口不返回 secret，这里没有原值可回填，留空即"不修改"
    appSecret: '',
    remark: row.remark ?? '',
  })
  dialogVisible.value = true
}

async function submit() {
  const instance = formRef.value
  if (!instance) return
  const valid = await instance.validate().catch(() => false)
  if (!valid) return

  submitting.value = true
  const editing = editingId.value === null ? null : editingId.value
  const appSecret = form.appSecret?.trim()
  const payload: BotConfigPayload = {
    id: editing ?? undefined,
    name: form.name,
    appId: form.appId,
    remark: form.remark,
  }
  // 编辑时空 secret 干脆不发，避免后端把"没填"和"填了空串"混在一起
  if (appSecret) payload.appSecret = appSecret

  const saved = await (editing === null
    ? botConfigApi.create(payload)
    : botConfigApi.update(payload)
  ).catch(() => null)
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
  // 新增/修改都会让后端同步动实例（改密钥则换新实例），所以顺手把状态一起拉回来
  void load()
  void loadInstances()
}

async function remove(row: BotConfigItem) {
  const confirmed = await ElMessageBox.confirm(
    `确认删除机器人「${row.name}」吗？删除后可用同一个 AppId 重新添加。`,
    '删除确认',
    { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
  ).catch(() => false)
  if (!confirmed) return

  const done = await botConfigApi
    .remove(row.id)
    .then(() => true)
    .catch(() => false)
  if (!done) return

  ElMessage.success('已删除')
  // 删除会连实例一起从注册表摘掉，状态列要跟着变，所以不用等下一次拉取
  instances.value = instances.value.filter((item) => item.botId !== row.id)
  void load()
}

/** 后端返回 ISO 字符串，列表里显示成 "年-月-日 时:分:秒" 更省眼位 */
function formatTime(value: string | null): string {
  if (!value) return '-'
  return value.replace('T', ' ').slice(0, 19)
}

onMounted(async () => {
  // 列表和"我是谁"互不依赖，一起发出去省一个来回
  await Promise.all([
    load(),
    loadInstances(),
    authApi.me().then((u) => {
      currentUser.value = u
    }, () => null),
  ])
})
</script>

<template>
  <div class="bot">
    <el-card shadow="never" class="bot__card">
      <template #header>
        <div class="bot__header">
          <span class="bot__title">机器人配置</span>
          <el-button type="primary" :icon="Plus" @click="openCreate">新增机器人</el-button>
        </div>
      </template>

      <el-form :inline="true" :model="query" class="bot__search" @submit.prevent>
        <el-form-item label="ID">
          <el-input
            v-model="query.id"
            placeholder="精确查询"
            clearable
            class="bot__input--id"
            @keyup.enter="search"
            @clear="search"
          />
        </el-form-item>
        <el-form-item label="名字">
          <el-input
            v-model="query.name"
            placeholder="模糊查询"
            clearable
            class="bot__input--name"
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

      <el-table v-loading="loading" :data="rows" border stripe class="bot__table">
        <el-table-column prop="id" label="ID" width="80" />
        <el-table-column prop="name" label="名字" min-width="140" show-overflow-tooltip />
        <el-table-column prop="appId" label="AppId" min-width="160" show-overflow-tooltip />
        <!-- 接口不返回 AppSecret，列表里也就没有这一列；密钥只在新增/修改时写入 -->
        <el-table-column v-if="isAdmin" label="创建人" width="110">
          <template #default="{ row }">#{{ row.createUserId ?? '-' }}</template>
        </el-table-column>
        <el-table-column label="实例状态" width="110">
          <template #default="{ row }">
            <!-- 悬浮给出失败原因和 token 有效期，点旁边的"刷新凭证"可以立即重试 -->
            <el-tooltip :content="statusDetail(row as BotConfigItem)" placement="top">
              <el-tag :type="statusOf(row as BotConfigItem).type" size="small" disable-transitions>
                {{ statusOf(row as BotConfigItem).text }}
              </el-tag>
            </el-tooltip>
          </template>
        </el-table-column>
        <el-table-column label="备注" min-width="160" show-overflow-tooltip>
          <template #default="{ row }">{{ row.remark || '-' }}</template>
        </el-table-column>
        <el-table-column label="创建时间" width="170">
          <template #default="{ row }">{{ formatTime(row.createTime) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="230" fixed="right">
          <!-- el-table 的插槽 row 是 DefaultRow，这里断言回业务类型，避免处理函数签名变成 any -->
          <template #default="{ row }">
            <el-button link type="primary" :icon="EditPen" @click="openEdit(row as BotConfigItem)">
              编辑
            </el-button>
            <el-button
              link
              type="primary"
              :icon="RefreshRight"
              :loading="reloadingId === (row as BotConfigItem).id"
              @click="reloadInstance(row as BotConfigItem)"
            >
              刷新凭证
            </el-button>
            <el-button link type="danger" :icon="Delete" @click="remove(row as BotConfigItem)">
              删除
            </el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="没有匹配的机器人配置" :image-size="72" />
        </template>
      </el-table>

      <el-pagination
        v-model:current-page="query.current"
        v-model:page-size="query.size"
        :total="total"
        :page-sizes="[10, 20, 50]"
        layout="total, sizes, prev, pager, next"
        background
        class="bot__pager"
        @current-change="load"
        @size-change="search"
      />
    </el-card>

    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="460px" :close-on-click-modal="false">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="92px">
        <el-form-item label="名字" prop="name">
          <el-input v-model="form.name" maxlength="100" placeholder="机器人名字" show-word-limit />
        </el-form-item>
        <el-form-item label="AppId" prop="appId">
          <el-input v-model="form.appId" maxlength="60" placeholder="开放平台 AppId" show-word-limit />
        </el-form-item>
        <el-form-item label="AppSecret" prop="appSecret">
          <el-input
            v-model="form.appSecret"
            maxlength="60"
            :placeholder="editingId === null ? '开放平台 AppSecret' : '留空表示不修改'"
            show-word-limit
          />
          <div v-if="editingId !== null" class="bot__hint">
            AppSecret 不会被回显，留空即沿用原来的密钥，需要更换时重新填写。
          </div>
        </el-form-item>
        <el-form-item label="备注" prop="remark">
          <el-input
            v-model="form.remark"
            type="textarea"
            :rows="2"
            maxlength="300"
            show-word-limit
            placeholder="选填"
          />
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submit">
          {{ editingId === null ? '新增' : '保存' }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
/* 内容区不再限宽居中，卡片直接铺满 el-main，表格能放下更多列 */
.bot {
  padding-bottom: 24px;
}

.bot__card {
  border-radius: 12px;
}

.bot__hint {
  width: 100%;
  font-size: 12px;
  line-height: 1.6;
  color: var(--el-text-color-secondary);
}

.bot__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

.bot__title {
  font-size: 15px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}

.bot__search {
  margin-bottom: 4px;
}

.bot__input--id {
  width: 120px;
}

.bot__input--name {
  width: 180px;
}

.bot__pager {
  justify-content: flex-end;
  margin-top: 16px;
}
</style>
