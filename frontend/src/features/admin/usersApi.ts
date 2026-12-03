import { apiClient } from '../../api/client'
import type { UserResponse } from '../auth/types'

// Annuaire des utilisateurs, réservé ADMIN (gateway et identity-service), plus récents d'abord
export async function getAllUsers(): Promise<UserResponse[]> {
  const response = await apiClient.get<UserResponse[]>('/api/users/admin')
  return response.data
}
