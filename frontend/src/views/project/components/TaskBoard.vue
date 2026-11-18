<script setup lang="ts">
/**
 * 项目看板：TODO / IN_PROGRESS / REVIEW / DONE 四列。
 * 拖拽用原生 HTML5 draggable（无第三方库）：
 *  - dragstart 记录 { 任务 id, 来源列 }
 *  - dragover 计算「落点索引」（目标列去掉被拖任务后的 0 基下标）
 *  - drop 先本地重排（乐观更新），再调 PATCH /tasks/{id}/move，失败回滚
 */
import { computed, onMounted, ref, watch } from 'vue'
import { message } from 'antdv-next'
import {
  CalendarOutlined,
  CommentOutlined,
  PaperClipOutlined,
  PlusOutlined,
  SubnodeOutlined,
} from '@antdv-next/icons'
import dayjs from 'dayjs'
import * as taskApi from '@/api/task'
import type { BoardColumn, TaskDto, TaskPriority, TaskStatus } from '@/types'
import type { TaskWithAttachmentCount } from '@/types/task-extra'

const props = withDefaults(
  defineProps<{
    projectId: number
    /** 父级在增删改后自增，用于触发重新拉取 */
    version?: number
    /** 当前看板页是否处于激活状态（切回来时重新拉取，保证与服务端一致） */
    active?: boolean
  }>(),
  { version: 0, active: true },
)

const emit = defineEmits<{
  open: [id: number]
  create: [status: TaskStatus]
}>()

/** 看板固定四列（CANCELLED 不入看板，与后端契约一致） */
const BOARD_STATUSES: TaskStatus[] = ['TODO', 'IN_PROGRESS', 'REVIEW', 'DONE']

const columnMeta: Record<TaskStatus, { label: string; color: string }> = {
  TODO: { label: '待办', color: '#94A3B8' },
  IN_PROGRESS: { label: '进行中', color: '#4F46E5' },
  REVIEW: { label: '待评审', color: '#F59E0B' },
  DONE: { label: '已完成', color: '#16A34A' },
  CANCELLED: { label: '已取消', color: '#CBD5E1' },
}

const priorityMeta: Record<TaskPriority, { label: string; color: string }> = {
  LOW: { label: '低', color: '#94A3B8' },
  MEDIUM: { label: '中', color: '#0EA5E9' },
  HIGH: { label: '高', color: '#F59E0B' },
  URGENT: { label: '紧急', color: '#DC2626' },
}

interface ColumnState {
  status: TaskStatus
  tasks: TaskDto[]
}

interface DragState {
  id: number
  from: TaskStatus
}

interface DropHint {
  status: TaskStatus
  /** 目标列（已剔除被拖任务）中的插入下标 */
  index: number
  /** 当前悬停的卡片 id；null 表示悬停在列空白处 */
  overId: number | null
  /** 落在卡片下半部分 */
  after: boolean
}

const columns = ref<ColumnState[]>(BOARD_STATUSES.map((status) => ({ status, tasks: [] })))
const loading = ref(false)
const drag = ref<DragState | null>(null)
const hint = ref<DropHint | null>(null)
const pendingIds = ref<number[]>([])

const totalCards = computed(() => columns.value.reduce((sum, col) => sum + col.tasks.length, 0))

function tasksOf(status: TaskStatus): TaskDto[] {
  return columns.value.find((col) => col.status === status)?.tasks ?? []
}

/** 目标列的「可视顺序」中排除被拖任务后的列表，插入下标基于它计算 */
function withoutDragged(status: TaskStatus): TaskDto[] {
  const dragged = drag.value
  const list = tasksOf(status)
  return dragged ? list.filter((task) => task.id !== dragged.id) : list
}

async function load(): Promise<void> {
  if (!props.active) return
  loading.value = true
  try {
    const board = await taskApi.getBoard(props.projectId)
    const byStatus = new Map<TaskStatus, TaskDto[]>()
    for (const column of board.columns ?? []) {
      const typed = column as BoardColumn
      byStatus.set(typed.status, typed.tasks ?? [])
    }
    columns.value = BOARD_STATUSES.map((status) => ({
      status,
      tasks: byStatus.get(status) ?? [],
    }))
  } catch {
    // 响应拦截器已提示
  } finally {
    loading.value = false
  }
}

function onDragStart(task: TaskDto, status: TaskStatus, event: DragEvent): void {
  drag.value = { id: task.id, from: status }
  hint.value = null
  if (event.dataTransfer) {
    event.dataTransfer.effectAllowed = 'move'
    // Firefox 必须写入数据，否则不触发拖拽
    event.dataTransfer.setData('text/plain', String(task.id))
  }
}

function onDragEnd(): void {
  drag.value = null
  hint.value = null
}

/** 悬停在卡片上：按上下半区决定插到卡片前还是后 */
function onCardDragOver(status: TaskStatus, taskId: number, event: DragEvent): void {
  const dragged = drag.value
  if (!dragged || dragged.id === taskId) return
  event.preventDefault()
  event.stopPropagation()
  if (event.dataTransfer) event.dataTransfer.dropEffect = 'move'
  const target = event.currentTarget as HTMLElement | null
  if (!target) return
  const rect = target.getBoundingClientRect()
  const after = event.clientY - rect.top > rect.height / 2
  const list = withoutDragged(status)
  const overIndex = list.findIndex((task) => task.id === taskId)
  const index = overIndex < 0 ? list.length : overIndex + (after ? 1 : 0)
  hint.value = { status, index, overId: taskId, after }
}

/** 悬停在列空白处：追加到列尾 */
function onColumnDragOver(status: TaskStatus, event: DragEvent): void {
  if (!drag.value) return
  event.preventDefault()
  if (event.dataTransfer) event.dataTransfer.dropEffect = 'move'
  hint.value = { status, index: withoutDragged(status).length, overId: null, after: false }
}

function onDrop(status: TaskStatus): void {
  const dragged = drag.value
  if (!dragged) return
  const index =
    hint.value && hint.value.status === status ? hint.value.index : withoutDragged(status).length
  drag.value = null
  hint.value = null
  void applyMove(dragged.id, status, index)
}

/**
 * 乐观更新：先改本地列数据并立即渲染，再请求后端；失败整体回滚。
 * boardRank 传「目标列 0 基插入下标」，后端 reindexColumn 正是按这种语义重排该列。
 */
async function applyMove(taskId: number, toStatus: TaskStatus, index: number): Promise<void> {
  const snapshot = columns.value.map((col) => ({ status: col.status, tasks: [...col.tasks] }))
  const source = snapshot.find((col) => col.tasks.some((task) => task.id === taskId))
  const moving = source?.tasks.find((task) => task.id === taskId)
  if (!source || !moving) return

  const fromIndex = source.tasks.findIndex((task) => task.id === taskId)
  if (source.status === toStatus && fromIndex === index) return

  const next: ColumnState[] = columns.value.map((col) => ({
    status: col.status,
    tasks: col.tasks.filter((task) => task.id !== taskId),
  }))
  const targetColumn = next.find((col) => col.status === toStatus)
  if (!targetColumn) return
  const clamped = Math.max(0, Math.min(index, targetColumn.tasks.length))
  targetColumn.tasks.splice(clamped, 0, { ...moving, status: toStatus, boardRank: clamped })
  columns.value = next
  pendingIds.value = [...pendingIds.value, taskId]

  try {
    const updated = await taskApi.moveTask(taskId, toStatus, clamped)
    const landed = columns.value.find((col) => col.status === (updated.status ?? toStatus))
    if (landed) {
      const at = landed.tasks.findIndex((task) => task.id === taskId)
      if (at >= 0) landed.tasks.splice(at, 1, updated)
    }
  } catch {
    columns.value = snapshot
    message.error('移动失败，已还原到原来的位置')
  } finally {
    pendingIds.value = pendingIds.value.filter((id) => id !== taskId)
  }
}

/* ------------------------------ 卡片展示辅助 ------------------------------ */

function priorityOf(task: TaskDto) {
  return priorityMeta[task.priority] ?? priorityMeta.MEDIUM
}

function isOverdue(task: TaskDto): boolean {
  if (!task.dueDate || task.status === 'DONE' || task.status === 'CANCELLED') return false
  return dayjs(task.dueDate).startOf('day').isBefore(dayjs().startOf('day'))
}

function dueText(task: TaskDto): string {
  if (!task.dueDate) return ''
  const due = dayjs(task.dueDate)
  return due.isSame(dayjs(), 'year') ? due.format('MM-DD') : due.format('YY-MM-DD')
}

function attachmentCountOf(task: TaskDto): number {
  return (task as TaskDto & TaskWithAttachmentCount).attachmentCount ?? 0
}

function assigneeText(task: TaskDto): string {
  return (task.assigneeName || '未指派').slice(0, 1).toUpperCase()
}

onMounted(() => {
  void load()
})

watch(
  () => [props.version, props.active] as const,
  () => {
    if (props.active) void load()
  },
)
</script>

<template>
  <div class="board-wrap">
    <a-spin :spinning="loading" description="正在加载看板…">
      <div class="kanban-board board">
        <section
          v-for="column in columns"
          :key="column.status"
          class="kanban-column column"
          :class="[
            `kanban-column--${column.status}`,
            { 'column--drop': hint?.status === column.status && !hint?.overId },
          ]"
          @dragover="onColumnDragOver(column.status, $event)"
          @drop.prevent="onDrop(column.status)"
        >
          <header class="kanban-column__head column__head">
            <span class="kanban-column__dot"></span>
            <span class="column__name">{{ columnMeta[column.status].label }}</span>
            <span class="kanban-column__count">{{ column.tasks.length }}</span>
            <a-tooltip :title="`在「${columnMeta[column.status].label}」新建任务`">
              <button
                type="button"
                class="column__add"
                :aria-label="`在${columnMeta[column.status].label}新建任务`"
                @click="emit('create', column.status)"
              >
                <PlusOutlined />
              </button>
            </a-tooltip>
          </header>

          <div class="kanban-column__body column__body">
            <article
              v-for="task in column.tasks"
              :key="task.id"
              class="kanban-card card"
              :class="{
                'card--dragging': drag?.id === task.id,
                'card--pending': pendingIds.includes(task.id),
                'card--drop-before':
                  hint?.status === column.status && hint?.overId === task.id && !hint?.after,
                'card--drop-after':
                  hint?.status === column.status && hint?.overId === task.id && hint?.after,
              }"
              draggable="true"
              @dragstart="onDragStart(task, column.status, $event)"
              @dragend="onDragEnd"
              @dragover="onCardDragOver(column.status, task.id, $event)"
              @dragenter.prevent
              @drop.stop.prevent="onDrop(column.status)"
              @click="emit('open', task.id)"
            >
              <header class="card__head">
                <span class="kanban-card__key">{{ task.taskKey }}</span>
                <span class="card__priority" :style="{ color: priorityOf(task).color }">
                  <i class="card__priority-dot" :style="{ background: priorityOf(task).color }"></i>
                  {{ priorityOf(task).label }}
                </span>
              </header>

              <h4 class="kanban-card__title card__title">{{ task.title }}</h4>

              <div v-if="task.labels?.length" class="card__labels">
                <a-tag
                  v-for="label in task.labels"
                  :key="label.id"
                  variant="filled"
                  :color="label.color || '#EEF2FF'"
                  class="card__label"
                >
                  {{ label.name }}
                </a-tag>
              </div>

              <footer class="card__foot">
                <a-tooltip :title="task.assigneeName || '未指派'">
                  <a-avatar
                    :size="22"
                    :style="{
                      backgroundColor: task.assigneeColor || '#E2E8F0',
                      color: task.assigneeColor ? '#fff' : '#64748B',
                      fontWeight: 600,
                      fontSize: '11px',
                    }"
                  >
                    {{ assigneeText(task) }}
                  </a-avatar>
                </a-tooltip>

                <span
                  v-if="task.dueDate"
                  class="card__due"
                  :class="{ 'card__due--overdue': isOverdue(task) }"
                >
                  <CalendarOutlined />{{ dueText(task) }}
                </span>

                <span class="card__counts">
                  <span v-if="task.childCount" class="card__count" title="子任务">
                    <SubnodeOutlined />{{ task.childCount }}
                  </span>
                  <span v-if="task.commentCount" class="card__count" title="评论">
                    <CommentOutlined />{{ task.commentCount }}
                  </span>
                  <span v-if="attachmentCountOf(task)" class="card__count" title="附件">
                    <PaperClipOutlined />{{ attachmentCountOf(task) }}
                  </span>
                </span>
              </footer>
            </article>

            <div v-if="!column.tasks.length" class="column__empty">
              <span class="column__empty-title">拖拽任务到这里</span>
              <span class="column__empty-sub">或点列头「+」新建一个</span>
            </div>
          </div>
        </section>
      </div>
    </a-spin>

    <p v-if="!loading && !totalCards" class="board-empty">
      这个项目还没有任务，点列头的「+」或右上角「新建任务」开始拆解需求。
    </p>
  </div>
</template>

<style scoped>
.board-wrap {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.board {
  height: calc(100vh - 372px);
  min-height: 380px;
  align-items: stretch;
}

.column {
  height: 100%;
  max-height: 100%;
  flex: 0 0 296px;
  max-width: 296px;
  transition: background 0.16s ease, box-shadow 0.16s ease;
}

.column__head {
  gap: 8px;
}

.column__name {
  flex: 0 0 auto;
}

.column__add {
  width: 22px;
  height: 22px;
  flex: 0 0 22px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border: none;
  border-radius: 6px;
  background: transparent;
  color: var(--astra-text-muted);
  font-size: 12px;
  cursor: pointer;
  transition: background 0.16s ease, color 0.16s ease;
}

.column__add:hover {
  background: #e2e8f0;
  color: var(--astra-primary);
}

.column__body {
  flex: 1 1 auto;
  min-height: 0;
  overflow-y: auto;
  padding: 2px;
}

.column--drop {
  background: #e8ecff;
  box-shadow: inset 0 0 0 2px rgba(79, 70, 229, 0.35);
}

.column__empty {
  border: 1px dashed #cfd6e6;
  border-radius: var(--astra-radius-sm);
  padding: 22px 12px;
  text-align: center;
  font-size: 12px;
  line-height: 1.6;
  color: var(--astra-text-muted);
  background: rgba(255, 255, 255, 0.55);
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.column__empty-title {
  font-size: 12.5px;
  font-weight: 550;
  color: var(--astra-text-secondary);
}

.column__empty-sub {
  font-size: 11.5px;
}

.card {
  position: relative;
  cursor: pointer;
}

.card--dragging {
  opacity: 0.45;
  cursor: grabbing;
}

.card--pending {
  box-shadow: inset 0 0 0 1px rgba(79, 70, 229, 0.25);
}

.card--drop-before::before,
.card--drop-after::after {
  content: '';
  position: absolute;
  left: 6px;
  right: 6px;
  height: 2px;
  border-radius: 2px;
  background: var(--astra-primary);
}

.card--drop-before::before {
  top: -5px;
}

.card--drop-after::after {
  bottom: -5px;
}

.card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.card__priority {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 11.5px;
  font-weight: 550;
  flex: 0 0 auto;
}

.card__priority-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  display: inline-block;
}

.card__title {
  display: -webkit-box;
  -webkit-line-clamp: 3;
  line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.card__labels {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  margin-bottom: 10px;
}

.card__label {
  margin-inline-end: 0;
  font-size: 10.5px;
  line-height: 18px;
  padding-inline: 6px;
}

.card__foot {
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 22px;
}

.card__due {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  font-size: 11.5px;
  color: var(--astra-text-muted);
  font-variant-numeric: tabular-nums;
}

.card__due--overdue {
  color: var(--astra-danger);
  font-weight: 600;
}

.card__counts {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  margin-left: auto;
  font-size: 11.5px;
  color: var(--astra-text-muted);
}

.card__count {
  display: inline-flex;
  align-items: center;
  gap: 2px;
}

.board-empty {
  margin: 0;
  font-size: 12px;
  color: var(--astra-text-muted);
}

@media (max-width: 900px) {
  .board {
    height: auto;
    max-height: none;
  }

  .column {
    height: auto;
    max-height: 60vh;
  }
}
</style>
