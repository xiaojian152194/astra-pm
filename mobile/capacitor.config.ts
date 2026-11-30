import type { CapacitorConfig } from '@capacitor/cli'

/**
 * 真机调试：把 server.url 指向你电脑的 Vite（5174），手机与电脑同一局域网。
 * 生产打包前删掉 server 段，改用 VITE_API_BASE_URL 指向线上后端。
 */
const config: CapacitorConfig = {
  appId: 'com.inspur.astrapm',
  appName: 'Astra PM',
  webDir: 'dist',
  android: {
    allowMixedContent: true,
  },
  ios: {
    contentInset: 'always',
  },
  plugins: {
    Keyboard: {
      resize: 'body',
    },
  },
}

export default config
