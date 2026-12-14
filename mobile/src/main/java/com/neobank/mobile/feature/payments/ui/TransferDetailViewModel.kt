package com.neobank.mobile.feature.payments.ui

import androidx.lifecycle.SavedStateHandle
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

sealed interface TransferDetailUiState {
    data object Loading : TransferDetailUiState
    data class Success(val transfer: TransferDto) : TransferDetailUiState
    data class Error(val message: String) : TransferDetailUiState
}

@HiltViewModel
class TransferDetailViewModel @Inject constructor(
    private val repository: PaymentsRepository,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val transferId: String = checkNotNull(savedStateHandle["transferId"])

    private val _uiState = MutableStateFlow<TransferDetailUiState>(TransferDetailUiState.Loading)
    val uiState: StateFlow<TransferDetailUiState> = _uiState.asStateFlow()

    init {
        loadDetail()
    }

    fun loadDetail() {
        viewModelScope.launch {
            _uiState.value = TransferDetailUiState.Loading
            try {
                val t = repository.getTransfer(transferId)
                _uiState.value = TransferDetailUiState.Success(t)
            } catch (e: Exception) {
                _uiState.value = TransferDetailUiState.Error(e.localizedMessage ?: "Erreur de chargement")
            }
        }
    }
}
