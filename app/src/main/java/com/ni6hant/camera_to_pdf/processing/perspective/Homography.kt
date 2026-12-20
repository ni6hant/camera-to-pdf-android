package com.ni6hant.camera_to_pdf.processing.perspective

import com.ni6hant.camera_to_pdf.core.model.Quad
import com.ni6hant.camera_to_pdf.core.model.Vec2
import kotlin.math.abs

/**
 * 3x3 projective transform stored row-major. Pure Kotlin so the math can be
 * tested without native libraries.
 */
class Homography private constructor(private val m: DoubleArray) {

    fun map(x: Double, y: Double): Vec2 {
        val w = m[6] * x + m[7] * y + m[8]
        val sw = if (abs(w) < 1e-12) 1e-12 else w
        return Vec2(
            ((m[0] * x + m[1] * y + m[2]) / sw).toFloat(),
            ((m[3] * x + m[4] * y + m[5]) / sw).toFloat()
        )
    }

    fun invert(): Homography? {
        val a = m
        val det = a[0] * (a[4] * a[8] - a[5] * a[7]) -
            a[1] * (a[3] * a[8] - a[5] * a[6]) +
            a[2] * (a[3] * a[7] - a[4] * a[6])
        if (abs(det) < 1e-12) return null
        val inv = DoubleArray(9)
        inv[0] = (a[4] * a[8] - a[5] * a[7]) / det
        inv[1] = (a[2] * a[7] - a[1] * a[8]) / det
        inv[2] = (a[1] * a[5] - a[2] * a[4]) / det
        inv[3] = (a[5] * a[6] - a[3] * a[8]) / det
        inv[4] = (a[0] * a[8] - a[2] * a[6]) / det
        inv[5] = (a[2] * a[3] - a[0] * a[5]) / det
        inv[6] = (a[3] * a[7] - a[4] * a[6]) / det
        inv[7] = (a[1] * a[6] - a[0] * a[7]) / det
        inv[8] = (a[0] * a[4] - a[1] * a[3]) / det
        return Homography(inv)
    }

    companion object {
        /**
         * Computes H mapping the four [src] points to the four [dst] points.
         * Returns null when the point configuration is degenerate.
         */
        fun fromQuadToQuad(src: Quad, dst: Quad): Homography? {
            val s = src.points
            val d = dst.points
            val a = Array(8) { DoubleArray(9) }
            for (i in 0 until 4) {
                val sx = s[i].x.toDouble()
                val sy = s[i].y.toDouble()
                val dx = d[i].x.toDouble()
                val dy = d[i].y.toDouble()
                val r1 = i * 2
                val r2 = r1 + 1
                a[r1][0] = sx; a[r1][1] = sy; a[r1][2] = 1.0
                a[r1][6] = -dx * sx; a[r1][7] = -dx * sy; a[r1][8] = dx
                a[r2][3] = sx; a[r2][4] = sy; a[r2][5] = 1.0
                a[r2][6] = -dy * sx; a[r2][7] = -dy * sy; a[r2][8] = dy
            }
            val solution = solve(a) ?: return null
            return Homography(
                doubleArrayOf(
                    solution[0], solution[1], solution[2],
                    solution[3], solution[4], solution[5],
                    solution[6], solution[7], 1.0
                )
            )
        }

        /** Gaussian elimination with partial pivoting on an n x (n+1) system. */
        private fun solve(matrix: Array<DoubleArray>): DoubleArray? {
            val n = matrix.size
            for (col in 0 until n) {
                var pivot = col
                for (row in col + 1 until n) {
                    if (abs(matrix[row][col]) > abs(matrix[pivot][col])) pivot = row
                }
                if (abs(matrix[pivot][col]) < 1e-12) return null
                if (pivot != col) {
                    val tmp = matrix[col]
                    matrix[col] = matrix[pivot]
                    matrix[pivot] = tmp
                }
                val pv = matrix[col][col]
                for (row in col + 1 until n) {
                    val factor = matrix[row][col] / pv
                    if (factor == 0.0) continue
                    for (k in col..n) {
                        matrix[row][k] -= factor * matrix[col][k]
                    }
                }
            }
            val solution = DoubleArray(n)
            for (row in n - 1 downTo 0) {
                var sum = matrix[row][n]
                for (col in row + 1 until n) sum -= matrix[row][col] * solution[col]
                solution[row] = sum / matrix[row][row]
            }
            return solution
        }
    }
}
