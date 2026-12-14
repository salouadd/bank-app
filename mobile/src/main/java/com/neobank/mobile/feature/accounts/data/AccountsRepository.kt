package com.neobank.mobile.feature.accounts.data

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AccountsRepository @Inject constructor(
    private val accountsApiService: AccountsApiService
) {
    private val mutex = Mutex()
    private var cachedAccounts: List<AccountDto>? = null
    private var cachedDashboards = mutableMapOf<String, DashboardDto>()
    private var _lastSyncTimestamp: Long? = null
    val lastSyncTimestamp: Long? get() = _lastSyncTimestamp

    suspend fun getMyAccounts(forceRefresh: Boolean = false): List<AccountDto> = mutex.withLock {
        if (!forceRefresh && cachedAccounts != null) {
            return cachedAccounts!!
        }
        try {
            val accounts = accountsApiService.getMyAccounts()
            cachedAccounts = accounts
            _lastSyncTimestamp = System.currentTimeMillis()
            accounts
        } catch (e: Exception) {
            if (cachedAccounts != null) {
                cachedAccounts!!
            } else {
                throw e
            }
        }
    }

    suspend fun getBalance(accountId: String): BalanceDto {
        return accountsApiService.getBalance(accountId)
    }

    suspend fun getDashboard(accountId: String, forceRefresh: Boolean = false): DashboardDto = mutex.withLock {
        if (!forceRefresh && cachedDashboards.containsKey(accountId)) {
            return cachedDashboards[accountId]!!
        }
        try {
            val dashboard = accountsApiService.getDashboard(accountId)
            cachedDashboards[accountId] = dashboard
            _lastSyncTimestamp = System.currentTimeMillis()
            dashboard
        } catch (e: Exception) {
            if (cachedDashboards.containsKey(accountId)) {
                cachedDashboards[accountId]!!
            } else {
                throw e
            }
        }
    }

    suspend fun getTransactions(
        accountId: String,
        page: Int,
        size: Int,
        type: String? = null,
        from: String? = null,
        to: String? = null
    ): SpringPageDto<TransactionDto> {
        return accountsApiService.getTransactions(accountId, page, size, type, from, to)
    }

    fun clearCache() {
        cachedAccounts = null
        cachedDashboards.clear()
        _lastSyncTimestamp = null
    }
}
