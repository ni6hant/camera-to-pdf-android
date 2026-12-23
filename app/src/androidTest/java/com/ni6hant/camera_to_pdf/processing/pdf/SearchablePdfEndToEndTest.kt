package com.ni6hant.camera_to_pdf.processing.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ni6hant.camera_to_pdf.core.model.ExportSettings
import com.ni6hant.camera_to_pdf.core.model.PageSizeOption
import com.ni6hant.camera_to_pdf.core.ocr.OcrScript
import com.ni6hant.camera_to_pdf.data.settings.SettingsRepository
import com.ni6hant.camera_to_pdf.processing.ocr.MultiScriptOcrEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

/**
 * End-to-end on-device check: a bilingual page is recognized by the real ML Kit
 * models, exported as a searchable PDF and left in the app's files directory
 * (`searchable-e2e.pdf`) so it can be pulled and inspected with a PDF tool.
 */
@RunWith(AndroidJUnit4::class)
class SearchablePdfEndToEndTest {

    @Test
    fun bilingualPageBecomesSearchablePdf() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val page = renderPage()
        val image = File(context.cacheDir, "e2e-page.jpg")
        FileOutputStream(image).use { page.bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }

        val engine = MultiScriptOcrEngine(
            settings = SettingsRepository(context),
            deviceLanguages = { listOf("en-US") }
        )
        val ocr = engine.recognize(
            page.bitmap,
            setOf(OcrScript.LATIN, OcrScript.DEVANAGARI)
        )
        assertNotNull("OCR returned no result", ocr)
        val layout = ocr!!.layout
        assertNotNull("OCR layout missing", layout)

        val output = File(context.filesDir, "searchable-e2e.pdf")
        FileOutputStream(output).use { stream ->
            PdfExporter().export(
                output = stream,
                pages = listOf(PdfPageInput(image.absolutePath, 0f, layout)),
                settings = ExportSettings(pageSize = PageSizeOption.FIT_IMAGE)
            )
        }
        page.bitmap.recycle()
        assertTrue("PDF was not written", output.length() > 0)
        android.util.Log.i("E2E", "PDF: ${output.absolutePath} (${output.length()} bytes)")
        android.util.Log.i("E2E", "OCR TEXT:\n${ocr.text}")
        Unit
    }

    private data class RenderedPage(val bitmap: Bitmap, val text: String)

    private fun renderPage(): RenderedPage {
        val bitmap = Bitmap.createBitmap(1200, 1600, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val paint = Paint().apply {
            color = Color.BLACK
            textSize = 64f
            isAntiAlias = true
        }
        val english = "Camera to PDF makes scans searchable"
        val hindi = "नमस्ते दुनिया यह हिंदी पाठ है"
        canvas.drawText(english, 80f, 200f, paint)
        canvas.drawText(hindi, 80f, 320f, paint)
        canvas.drawText("Invoice 12345", 80f, 440f, paint)
        return RenderedPage(bitmap, "$english\n$hindi")
    }
}
