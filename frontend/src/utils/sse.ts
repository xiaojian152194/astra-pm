/**
 * 极简 SSE 客户端：fetch + ReadableStream 手工解析 `event:` / `data:` 帧。
 *
 * 为什么不用 EventSource：
 * 1. 只能发 GET，无法携带 body（我们需要 POST 一段 JSON）；
 * 2. 无法自定义请求头，带不上 `Authorization` 与 `X-Workspace-Id`；
 * 3. 不支持 AbortController，做不了「停止生成」。
 *
 * 协议容错：
 * - 分帧分隔符兼容 `\n\n`、`\r\n\r\n`、`\r\r`，跨 chunk 的半截分隔符留在 buffer 里等下一段；
 * - `event:` 与 `data:` 冒号后可能没有空格（后端实测就是 `event:error`）；
 * - 一帧可以有多行 `data:`，按规范用 `\n` 拼接；
 * - 注释行（以 `:` 开头）、`id:`、`retry:` 一律忽略；
 * - `data: [DONE]` 只当结束哨兵，绝不当业务事件。
 */
import { getToken, getWorkspaceId } from '@/api/http'

export interface SseFrame {
  /** 事件名，缺省为 message */
  name: string
  /** 原始 data 文本（多行以 \n 拼接，未做 JSON 解析） */
  data: string
}

export interface SseHandlers {
  /** 每解析出一帧调用一次；data 已尽力 JSON.parse，失败时回传原始字符串 */
  onEvent: (name: string, data: unknown) => void
  /** 连接失败 / HTTP 非 2xx / 读流中断（主动 abort 不会触发） */
  onError?: (error: SseRequestError) => void
  /** 流正常结束（服务端关闭或收到 [DONE]） */
  onDone?: () => void
}

export class SseRequestError extends Error {
  /** HTTP 状态码，0 表示网络层失败 */
  readonly status: number

  constructor(message: string, status = 0) {
    super(message)
    this.name = 'SseRequestError'
    this.status = status
  }
}

const FRAME_SEPARATOR = /\r\n\r\n|\n\n|\r\r/g
const API_BASE = (import.meta.env.VITE_API_BASE_URL || '/api').replace(/\/+$/, '')

/** 从 buffer 头部切出第一帧；没有完整分隔符时返回 null（等下一个 chunk） */
function takeFrame(source: string): { frame: string; rest: string } | null {
  FRAME_SEPARATOR.lastIndex = 0
  const match = FRAME_SEPARATOR.exec(source)
  if (!match) return null
  return { frame: source.slice(0, match.index), rest: source.slice(match.index + match[0].length) }
}

/** 与 axios 实例共用同一个 baseURL（默认 /api） */
export function resolveSseUrl(url: string): string {
  if (/^https?:\/\//i.test(url)) return url
  return `${API_BASE}${url.startsWith('/') ? url : `/${url}`}`
}

/** 解析单帧文本；没有 data 行时返回 null */
export function parseSseFrame(rawFrame: string): SseFrame | null {
  let name = 'message'
  const dataLines: string[] = []

  for (const rawLine of rawFrame.split('\n')) {
    const line = rawLine.endsWith('\r') ? rawLine.slice(0, -1) : rawLine
    if (!line || line.startsWith(':')) continue

    const colon = line.indexOf(':')
    const field = colon === -1 ? line : line.slice(0, colon)
    let value = colon === -1 ? '' : line.slice(colon + 1)
    if (value.startsWith(' ')) value = value.slice(1)

    if (field === 'event') {
      name = value.trim() || 'message'
    } else if (field === 'data') {
      dataLines.push(value)
    }
    // id / retry 等字段忽略
  }

  if (!dataLines.length) return null
  return { name, data: dataLines.join('\n') }
}

function parsePayload(data: string): unknown {
  const text = data.trim()
  if (!text) return ''
  if (text === '[DONE]') return text
  try {
    return JSON.parse(text) as unknown
  } catch {
    return data
  }
}

function isAbortError(error: unknown): boolean {
  if (!error || typeof error !== 'object') return false
  const name = (error as { name?: unknown }).name
  return name === 'AbortError' || name === 'TimeoutError'
}

function networkMessage(error: unknown): string {
  if (error instanceof Error && error.message) {
    if (/failed to fetch|networkerror|load failed/i.test(error.message)) {
      return '无法连接后端服务，请确认 8080 端口已启动'
    }
    return error.message
  }
  return '网络连接中断，请稍后重试'
}

/** 从错误响应体里挖出后端给的 message（统一响应包或纯文本） */
async function extractErrorMessage(response: Response): Promise<string> {
  if (response.status === 401) return '登录已过期，请重新登录'
  let text = ''
  try {
    text = await response.text()
  } catch {
    text = ''
  }
  const trimmed = text.trim()
  if (trimmed) {
    try {
      const payload = JSON.parse(trimmed) as Record<string, unknown>
      const direct = payload.message
      const nested = (payload.data as Record<string, unknown> | undefined)?.message
      const error = payload.error
      if (typeof direct === 'string' && direct) return direct
      if (typeof nested === 'string' && nested) return nested
      if (typeof error === 'string' && error) return error
    } catch {
      // 不是 JSON，直接回传文本片段
    }
    return trimmed.length > 200 ? `${trimmed.slice(0, 200)}…` : trimmed
  }
  return `请求失败（HTTP ${response.status}）`
}

/**
 * POST 一个 SSE 请求并逐帧回调。
 *
 * @param url      以 `/` 开头的后端路径（会自动拼上 VITE_API_BASE_URL）
 * @param body     JSON 请求体
 * @param handlers 事件回调
 * @param signal   用于「停止生成」
 */
export async function postSse(
  url: string,
  body: unknown,
  handlers: SseHandlers,
  signal?: AbortSignal,
): Promise<void> {
  const headers: Record<string, string> = {
    Accept: 'text/event-stream',
    'Content-Type': 'application/json',
  }
  const token = getToken()
  if (token) headers.Authorization = `Bearer ${token}`
  const workspaceId = getWorkspaceId()
  if (workspaceId) headers['X-Workspace-Id'] = workspaceId

  let response: Response
  try {
    response = await fetch(resolveSseUrl(url), {
      method: 'POST',
      headers,
      body: JSON.stringify(body ?? {}),
      signal,
      // 同源走 cookie 没意义，token 已在 header 里
      credentials: 'same-origin',
    })
  } catch (error) {
    if (isAbortError(error)) return
    handlers.onError?.(new SseRequestError(networkMessage(error)))
    return
  }

  if (!response.ok) {
    handlers.onError?.(new SseRequestError(await extractErrorMessage(response), response.status))
    return
  }
  if (!response.body) {
    handlers.onError?.(new SseRequestError('当前浏览器不支持流式响应（ReadableStream 不可用）'))
    return
  }

  const reader = response.body.getReader()
  const decoder = new TextDecoder('utf-8')
  let buffer = ''
  let stopped = false

  /** 处理 buffer 里所有完整帧，返回是否收到 [DONE] 哨兵 */
  const drain = (): boolean => {
    let next = takeFrame(buffer)
    while (next) {
      const frame = parseSseFrame(next.frame)
      buffer = next.rest
      if (frame) {
        if (frame.data.trim() === '[DONE]') return true
        handlers.onEvent(frame.name, parsePayload(frame.data))
      }
      next = takeFrame(buffer)
    }
    return false
  }

  try {
    while (!stopped) {
      const { done, value } = await reader.read()
      if (done) break
      buffer += decoder.decode(value, { stream: true })
      stopped = drain()
    }

    // 收尾：flush 解码器残留的多字节字符 + 处理最后一段没有分隔符的帧
    buffer += decoder.decode()
    if (!stopped) stopped = drain()
    if (!stopped) {
      const tail = parseSseFrame(buffer)
      if (tail) handlers.onEvent(tail.name, parsePayload(tail.data))
    }
  } catch (error) {
    if (!isAbortError(error)) {
      handlers.onError?.(new SseRequestError(networkMessage(error)))
    }
    return
  } finally {
    try {
      reader.releaseLock()
    } catch {
      // 已经释放或流已关闭
    }
  }

  handlers.onDone?.()
}
