package com.cameratopdf.processing.detection

import com.cameratopdf.core.validation.CropGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentDetectorTest {

    /** Dark background with a bright rectangular "page". */
    private fun rectangleImage(
        w: Int = 480,
        h: Int = 360,
        left: Int = 60,
        top: Int = 50,
        right: Int = 420,
        bottom: Int = 310
    ): GrayImage {
        val pixels = ByteArray(w * h) { 30.toByte() }
        for (y in top..bottom) {
            for (x in left..right) {
                pixels[y * w + x] = 235.toByte()
            }
        }
        return GrayImage(w, h, pixels)
    }

    @Test
    fun `detects a bright page on a dark background`() {
        val image = rectangleImage()
        val result = DocumentDetector.detect(image)
        assertNotNull(result.quad)
        assertTrue(result.confidence > 0.25f)
        val quad = result.quad!!
        assertTrue(CropGeometry.validate(quad, image.width, image.height).isValid)

        val expected = listOf(60f to 50f, 420f to 50f, 420f to 310f, 60f to 310f)
        quad.points.forEachIndexed { index, p ->
            val (ex, ey) = expected[index]
            assertEquals("corner $index x", ex, p.x, 40f)
            assertEquals("corner $index y", ey, p.y, 40f)
        }
    }

    @Test
    fun `uniform image yields no detection`() {
        val w = 320
        val h = 240
        val image = GrayImage(w, h, ByteArray(w * h) { 128.toByte() })
        val result = DocumentDetector.detect(image)
        assertNull(result.quad)
    }

    @Test
    fun `tiny image is rejected safely`() {
        val image = GrayImage(10, 10, ByteArray(100) { 0 })
        val result = DocumentDetector.detect(image)
        assertNull(result.quad)
    }

    @Test
    fun `noise only image yields no confident quad`() {
        val w = 300
        val h = 300
        val random = java.util.Random(42)
        val image = GrayImage(w, h, ByteArray(w * h) { random.nextInt(256).toByte() })
        val result = DocumentDetector.detect(image)
        // Noise may occasionally form a quad, but it must never be high confidence.
        assertTrue(result.confidence < 0.75f)
    }
}
