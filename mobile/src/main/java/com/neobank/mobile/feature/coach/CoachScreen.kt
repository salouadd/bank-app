package com.neobank.mobile.feature.coach

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import com.neobank.mobile.core.ui.components.Button
import com.neobank.mobile.core.ui.components.OutlinedButton
import com.neobank.mobile.core.ui.components.TopAppBar
import com.neobank.mobile.core.ui.components.BrandTitle
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.hilt.navigation.compose.hiltViewModel
import com.neobank.mobile.core.ui.FlagSecureEffect
import java.math.BigDecimal

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CoachScreen(
    viewModel: CoachViewModel = hiltViewModel()
) {
    FlagSecureEffect()
    val uiState by viewModel.uiState.collectAsState()

    var showCreateVaultDialog by remember { mutableStateOf(false) }
    var showLockVaultDialog by remember { mutableStateOf<VaultDto?>(null) }
    var lockAmount by remember { mutableStateOf("") }
    var scaCode by remember { mutableStateOf("") }
    var vaultNameInput by remember { mutableStateOf("") }
    var vaultTypeInput by remember { mutableStateOf("SAVINGS") }
    var lockResultMsg by remember { mutableStateOf<String?>(null) }
    var lockIntent by remember { mutableStateOf<LockIntentResponse?>(null) }
    var lockIdempotencyKey by remember { mutableStateOf("") }
    var lockBusy by remember { mutableStateOf(false) }
    var lockDone by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(title = { BrandTitle("Financial Coach") })
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
            when (val state = uiState) {
                is CoachUiState.Loading -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }
                is CoachUiState.Error -> {
                    Text(
                        text = state.message,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
                is CoachUiState.Success -> {
                    if (state.aiConsentRequired) {
                        // AI Consent Screen
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "Consentement IA requis",
                                style = MaterialTheme.typography.titleLarge
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Pour bénéficier des analyses budgétaires intelligentes et des conseils personnalisés du coach, veuillez accepter les conditions d'utilisation des services IA.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Spacer(modifier = Modifier.height(24.dp))
                            Button(
                                onClick = { viewModel.updateConsent(true) }
                            ) {
                                Text("Donner mon consentement IA")
                            }
                            if (state.message != null) {
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(state.message, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            // Profile Section
                            item {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                                ) {
                                    Column(modifier = Modifier.padding(16.dp)) {
                                        Text("Profil Budgétaire", style = MaterialTheme.typography.titleMedium)
                                        Spacer(modifier = Modifier.height(8.dp))
                                        val profile = state.profile
                                        if (profile != null) {
                                            Text("Revenu net mensuel : ${profile.netMonthlyIncome} MAD")
                                            Text("Répartition — Besoins: ${(profile.needsRatio * 100).toInt()}% | Envies: ${(profile.wantsRatio * 100).toInt()}% | Épargne: ${(profile.savingsRatio * 100).toInt()}%")
                                        } else {
                                            Text("Aucun profil configuré.")
                                        }
                                    }
                                }
                            }

                            // Salary Detection Section
                            item {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                                ) {
                                    Column(modifier = Modifier.padding(16.dp)) {
                                        Text("Détection de Salaire", style = MaterialTheme.typography.titleMedium)
                                        Spacer(modifier = Modifier.height(8.dp))
                                        val salaryProp = state.salaryProposal
                                        if (salaryProp != null) {
                                            Text(salaryProp.message)
                                            if (salaryProp.salaryDetected && salaryProp.detectedSalary != null) {
                                                val sal = salaryProp.detectedSalary
                                                Text("Employeur / Source : ${sal.employerOrSource}")
                                                Text("Salaire estimé : ${sal.estimatedSalary} MAD")
                                                Text("Dernier versement : ${sal.lastPaymentDate}")
                                            }
                                        } else {
                                            Text("Aucune détection disponible.")
                                        }
                                    }
                                }
                            }

                            // Vaults Section
                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Coffres Intelligents", style = MaterialTheme.typography.titleMedium)
                                    Button(onClick = { showCreateVaultDialog = true }) {
                                        Text("+ Créer")
                                    }
                                }
                            }

                            items(state.vaults) { vault ->
                                Card(
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(16.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(vault.vaultName, style = MaterialTheme.typography.titleSmall)
                                            Text(vault.vaultType, style = MaterialTheme.typography.labelSmall)
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text("Solde actuel : ${vault.currentBalance} MAD")
                                        if (vault.targetAmount != null) {
                                            Text("Objectif : ${vault.targetAmount} MAD")
                                        }
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Button(onClick = { showLockVaultDialog = vault }) {
                                                Text("Verrouiller (SCA)")
                                            }
                                            OutlinedButton(onClick = { viewModel.deleteVault(vault.id) }) {
                                                Text("Supprimer")
                                            }
                                        }
                                    }
                                }
                            }

                            // Recommendations Section
                            item {
                                Text("Recommandations Budgétaires", style = MaterialTheme.typography.titleMedium)
                            }

                            items(state.recommendations) { rec ->
                                Card(
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(16.dp)) {
                                        Text(rec.summary, style = MaterialTheme.typography.bodyMedium)
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text("Économies potentielles : ${rec.potentialMonthlySavings} MAD/mois", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }

                            // AI Budget Analysis Section
                            item {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Button(
                                        onClick = {
                                            viewModel.analyzeBudget(mapOf("LOGEMENT" to BigDecimal(800), "ALIMENTATION" to BigDecimal(400)), "Epargne maison")
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Lancer l'analyse IA du budget")
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    if (state.aiPlan != null) {
                                        Card(
                                            modifier = Modifier.fillMaxWidth(),
                                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
                                        ) {
                                            Column(modifier = Modifier.padding(16.dp)) {
                                                Text("Résumé Coach IA", style = MaterialTheme.typography.titleSmall)
                                                Text(state.aiPlan!!.coachSummary)
                                                Spacer(modifier = Modifier.height(8.dp))
                                                Text("Économies mensuelles potentielles : ${state.aiPlan!!.potentialMonthlySavings} MAD")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Dialog for Creating Vault
        if (showCreateVaultDialog) {
            AlertDialog(
                onDismissRequest = { showCreateVaultDialog = false },
                title = { Text("Créer un coffre intelligent") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = vaultNameInput,
                            onValueChange = { vaultNameInput = it },
                            label = { Text("Nom du coffre") }
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        if (vaultNameInput.isNotBlank()) {
                            viewModel.createVault(vaultNameInput, vaultTypeInput, BigDecimal(1000), 25)
                            vaultNameInput = ""
                            showCreateVaultDialog = false
                        }
                    }) {
                        Text("Créer")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showCreateVaultDialog = false }) {
                        Text("Annuler")
                    }
                }
            )
        }

        // Verrouillage en deux étapes (contrat du coach) : 1. montant -> intention ; 2. code de l'application d'authentification
        if (showLockVaultDialog != null) {
            val vault = showLockVaultDialog!!
            val closeDialog = {
                showLockVaultDialog = null
                lockIntent = null
                lockDone = false
                lockBusy = false
                lockAmount = ""
                scaCode = ""
                lockResultMsg = null
            }
            AlertDialog(
                onDismissRequest = { if (!lockBusy) closeDialog() },
                title = { Text("Verrouiller le coffre : ${vault.vaultName}") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        val intent = lockIntent
                        when {
                            lockDone -> Unit
                            intent == null -> OutlinedTextField(
                                value = lockAmount,
                                onValueChange = { lockAmount = it },
                                label = { Text("Montant à bloquer (MAD)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            )
                            else -> {
                                Text(
                                    "Pour bloquer ${intent.amount.toPlainString()} MAD, saisissez le code à 6 chiffres " +
                                        "affiché dans votre application d'authentification (dans les 5 minutes).",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                OutlinedTextField(
                                    value = scaCode,
                                    onValueChange = { v -> scaCode = v.filter { it.isDigit() }.take(6) },
                                    label = { Text("Code de l'application (6 chiffres)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                )
                            }
                        }
                        lockResultMsg?.let { msg ->
                            Text(
                                msg,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (lockDone) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                },
                confirmButton = {
                    val intent = lockIntent
                    when {
                        lockDone -> TextButton(onClick = closeDialog) { Text("Terminé") }
                        intent == null -> TextButton(
                            enabled = !lockBusy && lockAmount.toBigDecimalOrNull()?.let { it.signum() > 0 } == true,
                            onClick = {
                                lockBusy = true
                                lockResultMsg = null
                                viewModel.requestLockCode(vault.id, lockAmount.toBigDecimal()) { created, error ->
                                    lockBusy = false
                                    if (created != null) {
                                        lockIntent = created
                                        lockIdempotencyKey = java.util.UUID.randomUUID().toString()
                                    } else {
                                        lockResultMsg = error
                                    }
                                }
                            }
                        ) { Text(if (lockBusy) "Préparation…" else "Continuer") }
                        else -> TextButton(
                            enabled = !lockBusy && scaCode.length == 6,
                            onClick = {
                                lockBusy = true
                                lockResultMsg = null
                                viewModel.confirmLock(vault.id, intent.intentId, scaCode, lockIdempotencyKey) { success, msg ->
                                    lockBusy = false
                                    lockResultMsg = msg
                                    if (success) lockDone = true else scaCode = ""
                                }
                            }
                        ) { Text(if (lockBusy) "Vérification…" else "Confirmer") }
                    }
                },
                dismissButton = {
                    if (!lockDone) {
                        TextButton(enabled = !lockBusy, onClick = closeDialog) { Text("Annuler") }
                    }
                }
            )
        }
    }
}
