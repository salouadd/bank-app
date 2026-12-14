package com.neobank.mobile.feature.coach

import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CoachRepository @Inject constructor(
    private val coachApiService: CoachApiService
) {
    suspend fun getProfile() = coachApiService.getProfile()
    suspend fun updateProfile(request: UpsertProfileRequest) = coachApiService.updateProfile(request)
    suspend fun allocate(request: AllocationRequest) = coachApiService.allocate(request)
    suspend fun detectSalary() = coachApiService.detectSalary()
    suspend fun getRecommendations(page: Int, size: Int) = coachApiService.getRecommendations(page, size)
    suspend fun getVaults() = coachApiService.getVaults()
    suspend fun createVault(request: CreateVaultRequest) = coachApiService.createVault(request)
    suspend fun renameVault(id: String, request: RenameVaultRequest) = coachApiService.renameVault(id, request)
    suspend fun deleteVault(id: String) = coachApiService.deleteVault(id)
    suspend fun createLockIntent(id: String, request: LockIntentRequest) = coachApiService.createLockIntent(id, request)
    suspend fun confirmLock(id: String, idempotencyKey: String, request: LockConfirmRequest) = coachApiService.confirmLock(id, idempotencyKey, request)
    suspend fun getConsent() = coachApiService.getConsent()
    suspend fun updateConsent(request: UpdateConsentRequest) = coachApiService.updateConsent(request)
    suspend fun analyzeBudget(request: AiAnalysisRequest) = coachApiService.analyzeBudget(request)
    suspend fun getTotpStatus() = coachApiService.getTotpStatus()
    suspend fun startTotpEnrollment() = coachApiService.startTotpEnrollment()
    suspend fun confirmTotpEnrollment(code: String) = coachApiService.confirmTotpEnrollment(TotpCodeRequest(code))
    suspend fun disableTotp(code: String) = coachApiService.disableTotp(TotpCodeRequest(code))
}
