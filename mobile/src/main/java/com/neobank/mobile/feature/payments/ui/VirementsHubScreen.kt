package com.neobank.mobile.feature.payments.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import com.neobank.mobile.core.ui.components.Button
import com.neobank.mobile.core.ui.components.OutlinedButton
import com.neobank.mobile.core.ui.components.TopAppBar
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.neobank.mobile.core.ui.FlagSecureEffect

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VirementsHubScreen(
    onNavigateToNewTransfer: () -> Unit,
    onNavigateToBeneficiaries: () -> Unit,
    onNavigateToHistory: () -> Unit
) {
    FlagSecureEffect()

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Virements & Paiements") })
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onNavigateToNewTransfer,
                modifier = Modifier.fillMaxWidth().height(56.dp)
            ) {
                Text("Effectuer un virement", style = MaterialTheme.typography.titleMedium)
            }

            OutlinedButton(
                onClick = onNavigateToBeneficiaries,
                modifier = Modifier.fillMaxWidth().height(56.dp)
            ) {
                Text("Gérer mes bénéficiaires", style = MaterialTheme.typography.titleMedium)
            }

            OutlinedButton(
                onClick = onNavigateToHistory,
                modifier = Modifier.fillMaxWidth().height(56.dp)
            ) {
                Text("Historique des virements", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
