import { apiClient } from '../../api/client'
import type { KycDocument } from './types'

export async function getMyKycDocuments(): Promise<KycDocument[]> {
  const response = await apiClient.get<KycDocument[]>('/api/kyc/documents')
  return response.data
}

export async function uploadKycDocument(input: {
  documentType: KycDocument['documentType']
  documentNumber: string
  file: File
}): Promise<KycDocument> {
  const formData = new FormData()
  formData.append('documentType', input.documentType)
  formData.append('documentNumber', input.documentNumber)
  formData.append('file', input.file)

  const response = await apiClient.post<KycDocument>('/api/kyc/upload', formData)
  return response.data
}
