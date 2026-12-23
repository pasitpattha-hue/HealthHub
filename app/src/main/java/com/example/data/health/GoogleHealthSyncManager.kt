package com.example.data.health

import android.content.Context
import android.util.Log
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.BodyWaterMassRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.HydrationRecord
import androidx.health.connect.client.records.LeanBodyMassRecord
import androidx.health.connect.client.records.MealType
import androidx.health.connect.client.records.NutritionRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Mass
import androidx.health.connect.client.units.Volume
import com.example.data.local.BodyCompEntity
import com.example.data.local.MealEntity
import com.example.data.local.SleepEntity
import com.example.data.local.WorkoutEntity
import java.time.Duration
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.roundToInt

/**
 * Data synchronization layer using the Android Health Connect SDK to:
 * 1. Read daily caloric expenditure (ActiveCaloriesBurnedRecord & TotalCaloriesBurnedRecord)
 * 2. Push nutrient logs, body weight, and hydration from the app to Health Connect.
 */
class GoogleHealthSyncManager {

    companion object {
        private const val TAG = "GoogleHealthSync"
        private val syncMutex = Mutex()
        const val FULL_BACKFILL_FLAG_V3 = HealthConnectLedgerStore.FULL_BACKFILL_FLAG_V3

        val REQUIRED_PERMISSIONS: Set<String> = HealthConnectNutritionMapper.REQUIRED_PERMISSIONS
        val EXPENDITURE_PERMISSIONS: Set<String> = HealthConnectNutritionMapper.EXPENDITURE_PERMISSIONS
        val ALL_SYNC_PERMISSIONS: Set<String> = HealthConnectNutritionMapper.ALL_SYNC_PERMISSIONS
        val WEIGHT_PERMISSIONS: Set<String> = HealthConnectNutritionMapper.WEIGHT_PERMISSIONS
        val HYDRATION_PERMISSIONS: Set<String> = HealthConnectNutritionMapper.HYDRATION_PERMISSIONS
        val ECOSYSTEM_PERMISSIONS: Set<String> = HealthConnectNutritionMapper.ECOSYSTEM_PERMISSIONS

        fun buildStableMealClientRecordId(meal: MealEntity, occurrenceIndex: Int = 0): String =
            HealthConnectNutritionMapper.buildStableMealClientRecordId(meal, occurrenceIndex)

        fun assignStableMealClientRecordIds(meals: List<MealEntity>): List<Pair<MealEntity, String>> =
            HealthConnectNutritionMapper.assignStableMealClientRecordIds(meals)

        fun buildMealClientRecordId(meal: MealEntity, fallbackIndex: Int = 0): String =
            HealthConnectNutritionMapper.buildStableMealClientRecordId(meal, fallbackIndex)

        fun buildMealClientRecordId(dateStr: String, mealId: Long): String =
            HealthConnectNutritionMapper.buildMealClientRecordId(dateStr, mealId)

        fun buildMealContentFingerprint(meal: MealEntity): String =
            HealthConnectNutritionMapper.buildMealContentFingerprint(meal)

        fun computeNutritionSyncDiff(
            meals: List<MealEntity>,
            existingLedger: Map<String, String>,
            targetDates: Set<String>
        ): NutritionSyncDiff =
            HealthConnectNutritionMapper.computeNutritionSyncDiff(meals, existingLedger, targetDates)

        fun planHealthConnectDedupe(
            desired: List<Pair<MealEntity, String>>,
            existingRecords: List<ExistingHcNutritionSnapshot>,
            selfPackageName: String
        ): NutritionHcDedupePlan =
            HealthConnectNutritionMapper.planHealthConnectDedupe(desired, existingRecords, selfPackageName)

        fun mapMealType(typeString: String): Int =
            HealthConnectNutritionMapper.mapMealType(typeString)
    }

    fun isHealthConnectAvailable(context: Context): Boolean {
        return try {
            HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE
        } catch (t: Throwable) {
            Log.w(TAG, "Health Connect SDK status check failed: ${t.message}")
            false
        }
    }

    fun getSdkStatus(context: Context): Int {
        return try {
            HealthConnectClient.getSdkStatus(context)
        } catch (_: Throwable) {
            HealthConnectClient.SDK_UNAVAILABLE
        }
    }

    suspend fun getGrantedPermissions(context: Context): Set<String> {
        if (!isHealthConnectAvailable(context)) return emptySet()
        return try {
            HealthConnectClient.getOrCreate(context).permissionController.getGrantedPermissions()
        } catch (e: Exception) {
            Log.w(TAG, "Error reading Health Connect permissions: ${e.message}")
            emptySet()
        }
    }

    suspend fun hasNutritionWritePermission(context: Context): Boolean =
        getGrantedPermissions(context).contains(HealthPermission.getWritePermission(NutritionRecord::class))

    suspend fun hasPermissions(context: Context): Boolean {
        val granted = getGrantedPermissions(context)
        return granted.isNotEmpty() && granted.containsAll(REQUIRED_PERMISSIONS)
    }

    suspend fun hasAllBidirectionalPermissions(context: Context): Boolean {
        val granted = getGrantedPermissions(context)
        return granted.isNotEmpty() && granted.containsAll(ALL_SYNC_PERMISSIONS)
    }

    fun resolveDayTimeWindow(dateStr: String, zoneId: ZoneId = ZoneId.systemDefault()): Pair<Instant, Instant> =
        HealthConnectNutritionMapper.resolveDayTimeWindow(dateStr, zoneId)

    fun resolveMealTimeRange(
        meal: MealEntity,
        indexInDay: Int = 0,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Pair<Instant, Instant> =
        HealthConnectNutritionMapper.resolveMealTimeRange(meal, indexInDay, zoneId)

    fun buildNutritionRecord(
        meal: MealEntity,
        startTime: Instant,
        endTime: Instant,
        zoneOffset: ZoneOffset,
        clientRecordId: String? = null
    ): NutritionRecord =
        HealthConnectNutritionMapper.buildNutritionRecord(meal, startTime, endTime, zoneOffset, clientRecordId)

    suspend fun readDailyCaloricExpenditure(
        context: Context,
        dateStr: String,
        fallbackActiveKcal: Int = 0,
        fallbackTotalKcal: Int = 2211
    ): CaloricExpenditureSnapshot {
        if (!isHealthConnectAvailable(context)) {
            return CaloricExpenditureSnapshot(
                date = dateStr,
                activeCaloriesBurnedKcal = fallbackActiveKcal,
                totalCaloriesBurnedKcal = fallbackTotalKcal,
                activeRecordsCount = 0,
                totalRecordsCount = 0,
                isFromSystemHealthConnect = false,
                sourceLabel = "Local Telemetry (Health Connect Unavailable)"
            )
        }

        return try {
            val client = HealthConnectClient.getOrCreate(context)
            val granted = client.permissionController.getGrantedPermissions()
            val canReadActive = granted.contains(HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class))
            val canReadTotal = granted.contains(HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class))

            if (!canReadActive && !canReadTotal) {
                return CaloricExpenditureSnapshot(
                    date = dateStr,
                    activeCaloriesBurnedKcal = fallbackActiveKcal,
                    totalCaloriesBurnedKcal = fallbackTotalKcal,
                    activeRecordsCount = 0,
                    totalRecordsCount = 0,
                    isFromSystemHealthConnect = false,
                    sourceLabel = "Local Telemetry (Expenditure Permission Pending)"
                )
            }

            val (startInstant, endInstant) = resolveDayTimeWindow(dateStr)
            val timeRangeFilter = TimeRangeFilter.between(startInstant, endInstant)

            var activeBurnFromRecords = 0.0
            var activeRecordsCount = 0
            if (canReadActive) {
                val activeResponse = client.readRecords(
                    ReadRecordsRequest(ActiveCaloriesBurnedRecord::class, timeRangeFilter = timeRangeFilter)
                )
                activeRecordsCount = activeResponse.records.size
                activeBurnFromRecords = activeResponse.records.sumOf { it.energy.inKilocalories }
            }

            var totalBurnFromRecords = 0.0
            var totalRecordsCount = 0
            if (canReadTotal) {
                val totalResponse = client.readRecords(
                    ReadRecordsRequest(TotalCaloriesBurnedRecord::class, timeRangeFilter = timeRangeFilter)
                )
                totalRecordsCount = totalResponse.records.size
                totalBurnFromRecords = totalResponse.records.sumOf { it.energy.inKilocalories }
            }

            val metricsToAggregate = buildSet {
                if (canReadActive) add(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)
                if (canReadTotal) add(TotalCaloriesBurnedRecord.ENERGY_TOTAL)
            }

            val aggregationResult = if (metricsToAggregate.isNotEmpty()) {
                try {
                    client.aggregate(AggregateRequest(metricsToAggregate, timeRangeFilter))
                } catch (e: Exception) {
                    Log.w(TAG, "Health Connect aggregate query fallback: ${e.message}")
                    null
                }
            } else {
                null
            }

            val aggregatedActiveKcal = aggregationResult?.get(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)?.inKilocalories ?: activeBurnFromRecords
            val aggregatedTotalKcal = aggregationResult?.get(TotalCaloriesBurnedRecord.ENERGY_TOTAL)?.inKilocalories ?: totalBurnFromRecords

            val resolvedActiveKcal = when {
                aggregatedActiveKcal > 0.0 -> aggregatedActiveKcal.roundToInt()
                activeBurnFromRecords > 0.0 -> activeBurnFromRecords.roundToInt()
                else -> fallbackActiveKcal
            }
            val resolvedTotalKcal = when {
                aggregatedTotalKcal > 0.0 -> aggregatedTotalKcal.roundToInt()
                totalBurnFromRecords > 0.0 -> totalBurnFromRecords.roundToInt()
                else -> fallbackTotalKcal.coerceAtLeast(2008 + resolvedActiveKcal)
            }
            val hasSystemRecords = activeRecordsCount > 0 || totalRecordsCount > 0 ||
                aggregatedActiveKcal > 0.0 || aggregatedTotalKcal > 0.0

            CaloricExpenditureSnapshot(
                date = dateStr,
                activeCaloriesBurnedKcal = resolvedActiveKcal,
                totalCaloriesBurnedKcal = resolvedTotalKcal,
                activeRecordsCount = activeRecordsCount,
                totalRecordsCount = totalRecordsCount,
                isFromSystemHealthConnect = hasSystemRecords,
                sourceLabel = if (hasSystemRecords) "Health Connect System Repository" else "Health Connect (0 system records • Local Telemetry)"
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to read daily caloric expenditure from Health Connect", e)
            CaloricExpenditureSnapshot(
                date = dateStr,
                activeCaloriesBurnedKcal = fallbackActiveKcal,
                totalCaloriesBurnedKcal = fallbackTotalKcal,
                activeRecordsCount = 0,
                totalRecordsCount = 0,
                isFromSystemHealthConnect = false,
                sourceLabel = "Local Telemetry (${e.javaClass.simpleName})"
            )
        }
    }

    private suspend fun readDayNutritionSnapshots(
        client: HealthConnectClient,
        granted: Set<String>,
        dateStr: String,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<ExistingHcNutritionSnapshot> {
        if (!granted.contains(HealthPermission.getReadPermission(NutritionRecord::class))) {
            return emptyList()
        }
        return try {
            val (dayStart, dayEnd) = resolveDayTimeWindow(dateStr, zoneId)
            val records = mutableListOf<NutritionRecord>()
            var pageToken: String? = null
            do {
                val res = client.readRecords(
                    ReadRecordsRequest(
                        recordType = NutritionRecord::class,
                        timeRangeFilter = TimeRangeFilter.between(dayStart, dayEnd),
                        pageToken = pageToken
                    )
                )
                records.addAll(res.records)
                pageToken = res.pageToken
            } while (!pageToken.isNullOrBlank())

            records.map { r ->
                ExistingHcNutritionSnapshot(
                    recordId = r.metadata.id,
                    clientRecordId = r.metadata.clientRecordId,
                    dataOriginPackage = r.metadata.dataOrigin.packageName,
                    name = r.name.orEmpty(),
                    mealType = r.mealType,
                    calories = r.energy?.inKilocalories?.roundToInt() ?: 0,
                    proteinG = r.protein?.inGrams ?: 0.0,
                    startTimeEpochMs = r.startTime.toEpochMilli()
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not inspect existing Health Connect nutrition records for $dateStr: ${e.message}")
            emptyList()
        }
    }

    suspend fun syncMeal(
        context: Context,
        meal: MealEntity,
        dayMeals: List<MealEntity> = listOf(meal)
    ): HealthSyncResult = syncMutex.withLock {
        if (!isHealthConnectAvailable(context)) {
            val status = getSdkStatus(context)
            return@withLock HealthSyncResult.Unavailable(
                if (status == HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED)
                    "Google Health Connect requires an update from Play Store."
                else "Google Health Connect is not available on this device."
            )
        }

        return@withLock try {
            val client = HealthConnectClient.getOrCreate(context)
            val granted = client.permissionController.getGrantedPermissions()
            if (!granted.contains(HealthPermission.getWritePermission(NutritionRecord::class))) {
                return@withLock HealthSyncResult.PermissionRequired(ECOSYSTEM_PERMISSIONS)
            }

            val scopedDayMeals = if (dayMeals.isNotEmpty()) dayMeals else listOf(meal)
            val assigned = assignStableMealClientRecordIds(scopedDayMeals)
            val targetPair = assigned.firstOrNull { (m, _) ->
                if (meal.id > 0L) m.id == meal.id else m.name == meal.name && m.calories == meal.calories && m.mealType == meal.mealType
            } ?: (meal to buildStableMealClientRecordId(meal))
            val clientId = targetPair.second
            val fingerprint = buildMealContentFingerprint(meal)
            val mealLedger = HealthConnectLedgerStore.loadLedger(context, HealthConnectLedgerStore.KEY_MEAL_PREFIX)
            if (mealLedger[clientId] == fingerprint) {
                return@withLock HealthSyncResult.Success(0, meal.calories, "Already synced ${meal.name} (${meal.calories} kcal)")
            }

            val zoneId = ZoneId.systemDefault()
            val existingSnapshots = readDayNutritionSnapshots(client, granted, meal.date, zoneId)
            val dedupePlan = planHealthConnectDedupe(listOf(targetPair), existingSnapshots, context.packageName)
            if (dedupePlan.obsoleteOwnRecordIds.isNotEmpty()) {
                runCatching {
                    dedupePlan.obsoleteOwnRecordIds.chunked(100).forEach { chunk ->
                        client.deleteRecords(NutritionRecord::class, chunk, emptyList())
                    }
                }
            }
            if (dedupePlan.toInsert.isEmpty()) {
                HealthConnectLedgerStore.saveLedger(context, HealthConnectLedgerStore.KEY_MEAL_PREFIX, mapOf(clientId to fingerprint))
                val msg = if (dedupePlan.skippedExternalCount > 0) {
                    "ข้าม '${meal.name}' เพราะมีใน Health Connect แล้ว (ป้องกันข้อมูลซ้อนกับ Health Sync)"
                } else {
                    "Already synced ${meal.name} (${meal.calories} kcal)"
                }
                return@withLock HealthSyncResult.Success(0, meal.calories, msg)
            }

            val (startInstant, endInstant) = resolveMealTimeRange(meal, zoneId = zoneId)
            val offset = zoneId.rules.getOffset(endInstant)
            val record = buildNutritionRecord(meal, startInstant, endInstant, offset, clientId)
            val response = client.insertRecords(listOf(record))
            HealthConnectLedgerStore.saveLedger(context, HealthConnectLedgerStore.KEY_MEAL_PREFIX, mapOf(clientId to fingerprint))
            HealthSyncResult.Success(
                recordsCount = 1,
                totalKcal = meal.calories,
                message = "Pushed ${meal.name} (${meal.calories} kcal, P:${meal.proteinG.toInt()}g) to Health Connect",
                pushedRecordIds = response.recordIdsList
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to insert nutrition record into Health Connect", e)
            HealthSyncResult.Error(e, e.localizedMessage ?: "Failed to push meal to Google Health")
        }
    }

    suspend fun pushNutrientLogs(
        context: Context,
        dateStr: String,
        meals: List<MealEntity>,
        fallbackDailyKcal: Int = 0
    ): HealthSyncResult = syncDayMeals(context, dateStr, meals, fallbackDailyKcal)

    suspend fun syncDayMeals(
        context: Context,
        dateStr: String,
        meals: List<MealEntity>,
        fallbackDailyKcal: Int
    ): HealthSyncResult = syncMutex.withLock {
        if (!isHealthConnectAvailable(context)) {
            return@withLock HealthSyncResult.Unavailable("Google Health Connect is not installed or enabled on this device.")
        }

        return@withLock try {
            val client = HealthConnectClient.getOrCreate(context)
            val granted = client.permissionController.getGrantedPermissions()
            if (!granted.contains(HealthPermission.getWritePermission(NutritionRecord::class))) {
                return@withLock HealthSyncResult.PermissionRequired(ECOSYSTEM_PERMISSIONS)
            }

            if (meals.isEmpty() && fallbackDailyKcal <= 0) {
                return@withLock HealthSyncResult.Success(0, 0, "ไม่มีรายการอาหารสำหรับวันที่ $dateStr")
            }

            val zoneId = ZoneId.systemDefault()
            val (dayStartInstant, _) = resolveDayTimeWindow(dateStr, zoneId)
            val offset = zoneId.rules.getOffset(dayStartInstant)
            val totalKcal = if (meals.isNotEmpty()) meals.sumOf { it.calories } else fallbackDailyKcal

            if (meals.isNotEmpty()) {
                val mealLedger = HealthConnectLedgerStore.loadLedger(context, HealthConnectLedgerStore.KEY_MEAL_PREFIX)
                val diff = computeNutritionSyncDiff(meals, mealLedger, setOf(dateStr))

                if (diff.toDeleteClientIds.isNotEmpty()) {
                    client.deleteRecords(NutritionRecord::class, emptyList(), diff.toDeleteClientIds)
                    HealthConnectLedgerStore.removeFromLedger(context, HealthConnectLedgerStore.KEY_MEAL_PREFIX, diff.toDeleteClientIds)
                }
                if (diff.toInsert.isEmpty()) {
                    return@withLock HealthSyncResult.Success(
                        0, totalKcal, "ข้อมูลอาหารวันที่ $dateStr ($totalKcal kcal) ซิงค์ตรงกันอยู่แล้ว (${diff.unchangedCount} มื้อ)"
                    )
                }

                val existingSnapshots = readDayNutritionSnapshots(client, granted, dateStr, zoneId)
                val dedupePlan = planHealthConnectDedupe(diff.toInsert, existingSnapshots, context.packageName)
                if (dedupePlan.obsoleteOwnRecordIds.isNotEmpty()) {
                    runCatching {
                        dedupePlan.obsoleteOwnRecordIds.chunked(100).forEach { chunk ->
                            client.deleteRecords(NutritionRecord::class, chunk, emptyList())
                        }
                    }
                }
                if (dedupePlan.ledgerMatchedExternal.isNotEmpty()) {
                    HealthConnectLedgerStore.saveLedger(
                        context,
                        HealthConnectLedgerStore.KEY_MEAL_PREFIX,
                        dedupePlan.ledgerMatchedExternal.associate { (m, id) -> id to buildMealContentFingerprint(m) }
                    )
                }
                if (dedupePlan.toInsert.isEmpty()) {
                    val skipNote = if (dedupePlan.skippedExternalCount > 0) {
                        " • ข้าม ${dedupePlan.skippedExternalCount} มื้อที่ซ้ำกับ Health Sync"
                    } else ""
                    return@withLock HealthSyncResult.Success(
                        0, totalKcal, "ข้อมูลอาหารวันที่ $dateStr ($totalKcal kcal) ซิงค์ตรงกันอยู่แล้ว (${diff.unchangedCount + dedupePlan.skippedAlreadyPresentOwnCount} มื้อ$skipNote)"
                    )
                }

                val records = dedupePlan.toInsert.mapIndexed { index, (meal, clientId) ->
                    val (mealStart, mealEnd) = resolveMealTimeRange(meal, index, zoneId)
                    buildNutritionRecord(meal, mealStart, mealEnd, zoneId.rules.getOffset(mealEnd), clientId)
                }
                val response = client.insertRecords(records)
                val insertedMap = dedupePlan.toInsert.associate { (meal, clientId) -> clientId to buildMealContentFingerprint(meal) }
                HealthConnectLedgerStore.saveLedger(context, HealthConnectLedgerStore.KEY_MEAL_PREFIX, insertedMap)

                val skipNote = if (dedupePlan.skippedExternalCount > 0) {
                    ", ${dedupePlan.skippedExternalCount} skipped (Health Sync duplicate)"
                } else ""
                HealthSyncResult.Success(
                    recordsCount = response.recordIdsList.size,
                    totalKcal = totalKcal,
                    message = "Successfully pushed $totalKcal kcal (${records.size} changed, ${diff.unchangedCount} unchanged$skipNote) to Health Connect",
                    pushedRecordIds = response.recordIdsList
                )
            } else {
                val fallbackStart = dayStartInstant.plusSeconds(12 * 3600L)
                val fallbackEnd = fallbackStart.plusSeconds(1800L)
                val records = listOf(
                    NutritionRecord(
                        startTime = fallbackStart,
                        startZoneOffset = offset,
                        endTime = fallbackEnd,
                        endZoneOffset = offset,
                        energy = Energy.kilocalories(fallbackDailyKcal.toDouble().coerceAtLeast(0.0)),
                        name = "Daily Total Intake ($dateStr)",
                        mealType = MealType.MEAL_TYPE_UNKNOWN,
                        metadata = Metadata(
                            clientRecordId = "healthhub_daily_intake_$dateStr",
                            clientRecordVersion = System.currentTimeMillis(),
                            recordingMethod = Metadata.RECORDING_METHOD_MANUAL_ENTRY
                        )
                    )
                )
                val response = client.insertRecords(records)
                HealthSyncResult.Success(
                    recordsCount = response.recordIdsList.size,
                    totalKcal = totalKcal,
                    message = "Successfully pushed $totalKcal kcal (${records.size} nutrient logs) to Health Connect",
                    pushedRecordIds = response.recordIdsList
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to push daily nutrient logs to Google Health Connect", e)
            HealthSyncResult.Error(e, e.localizedMessage ?: "Sync error with Google Health Connect")
        }
    }

    suspend fun deleteMealRecord(context: Context, dateStr: String, mealId: Long): Boolean {
        if (!isHealthConnectAvailable(context) || mealId <= 0L) return false
        return deleteMealRecordByClientId(context, buildMealClientRecordId(dateStr, mealId))
    }

    suspend fun deleteMealRecordByClientId(context: Context, clientRecordId: String): Boolean = syncMutex.withLock {
        if (!isHealthConnectAvailable(context) || clientRecordId.isBlank()) return@withLock false
        return@withLock try {
            val client = HealthConnectClient.getOrCreate(context)
            val granted = client.permissionController.getGrantedPermissions()
            if (!granted.contains(HealthPermission.getWritePermission(NutritionRecord::class))) return@withLock false
            client.deleteRecords(NutritionRecord::class, emptyList(), listOf(clientRecordId))
            HealthConnectLedgerStore.removeFromLedger(context, HealthConnectLedgerStore.KEY_MEAL_PREFIX, listOf(clientRecordId))
            true
        } catch (e: Exception) {
            Log.w(TAG, "Failed to delete meal record from Health Connect: ${e.message}")
            false
        }
    }

    suspend fun syncHistoryToHealthConnect(
        context: Context,
        meals: List<MealEntity>,
        weightsByDate: Map<String, Double>,
        replaceExistingNutrition: Boolean = false,
        oneTimeBackfillFlagKey: String? = null,
        incrementalDaysLimit: Long? = null
    ): HistoryBackfillResult = syncMutex.withLock {
        if (!isHealthConnectAvailable(context)) {
            return@withLock HistoryBackfillResult(
                0, 0, 0, false, HealthSyncResult.Unavailable("Google Health Connect is not available on this device.")
            )
        }

        return@withLock try {
            val client = HealthConnectClient.getOrCreate(context)
            val granted = client.permissionController.getGrantedPermissions()
            if (!granted.contains(HealthPermission.getWritePermission(NutritionRecord::class))) {
                return@withLock HistoryBackfillResult(0, 0, 0, false, HealthSyncResult.PermissionRequired(ECOSYSTEM_PERMISSIONS))
            }

            val zoneId = ZoneId.systemDefault()
            val today = LocalDate.now(zoneId)
            val now = Instant.now()
            val effectiveReplace = replaceExistingNutrition || HealthConnectLedgerStore.needsOneTimeBackfill(context, oneTimeBackfillFlagKey)

            val validMeals = meals.filter { meal ->
                try { !LocalDate.parse(meal.date).isAfter(today) } catch (_: Exception) { false }
            }
            val (scopedMeals, scopedWeights) = if (!effectiveReplace && incrementalDaysLimit != null) {
                val cutoff = today.minusDays(incrementalDaysLimit).toString()
                validMeals.filter { it.date >= cutoff } to weightsByDate.filterKeys { it >= cutoff }
            } else {
                validMeals to weightsByDate
            }
            val mealsByDate = scopedMeals.groupBy { it.date }.toSortedMap()

            var replacedLegacy = false
            val mealLedger = HealthConnectLedgerStore.loadLedger(context, HealthConnectLedgerStore.KEY_MEAL_PREFIX)
            val weightLedger = HealthConnectLedgerStore.loadLedger(context, HealthConnectLedgerStore.KEY_WEIGHT_PREFIX)
            val mealsToInsert: List<Pair<MealEntity, String>>
            val unchangedCount: Int

            if (effectiveReplace) {
                val clearStart = LocalDate.of(2025, 1, 1).atStartOfDay(zoneId).toInstant()
                if (now.isAfter(clearStart)) {
                    try {
                        client.deleteRecords(NutritionRecord::class, TimeRangeFilter.between(clearStart, now))
                        replacedLegacy = true
                    } catch (e: Exception) {
                        Log.w(TAG, "Could not clear prior nutrition records: ${e.message}")
                    }
                    if (granted.contains(HealthPermission.getWritePermission(WeightRecord::class))) {
                        try {
                            client.deleteRecords(WeightRecord::class, TimeRangeFilter.between(clearStart, now))
                        } catch (e: Exception) {
                            Log.w(TAG, "Could not clear prior weight records: ${e.message}")
                        }
                    }
                }
                mealLedger.clear()
                weightLedger.clear()
                HealthConnectLedgerStore.saveLedger(context, HealthConnectLedgerStore.KEY_MEAL_PREFIX, emptyMap(), replacePrefix = true)
                HealthConnectLedgerStore.saveLedger(context, HealthConnectLedgerStore.KEY_WEIGHT_PREFIX, emptyMap(), replacePrefix = true)

                val allAssigned = mutableListOf<Pair<MealEntity, String>>()
                mealsByDate.forEach { (_, dayMeals) -> allAssigned.addAll(assignStableMealClientRecordIds(dayMeals)) }
                mealsToInsert = allAssigned
                unchangedCount = 0
            } else {
                val diff = computeNutritionSyncDiff(scopedMeals, mealLedger, mealsByDate.keys)
                if (diff.toDeleteClientIds.isNotEmpty()) {
                    diff.toDeleteClientIds.chunked(100).forEach { idChunk ->
                        client.deleteRecords(NutritionRecord::class, emptyList(), idChunk)
                    }
                    HealthConnectLedgerStore.removeFromLedger(context, HealthConnectLedgerStore.KEY_MEAL_PREFIX, diff.toDeleteClientIds)
                }
                mealsToInsert = diff.toInsert
                unchangedCount = diff.unchangedCount
            }

            val nutritionRecords = mutableListOf<NutritionRecord>()
            val ledgerUpdates = linkedMapOf<String, String>()
            var skippedExternalTotal = 0
            var cleanedObsoleteTotal = 0

            mealsToInsert.groupBy { it.first.date }.toSortedMap().forEach { (dateStr, dayPairs) ->
                val existingSnapshots = readDayNutritionSnapshots(client, granted, dateStr, zoneId)
                val dedupePlan = planHealthConnectDedupe(dayPairs, existingSnapshots, context.packageName)
                skippedExternalTotal += dedupePlan.skippedExternalCount
                if (dedupePlan.obsoleteOwnRecordIds.isNotEmpty()) {
                    cleanedObsoleteTotal += dedupePlan.obsoleteOwnRecordIds.size
                    runCatching {
                        dedupePlan.obsoleteOwnRecordIds.chunked(100).forEach { chunk ->
                            client.deleteRecords(NutritionRecord::class, chunk, emptyList())
                        }
                    }
                }
                dedupePlan.ledgerMatchedExternal.forEach { (meal, clientId) ->
                    ledgerUpdates[clientId] = buildMealContentFingerprint(meal)
                }
                dedupePlan.toInsert.forEachIndexed { index, (meal, clientId) ->
                    val (mealStart, mealEnd) = resolveMealTimeRange(meal, index, zoneId)
                    nutritionRecords.add(buildNutritionRecord(meal, mealStart, mealEnd, zoneId.rules.getOffset(mealEnd), clientId))
                    ledgerUpdates[clientId] = buildMealContentFingerprint(meal)
                }
            }

            nutritionRecords.chunked(100).forEach { batch -> client.insertRecords(batch) }
            if (ledgerUpdates.isNotEmpty()) {
                HealthConnectLedgerStore.saveLedger(
                    context,
                    HealthConnectLedgerStore.KEY_MEAL_PREFIX,
                    ledgerUpdates
                )
            }

            var weightsSyncedCount = 0
            if (granted.contains(HealthPermission.getWritePermission(WeightRecord::class))) {
                val version = System.currentTimeMillis()
                val changedWeights = mutableListOf<Pair<String, Double>>()
                val weightRecords = scopedWeights.entries.mapNotNull { (dateStr, kg) ->
                    if (kg <= 0.0) return@mapNotNull null
                    if (!effectiveReplace && weightLedger[dateStr] == kg.toString()) return@mapNotNull null
                    val localDate = try { LocalDate.parse(dateStr) } catch (_: Exception) { return@mapNotNull null }
                    if (localDate.isAfter(today)) return@mapNotNull null
                    val dayMorning = localDate.atStartOfDay(zoneId).toInstant().plusSeconds(8 * 3600L)
                    val recordTime = if (localDate == today && dayMorning.isAfter(now)) now else dayMorning
                    changedWeights.add(dateStr to kg)
                    WeightRecord(
                        time = recordTime,
                        zoneOffset = zoneId.rules.getOffset(recordTime),
                        weight = Mass.kilograms(kg),
                        metadata = Metadata(
                            clientRecordId = "healthhub_weight_$dateStr",
                            clientRecordVersion = version,
                            recordingMethod = Metadata.RECORDING_METHOD_MANUAL_ENTRY
                        )
                    )
                }
                weightRecords.chunked(100).forEach { batch -> client.insertRecords(batch) }
                if (changedWeights.isNotEmpty()) {
                    HealthConnectLedgerStore.saveLedger(
                        context,
                        HealthConnectLedgerStore.KEY_WEIGHT_PREFIX,
                        changedWeights.associate { it.first to it.second.toString() }
                    )
                }
                weightsSyncedCount = weightRecords.size
            }

            if (effectiveReplace) {
                HealthConnectLedgerStore.markOneTimeBackfillDone(context, oneTimeBackfillFlagKey)
            }

            val totalKcal = scopedMeals.sumOf { it.calories }
            val dedupeSummary = buildString {
                if (skippedExternalTotal > 0) append(", skippedExternal=$skippedExternalTotal")
                if (cleanedObsoleteTotal > 0) append(", cleanedDuplicates=$cleanedObsoleteTotal")
            }
            val summaryMsg = if (effectiveReplace) {
                "Backfilled ${nutritionRecords.size} meals across ${mealsByDate.size} days and $weightsSyncedCount weights to Health Connect$dedupeSummary"
            } else {
                "Incremental sync: inserted=${nutritionRecords.size}, unchanged=$unchangedCount, weightsInserted=$weightsSyncedCount$dedupeSummary"
            }
            HistoryBackfillResult(
                mealsSynced = nutritionRecords.size,
                mealDaysCount = mealsByDate.size,
                weightsSynced = weightsSyncedCount,
                replacedLegacyRecords = replacedLegacy,
                syncResult = HealthSyncResult.Success(nutritionRecords.size + weightsSyncedCount, totalKcal, summaryMsg)
            )
        } catch (e: Exception) {
            Log.e(TAG, "Historical backfill to Health Connect failed", e)
            HistoryBackfillResult(0, 0, 0, false, HealthSyncResult.Error(e, e.localizedMessage ?: "Historical backfill failed"))
        }
    }

    suspend fun synchronizeDailyHealthData(
        context: Context,
        dateStr: String,
        meals: List<MealEntity>,
        fallbackActiveBurnKcal: Int,
        fallbackTotalBurnKcal: Int,
        fallbackIntakeKcal: Int
    ): BidirectionalHealthSyncResult {
        val expenditureSnapshot = readDailyCaloricExpenditure(context, dateStr, fallbackActiveBurnKcal, fallbackTotalBurnKcal)
        val totalEnergyKcal = if (meals.isNotEmpty()) meals.sumOf { it.calories } else fallbackIntakeKcal
        val totalProteinG = meals.sumOf { it.proteinG }
        val totalCarbsG = meals.sumOf { it.carbsG }
        val totalFatG = meals.sumOf { it.fatG }
        val totalSodiumMg = meals.sumOf { it.sodiumMg }

        val pushResult = pushNutrientLogs(context, dateStr, meals, totalEnergyKcal)
        val pushedIds = (pushResult as? HealthSyncResult.Success)?.pushedRecordIds ?: emptyList()

        val nutrientSummary = NutrientPushSummary(
            date = dateStr,
            pushedMealsCount = meals.size,
            totalEnergyKcal = totalEnergyKcal,
            totalProteinG = totalProteinG,
            totalCarbsG = totalCarbsG,
            totalFatG = totalFatG,
            totalSodiumMg = totalSodiumMg,
            recordIds = pushedIds,
            isPushedToSystemHealthConnect = pushResult is HealthSyncResult.Success
        )

        val netBalance = totalEnergyKcal - expenditureSnapshot.totalCaloriesBurnedKcal
        val netSign = if (netBalance > 0) "+" else ""
        val statusMsg = when (pushResult) {
            is HealthSyncResult.Success ->
                "✅ Health Connect Sync: ดึงเผาผลาญ ${expenditureSnapshot.totalCaloriesBurnedKcal} kcal (Active ${expenditureSnapshot.activeCaloriesBurnedKcal} kcal) • ส่งอาหาร ${meals.size} มื้อ ($totalEnergyKcal kcal, P:${totalProteinG.roundToInt()}g, Na:${totalSodiumMg}mg) • Net $netSign$netBalance kcal"
            is HealthSyncResult.PermissionRequired ->
                "🔐 กรุณาอนุมัติสิทธิ์ Google Health Connect เพื่อส่งรายการอาหาร ${meals.size} มื้อ ($totalEnergyKcal kcal)"
            is HealthSyncResult.Unavailable ->
                "⚠️ ไม่พบ Google Health Connect บนเครื่องนี้ (${pushResult.reason})"
            is HealthSyncResult.Error ->
                "❌ ส่งรายการอาหารเข้า Health Connect ไม่สำเร็จ: ${pushResult.message}"
        }

        return BidirectionalHealthSyncResult(
            date = dateStr,
            expenditure = expenditureSnapshot,
            nutrientPush = nutrientSummary,
            netEnergyBalanceKcal = netBalance,
            syncResult = pushResult,
            statusMessage = statusMsg
        )
    }

    suspend fun syncWeight(context: Context, weightKg: Double, dateStr: String): HealthSyncResult = syncMutex.withLock {
        if (!isHealthConnectAvailable(context)) return@withLock HealthSyncResult.Unavailable("Health Connect unavailable")
        if (weightKg <= 0.0) return@withLock HealthSyncResult.Success(0, 0, "No weight to push")
        return@withLock try {
            val client = HealthConnectClient.getOrCreate(context)
            val granted = client.permissionController.getGrantedPermissions()
            if (!granted.contains(HealthPermission.getWritePermission(WeightRecord::class))) {
                return@withLock HealthSyncResult.PermissionRequired(setOf(HealthPermission.getWritePermission(WeightRecord::class)))
            }
            val weightLedger = HealthConnectLedgerStore.loadLedger(context, HealthConnectLedgerStore.KEY_WEIGHT_PREFIX)
            if (weightLedger[dateStr] == weightKg.toString()) {
                return@withLock HealthSyncResult.Success(0, 0, "Weight ${weightKg}kg for $dateStr already synced")
            }
            val (startInstant, _) = resolveDayTimeWindow(dateStr)
            val now = Instant.now()
            val targetTime = startInstant.plusSeconds(3600 * 8)
            val recordTime = if (targetTime.isAfter(now)) now else targetTime
            val record = WeightRecord(
                time = recordTime,
                zoneOffset = ZoneId.systemDefault().rules.getOffset(recordTime),
                weight = Mass.kilograms(weightKg),
                metadata = Metadata(
                    clientRecordId = "healthhub_weight_$dateStr",
                    clientRecordVersion = System.currentTimeMillis(),
                    recordingMethod = Metadata.RECORDING_METHOD_MANUAL_ENTRY
                )
            )
            val res = client.insertRecords(listOf(record))
            HealthConnectLedgerStore.saveLedger(context, HealthConnectLedgerStore.KEY_WEIGHT_PREFIX, mapOf(dateStr to weightKg.toString()))
            HealthSyncResult.Success(1, 0, "Pushed weight ${weightKg}kg to Health Connect", res.recordIdsList)
        } catch (e: Exception) {
            HealthSyncResult.Error(e, "Failed to push weight: ${e.message}")
        }
    }

    suspend fun syncHydration(context: Context, volumeMl: Int, dateStr: String): HealthSyncResult = syncMutex.withLock {
        if (!isHealthConnectAvailable(context)) return@withLock HealthSyncResult.Unavailable("Health Connect unavailable")
        if (volumeMl <= 0) return@withLock HealthSyncResult.Success(0, 0, "No hydration to push")
        return@withLock try {
            val client = HealthConnectClient.getOrCreate(context)
            val granted = client.permissionController.getGrantedPermissions()
            if (!granted.contains(HealthPermission.getWritePermission(HydrationRecord::class))) {
                return@withLock HealthSyncResult.PermissionRequired(setOf(HealthPermission.getWritePermission(HydrationRecord::class)))
            }
            val hydrationLedger = HealthConnectLedgerStore.loadLedger(context, HealthConnectLedgerStore.KEY_HYDRATION_PREFIX)
            if (hydrationLedger[dateStr] == volumeMl.toString()) {
                return@withLock HealthSyncResult.Success(0, 0, "Hydration ${volumeMl}ml for $dateStr already synced")
            }
            val (startInstant, endInstant) = resolveDayTimeWindow(dateStr)
            val now = Instant.now()
            val safeEnd = if (endInstant.isAfter(now)) {
                if (now.isAfter(startInstant.plusSeconds(60))) now else startInstant.plusSeconds(60)
            } else {
                endInstant
            }
            val record = HydrationRecord(
                startTime = startInstant,
                startZoneOffset = ZoneId.systemDefault().rules.getOffset(startInstant),
                endTime = safeEnd,
                endZoneOffset = ZoneId.systemDefault().rules.getOffset(safeEnd),
                volume = Volume.milliliters(volumeMl.toDouble()),
                metadata = Metadata(
                    clientRecordId = "healthhub_hydration_$dateStr",
                    clientRecordVersion = System.currentTimeMillis(),
                    recordingMethod = Metadata.RECORDING_METHOD_MANUAL_ENTRY
                )
            )
            val res = client.insertRecords(listOf(record))
            HealthConnectLedgerStore.saveLedger(context, HealthConnectLedgerStore.KEY_HYDRATION_PREFIX, mapOf(dateStr to volumeMl.toString()))
            HealthSyncResult.Success(1, 0, "Pushed hydration ${volumeMl}ml to Health Connect", res.recordIdsList)
        } catch (e: Exception) {
            HealthSyncResult.Error(e, "Failed to push hydration: ${e.message}")
        }
    }

    /**
     * Scans recent Health Connect nutrition records and deletes duplicate own-package entries
     * (either extra HealthHub copies of the same meal or HealthHub copies that overlap an external
     * writer such as Health Sync).
     */
    suspend fun cleanupDuplicateOwnNutritionRecords(
        context: Context,
        daysBack: Long = 30L
    ): HealthSyncResult = syncMutex.withLock {
        if (!isHealthConnectAvailable(context)) {
            return@withLock HealthSyncResult.Unavailable("Google Health Connect is not available on this device.")
        }
        return@withLock try {
            val client = HealthConnectClient.getOrCreate(context)
            val granted = client.permissionController.getGrantedPermissions()
            if (!granted.contains(HealthPermission.getReadPermission(NutritionRecord::class)) ||
                !granted.contains(HealthPermission.getWritePermission(NutritionRecord::class))
            ) {
                return@withLock HealthSyncResult.PermissionRequired(REQUIRED_PERMISSIONS)
            }

            val zoneId = ZoneId.systemDefault()
            val today = LocalDate.now(zoneId)
            val start = today.minusDays(daysBack.coerceAtLeast(1L)).atStartOfDay(zoneId).toInstant()
            val end = Instant.now()
            val records = mutableListOf<NutritionRecord>()
            var pageToken: String? = null
            do {
                val res = client.readRecords(
                    ReadRecordsRequest(
                        recordType = NutritionRecord::class,
                        timeRangeFilter = TimeRangeFilter.between(start, end),
                        pageToken = pageToken
                    )
                )
                records.addAll(res.records)
                pageToken = res.pageToken
            } while (!pageToken.isNullOrBlank())

            val selfPkg = context.packageName
            val byDate = records.groupBy { it.startTime.atZone(zoneId).toLocalDate().toString() }
            val idsToDelete = linkedSetOf<String>()

            byDate.forEach { (_, dayRecords) ->
                val external = dayRecords.filter { it.metadata.dataOrigin.packageName != selfPkg }
                val own = dayRecords.filter { it.metadata.dataOrigin.packageName == selfPkg }
                val availableExt = external.toMutableList()
                val keptOwnKeys = mutableSetOf<String>()

                own.sortedByDescending { it.metadata.lastModifiedTime }.forEach { ownRec ->
                    val kcal = ownRec.energy?.inKilocalories?.roundToInt() ?: 0
                    val protein = ownRec.protein?.inGrams ?: 0.0
                    val normName = HealthConnectNutritionMapper.normalizeMealName(ownRec.name.orEmpty())
                    val extIdx = availableExt.indexOfFirst { ext ->
                        val extKcal = ext.energy?.inKilocalories?.roundToInt() ?: 0
                        val extProtein = ext.protein?.inGrams ?: 0.0
                        val extName = HealthConnectNutritionMapper.normalizeMealName(ext.name.orEmpty())
                        kotlin.math.abs(extKcal - kcal) <= 5 && (
                            (normName.isNotEmpty() && extName.isNotEmpty() &&
                                (extName == normName || extName.contains(normName) || normName.contains(extName))) ||
                                (kotlin.math.abs(extProtein - protein) <= 2.0 &&
                                    (ext.mealType == ownRec.mealType || ext.mealType == MealType.MEAL_TYPE_UNKNOWN))
                            )
                    }
                    if (extIdx >= 0) {
                        availableExt.removeAt(extIdx)
                        idsToDelete.add(ownRec.metadata.id)
                    } else {
                        val key = "${ownRec.mealType}|$normName|$kcal"
                        if (!keptOwnKeys.add(key)) {
                            idsToDelete.add(ownRec.metadata.id)
                        }
                    }
                }
            }

            if (idsToDelete.isNotEmpty()) {
                idsToDelete.toList().chunked(100).forEach { chunk ->
                    client.deleteRecords(NutritionRecord::class, chunk, emptyList())
                }
            }

            val msg = if (idsToDelete.isEmpty()) {
                "✅ ไม่พบรายการอาหารซ้ำใน Health Connect ($daysBack วันล่าสุด)"
            } else {
                "🧹 ล้างรายการอาหารซ้ำใน Health Connect ออก ${idsToDelete.size} รายการแล้ว!"
            }
            HealthSyncResult.Success(idsToDelete.size, 0, msg)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to cleanup duplicate Health Connect meals", e)
            HealthSyncResult.Error(e, e.localizedMessage ?: "ล้างรายการซ้ำไม่สำเร็จ")
        }
    }

    suspend fun pushFullEcosystemSync(
        context: Context,
        dateStr: String,
        meals: List<MealEntity>,
        weightKg: Double = 0.0,
        waterMl: Int = 0
    ): HealthSyncResult {
        val mealResult = pushNutrientLogs(context, dateStr, meals)
        if (weightKg > 0.0) {
            try { syncWeight(context, weightKg, dateStr) } catch (_: Exception) {}
        }
        if (waterMl > 0) {
            try { syncHydration(context, waterMl, dateStr) } catch (_: Exception) {}
        }
        return mealResult
    }

    data class WatchTelemetryPullResult(
        val sleeps: List<SleepEntity> = emptyList(),
        val bodyComps: List<BodyCompEntity> = emptyList(),
        val workouts: List<WorkoutEntity> = emptyList(),
        val grantedCategories: Set<String> = emptySet(),
        val summaryMessage: String = "",
    )

    private fun mapExerciseTypeLabel(exerciseType: Int): String = when (exerciseType) {
        ExerciseSessionRecord.EXERCISE_TYPE_RUNNING,
        ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL -> "Running"
        ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> "Walking"
        ExerciseSessionRecord.EXERCISE_TYPE_HIKING -> "Hiking"
        ExerciseSessionRecord.EXERCISE_TYPE_BIKING,
        ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY -> "Cycling"
        ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_OPEN_WATER,
        ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL -> "Swimming"
        ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING,
        ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING -> "Strength Training"
        ExerciseSessionRecord.EXERCISE_TYPE_YOGA -> "Yoga"
        ExerciseSessionRecord.EXERCISE_TYPE_PILATES -> "Pilates"
        ExerciseSessionRecord.EXERCISE_TYPE_HIGH_INTENSITY_INTERVAL_TRAINING -> "HIIT"
        else -> "Workout"
    }

    suspend fun hasAnyWatchReadPermission(context: Context): Boolean {
        val granted = getGrantedPermissions(context)
        return granted.any { it in HealthConnectNutritionMapper.WATCH_TELEMETRY_READ_PERMISSIONS }
    }

    private suspend fun <T : androidx.health.connect.client.records.Record> readAllRecordsPaged(
        client: HealthConnectClient,
        recordType: kotlin.reflect.KClass<T>,
        timeRangeFilter: TimeRangeFilter
    ): List<T> {
        val all = mutableListOf<T>()
        var pageToken: String? = null
        do {
            val res = client.readRecords(
                ReadRecordsRequest(
                    recordType = recordType,
                    timeRangeFilter = timeRangeFilter,
                    pageToken = pageToken
                )
            )
            all.addAll(res.records)
            pageToken = res.pageToken
        } while (!pageToken.isNullOrBlank())
        return all
    }

    private fun mergeTimeIntervals(intervals: List<Pair<Instant, Instant>>): List<Pair<Instant, Instant>> {
        if (intervals.isEmpty()) return emptyList()
        val sorted = intervals.filter { it.second.isAfter(it.first) }.sortedBy { it.first }
        if (sorted.isEmpty()) return emptyList()
        val merged = mutableListOf(sorted.first())
        for (i in 1 until sorted.size) {
            val (s, e) = sorted[i]
            val last = merged.last()
            if (!s.isAfter(last.second)) {
                merged[merged.lastIndex] = last.first to if (e.isAfter(last.second)) e else last.second
            } else {
                merged.add(s to e)
            }
        }
        return merged
    }

    suspend fun pullWatchTelemetryFromHealthConnect(
        context: Context,
        daysBack: Long = 7L,
    ): WatchTelemetryPullResult {
        if (!isHealthConnectAvailable(context)) {
            return WatchTelemetryPullResult(
                summaryMessage = "⚠️ อุปกรณ์นี้ยังไม่รองรับ Health Connect"
            )
        }
        return try {
            val client = HealthConnectClient.getOrCreate(context)
            val granted = client.permissionController.getGrantedPermissions()
            val zoneId = ZoneId.systemDefault()
            val now = Instant.now()
            val start = LocalDate.now(zoneId).minusDays(daysBack.coerceAtLeast(1L)).atStartOfDay(zoneId).toInstant()
            val range = TimeRangeFilter.between(start, now)

            val canReadSleep = granted.contains(HealthPermission.getReadPermission(SleepSessionRecord::class))
            val canReadExercise = granted.contains(HealthPermission.getReadPermission(ExerciseSessionRecord::class))
            val canReadDistance = granted.contains(HealthPermission.getReadPermission(DistanceRecord::class))
            val canReadHr = granted.contains(HealthPermission.getReadPermission(HeartRateRecord::class))
            val canReadHrv = granted.contains(HealthPermission.getReadPermission(HeartRateVariabilityRmssdRecord::class))
            val canReadActiveCal = granted.contains(HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class))
            val canReadWeight = granted.contains(HealthPermission.getReadPermission(WeightRecord::class))
            val canReadBodyFat = granted.contains(HealthPermission.getReadPermission(BodyFatRecord::class))
            val canReadWaterMass = granted.contains(HealthPermission.getReadPermission(BodyWaterMassRecord::class))

            val grantedCategories = linkedSetOf<String>()
            val sleeps = mutableListOf<SleepEntity>()
            val bodyComps = mutableListOf<BodyCompEntity>()
            val workouts = mutableListOf<WorkoutEntity>()

            if (canReadSleep) {
                grantedCategories.add("SLEEP")
                val sleepSessions = runCatching {
                    readAllRecordsPaged(client, SleepSessionRecord::class, range)
                }.getOrDefault(emptyList())

                val byWakeDate = sleepSessions.groupBy { it.endTime.atZone(zoneId).toLocalDate().toString() }
                byWakeDate.forEach { (dateIso, sessions) ->
                    val mergedWindows = mergeTimeIntervals(sessions.map { it.startTime to it.endTime })
                    val totalMinutes = mergedWindows.sumOf { Duration.between(it.first, it.second).toMinutes().coerceAtLeast(0L) }
                    if (totalMinutes <= 0L) return@forEach
                    val deepIntervals = sessions.flatMap { session ->
                        session.stages
                            .filter { it.stage == SleepSessionRecord.STAGE_TYPE_DEEP }
                            .map { it.startTime to it.endTime }
                    }
                    val deepMinutes = mergeTimeIntervals(deepIntervals)
                        .sumOf { Duration.between(it.first, it.second).toMinutes().coerceAtLeast(0L) }
                    val deepPct = if (deepMinutes > 0L) ((deepMinutes * 100.0) / totalMinutes).roundToInt().coerceIn(0, 100) else 0

                    val avgHr = if (canReadHr) {
                        val hrSamples = mutableListOf<Double>()
                        mergedWindows.forEach { (ws, we) ->
                            runCatching {
                                readAllRecordsPaged(client, HeartRateRecord::class, TimeRangeFilter.between(ws, we))
                                    .flatMap { it.samples }
                                    .map { it.beatsPerMinute.toDouble() }
                                    .filter { it in 30.0..150.0 }
                            }.getOrNull()?.let { hrSamples.addAll(it) }
                        }
                        if (hrSamples.isNotEmpty()) hrSamples.average().roundToInt() else 0
                    } else 0

                    val avgHrv = if (canReadHrv) {
                        val hrvVals = mutableListOf<Double>()
                        mergedWindows.forEach { (ws, we) ->
                            runCatching {
                                readAllRecordsPaged(client, HeartRateVariabilityRmssdRecord::class, TimeRangeFilter.between(ws, we))
                                    .map { it.heartRateVariabilityMillis }
                                    .filter { it in 5.0..250.0 }
                            }.getOrNull()?.let { hrvVals.addAll(it) }
                        }
                        if (hrvVals.isNotEmpty()) hrvVals.average().roundToInt() else 0
                    } else 0

                    val durationHours = ((totalMinutes / 60.0) * 100.0).roundToInt() / 100.0
                    sleeps.add(
                        SleepEntity(
                            date = dateIso,
                            durationHours = durationHours,
                            sleepScore = 0, // Score comes from Watch screenshot AI merge
                            deepSleepPct = deepPct,
                            avgHr = avgHr,
                            avgHrvMs = avgHrv,
                            isSynced = false,
                        )
                    )
                }
            }

            if (canReadWeight || canReadBodyFat || canReadWaterMass) {
                grantedCategories.add("BODYCOMP")
                val weightByDate = mutableMapOf<String, Double>()
                val fatByDate = mutableMapOf<String, Double>()
                val waterMassByDate = mutableMapOf<String, Double>()

                if (canReadWeight) {
                    runCatching { readAllRecordsPaged(client, WeightRecord::class, range) }
                        .getOrDefault(emptyList())
                        .sortedBy { it.time }
                        .forEach { weightByDate[it.time.atZone(zoneId).toLocalDate().toString()] = it.weight.inKilograms }
                }
                if (canReadBodyFat) {
                    runCatching { readAllRecordsPaged(client, BodyFatRecord::class, range) }
                        .getOrDefault(emptyList())
                        .sortedBy { it.time }
                        .forEach { fatByDate[it.time.atZone(zoneId).toLocalDate().toString()] = it.percentage.value }
                }
                if (canReadWaterMass) {
                    runCatching { readAllRecordsPaged(client, BodyWaterMassRecord::class, range) }
                        .getOrDefault(emptyList())
                        .sortedBy { it.time }
                        .forEach { waterMassByDate[it.time.atZone(zoneId).toLocalDate().toString()] = it.mass.inKilograms }
                }

                val allDates = (weightByDate.keys + fatByDate.keys + waterMassByDate.keys).toSortedSet()
                allDates.forEach { dateIso ->
                    val w = ((weightByDate[dateIso] ?: 0.0) * 10.0).roundToInt() / 10.0
                    val bf = ((fatByDate[dateIso] ?: 0.0) * 10.0).roundToInt() / 10.0
                    val waterMass = waterMassByDate[dateIso] ?: 0.0
                    val waterPct = if (w > 0.0 && waterMass > 0.0) {
                        ((waterMass / w) * 1000.0).roundToInt() / 10.0
                    } else 0.0
                    if (w > 0.0 || bf > 0.0 || waterPct > 0.0) {
                        bodyComps.add(
                            BodyCompEntity(
                                date = dateIso,
                                sourceDevice = "Health Connect",
                                weightKg = w,
                                bodyFatPct = bf,
                                smmKg = 0.0, // Keep SMM/APT for Watch/Scale AI screenshots (don't confuse Lean Mass with SMM)
                                waterPct = waterPct,
                                aptCm = 0.0,
                                visceralFat = 0,
                                isSynced = false,
                            )
                        )
                    }
                }
            }

            if (canReadExercise) {
                grantedCategories.add("WORKOUT")
                val rawSessions = runCatching {
                    readAllRecordsPaged(client, ExerciseSessionRecord::class, range)
                }.getOrDefault(emptyList())

                // Deduplicate overlapping multi-source exercise sessions (keep longest/richest)
                val dedupedSessions = mutableListOf<ExerciseSessionRecord>()
                rawSessions.sortedByDescending { Duration.between(it.startTime, it.endTime).toMillis() }.forEach { candidate ->
                    val overlapsExisting = dedupedSessions.any { kept ->
                        candidate.exerciseType == kept.exerciseType &&
                            candidate.startTime.isBefore(kept.endTime) &&
                            candidate.endTime.isAfter(kept.startTime)
                    }
                    if (!overlapsExisting) dedupedSessions.add(candidate)
                }

                dedupedSessions.sortedBy { it.startTime }.forEach { session ->
                    val durMin = Duration.between(session.startTime, session.endTime).toMinutes().toInt().coerceAtLeast(0)
                    val sessRange = TimeRangeFilter.between(session.startTime, session.endTime)
                    val distKm = if (canReadDistance) {
                        runCatching {
                            val meters = client.aggregate(AggregateRequest(setOf(DistanceRecord.DISTANCE_TOTAL), sessRange))
                                .get(DistanceRecord.DISTANCE_TOTAL)?.inMeters ?: 0.0
                            ((meters / 1000.0) * 100.0).roundToInt() / 100.0
                        }.getOrDefault(0.0)
                    } else 0.0

                    val typeLabel = mapExerciseTypeLabel(session.exerciseType)
                    // Skip short incidental daily walks (<10 min and <1 km)
                    if (typeLabel == "Walking" && durMin < 10 && distKm < 1.0) return@forEach

                    val kcal = if (canReadActiveCal) {
                        runCatching {
                            client.aggregate(AggregateRequest(setOf(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL), sessRange))
                                .get(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)?.inKilocalories?.roundToInt() ?: 0
                        }.getOrDefault(0)
                    } else 0

                    val avgHr = if (canReadHr) {
                        runCatching {
                            val samples = readAllRecordsPaged(client, HeartRateRecord::class, sessRange)
                                .flatMap { it.samples }.map { it.beatsPerMinute.toDouble() }
                                .filter { it in 35.0..230.0 }
                            if (samples.isNotEmpty()) samples.average().roundToInt() else 0
                        }.getOrDefault(0)
                    } else 0

                    val dateIso = session.startTime.atZone(zoneId).toLocalDate().toString()
                    val title = session.title?.trim().takeUnless { it.isNullOrBlank() } ?: "$typeLabel (Health Connect)"
                    workouts.add(
                        WorkoutEntity(
                            date = dateIso,
                            type = typeLabel,
                            title = title,
                            distanceKm = distKm,
                            durationMin = durMin,
                            activeBurnKcal = kcal,
                            avgHr = avgHr,
                            elevationDPlus = 0,
                            cadence = 0,
                            gctMs = 0,
                            isSynced = false,
                        )
                    )
                }
            }

            val summary = if (grantedCategories.isEmpty()) {
                "🔐 ยังไม่ได้อนุญาตสิทธิ์อ่าน การนอน / สรีระ / ออกกำลังกาย ใน Health Connect"
            } else {
                "✅ ดึงข้อมูลนาฬิกาจาก Health Connect แล้ว: การนอน ${sleeps.size} คืน • สรีระ ${bodyComps.size} วัน • ออกกำลังกาย ${workouts.size} รายการ"
            }
            WatchTelemetryPullResult(
                sleeps = sleeps,
                bodyComps = bodyComps,
                workouts = workouts,
                grantedCategories = grantedCategories,
                summaryMessage = summary,
            )
        } catch (e: SecurityException) {
            Log.w(TAG, "Watch telemetry read SecurityException: ${e.message}")
            WatchTelemetryPullResult(
                summaryMessage = "🔐 ต้องอนุญาตสิทธิ์อ่านข้อมูลสุขภาพใน Health Connect ก่อน"
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to pull watch telemetry from Health Connect", e)
            WatchTelemetryPullResult(
                summaryMessage = "⚠️ ดึงข้อมูลนาฬิกาไม่สำเร็จ: ${e.localizedMessage ?: e.javaClass.simpleName}"
            )
        }
    }
}
