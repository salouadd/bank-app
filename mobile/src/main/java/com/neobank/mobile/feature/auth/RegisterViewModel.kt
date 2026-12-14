package com.neobank.mobile.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neobank.mobile.core.network.ApiException
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface RegisterUiState {
    object Idle : RegisterUiState
    object Loading : RegisterUiState
    data class Success(val user: UserDto) : RegisterUiState
    data class Error(val message: String, val fields: Map<String, String>? = null) : RegisterUiState
}

@HiltViewModel
class RegisterViewModel @Inject constructor(
    private val authRepository: AuthRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<RegisterUiState>(RegisterUiState.Idle)
    val uiState: StateFlow<RegisterUiState> = _uiState.asStateFlow()

    fun register(
        email: String,
        password: String,
        firstName: String,
        lastName: String,
        dateOfBirth: String?,
        address: String?,
        phoneNumber: String?
    ) {
        if (email.isBlank() || password.isBlank() || firstName.isBlank() || lastName.isBlank()) {
            _uiState.value = RegisterUiState.Error("Les champs e-mail, mot de passe, prénom et nom sont obligatoires.")
            return
        }

        viewModelScope.launch {
            _uiState.value = RegisterUiState.Loading
            try {
                val user = authRepository.register(
                    email = email.trim(),
                    password = password,
                    firstName = firstName.trim(),
                    lastName = lastName.trim(),
                    dateOfBirth = dateOfBirth,
                    address = address,
                    phoneNumber = phoneNumber
                )
                _uiState.value = RegisterUiState.Success(user)
            } catch (e: ApiException) {
                _uiState.value = RegisterUiState.Error(e.message ?: "Erreur d'inscription", e.fields)
            } catch (e: Exception) {
                _uiState.value = RegisterUiState.Error(e.localizedMessage ?: "Une erreur est survenue")
            }
        }
    }
}
