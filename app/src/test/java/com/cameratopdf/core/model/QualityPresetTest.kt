package com.cameratopdf.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QualityPresetTest {

    @Test
    fun `presets increase resolution, dpi and jpeg quality monotonically`() {
        val smaller = QualityPreset.SMALLER
        val balanced = QualityPreset.BALANCED
        val higher = QualityPreset.HIGHER
        assertTrue(smaller.maxDimensionPx < balanced.maxDimensionPx)
        assertTrue(balanced.maxDimensionPx < higher.maxDimensionPx)
        assertTrue(smaller.targetDpi < balanced.targetDpi)
        assertTrue(balanced.targetDpi < higher.targetDpi)
        assertTrue(smaller.jpegQuality < balanced.jpegQuality)
        assertTrue(balanced.jpegQuality < higher.jpegQuality)
    }

    @Test
    fun `storage keys round trip`() {
        QualityPreset.entries.forEach { preset ->
            assertEquals(preset, QualityPreset.fromStorageKey(preset.name))
        }
        assertEquals(QualityPreset.BALANCED, QualityPreset.fromStorageKey("unknown"))
    }
}
