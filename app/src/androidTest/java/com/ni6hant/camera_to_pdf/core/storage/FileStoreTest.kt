package com.ni6hant.camera_to_pdf.core.storage

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class FileStoreTest {

    private lateinit var root: File
    private lateinit var store: FileStore

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        root = File(context.cacheDir, "filestore-test-${System.nanoTime()}").apply { mkdirs() }
        store = FileStore(root)
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    private fun bitmap(): Bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)

    @Test
    fun stagedWriteLeavesNoTempFile() {
        val bmp = bitmap()
        val file = store.writeProcessed("doc", "page", bmp)
        bmp.recycle()
        assertTrue(file.exists())
        assertTrue(file.length() > 0)
        assertFalse(File(file.parentFile, "page.jpg.tmp").exists())
    }

    @Test
    fun clearStagingRemovesTemporaryImports() {
        val staged = store.newStagingFile()
        staged.writeBytes(byteArrayOf(1, 2, 3))
        assertEquals(1, store.stagingFileCount())
        store.clearStaging()
        assertEquals(0, store.stagingFileCount())
        assertFalse(staged.exists())
    }

    @Test
    fun cleanupOrphansKeepsReferencedPages() {
        val kept = File(store.pageDir("doc1", "kept"), "page.jpg").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(1))
        }
        val orphan = File(store.pageDir("doc1", "orphan"), "page.jpg").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(2))
        }
        val unknownDoc = File(store.documentDir("doc2"), "page").apply { mkdirs() }

        store.cleanupOrphans(setOf("doc1"), setOf("doc1" to "kept"))

        assertTrue(kept.exists())
        assertFalse(orphan.exists())
        assertFalse(unknownDoc.exists())
    }

    @Test
    fun copyPageFilesDuplicatesContent() {
        val source = store.processedFile("doc", "a")
        source.parentFile?.mkdirs()
        source.writeBytes(byteArrayOf(5, 6, 7))
        store.copyPageFiles("doc", "a", "doc", "b")
        val copy = store.processedFile("doc", "b")
        assertTrue(copy.exists())
        assertEquals(listOf<Byte>(5, 6, 7), copy.readBytes().toList())
    }
}
