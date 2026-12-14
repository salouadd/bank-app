package com.neobank.mobile.feature.kyc

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neobank.mobile.core.network.ApiException
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.InputStream
import javax.inject.Inject

sealed interface KycUiState {
    data object Loading : KycUiState
    data class Success(
        val documents: List<KycDocumentDto>,
        val uploadSuccessMessage: String? = null
    ) : KycUiState
    data class Error(val message: String) : KycUiState
}

@HiltViewModel
class KycViewModel @Inject constructor(
    private val kycRepository: KycRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<KycUiState>(KycUiState.Loading)
    val uiState: StateFlow<KycUiState> = _uiState.asStateFlow()

    init {
        loadDocuments()
    }

    fun loadDocuments() {
        viewModelScope.launch {
            _uiState.update { KycUiState.Loading }
            try {
                val docs = kycRepository.getMyDocuments()
                _uiState.update { KycUiState.Success(documents = docs) }
            } catch (e: Exception) {
                val msg = (e as? ApiException)?.apiError?.message ?: e.localizedMessage ?: "Erreur de chargement des documents KYC"
                _uiState.update { KycUiState.Error(msg) }
            }
        }
    }

    fun uploadDocument(
        context: Context,
        documentType: String,
        documentNumber: String,
        fileUri: Uri
    ) {
        viewModelScope.launch {
            try {
                val inputStream: InputStream? = context.contentResolver.openInputStream(fileUri)
                val bytes = inputStream?.readBytes() ?: throw Exception("Impossible de lire le fichier sélectionné")
                if (bytes.size > 10 * 1024 * 1024) {
                    _uiState.update { KycUiState.Error("Le fichier dépasse la taille maximale autorisée de 10 Mo.") }
                    return@launch
                }

                val typeBody = documentType.toRequestBody("text/plain".toMediaTypeOrNull())
                val numberBody = documentNumber.toRequestBody("text/plain".toMediaTypeOrNull())

                val fileName = getFileName(context, fileUri) ?: "kyc_document.jpg"
                val requestFile = bytes.toRequestBody("image/*".toMediaTypeOrNull())
                val body = MultipartBody.Part.createFormData("file", fileName, requestFile)

                kycRepository.uploadDocument(typeBody, numberBody, body)
                loadDocuments()
            } catch (e: Exception) {
                val msg = (e as? ApiException)?.apiError?.message ?: e.localizedMessage ?: "Erreur lors de l'envoi du document"
                _uiState.update { KycUiState.Error(msg) }
            }
        }
    }

    private fun getFileName(context: Context, uri: Uri): String? {
        var name: String? = null
        val cursor = context.contentResolver.query(uri, null, null, null, null)
        cursor?.use {
            if (it.moveToFirst()) {
                val index = it.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (index != -1) {
                    name = it.getString(index)
                }
            }
        }
        if (name == null) {
            name = uri.path?.let { path ->
                val cut = path.lastIndexOf('/')
                if (cut != -1) path.substring(cut + 1) else path
            }
        }
        return name
    }
}
