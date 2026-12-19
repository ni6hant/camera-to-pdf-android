package com.cameratopdf.ui.editor

import android.content.ContentResolver
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cameratopdf.core.model.Document
import com.cameratopdf.core.model.EnhancementMode
import com.cameratopdf.core.model.OcrStatus
import com.cameratopdf.core.model.Page
import com.cameratopdf.core.model.Quad
import com.cameratopdf.core.storage.FileStore
import com.cameratopdf.core.validation.CropGeometry
import com.cameratopdf.core.validation.RotationMapping
import com.cameratopdf.data.repository.DocumentRepository
import com.cameratopdf.processing.Bitmaps
import com.cameratopdf.processing.DefaultDocumentImageProcessor
import com.cameratopdf.processing.DocumentImageProcessor
import com.cameratopdf.processing.ocr.OcrEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt

/**
 * A page being reviewed. Pages are committed into the document automatically
 * (no confirm step); adjusting crop/enhancement/rotation reprocesses the
 * committed page in place.
 */
data class PendingPage(
    val pageId: String,
    val sourceFile: File,
    val sourcePreview: Bitmap,
    /** Crop quad in [sourcePreview] pixel coordinates. */
    val quad: Quad,
    val detected: Boolean,
    val confidence: Float,
    val enhancement: EnhancementMode = EnhancementMode.ORIGINAL,
    val rotationDegrees: Float = 0f,
    /** Cropped result shown in the page strip; refreshed after every reprocess. */
    val stripPreview: Bitmap? = null,
    /** Enhanced preview shown in the main area. */
    val preview: Bitmap? = null,
    val previewing: Boolean = false,
    val detecting: Boolean = false,
    val processing: Boolean = false,
    val committed: Boolean = false
)

data class EditorUiState(
    val document: Document? = null,
    val pages: List<Page> = emptyList(),
    val loading: Boolean = true,
    val pending: List<PendingPage> = emptyList(),
    val selectedPending: Int = 0,
    val importing: Boolean = false,
    val importRemaining: Int = 0,
    val importTotal: Int = 0,
    val deleted: Boolean = false
)

class EditorViewModel(
    private val repository: DocumentRepository,
    private val fileStore: FileStore,
    private val processor: DocumentImageProcessor,
    private val ocrEngine: OcrEngine,
    private val contentResolver: ContentResolver,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    val documentId: String = checkNotNull(savedStateHandle.get<String>(ARG_DOCUMENT_ID)) {
        "documentId argument missing"
    }

    private data class LocalState(
        val pending: List<PendingPage> = emptyList(),
        val selectedPending: Int = 0,
        val importing: Boolean = false,
        val importRemaining: Int = 0,
        val importTotal: Int = 0,
        val deleted: Boolean = false
    )

    private val local = MutableStateFlow(LocalState())

    val uiState: StateFlow<EditorUiState> =
        combine(
            repository.observeDocument(documentId),
            repository.observePages(documentId),
            local
        ) { document, pages, localState ->
            EditorUiState(
                document = document,
                pages = pages,
                loading = false,
                pending = localState.pending,
                selectedPending = localState.selectedPending.coerceIn(
                    0,
                    (localState.pending.size - 1).coerceAtLeast(0)
                ),
                importing = localState.importing,
                importRemaining = localState.importRemaining,
                importTotal = localState.importTotal,
                deleted = localState.deleted
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EditorUiState())

    private val messagesChannel = Channel<String>(Channel.BUFFERED)
    val messages = messagesChannel.receiveAsFlow()

    private val detectionMutex = Mutex()
    private val detectJobs = mutableMapOf<String, Job>()
    private val previewJobs = mutableMapOf<String, Job>()
    private val processJobs = mutableMapOf<String, Job>()
    private val ocrJobs = mutableMapOf<String, Job>()
    private val rotationJobs = mutableMapOf<String, Job>()

    // ---------------------------------------------------------------- import

    fun onImagesPicked(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            local.update {
                it.copy(importing = true, importTotal = uris.size, importRemaining = uris.size)
            }
            for (uri in uris) {
                if (local.value.pending.size >= MAX_PENDING_PAGES) {
                    emit(MESSAGE_PAGE_LIMIT)
                    break
                }
                stageAndAdd(uri)
                local.update {
                    it.copy(importRemaining = (it.importRemaining - 1).coerceAtLeast(0))
                }
            }
            local.update { it.copy(importing = false, importRemaining = 0) }
        }
    }

    private suspend fun stageAndAdd(uri: Uri) {
        val target = fileStore.newStagingFile()
        var ok = withContext(Dispatchers.IO) {
            runCatching { Bitmaps.normalizeUriToFile(contentResolver, uri, target) }
                .getOrDefault(false)
        }
        if (!ok) {
            ok = withContext(Dispatchers.IO) {
                runCatching { Bitmaps.normalizeUriToFile(contentResolver, uri, target) }
                    .getOrDefault(false)
            }
        }
        if (!ok) {
            target.delete()
            emit(MESSAGE_IMPORT_FAILED)
            return
        }
        val preview = withContext(Dispatchers.IO) { Bitmaps.decodeFile(target, REVIEW_PREVIEW_DIM) }
        if (preview == null) {
            target.delete()
            emit(MESSAGE_IMPORT_FAILED)
            return
        }
        val page = PendingPage(
            pageId = UUID.randomUUID().toString(),
            sourceFile = target,
            sourcePreview = preview,
            quad = Quad.fullImage(preview.width, preview.height),
            detected = false,
            confidence = 0f,
            detecting = true
        )
        local.update { it.copy(pending = it.pending + page) }
        runDetection(page.pageId)
    }

    // -------------------------------------------------------------- pending

    fun selectPending(index: Int) {
        val clamped = index.coerceIn(0, (local.value.pending.size - 1).coerceAtLeast(0))
        local.update { it.copy(selectedPending = clamped) }
        local.value.pending.getOrNull(clamped)?.let { page ->
            if (page.preview == null && !page.previewing) schedulePreview(page.pageId)
        }
    }

    fun movePending(offset: Int) {
        val state = local.value
        val from = state.selectedPending
        val to = (from + offset).coerceIn(0, (state.pending.size - 1).coerceAtLeast(0))
        if (from == to || state.pending.isEmpty()) return
        val reordered = state.pending.toMutableList()
        val item = reordered.removeAt(from)
        reordered.add(to, item)
        local.update { it.copy(pending = reordered, selectedPending = to) }
        // Keep the persisted document order in sync when the page is already
        // committed.
        if (item.committed) {
            viewModelScope.launch { repository.movePage(documentId, item.pageId, offset) }
        }
    }

    fun removePending(pageId: String) {
        val page = local.value.pending.firstOrNull { it.pageId == pageId } ?: return
        cancelJobs(pageId)
        local.update { state ->
            val remaining = state.pending.filterNot { it.pageId == pageId }
            state.copy(
                pending = remaining,
                selectedPending = state.selectedPending.coerceIn(0, (remaining.size - 1).coerceAtLeast(0))
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.deletePage(pageId) }
            page.sourceFile.delete()
        }
    }

    /** Leaves review. Pages are already committed, so nothing needs saving. */
    fun finishReview() {
        val remaining = local.value.pending
        remaining.forEach { cancelJobs(it.pageId) }
        local.update { it.copy(pending = emptyList(), selectedPending = 0) }
        viewModelScope.launch(Dispatchers.IO) {
            remaining.forEach { it.sourceFile.delete() }
        }
    }

    private fun PendingPage.normalizedQuad(): Quad {
        val (width, height) = RotationMapping.rotatedSize(
            sourcePreview.width,
            sourcePreview.height,
            rotationDegrees
        )
        val w = width.toFloat()
        val h = height.toFloat()
        return Quad(
            com.cameratopdf.core.model.Vec2(quad.topLeft.x / w, quad.topLeft.y / h),
            com.cameratopdf.core.model.Vec2(quad.topRight.x / w, quad.topRight.y / h),
            com.cameratopdf.core.model.Vec2(quad.bottomRight.x / w, quad.bottomRight.y / h),
            com.cameratopdf.core.model.Vec2(quad.bottomLeft.x / w, quad.bottomLeft.y / h)
        )
    }

    private fun pendingPage(pageId: String): PendingPage? =
        local.value.pending.firstOrNull { it.pageId == pageId }

    private fun selectedPage(): PendingPage? =
        local.value.pending.getOrNull(local.value.selectedPending)

    private fun updatePending(pageId: String, transform: (PendingPage) -> PendingPage) {
        local.update { state ->
            state.copy(pending = state.pending.map { if (it.pageId == pageId) transform(it) else it })
        }
    }

    private fun cancelJobs(pageId: String) {
        detectJobs.remove(pageId)?.cancel()
        previewJobs.remove(pageId)?.cancel()
        processJobs.remove(pageId)?.cancel()
        ocrJobs.remove(pageId)?.cancel()
        rotationJobs.remove(pageId)?.cancel()
    }

    // ------------------------------------------------------------- detection

    /** Preview bitmap with the page rotation applied (may be the original). */
    private fun rotatedPreview(page: PendingPage): Bitmap {
        val normalized = RotationMapping.normalized(page.rotationDegrees)
        return if (normalized == 0f) {
            page.sourcePreview
        } else {
            Bitmaps.rotate(page.sourcePreview.copy(Bitmap.Config.ARGB_8888, false), normalized)
        }
    }

    private fun rotatedPreviewSize(page: PendingPage): Pair<Int, Int> =
        RotationMapping.rotatedSize(page.sourcePreview.width, page.sourcePreview.height, page.rotationDegrees)

    private fun runDetection(pageId: String) {
        detectJobs[pageId]?.cancel()
        detectJobs[pageId] = viewModelScope.launch {
            detectionMutex.withLock {
                val page = pendingPage(pageId) ?: return@launch
                val rotated = rotatedPreview(page)
                val detection = try {
                    runCatching { processor.detect(rotated) }.getOrNull()
                } finally {
                    if (rotated !== page.sourcePreview) rotated.recycle()
                }
                if (!isActive) return@launch
                val (rotW, rotH) = rotatedPreviewSize(page)
                val quad = detection?.quad ?: Quad.fullImage(rotW, rotH)
                updatePending(pageId) {
                    it.copy(
                        quad = quad,
                        detected = detection?.detected == true,
                        confidence = detection?.confidence ?: 0f,
                        detecting = false
                    )
                }
            }
            // Commit (or refresh) after detection settles.
            processPage(pageId, immediate = true)
            if (selectedPage()?.pageId == pageId) schedulePreview(pageId)
        }
    }

    fun onAutoDetect() {
        val page = selectedPage() ?: return
        if (page.detecting) return
        previewJobs.remove(page.pageId)?.cancel()
        updatePending(page.pageId) { it.copy(detecting = true) }
        runDetection(page.pageId)
    }

    fun onCancelAutoDetect() {
        val page = selectedPage() ?: return
        detectJobs.remove(page.pageId)?.cancel()
        updatePending(page.pageId) { it.copy(detecting = false) }
    }

    // ---------------------------------------------------- crop/effects/rotate

    fun onQuadChange(quad: Quad) {
        val page = selectedPage() ?: return
        val (rotW, rotH) = rotatedPreviewSize(page)
        val clamped = CropGeometry.clampToBounds(quad, rotW, rotH)
        updatePending(page.pageId) { it.copy(quad = clamped) }
        schedulePreview(page.pageId)
        processPage(page.pageId)
    }

    fun onEnhancementSelected(mode: EnhancementMode) {
        val page = selectedPage() ?: return
        if (page.enhancement == mode) return
        updatePending(page.pageId) { it.copy(enhancement = mode) }
        schedulePreview(page.pageId)
        processPage(page.pageId)
    }

    fun onRotationChanged(degrees: Float) {
        val page = selectedPage() ?: return
        val snapped = (degrees * 10f).roundToInt() / 10f
        if (snapped == page.rotationDegrees) return
        // The quad lives in rotated space, so re-express it for the new angle.
        val remapped = RotationMapping.remapQuad(
            page.quad,
            page.sourcePreview.width,
            page.sourcePreview.height,
            page.rotationDegrees,
            snapped
        )
        updatePending(page.pageId) { it.copy(rotationDegrees = snapped, quad = remapped) }
        // Central preview reflects the rotation immediately.
        schedulePreview(page.pageId)
        // Re-run detection once the user stops adjusting.
        scheduleRotationDetection(page.pageId)
    }

    private fun scheduleRotationDetection(pageId: String) {
        rotationJobs[pageId]?.cancel()
        rotationJobs[pageId] = viewModelScope.launch {
            delay(700)
            val page = pendingPage(pageId) ?: return@launch
            if (page.detecting) return@launch
            updatePending(pageId) { it.copy(detecting = true) }
            runDetection(pageId)
        }
    }

    fun onResetCrop() {
        val page = selectedPage() ?: return
        val (rotW, rotH) = rotatedPreviewSize(page)
        updatePending(page.pageId) {
            it.copy(quad = Quad.fullImage(rotW, rotH))
        }
        schedulePreview(page.pageId)
        processPage(page.pageId)
    }

    private fun schedulePreview(pageId: String) {
        previewJobs[pageId]?.cancel()
        previewJobs[pageId] = viewModelScope.launch {
            delay(220)
            val page = pendingPage(pageId) ?: return@launch
            updatePending(pageId) { it.copy(previewing = true) }
            val rotated = rotatedPreview(page)
            val preview = try {
                runCatching {
                    processor.preview(rotated, page.quad, page.enhancement, PREVIEW_MAX_DIM)
                }.getOrNull()
            } finally {
                if (rotated !== page.sourcePreview) rotated.recycle()
            }
            if (!isActive) return@launch
            val current = pendingPage(pageId) ?: return@launch
            if (current.quad == page.quad &&
                current.enhancement == page.enhancement &&
                current.rotationDegrees == page.rotationDegrees
            ) {
                updatePending(pageId) { it.copy(preview = preview, previewing = false) }
            }
        }
    }

    // ------------------------------------------------------------- processing

    /**
     * Warps/enhances the page and writes the result. The first run commits the
     * page into the document; later runs update it in place.
     */
    private fun processPage(pageId: String, immediate: Boolean = false) {
        processJobs[pageId]?.cancel()
        processJobs[pageId] = viewModelScope.launch {
            if (!immediate) delay(450)
            val page = pendingPage(pageId) ?: return@launch
            if (page.detecting) return@launch
            updatePending(pageId) { it.copy(processing = true) }
            var full: Bitmap? = null
            var rotatedFull: Bitmap? = null
            var corrected: Bitmap? = null
            var enhanced: Bitmap? = null
            var thumb: Bitmap? = null
            try {
                full = withContext(Dispatchers.IO) {
                    Bitmaps.decodeFile(page.sourceFile, Bitmaps.MAX_SOURCE_DIMENSION)
                } ?: throw IllegalStateException("Source image could not be decoded")

                // Rotation happens before cropping: the quad is expressed in
                // the rotated image's coordinate space.
                rotatedFull = Bitmaps.rotate(full, page.rotationDegrees)
                val (rotPreviewW, rotPreviewH) = rotatedPreviewSize(page)
                val scaleX = rotatedFull.width.toFloat() / rotPreviewW
                val scaleY = rotatedFull.height.toFloat() / rotPreviewH
                val quadFull = CropGeometry.scaleQuad(page.quad, scaleX, scaleY)
                if (!CropGeometry.validate(quadFull, rotatedFull.width, rotatedFull.height).isValid) {
                    emit(MESSAGE_INVALID_CROP)
                    updatePending(pageId) { it.copy(processing = false) }
                    return@launch
                }

                corrected = processor.correctPerspective(rotatedFull, quadFull, DefaultDocumentImageProcessor.MAX_OUTPUT_DIM)
                enhanced = processor.enhance(corrected, page.enhancement)
                if (enhanced !== corrected) corrected.recycle()
                corrected = null
                thumb = Bitmaps.thumbnail(enhanced, THUMB_DIM)

                val sourceTarget = fileStore.sourceFile(documentId, pageId)
                sourceTarget.parentFile?.mkdirs()
                if (!sourceTarget.exists() || sourceTarget.length() == 0L) {
                    check(page.sourceFile.copyTo(sourceTarget, overwrite = true).length() > 0L)
                }
                fileStore.writeProcessed(documentId, pageId, enhanced)
                fileStore.writeThumbnail(documentId, pageId, thumb)

                if (!page.committed) {
                    repository.insertPage(
                        documentId = documentId,
                        pageId = pageId,
                        sourcePath = sourceTarget.absolutePath,
                        processedPath = fileStore.processedFile(documentId, pageId).absolutePath,
                        thumbnailPath = fileStore.thumbnailFile(documentId, pageId).absolutePath,
                        width = enhanced.width,
                        height = enhanced.height,
                        enhancement = page.enhancement,
                        rotationDegrees = page.rotationDegrees,
                        crop = page.normalizedQuad()
                    )
                    updatePending(pageId) { it.copy(committed = true) }
                } else {
                    repository.updatePageImage(
                        pageId = pageId,
                        processedPath = fileStore.processedFile(documentId, pageId).absolutePath,
                        thumbnailPath = fileStore.thumbnailFile(documentId, pageId).absolutePath,
                        width = enhanced.width,
                        height = enhanced.height,
                        enhancement = page.enhancement,
                        rotationDegrees = page.rotationDegrees,
                        crop = page.normalizedQuad()
                    )
                }

                // The processed page already includes the rotation.
                val stripBitmap = thumb.copy(Bitmap.Config.ARGB_8888, false)
                updatePending(pageId) { it.copy(stripPreview = stripBitmap, processing = false) }

                // OCR runs automatically; the OCR screen can remove it.
                launchOcr(pageId, enhanced.copy(Bitmap.Config.ARGB_8888, false))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w(TAG, "Page processing failed: ${e.javaClass.simpleName}")
                updatePending(pageId) { it.copy(processing = false) }
                emit(MESSAGE_PAGE_FAILED)
            } finally {
                full?.recycle()
                rotatedFull?.recycle()
                corrected?.recycle()
                enhanced?.recycle()
                thumb?.recycle()
            }
        }
    }

    // ------------------------------------------------------------------- OCR

    private fun launchOcr(pageId: String, bitmap: Bitmap) {
        ocrJobs[pageId]?.cancel()
        ocrJobs[pageId] = viewModelScope.launch {
            try {
                repository.updateOcr(pageId, null, OcrStatus.RUNNING)
                val result = ocrEngine.recognize(bitmap)
                if (!isActive) return@launch
                when {
                    result == null -> repository.updateOcr(pageId, null, OcrStatus.FAILED)
                    result.text.isBlank() -> repository.updateOcr(pageId, null, OcrStatus.EMPTY)
                    else -> repository.updateOcr(pageId, result.text, OcrStatus.DONE)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w(TAG, "OCR failed: ${e.javaClass.simpleName}")
                runCatching { repository.updateOcr(pageId, null, OcrStatus.FAILED) }
            } finally {
                bitmap.recycle()
            }
        }
    }

    // ------------------------------------------------------------ page edits

    fun rotatePage(pageId: String, deltaDegrees: Float) {
        viewModelScope.launch(Dispatchers.IO) {
            val page = repository.getPage(pageId) ?: return@launch
            val decoded = Bitmaps.decodeFile(File(page.processedPath), Bitmaps.MAX_SOURCE_DIMENSION)
                ?: return@launch
            var rotated: Bitmap? = null
            var thumb: Bitmap? = null
            try {
                rotated = Bitmaps.rotate(decoded, deltaDegrees)
                thumb = Bitmaps.thumbnail(rotated, 360)
                fileStore.writeProcessed(page.documentId, pageId, rotated)
                fileStore.writeThumbnail(page.documentId, pageId, thumb)
                repository.updatePageImage(
                    pageId = pageId,
                    processedPath = fileStore.processedFile(page.documentId, pageId).absolutePath,
                    thumbnailPath = fileStore.thumbnailFile(page.documentId, pageId).absolutePath,
                    width = rotated.width,
                    height = rotated.height,
                    enhancement = page.enhancement,
                    rotationDegrees = page.rotationDegrees,
                    crop = page.crop
                )
            } catch (e: Exception) {
                android.util.Log.w(TAG, "Rotate failed: ${e.javaClass.simpleName}")
            } finally {
                rotated?.recycle()
                thumb?.recycle()
            }
        }
    }

    fun movePage(pageId: String, offset: Int) {
        viewModelScope.launch { repository.movePage(documentId, pageId, offset) }
    }

    fun duplicatePage(pageId: String) {
        viewModelScope.launch { repository.duplicatePage(pageId) }
    }

    fun deletePage(pageId: String) {
        viewModelScope.launch { repository.deletePage(pageId) }
    }

    fun renameDocument(title: String) {
        viewModelScope.launch { repository.renameDocument(documentId, title) }
    }

    fun deleteDocument() {
        viewModelScope.launch {
            repository.deleteDocument(documentId)
            local.update { it.copy(deleted = true) }
        }
    }

    private fun emit(message: String) {
        messagesChannel.trySend(message)
    }

    companion object {
        const val ARG_DOCUMENT_ID = "documentId"
        private const val TAG = "EditorViewModel"
        private const val REVIEW_PREVIEW_DIM = 1280
        private const val PREVIEW_MAX_DIM = 640
        private const val THUMB_DIM = 360
        const val MAX_PENDING_PAGES = 12

        const val MESSAGE_IMPORT_FAILED = "Could not read the selected image."
        const val MESSAGE_NO_DETECTION = "No page edges detected. Adjust the corners manually."
        const val MESSAGE_INVALID_CROP = "The crop area is invalid. Adjust the corners."
        const val MESSAGE_PAGE_FAILED = "Could not process the page. Try adjusting the corners."
        const val MESSAGE_PAGE_LIMIT = "Up to $MAX_PENDING_PAGES images can be reviewed at once."
    }
}
