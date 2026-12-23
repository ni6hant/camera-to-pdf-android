package com.ni6hant.camera_to_pdf.ui.ocr

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ni6hant.camera_to_pdf.core.model.OcrStatus
import com.ni6hant.camera_to_pdf.core.model.Page
import com.ni6hant.camera_to_pdf.core.ocr.OcrScript
import com.ni6hant.camera_to_pdf.data.repository.DocumentRepository
import com.ni6hant.camera_to_pdf.data.settings.SettingsRepository
import com.ni6hant.camera_to_pdf.processing.Bitmaps
import com.ni6hant.camera_to_pdf.processing.ocr.OcrEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class OcrViewModel(
    private val repository: DocumentRepository,
    private val ocrEngine: OcrEngine,
    private val settings: SettingsRepository,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    val documentId: String = checkNotNull(savedStateHandle.get<String>("documentId"))

    val pages: StateFlow<List<Page>> = repository.observePages(documentId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running

    private val _progress = MutableStateFlow(0 to 0)
    val progress: StateFlow<Pair<Int, Int>> = _progress

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    /**
     * Scripts the user wants to try. Starts from the saved preference (which
     * follows the device language, always including Latin), so a mixed
     * English/Hindi page recognizes both scripts out of the box.
     */
    private val _selectedScripts = MutableStateFlow(
        settings.enabledScripts.value.ifEmpty { setOf(OcrScript.LATIN) }
    )
    val selectedScripts: StateFlow<Set<OcrScript>> = _selectedScripts

    fun toggleScript(script: OcrScript) {
        val current = _selectedScripts.value
        val next = if (script in current) current - script else current + script
        _selectedScripts.value = next
        if (next.isNotEmpty()) settings.setEnabledScripts(next)
    }

    /** Removes recognized text from a page (OCR stays off until re-run). */
    fun remove(pageId: String) {
        viewModelScope.launch { repository.updateOcr(pageId, null, OcrStatus.NONE) }
    }

    /** Removes recognized text from every page of the document. */
    fun removeAll() {
        viewModelScope.launch { repository.clearOcr(documentId) }
    }

    fun runAll(only: Set<String>? = null) {
        if (_running.value) return
        val scripts = _selectedScripts.value
        if (scripts.isEmpty()) {
            _error.value = "Select at least one script."
            return
        }
        viewModelScope.launch {
            _running.value = true
            _error.value = null
            try {
                val current = repository.getPages(documentId)
                    .filter { only == null || it.id in only }
                _progress.value = 0 to current.size
                current.forEachIndexed { index, page ->
                    repository.updateOcr(page.id, page.ocrText, OcrStatus.RUNNING, page.ocrLayout)
                    try {
                        val bitmap = withContext(Dispatchers.IO) {
                            // The processed page already includes the rotation.
                            Bitmaps.decodeFile(File(page.processedPath), 2000)
                        }
                        if (bitmap == null) {
                            repository.updateOcr(page.id, null, OcrStatus.FAILED)
                        } else {
                            try {
                                val result = ocrEngine.recognize(bitmap, scripts)
                                when {
                                    result == null -> repository.updateOcr(page.id, null, OcrStatus.FAILED)
                                    result.text.isBlank() -> repository.updateOcr(page.id, null, OcrStatus.EMPTY)
                                    else -> repository.updateOcr(page.id, result.text, OcrStatus.DONE, result.layout)
                                }
                            } catch (e: Exception) {
                                repository.updateOcr(page.id, null, OcrStatus.FAILED)
                            } finally {
                                bitmap.recycle()
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        repository.updateOcr(page.id, null, OcrStatus.FAILED)
                    }
                    _progress.value = index + 1 to current.size
                }
            } finally {
                _running.value = false
            }
        }
    }
}
