import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../api/errors'
import * as api from '../releases/api'
import type { Release } from '../releases/types'
import { AdminReleasesPage } from './AdminReleasesPage'

vi.mock('../releases/api', () => ({
  listReleases: vi.fn(),
  uploadRelease: vi.fn(),
  publishRelease: vi.fn(),
  revokeRelease: vi.fn(),
  downloadRelease: vi.fn(),
}))

const draft: Release = {
  id: 'r-2',
  packageName: 'com.neobank.mobile',
  versionName: '1.1.0',
  versionCode: 11,
  channel: 'STABLE',
  minSdkVersion: 24,
  sizeBytes: 20 * 1024 * 1024,
  sha256: 'a'.repeat(64),
  signerCertSha256: 'b'.repeat(64),
  releaseNotes: 'Nouveau tableau de bord',
  mandatory: true,
  createdAt: '2026-12-06T10:00:00Z',
  status: 'DRAFT',
  downloadCount: 0,
}
const published: Release = {
  ...draft,
  id: 'r-1',
  versionName: '1.0.0',
  versionCode: 10,
  mandatory: false,
  releaseNotes: undefined,
  status: 'PUBLISHED',
  publishedAt: '2026-12-01T10:00:00Z',
  downloadCount: 42,
}

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={queryClient}>
      <AdminReleasesPage />
    </QueryClientProvider>,
  )
}

function apk(name = 'app-release.apk'): File {
  return new File([new Uint8Array([0x50, 0x4b, 3, 4])], name, {
    type: 'application/vnd.android.package-archive',
  })
}

beforeEach(() => {
  vi.mocked(api.listReleases).mockResolvedValue([draft, published])
})

afterEach(() => {
  cleanup()
  vi.clearAllMocks()
})

describe('AdminReleasesPage', () => {
  it('lists releases with their status, flags and statistics', async () => {
    renderPage()

    const draftCard = await screen.findByRole('article', { name: 'Version 1.1.0' })
    expect(within(draftCard).getByText('Brouillon')).toBeTruthy()
    expect(within(draftCard).getByText('Obligatoire')).toBeTruthy()
    expect(within(draftCard).getByText('Nouveau tableau de bord')).toBeTruthy()
    expect(within(draftCard).getByRole('button', { name: 'Publier' })).toBeTruthy()

    const publishedCard = screen.getByRole('article', { name: 'Version 1.0.0' })
    expect(within(publishedCard).getByText('Publiée')).toBeTruthy()
    expect(within(publishedCard).getByText(/42 téléchargements/)).toBeTruthy()
    expect(within(publishedCard).queryByRole('button', { name: 'Publier' })).toBeNull()
  })

  it('publishes a draft only after confirmation', async () => {
    vi.mocked(api.publishRelease).mockResolvedValue({ ...draft, status: 'PUBLISHED' })
    const confirm = vi.spyOn(window, 'confirm').mockReturnValueOnce(false).mockReturnValueOnce(true)
    renderPage()
    const card = await screen.findByRole('article', { name: 'Version 1.1.0' })

    fireEvent.click(within(card).getByRole('button', { name: 'Publier' }))
    expect(api.publishRelease).not.toHaveBeenCalled()

    fireEvent.click(within(card).getByRole('button', { name: 'Publier' }))
    await waitFor(() => expect(vi.mocked(api.publishRelease).mock.calls[0]?.[0]).toBe('r-2'))
    expect(confirm).toHaveBeenCalledTimes(2)
  })

  it('refuses a non-APK file without calling the server', async () => {
    renderPage()
    const form = screen.getByRole('form', { name: 'Envoyer un APK' })

    fireEvent.change(within(form).getByLabelText('Fichier APK'), {
      target: { files: [apk('photo.png')] },
    })
    fireEvent.click(within(form).getByRole('button', { name: 'Envoyer l’APK' }))

    expect((await within(form).findByRole('alert')).textContent).toMatch(/\.apk/)
    expect(api.uploadRelease).not.toHaveBeenCalled()
  })

  it('uploads an APK with its options and confirms the draft', async () => {
    vi.mocked(api.uploadRelease).mockResolvedValue({
      ...draft,
      versionName: '1.2.0',
      versionCode: 12,
    })
    renderPage()
    const form = screen.getByRole('form', { name: 'Envoyer un APK' })
    const file = apk()

    fireEvent.change(within(form).getByLabelText('Fichier APK'), { target: { files: [file] } })
    fireEvent.change(within(form).getByLabelText('Canal'), { target: { value: 'BETA' } })
    fireEvent.click(within(form).getByLabelText('Mise à jour obligatoire'))
    fireEvent.change(within(form).getByLabelText('Notes de version'), {
      target: { value: 'Corrections' },
    })
    fireEvent.click(within(form).getByRole('button', { name: 'Envoyer l’APK' }))

    expect(
      (await within(form).findByText(/Version 1.2.0 \(12\) enregistrée en brouillon/)).textContent,
    ).toBeTruthy()
    expect(vi.mocked(api.uploadRelease).mock.calls[0]?.[0]).toEqual({
      file,
      channel: 'BETA',
      mandatory: true,
      releaseNotes: 'Corrections',
    })
  })

  it('shows why the server rejected the APK', async () => {
    vi.mocked(api.uploadRelease).mockRejectedValue(
      new ApiError(
        422,
        'INVALID_APK',
        'APK is not signed with a trusted certificate',
        'trace-1234',
      ),
    )
    renderPage()
    const form = screen.getByRole('form', { name: 'Envoyer un APK' })

    fireEvent.change(within(form).getByLabelText('Fichier APK'), { target: { files: [apk()] } })
    fireEvent.click(within(form).getByRole('button', { name: 'Envoyer l’APK' }))

    expect(await within(form).findByText(/refusé par le contrôle de sécurité/)).toBeTruthy()
    expect(within(form).getByText('APK is not signed with a trusted certificate')).toBeTruthy()
  })
})
