/**
 * Anneau de focus Tadbir : 2 px terre-clair, séparé de l'élément par une bande ink de 2 px.
 * terre-clair seul n'atteint pas 3:1 sur sable (2,7), sable-2 (2,4) ni terre (1,7) ; avec la bande ink,
 * l'indicateur contraste sur tous les fonds de la page (WCAG 1.4.11 et 2.4.7).
 */
export const FOCUS_RING =
  'focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-terre-clair focus-visible:ring-offset-2 focus-visible:ring-offset-ink'
