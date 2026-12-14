package com.neobank.mobile.feature.kyc

import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part

interface KycApiService {

    @Multipart
    @POST("api/kyc/upload")
    suspend fun uploadDocument(
        @Part("documentType") documentType: RequestBody,
        @Part("documentNumber") documentNumber: RequestBody,
        @Part file: MultipartBody.Part
    ): KycDocumentDto

    @GET("api/kyc/documents")
    suspend fun getMyDocuments(): List<KycDocumentDto>
}
