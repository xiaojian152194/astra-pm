<script setup lang="ts">
import { computed, nextTick, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { message } from '@antdv-next/mobile'
import * as api from '@/api'
import { postSse } from '@/api/sse'
import { renderMarkdown } from '@/utils/markdown'
import type { AiConfig } from '@/api'

interface Bubble {
  role: 'user' | 'assistant'
  content: string
  streaming?: boolean
}

const router = useRouter()
const messages = ref<Bubble[]>([])
const input = ref('')
const sending = ref(false)
const config = ref<AiConfig | null>(null)
const conversationId = ref<number | null>(null)
const scroller = ref<HTMLElement | null>(null)

let controller: AbortController | null = null

const html = (text: string): string => renderMarkdown(text)
const configured = computed(() => config.value?.configured !== false)

async function scrollToBottom(): Promise<void> {
  await nextTick()
  const el = scroller.value
  if (el) el.scrollTop = el.scrollHeight
}

async function send(): Promise<void> {
  const text = input.value.trim()
  if (!text || sending.value) return
  if (!configured.value) {
    message.warning('还没配置模型，请先在 PC 端「设置 → 模型」里填写')
    return
  }

  messages.value.push({ role: 'user', content: text })
  const assistant: Bubble = { role: 'assistant', content: '', streaming: true }
  messages.value.push(assistant)
  input.value = ''
  sending.value = true
  await scrollToBottom()

  controller = new AbortController()
  await postSse(
    '/ai/chat',
    { message: text, conversationId: conversationId.value ?? undefined },
    {
      onEvent: (name, data) => {
        const payload = data as Record<string, any>
        if (name === 'delta' && typeof payload?.text === 'string') {
          assistant.content += payload.text
          void scrollToBottom()
        } else if (name === 'done') {
          if (payload?.conversationId) conversationId.value = Number(payload.conversationId)
        } else if (name === 'error') {
          assistant.content += `\n\n> 出错了：${payload?.message ?? '未知错误'}`
        }
      },
      onError: (msg) => {
        assistant.content += `\n\n> ${msg}`
      },
    },
    controller.signal,
  )

  assistant.streaming = false
  if (!assistant.content) assistant.content = '（没有返回内容）'
  sending.value = false
  controller = null
  await scrollToBottom()
}

function stop(): void {
  controller?.abort()
  controller = null
  sending.value = false
  const last = messages.value[messages.value.length - 1]
  if (last?.role === 'assistant') last.streaming = false
}

onMounted(async () => {
  try {
    config.value = await api.getAiConfig()
  } catch {
    config.value = null
  }
})
</script>

<template>
  <div class="chat">
    <header class="chat__head">
      <strong>AI 助手</strong>
      <span class="muted">{{ config?.model || '未配置' }}</span>
    </header>

    <div ref="scroller" class="chat__body">
      <div v-if="!messages.length" class="welcome">
        <p class="welcome__title">问点什么？</p>
        <p class="welcome__hint">
          可以直接问项目进度、谁在忙、有哪些逾期任务；AI 会自己去查当前工作区的数据。
        </p>
        <div class="welcome__chips">
          <button type="button" @click="input = '这周有哪些任务逾期了？'; send()">本周逾期任务</button>
          <button type="button" @click="input = '团队现在谁最忙？'; send()">团队负载</button>
        </div>
      </div>

      <div v-for="(item, index) in messages" :key="index" class="msg" :class="`msg--${item.role}`">
        <div v-if="item.role === 'assistant'" class="bubble bubble--assistant">
          <div v-if="item.content" class="md-view" v-html="html(item.content)"></div>
          <span v-if="item.streaming" class="caret"></span>
        </div>
        <div v-else class="bubble bubble--user">{{ item.content }}</div>
      </div>
    </div>

    <footer class="composer">
      <am-input
        v-model:value="input"
        placeholder="问 AI 关于项目的问题…"
        clearable
        @enter="send"
      />
      <am-button v-if="sending" size="small" @click="stop">停止</am-button>
      <am-button v-else type="primary" size="small" :disabled="!input.trim()" @click="send">发送</am-button>
    </footer>
  </div>
</template>

<style scoped>
.chat {
  display: flex;
  flex-direction: column;
  height: 100vh;
  padding-top: var(--safe-top);
}

.chat__head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  padding: 12px 14px;
  border-bottom: 1px solid var(--app-border);
  background: #fff;
}

.chat__body {
  flex: 1;
  overflow-y: auto;
  padding: 14px;
  padding-bottom: calc(76px + var(--safe-bottom));
}

.welcome {
  padding: 24px 12px;
  text-align: center;
}

.welcome__title {
  margin: 0 0 6px;
  font-size: 16px;
  font-weight: 650;
}

.welcome__hint {
  margin: 0 auto 16px;
  max-width: 300px;
  font-size: 12.5px;
  line-height: 1.7;
  color: var(--app-text-muted);
}

.welcome__chips {
  display: flex;
  gap: 8px;
  justify-content: center;
  flex-wrap: wrap;
}

.welcome__chips button {
  border: 1px solid var(--app-border);
  background: #fff;
  border-radius: 999px;
  padding: 6px 12px;
  font-size: 12px;
  color: var(--app-text-secondary);
}

.msg {
  display: flex;
  margin-bottom: 12px;
}

.msg--user {
  justify-content: flex-end;
}

.bubble {
  max-width: 84%;
  padding: 10px 12px;
  border-radius: 14px;
  font-size: 13.5px;
  line-height: 1.7;
}

.bubble--user {
  background: var(--am-color-primary);
  color: #fff;
  border-bottom-right-radius: 4px;
}

.bubble--assistant {
  background: #fff;
  border: 1px solid var(--app-border);
  border-bottom-left-radius: 4px;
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
