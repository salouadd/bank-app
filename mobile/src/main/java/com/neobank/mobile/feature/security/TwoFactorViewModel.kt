package com.neobank.mobile.feature.security

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neobank.mobile.core.network.ApiException
import com.neobank.mobile.feature.coach.CoachRepository
import com.neobank.mobile.feature.coach.TotpEnrollmentDto
import com.neobank.mobile.feature.coach.TotpStatusDto
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class TwoFactorUiState(
    val loading: Boolean = true,
    val busy: Boolean = false,
    val status: TotpStatusDto? = null,
    /** Secret en cours d'enrôlement : gardé en mémoire seulement, jamais persisté. */
    val enrollment: TotpEnrollmentDto? = null,
    val disabling: Boolean = false,
    val error: String? = null,
    val message: String? = null,
)

/** Double authentification par application (TOTP), mêmes routes que le web (Paramètres). */
@HiltViewModel
class TwoFactorViewModel @Inject constructor(
    private val repository: CoachRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(TwoFactorUiState())
    val uiState: StateFlow<TwoFactorUiState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    fun refresh() = run(loading = true) {
        val status = repository.getTotpStatus()
        _uiState.update { it.copy(status = status) }
    }

    fun startEnrollment() = run {
        val enrollment = repository.startTotpEnrollment()
        _uiState.update { it.copy(enrollment = enrollment, message = null) }
    }

    fun cancel() = _uiState.update { it.copy(enrollment = null, disabling = false, error = null) }

    fun askDisable() = _uiState.update { it.copy(disabling = true, error = null, message = null) }

    fun confirm(code: String) = run {
        val status = repository.confirmTotpEnrollment(code)
        _uiState.update { it.copy(status = status, enrollment = null, message = "Double authentification activée.") }
    }

    fun disable(code: String) = run {
        val status = repository.disableTotp(code)
        _uiState.update { it.copy(status = status, disabling = false, message = "Double authentification désactivée.") }
    }

    private fun run(loading: Boolean = false, block: suspend () -> Unit) {
        viewModelScope.launch {
            _uiState.update { it.copy(loading = loading || it.loading, busy = true, error = null) }
            try {
                block()
            } catch (e: Exception) {
                _uiState.update { it.copy(error = errorMessage(e)) }
            } finally {
                _uiState.update { it.copy(loading = false, busy = false) }
            }
        }
    }

    private fun errorMessage(e: Exception): String {
        val apiEx = e as? ApiException
        return when (apiEx?.code) {
            "SCA_VERIFICATION_FAILED" -> "Code incorrect ou déjà utilisé. Attendez le code suivant et réessayez."
            "SCA_LOCKED" -> "Trop de codes erronés : réessayez dans 15 minutes."
            "SERVICE_UNAVAILABLE" -> "Double authentification indisponible pour le moment."
            else -> apiEx?.apiError?.message ?: e.localizedMessage ?: "Une erreur est survenue."
        }
    }
}
