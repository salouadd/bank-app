import { apiClient } from '../../api/client'
import type {
  Account,
  AccountBalance,
  Dashboard,
  Page,
  Transaction,
  TransactionFilters,
} from './types'

export async function getMyAccounts(): Promise<Account[]> {
  const response = await apiClient.get<Account[]>('/api/accounts/me')
  return response.data
}

export async function getAccountBalance(accountId: string): Promise<AccountBalance> {
  const response = await apiClient.get<AccountBalance>(
    `/api/accounts/${encodeURIComponent(accountId)}/balance`,
  )
  return response.data
}

export async function getDashboard(accountId: string): Promise<Dashboard> {
  const response = await apiClient.get<Dashboard>(`/api/dashboard/${encodeURIComponent(accountId)}`)
  return response.data
}

export async function getAccountTransactions(
  accountId: string,
  filters: TransactionFilters,
): Promise<Page<Transaction>> {
  const response = await apiClient.get<Page<Transaction>>(
    `/api/v2/accounts/${encodeURIComponent(accountId)}/transactions`,
    { params: filters },
  )
  return response.data
}
