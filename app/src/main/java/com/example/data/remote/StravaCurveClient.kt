package com.example.data.remote

import android.content.Context
import com.example.data.health.ActivityFileFormat
import com.example.data.health.ActivityParseResult
import com.example.data.health.ActivitySource
import com.example.domain.curve.NormalizeOptions
import com.example.domain.curve.RawActivity
import com.example.domain.curve.RawPoint
import com.example.domain.curve.SessionNormalizer
import com.example.domain.curve.TimerGap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.concurrent.TimeUnit

data class StravaActivityItem(
    val id: Long,
    val name: String,
    val type: String,
    val sportType: String,
    val startDateIso: String,
    val distanceM: Double,
    val movingTimeSec: Int,
    val elapsedTimeSec: Int,
    val elevationGainM: Double,
    val avgHr: Int?,
    val maxHr: Int?,
    val avgCadence: Int?,
    val hasHeartrate: Boolean,
    val trainer: Boolean
)

data class StravaCredentials(
    val clientId: String,
    val clientSecret: String,
    val refreshToken: String,
    val accessToken: String = "",
    val expiresAtSec: Long = 0L,
    val athleteName: String = ""
) {
    val isConfigured: Boolean
        get() = clientId.isNotBlank() && clientSecret.isNotBlank() && refreshToken.isNotBlank()
}

/**
 * Direct Strava API v3 client for HealthHub Android.
 * Mirrors desktop/src/services/stravaService.ts.
 * Credentials are stored only in app-private SharedPreferences (and optionally synced via Drive appDataFolder).
 */
object StravaCurveClient {

    private const val PREFS_NAME = "healthhub_strava_prefs"
    private const val KEY_CLIENT_ID = "client_id"
    private const val KEY_CLIENT_SECRET = "client_secret"
    private const val KEY_REFRESH_TOKEN = "refresh_token"
    private const val KEY_ACCESS_TOKEN = "access_token"
    private const val KEY_EXPIRES_AT = "expires_at_sec"
    private const val KEY_ATHLETE_NAME = "athlete_name"
    private const val STRAVA_API_BASE = "https://www.strava.com/api/v3"

    class StravaException(val code: String, message: String) : Exception(message)

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(35, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    fun readCredentials(context: Context): StravaCredentials {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return StravaCredentials(
            clientId = prefs.getString(KEY_CLIENT_ID, "").orEmpty().trim(),
            clientSecret = prefs.getString(KEY_CLIENT_SECRET, "").orEmpty().trim(),
            refreshToken = prefs.getString(KEY_REFRESH_TOKEN, "").orEmpty().trim(),
            accessToken = prefs.getString(KEY_ACCESS_TOKEN, "").orEmpty().trim(),
            expiresAtSec = prefs.getLong(KEY_EXPIRES_AT, 0L),
            athleteName = prefs.getString(KEY_ATHLETE_NAME, "").orEmpty().trim()
        )
    }

    fun isConfigured(context: Context): Boolean = readCredentials(context).isConfigured

    fun saveCredentials(context: Context, creds: StravaCredentials) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_CLIENT_ID, creds.clientId.trim())
            .putString(KEY_CLIENT_SECRET, creds.clientSecret.trim())
            .putString(KEY_REFRESH_TOKEN, creds.refreshToken.trim())
            .putString(KEY_ACCESS_TOKEN, creds.accessToken.trim())
            .putLong(KEY_EXPIRES_AT, creds.expiresAtSec)
            .putString(KEY_ATHLETE_NAME, creds.athleteName.trim())
            .apply()
    }

    fun saveCredentialsFromDrive(
        context: Context,
        clientId: String,
        clientSecret: String,
        refreshToken: String,
        athleteName: String,
        forceOverwrite: Boolean = false
    ) {
        if (clientId.isBlank() || clientSecret.isBlank() || refreshToken.isBlank()) return
        val existing = readCredentials(context)
        if (!forceOverwrite && existing.isConfigured) return
        saveCredentials(
            context,
            StravaCredentials(
                clientId = clientId.trim(),
                clientSecret = clientSecret.trim(),
                refreshToken = refreshToken.trim(),
                accessToken = if (existing.refreshToken == refreshToken.trim()) existing.accessToken else "",
                expiresAtSec = if (existing.refreshToken == refreshToken.trim()) existing.expiresAtSec else 0L,
                athleteName = athleteName.trim().ifBlank { existing.athleteName }
            )
        )
    }

    fun clearCredentials(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().clear().apply()
    }

    private fun refreshTokenSync(context: Context, creds: StravaCredentials): StravaCredentials {
        val form = FormBody.Builder()
            .add("client_id", creds.clientId)
            .add("client_secret", creds.clientSecret)
            .add("refresh_token", creds.refreshToken)
            .add("grant_type", "refresh_token")
            .build()
        val req = Request.Builder()
            .url("$STRAVA_API_BASE/oauth/token")
            .post(form)
            .build()
        httpClient.newCall(req).execute().use { res ->
            val raw = res.body?.string().orEmpty()
            val obj = runCatching { JSONObject(raw) }.getOrNull()
            val access = obj?.optString("access_token", "").orEmpty().trim()
            val refresh = obj?.optString("refresh_token", "").orEmpty().trim()
            val expiresAt = obj?.optLong("expires_at", 0L) ?: 0L
            if (!res.isSuccessful || access.isBlank() || refresh.isBlank()) {
                val msg = obj?.optString("message", "").orEmpty().ifBlank {
                    "Strava Token ไม่ถูกต้องหรือหมดอายุ (HTTP ${res.code})"
                }
                throw StravaException(if (res.code == 400 || res.code == 401) "AUTH_EXPIRED" else "HTTP_ERROR", msg)
            }
            val athObj = obj?.optJSONObject("athlete")
            val athName = if (athObj != null) {
                listOf(athObj.optString("firstname", ""), athObj.optString("lastname", ""))
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
                    .ifBlank { athObj.optString("username", "") }
            } else creds.athleteName
            val updated = creds.copy(
                refreshToken = refresh,
                accessToken = access,
                expiresAtSec = expiresAt,
                athleteName = athName
            )
            saveCredentials(context, updated)
            return updated
        }
    }

    private fun validAccessTokenSync(context: Context, forceRefresh: Boolean = false): String {
        val creds = readCredentials(context)
        if (!creds.isConfigured) {
            throw StravaException("NOT_CONFIGURED", "ยังไม่ได้ตั้งค่า Strava API กรุณาตั้งค่าในหน้าตั้งค่าหรือเชื่อมผ่าน Desktop")
        }
        val nowSec = System.currentTimeMillis() / 1000L
        if (!forceRefresh && creds.accessToken.isNotBlank() && creds.expiresAtSec - 120L > nowSec) {
            return creds.accessToken
        }
        return refreshTokenSync(context, creds).accessToken
    }

    private fun getJsonSync(context: Context, pathAndQuery: String): String {
        var token = validAccessTokenSync(context, forceRefresh = false)
        for (attempt in 0..1) {
            val req = Request.Builder()
                .url("$STRAVA_API_BASE$pathAndQuery")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            httpClient.newCall(req).execute().use { res ->
                if (res.code == 401 && attempt == 0) {
                    token = validAccessTokenSync(context, forceRefresh = true)
                    return@use
                }
                if (res.code == 401) {
                    throw StravaException("AUTH_EXPIRED", "สิทธิ์เข้าถึง Strava หมดอายุ กรุณาเชื่อมต่อใหม่")
                }
                if (!res.isSuccessful) {
                    throw StravaException("HTTP_ERROR", "Strava API ตอบกลับผิดพลาด (HTTP ${res.code})")
                }
                return res.body?.string().orEmpty()
            }
        }
        throw StravaException("AUTH_EXPIRED", "สิทธิ์เข้าถึง Strava หมดอายุ กรุณาเชื่อมต่อใหม่")
    }

    suspend fun listActivities(context: Context, page: Int = 1, perPage: Int = 30): List<StravaActivityItem> =
        withContext(Dispatchers.IO) {
            val raw = try {
                getJsonSync(context, "/athlete/activities?page=$page&per_page=$perPage")
            } catch (e: StravaException) {
                throw e
            } catch (e: java.io.IOException) {
                throw StravaException("NETWORK", "เชื่อมต่อ Strava ไม่ได้ ตรวจสอบอินเทอร์เน็ต")
            }
            parseActivitiesResponse(raw)
        }

    internal fun parseActivitiesResponse(rawJson: String): List<StravaActivityItem> {
        val arr = runCatching { JSONArray(rawJson) }.getOrNull() ?: return emptyList()
        val out = ArrayList<StravaActivityItem>(arr.length())
        for (i in 0 until arr.length()) {
            val r = arr.optJSONObject(i) ?: continue
            val id = r.optLong("id", 0L)
            if (id <= 0L) continue
            val type = r.optString("type", "Run").ifBlank { "Run" }
            val sportType = r.optString("sport_type", type).ifBlank { type }
            val name = r.optString("name", sportType).ifBlank { sportType }
            out.add(
                StravaActivityItem(
                    id = id,
                    name = name,
                    type = type,
                    sportType = sportType,
                    startDateIso = r.optString("start_date", ""),
                    distanceM = r.optDouble("distance", 0.0).takeIf { !it.isNaN() } ?: 0.0,
                    movingTimeSec = r.optInt("moving_time", 0),
                    elapsedTimeSec = r.optInt("elapsed_time", 0),
                    elevationGainM = r.optDouble("total_elevation_gain", 0.0).takeIf { !it.isNaN() } ?: 0.0,
                    avgHr = if (r.has("average_heartrate") && !r.isNull("average_heartrate")) Math.round(r.optDouble("average_heartrate")).toInt() else null,
                    maxHr = if (r.has("max_heartrate") && !r.isNull("max_heartrate")) Math.round(r.optDouble("max_heartrate")).toInt() else null,
                    avgCadence = if (r.has("average_cadence") && !r.isNull("average_cadence")) Math.round(r.optDouble("average_cadence")).toInt() else null,
                    hasHeartrate = r.optBoolean("has_heartrate", false),
                    trainer = r.optBoolean("trainer", false)
                )
            )
        }
        return out
    }

    internal fun streamsToRawActivity(activity: StravaActivityItem, rawJson: String): RawActivity {
        val root = JSONObject(rawJson)
        val times = root.optJSONObject("time")?.optJSONArray("data") ?: JSONArray()
        val dists = root.optJSONObject("distance")?.optJSONArray("data")
        val latlngs = root.optJSONObject("latlng")?.optJSONArray("data")
        val alts = root.optJSONObject("altitude")?.optJSONArray("data")
        val vels = root.optJSONObject("velocity_smooth")?.optJSONArray("data")
        val hrs = root.optJSONObject("heartrate")?.optJSONArray("data")
        val cads = root.optJSONObject("cadence")?.optJSONArray("data")
        val movs = root.optJSONObject("moving")?.optJSONArray("data")

        val t0 = runCatching { Instant.parse(activity.startDateIso).toEpochMilli() }
            .getOrElse { System.currentTimeMillis() }

        val points = ArrayList<RawPoint>(times.length())
        val timerGaps = ArrayList<TimerGap>()
        var nonMovingStartMs: Long? = null

        fun dblAt(arr: JSONArray?, idx: Int): Double? {
            if (arr == null || idx >= arr.length() || arr.isNull(idx)) return null
            val v = arr.optDouble(idx, Double.NaN)
            return if (v.isFinite()) v else null
        }

        for (i in 0 until times.length()) {
            val sec = times.optDouble(i, Double.NaN)
            if (!sec.isFinite()) continue
            val tMs = t0 + Math.round(sec * 1000.0)
            val ll = if (latlngs != null && i < latlngs.length() && !latlngs.isNull(i)) latlngs.optJSONArray(i) else null
            val lat = if (ll != null && ll.length() >= 2) ll.optDouble(0, Double.NaN).takeIf { it.isFinite() } else null
            val lon = if (ll != null && ll.length() >= 2) ll.optDouble(1, Double.NaN).takeIf { it.isFinite() } else null
            points.add(
                RawPoint(
                    tMs = tMs,
                    lat = lat,
                    lon = lon,
                    alt = dblAt(alts, i),
                    hr = dblAt(hrs, i),
                    cadRpm = dblAt(cads, i),
                    distM = dblAt(dists, i),
                    speed = dblAt(vels, i)
                )
            )
            if (movs != null && i < movs.length() && !movs.isNull(i)) {
                val moving = movs.optBoolean(i, true)
                if (!moving) {
                    if (nonMovingStartMs == null) nonMovingStartMs = tMs
                } else if (nonMovingStartMs != null) {
                    if (tMs - nonMovingStartMs > 2000L) {
                        timerGaps.add(TimerGap(nonMovingStartMs, tMs))
                    }
                    nonMovingStartMs = null
                }
            }
        }

        val sportLabel = if (activity.trainer && activity.sportType.contains("run", ignoreCase = true)) {
            "treadmill"
        } else {
            activity.sportType.ifBlank { activity.type }
        }
        return RawActivity(
            format = ActivityFileFormat.STRAVA,
            sportLabel = sportLabel,
            points = points,
            trackStarts = emptyList(),
            timerGaps = timerGaps,
            deviceHint = "strava:api",
            warnings = emptyList()
        )
    }

    suspend fun fetchActivitySession(context: Context, activity: StravaActivityItem): ActivityParseResult =
        withContext(Dispatchers.IO) {
            val keys = "time,distance,latlng,altitude,velocity_smooth,heartrate,cadence,moving"
            val raw = try {
                getJsonSync(context, "/activities/${activity.id}/streams?keys=$keys&key_by_type=true")
            } catch (e: StravaException) {
                throw e
            } catch (e: java.io.IOException) {
                throw StravaException("NETWORK", "เชื่อมต่อ Strava ไม่ได้ ตรวจสอบอินเทอร์เน็ต")
            }
            val rawActivity = streamsToRawActivity(activity, raw)
            SessionNormalizer.normalize(
                rawActivity,
                NormalizeOptions(
                    fileName = activity.name,
                    source = ActivitySource.STRAVA,
                    idKey = activity.id.toString()
                )
            )
        }
}
