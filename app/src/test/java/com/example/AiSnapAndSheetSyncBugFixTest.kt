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

    @Test
    fun parsesExpandedV64MedicalLabsBodyCompSleepAndWeeklyPlanAccurately() {
        val gas = GoogleAppsScriptService()
        val csvMap = mapOf(
            "🥗 NUTRITION" to """
                วันที่,มื้ออาหาร,เมนูอาหาร,พลังงาน (kcal),โปรตีน (g),คาร์โบไฮเดรต (g),ไขมัน (g),น้ำตาล (g),ใยอาหาร (g),โซเดียม (mg),หมายเหตุ
                13/12/2026,มื้อเช้า,โจ๊กหมูสับไข่ลวก,320,18.7,38.0,9.5,2.0,1.0,850,-
                13/12/2026,มื้อเย็น,อกไก่ย่างและข้าวกล้อง,450,42.9,45.5,8.2,1.5,3.2,620,-
            """.trimIndent(),
            "⚖️ BODYCOMP" to (
                "Date,Source,Weight (kg),Body Fat (%),Body Fat (kg),Skeletal Muscle Mass (kg),Lean Body Mass (kg),Visceral Fat Level," +
                    "C8,C9,C10,Body Water (%),C12,C13,C14,C15,C16,C17,C18,C19,BMR (kcal),C21,C22,C23,Anterior Pelvic Tilt (cm)\n" +
                    "23/11/2026,VISBODY,70.4,19.4,13.7,30.9,56.7,7,-,-,-,56.8,-,-,-,-,-,-,-,-,1610,-,-,-,8.0\n" +
                    "01/12/2026,Huawei Scale 3 BLE,70.05,18.9,13.2,31.0,56.8,6,-,-,-,57.2,-,-,-,-,-,-,-,-,1627,-,-,-,-"
                ),
            "😴 SLEEP" to """
                Date,Bedtime,Wake Up,Total Sleep,Sleep Score,Deep Sleep (min / %),Light,REM,Awake,Cont,Breath,Avg Sleep HR,HRV (ms),SpO2,Resp,Notes
                08/12/2026,00:30,07:36,7h 6m,84,25%,-,-,1,76,96,58,74,97,15,-
                09/12/2026,04:00,06:29,2h 29m,-,-,-,-,-,-,-,-,-,-,-,Nap <3h TruSleep
            """.trimIndent(),
            "📅 WEEKLY_PLAN" to """
                Plan_ID,Day_of_Week,Program_Title,Target_Focus,Key_Sessions
                P-01,วันอาทิตย์,พักผ่อนเต็มที่ (Full Rest Day),Active Recovery,ยืดเหยียด 15 นาที
            """.trimIndent(),
            "🧪 LAB_RESULTS" to (
                "Lab_ID,Date,Collected_DateTime,Received_DateTime,Reported_DateTime,Authorised_DateTime,Printed_DateTime,Hospital_Name," +
                    "Addr,Location_Unit,Room,Dept,Doctor,Patient,Sex,DOB,Age,HN,Lab_Episode,Panel_Name,Acc,Spec,Test_Name,Result,Unit,Flag,Status,Reference_Range,Ref_Min,Ref_Max\n" +
                    "LAB-01,30/11/2026,-,-,-,-,-,Metro General Hospital,-,(MGH) Wellness Unit,-,-,-,-,-,-,-,-,1900,Lipid,-,-,HDL-Cholesterol,36,mg/dL,L,Below reference range,>40,40,-\n" +
                    "LAB-02,30/11/2026,-,-,-,-,-,Metro General Hospital,-,(MGH) Wellness Unit,-,-,-,-,-,-,-,-,1900,Lipid,-,-,LDL Direct,148,mg/dL,H,Above reference range (Borderline high),<130,0,130"
                ),
            "💊 MEDICATIONS" to (
                "Med_ID,Start_Date,End_Date,Visit_ID,Hospital_Name,Prescribing_Doctor,Phase_Setting,Medication_Name,Generic_Active_Ingredient,Dose,Route,Frequency,Duration_Days,Indication_Purpose,Is_Ongoing,Status,Source_File_URL,Notes\n" +
                    "MED-01,13/04/2026,15/04/2026,VIS-01,Mountain Hospital,Dr. B,Discharge Home Med,Tab. GastroDemo,Omeprazole,40 mg,PO (กิน),OD (วันละ 1 ครั้ง),3,Gastric protection,False,Completed,-,Before meal"
                ),
            "🏥 MEDICAL_VISITS" to (
                "Visit_ID,Date,Time,Hospital_Name,Location_Unit,Department,Doctor,HN,Lab_Episode,Patient_Age,Visit_Type,Chief_Complaint_Panel,Key_Findings_Summary,Total_Cost_THB,Claim_Amount_THB,Claim_Status,Attachment_URL,Notes\n" +
                    "VIS-01,30/11/2026,10:25,Metro General Hospital,(MGH) Wellness Unit,Biochemistry,Dr. A,HN1,1900200030,30,Outpatient Checkup,Lipid set,Chol 196 / HDL 36 / LDL 148,0,0,-,-,Annual check"
                ),
            // Simulate Google gviz returning DASHBOARD CSV when 🆘 ICE_PROFILE does not exist
            "🆘 ICE_PROFILE" to """
                ,วันที่,แคลอรี่รับเข้า (kcal),โปรตีน / คาร์บ / ไขมัน (g)
                ,13/12/2026,1905,95.6P / 193.5C / 80.7F
            """.trimIndent()
        )

        val parsed = gas.parseCsvMapToSheetData(csvMap)
        assertEquals(1627, parsed.activeBmrKcal)

        // APT carry-forward: 01/12/2026 Huawei Scale '-' must keep 0.0 on entity and carry forward 8.0 cm in dailyLogs
        val dec13Log = parsed.dailyLogs.first { it.date == "2026-12-13" }
        assertEquals(8.0, dec13Log.aptCm, 0.01)
        assertEquals(62, dec13Log.proteinG) // 18.7 + 42.9 = 61.6 -> rounded to 62

        // Sleep <3h nap must not fabricate 80 score / 85 HRV
        val napSleep = parsed.sleeps.first { it.date == "2026-12-09" }
        assertEquals(0, napSleep.sleepScore)
        assertEquals(0, napSleep.avgHrvMs)

        // Weekly plan P-01 rest day populated
        assertTrue(parsed.gymExercises.any { it.dayCode == "P-01" && it.sessionTitle.contains("Full Rest Day") })

        // 35-col Lab results
        assertEquals(2, parsed.labResults.size)
        assertEquals("HDL-Cholesterol", parsed.labResults[0].metricName)
        assertEquals(36.0, parsed.labResults[0].value, 0.01)
        assertEquals("mg/dL", parsed.labResults[0].unit)
        assertEquals("Metro General Hospital", parsed.labResults[0].facility)
        assertEquals("abnormal", parsed.labResults[0].status)
        assertEquals("borderline", parsed.labResults[1].status)

        // 18-col Medications
        assertEquals(1, parsed.medications.size)
        assertEquals("Tab. GastroDemo (Omeprazole)", parsed.medications[0].name)
        assertEquals("40 mg • PO (กิน)", parsed.medications[0].dosage)
        assertEquals("VIS-01", parsed.medications[0].linkedVisitId)

        // 18-col Medical visits (Lab_Episode 1900200030 must NOT leak into claimAmount!)
        assertEquals(1, parsed.medicalVisits.size)
        assertEquals(0.0, parsed.medicalVisits[0].claimAmount, 0.01)
        assertEquals("none", parsed.medicalVisits[0].insuranceClaimStatus)
        assertEquals("hh_visit_VIS-01", parsed.medicalVisits[0].externalRefId)

        // Missing ICE_PROFILE tab returning DASHBOARD must be rejected (null)
        assertEquals(null, parsed.iceProfile)
    }
}
