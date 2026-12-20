package com.ni6hant.camera_to_pdf.core.model

/** A 2D point in image pixel coordinates, kept framework-free for unit testing. */
data class Vec2(val x: Float, val y: Float) {
    fun isFinite(): Boolean = x.isFinite() && y.isFinite()

    fun distanceTo(other: Vec2): Float {
        val dx = x - other.x
        val dy = y - other.y
        return kotlin.math.sqrt(dx * dx + dy * dy)
    }
}
