import { createApp } from 'vue'
import { createPinia } from 'pinia'
import Antd from 'antdv-next'
import 'antdv-next/dist/reset.css'
import dayjs from 'dayjs'
import 'dayjs/locale/zh-cn'
import App from './App.vue'
import router from './router'
import { onUnauthorized } from './api/http'
import { useAuthStore } from './stores/auth'
import './styles/main.css'

dayjs.locale('zh-cn')

const app = createApp(App)
const pinia = createPinia()

app.use(pinia)
app.use(router)
app.use(Antd)

// 统一的 401 处理：清会话并回到登录页（保留原路径以便登录后回跳）
const authStore = useAuthStore(pinia)
onUnauthorized(() => {
  authStore.logout()
  const current = router.currentRoute.value
  if (current.name !== 'login') {
    void router.replace({ path: '/login', query: { redirect: current.fullPath } })
  }
})

app.mount('#app')
