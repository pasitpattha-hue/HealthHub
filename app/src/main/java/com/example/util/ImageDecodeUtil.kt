package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Shared safe image decoder for Camera, Gallery, and Share Intent URIs.
 * Handles downsampling, EXIF orientation, and OutOfMemoryError retries off the main thread.
 */
object ImageDecodeUtil {
    private const val TAG = "ImageDecodeUtil"

    suspend fun decodeScaledBitmap(
        context: Context,
        uri: Uri,
        maxDim: Int = 1024
    ): Bitmap? = withContext(Dispatchers.IO) {
        decodeScaledBitmapSync(context, uri, maxDim)
    }

    private fun decodeScaledBitmapSync(
        context: Context,
        uri: Uri,
        maxDim: Int
    ): Bitmap? {
        val resolver = context.contentResolver
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        try {
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            } ?: return null
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read image bounds for $uri: ${e.message}")
            return null
        }

        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

        var sampleSize = 1
        val maxSide = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
        while ((maxSide / sampleSize) > maxDim) {
            sampleSize *= 2
        }

        var decoded: Bitmap? = null
        var attempt = 0
        while (attempt < 3 && decoded == null) {
            try {
                val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                val stream = resolver.openInputStream(uri) ?: return null
                decoded = stream.use { BitmapFactory.decodeStream(it, null, opts) }
                if (decoded == null) return null
            } catch (oom: OutOfMemoryError) {
                Log.w(TAG, "OOM decoding $uri at sampleSize=$sampleSize, retrying", oom)
                sampleSize *= 2
            } catch (e: Exception) {
                Log.w(TAG, "Failed to decode $uri: ${e.message}")
                return null
            }
            attempt++
        }

        val bitmap = decoded ?: return null
        return applyExifRotation(resolver, uri, bitmap)
    }

    private fun applyExifRotation(
        resolver: android.content.ContentResolver,
        uri: Uri,
        bitmap: Bitmap
    ): Bitmap {
        val rotationDeg = try {
            resolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        } catch (e: Exception) {
            Log.d(TAG, "No EXIF rotation for $uri: ${e.message}")
            0f
        }

        if (rotationDeg == 0f) return bitmap
        return try {
            val matrix = Matrix().apply { postRotate(rotationDeg) }
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (rotated != bitmap) {
                bitmap.recycle()
            }
            rotated
        } catch (oom: OutOfMemoryError) {
            Log.w(TAG, "OOM rotating $uri, returning unrotated bitmap", oom)
            bitmap
        }
    }
}
