import { apiClient } from '../../api/client'
import type { Beneficiary, Transfer, TransferInput } from './types'

export async function getBeneficiaries(): Promise<Beneficiary[]> {
  const response = await apiClient.get<Beneficiary[]>('/api/payments/beneficiaries')
  return response.data
}

export async function createBeneficiary(input: {
  name: string
  iban: string
  bic?: string
}): Promise<Beneficiary> {
  const response = await apiClient.post<Beneficiary>('/api/payments/beneficiaries', input)
  return response.data
}

export async function createTransfer(
  input: TransferInput,
  idempotencyKey: string,
): Promise<Transfer> {
  const body =
    input.type === 'INTERNAL'
      ? {
          sourceIban: input.sourceIban,
          destinationIban: input.destinationIban,
          amount: input.amount,
          reference: input.reference,
        }
      : {
          sourceIban: input.sourceIban,
          beneficiaryId: input.beneficiaryId,
          amount: input.amount,
          reference: input.reference,
        }
  const route = {
    INTERNAL: '/api/payments/transfers/internal',
    SEPA: '/api/payments/transfers/sepa',
    INSTANT: '/api/payments/transfers/instant',
  }[input.type]

  const response = await apiClient.post<Transfer>(route, body, {
    headers: { 'Idempotency-Key': idempotencyKey },
  })
  return response.data
}

export async function getTransfers(): Promise<Transfer[]> {
  const response = await apiClient.get<Transfer[]>('/api/payments/transfers')
  return response.data
}

export async function getTransfer(transferId: string): Promise<Transfer> {
  const response = await apiClient.get<Transfer>(
    `/api/payments/transfers/${encodeURIComponent(transferId)}`,
  )
  return response.data
}
