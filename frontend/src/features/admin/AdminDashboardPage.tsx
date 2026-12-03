import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { ErrorBanner } from '../../components/ErrorBanner'
import { getAllAccounts } from './accountsApi'
import { getPendingKycDocuments } from './kycApi'
import { getAllUsers } from './usersApi'

function StatCard({ label, value, to }: { label: string; value: number | string; to?: string }) {
  const content = (
    <>
      <p className="text-sm text-slate-400">{label}</p>
      <p className="mt-2 text-3xl font-semibold tabular-nums">{value}</p>
    </>
  )
  const className =
    'block rounded-2xl border border-white/10 bg-white/[0.03] p-6 transition hover:border-amber-300/30'
  return to ? (
    <Link className={className} to={to}>
      {content}
    </Link>
  ) : (
    <div className={className}>{content}</div>
  )
}

export function AdminDashboardPage() {
  const accountsQuery = useQuery({ queryKey: ['admin-accounts'], queryFn: getAllAccounts })
  const kycQuery = useQuery({ queryKey: ['admin-pending-kyc'], queryFn: getPendingKycDocuments })
  const usersQuery = useQuery({ queryKey: ['admin-users'], queryFn: getAllUsers })

  // Clients inscrits sans aucun compte bancaire : à ouvrir par un admin
  const customerIds = new Set((accountsQuery.data ?? []).map((a) => a.customerId))
  const clients = (usersQuery.data ?? []).filter((u) => u.role === 'ROLE_USER')
  const withoutAccount = clients.filter((u) => !customerIds.has(u.id)).length

  const accounts = accountsQuery.data ?? []
  const count = (status: string) => accounts.filter((a) => a.status === status).length
  const show = (n: number, pending: boolean) => (pending ? '…' : n)

  return (
    <section>
      <p className="text-sm font-medium text-amber-200">Administration</p>
      <h1 className="mt-2 text-3xl font-semibold tracking-tight">Tableau de bord</h1>
      <p className="mt-2 text-sm text-slate-400">Vue d’ensemble de la plateforme Tadbir.</p>

      {(accountsQuery.error || kycQuery.error || usersQuery.error) && (
        <div className="mt-6">
          <ErrorBanner error={accountsQuery.error ?? kycQuery.error ?? usersQuery.error} />
        </div>
      )}

      <div className="mt-8 grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
        <StatCard
          label="Clients inscrits"
          to="/admin/users"
          value={show(clients.length, usersQuery.isPending)}
        />
        <StatCard
          label="Clients sans compte bancaire"
          to="/admin/users"
          value={show(withoutAccount, usersQuery.isPending || accountsQuery.isPending)}
        />
        <StatCard
          label="Documents KYC en attente"
          to="/admin/kyc"
          value={show(kycQuery.data?.length ?? 0, kycQuery.isPending)}
        />
        <StatCard
          label="Comptes bancaires"
          to="/admin/accounts"
          value={show(accounts.length, accountsQuery.isPending)}
        />
        <StatCard label="Comptes actifs" value={show(count('ACTIVE'), accountsQuery.isPending)} />
        <StatCard
          label="Comptes bloqués / clôturés"
          value={accountsQuery.isPending ? '…' : `${count('BLOCKED')} / ${count('CLOSED')}`}
        />
      </div>

      <h2 className="mt-12 text-lg font-semibold">Actions rapides</h2>
      <div className="mt-4 grid gap-4 sm:grid-cols-2">
        <Link
          className="rounded-2xl border border-white/10 bg-white/[0.03] p-6 font-medium hover:border-amber-300/30"
          to="/admin/users"
        >
          Voir les clients et ouvrir un compte →
        </Link>
        <Link
          className="rounded-2xl border border-white/10 bg-white/[0.03] p-6 font-medium hover:border-amber-300/30"
          to="/admin/kyc"
        >
          Vérifier les documents KYC →
        </Link>
      </div>
    </section>
  )
}
