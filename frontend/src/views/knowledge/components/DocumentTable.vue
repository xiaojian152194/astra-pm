<script setup lang="ts">
/**
 * 文档表：文件名 / 解析状态 / 大小 / 时间 / 删除 + 拖拽或点击上传。
 *
 * 上传用 a-upload 的 customRequest，实际请求由父级（KnowledgeView）通过 uploadFile 注入，
 * 这样上传完成后父级可以直接触发解析状态轮询。
 */
import { computed, h } from 'vue'
import { Button, Tag, type TableColumnsType, type UploadProps } from 'antdv-next'
import { InboxOutlined, ReloadOutlined } from '@antdv-next/icons'
import dayjs from 'dayjs'
import { isParsingStatus, type KbDocument } from '@/types/kb'

const props = defineProps<{
  kbId: string | null
  documents: KbDocument[]
  loading?: boolean
  uploading?: boolean
  /** 上传单个文件（父级负责调 /kb/knowledge-bases/{kbId}/documents 并刷新） */
  uploadFile: (file: File) => Promise<unknown>
}>()

const emit = defineEmits<{
  (e: 'delete', document: KbDocument): void
  (e: 'refresh'): void
}>()

interface ParseMeta {
  label: string
  color: string
}

const PARSE_META: Record<string, ParseMeta> = {
  pending: { label: '排队中', color: 'default' },
  processing: { label: '解析中', color: 'processing' },
  finalizing: { label: '收尾中', color: 'processing' },
  completed: { label: '已就绪', color: 'success' },
  failed: { label: '解析失败', color: 'error' },
}

function parseMeta(status: string): ParseMeta {
  const value = (status || '').trim().toLowerCase()
  return PARSE_META[value] ?? { label: value || '未知', color: 'warning' }
}

function formatSize(size: number): string {
  if (!size || size < 0) return '—'
  if (size < 1024) return `${size} B`
  if (size < 1024 * 1024) return `${(size / 1024).toFixed(1)} KB`
  return `${(size / 1024 / 1024).toFixed(2)} MB`
}

function formatTime(value?: string | null): string {
  if (!value) return '—'
  const date = dayjs(value)
  if (!date.isValid()) return value
  return date.format('YYYY-MM-DD HH:mm')
}

const parsingCount = computed(() => props.documents.filter((item) => isParsingStatus(item.parseStatus)).length)
const columns = computed<TableColumnsType<KbDocument>>(() => [
  {
    title: '文件名',
    dataIndex: 'title',
    key: 'title',
    ellipsis: true,
    render: (_, record) =>
      h('div', { class: 'doc-name' }, [
        h('span', { class: 'doc-name__text' }, record.title || record.fileName || '未命名文档'),
        record.errorMessage ? h('span', { class: 'doc-name__error' }, record.errorMessage) : null,
      ]),
  },
  {
    title: '状态',
    dataIndex: 'parseStatus',
    key: 'parseStatus',
    width: 118,
    render: (_, record) => {
      const meta = parseMeta(record.parseStatus)
      return h(Tag, { variant: 'filled', color: meta.color, class: 'doc-status' }, () => meta.label)
    },
  },
  {
    title: '大小',
    dataIndex: 'size',
    key: 'size',
    width: 100,
    render: (_, record) => h('span', { class: 'doc-meta' }, formatSize(record.size)),
  },
  {
    title: '上传时间',
    dataIndex: 'createdAt',
    key: 'createdAt',
    width: 160,
    render: (_, record) => h('span', { class: 'doc-meta' }, formatTime(record.createdAt)),
  },
  {
    title: '操作',
    key: 'action',
    width: 74,
    align: 'right',
    render: (_, record) =>
      h(
        Button,
        {
          type: 'text',
          danger: true,
          size: 'small',
          onClick: () => emit('delete', record),
        },
        () => '删除',
      ),
  },
])

function toFile(raw: unknown): File | null {
  if (raw instanceof File) return raw
  if (raw instanceof Blob) return new File([raw], `upload-${Date.now()}.bin`)
  return null
}

const customRequest: NonNullable<UploadProps['customRequest']> = (options) => {
  const file = toFile(options.file as unknown)
  if (!file) {
    options.onError?.(new Error('无法识别的文件') as unknown as ProgressEvent)
    return
  }
  props
    .uploadFile(file)
    .then(() => {
      options.onSuccess?.({})
    })
    .catch((error: unknown) => {
      options.onError?.(error as ProgressEvent)
    })
}
</script>

<template>
  <section class="doc-panel">
    <div class="doc-panel__head">
      <div class="doc-panel__heading">
        <h3 class="doc-panel__title">文档</h3>
        <span class="doc-panel__count">{{ documents.length }}</span>
        <a-tag v-if="parsingCount" variant="filled" color="processing" class="doc-panel__tag">
          {{ parsingCount }} 篇解析中 · 每 3 秒自动刷新
        </a-tag>
      </div>
      <a-button size="small" :disabled="!kbId" @click="emit('refresh')">
        <ReloadOutlined /> 刷新
      </a-button>
    </div>

    <div class="doc-panel__body">
      <a-upload-dragger
        v-if="kbId"
        class="doc-upload"
        :custom-request="customRequest"
        :show-upload-list="false"
        :multiple="true"
        :disabled="uploading"
        accept=".pdf,.doc,.docx,.txt,.md,.markdown,.ppt,.pptx,.xls,.xlsx,.csv"
      >
        <p class="ant-upload-drag-icon doc-upload__icon"><InboxOutlined /></p>
        <p class="doc-upload__title">把文件拖到这里，或点击选择</p>
        <p class="doc-upload__hint">
          支持 PDF / Word / Markdown / TXT / PPT / Excel；上传后会自动排队解析，状态实时刷新
        </p>
      </a-upload-dragger>

      <a-spin :spinning="loading" size="small">
        <a-table
          v-if="documents.length"
          :columns="columns"
          :data-source="documents"
          :pagination="false"
          size="small"
          row-key="id"
          class="doc-table"
        />
        <a-empty
          v-else
          class="doc-empty"
          :description="kbId ? '这个知识库还没有文档，先上传一份吧' : '先选择左侧的知识库'"
        />
      </a-spin>
    </div>
  </section>
</template>

<style scoped>
.doc-panel {
  display: flex;
  flex-direction: column;
  min-height: 0;
  flex: 1 1 auto;
  padding: 14px 20px 4px;
  gap: 10px;
  overflow: hidden;
}

.doc-panel__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.doc-panel__heading {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.doc-panel__title {
  margin: 0;
  font-size: 14px;
  font-weight: 650;
  color: var(--astra-text);
}

.doc-panel__count {
  min-width: 20px;
  height: 18px;
  padding: 0 6px;
  border-radius: 999px;
  background: #eef0f8;
  color: var(--astra-text-secondary);
  font-size: 11px;
  font-weight: 600;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.doc-panel__tag {
  border-radius: 999px;
  font-size: 10.5px;
}

.doc-panel__body {
  display: flex;
  flex-direction: column;
  gap: 10px;
  min-height: 0;
  flex: 1;
  overflow-y: auto;
  padding-bottom: 10px;
}

.doc-upload :deep(.ant-upload-drag) {
  border-radius: 12px;
  border-color: #dfe3f4;
  background: #fafbff;
  transition: border-color 0.16s ease, background 0.16s ease;
}

.doc-upload :deep(.ant-upload-drag:hover) {
  border-color: #c3caf0;
  background: #f6f7ff;
}

.doc-upload :deep(.ant-upload-btn) {
  padding: 14px 12px !important;
}

.doc-upload__icon {
  font-size: 24px !important;
  color: var(--astra-primary) !important;
  margin-bottom: 2px !important;
}

.doc-upload__title {
  margin: 0 0 2px;
  font-size: 13px;
  font-weight: 550;
  color: var(--astra-text);
}

.doc-upload__hint {
  margin: 0;
  font-size: 11.5px;
  color: var(--astra-text-muted);
}

.doc-empty {
  padding: 26px 0;
  border: 1px dashed var(--astra-border);
  border-radius: 12px;
  background: #fff;
}

:deep(.doc-table) {
  background: #fff;
  border-radius: 12px;
  overflow: hidden;
}

:deep(.doc-name) {
  display: flex;
  flex-direction: column;
  gap: 1px;
  min-width: 0;
}

:deep(.doc-name__text) {
  font-size: 13px;
  color: var(--astra-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

:deep(.doc-name__error) {
  font-size: 11px;
  color: var(--astra-danger);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

:deep(.doc-meta) {
  font-size: 12px;
  color: var(--astra-text-muted);
}

:deep(.doc-status) {
  border-radius: 999px;
  font-size: 11px;
}
</style>
