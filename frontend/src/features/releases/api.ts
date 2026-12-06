import { apiClient } from '../../api/client'
import type { Release, ReleaseChannel, ReleaseUpload, UpdateCheck } from './types'

// Un APK pèse jusqu'à 150 Mo : pas de délai côté navigateur pour l'envoi et le téléchargement
// (le gateway borne déjà le transfert à 10 min, CONTRAT.md §4.8).
const NO_TIMEOUT = 0

export async function listReleases(): Promise<Release[]> {
  const response = await apiClient.get<Release[]>('/api/releases')
  return response.data
}

export async function uploadRelease(
  upload: ReleaseUpload,
  onProgress?: (percent: number) => void,
  signal?: AbortSignal,
): Promise<Release> {
  const form = new FormData()
  form.append('file', upload.file)
  form.append('channel', upload.channel)
  form.append('mandatory', String(upload.mandatory))
  const notes = upload.releaseNotes.trim()
  if (notes) form.append('releaseNotes', notes)

  const response = await apiClient.post<Release>('/api/releases', form, {
    timeout: NO_TIMEOUT,
    signal,
    onUploadProgress: (event) => {
      if (onProgress && event.total) onProgress(Math.round((event.loaded / event.total) * 100))
    },
  })
  return response.data
}

export async function publishRelease(id: string): Promise<Release> {
  const response = await apiClient.patch<Release>(`/api/releases/${encodeURIComponent(id)}/publish`)
  return response.data
}

export async function revokeRelease(id: string): Promise<Release> {
  const response = await apiClient.patch<Release>(`/api/releases/${encodeURIComponent(id)}/revoke`)
  return response.data
}

export async function getLatestRelease(channel: ReleaseChannel = 'STABLE'): Promise<Release> {
  const response = await apiClient.get<Release>('/api/releases/latest', { params: { channel } })
  return response.data
}

export async function checkForUpdate(
  versionCode: number,
  channel: ReleaseChannel = 'STABLE',
): Promise<UpdateCheck> {
  const response = await apiClient.get<UpdateCheck>('/api/releases/check-update', {
    params: { versionCode, channel },
  })
  return response.data
}

/**
 * Téléchargement authentifié : un simple lien <a href> n'enverrait pas le JWT, on passe donc par un Blob.
 */
export async function downloadRelease(
  release: Pick<Release, 'id' | 'versionName'>,
  onProgress?: (percent: number) => void,
): Promise<void> {
  const response = await apiClient.get<Blob>(
    `/api/releases/${encodeURIComponent(release.id)}/download`,
    {
      responseType: 'blob',
      timeout: NO_TIMEOUT,
      onDownloadProgress: (event) => {
        if (onProgress && event.total) onProgress(Math.round((event.loaded / event.total) * 100))
      },
    },
  )
  saveBlob(response.data, apkFileName(release.versionName))
}

/** Même règle que le service : versionName sûr, sinon un nom générique. */
export function apkFileName(versionName: string): string {
  return /^[A-Za-z0-9][A-Za-z0-9._+-]{0,49}$/.test(versionName)
    ? `neobank-${versionName}.apk`
    : 'neobank.apk'
}

function saveBlob(blob: Blob, fileName: string): void {
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = fileName
  link.rel = 'noopener'
  document.body.appendChild(link)
  link.click()
  link.remove()
  // Laisse au navigateur le temps de démarrer l'enregistrement avant de libérer la mémoire
  setTimeout(() => URL.revokeObjectURL(url), 30_000)
}
