package com.ni6hant.camera_to_pdf.core.model

/** Paper sizing policy for PDF export. */
enum class PageSizeOption {
    /** Page matches the (rotated) image aspect ratio. */
    FIT_IMAGE,
    A4,
    LETTER;

    companion object {
        fun fromStorageKey(key: String): PageSizeOption =
            entries.firstOrNull { it.name == key } ?: FIT_IMAGE
    }
}
