package com.neobank.mobile.feature.payments.ui

import androidx.compose.foundation.clickable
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
fun TransfersHistoryScreen(
    viewModel: TransfersHistoryViewModel = hiltViewModel(),
    onBack: () -> Unit,
    onTransferClick: (String) -> Unit
) {
    FlagSecureEffect()
    val uiState by viewModel.uiState.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Historique des virements") },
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
                is TransfersHistoryUiState.Loading -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }
                is TransfersHistoryUiState.Error -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(text = state.message, color = MaterialTheme.colorScheme.error)
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(onClick = { viewModel.loadTransfers() }) {
                            Text("Réessayer")
                        }
                    }
                }
                is TransfersHistoryUiState.Success -> {
                    if (state.transfers.isEmpty()) {
                        Text(
                            text = "Aucun virement effectué.",
                            modifier = Modifier.align(Alignment.Center),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(state.transfers) { t ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onTransferClick(t.id) }
                                ) {
                                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(text = "${t.type} - ${t.status}", style = MaterialTheme.typography.titleMedium)
                                            Text(text = formatAmount(t.amount, t.currency), style = MaterialTheme.typography.titleMedium)
                                        }
                                        Text(text = "De: ${t.sourceIban}", style = MaterialTheme.typography.bodySmall)
                                        if (!t.destinationIban.isNullOrBlank()) {
                                            Text(text = "Vers: ${t.destinationIban}", style = MaterialTheme.typography.bodySmall)
                                        }
                                        Text(text = "Date: ${t.createdAt}", style = MaterialTheme.typography.bodySmall)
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
