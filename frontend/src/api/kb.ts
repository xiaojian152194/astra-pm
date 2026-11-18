/**
 * 知识库接口（WeKnora 适配层，docs/api-contract.md §7）。
 *
 * 注意：WeKnora 不可用时后端对「业务接口」返回 502，健康检查则始终 200 + connected=false。
 * 所以页面必须先看 /kb/health，再决定是否整页降级。
 */
import http from './http'
import { postSse, type SseHandlers } from '@/utils/sse'
import type {
  KbBinding,
  KbBindingPayload,
  KbChatPayload,
  KbCreatePayload,
  KbDocument,
  KbHealth,
  KbInfo,
  KbSearchPayload,
  KbSearchResult,
} from '@/types/kb'

function kbPath(kbId: string): string {
  return encodeURIComponent(kbId)
}

/** 连通性检查（免鉴权，永远 200） */
export function kbHealth(): Promise<KbHealth> {
  return http.get<KbHealth>('/kb/health')
}

export function listKnowledgeBases(): Promise<KbInfo[]> {
  return http.get<KbInfo[]>('/kb/knowledge-bases')
}

export function createKnowledgeBase(payload: KbCreatePayload): Promise<KbInfo> {
  return http.post<KbInfo>('/kb/knowledge-bases', payload)
}

export function listDocuments(kbId: string): Promise<KbDocument[]> {
  return http.get<KbDocument[]>(`/kb/knowledge-bases/${kbPath(kbId)}/documents`)
}

/** multipart 上传：字段名 file，Content-Type 交给 axios 自动带 boundary */
export function uploadDocument(
  kbId: string,
  file: File,
  projectId?: number | null,
): Promise<KbDocument> {
  const form = new FormData()
  form.append('file', file)
  return http.post<KbDocument>(`/kb/knowledge-bases/${kbPath(kbId)}/documents`, form, {
    params: projectId ? { projectId } : undefined,
    timeout: 180_000,
  })
}

export function deleteDocument(kbId: string, documentId: string): Promise<void> {
  return http.delete<void>(`/kb/knowledge-bases/${kbPath(kbId)}/documents/${kbPath(documentId)}`)
}

/* ---------------- 绑定管理 ---------------- */

export function listBindings(): Promise<KbBinding[]> {
  return http.get<KbBinding[]>('/kb/bindings')
}

export function createBinding(payload: KbBindingPayload): Promise<KbBinding> {
  return http.post<KbBinding>('/kb/bindings', payload)
}

export function deleteBinding(id: number): Promise<void> {
  return http.delete<void>(`/kb/bindings/${id}`)
}

/* ---------------- 检索 / 问答 ---------------- */

export function searchKnowledge(payload: KbSearchPayload): Promise<KbSearchResult> {
  return http.post<KbSearchResult>('/kb/search', payload, { timeout: 60_000 })
}

/** 流式问答：事件 delta / citation / done / error */
export function streamChat(
  payload: KbChatPayload,
  handlers: SseHandlers,
  signal?: AbortSignal,
): Promise<void> {
  return postSse('/kb/chat', payload, handlers, signal)
}
