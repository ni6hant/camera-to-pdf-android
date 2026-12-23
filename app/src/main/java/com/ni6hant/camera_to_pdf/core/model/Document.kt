package com.ni6hant.camera_to_pdf.core.model

import com.ni6hant.camera_to_pdf.core.ocr.OcrLayout

/** Metadata for a saved document. Pages are ordered by [Page.position]. */
data class Document(
    val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val status: DocumentStatus,
    val pageCount: Int = 0
)

enum class DocumentStatus { DRAFT, EXPORTED }

/** A page of a document. Image bytes live in app-private files, not the DB. */
data class Page(
    val id: String,
    val documentId: String,
    val position: Int,
    val sourcePath: String,
    val processedPath: String,
    val thumbnailPath: String,
    /** Arbitrary rotation in degrees (0.1 resolution), applied on export. */
    val rotationDegrees: Float,
    val enhancement: EnhancementMode,
    val width: Int,
    val height: Int,
    /** Crop quad in normalized 0..1 source coordinates, used for reprocessing. */
    val crop: Quad?,
    val ocrText: String?,
    val ocrStatus: OcrStatus,
    /** Recognized word layout used for the searchable PDF text layer. */
    val ocrLayout: OcrLayout? = null
)

enum class OcrStatus { NONE, RUNNING, DONE, FAILED, EMPTY }
