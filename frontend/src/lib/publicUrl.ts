/**
 * Adresse publique de l'application, pour les liens qu'on ouvre sur UN AUTRE appareil (QR code).
 * VITE_PUBLIC_BASE_URL (facultatif, fixé au build) l'emporte ; sinon, l'adresse de la page en cours.
 */
export function publicBaseUrl(): string {
  const configured = (import.meta.env.VITE_PUBLIC_BASE_URL as string | undefined)?.trim()
  return (configured || window.location.origin).replace(/\/+$/, '')
}

/** Vrai si l'adresse ne désigne que la machine elle-même : un téléphone ne pourra pas l'ouvrir. */
export function isLoopbackUrl(url: string): boolean {
  try {
    const host = new URL(url).hostname.replace(/^\[|\]$/g, '')
    return (
      host === 'localhost' ||
      host.endsWith('.localhost') ||
      host === '::1' ||
      host === '0.0.0.0' ||
      /^127\./.test(host)
    )
  } catch {
    return true
  }
}
