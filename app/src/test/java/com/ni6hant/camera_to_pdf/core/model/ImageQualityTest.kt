package com.ni6hant.camera_to_pdf.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageQualityTest {

    @Test
    fun `slider mapping is monotonic across resolution, dpi and jpeg quality`() {
        val low = ImageQuality.fromSlider(ImageQuality.MIN_SLIDER)
        val mid = ImageQuality.fromSlider(55)
        val high = ImageQuality.fromSlider(ImageQuality.MAX_SLIDER)
        assertEquals(ImageQuality.MIN_SLIDER, low.jpegQuality)
        assertEquals(ImageQuality.MAX_SLIDER, high.jpegQuality)
        assertTrue(low.targetDpi < mid.targetDpi)
        assertTrue(mid.targetDpi < high.targetDpi)
        assertTrue(low.maxDimensionPx < mid.maxDimensionPx)
        assertTrue(mid.maxDimensionPx < high.maxDimensionPx)
    }

    @Test
    fun `slider value round trips`() {
        for (value in ImageQuality.MIN_SLIDER..ImageQuality.MAX_SLIDER) {
            assertEquals(value, ImageQuality.fromSlider(value).sliderValue)
        }
    }

    @Test
    fun `out of range values are clamped`() {
        assertEquals(ImageQuality.MIN_SLIDER, ImageQuality.fromSlider(-20).jpegQuality)
        assertEquals(ImageQuality.MAX_SLIDER, ImageQuality.fromSlider(500).jpegQuality)
    }
}
