export type UserRole = 'ROLE_USER' | 'ROLE_ADMIN'

export type JwtClaims = {
  userId: string
  role: UserRole
  exp: number
  subject?: string
  /** Statut du compte (ACTIVE une fois le KYC validé, PENDING_KYC avant). */
  status?: string
}

export function decodeJwt(token: string): JwtClaims | null {
  try {
    const [, encodedPayload] = token.split('.')
    if (!encodedPayload) return null

    const base64 = encodedPayload.replace(/-/g, '+').replace(/_/g, '/')
    const payload: unknown = JSON.parse(atob(base64.padEnd(Math.ceil(base64.length / 4) * 4, '=')))
    if (typeof payload !== 'object' || payload === null) return null

    const claims = payload as Record<string, unknown>
    if (
      typeof claims.userId !== 'string' ||
      (claims.role !== 'ROLE_USER' && claims.role !== 'ROLE_ADMIN') ||
      typeof claims.exp !== 'number'
    ) {
      return null
    }

    return {
      userId: claims.userId,
      role: claims.role,
      exp: claims.exp,
      subject: typeof claims.sub === 'string' ? claims.sub : undefined,
      status: typeof claims.status === 'string' ? claims.status : undefined,
    }
  } catch {
    return null
  }
}

export function isTokenExpired(claims: JwtClaims, now = Date.now()): boolean {
  return claims.exp * 1000 <= now
}
