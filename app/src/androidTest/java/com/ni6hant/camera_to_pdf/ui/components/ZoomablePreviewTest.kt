package com.ni6hant.camera_to_pdf.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verifies the multi-touch path with a real two-finger pinch, which adb input
 * cannot inject.
 */
@RunWith(AndroidJUnit4::class)
class ZoomablePreviewTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun pinchGestureZoomsIn() {
        var lastZoom = 1f
        val bitmap = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888)
        try {
            rule.setContent {
                ZoomablePreview(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "zoom test",
                    modifier = Modifier
                        .size(300.dp, 200.dp)
                        .testTag("zoomable"),
                    onZoomChanged = { lastZoom = it }
                )
            }
            rule.onNodeWithTag("zoomable").performTouchInput {
                pinch(
                    start0 = center - Offset(30f, 0f),
                    end0 = center - Offset(120f, 0f),
                    start1 = center + Offset(30f, 0f),
                    end1 = center + Offset(120f, 0f)
                )
            }
            rule.waitForIdle()
            assertTrue("zoom should increase, was $lastZoom", lastZoom > 1f)
        } finally {
            bitmap.recycle()
        }
    }
}
