package com.neobank.mobile.feature.accounts.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neobank.mobile.core.network.ApiException
import com.neobank.mobile.core.ui.formatDateTime
import com.neobank.mobile.feature.accounts.data.AccountDto
import com.neobank.mobile.feature.accounts.data.AccountsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import javax.inject.Inject

sealed interface AccountsUiState {
    data object Loading : AccountsUiState
    data class Success(val accounts: List<AccountDto>, val isOffline: Boolean = false, val offlineTime: String? = null) : AccountsUiState
    data class Error(val message: String, val code: String) : AccountsUiState
}

@HiltViewModel
class AccountsViewModel @Inject constructor(
    private val accountsRepository: AccountsRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<AccountsUiState>(AccountsUiState.Loading)
    val uiState: StateFlow<AccountsUiState> = _uiState.asStateFlow()

    init {
        loadAccounts(forceRefresh = false)
    }

    fun loadAccounts(forceRefresh: Boolean = false) {
        viewModelScope.launch {
            if (_uiState.value !is AccountsUiState.Success || forceRefresh) {
                _uiState.value = AccountsUiState.Loading
            }
            try {
                val accounts = accountsRepository.getMyAccounts(forceRefresh)
                val timeStr = accountsRepository.lastSyncTimestamp?.let { formatDateTime(Instant.ofEpochMilli(it).toString()) }
                _uiState.value = AccountsUiState.Success(accounts, isOffline = false, offlineTime = timeStr)
            } catch (e: Exception) {
                try {
                    val cached = accountsRepository.getMyAccounts(forceRefresh = false)
                    val timeStr = accountsRepository.lastSyncTimestamp?.let { formatDateTime(Instant.ofEpochMilli(it).toString()) } ?: "récent"
                    _uiState.value = AccountsUiState.Success(cached, isOffline = true, offlineTime = timeStr)
                } catch (cacheEx: Exception) {
                    _uiState.value = AccountsUiState.Error(
                        message = e.localizedMessage ?: "Erreur réseau",
                        code = (e as? ApiException)?.code ?: "NETWORK_ERROR"
                    )
                }
            }
        }
    }
}
