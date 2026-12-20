package com.ni6hant.camera_to_pdf.core.validation

import com.ni6hant.camera_to_pdf.core.model.Quad
import com.ni6hant.camera_to_pdf.core.model.Vec2
import java.util.Locale

/**
 * Serializes crop quads in normalized 0..1 coordinates so they survive source
 * re-decoding at different resolutions.
 */
object QuadCodec {

    fun encodeNormalized(quad: Quad, width: Int, height: Int): String {
        require(width > 0 && height > 0)
        val w = width.toFloat()
        val h = height.toFloat()
        return quad.points.joinToString(";") { p ->
            String.format(Locale.US, "%.5f,%.5f", (p.x / w).coerceIn(0f, 1f), (p.y / h).coerceIn(0f, 1f))
        }
    }

    fun decodeNormalized(value: String): Quad? {
        val points = value.split(";").mapNotNull { part ->
            val xy = part.split(",")
            if (xy.size != 2) return@mapNotNull null
            val x = xy[0].trim().toFloatOrNull() ?: return@mapNotNull null
            val y = xy[1].trim().toFloatOrNull() ?: return@mapNotNull null
            Vec2(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
        }
        return if (points.size == 4) Quad(points[0], points[1], points[2], points[3]) else null
    }

    fun toPixels(normalized: Quad, width: Int, height: Int): Quad {
        val w = width.toFloat()
        val h = height.toFloat()
        return Quad(
            Vec2(normalized.topLeft.x * w, normalized.topLeft.y * h),
            Vec2(normalized.topRight.x * w, normalized.topRight.y * h),
            Vec2(normalized.bottomRight.x * w, normalized.bottomRight.y * h),
            Vec2(normalized.bottomLeft.x * w, normalized.bottomLeft.y * h)
        )
    }

    fun fullPage(): Quad = Quad(Vec2(0f, 0f), Vec2(1f, 0f), Vec2(1f, 1f), Vec2(0f, 1f))
}
