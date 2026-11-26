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
    /** 紧凑模式：所有命中排成一行横向滚动的胶囊 */
    compact?: boolean
  }>(),
  { label: '引用', compact: false },
)

const open = ref(false)
const active = ref<Citation | null>(null)

const items = computed(() => props.citations.filter((item) => Boolean(item && (item.content || item.documentTitle))))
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

    <!-- 紧凑模式：所有命中排成一行，横向滚动，不占纵向空间 -->
    <div v-if="compact" class="cite-chips">
      <button
        v-for="(citation, index) in items"
        :key="citation.chunkId || `${index}-${citation.documentTitle || ''}`"
        type="button"
        class="cite-chip"
        :title="citation.documentTitle || '未命名文档'"
        @click="openCitation(citation)"
      >
        <span class="cite-chip__index">{{ index + 1 }}</span>
        <span class="cite-chip__title">{{ citation.documentTitle || '未命名文档' }}</span>
        <span v-if="scoreText(citation)" class="cite-chip__score">{{ scoreText(citation) }}</span>
      </button>
    </div>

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

/* ---------- 紧凑模式：一行横向排列的胶囊，命中很多也不占纵向空间 ---------- */
.citation-list--compact {
  margin-top: 8px;
}

.cite-chips {
  display: flex;
  align-items: center;
  gap: 6px;
  overflow-x: auto;
  overflow-y: hidden;
  padding: 2px 0 6px;
  scrollbar-width: thin;
}

.cite-chips::-webkit-scrollbar {
  height: 5px;
}

.cite-chips::-webkit-scrollbar-thumb {
  background: #d9dcec;
  border-radius: 999px;
}

.cite-chip {
  flex: 0 0 auto;
  display: inline-flex;
  align-items: center;
  gap: 5px;
  max-width: 280px;
  padding: 2px 9px 2px 6px;
  border: 1px solid var(--astra-border);
  border-radius: 999px;
  background: #fff;
  cursor: pointer;
  white-space: nowrap;
  transition: border-color 0.15s ease, background 0.15s ease;
}

.cite-chip:hover {
  border-color: #c7cdf0;
  background: #f8f9ff;
}

.cite-chip__index {
  flex: 0 0 16px;
  width: 16px;
  height: 16px;
  border-radius: 50%;
  background: var(--astra-primary-soft);
  color: var(--astra-primary);
  font-size: 10px;
  font-weight: 600;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.cite-chip__title {
  min-width: 0;
  max-width: 190px;
  overflow: hidden;
  text-overflow: ellipsis;
  font-size: 11.5px;
  color: var(--astra-text-secondary);
}

.cite-chip__score {
  flex: 0 0 auto;
  font-size: 10px;
  color: var(--astra-text-muted);
}
</style>
