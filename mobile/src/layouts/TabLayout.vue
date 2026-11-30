<script setup lang="ts">
/**
 * 底部 Tab 布局：首页 / 项目 / AI / 我的。
 * 没有用组件库的 TabBar，避免 0.x 版本 API 变动影响主框架；样式与移动端组件库保持一致。
 */
import { computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { useWorkspaceStore } from '@/stores/workspace'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const workspace = useWorkspaceStore()

onMounted(async () => {
  // 冷启动时补齐用户与工作区（原生壳里没有 PC 端的路由守卫去拉）
  if (!auth.user) {
    try {
      await auth.loadMe()
    } catch {
      /* 401 会由拦截器跳登录 */
    }
  }
  if (!workspace.list.length && auth.workspaces.length) {
    workspace.hydrate(auth.workspaces)
  }
})

const tabs = [
  { name: 'home', label: '首页', path: '/home', icon: 'M12 3 3 10v11h6v-6h6v6h6V10z' },
  { name: 'projects', label: '项目', path: '/projects', icon: 'M4 5h7l2 2h7v12H4z' },
  { name: 'ai', label: 'AI', path: '/ai', icon: 'M12 2a4 4 0 0 1 4 4v1a6 6 0 1 1-8 0V6a4 4 0 0 1 4-4Z' },
  { name: 'me', label: '我的', path: '/me', icon: 'M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8Zm0 2c-4 0-7 2-7 4.5V20h14v-1.5C19 16 16 14 12 14Z' },
]

const active = computed(() => route.name)
</script>

<template>
  <div class="tab-shell">
    <main class="tab-content page-with-tabbar">
      <router-view />
    </main>

    <nav class="tabbar">
      <button
        v-for="tab in tabs"
        :key="tab.name"
        type="button"
        class="tabbar__item"
        :class="{ 'tabbar__item--active': active === tab.name }"
        @click="router.replace(tab.path)"
      >
        <svg viewBox="0 0 24 24" class="tabbar__icon" aria-hidden="true">
          <path :d="tab.icon" fill="currentColor" />
        </svg>
        <span>{{ tab.label }}</span>
      </button>
    </nav>
  </div>
</template>

<style scoped>
.tab-shell {
  min-height: 100vh;
  background: var(--app-bg);
}

.tab-content {
  min-height: 100vh;
}

.tabbar {
  position: fixed;
  left: 0;
  right: 0;
  bottom: 0;
  height: calc(58px + var(--safe-bottom));
  padding-bottom: var(--safe-bottom);
  display: flex;
  background: rgba(255, 255, 255, 0.96);
  backdrop-filter: blur(12px);
  border-top: 1px solid var(--app-border);
  z-index: 50;
}

.tabbar__item {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 2px;
  border: none;
  background: none;
  font-size: 11px;
  color: var(--app-text-muted);
  cursor: pointer;
  transition: color 0.15s ease;
}

.tabbar__item--active {
  color: var(--am-color-primary);
}

.tabbar__icon {
  width: 22px;
  height: 22px;
}
</style>
