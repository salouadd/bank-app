import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it } from 'vitest'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { AdminRoute } from './AdminRoute'
import { ClientRoute } from './ClientRoute'
import { AuthProvider } from './AuthContext'
import { authStorageKey } from './storage'
import { ProtectedRoute } from './ProtectedRoute'

afterEach(() => {
  cleanup()
  sessionStorage.clear()
})

function renderGuardedRoutes(
  role?: 'ROLE_USER' | 'ROLE_ADMIN',
  initialPath = '/private',
  status = 'ACTIVE',
) {
  if (role) {
    const claims = btoa(
      JSON.stringify({ userId: 'user-id', role, status, exp: Math.floor(Date.now() / 1000) + 3600 }),
    )
    sessionStorage.setItem(authStorageKey, `header.${claims}.signature`)
  }
  const queryClient = new QueryClient()

  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={[initialPath]}>
        <AuthProvider>
          <Routes>
            <Route element={<ProtectedRoute />}>
              <Route element={<ClientRoute />}>
                <Route path="/private" element={<p>Zone protégée</p>} />
                <Route path="/kyc" element={<p>Page KYC</p>} />
              </Route>
              <Route element={<AdminRoute />}>
                <Route path="/admin" element={<p>Administration</p>} />
              </Route>
            </Route>
            <Route path="/login" element={<p>Connexion</p>} />
            <Route path="/forbidden" element={<p>Accès refusé</p>} />
          </Routes>
        </AuthProvider>
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

describe('route guards', () => {
  it('redirects guests to login', () => {
    renderGuardedRoutes()
    expect(screen.getByText('Connexion')).toBeTruthy()
  })

  it('allows authenticated users into protected pages', () => {
    renderGuardedRoutes('ROLE_USER')
    expect(screen.getByText('Zone protégée')).toBeTruthy()
  })

  it('denies non-admin users access to admin pages', () => {
    renderGuardedRoutes('ROLE_USER', '/admin')
    expect(screen.getByText('Accès refusé')).toBeTruthy()
  })

  it('allows admins to access admin pages', () => {
    renderGuardedRoutes('ROLE_ADMIN', '/admin')
    expect(screen.getByText('Administration')).toBeTruthy()
  })

  it('keeps admins out of client pages', () => {
    renderGuardedRoutes('ROLE_ADMIN', '/private')
    expect(screen.getByText('Administration')).toBeTruthy()
  })

  it('sends users whose KYC is pending to the KYC page', () => {
    renderGuardedRoutes('ROLE_USER', '/private', 'PENDING_KYC')
    expect(screen.getByText('Page KYC')).toBeTruthy()
  })

  it('lets users whose KYC is pending open the KYC page', () => {
    renderGuardedRoutes('ROLE_USER', '/kyc', 'PENDING_KYC')
    expect(screen.getByText('Page KYC')).toBeTruthy()
  })
})
