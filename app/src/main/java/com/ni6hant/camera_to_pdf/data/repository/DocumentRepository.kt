package com.ni6hant.camera_to_pdf.data.repository

import androidx.room.withTransaction
import com.ni6hant.camera_to_pdf.core.model.Document
import com.ni6hant.camera_to_pdf.core.model.DocumentStatus
import com.ni6hant.camera_to_pdf.core.model.EnhancementMode
import com.ni6hant.camera_to_pdf.core.model.OcrStatus
import com.ni6hant.camera_to_pdf.core.model.Page
import com.ni6hant.camera_to_pdf.core.model.Quad
import com.ni6hant.camera_to_pdf.core.ocr.OcrLayout
import com.ni6hant.camera_to_pdf.core.ocr.OcrLayoutCodec
import com.ni6hant.camera_to_pdf.core.storage.FileStore
import com.ni6hant.camera_to_pdf.core.validation.PageOrder
import com.ni6hant.camera_to_pdf.core.validation.QuadCodec
import com.ni6hant.camera_to_pdf.data.db.AppDatabase
import com.ni6hant.camera_to_pdf.data.db.DocumentEntity
import com.ni6hant.camera_to_pdf.data.db.DocumentSummary
import com.ni6hant.camera_to_pdf.data.db.PageEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Coordinates database metadata and page image files. The database is
 * authoritative; files are written before rows are inserted and removed after
 * rows are deleted, with orphan cleanup at startup as a safety net.
 */
class DocumentRepository(
    private val database: AppDatabase,
    private val fileStore: FileStore,
    private val io: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.IO
) {
    private val dao = database.documentDao()

    fun observeDocuments(): Flow<List<Document>> =
        dao.observeDocuments().map { list -> list.map { it.toDomain() } }

    fun observeDocument(id: String): Flow<Document?> =
        dao.observeDocument(id).map { it?.toDomain() }

    fun observePages(documentId: String): Flow<List<Page>> =
        dao.observePages(documentId).map { list -> list.map { it.toDomain() } }

    suspend fun createDocument(title: String): String = withContext(io) {
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        dao.insertDocument(
            DocumentEntity(
                id = id,
                title = title,
                createdAt = now,
                updatedAt = now,
                status = DocumentStatus.DRAFT.name
            )
        )
        id
    }

    suspend fun renameDocument(id: String, title: String) = withContext(io) {
        require(title.isNotBlank()) { "Document title cannot be blank" }
        dao.renameDocument(id, title.trim(), System.currentTimeMillis())
    }

    suspend fun deleteDocument(id: String) = withContext(io) {
        dao.deleteDocument(id) // pages cascade
        fileStore.deleteDocumentFiles(id)
    }

    suspend fun markExported(id: String) = withContext(io) {
        dao.updateStatus(id, DocumentStatus.EXPORTED.name, System.currentTimeMillis())
    }

    /**
     * Inserts a page whose files have already been written for [pageId].
     * Appends at the end of the document.
     */
    suspend fun insertPage(
        documentId: String,
        pageId: String,
        sourcePath: String,
        processedPath: String,
        thumbnailPath: String,
        width: Int,
        height: Int,
        enhancement: EnhancementMode,
        rotationDegrees: Float = 0f,
        crop: Quad? = null
    ): Page = withContext(io) {
        database.withTransaction {
            val position = (dao.maxPosition(documentId) ?: -1) + 1
            val entity = PageEntity(
                id = pageId,
                documentId = documentId,
                position = position,
                sourcePath = sourcePath,
                processedPath = processedPath,
                thumbnailPath = thumbnailPath,
                rotationDegrees = rotationDegrees,
                enhancement = enhancement.name,
                width = width,
                height = height,
                cropGeometry = crop?.let { QuadCodec.encodeNormalized(it, 1, 1) }
                    ?: "0,0;1,0;1,1;0,1",
                ocrText = null,
                ocrStatus = OcrStatus.NONE.name
            )
            dao.insertPage(entity)
            dao.touchDocument(documentId, System.currentTimeMillis())
            entity.toDomain()
        }
    }

    suspend fun deletePage(pageId: String) = withContext(io) {
        val page = dao.getPage(pageId) ?: return@withContext
        database.withTransaction {
            dao.deletePage(pageId)
            val remaining = dao.getPageIds(page.documentId)
            remaining.forEachIndexed { index, id -> dao.updatePosition(id, index) }
            dao.touchDocument(page.documentId, System.currentTimeMillis())
        }
        // Filesystem work happens after the metadata transaction commits.
        fileStore.deletePageFiles(page.documentId, pageId)
    }

    suspend fun rotatePage(pageId: String, deltaDegrees: Float) = withContext(io) {
        val page = dao.getPage(pageId) ?: return@withContext
        val rotation = (((page.rotationDegrees + deltaDegrees) % 360f) + 360f) % 360f
        dao.updateRotation(pageId, rotation)
        dao.touchDocument(page.documentId, System.currentTimeMillis())
    }

    /** Replaces the rendered image of an existing page after a reprocess. */
    suspend fun updatePageImage(
        pageId: String,
        processedPath: String,
        thumbnailPath: String,
        width: Int,
        height: Int,
        enhancement: EnhancementMode,
        rotationDegrees: Float,
        crop: Quad?
    ) = withContext(io) {
        val page = dao.getPage(pageId) ?: return@withContext
        dao.updatePageImage(
            id = pageId,
            processedPath = processedPath,
            thumbnailPath = thumbnailPath,
            width = width,
            height = height,
            enhancement = enhancement.name,
            rotation = rotationDegrees,
            crop = crop?.let { QuadCodec.encodeNormalized(it, 1, 1) } ?: "0,0;1,0;1,1;0,1"
        )
        dao.touchDocument(page.documentId, System.currentTimeMillis())
    }

    /** Moves a page by [offset] positions (e.g. -1 = earlier, +1 = later). */
    suspend fun movePage(documentId: String, pageId: String, offset: Int): Boolean = withContext(io) {
        database.withTransaction {
            val ids = dao.getPageIds(documentId)
            val from = ids.indexOf(pageId)
            if (from < 0) return@withTransaction false
            val to = (from + offset).coerceIn(0, ids.size - 1)
            val reordered = PageOrder.move(ids, from, to) ?: return@withTransaction false
            if (!PageOrder.isValidPermutation(ids, reordered)) return@withTransaction false
            // Two-phase update: park every position in a disjoint negative
            // range first so the unique (documentId, position) index is never
            // violated while the permutation is applied.
            ids.forEachIndexed { index, id -> dao.updatePosition(id, -1_000_000 - index) }
            reordered.forEachIndexed { index, id -> dao.updatePosition(id, index) }
            dao.touchDocument(documentId, System.currentTimeMillis())
            true
        }
    }

    /** Duplicates a page (files + row) directly after the original. */
    suspend fun duplicatePage(pageId: String): String? = withContext(io) {
        database.withTransaction {
            val page = dao.getPage(pageId) ?: return@withTransaction null
            val newId = UUID.randomUUID().toString()
            fileStore.copyPageFiles(page.documentId, pageId, page.documentId, newId)
            dao.getPages(page.documentId)
                .filter { it.position > page.position }
                // Descending order avoids transient unique-index collisions.
                .sortedByDescending { it.position }
                .forEach { dao.updatePosition(it.id, it.position + 1) }
            val copy = page.copy(
                id = newId,
                position = page.position + 1,
                ocrText = null,
                ocrStatus = OcrStatus.NONE.name,
                ocrLayout = null
            )
            dao.insertPage(copy)
            dao.touchDocument(page.documentId, System.currentTimeMillis())
            newId
        }
    }

    suspend fun updateOcr(
        pageId: String,
        text: String?,
        status: OcrStatus,
        layout: OcrLayout? = null
    ) = withContext(io) {
        val page = dao.getPage(pageId) ?: return@withContext
        dao.updateOcr(pageId, text, status.name, layout?.let(OcrLayoutCodec::encode))
        dao.touchDocument(page.documentId, System.currentTimeMillis())
    }

    /** Removes OCR text from every page of a document. */
    suspend fun clearOcr(documentId: String) = withContext(io) {
        dao.clearOcr(documentId)
        dao.touchDocument(documentId, System.currentTimeMillis())
    }

    suspend fun getPage(pageId: String): Page? = withContext(io) {
        dao.getPage(pageId)?.toDomain()
    }

    suspend fun getPages(documentId: String): List<Page> = withContext(io) {
        dao.getPages(documentId).map { it.toDomain() }
    }

    /**
     * Startup recovery: removes staging files and unreferenced page folders.
     * Must never delete files referenced by the database.
     */
    suspend fun cleanupOrphans() = withContext(io) {
        fileStore.clearStaging()
        val documents = dao.getAllDocuments().map { it.id }.toSet()
        val pages = dao.getAllPages().map { it.documentId to it.id }.toSet()
        fileStore.cleanupOrphans(documents, pages)
    }

    private fun DocumentSummary.toDomain(): Document = Document(
        id = document.id,
        title = document.title,
        createdAt = document.createdAt,
        updatedAt = document.updatedAt,
        status = runCatching { DocumentStatus.valueOf(document.status) }.getOrDefault(DocumentStatus.DRAFT),
        pageCount = pageCount
    )

    private fun PageEntity.toDomain(): Page = Page(
        id = id,
        documentId = documentId,
        position = position,
        sourcePath = sourcePath,
        processedPath = processedPath,
        thumbnailPath = thumbnailPath,
        rotationDegrees = rotationDegrees,
        enhancement = EnhancementMode.fromStorageKey(enhancement),
        width = width,
        height = height,
        crop = QuadCodec.decodeNormalized(cropGeometry),
        ocrText = ocrText,
        ocrStatus = runCatching { OcrStatus.valueOf(ocrStatus) }.getOrDefault(OcrStatus.NONE),
        ocrLayout = OcrLayoutCodec.decode(ocrLayout)
    )
}
