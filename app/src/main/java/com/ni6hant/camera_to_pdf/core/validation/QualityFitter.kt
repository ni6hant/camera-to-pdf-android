package com.ni6hant.camera_to_pdf.core.validation

import com.ni6hant.camera_to_pdf.core.model.ImageQuality

/**
 * Finds the highest quality slider value whose measured output fits a target
 * size. The [measure] callback is supplied by the caller (in the app it runs
 * the real PDF encoder into a counting stream, so sizes are exact).
 */
object QualityFitter {

    suspend fun fit(
        targetBytes: Long,
        minQuality: Int = ImageQuality.MIN_SLIDER,
        maxQuality: Int = ImageQuality.MAX_SLIDER,
        maxIterations: Int = 6,
        measure: suspend (Int) -> Long
    ): Int {
        if (targetBytes <= 0L) return minQuality
        if (measure(minQuality) > targetBytes) return minQuality
        var low = minQuality
        var high = maxQuality
        var best = minQuality
        repeat(maxIterations) {
            if (low > high) return best
            val mid = (low + high) / 2
            val size = measure(mid)
            if (size <= targetBytes) {
                best = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return best
    }
}
