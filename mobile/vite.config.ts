import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'
import { fileURLToPath, URL } from 'node:url'

// Capacitor 通过 file:// 或自定义 scheme 加载页面，必须用相对 base
export default defineConfig(({ mode }) => {
  // 从 .env / .env.local 读开发期代理目标：
  //   本地后端  → http://127.0.0.1:8080（默认）
  //   线上后端  → http://117.73.22.90:8080
  const env = loadEnv(mode, process.cwd(), '')
  const proxyTarget = env.VITE_PROXY_TARGET || process.env.VITE_PROXY_TARGET || 'http://127.0.0.1:8080'

  return {
    base: './',
    plugins: [vue()],
    resolve: {
      alias: {
        '@': fileURLToPath(new URL('./src', import.meta.url)),
      },
    },
    server: {
      host: '0.0.0.0',
      port: 5174,
      // 真机调试时手机访问 PC 的 IP，/api 由 Vite 代理到后端，避免混源问题
      proxy: {
        '/api': {
          target: proxyTarget,
          changeOrigin: true,
        },
      },
    },
    build: {
      outDir: 'dist',
      chunkSizeWarningLimit: 1200,
    },
  }
})
