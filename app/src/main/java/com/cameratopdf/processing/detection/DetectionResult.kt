package com.cameratopdf.processing.detection

import com.cameratopdf.core.model.Quad
import com.cameratopdf.core.model.Vec2

/**
 * Result of automatic page-boundary detection.
 * [quad] is null when no plausible document was found.
 */
data class DetectionResult(
    val quad: Quad?,
    val confidence: Float,
    val sourceWidth: Int,
    val sourceHeight: Int
) {
    val detected: Boolean get() = quad != null && confidence > 0f

    companion object {
        fun none(width: Int, height: Int) = DetectionResult(null, 0f, width, height)
    }
}

/** Corner helper used by the detector's extreme-point search. */
internal data class CornerCandidate(val point: Vec2, val score: Double)
