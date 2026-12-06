import { useId, useRef, useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ApiError } from '../../api/errors'
import { ErrorBanner } from '../../components/ErrorBanner'
import { formatBytes, formatDate } from '../../lib/format'
import {
  downloadRelease,
  listReleases,
  publishRelease,
  revokeRelease,
  uploadRelease,
} from '../releases/api'
import type { Release, ReleaseChannel, ReleaseStatus } from '../releases/types'
import { MAX_RELEASE_NOTES, validateApkFile, validateReleaseNotes } from '../releases/validation'

const fieldClass =
  'w-full rounded-xl border border-white/10 bg-slate-950/70 px-4 py-3 text-sm text-white outline-none focus:border-cyan-300/70 focus:ring-2 focus:ring-cyan-300/15'
const buttonClass =
  'rounded-xl bg-cyan-300 px-4 py-2.5 text-sm font-semibold text-slate-950 hover:bg-cyan-200 disabled:opacity-60'
const secondaryButtonClass =
  'rounded-xl border border-white/10 px-4 py-2.5 text-sm text-slate-200 hover:bg-white/5 disabled:opacity-60'

const releasesKey = ['admin-releases']

/**
 * Le serveur explique précisément pourquoi un APK est refusé (signature, package, versionCode...) :
 * pour l'admin, ce détail compte plus que le message générique du code d'erreur.
 */
function serverDetail(error: unknown): string | undefined {
  return error instanceof ApiError && (error.code === 'INVALID_APK' || error.code === 'CONFLICT')
    ? error.message
    : undefined
}

function MutationError({ error }: { error: unknown }) {
  const detail = serverDetail(error)
  return (
    <div className="space-y-2">
      <ErrorBanner error={error} />
      {detail && (
        <p className="break-words px-1 text-xs text-slate-400">
          Détail du serveur : <span className="font-mono">{detail}</span>
        </p>
      )}
    </div>
  )
}

export function AdminReleasesPage() {
  const releasesQuery = useQuery({ queryKey: releasesKey, queryFn: listReleases })

  return (
    <section>
      <p className="text-sm font-medium text-amber-200">Administration</p>
      <h1 className="mt-2 text-3xl font-semibold tracking-tight">Application mobile</h1>
      <p className="mt-2 max-w-3xl text-sm text-slate-400">
        Envoyez un APK signé : il est contrôlé puis enregistré en brouillon. Téléchargez-le pour le
        tester, puis publiez-le pour le rendre disponible aux clients.
      </p>

      <UploadForm />

      <h2 className="mt-10 text-lg font-semibold">Versions</h2>
      {releasesQuery.error && (
        <div className="mt-4">
          <ErrorBanner error={releasesQuery.error} />
        </div>
      )}
      {releasesQuery.isPending && <p className="mt-4 text-sm text-slate-400">Chargement…</p>}
      {releasesQuery.data?.length === 0 && (
        <p className="mt-4 rounded-xl border border-white/10 p-5 text-sm text-slate-400">
          Aucune version envoyée pour l’instant.
        </p>
      )}
      <div className="mt-4 space-y-3">
        {releasesQuery.data?.map((release) => (
          <ReleaseCard key={release.id} release={release} />
        ))}
      </div>
    </section>
  )
}

function UploadForm() {
  const queryClient = useQueryClient()
  const fileInput = useRef<HTMLInputElement>(null)
  const notesId = useId()
  const abort = useRef<AbortController | null>(null)
  const [file, setFile] = useState<File | null>(null)
  const [channel, setChannel] = useState<ReleaseChannel>('STABLE')
  const [mandatory, setMandatory] = useState(false)
  const [releaseNotes, setReleaseNotes] = useState('')
  const [progress, setProgress] = useState(0)
  const [formError, setFormError] = useState<string>()
  const [uploaded, setUploaded] = useState<Release>()
  const [cancelled, setCancelled] = useState(false)

  const uploadMutation = useMutation({
    mutationFn: () => {
      if (!file) throw new Error('Fichier manquant')
      abort.current = new AbortController()
      return uploadRelease(
        { file, channel, mandatory, releaseNotes },
        setProgress,
        abort.current.signal,
      )
    },
    onSuccess: async (release) => {
      setUploaded(release)
      setFile(null)
      setReleaseNotes('')
      setMandatory(false)
      if (fileInput.current) fileInput.current.value = ''
      await queryClient.invalidateQueries({ queryKey: releasesKey })
    },
    onSettled: () => {
      abort.current = null
    },
  })

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const error = validateApkFile(file) ?? validateReleaseNotes(releaseNotes)
    setFormError(error)
    if (error) return
    setUploaded(undefined)
    setCancelled(false)
    setProgress(0)
    uploadMutation.mutate()
  }

  return (
    <form
      aria-label="Envoyer un APK"
      className="mt-6 grid gap-4 rounded-2xl border border-white/10 bg-white/[0.03] p-6 md:grid-cols-2"
      onSubmit={submit}
    >
      <div className="md:col-span-2">
        <h2 className="text-lg font-semibold">Envoyer une nouvelle version</h2>
        <p className="mt-1 text-sm text-slate-400">
          150 Mo maximum. L’APK doit être signé avec le certificat de confiance de la banque et
          avoir un versionCode supérieur à toutes les versions déjà envoyées.
        </p>
      </div>

      {formError && (
        <p className="text-sm text-rose-300 md:col-span-2" role="alert">
          {formError}
        </p>
      )}
      {uploadMutation.error && !cancelled && (
        <div className="md:col-span-2">
          <MutationError error={uploadMutation.error} />
        </div>
      )}
      {cancelled && (
        <p className="text-sm text-slate-400 md:col-span-2" role="status">
          Envoi interrompu.
        </p>
      )}
      {uploaded && (
        <p
          className="rounded-xl bg-emerald-300/10 px-4 py-3 text-sm text-emerald-200 md:col-span-2"
          role="status"
        >
          Version {uploaded.versionName} ({uploaded.versionCode}) enregistrée en brouillon.
        </p>
      )}

      <label className="text-sm text-slate-300 md:col-span-2">
        Fichier APK
        <input
          accept=".apk,application/vnd.android.package-archive"
          className={`${fieldClass} mt-2`}
          disabled={uploadMutation.isPending}
          onChange={(event) => {
            setFile(event.target.files?.[0] ?? null)
            setFormError(undefined)
          }}
          ref={fileInput}
          type="file"
        />
      </label>

      <label className="text-sm text-slate-300">
        Canal
        <select
          className={`${fieldClass} mt-2`}
          disabled={uploadMutation.isPending}
          onChange={(event) => setChannel(event.target.value as ReleaseChannel)}
          value={channel}
        >
          <option value="STABLE">Stable (tous les clients)</option>
          <option value="BETA">Bêta (testeurs)</option>
        </select>
      </label>

      <label className="flex items-center gap-3 self-end rounded-xl border border-white/10 px-4 py-3 text-sm text-slate-300">
        <input
          checked={mandatory}
          disabled={uploadMutation.isPending}
          onChange={(event) => setMandatory(event.target.checked)}
          type="checkbox"
        />
        Mise à jour obligatoire
      </label>

      <div className="text-sm text-slate-300 md:col-span-2">
        <label htmlFor={notesId}>Notes de version</label>
        <textarea
          aria-describedby={`${notesId}-count`}
          className={`${fieldClass} mt-2 min-h-24`}
          disabled={uploadMutation.isPending}
          id={notesId}
          maxLength={MAX_RELEASE_NOTES}
          onChange={(event) => setReleaseNotes(event.target.value)}
          placeholder="Nouveautés et corrections de cette version"
          value={releaseNotes}
        />
        <span className="mt-1 block text-right text-xs text-slate-500" id={`${notesId}-count`}>
          {releaseNotes.length} / {MAX_RELEASE_NOTES} caractères
        </span>
      </div>

      {uploadMutation.isPending && (
        <div className="md:col-span-2">
          <div
            aria-label="Progression de l’envoi"
            aria-valuemax={100}
            aria-valuemin={0}
            aria-valuenow={progress}
            className="h-2 overflow-hidden rounded-full bg-white/10"
            role="progressbar"
          >
            <div className="h-full bg-cyan-300 transition-all" style={{ width: `${progress}%` }} />
          </div>
          <p className="mt-2 text-xs text-slate-400">
            {progress < 100 ? `Envoi : ${progress} %` : 'Vérification de l’APK par le serveur…'}
          </p>
        </div>
      )}

      <div className="flex flex-wrap gap-2 md:col-span-2">
        <button className={buttonClass} disabled={uploadMutation.isPending} type="submit">
          {uploadMutation.isPending ? 'Envoi en cours…' : 'Envoyer l’APK'}
        </button>
        {uploadMutation.isPending && (
          <button
            className={secondaryButtonClass}
            onClick={() => {
              setCancelled(true)
              abort.current?.abort()
            }}
            type="button"
          >
            Annuler
          </button>
        )}
      </div>
    </form>
  )
}

const statusStyle: Record<ReleaseStatus, { label: string; className: string }> = {
  DRAFT: { label: 'Brouillon', className: 'bg-amber-300/10 text-amber-200' },
  PUBLISHED: { label: 'Publiée', className: 'bg-emerald-300/10 text-emerald-200' },
  REVOKED: { label: 'Révoquée', className: 'bg-rose-300/10 text-rose-200' },
}

function Badge({ className, children }: { className: string; children: string }) {
  return (
    <span className={`rounded-full px-2.5 py-1 text-xs font-medium ${className}`}>{children}</span>
  )
}

function ReleaseCard({ release }: { release: Release }) {
  const queryClient = useQueryClient()
  const [downloadProgress, setDownloadProgress] = useState<number>()
  const [copied, setCopied] = useState(false)
  const refresh = () => queryClient.invalidateQueries({ queryKey: releasesKey })
  const publishMutation = useMutation({ mutationFn: publishRelease, onSuccess: refresh })
  const revokeMutation = useMutation({ mutationFn: revokeRelease, onSuccess: refresh })
  const downloadMutation = useMutation({
    mutationFn: () => downloadRelease(release, setDownloadProgress),
    onSettled: () => setDownloadProgress(undefined),
  })
  const status = release.status ?? 'PUBLISHED'
  const busy = publishMutation.isPending || revokeMutation.isPending
  const error = publishMutation.error ?? revokeMutation.error ?? downloadMutation.error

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
    <article
      aria-label={`Version ${release.versionName}`}
      className="rounded-xl border border-white/10 bg-white/[0.03] p-5"
    >
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div className="min-w-0">
          <div className="flex flex-wrap items-center gap-2">
            <p className="font-semibold">
              {release.versionName}{' '}
              <span className="font-normal text-slate-400">· code {release.versionCode}</span>
            </p>
            <Badge className={statusStyle[status].className}>{statusStyle[status].label}</Badge>
            <Badge className="bg-white/10 text-slate-300">
              {release.channel === 'BETA' ? 'Bêta' : 'Stable'}
            </Badge>
            {release.mandatory && (
              <Badge className="bg-rose-300/10 text-rose-200">Obligatoire</Badge>
            )}
          </div>
          <p className="mt-2 text-xs text-slate-400">
            Envoyée le {formatDate(release.createdAt)}
            {release.publishedAt && ` · publiée le ${formatDate(release.publishedAt)}`} ·{' '}
            {formatBytes(release.sizeBytes)} · Android {release.minSdkVersion}+ (SDK) ·{' '}
            {release.downloadCount ?? 0} téléchargement{(release.downloadCount ?? 0) > 1 ? 's' : ''}
          </p>
          <button
            className="mt-1 max-w-full truncate text-left font-mono text-xs text-slate-500 hover:text-slate-300"
            onClick={copySha}
            title="Copier l’empreinte SHA-256 du fichier"
            type="button"
          >
            SHA-256 {release.sha256.slice(0, 16)}… {copied ? '· Copiée' : '· Copier'}
          </button>
          {release.releaseNotes && (
            <p className="mt-3 whitespace-pre-line text-sm text-slate-300">
              {release.releaseNotes}
            </p>
          )}
        </div>

        <div className="flex flex-wrap gap-2">
          {status !== 'REVOKED' && (
            <button
              className={secondaryButtonClass}
              disabled={downloadMutation.isPending}
              onClick={() => downloadMutation.mutate()}
              type="button"
            >
              {downloadMutation.isPending
                ? `Téléchargement${downloadProgress !== undefined ? ` ${downloadProgress} %` : '…'}`
                : 'Télécharger'}
            </button>
          )}
          {status === 'DRAFT' && (
            <button
              className="rounded-xl bg-emerald-300/10 px-4 py-2.5 text-sm font-medium text-emerald-200 hover:bg-emerald-300/20 disabled:opacity-60"
              disabled={busy}
              onClick={() => {
                if (
                  window.confirm(
                    `Publier la version ${release.versionName} ? Elle sera proposée à tous les clients du canal ${release.channel === 'BETA' ? 'bêta' : 'stable'}.`,
                  )
                )
                  publishMutation.mutate(release.id)
              }}
              type="button"
            >
              Publier
            </button>
          )}
          {status !== 'REVOKED' && (
            <button
              className="rounded-xl bg-rose-300/10 px-4 py-2.5 text-sm font-medium text-rose-200 hover:bg-rose-300/20 disabled:opacity-60"
              disabled={busy}
              onClick={() => {
                if (
                  window.confirm(
                    `Révoquer la version ${release.versionName} ? Elle ne sera plus téléchargeable. Cette action est définitive.`,
                  )
                )
                  revokeMutation.mutate(release.id)
              }}
              type="button"
            >
              Révoquer
            </button>
          )}
        </div>
      </div>
      {error && (
        <div className="mt-4">
          <MutationError error={error} />
        </div>
      )}
    </article>
  )
}
