import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../api/errors'
import { androidVersionLabel, isAndroidDevice } from './android'
import * as api from './api'
import { MobileAppPage } from './MobileAppPage'
import type { Release } from './types'

vi.mock('./api', () => ({
  getLatestRelease: vi.fn(),
  downloadRelease: vi.fn(),
}))

const latest: Release = {
  id: 'r-1',
  packageName: 'com.neobank.mobile',
  versionName: '1.3.0',
  versionCode: 13,
  channel: 'STABLE',
  minSdkVersion: 26,
  sizeBytes: 31 * 1024 * 1024,
  sha256: 'c'.repeat(64),
  signerCertSha256: 'd'.repeat(64),
  releaseNotes: 'Virements instantanés',
  mandatory: false,
  createdAt: '2026-12-05T10:00:00Z',
  publishedAt: '2026-12-06T10:00:00Z',
}

function renderPage() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false, retryDelay: 0 } },
  })
  return render(
    <QueryClientProvider client={queryClient}>
      <MobileAppPage />
    </QueryClientProvider>,
  )
}

afterEach(() => {
  cleanup()
  vi.clearAllMocks()
  vi.unstubAllEnvs()
})

describe('MobileAppPage', () => {
  it('shows the latest version, its fingerprint and the install guide', async () => {
    vi.mocked(api.getLatestRelease).mockResolvedValue(latest)
    renderPage()

    expect(await screen.findByText('1.3.0')).toBeTruthy()
    expect(screen.getByText(/31 Mo · Android 8\.0 ou plus récent/)).toBeTruthy()
    expect(screen.getByText('Virements instantanés')).toBeTruthy()
    expect(screen.getByText('c'.repeat(64))).toBeTruthy()
    expect(screen.getByRole('heading', { name: 'Installer l’application' })).toBeTruthy()
    expect(screen.getByText(/jamais de fichier d’installation par e-mail/)).toBeTruthy()
    expect(api.getLatestRelease).toHaveBeenCalledWith('STABLE')
  })

  it('offers a QR code to a network address the phone can reach', async () => {
    vi.stubEnv('VITE_PUBLIC_BASE_URL', 'http://192.168.1.116:5173')
    vi.mocked(api.getLatestRelease).mockResolvedValue(latest)
    renderPage()

    expect(
      await screen.findByRole('img', {
        name: 'QR code vers la page de téléchargement de l’application',
      }),
    ).toBeTruthy()
    expect(screen.getByText('http://192.168.1.116:5173/app')).toBeTruthy()
  })

  it('explains instead of showing a useless QR code on localhost', async () => {
    vi.stubEnv('VITE_PUBLIC_BASE_URL', '')
    vi.mocked(api.getLatestRelease).mockResolvedValue(latest)
    renderPage()

    expect((await screen.findByRole('note')).textContent).toMatch(/localhost/)
    expect(screen.queryByRole('img')).toBeNull()
  })

  it('downloads the APK', async () => {
    vi.mocked(api.getLatestRelease).mockResolvedValue(latest)
    vi.mocked(api.downloadRelease).mockResolvedValue()
    renderPage()

    fireEvent.click(await screen.findByRole('button', { name: 'Télécharger l’application' }))

    expect(await screen.findByText(/Téléchargement terminé/)).toBeTruthy()
    await waitFor(() => expect(vi.mocked(api.downloadRelease).mock.calls[0]?.[0]).toBe(latest))
  })

  it('explains when no version is published yet', async () => {
    vi.mocked(api.getLatestRelease).mockRejectedValue(
      new ApiError(404, 'NOT_FOUND', 'No published release'),
    )
    renderPage()

    expect(await screen.findByText(/pas encore disponible/)).toBeTruthy()
    expect(screen.queryByRole('alert')).toBeNull()
    // 404 = état normal : aucune nouvelle tentative
    expect(api.getLatestRelease).toHaveBeenCalledTimes(1)
  })

  it('reports other errors', async () => {
    vi.mocked(api.getLatestRelease).mockRejectedValue(
      new ApiError(503, 'SERVICE_UNAVAILABLE', 'down', 'trace-5678'),
    )
    renderPage()

    expect((await screen.findByRole('alert')).textContent).toMatch(/indisponible/)
    // Panne passagère : deux nouvelles tentatives avant d'afficher l'erreur
    expect(api.getLatestRelease).toHaveBeenCalledTimes(3)
  })
})

describe('Android helpers', () => {
  it('maps API levels to Android versions', () => {
    expect(androidVersionLabel(24)).toBe('Android 7.0 ou plus récent')
    expect(androidVersionLabel(35)).toBe('Android 15 ou plus récent')
    expect(androidVersionLabel(99)).toBe('Android (API 99) ou plus récent')
  })

  it('detects Android browsers', () => {
    expect(isAndroidDevice('Mozilla/5.0 (Linux; Android 14; Pixel 8) Chrome/131')).toBe(true)
    expect(isAndroidDevice('Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/131')).toBe(false)
  })
})
