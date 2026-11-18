<script setup lang="ts">
import { computed, h, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { message, type TableColumnsType } from 'antdv-next'
import {
  BarChartOutlined,
  CheckCircleOutlined,
  ClockCircleOutlined,
  CopyOutlined,
  ReloadOutlined,
  RobotOutlined,
  TeamOutlined,
  ThunderboltOutlined,
  WarningOutlined,
} from '@antdv-next/icons'
import dayjs, { type Dayjs } from 'dayjs'
import EChart from '@/components/EChart.vue'
import type { EChartOption } from '@/utils/echarts'
import * as dashboardApi from '@/api/dashboard'
import * as projectApi from '@/api/project'
import * as settingsApi from '@/api/settings'
import * as worklogApi from '@/api/worklog'
import { useWorkspaceStore } from '@/stores/workspace'
import type {
  DashboardOverview,
  ProjectDto,
  ProjectSummary,
  TaskStatus,
} from '@/types'
import type { BurndownDto, WorkloadDto } from '@/types/plan'

const router = useRouter()
const workspaceStore = useWorkspaceStore()

const projects = ref<ProjectDto[]>([])
const projectId = ref<string>('')
const loading = ref(false)
const loaded = ref(false)

const overview = ref<DashboardOverview | null>(null)
const workload = ref<WorkloadDto[]>([])
const burndown = ref<BurndownDto | null>(null)

const overviewError = ref(false)
const workloadError = ref(false)
const burndownError = ref(false)

const reportOpen = ref(false)
const reportLoading = ref(false)
const reportMarkdown = ref('')
const reportMeta = ref<{ project: string; range: string } | null>(null)

const filters = reactive({
  range: [dayjs().subtract(6, 'day'), dayjs()] as [Dayjs, Dayjs] | null,
})

const statusMeta: Record<TaskStatus, { label: string; color: string }> = {
  TODO: { label: '待办', color: '#94A3B8' },
  IN_PROGRESS: { label: '进行中', color: '#4F46E5' },
  REVIEW: { label: '待评审', color: '#F59E0B' },
  DONE: { label: '已完成', color: '#16A34A' },
  CANCELLED: { label: '已取消', color: '#CBD5E1' },
}

const projectOptions = computed(() =>
  projects.value.map((item) => ({
    label: `${item.name} · ${item.projectKey}`,
    value: String(item.id),
  })),
)

const selectedProject = computed<ProjectDto | null>(
  () => projects.value.find((item) => String(item.id) === projectId.value) ?? null,
)

const rangeFrom = computed(() =>
  (filters.range?.[0] ?? dayjs().subtract(6, 'day')).format('YYYY-MM-DD'),
)
const rangeTo = computed(() => (filters.range?.[1] ?? dayjs()).format('YYYY-MM-DD'))

const totalHours = computed(() =>
  workload.value.reduce((sum, item) => sum + (Number(item.hours) || 0), 0),
)
const totalEstimate = computed(() => {
  if (burndown.value) return Number(burndown.value.totalEstimate) || 0
  return workload.value.reduce((sum, item) => sum + (Number(item.estimateHours) || 0), 0)
})
const completionRate = computed(() => {
  const total = overview.value?.taskCount ?? 0
  const done = overview.value?.doneTaskCount ?? 0
  if (!total) return 0
  return Math.round((done / total) * 100)
})

const summaryCards = computed(() => {
  const data = overview.value
  return [
    {
      key: 'hours',
      label: '区间工时',
      value: `${totalHours.value.toFixed(1)}h`,
      hint: `估算 ${totalEstimate.value.toFixed(1)}h`,
      icon: ClockCircleOutlined,
      tone: 'primary',
    },
    {
      key: 'done',
      label: '整体完成率',
      value: `${completionRate.value}%`,
      hint: `${data?.doneTaskCount ?? 0}/${data?.taskCount ?? 0} 个任务已完成`,
      icon: CheckCircleOutlined,
      tone: 'success',
    },
    {
      key: 'overdue',
      label: '逾期项目',
      value: overdueProjects.value.length,
      hint: `工作区共 ${data?.overdueCount ?? 0} 个逾期任务`,
      icon: WarningOutlined,
      tone: 'danger',
    },
    {
      key: 'members',
      label: '参与成员',
      value: workload.value.length,
      hint: `${data?.memberCount ?? 0} 位工作区成员`,
      icon: TeamOutlined,
      tone: 'violet',
    },
  ]
})

const workloadChart = computed<EChartOption | null>(() => {
  const rows = [...workload.value]
    .filter((item) => Number(item.hours) > 0 || Number(item.estimateHours) > 0)
    .sort((a, b) => Number(b.hours) - Number(a.hours))
    .slice(0, 10)
  if (!rows.length) return null
  return {
    grid: { left: 4, right: 12, top: 40, bottom: 4, containLabel: true },
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      borderWidth: 0,
      backgroundColor: 'rgba(15, 23, 42, 0.92)',
      textStyle: { color: '#F8FAFC', fontSize: 12 },
    },
    legend: {
      top: 4,
      icon: 'roundRect',
      itemWidth: 10,
      itemHeight: 10,
      itemGap: 16,
      textStyle: { color: '#64748B', fontSize: 12 },
    },
    xAxis: {
      type: 'category',
      data: rows.map((item) => item.userName || '未指派'),
      axisLabel: { color: '#475569', fontSize: 11, interval: 0, overflow: 'truncate', width: 64 },
      axisLine: { lineStyle: { color: '#EEF1F7' } },
      axisTick: { show: false },
    },
    yAxis: {
      type: 'value',
      name: '小时',
      nameTextStyle: { color: '#94A3B8', fontSize: 11 },
      axisLabel: { color: '#94A3B8', fontSize: 11 },
      splitLine: { lineStyle: { color: '#EEF1F7' } },
    },
    series: [
      {
        name: '已登记工时',
        type: 'bar',
        barWidth: 14,
        data: rows.map((item) => ({
          value: Number(item.hours) || 0,
          itemStyle: {
            color: item.userColor || '#4F46E5',
            borderRadius: [6, 6, 0, 0],
          },
        })),
      },
      {
        name: '估算工时',
        type: 'bar',
        barWidth: 10,
        data: rows.map((item) => Number(item.estimateHours) || 0),
        itemStyle: { color: '#E2E8F0', borderRadius: [6, 6, 0, 0] },
      },
    ],
  }
})

const burndownChart = computed<EChartOption | null>(() => {
  const data = burndown.value
  if (!data || !data.points.length) return null
  return {
    grid: { left: 4, right: 12, top: 40, bottom: 4, containLabel: true },
    tooltip: {
      trigger: 'axis',
      borderWidth: 0,
      backgroundColor: 'rgba(15, 23, 42, 0.92)',
      textStyle: { color: '#F8FAFC', fontSize: 12 },
    },
    legend: {
      top: 4,
      icon: 'roundRect',
      itemWidth: 10,
      itemHeight: 10,
      itemGap: 16,
      textStyle: { color: '#64748B', fontSize: 12 },
    },
    xAxis: {
      type: 'category',
      boundaryGap: false,
      data: data.points.map((point) => point.date.slice(5)),
      axisLabel: { color: '#94A3B8', fontSize: 11 },
      axisLine: { lineStyle: { color: '#EEF1F7' } },
      axisTick: { show: false },
    },
    yAxis: {
      type: 'value',
      name: '剩余估时',
      nameTextStyle: { color: '#94A3B8', fontSize: 11 },
      axisLabel: { color: '#94A3B8', fontSize: 11 },
      splitLine: { lineStyle: { color: '#EEF1F7' } },
    },
    series: [
      {
        name: '实际剩余',
        type: 'line',
        smooth: true,
        symbol: 'circle',
        symbolSize: 5,
        data: data.points.map((point) => Number(point.remaining) || 0),
        lineStyle: { width: 2, color: '#4F46E5' },
        itemStyle: { color: '#4F46E5' },
        areaStyle: { color: 'rgba(79, 70, 229, 0.10)' },
      },
      {
        name: '理想燃尽',
        type: 'line',
        smooth: false,
        symbol: 'none',
        data: data.points.map((point) => Number(point.ideal) || 0),
        lineStyle: { width: 2, type: 'dashed', color: '#94A3B8' },
        itemStyle: { color: '#94A3B8' },
      },
    ],
  }
})

const statusChart = computed<EChartOption | null>(() => {
  const distribution = overview.value?.statusDistribution ?? []
  if (!distribution.length) return null
  return {
    tooltip: {
      trigger: 'item',
      borderWidth: 0,
      backgroundColor: 'rgba(15, 23, 42, 0.92)',
      textStyle: { color: '#F8FAFC', fontSize: 12 },
    },
    legend: {
      bottom: 0,
      icon: 'circle',
      itemWidth: 8,
      itemHeight: 8,
      itemGap: 14,
      textStyle: { color: '#64748B', fontSize: 12 },
    },
    series: [
      {
        type: 'pie',
        radius: ['52%', '74%'],
        center: ['50%', '44%'],
        avoidLabelOverlap: true,
        itemStyle: { borderColor: '#fff', borderWidth: 3, borderRadius: 8 },
        label: { show: false },
        data: distribution.map((item) => ({
          name: statusMeta[item.status]?.label ?? item.status,
          value: item.count,
          itemStyle: { color: statusMeta[item.status]?.color ?? '#CBD5E1' },
        })),
      },
    ],
  }
})

const overdueProjects = computed<ProjectSummary[]>(() =>
  [...(overview.value?.projects ?? [])]
    .filter((item) => item.overdueCount > 0)
    .sort((a, b) => b.overdueCount - a.overdueCount),
)

/** 逾期 Top 8，点击行进入项目 */
const overdueRows = computed<ProjectSummary[]>(() => overdueProjects.value.slice(0, 8))

const overdueColumns = computed<TableColumnsType<ProjectSummary>>(() => [
  {
    title: '项目',
    dataIndex: 'name',
    key: 'name',
    render: (_, record) =>
      h('div', { class: 'ov-cell' }, [
        h('span', { class: 'ov-dot', style: { background: record.color || '#4F46E5' } }),
        h('span', { class: 'ov-name' }, record.name),
        h('span', { class: 'ov-key' }, record.projectKey),
      ]),
  },
  {
    title: '任务',
    dataIndex: 'taskCount',
    key: 'taskCount',
    width: 80,
    align: 'right',
  },
  {
    title: '完成度',
    dataIndex: 'progress',
    key: 'progress',
    width: 110,
    render: (_, record) =>
      h('div', { class: 'ov-progress' }, [
        h('span', { class: 'ov-progress__bar' }, [
          h('span', {
            class: 'ov-progress__fill',
            style: { width: `${Math.min(Math.max(record.progress, 0), 100)}%` },
          }),
        ]),
        h('span', { class: 'ov-progress__text' }, `${record.progress}%`),
      ]),
  },
  {
    title: '逾期',
    dataIndex: 'overdueCount',
    key: 'overdueCount',
    width: 84,
    align: 'right',
    render: (_, record) => h('span', { class: 'ov-overdue' }, `${record.overdueCount} 个`),
  },
])

const reportHtml = computed(() => (reportMarkdown.value ? markdownToHtml(reportMarkdown.value) : ''))

function escapeHtml(text: string): string {
  return text
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
}

/** 先转义再套用有限的 Markdown 标记，避免 AI 输出被当成 HTML 执行 */
function inlineToHtml(text: string): string {
  return escapeHtml(text)
    .replace(/`([^`]+)`/g, '<code>$1</code>')
    .replace(/\*\*([^*]+)\*\*/g, '<strong>$1</strong>')
}

function markdownToHtml(source: string): string {
  const lines = source.replace(/\r\n/g, '\n').split('\n')
  const out: string[] = []
  let listTag: 'ul' | 'ol' | null = null

  const closeList = () => {
    if (listTag) {
      out.push(`</${listTag}>`)
      listTag = null
    }
  }

  for (const raw of lines) {
    const line = raw.trim()
    if (!line) {
      closeList()
      continue
    }

    const bullet = /^[-*+]\s+(.*)$/.exec(line)
    if (bullet) {
      if (listTag !== 'ul') {
        closeList()
        out.push('<ul>')
        listTag = 'ul'
      }
      out.push(`<li>${inlineToHtml(bullet[1] ?? '')}</li>`)
      continue
    }

    const ordered = /^\d+[.)]\s+(.*)$/.exec(line)
    if (ordered) {
      if (listTag !== 'ol') {
        closeList()
        out.push('<ol>')
        listTag = 'ol'
      }
      out.push(`<li>${inlineToHtml(ordered[1] ?? '')}</li>`)
      continue
    }

    closeList()

    const heading = /^(#{1,6})\s+(.*)$/.exec(line)
    if (heading) {
      const level = Math.min((heading[1]?.length ?? 1) + 1, 6)
      out.push(`<h${level}>${inlineToHtml(heading[2] ?? '')}</h${level}>`)
      continue
    }

    if (/^>\s?/.test(line)) {
      out.push(`<blockquote>${inlineToHtml(line.replace(/^>\s?/, ''))}</blockquote>`)
      continue
    }

    if (/^(-{3,}|\*{3,})$/.test(line)) {
      out.push('<hr />')
      continue
    }

    out.push(`<p>${inlineToHtml(line)}</p>`)
  }

  closeList()
  return out.join('')
}

async function loadProjects(): Promise<void> {
  if (!workspaceStore.currentId) {
    projects.value = []
    projectId.value = ''
    return
  }
  try {
    const result = await projectApi.listProjects({ page: 0, size: 100 })
    projects.value = result.items
    const exists = result.items.some((item) => String(item.id) === projectId.value)
    if (!exists) projectId.value = result.items[0] ? String(result.items[0].id) : ''
  } catch {
    projects.value = []
    projectId.value = ''
  }
}

async function load(): Promise<void> {
  if (!workspaceStore.currentId) {
    overview.value = null
    workload.value = []
    burndown.value = null
    loaded.value = true
    return
  }
  if (!projectId.value && projects.value.length) {
    projectId.value = String(projects.value[0]?.id)
  }
  loading.value = true
  overviewError.value = false
  workloadError.value = false
  burndownError.value = false

  const project = selectedProject.value
  const params = { from: rangeFrom.value, to: rangeTo.value }

  const [overviewResult, workloadResult, burndownResult] = await Promise.allSettled([
    dashboardApi.fetchOverview(),
    project
      ? worklogApi.fetchWorkload(project.id, params)
      : Promise.resolve<WorkloadDto[]>([]),
    project
      ? worklogApi.fetchBurndown(project.id, params)
      : Promise.resolve<BurndownDto | null>(null),
  ])

  if (overviewResult.status === 'fulfilled') {
    overview.value = overviewResult.value
  } else {
    overview.value = null
    overviewError.value = true
  }

  if (workloadResult.status === 'fulfilled') {
    workload.value = workloadResult.value ?? []
  } else {
    workload.value = []
    workloadError.value = true
  }

  if (burndownResult.status === 'fulfilled') {
    burndown.value = burndownResult.value
  } else {
    burndown.value = null
    burndownError.value = true
  }

  loading.value = false
  loaded.value = true
}

async function generateReport(): Promise<void> {
  if (!workspaceStore.currentId) {
    message.warning('请先选择工作区')
    return
  }
  reportOpen.value = true
  if (reportLoading.value) return
  reportLoading.value = true
  reportMarkdown.value = ''
  reportMeta.value = {
    project: selectedProject.value?.name ?? '整个工作区',
    range: `${rangeFrom.value} ~ ${rangeTo.value}`,
  }
  try {
    const result = await settingsApi.generateWeeklyReport({
      projectId: selectedProject.value?.id,
      from: rangeFrom.value,
      to: rangeTo.value,
    })
    reportMarkdown.value = result.markdown?.trim() || '本周暂无可用数据。'
  } catch {
    reportMarkdown.value = ''
  } finally {
    reportLoading.value = false
  }
}

async function copyReport(): Promise<void> {
  if (!reportMarkdown.value) return
  try {
    await navigator.clipboard.writeText(reportMarkdown.value)
    message.success('周报 Markdown 已复制到剪贴板')
  } catch {
    message.error('复制失败，请手动选中文本复制')
  }
}

function reloadAll(): void {
  void load()
}

function onProjectChange(value: unknown): void {
  if (typeof value === 'string') projectId.value = value
  void load()
}

function onRangeChange(value: unknown): void {
  if (Array.isArray(value) && value.length === 2) {
    filters.range = [value[0] as Dayjs, value[1] as Dayjs]
  } else {
    filters.range = null
  }
  void load()
}

function openProject(id: number): void {
  void router.push(`/projects/${id}`)
}

function overdueRow(record: ProjectSummary) {
  return {
    style: 'cursor: pointer',
    onClick: () => openProject(record.id),
  }
}

onMounted(async () => {
  await loadProjects()
  await load()
})

watch(
  () => workspaceStore.currentId,
  async () => {
    projectId.value = ''
    loaded.value = false
    await loadProjects()
    await load()
  },
)
</script>

<template>
  <div class="page">
    <div class="page-header">
      <div>
        <h1 class="page-title">报表</h1>
        <p class="page-subtitle">
          {{ workspaceStore.currentName }} ·
          {{ selectedProject ? selectedProject.name : '未选择项目' }} ·
          {{ rangeFrom }} ~ {{ rangeTo }}
        </p>
      </div>
      <a-space>
        <a-button :loading="loading" @click="reloadAll">
          <ReloadOutlined /> 刷新数据
        </a-button>
        <a-button type="primary" :loading="reportLoading" @click="generateReport">
          <RobotOutlined /> AI 生成周报
        </a-button>
      </a-space>
    </div>

    <a-alert
      v-if="!workspaceStore.currentId"
      type="info"
      show-icon
      class="report-alert"
      title="还没有选择工作区"
      description="切换到一个工作区后，这里会按项目汇总工时、燃尽与逾期情况。"
    />

    <div class="toolbar surface">
      <a-select
        v-model:value="projectId"
        :options="projectOptions"
        class="toolbar__project"
        placeholder="选择项目"
        :disabled="!projectOptions.length"
        @change="onProjectChange"
      />

      <a-range-picker
        v-model:value="filters.range"
        class="toolbar__range"
        :allow-clear="false"
        :placeholder="['开始日期', '截止日期']"
        :presets="[
          { label: '最近 7 天', value: [dayjs().subtract(6, 'day'), dayjs()] },
          { label: '最近 14 天', value: [dayjs().subtract(13, 'day'), dayjs()] },
          { label: '最近 30 天', value: [dayjs().subtract(29, 'day'), dayjs()] },
          { label: '本月', value: [dayjs().startOf('month'), dayjs().endOf('month')] },
        ]"
        @change="onRangeChange"
      />

      <div class="toolbar__spacer"></div>
      <span class="toolbar__hint">
        <BarChartOutlined /> 同时拉取工时、燃尽与工作区概览三份数据
      </span>
    </div>

    <a-alert
      v-if="overviewError || workloadError || burndownError"
      type="warning"
      show-icon
      class="report-alert"
      title="部分报表数据加载失败"
      :description="
        [
          overviewError ? '工作区概览（/dashboard/overview）' : '',
          workloadError ? '成员工时（/projects/{id}/workload）' : '',
          burndownError ? '燃尽图（/projects/{id}/burndown）' : '',
        ]
          .filter(Boolean)
          .join('、') + ' 暂不可用，其余图表仍可正常查看。'
      "
    />

    <a-spin :spinning="loading" description="正在汇总报表数据…">
      <div v-if="!projectOptions.length && loaded" class="surface empty-block">
        <a-empty description="当前工作区还没有项目，先创建项目才能出报表">
          <a-button type="primary" @click="router.push('/projects')">去创建项目</a-button>
        </a-empty>
      </div>

      <div v-else class="stack-24">
        <div class="summary-grid">
          <div
            v-for="card in summaryCards"
            :key="card.key"
            class="summary-card surface"
            :class="`summary-card--${card.tone}`"
          >
            <div class="summary-card__head">
              <span class="summary-card__label">{{ card.label }}</span>
              <span class="summary-card__icon"><component :is="card.icon" /></span>
            </div>
            <div class="summary-card__value">{{ card.value }}</div>
            <div class="summary-card__hint">{{ card.hint }}</div>
          </div>
        </div>

        <div class="chart-grid">
          <div class="surface panel">
            <div class="panel__head">
              <div>
                <h2 class="section-title">成员工时</h2>
                <p class="panel__sub">按区间内已登记工时排序，最多展示 10 人</p>
              </div>
              <a-tag variant="filled" color="#EEF2FF" class="panel__tag">工时</a-tag>
            </div>
            <EChart v-if="workloadChart" :option="workloadChart" :height="286" />
            <a-empty v-else description="这个区间还没有工时记录" class="panel__empty" />
          </div>

          <div class="surface panel">
            <div class="panel__head">
              <div>
                <h2 class="section-title">燃尽图</h2>
                <p class="panel__sub">
                  总估算 {{ totalEstimate.toFixed(1) }}h
                  <template v-if="burndown">· 已消耗 {{ Number(burndown.totalSpent).toFixed(1) }}h</template>
                </p>
              </div>
              <a-tag variant="filled" color="#EEF2FF" class="panel__tag">燃尽</a-tag>
            </div>
            <EChart v-if="burndownChart" :option="burndownChart" :height="286" />
            <a-empty v-else description="暂无燃尽数据，请先在任务上填写估算" class="panel__empty" />
          </div>

          <div class="surface panel">
            <div class="panel__head">
              <div>
                <h2 class="section-title">任务状态分布</h2>
                <p class="panel__sub">当前工作区全量任务（不受项目筛选影响）</p>
              </div>
              <a-tag variant="filled" color="#EEF2FF" class="panel__tag">
                {{ overview?.taskCount ?? 0 }} 个任务
              </a-tag>
            </div>
            <EChart v-if="statusChart" :option="statusChart" :height="286" />
            <a-empty v-else description="暂无任务状态数据" class="panel__empty" />
          </div>

          <div class="surface panel">
            <div class="panel__head">
              <div>
                <h2 class="section-title">逾期 Top 项目</h2>
                <p class="panel__sub">按逾期任务数排序，点击行进入项目</p>
              </div>
              <a-tag variant="filled" color="#FEF2F2" class="panel__tag panel__tag--danger">
                <ThunderboltOutlined /> 关注
              </a-tag>
            </div>
            <a-table
              v-if="overdueRows.length"
              :columns="overdueColumns"
              :data-source="overdueRows"
              :pagination="false"
              :row-key="(record: ProjectSummary) => record.id"
              :on-row="overdueRow"
              size="small"
            />
            <a-empty v-else description="没有逾期项目，节奏保持得不错" class="panel__empty" />
          </div>
        </div>
      </div>
    </a-spin>

    <a-drawer
      v-model:open="reportOpen"
      title="AI 周报"
      placement="right"
      :size="640"
      destroy-on-hidden
    >
      <template #extra>
        <a-button size="small" :disabled="!reportMarkdown" @click="copyReport">
          <CopyOutlined /> 复制
        </a-button>
      </template>

      <div v-if="reportMeta" class="report-meta">
        <a-tag variant="filled" color="#EEF2FF">{{ reportMeta.project }}</a-tag>
        <span class="report-meta__range">{{ reportMeta.range }}</span>
      </div>

      <div v-if="reportLoading" class="report-loading">
        <a-spin description="AI 正在汇总本周进展并撰写周报…" />
      </div>

      <div v-else-if="reportHtml" class="report-markdown" v-html="reportHtml"></div>

      <a-empty v-else description="周报生成失败，请稍后重试">
        <a-button type="primary" @click="generateReport">重新生成</a-button>
      </a-empty>
    </a-drawer>
  </div>
</template>

<style scoped>
.report-alert {
  margin-bottom: var(--astra-gap);
  border-radius: var(--astra-radius);
}

.toolbar {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px;
  margin-bottom: var(--astra-gap-lg);
  border-radius: var(--astra-radius);
  flex-wrap: wrap;
}

.toolbar__project {
  width: 260px;
  max-width: 60vw;
}

.toolbar__range {
  width: 268px;
}

.toolbar__spacer {
  flex: 1;
}

.toolbar__hint {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--astra-text-muted);
  padding-right: 4px;
}

/* 概览卡片 */
.summary-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: var(--astra-gap);
}

.summary-card {
  padding: 16px 18px;
}

.summary-card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.summary-card__label {
  font-size: 12.5px;
  color: var(--astra-text-muted);
  font-weight: 500;
}

.summary-card__icon {
  width: 30px;
  height: 30px;
  border-radius: 9px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 15px;
  background: rgba(79, 70, 229, 0.1);
  color: var(--astra-primary);
}

.summary-card__value {
  font-size: 26px;
  font-weight: 680;
  letter-spacing: -0.02em;
  line-height: 1.3;
  margin: 8px 0 2px;
  color: var(--astra-text);
}

.summary-card__hint {
  font-size: 12px;
  color: var(--astra-text-muted);
}

.summary-card--success .summary-card__icon {
  background: rgba(22, 163, 74, 0.12);
  color: var(--astra-success);
}

.summary-card--danger .summary-card__icon {
  background: rgba(220, 38, 38, 0.1);
  color: var(--astra-danger);
}

.summary-card--violet .summary-card__icon {
  background: rgba(139, 92, 246, 0.12);
  color: #7c3aed;
}

/* 图表面板 */
.chart-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--astra-gap);
}

.panel {
  padding: 18px 20px 20px;
  min-width: 0;
}

.panel__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 8px;
}

.panel__sub {
  margin: 4px 0 0;
  font-size: 12px;
  color: var(--astra-text-muted);
}

.panel__tag {
  border-radius: 999px;
  font-size: 11px;
  font-weight: 600;
  color: var(--astra-primary);
  flex: 0 0 auto;
}

.panel__tag--danger {
  color: var(--astra-danger);
}

.panel__empty {
  padding: 46px 0;
}

.empty-block {
  padding: 56px 0;
  border-style: dashed;
}

/* 逾期表格 */
:deep(.ov-cell) {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

:deep(.ov-dot) {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  flex: 0 0 7px;
}

:deep(.ov-name) {
  font-size: 13px;
  color: var(--astra-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

:deep(.ov-key) {
  font-size: 11px;
  font-weight: 600;
  color: var(--astra-primary);
  flex: 0 0 auto;
}

:deep(.ov-progress) {
  display: flex;
  align-items: center;
  gap: 6px;
}

:deep(.ov-progress__bar) {
  flex: 1;
  height: 6px;
  border-radius: 999px;
  background: #eef1f7;
  overflow: hidden;
}

:deep(.ov-progress__fill) {
  display: block;
  height: 100%;
  border-radius: 999px;
  background: linear-gradient(90deg, #6366f1, #4f46e5);
}

:deep(.ov-progress__text) {
  font-size: 11.5px;
  color: var(--astra-text-muted);
  font-variant-numeric: tabular-nums;
  flex: 0 0 auto;
}

:deep(.ov-overdue) {
  font-size: 12.5px;
  font-weight: 600;
  color: var(--astra-danger);
}

/* AI 周报抽屉 */
.report-meta {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 14px;
}

.report-meta__range {
  font-size: 12px;
  color: var(--astra-text-muted);
}

.report-loading {
  padding: 48px 0;
  text-align: center;
}

.report-markdown {
  font-size: 13.5px;
  line-height: 1.8;
  color: var(--astra-text);
  word-break: break-word;
}

.report-markdown :deep(h2) {
  font-size: 17px;
  font-weight: 680;
  margin: 18px 0 8px;
  color: var(--astra-text);
}

.report-markdown :deep(h3) {
  font-size: 15px;
  font-weight: 650;
  margin: 16px 0 6px;
  color: var(--astra-text);
}

.report-markdown :deep(h4) {
  font-size: 13.5px;
  font-weight: 650;
  margin: 14px 0 4px;
  color: var(--astra-text-secondary);
}

.report-markdown :deep(p) {
  margin: 6px 0;
}

.report-markdown :deep(ul),
.report-markdown :deep(ol) {
  margin: 6px 0 10px;
  padding-left: 20px;
}

.report-markdown :deep(li) {
  margin: 4px 0;
}

.report-markdown :deep(strong) {
  font-weight: 650;
  color: var(--astra-text);
}

.report-markdown :deep(code) {
  padding: 1px 5px;
  border-radius: 5px;
  background: #f1f3f9;
  font-family: 'JetBrains Mono', Consolas, monospace;
  font-size: 12px;
}

.report-markdown :deep(blockquote) {
  margin: 8px 0;
  padding: 8px 12px;
  border-left: 3px solid var(--astra-primary);
  background: #f8f9fe;
  border-radius: 0 8px 8px 0;
  color: var(--astra-text-secondary);
}

.report-markdown :deep(hr) {
  border: none;
  border-top: 1px solid var(--astra-border);
  margin: 14px 0;
}

@media (max-width: 1100px) {
  .summary-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 900px) {
  .chart-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (max-width: 720px) {
  .toolbar__project,
  .toolbar__range {
    width: 100%;
    max-width: none;
  }

  .toolbar__spacer,
  .toolbar__hint {
    display: none;
  }

  .summary-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
