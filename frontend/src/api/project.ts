import http from './http'
import type {
  CreateProjectPayload,
  PageResponse,
  ProjectDetail,
  ProjectDto,
  ProjectMemberDto,
  ProjectQuery,
  UpdateProjectPayload,
} from '@/types'

/** 项目列表（分页 + 关键词 + 状态） */
export function listProjects(query: ProjectQuery = {}): Promise<PageResponse<ProjectDto>> {
  return http.get<PageResponse<ProjectDto>>('/projects', {
    page: query.page ?? 0,
    size: query.size ?? 20,
    keyword: query.keyword || undefined,
    status: query.status || undefined,
  })
}

/** 创建项目 */
export function createProject(payload: CreateProjectPayload): Promise<ProjectDto> {
  return http.post<ProjectDto>('/projects', payload)
}

/** 项目详情（含成员与统计） */
export function getProject(id: number): Promise<ProjectDetail> {
  return http.get<ProjectDetail>(`/projects/${id}`)
}

/** 更新项目 */
export function updateProject(id: number, payload: UpdateProjectPayload): Promise<ProjectDto> {
  return http.put<ProjectDto>(`/projects/${id}`, payload)
}

/** 软删除（归档）项目 */
export function deleteProject(id: number): Promise<void> {
  return http.delete<void>(`/projects/${id}`)
}

/** 项目成员 */
export function listProjectMembers(id: number): Promise<ProjectMemberDto[]> {
  return http.get<ProjectMemberDto[]>(`/projects/${id}/members`)
}
