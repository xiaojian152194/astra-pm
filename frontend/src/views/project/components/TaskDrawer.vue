<script setup lang="ts">
/**
 * 任务详情抽屉：左侧标题 / 描述 / 子任务 / 附件 / 评论，右侧属性区。
 * 属性改动即时保存（PUT /tasks/{id}），评论提交后局部刷新（不整页 reload）。
 */
import { computed, nextTick, reactive, ref, watch } from 'vue'
import { Modal, message } from 'antdv-next'
import {
  DeleteOutlined,
  DownloadOutlined,
  EditOutlined,
  FieldTimeOutlined,
  PaperClipOutlined,
  SendOutlined,
  SubnodeOutlined,
  UploadOutlined,
} from '@antdv-next/icons'
import dayjs, { type Dayjs } from 'dayjs'
import http from '@/api/http'
import * as taskApi from '@/api/task'
import * as attachmentApi from '@/api/attachment'
import type {
  CommentDto,
  LabelDto,
  ProjectMemberDto,
  TaskDetail,
  TaskDto,
  TaskPriority,
  TaskStatus,
  TaskType,
  UpdateTaskPayload,
} from '@/types'
import type { AttachmentDto, CreateWorklogPayload } from '@/types/task-extra'

const props = withDefaults(
  defineProps<{
    open: boolean
    taskId: number | null
    projectId: number
    members?: ProjectMemberDto[]
    /** 外部（编辑弹窗）改动后自增，触发重新拉详情 */
    revision?: number
  }>(),
  { taskId: null, members: () => [], revision: 0 },
)

const emit = defineEmits<{
  'update:open': [open: boolean]
  /** 任务被改动，父级刷新看板/列表/项目头 */
  changed: []
  /** 打开另一个任务（子任务 / 父任务） */
  open: [id: number]
  /** 请求父级打开完整编辑弹窗 */
  edit: [task: TaskDto]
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

const statusOptions = (Object.keys(statusMeta) as TaskStatus[]).map((status) => ({
  label: statusMeta[status].label,
  value: status,
}))

const priorityOptions = (Object.keys(priorityMeta) as TaskPriority[]).map((priority) => ({
  label: priorityMeta[priority].label,
  value: priority,
}))

const typeOptions: { label: string; value: TaskType }[] = [
  { label: '任务', value: 'TASK' },
  { label: '缺陷', value: 'BUG' },
  { label: '需求', value: 'STORY' },
  { label: '史诗', value: 'EPIC' },
]

const visible = computed<boolean>({
  get: () => props.open,
  set: (value) => emit('update:open', value),
})

const detail = ref<TaskDetail | null>(null)
const comments = ref<CommentDto[]>([])
const attachments = ref<AttachmentDto[]>([])
const labels = ref<LabelDto[]>([])
const loading = ref(false)
const savingField = ref(false)

const task = computed<TaskDto | null>(() => detail.value?.task ?? null)
const children = computed<TaskDto[]>(() => detail.value?.children ?? [])
const doneChildren = computed(() => children.value.filter((item) => item.status === 'DONE').length)
const currentStatus = computed(() => (task.value ? statusMeta[task.value.status] : null))

const memberOptions = computed(() =>
  props.members.map((member) => ({ label: member.displayName, value: member.userId })),
)

const labelOptions = computed(() =>
  labels.value.map((label) => ({ label: label.name, value: label.id })),
)

const selectedLabelIds = computed(() =>
  task.value ? task.value.labels?.map((label) => label.id) ?? [] : [],
)

async function load(id: number): Promise<void> {
  loading.value = true
  try {
    const [res, labelList] = await Promise.all([
      taskApi.getTask(id),
      labels.value.length ? Promise.resolve(labels.value) : http.get<LabelDto[]>('/labels').catch(() => []),
    ])
    detail.value = res
    comments.value = res.comments ?? []
    attachments.value = (res.attachments ?? []) as AttachmentDto[]
    labels.value = labelList
    titleDraft.value = res.task.title
    descriptionDraft.value = res.task.description ?? ''
  } catch {
    detail.value = null
  } finally {
    loading.value = false
  }
}

/* ------------------------------ 标题 / 描述 ------------------------------ */

const editingTitle = ref(false)
const titleDraft = ref('')
const titleInputRef = ref<{ focus?: () => void } | null>(null)
const savingTitle = ref(false)
const descriptionDraft = ref('')
const savingDescription = ref(false)

function startEditTitle(): void {
  titleDraft.value = task.value?.title ?? ''
  editingTitle.value = true
  void nextTick(() => titleInputRef.value?.focus?.())
}

async function saveTitle(): Promise<void> {
  if (savingTitle.value) return
  const current = task.value
  editingTitle.value = false
  if (!current) return
  const next = titleDraft.value.trim()
  if (!next || next === current.title) {
    titleDraft.value = current.title
    return
  }
  savingTitle.value = true
  try {
    const updated = await taskApi.updateTask(current.id, { title: next })
    if (detail.value) detail.value.task = updated
    message.success('标题已更新')
    emit('changed')
  } catch {
    titleDraft.value = current.title
  } finally {
    savingTitle.value = false
  }
}

async function saveDescription(): Promise<void> {
  const current = task.value
  if (!current) return
  const next = descriptionDraft.value.trim()
  if (next === (current.description ?? '').trim()) return
  savingDescription.value = true
  try {
    const updated = await taskApi.updateTask(current.id, { description: next })
    if (detail.value) detail.value.task = updated
    message.success('描述已保存')
    emit('changed')
  } catch {
    descriptionDraft.value = current.description ?? ''
  } finally {
    savingDescription.value = false
  }
}

/* ------------------------------ 属性区保存 ------------------------------ */

async function patch(payload: UpdateTaskPayload, successText = '已保存'): Promise<void> {
  const current = task.value
  if (!current) return
  savingField.value = true
  try {
    const updated = await taskApi.updateTask(current.id, payload)
    if (detail.value) detail.value.task = updated
    message.success(successText)
    emit('changed')
  } catch {
    // 响应拦截器已提示
  } finally {
    savingField.value = false
  }
}

function onStatusChange(value: unknown): void {
  const next = value as TaskStatus
  const current = task.value
  if (!current || !next || next === current.status) return
  void (async () => {
    savingField.value = true
    try {
      const updated = await taskApi.patchTaskStatus(current.id, next)
      if (detail.value) detail.value.task = updated
      message.success(`状态已改为「${statusMeta[next].label}」`)
      emit('changed')
    } catch {
      // 响应拦截器已提示
    } finally {
      savingField.value = false
    }
  })()
}

function onPriorityChange(value: unknown): void {
  const next = value as TaskPriority
  if (!next || next === task.value?.priority) return
  void patch({ priority: next }, '优先级已更新')
}

function onTypeChange(value: unknown): void {
  const next = value as TaskType
  if (!next || next === task.value?.type) return
  void patch({ type: next }, '类型已更新')
}

function onAssigneeChange(value: unknown): void {
  const id = typeof value === 'number' ? value : undefined
  if (id === task.value?.assigneeId) return
  void patch({ assigneeId: id }, id ? '负责人已更新' : '已取消指派')
}

function onLabelsChange(value: unknown): void {
  const ids = Array.isArray(value) ? value.map((item) => Number(item)).filter(Number.isFinite) : []
  void patch({ labelIds: ids }, '标签已更新')
}

function onStartDateChange(value: unknown): void {
  const next = value ? dayjs(value as Dayjs).format('YYYY-MM-DD') : undefined
  void patch({ startDate: next }, '开始日期已更新')
}

function onDueDateChange(value: unknown): void {
  const next = value ? dayjs(value as Dayjs).format('YYYY-MM-DD') : undefined
  void patch({ dueDate: next }, '截止日期已更新')
}

function onEstimateChange(value: unknown): void {
  const next = typeof value === 'number' && Number.isFinite(value) ? value : undefined
  void patch({ estimateHours: next }, '预估工时已更新')
}

/* -------------------------------- 评论 -------------------------------- */

const commentDraft = ref('')
const postingComment = ref(false)

/** 正在输入的 @关键词（用于弹出成员候选） */
const mentionKeyword = computed(() => {
  const matched = /@([^\s@]{0,24})$/.exec(commentDraft.value)
  return matched ? matched[1] : null
})

const mentionOptions = computed(() => {
  if (mentionKeyword.value === null) return []
  const keyword = mentionKeyword.value.toLowerCase()
  return props.members
    .filter(
      (member) =>
        !keyword ||
        member.displayName.toLowerCase().includes(keyword) ||
        member.email.toLowerCase().includes(keyword),
    )
    .slice(0, 6)
})

function insertMention(name: string): void {
  commentDraft.value = commentDraft.value.replace(/@([^\s@]{0,24})$/, `@${name} `)
}

/** Ctrl / ⌘ + Enter 发送；普通 Enter 保持换行 */
function onCommentKeydown(event: KeyboardEvent): void {
  if (event.key === 'Enter' && (event.ctrlKey || event.metaKey)) {
    event.preventDefault()
    void submitComment()
  }
}

async function submitComment(): Promise<void> {
  const current = task.value
  const content = commentDraft.value.trim()
  if (!current || !content) return
  postingComment.value = true
  try {
    const created = await taskApi.addComment(current.id, content)
    comments.value = [...comments.value, created]
    if (detail.value) detail.value.task.commentCount = (detail.value.task.commentCount ?? 0) + 1
    commentDraft.value = ''
  } catch {
    // 响应拦截器已提示
  } finally {
    postingComment.value = false
  }
}

/* ------------------------------- 附件 -------------------------------- */

const fileInputRef = ref<HTMLInputElement | null>(null)
const uploading = ref(false)

function pickFile(): void {
  fileInputRef.value?.click()
}

async function onFilePicked(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  const current = task.value
  if (!file || !current) return
  uploading.value = true
  try {
    const created = await attachmentApi.uploadAttachment(file, { taskId: current.id })
    attachments.value = [created, ...attachments.value]
    message.success(`附件「${created.filename}」已上传`)
  } catch {
    // 响应拦截器已提示
  } finally {
    uploading.value = false
  }
}

function downloadAttachment(item: AttachmentDto): void {
  attachmentApi.downloadAttachment(item).catch((error: unknown) => {
    message.error(error instanceof Error ? error.message : '下载失败')
  })
}

function removeAttachment(item: AttachmentDto): void {
  Modal.confirm({
    title: '删除附件',
    content: `确认删除附件「${item.filename}」？`,
    okText: '删除',
    okType: 'danger',
    cancelText: '取消',
    onOk: async () => {
      await attachmentApi.deleteAttachment(item.id)
      attachments.value = attachments.value.filter((row) => row.id !== item.id)
      message.success('附件已删除')
    },
  })
}

function formatSize(size: number): string {
  if (!size) return '0 B'
  if (size < 1024) return `${size} B`
  if (size < 1024 * 1024) return `${(size / 1024).toFixed(1)} KB`
  return `${(size / 1024 / 1024).toFixed(1)} MB`
}

/** 打开父任务（模板里避免直接对可空字段做 emit） */
function openParentTask(): void {
  const parentId = task.value?.parentId
  if (parentId) emit('open', parentId)
}

/** 请求父级打开「编辑全部字段」弹窗 */
function requestEdit(): void {
  const current = task.value
  if (current) emit('edit', current)
}

/* -------------------------------- 工时 -------------------------------- */

const worklogOpen = ref(false)
const worklogSaving = ref(false)
const worklogForm = reactive({
  hours: 1 as number | null,
  date: dayjs(),
  note: '',
})

function openWorklog(): void {
  worklogForm.hours = 1
  worklogForm.date = dayjs()
  worklogForm.note = ''
  worklogOpen.value = true
}

function onWorklogDateChange(value: unknown): void {
  if (!value) return
  worklogForm.date = dayjs(value as Dayjs)
}

async function submitWorklog(): Promise<void> {
  const current = task.value
  const hours = worklogForm.hours
  if (!current) return
  if (!hours || hours <= 0) {
    message.warning('工时必须大于 0')
    return
  }
  worklogSaving.value = true
  try {
    const payload: CreateWorklogPayload = {
      taskId: current.id,
      hours,
      workDate: worklogForm.date.format('YYYY-MM-DD'),
      note: worklogForm.note.trim() || undefined,
    }
    await http.post('/worklogs', payload)
    message.success(`已登记 ${hours} 小时`)
    worklogOpen.value = false
    await load(current.id)
    emit('changed')
  } catch {
    // 响应拦截器已提示
  } finally {
    worklogSaving.value = false
  }
}

/* ------------------------------- 删除任务 ------------------------------ */

function confirmDelete(): void {
  const current = task.value
  if (!current) return
  Modal.confirm({
    title: '删除任务',
    content: `确认删除「${current.taskKey} ${current.title}」？删除后不可在看板与列表中看到。`,
    okText: '删除',
    okType: 'danger',
    cancelText: '取消',
    onOk: async () => {
      try {
        await taskApi.deleteTask(current.id)
        message.success('任务已删除')
        emit('changed')
        emit('update:open', false)
      } catch {
        // 响应拦截器已提示，保持抽屉打开
      }
    },
  })
}

watch(
  () => [props.open, props.taskId, props.revision] as const,
  ([open, id]) => {
    if (!open || !id) return
    void load(id)
  },
  { immediate: true },
)
</script>

<template>
  <a-drawer
    v-model:open="visible"
    size="large"
    destroy-on-hidden
    :styles="{ body: { padding: '0' } }"
    class="task-drawer"
  >
    <template #title>
      <div class="drawer-title">
        <span class="drawer-title__key">{{ task?.taskKey ?? '任务详情' }}</span>
        <a-tag
          v-if="currentStatus"
          variant="filled"
          :color="currentStatus.color"
          class="drawer-title__tag"
        >
          {{ currentStatus.label }}
        </a-tag>
      </div>
    </template>

    <template #extra>
      <a-button v-if="task" size="small" @click="requestEdit">
        <EditOutlined /> 编辑全部字段
      </a-button>
    </template>

    <a-spin :spinning="loading" description="正在加载任务…">
      <div v-if="task" class="drawer-body">
        <!-- 左栏 -->
        <div class="pane-main">
          <div class="title-block">
            <a-input
              v-if="editingTitle"
              ref="titleInputRef"
              v-model:value="titleDraft"
              :auto-focus="true"
              :maxlength="300"
              class="title-input"
              @blur="saveTitle"
              @press-enter="saveTitle"
            />
            <h2 v-else class="title-text" @click="startEditTitle">
              {{ task.title }}
              <EditOutlined class="title-text__pencil" />
            </h2>
          </div>

          <section class="block">
            <h3 class="block__title">描述</h3>
            <a-textarea
              v-model:value="descriptionDraft"
              class="desc-input"
              placeholder="补充背景、验收标准、复现步骤…（失焦自动保存）"
              :auto-size="{ minRows: 3, maxRows: 10 }"
              :maxlength="5000"
              @blur="saveDescription"
            />
            <p v-if="savingDescription" class="block__hint">保存中…</p>
          </section>

          <section class="block">
            <h3 class="block__title">
              子任务
              <span class="block__count">{{ doneChildren }}/{{ children.length }}</span>
            </h3>
            <div v-if="children.length" class="child-list">
              <button
                v-for="child in children"
                :key="child.id"
                type="button"
                class="child-item"
                @click="emit('open', child.id)"
              >
                <span
                  class="child-item__dot"
                  :style="{ background: statusMeta[child.status].color }"
                ></span>
                <span class="child-item__key">{{ child.taskKey }}</span>
                <span class="child-item__title">{{ child.title }}</span>
                <SubnodeOutlined class="child-item__icon" />
              </button>
            </div>
            <p v-else class="block__empty">还没有子任务，可在「编辑全部字段」里把其它任务挂到它下面。</p>
          </section>

          <section class="block">
            <h3 class="block__title">
              附件
              <span class="block__count">{{ attachments.length }}</span>
            </h3>
            <ul v-if="attachments.length" class="attach-list">
              <li v-for="item in attachments" :key="item.id" class="attach-item">
                <PaperClipOutlined class="attach-item__icon" />
                <span class="attach-item__name" :title="item.filename">{{ item.filename }}</span>
                <span class="attach-item__size">{{ formatSize(item.size) }}</span>
                <a-button type="text" size="small" @click="downloadAttachment(item)">
                  <DownloadOutlined />
                </a-button>
                <a-button type="text" size="small" danger @click="removeAttachment(item)">
                  <DeleteOutlined />
                </a-button>
              </li>
            </ul>
            <p v-else class="block__empty">还没有附件，点下方「上传附件」添加。</p>
          </section>

          <section class="block">
            <h3 class="block__title">
              评论
              <span class="block__count">{{ comments.length }}</span>
            </h3>

            <div v-if="comments.length" class="comment-list">
              <article v-for="item in comments" :key="item.id" class="comment">
                <a-avatar
                  :size="30"
                  :style="{
                    backgroundColor: item.authorColor || '#E2E8F0',
                    color: item.authorColor ? '#fff' : '#64748B',
                    fontWeight: 600,
                  }"
                >
                  {{ (item.authorName || '?').slice(0, 1).toUpperCase() }}
                </a-avatar>
                <div class="comment__body">
                  <div class="comment__head">
                    <span class="comment__author">{{ item.authorName }}</span>
                    <span class="comment__time">{{ dayjs(item.createdAt).format('MM-DD HH:mm') }}</span>
                    <a-tag v-if="item.edited" variant="filled" color="#EEF2FF" class="comment__tag">
                      已编辑
                    </a-tag>
                  </div>
                  <p class="comment__content">{{ item.content }}</p>
                </div>
              </article>
            </div>
            <p v-else class="block__empty">还没有评论，说点什么吧。</p>

            <div class="comment-editor">
              <a-textarea
                v-model:value="commentDraft"
                placeholder="写评论… 输入 @ 可以提及项目成员"
                :auto-size="{ minRows: 2, maxRows: 6 }"
                :maxlength="2000"
                @keydown="onCommentKeydown"
              />
              <div v-if="mentionOptions.length" class="mention-list">
                <button
                  v-for="member in mentionOptions"
                  :key="member.userId"
                  type="button"
                  class="mention-item"
                  @mousedown.prevent="insertMention(member.displayName)"
                >
                  <span
                    class="mention-item__avatar"
                    :style="{ background: member.avatarColor || '#E2E8F0', color: member.avatarColor ? '#fff' : '#64748B' }"
                  >
                    {{ member.displayName.slice(0, 1).toUpperCase() }}
                  </span>
                  <span class="mention-item__name">{{ member.displayName }}</span>
                  <span class="mention-item__email">{{ member.email }}</span>
                </button>
              </div>
              <div class="comment-editor__foot">
                <span class="comment-editor__hint">Ctrl / ⌘ + Enter 发送</span>
                <a-button
                  type="primary"
                  size="small"
                  :loading="postingComment"
                  :disabled="!commentDraft.trim()"
                  @click="submitComment"
                >
                  <SendOutlined /> 发表评论
                </a-button>
              </div>
            </div>
          </section>

          <div class="drawer-actions">
            <a-button @click="openWorklog"><FieldTimeOutlined /> 登记工时</a-button>
            <a-button :loading="uploading" @click="pickFile"><UploadOutlined /> 上传附件</a-button>
            <a-button danger @click="confirmDelete"><DeleteOutlined /> 删除任务</a-button>
            <input ref="fileInputRef" type="file" class="hidden-file" @change="onFilePicked" />
          </div>
        </div>

        <!-- 右栏：属性 -->
        <aside class="pane-side">
          <h3 class="pane-side__title">属性</h3>

          <div class="prop">
            <span class="prop__label">状态</span>
            <a-select
              :value="task.status"
              :options="statusOptions"
              size="small"
              class="prop__control"
              :disabled="savingField"
              @change="onStatusChange"
            />
          </div>

          <div class="prop">
            <span class="prop__label">优先级</span>
            <a-select
              :value="task.priority"
              :options="priorityOptions"
              size="small"
              class="prop__control"
              :disabled="savingField"
              @change="onPriorityChange"
            />
          </div>

          <div class="prop">
            <span class="prop__label">类型</span>
            <a-select
              :value="task.type"
              :options="typeOptions"
              size="small"
              class="prop__control"
              :disabled="savingField"
              @change="onTypeChange"
            />
          </div>

          <div class="prop">
            <span class="prop__label">负责人</span>
            <a-select
              :value="task.assigneeId ?? undefined"
              :options="memberOptions"
              size="small"
              class="prop__control"
              placeholder="未指派"
              allow-clear
              show-search
              option-filter-prop="label"
              :disabled="savingField"
              @change="onAssigneeChange"
            />
          </div>

          <div class="prop">
            <span class="prop__label">开始日期</span>
            <a-date-picker
              :value="task.startDate ? dayjs(task.startDate) : null"
              size="small"
              class="prop__control"
              placeholder="未设置"
              @change="onStartDateChange"
            />
          </div>

          <div class="prop">
            <span class="prop__label">截止日期</span>
            <a-date-picker
              :value="task.dueDate ? dayjs(task.dueDate) : null"
              size="small"
              class="prop__control"
              placeholder="未设置"
              @change="onDueDateChange"
            />
          </div>

          <div class="prop">
            <span class="prop__label">预估工时</span>
            <a-input-number
              :value="task.estimateHours ?? null"
              size="small"
              class="prop__control"
              :min="0"
              :max="999"
              :step="0.5"
              :precision="1"
              placeholder="未填写"
              @change="onEstimateChange"
            />
          </div>

          <div class="prop">
            <span class="prop__label">已登记</span>
            <span class="prop__value">{{ task.spentHours ?? 0 }} 小时</span>
          </div>

          <div class="prop prop--stack">
            <span class="prop__label">标签</span>
            <a-select
              :value="selectedLabelIds"
              :options="labelOptions"
              mode="multiple"
              size="small"
              class="prop__control"
              placeholder="未打标签"
              option-filter-prop="label"
              @change="onLabelsChange"
            />
          </div>

          <div class="prop prop--stack">
            <span class="prop__label">父任务</span>
            <a-button
              v-if="task.parentId"
              type="link"
              size="small"
              class="prop__link"
              @click="openParentTask"
            >
              查看父任务 #{{ task.parentId }}
            </a-button>
            <span v-else class="prop__value prop__value--muted">无</span>
          </div>

          <div class="meta-block">
            <div class="meta-row">
              <span>创建人</span>
              <strong>{{ task.reporterName || '—' }}</strong>
            </div>
            <div class="meta-row">
              <span>创建于</span>
              <strong>{{ dayjs(task.createdAt).format('YYYY-MM-DD HH:mm') }}</strong>
            </div>
            <div class="meta-row">
              <span>更新于</span>
              <strong>{{ dayjs(task.updatedAt).format('MM-DD HH:mm') }}</strong>
            </div>
            <div v-if="task.completedAt" class="meta-row">
              <span>完成于</span>
              <strong>{{ dayjs(task.completedAt).format('YYYY-MM-DD HH:mm') }}</strong>
            </div>
          </div>
        </aside>
      </div>

      <div v-else-if="!loading" class="drawer-empty">
        <a-empty description="任务不存在或已被删除" />
      </div>
    </a-spin>

    <a-modal
      v-model:open="worklogOpen"
      title="登记工时"
      ok-text="登记"
      cancel-text="取消"
      :confirm-loading="worklogSaving"
      destroy-on-hidden
      @ok="submitWorklog"
    >
      <a-form layout="vertical">
        <a-form-item label="工时（小时）">
          <a-input-number
            v-model:value="worklogForm.hours"
            class="form-number"
            :min="0.5"
            :max="24"
            :step="0.5"
            :precision="1"
          />
        </a-form-item>
        <a-form-item label="工作日期">
          <a-date-picker
            :value="worklogForm.date"
            class="form-number"
            @change="onWorklogDateChange"
          />
        </a-form-item>
        <a-form-item label="备注">
          <a-textarea
            v-model:value="worklogForm.note"
            :rows="3"
            :maxlength="500"
            show-count
            placeholder="可选：这段时间做了什么"
          />
        </a-form-item>
      </a-form>
    </a-modal>
  </a-drawer>
</template>

<style scoped>
.drawer-title {
  display: flex;
  align-items: center;
  gap: 8px;
}

.drawer-title__key {
  font-size: 13px;
  font-weight: 650;
  color: var(--astra-primary);
  letter-spacing: 0.02em;
}

.drawer-title__tag {
  margin-inline-end: 0;
  font-size: 11px;
}

.drawer-body {
  display: flex;
  align-items: flex-start;
  gap: 20px;
  padding: 20px 24px 28px;
}

.pane-main {
  flex: 1;
  min-width: 0;
}

.pane-side {
  flex: 0 0 268px;
  background: #f8f9fd;
  border: 1px solid var(--astra-border);
  border-radius: var(--astra-radius);
  padding: 14px;
  position: sticky;
  top: 8px;
}

.pane-side__title {
  margin: 0 0 10px;
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 0.06em;
  text-transform: uppercase;
  color: var(--astra-text-muted);
}

.title-block {
  margin-bottom: 6px;
}

.title-text {
  margin: 0;
  font-size: 19px;
  line-height: 1.45;
  font-weight: 650;
  letter-spacing: -0.01em;
  color: var(--astra-text);
  cursor: text;
  display: flex;
  align-items: flex-start;
  gap: 8px;
}

.title-text__pencil {
  font-size: 13px;
  color: var(--astra-text-muted);
  margin-top: 5px;
  opacity: 0;
  transition: opacity 0.16s ease;
}

.title-text:hover .title-text__pencil {
  opacity: 1;
}

.title-input {
  font-size: 17px;
  font-weight: 600;
}

.block {
  margin-top: 18px;
  padding-top: 14px;
  border-top: 1px dashed var(--astra-border);
}

.block__title {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0 0 10px;
  font-size: 13px;
  font-weight: 600;
  color: var(--astra-text-secondary);
}

.block__count {
  font-size: 11px;
  font-weight: 600;
  color: var(--astra-text-muted);
  background: #eef1f8;
  border-radius: 999px;
  padding: 1px 8px;
}

.block__hint {
  margin: 4px 0 0;
  font-size: 11.5px;
  color: var(--astra-text-muted);
}

.block__empty {
  margin: 0;
  font-size: 12.5px;
  color: var(--astra-text-muted);
}

.desc-input {
  font-size: 13px;
  line-height: 1.7;
}

.child-list {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.child-item {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  padding: 8px 10px;
  border: 1px solid var(--astra-border);
  border-radius: var(--astra-radius-sm);
  background: #fff;
  cursor: pointer;
  text-align: left;
  transition: border-color 0.16s ease, background 0.16s ease;
}

.child-item:hover {
  border-color: #d5d9ea;
  background: #fafbff;
}

.child-item__dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  flex: 0 0 7px;
}

.child-item__key {
  flex: 0 0 auto;
  font-size: 11.5px;
  font-weight: 600;
  color: var(--astra-primary);
}

.child-item__title {
  flex: 1;
  min-width: 0;
  font-size: 13px;
  color: var(--astra-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.child-item__icon {
  color: var(--astra-text-muted);
  font-size: 12px;
}

.attach-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.attach-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 8px;
  border-radius: var(--astra-radius-sm);
  transition: background 0.16s ease;
}

.attach-item:hover {
  background: #f7f8fd;
}

.attach-item__icon {
  color: var(--astra-text-muted);
}

.attach-item__name {
  flex: 1;
  min-width: 0;
  font-size: 12.5px;
  color: var(--astra-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.attach-item__size {
  font-size: 11.5px;
  color: var(--astra-text-muted);
  font-variant-numeric: tabular-nums;
}

.comment-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
  margin-bottom: 14px;
}

.comment {
  display: flex;
  gap: 10px;
}

.comment__body {
  flex: 1;
  min-width: 0;
}

.comment__head {
  display: flex;
  align-items: center;
  gap: 8px;
}

.comment__author {
  font-size: 13px;
  font-weight: 600;
  color: var(--astra-text);
}

.comment__time {
  font-size: 11.5px;
  color: var(--astra-text-muted);
  font-variant-numeric: tabular-nums;
}

.comment__tag {
  margin-inline-end: 0;
  font-size: 10.5px;
}

.comment__content {
  margin: 4px 0 0;
  font-size: 13px;
  line-height: 1.7;
  color: var(--astra-text-secondary);
  white-space: pre-wrap;
  word-break: break-word;
}

.comment-editor {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.comment-editor__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.comment-editor__hint {
  font-size: 11.5px;
  color: var(--astra-text-muted);
}

.mention-list {
  position: absolute;
  left: 0;
  right: 0;
  bottom: 46px;
  z-index: 5;
  background: #fff;
  border: 1px solid var(--astra-border);
  border-radius: var(--astra-radius-sm);
  box-shadow: var(--astra-shadow);
  padding: 4px;
  display: flex;
  flex-direction: column;
  gap: 2px;
  max-height: 208px;
  overflow-y: auto;
}

.mention-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 8px;
  border: none;
  border-radius: 6px;
  background: transparent;
  cursor: pointer;
  text-align: left;
}

.mention-item:hover {
  background: #f1f3fb;
}

.mention-item__avatar {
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

.mention-item__name {
  font-size: 12.5px;
  color: var(--astra-text);
}

.mention-item__email {
  margin-left: auto;
  font-size: 11px;
  color: var(--astra-text-muted);
}

.drawer-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-top: 22px;
  padding-top: 16px;
  border-top: 1px solid var(--astra-border);
}

.hidden-file {
  display: none;
}

.prop {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 5px 0;
}

.prop--stack {
  flex-direction: column;
  align-items: stretch;
  gap: 4px;
}

.prop__label {
  flex: 0 0 auto;
  font-size: 12px;
  color: var(--astra-text-muted);
}

.prop__control {
  width: 148px;
}

.prop--stack .prop__control {
  width: 100%;
}

.prop__value {
  font-size: 12.5px;
  color: var(--astra-text-secondary);
  font-variant-numeric: tabular-nums;
}

.prop__value--muted {
  color: var(--astra-text-muted);
}

.prop__link {
  padding: 0;
  height: auto;
  justify-content: flex-start;
  font-size: 12.5px;
}

.meta-block {
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px dashed var(--astra-border);
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.meta-row {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
  font-size: 11.5px;
  color: var(--astra-text-muted);
}

.meta-row strong {
  font-weight: 550;
  color: var(--astra-text-secondary);
  font-variant-numeric: tabular-nums;
}

.drawer-empty {
  padding: 60px 0;
}

.form-number {
  width: 100%;
}

@media (max-width: 880px) {
  .drawer-body {
    flex-direction: column;
  }

  .pane-side {
    flex: 1 1 auto;
    width: 100%;
    position: static;
  }
}
</style>
