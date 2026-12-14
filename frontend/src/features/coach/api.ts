import { apiClient } from '../../api/client'
import type {
  AiBudgetPlan,
  Allocation,
  BudgetProfile,
  ConsentStatus,
  LockIntent,
  Page,
  Recommendation,
  SalaryProposal,
  Vault,
} from './types'

const coachPath = '/api/v1/coach'

export async function getBudgetProfile(): Promise<BudgetProfile> {
  const response = await apiClient.get<BudgetProfile>(`${coachPath}/profile`)
  return response.data
}

export async function saveBudgetProfile(input: {
  netMonthlyIncome: number
  needsRatio: number
  wantsRatio: number
  savingsRatio: number
}): Promise<BudgetProfile> {
  const response = await apiClient.put<BudgetProfile>(`${coachPath}/profile`, input)
  return response.data
}

export async function calculateAllocation(input: {
  netMonthlyIncome: number
  customNeedsRatio?: number
  customWantsRatio?: number
  customSavingsRatio?: number
}): Promise<Allocation> {
  const response = await apiClient.post<Allocation>(`${coachPath}/allocate`, input)
  return response.data
}

export async function detectSalary(): Promise<SalaryProposal> {
  const response = await apiClient.get<SalaryProposal>(`${coachPath}/salary/detect`)
  return response.data
}

export async function getRecommendations(page = 0): Promise<Page<Recommendation>> {
  const response = await apiClient.get<Page<Recommendation>>(`${coachPath}/recommendations`, {
    params: { page, size: 10 },
  })
  return response.data
}

export async function getVaults(): Promise<Vault[]> {
  const response = await apiClient.get<Vault[]>(`${coachPath}/vaults`)
  return response.data
}

export async function createVault(input: {
  vaultName: string
  vaultType: Vault['vaultType']
  targetAmount?: number
  autoTransferDate?: number
}): Promise<Vault> {
  const response = await apiClient.post<Vault>(`${coachPath}/vaults`, input)
  return response.data
}

export async function renameVault(vaultId: string, newVaultName: string): Promise<Vault> {
  const response = await apiClient.patch<Vault>(
    `${coachPath}/vaults/${encodeURIComponent(vaultId)}`,
    { newVaultName },
  )
  return response.data
}

export async function deleteVault(vaultId: string): Promise<void> {
  await apiClient.delete(`${coachPath}/vaults/${encodeURIComponent(vaultId)}`)
}

export async function createLockIntent(vaultId: string, amount: number): Promise<LockIntent> {
  const response = await apiClient.post<LockIntent>(
    `${coachPath}/vaults/${encodeURIComponent(vaultId)}/lock-intent`,
    { amount },
  )
  return response.data
}

export async function confirmVaultLock(
  vaultId: string,
  intentId: string,
  scaCode: string,
  idempotencyKey: string,
): Promise<{ transactionId: string; vaultId: string; transferredAmount: number }> {
  const response = await apiClient.post(
    `${coachPath}/vaults/${encodeURIComponent(vaultId)}/lock-confirm`,
    { intentId, scaCode },
    { headers: { 'Idempotency-Key': idempotencyKey } },
  )
  return response.data
}

export async function getConsent(): Promise<ConsentStatus> {
  const response = await apiClient.get<ConsentStatus>(`${coachPath}/me/consent`)
  return response.data
}

export async function updateConsent(input: {
  consented: boolean
  policyVersion: string
}): Promise<ConsentStatus> {
  const response = await apiClient.put<ConsentStatus>(`${coachPath}/me/consent`, input)
  return response.data
}

export async function exportCoachData(): Promise<unknown> {
  const response = await apiClient.get(`${coachPath}/me/export`)
  return response.data
}

export async function deleteCoachData(): Promise<void> {
  await apiClient.delete(`${coachPath}/me/data`)
}

export async function analyzeBudget(input: {
  categorizedExpenses: Record<string, number>
  userFinancialGoal?: string
}): Promise<AiBudgetPlan> {
  const response = await apiClient.post<AiBudgetPlan>(`${coachPath}/analyze-budget`, input, {
    timeout: 35_000,
  })
  return response.data
}

/** Double authentification par application d'authentification (TOTP). */
export type TotpStatus = { available: boolean; enabled: boolean; pending: boolean }
export type TotpEnrollment = { secret: string; otpauthUri: string }

export async function getTotpStatus(): Promise<TotpStatus> {
  const response = await apiClient.get<TotpStatus>(`${coachPath}/sca/totp`)
  return response.data
}

export async function startTotpEnrollment(): Promise<TotpEnrollment> {
  const response = await apiClient.post<TotpEnrollment>(`${coachPath}/sca/totp/enroll`)
  return response.data
}

export async function confirmTotpEnrollment(code: string): Promise<TotpStatus> {
  const response = await apiClient.post<TotpStatus>(`${coachPath}/sca/totp/confirm`, { code })
  return response.data
}

export async function disableTotp(code: string): Promise<TotpStatus> {
  const response = await apiClient.post<TotpStatus>(`${coachPath}/sca/totp/disable`, { code })
  return response.data
}
