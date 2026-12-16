import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../../api/errors'
import type { Account } from '../accounts/types'
import * as api from './accountsApi'
import { AdminAccountCard } from './AdminAccountsPage'

vi.mock('./accountsApi', async (orig) => ({
  ...(await orig<typeof import('./accountsApi')>()),
  updateAccountStatus: vi.fn(),
  createAccountMovement: vi.fn(),
}))

const base: Account = {
  id: 'acc-1',
  accountNumber: 'FR7630006000011234567890189',
  customerId: 'cust-1',
  accountType: 'CHECKING',
  balance: 3_000,
  currency: 'MAD',
  status: 'ACTIVE',
  createdAt: '2026-12-01T10:00:00Z',
}

function renderCard(account: Account) {
  const client = new QueryClient({ defaultOptions: { mutations: { retry: false } } })
  return render(
    <QueryClientProvider client={client}>
      <AdminAccountCard account={account} />
    </QueryClientProvider>,
  )
}

afterEach(() => {
  cleanup()
  vi.clearAllMocks()
})

describe('AdminAccountCard', () => {
  it('affiche le vrai statut du compte', () => {
    renderCard({ ...base, status: 'BLOCKED' })
    expect(screen.getByTestId('statut-actuel').textContent).toContain('Bloqué')
    expect(screen.getByText(/aucun argent ne peut entrer ni sortir/)).toBeTruthy()
  })

  it('ne propose pas la clôture tant que le solde n’est pas à zéro', () => {
    renderCard(base)
    const closed = screen.getByRole('option', { name: 'CLOSED (solde ≠ 0)' }) as HTMLOptionElement
    expect(closed.disabled).toBe(true)
  })

  it('explique un refus de clôture et revient au vrai statut', async () => {
    vi.mocked(api.updateAccountStatus).mockRejectedValue(
      new ApiError(409, 'CONFLICT', 'cannot be closed because its balance is not zero'),
    )
    renderCard({ ...base, balance: 0.5 })
    // le solde affiché peut changer entre-temps : le serveur reste l'arbitre
    const select = screen.getByLabelText(/Statut/) as HTMLSelectElement
    fireEvent.change(select, { target: { value: 'BLOCKED' } })
    fireEvent.change(select, { target: { value: 'CLOSED' } })
    const option = screen.getByRole('option', { name: /CLOSED/ }) as HTMLOptionElement
    option.disabled = false
    fireEvent.change(select, { target: { value: 'CLOSED' } })
    fireEvent.click(screen.getByRole('button', { name: 'Mettre à jour' }))

    await waitFor(() => expect(screen.getByRole('alert').textContent).toContain('Clôture refusée'))
    expect(screen.getByRole('alert').textContent).toContain('reste « Actif »')
    expect(select.value).toBe('ACTIVE')
    expect(screen.getByTestId('statut-actuel').textContent).toContain('Actif')
  })

  it('bloque le compte et masque les dépôts et retraits', () => {
    renderCard({ ...base, status: 'BLOCKED' })
    expect(screen.getByText(/Dépôts et retraits impossibles/)).toBeTruthy()
    expect(screen.queryByRole('button', { name: 'Exécuter' })).toBeNull()
  })

  it('un compte clôturé ne peut plus changer de statut', () => {
    renderCard({ ...base, balance: 0, status: 'CLOSED' })
    expect((screen.getByLabelText(/Statut/) as HTMLSelectElement).disabled).toBe(true)
    expect((screen.getByRole('button', { name: 'Mettre à jour' }) as HTMLButtonElement).disabled).toBe(true)
  })
})
