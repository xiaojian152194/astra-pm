import { fileURLToPath, URL } from 'node:url'
import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

// https://vite.dev/config/
export default defineConfig({
  plugins: [vue()],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  server: {
    host: '127.0.0.1',
    port: 5173,
    proxy: {
      '/api': {
        target: 'http://127.0.0.1:8080',
        changeOrigin: true,
      },
    },
  },
  build: {
    target: 'es2020',
    chunkSizeWarningLimit: 2200,
    rollupOptions: {
      output: {
        // 把体积最大的第三方库拆开，避免单文件过大、提升缓存命中率
        manualChunks(id: string) {
          if (!id.includes('node_modules')) return undefined
          if (id.includes('echarts') || id.includes('zrender')) return 'echarts'
          if (
            id.includes('antdv-next') ||
            id.includes('@antdv-next') ||
            id.includes('@v-c/') ||
            id.includes('cssinjs')
          ) {
            return 'antdv'
          }
          if (
            id.includes('node_modules/vue/') ||
            id.includes('node_modules/@vue/') ||
            id.includes('vue-router') ||
            id.includes('pinia') ||
            id.includes('@vueuse') ||
            id.includes('dayjs') ||
            id.includes('axios')
          ) {
            return 'vue-vendor'
          }
          return 'vendor'
        },
      },
    },
  },
})
