/**
 * Version de la politique de confidentialité du Coach acceptée par le client.
 * À incrémenter quand le texte ci-dessous change : les clients devront alors renouveler leur consentement.
 */
export const PRIVACY_POLICY_VERSION = '2026-12'

// Ce que l'analyse IA reçoit réellement (voir AiExpenseAuditorService côté financial-coach-service)
export const aiDataUsed = [
  'Le montant de vos dépenses par catégorie (logement, alimentation, transport…), arrondi et en MAD',
]

export const aiDataNeverUsed = [
  'Votre nom, votre e-mail ou votre numéro de téléphone',
  'Vos IBAN et numéros de compte',
  'Le détail de vos opérations (libellés, dates, bénéficiaires)',
]
