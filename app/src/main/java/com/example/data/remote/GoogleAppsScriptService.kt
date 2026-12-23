package com.example.data.remote

import android.util.Log
import com.example.data.local.BodyCompEntity
import com.example.data.local.DailyLogEntity
import com.example.data.local.IceProfileEntity
import com.example.data.local.LabResultEntity
import com.example.data.local.MedicalVisitEntity
import com.example.data.local.MedicationEntity
import com.example.data.local.MicrocycleWorkoutEntity
import com.example.data.local.NutritionEntryEntity
import com.example.data.local.SleepEntity
import com.example.data.local.VaccineEntity
import com.example.data.local.WorkoutEntity
import com.example.data.model.HealthConstants
import com.example.domain.HubOutboxGenerator
import com.example.util.DateNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern
import kotlin.math.roundToInt

data class ParsedSheetData(
    val nutritionEntries: List<NutritionEntryEntity> = emptyList(),
    val workouts: List<WorkoutEntity> = emptyList(),
    val bodyComps: List<BodyCompEntity> = emptyList(),
    val sleeps: List<SleepEntity> = emptyList(),
    val gymExercises: List<MicrocycleWorkoutEntity> = emptyList(),
    val dailyLogs: List<DailyLogEntity> = emptyList(),
    val medicalVisits: List<MedicalVisitEntity> = emptyList(),
    val medications: List<MedicationEntity> = emptyList(),
    val vaccines: List<VaccineEntity> = emptyList(),
    val labResults: List<LabResultEntity> = emptyList(),
    val iceProfile: IceProfileEntity? = null,
    val activeBmrKcal: Int? = null
)

private data class DatedGymRow(val isoDate: String, val entity: MicrocycleWorkoutEntity)

class GoogleAppsScriptService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .callTimeout(50, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    companion object {
        private const val TAG = "GASService"

        fun isPlaceholderGasUrl(url: String): Boolean {
            val trimmed = url.trim()
            if (trimmed.isBlank()) return true
            if (!trimmed.startsWith("https://script.google.com/macros/s/")) return true
            return trimmed.contains("AKfycbzHealthHubV4SyncEndpoint", ignoreCase = true) ||
                trimmed.contains("YOUR_", ignoreCase = true) ||
                trimmed.contains("/xxxx/", ignoreCase = true)
        }

        fun isValidGasWriteResponse(httpCode: Int, responseBody: String): Boolean {
            if (httpCode !in 200..299) return false
            val trimmed = responseBody.trim()
            if (trimmed.isBlank()) return false
            if (
                trimmed.startsWith("<!DOCTYPE", ignoreCase = true) ||
                trimmed.startsWith("<html", ignoreCase = true) ||
                trimmed.startsWith("❌") ||
                trimmed.contains("script.google.com/macros/s", ignoreCase = true) && trimmed.contains("Page Not Found", ignoreCase = true)
            ) {
                return false
            }
            if (trimmed.startsWith("{")) {
                return runCatching {
                    val json = JSONObject(trimmed)
                    json.optString("status").equals("ok", ignoreCase = true) ||
                        json.optBoolean("ok", false)
                }.getOrDefault(false)
            }
            return trimmed.contains("สำเร็จ") || trimmed.equals("ok", ignoreCase = true)
        }

        fun normalizeMealTypeToThai(mealType: String): String {
            val clean = mealType.trim()
            if (clean.isBlank()) return "มื้อหลัก"
            return when (clean.lowercase()) {
                "breakfast", "morning" -> "มื้อเช้า"
                "lunch", "midday" -> "มื้อกลางวัน"
                "dinner", "evening" -> "มื้อเย็น"
                "snack", "snacks", "drink", "beverage" -> "อาหารว่าง"
                "late night", "supper", "midnight" -> "มื้อดึก"
                "ai camera", "ai snap", "main", "meal" -> "มื้อหลัก"
                else -> clean
            }
        }

        fun buildMealSheetRow(meal: NutritionEntryEntity): List<Any> {
            val displayDate = normalizeToDisplayDate(meal.date)
            val thaiMealType = normalizeMealTypeToThai(meal.mealType)
            val rawNote = meal.note.trim().ifBlank { "-" }
            val safeNote = if (rawNote != "-" && rawNote.replace(",", "").toDoubleOrNull() != null) {
                "หมายเหตุ: $rawNote"
            } else {
                rawNote
            }
            return listOf(
                displayDate,
                thaiMealType,
                meal.name.ifBlank { "อาหารทั่วไป" },
                meal.calories,
                meal.proteinG,
                meal.carbsG,
                meal.fatG,
                meal.sugarG,
                meal.fiberG,
                meal.sodiumMg,
                safeNote,
            )
        }

        fun buildMealGasPayload(meal: NutritionEntryEntity): JSONObject {
            val rowValues = buildMealSheetRow(meal)
            val displayDate = rowValues[0].toString()
            val thaiMealType = rowValues[1].toString()
            val safeNote = rowValues[10].toString()
            val rowArray = JSONArray().apply { rowValues.forEach { put(it) } }
            return JSONObject().apply {
                put("action", "nutrition")
                put("date", displayDate)
                put("meal", thaiMealType)
                put("menu", meal.name)
                put("calories", meal.calories)
                put("protein", meal.proteinG)
                put("carbs", meal.carbsG)
                put("fat", meal.fatG)
                put("sugar", meal.sugarG)
                put("fiber", meal.fiberG)
                put("sodium", meal.sodiumMg)
                put("note", safeNote)
                put("nutrition", JSONArray().put(rowArray))
            }
        }

        fun buildWorkoutSheetRow(workout: WorkoutEntity): List<Any> {
            val displayDate = normalizeToDisplayDate(workout.date)
            val durHours = workout.durationMin / 60
            val durMins = workout.durationMin % 60
            val durFormatted = "%02d:%02d:00".format(java.util.Locale.US, durHours, durMins)
            val paceFormatted = if (workout.distanceKm > 0.0 && workout.durationMin > 0) {
                val p = workout.durationMin / workout.distanceKm
                val pm = p.toInt()
                val ps = ((p - pm) * 60).toInt().coerceIn(0, 59)
                "$pm'${ps.toString().padStart(2, '0')}\""
            } else {
                "-"
            }
            return listOf(
                displayDate,
                workout.type.ifBlank { "Outdoor Run" },
                if (workout.distanceKm > 0) workout.distanceKm else "-",
                durFormatted,
                workout.activeBurnKcal,
                paceFormatted,
                if (workout.elevationDPlus > 0) workout.elevationDPlus else "-",
                "-",
                if (workout.avgHr > 0) workout.avgHr else "-",
                "-",
                "-",
                "-",
                if (workout.cadence > 0) workout.cadence else "-",
                "-",
                "-",
                "-",
                if (workout.gctMs > 0) workout.gctMs else "-",
                "-",
                "-",
                workout.title.ifBlank { "-" },
            )
        }

        fun buildWorkoutGasPayload(workout: WorkoutEntity): JSONObject {
            val row = JSONArray().apply { buildWorkoutSheetRow(workout).forEach { put(it) } }
            return JSONObject().apply {
                put("action", "workout")
                put("workout", JSONArray().put(row))
            }
        }

        fun buildBodyCompSheetRow(bodyComp: BodyCompEntity): List<Any> {
            val displayDate = normalizeToDisplayDate(bodyComp.date)
            val cells = MutableList<Any>(38) { "-" }
            cells[0] = displayDate
            cells[1] = bodyComp.sourceDevice.ifBlank { "Huawei Scale" }
            cells[2] = bodyComp.weightKg
            cells[3] = bodyComp.bodyFatPct
            cells[5] = bodyComp.smmKg
            cells[7] = bodyComp.visceralFat
            cells[11] = bodyComp.waterPct
            cells[24] = bodyComp.aptCm
            cells[37] = "-"
            return cells
        }

        fun buildBodyCompGasPayload(bodyComp: BodyCompEntity): JSONObject {
            val row = JSONArray().apply { buildBodyCompSheetRow(bodyComp).forEach { put(it) } }
            return JSONObject().apply {
                put("action", "bodycomp")
                put("bodycomp", JSONArray().put(row))
            }
        }

        fun buildSleepSheetRow(sleep: SleepEntity): List<Any> {
            val totalMins = (sleep.durationHours * 60.0).roundToInt()
            val durStr = if (totalMins > 0) "${totalMins / 60}h ${totalMins % 60}m" else "-"
            val displayDate = DateNormalizer.normalizeToDisplayDate(sleep.date).ifBlank { sleep.date }
            return listOf(
                displayDate,
                "-",
                "-",
                durStr,
                if (sleep.sleepScore > 0) sleep.sleepScore else "-",
                if (sleep.deepSleepPct > 0) "${sleep.deepSleepPct}%" else "-",
                "-",
                "-",
                "-",
                "-",
                "-",
                if (sleep.avgHr > 0) sleep.avgHr else "-",
                if (sleep.avgHrvMs > 0) sleep.avgHrvMs else "-",
                "-",
                "-",
                "-",
            )
        }

        fun buildSleepGasPayload(sleep: SleepEntity): JSONObject {
            val row = JSONArray().apply { buildSleepSheetRow(sleep).forEach { put(it) } }
            return JSONObject().apply {
                put("action", "sleep")
                put("sleep", JSONArray().put(row))
            }
        }

        /**
         * Extracts Google Spreadsheet ID from either a full URL or a raw ID string.
         * Guards against accidental Google Apps Script URLs or AKfycb deployment IDs.
         */
        fun extractSpreadsheetId(input: String): String {
            val trimmed = input.trim()
            val fallback = HealthConstants.resolveDefaultSpreadsheetId()
            if (trimmed.isBlank()) return fallback
            if (trimmed.contains("script.google.com", ignoreCase = true) || trimmed.startsWith("AKfycb")) {
                return fallback
            }
            val pattern = Pattern.compile("/spreadsheets/d/([a-zA-Z0-9-_]+)")
            val matcher = pattern.matcher(trimmed)
            return if (matcher.find()) {
                val matched = matcher.group(1)
                if (!matched.isNullOrBlank() && !matched.startsWith("AKfycb")) matched else fallback
            } else if (!trimmed.contains("/") && trimmed.length > 20 && !trimmed.startsWith("AKfycb")) {
                trimmed
            } else {
                fallback
            }
        }

        /**
         * Normalizes dates from various formats (dd/MM/yyyy, yyyy-MM-dd, Excel serial numbers like 46361.0)
         * to standard ISO yyyy-MM-dd. Returns empty string if input is not a valid calendar date.
         */
        fun normalizeToIsoDate(raw: String): String = DateNormalizer.normalizeToIsoDate(raw)

        /**
         * Converts ISO yyyy-MM-dd (or Excel serial / mixed date) to Thai/Sheet display format dd/MM/yyyy.
         */
        fun normalizeToDisplayDate(isoDate: String): String {
            val normalized = DateNormalizer.normalizeToDisplayDate(isoDate)
            return normalized.ifBlank { isoDate }
        }

        /**
         * Standard RFC 4180 CSV parser supporting multiline cells and quotes.
         */
        fun parseCsv(csv: String): List<List<String>> {
            val rows = mutableListOf<List<String>>()
            val currentRow = mutableListOf<String>()
            val currentField = StringBuilder()
            var inQuotes = false
            var i = 0

            while (i < csv.length) {
                val c = csv[i]
                when {
                    inQuotes -> {
                        if (c == '"') {
                            if (i + 1 < csv.length && csv[i + 1] == '"') {
                                currentField.append('"')
                                i++ // skip escaped quote
                            } else {
                                inQuotes = false
                            }
                        } else {
                            currentField.append(c)
                        }
                    }
                    c == '"' -> {
                        inQuotes = true
                    }
                    c == ',' -> {
                        currentRow.add(currentField.toString().trim())
                        currentField.setLength(0)
                    }
                    c == '\n' || c == '\r' -> {
                        if (c == '\r' && i + 1 < csv.length && csv[i + 1] == '\n') {
                            i++ // skip LF
                        }
                        currentRow.add(currentField.toString().trim())
                        currentField.setLength(0)
                        if (currentRow.any { it.isNotBlank() }) {
                            rows.add(ArrayList(currentRow))
                        }
                        currentRow.clear()
                    }
                    else -> {
                        currentField.append(c)
                    }
                }
                i++
            }

            if (currentField.isNotEmpty() || currentRow.isNotEmpty()) {
                currentRow.add(currentField.toString().trim())
                if (currentRow.any { it.isNotBlank() }) {
                    rows.add(currentRow)
                }
            }

            return rows
        }
    }

    /**
     * Fetches CSV from public Google Visualization API endpoint:
     * https://docs.google.com/spreadsheets/d/{SPREADSHEET_ID}/gviz/tq?tqx=out:csv&sheet={SHEET_NAME}
     */
    suspend fun fetchSheetCsv(spreadsheetId: String, sheetName: String): String? = withContext(Dispatchers.IO) {
        try {
            val encodedSheet = URLEncoder.encode(sheetName, "UTF-8")
            val url = "https://docs.google.com/spreadsheets/d/$spreadsheetId/gviz/tq?tqx=out:csv&sheet=$encodedSheet"
            val request = Request.Builder()
                .url(url)
                .get()
                .header("User-Agent", "HealthHub-Android/1.0")
                .build()

            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    response.body?.string()
                } else {
                    Log.w(TAG, "Failed to fetch CSV for $sheetName: HTTP ${response.code}")
                    null
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Network error fetching sheet $sheetName: ${e.message}")
            null
        }
    }

    fun parseCsvMapToSheetData(csvByTab: Map<String, String>): ParsedSheetData {
        val nutritionEntries = parseNutritionCsv(csvByTab["🥗 NUTRITION"])
        val workouts = parseWorkoutCsv(csvByTab["🏃 WORKOUT"])
        val bodyComps = parseBodyCompCsv(csvByTab["⚖️ BODYCOMP"])
        val sleeps = parseSleepCsv(csvByTab["😴 SLEEP"])
        val gymExercises = parseGymChecklistCsv(csvByTab["💪 GYM_CHECKLIST"], csvByTab["📅 WEEKLY_PLAN"])
        val dailyLogs = synthesizeDailyLogs(
            csvByTab["📊 DASHBOARD"],
            nutritionEntries,
            workouts,
            bodyComps,
            sleeps
        )
        val medicalVisits = parseMedicalVisitsCsv(csvByTab["🏥 MEDICAL_VISITS"])
        val medications = parseMedicationsCsv(csvByTab["💊 MEDICATIONS"])
        val vaccines = parseVaccinesCsv(csvByTab["💉 VACCINES"])
        val labResults = parseLabResultsCsv(csvByTab["🧪 LAB_RESULTS"])
        val iceProfile = parseIceProfileCsv(csvByTab["🆘 ICE_PROFILE"])
        val activeBmrKcal = extractLatestBmrKcal(csvByTab["⚖️ BODYCOMP"])

        return ParsedSheetData(
            nutritionEntries = nutritionEntries,
            workouts = workouts,
            bodyComps = bodyComps,
            sleeps = sleeps,
            gymExercises = gymExercises,
            dailyLogs = dailyLogs,
            medicalVisits = medicalVisits,
            medications = medications,
            vaccines = vaccines,
            labResults = labResults,
            iceProfile = iceProfile,
            activeBmrKcal = activeBmrKcal
        )
    }

    /**
     * Pulls and parses all 6 core sheets from the Google Spreadsheet:
     * 1. 🥗 NUTRITION
     * 2. 🏃 WORKOUT
     * 3. ⚖️ BODYCOMP
     * 4. 😴 SLEEP
     * 5. 💪 GYM_CHECKLIST
     * 6. 📊 DASHBOARD (for daily energy summaries)
     */
    suspend fun pullAllFromGoogleSheet(spreadsheetId: String): Result<ParsedSheetData> = withContext(Dispatchers.IO) {
        try {
            val resolvedId = extractSpreadsheetId(spreadsheetId)

            // 1. Fetch Nutrition
            val nutritionCsv = fetchSheetCsv(resolvedId, "🥗 NUTRITION")
            val nutritionEntries = parseNutritionCsv(nutritionCsv)

            // 2. Fetch Workouts
            val workoutCsv = fetchSheetCsv(resolvedId, "🏃 WORKOUT")
            val workouts = parseWorkoutCsv(workoutCsv)

            // 3. Fetch BodyComp
            val bodyCompCsv = fetchSheetCsv(resolvedId, "⚖️ BODYCOMP")
            val bodyComps = parseBodyCompCsv(bodyCompCsv)

            // 4. Fetch Sleep
            val sleepCsv = fetchSheetCsv(resolvedId, "😴 SLEEP")
            val sleeps = parseSleepCsv(sleepCsv)

            // 5. Fetch Gym Checklist + Weekly Plan
            val gymCsv = fetchSheetCsv(resolvedId, "💪 GYM_CHECKLIST")
            val weeklyPlanCsv = fetchSheetCsv(resolvedId, "📅 WEEKLY_PLAN")
            val gymExercises = parseGymChecklistCsv(gymCsv, weeklyPlanCsv)

            // 6. Fetch Dashboard & synthesize Daily Logs
            val dashboardCsv = fetchSheetCsv(resolvedId, "📊 DASHBOARD")
            val dailyLogs = synthesizeDailyLogs(dashboardCsv, nutritionEntries, workouts, bodyComps, sleeps)

            // 7-11. Fetch Medical & Records tabs (optional in older sheets)
            val medicalVisits = parseMedicalVisitsCsv(fetchSheetCsv(resolvedId, "🏥 MEDICAL_VISITS"))
            val medications = parseMedicationsCsv(fetchSheetCsv(resolvedId, "💊 MEDICATIONS"))
            val vaccines = parseVaccinesCsv(fetchSheetCsv(resolvedId, "💉 VACCINES"))
            val labResults = parseLabResultsCsv(fetchSheetCsv(resolvedId, "🧪 LAB_RESULTS"))
            val iceProfile = parseIceProfileCsv(fetchSheetCsv(resolvedId, "🆘 ICE_PROFILE"))
            val activeBmrKcal = extractLatestBmrKcal(bodyCompCsv)

            if (nutritionEntries.isEmpty() && workouts.isEmpty() && dailyLogs.isEmpty() && medicalVisits.isEmpty()) {
                return@withContext Result.failure(
                    Exception("ไม่สามารถดึงข้อมูลจาก Google Sheet ได้ (กรุณาตรวจสอบอินเทอร์เน็ตหรือสิทธิ์การแชร์ชีต)")
                )
            }

            Log.d(TAG, "Successfully pulled sheet: ${nutritionEntries.size} meals, ${workouts.size} workouts, ${dailyLogs.size} daily logs, ${medicalVisits.size} medical visits")
            Result.success(
                ParsedSheetData(
                    nutritionEntries = nutritionEntries,
                    workouts = workouts,
                    bodyComps = bodyComps,
                    sleeps = sleeps,
                    gymExercises = gymExercises,
                    dailyLogs = dailyLogs,
                    medicalVisits = medicalVisits,
                    medications = medications,
                    vaccines = vaccines,
                    labResults = labResults,
                    iceProfile = iceProfile,
                    activeBmrKcal = activeBmrKcal
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to pull all data from Google Sheets: ${e.message}", e)
            Result.failure(e)
        }
    }

    /**
     * Parses 🥗 NUTRITION CSV rows into Room NutritionEntryEntity objects.
     */
    private fun parseNutritionCsv(csv: String?): List<NutritionEntryEntity> {
        if (csv.isNullOrBlank()) return emptyList()
        val rows = parseCsv(csv)
        if (rows.size <= 1) return emptyList()

        val headers = rows[0]
        var noteColIdx = headers.indexOfFirst {
            it.contains("หมายเหตุ", ignoreCase = true) || it.equals("note", ignoreCase = true) || it.equals("notes", ignoreCase = true)
        }
        if (noteColIdx < 0) noteColIdx = headers.size - 1

        val results = mutableListOf<NutritionEntryEntity>()
        // Skip header row
        for (i in 1 until rows.size) {
            val row = rows[i]
            if (row.size < 4) continue
            val rawDate = row.getOrNull(0) ?: continue
            val isoDate = normalizeToIsoDate(rawDate)
            if (isoDate.isBlank()) continue

            val mealType = row.getOrNull(1)?.ifBlank { "มื้อหลัก" } ?: "มื้อหลัก"
            val name = row.getOrNull(2)?.ifBlank { "อาหารทั่วไป" } ?: "อาหารทั่วไป"
            val cal = row.getOrNull(3)?.replace(",", "")?.toDoubleOrNull()?.toInt() ?: 0
            val pro = row.getOrNull(4)?.replace(",", "")?.toDoubleOrNull() ?: 0.0
            val carb = row.getOrNull(5)?.replace(",", "")?.toDoubleOrNull() ?: 0.0
            val fat = row.getOrNull(6)?.replace(",", "")?.toDoubleOrNull() ?: 0.0
            val sug = row.getOrNull(7)?.replace(",", "")?.toDoubleOrNull() ?: 0.0
            val fib = row.getOrNull(8)?.replace(",", "")?.toDoubleOrNull() ?: 0.0
            val sod = row.getOrNull(9)?.replace(",", "")?.toDoubleOrNull()?.toInt() ?: 0
            val note = row.getOrNull(noteColIdx)?.trim() ?: ""

            val microPairs = mutableListOf<String>()
            val maxMicroCol = minOf(noteColIdx, row.size, headers.size)
            for (c in 10 until maxMicroCol) {
                val rawVal = row.getOrNull(c)?.replace(",", "")?.trim() ?: ""
                val numVal = rawVal.toDoubleOrNull()
                if (numVal != null && numVal > 0.0) {
                    val colHeader = headers.getOrNull(c)?.trim() ?: continue
                    val formattedVal = if (numVal % 1.0 == 0.0) numVal.toInt().toString() else "%.1f".format(java.util.Locale.US, numVal)
                    microPairs.add("$colHeader=$formattedVal")
                }
            }
            val micronutrientsStr = microPairs.joinToString("|")

            results.add(
                NutritionEntryEntity(
                    date = isoDate,
                    mealType = mealType,
                    name = name,
                    calories = cal,
                    proteinG = pro,
                    carbsG = carb,
                    fatG = fat,
                    sugarG = sug,
                    fiberG = fib,
                    sodiumMg = sod,
                    micronutrientsJson = micronutrientsStr,
                    note = note,
                    timestamp = System.currentTimeMillis() - (rows.size - i) * 60_000L,
                    isSynced = true
                )
            )
        }
        return results
    }

    private fun normalizeHeaderKey(raw: String): String =
        raw.trim().lowercase().replace(Regex("[\\s_\\-()/]+"), "")

    /**
     * Priority-ordered header lookup:
     * 1. Exact normalized match in keyword priority order (`Unit` wins over `Location_Unit`)
     * 2. Substring normalized match in keyword priority order (`Medication_Name` wins over `Hospital_Name`)
     * 3. `fallback` (pass `-1` when optional so missing columns never read unrelated column positions)
     */
    private fun findColIndex(headers: List<String>, fallback: Int, vararg keywords: String): Int {
        val normHeaders = headers.map { normalizeHeaderKey(it) }
        val normKeywords = keywords.map { normalizeHeaderKey(it) }.filter { it.isNotEmpty() }
        for (kw in normKeywords) {
            val exact = normHeaders.indexOfFirst { it == kw }
            if (exact >= 0) return exact
        }
        for (kw in normKeywords) {
            val partial = normHeaders.indexOfFirst { it.contains(kw) }
            if (partial >= 0) return partial
        }
        return fallback
    }

    private fun hasAnyExpectedHeader(headers: List<String>, vararg expectedKeywords: String): Boolean {
        val normHeaders = headers.map { normalizeHeaderKey(it) }.filter { it.isNotEmpty() }
        if (normHeaders.isEmpty()) return false
        return expectedKeywords.any { kw ->
            val nkw = normalizeHeaderKey(kw)
            normHeaders.any { h -> h == nkw || h.contains(nkw) }
        }
    }

    /**
     * Parses 🏃 WORKOUT CSV rows into WorkoutEntity objects using dynamic header lookup.
     */
    private fun parseWorkoutCsv(csv: String?): List<WorkoutEntity> {
        if (csv.isNullOrBlank()) return emptyList()
        val rows = parseCsv(csv)
        if (rows.size <= 1) return emptyList()

        val headers = rows[0]
        val distIdx = findColIndex(headers, 2, "ระยะทาง", "distance")
        val durIdx = findColIndex(headers, 3, "เวลา", "duration")
        val calIdx = findColIndex(headers, 4, "แคล", "พลังงาน", "calories", "burn")
        val elevIdx = findColIndex(headers, 6, "ความชัน", "elevation", "gain")
        val hrIdx = findColIndex(headers, 8, "หัวใจ", "avg hr", "heart")
        val cadIdx = findColIndex(headers, 12, "รอบขา", "cadence")
        val gctIdx = findColIndex(headers, 16, "gct", "ground contact")

        val results = mutableListOf<WorkoutEntity>()
        for (i in 1 until rows.size) {
            val row = rows[i]
            if (row.size < 3) continue
            val rawDate = row.getOrNull(0) ?: continue
            val isoDate = normalizeToIsoDate(rawDate)
            if (isoDate.isBlank()) continue

            val type = row.getOrNull(1)?.ifBlank { "Workout" } ?: "Workout"
            val distance = row.getOrNull(distIdx)?.replace(",", "")?.toDoubleOrNull() ?: 0.0
            val durationStr = row.getOrNull(durIdx) ?: ""
            val durationMin = parseDurationToMinutes(durationStr)
            val calories = row.getOrNull(calIdx)?.replace(",", "")?.toDoubleOrNull()?.toInt() ?: 0
            val avgHr = row.getOrNull(hrIdx)?.replace(",", "")?.toDoubleOrNull()?.toInt() ?: 0
            val elev = row.getOrNull(elevIdx)?.replace(",", "")?.toDoubleOrNull()?.toInt() ?: 0
            val cadence = row.getOrNull(cadIdx)?.replace(",", "")?.toDoubleOrNull()?.toInt() ?: 0
            val gct = row.getOrNull(gctIdx)?.replace(",", "")?.toDoubleOrNull()?.toInt() ?: 0

            results.add(
                WorkoutEntity(
                    date = isoDate,
                    type = type,
                    title = "$type ${if (distance > 0) "%.1f km".format(distance) else ""}".trim(),
                    distanceKm = distance,
                    durationMin = durationMin,
                    activeBurnKcal = calories,
                    avgHr = avgHr,
                    elevationDPlus = elev,
                    cadence = cadence,
                    gctMs = gct,
                    isSynced = true
                )
            )
        }
        return results
    }

    /**
     * Parses ⚖️ BODYCOMP CSV rows into BodyCompEntity objects using dynamic header lookup.
     */
    private fun parseBodyCompCsv(csv: String?): List<BodyCompEntity> {
        if (csv.isNullOrBlank()) return emptyList()
        val rows = parseCsv(csv)
        if (rows.size <= 1) return emptyList()

        val headers = rows[0]
        val weightIdx = findColIndex(headers, 2, "น้ำหนัก", "weight")
        val fatPctIdx = findColIndex(headers, 3, "% ไขมัน", "ไขมัน (%)", "bodyfat", "fat")
        val smmIdx = findColIndex(headers, 5, "กล้ามเนื้อโครงร่าง", "skeletalmuscle", "smm", "skeletal")
        val visceralIdx = findColIndex(headers, 7, "ไขมันช่องท้อง", "visceral")
        val waterIdx = findColIndex(headers, 11, "น้ำในร่างกาย", "bodywater", "water")
        val aptIdx = findColIndex(headers, 24, "anteriorpelvictilt", "pelvic", "apt", "เชิงกราน")

        val results = mutableListOf<BodyCompEntity>()
        for (i in 1 until rows.size) {
            val row = rows[i]
            if (row.size < 4) continue
            val rawDate = row.getOrNull(0) ?: continue
            val isoDate = normalizeToIsoDate(rawDate)
            if (isoDate.isBlank()) continue

            val source = row.getOrNull(1)?.ifBlank { "Scale" } ?: "Scale"
            val weight = row.getOrNull(weightIdx)?.replace(",", "")?.toDoubleOrNull() ?: continue
            val fatPct = row.getOrNull(fatPctIdx)?.replace(",", "")?.toDoubleOrNull() ?: 0.0
            val smm = row.getOrNull(smmIdx)?.replace(",", "")?.toDoubleOrNull() ?: 0.0
            val water = row.getOrNull(waterIdx)?.replace(",", "")?.toDoubleOrNull() ?: 0.0
            // Keep 0.0 when device did not measure APT (e.g. Huawei Scale '-') so latest 3D Visbody APT carries forward!
            val apt = row.getOrNull(aptIdx)?.replace(",", "")?.toDoubleOrNull() ?: 0.0
            val visceral = row.getOrNull(visceralIdx)?.replace(",", "")?.toDoubleOrNull()?.toInt() ?: 0

            results.add(
                BodyCompEntity(
                    date = isoDate,
                    sourceDevice = source,
                    weightKg = weight,
                    bodyFatPct = fatPct,
                    smmKg = smm,
                    waterPct = water,
                    aptCm = apt,
                    visceralFat = visceral,
                    isSynced = true
                )
            )
        }
        return results
    }

    private fun extractLatestBmrKcal(bodyCompCsv: String?): Int? {
        if (bodyCompCsv.isNullOrBlank()) return null
        val rows = parseCsv(bodyCompCsv)
        if (rows.size <= 1) return null
        val headers = rows[0]
        val bmrIdx = findColIndex(headers, 20, "bmr", "การเผาผลาญพื้นฐาน", "เผาผลาญพื้นฐาน")
        var bestDate = ""
        var bestBmr: Int? = null
        for (i in 1 until rows.size) {
            val row = rows[i]
            val isoDate = normalizeToIsoDate(row.getOrNull(0) ?: continue)
            if (isoDate.isBlank()) continue
            val bmr = row.getOrNull(bmrIdx)?.replace(",", "")?.toDoubleOrNull()?.roundToInt() ?: continue
            if (bmr !in 900..4000) continue
            if (isoDate >= bestDate) {
                bestDate = isoDate
                bestBmr = bmr
            }
        }
        return bestBmr
    }

    /**
     * Parses 😴 SLEEP CSV rows into SleepEntity objects using dynamic header lookup.
     */
    private fun parseSleepCsv(csv: String?): List<SleepEntity> {
        if (csv.isNullOrBlank()) return emptyList()
        val rows = parseCsv(csv)
        if (rows.size <= 1) return emptyList()

        val headers = rows[0]
        val totalSleepIdx = findColIndex(headers, 3, "เวลานอนรวม", "totalsleep", "duration")
        val scoreIdx = findColIndex(headers, 4, "sleepscore", "คะแนน", "score")
        val deepIdx = findColIndex(headers, 5, "deepsleep", "หลับลึก", "deep")
        val hrIdx = findColIndex(headers, 11, "avgsleephr", "หัวใจ", "avghr", "heart")
        val hrvIdx = findColIndex(headers, 12, "hrv")

        val results = mutableListOf<SleepEntity>()
        for (i in 1 until rows.size) {
            val row = rows[i]
            if (row.size < 4) continue
            val rawDate = row.getOrNull(0) ?: continue
            val isoDate = normalizeToIsoDate(rawDate)
            if (isoDate.isBlank()) continue

            val totalSleepStr = row.getOrNull(totalSleepIdx) ?: ""
            val durationHours = parseSleepHours(totalSleepStr)
            val score = row.getOrNull(scoreIdx)?.replace(",", "")?.toDoubleOrNull()?.roundToInt() ?: 0
            val deepStr = row.getOrNull(deepIdx) ?: ""
            val deepPct = Regex("(\\d+(?:\\.\\d+)?)\\s*%").find(deepStr)?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.roundToInt()
                ?: deepStr.replace(",", "").toDoubleOrNull()?.let { if (it in 0.01..1.0) (it * 100).roundToInt() else it.roundToInt() }
                ?: 0
            val avgHr = row.getOrNull(hrIdx)?.replace(",", "")?.toDoubleOrNull()?.roundToInt() ?: 0
            val avgHrv = row.getOrNull(hrvIdx)?.replace(",", "")?.toDoubleOrNull()?.roundToInt() ?: 0

            results.add(
                SleepEntity(
                    date = isoDate,
                    durationHours = durationHours,
                    sleepScore = score,
                    deepSleepPct = deepPct,
                    avgHr = avgHr,
                    avgHrvMs = avgHrv,
                    isSynced = true
                )
            )
        }
        return results
    }

    private data class WeeklyPlanRow(
        val dayCode: String,
        val dayOfWeek: String,
        val focusProgram: String,
        val targetDuration: String,
        val notesProtocol: String
    )

    private fun parseWeeklyPlanCsv(csv: String?): Map<String, WeeklyPlanRow> {
        if (csv.isNullOrBlank()) return emptyMap()
        val rows = parseCsv(csv)
        if (rows.size <= 1) return emptyMap()
        val headers = rows[0]
        if (!hasAnyExpectedHeader(headers, "planid", "focusprogram", "dayofweek", "แผนซ้อม")) {
            return emptyMap()
        }
        val idIdx = findColIndex(headers, 0, "planid", "daycode", "id")
        val dayIdx = findColIndex(headers, 1, "dayofweek", "วัน")
        val focusIdx = findColIndex(headers, 2, "programtitle", "focusprogram", "program", "focus")
        val targetIdx = findColIndex(headers, 3, "targetfocus", "targetdurationdist", "target", "duration")
        val notesIdx = findColIndex(headers, 4, "keysessions", "notesprotocol", "notes", "หมายเหตุ")

        val dayCodeMap = mapOf(
            "วันอาทิตย์" to "P-01",
            "วันจันทร์" to "P-02",
            "วันอังคาร" to "P-03",
            "วันพุธ" to "P-04",
            "วันพฤหัสบดี" to "P-05",
            "วันศุกร์" to "P-06",
            "วันเสาร์" to "P-07"
        )
        val map = mutableMapOf<String, WeeklyPlanRow>()
        for (i in 1 until rows.size) {
            val r = rows[i]
            val dayOfWeek = r.getOrNull(dayIdx)?.trim().orEmpty()
            val rawId = r.getOrNull(idIdx)?.trim().orEmpty()
            val dayCode = if (rawId.matches(Regex("P-0[1-7]", RegexOption.IGNORE_CASE))) {
                rawId.uppercase()
            } else {
                dayCodeMap[dayOfWeek] ?: continue
            }
            val focus = r.getOrNull(focusIdx)?.trim().orEmpty()
            if (focus.isBlank()) continue
            map[dayCode] = WeeklyPlanRow(
                dayCode = dayCode,
                dayOfWeek = dayOfWeek.ifBlank { dayCode },
                focusProgram = focus,
                targetDuration = r.getOrNull(targetIdx)?.trim().orEmpty(),
                notesProtocol = r.getOrNull(notesIdx)?.trim().orEmpty()
            )
        }
        return map
    }

    /**
     * Parses 💪 GYM_CHECKLIST (+ optional 📅 WEEKLY_PLAN) CSV rows into MicrocycleWorkoutEntity objects.
     */
    private fun parseGymChecklistCsv(csv: String?, weeklyPlanCsv: String? = null): List<MicrocycleWorkoutEntity> {
        val weeklyPlan = parseWeeklyPlanCsv(weeklyPlanCsv)
        if (csv.isNullOrBlank() && weeklyPlan.isEmpty()) return emptyList()
        val rows = if (!csv.isNullOrBlank()) parseCsv(csv) else emptyList()

        val dayCodeMap = mapOf(
            "วันอาทิตย์" to "P-01",
            "วันจันทร์" to "P-02",
            "วันอังคาร" to "P-03",
            "วันพุธ" to "P-04",
            "วันพฤหัสบดี" to "P-05",
            "วันศุกร์" to "P-06",
            "วันเสาร์" to "P-07"
        )

        val rawRows = mutableListOf<DatedGymRow>()
        for (i in 1 until rows.size) {
            val row = rows[i]
            if (row.size < 5) continue
            val rawDate = row.getOrNull(1) ?: ""
            val isoDate = normalizeToIsoDate(rawDate)
            val dayOfWeek = row.getOrNull(2)?.trim() ?: ""
            val dayCode = dayCodeMap[dayOfWeek] ?: "P-01"
            val done = row.getOrNull(3)?.equals("TRUE", ignoreCase = true) == true
            val exerciseName = row.getOrNull(4)?.takeIf { it.isNotBlank() } ?: continue
            val targetMuscle = row.getOrNull(5)?.trim().orEmpty().ifBlank { "Strength" }
            val setsReps = row.getOrNull(6) ?: "3 Sets × 10 Reps"
            val maxWeight = row.getOrNull(7)?.replace(",", "")?.toDoubleOrNull() ?: 0.0
            val actualWeights = row.getOrNull(8)?.trim().orEmpty()
            val cues = row.getOrNull(9)?.trim().orEmpty()
            val planForDay = weeklyPlan[dayCode]
            val richNotes = listOfNotNull(
                targetMuscle.takeIf { it.isNotBlank() },
                actualWeights.takeIf { it.isNotBlank() && it != "-" }?.let { "Sets: $it" },
                cues.takeIf { it.isNotBlank() && it != "-" }
            ).joinToString(" • ")

            val sets = extractSetsCount(setsReps)
            val sessionTitle = when {
                planForDay != null && isoDate.isNotBlank() -> "${planForDay.focusProgram} • ล่าสุด $rawDate"
                planForDay != null -> planForDay.focusProgram
                isoDate.isNotBlank() -> "$dayOfWeek • ล่าสุด $rawDate"
                else -> targetMuscle
            }

            rawRows.add(
                DatedGymRow(
                    isoDate = isoDate,
                    entity = MicrocycleWorkoutEntity(
                        dayCode = dayCode,
                        dayName = if (isoDate.isNotBlank()) "$dayOfWeek ($rawDate)" else dayOfWeek.ifBlank { "วันซ้อม" },
                        sessionTitle = sessionTitle,
                        exerciseName = exerciseName,
                        setsReps = setsReps,
                        topWeightKg = maxWeight,
                        targetRpe = 8.0,
                        restSeconds = 90,
                        completedSets = if (done) sets else 0,
                        totalSets = sets,
                        isCompleted = done,
                        notes = richNotes,
                        isSynced = true
                    )
                )
            )
        }

        // Keep only the latest session date per dayCode so historical weeks don't duplicate
        val results = mutableListOf<MicrocycleWorkoutEntity>()
        val coveredCodes = mutableSetOf<String>()
        rawRows.groupBy { it.entity.dayCode }.forEach { (code, dayItems) ->
            coveredCodes.add(code)
            val latestIso = dayItems.maxOfOrNull { it.isoDate } ?: ""
            val latestSession = if (latestIso.isNotBlank()) {
                dayItems.filter { it.isoDate == latestIso }
            } else {
                dayItems
            }
            results.addAll(latestSession.map { it.entity })
        }

        // Populate days defined in 📅 WEEKLY_PLAN that have no gym exercises (e.g. P-01 Full Rest Day)
        weeklyPlan.values.sortedBy { it.dayCode }.forEach { plan ->
            if (plan.dayCode !in coveredCodes) {
                val isRest = plan.focusProgram.contains("พัก", ignoreCase = true) ||
                    plan.focusProgram.contains("rest", ignoreCase = true)
                results.add(
                    MicrocycleWorkoutEntity(
                        dayCode = plan.dayCode,
                        dayName = plan.dayOfWeek,
                        sessionTitle = plan.focusProgram,
                        exerciseName = plan.focusProgram,
                        setsReps = plan.targetDuration.ifBlank { if (isRest) "Active Recovery" else "1 Session" },
                        topWeightKg = 0.0,
                        targetRpe = if (isRest) 3.0 else 7.0,
                        restSeconds = 0,
                        completedSets = if (isRest) 1 else 0,
                        totalSets = 1,
                        isCompleted = isRest,
                        notes = plan.notesProtocol,
                        isSynced = true
                    )
                )
            }
        }
        return results.sortedBy { it.dayCode }
    }

    /**
     * Combines DASHBOARD summary rows with detailed nutrition, workout, body comp, and sleep.
     */
    private fun synthesizeDailyLogs(
        dashboardCsv: String?,
        nutritionEntries: List<NutritionEntryEntity>,
        workouts: List<WorkoutEntity>,
        bodyComps: List<BodyCompEntity>,
        sleeps: List<SleepEntity>
    ): List<DailyLogEntity> {
        val dateMap = mutableMapOf<String, DailyLogEntity>()

        // 1. Process DASHBOARD table if available
        if (!dashboardCsv.isNullOrBlank()) {
            val rows = parseCsv(dashboardCsv)
            for (i in 1 until rows.size) {
                val row = rows[i]
                if (row.size < 4) continue
                val rawDate = row.getOrNull(1) ?: continue
                val isoDate = normalizeToIsoDate(rawDate)
                if (isoDate.isBlank()) continue

                val intake = row.getOrNull(2)?.replace(",", "")?.toIntOrNull() ?: 0
                val macroStr = row.getOrNull(3) ?: ""
                val (pro, carb, fat) = parseMacroSummary(macroStr)
                val sodiumSugarStr = row.getOrNull(4) ?: ""
                val (sugar, sodium) = parseSugarSodium(sodiumSugarStr)
                val workoutSummary = row.getOrNull(5) ?: ""
                val burn = extractKcal(workoutSummary)

                dateMap[isoDate] = DailyLogEntity(
                    date = isoDate,
                    intakeKcal = intake,
                    proteinG = pro,
                    carbsG = carb,
                    fatG = fat,
                    sodiumMg = sodium,
                    sugarG = sugar,
                    activeBurnKcal = burn,
                    workoutTitle = workoutSummary.ifBlank { "พัก (Rest Day)" },
                    isSynced = true
                )
            }
        }

        // 2. Synthesize all dates from individual sheets
        val allDates = (nutritionEntries.map { it.date } +
                workouts.map { it.date } +
                bodyComps.map { it.date } +
                sleeps.map { it.date } +
                dateMap.keys).distinct().sortedDescending()

        val sortedBodyComps = bodyComps.sortedBy { it.date }
        val latestBodyComp = sortedBodyComps.lastOrNull()
        val latestAptBodyComp = sortedBodyComps.lastOrNull { it.aptCm > 0.0 }
        val sortedSleeps = sleeps.sortedBy { it.date }
        val latestScoredSleep = sortedSleeps.lastOrNull { it.sleepScore > 0 } ?: sortedSleeps.lastOrNull()

        for (date in allDates) {
            val existing = dateMap[date]
            val dayMeals = nutritionEntries.filter { it.date == date }
            val dayWorkouts = workouts.filter { it.date == date }
            val dayBodyComp = sortedBodyComps.lastOrNull { it.date <= date } ?: latestBodyComp
            val resolvedAptCm = sortedBodyComps.lastOrNull { it.date <= date && it.aptCm > 0.0 }?.aptCm
                ?: latestAptBodyComp?.aptCm
                ?: 9.4
            val exactDaySleep = sortedSleeps.lastOrNull { it.date == date }
            val fallbackSleep = sortedSleeps.lastOrNull { it.date <= date && it.sleepScore > 0 } ?: latestScoredSleep

            val intake = if (dayMeals.isNotEmpty()) dayMeals.sumOf { it.calories } else existing?.intakeKcal ?: 0
            val pro = if (dayMeals.isNotEmpty()) dayMeals.sumOf { it.proteinG }.roundToInt() else existing?.proteinG ?: 0
            val carb = if (dayMeals.isNotEmpty()) dayMeals.sumOf { it.carbsG }.roundToInt() else existing?.carbsG ?: 0
            val fat = if (dayMeals.isNotEmpty()) dayMeals.sumOf { it.fatG }.roundToInt() else existing?.fatG ?: 0
            val sug = if (dayMeals.isNotEmpty()) dayMeals.sumOf { it.sugarG } else existing?.sugarG ?: 0.0
            val fib = if (dayMeals.isNotEmpty()) dayMeals.sumOf { it.fiberG } else existing?.fiberG ?: 0.0
            val sod = if (dayMeals.isNotEmpty()) dayMeals.sumOf { it.sodiumMg } else existing?.sodiumMg ?: 0

            val burn = if (dayWorkouts.isNotEmpty()) dayWorkouts.sumOf { it.activeBurnKcal } else existing?.activeBurnKcal ?: 0
            val workoutTitle = if (dayWorkouts.isNotEmpty()) {
                dayWorkouts.joinToString(", ") { it.title }.take(60)
            } else {
                existing?.workoutTitle ?: "พัก (Rest Day)"
            }

            dateMap[date] = DailyLogEntity(
                date = date,
                intakeKcal = intake,
                carbsG = carb,
                fatG = fat,
                proteinG = pro,
                sodiumMg = sod,
                sugarG = sug,
                fiberG = fib,
                activeBurnKcal = burn,
                workoutTitle = workoutTitle,
                weightKg = dayBodyComp?.weightKg ?: 75.05,
                weightSource = dayBodyComp?.sourceDevice ?: "Huawei Scale 3 BLE",
                smmKg = dayBodyComp?.smmKg ?: 30.8,
                bodyFatPct = dayBodyComp?.bodyFatPct ?: 23.2,
                aptCm = resolvedAptCm,
                sleepHrvMs = exactDaySleep?.avgHrvMs ?: (fallbackSleep?.avgHrvMs ?: 0),
                sleepScore = exactDaySleep?.sleepScore ?: (fallbackSleep?.sleepScore ?: 0),
                isSynced = true
            )
        }

        return dateMap.values.sortedByDescending { it.date }
    }

    // Helper parsing utilities
    private fun parseDurationToMinutes(durationStr: String): Int {
        val clean = durationStr.trim()
        if (clean.isBlank() || clean == "-") return 0
        val parts = clean.split(":")
        return when (parts.size) {
            3 -> {
                val h = parts[0].toIntOrNull() ?: 0
                val m = parts[1].toIntOrNull() ?: 0
                val s = parts[2].toDoubleOrNull() ?: 0.0
                h * 60 + m + (s / 60.0).roundToInt()
            }
            2 -> {
                val m = parts[0].toIntOrNull() ?: 0
                val s = parts[1].toDoubleOrNull() ?: 0.0
                m + (s / 60.0).roundToInt()
            }
            else -> {
                val minMatch = Pattern.compile("(\\d+(?:\\.\\d+)?)").matcher(clean)
                if (minMatch.find()) minMatch.group(1)?.toDoubleOrNull()?.roundToInt() ?: 0 else 0
            }
        }
    }

    private fun parseSleepHours(str: String): Double {
        val clean = str.trim()
        if (clean.isBlank() || clean == "-") return 0.0
        val hMatcher = Pattern.compile("(\\d+)\\s*(?:h|ชม)", Pattern.CASE_INSENSITIVE).matcher(clean)
        val mMatcher = Pattern.compile("(\\d+)\\s*(?:m|นาที)", Pattern.CASE_INSENSITIVE).matcher(clean)
        val hasH = hMatcher.find()
        val hasM = mMatcher.find()
        if (hasH || hasM) {
            val h = if (hasH) hMatcher.group(1)?.toDoubleOrNull() ?: 0.0 else 0.0
            val m = if (hasM) mMatcher.group(1)?.toDoubleOrNull() ?: 0.0 else 0.0
            return h + (m / 60.0)
        }
        return clean.toDoubleOrNull() ?: 0.0
    }

    private fun extractSetsCount(str: String): Int {
        val matcher = Pattern.compile("(\\d+)\\s*(?:sets|set)").matcher(str.lowercase())
        return if (matcher.find()) matcher.group(1)?.toIntOrNull() ?: 3 else 3
    }

    private fun parseMacroSummary(str: String): Triple<Int, Int, Int> {
        val pro = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*P").matcher(str).let { if (it.find()) it.group(1)?.toDoubleOrNull()?.toInt() ?: 0 else 0 }
        val carb = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*C").matcher(str).let { if (it.find()) it.group(1)?.toDoubleOrNull()?.toInt() ?: 0 else 0 }
        val fat = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*F").matcher(str).let { if (it.find()) it.group(1)?.toDoubleOrNull()?.toInt() ?: 0 else 0 }
        return Triple(pro, carb, fat)
    }

    private fun parseSugarSodium(str: String): Pair<Double, Int> {
        val sugar = Pattern.compile("น้ำตาล\\s*(\\d+(?:\\.\\d+)?)\\s*g").matcher(str).let {
            if (it.find()) it.group(1)?.toDoubleOrNull() ?: 0.0 else 0.0
        }
        val sodium = Pattern.compile("Na\\s*([\\d,]+)\\s*mg").matcher(str).let {
            if (it.find()) it.group(1)?.replace(",", "")?.toIntOrNull() ?: 0 else 0
        }
        return Pair(sugar, sodium)
    }

    private fun extractKcal(str: String): Int {
        val matcher = Pattern.compile("([\\d,]+)\\s*kcal").matcher(str)
        return if (matcher.find()) matcher.group(1)?.replace(",", "")?.toIntOrNull() ?: 0 else 0
    }

    /**
     * Sends payload to deployed Google Apps Script Web App and validates JSON confirmation
     * (rejecting placeholder URLs, HTTP 404s, and Apps Script 200 OK HTML error pages).
     */
    suspend fun syncPayloadToGas(webhookUrl: String, payload: JSONObject): Boolean = withContext(Dispatchers.IO) {
        if (isPlaceholderGasUrl(webhookUrl)) {
            Log.w(TAG, "GAS webhook URL is blank or placeholder; storing entry locally as unsynced")
            return@withContext false
        }
        try {
            val body = payload.toString().toRequestBody("text/plain; charset=utf-8".toMediaType())
            val request = Request.Builder()
                .url(webhookUrl.trim())
                .post(body)
                .header("User-Agent", "HealthHub-Android/7.0")
                .build()
            client.newCall(request).execute().use { response ->
                val respText = response.body?.string().orEmpty()
                val ok = isValidGasWriteResponse(response.code, respText)
                if (!ok) {
                    Log.w(TAG, "GAS write rejected (HTTP ${response.code}): ${respText.take(200)}")
                }
                ok
            }
        } catch (e: Exception) {
            Log.w(TAG, "Offline or webhook unreachable, stored locally in Room: ${e.message}")
            false
        }
    }

    /**
     * Syncs a Meal to the deployed Health Sync Hub Apps Script Web App (`doPost` `nutrition: [[...]]`).
     */
    suspend fun syncMealToSheet(webhookUrl: String, meal: NutritionEntryEntity): Boolean = withContext(Dispatchers.IO) {
        if (isPlaceholderGasUrl(webhookUrl)) return@withContext false
        try {
            syncPayloadToGas(webhookUrl, buildMealGasPayload(meal))
        } catch (e: Exception) {
            Log.w(TAG, "Error syncing meal to GAS: ${e.message}")
            false
        }
    }

    suspend fun syncWorkoutToSheet(webhookUrl: String, workout: WorkoutEntity): Boolean = withContext(Dispatchers.IO) {
        if (isPlaceholderGasUrl(webhookUrl)) return@withContext false
        runCatching { syncPayloadToGas(webhookUrl, buildWorkoutGasPayload(workout)) }.getOrDefault(false)
    }

    suspend fun syncBodyCompToSheet(webhookUrl: String, bodyComp: BodyCompEntity): Boolean = withContext(Dispatchers.IO) {
        if (isPlaceholderGasUrl(webhookUrl)) return@withContext false
        runCatching { syncPayloadToGas(webhookUrl, buildBodyCompGasPayload(bodyComp)) }.getOrDefault(false)
    }

    suspend fun syncSleepToSheet(webhookUrl: String, sleep: SleepEntity): Boolean = withContext(Dispatchers.IO) {
        if (isPlaceholderGasUrl(webhookUrl)) return@withContext false
        runCatching { syncPayloadToGas(webhookUrl, buildSleepGasPayload(sleep)) }.getOrDefault(false)
    }

    private fun normalizeClaimStatus(raw: String): String {
        val clean = raw.trim().lowercase()
        return when {
            clean.isBlank() || clean == "-" || clean == "none" || clean == "n/a" -> "none"
            clean.contains("approve") || clean.contains("อนุมัติ") || clean.contains("paid") -> "approved"
            clean.contains("pend") || clean.contains("รอ") || clean.contains("submit") -> "pending"
            clean.contains("reject") || clean.contains("ปฏิเสธ") || clean.contains("deny") -> "rejected"
            else -> clean
        }
    }

    private fun parseRefBoundsFromRange(rangeStr: String): Pair<Double, Double> {
        val clean = rangeStr.replace(",", "").trim()
        if (clean.isBlank() || clean == "-") return 0.0 to 0.0
        Regex("<\\s*=?(?:\\s*)(\\d+(?:\\.\\d+)?)").find(clean)?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.let {
            return 0.0 to it
        }
        Regex(">\\s*=?(?:\\s*)(\\d+(?:\\.\\d+)?)").find(clean)?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.let {
            return it to 0.0
        }
        val dashMatch = Regex("(\\d+(?:\\.\\d+)?)\\s*[-–~]\\s*(\\d+(?:\\.\\d+)?)").find(clean)
        if (dashMatch != null) {
            val lo = dashMatch.groupValues[1].toDoubleOrNull() ?: 0.0
            val hi = dashMatch.groupValues[2].toDoubleOrNull() ?: 0.0
            return lo to hi
        }
        return 0.0 to 0.0
    }

    private fun normalizeLabStatus(rawStatus: String, rawFlag: String, value: Double, refMin: Double, refMax: Double): String {
        val st = rawStatus.trim().lowercase()
        val fl = rawFlag.trim().uppercase()
        return when {
            st.contains("borderline") || st.startsWith("improving") || fl == "B" -> "borderline"
            fl in setOf("H", "L", "HH", "LL", "A", "ABNORMAL", "CRITICAL") -> "abnormal"
            st.startsWith("above") || st.startsWith("below") || st.startsWith("high") || st.startsWith("low") || st.startsWith("abnormal") -> "abnormal"
            st.startsWith("normal") || st.startsWith("no acute") || st.startsWith("calculated") || fl == "N" -> "normal"
            (refMax > 0.0 && value > refMax) || (refMin > 0.0 && value < refMin) -> "abnormal"
            else -> "normal"
        }
    }

    fun parseMedicalVisitsCsv(csv: String?): List<MedicalVisitEntity> {
        if (csv.isNullOrBlank()) return emptyList()
        val rows = parseCsv(csv)
        if (rows.size <= 1) return emptyList()
        val headers = rows[0]
        if (!hasAnyExpectedHeader(headers, "visitid", "hospitalname", "hospital", "chiefcomplaint", "diagnosis", "โรงพยาบาล")) {
            return emptyList()
        }
        val visitIdIdx = findColIndex(headers, 0, "visitid")
        val dateIdx = findColIndex(headers, 1, "date", "วันที่")
        val hospitalIdx = findColIndex(headers, 2, "hospitalname", "hospital", "clinic", "โรงพยาบาล")
        val doctorIdx = findColIndex(headers, -1, "doctor", "แพทย์")
        val visitTypeIdx = findColIndex(headers, -1, "visittype")
        val symptomsIdx = findColIndex(headers, -1, "symptoms", "chiefcomplaintpanel", "chiefcomplaint", "อาการ")
        val diagIdx = findColIndex(headers, -1, "diagnosis", "keyfindingssummary", "keyfindings", "วินิจฉัย")
        val costIdx = findColIndex(headers, -1, "totalcostthb", "totalcost", "cost", "ค่าใช้จ่าย")
        val statusIdx = findColIndex(headers, -1, "insuranceclaimstatus", "claimstatus", "สถานะเคลม")
        val claimAmtIdx = findColIndex(headers, -1, "claimamountthb", "claimamount", "ยอดเคลม")
        val netIdx = findColIndex(headers, -1, "netoutofpocket")
        val recvDateIdx = findColIndex(headers, -1, "claimreceiveddate")
        val extRefIdx = findColIndex(headers, -1, "externalrefid")
        val claimRefIdx = findColIndex(headers, -1, "claimrefid")
        val urlIdx = findColIndex(headers, -1, "attachmentdriveurl", "attachmenturl", "sourcefileurl")
        val notesIdx = findColIndex(headers, -1, "notes", "หมายเหตุ")
        val followUpIdx = findColIndex(headers, -1, "followupdate", "followup")

        val results = mutableListOf<MedicalVisitEntity>()
        for (i in 1 until rows.size) {
            val row = rows[i]
            val isoDate = normalizeToIsoDate(row.getOrNull(dateIdx).orEmpty())
            if (isoDate.isBlank()) continue
            val hospital = row.getOrNull(hospitalIdx)?.trim().orEmpty()
            val rawSymptoms = if (symptomsIdx >= 0) row.getOrNull(symptomsIdx)?.trim().orEmpty() else ""
            val visitType = if (visitTypeIdx >= 0) row.getOrNull(visitTypeIdx)?.trim().orEmpty() else ""
            val symptoms = listOfNotNull(
                visitType.takeIf { it.isNotBlank() && it != "-" },
                rawSymptoms.takeIf { it.isNotBlank() && it != "-" }
            ).joinToString(" • ")
            val diag = (if (diagIdx >= 0) row.getOrNull(diagIdx)?.trim().orEmpty() else "").ifBlank { symptoms }
            if (hospital.isBlank() && diag.isBlank() && symptoms.isBlank()) continue

            val visitId = row.getOrNull(visitIdIdx)?.trim().orEmpty().ifBlank { "MV-$i" }
            val totalCost = HubOutboxGenerator.roundMoney(
                (if (costIdx >= 0) row.getOrNull(costIdx) else null)?.replace(",", "")?.toDoubleOrNull() ?: 0.0
            )
            val claimStatus = normalizeClaimStatus(if (statusIdx >= 0) row.getOrNull(statusIdx).orEmpty() else "")
            val claimAmount = HubOutboxGenerator.roundMoney(
                (if (claimAmtIdx >= 0) row.getOrNull(claimAmtIdx) else null)?.replace(",", "")?.toDoubleOrNull() ?: 0.0
            )
            val parsedNet = (if (netIdx >= 0) row.getOrNull(netIdx) else null)?.replace(",", "")?.toDoubleOrNull()
            val netOutOfPocket = parsedNet?.let { HubOutboxGenerator.roundMoney(it) }
                ?: HubOutboxGenerator.computeNetOutOfPocket(totalCost, claimStatus, claimAmount)

            results.add(
                MedicalVisitEntity(
                    visitId = visitId,
                    date = isoDate,
                    hospital = hospital,
                    doctor = if (doctorIdx >= 0) row.getOrNull(doctorIdx)?.trim().orEmpty() else "",
                    symptoms = symptoms,
                    diagnosis = diag,
                    totalCost = totalCost,
                    insuranceClaimStatus = claimStatus,
                    claimAmount = claimAmount,
                    netOutOfPocket = netOutOfPocket,
                    claimReceivedDate = if (recvDateIdx >= 0) normalizeToIsoDate(row.getOrNull(recvDateIdx).orEmpty()) else "",
                    externalRefId = (if (extRefIdx >= 0) row.getOrNull(extRefIdx)?.trim().orEmpty() else "").ifBlank { "hh_visit_$visitId" },
                    claimRefId = (if (claimRefIdx >= 0) row.getOrNull(claimRefIdx)?.trim().orEmpty() else "").ifBlank { "hh_claim_$visitId" },
                    attachmentDriveUrl = if (urlIdx >= 0) row.getOrNull(urlIdx)?.trim().orEmpty() else "",
                    followUpDate = if (followUpIdx >= 0) normalizeToIsoDate(row.getOrNull(followUpIdx).orEmpty()) else "",
                    notes = if (notesIdx >= 0) row.getOrNull(notesIdx)?.trim().orEmpty() else "",
                    isSynced = true
                )
            )
        }
        return results
    }

    fun parseMedicationsCsv(csv: String?): List<MedicationEntity> {
        if (csv.isNullOrBlank()) return emptyList()
        val rows = parseCsv(csv)
        if (rows.size <= 1) return emptyList()
        val headers = rows[0]
        if (!hasAnyExpectedHeader(headers, "medid", "medicationname", "ชื่อยา", "dosage", "dose")) {
            return emptyList()
        }
        val medIdIdx = findColIndex(headers, 0, "medid")
        val nameIdx = findColIndex(headers, 1, "medicationname", "drugname", "ชื่อยา", "name")
        val genericIdx = findColIndex(headers, -1, "genericactiveingredient", "generic")
        val dosageIdx = findColIndex(headers, -1, "dosage", "dose", "ขนาด")
        val routeIdx = findColIndex(headers, -1, "route")
        val scheduleIdx = findColIndex(headers, -1, "schedule", "frequency", "ความถี่", "เวลา")
        val startIdx = findColIndex(headers, -1, "startdate", "วันที่เริ่ม", "start")
        val endIdx = findColIndex(headers, -1, "enddate", "วันที่สิ้นสุด", "end")
        val ongoingIdx = findColIndex(headers, -1, "isongoing", "ongoing")
        val statusIdx = findColIndex(headers, -1, "status")
        val visitIdx = findColIndex(headers, -1, "linkedvisitid", "visitid")
        val costIdx = findColIndex(headers, -1, "cost", "ราคา")
        val phaseIdx = findColIndex(headers, -1, "phasesetting")
        val indicationIdx = findColIndex(headers, -1, "indicationpurpose", "indication")
        val notesIdx = findColIndex(headers, -1, "notes", "หมายเหตุ")

        val results = mutableListOf<MedicationEntity>()
        for (i in 1 until rows.size) {
            val row = rows[i]
            val baseName = row.getOrNull(nameIdx)?.trim().orEmpty()
            if (baseName.isBlank() || baseName == "-") continue
            val generic = if (genericIdx >= 0) row.getOrNull(genericIdx)?.trim().orEmpty() else ""
            val fullName = if (generic.isNotBlank() && generic != "-" && !baseName.contains(generic, ignoreCase = true)) {
                "$baseName ($generic)"
            } else {
                baseName
            }
            val doseRaw = if (dosageIdx >= 0) row.getOrNull(dosageIdx)?.trim().orEmpty() else ""
            val routeRaw = if (routeIdx >= 0) row.getOrNull(routeIdx)?.trim().orEmpty() else ""
            val fullDosage = listOfNotNull(
                doseRaw.takeIf { it.isNotBlank() && it != "-" },
                routeRaw.takeIf { it.isNotBlank() && it != "-" }
            ).joinToString(" • ")

            val medId = row.getOrNull(medIdIdx)?.trim().orEmpty().ifBlank { "MED-$i" }
            val ongoingRaw = if (ongoingIdx >= 0) row.getOrNull(ongoingIdx)?.trim().orEmpty() else ""
            val statusRaw = if (statusIdx >= 0) row.getOrNull(statusIdx)?.trim().orEmpty() else ""
            val isOngoing = ongoingRaw.equals("TRUE", ignoreCase = true) ||
                ongoingRaw == "1" ||
                (ongoingRaw.isBlank() && statusRaw.equals("Active", ignoreCase = true))

            val combinedNotes = listOfNotNull(
                (if (phaseIdx >= 0) row.getOrNull(phaseIdx)?.trim() else null)?.takeIf { it.isNotBlank() && it != "-" },
                (if (indicationIdx >= 0) row.getOrNull(indicationIdx)?.trim() else null)?.takeIf { it.isNotBlank() && it != "-" },
                (if (notesIdx >= 0) row.getOrNull(notesIdx)?.trim() else null)?.takeIf { it.isNotBlank() && it != "-" }
            ).joinToString(" • ")

            results.add(
                MedicationEntity(
                    medId = medId,
                    name = fullName,
                    dosage = fullDosage,
                    schedule = if (scheduleIdx >= 0) row.getOrNull(scheduleIdx)?.trim().orEmpty() else "",
                    startDate = if (startIdx >= 0) normalizeToIsoDate(row.getOrNull(startIdx).orEmpty()) else "",
                    endDate = if (endIdx >= 0) normalizeToIsoDate(row.getOrNull(endIdx).orEmpty()) else "",
                    isOngoing = isOngoing,
                    linkedVisitId = if (visitIdx >= 0) row.getOrNull(visitIdx)?.trim().orEmpty() else "",
                    cost = HubOutboxGenerator.roundMoney(
                        (if (costIdx >= 0) row.getOrNull(costIdx) else null)?.replace(",", "")?.toDoubleOrNull() ?: 0.0
                    ),
                    notes = combinedNotes,
                    isSynced = true
                )
            )
        }
        return results
    }

    fun parseVaccinesCsv(csv: String?): List<VaccineEntity> {
        if (csv.isNullOrBlank()) return emptyList()
        val rows = parseCsv(csv)
        if (rows.size <= 1) return emptyList()
        val headers = rows[0]
        if (!hasAnyExpectedHeader(headers, "vaccineid", "vaxid", "vaccinename", "วัคซีน", "dateadministered", "nextboosterdate")) {
            return emptyList()
        }
        val vaxIdIdx = findColIndex(headers, 0, "vaccineid", "vaxid")
        val nameIdx = findColIndex(headers, 1, "vaccinename", "วัคซีน", "name")
        val doseIdx = findColIndex(headers, 2, "dosenumber", "dose")
        val dateIdx = findColIndex(headers, 3, "dateadministered", "date")
        val hospIdx = findColIndex(headers, -1, "hospitalname", "hospital", "โรงพยาบาล")
        val boosterIdx = findColIndex(headers, -1, "nextboosterdate", "booster")
        val lotIdx = findColIndex(headers, -1, "lotnumber", "lot")
        val costIdx = findColIndex(headers, -1, "cost", "ราคา")
        val extIdx = findColIndex(headers, -1, "externalrefid")

        val results = mutableListOf<VaccineEntity>()
        for (i in 1 until rows.size) {
            val row = rows[i]
            val name = row.getOrNull(nameIdx)?.trim().orEmpty()
            val dateAdmin = normalizeToIsoDate(row.getOrNull(dateIdx).orEmpty())
            if (name.isBlank() || dateAdmin.isBlank()) continue
            val vaccineId = row.getOrNull(vaxIdIdx)?.trim().orEmpty().ifBlank { "VAX-$i" }
            results.add(
                VaccineEntity(
                    vaccineId = vaccineId,
                    name = name,
                    doseNumber = (row.getOrNull(doseIdx)?.toIntOrNull() ?: 1).coerceAtLeast(1),
                    dateAdministered = dateAdmin,
                    hospital = if (hospIdx >= 0) row.getOrNull(hospIdx)?.trim().orEmpty() else "",
                    nextBoosterDate = if (boosterIdx >= 0) normalizeToIsoDate(row.getOrNull(boosterIdx).orEmpty()) else "",
                    lotNumber = if (lotIdx >= 0) row.getOrNull(lotIdx)?.trim().orEmpty() else "",
                    cost = HubOutboxGenerator.roundMoney(
                        (if (costIdx >= 0) row.getOrNull(costIdx) else null)?.replace(",", "")?.toDoubleOrNull() ?: 0.0
                    ),
                    externalRefId = (if (extIdx >= 0) row.getOrNull(extIdx)?.trim().orEmpty() else "").ifBlank { "hh_vax_$vaccineId" },
                    isSynced = true
                )
            )
        }
        return results
    }

    fun parseLabResultsCsv(csv: String?): List<LabResultEntity> {
        if (csv.isNullOrBlank()) return emptyList()
        val rows = parseCsv(csv)
        if (rows.size <= 1) return emptyList()
        val headers = rows[0]
        if (!hasAnyExpectedHeader(headers, "labid", "testname", "metricname", "panelname", "referencerange")) {
            return emptyList()
        }
        val labIdIdx = findColIndex(headers, 0, "labid")
        val dateIdx = findColIndex(headers, 1, "date", "วันที่")
        val facIdx = findColIndex(headers, -1, "hospitalname", "facility", "โรงพยาบาล", "clinic")
        val metricIdx = findColIndex(headers, -1, "testname", "metricname", "metric", "รายการตรวจ")
        val valIdx = findColIndex(headers, -1, "result", "value", "ผลตรวจ", "ผลลัพธ์")
        val unitIdx = findColIndex(headers, -1, "unit", "หน่วย")
        val flagIdx = findColIndex(headers, -1, "flag")
        val statusIdx = findColIndex(headers, -1, "status")
        val rangeIdx = findColIndex(headers, -1, "referencerange")
        val minIdx = findColIndex(headers, -1, "refmin", "min")
        val maxIdx = findColIndex(headers, -1, "refmax", "max")

        if (metricIdx < 0 || valIdx < 0) return emptyList()

        val results = mutableListOf<LabResultEntity>()
        for (i in 1 until rows.size) {
            val row = rows[i]
            val date = normalizeToIsoDate(row.getOrNull(dateIdx).orEmpty())
            val metric = row.getOrNull(metricIdx)?.trim().orEmpty()
            if (date.isBlank() || metric.isBlank() || metric == "-") continue
            val rawValStr = row.getOrNull(valIdx)?.replace(",", "")?.trim().orEmpty()
            val numericVal = rawValStr.toDoubleOrNull()
                ?: Regex("[-+]?\\d+(?:\\.\\d+)?").find(rawValStr)?.value?.toDoubleOrNull()
                ?: 0.0
            val rangeBounds = if (rangeIdx >= 0) parseRefBoundsFromRange(row.getOrNull(rangeIdx).orEmpty()) else (0.0 to 0.0)
            val refMin = (if (minIdx >= 0) row.getOrNull(minIdx) else null)?.replace(",", "")?.toDoubleOrNull()
                ?: rangeBounds.first
            val refMax = (if (maxIdx >= 0) row.getOrNull(maxIdx) else null)?.replace(",", "")?.toDoubleOrNull()
                ?: rangeBounds.second
            val rawStatus = if (statusIdx >= 0) row.getOrNull(statusIdx).orEmpty() else ""
            val rawFlag = if (flagIdx >= 0) row.getOrNull(flagIdx).orEmpty() else ""
            val status = normalizeLabStatus(rawStatus, rawFlag, numericVal, refMin, refMax)

            val rawUnit = (if (unitIdx >= 0) row.getOrNull(unitIdx)?.trim().orEmpty() else "").takeUnless { it == "-" }.orEmpty()
            val displayUnit = if (rawValStr.isBlank() && rawUnit.equals("Imaging", ignoreCase = true) && rawStatus.isNotBlank()) {
                "Imaging • ${rawStatus.trim()}"
            } else {
                rawUnit
            }

            results.add(
                LabResultEntity(
                    labId = row.getOrNull(labIdIdx)?.trim().orEmpty().ifBlank { "LAB-$i" },
                    date = date,
                    facility = if (facIdx >= 0) row.getOrNull(facIdx)?.trim().orEmpty() else "",
                    metricName = metric,
                    value = numericVal,
                    unit = displayUnit,
                    refMin = refMin,
                    refMax = refMax,
                    status = status,
                    isSynced = true
                )
            )
        }
        return results
    }

    fun parseIceProfileCsv(csv: String?): IceProfileEntity? {
        if (csv.isNullOrBlank()) return null
        val rows = parseCsv(csv)
        if (rows.size <= 1) return null
        val headers = rows[0]
        // Critical guard: Google gviz returns 📊 DASHBOARD when 🆘 ICE_PROFILE tab doesn't exist!
        if (!hasAnyExpectedHeader(headers, "bloodtype", "กรุ๊ปเลือด", "drugallergies", "emergencycontact", "insurancepolicyno")) {
            return null
        }
        val row = rows[1]
        if (row.all { it.isBlank() }) return null
        return IceProfileEntity(
            id = 1,
            bloodType = row.getOrNull(0)?.trim().orEmpty().ifBlank { "O+" },
            drugAllergies = row.getOrNull(1)?.trim().orEmpty().ifBlank { "ไม่มีประวัติแพ้ยา (None known)" },
            foodAllergies = row.getOrNull(2)?.trim().orEmpty().ifBlank { "ไม่มี (None)" },
            chronicConditions = row.getOrNull(3)?.trim().orEmpty().ifBlank { "ไม่มีโรคประจำตัว (None)" },
            emergencyContactName = row.getOrNull(4)?.trim().orEmpty(),
            emergencyContactPhone = row.getOrNull(5)?.trim().orEmpty(),
            insurancePolicyNo = row.getOrNull(6)?.trim().orEmpty(),
            insuranceHotline = row.getOrNull(7)?.trim().orEmpty(),
            socialSecurityHospital = row.getOrNull(8)?.trim().orEmpty()
        )
    }
}
