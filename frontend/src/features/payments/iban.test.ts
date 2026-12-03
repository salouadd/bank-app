import { describe, expect, it } from 'vitest'
import { generateFrenchIban, isValidIban, normalizeIban } from './iban'

describe('IBAN validation', () => {
  it('normalizes whitespace and case', () => {
    expect(normalizeIban('gb82 west 1234 5698 7654 32')).toBe('GB82WEST12345698765432')
  })

  it('checks the IBAN checksum using modulo 97', () => {
    expect(isValidIban('GB82 WEST 1234 5698 7654 32')).toBe(true)
    expect(isValidIban('GB82 WEST 1234 5698 7654 31')).toBe(false)
  })
})

describe('French IBAN generation', () => {
  it('always produces a valid 27-character FR IBAN', () => {
    for (let i = 0; i < 200; i += 1) {
      const iban = generateFrenchIban()
      expect(iban).toMatch(/^FR\d{25}$/)
      expect(isValidIban(iban)).toBe(true)
    }
  })

  it('pads single-digit check digits', () => {
    const iban = generateFrenchIban(() => 0)
    expect(iban).toHaveLength(27)
    expect(isValidIban(iban)).toBe(true)
  })
})
