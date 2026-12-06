import { afterEach, describe, expect, it, vi } from 'vitest'
import { newUuid } from './uuid'

const UUID_V4 = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/

afterEach(() => vi.unstubAllGlobals())

describe('newUuid', () => {
  it('uses crypto.randomUUID when available', () => {
    expect(newUuid()).toMatch(UUID_V4)
  })

  it('still works without crypto.randomUUID (HTTP on a local network address)', () => {
    const realCrypto = globalThis.crypto
    vi.stubGlobal('crypto', {
      getRandomValues: (array: Uint8Array) => realCrypto.getRandomValues(array),
    })
    expect(typeof crypto.randomUUID).toBe('undefined')
    const values = new Set(Array.from({ length: 50 }, () => newUuid()))
    expect(values.size).toBe(50)
    for (const value of values) expect(value).toMatch(UUID_V4)
  })
})
