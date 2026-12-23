package com.example.data.remote

import com.example.data.health.ActivityFileFormat
import com.example.data.health.DriveActivityFile
import com.example.data.health.DriveActivityPage
import kotlinx.coroutines.Dispatchers
import com.example.data.health.HealthConnectNutritionMapper
import com.example.domain.curve.DriveCompanionCsvFile
import com.example.domain.curve.HealthSyncCompanionMetrics
import com.example.util.DateNormalizer
import kotlin.math.roundToInt
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.TimeUnit

data class HealthHubDriveAppConfig(
    val schemaVersion: Int = 1,
    val spreadsheetId: String = "",
    val gasUrl: String = "",
    val activeYear: Int = 2026,
    val updatedAt: String = "",
    val updatedBy: String = "android",
    val geminiApiKey: String = "",
    val geminiModel: String = "",
    val googleClientId: String = "",
    val githubReadToken: String = "",
    val stravaClientId: String = "",
    val stravaClientSecret: String = "",
    val stravaRefreshToken: String = "",
    val stravaAthleteName: String = "",
)

data class SheetsCsvPullResult(
    val existingTitles: Set<String>,
    val csvByTab: Map<String, String>,
)

enum class SheetRowDeleteResult {
    DELETED,
    NOT_FOUND,
    FAILED,
}

class GoogleAuthExpiredException(message: String) : IllegalStateException(message)

/**
 * Direct Google Drive (appDataFolder + Drive search) & Google Sheets API v4 client for HealthHub.
 * Allows seamless cross-device restore after Sign in with Gmail without requiring an Apps Script URL
 * or public sheet sharing.
 */
object HealthHubGoogleDriveClient {

    const val CONFIG_FILE_NAME = "healthhub-config.json"
    const val DRIVE_FOLDER_NAME = "HealthHub"

    val THIRTEEN_TAB_ORDER = listOf(
        "📊 DASHBOARD",
        "🥗 NUTRITION",
        "🏃 WORKOUT",
        "⚖️ BODYCOMP",
        "😴 SLEEP",
        "💪 GYM_CHECKLIST",
        "📅 WEEKLY_PLAN",
        "🏥 MEDICAL_VISITS",
        "💊 MEDICATIONS",
        "💉 VACCINES",
        "🧪 LAB_RESULTS",
        "🆘 ICE_PROFILE",
        "🔗 HUB_OUTBOX",
        "📅 UPCOMING_OBLIGATIONS",
    )

    val DEFAULT_HEADERS_BY_TAB: Map<String, List<String>> = mapOf(
        "📊 DASHBOARD" to listOf("Tag", "Date", "Intake (kcal)", "Macros", "Sugar & Sodium", "Workout"),
        "🥗 NUTRITION" to listOf("Date", "Meal", "Menu", "Calories", "Protein", "Carbs", "Fat", "Sugar", "Fiber", "Sodium", "หมายเหตุ"),
        "🏃 WORKOUT" to listOf(
            "Date", "Type", "Distance (km)", "Duration", "Calories", "Pace", "Elevation Gain",
            "Steps", "Avg HR", "Max HR", "Training Effect", "Recovery", "Avg Cadence",
            "Max Cadence", "Stride", "Vertical Oscillation", "Ground Contact", "Elevation Loss",
            "Running Power", "Notes"
        ),
        "⚖️ BODYCOMP" to listOf(
            "Date", "Source", "Weight (kg)", "Body Fat (%)", "Body Fat (kg)", "Skeletal Muscle (kg)",
            "Lean Mass", "Visceral Fat Level", "Col8", "Col9", "Col10", "Body Water (%)",
            "Col12", "Col13", "Col14", "Col15", "Col16", "Col17", "Col18", "Col19", "Col20",
            "Col21", "Col22", "Col23", "Anterior Pelvic Tilt (cm)", "Col25", "Col26", "Col27",
            "Col28", "Col29", "Col30", "Col31", "Col32", "Col33", "Col34", "Col35", "Col36", "Notes"
        ),
        "😴 SLEEP" to listOf(
            "Date", "Bedtime", "WakeUp", "Total Sleep", "Sleep Score", "Deep Sleep",
            "Light Sleep", "REM Sleep", "Awake", "Continuity", "Breathing",
            "Avg Sleep HR", "HRV", "SpO2", "Respiratory", "Notes"
        ),
        "💪 GYM_CHECKLIST" to listOf(
            "LogId", "Date", "DayOfWeek", "Done", "Exercise", "TargetMuscle",
            "SetsReps", "TopWeight", "ActualWeights", "Cues"
        ),
        "📅 WEEKLY_PLAN" to listOf(
            "Plan_ID", "Day_of_Week", "Focus_Program", "Target_Duration_Dist", "Notes_Protocol"
        ),
        "🏥 MEDICAL_VISITS" to listOf(
            "visitId", "date", "hospital", "doctor", "symptoms", "diagnosis", "totalCost",
            "insuranceClaimStatus", "claimAmount", "netOutOfPocket", "claimReceivedDate",
            "externalRefId", "claimRefId", "attachmentDriveUrl", "notes", "followUpDate"
        ),
        "💊 MEDICATIONS" to listOf(
            "medId", "name", "dosage", "schedule", "startDate", "endDate",
            "isOngoing", "linkedVisitId", "cost", "notes"
        ),
        "💉 VACCINES" to listOf(
            "vaccineId", "name", "doseNumber", "dateAdministered", "hospital",
            "nextBoosterDate", "lotNumber", "cost", "externalRefId"
        ),
        "🧪 LAB_RESULTS" to listOf(
            "labId", "date", "facility", "metricName", "value", "unit", "refMin", "refMax", "status"
        ),
        "🆘 ICE_PROFILE" to listOf(
            "bloodType", "drugAllergies", "foodAllergies", "chronicConditions",
            "emergencyContactName", "emergencyContactPhone", "insurancePolicyNo",
            "insuranceHotline", "socialSecurityHospital"
        ),
        "🔗 HUB_OUTBOX" to listOf("eventId", "sourceApp", "sourceYear", "category", "date", "amount", "title", "externalRefId"),
        "📅 UPCOMING_OBLIGATIONS" to listOf("obligationId", "category", "title", "dueDate", "status"),
    )

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(35, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    internal fun serializeDriveConfigJson(config: HealthHubDriveAppConfig): String =
        JSONObject().apply {
            put("schemaVersion", config.schemaVersion)
            put("spreadsheetId", config.spreadsheetId)
            put("gasUrl", config.gasUrl)
            put("activeYear", config.activeYear)
            put("updatedAt", config.updatedAt)
            put("updatedBy", config.updatedBy)
            if (config.geminiApiKey.isNotBlank()) put("geminiApiKey", config.geminiApiKey.trim())
            if (config.geminiModel.isNotBlank()) put("geminiModel", config.geminiModel.trim())
            if (config.googleClientId.isNotBlank()) put("googleClientId", config.googleClientId.trim())
            if (config.githubReadToken.isNotBlank()) put("githubReadToken", config.githubReadToken.trim())
            if (config.stravaClientId.isNotBlank()) put("stravaClientId", config.stravaClientId.trim())
            if (config.stravaClientSecret.isNotBlank()) put("stravaClientSecret", config.stravaClientSecret.trim())
            if (config.stravaRefreshToken.isNotBlank()) put("stravaRefreshToken", config.stravaRefreshToken.trim())
            if (config.stravaAthleteName.isNotBlank()) put("stravaAthleteName", config.stravaAthleteName.trim())
        }.toString(2)

    internal fun parseDriveConfigJson(rawJson: String): HealthHubDriveAppConfig? {
        val trimmed = rawJson.trim()
        if (trimmed.isBlank()) return null
        return runCatching {
            val obj = JSONObject(trimmed)
            HealthHubDriveAppConfig(
                schemaVersion = obj.optInt("schemaVersion", 1),
                spreadsheetId = obj.optString("spreadsheetId", "").trim(),
                gasUrl = obj.optString("gasUrl", "").trim(),
                activeYear = obj.optInt("activeYear", 2026),
                updatedAt = obj.optString("updatedAt", "").trim(),
                updatedBy = obj.optString("updatedBy", "").trim(),
                geminiApiKey = obj.optString("geminiApiKey", "").trim(),
                geminiModel = obj.optString("geminiModel", "").trim(),
                googleClientId = obj.optString("googleClientId", "").trim(),
                githubReadToken = obj.optString("githubReadToken", "").trim(),
                stravaClientId = obj.optString("stravaClientId", "").trim(),
                stravaClientSecret = obj.optString("stravaClientSecret", "").trim(),
                stravaRefreshToken = obj.optString("stravaRefreshToken", "").trim(),
                stravaAthleteName = obj.optString("stravaAthleteName", "").trim(),
            )
        }.getOrNull()
    }

    internal fun buildWorkbookSearchQuery(year: Int): String =
        "name = '${year}_HealthHub' and mimeType = 'application/vnd.google-apps.spreadsheet' and trashed = false"

    internal fun parseBatchGetResponse(rawJson: String): Map<String, List<List<String>>> {
        val out = LinkedHashMap<String, List<List<String>>>()
        val obj = runCatching { JSONObject(rawJson) }.getOrNull() ?: return out
        val valueRanges = obj.optJSONArray("valueRanges") ?: return out
        for (i in 0 until valueRanges.length()) {
            val vr = valueRanges.optJSONObject(i) ?: continue
            val rawRange = vr.optString("range", "")
            val titlePart = rawRange.substringBefore('!').trim().let { rawTitle ->
                if (rawTitle.startsWith("'") && rawTitle.endsWith("'") && rawTitle.length >= 2) {
                    rawTitle.substring(1, rawTitle.length - 1).replace("''", "'")
                } else {
                    rawTitle
                }
            }
            if (titlePart.isBlank()) continue
            val valuesArr = vr.optJSONArray("values")
            if (valuesArr == null) {
                out[titlePart] = emptyList()
                continue
            }
            val rows = ArrayList<List<String>>(valuesArr.length())
            for (r in 0 until valuesArr.length()) {
                val rowArr = valuesArr.optJSONArray(r) ?: continue
                val row = ArrayList<String>(rowArr.length())
                for (c in 0 until rowArr.length()) {
                    val cell = rowArr.opt(c)
                    row.add(if (cell == null || cell == JSONObject.NULL) "" else cell.toString())
                }
                rows.add(row)
            }
            out[titlePart] = rows
        }
        return out
    }

    internal fun escapeCsvCell(value: String): String {
        val needsQuote = value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')
        return if (needsQuote) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }

    internal fun rowsToRfc4180Csv(rows: List<List<String>>): String {
        if (rows.isEmpty()) return ""
        return rows.joinToString("\n") { row ->
            row.joinToString(",") { cell -> escapeCsvCell(cell) }
        }
    }

    private fun checkAuthOrThrow(code: Int, contextLabel: String) {
        if (code == 401) {
            throw GoogleAuthExpiredException("สิทธิ์เข้าถึง Google หมดอายุ ($contextLabel) กรุณาเข้าสู่ระบบ Gmail ใหม่อีกครั้ง")
        }
    }

    suspend fun readAppDataConfig(accessToken: String): Pair<String, HealthHubDriveAppConfig>? =
        withContext(Dispatchers.IO) {
            val q = URLEncoder.encode("name = '$CONFIG_FILE_NAME' and trashed = false", "UTF-8")
            val listUrl = "https://www.googleapis.com/drive/v3/files?spaces=appDataFolder&q=$q&orderBy=modifiedTime%20desc&pageSize=1&fields=files(id,name,modifiedTime)"
            val listReq = Request.Builder()
                .url(listUrl)
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()

            val fileId = httpClient.newCall(listReq).execute().use { res ->
                checkAuthOrThrow(res.code, "appDataFolder list")
                if (!res.isSuccessful) return@withContext null
                val files = JSONObject(res.body?.string().orEmpty()).optJSONArray("files") ?: return@withContext null
                files.optJSONObject(0)?.optString("id", "").orEmpty()
            }
            if (fileId.isBlank()) return@withContext null

            val mediaUrl = "https://www.googleapis.com/drive/v3/files/${URLEncoder.encode(fileId, "UTF-8")}?alt=media"
            val mediaReq = Request.Builder()
                .url(mediaUrl)
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
            httpClient.newCall(mediaReq).execute().use { res ->
                checkAuthOrThrow(res.code, "appDataFolder read")
                if (!res.isSuccessful) return@use null
                val cfg = parseDriveConfigJson(res.body?.string().orEmpty()) ?: return@use null
                fileId to cfg
            }
        }

    suspend fun saveAppDataConfig(
        accessToken: String,
        config: HealthHubDriveAppConfig,
        knownFileId: String? = null
    ): Boolean =
        withContext(Dispatchers.IO) {
            val existingId = knownFileId ?: try {
                readAppDataConfig(accessToken)?.first.orEmpty()
            } catch (e: GoogleAuthExpiredException) {
                throw e
            } catch (_: Exception) {
                ""
            }
            val payloadJson = serializeDriveConfigJson(config)
            if (existingId.isNotBlank()) {
                val url = "https://www.googleapis.com/upload/drive/v3/files/${URLEncoder.encode(existingId, "UTF-8")}?uploadType=media&fields=id"
                val req = Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $accessToken")
                    .patch(payloadJson.toRequestBody(jsonMediaType))
                    .build()
                httpClient.newCall(req).execute().use { res ->
                    checkAuthOrThrow(res.code, "appDataFolder patch")
                    res.isSuccessful
                }
            } else {
                val boundary = "healthhub_${UUID.randomUUID().toString().replace("-", "")}"
                val metadata = JSONObject().apply {
                    put("name", CONFIG_FILE_NAME)
                    put("parents", JSONArray().put("appDataFolder"))
                }.toString()
                val bodyStr = buildString {
                    append("--").append(boundary).append("\r\n")
                    append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
                    append(metadata).append("\r\n")
                    append("--").append(boundary).append("\r\n")
                    append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
                    append(payloadJson).append("\r\n")
                    append("--").append(boundary).append("--\r\n")
                }
                val req = Request.Builder()
                    .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id")
                    .header("Authorization", "Bearer $accessToken")
                    .post(bodyStr.toRequestBody("multipart/related; boundary=$boundary".toMediaType()))
                    .build()
                httpClient.newCall(req).execute().use { res ->
                    checkAuthOrThrow(res.code, "appDataFolder create")
                    res.isSuccessful
                }
            }
        }

    suspend fun findWorkbookSpreadsheetId(accessToken: String, year: Int): String? =
        withContext(Dispatchers.IO) {
            val queries = listOf(
                buildWorkbookSearchQuery(year),
                "name contains '_HealthHub' and mimeType = 'application/vnd.google-apps.spreadsheet' and trashed = false",
            )
            for (qRaw in queries) {
                val q = URLEncoder.encode(qRaw, "UTF-8")
                val url = "https://www.googleapis.com/drive/v3/files?spaces=drive&q=$q&orderBy=modifiedTime%20desc&pageSize=5&fields=files(id,name,modifiedTime)"
                val req = Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $accessToken")
                    .get()
                    .build()
                val foundId = httpClient.newCall(req).execute().use { res ->
                    checkAuthOrThrow(res.code, "Drive search")
                    if (!res.isSuccessful) return@use ""
                    val files = JSONObject(res.body?.string().orEmpty()).optJSONArray("files") ?: return@use ""
                    files.optJSONObject(0)?.optString("id", "").orEmpty()
                }
                if (foundId.isNotBlank()) return@withContext foundId
            }
            null
        }

    private fun findOrCreateHealthHubFolder(accessToken: String): String? {
        val q = URLEncoder.encode(
            "name = '$DRIVE_FOLDER_NAME' and mimeType = 'application/vnd.google-apps.folder' and trashed = false",
            "UTF-8",
        )
        val findReq = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files?spaces=drive&q=$q&pageSize=1&fields=files(id,name)")
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        val existingId = httpClient.newCall(findReq).execute().use { res ->
            if (!res.isSuccessful) return@use ""
            JSONObject(res.body?.string().orEmpty())
                .optJSONArray("files")
                ?.optJSONObject(0)
                ?.optString("id", "")
                .orEmpty()
        }
        if (existingId.isNotBlank()) return existingId

        val meta = JSONObject().apply {
            put("name", DRIVE_FOLDER_NAME)
            put("mimeType", "application/vnd.google-apps.folder")
        }.toString()
        val createReq = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files?fields=id")
            .header("Authorization", "Bearer $accessToken")
            .post(meta.toRequestBody(jsonMediaType))
            .build()
        return httpClient.newCall(createReq).execute().use { res ->
            if (!res.isSuccessful) return@use null
            JSONObject(res.body?.string().orEmpty()).optString("id", "").ifBlank { null }
        }
    }

    suspend fun createWorkbookSpreadsheet(accessToken: String, year: Int): String? =
        withContext(Dispatchers.IO) {
            val sheetsArr = JSONArray().apply {
                THIRTEEN_TAB_ORDER.forEach { tab ->
                    put(JSONObject().put("properties", JSONObject().put("title", tab)))
                }
            }
            val body = JSONObject().apply {
                put("properties", JSONObject().put("title", "${year}_HealthHub"))
                put("sheets", sheetsArr)
            }.toString()
            val req = Request.Builder()
                .url("https://sheets.googleapis.com/v4/spreadsheets?fields=spreadsheetId")
                .header("Authorization", "Bearer $accessToken")
                .post(body.toRequestBody(jsonMediaType))
                .build()
            val spreadsheetId = httpClient.newCall(req).execute().use { res ->
                checkAuthOrThrow(res.code, "Sheets create")
                if (!res.isSuccessful) return@use ""
                JSONObject(res.body?.string().orEmpty()).optString("spreadsheetId", "").trim()
            }
            if (spreadsheetId.isBlank()) return@withContext null

            // Best-effort seed header rows on the newly created workbook
            runCatching {
                val dataArr = JSONArray()
                DEFAULT_HEADERS_BY_TAB.forEach { (tab, headers) ->
                    val rowArr = JSONArray().apply { headers.forEach { put(it) } }
                    dataArr.put(
                        JSONObject().apply {
                            put("range", "'$tab'!A1")
                            put("majorDimension", "ROWS")
                            put("values", JSONArray().put(rowArr))
                        }
                    )
                }
                val headerBody = JSONObject().apply {
                    put("valueInputOption", "RAW")
                    put("data", dataArr)
                }.toString()
                val headerReq = Request.Builder()
                    .url("https://sheets.googleapis.com/v4/spreadsheets/${URLEncoder.encode(spreadsheetId, "UTF-8")}/values:batchUpdate")
                    .header("Authorization", "Bearer $accessToken")
                    .post(headerBody.toRequestBody(jsonMediaType))
                    .build()
                httpClient.newCall(headerReq).execute().close()
            }

            // Best-effort move into /HealthHub folder
            runCatching {
                val folderId = findOrCreateHealthHubFolder(accessToken) ?: return@runCatching
                val metaReq = Request.Builder()
                    .url("https://www.googleapis.com/drive/v3/files/${URLEncoder.encode(spreadsheetId, "UTF-8")}?fields=parents")
                    .header("Authorization", "Bearer $accessToken")
                    .get()
                    .build()
                val prevParents = httpClient.newCall(metaReq).execute().use { res ->
                    if (!res.isSuccessful) return@use ""
                    val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("parents") ?: return@use ""
                    (0 until arr.length()).mapNotNull { arr.optString(it).ifBlank { null } }.joinToString(",")
                }
                val removeParam = if (prevParents.isNotBlank()) "&removeParents=${URLEncoder.encode(prevParents, "UTF-8")}" else ""
                val moveReq = Request.Builder()
                    .url("https://www.googleapis.com/drive/v3/files/${URLEncoder.encode(spreadsheetId, "UTF-8")}?addParents=${URLEncoder.encode(folderId, "UTF-8")}$removeParam&fields=id")
                    .header("Authorization", "Bearer $accessToken")
                    .patch("{}".toRequestBody(jsonMediaType))
                    .build()
                httpClient.newCall(moveReq).execute().close()
            }

            spreadsheetId
        }

    suspend fun pullTabsAsCsvMapViaSheetsApi(
        accessToken: String,
        spreadsheetId: String,
    ): SheetsCsvPullResult? = withContext(Dispatchers.IO) {
        val metaUrl = "https://sheets.googleapis.com/v4/spreadsheets/${URLEncoder.encode(spreadsheetId, "UTF-8")}?fields=spreadsheetId,sheets.properties.title"
        val metaReq = Request.Builder()
            .url(metaUrl)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        val existingTitles = LinkedHashSet<String>()
        val metaOk = httpClient.newCall(metaReq).execute().use { res ->
            checkAuthOrThrow(res.code, "Sheets metadata")
            if (res.code == 404) return@use false
            if (!res.isSuccessful) {
                throw IllegalStateException("Google Sheets API HTTP ${res.code}")
            }
            val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("sheets") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val title = arr.optJSONObject(i)?.optJSONObject("properties")?.optString("title", "")?.trim().orEmpty()
                if (title.isNotBlank()) existingTitles.add(title)
            }
            true
        }
        if (!metaOk) return@withContext null

        val targetTabs = THIRTEEN_TAB_ORDER.filter { it in existingTitles }
        if (targetTabs.isEmpty()) {
            return@withContext SheetsCsvPullResult(existingTitles = existingTitles, csvByTab = emptyMap())
        }

        val rangesQuery = targetTabs.joinToString("&") { tab ->
            "ranges=${URLEncoder.encode("'$tab'", "UTF-8")}"
        }
        val batchUrl = "https://sheets.googleapis.com/v4/spreadsheets/${URLEncoder.encode(spreadsheetId, "UTF-8")}/values:batchGet?$rangesQuery&valueRenderOption=UNFORMATTED_VALUE&dateTimeRenderOption=FORMATTED_STRING"
        val batchReq = Request.Builder()
            .url(batchUrl)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        val rawMap = httpClient.newCall(batchReq).execute().use { res ->
            checkAuthOrThrow(res.code, "Sheets batchGet")
            if (!res.isSuccessful) {
                throw IllegalStateException("Google Sheets batchGet HTTP ${res.code}")
            }
            parseBatchGetResponse(res.body?.string().orEmpty())
        }

        val csvMap = LinkedHashMap<String, String>(rawMap.size)
        rawMap.forEach { (tab, rows) ->
            csvMap[tab] = rowsToRfc4180Csv(rows)
        }
        SheetsCsvPullResult(existingTitles = existingTitles, csvByTab = csvMap)
    }

    suspend fun appendOrUpsertRowsViaSheetsApi(
        accessToken: String,
        spreadsheetId: String,
        tabName: String,
        rows: List<List<Any>>,
    ): Boolean = withContext(Dispatchers.IO) {
        if (rows.isEmpty()) return@withContext true
        val encodedId = URLEncoder.encode(spreadsheetId, "UTF-8")

        // Ensure tab exists and check if header row is needed
        val metaUrl = "https://sheets.googleapis.com/v4/spreadsheets/$encodedId?fields=sheets.properties.title"
        val metaReq = Request.Builder()
            .url(metaUrl)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        val existingTitles = LinkedHashSet<String>()
        httpClient.newCall(metaReq).execute().use { res ->
            checkAuthOrThrow(res.code, "Sheets metadata")
            if (!res.isSuccessful) return@withContext false
            val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("sheets") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val title = arr.optJSONObject(i)?.optJSONObject("properties")?.optString("title", "")?.trim().orEmpty()
                if (title.isNotBlank()) existingTitles.add(title)
            }
        }

        if (tabName !in existingTitles) {
            val addReqBody = JSONObject().put(
                "requests",
                JSONArray().put(
                    JSONObject().put("addSheet", JSONObject().put("properties", JSONObject().put("title", tabName)))
                )
            ).toString()
            val addReq = Request.Builder()
                .url("https://sheets.googleapis.com/v4/spreadsheets/$encodedId:batchUpdate")
                .header("Authorization", "Bearer $accessToken")
                .post(addReqBody.toRequestBody(jsonMediaType))
                .build()
            httpClient.newCall(addReq).execute().use { res ->
                checkAuthOrThrow(res.code, "Sheets addSheet")
                if (!res.isSuccessful) return@withContext false
            }
        }

        // Seed header row if the tab currently has no rows in A1
        val defaultHeader = DEFAULT_HEADERS_BY_TAB[tabName]
        val rowsToAppend = ArrayList<List<Any>>()
        if (defaultHeader != null) {
            val checkUrl = "https://sheets.googleapis.com/v4/spreadsheets/$encodedId/values/${URLEncoder.encode("'$tabName'!A1:A1", "UTF-8")}"
            val checkReq = Request.Builder()
                .url(checkUrl)
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
            val hasHeader = httpClient.newCall(checkReq).execute().use { res ->
                checkAuthOrThrow(res.code, "Sheets header check")
                if (!res.isSuccessful) true
                else (JSONObject(res.body?.string().orEmpty()).optJSONArray("values")?.length() ?: 0) > 0
            }
            if (!hasHeader) {
                rowsToAppend.add(defaultHeader)
            }
        }
        rowsToAppend.addAll(rows)

        val valuesArr = JSONArray().apply {
            rowsToAppend.forEach { row ->
                val rowArr = JSONArray()
                row.forEach { cell -> rowArr.put(cell) }
                put(rowArr)
            }
        }
        val body = JSONObject().apply {
            put("majorDimension", "ROWS")
            put("values", valuesArr)
        }.toString()

        val encodedRange = URLEncoder.encode("'$tabName'!A1", "UTF-8")
        val appendUrl = "https://sheets.googleapis.com/v4/spreadsheets/$encodedId/values/$encodedRange:append?valueInputOption=RAW&insertDataOption=INSERT_ROWS"
        val appendReq = Request.Builder()
            .url(appendUrl)
            .header("Authorization", "Bearer $accessToken")
            .post(body.toRequestBody(jsonMediaType))
            .build()
        httpClient.newCall(appendReq).execute().use { res ->
            checkAuthOrThrow(res.code, "Sheets append")
            res.isSuccessful
        }
    }

    internal fun findMatchingNutritionRowIndex(
        rows: List<List<String>>,
        dateIso: String,
        normalizedName: String,
        calories: Int,
        mealType: String = "",
    ): Int {
        val targetDate = DateNormalizer.normalizeToIsoDate(dateIso).ifBlank { dateIso.trim() }
        val targetName = HealthConnectNutritionMapper.normalizeMealName(normalizedName)
        val targetMealType = GoogleAppsScriptService.normalizeMealTypeToThai(mealType)
        var fallbackIndex = -1
        for (i in rows.lastIndex downTo 1) {
            val row = rows[i]
            val rowDate = DateNormalizer.normalizeToIsoDate(row.getOrNull(0).orEmpty())
            if (rowDate != targetDate) continue
            val rowName = HealthConnectNutritionMapper.normalizeMealName(row.getOrNull(2).orEmpty())
            if (rowName != targetName) continue
            val rowCal = row.getOrNull(3)
                ?.replace(",", "")
                ?.trim()
                ?.toDoubleOrNull()
                ?.roundToInt()
                ?: -1
            if (rowCal != calories) continue
            val rowType = GoogleAppsScriptService.normalizeMealTypeToThai(row.getOrNull(1).orEmpty())
            if (mealType.isNotBlank() && rowType.equals(targetMealType, ignoreCase = true)) {
                return i
            }
            if (fallbackIndex < 0) fallbackIndex = i
        }
        return fallbackIndex
    }

    internal fun findMatchingIdRowIndex(
        rows: List<List<String>>,
        recordId: String,
    ): Int {
        val target = recordId.trim()
        if (target.isBlank()) return -1
        for (i in rows.lastIndex downTo 1) {
            val cell = rows[i].getOrNull(0)?.trim().orEmpty()
            if (cell.equals(target, ignoreCase = true)) {
                return i
            }
        }
        return -1
    }

    internal fun findMatchingSleepRowIndex(
        rows: List<List<String>>,
        dateIso: String,
    ): Int {
        val target = DateNormalizer.normalizeToIsoDate(dateIso).ifBlank { dateIso.trim() }
        if (target.isBlank()) return -1
        for (i in rows.lastIndex downTo 1) {
            val cellDate = DateNormalizer.normalizeToIsoDate(rows[i].getOrNull(0).orEmpty())
            if (cellDate == target) return i
        }
        return -1
    }

    internal fun findMatchingBodyCompRowIndex(
        rows: List<List<String>>,
        dateIso: String,
        sourceDevice: String,
    ): Int {
        val target = DateNormalizer.normalizeToIsoDate(dateIso).ifBlank { dateIso.trim() }
        if (target.isBlank()) return -1
        val normSrc = sourceDevice.trim().lowercase()
        var fallbackIdx = -1
        for (i in rows.lastIndex downTo 1) {
            val cellDate = DateNormalizer.normalizeToIsoDate(rows[i].getOrNull(0).orEmpty())
            if (cellDate != target) continue
            val rowSrc = rows[i].getOrNull(1)?.trim()?.lowercase().orEmpty()
            if (normSrc.isNotBlank() && rowSrc == normSrc) return i
            if (fallbackIdx < 0) fallbackIdx = i
        }
        return fallbackIdx
    }

    internal fun parseDurationMinutesCell(raw: String): Int {
        val clean = raw.trim().lowercase()
        if (clean.isBlank() || clean == "-") return 0
        if (clean.contains(':')) {
            val parts = clean.split(':')
            return when (parts.size) {
                3 -> {
                    val h = parts[0].toIntOrNull() ?: 0
                    val min = parts[1].toIntOrNull() ?: 0
                    val sec = parts[2].toIntOrNull() ?: 0
                    h * 60 + min + if (sec >= 30) 1 else 0
                }
                2 -> {
                    val min = parts[0].toIntOrNull() ?: 0
                    val sec = parts[1].toIntOrNull() ?: 0
                    min + if (sec >= 30) 1 else 0
                }
                else -> 0
            }
        }
        val hMatch = Regex("""(\d+(?:\.\d+)?)\s*h""").find(clean)?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: 0.0
        val mMatch = Regex("""(\d+(?:\.\d+)?)\s*m""").find(clean)?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: 0.0
        if (hMatch > 0.0 || mMatch > 0.0) return kotlin.math.round(hMatch * 60.0 + mMatch).toInt()
        return clean.replace(",", "").toDoubleOrNull()?.toInt()?.coerceAtLeast(0) ?: 0
    }

    internal fun findMatchingWorkoutRowIndex(
        rows: List<List<String>>,
        dateIso: String,
        type: String,
        distanceKm: Double,
        durationMin: Int,
    ): Int {
        val target = DateNormalizer.normalizeToIsoDate(dateIso).ifBlank { dateIso.trim() }
        if (target.isBlank()) return -1
        for (i in rows.lastIndex downTo 1) {
            val row = rows[i]
            val cellDate = DateNormalizer.normalizeToIsoDate(row.getOrNull(0).orEmpty())
            if (cellDate != target) continue
            val rowType = row.getOrNull(1)?.trim().orEmpty()
            val rowDist = row.getOrNull(2)?.replace(",", "")?.trim()?.toDoubleOrNull() ?: 0.0
            val rowDur = parseDurationMinutesCell(row.getOrNull(3).orEmpty())
            val typeMatch = com.example.domain.WatchTelemetryReconciler.areWorkoutTypesCompatible(rowType, type)
            val metricsClose = com.example.domain.WatchTelemetryReconciler.areWorkoutMetricsClose(rowDist, rowDur, distanceKm, durationMin)
            if (typeMatch && metricsClose) return i
        }
        return -1
    }

    internal fun mergeSheetRowCells(existingRow: List<String>, incomingRow: List<Any>): List<Any> {
        val maxCols = maxOf(existingRow.size, incomingRow.size)
        return List(maxCols) { idx ->
            val inc = incomingRow.getOrNull(idx)
            val incStr = inc?.toString()?.trim().orEmpty()
            val extStr = existingRow.getOrNull(idx)?.trim().orEmpty()
            val isIncPlaceholder = inc == null || incStr.isBlank() || incStr == "-" || incStr == "0" || incStr == "0.0" || incStr == "0%"
            if (isIncPlaceholder && extStr.isNotBlank() && extStr != "-") {
                extStr
            } else {
                inc ?: "-"
            }
        }
    }

    suspend fun upsertRowByMatchViaSheetsApi(
        accessToken: String,
        spreadsheetId: String,
        tabName: String,
        rowValues: List<Any>,
        rowMatcher: (List<List<String>>) -> Int,
    ): Boolean = withContext(Dispatchers.IO) {
        if (rowValues.isEmpty()) return@withContext true
        val encodedId = URLEncoder.encode(spreadsheetId, "UTF-8")

        val metaUrl = "https://sheets.googleapis.com/v4/spreadsheets/$encodedId?fields=sheets.properties.title"
        val metaReq = Request.Builder()
            .url(metaUrl)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        val tabExists = httpClient.newCall(metaReq).execute().use { res ->
            checkAuthOrThrow(res.code, "Sheets metadata (upsert)")
            if (!res.isSuccessful) return@use false
            val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("sheets") ?: JSONArray()
            (0 until arr.length()).any {
                arr.optJSONObject(it)?.optJSONObject("properties")?.optString("title", "")?.trim() == tabName
            }
        }
        if (!tabExists) {
            return@withContext appendOrUpsertRowsViaSheetsApi(accessToken, spreadsheetId, tabName, listOf(rowValues))
        }

        val valuesUrl = "https://sheets.googleapis.com/v4/spreadsheets/$encodedId/values/${URLEncoder.encode("'$tabName'", "UTF-8")}?valueRenderOption=FORMATTED_VALUE"
        val valuesReq = Request.Builder()
            .url(valuesUrl)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        val rows = httpClient.newCall(valuesReq).execute().use { res ->
            checkAuthOrThrow(res.code, "Sheets read (upsert)")
            if (!res.isSuccessful) return@use null
            val valuesArr = JSONObject(res.body?.string().orEmpty()).optJSONArray("values") ?: JSONArray()
            List(valuesArr.length()) { rIdx ->
                val rowArr = valuesArr.optJSONArray(rIdx) ?: JSONArray()
                List(rowArr.length()) { cIdx -> rowArr.opt(cIdx)?.toString().orEmpty() }
            }
        } ?: return@withContext false

        val rowIndex = rowMatcher(rows)
        if (rowIndex < 1) {
            return@withContext appendOrUpsertRowsViaSheetsApi(accessToken, spreadsheetId, tabName, listOf(rowValues))
        }

        val mergedRow = mergeSheetRowCells(rows[rowIndex], rowValues)
        val rowNum1Based = rowIndex + 1
        val range = URLEncoder.encode("'$tabName'!A$rowNum1Based", "UTF-8")
        val rowArr = JSONArray().apply { mergedRow.forEach { put(it) } }
        val body = JSONObject()
            .put("majorDimension", "ROWS")
            .put("values", JSONArray().put(rowArr))
            .toString()
        val putReq = Request.Builder()
            .url("https://sheets.googleapis.com/v4/spreadsheets/$encodedId/values/$range?valueInputOption=RAW")
            .header("Authorization", "Bearer $accessToken")
            .put(body.toRequestBody(jsonMediaType))
            .build()
        httpClient.newCall(putReq).execute().use { res ->
            checkAuthOrThrow(res.code, "Sheets update row")
            res.isSuccessful
        }
    }

    suspend fun deleteMatchingRowViaSheetsApi(
        accessToken: String,
        spreadsheetId: String,
        tabName: String,
        rowMatcher: (List<List<String>>) -> Int,
    ): SheetRowDeleteResult = withContext(Dispatchers.IO) {
        val encodedId = URLEncoder.encode(spreadsheetId, "UTF-8")
        val metaUrl = "https://sheets.googleapis.com/v4/spreadsheets/$encodedId?fields=sheets.properties(sheetId,title)"
        val metaReq = Request.Builder()
            .url(metaUrl)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        var targetSheetId: Int? = null
        val metaOk = httpClient.newCall(metaReq).execute().use { res ->
            checkAuthOrThrow(res.code, "Sheets metadata (delete)")
            if (!res.isSuccessful) return@use false
            val arr = JSONObject(res.body?.string().orEmpty()).optJSONArray("sheets") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val props = arr.optJSONObject(i)?.optJSONObject("properties") ?: continue
                if (props.optString("title", "").trim() == tabName) {
                    targetSheetId = props.optInt("sheetId")
                    break
                }
            }
            true
        }
        if (!metaOk) return@withContext SheetRowDeleteResult.FAILED
        val sheetId = targetSheetId ?: return@withContext SheetRowDeleteResult.NOT_FOUND

        val valuesUrl = "https://sheets.googleapis.com/v4/spreadsheets/$encodedId/values/${URLEncoder.encode("'$tabName'", "UTF-8")}?valueRenderOption=FORMATTED_VALUE"
        val valuesReq = Request.Builder()
            .url(valuesUrl)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        val rows = httpClient.newCall(valuesReq).execute().use { res ->
            checkAuthOrThrow(res.code, "Sheets read (delete)")
            if (!res.isSuccessful) return@use null
            val valuesArr = JSONObject(res.body?.string().orEmpty()).optJSONArray("values") ?: JSONArray()
            List(valuesArr.length()) { rIdx ->
                val rowArr = valuesArr.optJSONArray(rIdx) ?: JSONArray()
                List(rowArr.length()) { cIdx -> rowArr.opt(cIdx)?.toString().orEmpty() }
            }
        } ?: return@withContext SheetRowDeleteResult.FAILED

        val rowIndex = rowMatcher(rows)
        if (rowIndex < 1) return@withContext SheetRowDeleteResult.NOT_FOUND

        val batchBody = JSONObject().put(
            "requests",
            JSONArray().put(
                JSONObject().put(
                    "deleteDimension",
                    JSONObject().put(
                        "range",
                        JSONObject()
                            .put("sheetId", sheetId)
                            .put("dimension", "ROWS")
                            .put("startIndex", rowIndex)
                            .put("endIndex", rowIndex + 1)
                    )
                )
            )
        ).toString()
        val batchReq = Request.Builder()
            .url("https://sheets.googleapis.com/v4/spreadsheets/$encodedId:batchUpdate")
            .header("Authorization", "Bearer $accessToken")
            .post(batchBody.toRequestBody(jsonMediaType))
            .build()
        httpClient.newCall(batchReq).execute().use { res ->
            checkAuthOrThrow(res.code, "Sheets deleteDimension")
            if (res.isSuccessful) SheetRowDeleteResult.DELETED else SheetRowDeleteResult.FAILED
        }
    }

    // ------------------------------------------------------------------------------------------
    // Workout Curve Intelligence: inbound Health Sync `.fit` / `.tcx` discovery + download.
    // Read-only (drive.readonly). Never writes/moves/deletes Drive files. Never logs URLs/tokens.
    // ------------------------------------------------------------------------------------------

    const val HEALTH_SYNC_FOLDER_NAME = "Health Sync Activities"
    const val MAX_ACTIVITY_FILE_BYTES: Long = 50L * 1024 * 1024
    private const val DRIVE_FILES_URL = "https://www.googleapis.com/drive/v3/files"
    private const val ACTIVITY_LIST_FIELDS = "nextPageToken,files(id,name,mimeType,size,modifiedTime)"

    /** Error with a stable code: `TOO_LARGE`, `NOT_FOUND`, `FORBIDDEN`, `NETWORK`, `HTTP_ERROR`. */
    class DriveActivityException(val code: String, message: String) : Exception(message)

    internal fun escapeDriveQueryLiteral(value: String): String =
        value.replace("\\", "\\\\").replace("'", "\\'")

    internal fun buildHealthSyncFolderQuery(folderName: String = HEALTH_SYNC_FOLDER_NAME): String =
        "name = '${escapeDriveQueryLiteral(folderName)}' and mimeType = 'application/vnd.google-apps.folder' and trashed = false"

    /** [folderId] == null builds the whole-Drive fallback query (same extension clause, no parent). */
    internal fun buildActivityFilesQuery(folderId: String?): String {
        val ext = "(name contains '.fit' or name contains '.tcx' or name contains '.gpx')"
        return if (folderId.isNullOrBlank()) {
            "trashed = false and $ext"
        } else {
            "'${escapeDriveQueryLiteral(folderId)}' in parents and trashed = false and $ext"
        }
    }

    internal fun buildActivityListUrl(query: String, pageSize: Int, pageToken: String?): String {
        val size = pageSize.coerceIn(1, 100)
        val sb = StringBuilder(DRIVE_FILES_URL)
        sb.append("?spaces=drive&q=").append(URLEncoder.encode(query, "UTF-8"))
        sb.append("&orderBy=").append(URLEncoder.encode("modifiedTime desc", "UTF-8"))
        sb.append("&pageSize=").append(size)
        sb.append("&fields=").append(URLEncoder.encode(ACTIVITY_LIST_FIELDS, "UTF-8"))
        if (!pageToken.isNullOrBlank()) sb.append("&pageToken=").append(URLEncoder.encode(pageToken, "UTF-8"))
        return sb.toString()
    }

    internal fun buildActivityDownloadUrl(fileId: String): String =
        "$DRIVE_FILES_URL/${URLEncoder.encode(fileId, "UTF-8")}?alt=media"

    /** Returns (format, gzipped) for `.fit`, `.tcx`, `.gpx`, `.fit.gz`, `.tcx.gz`, `.gpx.gz` (case-insensitive) or null. */
    internal fun classifyActivityFileName(name: String): Pair<ActivityFileFormat, Boolean>? {
        val lower = name.trim().lowercase()
        return when {
            lower.endsWith(".fit.gz") -> ActivityFileFormat.FIT to true
            lower.endsWith(".tcx.gz") -> ActivityFileFormat.TCX to true
            lower.endsWith(".gpx.gz") -> ActivityFileFormat.GPX to true
            lower.endsWith(".fit") -> ActivityFileFormat.FIT to false
            lower.endsWith(".tcx") -> ActivityFileFormat.TCX to false
            lower.endsWith(".gpx") -> ActivityFileFormat.GPX to false
            else -> null
        }
    }

    internal fun parseHealthSyncFolderResponse(rawJson: String): String? {
        val files = runCatching { JSONObject(rawJson).optJSONArray("files") }.getOrNull() ?: return null
        var bestId: String? = null
        var bestTime = ""
        for (i in 0 until files.length()) {
            val f = files.optJSONObject(i) ?: continue
            val id = f.optString("id", "")
            if (id.isBlank()) continue
            val modified = f.optString("modifiedTime", "")
            if (bestId == null || modified > bestTime) {
                bestId = id
                bestTime = modified
            }
        }
        return bestId
    }

    /** Client-side filter is mandatory because Drive `name contains` is a substring match. */
    internal fun parseActivityFilesResponse(rawJson: String, searchedWholeDrive: Boolean): DriveActivityPage {
        val root = runCatching { JSONObject(rawJson) }.getOrNull()
            ?: return DriveActivityPage(emptyList(), null, searchedWholeDrive)
        val arr = root.optJSONArray("files") ?: JSONArray()
        val out = ArrayList<DriveActivityFile>(arr.length())
        for (i in 0 until arr.length()) {
            val f = arr.optJSONObject(i) ?: continue
            val id = f.optString("id", "")
            val name = f.optString("name", "")
            if (id.isBlank()) continue
            val kind = classifyActivityFileName(name) ?: continue
            out.add(
                DriveActivityFile(
                    id = id,
                    name = name,
                    mimeType = f.optString("mimeType", ""),
                    sizeBytes = f.optString("size", "").toLongOrNull(),
                    modifiedTime = f.optString("modifiedTime", ""),
                    format = kind.first,
                    gzipped = kind.second
                )
            )
        }
        val next = root.optString("nextPageToken", "").ifBlank { null }
        return DriveActivityPage(out, next, searchedWholeDrive)
    }

    private fun throwForActivityStatus(code: Int, rawBody: String, label: String) {
        checkAuthOrThrow(code, label)
        when {
            code == 403 && rawBody.contains("insufficient", ignoreCase = true) ->
                throw DriveActivityException("FORBIDDEN", "สิทธิ์ Google Drive ไม่เพียงพอ กรุณาเข้าสู่ระบบ Gmail ใหม่อีกครั้ง")
            code == 403 -> throw DriveActivityException("FORBIDDEN", "ไม่มีสิทธิ์เข้าถึงไฟล์ใน Google Drive")
            code == 404 -> throw DriveActivityException("NOT_FOUND", "ไม่พบไฟล์นี้ใน Google Drive (อาจถูกลบแล้ว)")
            else -> throw DriveActivityException("HTTP_ERROR", "Google Drive ตอบกลับผิดพลาด (HTTP $code)")
        }
    }

    private class Boxed<T>(val value: T)

    /** One retry after 1.5 s on 429/5xx, then surface the status. Network errors -> NETWORK. */
    private fun <T> executeWithRetry(request: Request, label: String, handler: (okhttp3.Response) -> T): T {
        for (attempt in 0..1) {
            val boxed: Boxed<T>? = try {
                httpClient.newCall(request).execute().use { res ->
                    val retryable = res.code == 429 || res.code >= 500
                    if (retryable && attempt == 0) null else Boxed(handler(res))
                }
            } catch (e: java.io.IOException) {
                throw DriveActivityException("NETWORK", "เชื่อมต่อ Google Drive ไม่ได้ ($label) ตรวจสอบอินเทอร์เน็ตแล้วลองใหม่")
            }
            if (boxed != null) return boxed.value
            Thread.sleep(1500)
        }
        throw DriveActivityException("HTTP_ERROR", "Google Drive ตอบกลับผิดพลาด ($label)")
    }
    suspend fun resolveHealthSyncFolderId(
        accessToken: String,
        folderName: String = HEALTH_SYNC_FOLDER_NAME
    ): String? = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode(buildHealthSyncFolderQuery(folderName), "UTF-8")
        val fields = URLEncoder.encode("files(id,name,modifiedTime)", "UTF-8")
        val url = "$DRIVE_FILES_URL?spaces=drive&q=$q&orderBy=modifiedTime%20desc&pageSize=5&fields=$fields"
        val req = Request.Builder().url(url).header("Authorization", "Bearer $accessToken").get().build()
        executeWithRetry(req, "folder lookup") { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) throwForActivityStatus(res.code, body, "folder lookup")
            parseHealthSyncFolderResponse(body)
        }
    }

    suspend fun listHealthSyncActivityFiles(
        accessToken: String,
        folderId: String?,
        pageToken: String? = null,
        pageSize: Int = 50
    ): DriveActivityPage = withContext(Dispatchers.IO) {
        val searchedWholeDrive = folderId.isNullOrBlank()
        val url = buildActivityListUrl(buildActivityFilesQuery(folderId), pageSize, pageToken)
        val req = Request.Builder().url(url).header("Authorization", "Bearer $accessToken").get().build()
        executeWithRetry(req, "activity list") { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) throwForActivityStatus(res.code, body, "activity list")
            parseActivityFilesResponse(body, searchedWholeDrive)
        }
    }

    /** Bounded binary read (never as text). Rejects before download when the declared size is over the cap. */
    suspend fun downloadActivityFile(
        accessToken: String,
        file: DriveActivityFile,
        maxBytes: Long = MAX_ACTIVITY_FILE_BYTES
    ): ByteArray = withContext(Dispatchers.IO) {
        val declared = file.sizeBytes
        if (declared != null && declared > maxBytes) {
            throw DriveActivityException("TOO_LARGE", "ไฟล์ใหญ่เกิน 50 MB")
        }
        val req = Request.Builder()
            .url(buildActivityDownloadUrl(file.id))
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        executeWithRetry(req, "activity download") { res ->
            if (!res.isSuccessful) throwForActivityStatus(res.code, res.body?.string().orEmpty(), "activity download")
            val body = res.body ?: throw DriveActivityException("HTTP_ERROR", "ไม่พบข้อมูลไฟล์")
            val out = java.io.ByteArrayOutputStream(((declared ?: 262_144L).coerceAtMost(maxBytes)).toInt())
            val buf = ByteArray(16 * 1024)
            var total = 0L
            body.byteStream().use { input ->
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > maxBytes) throw DriveActivityException("TOO_LARGE", "ไฟล์ใหญ่เกิน 50 MB")
                    out.write(buf, 0, n)
                }
            }
            out.toByteArray()
        }
    }

    const val MAX_COMPANION_CSV_BYTES: Long = 5L * 1024 * 1024

    suspend fun listHealthSyncCompanionCsvFiles(
        accessToken: String
    ): List<DriveCompanionCsvFile> = withContext(Dispatchers.IO) {
        val q = "trashed = false and name contains '.csv' and (" +
            "name contains 'Heart' or name contains 'Steps' or name contains 'Oxygen' or " +
            "name contains 'SpO2' or name contains 'Stress' or name contains 'Sleep' or " +
            "name contains 'Calories' or name contains 'Weight' or name contains 'Activity' or " +
            "name contains 'Health Sync')"
        val url = "$DRIVE_FILES_URL?spaces=drive&q=${URLEncoder.encode(q, "UTF-8")}" +
            "&orderBy=${URLEncoder.encode("modifiedTime desc", "UTF-8")}&pageSize=40" +
            "&fields=${URLEncoder.encode("files(id,name,size,modifiedTime)", "UTF-8")}"
        val req = Request.Builder().url(url).header("Authorization", "Bearer $accessToken").get().build()
        executeWithRetry(req, "companion csv list") { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) throwForActivityStatus(res.code, body, "companion csv list")
            val arr = runCatching { JSONObject(body).optJSONArray("files") }.getOrNull() ?: return@executeWithRetry emptyList()
            val out = ArrayList<DriveCompanionCsvFile>(arr.length())
            for (i in 0 until arr.length()) {
                val f = arr.optJSONObject(i) ?: continue
                val id = f.optString("id", "")
                val name = f.optString("name", "")
                if (id.isBlank()) continue
                val kind = HealthSyncCompanionMetrics.classifyCompanionCsvKind(name) ?: continue
                out.add(
                    DriveCompanionCsvFile(
                        id = id,
                        name = name,
                        sizeBytes = f.optString("size", "").toLongOrNull(),
                        modifiedTime = f.optString("modifiedTime", ""),
                        metricKind = kind
                    )
                )
            }
            out
        }
    }

    suspend fun downloadDriveTextFile(
        accessToken: String,
        fileId: String,
        declaredSizeBytes: Long? = null,
        maxBytes: Long = MAX_COMPANION_CSV_BYTES
    ): String = withContext(Dispatchers.IO) {
        if (declaredSizeBytes != null && declaredSizeBytes > maxBytes) {
            throw DriveActivityException("TOO_LARGE", "ไฟล์ CSV ใหญ่เกิน 5 MB")
        }
        val req = Request.Builder()
            .url(buildActivityDownloadUrl(fileId))
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        executeWithRetry(req, "companion csv download") { res ->
            if (!res.isSuccessful) throwForActivityStatus(res.code, res.body?.string().orEmpty(), "companion csv download")
            res.body?.string().orEmpty()
        }
    }
}
