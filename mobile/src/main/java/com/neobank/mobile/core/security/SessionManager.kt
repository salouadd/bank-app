package com.neobank.mobile.core.security

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SessionManager @Inject constructor() {
    private var token: String? = null
    private var tokenExpiresAt: Long = 0L

    private val _sessionExpired = MutableStateFlow(false)
    val sessionExpired: StateFlow<Boolean> = _sessionExpired.asStateFlow()

    private var onSessionExpiredListener: (() -> Unit)? = null

    fun setOnSessionExpiredListener(listener: () -> Unit) {
        onSessionExpiredListener = listener
    }

    fun saveToken(newToken: String, expiresInSeconds: Long) {
        token = newToken
        tokenExpiresAt = System.currentTimeMillis() + (expiresInSeconds * 1000)
        _sessionExpired.value = false
    }

    fun getToken(): String? {
        if (isExpired()) {
            expireSession()
            return null
        }
        return token
    }

    fun isExpired(): Boolean {
        if (token == null) return true
        return System.currentTimeMillis() >= tokenExpiresAt
    }

    fun expireSession() {
        token = null
        tokenExpiresAt = 0L
        _sessionExpired.value = true
        onSessionExpiredListener?.invoke()
    }

    fun clearSession() {
        token = null
        tokenExpiresAt = 0L
        _sessionExpired.value = false
    }
}
