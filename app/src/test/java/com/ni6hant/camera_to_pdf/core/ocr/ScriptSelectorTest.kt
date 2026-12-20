package com.ni6hant.camera_to_pdf.core.ocr

import org.junit.Assert.assertEquals
import org.junit.Test

class ScriptSelectorTest {

    @Test
    fun `unknown locale defaults to Latin only`() {
        assertEquals(setOf(OcrScript.LATIN), ScriptSelector.scriptsForLanguages(listOf("en-US")))
        assertEquals(setOf(OcrScript.LATIN), ScriptSelector.scriptsForLanguages(emptyList()))
    }

    @Test
    fun `Hindi locale adds Devanagari and keeps Latin`() {
        assertEquals(
            setOf(OcrScript.LATIN, OcrScript.DEVANAGARI),
            ScriptSelector.scriptsForLanguages(listOf("hi-IN"))
        )
    }

    @Test
    fun `Marathi and Nepali also map to Devanagari`() {
        for (tag in listOf("mr-IN", "ne-NP", "sa-IN")) {
            assertEquals(
                "tag=$tag",
                setOf(OcrScript.LATIN, OcrScript.DEVANAGARI),
                ScriptSelector.scriptsForLanguages(listOf(tag))
            )
        }
    }

    @Test
    fun `CJK locales map to their scripts`() {
        assertEquals(setOf(OcrScript.LATIN, OcrScript.CHINESE), ScriptSelector.scriptsForLanguages(listOf("zh-CN")))
        assertEquals(setOf(OcrScript.LATIN, OcrScript.JAPANESE), ScriptSelector.scriptsForLanguages(listOf("ja-JP")))
        assertEquals(setOf(OcrScript.LATIN, OcrScript.KOREAN), ScriptSelector.scriptsForLanguages(listOf("ko-KR")))
    }

    @Test
    fun `multiple locales are unioned`() {
        assertEquals(
            setOf(OcrScript.LATIN, OcrScript.DEVANAGARI, OcrScript.JAPANESE),
            ScriptSelector.scriptsForLanguages(listOf("hi-IN", "ja-JP"))
        )
    }

    @Test
    fun `language tags with underscores and case are normalized`() {
        assertEquals(
            setOf(OcrScript.LATIN, OcrScript.DEVANAGARI),
            ScriptSelector.scriptsForLanguages(listOf("HI_in"))
        )
    }
}
