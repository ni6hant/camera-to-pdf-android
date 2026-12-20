package com.ni6hant.camera_to_pdf.processing.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ni6hant.camera_to_pdf.core.model.ExportSettings
import com.ni6hant.camera_to_pdf.core.model.PageSizeOption
import com.ni6hant.camera_to_pdf.core.model.ImageQuality
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.util.Random

/**
 * Device-side PDF tests: validity, page count, page order (via page aspect
 * ratios) and the size/quality trade-off of the compression presets.
 */
@RunWith(AndroidJUnit4::class)
class PdfExporterInstrumentedTest {

    private lateinit var dir: File

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        dir = File(context.cacheDir, "pdf-test-${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun writePage(name: String, width: Int, height: Int, color: Int, noisy: Boolean = false): PdfPageInput {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(color)
        if (noisy) {
            val paint = Paint()
            val random = Random(7)
            for (i in 0 until 4000) {
                paint.color = Color.rgb(random.nextInt(256), random.nextInt(256), random.nextInt(256))
                canvas.drawCircle(
                    random.nextFloat() * width,
                    random.nextFloat() * height,
                    random.nextFloat() * 6f + 1f,
                    paint
                )
            }
        }
        val textPaint = Paint().apply {
            this.color = Color.BLACK
            textSize = height / 12f
        }
        canvas.drawText("Page $name", 40f, height / 2f, textPaint)
        val file = File(dir, "$name.jpg")
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        bitmap.recycle()
        return PdfPageInput(file.absolutePath, 0f)
    }

    private fun renderPages(pdf: File): List<Pair<Int, Int>> {
        val result = mutableListOf<Pair<Int, Int>>()
        ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                for (i in 0 until renderer.pageCount) {
                    val page = renderer.openPage(i)
                    try {
                        result += page.width to page.height
                    } finally {
                        page.close()
                    }
                }
            }
        }
        return result
    }

    private fun exportTo(file: File, pages: List<PdfPageInput>, settings: ExportSettings): Long {
        runBlocking {
            file.outputStream().use { stream ->
                PdfExporter().export(stream, pages, settings)
            }
        }
        return file.length()
    }

    @Test
    fun exportsAllPagesInOrder() = runBlocking {
        val pages = listOf(
            writePage("landscape", 800, 600, Color.RED),
            writePage("portrait", 600, 800, Color.BLUE),
            writePage("landscape2", 800, 600, Color.GREEN)
        )
        val out = File(dir, "ordered.pdf")
        var lastProgress = 0f
        out.outputStream().use { stream ->
            PdfExporter().export(
                output = stream,
                pages = pages,
                settings = ExportSettings(pageSize = PageSizeOption.FIT_IMAGE, quality = ImageQuality.fromSlider(70)),
                onProgress = { lastProgress = it }
            )
        }
        assertEquals(1f, lastProgress, 0.001f)
        assertTrue(out.length() > 0)

        val rendered = renderPages(out)
        assertEquals(3, rendered.size)
        assertTrue("page 1 should be landscape", rendered[0].first > rendered[0].second)
        assertTrue("page 2 should be portrait", rendered[1].second > rendered[1].first)
        assertTrue("page 3 should be landscape", rendered[2].first > rendered[2].second)
    }

    @Test
    fun rotationIsAppliedToPage() {
        val page = writePage("rot", 800, 600, Color.YELLOW)
        val out = File(dir, "rotated.pdf")
        exportTo(
            out,
            listOf(page.copy(rotationDegrees = 90f)),
            ExportSettings(pageSize = PageSizeOption.FIT_IMAGE)
        )
        val rendered = renderPages(out)
        assertEquals(1, rendered.size)
        assertTrue("90 degree rotation should make the page portrait", rendered[0].second > rendered[0].first)
    }

    @Test
    fun a4PagesHaveA4Aspect() {
        val out = File(dir, "a4.pdf")
        exportTo(
            out,
            listOf(writePage("a4", 700, 500, Color.MAGENTA)),
            ExportSettings(pageSize = PageSizeOption.A4)
        )
        val rendered = renderPages(out)
        assertEquals(1, rendered.size)
        val ratio = rendered[0].first.toFloat() / rendered[0].second
        assertEquals(595f / 842f, ratio, 0.02f)
    }

    @Test
    fun qualityPresetsProduceOrderedSizes() {
        val page = writePage("noisy", 2000, 1600, Color.LTGRAY, noisy = true)
        val smaller = exportTo(File(dir, "q-smaller.pdf"), listOf(page), ExportSettings(quality = ImageQuality.fromSlider(40)))
        val balanced = exportTo(File(dir, "q-balanced.pdf"), listOf(page), ExportSettings(quality = ImageQuality.fromSlider(70)))
        val higher = exportTo(File(dir, "q-higher.pdf"), listOf(page), ExportSettings(quality = ImageQuality.fromSlider(92)))
        assertTrue("smaller ($smaller) < balanced ($balanced)", smaller < balanced)
        assertTrue("balanced ($balanced) < higher ($higher)", balanced < higher)
    }

    @Test
    fun emptyPageListFails() {
        runBlocking {
            val failed = runCatching {
                PdfExporter().export(dir.resolve("empty.pdf").outputStream(), emptyList(), ExportSettings())
            }.isFailure
            assertTrue(failed)
        }
    }
}
