package com.example.data.health

import com.example.data.local.MealEntity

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
 * Snapshot of daily caloric expenditure read from the Health Connect system repository.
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
 * Combined result of a bidirectional Health Connect synchronization pass.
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
