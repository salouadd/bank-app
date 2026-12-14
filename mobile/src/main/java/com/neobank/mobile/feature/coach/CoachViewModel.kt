package com.neobank.mobile.feature.coach

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neobank.mobile.core.network.ApiException
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.util.UUID
import javax.inject.Inject

sealed interface CoachUiState {
    data object Loading : CoachUiState
    data class Success(
        val profile: BudgetProfileDto? = null,
        val salaryProposal: SalaryProposalDto? = null,
        val recommendations: List<RecommendationDto> = emptyList(),
        val vaults: List<VaultDto> = emptyList(),
        val consent: ConsentStatusDto? = null,
        val aiConsentRequired: Boolean = false,
        val aiPlan: AiBudgetPlanDto? = null,
        val message: String? = null
    ) : CoachUiState
    data class Error(val message: String) : CoachUiState
}

@HiltViewModel
class CoachViewModel @Inject constructor(
    private val coachRepository: CoachRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<CoachUiState>(CoachUiState.Loading)
    val uiState: StateFlow<CoachUiState> = _uiState.asStateFlow()

    init {
        loadCoachData()
    }

    fun loadCoachData() {
        viewModelScope.launch {
            _uiState.update { CoachUiState.Loading }
            try {
                val consent = try { coachRepository.getConsent() } catch (_: Exception) { null }
                val profile = try { coachRepository.getProfile() } catch (_: Exception) { null }
                val salary = try { coachRepository.detectSalary() } catch (_: Exception) { null }
                val recs = try { coachRepository.getRecommendations(0, 10).content } catch (_: Exception) { emptyList() }
                val vaults = try { coachRepository.getVaults() } catch (_: Exception) { emptyList() }

                _uiState.update {
                    CoachUiState.Success(
                        profile = profile,
                        salaryProposal = salary,
                        recommendations = recs,
                        vaults = vaults,
                        consent = consent,
                        aiConsentRequired = consent?.consented != true
                    )
                }
            } catch (e: Exception) {
                val apiEx = e as? ApiException
                if (apiEx?.status == 403 || apiEx?.apiError?.code == "AI_CONSENT_REQUIRED") {
                    _uiState.update {
                        CoachUiState.Success(aiConsentRequired = true, message = "Consentement IA requis pour accéder aux fonctionnalités du coach.")
                    }
                } else {
                    val msg = apiEx?.apiError?.message ?: e.localizedMessage ?: "Erreur de chargement du coach"
                    _uiState.update { CoachUiState.Error(msg) }
                }
            }
        }
    }

    fun updateConsent(consented: Boolean, policyVersion: String = "1.0") {
        viewModelScope.launch {
            try {
                val newConsent = coachRepository.updateConsent(UpdateConsentRequest(consented, policyVersion))
                val currentState = _uiState.value
                if (currentState is CoachUiState.Success) {
                    _uiState.update { currentState.copy(consent = newConsent, aiConsentRequired = !newConsent.consented) }
                }
                loadCoachData()
            } catch (e: Exception) {
                val msg = (e as? ApiException)?.apiError?.message ?: e.localizedMessage ?: "Erreur mise à jour consentement"
                _uiState.update { CoachUiState.Error(msg) }
            }
        }
    }

    fun saveProfile(income: BigDecimal, needs: Double, wants: Double, savings: Double) {
        viewModelScope.launch {
            try {
                coachRepository.updateProfile(UpsertProfileRequest(income, needs, wants, savings))
                loadCoachData()
            } catch (e: Exception) {
                val msg = (e as? ApiException)?.apiError?.message ?: e.localizedMessage ?: "Erreur mise à jour profil"
                _uiState.update { CoachUiState.Error(msg) }
            }
        }
    }

    fun createVault(name: String, type: String, targetAmount: BigDecimal?, autoTransferDate: Int?) {
        viewModelScope.launch {
            try {
                coachRepository.createVault(CreateVaultRequest(name, type, targetAmount, autoTransferDate))
                loadCoachData()
            } catch (e: Exception) {
                val msg = (e as? ApiException)?.apiError?.message ?: e.localizedMessage ?: "Erreur création coffre"
                _uiState.update { CoachUiState.Error(msg) }
            }
        }
    }

    fun renameVault(id: String, newName: String) {
        viewModelScope.launch {
            try {
                coachRepository.renameVault(id, RenameVaultRequest(newName))
                loadCoachData()
            } catch (e: Exception) {
                val msg = (e as? ApiException)?.apiError?.message ?: e.localizedMessage ?: "Erreur renommage coffre"
                _uiState.update { CoachUiState.Error(msg) }
            }
        }
    }

    fun deleteVault(id: String) {
        viewModelScope.launch {
            try {
                coachRepository.deleteVault(id)
                loadCoachData()
            } catch (e: Exception) {
                val msg = (e as? ApiException)?.apiError?.message ?: e.localizedMessage ?: "Erreur suppression coffre"
                _uiState.update { CoachUiState.Error(msg) }
            }
        }
    }

    /**
     * Verrouillage, étape 1 : crée l'intention. Le serveur demande alors au fournisseur SCA d'envoyer
     * un code à l'utilisateur (valable 5 min). Le code n'existe qu'après cet appel.
     */
    fun requestLockCode(vaultId: String, amount: BigDecimal, onResult: (LockIntentResponse?, String?) -> Unit) {
        viewModelScope.launch {
            try {
                onResult(coachRepository.createLockIntent(vaultId, LockIntentRequest(amount)), null)
            } catch (e: Exception) {
                onResult(null, lockErrorMessage(e))
            }
        }
    }

    /**
     * Verrouillage, étape 2 : confirme avec le code reçu. idempotencyKey est créée une fois par intention
     * et réutilisée si l'utilisateur réessaie, pour ne jamais créditer le coffre deux fois.
     */
    fun confirmLock(
        vaultId: String,
        intentId: String,
        scaCode: String,
        idempotencyKey: String,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            try {
                val confirmResponse = coachRepository.confirmLock(
                    vaultId,
                    idempotencyKey,
                    LockConfirmRequest(intentId, scaCode.trim())
                )
                loadCoachData()
                onResult(true, "Verrouillage réussi : ${confirmResponse.transferredAmount} MAD bloqués dans le coffre.")
            } catch (e: Exception) {
                onResult(false, lockErrorMessage(e))
            }
        }
    }

    private fun lockErrorMessage(e: Exception): String {
        val apiEx = e as? ApiException
        return when (apiEx?.code) {
            "SCA_VERIFICATION_FAILED" -> "Code incorrect ou déjà utilisé. Saisissez le code actuel de votre application."
            "SCA_ATTEMPTS_EXCEEDED" -> "Trop d'essais : recommencez le verrouillage."
            "SCA_CHALLENGE_EXPIRED" -> "Délai dépassé : recommencez le verrouillage."
            "SCA_ENROLLMENT_REQUIRED" -> "Activez d'abord la double authentification : Profil › Double authentification."
            "SCA_LOCKED" -> "Trop de codes erronés : validation bloquée pendant 15 minutes."
            "SERVICE_UNAVAILABLE" -> "Validation SCA indisponible pour le moment. Réessayez plus tard."
            else -> apiEx?.apiError?.message ?: e.localizedMessage ?: "Erreur lors du verrouillage du coffre"
        }
    }

    fun analyzeBudget(expenses: Map<String, BigDecimal>, goal: String?) {
        viewModelScope.launch {
            try {
                val plan = coachRepository.analyzeBudget(AiAnalysisRequest(expenses, goal))
                val currentState = _uiState.value
                if (currentState is CoachUiState.Success) {
                    _uiState.update { currentState.copy(aiPlan = plan) }
                }
            } catch (e: Exception) {
                val apiEx = e as? ApiException
                if (apiEx?.status == 403 || apiEx?.apiError?.code == "AI_CONSENT_REQUIRED") {
                    val currentState = _uiState.value
                    if (currentState is CoachUiState.Success) {
                        _uiState.update { currentState.copy(aiConsentRequired = true) }
                    }
                } else {
                    val msg = apiEx?.apiError?.message ?: e.localizedMessage ?: "Erreur analyse IA"
                    _uiState.update { CoachUiState.Error(msg) }
                }
            }
        }
    }
}
