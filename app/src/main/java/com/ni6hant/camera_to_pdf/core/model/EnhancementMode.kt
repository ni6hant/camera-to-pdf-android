package com.ni6hant.camera_to_pdf.core.model

/** Enhancement presets available in the scan review screen. */
enum class EnhancementMode {
    ORIGINAL,
    GRAYSCALE,
    DOCUMENT;

    companion object {
        fun fromStorageKey(key: String): EnhancementMode =
            entries.firstOrNull { it.name == key } ?: ORIGINAL
    }
}
