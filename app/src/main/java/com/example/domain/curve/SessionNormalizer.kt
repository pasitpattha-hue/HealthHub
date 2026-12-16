package com.example.domain.curve

import com.example.data.health.ActivityParseResult
import com.example.data.health.ActivitySessionMeta
import com.example.data.health.ActivitySource
import com.example.data.health.ActivitySport
import com.example.data.health.ChannelCoverage
import com.example.data.health.NormalizedSession
import com.example.data.health.TelemetrySample
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

val ACTIVITY_ERROR_MESSAGES_TH: Map<String, String> = mapOf(
    "EMPTY_FILE" to "ไฟล์ว่างเปล่า ไม่มีข้อมูลการออกกำลังกาย",
    "TOO_LARGE" to "ไฟล์ใหญ่เกิน 50 MB",
    "UNSUPPORTED_FORMAT" to "รองรับเฉพาะไฟล์ .fit, .tcx และ .gpx",
    "CORRUPT_HEADER" to "ไฟล์ .fit เสียหาย อ่านส่วนหัวไม่ได้",
    "XML_INVALID" to "ไฟล์ .tcx ไม่ใช่ XML ที่ถูกต้อง",
    "NO_RECORDS" to "ไม่พบข้อมูลรายวินาทีที่ใช้งานได้ในไฟล์นี้",
    "GZIP_FAILED" to "แตกไฟล์ .gz ไม่สำเร็จ",
    "auth-required" to "กรุณาเข้าสู่ระบบ Gmail เพื่อดึงไฟล์จาก Google Drive",
    "auth-expired" to "สิทธิ์เข้าถึง Google หมดอายุ กรุณาเข้าสู่ระบบใหม่",
    "empty-folder" to "ไม่พบไฟล์ .fit/.tcx ในโฟลเดอร์ Health Sync Activities"
)

object NormalizeConstants {
    const val PAUSE_GAP_SEC = 10
    const val MAX_WEIGHT_SEC = 5
    const val MIN_SPEED_MPS = 0.5
    const val MIN_VALID_SAMPLES = 30
    const val MIN_MOVING_SEC = 60
    const val HR_MIN = 30.0
    const val HR_MAX = 230.0
    const val SPEED_MAX = 30.0
    const val CAD_MAX = 260.0
    const val ALT_MIN = -500.0
    const val ALT_MAX = 9000.0
}

data class NormalizeOptions(
    val fileName: String,
    val source: ActivitySource,
    /** stable id suffix: Drive file id, or sha256-16 for local files */
    val idKey: String,
    val driveFileId: String? = null,
    val driveModifiedTime: String? = null
)

/** Half away from zero (parity with `Math.sign(x) * Math.round(Math.abs(x))` in TS). */
fun signRound(v: Double): Double {
    if (v.isNaN() || v == 0.0) return 0.0
    val r = floor(abs(v) + 0.5)
    if (r == 0.0) return 0.0
    return if (v < 0) -r else r
}

fun round1(v: Double): Double = signRound(v * 10) / 10
fun round2(v: Double): Double = signRound(v * 100) / 100

object SessionNormalizer {

    private val ISO_SECONDS: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'").withZone(ZoneOffset.UTC)

    fun fitSportLabel(sport: Int?, sub: Int?): String = when (sport) {
        1 -> when (sub) {
            3 -> "trail_running"
            1 -> "treadmill"
            else -> "running"
        }
        11 -> "walking"
        17 -> "hiking"
        2 -> "cycling"
        else -> "other"
    }

    fun mapSportLabel(label: String): ActivitySport = when (label.trim().lowercase()) {
        "running", "run", "outdoor run", "virtualrun", "virtual_run" -> ActivitySport.RUNNING
        "trail_running", "trail run", "trailrun" -> ActivitySport.TRAIL_RUNNING
        "treadmill", "indoor run", "indoor_run", "treadmill running" -> ActivitySport.TREADMILL
        "walking", "walk" -> ActivitySport.WALKING
        "hiking", "hike" -> ActivitySport.HIKING
        "cycling", "biking", "ride", "virtualride", "ebikeride" -> ActivitySport.CYCLING
        else -> ActivitySport.OTHER
    }

    private val RUN_TYPE = setOf(ActivitySport.RUNNING, ActivitySport.TRAIL_RUNNING, ActivitySport.TREADMILL)
    private val FOOT_TYPE = RUN_TYPE + setOf(ActivitySport.WALKING, ActivitySport.HIKING)

    private fun median(values: List<Double>): Double? {
        if (values.isEmpty()) return null
        val s = values.sorted()
        val m = s.size shr 1
        return if (s.size % 2 == 1) s[m] else (s[m - 1] + s[m]) / 2
    }

    /** Sample weights: clamp(dt, 0, 5); last sample of a segment gets 1; gap intervals 0. */
    fun sampleWeights(timestampsMs: LongArray, segments: IntArray): DoubleArray {
        val n = timestampsMs.size
        val w = DoubleArray(n)
        for (i in 0 until n) {
            if (i + 1 >= n || segments[i + 1] != segments[i]) {
                w[i] = 1.0
            } else {
                val dt = (timestampsMs[i + 1] - timestampsMs[i]) / 1000.0
                w[i] = min(maxOf(dt, 0.0), NormalizeConstants.MAX_WEIGHT_SEC.toDouble())
            }
        }
        return w
    }

    private fun fail(code: String) = ActivityParseResult.Failure(code, ACTIVITY_ERROR_MESSAGES_TH[code].orEmpty())

    private class Work(
        var tMs: Long,
        var lat: Double?,
        var lon: Double?,
        var alt: Double?,
        var hr: Double?,
        var cadRpm: Double?,
        var distM: Double?,
        var speed: Double?,
        var trackStart: Boolean
    )

    fun normalize(raw: RawActivity, opts: NormalizeOptions): ActivityParseResult {
        val C = NormalizeConstants
        val warnings = LinkedHashSet<String>(raw.warnings)
        val sport = mapSportLabel(raw.sportLabel)

        // 1. order + dedupe
        val trackStartSet = raw.trackStarts.toHashSet()
        var pts: List<Work> = raw.points.mapIndexed { i, p ->
            Work(p.tMs, p.lat, p.lon, p.alt, p.hr, p.cadRpm, p.distM, p.speed, trackStartSet.contains(i))
        }
        var reordered = false
        for (i in 1 until pts.size) {
            if (pts[i].tMs < pts[i - 1].tMs) { reordered = true; break }
        }
        if (reordered) {
            warnings.add("TIMESTAMP_REORDERED")
            pts = pts.sortedBy { it.tMs } // stable
        }
        val merged = ArrayList<Work>(pts.size)
        for (p in pts) {
            val last = merged.lastOrNull()
            if (last != null && last.tMs == p.tMs) {
                warnings.add("DUPLICATE_TIMESTAMPS")
                last.lat = p.lat ?: last.lat
                last.lon = p.lon ?: last.lon
                last.alt = p.alt ?: last.alt
                last.hr = p.hr ?: last.hr
                last.cadRpm = p.cadRpm ?: last.cadRpm
                last.distM = p.distM ?: last.distM
                last.speed = p.speed ?: last.speed
                last.trackStart = last.trackStart || p.trackStart
            } else {
                merged.add(Work(p.tMs, p.lat, p.lon, p.alt, p.hr, p.cadRpm, p.distM, p.speed, p.trackStart))
            }
        }
        var list: List<Work> = merged

        // drop points recorded while the timer was stopped
        if (raw.timerGaps.isNotEmpty()) {
            list = list.filter { p -> raw.timerGaps.none { g -> p.tMs > g.stopMs && p.tMs < g.startMs } }
        }
        if (list.size < C.MIN_VALID_SAMPLES) return fail("NO_RECORDS")

        // 3. cadence unit (before range validation so the 0..260 check sees spm)
        val rawCad = list.mapNotNull { it.cadRpm }.filter { it > 0 }
        val medCad = median(rawCad)
        val alreadySpm = rawCad.isNotEmpty() && rawCad.count { it > 130 } > rawCad.size * 0.05
        var doubleCad = false
        if (sport in RUN_TYPE) {
            doubleCad = medCad != null && medCad < 120 && !alreadySpm
            if (doubleCad) warnings.add("CADENCE_DOUBLED")
        } else if (sport in FOOT_TYPE) {
            doubleCad = !alreadySpm
        }

        // 2. range validation
        var dropped = false
        fun inRange(v: Double?, lo: Double, hi: Double): Double? {
            if (v == null) return null
            if (!v.isFinite() || v < lo || v > hi) { dropped = true; return null }
            return v
        }
        for (p in list) {
            p.hr = inRange(p.hr, C.HR_MIN, C.HR_MAX)
            p.speed = inRange(p.speed, 0.0, C.SPEED_MAX)
            p.cadRpm = inRange(
                p.cadRpm?.let { if (doubleCad) it * 2 else it },
                0.0, C.CAD_MAX
            )
            p.alt = inRange(p.alt, C.ALT_MIN, C.ALT_MAX)
            val d = p.distM
            if (d != null && (!d.isFinite() || d < 0)) { p.distM = null; dropped = true }
        }
        if (dropped) warnings.add("OUT_OF_RANGE_VALUES_DROPPED")

        // 6. segments
        val n = list.size
        val segment = IntArray(n)
        val movingSec = DoubleArray(n)
        val gapMs = C.PAUSE_GAP_SEC * 1000L
        for (i in 1 until n) {
            val dt = list[i].tMs - list[i - 1].tMs
            var newSeg = dt > gapMs || list[i].trackStart
            if (!newSeg && raw.timerGaps.isNotEmpty()) {
                newSeg = raw.timerGaps.any { g -> g.stopMs >= list[i - 1].tMs && g.stopMs < list[i].tMs }
            }
            segment[i] = segment[i - 1] + (if (newSeg) 1 else 0)
            movingSec[i] = movingSec[i - 1] + (if (newSeg) 0.0 else min(dt / 1000.0, C.PAUSE_GAP_SEC.toDouble()))
        }

        // 6b. sub-6-second multi-rate sensor alignment (interpolates slow 5s HR/cadence/altitude onto 1Hz GPS)
        fun alignChannel(get: (Work) -> Double?, set: (Work, Double) -> Unit) {
            var segStart = 0
            while (segStart < n) {
                var segEnd = segStart
                while (segEnd + 1 < n && segment[segEnd + 1] == segment[segStart]) segEnd++
                var firstIdx = -1
                var prevIdx = -1
                for (i in segStart..segEnd) {
                    val curV = get(list[i]) ?: continue
                    if (firstIdx < 0) firstIdx = i
                    if (prevIdx >= 0 && i - prevIdx > 1) {
                        val dt = list[i].tMs - list[prevIdx].tMs
                        if (dt in 1..6000) {
                            val prevV = get(list[prevIdx])!!
                            for (k in (prevIdx + 1) until i) {
                                val frac = (list[k].tMs - list[prevIdx].tMs).toDouble() / dt.toDouble()
                                set(list[k], prevV + frac * (curV - prevV))
                            }
                        }
                    }
                    prevIdx = i
                }
                if (firstIdx > segStart && list[firstIdx].tMs - list[segStart].tMs <= 5000L) {
                    val fv = get(list[firstIdx])!!
                    for (k in segStart until firstIdx) set(list[k], fv)
                }
                if (prevIdx in segStart until segEnd && list[segEnd].tMs - list[prevIdx].tMs <= 5000L) {
                    val lv = get(list[prevIdx])!!
                    for (k in (prevIdx + 1)..segEnd) set(list[k], lv)
                }
                segStart = segEnd + 1
            }
        }
        alignChannel({ it.alt }, { p, v -> p.alt = v })
        alignChannel({ it.hr }, { p, v -> p.hr = v })
        alignChannel({ it.cadRpm }, { p, v -> p.cadRpm = v })

        // 4. distance monotonic
        var maxD = Double.NEGATIVE_INFINITY
        for (p in list) {
            val d = p.distM ?: continue
            if (d < maxD) p.distM = null else maxD = d
        }
        val withDist = list.count { it.distM != null }
        val withSpeed = list.count { it.speed != null }
        val withGps = list.count { it.lat != null && it.lon != null }

        fun computeGpsDist(): DoubleArray {
            val out = DoubleArray(n)
            val earthR = 6371000.0
            val rad = PI / 180.0
            var d = 0.0
            var prevIdx = -1
            for (i in 0 until n) {
                if (i > 0 && segment[i] != segment[i - 1]) prevIdx = -1
                val lat = list[i].lat
                val lon = list[i].lon
                if (lat != null && lon != null) {
                    if (prevIdx >= 0) {
                        val pLat = list[prevIdx].lat!!
                        val pLon = list[prevIdx].lon!!
                        val dLat = (lat - pLat) * rad
                        val dLon = (lon - pLon) * rad
                        val sLat = sin(dLat / 2.0)
                        val sLon = sin(dLon / 2.0)
                        val h = min(1.0, sLat * sLat + cos(pLat * rad) * cos(lat * rad) * sLon * sLon)
                        val stepM = 2.0 * earthR * asin(sqrt(h))
                        val dtSec = (list[i].tMs - list[prevIdx].tMs) / 1000.0
                        if (dtSec > 0 && stepM / max(dtSec, 0.5) <= C.SPEED_MAX) {
                            d += stepM
                        }
                    }
                    prevIdx = i
                }
                out[i] = d
            }
            return out
        }

        fun computeSpeedDist(): DoubleArray {
            val out = DoubleArray(n)
            var d = 0.0
            for (i in 0 until n) {
                if (i > 0 && segment[i] == segment[i - 1]) {
                    val dt = min((list[i].tMs - list[i - 1].tMs) / 1000.0, C.PAUSE_GAP_SEC.toDouble())
                    d += (list[i].speed ?: 0.0) * dt
                }
                out[i] = d
            }
            return out
        }

        var distReplaced = false
        if (withDist >= n * 0.2) {
            var firstRecDist: Double? = null
            var lastRecDist: Double? = null
            var prevDistIdx = -1
            var impossibleJumpM = 0.0
            for (i in 0 until n) {
                val d = list[i].distM ?: continue
                if (firstRecDist == null) firstRecDist = d
                lastRecDist = d
                if (prevDistIdx >= 0) {
                    val dd = d - list[prevDistIdx].distM!!
                    val dtSec = (list[i].tMs - list[prevDistIdx].tMs) / 1000.0
                    val sameSeg = segment[i] == segment[prevDistIdx]
                    val maxStep = max(dtSec, 1.0) * C.SPEED_MAX * 1.5
                    if ((sameSeg && dd > max(80.0, maxStep)) || (!sameSeg && dtSec <= 30.0 && dd > max(250.0, maxStep))) {
                        impossibleJumpM += dd
                    }
                }
                prevDistIdx = i
            }
            val recSpan = if (firstRecDist != null && lastRecDist != null) lastRecDist - firstRecDist else 0.0
            val hasImpossibleJumps = recSpan > 200.0 && impossibleJumpM > max(250.0, recSpan * 0.10)
            if (hasImpossibleJumps && withGps >= n * 0.6) {
                val gpsDist = computeGpsDist()
                val gpsTotal = gpsDist[n - 1]
                if (gpsTotal >= 200.0 && (recSpan > gpsTotal * 1.5 || recSpan < gpsTotal * 0.4)) {
                    for (i in 0 until n) list[i].distM = gpsDist[i]
                    warnings.add("OUT_OF_RANGE_VALUES_DROPPED")
                    warnings.add("DISTANCE_DERIVED_FROM_GPS")
                    distReplaced = true
                }
            } else if (hasImpossibleJumps && withGps < n * 0.6 && withSpeed >= n * 0.2) {
                val speedDist = computeSpeedDist()
                val speedTotal = speedDist[n - 1]
                if (speedTotal >= 200.0 && (recSpan > speedTotal * 1.5 || recSpan < speedTotal * 0.4)) {
                    for (i in 0 until n) list[i].distM = speedDist[i]
                    warnings.add("OUT_OF_RANGE_VALUES_DROPPED")
                    warnings.add("DISTANCE_DERIVED_FROM_SPEED")
                    distReplaced = true
                }
            }
        }

        if (!distReplaced) {
            if (withDist < n * 0.2 && withGps >= n * 0.6 && withSpeed < n * 0.6) {
                val gpsDist = computeGpsDist()
                for (i in 0 until n) list[i].distM = gpsDist[i]
                warnings.add("DISTANCE_DERIVED_FROM_GPS")
            } else if (withDist < n * 0.2 && withSpeed >= n * 0.2) {
                val speedDist = computeSpeedDist()
                for (i in 0 until n) list[i].distM = speedDist[i]
                warnings.add("DISTANCE_DERIVED_FROM_SPEED")
            }
        }

        // 5. speed derivation (centred 5 s window)
        var speedDerived = false
        for (i in 0 until n) {
            if (list[i].speed != null || list[i].distM == null) continue
            var j = i
            while (j > 0 && segment[j - 1] == segment[i] && list[i].tMs - list[j - 1].tMs <= 2500) j--
            var k = i
            while (k < n - 1 && segment[k + 1] == segment[i] && list[k + 1].tMs - list[i].tMs <= 2500) k++
            while (j < i && list[j].distM == null) j++
            while (k > i && list[k].distM == null) k--
            val dtSec = (list[k].tMs - list[j].tMs) / 1000.0
            val dj = list[j].distM
            val dk = list[k].distM
            if (k > j && dtSec > 0 && dj != null && dk != null) {
                val v = (dk - dj) / dtSec
                if (v >= 0 && v <= C.SPEED_MAX) {
                    list[i].speed = v
                    speedDerived = true
                }
            }
        }
        if (speedDerived) warnings.add("SPEED_DERIVED_FROM_DISTANCE")

        val firstDist = list.firstOrNull { it.distM != null }?.distM ?: 0.0
        val t0 = list[0].tMs
        val samples = ArrayList<TelemetrySample>(n)
        for (i in 0 until n) {
            val p = list[i]
            val speed = p.speed
            val pace = if (speed != null && speed >= C.MIN_SPEED_MPS) 1000 / speed / 60 else null
            samples.add(
                TelemetrySample(
                    timestampMs = p.tMs,
                    elapsedSec = (p.tMs - t0) / 1000.0,
                    movingSec = movingSec[i],
                    segment = segment[i],
                    hr = p.hr?.let { signRoundPositive(it) },
                    speedMps = speed,
                    paceMinKm = if (pace != null && pace <= 30) pace else null,
                    cadenceSpm = p.cadRpm?.let { signRoundPositive(it) },
                    altitudeM = p.alt,
                    distanceM = p.distM?.let { it - firstDist },
                    lat = p.lat,
                    lon = p.lon
                )
            )
        }

        val totalMovingSec = movingSec[n - 1]
        if (totalMovingSec < C.MIN_MOVING_SEC) return fail("NO_RECORDS")

        // coverage
        val tsArr = LongArray(n) { samples[it].timestampMs }
        val segArr = IntArray(n) { samples[it].segment }
        val w = sampleWeights(tsArr, segArr)
        var wSum = 0.0
        for (x in w) wSum += x
        if (wSum == 0.0) wSum = 1.0
        fun cov(pick: (TelemetrySample) -> Any?): Double {
            var s = 0.0
            for (i in 0 until n) if (pick(samples[i]) != null) s += w[i]
            return round1(s / wSum * 100)
        }
        val coverage = ChannelCoverage(
            hrPct = cov { it.hr },
            speedPct = cov { it.speedMps },
            cadencePct = cov { it.cadenceSpm },
            altitudePct = cov { it.altitudeM },
            distancePct = cov { it.distanceM }
        )

        val noGps = samples.count { it.lat == null || it.lon == null } >= n * 0.95
        val lastDist = samples.lastOrNull { it.distanceM != null }?.distanceM
        val meta = ActivitySessionMeta(
            id = "${opts.source.wire}:${opts.idKey}",
            source = opts.source,
            format = raw.format,
            fileName = opts.fileName,
            driveFileId = opts.driveFileId,
            driveModifiedTime = opts.driveModifiedTime,
            sport = sport,
            startTimeIso = ISO_SECONDS.format(Instant.ofEpochMilli(t0)),
            totalElapsedSec = samples[n - 1].elapsedSec,
            totalMovingSec = totalMovingSec,
            totalDistanceM = lastDist,
            deviceHint = raw.deviceHint,
            isIndoor = noGps || sport == ActivitySport.TREADMILL
        )
        return ActivityParseResult.Success(NormalizedSession(meta, samples, coverage, warnings.toList()))
    }

    /** JS `Math.round` for non-negative inputs (floor(x + 0.5)). */
    private fun signRoundPositive(v: Double): Int = floor(v + 0.5).toInt()
}
