<script setup lang="ts">
/**
 * 新建 / 编辑任务弹窗。
 * 日期在表单里用 dayjs 对象（a-range-picker），提交时转 'YYYY-MM-DD' 字符串。
 */
import { computed, reactive, ref, watch } from 'vue'
import { message, type FormInstance } from 'antdv-next'
import dayjs, { type Dayjs } from 'dayjs'
import http from '@/api/http'
import * as taskApi from '@/api/task'
import * as projectApi from '@/api/project'
import type {
  CreateTaskPayload,
  LabelDto,
  ProjectMemberDto,
  TaskDto,
  TaskPriority,
  TaskStatus,
  TaskType,
  UpdateTaskPayload,
} from '@/types'

const props = withDefaults(
  defineProps<{
    open: boolean
    projectId: number
    /** 传入则为编辑模式 */
    task?: TaskDto | null
    /** 新建时预选的状态（看板列头「+」会传） */
    defaultStatus?: TaskStatus
  }>(),
  { task: null, defaultStatus: 'TODO' },
)

const emit = defineEmits<{
  'update:open': [open: boolean]
  saved: [task: TaskDto]
}>()

const visible = computed<boolean>({
  get: () => props.open,
  set: (value) => emit('update:open', value),
})

const formRef = ref<FormInstance>()
const saving = ref(false)
const loadingOptions = ref(false)

const members = ref<ProjectMemberDto[]>([])
const labels = ref<LabelDto[]>([])
const parentTasks = ref<TaskDto[]>([])

const isEdit = computed(() => Boolean(props.task))

const form = reactive({
  title: '',
  description: '',
  status: 'TODO' as TaskStatus,
  priority: 'MEDIUM' as TaskPriority,
  type: 'TASK' as TaskType,
  assigneeId: undefined as number | undefined,
  parentId: undefined as number | undefined,
  estimateHours: null as number | null,
  labelIds: [] as number[],
  range: null as [Dayjs, Dayjs] | null,
})

const rules = {
  title: [
    { required: true, message: '请填写任务标题', trigger: 'blur' },
    { max: 300, message: '任务标题不能超过 300 字', trigger: 'blur' },
  ],
}

const statusOptions: { label: string; value: TaskStatus }[] = [
  { label: '待办', value: 'TODO' },
  { label: '进行中', value: 'IN_PROGRESS' },
  { label: '待评审', value: 'REVIEW' },
  { label: '已完成', value: 'DONE' },
  { label: '已取消', value: 'CANCELLED' },
]

const priorityOptions: { label: string; value: TaskPriority }[] = [
  { label: '低', value: 'LOW' },
  { label: '中', value: 'MEDIUM' },
  { label: '高', value: 'HIGH' },
  { label: '紧急', value: 'URGENT' },
]

const typeOptions: { label: string; value: TaskType }[] = [
  { label: '任务', value: 'TASK' },
  { label: '缺陷', value: 'BUG' },
  { label: '需求', value: 'STORY' },
  { label: '史诗', value: 'EPIC' },
]

const memberOptions = computed(() =>
  members.value.map((member) => ({
    label: `${member.displayName}${member.role ? ` · ${member.role}` : ''}`,
    value: member.userId,
  })),
)

const labelOptions = computed(() =>
  labels.value.map((label) => ({ label: label.name, value: label.id })),
)

const parentOptions = computed(() =>
  parentTasks.value
    .filter((item) => item.id !== props.task?.id)
    .map((item) => ({ label: `${item.taskKey} ${item.title}`, value: item.id })),
)

function fillForm(): void {
  const task = props.task
  form.title = task?.title ?? ''
  form.description = task?.description ?? ''
  form.status = task?.status ?? props.defaultStatus
  form.priority = task?.priority ?? 'MEDIUM'
  form.type = task?.type ?? 'TASK'
  form.assigneeId = task?.assigneeId ?? undefined
  form.parentId = task?.parentId ?? undefined
  form.estimateHours = task?.estimateHours ?? null
  form.labelIds = task?.labels?.map((label) => label.id) ?? []

  const start = task?.startDate ? dayjs(task.startDate) : null
  const due = task?.dueDate ? dayjs(task.dueDate) : null
  if (start && due) form.range = [start, due]
  else if (start) form.range = [start, start]
  else if (due) form.range = [due, due]
  else form.range = null

  formRef.value?.clearValidate()
}

async function loadOptions(): Promise<void> {
  loadingOptions.value = true
  try {
    const [memberList, labelList, taskPage] = await Promise.all([
      projectApi.listProjectMembers(props.projectId).catch(() => [] as ProjectMemberDto[]),
      http.get<LabelDto[]>('/labels').catch(() => [] as LabelDto[]),
      taskApi
        .listProjectTasks(props.projectId, { page: 0, size: 100 })
        .catch(() => ({ items: [], total: 0, page: 0, size: 0 })),
    ])
    members.value = memberList
    labels.value = labelList
    parentTasks.value = taskPage.items ?? []
  } finally {
    loadingOptions.value = false
  }
}

async function prepare(): Promise<void> {
  fillForm()
  await loadOptions()
}

async function submit(): Promise<void> {
  try {
    await formRef.value?.validate()
  } catch {
    return
  }
  saving.value = true
  try {
    const payload: CreateTaskPayload = {
      title: form.title.trim(),
      description: form.description.trim() || undefined,
      status: form.status,
      priority: form.priority,
      type: form.type,
      assigneeId: form.assigneeId ?? undefined,
      parentId: form.parentId ?? undefined,
      startDate: form.range?.[0]?.format('YYYY-MM-DD'),
      dueDate: form.range?.[1]?.format('YYYY-MM-DD'),
      estimateHours: form.estimateHours ?? undefined,
      labelIds: [...form.labelIds],
    }
    const saved = props.task
      ? await taskApi.updateTask(props.task.id, payload as UpdateTaskPayload)
      : await taskApi.createTask(props.projectId, payload)
    message.success(
      props.task ? `任务 ${saved.taskKey} 已更新` : `任务 ${saved.taskKey} 创建成功`,
    )
    emit('saved', saved)
    emit('update:open', false)
  } catch {
    // 响应拦截器已提示
  } finally {
    saving.value = false
  }
}

function onCancel(): void {
  emit('update:open', false)
}

watch(
  () => props.open,
  (open) => {
    if (open) void prepare()
  },
)

watch(
  () => props.task,
  () => {
    if (props.open) fillForm()
  },
)
</script>

<template>
  <a-modal
    v-model:open="visible"
    :title="isEdit ? '编辑任务' : '新建任务'"
    :ok-text="isEdit ? '保存修改' : '创建任务'"
    cancel-text="取消"
    width="680px"
    destroy-on-hidden
    :confirm-loading="saving"
    @ok="submit"
    @cancel="onCancel"
  >
    <a-form ref="formRef" :model="form" :rules="rules" layout="vertical" class="task-form">
      <a-form-item label="任务标题" name="title">
        <a-input
          v-model:value="form.title"
          placeholder="一句话写清楚要做什么，例如：项目详情页看板拖拽"
          :maxlength="300"
          show-count
        />
      </a-form-item>

      <a-form-item label="任务描述" name="description">
        <a-textarea
          v-model:value="form.description"
          placeholder="补充背景、验收标准、复现步骤等"
          :rows="3"
          :maxlength="2000"
          show-count
        />
      </a-form-item>

      <div class="form-grid form-grid--3">
        <a-form-item label="状态" name="status">
          <a-select v-model:value="form.status" :options="statusOptions" />
        </a-form-item>
        <a-form-item label="优先级" name="priority">
          <a-select v-model:value="form.priority" :options="priorityOptions" />
        </a-form-item>
        <a-form-item label="类型" name="type">
          <a-select v-model:value="form.type" :options="typeOptions" />
        </a-form-item>
      </div>

      <div class="form-grid">
        <a-form-item label="负责人" name="assigneeId">
          <a-select
            v-model:value="form.assigneeId"
            :options="memberOptions"
            :loading="loadingOptions"
            placeholder="选择负责人"
            allow-clear
            show-search
            option-filter-prop="label"
          />
        </a-form-item>
        <a-form-item label="父任务" name="parentId" extra="可选，用于拆子任务">
          <a-select
            v-model:value="form.parentId"
            :options="parentOptions"
            :loading="loadingOptions"
            placeholder="不挂在其它任务下"
            allow-clear
            show-search
            option-filter-prop="label"
          />
        </a-form-item>
      </div>

      <div class="form-grid">
        <a-form-item label="起止日期" name="range">
          <a-range-picker
            v-model:value="form.range"
            class="form-range"
            :placeholder="['开始日期', '截止日期']"
            :presets="[
              { label: '今天', value: [dayjs(), dayjs()] },
              { label: '本周', value: [dayjs().startOf('week'), dayjs().endOf('week')] },
              { label: '未来 7 天', value: [dayjs(), dayjs().add(7, 'day')] },
            ]"
          />
        </a-form-item>
        <a-form-item label="预估工时（小时）" name="estimateHours">
          <a-input-number
            v-model:value="form.estimateHours"
            class="form-number"
            :min="0"
            :max="999"
            :step="0.5"
            :precision="1"
            placeholder="例如 8"
          />
        </a-form-item>
      </div>

      <a-form-item label="标签" name="labelIds" extra="标签由工作区统一维护，可在设置里管理">
        <a-select
          v-model:value="form.labelIds"
          mode="multiple"
          :options="labelOptions"
          :loading="loadingOptions"
          placeholder="选择标签"
          option-filter-prop="label"
        >
          <template #option="{ label, value: labelValue }">
            <span class="label-option">
              <i
                class="label-option__dot"
                :style="{ background: labels.find((item) => item.id === labelValue)?.color || '#CBD5E1' }"
              ></i>
              {{ label }}
            </span>
          </template>
        </a-select>
      </a-form-item>
    </a-form>
  </a-modal>
</template>

<style scoped>
.task-form {
  margin-top: 6px;
}

.form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 12px;
}

.form-grid--3 {
  grid-template-columns: repeat(3, minmax(0, 1fr));
}

.form-range,
.form-number {
  width: 100%;
}

.label-option {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.label-option__dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  display: inline-block;
}

:deep(.ant-form-item) {
  margin-bottom: 16px;
}

:deep(.ant-form-item-label > label) {
  font-size: 13px;
  font-weight: 550;
  color: var(--astra-text-secondary);
}

@media (max-width: 640px) {
  .form-grid,
  .form-grid--3 {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
