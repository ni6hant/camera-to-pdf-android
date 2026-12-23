package com.ni6hant.camera_to_pdf.core.ocr

import com.ni6hant.camera_to_pdf.processing.ocr.OcrBlock
import com.ni6hant.camera_to_pdf.processing.ocr.OcrResult
import com.ni6hant.camera_to_pdf.processing.ocr.RecognizedWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrMergerTest {

    private fun word(
        text: String,
        script: OcrScript,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        confidence: Float? = 0.8f
    ) = RecognizedWord(text, left, top, right, bottom, confidence, script)

    private fun result(vararg words: RecognizedWord): OcrResult = OcrResult(
        text = words.joinToString(" ") { it.text },
        blocks = listOf(OcrBlock("", 0, 0, 0, 0, null, words.toList())),
        pageWidth = 1000,
        pageHeight = 1000
    )

    @Test
    fun keepsBothScriptsOnSeparateLines() {
        val latin = result(word("Hello world", OcrScript.LATIN, 100, 100, 400, 140, 0.9f))
        val devanagari = result(word("नमस्ते दुनिया", OcrScript.DEVANAGARI, 100, 200, 400, 240, 0.9f))

        val merged = OcrMerger.merge(listOf(latin, devanagari), 1000, 1000)

        assertEquals("Hello world\nनमस्ते दुनिया", merged?.text)
        assertEquals(2, merged?.layout?.lines?.size)
    }

    @Test
    fun keepsBothScriptsOnTheSameLine() {
        val latin = result(word("Hello", OcrScript.LATIN, 100, 100, 300, 140, 0.9f))
        val devanagari = result(word("नमस्ते", OcrScript.DEVANAGARI, 320, 100, 520, 140, 0.9f))

        val merged = OcrMerger.merge(listOf(latin, devanagari), 1000, 1000)

        assertEquals("Hello नमस्ते", merged?.text)
        assertEquals(1, merged?.layout?.lines?.size)
    }

    @Test
    fun dropsOverlappingDuplicateFromWeakerModel() {
        val latin = result(word("HINDI", OcrScript.LATIN, 100, 100, 400, 140, 0.2f))
        val devanagari = result(word("नमस्ते", OcrScript.DEVANAGARI, 100, 100, 400, 140, 0.95f))

        val merged = OcrMerger.merge(listOf(latin, devanagari), 1000, 1000)

        assertEquals("नमस्ते", merged?.text)
    }

    @Test
    fun ordersWordsLeftToRightPerLine() {
        val words = result(
            word("world", OcrScript.LATIN, 300, 100, 500, 140),
            word("Hello", OcrScript.LATIN, 100, 100, 250, 140)
        )

        val merged = OcrMerger.merge(listOf(words), 1000, 1000)

        assertEquals("Hello world", merged?.text)
    }

    @Test
    fun ignoresDegenerateBoxes() {
        val merged = OcrMerger.merge(
            listOf(result(word("x", OcrScript.LATIN, 10, 10, 10, 10))),
            1000,
            1000
        )
        assertNull(merged)
    }

    @Test
    fun joinsChineseWordsWithoutSpaces() {
        val merged = OcrMerger.merge(
            listOf(
                result(
                    word("你", OcrScript.CHINESE, 100, 100, 140, 140),
                    word("好", OcrScript.CHINESE, 150, 100, 190, 140)
                )
            ),
            1000,
            1000
        )
        assertEquals("你好", merged?.text)
    }

    @Test
    fun layoutIsNormalizedAndCarriesScripts() {
        val merged = OcrMerger.merge(
            listOf(
                result(word("Hello", OcrScript.LATIN, 100, 100, 300, 140)),
                result(word("नमस्ते", OcrScript.DEVANAGARI, 320, 100, 520, 140))
            ),
            1000,
            1000
        )
        val words = merged?.layout?.lines?.single()?.words.orEmpty()
        assertEquals(2, words.size)
        assertEquals(OcrScript.LATIN, words[0].script)
        assertEquals(OcrScript.DEVANAGARI, words[1].script)
        assertTrue(words.all { it.left in 0f..1f && it.right in 0f..1f })
    }
}
