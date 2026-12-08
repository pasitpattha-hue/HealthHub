package com.example.data.health

import android.content.Context
import android.util.Log
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.HydrationRecord
import androidx.health.connect.client.records.MealType
import androidx.health.connect.client.records.NutritionRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Mass
import androidx.health.connect.client.units.Volume
import com.example.data.local.MealEntity
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.roundToInt

sealed class HealthSyncResult {
    data class Success(
        val recordsCount: Int,
        val totalKcal: Int,
        val message: String,
        val pushedRecordIds: List<String> = emptyList()
    ) : HealthSyncResult()

    data class PermissionRequired(
        val permissions: Set<String>,
        val message: String = "Google Health Connect permissions required"
    ) : HealthSyncResult()

    data class Unavailable(
        val reason: String
    ) : HealthSyncResult()

    data class Error(
        val exception: Throwable,
        val message: String
    ) : HealthSyncResult()
}

/**
 * Snapshot of daily caloric expenditure read from the Health Connect system repository
 * (ActiveCaloriesBurnedRecord & TotalCaloriesBurnedRecord), with local fallback when offline.
 */
data class CaloricExpenditureSnapshot(
    val date: String,
    val activeCaloriesBurnedKcal: Int,
    val totalCaloriesBurnedKcal: Int,
    val activeRecordsCount: Int,
    val totalRecordsCount: Int,
    val isFromSystemHealthConnect: Boolean,
    val sourceLabel: String
)

/**
 * Summary of nutrient logs pushed from the app to the Health Connect system repository.
 */
data class NutrientPushSummary(
    val date: String,
    val pushedMealsCount: Int,
    val totalEnergyKcal: Int,
    val totalProteinG: Double,
    val totalCarbsG: Double,
    val totalFatG: Double,
    val totalSodiumMg: Int,
    val recordIds: List<String>,
    val isPushedToSystemHealthConnect: Boolean
)

/**
 * Combined result of a bidirectional Health Connect synchronization pass:
 * 1) Reading daily caloric expenditure (Active + Total kcal burned)
 * 2) Pushing daily nutrient logs (NutritionRecord: Energy, Protein, Carbs, Fat, Sodium)
 */
data class BidirectionalHealthSyncResult(
    val date: String,
    val expenditure: CaloricExpenditureSnapshot,
    val nutrientPush: NutrientPushSummary,
    val netEnergyBalanceKcal: Int,
    val syncResult: HealthSyncResult,
    val statusMessage: String
)

/**
 * Result of a multi-day historical backfill of Nutrition & Weight records into Health Connect.
 */
data class HistoryBackfillResult(
    val mealsSynced: Int,
    val mealDaysCount: Int,
    val weightsSynced: Int,
    val replacedLegacyRecords: Boolean,
    val syncResult: HealthSyncResult
)

data class NutritionSyncDiff(
    val toInsert: List<Pair<MealEntity, String>>,
    val toDeleteClientIds: List<String>,
    val unchangedCount: Int
)

/**
 * Data synchronization layer using the Android Health Connect SDK to:
 * 1. Read daily caloric expenditure (ActiveCaloriesBurnedRecord & TotalCaloriesBurnedRecord)
 * 2. Push nutrient logs (NutritionRecord with Energy, Protein, Carbs, Fat, Sodium, MealType)
 *    from the app to the system health repository.
 */
class GoogleHealthSyncManager {

    companion object {
        private const val TAG = "GoogleHealthSync"
        private val syncMutex = Mutex()
        private const val LEDGER_PREFS = "health_connect_sync_ledger"
        const val FULL_BACKFILL_FLAG_V3 = "health_connect_full_backfill_done_v3"
        private const val KEY_MEAL_PREFIX = "meal|"
        private const val KEY_WEIGHT_PREFIX = "weight|"
        private const val KEY_HYDRATION_PREFIX = "hydration|"

        /**
         * Nutrition read/write permissions required for pushing and verifying NutritionRecords.
         */
        val REQUIRED_PERMISSIONS: Set<String> = setOf(
            HealthPermission.getWritePermission(NutritionRecord::class),
            HealthPermission.getReadPermission(NutritionRecord::class)
        )

        /**
         * Caloric expenditure read permissions for reading Active & Total Calories Burned.
         */
        val EXPENDITURE_PERMISSIONS: Set<String> = setOf(
            HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
            HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class)
        )

        /**
         * Complete set of Health Connect permissions for bidirectional synchronization
         * (Read Caloric Expenditure + Read/Write Nutrient Logs).
         */
        val ALL_SYNC_PERMISSIONS: Set<String> = REQUIRED_PERMISSIONS + EXPENDITURE_PERMISSIONS

        /**
         * Permissions for Body Weight (Visbody / Scale)
         */
        val WEIGHT_PERMISSIONS: Set<String> = setOf(
            HealthPermission.getWritePermission(WeightRecord::class),
            HealthPermission.getReadPermission(WeightRecord::class)
        )

        /**
         * Permissions for Hydration (Water Intake)
         */
        val HYDRATION_PERMISSIONS: Set<String> = setOf(
            HealthPermission.getWritePermission(HydrationRecord::class),
            HealthPermission.getReadPermission(HydrationRecord::class)
        )

        /**
         * Complete Ecosystem permissions covering Nutrition, Caloric Burn, Weight, and Water
         * (bridging Samsung Health, MyFitnessPal, Google Health, and Huawei Health).
         */
        val ECOSYSTEM_PERMISSIONS: Set<String> = ALL_SYNC_PERMISSIONS + WEIGHT_PERMISSIONS + HYDRATION_PERMISSIONS

        private fun mealDedupeKey(meal: MealEntity): String {
            val normalizedName = meal.name.trim().lowercase().replace(Regex("\\s+"), " ")
            val mealTypeCode = mapMealType(meal.mealType)
            return "${meal.date}|$mealTypeCode|$normalizedName|${meal.calories}|${meal.proteinG.roundToInt()}"
        }

        fun buildStableMealClientRecordId(meal: MealEntity, occurrenceIndex: Int = 0): String {
            val signature = "${mealDedupeKey(meal)}|$occurrenceIndex"
            val digest = MessageDigest.getInstance("SHA-256").digest(signature.toByteArray(Charsets.UTF_8))
            val hex = digest.take(8).joinToString("") { "%02x".format(it) }
            return "hh_meal_${meal.date}_$hex"
        }

        fun assignStableMealClientRecordIds(meals: List<MealEntity>): List<Pair<MealEntity, String>> {
            val counts = mutableMapOf<String, Int>()
            return meals.map { meal ->
                val key = mealDedupeKey(meal)
                val occ = counts.getOrDefault(key, 0)
                counts[key] = occ + 1
                meal to buildStableMealClientRecordId(meal, occ)
            }
        }

        fun buildMealClientRecordId(meal: MealEntity, fallbackIndex: Int = 0): String =
            buildStableMealClientRecordId(meal, fallbackIndex)

        fun buildMealClientRecordId(dateStr: String, mealId: Long): String =
            "healthhub_meal_${dateStr}_${mealId}"

        fun buildMealContentFingerprint(meal: MealEntity): String =
            "${meal.date}|${mapMealType(meal.mealType)}|${meal.name.trim()}|${meal.calories}|${meal.proteinG}|${meal.carbsG}|${meal.fatG}|${meal.sodiumMg}|${meal.sugarG}|${meal.fiberG}"

        fun computeNutritionSyncDiff(
            meals: List<MealEntity>,
            existingLedger: Map<String, String>,
            targetDates: Set<String>
        ): NutritionSyncDiff {
            val desiredEntries = LinkedHashMap<String, Pair<MealEntity, String>>()
            meals.groupBy { it.date }.toSortedMap().forEach { (_, dayMeals) ->
                assignStableMealClientRecordIds(dayMeals).forEach { (meal, clientId) ->
                    desiredEntries[clientId] = meal to buildMealContentFingerprint(meal)
                }
            }

            val toInsert = mutableListOf<Pair<MealEntity, String>>()
            val toDeleteClientIds = mutableListOf<String>()
            var unchangedCount = 0

            desiredEntries.forEach { (clientId, pair) ->
                val (meal, fingerprint) = pair
                val previous = existingLedger[clientId]
                if (previous == fingerprint) {
                    unchangedCount++
                } else {
                    if (previous != null) {
                        toDeleteClientIds.add(clientId)
                    }
                    toInsert.add(meal to clientId)
                }
            }

            existingLedger.keys.forEach { oldClientId ->
                val embeddedDate = oldClientId.removePrefix("hh_meal_").substringBefore("_")
                if (embeddedDate in targetDates && oldClientId !in desiredEntries) {
                    toDeleteClientIds.add(oldClientId)
                }
            }

            return NutritionSyncDiff(
                toInsert = toInsert,
                toDeleteClientIds = toDeleteClientIds.distinct(),
                unchangedCount = unchangedCount
            )
        }

        fun mapMealType(typeString: String): Int {
            val normalized = typeString.trim().lowercase()
            return when {
                normalized.contains("breakfast") ||
                    normalized.contains("เช้า") ||
                    normalized.contains("มื้อสาย") ||
                    normalized.contains("มื้อช๋า") ->
                    MealType.MEAL_TYPE_BREAKFAST
                normalized.contains("lunch") ||
                    normalized.contains("กลางวัน") ||
                    normalized.contains("กลางภัน") ||
                    normalized.contains("เที่ยง") ||
                    normalized.contains("มื้อหลัก") ||
                    normalized.contains("มืๅอหลัก") ||
                    normalized.contains("อาหารหลัก") ||
                    normalized.contains("อาหารจานหลัก") ->
                    MealType.MEAL_TYPE_LUNCH
                normalized.contains("dinner") ||
                    normalized.contains("เย็น") ||
                    normalized.contains("ค่ำ") ||
                    normalized.contains("มื้อดึก") ||
                    normalized.contains("late night") ->
                    MealType.MEAL_TYPE_DINNER
                normalized.contains("snack") ||
                    normalized.contains("ว่าง") ||
                    normalized.contains("เครื่องดื่ม") ||
                    normalized.contains("drink") ||
                    normalized.contains("beverage") ||
                    normalized.contains("dessert") ||
                    normalized.contains("อาหารเสริม") ||
                    normalized.contains("supplement") ||
                    normalized.contains("post-workout") ||
                    normalized.contains("มื้อบ่าย") ||
                    normalized.contains("มื้อเสริม") ||
                    normalized.contains("ai snap") ||
                    normalized.contains("ai camera") ->
                    MealType.MEAL_TYPE_SNACK
                else -> MealType.MEAL_TYPE_UNKNOWN
            }
        }
    }

    fun isHealthConnectAvailable(context: Context): Boolean {
        return try {
            val status = HealthConnectClient.getSdkStatus(context)
            status == HealthConnectClient.SDK_AVAILABLE
        } catch (t: Throwable) {
            Log.w(TAG, "Health Connect SDK status check failed: ${t.message}")
            false
        }
    }

    fun getSdkStatus(context: Context): Int {
        return try {
            HealthConnectClient.getSdkStatus(context)
        } catch (t: Throwable) {
            HealthConnectClient.SDK_UNAVAILABLE
        }
    }

    suspend fun getGrantedPermissions(context: Context): Set<String> {
        if (!isHealthConnectAvailable(context)) return emptySet()
        return try {
            val client = HealthConnectClient.getOrCreate(context)
            client.permissionController.getGrantedPermissions()
        } catch (e: Exception) {
            Log.w(TAG, "Error reading Health Connect permissions: ${e.message}")
            emptySet()
        }
    }

    suspend fun hasNutritionWritePermission(context: Context): Boolean {
        val granted = getGrantedPermissions(context)
        return granted.contains(HealthPermission.getWritePermission(NutritionRecord::class))
    }

    suspend fun hasPermissions(context: Context): Boolean {
        val granted = getGrantedPermissions(context)
        return granted.isNotEmpty() && granted.containsAll(REQUIRED_PERMISSIONS)
    }

    suspend fun hasAllBidirectionalPermissions(context: Context): Boolean {
        val granted = getGrantedPermissions(context)
        return granted.isNotEmpty() && granted.containsAll(ALL_SYNC_PERMISSIONS)
    }

    /**
     * Parses a YYYY-MM-DD date string into start-of-day and end-of-day Instants in the system timezone.
     */
    fun resolveDayTimeWindow(dateStr: String, zoneId: ZoneId = ZoneId.systemDefault()): Pair<Instant, Instant> {
        val localDate = try {
            LocalDate.parse(dateStr)
        } catch (_: Exception) {
            LocalDate.now(zoneId)
        }
        val startOfDay = localDate.atStartOfDay(zoneId).toInstant()
        val endOfDay = localDate.plusDays(1).atStartOfDay(zoneId).minusSeconds(1).toInstant()
        return startOfDay to endOfDay
    }

    /**
     * Resolves a deterministic time interval within [meal.date] so Health Connect places the meal
     * on the exact target date and respects meal-type time slots.
     */
    fun resolveMealTimeRange(
        meal: MealEntity,
        indexInDay: Int = 0,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Pair<Instant, Instant> {
        val localDate = try {
            LocalDate.parse(meal.date)
        } catch (_: Exception) {
            LocalDate.now(zoneId)
        }
        val now = Instant.now()
        val today = LocalDate.now(zoneId)
        val dayStart = localDate.atStartOfDay(zoneId).toInstant()
        val nominalDayEnd = localDate.plusDays(1).atStartOfDay(zoneId).minusSeconds(60).toInstant()
        val effectiveDayEnd = if (localDate == today && now.isBefore(nominalDayEnd)) {
            if (now.isAfter(dayStart.plusSeconds(120))) now else dayStart.plusSeconds(120)
        } else {
            nominalDayEnd
        }

        if (meal.timestamp > 0L) {
            val instant = Instant.ofEpochMilli(meal.timestamp)
            if (instant.atZone(zoneId).toLocalDate() == localDate) {
                val minEnd = dayStart.plusSeconds(60)
                val end = instant.coerceIn(minEnd, effectiveDayEnd)
                val start = maxOf(dayStart, end.minusSeconds(600))
                val safeStart = if (start.isBefore(end)) start else end.minusSeconds(30)
                return safeStart to end
            }
        }

        val baseOffsetSeconds = when (mapMealType(meal.mealType)) {
            MealType.MEAL_TYPE_BREAKFAST -> 8 * 3600L
            MealType.MEAL_TYPE_LUNCH -> 12 * 3600L + 1800L
            MealType.MEAL_TYPE_SNACK -> 15 * 3600L + 1800L
            MealType.MEAL_TYPE_DINNER -> 19 * 3600L
            else -> 12 * 3600L
        }
        val minStart = dayStart.plusSeconds(30)
        val maxStart = effectiveDayEnd.minusSeconds(60).let { if (it.isBefore(minStart)) minStart else it }
        val start = dayStart.plusSeconds(baseOffsetSeconds + indexInDay * 900L)
            .coerceIn(minStart, maxStart)
        val end = start.plusSeconds(1200).let { if (it.isAfter(effectiveDayEnd)) effectiveDayEnd else it }
        val safeStart = if (start.isBefore(end)) start else end.minusSeconds(30)
        return safeStart to end
    }

    /**
     * Constructs a Health Connect [NutritionRecord] from a local [MealEntity] with full macronutrients,
     * sugar, dietary fiber, sodium mass, and deduplicating clientRecordId metadata.
     */
    fun buildNutritionRecord(
        meal: MealEntity,
        startTime: Instant,
        endTime: Instant,
        zoneOffset: ZoneOffset,
        clientRecordId: String? = null
    ): NutritionRecord {
        return NutritionRecord(
            startTime = startTime,
            startZoneOffset = zoneOffset,
            endTime = endTime,
            endZoneOffset = zoneOffset,
            energy = Energy.kilocalories(meal.calories.toDouble().coerceAtLeast(0.0)),
            name = meal.name,
            mealType = mapMealType(meal.mealType),
            protein = Mass.grams(meal.proteinG.coerceAtLeast(0.0)),
            totalCarbohydrate = Mass.grams(meal.carbsG.coerceAtLeast(0.0)),
            totalFat = Mass.grams(meal.fatG.coerceAtLeast(0.0)),
            sodium = Mass.milligrams(meal.sodiumMg.toDouble().coerceAtLeast(0.0)),
            sugar = meal.sugarG.takeIf { it > 0.0 }?.let { Mass.grams(it) },
            dietaryFiber = meal.fiberG.takeIf { it > 0.0 }?.let { Mass.grams(it) },
            metadata = Metadata(
                clientRecordId = clientRecordId ?: buildStableMealClientRecordId(meal),
                clientRecordVersion = System.currentTimeMillis(),
                recordingMethod = Metadata.RECORDING_METHOD_MANUAL_ENTRY
            )
        )
    }

    /**
     * Reads daily caloric expenditure (`ActiveCaloriesBurnedRecord` and `TotalCaloriesBurnedRecord`)
     * from the system Health Connect repository for the specified [dateStr].
     *
     * Uses both [HealthConnectClient.readRecords] and [HealthConnectClient.aggregate] so device-level
     * merged energy expenditure and discrete workout records are accurately captured.
     */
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
            val canReadActive = granted.contains(
                HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class)
            )
            val canReadTotal = granted.contains(
                HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class)
            )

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
                    ReadRecordsRequest(
                        recordType = ActiveCaloriesBurnedRecord::class,
                        timeRangeFilter = timeRangeFilter
                    )
                )
                activeRecordsCount = activeResponse.records.size
                activeBurnFromRecords = activeResponse.records.sumOf { it.energy.inKilocalories }
            }

            var totalBurnFromRecords = 0.0
            var totalRecordsCount = 0
            if (canReadTotal) {
                val totalResponse = client.readRecords(
                    ReadRecordsRequest(
                        recordType = TotalCaloriesBurnedRecord::class,
                        timeRangeFilter = timeRangeFilter
                    )
                )
                totalRecordsCount = totalResponse.records.size
                totalBurnFromRecords = totalResponse.records.sumOf { it.energy.inKilocalories }
            }

            // Also query Health Connect Aggregate API for de-duplicated system totals
            val metricsToAggregate = buildSet {
                if (canReadActive) add(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)
                if (canReadTotal) add(TotalCaloriesBurnedRecord.ENERGY_TOTAL)
            }

            val aggregationResult = if (metricsToAggregate.isNotEmpty()) {
                try {
                    client.aggregate(
                        AggregateRequest(
                            metrics = metricsToAggregate,
                            timeRangeFilter = timeRangeFilter
                        )
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "Health Connect aggregate query fallback: ${e.message}")
                    null
                }
            } else {
                null
            }

            val aggregatedActiveKcal = aggregationResult
                ?.get(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)
                ?.inKilocalories
                ?: activeBurnFromRecords

            val aggregatedTotalKcal = aggregationResult
                ?.get(TotalCaloriesBurnedRecord.ENERGY_TOTAL)
                ?.inKilocalories
                ?: totalBurnFromRecords

            val resolvedActiveKcal = if (aggregatedActiveKcal > 0.0) {
                aggregatedActiveKcal.roundToInt()
            } else if (activeBurnFromRecords > 0.0) {
                activeBurnFromRecords.roundToInt()
            } else {
                fallbackActiveKcal
            }

            val resolvedTotalKcal = if (aggregatedTotalKcal > 0.0) {
                aggregatedTotalKcal.roundToInt()
            } else if (totalBurnFromRecords > 0.0) {
                totalBurnFromRecords.roundToInt()
            } else {
                // BMR (1608) + NEAT (400) + Active Burn + TEF fallback
                fallbackTotalKcal.coerceAtLeast(2008 + resolvedActiveKcal)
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
                sourceLabel = if (hasSystemRecords) {
                    "Health Connect System Repository"
                } else {
                    "Health Connect (0 system records • Local Telemetry)"
                }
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

    private fun loadLedger(context: Context, prefix: String): MutableMap<String, String> {
        val prefs = context.getSharedPreferences(LEDGER_PREFS, Context.MODE_PRIVATE)
        val result = linkedMapOf<String, String>()
        prefs.all.forEach { (key, value) ->
            if (key.startsWith(prefix) && value is String) {
                result[key.removePrefix(prefix)] = value
            }
        }
        return result
    }

    private fun saveLedger(context: Context, prefix: String, ledger: Map<String, String>, replacePrefix: Boolean = false) {
        val prefs = context.getSharedPreferences(LEDGER_PREFS, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        if (replacePrefix) {
            prefs.all.keys.filter { it.startsWith(prefix) }.forEach { editor.remove(it) }
        }
        ledger.forEach { (k, v) -> editor.putString("$prefix$k", v) }
        editor.apply()
    }

    private fun removeFromLedger(context: Context, prefix: String, keys: Collection<String>) {
        if (keys.isEmpty()) return
        val editor = context.getSharedPreferences(LEDGER_PREFS, Context.MODE_PRIVATE).edit()
        keys.forEach { editor.remove("$prefix$it") }
        editor.apply()
    }

    /**
     * Pushes a single meal intake entry to the Google Health Connect system repository.
     */
    suspend fun syncMeal(context: Context, meal: MealEntity): HealthSyncResult = syncMutex.withLock {
        if (!isHealthConnectAvailable(context)) {
            val status = getSdkStatus(context)
            return@withLock HealthSyncResult.Unavailable(
                when (status) {
                    HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED ->
                        "Google Health Connect requires an update from Play Store."
                    else ->
                        "Google Health Connect is not available on this device."
                }
            )
        }

        return@withLock try {
            val client = HealthConnectClient.getOrCreate(context)
            val granted = client.permissionController.getGrantedPermissions()
            if (!granted.contains(HealthPermission.getWritePermission(NutritionRecord::class))) {
                return@withLock HealthSyncResult.PermissionRequired(ECOSYSTEM_PERMISSIONS)
            }

            val clientId = buildStableMealClientRecordId(meal)
            val fingerprint = buildMealContentFingerprint(meal)
            val mealLedger = loadLedger(context, KEY_MEAL_PREFIX)
            if (mealLedger[clientId] == fingerprint) {
                return@withLock HealthSyncResult.Success(
                    recordsCount = 0,
                    totalKcal = meal.calories,
                    message = "Already synced ${meal.name} (${meal.calories} kcal)"
                )
            }

            val zoneId = ZoneId.systemDefault()
            val (startInstant, endInstant) = resolveMealTimeRange(meal, zoneId = zoneId)
            val offset = zoneId.rules.getOffset(endInstant)

            val record = buildNutritionRecord(
                meal = meal,
                startTime = startInstant,
                endTime = endInstant,
                zoneOffset = offset,
                clientRecordId = clientId
            )

            val response = client.insertRecords(listOf(record))
            saveLedger(context, KEY_MEAL_PREFIX, mapOf(clientId to fingerprint))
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

    /**
     * Pushes all nutrient logs for a given day to the system Health Connect repository.
     */
    suspend fun pushNutrientLogs(
        context: Context,
        dateStr: String,
        meals: List<MealEntity>,
        fallbackDailyKcal: Int = 0
    ): HealthSyncResult = syncDayMeals(
        context = context,
        dateStr = dateStr,
        meals = meals,
        fallbackDailyKcal = fallbackDailyKcal
    )

    /**
     * Syncs all meals for a given day or the aggregate daily summary to Google Health Connect.
     */
    suspend fun syncDayMeals(
        context: Context,
        dateStr: String,
        meals: List<MealEntity>,
        fallbackDailyKcal: Int
    ): HealthSyncResult = syncMutex.withLock {
        if (!isHealthConnectAvailable(context)) {
            return@withLock HealthSyncResult.Unavailable(
                "Google Health Connect is not installed or enabled on this device."
            )
        }

        return@withLock try {
            val client = HealthConnectClient.getOrCreate(context)
            val granted = client.permissionController.getGrantedPermissions()
            if (!granted.contains(HealthPermission.getWritePermission(NutritionRecord::class))) {
                return@withLock HealthSyncResult.PermissionRequired(ECOSYSTEM_PERMISSIONS)
            }

            if (meals.isEmpty() && fallbackDailyKcal <= 0) {
                return@withLock HealthSyncResult.Success(
                    recordsCount = 0,
                    totalKcal = 0,
                    message = "ไม่มีรายการอาหารสำหรับวันที่ $dateStr"
                )
            }

            val zoneId = ZoneId.systemDefault()
            val (dayStartInstant, _) = resolveDayTimeWindow(dateStr, zoneId)
            val offset = zoneId.rules.getOffset(dayStartInstant)
            val version = System.currentTimeMillis()
            val totalKcal = if (meals.isNotEmpty()) meals.sumOf { it.calories } else fallbackDailyKcal

            if (meals.isNotEmpty()) {
                val mealLedger = loadLedger(context, KEY_MEAL_PREFIX)
                val diff = computeNutritionSyncDiff(meals, mealLedger, setOf(dateStr))

                if (diff.toDeleteClientIds.isNotEmpty()) {
                    client.deleteRecords(
                        recordType = NutritionRecord::class,
                        recordIdsList = emptyList(),
                        clientRecordIdsList = diff.toDeleteClientIds
                    )
                    removeFromLedger(context, KEY_MEAL_PREFIX, diff.toDeleteClientIds)
                }

                if (diff.toInsert.isEmpty()) {
                    return@withLock HealthSyncResult.Success(
                        recordsCount = 0,
                        totalKcal = totalKcal,
                        message = "ข้อมูลอาหารวันที่ $dateStr ($totalKcal kcal) ซิงค์ตรงกันอยู่แล้ว (${diff.unchangedCount} มื้อ)"
                    )
                }

                val records = diff.toInsert.mapIndexed { index, (meal, clientId) ->
                    val (mealStart, mealEnd) = resolveMealTimeRange(meal, index, zoneId)
                    buildNutritionRecord(
                        meal = meal,
                        startTime = mealStart,
                        endTime = mealEnd,
                        zoneOffset = zoneId.rules.getOffset(mealEnd),
                        clientRecordId = clientId
                    )
                }

                val response = client.insertRecords(records)
                val insertedMap = diff.toInsert.associate { (meal, clientId) ->
                    clientId to buildMealContentFingerprint(meal)
                }
                saveLedger(context, KEY_MEAL_PREFIX, insertedMap)

                return@withLock HealthSyncResult.Success(
                    recordsCount = response.recordIdsList.size,
                    totalKcal = totalKcal,
                    message = "Successfully pushed $totalKcal kcal (${records.size} changed, ${diff.unchangedCount} unchanged) to Health Connect",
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
                            clientRecordVersion = version,
                            recordingMethod = Metadata.RECORDING_METHOD_MANUAL_ENTRY
                        )
                    )
                )
                val response = client.insertRecords(records)
                return@withLock HealthSyncResult.Success(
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

    /**
     * Removes a previously pushed meal record from Health Connect by its deterministic clientRecordId.
     */
    suspend fun deleteMealRecord(context: Context, dateStr: String, mealId: Long): Boolean {
        if (!isHealthConnectAvailable(context) || mealId <= 0L) return false
        return deleteMealRecordByClientId(context, buildMealClientRecordId(dateStr, mealId))
    }

    /**
     * Removes a previously pushed meal record from Health Connect by its exact [clientRecordId].
     */
    suspend fun deleteMealRecordByClientId(context: Context, clientRecordId: String): Boolean = syncMutex.withLock {
        if (!isHealthConnectAvailable(context) || clientRecordId.isBlank()) return@withLock false
        return@withLock try {
            val client = HealthConnectClient.getOrCreate(context)
            val granted = client.permissionController.getGrantedPermissions()
            if (!granted.contains(HealthPermission.getWritePermission(NutritionRecord::class))) {
                return@withLock false
            }
            client.deleteRecords(
                recordType = NutritionRecord::class,
                recordIdsList = emptyList(),
                clientRecordIdsList = listOf(clientRecordId)
            )
            removeFromLedger(context, KEY_MEAL_PREFIX, listOf(clientRecordId))
            true
        } catch (e: Exception) {
            Log.w(TAG, "Failed to delete meal record from Health Connect: ${e.message}")
            false
        }
    }

    /**
     * Backfills or incrementally syncs [meals] and [weightsByDate] into Health Connect in 100-record batches.
     * Protected by [syncMutex] and a content-fingerprinted ledger so unchanged meals are never re-inserted
     * (preventing duplicate rows in Samsung Health).
     */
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
                mealsSynced = 0,
                mealDaysCount = 0,
                weightsSynced = 0,
                replacedLegacyRecords = false,
                syncResult = HealthSyncResult.Unavailable("Google Health Connect is not available on this device.")
            )
        }

        return@withLock try {
            val client = HealthConnectClient.getOrCreate(context)
            val granted = client.permissionController.getGrantedPermissions()
            if (!granted.contains(HealthPermission.getWritePermission(NutritionRecord::class))) {
                return@withLock HistoryBackfillResult(
                    mealsSynced = 0,
                    mealDaysCount = 0,
                    weightsSynced = 0,
                    replacedLegacyRecords = false,
                    syncResult = HealthSyncResult.PermissionRequired(ECOSYSTEM_PERMISSIONS)
                )
            }

            val zoneId = ZoneId.systemDefault()
            val today = LocalDate.now(zoneId)
            val now = Instant.now()

            val prefs = context.applicationContext.getSharedPreferences(LEDGER_PREFS, Context.MODE_PRIVATE)
            val needsOneTimeBackfill = oneTimeBackfillFlagKey != null && !prefs.getBoolean(oneTimeBackfillFlagKey, false)
            val effectiveReplace = replaceExistingNutrition || needsOneTimeBackfill

            val validMeals = meals.filter { meal ->
                try {
                    !LocalDate.parse(meal.date).isAfter(today)
                } catch (_: Exception) {
                    false
                }
            }
            val (scopedMeals, scopedWeights) = if (!effectiveReplace && incrementalDaysLimit != null) {
                val cutoff = today.minusDays(incrementalDaysLimit).toString()
                validMeals.filter { it.date >= cutoff } to weightsByDate.filterKeys { it >= cutoff }
            } else {
                validMeals to weightsByDate
            }
            val mealsByDate = scopedMeals.groupBy { it.date }.toSortedMap()

            var replacedLegacy = false
            val mealLedger = loadLedger(context, KEY_MEAL_PREFIX)
            val weightLedger = loadLedger(context, KEY_WEIGHT_PREFIX)

            val mealsToInsert: List<Pair<MealEntity, String>>
            val unchangedCount: Int

            if (effectiveReplace) {
                val clearStart = LocalDate.of(2025, 1, 1).atStartOfDay(zoneId).toInstant()
                if (now.isAfter(clearStart)) {
                    try {
                        client.deleteRecords(
                            recordType = NutritionRecord::class,
                            timeRangeFilter = TimeRangeFilter.between(clearStart, now)
                        )
                        replacedLegacy = true
                        Log.i(TAG, "Cleared prior HealthHub nutrition records (2025-01-01..now) before clean backfill")
                    } catch (e: Exception) {
                        Log.w(TAG, "Could not clear prior nutrition records before backfill: ${e.message}")
                    }
                    if (granted.contains(HealthPermission.getWritePermission(WeightRecord::class))) {
                        try {
                            client.deleteRecords(
                                recordType = WeightRecord::class,
                                timeRangeFilter = TimeRangeFilter.between(clearStart, now)
                            )
                        } catch (e: Exception) {
                            Log.w(TAG, "Could not clear prior weight records before backfill: ${e.message}")
                        }
                    }
                }
                mealLedger.clear()
                weightLedger.clear()
                saveLedger(context, KEY_MEAL_PREFIX, emptyMap(), replacePrefix = true)
                saveLedger(context, KEY_WEIGHT_PREFIX, emptyMap(), replacePrefix = true)

                val allAssigned = mutableListOf<Pair<MealEntity, String>>()
                mealsByDate.forEach { (_, dayMeals) ->
                    allAssigned.addAll(assignStableMealClientRecordIds(dayMeals))
                }
                mealsToInsert = allAssigned
                unchangedCount = 0
            } else {
                val diff = computeNutritionSyncDiff(scopedMeals, mealLedger, mealsByDate.keys)
                if (diff.toDeleteClientIds.isNotEmpty()) {
                    diff.toDeleteClientIds.chunked(100).forEach { idChunk ->
                        client.deleteRecords(
                            recordType = NutritionRecord::class,
                            recordIdsList = emptyList(),
                            clientRecordIdsList = idChunk
                        )
                    }
                    removeFromLedger(context, KEY_MEAL_PREFIX, diff.toDeleteClientIds)
                    diff.toDeleteClientIds.forEach { mealLedger.remove(it) }
                }
                mealsToInsert = diff.toInsert
                unchangedCount = diff.unchangedCount
            }

            val nutritionRecords = mutableListOf<NutritionRecord>()
            mealsToInsert.groupBy { it.first.date }.toSortedMap().forEach { (_, dayPairs) ->
                dayPairs.forEachIndexed { index, (meal, clientId) ->
                    val (mealStart, mealEnd) = resolveMealTimeRange(meal, index, zoneId)
                    nutritionRecords.add(
                        buildNutritionRecord(
                            meal = meal,
                            startTime = mealStart,
                            endTime = mealEnd,
                            zoneOffset = zoneId.rules.getOffset(mealEnd),
                            clientRecordId = clientId
                        )
                    )
                }
            }

            val nutritionBatches = nutritionRecords.chunked(100)
            nutritionBatches.forEachIndexed { batchIdx, batch ->
                client.insertRecords(batch)
                Log.i(TAG, "Inserted nutrition batch ${batchIdx + 1}/${nutritionBatches.size} (${batch.size} records)")
            }

            if (mealsToInsert.isNotEmpty()) {
                val newLedgerEntries = mealsToInsert.associate { (meal, clientId) ->
                    clientId to buildMealContentFingerprint(meal)
                }
                saveLedger(context, KEY_MEAL_PREFIX, newLedgerEntries)
            }

            var weightsSyncedCount = 0
            if (granted.contains(HealthPermission.getWritePermission(WeightRecord::class))) {
                val version = System.currentTimeMillis()
                val changedWeights = mutableListOf<Pair<String, Double>>()
                val weightRecords = scopedWeights.entries
                    .mapNotNull { (dateStr, kg) ->
                        if (kg <= 0.0) return@mapNotNull null
                        if (!effectiveReplace && weightLedger[dateStr] == kg.toString()) {
                            return@mapNotNull null
                        }
                        val localDate = try {
                            LocalDate.parse(dateStr)
                        } catch (_: Exception) {
                            return@mapNotNull null
                        }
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
                val weightBatches = weightRecords.chunked(100)
                weightBatches.forEachIndexed { batchIdx, batch ->
                    client.insertRecords(batch)
                    Log.i(TAG, "Inserted weight batch ${batchIdx + 1}/${weightBatches.size} (${batch.size} records)")
                }
                if (changedWeights.isNotEmpty()) {
                    saveLedger(context, KEY_WEIGHT_PREFIX, changedWeights.associate { it.first to it.second.toString() })
                }
                weightsSyncedCount = weightRecords.size
            }

            if (oneTimeBackfillFlagKey != null && effectiveReplace) {
                prefs.edit().putBoolean(oneTimeBackfillFlagKey, true).commit()
            }

            val totalKcal = scopedMeals.sumOf { it.calories }
            val summaryMsg = if (effectiveReplace) {
                "Backfilled ${nutritionRecords.size} meals across ${mealsByDate.size} days and $weightsSyncedCount weights to Health Connect"
            } else {
                "Incremental sync: inserted=${nutritionRecords.size}, unchanged=$unchangedCount, weightsInserted=$weightsSyncedCount"
            }
            Log.i(TAG, summaryMsg)

            HistoryBackfillResult(
                mealsSynced = nutritionRecords.size,
                mealDaysCount = mealsByDate.size,
                weightsSynced = weightsSyncedCount,
                replacedLegacyRecords = replacedLegacy,
                syncResult = HealthSyncResult.Success(
                    recordsCount = nutritionRecords.size + weightsSyncedCount,
                    totalKcal = totalKcal,
                    message = summaryMsg
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "Historical backfill to Health Connect failed", e)
            HistoryBackfillResult(
                mealsSynced = 0,
                mealDaysCount = 0,
                weightsSynced = 0,
                replacedLegacyRecords = false,
                syncResult = HealthSyncResult.Error(e, e.localizedMessage ?: "Historical backfill failed")
            )
        }
    }

    /**
     * Executes full bidirectional Health Connect synchronization for [dateStr]:
     * 1. Reads daily caloric expenditure (`ActiveCaloriesBurnedRecord` & `TotalCaloriesBurnedRecord`)
     *    from the system Health Connect repository.
     * 2. Pushes all daily nutrient logs (`NutritionRecord` with Energy, Protein, Carbs, Fat, Sodium)
     *    from the app to the system Health Connect repository.
     */
    suspend fun synchronizeDailyHealthData(
        context: Context,
        dateStr: String,
        meals: List<MealEntity>,
        fallbackActiveBurnKcal: Int,
        fallbackTotalBurnKcal: Int,
        fallbackIntakeKcal: Int
    ): BidirectionalHealthSyncResult {
        // Step 1: Read Daily Caloric Expenditure from Health Connect
        val expenditureSnapshot = readDailyCaloricExpenditure(
            context = context,
            dateStr = dateStr,
            fallbackActiveKcal = fallbackActiveBurnKcal,
            fallbackTotalKcal = fallbackTotalBurnKcal
        )

        // Step 2: Push Nutrient Logs from App to Health Connect
        val totalEnergyKcal = if (meals.isNotEmpty()) meals.sumOf { it.calories } else fallbackIntakeKcal
        val totalProteinG = meals.sumOf { it.proteinG }
        val totalCarbsG = meals.sumOf { it.carbsG }
        val totalFatG = meals.sumOf { it.fatG }
        val totalSodiumMg = meals.sumOf { it.sodiumMg }

        val pushResult = pushNutrientLogs(
            context = context,
            dateStr = dateStr,
            meals = meals,
            fallbackDailyKcal = totalEnergyKcal
        )

        val pushedIds = (pushResult as? HealthSyncResult.Success)?.pushedRecordIds ?: emptyList()
        val isPushedToSystem = pushResult is HealthSyncResult.Success

        val nutrientSummary = NutrientPushSummary(
            date = dateStr,
            pushedMealsCount = meals.size,
            totalEnergyKcal = totalEnergyKcal,
            totalProteinG = totalProteinG,
            totalCarbsG = totalCarbsG,
            totalFatG = totalFatG,
            totalSodiumMg = totalSodiumMg,
            recordIds = pushedIds,
            isPushedToSystemHealthConnect = isPushedToSystem
        )

        val netBalance = totalEnergyKcal - expenditureSnapshot.totalCaloriesBurnedKcal
        val netSign = if (netBalance > 0) "+" else ""

        val statusMsg = when (pushResult) {
            is HealthSyncResult.Success -> {
                "✅ Health Connect Sync: ดึงเผาผลาญ ${expenditureSnapshot.totalCaloriesBurnedKcal} kcal (Active ${expenditureSnapshot.activeCaloriesBurnedKcal} kcal) • ส่งอาหาร ${meals.size} มื้อ ($totalEnergyKcal kcal, P:${totalProteinG.roundToInt()}g, Na:${totalSodiumMg}mg) • Net $netSign$netBalance kcal"
            }
            is HealthSyncResult.PermissionRequired -> {
                "🔐 กรุณาอนุมัติสิทธิ์ Google Health Connect เพื่อส่งรายการอาหาร ${meals.size} มื้อ ($totalEnergyKcal kcal)"
            }
            is HealthSyncResult.Unavailable -> {
                "⚠️ ไม่พบ Google Health Connect บนเครื่องนี้ (${pushResult.reason})"
            }
            is HealthSyncResult.Error -> {
                "❌ ส่งรายการอาหารเข้า Health Connect ไม่สำเร็จ: ${pushResult.message}"
            }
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
            val weightLedger = loadLedger(context, KEY_WEIGHT_PREFIX)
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
            saveLedger(context, KEY_WEIGHT_PREFIX, mapOf(dateStr to weightKg.toString()))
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
            val hydrationLedger = loadLedger(context, KEY_HYDRATION_PREFIX)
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
            saveLedger(context, KEY_HYDRATION_PREFIX, mapOf(dateStr to volumeMl.toString()))
            HealthSyncResult.Success(1, 0, "Pushed hydration ${volumeMl}ml to Health Connect", res.recordIdsList)
        } catch (e: Exception) {
            HealthSyncResult.Error(e, "Failed to push hydration: ${e.message}")
        }
    }

    /**
     * Complete ecosystem push: Sends Meals (Nutrition), Body Weight, and Hydration
     * into Health Connect so Samsung Health, MyFitnessPal, and Google Health stay in sync.
     */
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
}
