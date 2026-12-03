import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react'
import { useQueryClient } from '@tanstack/react-query'
import { useNavigate } from 'react-router-dom'
import { configureApiAuth } from '../api/client'
import { decodeJwt, isTokenExpired, type JwtClaims } from './jwt'
import { AuthContext, type AuthContextValue } from './context'
import { authStorageKey } from './storage'

function readStoredToken(): { token: string; user: JwtClaims } | null {
  const token = sessionStorage.getItem(authStorageKey)
  if (!token) return null

  const user = decodeJwt(token)
  if (!user || isTokenExpired(user)) {
    sessionStorage.removeItem(authStorageKey)
    return null
  }

  return { token, user }
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const [session, setSession] = useState(readStoredToken)
  const [sessionWarning, setSessionWarning] = useState(false)

  const logout = useCallback(
    (message?: string) => {
      sessionStorage.removeItem(authStorageKey)
      setSession(null)
      setSessionWarning(false)
      queryClient.clear()
      navigate('/login', { replace: true, state: message ? { message } : undefined })
    },
    [navigate, queryClient],
  )

  const login = useCallback((token: string) => {
    const user = decodeJwt(token)
    if (!user || isTokenExpired(user)) {
      throw new Error('Le serveur a retourné un jeton de session invalide.')
    }
    sessionStorage.setItem(authStorageKey, token)
    setSession({ token, user })
    setSessionWarning(false)
    return user
  }, [])

  useEffect(() => {
    configureApiAuth(
      () => session?.token ?? null,
      () => logout('Session expirée. Veuillez vous reconnecter.'),
    )
    return () =>
      configureApiAuth(
        () => null,
        () => undefined,
      )
  }, [logout, session?.token])

  useEffect(() => {
    if (!session) return

    const expiresAt = session.user.exp * 1000
    const remaining = expiresAt - Date.now()
    if (remaining <= 0) {
      logout('Session expirée. Veuillez vous reconnecter.')
      return
    }

    setSessionWarning(remaining <= 60_000)
    const warningTimer = window.setTimeout(
      () => setSessionWarning(true),
      Math.max(remaining - 60_000, 0),
    )
    const expiryTimer = window.setTimeout(
      () => logout('Session expirée. Veuillez vous reconnecter.'),
      remaining,
    )

    return () => {
      window.clearTimeout(warningTimer)
      window.clearTimeout(expiryTimer)
    }
  }, [logout, session])

  const value = useMemo<AuthContextValue>(
    () => ({
      token: session?.token ?? null,
      user: session?.user ?? null,
      isAuthenticated: session !== null,
      sessionWarning,
      login,
      logout: () => logout(),
    }),
    [login, logout, session, sessionWarning],
  )

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}
