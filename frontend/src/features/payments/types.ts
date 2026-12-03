export type Beneficiary = {
  id: string
  name: string
  iban: string
  bic: string | null
}

export type TransferType = 'INTERNAL' | 'SEPA' | 'INSTANT'
export type TransferStatus = 'PENDING' | 'COMPLETED' | 'FAILED'

export type Transfer = {
  id: string
  status: TransferStatus
  type: TransferType
  sourceIban: string
  destinationIban: string
  amount: number
  currency: string
  reference: string | null
  failureReason: string | null
  createdAt: string
}

export type TransferInput = {
  type: TransferType
  sourceIban: string
  destinationIban?: string
  beneficiaryId?: string
  amount: number
  reference?: string
}
