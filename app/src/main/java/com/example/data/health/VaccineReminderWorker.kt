package com.example.data.health

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.di.DatabaseModule
import com.example.domain.HubOutboxGenerator
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/**
 * WorkManager worker checking upcoming vaccine booster due dates and scheduled
 * medical follow-ups (`nextBoosterDate` within 30 days) to post local reminders.
 */
class VaccineReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        const val UNIQUE_WORK_NAME = "healthhub_vaccine_booster_reminder"
        const val CHANNEL_ID = "healthhub_medical_reminders"
        private const val TAG = "VaccineReminderWorker"

        fun scheduleDailyReminder(context: Context) {
            try {
                val request = PeriodicWorkRequestBuilder<VaccineReminderWorker>(1, TimeUnit.DAYS)
                    .setInitialDelay(1, TimeUnit.HOURS)
                    .build()
                WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                    UNIQUE_WORK_NAME,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    request
                )
            } catch (e: Exception) {
                Log.w(TAG, "Failed to schedule VaccineReminderWorker: ${e.message}")
            }
        }
    }

    override suspend fun doWork(): Result {
        return try {
            val db = DatabaseModule.provideDatabase(applicationContext)
            val medicalDao = db.medicalDao()
            val vaccines = medicalDao.getAllVaccines().first()
            val visits = medicalDao.getAllMedicalVisits().first()

            val obligations = HubOutboxGenerator.buildUpcomingObligations(
                vaccines = vaccines,
                visits = visits,
                todayIso = LocalDate.now().toString()
            ).filter { it.remainingDays in 0..30 }

            if (obligations.isNotEmpty()) {
                val next = obligations.first()
                postNotification(
                    title = "💉 HealthHub Medical Reminder",
                    body = "${next.title} — ครบกำหนด ${next.dueDate} (อีก ${next.remainingDays} วัน)"
                )
            }
            Result.success()
        } catch (e: Exception) {
            Log.w(TAG, "VaccineReminderWorker failed: ${e.message}")
            Result.success()
        }
    }

    private fun postNotification(title: String, body: String) {
        try {
            val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "HealthHub Medical & Vaccine Reminders",
                    NotificationManager.IMPORTANCE_DEFAULT
                )
                nm.createNotificationChannel(channel)
            }
            val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(body)
                .setAutoCancel(true)
                .build()
            nm.notify(7001, notification)
        } catch (e: Exception) {
            Log.w(TAG, "Notification skipped: ${e.message}")
        }
    }
}
