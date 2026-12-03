import { Navigate, Outlet } from 'react-router-dom'
import { useAuth } from './useAuth'

// Pages de l'espace client : un compte admin n'y a pas accès et reste dans l'espace d'administration
export function ClientRoute() {
  const { user } = useAuth()

  if (user?.role === 'ROLE_ADMIN') {
    return <Navigate to="/admin" replace />
  }

  return <Outlet />
}
