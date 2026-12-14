package com.neobank.mobile.feature.update.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neobank.mobile.BuildConfig
import com.neobank.mobile.feature.update.data.ReleaseDto
import com.neobank.mobile.feature.update.data.UpdateRepository
import com.neobank.mobile.feature.update.util.ApkInstaller
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class UpdateUiState(
    val isLoading: Boolean = false,
    val updateAvailable: Boolean = false,
    val mandatory: Boolean = false,
    val latestRelease: ReleaseDto? = null,
    val isDownloading: Boolean = false,
    val downloadProgress: Float = 0f,
    val dismissed: Boolean = false,
    val errorMessage: String? = null
)

@HiltViewModel
class UpdateViewModel @Inject constructor(
    private val updateRepository: UpdateRepository,
    private val apkInstaller: ApkInstaller
) : ViewModel() {

    private val _uiState = MutableStateFlow(UpdateUiState())
    val uiState: StateFlow<UpdateUiState> = _uiState.asStateFlow()

    init {
        checkForUpdate()
    }

    fun checkForUpdate() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val result = updateRepository.checkUpdate(BuildConfig.VERSION_CODE)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        updateAvailable = result.updateAvailable,
                        mandatory = result.mandatory,
                        latestRelease = result.latest
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isLoading = false, errorMessage = e.localizedMessage ?: "Check update failed")
                }
            }
        }
    }

    fun dismiss() {
        if (!_uiState.value.mandatory) {
            _uiState.update { it.copy(dismissed = true) }
        }
    }

    fun downloadAndInstall() {
        val release = _uiState.value.latestRelease ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isDownloading = true, downloadProgress = 0f, errorMessage = null) }
            try {
                val downloadResult = updateRepository.downloadApk(release.id) { progress ->
                    _uiState.update { it.copy(downloadProgress = progress) }
                }
                apkInstaller.verifyAndInstall(
                    downloadResult.file,
                    release.sha256,
                    downloadResult.headerChecksum
                )
                _uiState.update { it.copy(isDownloading = false) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isDownloading = false,
                        errorMessage = e.localizedMessage ?: "Download or installation failed"
                    )
                }
            }
        }
    }
}
