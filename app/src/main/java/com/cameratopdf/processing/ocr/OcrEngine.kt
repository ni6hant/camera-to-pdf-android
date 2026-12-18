package com.cameratopdf.processing.ocr

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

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
     * Recognizes text in [bitmap]. Returns null when the model is unavailable
     * on this device; recognition failures throw.
     */
    suspend fun recognize(bitmap: Bitmap): OcrResult?
}

/**
 * ML Kit Latin text recognition. The dependency ships the bundled model, so
 * recognition works offline once the app is installed.
 */
class MlKitOcrEngine : OcrEngine {

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    override suspend fun recognize(bitmap: Bitmap): OcrResult? = withContext(Dispatchers.Default) {
        val image = InputImage.fromBitmap(bitmap, 0)
        suspendCancellableCoroutine { continuation ->
            recognizer.process(image)
                .addOnSuccessListener { visionText ->
                    if (!continuation.isActive) return@addOnSuccessListener
                    val blocks = mutableListOf<OcrBlock>()
                    for (block in visionText.textBlocks) {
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
                    continuation.resumeWith(
                        Result.success(OcrResult(visionText.text, blocks))
                    )
                }
                .addOnFailureListener { error ->
                    if (continuation.isActive) continuation.resumeWith(Result.failure(error))
                }
        }
    }
}
