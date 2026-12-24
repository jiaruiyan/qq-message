<script setup lang="ts">
import { reactive, ref } from 'vue'
// ElMessage 由 unplugin-auto-import 自动引入（含样式），不要手写 import
import type { FormInstance, FormRules } from 'element-plus'
import { Lock, User } from '@element-plus/icons-vue'
import { useRoute, useRouter } from 'vue-router'
import { loginApi, type LoginPayload } from '@/api/login'
import { useTokenStore } from '@/store/token'

const router = useRouter()
const route = useRoute()
const tokenStore = useTokenStore()

const formRef = ref<FormInstance>()
const loading = ref(false)

const form = reactive<LoginPayload>({
  account: '',
  password: '',
})

const rules: FormRules<LoginPayload> = {
  account: [{ required: true, message: '请输入账号', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }],
}

/** 登录成功后回到拦截前的页面，默认首页 */
const redirect = () => {
  const target = typeof route.query.redirect === 'string' ? route.query.redirect : '/'
  return target.startsWith('/') ? target : '/'
}

async function submit() {
  const instance = formRef.value
  if (!instance) return
  // loading 必须在这里同步置位：回车没有按钮 disabled 的保护，连按两次会在同一个
  // tick 里各自跑到 await validate()，等 validate 回来再置位就挡不住第二次了
  if (loading.value) return
  loading.value = true
  try {
    const valid = await instance.validate().catch(() => false)
    if (!valid) return

    // 失败时 request.ts 已经弹过提示，这里只需要不进入成功分支
    const result = await loginApi.login({ ...form }).catch(() => null)
    if (!result) return

    tokenStore.setToken(result.tokenValue, result.tokenName)
    ElMessage.success(`欢迎回来，${result.user.name || result.user.account}`)
    if (result.needChangePassword) {
      ElMessage.warning({
        message: '当前仍在使用默认初始密码，请尽快点击右上角头像修改密码',
        duration: 6000,
      })
    }
    await router.replace(redirect())
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="login">
    <el-card class="login__card" shadow="always">
      <div class="login__title">
        <h1>QQ Message</h1>
      </div>

      <el-form ref="formRef" :model="form" :rules="rules" size="large" @submit.prevent>
        <el-form-item prop="account">
          <el-input
            v-model="form.account"
            :prefix-icon="User"
            placeholder="账号"
            clearable
            autocomplete="username"
          />
        </el-form-item>

        <el-form-item prop="password">
          <el-input
            v-model="form.password"
            :prefix-icon="Lock"
            type="password"
            placeholder="密码"
            show-password
            autocomplete="current-password"
            @keyup.enter="submit"
          />
        </el-form-item>

        <el-form-item>
          <el-button
            class="login__submit"
            type="primary"
            :loading="loading"
            native-type="submit"
            @click="submit"
          >
            登录
          </el-button>
        </el-form-item>
      </el-form>

    </el-card>
  </div>
</template>

<style scoped>
.login {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 100vh;
  padding: 24px;
  background: linear-gradient(135deg, var(--el-color-primary-light-7), var(--el-fill-color-light));
}

.login__card {
  width: 100%;
  max-width: 380px;
  border-radius: 12px;
}

.login__title {
  margin-bottom: 24px;
  text-align: center;
}

.login__title h1 {
  margin: 0 0 6px;
  font-size: 22px;
  color: var(--el-color-primary);
}

.login__title p {
  margin: 0;
  font-size: 13px;
  color: var(--el-text-color-secondary);
}

.login__submit {
  width: 100%;
}

.login__back {
  display: block;
  text-align: center;
  font-size: 12px;
}
</style>
