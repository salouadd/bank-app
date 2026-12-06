// Contrôles faits dans le navigateur avant l'envoi, pour un retour immédiat.
// Ils ne remplacent pas ceux du serveur (signature, package, versionCode), seuls à faire foi.

export const MAX_APK_BYTES = 150 * 1024 * 1024 // 150 Mio, comme RELEASE_MAX_APK_SIZE
export const MAX_RELEASE_NOTES = 5000

export function validateApkFile(file: File | null | undefined): string | undefined {
  if (!file) return 'Choisissez un fichier APK.'
  if (!file.name.toLowerCase().endsWith('.apk')) return 'Le fichier doit être un APK (.apk).'
  if (file.size === 0) return 'Le fichier est vide.'
  if (file.size > MAX_APK_BYTES) return 'Le fichier dépasse la taille maximale de 150 Mo.'
  return undefined
}

export function validateReleaseNotes(notes: string): string | undefined {
  return notes.trim().length > MAX_RELEASE_NOTES
    ? `Les notes de version ne peuvent pas dépasser ${MAX_RELEASE_NOTES} caractères.`
    : undefined
}
