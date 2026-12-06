// Versions de l'application mobile (CONTRAT.md §4.8, release-service ReleaseResponse)
export type ReleaseChannel = 'STABLE' | 'BETA'
export type ReleaseStatus = 'DRAFT' | 'PUBLISHED' | 'REVOKED'

export type Release = {
  id: string
  packageName: string
  versionName: string
  versionCode: number
  channel: ReleaseChannel
  minSdkVersion: number
  sizeBytes: number
  sha256: string
  signerCertSha256: string
  releaseNotes?: string
  mandatory: boolean
  createdAt: string
  publishedAt?: string
  // Renvoyés aux ADMIN uniquement
  status?: ReleaseStatus
  uploadedBy?: string
  downloadCount?: number
}

export type UpdateCheck = {
  updateAvailable: boolean
  mandatory: boolean
  latest: Release | null
}

export type ReleaseUpload = {
  file: File
  channel: ReleaseChannel
  releaseNotes: string
  mandatory: boolean
}
