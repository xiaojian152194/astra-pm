<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { message } from 'antdv-next'
import {
  CheckCircleOutlined,
  ClockCircleOutlined,
  ReloadOutlined,
  SearchOutlined,
  ThunderboltOutlined,
} from '@antdv-next/icons'
import dayjs, { type Dayjs } from 'dayjs'
import * as taskApi from '@/api/task'
import { useWorkspaceStore } from '@/stores/workspace'
import type { TaskDto, TaskPriority, TaskStatus } from '@/types'

const router = useRouter()
const workspaceStore = useWorkspaceStore()

const tasks = ref<TaskDto[]>([])
const loading = ref(false)
const loaded = ref(false)
const keyword = ref('')
const priority = ref<string>('ALL')
const pendingId = ref<number | null>(null)

const statusMeta: Record<TaskStatus, { label: string; color: string }> = {
  TODO: { label: '待办', color: '#94A3B8' },
  IN_PROGRESS: { label: '进行中', color: '#4F46E5' },
  REVIEW: { label: '待评审', color: '#F59E0B' },
  DONE: { label: '已完成', color: '#16A34A' },
  CANCELLED: { label: '已取消', color: '#CBD5E1' },
}

const priorityMeta: Record<TaskPriority, { label: string; color: string; rank: number }> = {
  URGENT: { label: '紧急', color: '#DC2626', rank: 0 },
  HIGH: { label: '高', color: '#F59E0B', rank: 1 },
  MEDIUM: { label: '中', color: '#4F46E5', rank: 2 },
  LOW: { label: '低', color: '#94A3B8', rank: 3 },
}

const priorityOptions = [
  { label: '全部优先级', value: 'ALL' },
  { label: '紧急', value: 'URGENT' },
  { label: '高', value: 'HIGH' },
  { label: '中', value: 'MEDIUM' },
  { label: '低', value: 'LOW' },
]

const statusFlow: TaskStatus[] = ['TODO', 'IN_PROGRESS', 'REVIEW', 'DONE']

type GroupKey = 'overdue' | 'today' | 'week' | 'later' | 'none'

interface TaskGroup {
  key: GroupKey
  label: string
  hint: string
  tone: string
  tasks: TaskDto[]
}

const groupMeta: Array<Omit<TaskGroup, 'tasks'>> = [
  { key: 'overdue', label: '逾期', hint: '已过截止日期，优先处理', tone: 'danger' },
  { key: 'today', label: '今天', hint: '今天到期', tone: 'warning' },
  { key: 'week', label: '本周', hint: '本周内到期', tone: 'primary' },
  { key: 'later', label: '以后', hint: '未来安排', tone: 'neutral' },
  { key: 'none', label: '无日期', hint: '还没有设置截止日期', tone: 'muted' },
]

const filteredTasks = computed<TaskDto[]>(() => {
  const keywordText = keyword.value.trim().toLowerCase()
  return tasks.value.filter((item) => {
    if (priority.value !== 'ALL' && item.priority !== priority.value) return false
    if (!keywordText) return true
    return (
      item.title.toLowerCase().includes(keywordText) ||
      item.taskKey.toLowerCase().includes(keywordText) ||
      item.projectName.toLowerCase().includes(keywordText)
    )
  })
})

function isFinished(task: TaskDto): boolean {
  return task.status === 'DONE' || task.status === 'CANCELLED'
}

function compareByDue(a: TaskDto, b: TaskDto): number {
  const left = a.dueDate ? dayjs(a.dueDate).valueOf() : Number.MAX_SAFE_INTEGER
  const right = b.dueDate ? dayjs(b.dueDate).valueOf() : Number.MAX_SAFE_INTEGER
  if (left !== right) return left - right
  return priorityMeta[a.priority].rank - priorityMeta[b.priority].rank
}

function bucketOf(task: TaskDto, today: Dayjs, weekEnd: Dayjs): GroupKey {
  if (!task.dueDate) return 'none'
  const due = dayjs(task.dueDate).startOf('day')
  if (!isFinished(task) && due.isBefore(today)) return 'overdue'
  if (due.isSame(today)) return 'today'
  if (due.isAfter(today) && !due.isAfter(weekEnd)) return 'week'
  return 'later'
}

const groups = computed<TaskGroup[]>(() => {
  const today = dayjs().startOf('day')
  const weekEnd = today.endOf('week')
  const buckets: Record<GroupKey, TaskDto[]> = {
    overdue: [],
    today: [],
    week: [],
    later: [],
    none: [],
  }

  for (const task of filteredTasks.value) {
    buckets[bucketOf(task, today, weekEnd)].push(task)
  }

  return groupMeta.map((meta) => ({
    ...meta,
    tasks: [...buckets[meta.key]].sort((a, b) =>
      meta.key === 'none'
        ? priorityMeta[a.priority].rank - priorityMeta[b.priority].rank
        : compareByDue(a, b),
    ),
  }))
})

const visibleGroups = computed(() => groups.value.filter((group) => group.tasks.length > 0))

/** 顶部统计始终基于全部已加载任务，不受关键词 / 优先级筛选影响 */
const stats = computed(() => {
  const today = dayjs().startOf('day')
  const weekEnd = today.endOf('week')
  const counts: Record<GroupKey, number> = { overdue: 0, today: 0, week: 0, later: 0, none: 0 }
  for (const task of tasks.value) counts[bucketOf(task, today, weekEnd)] += 1
  const done = tasks.value.filter((item) => item.status === 'DONE').length
  return {
    total: tasks.value.length,
    overdue: counts.overdue,
    today: counts.today,
    week: counts.week,
    done,
  }
})

const hasFilter = computed(() => Boolean(keyword.value.trim() || priority.value !== 'ALL'))
const isEmpty = computed(() => !loading.value && loaded.value && tasks.value.length === 0)
const isFilteredEmpty = computed(
  () => !loading.value && tasks.value.length > 0 && filteredTasks.value.length === 0,
)

function dueLabel(task: TaskDto): string {
  if (!task.dueDate) return '未设置截止'
  const due = dayjs(task.dueDate).startOf('day')
  const today = dayjs().startOf('day')
  const diff = due.diff(today, 'day')
  if (diff === 0) return '今天到期'
  if (diff === 1) return '明天到期'
  if (diff === -1) return '昨天到期'
  if (diff < 0) return `逾期 ${Math.abs(diff)} 天`
  return `${due.format('MM-DD')} 到期`
}

function dueTone(task: TaskDto): string {
  if (!task.dueDate) return 'muted'
  const due = dayjs(task.dueDate).startOf('day')
  const today = dayjs().startOf('day')
  if (isFinished(task)) return 'muted'
  if (due.isBefore(today)) return 'danger'
  if (due.isSame(today)) return 'warning'
  return 'normal'
}

function avatarText(task: TaskDto): string {
  return (task.assigneeName || '?').slice(0, 1).toUpperCase()
}

function nextStatus(current: TaskStatus): TaskStatus {
  if (current === 'CANCELLED') return 'TODO'
  const index = statusFlow.indexOf(current)
  return statusFlow[(index + 1) % statusFlow.length] as TaskStatus
}

async function load(): Promise<void> {
  keyword.value = keyword.value.trim()
  if (!workspaceStore.currentId) {
    tasks.value = []
    loading.value = false
    loaded.value = true
    return
  }
  loading.value = true
  try {
    // 契约第 3 节：GET /tasks?mine=true&size=50（跨项目「我的任务」）
    // 列表接口不支持 keyword / priority，这两个条件在本地过滤，保证交互即时
    const page = await taskApi.listTasks({ mine: true, size: 50 })
    tasks.value = page.items
  } catch {
    // 拦截器已提示，这里保持空列表
    tasks.value = []
  } finally {
    loading.value = false
    loaded.value = true
  }
}

function resetFilters(): void {
  keyword.value = ''
  priority.value = 'ALL'
  void load()
}

async function cycleStatus(task: TaskDto): Promise<void> {
  if (pendingId.value !== null) return
  const next = nextStatus(task.status)
  pendingId.value = task.id
  try {
    const updated = await taskApi.patchTaskStatus(task.id, next)
    const index = tasks.value.findIndex((item) => item.id === task.id)
    if (index >= 0) tasks.value[index] = { ...tasks.value[index], ...updated }
    message.success(`「${task.title}」已切换为「${statusMeta[next].label}」`)
  } catch {
    // 拦截器已提示，保留原状态
  } finally {
    pendingId.value = null
  }
}

function openProject(task: TaskDto): void {
  void router.push(`/projects/${task.projectId}`)
}

onMounted(load)

watch(
  () => workspaceStore.currentId,
  () => {
    tasks.value = []
    loaded.value = false
    void load()
  },
)
</script>

<template>
  <div class="page">
    <div class="page-header">
      <div>
        <h1 class="page-title">我的任务</h1>
        <p class="page-subtitle">
          跨项目汇总指派给你的任务 · {{ workspaceStore.currentName }}
          <template v-if="stats.total"> · 已加载 {{ stats.total }} 条</template>
        </p>
      </div>
      <a-space>
        <a-button :loading="loading" @click="load">
          <ReloadOutlined /> 刷新
        </a-button>
        <a-button type="primary" @click="router.push('/projects')">去看项目</a-button>
      </a-space>
    </div>

    <a-alert
      v-if="!workspaceStore.currentId"
      type="info"
      show-icon
      class="mytasks-alert"
      title="还没有选择工作区"
      description="在左上角切换到某个工作区后，这里会汇总该工作区里指派给你的任务。"
    />

    <div class="stat-strip">
      <div class="stat-chip surface">
        <span class="stat-chip__icon stat-chip__icon--primary"><ThunderboltOutlined /></span>
        <span class="stat-chip__body">
          <span class="stat-chip__value">{{ stats.total }}</span>
          <span class="stat-chip__label">任务总数</span>
        </span>
      </div>
      <div class="stat-chip surface">
        <span class="stat-chip__icon stat-chip__icon--danger"><ClockCircleOutlined /></span>
        <span class="stat-chip__body">
          <span class="stat-chip__value">{{ stats.overdue }}</span>
          <span class="stat-chip__label">已逾期</span>
        </span>
      </div>
      <div class="stat-chip surface">
        <span class="stat-chip__icon stat-chip__icon--warning"><ClockCircleOutlined /></span>
        <span class="stat-chip__body">
          <span class="stat-chip__value">{{ stats.today }}</span>
          <span class="stat-chip__label">今天到期</span>
        </span>
      </div>
      <div class="stat-chip surface">
        <span class="stat-chip__icon stat-chip__icon--success"><CheckCircleOutlined /></span>
        <span class="stat-chip__body">
          <span class="stat-chip__value">{{ stats.done }}</span>
          <span class="stat-chip__label">已完成</span>
        </span>
      </div>
    </div>

    <div class="toolbar surface">
      <a-input
        v-model:value="keyword"
        class="toolbar__search"
        placeholder="搜索标题 / 编号 / 项目（即时过滤）"
        allow-clear
        @press-enter="load"
      >
        <template #prefix><SearchOutlined class="toolbar__icon" /></template>
      </a-input>

      <a-select
        v-model:value="priority"
        :options="priorityOptions"
        class="toolbar__priority"
      />

      <a-button v-if="hasFilter" @click="resetFilters">重置</a-button>

      <div class="toolbar__spacer"></div>
      <span class="toolbar__hint">点击状态标签可在「待办 → 进行中 → 待评审 → 已完成」之间切换</span>
    </div>

    <a-spin :spinning="loading" description="正在加载我的任务…">
      <div v-if="visibleGroups.length" class="task-groups">
        <section v-for="group in visibleGroups" :key="group.key" class="task-group">
          <header class="task-group__head">
            <span class="task-group__dot" :class="`task-group__dot--${group.tone}`"></span>
            <h2 class="task-group__title">{{ group.label }}</h2>
            <span class="task-group__count">{{ group.tasks.length }}</span>
            <span class="task-group__hint">{{ group.hint }}</span>
          </header>

          <div class="task-list surface">
            <article
              v-for="task in group.tasks"
              :key="task.id"
              class="task-row"
              :class="{ 'task-row--pending': pendingId === task.id }"
            >
              <a-tag
                variant="filled"
                :color="statusMeta[task.status].color"
                class="task-row__status"
                :title="`点击切换为「${statusMeta[nextStatus(task.status)].label}」`"
                @click="cycleStatus(task)"
              >
                {{ statusMeta[task.status].label }}
              </a-tag>

              <div class="task-row__main">
                <div class="task-row__title-line">
                  <span class="task-row__key">{{ task.taskKey }}</span>
                  <button type="button" class="task-row__title" @click="openProject(task)">
                    {{ task.title }}
                  </button>
                </div>
                <div class="task-row__meta">
                  <button type="button" class="task-row__project" @click="openProject(task)">
                    {{ task.projectName }}
                  </button>
                  <span class="task-row__sep">·</span>
                  <span class="task-row__due" :class="`task-row__due--${dueTone(task)}`">
                    {{ dueLabel(task) }}
                  </span>
                  <span v-if="task.commentCount" class="task-row__sep">·</span>
                  <span v-if="task.commentCount" class="task-row__extra">
                    {{ task.commentCount }} 条评论
                  </span>
                </div>
              </div>

              <a-tag
                variant="filled"
                :color="priorityMeta[task.priority].color"
                class="task-row__priority"
              >
                {{ priorityMeta[task.priority].label }}
              </a-tag>

              <a-tooltip :title="`负责人：${task.assigneeName || '未指派'}`">
                <a-avatar
                  :size="26"
                  :style="{ backgroundColor: task.assigneeColor || '#CBD5E1', fontWeight: 600 }"
                >
                  {{ avatarText(task) }}
                </a-avatar>
              </a-tooltip>
            </article>
          </div>
        </section>
      </div>

      <div v-else-if="isEmpty" class="surface empty-block">
        <a-empty
          :description="
            !workspaceStore.currentId
              ? '请先在左上角选择一个工作区'
              : hasFilter
                ? '没有匹配的任务，换个关键词或优先级再试试'
                : '目前没有指派给你的任务'
          "
        >
          <a-button v-if="hasFilter" @click="resetFilters">清空筛选条件</a-button>
          <a-button
            v-else-if="workspaceStore.currentId"
            type="primary"
            @click="router.push('/projects')"
          >
            去项目里认领任务
          </a-button>
        </a-empty>
        <p v-if="!hasFilter && workspaceStore.currentId" class="empty-tip">
          任务在项目详情里创建并指派给「{{ workspaceStore.currentName }}」的成员后，会自动出现在这里。
        </p>
      </div>

      <div v-else-if="isFilteredEmpty" class="surface empty-block">
        <a-empty description="当前优先级下没有任务">
          <a-button @click="priority = 'ALL'">查看全部优先级</a-button>
        </a-empty>
      </div>
    </a-spin>
  </div>
</template>

<style scoped>
.mytasks-alert {
  margin-bottom: var(--astra-gap);
  border-radius: var(--astra-radius);
}

/* 顶部统计 */
.stat-strip {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: var(--astra-gap);
  margin-bottom: var(--astra-gap-lg);
}

.stat-chip {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 14px 16px;
}

.stat-chip__icon {
  width: 34px;
  height: 34px;
  flex: 0 0 34px;
  border-radius: 10px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 16px;
  background: rgba(79, 70, 229, 0.1);
  color: var(--astra-primary);
}

.stat-chip__icon--danger {
  background: rgba(220, 38, 38, 0.1);
  color: var(--astra-danger);
}

.stat-chip__icon--warning {
  background: rgba(245, 158, 11, 0.12);
  color: var(--astra-warning);
}

.stat-chip__icon--success {
  background: rgba(22, 163, 74, 0.12);
  color: var(--astra-success);
}

.stat-chip__body {
  display: flex;
  flex-direction: column;
  line-height: 1.25;
  min-width: 0;
}

.stat-chip__value {
  font-size: 21px;
  font-weight: 680;
  letter-spacing: -0.02em;
  color: var(--astra-text);
}

.stat-chip__label {
  font-size: 12px;
  color: var(--astra-text-muted);
}

/* 工具栏 */
.toolbar {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px;
  margin-bottom: var(--astra-gap-lg);
  border-radius: var(--astra-radius);
  flex-wrap: wrap;
}

.toolbar__search {
  width: 280px;
  max-width: 46vw;
}

.toolbar__icon {
  color: #a3aec4;
}

.toolbar__priority {
  width: 140px;
}

.toolbar__spacer {
  flex: 1;
}

.toolbar__hint {
  font-size: 12px;
  color: var(--astra-text-muted);
  padding-right: 4px;
}

/* 分组 */
.task-groups {
  display: flex;
  flex-direction: column;
  gap: var(--astra-gap-lg);
}

.task-group__head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
  padding-left: 2px;
}

.task-group__dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--astra-text-muted);
}

.task-group__dot--danger {
  background: var(--astra-danger);
}

.task-group__dot--warning {
  background: var(--astra-warning);
}

.task-group__dot--primary {
  background: var(--astra-primary);
}

.task-group__dot--neutral {
  background: #64748b;
}

.task-group__title {
  font-size: 14px;
  font-weight: 600;
  margin: 0;
  color: var(--astra-text);
}

.task-group__count {
  min-width: 22px;
  height: 20px;
  padding: 0 7px;
  border-radius: 999px;
  background: #eef1f7;
  color: var(--astra-text-secondary);
  font-size: 11.5px;
  font-weight: 600;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.task-group__hint {
  font-size: 12px;
  color: var(--astra-text-muted);
}

.task-list {
  display: flex;
  flex-direction: column;
  padding: 4px;
}

.task-row {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 11px 12px;
  border-radius: 10px;
  transition: background 0.16s ease;
}

.task-row + .task-row {
  border-top: 1px solid #f1f3f9;
}

.task-row:hover {
  background: #f8f9fe;
}

.task-row--pending {
  opacity: 0.6;
}

.task-row__status {
  flex: 0 0 62px;
  margin-inline-end: 0;
  text-align: center;
  font-weight: 550;
  cursor: pointer;
  user-select: none;
}

.task-row__main {
  flex: 1;
  min-width: 0;
}

.task-row__title-line {
  display: flex;
  align-items: baseline;
  gap: 8px;
  min-width: 0;
}

.task-row__key {
  flex: 0 0 auto;
  font-size: 11.5px;
  font-weight: 600;
  color: var(--astra-primary);
  letter-spacing: 0.02em;
}

.task-row__title {
  border: none;
  background: transparent;
  padding: 0;
  font-size: 13.5px;
  font-weight: 500;
  color: var(--astra-text);
  cursor: pointer;
  text-align: left;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.task-row__title:hover {
  color: var(--astra-primary);
}

.task-row__meta {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 3px;
  font-size: 12px;
  color: var(--astra-text-muted);
}

.task-row__project {
  border: none;
  background: transparent;
  padding: 0;
  font-size: 12px;
  color: var(--astra-text-secondary);
  cursor: pointer;
}

.task-row__project:hover {
  color: var(--astra-primary);
  text-decoration: underline;
}

.task-row__sep {
  color: #cbd5e1;
}

.task-row__due--danger {
  color: var(--astra-danger);
  font-weight: 550;
}

.task-row__due--warning {
  color: var(--astra-warning);
  font-weight: 550;
}

.task-row__due--muted {
  color: var(--astra-text-muted);
}

.task-row__extra {
  color: var(--astra-text-muted);
}

.task-row__priority {
  flex: 0 0 auto;
  margin-inline-end: 0;
  font-weight: 550;
}

.empty-block {
  padding: 52px 0;
  border-style: dashed;
  text-align: center;
}

.empty-tip {
  margin: 6px auto 0;
  max-width: 460px;
  font-size: 12.5px;
  color: var(--astra-text-muted);
}

@media (max-width: 1100px) {
  .stat-strip {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 720px) {
  .toolbar__search {
    width: 100%;
    max-width: none;
  }

  .toolbar__spacer {
    display: none;
  }

  .task-row {
    flex-wrap: wrap;
  }

  .task-row__main {
    flex: 1 1 100%;
    order: 3;
  }
}
</style>
