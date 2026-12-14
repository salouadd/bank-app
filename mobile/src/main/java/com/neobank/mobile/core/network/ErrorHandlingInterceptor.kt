package com.neobank.mobile.core.network

import com.neobank.mobile.core.security.SessionManager
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ErrorHandlingInterceptor @Inject constructor(
    private val json: Json,
    private val sessionManager: SessionManager
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        if (!response.isSuccessful) {
            val code = response.code
            val errorBodyString = response.body?.string() ?: ""
            val traceIdHeader = response.header("x-trace-id") ?: response.request.header("X-Trace-Id")

            val apiError = try {
                if (errorBodyString.isNotBlank()) {
                    json.decodeFromString<ApiError>(errorBodyString)
                } else {
                    ApiError(
                        code = getDefaultCode(code),
                        message = response.message.ifBlank { "Erreur HTTP $code" },
                        traceId = traceIdHeader
                    )
                }
            } catch (e: Exception) {
                ApiError(
                    code = getDefaultCode(code),
                    message = errorBodyString.ifBlank { response.message.ifBlank { "Erreur HTTP $code" } },
                    traceId = traceIdHeader
                )
            }

            if (code == 401) {
                sessionManager.expireSession()
            }

            throw ApiException(status = code, apiError = apiError)
        }
        return response
    }

    private fun getDefaultCode(status: Int): String {
        return when (status) {
            401 -> "UNAUTHORIZED"
            403 -> "FORBIDDEN"
            404 -> "NOT_FOUND"
            409 -> "IDEMPOTENCY_CONFLICT"
            410 -> "SCA_CHALLENGE_EXPIRED"
            422 -> "BUSINESS_RULE"
            429 -> "TOO_MANY_REQUESTS"
            502 -> "BAD_GATEWAY"
            503 -> "SERVICE_UNAVAILABLE"
            else -> "ERROR_$status"
        }
    }
}
