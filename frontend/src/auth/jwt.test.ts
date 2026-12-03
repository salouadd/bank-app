import { describe, expect, it } from 'vitest'
import { decodeJwt, isTokenExpired } from './jwt'

function tokenWithPayload(payload: unknown): string {
  return `header.${btoa(JSON.stringify(payload))}.signature`
}

describe('decodeJwt', () => {
  it('reads the stable user id and role, but treats the token as untrusted claims', () => {
    expect(
      decodeJwt(
        tokenWithPayload({
          userId: 'user-uuid',
          role: 'ROLE_USER',
          exp: 2_000_000_000,
          sub: 'person@example.test',
        }),
      ),
    ).toEqual({
      userId: 'user-uuid',
      role: 'ROLE_USER',
      exp: 2_000_000_000,
      subject: 'person@example.test',
    })
  })

  it('rejects malformed or incomplete payloads', () => {
    expect(decodeJwt('malformed')).toBeNull()
    expect(decodeJwt(tokenWithPayload({ sub: 'person@example.test' }))).toBeNull()
  })

  it('checks expiry against the supplied clock', () => {
    expect(isTokenExpired({ userId: 'id', role: 'ROLE_USER', exp: 10 }, 10_000)).toBe(true)
    expect(isTokenExpired({ userId: 'id', role: 'ROLE_USER', exp: 11 }, 10_000)).toBe(false)
  })
})
