import { useState } from 'react'
import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useForm } from 'react-hook-form'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { ApiError } from '../../api/errors'
import { ErrorBanner } from '../../components/ErrorBanner'
import { FormField } from '../../components/FormField'
import { getMyAccounts } from '../accounts/api'
import type { Account } from '../accounts/types'
import { formatDate, formatIban, formatMoney, maskIban } from '../../lib/format'
import {
  createBeneficiary,
  createTransfer,
  getBeneficiaries,
  getTransfer,
  getTransfers,
} from './api'
import { normalizeIban } from './iban'
import type { Beneficiary, Transfer } from './types'
import {
  beneficiarySchema,
  transferSchema,
  type BeneficiaryFormValues,
  type TransferFormOutput,
  type TransferFormValues,
} from './validation'
import { newUuid } from '../../lib/uuid'

const fieldClass =
  'w-full rounded-xl border border-white/10 bg-slate-950/70 px-4 py-3 text-sm text-white outline-none transition placeholder:text-slate-500 focus:border-cyan-300/70 focus:ring-2 focus:ring-cyan-300/15'
const buttonClass =
  'inline-flex items-center justify-center rounded-xl bg-cyan-300 px-5 py-3 text-sm font-semibold text-slate-950 transition hover:bg-cyan-200 disabled:cursor-not-allowed disabled:opacity-60'

export function BeneficiariesPage() {
  const queryClient = useQueryClient()
  const beneficiariesQuery = useQuery({
    queryKey: ['beneficiaries'],
    queryFn: getBeneficiaries,
  })
  const [success, setSuccess] = useState(false)
  const form = useForm<BeneficiaryFormValues>({
    resolver: zodResolver(beneficiarySchema),
    defaultValues: { name: '', iban: '', bic: '' },
  })
  const ibanField = form.register('iban')
  const mutation = useMutation({
    mutationFn: createBeneficiary,
    onSuccess: async () => {
      setSuccess(true)
      form.reset()
      await queryClient.invalidateQueries({ queryKey: ['beneficiaries'] })
    },
    onError: (error) => {
      if (error instanceof ApiError && error.fields) {
        for (const [field, message] of Object.entries(error.fields)) {
          if (field === 'name' || field === 'iban' || field === 'bic') {
            form.setError(field, { message })
          }
        }
      }
    },
  })

  function submit(values: BeneficiaryFormValues) {
    setSuccess(false)
    mutation.mutate({
      name: values.name.trim(),
      iban: normalizeIban(values.iban),
      bic: values.bic?.trim() || undefined,
    })
  }

  return (
    <section>
      <p className="text-sm font-medium text-cyan-200">Virements</p>
      <h1 className="mt-2 text-3xl font-semibold tracking-tight">Mes bénéficiaires</h1>
      <div className="mt-8 grid gap-8 lg:grid-cols-[1fr_0.85fr]">
        <div>
          {beneficiariesQuery.isPending && (
            <p className="text-sm text-slate-400">Chargement des bénéficiaires…</p>
          )}
          {beneficiariesQuery.error && <ErrorBanner error={beneficiariesQuery.error} />}
          {beneficiariesQuery.data?.length === 0 && (
            <p className="rounded-xl border border-white/10 p-5 text-sm text-slate-400">
              Aucun bénéficiaire enregistré.
            </p>
          )}
          <div className="space-y-3">
            {beneficiariesQuery.data?.map((beneficiary) => (
              <BeneficiaryCard beneficiary={beneficiary} key={beneficiary.id} />
            ))}
          </div>
          <Link className="mt-6 inline-flex text-sm font-medium text-cyan-200" to="/transfers/new">
            Effectuer un virement →
          </Link>
        </div>

        <form
          className="space-y-5 rounded-2xl border border-white/10 bg-white/[0.03] p-6"
          onSubmit={form.handleSubmit(submit)}
        >
          <div>
            <h2 className="text-lg font-semibold">Ajouter un bénéficiaire</h2>
            <p className="mt-1 text-sm text-slate-400">
              L’IBAN est normalisé avant son enregistrement.
            </p>
          </div>
          {mutation.error && <ErrorBanner error={mutation.error} />}
          {success && (
            <p
              className="rounded-xl bg-emerald-300/10 px-4 py-3 text-sm text-emerald-100"
              role="status"
            >
              Bénéficiaire ajouté.
            </p>
          )}
          <FormField error={form.formState.errors.name?.message} id="name" label="Nom">
            <input className={fieldClass} id="name" maxLength={100} {...form.register('name')} />
          </FormField>
          <FormField error={form.formState.errors.iban?.message} id="iban" label="IBAN">
            <input
              autoComplete="off"
              className={fieldClass}
              id="iban"
              maxLength={42}
              placeholder="FR76 3000 6000 0112 3456 7890 189"
              {...ibanField}
              onChange={(event) => {
                setSuccess(false)
                void ibanField.onChange(event)
              }}
            />
          </FormField>
          <FormField error={form.formState.errors.bic?.message} id="bic" label="BIC (facultatif)">
            <input className={fieldClass} id="bic" maxLength={11} {...form.register('bic')} />
          </FormField>
          <button className={buttonClass} disabled={mutation.isPending} type="submit">
            {mutation.isPending ? 'Enregistrement…' : 'Ajouter le bénéficiaire'}
          </button>
        </form>
      </div>
    </section>
  )
}

function BeneficiaryCard({ beneficiary }: { beneficiary: Beneficiary }) {
  return (
    <article className="rounded-xl border border-white/10 bg-white/[0.03] p-5">
      <p className="font-medium">{beneficiary.name}</p>
      <p className="mt-2 text-sm text-slate-300">{maskIban(beneficiary.iban)}</p>
      {beneficiary.bic && <p className="mt-1 text-xs text-slate-500">BIC : {beneficiary.bic}</p>}
    </article>
  )
}

export function TransferNewPage() {
  const [confirmation, setConfirmation] = useState<TransferFormOutput | null>(null)
  const accountsQuery = useQuery({ queryKey: ['accounts'], queryFn: getMyAccounts })
  const beneficiariesQuery = useQuery({ queryKey: ['beneficiaries'], queryFn: getBeneficiaries })
  const form = useForm<TransferFormValues, unknown, TransferFormOutput>({
    resolver: zodResolver(transferSchema),
    defaultValues: {
      type: 'INTERNAL',
      sourceIban: '',
      destinationIban: '',
      beneficiaryId: '',
      amount: '',
      reference: '',
    },
  })
  const transferType = form.watch('type')
  const sourceIban = form.watch('sourceIban')
  const amountValue = form.watch('amount')
  const beneficiaryId = form.watch('beneficiaryId')
  const destinationIbanField = form.register('destinationIban')

  if (accountsQuery.isPending || beneficiariesQuery.isPending) {
    return <p className="text-sm text-slate-400">Chargement des comptes et bénéficiaires…</p>
  }
  if (accountsQuery.error) return <ErrorBanner error={accountsQuery.error} />
  if (beneficiariesQuery.error) return <ErrorBanner error={beneficiariesQuery.error} />

  const activeAccounts = accountsQuery.data.filter((account) => account.status === 'ACTIVE')
  const selectedAccount = activeAccounts.find((account) => account.accountNumber === sourceIban)
  const selectedBeneficiary = beneficiariesQuery.data.find(
    (beneficiary) => beneficiary.id === beneficiaryId,
  )
  const previewAmount = Number(amountValue.replace(',', '.'))
  const previewDestination =
    transferType === 'INTERNAL' ? form.watch('destinationIban') : selectedBeneficiary?.iban

  return (
    <section className="mx-auto max-w-5xl">
      <Link className="text-sm text-cyan-200 hover:text-cyan-100" to="/transfers">
        ← Mes virements
      </Link>
      <p className="mt-5 text-sm font-medium text-cyan-200">Paiements</p>
      <h1 className="mt-1 text-2xl font-semibold tracking-tight text-slate-950 sm:text-3xl">
        {confirmation ? 'Confirmer le virement' : 'Nouveau virement'}
      </h1>

      {confirmation ? (
        <TransferConfirmation
          accounts={activeAccounts}
          beneficiaries={beneficiariesQuery.data}
          onCancel={() => setConfirmation(null)}
          transfer={confirmation}
        />
      ) : (
        <div className="mt-6 grid items-start gap-5 lg:grid-cols-[minmax(0,1.35fr)_minmax(16rem,0.75fr)]">
          <form
            className="space-y-5 rounded-xl border border-slate-200 bg-white p-5 shadow-sm sm:p-6"
            onSubmit={form.handleSubmit(setConfirmation)}
          >
            <FormField
              error={form.formState.errors.type?.message}
              id="type"
              label="Type de virement"
            >
              <select className={fieldClass} id="type" {...form.register('type')}>
                <option value="INTERNAL">Entre comptes</option>
                <option value="SEPA">SEPA (plafond 10 000 €)</option>
                <option value="INSTANT">Instantané (plafond 5 000 €)</option>
              </select>
            </FormField>
            <FormField
              error={form.formState.errors.sourceIban?.message}
              id="sourceIban"
              label="Compte à débiter"
            >
              <select className={fieldClass} id="sourceIban" {...form.register('sourceIban')}>
                <option value="">Choisir un compte</option>
                {activeAccounts.map((account) => (
                  <option key={account.id} value={account.accountNumber}>
                    {maskIban(account.accountNumber)} · {account.accountType}
                  </option>
                ))}
              </select>
            </FormField>
            {transferType === 'INTERNAL' ? (
              <FormField
                error={form.formState.errors.destinationIban?.message}
                id="destinationIban"
                label="IBAN du compte bénéficiaire"
              >
                <input
                  className={fieldClass}
                  id="destinationIban"
                  maxLength={42}
                  {...destinationIbanField}
                  onBlur={(event) => {
                    void destinationIbanField.onBlur(event)
                    const normalized = normalizeIban(event.target.value)
                    form.setValue('destinationIban', normalized, { shouldValidate: true })
                  }}
                />
              </FormField>
            ) : (
              <FormField
                error={form.formState.errors.beneficiaryId?.message}
                id="beneficiaryId"
                label="Bénéficiaire"
              >
                <select
                  className={fieldClass}
                  id="beneficiaryId"
                  {...form.register('beneficiaryId')}
                >
                  <option value="">Choisir un bénéficiaire</option>
                  {beneficiariesQuery.data.map((beneficiary) => (
                    <option key={beneficiary.id} value={beneficiary.id}>
                      {beneficiary.name} · {maskIban(beneficiary.iban)}
                    </option>
                  ))}
                </select>
                {beneficiariesQuery.data.length === 0 && (
                  <Link className="mt-2 inline-flex text-xs text-cyan-200" to="/beneficiaries">
                    Ajouter un bénéficiaire
                  </Link>
                )}
              </FormField>
            )}
            <FormField error={form.formState.errors.amount?.message} id="amount" label="Montant">
              <input
                className={fieldClass}
                id="amount"
                inputMode="decimal"
                placeholder="0,00"
                {...form.register('amount')}
              />
            </FormField>
            <FormField
              error={form.formState.errors.reference?.message}
              id="reference"
              label="Référence (facultative)"
            >
              <input
                className={fieldClass}
                id="reference"
                maxLength={140}
                {...form.register('reference')}
              />
            </FormField>
            <button className={buttonClass} disabled={activeAccounts.length === 0} type="submit">
              Continuer
            </button>
          </form>
          <aside className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm lg:sticky lg:top-24">
            <h2 className="font-semibold text-slate-950">Récapitulatif</h2>
            <p className="mt-1 text-sm text-slate-500">
              Vérifiez les informations avant la confirmation.
            </p>
            <dl className="mt-4 divide-y divide-slate-100 text-sm">
              <SummaryRow
                label="Type"
                value={
                  transferType === 'INTERNAL'
                    ? 'Entre comptes'
                    : transferType === 'SEPA'
                      ? 'Virement SEPA'
                      : 'Virement instantané'
                }
              />
              <SummaryRow
                label="Compte débité"
                value={sourceIban ? maskIban(sourceIban) : 'À sélectionner'}
              />
              <SummaryRow
                label="Bénéficiaire"
                value={previewDestination ? maskIban(previewDestination) : 'À renseigner'}
              />
              <SummaryRow
                label="Montant"
                value={
                  Number.isFinite(previewAmount) && previewAmount > 0 && selectedAccount
                    ? formatMoney(previewAmount, selectedAccount.currency)
                    : '—'
                }
              />
            </dl>
            <p className="mt-4 rounded-lg bg-slate-50 p-3 text-xs leading-5 text-slate-500">
              Les virements sont vérifiés avant leur envoi. Vous pourrez contrôler une dernière fois
              le récapitulatif à l’étape suivante.
            </p>
          </aside>
        </div>
      )}
    </section>
  )
}

function TransferConfirmation({
  transfer,
  accounts,
  beneficiaries,
  onCancel,
}: {
  transfer: TransferFormOutput
  accounts: Account[]
  beneficiaries: Beneficiary[]
  onCancel: () => void
}) {
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const [idempotencyKey] = useState(() => newUuid())
  const mutation = useMutation({
    mutationFn: () => createTransfer(transfer, idempotencyKey),
    onSuccess: async (created) => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ['accounts'] }),
        queryClient.invalidateQueries({ queryKey: ['transfers'] }),
      ])
      navigate(`/transfers/${created.id}`)
    },
  })
  const source = accounts.find((account) => account.accountNumber === transfer.sourceIban)
  const beneficiary = beneficiaries.find((item) => item.id === transfer.beneficiaryId)
  const destinationIban =
    transfer.type === 'INTERNAL' ? transfer.destinationIban : beneficiary?.iban
  const currency = source?.currency ?? 'EUR'
  const retryable =
    mutation.error instanceof ApiError &&
    (mutation.error.status === 503 || mutation.error.status === 0)

  return (
    <div className="mt-8 rounded-2xl border border-white/10 bg-white/[0.03] p-6">
      <p className="text-sm text-slate-400">Vérifiez les détails avant l’envoi.</p>
      {mutation.error && (
        <div className="mt-5">
          <ErrorBanner error={mutation.error} />
        </div>
      )}
      <dl className="mt-6 divide-y divide-white/10">
        <SummaryRow label="Type" value={transfer.type} />
        <SummaryRow label="Compte débité" value={formatIban(transfer.sourceIban)} />
        <SummaryRow
          label="Bénéficiaire"
          value={destinationIban ? formatIban(destinationIban) : 'Bénéficiaire introuvable'}
        />
        <SummaryRow label="Montant" value={formatMoney(transfer.amount, currency)} />
        <SummaryRow label="Référence" value={transfer.reference || '—'} />
      </dl>
      <p className="mt-5 text-xs text-slate-500">
        Une seule demande sera enregistrée. En cas d’indisponibilité, réessayez sans quitter cette
        confirmation.
      </p>
      <div className="mt-6 flex flex-wrap gap-3">
        <button
          className={buttonClass}
          disabled={mutation.isPending || !destinationIban}
          onClick={() => mutation.mutate()}
          type="button"
        >
          {mutation.isPending ? 'Envoi…' : 'Confirmer et envoyer'}
        </button>
        {retryable && (
          <button
            className="rounded-xl border border-cyan-300/30 px-5 py-3 text-sm font-medium text-cyan-100 hover:bg-cyan-300/10 disabled:opacity-60"
            disabled={mutation.isPending}
            onClick={() => mutation.mutate()}
            type="button"
          >
            Réessayer
          </button>
        )}
        <button
          className="rounded-xl border border-white/10 px-5 py-3 text-sm text-slate-300 hover:bg-white/5"
          disabled={mutation.isPending}
          onClick={onCancel}
          type="button"
        >
          Modifier
        </button>
      </div>
    </div>
  )
}

function SummaryRow({ label, value }: { label: string; value: string }) {
  return (
    <div className="flex flex-wrap justify-between gap-2 py-4 text-sm">
      <dt className="text-slate-400">{label}</dt>
      <dd className="text-right font-medium">{value}</dd>
    </div>
  )
}

export function TransfersPage() {
  const transfersQuery = useQuery({ queryKey: ['transfers'], queryFn: getTransfers })

  if (transfersQuery.isPending) {
    return <p className="text-sm text-slate-400">Chargement de vos virements…</p>
  }
  if (transfersQuery.error) return <ErrorBanner error={transfersQuery.error} />

  return (
    <section>
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <p className="text-sm font-medium text-cyan-200">Paiements</p>
          <h1 className="mt-2 text-3xl font-semibold tracking-tight">Mes virements</h1>
        </div>
        <Link className={buttonClass} to="/transfers/new">
          Nouveau virement
        </Link>
      </div>
      <div className="mt-8 space-y-3">
        {transfersQuery.data.length === 0 ? (
          <p className="rounded-xl border border-white/10 p-5 text-sm text-slate-400">
            Vous n’avez pas encore effectué de virement.
          </p>
        ) : (
          transfersQuery.data.map((transfer) => (
            <TransferCard key={transfer.id} transfer={transfer} />
          ))
        )}
      </div>
    </section>
  )
}

function TransferCard({ transfer }: { transfer: Transfer }) {
  const statusStyle = {
    PENDING: 'bg-amber-300/10 text-amber-200',
    COMPLETED: 'bg-emerald-300/10 text-emerald-200',
    FAILED: 'bg-rose-300/10 text-rose-200',
  }[transfer.status]

  return (
    <Link
      className="flex flex-wrap items-center justify-between gap-4 rounded-xl border border-white/10 bg-white/[0.03] p-5 transition hover:border-cyan-300/30"
      to={`/transfers/${transfer.id}`}
    >
      <div>
        <p className="font-medium">{transfer.type}</p>
        <p className="mt-1 text-xs text-slate-400">{formatDate(transfer.createdAt)}</p>
        <p className="mt-2 text-sm text-slate-300">{maskIban(transfer.destinationIban)}</p>
      </div>
      <div className="flex items-center gap-4">
        <p className="font-semibold">{formatMoney(transfer.amount, transfer.currency)}</p>
        <span className={`rounded-full px-3 py-1 text-xs font-medium ${statusStyle}`}>
          {transfer.status}
        </span>
      </div>
    </Link>
  )
}

export function TransferDetailPage() {
  const { transferId } = useParams<{ transferId: string }>()
  const transferQuery = useQuery({
    queryKey: ['transfer', transferId],
    queryFn: () => {
      if (!transferId) throw new Error('Identifiant de virement manquant.')
      return getTransfer(transferId)
    },
    enabled: Boolean(transferId),
    refetchInterval: (query) => (query.state.data?.status === 'PENDING' ? 10_000 : false),
  })

  if (transferQuery.isPending) {
    return <p className="text-sm text-slate-400">Chargement du virement…</p>
  }
  if (transferQuery.error) return <ErrorBanner error={transferQuery.error} />

  const transfer = transferQuery.data
  const statusStyle = {
    PENDING: 'bg-amber-300/10 text-amber-200',
    COMPLETED: 'bg-emerald-300/10 text-emerald-200',
    FAILED: 'bg-rose-300/10 text-rose-200',
  }[transfer.status]

  return (
    <section className="mx-auto max-w-2xl">
      <Link className="text-sm text-cyan-200 hover:text-cyan-100" to="/transfers">
        ← Mes virements
      </Link>
      <div className="mt-6 rounded-2xl border border-white/10 bg-white/[0.03] p-6">
        <div className="flex items-center justify-between gap-3">
          <div>
            <p className="text-sm text-slate-400">Détail du virement</p>
            <h1 className="mt-1 text-2xl font-semibold">{transfer.type}</h1>
          </div>
          <span className={`rounded-full px-3 py-1.5 text-xs font-medium ${statusStyle}`}>
            {transfer.status}
          </span>
        </div>
        <dl className="mt-6 divide-y divide-white/10">
          <SummaryRow label="Montant" value={formatMoney(transfer.amount, transfer.currency)} />
          <SummaryRow label="Compte débité" value={formatIban(transfer.sourceIban)} />
          <SummaryRow label="Bénéficiaire" value={formatIban(transfer.destinationIban)} />
          <SummaryRow label="Référence" value={transfer.reference || '—'} />
          <SummaryRow label="Date" value={formatDate(transfer.createdAt)} />
          {transfer.failureReason && <SummaryRow label="Motif" value={transfer.failureReason} />}
        </dl>
        {transfer.status === 'PENDING' && (
          <p className="mt-4 text-xs text-slate-400" role="status">
            Actualisation automatique toutes les 10 secondes.
          </p>
        )}
      </div>
    </section>
  )
}
