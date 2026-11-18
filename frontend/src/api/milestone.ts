import http from './http'
import type { LabelDto } from '@/types'
import type {
  MilestoneDto,
  MilestonePayload,
  SprintDto,
  SprintPayload,
} from '@/types/plan'

/* ------------------------------------------------------------------ */
/* 里程碑 · /projects/{id}/milestones、/milestones/{id}                */
/* ------------------------------------------------------------------ */

/** 项目里程碑列表 */
export function listMilestones(projectId: number): Promise<MilestoneDto[]> {
  return http.get<MilestoneDto[]>(`/projects/${projectId}/milestones`)
}

/** 新建里程碑 */
export function createMilestone(
  projectId: number,
  payload: MilestonePayload,
): Promise<MilestoneDto> {
  return http.post<MilestoneDto>(`/projects/${projectId}/milestones`, payload)
}

/** 编辑里程碑（后端按 PUT 全量语义，未传字段保持原值） */
export function updateMilestone(
  id: number,
  payload: Partial<MilestonePayload>,
): Promise<MilestoneDto> {
  return http.put<MilestoneDto>(`/milestones/${id}`, payload)
}

/** 删除里程碑 */
export function deleteMilestone(id: number): Promise<void> {
  return http.delete<void>(`/milestones/${id}`)
}

/* ------------------------------------------------------------------ */
/* 迭代 · /projects/{id}/sprints、/sprints/{id}                        */
/* ------------------------------------------------------------------ */

/** 项目迭代列表 */
export function listSprints(projectId: number): Promise<SprintDto[]> {
  return http.get<SprintDto[]>(`/projects/${projectId}/sprints`)
}

/** 新建迭代 */
export function createSprint(projectId: number, payload: SprintPayload): Promise<SprintDto> {
  return http.post<SprintDto>(`/projects/${projectId}/sprints`, payload)
}

/** 编辑迭代 */
export function updateSprint(id: number, payload: Partial<SprintPayload>): Promise<SprintDto> {
  return http.put<SprintDto>(`/sprints/${id}`, payload)
}

/** 开始迭代（同项目其它 ACTIVE 迭代由后端置为 COMPLETED） */
export function startSprint(id: number): Promise<void> {
  return http.post<void>(`/sprints/${id}/start`)
}

/** 完成迭代 */
export function completeSprint(id: number): Promise<void> {
  return http.post<void>(`/sprints/${id}/complete`)
}

/* ------------------------------------------------------------------ */
/* 标签 · /labels（contract §4；api/task.ts 只读，故集中在这里）          */
/* ------------------------------------------------------------------ */

/** 标签列表（工作区级） */
export function listLabels(): Promise<LabelDto[]> {
  return http.get<LabelDto[]>('/labels')
}

/** 新建标签 */
export function createLabel(payload: { name: string; color: string }): Promise<LabelDto> {
  return http.post<LabelDto>('/labels', payload)
}

/** 删除标签 */
export function deleteLabel(id: number): Promise<void> {
  return http.delete<void>(`/labels/${id}`)
}
