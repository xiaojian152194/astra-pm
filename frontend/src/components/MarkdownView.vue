<script setup lang="ts">
/**
 * Markdown 渲染组件（AI 助手 / 知识库问答共用）。
 * 渲染逻辑在 utils/markdown.ts，这里只负责挂载与样式；streaming 时在末尾补光标。
 */
import { computed } from 'vue'
import { renderMarkdown } from '@/utils/markdown'

const props = withDefaults(
  defineProps<{
    source: string
    streaming?: boolean
  }>(),
  { source: '', streaming: false },
)

const html = computed(() => renderMarkdown(props.source))
</script>

<template>
  <div class="markdown-view">
    <div class="markdown-view__body" v-html="html"></div>
    <span v-if="streaming" class="md-caret"></span>
  </div>
</template>

<style scoped>
.markdown-view {
  font-size: 13.5px;
  line-height: 1.75;
  color: var(--astra-text, #0f172a);
  word-break: break-word;
}

.markdown-view :deep(.md-p) {
  margin: 0 0 8px;
}

.markdown-view :deep(.md-p:last-child) {
  margin-bottom: 0;
}

.markdown-view :deep(.md-h) {
  margin: 14px 0 8px;
  font-weight: 650;
  line-height: 1.4;
  color: var(--astra-text, #0f172a);
}

.markdown-view :deep(.md-h:first-child) {
  margin-top: 0;
}

.markdown-view :deep(.md-list) {
  margin: 0 0 8px;
  padding-left: 20px;
}

.markdown-view :deep(.md-list li) {
  margin: 3px 0;
}

.markdown-view :deep(.md-code) {
  padding: 1px 5px;
  border-radius: 5px;
  background: rgba(79, 70, 229, 0.09);
  color: #4338ca;
  font-size: 12.5px;
  font-family: 'JetBrains Mono', 'SFMono-Regular', Consolas, monospace;
}

.markdown-view :deep(.md-code-block) {
  margin: 10px 0;
  padding: 12px 14px;
  border-radius: 10px;
  background: #0f172a;
  color: #e2e8f0;
  overflow-x: auto;
  font-size: 12.5px;
  line-height: 1.65;
}

.markdown-view :deep(.md-code-block code) {
  font-family: 'JetBrains Mono', 'SFMono-Regular', Consolas, monospace;
  white-space: pre;
}

.markdown-view :deep(.md-link) {
  color: var(--astra-primary, #4f46e5);
  text-decoration: underline;
  text-underline-offset: 2px;
}

.markdown-view :deep(.md-table-wrap) {
  margin: 8px 0 10px;
  overflow-x: auto;
}

.markdown-view :deep(.md-table) {
  border-collapse: collapse;
  width: 100%;
  font-size: 12.5px;
  line-height: 1.6;
}

.markdown-view :deep(.md-table th),
.markdown-view :deep(.md-table td) {
  border: 1px solid var(--astra-border, #e7e9f0);
  padding: 6px 10px;
  text-align: left;
  vertical-align: top;
}

.markdown-view :deep(.md-table th) {
  background: #f8f9fd;
  font-weight: 600;
  color: var(--astra-text, #0f172a);
  white-space: nowrap;
}

.markdown-view :deep(.md-table tbody tr:nth-child(even) td) {
  background: #fcfcfe;
}

.md-caret {
  display: inline-block;
  width: 6px;
  height: 14px;
  margin-left: 2px;
  vertical-align: -2px;
  background: currentColor;
  border-radius: 1px;
  animation: md-blink 1s steps(2, start) infinite;
}

@keyframes md-blink {
  50% {
    opacity: 0;
  }
}
</style>
