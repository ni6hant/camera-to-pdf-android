package com.ni6hant.camera_to_pdf.processing.enhancement

import com.ni6hant.camera_to_pdf.core.model.EnhancementMode
import com.ni6hant.camera_to_pdf.processing.perspective.ArgbImage
import kotlin.math.max
import kotlin.math.min

/**
 * Pure-Kotlin enhancement filters: original, grayscale, and a document mode
 * using integral-image adaptive thresholding (handles uneven lighting better
 * than a global threshold).
 */
object Enhancer {

    fun apply(mode: EnhancementMode, image: ArgbImage): ArgbImage = when (mode) {
        EnhancementMode.ORIGINAL -> image
        EnhancementMode.GRAYSCALE -> grayscale(image)
        EnhancementMode.DOCUMENT -> document(image)
    }

    fun grayscale(image: ArgbImage): ArgbImage {
        val out = IntArray(image.pixels.size)
        for (i in image.pixels.indices) {
            val c = image.pixels[i]
            val l = luminance(c)
            out[i] = argb(0xFF, l, l, l)
        }
        return ArgbImage(image.width, image.height, out)
    }

    /**
     * Adaptive binarization: a pixel is paper (white) when it is brighter than
     * the local mean minus a bias; otherwise it is ink (black). Slight contrast
     * stretching keeps faded text visible.
     */
    fun document(image: ArgbImage, radius: Int = 12, bias: Int = 8): ArgbImage {
        val w = image.width
        val h = image.height
        val gray = IntArray(w * h)
        for (i in image.pixels.indices) gray[i] = luminance(image.pixels[i])

        // Integral image for O(1) window means.
        val integral = LongArray((w + 1) * (h + 1))
        for (y in 0 until h) {
            var rowSum = 0L
            for (x in 0 until w) {
                rowSum += gray[y * w + x]
                integral[(y + 1) * (w + 1) + (x + 1)] = integral[y * (w + 1) + (x + 1)] + rowSum
            }
        }
        fun windowMean(x: Int, y: Int): Int {
            val x0 = max(0, x - radius)
            val y0 = max(0, y - radius)
            val x1 = min(w - 1, x + radius)
            val y1 = min(h - 1, y + radius)
            val count = (x1 - x0 + 1) * (y1 - y0 + 1)
            val sum = integral[(y1 + 1) * (w + 1) + (x1 + 1)] -
                integral[y0 * (w + 1) + (x1 + 1)] -
                integral[(y1 + 1) * (w + 1) + x0] +
                integral[y0 * (w + 1) + x0]
            return (sum / count).toInt()
        }

        val out = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val v = gray[y * w + x]
                val mean = windowMean(x, y)
                // Soft threshold: distance from the local mean scaled to a
                // crisp black/white result.
                val threshold = mean - bias
                val result = if (v > threshold) {
                    // Paper: push toward white, preserving faint shading.
                    val t = ((v - threshold).toFloat() / max(1, 255 - threshold)).coerceIn(0f, 1f)
                    (180 + 75 * t).toInt().coerceIn(0, 255)
                } else {
                    // Ink: push toward black.
                    val t = (v.toFloat() / max(1, threshold)).coerceIn(0f, 1f)
                    (60 * t).toInt().coerceIn(0, 255)
                }
                out[y * w + x] = argb(0xFF, result, result, result)
            }
        }
        return ArgbImage(w, h, out)
    }

    fun luminance(color: Int): Int {
        val r = (color shr 16) and 0xFF
        val g = (color shr 8) and 0xFF
        val b = color and 0xFF
        return ((r * 299 + g * 587 + b * 114) / 1000).coerceIn(0, 255)
    }

    private fun argb(a: Int, r: Int, g: Int, b: Int): Int =
        (a shl 24) or (r shl 16) or (g shl 8) or b
}
