<script setup lang="ts">
/**
 * AI 助手页：左侧会话栏（280px）+ 右侧「对话 / 需求拆解」双 Tab。
 *
 * 对话完全由 SSE 驱动：delta 逐字追加（打字机效果就是流本身），
 * tool 事件在助手气泡内插卡片，citation 事件插引用卡片，error 事件渲染成友好提示。
 * 停止生成靠 AbortController 中断 fetch 的 ReadableStream。
 */
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { message, Modal, type TabsProps } from 'antdv-next'
import {
  CloudUploadOutlined,
  DeleteOutlined,
  ReloadOutlined,
  SendOutlined,
  StopOutlined,
} from '@antdv-next/icons'
import ChatSidebar from './ai/components/ChatSidebar.vue'
import MessageList from './ai/components/MessageList.vue'
import BreakdownPanel from './ai/components/BreakdownPanel.vue'
import * as aiApi from '@/api/ai'
import * as kbApi from '@/api/kb'
import * as projectApi from '@/api/project'
import { useWorkspaceStore } from '@/stores/workspace'
import type { ProjectDto } from '@/types'
import type {
  AiConfig,
  AiConversation,
  AiDeltaEvent,
  AiDoneEvent,
  AiErrorEvent,
  AiMessage,
  AiToolCall,
  AiToolEvent,
  AiUsageEvent,
  ChatMessage,
  Citation,
} from '@/types/ai'
import type { KbBinding } from '@/types/kb'

const router = useRouter()
const workspaceStore = useWorkspaceStore()

/* ------------------------------------------------------------------ */
/* 状态                                                                */
/* ------------------------------------------------------------------ */

const activeTab = ref('chat')
const tabItems: TabsProps['items'] = [
  { key: 'chat', label: '对话' },
  { key: 'breakdown', label: '需求拆解' },
]

const config = ref<AiConfig | null>(null)
const conversations = ref<AiConversation[]>([])
const conversationsLoading = ref(false)
const conversationId = ref<number | null>(null)
const messages = ref<ChatMessage[]>([])
const messagesLoading = ref(false)
const generating = ref(false)
const draft = ref('')
const projectId = ref<number | null>(null)
const projects = ref<ProjectDto[]>([])
const bindings = ref<KbBinding[]>([])
const selectedKbIds = ref<string[]>([])

let controller: AbortController | null = null
let localSeq = 0

/* ------------------------------------------------------------------ */
/* 派生                                                                */
/* ------------------------------------------------------------------ */

const activeTitle = computed(() => {
  if (!conversationId.value) return '新的对话'
  const current = conversations.value.find((item) => item.id === conversationId.value)
  return current?.title || '新的对话'
})

const projectName = computed(() => {
  if (!projectId.value) return ''
  return projects.value.find((item) => item.id === projectId.value)?.name ?? ''
})

const kbOptions = computed(() => {
  const seen = new Set<string>()
  const options: { label: string; value: string }[] = []
  for (const binding of bindings.value) {
    if (!binding.enabled || seen.has(binding.kbId)) continue
    seen.add(binding.kbId)
    const bound = binding.projectId
      ? projects.value.find((item) => item.id === binding.projectId)?.name
      : ''
    options.push({
      label: bound ? `${binding.kbName}（${bound}）` : binding.kbName,
      value: binding.kbId,
    })
  }
  return options
})

const canSend = computed(() => Boolean(draft.value.trim()) && !generating.value)
const canRegenerate = computed(
  () => !generating.value && messages.value.some((item) => item.role === 'user'),
)

/* ------------------------------------------------------------------ */
/* 加载                                                                */
/* ------------------------------------------------------------------ */

async function loadConfig(): Promise<void> {
  try {
    config.value = await aiApi.getAiConfig()
  } catch {
    config.value = null
  }
}

async function loadConversations(): Promise<void> {
  conversationsLoading.value = true
  try {
    conversations.value = await aiApi.listConversations()
  } catch {
    conversations.value = []
  } finally {
    conversationsLoading.value = false
  }
}

async function loadProjects(): Promise<void> {
  try {
    const page = await projectApi.listProjects({ page: 0, size: 100 })
    projects.value = page.items
  } catch {
    projects.value = []
  }
}

async function loadBindings(): Promise<void> {
  try {
    bindings.value = await kbApi.listBindings()
  } catch {
    bindings.value = []
  }
}

async function bootstrap(reset: boolean): Promise<void> {
  if (reset) startNewChat()
  await Promise.all([loadConfig(), loadConversations(), loadProjects(), loadBindings()])
}

/* ------------------------------------------------------------------ */
/* 会话                                                                */
/* ------------------------------------------------------------------ */

function startNewChat(): void {
  if (generating.value) stopGenerate(true)
  conversationId.value = null
  messages.value = []
  selectedKbIds.value = []
  draft.value = ''
}

function toChatMessage(raw: AiMessage): ChatMessage {
  return {
    id: raw.id,
    role: raw.role,
    content: raw.content ?? '',
    toolCalls: raw.toolCalls ?? [],
    citations: raw.citations ?? [],
    createdAt: raw.createdAt,
  }
}

async function selectConversation(id: number): Promise<void> {
  if (id === conversationId.value) return
  if (generating.value) stopGenerate(true)
  conversationId.value = id
  const current = conversations.value.find((item) => item.id === id)
  projectId.value = current?.projectId ?? null
  messages.value = []
  messagesLoading.value = true
  try {
    const history = await aiApi.listMessages(id)
    messages.value = history.map(toChatMessage)
  } catch {
    messages.value = []
  } finally {
    messagesLoading.value = false
  }
}

function confirmDeleteConversation(id: number): void {
  const target = conversations.value.find((item) => item.id === id)
  Modal.confirm({
    title: '删除这个对话？',
    content: `「${target?.title || '未命名对话'}」及其消息将被删除，且不可恢复。`,
    okText: '删除',
    okType: 'danger',
    cancelText: '取消',
    onOk: async () => {
      await aiApi.deleteConversation(id)
      if (conversationId.value === id) startNewChat()
      await loadConversations()
      message.success('对话已删除')
    },
  })
}

function confirmClear(): void {
  Modal.confirm({
    title: '清空当前会话？',
    content: '界面上的消息会被清空，并从这里开一段新对话；原会话仍保留在左侧列表。',
    okText: '清空',
    cancelText: '取消',
    onOk: () => {
      startNewChat()
      message.success('已清空，可以重新开始提问')
    },
  })
}

function onProjectChange(id: number | null): void {
  projectId.value = id
}

/* ------------------------------------------------------------------ */
/* 流式对话                                                            */
/* ------------------------------------------------------------------ */

function friendlyError(raw?: string | null): string {
  const text = (raw ?? '').trim()
  if (!text) return '生成失败，请稍后重试'
  if (/failed to fetch|networkerror|load failed/i.test(text)) {
    return '无法连接后端服务，请确认 8080 端口的后端已启动'
  }
  return text
}

function normalizeCitation(data: unknown): Citation | null {
  if (!data || typeof data !== 'object') return null
  const record = data as Record<string, unknown>
  const content = typeof record.content === 'string' ? record.content : ''
  if (!content && !record.documentTitle) return null
  return {
    content,
    score: typeof record.score === 'number' ? record.score : null,
    documentId: typeof record.documentId === 'string' ? record.documentId : null,
    documentTitle: typeof record.documentTitle === 'string' ? record.documentTitle : null,
    chunkId: typeof record.chunkId === 'string' ? record.chunkId : null,
  }
}

function applyToolEvent(target: ChatMessage, raw: unknown): void {
  if (!raw || typeof raw !== 'object') return
  const event = raw as AiToolEvent
  const name = typeof event.name === 'string' ? event.name : ''
  if (!name) return
  const calls = (target.toolCalls ??= [])

  if (event.status === 'running') {
    const call: AiToolCall = { name, status: 'running', args: event.args }
    calls.push(call)
    return
  }

  let pending: AiToolCall | undefined
  for (let index = calls.length - 1; index >= 0; index -= 1) {
    if (calls[index].name === name && calls[index].status === 'running') {
      pending = calls[index]
      break
    }
  }
  if (!pending) {
    pending = { name, status: 'done' }
    calls.push(pending)
  }
  pending.status = 'done'
  pending.result = event.result
  if (event.args !== undefined && pending.args === undefined) pending.args = event.args

  const result = event.result
  if (result && typeof result === 'object' && 'error' in (result as Record<string, unknown>)) {
    const detail = (result as Record<string, unknown>).error
    if (typeof detail === 'string' && detail) pending.error = detail
  }
}

function handleEvent(target: ChatMessage, name: string, data: unknown): void {
  switch (name) {
    case 'delta': {
      const event = data as AiDeltaEvent
      if (typeof event?.text === 'string') target.content += event.text
      break
    }
    case 'tool':
      applyToolEvent(target, data)
      break
    case 'citation': {
      const citation = normalizeCitation(data)
      if (!citation) break
      const list = (target.citations ??= [])
      list.push(citation)
      break
    }
    case 'usage': {
      const event = data as AiUsageEvent
      target.promptTokens = event?.promptTokens ?? 0
      target.completionTokens = event?.completionTokens ?? 0
      break
    }
    case 'done': {
      const event = data as AiDoneEvent
      if (typeof event?.conversationId === 'number') conversationId.value = event.conversationId
      target.streaming = false
      break
    }
    case 'error': {
      const event = data as AiErrorEvent
      target.error = friendlyError(event?.message)
      target.streaming = false
      break
    }
    default:
      // 未知事件忽略，保证前向兼容
      break
  }
}

async function runTurn(content: string, echoUser: boolean): Promise<void> {
  const text = content.trim()
  if (!text || generating.value) return

  if (echoUser) {
    messages.value.push({
      id: `local-user-${(localSeq += 1)}`,
      role: 'user',
      content: text,
      createdAt: new Date().toISOString(),
    })
  }
  messages.value.push({
    id: `local-assistant-${(localSeq += 1)}`,
    role: 'assistant',
    content: '',
    toolCalls: [],
    citations: [],
    createdAt: new Date().toISOString(),
    streaming: true,
  })
  // 通过响应式代理拿最后一条，后续所有增量都改在这条上
  const target = messages.value[messages.value.length - 1]

  generating.value = true
  controller = new AbortController()
  const abort = controller

  try {
    await aiApi.streamChat(
      {
        conversationId: conversationId.value,
        projectId: projectId.value,
        message: text,
        kbIds: selectedKbIds.value.length ? [...selectedKbIds.value] : undefined,
      },
      {
        onEvent: (name, data) => handleEvent(target, name, data),
        onError: (error) => {
          target.error = friendlyError(error.message)
          target.streaming = false
        },
        onDone: () => {
          target.streaming = false
        },
      },
      abort.signal,
    )
  } finally {
    target.streaming = false
    // 只有「还是本轮」时才回收状态：用户点了停止、或已开始下一轮，都不要覆盖新状态
    if (controller === abort) {
      controller = null
      generating.value = false
    }
    await loadConversations()
  }
}

function send(): void {
  const text = draft.value.trim()
  if (!text) return
  draft.value = ''
  void runTurn(text, true)
}

function stopGenerate(silent = false): void {
  if (controller) {
    controller.abort()
    controller = null
  }
  generating.value = false
  const last = messages.value[messages.value.length - 1]
  if (last && last.role === 'assistant' && last.streaming) {
    last.streaming = false
    last.stopped = true
  }
  if (!silent) message.info('已停止生成')
}

function regenerate(): void {
  if (generating.value) return
  let text = ''
  for (let index = messages.value.length - 1; index >= 0; index -= 1) {
    if (messages.value[index].role === 'user') {
      text = messages.value[index].content
      break
    }
  }
  if (!text) {
    message.warning('还没有可以重新生成的问题')
    return
  }
  const last = messages.value[messages.value.length - 1]
  if (last && last.role === 'assistant') messages.value = messages.value.slice(0, -1)
  void runTurn(text, false)
}

/* ------------------------------------------------------------------ */
/* 交互                                                                */
/* ------------------------------------------------------------------ */

function onKeydown(event: KeyboardEvent): void {
  // Enter 发送 / Shift+Enter 换行；输入法组合状态下不拦截
  if (event.key !== 'Enter' || event.shiftKey || event.isComposing) return
  event.preventDefault()
  if (!canSend.value) return
  send()
}

function onKbChange(value: unknown): void {
  selectedKbIds.value = Array.isArray(value) ? value.map((item) => String(item)) : []
}

function applySuggestion(text: string): void {
  draft.value = text
}

function goSettings(): void {
  void router.push('/settings')
}

function goKnowledge(): void {
  void router.push('/knowledge')
}

/* ------------------------------------------------------------------ */
/* 生命周期                                                            */
/* ------------------------------------------------------------------ */

onMounted(() => {
  void bootstrap(false)
})

watch(
  () => workspaceStore.currentId,
  () => {
    void bootstrap(true)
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
  <div class="ai-page">
    <div class="ai-shell">
      <ChatSidebar
        :conversations="conversations"
        :active-id="conversationId"
        :loading="conversationsLoading"
        :config="config"
        :projects="projects"
        :project-id="projectId"
        @new="startNewChat"
        @select="selectConversation"
        @delete="confirmDeleteConversation"
        @update:project-id="onProjectChange"
      />

      <section class="ai-shell__main">
        <a-tabs v-model:active-key="activeTab" :items="tabItems" class="ai-tabs" />

        <template v-if="activeTab === 'chat'">
          <div class="chat-toolbar">
            <div class="chat-toolbar__heading">
              <span class="chat-toolbar__name">{{ activeTitle }}</span>
              <a-tag v-if="projectName" variant="filled" color="#4F46E5" class="chat-toolbar__tag">
                {{ projectName }}
              </a-tag>
            </div>
            <div class="chat-toolbar__actions">
              <a-tooltip :title="generating ? '中断本次生成' : '当前没有生成任务'">
                <a-button size="small" :disabled="!generating" @click="stopGenerate()">
                  <StopOutlined /> 停止
                </a-button>
              </a-tooltip>
              <a-button size="small" :disabled="!canRegenerate" @click="regenerate">
                <ReloadOutlined /> 重新生成
              </a-button>
              <a-button size="small" :disabled="!messages.length" @click="confirmClear">
                <DeleteOutlined /> 清空会话
              </a-button>
              <a-button size="small" type="primary" ghost @click="goKnowledge">
                <CloudUploadOutlined /> 上传知识库
              </a-button>
            </div>
          </div>

          <a-alert
            v-if="config && !config.configured"
            type="warning"
            show-icon
            class="chat-warn"
            title="模型尚未配置，对话会直接返回错误提示"
            description="填好 LLM 的 baseUrl / API Key / 模型名后即可正常对话；下面仍可先体验界面与需求拆解。"
          >
            <template #action>
              <a-button size="small" type="primary" ghost @click="goSettings">去设置</a-button>
            </template>
          </a-alert>

          <MessageList
            :messages="messages"
            :loading="messagesLoading"
            @suggest="applySuggestion"
          />

          <div class="composer">
            <a-textarea
              v-model:value="draft"
              class="composer__input"
              :auto-size="{ minRows: 2, maxRows: 6 }"
              :maxlength="4000"
              placeholder="问项目进展、找任务、建任务，或让它查知识库…（Enter 发送 / Shift + Enter 换行）"
              @keydown="onKeydown"
            />
            <div class="composer__bar">
              <a-select
                class="composer__kb"
                mode="multiple"
                size="small"
                placeholder="限定知识库（可选）"
                :value="selectedKbIds"
                :options="kbOptions"
                :max-tag-count="2"
                :disabled="!kbOptions.length"
                @change="onKbChange"
              />
              <span v-if="!kbOptions.length" class="composer__hint">
                还没有已绑定的知识库，去「知识库」页绑定后可作为检索来源
              </span>
              <span v-else class="composer__hint">Enter 发送 · Shift + Enter 换行</span>
              <a-button type="primary" :disabled="!canSend" :loading="generating" @click="send">
                <SendOutlined v-if="!generating" /> {{ generating ? '生成中…' : '发送' }}
              </a-button>
            </div>
          </div>
        </template>

        <BreakdownPanel
          v-else
          :projects="projects"
          :configured="config ? config.configured : undefined"
        />
      </section>
    </div>
  </div>
</template>

<style scoped>
.ai-page {
  padding: var(--astra-gap-lg);
  height: calc(100vh - 64px);
  max-width: 1560px;
  margin: 0 auto;
  width: 100%;
}

.ai-shell {
  height: 100%;
  display: flex;
  min-height: 0;
  background: #fff;
  border: 1px solid var(--astra-border);
  border-radius: var(--astra-radius);
  box-shadow: var(--astra-shadow);
  overflow: hidden;
}

.ai-shell__main {
  flex: 1;
  min-width: 0;
  min-height: 0;
  display: flex;
  flex-direction: column;
  background: #fff;
}

/* ---------- Tab 头（内容由下面的面板自行渲染） ---------- */
.ai-tabs {
  flex: 0 0 auto;
  padding: 4px 14px 0;
  border-bottom: 1px solid var(--astra-border);
  background: #fff;
}

.ai-tabs :deep(.ant-tabs-nav) {
  margin-bottom: 0;
}

/* 只借用 Tab 头做切换，内容由下面的面板自己渲染 */
.ai-tabs :deep(.ant-tabs-body-holder),
.ai-tabs :deep(.ant-tabs-content-holder) {
  display: none;
}

/* ---------- 工具条 ---------- */
.chat-toolbar {
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 20px;
  border-bottom: 1px solid var(--astra-border);
  flex-wrap: wrap;
}

.chat-toolbar__heading {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.chat-toolbar__name {
  font-size: 13.5px;
  font-weight: 600;
  color: var(--astra-text);
  max-width: 320px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.chat-toolbar__tag {
  border-radius: 999px;
  font-size: 11px;
  color: var(--astra-primary);
}

.chat-toolbar__actions {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.chat-warn {
  margin: 12px 20px 0;
  border-radius: 10px;
}

/* ---------- 输入区 ---------- */
.composer {
  flex: 0 0 auto;
  border-top: 1px solid var(--astra-border);
  padding: 12px 20px 14px;
  display: flex;
  flex-direction: column;
  gap: 9px;
  background: #fff;
}

.composer__input {
  border-radius: 10px;
}

.composer__bar {
  display: flex;
  align-items: center;
  gap: 10px;
}

.composer__kb {
  width: 260px;
  flex: 0 1 260px;
  min-width: 0;
}

.composer__hint {
  margin-left: auto;
  font-size: 11px;
  color: var(--astra-text-muted);
  text-align: right;
  line-height: 1.4;
}

@media (max-width: 1180px) {
  .composer__kb {
    width: 200px;
    flex-basis: 200px;
  }

  .composer__hint {
    display: none;
  }
}

@media (max-width: 980px) {
  .ai-page {
    padding: 12px;
    height: auto;
    min-height: calc(100vh - 64px);
  }

  .ai-shell {
    min-height: calc(100vh - 88px);
  }
}
</style>
