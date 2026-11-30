<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { message } from '@antdv-next/mobile'
import * as api from '@/api'
import { useAuthStore } from '@/stores/auth'
import { useWorkspaceStore } from '@/stores/workspace'

const router = useRouter()
const auth = useAuthStore()
const workspace = useWorkspaceStore()

const unread = ref(0)
const switchOpen = ref(false)
const kbConnected = ref<boolean | null>(null)

async function loadUnread(): Promise<void> {
  try {
    const res = await api.unreadCount()
    unread.value = res.count
  } catch {
    unread.value = 0
  }
}

async function loadKb(): Promise<void> {
  try {
    const res = await api.kbHealth()
    kbConnected.value = res.connected
  } catch {
    kbConnected.value = false
  }
}

function switchWorkspace(id: number): void {
  switchOpen.value = false
  workspace.switchTo(id)
}

function logout(): void {
  auth.logout()
  message.success('已退出登录')
  void router.replace('/login')
}

onMounted(async () => {
  // 冷启动或直接深链到 /me 时，TabLayout 的初始化可能还没跑完，这里兜底拉一次工作区
  if (!workspace.list.length) {
    try {
      const items = await api.listWorkspaces()
      workspace.hydrate(items)
    } catch {
      /* 拦截器已提示 */
    }
  }
  void loadUnread()
  void loadKb()
})
</script>

<template>
  <div class="page">
    <section class="profile surface">
      <div class="profile__avatar" :style="{ background: auth.avatarColor }">{{ auth.avatarText }}</div>
      <div class="profile__meta">
        <strong>{{ auth.displayName }}</strong>
        <span class="muted">{{ auth.user?.email }}</span>
      </div>
    </section>

    <section class="surface list">
      <button type="button" class="row" @click="switchOpen = true">
        <span class="row__label">当前工作区</span>
        <span class="row__value">{{ workspace.currentName }} ›</span>
      </button>
      <button type="button" class="row" @click="router.push('/notifications')">
        <span class="row__label">通知</span>
        <span class="row__value">{{ unread ? `${unread} 条未读` : '暂无未读' }} ›</span>
      </button>
      <div class="row row--static">
        <span class="row__label">知识库</span>
        <span class="row__value">
          {{ kbConnected === null ? '检查中…' : kbConnected ? '已连接' : '未连接（在 PC 端设置）' }}
        </span>
      </div>
      <div class="row row--static">
        <span class="row__label">API 地址</span>
        <span class="row__value">同 PC 后端</span>
      </div>
    </section>

    <section class="surface list">
      <button type="button" class="row row--danger" @click="logout">
        <span class="row__label">退出登录</span>
      </button>
    </section>

    <p class="muted footnote">Astra PM Mobile · v0.1.0</p>

    <am-popup v-model:open="switchOpen" position="bottom" round>
      <div class="sheet">
        <h3 class="sheet__title">切换工作区</h3>
        <button
          v-for="item in workspace.list"
          :key="item.id"
          type="button"
          class="sheet__item"
          :class="{ active: item.id === workspace.currentId }"
          @click="switchWorkspace(item.id)"
        >
          <span>{{ item.name }}</span>
          <span class="muted">{{ item.role }}</span>
        </button>
        <p class="muted sheet__hint">切换后应用会重新加载，避免显示上一个工作区的数据</p>
      </div>
    </am-popup>
  </div>
</template>

<style scoped>
.profile {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 16px;
  margin-bottom: 14px;
}

.profile__avatar {
  width: 50px;
  height: 50px;
  border-radius: 16px;
  color: #fff;
  font-size: 20px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
}

.profile__meta {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.profile__meta strong {
  font-size: 16px;
}

.list {
  margin-bottom: 14px;
  overflow: hidden;
}

.row {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 14px 15px;
  border: none;
  background: none;
  font-size: 13.5px;
  color: var(--app-text);
  border-bottom: 1px solid var(--app-border);
}

.row:last-child {
  border-bottom: none;
}

.row--static {
  color: var(--app-text-secondary);
}

.row--danger {
  color: #dc2626;
  justify-content: center;
}

.row__value {
  font-size: 12.5px;
  color: var(--app-text-muted);
}

.footnote {
  text-align: center;
  margin-top: 8px;
}

.sheet {
  padding: 18px 16px calc(18px + var(--safe-bottom));
}

.sheet__title {
  margin: 0 0 12px;
  font-size: 15px;
}

.sheet__item {
  width: 100%;
  display: flex;
  justify-content: space-between;
  padding: 13px 12px;
  border: 1px solid var(--app-border);
  border-radius: 12px;
  background: #fff;
  margin-bottom: 8px;
  font-size: 13.5px;
}

.sheet__item.active {
  border-color: var(--am-color-primary);
  color: var(--am-color-primary);
}

.sheet__hint {
  margin: 6px 0 0;
  text-align: center;
}
</style>
