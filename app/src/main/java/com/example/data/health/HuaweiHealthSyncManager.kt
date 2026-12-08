package com.example.data.health

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.health.connect.client.records.MealType
import com.example.data.local.MealEntity
import com.huawei.agconnect.AGConnectInstance
import com.huawei.agconnect.AGConnectOptionsBuilder
import com.huawei.hmf.tasks.Task
import com.huawei.hms.hihealth.HuaweiHiHealth
import com.huawei.hms.hihealth.data.DataCollector
import com.huawei.hms.hihealth.data.DataType
import com.huawei.hms.hihealth.data.Field
import com.huawei.hms.hihealth.data.SampleSet
import com.huawei.hms.hihealth.data.Scopes
import com.huawei.hms.hihealth.options.UpdateOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class HuaweiHealthStatus(
    val isAgConnectConfigured: Boolean = false,
    val isHmsCoreInstalled: Boolean = false,
    val isHuaweiHealthInstalled: Boolean = false,
    val isAuthorized: Boolean = false,
    val summaryMessage: String = "กำลังตรวจสอบการเชื่อมต่อ Huawei Health Kit..."
)

sealed class HuaweiSyncResult {
    data class Success(
        val mealsCount: Int,
        val daysCount: Int,
        val weightsCount: Int,
        val message: String
    ) : HuaweiSyncResult()

    data class NotConfigured(val reason: String) : HuaweiSyncResult()
    data class AuthRequired(val message: String) : HuaweiSyncResult()
    data class Error(val exception: Throwable, val message: String) : HuaweiSyncResult()
}

/**
 * Direct HMS Core Health Kit (`com.huawei.hms:health`) synchronization manager for pushing
 * meal nutrition facts (`DT_INSTANTANEOUS_NUTRITION_FACTS`) and body weight
 * (`DT_INSTANTANEOUS_BODY_WEIGHT`) directly into the Huawei Health app & Huawei Watch.
 */
class HuaweiHealthSyncManager {

    companion object {
        private const val TAG = "HuaweiHealthSync"
        const val HMS_CORE_PACKAGE = "com.huawei.hwid"
        const val HUAWEI_HEALTH_PACKAGE = "com.huawei.health"
        private const val AGCONNECT_ASSET_FILE = "agconnect-services.json"

        val REQUIRED_SCOPES: Array<String> = arrayOf(
            Scopes.HEALTHKIT_NUTRITION_READ,
            Scopes.HEALTHKIT_NUTRITION_WRITE,
            Scopes.HEALTHKIT_HEIGHTWEIGHT_READ,
            Scopes.HEALTHKIT_HEIGHTWEIGHT_WRITE,
            Scopes.HEALTHKIT_CALORIES_READ
        )

        fun mapMealType(typeString: String): Int {
            return when (GoogleHealthSyncManager.mapMealType(typeString)) {
                MealType.MEAL_TYPE_BREAKFAST -> Field.MEAL_BREAKFAST
                MealType.MEAL_TYPE_LUNCH -> Field.MEAL_LUNCH
                MealType.MEAL_TYPE_DINNER -> Field.MEAL_DINNER
                MealType.MEAL_TYPE_SNACK -> Field.MEAL_SNACK
                else -> Field.MEAL_UNKNOWN
            }
        }
    }

    private val timeHelper = GoogleHealthSyncManager()

    fun isPackageInstalled(context: Context, packageName: String): Boolean {
        return try {
            val pm = context.packageManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun isAgConnectConfigured(context: Context): Boolean {
        return try {
            val jsonText = context.assets.open(AGCONNECT_ASSET_FILE).bufferedReader().use { it.readText() }
            val json = JSONObject(jsonText)
            val client = json.optJSONObject("client") ?: return false
            val appId = client.optString("app_id", "").trim()
            val clientId = client.optString("client_id", "").trim()
            appId.isNotEmpty() &&
                clientId.isNotEmpty() &&
                !appId.startsWith("REPLACE_", ignoreCase = true) &&
                !clientId.startsWith("REPLACE_", ignoreCase = true)
        } catch (_: Exception) {
            false
        }
    }

    fun ensureAgConnectInitialized(context: Context): Boolean {
        if (!isAgConnectConfigured(context)) return false
        return try {
            if (AGConnectInstance.getInstance() != null) {
                return true
            }
            context.assets.open(AGCONNECT_ASSET_FILE).use { inputStream ->
                val builder = AGConnectOptionsBuilder()
                    .setInputStream(inputStream)
                AGConnectInstance.initialize(context.applicationContext, builder)
            }
            true
        } catch (e: Exception) {
            Log.w(TAG, "AGConnect initialization failed: ${e.message}")
            false
        }
    }

    suspend fun checkStatus(context: Context): HuaweiHealthStatus {
        val agcReady = isAgConnectConfigured(context)
        val hmsInstalled = isPackageInstalled(context, HMS_CORE_PACKAGE)
        val huaweiHealthInstalled = isPackageInstalled(context, HUAWEI_HEALTH_PACKAGE)

        if (!agcReady || !hmsInstalled || !huaweiHealthInstalled) {
            val missing = buildList {
                if (!agcReady) add("ไฟล์ agconnect-services.json จาก AppGallery Connect")
                if (!hmsInstalled) add("แอป HMS Core (com.huawei.hwid)")
                if (!huaweiHealthInstalled) add("แอป Huawei Health")
            }
            return HuaweiHealthStatus(
                isAgConnectConfigured = agcReady,
                isHmsCoreInstalled = hmsInstalled,
                isHuaweiHealthInstalled = huaweiHealthInstalled,
                isAuthorized = false,
                summaryMessage = "⚠️ ยังขาด: ${missing.joinToString(" • ")}"
            )
        }

        val initialized = ensureAgConnectInitialized(context)
        if (!initialized) {
            return HuaweiHealthStatus(
                isAgConnectConfigured = true,
                isHmsCoreInstalled = true,
                isHuaweiHealthInstalled = true,
                isAuthorized = false,
                summaryMessage = "⚠️ โหลด agconnect-services.json ไม่สำเร็จ"
            )
        }

        val authorized = try {
            val controller = HuaweiHiHealth.getSettingController(context)
            awaitTask(controller.healthAppAuthorization) == true
        } catch (e: Exception) {
            Log.w(TAG, "checkHealthAppAuthorization failed: ${e.message}")
            false
        }

        val msg = if (authorized) {
            "✅ เชื่อมต่อ Huawei Health Kit (HMS) แล้ว • พร้อมซิงค์อาหารและน้ำหนัก"
        } else {
            "🔐 พร้อมเชื่อมต่อ Huawei Health Kit • กดปุ่ม 'เชื่อมต่อ Huawei Health' เพื่ออนุญาตสิทธิ์"
        }

        return HuaweiHealthStatus(
            isAgConnectConfigured = true,
            isHmsCoreInstalled = true,
            isHuaweiHealthInstalled = true,
            isAuthorized = authorized,
            summaryMessage = msg
        )
    }

    fun createAuthorizationIntent(context: Context): Intent? {
        if (!ensureAgConnectInitialized(context)) return null
        return try {
            HuaweiHiHealth.getSettingController(context)
                .requestAuthorizationIntent(REQUIRED_SCOPES, true)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create Huawei Health authorization intent: ${e.message}", e)
            null
        }
    }

    fun parseAuthorizationResult(context: Context, data: Intent?): Result<Boolean> {
        return try {
            val authResult = HuaweiHiHealth.getSettingController(context)
                .parseHealthKitAuthResultFromIntent(data)
            if (authResult != null && authResult.isSuccess) {
                Result.success(true)
            } else {
                val code = authResult?.errorCode ?: -1
                Result.failure(IllegalStateException("Huawei Health authorization failed (code=$code)"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun buildNutritionSampleSet(
        context: Context,
        meals: List<MealEntity>,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): SampleSet {
        val dataCollector = DataCollector.Builder()
            .setPackageName(context)
            .setDataType(DataType.DT_INSTANTANEOUS_NUTRITION_FACTS)
            .setDataStreamName("HealthHub_Nutrition")
            .setDataGenerateType(DataCollector.DATA_TYPE_RAW)
            .build()

        val sampleSet = SampleSet.create(dataCollector)
        meals.forEachIndexed { index, meal ->
            val (startInstant, endInstant) = timeHelper.resolveMealTimeRange(meal, index, zoneId)
            val point = sampleSet.createSamplePoint()
                .setTimeInterval(
                    startInstant.toEpochMilli(),
                    endInstant.toEpochMilli(),
                    TimeUnit.MILLISECONDS
                )
            point.getFieldValue(Field.FIELD_MEAL).setIntValue(mapMealType(meal.mealType))
            point.getFieldValue(Field.FIELD_FOOD).setStringValue(meal.name.take(120))

            val nutrients = point.getFieldValue(Field.FIELD_NUTRIENTS_FACTS)
            nutrients.setKeyValue(Field.NUTRIENTS_FACTS_CALORIES, meal.calories.toFloat().coerceAtLeast(0f))
            nutrients.setKeyValue(Field.NUTRIENTS_FACTS_PROTEIN, meal.proteinG.toFloat().coerceAtLeast(0f))
            nutrients.setKeyValue(Field.NUTRIENTS_FACTS_TOTAL_CARBS, meal.carbsG.toFloat().coerceAtLeast(0f))
            nutrients.setKeyValue(Field.NUTRIENTS_FACTS_TOTAL_FAT, meal.fatG.toFloat().coerceAtLeast(0f))
            nutrients.setKeyValue(Field.NUTRIENTS_FACTS_SODIUM, meal.sodiumMg.toFloat().coerceAtLeast(0f))
            if (meal.sugarG > 0.0) {
                nutrients.setKeyValue(Field.NUTRIENTS_FACTS_SUGAR, meal.sugarG.toFloat())
            }
            if (meal.fiberG > 0.0) {
                nutrients.setKeyValue(Field.NUTRIENTS_FACTS_DIETARY_FIBER, meal.fiberG.toFloat())
            }
            sampleSet.addSample(point)
        }
        return sampleSet
    }

    private fun buildWeightSampleSet(
        context: Context,
        dateStr: String,
        weightKg: Double,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Pair<Pair<Long, Long>, SampleSet>? {
        if (weightKg <= 0.0) return null
        val localDate = try {
            LocalDate.parse(dateStr)
        } catch (_: Exception) {
            return null
        }
        val today = LocalDate.now(zoneId)
        if (localDate.isAfter(today)) return null

        val now = Instant.now()
        val dayStart = localDate.atStartOfDay(zoneId).toInstant()
        val nominalEnd = localDate.plusDays(1).atStartOfDay(zoneId).minusSeconds(1).toInstant()
        val dayEnd = if (localDate == today && now.isBefore(nominalEnd)) now else nominalEnd
        val morning = dayStart.plusSeconds(8 * 3600L)
        val recordTime = if (morning.isAfter(dayEnd)) dayEnd else morning

        val collector = DataCollector.Builder()
            .setPackageName(context)
            .setDataType(DataType.DT_INSTANTANEOUS_BODY_WEIGHT)
            .setDataStreamName("HealthHub_BodyWeight")
            .setDataGenerateType(DataCollector.DATA_TYPE_RAW)
            .build()

        val sampleSet = SampleSet.create(collector)
        val point = sampleSet.createSamplePoint()
            .setSamplingTime(recordTime.toEpochMilli(), TimeUnit.MILLISECONDS)
        point.getFieldValue(Field.FIELD_BODY_WEIGHT).setFloatValue(weightKg.toFloat())
        sampleSet.addSample(point)
        return (dayStart.toEpochMilli() to dayEnd.toEpochMilli()) to sampleSet
    }

    suspend fun syncMeal(context: Context, meal: MealEntity): HuaweiSyncResult {
        return syncHistory(
            context = context,
            meals = listOf(meal),
            weightsByDate = emptyMap()
        )
    }

    suspend fun syncDayMeals(
        context: Context,
        dateStr: String,
        meals: List<MealEntity>
    ): HuaweiSyncResult {
        val dayMeals = meals.filter { it.date == dateStr }
        return syncHistory(
            context = context,
            meals = dayMeals,
            weightsByDate = emptyMap()
        )
    }

    suspend fun syncWeight(
        context: Context,
        weightKg: Double,
        dateStr: String
    ): HuaweiSyncResult {
        return syncHistory(
            context = context,
            meals = emptyList(),
            weightsByDate = if (weightKg > 0.0) mapOf(dateStr to weightKg) else emptyMap()
        )
    }

    suspend fun syncHistory(
        context: Context,
        meals: List<MealEntity>,
        weightsByDate: Map<String, Double>
    ): HuaweiSyncResult {
        val status = checkStatus(context)
        if (!status.isAgConnectConfigured || !status.isHmsCoreInstalled || !status.isHuaweiHealthInstalled) {
            return HuaweiSyncResult.NotConfigured(status.summaryMessage)
        }
        if (!status.isAuthorized) {
            return HuaweiSyncResult.AuthRequired(status.summaryMessage)
        }

        return try {
            val dataController = HuaweiHiHealth.getDataController(context)
            val zoneId = ZoneId.systemDefault()
            val today = LocalDate.now(zoneId)
            val now = Instant.now()

            val validMeals = meals.filter { meal ->
                try {
                    !LocalDate.parse(meal.date).isAfter(today)
                } catch (_: Exception) {
                    false
                }
            }
            val mealsByDate = validMeals.groupBy { it.date }.toSortedMap()

            var syncedMealsCount = 0
            mealsByDate.forEach { (dateStr, dayMeals) ->
                val localDate = LocalDate.parse(dateStr)
                val dayStart = localDate.atStartOfDay(zoneId).toInstant()
                val nominalEnd = localDate.plusDays(1).atStartOfDay(zoneId).minusSeconds(1).toInstant()
                val dayEnd = if (localDate == today && now.isBefore(nominalEnd)) {
                    if (now.isAfter(dayStart.plusSeconds(120))) now else dayStart.plusSeconds(120)
                } else {
                    nominalEnd
                }
                val sampleSet = buildNutritionSampleSet(context, dayMeals, zoneId)
                val updateOptions = UpdateOptions.Builder()
                    .setTimeInterval(dayStart.toEpochMilli(), dayEnd.toEpochMilli(), TimeUnit.MILLISECONDS)
                    .setSampleSet(sampleSet)
                    .build()
                awaitTask(dataController.update(updateOptions))
                syncedMealsCount += dayMeals.size
            }

            var syncedWeightsCount = 0
            weightsByDate.forEach { (dateStr, kg) ->
                val built = buildWeightSampleSet(context, dateStr, kg, zoneId) ?: return@forEach
                val (range, sampleSet) = built
                val updateOptions = UpdateOptions.Builder()
                    .setTimeInterval(range.first, range.second, TimeUnit.MILLISECONDS)
                    .setSampleSet(sampleSet)
                    .build()
                awaitTask(dataController.update(updateOptions))
                syncedWeightsCount++
            }

            try {
                awaitTask(dataController.syncAll())
            } catch (e: Exception) {
                Log.w(TAG, "Huawei Health syncAll warning: ${e.message}")
            }

            val msg = "✅ ซิงค์เข้า Huawei Health สำเร็จ: $syncedMealsCount มื้อ (${mealsByDate.size} วัน) + น้ำหนัก $syncedWeightsCount วัน"
            Log.i(TAG, msg)
            HuaweiSyncResult.Success(
                mealsCount = syncedMealsCount,
                daysCount = mealsByDate.size,
                weightsCount = syncedWeightsCount,
                message = msg
            )
        } catch (e: Exception) {
            Log.e(TAG, "Huawei Health sync failed: ${e.message}", e)
            HuaweiSyncResult.Error(e, e.localizedMessage ?: "Huawei Health sync failed")
        }
    }

    private suspend fun <T> awaitTask(task: Task<T>): T? = suspendCancellableCoroutine { cont ->
        task.addOnSuccessListener { result ->
            if (cont.isActive) cont.resume(result)
        }.addOnFailureListener { err ->
            if (cont.isActive) cont.resumeWithException(err)
        }.addOnCanceledListener {
            if (cont.isActive) cont.cancel()
        }
    }
}
