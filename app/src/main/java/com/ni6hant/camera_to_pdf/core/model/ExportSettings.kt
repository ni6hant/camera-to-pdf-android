package com.ni6hant.camera_to_pdf.core.model

data class ExportSettings(
    val pageSize: PageSizeOption = PageSizeOption.FIT_IMAGE,
    val quality: ImageQuality = ImageQuality.BALANCED,
    val fileName: String = "scan.pdf",
    val marginPt: Float = DEFAULT_MARGIN_PT
) {
    companion object {
        const val DEFAULT_MARGIN_PT = 24f
    }
}
