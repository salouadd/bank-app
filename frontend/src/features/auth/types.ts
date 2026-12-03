export type LoginRequest = {
  email: string
  password: string
}

export type RegisterRequest = {
  email: string
  password: string
  firstName: string
  lastName: string
  dateOfBirth?: string
  address?: string
  phoneNumber?: string
}

export type AuthResponse = {
  accessToken: string
  tokenType: string
  expiresIn: number
}

export type UserResponse = {
  id: string
  email: string
  role: 'ROLE_USER' | 'ROLE_ADMIN'
  status: string
  firstName: string | null
  lastName: string | null
  createdAt: string
}
