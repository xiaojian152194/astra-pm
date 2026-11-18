import http from './http'
import type {
  BurndownDto,
  WorkloadDto,
  WorkloadQuery,
  WorklogDto,
  WorklogPayload,
  WorklogQuery,
} from '@/types/plan'

/** 项目工时明细（默认由调用方传入 from/to） */
export function listWorklogs(projectId: number, query: WorklogQuery = {}): Promise<WorklogDto[]> {
  return http.get<WorklogDto[]>(`/projects/${projectId}/worklogs`, {
    from: query.from || undefined,
    to: query.to || undefined,
    userId: query.userId ?? undefined,
  })
}

/** 登记工时 */
export function createWorklog(payload: WorklogPayload): Promise<WorklogDto> {
  return http.post<WorklogDto>('/worklogs', payload)
}

/** 删除工时记录 */
export function deleteWorklog(id: number): Promise<void> {
  return http.delete<void>(`/worklogs/${id}`)
}

/** 成员工作量（实际工时 + 估算工时） */
export function fetchWorkload(projectId: number, query: WorkloadQuery = {}): Promise<WorkloadDto[]> {
  return http.get<WorkloadDto[]>(`/projects/${projectId}/workload`, {
    from: query.from || undefined,
    to: query.to || undefined,
  })
}

/** 燃尽图数据（remaining 实际剩余，ideal 理想剩余） */
export function fetchBurndown(projectId: number, query: WorkloadQuery = {}): Promise<BurndownDto> {
  return http.get<BurndownDto>(`/projects/${projectId}/burndown`, {
    from: query.from || undefined,
    to: query.to || undefined,
  })
}
