package com.ni6hant.camera_to_pdf.core.validation

import com.ni6hant.camera_to_pdf.core.model.Quad
import com.ni6hant.camera_to_pdf.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuadCodecTest {

    private val quad = Quad(
        Vec2(10f, 20f),
        Vec2(90f, 25f),
        Vec2(85f, 70f),
        Vec2(15f, 75f)
    )

    @Test
    fun `normalized encode-decode round trip`() {
        val encoded = QuadCodec.encodeNormalized(quad, 100, 100)
        val decoded = QuadCodec.decodeNormalized(encoded)!!
        quad.points.forEachIndexed { index, expected ->
            assertEquals(expected.x / 100f, decoded.points[index].x, 0.001f)
            assertEquals(expected.y / 100f, decoded.points[index].y, 0.001f)
        }
    }

    @Test
    fun `normalization is resolution independent`() {
        val at100 = QuadCodec.encodeNormalized(quad, 100, 100)
        val at200 = QuadCodec.encodeNormalized(
            Quad(quad.topLeft.copy(x = 20f, y = 40f), quad.topRight.copy(x = 180f, y = 50f), quad.bottomRight.copy(x = 170f, y = 140f), quad.bottomLeft.copy(x = 30f, y = 150f)),
            200, 200
        )
        assertEquals(at100, at200)
    }

    @Test
    fun `toPixels scales normalized coordinates`() {
        val normalized = QuadCodec.decodeNormalized("0,0;1,0;1,1;0,1")!!
        val pixels = QuadCodec.toPixels(normalized, 400, 300)
        assertEquals(Vec2(400f, 300f), pixels.bottomRight)
    }

    @Test
    fun `invalid strings decode to null`() {
        assertNull(QuadCodec.decodeNormalized(""))
        assertNull(QuadCodec.decodeNormalized("0,0;1,0;1,1"))
        assertNull(QuadCodec.decodeNormalized("a,b;1,0;1,1;0,1"))
    }

    @Test
    fun `decoded values are clamped to the unit square`() {
        val decoded = QuadCodec.decodeNormalized("0,0;2,0;1,1;0,-1")!!
        assertTrue(decoded.points.all { it.x in 0f..1f && it.y in 0f..1f })
    }
}
