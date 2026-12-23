package com.ni6hant.camera_to_pdf.core.ocr

import com.ni6hant.camera_to_pdf.processing.ocr.OcrBlock
import com.ni6hant.camera_to_pdf.processing.ocr.OcrResult
import com.ni6hant.camera_to_pdf.processing.ocr.RecognizedWord
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Combines the output of several script models into one page layout.
 *
 * Each bundled ML Kit model only knows its own script, so on a bilingual page
 * the Latin model misses Devanagari text and vice versa. This merger keeps the
 * most plausible word in every region of the page instead of picking a single
 * whole-page result: candidates are scored by script fit, confidence and
 * length, then overlapping duplicates from other models are dropped.
 *
 * It is heuristic, not a language classifier, but it reliably keeps words of
 * different scripts that sit side by side or on different lines.
 */
object OcrMerger {

    /** Intersection over the smaller box above which two words are duplicates. */
    private const val CONFLICT_RATIO = 0.6f

    /** Minimum score for a candidate to be considered at all. */
    private const val MIN_SCORE = 0.5f

    /** Fraction of letter characters that must belong to the model's script. */
    private const val MIN_SCRIPT_FIT = 0.5f

    private data class Candidate(val word: OcrWord, val score: Float)

    /**
     * Merges [results] (one per script model) into a single result whose
     * [OcrResult.layout] carries the combined, normalized word boxes.
     * Returns null when nothing plausible was recognized.
     */
    fun merge(results: List<OcrResult>, pageWidth: Int, pageHeight: Int): OcrResult? {
        if (results.isEmpty()) return null
        val width = pageWidth.coerceAtLeast(1)
        val height = pageHeight.coerceAtLeast(1)

        val words: List<OcrWord>
        if (results.size == 1) {
            // A single model is trusted as-is: only normalize and group.
            words = results.single().blocks
                .flatMap { it.words }
                .mapNotNull { word -> normalize(word, width, height) }
        } else {
            val candidates = results
                .flatMap { result -> result.blocks.flatMap { it.words } }
                .mapNotNull { word -> toCandidate(word, width, height) }
                .filter { it.score >= MIN_SCORE }

            val kept = mutableListOf<Candidate>()
            candidates
                .sortedWith(compareByDescending<Candidate> { it.score }.thenByDescending { it.word.text.length })
                .forEach { candidate ->
                    if (kept.none { conflicts(it.word, candidate.word) }) kept += candidate
                }
            words = kept.map { it.word }
        }

        if (words.isEmpty()) return null
        val layout = OcrLayout(groupLines(words))
        return OcrResult(
            text = layout.text,
            blocks = layout.lines.map { line -> line.toBlock(width, height) },
            layout = layout,
            pageWidth = width,
            pageHeight = height
        )
    }

    private fun normalize(word: RecognizedWord, width: Int, height: Int): OcrWord? {
        val text = word.text.trim()
        if (text.isEmpty()) return null

        val left = word.left.toFloat() / width
        val top = word.top.toFloat() / height
        val right = word.right.toFloat() / width
        val bottom = word.bottom.toFloat() / height
        if (right - left <= 0.002f || bottom - top <= 0.002f) return null
        if (right < -0.1f || left > 1.1f || bottom < -0.1f || top > 1.1f) return null

        return OcrWord(
            text = text,
            left = left.coerceIn(0f, 1f),
            top = top.coerceIn(0f, 1f),
            right = right.coerceIn(0f, 1f),
            bottom = bottom.coerceIn(0f, 1f),
            script = word.script,
            confidence = word.confidence
        )
    }

    private fun toCandidate(word: RecognizedWord, width: Int, height: Int): Candidate? {
        val normalized = normalize(word, width, height) ?: return null
        val letters = normalized.text.count { it.isLetter() }
        val matching = normalized.text.count { it.isLetter() && OcrResultScorer.matches(it, normalized.script) }
        if (letters > 0 && matching.toFloat() / letters < MIN_SCRIPT_FIT) return null
        return Candidate(normalized, score(normalized, matching, letters))
    }

    private fun score(word: OcrWord, matching: Int, letters: Int): Float {
        val fit = if (letters == 0) 0.6f else matching.toFloat() / letters
        val confidence = word.confidence ?: 0.5f
        val length = word.text.count { !it.isWhitespace() }.coerceAtMost(24)
        return fit * 3f + confidence + length * 0.02f
    }

    /** True when the smaller box is mostly covered by the other one. */
    private fun conflicts(a: OcrWord, b: OcrWord): Boolean {
        val overlapX = min(a.right, b.right) - max(a.left, b.left)
        val overlapY = min(a.bottom, b.bottom) - max(a.top, b.top)
        if (overlapX <= 0f || overlapY <= 0f) return false
        val intersection = overlapX * overlapY
        val smaller = min(area(a), area(b))
        return smaller > 0f && intersection / smaller >= CONFLICT_RATIO
    }

    private fun area(word: OcrWord): Float =
        (word.right - word.left) * (word.bottom - word.top)

    /** Groups words whose vertical centers are close into reading-order lines. */
    private fun groupLines(words: List<OcrWord>): List<OcrLine> {
        val groups = mutableListOf<MutableList<OcrWord>>()
        words.sortedWith(compareBy({ it.top }, { it.left })).forEach { word ->
            val centerY = (word.top + word.bottom) / 2f
            val group = groups.firstOrNull { candidate ->
                val groupCenter = candidate.sumOf { ((it.top + it.bottom) / 2.0) }.toFloat() / candidate.size
                val groupHeight = candidate.sumOf { ((it.bottom - it.top).toDouble()) }.toFloat() / candidate.size
                abs(groupCenter - centerY) <= groupHeight * 0.6f
            }
            if (group != null) group += word else groups += mutableListOf(word)
        }
        return groups
            .map { group -> OcrLine(group.sortedBy { it.left }) }
            .sortedWith(compareBy({ it.top }, { it.left }))
    }

    private fun OcrLine.toBlock(width: Int, height: Int): OcrBlock {
        val confidences = words.mapNotNull { it.confidence }
        return OcrBlock(
            text = text,
            left = (left * width).roundToInt(),
            top = (top * height).roundToInt(),
            right = (right * width).roundToInt(),
            bottom = (bottom * height).roundToInt(),
            confidence = if (confidences.isEmpty()) null else confidences.average().toFloat(),
            words = words.map { word ->
                RecognizedWord(
                    text = word.text,
                    left = (word.left * width).roundToInt(),
                    top = (word.top * height).roundToInt(),
                    right = (word.right * width).roundToInt(),
                    bottom = (word.bottom * height).roundToInt(),
                    confidence = word.confidence,
                    script = word.script
                )
            }
        )
    }
}
