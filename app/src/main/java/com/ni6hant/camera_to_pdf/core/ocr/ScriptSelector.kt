package com.ni6hant.camera_to_pdf.core.ocr

import java.util.Locale

/**
 * Maps device locales to OCR scripts so recognition follows the phone's
 * region/language without any download step (all models are bundled).
 */
object ScriptSelector {

    fun scriptsForLanguages(languages: List<String>): Set<OcrScript> {
        val result = linkedSetOf(OcrScript.LATIN)
        languages.forEach { tag ->
            when (tag.lowercase(Locale.ROOT).substringBefore('-').substringBefore('_')) {
                "hi", "mr", "ne", "sa", "kok", "mai", "bho", "gom" -> result += OcrScript.DEVANAGARI
                "zh" -> result += OcrScript.CHINESE
                "ja" -> result += OcrScript.JAPANESE
                "ko" -> result += OcrScript.KOREAN
            }
        }
        return result
    }

    fun scriptsForLocales(): Set<OcrScript> {
        val tags = android.os.LocaleList.getDefault().toLanguageTags().split(",")
        return scriptsForLanguages(tags)
    }
}
