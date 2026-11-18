import http from './http'
import type {
  BoardRes,
  CommentDto,
  CreateTaskPayload,
  PageResponse,
  TaskDetail,
  TaskDto,
  TaskQuery,
  TaskStatus,
  UpdateTaskPayload,
} from '@/types'

/** 项目内任务分页 */
export function listProjectTasks(
  projectId: number,
  query: TaskQuery = {},
): Promise<PageResponse<TaskDto>> {
  return http.get<PageResponse<TaskDto>>(`/projects/${projectId}/tasks`, {
    page: query.page ?? 0,
    size: query.size ?? 20,
    status: query.status || undefined,
    assigneeId: query.assigneeId ?? undefined,
    priority: query.priority || undefined,
    type: query.type || undefined,
    keyword: query.keyword || undefined,
  })
}

/** 看板数据（按 TODO/IN_PROGRESS/REVIEW/DONE 分列） */
export function getBoard(projectId: number): Promise<BoardRes> {
  return http.get<BoardRes>(`/projects/${projectId}/board`)
}

/** 跨项目任务列表 */
export function listTasks(query: TaskQuery & { projectId?: number; mine?: boolean } = {}): Promise<PageResponse<TaskDto>> {
  return http.get<PageResponse<TaskDto>>('/tasks', {
    page: query.page ?? 0,
    size: query.size ?? 20,
    projectId: query.projectId ?? undefined,
    mine: query.mine ?? undefined,
    status: query.status || undefined,
    keyword: query.keyword || undefined,
  })
}

/** 新建任务 */
export function createTask(projectId: number, payload: CreateTaskPayload): Promise<TaskDto> {
  return http.post<TaskDto>(`/projects/${projectId}/tasks`, payload)
}

/** 任务详情 */
export function getTask(id: number): Promise<TaskDetail> {
  return http.get<TaskDetail>(`/tasks/${id}`)
}

/** 更新任务 */
export function updateTask(id: number, payload: UpdateTaskPayload): Promise<TaskDto> {
  return http.put<TaskDto>(`/tasks/${id}`, payload)
}

/** 修改状态 */
export function patchTaskStatus(id: number, status: TaskStatus, boardRank?: number): Promise<TaskDto> {
  return http.patch<TaskDto>(`/tasks/${id}/status`, { status, boardRank })
}

/** 看板拖拽（状态 + 排序） */
export function moveTask(id: number, status: TaskStatus, boardRank: number): Promise<TaskDto> {
  return http.patch<TaskDto>(`/tasks/${id}/move`, { status, boardRank })
}

/** 软删除任务 */
export function deleteTask(id: number): Promise<void> {
  return http.delete<void>(`/tasks/${id}`)
}

/** 任务评论 */
export function listComments(taskId: number): Promise<CommentDto[]> {
  return http.get<CommentDto[]>(`/tasks/${taskId}/comments`)
}

/** 新增评论 */
export function addComment(taskId: number, content: string): Promise<CommentDto> {
  return http.post<CommentDto>(`/tasks/${taskId}/comments`, { content })
}
