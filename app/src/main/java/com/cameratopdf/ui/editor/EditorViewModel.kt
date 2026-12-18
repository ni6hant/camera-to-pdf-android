package com.cameratopdf.ui.editor

import android.content.ContentResolver
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cameratopdf.core.model.Document
import com.cameratopdf.core.model.EnhancementMode
import com.cameratopdf.core.model.Page
import com.cameratopdf.core.model.Quad
import com.cameratopdf.core.storage.FileStore
import com.cameratopdf.core.validation.CropGeometry
import com.cameratopdf.data.repository.DocumentRepository
import com.cameratopdf.processing.Bitmaps
import com.cameratopdf.processing.DefaultDocumentImageProcessor
import com.cameratopdf.processing.DocumentImageProcessor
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

/**
 * A page staged for review but not yet confirmed into the document. Its
 * preview/quad/enhancement are per page, and it must be accepted individually.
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
    val preview: Bitmap? = null,
    val previewing: Boolean = false,
    val detecting: Boolean = false,
    val accepting: Boolean = false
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
    private val acceptJobs = mutableMapOf<String, Job>()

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
            // One retry: content providers occasionally fail a first read.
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
        val preview = withContext(Dispatchers.IO) {
            Bitmaps.decodeFile(target, REVIEW_PREVIEW_DIM)
        }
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
    }

    fun discardPending(pageId: String) {
        cancelJobs(pageId)
        val page = local.value.pending.firstOrNull { it.pageId == pageId } ?: return
        local.update { state ->
            val remaining = state.pending.filterNot { it.pageId == pageId }
            state.copy(
                pending = remaining,
                selectedPending = state.selectedPending.coerceIn(0, (remaining.size - 1).coerceAtLeast(0))
            )
        }
        viewModelScope.launch(Dispatchers.IO) { page.sourceFile.delete() }
    }

    /** Leaves review, discarding unconfirmed pending pages. */
    fun finishReview() {
        val remaining = local.value.pending
        remaining.forEach { cancelJobs(it.pageId) }
        local.update { it.copy(pending = emptyList(), selectedPending = 0) }
        viewModelScope.launch(Dispatchers.IO) { remaining.forEach { it.sourceFile.delete() } }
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
        acceptJobs.remove(pageId)?.cancel()
    }

    // ------------------------------------------------------------- detection

    private fun runDetection(pageId: String) {
        detectJobs[pageId]?.cancel()
        detectJobs[pageId] = viewModelScope.launch {
            detectionMutex.withLock {
                val page = pendingPage(pageId) ?: return@launch
                val detection = runCatching { processor.detect(page.sourcePreview) }.getOrNull()
                if (!isActive) return@launch
                val quad = detection?.quad
                    ?: Quad.fullImage(page.sourcePreview.width, page.sourcePreview.height)
                updatePending(pageId) {
                    it.copy(
                        quad = quad,
                        detected = detection?.detected == true,
                        confidence = detection?.confidence ?: 0f,
                        detecting = false
                    )
                }
                if (selectedPage()?.pageId == pageId) schedulePreview(pageId)
            }
        }
    }

    fun onAutoDetect() {
        val page = selectedPage() ?: return
        if (page.detecting) return
        previewJobs.remove(page.pageId)?.cancel()
        updatePending(page.pageId) { it.copy(detecting = true) }
        runDetection(page.pageId)
    }

    /** Cancels detection for the selected page; the current quad is kept. */
    fun onCancelAutoDetect() {
        val page = selectedPage() ?: return
        detectJobs.remove(page.pageId)?.cancel()
        updatePending(page.pageId) { it.copy(detecting = false) }
    }

    // ------------------------------------------------------------ crop/effects

    fun onQuadChange(quad: Quad) {
        val page = selectedPage() ?: return
        val clamped = CropGeometry.clampToBounds(quad, page.sourcePreview.width, page.sourcePreview.height)
        updatePending(page.pageId) { it.copy(quad = clamped) }
        schedulePreview(page.pageId)
    }

    fun onEnhancementSelected(mode: EnhancementMode) {
        val page = selectedPage() ?: return
        if (page.enhancement == mode) return
        updatePending(page.pageId) { it.copy(enhancement = mode) }
        schedulePreview(page.pageId)
    }

    fun onResetCrop() {
        val page = selectedPage() ?: return
        updatePending(page.pageId) {
            it.copy(quad = Quad.fullImage(it.sourcePreview.width, it.sourcePreview.height))
        }
        schedulePreview(page.pageId)
    }

    private fun schedulePreview(pageId: String) {
        previewJobs[pageId]?.cancel()
        previewJobs[pageId] = viewModelScope.launch {
            delay(220)
            val page = pendingPage(pageId) ?: return@launch
            updatePending(pageId) { it.copy(previewing = true) }
            val preview = runCatching {
                processor.preview(page.sourcePreview, page.quad, page.enhancement, PREVIEW_MAX_DIM)
            }.getOrNull()
            if (!isActive) return@launch
            val current = pendingPage(pageId) ?: return@launch
            if (current.quad == page.quad && current.enhancement == page.enhancement) {
                updatePending(pageId) { it.copy(preview = preview, previewing = false) }
            }
        }
    }

    // ---------------------------------------------------------------- accept

    fun onAcceptPending() {
        val page = selectedPage() ?: return
        if (page.accepting || page.detecting) return
        updatePending(page.pageId) { it.copy(accepting = true) }
        acceptJobs[page.pageId] = viewModelScope.launch {
            var full: Bitmap? = null
            var corrected: Bitmap? = null
            var enhanced: Bitmap? = null
            var thumb: Bitmap? = null
            try {
                full = withContext(Dispatchers.IO) {
                    Bitmaps.decodeFile(page.sourceFile, Bitmaps.MAX_SOURCE_DIMENSION)
                } ?: throw IllegalStateException("Source image could not be decoded")

                val scaleX = full.width.toFloat() / page.sourcePreview.width
                val scaleY = full.height.toFloat() / page.sourcePreview.height
                val quadFull = CropGeometry.scaleQuad(page.quad, scaleX, scaleY)
                if (!CropGeometry.validate(quadFull, full.width, full.height).isValid) {
                    emit(MESSAGE_INVALID_CROP)
                    updatePending(page.pageId) { it.copy(accepting = false) }
                    return@launch
                }

                corrected = processor.correctPerspective(full, quadFull, DefaultDocumentImageProcessor.MAX_OUTPUT_DIM)
                enhanced = processor.enhance(corrected, page.enhancement)
                if (enhanced !== corrected) corrected.recycle()
                corrected = null

                thumb = Bitmaps.thumbnail(enhanced, THUMB_DIM)
                val sourceTarget = fileStore.sourceFile(documentId, page.pageId)
                sourceTarget.parentFile?.mkdirs()
                check(page.sourceFile.copyTo(sourceTarget, overwrite = true).length() > 0L)
                fileStore.writeProcessed(documentId, page.pageId, enhanced)
                fileStore.writeThumbnail(documentId, page.pageId, thumb)

                repository.insertPage(
                    documentId = documentId,
                    pageId = page.pageId,
                    sourcePath = sourceTarget.absolutePath,
                    processedPath = fileStore.processedFile(documentId, page.pageId).absolutePath,
                    thumbnailPath = fileStore.thumbnailFile(documentId, page.pageId).absolutePath,
                    width = enhanced.width,
                    height = enhanced.height,
                    enhancement = page.enhancement
                )
                page.sourceFile.delete()
                emit(MESSAGE_PAGE_ADDED)
                discardPending(page.pageId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w(TAG, "Failed to add page: ${e.javaClass.simpleName}")
                fileStore.deletePageFiles(documentId, page.pageId)
                updatePending(page.pageId) { it.copy(accepting = false) }
                emit(MESSAGE_PAGE_FAILED)
            } finally {
                full?.recycle()
                corrected?.recycle()
                enhanced?.recycle()
                thumb?.recycle()
            }
        }
    }

    // ------------------------------------------------------------ page edits

    fun rotatePage(pageId: String, deltaDegrees: Int) {
        viewModelScope.launch { repository.rotatePage(pageId, deltaDegrees) }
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
        const val MESSAGE_PAGE_ADDED = "Page added to the document."
        const val MESSAGE_PAGE_FAILED = "Could not add the page. Your source image was kept."
        const val MESSAGE_PAGE_LIMIT = "Up to $MAX_PENDING_PAGES images can be reviewed at once."
    }
}
