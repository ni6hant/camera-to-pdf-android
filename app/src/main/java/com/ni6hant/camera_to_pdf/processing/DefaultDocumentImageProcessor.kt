package com.ni6hant.camera_to_pdf.processing

import android.graphics.Bitmap
import com.ni6hant.camera_to_pdf.core.model.EnhancementMode
import com.ni6hant.camera_to_pdf.core.model.Quad
import com.ni6hant.camera_to_pdf.core.validation.CropGeometry
import com.ni6hant.camera_to_pdf.processing.detection.DetectionResult
import com.ni6hant.camera_to_pdf.processing.detection.DocumentDetector
import com.ni6hant.camera_to_pdf.processing.detection.ScanImage
import com.ni6hant.camera_to_pdf.processing.enhancement.Enhancer
import com.ni6hant.camera_to_pdf.processing.perspective.ArgbImage
import com.ni6hant.camera_to_pdf.processing.perspective.PerspectiveWarper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Default [DocumentImageProcessor]: pure-Kotlin detection/warp/enhancement on
 * top of Android bitmaps. Runs on Dispatchers.Default and never on the main
 * thread.
 */
class DefaultDocumentImageProcessor(
    private val dispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.Default
) : DocumentImageProcessor {

    override suspend fun detect(source: Bitmap): DetectionResult = withContext(dispatcher) {
        val preview = Bitmaps.scaleDown(source.copy(Bitmap.Config.ARGB_8888, false), DETECT_DIM)
        try {
            val scanImage = ScanImage.fromArgb(Bitmaps.toArgb(preview))
            val result = DocumentDetector.detect(scanImage)
            // The detector ran on the downscaled preview; map corners back to
            // the caller's bitmap coordinate space.
            val scaleX = source.width.toFloat() / preview.width
            val scaleY = source.height.toFloat() / preview.height
            result.copy(
                quad = result.quad?.let { CropGeometry.scaleQuad(it, scaleX, scaleY) },
                sourceWidth = source.width,
                sourceHeight = source.height
            )
        } finally {
            preview.recycle()
        }
    }

    override suspend fun correctPerspective(
        source: Bitmap,
        quad: Quad,
        maxOutputDim: Int
    ): Bitmap = withContext(dispatcher) {
        val validation = CropGeometry.validate(quad, source.width, source.height)
        require(validation.isValid) { "Invalid crop quadrilateral" }
        val (outW, outH) = CropGeometry.rectifiedSize(quad, maxOutputDim)
        val argb = Bitmaps.toArgb(source)
        val warped = PerspectiveWarper.warp(argb, quad, outW, outH)
        Bitmaps.toBitmap(warped)
    }

    override suspend fun enhance(source: Bitmap, mode: EnhancementMode): Bitmap = withContext(dispatcher) {
        if (mode == EnhancementMode.ORIGINAL) {
            source
        } else {
            val argb = Bitmaps.toArgb(source)
            val enhanced = Enhancer.apply(mode, argb)
            Bitmaps.toBitmap(enhanced)
        }
    }

    override suspend fun preview(
        source: Bitmap,
        quad: Quad,
        mode: EnhancementMode,
        maxDimension: Int
    ): Bitmap = withContext(dispatcher) {
        val clamped = CropGeometry.clampToBounds(quad, source.width, source.height)
        val validation = CropGeometry.validate(clamped, source.width, source.height)
        if (!validation.isValid) {
            // Fall back to the full image so the preview never crashes.
            val full = Quad.fullImage(source.width, source.height)
            val (w, h) = CropGeometry.rectifiedSize(full, maxDimension)
            val warped = PerspectiveWarper.warp(Bitmaps.toArgb(source), full, w, h)
            return@withContext Bitmaps.toBitmap(Enhancer.apply(mode, warped))
        }
        val (w, h) = CropGeometry.rectifiedSize(clamped, maxDimension)
        val warped = PerspectiveWarper.warp(Bitmaps.toArgb(source), clamped, w, h)
        Bitmaps.toBitmap(Enhancer.apply(mode, warped))
    }

    companion object {
        const val DETECT_DIM = 1024
        const val MAX_OUTPUT_DIM = 2800
    }
}
