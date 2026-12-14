package com.neobank.mobile.feature.payments.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neobank.mobile.core.network.ApiException
import com.neobank.mobile.feature.accounts.data.AccountDto
import com.neobank.mobile.feature.accounts.data.AccountsRepository
import com.neobank.mobile.feature.payments.data.BeneficiaryDto
import com.neobank.mobile.feature.payments.data.PaymentsRepository
import com.neobank.mobile.feature.payments.data.TransferDto
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.util.UUID
import javax.inject.Inject

sealed interface TransferUiState {
    data object Loading : TransferUiState
    data class Form(
        val accounts: List<AccountDto>,
        val beneficiaries: List<BeneficiaryDto>,
        val transferType: String = "INTERNAL", // INTERNAL, SEPA, INSTANT
        val sourceAccount: AccountDto? = null,
        val destinationIban: String = "",
        val selectedBeneficiary: BeneficiaryDto? = null,
        val amountStr: String = "",
        val reference: String = "",
        val error: String? = null
    ) : TransferUiState
    data class Summary(
        val transferType: String,
        val sourceAccount: AccountDto,
        val destinationTitle: String,
        val destinationIdentifier: String,
        val beneficiaryId: String? = null,
        val destinationIban: String? = null,
        val amount: BigDecimal,
        val reference: String?,
        val idempotencyKey: String
    ) : TransferUiState
    data class Executing(val idempotencyKey: String) : TransferUiState
    data class Result(val transfer: TransferDto?, val error: String? = null) : TransferUiState
}

@HiltViewModel
class TransferAssistantViewModel @Inject constructor(
    private val accountsRepository: AccountsRepository,
    private val paymentsRepository: PaymentsRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<TransferUiState>(TransferUiState.Loading)
    val uiState: StateFlow<TransferUiState> = _uiState.asStateFlow()

    init {
        loadData()
    }

    fun loadData() {
        viewModelScope.launch {
            _uiState.value = TransferUiState.Loading
            try {
                val accounts = accountsRepository.getMyAccounts(false)
                val beneficiaries = paymentsRepository.getBeneficiaries(false)
                _uiState.value = TransferUiState.Form(
                    accounts = accounts,
                    beneficiaries = beneficiaries,
                    sourceAccount = accounts.firstOrNull()
                )
            } catch (e: Exception) {
                _uiState.value = TransferUiState.Form(
                    accounts = emptyList(),
                    beneficiaries = emptyList(),
                    error = e.localizedMessage ?: "Erreur de chargement"
                )
            }
        }
    }

    fun updateForm(
        transferType: String? = null,
        sourceAccount: AccountDto? = null,
        destinationIban: String? = null,
        selectedBeneficiary: BeneficiaryDto? = null,
        amountStr: String? = null,
        reference: String? = null
    ) {
        val current = _uiState.value as? TransferUiState.Form ?: return
        _uiState.value = current.copy(
            transferType = transferType ?: current.transferType,
            sourceAccount = sourceAccount ?: current.sourceAccount,
            destinationIban = destinationIban ?: current.destinationIban,
            selectedBeneficiary = selectedBeneficiary ?: current.selectedBeneficiary,
            amountStr = amountStr ?: current.amountStr,
            reference = reference ?: current.reference,
            error = null
        )
    }

    fun proceedToSummary() {
        val current = _uiState.value as? TransferUiState.Form ?: return
        val source = current.sourceAccount
        if (source == null) {
            _uiState.value = current.copy(error = "Veuillez sélectionner un compte source.")
            return
        }
        val amount = current.amountStr.toBigDecimalOrNull()
        if (amount == null || amount <= BigDecimal.ZERO) {
            _uiState.value = current.copy(error = "Veuillez entrer un montant valide.")
            return
        }

        if (current.transferType == "SEPA" && amount > BigDecimal(10000)) {
            _uiState.value = current.copy(error = "Le montant pour un virement SEPA ne peut pas dépasser 10 000 €.")
            return
        }
        if (current.transferType == "INSTANT" && amount > BigDecimal(5000)) {
            _uiState.value = current.copy(error = "Le montant pour un virement instantané ne peut pas dépasser 5 000 €.")
            return
        }

        val destinationTitle: String
        val destinationIdentifier: String
        var beneficiaryId: String? = null
        var destIban: String? = null

        if (current.transferType == "INTERNAL") {
            if (current.destinationIban.isBlank()) {
                _uiState.value = current.copy(error = "Veuillez entrer l'IBAN de destination.")
                return
            }
            destinationTitle = "Compte interne"
            destinationIdentifier = current.destinationIban
            destIban = current.destinationIban
        } else {
            val ben = current.selectedBeneficiary
            if (ben == null) {
                _uiState.value = current.copy(error = "Veuillez sélectionner un bénéficiaire.")
                return
            }
            destinationTitle = ben.name
            destinationIdentifier = ben.iban
            beneficiaryId = ben.id
        }

        val idempotencyKey = UUID.randomUUID().toString()

        _uiState.value = TransferUiState.Summary(
            transferType = current.transferType,
            sourceAccount = source,
            destinationTitle = destinationTitle,
            destinationIdentifier = destinationIdentifier,
            beneficiaryId = beneficiaryId,
            destinationIban = destIban,
            amount = amount,
            reference = current.reference.ifBlank { null },
            idempotencyKey = idempotencyKey
        )
    }

    fun backToForm() {
        loadData()
    }

    fun executeTransfer(summary: TransferUiState.Summary) {
        viewModelScope.launch {
            _uiState.value = TransferUiState.Executing(summary.idempotencyKey)
            try {
                val transfer = when (summary.transferType) {
                    "INTERNAL" -> paymentsRepository.createInternalTransfer(
                        idempotencyKey = summary.idempotencyKey,
                        sourceIban = summary.sourceAccount.accountNumber,
                        destinationIban = summary.destinationIban!!,
                        amount = summary.amount,
                        reference = summary.reference
                    )
                    "SEPA" -> paymentsRepository.createSepaTransfer(
                        idempotencyKey = summary.idempotencyKey,
                        sourceIban = summary.sourceAccount.accountNumber,
                        beneficiaryId = summary.beneficiaryId!!,
                        amount = summary.amount,
                        reference = summary.reference
                    )
                    "INSTANT" -> paymentsRepository.createInstantTransfer(
                        idempotencyKey = summary.idempotencyKey,
                        sourceIban = summary.sourceAccount.accountNumber,
                        beneficiaryId = summary.beneficiaryId!!,
                        amount = summary.amount,
                        reference = summary.reference
                    )
                    else -> throw IllegalArgumentException("Type de virement inconnu")
                }
                _uiState.value = TransferUiState.Result(transfer = transfer)
            } catch (e: Exception) {
                val apiEx = e as? ApiException
                val errMsg = mapPaymentError(apiEx?.code, e.localizedMessage)
                _uiState.value = TransferUiState.Result(transfer = null, error = errMsg)
            }
        }
    }
}
