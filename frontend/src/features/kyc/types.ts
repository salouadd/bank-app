export type KycDocument = {
  id: string
  userId: string
  documentType: 'PASSPORT' | 'NATIONAL_ID' | 'DRIVING_LICENSE'
  documentNumberMasked: string
  verificationStatus: 'PENDING' | 'VERIFIED' | 'REJECTED'
  submittedAt: string
}
