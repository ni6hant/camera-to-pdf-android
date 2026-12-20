package com.ni6hant.camera_to_pdf.core.validation

import com.ni6hant.camera_to_pdf.core.model.ImageQuality
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QualityFitterTest {

    @Test
    fun `finds the highest quality that fits the target`() = runBlocking {
        // Synthetic monotonic size curve: size = q^2 * 1000 bytes.
        val measure: suspend (Int) -> Long = { q -> q.toLong() * q * 1000L }
        val target = 500_000L
        val best = QualityFitter.fit(targetBytes = target, maxIterations = 8, measure = measure)
        assertTrue("best=$best size=${measure(best)}", measure(best) <= target)
        if (best < ImageQuality.MAX_SLIDER) {
            assertTrue("next quality should exceed target", measure(best + 1) > target)
        }
    }

    @Test
    fun `target smaller than minimum output returns minimum quality`() = runBlocking {
        val best = QualityFitter.fit(targetBytes = 1L, measure = { 1000L })
        assertEquals(ImageQuality.MIN_SLIDER, best)
    }

    @Test
    fun `huge target returns the maximum quality`() = runBlocking {
        val measure: suspend (Int) -> Long = { q -> q.toLong() * 10L }
        val best = QualityFitter.fit(
            targetBytes = Long.MAX_VALUE / 4,
            maxIterations = 8,
            measure = measure
        )
        assertEquals(ImageQuality.MAX_SLIDER, best)
    }
}
