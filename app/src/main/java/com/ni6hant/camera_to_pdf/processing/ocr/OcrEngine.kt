package com.ni6hant.camera_to_pdf.processing.ocr

import android.graphics.Bitmap
import com.ni6hant.camera_to_pdf.core.ocr.OcrLayout
import com.ni6hant.camera_to_pdf.core.ocr.OcrScript
import com.google.mlkit.vision.text.Text

data class OcrResult(
    val text: String,
    val blocks: List<OcrBlock>,
    /** Normalized word layout for the PDF text layer, when available. */
    val layout: OcrLayout? = null,
    val pageWidth: Int = 0,
    val pageHeight: Int = 0
)

/** A word recognized by one script model, in image pixel space. */
data class RecognizedWord(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val confidence: Float?,
    val script: OcrScript
)

/** A recognized line with its bounding box in image pixel space. */
data class OcrBlock(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val confidence: Float?,
    val words: List<RecognizedWord> = emptyList()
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
fun Text.toOcrResult(script: OcrScript, pageWidth: Int, pageHeight: Int): OcrResult {
    val blocks = mutableListOf<OcrBlock>()
    for (block in textBlocks) {
        for (line in block.lines) {
            val lineBox = line.boundingBox
            val words = line.elements.mapNotNull { element ->
                val box = element.boundingBox ?: return@mapNotNull null
                RecognizedWord(
                    text = element.text,
                    left = box.left,
                    top = box.top,
                    right = box.right,
                    bottom = box.bottom,
                    confidence = element.confidence,
                    script = script
                )
            }.ifEmpty {
                if (lineBox == null) emptyList() else listOf(
                    RecognizedWord(
                        text = line.text,
                        left = lineBox.left,
                        top = lineBox.top,
                        right = lineBox.right,
                        bottom = lineBox.bottom,
                        confidence = line.confidence,
                        script = script
                    )
                )
            }
            if (words.isEmpty()) continue
            blocks += OcrBlock(
                text = line.text,
                left = lineBox?.left ?: words.minOf { it.left },
                top = lineBox?.top ?: words.minOf { it.top },
                right = lineBox?.right ?: words.maxOf { it.right },
                bottom = lineBox?.bottom ?: words.maxOf { it.bottom },
                confidence = line.confidence,
                words = words
            )
        }
    }
    return OcrResult(
        text = text,
        blocks = blocks,
        pageWidth = pageWidth,
        pageHeight = pageHeight
    )
}
