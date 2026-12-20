package com.ni6hant.camera_to_pdf.core.validation

import com.ni6hant.camera_to_pdf.core.model.Quad
import com.ni6hant.camera_to_pdf.core.model.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CropGeometryTest {

    private val width = 1000
    private val height = 800

    @Test
    fun `valid quad inside bounds is accepted`() {
        val quad = Quad(Vec2(100f, 100f), Vec2(900f, 100f), Vec2(900f, 700f), Vec2(100f, 700f))
        assertTrue(CropGeometry.validate(quad, width, height).isValid)
    }

    @Test
    fun `points outside the image are rejected`() {
        val quad = Quad(Vec2(-5f, 100f), Vec2(900f, 100f), Vec2(900f, 700f), Vec2(100f, 700f))
        val result = CropGeometry.validate(quad, width, height) as CropValidation.Invalid
        assertTrue(CropIssue.POINT_OUT_OF_BOUNDS in result.issues)
    }

    @Test
    fun `self intersecting quad is rejected`() {
        // Bow-tie: TL -> TR(bottom right) -> BR(top right) -> BL
        val quad = Quad(Vec2(100f, 100f), Vec2(900f, 700f), Vec2(900f, 100f), Vec2(100f, 700f))
        val result = CropGeometry.validate(quad, width, height) as CropValidation.Invalid
        assertTrue(CropIssue.SELF_INTERSECTING in result.issues)
    }

    @Test
    fun `tiny area is rejected`() {
        val quad = Quad(Vec2(10f, 10f), Vec2(30f, 10f), Vec2(30f, 30f), Vec2(10f, 30f))
        val result = CropGeometry.validate(quad, width, height) as CropValidation.Invalid
        assertTrue(CropIssue.AREA_TOO_SMALL in result.issues)
    }

    @Test
    fun `degenerate zero-area quad is rejected`() {
        val quad = Quad(Vec2(100f, 100f), Vec2(100f, 100f), Vec2(100f, 100f), Vec2(100f, 100f))
        val result = CropGeometry.validate(quad, width, height) as CropValidation.Invalid
        assertTrue(CropIssue.DEGENERATE in result.issues || CropIssue.AREA_TOO_SMALL in result.issues)
    }

    @Test
    fun `non finite points are rejected`() {
        val quad = Quad(Vec2(Float.NaN, 0f), Vec2(900f, 100f), Vec2(900f, 700f), Vec2(100f, 700f))
        val result = CropGeometry.validate(quad, width, height) as CropValidation.Invalid
        assertTrue(CropIssue.NON_FINITE_POINT in result.issues)
    }

    @Test
    fun `orderCorners normalizes shuffled points clockwise from top left`() {
        val shuffled = listOf(
            Vec2(900f, 700f), // BR
            Vec2(100f, 100f), // TL
            Vec2(100f, 700f), // BL
            Vec2(900f, 100f)  // TR
        )
        val quad = CropGeometry.orderCorners(shuffled)
        assertEquals(Vec2(100f, 100f), quad.topLeft)
        assertEquals(Vec2(900f, 100f), quad.topRight)
        assertEquals(Vec2(900f, 700f), quad.bottomRight)
        assertEquals(Vec2(100f, 700f), quad.bottomLeft)
        assertTrue(CropGeometry.isConvex(quad.points))
    }

    @Test
    fun `rectifiedSize preserves aspect ratio and caps the long edge`() {
        val quad = Quad(Vec2(0f, 0f), Vec2(800f, 0f), Vec2(800f, 400f), Vec2(0f, 400f))
        val (w, h) = CropGeometry.rectifiedSize(quad, maxDimension = 2000)
        assertEquals(800, w)
        assertEquals(400, h)
        val (cappedW, cappedH) = CropGeometry.rectifiedSize(quad, maxDimension = 400)
        assertEquals(400, cappedW)
        assertEquals(200, cappedH)
    }

    @Test
    fun `clampToBounds keeps points inside the image`() {
        val quad = Quad(Vec2(-10f, -10f), Vec2(1100f, -5f), Vec2(1050f, 900f), Vec2(-1f, 820f))
        val clamped = CropGeometry.clampToBounds(quad, width, height)
        clamped.points.forEach { p ->
            assertTrue(p.x in 0f..width.toFloat())
            assertTrue(p.y in 0f..height.toFloat())
        }
    }

    @Test
    fun `polygon area uses shoelace formula`() {
        val square = listOf(Vec2(0f, 0f), Vec2(10f, 0f), Vec2(10f, 10f), Vec2(0f, 10f))
        assertEquals(100f, CropGeometry.polygonArea(square), 0.01f)
    }
}
