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
fun HomePlaceholderScreen(
    user: UserDto?,
    onLogout: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(title = { BrandTitle("Accueil") })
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
                text = "Bienvenue, ${user?.firstName ?: ""} ${user?.lastName ?: ""} !",
                style = MaterialTheme.typography.titleLarge
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(text = "E-mail : ${user?.email ?: ""}")
            Text(text = "Rôle : ${user?.role ?: ""}")
            Text(text = "Statut : ${user?.status ?: ""}")

            if (user?.role == "ROLE_ADMIN") {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "L'administration se fait sur le site web.",
                    color = MaterialTheme.colorScheme.error
                )
            }

            Spacer(modifier = Modifier.height(32.dp))

            Button(onClick = onLogout) {
                Text("Se déconnecter")
            }
        }
    }
}
