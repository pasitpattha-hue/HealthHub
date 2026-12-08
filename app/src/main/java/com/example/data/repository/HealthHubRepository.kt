package com.example.data.repository

import com.example.data.local.AppDatabase
import com.example.data.local.BodyCompEntity
import com.example.data.local.DailyLogDao
import com.example.data.local.GymExerciseEntity
import com.example.data.local.HealthDao
import com.example.data.local.IceProfileEntity
import com.example.data.local.LabResultEntity
import com.example.data.local.MealEntity
import com.example.data.local.MedicalDao
import com.example.data.local.MedicalVisitEntity
import com.example.data.local.MedicationEntity
import com.example.data.local.NutritionDao
import com.example.data.local.SeedData
import com.example.data.local.SettingEntity
import com.example.data.local.SleepEntity
import com.example.data.local.VaccineEntity
import com.example.data.local.WorkoutDao
import com.example.data.local.WorkoutEntity
import com.example.data.model.DailySummary
import com.example.data.model.DeviceSource
import com.example.data.model.HealthConstants
import com.example.data.remote.GoogleAppsScriptService
import com.example.domain.YearlyRolloverManager
import com.example.domain.YearlyRolloverPlan
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HealthHubRepository(
    private val database: AppDatabase,
    private val dailyLogDao: DailyLogDao = database.dailyLogDao(),
    private val nutritionDao: NutritionDao = database.nutritionDao(),
    private val workoutDao: WorkoutDao = database.workoutDao(),
    private val healthDao: HealthDao = database.healthDao(),
    private val medicalDao: MedicalDao = database.medicalDao(),
    private val gasService: GoogleAppsScriptService = GoogleAppsScriptService()
) {

    companion object {
        private val sheetSyncMutex = Mutex()
    }

    suspend fun ensureSeeded() {
        val summaries = dailyLogDao.getRecentDailyLogs().first()
        if (summaries.isEmpty()) {
            dailyLogDao.upsertDailyLogs(SeedData.initialDailySummaries)
            nutritionDao.insertNutritionEntries(SeedData.initialMeals)
            workoutDao.insertMicrocycleWorkouts(SeedData.initialGymExercises)
            workoutDao.insertWorkouts(SeedData.initialWorkouts)
            healthDao.insertBodyComps(SeedData.initialBodyComp)
            healthDao.insertSleeps(SeedData.initialSleep)
        }
        if (medicalDao.getIceProfileOnce() == null) {
            medicalDao.upsertIceProfile(SeedData.initialIceProfile)
            medicalDao.insertMedicalVisits(SeedData.initialMedicalVisits)
            medicalDao.insertMedications(SeedData.initialMedications)
            medicalDao.insertVaccines(SeedData.initialVaccines)
            medicalDao.insertLabResults(SeedData.initialLabResults)
        }
    }

    fun getRecentSummaries(): Flow<List<DailySummary>> {
        return dailyLogDao.getRecentDailyLogs().map { entities ->
            entities.map { entity ->
                val source = when {
                    entity.weightSource.contains("Visbody", ignoreCase = true) -> DeviceSource.VISBODY_3D
                    entity.weightSource.contains("Evolt", ignoreCase = true) -> DeviceSource.EVOLT_360
                    else -> DeviceSource.HUAWEI_SCALE
                }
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
                    weightSource = source,
                    smmKg = entity.smmKg,
                    bodyFatPct = entity.bodyFatPct,
                    aptCm = entity.aptCm,
                    sleepHrvMs = entity.sleepHrvMs,
                    sleepScore = entity.sleepScore,
                    sugarG = entity.sugarG,
                    fiberG = entity.fiberG
                )
            }
        }
    }

    fun getMealsForDate(date: String): Flow<List<MealEntity>> =
        nutritionDao.getNutritionEntriesForDate(date)

    fun getAllMeals(): Flow<List<MealEntity>> =
        nutritionDao.getAllNutritionEntries()

    fun getAllWorkouts(): Flow<List<WorkoutEntity>> =
        workoutDao.getAllWorkouts()

    fun getAllBodyComp(): Flow<List<BodyCompEntity>> =
        healthDao.getAllBodyComp()

    fun getAllSleep(): Flow<List<SleepEntity>> =
        healthDao.getAllSleep()

    fun getGymExercisesForDay(dayCode: String): Flow<List<GymExerciseEntity>> =
        workoutDao.getMicrocycleWorkoutsForDay(dayCode)

    fun getAllMedicalVisits(): Flow<List<MedicalVisitEntity>> =
        medicalDao.getAllMedicalVisits()

    fun getAllMedications(): Flow<List<MedicationEntity>> =
        medicalDao.getAllMedications()

    fun getAllVaccines(): Flow<List<VaccineEntity>> =
        medicalDao.getAllVaccines()

    fun getAllLabResults(): Flow<List<LabResultEntity>> =
        medicalDao.getAllLabResults()

    fun getIceProfile(): Flow<IceProfileEntity?> =
        medicalDao.getIceProfile()

    suspend fun saveMedicalVisit(visit: MedicalVisitEntity): Long =
        medicalDao.insertMedicalVisit(visit)

    suspend fun deleteMedicalVisit(id: Long) =
        medicalDao.deleteMedicalVisitById(id)

    suspend fun saveMedication(med: MedicationEntity): Long =
        medicalDao.insertMedication(med)

    suspend fun deleteMedication(id: Long) =
        medicalDao.deleteMedicationById(id)

    suspend fun saveVaccine(vaccine: VaccineEntity): Long =
        medicalDao.insertVaccine(vaccine)

    suspend fun deleteVaccine(id: Long) =
        medicalDao.deleteVaccineById(id)

    suspend fun saveLabResult(lab: LabResultEntity): Long =
        medicalDao.insertLabResult(lab)

    suspend fun deleteLabResult(id: Long) =
        medicalDao.deleteLabResultById(id)

    suspend fun saveIceProfile(profile: IceProfileEntity) =
        medicalDao.upsertIceProfile(profile)

    suspend fun executeYearlyRollover(fromYear: Int, toYear: Int): YearlyRolloverPlan {
        val gym = workoutDao.getAllMicrocycleWorkouts().first()
        val meds = medicalDao.getAllMedications().first()
        val vaccines = medicalDao.getAllVaccines().first()
        val labs = medicalDao.getAllLabResults().first()
        val visits = medicalDao.getAllMedicalVisits().first()

        val plan = YearlyRolloverManager.buildRolloverPlan(
            fromYear = fromYear,
            toYear = toYear,
            gymExercises = gym,
            medications = meds,
            vaccines = vaccines,
            labResults = labs,
            medicalVisits = visits
        )

        database.withTransaction {
            dailyLogDao.deleteAllDailyLogs()
            nutritionDao.deleteAllNutritionEntries()
            workoutDao.deleteAllWorkouts()
            healthDao.deleteAllBodyComp()
            healthDao.deleteAllSleep()

            workoutDao.deleteAllMicrocycleWorkouts()
            if (plan.carriedGymTemplates.isNotEmpty()) {
                workoutDao.insertMicrocycleWorkouts(plan.carriedGymTemplates)
            }

            medicalDao.deleteAllMedicalVisits()
            if (plan.targetYearMedicalVisits.isNotEmpty()) {
                medicalDao.insertMedicalVisits(plan.targetYearMedicalVisits)
            }

            medicalDao.deleteAllMedications()
            if (plan.carriedOngoingMeds.isNotEmpty()) {
                medicalDao.insertMedications(plan.carriedOngoingMeds)
            }

            medicalDao.deleteAllLabResults()
            if (plan.carriedLabBaselines.isNotEmpty()) {
                medicalDao.insertLabResults(plan.carriedLabBaselines)
            }

            healthDao.setSetting(SettingEntity("active_year", toYear.toString()))
        }
        return plan
    }

    suspend fun addMealAndRecalculate(meal: MealEntity): Long {
        val insertedId = nutritionDao.insertNutritionEntry(meal)
        recalculateDailySummary(meal.date)
        return insertedId
    }

    suspend fun syncMealToGoogleSheet(webhookUrl: String, meal: MealEntity): Boolean {
        if (webhookUrl.isBlank()) return false
        val ok = gasService.syncMealToSheet(webhookUrl, meal)
        if (ok && meal.id > 0) {
            nutritionDao.markNutritionEntrySynced(meal.id)
        }
        return ok
    }

    suspend fun deleteMealAndRecalculate(id: Long, date: String) {
        nutritionDao.deleteNutritionEntryById(id)
        recalculateDailySummary(date)
    }

    suspend fun addWorkoutAndRecalculate(workout: WorkoutEntity) {
        workoutDao.insertWorkout(workout)
        recalculateDailySummary(workout.date)
    }

    suspend fun addBodyCompAndRecalculate(bodyComp: BodyCompEntity) {
        healthDao.insertBodyComp(bodyComp)
        val existing = dailyLogDao.getDailyLogByDate(bodyComp.date) ?: SeedData.initialDailySummaries.first().copy(date = bodyComp.date)
        dailyLogDao.upsertDailyLog(
            existing.copy(
                weightKg = bodyComp.weightKg,
                weightSource = bodyComp.sourceDevice,
                bodyFatPct = bodyComp.bodyFatPct,
                smmKg = bodyComp.smmKg,
                aptCm = bodyComp.aptCm,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun addSleepAndRecalculate(sleep: SleepEntity) {
        healthDao.insertSleep(sleep)
        val existing = dailyLogDao.getDailyLogByDate(sleep.date) ?: SeedData.initialDailySummaries.first().copy(date = sleep.date)
        dailyLogDao.upsertDailyLog(
            existing.copy(
                sleepHrvMs = sleep.avgHrvMs,
                sleepScore = sleep.sleepScore,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun toggleGymExercise(exercise: GymExerciseEntity) {
        val nextCompleted = !exercise.isCompleted
        val nextSets = if (nextCompleted) exercise.totalSets else 0
        workoutDao.updateMicrocycleWorkout(
            exercise.copy(
                isCompleted = nextCompleted,
                completedSets = nextSets
            )
        )
    }

    suspend fun updateGymSetCount(exercise: GymExerciseEntity, completedSets: Int) {
        val clamped = completedSets.coerceIn(0, exercise.totalSets)
        workoutDao.updateMicrocycleWorkout(
            exercise.copy(
                completedSets = clamped,
                isCompleted = clamped >= exercise.totalSets
            )
        )
    }

    suspend fun getSpreadsheetId(): String {
        return healthDao.getSetting("google_spreadsheet_id") ?: HealthConstants.DEFAULT_SPREADSHEET_ID
    }

    suspend fun saveSpreadsheetId(id: String) {
        val resolved = GoogleAppsScriptService.extractSpreadsheetId(id)
        healthDao.setSetting(SettingEntity("google_spreadsheet_id", resolved))
    }

    suspend fun getLastSheetSyncTime(): String? {
        return healthDao.getSetting("last_sheet_sync_time")
    }

    suspend fun getGasWebhookUrl(defaultUrl: String): String {
        return healthDao.getSetting("gas_webhook_url") ?: defaultUrl
    }

    suspend fun saveGasWebhookUrl(url: String) {
        healthDao.setSetting(SettingEntity("gas_webhook_url", url))
    }

    suspend fun getSetting(key: String): String? {
        return healthDao.getSetting(key)
    }

    suspend fun saveSetting(key: String, value: String) {
        healthDao.setSetting(SettingEntity(key, value))
    }

    suspend fun getLatestSyncedDate(): String? {
        return dailyLogDao.getRecentDailyLogs().first().firstOrNull()?.date
    }

    /**
     * Pulls live data from Google Sheets across all tabs and synchronizes Room database
     * while preserving and pushing any unsynced local entries (preventing local data loss).
     */
    suspend fun syncFromGoogleSheet(spreadsheetId: String, webhookUrl: String? = null): Result<Int> =
        sheetSyncMutex.withLock {
            val resolvedId = GoogleAppsScriptService.extractSpreadsheetId(spreadsheetId)

            // 1. Push any pending unsynced local meals to GAS Webhook before pulling
            if (!webhookUrl.isNullOrBlank()) {
                val pendingMeals = nutritionDao.getUnsyncedNutritionEntries()
                for (pending in pendingMeals) {
                    val pushed = gasService.syncMealToSheet(webhookUrl, pending)
                    if (pushed && pending.id > 0) {
                        nutritionDao.markNutritionEntrySynced(pending.id)
                    }
                }
            }

            val pullResult = gasService.pullAllFromGoogleSheet(resolvedId)

            if (pullResult.isSuccess) {
                val data = pullResult.getOrThrow()
                var count = 0

                database.withTransaction {
                    if (data.nutritionEntries.isNotEmpty()) {
                        // Only delete already-synced entries so offline/unsynced local meals are never lost!
                        nutritionDao.deleteSyncedNutritionEntries()
                        nutritionDao.insertNutritionEntries(data.nutritionEntries)
                        count += data.nutritionEntries.size
                    }
                    if (data.workouts.isNotEmpty()) {
                        workoutDao.deleteAllWorkouts()
                        workoutDao.insertWorkouts(data.workouts)
                        count += data.workouts.size
                    }
                    if (data.bodyComps.isNotEmpty()) {
                        healthDao.deleteAllBodyComp()
                        healthDao.insertBodyComps(data.bodyComps)
                        count += data.bodyComps.size
                    }
                    if (data.sleeps.isNotEmpty()) {
                        healthDao.deleteAllSleep()
                        healthDao.insertSleeps(data.sleeps)
                        count += data.sleeps.size
                    }
                    if (data.gymExercises.isNotEmpty()) {
                        workoutDao.deleteAllMicrocycleWorkouts()
                        val syncedDayCodes = data.gymExercises.map { it.dayCode }.toSet()
                        val fallbackDays = SeedData.initialGymExercises.filter { it.dayCode !in syncedDayCodes }
                        workoutDao.insertMicrocycleWorkouts(data.gymExercises + fallbackDays)
                        count += data.gymExercises.size
                    }
                    if (data.dailyLogs.isNotEmpty()) {
                        dailyLogDao.deleteAllDailyLogs()
                        dailyLogDao.upsertDailyLogs(data.dailyLogs)
                        count += data.dailyLogs.size
                    }
                    if (data.medicalVisits.isNotEmpty()) {
                        medicalDao.deleteAllMedicalVisits()
                        medicalDao.insertMedicalVisits(data.medicalVisits)
                        count += data.medicalVisits.size
                    }
                    if (data.medications.isNotEmpty()) {
                        medicalDao.deleteAllMedications()
                        medicalDao.insertMedications(data.medications)
                        count += data.medications.size
                    }
                    if (data.vaccines.isNotEmpty()) {
                        medicalDao.deleteAllVaccines()
                        medicalDao.insertVaccines(data.vaccines)
                        count += data.vaccines.size
                    }
                    if (data.labResults.isNotEmpty()) {
                        medicalDao.deleteAllLabResults()
                        medicalDao.insertLabResults(data.labResults)
                        count += data.labResults.size
                    }
                    data.iceProfile?.let { profile ->
                        medicalDao.upsertIceProfile(profile)
                    }

                    // Re-merge any remaining unsynced local meals into daily_logs
                    val remainingUnsyncedDates = nutritionDao.getUnsyncedNutritionEntries().map { it.date }.distinct()
                    for (d in remainingUnsyncedDates) {
                        recalculateDailySummary(d)
                    }

                    val timestamp = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date())
                    healthDao.setSetting(SettingEntity("last_sheet_sync_time", timestamp))
                    healthDao.setSetting(SettingEntity("google_spreadsheet_id", resolvedId))
                }

                Result.success(count)
            } else {
                Result.failure(pullResult.exceptionOrNull() ?: Exception("Unknown error pulling Google Sheets data"))
            }
        }

    suspend fun syncToGoogleSheets(webhookUrl: String, category: String, title: String, details: Map<String, Any>): Boolean {
        val json = JSONObject().apply {
            put("category", category)
            put("title", title)
            put("timestamp", System.currentTimeMillis())
            details.forEach { (k, v) -> put(k, v) }
        }
        return gasService.syncPayloadToGas(webhookUrl, json)
    }

    suspend fun syncDailyCaloricExpenditureFromHealthConnect(
        date: String,
        activeBurnKcal: Int,
        totalBurnKcal: Int,
        isFromSystemHealthConnect: Boolean
    ) {
        val existing = dailyLogDao.getDailyLogByDate(date)
            ?: SeedData.initialDailySummaries.firstOrNull { it.date == date }
            ?: SeedData.initialDailySummaries.first().copy(date = date)

        val resolvedActiveBurn = if (isFromSystemHealthConnect && activeBurnKcal >= 0) {
            activeBurnKcal
        } else {
            existing.activeBurnKcal
        }

        dailyLogDao.upsertDailyLog(
            existing.copy(
                activeBurnKcal = resolvedActiveBurn,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    private suspend fun recalculateDailySummary(date: String) {
        val meals = nutritionDao.getNutritionEntriesForDate(date).first()
        val workouts = workoutDao.getWorkoutsForDate(date).first()
        val existing = dailyLogDao.getDailyLogByDate(date) ?: SeedData.initialDailySummaries.first().copy(date = date)

        val totalCal = meals.sumOf { it.calories }
        val totalP = meals.sumOf { it.proteinG }.toInt()
        val totalC = meals.sumOf { it.carbsG }.toInt()
        val totalF = meals.sumOf { it.fatG }.toInt()
        val totalSug = meals.sumOf { it.sugarG }
        val totalFib = meals.sumOf { it.fiberG }
        val totalNa = meals.sumOf { it.sodiumMg }

        val totalBurn = if (workouts.isNotEmpty()) workouts.sumOf { it.activeBurnKcal } else existing.activeBurnKcal
        val workoutLabel = workouts.firstOrNull()?.title ?: existing.workoutTitle

        dailyLogDao.upsertDailyLog(
            existing.copy(
                intakeKcal = totalCal,
                proteinG = totalP,
                carbsG = totalC,
                fatG = totalF,
                sugarG = totalSug,
                fiberG = totalFib,
                sodiumMg = totalNa,
                activeBurnKcal = totalBurn,
                workoutTitle = workoutLabel,
                updatedAt = System.currentTimeMillis()
            )
        )
    }
}
