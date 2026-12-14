package com.neobank.mobile.core.network

import kotlinx.serialization.Serializable
import java.io.IOException

@Serializable
data class ApiError(
    val code: String,
    val message: String,
    val traceId: String? = null,
    val fields: Map<String, String>? = null
)

/**
 * Erreur renvoyée par l'API, levée dans ErrorHandlingInterceptor.
 * Doit rester une IOException : OkHttp ne transmet à Retrofit (donc au ViewModel) que les IOException
 * levées par un intercepteur ; toute autre exception est relancée sur son thread et fait planter l'app.
 */
class ApiException(
    val status: Int,
    val apiError: ApiError,
    cause: Throwable? = null
) : IOException(apiError.message, cause) {
    val code: String get() = apiError.code
    val traceId: String? get() = apiError.traceId
    val fields: Map<String, String>? get() = apiError.fields
}
