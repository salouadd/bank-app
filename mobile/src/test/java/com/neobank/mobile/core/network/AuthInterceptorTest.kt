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

class AuthInterceptorTest {

    private lateinit var mockWebServer: MockWebServer
    private lateinit var sessionManager: SessionManager
    private lateinit var client: OkHttpClient

    @Before
    fun setUp() {
        mockWebServer = MockWebServer()
        mockWebServer.start()

        sessionManager = SessionManager()
        val authInterceptor = AuthInterceptor(sessionManager)

        client = OkHttpClient.Builder()
            .addInterceptor(authInterceptor)
            .build()
    }

    @After
    fun tearDown() {
        mockWebServer.shutdown()
    }

    @Test
    fun testAuthInterceptorAddsBearerTokenAndTraceId() {
        sessionManager.saveToken("test-jwt-token", 900)
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody("OK"))

        val request = Request.Builder()
            .url(mockWebServer.url("/"))
            .header("X-User-Id", "malicious-user")
            .header("X-User-Role", "ADMIN")
            .build()

        val response = client.newCall(request).execute()
        assertTrue(response.isSuccessful)

        val recordedRequest = mockWebServer.takeRequest()
        assertEquals("Bearer test-jwt-token", recordedRequest.getHeader("Authorization"))
        assertNotNull(recordedRequest.getHeader("X-Trace-Id"))
        assertNull(recordedRequest.getHeader("X-User-Id"))
        assertNull(recordedRequest.getHeader("X-User-Role"))
    }
}
