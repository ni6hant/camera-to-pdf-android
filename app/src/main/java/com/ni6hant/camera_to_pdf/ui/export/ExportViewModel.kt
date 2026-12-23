package com.ni6hant.camera_to_pdf.ui.export

import android.content.ContentResolver
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ni6hant.camera_to_pdf.core.model.Document
import com.ni6hant.camera_to_pdf.core.model.ExportSettings
import com.ni6hant.camera_to_pdf.core.model.ImageQuality
import com.ni6hant.camera_to_pdf.core.model.Page
import com.ni6hant.camera_to_pdf.core.model.PageSizeOption
import com.ni6hant.camera_to_pdf.core.validation.ExportNaming
import com.ni6hant.camera_to_pdf.core.validation.QualityFitter
import com.ni6hant.camera_to_pdf.data.repository.DocumentRepository
import com.ni6hant.camera_to_pdf.processing.pdf.CountingOutputStream
import com.ni6hant.camera_to_pdf.processing.pdf.PdfExporter
import com.ni6hant.camera_to_pdf.processing.pdf.PdfPageInput
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

sealed interface ExportUiState {
    data object Idle : ExportUiState
    data class Exporting(val progress: Float) : ExportUiState
    data class Success(val uri: Uri, val fileName: String, val sizeBytes: Long) : ExportUiState
    data class Failed(val message: String) : ExportUiState
}

/** Exact output size of the current settings, measured with the real encoder. */
sealed interface SizeEstimate {
    data object Idle : SizeEstimate
    data object Calculating : SizeEstimate
    data class Known(val bytes: Long) : SizeEstimate
    data object Unavailable : SizeEstimate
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

    private val _sizeEstimate = MutableStateFlow<SizeEstimate>(SizeEstimate.Idle)
    val sizeEstimate: StateFlow<SizeEstimate> = _sizeEstimate

    /** Target maximum size in KB, or null when not fitting. */
    private val _targetSizeKb = MutableStateFlow<Int?>(null)
    val targetSizeKb: StateFlow<Int?> = _targetSizeKb

    /**
     * Upper bound for the target: the combined size of the page images. A
     * larger PDF target could not add real detail, only encoding overhead.
     */
    private val _maxTargetKb = MutableStateFlow(MAX_TARGET_KB)
    val maxTargetKb: StateFlow<Int> = _maxTargetKb

    private val _fitNote = MutableStateFlow<String?>(null)
    val fitNote: StateFlow<String?> = _fitNote

    private val _fitting = MutableStateFlow(false)
    val fitting: StateFlow<Boolean> = _fitting

    private val _preview = MutableStateFlow<Bitmap?>(null)
    val preview: StateFlow<Bitmap?> = _preview

    private val _previewPageIndex = MutableStateFlow(0)
    val previewPageIndex: StateFlow<Int> = _previewPageIndex

    /** True while the preview or exact size is being recomputed. */
    private val _previewLoading = MutableStateFlow(false)
    val previewLoading: StateFlow<Boolean> = _previewLoading

    private val _exportState = MutableStateFlow<ExportUiState>(ExportUiState.Idle)
    val exportState: StateFlow<ExportUiState> = _exportState

    private var measureJob: Job? = null
    private var fitJob: Job? = null
    private var previewJob: Job? = null
    private var exportJob: Job? = null

    // Only one heavy image/PDF operation at a time: rapid slider changes
    // cancel queued work but never stack concurrent full exports.
    private val heavyWorkMutex = Mutex()

    init {
        viewModelScope.launch {
            repository.observeDocument(documentId).first()?.let { doc ->
                // Locale-stable, 12-hour default name based on when the
                // document was created (stable across re-exports).
                _settings.update {
                    it.copy(fileName = ExportNaming.defaultPdfName(doc.createdAt))
                }
            }
        }
        viewModelScope.launch {
            pages.collect { list ->
                if (list.isNotEmpty()) {
                    val sourceBytes = list.sumOf { File(it.processedPath).length() }
                    val maxKb = (sourceBytes / 1024).toInt()
                        .coerceIn(MIN_TARGET_KB, MAX_TARGET_KB)
                    _maxTargetKb.value = maxKb
                    _targetSizeKb.update { current ->
                        current?.coerceAtMost(maxKb)
                    }
                    _previewPageIndex.update { it.coerceIn(0, list.size - 1) }
                    scheduleMeasurement()
                    schedulePreview()
                }
            }
        }
    }

    fun setPageSize(option: PageSizeOption) {
        _settings.update { it.copy(pageSize = option) }
        scheduleMeasurement()
        schedulePreview()
    }

    fun setQualitySlider(value: Int) {
        _settings.update { it.copy(quality = ImageQuality.fromSlider(value)) }
        _fitNote.value = null
        scheduleMeasurement()
        schedulePreview()
    }

    fun setFileName(name: String) {
        _settings.update { it.copy(fileName = name) }
    }

    // ------------------------------------------------------------ target fit

    fun setTargetSizeKb(kb: Int?) {
        _targetSizeKb.value = kb?.coerceIn(MIN_TARGET_KB, _maxTargetKb.value)
        fitJob?.cancel()
        _fitNote.value = null
        if (kb == null) {
            _fitting.value = false
            return
        }
        fitJob = viewModelScope.launch {
            delay(450)
            _fitting.value = true
            try {
                val pageList = repository.getPages(documentId)
                if (pageList.isEmpty()) return@launch
                val inputs = pageList.map { PdfPageInput(it.processedPath, 0f, it.ocrLayout) }
                val target = (_targetSizeKb.value ?: return@launch) * 1024L
                val pageSize = _settings.value.pageSize
                val best = QualityFitter.fit(target, maxIterations = 5) { quality ->
                    val candidate = ExportSettings(
                        pageSize = pageSize,
                        quality = ImageQuality.fromSlider(quality),
                        fileName = _settings.value.fileName
                    )
                    measurePdfSize(inputs, candidate)
                }
                val current = _settings.value.quality.sliderValue
                if (best < current) {
                    _settings.update { it.copy(quality = ImageQuality.fromSlider(best)) }
                    _fitNote.value = "Quality lowered to fit under $_targetSizeKb KB"
                } else {
                    // Never increase quality just to fill a target: the
                    // current output already fits.
                    _fitNote.value = "Already under target at the current quality"
                }
                scheduleMeasurement()
                schedulePreview()
            } finally {
                _fitting.value = false
            }
        }
    }

    // ----------------------------------------------------------- measurement

    private fun scheduleMeasurement() {
        measureJob?.cancel()
        measureJob = viewModelScope.launch {
            delay(350)
            val pageList = repository.getPages(documentId)
            if (pageList.isEmpty()) {
                _sizeEstimate.value = SizeEstimate.Idle
                return@launch
            }
            _sizeEstimate.value = SizeEstimate.Calculating
            val snapshot = _settings.value
            val size = runCatching {
                measurePdfSize(
                    pageList.map { PdfPageInput(it.processedPath, 0f, it.ocrLayout) },
                    snapshot
                )
            }.getOrNull()
            _sizeEstimate.value = if (size != null && size > 0) {
                SizeEstimate.Known(size)
            } else {
                SizeEstimate.Unavailable
            }
        }
    }

    /** Runs the real exporter into a counting stream (exact byte size). */
    private suspend fun measurePdfSize(
        inputs: List<PdfPageInput>,
        settings: ExportSettings
    ): Long = withContext(Dispatchers.IO) {
        heavyWorkMutex.withLock {
            val counter = CountingOutputStream()
            exporter.export(counter, inputs, settings)
            counter.bytesWritten
        }
    }

    // -------------------------------------------------------------- preview

    fun selectPreviewPage(index: Int) {
        val count = pages.value.size
        if (count == 0) return
        _previewPageIndex.value = index.coerceIn(0, count - 1)
        schedulePreview()
    }

    private fun schedulePreview() {
        previewJob?.cancel()
        _previewLoading.value = true
        previewJob = viewModelScope.launch {
            delay(250)
            val pageList = repository.getPages(documentId)
            if (pageList.isEmpty()) {
                _previewLoading.value = false
                return@launch
            }
            val index = _previewPageIndex.value.coerceIn(0, pageList.size - 1)
            val page = pageList[index]
            val snapshot = _settings.value
            val bitmap = withContext(Dispatchers.IO) {
                heavyWorkMutex.withLock {
                    runCatching {
                        exporter.renderPagePreview(
                            PdfPageInput(page.processedPath, 0f, page.ocrLayout),
                            snapshot
                        )
                    }.getOrNull()
                }
            }
            if (!isActive) return@launch
            if (bitmap != null) _preview.value = bitmap
            _previewLoading.value = false
        }
    }

    // --------------------------------------------------------------- export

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
                            pages = pageList.map { PdfPageInput(it.processedPath, 0f, it.ocrLayout) },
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

    companion object {
        const val MIN_TARGET_KB = 50
        const val MAX_TARGET_KB = 10240
    }
}
