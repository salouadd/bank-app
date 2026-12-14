package com.neobank.mobile.feature.kyc

import kotlinx.serialization.Serializable

@Serializable
data class KycDocumentDto(
    val id: String,
    val userId: String,
    val documentType: String, // NATIONAL_ID, PASSPORT, DRIVING_LICENSE
    val documentNumberMasked: String,
    val verificationStatus: String, // PENDING, VERIFIED, REJECTED
    val submittedAt: String
)
