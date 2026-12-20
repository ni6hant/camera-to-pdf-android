package com.ni6hant.camera_to_pdf.core.storage

import android.graphics.Bitmap
import com.ni6hant.camera_to_pdf.processing.Bitmaps
import java.io.File
import java.util.UUID

/**
 * Owns all page image files. Layout:
 *
 * ```
 * filesDir/
 *   scans/<documentId>/<pageId>/source.jpg
 *   scans/<documentId>/<pageId>/page.jpg
 *   scans/<documentId>/<pageId>/thumb.jpg
 *   staging/<uuid>.jpg          (temporary imports, wiped on start)
 *   exports/                   (shared copies)
 * ```
 *
 * Writes are staged (temp file + rename) so interrupted operations never leave
 * a half-written page referenced by the database.
 */
class FileStore(filesDir: File) {

    val scansDir = File(filesDir, "scans")
    val stagingDir = File(filesDir, "staging")
    val exportsDir = File(filesDir, "exports")

    init {
        scansDir.mkdirs()
        stagingDir.mkdirs()
        exportsDir.mkdirs()
    }

    fun documentDir(documentId: String): File = File(scansDir, documentId)

    fun pageDir(documentId: String, pageId: String): File =
        File(documentDir(documentId), pageId)

    fun newStagingFile(): File = File(stagingDir, "${UUID.randomUUID()}.jpg")

    fun sourceFile(documentId: String, pageId: String): File =
        File(pageDir(documentId, pageId), "source.jpg")

    fun processedFile(documentId: String, pageId: String): File =
        File(pageDir(documentId, pageId), "page.jpg")

    fun thumbnailFile(documentId: String, pageId: String): File =
        File(pageDir(documentId, pageId), "thumb.jpg")

    fun writeSource(documentId: String, pageId: String, bitmap: Bitmap): File =
        writeStaged(sourceFile(documentId, pageId), bitmap)

    fun writeProcessed(documentId: String, pageId: String, bitmap: Bitmap): File =
        writeStaged(processedFile(documentId, pageId), bitmap)

    fun writeThumbnail(documentId: String, pageId: String, bitmap: Bitmap): File =
        writeStaged(thumbnailFile(documentId, pageId), bitmap, quality = 80)

    private fun writeStaged(target: File, bitmap: Bitmap, quality: Int = 90): File {
        target.parentFile?.mkdirs()
        val temp = File(target.parentFile, "${target.name}.tmp")
        val ok = Bitmaps.saveJpeg(bitmap, temp, quality)
        check(ok) { "Failed to write image file" }
        if (target.exists()) target.delete()
        check(temp.renameTo(target)) { "Failed to finalize image file" }
        return target
    }

    fun copyPageFiles(fromDocument: String, fromPage: String, toDocument: String, toPage: String) {
        val from = pageDir(fromDocument, fromPage)
        val to = pageDir(toDocument, toPage)
        to.mkdirs()
        from.listFiles()?.forEach { file ->
            if (file.isFile) file.copyTo(File(to, file.name), overwrite = true)
        }
    }

    fun deletePageFiles(documentId: String, pageId: String) {
        pageDir(documentId, pageId).deleteRecursively()
    }

    fun deleteDocumentFiles(documentId: String) {
        documentDir(documentId).deleteRecursively()
    }

    /** Staged imports are only valid during a session; wipe on start. */
    fun clearStaging() {
        stagingDir.listFiles()?.forEach { it.delete() }
    }

    /**
     * Removes page directories that no longer have a database row and document
     * directories whose document row is gone. Never touches referenced files.
     */
    fun cleanupOrphans(validDocumentIds: Set<String>, validPageKeys: Set<Pair<String, String>>) {
        scansDir.listFiles()?.forEach { docDir ->
            if (!docDir.isDirectory) return@forEach
            if (docDir.name !in validDocumentIds) {
                docDir.deleteRecursively()
                return@forEach
            }
            docDir.listFiles()?.forEach { pageDir ->
                if (pageDir.isDirectory && (docDir.name to pageDir.name) !in validPageKeys) {
                    pageDir.deleteRecursively()
                }
            }
        }
    }

    fun stagingFileCount(): Int = stagingDir.listFiles()?.size ?: 0
}
