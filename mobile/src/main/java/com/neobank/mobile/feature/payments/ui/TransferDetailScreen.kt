package com.neobank.mobile.feature.payments.ui

import androidx.compose.foundation.layout.*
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
fun TransferDetailScreen(
    viewModel: TransferDetailViewModel = hiltViewModel(),
    onBack: () -> Unit
) {
    FlagSecureEffect()
    val uiState by viewModel.uiState.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Détail du virement") },
                navigationIcon = { TextButton(onClick = onBack) { Text("← Retour") } }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (val state = uiState) {
                is TransferDetailUiState.Loading -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }
                is TransferDetailUiState.Error -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(text = state.message, color = MaterialTheme.colorScheme.error)
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(onClick = { viewModel.loadDetail() }) {
                            Text("Réessayer")
                        }
                    }
                }
                is TransferDetailUiState.Success -> {
                    val t = state.transfer
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("ID : ${t.id}", style = MaterialTheme.typography.bodyMedium)
                                Text("Type : ${t.type}", style = MaterialTheme.typography.titleMedium)
                                Text("Statut : ${t.status}", style = MaterialTheme.typography.titleMedium)
                                Text("Montant : ${formatAmount(t.amount, t.currency)}", style = MaterialTheme.typography.headlineSmall)
                                Text("Compte source : ${t.sourceIban}", style = MaterialTheme.typography.bodyMedium)
                                if (!t.destinationIban.isNullOrBlank()) {
                                    Text("Destinataire : ${t.destinationIban}", style = MaterialTheme.typography.bodyMedium)
                                }
                                if (!t.reference.isNullOrBlank()) {
                                    Text("Référence : ${t.reference}", style = MaterialTheme.typography.bodyMedium)
                                }
                                if (!t.failureReason.isNullOrBlank()) {
                                    Text("Raison d'échec : ${t.failureReason}", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                                }
                                Text("Date : ${t.createdAt}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}
