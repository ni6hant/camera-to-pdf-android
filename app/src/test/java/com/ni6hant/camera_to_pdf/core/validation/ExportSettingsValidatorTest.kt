package com.ni6hant.camera_to_pdf.core.validation

import com.ni6hant.camera_to_pdf.core.model.ExportSettings
import com.ni6hant.camera_to_pdf.core.model.ImageQuality
import com.ni6hant.camera_to_pdf.core.model.PageSizeOption
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportSettingsValidatorTest {

    @Test
    fun `default settings are valid`() {
        assertTrue(ExportSettingsValidator.isValid(ExportSettings()))
    }

    @Test
    fun `all page sizes and quality levels are valid`() {
        for (size in PageSizeOption.entries) {
            for (slider in ImageQuality.MIN_SLIDER..ImageQuality.MAX_SLIDER step 10) {
                val settings = ExportSettings(
                    pageSize = size,
                    quality = ImageQuality.fromSlider(slider),
                    fileName = "scan.pdf"
                )
                assertTrue("$size/$slider", ExportSettingsValidator.isValid(settings))
            }
        }
    }

    @Test
    fun `invalid filename is reported`() {
        val errors = ExportSettingsValidator.validate(ExportSettings(fileName = "bad/name"))
        assertTrue(errors.isNotEmpty())
        assertFalse(ExportSettingsValidator.isValid(ExportSettings(fileName = "")))
    }

    @Test
    fun `margin outside range is reported`() {
        assertFalse(ExportSettingsValidator.isValid(ExportSettings(marginPt = -1f)))
        assertFalse(ExportSettingsValidator.isValid(ExportSettings(marginPt = 500f)))
        assertTrue(ExportSettingsValidator.isValid(ExportSettings(marginPt = 0f)))
    }

    @Test
    fun `out of range quality is reported`() {
        val bad = ExportSettings(quality = ImageQuality(jpegQuality = 5, targetDpi = 150, maxDimensionPx = 1654))
        assertFalse(ExportSettingsValidator.isValid(bad))
        val badDpi = ExportSettings(quality = ImageQuality(jpegQuality = 70, targetDpi = 10, maxDimensionPx = 1654))
        assertFalse(ExportSettingsValidator.isValid(badDpi))
    }
}
