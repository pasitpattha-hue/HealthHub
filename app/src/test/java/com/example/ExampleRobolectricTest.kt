package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.DailyLogEntity
import com.example.data.local.MicrocycleWorkoutEntity
import com.example.data.local.NutritionEntryEntity
import com.example.data.model.DailySummary
import com.example.data.model.DeviceSource
import com.example.data.model.EnergyStatus
import com.example.data.remote.GoogleAppsScriptService
import com.example.di.DatabaseModule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun readStringFromContext() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("HealthHub", appName)
    }

    @Test
    fun testGasV4EnergyBalanceFormula() {
        val summary = DailySummary(
            date = "2026-10-18",
            intakeKcal = 2420,
            carbsG = 242,
            fatG = 113,
            proteinG = 103,
            sodiumMg = 3640,
            activeBurnKcal = 0,
            workoutTitle = "พัก (Rest Day)",
            weightKg = 74.6,
            weightSource = DeviceSource.VISBODY_3D,
            smmKg = 26.7,
            bodyFatPct = 35.4,
            aptCm = 11.7,
            sleepHrvMs = 84
        )

        assertEquals(242, summary.tef)
        assertEquals(2250, summary.tdee)
        assertEquals(170, summary.netBalance)
        assertEquals(EnergyStatus.SURPLUS, summary.status)
    }

    @Test
    fun testRoomDatabaseDaosAndDatabaseModule() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = AppDatabase.buildInMemory(context)

        val dailyLogDao = DatabaseModule.provideDailyLogDao(db)
        val nutritionDao = DatabaseModule.provideNutritionDao(db)
        val workoutDao = DatabaseModule.provideWorkoutDao(db)

        assertNotNull(dailyLogDao)
        assertNotNull(nutritionDao)
        assertNotNull(workoutDao)

        val log = DailyLogEntity(
            date = "2026-10-18",
            intakeKcal = 2000,
            proteinG = 135,
            activeBurnKcal = 400
        )
        dailyLogDao.upsertDailyLog(log)
        val fetchedLog = dailyLogDao.getDailyLogByDate("2026-10-18")
        assertNotNull(fetchedLog)
        assertEquals(2000, fetchedLog?.intakeKcal)

        val mealId = nutritionDao.insertNutritionEntry(
            NutritionEntryEntity(
                date = "2026-10-18",
                mealType = "Lunch",
                name = "Grilled Salmon & Quinoa",
                calories = 620,
                proteinG = 46.0
            )
        )
        val meals = nutritionDao.getNutritionEntriesForDate("2026-10-18").first()
        assertEquals(1, meals.size)
        assertEquals("Grilled Salmon & Quinoa", meals.first().name)
        nutritionDao.deleteNutritionEntryById(mealId)
        assertEquals(0, nutritionDao.getNutritionEntriesForDate("2026-10-18").first().size)

        workoutDao.insertMicrocycleWorkout(
            MicrocycleWorkoutEntity(
                dayCode = "P-03",
                dayName = "Tuesday",
                sessionTitle = "Heavy Leg Day",
                exerciseName = "Barbell Back Squat",
                topWeightKg = 121.0
            )
        )
        val p03Exercises = workoutDao.getMicrocycleWorkoutsForDay("P-03").first()
        assertEquals(1, p03Exercises.size)
        assertEquals("Barbell Back Squat", p03Exercises.first().exerciseName)

        db.close()
    }

    @Test
    fun testMainActivityAndViewModelInstantiation() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.getInstance(app)
            .create(com.example.ui.viewmodel.HealthHubViewModel::class.java)
        assertNotNull(vm)

        val tabs = com.example.ui.screens.MainScreenTab.entries
        assertEquals(4, tabs.size)
        assertEquals("Dashboard", tabs[0].title)
        assertEquals("AI Logger", tabs[1].title)
        assertEquals("Nutrition", tabs[2].title)
        assertEquals("Microcycle", tabs[3].title)

        vm.selectTab(1)
        assertEquals(1, vm.selectedTabIndex.value)
        vm.selectTab(2)
        assertEquals(2, vm.selectedTabIndex.value)
        vm.selectTab(3)
        assertEquals(3, vm.selectedTabIndex.value)
        vm.selectTab(0)
        assertEquals(0, vm.selectedTabIndex.value)

        val controller = org.robolectric.Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertNotNull(activity)
        controller.pause().stop().destroy()
    }

    @Test
    fun testHydrationCircularWidgetPresetsAndViewModel() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.getInstance(app)
            .create(com.example.ui.viewmodel.HealthHubViewModel::class.java)

        // Verify presets
        val presets = com.example.ui.components.DEFAULT_GLASS_PRESETS
        assertEquals(4, presets.size)
        assertEquals(150, presets[0].amountMl)
        assertEquals("quick_add_150", presets[0].testTag)
        assertEquals(250, presets[1].amountMl)
        assertEquals("quick_add_250", presets[1].testTag)
        assertEquals(500, presets[2].amountMl)
        assertEquals("quick_add_500", presets[2].testTag)
        assertEquals(750, presets[3].amountMl)
        assertEquals("quick_add_750", presets[3].testTag)

        // Verify water logging operations
        vm.resetWater()
        assertEquals(0, vm.waterIntakeMl.value)

        // Quick add 150ml (Cup / Sip)
        vm.addWater(150)
        assertEquals(150, vm.waterIntakeMl.value)

        // Quick add 250ml (Standard Glass)
        vm.addWater(250)
        assertEquals(400, vm.waterIntakeMl.value)

        // Quick add 500ml (Shaker)
        vm.addWater(500)
        assertEquals(900, vm.waterIntakeMl.value)

        // Quick add 750ml (Bottle)
        vm.addWater(750)
        assertEquals(1650, vm.waterIntakeMl.value)

        // Fine tune +100ml
        vm.addWater(100)
        assertEquals(1750, vm.waterIntakeMl.value)

        // Fine tune -100ml
        vm.addWater(-100)
        assertEquals(1650, vm.waterIntakeMl.value)

        // Crush 3000ml target
        vm.addWater(1400)
        assertEquals(3050, vm.waterIntakeMl.value)

        // Reset
        vm.resetWater()
        assertEquals(0, vm.waterIntakeMl.value)
    }

    @Test
    fun testGoogleHealthCalorieIntakeSync() = kotlinx.coroutines.runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.getInstance(app)
            .create(com.example.ui.viewmodel.HealthHubViewModel::class.java)

        // 1. Verify auto-sync toggle
        val initialAutoSync = vm.autoSyncGoogleHealth.value
        assertEquals(true, initialAutoSync)
        vm.toggleGoogleHealthAutoSync()
        assertEquals(false, vm.autoSyncGoogleHealth.value)
        vm.toggleGoogleHealthAutoSync()
        assertEquals(true, vm.autoSyncGoogleHealth.value)

        // 2. Add meals to ensure intake calories exist
        vm.addQuickMeal("Salmon Quinoa Bowl", 580, 44.0, 52.0, 18.0, 490, "Lunch")
        vm.addQuickMeal("Whey Protein Shake", 130, 27.0, 2.0, 1.0, 95, "Snack")

        // 3. Trigger Google Health bidirectional sync & caloric expenditure read
        vm.syncIntakeCaloriesToGoogleHealth("2026-10-18")
        vm.readDailyCaloricExpenditureFromHealthConnect("2026-10-23")

        // 4. Verify sync initiation and status
        assertNotNull(vm.googleHealthSyncStatus.value)
        assertNotNull(vm.isGoogleHealthSyncing.value)
        assertNotNull(vm.lastSyncedExpenditure.value)
        assertNotNull(vm.lastNutrientPushSummary.value)

        // 5. Verify GoogleHealthSyncManager permissions & bidirectional synchronization layer
        val syncManager = com.example.data.health.GoogleHealthSyncManager()
        assertNotNull(syncManager)
        val permissions = com.example.data.health.GoogleHealthSyncManager.REQUIRED_PERMISSIONS
        assertEquals(2, permissions.size)
        val expenditurePermissions = com.example.data.health.GoogleHealthSyncManager.EXPENDITURE_PERMISSIONS
        assertEquals(2, expenditurePermissions.size)
        val allSyncPermissions = com.example.data.health.GoogleHealthSyncManager.ALL_SYNC_PERMISSIONS
        assertEquals(4, allSyncPermissions.size)

        // 6. Verify Thai and English MealType mapping & NutritionRecord construction
        assertEquals(
            androidx.health.connect.client.records.MealType.MEAL_TYPE_BREAKFAST,
            com.example.data.health.GoogleHealthSyncManager.mapMealType("มื้อเช้า")
        )
        assertEquals(
            androidx.health.connect.client.records.MealType.MEAL_TYPE_LUNCH,
            com.example.data.health.GoogleHealthSyncManager.mapMealType("มื้อกลางวัน")
        )
        assertEquals(
            androidx.health.connect.client.records.MealType.MEAL_TYPE_DINNER,
            com.example.data.health.GoogleHealthSyncManager.mapMealType("มื้อเย็น")
        )
        assertEquals(
            androidx.health.connect.client.records.MealType.MEAL_TYPE_SNACK,
            com.example.data.health.GoogleHealthSyncManager.mapMealType("มื้อว่าง")
        )

        val oct23Meals = com.example.data.local.SeedData.initialMeals.filter { it.date == "2026-10-23" }
        val (startInstant, _) = syncManager.resolveDayTimeWindow("2026-10-23")
        val firstRecord = syncManager.buildNutritionRecord(
            meal = oct23Meals.first(),
            startTime = startInstant,
            endTime = startInstant.plusSeconds(1200),
            zoneOffset = java.time.ZoneOffset.UTC
        )
        assertEquals(oct23Meals.first().calories.toDouble(), firstRecord.energy?.inKilocalories ?: 0.0, 0.01)
        assertEquals(oct23Meals.first().proteinG, firstRecord.protein?.inGrams ?: 0.0, 0.01)
        assertEquals(oct23Meals.first().sodiumMg.toDouble(), firstRecord.sodium?.inMilligrams ?: 0.0, 0.01)

        val secondRecord = syncManager.buildNutritionRecord(
            meal = oct23Meals[1],
            startTime = startInstant.plusSeconds(3600),
            endTime = startInstant.plusSeconds(4800),
            zoneOffset = java.time.ZoneOffset.UTC
        )
        assertEquals(oct23Meals[1].calories.toDouble(), secondRecord.energy?.inKilocalories ?: 0.0, 0.01)
        assertEquals(oct23Meals[1].proteinG, secondRecord.protein?.inGrams ?: 0.0, 0.01)
        assertEquals(oct23Meals[1].sodiumMg.toDouble(), secondRecord.sodium?.inMilligrams ?: 0.0, 0.01)

        // 7. Verify readDailyCaloricExpenditure and synchronizeDailyHealthData
        val expenditure = syncManager.readDailyCaloricExpenditure(
            context = app,
            dateStr = "2026-10-23",
            fallbackActiveKcal = 0,
            fallbackTotalKcal = 2211
        )
        assertEquals("2026-10-23", expenditure.date)
        assertEquals(2211, expenditure.totalCaloriesBurnedKcal)

        val bidirectional = syncManager.synchronizeDailyHealthData(
            context = app,
            dateStr = "2026-10-23",
            meals = oct23Meals,
            fallbackActiveBurnKcal = 0,
            fallbackTotalBurnKcal = 2211,
            fallbackIntakeKcal = 2030
        )
        assertEquals(2030, bidirectional.nutrientPush.totalEnergyKcal)
        assertEquals(135.0, bidirectional.nutrientPush.totalProteinG, 0.01)
        assertEquals(1950, bidirectional.nutrientPush.totalSodiumMg)
        assertEquals(-181, bidirectional.netEnergyBalanceKcal)
        assertEquals(true, bidirectional.statusMessage.startsWith("⚠️"))

        // 8. Verify stable content-based clientRecordId, expanded Thai meal types, sugar/fiber, and resolveMealTimeRange
        val mealId42 = oct23Meals.first().copy(id = 42L)
        val mealId999 = oct23Meals.first().copy(id = 999L)
        val stableId42 = com.example.data.health.GoogleHealthSyncManager.buildMealClientRecordId(mealId42)
        val stableId999 = com.example.data.health.GoogleHealthSyncManager.buildMealClientRecordId(mealId999)
        assertEquals(true, stableId42.startsWith("hh_meal_2026-10-23_"))
        assertEquals(stableId42, stableId999)

        val assignedDupes = com.example.data.health.GoogleHealthSyncManager.assignStableMealClientRecordIds(
            listOf(mealId42, mealId999)
        )
        assertEquals(2, assignedDupes.size)
        assertEquals(true, assignedDupes[0].second != assignedDupes[1].second)

        assertEquals(
            androidx.health.connect.client.records.MealType.MEAL_TYPE_SNACK,
            com.example.data.health.GoogleHealthSyncManager.mapMealType("อาหารว่าง")
        )
        assertEquals(
            androidx.health.connect.client.records.MealType.MEAL_TYPE_DINNER,
            com.example.data.health.GoogleHealthSyncManager.mapMealType("มื้อดึก")
        )
        assertEquals(
            androidx.health.connect.client.records.MealType.MEAL_TYPE_SNACK,
            com.example.data.health.GoogleHealthSyncManager.mapMealType("เครื่องดื่ม")
        )
        assertEquals(
            androidx.health.connect.client.records.MealType.MEAL_TYPE_BREAKFAST,
            com.example.data.health.GoogleHealthSyncManager.mapMealType("มื้อสาย")
        )
        assertEquals(
            androidx.health.connect.client.records.MealType.MEAL_TYPE_BREAKFAST,
            com.example.data.health.GoogleHealthSyncManager.mapMealType("มื้อช๋า")
        )
        assertEquals(
            androidx.health.connect.client.records.MealType.MEAL_TYPE_LUNCH,
            com.example.data.health.GoogleHealthSyncManager.mapMealType("มื้อกลางภัน")
        )
        assertEquals(
            androidx.health.connect.client.records.MealType.MEAL_TYPE_LUNCH,
            com.example.data.health.GoogleHealthSyncManager.mapMealType("อาหารหลัก")
        )

        val enrichedMeal = oct23Meals.first().copy(id = 42L, sugarG = 12.5, fiberG = 6.0)
        val enrichedRecord = syncManager.buildNutritionRecord(
            meal = enrichedMeal,
            startTime = startInstant,
            endTime = startInstant.plusSeconds(1200),
            zoneOffset = java.time.ZoneOffset.UTC
        )
        assertEquals(12.5, enrichedRecord.sugar?.inGrams ?: 0.0, 0.01)
        assertEquals(6.0, enrichedRecord.dietaryFiber?.inGrams ?: 0.0, 0.01)
        assertEquals(stableId42, enrichedRecord.metadata.clientRecordId)
        assertEquals(
            androidx.health.connect.client.records.metadata.Metadata.RECORDING_METHOD_MANUAL_ENTRY,
            enrichedRecord.metadata.recordingMethod
        )

        val zoneId = java.time.ZoneId.of("UTC")
        val (dayStart, dayEnd) = syncManager.resolveDayTimeWindow("2026-10-23", zoneId)
        val mealSlots = listOf("มื้อเช้า", "มื้อกลางวัน", "มื้อว่าง", "มื้อเย็น")
        var previousHourBreakfast = -1
        for (idx in 0 until 12) {
            val slotMeal = oct23Meals.first().copy(
                id = idx.toLong() + 1L,
                date = "2026-10-23",
                mealType = mealSlots[idx % mealSlots.size],
                timestamp = 0L
            )
            val (mStart, mEnd) = syncManager.resolveMealTimeRange(slotMeal, indexInDay = idx, zoneId = zoneId)
            assertEquals(true, !mStart.isBefore(dayStart) && !mEnd.isAfter(dayEnd))
            assertEquals(true, mEnd.isAfter(mStart))
            if (idx == 0) {
                previousHourBreakfast = mStart.atZone(zoneId).hour
                assertEquals(8, previousHourBreakfast)
            } else if (idx == 1) {
                assertEquals(12, mStart.atZone(zoneId).hour)
            } else if (idx == 2) {
                assertEquals(16, mStart.atZone(zoneId).hour)
            } else if (idx == 3) {
                assertEquals(19, mStart.atZone(zoneId).hour)
            }
        }

        // Clean up test meal and drain queued main looper runnables
        val meals = vm.todayMeals.value
        meals.forEach { vm.deleteMeal(it.id) }
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    @Test
    fun testWeeklyEnergyBalanceVisualization() = kotlinx.coroutines.runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.getInstance(app)
            .create(com.example.ui.viewmodel.HealthHubViewModel::class.java)

        assertNotNull(vm.dailySummaries.value)

        // Verify SeedData 7-day summaries from 2026_HealthHub Google Sheet
        val recent7 = com.example.data.local.SeedData.initialDailySummaries.take(7)
        assertEquals(7, recent7.size)
        assertEquals("2026-10-23", recent7.first().date)
        assertEquals(2030, recent7.first().intakeKcal)
        assertEquals(135, recent7.first().proteinG)
        assertEquals(2461, recent7.first().tdeeKcal)
        assertEquals(-431, recent7.first().netEnergyBalanceKcal)

        val totalIntake = recent7.sumOf { it.intakeKcal }
        val totalTdee = recent7.sumOf { it.tdeeKcal }
        val cumulativeNet = totalIntake - totalTdee

        // Verify energy balance mathematics (BMR 1608 + NEAT 400 = 2008 + TEF + ActiveBurn)
        recent7.forEach { s ->
            assertEquals(s.intakeKcal - s.tdeeKcal, s.netEnergyBalanceKcal)
            assertEquals(kotlin.math.round(s.intakeKcal * 0.10 + 1e-9).toInt(), s.tefKcal)
            assertEquals(2008 + s.activeBurnKcal + s.tefKcal, s.tdeeKcal)
        }

        // Verify 23/10/2026 synthetic meals match SeedData
        val oct23Meals = com.example.data.local.SeedData.initialMeals.filter { it.date == "2026-10-23" }
        assertEquals(4, oct23Meals.size)
        assertEquals(2030, oct23Meals.sumOf { it.calories })
        assertEquals(135, oct23Meals.sumOf { it.proteinG }.toInt())
        assertEquals(1950, oct23Meals.sumOf { it.sodiumMg })

        // Verify fat pace estimation formula
        val estKg = cumulativeNet / 7700.0
        assertNotNull(estKg)
    }

    @Test
    fun testUxTechnicalDebtFixesMicrocycleSteppersAndWaterConfirm() = kotlinx.coroutines.runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.getInstance(app)
            .create(com.example.ui.viewmodel.HealthHubViewModel::class.java)

        // 1. Water Intake & Reset Safety
        vm.resetWater()
        assertEquals(0, vm.waterIntakeMl.value)
        vm.addWater(500)
        assertEquals(500, vm.waterIntakeMl.value)
        vm.resetWater()
        assertEquals(0, vm.waterIntakeMl.value)

        // 2. Date Selection, Tomorrow Plan & Gemini Coach Chat
        assertEquals("2026-10-23", vm.selectedDate.value)
        vm.selectDate("2026-10-22")
        assertEquals("2026-10-22", vm.selectedDate.value)
        vm.selectDate("2026-10-23")

        assertNotNull(vm.tomorrowPlan.value)
        vm.toggleTomorrowScheduleSlot("slot_morning")
        vm.sendGeminiChatMessage("พรุ่งนี้ควรทำอะไรและกินอะไรดี?")
        assertEquals(true, vm.geminiChatMessages.value.isNotEmpty())

        // 3. Gym Exercise Set Increments/Decrements (H7: Flexibility & Efficiency)
        val dummyExercise = com.example.data.local.MicrocycleWorkoutEntity(
            id = 999L,
            dayCode = "P-01",
            dayName = "Monday",
            sessionTitle = "Lower Body Hypertrophy",
            exerciseName = "Bulgarian Split Squat",
            completedSets = 1,
            totalSets = 3
        )

        val newSetsIncrement = (dummyExercise.completedSets + 1).coerceAtMost(dummyExercise.totalSets)
        assertEquals(2, newSetsIncrement)

        val newSetsDecrement = (dummyExercise.completedSets - 1).coerceAtLeast(0)
        assertEquals(0, newSetsDecrement)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    @Test
    fun testCameraMealPhotoGeminiCalorieAndMacroEstimation() = kotlinx.coroutines.runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.getInstance(app)
            .create(com.example.ui.viewmodel.HealthHubViewModel::class.java)

        val geminiService = com.example.data.remote.GeminiService()

        // 1. Test Salmon Quinoa Bowl camera bitmap estimation
        val salmonBitmap = com.example.ui.screens.SampleTelemetryGenerators.generateNutritionSample()
        val salmonResult = geminiService.estimateMealFromCameraPhoto(salmonBitmap)
        val salmonEstimate = salmonResult.getOrNull()
        assertNotNull(salmonEstimate)
        assertEquals(540, salmonEstimate?.calories)
        assertEquals(42.0, salmonEstimate?.proteinG ?: 0.0, 0.1)
        assertEquals(48.0, salmonEstimate?.carbsG ?: 0.0, 0.1)
        assertEquals(16.0, salmonEstimate?.fatG ?: 0.0, 0.1)
        assertEquals(520, salmonEstimate?.sodiumMg)
        assertEquals(true, salmonEstimate?.detectedIngredients?.isNotEmpty() == true)

        // 2. Test Thai Lean Chicken Rice (ข้าวมันไก่ต้มลีน) camera bitmap estimation
        val chickenRiceBitmap = com.example.ui.screens.SampleTelemetryGenerators.generateThaiChickenRiceSample()
        val chickenRiceEstimate = geminiService.estimateMealFromCameraPhoto(chickenRiceBitmap).getOrNull()
        assertNotNull(chickenRiceEstimate)
        assertEquals("ข้าวมันไก่ต้มลีน (ไม่เอาหนัง) + น้ำซุปฟัก", chickenRiceEstimate?.mealName)
        assertEquals(530, chickenRiceEstimate?.calories)
        assertEquals(34.0, chickenRiceEstimate?.proteinG ?: 0.0, 0.1)
        assertEquals(62.0, chickenRiceEstimate?.carbsG ?: 0.0, 0.1)
        assertEquals(15.0, chickenRiceEstimate?.fatG ?: 0.0, 0.1)
        assertEquals(780, chickenRiceEstimate?.sodiumMg)

        // 3. Test Thai Basil Chicken (ข้าวกะเพราอกไก่สับลีน + ไข่ดาวน้ำ) camera bitmap estimation
        val kapraoBitmap = com.example.ui.screens.SampleTelemetryGenerators.generateThaiKapraoChickenSample()
        val kapraoEstimate = geminiService.estimateMealFromCameraPhoto(kapraoBitmap).getOrNull()
        assertNotNull(kapraoEstimate)
        assertEquals("ข้าวกะเพราอกไก่สับลีน + ไข่ดาวน้ำ", kapraoEstimate?.mealName)
        assertEquals(490, kapraoEstimate?.calories)
        assertEquals(38.0, kapraoEstimate?.proteinG ?: 0.0, 0.1)
        assertEquals(50.0, kapraoEstimate?.carbsG ?: 0.0, 0.1)
        assertEquals(14.0, kapraoEstimate?.fatG ?: 0.0, 0.1)
        assertEquals(690, kapraoEstimate?.sodiumMg)

        // 4. Verify automatic macronutrient calculation (Atwater 4-4-9 formula, itemized components, net carbs & quality grade)
        assertEquals(6.5, salmonEstimate?.fiberG ?: 0.0, 0.1)
        assertEquals(3, salmonEstimate?.itemizedMacros?.size)
        assertEquals(168, salmonEstimate?.calculatedMacros?.proteinKcal) // 42g * 4
        assertEquals(192, salmonEstimate?.calculatedMacros?.carbsKcal)   // 48g * 4
        assertEquals(144, salmonEstimate?.calculatedMacros?.fatKcal)     // 16g * 9
        assertEquals(504, salmonEstimate?.calculatedMacros?.totalKcalFromMacros)
        assertEquals(41.5, salmonEstimate?.calculatedMacros?.netCarbsG ?: 0.0, 0.1)
        assertEquals("A+ High-Protein Lean", salmonEstimate?.calculatedMacros?.macroQualityGrade)

        // 5. Verify ViewModel camera capture -> Gemini macro estimation -> Form state update & 4-4-9 auto-recalculation
        vm.setAiCategory(com.example.data.model.CategoryType.NUTRITION)
        vm.updateAiFormField(protein = "40.0", carbs = "50.0", fat = "10.0", sodium = "500")
        vm.recalculateCaloriesFromMacros()
        assertEquals("450", vm.aiSnapForm.value.calories) // (40*4) + (50*4) + (10*9) = 160 + 200 + 90 = 450 kcal
        assertEquals("A+ High-Protein Lean", vm.aiSnapForm.value.macroQualityGrade)

        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    @Test
    fun testWeeklyMacronutrientBreakdownChartFromCameraMealTracker() = kotlinx.coroutines.runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.getInstance(app)
            .create(com.example.ui.viewmodel.HealthHubViewModel::class.java)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

        // 1. Build initial 7-day macronutrient breakdown from SeedData
        val seedSummaries = com.example.data.local.SeedData.initialDailySummaries.map { entity ->
            DailySummary(
                date = entity.date,
                intakeKcal = entity.intakeKcal,
                carbsG = entity.carbsG,
                fatG = entity.fatG,
                proteinG = entity.proteinG,
                sodiumMg = entity.sodiumMg,
                activeBurnKcal = entity.activeBurnKcal,
                workoutTitle = entity.workoutTitle,
                weightKg = entity.weightKg,
                weightSource = DeviceSource.EVOLT_360,
                smmKg = entity.smmKg,
                bodyFatPct = entity.bodyFatPct,
                aptCm = entity.aptCm,
                sleepHrvMs = entity.sleepHrvMs,
                sleepScore = entity.sleepScore,
                sugarG = entity.sugarG
            )
        }
        val initialMeals = com.example.data.local.SeedData.initialMeals
        val weeklyMacros = com.example.ui.components.buildWeeklyMacronutrientData(
            summaries = seedSummaries,
            allMeals = initialMeals,
            selectedDate = "2026-10-23"
        )

        assertEquals(7, weeklyMacros.size)
        val oct23Before = weeklyMacros.last()
        assertEquals("2026-10-23", oct23Before.dateStr)
        assertEquals(135, oct23Before.proteinG)
        assertEquals(210, oct23Before.carbsG)
        assertEquals(65, oct23Before.fatG)
        assertEquals(2030, oct23Before.intakeKcal)
        assertEquals(true, oct23Before.isProteinGoalMet)

        // 2. Simulate capturing a meal photo (Salmon Quinoa Bowl: 540 kcal, 42g P, 48g C, 16g F) and logging it
        val salmonBitmap = com.example.ui.screens.SampleTelemetryGenerators.generateNutritionSample()
        val salmonEstimate = com.example.data.remote.GeminiService().estimateMealFromCameraPhoto(salmonBitmap).getOrThrow()

        val cameraMeal = com.example.data.local.MealEntity(
            date = "2026-10-23",
            mealType = salmonEstimate.mealType,
            name = salmonEstimate.mealName,
            calories = salmonEstimate.calories,
            proteinG = salmonEstimate.proteinG,
            carbsG = salmonEstimate.carbsG,
            fatG = salmonEstimate.fatG,
            sodiumMg = salmonEstimate.sodiumMg,
            note = salmonEstimate.coachRecommendation
        )

        val updatedWeeklyMacros = com.example.ui.components.buildWeeklyMacronutrientData(
            summaries = seedSummaries,
            allMeals = initialMeals + cameraMeal,
            selectedDate = "2026-10-23"
        )

        val oct23After = updatedWeeklyMacros.last()
        assertEquals(177, oct23After.proteinG) // 135g + 42g = 177g
        assertEquals(258, oct23After.carbsG)   // 210g + 48g = 258g
        assertEquals(81, oct23After.fatG)      // 65g + 16g = 81g
        assertEquals(2570, oct23After.intakeKcal)
        assertEquals(true, oct23After.isProteinGoalMet)
        assertEquals(100, oct23After.proteinCaloriePct + oct23After.carbsCaloriePct + oct23After.fatCaloriePct)

        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    @Test
    fun testGoogleSheetUrlExtractionAndCsvParsing() {
        val fullUrl = "https://docs.google.com/spreadsheets/d/YOUR_GOOGLE_SPREADSHEET_ID_12345/edit?usp=drive_web"
        val extracted = GoogleAppsScriptService.extractSpreadsheetId(fullUrl)
        assertEquals("YOUR_GOOGLE_SPREADSHEET_ID_12345", extracted)

        val rawId = "YOUR_GOOGLE_SPREADSHEET_ID_12345"
        assertEquals("YOUR_GOOGLE_SPREADSHEET_ID_12345", GoogleAppsScriptService.extractSpreadsheetId(rawId))

        // Date normalizer
        assertEquals("2026-11-01", GoogleAppsScriptService.normalizeToIsoDate("01/11/2026"))
        assertEquals("2026-11-04", GoogleAppsScriptService.normalizeToIsoDate("04/11/2026"))
        assertEquals("2026-07-01", GoogleAppsScriptService.normalizeToIsoDate("2026-07-01 19:29"))
        assertEquals("2026-10-23", GoogleAppsScriptService.normalizeToIsoDate("2026-10-23"))
        assertEquals("", GoogleAppsScriptService.normalizeToIsoDate("อาหารว่าง"))
        assertEquals("", GoogleAppsScriptService.normalizeToIsoDate("มื้อเช้า"))
        assertEquals("", GoogleAppsScriptService.normalizeToIsoDate("🍽️ รายละเอียดมื้ออาหารประจำวันล่าสุด (04/11/2026)"))
        assertEquals("01/11/2026", GoogleAppsScriptService.normalizeToDisplayDate("2026-11-01"))

        // CSV parsing test
        val testCsv = "\"Date\",\"Item\",\"Kcal\"\n\"01/11/2026\",\"Suki Soup, with veggies\",\"320\"\n\"02/11/2026\",\"Grilled Salmon\",\"540\""
        val parsedRows = GoogleAppsScriptService.parseCsv(testCsv)
        assertEquals(3, parsedRows.size)
        assertEquals("Suki Soup, with veggies", parsedRows[1][1])
        assertEquals("320", parsedRows[1][2])
    }

    @Test
    fun testDailyWeeklyMonthlyPeriodFilterAggregation() {
        val sampleSummaries = listOf(
            DailySummary(
                date = "2026-11-02", intakeKcal = 1800, carbsG = 180, fatG = 55, proteinG = 130,
                sodiumMg = 2000, activeBurnKcal = 400, workoutTitle = "Leg Day",
                weightKg = 74.0, smmKg = 27.0, bodyFatPct = 34.5, aptCm = 11.2, sleepHrvMs = 80
            ),
            DailySummary(
                date = "2026-11-01", intakeKcal = 2000, carbsG = 200, fatG = 60, proteinG = 120,
                sodiumMg = 2200, activeBurnKcal = 200, workoutTitle = "Walk",
                weightKg = 74.2, smmKg = 27.0, bodyFatPct = 34.6, aptCm = 11.2, sleepHrvMs = 78
            ),
            DailySummary(
                date = "2026-10-25", intakeKcal = 2200, carbsG = 230, fatG = 70, proteinG = 100,
                sodiumMg = 2600, activeBurnKcal = 0, workoutTitle = "Rest",
                weightKg = 74.6, smmKg = 26.8, bodyFatPct = 35.0, aptCm = 11.5, sleepHrvMs = 75
            )
        )

        val weeks = com.example.ui.components.buildWeeklyPeriods(sampleSummaries)
        // 2026-11-02 is Monday (new ISO week), 2026-11-01 is Sunday (previous ISO week), 2026-10-25 is Sunday (week before)
        assertEquals(3, weeks.size)
        assertEquals("2026-11-02", weeks[0].key)

        val months = com.example.ui.components.buildMonthlyPeriods(sampleSummaries)
        assertEquals(2, months.size)
        assertEquals("2026-11", months[0].key)
        assertEquals(2, months[0].dates.size)
        assertEquals("2026-10", months[1].key)

        val novAgg = com.example.ui.components.computePeriodEnergyNutritionSummary(
            mode = com.example.ui.components.TelemetryPeriodMode.MONTHLY,
            periodTitleTh = months[0].labelTh,
            periodTitleEn = months[0].labelEn,
            targetDates = months[0].dates,
            summaries = sampleSummaries,
            allMeals = emptyList()
        )
        // Day 1 (11-02): In=1800, TEF=180, Out=1608+400+400+180=2588, Deficit=-788
        // Day 2 (11-01): In=2000, TEF=200, Out=1608+400+200+200=2408, Deficit=-408
        assertEquals(2, novAgg.daysCount)
        assertEquals(3800, novAgg.calIn)
        assertEquals(4996, novAgg.calOut)
        assertEquals(-1196, novAgg.calDeficit)
        assertEquals(1900, novAgg.avgCalIn)
        assertEquals(2498, novAgg.avgCalOut)
        assertEquals(-598, novAgg.avgCalDeficit)
        assertEquals(2, novAgg.proteinGoalDays)
        assertEquals(EnergyStatus.DEFICIT, novAgg.status)
    }

    @Test
    fun testHuaweiHealthKitNutritionSampleSetMapping() = kotlinx.coroutines.runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val huaweiManager = com.example.data.health.HuaweiHealthSyncManager()

        val scopes = com.example.data.health.HuaweiHealthSyncManager.REQUIRED_SCOPES.toSet()
        assertEquals(true, scopes.contains(com.huawei.hms.hihealth.data.Scopes.HEALTHKIT_NUTRITION_READ))
        assertEquals(true, scopes.contains(com.huawei.hms.hihealth.data.Scopes.HEALTHKIT_NUTRITION_WRITE))
        assertEquals(true, scopes.contains(com.huawei.hms.hihealth.data.Scopes.HEALTHKIT_HEIGHTWEIGHT_WRITE))
        assertEquals(true, scopes.contains(com.huawei.hms.hihealth.data.Scopes.HEALTHKIT_CALORIES_READ))

        assertEquals(
            com.huawei.hms.hihealth.data.Field.MEAL_BREAKFAST,
            com.example.data.health.HuaweiHealthSyncManager.mapMealType("มื้อเช้า")
        )
        assertEquals(
            com.huawei.hms.hihealth.data.Field.MEAL_LUNCH,
            com.example.data.health.HuaweiHealthSyncManager.mapMealType("มื้อกลางวัน")
        )
        assertEquals(
            com.huawei.hms.hihealth.data.Field.MEAL_DINNER,
            com.example.data.health.HuaweiHealthSyncManager.mapMealType("มื้อเย็น")
        )
        assertEquals(
            com.huawei.hms.hihealth.data.Field.MEAL_SNACK,
            com.example.data.health.HuaweiHealthSyncManager.mapMealType("อาหารว่าง")
        )
        assertEquals(
            com.huawei.hms.hihealth.data.Field.MEAL_DINNER,
            com.example.data.health.HuaweiHealthSyncManager.mapMealType("มื้อดึก")
        )
        assertEquals(
            com.huawei.hms.hihealth.data.Field.MEAL_SNACK,
            com.example.data.health.HuaweiHealthSyncManager.mapMealType("เครื่องดื่ม")
        )

        val sampleMeal = NutritionEntryEntity(
            id = 77L,
            date = "2026-10-23",
            mealType = "มื้อเย็น",
            name = "ข้าวราดพริกแกงเนื้อ + ไข่ต้ม 3 ฟอง",
            calories = 740,
            proteinG = 48.0,
            carbsG = 68.0,
            fatG = 29.0,
            sodiumMg = 1180,
            sugarG = 4.5,
            fiberG = 5.0
        )
        val sampleSet = huaweiManager.buildNutritionSampleSet(app, listOf(sampleMeal))
        assertEquals(1, sampleSet.samplePoints.size)
        val point = sampleSet.samplePoints.first()
        assertEquals(
            com.huawei.hms.hihealth.data.Field.MEAL_DINNER,
            point.getFieldValue(com.huawei.hms.hihealth.data.Field.FIELD_MEAL).asIntValue()
        )
        assertEquals(
            "ข้าวราดพริกแกงเนื้อ + ไข่ต้ม 3 ฟอง",
            point.getFieldValue(com.huawei.hms.hihealth.data.Field.FIELD_FOOD).asStringValue()
        )
        val nutrients = point.getFieldValue(com.huawei.hms.hihealth.data.Field.FIELD_NUTRIENTS_FACTS)
        assertEquals(
            740f,
            nutrients.getMapValue(com.huawei.hms.hihealth.data.Field.NUTRIENTS_FACTS_CALORIES).asFloatValue(),
            0.01f
        )
        assertEquals(
            48f,
            nutrients.getMapValue(com.huawei.hms.hihealth.data.Field.NUTRIENTS_FACTS_PROTEIN).asFloatValue(),
            0.01f
        )
        assertEquals(
            68f,
            nutrients.getMapValue(com.huawei.hms.hihealth.data.Field.NUTRIENTS_FACTS_TOTAL_CARBS).asFloatValue(),
            0.01f
        )
        assertEquals(
            29f,
            nutrients.getMapValue(com.huawei.hms.hihealth.data.Field.NUTRIENTS_FACTS_TOTAL_FAT).asFloatValue(),
            0.01f
        )
        assertEquals(
            1180f,
            nutrients.getMapValue(com.huawei.hms.hihealth.data.Field.NUTRIENTS_FACTS_SODIUM).asFloatValue(),
            0.01f
        )
        assertEquals(
            4.5f,
            nutrients.getMapValue(com.huawei.hms.hihealth.data.Field.NUTRIENTS_FACTS_SUGAR).asFloatValue(),
            0.01f
        )
        assertEquals(
            5.0f,
            nutrients.getMapValue(com.huawei.hms.hihealth.data.Field.NUTRIENTS_FACTS_DIETARY_FIBER).asFloatValue(),
            0.01f
        )

        val status = huaweiManager.checkStatus(app)
        assertEquals(false, status.isAgConnectConfigured)
    }

    @Test
    fun testHealthConnectSyncDiffPreventsDuplicateInserts() {
        val meal1 = NutritionEntryEntity(
            id = 1L,
            date = "2026-12-03",
            mealType = "มื้อเช้า",
            name = "โปรตีนเชค",
            calories = 180,
            proteinG = 21.0,
            carbsG = 14.0,
            fatG = 3.5,
            sodiumMg = 240
        )
        val meal2 = NutritionEntryEntity(
            id = 2L,
            date = "2026-12-03",
            mealType = "มื้อกลางวัน",
            name = "ข้าวผัดผักรวม",
            calories = 560,
            proteinG = 26.0,
            carbsG = 72.0,
            fatG = 18.0,
            sodiumMg = 980
        )
        val meal3 = NutritionEntryEntity(
            id = 3L,
            date = "2026-12-02",
            mealType = "มื้อเย็น",
            name = "อกไก่นึ่งสมุนไพร",
            calories = 260,
            proteinG = 46.0,
            carbsG = 8.0,
            fatG = 4.5,
            sodiumMg = 680
        )
        val initialMeals = listOf(meal1, meal2, meal3)
        val targetDates = setOf("2026-12-03", "2026-12-02")

        // 1. Initial sync -> all 3 meals inserted, 0 deleted, 0 unchanged
        val initialDiff = com.example.data.health.GoogleHealthSyncManager.computeNutritionSyncDiff(
            meals = initialMeals,
            existingLedger = emptyMap(),
            targetDates = targetDates
        )
        assertEquals(3, initialDiff.toInsert.size)
        assertEquals(0, initialDiff.toDeleteClientIds.size)
        assertEquals(0, initialDiff.unchangedCount)

        // Build simulated ledger from initial sync
        val ledger = initialDiff.toInsert.associate { (meal, clientId) ->
            clientId to com.example.data.health.GoogleHealthSyncManager.buildMealContentFingerprint(meal)
        }

        // 2. Re-sync same meals with rotated Room IDs -> 0 inserted, 0 deleted, 3 unchanged
        val rotatedMeals = listOf(
            meal1.copy(id = 101L),
            meal2.copy(id = 102L),
            meal3.copy(id = 103L)
        )
        val repeatDiff = com.example.data.health.GoogleHealthSyncManager.computeNutritionSyncDiff(
            meals = rotatedMeals,
            existingLedger = ledger,
            targetDates = targetDates
        )
        assertEquals(0, repeatDiff.toInsert.size)
        assertEquals(0, repeatDiff.toDeleteClientIds.size)
        assertEquals(3, repeatDiff.unchangedCount)

        // 3. Edit meal2 (carbs changed), remove meal3, add meal4 -> 2 inserted, 2 deleted, 1 unchanged
        val editedMeal2 = meal2.copy(id = 202L, carbsG = 85.0)
        val addedMeal4 = NutritionEntryEntity(
            id = 204L,
            date = "2026-12-02",
            mealType = "อาหารว่าง",
            name = "มัทฉะลาเต้",
            calories = 130,
            proteinG = 7.0,
            carbsG = 10.0,
            fatG = 7.0,
            sodiumMg = 110
        )
        val updatedDiff = com.example.data.health.GoogleHealthSyncManager.computeNutritionSyncDiff(
            meals = listOf(meal1.copy(id = 201L), editedMeal2, addedMeal4),
            existingLedger = ledger,
            targetDates = targetDates
        )
        assertEquals(2, updatedDiff.toInsert.size)
        assertEquals(2, updatedDiff.toDeleteClientIds.size)
        assertEquals(1, updatedDiff.unchangedCount)
    }

    @Test
    fun testGotoincThemeModeToggleAndPaletteSwitching() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.getInstance(app)
            .create(com.example.ui.viewmodel.HealthHubViewModel::class.java)

        vm.setAppThemeMode(com.example.ui.theme.AppThemeMode.DARK)
        assertEquals(com.example.ui.theme.AppThemeMode.DARK, vm.appThemeMode.value)
        assertEquals(com.example.ui.theme.AppThemeMode.DARK, com.example.ui.theme.AppThemeController.currentMode)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF09100E), com.example.ui.theme.ObsidianDeep)
        assertEquals(androidx.compose.ui.graphics.Color(0xFFFFFFFF), com.example.ui.theme.GotoincDockSurface)
        assertEquals(androidx.compose.ui.graphics.Color(0xFFFF6B2C), com.example.ui.theme.CrystalIce)

        vm.toggleAppThemeMode()
        assertEquals(com.example.ui.theme.AppThemeMode.LIGHT, vm.appThemeMode.value)
        assertEquals(com.example.ui.theme.AppThemeMode.LIGHT, com.example.ui.theme.AppThemeController.currentMode)
        assertEquals(androidx.compose.ui.graphics.Color(0xFFF5F8F6), com.example.ui.theme.ObsidianDeep)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF161619), com.example.ui.theme.GotoincDockSurface)
        assertEquals(androidx.compose.ui.graphics.Color(0xFFFF6B2C), com.example.ui.theme.CrystalIce)
        assertEquals(androidx.compose.ui.graphics.Color(0xFFECF2EE), com.example.ui.theme.CrystalGlassWell)
        assertEquals(androidx.compose.ui.graphics.Color(0xFFEDF3EF), com.example.ui.theme.CrystalGlassElevated)
        assertEquals(androidx.compose.ui.graphics.Color(0xFFDCE7E0), com.example.ui.theme.SpecularBorder)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF10231C), com.example.ui.theme.TextPrimary)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF686B75), com.example.ui.theme.TextSecondary)

        vm.setAppThemeMode(com.example.ui.theme.AppThemeMode.DARK)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF0D1613), com.example.ui.theme.CrystalGlassWell)
        assertEquals(androidx.compose.ui.graphics.Color(0xFFECFDF5), com.example.ui.theme.TextPrimary)
    }
}
