import { getToken, getWorkspaceId, resolveBaseURL } from './http'

export interface SseHandlers {
  onEvent: (name: string, data: unknown) => void
  onError?: (message: string) => void
  onDone?: () => void
}

/**
 * 移动端 SSE：用 fetch + ReadableStream 手写解析（EventSource 不支持 POST 与自定义头）。
 * 与 PC 端行为一致：按空行分帧，event/data 逐行解析，AbortError 静默退出。
 */
export async function postSse(
  path: string,
  body: unknown,
  handlers: SseHandlers,
  signal?: AbortSignal,
): Promise<void> {
  const url = `${resolveBaseURL()}${path.startsWith('/') ? path : `/${path}`}`
  let response: Response
  try {
    response = await fetch(url, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'text/event-stream',
        Authorization: `Bearer ${getToken()}`,
        'X-Workspace-Id': getWorkspaceId(),
      },
      body: JSON.stringify(body),
      signal,
    })
  } catch (error) {
    if ((error as Error)?.name === 'AbortError') return
    handlers.onError?.('无法连接服务，请检查网络')
    return
  }

  if (!response.ok || !response.body) {
    let text = ''
    try {
      text = await response.text()
    } catch {
      /* ignore */
    }
    handlers.onError?.(text || `请求失败（HTTP ${response.status}）`)
    return
  }

  const reader = response.body.getReader()
  const decoder = new TextDecoder('utf-8')
  let buffer = ''

  const dispatch = (frame: string): void => {
    let event = 'message'
    const dataLines: string[] = []
    for (const line of frame.split('\n')) {
      const clean = line.replace(/\r$/, '')
      if (!clean || clean.startsWith(':')) continue
      if (clean.startsWith('event:')) event = clean.slice(6).trim()
      else if (clean.startsWith('data:')) dataLines.push(clean.slice(5).trim())
    }
    if (!dataLines.length) return
    const raw = dataLines.join('\n')
    if (raw === '[DONE]') {
      handlers.onDone?.()
      return
    }
    let data: unknown = raw
    try {
      data = JSON.parse(raw)
    } catch {
      /* 保留原始字符串 */
    }
    handlers.onEvent(event, data)
  }

  try {
    for (;;) {
      const { done, value } = await reader.read()
      if (done) break
      buffer += decoder.decode(value, { stream: true })
      let index = buffer.search(/\r?\n\r?\n/)
      while (index >= 0) {
        const frame = buffer.slice(0, index)
        buffer = buffer.slice(index).replace(/^\r?\n\r?\n/, '')
        dispatch(frame)
        index = buffer.search(/\r?\n\r?\n/)
      }
    }
    if (buffer.trim()) dispatch(buffer)
    handlers.onDone?.()
  } catch (error) {
    if ((error as Error)?.name === 'AbortError') return
    handlers.onError?.('连接中断，请重试')
  }
}
