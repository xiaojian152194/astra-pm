/**
 * 项目详情页「计划」相关面板（甘特 / 里程碑 / 迭代 / 工时 / 燃尽）专用类型。
 *
 * 约定：
 * - 全部字段与 `docs/api-contract.md` 第 4、5 节保持一致；
 * - 日期为 `YYYY-MM-DD`（后端 LocalDate），时间戳为 ISO-8601；
 * - 甘特视图模型（GanttBarView / GanttMilestoneView）只做前端展示用途，不参与请求。
 */

import type { ID, TaskDto } from '@/types'

/* ------------------------------------------------------------------ */
/* 里程碑（contract §4）                                               */
/* ------------------------------------------------------------------ */

export type MilestoneStatus = 'PLANNED' | 'AT_RISK' | 'DONE'

export interface MilestoneDto {
  id: ID
  name: string
  description?: string | null
  dueDate?: string | null
  status: MilestoneStatus
  /** 关联到该里程碑的任务数 */
  taskCount: number
  /** 其中已完成的任务数 */
  doneCount: number
}

/** POST /projects/{id}/milestones、PUT /milestones/{id} 的请求体 */
export interface MilestonePayload {
  name: string
  description?: string
  dueDate?: string
  status?: MilestoneStatus
}

/* ------------------------------------------------------------------ */
/* 迭代（contract §4）                                                 */
/* ------------------------------------------------------------------ */

export type SprintStatus = 'PLANNED' | 'ACTIVE' | 'COMPLETED'

export interface SprintDto {
  id: ID
  name: string
  goal?: string | null
  startDate?: string | null
  endDate?: string | null
  status: SprintStatus
  taskCount: number
  doneCount: number
}

/** POST /projects/{id}/sprints、PUT /sprints/{id} 的请求体 */
export interface SprintPayload {
  name: string
  goal?: string
  startDate?: string
  endDate?: string
}

/* ------------------------------------------------------------------ */
/* 工时 / 燃尽 / 成员工作量（contract §5）                              */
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

export interface WorklogQuery {
  from?: string
  to?: string
  userId?: ID
}

/** POST /worklogs 的请求体 */
export interface WorklogPayload {
  taskId: ID
  hours: number
  workDate: string
  note?: string
}

/** GET /projects/{id}/workload 的返回项 */
export interface WorkloadDto {
  userId: ID
  userName: string
  userColor?: string | null
  hours: number
  estimateHours: number
}

export interface WorkloadQuery {
  from?: string
  to?: string
}

export interface BurndownPoint {
  date: string
  /** 剩余工时（实际） */
  remaining: number
  /** 剩余工时（理想） */
  ideal: number
}

/** GET /projects/{id}/burndown 的返回体 */
export interface BurndownDto {
  totalEstimate: number
  totalSpent: number
  points: BurndownPoint[]
}

/* ------------------------------------------------------------------ */
/* 甘特图视图模型                                                       */
/* ------------------------------------------------------------------ */

/**
 * 甘特条：由 TaskDto 在客户端折算得到。
 * `startDate` / `endDate` 是**实际绘制**的起止日期：
 * - 缺 `startDate` 时用 `createdAt` 兜底（`inferredStart = true`）；
 * - 缺 `dueDate` 时退化为单日（`inferredEnd = true`）。
 */
export interface GanttBarView {
  task: TaskDto
  startDate: string
  endDate: string
  inferredStart: boolean
  inferredEnd: boolean
  /** 0-100；TaskDto 无 progress 字段，按任务状态推算（见 TaskGantt 说明） */
  progress: number
}

/** 甘特图里程碑泳道标记 */
export interface GanttMilestoneView {
  id: ID
  name: string
  dueDate: string
  status: MilestoneStatus
}

/* ------------------------------------------------------------------ */
/* 项目成员（设置面板使用，接口见 contract §2）                          */
/* ------------------------------------------------------------------ */

export type ProjectMemberRole = 'LEAD' | 'MEMBER' | 'VIEWER'

export interface ProjectMemberPayload {
  userId: ID
  role: ProjectMemberRole
}
