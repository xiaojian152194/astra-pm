import http from './http'
import type { NotificationDto, PageResponse, UnreadCount } from '@/types'

/** 通知分页 */
export function listNotifications(page = 0, size = 20): Promise<PageResponse<NotificationDto>> {
  return http.get<PageResponse<NotificationDto>>('/notifications', { page, size })
}

/** 未读数量 */
export function unreadCount(): Promise<UnreadCount> {
  return http.get<UnreadCount>('/notifications/unread-count')
}

/** 全部标记已读 */
export function readAll(): Promise<{ updated: number }> {
  return http.post<{ updated: number }>('/notifications/read-all')
}

/** 单条标记已读 */
export function readOne(id: number): Promise<void> {
  return http.post<void>(`/notifications/${id}/read`)
}
