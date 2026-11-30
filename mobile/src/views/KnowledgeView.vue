<script setup lang="ts">
import { computed, nextTick, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { message } from '@antdv-next/mobile'
import * as api from '@/api'
import { postSse } from '@/api/sse'
import { renderMarkdown } from '@/utils/markdown'
import type { KbInfo } from '@/api'

const router = useRouter()
const bases = ref<KbInfo[]>([])
const activeId = ref<string | null>(null)
const connected = ref<boolean | null>(null)
const healthMsg = ref('')
const loading = ref(true)

const question = ref('')
const answer = ref('')
const citations = ref<Array<{ title: string; content: string; score?: number }>>([])
const asking = ref(false)
const error = ref('')
const scroller = ref<HTMLElement | null>(null)
let controller: AbortController | null = null

const activeBase = computed(() => bases.value.find((b) => b.id === activeId.value) ?? null)

async function scrollBottom(): Promise<void> {
  await nextTick()
  const el = scroller.value
  if (el) el.scrollTop = el.scrollHeight
}

async function load(): Promise<void> {
  loading.value = true
  try {
    const health = await api.kbHealth().catch(() => null)
    connected.value = health?.connected ?? false
    healthMsg.value = health?.message ?? ''
    if (!connected.value) return
    const list = await api.listKnowledgeBases()
    bases.value = list
    if (!activeId.value && list.length) activeId.value = list[0].id
  } finally {
    loading.value = false
  }
}

async function ask(): Promise<void> {
  const query = question.value.trim()
  if (!query || asking.value) return
  if (!activeId.value) {
    message.warning('先选择一个知识库')
    return
  }
  asking.value = true
  error.value = ''
  answer.value = ''
  citations.value = []
  question.value = ''
  await scrollBottom()

  controller = new AbortController()
  await postSse(
    '/kb/chat',
    { kbIds: [activeId.value], query },
    {
      onEvent: (name, data) => {
        const payload = data as Record<string, any>
        if (name === 'delta' && typeof payload?.text === 'string') {
          answer.value += payload.text
          void scrollBottom()
        } else if (name === 'citation') {
          for (const hit of payload?.references ?? []) {
            citations.value.push({
              title: hit.documentTitle || hit.knowledge_title || '未命名文档',
              content: hit.content || '',
              score: hit.score,
            })
          }
        } else if (name === 'error') {
          error.value = payload?.message || '问答失败'
        }
      },
      onError: (msg) => {
        error.value = msg
      },
    },
    controller.signal,
  )
  asking.value = false
  controller = null
}

function stop(): void {
  controller?.abort()
  controller = null
  asking.value = false
}

onMounted(load)
</script>

<template>
  <div class="kb">
    <header class="bar">
      <button type="button" class="bar__back" @click="router.back()">‹</button>
      <strong>知识库</strong>
      <button type="button" class="bar__action" @click="load">刷新</button>
    </header>

    <div v-if="connected === false" class="offline surface">
      <p class="offline__title">知识库未连接</p>
      <p class="muted">{{ healthMsg || '请在 PC 端「设置 → 知识库」填写 WeKnora 地址与 Key' }}</p>
    </div>

    <template v-else>
      <div class="kb__chips">
        <button
          v-for="base in bases"
          :key="base.id"
          type="button"
          class="chip"
          :class="{ 'chip--active': base.id === activeId }"
          @click="activeId = base.id"
        >
          {{ base.name }} · {{ base.documentCount }}
        </button>
      </div>

      <div ref="scroller" class="kb__body">
        <div v-if="!answer && !asking" class="hint surface">
          <p class="hint__title">{{ activeBase?.name || '选择一个知识库' }}</p>
          <p class="muted">问它任何文档里的问题，答案会带命中片段</p>
        </div>

        <div v-if="answer || asking" class="answer surface">
          <div v-if="answer" class="md-view" v-html="renderMarkdown(answer)"></div>
          <span v-if="asking" class="caret"></span>
          <p v-if="asking && !answer" class="muted">正在检索并生成…</p>
        </div>

        <a v-if="error" class="error">{{ error }}</a>

        <div v-if="citations.length" class="cites">
          <p class="cites__title">命中片段 {{ citations.length }} 条</p>
          <div class="cites__row">
            <span v-for="(c, i) in citations" :key="i" class="cite">{{ i + 1 }} {{ c.title }}</span>
          </div>
        </div>
      </div>

      <footer class="composer">
        <am-input v-model:value="question" placeholder="向知识库提问…" @enter="ask" />
        <am-button v-if="asking" size="small" @click="stop">停止</am-button>
        <am-button v-else type="primary" size="small" :disabled="!question.trim()" @click="ask">提问</am-button>
      </footer>
    </template>
  </div>
</template>

<style scoped>
.kb {
  display: flex;
  flex-direction: column;
  height: 100vh;
  padding-top: var(--safe-top);
  background: var(--app-bg);
}

.bar {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 14px;
  background: #fff;
  border-bottom: 1px solid var(--app-border);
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

.bar__action {
  margin-left: auto;
  border: none;
  background: none;
  color: var(--am-color-primary);
  font-size: 12.5px;
}

.offline {
  margin: 16px;
  padding: 18px;
}

.offline__title {
  margin: 0 0 6px;
  font-size: 15px;
  font-weight: 650;
}

.kb__chips {
  display: flex;
  gap: 8px;
  overflow-x: auto;
  padding: 10px 14px;
  background: #fff;
}

.chip {
  flex: 0 0 auto;
  border: 1px solid var(--app-border);
  background: #fff;
  border-radius: 999px;
  padding: 5px 12px;
  font-size: 12px;
  color: var(--app-text-secondary);
}

.chip--active {
  border-color: var(--am-color-primary);
  color: var(--am-color-primary);
  background: #eef2ff;
}

.kb__body {
  flex: 1;
  overflow-y: auto;
  padding: 14px;
  padding-bottom: calc(76px + var(--safe-bottom));
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.hint {
  padding: 16px;
}

.hint__title {
  margin: 0 0 4px;
  font-size: 14px;
  font-weight: 650;
}

.answer {
  padding: 14px;
}

.caret {
  display: inline-block;
  width: 6px;
  height: 13px;
  background: var(--am-color-primary);
  vertical-align: -2px;
  animation: blink 1s steps(2) infinite;
}

@keyframes blink {
  50% {
    opacity: 0;
  }
}

.error {
  color: #b91c1c;
  font-size: 12.5px;
  padding: 0 4px;
}

.cites__title {
  margin: 0 0 6px;
  font-size: 11.5px;
  color: var(--app-text-muted);
}

.cites__row {
  display: flex;
  gap: 6px;
  overflow-x: auto;
}

.cite {
  flex: 0 0 auto;
  max-width: 220px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 11px;
  padding: 2px 8px;
  border-radius: 999px;
  background: #fff;
  border: 1px solid var(--app-border);
  color: var(--app-text-secondary);
}

.composer {
  position: fixed;
  left: 0;
  right: 0;
  bottom: 0;
  display: flex;
  gap: 8px;
  align-items: center;
  padding: 10px 12px calc(10px + var(--safe-bottom));
  background: rgba(255, 255, 255, 0.97);
  border-top: 1px solid var(--app-border);
}
</style>
