package com.ni6hant.camera_to_pdf.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ni6hant.camera_to_pdf.core.model.EnhancementMode
import com.ni6hant.camera_to_pdf.core.model.OcrStatus
import com.ni6hant.camera_to_pdf.core.ocr.OcrLayout
import com.ni6hant.camera_to_pdf.core.ocr.OcrLine
import com.ni6hant.camera_to_pdf.core.ocr.OcrScript
import com.ni6hant.camera_to_pdf.core.ocr.OcrWord
import com.ni6hant.camera_to_pdf.core.storage.FileStore
import com.ni6hant.camera_to_pdf.data.db.AppDatabase
import com.ni6hant.camera_to_pdf.data.repository.DocumentRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Instrumented persistence tests: Room schema, page ordering, cascade delete
 * and repository/file coordination run on the connected device.
 */
@RunWith(AndroidJUnit4::class)
class RoomRepositoryTest {

    private lateinit var db: AppDatabase
    private lateinit var repository: DocumentRepository
    private lateinit var filesRoot: File

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        filesRoot = File(context.cacheDir, "repo-test-${System.nanoTime()}").apply { mkdirs() }
        repository = DocumentRepository(db, FileStore(filesRoot))
    }

    @After
    fun tearDown() {
        db.close()
        filesRoot.deleteRecursively()
    }

    private suspend fun createDoc(): String = repository.createDocument("Test document")

    private suspend fun addPages(docId: String, count: Int): List<String> {
        val ids = mutableListOf<String>()
        repeat(count) { i ->
            val pageId = "page-$i-${System.nanoTime()}"
            val dir = File(filesRoot, "scans/$docId/$pageId").apply { mkdirs() }
            val image = File(dir, "page.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            repository.insertPage(
                documentId = docId,
                pageId = pageId,
                sourcePath = image.absolutePath,
                processedPath = image.absolutePath,
                thumbnailPath = image.absolutePath,
                width = 100,
                height = 100,
                enhancement = EnhancementMode.ORIGINAL
            )
            ids += pageId
        }
        return ids
    }

    @Test
    fun pagesAreAppendedInOrder() = runBlocking {
        val docId = createDoc()
        val ids = addPages(docId, 3)
        val pages = repository.getPages(docId)
        assertEquals(ids, pages.map { it.id })
        assertEquals(listOf(0, 1, 2), pages.map { it.position })
    }

    @Test
    fun movePageReordersAndPersists() = runBlocking {
        val docId = createDoc()
        val ids = addPages(docId, 3)
        val moved = repository.movePage(docId, ids[2], -1)
        assertTrue(moved)
        assertEquals(listOf(ids[0], ids[2], ids[1]), repository.getPages(docId).map { it.id })
    }

    @Test
    fun movePageRejectsUnknownPage() = runBlocking {
        val docId = createDoc()
        addPages(docId, 2)
        assertFalse(repository.movePage(docId, "missing-id", 1))
    }

    @Test
    fun deletePageRenumbersPositions() = runBlocking {
        val docId = createDoc()
        val ids = addPages(docId, 3)
        repository.deletePage(ids[1])
        val pages = repository.getPages(docId)
        assertEquals(listOf(ids[0], ids[2]), pages.map { it.id })
        assertEquals(listOf(0, 1), pages.map { it.position })
        assertFalse(File(filesRoot, "scans/$docId/${ids[1]}").exists())
    }

    @Test
    fun duplicatePageInsertsCopyAfterOriginal() = runBlocking {
        val docId = createDoc()
        val ids = addPages(docId, 2)
        val copyId = repository.duplicatePage(ids[0])
        assertNotNull(copyId)
        val pages = repository.getPages(docId)
        assertEquals(3, pages.size)
        assertEquals(ids[0], pages[0].id)
        assertEquals(copyId, pages[1].id)
        assertEquals(ids[1], pages[2].id)
        assertEquals(listOf(0, 1, 2), pages.map { it.position })
    }

    @Test
    fun deletingDocumentCascadesPages() = runBlocking {
        val docId = createDoc()
        addPages(docId, 2)
        repository.deleteDocument(docId)
        assertTrue(repository.getPages(docId).isEmpty())
        assertFalse(File(filesRoot, "scans/$docId").exists())
    }

    @Test
    fun ocrResultPersists() = runBlocking {
        val docId = createDoc()
        val ids = addPages(docId, 1)
        val layout = OcrLayout(
            listOf(
                OcrLine(
                    listOf(
                        OcrWord("recognized", 0.1f, 0.2f, 0.4f, 0.3f, OcrScript.LATIN, 0.9f),
                        OcrWord("text", 0.45f, 0.2f, 0.6f, 0.3f, OcrScript.LATIN, 0.8f)
                    )
                )
            )
        )
        repository.updateOcr(ids[0], "recognized text", OcrStatus.DONE, layout)
        val page = repository.getPage(ids[0])
        assertEquals("recognized text", page?.ocrText)
        assertEquals(OcrStatus.DONE, page?.ocrStatus)
        assertEquals(layout, page?.ocrLayout)
    }

    @Test
    fun updatePageImageClearsOcr() = runBlocking {
        val docId = createDoc()
        val ids = addPages(docId, 1)
        val page = repository.getPage(ids[0])!!
        val layout = OcrLayout(
            listOf(OcrLine(listOf(OcrWord("hello", 0.1f, 0.1f, 0.3f, 0.2f, OcrScript.LATIN))))
        )
        repository.updateOcr(ids[0], "hello", OcrStatus.DONE, layout)

        repository.updatePageImage(
            pageId = ids[0],
            processedPath = page.processedPath,
            thumbnailPath = page.thumbnailPath,
            width = 200,
            height = 200,
            enhancement = EnhancementMode.DOCUMENT,
            rotationDegrees = 90f,
            crop = null
        )

        val updated = repository.getPage(ids[0])
        assertNull(updated?.ocrText)
        assertEquals(OcrStatus.NONE, updated?.ocrStatus)
        assertNull(updated?.ocrLayout)
    }

    @Test
    fun rotationIsPersistedModulo360() = runBlocking {
        val docId = createDoc()
        val ids = addPages(docId, 1)
        repository.rotatePage(ids[0], -90f)
        assertEquals(270f, repository.getPage(ids[0])?.rotationDegrees ?: -1f, 0.01f)
        repository.rotatePage(ids[0], 180f)
        assertEquals(90f, repository.getPage(ids[0])?.rotationDegrees ?: -1f, 0.01f)
        repository.rotatePage(ids[0], 0.1f)
        assertEquals(90.1f, repository.getPage(ids[0])?.rotationDegrees ?: -1f, 0.01f)
    }

    @Test
    fun renameDocumentUpdatesTitle() = runBlocking {
        val docId = createDoc()
        repository.renameDocument(docId, "Renamed")
        val document = repository.observeDocument(docId).first()
        assertEquals("Renamed", document?.title)
    }

    @Test
    fun cleanupOrphansKeepsReferencedFiles() = runBlocking {
        val docId = createDoc()
        val ids = addPages(docId, 1)
        val orphanDir = File(filesRoot, "scans/$docId/orphan-page").apply { mkdirs() }
        File(orphanDir, "page.jpg").writeBytes(byteArrayOf(9))
        repository.cleanupOrphans()
        assertTrue(File(filesRoot, "scans/$docId/${ids[0]}").exists())
        assertFalse(orphanDir.exists())
    }
}
