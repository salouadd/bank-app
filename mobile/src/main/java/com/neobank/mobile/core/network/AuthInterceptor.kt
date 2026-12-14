package com.neobank.mobile.core.network

import com.neobank.mobile.core.security.SessionManager
import okhttp3.Interceptor
import okhttp3.Response
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthInterceptor @Inject constructor(
    private val sessionManager: SessionManager
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val originalRequest = chain.request()
        val requestBuilder = originalRequest.newBuilder()
            .removeHeader("X-User-Id")
            .removeHeader("X-User-Role")

        val traceId = UUID.randomUUID().toString()
        requestBuilder.header("X-Trace-Id", traceId)

        sessionManager.getToken()?.let { token ->
            requestBuilder.header("Authorization", "Bearer $token")
        }

        return chain.proceed(requestBuilder.build())
    }
}
