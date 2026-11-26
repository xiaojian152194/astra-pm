<script setup lang="ts">
/**
 * 引用卡片列表：SSE 的 citation 事件（AI 对话）与知识库问答的 references 都收敛成
 * 同一个 Citation 结构，点任意一张卡片用 Drawer 看全文片段。
 */
import { computed, ref } from 'vue'
import { FileTextOutlined, LinkOutlined } from '@antdv-next/icons'
import type { Citation } from '@/types/ai'

const props = withDefaults(
  defineProps<{
    citations: Citation[]
    /** 标题前缀，AI 对话用「引用」、知识库问答用「命中片段」 */
    label?: string
    /** 紧凑模式：单行列表 + 默认折叠，适合命中片段很多的场景 */
    compact?: boolean
    /** 紧凑模式下默认展示几条 */
    initial?: number
  }>(),
  { label: '引用', compact: false, initial: 5 },
)

const open = ref(false)
const active = ref<Citation | null>(null)
const expanded = ref(false)

const items = computed(() => props.citations.filter((item) => Boolean(item && (item.content || item.documentTitle))))
const visible = computed(() => (props.compact && !expanded.value ? items.value.slice(0, props.initial) : items.value))
const heading = computed(() => props.label || '引用')

function scoreText(citation: Citation): string {
  if (citation.score === null || citation.score === undefined) return ''
  const value = Number(citation.score)
  if (!Number.isFinite(value)) return ''
  // WeKnora 的 score 可能是 0~1 的相关度，也可能是重排分；统一保留 2 位
  return value >= 0 && value <= 1 ? `相关度 ${(value * 100).toFixed(0)}%` : `相关度 ${value.toFixed(2)}`
}

function openCitation(citation: Citation): void {
  active.value = citation
  open.value = true
}
</script>

<template>
  <div v-if="items.length" class="citation-list" :class="{ 'citation-list--compact': compact }">
    <div class="citation-list__head">
      <FileTextOutlined />
      <span>{{ heading }} {{ items.length }} 条</span>
      <span class="citation-list__hint">{{ compact ? '点击查看全文' : '点击查看全文片段' }}</span>
    </div>

    <!-- 紧凑模式：每条一行，只显示文档名与相关度 -->
    <ul v-if="compact" class="cite-rows">
      <li v-for="(citation, index) in visible" :key="citation.chunkId || `${index}-${citation.documentTitle || ''}`">
        <button type="button" class="cite-row" @click="openCitation(citation)">
          <span class="cite-row__index">{{ index + 1 }}</span>
          <span class="cite-row__title">{{ citation.documentTitle || '未命名文档' }}</span>
          <span v-if="scoreText(citation)" class="cite-row__score">{{ scoreText(citation) }}</span>
        </button>
      </li>
    </ul>

    <button
      v-if="compact && items.length > initial"
      type="button"
      class="cite-more"
      @click="expanded = !expanded"
    >
      {{ expanded ? '收起' : `展开全部 ${items.length} 条` }}
    </button>

    <div v-if="!compact" class="citation-list__grid">
      <button
        v-for="(citation, index) in items"
        :key="citation.chunkId || `${index}-${citation.documentTitle || ''}`"
        type="button"
        class="citation-card"
        @click="openCitation(citation)"
      >
        <span class="citation-card__index">{{ index + 1 }}</span>
        <span class="citation-card__body">
          <span class="citation-card__title">{{ citation.documentTitle || '未命名文档' }}</span>
          <span class="citation-card__snippet">{{ citation.content || '（无片段内容）' }}</span>
        </span>
        <span v-if="scoreText(citation)" class="citation-card__score">{{ scoreText(citation) }}</span>
      </button>
    </div>

    <a-drawer
      v-model:open="open"
      title="引用片段"
      placement="right"
      :size="520"
      destroy-on-hidden
    >
      <template #extra>
        <a-tag v-if="active && scoreText(active)" variant="filled" color="#4F46E5">
          {{ scoreText(active) }}
        </a-tag>
      </template>

      <div v-if="active" class="citation-detail">
        <h4 class="citation-detail__title">
          <FileTextOutlined /> {{ active.documentTitle || '未命名文档' }}
        </h4>
        <p class="citation-detail__content">{{ active.content || '（无片段内容）' }}</p>
        <div class="citation-detail__meta">
          <span v-if="active.chunkId"><LinkOutlined /> 片段 ID：{{ active.chunkId }}</span>
          <span v-if="active.documentId">文档 ID：{{ active.documentId }}</span>
        </div>
      </div>
      <a-empty v-else description="没有可展示的片段" />
    </a-drawer>
  </div>
</template>

<style scoped>
.citation-list {
  margin-top: 10px;
}

.citation-list__head {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--astra-text-muted);
  margin-bottom: 6px;
}

.citation-list__hint {
  margin-left: auto;
  font-size: 11px;
  color: #b4bccd;
}

.citation-list__grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
  gap: 8px;
}

.citation-card {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  text-align: left;
  padding: 9px 10px;
  border: 1px solid var(--astra-border);
  border-radius: 10px;
  background: #fff;
  cursor: pointer;
  min-width: 0;
  transition: border-color 0.16s ease, box-shadow 0.16s ease, transform 0.16s ease;
}

.citation-card:hover {
  border-color: #c7cdf0;
  box-shadow: 0 6px 16px -12px rgba(79, 70, 229, 0.7);
  transform: translateY(-1px);
}

.citation-card__index {
  flex: 0 0 18px;
  width: 18px;
  height: 18px;
  border-radius: 5px;
  background: var(--astra-primary-soft);
  color: var(--astra-primary);
  font-size: 11px;
  font-weight: 600;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.citation-card__body {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.citation-card__title {
  font-size: 12.5px;
  font-weight: 550;
  color: var(--astra-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.citation-card__snippet {
  font-size: 11.5px;
  line-height: 1.5;
  color: var(--astra-text-muted);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.citation-card__score {
  flex: 0 0 auto;
  font-size: 10.5px;
  color: var(--astra-text-muted);
  background: #f4f5fa;
  border-radius: 999px;
  padding: 1px 7px;
}

.citation-detail__title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 14px;
  font-weight: 600;
  color: var(--astra-text);
  margin: 0 0 12px;
}

.citation-detail__content {
  font-size: 13px;
  line-height: 1.8;
  color: var(--astra-text-secondary);
  white-space: pre-wrap;
  word-break: break-word;
  background: #f8f9fd;
  border: 1px solid var(--astra-border);
  border-radius: 12px;
  padding: 14px 16px;
  margin: 0;
}

.citation-detail__meta {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin-top: 14px;
  font-size: 11.5px;
  color: var(--astra-text-muted);
}

/* ---------- 紧凑模式：单行列表，命中很多时也不占地方 ---------- */
.citation-list--compact {
  margin-top: 8px;
}

.cite-rows {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.cite-row {
  width: 100%;
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 3px 6px;
  border: none;
  border-radius: 6px;
  background: transparent;
  cursor: pointer;
  text-align: left;
  min-width: 0;
  transition: background 0.15s ease;
}

.cite-row:hover {
  background: #f5f6fb;
}

.cite-row__index {
  flex: 0 0 16px;
  width: 16px;
  height: 16px;
  border-radius: 4px;
  background: var(--astra-primary-soft);
  color: var(--astra-primary);
  font-size: 10px;
  font-weight: 600;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.cite-row__title {
  flex: 1;
  min-width: 0;
  font-size: 11.5px;
  line-height: 1.4;
  color: var(--astra-text-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.cite-row__score {
  flex: 0 0 auto;
  font-size: 10px;
  color: var(--astra-text-muted);
  background: #f4f5fa;
  border-radius: 999px;
  padding: 0 6px;
  line-height: 16px;
}

.cite-more {
  margin-top: 4px;
  padding: 2px 6px;
  border: none;
  background: none;
  cursor: pointer;
  font-size: 11px;
  color: var(--astra-primary);
}

.cite-more:hover {
  text-decoration: underline;
}
</style>
