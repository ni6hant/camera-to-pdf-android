package com.cameratopdf.processing.detection

import com.cameratopdf.core.model.Quad
import com.cameratopdf.core.model.Vec2
import com.cameratopdf.core.validation.CropGeometry
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Pure-Kotlin document quadrilateral detector.
 *
 * Pipeline: box blur -> Sobel gradient magnitude -> robust threshold ->
 * extreme-point corner extraction (min/max of x+y and x-y) -> validation and
 * edge-support confidence. Deliberately dependency-free and testable; the
 * [com.cameratopdf.processing.DocumentImageProcessor] interface keeps it
 * replaceable by a native detector if needed.
 */
object DocumentDetector {

    /** Input larger than this is downscaled by the caller; guard anyway. */
    private const val MAX_DIM = 1400

    fun detect(image: GrayImage): DetectionResult {
        if (image.width < 32 || image.height < 32) {
            return DetectionResult.none(image.width, image.height)
        }
        val blurred = boxBlur(image, radius = 2)
        val magnitude = sobelMagnitude(blurred)

        // Robust threshold: mean + 0.5 * std of the gradient magnitude.
        var sum = 0.0
        var sumSq = 0.0
        for (m in magnitude) {
            sum += m
            sumSq += m.toDouble() * m
        }
        val n = magnitude.size
        val mean = sum / n
        val std = sqrt(max(0.0, sumSq / n - mean * mean))
        val threshold = max(24.0, mean + 0.5 * std)

        var minX = Double.MAX_VALUE
        var minY = Double.MAX_VALUE
        var maxX = -Double.MAX_VALUE
        var maxY = -Double.MAX_VALUE
        var count = 0
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                if (magnitude[y * image.width + x] >= threshold) {
                    count++
                    if (x < minX) minX = x.toDouble()
                    if (x > maxX) maxX = x.toDouble()
                    if (y < minY) minY = y.toDouble()
                    if (y > maxY) maxY = y.toDouble()
                }
            }
        }
        if (count < (image.width + image.height) / 4) {
            return DetectionResult.none(image.width, image.height)
        }

        // Extreme-point corners, ignoring isolated outliers via percentile
        // trimming of the edge-point coordinates.
        val xs = ArrayList<Double>(count)
        val ys = ArrayList<Double>(count)
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                if (magnitude[y * image.width + x] >= threshold) {
                    xs += x.toDouble()
                    ys += y.toDouble()
                }
            }
        }
        xs.sort()
        ys.sort()
        val loX = percentile(xs, 0.02)
        val hiX = percentile(xs, 0.98)
        val loY = percentile(ys, 0.02)
        val hiY = percentile(ys, 0.98)

        var tl: Vec2? = null
        var br: Vec2? = null
        var tr: Vec2? = null
        var bl: Vec2? = null
        var minSum = Double.MAX_VALUE
        var maxSum = -Double.MAX_VALUE
        var minDiff = Double.MAX_VALUE
        var maxDiff = -Double.MAX_VALUE
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                if (magnitude[y * image.width + x] < threshold) continue
                if (x < loX || x > hiX || y < loY || y > hiY) continue
                val s = x + y.toDouble()
                val d = x - y.toDouble()
                if (s < minSum) { minSum = s; tl = Vec2(x.toFloat(), y.toFloat()) }
                if (s > maxSum) { maxSum = s; br = Vec2(x.toFloat(), y.toFloat()) }
                if (d > maxDiff) { maxDiff = d; tr = Vec2(x.toFloat(), y.toFloat()) }
                if (d < minDiff) { minDiff = d; bl = Vec2(x.toFloat(), y.toFloat()) }
            }
        }
        if (tl == null || tr == null || br == null || bl == null) {
            return DetectionResult.none(image.width, image.height)
        }

        val quad = CropGeometry.orderCorners(listOf(tl, tr, br, bl))
        val validation = CropGeometry.validate(
            quad,
            image.width,
            image.height,
            minAreaFraction = 0.10f,
            minSidePx = 24f
        )
        if (!validation.isValid) {
            return DetectionResult.none(image.width, image.height)
        }

        val confidence = edgeSupport(quad, magnitude, image.width, image.height, threshold) *
            contrastFactor(quad, image)
        return if (confidence < 0.25f) {
            DetectionResult.none(image.width, image.height)
        } else {
            DetectionResult(quad, confidence, image.width, image.height)
        }
    }

    /**
     * Documents usually differ in brightness from their background. A quad
     * whose inside and surrounding ring have nearly the same mean luminance is
     * likely a false positive (e.g. texture/noise), so it receives a low
     * factor.
     */
    private fun contrastFactor(quad: Quad, image: GrayImage): Float {
        val cx = quad.points.sumOf { it.x.toDouble() }.toFloat() / 4f
        val cy = quad.points.sumOf { it.y.toDouble() }.toFloat() / 4f
        val expanded = Quad(
            quad.topLeft.expandFrom(cx, cy, 1.25f),
            quad.topRight.expandFrom(cx, cy, 1.25f),
            quad.bottomRight.expandFrom(cx, cy, 1.25f),
            quad.bottomLeft.expandFrom(cx, cy, 1.25f)
        )
        var insideSum = 0.0
        var insideCount = 0
        var ringSum = 0.0
        var ringCount = 0
        val step = 3
        var y = 0
        while (y < image.height) {
            var x = 0
            while (x < image.width) {
                val v = image.valueAt(x, y).toDouble()
                if (pointInPolygon(quad.points, x.toFloat(), y.toFloat())) {
                    insideSum += v
                    insideCount++
                } else if (pointInPolygon(expanded.points, x.toFloat(), y.toFloat())) {
                    ringSum += v
                    ringCount++
                }
                x += step
            }
            y += step
        }
        if (insideCount == 0 || ringCount == 0) return 0.1f
        val contrast = kotlin.math.abs(insideSum / insideCount - ringSum / ringCount)
        return (contrast / 40.0).coerceIn(0.05, 1.0).toFloat()
    }

    private fun Vec2.expandFrom(cx: Float, cy: Float, factor: Float): Vec2 =
        Vec2(cx + (x - cx) * factor, cy + (y - cy) * factor)

    private fun pointInPolygon(points: List<Vec2>, px: Float, py: Float): Boolean {
        var inside = false
        var j = points.size - 1
        for (i in points.indices) {
            val xi = points[i].x
            val yi = points[i].y
            val xj = points[j].x
            val yj = points[j].y
            val intersects = ((yi > py) != (yj > py)) &&
                (px < (xj - xi) * (py - yi) / ((yj - yi).takeIf { it != 0f } ?: 1e-6f) + xi)
            if (intersects) inside = !inside
            j = i
        }
        return inside
    }

    /** Fraction of sampled quad-edge points that lie near a strong edge. */
    private fun edgeSupport(
        quad: Quad,
        magnitude: DoubleArray,
        width: Int,
        height: Int,
        threshold: Double
    ): Float {
        val pts = quad.points
        var hits = 0
        var total = 0
        for (i in 0 until 4) {
            val a = pts[i]
            val b = pts[(i + 1) % 4]
            val steps = max(2, a.distanceTo(b).toInt() / 4)
            for (s in 0..steps) {
                val t = s.toFloat() / steps
                val x = (a.x + (b.x - a.x) * t).toInt().coerceIn(0, width - 1)
                val y = (a.y + (b.y - a.y) * t).toInt().coerceIn(0, height - 1)
                var localMax = 0.0
                for (dy in -1..1) {
                    for (dx in -1..1) {
                        val nx = (x + dx).coerceIn(0, width - 1)
                        val ny = (y + dy).coerceIn(0, height - 1)
                        localMax = max(localMax, magnitude[ny * width + nx])
                    }
                }
                if (localMax >= threshold) hits++
                total++
            }
        }
        return if (total == 0) 0f else hits.toFloat() / total
    }

    private fun percentile(sorted: List<Double>, fraction: Double): Double {
        if (sorted.isEmpty()) return 0.0
        val idx = ((sorted.size - 1) * fraction).toInt().coerceIn(0, sorted.size - 1)
        return sorted[idx]
    }

    private fun boxBlur(image: GrayImage, radius: Int): GrayImage {
        val w = image.width
        val h = image.height
        val out = ByteArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                var sum = 0
                var count = 0
                for (dy in -radius..radius) {
                    val yy = (y + dy).coerceIn(0, h - 1)
                    for (dx in -radius..radius) {
                        val xx = (x + dx).coerceIn(0, w - 1)
                        sum += image.valueAt(xx, yy)
                        count++
                    }
                }
                out[y * w + x] = (sum / count).toByte()
            }
        }
        return GrayImage(w, h, out)
    }

    private fun sobelMagnitude(image: GrayImage): DoubleArray {
        val w = image.width
        val h = image.height
        val out = DoubleArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val x0 = (x - 1).coerceAtLeast(0)
                val x2 = (x + 1).coerceAtMost(w - 1)
                val y0 = (y - 1).coerceAtLeast(0)
                val y2 = (y + 1).coerceAtMost(h - 1)
                val p00 = image.valueAt(x0, y0)
                val p10 = image.valueAt(x, y0)
                val p20 = image.valueAt(x2, y0)
                val p01 = image.valueAt(x0, y)
                val p21 = image.valueAt(x2, y)
                val p02 = image.valueAt(x0, y2)
                val p12 = image.valueAt(x, y2)
                val p22 = image.valueAt(x2, y2)
                val gx = -p00 - 2 * p01 - p02 + p20 + 2 * p21 + p22
                val gy = -p00 - 2 * p10 - p20 + p02 + 2 * p12 + p22
                out[y * w + x] = sqrt((gx * gx + gy * gy).toDouble())
            }
        }
        return out
    }

    /** Debug helper: total edge energy, used by tests. */
    internal fun edgeEnergy(magnitude: DoubleArray): Double = magnitude.sumOf { abs(it) }
}
