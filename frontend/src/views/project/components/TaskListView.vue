<script setup lang="ts">
/**
 * 项目任务列表：服务端分页 + 状态 / 优先级 / 负责人 / 关键词筛选。
 * 列定义全部走 render 函数（antdv-next 的 Table 已不再支持 customRender）。
 */
import { computed, h, onMounted, ref, watch } from 'vue'
import { Tag, type TableColumnsType, type TablePaginationConfig } from 'antdv-next'
import { ReloadOutlined, SearchOutlined } from '@antdv-next/icons'
import dayjs from 'dayjs'
import * as taskApi from '@/api/task'
import * as projectApi from '@/api/project'
import type {
  ProjectMemberDto,
  TaskDto,
  TaskPriority,
  TaskStatus,
} from '@/types'

const props = withDefaults(
  defineProps<{
    projectId: number
    version?: number
    active?: boolean
  }>(),
  { version: 0, active: true },
)

const emit = defineEmits<{
  open: [id: number]
}>()

const statusMeta: Record<TaskStatus, { label: string; color: string }> = {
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

const typeMeta: Record<string, string> = {
  TASK: '任务',
  BUG: '缺陷',
  STORY: '需求',
  EPIC: '史诗',
}

const statusOptions = [
  { label: '全部状态', value: '' },
  { label: '待办', value: 'TODO' },
  { label: '进行中', value: 'IN_PROGRESS' },
  { label: '待评审', value: 'REVIEW' },
  { label: '已完成', value: 'DONE' },
  { label: '已取消', value: 'CANCELLED' },
]

const priorityOptions = [
  { label: '全部优先级', value: '' },
  { label: '低', value: 'LOW' },
  { label: '中', value: 'MEDIUM' },
  { label: '高', value: 'HIGH' },
  { label: '紧急', value: 'URGENT' },
]

const tasks = ref<TaskDto[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(20)
const loading = ref(false)

const keyword = ref('')
const status = ref<string>('')
const priority = ref<string>('')
const assigneeId = ref<number | undefined>(undefined)

const members = ref<ProjectMemberDto[]>([])

const assigneeOptions = computed(() =>
  members.value.map((member) => ({
    label: `${member.displayName}（${member.taskCount}）`,
    value: member.userId,
  })),
)

const pagination = computed<TablePaginationConfig>(() => ({
  current: page.value,
  pageSize: pageSize.value,
  total: total.value,
  showSizeChanger: true,
  pageSizeOptions: ['10', '20', '50', '100'],
  showTotal: (count: number) => `共 ${count} 个任务`,
}))

const hasFilter = computed(
  () => Boolean(keyword.value.trim() || status.value || priority.value || assigneeId.value),
)

async function load(): Promise<void> {
  if (!props.active) return
  loading.value = true
  try {
    const result = await taskApi.listProjectTasks(props.projectId, {
      page: page.value - 1,
      size: pageSize.value,
      status: (status.value || undefined) as TaskStatus | undefined,
      priority: (priority.value || undefined) as TaskPriority | undefined,
      assigneeId: assigneeId.value ?? undefined,
      keyword: keyword.value.trim() || undefined,
    })
    tasks.value = result.items ?? []
    total.value = result.total ?? 0
  } catch {
    tasks.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

async function loadMembers(): Promise<void> {
  try {
    members.value = await projectApi.listProjectMembers(props.projectId)
  } catch {
    members.value = []
  }
}

function applyFilters(): void {
  page.value = 1
  void load()
}

/** 清空关键词时立即回全量，避免要再按一次回车 */
function onKeywordChange(): void {
  if (!keyword.value) applyFilters()
}

/** assignee 允许清空，清空后传 undefined（否则会被当成 userId 过滤） */
function onAssigneeChange(): void {
  if (typeof assigneeId.value !== 'number' || !Number.isFinite(assigneeId.value)) {
    assigneeId.value = undefined
  }
  applyFilters()
}

function resetFilters(): void {
  keyword.value = ''
  status.value = ''
  priority.value = ''
  assigneeId.value = undefined
  applyFilters()
}

function onTableChange(next: TablePaginationConfig): void {
  page.value = next.current ?? 1
  pageSize.value = next.pageSize ?? 20
  void load()
}

function isOverdue(task: TaskDto): boolean {
  if (!task.dueDate || task.status === 'DONE' || task.status === 'CANCELLED') return false
  return dayjs(task.dueDate).startOf('day').isBefore(dayjs().startOf('day'))
}

const columns = computed<TableColumnsType<TaskDto>>(() => [
  {
    title: '任务',
    dataIndex: 'title',
    key: 'title',
    ellipsis: true,
    render: (_, record) =>
      h('div', { class: 'cell-task' }, [
        h('span', { class: 'cell-task__key' }, record.taskKey),
        h('span', { class: 'cell-task__title', title: record.title }, record.title),
      ]),
  },
  {
    title: '状态',
    dataIndex: 'status',
    key: 'status',
    width: 96,
    render: (_, record) =>
      h(
        Tag,
        {
          variant: 'filled',
          color: statusMeta[record.status]?.color ?? '#CBD5E1',
          style: { marginInlineEnd: 0, fontWeight: 500 },
        },
        () => statusMeta[record.status]?.label ?? record.status,
      ),
  },
  {
    title: '优先级',
    dataIndex: 'priority',
    key: 'priority',
    width: 92,
    render: (_, record) =>
      h('span', { class: 'cell-priority', style: { color: priorityMeta[record.priority]?.color } }, [
        h('i', {
          class: 'cell-priority__dot',
          style: { background: priorityMeta[record.priority]?.color ?? '#CBD5E1' },
        }),
        priorityMeta[record.priority]?.label ?? record.priority,
      ]),
  },
  {
    title: '类型',
    dataIndex: 'type',
    key: 'type',
    width: 84,
    render: (_, record) => h('span', { class: 'text-secondary' }, typeMeta[record.type] ?? record.type),
  },
  {
    title: '负责人',
    dataIndex: 'assigneeName',
    key: 'assigneeName',
    width: 140,
    render: (_, record) => {
      if (!record.assigneeId) return h('span', { class: 'text-muted' }, '未指派')
      return h('span', { class: 'cell-assignee' }, [
        h(
          'span',
          {
            class: 'cell-assignee__avatar',
            style: { background: record.assigneeColor || '#E2E8F0', color: record.assigneeColor ? '#fff' : '#64748B' },
          },
          (record.assigneeName || '?').slice(0, 1).toUpperCase(),
        ),
        h('span', { class: 'cell-assignee__name' }, record.assigneeName || '未指派'),
      ])
    },
  },
  {
    title: '截止日期',
    dataIndex: 'dueDate',
    key: 'dueDate',
    width: 112,
    render: (_, record) => {
      if (!record.dueDate) return h('span', { class: 'text-muted' }, '未设置')
      const overdue = isOverdue(record)
      return h(
        'span',
        { class: overdue ? 'cell-date cell-date--overdue' : 'cell-date' },
        `${dayjs(record.dueDate).format('YYYY-MM-DD')}${overdue ? ' 逾期' : ''}`,
      )
    },
  },
  {
    title: '工时',
    dataIndex: 'estimateHours',
    key: 'estimateHours',
    width: 92,
    render: (_, record) => {
      const spent = record.spentHours ?? 0
      const estimate = record.estimateHours
      return h(
        'span',
        { class: 'cell-hours', title: '已登记 / 预估（小时）' },
        `${spent} / ${estimate ?? '—'}`,
      )
    },
  },
  {
    title: '子任务 / 评论',
    key: 'counts',
    width: 118,
    render: (_, record) =>
      h('span', { class: 'cell-counts' }, [
        h('span', null, `子 ${record.childCount}`),
        h('span', { class: 'cell-counts__divider' }, '/'),
        h('span', null, `评 ${record.commentCount}`),
      ]),
  },
  {
    title: '更新于',
    dataIndex: 'updatedAt',
    key: 'updatedAt',
    width: 130,
    render: (_, record) =>
      h('span', { class: 'text-muted cell-updated' }, dayjs(record.updatedAt).format('MM-DD HH:mm')),
  },
])

function onRow(record: TaskDto) {
  return {
    style: 'cursor: pointer',
    onClick: () => emit('open', record.id),
  }
}

onMounted(() => {
  void loadMembers()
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
  <div class="list-view">
    <div class="filters">
      <a-input
        v-model:value="keyword"
        class="filters__search"
        placeholder="搜索标题或任务编号"
        allow-clear
        @press-enter="applyFilters"
        @change="onKeywordChange"
      >
        <template #prefix><SearchOutlined class="filters__icon" /></template>
      </a-input>

      <a-select
        v-model:value="status"
        class="filters__select"
        :options="statusOptions"
        @change="applyFilters"
      />
      <a-select
        v-model:value="priority"
        class="filters__select"
        :options="priorityOptions"
        @change="applyFilters"
      />
      <a-select
        v-model:value="assigneeId"
        class="filters__assignee"
        :options="assigneeOptions"
        placeholder="全部负责人"
        allow-clear
        show-search
        option-filter-prop="label"
        @change="onAssigneeChange"
      />

      <a-button v-if="hasFilter" type="link" size="small" @click="resetFilters">清空筛选</a-button>

      <div class="filters__spacer"></div>
      <a-button class="filters__refresh" @click="load">
        <ReloadOutlined />
      </a-button>
    </div>

    <a-table
      :columns="columns"
      :data-source="tasks"
      :loading="loading"
      :pagination="pagination"
      :row-key="(record: TaskDto) => record.id"
      :on-row="onRow"
      :locale="{ emptyText: hasFilter ? '没有符合条件的任务' : '这个项目还没有任务' }"
      size="middle"
      @change="onTableChange"
    />
  </div>
</template>

<style scoped>
.list-view {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.filters {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.filters__search {
  width: 260px;
  max-width: 100%;
}

.filters__icon {
  color: #a3aec4;
}

.filters__select {
  width: 132px;
}

.filters__assignee {
  width: 168px;
}

.filters__spacer {
  flex: 1;
}

.filters__refresh {
  color: var(--astra-text-secondary);
}

:deep(.cell-task) {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

:deep(.cell-task__key) {
  flex: 0 0 auto;
  font-size: 11.5px;
  font-weight: 600;
  color: var(--astra-primary);
}

:deep(.cell-task__title) {
  font-size: 13px;
  color: var(--astra-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

:deep(.cell-priority) {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 12.5px;
  font-weight: 550;
}

:deep(.cell-priority__dot) {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  display: inline-block;
}

:deep(.cell-assignee) {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}

:deep(.cell-assignee__avatar) {
  width: 20px;
  height: 20px;
  flex: 0 0 20px;
  border-radius: 50%;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 10.5px;
  font-weight: 600;
}

:deep(.cell-assignee__name) {
  font-size: 12.5px;
  color: var(--astra-text-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

:deep(.cell-date) {
  font-size: 12.5px;
  color: var(--astra-text-secondary);
  font-variant-numeric: tabular-nums;
}

:deep(.cell-date--overdue) {
  color: var(--astra-danger);
  font-weight: 600;
}

:deep(.cell-hours) {
  font-size: 12.5px;
  color: var(--astra-text-secondary);
  font-variant-numeric: tabular-nums;
}

:deep(.cell-counts) {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 12px;
  color: var(--astra-text-muted);
}

:deep(.cell-counts__divider) {
  color: #d5d9e6;
}

:deep(.cell-updated) {
  font-size: 12px;
  font-variant-numeric: tabular-nums;
}

@media (max-width: 760px) {
  .filters__search,
  .filters__select,
  .filters__assignee {
    width: 100%;
  }
}
</style>
