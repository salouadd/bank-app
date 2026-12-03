import { apiClient } from '../../api/client'
import type { Account } from '../accounts/types'

export async function getAllAccounts(): Promise<Account[]> {
  const response = await apiClient.get<Account[]>('/api/accounts')
  return response.data
}

export async function createAccount(input: {
  accountNumber: string
  customerId: string
  accountType: Account['accountType']
  currency: Account['currency']
}): Promise<Account> {
  const response = await apiClient.post<Account>('/api/accounts', input)
  return response.data
}

export async function updateAccountStatus(
  accountId: string,
  status: Account['status'],
): Promise<Account> {
  const response = await apiClient.patch<Account>(
    `/api/accounts/${encodeURIComponent(accountId)}/status`,
    { status },
  )
  return response.data
}

export async function createAccountMovement(
  accountId: string,
  action: 'deposit' | 'withdraw',
  input: { amount: number; description: string },
  idempotencyKey: string,
): Promise<void> {
  await apiClient.post(`/api/accounts/${encodeURIComponent(accountId)}/${action}`, input, {
    headers: { 'Idempotency-Key': idempotencyKey },
  })
}
