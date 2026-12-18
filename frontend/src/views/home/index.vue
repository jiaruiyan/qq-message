<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { authApi, type UserInfo } from '@/api/common/auth'
import UserAvatar from '@/components/UserAvatar.vue'

const user = ref<UserInfo | null>(null)

/** 按时段问候，避免一天到晚都是"你好" */
const greeting = computed(() => {
  const hour = new Date().getHours()
  if (hour < 6) return '夜深了'
  if (hour < 12) return '早上好'
  if (hour < 14) return '中午好'
  if (hour < 18) return '下午好'
  return '晚上好'
})

const today = computed(() =>
  new Date().toLocaleDateString('zh-CN', {
    year: 'numeric',
    month: 'long',
    day: 'numeric',
    weekday: 'long',
  }),
)

const displayName = computed(() => user.value?.name || user.value?.account || '朋友')

/** 进页面拉一次当前用户，角色和账号信息在右上角头像区已经能看到 */
onMounted(async () => {
  user.value = await authApi.me().catch(() => null)
})
</script>

<template>
  <div class="welcome">
    <section class="welcome__hero">
      <UserAvatar :name="user?.name" :account="user?.account" :size="56" />

      <div class="welcome__text">
        <h1 class="welcome__title">{{ greeting }}，{{ displayName }}</h1>
        <p class="welcome__subtitle">欢迎回到 QQ Message 控制台，{{ today }}。</p>
      </div>
    </section>
  </div>
</template>

<style scoped>
.welcome {
  padding-bottom: 24px;
}

.welcome__hero {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 28px 24px;
  background: linear-gradient(
    120deg,
    var(--el-color-primary-light-9),
    var(--el-color-primary-light-8)
  );
  border-radius: 12px;
}

.welcome__text {
  min-width: 0;
}

.welcome__title {
  margin: 0 0 6px;
  font-size: 22px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}

.welcome__subtitle {
  margin: 0;
  font-size: 13px;
  color: var(--el-text-color-secondary);
}
</style>
