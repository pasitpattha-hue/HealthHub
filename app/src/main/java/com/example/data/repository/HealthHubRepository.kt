package com.example.data.repository

import android.content.Context
import android.os.Build
import com.example.data.health.HealthConnectNutritionMapper
import com.example.data.health.PendingSheetDelete
import com.example.data.health.PendingSheetDeletes
import com.example.data.local.AppDatabase
import com.example.data.local.BodyCompEntity
import com.example.data.local.DailyLogDao
import com.example.data.local.DailyLogEntity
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
import com.example.data.remote.GoogleAuthExpiredException
import com.example.data.remote.HealthHubDriveAppConfig
import com.example.data.remote.HealthHubGoogleAuthManager
import com.example.data.remote.HealthHubGoogleDriveClient
import com.example.data.remote.SheetRowDeleteResult
import com.example.data.remote.StravaCurveClient
import com.example.data.remote.ParsedSheetData
import com.example.domain.YearlyRolloverManager
import com.example.domain.YearlyRolloverPlan
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlin.math.roundToInt
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.time.Instant
import java.util.Date
import java.util.Locale

data class SheetSyncOutcome(
    val itemCount: Int,
    val resolvedSpreadsheetId: String,
    val restoredGasUrl: String? = null,
    val restoredActiveYear: Int? = null,
    val usedDirectSheetsApi: Boolean = false,
    val authExpiredCleared: Boolean = false,
)

class HealthHubRepository(
    private val database: AppDatabase,
    private val dailyLogDao: DailyLogDao = database.dailyLogDao(),
    private val nutritionDao: NutritionDao = database.nutritionDao(),
    private val workoutDao: WorkoutDao = database.workoutDao(),
    private val healthDao: HealthDao = database.healthDao(),
    private val medicalDao: MedicalDao = database.medicalDao(),
    private val gasService: GoogleAppsScriptService = GoogleAppsScriptService(),
    private val appContext: Context? = null,
) {

    companion object {
        private val sheetSyncMutex = Mutex()
        private val watchPullMutex = Mutex()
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
        return combine(
            dailyLogDao.getRecentDailyLogs(),
            healthDao.getSettingFlow("active_bmr_kcal")
        ) { entities, savedBmrStr ->
            val resolvedBmr = savedBmrStr?.toIntOrNull()?.takeIf { it in 900..4000 } ?: HealthConstants.BMR_KCAL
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
                    fiberG = entity.fiberG,
                    bmrKcal = resolvedBmr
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

    suspend fun getMealById(id: Long): MealEntity? =
        nutritionDao.getNutritionEntryById(id)

    suspend fun getMedicalVisitById(id: Long): MedicalVisitEntity? =
        medicalDao.getMedicalVisitById(id)

    suspend fun getMedicationById(id: Long): MedicationEntity? =
        medicalDao.getMedicationById(id)

    suspend fun getVaccineById(id: Long): VaccineEntity? =
        medicalDao.getVaccineById(id)

    suspend fun getLabResultById(id: Long): LabResultEntity? =
        medicalDao.getLabResultById(id)

    suspend fun loadPendingSheetDeletes(): List<PendingSheetDelete> =
        PendingSheetDeletes.deserialize(getSetting(PendingSheetDeletes.SETTING_KEY))

    suspend fun savePendingSheetDeletes(list: List<PendingSheetDelete>) {
        saveSetting(PendingSheetDeletes.SETTING_KEY, PendingSheetDeletes.serialize(list))
    }

    private suspend fun clearOnePendingMealDelete(meal: MealEntity) {
        val current = loadPendingSheetDeletes()
        if (current.isEmpty()) return
        val next = PendingSheetDeletes.consumeOne(
            current,
            PendingSheetDeletes.TAB_NUTRITION,
            PendingSheetDeletes.mealKey(meal.date, meal.name, meal.calories)
        )
        if (next != current) savePendingSheetDeletes(next)
    }

    suspend fun deleteMealFromSheetOrQueue(meal: MealEntity): SheetRowDeleteResult {
        val pending = PendingSheetDeletes.forMeal(meal)
        val token = resolveSilentGoogleAccessToken()
        val sheetId = getSpreadsheetId()
        if (!token.isNullOrBlank() && sheetId.isNotBlank() && sheetId != HealthConstants.DEFAULT_SPREADSHEET_ID) {
            val result = try {
                HealthHubGoogleDriveClient.deleteMatchingRowViaSheetsApi(
                    accessToken = token,
                    spreadsheetId = sheetId,
                    tabName = pending.tabName,
                ) { rows ->
                    HealthHubGoogleDriveClient.findMatchingNutritionRowIndex(
                        rows = rows,
                        dateIso = pending.dateIso,
                        normalizedName = pending.name,
                        calories = pending.calories,
                        mealType = pending.mealType,
                    )
                }
            } catch (_: GoogleAuthExpiredException) {
                appContext?.let { HealthHubGoogleAuthManager.clearCachedAccessToken(it) }
                SheetRowDeleteResult.FAILED
            } catch (_: Exception) {
                SheetRowDeleteResult.FAILED
            }
            if (result != SheetRowDeleteResult.FAILED) {
                return result
            }
        }
        val next = PendingSheetDeletes.enqueue(loadPendingSheetDeletes(), pending)
        savePendingSheetDeletes(next)
        return SheetRowDeleteResult.FAILED
    }

    suspend fun deleteMedicalRowFromSheetOrQueue(tabName: String, recordId: String): SheetRowDeleteResult {
        if (recordId.isBlank()) return SheetRowDeleteResult.NOT_FOUND
        val pending = PendingSheetDeletes.forMedicalRecord(tabName, recordId)
        val token = resolveSilentGoogleAccessToken()
        val sheetId = getSpreadsheetId()
        if (!token.isNullOrBlank() && sheetId.isNotBlank() && sheetId != HealthConstants.DEFAULT_SPREADSHEET_ID) {
            val result = try {
                HealthHubGoogleDriveClient.deleteMatchingRowViaSheetsApi(
                    accessToken = token,
                    spreadsheetId = sheetId,
                    tabName = tabName,
                ) { rows ->
                    HealthHubGoogleDriveClient.findMatchingIdRowIndex(rows, recordId)
                }
            } catch (_: GoogleAuthExpiredException) {
                appContext?.let { HealthHubGoogleAuthManager.clearCachedAccessToken(it) }
                SheetRowDeleteResult.FAILED
            } catch (_: Exception) {
                SheetRowDeleteResult.FAILED
            }
            if (result != SheetRowDeleteResult.FAILED) {
                return result
            }
        }
        val next = PendingSheetDeletes.enqueue(loadPendingSheetDeletes(), pending)
        savePendingSheetDeletes(next)
        return SheetRowDeleteResult.FAILED
    }

    private suspend fun flushPendingSheetDeletes(token: String, spreadsheetId: String) {
        val current = loadPendingSheetDeletes()
        if (current.isEmpty()) return
        val remaining = mutableListOf<PendingSheetDelete>()
        for (item in current) {
            var left = item.count.coerceAtLeast(1)
            while (left > 0) {
                val res = try {
                    HealthHubGoogleDriveClient.deleteMatchingRowViaSheetsApi(
                        accessToken = token,
                        spreadsheetId = spreadsheetId,
                        tabName = item.tabName,
                    ) { rows ->
                        if (item.tabName == PendingSheetDeletes.TAB_NUTRITION) {
                            HealthHubGoogleDriveClient.findMatchingNutritionRowIndex(
                                rows = rows,
                                dateIso = item.dateIso,
                                normalizedName = item.name,
                                calories = item.calories,
                                mealType = item.mealType,
                            )
                        } else {
                            HealthHubGoogleDriveClient.findMatchingIdRowIndex(rows, item.recordId)
                        }
                    }
                } catch (expired: GoogleAuthExpiredException) {
                    throw expired
                } catch (_: Exception) {
                    SheetRowDeleteResult.FAILED
                }
                if (res == SheetRowDeleteResult.FAILED) {
                    break
                }
                left -= 1
            }
            if (left > 0) {
                remaining.add(item.copy(count = left))
            }
        }
        if (remaining != current) {
            savePendingSheetDeletes(remaining)
        }
    }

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
        clearOnePendingMealDelete(meal)
        val insertedId = nutritionDao.insertNutritionEntry(meal)
        recalculateDailySummary(meal.date)
        return insertedId
    }

    private suspend fun resolveSilentGoogleAccessToken(): String? {
        val ctx = appContext ?: return null
        if (Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) return null
        return runCatching { HealthHubGoogleAuthManager.getValidAccessTokenSilently(ctx) }.getOrNull()
    }

    private suspend fun tryDirectSheetsAppend(
        tabName: String,
        rows: List<List<Any>>,
        accessTokenOverride: String? = null,
    ): Boolean {
        val token = accessTokenOverride?.takeIf { it.isNotBlank() } ?: resolveSilentGoogleAccessToken()
            ?: return false
        val sheetId = getSpreadsheetId()
        if (sheetId.isBlank() || sheetId == HealthConstants.DEFAULT_SPREADSHEET_ID) return false
        return try {
            HealthHubGoogleDriveClient.appendOrUpsertRowsViaSheetsApi(
                accessToken = token,
                spreadsheetId = sheetId,
                tabName = tabName,
                rows = rows,
            )
        } catch (_: GoogleAuthExpiredException) {
            appContext?.let { HealthHubGoogleAuthManager.clearCachedAccessToken(it) }
            false
        } catch (_: Exception) {
            false
        }
    }

    suspend fun syncMealToGoogleSheet(webhookUrl: String, meal: MealEntity): Boolean {
        if (tryDirectSheetsAppend("🥗 NUTRITION", listOf(GoogleAppsScriptService.buildMealSheetRow(meal)))) {
            if (meal.id > 0) {
                nutritionDao.markNutritionEntrySynced(meal.id)
            }
            return true
        }
        val resolvedUrl = webhookUrl.takeUnless { GoogleAppsScriptService.isPlaceholderGasUrl(it) }
            ?: getGasWebhookUrl(HealthConstants.resolveDefaultGasUrl())
        if (GoogleAppsScriptService.isPlaceholderGasUrl(resolvedUrl)) return false
        val ok = gasService.syncMealToSheet(resolvedUrl, meal)
        if (ok && meal.id > 0) {
            nutritionDao.markNutritionEntrySynced(meal.id)
        }
        return ok
    }

    private suspend fun tryDirectSheetsUpsert(
        tabName: String,
        rowValues: List<Any>,
        rowMatcher: (List<List<String>>) -> Int,
        accessTokenOverride: String? = null,
    ): Boolean {
        val token = accessTokenOverride?.takeIf { it.isNotBlank() } ?: resolveSilentGoogleAccessToken()
            ?: return false
        val sheetId = getSpreadsheetId()
        if (sheetId.isBlank() || sheetId == HealthConstants.DEFAULT_SPREADSHEET_ID) return false
        return try {
            HealthHubGoogleDriveClient.upsertRowByMatchViaSheetsApi(
                accessToken = token,
                spreadsheetId = sheetId,
                tabName = tabName,
                rowValues = rowValues,
                rowMatcher = rowMatcher,
            )
        } catch (_: GoogleAuthExpiredException) {
            appContext?.let { HealthHubGoogleAuthManager.clearCachedAccessToken(it) }
            false
        } catch (_: Exception) {
            false
        }
    }

    suspend fun getAllWorkoutsOnce(): List<WorkoutEntity> = workoutDao.getAllWorkoutsOnce()

    suspend fun getAllBodyCompOnce(): List<BodyCompEntity> = healthDao.getAllBodyCompOnce()

    suspend fun getAllSleepOnce(): List<SleepEntity> = healthDao.getAllSleepOnce()

    private fun neutralDailyLog(date: String): DailyLogEntity = DailyLogEntity(
        date = date,
        intakeKcal = 0,
        carbsG = 0,
        fatG = 0,
        proteinG = 0,
        sodiumMg = 0,
        activeBurnKcal = 0,
        workoutTitle = "",
        weightKg = 0.0,
        weightSource = "",
        smmKg = 0.0,
        bodyFatPct = 0.0,
        aptCm = 0.0,
        sleepHrvMs = 0,
        sleepScore = 0,
        sugarG = 0.0,
        fiberG = 0.0,
        isSynced = false,
        updatedAt = System.currentTimeMillis()
    )

    data class WatchTelemetryReconcileCounts(
        val sleepUpdated: Int = 0,
        val bodyUpdated: Int = 0,
        val workoutUpdated: Int = 0,
    ) {
        val totalUpdated: Int get() = sleepUpdated + bodyUpdated + workoutUpdated
    }

    /**
     * Shared pull-merge-sync helper used by both foreground HealthConnectSyncDelegate and
     * background HealthConnectSyncWorker. Updates in-memory lists in-place to avoid duplicate
     * rows within a batch and skips unchanged records to preserve Sheets API quota.
     */
    suspend fun reconcileAndPersistHealthConnectWatchPull(
        pulled: com.example.data.health.GoogleHealthSyncManager.WatchTelemetryPullResult,
        webhookUrl: String,
    ): WatchTelemetryReconcileCounts = watchPullMutex.withLock {
        val existingSleeps = healthDao.getAllSleepOnce().toMutableList()
        val existingBody = healthDao.getAllBodyCompOnce().toMutableList()
        val existingWorkouts = workoutDao.getAllWorkoutsOnce().toMutableList()

        var sleepUpdated = 0
        for (incoming in pulled.sleeps) {
            val match = com.example.domain.WatchTelemetryReconciler.findMatchingSleep(incoming, existingSleeps)
            val merged = com.example.domain.WatchTelemetryReconciler.mergeHealthConnectSleep(incoming, match)
            if (match != null && com.example.domain.WatchTelemetryReconciler.isSameSleepData(match, merged)) continue
            val savedId = addSleepAndRecalculate(merged)
            val saved = merged.copy(id = savedId)
            existingSleeps.removeAll { it.id == savedId || it.date == saved.date }
            existingSleeps.add(saved)
            syncSleepToGoogleSheet(webhookUrl, saved)
            sleepUpdated++
        }

        var bodyUpdated = 0
        for (incoming in pulled.bodyComps) {
            val match = com.example.domain.WatchTelemetryReconciler.findMatchingBodyComp(incoming, existingBody)
            val merged = com.example.domain.WatchTelemetryReconciler.mergeHealthConnectBodyComp(incoming, match)
            if (match != null && com.example.domain.WatchTelemetryReconciler.isSameBodyCompData(match, merged)) continue
            val savedId = addBodyCompAndRecalculate(merged)
            val saved = merged.copy(id = savedId)
            existingBody.removeAll { it.id == savedId }
            existingBody.add(saved)
            syncBodyCompToGoogleSheet(webhookUrl, saved)
            bodyUpdated++
        }

        var workoutUpdated = 0
        for (incoming in pulled.workouts) {
            val match = com.example.domain.WatchTelemetryReconciler.findMatchingWorkout(incoming, existingWorkouts)
            val merged = com.example.domain.WatchTelemetryReconciler.mergeHealthConnectWorkout(incoming, match)
            if (match != null && com.example.domain.WatchTelemetryReconciler.isSameWorkoutData(match, merged)) continue
            val savedId = addWorkoutAndRecalculate(merged)
            val saved = merged.copy(id = savedId)
            existingWorkouts.removeAll { it.id == savedId }
            existingWorkouts.add(saved)
            syncWorkoutToGoogleSheet(webhookUrl, saved)
            workoutUpdated++
        }

        return@withLock WatchTelemetryReconcileCounts(
            sleepUpdated = sleepUpdated,
            bodyUpdated = bodyUpdated,
            workoutUpdated = workoutUpdated,
        )
    }

    suspend fun syncWorkoutToGoogleSheet(webhookUrl: String, workout: WorkoutEntity): Boolean {
        val ok = if (tryDirectSheetsUpsert(
                tabName = "🏃 WORKOUT",
                rowValues = GoogleAppsScriptService.buildWorkoutSheetRow(workout),
                rowMatcher = { rows ->
                    HealthHubGoogleDriveClient.findMatchingWorkoutRowIndex(
                        rows = rows,
                        dateIso = workout.date,
                        type = workout.type,
                        distanceKm = workout.distanceKm,
                        durationMin = workout.durationMin,
                    )
                },
            )
        ) {
            true
        } else {
            val resolvedUrl = webhookUrl.takeUnless { GoogleAppsScriptService.isPlaceholderGasUrl(it) }
                ?: getGasWebhookUrl(HealthConstants.resolveDefaultGasUrl())
            if (GoogleAppsScriptService.isPlaceholderGasUrl(resolvedUrl)) false
            else gasService.syncWorkoutToSheet(resolvedUrl, workout)
        }
        if (ok && workout.id > 0L) workoutDao.markWorkoutSynced(workout.id)
        return ok
    }

    suspend fun syncBodyCompToGoogleSheet(webhookUrl: String, bodyComp: BodyCompEntity): Boolean {
        val ok = if (tryDirectSheetsUpsert(
                tabName = "⚖️ BODYCOMP",
                rowValues = GoogleAppsScriptService.buildBodyCompSheetRow(bodyComp),
                rowMatcher = { rows ->
                    HealthHubGoogleDriveClient.findMatchingBodyCompRowIndex(
                        rows = rows,
                        dateIso = bodyComp.date,
                        sourceDevice = bodyComp.sourceDevice,
                    )
                },
            )
        ) {
            true
        } else {
            val resolvedUrl = webhookUrl.takeUnless { GoogleAppsScriptService.isPlaceholderGasUrl(it) }
                ?: getGasWebhookUrl(HealthConstants.resolveDefaultGasUrl())
            if (GoogleAppsScriptService.isPlaceholderGasUrl(resolvedUrl)) false
            else gasService.syncBodyCompToSheet(resolvedUrl, bodyComp)
        }
        if (ok && bodyComp.id > 0L) healthDao.markBodyCompSynced(bodyComp.id)
        return ok
    }

    suspend fun syncSleepToGoogleSheet(webhookUrl: String, sleep: SleepEntity): Boolean {
        val ok = if (tryDirectSheetsUpsert(
                tabName = "😴 SLEEP",
                rowValues = GoogleAppsScriptService.buildSleepSheetRow(sleep),
                rowMatcher = { rows ->
                    HealthHubGoogleDriveClient.findMatchingSleepRowIndex(
                        rows = rows,
                        dateIso = sleep.date,
                    )
                },
            )
        ) {
            true
        } else {
            val resolvedUrl = webhookUrl.takeUnless { GoogleAppsScriptService.isPlaceholderGasUrl(it) }
                ?: getGasWebhookUrl(HealthConstants.resolveDefaultGasUrl())
            if (GoogleAppsScriptService.isPlaceholderGasUrl(resolvedUrl)) false
            else gasService.syncSleepToSheet(resolvedUrl, sleep)
        }
        if (ok && sleep.id > 0L) healthDao.markSleepSynced(sleep.id)
        return ok
    }

    suspend fun deleteMealAndRecalculate(id: Long, date: String) {
        nutritionDao.deleteNutritionEntryById(id)
        recalculateDailySummary(date)
    }

    suspend fun addWorkoutAndRecalculate(workout: WorkoutEntity): Long {
        val insertedId = workoutDao.insertWorkout(workout)
        recalculateDailySummary(workout.date)
        return insertedId
    }

    suspend fun addBodyCompAndRecalculate(bodyComp: BodyCompEntity): Long {
        val insertedId = healthDao.insertBodyComp(bodyComp)
        val existing = dailyLogDao.getDailyLogByDate(bodyComp.date) ?: neutralDailyLog(bodyComp.date)
        dailyLogDao.upsertDailyLog(
            existing.copy(
                weightKg = if (bodyComp.weightKg > 0.0) bodyComp.weightKg else existing.weightKg,
                weightSource = bodyComp.sourceDevice.ifBlank { existing.weightSource },
                bodyFatPct = if (bodyComp.bodyFatPct > 0.0) bodyComp.bodyFatPct else existing.bodyFatPct,
                smmKg = if (bodyComp.smmKg > 0.0) bodyComp.smmKg else existing.smmKg,
                aptCm = if (bodyComp.aptCm > 0.0) bodyComp.aptCm else existing.aptCm,
                updatedAt = System.currentTimeMillis()
            )
        )
        return insertedId
    }

    suspend fun addSleepAndRecalculate(sleep: SleepEntity): Long {
        val insertedId = healthDao.insertSleep(sleep)
        val existing = dailyLogDao.getDailyLogByDate(sleep.date) ?: neutralDailyLog(sleep.date)
        dailyLogDao.upsertDailyLog(
            existing.copy(
                sleepHrvMs = if (sleep.avgHrvMs > 0) sleep.avgHrvMs else existing.sleepHrvMs,
                sleepScore = if (sleep.sleepScore > 0) sleep.sleepScore else existing.sleepScore,
                updatedAt = System.currentTimeMillis()
            )
        )
        return insertedId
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
        val saved = healthDao.getSetting("google_spreadsheet_id")?.trim()
        return if (!saved.isNullOrBlank() && saved != HealthConstants.DEFAULT_SPREADSHEET_ID && !saved.startsWith("AKfycb")) {
            saved
        } else {
            HealthConstants.resolveDefaultSpreadsheetId()
        }
    }

    suspend fun saveSpreadsheetId(id: String) {
        val resolved = GoogleAppsScriptService.extractSpreadsheetId(id)
        healthDao.setSetting(SettingEntity("google_spreadsheet_id", resolved))
    }

    suspend fun getLastSheetSyncTime(): String? {
        return healthDao.getSetting("last_sheet_sync_time")
    }

    suspend fun getGasWebhookUrl(defaultUrl: String = HealthConstants.resolveDefaultGasUrl()): String {
        val saved = healthDao.getSetting("gas_webhook_url")?.trim()
        if (!saved.isNullOrBlank() && !GoogleAppsScriptService.isPlaceholderGasUrl(saved)) {
            return saved
        }
        val builtIn = HealthConstants.resolveDefaultGasUrl()
        return if (!GoogleAppsScriptService.isPlaceholderGasUrl(builtIn)) builtIn else defaultUrl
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
        syncWithGoogleDriveOrGas(
            spreadsheetId = spreadsheetId,
            webhookUrl = webhookUrl,
            accessToken = resolveSilentGoogleAccessToken(),
            activeYear = getSetting("active_year")?.toIntOrNull() ?: 2026,
        ).map { it.itemCount }

    /**
     * Priority 1: Direct Google Drive (appDataFolder auto-restore + Drive search/create) & Sheets API v4 when signed in.
     * Priority 2: Existing GAS + GViz flow when signed out (or as fallback on 401 when GAS/public sheet is configured).
     */
    suspend fun syncWithGoogleDriveOrGas(
        spreadsheetId: String,
        webhookUrl: String? = null,
        accessToken: String? = null,
        activeYear: Int = 2026,
        preferDriveRestore: Boolean = false,
    ): Result<SheetSyncOutcome> = sheetSyncMutex.withLock {
        var resolvedId = GoogleAppsScriptService.extractSpreadsheetId(spreadsheetId)
        var resolvedGasUrl = webhookUrl?.trim().orEmpty()
        var resolvedYear = activeYear
        var authExpiredCleared = false

        val token = accessToken?.takeIf { it.isNotBlank() }
        if (token != null) {
            try {
                // 1a. Auto-restore healthhub-config.json from appDataFolder if needed or requested
                val appConfigPair = HealthHubGoogleDriveClient.readAppDataConfig(token)
                val existingCfgFileId = appConfigPair?.first.orEmpty()
                val appConfig = appConfigPair?.second
                if (appConfig != null) {
                    val cfgSheet = GoogleAppsScriptService.extractSpreadsheetId(appConfig.spreadsheetId)
                    if (cfgSheet != HealthConstants.DEFAULT_SPREADSHEET_ID &&
                        (preferDriveRestore || resolvedId == HealthConstants.DEFAULT_SPREADSHEET_ID)
                    ) {
                        resolvedId = cfgSheet
                    }
                    if (!GoogleAppsScriptService.isPlaceholderGasUrl(appConfig.gasUrl) &&
                        (preferDriveRestore || GoogleAppsScriptService.isPlaceholderGasUrl(resolvedGasUrl))
                    ) {
                        resolvedGasUrl = appConfig.gasUrl
                    }
                    if (appConfig.activeYear >= 2026 && preferDriveRestore) {
                        resolvedYear = appConfig.activeYear
                    }
                    if (appConfig.geminiApiKey.isNotBlank() &&
                        (preferDriveRestore || getSetting("gemini_api_key").isNullOrBlank())
                    ) {
                        saveSetting("gemini_api_key", appConfig.geminiApiKey)
                    }
                    if (appConfig.geminiModel.isNotBlank() &&
                        (preferDriveRestore || getSetting("gemini_model").isNullOrBlank())
                    ) {
                        saveSetting("gemini_model", appConfig.geminiModel)
                    }
                    appContext?.let { ctx ->
                        StravaCurveClient.saveCredentialsFromDrive(
                            context = ctx,
                            clientId = appConfig.stravaClientId,
                            clientSecret = appConfig.stravaClientSecret,
                            refreshToken = appConfig.stravaRefreshToken,
                            athleteName = appConfig.stravaAthleteName,
                            forceOverwrite = preferDriveRestore
                        )
                    }
                }

                // 1b. Search Drive for ${year}_HealthHub (or create inside /HealthHub folder) if still placeholder
                if (resolvedId == HealthConstants.DEFAULT_SPREADSHEET_ID) {
                    val foundId = HealthHubGoogleDriveClient.findWorkbookSpreadsheetId(token, resolvedYear)
                        ?: HealthHubGoogleDriveClient.createWorkbookSpreadsheet(token, resolvedYear)
                    if (!foundId.isNullOrBlank()) {
                        resolvedId = foundId
                    }
                }

                if (resolvedId != HealthConstants.DEFAULT_SPREADSHEET_ID) {
                    // 1b-delete. Flush queued deletes BEFORE pushing or pulling so deleted rows stay gone!
                    flushPendingSheetDeletes(token, resolvedId)

                    // 1c. Push pending unsynced local meals & watch telemetry via Direct Sheets API v4
                    val pendingMeals = nutritionDao.getUnsyncedNutritionEntries()
                    if (pendingMeals.isNotEmpty()) {
                        val rows = pendingMeals.map { GoogleAppsScriptService.buildMealSheetRow(it) }
                        val pushed = HealthHubGoogleDriveClient.appendOrUpsertRowsViaSheetsApi(
                            accessToken = token,
                            spreadsheetId = resolvedId,
                            tabName = "🥗 NUTRITION",
                            rows = rows,
                        )
                        if (pushed) {
                            pendingMeals.forEach { if (it.id > 0) nutritionDao.markNutritionEntrySynced(it.id) }
                        }
                    }
                    workoutDao.getUnsyncedWorkouts().forEach { w ->
                        val ok = HealthHubGoogleDriveClient.upsertRowByMatchViaSheetsApi(
                            accessToken = token,
                            spreadsheetId = resolvedId,
                            tabName = "🏃 WORKOUT",
                            rowValues = GoogleAppsScriptService.buildWorkoutSheetRow(w),
                            rowMatcher = { rows ->
                                HealthHubGoogleDriveClient.findMatchingWorkoutRowIndex(
                                    rows, w.date, w.type, w.distanceKm, w.durationMin
                                )
                            }
                        )
                        if (ok && w.id > 0L) workoutDao.markWorkoutSynced(w.id)
                    }
                    healthDao.getUnsyncedBodyComp().forEach { b ->
                        val ok = HealthHubGoogleDriveClient.upsertRowByMatchViaSheetsApi(
                            accessToken = token,
                            spreadsheetId = resolvedId,
                            tabName = "⚖️ BODYCOMP",
                            rowValues = GoogleAppsScriptService.buildBodyCompSheetRow(b),
                            rowMatcher = { rows ->
                                HealthHubGoogleDriveClient.findMatchingBodyCompRowIndex(rows, b.date, b.sourceDevice)
                            }
                        )
                        if (ok && b.id > 0L) healthDao.markBodyCompSynced(b.id)
                    }
                    healthDao.getUnsyncedSleep().forEach { s ->
                        val ok = HealthHubGoogleDriveClient.upsertRowByMatchViaSheetsApi(
                            accessToken = token,
                            spreadsheetId = resolvedId,
                            tabName = "😴 SLEEP",
                            rowValues = GoogleAppsScriptService.buildSleepSheetRow(s),
                            rowMatcher = { rows ->
                                HealthHubGoogleDriveClient.findMatchingSleepRowIndex(rows, s.date)
                            }
                        )
                        if (ok && s.id > 0L) healthDao.markSleepSynced(s.id)
                    }

                    // 1d. Pull all tabs via Sheets API v4 batchGet -> RFC-4180 CSV -> existing parsers
                    val pullResult = HealthHubGoogleDriveClient.pullTabsAsCsvMapViaSheetsApi(token, resolvedId)
                    if (pullResult != null) {
                        val data = gasService.parseCsvMapToSheetData(pullResult.csvByTab)
                        val count = applyParsedSheetDataTransaction(
                            data = data,
                            resolvedId = resolvedId,
                            resolvedGasUrl = resolvedGasUrl.takeUnless { GoogleAppsScriptService.isPlaceholderGasUrl(it) },
                            resolvedYear = resolvedYear,
                            pulledTabs = pullResult.existingTitles,
                        )

                        // 1e. Backup healthhub-config.json to appDataFolder after sync (1-pass PATCH when fileId known)
                        runCatching {
                            val localStrava = appContext?.let { StravaCurveClient.readCredentials(it) }
                            val localGeminiKey = getSetting("gemini_api_key").orEmpty().ifBlank { appConfig?.geminiApiKey.orEmpty() }
                            val localGeminiModel = getSetting("gemini_model").orEmpty().ifBlank { appConfig?.geminiModel.orEmpty() }
                            HealthHubGoogleDriveClient.saveAppDataConfig(
                                accessToken = token,
                                config = HealthHubDriveAppConfig(
                                    schemaVersion = 1,
                                    spreadsheetId = resolvedId,
                                    gasUrl = resolvedGasUrl,
                                    activeYear = resolvedYear,
                                    updatedAt = Instant.now().toString(),
                                    updatedBy = "android",
                                    geminiApiKey = localGeminiKey,
                                    geminiModel = localGeminiModel,
                                    googleClientId = appConfig?.googleClientId.orEmpty(),
                                    githubReadToken = appConfig?.githubReadToken.orEmpty(),
                                    stravaClientId = localStrava?.clientId?.ifBlank { appConfig?.stravaClientId.orEmpty() }
                                        ?: appConfig?.stravaClientId.orEmpty(),
                                    stravaClientSecret = localStrava?.clientSecret?.ifBlank { appConfig?.stravaClientSecret.orEmpty() }
                                        ?: appConfig?.stravaClientSecret.orEmpty(),
                                    stravaRefreshToken = localStrava?.refreshToken?.ifBlank { appConfig?.stravaRefreshToken.orEmpty() }
                                        ?: appConfig?.stravaRefreshToken.orEmpty(),
                                    stravaAthleteName = localStrava?.athleteName?.ifBlank { appConfig?.stravaAthleteName.orEmpty() }
                                        ?: appConfig?.stravaAthleteName.orEmpty(),
                                ),
                                knownFileId = existingCfgFileId,
                            )
                        }

                        return@withLock Result.success(
                            SheetSyncOutcome(
                                itemCount = count,
                                resolvedSpreadsheetId = resolvedId,
                                restoredGasUrl = resolvedGasUrl.takeUnless { GoogleAppsScriptService.isPlaceholderGasUrl(it) },
                                restoredActiveYear = resolvedYear,
                                usedDirectSheetsApi = true,
                            )
                        )
                    }
                }
            } catch (expired: GoogleAuthExpiredException) {
                appContext?.let { HealthHubGoogleAuthManager.clearCachedAccessToken(it) }
                authExpiredCleared = true
                // Fall through cleanly to GAS/GViz if configured
                if (resolvedId == HealthConstants.DEFAULT_SPREADSHEET_ID &&
                    GoogleAppsScriptService.isPlaceholderGasUrl(resolvedGasUrl)
                ) {
                    return@withLock Result.failure(expired)
                }
            } catch (e: Exception) {
                // If user has no public sheet / GAS fallback configured, surface Drive error cleanly
                if (resolvedId == HealthConstants.DEFAULT_SPREADSHEET_ID) {
                    return@withLock Result.failure(e)
                }
            }
        }

        // Priority 2: Existing GAS + GViz flow
        if (resolvedGasUrl.isNotBlank() && !GoogleAppsScriptService.isPlaceholderGasUrl(resolvedGasUrl)) {
            val pendingMeals = nutritionDao.getUnsyncedNutritionEntries()
            for (pending in pendingMeals) {
                val pushed = gasService.syncMealToSheet(resolvedGasUrl, pending)
                if (pushed && pending.id > 0) {
                    nutritionDao.markNutritionEntrySynced(pending.id)
                }
            }
            workoutDao.getUnsyncedWorkouts().forEach { w ->
                val pushed = gasService.syncWorkoutToSheet(resolvedGasUrl, w)
                if (pushed && w.id > 0L) workoutDao.markWorkoutSynced(w.id)
            }
            healthDao.getUnsyncedBodyComp().forEach { b ->
                val pushed = gasService.syncBodyCompToSheet(resolvedGasUrl, b)
                if (pushed && b.id > 0L) healthDao.markBodyCompSynced(b.id)
            }
            healthDao.getUnsyncedSleep().forEach { s ->
                val pushed = gasService.syncSleepToSheet(resolvedGasUrl, s)
                if (pushed && s.id > 0L) healthDao.markSleepSynced(s.id)
            }
        }

        val pullResult = gasService.pullAllFromGoogleSheet(resolvedId)
        if (pullResult.isSuccess) {
            val count = applyParsedSheetDataTransaction(
                data = pullResult.getOrThrow(),
                resolvedId = resolvedId,
                resolvedGasUrl = resolvedGasUrl.takeUnless { GoogleAppsScriptService.isPlaceholderGasUrl(it) },
                resolvedYear = resolvedYear,
            )
            Result.success(
                SheetSyncOutcome(
                    itemCount = count,
                    resolvedSpreadsheetId = resolvedId,
                    restoredGasUrl = resolvedGasUrl.takeUnless { GoogleAppsScriptService.isPlaceholderGasUrl(it) },
                    restoredActiveYear = resolvedYear,
                    usedDirectSheetsApi = false,
                    authExpiredCleared = authExpiredCleared,
                )
            )
        } else {
            Result.failure(pullResult.exceptionOrNull() ?: Exception("Unknown error pulling Google Sheets data"))
        }
    }

    private suspend fun applyParsedSheetDataTransaction(
        data: ParsedSheetData,
        resolvedId: String,
        resolvedGasUrl: String?,
        resolvedYear: Int,
        pulledTabs: Set<String> = emptySet(),
    ): Int {
        val pendingDeletes = loadPendingSheetDeletes()
        val filteredNutrition = PendingSheetDeletes.filterMeals(data.nutritionEntries, pendingDeletes)
        val filteredVisits = PendingSheetDeletes.filterMedicalVisits(data.medicalVisits, pendingDeletes)
        val filteredMeds = PendingSheetDeletes.filterMedications(data.medications, pendingDeletes)
        val filteredVaccines = PendingSheetDeletes.filterVaccines(data.vaccines, pendingDeletes)
        val filteredLabs = PendingSheetDeletes.filterLabResults(data.labResults, pendingDeletes)
        var count = 0
        database.withTransaction {
            if (filteredNutrition.isNotEmpty() || PendingSheetDeletes.TAB_NUTRITION in pulledTabs) {
                // Only delete already-synced entries so offline/unsynced local meals are never lost!
                nutritionDao.deleteSyncedNutritionEntries()
                if (filteredNutrition.isNotEmpty()) {
                    nutritionDao.insertNutritionEntries(filteredNutrition)
                }
                // Remove unsynced local rows that are already present in the pulled sheet to avoid duplicates
                val sheetKeys = filteredNutrition.map { entry ->
                    "${entry.date}|${HealthConnectNutritionMapper.normalizeMealName(entry.name)}|${entry.calories}"
                }.toSet()
                nutritionDao.getUnsyncedNutritionEntries().forEach { local ->
                    val localKey = "${local.date}|${HealthConnectNutritionMapper.normalizeMealName(local.name)}|${local.calories}"
                    if (local.id > 0L && localKey in sheetKeys) {
                        nutritionDao.deleteNutritionEntryById(local.id)
                    }
                }
                count += filteredNutrition.size
            }
            if (data.workouts.isNotEmpty()) {
                workoutDao.deleteSyncedWorkouts()
                workoutDao.insertWorkouts(data.workouts)
                workoutDao.getUnsyncedWorkouts().forEach { local ->
                    val matched = com.example.domain.WatchTelemetryReconciler.findMatchingWorkout(local, data.workouts)
                    if (local.id > 0L && matched != null &&
                        com.example.domain.WatchTelemetryReconciler.isWorkoutCoveredBy(local, matched)
                    ) {
                        workoutDao.deleteWorkoutById(local.id)
                    }
                }
                count += data.workouts.size
            }
            if (data.bodyComps.isNotEmpty()) {
                healthDao.deleteSyncedBodyComp()
                healthDao.insertBodyComps(data.bodyComps)
                healthDao.getUnsyncedBodyComp().forEach { local ->
                    val matched = com.example.domain.WatchTelemetryReconciler.findStrictMatchingBodyComp(local, data.bodyComps)
                    if (local.id > 0L && matched != null &&
                        com.example.domain.WatchTelemetryReconciler.isBodyCompCoveredBy(local, matched)
                    ) {
                        healthDao.deleteBodyCompById(local.id)
                    }
                }
                count += data.bodyComps.size
            }
            if (data.sleeps.isNotEmpty()) {
                healthDao.deleteSyncedSleep()
                healthDao.insertSleeps(data.sleeps)
                healthDao.getUnsyncedSleep().forEach { local ->
                    val matched = com.example.domain.WatchTelemetryReconciler.findMatchingSleep(local, data.sleeps)
                    if (local.id > 0L && matched != null &&
                        com.example.domain.WatchTelemetryReconciler.isSleepCoveredBy(local, matched)
                    ) {
                        healthDao.deleteSleepById(local.id)
                    }
                }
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
            if (filteredVisits.isNotEmpty() || PendingSheetDeletes.TAB_MEDICAL_VISITS in pulledTabs) {
                medicalDao.deleteAllMedicalVisits()
                if (filteredVisits.isNotEmpty()) {
                    medicalDao.insertMedicalVisits(filteredVisits)
                }
                count += filteredVisits.size
            }
            if (filteredMeds.isNotEmpty() || PendingSheetDeletes.TAB_MEDICATIONS in pulledTabs) {
                medicalDao.deleteAllMedications()
                if (filteredMeds.isNotEmpty()) {
                    medicalDao.insertMedications(filteredMeds)
                }
                count += filteredMeds.size
            }
            if (filteredVaccines.isNotEmpty() || PendingSheetDeletes.TAB_VACCINES in pulledTabs) {
                medicalDao.deleteAllVaccines()
                if (filteredVaccines.isNotEmpty()) {
                    medicalDao.insertVaccines(filteredVaccines)
                }
                count += filteredVaccines.size
            } else {
                // Remove demo placeholder vaccine when syncing against a real workbook without a VACCINES tab
                medicalDao.deleteDemoVaccines()
            }
            if (filteredLabs.isNotEmpty() || PendingSheetDeletes.TAB_LAB_RESULTS in pulledTabs) {
                medicalDao.deleteAllLabResults()
                if (filteredLabs.isNotEmpty()) {
                    medicalDao.insertLabResults(filteredLabs)
                }
                count += filteredLabs.size
            }
            if (data.iceProfile != null) {
                medicalDao.upsertIceProfile(data.iceProfile)
            } else {
                // Recover ICE profile if previously polluted by Google gviz DASHBOARD fallback
                val currentIce = medicalDao.getIceProfileOnce()
                if (currentIce != null && (
                        currentIce.drugAllergies.matches(Regex(".*\\d{1,2}/\\d{1,2}/20\\d{2}.*")) ||
                            currentIce.foodAllergies.trim().toDoubleOrNull() != null ||
                            currentIce.emergencyContactName.contains("น้ำตาล") ||
                            currentIce.emergencyContactName.contains("Na ")
                        )
                ) {
                    val primaryHospital = data.medicalVisits
                        .firstOrNull {
                            it.hospital.contains("โรงพยาบาล") ||
                                it.hospital.contains("รพ.") ||
                                it.hospital.contains("Hospital", ignoreCase = true)
                        }
                        ?.hospital
                        ?: data.medicalVisits.firstOrNull()?.hospital
                        ?: SeedData.initialIceProfile.socialSecurityHospital
                    medicalDao.upsertIceProfile(
                        SeedData.initialIceProfile.copy(
                            drugAllergies = "ไม่มีประวัติแพ้ยา (No known drug allergy)",
                            foodAllergies = "ไม่มีประวัติแพ้อาหาร (No known food allergy)",
                            socialSecurityHospital = primaryHospital
                        )
                    )
                }
            }
            if (data.activeBmrKcal != null && data.activeBmrKcal in 900..4000) {
                healthDao.setSetting(SettingEntity("active_bmr_kcal", data.activeBmrKcal.toString()))
            }

            // Re-merge any remaining unsynced local meals/watch records into daily_logs
            val remainingUnsyncedDates = (
                nutritionDao.getUnsyncedNutritionEntries().map { it.date } +
                    workoutDao.getUnsyncedWorkouts().map { it.date }
                ).distinct()
            for (d in remainingUnsyncedDates) {
                recalculateDailySummary(d)
            }
            healthDao.getUnsyncedBodyComp().forEach { b ->
                val existing = dailyLogDao.getDailyLogByDate(b.date) ?: neutralDailyLog(b.date)
                dailyLogDao.upsertDailyLog(
                    existing.copy(
                        weightKg = if (b.weightKg > 0.0) b.weightKg else existing.weightKg,
                        weightSource = b.sourceDevice.ifBlank { existing.weightSource },
                        bodyFatPct = if (b.bodyFatPct > 0.0) b.bodyFatPct else existing.bodyFatPct,
                        smmKg = if (b.smmKg > 0.0) b.smmKg else existing.smmKg,
                        aptCm = if (b.aptCm > 0.0) b.aptCm else existing.aptCm,
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }
            healthDao.getUnsyncedSleep().forEach { s ->
                val existing = dailyLogDao.getDailyLogByDate(s.date) ?: neutralDailyLog(s.date)
                dailyLogDao.upsertDailyLog(
                    existing.copy(
                        sleepHrvMs = if (s.avgHrvMs > 0) s.avgHrvMs else existing.sleepHrvMs,
                        sleepScore = if (s.sleepScore > 0) s.sleepScore else existing.sleepScore,
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }

            val timestamp = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date())
            healthDao.setSetting(SettingEntity("last_sheet_sync_time", timestamp))
            healthDao.setSetting(SettingEntity("google_spreadsheet_id", resolvedId))
            if (!resolvedGasUrl.isNullOrBlank()) {
                healthDao.setSetting(SettingEntity("gas_webhook_url", resolvedGasUrl))
            }
            healthDao.setSetting(SettingEntity("active_year", resolvedYear.toString()))
        }
        return count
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
        val existing = dailyLogDao.getDailyLogByDate(date) ?: neutralDailyLog(date)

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
        val existing = dailyLogDao.getDailyLogByDate(date) ?: neutralDailyLog(date)

        val totalCal = meals.sumOf { it.calories }
        val totalP = meals.sumOf { it.proteinG }.roundToInt()
        val totalC = meals.sumOf { it.carbsG }.roundToInt()
        val totalF = meals.sumOf { it.fatG }.roundToInt()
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
