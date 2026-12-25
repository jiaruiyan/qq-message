<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { Check, QuestionFilled, Refresh } from '@element-plus/icons-vue'
import type { FormInstance, FormRules } from 'element-plus'
import { userConfigApi, type UserConfigInfo } from '@/api/user-config'

const loading = ref(false)
const saving = ref(false)
const formRef = ref<FormInstance>()

const secretStatus = reactive({
  cosSecretIdSet: false,
  cosSecretKeySet: false,
  steamApiKeySet: false,
})

interface UserConfigForm {
  cosBucket: string
  cosRegion: string
  cosSecretId: string
  cosSecretKey: string
  clearCosSecretId: boolean
  clearCosSecretKey: boolean
  cosBaseUrl: string
  cosKeyPrefix: string
  cosUploadExpireSeconds: number | undefined
  steamApiKey: string
  clearSteamApiKey: boolean
  steamApiBaseUrl: string
  steamApiTimeoutMs: number | undefined
  steamProxyHost: string
  steamProxyPort: number | undefined
  a2sTimeoutMs: number | undefined
  a2sRetryCount: number | undefined
}

const form = reactive<UserConfigForm>({
  cosBucket: '',
  cosRegion: 'ap-beijing',
  cosSecretId: '',
  cosSecretKey: '',
  clearCosSecretId: false,
  clearCosSecretKey: false,
  cosBaseUrl: '',
  cosKeyPrefix: 'qq-message/map',
  cosUploadExpireSeconds: 600,
  steamApiKey: '',
  clearSteamApiKey: false,
  steamApiBaseUrl: 'https://api.steampowered.com',
  steamApiTimeoutMs: 30000,
  steamProxyHost: '',
  steamProxyPort: undefined,
  a2sTimeoutMs: 3000,
  a2sRetryCount: 2,
})

const rules: FormRules<UserConfigForm> = {
  cosUploadExpireSeconds: [
    {
      validator: (_rule, value: number | undefined, callback) => {
        if (value !== undefined && value !== null && (value <= 0 || value > 3600)) {
          callback(new Error('预签名有效期需在 1 ~ 3600 秒之间'))
          return
        }
        callback()
      },
      trigger: 'blur',
    },
  ],
  steamApiTimeoutMs: [
    {
      validator: (_rule, value: number | undefined, callback) => {
        if (value !== undefined && value !== null && (value < 1000 || value > 120000)) {
          callback(new Error('请求超时需在 1000 ~ 120000 毫秒之间'))
          return
        }
        callback()
      },
      trigger: 'blur',
    },
  ],
  steamProxyPort: [
    {
      validator: (_rule, value: number | undefined, callback) => {
        if (value !== undefined && value !== null && (value < 1 || value > 65535)) {
          callback(new Error('代理端口需在 1 ~ 65535 之间'))
          return
        }
        callback()
      },
      trigger: 'blur',
    },
  ],
  a2sTimeoutMs: [
    {
      validator: (_rule, value: number | undefined, callback) => {
        if (value !== undefined && value !== null && (value < 500 || value > 30000)) {
          callback(new Error('A2S_INFO 查询超时需在 500 ~ 30000 毫秒之间'))
          return
        }
        callback()
      },
      trigger: 'blur',
    },
  ],
  a2sRetryCount: [
    {
      validator: (_rule, value: number | undefined, callback) => {
        if (value !== undefined && value !== null && (value < 0 || value > 10)) {
          callback(new Error('A2S_INFO 重试次数需在 0 ~ 10 次之间'))
          return
        }
        callback()
      },
      trigger: 'blur',
    },
  ],
}

function applyConfig(data: UserConfigInfo) {
  form.cosBucket = data.cosBucket ?? ''
  form.cosRegion = data.cosRegion ?? 'ap-beijing'
  form.cosSecretId = ''
  form.cosSecretKey = ''
  form.clearCosSecretId = false
  form.clearCosSecretKey = false
  form.cosBaseUrl = data.cosBaseUrl ?? ''
  form.cosKeyPrefix = data.cosKeyPrefix ?? 'qq-message/map'
  form.cosUploadExpireSeconds = data.cosUploadExpireSeconds ?? 600

  form.steamApiKey = ''
  form.clearSteamApiKey = false
  form.steamApiBaseUrl = data.steamApiBaseUrl ?? 'https://api.steampowered.com'
  form.steamApiTimeoutMs = data.steamApiTimeoutMs ?? 30000
  form.steamProxyHost = data.steamProxyHost ?? ''
  form.steamProxyPort = data.steamProxyPort ?? undefined
  form.a2sTimeoutMs = data.a2sTimeoutMs ?? 3000
  form.a2sRetryCount = data.a2sRetryCount ?? 2

  secretStatus.cosSecretIdSet = data.cosSecretIdSet
  secretStatus.cosSecretKeySet = data.cosSecretKeySet
  secretStatus.steamApiKeySet = data.steamApiKeySet
}

async function load() {
  loading.value = true
  const data = await userConfigApi.current().catch(() => null)
  loading.value = false
  if (!data) return
  applyConfig(data)
}

async function submit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return

  saving.value = true
  const data = await userConfigApi
    .save({
      cosBucket: form.cosBucket || null,
      cosRegion: form.cosRegion || null,
      cosSecretId: form.cosSecretId || null,
      cosSecretKey: form.cosSecretKey || null,
      clearCosSecretId: form.clearCosSecretId,
      clearCosSecretKey: form.clearCosSecretKey,
      cosBaseUrl: form.cosBaseUrl || null,
      cosKeyPrefix: form.cosKeyPrefix || null,
      cosUploadExpireSeconds: form.cosUploadExpireSeconds ?? null,
      steamApiKey: form.steamApiKey || null,
      clearSteamApiKey: form.clearSteamApiKey,
      steamApiBaseUrl: form.steamApiBaseUrl || null,
      steamApiTimeoutMs: form.steamApiTimeoutMs ?? null,
      steamProxyHost: form.steamProxyHost || null,
      steamProxyPort: form.steamProxyPort ?? null,
      a2sTimeoutMs: form.a2sTimeoutMs ?? null,
      a2sRetryCount: form.a2sRetryCount ?? null,
    })
    .catch(() => null)
  saving.value = false
  if (!data) return
  applyConfig(data)
  ElMessage.success('配置已保存')
}

onMounted(() => {
  void load()
})
</script>

<template>
  <div class="page-stack">
    <el-card shadow="never" class="page-card" v-loading="loading">
      <template #header>
        <div class="card-header">
          <div>
            <div class="card-title">配置设置</div>
            <div class="card-subtitle">
              仅对当前登录账号生效；密钥类字段只写不回显，留空保存将保留原值。
            </div>
          </div>
          <div class="header-actions">
            <el-button :icon="Refresh" @click="load">刷新</el-button>
            <el-button type="primary" :icon="Check" :loading="saving" @click="submit">
              保存配置
            </el-button>
          </div>
        </div>
      </template>

      <el-form
        ref="formRef"
        :model="form"
        :rules="rules"
        label-width="180px"
        class="config-form"
      >
        <el-divider content-position="left">腾讯云 COS 配置（地图图片上传与展示）</el-divider>

        <el-form-item prop="cosBucket">
          <template #label>
            <span class="label-with-tip">
              <span>存储桶名称</span>
              <el-tooltip
                content="在腾讯云 COS 控制台「存储桶列表」查看完整名称，格式为「桶名-APPID」，例如 cos-1256088358。需在桶内配置公有读私有写及跨域 CORS（允许 PUT）。"
                placement="top"
              >
                <el-icon class="tip-icon"><QuestionFilled /></el-icon>
              </el-tooltip>
            </span>
          </template>
          <el-input v-model="form.cosBucket" placeholder="例如：cos-1256088358" clearable />
        </el-form-item>

        <el-form-item prop="cosRegion">
          <template #label>
            <span class="label-with-tip">
              <span>所属地域</span>
              <el-tooltip
                content="存储桶所在地域的英文标识，可在存储桶「概览」页查看，例如 ap-beijing、ap-shanghai、ap-guangzhou。"
                placement="top"
              >
                <el-icon class="tip-icon"><QuestionFilled /></el-icon>
              </el-tooltip>
            </span>
          </template>
          <el-input v-model="form.cosRegion" placeholder="例如：ap-beijing" clearable />
        </el-form-item>

        <el-form-item prop="cosSecretId">
          <template #label>
            <span class="label-with-tip">
              <span>SecretId</span>
              <el-tooltip
                content="在腾讯云「访问管理 CAM → API 密钥管理」获取；建议新建子用户并仅授予对应 COS 桶权限。密钥只写不回显，留空保存将保留原值。"
                placement="top"
              >
                <el-icon class="tip-icon"><QuestionFilled /></el-icon>
              </el-tooltip>
            </span>
          </template>
          <div class="secret-row">
            <el-input
              v-model="form.cosSecretId"
              type="password"
              show-password
              :disabled="form.clearCosSecretId"
              :placeholder="secretStatus.cosSecretIdSet ? '已配置（留空保持原值）' : '请输入腾讯云 SecretId'"
            />
            <el-tag :type="secretStatus.cosSecretIdSet ? 'success' : 'info'" size="small">
              {{ secretStatus.cosSecretIdSet ? '已设置' : '未设置' }}
            </el-tag>
            <el-checkbox v-if="secretStatus.cosSecretIdSet" v-model="form.clearCosSecretId">
              清空
            </el-checkbox>
          </div>
        </el-form-item>

        <el-form-item prop="cosSecretKey">
          <template #label>
            <span class="label-with-tip">
              <span>SecretKey</span>
              <el-tooltip
                content="与 SecretId 配对的密钥，在腾讯云「访问管理 CAM → API 密钥管理」获取。密钥只写不回显，留空保存将保留原值。"
                placement="top"
              >
                <el-icon class="tip-icon"><QuestionFilled /></el-icon>
              </el-tooltip>
            </span>
          </template>
          <div class="secret-row">
            <el-input
              v-model="form.cosSecretKey"
              type="password"
              show-password
              :disabled="form.clearCosSecretKey"
              :placeholder="secretStatus.cosSecretKeySet ? '已配置（留空保持原值）' : '请输入腾讯云 SecretKey'"
            />
            <el-tag :type="secretStatus.cosSecretKeySet ? 'success' : 'info'" size="small">
              {{ secretStatus.cosSecretKeySet ? '已设置' : '未设置' }}
            </el-tag>
            <el-checkbox v-if="secretStatus.cosSecretKeySet" v-model="form.clearCosSecretKey">
              清空
            </el-checkbox>
          </div>
        </el-form-item>

        <el-form-item prop="cosBaseUrl">
          <template #label>
            <span class="label-with-tip">
              <span>公网访问域名</span>
              <el-tooltip
                content="在存储桶「概览」查看默认访问域名（https://桶名.cos.地域.myqcloud.com）或填写自定义的 CDN 访问域名，末尾不要带 /。"
                placement="top"
              >
                <el-icon class="tip-icon"><QuestionFilled /></el-icon>
              </el-tooltip>
            </span>
          </template>
          <el-input
            v-model="form.cosBaseUrl"
            placeholder="例如：https://cos-1256088358.cos.ap-beijing.myqcloud.com（末尾不带 /）"
            clearable
          />
        </el-form-item>

        <el-form-item prop="cosKeyPrefix">
          <template #label>
            <span class="label-with-tip">
              <span>对象路径前缀</span>
              <el-tooltip
                content="上传地图图片后在存储桶内保存的目录前缀，最终路径为「前缀/yyyyMMdd/uuid.ext」。"
                placement="top"
              >
                <el-icon class="tip-icon"><QuestionFilled /></el-icon>
              </el-tooltip>
            </span>
          </template>
          <el-input v-model="form.cosKeyPrefix" placeholder="默认：qq-message/map" clearable />
        </el-form-item>

        <el-form-item prop="cosUploadExpireSeconds">
          <template #label>
            <span class="label-with-tip">
              <span>预签名有效期（秒）</span>
              <el-tooltip
                content="前端浏览器直传图片到 COS 的临时签名有效期，取值范围 1 ~ 3600 秒，默认 600 秒。"
                placement="top"
              >
                <el-icon class="tip-icon"><QuestionFilled /></el-icon>
              </el-tooltip>
            </span>
          </template>
          <el-input-number
            v-model="form.cosUploadExpireSeconds"
            :min="1"
            :max="3600"
            controls-position="right"
          />
        </el-form-item>

        <el-divider content-position="left">Steam Web API 配置（定时查服）</el-divider>

        <el-form-item prop="steamApiKey">
          <template #label>
            <span class="label-with-tip">
              <span>Steam API Key</span>
              <el-tooltip
                content="在 Steam 官方开发者页面（steamcommunity.com/dev/apikey）申请。密钥只写不回显，留空保存将保留原值。"
                placement="top"
              >
                <el-icon class="tip-icon"><QuestionFilled /></el-icon>
              </el-tooltip>
            </span>
          </template>
          <div class="secret-row">
            <el-input
              v-model="form.steamApiKey"
              type="password"
              show-password
              :disabled="form.clearSteamApiKey"
              :placeholder="secretStatus.steamApiKeySet ? '已配置（留空保持原值）' : '请输入 Steam Web API Key'"
            />
            <el-tag :type="secretStatus.steamApiKeySet ? 'success' : 'info'" size="small">
              {{ secretStatus.steamApiKeySet ? '已设置' : '未设置' }}
            </el-tag>
            <el-checkbox v-if="secretStatus.steamApiKeySet" v-model="form.clearSteamApiKey">
              清空
            </el-checkbox>
          </div>
        </el-form-item>

        <el-form-item prop="steamApiBaseUrl">
          <template #label>
            <span class="label-with-tip">
              <span>API 基地址</span>
              <el-tooltip
                content="默认使用 Steam 官方地址 https://api.steampowered.com；若部署服务器无法直连，可替换为自建反向代理域名。"
                placement="top"
              >
                <el-icon class="tip-icon"><QuestionFilled /></el-icon>
              </el-tooltip>
            </span>
          </template>
          <el-input
            v-model="form.steamApiBaseUrl"
            placeholder="默认：https://api.steampowered.com（可填自建反代域名）"
            clearable
          />
        </el-form-item>

        <el-form-item prop="steamApiTimeoutMs">
          <template #label>
            <span class="label-with-tip">
              <span>请求超时（毫秒）</span>
              <el-tooltip
                content="单次请求 Steam Web API 查服的超时时间，取值范围 1000 ~ 120000 毫秒，默认 30000 毫秒。"
                placement="top"
              >
                <el-icon class="tip-icon"><QuestionFilled /></el-icon>
              </el-tooltip>
            </span>
          </template>
          <el-input-number
            v-model="form.steamApiTimeoutMs"
            :min="1000"
            :max="120000"
            :step="1000"
            controls-position="right"
          />
        </el-form-item>

        <el-form-item prop="steamProxyHost">
          <template #label>
            <span class="label-with-tip">
              <span>HTTP 代理主机</span>
              <el-tooltip
                content="仅用于 Steam Web API 请求的 HTTP 代理地址（如 127.0.0.1），不影响 QQ 机器人连接；不用代理请留空。"
                placement="top"
              >
                <el-icon class="tip-icon"><QuestionFilled /></el-icon>
              </el-tooltip>
            </span>
          </template>
          <el-input
            v-model="form.steamProxyHost"
            placeholder="可选，例如：127.0.0.1（留空则直连）"
            clearable
          />
        </el-form-item>

        <el-form-item prop="steamProxyPort">
          <template #label>
            <span class="label-with-tip">
              <span>HTTP 代理端口</span>
              <el-tooltip
                content="HTTP 代理端口号（如 7890），需与代理主机同时配置才生效。"
                placement="top"
              >
                <el-icon class="tip-icon"><QuestionFilled /></el-icon>
              </el-tooltip>
            </span>
          </template>
          <el-input-number
            v-model="form.steamProxyPort"
            :min="1"
            :max="65535"
            controls-position="right"
            placeholder="例如：7890"
          />
        </el-form-item>

        <el-divider content-position="left">UDP A2S_INFO 直连查服配置</el-divider>

        <el-form-item prop="a2sTimeoutMs">
          <template #label>
            <span class="label-with-tip">
              <span>A2S 超时（毫秒）</span>
              <el-tooltip
                content="单次 UDP A2S_INFO 查服等待响应的超时时间，取值范围 500 ~ 30000 毫秒，默认 3000 毫秒（3 秒）。"
                placement="top"
              >
                <el-icon class="tip-icon"><QuestionFilled /></el-icon>
              </el-tooltip>
            </span>
          </template>
          <el-input-number
            v-model="form.a2sTimeoutMs"
            :min="500"
            :max="30000"
            :step="500"
            controls-position="right"
          />
        </el-form-item>

        <el-form-item prop="a2sRetryCount">
          <template #label>
            <span class="label-with-tip">
              <span>A2S 重试次数</span>
              <el-tooltip
                content="UDP A2S_INFO 查询超时或报文异常时的失败重试次数（不含首次请求），取值范围 0 ~ 10 次，默认 2 次。"
                placement="top"
              >
                <el-icon class="tip-icon"><QuestionFilled /></el-icon>
              </el-tooltip>
            </span>
          </template>
          <el-input-number
            v-model="form.a2sRetryCount"
            :min="0"
            :max="10"
            controls-position="right"
          />
        </el-form-item>
      </el-form>
    </el-card>
  </div>
</template>

<style scoped>
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.card-title {
  font-size: 16px;
  font-weight: 600;
}

.card-subtitle {
  margin-top: 4px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.header-actions {
  display: flex;
  gap: 8px;
}

.config-form {
  max-width: 720px;
}

.label-with-tip {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  white-space: nowrap;
}

.tip-icon {
  color: var(--el-text-color-secondary);
  cursor: help;
}

.secret-row {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
}

.secret-row :deep(.el-input) {
  flex: 1;
}
</style>
