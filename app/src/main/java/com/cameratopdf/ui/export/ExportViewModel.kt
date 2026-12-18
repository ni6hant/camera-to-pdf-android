package com.cameratopdf.ui.export

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cameratopdf.core.model.Document
import com.cameratopdf.core.model.ExportSettings
import com.cameratopdf.core.model.Page
import com.cameratopdf.core.model.PageSizeOption
import com.cameratopdf.core.model.QualityPreset
import com.cameratopdf.core.validation.FilenameValidator
import com.cameratopdf.data.repository.DocumentRepository
import com.cameratopdf.processing.pdf.PdfExporter
import com.cameratopdf.processing.pdf.PdfPageInput
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ExportUiState {
    data object Idle : ExportUiState
    data class Exporting(val progress: Float) : ExportUiState
    data class Success(val uri: Uri, val fileName: String, val sizeBytes: Long) : ExportUiState
    data class Failed(val message: String) : ExportUiState
}

class ExportViewModel(
    private val repository: DocumentRepository,
    private val exporter: PdfExporter,
    private val contentResolver: ContentResolver,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    val documentId: String = checkNotNull(savedStateHandle.get<String>("documentId"))

    val document: StateFlow<Document?> = repository.observeDocument(documentId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val pages: StateFlow<List<Page>> = repository.observePages(documentId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _settings = MutableStateFlow(ExportSettings())
    val settings: StateFlow<ExportSettings> = _settings

    private val _exportState = MutableStateFlow<ExportUiState>(ExportUiState.Idle)
    val exportState: StateFlow<ExportUiState> = _exportState

    private var exportJob: Job? = null

    init {
        viewModelScope.launch {
            repository.observeDocument(documentId).first()?.let { doc ->
                _settings.update { it.copy(fileName = FilenameValidator.sanitize(doc.title)) }
            }
        }
    }

    fun setPageSize(option: PageSizeOption) = _settings.update { it.copy(pageSize = option) }

    fun setQuality(preset: QualityPreset) = _settings.update { it.copy(quality = preset) }

    fun setFileName(name: String) = _settings.update { it.copy(fileName = name) }

    fun export(uri: Uri) {
        if (_exportState.value is ExportUiState.Exporting) return
        exportJob = viewModelScope.launch {
            _exportState.value = ExportUiState.Exporting(0f)
            try {
                val snapshot = _settings.value
                val pageList = repository.getPages(documentId)
                if (pageList.isEmpty()) {
                    _exportState.value = ExportUiState.Failed("There are no pages to export.")
                    return@launch
                }
                withContext(Dispatchers.IO) {
                    val stream = contentResolver.openOutputStream(uri, "w")
                        ?: error("Could not open the selected destination")
                    stream.use { out ->
                        exporter.export(
                            output = out,
                            pages = pageList.map { PdfPageInput(it.processedPath, it.rotationDegrees) },
                            settings = snapshot,
                            onProgress = { progress ->
                                _exportState.value = ExportUiState.Exporting(progress * 0.95f)
                            }
                        )
                    }
                }
                _exportState.value = ExportUiState.Exporting(0.95f)
                // Post-write verification: the stream is closed at this point.
                val size = withContext(Dispatchers.IO) { measureSize(uri) }
                if (size <= 0L) error("The exported file is empty")
                repository.markExported(documentId)
                _exportState.value = ExportUiState.Success(uri, snapshot.fileName, size)
            } catch (e: CancellationException) {
                withContext(NonCancellable + Dispatchers.IO) {
                    runCatching { contentResolver.delete(uri, null, null) }
                }
                _exportState.value = ExportUiState.Idle
                throw e
            } catch (e: Exception) {
                android.util.Log.w("ExportViewModel", "Export failed: ${e.javaClass.simpleName}")
                _exportState.value = ExportUiState.Failed(
                    "The PDF could not be saved. Your draft is unchanged."
                )
            }
        }
    }

    fun cancelExport() {
        exportJob?.cancel()
    }

    /**
     * Determines the written size via the provider, falling back to counting
     * stream bytes when the provider reports no size.
     */
    private fun measureSize(uri: Uri): Long {
        runCatching {
            contentResolver.openAssetFileDescriptor(uri, "r")?.use { fd ->
                if (fd.length > 0) return fd.length
            }
        }
        runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) return cursor.getLong(0)
            }
        }
        var total = 0L
        contentResolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
            }
        }
        return total
    }
}
