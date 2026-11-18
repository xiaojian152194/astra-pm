<script setup lang="ts">
/**
 * AI 助手左栏（280px）：会话列表 + 项目上下文选择器 + 模型状态灯。
 * 只负责展示与事件上抛，数据与请求都在 AiAssistantView 里。
 */
import { computed } from 'vue'
import { DeleteOutlined, PlusOutlined, WarningOutlined } from '@antdv-next/icons'
import dayjs from 'dayjs'
import type { AiConfig, AiConversation } from '@/types/ai'
import type { ProjectDto } from '@/types'

const props = defineProps<{
  conversations: AiConversation[]
  activeId: number | null
  loading?: boolean
  config: AiConfig | null
  projects: ProjectDto[]
  projectId: number | null
}>()

const emit = defineEmits<{
  (e: 'new'): void
  (e: 'select', id: number): void
  (e: 'delete', id: number): void
  (e: 'update:projectId', id: number | null): void
}>()

const projectOptions = computed(() =>
  props.projects.map((item) => ({
    label: `${item.name}（${item.projectKey}）`,
    value: item.id,
  })),
)

/** 会话按 updatedAt 倒序展示（后端已排序，这里再兜一层，避免本地插入顺序错乱） */
const sortedConversations = computed(() =>
  [...props.conversations].sort((a, b) => {
    const left = a.updatedAt ? dayjs(a.updatedAt).valueOf() : 0
    const right = b.updatedAt ? dayjs(b.updatedAt).valueOf() : 0
    return right - left
  }),
)

const modelLabel = computed(() => props.config?.model || '未获取')

const tone = computed<'ok' | 'warn' | 'off' | 'unknown'>(() => {
  if (!props.config) return 'unknown'
  if (!props.config.enabled) return 'off'
  if (!props.config.configured) return 'warn'
  return 'ok'
})

const statusText = computed(() => {
  switch (tone.value) {
    case 'ok':
      return '已就绪'
    case 'warn':
      return '未配置 API Key'
    case 'off':
      return 'AI 功能已关闭'
    default:
      return '状态未知'
  }
})

function timeText(value: string): string {
  if (!value) return ''
  const date = dayjs(value)
  if (!date.isValid()) return ''
  return date.isSame(dayjs(), 'day') ? date.format('HH:mm') : date.format('MM-DD')
}

function onProjectChange(value: unknown): void {
  if (value === null || value === undefined || value === '') {
    emit('update:projectId', null)
    return
  }
  const next = Number(value)
  emit('update:projectId', Number.isFinite(next) ? next : null)
}
</script>

<template>
  <aside class="chat-side">
    <div class="chat-side__head">
      <a-button type="primary" block @click="emit('new')">
        <PlusOutlined /> 新建对话
      </a-button>
    </div>

    <div class="chat-side__list astra-scroll">
      <a-spin :spinning="loading" size="small">
        <button
          v-for="item in sortedConversations"
          :key="item.id"
          type="button"
          class="conv"
          :class="{ 'conv--active': item.id === activeId }"
          @click="emit('select', item.id)"
        >
          <span class="conv__main">
            <span class="conv__title">{{ item.title || '未命名对话' }}</span>
            <span class="conv__meta">{{ timeText(item.updatedAt) }}</span>
          </span>
          <span
            class="conv__del"
            role="button"
            tabindex="-1"
            title="删除对话"
            @click.stop="emit('delete', item.id)"
          >
            <DeleteOutlined />
          </span>
        </button>

        <div v-if="!loading && !sortedConversations.length" class="chat-side__empty">
          <p>还没有对话</p>
          <span>点上方「新建对话」开始，或直接在右侧输入问题。</span>
        </div>
      </a-spin>
    </div>

    <div class="chat-side__project">
      <span class="chat-side__label">项目上下文</span>
      <a-select
        class="chat-side__select"
        size="small"
        placeholder="不绑定项目"
        allow-clear
        :value="projectId ?? undefined"
        :options="projectOptions"
        @change="onProjectChange"
      />
      <span class="chat-side__hint">新会话会绑定所选项目，AI 默认按该项目回答</span>
    </div>

    <div class="chat-side__model" :class="`chat-side__model--${tone}`">
      <span class="model-dot"></span>
      <span class="model-text">模型：{{ modelLabel }}</span>
      <span class="model-state">{{ statusText }}</span>
    </div>
    <router-link
      v-if="tone === 'warn' || tone === 'off'"
      to="/settings"
      class="chat-side__settings"
    >
      <WarningOutlined /> 去设置里补全模型配置
    </router-link>
  </aside>
</template>

<style scoped>
.chat-side {
  width: 280px;
  flex: 0 0 280px;
  display: flex;
  flex-direction: column;
  border-right: 1px solid var(--astra-border);
  background: #fbfbfe;
  min-height: 0;
}

.chat-side__head {
  padding: 14px 14px 10px;
}

.chat-side__list {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 0 8px 8px;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.conv {
  position: relative;
  display: flex;
  align-items: center;
  gap: 6px;
  width: 100%;
  padding: 8px 10px;
  border: 1px solid transparent;
  border-radius: 9px;
  background: transparent;
  text-align: left;
  cursor: pointer;
  color: var(--astra-text-secondary);
  transition: background 0.15s ease, border-color 0.15s ease, color 0.15s ease;
}

.conv:hover {
  background: #f2f3fa;
}

.conv--active {
  background: #fff;
  border-color: #dfe3f4;
  color: var(--astra-text);
  box-shadow: 0 6px 16px -14px rgba(15, 23, 42, 0.6);
}

.conv__main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.conv__title {
  font-size: 13px;
  font-weight: 500;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.conv__meta {
  font-size: 11px;
  color: var(--astra-text-muted);
}

.conv__del {
  flex: 0 0 auto;
  width: 22px;
  height: 22px;
  border-radius: 6px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  color: #b7bfd0;
  opacity: 0;
  transition: opacity 0.15s ease, background 0.15s ease, color 0.15s ease;
}

.conv:hover .conv__del,
.conv--active .conv__del {
  opacity: 1;
}

.conv__del:hover {
  background: #fdecec;
  color: var(--astra-danger);
}

.chat-side__empty {
  padding: 26px 10px;
  text-align: center;
}

.chat-side__empty p {
  margin: 0 0 4px;
  font-size: 13px;
  color: var(--astra-text-secondary);
}

.chat-side__empty span {
  font-size: 11.5px;
  line-height: 1.6;
  color: var(--astra-text-muted);
}

.chat-side__project {
  padding: 10px 14px;
  border-top: 1px solid var(--astra-border);
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.chat-side__label {
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.04em;
  text-transform: uppercase;
  color: var(--astra-text-muted);
}

.chat-side__select {
  width: 100%;
}

.chat-side__hint {
  font-size: 11px;
  line-height: 1.5;
  color: #b4bccd;
}

.chat-side__model {
  display: flex;
  align-items: center;
  gap: 7px;
  padding: 10px 14px;
  border-top: 1px solid var(--astra-border);
  font-size: 12px;
  color: var(--astra-text-secondary);
  background: #f7f8fd;
}

.model-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex: 0 0 8px;
  background: #cbd5e1;
}

.chat-side__model--ok .model-dot {
  background: var(--astra-success);
  box-shadow: 0 0 0 3px rgba(22, 163, 74, 0.14);
}

.chat-side__model--warn .model-dot {
  background: var(--astra-warning);
  box-shadow: 0 0 0 3px rgba(245, 158, 11, 0.16);
}

.chat-side__model--off .model-dot {
  background: var(--astra-danger);
  box-shadow: 0 0 0 3px rgba(220, 38, 38, 0.12);
}

.model-text {
  font-weight: 500;
  color: var(--astra-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.model-state {
  margin-left: auto;
  font-size: 11px;
  color: var(--astra-text-muted);
  flex: 0 0 auto;
}

.chat-side__model--warn .model-state {
  color: #b45309;
}

.chat-side__model--off .model-state {
  color: var(--astra-danger);
}

.chat-side__settings {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 0 14px 12px;
  font-size: 11.5px;
  color: #b45309;
  text-decoration: none;
  background: #f7f8fd;
}

.chat-side__settings:hover {
  text-decoration: underline;
}

@media (max-width: 980px) {
  .chat-side {
    width: 100%;
    flex: 0 0 auto;
    max-height: 280px;
    border-right: none;
    border-bottom: 1px solid var(--astra-border);
  }

  .chat-side__project {
    display: none;
  }
}
</style>
