package com.example

import android.app.Application
import android.graphics.Bitmap
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.CategoryType
import com.example.data.remote.GeminiService
import com.example.data.repository.HealthHubRepository
import com.example.ui.screens.SampleTelemetryGenerators
import com.example.ui.viewmodel.HealthHubViewModel
import com.example.ui.viewmodel.ScanItemStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AiSnapBatchAndModelTest {

    private fun awaitCondition(timeoutMs: Long = 5000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) return
            Thread.sleep(25)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun resolveModelLabelAndSelectGeminiModelAppliesImmediately() = runBlocking {
        assertEquals("Gemini 4 Helium", GeminiService.resolveModelLabel("gemini-4-helium"))
        assertEquals("Gemini 2.5 Flash", GeminiService.resolveModelLabel("gemini-2.5-flash"))
        assertEquals("custom-model-xyz", GeminiService.resolveModelLabel("custom-model-xyz"))

        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = AppDatabase.buildInMemory(app)
        val repo = HealthHubRepository(database = db)
        val gemini = GeminiService()
        val vm = HealthHubViewModel(app, repo, gemini)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        vm.selectGeminiModel("gemini-2.5-flash")
        awaitCondition {
            vm.geminiModel.value == "gemini-2.5-flash" &&
                runBlocking { repo.getSetting("gemini_model") == "gemini-2.5-flash" }
        }

        assertEquals("gemini-2.5-flash", gemini.getSelectedModel())
        assertEquals("gemini-2.5-flash", repo.getSetting("gemini_model"))

        db.close()
    }

    @Test
    fun enqueueBatchImagesProcessesSequentiallySavesPhotosAndPersistsAllMeals() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = AppDatabase.buildInMemory(app)
        val repo = HealthHubRepository(database = db)
        val vm = HealthHubViewModel(app, repo, GeminiService())
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        vm.selectDate("2026-12-22")
        vm.setSavePhotosToDevice(true)

        val bmp1: Bitmap = SampleTelemetryGenerators.generateNutritionSample()
        val bmp2: Bitmap = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)

        vm.enqueueBatchImages(listOf(bmp1, bmp2), CategoryType.NUTRITION)
        awaitCondition {
            val q = vm.aiSnapForm.value.scanQueue
            q.size == 2 && q.all { it.status == ScanItemStatus.DONE }
        }

        val queueAfterAnalyze = vm.aiSnapForm.value.scanQueue
        assertEquals(2, queueAfterAnalyze.size)
        for (item in queueAfterAnalyze) {
            assertEquals(ScanItemStatus.DONE, item.status)
            assertTrue("Expected saved photo path on device", !item.savedPhotoPath.isNullOrBlank())
            assertTrue("Expected saved photo file to exist: ${item.savedPhotoPath}", File(item.savedPhotoPath!!).exists())
        }

        vm.saveAllQueueItems()
        awaitCondition {
            vm.aiSnapForm.value.scanQueue.all { it.status == ScanItemStatus.SAVED }
        }

        val savedMeals = repo.getMealsForDate("2026-12-22").first()
        assertEquals(2, savedMeals.size)

        // Cleanup generated test image files
        queueAfterAnalyze.forEach { it.savedPhotoPath?.let { p -> runCatching { File(p).delete() } } }
        db.close()
    }
}
