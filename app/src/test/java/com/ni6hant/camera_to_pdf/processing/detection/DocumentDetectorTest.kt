package com.ni6hant.camera_to_pdf.processing.detection

import com.ni6hant.camera_to_pdf.core.model.Quad
import com.ni6hant.camera_to_pdf.core.validation.CropGeometry
import com.ni6hant.camera_to_pdf.processing.perspective.ArgbImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class DocumentDetectorTest {

    // ------------------------------------------------------- gray scenarios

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

    // ------------------------------------------------------ color scenarios

    private fun argb(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    /**
     * Builds a photo-like scene: saturated patterned background, a bright
     * neutral page (optionally with a left-side shadow gradient) and dark text
     * lines on the page.
     */
    private fun documentScene(
        w: Int = 640,
        h: Int = 480,
        pageLeft: Int = 120,
        pageTop: Int = 80,
        pageRight: Int = 520,
        pageBottom: Int = 400,
        shadowWidth: Int = 0,
        darkBackground: Boolean = false
    ): ArgbImage {
        val pixels = IntArray(w * h)
        val random = Random(7)
        for (y in 0 until h) {
            for (x in 0 until w) {
                pixels[y * w + x] = if (darkBackground) {
                    // Dark, cluttered desk: near-black with random warm specks.
                    val v = random.nextInt(30, 90)
                    argb(v, v / 2, v / 3)
                } else {
                    // Saturated patterned fabric (like a bedsheet).
                    val checker = ((x / 40) + (y / 40)) % 2 == 0
                    if (checker) argb(200, 150, 100) else argb(140, 90, 45)
                }
            }
        }
        for (y in pageTop until pageBottom) {
            for (x in pageLeft until pageRight) {
                val shadow = if (shadowWidth > 0 && x < pageLeft + shadowWidth) {
                    ((x - pageLeft) * 110 / shadowWidth).coerceIn(0, 110)
                } else {
                    110
                }
                val base = (135 + shadow).coerceAtMost(245)
                val isText = (y - pageTop) % 18 in 0..2 && x > pageLeft + 30 && x < pageRight - 30
                val v = if (isText) 50 else base
                pixels[y * w + x] = argb(v, v, v)
            }
        }
        return ArgbImage(w, h, pixels)
    }

    private fun assertQuadNear(quad: Quad, expected: Quad, tolerance: Float) {
        quad.points.forEachIndexed { index, actual ->
            val want = expected.points[index]
            assertTrue(
                "corner $index off: actual=$actual expected=$want",
                abs(actual.x - want.x) <= tolerance && abs(actual.y - want.y) <= tolerance
            )
        }
    }

    @Test
    fun `detects page on saturated patterned background`() {
        val scene = documentScene()
        val result = DocumentDetector.detect(ScanImage.fromArgb(scene))
        assertTrue("expected detection, got none", result.detected)
        val expected = Quad(
            com.ni6hant.camera_to_pdf.core.model.Vec2(120f, 80f),
            com.ni6hant.camera_to_pdf.core.model.Vec2(520f, 80f),
            com.ni6hant.camera_to_pdf.core.model.Vec2(520f, 400f),
            com.ni6hant.camera_to_pdf.core.model.Vec2(120f, 400f)
        )
        assertQuadNear(result.quad!!, expected, tolerance = 70f)
    }

    @Test
    fun `detects page with shadowed left edge`() {
        val scene = documentScene(shadowWidth = 70)
        val result = DocumentDetector.detect(ScanImage.fromArgb(scene))
        assertTrue("expected detection, got none", result.detected)
        val quad = result.quad!!
        // Left edge should reach the page area rather than stopping at the
        // shadow: allow generous tolerance but require it to be left of the
        // shadow strip's end.
        assertTrue("left corners too far inside: $quad", quad.topLeft.x < 190f && quad.bottomLeft.x < 190f)
    }

    @Test
    fun `detects page on dark cluttered background`() {
        val scene = documentScene(darkBackground = true)
        val result = DocumentDetector.detect(ScanImage.fromArgb(scene))
        assertTrue("expected detection, got none", result.detected)
        val expected = Quad(
            com.ni6hant.camera_to_pdf.core.model.Vec2(120f, 80f),
            com.ni6hant.camera_to_pdf.core.model.Vec2(520f, 80f),
            com.ni6hant.camera_to_pdf.core.model.Vec2(520f, 400f),
            com.ni6hant.camera_to_pdf.core.model.Vec2(120f, 400f)
        )
        assertQuadNear(result.quad!!, expected, tolerance = 70f)
    }

    @Test
    fun `saturated bright background is not mistaken for the page`() {
        val w = 640
        val h = 480
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                // Bright but strongly saturated orange background.
                pixels[y * w + x] = argb(255, 140, 20)
            }
        }
        // Neutral page in the middle.
        for (y in 150 until 350) {
            for (x in 200 until 440) {
                pixels[y * w + x] = argb(235, 235, 235)
            }
        }
        val result = DocumentDetector.detect(ScanImage.fromArgb(ArgbImage(w, h, pixels)))
        assertTrue(result.detected)
        val quad = result.quad!!
        // The chosen quad must overlap the neutral page, not the orange field.
        val center = com.ni6hant.camera_to_pdf.core.model.Vec2(320f, 250f)
        val inside = quad.points.let { pts ->
            var inside = false
            var j = pts.size - 1
            for (i in pts.indices) {
                val xi = pts[i].x
                val yi = pts[i].y
                val xj = pts[j].x
                val yj = pts[j].y
                if ((yi > center.y) != (yj > center.y) &&
                    center.x < (xj - xi) * (center.y - yi) / (yj - yi) + xi
                ) {
                    inside = !inside
                }
                j = i
            }
            inside
        }
        assertTrue("quad does not contain the page center: $quad", inside)
    }
}
