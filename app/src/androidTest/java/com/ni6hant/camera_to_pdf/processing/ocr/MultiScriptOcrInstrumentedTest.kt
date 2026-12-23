package com.ni6hant.camera_to_pdf.processing.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ni6hant.camera_to_pdf.core.ocr.OcrScript
import com.ni6hant.camera_to_pdf.data.settings.SettingsRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Smoke test that every bundled recognizer loads and returns a result
 * offline. Text accuracy is not asserted here (fonts/scripts vary by device).
 */
@RunWith(AndroidJUnit4::class)
class MultiScriptOcrInstrumentedTest {

    private fun textBitmap(text: String): Bitmap {
        val bitmap = Bitmap.createBitmap(700, 220, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val paint = Paint().apply {
            color = Color.BLACK
            textSize = 64f
            isAntiAlias = true
        }
        canvas.drawText(text, 30f, 130f, paint)
        return bitmap
    }

    @Test
    fun allBundledScriptsRecognizeOffline() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = MultiScriptOcrEngine(
            settings = SettingsRepository(context),
            deviceLanguages = { listOf("en-US") }
        )
        val samples = mapOf(
            OcrScript.LATIN to "Hello world 123",
            OcrScript.DEVANAGARI to "नमस्ते दुनिया",
            OcrScript.CHINESE to "你好世界",
            OcrScript.JAPANESE to "こんにちは",
            OcrScript.KOREAN to "안녕하세요"
        )
        samples.forEach { (script, text) ->
            val bitmap = textBitmap(text)
            try {
                val result = engine.recognize(bitmap, setOf(script))
                assertNotNull("No result for $script", result)
            } finally {
                bitmap.recycle()
            }
        }
    }

    @Test
    fun mixedEnglishAndHindiPageKeepsBothScripts() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = MultiScriptOcrEngine(
            settings = SettingsRepository(context),
            deviceLanguages = { listOf("en-US") }
        )
        val bitmap = Bitmap.createBitmap(900, 420, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val paint = Paint().apply {
            color = Color.BLACK
            textSize = 72f
            isAntiAlias = true
        }
        canvas.drawText("Hello", 40f, 120f, paint)
        canvas.drawText("नमस्ते", 40f, 280f, paint)
        try {
            val result = engine.recognize(
                bitmap,
                setOf(OcrScript.LATIN, OcrScript.DEVANAGARI)
            )
            assertNotNull("No result", result)
            val text = result!!.text
            assertTrue("Expected Latin text in: $text", text.any { it in 'A'..'Z' || it in 'a'..'z' })
            assertTrue(
                "Expected Devanagari text in: $text",
                text.any { it.code in 0x0900..0x097F }
            )
            assertNotNull("Merged layout missing", result.layout)
        } finally {
            bitmap.recycle()
        }
    }
}
