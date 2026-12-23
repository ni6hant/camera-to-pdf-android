package com.ni6hant.camera_to_pdf.data.db

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "documents")
data class DocumentEntity(
    @PrimaryKey val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val status: String
)

@Entity(
    tableName = "pages",
    foreignKeys = [
        ForeignKey(
            entity = DocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("documentId"), Index(value = ["documentId", "position"], unique = true)]
)
data class PageEntity(
    @PrimaryKey val id: String,
    val documentId: String,
    val position: Int,
    val sourcePath: String,
    val processedPath: String,
    val thumbnailPath: String,
    @ColumnInfo(defaultValue = "0")
    val rotationDegrees: Float,
    val enhancement: String,
    val width: Int,
    val height: Int,
    @ColumnInfo(defaultValue = "0,0;1,0;1,1;0,1")
    val cropGeometry: String,
    val ocrText: String?,
    val ocrStatus: String,
    /** Base64-encoded [com.ni6hant.camera_to_pdf.core.ocr.OcrLayout], or null. */
    val ocrLayout: String? = null
)

/** Projection carrying the derived page count for document lists. */
data class DocumentSummary(
    @Embedded val document: DocumentEntity,
    @ColumnInfo(name = "pageCount") val pageCount: Int
)
