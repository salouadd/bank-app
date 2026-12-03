export function formatMoney(amount: number, currency: string): string {
  return new Intl.NumberFormat('fr-FR', { style: 'currency', currency }).format(amount)
}

export function formatIban(iban: string): string {
  return (iban.replace(/\s/g, '').match(/.{1,4}/g) ?? []).join(' ')
}

export function maskIban(iban: string): string {
  const compact = iban.replace(/\s/g, '')
  if (compact.length <= 8) return compact
  return `${compact.slice(0, 4)} •••• •••• ${compact.slice(-4)}`
}

export function formatDate(date: string): string {
  return new Intl.DateTimeFormat('fr-FR', {
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(new Date(date))
}
