package com.neobank.mobile.feature.auth

import com.neobank.mobile.core.security.SessionManager
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepository @Inject constructor(
    private val authApiService: AuthApiService,
    private val sessionManager: SessionManager
) {
    suspend fun login(email: String, password: String): UserDto {
        val response = authApiService.login(LoginRequest(email, password))
        sessionManager.saveToken(response.accessToken, response.expiresIn)
        return authApiService.getMe()
    }

    suspend fun register(
        email: String,
        password: String,
        firstName: String,
        lastName: String,
        dateOfBirth: String?,
        address: String?,
        phoneNumber: String?
    ): UserDto {
        return authApiService.register(
            RegisterRequest(
                email = email,
                password = password,
                firstName = firstName,
                lastName = lastName,
                dateOfBirth = dateOfBirth.takeIf { !it.isNullOrBlank() },
                address = address.takeIf { !it.isNullOrBlank() },
                phoneNumber = phoneNumber.takeIf { !it.isNullOrBlank() }
            )
        )
    }

    suspend fun getMe(): UserDto {
        return authApiService.getMe()
    }

    fun logout() {
        sessionManager.clearSession()
    }
}
