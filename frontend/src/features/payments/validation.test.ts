import { describe, expect, it } from 'vitest'
import { transferSchema } from './validation'

const sepaTransfer = {
  type: 'SEPA',
  sourceIban: 'FR7630006000011234567890189',
  beneficiaryId: 'beneficiary-id',
  amount: '10000',
}

describe('transfer validation', () => {
  it('converts an allowed SEPA amount to a JSON number', () => {
    expect(transferSchema.parse(sepaTransfer).amount).toBe(10_000)
    expect(transferSchema.parse({ ...sepaTransfer, amount: '10,50' }).amount).toBe(10.5)
  })

  it('rejects SEPA amounts over the service limit and amounts with excess decimals', () => {
    expect(transferSchema.safeParse({ ...sepaTransfer, amount: '10000.01' }).success).toBe(false)
    expect(transferSchema.safeParse({ ...sepaTransfer, amount: '1.001' }).success).toBe(false)
  })
})
