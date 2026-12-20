package com.ni6hant.camera_to_pdf.processing.pdf

import com.ni6hant.camera_to_pdf.core.model.PageSizeOption
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure page-layout math for PDF export. Kept Android-free so it is unit
 * tested directly.
 */
object PdfPageLayout {

    /** A4 and Letter in PDF points (1/72 inch). */
    const val A4_WIDTH_PT = 595f
    const val A4_HEIGHT_PT = 842f
    const val LETTER_WIDTH_PT = 612f
    const val LETTER_HEIGHT_PT = 792f

    /** Logical width used for "fit to image" pages. */
    const val FIT_BASE_WIDTH_PT = 595f

    data class PageSpec(
        val pageWidthPt: Float,
        val pageHeightPt: Float,
        val imageLeftPt: Float,
        val imageTopPt: Float,
        val imageWidthPt: Float,
        val imageHeightPt: Float
    )

    /**
     * Computes the page and image rectangles for an image of
     * [imageWidth]x[imageHeight] rotated by [rotationDegrees]. Aspect ratio is
     * always preserved (contain fit); nothing is cropped or stretched.
     */
    fun spec(
        pageSize: PageSizeOption,
        imageWidth: Int,
        imageHeight: Int,
        rotationDegrees: Int,
        marginPt: Float
    ): PageSpec {
        require(imageWidth > 0 && imageHeight > 0) { "Image dimensions must be positive" }
        val rotated = rotationDegrees % 360 != 0
        val swap = rotationDegrees % 180 != 0
        val effectiveW = if (swap) imageHeight else imageWidth
        val effectiveH = if (swap) imageWidth else imageHeight
        val aspect = effectiveW.toFloat() / effectiveH.toFloat()

        val pageW: Float
        val pageH: Float
        when (pageSize) {
            PageSizeOption.FIT_IMAGE -> {
                pageW = FIT_BASE_WIDTH_PT
                pageH = (FIT_BASE_WIDTH_PT / aspect).coerceIn(50f, 3000f)
            }
            PageSizeOption.A4 -> {
                pageW = A4_WIDTH_PT
                pageH = A4_HEIGHT_PT
            }
            PageSizeOption.LETTER -> {
                pageW = LETTER_WIDTH_PT
                pageH = LETTER_HEIGHT_PT
            }
        }

        val margin = if (pageSize == PageSizeOption.FIT_IMAGE) 0f else marginPt.coerceIn(0f, min(pageW, pageH) / 4f)
        val availableW = max(1f, pageW - margin * 2)
        val availableH = max(1f, pageH - margin * 2)
        var drawW = availableW
        var drawH = drawW / aspect
        if (drawH > availableH) {
            drawH = availableH
            drawW = drawH * aspect
        }
        val left = (pageW - drawW) / 2f
        val top = (pageH - drawH) / 2f
        return PageSpec(pageW, pageH, left, top, drawW, drawH)
    }

    fun pageWidthPx(spec: PageSpec): Int = max(1, spec.pageWidthPt.roundToInt())
    fun pageHeightPx(spec: PageSpec): Int = max(1, spec.pageHeightPt.roundToInt())
}
