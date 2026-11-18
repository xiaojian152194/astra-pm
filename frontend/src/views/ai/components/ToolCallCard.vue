<script setup lang="ts">
/**
 * 助手气泡内的单个工具调用卡片：
 * - running：转圈 + 「执行中」；
 * - done：展示关键结果摘要，可展开看原始 JSON；
 * - 工具返回 `{error: "..."}` 时后端会补 error，这里用红色态呈现。
 */
import { computed, ref } from 'vue'
import { CheckCircleOutlined, CloseCircleOutlined, LoadingOutlined } from '@antdv-next/icons'
import { aiToolIcon, aiToolLabel, type AiToolCall } from '@/types/ai'

const props = defineProps<{ call: AiToolCall }>()

const expanded = ref(false)

const running = computed(() => props.call.status === 'running')
const failed = computed(() => Boolean(props.call.error))

const label = computed(() => aiToolLabel(props.call.name))
const icon = computed(() => aiToolIcon(props.call.name))

/** 把工具结果压成一句人话，列表里扫一眼就知道干了啥 */
function describe(value: unknown): string {
  if (value === null || value === undefined) return '无返回内容'
  if (Array.isArray(value)) return `返回 ${value.length} 条数据`
  if (typeof value === 'object') {
    const record = value as Record<string, unknown>
    const title = record.title ?? record.name ?? record.taskKey ?? record.projectKey
    if (typeof title === 'string' && title) return `已处理：${title}`
    const fields = Object.keys(record)
    if (!fields.length) return '已完成'
    return `返回 ${fields.length} 个字段`
  }
  const text = String(value)
  return text.length > 80 ? `${text.slice(0, 80)}…` : text
}

const summary = computed(() => {
  if (failed.value) return props.call.error || '执行失败'
  if (running.value) return '正在执行…'
  return describe(props.call.result)
})

const rawText = computed(() => {
  const payload: Record<string, unknown> = {}
  if (props.call.args !== undefined) payload.args = props.call.args
  if (props.call.result !== undefined) payload.result = props.call.result
  if (props.call.error) payload.error = props.call.error
  if (!Object.keys(payload).length) return '（无参数与返回值）'
  try {
    return JSON.stringify(payload, null, 2)
  } catch {
    return String(payload)
  }
})
</script>

<template>
  <div
    class="tool-card"
    :class="{
      'tool-card--running': running,
      'tool-card--failed': failed,
    }"
  >
    <div class="tool-card__head">
      <span class="tool-card__status">
        <LoadingOutlined v-if="running" spin />
        <CloseCircleOutlined v-else-if="failed" />
        <CheckCircleOutlined v-else />
      </span>
      <span class="tool-card__name">{{ label }}</span>
      <span class="tool-card__kind">{{ icon === 'write' ? '写入' : icon === 'search' ? '检索' : '读取' }}</span>
      <span class="tool-card__summary" :title="summary">{{ summary }}</span>
      <button type="button" class="tool-card__toggle" @click="expanded = !expanded">
        {{ expanded ? '收起' : '原始 JSON' }}
      </button>
    </div>
    <pre v-if="expanded" class="tool-card__raw astra-scroll">{{ rawText }}</pre>
  </div>
</template>

<style scoped>
.tool-card {
  border: 1px solid var(--astra-border);
  border-radius: 10px;
  background: #f8f9fd;
  padding: 8px 10px;
  font-size: 12.5px;
  min-width: 0;
}

.tool-card--running {
  border-color: #dbe2fb;
  background: #f4f6ff;
}

.tool-card--failed {
  border-color: #f6d5d5;
  background: #fef5f5;
}

.tool-card__head {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.tool-card__status {
  flex: 0 0 auto;
  display: inline-flex;
  color: var(--astra-success);
  font-size: 13px;
}

.tool-card--running .tool-card__status {
  color: var(--astra-primary);
}

.tool-card--failed .tool-card__status {
  color: var(--astra-danger);
}

.tool-card__name {
  font-weight: 600;
  color: var(--astra-text);
  flex: 0 0 auto;
}

.tool-card__kind {
  flex: 0 0 auto;
  font-size: 10.5px;
  padding: 0 6px;
  height: 17px;
  line-height: 17px;
  border-radius: 999px;
  background: rgba(79, 70, 229, 0.1);
  color: var(--astra-primary);
  font-weight: 500;
}

.tool-card__summary {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--astra-text-secondary);
}

.tool-card__toggle {
  flex: 0 0 auto;
  border: none;
  background: transparent;
  color: var(--astra-primary);
  font-size: 12px;
  cursor: pointer;
  padding: 0 2px;
}

.tool-card__toggle:hover {
  text-decoration: underline;
}

.tool-card__raw {
  margin: 8px 0 0;
  padding: 10px;
  max-height: 260px;
  overflow: auto;
  border-radius: 8px;
  background: #0f172a;
  color: #cbd5e1;
  font-size: 11.5px;
  line-height: 1.6;
  font-family: 'JetBrains Mono', 'SFMono-Regular', Consolas, monospace;
  white-space: pre-wrap;
  word-break: break-all;
}
</style>
