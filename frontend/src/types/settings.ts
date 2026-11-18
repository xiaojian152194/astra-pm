/**
 * 设置 / AI 用量相关类型。
 * 对应契约第 6、8 节：`/settings/**`、`/ai/usage`、`/ai/weekly-report`。
 * 报表用到的 workload / burndown 类型见 `@/types/plan`，封装见 `@/api/worklog`。
 */

export interface LlmSettings {
  baseUrl: string
  model: string
  /** 后端以 AppSetting 字符串存储，可能是 "0.3"，读取时统一用 Number() 归一 */
  temperature: number | string | null
  /** 后端返回的掩码，如 sk-1****abcd；未配置时为空串 */
  apiKeyMasked: string
  configured: boolean
}

export interface WeknoraSettings {
  baseUrl: string
  apiKeyMasked: string
  apiKeyHeader: string
  configured: boolean
}

export interface WebhookSettings {
  url: string
  enabled: boolean
}

export interface FeatureSettings {
  aiEnabled: boolean
  kbEnabled: boolean
}

export interface SettingsBundle {
  llm: LlmSettings
  weknora: WeknoraSettings
  webhook: WebhookSettings
  features: FeatureSettings
}

export interface LlmSettingsPayload {
  baseUrl: string
  /** 留空表示不修改已有密钥 */
  apiKey?: string
  model: string
  temperature?: number
}

export interface WeknoraSettingsPayload {
  baseUrl: string
  /** 留空表示不修改已有密钥 */
  apiKey?: string
  apiKeyHeader?: string
}

export interface WebhookSettingsPayload {
  url?: string
  enabled: boolean
  /** 留空表示不修改已有密钥 */
  secret?: string
}

export interface LlmTestResult {
  ok: boolean
  message: string
  latencyMs: number
  model: string
}

export interface WeknoraTestResult {
  ok: boolean
  message: string
  latencyMs: number
}

/** GET /ai/usage */
export interface AiUsage {
  calls: number
  promptTokens: number
  completionTokens: number
  days: number
}

export interface WeeklyReportPayload {
  projectId?: number
  from: string
  to: string
}

/** POST /ai/weekly-report */
export interface WeeklyReport {
  markdown: string
}
