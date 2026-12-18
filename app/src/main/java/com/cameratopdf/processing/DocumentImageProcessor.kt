package com.cameratopdf.processing

import android.graphics.Bitmap
import com.cameratopdf.core.model.EnhancementMode
import com.cameratopdf.core.model.Quad
import com.cameratopdf.processing.detection.DetectionResult

/**
 * Stable boundary between UI/domain code and the concrete image-processing
 * implementation. The current implementation is pure Kotlin + Android
 * graphics; it could be replaced by an OpenCV-backed adapter without touching
 * callers (see ARCHITECTURE.md ADR-002).
 */
interface DocumentImageProcessor {

    /** Detects the document quadrilateral on a bounded preview. */
    suspend fun detect(source: Bitmap): DetectionResult

    /** Warps [quad] (source pixel space) into a rectangle bounded by [maxOutputDim]. */
    suspend fun correctPerspective(source: Bitmap, quad: Quad, maxOutputDim: Int): Bitmap

    /** Applies an enhancement preset to a full-size page image. */
    suspend fun enhance(source: Bitmap, mode: EnhancementMode): Bitmap

    /** Fast, bounded preview for the review screen. */
    suspend fun preview(source: Bitmap, quad: Quad, mode: EnhancementMode, maxDimension: Int): Bitmap
}
