import { useMemo, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { ErrorBanner } from '../../components/ErrorBanner'
import { formatDate } from '../../lib/format'
import { getAllAccounts } from './accountsApi'
import { getAllUsers } from './usersApi'

const statusLabel: Record<string, { label: string; className: string }> = {
  ACTIVE: { label: 'Actif', className: 'bg-emerald-300/15 text-emerald-200' },
  PENDING_KYC: { label: 'KYC en attente', className: 'bg-amber-300/15 text-amber-100' },
  SUSPENDED: { label: 'Suspendu', className: 'bg-rose-300/15 text-rose-200' },
}

export function AdminUsersPage() {
  const usersQuery = useQuery({ queryKey: ['admin-users'], queryFn: getAllUsers })
  const accountsQuery = useQuery({ queryKey: ['admin-accounts'], queryFn: getAllAccounts })
  const [search, setSearch] = useState('')

  // Nombre de comptes bancaires par client (customerId = userId)
  const accountCount = useMemo(() => {
    const counts = new Map<string, number>()
    for (const account of accountsQuery.data ?? []) {
      counts.set(account.customerId, (counts.get(account.customerId) ?? 0) + 1)
    }
    return counts
  }, [accountsQuery.data])

  const term = search.trim().toLowerCase()
  const users = (usersQuery.data ?? []).filter(
    (user) =>
      user.role === 'ROLE_USER' &&
      (!term ||
        [user.email, user.firstName, user.lastName, user.id]
          .filter(Boolean)
          .some((value) => value!.toLowerCase().includes(term))),
  )

  return (
    <section>
      <p className="text-sm font-medium text-amber-200">Administration</p>
      <h1 className="mt-2 text-3xl font-semibold tracking-tight">Clients</h1>
      <p className="mt-2 text-sm text-slate-400">
        Tous les clients inscrits, du plus récent au plus ancien.
      </p>

      {(usersQuery.error || accountsQuery.error) && (
        <div className="mt-6">
          <ErrorBanner error={usersQuery.error ?? accountsQuery.error} />
        </div>
      )}

      <input
        aria-label="Rechercher un client"
        className="mt-6 w-full max-w-md rounded-xl border border-white/10 bg-slate-950/70 px-4 py-3 text-sm text-white outline-none placeholder:text-slate-500 focus:border-amber-300/70 focus:ring-2 focus:ring-amber-300/15"
        onChange={(event) => setSearch(event.target.value)}
        placeholder="Rechercher par nom, e-mail ou identifiant"
        value={search}
      />

      {usersQuery.isPending && <p className="mt-6 text-sm text-slate-400">Chargement…</p>}
      {usersQuery.data && users.length === 0 && (
        <p className="mt-6 rounded-xl border border-white/10 p-5 text-sm text-slate-400">
          Aucun client ne correspond.
        </p>
      )}

      {users.length > 0 && (
        <div className="mt-6 overflow-x-auto rounded-2xl border border-white/10">
          <table className="w-full text-left text-sm">
            <thead className="bg-white/[0.03] text-xs uppercase tracking-wider text-slate-400">
              <tr>
                <th className="px-5 py-3 font-medium">Client</th>
                <th className="px-5 py-3 font-medium">Statut</th>
                <th className="px-5 py-3 font-medium">Inscrit le</th>
                <th className="px-5 py-3 text-right font-medium">Comptes</th>
                <th className="px-5 py-3" />
              </tr>
            </thead>
            <tbody className="divide-y divide-white/5">
              {users.map((user) => {
                const status = statusLabel[user.status] ?? {
                  label: user.status,
                  className: 'bg-white/10 text-slate-300',
                }
                const count = accountCount.get(user.id) ?? 0
                return (
                  <tr className="align-middle" key={user.id}>
                    <td className="px-5 py-4">
                      <p className="font-medium">
                        {[user.firstName, user.lastName].filter(Boolean).join(' ') || '—'}
                      </p>
                      <p className="mt-0.5 text-xs text-slate-400">{user.email}</p>
                      <p className="mt-0.5 font-mono text-[11px] text-slate-500">{user.id}</p>
                    </td>
                    <td className="px-5 py-4">
                      <span
                        className={`rounded-full px-2.5 py-1 text-xs font-medium ${status.className}`}
                      >
                        {status.label}
                      </span>
                    </td>
                    <td className="px-5 py-4 text-slate-300">{formatDate(user.createdAt)}</td>
                    <td className="px-5 py-4 text-right tabular-nums">
                      {accountsQuery.isPending ? '…' : count}
                    </td>
                    <td className="px-5 py-4 text-right">
                      {user.status === 'ACTIVE' ? (
                        <Link
                          className="whitespace-nowrap rounded-lg bg-amber-300 px-3 py-2 text-xs font-semibold text-slate-950 hover:bg-amber-200"
                          to={`/admin/accounts?customerId=${encodeURIComponent(user.id)}`}
                        >
                          Ouvrir un compte
                        </Link>
                      ) : (
                        <span
                          className="whitespace-nowrap rounded-lg border border-white/10 px-3 py-2 text-xs text-slate-400"
                          title="Validez d’abord une pièce d’identité dans l’onglet KYC"
                        >
                          KYC à valider
                        </span>
                      )}
                    </td>
                  </tr>
                )
              })}
            </tbody>
          </table>
        </div>
      )}
    </section>
  )
}
