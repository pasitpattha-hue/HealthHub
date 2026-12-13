package com.example.data.remote

import kotlinx.coroutines.Dispatchers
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
)

data class SheetsCsvPullResult(
    val existingTitles: Set<String>,
    val csvByTab: Map<String, String>,
)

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

    suspend fun saveAppDataConfig(accessToken: String, config: HealthHubDriveAppConfig): Boolean =
        withContext(Dispatchers.IO) {
            val existingId = try {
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
        val batchUrl = "https://sheets.googleapis.com/v4/spreadsheets/${URLEncoder.encode(spreadsheetId, "UTF-8")}/values:batchGet?$rangesQuery&valueRenderOption=FORMATTED_VALUE"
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
        val appendUrl = "https://sheets.googleapis.com/v4/spreadsheets/$encodedId/values/$encodedRange:append?valueInputOption=USER_ENTERED&insertDataOption=INSERT_ROWS"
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
}
