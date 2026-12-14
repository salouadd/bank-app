package com.neobank.mobile.feature.notifications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neobank.mobile.core.network.ApiException
import com.neobank.mobile.feature.auth.AuthApiService
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface NotificationsUiState {
    data object Loading : NotificationsUiState
    data class Success(val notifications: List<NotificationDto>) : NotificationsUiState
    data class Error(val message: String) : NotificationsUiState
}

@HiltViewModel
class NotificationsViewModel @Inject constructor(
    private val notificationsRepository: NotificationsRepository,
    private val authApiService: AuthApiService
) : ViewModel() {

    private val _uiState = MutableStateFlow<NotificationsUiState>(NotificationsUiState.Loading)
    val uiState: StateFlow<NotificationsUiState> = _uiState.asStateFlow()

    init {
        fetchNotifications()
        startAutoRefresh()
    }

    fun fetchNotifications() {
        viewModelScope.launch {
            try {
                val user = authApiService.getMe()
                val list = notificationsRepository.getNotifications(user.id)
                _uiState.update { NotificationsUiState.Success(list) }
            } catch (e: Exception) {
                val msg = (e as? ApiException)?.apiError?.message ?: e.localizedMessage ?: "Erreur de chargement des notifications"
                _uiState.update { NotificationsUiState.Error(msg) }
            }
        }
    }

    private fun startAutoRefresh() {
        viewModelScope.launch {
            while (isActive) {
                delay(30_000)
                try {
                    val user = authApiService.getMe()
                    val list = notificationsRepository.getNotifications(user.id)
                    _uiState.update { NotificationsUiState.Success(list) }
                } catch (_: Exception) {
                    // Ignore background refresh errors
                }
            }
        }
    }
}
