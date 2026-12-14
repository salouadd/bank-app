package com.neobank.mobile.feature.payments

import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import com.neobank.mobile.feature.payments.data.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import java.math.BigDecimal

class PaymentsRepositoryTest {

    private lateinit var mockWebServer: MockWebServer
    private lateinit var repository: PaymentsRepository
    private lateinit var apiService: PaymentsApiService

    @Before
    fun setUp() {
        mockWebServer = MockWebServer()
        mockWebServer.start()

        val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }

        val client = OkHttpClient.Builder().build()
        val retrofit = Retrofit.Builder()
            .baseUrl(mockWebServer.url("/"))
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()

        apiService = retrofit.create(PaymentsApiService::class.java)
        repository = PaymentsRepository(apiService)
    }

    @After
    fun tearDown() {
        mockWebServer.shutdown()
    }

    @Test
    fun testGetBeneficiaries() = runBlocking {
        val jsonBody = """
            [
                {"id": "b-1", "name": "John Doe", "iban": "FR761234567890", "bic": "ABCDFRPP"}
            ]
        """.trimIndent()

        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(jsonBody))

        val beneficiaries = repository.getBeneficiaries(true)
        assertEquals(1, beneficiaries.size)
        assertEquals("John Doe", beneficiaries[0].name)
        assertEquals("FR761234567890", beneficiaries[0].iban)
    }

    @Test
    fun testCreateInternalTransferSendsIdempotencyKey() = runBlocking {
        val jsonBody = """
            {
                "id": "t-1",
                "status": "COMPLETED",
                "type": "INTERNAL",
                "sourceIban": "MA123",
                "destinationIban": "MA456",
                "amount": "100.00",
                "currency": "MAD",
                "reference": "Test payment",
                "createdAt": "2025-01-01T00:00:00Z"
            }
        """.trimIndent()

        mockWebServer.enqueue(MockResponse().setResponseCode(201).setBody(jsonBody))

        val transfer = repository.createInternalTransfer(
            idempotencyKey = "uuid-key-123",
            sourceIban = "MA123",
            destinationIban = "MA456",
            amount = BigDecimal("100.00"),
            reference = "Test payment"
        )

        assertNotNull(transfer)
        assertEquals("t-1", transfer.id)
        assertEquals("COMPLETED", transfer.status)

        val recordedRequest = mockWebServer.takeRequest()
        assertEquals("uuid-key-123", recordedRequest.getHeader("Idempotency-Key"))
        assertEquals("POST", recordedRequest.method)
    }
}
