package com.neobank.mobile.feature.accounts.data

import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface AccountsApiService {
    @GET("api/accounts/me")
    suspend fun getMyAccounts(): List<AccountDto>

    @GET("api/accounts/{id}/balance")
    suspend fun getBalance(@Path("id") id: String): BalanceDto

    @GET("api/dashboard/{id}")
    suspend fun getDashboard(@Path("id") id: String): DashboardDto

    @GET("api/v2/accounts/{id}/transactions")
    suspend fun getTransactions(
        @Path("id") id: String,
        @Query("page") page: Int,
        @Query("size") size: Int,
        @Query("type") type: String? = null,
        @Query("from") from: String? = null,
        @Query("to") to: String? = null
    ): SpringPageDto<TransactionDto>
}
