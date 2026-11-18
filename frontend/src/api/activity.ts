import http from './http'
import type { ActivityDto, ActivityQuery, PageResponse } from '@/types'

/** 活动流（可按项目过滤） */
export function listActivities(query: ActivityQuery = {}): Promise<PageResponse<ActivityDto>> {
  return http.get<PageResponse<ActivityDto>>('/activities', {
    page: query.page ?? 0,
    size: query.size ?? 20,
    projectId: query.projectId ?? undefined,
  })
}
