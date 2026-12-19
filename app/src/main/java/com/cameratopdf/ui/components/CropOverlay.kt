package com.cameratopdf.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.cameratopdf.core.model.Quad
import com.cameratopdf.core.model.Vec2
import kotlin.math.hypot
import kotlin.math.min

/**
 * Interactive crop editor: shows [bitmap] fitted to the canvas and lets the
 * user drag the four corners of [quad] (in bitmap pixel coordinates).
 *
 * While a corner is dragged a magnified loupe appears just above it with a
 * crosshair marking the exact corner position.
 *
 * The pointer handler is keyed only on the bitmap and reads the latest quad
 * through [rememberUpdatedState]; keying it on the quad would cancel the drag
 * gesture on every corner update.
 */
@Composable
fun CropOverlay(
    bitmap: Bitmap,
    quad: Quad,
    onQuadChange: (Quad) -> Unit,
    modifier: Modifier = Modifier,
    handleColor: Color = Color(0xFFFFB300)
) {
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    val latestQuad by rememberUpdatedState(quad)
    val latestOnQuadChange by rememberUpdatedState(onQuadChange)
    var dragIndex by remember { mutableIntStateOf(-1) }

    Canvas(
        modifier = modifier.pointerInput(bitmap) {
            val touchRadius = 56.dp.toPx()
            detectDragGestures(
                onDragStart = { offset ->
                    val (offsetX, offsetY, scale) =
                        layoutMetrics(size.width.toFloat(), size.height.toFloat(), bitmap.width, bitmap.height)
                    val corners = latestQuad.points.map { p ->
                        Offset(offsetX + p.x * scale, offsetY + p.y * scale)
                    }
                    dragIndex = corners.indices.minByOrNull { i ->
                        hypot(corners[i].x - offset.x, corners[i].y - offset.y)
                    }?.takeIf { i ->
                        hypot(corners[i].x - offset.x, corners[i].y - offset.y) <= touchRadius
                    } ?: -1
                },
                onDragEnd = { dragIndex = -1 },
                onDragCancel = { dragIndex = -1 },
                onDrag = { change, dragAmount ->
                    change.consume()
                    val index = dragIndex
                    if (index < 0) return@detectDragGestures
                    val (_, _, scale) =
                        layoutMetrics(size.width.toFloat(), size.height.toFloat(), bitmap.width, bitmap.height)
                    if (scale <= 0f) return@detectDragGestures
                    val delta = Vec2(dragAmount.x / scale, dragAmount.y / scale)
                    val points = latestQuad.points.toMutableList()
                    val moved = points[index]
                    points[index] = Vec2(
                        (moved.x + delta.x).coerceIn(0f, bitmap.width.toFloat()),
                        (moved.y + delta.y).coerceIn(0f, bitmap.height.toFloat())
                    )
                    latestOnQuadChange(Quad(points[0], points[1], points[2], points[3]))
                }
            )
        }
    ) {
        val scale = min(size.width / bitmap.width, size.height / bitmap.height)
        val drawW = bitmap.width * scale
        val drawH = bitmap.height * scale
        val offsetX = (size.width - drawW) / 2f
        val offsetY = (size.height - drawH) / 2f

        drawImage(
            image = imageBitmap,
            dstOffset = IntOffset(offsetX.toInt(), offsetY.toInt()),
            dstSize = IntSize(drawW.toInt(), drawH.toInt())
        )

        val displayed = quad.points.map { Offset(offsetX + it.x * scale, offsetY + it.y * scale) }
        val path = Path().apply {
            moveTo(displayed[0].x, displayed[0].y)
            for (i in 1 until displayed.size) lineTo(displayed[i].x, displayed[i].y)
            close()
        }
        drawPath(path, color = Color(0x1A000000))
        drawPath(path, color = handleColor, style = Stroke(width = 3.dp.toPx()))
        displayed.forEach { corner ->
            drawCircle(color = Color.White, radius = 12.dp.toPx(), center = corner)
            drawCircle(color = handleColor, radius = 9.dp.toPx(), center = corner)
            drawCircle(color = Color.White, radius = 3.dp.toPx(), center = corner)
        }
        // Corner guide lines for readability.
        drawLine(handleColor, displayed[0], displayed[2], strokeWidth = 1.dp.toPx(), alpha = 0.35f)
        drawLine(handleColor, displayed[1], displayed[3], strokeWidth = 1.dp.toPx(), alpha = 0.35f)

        // Magnified corner loupe while dragging.
        val active = dragIndex
        if (active in quad.points.indices) {
            val cornerBitmap = quad.points[active]
            val corner = Offset(offsetX + cornerBitmap.x * scale, offsetY + cornerBitmap.y * scale)
            val radius = 56.dp.toPx()
            val gap = 28.dp.toPx()
            // Prefer above the corner; when there is no room (top corners),
            // place the loupe beside the corner instead of under the finger.
            val showAbove = corner.y - radius - gap >= 0f
            val centerX: Float
            val centerY: Float
            if (showAbove) {
                centerX = corner.x.coerceIn(radius, size.width - radius)
                centerY = (corner.y - radius - gap).coerceIn(radius, size.height - radius)
            } else {
                val preferRight = corner.x < size.width / 2f
                val sideX = if (preferRight) corner.x + radius + gap else corner.x - radius - gap
                centerX = sideX.coerceIn(radius, size.width - radius)
                centerY = corner.y.coerceIn(radius, size.height - radius)
            }
            val center = Offset(centerX, centerY)
            val zoom = 3f
            val srcHalf = (radius / (scale * zoom)).coerceAtLeast(4f)
            val srcSize = (srcHalf * 2).toInt().coerceAtLeast(8)
            val sx = (cornerBitmap.x - srcHalf).toInt()
                .coerceIn(0, (bitmap.width - srcSize).coerceAtLeast(0))
            val sy = (cornerBitmap.y - srcHalf).toInt()
                .coerceIn(0, (bitmap.height - srcSize).coerceAtLeast(0))
            val dstOffset = IntOffset((center.x - radius).toInt(), (center.y - radius).toInt())
            val dstSize = IntSize((radius * 2).toInt(), (radius * 2).toInt())
            val circle = Path().apply {
                addOval(
                    Rect(
                        center.x - radius,
                        center.y - radius,
                        center.x + radius,
                        center.y + radius
                    )
                )
            }
            clipPath(circle) {
                drawImage(
                    image = imageBitmap,
                    srcOffset = IntOffset(sx, sy),
                    srcSize = IntSize(srcSize, srcSize),
                    dstOffset = dstOffset,
                    dstSize = dstSize,
                    filterQuality = FilterQuality.High
                )
            }
            drawCircle(Color.White, radius = radius, center = center, style = Stroke(3.dp.toPx()))
            drawCircle(handleColor, radius = radius, center = center, style = Stroke(1.5.dp.toPx()))
            // Crosshair at the corner's actual position inside the loupe. The
            // sampled source rect is clamped near image edges, so the corner is
            // not always at the loupe center - the crosshair must follow it.
            val fractionX = ((cornerBitmap.x - sx) / srcSize).coerceIn(0f, 1f)
            val fractionY = ((cornerBitmap.y - sy) / srcSize).coerceIn(0f, 1f)
            val cross = Offset(
                dstOffset.x + fractionX * dstSize.width,
                dstOffset.y + fractionY * dstSize.height
            )
            val arm = 13.dp.toPx()
            drawLine(handleColor, Offset(cross.x - arm, cross.y), Offset(cross.x + arm, cross.y), strokeWidth = 2.dp.toPx())
            drawLine(handleColor, Offset(cross.x, cross.y - arm), Offset(cross.x, cross.y + arm), strokeWidth = 2.dp.toPx())
        }
    }
}

/** Returns (offsetX, offsetY, scale) for a center-cropped FIT layout. */
internal fun layoutMetrics(
    canvasWidth: Float,
    canvasHeight: Float,
    imageWidth: Int,
    imageHeight: Int
): Triple<Float, Float, Float> {
    if (imageWidth <= 0 || imageHeight <= 0 || canvasWidth <= 0f || canvasHeight <= 0f) {
        return Triple(0f, 0f, 0f)
    }
    val scale = min(canvasWidth / imageWidth, canvasHeight / imageHeight)
    val drawW = imageWidth * scale
    val drawH = imageHeight * scale
    return Triple((canvasWidth - drawW) / 2f, (canvasHeight - drawH) / 2f, scale)
}
