/**
 * 与后端 DTO 一一对应的 TypeScript 类型定义。
 * 后端主键为 Long，JSON 中为 number；日期为 "YYYY-MM-DD"，时间戳为 ISO-8601 字符串。
 */

export type ID = number

/** 统一响应包 */
export interface ApiResponse<T> {
  code: number
  message: string
  data: T
}

/** 分页响应 */
export interface PageResponse<T> {
  items: T[]
  total: number
  page: number
  size: number
}

export interface PageQuery {
  page?: number
  size?: number
}

/* ------------------------------------------------------------------ */
/* 认证 / 用户                                                          */
/* ------------------------------------------------------------------ */

export interface UserDto {
  id: ID
  email: string
  displayName: string
  avatarColor?: string | null
  title?: string | null
  systemAdmin: boolean
}

export type WorkspaceRole = 'OWNER' | 'ADMIN' | 'PM' | 'MEMBER' | 'VIEWER'

export interface WorkspaceDto {
  id: ID
  name: string
  slug: string
  description?: string | null
  color?: string | null
  role: WorkspaceRole
  ownerId: ID
  memberCount: number
  createdAt: string
}

export interface MemberDto {
  userId: ID
  email: string
  displayName: string
  avatarColor?: string | null
  title?: string | null
  role: WorkspaceRole
  joinedAt: string
}

export interface WorkspaceDetail {
  workspace: WorkspaceDto
  members: MemberDto[]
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

export interface LoginPayload {
  email: string
  password: string
}

export interface RegisterPayload {
  email: string
  password: string
  displayName: string
  workspaceName?: string
}

export interface UpdateProfilePayload {
  displayName?: string
  title?: string
  avatarColor?: string
}

export interface CreateWorkspacePayload {
  name: string
  description?: string
}

/* ------------------------------------------------------------------ */
/* 项目                                                                */
/* ------------------------------------------------------------------ */

export type ProjectStatus = 'PLANNING' | 'ACTIVE' | 'PAUSED' | 'DONE' | 'ARCHIVED'

export interface ProjectDto {
  id: ID
  workspaceId: ID
  name: string
  projectKey: string
  description?: string | null
  status: ProjectStatus
  color?: string | null
  ownerId: ID
  ownerName: string
  startDate?: string | null
  dueDate?: string | null
  taskCount: number
  doneCount: number
  progress: number
  memberCount: number
  createdAt: string
}

export interface ProjectMemberDto {
  userId: ID
  displayName: string
  email: string
  avatarColor?: string | null
  role: string
  taskCount: number
}

export interface ProjectStats {
  total: number
  done: number
  inProgress: number
  overdue: number
  todo: number
  progress: number
  myOpen: number
}

export interface ProjectDetail {
  project: ProjectDto
  members: ProjectMemberDto[]
  stats: ProjectStats
}

export interface ProjectQuery extends PageQuery {
  keyword?: string
  status?: ProjectStatus
}

export interface CreateProjectPayload {
  name: string
  projectKey?: string
  description?: string
  color?: string
  startDate?: string
  dueDate?: string
  memberIds?: ID[]
}

export interface UpdateProjectPayload {
  name?: string
  description?: string
  status?: ProjectStatus
  color?: string
  startDate?: string
  dueDate?: string
}

/* ------------------------------------------------------------------ */
/* 任务                                                                */
/* ------------------------------------------------------------------ */

export type TaskStatus = 'TODO' | 'IN_PROGRESS' | 'REVIEW' | 'DONE' | 'CANCELLED'
export type TaskPriority = 'LOW' | 'MEDIUM' | 'HIGH' | 'URGENT'
export type TaskType = 'TASK' | 'BUG' | 'STORY' | 'EPIC'

export interface LabelDto {
  id: ID
  name: string
  color: string
}

export interface TaskDto {
  id: ID
  taskKey: string
  projectId: ID
  projectName: string
  parentId?: ID | null
  title: string
  description?: string | null
  status: TaskStatus
  priority: TaskPriority
  type: TaskType
  assigneeId?: ID | null
  assigneeName?: string | null
  assigneeColor?: string | null
  reporterId?: ID | null
  reporterName?: string | null
  sprintId?: ID | null
  milestoneId?: ID | null
  startDate?: string | null
  dueDate?: string | null
  estimateHours?: number | null
  spentHours?: number | null
  boardRank?: number | null
  labels: LabelDto[]
  childCount: number
  commentCount: number
  createdAt: string
  updatedAt: string
  completedAt?: string | null
}

export interface CommentDto {
  id: ID
  taskId: ID
  authorId: ID
  authorName: string
  authorColor?: string | null
  content: string
  edited: boolean
  createdAt: string
}

export interface BoardColumn {
  status: TaskStatus
  count: number
  tasks: TaskDto[]
}

export interface BoardRes {
  columns: BoardColumn[]
}

export interface TaskDetail {
  task: TaskDto
  children: TaskDto[]
  comments: CommentDto[]
  attachments: unknown[]
  worklogs: unknown[]
  activities: ActivityDto[]
}

export interface TaskQuery extends PageQuery {
  status?: TaskStatus
  assigneeId?: ID
  priority?: TaskPriority
  type?: TaskType
  keyword?: string
}

export interface CreateTaskPayload {
  title: string
  description?: string
  status?: TaskStatus
  priority?: TaskPriority
  type?: TaskType
  assigneeId?: ID
  parentId?: ID
  sprintId?: ID
  milestoneId?: ID
  startDate?: string
  dueDate?: string
  estimateHours?: number
  labelIds?: ID[]
}

export type UpdateTaskPayload = Partial<CreateTaskPayload> & { boardRank?: number }

/* ------------------------------------------------------------------ */
/* 仪表盘                                                              */
/* ------------------------------------------------------------------ */

export interface StatusCount {
  status: TaskStatus
  count: number
}

export interface PriorityCount {
  priority: TaskPriority
  count: number
}

export interface WorkloadItem {
  userId: ID
  userName: string
  userColor?: string | null
  hours: number
}

export interface ProjectSummary {
  id: ID
  name: string
  projectKey: string
  color?: string | null
  progress: number
  taskCount: number
  doneCount: number
  overdueCount: number
}

export interface UpcomingTask {
  id: ID
  taskKey: string
  title: string
  projectId: ID
  projectName: string
  dueDate?: string | null
  status: TaskStatus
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
  statusDistribution: StatusCount[]
  priorityDistribution: PriorityCount[]
  workload: WorkloadItem[]
  projects: ProjectSummary[]
  upcoming: UpcomingTask[]
}

/* ------------------------------------------------------------------ */
/* 活动 / 通知                                                          */
/* ------------------------------------------------------------------ */

export interface ActivityDto {
  id: ID
  type: string
  summary: string
  actorId?: ID | null
  projectId?: ID | null
  taskId?: ID | null
  payload?: string | null
  createdAt: string
}

export interface ActivityQuery extends PageQuery {
  projectId?: ID
}

export interface NotificationDto {
  id: ID
  workspaceId: ID
  type: string
  title: string
  body?: string | null
  link?: string | null
  read: boolean
  createdAt: string
}

export interface UnreadCount {
  count: number
}
