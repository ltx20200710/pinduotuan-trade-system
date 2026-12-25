import { fileURLToPath, URL } from 'node:url'
import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

// 构建产物直接输出到后端静态目录，由 Spring Boot 单端口托管（与升级前一致）。
export default defineConfig({
  plugins: [vue()],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  server: {
    port: 5173,
    proxy: {
      '/api': 'http://localhost:8080',
    },
  },
  build: {
    outDir: '../src/main/resources/static',
    emptyOutDir: true,
    // 路由懒加载把管理端等视图拆出首屏；框架层单独成包便于长缓存。
    // 注意：不要把 element-plus 整体 manualChunks——会绕过 tree-shaking 把全量组件打进包，
    // 按需引入靠命名导入 + 逐组件样式导入实现（见 main.ts）。
    rollupOptions: {
      output: {
        manualChunks: {
          vendor: ['vue', 'vue-router', 'pinia', 'axios'],
        },
      },
    },
  },
})
