<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
// ElMessage 由 unplugin-auto-import 注入（含样式）；ElMessageBox 不在注入清单里，
// 只能显式引入，顺带把它需要的样式也手动带上，否则确认框没有样式
import {
  ElMessageBox,
  type FormInstance,
  type FormRules,
  type UploadRequestOptions,
} from 'element-plus'
import 'element-plus/es/components/message-box/style/css'
import { Delete, EditPen, Plus, Refresh, Search } from '@element-plus/icons-vue'
import {
  mapInfoApi,
  uploadImageToCos,
  type MapInfoItem,
  type MapInfoPayload,
} from '@/api/map'
import { RequestError } from '@/util/request'
import { authApi, type UserInfo } from '@/api/common/auth'
import { userConfigApi } from '@/api/user-config'
import { GAME_TYPES, gameLabel } from '@/util/game'

/** 图片大小上限；签名接口只校验类型，体积在浏览器这边先挡 */
const MAX_IMAGE_SIZE = 5 * 1024 * 1024

const loading = ref(false)
const rows = ref<MapInfoItem[]>([])
const total = ref(0)

/** 当前登录人：地图全局共享，但写操作只有管理员能做 */
const currentUser = ref<UserInfo | null>(null)
const isAdmin = computed(() => currentUser.value?.admin === true)

const query = reactive({
  keyword: '',
  gameType: undefined as number | undefined,
  current: 1,
  size: 10,
})

async function load() {
  loading.value = true
  const page = await mapInfoApi.page(query).catch(() => null)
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

function search() {
  query.current = 1
  void load()
}

function reset() {
  query.keyword = ''
  query.gameType = undefined
  query.current = 1
  void load()
}

/* ---------------- 新增 / 编辑弹窗 ---------------- */

const dialogVisible = ref(false)
const submitting = ref(false)
const uploading = ref(false)
const formRef = ref<FormInstance>()
const editingId = ref<number | null>(null)
const previewUrl = ref('')
const cosConfigured = ref(true)

const form = reactive<MapInfoPayload>({
  name: '',
  englishName: '',
  imageKey: '',
  gameType: 1,
})

const rules: FormRules<MapInfoPayload> = {
  name: [
    { required: true, message: '请输入地图名称', trigger: 'blur' },
    { max: 100, message: '地图名称不能超过 100 个字符', trigger: 'blur' },
  ],
  englishName: [
    { required: true, message: '请输入地图英文名称', trigger: 'blur' },
    { max: 100, message: '地图英文名称不能超过 100 个字符', trigger: 'blur' },
  ],
  gameType: [{ required: true, message: '请选择所属游戏', trigger: 'change' }],
}

const dialogTitle = computed(() => (editingId.value === null ? '新增地图' : '编辑地图'))

function resetForm() {
  Object.assign(form, { name: '', englishName: '', imageKey: '', gameType: 1 })
  previewUrl.value = ''
  formRef.value?.clearValidate()
}

async function refreshCosStatus() {
  const cfg = await userConfigApi.current().catch(() => null)
  if (cfg) {
    cosConfigured.value = cfg.cosConfigured
  }
}

function handleUploadAreaClick() {
  if (!cosConfigured.value) {
    ElMessage.warning('腾讯云 COS 未配置，无法上传图片，请先前往「配置设置」完成配置（不影响保存地图，推送时将不展示图片）')
  }
}

function openCreate() {
  editingId.value = null
  resetForm()
  void refreshCosStatus()
  dialogVisible.value = true
}

function openEdit(row: MapInfoItem) {
  editingId.value = row.id
  Object.assign(form, {
    name: row.name,
    englishName: row.englishName,
    imageKey: row.imageKey,
    gameType: row.gameType,
  })
  previewUrl.value = row.imageUrl
  void refreshCosStatus()
  dialogVisible.value = true
}

/** 浏览器先取预签名，再把文件直接 PUT 到 COS；提交时只保存对象 key */
async function uploadImage(options: UploadRequestOptions) {
  const file = options.file
  if (!file.type.startsWith('image/')) {
    ElMessage.error('只能上传图片文件')
    return
  }
  if (file.size > MAX_IMAGE_SIZE) {
    ElMessage.error('图片不能超过 5MB')
    return
  }
  uploading.value = true
  try {
    const sign = await mapInfoApi.uploadSign(file.name, file.type)
    const uploaded = await uploadImageToCos(sign, file)
    form.imageKey = uploaded.key
    previewUrl.value = uploaded.accessUrl
    // 传完立刻把"请上传地图图片"的校验标记清掉
    formRef.value?.validateField('imageKey').catch(() => undefined)
    ElMessage.success('图片上传成功')
  } catch (error) {
    // 签名接口的失败提示 request.ts 已经弹过了，这里只补直传 COS 自己的错误
    if (!(error instanceof RequestError)) {
      ElMessage.error(error instanceof Error ? error.message : '图片上传失败')
    }
  } finally {
    uploading.value = false
  }
}

async function submit() {
  const instance = formRef.value
  if (!instance) return
  const valid = await instance.validate().catch(() => false)
  if (!valid) return

  submitting.value = true
  const editing = editingId.value === null ? null : editingId.value
  const payload: MapInfoPayload = {
    id: editing ?? undefined,
    name: form.name,
    englishName: form.englishName,
    imageKey: form.imageKey,
    gameType: form.gameType,
  }

  const saved = await (editing === null
    ? mapInfoApi.create(payload)
    : mapInfoApi.update(payload)
  ).catch(() => null)
  submitting.value = false

  // 失败时 request.ts 已经把后端 msg 弹出来了
  if (!saved) return
  ElMessage.success(editing === null ? '新增成功' : '保存成功')
  dialogVisible.value = false
  // 新增时若还带着关键词条件，新记录可能被过滤掉看起来像"没生效"，所以清空条件回到第一页
  if (editing === null) {
    query.keyword = ''
    query.gameType = undefined
    query.current = 1
  }
  void load()
}

async function remove(row: MapInfoItem) {
  const confirmed = await ElMessageBox.confirm(
    `确认删除地图「${row.name}（${row.englishName}）」吗？已经保存过的任务不受影响。`,
    '删除确认',
    { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
  ).catch(() => false)
  if (!confirmed) return

  const done = await mapInfoApi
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
  // 列表和"我是谁"互不依赖，一起发出去省一个来回
  await Promise.all([
    load(),
    authApi.me().then((u) => {
      currentUser.value = u
    }, () => null),
    refreshCosStatus(),
  ])
})
</script>

<template>
  <div class="map">
    <el-card shadow="never" class="map__card">
      <template #header>
        <div class="map__header">
          <span class="map__title">地图信息</span>
          <el-button v-if="isAdmin" type="primary" :icon="Plus" @click="openCreate">
            新增地图
          </el-button>
        </div>
      </template>

      <el-form :inline="true" :model="query" class="map__search" @submit.prevent>
        <el-form-item label="关键词">
          <el-input
            v-model="query.keyword"
            placeholder="名称 / 英文名"
            clearable
            class="map__input--keyword"
            @keyup.enter="search"
            @clear="search"
          />
        </el-form-item>
        <el-form-item label="游戏">
          <el-select
            v-model="query.gameType"
            placeholder="全部"
            clearable
            class="map__input--game"
            @change="search"
          >
            <el-option
              v-for="item in GAME_TYPES"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :icon="Search" :loading="loading" @click="search">
            查询
          </el-button>
          <el-button :icon="Refresh" @click="reset">重置</el-button>
        </el-form-item>
      </el-form>

      <el-table v-loading="loading" :data="rows" border stripe class="map__table">
        <el-table-column prop="id" label="ID" width="70" />
        <el-table-column label="图片" width="90" align="center">
          <template #default="{ row }">
            <el-image
              v-if="row.imageUrl"
              :src="row.imageUrl"
              :preview-src-list="[row.imageUrl]"
              preview-teleported
              fit="cover"
              class="map__thumb"
            />
            <span v-else class="map__no-img">暂无图片</span>
          </template>
        </el-table-column>
        <el-table-column prop="name" label="地图名称" min-width="140" show-overflow-tooltip />
        <el-table-column
          prop="englishName"
          label="英文名称"
          min-width="140"
          show-overflow-tooltip
        />
        <el-table-column label="所属游戏" width="100">
          <template #default="{ row }">{{ gameLabel(row.gameType) }}</template>
        </el-table-column>
        <el-table-column label="更新时间" width="170">
          <template #default="{ row }">{{ formatTime(row.updateTime) }}</template>
        </el-table-column>
        <el-table-column v-if="isAdmin" label="操作" width="150" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" :icon="EditPen" @click="openEdit(row as MapInfoItem)">
              编辑
            </el-button>
            <el-button link type="danger" :icon="Delete" @click="remove(row as MapInfoItem)">
              删除
            </el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="没有匹配的地图" :image-size="72" />
        </template>
      </el-table>

      <el-pagination
        v-model:current-page="query.current"
        v-model:page-size="query.size"
        :total="total"
        :page-sizes="[10, 20, 50]"
        layout="total, sizes, prev, pager, next"
        background
        class="map__pager"
        @current-change="load"
        @size-change="search"
      />
    </el-card>

    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="520px" :close-on-click-modal="false">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="110px">
        <el-form-item label="地图名称" prop="name">
          <el-input v-model="form.name" maxlength="100" placeholder="如 沙漠 2" show-word-limit />
        </el-form-item>
        <el-form-item label="地图英文名称" prop="englishName">
          <el-input
            v-model="form.englishName"
            maxlength="100"
            placeholder="如 de_dust2"
            show-word-limit
          />
          <div class="map__hint">任务里的地图保存的就是这个名字，同一游戏内不能重复。</div>
        </el-form-item>
        <el-form-item label="所属游戏" prop="gameType">
          <el-select v-model="form.gameType" placeholder="请选择" class="map__input--game">
            <el-option
              v-for="item in GAME_TYPES"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="地图图片" prop="imageKey">
          <div @click="handleUploadAreaClick">
            <el-upload
              class="map__upload"
              :show-file-list="false"
              accept="image/*"
              :disabled="uploading || !cosConfigured"
              :http-request="uploadImage"
            >
              <div v-if="previewUrl" class="map__pic">
                <img :src="previewUrl" alt="地图图片" />
                <div class="map__pic-mask">点击更换</div>
              </div>
              <div v-else v-loading="uploading" class="map__pic map__pic--empty">
                <el-icon><Plus /></el-icon>
                <span>{{ uploading ? '上传中' : '上传图片' }}</span>
              </div>
            </el-upload>
          </div>
          <div class="map__hint">
            <template v-if="!cosConfigured">
              腾讯云 COS 未配置，无法上传图片（不影响保存地图，推送时不展示图片）。
            </template>
            <template v-else>
              选填；支持 jpg / jpeg / png / webp / gif，不超过 5MB，不传则显示「暂无图片」。
            </template>
          </div>
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" :disabled="uploading" @click="submit">
          {{ editingId === null ? '新增' : '保存' }}
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.map {
  padding-bottom: 24px;
}

.map__card {
  border-radius: 12px;
}

.map__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

.map__title {
  font-size: 15px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}

.map__search {
  margin-bottom: 4px;
}

.map__input--keyword {
  width: 200px;
}

.map__input--game {
  width: 160px;
}

.map__thumb {
  width: 56px;
  height: 36px;
  border-radius: 4px;
  vertical-align: middle;
}

.map__no-img {
  font-size: 12px;
  color: var(--el-text-color-placeholder);
}

.map__pager {
  justify-content: flex-end;
  margin-top: 16px;
}

.map__hint {
  width: 100%;
  font-size: 12px;
  line-height: 1.6;
  color: var(--el-text-color-secondary);
}

.map__upload {
  line-height: 1;
}

.map__pic {
  position: relative;
  width: 200px;
  height: 120px;
  overflow: hidden;
  border: 1px dashed var(--el-border-color);
  border-radius: 8px;
  cursor: pointer;
}

.map__pic img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.map__pic-mask {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  color: #fff;
  background: rgb(0 0 0 / 45%);
  opacity: 0;
  transition: opacity 0.2s;
}

.map__pic:hover .map__pic-mask {
  opacity: 1;
}

.map__pic--empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 6px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  background: var(--el-fill-color-lighter);
}
</style>
