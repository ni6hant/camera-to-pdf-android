package com.ni6hant.camera_to_pdf.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs

/**
 * Pinch-zoomable, pannable image preview. Owns its gesture stream so a parent
 * scroll container cannot steal the gesture, supports deep zoom (0.5x..12x),
 * and clamps panning so the image can never leave the viewport.
 */
@Composable
fun ZoomablePreview(
    bitmap: ImageBitmap,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    onZoomChanged: (Float) -> Unit = {}
) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    val latestBitmap by rememberUpdatedState(bitmap)
    val density = LocalDensity.current

    LaunchedEffect(zoom) { onZoomChanged(zoom) }

    // Keeps the image from being panned out of view: translation is bounded
    // by the overflow of the scaled image over the viewport.
    fun clampedPan(candidate: Offset, zoomValue: Float): Offset {
        if (viewportSize.width == 0 || viewportSize.height == 0) return candidate
        val maxX = ((latestBitmap.width * zoomValue - viewportSize.width) / 2f).coerceAtLeast(0f)
        val maxY = ((latestBitmap.height * zoomValue - viewportSize.height) / 2f).coerceAtLeast(0f)
        return Offset(
            candidate.x.coerceIn(-maxX, maxX),
            candidate.y.coerceIn(-maxY, maxY)
        )
    }

    val imageWidth = with(density) { bitmap.width.toFloat().toDp() }
    val imageHeight = with(density) { bitmap.height.toFloat().toDp() }

    Box(
        modifier = modifier
            .onSizeChanged { viewportSize = it }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var pastSlop = false
                    do {
                        val event = awaitPointerEvent()
                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()
                        if (!pastSlop) {
                            val zoomMotion = abs(1f - zoomChange) * minOf(size.width, size.height)
                            val panMotion = panChange.getDistance()
                            if (zoomMotion > viewConfiguration.touchSlop ||
                                panMotion > viewConfiguration.touchSlop
                            ) {
                                pastSlop = true
                            }
                        }
                        if (pastSlop) {
                            if (zoomChange != 1f) {
                                zoom = (zoom * zoomChange).coerceIn(0.5f, 12f)
                                pan = clampedPan(pan, zoom)
                            }
                            pan = clampedPan(pan + panChange, zoom)
                            event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
    ) {
        Image(
            bitmap = bitmap,
            contentDescription = contentDescription,
            modifier = Modifier
                .align(Alignment.Center)
                .graphicsLayer {
                    scaleX = zoom
                    scaleY = zoom
                    translationX = pan.x
                    translationY = pan.y
                }
                .size(width = imageWidth, height = imageHeight),
            contentScale = ContentScale.FillBounds
        )
    }
}
