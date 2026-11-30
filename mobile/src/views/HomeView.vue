<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import dayjs from 'dayjs'
import * as api from '@/api'
import { useAuthStore } from '@/stores/auth'
import { useWorkspaceStore } from '@/stores/workspace'
import type { DashboardOverview, TaskDto } from '@/types'

const router = useRouter()
const auth = useAuthStore()
const workspace = useWorkspaceStore()

const overview = ref<DashboardOverview | null>(null)
const tasks = ref<TaskDto[]>([])
const loading = ref(true)
const switchOpen = ref(false)

const metrics = ref<Array<{ label: string; value: number; tone: string }>>([])

const shortcuts = [
  { label: '我的任务', desc: '跨项目待办', path: '/my-tasks', icon: '✓' },
  { label: '知识库', desc: 'RAG 问答', path: '/knowledge', icon: '📚' },
  { label: '动态', desc: '工作区活动', path: '/activities', icon: '⚡' },
  { label: '团队', desc: '成员与角色', path: '/team', icon: '👥' },
]

function statusLabel(status: string): string {
  return (
    { TODO: '待办', IN_PROGRESS: '进行中', REVIEW: '待评审', DONE: '已完成', CANCELLED: '已取消' } as Record<
      string,
      string
    >
  )[status] ?? status
}

async function load(): Promise<void> {
  loading.value = true
  try {
    const [info, mine] = await Promise.all([
      api.getOverview().catch(() => null),
      api.listMyTasks({ size: 30 }).catch(() => ({ items: [] as TaskDto[], total: 0, page: 0, size: 30 })),
    ])
    overview.value = info
    tasks.value = mine?.items ?? []
    metrics.value = [
      { label: '项目', value: info?.projectCount ?? 0, tone: 'indigo' },
      { label: '进行中任务', value: info?.openTaskCount ?? 0, tone: 'sky' },
      { label: '已逾期', value: info?.overdueCount ?? 0, tone: 'rose' },
      { label: '我的待办', value: tasks.value.filter((t) => t.status !== 'DONE').length, tone: 'emerald' },
    ]
  } finally {
    loading.value = false
  }
}

function switchWorkspace(id: number): void {
  switchOpen.value = false
  workspace.switchTo(id)
}

onMounted(load)
</script>

<template>
  <div class="page">
    <header class="head">
      <div class="head__left">
        <button type="button" class="ws" @click="switchOpen = true">
          <span class="ws__dot" :style="{ background: workspace.current?.color || '#4F46E5' }"></span>
          <span class="ws__name">{{ workspace.currentName }}</span>
          <span class="ws__caret">▾</span>
        </button>
        <h1 class="head__title">你好，{{ auth.displayName }}</h1>
      </div>
      <button type="button" class="bell" @click="router.push('/notifications')">🔔</button>
    </header>

    <div class="metrics">
      <div v-for="item in metrics" :key="item.label" class="metric surface" :class="`metric--${item.tone}`">
        <span class="metric__value">{{ item.value }}</span>
        <span class="metric__label">{{ item.label }}</span>
      </div>
    </div>

    <section class="block">
      <h2 class="section-title">常用</h2>
      <div class="shortcuts">
        <button
          v-for="item in shortcuts"
          :key="item.path"
          type="button"
          class="shortcut surface"
          @click="router.push(item.path)"
        >
          <span class="shortcut__icon">{{ item.icon }}</span>
          <span class="shortcut__label">{{ item.label }}</span>
          <span class="shortcut__desc">{{ item.desc }}</span>
        </button>
      </div>
    </section>

    <section class="block">
      <div class="block__head">
        <h2 class="section-title">我的待办</h2>
        <button type="button" class="link" @click="load">刷新</button>
      </div>

      <div v-if="tasks.length" class="stack">
        <article
          v-for="task in tasks.slice(0, 6)"
          :key="task.id"
          class="task surface"
          @click="router.push(`/tasks/${task.id}`)"
        >
          <div class="task__top">
            <span class="task__key">{{ task.taskKey }}</span>
            <am-tag :color="task.status === 'DONE' ? 'success' : 'processing'" variant="filled">
              {{ statusLabel(task.status) }}
            </am-tag>
          </div>
          <h3 class="task__title">{{ task.title }}</h3>
          <p class="task__meta">
            {{ task.projectName }}
            <template v-if="task.dueDate"> · 截止 {{ dayjs(task.dueDate).format('MM-DD') }}</template>
          </p>
        </article>

        <button v-if="tasks.length > 6" type="button" class="more" @click="router.push('/my-tasks')">
          查看全部 {{ tasks.length }} 条待办 ›
        </button>
      </div>
      <am-empty v-else-if="!loading" description="暂时没有指派给你的任务" />
      <div v-else class="loading"><am-spin /></div>
    </section>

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
        <p class="muted sheet__hint">切换后应用会重新加载</p>
      </div>
    </am-popup>
  </div>
</template>

<style scoped>
.head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  margin-bottom: 14px;
  gap: 10px;
}

.head__left {
  min-width: 0;
}

.ws {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  max-width: 100%;
  padding: 4px 10px 4px 8px;
  border-radius: 999px;
  border: 1px solid var(--app-border);
  background: #fff;
  font-size: 12px;
  color: var(--app-text-secondary);
}

.ws__dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
}

.ws__name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 200px;
}

.ws__caret {
  font-size: 10px;
  color: var(--app-text-muted);
}

.head__title {
  margin: 8px 0 0;
  font-size: 20px;
  font-weight: 700;
}

.bell {
  width: 38px;
  height: 38px;
  flex: 0 0 38px;
  border-radius: 12px;
  border: 1px solid var(--app-border);
  background: #fff;
  font-size: 16px;
}

.metrics {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
  margin-bottom: 18px;
}

.metric {
  padding: 14px;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.metric__value {
  font-size: 22px;
  font-weight: 700;
}

.metric__label {
  font-size: 11.5px;
  color: var(--app-text-muted);
}

.metric--rose .metric__value {
  color: #e11d48;
}

.block {
  margin-bottom: 18px;
}

.block__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.shortcuts {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
}

.shortcut {
  padding: 12px;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 2px;
  border: 1px solid var(--app-border);
  text-align: left;
}

.shortcut__icon {
  font-size: 17px;
}

.shortcut__label {
  font-size: 13px;
  font-weight: 600;
  color: var(--app-text);
}

.shortcut__desc {
  font-size: 11px;
  color: var(--app-text-muted);
}

.link {
  border: none;
  background: none;
  color: var(--am-color-primary);
  font-size: 12.5px;
}

.task {
  padding: 12px 13px;
}

.task__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.task__key {
  font-size: 11px;
  color: var(--app-text-muted);
  font-family: ui-monospace, monospace;
}

.task__title {
  margin: 6px 0 4px;
  font-size: 14px;
  font-weight: 600;
  line-height: 1.45;
}

.task__meta {
  margin: 0;
  font-size: 11.5px;
  color: var(--app-text-muted);
}

.more {
  border: none;
  background: none;
  color: var(--am-color-primary);
  font-size: 12.5px;
  padding: 6px 0;
}

.loading {
  padding: 30px 0;
  display: flex;
  justify-content: center;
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
