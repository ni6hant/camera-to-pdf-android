package com.ni6hant.camera_to_pdf.core.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Base64

class OcrLayoutCodecTest {

    @Test
    fun roundTripKeepsEveryScriptAndBox() {
        val layout = OcrLayout(
            listOf(
                OcrLine(
                    listOf(
                        OcrWord("Hello", 0.1f, 0.2f, 0.3f, 0.25f, OcrScript.LATIN, 0.9f),
                        OcrWord("नमस्ते", 0.35f, 0.2f, 0.5f, 0.26f, OcrScript.DEVANAGARI, null)
                    )
                ),
                OcrLine(
                    listOf(OcrWord("你好", 0.1f, 0.4f, 0.2f, 0.45f, OcrScript.CHINESE, 0.7f))
                )
            )
        )
        val decoded = OcrLayoutCodec.decode(OcrLayoutCodec.encode(layout))
        assertEquals(layout, decoded)
    }

    @Test
    fun invalidInputDecodesToNull() {
        assertNull(OcrLayoutCodec.decode(null))
        assertNull(OcrLayoutCodec.decode(""))
        assertNull(OcrLayoutCodec.decode("not-base64"))
        assertNull(
            OcrLayoutCodec.decode(
                Base64.getEncoder().encodeToString(byteArrayOf(1, 2, 3))
            )
        )
    }
}
