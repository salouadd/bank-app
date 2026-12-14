import { useEffect, useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { ApiError } from '../../api/errors'
import { ErrorBanner } from '../../components/ErrorBanner'
import { formatDate, formatMoney } from '../../lib/format'
import {
  analyzeBudget,
  calculateAllocation,
  confirmVaultLock,
  createLockIntent,
  createVault,
  deleteCoachData,
  deleteVault,
  detectSalary,
  exportCoachData,
  getBudgetProfile,
  getConsent,
  getRecommendations,
  getVaults,
  renameVault,
  saveBudgetProfile,
  updateConsent,
} from './api'
import type { AiBudgetPlan, Allocation, ConsentStatus, LockIntent, Vault } from './types'
import { PRIVACY_POLICY_VERSION, aiDataNeverUsed, aiDataUsed } from './privacy'
import { newUuid } from '../../lib/uuid'

const fieldClass =
  'w-full rounded-xl border border-white/10 bg-slate-950/70 px-4 py-3 text-sm text-white outline-none focus:border-cyan-300/70 focus:ring-2 focus:ring-cyan-300/15'
const buttonClass =
  'inline-flex items-center justify-center rounded-xl bg-cyan-300 px-4 py-2.5 text-sm font-semibold text-slate-950 hover:bg-cyan-200 disabled:cursor-not-allowed disabled:opacity-60'
const secondaryButtonClass =
  'rounded-xl border border-white/10 px-4 py-2.5 text-sm text-slate-200 hover:bg-white/5 disabled:opacity-60'

export function CoachPage() {
  return (
    <section className="space-y-10">
      <header>
        <p className="text-sm font-medium text-cyan-200">Votre assistant financier</p>
        <h1 className="mt-2 text-3xl font-semibold tracking-tight">Coach financier</h1>
        <p className="mt-2 max-w-2xl text-sm leading-6 text-slate-400">
          Organisez votre budget, suivez vos objectifs et gérez vos préférences de confidentialité.
        </p>
      </header>
      <BudgetSection />
      <VaultSection />
      <RecommendationsSection />
      <PrivacySection />
      <AiAnalysisSection />
    </section>
  )
}

function BudgetSection() {
  const queryClient = useQueryClient()
  const profileQuery = useQuery({ queryKey: ['coach-profile'], queryFn: getBudgetProfile })
  const [income, setIncome] = useState('')
  const [ratios, setRatios] = useState({ needs: '50', wants: '30', savings: '20' })
  const [allocation, setAllocation] = useState<Allocation | null>(null)
  const [formError, setFormError] = useState<string>()
  const profileMutation = useMutation({
    mutationFn: saveBudgetProfile,
    onSuccess: async (profile) => {
      setIncome(String(profile.netMonthlyIncome))
      setRatios({
        needs: String(profile.needsRatio),
        wants: String(profile.wantsRatio),
        savings: String(profile.savingsRatio),
      })
      await queryClient.invalidateQueries({ queryKey: ['coach-profile'] })
    },
  })
  const allocationMutation = useMutation({
    mutationFn: calculateAllocation,
    onSuccess: setAllocation,
  })
  const salaryMutation = useMutation({ mutationFn: detectSalary })
  const profile = profileQuery.data

  useEffect(() => {
    if (!profile) return
    setIncome(String(profile.netMonthlyIncome))
    setRatios({
      needs: String(profile.needsRatio),
      wants: String(profile.wantsRatio),
      savings: String(profile.savingsRatio),
    })
  }, [profile])

  function parseProfile() {
    const netMonthlyIncome = Number(income.replace(',', '.'))
    const needsRatio = Number(ratios.needs)
    const wantsRatio = Number(ratios.wants)
    const savingsRatio = Number(ratios.savings)
    if (
      !Number.isFinite(netMonthlyIncome) ||
      netMonthlyIncome <= 0 ||
      netMonthlyIncome > 1_000_000 ||
      !/^\d+(?:[.,]\d{1,2})?$/.test(income) ||
      ![needsRatio, wantsRatio, savingsRatio].every(
        (ratio) => Number.isInteger(ratio) && ratio >= 0 && ratio <= 100,
      ) ||
      needsRatio + wantsRatio + savingsRatio !== 100
    ) {
      setFormError('Vérifiez le revenu et les ratios : leur somme doit être exactement 100 %.')
      return null
    }
    setFormError(undefined)
    return { netMonthlyIncome, needsRatio, wantsRatio, savingsRatio }
  }

  function saveProfile(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const values = parseProfile()
    if (values) profileMutation.mutate(values)
  }

  function allocateBudget() {
    const profileValues = profile ? parseProfile() : null
    if (profile && !profileValues) return
    const netMonthlyIncome =
      profileValues?.netMonthlyIncome ??
      Number((income || String(profile?.netMonthlyIncome ?? '')).replace(',', '.'))
    if (
      !Number.isFinite(netMonthlyIncome) ||
      netMonthlyIncome <= 0 ||
      netMonthlyIncome > 1_000_000
    ) {
      setFormError('Saisissez un revenu mensuel net valide.')
      return
    }
    const values = {
      netMonthlyIncome,
      ...(profileValues
        ? {
            customNeedsRatio: profileValues.needsRatio,
            customWantsRatio: profileValues.wantsRatio,
            customSavingsRatio: profileValues.savingsRatio,
          }
        : {}),
    }
    setFormError(undefined)
    allocationMutation.mutate(values)
  }

  return (
    <section className="rounded-2xl border border-white/10 bg-white/[0.03] p-6">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <h2 className="text-xl font-semibold">Profil budgétaire</h2>
          <p className="mt-1 text-sm text-slate-400">
            Répartition des revenus mensuels nets, en MAD.
          </p>
        </div>
        <button
          className={secondaryButtonClass}
          disabled={salaryMutation.isPending}
          onClick={() => salaryMutation.mutate()}
          type="button"
        >
          {salaryMutation.isPending ? 'Analyse…' : 'Détecter mon salaire'}
        </button>
      </div>
      {profileQuery.error && (
        <div className="mt-5">
          <ErrorBanner error={profileQuery.error} />
        </div>
      )}
      {profileQuery.isPending && <p className="mt-5 text-sm text-slate-400">Chargement…</p>}
      {formError && (
        <p className="mt-4 text-sm text-rose-300" role="alert">
          {formError}
        </p>
      )}
      {profileMutation.error && (
        <div className="mt-4">
          <ErrorBanner error={profileMutation.error} />
        </div>
      )}
      {allocationMutation.error && (
        <div className="mt-4">
          <ErrorBanner error={allocationMutation.error} />
        </div>
      )}

      <form className="mt-6 grid gap-4 md:grid-cols-4" onSubmit={saveProfile}>
        <label className="text-sm text-slate-300">
          Revenu mensuel net (MAD)
          <input
            className={`${fieldClass} mt-2`}
            min="0.01"
            onChange={(event) => setIncome(event.target.value)}
            step="0.01"
            type="number"
            value={income || profile?.netMonthlyIncome || ''}
          />
        </label>
        {(
          [
            ['needs', 'Besoins (%)'],
            ['wants', 'Envies (%)'],
            ['savings', 'Épargne (%)'],
          ] as const
        ).map(([key, label]) => (
          <label className="text-sm text-slate-300" key={key}>
            {label}
            <input
              className={`${fieldClass} mt-2`}
              max="100"
              min="0"
              onChange={(event) =>
                setRatios((current) => ({ ...current, [key]: event.target.value }))
              }
              type="number"
              value={ratios[key]}
            />
          </label>
        ))}
        <div className="flex flex-wrap gap-3 md:col-span-4">
          <button className={buttonClass} disabled={profileMutation.isPending} type="submit">
            {profileMutation.isPending ? 'Enregistrement…' : 'Enregistrer mon profil'}
          </button>
          <button
            className={secondaryButtonClass}
            disabled={allocationMutation.isPending}
            onClick={allocateBudget}
            type="button"
          >
            Calculer la répartition
          </button>
        </div>
      </form>

      {allocation && <AllocationSummary allocation={allocation} />}
      {salaryMutation.error && (
        <div className="mt-5">
          <ErrorBanner error={salaryMutation.error} />
        </div>
      )}
      {salaryMutation.data && (
        <div className="mt-5 rounded-xl border border-white/10 p-4">
          <h3 className="font-medium">Détection du salaire</h3>
          <p className="mt-2 text-sm text-slate-300">{salaryMutation.data.message}</p>
          {salaryMutation.data.detectedSalary && (
            <p className="mt-2 text-sm text-slate-400">
              {salaryMutation.data.detectedSalary.employerOrSource} ·{' '}
              {formatMoney(salaryMutation.data.detectedSalary.estimatedSalary, 'MAD')} · confiance{' '}
              {salaryMutation.data.detectedSalary.confidenceScore} %
            </p>
          )}
        </div>
      )}
    </section>
  )
}

function AllocationSummary({ allocation }: { allocation: Allocation }) {
  return (
    <div className="mt-6 grid gap-3 sm:grid-cols-3">
      <AllocationCard
        label="Besoins"
        amount={allocation.needsAllocation}
        ratio={allocation.appliedNeedsRatio}
      />
      <AllocationCard
        label="Envies"
        amount={allocation.wantsAllocation}
        ratio={allocation.appliedWantsRatio}
      />
      <AllocationCard
        label="Épargne"
        amount={allocation.savingsAllocation}
        ratio={allocation.appliedSavingsRatio}
      />
    </div>
  )
}

function AllocationCard({
  label,
  amount,
  ratio,
}: {
  label: string
  amount: number
  ratio: number
}) {
  return (
    <article className="rounded-xl border border-white/10 bg-slate-950/40 p-4">
      <p className="text-sm text-slate-400">
        {label} · {ratio} %
      </p>
      <p className="mt-2 text-lg font-semibold">{formatMoney(amount, 'MAD')}</p>
    </article>
  )
}

function VaultSection() {
  const queryClient = useQueryClient()
  const vaultsQuery = useQuery({ queryKey: ['coach-vaults'], queryFn: getVaults })
  const [vaultName, setVaultName] = useState('')
  const [vaultType, setVaultType] = useState<Vault['vaultType']>('SAVINGS')
  const [targetAmount, setTargetAmount] = useState('')
  const [autoTransferDate, setAutoTransferDate] = useState('')
  const [formError, setFormError] = useState<string>()
  const createMutation = useMutation({
    mutationFn: createVault,
    onSuccess: async () => {
      setVaultName('')
      setTargetAmount('')
      setAutoTransferDate('')
      await queryClient.invalidateQueries({ queryKey: ['coach-vaults'] })
    },
  })

  function submitVault(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const cleanName = vaultName.trim()
    const target = targetAmount ? Number(targetAmount.replace(',', '.')) : undefined
    const transferDate = autoTransferDate ? Number(autoTransferDate) : undefined
    if (
      cleanName.length < 2 ||
      cleanName.length > 64 ||
      (target !== undefined &&
        (!Number.isFinite(target) ||
          target <= 0 ||
          target > 10_000_000 ||
          !/^\d+(?:[.,]\d{1,2})?$/.test(targetAmount))) ||
      (transferDate !== undefined &&
        (!Number.isInteger(transferDate) || transferDate < 1 || transferDate > 31))
    ) {
      setFormError('Vérifiez le nom, l’objectif et le jour de transfert automatique.')
      return
    }
    setFormError(undefined)
    createMutation.mutate({
      vaultName: cleanName,
      vaultType,
      targetAmount: target,
      autoTransferDate: transferDate,
    })
  }

  return (
    <section className="rounded-2xl border border-white/10 bg-white/[0.03] p-6">
      <h2 className="text-xl font-semibold">Mes coffres</h2>
      {vaultsQuery.error && (
        <div className="mt-5">
          <ErrorBanner error={vaultsQuery.error} />
        </div>
      )}
      {vaultsQuery.isPending && <p className="mt-4 text-sm text-slate-400">Chargement…</p>}
      <div className="mt-5 grid gap-3 md:grid-cols-2">
        {vaultsQuery.data?.map((vault) => (
          <VaultCard key={vault.id} vault={vault} />
        ))}
      </div>
      {vaultsQuery.data?.length === 0 && (
        <p className="mt-4 text-sm text-slate-400">Vous n’avez pas encore créé de coffre.</p>
      )}
      <form
        className="mt-7 grid gap-4 border-t border-white/10 pt-6 md:grid-cols-2"
        onSubmit={submitVault}
      >
        <h3 className="font-medium md:col-span-2">Créer un coffre</h3>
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
          Nom du coffre
          <input
            className={`${fieldClass} mt-2`}
            maxLength={64}
            minLength={2}
            onChange={(event) => setVaultName(event.target.value)}
            value={vaultName}
          />
        </label>
        <label className="text-sm text-slate-300">
          Type
          <select
            className={`${fieldClass} mt-2`}
            onChange={(event) => setVaultType(event.target.value as Vault['vaultType'])}
            value={vaultType}
          >
            <option value="FIXED_EXPENSES">Dépenses fixes</option>
            <option value="SAVINGS">Épargne</option>
            <option value="GOAL">Objectif</option>
          </select>
        </label>
        <label className="text-sm text-slate-300">
          Objectif (MAD, facultatif)
          <input
            className={`${fieldClass} mt-2`}
            min="0.01"
            onChange={(event) => setTargetAmount(event.target.value)}
            step="0.01"
            type="number"
            value={targetAmount}
          />
        </label>
        <label className="text-sm text-slate-300">
          Jour de transfert automatique (facultatif)
          <input
            className={`${fieldClass} mt-2`}
            max="31"
            min="1"
            onChange={(event) => setAutoTransferDate(event.target.value)}
            type="number"
            value={autoTransferDate}
          />
        </label>
        <div className="md:col-span-2">
          <button className={buttonClass} disabled={createMutation.isPending} type="submit">
            {createMutation.isPending ? 'Création…' : 'Créer le coffre'}
          </button>
        </div>
      </form>
    </section>
  )
}

function VaultCard({ vault }: { vault: Vault }) {
  const queryClient = useQueryClient()
  const [intent, setIntent] = useState<LockIntent | null>(null)
  const [lockAmount, setLockAmount] = useState('')
  const [scaCode, setScaCode] = useState('')
  const [idempotencyKey, setIdempotencyKey] = useState<string>()
  const [formError, setFormError] = useState<string>()
  const [lockSuccess, setLockSuccess] = useState<string>()
  const lockIntentMutation = useMutation({
    mutationFn: () => createLockIntent(vault.id, Number(lockAmount.replace(',', '.'))),
    onSuccess: (createdIntent) => {
      setIntent(createdIntent)
      setIdempotencyKey(newUuid())
      setScaCode('')
      setLockSuccess(undefined)
      confirmMutation.reset()
    },
  })
  const confirmMutation = useMutation({
    mutationFn: () => {
      if (!intent || !idempotencyKey) throw new Error('Défi de sécurité indisponible.')
      return confirmVaultLock(vault.id, intent.intentId, scaCode, idempotencyKey)
    },
    onSuccess: async (result) => {
      setIntent(null)
      setIdempotencyKey(undefined)
      setScaCode('')
      setLockAmount('')
      setLockSuccess(`${formatMoney(result.transferredAmount, 'MAD')} ajoutés au coffre.`)
      await queryClient.invalidateQueries({ queryKey: ['coach-vaults'] })
    },
    onError: (error) => {
      setScaCode('')
      // Défi expiré ou trop d'essais : cette intention est morte côté serveur, on repart du montant
      if (
        error instanceof ApiError &&
        (error.code === 'SCA_CHALLENGE_EXPIRED' || error.code === 'SCA_ATTEMPTS_EXCEEDED')
      ) {
        setIntent(null)
        setIdempotencyKey(undefined)
      }
    },
  })

  function cancelLock() {
    setIntent(null)
    setIdempotencyKey(undefined)
    setScaCode('')
    confirmMutation.reset()
  }
  const renameMutation = useMutation({
    mutationFn: (newName: string) => renameVault(vault.id, newName),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['coach-vaults'] }),
  })
  const deleteMutation = useMutation({
    mutationFn: () => deleteVault(vault.id),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['coach-vaults'] }),
  })

  function startLock(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const amount = Number(lockAmount.replace(',', '.'))
    if (
      !Number.isFinite(amount) ||
      amount < 1 ||
      amount > 50_000 ||
      !/^\d+(?:[.,]\d{1,2})?$/.test(lockAmount)
    ) {
      setFormError(
        'Le montant doit être compris entre 1 et 50 000 MAD, avec deux décimales maximum.',
      )
      return
    }
    setFormError(undefined)
    lockIntentMutation.mutate()
  }

  function rename() {
    const newName = window.prompt('Nouveau nom du coffre', vault.vaultName)?.trim()
    if (!newName) return
    if (newName.length < 2 || newName.length > 64) {
      setFormError('Le nom doit comporter entre 2 et 64 caractères.')
      return
    }
    renameMutation.mutate(newName)
  }

  function remove() {
    if (window.confirm(`Supprimer le coffre « ${vault.vaultName} » ?`)) deleteMutation.mutate()
  }

  return (
    <article className="rounded-xl border border-white/10 bg-slate-950/40 p-5">
      <div className="flex items-start justify-between gap-3">
        <div>
          <p className="font-medium">{vault.vaultName}</p>
          <p className="mt-1 text-xs text-slate-400">{vault.vaultType}</p>
        </div>
        <p className="text-sm font-semibold">{formatMoney(vault.currentBalance, 'MAD')}</p>
      </div>
      {vault.targetAmount && (
        <p className="mt-2 text-xs text-slate-400">
          Objectif : {formatMoney(vault.targetAmount, 'MAD')}
        </p>
      )}
      {formError && (
        <p className="mt-3 text-xs text-rose-300" role="alert">
          {formError}
        </p>
      )}
      {lockIntentMutation.error && (
        <div className="mt-3">
          <ErrorBanner error={lockIntentMutation.error} />
          {lockIntentMutation.error instanceof ApiError &&
            lockIntentMutation.error.code === 'SCA_ENROLLMENT_REQUIRED' && (
              <Link
                className="mt-2 inline-block text-xs font-medium text-cyan-200 underline underline-offset-2"
                to="/settings"
              >
                Activer la double authentification →
              </Link>
            )}
        </div>
      )}
      {confirmMutation.error && (
        <div className="mt-3">
          <ErrorBanner error={confirmMutation.error} />
        </div>
      )}
      {lockSuccess && (
        <p className="mt-3 text-xs text-emerald-300" role="status">
          {lockSuccess}
        </p>
      )}
      {(renameMutation.error || deleteMutation.error) && (
        <div className="mt-3">
          <ErrorBanner error={renameMutation.error ?? deleteMutation.error} />
        </div>
      )}
      <div className="mt-4 flex flex-wrap gap-2">
        <button className={secondaryButtonClass} onClick={rename} type="button">
          Renommer
        </button>
        <button className={secondaryButtonClass} onClick={remove} type="button">
          Supprimer
        </button>
      </div>
      {!intent ? (
        <form className="mt-5 flex flex-wrap gap-2" onSubmit={startLock}>
          <label className="sr-only" htmlFor={`lock-amount-${vault.id}`}>
            Montant à ajouter au coffre
          </label>
          <input
            className="min-w-0 flex-1 rounded-xl border border-white/10 bg-slate-900 px-3 py-2 text-sm text-white"
            id={`lock-amount-${vault.id}`}
            inputMode="decimal"
            onChange={(event) => setLockAmount(event.target.value)}
            placeholder="Montant en MAD"
            value={lockAmount}
          />
          <button className={buttonClass} disabled={lockIntentMutation.isPending} type="submit">
            {lockIntentMutation.isPending ? 'Préparation…' : 'Ajouter'}
          </button>
        </form>
      ) : (
        <form
          className="mt-5 space-y-3 rounded-xl border border-cyan-300/20 bg-cyan-300/5 p-4"
          onSubmit={(event) => {
            event.preventDefault()
            confirmMutation.mutate()
          }}
        >
          <p className="text-sm text-cyan-100">
            Ajout de {formatMoney(intent.amount, 'MAD')} au coffre · à confirmer avant le{' '}
            {formatDate(intent.expiresAt)}
          </p>
          <label className="block text-xs text-slate-300" htmlFor={`sca-code-${vault.id}`}>
            Code à 6 chiffres affiché dans votre application d’authentification
          </label>
          <input
            autoComplete="one-time-code"
            className={fieldClass}
            id={`sca-code-${vault.id}`}
            inputMode="numeric"
            maxLength={6}
            onChange={(event) => setScaCode(event.target.value.replace(/\D/g, '').slice(0, 6))}
            pattern="[0-9]{6}"
            value={scaCode}
          />
          <div className="flex flex-wrap gap-2">
            <button
              className={buttonClass}
              disabled={confirmMutation.isPending || scaCode.length !== 6}
              type="submit"
            >
              {confirmMutation.isPending ? 'Vérification…' : 'Confirmer'}
            </button>
            {confirmMutation.error instanceof ApiError &&
              (confirmMutation.error.status === 503 || confirmMutation.error.status === 0) && (
                <button
                  className={secondaryButtonClass}
                  disabled={confirmMutation.isPending}
                  onClick={() => confirmMutation.mutate()}
                  type="button"
                >
                  Réessayer
                </button>
              )}
            <button className={secondaryButtonClass} onClick={cancelLock} type="button">
              Annuler
            </button>
          </div>
        </form>
      )}
    </article>
  )
}

function RecommendationsSection() {
  const [page, setPage] = useState(0)
  const recommendationsQuery = useQuery({
    queryKey: ['coach-recommendations', page],
    queryFn: () => getRecommendations(page),
  })

  return (
    <section className="rounded-2xl border border-white/10 bg-white/[0.03] p-6">
      <h2 className="text-xl font-semibold">Recommandations</h2>
      {recommendationsQuery.error && (
        <div className="mt-5">
          <ErrorBanner error={recommendationsQuery.error} />
        </div>
      )}
      {recommendationsQuery.isPending && <p className="mt-4 text-sm text-slate-400">Chargement…</p>}
      {recommendationsQuery.data?.content.map((item) => (
        <article className="mt-4 rounded-xl border border-white/10 p-4" key={item.id}>
          <p className="font-medium">{item.summary}</p>
          <p className="mt-2 text-sm text-slate-400">
            Économies potentielles : {formatMoney(item.potentialMonthlySavings, 'MAD')} ·{' '}
            {formatDate(item.createdAt)}
          </p>
        </article>
      ))}
      {recommendationsQuery.data && recommendationsQuery.data.totalPages > 1 && (
        <div className="mt-5 flex items-center justify-between text-sm text-slate-400">
          <button
            className={secondaryButtonClass}
            disabled={page === 0}
            onClick={() => setPage((value) => value - 1)}
            type="button"
          >
            Précédent
          </button>
          <span>
            Page {page + 1} / {recommendationsQuery.data.totalPages}
          </span>
          <button
            className={secondaryButtonClass}
            disabled={page + 1 >= recommendationsQuery.data.totalPages}
            onClick={() => setPage((value) => value + 1)}
            type="button"
          >
            Suivant
          </button>
        </div>
      )}
    </section>
  )
}

function PrivacySection() {
  const queryClient = useQueryClient()
  const consentQuery = useQuery({ queryKey: ['coach-consent'], queryFn: getConsent })
  const [accepted, setAccepted] = useState(false)
  const consentMutation = useMutation({
    mutationFn: updateConsent,
    onSuccess: async () => {
      setAccepted(false)
      await queryClient.invalidateQueries({ queryKey: ['coach-consent'] })
    },
  })
  const exportMutation = useMutation({
    mutationFn: exportCoachData,
    onSuccess: (data) => {
      const blob = new Blob([JSON.stringify(data, null, 2)], { type: 'application/json' })
      const url = URL.createObjectURL(blob)
      const link = document.createElement('a')
      link.href = url
      link.download = 'tadbir-coach-export.json'
      link.click()
      window.setTimeout(() => URL.revokeObjectURL(url), 0)
    },
  })
  const eraseMutation = useMutation({
    mutationFn: deleteCoachData,
    onSuccess: () =>
      queryClient.removeQueries({
        predicate: (query) =>
          typeof query.queryKey[0] === 'string' && query.queryKey[0].startsWith('coach-'),
      }),
  })

  function grant() {
    if (!accepted) return
    consentMutation.mutate({ consented: true, policyVersion: PRIVACY_POLICY_VERSION })
  }

  function revoke() {
    if (!window.confirm('Désactiver l’analyse IA ? Vous pourrez la réactiver à tout moment.'))
      return
    // La version acceptée reste enregistrée pour l'historique, le serveur trace la date de retrait
    consentMutation.mutate({
      consented: false,
      policyVersion:
        consent?.policyVersion && consent.policyVersion !== 'NONE'
          ? consent.policyVersion
          : PRIVACY_POLICY_VERSION,
    })
  }

  function eraseData() {
    const confirmation = window.prompt(
      'Cette action supprime définitivement votre budget, vos coffres et vos recommandations. Pour confirmer, tapez SUPPRIMER.',
    )
    if (confirmation === 'SUPPRIMER') eraseMutation.mutate()
  }

  const consent: ConsentStatus | undefined = consentQuery.data
  const active = Boolean(consent?.consented)
  // Consentement donné sur une ancienne version du texte : il faut l'accepter à nouveau
  const outdated = active && consent?.policyVersion !== PRIVACY_POLICY_VERSION
  const errors = [consentMutation.error, exportMutation.error, eraseMutation.error].filter(Boolean)

  return (
    <section className="rounded-2xl border border-white/10 bg-white/[0.03] p-6" id="coach-privacy">
      <h2 className="text-xl font-semibold">Confidentialité et données personnelles</h2>
      {consentQuery.error && (
        <div className="mt-5">
          <ErrorBanner error={consentQuery.error} />
        </div>
      )}
      {errors.map((error, index) => (
        <div className="mt-3" key={index}>
          <ErrorBanner error={error} />
        </div>
      ))}
      {consentQuery.isPending && <p className="mt-5 text-sm text-slate-400">Chargement…</p>}

      {consent && (
        <div className="mt-5 rounded-xl border border-white/10 p-5">
          <div className="flex flex-wrap items-start justify-between gap-4">
            <div>
              <h3 className="font-medium">Analyse de budget par l’IA</h3>
              <p className="mt-1 text-sm text-slate-400">
                {active
                  ? `Activée${consent.consentedAt ? ` le ${formatDate(consent.consentedAt)}` : ''} · politique ${consent.policyVersion}`
                  : consent.revokedAt
                    ? `Désactivée le ${formatDate(consent.revokedAt)}`
                    : 'Désactivée : l’IA n’a jamais eu accès à vos données.'}
              </p>
            </div>
            <span
              className={`rounded-full px-3 py-1 text-xs font-medium ${
                active
                  ? 'bg-emerald-300/10 text-emerald-200'
                  : 'border border-white/10 text-slate-400'
              }`}
            >
              {active ? 'Activée' : 'Désactivée'}
            </span>
          </div>

          {outdated && (
            <p
              className="mt-4 rounded-lg bg-amber-300/10 px-4 py-3 text-sm text-amber-200"
              role="status"
            >
              Notre politique de confidentialité a été mise à jour (version {PRIVACY_POLICY_VERSION}
              ). Relisez ce qui change et acceptez-la pour continuer à utiliser l’analyse IA.
            </p>
          )}

          {(!active || outdated) && (
            <>
              <div className="mt-5 grid gap-5 sm:grid-cols-2">
                <div>
                  <p className="text-sm font-medium text-slate-300">Ce que l’IA reçoit</p>
                  <ul className="mt-2 space-y-1.5 text-sm text-slate-400">
                    {aiDataUsed.map((item) => (
                      <li className="flex gap-2" key={item}>
                        <span aria-hidden="true" className="text-emerald-200">
                          ✓
                        </span>
                        {item}
                      </li>
                    ))}
                  </ul>
                </div>
                <div>
                  <p className="text-sm font-medium text-slate-300">Ce qu’elle ne reçoit jamais</p>
                  <ul className="mt-2 space-y-1.5 text-sm text-slate-400">
                    {aiDataNeverUsed.map((item) => (
                      <li className="flex gap-2" key={item}>
                        <span aria-hidden="true" className="text-rose-300">
                          ✕
                        </span>
                        {item}
                      </li>
                    ))}
                  </ul>
                </div>
              </div>
              <p className="mt-4 text-xs leading-5 text-slate-500">
                L’analyse est réalisée par un modèle d’IA externe (Groq). Le résultat est conservé
                dans votre historique de recommandations. Vous pouvez retirer votre accord à tout
                moment, sans conséquence sur vos comptes.
              </p>
              <label className="mt-4 flex cursor-pointer items-start gap-3 text-sm text-slate-300">
                <input
                  checked={accepted}
                  className="mt-0.5 size-4 shrink-0 accent-indigo-600"
                  onChange={(event) => setAccepted(event.target.checked)}
                  type="checkbox"
                />
                <span>
                  J’accepte que mes dépenses par catégorie soient analysées par l’IA, selon la
                  politique de confidentialité du Coach (version {PRIVACY_POLICY_VERSION}).
                </span>
              </label>
              <button
                className={`${buttonClass} mt-4`}
                disabled={!accepted || consentMutation.isPending}
                onClick={grant}
                type="button"
              >
                {consentMutation.isPending ? 'Enregistrement…' : 'Activer l’analyse IA'}
              </button>
            </>
          )}

          {active && !outdated && (
            <button
              className={`${secondaryButtonClass} mt-4`}
              disabled={consentMutation.isPending}
              onClick={revoke}
              type="button"
            >
              {consentMutation.isPending ? 'Enregistrement…' : 'Désactiver l’analyse IA'}
            </button>
          )}
        </div>
      )}

      <div className="mt-6">
        <h3 className="font-medium">Vos données</h3>
        <p className="mt-1 text-sm text-slate-400">
          Téléchargez tout ce que le Coach conserve sur vous, ou effacez-le définitivement.
        </p>
        <div className="mt-4 flex flex-wrap gap-3">
          <button
            className={secondaryButtonClass}
            disabled={exportMutation.isPending}
            onClick={() => exportMutation.mutate()}
            type="button"
          >
            {exportMutation.isPending ? 'Export…' : 'Exporter mes données'}
          </button>
          <button
            className="rounded-xl border border-rose-300/20 px-4 py-2.5 text-sm text-rose-200 hover:bg-rose-300/10 disabled:opacity-60"
            disabled={eraseMutation.isPending}
            onClick={eraseData}
            type="button"
          >
            {eraseMutation.isPending ? 'Effacement…' : 'Effacer mes données Coach'}
          </button>
        </div>
        {eraseMutation.isSuccess && (
          <p className="mt-3 text-sm text-emerald-200" role="status">
            Vos données Coach ont été effacées.
          </p>
        )}
      </div>
    </section>
  )
}

function AiAnalysisSection() {
  const consentQuery = useQuery({ queryKey: ['coach-consent'], queryFn: getConsent })
  const [goal, setGoal] = useState('')
  const [expenses, setExpenses] = useState([
    { category: 'Logement', amount: '' },
    { category: 'Alimentation', amount: '' },
    { category: 'Transport', amount: '' },
  ])
  const [validationError, setValidationError] = useState<string>()
  const analysisMutation = useMutation({
    mutationFn: analyzeBudget,
    onError: (error) => {
      if (error instanceof ApiError && error.code === 'AI_CONSENT_REQUIRED') {
        void consentQuery.refetch()
      }
    },
  })

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const categorizedExpenses: Record<string, number> = {}
    const categories = new Set<string>()
    for (const row of expenses) {
      const category = row.category.trim()
      const amount = Number(row.amount.replace(',', '.'))
      if (
        !category ||
        category.length > 40 ||
        categories.has(category) ||
        !Number.isFinite(amount) ||
        amount < 0 ||
        amount > 1_000_000 ||
        (row.amount !== '' && !/^\d+(?:[.,]\d{1,2})?$/.test(row.amount))
      ) {
        setValidationError('Vérifiez les catégories (40 caractères max) et les montants.')
        return
      }
      categories.add(category)
      if (row.amount !== '') categorizedExpenses[category] = amount
    }
    if (
      Object.keys(categorizedExpenses).length === 0 ||
      Object.keys(categorizedExpenses).length > 9
    ) {
      setValidationError('Saisissez au moins une catégorie de dépense (9 maximum).')
      return
    }
    if (goal.length > 160) {
      setValidationError('L’objectif financier ne peut pas dépasser 160 caractères.')
      return
    }
    setValidationError(undefined)
    analysisMutation.mutate({
      categorizedExpenses,
      userFinancialGoal: goal.trim() || undefined,
    })
  }

  const aiConsentError =
    analysisMutation.error instanceof ApiError &&
    analysisMutation.error.code === 'AI_CONSENT_REQUIRED'
  const plan: AiBudgetPlan | undefined = analysisMutation.data

  return (
    <section className="rounded-2xl border border-white/10 bg-white/[0.03] p-6">
      <h2 className="text-xl font-semibold">Analyse budgétaire IA</h2>
      <p className="mt-1 text-sm text-slate-400">
        Jusqu’à 30 secondes. Les montants sont transmis au Coach uniquement après consentement.
      </p>
      {consentQuery.data?.consented ? (
        <form className="mt-5 space-y-4" onSubmit={submit}>
          {validationError && (
            <p className="text-sm text-rose-300" role="alert">
              {validationError}
            </p>
          )}
          {analysisMutation.error && <ErrorBanner error={analysisMutation.error} />}
          <div className="space-y-3">
            {expenses.map((row, index) => (
              <div className="grid gap-3 sm:grid-cols-[1fr_12rem]" key={index}>
                <label className="sr-only" htmlFor={`expense-category-${index}`}>
                  Catégorie de dépense
                </label>
                <input
                  className={fieldClass}
                  id={`expense-category-${index}`}
                  maxLength={40}
                  onChange={(event) =>
                    setExpenses((current) =>
                      current.map((item, rowIndex) =>
                        rowIndex === index ? { ...item, category: event.target.value } : item,
                      ),
                    )
                  }
                  placeholder="Catégorie"
                  value={row.category}
                />
                <label className="sr-only" htmlFor={`expense-amount-${index}`}>
                  Montant dépensé
                </label>
                <input
                  className={fieldClass}
                  id={`expense-amount-${index}`}
                  inputMode="decimal"
                  onChange={(event) =>
                    setExpenses((current) =>
                      current.map((item, rowIndex) =>
                        rowIndex === index ? { ...item, amount: event.target.value } : item,
                      ),
                    )
                  }
                  placeholder="Montant (MAD)"
                  value={row.amount}
                />
              </div>
            ))}
            {expenses.length < 9 && (
              <button
                className="text-sm text-cyan-200"
                onClick={() => setExpenses((current) => [...current, { category: '', amount: '' }])}
                type="button"
              >
                Ajouter une catégorie
              </button>
            )}
          </div>
          <label className="block text-sm text-slate-300">
            Objectif financier (facultatif)
            <input
              className={`${fieldClass} mt-2`}
              maxLength={160}
              onChange={(event) => setGoal(event.target.value)}
              value={goal}
            />
          </label>
          <button className={buttonClass} disabled={analysisMutation.isPending} type="submit">
            {analysisMutation.isPending ? 'Analyse en cours…' : 'Analyser mon budget'}
          </button>
        </form>
      ) : (
        <div className="mt-5 rounded-xl bg-amber-300/10 p-4 text-sm text-amber-100">
          L’analyse IA est désactivée.{' '}
          <a className="font-medium underline" href="#coach-privacy">
            Activez-la dans la section Confidentialité
          </a>{' '}
          pour obtenir des conseils personnalisés.
          {aiConsentError && <ErrorBanner error={analysisMutation.error} />}
        </div>
      )}
      {plan && (
        <div className="mt-6 rounded-xl border border-white/10 p-5">
          <p className="font-medium">{plan.coachSummary}</p>
          <p className="mt-2 text-sm text-slate-400">
            Économies potentielles : {formatMoney(plan.potentialMonthlySavings, 'MAD')}
          </p>
          <ul className="mt-4 space-y-3">
            {plan.verifiedAdvices.map((advice, index) => (
              <li className="rounded-lg bg-slate-950/50 p-4" key={`${advice.category}-${index}`}>
                <p className="text-sm font-medium">
                  {advice.category} · {advice.adviceType}
                </p>
                <p className="mt-1 text-sm text-slate-300">{advice.actionableTip}</p>
                <p className="mt-2 text-xs text-slate-400">
                  Dépenses : {formatMoney(advice.currentSpending, 'MAD')} · Économie suggérée :{' '}
                  {formatMoney(advice.potentialSavings, 'MAD')}
                </p>
              </li>
            ))}
          </ul>
          {plan.activeSubscriptions.length > 0 && (
            <p className="mt-4 text-sm text-slate-400">
              Abonnements repérés : {plan.activeSubscriptions.join(', ')}
            </p>
          )}
        </div>
      )}
    </section>
  )
}
