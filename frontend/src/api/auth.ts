import http from './http'
import type {
  AuthRes,
  LoginPayload,
  MeRes,
  RegisterPayload,
  UpdateProfilePayload,
  UserDto,
} from '@/types'

/** 登录 */
export function login(payload: LoginPayload): Promise<AuthRes> {
  return http.post<AuthRes>('/auth/login', payload)
}

/** 注册（可选同时创建工作区） */
export function register(payload: RegisterPayload): Promise<AuthRes> {
  return http.post<AuthRes>('/auth/register', payload)
}

/** 当前用户 + 可见工作区 */
export function fetchMe(): Promise<MeRes> {
  return http.get<MeRes>('/auth/me')
}

/** 更新个人资料 */
export function updateProfile(payload: UpdateProfilePayload): Promise<UserDto> {
  return http.put<UserDto>('/auth/me', payload)
}

/** 修改密码 */
export function changePassword(payload: {
  oldPassword: string
  newPassword: string
}): Promise<void> {
  return http.post<void>('/auth/password', payload)
}

/** 按关键词搜索用户 */
export function searchUsers(keyword?: string): Promise<UserDto[]> {
  return http.get<UserDto[]>('/auth/users', keyword ? { keyword } : undefined)
}
