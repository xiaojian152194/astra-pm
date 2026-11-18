import http, { getToken, getWorkspaceId } from './http'
import type { ID } from '@/types'
import type {
  AttachmentDto,
  DownloadAttachmentOptions,
  UploadAttachmentOptions,
} from '@/types/task-extra'

/**
 * 附件接口封装，对应 docs/api-contract.md 第 8 节。
 *
 * 后端 `AttachmentDto.url` 形如 `/api/attachments/{id}/download`（已自带 context-path），
 * 而 http 实例的 baseURL 也是 `/api`，所以这里**统一按 baseURL 拼**，避免出现 `/api/api`；
 * 若后端给了绝对地址（http/https 开头）则原样使用。
 */
const API_BASE = (import.meta.env.VITE_API_BASE_URL || '/api').replace(/\/+$/, '')

/** 拼接下载地址（与后端 AttachmentDto.url 规则一致） */
export function downloadUrl(id: ID): string {
  return `${API_BASE}/attachments/${id}/download`
}

/** 绝对地址直接用；后端返回的 /api/... 与本地 baseURL 对齐，避免 /api/api 或跨域丢失前缀 */
function normalizeUrl(raw: string | null | undefined, id: ID): string {
  if (!raw) return downloadUrl(id)
  if (/^https?:\/\//i.test(raw)) return raw
  if (raw.startsWith('/api/')) {
    // 后端 url 自带 /api 前缀：baseURL 也是 /api 时原样用，否则换成配置的 baseURL
    return API_BASE === '/api' ? raw : `${API_BASE}${raw.slice(4)}`
  }
  return raw.startsWith('/') ? raw : `/${raw}`
}

/** 上传附件（multipart/form-data，taskId / projectId 至少给一个） */
export function uploadAttachment(
  file: File,
  options: UploadAttachmentOptions = {},
): Promise<AttachmentDto> {
  const form = new FormData()
  form.append('file', file)
  if (options.taskId != null) form.append('taskId', String(options.taskId))
  if (options.projectId != null) form.append('projectId', String(options.projectId))
  // 不手动设置 Content-Type：交给浏览器/axios 生成带 boundary 的头
  return http.post<AttachmentDto>('/attachments', form)
}

/** 某个任务下的附件列表 */
export function listTaskAttachments(taskId: ID): Promise<AttachmentDto[]> {
  return http.get<AttachmentDto[]>(`/tasks/${taskId}/attachments`)
}

/** 删除附件 */
export function deleteAttachment(id: ID): Promise<void> {
  return http.delete<void>(`/attachments/${id}`)
}

/** 从 Content-Disposition 里取文件名（优先 RFC 5987 的 filename*） */
function filenameFromDisposition(header: string | null): string | null {
  if (!header) return null
  const utf8 = /filename\*=UTF-8''([^;]+)/i.exec(header)
  if (utf8?.[1]) {
    try {
      return decodeURIComponent(utf8[1].trim())
    } catch {
      return utf8[1].trim()
    }
  }
  const plain = /filename="?([^";]+)"?/i.exec(header)
  return plain?.[1]?.trim() || null
}

/** 触发浏览器下载（Blob + a[download]） */
function saveBlob(blob: Blob, filename: string): void {
  const objectUrl = URL.createObjectURL(blob)
  const anchor = document.createElement('a')
  anchor.href = objectUrl
  anchor.download = filename
  anchor.rel = 'noopener'
  anchor.style.display = 'none'
  document.body.appendChild(anchor)
  anchor.click()
  anchor.remove()
  // 立刻 revoke 在部分浏览器会中断下载，延后一拍
  window.setTimeout(() => URL.revokeObjectURL(objectUrl), 1000)
}

/**
 * 下载附件。
 * 下载接口需要 Authorization 头，无法用 window.open 直链（会 401），
 * 所以用 fetch 带上 token + X-Workspace-Id 取 blob，再用 a[download] 落盘。
 */
export async function downloadAttachment(
  attachment: Pick<AttachmentDto, 'id' | 'filename'> & { url?: string | null },
  options: DownloadAttachmentOptions = {},
): Promise<void> {
  const url = normalizeUrl(options.url ?? attachment.url, attachment.id)
  const headers: Record<string, string> = {}
  const token = getToken()
  if (token) headers.Authorization = `Bearer ${token}`
  const workspaceId = getWorkspaceId()
  if (workspaceId) headers['X-Workspace-Id'] = workspaceId

  const response = await fetch(url, { method: 'GET', headers })
  if (!response.ok) {
    throw new Error(
      response.status === 401 ? '下载失败：登录状态已失效' : `下载失败（HTTP ${response.status}）`,
    )
  }
  const blob = await response.blob()
  const filename =
    options.filename ||
    filenameFromDisposition(response.headers.get('Content-Disposition')) ||
    attachment.filename ||
    `attachment-${attachment.id}`
  saveBlob(blob, filename)
}
