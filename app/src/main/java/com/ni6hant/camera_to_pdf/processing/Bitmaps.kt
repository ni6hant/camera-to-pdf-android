package com.ni6hant.camera_to_pdf.processing

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.ni6hant.camera_to_pdf.processing.detection.GrayImage
import com.ni6hant.camera_to_pdf.processing.enhancement.Enhancer
import com.ni6hant.camera_to_pdf.processing.perspective.ArgbImage
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Bitmap decoding/normalization helpers. All heavy operations are intended to
 * be called from a background dispatcher; nothing here touches the UI.
 */
object Bitmaps {

    private const val TAG = "Bitmaps"

    /** Upper bound for stored source images: bounds memory and disk use. */
    const val MAX_SOURCE_DIMENSION = 3200

    /** Decodes a file with EXIF orientation applied and bounded dimensions. */
    fun decodeFile(file: File, maxDimension: Int = MAX_SOURCE_DIMENSION): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight, maxDimension)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, options) ?: return null
        val rotation = try {
            exifRotation(ExifInterface(file))
        } catch (_: Exception) {
            0
        }
        return scaleDown(rotate(decoded, rotation.toFloat()), maxDimension)
    }

    /** Decodes a content URI, applying EXIF orientation from its stream. */
    fun decodeUri(
        resolver: ContentResolver,
        uri: Uri,
        maxDimension: Int = MAX_SOURCE_DIMENSION
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = try {
            resolver.openInputStream(uri)
        } catch (e: Exception) {
            android.util.Log.w(TAG, "openInputStream failed: ${e.javaClass.simpleName}")
            null
        } ?: run {
            android.util.Log.w(TAG, "openInputStream returned null")
            return null
        }
        boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            android.util.Log.w(TAG, "Bounds decode failed: ${bounds.outWidth}x${bounds.outHeight}")
            return null
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight, maxDimension)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        }
        if (decoded == null) {
            android.util.Log.w(TAG, "Bitmap decode failed")
            return null
        }
        val rotation = resolver.openInputStream(uri)?.use { stream ->
            try {
                exifRotation(ExifInterface(stream))
            } catch (_: Exception) {
                0
            }
        } ?: 0
        return scaleDown(rotate(decoded, rotation.toFloat()), maxDimension)
    }

    /** Copies a URI into [target] after normalizing EXIF orientation. */
    fun normalizeUriToFile(resolver: ContentResolver, uri: Uri, target: File): Boolean {
        val bitmap = decodeUri(resolver, uri) ?: return false
        return try {
            val saved = saveJpeg(bitmap, target, 92)
            if (!saved) android.util.Log.w(TAG, "saveJpeg to staging failed")
            saved
        } finally {
            bitmap.recycle()
        }
    }

    fun saveJpeg(bitmap: Bitmap, file: File, quality: Int = 90): Boolean {
        file.parentFile?.mkdirs()
        return try {
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
                out.flush()
            }
            file.length() > 0
        } catch (_: Exception) {
            file.delete()
            false
        }
    }

    /**
     * Rotates by an arbitrary angle, expanding the bounds so no content is
     * cut off; the newly exposed areas are filled white (document pages are
     * white paper). Multiples of 90 degrees swap dimensions exactly.
     */
    fun rotate(bitmap: Bitmap, degrees: Float): Bitmap {
        val normalized = ((degrees % 360f) + 360f) % 360f
        if (normalized == 0f) return bitmap
        val radians = Math.toRadians(normalized.toDouble())
        val cos = abs(Math.cos(radians))
        val sin = abs(Math.sin(radians))
        val newW = (bitmap.width * cos + bitmap.height * sin).roundToInt().coerceAtLeast(1)
        val newH = (bitmap.width * sin + bitmap.height * cos).roundToInt().coerceAtLeast(1)
        val output = Bitmap.createBitmap(newW, newH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(android.graphics.Color.WHITE)
        val matrix = Matrix().apply {
            postTranslate(-bitmap.width / 2f, -bitmap.height / 2f)
            postRotate(normalized)
            postTranslate(newW / 2f, newH / 2f)
        }
        canvas.drawBitmap(bitmap, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
        bitmap.recycle()
        return output
    }

    fun scaleDown(bitmap: Bitmap, maxDimension: Int): Bitmap {
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest <= maxDimension) return bitmap
        val scale = maxDimension.toFloat() / longest
        val w = (bitmap.width * scale).toInt().coerceAtLeast(1)
        val h = (bitmap.height * scale).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(bitmap, w, h, true)
        if (scaled != bitmap) bitmap.recycle()
        return scaled
    }

    fun thumbnail(bitmap: Bitmap, maxDimension: Int = 320): Bitmap =
        scaleDown(bitmap.copy(Bitmap.Config.ARGB_8888, false), maxDimension)

    fun toArgb(bitmap: Bitmap): ArgbImage {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return ArgbImage(bitmap.width, bitmap.height, pixels)
    }

    fun toBitmap(image: ArgbImage): Bitmap =
        Bitmap.createBitmap(image.pixels, image.width, image.height, Bitmap.Config.ARGB_8888)

    fun toGray(bitmap: Bitmap): GrayImage {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val gray = ByteArray(w * h)
        for (i in pixels.indices) gray[i] = Enhancer.luminance(pixels[i]).toByte()
        return GrayImage(w, h, gray)
    }

    fun sampleSizeFor(width: Int, height: Int, maxDimension: Int): Int {
        var sample = 1
        while (maxOf(width / (sample * 2), height / (sample * 2)) >= maxDimension / 2) {
            sample *= 2
        }
        return sample
    }

    private fun exifRotation(exif: ExifInterface): Int =
        when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            ExifInterface.ORIENTATION_TRANSPOSE -> 90
            ExifInterface.ORIENTATION_TRANSVERSE -> 270
            else -> 0
        }
}
