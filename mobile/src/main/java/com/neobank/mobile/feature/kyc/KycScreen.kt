package com.neobank.mobile.feature.kyc

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import com.neobank.mobile.core.ui.components.Button
import com.neobank.mobile.core.ui.components.TopAppBar
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.neobank.mobile.core.security.IntegrityReport
import com.neobank.mobile.core.security.LocalDeviceIntegrity
import com.neobank.mobile.core.ui.FlagSecureEffect

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KycScreen(
    onBack: () -> Unit,
    viewModel: KycViewModel = hiltViewModel()
) {
    FlagSecureEffect()
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()

    var documentType by remember { mutableStateOf("NATIONAL_ID") }
    var documentNumber by remember { mutableStateOf("") }
    var selectedFileUri by remember { mutableStateOf<Uri?>(null) }
    var expandedTypeDropdown by remember { mutableStateOf(false) }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        selectedFileUri = uri
    }

    val documentTypes = listOf(
        "NATIONAL_ID" to "Carte Nationale d'Identité",
        "PASSPORT" to "Passeport",
        "DRIVING_LICENSE" to "Permis de Conduire"
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Vérification d'identité (KYC)") },
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text("← Retour")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Soumettez votre pièce d'identité pour valider l'ouverture de votre compte (Max 10 Mo).",
                style = MaterialTheme.typography.bodyMedium
            )

            // Document Type Selector
            ExposedDropdownMenuBox(
                expanded = expandedTypeDropdown,
                onExpandedChange = { expandedTypeDropdown = it }
            ) {
                OutlinedTextField(
                    value = documentTypes.find { it.first == documentType }?.second ?: documentType,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Type de document") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedTypeDropdown) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor()
                )
                ExposedDropdownMenu(
                    expanded = expandedTypeDropdown,
                    onDismissRequest = { expandedTypeDropdown = false }
                ) {
                    documentTypes.forEach { (typeKey, typeLabel) ->
                        DropdownMenuItem(
                            text = { Text(typeLabel) },
                            onClick = {
                                documentType = typeKey
                                expandedTypeDropdown = false
                            }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = documentNumber,
                onValueChange = { documentNumber = it },
                label = { Text("Numéro du document") },
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = { filePickerLauncher.launch("*/*") },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (selectedFileUri == null) "Sélectionner un fichier" else "Fichier sélectionné ✓")
                }
            }

            Button(
                onClick = {
                    selectedFileUri?.let { uri ->
                        if (documentNumber.isNotBlank()) {
                            viewModel.uploadDocument(context, documentType, documentNumber, uri)
                            documentNumber = ""
                            selectedFileUri = null
                        }
                    }
                },
                enabled = selectedFileUri != null && documentNumber.isNotBlank() &&
                    !LocalDeviceIntegrity.current.blocksSensitiveActions,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Envoyer le document")
            }
            if (LocalDeviceIntegrity.current.blocksSensitiveActions) {
                Text(
                    text = IntegrityReport.BLOCK_MESSAGE,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Divider(modifier = Modifier.padding(vertical = 8.dp))

            Text("Documents soumis", style = MaterialTheme.typography.titleMedium)

            when (val state = uiState) {
                is KycUiState.Loading -> {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                is KycUiState.Error -> {
                    Text(text = state.message, color = MaterialTheme.colorScheme.error)
                }
                is KycUiState.Success -> {
                    if (state.documents.isEmpty()) {
                        Text("Aucun document soumis pour le moment.")
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(state.documents) { doc ->
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text("Type : ${doc.documentType}", style = MaterialTheme.typography.titleSmall)
                                        Text("Numéro : ${doc.documentNumberMasked}")
                                        Text("Statut : ${doc.verificationStatus}", color = when(doc.verificationStatus) {
                                            "VERIFIED" -> MaterialTheme.colorScheme.primary
                                            "REJECTED" -> MaterialTheme.colorScheme.error
                                            else -> MaterialTheme.colorScheme.secondary
                                        })
                                        Text("Soumis le : ${doc.submittedAt}", style = MaterialTheme.typography.bodySmall)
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
