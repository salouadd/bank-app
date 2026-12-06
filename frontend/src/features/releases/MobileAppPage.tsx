import { useState } from 'react'
import { useMutation, useQuery } from '@tanstack/react-query'
import { ApiError } from '../../api/errors'
import { ErrorBanner } from '../../components/ErrorBanner'
import { QrCode } from '../../components/QrCode'
import { formatBytes, formatDate } from '../../lib/format'
import { isLoopbackUrl, publicBaseUrl } from '../../lib/publicUrl'
import { androidVersionLabel, isAndroidDevice } from './android'
import { downloadRelease, getLatestRelease } from './api'
import type { Release } from './types'

/** Espace client : télécharger l'application Android (CONTRAT.md §4.8). */
export function MobileAppPage() {
  const latestQuery = useQuery({
    queryKey: ['latest-release'],
    queryFn: () => getLatestRelease('STABLE'),
    // 404 = aucune version publiée : ce n'est pas une panne, inutile de réessayer
    retry: (count, error) => !(error instanceof ApiError && error.status === 404) && count < 2,
  })
  const notPublished = latestQuery.error instanceof ApiError && latestQuery.error.status === 404

  return (
    <section>
      <p className="text-sm font-medium text-cyan-200">Application mobile</p>
      <h1 className="mt-2 text-3xl font-semibold tracking-tight">Tadbir sur votre téléphone</h1>
      <p className="mt-2 max-w-2xl text-sm text-slate-400">
        Retrouvez vos comptes, vos virements et votre coach financier dans l’application Android.
      </p>

      {latestQuery.isPending && <p className="mt-8 text-sm text-slate-400">Chargement…</p>}
      {notPublished && (
        <p className="mt-8 rounded-2xl border border-white/10 bg-white/[0.03] p-6 text-slate-300">
          L’application n’est pas encore disponible. Revenez bientôt.
        </p>
      )}
      {latestQuery.error && !notPublished && (
        <div className="mt-8">
          <ErrorBanner error={latestQuery.error} />
        </div>
      )}
      {latestQuery.data && <ReleaseDetails release={latestQuery.data} />}
    </section>
  )
}

function ReleaseDetails({ release }: { release: Release }) {
  const [progress, setProgress] = useState<number>()
  const [copied, setCopied] = useState(false)
  const onAndroid = isAndroidDevice()
  const appUrl = `${publicBaseUrl()}/app`
  const unreachableFromPhone = isLoopbackUrl(appUrl)
  const downloadMutation = useMutation({
    mutationFn: () => downloadRelease(release, setProgress),
    onSettled: () => setProgress(undefined),
  })

  async function copySha() {
    try {
      await navigator.clipboard.writeText(release.sha256)
      setCopied(true)
      setTimeout(() => setCopied(false), 2000)
    } catch {
      setCopied(false)
    }
  }

  return (
    <div className="mt-8 grid gap-6 lg:grid-cols-[minmax(0,1fr)_minmax(0,22rem)]">
      <article
        aria-label="Dernière version"
        className="rounded-2xl border border-white/10 bg-white/[0.03] p-6"
      >
        <div className="flex flex-wrap items-start justify-between gap-4">
          <div>
            <p className="text-sm text-slate-400">Dernière version</p>
            <p className="mt-1 text-2xl font-semibold tracking-tight">{release.versionName}</p>
            <p className="mt-2 text-xs text-slate-400">
              {release.publishedAt && `Publiée le ${formatDate(release.publishedAt)} · `}
              {formatBytes(release.sizeBytes)} · {androidVersionLabel(release.minSdkVersion)}
            </p>
          </div>
          <span className="rounded-full border border-white/10 px-2.5 py-1 text-xs text-slate-300">
            Android
          </span>
        </div>

        <button
          className="mt-6 w-full rounded-xl bg-cyan-300 px-4 py-3 text-sm font-semibold text-slate-950 hover:bg-cyan-200 disabled:opacity-60 sm:w-auto"
          disabled={downloadMutation.isPending}
          onClick={() => downloadMutation.mutate()}
          type="button"
        >
          {downloadMutation.isPending
            ? `Téléchargement${progress !== undefined ? ` ${progress} %` : '…'}`
            : 'Télécharger l’application'}
        </button>
        {downloadMutation.isSuccess && (
          <p className="mt-3 text-sm text-emerald-200" role="status">
            Téléchargement terminé. Ouvrez le fichier pour installer l’application.
          </p>
        )}
        {downloadMutation.error && (
          <div className="mt-4">
            <ErrorBanner error={downloadMutation.error} />
          </div>
        )}

        {release.releaseNotes && (
          <div className="mt-6">
            <h2 className="text-sm font-semibold">Nouveautés</h2>
            <p className="mt-2 whitespace-pre-line text-sm text-slate-300">
              {release.releaseNotes}
            </p>
          </div>
        )}

        <div className="mt-6 rounded-xl bg-white/5 p-4">
          <h2 className="text-sm font-semibold">Empreinte du fichier (SHA-256)</h2>
          <p className="mt-1 text-xs text-slate-400">
            Elle permet de vérifier que le fichier téléchargé n’a pas été modifié.
          </p>
          <p className="mt-2 break-all font-mono text-xs text-slate-300">{release.sha256}</p>
          <button
            className="mt-2 text-xs text-cyan-200 underline underline-offset-2"
            onClick={copySha}
            type="button"
          >
            {copied ? 'Empreinte copiée' : 'Copier l’empreinte'}
          </button>
        </div>
      </article>

      <aside className="space-y-6">
        {!onAndroid && (
          <div className="hidden rounded-2xl border border-white/10 bg-white/[0.03] p-6 md:block">
            <h2 className="text-sm font-semibold">Depuis votre téléphone</h2>
            <p className="mt-1 text-xs text-slate-400">
              Scannez ce code avec l’appareil photo de votre téléphone Android, connectez-vous, puis
              téléchargez l’application.
            </p>
            {unreachableFromPhone ? (
              <p className="mt-4 rounded-xl bg-amber-300/10 p-4 text-xs text-amber-100" role="note">
                Cette page est ouverte avec l’adresse « localhost », qu’un téléphone ne peut pas
                joindre. Ouvrez-la avec l’adresse réseau de l’ordinateur (par exemple
                http://192.168.1.20:5173) pour obtenir un QR code utilisable.
              </p>
            ) : (
              <>
                <div className="mt-4 inline-block rounded-xl bg-white p-2">
                  <QrCode
                    label="QR code vers la page de téléchargement de l’application"
                    value={appUrl}
                  />
                </div>
                <p className="mt-2 break-all font-mono text-xs text-slate-500">{appUrl}</p>
              </>
            )}
          </div>
        )}

        <div className="rounded-2xl border border-white/10 bg-white/[0.03] p-6">
          <h2 className="text-sm font-semibold">Installer l’application</h2>
          <ol className="mt-3 list-decimal space-y-2 pl-5 text-sm text-slate-300">
            <li>Téléchargez le fichier depuis cette page, sur votre téléphone Android.</li>
            <li>Ouvrez-le depuis les notifications ou le dossier « Téléchargements ».</li>
            <li>
              Si Android le demande, autorisez votre navigateur à installer des applications («
              Sources inconnues »), uniquement le temps de l’installation.
            </li>
            <li>Lancez Tadbir et connectez-vous avec vos identifiants habituels.</li>
          </ol>
        </div>

        <div className="rounded-2xl border border-amber-300/20 bg-amber-300/10 p-6">
          <h2 className="text-sm font-semibold text-amber-200">Votre sécurité</h2>
          <p className="mt-2 text-sm text-amber-100">
            Téléchargez l’application uniquement depuis cet espace sécurisé. Tadbir ne vous enverra
            jamais de fichier d’installation par e-mail, SMS ou messagerie.
          </p>
        </div>
      </aside>
    </div>
  )
}
