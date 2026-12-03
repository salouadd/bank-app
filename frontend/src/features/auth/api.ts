import { apiClient } from '../../api/client'
import type { AuthResponse, LoginRequest, RegisterRequest, UserResponse } from './types'

export async function getCurrentUser(): Promise<UserResponse> {
  const response = await apiClient.get<UserResponse>('/api/users/me')
  return response.data
}

export async function loginRequest(credentials: LoginRequest): Promise<AuthResponse> {
  const response = await apiClient.post<AuthResponse>('/api/users/login', credentials)
  return response.data
}

export async function registerRequest(details: RegisterRequest): Promise<UserResponse> {
  const response = await apiClient.post<UserResponse>('/api/users/register', details)
  return response.data
}
