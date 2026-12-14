package com.neobank.mobile.core.network

import com.neobank.mobile.core.security.SessionManager
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class ErrorHandlingInterceptorTest {

    private lateinit var mockWebServer: MockWebServer
    private lateinit var sessionManager: SessionManager
    private lateinit var client: OkHttpClient

    @Before
    fun setUp() {
        mockWebServer = MockWebServer()
        mockWebServer.start()

        sessionManager = SessionManager()
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val errorInterceptor = ErrorHandlingInterceptor(json, sessionManager)

        client = OkHttpClient.Builder()
            .addInterceptor(errorInterceptor)
            .build()
    }

    @After
    fun tearDown() {
        mockWebServer.shutdown()
    }

    @Test
    fun testErrorParsingAndUnauthorizedHandling() {
        val errorJson = """
            {
                "code": "UNAUTHORIZED",
                "message": "Token expired",
                "traceId": "trace-123",
                "fields": {"email": "invalid"}
            }
        """.trimIndent()

        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setHeader("Content-Type", "application/json")
                .setBody(errorJson)
        )

        val request = Request.Builder()
            .url(mockWebServer.url("/test"))
            .build()

        val exception = assertThrows(ApiException::class.java) {
            client.newCall(request).execute()
        }

        assertEquals(401, exception.status)
        assertEquals("UNAUTHORIZED", exception.code)
        assertEquals("Token expired", exception.message)
        assertEquals("trace-123", exception.traceId)
        assertEquals("invalid", exception.fields?.get("email"))
        assertTrue(sessionManager.sessionExpired.value)
    }

    /**
     * Appel asynchrone, comme Retrofit pour les fonctions suspend : l'erreur doit arriver dans onFailure.
     * Si ApiException n'est pas une IOException, OkHttp la relance sur son thread « OkHttp Dispatcher »
     * et l'app plante (bug vu au verrouillage d'un coffre : 503 SCA indisponible).
     */
    @Test
    fun asyncCall_deliversApiErrorToCallback_withoutCrashingDispatcher() {
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(503)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"code":"SERVICE_UNAVAILABLE","message":"Service indisponible","traceId":"t-503"}""")
        )

        val uncaught = java.util.concurrent.atomic.AtomicReference<Throwable?>(null)
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> uncaught.set(e) }
        try {
            val failure = java.util.concurrent.atomic.AtomicReference<java.io.IOException?>(null)
            val done = java.util.concurrent.CountDownLatch(1)
            client.newCall(Request.Builder().url(mockWebServer.url("/vaults/1/lock-intent")).build())
                .enqueue(object : okhttp3.Callback {
                    override fun onFailure(call: okhttp3.Call, e: java.io.IOException) {
                        failure.set(e); done.countDown()
                    }
                    override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                        response.close(); done.countDown()
                    }
                })

            assertTrue("le rappel n'a pas été appelé", done.await(5, java.util.concurrent.TimeUnit.SECONDS))
            client.dispatcher.executorService.shutdown()
            client.dispatcher.executorService.awaitTermination(5, java.util.concurrent.TimeUnit.SECONDS)

            val error = failure.get()
            assertTrue("ApiException attendue, reçu : $error", error is ApiException)
            assertEquals(503, (error as ApiException).status)
            assertEquals("SERVICE_UNAVAILABLE", error.code)
            assertNull("exception non rattrapée sur le thread OkHttp", uncaught.get())
            assertFalse("un 503 ne doit pas fermer la session", sessionManager.sessionExpired.value)
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(previousHandler)
        }
    }
}
