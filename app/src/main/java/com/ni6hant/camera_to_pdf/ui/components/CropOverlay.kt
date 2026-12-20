package com.ni6hant.camera_to_pdf.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.ni6hant.camera_to_pdf.core.model.Quad
import com.ni6hant.camera_to_pdf.core.model.Vec2
import kotlin.math.hypot
import kotlin.math.min

/** Geometry of the magnified corner loupe, drawn by [CornerLoupeOverlay]. */
data class LoupeSpec(
    /** Corner position in the crop canvas coordinate space. */
    val corner: Offset,
    val source: Bitmap,
    val srcOffset: IntOffset,
    val srcSize: IntSize,
    /** Corner position within the loupe square, 0..1. */
    val crosshairFraction: Offset
)

/**
 * Interactive crop editor: shows [bitmap] fitted to the canvas and lets the
 * user drag the four corners of [quad] (in bitmap pixel coordinates).
 *
 * While a corner is dragged, [onLoupeChanged] reports the geometry for a
 * magnified loupe. The loupe itself is drawn by [CornerLoupeOverlay] at the
 * screen root so it can always appear above the corner - even for corners at
 * the very top of the crop area.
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
    onLoupeChanged: (LoupeSpec?) -> Unit = {}
) {
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    val latestQuad by rememberUpdatedState(quad)
    val latestOnQuadChange by rememberUpdatedState(onQuadChange)
    var dragIndex by remember { mutableIntStateOf(-1) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current

    val loupeSpec = remember(dragIndex, quad, canvasSize, bitmap, density) {
        buildLoupeSpec(bitmap, quad, dragIndex, canvasSize.width.toFloat(), canvasSize.height.toFloat(), density)
    }
    LaunchedEffect(loupeSpec) { onLoupeChanged(loupeSpec) }

    Canvas(
        modifier = modifier
            .onSizeChanged { canvasSize = it }
            .pointerInput(bitmap) {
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
        drawPath(path, color = HANDLE_COLOR, style = Stroke(width = 3.dp.toPx()))
        displayed.forEach { corner ->
            drawCircle(color = Color.White, radius = 12.dp.toPx(), center = corner)
            drawCircle(color = HANDLE_COLOR, radius = 9.dp.toPx(), center = corner)
            drawCircle(color = Color.White, radius = 3.dp.toPx(), center = corner)
        }
        // Corner guide lines for readability.
        drawLine(HANDLE_COLOR, displayed[0], displayed[2], strokeWidth = 1.dp.toPx(), alpha = 0.35f)
        drawLine(HANDLE_COLOR, displayed[1], displayed[3], strokeWidth = 1.dp.toPx(), alpha = 0.35f)
    }
}

private val HANDLE_COLOR = Color(0xFFFFB300)

private fun buildLoupeSpec(
    bitmap: Bitmap,
    quad: Quad,
    activeIndex: Int,
    canvasWidth: Float,
    canvasHeight: Float,
    density: Density
): LoupeSpec? {
    if (activeIndex !in quad.points.indices) return null
    if (canvasWidth <= 0f || canvasHeight <= 0f) return null
    val (offsetX, offsetY, scale) = layoutMetrics(canvasWidth, canvasHeight, bitmap.width, bitmap.height)
    if (scale <= 0f) return null
    val cornerBitmap = quad.points[activeIndex]
    val corner = Offset(offsetX + cornerBitmap.x * scale, offsetY + cornerBitmap.y * scale)
    val radius = with(density) { LOUPE_RADIUS.dp.toPx() }
    val zoom = 3f
    val srcHalf = (radius / (scale * zoom)).coerceAtLeast(4f)
    val srcSize = (srcHalf * 2).toInt().coerceAtLeast(8)
    val sx = (cornerBitmap.x - srcHalf).toInt().coerceIn(0, (bitmap.width - srcSize).coerceAtLeast(0))
    val sy = (cornerBitmap.y - srcHalf).toInt().coerceIn(0, (bitmap.height - srcSize).coerceAtLeast(0))
    val fractionX = ((cornerBitmap.x - sx) / srcSize).coerceIn(0f, 1f)
    val fractionY = ((cornerBitmap.y - sy) / srcSize).coerceIn(0f, 1f)
    return LoupeSpec(
        corner = corner,
        source = bitmap,
        srcOffset = IntOffset(sx, sy),
        srcSize = IntSize(srcSize, srcSize),
        crosshairFraction = Offset(fractionX, fractionY)
    )
}

/**
 * Magnified corner loupe drawn at the screen root. [origin] is the crop
 * canvas position in the same coordinate space as this overlay, so the loupe
 * can extend above the crop area (over the page strip) when needed.
 */
@Composable
fun CornerLoupeOverlay(
    spec: LoupeSpec?,
    origin: Offset,
    modifier: Modifier = Modifier
) {
    if (spec == null) return
    val imageBitmap = remember(spec.source) { spec.source.asImageBitmap() }
    Canvas(modifier = modifier) {
        val radius = LOUPE_RADIUS.dp.toPx()
        val gap = LOUPE_GAP.dp.toPx()
        val corner = origin + spec.corner
        // Always above the corner; only clamp when the screen edge is reached.
        val center = Offset(
            corner.x.coerceIn(radius, size.width - radius),
            (corner.y - radius - gap).coerceIn(radius, size.height - radius)
        )
        val dstOffset = IntOffset((center.x - radius).toInt(), (center.y - radius).toInt())
        val dstSize = IntSize((radius * 2).toInt(), (radius * 2).toInt())
        val circle = Path().apply {
            addOval(Rect(center.x - radius, center.y - radius, center.x + radius, center.y + radius))
        }
        clipPath(circle) {
            drawImage(
                image = imageBitmap,
                srcOffset = spec.srcOffset,
                srcSize = spec.srcSize,
                dstOffset = dstOffset,
                dstSize = dstSize,
                filterQuality = FilterQuality.High
            )
        }
        drawCircle(Color.White, radius = radius, center = center, style = Stroke(3.dp.toPx()))
        drawCircle(HANDLE_COLOR, radius = radius, center = center, style = Stroke(1.5.dp.toPx()))
        // Crosshair marks the corner's actual position inside the loupe.
        val cross = Offset(
            dstOffset.x + spec.crosshairFraction.x * dstSize.width,
            dstOffset.y + spec.crosshairFraction.y * dstSize.height
        )
        val arm = 13.dp.toPx()
        drawLine(HANDLE_COLOR, Offset(cross.x - arm, cross.y), Offset(cross.x + arm, cross.y), strokeWidth = 2.dp.toPx())
        drawLine(HANDLE_COLOR, Offset(cross.x, cross.y - arm), Offset(cross.x, cross.y + arm), strokeWidth = 2.dp.toPx())
    }
}

private const val LOUPE_RADIUS = 56f
private const val LOUPE_GAP = 28f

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
