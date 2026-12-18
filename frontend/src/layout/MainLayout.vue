<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import type { Component } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import { AlarmClock, ArrowDown, ChatDotRound, Cpu, House, MapLocation, Monitor, SwitchButton } from '@element-plus/icons-vue'
import { authApi, type UserInfo } from '@/api/common/auth'
import { useTokenStore } from '@/store/token'
import UserAvatar from '@/components/UserAvatar.vue'

const route = useRoute()
const router = useRouter()
const tokenStore = useTokenStore()

interface NavItem {
  path: string
  label: string
  icon: Component
}

/**
 * 菜单项对所有登录用户可见；机器人配置和任务的数据范围都由后端按登录人收口，
 * 管理员拿到全部、普通用户只拿到自己创建的，所以这里不需要按角色隐藏入口。
 */
const navItems: NavItem[] = [
  { path: '/', label: '首页', icon: House },
  { path: '/bot-config', label: '机器人配置', icon: Cpu },
  { path: '/server-group', label: '服务器组配置', icon: Monitor },
  { path: '/task', label: '任务', icon: AlarmClock },
  // 地图字典全局共享，普通用户也要能进来查图；写按钮在页面里按管理员角色隐藏
  { path: '/map', label: '地图信息', icon: MapLocation },
]

/** 展开 / 收起的侧边栏宽度 */
const ASIDE_WIDTH = '220px'
const ASIDE_WIDTH_COLLAPSED = '72px'
/** 小于该视口宽度侧边栏自动收成图标模式 */
const NARROW_BREAKPOINT = 768

// 菜单高亮跟随当前路由
const activeMenu = computed(() => route.path)

/** header 右侧用户区展示的数据；null 表示未登录或尚未取到 */
const user = ref<UserInfo | null>(null)
const isNarrow = ref(false)
const asideWidth = computed(() => (isNarrow.value ? ASIDE_WIDTH_COLLAPSED : ASIDE_WIDTH))

const displayName = computed(() =>
  user.value ? user.value.name || user.value.account : '未登录',
)

/** 头像和名字要在登录、登出后被路由守卫踢回登录页时同步 */
async function loadUser() {
  if (!tokenStore.isLogin) {
    user.value = null
    return
  }
  user.value = await authApi.me().catch(() => null)
}

function syncNarrow() {
  isNarrow.value = window.innerWidth < NARROW_BREAKPOINT
}

onMounted(() => {
  syncNarrow()
  window.addEventListener('resize', syncNarrow)
  void loadUser()
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', syncNarrow)
})

watch(
  () => tokenStore.tokenValue,
  () => void loadUser(),
)

/** 退出是异步的（先调后端再跳登录页），期间下拉还能再点一次，加个一次性闸门避免弹多条 */
let loggingOut = false

async function logout() {
  if (loggingOut) return
  loggingOut = true
  try {
    if (tokenStore.isLogin) {
      await authApi.logout().catch(() => null)
    }
    tokenStore.clearToken()
    user.value = null
    ElMessage.success('已退出登录')
    await router.push({ name: 'login' })
  } finally {
    loggingOut = false
  }
}
</script>

<template>
  <!-- 按需引入下通过 ConfigProvider 全局设置中文语言包 -->
  <el-config-provider :locale="zhCn">
    <el-container class="layout" direction="vertical">
      <el-header class="layout__header" height="var(--app-header-height)">
        <div class="layout__brand">
          <el-icon :size="22"><ChatDotRound /></el-icon>
          <span>QQ Message</span>
        </div>

        <el-dropdown v-if="user" trigger="click" @command="logout">
          <div class="layout__user">
            <UserAvatar :name="user.name" :account="user.account" :size="34" />

            <span class="layout__user-name" :title="displayName">{{ displayName }}</span>
            <el-tag
              :type="user.admin ? 'danger' : 'success'"
              size="small"
              effect="plain"
              class="layout__user-tag"
            >
              {{ user.admin ? '管理员' : '普通用户' }}
            </el-tag>
            <el-icon class="el-icon--right"><ArrowDown /></el-icon>
          </div>

          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item :icon="SwitchButton" command="logout">退出登录</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>

        <el-button v-else text size="small" @click="router.push({ name: 'login' })">
          去登录
        </el-button>
      </el-header>

      <el-container class="layout__body">
        <el-aside :width="asideWidth" class="layout__aside">
          <el-menu
            :default-active="activeMenu"
            :collapse="isNarrow"
            router
            class="layout__menu"
          >
            <el-menu-item v-for="item in navItems" :key="item.path" :index="item.path">
              <el-icon><component :is="item.icon" /></el-icon>
              <template #title>
                <span>{{ item.label }}</span>
              </template>
            </el-menu-item>
          </el-menu>
        </el-aside>

        <el-container class="layout__content">
          <el-main class="layout__main">
            <router-view />
          </el-main>
        </el-container>
      </el-container>
    </el-container>
  </el-config-provider>
</template>

<style scoped>
.layout {
  min-height: 100%;
}

/* header：左边 logo，右边用户区，中间不放导航 */
.layout__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 24px;
  padding: 0 24px;
  background-color: var(--el-bg-color);
  border-bottom: 1px solid var(--el-border-color-light);
}

.layout__brand {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 17px;
  font-weight: 600;
  color: var(--el-color-primary);
  white-space: nowrap;
}

.layout__user {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 4px 8px;
  font-size: 14px;
  color: var(--el-text-color-primary);
  white-space: nowrap;
  outline: none;
  cursor: pointer;
  border-radius: 6px;
}

.layout__user:hover,
.layout__user:focus-visible {
  background-color: var(--el-fill-color-light);
}

.layout__user-name {
  max-width: 160px;
  overflow: hidden;
  font-weight: 600;
  text-overflow: ellipsis;
}

.layout__body {
  flex: 1;
  min-height: 0;
}

.layout__aside {
  display: flex;
  flex-direction: column;
  background-color: var(--el-bg-color);
  border-right: 1px solid var(--el-border-color-light);
  transition: width 0.2s ease;
}

.layout__menu {
  border-right: none;
}

.layout__content {
  min-width: 0;
}
</style>
