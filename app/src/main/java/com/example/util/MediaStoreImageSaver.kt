package com.example.util

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Saves scanned AI photos to device storage so the user retains a local copy of
 * every image submitted for Gemini Vision processing.
 */
object MediaStoreImageSaver {

    fun saveBitmapToDeviceGallery(
        context: Context,
        bitmap: Bitmap,
        prefix: String = "HealthHub"
    ): String? {
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        val safePrefix = prefix.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "HealthHub" }
        val fileName = "${safePrefix}_${ts}.jpg"
        val isRobolectric = Build.FINGERPRINT.equals("robolectric", ignoreCase = true)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !isRobolectric) {
            val mediaUri = runCatching {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/HealthHub")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return@runCatching null
                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)) {
                            throw IllegalStateException("Bitmap compress returned false")
                        }
                    } ?: throw IllegalStateException("Failed to open MediaStore output stream")
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    uri.toString()
                } catch (e: Exception) {
                    resolver.delete(uri, null, null)
                    throw e
                }
            }.getOrNull()
            if (mediaUri != null) return mediaUri
        }

        return runCatching {
            val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir
            val dir = File(baseDir, "HealthHub").apply { mkdirs() }
            val outFile = File(dir, fileName)
            FileOutputStream(outFile).use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)) {
                    throw IllegalStateException("Bitmap compress returned false")
                }
            }
            outFile.absolutePath
        }.getOrNull()
    }
}
