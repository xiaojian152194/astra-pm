<script setup lang="ts">
/**
 * 知识库页：左侧知识库列表 + 绑定管理，右侧以 RAG 问答为主（文档放到抽屉里只读查看）。
 *
 * 文档的上传与解析在 WeKnora 后台完成，本页只负责展示状态；
 * 降级路径：/kb/health 的 connected=false（或知识库列表 502）时整页切到「未连接」空态，
 * 只保留「去设置 / 重新检查」，避免用户在坏掉的界面上反复点。
 */
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { message, Modal } from 'antdv-next'
import { FileTextOutlined, ReloadOutlined } from '@antdv-next/icons'
import KbSidebar from './knowledge/components/KbSidebar.vue'
import DocumentTable from './knowledge/components/DocumentTable.vue'
import KbChatPanel from './knowledge/components/KbChatPanel.vue'
import * as kbApi from '@/api/kb'
import * as projectApi from '@/api/project'
import { useWorkspaceStore } from '@/stores/workspace'
import type { ProjectDto } from '@/types'
import { isParsingStatus, type KbBinding, type KbDocument, type KbInfo } from '@/types/kb'

const router = useRouter()
const workspaceStore = useWorkspaceStore()

/** 解析状态轮询：3s 一次，最多 20 次 */
const POLL_INTERVAL = 3000
const POLL_MAX = 20

const checking = ref(true)
const refreshing = ref(false)
const connected = ref(false)
const healthMessage = ref('')

const bases = ref<KbInfo[]>([])
const basesLoading = ref(false)
const activeKbId = ref<string | null>(null)

const documents = ref<KbDocument[]>([])
const documentsLoading = ref(false)
const creating = ref(false)
/** 文档抽屉：默认收起，把主区域留给问答 */
const docsOpen = ref(false)

const bindings = ref<KbBinding[]>([])
const projects = ref<ProjectDto[]>([])

const bindOpen = ref(false)
const bindKbId = ref('')
const bindKbName = ref('')
const bindProjectId = ref<number | null>(null)
const bindSaving = ref(false)

let pollTimer: ReturnType<typeof setTimeout> | null = null
let pollCount = 0

const activeBase = computed(() => bases.value.find((item) => item.id === activeKbId.value) ?? null)
const chatKbIds = computed(() => (activeKbId.value ? [activeKbId.value] : []))
const projectOptions = computed(() =>
  projects.value.map((item) => ({ label: `${item.name}（${item.projectKey}）`, value: item.id })),
)

/* ------------------------------------------------------------------ */
/* 错误文案                                                            */
/* ------------------------------------------------------------------ */

function describeError(cause: unknown): string {
  if (cause && typeof cause === 'object') {
    const response = (cause as { response?: { data?: { message?: unknown } } }).response
    const backend = response?.data?.message
    if (typeof backend === 'string' && backend.trim()) return backend.trim()
  }
  if (cause instanceof Error && cause.message) return cause.message
  return ''
}

/* ------------------------------------------------------------------ */
/* 加载                                                                */
/* ------------------------------------------------------------------ */

async function loadHealth(): Promise<boolean> {
  try {
    const health = await kbApi.kbHealth()
    connected.value = Boolean(health.connected)
    healthMessage.value = health.message || ''
    return connected.value
  } catch (cause) {
    connected.value = false
    healthMessage.value = describeError(cause) || '无法连接后端服务，请确认 8080 端口已启动'
    return false
  }
}

async function loadBases(): Promise<void> {
  basesLoading.value = true
  try {
    bases.value = await kbApi.listKnowledgeBases()
  } catch (cause) {
    bases.value = []
    connected.value = false
    healthMessage.value =
      describeError(cause) || '知识库列表读取失败，WeKnora 可能未连接或凭据已失效'
  } finally {
    basesLoading.value = false
  }
}

async function loadBindings(): Promise<void> {
  try {
    bindings.value = await kbApi.listBindings()
  } catch {
    bindings.value = []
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

async function loadDocuments(kbId: string, silent = false): Promise<void> {
  if (!silent) documentsLoading.value = true
  try {
    documents.value = await kbApi.listDocuments(kbId)
  } catch {
    if (!silent) documents.value = []
  } finally {
    if (!silent) documentsLoading.value = false
  }
}

/* ------------------------------------------------------------------ */
/* 解析状态轮询                                                        */
/* ------------------------------------------------------------------ */

function stopPolling(): void {
  if (pollTimer) {
    clearTimeout(pollTimer)
    pollTimer = null
  }
  pollCount = 0
}

function startPolling(): void {
  stopPolling()
  const tick = async (): Promise<void> => {
    const kbId = activeKbId.value
    if (!kbId) return
    pollCount += 1
    await loadDocuments(kbId, true)
    const stillParsing = documents.value.some((item) => isParsingStatus(item.parseStatus))
    if (!stillParsing || pollCount >= POLL_MAX) {
      stopPolling()
      return
    }
    pollTimer = setTimeout(() => {
      void tick()
    }, POLL_INTERVAL)
  }
  pollTimer = setTimeout(() => {
    void tick()
  }, POLL_INTERVAL)
}

/* ------------------------------------------------------------------ */
/* 交互                                                                */
/* ------------------------------------------------------------------ */

async function openKb(kbId: string): Promise<void> {
  activeKbId.value = kbId
  documents.value = []
  stopPolling()
  await loadDocuments(kbId)
  if (documents.value.some((item) => isParsingStatus(item.parseStatus))) startPolling()
}

function selectKb(kbId: string): void {
  if (activeKbId.value === kbId) return
  void openKb(kbId)
}

async function reloadAll(silent = false): Promise<void> {
  if (!silent) checking.value = true
  refreshing.value = true
  try {
    const ok = await loadHealth()
    if (!ok) return
    await Promise.all([loadBases(), loadBindings(), loadProjects()])
    if (!connected.value) return
    const target = activeKbId.value && bases.value.some((item) => item.id === activeKbId.value)
      ? activeKbId.value
      : bases.value[0]?.id
    if (target) await openKb(target)
  } finally {
    checking.value = false
    refreshing.value = false
  }
}

async function handleCreate(name: string, description: string): Promise<void> {
  creating.value = true
  try {
    const created = await kbApi.createKnowledgeBase({ name, description: description || undefined })
    message.success(`知识库「${created.name || name}」已创建`)
    await loadBases()
    if (created.id) await openKb(created.id)
  } catch {
    // 拦截器已提示后端 message
  } finally {
    creating.value = false
  }
}

function handleDelete(document: KbDocument): void {
  const kbId = activeKbId.value
  if (!kbId) return
  Modal.confirm({
    title: '删除这个文档？',
    content: `「${document.title || document.fileName || document.id}」会从知识库移除，解析索引也会一并清理。`,
    okText: '删除',
    okType: 'danger',
    cancelText: '取消',
    onOk: async () => {
      await kbApi.deleteDocument(kbId, document.id)
      message.success('文档已删除')
      await loadDocuments(kbId, true)
    },
  })
}

function openBind(kbId: string, kbName: string): void {
  bindKbId.value = kbId
  bindKbName.value = kbName
  bindProjectId.value = null
  bindOpen.value = true
}

function onBindProjectChange(value: unknown): void {
  if (value === null || value === undefined || value === '') {
    bindProjectId.value = null
    return
  }
  const next = Number(value)
  bindProjectId.value = Number.isFinite(next) ? next : null
}

async function submitBind(): Promise<void> {
  if (!bindKbId.value) return
  bindSaving.value = true
  try {
    await kbApi.createBinding({
      kbId: bindKbId.value,
      kbName: bindKbName.value,
      projectId: bindProjectId.value,
    })
    message.success('绑定成功，AI 对话可按项目检索该知识库')
    bindOpen.value = false
    await loadBindings()
  } catch {
    // 拦截器已提示
  } finally {
    bindSaving.value = false
  }
}

function handleUnbind(bindingId: number): void {
  Modal.confirm({
    title: '解除绑定？',
    content: '解除后 AI 对话不会再自动检索这个知识库，文档本身不受影响。',
    okText: '解绑',
    okType: 'danger',
    cancelText: '取消',
    onOk: async () => {
      await kbApi.deleteBinding(bindingId)
      message.success('已解除绑定')
      await loadBindings()
    },
  })
}

function refreshDocuments(): void {
  const kbId = activeKbId.value
  if (kbId) void openKb(kbId)
}

function goSettings(): void {
  void router.push('/settings')
}

/* ------------------------------------------------------------------ */
/* 生命周期                                                            */
/* ------------------------------------------------------------------ */

onMounted(() => {
  void reloadAll()
})

watch(
  () => workspaceStore.currentId,
  () => {
    activeKbId.value = null
    documents.value = []
    stopPolling()
    void reloadAll()
  },
)

onBeforeUnmount(stopPolling)
</script>

<template>
  <div class="page kb-page">
    <div class="page-header">
      <div>
        <h1 class="page-title">知识库</h1>
        <p class="page-subtitle">
          {{ workspaceStore.currentName }} · WeKnora 文档解析与 RAG 问答
        </p>
      </div>
      <a-space>
        <a-tag variant="filled" :color="connected ? 'success' : checking ? 'default' : 'warning'">
          {{ checking ? '检查中' : connected ? '已连接' : '未连接' }}
        </a-tag>
        <a-button :loading="refreshing" @click="reloadAll(true)">
          <ReloadOutlined v-if="!refreshing" /> 刷新
        </a-button>
      </a-space>
    </div>

    <div v-if="checking" class="surface kb-state">
      <a-spin />
      <span class="kb-state__text">正在检查 WeKnora 连接…</span>
    </div>

    <div v-else-if="!connected" class="surface kb-state kb-state--offline">
      <a-result status="warning" title="知识库未连接" :sub-title="healthMessage || 'WeKnora 未连接：请在设置里填写 baseUrl 与 API Key，并确认服务已启动'">
        <template #extra>
          <a-button type="primary" @click="goSettings">去设置</a-button>
          <a-button :loading="refreshing" @click="reloadAll(true)">重新检查</a-button>
        </template>
      </a-result>
      <ul class="kb-state__tips">
        <li>设置页 → 知识库（WeKnora）：填写 baseUrl、API Key 与鉴权头（默认 X-API-Key）</li>
        <li>保存后点「测试连接」，成功再回到本页</li>
        <li>WeKnora 不可用时，AI 对话仍然可用，只是不能检索文档</li>
      </ul>
    </div>

    <div v-else class="kb-shell surface">
      <KbSidebar
        :bases="bases"
        :active-id="activeKbId"
        :loading="basesLoading"
        :connected="connected"
        :creating="creating"
        :bindings="bindings"
        :projects="projects"
        @select="selectKb"
        @create="handleCreate"
        @bind="openBind"
        @unbind="handleUnbind"
        @refresh="reloadAll(true)"
      />

      <section class="kb-main">
        <div class="kb-toolbar">
          <div class="kb-toolbar__info">
            <strong>{{ activeBase?.name || '未选择知识库' }}</strong>
            <span class="kb-toolbar__meta">
              {{ documents.length }} 篇文档 · 上传与解析在 WeKnora 后台完成
            </span>
          </div>
          <a-space>
            <a-button size="small" :loading="documentsLoading" @click="refreshDocuments">
              <ReloadOutlined /> 刷新
            </a-button>
            <a-button size="small" @click="docsOpen = true">
              <FileTextOutlined /> 查看文档
            </a-button>
          </a-space>
        </div>

        <KbChatPanel :kb-ids="chatKbIds" :kb-name="activeBase?.name" />
      </section>
    </div>

    <a-drawer
      v-model:open="docsOpen"
      :title="`知识库文档${activeBase?.name ? ' · ' + activeBase.name : ''}`"
      size="large"
      destroy-on-hidden
    >
      <DocumentTable
        :kb-id="activeKbId"
        :documents="documents"
        :loading="documentsLoading"
        @delete="handleDelete"
        @refresh="refreshDocuments"
      />
    </a-drawer>

    <a-modal
      v-model:open="bindOpen"
      title="绑定到项目"
      ok-text="确认绑定"
      cancel-text="取消"
      :confirm-loading="bindSaving"
      destroy-on-hidden
      @ok="submitBind"
    >
      <div class="bind-form">
        <p class="bind-form__desc">
          把「{{ bindKbName }}」绑定到项目后，AI 对话会自动按项目范围检索这个知识库；不选项目则表示整个工作区通用。
        </p>
        <a-select
          class="bind-form__select"
          placeholder="工作区通用（不限定项目）"
          allow-clear
          :value="bindProjectId ?? undefined"
          :options="projectOptions"
          show-search
          option-filter-prop="label"
          @change="onBindProjectChange"
        />
      </div>
    </a-modal>
  </div>
</template>

<style scoped>
.kb-page {
  display: flex;
  flex-direction: column;
  height: calc(100vh - 64px);
  max-width: 1560px;
}

.kb-state {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  padding: 40px 24px;
  min-height: 320px;
}

.kb-state__text {
  font-size: 13px;
  color: var(--astra-text-muted);
}

.kb-state--offline {
  justify-content: center;
}

.kb-state__tips {
  margin: 4px 0 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: 12px;
  color: var(--astra-text-muted);
  text-align: center;
}

.kb-shell {
  flex: 1;
  min-height: 0;
  display: flex;
  overflow: hidden;
}

.kb-main {
  flex: 1;
  min-width: 0;
  min-height: 0;
  display: flex;
  flex-direction: column;
  background: #fff;
}

/* 顶部细条工具栏：只放知识库名与文档入口，把高度让给问答区 */
.kb-toolbar {
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 20px;
  border-bottom: 1px solid var(--astra-border);
  flex-wrap: wrap;
}

.kb-toolbar__info {
  display: flex;
  flex-direction: column;
  min-width: 0;
  line-height: 1.35;
}

.kb-toolbar__info strong {
  font-size: 13.5px;
  font-weight: 650;
  color: var(--astra-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.kb-toolbar__meta {
  font-size: 11.5px;
  color: var(--astra-text-muted);
}

.bind-form {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.bind-form__desc {
  margin: 0;
  font-size: 13px;
  line-height: 1.7;
  color: var(--astra-text-secondary);
}

.bind-form__select {
  width: 100%;
}

@media (max-width: 1180px) {
  .kb-page {
    height: auto;
    min-height: calc(100vh - 64px);
  }

  .kb-shell {
    flex-direction: column;
  }
}
</style>
