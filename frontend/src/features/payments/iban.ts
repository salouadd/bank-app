export function normalizeIban(iban: string): string {
  return iban.replace(/\s+/g, '').toUpperCase()
}

export function isValidIban(rawIban: string): boolean {
  const iban = normalizeIban(rawIban)
  if (!/^[A-Z]{2}[0-9]{2}[A-Z0-9]{11,30}$/.test(iban)) return false

  return mod97(iban.slice(4) + iban.slice(0, 4)) === 1
}

// Reste modulo 97 d'une chaîne alphanumérique (lettres converties : A=10 … Z=35), norme ISO 13616
function mod97(value: string): number {
  let remainder = 0
  for (const character of value) {
    const digits =
      character >= 'A' && character <= 'Z' ? String(character.charCodeAt(0) - 55) : character
    for (const digit of digits) {
      remainder = (remainder * 10 + Number(digit)) % 97
    }
  }
  return remainder
}

/**
 * Génère un IBAN français (FR + 2 chiffres de contrôle + 23 chiffres) dont la clé mod 97 est valide.
 * Usage : ouverture de compte en environnement de démonstration, pas un IBAN attribué par une banque réelle.
 */
export function generateFrenchIban(
  randomDigit: () => number = () => crypto.getRandomValues(new Uint8Array(1))[0] % 10,
): string {
  const bban = Array.from({ length: 23 }, () => String(randomDigit())).join('')
  const check = 98 - mod97(`${bban}FR00`)
  return `FR${String(check).padStart(2, '0')}${bban}`
}
