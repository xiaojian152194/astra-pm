/**
 * AI 助手接口（docs/api-contract.md §6）。
 * 对话走 SSE，其余是普通 JSON 接口（响应已由 http 拦截器解包 data）。
 */
import http from './http'
import { postSse, type SseHandlers } from '@/utils/sse'
import type {
  AiChatPayload,
  AiConfig,
  AiConversation,
  AiMessage,
  BreakdownApplyPayload,
  BreakdownApplyResult,
  BreakdownPayload,
  BreakdownResult,
} from '@/types/ai'

/** 模型配置（不返回 key） */
export function getAiConfig(): Promise<AiConfig> {
  return http.get<AiConfig>('/ai/config')
}

/** 当前用户在 / 当前工作区下的会话列表（后端已按 updatedAt 倒序） */
export function listConversations(): Promise<AiConversation[]> {
  return http.get<AiConversation[]>('/ai/conversations')
}

export function createConversation(payload: {
  title?: string
  projectId?: number | null
} = {}): Promise<AiConversation> {
  return http.post<AiConversation>('/ai/conversations', payload)
}

export function deleteConversation(id: number): Promise<void> {
  return http.delete<void>(`/ai/conversations/${id}`)
}

export function listMessages(conversationId: number): Promise<AiMessage[]> {
  return http.get<AiMessage[]>(`/ai/conversations/${conversationId}/messages`)
}

/**
 * 流式对话：事件 delta / tool / citation / usage / done / error。
 * conversationId 为空时后端会自动建会话，并在 done 事件里回传。
 */
export function streamChat(
  payload: AiChatPayload,
  handlers: SseHandlers,
  signal?: AbortSignal,
): Promise<void> {
  return postSse('/ai/chat', payload, handlers, signal)
}

/** 需求拆解（不入库） */
export function breakdown(payload: BreakdownPayload): Promise<BreakdownResult> {
  return http.post<BreakdownResult>('/ai/breakdown', payload, { timeout: 120_000 })
}

/** 批量落库（父任务 + 子任务） */
export function applyBreakdown(payload: BreakdownApplyPayload): Promise<BreakdownApplyResult> {
  return http.post<BreakdownApplyResult>('/ai/breakdown/apply', payload, { timeout: 60_000 })
}

export interface AiUsageSummary {
  calls: number
  promptTokens: number
  completionTokens: number
  days: number
}

export function getUsage(days = 30): Promise<AiUsageSummary> {
  return http.get<AiUsageSummary>('/ai/usage', { days })
}
