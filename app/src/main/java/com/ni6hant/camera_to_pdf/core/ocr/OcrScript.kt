package com.ni6hant.camera_to_pdf.core.ocr

/**
 * Scripts supported by the bundled on-device OCR models. ML Kit recognizes
 * scripts rather than languages; one model may cover several languages.
 */
enum class OcrScript(val displayName: String, val languageHint: String) {
    LATIN("Latin", "English and other Latin-script languages"),
    DEVANAGARI("Devanagari", "Hindi, Marathi, Nepali"),
    CHINESE("Chinese", "Simplified and Traditional Chinese"),
    JAPANESE("Japanese", "Japanese"),
    KOREAN("Korean", "Korean")
}
