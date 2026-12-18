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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

data class ReviewState(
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
    /** True only while an explicit auto-detect run is active. */
    val detecting: Boolean = false,
    val accepting: Boolean = false
)

data class EditorUiState(
    val document: Document? = null,
    val pages: List<Page> = emptyList(),
    val loading: Boolean = true,
    val review: ReviewState? = null,
    val importing: Boolean = false,
    val importRemaining: Int = 0,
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
        val review: ReviewState? = null,
        val importing: Boolean = false,
        val importRemaining: Int = 0,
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
                review = localState.review,
                importing = localState.importing,
                importRemaining = localState.importRemaining,
                deleted = localState.deleted
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EditorUiState())

    private val messagesChannel = Channel<String>(Channel.BUFFERED)
    val messages = messagesChannel.receiveAsFlow()

    private val importQueue = ArrayDeque<File>()
    private var previewJob: Job? = null
    private var detectJob: Job? = null

    // ---------------------------------------------------------------- import

    fun onImagesPicked(uris: List<Uri>) {
        if (uris.isEmpty()) return
        android.util.Log.d(TAG, "onImagesPicked: ${uris.size} image(s)")
        viewModelScope.launch {
            local.update { it.copy(importing = true, importRemaining = uris.size) }
            val staged = mutableListOf<File>()
            for (uri in uris) {
                val target = fileStore.newStagingFile()
                var ok = withContext(Dispatchers.IO) {
                    runCatching { Bitmaps.normalizeUriToFile(contentResolver, uri, target) }
                        .getOrDefault(false)
                }
                if (!ok) {
                    // One retry: content providers occasionally fail a first
                    // read (e.g. while transcoding or after a process restart).
                    ok = withContext(Dispatchers.IO) {
                        runCatching { Bitmaps.normalizeUriToFile(contentResolver, uri, target) }
                            .getOrDefault(false)
                    }
                }
                if (ok) {
                    staged += target
                } else {
                    target.delete()
                    android.util.Log.w(TAG, "Image normalization failed")
                    emit(MESSAGE_IMPORT_FAILED)
                }
                local.update { state ->
                    state.copy(importRemaining = (state.importRemaining - 1).coerceAtLeast(0))
                }
            }
            local.update { it.copy(importing = false, importRemaining = 0) }
            importQueue.addAll(staged)
            beginNextReview()
        }
    }

    // ---------------------------------------------------------------- review

    private fun beginNextReview() {
        val next = importQueue.removeFirstOrNull()
        android.util.Log.d(TAG, "beginNextReview: queued=${importQueue.size} next=${next != null}")
        if (next == null) {
            local.update { it.copy(review = null) }
            return
        }
        viewModelScope.launch {
            val preview = withContext(Dispatchers.IO) {
                Bitmaps.decodeFile(next, REVIEW_PREVIEW_DIM)
            }
            if (preview == null) {
                android.util.Log.w(TAG, "Review preview decode failed")
                next.delete()
                emit(MESSAGE_IMPORT_FAILED)
                beginNextReview()
                return@launch
            }
            val detection = runCatching { processor.detect(preview) }.getOrNull()
            android.util.Log.d(TAG, "Detection: ${if (detection?.detected == true) "found" else "none"}")
            val quad = detection?.quad ?: Quad.fullImage(preview.width, preview.height)
            local.update {
                it.copy(
                    review = ReviewState(
                        pageId = UUID.randomUUID().toString(),
                        sourceFile = next,
                        sourcePreview = preview,
                        quad = quad,
                        detected = detection?.detected == true,
                        confidence = detection?.confidence ?: 0f
                    )
                )
            }
            schedulePreview()
        }
    }

    fun onQuadChange(quad: Quad) {
        val review = local.value.review ?: return
        val clamped = CropGeometry.clampToBounds(quad, review.sourcePreview.width, review.sourcePreview.height)
        local.update { it.copy(review = it.review?.copy(quad = clamped)) }
        schedulePreview()
    }

    fun onEnhancementSelected(mode: EnhancementMode) {
        if (local.value.review?.enhancement == mode) return
        local.update { it.copy(review = it.review?.copy(enhancement = mode)) }
        schedulePreview()
    }

    fun onResetCrop() {
        val review = local.value.review ?: return
        local.update {
            it.copy(review = it.review?.copy(quad = Quad.fullImage(review.sourcePreview.width, review.sourcePreview.height)))
        }
        schedulePreview()
    }

    fun onAutoDetect() {
        val review = local.value.review ?: return
        if (review.detecting) return
        previewJob?.cancel()
        detectJob?.cancel()
        local.update { it.copy(review = it.review?.copy(detecting = true)) }
        detectJob = viewModelScope.launch {
            val detection = runCatching { processor.detect(review.sourcePreview) }.getOrNull()
            val current = local.value.review
            if (current == null || current.pageId != review.pageId) return@launch
            if (detection?.quad != null) {
                local.update {
                    it.copy(
                        review = it.review?.copy(
                            quad = detection.quad,
                            detected = true,
                            confidence = detection.confidence,
                            detecting = false
                        )
                    )
                }
                schedulePreview()
            } else {
                local.update { it.copy(review = it.review?.copy(detecting = false)) }
                emit(MESSAGE_NO_DETECTION)
            }
        }
    }

    /** Cancels a running auto-detect; the previous quad is kept. */
    fun onCancelAutoDetect() {
        detectJob?.cancel()
        detectJob = null
        local.update { it.copy(review = it.review?.copy(detecting = false)) }
    }

    private fun schedulePreview() {
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            delay(220)
            val review = local.value.review ?: return@launch
            local.update { it.copy(review = it.review?.copy(previewing = true)) }
            val preview = runCatching {
                processor.preview(review.sourcePreview, review.quad, review.enhancement, PREVIEW_MAX_DIM)
            }.getOrNull()
            val current = local.value.review
            if (current != null && current.pageId == review.pageId &&
                current.quad == review.quad && current.enhancement == review.enhancement
            ) {
                local.update {
                    it.copy(review = it.review?.copy(preview = preview, previewing = false))
                }
            }
        }
    }

    fun onCancelReview() {
        previewJob?.cancel()
        detectJob?.cancel()
        val review = local.value.review ?: return
        local.update { it.copy(review = null) }
        viewModelScope.launch(Dispatchers.IO) { review.sourceFile.delete() }
        beginNextReview()
    }

    fun onAcceptReview() {
        val review = local.value.review ?: return
        if (review.accepting || review.detecting) return
        detectJob?.cancel()
        previewJob?.cancel()
        local.update { it.copy(review = it.review?.copy(accepting = true)) }
        viewModelScope.launch {
            var full: Bitmap? = null
            var corrected: Bitmap? = null
            var enhanced: Bitmap? = null
            var thumb: Bitmap? = null
            try {
                full = withContext(Dispatchers.IO) {
                    Bitmaps.decodeFile(review.sourceFile, Bitmaps.MAX_SOURCE_DIMENSION)
                } ?: throw IllegalStateException("Source image could not be decoded")

                val scaleX = full.width.toFloat() / review.sourcePreview.width
                val scaleY = full.height.toFloat() / review.sourcePreview.height
                val quadFull = CropGeometry.scaleQuad(review.quad, scaleX, scaleY)
                val validation = CropGeometry.validate(quadFull, full.width, full.height)
                if (!validation.isValid) {
                    emit(MESSAGE_INVALID_CROP)
                    local.update { it.copy(review = it.review?.copy(accepting = false)) }
                    return@launch
                }

                corrected = processor.correctPerspective(full, quadFull, DefaultDocumentImageProcessor.MAX_OUTPUT_DIM)
                enhanced = processor.enhance(corrected, review.enhancement)
                if (enhanced !== corrected) corrected.recycle()
                corrected = null

                thumb = Bitmaps.thumbnail(enhanced, THUMB_DIM)
                val docId = documentId
                val pageId = review.pageId
                val sourceTarget = fileStore.sourceFile(docId, pageId)
                sourceTarget.parentFile?.mkdirs()
                check(review.sourceFile.copyTo(sourceTarget, overwrite = true).length() > 0L)
                fileStore.writeProcessed(docId, pageId, enhanced)
                fileStore.writeThumbnail(docId, pageId, thumb)

                repository.insertPage(
                    documentId = docId,
                    pageId = pageId,
                    sourcePath = sourceTarget.absolutePath,
                    processedPath = fileStore.processedFile(docId, pageId).absolutePath,
                    thumbnailPath = fileStore.thumbnailFile(docId, pageId).absolutePath,
                    width = enhanced.width,
                    height = enhanced.height,
                    enhancement = review.enhancement
                )
                review.sourceFile.delete()
                local.update { it.copy(review = null) }
                emit(MESSAGE_PAGE_ADDED)
                beginNextReview()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w(TAG, "Failed to add page: ${e.javaClass.simpleName}")
                fileStore.deletePageFiles(documentId, review.pageId)
                local.update { it.copy(review = it.review?.copy(accepting = false)) }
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
        private const val REVIEW_PREVIEW_DIM = 1600
        private const val PREVIEW_MAX_DIM = 900
        private const val THUMB_DIM = 360

        const val MESSAGE_IMPORT_FAILED = "Could not read the selected image."
        const val MESSAGE_NO_DETECTION = "No page edges detected. Adjust the corners manually."
        const val MESSAGE_INVALID_CROP = "The crop area is invalid. Adjust the corners."
        const val MESSAGE_PAGE_ADDED = "Page added to the document."
        const val MESSAGE_PAGE_FAILED = "Could not add the page. Your source image was kept."
    }
}
