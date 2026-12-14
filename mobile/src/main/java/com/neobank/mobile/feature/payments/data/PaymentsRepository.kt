package com.neobank.mobile.feature.payments.data

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.math.BigDecimal
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PaymentsRepository @Inject constructor(
    private val apiService: PaymentsApiService
) {
    private val mutex = Mutex()
    private var cachedBeneficiaries: List<BeneficiaryDto>? = null
    private var cachedTransfers: List<TransferDto>? = null

    suspend fun getBeneficiaries(forceRefresh: Boolean = false): List<BeneficiaryDto> = mutex.withLock {
        if (!forceRefresh && cachedBeneficiaries != null) {
            return cachedBeneficiaries!!
        }
        try {
            val list = apiService.getBeneficiaries()
            cachedBeneficiaries = list
            list
        } catch (e: Exception) {
            cachedBeneficiaries ?: throw e
        }
    }

    suspend fun createBeneficiary(name: String, iban: String, bic: String?): BeneficiaryDto = mutex.withLock {
        val created = apiService.createBeneficiary(CreateBeneficiaryRequest(name, iban, bic))
        cachedBeneficiaries = null // invalidate cache
        created
    }

    suspend fun createInternalTransfer(
        idempotencyKey: String,
        sourceIban: String,
        destinationIban: String,
        amount: BigDecimal,
        reference: String?
    ): TransferDto {
        val req = InternalTransferRequest(sourceIban, destinationIban, amount, reference)
        val transfer = apiService.createInternalTransfer(idempotencyKey, req)
        cachedTransfers = null
        return transfer
    }

    suspend fun createSepaTransfer(
        idempotencyKey: String,
        sourceIban: String,
        beneficiaryId: String,
        amount: BigDecimal,
        reference: String?
    ): TransferDto {
        val req = BeneficiaryTransferRequest(sourceIban, beneficiaryId, amount, reference)
        val transfer = apiService.createSepaTransfer(idempotencyKey, req)
        cachedTransfers = null
        return transfer
    }

    suspend fun createInstantTransfer(
        idempotencyKey: String,
        sourceIban: String,
        beneficiaryId: String,
        amount: BigDecimal,
        reference: String?
    ): TransferDto {
        val req = BeneficiaryTransferRequest(sourceIban, beneficiaryId, amount, reference)
        val transfer = apiService.createInstantTransfer(idempotencyKey, req)
        cachedTransfers = null
        return transfer
    }

    suspend fun getTransfers(forceRefresh: Boolean = false): List<TransferDto> = mutex.withLock {
        if (!forceRefresh && cachedTransfers != null) {
            return cachedTransfers!!
        }
        try {
            val list = apiService.getTransfers()
            cachedTransfers = list
            list
        } catch (e: Exception) {
            cachedTransfers ?: throw e
        }
    }

    suspend fun getTransfer(id: String): TransferDto {
        return apiService.getTransfer(id)
    }

    fun clearCache() {
        cachedBeneficiaries = null
        cachedTransfers = null
    }
}
