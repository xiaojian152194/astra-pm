import { createApp } from 'vue'
import { createPinia } from 'pinia'
import AntdvMobile from '@antdv-next/mobile'
import zhCN from '@antdv-next/mobile/locale/zh_CN'
import App from './App.vue'
import router from './router'
import './styles/theme.css'

createApp(App).use(createPinia()).use(router).use(AntdvMobile).provide('locale', zhCN).mount('#app')
