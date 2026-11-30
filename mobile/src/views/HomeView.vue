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

const metrics = ref<Array<{ label: string; value: number; tone: string }>>([])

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

onMounted(load)
</script>

<template>
  <div class="page">
    <header class="head">
      <div>
        <p class="muted">{{ workspace.currentName }}</p>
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
      <div class="block__head">
        <h2 class="section-title">我的待办</h2>
        <button type="button" class="link" @click="load">刷新</button>
      </div>

      <div v-if="tasks.length" class="stack">
        <article
          v-for="task in tasks"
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
      </div>
      <am-empty v-else-if="!loading" description="暂时没有指派给你的任务" />
      <div v-else class="loading"><am-spin /></div>
    </section>
  </div>
</template>

<style scoped>
.head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 14px;
}

.head__title {
  margin: 2px 0 0;
  font-size: 20px;
  font-weight: 700;
}

.bell {
  width: 38px;
  height: 38px;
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
  color: var(--app-text);
}

.metric__label {
  font-size: 11.5px;
  color: var(--app-text-muted);
}

.metric--rose .metric__value {
  color: #e11d48;
}

.block__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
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

.loading {
  padding: 30px 0;
  display: flex;
  justify-content: center;
}
</style>
