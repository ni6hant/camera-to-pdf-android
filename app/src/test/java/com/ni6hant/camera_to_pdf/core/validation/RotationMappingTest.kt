package com.ni6hant.camera_to_pdf.core.validation

import com.ni6hant.camera_to_pdf.core.model.Quad
import com.ni6hant.camera_to_pdf.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RotationMappingTest {

    private val width = 100
    private val height = 50

    @Test
    fun `90 degrees swaps dimensions`() {
        assertEquals(50 to 100, RotationMapping.rotatedSize(width, height, 90f))
        assertEquals(100 to 50, RotationMapping.rotatedSize(width, height, 180f))
        assertEquals(100 to 50, RotationMapping.rotatedSize(width, height, 0f))
    }

    @Test
    fun `top left maps to top right after clockwise 90 degrees`() {
        val mapped = RotationMapping.mapPoint(Vec2(0f, 0f), width, height, 90f)
        assertEquals(50f, mapped.x, 0.01f)
        assertEquals(0f, mapped.y, 0.01f)
    }

    @Test
    fun `top left maps to bottom right after 180 degrees`() {
        val mapped = RotationMapping.mapPoint(Vec2(0f, 0f), width, height, 180f)
        assertEquals(100f, mapped.x, 0.01f)
        assertEquals(50f, mapped.y, 0.01f)
    }

    @Test
    fun `inverse mapping round trips for arbitrary angles`() {
        val points = listOf(Vec2(0f, 0f), Vec2(100f, 0f), Vec2(100f, 50f), Vec2(0f, 50f), Vec2(37f, 21f))
        for (angle in listOf(0.1f, 12.5f, 45f, 90f, 128.9f, 180f, 270f, 359.9f)) {
            for (p in points) {
                val mapped = RotationMapping.mapPoint(p, width, height, angle)
                val back = RotationMapping.inverseMapPoint(mapped, width, height, angle)
                assertEquals("x at $angle", p.x, back.x, 0.05f)
                assertEquals("y at $angle", p.y, back.y, 0.05f)
            }
        }
    }

    @Test
    fun `quad remap is identity when rotation is unchanged`() {
        val quad = Quad(Vec2(10f, 10f), Vec2(90f, 10f), Vec2(90f, 40f), Vec2(10f, 40f))
        assertEquals(quad, RotationMapping.remapQuad(quad, width, height, 30f, 30f))
    }

    @Test
    fun `quad remap 0 to 90 keeps a valid convex quad`() {
        val quad = Quad(Vec2(10f, 10f), Vec2(90f, 10f), Vec2(90f, 40f), Vec2(10f, 40f))
        val remapped = RotationMapping.remapQuad(quad, width, height, 0f, 90f)
        assertTrue(CropGeometry.isConvex(remapped.points))
        assertTrue(!CropGeometry.hasSelfIntersection(remapped.points))
        // Round trip back to the original.
        val back = RotationMapping.remapQuad(remapped, width, height, 90f, 0f)
        quad.points.forEachIndexed { i, expected ->
            assertEquals(expected.x, back.points[i].x, 0.05f)
            assertEquals(expected.y, back.points[i].y, 0.05f)
        }
    }
}
