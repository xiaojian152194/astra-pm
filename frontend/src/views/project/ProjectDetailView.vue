<script setup lang="ts">
/**
 * 项目详情页主体：项目头 + 项目内导航 + 看板 / 列表 / 甘特 / 概况 四页签。
 *
 * 甘特、里程碑、迭代、工时、设置面板由另一位同事提供，这里统一用
 * `defineAsyncComponent` 引用：文件不存在时降级为占位面板，不会让 build / 类型检查失败。
 * （用 import.meta.glob 而不是字面量 import：字面量动态 import 在文件缺失时
 *   Vite 会直接报 "Failed to resolve import"，glob 则只会拿到空表。）
 */
import {
  computed,
  defineAsyncComponent,
  defineComponent,
  h,
  onMounted,
  ref,
  watch,
  type Component,
  type PropType,
} from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { message, type MenuInfo, type MenuProps, type TabsProps } from 'antdv-next'
import {
  AppstoreOutlined,
  ArrowLeftOutlined,
  BarsOutlined,
  CalendarOutlined,
  DashboardOutlined,
  LineChartOutlined,
  PlusOutlined,
  ReloadOutlined,
  SettingOutlined,
  TeamOutlined,
  ThunderboltOutlined,
  UserOutlined,
  WarningOutlined,
} from '@antdv-next/icons'
import dayjs from 'dayjs'
import http from '@/api/http'
import * as projectApi from '@/api/project'
import TaskBoard from './components/TaskBoard.vue'
import TaskListView from './components/TaskListView.vue'
import TaskDrawer from './components/TaskDrawer.vue'
import TaskFormModal from './components/TaskFormModal.vue'
import type { ProjectDetail, ProjectDto, ProjectStatus, TaskDto, TaskStatus } from '@/types'
import type { AiBreakdownRes, AiBreakdownTask } from '@/types/task-extra'

const route = useRoute()
const router = useRouter()

/* ------------------------------------------------------------------ */
/* 异步面板（同事提供的甘特 / 里程碑 / 迭代 / 工时 / 设置）               */
/* ------------------------------------------------------------------ */

const panelLoaders = import.meta.glob('./components/*.vue') as Record<
  string,
  () => Promise<{ default: Component }>
>

/** 文件还没到位时的占位面板 */
const MissingPanel = defineComponent({
  name: 'MissingPanel',
  inheritAttrs: false,
  props: {
    projectId: { type: Number, default: 0 },
    project: { type: Object as PropType<ProjectDto | null>, default: null },
  },
  setup(props) {
    return () =>
      h('div', { class: 'panel-missing' }, [
        h('p', { class: 'panel-missing__title' }, '该面板还未接入'),
        h('p', { class: 'panel-missing__sub' }, `项目 #${props.projectId} · 面板文件就位后自动加载`),
      ])
  },
})

function asyncPanel(name: string) {
  const loader = panelLoaders[`./components/${name}.vue`]
  return defineAsyncComponent<Component>(
    loader ?? (() => Promise.resolve({ default: MissingPanel as Component })),
  )
}

const TaskGantt = asyncPanel('TaskGantt')
const MilestonePanel = asyncPanel('MilestonePanel')
const SprintPanel = asyncPanel('SprintPanel')
const WorklogPanel = asyncPanel('WorklogPanel')
const ProjectSettingsPanel = asyncPanel('ProjectSettingsPanel')

/* ------------------------------------------------------------------ */
/* 页面状态                                                            */
/* ------------------------------------------------------------------ */

const projectId = computed(() => {
  const raw = route.params.id
  const value = Array.isArray(raw) ? raw[0] : raw
  const parsed = Number(value)
  return Number.isFinite(parsed) ? parsed : 0
})

const detail = ref<ProjectDetail | null>(null)
const loading = ref(true)
const failed = ref(false)

/** 页签：board / list / gantt / overview */
const tab = ref('board')

/** 增删改后自增，驱动看板 / 列表重新拉数据 */
const version = ref(0)
/** 编辑弹窗保存后自增，驱动抽屉重新拉详情（抽屉自身的改动不会触发，避免丢草稿） */
const drawerRevision = ref(0)

const drawerOpen = ref(false)
const activeTaskId = ref<number | null>(null)

const formOpen = ref(false)
const formTask = ref<TaskDto | null>(null)
const formDefaultStatus = ref<TaskStatus>('TODO')

const settingsOpen = ref(false)

const project = computed<ProjectDto | null>(() => detail.value?.project ?? null)
const members = computed(() => detail.value?.members ?? [])
const stats = computed(() => detail.value?.stats ?? null)
const accent = computed(() => project.value?.color || '#4F46E5')

const projectStatusMeta: Record<ProjectStatus, { label: string; color: string }> = {
  PLANNING: { label: '规划中', color: '#64748B' },
  ACTIVE: { label: '进行中', color: '#4F46E5' },
  PAUSED: { label: '已暂停', color: '#F59E0B' },
  DONE: { label: '已完成', color: '#16A34A' },
  ARCHIVED: { label: '已归档', color: '#94A3B8' },
}

function statusOf(status: ProjectStatus) {
  return projectStatusMeta[status] ?? projectStatusMeta.PLANNING
}

const dateRangeText = computed(() => {
  const current = project.value
  if (!current) return '未设置周期'
  if (!current.startDate && !current.dueDate) return '未设置周期'
  const start = current.startDate ? dayjs(current.startDate).format('YYYY-MM-DD') : '未定'
  const due = current.dueDate ? dayjs(current.dueDate).format('YYYY-MM-DD') : '未定'
  return `${start} ~ ${due}`
})

const dueOverdue = computed(() => {
  const due = project.value?.dueDate
  return Boolean(due) && dayjs(due as string).isBefore(dayjs(), 'day')
})

const visibleMembers = computed(() => members.value.slice(0, 7))
const restMemberCount = computed(() => Math.max(members.value.length - visibleMembers.value.length, 0))

async function loadProject(): Promise<void> {
  if (!projectId.value) {
    loading.value = false
    failed.value = true
    return
  }
  loading.value = true
  try {
    detail.value = await projectApi.getProject(projectId.value)
    failed.value = false
  } catch {
    failed.value = !detail.value
  } finally {
    loading.value = false
  }
}

/** 数据可能变化后：刷新项目头 + 通知看板/列表 */
function refreshLists(): void {
  void loadProject()
  version.value += 1
}

/** 供子面板（里程碑 / 迭代 / 设置）使用 */
function reload(): void {
  refreshLists()
  drawerRevision.value += 1
}

function onDrawerChanged(): void {
  refreshLists()
}

function onFormSaved(): void {
  refreshLists()
  drawerRevision.value += 1
}

/* ------------------------------------------------------------------ */
/* 交互                                                                */
/* ------------------------------------------------------------------ */

function goList(): void {
  void router.push('/projects')
}

function openTask(id: number): void {
  activeTaskId.value = id
  drawerOpen.value = true
}

function openCreate(): void {
  formTask.value = null
  formDefaultStatus.value = 'TODO'
  formOpen.value = true
}

function openCreateFor(status: TaskStatus): void {
  formTask.value = null
  formDefaultStatus.value = status
  formOpen.value = true
}

function openEdit(task: TaskDto): void {
  formTask.value = task
  formOpen.value = true
}

function onNavClick(info: MenuInfo): void {
  tab.value = String(info.key)
}

const navItems = computed<MenuProps['items']>(() => [
  { key: 'board', icon: h(AppstoreOutlined), label: '看板' },
  { key: 'list', icon: h(BarsOutlined), label: '列表' },
  { key: 'gantt', icon: h(LineChartOutlined), label: '甘特' },
  { key: 'overview', icon: h(DashboardOutlined), label: '概况' },
])

const breadcrumbItems = computed(() => [
  {
    title: h('a', { class: 'crumb-link', onClick: goList }, '项目'),
  },
  { title: project.value?.name ?? '项目详情' },
])

/* ------------------------------------------------------------------ */
/* 页签内容                                                            */
/* ------------------------------------------------------------------ */

/**
 * 页签只负责导航，内容用 v-if 显式渲染（放在 Tabs 外面）。
 *
 * 之前是把内容写成 Tabs items 的 content 函数，Tabs 会缓存每个 key 的内容，
 * 父组件 version 自增后子组件拿不到新 props，新建/删除任务后看板不刷新，
 * 必须手动刷新页面才看得到。改成显式渲染后，props 变更与重新挂载都变得可预期。
 */
const tabNavItems = computed<TabsProps['items']>(() => [
  { key: 'board', label: '看板' },
  { key: 'list', label: '列表' },
  { key: 'gantt', label: '甘特' },
  { key: 'overview', label: '概况' },
])

/* ------------------------------------------------------------------ */
/* AI 拆解                                                             */
/* ------------------------------------------------------------------ */

const aiOpen = ref(false)
const aiRequirement = ref('')
const aiLoading = ref(false)
const aiApplying = ref(false)
const aiTasks = ref<AiBreakdownTask[]>([])

async function generateBreakdown(): Promise<void> {
  const requirement = aiRequirement.value.trim()
  if (!requirement) {
    message.warning('先描述一下需求，AI 才好拆')
    return
  }
  aiLoading.value = true
  try {
    const result = await http.post<AiBreakdownRes>('/ai/breakdown', {
      projectId: projectId.value,
      requirement,
      maxTasks: 8,
    })
    aiTasks.value = result.tasks ?? []
    if (!aiTasks.value.length) message.info('AI 没有给出拆解结果，换个描述再试试')
  } catch {
    aiTasks.value = []
  } finally {
    aiLoading.value = false
  }
}

async function applyBreakdown(): Promise<void> {
  if (!aiTasks.value.length) return
  aiApplying.value = true
  try {
    const result = await http.post<{ created: number }>('/ai/breakdown/apply', {
      projectId: projectId.value,
      tasks: aiTasks.value,
    })
    message.success(`已写入 ${result.created ?? aiTasks.value.length} 个任务`)
    aiOpen.value = false
    aiRequirement.value = ''
    aiTasks.value = []
    reload()
  } catch {
    // 响应拦截器已提示
  } finally {
    aiApplying.value = false
  }
}

onMounted(() => {
  void loadProject()
})

watch(projectId, () => {
  void loadProject()
})
</script>

<template>
  <div class="page detail-page">
    <div class="crumb-row">
      <a-button type="text" size="small" class="crumb-back" @click="goList">
        <ArrowLeftOutlined /> 项目列表
      </a-button>
      <a-breadcrumb :items="breadcrumbItems" class="crumb-trail" />
    </div>

    <a-spin :spinning="loading" description="正在加载项目…">
      <!-- 项目头 -->
      <div v-if="project" class="surface project-head">
        <div class="head-main">
          <div class="head-title-row">
            <span
              class="head-key"
              :style="{ color: accent, background: `${accent}14`, borderColor: `${accent}33` }"
            >
              {{ project.projectKey }}
            </span>
            <h1 class="head-name">{{ project.name }}</h1>
            <a-tag
              variant="filled"
              :color="statusOf(project.status).color"
              class="head-status"
            >
              {{ statusOf(project.status).label }}
            </a-tag>
          </div>

          <p class="head-desc">{{ project.description || '这个项目还没有描述' }}</p>

          <div class="head-meta">
            <span class="head-meta__item" :class="{ 'head-meta__item--overdue': dueOverdue }">
              <CalendarOutlined /> {{ dateRangeText }}
            </span>
            <span class="head-meta__item"><UserOutlined /> {{ project.ownerName }}</span>
            <span class="head-meta__item"><TeamOutlined /> {{ project.memberCount }} 位成员</span>
            <span v-if="stats" class="head-meta__item head-meta__item--warn">
              <WarningOutlined /> {{ stats.overdue }} 个逾期
            </span>
          </div>

          <div v-if="visibleMembers.length" class="head-avatars">
            <a-tooltip
              v-for="member in visibleMembers"
              :key="member.userId"
              :title="`${member.displayName} · ${member.taskCount} 个任务`"
            >
              <a-avatar
                :size="28"
                :style="{
                  backgroundColor: member.avatarColor || '#E2E8F0',
                  color: member.avatarColor ? '#fff' : '#64748B',
                  fontWeight: 600,
                  fontSize: '12px',
                }"
              >
                {{ member.displayName.slice(0, 1).toUpperCase() }}
              </a-avatar>
            </a-tooltip>
            <span v-if="restMemberCount" class="head-avatars__more">+{{ restMemberCount }}</span>
          </div>
        </div>

        <div class="head-side">
          <div class="head-progress">
            <div class="head-progress__top">
              <span>整体进度</span>
              <strong>{{ project.progress }}%</strong>
            </div>
            <a-progress
              :percent="project.progress"
              size="small"
              :show-info="false"
              :stroke-color="accent"
            />
            <div class="head-progress__hint">
              {{ project.doneCount }} / {{ project.taskCount }} 个任务已完成
            </div>
          </div>

          <div class="head-actions">
            <a-button type="primary" @click="openCreate">
              <PlusOutlined /> 新建任务
            </a-button>
            <a-button @click="aiOpen = true">
              <ThunderboltOutlined /> AI 拆解
            </a-button>
            <a-tooltip title="刷新项目与任务数据">
              <a-button class="head-actions__icon" @click="reload">
                <ReloadOutlined />
              </a-button>
            </a-tooltip>
          </div>
        </div>
      </div>

      <!-- 主体：项目内导航 + 页签 -->
      <div v-if="project" class="detail-body">
        <aside class="surface detail-nav">
          <a-menu
            mode="inline"
            class="nav-menu"
            :items="navItems"
            :selected-keys="[tab]"
            @click="onNavClick"
          />
          <div class="nav-foot">
            <a-button type="text" block size="small" @click="settingsOpen = true">
              <SettingOutlined /> 项目设置
            </a-button>
          </div>
        </aside>

        <main class="surface detail-main">
          <a-tabs v-model:active-key="tab" :items="tabNavItems" class="detail-tabs" />

          <div v-if="project" class="detail-tab-body">
            <TaskBoard
              v-if="tab === 'board'"
              :project-id="projectId"
              :version="version"
              @open="openTask"
              @create="openCreateFor"
            />
            <TaskListView
              v-else-if="tab === 'list'"
              :project-id="projectId"
              :version="version"
              @open="openTask"
            />
            <TaskGantt
              v-else-if="tab === 'gantt'"
              :project-id="projectId"
              :version="version"
              @open="openTask"
            />
            <div v-else class="overview-stack">
              <MilestonePanel :project-id="projectId" :version="version" @changed="reload" />
              <SprintPanel :project-id="projectId" :version="version" @changed="reload" />
              <WorklogPanel :project-id="projectId" :version="version" />
            </div>
          </div>
        </main>
      </div>

      <div v-else-if="!loading && failed" class="surface empty-block">
        <a-empty description="项目不存在，或你没有访问权限">
          <a-button type="primary" @click="goList">返回项目列表</a-button>
        </a-empty>
      </div>
    </a-spin>

    <TaskDrawer
      v-model:open="drawerOpen"
      :task-id="activeTaskId"
      :project-id="projectId"
      :members="members"
      :revision="drawerRevision"
      @changed="onDrawerChanged"
      @open="openTask"
      @edit="openEdit"
    />

    <TaskFormModal
      v-model:open="formOpen"
      :project-id="projectId"
      :task="formTask"
      :default-status="formDefaultStatus"
      @saved="onFormSaved"
    />

    <a-drawer v-model:open="settingsOpen" title="项目设置" size="large" destroy-on-hidden>
      <ProjectSettingsPanel
        v-if="project"
        :project-id="projectId"
        :project="project"
        :version="version"
        @updated="reload"
      />
    </a-drawer>

    <a-modal
      v-model:open="aiOpen"
      title="AI 拆解需求"
      width="720px"
      :footer="null"
      destroy-on-hidden
    >
      <p class="ai-hint">
        把需求原文贴进来，AI 会给出任务与子任务建议；确认后一次性写入项目（POST /ai/breakdown）。
      </p>
      <a-textarea
        v-model:value="aiRequirement"
        :rows="4"
        :maxlength="2000"
        show-count
        placeholder="例如：支持项目内的甘特图与里程碑管理，可以按迭代查看任务排期…"
      />
      <div class="ai-actions">
        <a-button
          type="primary"
          :loading="aiLoading"
          :disabled="!aiRequirement.trim()"
          @click="generateBreakdown"
        >
          <ThunderboltOutlined /> 生成拆解建议
        </a-button>
        <a-button v-if="aiTasks.length" :loading="aiApplying" @click="applyBreakdown">
          写入项目（{{ aiTasks.length }} 个任务）
        </a-button>
      </div>

      <ul v-if="aiTasks.length" class="ai-list">
        <li v-for="(item, index) in aiTasks" :key="`${index}-${item.title}`" class="ai-item">
          <span class="ai-item__index">{{ index + 1 }}</span>
          <div class="ai-item__body">
            <p class="ai-item__title">{{ item.title }}</p>
            <p class="ai-item__meta">
              {{ item.priority || 'MEDIUM' }} · 预估 {{ item.estimateHours ?? '—' }} 小时 ·
              {{ item.subtasks?.length ?? 0 }} 个子任务
            </p>
            <p v-if="item.description" class="ai-item__desc">{{ item.description }}</p>
          </div>
        </li>
      </ul>
      <a-empty v-else-if="!aiLoading" description="生成后会在这里预览，确认无误再写入项目" />
    </a-modal>
  </div>
</template>

<style scoped>
.detail-page {
  display: flex;
  flex-direction: column;
  gap: var(--astra-gap);
}

.crumb-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: -6px;
}

.crumb-back {
  color: var(--astra-text-secondary);
  font-size: 12.5px;
  padding-inline: 6px;
}

.crumb-trail {
  font-size: 12.5px;
}

:deep(.crumb-link) {
  color: var(--astra-text-muted);
  font-size: 12.5px;
}

:deep(.crumb-link:hover) {
  color: var(--astra-primary);
}

/* ---------------- 项目头 ---------------- */
.project-head {
  display: flex;
  align-items: stretch;
  justify-content: space-between;
  gap: var(--astra-gap-lg);
  padding: 20px 22px;
  flex-wrap: wrap;
}

.head-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.head-title-row {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.head-key {
  display: inline-flex;
  align-items: center;
  height: 24px;
  padding: 0 9px;
  border-radius: 7px;
  border: 1px solid transparent;
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0.05em;
}

.head-name {
  margin: 0;
  font-size: 21px;
  font-weight: 650;
  letter-spacing: -0.015em;
  color: var(--astra-text);
  line-height: 1.35;
}

.head-status {
  margin-inline-end: 0;
  font-size: 11.5px;
  font-weight: 550;
}

.head-desc {
  margin: 0;
  font-size: 13px;
  line-height: 1.65;
  color: var(--astra-text-muted);
  max-width: 720px;
}

.head-meta {
  display: flex;
  align-items: center;
  gap: 16px;
  flex-wrap: wrap;
  font-size: 12.5px;
  color: var(--astra-text-secondary);
}

.head-meta__item {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-variant-numeric: tabular-nums;
}

.head-meta__item--overdue {
  color: var(--astra-danger);
  font-weight: 600;
}

.head-meta__item--warn {
  color: var(--astra-warning);
}

.head-avatars {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 2px;
}

.head-avatars__more {
  font-size: 11.5px;
  color: var(--astra-text-muted);
  font-weight: 600;
}

.head-side {
  flex: 0 0 288px;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  gap: 14px;
}

.head-progress {
  background: #f8f9fd;
  border: 1px solid var(--astra-border);
  border-radius: var(--astra-radius);
  padding: 12px 14px;
}

.head-progress__top {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  font-size: 12px;
  color: var(--astra-text-muted);
  margin-bottom: 2px;
}

.head-progress__top strong {
  font-size: 16px;
  font-weight: 680;
  color: var(--astra-text);
  letter-spacing: -0.01em;
}

.head-progress__hint {
  font-size: 11.5px;
  color: var(--astra-text-muted);
  margin-top: 2px;
}

.head-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.head-actions__icon {
  color: var(--astra-text-secondary);
}

/* ---------------- 导航 + 页签 ---------------- */
.detail-body {
  display: flex;
  align-items: flex-start;
  gap: var(--astra-gap);
}

.detail-nav {
  flex: 0 0 172px;
  padding: 8px 6px;
  position: sticky;
  top: 80px;
}

.nav-foot {
  padding: 6px 4px 2px;
  border-top: 1px solid var(--astra-border);
  margin-top: 6px;
}

:deep(.nav-menu.ant-menu) {
  border-inline-end: none;
  background: transparent;
  font-size: 13px;
}

:deep(.nav-menu .ant-menu-item) {
  height: 34px;
  line-height: 34px;
  margin: 2px 0;
  width: 100%;
  border-radius: 8px;
  color: var(--astra-text-secondary);
}

:deep(.nav-menu .ant-menu-item-selected) {
  background: var(--astra-primary-soft);
  color: var(--astra-primary);
  font-weight: 600;
}

.detail-main {
  flex: 1;
  min-width: 0;
  padding: 4px 16px 16px;
}

:deep(.detail-tabs > .ant-tabs-nav) {
  margin-bottom: 12px;
}

:deep(.detail-tabs > .ant-tabs-nav .ant-tabs-tab) {
  font-size: 13.5px;
  padding: 10px 2px;
}

.detail-tab-body {
  min-height: 420px;
}

.overview-stack {
  display: flex;
  flex-direction: column;
  gap: var(--astra-gap);
}

.panel-missing {
  border: 1px dashed var(--astra-border);
  border-radius: var(--astra-radius);
  padding: 28px 20px;
  text-align: center;
  background: #fbfbfe;
}

.panel-missing__title {
  margin: 0;
  font-size: 13px;
  font-weight: 600;
  color: var(--astra-text-secondary);
}

.panel-missing__sub {
  margin: 4px 0 0;
  font-size: 12px;
  color: var(--astra-text-muted);
}

.empty-block {
  padding: 64px 0;
  border-style: dashed;
}

/* ---------------- AI 拆解 ---------------- */
.ai-hint {
  margin: 0 0 10px;
  font-size: 12.5px;
  color: var(--astra-text-muted);
}

.ai-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 12px 0;
}

.ai-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 8px;
  max-height: 320px;
  overflow-y: auto;
}

.ai-item {
  display: flex;
  gap: 10px;
  padding: 10px 12px;
  border: 1px solid var(--astra-border);
  border-radius: var(--astra-radius-sm);
  background: #fff;
}

.ai-item__index {
  flex: 0 0 22px;
  width: 22px;
  height: 22px;
  border-radius: 50%;
  background: var(--astra-primary-soft);
  color: var(--astra-primary);
  font-size: 11.5px;
  font-weight: 700;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.ai-item__body {
  min-width: 0;
}

.ai-item__title {
  margin: 0;
  font-size: 13px;
  font-weight: 600;
  color: var(--astra-text);
}

.ai-item__meta {
  margin: 3px 0 0;
  font-size: 11.5px;
  color: var(--astra-text-muted);
}

.ai-item__desc {
  margin: 4px 0 0;
  font-size: 12px;
  line-height: 1.6;
  color: var(--astra-text-secondary);
}

@media (max-width: 1100px) {
  .head-side {
    flex: 1 1 100%;
  }

  .detail-nav {
    display: none;
  }
}

@media (max-width: 720px) {
  .project-head {
    padding: 16px;
  }

  .head-name {
    font-size: 18px;
  }

  .detail-main {
    padding: 4px 10px 12px;
  }
}
</style>
