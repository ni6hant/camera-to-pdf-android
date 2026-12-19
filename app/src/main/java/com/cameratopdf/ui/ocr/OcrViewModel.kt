package com.cameratopdf.ui.ocr

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cameratopdf.core.model.OcrStatus
import com.cameratopdf.core.model.Page
import com.cameratopdf.data.repository.DocumentRepository
import com.cameratopdf.processing.Bitmaps
import com.cameratopdf.processing.ocr.OcrEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class OcrViewModel(
    private val repository: DocumentRepository,
    private val ocrEngine: OcrEngine,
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

    init {
        // OCR runs by default: recognize any page that has no text yet.
        viewModelScope.launch {
            val first = pages.filter { it.isNotEmpty() }.first()
            val missing = first.filter { it.ocrStatus == OcrStatus.NONE }.map { it.id }.toSet()
            if (missing.isNotEmpty()) runAll(missing)
        }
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
        viewModelScope.launch {
            _running.value = true
            _error.value = null
            try {
                val current = repository.getPages(documentId)
                    .filter { only == null || it.id in only }
                _progress.value = 0 to current.size
                current.forEachIndexed { index, page ->
                    repository.updateOcr(page.id, page.ocrText, OcrStatus.RUNNING)
                    try {
                        val bitmap = withContext(Dispatchers.IO) {
                            Bitmaps.decodeFile(File(page.processedPath), 2000)?.let { decoded ->
                                if (page.rotationDegrees % 360f != 0f) {
                                    Bitmaps.rotate(decoded, page.rotationDegrees)
                                } else {
                                    decoded
                                }
                            }
                        }
                        if (bitmap == null) {
                            repository.updateOcr(page.id, null, OcrStatus.FAILED)
                        } else {
                            try {
                                val result = ocrEngine.recognize(bitmap)
                                when {
                                    result == null -> repository.updateOcr(page.id, null, OcrStatus.FAILED)
                                    result.text.isBlank() -> repository.updateOcr(page.id, null, OcrStatus.EMPTY)
                                    else -> repository.updateOcr(page.id, result.text, OcrStatus.DONE)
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
