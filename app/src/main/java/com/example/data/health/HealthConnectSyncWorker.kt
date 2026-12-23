package com.example.data.health

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.model.HealthConstants
import com.example.di.DatabaseModule
import kotlinx.coroutines.flow.first
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Background WorkManager worker that periodically pulls the latest Google Sheet nutrition/body logs
 * and keeps Android Health Connect continuously synchronized.
 */
class HealthConnectSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        private const val TAG = "GoogleHealthSync"
        private const val SETTING_AUTO_SYNC = "google_health_auto_sync"
        private const val SETTING_LAST_SYNC_TIME = "last_google_health_sync_time"
        private const val SETTING_NUTRITION_DEST = "nutrition_sync_destination"
    }

    override suspend fun doWork(): Result {
        return try {
            val repository = DatabaseModule.provideHealthHubRepository(applicationContext)
            val syncManager = GoogleHealthSyncManager()
            val huaweiSyncManager = HuaweiHealthSyncManager()

            if (repository.getSetting(SETTING_AUTO_SYNC) == "false") {
                return Result.success()
            }

            // Refresh local DB from Google Sheet FIRST so richer cross-device records are in Room before HC enrichment
            try {
                val sheetId = repository.getSpreadsheetId()
                val gasUrl = repository.getGasWebhookUrl(HealthConstants.DEFAULT_GAS_URL)
                repository.syncFromGoogleSheet(sheetId, gasUrl)
            } catch (e: Exception) {
                Log.w(TAG, "Background sheet refresh skipped: ${e.message}")
            }

            // Best-effort incremental watch telemetry pull (independent of nutrition push destination/write perm)
            if (syncManager.isHealthConnectAvailable(applicationContext)) {
                try {
                    if (syncManager.hasAnyWatchReadPermission(applicationContext)) {
                        val pulled = syncManager.pullWatchTelemetryFromHealthConnect(applicationContext, daysBack = 3L)
                        val gasUrl = repository.getGasWebhookUrl(HealthConstants.DEFAULT_GAS_URL)
                        val counts = repository.reconcileAndPersistHealthConnectWatchPull(pulled, gasUrl)
                        if (counts.totalUpdated > 0) {
                            Log.i(
                                TAG,
                                "Background watch pull updated sleep=${counts.sleepUpdated}, body=${counts.bodyUpdated}, workout=${counts.workoutUpdated}"
                            )
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Background watch telemetry pull skipped: ${e.message}")
                }
            }

            val destination = NutritionSyncDestination.fromWire(repository.getSetting(SETTING_NUTRITION_DEST))
            if (destination == NutritionSyncDestination.OFF) {
                return Result.success()
            }

            val hcReady = destination.pushesToHealthConnect &&
                syncManager.isHealthConnectAvailable(applicationContext) &&
                syncManager.hasNutritionWritePermission(applicationContext)
            val huaweiStatus = if (destination.pushesToHuawei) {
                huaweiSyncManager.checkStatus(applicationContext)
            } else {
                HuaweiHealthStatus(isAuthorized = false)
            }

            if (!hcReady && !huaweiStatus.isAuthorized) {
                return Result.success()
            }

            val allMeals = repository.getAllMeals().first()
            val bodyComps = repository.getAllBodyComp().first()
            val summaries = repository.getRecentSummaries().first()

            val weightsByDate = linkedMapOf<String, Double>()
            summaries.filter { it.weightKg > 0.0 }.forEach { weightsByDate[it.date] = it.weightKg }
            bodyComps.filter { it.weightKg > 0.0 }.forEach { weightsByDate[it.date] = it.weightKg }

            val cutoff = LocalDate.now().minusDays(14).toString()
            val recentMeals = allMeals.filter { it.date >= cutoff }
            val recentWeights = weightsByDate.filterKeys { it >= cutoff }

            if (huaweiStatus.isAuthorized) {
                try {
                    huaweiSyncManager.syncHistory(
                        context = applicationContext,
                        meals = recentMeals,
                        weightsByDate = recentWeights
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "Background Huawei Health sync skipped: ${e.message}")
                }
            }

            if (!hcReady) {
                return Result.success()
            }

            val result = syncManager.syncHistoryToHealthConnect(
                context = applicationContext,
                meals = allMeals,
                weightsByDate = weightsByDate,
                replaceExistingNutrition = false,
                oneTimeBackfillFlagKey = GoogleHealthSyncManager.FULL_BACKFILL_FLAG_V3,
                incrementalDaysLimit = 14L
            )

            when (result.syncResult) {
                is HealthSyncResult.Success -> {
                    val nowFormatted = SimpleDateFormat("hh:mm a", Locale.US).format(Date())
                    repository.saveSetting(SETTING_LAST_SYNC_TIME, "Auto, $nowFormatted")
                    Log.i(
                        TAG,
                        "Background worker synced ${result.mealsSynced} meals (${result.mealDaysCount} days) and ${result.weightsSynced} weights"
                    )
                    Result.success()
                }
                is HealthSyncResult.PermissionRequired -> {
                    Log.w(TAG, "Background worker skipped: Health Connect permissions missing")
                    Result.success()
                }
                is HealthSyncResult.Unavailable -> {
                    Result.success()
                }
                is HealthSyncResult.Error -> {
                    if (result.syncResult.exception is SecurityException) {
                        Log.w(TAG, "Background worker caught SecurityException: ${result.syncResult.message}")
                        Result.success()
                    } else {
                        Log.w(TAG, "Background worker transient error: ${result.syncResult.message}")
                        Result.retry()
                    }
                }
            }
        } catch (se: SecurityException) {
            Log.w(TAG, "Background worker SecurityException: ${se.message}")
            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Background worker failed: ${e.message}", e)
            Result.retry()
        }
    }
}

/**
 * Schedules or cancels continuous 15-minute background synchronization to Health Connect.
 */
object HealthConnectSyncScheduler {
    const val UNIQUE_WORK_NAME = "healthhub_continuous_health_connect_sync"
    private const val TAG = "GoogleHealthSync"

    fun ensurePeriodicSyncScheduled(context: Context) {
        try {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = PeriodicWorkRequestBuilder<HealthConnectSyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .setInitialDelay(15, TimeUnit.MINUTES)
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
            Log.d(TAG, "Scheduled periodic 15m Health Connect sync worker")
        } catch (e: Exception) {
            Log.w(TAG, "Failed to schedule periodic Health Connect sync: ${e.message}")
        }
    }

    fun cancelPeriodicSync(context: Context) {
        try {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK_NAME)
            Log.d(TAG, "Cancelled periodic Health Connect sync worker")
        } catch (e: Exception) {
            Log.w(TAG, "Failed to cancel periodic Health Connect sync: ${e.message}")
        }
    }
}
