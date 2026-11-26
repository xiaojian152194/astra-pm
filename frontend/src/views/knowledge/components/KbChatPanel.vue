<script setup lang="ts">
/**
 * 知识库 RAG 问答：/kb/chat 是 SSE，事件 delta / citation / done / error。
 * 引用卡片复用 AI 对话那套 CitationList（SearchHit 与 Citation 结构一致）。
 */
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { message } from 'antdv-next'
import { LoadingOutlined, SendOutlined, StopOutlined } from '@antdv-next/icons'
import CitationList from '@/views/ai/components/CitationList.vue'
import MarkdownView from '@/components/MarkdownView.vue'
import * as kbApi from '@/api/kb'
import type { Citation } from '@/types/ai'
import { toCitation, type KbCitationEvent } from '@/types/kb'

const props = defineProps<{
  /** 检索范围（当前知识库） */
  kbIds: string[]
  kbName?: string
}>()

const router = useRouter()

const question = ref('')
const lastQuestion = ref('')
const answer = ref('')
const citations = ref<Citation[]>([])
const answering = ref(false)
const error = ref<string | null>(null)
const sessionId = ref<string | null>(null)

/**
 * WeKnora 会在答案正文里插入 `&lt;kb doc="xxx" chunk_id="..." /&gt;` 这样的引用锚点。
 * 直接渲染会看到一堆原始标签，这里换成 [n] 与下方「命中片段」的序号对应；
 * 对不上号的就丢掉，避免正文里出现杂讯。
 */
const citationIndex = computed(() => {
  const map = new Map<string, number>()
  citations.value.forEach((item, index) => {
    if (item.documentTitle) map.set(item.documentTitle, index + 1)
  })
  return map
})

const displayAnswer = computed(() => {
  if (!answer.value) return ''
  return answer.value
    .replace(/<\/?(?:kb|ref|citation)\b[^>]*>/gi, (tag) => {
      const doc = /doc="([^"]*)"/i.exec(tag)?.[1]
      const n = doc ? citationIndex.value.get(doc) : undefined
      return n ? `[${n}]` : ''
    })
    .replace(/[ \t]{2,}/g, ' ')
    .replace(/ +([，。；：、）])/g, '$1')
})

let controller: AbortController | null = null

const canAsk = computed(() => Boolean(question.value.trim()) && !answering.value && props.kbIds.length > 0)

const scopeText = computed(() => (props.kbName ? `检索范围：${props.kbName}` : '未选择知识库'))

function friendlyError(raw?: string | null): string {
  const text = (raw ?? '').trim()
  if (!text) return '知识库问答失败，请稍后重试'
  if (/failed to fetch|networkerror|load failed/i.test(text)) {
    return '无法连接后端服务，请确认 8080 端口的后端已启动'
  }
  return text
}

async function ask(): Promise<void> {
  const query = question.value.trim()
  if (!query || answering.value) return
  if (!props.kbIds.length) {
    message.warning('先在左侧选择一个知识库')
    return
  }

  question.value = ''
  lastQuestion.value = query
  answer.value = ''
  citations.value = []
  error.value = null
  answering.value = true
  controller = new AbortController()
  const abort = controller

  try {
    await kbApi.streamChat(
      { kbIds: [...props.kbIds], query, sessionId: sessionId.value },
      {
        onEvent: (name, data) => {
          if (name === 'delta') {
            const payload = data as { text?: string }
            if (typeof payload?.text === 'string') answer.value += payload.text
            return
          }
          if (name === 'citation') {
            const payload = data as KbCitationEvent
            for (const hit of payload?.references ?? []) citations.value.push(toCitation(hit))
            return
          }
          if (name === 'done') {
            const payload = data as { sessionId?: string }
            if (typeof payload?.sessionId === 'string') sessionId.value = payload.sessionId
            return
          }
          if (name === 'error') {
            const payload = data as { message?: string }
            error.value = friendlyError(payload?.message)
          }
        },
        onError: (cause) => {
          error.value = friendlyError(cause.message)
        },
      },
      abort.signal,
    )
  } finally {
    if (controller === abort) controller = null
    answering.value = false
  }
}

function stop(): void {
  if (controller) {
    controller.abort()
    controller = null
  }
  answering.value = false
  message.info('已停止生成')
}

function onKeydown(event: KeyboardEvent): void {
  if (event.key !== 'Enter' || event.shiftKey || event.isComposing) return
  event.preventDefault()
  if (!canAsk.value) return
  void ask()
}

function goSettings(): void {
  void router.push('/settings')
}

// 切换知识库时清空上一轮的问答与 WeKnora 会话，避免串库
watch(
  () => props.kbIds.join(','),
  () => {
    if (controller) {
      controller.abort()
      controller = null
    }
    answering.value = false
    answer.value = ''
    citations.value = []
    error.value = null
    lastQuestion.value = ''
    sessionId.value = null
    question.value = ''
  },
)

onBeforeUnmount(() => {
  if (controller) {
    controller.abort()
    controller = null
  }
})
</script>

<template>
  <section class="kb-chat">
    <div class="kb-chat__head">
      <div class="kb-chat__heading">
        <h3 class="kb-chat__title">知识库问答</h3>
        <a-tag variant="filled" color="#4F46E5" class="kb-chat__scope">{{ scopeText }}</a-tag>
      </div>
      <span class="kb-chat__hint">答案由命中片段拼装，引用可点开看原文</span>
    </div>

    <div class="kb-chat__body astra-scroll">
      <div v-if="!lastQuestion && !answering" class="kb-chat__placeholder">
        <p class="kb-chat__placeholder-title">问点什么？</p>
        <p class="kb-chat__placeholder-desc">
          例如「这份需求文档的验收标准是什么」「上一版方案里为什么放弃本地缓存」
        </p>
      </div>

      <template v-else>
        <div class="qa">
          <span class="qa__badge">问</span>
          <p class="qa__question">{{ lastQuestion }}</p>
        </div>

        <div class="qa qa--answer">
          <span class="qa__badge qa__badge--answer">答</span>
          <div class="qa__body">
            <MarkdownView
              v-if="displayAnswer"
              :source="displayAnswer"
              :streaming="answering"
              class="qa__answer"
            />
            <p v-else-if="answering" class="qa__thinking"><LoadingOutlined spin /> 正在检索片段并生成答案…</p>

            <a-alert
              v-if="error"
              type="error"
              show-icon
              class="qa__error"
              :title="error"
              description="知识库不可用或凭据失效时先检查设置里的 WeKnora 配置。"
            >
              <template #action>
                <a-button size="small" type="primary" ghost @click="goSettings">去设置</a-button>
              </template>
            </a-alert>

            <CitationList
              v-if="citations.length"
              :citations="citations"
              label="命中片段"
              compact
            />

            <div v-if="answering" class="qa__stop">
              <a-button size="small" @click="stop"><StopOutlined /> 停止</a-button>
            </div>
          </div>
        </div>
      </template>
    </div>

    <div class="kb-chat__composer">
      <a-textarea
        v-model:value="question"
        class="kb-chat__input"
        :auto-size="{ minRows: 1, maxRows: 4 }"
        :maxlength="1000"
        :disabled="!kbIds.length"
        placeholder="向当前知识库提问…（Enter 发送 / Shift + Enter 换行）"
        @keydown="onKeydown"
      />
      <a-button type="primary" :disabled="!canAsk || !kbIds.length" :loading="answering" @click="ask">
        <SendOutlined v-if="!answering" /> 提问
      </a-button>
    </div>
  </section>
</template>

<style scoped>
.kb-chat {
  /* 知识库页的主区域：问答占满剩余高度，文档挪到抽屉里 */
  flex: 1 1 auto;
  min-height: 320px;
  min-width: 0;
  display: flex;
  flex-direction: column;
  background: #fff;
}

.kb-chat__head {
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 20px 8px;
  flex-wrap: wrap;
}

.kb-chat__heading {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.kb-chat__title {
  margin: 0;
  font-size: 14px;
  font-weight: 650;
  color: var(--astra-text);
}

.kb-chat__scope {
  border-radius: 999px;
  font-size: 10.5px;
  color: var(--astra-primary);
  max-width: 320px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.kb-chat__hint {
  font-size: 11px;
  color: var(--astra-text-muted);
}

.kb-chat__body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 4px 20px 12px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.kb-chat__placeholder {
  margin: auto;
  text-align: center;
  padding: 24px 12px;
}

.kb-chat__placeholder-title {
  margin: 0 0 4px;
  font-size: 13.5px;
  font-weight: 600;
  color: var(--astra-text-secondary);
}

.kb-chat__placeholder-desc {
  margin: 0;
  font-size: 12px;
  line-height: 1.7;
  color: var(--astra-text-muted);
}

.qa {
  display: flex;
  gap: 8px;
  min-width: 0;
}

.qa__badge {
  flex: 0 0 22px;
  width: 22px;
  height: 22px;
  border-radius: 7px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 11px;
  font-weight: 650;
  background: #eef1f8;
  color: var(--astra-text-secondary);
}

.qa__badge--answer {
  background: linear-gradient(135deg, #6366f1, #4338ca);
  color: #fff;
}

.qa__question {
  margin: 0;
  padding-top: 2px;
  font-size: 13.5px;
  font-weight: 550;
  color: var(--astra-text);
  line-height: 1.6;
}

.qa__body {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.qa__answer {
  margin: 0;
  font-size: 13.5px;
  line-height: 1.8;
  color: var(--astra-text-secondary);
  white-space: pre-wrap;
  word-break: break-word;
}

.qa__caret {
  display: inline-block;
  width: 2px;
  height: 13px;
  margin-left: 2px;
  vertical-align: -2px;
  background: var(--astra-primary);
  animation: kb-caret 1s steps(2) infinite;
}

@keyframes kb-caret {
  0%,
  50% {
    opacity: 1;
  }
  50.01%,
  100% {
    opacity: 0;
  }
}

.qa__thinking {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  margin: 0;
  font-size: 12.5px;
  color: var(--astra-text-muted);
}

.qa__error {
  border-radius: 10px;
}

.qa__stop {
  display: flex;
}

.kb-chat__composer {
  flex: 0 0 auto;
  display: flex;
  align-items: flex-end;
  gap: 8px;
  padding: 10px 20px 14px;
  border-top: 1px solid var(--astra-border);
}

.kb-chat__input {
  flex: 1;
  min-width: 0;
  border-radius: 10px;
}
</style>
