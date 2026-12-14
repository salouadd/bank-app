package com.neobank.mobile.feature.payments.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import com.neobank.mobile.core.ui.components.Button
import com.neobank.mobile.core.ui.components.TopAppBar
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.neobank.mobile.core.ui.FlagSecureEffect

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BeneficiariesScreen(
    viewModel: BeneficiariesViewModel = hiltViewModel(),
    onBack: () -> Unit,
    onNavigateToTransfer: () -> Unit
) {
    FlagSecureEffect()
    val uiState by viewModel.uiState.collectAsState()
    val addState by viewModel.addState.collectAsState()

    var showAddDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Mes bénéficiaires") },
                navigationIcon = { TextButton(onClick = onBack) { Text("← Retour") } },
                actions = {
                    TextButton(onClick = onNavigateToTransfer) {
                        Text("Virement →")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddDialog = true }) {
                Text("+")
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (val state = uiState) {
                is BeneficiariesUiState.Loading -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }
                is BeneficiariesUiState.Error -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(text = state.message, color = MaterialTheme.colorScheme.error)
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(onClick = { viewModel.loadBeneficiaries() }) {
                            Text("Réessayer")
                        }
                    }
                }
                is BeneficiariesUiState.Success -> {
                    if (state.beneficiaries.isEmpty()) {
                        Text(
                            text = "Aucun bénéficiaire enregistré.",
                            modifier = Modifier.align(Alignment.Center),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(state.beneficiaries) { b ->
                                Card(
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(16.dp)) {
                                        Text(text = b.name, style = MaterialTheme.typography.titleMedium)
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(text = "IBAN: ${b.iban}", style = MaterialTheme.typography.bodyMedium)
                                        if (!b.bic.isNullOrBlank()) {
                                            Text(text = "BIC: ${b.bic}", style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showAddDialog) {
            AddBeneficiaryDialog(
                addState = addState,
                onDismiss = {
                    showAddDialog = false
                    viewModel.resetAddState()
                },
                onSubmit = { name, iban, bic ->
                    viewModel.addBeneficiary(name, iban, bic)
                },
                onSuccessHandled = {
                    showAddDialog = false
                    viewModel.resetAddState()
                }
            )
        }
    }
}

@Composable
fun AddBeneficiaryDialog(
    addState: AddBeneficiaryState,
    onDismiss: () -> Unit,
    onSubmit: (String, String, String?) -> Unit,
    onSuccessHandled: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var iban by remember { mutableStateOf("") }
    var bic by remember { mutableStateOf("") }
    var validationError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(addState) {
        if (addState is AddBeneficiaryState.Success) {
            onSuccessHandled()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ajouter un bénéficiaire") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nom du bénéficiaire") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = iban,
                    onValueChange = { iban = it },
                    label = { Text("IBAN") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = bic,
                    onValueChange = { bic = it },
                    label = { Text("BIC (optionnel)") },
                    modifier = Modifier.fillMaxWidth()
                )
                if (validationError != null) {
                    Text(text = validationError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                if (addState is AddBeneficiaryState.Error) {
                    Text(text = addState.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isBlank() || iban.isBlank()) {
                        validationError = "Veuillez remplir le nom et l'IBAN."
                        return@Button
                    }
                    val cleanedIban = iban.replace("\\s".toRegex(), "").uppercase()
                    if (!isValidIban(cleanedIban)) {
                        validationError = "Format IBAN invalide."
                        return@Button
                    }
                    validationError = null
                    onSubmit(name, cleanedIban, bic.ifBlank { null })
                },
                enabled = addState !is AddBeneficiaryState.Loading
            ) {
                if (addState is AddBeneficiaryState.Loading) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp))
                } else {
                    Text("Ajouter")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Annuler")
            }
        }
    )
}
