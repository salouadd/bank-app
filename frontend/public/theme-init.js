/* global localStorage, matchMedia, document */
// Applique le thème avant le premier affichage (évite un flash clair en mode sombre).
// Fichier séparé et non script inline : la CSP de nginx (script-src 'self') bloque les scripts inline.
try {
  var t = localStorage.getItem('tadbir.theme')
  if (t === 'dark' || (t !== 'light' && matchMedia('(prefers-color-scheme: dark)').matches)) {
    document.documentElement.classList.add('dark')
    document.documentElement.style.colorScheme = 'dark'
  }
} catch {
  // stockage inaccessible (navigation privée stricte) : on garde le thème clair
}
