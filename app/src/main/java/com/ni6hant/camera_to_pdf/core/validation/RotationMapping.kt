package com.ni6hant.camera_to_pdf.core.validation

import com.ni6hant.camera_to_pdf.core.model.Quad
import com.ni6hant.camera_to_pdf.core.model.Vec2
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Maps points between an image's original coordinate space and its
 * rotated (white-expanded) space. The math mirrors
 * [com.ni6hant.camera_to_pdf.processing.Bitmaps.rotate]: rotate around the center and
 * translate into the expanded bounding box.
 */
object RotationMapping {

    fun normalized(degrees: Float): Float = ((degrees % 360f) + 360f) % 360f

    fun rotatedSize(width: Int, height: Int, degrees: Float): Pair<Int, Int> {
        val n = normalized(degrees)
        if (n == 0f) return width to height
        val radians = Math.toRadians(n.toDouble())
        val cos = abs(cos(radians))
        val sin = abs(sin(radians))
        val w = (width * cos + height * sin).roundToInt().coerceAtLeast(1)
        val h = (width * sin + height * cos).roundToInt().coerceAtLeast(1)
        return w to h
    }

    /** Maps a point from the original image into the rotated image. */
    fun mapPoint(point: Vec2, width: Int, height: Int, degrees: Float): Vec2 {
        val n = normalized(degrees)
        if (n == 0f) return point
        val (newW, newH) = rotatedSize(width, height, n)
        val radians = Math.toRadians(n.toDouble())
        val cos = cos(radians).toFloat()
        val sin = sin(radians).toFloat()
        val tx = point.x - width / 2f
        val ty = point.y - height / 2f
        return Vec2(
            tx * cos - ty * sin + newW / 2f,
            tx * sin + ty * cos + newH / 2f
        )
    }

    /** Maps a point from the rotated image back into the original image. */
    fun inverseMapPoint(point: Vec2, width: Int, height: Int, degrees: Float): Vec2 {
        val n = normalized(degrees)
        if (n == 0f) return point
        val (newW, newH) = rotatedSize(width, height, n)
        val radians = Math.toRadians(n.toDouble())
        val cos = cos(radians).toFloat()
        val sin = sin(radians).toFloat()
        val tx = point.x - newW / 2f
        val ty = point.y - newH / 2f
        return Vec2(
            tx * cos + ty * sin + width / 2f,
            -tx * sin + ty * cos + height / 2f
        )
    }

    fun mapQuad(quad: Quad, width: Int, height: Int, degrees: Float): Quad = Quad(
        mapPoint(quad.topLeft, width, height, degrees),
        mapPoint(quad.topRight, width, height, degrees),
        mapPoint(quad.bottomRight, width, height, degrees),
        mapPoint(quad.bottomLeft, width, height, degrees)
    )

    fun inverseMapQuad(quad: Quad, width: Int, height: Int, degrees: Float): Quad = Quad(
        inverseMapPoint(quad.topLeft, width, height, degrees),
        inverseMapPoint(quad.topRight, width, height, degrees),
        inverseMapPoint(quad.bottomRight, width, height, degrees),
        inverseMapPoint(quad.bottomLeft, width, height, degrees)
    )

    /** Re-expresses a quad when the page rotation changes from [fromDeg] to [toDeg]. */
    fun remapQuad(quad: Quad, width: Int, height: Int, fromDeg: Float, toDeg: Float): Quad {
        if (normalized(fromDeg) == normalized(toDeg)) return quad
        val inSource = inverseMapQuad(quad, width, height, fromDeg)
        return mapQuad(inSource, width, height, toDeg)
    }
}
