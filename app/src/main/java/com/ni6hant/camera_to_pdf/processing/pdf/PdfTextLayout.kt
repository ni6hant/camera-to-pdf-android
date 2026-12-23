package com.ni6hant.camera_to_pdf.processing.pdf

import com.ni6hant.camera_to_pdf.core.ocr.OcrLayout

/** One word placed on the PDF page, in PDF points. */
data class PdfTextRun(
    val text: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

/**
 * Maps the normalized OCR word boxes of a page onto the rectangle where the
 * page image is drawn. Kept Android-free so it is unit tested directly.
 */
object PdfTextLayout {

    fun runs(layout: OcrLayout?, spec: PdfPageLayout.PageSpec): List<PdfTextRun> {
        if (layout == null) return emptyList()
        return layout.lines.flatMap { line ->
            line.words.mapNotNull { word ->
                val left = spec.imageLeftPt + word.left * spec.imageWidthPt
                val right = spec.imageLeftPt + word.right * spec.imageWidthPt
                val top = spec.imageTopPt + word.top * spec.imageHeightPt
                val bottom = spec.imageTopPt + word.bottom * spec.imageHeightPt
                if (word.text.isBlank() || right - left < 0.5f || bottom - top < 0.5f) {
                    null
                } else {
                    PdfTextRun(word.text, left, top, right, bottom)
                }
            }
        }
    }
}
