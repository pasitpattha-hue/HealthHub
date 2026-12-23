package com.example.data.health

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
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Mass
import com.example.data.local.MealEntity
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.roundToInt

/**
 * Pure mapping, permission sets, deduplication fingerprints, and time-window resolution
 * helpers for Android Health Connect nutrition & expenditure synchronization.
 */
object HealthConnectNutritionMapper {

    val REQUIRED_PERMISSIONS: Set<String> = setOf(
        HealthPermission.getWritePermission(NutritionRecord::class),
        HealthPermission.getReadPermission(NutritionRecord::class)
    )

    val EXPENDITURE_PERMISSIONS: Set<String> = setOf(
        HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
        HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class)
    )

    val ALL_SYNC_PERMISSIONS: Set<String> = REQUIRED_PERMISSIONS + EXPENDITURE_PERMISSIONS

    val WEIGHT_PERMISSIONS: Set<String> = setOf(
        HealthPermission.getWritePermission(WeightRecord::class),
        HealthPermission.getReadPermission(WeightRecord::class)
    )

    val HYDRATION_PERMISSIONS: Set<String> = setOf(
        HealthPermission.getWritePermission(HydrationRecord::class),
        HealthPermission.getReadPermission(HydrationRecord::class)
    )

    val WATCH_TELEMETRY_READ_PERMISSIONS: Set<String> = setOf(
        HealthPermission.getReadPermission(SleepSessionRecord::class),
        HealthPermission.getReadPermission(ExerciseSessionRecord::class),
        HealthPermission.getReadPermission(DistanceRecord::class),
        HealthPermission.getReadPermission(HeartRateRecord::class),
        HealthPermission.getReadPermission(HeartRateVariabilityRmssdRecord::class),
        HealthPermission.getReadPermission(WeightRecord::class),
        HealthPermission.getReadPermission(BodyFatRecord::class),
        HealthPermission.getReadPermission(LeanBodyMassRecord::class),
        HealthPermission.getReadPermission(BodyWaterMassRecord::class)
    )

    val ECOSYSTEM_PERMISSIONS: Set<String> =
        ALL_SYNC_PERMISSIONS + WEIGHT_PERMISSIONS + HYDRATION_PERMISSIONS + WATCH_TELEMETRY_READ_PERMISSIONS

    fun normalizeMealName(name: String): String =
        name.trim().lowercase().replace(Regex("\\s+"), " ")

    private fun round1Str(v: Double): String =
        String.format(java.util.Locale.US, "%.1f", v)

    private fun mealDedupeKey(meal: MealEntity): String {
        val normalizedName = normalizeMealName(meal.name)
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

    fun buildMealClientRecordId(dateStr: String, mealId: Long): String =
        "healthhub_meal_${dateStr}_${mealId}"

    fun buildMealContentFingerprint(meal: MealEntity): String =
        "${meal.date}|${mapMealType(meal.mealType)}|${normalizeMealName(meal.name)}|${meal.calories}|${round1Str(meal.proteinG)}|${round1Str(meal.carbsG)}|${round1Str(meal.fatG)}|${meal.sodiumMg}|${round1Str(meal.sugarG)}|${round1Str(meal.fiberG)}"

    /**
     * Checks whether [existing] (from Health Connect) represents the same meal as [meal],
     * distinguishing own-package records from external writers such as Health Sync (`nl.appyhapps.healthsync`).
     */
    fun isSameMealAsExistingHcRecord(
        meal: MealEntity,
        existing: ExistingHcNutritionSnapshot,
        selfPackageName: String,
        expectedClientId: String
    ): Boolean {
        val normMealName = normalizeMealName(meal.name)
        val normExistingName = normalizeMealName(existing.name)
        val calDiff = kotlin.math.abs(existing.calories - meal.calories)
        val mappedType = mapMealType(meal.mealType)

        if (existing.dataOriginPackage == selfPackageName) {
            if (!existing.clientRecordId.isNullOrBlank() && existing.clientRecordId == expectedClientId) {
                return true
            }
            return normMealName.isNotEmpty() &&
                normExistingName == normMealName &&
                calDiff <= 5 &&
                existing.mealType == mappedType
        }

        // External writer (e.g. Health Sync, Huawei Health)
        if (calDiff > 5) return false
        val nameOverlap = normMealName.isNotEmpty() && normExistingName.isNotEmpty() && (
            normExistingName == normMealName ||
                normExistingName.contains(normMealName) ||
                normMealName.contains(normExistingName)
            )
        val macroAndTypeMatch = kotlin.math.abs(existing.proteinG - meal.proteinG) <= 2.0 &&
            (existing.mealType == mappedType || existing.mealType == MealType.MEAL_TYPE_UNKNOWN)
        return nameOverlap || macroAndTypeMatch
    }

    /**
     * Reconciles [desired] meals (with canonical clientRecordIds) against records already stored in
     * Health Connect for the same day. External records are consumed at most once so two genuinely
     * identical snacks on the same day aren't both suppressed by a single external entry.
     */
    fun planHealthConnectDedupe(
        desired: List<Pair<MealEntity, String>>,
        existingRecords: List<ExistingHcNutritionSnapshot>,
        selfPackageName: String
    ): NutritionHcDedupePlan {
        val availableExternal = existingRecords
            .filter { it.dataOriginPackage != selfPackageName }
            .toMutableList()
        val ownRecords = existingRecords.filter { it.dataOriginPackage == selfPackageName }
        val consumedOwnIds = mutableSetOf<String>()
        val obsoleteOwnIds = linkedSetOf<String>()
        val toInsert = mutableListOf<Pair<MealEntity, String>>()
        val ledgerMatchedExternal = mutableListOf<Pair<MealEntity, String>>()
        var skippedExternalCount = 0
        var skippedOwnCount = 0

        for ((meal, clientId) in desired) {
            // 1. Check external writers first (e.g. Health Sync) to prevent cross-app duplication.
            val extIdx = availableExternal.indexOfFirst { ext ->
                isSameMealAsExistingHcRecord(meal, ext, selfPackageName, clientId)
            }
            if (extIdx >= 0) {
                availableExternal.removeAt(extIdx)
                skippedExternalCount++
                ledgerMatchedExternal.add(meal to clientId)
                // Any own-package copies of this same meal are now duplicates of Health Sync's record.
                ownRecords.filter { own ->
                    own.recordId !in consumedOwnIds &&
                        isSameMealAsExistingHcRecord(meal, own, selfPackageName, clientId)
                }.forEach { dup ->
                    if (dup.recordId.isNotBlank()) obsoleteOwnIds.add(dup.recordId)
                    consumedOwnIds.add(dup.recordId)
                }
                continue
            }

            // 2. Check own-package records for exact match or legacy/duplicate copies.
            val matchingOwn = ownRecords.filter { own ->
                own.recordId !in consumedOwnIds &&
                    isSameMealAsExistingHcRecord(meal, own, selfPackageName, clientId)
            }
            if (matchingOwn.isNotEmpty()) {
                val canonical = matchingOwn.firstOrNull { it.clientRecordId == clientId }
                matchingOwn.forEach { consumedOwnIds.add(it.recordId) }
                // Any matching own records without canonical clientId (or extras) should be removed.
                matchingOwn.filter { it !== canonical && it.recordId.isNotBlank() }
                    .forEach { obsoleteOwnIds.add(it.recordId) }

                val normName = normalizeMealName(meal.name)
                val exactDataMatch = canonical != null &&
                    kotlin.math.abs(canonical.calories - meal.calories) <= 1 &&
                    kotlin.math.abs(canonical.proteinG - meal.proteinG) <= 0.5 &&
                    normalizeMealName(canonical.name) == normName &&
                    canonical.mealType == mapMealType(meal.mealType)
                if (exactDataMatch) {
                    skippedOwnCount++
                    continue
                }
                if (canonical != null && canonical.recordId.isNotBlank()) {
                    // Replace canonical if macros/name changed
                    obsoleteOwnIds.add(canonical.recordId)
                }
            }

            toInsert.add(meal to clientId)
        }

        return NutritionHcDedupePlan(
            toInsert = toInsert,
            skippedExternalCount = skippedExternalCount,
            skippedAlreadyPresentOwnCount = skippedOwnCount,
            obsoleteOwnRecordIds = obsoleteOwnIds.toList(),
            ledgerMatchedExternal = ledgerMatchedExternal
        )
    }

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
}
