package fr.descentecanyon.app.ui.canyon

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.descentecanyon.app.core.ui.R
import fr.descentecanyon.app.domain.model.CanyonPdf
import fr.descentecanyon.app.domain.repository.CanyonPdfRepository
import fr.descentecanyon.app.ui.common.UiText
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CanyonPdfUiState(
    val documents: List<CanyonPdf> = emptyList(),
    val currentInstallationId: String = "",
    val isSyncing: Boolean = false,
    val isUploading: Boolean = false,
    val isDeleting: Boolean = false,
    val downloadingIds: Set<String> = emptySet(),
    val message: UiText? = null,
)

private data class CanyonPdfTransientState(
    val isSyncing: Boolean = false,
    val isUploading: Boolean = false,
    val isDeleting: Boolean = false,
    val downloadingIds: Set<String> = emptySet(),
    val message: UiText? = null,
)

@HiltViewModel
class CanyonPdfViewModel @Inject constructor(savedStateHandle: SavedStateHandle, private val pdfRepository: CanyonPdfRepository) :
    ViewModel() {

    private val canyonId: Int = savedStateHandle["canyonId"] ?: throw IllegalArgumentException("canyonId is required")
    private val currentInstallationId: String = pdfRepository.getCurrentInstallationId()
    private val transient = MutableStateFlow(CanyonPdfTransientState())

    val uiState: StateFlow<CanyonPdfUiState> = combine(
        pdfRepository.getPdfsForCanyon(canyonId),
        transient,
    ) { docs, state ->
        CanyonPdfUiState(
            documents = docs,
            currentInstallationId = currentInstallationId,
            isSyncing = state.isSyncing,
            isUploading = state.isUploading,
            isDeleting = state.isDeleting,
            downloadingIds = state.downloadingIds,
            message = state.message,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        CanyonPdfUiState(currentInstallationId = currentInstallationId),
    )

    init {
        sync()
    }

    fun sync() {
        if (transient.value.isSyncing) return
        transient.update { it.copy(isSyncing = true) }
        viewModelScope.launch {
            pdfRepository.syncPdfsForCanyon(canyonId)
            transient.update { it.copy(isSyncing = false) }
        }
    }

    fun upload(fileUriString: String, fileName: String, fileSize: Long) {
        if (transient.value.isUploading) return
        if (fileSize > MAX_FILE_SIZE_BYTES) {
            transient.update { it.copy(message = UiText.res(R.string.pdf_error_limit_100mb)) }
            return
        }
        transient.update { it.copy(isUploading = true, message = null) }
        viewModelScope.launch {
            val result = pdfRepository.uploadPdf(canyonId, fileUriString, fileName, fileSize)
            transient.update {
                it.copy(
                    isUploading = false,
                    message = UiText.res(if (result.isSuccess) R.string.pdf_upload_success else R.string.pdf_upload_error),
                )
            }
            if (result.isSuccess) {
                sync()
            }
        }
    }

    fun download(pdf: CanyonPdf) {
        if (pdf.serverPdfId in transient.value.downloadingIds) return
        transient.update { it.copy(downloadingIds = it.downloadingIds + pdf.serverPdfId) }
        viewModelScope.launch {
            val result = pdfRepository.downloadPdfFile(pdf)
            transient.update {
                it.copy(
                    downloadingIds = it.downloadingIds - pdf.serverPdfId,
                    message = if (result.isFailure) UiText.res(R.string.pdf_download_error) else it.message,
                )
            }
        }
    }

    fun openExternal(pdf: CanyonPdf) {
        if (pdf.isDownloaded && !pdf.localPath.isNullOrBlank()) {
            val result = pdfRepository.openPdfWithExternalApp(pdf)
            if (result.isFailure) {
                transient.update { it.copy(message = UiText.res(R.string.pdf_open_error)) }
            }
            return
        }
        if (pdf.serverPdfId in transient.value.downloadingIds) return
        transient.update { it.copy(downloadingIds = it.downloadingIds + pdf.serverPdfId) }
        viewModelScope.launch {
            val dlResult = pdfRepository.downloadPdfFile(pdf)
            transient.update { it.copy(downloadingIds = it.downloadingIds - pdf.serverPdfId) }
            dlResult.onSuccess { localPath ->
                val openResult = pdfRepository.openPdfWithExternalApp(pdf.copy(isDownloaded = true, localPath = localPath))
                if (openResult.isFailure) {
                    transient.update { it.copy(message = UiText.res(R.string.pdf_open_error)) }
                }
            }.onFailure {
                transient.update { it.copy(message = UiText.res(R.string.pdf_download_error)) }
            }
        }
    }

    fun delete(pdf: CanyonPdf, onFinished: () -> Unit = {}) {
        if (transient.value.isDeleting) return
        transient.update { it.copy(isDeleting = true, message = null) }
        viewModelScope.launch {
            val result = pdfRepository.deletePdf(pdf)
            transient.update {
                it.copy(
                    isDeleting = false,
                    message = UiText.res(if (result.isSuccess) R.string.pdf_delete_success else R.string.pdf_delete_error),
                )
            }
            onFinished()
            if (result.isSuccess) {
                sync()
            }
        }
    }

    fun consumeMessage() {
        transient.update { it.copy(message = null) }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
        const val MAX_FILE_SIZE_BYTES = 100L * 1024L * 1024L
    }
}
