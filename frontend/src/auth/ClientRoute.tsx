import { Navigate, Outlet, useLocation } from 'react-router-dom'
import { useAuth } from './useAuth'

// Pages accessibles avant la vérification d'identité (KYC) : envoyer ses pièces, ses réglages, ses messages
const allowedBeforeKyc = ['/kyc', '/settings', '/notifications', '/app']

// Pages de l'espace client : un compte admin n'y a pas accès et reste dans l'espace d'administration.
// Un client dont le KYC n'est pas validé (claim "status" du JWT différent de ACTIVE) est envoyé vers /kyc.
// Ce n'est qu'un confort : les services refusent eux-mêmes comptes et virements sans KYC validé.
export function ClientRoute() {
  const { user } = useAuth()
  const { pathname } = useLocation()

  if (user?.role === 'ROLE_ADMIN') {
    return <Navigate to="/admin" replace />
  }

  if (user && user.status !== 'ACTIVE' && !allowedBeforeKyc.some((path) => pathname.startsWith(path))) {
    return <Navigate to="/kyc" replace />
  }

  return <Outlet />
}
