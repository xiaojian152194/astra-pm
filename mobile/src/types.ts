export interface ApiResponse<T> {
  code: number
  message: string
  data: T
}

export interface PageResponse<T> {
  items: T[]
  total: number
  page: number
  size: number
}

export interface UserDto {
  id: number
  email: string
  displayName: string
  avatarColor?: string | null
  title?: string | null
  systemAdmin: boolean
}

export type WorkspaceRole = 'OWNER' | 'ADMIN' | 'PM' | 'MEMBER' | 'VIEWER'

export interface WorkspaceDto {
  id: number
  name: string
  slug: string
  description?: string | null
  color?: string | null
  role: WorkspaceRole
  ownerId: number
  memberCount: number
  createdAt: string
}

export interface AuthRes {
  token: string
  expiresIn: number
  user: UserDto
  workspaces: WorkspaceDto[]
}

export interface MeRes {
  user: UserDto
  workspaces: WorkspaceDto[]
}

export type ProjectStatus = 'PLANNING' | 'ACTIVE' | 'PAUSED' | 'DONE' | 'ARCHIVED'

export interface ProjectDto {
  id: number
  workspaceId: number
  name: string
  projectKey: string
  description?: string | null
  status: ProjectStatus
  color?: string | null
  ownerId: number
  ownerName: string
  startDate?: string | null
  dueDate?: string | null
  taskCount: number
  doneCount: number
  progress: number
  memberCount: number
  createdAt: string
}

export interface ProjectDetail {
  project: ProjectDto
  members: Array<{ userId: number; displayName: string; role: string; avatarColor?: string | null }>
  stats: { total: number; done: number; inProgress: number; overdue: number; todo: number; progress: number }
}

export type TaskStatus = 'TODO' | 'IN_PROGRESS' | 'REVIEW' | 'DONE' | 'CANCELLED'
export type TaskPriority = 'LOW' | 'MEDIUM' | 'HIGH' | 'URGENT'
export type TaskType = 'TASK' | 'BUG' | 'STORY' | 'EPIC'

export interface LabelDto {
  id: number
  name: string
  color: string
}

export interface TaskDto {
  id: number
  taskKey: string
  projectId: number
  projectName: string
  parentId?: number | null
  title: string
  description?: string | null
  status: TaskStatus
  priority: TaskPriority
  type: TaskType
  assigneeId?: number | null
  assigneeName?: string | null
  assigneeColor?: string | null
  dueDate?: string | null
  estimateHours?: number | null
  spentHours?: number | null
  labels: LabelDto[]
  childCount: number
  commentCount: number
  createdAt: string
  updatedAt: string
}

export interface BoardColumn {
  status: TaskStatus
  count: number
  tasks: TaskDto[]
}

export interface BoardRes {
  columns: BoardColumn[]
}

export interface CommentDto {
  id: number
  taskId: number
  authorId: number
  authorName: string
  authorColor?: string | null
  content: string
  createdAt: string
}

export interface WorklogDto {
  id: number
  taskId: number
  userId: number
  userName?: string | null
  hours: number
  workDate: string
  note?: string | null
}

export interface AttachmentDto {
  id: number
  filename: string
  contentType?: string | null
  size: number
  url: string
  createdAt: string
}

export interface TaskDetail {
  task: TaskDto
  children: TaskDto[]
  comments: CommentDto[]
  worklogs: WorklogDto[]
  attachments: AttachmentDto[]
  activities: Array<{ id: number; type: string; summary: string; createdAt: string }>
}

export interface DashboardOverview {
  projectCount: number
  activeProjectCount: number
  taskCount: number
  openTaskCount: number
  doneTaskCount: number
  overdueCount: number
  dueSoonCount: number
  myOpenTaskCount: number
  memberCount: number
  upcoming: Array<{
    id: number
    taskKey: string
    title: string
    projectId: number
    projectName: string
    dueDate?: string | null
    status: TaskStatus
  }>
  projects: Array<{
    id: number
    name: string
    projectKey: string
    color?: string | null
    progress: number
    taskCount: number
    doneCount: number
    overdueCount: number
  }>
}

export interface NotificationDto {
  id: number
  type: string
  title: string
  body?: string | null
  link?: string | null
  read: boolean
  createdAt: string
}
