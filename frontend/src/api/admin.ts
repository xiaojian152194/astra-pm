import http from './http'
import type {
  AdminUserDto,
  AdminUserPage,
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
