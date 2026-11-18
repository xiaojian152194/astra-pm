/**
 * AI 助手相关类型（对应 docs/api-contract.md §6）。
 *
 * 约定：
 * - `/ai/chat` 是 SSE，事件名 delta / tool / citation / usage / done / error；
 * - `toolCalls`、`citations` 在历史消息里是结构化 JSON 数组，直接复用下面的类型；
 * - `status` 在历史消息里没有落库，因此声明为可选：缺省即视为已结束。
 */
import type { TaskPriority } from './index'

/* ------------------------------------------------------------------ */
/* 配置 / 会话                                                          */
/* ------------------------------------------------------------------ */

export interface AiConfig {
  enabled: boolean
  configured: boolean
  model: string
  baseUrl?: string | null
}

export interface AiConversation {
  id: number
  title: string
  projectId?: number | null
  updatedAt: string
}

/* ------------------------------------------------------------------ */
/* 消息                                                                */
/* ------------------------------------------------------------------ */

export type AiMessageRole = 'user' | 'assistant' | 'system'

export type ToolCallStatus = 'running' | 'done'

export interface AiToolCall {
  name: string
  /** 历史消息里没有该字段，缺省按「已结束」处理 */
  status?: ToolCallStatus
  args?: unknown
  result?: unknown
  error?: string | null
}

/** 引用片段：`/ai/chat` 的 citation 事件与知识库问答的 references 共用同一结构 */
export interface Citation {
  content?: string | null
  score?: number | null
  documentId?: string | null
  documentTitle?: string | null
  chunkId?: string | null
}

export interface AiMessage {
  id: number | string
  role: AiMessageRole
  content: string
  toolCalls?: AiToolCall[] | null
  citations?: Citation[] | null
  createdAt: string
}

/** UI 层消息：在服务端消息之上叠加流式状态 */
export interface ChatMessage extends AiMessage {
  /** SSE 正在往这条消息里追加内容 */
  streaming?: boolean
  /** 本轮失败的友好提示 */
  error?: string | null
  /** 用户主动停止 */
  stopped?: boolean
  promptTokens?: number
  completionTokens?: number
}

export interface AiChatPayload {
  conversationId?: number | null
  projectId?: number | null
  message: string
  kbIds?: string[]
}

/* ------------------------------------------------------------------ */
/* SSE 事件负载                                                         */
/* ------------------------------------------------------------------ */

export interface AiDeltaEvent {
  text?: string
}

export interface AiToolEvent {
  name: string
  status?: ToolCallStatus
  args?: unknown
  result?: unknown
}

export interface AiUsageEvent {
  promptTokens?: number
  completionTokens?: number
}

export interface AiDoneEvent {
  conversationId?: number | null
  messageId?: number | null
}

export interface AiErrorEvent {
  message?: string
}

/* ------------------------------------------------------------------ */
/* 需求拆解（/ai/breakdown）                                            */
/* ------------------------------------------------------------------ */

export interface BreakdownSubtask {
  title: string
  estimateHours?: number | null
}

export interface BreakdownTask {
  title: string
  description?: string | null
  priority?: string | null
  estimateHours?: number | null
  subtasks?: BreakdownSubtask[]
}

export interface BreakdownPayload {
  projectId: number
  requirement: string
  maxTasks?: number
}

export interface BreakdownResult {
  tasks: BreakdownTask[]
}

export interface BreakdownApplyPayload {
  projectId: number
  tasks: BreakdownTask[]
}

export interface BreakdownApplyResult {
  created: number
}

/** 可编辑树的草稿节点（带本地 key，方便增删） */
export interface BreakdownDraftSubtask {
  key: string
  title: string
  estimateHours: number | null
}

export interface BreakdownDraftTask {
  key: string
  title: string
  description: string
  priority: TaskPriority
  estimateHours: number | null
  subtasks: BreakdownDraftSubtask[]
}

/* ------------------------------------------------------------------ */
/* 工具名中文映射（气泡内工具卡片与「正在调用工具…」共用）                 */
/* ------------------------------------------------------------------ */

export const AI_TOOL_LABELS: Record<string, string> = {
  list_projects: '查询项目列表',
  get_project_summary: '读取项目概览',
  list_tasks: '查询任务列表',
  search_tasks: '搜索任务',
  get_task: '查看任务详情',
  create_task: '创建任务',
  update_task: '更新任务',
  assign_task: '指派负责人',
  add_comment: '添加评论',
  team_workload: '统计团队负载',
  kb_search: '检索知识库',
}

export function aiToolLabel(name: string | null | undefined): string {
  if (!name) return '调用工具'
  return AI_TOOL_LABELS[name] ?? name
}

export function aiToolIcon(name: string | null | undefined): string {
  switch (name) {
    case 'create_task':
    case 'update_task':
    case 'assign_task':
      return 'write'
    case 'kb_search':
      return 'search'
    default:
      return 'read'
  }
}
