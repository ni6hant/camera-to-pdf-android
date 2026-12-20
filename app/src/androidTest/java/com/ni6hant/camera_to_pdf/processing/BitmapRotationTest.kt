package com.ni6hant.camera_to_pdf.processing

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class BitmapRotationTest {

    private fun solid(width: Int, height: Int, color: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(color)
        return bitmap
    }

    @Test
    fun rotate90SwapsDimensions() {
        val source = solid(100, 50, Color.RED)
        val rotated = Bitmaps.rotate(source, 90f)
        assertEquals(50, rotated.width)
        assertEquals(100, rotated.height)
        assertEquals(Color.RED, rotated.getPixel(25, 50))
    }

    @Test
    fun arbitraryRotationExpandsAndFillsWhite() {
        val source = solid(100, 50, Color.BLACK)
        val rotated = Bitmaps.rotate(source, 45f)
        val radians = Math.toRadians(45.0)
        val expectedW = (100 * Math.cos(radians) + 50 * Math.sin(radians)).roundToInt()
        val expectedH = (100 * Math.sin(radians) + 50 * Math.cos(radians)).roundToInt()
        assertEquals(expectedW, rotated.width)
        assertEquals(expectedH, rotated.height)
        // Top-left pixel is outside the rotated source: white background.
        assertEquals(Color.WHITE, rotated.getPixel(0, 0))
        // Center pixel comes from the source.
        assertEquals(Color.BLACK, rotated.getPixel(rotated.width / 2, rotated.height / 2))
    }

    @Test
    fun negativeRotationIsNormalized() {
        val source = solid(80, 40, Color.GREEN)
        val rotated = Bitmaps.rotate(source, -90f)
        assertEquals(40, rotated.width)
        assertEquals(80, rotated.height)
    }

    @Test
    fun zeroRotationReturnsSameBitmap() {
        val source = solid(10, 10, Color.BLUE)
        val same = Bitmaps.rotate(source, 0f)
        assertTrue(same === source)
        same.recycle()
    }
}
