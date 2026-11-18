<script setup lang="ts">
import { computed, h, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import type { TimelineItemType } from 'antdv-next'
import {
  AppstoreOutlined,
  ProjectOutlined,
  ReloadOutlined,
} from '@antdv-next/icons'
import dayjs, { type Dayjs } from 'dayjs'
import * as activityApi from '@/api/activity'
import * as projectApi from '@/api/project'
import { useWorkspaceStore } from '@/stores/workspace'
import type { ActivityDto, ID, ProjectDto } from '@/types'

const router = useRouter()
const workspaceStore = useWorkspaceStore()

const activities = ref<ActivityDto[]>([])
const projects = ref<ProjectDto[]>([])
const projectFilter = ref<string>('all')
const loading = ref(false)
const loadingMore = ref(false)
const loaded = ref(false)
const exhausted = ref(false)
const page = ref(0)
const total = ref(0)
const size = 20

interface TypeMeta {
  label: string
  color: string
}

const typeMeta: Record<string, TypeMeta> = {
  TASK_CREATED: { label: '新建任务', color: '#4F46E5' },
  TASK_UPDATED: { label: '更新任务', color: '#0EA5E9' },
  TASK_STATUS_CHANGED: { label: '状态变更', color: '#F59E0B' },
  TASK_ASSIGNED: { label: '指派任务', color: '#7C3AED' },
  TASK_DUE_SOON: { label: '即将到期', color: '#F97316' },
  TASK_OVERDUE: { label: '任务逾期', color: '#DC2626' },
  COMMENT_ADDED: { label: '新增评论', color: '#8B5CF6' },
  PROJECT_CREATED: { label: '新建项目', color: '#16A34A' },
  MILESTONE_CREATED: { label: '新建里程碑', color: '#0D9488' },
  SPRINT_STARTED: { label: '迭代开始', color: '#2563EB' },
  WORKLOG_ADDED: { label: '登记工时', color: '#CA8A04' },
  MEMBER_JOINED: { label: '成员加入', color: '#DB2777' },
}

const fallbackMeta: TypeMeta = { label: '其它动态', color: '#94A3B8' }

const projectOptions = computed(() => [
  { label: '全部项目', value: 'all' },
  ...projects.value.map((item) => ({
    label: `${item.name} · ${item.projectKey}`,
    value: String(item.id),
  })),
])

const projectNameMap = computed<Record<string, string>>(() => {
  const map: Record<string, string> = {}
  for (const project of projects.value) map[String(project.id)] = project.name
  return map
})

interface DayGroup {
  key: string
  label: string
  items: ActivityDto[]
}

const dayGroups = computed<DayGroup[]>(() => {
  const groups: DayGroup[] = []
  const index: Record<string, DayGroup> = {}
  for (const item of activities.value) {
    const day = dayjs(item.createdAt)
    const key = day.format('YYYY-MM-DD')
    let group = index[key]
    if (!group) {
      group = { key, label: dayLabel(day), items: [] }
      index[key] = group
      groups.push(group)
    }
    group.items.push(item)
  }
  return groups
})

const hasMore = computed(
  () => !exhausted.value && activities.value.length > 0 && activities.value.length < total.value,
)
const remaining = computed(() => Math.max(total.value - activities.value.length, 0))
const isEmpty = computed(() => !loading.value && loaded.value && activities.value.length === 0)
const hasFilter = computed(() => projectFilter.value !== 'all')

function metaOf(type: string): TypeMeta {
  return typeMeta[type] ?? fallbackMeta
}

function dayLabel(day: Dayjs): string {
  const today = dayjs().startOf('day')
  if (day.isSame(today, 'day')) return '今天'
  if (day.isSame(today.subtract(1, 'day'), 'day')) return '昨天'
  if (day.isSame(today.subtract(2, 'day'), 'day')) return '前天'
  if (day.isSame(today, 'year')) return day.format('M 月 D 日 dddd')
  return day.format('YYYY 年 M 月 D 日')
}

function projectNameOf(id?: ID | null): string {
  if (!id) return '未知项目'
  return projectNameMap.value[String(id)] ?? `项目 #${id}`
}

function toTimelineItem(item: ActivityDto): TimelineItemType {
  const meta = metaOf(item.type)
  const time = dayjs(item.createdAt).format('HH:mm')
  const projectId = item.projectId
  return {
    key: item.id,
    icon: h('span', {
      class: 'activity-dot',
      style: { backgroundColor: meta.color, boxShadow: `0 0 0 3px ${meta.color}1f` },
    }),
    title: h('div', { class: 'activity-head' }, [
      h('span', { class: 'activity-type', style: { color: meta.color } }, meta.label),
      h('span', { class: 'activity-time' }, time),
    ]),
    content: h(
      'div',
      {
        class: ['activity-card', projectId ? 'activity-card--link' : ''],
        role: projectId ? 'button' : undefined,
        tabindex: projectId ? 0 : undefined,
        onClick: projectId ? () => openProject(projectId) : undefined,
      },
      [
        h('p', { class: 'activity-summary' }, item.summary),
        h('div', { class: 'activity-foot' }, [
          h(
            'span',
            { class: 'activity-project' },
            projectId ? projectNameOf(projectId) : '工作区动态',
          ),
          projectId
            ? h('span', { class: 'activity-arrow' }, '查看项目 →')
            : h('span', { class: 'activity-arrow activity-arrow--muted' }, '无关联项目'),
        ]),
      ],
    ),
  }
}

async function loadProjects(): Promise<void> {
  try {
    const result = await projectApi.listProjects({ page: 0, size: 100 })
    projects.value = result.items
  } catch {
    // 项目列表不可用时仍然展示动态，只是筛选与项目名退化为 ID
    projects.value = []
  }
}

async function load(reset: boolean): Promise<void> {
  if (!workspaceStore.currentId) {
    activities.value = []
    total.value = 0
    loaded.value = true
    return
  }
  if (reset) {
    activities.value = []
    total.value = 0
    page.value = 0
    exhausted.value = false
    loading.value = true
  } else {
    loadingMore.value = true
  }
  try {
    const result = await activityApi.listActivities({
      page: page.value,
      size,
      projectId: projectFilter.value === 'all' ? undefined : Number(projectFilter.value),
    })
    activities.value = reset ? result.items : [...activities.value, ...result.items]
    total.value = result.total
    page.value = result.page + 1
    if (result.items.length < size) exhausted.value = true
  } catch {
    if (reset) {
      activities.value = []
      total.value = 0
    }
  } finally {
    loading.value = false
    loadingMore.value = false
    loaded.value = true
  }
}

function openProject(id?: ID | null): void {
  if (!id) return
  void router.push(`/projects/${id}`)
}

function applyFilter(value: unknown): void {
  if (typeof value === 'string') projectFilter.value = value
  void load(true)
}

function resetFilter(): void {
  projectFilter.value = 'all'
  void load(true)
}

function openProjectList(): void {
  void router.push('/projects')
}

onMounted(() => {
  void loadProjects()
  void load(true)
})

watch(
  () => workspaceStore.currentId,
  () => {
    activities.value = []
    loaded.value = false
    void loadProjects()
    void load(true)
  },
)
</script>

<template>
  <div class="page">
    <div class="page-header">
      <div>
        <h1 class="page-title">动态</h1>
        <p class="page-subtitle">
          {{ workspaceStore.currentName }} · 共 {{ total }} 条动态，{{ projectFilter === 'all' ? '覆盖全部项目' : '已按项目筛选' }}
        </p>
      </div>
      <a-space>
        <a-button :loading="loading" @click="load(true)">
          <ReloadOutlined /> 刷新
        </a-button>
        <a-button type="primary" @click="openProjectList">
          <ProjectOutlined /> 项目管理
        </a-button>
      </a-space>
    </div>

    <a-alert
      v-if="!workspaceStore.currentId"
      type="info"
      show-icon
      class="activity-alert"
      title="还没有选择工作区"
      description="切换到一个工作区后，这里会展示该工作区里的任务、评论、里程碑等活动记录。"
    />

    <div class="toolbar surface">
      <a-select
        v-model:value="projectFilter"
        :options="projectOptions"
        class="toolbar__project"
        @change="applyFilter"
      />
      <a-button v-if="hasFilter" @click="resetFilter">查看全部项目</a-button>
      <div class="toolbar__spacer"></div>
      <span class="toolbar__hint">
        <AppstoreOutlined /> 按日期分组，点击动态可跳转到所属项目
      </span>
    </div>

    <a-spin :spinning="loading" description="正在加载动态…">
      <div v-if="dayGroups.length" class="activity-days">
        <section v-for="group in dayGroups" :key="group.key" class="activity-day">
          <header class="activity-day__head">
            <span class="activity-day__label">{{ group.label }}</span>
            <span class="activity-day__count">{{ group.items.length }} 条</span>
            <span class="activity-day__line"></span>
          </header>
          <a-timeline :items="group.items.map(toTimelineItem)" class="activity-timeline" />
        </section>

        <div class="activity-more">
          <a-button v-if="hasMore" block :loading="loadingMore" @click="load(false)">
            加载更多（还有 {{ remaining }} 条）
          </a-button>
          <p v-else class="activity-more__end">已经到底了 · 共 {{ total }} 条动态</p>
        </div>
      </div>

      <div v-else-if="isEmpty" class="surface empty-block">
        <a-empty
          :description="
            !workspaceStore.currentId
              ? '请先在左上角选择一个工作区'
              : hasFilter
                ? '这个项目还没有动态记录'
                : '这个工作区还没有任何动态'
          "
        >
          <a-button v-if="hasFilter" @click="resetFilter">查看全部项目</a-button>
          <a-button v-else-if="workspaceStore.currentId" type="primary" @click="openProjectList">
            去创建第一个项目
          </a-button>
        </a-empty>
      </div>
    </a-spin>
  </div>
</template>

<style scoped>
.activity-alert {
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

.activity-days {
  display: flex;
  flex-direction: column;
  gap: var(--astra-gap-lg);
}

.activity-day__head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 10px;
}

.activity-day__label {
  font-size: 13px;
  font-weight: 650;
  color: var(--astra-text);
  letter-spacing: 0.01em;
}

.activity-day__count {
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

.activity-day__line {
  flex: 1;
  height: 1px;
  background: var(--astra-border);
}

.activity-timeline {
  padding: 4px 4px 0 6px;
}

.activity-more {
  padding: 4px 0 8px;
}

.activity-more__end {
  margin: 0;
  text-align: center;
  font-size: 12px;
  color: var(--astra-text-muted);
}

.empty-block {
  padding: 52px 0;
  border-style: dashed;
}

/* 时间线圆点与卡片（Timeline 内容由 render 函数生成，需要穿透作用域） */
:deep(.activity-dot) {
  display: inline-block;
  width: 9px;
  height: 9px;
  border-radius: 50%;
  margin-top: 2px;
}

:deep(.activity-head) {
  display: flex;
  align-items: baseline;
  gap: 8px;
}

:deep(.activity-type) {
  font-size: 12.5px;
  font-weight: 650;
}

:deep(.activity-time) {
  font-size: 11.5px;
  color: var(--astra-text-muted);
}

:deep(.activity-card) {
  margin-top: 6px;
  padding: 12px 14px;
  border: 1px solid var(--astra-border);
  border-radius: 10px;
  background: #fff;
  transition: border-color 0.16s ease, box-shadow 0.16s ease, transform 0.16s ease;
}

:deep(.activity-card--link) {
  cursor: pointer;
}

:deep(.activity-card--link:hover) {
  border-color: #d5d9ea;
  box-shadow: var(--astra-shadow-hover);
  transform: translateY(-1px);
}

:deep(.activity-summary) {
  margin: 0;
  font-size: 13px;
  line-height: 1.65;
  color: var(--astra-text);
  word-break: break-word;
}

:deep(.activity-foot) {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-top: 8px;
  font-size: 11.5px;
  color: var(--astra-text-muted);
}

:deep(.activity-project) {
  color: var(--astra-text-secondary);
  font-weight: 500;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

:deep(.activity-arrow) {
  flex: 0 0 auto;
  color: var(--astra-primary);
  font-weight: 550;
}

:deep(.activity-arrow--muted) {
  color: var(--astra-text-muted);
  font-weight: 400;
}
</style>
