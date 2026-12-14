import { useState, type ReactNode } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { ErrorBanner } from '../../components/ErrorBanner'
import { useAuth } from '../../auth/useAuth'
import { formatDate } from '../../lib/format'
import { useTheme } from '../../theme/useTheme'
import type { ThemePreference } from '../../theme/theme'
import { getCurrentUser } from '../auth/api'
import { TwoFactorSection } from './TwoFactorSection'

const themeOptions: { value: ThemePreference; label: string; hint: string }[] = [
  { value: 'light', label: 'Clair', hint: 'Fond clair, idéal en journée' },
  { value: 'dark', label: 'Sombre', hint: 'Fond sombre, plus doux le soir' },
  { value: 'system', label: 'Système', hint: 'Suit le réglage de votre appareil' },
]

const roleLabel: Record<string, string> = { ROLE_USER: 'Client', ROLE_ADMIN: 'Administrateur' }
const statusLabel: Record<string, string> = {
  ACTIVE: 'Actif',
  PENDING_KYC: 'Vérification d’identité en attente',
  SUSPENDED: 'Suspendu',
}

function Section({
  title,
  description,
  children,
}: {
  title: string
  description: string
  children: ReactNode
}) {
  return (
    <section className="grid gap-4 border-t border-slate-200 py-8 md:grid-cols-[16rem_1fr] md:gap-10">
      <div>
        <h2 className="font-semibold text-slate-950">{title}</h2>
        <p className="mt-1 text-sm leading-6 text-slate-500">{description}</p>
      </div>
      <div>{children}</div>
    </section>
  )
}

function Row({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="flex flex-wrap items-baseline justify-between gap-x-6 gap-y-1 py-3">
      <dt className="text-sm text-slate-500">{label}</dt>
      <dd className="text-sm font-medium text-slate-950">{children}</dd>
    </div>
  )
}

export function SettingsPage() {
  const { user, logout } = useAuth()
  const { preference, setPreference } = useTheme()
  const profileQuery = useQuery({ queryKey: ['current-user'], queryFn: getCurrentUser })
  const [copied, setCopied] = useState(false)
  const profile = profileQuery.data
  const isAdmin = user?.role === 'ROLE_ADMIN'

  async function copyId() {
    if (!profile) return
    try {
      await navigator.clipboard.writeText(profile.id)
      setCopied(true)
      window.setTimeout(() => setCopied(false), 2000)
    } catch {
      // presse-papiers refusé par le navigateur : l'identifiant reste sélectionnable à la main
    }
  }

  return (
    <div className="max-w-4xl">
      <h1 className="text-3xl font-semibold tracking-tight text-slate-950">Paramètres</h1>
      <p className="mt-2 text-sm text-slate-500">Apparence, profil et sécurité de votre espace.</p>

      <div className="mt-8">
        <Section
          description="Choisissez l’apparence de l’application sur cet appareil."
          title="Apparence"
        >
          <fieldset>
            <legend className="sr-only">Thème</legend>
            <div className="grid gap-3 sm:grid-cols-3">
              {themeOptions.map((option) => {
                const selected = preference === option.value
                return (
                  <label
                    className={`cursor-pointer rounded-xl border p-4 transition ${
                      selected
                        ? 'border-indigo-700 bg-indigo-50'
                        : 'border-slate-200 bg-white hover:bg-slate-50'
                    }`}
                    key={option.value}
                  >
                    <input
                      checked={selected}
                      className="sr-only"
                      name="theme"
                      onChange={() => setPreference(option.value)}
                      type="radio"
                      value={option.value}
                    />
                    <ThemePreview kind={option.value} />
                    <span className="mt-3 block text-sm font-medium text-slate-950">
                      {option.label}
                    </span>
                    <span className="mt-0.5 block text-xs text-slate-500">{option.hint}</span>
                  </label>
                )
              })}
            </div>
          </fieldset>
        </Section>

        <Section
          description="Informations de votre compte Tadbir. Pour les modifier, contactez votre conseiller."
          title="Profil"
        >
          {profileQuery.error && <ErrorBanner error={profileQuery.error} />}
          {profileQuery.isPending && <p className="text-sm text-slate-500">Chargement…</p>}
          {profile && (
            <dl className="divide-y divide-slate-100 rounded-xl border border-slate-200 bg-white px-5">
              <Row label="Nom">
                {[profile.firstName, profile.lastName].filter(Boolean).join(' ') || '—'}
              </Row>
              <Row label="Adresse e-mail">{profile.email}</Row>
              <Row label="Rôle">{roleLabel[profile.role] ?? profile.role}</Row>
              <Row label="Statut">{statusLabel[profile.status] ?? profile.status}</Row>
              <Row label="Membre depuis">{formatDate(profile.createdAt)}</Row>
              <Row label="Identifiant client">
                <span className="flex items-center gap-2">
                  <code className="font-mono text-xs text-slate-600">{profile.id}</code>
                  <button
                    className="rounded-md border border-slate-200 px-2 py-1 text-xs text-slate-700 hover:bg-slate-50"
                    onClick={copyId}
                    type="button"
                  >
                    {copied ? 'Copié' : 'Copier'}
                  </button>
                </span>
              </Row>
            </dl>
          )}
        </Section>

        <Section description="Votre session et l’accès à votre compte." title="Sécurité">
          <dl className="divide-y divide-slate-100 rounded-xl border border-slate-200 bg-white px-5">
            <Row label="Session en cours">
              {user ? `expire le ${formatDate(new Date(user.exp * 1000).toISOString())}` : '—'}
            </Row>
            <Row label="Mot de passe">
              <span className="font-normal text-slate-500">Modification bientôt disponible</span>
            </Row>
          </dl>
          <button
            className="mt-4 rounded-lg border border-slate-200 bg-white px-4 py-2.5 text-sm font-medium text-slate-700 hover:bg-slate-50"
            onClick={() => logout()}
            type="button"
          >
            Se déconnecter
          </button>
        </Section>

        {!isAdmin && (
          <Section
            description="Un code de votre téléphone, en plus du mot de passe, pour les opérations sensibles."
            title="Double authentification"
          >
            <TwoFactorSection />
          </Section>
        )}

        {!isAdmin && (
          <Section
            description="Consentement à l’analyse IA, export et effacement de vos données."
            title="Confidentialité"
          >
            <p className="text-sm leading-6 text-slate-600">
              Ces réglages se trouvent dans le Coach financier, où l’analyse IA est utilisée.
            </p>
            <Link
              className="mt-3 inline-block text-sm font-medium text-indigo-700 hover:underline"
              to="/coach"
            >
              Gérer mes données dans le Coach →
            </Link>
          </Section>
        )}
      </div>
    </div>
  )
}

// Miniature de l'interface dans chaque thème (Système = moitié claire, moitié sombre)
function ThemePreview({ kind }: { kind: ThemePreference }) {
  const light = (
    <div className="h-full w-full bg-[#f3f4f6] p-1.5">
      <div className="h-1.5 w-8 rounded-sm bg-[#1b1612]" />
      <div className="mt-1.5 h-6 rounded bg-[#ffffff] ring-1 ring-[#e1e4eb]" />
    </div>
  )
  const dark = (
    <div className="h-full w-full bg-[#0f1115] p-1.5">
      <div className="h-1.5 w-8 rounded-sm bg-[#f4efe6]" />
      <div className="mt-1.5 h-6 rounded bg-[#171a21] ring-1 ring-[#2a2f3a]" />
    </div>
  )
  return (
    <span aria-hidden="true" className="flex h-14 overflow-hidden rounded-lg">
      {kind === 'light' && light}
      {kind === 'dark' && dark}
      {kind === 'system' && (
        <>
          <span className="w-1/2 overflow-hidden">{light}</span>
          <span className="w-1/2 overflow-hidden">{dark}</span>
        </>
      )}
    </span>
  )
}
