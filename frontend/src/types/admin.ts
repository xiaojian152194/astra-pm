/** 用户管理（仅系统管理员）相关类型，对应后端 com.astra.pm.admin.AdminUserDtos */

export interface AdminUserDto {
  id: number
  email: string
  displayName: string
  title?: string | null
  avatarColor?: string | null
  systemAdmin: boolean
  enabled: boolean
  workspaceCount: number
  lastLoginAt?: string | null
  createdAt: string
}

export interface AdminUserPage {
  items: AdminUserDto[]
  total: number
  page: number
  size: number
}

export interface CreateUserPayload {
  email: string
  displayName: string
  password?: string
  title?: string
  systemAdmin?: boolean
  workspaceId?: number
  role?: string
}

export interface UpdateUserPayload {
  displayName?: string
  title?: string
  enabled?: boolean
  systemAdmin?: boolean
}

export interface CredentialRes {
  user: AdminUserDto
  initialPassword: string
}

export interface PasswordRes {
  password: string
}

/* ------------------------------------------------------------------ */
/* 工作区管理（仅系统管理员）                                             */
/* 对应后端 com.astra.pm.admin.AdminWorkspaceDtos                        */
/* ------------------------------------------------------------------ */

export interface AdminWorkspaceDto {
  id: number
  name: string
  slug: string
  description?: string | null
  color?: string | null
  ownerId: number | null
  ownerName?: string | null
  memberCount: number
  projectCount: number
  taskCount: number
  archived: boolean
  createdAt: string
}

export interface AdminCreateWorkspacePayload {
  name: string
  description?: string
  color?: string
  /** 留空则归属当前管理员 */
  ownerId?: number
}

export interface AdminUpdateWorkspacePayload {
  name?: string
  description?: string
  color?: string
  ownerId?: number
  archived?: boolean
}
