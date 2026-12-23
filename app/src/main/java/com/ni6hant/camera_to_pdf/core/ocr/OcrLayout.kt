package com.ni6hant.camera_to_pdf.core.ocr

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.Base64

/**
 * A recognized word with its bounding box normalized to 0..1 of the page
 * image. Normalized coordinates survive image rescaling, so the layout can be
 * drawn onto the PDF text layer regardless of the export resolution.
 */
data class OcrWord(
    val text: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val script: OcrScript,
    val confidence: Float? = null
)

/** A line of recognized words, ordered left to right. */
data class OcrLine(val words: List<OcrWord>) {

    init {
        require(words.isNotEmpty()) { "A line needs at least one word" }
    }

    val text: String get() = joinWords(words)
    val left: Float get() = words.minOf { it.left }
    val top: Float get() = words.minOf { it.top }
    val right: Float get() = words.maxOf { it.right }
    val bottom: Float get() = words.maxOf { it.bottom }
}

/** All recognized lines of one page, in reading order. */
data class OcrLayout(val lines: List<OcrLine>) {

    val text: String get() = lines.joinToString("\n") { it.text }
    val wordCount: Int get() = lines.sumOf { it.words.size }
}

/** Scripts written without spaces between words. */
private val NO_SPACE_SCRIPTS = setOf(OcrScript.CHINESE, OcrScript.JAPANESE)

/**
 * Joins words of one line with spaces, except next to Chinese/Japanese text
 * where ML Kit often emits one element per character and a space would break
 * search ("你 好" instead of "你好").
 */
private fun joinWords(words: List<OcrWord>): String {
    val builder = StringBuilder()
    words.forEachIndexed { index, word ->
        if (index > 0) {
            val previous = words[index - 1]
            val noSpace = previous.script in NO_SPACE_SCRIPTS || word.script in NO_SPACE_SCRIPTS
            if (!noSpace) builder.append(' ')
        }
        builder.append(word.text)
    }
    return builder.toString()
}

/**
 * Compact, dependency-free serialization for [OcrLayout] (stored in the
 * `pages.ocrLayout` column). The payload is a versioned binary record encoded
 * as Base64, so it round-trips text in every script exactly.
 */
object OcrLayoutCodec {

    private const val VERSION = 1
    private const val MAX_LINES = 20_000
    private const val MAX_WORDS_PER_LINE = 2_000

    fun encode(layout: OcrLayout): String {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(VERSION)
            out.writeInt(layout.lines.size)
            layout.lines.forEach { line ->
                out.writeInt(line.words.size)
                line.words.forEach { word ->
                    out.writeUTF(word.text)
                    out.writeFloat(word.left)
                    out.writeFloat(word.top)
                    out.writeFloat(word.right)
                    out.writeFloat(word.bottom)
                    out.writeInt(word.script.ordinal)
                    val confidence = word.confidence
                    out.writeBoolean(confidence != null)
                    if (confidence != null) out.writeFloat(confidence)
                }
            }
        }
        return Base64.getEncoder().encodeToString(bytes.toByteArray())
    }

    fun decode(encoded: String?): OcrLayout? {
        if (encoded.isNullOrBlank()) return null
        return runCatching {
            DataInputStream(ByteArrayInputStream(Base64.getDecoder().decode(encoded))).use { input ->
                require(input.readInt() == VERSION) { "Unknown OCR layout version" }
                val lineCount = input.readInt()
                require(lineCount in 0..MAX_LINES) { "Bad line count" }
                val lines = buildList {
                    repeat(lineCount) {
                        val wordCount = input.readInt()
                        require(wordCount in 1..MAX_WORDS_PER_LINE) { "Bad word count" }
                        val words = buildList {
                            repeat(wordCount) {
                                val text = input.readUTF()
                                val left = input.readFloat()
                                val top = input.readFloat()
                                val right = input.readFloat()
                                val bottom = input.readFloat()
                                val script = OcrScript.entries[input.readInt()]
                                val confidence = if (input.readBoolean()) input.readFloat() else null
                                if (text.isNotBlank() && right > left && bottom > top) {
                                    add(
                                        OcrWord(
                                            text = text,
                                            left = left.coerceIn(0f, 1f),
                                            top = top.coerceIn(0f, 1f),
                                            right = right.coerceIn(0f, 1f),
                                            bottom = bottom.coerceIn(0f, 1f),
                                            script = script,
                                            confidence = confidence
                                        )
                                    )
                                }
                            }
                        }
                        if (words.isNotEmpty()) add(OcrLine(words))
                    }
                }
                OcrLayout(lines)
            }
        }.getOrNull()
    }
}
