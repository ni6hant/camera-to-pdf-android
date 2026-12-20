package com.ni6hant.camera_to_pdf.core.validation

import com.ni6hant.camera_to_pdf.core.model.Quad
import com.ni6hant.camera_to_pdf.core.model.Vec2
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class CropIssue {
    POINT_OUT_OF_BOUNDS,
    NON_FINITE_POINT,
    SELF_INTERSECTING,
    NON_CONVEX,
    AREA_TOO_SMALL,
    SIDE_TOO_SHORT,
    DEGENERATE
}

sealed interface CropValidation {
    data object Valid : CropValidation
    data class Invalid(val issues: List<CropIssue>) : CropValidation

    val isValid: Boolean
        get() = this is Valid
}

/**
 * Validation and normalization for the manual/automatic crop quadrilateral.
 * All functions are pure and framework-free so they are unit-testable.
 */
object CropGeometry {

    const val MIN_AREA_FRACTION = 0.02f
    const val MIN_SIDE_PX = 16f

    fun validate(
        quad: Quad,
        imageWidth: Int,
        imageHeight: Int,
        minAreaFraction: Float = MIN_AREA_FRACTION,
        minSidePx: Float = MIN_SIDE_PX
    ): CropValidation {
        val issues = mutableListOf<CropIssue>()
        val pts = quad.points
        if (pts.any { !it.isFinite() }) {
            return CropValidation.Invalid(listOf(CropIssue.NON_FINITE_POINT))
        }
        val w = imageWidth.toFloat()
        val h = imageHeight.toFloat()
        if (pts.any { it.x < 0f || it.y < 0f || it.x > w || it.y > h }) {
            issues += CropIssue.POINT_OUT_OF_BOUNDS
        }
        if (imageWidth <= 0 || imageHeight <= 0) {
            return CropValidation.Invalid(listOf(CropIssue.DEGENERATE))
        }
        val area = polygonArea(pts)
        if (area < minAreaFraction * w * h) issues += CropIssue.AREA_TOO_SMALL
        if (area <= 1f) issues += CropIssue.DEGENERATE
        if (hasSelfIntersection(pts)) issues += CropIssue.SELF_INTERSECTING
        if (!isConvex(pts)) issues += CropIssue.NON_CONVEX
        val sides = pts.indices.map { i -> pts[i].distanceTo(pts[(i + 1) % pts.size]) }
        if (sides.any { it < minSidePx }) issues += CropIssue.SIDE_TOO_SHORT
        return if (issues.isEmpty()) CropValidation.Valid else CropValidation.Invalid(issues.distinct())
    }

    /** Shoelace area of a polygon, always non-negative. */
    fun polygonArea(points: List<Vec2>): Float {
        if (points.size < 3) return 0f
        var sum = 0.0
        for (i in points.indices) {
            val a = points[i]
            val b = points[(i + 1) % points.size]
            sum += a.x.toDouble() * b.y - b.x.toDouble() * a.y
        }
        return (abs(sum) / 2.0).toFloat()
    }

    fun hasSelfIntersection(points: List<Vec2>): Boolean {
        val n = points.size
        if (n < 4) return false
        for (i in 0 until n) {
            val a1 = points[i]
            val a2 = points[(i + 1) % n]
            for (j in i + 1 until n) {
                // Skip adjacent edges (they share an endpoint).
                if (j == i || (j + 1) % n == i || j == (i + 1) % n) continue
                val b1 = points[j]
                val b2 = points[(j + 1) % n]
                if (segmentsProperlyIntersect(a1, a2, b1, b2)) return true
            }
        }
        return false
    }

    /** True when all cross products have the same sign (strictly convex). */
    fun isConvex(points: List<Vec2>): Boolean {
        val n = points.size
        if (n < 3) return false
        var sign = 0
        for (i in 0 until n) {
            val a = points[i]
            val b = points[(i + 1) % n]
            val c = points[(i + 2) % n]
            val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            if (abs(cross) < 1e-3f) continue // collinear edge is tolerated
            val s = if (cross > 0) 1 else -1
            if (sign == 0) sign = s else if (s != sign) return false
        }
        return sign != 0
    }

    /**
     * Orders arbitrary points clockwise starting from top-left, used on raw
     * detector output. Returns a [Quad] covering all four input points.
     */
    fun orderCorners(points: List<Vec2>): Quad {
        require(points.size == 4) { "orderCorners expects exactly 4 points" }
        val cx = points.sumOf { it.x.toDouble() }.toFloat() / 4f
        val cy = points.sumOf { it.y.toDouble() }.toFloat() / 4f
        // Angle in screen coordinates (y grows down); sorting ascending gives
        // clockwise order starting near the top-left in the range [-pi, pi].
        val sorted = points.sortedBy { p -> kotlin.math.atan2(p.y - cy, p.x - cx) }
        val startIndex = sorted.indices.minByOrNull { i -> sorted[i].x + sorted[i].y } ?: 0
        val rotated = List(4) { sorted[(startIndex + it) % 4] }
        return Quad(rotated[0], rotated[1], rotated[2], rotated[3])
    }

    fun clampToBounds(quad: Quad, width: Int, height: Int): Quad {
        fun clamp(p: Vec2) = Vec2(
            p.x.coerceIn(0f, width.toFloat()),
            p.y.coerceIn(0f, height.toFloat())
        )
        return Quad(
            clamp(quad.topLeft),
            clamp(quad.topRight),
            clamp(quad.bottomRight),
            clamp(quad.bottomLeft)
        )
    }

    /**
     * Output size for a perspective-corrected page: the mean of opposite side
     * lengths, at least 1px, capped by [maxDimension].
     */
    fun rectifiedSize(quad: Quad, maxDimension: Int): Pair<Int, Int> {
        val tl = quad.topLeft
        val tr = quad.topRight
        val br = quad.bottomRight
        val bl = quad.bottomLeft
        val width = max(1f, (tl.distanceTo(tr) + bl.distanceTo(br)) / 2f)
        val height = max(1f, (tl.distanceTo(bl) + tr.distanceTo(br)) / 2f)
        var w = width
        var h = height
        val longest = max(w, h)
        if (longest > maxDimension) {
            val scale = maxDimension / longest
            w *= scale
            h *= scale
        }
        return Pair(max(1, w.toInt()), max(1, h.toInt()))
    }

    fun scaleQuad(quad: Quad, scaleX: Float, scaleY: Float): Quad = Quad(
        Vec2(quad.topLeft.x * scaleX, quad.topLeft.y * scaleY),
        Vec2(quad.topRight.x * scaleX, quad.topRight.y * scaleY),
        Vec2(quad.bottomRight.x * scaleX, quad.bottomRight.y * scaleY),
        Vec2(quad.bottomLeft.x * scaleX, quad.bottomLeft.y * scaleY)
    )

    private fun segmentsProperlyIntersect(p1: Vec2, p2: Vec2, q1: Vec2, q2: Vec2): Boolean {
        fun orientation(a: Vec2, b: Vec2, c: Vec2): Float =
            (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x)
        val o1 = orientation(p1, p2, q1)
        val o2 = orientation(p1, p2, q2)
        val o3 = orientation(q1, q2, p1)
        val o4 = orientation(q1, q2, p2)
        return (o1 > 1e-4f && o2 < -1e-4f || o1 < -1e-4f && o2 > 1e-4f) &&
            (o3 > 1e-4f && o4 < -1e-4f || o3 < -1e-4f && o4 > 1e-4f)
    }
}
