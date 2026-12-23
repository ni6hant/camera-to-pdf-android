package com.ni6hant.camera_to_pdf.processing.pdf

import com.ni6hant.camera_to_pdf.core.ocr.OcrLayout
import com.ni6hant.camera_to_pdf.core.ocr.OcrLine
import com.ni6hant.camera_to_pdf.core.ocr.OcrScript
import com.ni6hant.camera_to_pdf.core.ocr.OcrWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfTextLayoutTest {

    private val spec = PdfPageLayout.PageSpec(
        pageWidthPt = 600f,
        pageHeightPt = 800f,
        imageLeftPt = 50f,
        imageTopPt = 100f,
        imageWidthPt = 500f,
        imageHeightPt = 600f
    )

    @Test
    fun mapsNormalizedWordBoxOntoImageRect() {
        val layout = OcrLayout(
            listOf(
                OcrLine(
                    listOf(
                        OcrWord("Hi", 0.1f, 0.2f, 0.3f, 0.4f, OcrScript.LATIN)
                    )
                )
            )
        )

        val run = PdfTextLayout.runs(layout, spec).single()

        assertEquals("Hi", run.text)
        assertEquals(100f, run.left, 0.001f)
        assertEquals(220f, run.top, 0.001f)
        assertEquals(200f, run.right, 0.001f)
        assertEquals(340f, run.bottom, 0.001f)
    }

    @Test
    fun dropsDegenerateRunsAndHandlesMissingLayout() {
        assertTrue(PdfTextLayout.runs(null, spec).isEmpty())
        val layout = OcrLayout(
            listOf(OcrLine(listOf(OcrWord("x", 0.5f, 0.5f, 0.5f, 0.6f, OcrScript.LATIN))))
        )
        assertTrue(PdfTextLayout.runs(layout, spec).isEmpty())
    }
}
