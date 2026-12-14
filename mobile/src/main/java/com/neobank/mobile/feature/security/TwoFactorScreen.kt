package com.neobank.mobile.feature.security

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.neobank.mobile.core.ui.FlagSecureEffect
import com.neobank.mobile.core.ui.components.Button
import com.neobank.mobile.core.ui.components.OutlinedButton
import com.neobank.mobile.core.ui.components.TopAppBar

@Composable
fun TwoFactorScreen(
    onBack: () -> Unit,
    viewModel: TwoFactorViewModel = hiltViewModel()
) {
    // Le secret s'affiche ici : pas de capture d'écran ni d'aperçu dans les applis récentes
    FlagSecureEffect()
    val state by viewModel.uiState.collectAsState()
    var code by remember { mutableStateOf("") }
    val context = LocalContext.current
    var noAuthenticatorApp by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Double authentification") },
                navigationIcon = { TextButton(onClick = onBack) { Text("← Retour") } }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            val status = state.status
            when {
                state.loading && status == null -> CircularProgressIndicator()
                status != null && !status.available -> Text(
                    "La double authentification n'est pas encore proposée sur ce serveur.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                status != null -> {
                    Text(
                        if (status.enabled) "Activée" else "Désactivée",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        if (status.enabled)
                            "Un code de votre application d'authentification vous est demandé pour verrouiller de l'argent dans un coffre."
                        else
                            "Nécessaire pour verrouiller de l'argent dans un coffre. Utilisez Google Authenticator, Microsoft Authenticator, Aegis…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    state.message?.let { Text(it, color = MaterialTheme.colorScheme.tertiary) }
                    state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

                    val enrollment = state.enrollment
                    when {
                        !status.enabled && enrollment == null -> Button(
                            onClick = { code = ""; viewModel.startEnrollment() },
                            enabled = !state.busy,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(if (state.busy) "Préparation…" else "Activer la double authentification") }

                        !status.enabled && enrollment != null -> {
                            Text("1. Ajoutez Tadbir dans votre application d'authentification :")
                            Button(
                                onClick = {
                                    try {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(enrollment.otpauthUri)))
                                        noAuthenticatorApp = false
                                    } catch (_: ActivityNotFoundException) {
                                        noAuthenticatorApp = true
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Ouvrir l'application d'authentification") }
                            if (noAuthenticatorApp) {
                                Text(
                                    "Aucune application d'authentification trouvée : installez-en une, ou saisissez la clé ci-dessous à la main.",
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Text(
                                "Ou saisissez cette clé à la main (ne la communiquez à personne) :",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            SelectionContainer {
                                Text(
                                    enrollment.secret.chunked(4).joinToString(" "),
                                    fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            Text("2. Saisissez le code à 6 chiffres qu'elle affiche :")
                            CodeField(code) { code = it }
                            Button(
                                onClick = { viewModel.confirm(code); code = "" },
                                enabled = !state.busy && code.length == 6,
                                modifier = Modifier.fillMaxWidth()
                            ) { Text(if (state.busy) "Vérification…" else "Confirmer") }
                            OutlinedButton(onClick = { viewModel.cancel(); code = "" }, modifier = Modifier.fillMaxWidth()) {
                                Text("Annuler")
                            }
                        }

                        status.enabled && !state.disabling -> OutlinedButton(
                            onClick = { code = ""; viewModel.askDisable() },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Désactiver") }

                        else -> {
                            Text("Saisissez le code actuel de votre application pour désactiver :")
                            CodeField(code) { code = it }
                            Button(
                                onClick = { viewModel.disable(code); code = "" },
                                enabled = !state.busy && code.length == 6,
                                modifier = Modifier.fillMaxWidth()
                            ) { Text(if (state.busy) "Vérification…" else "Confirmer la désactivation") }
                            OutlinedButton(onClick = { viewModel.cancel(); code = "" }, modifier = Modifier.fillMaxWidth()) {
                                Text("Annuler")
                            }
                        }
                    }
                }
                else -> state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}

@Composable
private fun CodeField(value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onChange(v.filter { it.isDigit() }.take(6)) },
        label = { Text("Code (6 chiffres)") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        modifier = Modifier.fillMaxWidth()
    )
}
