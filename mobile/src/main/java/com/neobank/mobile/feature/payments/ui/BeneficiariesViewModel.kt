package com.neobank.mobile.feature.payments.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neobank.mobile.core.network.ApiException
import com.neobank.mobile.feature.payments.data.BeneficiaryDto
import com.neobank.mobile.feature.payments.data.PaymentsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface BeneficiariesUiState {
    data object Loading : BeneficiariesUiState
    data class Success(val beneficiaries: List<BeneficiaryDto>) : BeneficiariesUiState
    data class Error(val message: String) : BeneficiariesUiState
}

sealed interface AddBeneficiaryState {
    data object Idle : AddBeneficiaryState
    data object Loading : AddBeneficiaryState
    data object Success : AddBeneficiaryState
    data class Error(val message: String) : AddBeneficiaryState
}

@HiltViewModel
class BeneficiariesViewModel @Inject constructor(
    private val repository: PaymentsRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<BeneficiariesUiState>(BeneficiariesUiState.Loading)
    val uiState: StateFlow<BeneficiariesUiState> = _uiState.asStateFlow()

    private val _addState = MutableStateFlow<AddBeneficiaryState>(AddBeneficiaryState.Idle)
    val addState: StateFlow<AddBeneficiaryState> = _addState.asStateFlow()

    init {
        loadBeneficiaries()
    }

    fun loadBeneficiaries() {
        viewModelScope.launch {
            _uiState.value = BeneficiariesUiState.Loading
            try {
                val list = repository.getBeneficiaries(true)
                _uiState.value = BeneficiariesUiState.Success(list)
            } catch (e: Exception) {
                _uiState.value = BeneficiariesUiState.Error(e.localizedMessage ?: "Erreur de chargement")
            }
        }
    }

    fun addBeneficiary(name: String, iban: String, bic: String?) {
        val cleanedIban = iban.replace("\\s".toRegex(), "").uppercase()
        if (!isValidIban(cleanedIban)) {
            _addState.value = AddBeneficiaryState.Error("IBAN invalide")
            return
        }
        viewModelScope.launch {
            _addState.value = AddBeneficiaryState.Loading
            try {
                repository.createBeneficiary(name.trim(), cleanedIban, bic?.trim()?.ifBlank { null })
                _addState.value = AddBeneficiaryState.Success
                loadBeneficiaries()
            } catch (e: Exception) {
                val apiEx = e as? ApiException
                val msg = mapPaymentError(apiEx?.code, e.localizedMessage)
                _addState.value = AddBeneficiaryState.Error(msg)
            }
        }
    }

    fun resetAddState() {
        _addState.value = AddBeneficiaryState.Idle
    }
}
