package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.NutritionEntryEntity
import com.example.data.model.CategoryType
import com.example.data.model.HealthConstants
import com.example.data.remote.GeminiService
import com.example.data.remote.GoogleAppsScriptService
import com.example.data.repository.HealthHubRepository
import com.example.ui.screens.SampleTelemetryGenerators
import com.example.ui.viewmodel.HealthHubViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import android.os.Looper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AiSnapAndSheetSyncBugFixTest {

    private fun awaitCondition(timeoutMs: Long = 3000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) return
            Thread.sleep(25)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun editingPhotoTitleReprocessesNutritionInsteadOfKeepingOldMacros() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = AppDatabase.buildInMemory(app)
        val repo = HealthHubRepository(database = db)
        val vm = HealthHubViewModel(app, repo, GeminiService())
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        // 1. User sends/selects a photo directly into HealthHub -> initial AI estimate (Salmon Bowl: 540 kcal, 42g P)
        val photo = SampleTelemetryGenerators.generateNutritionSample()
        vm.onImageSelected(photo)
        awaitCondition { !vm.aiSnapForm.value.isAnalyzing && vm.aiSnapForm.value.calories.isNotBlank() }

        val initialCalories = vm.aiSnapForm.value.calories.toIntOrNull() ?: 0
        val initialProtein = vm.aiSnapForm.value.protein.toDoubleOrNull() ?: 0.0
        assertEquals(540, initialCalories)
        assertEquals(42.0, initialProtein, 0.1)
        assertFalse(vm.aiSnapForm.value.hasUnprocessedTitleChange)

        // 2. User edits the photo title to a completely different item ("น้ำเก๊กฮวย (Chrysanthemum Tea)")
        val newTitle = "น้ำเก๊กฮวย (Chrysanthemum Tea)"
        vm.updateAiFormField(title = newTitle)
        assertTrue(vm.aiSnapForm.value.hasUnprocessedTitleChange)

        // 3. Re-analyzing (either via dedicated title re-analysis or top Analyze button) must preserve new title
        //    and recalculate nutrition for Chrysanthemum Tea instead of reverting to 540 kcal Salmon Bowl!
        vm.reanalyzeNutritionFromTitle()
        awaitCondition { !vm.aiSnapForm.value.isAnalyzing && !vm.aiSnapForm.value.hasUnprocessedTitleChange }

        val updatedForm = vm.aiSnapForm.value
        assertEquals(newTitle, updatedForm.title)
        assertFalse(updatedForm.hasUnprocessedTitleChange)
        val newCalories = updatedForm.calories.toIntOrNull() ?: 0
        val newProtein = updatedForm.protein.toDoubleOrNull() ?: -1.0
        assertNotEquals(540, newCalories)
        assertTrue("Expected drink calories < 200, got $newCalories", newCalories in 10..180)
        assertTrue("Expected drink protein <= 2g, got $newProtein", newProtein <= 2.0)

        db.close()
    }

    @Test
    fun savingImmediatelyAfterTitleEditRecalculatesNutritionBeforePersisting() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = AppDatabase.buildInMemory(app)
        val repo = HealthHubRepository(database = db)
        val vm = HealthHubViewModel(app, repo, GeminiService())
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        vm.selectDate("2026-12-13")
        val photo = SampleTelemetryGenerators.generateNutritionSample()
        vm.onImageSelected(photo)
        awaitCondition { !vm.aiSnapForm.value.isAnalyzing && vm.aiSnapForm.value.calories.isNotBlank() }

        assertEquals("540", vm.aiSnapForm.value.calories)

        // User edits title to "น้ำเก๊กฮวยไม่หวาน" and immediately taps Save before debounce completes
        vm.updateAiFormField(title = "น้ำเก๊กฮวยไม่หวาน")
        assertTrue(vm.aiSnapForm.value.hasUnprocessedTitleChange)

        vm.saveAiSnapToDatabaseAndSync()
        awaitCondition {
            runBlocking { repo.getMealsForDate("2026-12-13").first().any { it.name == "น้ำเก๊กฮวยไม่หวาน" } }
        }

        val savedMeals = repo.getMealsForDate("2026-12-13").first()
        val saved = savedMeals.first { it.name == "น้ำเก๊กฮวยไม่หวาน" }
        assertNotEquals("Stale 540 kcal should not be saved after title edit", 540, saved.calories)
        assertTrue("Unsweetened chrysanthemum tea should be <= 60 kcal, got ${saved.calories}", saved.calories <= 60)

        db.close()
    }

    @Test
    fun buildMealGasPayloadMatchesHealthSyncHubV64SchemaAndValidatesResponses() {
        val meal = NutritionEntryEntity(
            id = 205910L,
            date = "2026-12-13",
            mealType = "Lunch",
            name = "ข้าวปลากะพงราดซอสน้ำปลาและไข่เจียว",
            calories = 520,
            proteinG = 28.0,
            carbsG = 48.0,
            fatG = 24.0,
            sodiumMg = 1250,
            sugarG = 3.5,
            fiberG = 2.0,
            note = ""
        )

        val payload = GoogleAppsScriptService.buildMealGasPayload(meal)
        assertEquals("13/12/2026", payload.getString("date"))
        assertEquals("มื้อกลางวัน", payload.getString("meal"))

        // Critical: Health Sync Hub v6.4 doPost reads payload.nutrition (2D array with >= 11 elements ending in non-numeric note)
        val nutritionRows = payload.getJSONArray("nutrition")
        assertEquals(1, nutritionRows.length())
        val row = nutritionRows.getJSONArray(0)
        assertEquals(11, row.length())
        assertEquals("13/12/2026", row.getString(0))
        assertEquals("มื้อกลางวัน", row.getString(1))
        assertEquals("ข้าวปลากะพงราดซอสน้ำปลาและไข่เจียว", row.getString(2))
        assertEquals(520, row.getInt(3))
        assertEquals(28.0, row.getDouble(4), 0.01)
        assertEquals(48.0, row.getDouble(5), 0.01)
        assertEquals(24.0, row.getDouble(6), 0.01)
        assertEquals(3.5, row.getDouble(7), 0.01)
        assertEquals(2.0, row.getDouble(8), 0.01)
        assertEquals(1250, row.getInt(9))
        assertEquals("-", row.getString(10))

        // Placeholder URL & HTML error response guards
        assertTrue(GoogleAppsScriptService.isPlaceholderGasUrl(""))
        assertTrue(GoogleAppsScriptService.isPlaceholderGasUrl(HealthConstants.DEFAULT_GAS_URL))
        assertFalse(GoogleAppsScriptService.isPlaceholderGasUrl("https://script.google.com/macros/s/AKfycbRealDeploymentId1234567890/exec"))

        assertFalse(GoogleAppsScriptService.isValidGasWriteResponse(200, "<!DOCTYPE html><html>Error</html>"))
        assertFalse(GoogleAppsScriptService.isValidGasWriteResponse(200, "❌ Error: Exception"))
        assertTrue(
            GoogleAppsScriptService.isValidGasWriteResponse(
                200,
                """{"status":"ok","logs":["🥗 NUTRITION: บันทึก/อัปเดต 1 รายการ (55 คอลัมน์)"]}"""
            )
        )

        // Guard extractSpreadsheetId against accidental GAS URL paste
        assertEquals(
            HealthConstants.DEFAULT_SPREADSHEET_ID,
            GoogleAppsScriptService.extractSpreadsheetId("https://script.google.com/macros/s/AKfycb12345678901234567890/exec")
        )
        assertEquals(
            HealthConstants.DEFAULT_SPREADSHEET_ID,
            GoogleAppsScriptService.extractSpreadsheetId("AKfycb1234567890123456789012345")
        )
    }
}
