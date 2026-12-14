package com.neobank.mobile.feature.auth

import kotlinx.serialization.Serializable

@Serializable
data class LoginRequest(
    val email: String,
    val password: String
)

@Serializable
data class LoginResponse(
    val accessToken: String,
    val tokenType: String = "Bearer",
    val expiresIn: Long
)

@Serializable
data class RegisterRequest(
    val email: String,
    val password: String,
    val firstName: String,
    val lastName: String,
    val dateOfBirth: String? = null,
    val address: String? = null,
    val phoneNumber: String? = null
)

@Serializable
data class UserDto(
    val id: String,
    val email: String,
    val role: String,
    val status: String,
    val firstName: String,
    val lastName: String,
    val createdAt: String
)
