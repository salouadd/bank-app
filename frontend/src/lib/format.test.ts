import { describe, expect, it } from 'vitest'
import { formatIban, formatMoney, maskIban } from './format'

describe('display formatting', () => {
  it('formats currency with the French locale', () => {
    expect(formatMoney(1234.5, 'EUR')).toMatch(/1\s234,50\s€/)
  })

  it('groups IBANs and masks account numbers in lists', () => {
    const iban = 'FR7612345678901234567890123'
    expect(formatIban(iban)).toBe('FR76 1234 5678 9012 3456 7890 123')
    expect(maskIban(iban)).toBe('FR76 •••• •••• 0123')
  })
})
