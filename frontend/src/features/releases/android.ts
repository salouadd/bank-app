// Niveau d'API Android (minSdkVersion de l'APK) → version d'Android affichable
const androidVersions: Record<number, string> = {
  21: '5.0',
  22: '5.1',
  23: '6',
  24: '7.0',
  25: '7.1',
  26: '8.0',
  27: '8.1',
  28: '9',
  29: '10',
  30: '11',
  31: '12',
  32: '12L',
  33: '13',
  34: '14',
  35: '15',
  36: '16',
}

export function androidVersionLabel(minSdkVersion: number): string {
  const version = androidVersions[minSdkVersion]
  return version
    ? `Android ${version} ou plus récent`
    : `Android (API ${minSdkVersion}) ou plus récent`
}

export function isAndroidDevice(userAgent: string = navigator.userAgent): boolean {
  return /Android/i.test(userAgent)
}
