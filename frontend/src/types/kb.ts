/**
 * 知识库（WeKnora 适配层）类型，对应 docs/api-contract.md §7。
 *
 * `parseStatus` 口径见 docs/weknora-api-spec.md：pending / processing / completed / failed，
 * 另外 WeKnora 批量接口还有 finalizing。**保守写法：completed、failed 之外一律视为进行中。**
 */
import type { Citation } from './ai'

export interface KbHealth {
  connected: boolean
  message?: string | null
  baseUrl?: string | null
}

export interface KbInfo {
  id: string
  name: string
  description?: string | null
  documentCount: number
  updatedAt?: string | null
}

export interface KbDocument {
  id: string
  title?: string | null
  fileName?: string | null
  parseStatus: string
  size: number
  createdAt?: string | null
  errorMessage?: string | null
}

export interface KbBinding {
  id: number
  kbId: string
  kbName: string
  projectId?: number | null
  description?: string | null
  enabled: boolean
}

export interface KbCreatePayload {
  name: string
  description?: string
}

export interface KbBindingPayload {
  kbId: string
  kbName?: string
  projectId?: number | null
  description?: string
}

/** 检索命中项（WeKnora SearchResult 的常用子集） */
export interface KbSearchHit {
  chunkId?: string | null
  content?: string | null
  score?: number | null
  documentId?: string | null
  documentTitle?: string | null
}

export interface KbSearchPayload {
  kbIds: string[]
  query: string
  matchCount?: number
}

export interface KbSearchResult {
  results: KbSearchHit[]
}

export interface KbChatPayload {
  kbIds: string[]
  query: string
  sessionId?: string | null
}

/** /kb/chat 的 citation 事件：`{references: SearchHit[]}` */
export interface KbCitationEvent {
  references?: KbSearchHit[]
}

/** 把检索命中项收敛成统一的引用卡片数据 */
export function toCitation(hit: KbSearchHit): Citation {
  return {
    content: hit.content ?? '',
    score: hit.score ?? null,
    documentId: hit.documentId ?? null,
    documentTitle: hit.documentTitle ?? null,
    chunkId: hit.chunkId ?? null,
  }
}

/** 保守判定：completed / failed 之外都算「还在解析」 */
export function isParsingStatus(status: string | null | undefined): boolean {
  const value = (status ?? '').trim().toLowerCase()
  return value !== 'completed' && value !== 'failed'
}
