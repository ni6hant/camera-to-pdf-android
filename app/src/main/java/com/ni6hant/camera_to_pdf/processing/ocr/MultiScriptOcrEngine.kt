package com.ni6hant.camera_to_pdf.processing.ocr

import android.graphics.Bitmap
import android.os.LocaleList
import com.ni6hant.camera_to_pdf.core.ocr.OcrMerger
import com.ni6hant.camera_to_pdf.core.ocr.OcrScript
import com.ni6hant.camera_to_pdf.core.ocr.ScriptSelector
import com.ni6hant.camera_to_pdf.data.settings.SettingsRepository
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.TextRecognizerOptionsInterface
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Runs the bundled ML Kit recognizers for the selected scripts and merges
 * their output into one page layout. Recognizers are created lazily and run
 * one at a time to bound memory.
 *
 * Merging matters for mixed-script pages (for example English and Hindi on
 * the same document): each model only reads its own script, so their results
 * are combined word by word instead of keeping a single best page result.
 *
 * Everything runs on-device; no content leaves the phone.
 */
class MultiScriptOcrEngine(
    private val settings: SettingsRepository,
    private val deviceLanguages: () -> List<String> = {
        LocaleList.getDefault().toLanguageTags().split(",")
    }
) : OcrEngine {

    private val recognizers = mutableMapOf<OcrScript, TextRecognizer>()

    override suspend fun recognize(bitmap: Bitmap, scripts: Set<OcrScript>): OcrResult? =
        withContext(Dispatchers.Default) {
            val ordered = resolveScripts(scripts)
            val results = mutableListOf<OcrResult>()
            for (script in ordered) {
                val result = runCatching { recognizeWith(script, bitmap) }.getOrNull() ?: continue
                results += result
            }
            if (results.isEmpty()) return@withContext null
            OcrMerger.merge(results, bitmap.width, bitmap.height)
                ?: results.maxByOrNull { result -> result.blocks.sumOf { it.text.length } }
        }

    /** Enabled scripts, ordered by primary script then device-locale affinity. */
    private fun resolveScripts(requested: Set<OcrScript>): List<OcrScript> {
        val localeScripts = ScriptSelector.scriptsForLanguages(deviceLanguages())
        val enabled = settings.enabledScripts.value.ifEmpty { localeScripts }
        val base = (if (requested.isNotEmpty()) requested else enabled)
            .ifEmpty { setOf(OcrScript.LATIN) }
        val primary = settings.primaryScript.value
        return base.sortedWith(
            compareByDescending<OcrScript> { it == primary }
                .thenByDescending { it in localeScripts }
                .thenBy { it.ordinal }
        )
    }

    private suspend fun recognizeWith(script: OcrScript, bitmap: Bitmap): OcrResult {
        val recognizer = recognizers.getOrPut(script) {
            TextRecognition.getClient(optionsFor(script))
        }
        val image = InputImage.fromBitmap(bitmap, 0)
        val recognized: Text = suspendCancellableCoroutine { continuation ->
            recognizer.process(image)
                .addOnSuccessListener { text ->
                    if (continuation.isActive) continuation.resume(text)
                }
                .addOnFailureListener { error ->
                    if (continuation.isActive) continuation.resumeWithException(error)
                }
        }
        return recognized.toOcrResult(script, bitmap.width, bitmap.height)
    }

    private fun optionsFor(script: OcrScript): TextRecognizerOptionsInterface = when (script) {
        OcrScript.LATIN -> TextRecognizerOptions.DEFAULT_OPTIONS
        OcrScript.DEVANAGARI -> DevanagariTextRecognizerOptions.Builder().build()
        OcrScript.CHINESE -> ChineseTextRecognizerOptions.Builder().build()
        OcrScript.JAPANESE -> JapaneseTextRecognizerOptions.Builder().build()
        OcrScript.KOREAN -> KoreanTextRecognizerOptions.Builder().build()
    }
}
