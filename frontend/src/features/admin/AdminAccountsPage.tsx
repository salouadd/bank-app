import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useSearchParams } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ApiError } from '../../api/errors'
import { ErrorBanner } from '../../components/ErrorBanner'
import { formatMoney, maskIban } from '../../lib/format'
import type { Account } from '../accounts/types'
import { generateFrenchIban, isValidIban } from '../payments/iban'
import {
  createAccount,
  createAccountMovement,
  getAllAccounts,
  updateAccountStatus,
} from './accountsApi'
import { newUuid } from '../../lib/uuid'

const fieldClass =
  'w-full rounded-xl border border-white/10 bg-slate-950/70 px-4 py-3 text-sm text-white outline-none focus:border-cyan-300/70 focus:ring-2 focus:ring-cyan-300/15'
const buttonClass =
  'rounded-xl bg-cyan-300 px-4 py-2.5 text-sm font-semibold text-slate-950 hover:bg-cyan-200 disabled:opacity-60'

export function AdminAccountsPage() {
  const queryClient = useQueryClient()
  const accountsQuery = useQuery({ queryKey: ['admin-accounts'], queryFn: getAllAccounts })
  const [accountNumber, setAccountNumber] = useState('')
  // Arrivée depuis la page Clients : l'identifiant du client est pré-rempli
  const [searchParams] = useSearchParams()
  const prefilledCustomerId = searchParams.get('customerId') ?? ''
  const [customerId, setCustomerId] = useState(prefilledCustomerId)
  const formRef = useRef<HTMLFormElement>(null)
  useEffect(() => {
    if (prefilledCustomerId) formRef.current?.scrollIntoView({ behavior: 'smooth' })
  }, [prefilledCustomerId])
  const [accountType, setAccountType] = useState<Account['accountType']>('CHECKING')
  const [currency, setCurrency] = useState<Account['currency']>('EUR')
  const [formError, setFormError] = useState<string>()
  const createMutation = useMutation({
    mutationFn: createAccount,
    onSuccess: async () => {
      setAccountNumber('')
      setCustomerId('')
      await queryClient.invalidateQueries({ queryKey: ['admin-accounts'] })
    },
  })

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const number = accountNumber.trim().toUpperCase().replace(/\s/g, '')
    if (
      !number ||
      !isValidIban(number) ||
      !/^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/i.test(customerId)
    ) {
      setFormError(
        'Saisissez un IBAN valide (ou cliquez sur « Générer ») et un customerId UUID valide.',
      )
      return
    }
    setFormError(undefined)
    createMutation.mutate({ accountNumber: number, customerId, accountType, currency })
  }

  return (
    <section>
      <p className="text-sm font-medium text-amber-200">Administration</p>
      <h1 className="mt-2 text-3xl font-semibold tracking-tight">Gestion des comptes</h1>
      {accountsQuery.error && (
        <div className="mt-6">
          <ErrorBanner error={accountsQuery.error} />
        </div>
      )}
      {accountsQuery.isPending && <p className="mt-6 text-sm text-slate-400">Chargement…</p>}
      {accountsQuery.data && (
        <div className="mt-6 space-y-3">
          {accountsQuery.data.map((account) => (
            <AdminAccountCard account={account} key={account.id} />
          ))}
        </div>
      )}
      <form
        ref={formRef}
        className="mt-8 grid gap-4 rounded-2xl border border-white/10 bg-white/[0.03] p-6 md:grid-cols-2"
        onSubmit={submit}
      >
        <div className="md:col-span-2">
          <h2 className="text-lg font-semibold">Créer un compte bancaire</h2>
          <p className="mt-1 text-sm text-slate-400">
            Le customerId correspond au userId UUID du client.
          </p>
        </div>
        {formError && (
          <p className="text-sm text-rose-300 md:col-span-2" role="alert">
            {formError}
          </p>
        )}
        {createMutation.error && (
          <div className="md:col-span-2">
            <ErrorBanner error={createMutation.error} />
          </div>
        )}
        <label className="text-sm text-slate-300">
          Numéro de compte (IBAN)
          <div className="mt-2 flex gap-2">
            <input
              className={fieldClass}
              maxLength={34}
              onChange={(event) => setAccountNumber(event.target.value)}
              placeholder="FR76 …"
              value={accountNumber}
            />
            <button
              className="shrink-0 rounded-xl border border-white/10 px-4 text-sm text-slate-200 hover:bg-white/5"
              onClick={() => setAccountNumber(generateFrenchIban())}
              type="button"
            >
              Générer
            </button>
          </div>
        </label>
        <label className="text-sm text-slate-300">
          customerId (UUID)
          <input
            className={`${fieldClass} mt-2`}
            onChange={(event) => setCustomerId(event.target.value)}
            value={customerId}
          />
        </label>
        <label className="text-sm text-slate-300">
          Type de compte
          <select
            className={`${fieldClass} mt-2`}
            onChange={(event) => setAccountType(event.target.value as Account['accountType'])}
            value={accountType}
          >
            <option value="CHECKING">Compte courant</option>
            <option value="SAVINGS">Épargne</option>
          </select>
        </label>
        <label className="text-sm text-slate-300">
          Devise
          <select
            className={`${fieldClass} mt-2`}
            onChange={(event) => setCurrency(event.target.value as Account['currency'])}
            value={currency}
          >
            <option value="MAD">MAD</option>
            <option value="EUR">EUR</option>
            <option value="USD">USD</option>
          </select>
        </label>
        <div className="md:col-span-2">
          <button className={buttonClass} disabled={createMutation.isPending} type="submit">
            {createMutation.isPending ? 'Création…' : 'Créer le compte'}
          </button>
        </div>
      </form>
    </section>
  )
}

const statusInfo: Record<Account['status'], { label: string; hint: string; className: string }> = {
  ACTIVE: {
    label: 'Actif',
    hint: 'Le client peut consulter le compte et faire des opérations.',
    className: 'bg-emerald-400/15 text-emerald-200',
  },
  BLOCKED: {
    label: 'Bloqué',
    hint: 'Le client voit encore le compte, mais aucun argent ne peut entrer ni sortir (virements, dépôts, retraits refusés).',
    className: 'bg-amber-400/15 text-amber-200',
  },
  CLOSED: {
    label: 'Clôturé',
    hint: 'Compte fermé définitivement : aucune opération ni changement de statut possible.',
    className: 'bg-rose-400/15 text-rose-200',
  },
}

/** Explique le refus du serveur au lieu du message générique « conflit ». */
function statusErrorMessage(error: unknown, target: Account['status'], account: Account) {
  if (!(error instanceof ApiError) || error.status !== 409) return undefined
  if (account.status === 'CLOSED') return 'Ce compte est déjà clôturé : son statut ne peut plus changer.'
  if (target === 'CLOSED' && account.balance !== 0)
    return `Clôture refusée : le solde doit être à 0 (il est de ${formatMoney(account.balance, account.currency)}). Le compte reste « ${statusInfo[account.status].label} ». Pour couper l'accès à l'argent tout de suite, choisissez BLOCKED, ou videz d'abord le compte.`
  return undefined
}

export function AdminAccountCard({ account }: { account: Account }) {
  const queryClient = useQueryClient()
  const [status, setStatus] = useState<Account['status']>(account.status)
  const [action, setAction] = useState<'deposit' | 'withdraw'>('deposit')
  const [amount, setAmount] = useState('')
  const [description, setDescription] = useState('')
  const [pendingMovement, setPendingMovement] = useState<{
    action: 'deposit' | 'withdraw'
    amount: number
    description: string
    key: string
  } | null>(null)
  const [formError, setFormError] = useState<string>()
  const [statusTarget, setStatusTarget] = useState<Account['status']>(account.status)
  const statusMutation = useMutation({
    mutationFn: (target: Account['status']) => updateAccountStatus(account.id, target),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['admin-accounts'] }),
    // Refus : la liste revient au vrai statut, pour ne jamais afficher un statut qui n'a pas été appliqué
    onError: () => setStatus(account.status),
  })
  useEffect(() => {
    setStatus(account.status)
  }, [account.status])
  const closed = account.status === 'CLOSED'
  const info = statusInfo[account.status]
  const statusError = statusErrorMessage(statusMutation.error, statusTarget, account)
  const movementMutation = useMutation({
    mutationFn: (movement: NonNullable<typeof pendingMovement>) =>
      createAccountMovement(
        account.id,
        movement.action,
        { amount: movement.amount, description: movement.description },
        movement.key,
      ),
    onSuccess: async () => {
      setPendingMovement(null)
      setAmount('')
      setDescription('')
      await queryClient.invalidateQueries({ queryKey: ['admin-accounts'] })
    },
  })

  function submitMovement(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (
      !/^\d+(?:[.,]\d{1,2})?$/.test(amount) ||
      Number(amount.replace(',', '.')) <= 0 ||
      !description.trim() ||
      description.length > 255
    ) {
      setFormError(
        'Saisissez un montant positif (2 décimales max) et une description (255 caractères max).',
      )
      return
    }
    setFormError(undefined)
    const movement = {
      action,
      amount: Number(amount.replace(',', '.')),
      description: description.trim(),
      key: newUuid(),
    }
    setPendingMovement(movement)
    movementMutation.mutate(movement)
  }

  const retryable =
    movementMutation.error instanceof ApiError &&
    (movementMutation.error.status === 503 || movementMutation.error.status === 0)

  return (
    <article className="rounded-2xl border border-white/10 bg-white/[0.03] p-5">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <p className="font-medium">{maskIban(account.accountNumber)}</p>
          <p className="mt-1 text-xs text-slate-400">
            {account.id} · client {account.customerId}
          </p>
          <p className="mt-2 text-sm text-slate-300">
            {formatMoney(account.balance, account.currency)} · {account.accountType}
          </p>
          <p className="mt-2 flex flex-wrap items-center gap-2 text-xs text-slate-400">
            <span
              className={`rounded-full px-2.5 py-0.5 text-xs font-medium ${info.className}`}
              data-testid="statut-actuel"
            >
              Statut actuel : {info.label}
            </span>
            <span>{info.hint}</span>
          </p>
        </div>
        <div className="flex items-center gap-2">
          <select
            aria-label={`Statut ${maskIban(account.accountNumber)}`}
            className="rounded-lg border border-white/10 bg-slate-900 px-3 py-2 text-sm"
            disabled={closed}
            onChange={(event) => setStatus(event.target.value as Account['status'])}
            value={status}
          >
            <option value="ACTIVE">ACTIVE</option>
            <option value="BLOCKED">BLOCKED</option>
            <option disabled={account.balance !== 0 && !closed} value="CLOSED">
              {account.balance !== 0 && !closed ? 'CLOSED (solde ≠ 0)' : 'CLOSED'}
            </option>
          </select>
          <button
            className={buttonClass}
            disabled={closed || statusMutation.isPending || status === account.status}
            onClick={() => {
              setStatusTarget(status)
              statusMutation.mutate(status)
            }}
            type="button"
          >
            Mettre à jour
          </button>
        </div>
      </div>
      {statusMutation.error &&
        (statusError ? (
          <p
            className="mt-3 rounded-xl border border-rose-300/20 bg-rose-400/10 px-4 py-3 text-sm text-rose-100"
            role="alert"
          >
            {statusError}
          </p>
        ) : (
          <div className="mt-3">
            <ErrorBanner error={statusMutation.error} />
          </div>
        ))}
      {movementMutation.error && (
        <div className="mt-3">
          <ErrorBanner error={movementMutation.error} />
        </div>
      )}
      {formError && (
        <p className="mt-3 text-sm text-rose-300" role="alert">
          {formError}
        </p>
      )}
      {account.status !== 'ACTIVE' && (
        <p className="mt-4 text-xs text-slate-400">
          Dépôts et retraits impossibles tant que le compte n'est pas actif.
        </p>
      )}
      <form
        className="mt-5 grid gap-3 md:grid-cols-[10rem_1fr_1.5fr_auto]"
        hidden={account.status !== 'ACTIVE'}
        onSubmit={submitMovement}
      >
        <select
          className={fieldClass}
          onChange={(event) => setAction(event.target.value as 'deposit' | 'withdraw')}
          value={action}
        >
          <option value="deposit">Dépôt</option>
          <option value="withdraw">Retrait</option>
        </select>
        <input
          className={fieldClass}
          inputMode="decimal"
          onChange={(event) => setAmount(event.target.value)}
          placeholder="Montant"
          value={amount}
        />
        <input
          className={fieldClass}
          maxLength={255}
          onChange={(event) => setDescription(event.target.value)}
          placeholder="Description"
          value={description}
        />
        <button className={buttonClass} disabled={movementMutation.isPending} type="submit">
          {movementMutation.isPending ? 'Envoi…' : 'Exécuter'}
        </button>
      </form>
      {retryable && pendingMovement && (
        <button
          className={`${buttonClass} mt-3`}
          disabled={movementMutation.isPending}
          onClick={() => movementMutation.mutate(pendingMovement)}
          type="button"
        >
          Réessayer avec la même clé
        </button>
      )}
    </article>
  )
}
