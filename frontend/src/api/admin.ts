import http from './http'
import type {
  AdminCreateWorkspacePayload,
  AdminUpdateWorkspacePayload,
  AdminUserDto,
  AdminUserPage,
  AdminWorkspaceDto,
  CreateUserPayload,
  CredentialRes,
  PasswordRes,
  UpdateUserPayload,
} from '@/types/admin'

/** 用户列表（仅系统管理员） */
export function listUsers(params: { keyword?: string; page?: number; size?: number } = {}) {
  return http.get<AdminUserPage>('/admin/users', {
    keyword: params.keyword || undefined,
    page: params.page ?? 0,
    size: params.size ?? 20,
  })
}

/** 新建账号：password 留空则后端生成并一次性返回 */
export function createUser(payload: CreateUserPayload) {
  return http.post<CredentialRes>('/admin/users', payload)
}

/** 启停用 / 设为管理员 / 基本信息 */
export function updateUser(id: number, payload: UpdateUserPayload) {
  return http.put<AdminUserDto>(`/admin/users/${id}`, payload)
}

/** 重置密码：password 留空则后端生成并一次性返回 */
export function resetPassword(id: number, password?: string) {
  return http.post<PasswordRes>(`/admin/users/${id}/reset-password`, { password })
}

/** 删除账号（不可删除自己；系统至少保留一个管理员） */
export function deleteUser(id: number) {
  return http.delete<void>(`/admin/users/${id}`)
}

/* ------------------------------------------------------------------ */
/* 工作区管理（仅系统管理员，跨工作区）                                   */
/* ------------------------------------------------------------------ */

/** 全部工作区（含已归档），带成员/项目/任务计数与所有者 */
export function listWorkspaces() {
  return http.get<AdminWorkspaceDto[]>('/admin/workspaces')
}

/** 新建工作区：ownerId 留空则归属当前管理员 */
export function createWorkspace(payload: AdminCreateWorkspacePayload) {
  return http.post<AdminWorkspaceDto>('/admin/workspaces', payload)
}

/** 改名 / 改描述 / 换主题色 / 换所有者 / 归档或恢复 */
export function updateWorkspace(id: number, payload: AdminUpdateWorkspacePayload) {
  return http.put<AdminWorkspaceDto>(`/admin/workspaces/${id}`, payload)
}

/** 硬删除工作区，级联清理其下项目、任务、评论、工时、附件等全部数据 */
export function deleteWorkspace(id: number) {
  return http.delete<void>(`/admin/workspaces/${id}`)
}
