package com.ni6hant.camera_to_pdf.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DocumentDao {

    @Query(
        "SELECT d.*, (SELECT COUNT(*) FROM pages p WHERE p.documentId = d.id) AS pageCount " +
            "FROM documents d ORDER BY d.updatedAt DESC"
    )
    fun observeDocuments(): Flow<List<DocumentSummary>>

    @Query(
        "SELECT d.*, (SELECT COUNT(*) FROM pages p WHERE p.documentId = d.id) AS pageCount " +
            "FROM documents d WHERE d.id = :id"
    )
    fun observeDocument(id: String): Flow<DocumentSummary?>

    @Query("SELECT * FROM documents WHERE id = :id")
    suspend fun getDocument(id: String): DocumentEntity?

    @Query("SELECT * FROM documents")
    suspend fun getAllDocuments(): List<DocumentEntity>

    @Query("SELECT * FROM pages WHERE documentId = :documentId ORDER BY position ASC")
    fun observePages(documentId: String): Flow<List<PageEntity>>

    @Query("SELECT * FROM pages WHERE documentId = :documentId ORDER BY position ASC")
    suspend fun getPages(documentId: String): List<PageEntity>

    @Query("SELECT * FROM pages")
    suspend fun getAllPages(): List<PageEntity>

    @Query("SELECT * FROM pages WHERE id = :id")
    suspend fun getPage(id: String): PageEntity?

    @Query("SELECT id FROM pages WHERE documentId = :documentId ORDER BY position ASC")
    suspend fun getPageIds(documentId: String): List<String>

    @Query("SELECT MAX(position) FROM pages WHERE documentId = :documentId")
    suspend fun maxPosition(documentId: String): Int?

    @Query("SELECT COUNT(*) FROM pages WHERE documentId = :documentId")
    suspend fun pageCount(documentId: String): Int

    @Insert
    suspend fun insertDocument(document: DocumentEntity)

    @Update
    suspend fun updateDocument(document: DocumentEntity)

    @Query("UPDATE documents SET title = :title, updatedAt = :updatedAt WHERE id = :id")
    suspend fun renameDocument(id: String, title: String, updatedAt: Long)

    @Query("UPDATE documents SET updatedAt = :updatedAt WHERE id = :id")
    suspend fun touchDocument(id: String, updatedAt: Long)

    @Query("UPDATE documents SET status = :status, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateStatus(id: String, status: String, updatedAt: Long)

    @Query("DELETE FROM documents WHERE id = :id")
    suspend fun deleteDocument(id: String)

    @Insert
    suspend fun insertPage(page: PageEntity)

    @Update
    suspend fun updatePage(page: PageEntity)

    @Query("UPDATE pages SET position = :position WHERE id = :id")
    suspend fun updatePosition(id: String, position: Int)

    @Query("UPDATE pages SET rotationDegrees = :rotation WHERE id = :id")
    suspend fun updateRotation(id: String, rotation: Float)

    @Query(
        "UPDATE pages SET processedPath = :processedPath, thumbnailPath = :thumbnailPath, " +
            "width = :width, height = :height, enhancement = :enhancement, " +
            "rotationDegrees = :rotation, cropGeometry = :crop, " +
            "ocrText = NULL, ocrStatus = 'NONE', ocrLayout = NULL WHERE id = :id"
    )
    suspend fun updatePageImage(
        id: String,
        processedPath: String,
        thumbnailPath: String,
        width: Int,
        height: Int,
        enhancement: String,
        rotation: Float,
        crop: String
    )

    @Query("UPDATE pages SET ocrText = :text, ocrStatus = :status, ocrLayout = :layout WHERE id = :id")
    suspend fun updateOcr(id: String, text: String?, status: String, layout: String?)

    @Query("UPDATE pages SET ocrText = NULL, ocrStatus = 'NONE', ocrLayout = NULL WHERE documentId = :documentId")
    suspend fun clearOcr(documentId: String)

    @Query("DELETE FROM pages WHERE id = :id")
    suspend fun deletePage(id: String)
}
