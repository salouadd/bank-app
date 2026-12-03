import { apiClient } from '../../api/client'
import type { Notification } from './types'

export async function getNotifications(userId: string): Promise<Notification[]> {
  const response = await apiClient.get<Notification[]>(
    `/api/notifications/${encodeURIComponent(userId)}`,
  )
  return response.data
}
