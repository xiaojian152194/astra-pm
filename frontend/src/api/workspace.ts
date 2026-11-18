import http from './http'
import type {
  CreateWorkspacePayload,
  MemberDto,
  WorkspaceDetail,
  WorkspaceDto,
  WorkspaceRole,
} from '@/types'

/** 当前用户的工作区列表 */
export function listWorkspaces(): Promise<WorkspaceDto[]> {
  return http.get<WorkspaceDto[]>('/workspaces')
}

/** 创建工作区 */
export function createWorkspace(payload: CreateWorkspacePayload): Promise<WorkspaceDto> {
  return http.post<WorkspaceDto>('/workspaces', payload)
}

/** 工作区详情（含成员） */
export function getWorkspace(id: number): Promise<WorkspaceDetail> {
  return http.get<WorkspaceDetail>(`/workspaces/${id}`)
}

/** 修改工作区信息（名称 / 描述 / 颜色），需要 OWNER 或 ADMIN */
export function updateWorkspace(
  id: number,
  payload: { name?: string; description?: string; color?: string },
): Promise<WorkspaceDto> {
  return http.put<WorkspaceDto>(`/workspaces/${id}`, payload)
}

/** 工作区成员 */
export function listMembers(id: number): Promise<MemberDto[]> {
  return http.get<MemberDto[]>(`/workspaces/${id}/members`)
}

/** 邀请成员 */
export function addMember(id: number, payload: { email: string; role?: WorkspaceRole }): Promise<MemberDto> {
  return http.post<MemberDto>(`/workspaces/${id}/members`, payload)
}

/** 调整成员角色 */
export function changeMemberRole(id: number, userId: number, role: WorkspaceRole): Promise<MemberDto> {
  return http.patch<MemberDto>(`/workspaces/${id}/members/${userId}`, { role })
}

/** 移除成员 */
export function removeMember(id: number, userId: number): Promise<void> {
  return http.delete<void>(`/workspaces/${id}/members/${userId}`)
}
