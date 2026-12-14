package com.neobank.mobile.feature.coach

import retrofit2.http.*

interface CoachApiService {

    @GET("api/v1/coach/profile")
    suspend fun getProfile(): BudgetProfileDto

    @PUT("api/v1/coach/profile")
    suspend fun updateProfile(@Body request: UpsertProfileRequest): BudgetProfileDto

    @POST("api/v1/coach/allocate")
    suspend fun allocate(@Body request: AllocationRequest): AllocationResponse

    @GET("api/v1/coach/salary/detect")
    suspend fun detectSalary(): SalaryProposalDto

    @GET("api/v1/coach/recommendations")
    suspend fun getRecommendations(
        @Query("page") page: Int,
        @Query("size") size: Int
    ): PageDto<RecommendationDto>

    @GET("api/v1/coach/vaults")
    suspend fun getVaults(): List<VaultDto>

    @POST("api/v1/coach/vaults")
    suspend fun createVault(@Body request: CreateVaultRequest): VaultDto

    @PATCH("api/v1/coach/vaults/{id}")
    suspend fun renameVault(
        @Path("id") id: String,
        @Body request: RenameVaultRequest
    ): VaultDto

    @DELETE("api/v1/coach/vaults/{id}")
    suspend fun deleteVault(@Path("id") id: String)

    @POST("api/v1/coach/vaults/{id}/lock-intent")
    suspend fun createLockIntent(
        @Path("id") id: String,
        @Body request: LockIntentRequest
    ): LockIntentResponse

    @POST("api/v1/coach/vaults/{id}/lock-confirm")
    suspend fun confirmLock(
        @Path("id") id: String,
        @Header("Idempotency-Key") idempotencyKey: String,
        @Body request: LockConfirmRequest
    ): LockConfirmResponse

    @GET("api/v1/coach/me/consent")
    suspend fun getConsent(): ConsentStatusDto

    @PUT("api/v1/coach/me/consent")
    suspend fun updateConsent(@Body request: UpdateConsentRequest): ConsentStatusDto

    @POST("api/v1/coach/analyze-budget")
    suspend fun analyzeBudget(@Body request: AiAnalysisRequest): AiBudgetPlanDto

    // Double authentification par application d'authentification (TOTP)
    @GET("api/v1/coach/sca/totp")
    suspend fun getTotpStatus(): TotpStatusDto

    @POST("api/v1/coach/sca/totp/enroll")
    suspend fun startTotpEnrollment(): TotpEnrollmentDto

    @POST("api/v1/coach/sca/totp/confirm")
    suspend fun confirmTotpEnrollment(@Body request: TotpCodeRequest): TotpStatusDto

    @POST("api/v1/coach/sca/totp/disable")
    suspend fun disableTotp(@Body request: TotpCodeRequest): TotpStatusDto
}
