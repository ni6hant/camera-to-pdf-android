package com.ni6hant.camera_to_pdf.processing.perspective

import com.ni6hant.camera_to_pdf.core.model.Quad
import com.ni6hant.camera_to_pdf.core.model.Vec2
import kotlin.math.floor
import kotlin.math.max

/**
 * Perspective correction implemented in pure Kotlin: computes the inverse
 * homography from the output rectangle to the source quadrilateral and
 * samples the source bilinearly.
 */
object PerspectiveWarper {

    fun warp(source: ArgbImage, quad: Quad, outWidth: Int, outHeight: Int): ArgbImage {
        require(outWidth > 0 && outHeight > 0) { "Output dimensions must be positive" }
        val dst = Quad(
            Vec2(0f, 0f),
            Vec2(outWidth.toFloat(), 0f),
            Vec2(outWidth.toFloat(), outHeight.toFloat()),
            Vec2(0f, outHeight.toFloat())
        )
        val forward = Homography.fromQuadToQuad(dst, quad)
            ?: return fallbackCopy(source, outWidth, outHeight)
        val inverse = forward.invert() ?: return fallbackCopy(source, outWidth, outHeight)
        // `forward` maps destination -> source; sample with it directly.
        val out = IntArray(outWidth * outHeight)
        for (y in 0 until outHeight) {
            for (x in 0 until outWidth) {
                val p = forward.map(x.toDouble(), y.toDouble())
                out[y * outWidth + x] = sampleBilinear(source, p.x, p.y)
            }
        }
        return ArgbImage(outWidth, outHeight, out)
    }

    private fun fallbackCopy(source: ArgbImage, outWidth: Int, outHeight: Int): ArgbImage {
        val out = IntArray(outWidth * outHeight)
        for (y in 0 until outHeight) {
            val sy = (y.toFloat() / outHeight * source.height).toInt().coerceIn(0, source.height - 1)
            for (x in 0 until outWidth) {
                val sx = (x.toFloat() / outWidth * source.width).toInt().coerceIn(0, source.width - 1)
                out[y * outWidth + x] = source.pixelAt(sx, sy)
            }
        }
        return ArgbImage(outWidth, outHeight, out)
    }

    private fun sampleBilinear(image: ArgbImage, x: Float, y: Float): Int {
        val cx = x.coerceIn(0f, image.width - 1f)
        val cy = y.coerceIn(0f, image.height - 1f)
        val x0 = floor(cx).toInt().coerceIn(0, image.width - 1)
        val y0 = floor(cy).toInt().coerceIn(0, image.height - 1)
        val x1 = (x0 + 1).coerceAtMost(image.width - 1)
        val y1 = (y0 + 1).coerceAtMost(image.height - 1)
        val fx = cx - x0
        val fy = cy - y0
        val p00 = image.pixelAt(x0, y0)
        val p10 = image.pixelAt(x1, y0)
        val p01 = image.pixelAt(x0, y1)
        val p11 = image.pixelAt(x1, y1)
        return pack(
            lerp(ch(p00, 24), ch(p10, 24), fx, ch(p01, 24), ch(p11, 24), fy),
            lerp(ch(p00, 16), ch(p10, 16), fx, ch(p01, 16), ch(p11, 16), fy),
            lerp(ch(p00, 8), ch(p10, 8), fx, ch(p01, 8), ch(p11, 8), fy),
            lerp(ch(p00, 0), ch(p10, 0), fx, ch(p01, 0), ch(p11, 0), fy)
        )
    }

    private fun ch(color: Int, shift: Int): Float = ((color shr shift) and 0xFF).toFloat()

    private fun lerp(a: Float, b: Float, fx: Float, c: Float, d: Float, fy: Float): Int {
        val top = a + (b - a) * fx
        val bottom = c + (d - c) * fx
        return max(0, (top + (bottom - top) * fy).toInt()).coerceAtMost(255)
    }

    private fun pack(a: Int, r: Int, g: Int, b: Int): Int =
        (a shl 24) or (r shl 16) or (g shl 8) or b
}
