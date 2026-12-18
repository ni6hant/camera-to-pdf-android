package com.cameratopdf.core.model

data class ExportSettings(
    val pageSize: PageSizeOption = PageSizeOption.FIT_IMAGE,
    val quality: QualityPreset = QualityPreset.BALANCED,
    val fileName: String = "scan.pdf",
    val marginPt: Float = DEFAULT_MARGIN_PT
) {
    companion object {
        const val DEFAULT_MARGIN_PT = 24f
    }
}
