package com.ni6hant.camera_to_pdf.core.ocr

import com.ni6hant.camera_to_pdf.processing.ocr.OcrResult
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrResultScorerTest {

    private fun result(text: String) = OcrResult(text, emptyList())

    @Test
    fun `Devanagari text scores higher for Devanagari than Latin`() {
        val hindi = result("नमस्ते दुनिया यह एक परीक्षण है")
        assertTrue(
            OcrResultScorer.score(hindi, OcrScript.DEVANAGARI) >
                OcrResultScorer.score(hindi, OcrScript.LATIN)
        )
    }

    @Test
    fun `Latin text scores higher for Latin than Devanagari`() {
        val english = result("Hello world, this is a test document")
        assertTrue(
            OcrResultScorer.score(english, OcrScript.LATIN) >
                OcrResultScorer.score(english, OcrScript.DEVANAGARI)
        )
    }

    @Test
    fun `CJK text scores higher for its own script`() {
        val chinese = result("你好世界这是测试")
        assertTrue(
            OcrResultScorer.score(chinese, OcrScript.CHINESE) >
                OcrResultScorer.score(chinese, OcrScript.LATIN)
        )
        val korean = result("안녕하세요 세계")
        assertTrue(
            OcrResultScorer.score(korean, OcrScript.KOREAN) >
                OcrResultScorer.score(korean, OcrScript.CHINESE)
        )
    }

    @Test
    fun `blank text scores zero`() {
        for (script in OcrScript.entries) {
            assertTrue(OcrResultScorer.score(result("   "), script) == 0)
        }
    }

    @Test
    fun `garbage from the wrong model is penalized`() {
        val garbage = result("???????? 123")
        val valid = result("नमस्ते")
        assertTrue(
            OcrResultScorer.score(valid, OcrScript.DEVANAGARI) >
                OcrResultScorer.score(garbage, OcrScript.DEVANAGARI)
        )
    }
}
