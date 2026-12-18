package com.cameratopdf.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.cameratopdf.core.model.Quad
import com.cameratopdf.core.model.Vec2
import kotlin.math.hypot
import kotlin.math.min

/**
 * Interactive crop editor: shows [bitmap] fitted to the canvas and lets the
 * user drag the four corners of [quad] (in bitmap pixel coordinates).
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

    Canvas(
        modifier = modifier.pointerInput(bitmap) {
            val touchRadius = 56.dp.toPx()
            var dragIndex = -1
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
            dstOffset = androidx.compose.ui.unit.IntOffset(offsetX.toInt(), offsetY.toInt()),
            dstSize = androidx.compose.ui.unit.IntSize(drawW.toInt(), drawH.toInt())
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
