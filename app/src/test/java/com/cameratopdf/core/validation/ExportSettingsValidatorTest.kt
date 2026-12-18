package com.cameratopdf.core.validation

import com.cameratopdf.core.model.ExportSettings
import com.cameratopdf.core.model.PageSizeOption
import com.cameratopdf.core.model.QualityPreset
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportSettingsValidatorTest {

    @Test
    fun `default settings are valid`() {
        assertTrue(ExportSettingsValidator.isValid(ExportSettings()))
    }

    @Test
    fun `all page sizes and qualities are valid`() {
        for (size in PageSizeOption.entries) {
            for (quality in QualityPreset.entries) {
                val settings = ExportSettings(pageSize = size, quality = quality, fileName = "scan.pdf")
                assertTrue("$size/$quality", ExportSettingsValidator.isValid(settings))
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
}
