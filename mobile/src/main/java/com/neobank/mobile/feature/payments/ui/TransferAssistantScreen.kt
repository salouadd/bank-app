package com.neobank.mobile.feature.payments.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import com.neobank.mobile.core.ui.components.Button
import com.neobank.mobile.core.ui.components.OutlinedButton
import com.neobank.mobile.core.ui.components.TopAppBar
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import com.neobank.mobile.core.security.BiometricHelper
import com.neobank.mobile.core.security.IntegrityReport
import com.neobank.mobile.core.security.LocalDeviceIntegrity
import com.neobank.mobile.core.ui.FlagSecureEffect

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransferAssistantScreen(
    viewModel: TransferAssistantViewModel = hiltViewModel(),
    onBack: () -> Unit,
    onNavigateToHistory: () -> Unit,
    biometricHelper: BiometricHelper = BiometricHelper()
) {
    FlagSecureEffect()
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val integrity = LocalDeviceIntegrity.current
    var confirmError by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Nouveau virement") },
                navigationIcon = { TextButton(onClick = onBack) { Text("← Retour") } },
                actions = {
                    TextButton(onClick = onNavigateToHistory) {
                        Text("Historique →")
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (val state = uiState) {
                is TransferUiState.Loading -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }
                is TransferUiState.Form -> {
                    TransferFormContent(
                        state = state,
                        onUpdate = { type, src, destIban, ben, amt, ref ->
                            viewModel.updateForm(type, src, destIban, ben, amt, ref)
                        },
                        onSubmit = {
                            viewModel.proceedToSummary()
                        }
                    )
                }
                is TransferUiState.Summary -> {
                    TransferSummaryContent(
                        state = state,
                        onBack = { viewModel.backToForm() },
                        onConfirm = {
                            confirmError = null
                            when {
                                integrity.blocksSensitiveActions -> confirmError = IntegrityReport.BLOCK_MESSAGE
                                // Jamais de virement sans confirmation : avant, un échec de conversion de
                                // l'activité envoyait le virement sans demander l'empreinte.
                                activity == null -> confirmError =
                                    "Confirmation biométrique indisponible : virement non envoyé."
                                else -> try {
                                    biometricHelper.authenticate(
                                        activity = activity,
                                        title = "Confirmer le virement",
                                        subtitle = "Authentification requise pour valider le virement de ${formatAmount(state.amount)}",
                                        onSuccess = {
                                            viewModel.executeTransfer(state)
                                        },
                                        onError = { err ->
                                            confirmError = "Virement non envoyé : $err. " +
                                                "Un verrouillage d'écran (empreinte, visage ou code) est nécessaire."
                                        },
                                        onFailed = {
                                            // Empreinte non reconnue : la fenêtre système laisse réessayer
                                        }
                                    )
                                } catch (e: Exception) {
                                    confirmError = "Confirmation biométrique impossible : virement non envoyé."
                                }
                            }
                        }
                    )
                }
                is TransferUiState.Executing -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator()
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(text = "Exécution du virement en cours...")
                    }
                }
                is TransferUiState.Result -> {
                    TransferResultContent(
                        state = state,
                        onNewTransfer = { viewModel.loadData() },
                        onViewHistory = onNavigateToHistory
                    )
                }
            }
            if (uiState is TransferUiState.Summary) {
                confirmError?.let { message ->
                    Text(
                        text = message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(16.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransferFormContent(
    state: TransferUiState.Form,
    onUpdate: (String?, com.neobank.mobile.feature.accounts.data.AccountDto?, String?, com.neobank.mobile.feature.payments.data.BeneficiaryDto?, String?, String?) -> Unit,
    onSubmit: () -> Unit
) {
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Type de virement", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = state.transferType == "INTERNAL",
                onClick = { onUpdate("INTERNAL", null, null, null, null, null) },
                label = { Text("Interne") }
            )
            FilterChip(
                selected = state.transferType == "SEPA",
                onClick = { onUpdate("SEPA", null, null, null, null, null) },
                label = { Text("SEPA (≤ 10k€)") }
            )
            FilterChip(
                selected = state.transferType == "INSTANT",
                onClick = { onUpdate("INSTANT", null, null, null, null, null) },
                label = { Text("Instantané (≤ 5k€)") }
            )
        }

        Text("Compte source", style = MaterialTheme.typography.titleMedium)
        if (state.accounts.isEmpty()) {
            Text("Aucun compte disponible.", color = MaterialTheme.colorScheme.error)
        } else {
            var expandedSrc by remember { mutableStateOf(false) }
            ExposedDropdownMenuBox(
                expanded = expandedSrc,
                onExpandedChange = { expandedSrc = !expandedSrc }
            ) {
                OutlinedTextField(
                    value = state.sourceAccount?.let { "${it.accountType} - ${it.accountNumber} (${formatAmount(it.balance, it.currency)})" } ?: "Sélectionner un compte",
                    onValueChange = {},
                    readOnly = true,
                    modifier = Modifier.fillMaxWidth().menuAnchor()
                )
                ExposedDropdownMenu(
                    expanded = expandedSrc,
                    onDismissRequest = { expandedSrc = false }
                ) {
                    state.accounts.forEach { acc ->
                        DropdownMenuItem(
                            text = { Text("${acc.accountType} - ${acc.accountNumber} (${formatAmount(acc.balance, acc.currency)})") },
                            onClick = {
                                onUpdate(null, acc, null, null, null, null)
                                expandedSrc = false
                            }
                        )
                    }
                }
            }
        }

        if (state.transferType == "INTERNAL") {
            Text("Compte / IBAN de destination", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = state.destinationIban,
                onValueChange = { onUpdate(null, null, it, null, null, null) },
                label = { Text("IBAN destinataire") },
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            Text("Bénéficiaire", style = MaterialTheme.typography.titleMedium)
            if (state.beneficiaries.isEmpty()) {
                Text("Aucun bénéficiaire enregistré. Veuillez en ajouter un.", color = MaterialTheme.colorScheme.error)
            } else {
                var expandedBen by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(
                    expanded = expandedBen,
                    onExpandedChange = { expandedBen = !expandedBen }
                ) {
                    OutlinedTextField(
                        value = state.selectedBeneficiary?.let { "${it.name} (${it.iban})" } ?: "Sélectionner un bénéficiaire",
                        onValueChange = {},
                        readOnly = true,
                        modifier = Modifier.fillMaxWidth().menuAnchor()
                    )
                    ExposedDropdownMenu(
                        expanded = expandedBen,
                        onDismissRequest = { expandedBen = false }
                    ) {
                        state.beneficiaries.forEach { ben ->
                            DropdownMenuItem(
                                text = { Text("${ben.name} (${ben.iban})") },
                                onClick = {
                                    onUpdate(null, null, null, ben, null, null)
                                    expandedBen = false
                                }
                            )
                        }
                    }
                }
            }
        }

        Text("Montant", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = state.amountStr,
            onValueChange = { onUpdate(null, null, null, null, it, null) },
            label = { Text("Montant (MAD / EUR)") },
            modifier = Modifier.fillMaxWidth()
        )

        Text("Référence (optionnel)", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = state.reference,
            onValueChange = { onUpdate(null, null, null, null, null, it) },
            label = { Text("Motif du virement") },
            modifier = Modifier.fillMaxWidth()
        )

        if (state.error != null) {
            Text(text = state.error, color = MaterialTheme.colorScheme.error)
        }

        Button(
            onClick = onSubmit,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Vérifier et signer")
        }
    }
}

@Composable
fun TransferSummaryContent(
    state: TransferUiState.Summary,
    onBack: () -> Unit,
    onConfirm: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Récapitulatif du virement", style = MaterialTheme.typography.headlineSmall)

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Type : ${state.transferType}", style = MaterialTheme.typography.bodyLarge)
                Text("Compte source : ${state.sourceAccount.accountNumber}", style = MaterialTheme.typography.bodyLarge)
                Text("Destinataire : ${state.destinationTitle}", style = MaterialTheme.typography.bodyLarge)
                Text("Identifiant : ${state.destinationIdentifier}", style = MaterialTheme.typography.bodyMedium)
                Text("Montant : ${formatAmount(state.amount, state.sourceAccount.currency)}", style = MaterialTheme.typography.titleMedium)
                if (!state.reference.isNullOrBlank()) {
                    Text("Référence : ${state.reference}", style = MaterialTheme.typography.bodyMedium)
                }
                Text("Clé d'idempotence : ${state.idempotencyKey.take(8)}...", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onBack, modifier = Modifier.weight(1f)) {
                Text("Modifier")
            }
            Button(onClick = onConfirm, modifier = Modifier.weight(1f)) {
                Text("Confirmer (Biométrie)")
            }
        }
    }
}

@Composable
fun TransferResultContent(
    state: TransferUiState.Result,
    onNewTransfer: () -> Unit,
    onViewHistory: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (state.error != null) {
            Text("Échec du virement", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.error)
            Spacer(modifier = Modifier.height(12.dp))
            Text(text = state.error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge)
        } else if (state.transfer != null) {
            val t = state.transfer
            val isSuccess = t.status == "COMPLETED"
            val isPending = t.status == "PENDING"
            
            Text(
                text = if (isSuccess) "Virement exécuté avec succès !" else if (isPending) "Virement en attente (PENDING)" else "Virement échoué",
                style = MaterialTheme.typography.headlineSmall,
                color = if (isSuccess) MaterialTheme.colorScheme.primary else if (isPending) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text("ID : ${t.id}")
            Text("Statut : ${t.status}")
            Text("Montant : ${formatAmount(t.amount, t.currency)}")
            if (!t.failureReason.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text("Raison d'échec : ${t.failureReason}", color = MaterialTheme.colorScheme.error)
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onNewTransfer) {
                Text("Nouveau virement")
            }
            OutlinedButton(onClick = onViewHistory) {
                Text("Historique")
            }
        }
    }
}
