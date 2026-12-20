package com.ni6hant.camera_to_pdf.core.validation

import com.ni6hant.camera_to_pdf.core.model.ExportSettings
import com.ni6hant.camera_to_pdf.core.model.ImageQuality
import com.ni6hant.camera_to_pdf.core.model.PageSizeOption

/** Cross-field validation for export settings. */
object ExportSettingsValidator {

    const val MIN_MARGIN_PT = 0f
    const val MAX_MARGIN_PT = 96f

    fun validate(settings: ExportSettings): List<String> {
        val errors = mutableListOf<String>()
        if (settings.pageSize !in PageSizeOption.entries) errors += "Unsupported page size."
        val quality = settings.quality
        if (quality.jpegQuality !in ImageQuality.MIN_SLIDER..ImageQuality.MAX_SLIDER) {
            errors += "Image quality is out of range."
        }
        if (quality.targetDpi !in 50..400) errors += "Render resolution is out of range."
        if (quality.maxDimensionPx !in 256..4096) errors += "Image dimension is out of range."
        if (settings.marginPt !in MIN_MARGIN_PT..MAX_MARGIN_PT) errors += "Margin is out of range."
        if (!FilenameValidator.isValid(settings.fileName)) errors += "The file name is invalid."
        return errors
    }

    fun isValid(settings: ExportSettings): Boolean = validate(settings).isEmpty()
}
