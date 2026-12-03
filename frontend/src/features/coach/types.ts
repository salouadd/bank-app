export type BudgetProfile = {
  profileId: string
  userId: string
  netMonthlyIncome: number
  needsRatio: number
  wantsRatio: number
  savingsRatio: number
  version: number | null
  lastUpdated: string | null
}

export type Allocation = {
  netMonthlyIncome: number
  needsAllocation: number
  wantsAllocation: number
  savingsAllocation: number
  roundingAdjustment: number
  appliedNeedsRatio: number
  appliedWantsRatio: number
  appliedSavingsRatio: number
}

export type VaultType = 'FIXED_EXPENSES' | 'SAVINGS' | 'GOAL'

export type Vault = {
  id: string
  vaultName: string
  vaultType: VaultType
  targetAmount: number | null
  currentBalance: number
  autoTransferDate: number | null
  hasCardLinked: boolean
}

export type LockIntent = {
  intentId: string
  vaultId: string
  amount: number
  scaChallengeMethod: string
  expiresAt: string
}

export type ConsentStatus = {
  consented: boolean
  policyVersion: string
  consentedAt: string | null
  revokedAt: string | null
}

export type Recommendation = {
  id: string
  summary: string
  potentialMonthlySavings: number
  detailsPayload: string
  createdAt: string
}

export type Page<T> = {
  content: T[]
  number: number
  size: number
  totalElements: number
  totalPages: number
}

export type SalaryProposal = {
  salaryDetected: boolean
  detectedSalary: {
    employerOrSource: string
    estimatedSalary: number
    lastPaymentDate: string
    confidenceScore: number
    historicalDates: string[]
  } | null
  suggestedAllocation: Allocation | null
  message: string
}

export type AiBudgetPlan = {
  coachSummary: string
  verifiedAdvices: {
    category: string
    adviceType: string
    currentSpending: number
    potentialSavings: number
    actionableTip: string
  }[]
  activeSubscriptions: string[]
  potentialMonthlySavings: number
}
