package com.example.util

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Hardened TakePicture contract that attaches explicit ClipData + both READ & WRITE URI flags
 * so Samsung, Xiaomi, OPPO, Huawei, and Pixel camera apps can always write and read back
 * the FileProvider capture URI.
 */
class TakePictureWithReadWriteGrant : ActivityResultContracts.TakePicture() {
    override fun createIntent(context: Context, input: Uri): Intent {
        return super.createIntent(context, input).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            if (clipData == null) {
                clipData = ClipData.newRawUri("", input)
            }
        }
    }
}

/**
 * Shared safe image decoder for Camera, Gallery, and Share Intent URIs.
 *
 * Key guarantees:
 * - Reads content:// URIs ONCE into a local temp cache file (never fails on one-shot/cloud streams
 *   when reading bounds + pixels + EXIF).
 * - Uses ImageDecoder (API 28+, ALLOCATOR_SOFTWARE) for reliable HEIC/HEIF/WebP/EXIF support
 *   with BitmapFactory + OOM retry + ExifInterface fallback.
 * - Never returns a HARDWARE bitmap so bitmap.compress() and bitmap.getPixel() always succeed.
 */
object ImageDecodeUtil {
    private const val TAG = "ImageDecodeUtil"

    suspend fun decodeScaledBitmap(
        context: Context,
        file: File,
        maxDim: Int = 1024
    ): Bitmap? = withContext(Dispatchers.IO) {
        decodeLocalFileSync(file, maxDim)
    }

    suspend fun decodeScaledBitmap(
        context: Context,
        uri: Uri,
        maxDim: Int = 1024
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
            val directFile = File(uri.path!!)
            return@withContext if (directFile.exists() && directFile.length() > 0L) {
                decodeLocalFileSync(directFile, maxDim)
            } else {
                null
            }
        }

        val tempFile = copyUriToTempCacheFile(context, uri)
        if (tempFile != null) {
            try {
                val bmp = decodeLocalFileSync(tempFile, maxDim)
                if (bmp != null) return@withContext bmp
            } finally {
                runCatching { tempFile.delete() }
            }
        }

        // Last-resort direct stream fallback (e.g., if cacheDir copy failed)
        decodeFromResolverStreamsSync(context, uri, maxDim)
    }

    private fun copyUriToTempCacheFile(context: Context, uri: Uri): File? {
        val dir = File(context.cacheDir, "decode_tmp").apply { mkdirs() }
        val tmp = runCatching { File.createTempFile("pick_", ".img", dir) }.getOrNull() ?: return null
        val resolver = context.contentResolver

        val copied = try {
            val stream = try {
                resolver.openInputStream(uri)
            } catch (_: Exception) {
                null
            }
            if (stream != null) {
                stream.use { input ->
                    FileOutputStream(tmp).use { output ->
                        input.copyTo(output, bufferSize = 16 * 1024)
                    }
                }
                true
            } else {
                // Fallback via ParcelFileDescriptor (works on some vendor Gallery providers)
                resolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    FileInputStream(pfd.fileDescriptor).use { input ->
                        FileOutputStream(tmp).use { output ->
                            input.copyTo(output, bufferSize = 16 * 1024)
                        }
                    }
                    true
                } ?: false
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to copy uri $uri to temp file: ${e.message}")
            false
        }

        return if (copied && tmp.exists() && tmp.length() > 0L) {
            tmp
        } else {
            runCatching { tmp.delete() }
            null
        }
    }

    private fun decodeLocalFileSync(file: File, maxDim: Int): Bitmap? {
        if (!file.exists() || file.length() <= 0L) return null

        val isRobolectric = Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && !isRobolectric) {
            val decoded = runCatching {
                val source = ImageDecoder.createSource(file)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.isMutableRequired = false
                    val w = info.size.width
                    val h = info.size.height
                    val maxSide = maxOf(w, h)
                    if (maxSide > maxDim && maxSide > 0) {
                        val scale = maxDim.toFloat() / maxSide.toFloat()
                        decoder.setTargetSize(
                            (w * scale).toInt().coerceAtLeast(1),
                            (h * scale).toInt().coerceAtLeast(1)
                        )
                    }
                }
            }.onFailure { e ->
                Log.w(TAG, "ImageDecoder failed for ${file.name}, falling back to BitmapFactory: ${e.message}")
            }.getOrNull()
            if (decoded != null) return ensureSoftwareBitmap(decoded)
        }

        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        try {
            BitmapFactory.decodeFile(file.absolutePath, boundsOpts)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read bounds for ${file.name}: ${e.message}")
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
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                decoded = BitmapFactory.decodeFile(file.absolutePath, opts)
                if (decoded == null) return null
            } catch (oom: OutOfMemoryError) {
                Log.w(TAG, "OOM decoding ${file.name} at sampleSize=$sampleSize, retrying", oom)
                sampleSize *= 2
            } catch (e: Exception) {
                Log.w(TAG, "Failed to decode ${file.name}: ${e.message}")
                return null
            }
            attempt++
        }

        val bitmap = decoded ?: return null
        val rotated = applyExifRotationFromFile(file, bitmap)
        return ensureSoftwareBitmap(rotated)
    }

    private fun decodeFromResolverStreamsSync(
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
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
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
        return ensureSoftwareBitmap(applyExifRotationFromUri(resolver, uri, bitmap))
    }

    private fun ensureSoftwareBitmap(bitmap: Bitmap): Bitmap {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && bitmap.config == Bitmap.Config.HARDWARE) {
            val copy = runCatching { bitmap.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()
            if (copy != null) {
                bitmap.recycle()
                return copy
            }
        }
        return bitmap
    }

    private fun applyExifRotationFromFile(file: File, bitmap: Bitmap): Bitmap {
        val rotationDeg = try {
            exifToDegrees(
                ExifInterface(file.absolutePath)
                    .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            )
        } catch (e: Exception) {
            Log.d(TAG, "No EXIF rotation for ${file.name}: ${e.message}")
            0f
        }
        return rotateIfNeeded(bitmap, rotationDeg)
    }

    private fun applyExifRotationFromUri(
        resolver: android.content.ContentResolver,
        uri: Uri,
        bitmap: Bitmap
    ): Bitmap {
        val rotationDeg = try {
            resolver.openInputStream(uri)?.use { stream ->
                exifToDegrees(
                    ExifInterface(stream)
                        .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                )
            } ?: 0f
        } catch (e: Exception) {
            Log.d(TAG, "No EXIF rotation for $uri: ${e.message}")
            0f
        }
        return rotateIfNeeded(bitmap, rotationDeg)
    }

    private fun exifToDegrees(orientation: Int): Float = when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
        else -> 0f
    }

    private fun rotateIfNeeded(bitmap: Bitmap, rotationDeg: Float): Bitmap {
        if (rotationDeg == 0f) return bitmap
        return try {
            val matrix = Matrix().apply { postRotate(rotationDeg) }
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (rotated != bitmap) {
                bitmap.recycle()
            }
            rotated
        } catch (oom: OutOfMemoryError) {
            Log.w(TAG, "OOM rotating bitmap, returning unrotated", oom)
            bitmap
        }
    }
}
