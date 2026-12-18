<script setup lang="ts">
import { computed } from 'vue'
import { UserFilled } from '@element-plus/icons-vue'

/**
 * 用户头像：圆形浅蓝底，内容取昵称首字符（昵称为空退回账号）。
 * 普通字符染成白色，emoji 保留自身颜色；两者都取不到时显示默认图标。
 */
const props = withDefaults(
  defineProps<{
    /** 用户昵称 */
    name?: string
    /** 登录账号，昵称为空时用它 */
    account?: string
    /** 直径（px），同时决定字号 */
    size?: number
  }>(),
  { name: '', account: '', size: 34 },
)

/**
 * 用 Array.from 而不是 slice：emoji 是代理对，slice 会把它切成半个字符。
 */
const avatarChar = computed(() => {
  const text = props.name.trim() || props.account.trim()
  return text ? Array.from(text)[0] : ''
})

/** 表情符号自带颜色，不需要再染白 */
const isEmojiChar = computed(() => /\p{Extended_Pictographic}/u.test(avatarChar.value))

const charStyle = computed(() => ({ fontSize: `${Math.max(12, Math.round(props.size * 0.42))}px` }))
</script>

<template>
  <el-avatar :size="size" class="user-avatar">
    <span v-if="avatarChar" :class="{ 'user-avatar__char': !isEmojiChar }" :style="charStyle">
      {{ avatarChar }}
    </span>
    <el-icon v-else :size="Math.round(size * 0.5)"><UserFilled /></el-icon>
  </el-avatar>
</template>

<style scoped>
.user-avatar {
  flex-shrink: 0;
  background: linear-gradient(
    135deg,
    var(--el-color-primary-light-5),
    var(--el-color-primary-light-3)
  );
}

.user-avatar__char {
  font-weight: 600;
  line-height: 1;
  color: #fff;
}
</style>
