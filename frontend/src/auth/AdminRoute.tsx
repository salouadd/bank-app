import { Navigate, Outlet } from 'react-router-dom'
import { useAuth } from './useAuth'

export function AdminRoute() {
  const { user } = useAuth()

  if (user?.role !== 'ROLE_ADMIN') {
    return <Navigate to="/forbidden" replace />
  }

  return <Outlet />
}
