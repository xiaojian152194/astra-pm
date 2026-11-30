import http from './http'
import type {
  AuthRes,
  BoardRes,
  CommentDto,
  DashboardOverview,
  MeRes,
  NotificationDto,
  PageResponse,
  WorklogDto,
  AttachmentDto,
  ProjectDetail,
  ProjectDto,
  TaskDetail,
  TaskDto,
  TaskStatus,
  WorkspaceDto,
} from '@/types'

/* ---------------- 认证 ---------------- */
export function login(payload: { email: string; password: string }) {
  return http.post<AuthRes>('/auth/login', payload)
}

export function fetchMe() {
  return http.get<MeRes>('/auth/me')
}

/* ---------------- 工作区 ---------------- */
export function listWorkspaces() {
  return http.get<WorkspaceDto[]>('/workspaces')
}

/* ---------------- 项目 ---------------- */
export function listProjects(params: { keyword?: string; status?: string; page?: number; size?: number } = {}) {
  return http.get<PageResponse<ProjectDto>>('/projects', {
    keyword: params.keyword || undefined,
    status: params.status || undefined,
    page: params.page ?? 0,
    size: params.size ?? 20,
  })
}

export function getProject(id: number) {
  return http.get<ProjectDetail>(`/projects/${id}`)
}

/* ---------------- 任务 ---------------- */
export function getBoard(projectId: number) {
  return http.get<BoardRes>(`/projects/${projectId}/board`)
}

export function listProjectTasks(projectId: number, params: { page?: number; size?: number; status?: TaskStatus } = {}) {
  return http.get<PageResponse<TaskDto>>(`/projects/${projectId}/tasks`, {
    page: params.page ?? 0,
    size: params.size ?? 20,
    status: params.status || undefined,
  })
}

export function listMyTasks(params: { page?: number; size?: number } = {}) {
  return http.get<PageResponse<TaskDto>>('/tasks', { mine: true, page: params.page ?? 0, size: params.size ?? 30 })
}

export function getTask(id: number) {
  return http.get<TaskDetail>(`/tasks/${id}`)
}

export function moveTask(id: number, status: TaskStatus, boardRank = 0) {
  return http.patch<TaskDto>(`/tasks/${id}/move`, { status, boardRank })
}

export function patchStatus(id: number, status: TaskStatus) {
  return http.patch<TaskDto>(`/tasks/${id}/status`, { status })
}

export function addComment(taskId: number, content: string) {
  return http.post<CommentDto>(`/tasks/${taskId}/comments`, { content })
}

export function createTask(projectId: number, payload: Record<string, unknown>) {
  return http.post<TaskDto>(`/projects/${projectId}/tasks`, payload)
}

/* ---------------- 仪表盘 ---------------- */
export function getOverview() {
  return http.get<DashboardOverview>('/dashboard/overview')
}

/* ---------------- 通知 ---------------- */
export function listNotifications(params: { page?: number; size?: number } = {}) {
  return http.get<PageResponse<NotificationDto>>('/notifications', {
    page: params.page ?? 0,
    size: params.size ?? 20,
  })
}

/* ---------------- 动态 ---------------- */
export interface ActivityDto {
  id: number
  type: string
  summary: string
  actorId?: number | null
  projectId?: number | null
  taskId?: number | null
  createdAt: string
}

export function listActivities(params: { page?: number; size?: number } = {}) {
  return http.get<PageResponse<ActivityDto>>('/activities', {
    page: params.page ?? 0,
    size: params.size ?? 30,
  })
}

/* ---------------- 成员 ---------------- */
export interface MemberDto {
  userId: number
  email: string
  displayName: string
  avatarColor?: string | null
  title?: string | null
  role: string
  joinedAt: string
}

export function listMembers(workspaceId: number) {
  return http.get<MemberDto[]>(`/workspaces/${workspaceId}/members`)
}

/* ---------------- 工时 / 附件 ---------------- */
export function addWorklog(payload: { taskId: number; hours: number; workDate: string; note?: string }) {
  return http.post<WorklogDto>('/worklogs', payload)
}

export function listTaskAttachments(taskId: number) {
  return http.get<AttachmentDto[]>(`/tasks/${taskId}/attachments`)
}

/* ---------------- 通知 ---------------- */
export function unreadCount() {
  return http.get<{ count: number }>('/notifications/unread-count')
}

export function markAllRead() {
  return http.post<{ updated: number }>('/notifications/read-all')
}

/* ---------------- AI ---------------- */
export interface AiConfig {
  enabled: boolean
  configured: boolean
  model: string
  baseUrl: string
}

export function getAiConfig() {
  return http.get<AiConfig>('/ai/config')
}

export interface AiConversation {
  id: number
  title: string
  projectId?: number | null
  updatedAt: string
}

export function listConversations() {
  return http.get<AiConversation[]>('/ai/conversations')
}

export function createConversation(payload: { title?: string; projectId?: number } = {}) {
  return http.post<AiConversation>('/ai/conversations', payload)
}

export function listMessages(conversationId: number) {
  return http.get<Array<{ id: number; role: string; content: string; createdAt: string }>>(
    `/ai/conversations/${conversationId}/messages`,
  )
}

/* ---------------- 知识库 ---------------- */
export interface KbInfo {
  id: string
  name: string
  description?: string | null
  documentCount: number
  updatedAt?: string | null
}

export function kbHealth() {
  return http.get<{ connected: boolean; message: string; baseUrl: string }>('/kb/health')
}

export function listKnowledgeBases() {
  return http.get<KbInfo[]>('/kb/knowledge-bases')
}
