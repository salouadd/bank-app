package com.neobank.mobile.feature.auth

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import com.neobank.mobile.core.ui.components.Button
import com.neobank.mobile.core.ui.components.TopAppBar
import com.neobank.mobile.core.ui.components.BrandTitle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    user: UserDto?,
    onLogout: () -> Unit,
    onNavigateToKyc: () -> Unit,
    onNavigateToNotifications: () -> Unit,
    onNavigateToTwoFactor: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(title = { BrandTitle("Profil") })
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Profil de ${user?.firstName ?: ""} ${user?.lastName ?: ""}",
                style = MaterialTheme.typography.titleLarge
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(text = "E-mail : ${user?.email ?: ""}")
            Text(text = "Rôle : ${user?.role ?: ""}")
            Text(text = "Statut : ${user?.status ?: ""}")

            Spacer(modifier = Modifier.height(24.dp))

            Button(onClick = onNavigateToKyc, modifier = Modifier.fillMaxWidth()) {
                Text("Vérification d'identité (KYC)")
            }

            Spacer(modifier = Modifier.height(12.dp))

            Button(onClick = onNavigateToNotifications, modifier = Modifier.fillMaxWidth()) {
                Text("Notifications")
            }

            Spacer(modifier = Modifier.height(12.dp))

            Button(onClick = onNavigateToTwoFactor, modifier = Modifier.fillMaxWidth()) {
                Text("Double authentification")
            }

            Spacer(modifier = Modifier.height(32.dp))

            Button(
                onClick = onLogout,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Se déconnecter")
            }
        }
    }
}
