package com.ni6hant.camera_to_pdf.processing.enhancement

import com.ni6hant.camera_to_pdf.core.model.EnhancementMode
import com.ni6hant.camera_to_pdf.processing.perspective.ArgbImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class EnhancerTest {

    private fun solid(color: Int, w: Int = 4, h: Int = 4) =
        ArgbImage(w, h, IntArray(w * h) { color })

    @Test
    fun `original mode returns the same image`() {
        val image = solid(0xFF123456.toInt())
        assertSame(image, Enhancer.apply(EnhancementMode.ORIGINAL, image))
    }

    @Test
    fun `grayscale uses standard luminance weights`() {
        val red = solid(0xFFFF0000.toInt())
        val gray = Enhancer.grayscale(red)
        val pixel = gray.pixelAt(0, 0)
        assertEquals(76, (pixel shr 16) and 0xFF) // 299/1000 * 255
        assertEquals(76, pixel and 0xFF)
        assertEquals(0xFF, (pixel shr 24) and 0xFF)
    }

    @Test
    fun `document mode turns paper white and ink black`() {
        val w = 60
        val h = 60
        val pixels = IntArray(w * h) { 0xFFF0F0F0.toInt() } // paper
        for (y in 20 until 40) {
            for (x in 20 until 40) {
                pixels[y * w + x] = 0xFF202020.toInt() // ink block
            }
        }
        val image = ArgbImage(w, h, pixels)
        val doc = Enhancer.document(image)
        val ink = doc.pixelAt(30, 30)
        val paper = doc.pixelAt(5, 5)
        assertTrue("ink should be dark but was $ink", (ink and 0xFF) < 90)
        assertTrue("paper should be light but was $paper", (paper and 0xFF) > 170)
    }

    @Test
    fun `document mode output is grayscale`() {
        val image = solid(0xFF3A7F2C.toInt(), 32, 32)
        val doc = Enhancer.document(image)
        doc.pixels.forEach { pixel ->
            val r = (pixel shr 16) and 0xFF
            val g = (pixel shr 8) and 0xFF
            val b = pixel and 0xFF
            assertEquals(r, g)
            assertEquals(g, b)
        }
    }
}
