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
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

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
    val iceProfile: IceProfileEntity? = null
)

class GoogleAppsScriptService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    companion object {
        private const val TAG = "GASService"

        /**
         * Extracts Google Spreadsheet ID from either a full URL or a raw ID string.
         * Example: https://docs.google.com/spreadsheets/d/YOUR_GOOGLE_SPREADSHEET_ID/edit -> YOUR_GOOGLE_SPREADSHEET_ID
         */
        fun extractSpreadsheetId(input: String): String {
            val trimmed = input.trim()
            if (trimmed.isBlank()) return HealthConstants.DEFAULT_SPREADSHEET_ID
            val pattern = Pattern.compile("/spreadsheets/d/([a-zA-Z0-9-_]+)")
            val matcher = pattern.matcher(trimmed)
            return if (matcher.find()) {
                matcher.group(1) ?: HealthConstants.DEFAULT_SPREADSHEET_ID
            } else if (!trimmed.contains("/") && trimmed.length > 20) {
                trimmed
            } else {
                HealthConstants.DEFAULT_SPREADSHEET_ID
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

            // 5. Fetch Gym Checklist
            val gymCsv = fetchSheetCsv(resolvedId, "💪 GYM_CHECKLIST")
            val gymExercises = parseGymChecklistCsv(gymCsv)

            // 6. Fetch Dashboard & synthesize Daily Logs
            val dashboardCsv = fetchSheetCsv(resolvedId, "📊 DASHBOARD")
            val dailyLogs = synthesizeDailyLogs(dashboardCsv, nutritionEntries, workouts, bodyComps, sleeps)

            // 7-11. Fetch Medical & Records tabs (optional in older sheets)
            val medicalVisits = parseMedicalVisitsCsv(fetchSheetCsv(resolvedId, "🏥 MEDICAL_VISITS"))
            val medications = parseMedicationsCsv(fetchSheetCsv(resolvedId, "💊 MEDICATIONS"))
            val vaccines = parseVaccinesCsv(fetchSheetCsv(resolvedId, "💉 VACCINES"))
            val labResults = parseLabResultsCsv(fetchSheetCsv(resolvedId, "🧪 LAB_RESULTS"))
            val iceProfile = parseIceProfileCsv(fetchSheetCsv(resolvedId, "🆘 ICE_PROFILE"))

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
                    iceProfile = iceProfile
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

    private fun findColIndex(headers: List<String>, fallback: Int, vararg keywords: String): Int {
        val found = headers.indexOfFirst { h ->
            val lower = h.lowercase()
            keywords.any { kw -> lower.contains(kw.lowercase()) }
        }
        return if (found >= 0) found else fallback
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
        val fatPctIdx = findColIndex(headers, 3, "% ไขมัน", "ไขมัน (%)", "body fat", "fat %")
        val smmIdx = findColIndex(headers, 5, "กล้ามเนื้อโครงร่าง", "smm", "skeletal")
        val visceralIdx = findColIndex(headers, 7, "ไขมันช่องท้อง", "visceral")
        val waterIdx = findColIndex(headers, 11, "น้ำในร่างกาย", "water")
        val aptIdx = findColIndex(headers, 24, "pelvic", "apt", "เชิงกราน")

        val results = mutableListOf<BodyCompEntity>()
        for (i in 1 until rows.size) {
            val row = rows[i]
            if (row.size < 4) continue
            val rawDate = row.getOrNull(0) ?: continue
            val isoDate = normalizeToIsoDate(rawDate)
            if (isoDate.isBlank()) continue

            val source = row.getOrNull(1)?.ifBlank { "Scale" } ?: "Scale"
            val weight = row.getOrNull(weightIdx)?.replace(",", "")?.toDoubleOrNull() ?: continue
            val fatPct = row.getOrNull(fatPctIdx)?.replace(",", "")?.toDoubleOrNull() ?: 20.0
            val smm = row.getOrNull(smmIdx)?.replace(",", "")?.toDoubleOrNull() ?: 30.0
            val water = row.getOrNull(waterIdx)?.replace(",", "")?.toDoubleOrNull() ?: 55.0
            val apt = row.getOrNull(aptIdx)?.replace(",", "")?.toDoubleOrNull() ?: 11.7
            val visceral = row.getOrNull(visceralIdx)?.replace(",", "")?.toDoubleOrNull()?.toInt() ?: 5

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

    /**
     * Parses 😴 SLEEP CSV rows into SleepEntity objects using dynamic header lookup.
     */
    private fun parseSleepCsv(csv: String?): List<SleepEntity> {
        if (csv.isNullOrBlank()) return emptyList()
        val rows = parseCsv(csv)
        if (rows.size <= 1) return emptyList()

        val headers = rows[0]
        val totalSleepIdx = findColIndex(headers, 3, "เวลานอนรวม", "total sleep", "duration")
        val scoreIdx = findColIndex(headers, 4, "คะแนน", "score")
        val deepIdx = findColIndex(headers, 5, "หลับลึก", "deep")
        val hrIdx = findColIndex(headers, 11, "หัวใจ", "avg hr", "heart")
        val hrvIdx = findColIndex(headers, 12, "hrv")

        val results = mutableListOf<SleepEntity>()
        for (i in 1 until rows.size) {
            val row = rows[i]
            if (row.size < 4) continue
            val rawDate = row.getOrNull(0) ?: continue
            val isoDate = normalizeToIsoDate(rawDate)
            if (isoDate.isBlank()) continue

            val totalSleepStr = row.getOrNull(totalSleepIdx) ?: "7h 0m"
            val durationHours = parseSleepHours(totalSleepStr)
            val score = row.getOrNull(scoreIdx)?.replace(",", "")?.toDoubleOrNull()?.toInt() ?: 80
            val deepStr = row.getOrNull(deepIdx) ?: ""
            val deepPct = Regex("(\\d+)\\s*%").find(deepStr)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 25
            val avgHr = row.getOrNull(hrIdx)?.replace(",", "")?.toDoubleOrNull()?.toInt() ?: 58
            val avgHrv = row.getOrNull(hrvIdx)?.replace(",", "")?.toDoubleOrNull()?.toInt() ?: 85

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

    /**
     * Parses 💪 GYM_CHECKLIST CSV rows into MicrocycleWorkoutEntity objects.
     */
    private fun parseGymChecklistCsv(csv: String?): List<MicrocycleWorkoutEntity> {
        if (csv.isNullOrBlank()) return emptyList()
        val rows = parseCsv(csv)
        if (rows.size <= 1) return emptyList()

        val dayCodeMap = mapOf(
            "วันอาทิตย์" to "P-01",
            "วันจันทร์" to "P-02",
            "วันอังคาร" to "P-03",
            "วันพุธ" to "P-04",
            "วันพฤหัสบดี" to "P-05",
            "วันศุกร์" to "P-06",
            "วันเสาร์" to "P-07"
        )

        data class DatedGymRow(val isoDate: String, val entity: MicrocycleWorkoutEntity)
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
            val richNotes = listOfNotNull(
                targetMuscle.takeIf { it.isNotBlank() },
                actualWeights.takeIf { it.isNotBlank() && it != "-" }?.let { "Sets: $it" },
                cues.takeIf { it.isNotBlank() && it != "-" }
            ).joinToString(" • ")

            val sets = extractSetsCount(setsReps)

            rawRows.add(
                DatedGymRow(
                    isoDate = isoDate,
                    entity = MicrocycleWorkoutEntity(
                        dayCode = dayCode,
                        dayName = if (isoDate.isNotBlank()) "$dayOfWeek ($rawDate)" else dayOfWeek.ifBlank { "วันซ้อม" },
                        sessionTitle = if (isoDate.isNotBlank()) "$dayOfWeek • ล่าสุด $rawDate" else targetMuscle,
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
        rawRows.groupBy { it.entity.dayCode }.forEach { (_, dayItems) ->
            val latestIso = dayItems.maxOfOrNull { it.isoDate } ?: ""
            val latestSession = if (latestIso.isNotBlank()) {
                dayItems.filter { it.isoDate == latestIso }
            } else {
                dayItems
            }
            results.addAll(latestSession.map { it.entity })
        }
        return results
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

        val latestBodyComp = bodyComps.maxByOrNull { it.date }
        val latestSleep = sleeps.maxByOrNull { it.date }

        for (date in allDates) {
            val existing = dateMap[date]
            val dayMeals = nutritionEntries.filter { it.date == date }
            val dayWorkouts = workouts.filter { it.date == date }
            val dayBodyComp = bodyComps.filter { it.date == date }.lastOrNull() ?: latestBodyComp
            val daySleep = sleeps.filter { it.date == date }.lastOrNull() ?: latestSleep

            val intake = if (dayMeals.isNotEmpty()) dayMeals.sumOf { it.calories } else existing?.intakeKcal ?: 0
            val pro = if (dayMeals.isNotEmpty()) dayMeals.sumOf { it.proteinG }.toInt() else existing?.proteinG ?: 0
            val carb = if (dayMeals.isNotEmpty()) dayMeals.sumOf { it.carbsG }.toInt() else existing?.carbsG ?: 0
            val fat = if (dayMeals.isNotEmpty()) dayMeals.sumOf { it.fatG }.toInt() else existing?.fatG ?: 0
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
                weightKg = dayBodyComp?.weightKg ?: 74.45,
                weightSource = dayBodyComp?.sourceDevice ?: "Huawei Scale 3 BLE",
                smmKg = dayBodyComp?.smmKg ?: 30.8,
                bodyFatPct = dayBodyComp?.bodyFatPct ?: 23.6,
                aptCm = dayBodyComp?.aptCm ?: 11.7,
                sleepHrvMs = daySleep?.avgHrvMs ?: 85,
                sleepScore = daySleep?.sleepScore ?: 84,
                isSynced = true
            )
        }

        return dateMap.values.sortedByDescending { it.date }
    }

    // Helper parsing utilities
    private fun parseDurationToMinutes(durationStr: String): Int {
        val parts = durationStr.split(":")
        return when (parts.size) {
            3 -> (parts[0].toIntOrNull() ?: 0) * 60 + (parts[1].toIntOrNull() ?: 0)
            2 -> (parts[0].toIntOrNull() ?: 0)
            else -> 30
        }
    }

    private fun parseSleepHours(str: String): Double {
        val hMatcher = Pattern.compile("(\\d+)\\s*h").matcher(str)
        val mMatcher = Pattern.compile("(\\d+)\\s*m").matcher(str)
        val h = if (hMatcher.find()) hMatcher.group(1)?.toDoubleOrNull() ?: 7.0 else 7.0
        val m = if (mMatcher.find()) mMatcher.group(1)?.toDoubleOrNull() ?: 0.0 else 0.0
        return h + (m / 60.0)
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
     * Sends payload to deployed Google Apps Script Web App.
     */
    suspend fun syncPayloadToGas(webhookUrl: String, payload: JSONObject): Boolean = withContext(Dispatchers.IO) {
        if (webhookUrl.isBlank()) return@withContext false
        try {
            val body = payload.toString().toRequestBody("application/json".toMediaType())
            val request = Request.Builder()
                .url(webhookUrl)
                .post(body)
                .build()
            client.newCall(request).execute().use { response ->
                response.isSuccessful || response.code in 200..399
            }
        } catch (e: Exception) {
            Log.w(TAG, "Offline or webhook unreachable, stored locally in Room: ${e.message}")
            false
        }
    }

    /**
     * Conveniently syncs a Meal to the Apps Script endpoint matching its doGet parameters:
     * action=nutrition, date=dd/MM/yyyy, meal=..., menu=..., calories=..., etc.
     */
    suspend fun syncMealToSheet(webhookUrl: String, meal: NutritionEntryEntity): Boolean = withContext(Dispatchers.IO) {
        if (webhookUrl.isBlank()) return@withContext false
        try {
            val displayDate = normalizeToDisplayDate(meal.date)
            val json = JSONObject().apply {
                put("action", "nutrition")
                put("date", displayDate)
                put("meal", meal.mealType)
                put("menu", meal.name)
                put("calories", meal.calories)
                put("protein", meal.proteinG)
                put("carbs", meal.carbsG)
                put("fat", meal.fatG)
                put("sugar", meal.sugarG)
                put("fiber", meal.fiberG)
                put("sodium", meal.sodiumMg)
                put("note", meal.note)
            }
            syncPayloadToGas(webhookUrl, json)
        } catch (e: Exception) {
            Log.w(TAG, "Error syncing meal to GAS: ${e.message}")
            false
        }
    }

    fun parseMedicalVisitsCsv(csv: String?): List<MedicalVisitEntity> {
        if (csv.isNullOrBlank()) return emptyList()
        val rows = parseCsv(csv)
        if (rows.size <= 1) return emptyList()
        val headers = rows[0]
        val visitIdIdx = findColIndex(headers, 0, "visitid", "visit_id")
        val dateIdx = findColIndex(headers, 1, "date", "วันที่")
        val hospitalIdx = findColIndex(headers, 2, "hospital", "clinic", "โรงพยาบาล")
        val doctorIdx = findColIndex(headers, 3, "doctor", "แพทย์")
        val symptomsIdx = findColIndex(headers, 4, "symptoms", "อาการ")
        val diagIdx = findColIndex(headers, 5, "diagnosis", "วินิจฉัย")
        val costIdx = findColIndex(headers, 6, "totalcost", "cost", "ค่าใช้จ่าย")
        val statusIdx = findColIndex(headers, 7, "insuranceclaimstatus", "claimstatus", "status")
        val claimAmtIdx = findColIndex(headers, 8, "claimamount", "เคลม")
        val netIdx = findColIndex(headers, 9, "netoutofpocket", "net")
        val recvDateIdx = findColIndex(headers, 10, "claimreceiveddate", "received")
        val extRefIdx = findColIndex(headers, 11, "externalrefid")
        val claimRefIdx = findColIndex(headers, 12, "claimrefid")
        val urlIdx = findColIndex(headers, 13, "attachmentdriveurl", "url")
        val notesIdx = findColIndex(headers, 14, "notes", "หมายเหตุ")
        val followUpIdx = findColIndex(headers, 15, "followupdate", "followup")

        val results = mutableListOf<MedicalVisitEntity>()
        for (i in 1 until rows.size) {
            val row = rows[i]
            val isoDate = normalizeToIsoDate(row.getOrNull(dateIdx).orEmpty())
            if (isoDate.isBlank()) continue
            val hospital = row.getOrNull(hospitalIdx)?.trim().orEmpty()
            val diag = row.getOrNull(diagIdx)?.trim().orEmpty()
            val symptoms = row.getOrNull(symptomsIdx)?.trim().orEmpty()
            if (hospital.isBlank() && diag.isBlank() && symptoms.isBlank()) continue

            val visitId = row.getOrNull(visitIdIdx)?.trim().orEmpty().ifBlank { "MV-$i" }
            val totalCost = HubOutboxGenerator.roundMoney(row.getOrNull(costIdx)?.replace(",", "")?.toDoubleOrNull() ?: 0.0)
            val claimStatus = row.getOrNull(statusIdx)?.trim()?.lowercase().orEmpty().ifBlank { "none" }
            val claimAmount = HubOutboxGenerator.roundMoney(row.getOrNull(claimAmtIdx)?.replace(",", "")?.toDoubleOrNull() ?: 0.0)
            val parsedNet = row.getOrNull(netIdx)?.replace(",", "")?.toDoubleOrNull()
            val netOutOfPocket = parsedNet?.let { HubOutboxGenerator.roundMoney(it) }
                ?: HubOutboxGenerator.computeNetOutOfPocket(totalCost, claimStatus, claimAmount)

            results.add(
                MedicalVisitEntity(
                    visitId = visitId,
                    date = isoDate,
                    hospital = hospital,
                    doctor = row.getOrNull(doctorIdx)?.trim().orEmpty(),
                    symptoms = symptoms,
                    diagnosis = diag,
                    totalCost = totalCost,
                    insuranceClaimStatus = claimStatus,
                    claimAmount = claimAmount,
                    netOutOfPocket = netOutOfPocket,
                    claimReceivedDate = normalizeToIsoDate(row.getOrNull(recvDateIdx).orEmpty()),
                    externalRefId = row.getOrNull(extRefIdx)?.trim().orEmpty().ifBlank { "hh_visit_$visitId" },
                    claimRefId = row.getOrNull(claimRefIdx)?.trim().orEmpty().ifBlank { "hh_claim_$visitId" },
                    attachmentDriveUrl = row.getOrNull(urlIdx)?.trim().orEmpty(),
                    followUpDate = normalizeToIsoDate(row.getOrNull(followUpIdx).orEmpty()),
                    notes = row.getOrNull(notesIdx)?.trim().orEmpty(),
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
        val medIdIdx = findColIndex(headers, 0, "medid", "med_id")
        val nameIdx = findColIndex(headers, 1, "name", "ชื่อยา")
        val dosageIdx = findColIndex(headers, 2, "dosage", "ขนาด")
        val scheduleIdx = findColIndex(headers, 3, "schedule", "เวลา")
        val startIdx = findColIndex(headers, 4, "startdate", "start")
        val endIdx = findColIndex(headers, 5, "enddate", "end")
        val ongoingIdx = findColIndex(headers, 6, "isongoing", "ongoing")
        val visitIdx = findColIndex(headers, 7, "linkedvisitid", "visitid")
        val costIdx = findColIndex(headers, 8, "cost", "ราคา")
        val notesIdx = findColIndex(headers, 9, "notes", "หมายเหตุ")

        val results = mutableListOf<MedicationEntity>()
        for (i in 1 until rows.size) {
            val row = rows[i]
            val name = row.getOrNull(nameIdx)?.trim().orEmpty()
            if (name.isBlank()) continue
            val medId = row.getOrNull(medIdIdx)?.trim().orEmpty().ifBlank { "MED-$i" }
            val ongoingRaw = row.getOrNull(ongoingIdx)?.trim().orEmpty()
            results.add(
                MedicationEntity(
                    medId = medId,
                    name = name,
                    dosage = row.getOrNull(dosageIdx)?.trim().orEmpty(),
                    schedule = row.getOrNull(scheduleIdx)?.trim().orEmpty(),
                    startDate = normalizeToIsoDate(row.getOrNull(startIdx).orEmpty()),
                    endDate = normalizeToIsoDate(row.getOrNull(endIdx).orEmpty()),
                    isOngoing = ongoingRaw.equals("TRUE", ignoreCase = true) || ongoingRaw == "1",
                    linkedVisitId = row.getOrNull(visitIdx)?.trim().orEmpty(),
                    cost = HubOutboxGenerator.roundMoney(row.getOrNull(costIdx)?.replace(",", "")?.toDoubleOrNull() ?: 0.0),
                    notes = row.getOrNull(notesIdx)?.trim().orEmpty(),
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
        val vaxIdIdx = findColIndex(headers, 0, "vaccineid", "vax_id")
        val nameIdx = findColIndex(headers, 1, "name", "วัคซีน")
        val doseIdx = findColIndex(headers, 2, "dosenumber", "dose")
        val dateIdx = findColIndex(headers, 3, "dateadministered", "date")
        val hospIdx = findColIndex(headers, 4, "hospital", "โรงพยาบาล")
        val boosterIdx = findColIndex(headers, 5, "nextboosterdate", "booster")
        val lotIdx = findColIndex(headers, 6, "lotnumber", "lot")
        val costIdx = findColIndex(headers, 7, "cost", "ราคา")
        val extIdx = findColIndex(headers, 8, "externalrefid")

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
                    hospital = row.getOrNull(hospIdx)?.trim().orEmpty(),
                    nextBoosterDate = normalizeToIsoDate(row.getOrNull(boosterIdx).orEmpty()),
                    lotNumber = row.getOrNull(lotIdx)?.trim().orEmpty(),
                    cost = HubOutboxGenerator.roundMoney(row.getOrNull(costIdx)?.replace(",", "")?.toDoubleOrNull() ?: 0.0),
                    externalRefId = row.getOrNull(extIdx)?.trim().orEmpty().ifBlank { "hh_vax_$vaccineId" },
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
        val labIdIdx = findColIndex(headers, 0, "labid", "lab_id")
        val dateIdx = findColIndex(headers, 1, "date", "วันที่")
        val facIdx = findColIndex(headers, 2, "facility", "lab", "โรงพยาบาล")
        val metricIdx = findColIndex(headers, 3, "metricname", "metric")
        val valIdx = findColIndex(headers, 4, "value", "ผล")
        val unitIdx = findColIndex(headers, 5, "unit", "หน่วย")
        val minIdx = findColIndex(headers, 6, "refmin", "min")
        val maxIdx = findColIndex(headers, 7, "refmax", "max")
        val statusIdx = findColIndex(headers, 8, "status")

        val results = mutableListOf<LabResultEntity>()
        for (i in 1 until rows.size) {
            val row = rows[i]
            val date = normalizeToIsoDate(row.getOrNull(dateIdx).orEmpty())
            val metric = row.getOrNull(metricIdx)?.trim().orEmpty()
            if (date.isBlank() || metric.isBlank()) continue
            val value = row.getOrNull(valIdx)?.replace(",", "")?.toDoubleOrNull() ?: 0.0
            val refMin = row.getOrNull(minIdx)?.replace(",", "")?.toDoubleOrNull() ?: 0.0
            val refMax = row.getOrNull(maxIdx)?.replace(",", "")?.toDoubleOrNull() ?: 0.0
            val status = row.getOrNull(statusIdx)?.trim()?.lowercase().orEmpty().ifBlank {
                if (refMax > refMin && (value < refMin || value > refMax)) "abnormal" else "normal"
            }
            results.add(
                LabResultEntity(
                    labId = row.getOrNull(labIdIdx)?.trim().orEmpty().ifBlank { "LAB-$i" },
                    date = date,
                    facility = row.getOrNull(facIdx)?.trim().orEmpty(),
                    metricName = metric,
                    value = value,
                    unit = row.getOrNull(unitIdx)?.trim().orEmpty(),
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
