package com.ni6hant.camera_to_pdf.processing.perspective

import com.ni6hant.camera_to_pdf.core.model.Quad
import com.ni6hant.camera_to_pdf.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class HomographyTest {

    private val src = Quad(
        Vec2(120f, 80f),
        Vec2(880f, 140f),
        Vec2(820f, 720f),
        Vec2(160f, 660f)
    )

    private val dst = Quad(
        Vec2(0f, 0f),
        Vec2(400f, 0f),
        Vec2(400f, 300f),
        Vec2(0f, 300f)
    )

    @Test
    fun `maps all source corners onto destination corners`() {
        val h = Homography.fromQuadToQuad(src, dst)
        assertNotNull(h)
        src.points.forEachIndexed { index, point ->
            val mapped = h!!.map(point.x.toDouble(), point.y.toDouble())
            val expected = dst.points[index]
            assertEquals(expected.x, mapped.x, 0.5f)
            assertEquals(expected.y, mapped.y, 0.5f)
        }
    }

    @Test
    fun `inverse maps destination back to source`() {
        val h = Homography.fromQuadToQuad(src, dst)!!
        val inverse = h.invert()
        assertNotNull(inverse)
        dst.points.forEachIndexed { index, point ->
            val mapped = inverse!!.map(point.x.toDouble(), point.y.toDouble())
            val expected = src.points[index]
            assertEquals(expected.x, mapped.x, 0.5f)
            assertEquals(expected.y, mapped.y, 0.5f)
        }
    }

    @Test
    fun `degenerate quad returns null`() {
        val degenerate = Quad(
            Vec2(10f, 10f),
            Vec2(10f, 10f),
            Vec2(10f, 10f),
            Vec2(10f, 10f)
        )
        assertNull(Homography.fromQuadToQuad(degenerate, dst))
    }

    @Test
    fun `warp produces the requested dimensions`() {
        val source = ArgbImage(200, 150, IntArray(200 * 150) { 0xFF336699.toInt() })
        val quad = Quad(Vec2(10f, 10f), Vec2(190f, 10f), Vec2(190f, 140f), Vec2(10f, 140f))
        val warped = PerspectiveWarper.warp(source, quad, 180, 130)
        assertEquals(180, warped.width)
        assertEquals(130, warped.height)
        // Solid source remains solid after sampling.
        assertEquals(0xFF336699.toInt(), warped.pixelAt(90, 65))
    }
}
