package com.ni6hant.camera_to_pdf.core.model

import kotlin.math.roundToInt

/**
 * Image quality for PDF export, driven by a single 10..100 slider value.
 * Higher values increase JPEG quality, render resolution (DPI) and the
 * maximum image dimension together, so output size grows monotonically.
 */
data class ImageQuality(
    val jpegQuality: Int,
    val targetDpi: Int,
    val maxDimensionPx: Int
) {
    /** The slider position that produced this quality. */
    val sliderValue: Int get() = jpegQuality

    companion object {
        const val MIN_SLIDER = 10
        const val MAX_SLIDER = 100

        fun fromSlider(value: Int): ImageQuality {
            val v = value.coerceIn(MIN_SLIDER, MAX_SLIDER)
            val t = (v - MIN_SLIDER).toFloat() / (MAX_SLIDER - MIN_SLIDER)
            return ImageQuality(
                jpegQuality = v,
                targetDpi = (90 + 150 * t).roundToInt(),
                maxDimensionPx = (900 + 1700 * t).roundToInt()
            )
        }

        val BALANCED: ImageQuality = fromSlider(70)
    }
}
