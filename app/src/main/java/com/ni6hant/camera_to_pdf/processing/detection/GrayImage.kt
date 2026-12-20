package com.ni6hant.camera_to_pdf.processing.detection

/** 8-bit grayscale image, framework-free for JVM unit tests. */
class GrayImage(val width: Int, val height: Int, val pixels: ByteArray) {
    init {
        require(width > 0 && height > 0)
        require(pixels.size == width * height)
    }

    fun valueAt(x: Int, y: Int): Int = pixels[y * width + x].toInt() and 0xFF
}
