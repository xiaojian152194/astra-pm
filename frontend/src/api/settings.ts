import http from './http'
import type {
  AiUsage,
  LlmSettingsPayload,
  LlmTestResult,
  SettingsBundle,
  WebhookSettingsPayload,
  WeeklyReport,
  WeeklyReportPayload,
  WeknoraSettingsPayload,
  WeknoraTestResult,
} from '@/types/settings'

/**
 * 设置相关接口（契约第 8 节）。
 * 密钥只写不读：读取永远走 `apiKeyMasked` 掩码，保存时留空表示不修改。
 */
export function getSettings(): Promise<SettingsBundle> {
  return http.get<SettingsBundle>('/settings')
}

/** 保存模型配置（baseUrl / model / temperature，apiKey 留空则保留原值） */
export function saveLlm(payload: LlmSettingsPayload): Promise<SettingsBundle> {
  return http.put<SettingsBundle>('/settings/llm', payload)
}

/** 保存知识库（WeKnora）配置 */
export function saveWeknora(payload: WeknoraSettingsPayload): Promise<SettingsBundle> {
  return http.put<SettingsBundle>('/settings/weknora', payload)
}

/** 测试 LLM 连通性，返回耗时与结果 */
export function testLlm(): Promise<LlmTestResult> {
  return http.post<LlmTestResult>('/settings/llm/test')
}

/** 测试 WeKnora 连通性 */
export function testWeknora(): Promise<WeknoraTestResult> {
  return http.post<WeknoraTestResult>('/settings/weknora/test')
}

/** 保存 Webhook 配置 */
export function saveWebhook(payload: WebhookSettingsPayload): Promise<SettingsBundle> {
  return http.put<SettingsBundle>('/settings/webhook', payload)
}

/** AI 用量统计（调用次数与 token，契约第 6 节 GET /ai/usage） */
export function getAiUsage(): Promise<AiUsage> {
  return http.get<AiUsage>('/ai/usage')
}

/** 可用模型列表（OpenAI 兼容 /v1/models，Ollama 云与本地 Ollama 同样支持） */
export function fetchLlmModels(): Promise<{ ok: boolean; models: string[]; message: string }> {
  return http.get<{ ok: boolean; models: string[]; message: string }>('/ai/models')
}

/** AI 生成周报，返回 Markdown 文本（报表页使用） */
export function generateWeeklyReport(payload: WeeklyReportPayload): Promise<WeeklyReport> {
  return http.post<WeeklyReport>('/ai/weekly-report', {
    projectId: payload.projectId,
    from: payload.from,
    to: payload.to,
  })
}
