package com.neobank.mobile.feature.payments.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neobank.mobile.feature.payments.data.PaymentsRepository
import com.neobank.mobile.feature.payments.data.TransferDto
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface TransfersHistoryUiState {
    data object Loading : TransfersHistoryUiState
    data class Success(val transfers: List<TransferDto>) : TransfersHistoryUiState
    data class Error(val message: String) : TransfersHistoryUiState
}

@HiltViewModel
class TransfersHistoryViewModel @Inject constructor(
    private val repository: PaymentsRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<TransfersHistoryUiState>(TransfersHistoryUiState.Loading)
    val uiState: StateFlow<TransfersHistoryUiState> = _uiState.asStateFlow()

    init {
        loadTransfers()
    }

    fun loadTransfers() {
        viewModelScope.launch {
            _uiState.value = TransfersHistoryUiState.Loading
            try {
                val list = repository.getTransfers(true)
                _uiState.value = TransfersHistoryUiState.Success(list)
            } catch (e: Exception) {
                _uiState.value = TransfersHistoryUiState.Error(e.localizedMessage ?: "Erreur de chargement")
            }
        }
    }
}
