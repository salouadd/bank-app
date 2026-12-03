export type Account = {
  id: string
  accountNumber: string
  customerId: string
  accountType: 'CHECKING' | 'SAVINGS'
  balance: number
  currency: 'MAD' | 'EUR' | 'USD'
  status: 'ACTIVE' | 'BLOCKED' | 'CLOSED'
  createdAt: string
}

export type AccountBalance = {
  accountId: string
  balance: number
  currency: Account['currency']
}

export type Transaction = {
  id: string
  accountId: string
  transactionType: 'DEPOSIT' | 'WITHDRAWAL' | 'TRANSFER_DEBIT' | 'TRANSFER_CREDIT'
  amount: number
  description: string | null
  transferReference: string | null
  createdAt: string
}

export type Page<T> = {
  content: T[]
  number: number
  size: number
  totalElements: number
  totalPages: number
  first: boolean
  last: boolean
}

export type Dashboard = {
  accountId: string
  balance: AccountBalance | null
  transactions: Page<Transaction> | null
  notifications: unknown[] | null
  degraded: string[]
}

export type TransactionFilters = {
  page: number
  size: number
  type?: Transaction['transactionType']
  from?: string
  to?: string
}
