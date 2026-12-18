import { fileURLToPath, URL } from 'node:url'

import vue from '@vitejs/plugin-vue'
import AutoImport from 'unplugin-auto-import/vite'
import Components from 'unplugin-vue-components/vite'
import { ElementPlusResolver } from 'unplugin-vue-components/resolvers'
import { defineConfig } from 'vite'

// https://vite.dev/config/
// 后端地址默认 8080，需要连到别的端口时用环境变量覆盖：
//   API_TARGET=http://localhost:8090 pnpm dev
const apiTarget = process.env.API_TARGET || 'http://localhost:8080'

export default defineConfig({
  plugins: [
    vue(),
    // Element Plus 按需引入：模板里直接写 <el-button>，用到哪个组件才打包哪个
    AutoImport({
      // ElMessage / ElMessageBox 等函数式调用的自动引入（含样式）
      resolvers: [ElementPlusResolver()],
      dts: 'src/types/auto-imports.d.ts',
    }),
    Components({
      // el-* 组件的自动引入（含样式）
      resolvers: [ElementPlusResolver()],
      dts: 'src/types/components.d.ts',
    }),
  ],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  server: {
    port: 5173,
    host: true,
    proxy: {
      // 开发环境把 /api 转发到本地 Spring Boot 后端。
      // 后端 controller 直接挂在 /auth、/user 下且没有 context-path，
      // 所以转发前要把 /api 前缀去掉，否则会变成 /api/auth/login 而 404。
      '/api': {
        target: apiTarget,
        changeOrigin: true,
        rewrite: (path) => path.replace(/^\/api/, ''),
      },
    },
  },
})
