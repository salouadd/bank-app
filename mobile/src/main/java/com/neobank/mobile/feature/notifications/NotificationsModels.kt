package com.neobank.mobile.feature.notifications

import kotlinx.serialization.Serializable

@Serializable
data class NotificationDto(
    val id: String,
    val userId: String,
    val channel: String, // EMAIL, SMS, PUSH
    val content: String,
    val status: String,  // PENDING, SENT, FAILED
    val createdAt: String
)
