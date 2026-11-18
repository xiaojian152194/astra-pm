<script setup lang="ts">
import { computed, h, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { Tag, type TableColumnsType } from 'antdv-next'
import {
  ArrowRightOutlined,
  CheckCircleOutlined,
  ClockCircleOutlined,
  PlusOutlined,
  ProjectOutlined,
  ThunderboltOutlined,
  WarningOutlined,
} from '@antdv-next/icons'
import dayjs from 'dayjs'
import EChart from '@/components/EChart.vue'
import type { EChartOption } from '@/utils/echarts'
import * as dashboardApi from '@/api/dashboard'
import * as projectApi from '@/api/project'
import { useAuthStore } from '@/stores/auth'
import { useWorkspaceStore } from '@/stores/workspace'
import type {
  DashboardOverview,
  ProjectDto,
  TaskStatus,
  UpcomingTask,
} from '@/types'

const router = useRouter()
const auth = useAuthStore()
const workspaceStore = useWorkspaceStore()

const loading = ref(true)
const degraded = ref(false)
const overview = ref<DashboardOverview | null>(null)
const upcomingTasks = computed<UpcomingTask[]>(() => overview.value?.upcoming ?? [])

const today = dayjs()
const greeting = computed(() => {
  const hour = dayjs().hour()
  if (hour < 6) return '夜深了'
  if (hour < 12) return '早上好'
  if (hour < 14) return '中午好'
  if (hour < 18) return '下午好'
  return '晚上好'
})

const statCards = computed(() => {
  const data = overview.value
  return [
    {
      key: 'projects',
      label: '项目总数',
      value: data?.projectCount ?? 0,
      hint: `${data?.activeProjectCount ?? 0} 个进行中`,
      icon: ProjectOutlined,
      tone: 'primary',
    },
    {
      key: 'tasks',
      label: '任务总数',
      value: data?.taskCount ?? 0,
      hint: `${data?.openTaskCount ?? 0} 个待推进`,
      icon: ThunderboltOutlined,
      tone: 'violet',
    },
    {
      key: 'done',
      label: '已完成',
      value: data?.doneTaskCount ?? 0,
      hint: `完成率 ${completionRate.value}%`,
      icon: CheckCircleOutlined,
      tone: 'success',
    },
    {
      key: 'overdue',
      label: '逾期任务',
      value: data?.overdueCount ?? 0,
      hint: `${data?.dueSoonCount ?? 0} 个 3 天内到期`,
      icon: WarningOutlined,
      tone: 'danger',
    },
  ]
})

const completionRate = computed(() => {
  const total = overview.value?.taskCount ?? 0
  const done = overview.value?.doneTaskCount ?? 0
  if (!total) return 0
  return Math.round((done / total) * 100)
})

const statusMeta: Record<TaskStatus, { label: string; color: string }> = {
  TODO: { label: '待办', color: '#94A3B8' },
  IN_PROGRESS: { label: '进行中', color: '#4F46E5' },
  REVIEW: { label: '待评审', color: '#F59E0B' },
  DONE: { label: '已完成', color: '#16A34A' },
  CANCELLED: { label: '已取消', color: '#CBD5E1' },
}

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
      itemGap: 16,
      textStyle: { color: '#64748B', fontSize: 12 },
    },
    series: [
      {
        type: 'pie',
        radius: ['54%', '76%'],
        center: ['50%', '43%'],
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

const progressChart = computed<EChartOption | null>(() => {
  const list = overview.value?.projects ?? []
  if (!list.length) return null
  const top = [...list].sort((a, b) => b.taskCount - a.taskCount).slice(0, 6).reverse()
  return {
    grid: { left: 8, right: 24, top: 12, bottom: 8 },
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      borderWidth: 0,
      backgroundColor: 'rgba(15, 23, 42, 0.92)',
      textStyle: { color: '#F8FAFC', fontSize: 12 },
    },
    xAxis: {
      type: 'value',
      max: 100,
      axisLabel: { formatter: '{value}%', color: '#94A3B8', fontSize: 11 },
      splitLine: { lineStyle: { color: '#EEF1F7' } },
      axisLine: { show: false },
      axisTick: { show: false },
    },
    yAxis: {
      type: 'category',
      data: top.map((item) => item.name),
      axisLabel: { color: '#475569', fontSize: 12, width: 84, overflow: 'truncate' },
      axisLine: { show: false },
      axisTick: { show: false },
    },
    series: [
      {
        type: 'bar',
        barWidth: 14,
        data: top.map((item) => ({
          value: item.progress,
          itemStyle: {
            color: item.color || '#4F46E5',
            borderRadius: [0, 7, 7, 0],
          },
        })),
      },
    ],
  }
})

const upcomingColumns = computed<TableColumnsType<UpcomingTask>>(() => [
  {
    title: '任务',
    dataIndex: 'title',
    key: 'title',
    render: (_, record) =>
      h('div', { class: 'cell-task' }, [
        h('span', { class: 'cell-task__key' }, record.taskKey),
        h('span', { class: 'cell-task__title' }, record.title),
      ]),
  },
  {
    title: '所属项目',
    dataIndex: 'projectName',
    key: 'projectName',
    width: 150,
    render: (_, record) => h('span', { class: 'text-secondary' }, record.projectName),
  },
  {
    title: '截止',
    dataIndex: 'dueDate',
    key: 'dueDate',
    width: 120,
    render: (_, record) => {
      if (!record.dueDate) return h('span', { class: 'text-muted' }, '未设置')
      const overdue = dayjs(record.dueDate).isBefore(dayjs(), 'day')
      return h(
        'span',
        { class: overdue ? 'cell-date cell-date--overdue' : 'cell-date' },
        overdue ? `${dayjs(record.dueDate).format('MM-DD')} 逾期` : dayjs(record.dueDate).format('MM-DD'),
      )
    },
  },
  {
    title: '状态',
    dataIndex: 'status',
    key: 'status',
    width: 100,
    render: (_, record) =>
      h(
        Tag,
        {
          variant: 'filled',
          color: statusMeta[record.status]?.color,
          style: { marginInlineEnd: 0, fontWeight: 500 },
        },
        () => statusMeta[record.status]?.label ?? record.status,
      ),
  },
])

const projectOverview = computed(() => overview.value?.projects ?? [])

function goProject(id: number): void {
  void router.push(`/projects/${id}`)
}

function upcomingRowKey(record: UpcomingTask): number {
  return record.id
}

function upcomingRow(record: UpcomingTask) {
  return {
    style: 'cursor: pointer',
    onClick: () => goProject(record.projectId),
  }
}

function goNewProject(): void {
  void router.push('/projects')
}

function buildFallback(list: ProjectDto[], total: number): DashboardOverview {
  const taskCount = list.reduce((sum, item) => sum + item.taskCount, 0)
  const doneCount = list.reduce((sum, item) => sum + item.doneCount, 0)
  return {
    projectCount: total,
    activeProjectCount: list.filter((item) => item.status === 'ACTIVE').length,
    taskCount,
    openTaskCount: Math.max(taskCount - doneCount, 0),
    doneTaskCount: doneCount,
    overdueCount: 0,
    dueSoonCount: 0,
    myOpenTaskCount: 0,
    memberCount: workspaceStore.current?.memberCount ?? 0,
    statusDistribution: [],
    priorityDistribution: [],
    workload: [],
    projects: list.map((item) => ({
      id: item.id,
      name: item.name,
      projectKey: item.projectKey,
      color: item.color,
      progress: item.progress,
      taskCount: item.taskCount,
      doneCount: item.doneCount,
      overdueCount: 0,
    })),
    upcoming: [],
  }
}

async function load(): Promise<void> {
  if (!workspaceStore.currentId) {
    loading.value = false
    return
  }
  loading.value = true
  degraded.value = false
  try {
    overview.value = await dashboardApi.fetchOverview()
  } catch {
    // 接口缺失 / 未实现时降级为项目列表统计，保证工作台可用
    degraded.value = true
    try {
      const page = await projectApi.listProjects({ page: 0, size: 100 })
      overview.value = buildFallback(page.items, page.total)
    } catch {
      overview.value = null
    }
  } finally {
    loading.value = false
  }
}

onMounted(load)
watch(() => workspaceStore.currentId, load)
</script>

<template>
  <div class="page">
    <div class="page-header">
      <div>
        <h1 class="page-title">{{ greeting }}，{{ auth.displayName }}</h1>
        <p class="page-subtitle">
          {{ today.format('YYYY 年 M 月 D 日 dddd') }} · 这是「{{ workspaceStore.currentName }}」的进展概览
        </p>
      </div>
      <a-space>
        <a-button @click="router.push('/reports')">
          <ClockCircleOutlined /> 查看报表
        </a-button>
        <a-button type="primary" @click="goNewProject">
          <PlusOutlined /> 新建项目
        </a-button>
      </a-space>
    </div>

    <a-alert
      v-if="degraded"
      type="warning"
      show-icon
      class="degrade-alert"
      title="概览接口暂不可用，已降级为项目列表统计"
      description="GET /api/dashboard/overview 未返回数据时，工作台会退化为项目维度的统计，图表区域可能为空。"
    />

    <a-empty
      v-if="!loading && !workspaceStore.currentId"
      class="empty-workspace"
      :description="
        auth.user?.systemAdmin
          ? '还没有工作区。生产环境默认不预置数据，先创建一个工作区再开始协作'
          : '你还没有被加入任何工作区，请联系系统管理员把你加进工作区'
      "
    >
      <a-button
        v-if="auth.user?.systemAdmin"
        type="primary"
        @click="router.push('/admin/workspaces')"
      >
        去创建工作区
      </a-button>
    </a-empty>

    <a-spin v-else :spinning="loading" description="正在加载工作台数据…">
      <div class="stack-24">
        <!-- 概览卡片 -->
        <div class="stat-grid">
          <div v-for="card in statCards" :key="card.key" class="stat-card surface" :class="`stat-card--${card.tone}`">
            <div class="stat-card__head">
              <span class="stat-card__label">{{ card.label }}</span>
              <span class="stat-card__icon"><component :is="card.icon" /></span>
            </div>
            <div class="stat-card__value">{{ card.value }}</div>
            <div class="stat-card__hint">{{ card.hint }}</div>
          </div>
        </div>

        <!-- 图表 -->
        <div class="chart-grid">
          <div class="surface panel">
            <div class="panel__head">
              <div>
                <h2 class="section-title">任务状态分布</h2>
                <p class="panel__sub">按当前工作区全部任务统计</p>
              </div>
              <a-tag variant="filled" color="#EEF2FF" class="panel__tag">实时</a-tag>
            </div>
            <EChart v-if="statusChart" :option="statusChart" :height="264" />
            <a-empty v-else description="暂无状态分布数据" class="panel__empty" />
          </div>

          <div class="surface panel">
            <div class="panel__head">
              <div>
                <h2 class="section-title">项目完成度</h2>
                <p class="panel__sub">按任务量取前 6 个项目</p>
              </div>
              <a-tag variant="filled" color="#EEF2FF" class="panel__tag">进度</a-tag>
            </div>
            <EChart v-if="progressChart" :option="progressChart" :height="264" />
            <a-empty v-else description="还没有项目数据" class="panel__empty" />
          </div>
        </div>

        <!-- 列表区 -->
        <div class="lower-grid">
          <div class="surface panel">
            <div class="panel__head">
              <div>
                <h2 class="section-title">即将到期</h2>
                <p class="panel__sub">按截止日期最近的待办任务</p>
              </div>
              <a-button type="link" size="small" @click="router.push('/my-tasks')">
                全部 <ArrowRightOutlined />
              </a-button>
            </div>
            <a-table
              v-if="upcomingTasks.length"
              :columns="upcomingColumns"
              :data-source="upcomingTasks"
              :pagination="false"
              size="small"
              :row-key="upcomingRowKey"
              :on-row="upcomingRow"
            />
            <a-empty v-else description="暂时没有临期任务" class="panel__empty" />
          </div>

          <div class="surface panel">
            <div class="panel__head">
              <div>
                <h2 class="section-title">项目进展</h2>
                <p class="panel__sub">点击进入项目</p>
              </div>
              <a-button type="link" size="small" @click="router.push('/projects')">
                项目管理 <ArrowRightOutlined />
              </a-button>
            </div>
            <div v-if="projectOverview.length" class="progress-list">
              <button
                v-for="item in projectOverview.slice(0, 5)"
                :key="item.id"
                type="button"
                class="progress-item"
                @click="goProject(item.id)"
              >
                <span class="progress-item__dot" :style="{ background: item.color || '#4F46E5' }"></span>
                <span class="progress-item__body">
                  <span class="progress-item__top">
                    <span class="progress-item__name">{{ item.name }}</span>
                    <span class="progress-item__meta">{{ item.doneCount }}/{{ item.taskCount }}</span>
                  </span>
                  <a-progress
                    :percent="item.progress"
                    size="small"
                    :show-info="false"
                    :stroke-color="item.color || '#4F46E5'"
                    class="progress-item__bar"
                  />
                </span>
              </button>
            </div>
            <a-empty v-else description="还没有项目，先创建一个" class="panel__empty">
              <a-button type="primary" size="small" @click="goNewProject">新建项目</a-button>
            </a-empty>
          </div>
        </div>
      </div>
    </a-spin>
  </div>
</template>

<style scoped>
.degrade-alert {
  margin-bottom: var(--astra-gap-lg);
  border-radius: var(--astra-radius);
}

.empty-workspace {
  background: #fff;
  border: 1px dashed var(--astra-border);
  border-radius: var(--astra-radius);
  padding: 48px 0;
}

/* 概览卡片 */
.stat-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: var(--astra-gap);
}

.stat-card {
  padding: 18px 20px;
  position: relative;
  overflow: hidden;
}

.stat-card::after {
  content: '';
  position: absolute;
  inset: auto -30px -40px auto;
  width: 110px;
  height: 110px;
  border-radius: 50%;
  opacity: 0.1;
  background: currentColor;
}

.stat-card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.stat-card__label {
  font-size: 12.5px;
  color: var(--astra-text-muted);
  font-weight: 500;
}

.stat-card__icon {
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

.stat-card__value {
  font-size: 30px;
  font-weight: 680;
  letter-spacing: -0.02em;
  line-height: 1.3;
  margin: 10px 0 2px;
  color: var(--astra-text);
}

.stat-card__hint {
  font-size: 12px;
  color: var(--astra-text-muted);
}

.stat-card--violet .stat-card__icon {
  background: rgba(139, 92, 246, 0.12);
  color: #7c3aed;
}

.stat-card--success .stat-card__icon {
  background: rgba(22, 163, 74, 0.12);
  color: var(--astra-success);
}

.stat-card--danger .stat-card__icon {
  background: rgba(220, 38, 38, 0.1);
  color: var(--astra-danger);
}

.stat-card--danger .stat-card__value {
  color: var(--astra-danger);
}

/* 面板 */
.chart-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--astra-gap);
}

.lower-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.35fr) minmax(0, 1fr);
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
}

.panel__empty {
  padding: 40px 0;
}

/* 项目进展列表 */
.progress-list {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin-top: 6px;
}

.progress-item {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px;
  border: none;
  border-radius: 10px;
  background: transparent;
  cursor: pointer;
  text-align: left;
  transition: background 0.16s ease;
}

.progress-item:hover {
  background: #f7f8fd;
}

.progress-item__dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex: 0 0 8px;
}

.progress-item__body {
  flex: 1;
  min-width: 0;
}

.progress-item__top {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
}

.progress-item__name {
  font-size: 13px;
  font-weight: 550;
  color: var(--astra-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.progress-item__meta {
  font-size: 12px;
  color: var(--astra-text-muted);
  flex: 0 0 auto;
}

.progress-item__bar {
  margin: 4px 0 0;
}

/* 表格单元格 */
:deep(.cell-task) {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

:deep(.cell-task__key) {
  font-size: 11.5px;
  font-weight: 600;
  color: var(--astra-primary);
  flex: 0 0 auto;
}

:deep(.cell-task__title) {
  font-size: 13px;
  color: var(--astra-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

:deep(.cell-date) {
  font-size: 12.5px;
  color: var(--astra-text-secondary);
}

:deep(.cell-date--overdue) {
  color: var(--astra-danger);
  font-weight: 550;
}

@media (max-width: 1200px) {
  .stat-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .lower-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (max-width: 900px) {
  .chart-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (max-width: 560px) {
  .stat-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
