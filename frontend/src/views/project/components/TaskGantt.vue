<script setup lang="ts">
/**
 * 轻量甘特图（不依赖第三方图表/甘特库）
 *
 * 时间轴算法：
 * 1. 取所有任务（含兜底后的起止日）、里程碑截止日、今天，得到日期集合；
 * 2. 取集合最小值所在月的 1 号 → 最大值所在月的最后一天，得到连续自然日区间 [axisStart, axisEnd]；
 * 3. totalDays = axisEnd - axisStart + 1，按区间跨度选一个「日宽」（5~26px），时间轴总宽 = totalDays × dayWidth；
 * 4. 按自然月切分表头：每月一格，格宽 = 该月落在区间内的天数 × dayWidth，月内按 tickStep 生成日刻度；
 * 5. 任务条：left = (start - axisStart) 的天数 × dayWidth，width = (end - start 的天数 + 1) × dayWidth；
 * 6. 里程碑：以日中心（left + dayWidth / 2）为锚点画菱形；今日线同理。
 */
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { AimOutlined, FlagOutlined } from '@antdv-next/icons'
import dayjs, { type Dayjs } from 'dayjs'
import * as milestoneApi from '@/api/milestone'
import * as taskApi from '@/api/task'
import type { TaskDto, TaskStatus } from '@/types'
import type { GanttBarView, GanttMilestoneView } from '@/types/plan'

const props = defineProps<{
  projectId: number
  /** 可选：父级在任务增删改后自增，用于触发重新拉取（不传则只在挂载 / 切换项目时加载） */
  version?: number
}>()

const emit = defineEmits<{
  open: [taskId: number]
}>()

/** 左侧任务名列宽度（与 CSS 中 .gantt__task-cell 保持一致） */
const LEFT_WIDTH = 264

const statusMeta: Record<TaskStatus, { label: string; color: string }> = {
  TODO: { label: '待办', color: '#94A3B8' },
  IN_PROGRESS: { label: '进行中', color: '#4F46E5' },
  REVIEW: { label: '待评审', color: '#F59E0B' },
  DONE: { label: '已完成', color: '#16A34A' },
  CANCELLED: { label: '已取消', color: '#CBD5E1' },
}

/** TaskDto 没有 progress 字段，契约里的 gantt 接口才有；这里按状态折算，避免二次请求 */
const statusProgress: Record<TaskStatus, number> = {
  TODO: 0,
  IN_PROGRESS: 45,
  REVIEW: 80,
  DONE: 100,
  CANCELLED: 0,
}

const loading = ref(false)
const loadFailed = ref(false)
const tasks = ref<TaskDto[]>([])
const milestones = ref<GanttMilestoneView[]>([])
const assigneeFilter = ref<string>('all')
const scrollEl = ref<HTMLDivElement | null>(null)

function safeDay(value: string | null | undefined): Dayjs | null {
  if (!value) return null
  const parsed = dayjs(value)
  return parsed.isValid() ? parsed.startOf('day') : null
}

/** 任务 → 甘特条（缺开始日期用创建时间兜底，缺截止日期退化为单日） */
const bars = computed<GanttBarView[]>(() => {
  return tasks.value
    .map((task) => {
      const created = safeDay(task.createdAt) ?? dayjs().startOf('day')
      const startDay = safeDay(task.startDate)
      const dueDay = safeDay(task.dueDate)
      const start = startDay ?? created
      let end = dueDay ?? start
      if (end.isBefore(start, 'day')) end = start
      return {
        task,
        startDate: start.format('YYYY-MM-DD'),
        endDate: end.format('YYYY-MM-DD'),
        inferredStart: startDay === null,
        inferredEnd: dueDay === null,
        progress: statusProgress[task.status] ?? 0,
      }
    })
    .sort(
      (a, b) =>
        a.startDate.localeCompare(b.startDate) ||
        a.endDate.localeCompare(b.endDate) ||
        a.task.id - b.task.id,
    )
})

/** 时间轴范围：所有日期（含今天）所在月的首尾，保证表头永远是完整自然月 */
const axis = computed(() => {
  const dates: Dayjs[] = [dayjs().startOf('day')]
  for (const bar of bars.value) {
    dates.push(dayjs(bar.startDate), dayjs(bar.endDate))
  }
  for (const milestone of milestones.value) {
    dates.push(dayjs(milestone.dueDate))
  }
  let min = dates[0]
  let max = dates[0]
  for (const date of dates) {
    if (date.isBefore(min, 'day')) min = date
    if (date.isAfter(max, 'day')) max = date
  }
  const start = min.startOf('month')
  const end = max.endOf('month')
  return { start, end, totalDays: end.diff(start, 'day') + 1 }
})

/** 日宽按总跨度自适应：跨度越大越窄，保证横轴不会无限拉长 */
const dayWidth = computed(() => {
  const total = axis.value.totalDays
  if (total > 730) return 5
  if (total > 400) return 7
  if (total > 180) return 11
  if (total > 90) return 16
  if (total > 45) return 20
  return 26
})

/** 日刻度间隔：日宽越大刻度越密 */
const tickStep = computed(() => {
  if (dayWidth.value >= 22) return 1
  if (dayWidth.value >= 15) return 2
  if (dayWidth.value >= 10) return 5
  return 10
})

const timelineWidth = computed(() => axis.value.totalDays * dayWidth.value)

interface MonthSlice {
  key: string
  label: string
  width: number
  marks: { day: number; left: number }[]
}

const months = computed<MonthSlice[]>(() => {
  const { start, end } = axis.value
  const step = tickStep.value
  const width = dayWidth.value
  const slices: MonthSlice[] = []
  let cursor = start
  while (!cursor.isAfter(end, 'day')) {
    const monthEnd = cursor.endOf('month')
    const sliceEnd = monthEnd.isAfter(end, 'day') ? end : monthEnd
    const days = sliceEnd.diff(cursor, 'day') + 1
    const dayMarks = new Set<number>()
    dayMarks.add(1)
    for (let day = 1; day <= days; day += step) dayMarks.add(day)
    const label =
      cursor.month() === 0 || slices.length === 0
        ? `${cursor.year()} 年 ${cursor.month() + 1} 月`
        : `${cursor.month() + 1} 月`
    slices.push({
      key: cursor.format('YYYY-MM'),
      label,
      width: days * width,
      marks: [...dayMarks]
        .sort((a, b) => a - b)
        .map((day) => ({ day, left: (day - 1) * width })),
    })
    cursor = sliceEnd.add(1, 'day').startOf('day')
  }
  return slices
})

const assigneeOptions = computed(() => {
  const seen = new Map<string, string>()
  let hasUnassigned = false
  for (const task of tasks.value) {
    if (task.assigneeId == null) {
      hasUnassigned = true
      continue
    }
    const key = String(task.assigneeId)
    if (!seen.has(key)) seen.set(key, task.assigneeName || `用户 #${task.assigneeId}`)
  }
  const options: { label: string; value: string }[] = [{ label: '全部负责人', value: 'all' }]
  for (const [value, label] of seen) options.push({ label, value })
  if (hasUnassigned) options.push({ label: '未指派', value: 'none' })
  return options
})

const visibleBars = computed<GanttBarView[]>(() => {
  const filter = assigneeFilter.value
  if (filter === 'all') return bars.value
  if (filter === 'none') return bars.value.filter((bar) => bar.task.assigneeId == null)
  return bars.value.filter((bar) => String(bar.task.assigneeId) === filter)
})

const rows = computed(() =>
  visibleBars.value.map((bar) => {
    const start = dayjs(bar.startDate)
    const end = dayjs(bar.endDate)
    const left = start.diff(axis.value.start, 'day') * dayWidth.value
    const width = (end.diff(start, 'day') + 1) * dayWidth.value
    return {
      ...bar,
      left,
      width: Math.max(width, 3),
      statusLabel: statusMeta[bar.task.status]?.label ?? bar.task.status,
      statusColor: statusMeta[bar.task.status]?.color ?? '#94A3B8',
    }
  }),
)

const milestoneMarks = computed(() =>
  milestones.value.map((milestone) => ({
    ...milestone,
    left: dayjs(milestone.dueDate).diff(axis.value.start, 'day') * dayWidth.value + dayWidth.value / 2,
  })),
)

const milestoneColor: Record<string, string> = {
  PLANNED: '#4F46E5',
  AT_RISK: '#F59E0B',
  DONE: '#16A34A',
}

const todayLeft = computed(() => {
  const today = dayjs().startOf('day')
  if (today.isBefore(axis.value.start, 'day') || today.isAfter(axis.value.end, 'day')) return -1
  return today.diff(axis.value.start, 'day') * dayWidth.value + dayWidth.value / 2
})

const todayVisible = computed(() => todayLeft.value >= 0)

const rangeText = computed(
  () => `${axis.value.start.format('YYYY-MM-DD')} ~ ${axis.value.end.format('YYYY-MM-DD')}`,
)

const legend = computed(() =>
  (Object.keys(statusMeta) as TaskStatus[]).map((key) => ({
    label: statusMeta[key].label,
    color: statusMeta[key].color,
  })),
)

function barTitle(bar: GanttBarView & { statusLabel: string }): string {
  const base = `${bar.task.taskKey} ${bar.task.title}\n${bar.statusLabel} · ${bar.startDate} → ${bar.endDate} · 进度 ${bar.progress}%`
  return bar.inferredStart ? `${base}\n（缺少开始日期，已按创建时间推算）` : base
}

function scrollToToday(smooth: boolean): void {
  const el = scrollEl.value
  if (!el) return
  const anchor = todayLeft.value >= 0 ? todayLeft.value : 0
  const target = Math.max(0, anchor - (el.clientWidth - LEFT_WIDTH) / 2)
  el.scrollTo({ left: target, behavior: smooth ? 'smooth' : 'auto' })
}

async function load(): Promise<void> {
  loading.value = true
  loadFailed.value = false
  try {
    const page = await taskApi.listProjectTasks(props.projectId, { size: 200 })
    tasks.value = page.items
  } catch {
    tasks.value = []
    loadFailed.value = true
  }
  try {
    const list = await milestoneApi.listMilestones(props.projectId)
    const views: GanttMilestoneView[] = []
    for (const item of list) {
      const due = item.dueDate ? dayjs(item.dueDate) : null
      if (!due || !due.isValid()) continue
      views.push({
        id: item.id,
        name: item.name,
        dueDate: due.format('YYYY-MM-DD'),
        status: item.status,
      })
    }
    milestones.value = views
  } catch {
    // 里程碑接口异常时甘特图仍可用，只是没有菱形标记
    milestones.value = []
  }
  loading.value = false
  await nextTick()
  scrollToToday(false)
}

onMounted(load)

watch(
  [() => props.projectId, () => props.version],
  () => {
    assigneeFilter.value = 'all'
    void load()
  },
)
</script>

<template>
  <div class="gantt">
    <div class="gantt__toolbar">
      <div class="gantt__toolbar-left">
        <a-select
          v-model:value="assigneeFilter"
          :options="assigneeOptions"
          class="gantt__filter"
          size="small"
          placeholder="按负责人筛选"
        />
        <span class="gantt__hint">
          {{ rows.length }} 个任务 · {{ milestoneMarks.length }} 个里程碑
        </span>
      </div>
      <div class="gantt__toolbar-right">
        <span class="gantt__range">{{ rangeText }}</span>
        <a-button size="small" @click="scrollToToday(true)">
          <AimOutlined /> 今天
        </a-button>
      </div>
    </div>

    <a-alert
      v-if="loadFailed"
      type="warning"
      show-icon
      title="任务数据加载失败"
      description="甘特图可能不完整，请确认 /projects/{id}/tasks 接口可用后重试。"
      class="gantt__alert"
    />

    <a-spin :spinning="loading" description="正在生成甘特图…">
      <div v-if="rows.length || milestoneMarks.length" ref="scrollEl" class="gantt__scroll">
        <div
          class="gantt__canvas"
          :style="{ width: `${LEFT_WIDTH + timelineWidth}px`, '--day-w': `${dayWidth}px` }"
        >
          <!-- 表头：月份 + 日刻度两层 -->
          <div class="gantt__head">
            <div class="gantt__head-task" :style="{ width: `${LEFT_WIDTH}px` }">任务</div>
            <div class="gantt__head-axis" :style="{ width: `${timelineWidth}px` }">
              <div class="gantt__months">
                <div
                  v-for="month in months"
                  :key="month.key"
                  class="gantt__month"
                  :style="{ width: `${month.width}px` }"
                >
                  {{ month.label }}
                </div>
              </div>
              <div class="gantt__days">
                <div
                  v-for="month in months"
                  :key="`days-${month.key}`"
                  class="gantt__days-cell"
                  :style="{ width: `${month.width}px` }"
                >
                  <span
                    v-for="mark in month.marks"
                    :key="mark.day"
                    class="gantt__day"
                    :style="{ left: `${mark.left}px` }"
                  >
                    {{ mark.day }}
                  </span>
                </div>
              </div>
            </div>
          </div>

          <!-- 里程碑泳道 -->
          <div v-if="milestoneMarks.length" class="gantt__row gantt__row--milestone">
            <div class="gantt__task-cell" :style="{ width: `${LEFT_WIDTH}px` }">
              <span class="gantt__lane-title"><FlagOutlined /> 里程碑</span>
            </div>
            <div class="gantt__track" :style="{ width: `${timelineWidth}px` }">
              <span
                v-for="milestone in milestoneMarks"
                :key="milestone.id"
                class="gantt__diamond"
                :style="{ left: `${milestone.left}px`, background: milestoneColor[milestone.status] || '#4F46E5' }"
                :title="`${milestone.name} · ${milestone.dueDate}`"
              ></span>
              <span
                v-for="milestone in milestoneMarks"
                :key="`label-${milestone.id}`"
                class="gantt__diamond-text"
                :style="{ left: `${milestone.left + 9}px` }"
                :title="`${milestone.name} · ${milestone.dueDate}`"
              >
                {{ milestone.name }}
              </span>
            </div>
          </div>

          <!-- 任务行 -->
          <div v-for="row in rows" :key="row.task.id" class="gantt__row">
            <div class="gantt__task-cell" :style="{ width: `${LEFT_WIDTH}px` }">
              <button
                type="button"
                class="gantt__task"
                :title="`${row.task.taskKey} ${row.task.title}`"
                @click="emit('open', row.task.id)"
              >
                <span class="gantt__task-key">{{ row.task.taskKey }}</span>
                <span class="gantt__task-title">{{ row.task.title }}</span>
              </button>
              <span class="gantt__assignee" :title="row.task.assigneeName || '未指派'">
                <span
                  class="gantt__assignee-dot"
                  :style="{ background: row.task.assigneeColor || '#CBD5E1' }"
                ></span>
                {{ row.task.assigneeName || '未指派' }}
              </span>
            </div>
            <div class="gantt__track" :style="{ width: `${timelineWidth}px` }">
              <button
                type="button"
                class="gantt__bar"
                :class="{ 'gantt__bar--inferred': row.inferredStart || row.inferredEnd }"
                :style="{
                  left: `${row.left}px`,
                  width: `${row.width}px`,
                  '--bar-color': row.statusColor,
                }"
                :title="barTitle(row)"
                @click="emit('open', row.task.id)"
              >
                <span class="gantt__bar-fill" :style="{ width: `${row.progress}%` }"></span>
                <span
                  class="gantt__bar-text"
                  :class="{
                    'gantt__bar-text--light': row.width >= 46 && row.progress >= 55,
                    'gantt__bar-text--outside': row.width < 46,
                  }"
                >
                  {{ row.progress }}%
                </span>
              </button>
            </div>
          </div>

          <!-- 今日竖线 -->
          <div
            v-if="todayVisible"
            class="gantt__today"
            :style="{ left: `${LEFT_WIDTH + todayLeft}px` }"
          >
            <span class="gantt__today-flag">今天</span>
          </div>
        </div>
      </div>

      <a-empty
        v-else-if="!loading"
        class="gantt__empty"
        description="这个项目还没有可排期的任务，先创建任务并填上起止日期"
      />
    </a-spin>

    <div class="gantt__legend">
      <span v-for="item in legend" :key="item.label" class="gantt__legend-item">
        <i class="gantt__legend-dot" :style="{ background: item.color }"></i>{{ item.label }}
      </span>
      <span class="gantt__legend-item gantt__legend-item--muted">
        <i class="gantt__legend-dot gantt__legend-dot--inferred"></i>日期缺失（按创建时间推算）
      </span>
      <span class="gantt__legend-item gantt__legend-item--muted">
        <i class="gantt__legend-diamond"></i>里程碑
      </span>
    </div>
  </div>
</template>

<style scoped>
.gantt {
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-width: 0;
}

.gantt__toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.gantt__toolbar-left,
.gantt__toolbar-right {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.gantt__filter {
  width: 168px;
}

.gantt__hint {
  font-size: 12px;
  color: var(--astra-text-muted);
}

.gantt__range {
  font-size: 12px;
  color: var(--astra-text-muted);
  font-variant-numeric: tabular-nums;
}

.gantt__alert {
  border-radius: var(--astra-radius-sm);
}

/* ---------- 滚动容器 ---------- */
.gantt__scroll {
  overflow: auto;
  max-height: 560px;
  border: 1px solid var(--astra-border);
  border-radius: var(--astra-radius-sm);
  background: #fff;
}

.gantt__canvas {
  position: relative;
  min-width: 100%;
}

/* ---------- 表头 ---------- */
.gantt__head {
  position: sticky;
  top: 0;
  z-index: 5;
  display: flex;
  background: #fbfcff;
  border-bottom: 1px solid var(--astra-border);
}

.gantt__head-task {
  position: sticky;
  left: 0;
  z-index: 6;
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  padding: 0 14px;
  background: #fbfcff;
  border-right: 1px solid var(--astra-border);
  font-size: 12px;
  font-weight: 600;
  color: var(--astra-text-secondary);
}

.gantt__head-axis {
  flex: 0 0 auto;
}

.gantt__months {
  display: flex;
  height: 26px;
}

.gantt__month {
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  padding-left: 8px;
  border-right: 1px solid var(--astra-border);
  font-size: 12px;
  font-weight: 600;
  color: var(--astra-text-secondary);
  white-space: nowrap;
  overflow: hidden;
}

.gantt__days {
  display: flex;
  height: 28px;
  border-top: 1px solid var(--astra-border);
}

.gantt__days-cell {
  position: relative;
  flex: 0 0 auto;
  border-right: 1px solid var(--astra-border);
}

.gantt__day {
  position: absolute;
  top: 5px;
  padding-left: 3px;
  font-size: 10.5px;
  line-height: 1;
  color: var(--astra-text-muted);
  font-variant-numeric: tabular-nums;
}

/* ---------- 行 ---------- */
.gantt__row {
  display: flex;
  height: 44px;
  border-bottom: 1px solid #f1f3f9;
}

.gantt__row:last-of-type {
  border-bottom: none;
}

.gantt__row--milestone {
  height: 32px;
  background: #fbfcff;
}

.gantt__task-cell {
  position: sticky;
  left: 0;
  z-index: 4;
  flex: 0 0 auto;
  height: 100%;
  padding: 5px 12px;
  display: flex;
  flex-direction: column;
  justify-content: center;
  gap: 2px;
  background: #fff;
  border-right: 1px solid var(--astra-border);
  overflow: hidden;
}

.gantt__row--milestone .gantt__task-cell {
  background: #fbfcff;
  padding: 0 12px;
}

.gantt__lane-title {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  font-weight: 600;
  color: var(--astra-text-secondary);
}

.gantt__task {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
  padding: 0;
  border: none;
  background: none;
  cursor: pointer;
  text-align: left;
  color: inherit;
}

.gantt__task:hover .gantt__task-title {
  color: var(--astra-primary);
}

.gantt__task-key {
  flex: 0 0 auto;
  font-size: 11px;
  font-weight: 650;
  letter-spacing: 0.02em;
  color: var(--astra-primary);
}

.gantt__task-title {
  font-size: 12.5px;
  line-height: 1.35;
  color: var(--astra-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  transition: color 0.15s ease;
}

.gantt__assignee {
  display: flex;
  align-items: center;
  gap: 5px;
  font-size: 11px;
  color: var(--astra-text-muted);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.gantt__assignee-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  flex: 0 0 6px;
}

.gantt__track {
  position: relative;
  flex: 0 0 auto;
  height: 100%;
  overflow: hidden;
  background-image: repeating-linear-gradient(
    to right,
    #f1f3f9 0 1px,
    transparent 1px var(--day-w)
  );
}

/* ---------- 任务条 ---------- */
.gantt__bar {
  position: absolute;
  top: 50%;
  transform: translateY(-50%);
  height: 20px;
  padding: 0;
  border: none;
  border-radius: 5px;
  background: color-mix(in srgb, var(--bar-color) 20%, #fff);
  cursor: pointer;
  overflow: visible;
  transition: box-shadow 0.15s ease;
}

.gantt__bar:hover {
  box-shadow: 0 2px 10px -2px rgba(15, 23, 42, 0.35);
}

.gantt__bar-fill {
  position: absolute;
  inset: 0 auto 0 0;
  background: var(--bar-color);
  opacity: 0.9;
  border-radius: 5px 0 0 5px;
}

.gantt__bar-text {
  position: relative;
  z-index: 1;
  display: block;
  padding: 0 6px;
  font-size: 10.5px;
  line-height: 20px;
  font-weight: 650;
  color: #0f172a;
  white-space: nowrap;
  text-align: left;
}

.gantt__bar-text--light {
  color: #fff;
}

/* 条太窄时百分比放到条右侧，避免被裁掉 */
.gantt__bar-text--outside {
  position: absolute;
  top: 0;
  left: 100%;
  padding: 0 0 0 5px;
  color: var(--astra-text-secondary);
}

.gantt__bar--inferred {
  background: #f1f5f9;
  border: 1px dashed #cbd5e1;
}

.gantt__bar--inferred .gantt__bar-fill {
  background: #94a3b8;
  opacity: 0.45;
}

/* ---------- 里程碑 ---------- */
.gantt__diamond {
  position: absolute;
  top: 10px;
  width: 11px;
  height: 11px;
  margin-left: -5.5px;
  transform: rotate(45deg);
  border-radius: 2px;
  box-shadow: 0 0 0 2px #fbfcff;
}

.gantt__diamond-text {
  position: absolute;
  top: 8px;
  max-width: 108px;
  font-size: 10.5px;
  line-height: 14px;
  color: var(--astra-text-secondary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  pointer-events: none;
}

/* ---------- 今日线 ---------- */
.gantt__today {
  position: absolute;
  top: 0;
  bottom: 0;
  width: 2px;
  margin-left: -1px;
  background: #ef4444;
  opacity: 0.8;
  z-index: 3;
  pointer-events: none;
}

.gantt__today-flag {
  position: absolute;
  top: 56px;
  left: 4px;
  padding: 0 3px;
  border-radius: 3px;
  background: #fff;
  font-size: 10px;
  font-weight: 600;
  color: #ef4444;
  white-space: nowrap;
}

/* ---------- 图例 / 空态 ---------- */
.gantt__legend {
  display: flex;
  align-items: center;
  gap: 14px;
  flex-wrap: wrap;
  font-size: 11.5px;
  color: var(--astra-text-muted);
}

.gantt__legend-item {
  display: inline-flex;
  align-items: center;
  gap: 5px;
}

.gantt__legend-item--muted {
  color: #b0b8c9;
}

.gantt__legend-dot {
  width: 8px;
  height: 8px;
  border-radius: 3px;
}

.gantt__legend-dot--inferred {
  background: #e2e8f0;
  border: 1px dashed #b6c2d4;
}

.gantt__legend-diamond {
  width: 8px;
  height: 8px;
  border-radius: 1px;
  transform: rotate(45deg);
  background: #4f46e5;
}

.gantt__empty {
  padding: 48px 0;
}

@media (max-width: 720px) {
  .gantt__filter {
    width: 132px;
  }

  .gantt__range {
    display: none;
  }
}
</style>
