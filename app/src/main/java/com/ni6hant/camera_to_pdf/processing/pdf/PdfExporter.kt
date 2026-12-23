package com.ni6hant.camera_to_pdf.processing.pdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.ni6hant.camera_to_pdf.core.model.ExportSettings
import com.ni6hant.camera_to_pdf.core.ocr.OcrLayout
import com.ni6hant.camera_to_pdf.core.model.ImageQuality
import com.ni6hant.camera_to_pdf.processing.Bitmaps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import kotlin.coroutines.coroutineContext

data class PdfPageInput(
    val imagePath: String,
    val rotationDegrees: Float,
    /**
     * Recognized word layout of the processed page image. When present, an
     * invisible text layer is drawn over the image so the PDF is searchable.
     */
    val ocrLayout: OcrLayout? = null
)

data class PdfExportResult(val pageCount: Int)

/**
 * Renders ordered pages into a PDF with Android's PdfDocument.
 *
 * Each page is decoded separately at the quality preset's resolution, rotated,
 * JPEG-compressed once and drawn preserving aspect ratio. Only one page bitmap
 * is alive at a time to keep memory bounded.
 */
class PdfExporter {

    suspend fun export(
        output: OutputStream,
        pages: List<PdfPageInput>,
        settings: ExportSettings,
        onProgress: (Float) -> Unit = {}
    ): PdfExportResult = withContext(Dispatchers.IO) {
        require(pages.isNotEmpty()) { "No pages to export" }
        val document = PdfDocument()
        try {
            val quality = settings.quality
            pages.forEachIndexed { index, page ->
                coroutineContext.ensureActive()
                val file = File(page.imagePath)
                require(file.exists()) { "Page image missing" }
                val decoded = Bitmaps.decodeFile(file, quality.maxDimensionPx)
                    ?: error("Page image could not be decoded")
                var bitmap: Bitmap = decoded
                try {
                    if (page.rotationDegrees % 360f != 0f) {
                        bitmap = Bitmaps.rotate(bitmap, page.rotationDegrees)
                    }
                    val spec = PdfPageLayout.spec(
                        settings.pageSize,
                        bitmap.width,
                        bitmap.height,
                        rotationDegrees = 0,
                        marginPt = settings.marginPt
                    )
                    val info = PdfDocument.PageInfo.Builder(
                        PdfPageLayout.pageWidthPx(spec),
                        PdfPageLayout.pageHeightPx(spec),
                        index + 1
                    ).create()
                    val pdfPage = document.startPage(info)
                    val canvas = pdfPage.canvas
                    canvas.drawColor(Color.WHITE)
                    val scaled = scaleToFit(bitmap, spec.imageWidthPt, spec.imageHeightPt, quality)
                    try {
                        val dst = RectF(
                            spec.imageLeftPt,
                            spec.imageTopPt,
                            spec.imageLeftPt + spec.imageWidthPt,
                            spec.imageTopPt + spec.imageHeightPt
                        )
                        canvas.drawBitmap(scaled, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
                    } finally {
                        if (scaled != bitmap) scaled.recycle()
                    }
                    page.ocrLayout?.let { layout ->
                        drawTextLayer(canvas, layout, spec)
                    }
                    document.finishPage(pdfPage)
                } finally {
                    if (bitmap != decoded) bitmap.recycle()
                    decoded.recycle()
                }
                onProgress((index + 1).toFloat() / pages.size)
            }
            coroutineContext.ensureActive()
            document.writeTo(output)
            output.flush()
            PdfExportResult(pages.size)
        } finally {
            document.close()
        }
    }

    /**
     * Draws the OCR words as fully transparent text at their image positions.
     * The page still looks like the scan, but viewers can search, select and
     * copy the recognized text. Skia shapes complex scripts (Devanagari,
     * CJK) and embeds the needed font subsets in the PDF.
     */
    private fun drawTextLayer(canvas: Canvas, layout: OcrLayout, spec: PdfPageLayout.PageSpec) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            // Alpha 0 is optimized away by the PDF backend; alpha 1 is
            // invisible on screen but keeps the text in the content stream.
            color = Color.argb(1, 0, 0, 0)
            typeface = Typeface.DEFAULT
        }
        PdfTextLayout.runs(layout, spec).forEach { run ->
            val width = run.right - run.left
            val height = run.bottom - run.top
            paint.textSize = height
            paint.textScaleX = 1f
            val measured = paint.measureText(run.text)
            if (measured > 0f) {
                paint.textScaleX = (width / measured).coerceIn(0.1f, 6f)
            }
            val metrics = paint.fontMetrics
            val span = metrics.descent - metrics.ascent
            val baseline = if (span > 0f) {
                run.top - metrics.ascent * (height / span)
            } else {
                run.bottom
            }
            canvas.drawText(run.text, run.left, baseline, paint)
        }
    }

    /**
     * Rescales to the drawn size (bounded by the preset's max dimension) and
     * round-trips through JPEG so the PDF carries compressed image data.
     */
    private fun scaleToFit(
        source: Bitmap,
        targetWidthPt: Float,
        targetHeightPt: Float,
        quality: ImageQuality
    ): Bitmap {
        val aspect = source.width.toFloat() / source.height
        var targetW = targetWidthPt * quality.targetDpi / 72f
        var targetH = targetW / aspect
        val maxDim = quality.maxDimensionPx.toFloat()
        if (targetW > maxDim || targetH > maxDim) {
            val scale = maxDim / maxOf(targetW, targetH)
            targetW *= scale
            targetH *= scale
        }
        val w = targetW.toInt().coerceAtLeast(1)
        val h = targetH.toInt().coerceAtLeast(1)
        val resized = Bitmap.createScaledBitmap(source, w, h, true)
        val jpeg = ByteArrayOutputStream()
        resized.compress(Bitmap.CompressFormat.JPEG, quality.jpegQuality, jpeg)
        if (resized != source) resized.recycle()
        val bytes = jpeg.toByteArray()
        return android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: error("JPEG round-trip failed")
    }

    /**
     * Renders a single page exactly as it would be embedded in the PDF
     * (resolution, rotation and JPEG compression included) for the 100%
     * preview. The caller owns the returned bitmap.
     */
    fun renderPagePreview(page: PdfPageInput, settings: ExportSettings): Bitmap? {
        val file = File(page.imagePath)
        if (!file.exists()) return null
        val decoded = Bitmaps.decodeFile(file, settings.quality.maxDimensionPx) ?: return null
        var bitmap = decoded
        try {
            if (page.rotationDegrees % 360f != 0f) {
                bitmap = Bitmaps.rotate(bitmap, page.rotationDegrees)
            }
            val spec = PdfPageLayout.spec(
                settings.pageSize,
                bitmap.width,
                bitmap.height,
                rotationDegrees = 0,
                marginPt = settings.marginPt
            )
            return scaleToFit(bitmap, spec.imageWidthPt, spec.imageHeightPt, settings.quality)
        } finally {
            if (bitmap != decoded) bitmap.recycle()
            decoded.recycle()
        }
    }
}
