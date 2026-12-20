package com.ni6hant.camera_to_pdf.processing.ocr

import android.graphics.Bitmap
import com.ni6hant.camera_to_pdf.core.ocr.OcrScript
import com.google.mlkit.vision.text.Text

data class OcrResult(
    val text: String,
    val blocks: List<OcrBlock>
)

/** A recognized text block with its bounding box in image pixel space. */
data class OcrBlock(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val confidence: Float?
)

/** On-device OCR abstraction. Implementations must never upload content. */
interface OcrEngine {
    /**
     * Recognizes text in [bitmap], choosing among [scripts] when provided
     * (empty means "use the configured/locale defaults"). Returns null when
     * no model is available on this device; recognition failures throw.
     */
    suspend fun recognize(bitmap: Bitmap, scripts: Set<OcrScript> = emptySet()): OcrResult?
}

/** Converts an ML Kit text result into the app's framework-light model. */
fun Text.toOcrResult(): OcrResult {
    val blocks = mutableListOf<OcrBlock>()
    for (block in textBlocks) {
        for (line in block.lines) {
            val box = line.boundingBox
            blocks += OcrBlock(
                text = line.text,
                left = box?.left ?: 0,
                top = box?.top ?: 0,
                right = box?.right ?: 0,
                bottom = box?.bottom ?: 0,
                confidence = null
            )
        }
    }
    return OcrResult(text, blocks)
}
