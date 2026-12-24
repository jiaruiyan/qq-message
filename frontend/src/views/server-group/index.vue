<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { Delete, EditPen, Plus, Refresh, Search } from '@element-plus/icons-vue'
import { ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import 'element-plus/es/components/message-box/style/css'

import {
  serverGroupApi,
  type ServerGroupItem,
  type ServerGroupPayload,
  type ServerGroupQuery,
} from '@/api/server-group'
import ServerAddrListInput from '@/components/ServerAddrListInput.vue'
import {
  cleanServerTargets,
  emptyServerTarget,
  findInvalidServerTarget,
  formatServerTargetLabel,
  normalizeServerTargets,
  type ServerTargetItem,
} from '@/util/addr'

/* ---------------- 列表 & 查询 ---------------- */

const loading = ref(false)
const rows = ref<ServerGroupItem[]>([])
const total = ref(0)

const query = reactive<ServerGroupQuery>({
  keyword: '',
  current: 1,
  size: 10,
})

async function load() {
  loading.value = true
  const page = await serverGroupApi.page(query).catch(() => null)
  loading.value = false
  if (!page) return
  rows.value = page.records
  total.value = page.total
}

function search() {
  query.current = 1
  void load()
}

function reset() {
  query.keyword = ''
  query.current = 1
  void load()
}

/* ---------------- 新增 / 编辑弹窗 ---------------- */

const dialogVisible = ref(false)
const submitting = ref(false)
const formRef = ref<FormInstance>()
const editingId = ref<number | null>(null)

interface ServerGroupForm {
  name: string
  serverIpList: ServerTargetItem[]
  remark: string
}

const form = reactive<ServerGroupForm>({
  name: '',
  serverIpList: [emptyServerTarget()],
  remark: '',
})

const rules: FormRules<ServerGroupForm> = {
  name: [
    { required: true, message: '请输入服务器组名称', trigger: 'blur' },
    { max: 100, message: '服务器组名称不能超过 100 个字符', trigger: 'blur' },
  ],
  serverIpList: [
    {
      validator: (_rule, value: ServerTargetItem[], callback) => {
        const rawList = value ?? []
        if (rawList.some((item) => !(item?.addr ?? '').trim())) {
          callback(new Error('服务器地址列表不能包含空行，请填写或删除空白项'))
          return
        }
        const cleaned = cleanServerTargets(rawList)
        if (cleaned.length === 0) {
          callback(new Error('请至少填写一条服务器地址（格式 ip:port）'))
          return
        }
        if (cleaned.length > 50) {
          callback(new Error('服务器地址最多 50 条'))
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
      },
      trigger: ['blur', 'change'],
    },
  ],
  remark: [{ max: 300, message: '备注不能超过 300 个字符', trigger: 'blur' }],
}

const dialogTitle = computed(() => (editingId.value === null ? '新增服务器组' : '编辑服务器组'))

function resetForm() {
  Object.assign(form, { name: '', serverIpList: [emptyServerTarget()], remark: '' })
  formRef.value?.clearValidate()
}

function openCreate() {
  editingId.value = null
  resetForm()
  dialogVisible.value = true
}

function openEdit(row: ServerGroupItem) {
  editingId.value = row.id
  const normalized = normalizeServerTargets(row.serverIpList)
  Object.assign(form, {
    name: row.name,
    serverIpList: normalized.length ? normalized : [emptyServerTarget()],
    remark: row.remark ?? '',
  })
  formRef.value?.clearValidate()
  dialogVisible.value = true
}

async function submit() {
  const instance = formRef.value
  if (!instance) return
  const valid = await instance.validate().catch(() => false)
  if (!valid) return

  submitting.value = true
  const payload: ServerGroupPayload = {
    id: editingId.value ?? undefined,
    name: form.name,
    serverIpList: cleanServerTargets(form.serverIpList),
    remark: form.remark.trim() || undefined,
  }

  const saved = await (editingId.value === null
    ? serverGroupApi.create(payload)
    : serverGroupApi.update(payload)
  ).catch(() => null)
  submitting.value = false

  if (!saved) return
  ElMessage.success(editingId.value === null ? '新增成功' : '保存成功')
  dialogVisible.value = false
  if (editingId.value === null) {
    query.keyword = ''
    query.current = 1
  }
  void load()
}

async function remove(row: ServerGroupItem) {
  const confirmed = await ElMessageBox.confirm(
    `确认删除服务器组「${row.name}」吗？已被任务引用的 IP 列表不受影响。`,
    '删除确认',
    { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
  ).catch(() => false)
  if (!confirmed) return

  const done = await serverGroupApi
    .remove(row.id)
    .then(() => true)
    .catch(() => false)
  if (!done) return

  ElMessage.success('已删除')
  void load()
}

function formatTime(value: string | null) {
  return value ? value.replace('T', ' ') : '—'
}

function ipText(items: ServerTargetItem[]) {
  return items?.length ? items.map(formatServerTargetLabel).join('，') : '—'
}

onMounted(() => void load())
</script>

<template>
  <div class="server-group">
    <el-card shadow="never" class="server-group__card">
      <template #header>
        <div class="server-group__header">
          <span class="server-group__title">服务器组配置</span>
          <el-button type="primary" :icon="Plus" @click="openCreate">新增服务器组</el-button>
        </div>
      </template>

      <el-form :inline="true" class="server-group__search" @submit.prevent="search">
        <el-form-item label="组名称">
          <el-input
            v-model="query.keyword"
            placeholder="模糊搜索组名称"
            clearable
            class="server-group__input"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :icon="Search" :loading="loading" @click="search">
            查询
          </el-button>
          <el-button :icon="Refresh" @click="reset">重置</el-button>
        </el-form-item>
      </el-form>

      <el-table v-loading="loading" :data="rows" border stripe>
        <el-table-column prop="id" label="ID" width="70" />
        <el-table-column prop="name" label="组名称" min-width="150" show-overflow-tooltip />
        <el-table-column label="地址数量" width="90" align="center">
          <template #default="{ row }">{{ row.serverIpList?.length ?? 0 }}</template>
        </el-table-column>
        <el-table-column label="服务器地址列表 (IP:Port)" min-width="260" show-overflow-tooltip>
          <template #default="{ row }">{{ ipText(row.serverIpList) }}</template>
        </el-table-column>
        <el-table-column prop="remark" label="备注" min-width="160" show-overflow-tooltip>
          <template #default="{ row }">{{ row.remark || '—' }}</template>
        </el-table-column>
        <el-table-column label="更新时间" width="170">
          <template #default="{ row }">{{ formatTime(row.updateTime) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="150" fixed="right">
          <template #default="{ row }">
            <el-button
              link
              type="primary"
              :icon="EditPen"
              @click="openEdit(row as ServerGroupItem)"
            >
              编辑
            </el-button>
            <el-button link type="danger" :icon="Delete" @click="remove(row as ServerGroupItem)">
              删除
            </el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="还没有配置服务器组" :image-size="72" />
        </template>
      </el-table>

      <el-pagination
        v-model:current-page="query.current"
        v-model:page-size="query.size"
        :total="total"
        :page-sizes="[10, 20, 50]"
        layout="total, sizes, prev, pager, next"
        background
        class="server-group__pager"
        @current-change="load"
        @size-change="search"
      />
    </el-card>

    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="680px" :close-on-click-modal="false">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="100px">
        <el-form-item label="组名称" prop="name">
          <el-input v-model="form.name" maxlength="100" placeholder="如 僵尸逃跑一区" show-word-limit />
        </el-form-item>
        <el-form-item label="IP:Port 列表" prop="serverIpList">
          <ServerAddrListInput
            v-model="form.serverIpList"
            placeholder="格式 ip:port，如 202.189.10.196:27002"
          />
          <div class="server-group__hint">
            支持逐条选择查询方式：默认「优先 Steam API → A2S_INFO」，也可切换为「单 Steam API」或「单 A2S_INFO」。
          </div>
        </el-form-item>
        <el-form-item label="备注" prop="remark">
          <el-input
            v-model="form.remark"
            type="textarea"
            :rows="2"
            maxlength="300"
            placeholder="选填"
            show-word-limit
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
.server-group {
  padding-bottom: 24px;
}

.server-group__card {
  border-radius: 12px;
}

.server-group__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

.server-group__title {
  font-size: 15px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}

.server-group__search {
  margin-bottom: 4px;
}

.server-group__input {
  width: 200px;
}

.server-group__pager {
  justify-content: flex-end;
  margin-top: 16px;
}

.server-group__hint {
  margin-top: 6px;
  font-size: 12px;
  line-height: 1.5;
  color: var(--el-text-color-secondary);
}
</style>
