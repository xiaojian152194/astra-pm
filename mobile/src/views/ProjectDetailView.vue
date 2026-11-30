<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { message } from '@antdv-next/mobile'
import * as api from '@/api'
import type { BoardColumn, ProjectDetail, TaskDto, TaskStatus } from '@/types'

const route = useRoute()
const router = useRouter()

const projectId = computed(() => Number(route.params.id))
const detail = ref<ProjectDetail | null>(null)
const columns = ref<BoardColumn[]>([])
const mode = ref<'board' | 'list'>('list')
const createOpen = ref(false)
const creating = ref(false)
const newTask = ref({
  title: '',
  priority: 'MEDIUM' as 'LOW' | 'MEDIUM' | 'HIGH' | 'URGENT',
  status: 'TODO' as TaskStatus,
})
const priorities: Array<{ key: 'LOW' | 'MEDIUM' | 'HIGH' | 'URGENT'; label: string }> = [
  { key: 'LOW', label: '低' },
  { key: 'MEDIUM', label: '中' },
  { key: 'HIGH', label: '高' },
  { key: 'URGENT', label: '紧急' },
]

async function submitCreate(): Promise<void> {
  const title = newTask.value.title.trim()
  if (!title) {
    message.warning('请先填写任务标题')
    return
  }
  creating.value = true
  try {
    await api.createTask(projectId.value, {
      title,
      priority: newTask.value.priority,
      status: newTask.value.status,
    })
    message.success('任务已创建')
    createOpen.value = false
    newTask.value = { title: '', priority: 'MEDIUM', status: 'TODO' }
    await load()
  } catch {
    /* 拦截器已提示 */
  } finally {
    creating.value = false
  }
}
const loading = ref(true)

const STATUS_ORDER: Array<{ key: TaskStatus; label: string }> = [
  { key: 'TODO', label: '待办' },
  { key: 'IN_PROGRESS', label: '进行中' },
  { key: 'REVIEW', label: '待评审' },
  { key: 'DONE', label: '已完成' },
]

const grouped = computed(() =>
  STATUS_ORDER.map((status) => ({
    ...status,
    tasks: columns.value.find((c) => c.status === status.key)?.tasks ?? [],
  })),
)

const boardColumns = computed(() =>
  STATUS_ORDER.map((status) => ({
    ...status,
    tasks: columns.value.find((c) => c.status === status.key)?.tasks ?? [],
  })),
)

async function load(): Promise<void> {
  loading.value = true
  try {
    const [info, board] = await Promise.all([api.getProject(projectId.value), api.getBoard(projectId.value)])
    detail.value = info
    columns.value = board.columns ?? []
  } finally {
    loading.value = false
  }
}

function openTask(task: TaskDto): void {
  router.push(`/tasks/${task.id}`)
}

function statusOf(status: string): string {
  return STATUS_ORDER.find((s) => s.key === status)?.label ?? status
}

onMounted(load)
</script>

<template>
  <div class="page">
    <header class="bar">
      <button type="button" class="bar__back" @click="router.back()">‹</button>
      <div class="bar__title">
        <strong>{{ detail?.project.name || '项目' }}</strong>
        <span class="muted">{{ detail?.project.projectKey }}</span>
      </div>
      <button type="button" class="bar__refresh" @click="load">刷新</button>
    </header>

    <section v-if="detail" class="summary surface">
      <div class="summary__row">
        <span>进度 {{ detail.stats.progress }}%</span>
        <span class="muted">{{ detail.stats.done }}/{{ detail.stats.total }} 已完成</span>
      </div>
      <div class="summary__bar">
        <div class="summary__fill" :style="{ width: `${detail.stats.progress}%` }"></div>
      </div>
      <p class="muted summary__meta">
        进行中 {{ detail.stats.inProgress }} · 逾期 {{ detail.stats.overdue }} · 成员 {{ detail.members.length }}
      </p>
    </section>

    <div class="segmented">
      <button
        type="button"
        :class="{ active: mode === 'list' }"
        @click="mode = 'list'"
      >
        列表
      </button>
      <button
        type="button"
        :class="{ active: mode === 'board' }"
        @click="mode = 'board'"
      >
        看板
      </button>
    </div>

    <am-spin v-if="loading" />

    <template v-else>
      <!-- 列表：按状态分组，适合单手浏览 -->
      <section v-if="mode === 'list'" class="groups">
        <div v-for="group in grouped" :key="group.key" class="group">
          <div class="group__head">
            <span>{{ group.label }}</span>
            <span class="muted">{{ group.tasks.length }}</span>
          </div>
          <div class="stack">
            <article
              v-for="task in group.tasks"
              :key="task.id"
              class="task surface"
              @click="openTask(task)"
            >
              <div class="task__top">
                <span class="task__key">{{ task.taskKey }}</span>
                <span class="task__prio" :class="`prio--${task.priority.toLowerCase()}`">{{ task.priority }}</span>
              </div>
              <h3 class="task__title">{{ task.title }}</h3>
              <p class="task__meta">
                <template v-if="task.assigneeName">{{ task.assigneeName }}</template>
                <template v-else>未指派</template>
                <template v-if="task.dueDate"> · {{ task.dueDate }}</template>
                · 评论 {{ task.commentCount }}
              </p>
            </article>
          </div>
        </div>
      </section>

      <!-- 看板：横向滚动四列 -->
      <section v-else class="board">
        <div v-for="col in boardColumns" :key="col.key" class="board__col">
          <div class="board__head">
            <span>{{ col.label }}</span>
            <span class="muted">{{ col.tasks.length }}</span>
          </div>
          <div class="board__body">
            <article
              v-for="task in col.tasks"
              :key="task.id"
              class="board-card surface"
              @click="openTask(task)"
            >
              <span class="task__key">{{ task.taskKey }}</span>
              <h4 class="board-card__title">{{ task.title }}</h4>
              <p class="task__meta">{{ task.assigneeName || '未指派' }}</p>
            </article>
          </div>
        </div>
      </section>
    </template>

    <button type="button" class="fab" @click="createOpen = true">＋</button>

    <am-popup v-model:open="createOpen" position="bottom" round>
      <div class="create">
        <h3 class="create__title">新建任务</h3>
        <am-input v-model:value="newTask.title" placeholder="任务标题" clearable />
        <p class="create__label">优先级</p>
        <div class="create__row">
          <button
            v-for="item in priorities"
            :key="item.key"
            type="button"
            class="pill"
            :class="{ 'pill--active': newTask.priority === item.key }"
            @click="newTask.priority = item.key"
          >
            {{ item.label }}
          </button>
        </div>
        <p class="create__label">状态</p>
        <div class="create__row">
          <button
            v-for="item in STATUS_ORDER"
            :key="item.key"
            type="button"
            class="pill"
            :class="{ 'pill--active': newTask.status === item.key }"
            @click="newTask.status = item.key"
          >
            {{ item.label }}
          </button>
        </div>
        <am-button type="primary" block :loading="creating" @click="submitCreate">创建</am-button>
      </div>
    </am-popup>
  </div>
</template>

<style scoped>
.fab {
  position: fixed;
  right: 18px;
  bottom: calc(24px + var(--safe-bottom));
  width: 52px;
  height: 52px;
  border-radius: 50%;
  border: none;
  background: var(--am-color-primary);
  color: #fff;
  font-size: 26px;
  line-height: 1;
  box-shadow: 0 10px 24px -10px rgba(79, 70, 229, 0.9);
  z-index: 30;
}

.create {
  padding: 18px 16px calc(18px + var(--safe-bottom));
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.create__title {
  margin: 0;
  font-size: 15px;
}

.create__label {
  margin: 4px 0 0;
  font-size: 11.5px;
  color: var(--app-text-muted);
}

.create__row {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}

.pill {
  border: 1px solid var(--app-border);
  background: #fff;
  border-radius: 999px;
  padding: 5px 14px;
  font-size: 12.5px;
  color: var(--app-text-secondary);
}

.pill--active {
  border-color: var(--am-color-primary);
  color: var(--am-color-primary);
  background: #eef2ff;
}

.bar {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 12px;
}

.bar__back {
  width: 34px;
  height: 34px;
  border-radius: 10px;
  border: 1px solid var(--app-border);
  background: #fff;
  font-size: 20px;
  line-height: 1;
}

.bar__title {
  display: flex;
  flex-direction: column;
  line-height: 1.3;
  min-width: 0;
}

.bar__title strong {
  font-size: 15px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.bar__refresh {
  margin-left: auto;
  border: none;
  background: none;
  color: var(--am-color-primary);
  font-size: 12.5px;
}

.summary {
  padding: 12px 14px;
  margin-bottom: 12px;
}

.summary__row {
  display: flex;
  justify-content: space-between;
  font-size: 12.5px;
}

.summary__bar {
  height: 6px;
  border-radius: 999px;
  background: #eef0f7;
  overflow: hidden;
  margin: 8px 0 6px;
}

.summary__fill {
  height: 100%;
  background: linear-gradient(90deg, #6366f1, #4f46e5);
}

.summary__meta {
  margin: 0;
}

.segmented {
  display: inline-flex;
  padding: 3px;
  border-radius: 10px;
  background: #eef0f7;
  margin-bottom: 12px;
}

.segmented button {
  border: none;
  background: none;
  padding: 6px 18px;
  border-radius: 8px;
  font-size: 12.5px;
  color: var(--app-text-secondary);
}

.segmented button.active {
  background: #fff;
  color: var(--am-color-primary);
  font-weight: 600;
  box-shadow: 0 1px 3px rgba(15, 23, 42, 0.12);
}

.group {
  margin-bottom: 16px;
}

.group__head,
.board__head {
  display: flex;
  justify-content: space-between;
  font-size: 12.5px;
  font-weight: 600;
  color: var(--app-text-secondary);
  margin-bottom: 8px;
}

.task {
  padding: 11px 12px;
}

.task__top {
  display: flex;
  justify-content: space-between;
}

.task__key {
  font-size: 11px;
  color: var(--app-text-muted);
  font-family: ui-monospace, monospace;
}

.task__prio {
  font-size: 10.5px;
  padding: 0 6px;
  border-radius: 999px;
  background: #f1f3f9;
  color: var(--app-text-muted);
}

.prio--urgent,
.prio--high {
  background: #fef2f2;
  color: #b91c1c;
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

.board {
  display: flex;
  gap: 10px;
  overflow-x: auto;
  padding-bottom: 8px;
  scroll-snap-type: x mandatory;
}

.board__col {
  flex: 0 0 76vw;
  scroll-snap-align: start;
}

.board__body {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.board-card {
  padding: 10px 11px;
}

.board-card__title {
  margin: 4px 0;
  font-size: 13px;
  font-weight: 600;
  line-height: 1.4;
}
</style>
