package com.cameratopdf.core.model

/**
 * Compression presets. [maxDimensionPx] bounds the long edge of the image
 * written into the PDF, [jpegQuality] controls the intermediate JPEG
 * compression, and [targetDpi] sets the rendering resolution relative to the
 * PDF page size.
 */
enum class QualityPreset(
    val maxDimensionPx: Int,
    val jpegQuality: Int,
    val targetDpi: Int
) {
    SMALLER(1240, 55, 110),
    BALANCED(1654, 70, 150),
    HIGHER(2480, 85, 220);

    companion object {
        fun fromStorageKey(key: String): QualityPreset =
            entries.firstOrNull { it.name == key } ?: BALANCED
    }
}
