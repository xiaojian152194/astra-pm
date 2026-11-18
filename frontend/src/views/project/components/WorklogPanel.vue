<script setup lang="ts">
import { computed, h, onMounted, reactive, ref, watch } from 'vue'
import { message, Modal, type FormInstance, type TableColumnsType } from 'antdv-next'
import { ClockCircleOutlined, PlusOutlined, ReloadOutlined } from '@antdv-next/icons'
import dayjs, { type Dayjs } from 'dayjs'
import EChart from '@/components/EChart.vue'
import type { EChartOption } from '@/utils/echarts'
import * as taskApi from '@/api/task'
import * as worklogApi from '@/api/worklog'
import type { TaskDto } from '@/types'
import type { BurndownDto, WorkloadDto, WorklogDto, WorklogPayload } from '@/types/plan'

const props = defineProps<{
  projectId: number
  /** 可选：父级在任务 / 工时变更后自增，用于触发重新拉取 */
  version?: number
}>()

const loading = ref(false)
const chartLoading = ref(false)
const worklogs = ref<WorklogDto[]>([])
const burndown = ref<BurndownDto | null>(null)
const workload = ref<WorkloadDto[]>([])

/** 默认看最近 30 天（含今天） */
const range = ref<[Dayjs, Dayjs] | null>([
  dayjs().subtract(29, 'day').startOf('day'),
  dayjs().startOf('day'),
])

const from = computed(() => range.value?.[0]?.format('YYYY-MM-DD'))
const to = computed(() => range.value?.[1]?.format('YYYY-MM-DD'))

const modalOpen = ref(false)
const saving = ref(false)
const formRef = ref<FormInstance>()
const tasks = ref<TaskDto[]>([])
const taskLoading = ref(false)

const form = reactive({
  taskId: null as number | null,
  hours: 1 as number | null,
  workDate: dayjs() as Dayjs | null,
  note: '',
})

const rules = {
  taskId: [{ required: true, message: '请选择任务', trigger: 'change' }],
  hours: [{ required: true, message: '请填写工时', trigger: 'change' }],
  workDate: [{ required: true, message: '请选择日期', trigger: 'change' }],
}

const taskOptions = computed(() =>
  tasks.value.map((task) => ({
    label: `${task.taskKey} ${task.title}`,
    value: task.id,
  })),
)

const totalHours = computed(() =>
  worklogs.value.reduce((sum, item) => sum + (Number(item.hours) || 0), 0),
)

const memberOptions = computed(() => {
  const seen = new Map<string, string>()
  for (const item of workload.value) {
    seen.set(String(item.userId), item.userName)
  }
  return [...seen].map(([value, label]) => ({ value, label }))
})

function hoursText(value: number): string {
  return `${Number((Number(value) || 0).toFixed(2))} h`
}

const columns = computed<TableColumnsType<WorklogDto>>(() => [
  {
    title: '日期',
    dataIndex: 'workDate',
    key: 'workDate',
    width: 116,
    render: (_, record) =>
      h('span', { class: 'cell-date' }, dayjs(record.workDate).format('MM-DD ddd')),
  },
  {
    title: '任务',
    dataIndex: 'taskTitle',
    key: 'taskTitle',
    render: (_, record) =>
      h('div', { class: 'cell-task' }, [
        h('span', { class: 'cell-task__key' }, record.taskKey),
        h('span', { class: 'cell-task__title', title: record.taskTitle }, record.taskTitle),
      ]),
  },
  {
    title: '成员',
    dataIndex: 'userName',
    key: 'userName',
    width: 132,
    render: (_, record) =>
      h('span', { class: 'cell-member' }, [
        h('i', {
          class: 'cell-member__dot',
          style: { background: record.userColor || '#CBD5E1' },
        }),
        h('span', { class: 'cell-member__name' }, record.userName),
      ]),
  },
  {
    title: '工时',
    dataIndex: 'hours',
    key: 'hours',
    width: 88,
    align: 'right',
    render: (_, record) => h('span', { class: 'cell-hours' }, hoursText(record.hours)),
  },
  {
    title: '备注',
    dataIndex: 'note',
    key: 'note',
    render: (_, record) =>
      record.note
        ? h('span', { class: 'cell-note', title: record.note }, record.note)
        : h('span', { class: 'text-muted' }, '—'),
  },
  {
    title: '',
    key: 'action',
    width: 56,
    align: 'right',
    render: (_, record) =>
      h(
        'button',
        {
          type: 'button',
          class: 'cell-remove',
          title: '删除这条工时',
          onClick: () => confirmDelete(record),
        },
        '删除',
      ),
  },
])

const burndownOption = computed<EChartOption | null>(() => {
  const data = burndown.value
  if (!data || !data.points.length) return null
  return {
    grid: { left: 44, right: 18, top: 34, bottom: 26 },
    tooltip: {
      trigger: 'axis',
      borderWidth: 0,
      backgroundColor: 'rgba(15, 23, 42, 0.92)',
      textStyle: { color: '#F8FAFC', fontSize: 12 },
      valueFormatter: (value: unknown) => `${value} h`,
    },
    legend: {
      top: 0,
      right: 0,
      icon: 'roundRect',
      itemWidth: 10,
      itemHeight: 3,
      itemGap: 14,
      textStyle: { color: '#64748B', fontSize: 11 },
    },
    xAxis: {
      type: 'category',
      data: data.points.map((point) => dayjs(point.date).format('MM-DD')),
      axisLabel: { color: '#94A3B8', fontSize: 11 },
      axisLine: { lineStyle: { color: '#E7E9F0' } },
      axisTick: { show: false },
    },
    yAxis: {
      type: 'value',
      axisLabel: { color: '#94A3B8', fontSize: 11 },
      splitLine: { lineStyle: { color: '#F1F3F9' } },
      axisLine: { show: false },
      axisTick: { show: false },
    },
    series: [
      {
        name: '剩余工时',
        type: 'line',
        smooth: true,
        symbol: 'circle',
        symbolSize: 5,
        data: data.points.map((point) => point.remaining),
        lineStyle: { width: 2, color: '#4F46E5' },
        itemStyle: { color: '#4F46E5' },
        areaStyle: { color: 'rgba(79, 70, 229, 0.08)' },
      },
      {
        name: '理想剩余',
        type: 'line',
        symbol: 'none',
        data: data.points.map((point) => point.ideal),
        lineStyle: { width: 1.5, type: 'dashed', color: '#94A3B8' },
        itemStyle: { color: '#94A3B8' },
      },
    ],
  }
})

const workloadOption = computed<EChartOption | null>(() => {
  const list = workload.value
  if (!list.length) return null
  return {
    grid: { left: 44, right: 18, top: 34, bottom: 30 },
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      borderWidth: 0,
      backgroundColor: 'rgba(15, 23, 42, 0.92)',
      textStyle: { color: '#F8FAFC', fontSize: 12 },
      valueFormatter: (value: unknown) => `${value} h`,
    },
    legend: {
      top: 0,
      right: 0,
      icon: 'roundRect',
      itemWidth: 10,
      itemHeight: 3,
      itemGap: 14,
      textStyle: { color: '#64748B', fontSize: 11 },
    },
    xAxis: {
      type: 'category',
      data: list.map((item) => item.userName),
      axisLabel: { color: '#475569', fontSize: 11, interval: 0, width: 64, overflow: 'truncate' },
      axisLine: { lineStyle: { color: '#E7E9F0' } },
      axisTick: { show: false },
    },
    yAxis: {
      type: 'value',
      axisLabel: { color: '#94A3B8', fontSize: 11 },
      splitLine: { lineStyle: { color: '#F1F3F9' } },
      axisLine: { show: false },
      axisTick: { show: false },
    },
    series: [
      {
        name: '实际工时',
        type: 'bar',
        barMaxWidth: 22,
        data: list.map((item) => item.hours),
        itemStyle: { color: '#4F46E5', borderRadius: [4, 4, 0, 0] },
      },
      {
        name: '估算工时',
        type: 'bar',
        barMaxWidth: 22,
        data: list.map((item) => item.estimateHours),
        itemStyle: { color: '#C7D2FE', borderRadius: [4, 4, 0, 0] },
      },
    ],
  }
})

async function loadWorklogs(): Promise<void> {
  loading.value = true
  try {
    worklogs.value = await worklogApi.listWorklogs(props.projectId, { from: from.value, to: to.value })
  } catch {
    worklogs.value = []
  } finally {
    loading.value = false
  }
}

async function loadCharts(): Promise<void> {
  chartLoading.value = true
  try {
    const [burndownRes, workloadRes] = await Promise.all([
      worklogApi.fetchBurndown(props.projectId, { from: from.value, to: to.value }),
      worklogApi.fetchWorkload(props.projectId, { from: from.value, to: to.value }),
    ])
    burndown.value = burndownRes
    workload.value = workloadRes
  } catch {
    burndown.value = null
    workload.value = []
  } finally {
    chartLoading.value = false
  }
}

async function loadAll(): Promise<void> {
  await Promise.all([loadWorklogs(), loadCharts()])
}

async function loadTasks(): Promise<void> {
  if (tasks.value.length) return
  taskLoading.value = true
  try {
    const page = await taskApi.listProjectTasks(props.projectId, { size: 200 })
    tasks.value = page.items
  } catch {
    tasks.value = []
  } finally {
    taskLoading.value = false
  }
}

function openCreate(): void {
  form.taskId = null
  form.hours = 1
  form.workDate = dayjs()
  form.note = ''
  formRef.value?.clearValidate()
  modalOpen.value = true
  void loadTasks()
}

async function submit(): Promise<void> {
  try {
    await formRef.value?.validate()
  } catch {
    return
  }
  if (form.taskId == null || form.workDate == null || form.hours == null) return
  saving.value = true
  try {
    const payload: WorklogPayload = {
      taskId: form.taskId,
      hours: Number(form.hours),
      workDate: form.workDate.format('YYYY-MM-DD'),
      note: form.note.trim() || undefined,
    }
    await worklogApi.createWorklog(payload)
    message.success('工时已登记')
    modalOpen.value = false
    // 新记录可能落在筛选区间之外：向外扩区间（改 range 会触发 watch 刷新），否则直接刷新
    const workDate = dayjs(payload.workDate).startOf('day')
    if (!range.value) {
      await loadAll()
    } else {
      const [start, end] = range.value
      if (workDate.isBefore(start, 'day')) range.value = [workDate, end]
      else if (workDate.isAfter(end, 'day')) range.value = [start, workDate]
      else await loadAll()
    }
  } catch {
    // 请求拦截器已提示
  } finally {
    saving.value = false
  }
}

function confirmDelete(record: WorklogDto): void {
  Modal.confirm({
    title: '删除工时记录',
    content: `确定删除 ${dayjs(record.workDate).format('YYYY-MM-DD')} 在「${record.taskTitle}」上登记的 ${hoursText(record.hours)} 吗？`,
    okText: '删除',
    okType: 'danger',
    cancelText: '取消',
    onOk: async () => {
      await worklogApi.deleteWorklog(record.id)
      message.success('工时记录已删除')
      await loadAll()
    },
  })
}

function rowKey(record: WorklogDto): number {
  return record.id
}

onMounted(loadAll)

watch([from, to], () => {
  void loadAll()
})

watch(
  [() => props.projectId, () => props.version],
  () => {
    tasks.value = []
    void loadAll()
  },
)
</script>

<template>
  <div class="worklog">
    <div class="panel__head">
      <div>
        <h2 class="section-title"><ClockCircleOutlined /> 工时</h2>
        <p class="panel__sub">
          {{ worklogs.length }} 条记录 · 合计 {{ hoursText(totalHours) }}，燃尽图按同一区间统计
        </p>
      </div>
      <div class="panel__actions">
        <a-range-picker
          v-model:value="range"
          size="small"
          class="worklog__range"
          :placeholder="['开始日期', '结束日期']"
          :presets="[
            { label: '近 7 天', value: [dayjs().subtract(6, 'day'), dayjs()] },
            { label: '近 30 天', value: [dayjs().subtract(29, 'day'), dayjs()] },
            { label: '本月', value: [dayjs().startOf('month'), dayjs().endOf('month')] },
          ]"
        />
        <a-button size="small" :loading="loading || chartLoading" @click="loadAll">
          <ReloadOutlined />
        </a-button>
        <a-button type="primary" size="small" @click="openCreate">
          <PlusOutlined /> 登记工时
        </a-button>
      </div>
    </div>

    <a-table
      :columns="columns"
      :data-source="worklogs"
      :loading="loading"
      :pagination="false"
      size="small"
      :row-key="rowKey"
      :scroll="{ x: 640, y: 288 }"
      class="worklog__table"
    >
      <template #emptyText>
        <a-empty
          description="这段时间还没有工时记录，点右上角「登记工时」补一条"
          class="worklog__empty"
        />
      </template>
    </a-table>

    <div class="worklog__charts">
      <section class="chart-card">
        <header class="chart-card__head">
          <div>
            <h3 class="chart-card__title">燃尽图</h3>
            <p class="chart-card__sub">
              <template v-if="burndown">
                总估算 {{ hoursText(burndown.totalEstimate) }} · 已消耗
                {{ hoursText(burndown.totalSpent) }}
              </template>
              <template v-else>暂无数据</template>
            </p>
          </div>
        </header>
        <a-spin :spinning="chartLoading">
          <EChart v-if="burndownOption" :option="burndownOption" :height="236" />
          <a-empty v-else description="区间内没有燃尽数据" class="chart-card__empty" />
        </a-spin>
      </section>

      <section class="chart-card">
        <header class="chart-card__head">
          <div>
            <h3 class="chart-card__title">成员工作量</h3>
            <p class="chart-card__sub">
              {{ memberOptions.length }} 位成员 · 对比实际工时与估算工时
            </p>
          </div>
        </header>
        <a-spin :spinning="chartLoading">
          <EChart v-if="workloadOption" :option="workloadOption" :height="236" />
          <a-empty v-else description="区间内没有成员工时" class="chart-card__empty" />
        </a-spin>
      </section>
    </div>

    <a-modal
      v-model:open="modalOpen"
      title="登记工时"
      ok-text="保存"
      cancel-text="取消"
      width="520px"
      destroy-on-hidden
      :confirm-loading="saving"
      @ok="submit"
    >
      <a-form ref="formRef" :model="form" :rules="rules" layout="vertical" class="worklog-form">
        <a-form-item label="任务" name="taskId">
          <a-select
            v-model:value="form.taskId"
            :options="taskOptions"
            :loading="taskLoading"
            show-search
            option-filter-prop="label"
            placeholder="选择要登记工时的任务"
          />
        </a-form-item>

        <div class="form-row">
          <a-form-item label="工时（小时）" name="hours">
            <a-input-number
              v-model:value="form.hours"
              class="form-full"
              :min="0.5"
              :step="0.5"
              :precision="1"
              placeholder="0.5"
            />
          </a-form-item>
          <a-form-item label="日期" name="workDate">
            <a-date-picker
              v-model:value="form.workDate"
              class="form-full"
              :disabled-date="(current: Dayjs) => current.isAfter(dayjs(), 'day')"
            />
          </a-form-item>
        </div>

        <a-form-item label="备注" name="note">
          <a-textarea
            v-model:value="form.note"
            placeholder="做了什么，例如：联调登录接口、修复分页越界"
            :rows="3"
            :maxlength="500"
            show-count
          />
        </a-form-item>

        <p class="worklog-form__hint">工时按 0.5 小时为步进登记，日期不能晚于今天。</p>
      </a-form>
    </a-modal>
  </div>
</template>

<style scoped>
.worklog {
  min-width: 0;
}

.panel__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 14px;
  flex-wrap: wrap;
}

.panel__head .section-title {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.panel__sub {
  margin: 4px 0 0;
  font-size: 12px;
  color: var(--astra-text-muted);
}

.panel__actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.worklog__range {
  width: 240px;
}

.worklog__table {
  margin-bottom: 4px;
}

.worklog__empty {
  padding: 26px 0;
}

/* ---------- 图表 ---------- */
.worklog__charts {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
  margin-top: 14px;
}

.chart-card {
  border: 1px solid var(--astra-border);
  border-radius: var(--astra-radius-sm);
  padding: 14px 14px 6px;
  min-width: 0;
}

.chart-card__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 8px;
}

.chart-card__title {
  margin: 0;
  font-size: 13px;
  font-weight: 600;
  color: var(--astra-text);
}

.chart-card__sub {
  margin: 3px 0 6px;
  font-size: 11.5px;
  color: var(--astra-text-muted);
}

.chart-card__empty {
  padding: 40px 0;
}

/* ---------- 表格单元格 ---------- */
:deep(.cell-date) {
  font-size: 12.5px;
  color: var(--astra-text-secondary);
  font-variant-numeric: tabular-nums;
}

:deep(.cell-task) {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}

:deep(.cell-task__key) {
  flex: 0 0 auto;
  font-size: 11.5px;
  font-weight: 600;
  color: var(--astra-primary);
}

:deep(.cell-task__title) {
  font-size: 12.5px;
  color: var(--astra-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

:deep(.cell-member) {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  min-width: 0;
}

:deep(.cell-member__dot) {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  flex: 0 0 6px;
}

:deep(.cell-member__name) {
  font-size: 12.5px;
  color: var(--astra-text-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

:deep(.cell-hours) {
  font-size: 12.5px;
  font-weight: 650;
  color: var(--astra-text);
  font-variant-numeric: tabular-nums;
}

:deep(.cell-note) {
  font-size: 12px;
  color: var(--astra-text-muted);
  display: inline-block;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

:deep(.cell-remove) {
  padding: 0;
  border: none;
  background: none;
  font-size: 12px;
  color: var(--astra-text-muted);
  cursor: pointer;
  transition: color 0.15s ease;
}

:deep(.cell-remove:hover) {
  color: var(--astra-danger);
}

/* ---------- 表单 ---------- */
.worklog-form {
  margin-top: 8px;
}

.form-row {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.form-full {
  width: 100%;
}

.worklog-form__hint {
  margin: 0;
  font-size: 11.5px;
  color: var(--astra-text-muted);
}

:deep(.ant-form-item) {
  margin-bottom: 18px;
}

:deep(.ant-form-item-label > label) {
  font-size: 13px;
  font-weight: 550;
  color: var(--astra-text-secondary);
}

@media (max-width: 960px) {
  .worklog__charts {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (max-width: 640px) {
  .worklog__range {
    width: 100%;
  }

  .form-row {
    grid-template-columns: minmax(0, 1fr);
    gap: 0;
  }
}
</style>
