package com.ni6hant.camera_to_pdf.processing.detection

import com.ni6hant.camera_to_pdf.core.model.Quad
import com.ni6hant.camera_to_pdf.core.model.Vec2
import com.ni6hant.camera_to_pdf.core.validation.CropGeometry
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pure-Kotlin document quadrilateral detector.
 *
 * Two candidate strategies are generated and scored against each other:
 *
 * 1. **Paper region** - a page is usually the largest bright, low-saturation,
 *    connected region. Luminance percentiles crossed with saturation limits
 *    produce masks; the largest connected component of each mask yields an
 *    extreme-point quad.
 * 2. **Edge extremes** - extreme points of strong Sobel edges, kept as a
 *    fallback for dark pages or pages filling the frame.
 *
 * Candidates are ranked by edge support, inside/outside contrast, interior
 * brightness, interior neutrality (low saturation), area and component fill
 * ratio. The winning quad's corners are then snapped to nearby strong edges.
 *
 * Dependency-free and unit-testable; the
 * [com.ni6hant.camera_to_pdf.processing.DocumentImageProcessor] interface keeps it
 * replaceable by a native detector if needed.
 */
object DocumentDetector {

    private const val MIN_SIDE_PX = 24f
    private const val MIN_AREA_FRACTION = 0.08f
    private const val MIN_CONFIDENCE = 0.30f
    private const val MIN_FILL_RATIO = 0.45f

    private val BRIGHTNESS_PERCENTILES = listOf(0.60, 0.70, 0.80, 0.88, 0.93)
    private val SATURATION_LIMITS = listOf(32, 64)
    private val NEUTRAL_SATURATION_LIMITS = listOf(24, 40)

    fun detect(image: GrayImage): DetectionResult = detect(ScanImage.fromGray(image))

    fun detect(image: ScanImage): DetectionResult {
        if (image.width < 32 || image.height < 32) {
            return DetectionResult.none(image.width, image.height)
        }
        val (candidates, best) = analyze(image)
        val chosen = best ?: return DetectionResult.none(image.width, image.height)
        return if (chosen.score < MIN_CONFIDENCE) {
            DetectionResult.none(image.width, image.height)
        } else {
            DetectionResult(chosen.quad, chosen.score, image.width, image.height)
        }
    }

    internal data class CandidateInfo(val strategy: String, val quad: Quad, val score: Float)

    private fun analyze(image: ScanImage): Pair<List<CandidateInfo>, CandidateInfo?> {
        val blurred = boxBlur(image, radius = 2)
        val magnitude = sobelMagnitude(blurred)
        val edgeThreshold = robustThreshold(magnitude)
        val histogram = luminanceHistogram(blurred)

        val candidates = mutableListOf<CandidateInfo>()

        for (fraction in BRIGHTNESS_PERCENTILES) {
            val cutoff = percentileFromHistogram(histogram, fraction)
            for (satLimit in SATURATION_LIMITS) {
                val region = largestPaperRegion(blurred, cutoff, satLimit) ?: continue
                val quad = region.quad
                if (!isPlausible(quad, blurred)) continue
                val fill = region.count.toFloat() / max(1f, CropGeometry.polygonArea(quad.points))
                if (fill < MIN_FILL_RATIO) continue
                if (candidates.any { it.quad == quad }) continue
                candidates += CandidateInfo(
                    "region(p=$fraction,sat=$satLimit)",
                    quad,
                    score(quad, blurred, magnitude, edgeThreshold, fill)
                )
                // Refit the rough sides to strong straight edges, then rescore.
                refineCandidatesWithEdgeLines(quad, magnitude, blurred.width, blurred.height, edgeThreshold)
                    .forEachIndexed { index, refined ->
                        if (candidates.none { it.quad == refined }) {
                            candidates += CandidateInfo(
                                "region-refined$index(p=$fraction,sat=$satLimit)",
                                refined,
                                score(refined, blurred, magnitude, edgeThreshold, fill)
                            )
                        }
                    }
            }
        }

        // Neutral-only regions: shadowed paper can be darker than the
        // background, but it is still almost colorless.
        for (satLimit in NEUTRAL_SATURATION_LIMITS) {
            val region = largestPaperRegion(blurred, cutoff = 0, satLimit = satLimit) ?: continue
            val quad = region.quad
            if (!isPlausible(quad, blurred)) continue
            val fill = region.count.toFloat() / max(1f, CropGeometry.polygonArea(quad.points))
            if (fill < MIN_FILL_RATIO) continue
            if (candidates.any { it.quad == quad }) continue
            candidates += CandidateInfo(
                "neutral(sat=$satLimit)",
                quad,
                score(quad, blurred, magnitude, edgeThreshold, fill)
            )
        }

        edgeExtremeQuad(blurred, magnitude, edgeThreshold)?.let { quad ->
            if (isPlausible(quad, blurred)) {
                candidates += CandidateInfo(
                    "edge-extremes",
                    quad,
                    score(quad, blurred, magnitude, edgeThreshold, fillRatio = 1f)
                )
            }
        }

        var best: CandidateInfo? = null
        for (candidate in candidates) {
            if (best == null || candidate.score > best.score) best = candidate
        }
        val refined = best?.let { candidate ->
            val snapped = snapCorners(candidate.quad, magnitude, blurred.width, blurred.height)
            if (snapped != null && isPlausible(snapped, blurred)) {
                val score = score(snapped, blurred, magnitude, edgeThreshold, fillRatio = 1f)
                if (score >= candidate.score) CandidateInfo(candidate.strategy + "+snap", snapped, score)
                else candidate
            } else {
                candidate
            }
        }
        // Final polish: align each side to the actual paper boundary. This can
        // both grow (shadowed edges) and shrink (background included) a side.
        // The paper boundary is trusted over the heuristic score as long as
        // the score does not collapse.
        val polished = refined?.let { candidate ->
            val adjusted = snapSidesToPaper(candidate.quad, blurred) ?: return@let candidate
            if (!isPlausible(adjusted, blurred)) return@let candidate
            val score = score(adjusted, blurred, magnitude, edgeThreshold, fillRatio = 1f)
            if (score >= candidate.score * 0.75f) {
                CandidateInfo(candidate.strategy + "+paper", adjusted, score)
            } else {
                candidate
            }
        }
        return candidates to polished
    }

    /**
     * For each side, samples paper-likeness along outward/inward offsets and
     * shifts the side to the outer end of the paper run covering the page
     * interior. Paper-likeness is neutral saturation plus brightness relative
     * to the interior next to that side.
     *
     * Quads are clockwise (TL, TR, BR, BL) in screen coordinates, so the
     * outward normal of a side with direction (dx, dy) is (dy, -dx).
     */
    private fun snapSidesToPaper(quad: Quad, image: ScanImage): Quad? {
        val pts = quad.points
        val sides = listOf(0 to 1, 1 to 2, 2 to 3, 3 to 0)
        val lines = ArrayList<Line>(4)
        for ((i, j) in sides) {
            val p1 = pts[i]
            val p2 = pts[j]
            val length = p1.distanceTo(p2)
            if (length < 24f) return null
            val dx = (p2.x - p1.x) / length
            val dy = (p2.y - p1.y) / length
            val ox = dy // outward normal
            val oy = -dx
            val maxShift = (min(image.width, image.height) * 0.15f).toInt().coerceIn(12, 160)

            // Reference brightness just inside the side (opposite the outward
            // normal).
            var refSum = 0.0
            var refCount = 0
            var t = 0.2f
            while (t <= 0.8f) {
                val x = (p1.x + dx * length * t - ox * 10).toInt()
                val y = (p1.y + dy * length * t - oy * 10).toInt()
                if (x in 0 until image.width && y in 0 until image.height) {
                    refSum += image.luminanceAt(x, y)
                    refCount++
                }
                t += 0.02f
            }
            val reference = if (refCount == 0) 150.0 else refSum / refCount
            val minPaperLum = (reference * 0.45).coerceAtLeast(90.0)

            fun isPaper(x: Int, y: Int): Boolean {
                if (x !in 0 until image.width || y !in 0 until image.height) return false
                return image.luminanceAt(x, y) >= minPaperLum &&
                    image.saturationAt(x, y) <= 56
            }

            val boundaries = ArrayList<Int>()
            var positions = 0
            t = 0.2f
            while (t <= 0.8f) {
                positions++
                val bx = p1.x + dx * length * t
                val by = p1.y + dy * length * t

                fun paperAt(offset: Int): Boolean =
                    isPaper((bx + ox * offset).toInt(), (by + oy * offset).toInt())

                // Anchor in the page interior (negative offsets = inward).
                var anchor: Int? = null
                var o = -6
                while (o >= -maxShift) {
                    if (paperAt(o)) {
                        anchor = o
                        break
                    }
                    o--
                }
                if (anchor == null) {
                    o = -maxShift
                    while (o <= maxShift) {
                        if (paperAt(o)) {
                            anchor = o
                            break
                        }
                        o++
                    }
                }
                anchor?.let { startOffset ->
                    var outer = startOffset
                    var misses = 0
                    o = startOffset
                    while (o <= maxShift) {
                        if (paperAt(o)) {
                            outer = o
                            misses = 0
                        } else {
                            misses++
                            if (misses >= 3) break
                        }
                        o++
                    }
                    boundaries += outer
                }
                t += 0.02f
            }
            if (boundaries.isEmpty() || boundaries.size < positions * 0.6f) return null
            boundaries.sort()
            val shift = boundaries[boundaries.size / 2].toFloat()
            val px = (p1.x + p2.x) / 2f + ox * shift
            val py = (p1.y + p2.y) / 2f + oy * shift
            lines += Line(ox.toDouble(), oy.toDouble(), -(ox * px + oy * py).toDouble())
        }
        val tl = intersect(lines[3], lines[0]) ?: return null
        val tr = intersect(lines[0], lines[1]) ?: return null
        val br = intersect(lines[1], lines[2]) ?: return null
        val bl = intersect(lines[2], lines[3]) ?: return null
        return Quad(tl, tr, br, bl)
    }

    private fun isPlausible(quad: Quad, image: ScanImage): Boolean =
        CropGeometry.validate(
            quad,
            image.width,
            image.height,
            minAreaFraction = MIN_AREA_FRACTION,
            minSidePx = MIN_SIDE_PX
        ).isValid

    // ------------------------------------------------------------- scoring

    private fun score(
        quad: Quad,
        image: ScanImage,
        magnitude: DoubleArray,
        edgeThreshold: Double,
        fillRatio: Float
    ): Float {
        val areaFraction = CropGeometry.polygonArea(quad.points) /
            (image.width.toFloat() * image.height.toFloat())
        val edge = edgeSupport(quad, magnitude, image.width, image.height, edgeThreshold)
        val means = regionMeans(quad, image)
        val brightness = ((means.insideLum - 90f) / 130f).coerceIn(0f, 1f)
        val contrast = (abs(means.insideLum - means.outsideLum) / 70f).coerceIn(0f, 1f)
        val neutrality = 1f - (means.insideSat / 96f).coerceIn(0f, 1f)
        val uniformity = 1f - (means.insideStd / 80f).coerceIn(0f, 1f)
        val paper = means.paperFraction.coerceIn(0f, 1f)
        // At the true page boundary the ring outside is background (often
        // saturated), not more paper.
        val outsideNonPaper = (means.outsideSat / 96f).coerceIn(0f, 1f)
        // Pages are usually a large part of the frame but rarely exactly all
        // of it; this term stays neutral for either case if content agrees.
        val shape = 1f - (abs(areaFraction - 0.6f) / 0.6f).coerceIn(0f, 1f)
        val fill = fillRatio.coerceIn(0f, 1f)
        val base = (0.15f * edge +
            0.15f * contrast +
            0.12f * brightness +
            0.08f * neutrality +
            0.22f * paper +
            0.05f * uniformity +
            0.13f * outsideNonPaper +
            0.05f * shape +
            0.05f * fill).coerceIn(0f, 1f)
        // A page boundary always has edge evidence; this rejects flat regions
        // that happen to look paper-like.
        return base * (0.5f + 0.5f * edge)
    }

    private data class RegionMeans(
        val insideLum: Float,
        val outsideLum: Float,
        val insideSat: Float,
        val outsideSat: Float,
        val insideStd: Float,
        val paperFraction: Float
    )

    /** Content statistics inside the quad versus a 1.25x ring around it. */
    private fun regionMeans(quad: Quad, image: ScanImage): RegionMeans {
        val cx = quad.points.sumOf { it.x.toDouble() }.toFloat() / 4f
        val cy = quad.points.sumOf { it.y.toDouble() }.toFloat() / 4f
        val expanded = Quad(
            quad.topLeft.expandFrom(cx, cy, 1.25f),
            quad.topRight.expandFrom(cx, cy, 1.25f),
            quad.bottomRight.expandFrom(cx, cy, 1.25f),
            quad.bottomLeft.expandFrom(cx, cy, 1.25f)
        )
        var insideLum = 0.0
        var insideLumSq = 0.0
        var insideSat = 0.0
        var insideCount = 0
        var paperCount = 0
        var ringLum = 0.0
        var ringSat = 0.0
        var ringCount = 0
        val step = 3
        var y = 0
        while (y < image.height) {
            var x = 0
            while (x < image.width) {
                if (pointInPolygon(quad.points, x.toFloat(), y.toFloat())) {
                    val lum = image.luminanceAt(x, y)
                    val sat = image.saturationAt(x, y)
                    insideLum += lum
                    insideLumSq += lum.toDouble() * lum
                    insideSat += sat
                    insideCount++
                    // Paper-like: bright and nearly neutral.
                    if (lum >= 140 && sat <= 56) paperCount++
                } else if (pointInPolygon(expanded.points, x.toFloat(), y.toFloat())) {
                    ringLum += image.luminanceAt(x, y)
                    ringSat += image.saturationAt(x, y)
                    ringCount++
                }
                x += step
            }
            y += step
        }
        if (insideCount == 0 || ringCount == 0) {
            return RegionMeans(0f, 0f, 0f, 0f, 0f, 0f)
        }
        val mean = insideLum / insideCount
        val variance = (insideLumSq / insideCount - mean * mean).coerceAtLeast(0.0)
        return RegionMeans(
            insideLum = mean.toFloat(),
            outsideLum = (ringLum / ringCount).toFloat(),
            insideSat = (insideSat / insideCount).toFloat(),
            outsideSat = (ringSat / ringCount).toFloat(),
            insideStd = sqrt(variance).toFloat(),
            paperFraction = paperCount.toFloat() / insideCount
        )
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

    /**
     * Moves each corner to the strongest nearby gradient pixel (search window
     * proportional to the page size). Returns null if the result is not a
     * valid quad.
     */
    private fun snapCorners(quad: Quad, magnitude: DoubleArray, width: Int, height: Int): Quad? {
        val window = (min(width, height) / 40).coerceIn(4, 24)
        fun snap(point: Vec2): Vec2 {
            val cx = point.x.toInt()
            val cy = point.y.toInt()
            var bestX = cx
            var bestY = cy
            var best = -1.0
            for (y in (cy - window)..(cy + window)) {
                if (y !in 0 until height) continue
                for (x in (cx - window)..(cx + window)) {
                    if (x !in 0 until width) continue
                    val value = magnitude[y * width + x]
                    if (value > best) {
                        best = value
                        bestX = x
                        bestY = y
                    }
                }
            }
            return Vec2(bestX.toFloat(), bestY.toFloat())
        }
        val snapped = Quad(
            snap(quad.topLeft),
            snap(quad.topRight),
            snap(quad.bottomRight),
            snap(quad.bottomLeft)
        )
        return if (CropGeometry.validate(snapped, width, height).isValid) snapped else null
    }

    // ------------------------------------------- edge-line quad refinement

    private data class Line(val a: Double, val b: Double, val c: Double)

    private data class LineCandidate(val line: Line, val support: Float)

    /**
     * Refits each side of [quad] to strong straight edges within a band around
     * it, keeps several line candidates per side, and returns the best-scoring
     * quads formed by intersecting them.
     */
    private fun refineCandidatesWithEdgeLines(
        quad: Quad,
        magnitude: DoubleArray,
        width: Int,
        height: Int,
        threshold: Double
    ): List<Quad> {
        // The rough region quad usually sits inside the page (shadowed edges
        // are excluded by the brightness mask), so search around an expanded
        // version to make the true boundary reachable.
        val cx = quad.points.sumOf { it.x.toDouble() }.toFloat() / 4f
        val cy = quad.points.sumOf { it.y.toDouble() }.toFloat() / 4f
        val expanded = Quad(
            quad.topLeft.expandFrom(cx, cy, SEARCH_EXPANSION),
            quad.topRight.expandFrom(cx, cy, SEARCH_EXPANSION),
            quad.bottomRight.expandFrom(cx, cy, SEARCH_EXPANSION),
            quad.bottomLeft.expandFrom(cx, cy, SEARCH_EXPANSION)
        )
        val pts = expanded.points
        val sides = listOf(0 to 1, 1 to 2, 2 to 3, 3 to 0)
        val linesPerSide = ArrayList<List<LineCandidate>>(4)
        for ((i, j) in sides) {
            val lines = fitLinesNearSide(pts[i], pts[j], magnitude, width, height, threshold)
            if (lines.isEmpty()) return emptyList()
            linesPerSide += lines
        }

        data class Ranked(val quad: Quad, val rank: Float)

        val ranked = mutableListOf<Ranked>()
        for (top in linesPerSide[0]) {
            for (right in linesPerSide[1]) {
                for (bottom in linesPerSide[2]) {
                    for (left in linesPerSide[3]) {
                        val tl = intersect(left.line, top.line) ?: continue
                        val tr = intersect(top.line, right.line) ?: continue
                        val br = intersect(right.line, bottom.line) ?: continue
                        val bl = intersect(bottom.line, left.line) ?: continue
                        val candidate = Quad(tl, tr, br, bl)
                        if (!CropGeometry.validate(candidate, width, height, MIN_AREA_FRACTION, MIN_SIDE_PX).isValid) continue
                        val areaFraction = CropGeometry.polygonArea(candidate.points) / (width.toFloat() * height)
                        if (areaFraction > 0.98f) continue
                        val edge = edgeSupport(candidate, magnitude, width, height, threshold)
                        val support = (top.support + right.support + bottom.support + left.support) / 4f
                        ranked += Ranked(candidate, 0.6f * edge + 0.4f * support)
                    }
                }
            }
        }
        return ranked
            .sortedByDescending { it.rank }
            .map { it.quad }
            .distinct()
            .take(3)
    }

    private const val SEARCH_EXPANSION = 1.35f

    private fun intersect(first: Line, second: Line): Vec2? {
        val det = first.a * second.b - second.a * first.b
        if (abs(det) < 1e-9) return null
        val x = (first.b * second.c - second.b * first.c) / det
        val y = (first.c * second.a - second.c * first.a) / det
        return Vec2(x.toFloat(), y.toFloat())
    }

    /**
     * Mini-Hough over small angle/offset ranges around the rough side; returns
     * the strongest distinct lines with their support fraction.
     */
    private fun fitLinesNearSide(
        p1: Vec2,
        p2: Vec2,
        magnitude: DoubleArray,
        width: Int,
        height: Int,
        threshold: Double
    ): List<LineCandidate> {
        val length = p1.distanceTo(p2)
        if (length < 24f) return emptyList()
        val dx = (p2.x - p1.x) / length
        val dy = (p2.y - p1.y) / length
        val nx = -dy
        val ny = dx
        val midX = (p1.x + p2.x) / 2f
        val midY = (p1.y + p2.y) / 2f
        val band = (min(width, height) * 0.12f).toInt().coerceIn(20, 130)
        val angleSteps = 24 // 49 angle bins over +/- 12 degrees
        val angleRange = Math.toRadians(12.0)
        val sBins = 2 * band + 1
        val votes = Array(2 * angleSteps + 1) { IntArray(sBins) }

        val samples = length.toInt().coerceAtLeast(1)
        for (t in 0..samples) {
            val baseX = p1.x + dx * t
            val baseY = p1.y + dy * t
            for (offset in -band..band) {
                val x = (baseX + nx * offset).toInt()
                val y = (baseY + ny * offset).toInt()
                if (x !in 0 until width || y !in 0 until height) continue
                if (magnitude[y * width + x] < threshold) continue
                val vx = x - midX
                val vy = y - midY
                for (ai in -angleSteps..angleSteps) {
                    val theta = angleRange * ai / angleSteps
                    val cos = kotlin.math.cos(theta)
                    val sin = kotlin.math.sin(theta)
                    val rnx = nx * cos - ny * sin
                    val rny = nx * sin + ny * cos
                    val s = vx * rnx + vy * rny
                    val si = (s + band).toInt()
                    if (si in 0 until sBins) votes[ai + angleSteps][si]++
                }
            }
        }

        val minVotes = length * 0.15
        val results = mutableListOf<LineCandidate>()
        val used = Array(votes.size) { BooleanArray(sBins) }
        repeat(MAX_LINES_PER_SIDE) {
            var best = 0
            var bestAngle = -1
            var bestShift = -1
            for (ai in votes.indices) {
                for (si in 0 until sBins) {
                    if (used[ai][si]) continue
                    if (votes[ai][si] > best) {
                        best = votes[ai][si]
                        bestAngle = ai
                        bestShift = si
                    }
                }
            }
            if (bestAngle < 0 || best < minVotes) return@repeat
            for (ai in (bestAngle - 2)..(bestAngle + 2)) {
                if (ai !in votes.indices) continue
                for (si in (bestShift - 6)..(bestShift + 6)) {
                    if (si in 0 until sBins) used[ai][si] = true
                }
            }
            val theta = angleRange * (bestAngle - angleSteps) / angleSteps
            val cos = kotlin.math.cos(theta)
            val sin = kotlin.math.sin(theta)
            val rnx = nx * cos - ny * sin
            val rny = nx * sin + ny * cos
            val shift = (bestShift - band).toDouble()
            val px = midX + rnx * shift
            val py = midY + rny * shift
            results += LineCandidate(
                Line(rnx.toDouble(), rny.toDouble(), -(rnx * px + rny * py)),
                (best / length).coerceIn(0f, 1f)
            )
        }
        return results
    }

    private const val MAX_LINES_PER_SIDE = 5

    // ------------------------------------------------- strategy 1: regions

    private data class Region(val count: Int, val quad: Quad)

    /**
     * Largest 4-connected component of pixels that are at least [cutoff]
     * bright and at most [satLimit] saturated, reduced to a quad through its
     * extreme points.
     */
    private fun largestPaperRegion(image: ScanImage, cutoff: Int, satLimit: Int): Region? {
        val w = image.width
        val h = image.height
        val total = w * h
        val lum = image.luminance
        val sat = image.saturation
        val visited = BooleanArray(total)
        val queue = IntArray(total)

        fun eligible(index: Int): Boolean =
            (lum[index].toInt() and 0xFF) >= cutoff && (sat[index].toInt() and 0xFF) <= satLimit

        var bestCount = 0
        var bestQuad: Quad? = null
        var start = 0
        while (start < total) {
            if (visited[start] || !eligible(start)) {
                start++
                continue
            }
            var head = 0
            var tail = 0
            queue[tail++] = start
            visited[start] = true
            var count = 0
            var minSum = Double.MAX_VALUE
            var maxSum = -Double.MAX_VALUE
            var minDiff = Double.MAX_VALUE
            var maxDiff = -Double.MAX_VALUE
            var tl = Vec2(0f, 0f)
            var br = Vec2(0f, 0f)
            var tr = Vec2(0f, 0f)
            var bl = Vec2(0f, 0f)
            while (head < tail) {
                val index = queue[head++]
                val x = index % w
                val y = index / w
                count++
                val sum = x + y.toDouble()
                val diff = x - y.toDouble()
                if (sum < minSum) { minSum = sum; tl = Vec2(x.toFloat(), y.toFloat()) }
                if (sum > maxSum) { maxSum = sum; br = Vec2(x.toFloat(), y.toFloat()) }
                if (diff > maxDiff) { maxDiff = diff; tr = Vec2(x.toFloat(), y.toFloat()) }
                if (diff < minDiff) { minDiff = diff; bl = Vec2(x.toFloat(), y.toFloat()) }

                if (x > 0) {
                    val n = index - 1
                    if (!visited[n] && eligible(n)) { visited[n] = true; queue[tail++] = n }
                }
                if (x < w - 1) {
                    val n = index + 1
                    if (!visited[n] && eligible(n)) { visited[n] = true; queue[tail++] = n }
                }
                if (y > 0) {
                    val n = index - w
                    if (!visited[n] && eligible(n)) { visited[n] = true; queue[tail++] = n }
                }
                if (y < h - 1) {
                    val n = index + w
                    if (!visited[n] && eligible(n)) { visited[n] = true; queue[tail++] = n }
                }
            }
            if (count > bestCount) {
                bestCount = count
                bestQuad = CropGeometry.orderCorners(listOf(tl, tr, br, bl))
            }
        }
        val quad = bestQuad ?: return null
        return if (bestCount < total / 10) null else Region(bestCount, quad)
    }

    // -------------------------------------------------- strategy 2: edges

    private fun edgeExtremeQuad(
        image: ScanImage,
        magnitude: DoubleArray,
        threshold: Double
    ): Quad? {
        val w = image.width
        val h = image.height
        val xs = ArrayList<Double>()
        val ys = ArrayList<Double>()
        for (y in 0 until h) {
            for (x in 0 until w) {
                if (magnitude[y * w + x] >= threshold) {
                    xs += x.toDouble()
                    ys += y.toDouble()
                }
            }
        }
        if (xs.size < (w + h) / 4) return null
        xs.sort()
        ys.sort()
        val loX = percentile(xs, 0.02)
        val hiX = percentile(xs, 0.98)
        val loY = percentile(ys, 0.02)
        val hiY = percentile(ys, 0.98)

        var minSum = Double.MAX_VALUE
        var maxSum = -Double.MAX_VALUE
        var minDiff = Double.MAX_VALUE
        var maxDiff = -Double.MAX_VALUE
        var tl: Vec2? = null
        var br: Vec2? = null
        var tr: Vec2? = null
        var bl: Vec2? = null
        for (y in 0 until h) {
            for (x in 0 until w) {
                if (magnitude[y * w + x] < threshold) continue
                if (x < loX || x > hiX || y < loY || y > hiY) continue
                val s = x + y.toDouble()
                val d = x - y.toDouble()
                if (s < minSum) { minSum = s; tl = Vec2(x.toFloat(), y.toFloat()) }
                if (s > maxSum) { maxSum = s; br = Vec2(x.toFloat(), y.toFloat()) }
                if (d > maxDiff) { maxDiff = d; tr = Vec2(x.toFloat(), y.toFloat()) }
                if (d < minDiff) { minDiff = d; bl = Vec2(x.toFloat(), y.toFloat()) }
            }
        }
        if (tl == null || tr == null || br == null || bl == null) return null
        return CropGeometry.orderCorners(listOf(tl, tr, br, bl))
    }

    private fun percentile(sorted: List<Double>, fraction: Double): Double {
        if (sorted.isEmpty()) return 0.0
        val idx = ((sorted.size - 1) * fraction).toInt().coerceIn(0, sorted.size - 1)
        return sorted[idx]
    }

    // ------------------------------------------------------ basic helpers

    private fun luminanceHistogram(image: ScanImage): IntArray {
        val histogram = IntArray(256)
        for (v in image.luminance) histogram[v.toInt() and 0xFF]++
        return histogram
    }

    private fun percentileFromHistogram(histogram: IntArray, fraction: Double): Int {
        val total = histogram.sum()
        val target = (total * fraction).toInt()
        var cumulative = 0
        for (value in 0 until 256) {
            cumulative += histogram[value]
            if (cumulative >= target) return value
        }
        return 255
    }

    private fun robustThreshold(magnitude: DoubleArray): Double {
        var sum = 0.0
        var sumSq = 0.0
        for (m in magnitude) {
            sum += m
            sumSq += m * m
        }
        val n = magnitude.size
        val mean = sum / n
        val std = sqrt(max(0.0, sumSq / n - mean * mean))
        return max(24.0, mean + 0.5 * std)
    }

    private fun boxBlur(image: ScanImage, radius: Int): ScanImage {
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
                        sum += image.luminanceAt(xx, yy)
                        count++
                    }
                }
                out[y * w + x] = (sum / count).toByte()
            }
        }
        return ScanImage(w, h, out, image.saturation)
    }

    private fun sobelMagnitude(image: ScanImage): DoubleArray {
        val w = image.width
        val h = image.height
        val out = DoubleArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val x0 = (x - 1).coerceAtLeast(0)
                val x2 = (x + 1).coerceAtMost(w - 1)
                val y0 = (y - 1).coerceAtLeast(0)
                val y2 = (y + 1).coerceAtMost(h - 1)
                val p00 = image.luminanceAt(x0, y0)
                val p10 = image.luminanceAt(x, y0)
                val p20 = image.luminanceAt(x2, y0)
                val p01 = image.luminanceAt(x0, y)
                val p21 = image.luminanceAt(x2, y)
                val p02 = image.luminanceAt(x0, y2)
                val p12 = image.luminanceAt(x, y2)
                val p22 = image.luminanceAt(x2, y2)
                val gx = -p00 - 2 * p01 - p02 + p20 + 2 * p21 + p22
                val gy = -p00 - 2 * p10 - p20 + p02 + 2 * p12 + p22
                out[y * w + x] = sqrt((gx * gx + gy * gy).toDouble())
            }
        }
        return out
    }
}
