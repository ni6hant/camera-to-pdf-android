package com.cameratopdf.core.validation

import com.cameratopdf.core.model.ExportSettings
import com.cameratopdf.core.model.PageSizeOption
import com.cameratopdf.core.model.QualityPreset

/** Cross-field validation for export settings. */
object ExportSettingsValidator {

    const val MIN_MARGIN_PT = 0f
    const val MAX_MARGIN_PT = 96f

    fun validate(settings: ExportSettings): List<String> {
        val errors = mutableListOf<String>()
        if (settings.pageSize !in PageSizeOption.entries) errors += "Unsupported page size."
        if (settings.quality !in QualityPreset.entries) errors += "Unsupported quality preset."
        if (settings.marginPt !in MIN_MARGIN_PT..MAX_MARGIN_PT) errors += "Margin is out of range."
        if (!FilenameValidator.isValid(settings.fileName)) errors += "The file name is invalid."
        return errors
    }

    fun isValid(settings: ExportSettings): Boolean = validate(settings).isEmpty()
}
