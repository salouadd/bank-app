package com.neobank.mobile.feature.kyc

import okhttp3.MultipartBody
import okhttp3.RequestBody
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class KycRepository @Inject constructor(
    private val kycApiService: KycApiService
) {
    suspend fun uploadDocument(
        documentType: RequestBody,
        documentNumber: RequestBody,
        file: MultipartBody.Part
    ): KycDocumentDto {
        return kycApiService.uploadDocument(documentType, documentNumber, file)
    }

    suspend fun getMyDocuments(): List<KycDocumentDto> {
        return kycApiService.getMyDocuments()
    }
}
