import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link, useParams } from 'react-router-dom'
import { ApiError, getErrorMessage } from '../../api/errors'
import { ErrorBanner } from '../../components/ErrorBanner'
import { formatDate, formatIban, formatMoney, maskIban } from '../../lib/format'
import { getCurrentUser } from '../auth/api'
import { getAccountBalance, getAccountTransactions, getDashboard, getMyAccounts } from './api'
import type { Account, Transaction, TransactionFilters } from './types'

const pageSize = 10

function AccountsLoading() {
  return <p className="text-sm text-slate-400">Chargement de vos comptes…</p>
}

export function AccountsPage() {
  const accountsQuery = useQuery({ queryKey: ['accounts'], queryFn: getMyAccounts })

  if (accountsQuery.isPending) return <AccountsLoading />
  if (accountsQuery.error) return <ErrorBanner error={accountsQuery.error} />
  if (accountsQuery.data.length === 0) {
    return (
      <section>
        <p className="text-sm font-medium text-cyan-200">Mes comptes</p>
        <h1 className="mt-2 text-3xl font-semibold tracking-tight">Vos comptes bancaires</h1>
        <p className="mt-8 rounded-2xl border border-white/10 bg-white/[0.03] p-6 text-slate-300">
          Votre compte bancaire est en cours d’ouverture par un conseiller.
        </p>
      </section>
    )
  }

  return (
    <section>
      <p className="text-sm font-medium text-cyan-200">Mes comptes</p>
      <h1 className="mt-2 text-3xl font-semibold tracking-tight">Vos comptes bancaires</h1>
      <div className="mt-8 grid gap-4 md:grid-cols-2">
        {accountsQuery.data.map((account) => (
          <AccountCard account={account} key={account.id} />
        ))}
      </div>
    </section>
  )
}

function AccountCard({ account }: { account: Account }) {
  const balanceQuery = useQuery({
    queryKey: ['account-balance', account.id],
    queryFn: () => getAccountBalance(account.id),
  })

  return (
    <Link
      className="rounded-2xl border border-white/10 bg-white/[0.03] p-6 transition hover:border-cyan-300/30 hover:bg-white/[0.05]"
      to={`/accounts/${encodeURIComponent(account.id)}`}
    >
      <div className="flex items-start justify-between gap-4">
        <div>
          <p className="text-sm text-slate-400">
            {account.accountType === 'CHECKING' ? 'Compte courant' : 'Compte épargne'}
          </p>
          <p className="mt-2 font-medium">{maskIban(account.accountNumber)}</p>
        </div>
        <span className="rounded-full border border-white/10 px-2.5 py-1 text-xs text-slate-300">
          {account.status}
        </span>
      </div>
      <p className="mt-7 text-xs text-slate-400">Solde disponible</p>
      <p className="mt-1 text-2xl font-semibold tracking-tight">
        {balanceQuery.data
          ? formatMoney(balanceQuery.data.balance, balanceQuery.data.currency)
          : balanceQuery.error
            ? 'Solde indisponible'
            : 'Chargement…'}
      </p>
    </Link>
  )
}

export function AccountDetailPage() {
  const { accountId } = useParams<{ accountId: string }>()
  const accountsQuery = useQuery({ queryKey: ['accounts'], queryFn: getMyAccounts })
  const balanceQuery = useQuery({
    queryKey: ['account-balance', accountId],
    queryFn: () => {
      if (!accountId) throw new Error('Identifiant de compte manquant.')
      return getAccountBalance(accountId)
    },
    enabled: Boolean(accountId),
  })
  const account = accountsQuery.data?.find((item) => item.id === accountId)

  if (!accountId || accountsQuery.isPending || balanceQuery.isPending) return <AccountsLoading />
  if (accountsQuery.error) return <ErrorBanner error={accountsQuery.error} />
  if (balanceQuery.error) return <ErrorBanner error={balanceQuery.error} />
  if (!account) {
    return (
      <section>
        <h1 className="text-3xl font-semibold">Compte introuvable</h1>
        <Link className="mt-5 inline-block text-cyan-200" to="/accounts">
          Retour à mes comptes
        </Link>
      </section>
    )
  }

  return (
    <section>
      <Link className="text-sm text-cyan-200 hover:text-cyan-100" to="/accounts">
        ← Mes comptes
      </Link>
      <div className="mt-5 rounded-2xl border border-white/10 bg-white/[0.03] p-6">
        <p className="text-sm text-slate-400">
          {account.accountType === 'CHECKING' ? 'Compte courant' : 'Compte épargne'}
        </p>
        <h1 className="mt-2 text-2xl font-semibold tracking-wide">
          {formatIban(account.accountNumber)}
        </h1>
        <p className="mt-6 text-sm text-slate-400">Solde actuel</p>
        <p className="mt-1 text-3xl font-semibold">
          {formatMoney(balanceQuery.data.balance, balanceQuery.data.currency)}
        </p>
      </div>
      <TransactionHistory accountId={accountId} currency={balanceQuery.data.currency} />
    </section>
  )
}

function TransactionHistory({
  accountId,
  currency,
}: {
  accountId: string
  currency: Account['currency']
}) {
  const [page, setPage] = useState(0)
  const [type, setType] = useState<Transaction['transactionType'] | ''>('')
  const [fromDate, setFromDate] = useState('')
  const [toDate, setToDate] = useState('')

  const filters: TransactionFilters = {
    page,
    size: pageSize,
    ...(type ? { type } : {}),
    ...(fromDate ? { from: new Date(`${fromDate}T00:00:00`).toISOString() } : {}),
    ...(toDate ? { to: new Date(`${toDate}T23:59:59.999`).toISOString() } : {}),
  }
  const transactionsQuery = useQuery({
    queryKey: ['transactions', accountId, filters],
    queryFn: () => getAccountTransactions(accountId, filters),
  })

  function updateFilter(update: () => void) {
    update()
    setPage(0)
  }

  return (
    <section className="mt-10">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <p className="text-sm font-medium text-cyan-200">Activité</p>
          <h2 className="mt-1 text-2xl font-semibold">Historique des opérations</h2>
        </div>
        <div className="flex flex-wrap gap-3">
          <label className="text-xs text-slate-400">
            Type
            <select
              className="mt-1 block rounded-lg border border-white/10 bg-slate-900 px-3 py-2 text-sm text-white"
              onChange={(event) =>
                updateFilter(() =>
                  setType(event.target.value as Transaction['transactionType'] | ''),
                )
              }
              value={type}
            >
              <option value="">Tous</option>
              <option value="DEPOSIT">Dépôt</option>
              <option value="WITHDRAWAL">Retrait</option>
              <option value="TRANSFER_DEBIT">Virement envoyé</option>
              <option value="TRANSFER_CREDIT">Virement reçu</option>
            </select>
          </label>
          <label className="text-xs text-slate-400">
            Du
            <input
              className="mt-1 block rounded-lg border border-white/10 bg-slate-900 px-3 py-2 text-sm text-white"
              onChange={(event) => updateFilter(() => setFromDate(event.target.value))}
              type="date"
              value={fromDate}
            />
          </label>
          <label className="text-xs text-slate-400">
            Au
            <input
              className="mt-1 block rounded-lg border border-white/10 bg-slate-900 px-3 py-2 text-sm text-white"
              onChange={(event) => updateFilter(() => setToDate(event.target.value))}
              type="date"
              value={toDate}
            />
          </label>
        </div>
      </div>

      {transactionsQuery.isPending && (
        <p className="mt-6 text-sm text-slate-400">Chargement de l’historique…</p>
      )}
      {transactionsQuery.error && (
        <div className="mt-6">
          <ErrorBanner error={transactionsQuery.error} />
        </div>
      )}
      {transactionsQuery.data && (
        <>
          {transactionsQuery.data.content.length === 0 ? (
            <p className="mt-6 rounded-xl border border-white/10 p-5 text-sm text-slate-400">
              Aucune opération pour les filtres sélectionnés.
            </p>
          ) : (
            <div className="mt-6 divide-y divide-white/10 rounded-2xl border border-white/10 bg-white/[0.02]">
              {transactionsQuery.data.content.map((transaction) => (
                <TransactionRow
                  currency={currency}
                  key={transaction.id}
                  transaction={transaction}
                />
              ))}
            </div>
          )}
          <div className="mt-5 flex items-center justify-between text-sm text-slate-400">
            <span>
              {transactionsQuery.data.totalElements} opération
              {transactionsQuery.data.totalElements === 1 ? '' : 's'}
            </span>
            <div className="flex items-center gap-3">
              <button
                className="rounded-lg border border-white/10 px-3 py-2 disabled:opacity-40"
                disabled={transactionsQuery.data.first}
                onClick={() => setPage((current) => Math.max(0, current - 1))}
                type="button"
              >
                Précédent
              </button>
              <span>
                Page {transactionsQuery.data.totalPages === 0 ? 0 : page + 1} /{' '}
                {transactionsQuery.data.totalPages}
              </span>
              <button
                className="rounded-lg border border-white/10 px-3 py-2 disabled:opacity-40"
                disabled={transactionsQuery.data.last}
                onClick={() => setPage((current) => current + 1)}
                type="button"
              >
                Suivant
              </button>
            </div>
          </div>
        </>
      )}
    </section>
  )
}

function TransactionRow({
  transaction,
  currency,
}: {
  transaction: Transaction
  currency: Account['currency']
}) {
  const isCredit =
    transaction.transactionType === 'DEPOSIT' || transaction.transactionType === 'TRANSFER_CREDIT'
  const description =
    transaction.description ||
    {
      DEPOSIT: 'Dépôt',
      WITHDRAWAL: 'Retrait',
      TRANSFER_DEBIT: 'Virement envoyé',
      TRANSFER_CREDIT: 'Virement reçu',
    }[transaction.transactionType]

  return (
    <div className="flex flex-wrap items-center justify-between gap-3 px-5 py-4">
      <div>
        <p className="font-medium">{description}</p>
        <p className="mt-1 text-xs text-slate-400">{formatDate(transaction.createdAt)}</p>
      </div>
      <p className={isCredit ? 'font-semibold text-emerald-300' : 'font-semibold text-rose-300'}>
        {isCredit ? '+' : '−'}
        {formatMoney(Math.abs(transaction.amount), currency)}
      </p>
    </div>
  )
}

export function DashboardPage() {
  const accountsQuery = useQuery({ queryKey: ['accounts'], queryFn: getMyAccounts })
  const currentUserQuery = useQuery({
    queryKey: ['current-user'],
    queryFn: getCurrentUser,
  })
  const account = accountsQuery.data?.[0]
  const dashboardQuery = useQuery({
    queryKey: ['dashboard', account?.id],
    queryFn: () => {
      if (!account) throw new Error('Aucun compte disponible pour le tableau de bord.')
      return getDashboard(account.id)
    },
    enabled: account !== undefined,
  })

  if (accountsQuery.isPending) return <AccountsLoading />
  if (accountsQuery.error) return <ErrorBanner error={accountsQuery.error} />
  if (!account) {
    return (
      <section>
        <p className="text-sm font-medium text-cyan-200">Votre espace bancaire</p>
        <h1 className="mt-2 text-3xl font-semibold tracking-tight">Bienvenue chez Tadbir</h1>
        <p className="mt-8 rounded-2xl border border-white/10 bg-white/[0.03] p-6 text-slate-300">
          Votre compte bancaire est en cours d’ouverture par un conseiller.
        </p>
      </section>
    )
  }

  const dashboard = dashboardQuery.data
  const currentUser = currentUserQuery.data
  const customerName = [currentUser?.firstName, currentUser?.lastName].filter(Boolean).join(' ')
  const accountLabel = maskIban(account.accountNumber)

  return (
    <section className="space-y-7">
      <div>
        <p className="text-sm font-medium text-indigo-700">Vue d’ensemble</p>
        <h1 className="mt-1 text-2xl font-semibold tracking-tight text-slate-950 sm:text-3xl">
          Bonjour{customerName ? ` ${customerName}` : ''}
        </h1>
        <p className="mt-1 text-sm text-slate-500">Voici le résumé de votre espace bancaire.</p>
      </div>
      {currentUserQuery.error && (
        <div>
          <ErrorBanner error={currentUserQuery.error} />
        </div>
      )}
      {dashboard?.degraded.length ? (
        <p className="rounded-lg border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-900">
          Certaines informations sont momentanément indisponibles : {dashboard.degraded.join(', ')}.
        </p>
      ) : null}
      {dashboardQuery.error && <ErrorBanner error={dashboardQuery.error} />}

      <div className="grid items-start gap-5 lg:grid-cols-[minmax(0,1.7fr)_minmax(17rem,0.8fr)]">
        <div className="space-y-5">
          <article className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm sm:p-6">
            <div className="flex flex-wrap items-start justify-between gap-4">
              <div>
                <p className="text-sm text-slate-500">Solde disponible</p>
                <p className="mt-2 text-3xl font-semibold tracking-tight text-slate-950 sm:text-4xl">
                  {dashboard?.balance
                    ? formatMoney(dashboard.balance.balance, dashboard.balance.currency)
                    : dashboardQuery.isPending
                      ? 'Chargement…'
                      : getPartUnavailable(dashboardQuery.error)}
                </p>
                <p className="mt-2 text-xs text-slate-500">
                  {account.accountType === 'CHECKING' ? 'Compte courant' : 'Compte épargne'} ·{' '}
                  {accountLabel}
                </p>
              </div>
              <span className="rounded-full bg-emerald-50 px-3 py-1 text-xs font-medium text-emerald-700">
                {account.status === 'ACTIVE' ? 'Actif' : account.status}
              </span>
            </div>
            <Link
              className="mt-5 inline-flex text-sm font-medium text-indigo-700 hover:text-indigo-900"
              to={`/accounts/${account.id}`}
            >
              Voir le compte et l’historique →
            </Link>
          </article>

          <section
            aria-labelledby="accounts-heading"
            className="rounded-xl border border-slate-200 bg-white shadow-sm"
          >
            <div className="flex items-center justify-between gap-3 border-b border-slate-100 px-5 py-4">
              <div>
                <h2 className="font-semibold text-slate-950" id="accounts-heading">
                  Mes comptes
                </h2>
                <p className="mt-0.5 text-xs text-slate-500">
                  {accountsQuery.data.length} compte(s)
                </p>
              </div>
              <Link
                className="text-sm font-medium text-indigo-700 hover:text-indigo-900"
                to="/accounts"
              >
                Tout voir
              </Link>
            </div>
            <div className="divide-y divide-slate-100">
              {accountsQuery.data.map((item) => (
                <Link
                  className="flex items-center justify-between gap-4 px-5 py-4 transition hover:bg-slate-50"
                  key={item.id}
                  to={`/accounts/${encodeURIComponent(item.id)}`}
                >
                  <div className="flex min-w-0 items-center gap-3">
                    <span className="grid size-9 shrink-0 place-items-center rounded-lg bg-indigo-50 text-indigo-700">
                      {item.accountType === 'CHECKING' ? '↔' : '◷'}
                    </span>
                    <div className="min-w-0">
                      <p className="truncate text-sm font-medium text-slate-900">
                        {item.accountType === 'CHECKING' ? 'Compte courant' : 'Compte épargne'}
                      </p>
                      <p className="mt-0.5 text-xs text-slate-500">
                        {maskIban(item.accountNumber)}
                      </p>
                    </div>
                  </div>
                  <p className="shrink-0 text-sm font-semibold tabular-nums text-slate-900">
                    {formatMoney(item.balance, item.currency)}
                  </p>
                </Link>
              ))}
            </div>
          </section>

          <section
            aria-labelledby="recent-activity"
            className="rounded-xl border border-slate-200 bg-white shadow-sm"
          >
            <div className="flex items-center justify-between gap-3 border-b border-slate-100 px-5 py-4">
              <h2 className="font-semibold text-slate-950" id="recent-activity">
                Dernières opérations
              </h2>
              <Link
                className="text-sm font-medium text-indigo-700 hover:text-indigo-900"
                to={`/accounts/${account.id}`}
              >
                Voir l’historique
              </Link>
            </div>
            {dashboardQuery.isPending && (
              <p className="px-5 py-6 text-sm text-slate-500">Chargement des opérations…</p>
            )}
            {dashboard?.transactions?.content.length ? (
              <div className="divide-y divide-slate-100">
                {dashboard.transactions.content.slice(0, 5).map((transaction) => (
                  <TransactionRow
                    currency={account.currency}
                    key={transaction.id}
                    transaction={transaction}
                  />
                ))}
              </div>
            ) : (
              !dashboardQuery.isPending &&
              !dashboardQuery.error && (
                <p className="px-5 py-6 text-sm text-slate-500">Aucune opération récente.</p>
              )
            )}
          </section>
        </div>

        <aside className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm">
          <h2 className="font-semibold text-slate-950">Raccourcis</h2>
          <p className="mt-1 text-sm text-slate-500">Accédez rapidement à vos services.</p>
          <div className="mt-4 space-y-2">
            <Link
              className="flex items-center justify-between rounded-lg bg-indigo-700 px-4 py-3 text-sm font-medium text-white transition hover:bg-indigo-800"
              to="/transfers/new"
            >
              Nouveau virement <span aria-hidden="true">→</span>
            </Link>
            <Link
              className="flex items-center justify-between rounded-lg border border-slate-200 px-4 py-3 text-sm font-medium text-slate-700 transition hover:bg-slate-50"
              to="/beneficiaries"
            >
              Gérer mes bénéficiaires <span aria-hidden="true">→</span>
            </Link>
            <Link
              className="flex items-center justify-between rounded-lg border border-slate-200 px-4 py-3 text-sm font-medium text-slate-700 transition hover:bg-slate-50"
              to="/kyc"
            >
              Mes documents KYC <span aria-hidden="true">→</span>
            </Link>
          </div>
          <div className="mt-5 rounded-lg bg-slate-50 p-3 text-xs leading-5 text-slate-500">
            Pour votre sécurité, vérifiez toujours le bénéficiaire avant de confirmer un virement.
          </div>
        </aside>
      </div>
    </section>
  )
}

function getPartUnavailable(error: unknown): string {
  if (error instanceof ApiError) return getErrorMessage(error)
  return 'Solde indisponible'
}
