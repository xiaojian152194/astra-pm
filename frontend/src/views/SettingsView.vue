<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { message } from 'antdv-next'
import {
  ApiOutlined,
  BookOutlined,
  CheckOutlined,
  LockOutlined,
  ReloadOutlined,
  RobotOutlined,
  ThunderboltOutlined,
} from '@antdv-next/icons'
import * as settingsApi from '@/api/settings'
import { useAuthStore } from '@/stores/auth'
import { useWorkspaceStore } from '@/stores/workspace'
import type {
  AiUsage,
  LlmTestResult,
  SettingsBundle,
  WeknoraTestResult,
} from '@/types/settings'

const router = useRouter()
const auth = useAuthStore()
const workspaceStore = useWorkspaceStore()

const activeTab = ref('llm')
const loading = ref(false)
const forbidden = ref(false)
const loadError = ref(false)
const settings = ref<SettingsBundle | null>(null)

const llmForm = ref({
  baseUrl: '',
  model: '',
  apiKey: '',
  temperature: 0.3,
})

const kbForm = ref({
  baseUrl: '',
  apiKey: '',
  apiKeyHeader: 'X-API-Key',
})

const webhookForm = ref({
  url: '',
  enabled: false,
  secret: '',
})

const savingLlm = ref(false)
const savingKb = ref(false)
const savingWebhook = ref(false)
const testingLlm = ref(false)
const testingKb = ref(false)
const llmTest = ref<LlmTestResult | null>(null)
const kbTest = ref<WeknoraTestResult | null>(null)

const aiUsage = ref<AiUsage | null>(null)
const usageError = ref(false)
const usageLoading = ref(false)

const hasWorkspace = computed(() => workspaceStore.currentId !== null)

const tabItems = [
  { key: 'llm', label: '模型' },
  { key: 'kb', label: '知识库' },
  { key: 'notify', label: '通知与功能' },
]

/** 写权限与后端 SettingController#requireWriter + MembershipService#requireManager 对齐 */
const canWrite = computed(() => {
  if (auth.user?.systemAdmin) return true
  return workspaceStore.currentRole === 'OWNER' || workspaceStore.currentRole === 'ADMIN'
})

const roleLabel = computed(() => {
  const role = workspaceStore.currentRole
  const labels: Record<string, string> = {
    OWNER: '所有者',
    ADMIN: '管理员',
    PM: '项目经理',
    MEMBER: '成员',
    VIEWER: '访客',
  }
  if (auth.user?.systemAdmin) return '系统管理员'
  return role ? labels[role] ?? role : '未知角色'
})

const llmConfigured = computed(() => Boolean(settings.value?.llm.configured))
const kbConfigured = computed(() => Boolean(settings.value?.weknora.configured))

const llmKeyPlaceholder = computed(() => {
  const masked = settings.value?.llm.apiKeyMasked
  return masked ? `已保存：${masked}（留空表示不修改）` : '尚未配置，请输入 API Key'
})

const kbKeyPlaceholder = computed(() => {
  const masked = settings.value?.weknora.apiKeyMasked
  return masked ? `已保存：${masked}（留空表示不修改）` : '尚未配置，请输入 API Key'
})

const featureTags = computed(() => {
  const features = settings.value?.features
  return [
    { key: 'ai', label: 'AI 能力', enabled: Boolean(features?.aiEnabled), hint: '关闭后 AI 助手 / 拆解 / 周报全部不可用' },
    { key: 'kb', label: '知识库', enabled: Boolean(features?.kbEnabled), hint: '关闭后知识库绑定与检索不可用' },
  ]
})

function isForbidden(error: unknown): boolean {
  if (!error || typeof error !== 'object') return false
  const response = (error as { response?: { status?: number } }).response
  if (response?.status === 403) return true
  const code = (error as { code?: number }).code
  return code === 403 || code === 40300
}

function normalizeTemperature(value: number | string | null | undefined): number {
  const parsed = Number(value)
  if (!Number.isFinite(parsed)) return 0.3
  return Math.min(Math.max(parsed, 0), 2)
}

function applySettings(data: SettingsBundle): void {
  settings.value = data
  llmForm.value.baseUrl = data.llm?.baseUrl ?? ''
  llmForm.value.model = data.llm?.model ?? ''
  llmForm.value.temperature = normalizeTemperature(data.llm?.temperature)
  llmForm.value.apiKey = ''
  kbForm.value.baseUrl = data.weknora?.baseUrl ?? ''
  kbForm.value.apiKey = ''
  kbForm.value.apiKeyHeader = data.weknora?.apiKeyHeader || 'X-API-Key'
  webhookForm.value.url = data.webhook?.url ?? ''
  webhookForm.value.enabled = Boolean(data.webhook?.enabled)
  webhookForm.value.secret = ''
}

async function loadSettings(): Promise<void> {
  loading.value = true
  loadError.value = false
  forbidden.value = false
  try {
    const data = await settingsApi.getSettings()
    applySettings(data)
  } catch (error) {
    settings.value = null
    if (isForbidden(error)) forbidden.value = true
    else loadError.value = true
  } finally {
    loading.value = false
  }
}

async function loadUsage(): Promise<void> {
  if (!workspaceStore.currentId) {
    aiUsage.value = null
    usageError.value = false
    usageLoading.value = false
    return
  }
  usageLoading.value = true
  try {
    aiUsage.value = await settingsApi.getAiUsage()
    usageError.value = false
  } catch {
    aiUsage.value = null
    usageError.value = true
  } finally {
    usageLoading.value = false
  }
}

function requireWriter(): boolean {
  if (canWrite.value) return true
  message.warning('当前角色没有修改配置的权限，请联系工作区管理员')
  return false
}

async function saveLlmSettings(): Promise<void> {
  if (!requireWriter()) return
  if (!llmForm.value.baseUrl.trim() || !llmForm.value.model.trim()) {
    message.warning('请先填写 Base URL 与模型名称')
    return
  }
  savingLlm.value = true
  try {
    const data = await settingsApi.saveLlm({
      baseUrl: llmForm.value.baseUrl.trim(),
      model: llmForm.value.model.trim(),
      temperature: llmForm.value.temperature,
      apiKey: llmForm.value.apiKey.trim() || undefined,
    })
    applySettings(data)
    message.success('模型配置已保存，立即生效')
  } catch {
    // 拦截器已提示
  } finally {
    savingLlm.value = false
  }
}

async function runLlmTest(): Promise<void> {
  if (!requireWriter()) return
  testingLlm.value = true
  llmTest.value = null
  try {
    llmTest.value = await settingsApi.testLlm()
  } catch {
    llmTest.value = {
      ok: false,
      message: '测试请求失败：请确认已保存配置且当前账号有管理员权限',
      latencyMs: 0,
      model: llmForm.value.model,
    }
  } finally {
    testingLlm.value = false
  }
}

async function saveKbSettings(): Promise<void> {
  if (!requireWriter()) return
  if (!kbForm.value.baseUrl.trim()) {
    message.warning('请先填写 WeKnora Base URL')
    return
  }
  savingKb.value = true
  try {
    const data = await settingsApi.saveWeknora({
      baseUrl: kbForm.value.baseUrl.trim(),
      apiKeyHeader: kbForm.value.apiKeyHeader.trim() || undefined,
      apiKey: kbForm.value.apiKey.trim() || undefined,
    })
    applySettings(data)
    message.success('知识库配置已保存')
  } catch {
    // 拦截器已提示
  } finally {
    savingKb.value = false
  }
}

async function runKbTest(): Promise<void> {
  if (!requireWriter()) return
  testingKb.value = true
  kbTest.value = null
  try {
    kbTest.value = await settingsApi.testWeknora()
  } catch {
    kbTest.value = {
      ok: false,
      message: '测试请求失败：请确认 WeKnora 服务已启动且地址可从后端访问',
      latencyMs: 0,
    }
  } finally {
    testingKb.value = false
  }
}

async function saveWebhookSettings(): Promise<void> {
  if (!requireWriter()) return
  savingWebhook.value = true
  try {
    const data = await settingsApi.saveWebhook({
      url: webhookForm.value.url.trim(),
      enabled: webhookForm.value.enabled,
      secret: webhookForm.value.secret.trim() || undefined,
    })
    applySettings(data)
    message.success(webhookForm.value.enabled ? 'Webhook 已保存并启用' : 'Webhook 已保存（当前为关闭状态）')
  } catch {
    // 拦截器已提示
  } finally {
    savingWebhook.value = false
  }
}

function llmTestText(result: LlmTestResult): string {
  const parts = [result.message || '无返回信息']
  if (result.latencyMs) parts.push(`耗时 ${result.latencyMs} ms`)
  if (result.model) parts.push(`模型 ${result.model}`)
  return parts.join(' · ')
}

function kbTestText(result: WeknoraTestResult): string {
  const parts = [result.message || '无返回信息']
  if (result.latencyMs) parts.push(`耗时 ${result.latencyMs} ms`)
  return parts.join(' · ')
}

function formatNumber(value: number | undefined): string {
  return typeof value === 'number' ? value.toLocaleString('zh-CN') : '0'
}

onMounted(() => {
  void loadSettings()
  void loadUsage()
})

watch(activeTab, (key) => {
  if (key === 'notify' && !aiUsage.value && !usageLoading.value) void loadUsage()
})

// 切换工作区后配置上下文可能变化，重新读取
watch(
  () => workspaceStore.currentId,
  () => {
    llmTest.value = null
    kbTest.value = null
    void loadSettings()
    void loadUsage()
  },
)
</script>

<template>
  <div class="page">
    <div class="page-header">
      <div>
        <h1 class="page-title">设置</h1>
        <p class="page-subtitle">
          {{ workspaceStore.currentName }} · 你的角色：{{ roleLabel }} ·
          模型、知识库与通知配置保存在服务端并即时生效
        </p>
      </div>
      <a-space>
        <a-button :loading="loading" @click="loadSettings">
          <ReloadOutlined /> 重新读取
        </a-button>
      </a-space>
    </div>

    <a-alert
      v-if="forbidden"
      type="error"
      show-icon
      class="settings-alert"
      title="无权限访问设置"
      description="当前账号没有登录状态或读取配置的权限。"
    />

    <div v-if="forbidden" class="surface forbidden-block">
      <a-result
        status="403"
        title="无权限访问设置"
        sub-title="设置接口仅对已登录用户开放，写入操作还需要系统管理员或工作区所有者 / 管理员权限。"
      >
        <template #extra>
          <a-button type="primary" @click="router.push('/dashboard')">返回工作台</a-button>
          <a-button @click="loadSettings">重新检查权限</a-button>
        </template>
      </a-result>
    </div>

    <template v-else>
      <a-alert
        type="info"
        show-icon
        class="settings-alert"
        title="密钥仅保存在服务端，前端只显示掩码"
        description="API Key 写入后不会回传明文，读取时只有后端生成的 apiKeyMasked（如 sk-1****abcd）。保存表单时留空即表示保持原密钥不变。"
      />

      <a-alert
        v-if="!canWrite"
        type="warning"
        show-icon
        class="settings-alert"
        title="当前为只读视图"
        :description="`你的角色是「${roleLabel}」，修改模型 / 知识库 / Webhook 配置需要系统管理员或工作区所有者（OWNER）/ 管理员（ADMIN）权限，保存与测试按钮已禁用。`"
      />

      <a-alert
        v-if="loadError"
        type="error"
        show-icon
        class="settings-alert"
        title="配置读取失败"
        description="GET /settings 请求失败，请确认后端服务已启动后重试。"
      >
        <template #action>
          <a-button size="small" @click="loadSettings">重试</a-button>
        </template>
      </a-alert>

      <a-spin :spinning="loading" description="正在读取配置…">
        <a-tabs v-model:active-key="activeTab" :items="tabItems" class="settings-tabs" />

        <!-- 模型 -->
        <div v-show="activeTab === 'llm'" class="settings-panel surface">
          <div class="panel__head">
            <div>
              <h2 class="section-title"><RobotOutlined /> 大模型（OpenAI 兼容）</h2>
              <p class="panel__sub">
                支持 DeepSeek / 通义千问 / 智谱 / Ollama / vLLM，只改这三行配置即可换模型
              </p>
            </div>
            <a-tag
              variant="filled"
              :color="llmConfigured ? '#ECFDF5' : '#FEF3C7'"
              class="panel__tag"
            >
              {{ llmConfigured ? '密钥已配置' : '尚未配置密钥' }}
            </a-tag>
          </div>

          <a-form layout="vertical" class="settings-form">
            <a-form-item
              label="Base URL"
              extra="OpenAI 兼容入口，例如 https://api.deepseek.com 或 http://127.0.0.1:11434/v1"
            >
              <a-input
                v-model:value="llmForm.baseUrl"
                placeholder="https://api.deepseek.com"
                :disabled="!canWrite"
              />
            </a-form-item>

            <div class="form-row">
              <a-form-item label="模型名称" extra="例如 deepseek-chat / qwen-max / llama3.1">
                <a-input
                  v-model:value="llmForm.model"
                  placeholder="deepseek-chat"
                  :disabled="!canWrite"
                />
              </a-form-item>

              <a-form-item label="API Key" extra="留空表示不修改已保存的密钥">
                <a-input-password
                  v-model:value="llmForm.apiKey"
                  :placeholder="llmKeyPlaceholder"
                  :disabled="!canWrite"
                  autocomplete="new-password"
                >
                  <template #prefix><LockOutlined class="field-icon" /></template>
                </a-input-password>
              </a-form-item>
            </div>

            <a-form-item label="temperature" extra="数值越高回答越发散；日常项目管理建议 0.2 ~ 0.5">
              <div class="slider-row">
                <a-slider
                  v-model:value="llmForm.temperature"
                  :min="0"
                  :max="2"
                  :step="0.1"
                  :disabled="!canWrite"
                  :marks="{ 0: '稳定', 0.7: '均衡', 1.5: '发散' }"
                  class="slider-row__slider"
                />
                <span class="slider-row__value">{{ llmForm.temperature.toFixed(1) }}</span>
              </div>
            </a-form-item>
          </a-form>

          <div class="panel__actions">
            <a-button :disabled="!canWrite" :loading="testingLlm" @click="runLlmTest">
              <ApiOutlined /> 测试连接
            </a-button>
            <a-button type="primary" :disabled="!canWrite" :loading="savingLlm" @click="saveLlmSettings">
              <CheckOutlined /> 保存模型配置
            </a-button>
            <span class="panel__note">测试使用已保存的配置，改完记得先保存</span>
          </div>

          <a-alert
            v-if="llmTest"
            :type="llmTest.ok ? 'success' : 'error'"
            show-icon
            class="test-result"
            :title="llmTest.ok ? '模型连接正常' : '模型连接失败'"
            :description="llmTestText(llmTest)"
          />
        </div>

        <!-- 知识库 -->
        <div v-show="activeTab === 'kb'" class="settings-panel surface">
          <div class="panel__head">
            <div>
              <h2 class="section-title"><BookOutlined /> 知识库（WeKnora）</h2>
              <p class="panel__sub">
                后端代理 WeKnora 的 /api/v1，API Key 只存在服务端；检索与问答会继承当前用户权限
              </p>
            </div>
            <a-tag
              variant="filled"
              :color="kbConfigured ? '#ECFDF5' : '#FEF3C7'"
              class="panel__tag"
            >
              {{ kbConfigured ? '密钥已配置' : '尚未配置密钥' }}
            </a-tag>
          </div>

          <a-form layout="vertical" class="settings-form">
            <a-form-item
              label="Base URL"
              extra="WeKnora 服务地址，通常以 /api/v1 结尾，例如 http://127.0.0.1:8081/api/v1"
            >
              <a-input
                v-model:value="kbForm.baseUrl"
                placeholder="http://127.0.0.1:8081/api/v1"
                :disabled="!canWrite"
              />
            </a-form-item>

            <div class="form-row">
              <a-form-item label="API Key" extra="留空表示不修改已保存的密钥">
                <a-input-password
                  v-model:value="kbForm.apiKey"
                  :placeholder="kbKeyPlaceholder"
                  :disabled="!canWrite"
                  autocomplete="new-password"
                >
                  <template #prefix><LockOutlined class="field-icon" /></template>
                </a-input-password>
              </a-form-item>

              <a-form-item label="密钥请求头" extra="默认 X-API-Key，按 WeKnora 部署方式调整">
                <a-input
                  v-model:value="kbForm.apiKeyHeader"
                  placeholder="X-API-Key"
                  :disabled="!canWrite"
                />
              </a-form-item>
            </div>
          </a-form>

          <div class="panel__actions">
            <a-button :disabled="!canWrite" :loading="testingKb" @click="runKbTest">
              <ApiOutlined /> 测试连接
            </a-button>
            <a-button type="primary" :disabled="!canWrite" :loading="savingKb" @click="saveKbSettings">
              <CheckOutlined /> 保存知识库配置
            </a-button>
            <span class="panel__note">测试调用后端的 /settings/weknora/test</span>
          </div>

          <a-alert
            v-if="kbTest"
            :type="kbTest.ok ? 'success' : 'error'"
            show-icon
            class="test-result"
            :title="kbTest.ok ? 'WeKnora 连接正常' : 'WeKnora 连接失败'"
            :description="kbTestText(kbTest)"
          />
        </div>

        <!-- 通知与功能 -->
        <div v-show="activeTab === 'notify'" class="settings-stack">
          <div class="settings-panel surface">
            <div class="panel__head">
              <div>
                <h2 class="section-title">Webhook 通知</h2>
                <p class="panel__sub">
                  任务指派、@提及等事件会以 JSON POST 到该地址，可用于企业微信 / 飞书 / 钉钉中转
                </p>
              </div>
              <a-tag
                variant="filled"
                :color="webhookForm.enabled ? '#ECFDF5' : '#F1F5F9'"
                class="panel__tag"
              >
                {{ webhookForm.enabled ? '已启用' : '已关闭' }}
              </a-tag>
            </div>

            <a-form layout="vertical" class="settings-form">
              <a-form-item label="Webhook 地址" extra="留空表示不推送；HTTPS 地址请确保后端证书可用">
                <a-input
                  v-model:value="webhookForm.url"
                  placeholder="https://example.com/hooks/astra"
                  :disabled="!canWrite"
                />
              </a-form-item>

              <div class="form-row">
                <a-form-item label="启用 Webhook">
                  <a-switch
                    v-model:checked="webhookForm.enabled"
                    :disabled="!canWrite"
                    checked-children="开"
                    un-checked-children="关"
                  />
                  <span class="switch-hint">
                    {{ webhookForm.enabled ? '事件将实时推送' : '事件只写站内通知' }}
                  </span>
                </a-form-item>

                <a-form-item label="签名密钥" extra="留空表示不修改已保存的密钥">
                  <a-input-password
                    v-model:value="webhookForm.secret"
                    placeholder="用于校验请求签名（可选）"
                    :disabled="!canWrite"
                    autocomplete="new-password"
                  >
                    <template #prefix><LockOutlined class="field-icon" /></template>
                  </a-input-password>
                </a-form-item>
              </div>
            </a-form>

            <div class="panel__actions">
              <a-button
                type="primary"
                :disabled="!canWrite"
                :loading="savingWebhook"
                @click="saveWebhookSettings"
              >
                <CheckOutlined /> 保存 Webhook 配置
              </a-button>
            </div>
          </div>

          <div class="settings-grid">
            <div class="settings-panel surface">
              <div class="panel__head">
                <div>
                  <h2 class="section-title">功能开关</h2>
                  <p class="panel__sub">由服务端配置控制，前端只做展示</p>
                </div>
              </div>

              <div class="feature-list">
                <div
                  v-for="feature in featureTags"
                  :key="feature.key"
                  class="feature-item"
                >
                  <div class="feature-item__head">
                    <span class="feature-item__label">{{ feature.label }}</span>
                    <a-tag
                      variant="filled"
                      :color="feature.enabled ? '#16A34A' : '#94A3B8'"
                      class="feature-item__tag"
                    >
                      {{ feature.enabled ? '已开启' : '已关闭' }}
                    </a-tag>
                  </div>
                  <p class="feature-item__hint">{{ feature.hint }}</p>
                </div>
              </div>
            </div>

            <div class="settings-panel surface">
              <div class="panel__head">
                <div>
                  <h2 class="section-title"><ThunderboltOutlined /> AI 用量</h2>
                  <p class="panel__sub">
                    最近 {{ aiUsage?.days ?? 30 }} 天的模型调用统计（GET /ai/usage）
                  </p>
                </div>
                <a-button size="small" :loading="usageLoading" @click="loadUsage">
                  <ReloadOutlined /> 刷新
                </a-button>
              </div>

              <div v-if="aiUsage" class="usage-grid">
                <div class="usage-item">
                  <span class="usage-item__value">{{ formatNumber(aiUsage.calls) }}</span>
                  <span class="usage-item__label">调用次数</span>
                </div>
                <div class="usage-item">
                  <span class="usage-item__value">{{ formatNumber(aiUsage.promptTokens) }}</span>
                  <span class="usage-item__label">输入 tokens</span>
                </div>
                <div class="usage-item">
                  <span class="usage-item__value">{{ formatNumber(aiUsage.completionTokens) }}</span>
                  <span class="usage-item__label">输出 tokens</span>
                </div>
              </div>

              <a-empty
                v-else-if="usageError && !usageLoading"
                description="AI 用量读取失败，稍后再试"
                class="panel__empty"
              />

              <a-empty
                v-else-if="!hasWorkspace"
                description="选择工作区后显示 AI 用量"
                class="panel__empty"
              />

              <a-skeleton v-else :active="true" :paragraph="{ rows: 2 }" :title="false" />
            </div>
          </div>
        </div>
      </a-spin>
    </template>
  </div>
</template>

<style scoped>
.settings-alert {
  margin-bottom: var(--astra-gap);
  border-radius: var(--astra-radius);
}

.forbidden-block {
  padding: 24px 0;
}

.settings-tabs {
  margin-bottom: 4px;
}

.settings-tabs :deep(.ant-tabs-nav) {
  margin-bottom: 16px;
}

.settings-stack {
  display: flex;
  flex-direction: column;
  gap: var(--astra-gap);
}

.settings-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  gap: var(--astra-gap);
}

.settings-panel {
  padding: 20px 22px 22px;
}

.panel__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 14px;
}

.panel__head .section-title {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.panel__sub {
  margin: 5px 0 0;
  font-size: 12px;
  color: var(--astra-text-muted);
  line-height: 1.6;
}

.panel__tag {
  border-radius: 999px;
  font-size: 11px;
  font-weight: 600;
  flex: 0 0 auto;
}

.panel__empty {
  padding: 32px 0;
}

.settings-form {
  max-width: 760px;
}

.form-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  gap: 14px;
}

.field-icon {
  color: #a3aec4;
}

.slider-row {
  display: flex;
  align-items: center;
  gap: 16px;
}

.slider-row__slider {
  flex: 1;
  min-width: 0;
}

.slider-row__value {
  flex: 0 0 40px;
  text-align: right;
  font-size: 13px;
  font-weight: 600;
  color: var(--astra-primary);
  font-variant-numeric: tabular-nums;
}

.panel__actions {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 6px;
  flex-wrap: wrap;
}

.test-result {
  margin-top: 14px;
  border-radius: 10px;
}

.switch-hint {
  margin-left: 10px;
  font-size: 12px;
  color: var(--astra-text-muted);
}

.panel__note {
  font-size: 11.5px;
  color: var(--astra-text-muted);
}

/* 功能开关 */
.feature-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.feature-item {
  padding: 12px 14px;
  border: 1px solid var(--astra-border);
  border-radius: 10px;
  background: #fafbff;
}

.feature-item__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}

.feature-item__label {
  font-size: 13px;
  font-weight: 550;
  color: var(--astra-text);
}

.feature-item__tag {
  margin-inline-end: 0;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 600;
}

.feature-item__hint {
  margin: 5px 0 0;
  font-size: 12px;
  color: var(--astra-text-muted);
  line-height: 1.6;
}

/* AI 用量 */
.usage-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 10px;
}

.usage-item {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  padding: 16px 10px;
  border-radius: 10px;
  background: #f8f9fe;
  border: 1px solid var(--astra-border);
}

.usage-item__value {
  font-size: 20px;
  font-weight: 680;
  color: var(--astra-text);
  letter-spacing: -0.02em;
  font-variant-numeric: tabular-nums;
}

.usage-item__label {
  font-size: 11.5px;
  color: var(--astra-text-muted);
}

:deep(.ant-form-item) {
  margin-bottom: 18px;
}

:deep(.ant-form-item-label > label) {
  font-size: 13px;
  font-weight: 550;
  color: var(--astra-text-secondary);
}

@media (max-width: 1000px) {
  .settings-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (max-width: 720px) {
  .form-row {
    grid-template-columns: minmax(0, 1fr);
    gap: 0;
  }

  .usage-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
