package com.neobank.mobile.feature.update.data

import kotlinx.serialization.Serializable

@Serializable
data class ReleaseDto(
    val id: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val channel: String,
    val minSdkVersion: Int,
    val sizeBytes: Long,
    val sha256: String,
    val signerCertSha256: String? = null,
    val releaseNotes: String? = null,
    val mandatory: Boolean = false,
    val createdAt: String? = null,
    val publishedAt: String? = null
)

@Serializable
data class UpdateCheckDto(
    val updateAvailable: Boolean,
    val mandatory: Boolean,
    val latest: ReleaseDto? = null
)
