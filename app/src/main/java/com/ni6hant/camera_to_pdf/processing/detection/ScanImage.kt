package com.ni6hant.camera_to_pdf.processing.detection

import com.ni6hant.camera_to_pdf.processing.perspective.ArgbImage

/**
 * Detection input: luminance plus saturation, both 0..255. Keeping this
 * framework-free lets the detector run in JVM unit tests; [fromArgb] is the
 * production path and [fromGray] keeps grayscale-only tests simple.
 */
class ScanImage(
    val width: Int,
    val height: Int,
    val luminance: ByteArray,
    val saturation: ByteArray
) {
    init {
        require(width > 0 && height > 0) { "Dimensions must be positive" }
        require(luminance.size == width * height) { "Luminance size mismatch" }
        require(saturation.size == width * height) { "Saturation size mismatch" }
    }

    fun luminanceAt(x: Int, y: Int): Int = luminance[y * width + x].toInt() and 0xFF

    fun saturationAt(x: Int, y: Int): Int = saturation[y * width + x].toInt() and 0xFF

    companion object {
        fun fromGray(image: GrayImage): ScanImage =
            ScanImage(image.width, image.height, image.pixels.copyOf(), ByteArray(image.pixels.size))

        fun fromArgb(image: ArgbImage): ScanImage {
            val lum = ByteArray(image.pixels.size)
            val sat = ByteArray(image.pixels.size)
            image.pixels.forEachIndexed { index, color ->
                val r = (color shr 16) and 0xFF
                val g = (color shr 8) and 0xFF
                val b = color and 0xFF
                lum[index] = ((r * 299 + g * 587 + b * 114) / 1000).toByte()
                val max = maxOf(r, g, b)
                val min = minOf(r, g, b)
                sat[index] = if (max == 0) 0 else (((max - min) * 255) / max).toByte()
            }
            return ScanImage(image.width, image.height, lum, sat)
        }
    }
}
