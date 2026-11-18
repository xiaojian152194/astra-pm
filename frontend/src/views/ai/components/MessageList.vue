<script setup lang="ts">
/**
 * 消息流：用户消息右侧气泡，助手消息左侧（Markdown + 工具卡片 + 引用）。
 *
 * Markdown 不走第三方库，自己写了个够用的轻量渲染：
 * `**粗体**`、行内 `code`、``` 代码块```、`- 列表` / `1. 列表`、`#` 标题、`[文本](链接)`。
 * 渲染前先整体 HTML 转义，因此 v-html 是安全的。
 */
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { ArrowDownOutlined, BulbOutlined, LoadingOutlined, RobotOutlined, UserOutlined } from '@antdv-next/icons'
import ToolCallCard from './ToolCallCard.vue'
import CitationList from './CitationList.vue'
import { aiToolLabel, type ChatMessage } from '@/types/ai'

const props = defineProps<{
  messages: ChatMessage[]
  /** 正在拉历史消息 */
  loading?: boolean
}>()

const emit = defineEmits<{ (e: 'suggest', text: string): void }>()

/* ------------------------------------------------------------------ */
/* 轻量 Markdown                                                       */
/* ------------------------------------------------------------------ */

const ESCAPE_MAP: Record<string, string> = {
  '&': '&amp;',
  '<': '&lt;',
  '>': '&gt;',
  '"': '&quot;',
  "'": '&#39;',
}

function escapeHtml(text: string): string {
  return text.replace(/[&<>"']/g, (ch) => ESCAPE_MAP[ch] ?? ch)
}

/** 行内格式：先切出行内代码，再处理链接与粗体 */
function renderInline(text: string): string {
  return text
    .split(/(`[^`\n]+`)/g)
    .map((part) => {
      if (part.length > 2 && part.startsWith('`') && part.endsWith('`')) {
        return `<code class="md-code">${part.slice(1, -1)}</code>`
      }
      return part
        .replace(
          /\[([^\]\n]+)\]\((https?:\/\/[^\s)]+)\)/g,
          '<a class="md-link" href="$2" target="_blank" rel="noopener noreferrer">$1</a>',
        )
        .replace(/\*\*([^*\n]+)\*\*/g, '<strong>$1</strong>')
    })
    .join('')
}

/** 块级格式：标题 / 有序无序列表 / 段落 */
function renderBlocks(text: string): string {
  const lines = text.split('\n')
  const out: string[] = []
  let listType: 'ul' | 'ol' | null = null
  let paragraph: string[] = []

  const flushParagraph = (): void => {
    if (!paragraph.length) return
    out.push(`<p class="md-p">${renderInline(paragraph.join('<br>'))}</p>`)
    paragraph = []
  }
  const closeList = (): void => {
    if (!listType) return
    out.push(`</${listType}>`)
    listType = null
  }

  for (const line of lines) {
    const trimmed = line.trim()
    if (!trimmed) {
      flushParagraph()
      closeList()
      continue
    }

    const headingMatch = /^(#{1,6})\s+(.*)$/.exec(trimmed)
    if (headingMatch) {
      flushParagraph()
      closeList()
      const level = Math.min(headingMatch[1].length + 2, 5)
      out.push(`<h${level} class="md-h">${renderInline(headingMatch[2])}</h${level}>`)
      continue
    }

    const orderedMatch = /^(\d+)[.)]\s+(.*)$/.exec(trimmed)
    if (orderedMatch) {
      flushParagraph()
      if (listType !== 'ol') {
        closeList()
        out.push('<ol class="md-list">')
        listType = 'ol'
      }
      out.push(`<li>${renderInline(orderedMatch[2])}</li>`)
      continue
    }

    const bulletMatch = /^[-*+]\s+(.*)$/.exec(trimmed)
    if (bulletMatch) {
      flushParagraph()
      if (listType !== 'ul') {
        closeList()
        out.push('<ul class="md-list">')
        listType = 'ul'
      }
      out.push(`<li>${renderInline(bulletMatch[1])}</li>`)
      continue
    }

    closeList()
    paragraph.push(trimmed)
  }

  flushParagraph()
  closeList()
  return out.join('')
}

function renderMarkdown(source: string): string {
  if (!source) return ''
  const escaped = escapeHtml(source.replace(/\r\n?/g, '\n'))
  return escaped
    .split(/```/)
    .map((segment, index) => {
      if (index % 2 === 0) return renderBlocks(segment)
      // 代码块：首行若是语言标识则丢掉；流式未闭合时也按代码块渲染，避免闪烁
      const lines = segment.replace(/^\n/, '').split('\n')
      const first = (lines[0] ?? '').trim()
      const body = /^[A-Za-z0-9+#._-]{1,20}$/.test(first) ? lines.slice(1) : lines
      return `<pre class="md-code-block"><code>${body.join('\n').replace(/\n$/, '')}</code></pre>`
    })
    .join('')
}

/** 逐条缓存：流式时只有正在变化的那条会真正重新解析 */
const renderCache = new Map<string, { source: string; html: string }>()

function htmlOf(message: ChatMessage): string {
  const key = String(message.id)
  const cached = renderCache.get(key)
  if (cached && cached.source === message.content) return cached.html
  const html = renderMarkdown(message.content)
  renderCache.set(key, { source: message.content, html })
  return html
}

/** 正在生成时在正文末尾补一个闪烁光标，模拟打字机 */
function bubbleHtml(message: ChatMessage): string {
  const html = htmlOf(message)
  if (!html || !message.streaming) return html
  return html + '<span class="md-caret"></span>'
}

/* ------------------------------------------------------------------ */
/* 滚动                                                                */
/* ------------------------------------------------------------------ */

const scroller = ref<HTMLElement | null>(null)
const stick = ref(true)

function onScroll(): void {
  const el = scroller.value
  if (!el) return
  stick.value = el.scrollHeight - el.scrollTop - el.clientHeight < 80
}

function scrollToBottom(): void {
  const el = scroller.value
  if (!el) return
  el.scrollTop = el.scrollHeight
  stick.value = true
}

onMounted(() => {
  // 从「需求拆解」切回来时组件会重建，进来先贴底
  void nextTick(scrollToBottom)
})

watch(
  () => {
    const last = props.messages[props.messages.length - 1]
    return [
      props.messages.length,
      last?.content.length ?? 0,
      last?.toolCalls?.length ?? 0,
      last?.streaming ?? false,
      props.loading ?? false,
    ]
  },
  () => {
    if (stick.value) void nextTick(scrollToBottom)
  },
  { flush: 'post' },
)

/* ------------------------------------------------------------------ */
/* 派生状态                                                            */
/* ------------------------------------------------------------------ */

const lastMessage = computed<ChatMessage | null>(() => props.messages[props.messages.length - 1] ?? null)

/** 当前正在跑的工具名（用于气泡底部「正在调用工具…」） */
const runningToolLabel = computed(() => {
  const message = lastMessage.value
  if (!message || message.role !== 'assistant') return ''
  const calls = message.toolCalls ?? []
  for (let i = calls.length - 1; i >= 0; i -= 1) {
    if (calls[i].status === 'running') return aiToolLabel(calls[i].name)
  }
  return ''
})

const showWelcome = computed(() => !props.loading && !props.messages.length)

const suggestions = [
  '帮我总结一下这个项目现在的进展和风险',
  '列出本周到期的任务，按负责人分组',
  '把「优化新手引导」这个需求拆成可执行任务',
  '团队最近谁的任务最多？帮我看看负载',
]

function isConfigHint(text?: string | null): boolean {
  if (!text) return false
  return /api\s*key|未配置|模型未配置|请在设置/i.test(text)
}

function isAuthHint(text?: string | null): boolean {
  if (!text) return false
  return /登录|未授权|401/.test(text ?? '')
}

function pick(text: string): void {
  emit('suggest', text)
}
</script>

<template>
  <div class="msg-wrap">
    <div ref="scroller" class="msg-list astra-scroll" @scroll.passive="onScroll">
      <!-- 空态：欢迎 + 快捷提问 -->
      <div v-if="showWelcome" class="welcome">
        <div class="welcome__badge"><RobotOutlined /></div>
        <h3 class="welcome__title">我是你的项目助手</h3>
        <p class="welcome__desc">
          我读过当前工作区的项目、任务和成员数据，可以查进度、找风险、建任务，也能翻知识库里的文档。
        </p>
        <div class="welcome__suggest">
          <button
            v-for="item in suggestions"
            :key="item"
            type="button"
            class="welcome__chip"
            @click="pick(item)"
          >
            <BulbOutlined /> {{ item }}
          </button>
        </div>
      </div>

      <div v-if="loading" class="msg-loading">
        <a-spin size="small" />
        <span>正在加载对话…</span>
      </div>

      <div
        v-for="item in messages"
        :key="item.id"
        class="msg"
        :class="item.role === 'user' ? 'msg--user' : 'msg--assistant'"
      >
        <div class="msg__avatar" :class="`msg__avatar--${item.role}`">
          <UserOutlined v-if="item.role === 'user'" />
          <RobotOutlined v-else />
        </div>

        <div class="msg__body">
          <!-- 工具调用卡片：嵌在助手气泡上方，按发生顺序排列 -->
          <div v-if="item.toolCalls && item.toolCalls.length" class="msg__tools">
            <ToolCallCard v-for="(call, index) in item.toolCalls" :key="`${item.id}-tool-${index}`" :call="call" />
          </div>

          <div
            v-if="item.content"
            class="msg__bubble"
            :class="{ 'msg__bubble--user': item.role === 'user' }"
            v-html="bubbleHtml(item)"
          ></div>

          <div
            v-if="item.role === 'assistant' && item.streaming && !item.content"
            class="msg__bubble msg__bubble--thinking"
          >
            <span class="thinking-dot"></span>
            <span class="thinking-dot"></span>
            <span class="thinking-dot"></span>
          </div>


          <div v-if="item.streaming && runningToolLabel" class="msg__calling">
            <LoadingOutlined spin /> 正在调用工具：{{ runningToolLabel }}…
          </div>

          <a-alert
            v-if="item.error"
            type="error"
            show-icon
            class="msg__error"
            :title="item.error"
            :description="isConfigHint(item.error) ? '在设置页填写 LLM 的 baseUrl / API Key / 模型名后即可开始对话。' : undefined"
          >
            <template v-if="isConfigHint(item.error) || isAuthHint(item.error)" #action>
              <router-link to="/settings">
                <a-button size="small" type="primary" ghost>去设置</a-button>
              </router-link>
            </template>
          </a-alert>

          <CitationList v-if="item.citations && item.citations.length" :citations="item.citations" />

          <div v-if="item.stopped" class="msg__note">已停止生成</div>
          <div
            v-if="item.role === 'assistant' && item.promptTokens !== undefined && item.completionTokens !== undefined"
            class="msg__usage"
          >
            本轮消耗 {{ item.promptTokens }} + {{ item.completionTokens }} tokens
          </div>
        </div>
      </div>
    </div>

    <button v-if="!stick && messages.length" type="button" class="msg-bottom" @click="scrollToBottom">
      <ArrowDownOutlined /> 回到底部
    </button>
  </div>
</template>

<style scoped>
.msg-wrap {
  position: relative;
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.msg-list {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 20px 22px 8px;
  display: flex;
  flex-direction: column;
  gap: 18px;
}

/* ---------- 空态 ---------- */
.welcome {
  margin: auto;
  max-width: 560px;
  text-align: center;
  padding: 24px 12px 8px;
}

.welcome__badge {
  width: 52px;
  height: 52px;
  margin: 0 auto 14px;
  border-radius: 16px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 24px;
  color: #fff;
  background: linear-gradient(135deg, #6366f1, #4f46e5 60%, #3730a3);
  box-shadow: 0 12px 26px -14px rgba(79, 70, 229, 0.9);
}

.welcome__title {
  margin: 0 0 6px;
  font-size: 17px;
  font-weight: 650;
  color: var(--astra-text);
}

.welcome__desc {
  margin: 0 0 18px;
  font-size: 13px;
  line-height: 1.7;
  color: var(--astra-text-muted);
}

.welcome__suggest {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(230px, 1fr));
  gap: 8px;
}

.welcome__chip {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  padding: 10px 12px;
  border: 1px solid var(--astra-border);
  border-radius: 10px;
  background: #fff;
  color: var(--astra-text-secondary);
  font-size: 12.5px;
  text-align: left;
  cursor: pointer;
  transition: border-color 0.16s ease, color 0.16s ease, box-shadow 0.16s ease;
}

.welcome__chip:hover {
  border-color: #c7cdf0;
  color: var(--astra-primary);
  box-shadow: 0 8px 18px -14px rgba(79, 70, 229, 0.8);
}

.msg-loading {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: auto;
  font-size: 12.5px;
  color: var(--astra-text-muted);
}

/* ---------- 消息 ---------- */
.msg {
  display: flex;
  gap: 10px;
  min-width: 0;
}

.msg--user {
  flex-direction: row-reverse;
}

.msg__avatar {
  flex: 0 0 30px;
  width: 30px;
  height: 30px;
  border-radius: 9px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 14px;
  margin-top: 2px;
}

.msg__avatar--assistant {
  background: linear-gradient(135deg, #6366f1, #4338ca);
  color: #fff;
}

.msg__avatar--user {
  background: #eef1f8;
  color: var(--astra-text-secondary);
}

.msg__body {
  min-width: 0;
  max-width: min(720px, 82%);
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.msg--user .msg__body {
  align-items: flex-end;
}

.msg__tools {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.msg__bubble {
  padding: 11px 14px;
  border-radius: 12px;
  border: 1px solid var(--astra-border);
  background: #fff;
  font-size: 13.5px;
  line-height: 1.75;
  color: var(--astra-text);
  word-break: break-word;
  overflow: hidden;
}

.msg__bubble--user {
  background: linear-gradient(135deg, #4f46e5, #4338ca);
  border-color: transparent;
  color: #f8fafc;
  border-bottom-right-radius: 4px;
}

.msg--assistant .msg__bubble {
  border-bottom-left-radius: 4px;
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.03);
}

.msg__bubble--thinking {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 14px;
}

.thinking-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #c3c9d9;
  animation: thinking 1.1s infinite ease-in-out;
}

.thinking-dot:nth-child(2) {
  animation-delay: 0.16s;
}

.thinking-dot:nth-child(3) {
  animation-delay: 0.32s;
}

@keyframes thinking {
  0%,
  80%,
  100% {
    opacity: 0.35;
    transform: translateY(0);
  }
  40% {
    opacity: 1;
    transform: translateY(-3px);
  }
}

.msg__bubble--user :deep(.md-caret) {
  background: rgba(248, 250, 252, 0.85);
}

:deep(.md-caret) {
  display: inline-block;
  width: 2px;
  height: 13px;
  margin-left: 2px;
  vertical-align: -2px;
  border-radius: 1px;
  background: var(--astra-primary);
  animation: caret 1s steps(2) infinite;
}

@keyframes caret {
  0%,
  50% {
    opacity: 1;
  }
  50.01%,
  100% {
    opacity: 0;
  }
}

.msg__calling {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--astra-primary);
  background: #f2f4ff;
  border-radius: 999px;
  padding: 3px 10px;
  width: fit-content;
}

.msg__error {
  border-radius: 10px;
}

.msg__note {
  font-size: 11.5px;
  color: var(--astra-text-muted);
}

.msg__usage {
  font-size: 11px;
  color: #b4bccd;
}

.msg-bottom {
  position: absolute;
  right: 22px;
  bottom: 12px;
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 5px 11px;
  border-radius: 999px;
  border: 1px solid var(--astra-border);
  background: #fff;
  color: var(--astra-text-secondary);
  font-size: 11.5px;
  cursor: pointer;
  box-shadow: 0 8px 20px -14px rgba(15, 23, 42, 0.6);
}

/* ---------- Markdown（v-html 内容需要 :deep） ---------- */
:deep(.md-p) {
  margin: 0 0 8px;
}

:deep(.md-p:last-child) {
  margin-bottom: 0;
}

:deep(.md-h) {
  margin: 12px 0 8px;
  font-weight: 650;
  line-height: 1.4;
  color: var(--astra-text);
}

:deep(.md-h:first-child) {
  margin-top: 0;
}

:deep(.md-list) {
  margin: 0 0 8px;
  padding-left: 20px;
}

:deep(.md-list li) {
  margin: 2px 0;
}

:deep(.md-code) {
  padding: 1px 5px;
  border-radius: 5px;
  background: rgba(79, 70, 229, 0.09);
  color: #4338ca;
  font-size: 12.5px;
  font-family: 'JetBrains Mono', 'SFMono-Regular', Consolas, monospace;
}

:deep(.md-code-block) {
  margin: 8px 0;
  padding: 11px 13px;
  border-radius: 10px;
  background: #0f172a;
  color: #dbe4f3;
  overflow-x: auto;
  font-size: 12px;
  line-height: 1.65;
  font-family: 'JetBrains Mono', 'SFMono-Regular', Consolas, monospace;
  white-space: pre;
}

:deep(.md-code-block code) {
  font-family: inherit;
}

:deep(.md-link) {
  color: var(--astra-primary);
  text-decoration: none;
  border-bottom: 1px solid rgba(79, 70, 229, 0.35);
}

:deep(.md-link:hover) {
  border-bottom-color: var(--astra-primary);
}

/* 用户气泡里的 Markdown 反色微调 */
.msg__bubble--user :deep(.md-link) {
  color: #e0e7ff;
  border-bottom-color: rgba(224, 231, 255, 0.5);
}

.msg__bubble--user :deep(.md-code) {
  background: rgba(255, 255, 255, 0.16);
  color: #f1f5f9;
}

.msg__bubble--user :deep(.md-h) {
  color: #f8fafc;
}
</style>
