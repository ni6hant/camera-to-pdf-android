package com.ni6hant.camera_to_pdf.processing.pdf

import com.ni6hant.camera_to_pdf.core.model.PageSizeOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfPageLayoutTest {

    private fun aspect(spec: PdfPageLayout.PageSpec) = spec.imageWidthPt / spec.imageHeightPt

    @Test
    fun `fit to image page matches image aspect`() {
        val spec = PdfPageLayout.spec(PageSizeOption.FIT_IMAGE, 1000, 500, 0, 0f)
        assertEquals(2f, spec.pageWidthPt / spec.pageHeightPt, 0.02f)
        assertEquals(2f, aspect(spec), 0.02f)
    }

    @Test
    fun `a4 uses standard dimensions and contains the image`() {
        val spec = PdfPageLayout.spec(PageSizeOption.A4, 1000, 500, 0, 24f)
        assertEquals(595f, spec.pageWidthPt, 0.5f)
        assertEquals(842f, spec.pageHeightPt, 0.5f)
        assertTrue(spec.imageLeftPt >= 0f)
        assertTrue(spec.imageTopPt >= 0f)
        assertTrue(spec.imageLeftPt + spec.imageWidthPt <= spec.pageWidthPt + 0.5f)
        assertTrue(spec.imageTopPt + spec.imageHeightPt <= spec.pageHeightPt + 0.5f)
        assertEquals(2f, aspect(spec), 0.02f)
    }

    @Test
    fun `letter page uses standard dimensions`() {
        val spec = PdfPageLayout.spec(PageSizeOption.LETTER, 500, 1000, 0, 16f)
        assertEquals(612f, spec.pageWidthPt, 0.5f)
        assertEquals(792f, spec.pageHeightPt, 0.5f)
    }

    @Test
    fun `90 degree rotation swaps the effective aspect`() {
        val normal = PdfPageLayout.spec(PageSizeOption.A4, 1000, 500, 0, 24f)
        val rotated = PdfPageLayout.spec(PageSizeOption.A4, 1000, 500, 90, 24f)
        assertEquals(2f, aspect(normal), 0.02f)
        assertEquals(0.5f, aspect(rotated), 0.02f)
    }

    @Test
    fun `tall image is height-limited and centered`() {
        val spec = PdfPageLayout.spec(PageSizeOption.A4, 500, 4000, 0, 24f)
        val availableH = 842f - 48f
        assertEquals(availableH, spec.imageHeightPt, 1f)
        assertTrue(spec.imageWidthPt < spec.imageHeightPt)
        assertEquals((595f - spec.imageWidthPt) / 2f, spec.imageLeftPt, 1f)
    }

    @Test
    fun `margin is clamped for tiny pages`() {
        val spec = PdfPageLayout.spec(PageSizeOption.A4, 100, 100, 0, 10_000f)
        assertTrue(spec.imageWidthPt > 0f)
        assertTrue(spec.imageHeightPt > 0f)
    }
}
