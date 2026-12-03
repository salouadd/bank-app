import { createContext } from 'react'
import type { JwtClaims } from './jwt'

export type AuthContextValue = {
  token: string | null
  user: JwtClaims | null
  isAuthenticated: boolean
  sessionWarning: boolean
  login: (token: string) => JwtClaims
  logout: (message?: string) => void
}

export const AuthContext = createContext<AuthContextValue | null>(null)
