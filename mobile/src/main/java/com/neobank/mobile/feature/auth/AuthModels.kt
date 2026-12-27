package com.neobank.mobile.feature.auth

import kotlinx.serialization.Serializable

@Serializable
data class LoginRequest(
    val email: String,
    val password: String
) {
    // toString() masqué : une data class afficherait sinon ce secret en clair (journal, message d'erreur, rapport de crash)
    override fun toString() = "LoginRequest(email=$email, password=***)"
}

@Serializable
data class LoginResponse(
    val accessToken: String,
    val tokenType: String = "Bearer",
    val expiresIn: Long
) {
    // toString() masqué : une data class afficherait sinon ce secret en clair (journal, message d'erreur, rapport de crash)
    override fun toString() = "LoginResponse(accessToken=***, tokenType=$tokenType, expiresIn=$expiresIn)"
}

@Serializable
data class RegisterRequest(
    val email: String,
    val password: String,
    val firstName: String,
    val lastName: String,
    val dateOfBirth: String? = null,
    val address: String? = null,
    val phoneNumber: String? = null
) {
    // toString() masqué : une data class afficherait sinon ce secret en clair (journal, message d'erreur, rapport de crash)
    override fun toString() = "RegisterRequest(email=$email, password=***, firstName=$firstName, lastName=$lastName)"
}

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
