/**
 * 本期补充类型：只放 `@/types/index.ts` 里尚未声明、但后端已按
 * `docs/api-contract.md` 返回的 DTO（附件 / 甘特 / 里程碑 / 迭代 / 工时 / AI 拆解）。
 *
 * 约定与 index.ts 保持一致：主键为 number，日期为 "YYYY-MM-DD"，时间戳为 ISO-8601 字符串。
 */
import type { ID, TaskStatus } from '@/types'

/* ------------------------------------------------------------------ */
/* 附件（契约第 8 节）                                                   */
/* ------------------------------------------------------------------ */

export interface AttachmentDto {
  id: ID
  filename: string
  contentType?: string | null
  /** 字节数 */
  size: number
  /** 后端直接给出的下载地址，已含 /api 前缀 */
  url: string
  createdAt: string
}

export interface UploadAttachmentOptions {
  taskId?: ID
  projectId?: ID
}

export interface DownloadAttachmentOptions {
  /** 期望的落盘文件名，缺省取 AttachmentDto.filename */
  filename?: string
  /** 直接指定地址，缺省用 AttachmentDto.url，再缺省按 id 拼 */
  url?: string
}

/**
 * TaskDto 目前没有附件计数，看板卡片按需读取。
 * 后端补上 attachmentCount 后无需改组件，只补类型即可。
 */
export type TaskWithAttachmentCount = {
  attachmentCount?: number | null
}

/* ------------------------------------------------------------------ */
/* 甘特（GET /projects/{id}/gantt）                                      */
/* ------------------------------------------------------------------ */

export interface GanttTaskDto {
  id: ID
  taskKey: string
  title: string
  status: TaskStatus
  assigneeName?: string | null
  startDate?: string | null
  dueDate?: string | null
  /** 0-100 */
  progress: number
}

export interface GanttMilestoneDto {
  id: ID
  name: string
  dueDate?: string | null
  status: string
}

export interface GanttRes {
  tasks: GanttTaskDto[]
  milestones: GanttMilestoneDto[]
}

/* ------------------------------------------------------------------ */
/* 里程碑 / 迭代（契约第 4 节）                                          */
/* ------------------------------------------------------------------ */

export interface MilestoneDto {
  id: ID
  name: string
  description?: string | null
  dueDate?: string | null
  /** 后端为自由字符串（PLANNED / ACTIVE / DONE ...），以实际返回为准 */
  status: string
  taskCount: number
  doneCount: number
}

export interface SprintDto {
  id: ID
  name: string
  goal?: string | null
  startDate?: string | null
  endDate?: string | null
  /** 后端为自由字符串（PLANNED / ACTIVE / COMPLETED ...） */
  status: string
  taskCount: number
  doneCount: number
}

/* ------------------------------------------------------------------ */
/* 工时（契约第 5 节）                                                   */
/* ------------------------------------------------------------------ */

export interface WorklogDto {
  id: ID
  taskId: ID
  taskKey: string
  taskTitle: string
  userId: ID
  userName: string
  userColor?: string | null
  hours: number
  workDate: string
  note?: string | null
}

export interface CreateWorklogPayload {
  taskId: ID
  hours: number
  workDate?: string
  note?: string
}

export interface WorkloadDto {
  userId: ID
  userName: string
  userColor?: string | null
  hours: number
  estimateHours: number
}

export interface BurndownPoint {
  date: string
  remaining: number
  ideal: number
}

export interface BurndownRes {
  totalEstimate: number
  totalSpent: number
  points: BurndownPoint[]
}

/* ------------------------------------------------------------------ */
/* AI 拆解（契约第 6 节，仅入参校验用）                                   */
/* ------------------------------------------------------------------ */

export interface AiBreakdownSubtask {
  title: string
  estimateHours?: number | null
}

export interface AiBreakdownTask {
  title: string
  description?: string | null
  priority?: string | null
  estimateHours?: number | null
  subtasks?: AiBreakdownSubtask[]
}

export interface AiBreakdownRes {
  tasks: AiBreakdownTask[]
}

export interface AiBreakdownApplyRes {
  created: number
}
