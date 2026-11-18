import http from './http'
import type { DashboardOverview } from '@/types'

/** 工作台概览（需要 X-Workspace-Id） */
export function fetchOverview(): Promise<DashboardOverview> {
  return http.get<DashboardOverview>('/dashboard/overview')
}
