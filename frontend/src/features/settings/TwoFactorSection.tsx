import { useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ErrorBanner } from '../../components/ErrorBanner'
import { QrCode } from '../../components/QrCode'
import {
  confirmTotpEnrollment,
  disableTotp,
  getTotpStatus,
  startTotpEnrollment,
  type TotpEnrollment,
} from '../coach/api'

const inputClass =
  'w-40 rounded-lg border border-slate-200 bg-white px-3 py-2 font-mono text-base tracking-[0.3em] text-slate-950'
const primaryClass =
  'rounded-lg bg-indigo-700 px-4 py-2.5 text-sm font-medium text-white hover:bg-indigo-800 disabled:opacity-50'
const secondaryClass =
  'rounded-lg border border-slate-200 bg-white px-4 py-2.5 text-sm font-medium text-slate-700 hover:bg-slate-50 disabled:opacity-50'

/** Le secret Base32 groupé par 4 pour une saisie manuelle sans erreur. */
function groupSecret(secret: string) {
  return secret.match(/.{1,4}/g)?.join(' ') ?? secret
}

function CodeInput({
  id,
  value,
  onChange,
}: {
  id: string
  value: string
  onChange: (value: string) => void
}) {
  return (
    <input
      autoComplete="one-time-code"
      className={inputClass}
      id={id}
      inputMode="numeric"
      maxLength={6}
      onChange={(event) => onChange(event.target.value.replace(/\D/g, '').slice(0, 6))}
      pattern="[0-9]{6}"
      placeholder="000000"
      value={value}
    />
  )
}

/**
 * Double authentification par application (Google Authenticator, Microsoft Authenticator…).
 * Exigée pour verrouiller de l'argent dans un coffre du Coach.
 */
export function TwoFactorSection() {
  const queryClient = useQueryClient()
  const statusQuery = useQuery({ queryKey: ['totp-status'], queryFn: getTotpStatus })
  const [enrollment, setEnrollment] = useState<TotpEnrollment | null>(null)
  const [code, setCode] = useState('')
  const [disabling, setDisabling] = useState(false)
  const [message, setMessage] = useState<string>()

  const refresh = () => queryClient.invalidateQueries({ queryKey: ['totp-status'] })

  const enrollMutation = useMutation({
    mutationFn: startTotpEnrollment,
    onSuccess: (data) => {
      setEnrollment(data)
      setCode('')
      setMessage(undefined)
    },
  })
  const confirmMutation = useMutation({
    mutationFn: () => confirmTotpEnrollment(code),
    onSuccess: async () => {
      setEnrollment(null) // le secret n'est plus affiché
      setCode('')
      setMessage('Double authentification activée.')
      await refresh()
    },
    onError: () => setCode(''),
  })
  const disableMutation = useMutation({
    mutationFn: () => disableTotp(code),
    onSuccess: async () => {
      setDisabling(false)
      setCode('')
      setMessage('Double authentification désactivée.')
      await refresh()
    },
    onError: () => setCode(''),
  })

  function submitConfirm(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (code.length === 6) confirmMutation.mutate()
  }

  function submitDisable(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (code.length === 6) disableMutation.mutate()
  }

  const status = statusQuery.data
  const error = enrollMutation.error ?? confirmMutation.error ?? disableMutation.error

  return (
    <div className="rounded-xl border border-slate-200 bg-white p-5">
      {statusQuery.isPending && <p className="text-sm text-slate-500">Chargement…</p>}
      {statusQuery.error && <ErrorBanner error={statusQuery.error} />}

      {status && !status.available && (
        <p className="text-sm text-slate-500">
          La double authentification n’est pas encore proposée sur ce serveur.
        </p>
      )}

      {status?.available && (
        <>
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div>
              <p className="text-sm font-medium text-slate-950">Application d’authentification</p>
              <p className="mt-0.5 text-sm text-slate-500">
                {status.enabled
                  ? 'Active : un code vous est demandé pour verrouiller de l’argent dans un coffre.'
                  : 'Inactive : nécessaire pour verrouiller de l’argent dans un coffre.'}
              </p>
            </div>
            <span
              className={`rounded-full px-2.5 py-1 text-xs font-medium ${
                status.enabled ? 'bg-emerald-50 text-emerald-700' : 'bg-slate-100 text-slate-600'
              }`}
            >
              {status.enabled ? 'Activée' : 'Désactivée'}
            </span>
          </div>

          {message && (
            <p className="mt-4 text-sm text-emerald-700" role="status">
              {message}
            </p>
          )}
          {error && (
            <div className="mt-4">
              <ErrorBanner error={error} />
            </div>
          )}

          {!status.enabled && !enrollment && (
            <button
              className={`mt-4 ${primaryClass}`}
              disabled={enrollMutation.isPending}
              onClick={() => enrollMutation.mutate()}
              type="button"
            >
              {enrollMutation.isPending ? 'Préparation…' : 'Activer la double authentification'}
            </button>
          )}

          {!status.enabled && enrollment && (
            <div className="mt-5 space-y-5 border-t border-slate-100 pt-5">
              <ol className="list-decimal space-y-1 pl-5 text-sm leading-6 text-slate-600">
                <li>
                  Installez une application d’authentification : Google Authenticator, Microsoft
                  Authenticator, Aegis…
                </li>
                <li>Dans l’application, ajoutez un compte et scannez ce QR code.</li>
                <li>Saisissez le code à 6 chiffres qu’elle affiche.</li>
              </ol>
              <div className="flex flex-wrap items-center gap-6">
                <div className="rounded-lg border border-slate-200 p-2">
                  <QrCode
                    label="QR code à scanner avec l’application d’authentification"
                    value={enrollment.otpauthUri}
                  />
                </div>
                <div className="min-w-0 text-sm">
                  <p className="text-slate-500">Impossible de scanner ? Saisissez cette clé :</p>
                  <code className="mt-1 block break-all font-mono text-sm text-slate-950">
                    {groupSecret(enrollment.secret)}
                  </code>
                  <p className="mt-2 text-xs text-slate-500">
                    Ne la communiquez à personne : Tadbir ne vous la demandera jamais.
                  </p>
                </div>
              </div>
              <form className="flex flex-wrap items-end gap-2" onSubmit={submitConfirm}>
                <div>
                  <label className="block text-xs text-slate-500" htmlFor="totp-confirm">
                    Code affiché
                  </label>
                  <CodeInput id="totp-confirm" onChange={setCode} value={code} />
                </div>
                <button
                  className={primaryClass}
                  disabled={confirmMutation.isPending || code.length !== 6}
                  type="submit"
                >
                  {confirmMutation.isPending ? 'Vérification…' : 'Confirmer'}
                </button>
                <button
                  className={secondaryClass}
                  onClick={() => {
                    setEnrollment(null)
                    setCode('')
                    confirmMutation.reset()
                  }}
                  type="button"
                >
                  Annuler
                </button>
              </form>
            </div>
          )}

          {status.enabled && !disabling && (
            <button
              className={`mt-4 ${secondaryClass}`}
              onClick={() => {
                setDisabling(true)
                setCode('')
                setMessage(undefined)
              }}
              type="button"
            >
              Désactiver
            </button>
          )}

          {status.enabled && disabling && (
            <form
              className="mt-5 flex flex-wrap items-end gap-2 border-t border-slate-100 pt-5"
              onSubmit={submitDisable}
            >
              <div>
                <label className="block text-xs text-slate-500" htmlFor="totp-disable">
                  Code actuel de votre application
                </label>
                <CodeInput id="totp-disable" onChange={setCode} value={code} />
              </div>
              <button
                className={primaryClass}
                disabled={disableMutation.isPending || code.length !== 6}
                type="submit"
              >
                {disableMutation.isPending ? 'Vérification…' : 'Confirmer la désactivation'}
              </button>
              <button
                className={secondaryClass}
                onClick={() => {
                  setDisabling(false)
                  setCode('')
                  disableMutation.reset()
                }}
                type="button"
              >
                Annuler
              </button>
            </form>
          )}
        </>
      )}
    </div>
  )
}
