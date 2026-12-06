import { Link, NavLink, Outlet } from 'react-router-dom'
import { useAuth } from '../auth/useAuth'
import { BrandLogo } from '../components/BrandLogo'
import { SettingsLink } from '../components/SettingsLink'
import { ThemeToggle } from '../theme/ThemeToggle'

const navItems = [
  { to: '/admin', label: 'Tableau de bord', end: true },
  { to: '/admin/users', label: 'Clients', end: false },
  { to: '/admin/accounts', label: 'Comptes bancaires', end: false },
  { to: '/admin/kyc', label: 'Vérification KYC', end: false },
  { to: '/admin/releases', label: 'Application mobile', end: false },
]

const navClass = ({ isActive }: { isActive: boolean }) =>
  `block rounded-lg px-3 py-2.5 text-sm transition ${
    isActive
      ? 'bg-indigo-50 font-medium text-indigo-700'
      : 'text-slate-600 hover:bg-slate-100 hover:text-slate-950'
  }`

export function AdminLayout() {
  const { user, logout, sessionWarning } = useAuth()

  return (
    <div className="min-h-screen bg-slate-100 text-slate-900">
      <header className="border-b border-slate-200 bg-white">
        <div className="mx-auto flex max-w-7xl flex-wrap items-center justify-between gap-4 px-5 py-4 lg:px-8">
          <Link
            aria-label="Tadbir, administration"
            className="flex shrink-0 items-center gap-3"
            to="/admin"
          >
            <BrandLogo className="h-7 w-auto" />
            <span className="border-l border-slate-200 pl-3 text-xs font-semibold uppercase tracking-wider text-slate-500">
              Admin
            </span>
          </Link>
          <nav aria-label="Administration" className="flex flex-1 gap-1 overflow-x-auto sm:px-4">
            {navItems.map((item) => (
              <NavLink className={navClass} end={item.end} key={item.to} to={item.to}>
                {item.label}
              </NavLink>
            ))}
          </nav>
          <div className="flex items-center gap-2">
            <ThemeToggle />
            <SettingsLink to="/admin/settings" />
            <span className="hidden px-2 text-sm text-slate-500 sm:inline">{user?.subject}</span>
            <button
              className="rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-700 transition hover:bg-slate-50"
              onClick={() => logout()}
              type="button"
            >
              Déconnexion
            </button>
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
      <main className="mx-auto w-full max-w-7xl px-5 py-8 lg:px-8 lg:py-10">
        <Outlet />
      </main>
    </div>
  )
}
