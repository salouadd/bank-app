import { apiClient } from '../../api/client'
import type { KycDocument } from '../kyc/types'

export async function getPendingKycDocuments(): Promise<KycDocument[]> {
  const response = await apiClient.get<KycDocument[]>('/api/kyc/admin/pending')
  return response.data
}

export async function verifyKycDocument(documentId: string): Promise<KycDocument> {
  const response = await apiClient.put<KycDocument>(
    `/api/kyc/admin/documents/${encodeURIComponent(documentId)}/verify`,
  )
  return response.data
}

export async function rejectKycDocument(
  documentId: string,
  rejectionReason: string,
): Promise<KycDocument> {
  const response = await apiClient.put<KycDocument>(
    `/api/kyc/admin/documents/${encodeURIComponent(documentId)}/reject`,
    { rejectionReason },
  )
  return response.data
}

export async function getKycDocumentFile(documentId: string): Promise<Blob> {
  const response = await apiClient.get<Blob>(
    `/api/kyc/admin/documents/${encodeURIComponent(documentId)}/file`,
    { responseType: 'blob' },
  )
  return response.data
}
