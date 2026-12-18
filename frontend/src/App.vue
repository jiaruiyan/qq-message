<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import MainLayout from '@/layout/MainLayout.vue'

const route = useRoute()

/** meta.layout = 'blank' 的页面（登录页）不带 header 和侧边栏，自己铺满屏幕 */
const blank = computed(() => route.meta.layout === 'blank')
</script>

<template>
  <router-view v-if="blank" />
  <MainLayout v-else />
</template>
