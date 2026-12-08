import { Link, Navigate, NavLink, Outlet, Route, Routes } from 'react-router-dom'
import { MobileMenu } from './components/MobileMenu'
import { AdminRoute } from './auth/AdminRoute'
import { BrandLogo } from './components/BrandLogo'
import { SettingsLink } from './components/SettingsLink'
import { SettingsPage } from './features/settings/SettingsPage'
import { ThemeToggle } from './theme/ThemeToggle'
import { ClientRoute } from './auth/ClientRoute'
import { AuthProvider } from './auth/AuthContext'
import { useAuth } from './auth/useAuth'
import { ProtectedRoute } from './auth/ProtectedRoute'
import { AuthLayout } from './layouts/AuthLayout'
import { AdminLayout } from './layouts/AdminLayout'
import { ForbiddenPage, NotFoundPage } from './pages/Pages'
import { AccountDetailPage, AccountsPage, DashboardPage } from './features/accounts/AccountsPages'
import { LoginPage, RegisterPage } from './features/auth/AuthPages'
import {
  BeneficiariesPage,
  TransferDetailPage,
  TransferNewPage,
  TransfersPage,
} from './features/payments/PaymentsPages'
import { KycPage } from './features/kyc/KycPage'
import { getNotifications } from './features/notifications/api'
import { NotificationsPage } from './features/notifications/NotificationsPage'
import { useQuery } from '@tanstack/react-query'
import { CoachPage } from './features/coach/CoachPage'
import { AdminAccountsPage } from './features/admin/AdminAccountsPage'
import { AdminKycPage } from './features/admin/AdminKycPage'
import { AdminDashboardPage } from './features/admin/AdminDashboardPage'
import { AdminUsersPage } from './features/admin/AdminUsersPage'
import { AdminReleasesPage } from './features/admin/AdminReleasesPage'
import { MobileAppPage } from './features/releases/MobileAppPage'
import { LandingPage } from './pages/LandingPage'

function HomeRedirect() {
  const { isAuthenticated, user } = useAuth()
  if (!isAuthenticated) return <LandingPage />
  return <Navigate to={user?.role === 'ROLE_ADMIN' ? '/admin' : '/dashboard'} replace />
}

const CLIENT_NAV = [
  { to: '/dashboard', label: 'Tableau de bord', end: true },
  { to: '/accounts', label: 'Comptes', end: false },
  { to: '/transfers', label: 'Virements', end: false },
  { to: '/beneficiaries', label: 'Bénéficiaires', end: false },
  { to: '/coach', label: 'Coach financier', end: false },
  { to: '/app', label: 'Application', end: false },
]

const mobileNavClass = ({ isActive }: { isActive: boolean }) =>
  `flex min-h-12 items-center rounded-lg px-3 text-base transition ${
    isActive ? 'bg-indigo-50 font-medium text-indigo-700' : 'text-slate-700 hover:bg-slate-50'
  }`

function AppLayout() {
  const { user, logout, sessionWarning } = useAuth()
  const notificationsQuery = useQuery({
    queryKey: ['notifications', user?.userId],
    queryFn: () => {
      if (!user?.userId) throw new Error('Identifiant utilisateur manquant.')
      return getNotifications(user.userId)
    },
    enabled: Boolean(user?.userId),
  })

  function signOut() {
    logout()
  }

  const navClass = ({ isActive }: { isActive: boolean }) =>
    `whitespace-nowrap rounded-lg px-3 py-2 text-sm transition ${
      isActive ? 'bg-indigo-50 font-medium text-indigo-700' : 'text-slate-600 hover:bg-slate-50'
    }`

  return (
    <div className="min-h-screen bg-slate-100 text-slate-950">
      <header className="sticky top-0 z-20 border-b border-slate-200 bg-white">
        <div className="mx-auto flex max-w-7xl items-center justify-between gap-4 px-4 py-3 sm:px-6 lg:px-8">
          <Link
            aria-label="Tadbir, tableau de bord"
            className="inline-flex shrink-0 items-center"
            to="/dashboard"
          >
            <BrandLogo className="h-7 w-auto" />
          </Link>
          <nav aria-label="Navigation principale" className="hidden items-center gap-1 lg:flex">
            {CLIENT_NAV.map((item) => (
              <NavLink className={navClass} end={item.end} key={item.to} to={item.to}>
                {item.label}
              </NavLink>
            ))}
          </nav>
          <div className="flex shrink-0 items-center gap-1 sm:gap-2">
            <ThemeToggle />
            <SettingsLink to="/settings" />
            <Link
              aria-label={`Notifications${notificationsQuery.data ? ` (${notificationsQuery.data.length})` : ''}`}
              className="relative rounded-lg px-2 py-2 text-sm text-slate-600 transition hover:bg-slate-50"
              to="/notifications"
            >
              <span aria-hidden="true">♧</span>
              <span className="sr-only">Notifications</span>
              {notificationsQuery.data && notificationsQuery.data.length > 0 && (
                <span className="absolute -right-0.5 -top-0.5 grid min-h-4 min-w-4 place-items-center rounded-full bg-indigo-700 px-1 text-[10px] font-semibold text-white">
                  {notificationsQuery.data.length}
                </span>
              )}
            </Link>
            <span
              aria-label={user?.subject ?? 'Espace client'}
              className="hidden size-8 place-items-center rounded-full bg-indigo-50 text-xs font-semibold uppercase text-indigo-700 sm:grid"
              title={user?.subject ?? 'Espace client'}
            >
              {user?.subject?.slice(0, 2) ?? 'NB'}
            </span>
            <button
              className="rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-700 transition hover:bg-slate-50"
              onClick={signOut}
              type="button"
            >
              <span className="hidden sm:inline">Déconnexion</span>
              <span aria-hidden="true" className="sm:hidden">
                ↪
              </span>
            </button>
            <MobileMenu
              buttonClassName="text-slate-700 hover:bg-slate-50"
              hideFrom="lg:hidden"
              id="client-menu"
              panelClassName="border-b border-slate-200 bg-white px-4 pb-4 pt-2 shadow-lg sm:px-6"
            >
              <nav aria-label="Navigation principale, menu">
                <ul className="flex flex-col gap-1">
                  {CLIENT_NAV.map((item) => (
                    <li key={item.to}>
                      <NavLink className={mobileNavClass} end={item.end} to={item.to}>
                        {item.label}
                      </NavLink>
                    </li>
                  ))}
                </ul>
              </nav>
            </MobileMenu>
          </div>
        </div>
      </header>
      {sessionWarning && (
        <div
          className="border-b border-amber-200 bg-amber-50 px-5 py-3 text-center text-sm text-amber-900"
          role="status"
        >
          Votre session expire, reconnectez-vous.
        </div>
      )}
      <main className="mx-auto max-w-7xl px-4 py-6 pb-24 sm:px-6 sm:py-8 sm:pb-24 md:pb-10 lg:px-8">
        <Outlet />
      </main>
      <nav
        aria-label="Navigation mobile"
        className="fixed inset-x-0 bottom-0 z-20 grid grid-cols-5 border-t border-slate-200 bg-white px-1 pb-[env(safe-area-inset-bottom)] pt-1 md:hidden"
      >
        {[
          { to: '/dashboard', label: 'Accueil', icon: '⌂', end: true },
          { to: '/accounts', label: 'Comptes', icon: '▤', end: false },
          { to: '/transfers', label: 'Virements', icon: '⇄', end: false },
          { to: '/coach', label: 'Coach', icon: '◷', end: false },
          { to: '/notifications', label: 'Alertes', icon: '♧', end: false },
        ].map((item) => (
          <NavLink
            aria-label={item.label}
            className={({ isActive }) =>
              `flex min-w-0 flex-col items-center gap-0.5 rounded-md px-1 py-1 text-[10px] ${
                isActive ? 'font-semibold text-indigo-700' : 'text-slate-500'
              }`
            }
            end={item.end}
            key={item.to}
            to={item.to}
          >
            <span aria-hidden="true" className="text-lg leading-5">
              {item.icon}
            </span>
            {item.label}
          </NavLink>
        ))}
      </nav>
    </div>
  )
}

export default function App() {
  return (
    <AuthProvider>
      <Routes>
        <Route path="/" element={<HomeRedirect />} />
        <Route element={<AuthLayout />}>
          <Route path="/login" element={<LoginPage />} />
          <Route path="/register" element={<RegisterPage />} />
          <Route path="/forbidden" element={<ForbiddenPage />} />
        </Route>
        <Route element={<ProtectedRoute />}>
          <Route element={<ClientRoute />}>
            <Route element={<AppLayout />}>
              <Route path="/dashboard" element={<DashboardPage />} />
              <Route path="/accounts" element={<AccountsPage />} />
              <Route path="/accounts/:accountId" element={<AccountDetailPage />} />
              <Route path="/beneficiaries" element={<BeneficiariesPage />} />
              <Route path="/kyc" element={<KycPage />} />
              <Route path="/coach" element={<CoachPage />} />
              <Route path="/app" element={<MobileAppPage />} />
              <Route path="/notifications" element={<NotificationsPage />} />
              <Route path="/settings" element={<SettingsPage />} />
              <Route path="/transfers" element={<TransfersPage />} />
              <Route path="/transfers/new" element={<TransferNewPage />} />
              <Route path="/transfers/:transferId" element={<TransferDetailPage />} />
            </Route>
          </Route>
          <Route element={<AdminRoute />}>
            <Route element={<AdminLayout />}>
              <Route path="/admin" element={<AdminDashboardPage />} />
              <Route path="/admin/users" element={<AdminUsersPage />} />
              <Route path="/admin/accounts" element={<AdminAccountsPage />} />
              <Route path="/admin/kyc" element={<AdminKycPage />} />
              <Route path="/admin/releases" element={<AdminReleasesPage />} />
              <Route path="/admin/settings" element={<SettingsPage />} />
            </Route>
          </Route>
        </Route>
        <Route path="*" element={<NotFoundPage />} />
      </Routes>
    </AuthProvider>
  )
}
