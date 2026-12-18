import { createPinia } from 'pinia'
import piniaPluginPersistedstate from 'pinia-plugin-persistedstate'
import { createApp } from 'vue'

import './styles/global.css'

import App from './App.vue'
import router from './router'

const app = createApp(App)

// Element Plus 走按需引入（见 vite.config.ts 的 unplugin 配置），这里不再 app.use(ElementPlus)。
// pinia 要在 router 之前安装，路由守卫里才能用 store。
const pinia = createPinia()
pinia.use(piniaPluginPersistedstate)

app.use(pinia)
app.use(router)
app.mount('#app')
