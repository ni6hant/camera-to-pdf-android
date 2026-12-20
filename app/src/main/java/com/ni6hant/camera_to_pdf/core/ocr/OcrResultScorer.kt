package com.ni6hant.camera_to_pdf.core.ocr

import com.ni6hant.camera_to_pdf.processing.ocr.OcrResult

/**
 * Scores a recognition result for a given script so the best of several model
 * outputs can be picked. Rewards characters belonging to the script and
 * penalizes foreign letter characters (garbage from the wrong model).
 */
object OcrResultScorer {

    fun score(result: OcrResult, script: OcrScript): Int {
        val text = result.text
        if (text.isBlank()) return 0
        val nonWhitespace = text.count { !it.isWhitespace() }
        val matching = text.count { matches(it, script) }
        val foreign = text.count { it.isLetter() && !matches(it, script) }
        return nonWhitespace + 2 * matching - foreign
    }

    fun matches(ch: Char, script: OcrScript): Boolean = when (script) {
        OcrScript.LATIN ->
            ch in 'A'..'Z' || ch in 'a'..'z' || ch.code in 0x00C0..0x024F
        OcrScript.DEVANAGARI -> ch.code in 0x0900..0x097F
        OcrScript.CHINESE -> ch.code in 0x4E00..0x9FFF || ch.code in 0x3400..0x4DBF
        OcrScript.JAPANESE ->
            ch.code in 0x3040..0x30FF || ch.code in 0x31F0..0x31FF || ch.code in 0x4E00..0x9FFF
        OcrScript.KOREAN ->
            ch.code in 0xAC00..0xD7AF || ch.code in 0x1100..0x11FF || ch.code in 0x3130..0x318F
    }
}
