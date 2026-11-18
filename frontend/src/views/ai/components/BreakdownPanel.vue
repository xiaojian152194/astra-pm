<script setup lang="ts">
/**
 * 需求拆解面板：选项目 + 粘贴需求 → /ai/breakdown → 可编辑两级树 → /ai/breakdown/apply 落库。
 * 拆解结果不入库，所以这里的所有编辑都只在本地草稿上生效。
 */
import { computed, ref } from 'vue'
import { message } from 'antdv-next'
import { MinusCircleOutlined, PlusOutlined, ThunderboltOutlined } from '@antdv-next/icons'
import * as aiApi from '@/api/ai'
import type { ProjectDto, TaskPriority } from '@/types'
import type {
  BreakdownDraftSubtask,
  BreakdownDraftTask,
  BreakdownTask,
} from '@/types/ai'

const props = defineProps<{
  projects: ProjectDto[]
  /** 模型是否已配置；false 时顶部给黄色提示 */
  configured?: boolean
}>()

const projectId = ref<number | null>(null)
const requirement = ref('')
const generating = ref(false)
const applying = ref(false)
const tasks = ref<BreakdownDraftTask[]>([])
const error = ref<string | null>(null)
const applied = ref<{ count: number; projectId: number } | null>(null)

let seq = 0

const projectOptions = computed(() =>
  props.projects.map((item) => ({
    label: `${item.name}（${item.projectKey}）`,
    value: item.id,
  })),
)

const priorityOptions: { label: string; value: TaskPriority }[] = [
  { label: '低', value: 'LOW' },
  { label: '中', value: 'MEDIUM' },
  { label: '高', value: 'HIGH' },
  { label: '紧急', value: 'URGENT' },
]

const totalCount = computed(() => {
  let count = 0
  for (const task of tasks.value) {
    if (!task.title.trim()) continue
    count += 1
    for (const sub of task.subtasks) {
      if (sub.title.trim()) count += 1
    }
  }
  return count
})

const canGenerate = computed(() => Boolean(projectId.value) && Boolean(requirement.value.trim()))

/* ------------------------------------------------------------------ */
/* 草稿                                                                */
/* ------------------------------------------------------------------ */

function nextKey(prefix: string): string {
  seq += 1
  return `${prefix}-${seq}`
}

function normalizePriority(raw?: string | null): TaskPriority {
  const value = (raw ?? '').trim().toUpperCase()
  if (value === 'LOW' || value === 'HIGH' || value === 'URGENT' || value === 'MEDIUM') return value
  return 'MEDIUM'
}

function toHours(value: unknown): number | null {
  if (value === null || value === undefined || value === '') return null
  const num = Number(value)
  return Number.isFinite(num) ? num : null
}

function toDraft(task: BreakdownTask): BreakdownDraftTask {
  return {
    key: nextKey('task'),
    title: task.title ?? '',
    description: task.description ?? '',
    priority: normalizePriority(task.priority),
    estimateHours: task.estimateHours ?? null,
    subtasks: (task.subtasks ?? []).map((sub) => ({
      key: nextKey('sub'),
      title: sub.title ?? '',
      estimateHours: sub.estimateHours ?? null,
    })),
  }
}

function addTask(): void {
  tasks.value.push({
    key: nextKey('task'),
    title: '',
    description: '',
    priority: 'MEDIUM',
    estimateHours: null,
    subtasks: [],
  })
}

function removeTask(index: number): void {
  tasks.value.splice(index, 1)
}

function addSubtask(task: BreakdownDraftTask): void {
  task.subtasks.push({ key: nextKey('sub'), title: '', estimateHours: null })
}

function removeSubtask(task: BreakdownDraftTask, index: number): void {
  task.subtasks.splice(index, 1)
}

function onProjectChange(value: unknown): void {
  if (value === null || value === undefined || value === '') {
    projectId.value = null
    return
  }
  const next = Number(value)
  projectId.value = Number.isFinite(next) ? next : null
}

function setPriority(task: BreakdownDraftTask, value: unknown): void {
  task.priority = normalizePriority(typeof value === 'string' ? value : String(value ?? ''))
}

function setTaskHours(task: BreakdownDraftTask, value: unknown): void {
  task.estimateHours = toHours(value)
}

function setSubtaskHours(sub: BreakdownDraftSubtask, value: unknown): void {
  sub.estimateHours = toHours(value)
}

/* ------------------------------------------------------------------ */
/* 请求                                                                */
/* ------------------------------------------------------------------ */

function errorText(cause: unknown): string {
  if (cause instanceof Error && cause.message) return cause.message
  return '请求失败，请稍后重试'
}

async function generate(): Promise<void> {
  if (!projectId.value) {
    message.warning('先选择要拆解的项目')
    return
  }
  const text = requirement.value.trim()
  if (!text) {
    message.warning('把需求原文粘贴进来')
    return
  }
  generating.value = true
  error.value = null
  applied.value = null
  try {
    const result = await aiApi.breakdown({ projectId: projectId.value, requirement: text, maxTasks: 10 })
    tasks.value = (result.tasks ?? []).map(toDraft)
    if (!tasks.value.length) {
      message.warning('模型没有给出可用的拆解，补充下需求细节再试')
    } else {
      message.success(`拆解出 ${tasks.value.length} 个任务，可直接编辑后落库`)
    }
  } catch (cause) {
    error.value = errorText(cause)
  } finally {
    generating.value = false
  }
}

function toPayload(): BreakdownTask[] {
  return tasks.value
    .filter((task) => Boolean(task.title.trim()))
    .map((task) => ({
      title: task.title.trim(),
      description: task.description.trim() || null,
      priority: task.priority,
      estimateHours: task.estimateHours,
      subtasks: task.subtasks
        .filter((sub) => Boolean(sub.title.trim()))
        .map((sub) => ({ title: sub.title.trim(), estimateHours: sub.estimateHours })),
    }))
}

async function apply(): Promise<void> {
  if (!projectId.value) {
    message.warning('先选择要落库的项目')
    return
  }
  const payload = toPayload()
  if (!payload.length) {
    message.warning('至少保留一个任务标题')
    return
  }
  applying.value = true
  error.value = null
  try {
    const result = await aiApi.applyBreakdown({ projectId: projectId.value, tasks: payload })
    applied.value = { count: result.created, projectId: projectId.value }
    message.success(`已创建 ${result.created} 个任务`)
  } catch (cause) {
    error.value = errorText(cause)
  } finally {
    applying.value = false
  }
}
</script>

<template>
  <div class="bd astra-scroll">
    <div class="bd__intro">
      <h3 class="bd__title">需求拆解</h3>
      <p class="bd__sub">
        选一个项目、把需求原文贴进来，AI 会拆成「父任务 + 子任务」的两级结构；你可以先改标题、优先级、工时，再一键落库。
      </p>
    </div>

    <a-alert
      v-if="configured === false"
      type="warning"
      show-icon
      class="bd__alert"
      title="模型尚未配置"
      description="拆解依赖大模型，先在设置页填写 LLM 的 baseUrl / API Key / 模型名，再回来生成。"
    >
      <template #action>
        <router-link to="/settings">
          <a-button size="small" type="primary" ghost>去设置</a-button>
        </router-link>
      </template>
    </a-alert>

    <div class="bd__form">
      <div class="bd__row">
        <span class="bd__label">项目</span>
        <a-select
          class="bd__project"
          placeholder="选择要落库的项目"
          :value="projectId ?? undefined"
          :options="projectOptions"
          show-search
          option-filter-prop="label"
          @change="onProjectChange"
        />
      </div>

      <div class="bd__row bd__row--block">
        <span class="bd__label">需求原文</span>
        <a-textarea
          v-model:value="requirement"
          class="bd__req"
          :auto-size="{ minRows: 4, maxRows: 10 }"
          :maxlength="4000"
          show-count
          placeholder="例如：12 月要上线移动端，支持离线缓存、消息推送、企业微信打通；验收标准是……"
        />
      </div>

      <div class="bd__actions">
        <span class="bd__tip">生成结果最多 10 个父任务，子任务可自由增删</span>
        <a-button type="primary" :loading="generating" :disabled="!canGenerate" @click="generate">
          <ThunderboltOutlined v-if="!generating" /> 生成拆解
        </a-button>
      </div>
    </div>

    <a-alert
      v-if="error"
      type="error"
      show-icon
      class="bd__alert"
      :title="error"
      @close="error = null"
    />

    <a-skeleton v-if="generating" active :paragraph="{ rows: 8 }" class="bd__loading" />

    <template v-else-if="tasks.length">
      <div class="bd__list">
        <div v-for="(task, taskIndex) in tasks" :key="task.key" class="node">
          <div class="node__head">
            <span class="node__index">{{ taskIndex + 1 }}</span>
            <a-input v-model:value="task.title" class="node__title" placeholder="任务标题" :maxlength="120" />
            <a-select
              class="node__priority"
              size="small"
              :value="task.priority"
              :options="priorityOptions"
              @change="(value: unknown) => setPriority(task, value)"
            />
            <a-input-number
              class="node__hours"
              size="small"
              :value="task.estimateHours ?? undefined"
              :min="0"
              :max="999"
              :step="0.5"
              :precision="1"
              placeholder="工时"
              @update:value="(value: unknown) => setTaskHours(task, value)"
            />
            <span class="node__unit">h</span>
            <a-tooltip title="删除这个任务">
              <a-button type="text" size="small" danger @click="removeTask(taskIndex)">
                <MinusCircleOutlined />
              </a-button>
            </a-tooltip>
          </div>

          <a-textarea
            v-model:value="task.description"
            class="node__desc"
            :auto-size="{ minRows: 1, maxRows: 3 }"
            placeholder="描述（可选）"
            :maxlength="1000"
          />

          <div class="node__subs">
            <div v-for="(sub, subIndex) in task.subtasks" :key="sub.key" class="sub">
              <span class="sub__dash">└</span>
              <a-input v-model:value="sub.title" class="sub__title" size="small" placeholder="子任务标题" :maxlength="120" />
              <a-input-number
                class="sub__hours"
                size="small"
                :value="sub.estimateHours ?? undefined"
                :min="0"
                :max="999"
                :step="0.5"
                :precision="1"
                placeholder="工时"
                @update:value="(value: unknown) => setSubtaskHours(sub, value)"
              />
              <span class="node__unit">h</span>
              <a-button type="text" size="small" danger @click="removeSubtask(task, subIndex)">
                <MinusCircleOutlined />
              </a-button>
            </div>

            <a-button type="dashed" size="small" block class="node__add" @click="addSubtask(task)">
              <PlusOutlined /> 添加子任务
            </a-button>
          </div>
        </div>
      </div>

      <div class="bd__footer">
        <a-button @click="addTask"><PlusOutlined /> 添加任务</a-button>
        <div class="bd__footer-right">
          <span class="bd__count">共 {{ totalCount }} 个任务</span>
          <a-button type="primary" :loading="applying" :disabled="!totalCount" @click="apply">
            一键创建 {{ totalCount }} 个任务
          </a-button>
        </div>
      </div>

      <a-alert
        v-if="applied"
        type="success"
        show-icon
        class="bd__alert"
        :title="`已在项目中创建 ${applied.count} 个任务`"
      >
        <template #description>
          <router-link :to="`/projects/${applied.projectId}`" class="bd__link">
            去项目详情看看 →
          </router-link>
        </template>
      </a-alert>
    </template>

    <a-empty
      v-else
      class="bd__empty"
      description="还没有拆解结果：选好项目、粘贴需求，点「生成拆解」"
    />
  </div>
</template>

<style scoped>
.bd {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 18px 22px 24px;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.bd__intro {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.bd__title {
  margin: 0;
  font-size: 15px;
  font-weight: 650;
  color: var(--astra-text);
}

.bd__sub {
  margin: 0;
  font-size: 12.5px;
  line-height: 1.6;
  color: var(--astra-text-muted);
  max-width: 720px;
}

.bd__alert {
  border-radius: 10px;
}

.bd__form {
  border: 1px solid var(--astra-border);
  border-radius: 12px;
  background: #fff;
  padding: 14px 16px 12px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.bd__row {
  display: flex;
  align-items: center;
  gap: 10px;
}

.bd__row--block {
  align-items: flex-start;
}

.bd__label {
  flex: 0 0 62px;
  font-size: 12.5px;
  font-weight: 550;
  color: var(--astra-text-secondary);
  padding-top: 6px;
}

.bd__project {
  width: 280px;
  max-width: 100%;
}

.bd__req {
  flex: 1;
  min-width: 0;
}

.bd__actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.bd__tip {
  font-size: 11.5px;
  color: var(--astra-text-muted);
}

.bd__loading {
  border: 1px solid var(--astra-border);
  border-radius: 12px;
  background: #fff;
  padding: 20px;
}

/* ---------- 可编辑树 ---------- */
.bd__list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.node {
  border: 1px solid var(--astra-border);
  border-radius: 12px;
  background: #fff;
  padding: 12px 14px;
  display: flex;
  flex-direction: column;
  gap: 8px;
  transition: border-color 0.16s ease, box-shadow 0.16s ease;
}

.node:hover {
  border-color: #d7dcf2;
  box-shadow: 0 10px 22px -20px rgba(15, 23, 42, 0.8);
}

.node__head {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.node__index {
  flex: 0 0 22px;
  width: 22px;
  height: 22px;
  border-radius: 7px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  background: var(--astra-primary-soft);
  color: var(--astra-primary);
  font-size: 11.5px;
  font-weight: 650;
}

.node__title {
  flex: 1;
  min-width: 200px;
  font-weight: 550;
}

.node__priority {
  width: 92px;
  flex: 0 0 auto;
}

.node__hours {
  width: 92px;
  flex: 0 0 auto;
}

.node__unit {
  font-size: 11.5px;
  color: var(--astra-text-muted);
}

.node__desc {
  margin-left: 30px;
}

.node__subs {
  margin-left: 30px;
  padding-left: 12px;
  border-left: 1px dashed #e2e6f2;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.sub {
  display: flex;
  align-items: center;
  gap: 8px;
}

.sub__dash {
  flex: 0 0 auto;
  color: #c3cad9;
  font-size: 12px;
}

.sub__title {
  flex: 1;
  min-width: 120px;
}

.sub__hours {
  width: 92px;
  flex: 0 0 auto;
}

.node__add {
  margin-top: 2px;
  color: var(--astra-text-secondary);
}

/* ---------- 底部 ---------- */
.bd__footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  padding: 12px 14px;
  border: 1px solid var(--astra-border);
  border-radius: 12px;
  background: #fff;
  position: sticky;
  bottom: 0;
  z-index: 2;
}

.bd__footer-right {
  display: flex;
  align-items: center;
  gap: 12px;
}

.bd__count {
  font-size: 12.5px;
  color: var(--astra-text-muted);
}

.bd__link {
  color: var(--astra-primary);
  font-size: 12.5px;
  text-decoration: none;
}

.bd__link:hover {
  text-decoration: underline;
}

.bd__empty {
  background: #fff;
  border: 1px dashed var(--astra-border);
  border-radius: 12px;
  padding: 44px 0;
}

@media (max-width: 720px) {
  .bd__row {
    flex-direction: column;
    align-items: stretch;
  }

  .bd__label {
    padding-top: 0;
  }

  .bd__project {
    width: 100%;
  }
}
</style>
