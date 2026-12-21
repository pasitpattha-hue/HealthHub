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

/**
 * Controls where HealthHub pushes nutrition/meal logs to avoid double-writing alongside
 * third-party bridge apps such as Health Sync.
 */
enum class NutritionSyncDestination(val wire: String) {
    HEALTH_CONNECT_ONLY("health_connect_only"),
    HUAWEI_ONLY("huawei_only"),
    BOTH("both"),
    OFF("off");

    val pushesToHealthConnect: Boolean
        get() = this == HEALTH_CONNECT_ONLY || this == BOTH

    val pushesToHuawei: Boolean
        get() = this == HUAWEI_ONLY || this == BOTH

    companion object {
        fun fromWire(raw: String?): NutritionSyncDestination =
            entries.firstOrNull { it.wire == raw?.trim()?.lowercase() } ?: HEALTH_CONNECT_ONLY
    }
}

/** Lightweight snapshot of an existing Health Connect NutritionRecord for pre-write deduplication. */
data class ExistingHcNutritionSnapshot(
    val recordId: String,
    val clientRecordId: String?,
    val dataOriginPackage: String,
    val name: String,
    val mealType: Int,
    val calories: Int,
    val proteinG: Double,
    val startTimeEpochMs: Long
)

/** Result of reconciling desired meals against records already inside Health Connect. */
data class NutritionHcDedupePlan(
    val toInsert: List<Pair<MealEntity, String>>,
    val skippedExternalCount: Int,
    val skippedAlreadyPresentOwnCount: Int,
    val obsoleteOwnRecordIds: List<String>,
    val ledgerMatchedExternal: List<Pair<MealEntity, String>> = emptyList()
)


// ---------------------------------------------------------------------------------------------
// Workout Curve Intelligence (hh.curve.v1) - plain data classes, NOT Room entities.
// Mirrors desktop/src/types/health.ts. Raw samples are never persisted or sent to Sheets.
// ---------------------------------------------------------------------------------------------

enum class ActivityFileFormat(val wire: String) { FIT("fit"), TCX("tcx"), GPX("gpx"), STRAVA("strava") }

enum class ActivitySource(val wire: String) { DRIVE("drive"), LOCAL("local"), STRAVA("strava") }

enum class ActivitySport(val wire: String) {
    RUNNING("running"),
    TRAIL_RUNNING("trail_running"),
    WALKING("walking"),
    HIKING("hiking"),
    CYCLING("cycling"),
    TREADMILL("treadmill"),
    OTHER("other");

    companion object {
        fun fromWire(value: String?): ActivitySport =
            entries.firstOrNull { it.wire == value } ?: OTHER
    }
}

enum class MetricStatus(val wire: String) {
    OK("ok"),
    TOO_SHORT("too_short"),
    INSUFFICIENT_HR("insufficient_hr"),
    INSUFFICIENT_SPEED("insufficient_speed"),
    INSUFFICIENT_CADENCE("insufficient_cadence"),
    NO_ALTITUDE("no_altitude"),
    NO_DISTANCE("no_distance"),
    INSUFFICIENT_POST_PEAK("insufficient_post_peak"),
    ZERO_BASELINE("zero_baseline");

    companion object {
        fun fromWire(value: String?): MetricStatus =
            entries.firstOrNull { it.wire == value } ?: OK
    }
}

/** One normalized ~1 Hz sample. A null field means missing/invalid; values are never fabricated. */
data class TelemetrySample(
    val timestampMs: Long,
    val elapsedSec: Double,
    val movingSec: Double,
    val segment: Int,
    val hr: Int?,
    val speedMps: Double?,
    val paceMinKm: Double?,
    val cadenceSpm: Int?,
    val altitudeM: Double?,
    val distanceM: Double?,
    val lat: Double? = null,
    val lon: Double? = null
)

data class ActivitySessionMeta(
    val id: String,
    val source: ActivitySource,
    val format: ActivityFileFormat,
    val fileName: String,
    val driveFileId: String? = null,
    val driveModifiedTime: String? = null,
    val sport: ActivitySport,
    val startTimeIso: String,
    val totalElapsedSec: Double,
    val totalMovingSec: Double,
    val totalDistanceM: Double?,
    val deviceHint: String? = null,
    val isIndoor: Boolean
)

/** Percent of moving time with valid values (1 dp). */
data class ChannelCoverage(
    val hrPct: Double,
    val speedPct: Double,
    val cadencePct: Double,
    val altitudePct: Double,
    val distancePct: Double
)

data class NormalizedSession(
    val meta: ActivitySessionMeta,
    val samples: List<TelemetrySample>,
    val coverage: ChannelCoverage,
    val warnings: List<String>
)

sealed class ActivityParseResult {
    data class Success(val session: NormalizedSession) : ActivityParseResult()
    data class Failure(val code: String, val messageTh: String) : ActivityParseResult()
}

data class CurveSplit(
    val i: Int,
    val kind: String,          // "km" | "quarter"
    val partial: Boolean,
    val distM: Int?,
    val durSec: Int,
    val pace: Double?,         // min/km, 2 dp
    val hr: Int?,
    val cad: Int?,
    val gainM: Int,
    val lossM: Int,
    val gradePct: Double?      // 1 dp
)

data class TerrainBucket(
    val sec: Int,
    val pctTime: Double,
    val distM: Int?,
    val pace: Double?,
    val hr: Int?,
    val cad: Int?,
    val gradePct: Double?
)

data class CurveSessionInfo(
    val sport: ActivitySport,
    val indoor: Boolean,
    val startIso: String,
    val movingSec: Int,
    val elapsedSec: Int,
    val distM: Int?,
    val avgPace: Double?,
    val avgHr: Int?,
    val maxHr: Int?,
    val avgCad: Int?,
    val gainM: Int?,
    val lossM: Int?,
    val coverage: ChannelCoverage
)

data class CardiacDriftInfo(
    val pct: Double?,
    val status: MetricStatus,
    val ef1: Double?,
    val ef2: Double?,
    val terrainConfounded: Boolean
)

data class TerrainInfo(
    val status: MetricStatus,
    val up: TerrainBucket?,
    val flat: TerrainBucket?,
    val down: TerrainBucket?
)

data class OverstrideInfo(
    val status: MetricStatus,
    val flag: Boolean,
    val downCad: Int?,
    val flatCad: Int?,
    val downStrideM: Double?,
    val flatStrideM: Double?
)

data class CadenceDecayInfo(
    val pct: Double?,
    val status: MetricStatus,
    val first20: Int?,
    val last20: Int?,
    val overstride: OverstrideInfo
)

data class HrRecoveryInfo(
    val dropBpm: Int?,
    val status: MetricStatus,
    val peakHr: Int?,
    val peakAtSec: Int?,
    val hrAt60: Int?,
    val postPeakSec: Int
)

/** Compact behavioral JSON contract (schema "hh.curve.v1"). */
data class CurveSummary(
    val schema: String = "hh.curve.v1",
    val session: CurveSessionInfo,
    val splits: List<CurveSplit>,
    val cardiacDrift: CardiacDriftInfo,
    val terrain: TerrainInfo,
    val cadenceDecay: CadenceDecayInfo,
    val hrRecovery60s: HrRecoveryInfo,
    val flags: List<String>
)

/** Downsampled chart point (t = moving seconds at bucket centre). */
data class ChartPoint(
    val t: Double,
    val dKm: Double?,
    val hr: Int?,
    val pace: Double?,
    val cad: Int?,
    val alt: Double?,
    val grade: Double?
)

data class CurveCritique(
    val source: String,            // "gemini" | "offline"
    val model: String?,
    val headlineTh: String,
    val pacingTh: String,
    val terrainTh: String,
    val fatigueTh: String,
    val recommendationsTh: List<String>,
    val createdAtIso: String,
    /** True when the offline text replaced an incomplete/invalid AI answer (UI badge). */
    val aiIncomplete: Boolean = false
)

data class DriveActivityFile(
    val id: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long?,
    val modifiedTime: String,
    val format: ActivityFileFormat,
    val gzipped: Boolean
)

data class DriveActivityPage(
    val files: List<DriveActivityFile>,
    val nextPageToken: String?,
    val searchedWholeDrive: Boolean
)
