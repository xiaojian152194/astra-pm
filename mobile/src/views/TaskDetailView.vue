<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import dayjs from 'dayjs'
import { message } from '@antdv-next/mobile'
import * as api from '@/api'
import type { TaskDetail, TaskStatus } from '@/types'

const route = useRoute()
const router = useRouter()

const taskId = computed(() => Number(route.params.id))
const detail = ref<TaskDetail | null>(null)
const loading = ref(true)
const comment = ref('')
const sending = ref(false)

const statusActions: Array<{ label: string; status: TaskStatus }> = [
  { label: '开始', status: 'IN_PROGRESS' },
  { label: '提交评审', status: 'REVIEW' },
  { label: '完成', status: 'DONE' },
]

async function load(): Promise<void> {
  loading.value = true
  try {
    detail.value = await api.getTask(taskId.value)
  } finally {
    loading.value = false
  }
}

async function changeStatus(status: TaskStatus): Promise<void> {
  try {
    await api.patchStatus(taskId.value, status)
    message.success('状态已更新')
    await load()
  } catch {
    /* 拦截器已提示 */
  }
}

const hours = ref('')
const workDate = ref(dayjs().format('YYYY-MM-DD'))
const note = ref('')
const savingLog = ref(false)

async function submitWorklog(): Promise<void> {
  const value = Number(hours.value)
  if (!Number.isFinite(value) || value <= 0) {
    message.warning('请输入大于 0 的工时')
    return
  }
  savingLog.value = true
  try {
    await api.addWorklog({
      taskId: taskId.value,
      hours: value,
      workDate: workDate.value,
      note: note.value.trim() || undefined,
    })
    message.success('工时已登记')
    hours.value = ''
    note.value = ''
    await load()
  } catch {
    /* 拦截器已提示 */
  } finally {
    savingLog.value = false
  }
}

function formatSize(size: number): string {
  if (!size || size < 0) return '—'
  if (size < 1024) return `${size} B`
  if (size < 1024 * 1024) return `${(size / 1024).toFixed(1)} KB`
  return `${(size / 1024 / 1024).toFixed(2)} MB`
}

async function submitComment(): Promise<void> {
  const content = comment.value.trim()
  if (!content) return
  sending.value = true
  try {
    await api.addComment(taskId.value, content)
    comment.value = ''
    message.success('评论已发送')
    await load()
  } finally {
    sending.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="page">
    <header class="bar">
      <button type="button" class="bar__back" @click="router.back()">‹</button>
      <span class="bar__key">{{ detail?.task.taskKey || '任务' }}</span>
    </header>

    <am-spin v-if="loading" />

    <template v-else-if="detail">
      <section class="surface card">
        <h1 class="title">{{ detail.task.title }}</h1>
        <div class="tags">
          <am-tag color="processing" variant="filled">{{ detail.task.status }}</am-tag>
          <am-tag variant="filled">{{ detail.task.priority }}</am-tag>
          <am-tag variant="filled">{{ detail.task.type }}</am-tag>
        </div>
        <p class="desc">{{ detail.task.description || '暂无描述' }}</p>

        <dl class="meta">
          <div>
            <dt>负责人</dt>
            <dd>{{ detail.task.assigneeName || '未指派' }}</dd>
          </div>
          <div>
            <dt>截止日期</dt>
            <dd>{{ detail.task.dueDate ? dayjs(detail.task.dueDate).format('YYYY-MM-DD') : '未设置' }}</dd>
          </div>
          <div>
            <dt>预估工时</dt>
            <dd>{{ detail.task.estimateHours ?? '—' }} h</dd>
          </div>
          <div>
            <dt>已登记</dt>
            <dd>{{ detail.task.spentHours ?? 0 }} h</dd>
          </div>
        </dl>
      </section>

      <div class="actions">
        <am-button
          v-for="action in statusActions"
          :key="action.status"
          size="small"
          :type="action.status === 'DONE' ? 'primary' : 'default'"
          @click="changeStatus(action.status)"
        >
          {{ action.label }}
        </am-button>
      </div>

      <section v-if="detail.children.length" class="surface card">
        <h2 class="section-title">子任务 {{ detail.children.length }}</h2>
        <div class="stack">
          <div v-for="child in detail.children" :key="child.id" class="child" @click="router.push(`/tasks/${child.id}`)">
            <span class="task__key">{{ child.taskKey }}</span>
            <span class="child__title">{{ child.title }}</span>
          </div>
        </div>
      </section>

      <section class="surface card">
        <h2 class="section-title">评论 {{ detail.comments.length }}</h2>

        <div v-if="detail.comments.length" class="stack">
          <article v-for="item in detail.comments" :key="item.id" class="comment">
            <div class="comment__head">
              <strong>{{ item.authorName }}</strong>
              <span class="muted">{{ dayjs(item.createdAt).format('MM-DD HH:mm') }}</span>
            </div>
            <p class="comment__body">{{ item.content }}</p>
          </article>
        </div>
        <p v-else class="muted">还没有评论，说点什么吧</p>

        <div class="comment-form">
          <am-input v-model:value="comment" placeholder="写评论…" />
          <am-button type="primary" size="small" :loading="sending" @click="submitComment">发送</am-button>
        </div>
      </section>

      <section class="surface card">
        <h2 class="section-title">工时 {{ detail.worklogs.length }}</h2>

        <div v-if="detail.worklogs.length" class="stack">
          <div v-for="log in detail.worklogs" :key="log.id" class="log">
            <span class="log__hours">{{ log.hours }} h</span>
            <span class="log__meta">{{ log.userName || '我' }} · {{ log.workDate }}</span>
            <span v-if="log.note" class="log__note">{{ log.note }}</span>
          </div>
        </div>
        <p v-else class="muted">还没有登记工时</p>

        <div class="worklog-form">
          <am-input v-model:value="hours" placeholder="工时，如 2.5" type="number" />
          <am-input v-model:value="workDate" placeholder="YYYY-MM-DD" />
          <am-button type="primary" size="small" :loading="savingLog" @click="submitWorklog">登记</am-button>
        </div>
        <am-input v-model:value="note" placeholder="备注（可选）" class="worklog-note" />
      </section>

      <section v-if="detail.attachments?.length" class="surface card">
        <h2 class="section-title">附件 {{ detail.attachments.length }}</h2>
        <div class="stack">
          <div v-for="file in detail.attachments" :key="file.id" class="file">
            <span class="file__name">{{ file.filename }}</span>
            <span class="muted">{{ formatSize(file.size) }}</span>
          </div>
        </div>
        <p class="muted">在 PC 端可下载附件</p>
      </section>

      <section v-if="detail.activities?.length" class="surface card">
        <h2 class="section-title">动态 {{ detail.activities.length }}</h2>
        <div class="stack">
          <div v-for="item in detail.activities" :key="item.id" class="activity">
            <span class="activity__summary">{{ item.summary }}</span>
            <span class="muted">{{ dayjs(item.createdAt).format('MM-DD HH:mm') }}</span>
          </div>
        </div>
      </section>
    </template>
  </div>
</template>

<style scoped>
.bar {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
}

.bar__back {
  width: 34px;
  height: 34px;
  border-radius: 10px;
  border: 1px solid var(--app-border);
  background: #fff;
  font-size: 20px;
  line-height: 1;
}

.bar__key {
  font-size: 12px;
  color: var(--app-text-muted);
  font-family: ui-monospace, monospace;
}

.card {
  padding: 14px;
  margin-bottom: 12px;
}

.title {
  margin: 0 0 8px;
  font-size: 17px;
  font-weight: 700;
  line-height: 1.4;
}

.tags {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
  margin-bottom: 10px;
}

.desc {
  margin: 0 0 12px;
  font-size: 13px;
  line-height: 1.7;
  color: var(--app-text-secondary);
  white-space: pre-wrap;
}

.meta {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
  margin: 0;
}

.meta dt {
  font-size: 11px;
  color: var(--app-text-muted);
}

.meta dd {
  margin: 2px 0 0;
  font-size: 13px;
}

.actions {
  display: flex;
  gap: 8px;
  margin-bottom: 12px;
  flex-wrap: wrap;
}

.child {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
}

.child__title {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.comment {
  border-bottom: 1px dashed var(--app-border);
  padding-bottom: 10px;
}

.comment__head {
  display: flex;
  justify-content: space-between;
  font-size: 12px;
  margin-bottom: 4px;
}

.comment__body {
  margin: 0;
  font-size: 13px;
  line-height: 1.6;
  color: var(--app-text-secondary);
  white-space: pre-wrap;
}

.comment-form {
  display: flex;
  gap: 8px;
  align-items: center;
  margin-top: 12px;
}

.log {
  display: flex;
  align-items: baseline;
  gap: 8px;
  font-size: 12.5px;
}

.log__hours {
  font-weight: 650;
  color: var(--am-color-primary);
}

.log__meta {
  color: var(--app-text-muted);
  font-size: 11.5px;
}

.log__note {
  margin-left: auto;
  color: var(--app-text-secondary);
  font-size: 11.5px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 45%;
}

.worklog-form {
  display: flex;
  gap: 8px;
  align-items: center;
  margin-top: 12px;
}

.worklog-note {
  margin-top: 8px;
}

.file {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  font-size: 12.5px;
}

.file__name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.activity {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
  font-size: 12.5px;
}

.activity__summary {
  color: var(--app-text-secondary);
}

.task__key {
  font-size: 11px;
  color: var(--app-text-muted);
  font-family: ui-monospace, monospace;
}
</style>
