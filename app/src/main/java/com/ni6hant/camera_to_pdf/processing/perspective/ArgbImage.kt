package com.ni6hant.camera_to_pdf.processing.perspective

/**
 * Plain ARGB pixel buffer (framework-free, so processing logic can be unit
 * tested on the JVM without Android graphics stubs).
 */
class ArgbImage(val width: Int, val height: Int, val pixels: IntArray) {
    init {
        require(width > 0 && height > 0) { "Image dimensions must be positive" }
        require(pixels.size == width * height) { "Pixel array does not match dimensions" }
    }

    fun pixelAt(x: Int, y: Int): Int = pixels[y * width + x]
}
