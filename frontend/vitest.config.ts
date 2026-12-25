import { fileURLToPath, URL } from 'node:url'
import vue from '@vitejs/plugin-vue'
import { defineConfig } from 'vitest/config'

export default defineConfig({
  plugins: [vue()],
  resolve: {
    alias: [
      { find: /^@\/(.*)$/, replacement: fileURLToPath(new URL('./src/$1', import.meta.url)) },
      // 单元测试不加载真实 CSS（含 Element Plus 按需样式），统一 stub。
      {
        find: /^.*\.css$/,
        replacement: fileURLToPath(new URL('./src/__tests__/style-stub.ts', import.meta.url)),
      },
    ],
  },
  test: {
    // Element Plus 按需样式入口内部再 import CSS，需内联处理而非 Node 外部化。
    server: { deps: { inline: ['element-plus'] } },
    environment: 'jsdom',
    globals: true,
    include: ['src/__tests__/**/*.spec.ts'],
  },
})
