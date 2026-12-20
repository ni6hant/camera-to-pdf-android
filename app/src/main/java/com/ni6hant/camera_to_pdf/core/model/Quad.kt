package com.ni6hant.camera_to_pdf.core.model

/**
 * Document boundary corners in clockwise order starting at the top-left.
 * Coordinates are pixels in the source image space.
 */
data class Quad(
    val topLeft: Vec2,
    val topRight: Vec2,
    val bottomRight: Vec2,
    val bottomLeft: Vec2
) {
    val points: List<Vec2> get() = listOf(topLeft, topRight, bottomRight, bottomLeft)

    companion object {
        fun fullImage(width: Int, height: Int): Quad {
            val w = width.toFloat()
            val h = height.toFloat()
            return Quad(
                topLeft = Vec2(0f, 0f),
                topRight = Vec2(w, 0f),
                bottomRight = Vec2(w, h),
                bottomLeft = Vec2(0f, h)
            )
        }
    }
}
