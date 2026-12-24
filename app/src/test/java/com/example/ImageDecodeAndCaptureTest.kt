package com.example

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Looper
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.CategoryType
import com.example.ui.viewmodel.HealthHubViewModel
import com.example.util.ImageDecodeUtil
import com.example.util.TakePictureWithReadWriteGrant
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ImageDecodeAndCaptureTest {

    private fun writeTestJpeg(file: File, width: Int, height: Int, color: Int = Color.rgb(220, 120, 80)) {
        file.parentFile?.mkdirs()
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(color)
        FileOutputStream(file).use { out ->
            assertTrue(bmp.compress(Bitmap.CompressFormat.JPEG, 90, out))
        }
        bmp.recycle()
    }

    private fun awaitCondition(timeoutMs: Long = 8000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) return
            Thread.sleep(25)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun takePictureContractAddsReadWriteFlagsAndClipData() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val uri = Uri.parse("content://${app.packageName}.fileprovider/cache_images/test.jpg")
        val intent = TakePictureWithReadWriteGrant().createIntent(app, uri)
        assertTrue((intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
        assertTrue((intent.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION) != 0)
        assertNotNull(intent.clipData)
        assertEquals(uri, intent.clipData?.getItemAt(0)?.uri)
    }

    @Test
    fun decodeScaledBitmapDownsamplesOversizedFileAndFileUri(): Unit = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val tmp = File(app.cacheDir, "test_decode_large.jpg")
        try {
            writeTestJpeg(tmp, width = 2400, height = 1200)
            val fromFile = ImageDecodeUtil.decodeScaledBitmap(app, tmp, maxDim = 1024)
            assertNotNull(fromFile)
            assertTrue((fromFile?.width ?: 0) <= 1200) // BitmapFactory rounds to power-of-2 inSampleSize
            assertTrue((fromFile?.height ?: 0) <= 600)
            assertTrue(fromFile?.config != Bitmap.Config.HARDWARE)

            val fromUri = ImageDecodeUtil.decodeScaledBitmap(app, Uri.fromFile(tmp), maxDim = 1024)
            assertNotNull(fromUri)
            fromFile?.recycle()
            fromUri?.recycle()
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun cameraCaptureResultRecoversWrittenFileEvenWhenSuccessIsFalseAndCleansTempFile() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = ViewModelProvider.AndroidViewModelFactory.getInstance(app)
            .create(HealthHubViewModel::class.java)
        vm.setAiCategory(CategoryType.WORKOUT)

        val photoFile = vm.prepareCameraCaptureFile(forceNutritionCategory = true)
        writeTestJpeg(photoFile, width = 640, height = 480)
        assertTrue(photoFile.exists() && photoFile.length() > 0L)

        var loadedCalled = false
        vm.onCameraCaptureResult(success = false, onLoaded = { loadedCalled = true })

        awaitCondition { loadedCalled && vm.aiSnapForm.value.imageBitmap != null }

        assertTrue("onLoaded should be invoked when camera wrote bytes", loadedCalled)
        assertNotNull("Captured bitmap should load into form", vm.aiSnapForm.value.imageBitmap)
        assertEquals(CategoryType.NUTRITION, vm.aiSnapForm.value.category)
        assertFalse("Temp camera file should be cleaned up after decode", photoFile.exists())
    }

    @Test
    fun galleryUriFailureShowsErrorWithoutFakeSampleBitmap() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = ViewModelProvider.AndroidViewModelFactory.getInstance(app)
            .create(HealthHubViewModel::class.java)
        vm.clearAiImage()

        val missingFile = File(app.cacheDir, "does_not_exist_photo.jpg").apply { delete() }
        vm.onGalleryUriSelected(Uri.fromFile(missingFile))

        awaitCondition {
            !vm.aiSnapForm.value.isAnalyzing &&
                (vm.aiSnapForm.value.statusMessage?.contains("⚠️") == true)
        }

        assertNull("Must not insert fake sample image on real decode failure", vm.aiSnapForm.value.imageBitmap)
        assertTrue(
            "Should display clear warning message",
            vm.aiSnapForm.value.statusMessage?.contains("⚠️") == true
        )
    }
}
