package com.neobank.mobile.feature.accounts.ui

import androidx.compose.foundation.background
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
import com.neobank.mobile.core.ui.*
import com.neobank.mobile.feature.accounts.data.TransactionDto

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountDetailScreen(
    viewModel: AccountDetailViewModel,
    onBack: () -> Unit
) {
    FlagSecureEffect()
    val uiState by viewModel.uiState.collectAsState()
    var selectedType by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Détail du compte") },
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text("← Retour")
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
                is AccountDetailUiState.Loading -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }
                is AccountDetailUiState.Error -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(text = "Erreur : ${state.message}", color = MaterialTheme.colorScheme.error)
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(onClick = { viewModel.loadData(type = selectedType) }) {
                            Text("Réessayer")
                        }
                    }
                }
                is AccountDetailUiState.Success -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp)
                    ) {
                        if (state.dashboard.degraded.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.errorContainer)
                                    .padding(8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Certaines informations sont momentanément indisponibles : ${state.dashboard.degraded.joinToString(", ")}",
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                        }

                        // Dashboard balance card
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                        ) {
                            Column(modifier = Modifier.padding(20.dp)) {
                                Text(text = "Solde Actuel", style = MaterialTheme.typography.labelMedium)
                                Spacer(modifier = Modifier.height(4.dp))
                                val balance = state.dashboard.balance
                                if (balance != null) {
                                    Text(
                                        text = formatCurrency(balance.balance, balance.currency),
                                        style = MaterialTheme.typography.headlineMedium
                                    )
                                } else {
                                    Text(text = "Indisponible", style = MaterialTheme.typography.headlineMedium)
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                        Text(text = "Historique des opérations", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(8.dp))

                        // Filter chips
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = selectedType == null,
                                onClick = {
                                    selectedType = null
                                    viewModel.loadData(type = null)
                                },
                                label = { Text("Tous") }
                            )
                            FilterChip(
                                selected = selectedType == "DEPOSIT",
                                onClick = {
                                    selectedType = "DEPOSIT"
                                    viewModel.loadData(type = "DEPOSIT")
                                },
                                label = { Text("Dépôt") }
                            )
                            FilterChip(
                                selected = selectedType == "WITHDRAWAL",
                                onClick = {
                                    selectedType = "WITHDRAWAL"
                                    viewModel.loadData(type = "WITHDRAWAL")
                                },
                                label = { Text("Retrait") }
                            )
                            FilterChip(
                                selected = selectedType == "TRANSFER_DEBIT",
                                onClick = {
                                    selectedType = "TRANSFER_DEBIT"
                                    viewModel.loadData(type = "TRANSFER_DEBIT")
                                },
                                label = { Text("Virement -") }
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        if (state.transactions.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(text = "Aucune opération", style = MaterialTheme.typography.bodyMedium)
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(state.transactions) { tx ->
                                    TransactionItem(tx = tx)
                                }
                                item {
                                    if (state.page + 1 < state.totalPages) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(16.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Button(onClick = { viewModel.loadMore(type = selectedType) }) {
                                                Text("Charger plus")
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
    }
}

@Composable
fun TransactionItem(tx: TransactionDto) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = tx.transactionType, style = MaterialTheme.typography.titleSmall)
                if (!tx.description.isNullOrBlank()) {
                    Text(text = tx.description!!, style = MaterialTheme.typography.bodySmall)
                } else if (!tx.reference.isNullOrBlank()) {
                    Text(text = tx.reference!!, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(text = formatDateTime(tx.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                text = formatCurrency(tx.amount, tx.currency),
                style = MaterialTheme.typography.bodyLarge,
                color = if (tx.transactionType == "DEPOSIT" || tx.transactionType == "TRANSFER_CREDIT") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
            )
        }
    }
}
