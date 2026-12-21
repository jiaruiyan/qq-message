import { createRouter, createWebHistory } from 'vue-router'

import { useTokenStore } from '@/store/token'

declare module 'vue-router' {
  interface RouteMeta {
    /** 浏览器标签标题 */
    title?: string
    /** 是否需要登录，未登录访问会被送到登录页并带上 redirect */
    requiresAuth?: boolean
    /** blank = 不带顶栏/页脚的独立布局（登录页用） */
    layout?: 'default' | 'blank'
  }
}

const router = createRouter({
  // HTML5 history 模式
  history: createWebHistory(import.meta.env.BASE_URL),
  // 页面统一用懒加载：既按路由拆 chunk，也避免路由表与请求层互相 import 形成循环
  routes: [
    {
      path: '/',
      name: 'home',
      component: () => import('@/views/home/index.vue'),
      meta: { title: '首页', requiresAuth: true },
    },
    {
      path: '/login',
      name: 'login',
      component: () => import('@/views/login/index.vue'),
      meta: { title: '登录', layout: 'blank' },
    },
    {
      path: '/bot-config',
      name: 'bot-config',
      component: () => import('@/views/bot-config/index.vue'),
      // 只要登录就能进；管理员看全部、普通用户只看自己创建的，
      // 范围由后端服务层收口，越权改删拿到的是一串 code 403 提示
      meta: { title: '机器人配置', requiresAuth: true },
    },
    {
      path: '/map',
      name: 'map',
      component: () => import('@/views/map/index.vue'),
      // 地图是全局共享字典：登录即可查看和选用，写操作由后端校验管理员角色
      meta: { title: '地图信息', requiresAuth: true },
    },
    {
      path: '/server-group',
      name: 'server-group',
      component: () => import('@/views/server-group/index.vue'),
      meta: { title: '服务器组配置', requiresAuth: true },
    },
    {
      path: '/task',
      name: 'task',
      component: () => import('@/views/task/index.vue'),
      // 和机器人配置一样只要登录就能进，数据范围由后端按登录人收口
      meta: { title: '任务', requiresAuth: true },
    },
    {
      path: '/push-fail-log',
      name: 'push-fail-log',
      component: () => import('@/views/push-fail-log/index.vue'),
      // 管理员可查看全部人员并按人员筛选，普通用户仅查看自己的推送失败日志
      meta: { title: '推送失败日志', requiresAuth: true },
    },
    {
      path: '/user-config',
      name: 'user-config',
      component: () => import('@/views/user-config/index.vue'),
      meta: { title: '配置设置', requiresAuth: true },
    },
    {
      path: '/user',
      name: 'user',
      component: () => import('@/views/user/index.vue'),
      meta: { title: '用户管理', requiresAuth: true },
    },
    {
      path: '/:pathMatch(.*)*',
      name: 'not-found',
      component: () => import('@/views/common/not-found/index.vue'),
      meta: { title: '页面不存在' },
    },
  ],
})

router.beforeEach((to) => {
  const tokenStore = useTokenStore()

  if (to.meta.requiresAuth && !tokenStore.isLogin) {
    return { name: 'login', query: { redirect: to.fullPath } }
  }
  // 已登录还去登录页，直接回首页
  if (to.name === 'login' && tokenStore.isLogin) {
    return { name: 'home' }
  }
  return true
})

router.afterEach((to) => {
  document.title = to.meta.title ? `${to.meta.title} · QQ Message` : 'QQ Message'
})

export default router
