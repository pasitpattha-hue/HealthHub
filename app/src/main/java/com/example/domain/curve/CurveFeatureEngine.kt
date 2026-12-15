package com.example.domain.curve

import com.example.data.health.CadenceDecayInfo
import com.example.data.health.CardiacDriftInfo
import com.example.data.health.ChartPoint
import com.example.data.health.CurveSessionInfo
import com.example.data.health.CurveSplit
import com.example.data.health.CurveSummary
import com.example.data.health.HrRecoveryInfo
import com.example.data.health.MetricStatus
import com.example.data.health.NormalizedSession
import com.example.data.health.OverstrideInfo
import com.example.data.health.TelemetrySample
import com.example.data.health.TerrainBucket
import com.example.data.health.TerrainInfo
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** All tunables in one place. Mirrors CURVE_CONSTANTS in desktop/src/utils/curveEngine.ts 1:1. */
@Suppress("ClassName")
object CURVE_CONSTANTS {
    const val PAUSE_GAP_SEC = 10
    const val MAX_WEIGHT_SEC = 5
    const val MIN_SPEED_MPS = 0.5
    const val ALT_MEDIAN_WINDOW = 5
    const val GRADE_HALF_WINDOW_M = 25
    const val GRADE_MIN_RUN_M = 10
    const val GRADE_CLAMP_PCT = 45
    const val ELEV_HYSTERESIS_M = 3
    const val UPHILL_PCT = 3
    const val DOWNHILL_PCT = -3
    const val KM_SPLIT_MIN_TOTAL_M = 2000
    const val KM_SPLIT_MIN_DIST_COVERAGE = 80
    const val PARTIAL_SPLIT_MIN_M = 200
    const val MAX_SPLITS = 60
    const val DRIFT_WARMUP_MAX_SEC = 600
    const val DRIFT_WARMUP_FRAC = 0.1
    const val DRIFT_MIN_SEC = 1200
    const val MIN_COVERAGE_PCT = 60
    const val DRIFT_TERRAIN_CONFOUND_M = 50
    const val CADENCE_MIN_SESSION_SEC = 600
    const val CADENCE_MIN_SPEED_MPS = 1.0
    const val OVERSTRIDE_MIN_DOWNHILL_SEC = 120
    const val OVERSTRIDE_CAD_DROP_PCT = 3
    const val OVERSTRIDE_STRIDE_GAIN_PCT = 10
    const val PEAK_SMOOTH_SEC = 5
    const val RECOVERY_SEC = 60
    const val RECOVERY_WINDOW_HALF_SEC = 5
    const val TERRAIN_MIN_BUCKET_SEC = 30
    const val SPLIT_POSITIVE_PCT = 3
    const val LATE_FADE_PCT = 8
    const val PEAK_NEAR_END_SEC = 120
    const val CHART_MAX_POINTS_DESKTOP = 600
    const val CHART_MAX_POINTS_ANDROID = 300
}

/** Pure curve feature engine. Port of desktop/src/utils/curveEngine.ts (no android.* imports). */
object CurveFeatureEngine {

    private const val K_MIN_COV = CURVE_CONSTANTS.MIN_COVERAGE_PCT

    private fun r0(v: Double): Double = signRound(v)
    private fun r1(v: Double): Double = signRound(v * 10) / 10
    private fun r2(v: Double): Double = signRound(v * 100) / 100
    private fun ri(v: Double): Int = signRound(v).toInt()

    private class Prepared(
        val s: List<TelemetrySample>,
        val n: Int,
        val w: DoubleArray,
        val altS: Array<Double?>,
        val grade: Array<Double?>,
        val totalMoving: Double
    )

    private fun medianOf(a: List<Double>): Double {
        val s = a.sorted()
        val m = s.size shr 1
        return if (s.size % 2 == 1) s[m] else (s[m - 1] + s[m]) / 2
    }

    private fun prepare(session: NormalizedSession): Prepared {
        val s = session.samples
        val n = s.size
        val w = SessionNormalizer.sampleWeights(
            LongArray(n) { s[it].timestampMs },
            IntArray(n) { s[it].segment }
        )
        val altS = arrayOfNulls<Double>(n)
        val half = CURVE_CONSTANTS.ALT_MEDIAN_WINDOW shr 1
        for (i in 0 until n) {
            val vals = ArrayList<Double>(5)
            for (j in max(0, i - half)..min(n - 1, i + half)) {
                if (s[j].segment != s[i].segment) continue
                val a = s[j].altitudeM
                if (a != null) vals.add(a)
            }
            altS[i] = if (vals.size >= 3) medianOf(vals) else null
        }
        val grade = arrayOfNulls<Double>(n)
        for (i in 0 until n) {
            val di = s[i].distanceM ?: continue
            var j = -1
            var a = i
            while (a >= 0) {
                if (s[a].segment != s[i].segment) break
                val da = s[a].distanceM
                if (da != null && di - da >= CURVE_CONSTANTS.GRADE_HALF_WINDOW_M) { j = a; break }
                a--
            }
            var k = -1
            var b = i
            while (b < n) {
                if (s[b].segment != s[i].segment) break
                val db = s[b].distanceM
                if (db != null && db - di >= CURVE_CONSTANTS.GRADE_HALF_WINDOW_M) { k = b; break }
                b++
            }
            if (j < 0 || k < 0) continue
            val dj = s[j].distanceM!!
            val dk = s[k].distanceM!!
            val aj = altS[j]
            val ak = altS[k]
            if (aj == null || ak == null || dk - dj < CURVE_CONSTANTS.GRADE_MIN_RUN_M) continue
            var g = (ak - aj) / (dk - dj) * 100
            g = max(-CURVE_CONSTANTS.GRADE_CLAMP_PCT.toDouble(), min(CURVE_CONSTANTS.GRADE_CLAMP_PCT.toDouble(), g))
            grade[i] = g
        }
        return Prepared(s, n, w, altS, grade, if (n > 0) s[n - 1].movingSec else 0.0)
    }

    private inline fun wmean(p: Prepared, idx: List<Int>, f: (Int) -> Double?): Double? {
        var sw = 0.0
        var sv = 0.0
        for (i in idx) {
            val v = f(i) ?: continue
            sw += p.w[i]
            sv += p.w[i] * v
        }
        return if (sw > 0) sv / sw else null
    }

    private inline fun covOf(p: Prepared, idx: List<Int>, f: (Int) -> Boolean): Double {
        var all = 0.0
        var ok = 0.0
        for (i in idx) {
            all += p.w[i]
            if (f(i)) ok += p.w[i]
        }
        return if (all > 0) ok / all * 100 else 0.0
    }

    private fun hysteresis(p: Prepared, idx: List<Int>): Pair<Double, Double> {
        var gain = 0.0
        var loss = 0.0
        var anchor: Double? = null
        var seg = -1
        for (i in idx) {
            if (p.s[i].segment != seg) {
                seg = p.s[i].segment
                anchor = null
            }
            val a = p.altS[i] ?: continue
            val an = anchor
            if (an == null) { anchor = a; continue }
            val d = a - an
            if (d >= CURVE_CONSTANTS.ELEV_HYSTERESIS_M) {
                gain += d; anchor = a
            } else if (d <= -CURVE_CONSTANTS.ELEV_HYSTERESIS_M) {
                loss += -d; anchor = a
            }
        }
        return gain to loss
    }

    private fun range(a: Int, b: Int): List<Int> = (a until b).toList()

    // ---------------- splits ----------------

    private fun movingAtDistance(p: Prepared, x: Double): Double {
        var prev = -1
        for (i in 0 until p.n) {
            val d = p.s[i].distanceM ?: continue
            if (d >= x) {
                if (prev < 0) return p.s[i].movingSec
                val dp = p.s[prev].distanceM!!
                if (d == dp) return p.s[i].movingSec
                val f = (x - dp) / (d - dp)
                return p.s[prev].movingSec + f * (p.s[i].movingSec - p.s[prev].movingSec)
            }
            prev = i
        }
        return p.totalMoving
    }

    private fun splitStats(
        p: Prepared, idx: List<Int>, i: Int, kind: String, partial: Boolean, distM: Double?, durSec: Double
    ): CurveSplit {
        val hrCov = covOf(p, idx) { p.s[it].hr != null }
        val cadCov = covOf(p, idx) { p.s[it].cadenceSpm != null }
        val hr = if (hrCov >= K_MIN_COV) wmean(p, idx) { p.s[it].hr?.toDouble() } else null
        val cad = if (cadCov >= K_MIN_COV) wmean(p, idx) { p.s[it].cadenceSpm?.toDouble() } else null
        val g = wmean(p, idx) { p.grade[it] }
        val h = hysteresis(p, idx)
        val pace = if (distM != null && distM >= 50 && durSec > 0) durSec / 60 / (distM / 1000) else null
        return CurveSplit(
            i = i,
            kind = kind,
            partial = partial,
            distM = distM?.let { ri(it) },
            durSec = ri(durSec),
            pace = pace?.let { r2(it) },
            hr = hr?.let { ri(it) },
            cad = cad?.let { ri(it) },
            gainM = ri(h.first),
            lossM = ri(h.second),
            gradePct = g?.let { r1(it) }
        )
    }

    private class SplitResult(val splits: List<CurveSplit>, val flags: List<String>)

    private fun buildSplits(session: NormalizedSession, p: Prepared): SplitResult {
        val cov = session.coverage
        val total = session.meta.totalDistanceM
        val kmMode = total != null &&
            total >= CURVE_CONSTANTS.KM_SPLIT_MIN_TOTAL_M &&
            cov.distancePct >= CURVE_CONSTANTS.KM_SPLIT_MIN_DIST_COVERAGE &&
            !(session.meta.isIndoor && cov.speedPct < K_MIN_COV)
        val flags = ArrayList<String>()
        val splits = ArrayList<CurveSplit>()
        var first: Double? = null
        var second: Double? = null

        if (kmMode && total != null) {
            val steps = intArrayOf(1, 2, 5, 10, 25, 50, 100)
            var nStep = 1
            for (st in steps) {
                nStep = st
                if (ceil(total / 1000 / st) <= CURVE_CONSTANTS.MAX_SPLITS) break
            }
            val len = 1000.0 * nStep
            val full = floor(total / len).toInt()
            val rem = total - full * len
            val hasPartial = rem >= CURVE_CONSTANTS.PARTIAL_SPLIT_MIN_M || full == 0
            val count = full + (if (hasPartial) 1 else 0)
            val buckets = List(count) { ArrayList<Int>() }
            var cur = 0
            for (i in 0 until p.n) {
                val d = p.s[i].distanceM
                if (d != null) cur = min(floor(d / len).toInt(), count - 1)
                buckets[cur].add(i)
            }
            for (k in 0 until count) {
                val startD = k * len
                val isLast = k == count - 1
                val endD = if (isLast) total else (k + 1) * len
                val t0 = movingAtDistance(p, startD)
                val t1 = if (isLast) p.totalMoving else movingAtDistance(p, endD)
                val partial = hasPartial && isLast && rem < len && full > 0
                splits.add(splitStats(p, buckets[k], k + 1, "km", partial, endD - startD, t1 - t0))
            }
            val th = movingAtDistance(p, total / 2)
            first = th / 60 / (total / 2 / 1000)
            second = (p.totalMoving - th) / 60 / (total / 2 / 1000)
        } else {
            val tt = p.totalMoving
            val buckets = List(4) { ArrayList<Int>() }
            for (i in 0 until p.n) {
                val q = min(3, floor(p.s[i].movingSec / (if (tt == 0.0) 1.0 else tt) * 4).toInt())
                buckets[q].add(i)
            }
            val distOk = cov.distancePct >= K_MIN_COV
            for (q in 0 until 4) {
                var distM: Double? = null
                if (distOk) {
                    val ds = buckets[q].mapNotNull { p.s[it].distanceM }
                    if (ds.size >= 2) distM = ds[ds.size - 1] - ds[0]
                    else if (ds.size == 1) distM = 0.0
                }
                splits.add(splitStats(p, buckets[q], q + 1, "quarter", false, distM, tt / 4))
            }
            val half1 = buckets[0] + buckets[1]
            val half2 = buckets[2] + buckets[3]
            val sp1 = if (covOf(p, half1) { p.s[it].speedMps != null } >= K_MIN_COV) wmean(p, half1) { p.s[it].speedMps } else null
            val sp2 = if (covOf(p, half2) { p.s[it].speedMps != null } >= K_MIN_COV) wmean(p, half2) { p.s[it].speedMps } else null
            if (sp1 != null && sp1 != 0.0 && sp2 != null && sp2 != 0.0 &&
                sp1 >= CURVE_CONSTANTS.MIN_SPEED_MPS && sp2 >= CURVE_CONSTANTS.MIN_SPEED_MPS
            ) {
                first = 1000 / sp1 / 60
                second = 1000 / sp2 / 60
            }
        }

        if (first != null && second != null && first > 0) {
            val ratio = (second - first) / first
            if (ratio > CURVE_CONSTANTS.SPLIT_POSITIVE_PCT / 100.0) flags.add("positive_split")
            else if (ratio < -CURVE_CONSTANTS.SPLIT_POSITIVE_PCT / 100.0) flags.add("negative_split")
        }
        val paces = splits.filter { !it.partial && it.pace != null }.map { it.pace!! }
        val lastFull = splits.lastOrNull { !it.partial && it.pace != null }
        if (paces.size >= 4 && lastFull?.pace != null) {
            val med = medianOf(paces)
            if (lastFull.pace > med * (1 + CURVE_CONSTANTS.LATE_FADE_PCT / 100.0)) flags.add("late_fade")
        }
        return SplitResult(splits, flags)
    }

    // ---------------- builders ----------------

    private fun netElev(p: Prepared, idx: List<Int>): Double? {
        var firstV: Double? = null
        var lastV: Double? = null
        for (i in idx) {
            val a = p.altS[i] ?: continue
            if (firstV == null) firstV = a
            lastV = a
        }
        return if (firstV == null || lastV == null) null else lastV - firstV
    }

    private fun emptyDrift(status: MetricStatus) = CardiacDriftInfo(null, status, null, null, false)

    private fun buildDrift(session: NormalizedSession, p: Prepared): CardiacDriftInfo {
        val tt = p.totalMoving
        val warm = min(CURVE_CONSTANTS.DRIFT_WARMUP_MAX_SEC.toDouble(), CURVE_CONSTANTS.DRIFT_WARMUP_FRAC * tt)
        val winDur = tt - warm
        if (winDur < CURVE_CONSTANTS.DRIFT_MIN_SEC) return emptyDrift(MetricStatus.TOO_SHORT)
        val mid = warm + winDur / 2
        val h1 = ArrayList<Int>()
        val h2 = ArrayList<Int>()
        for (i in 0 until p.n) {
            val m = p.s[i].movingSec
            if (m <= warm) continue
            if (m <= mid) h1.add(i) else h2.add(i)
        }
        fun isPair(i: Int): Boolean {
            val sp = p.s[i].speedMps
            return p.s[i].hr != null && sp != null && sp >= CURVE_CONSTANTS.MIN_SPEED_MPS
        }
        val ef = ArrayList<Double>(2)
        for (half in listOf(h1, h2)) {
            val c = covOf(p, half) { isPair(it) }
            if (c < K_MIN_COV) {
                val hrC = covOf(p, half) { p.s[it].hr != null }
                return emptyDrift(if (hrC < K_MIN_COV) MetricStatus.INSUFFICIENT_HR else MetricStatus.INSUFFICIENT_SPEED)
            }
            var num = 0.0
            var den = 0.0
            for (i in half) {
                if (!isPair(i)) continue
                num += p.w[i] * p.s[i].speedMps!!
                den += p.w[i] * p.s[i].hr!!
            }
            ef.add(if (den > 0) num / den else 0.0)
        }
        val e1 = ef[0]
        val e2 = ef[1]
        if (!(e1 > 0) || !e1.isFinite()) return emptyDrift(MetricStatus.ZERO_BASELINE)
        val pct = (e1 - e2) / e1 * 100
        var confounded = false
        if (session.coverage.altitudePct >= K_MIN_COV) {
            val n1 = netElev(p, h1)
            val n2 = netElev(p, h2)
            confounded = n1 != null && n2 != null && abs(n2 - n1) > CURVE_CONSTANTS.DRIFT_TERRAIN_CONFOUND_M
        }
        return CardiacDriftInfo(r1(pct), MetricStatus.OK, r2(e1 * 1000), r2(e2 * 1000), confounded)
    }

    private class TerrainResult(val out: TerrainInfo, val up: List<Int>, val flat: List<Int>, val down: List<Int>)

    private fun buildTerrain(session: NormalizedSession, p: Prepared): TerrainResult {
        val up = ArrayList<Int>()
        val flat = ArrayList<Int>()
        val down = ArrayList<Int>()
        fun none(status: MetricStatus) = TerrainResult(TerrainInfo(status, null, null, null), up, flat, down)
        if (session.coverage.altitudePct < K_MIN_COV) return none(MetricStatus.NO_ALTITUDE)
        if (session.coverage.distancePct < K_MIN_COV) return none(MetricStatus.NO_DISTANCE)
        var gradedSec = 0.0
        for (i in 0 until p.n) {
            val g = p.grade[i] ?: continue
            when {
                g > CURVE_CONSTANTS.UPHILL_PCT -> up.add(i)
                g < CURVE_CONSTANTS.DOWNHILL_PCT -> down.add(i)
                else -> flat.add(i)
            }
            gradedSec += p.w[i]
        }
        fun mk(ids: List<Int>): TerrainBucket? {
            var sec = 0.0
            var dist = 0.0
            for (i in ids) {
                sec += p.w[i]
                val sp = p.s[i].speedMps
                if (sp != null) dist += sp * p.w[i]
            }
            if (sec < CURVE_CONSTANTS.TERRAIN_MIN_BUCKET_SEC) return null
            val hr = wmean(p, ids) { p.s[it].hr?.toDouble() }
            val cad = wmean(p, ids) { p.s[it].cadenceSpm?.toDouble() }
            val gr = wmean(p, ids) { p.grade[it] }
            return TerrainBucket(
                sec = ri(sec),
                pctTime = r1(sec / (if (gradedSec == 0.0) 1.0 else gradedSec) * 100),
                distM = ri(dist),
                pace = if (dist > 0) r2(sec / 60 / (dist / 1000)) else null,
                hr = hr?.let { ri(it) },
                cad = cad?.let { ri(it) },
                gradePct = gr?.let { r1(it) }
            )
        }
        return TerrainResult(TerrainInfo(MetricStatus.OK, mk(up), mk(flat), mk(down)), up, flat, down)
    }

    private fun ov(status: MetricStatus) = OverstrideInfo(status, false, null, null, null, null)

    private fun buildCadence(p: Prepared, terrain: TerrainResult, speedAvail: Boolean): CadenceDecayInfo {
        val tt = p.totalMoving
        fun elig(i: Int): Boolean {
            val c = p.s[i].cadenceSpm
            val sp = p.s[i].speedMps
            if (c == null || c <= 0) return false
            // When the speed channel is absent (e.g. treadmill without speed) eligibility needs cadence only.
            return !speedAvail || (sp != null && sp >= CURVE_CONSTANTS.CADENCE_MIN_SPEED_MPS)
        }
        if (tt < CURVE_CONSTANTS.CADENCE_MIN_SESSION_SEC) {
            return CadenceDecayInfo(null, MetricStatus.TOO_SHORT, null, null, ov(MetricStatus.TOO_SHORT))
        }
        val w1 = ArrayList<Int>()
        val w2 = ArrayList<Int>()
        for (i in 0 until p.n) {
            val m = p.s[i].movingSec
            if (m < 0.2 * tt) w1.add(i)
            if (m > 0.8 * tt) w2.add(i)
        }
        var pct: Double? = null
        var status = MetricStatus.OK
        var f20: Int? = null
        var l20: Int? = null
        if (covOf(p, w1) { elig(it) } < K_MIN_COV || covOf(p, w2) { elig(it) } < K_MIN_COV) {
            status = MetricStatus.INSUFFICIENT_CADENCE
        } else {
            val a = wmean(p, w1) { if (elig(it)) p.s[it].cadenceSpm?.toDouble() else null }!!
            val b = wmean(p, w2) { if (elig(it)) p.s[it].cadenceSpm?.toDouble() else null }!!
            pct = r1((a - b) / a * 100)
            f20 = ri(a)
            l20 = ri(b)
        }

        val overstride: OverstrideInfo
        if (terrain.out.status != MetricStatus.OK) {
            overstride = ov(terrain.out.status)
        } else {
            val dIdx = terrain.down.filter { elig(it) }
            val fIdx = terrain.flat.filter { elig(it) }
            fun secOf(ids: List<Int>): Double {
                var s = 0.0
                for (i in ids) s += p.w[i]
                return s
            }
            if (secOf(dIdx) < CURVE_CONSTANTS.OVERSTRIDE_MIN_DOWNHILL_SEC ||
                secOf(fIdx) < CURVE_CONSTANTS.OVERSTRIDE_MIN_DOWNHILL_SEC
            ) {
                overstride = ov(MetricStatus.INSUFFICIENT_CADENCE)
            } else {
                fun cad(ids: List<Int>) = wmean(p, ids) { p.s[it].cadenceSpm?.toDouble() }!!
                fun stride(ids: List<Int>) = wmean(p, ids) {
                    (p.s[it].speedMps ?: 0.0) / (p.s[it].cadenceSpm!!.toDouble() / 60)
                }!!
                val dc = cad(dIdx)
                val fc = cad(fIdx)
                val ds = stride(dIdx)
                val fs = stride(fIdx)
                val flag = dc < fc * (1 - CURVE_CONSTANTS.OVERSTRIDE_CAD_DROP_PCT / 100.0) &&
                    ds > fs * (1 + CURVE_CONSTANTS.OVERSTRIDE_STRIDE_GAIN_PCT / 100.0)
                overstride = OverstrideInfo(MetricStatus.OK, flag, ri(dc), ri(fc), r2(ds), r2(fs))
            }
        }
        return CadenceDecayInfo(pct, status, f20, l20, overstride)
    }

    private class Peak(val i: Int, val value: Double)

    /** 5 s centred time-based rolling mean of hr (with coarse-rate neighbour fallback); returns earliest max. */
    private fun peakIndex(p: Prepared): Peak? {
        var best: Peak? = null
        val half = CURVE_CONSTANTS.PEAK_SMOOTH_SEC / 2.0 * 1000
        var lo = 0
        var hi = 0
        for (i in 0 until p.n) {
            val t = p.s[i].timestampMs
            while (lo < p.n && p.s[lo].timestampMs < t - half) lo++
            if (hi < i) hi = i
            while (hi + 1 < p.n && p.s[hi + 1].timestampMs <= t + half) hi++
            var sum = 0.0
            var c = 0
            if (hi - lo + 1 >= 3) {
                for (j in lo..hi) {
                    val h = p.s[j].hr
                    if (h != null) { sum += h; c++ }
                }
                if (c < 3) continue
            } else {
                for (j in max(0, i - 1)..min(p.n - 1, i + 1)) {
                    if (p.s[j].segment != p.s[i].segment) continue
                    if (abs(p.s[j].timestampMs - t) > 15000L) continue
                    val h = p.s[j].hr
                    if (h != null) { sum += h; c++ }
                }
                if (c < 2) continue
            }
            val v = sum / c
            if (best == null || v > best.value) best = Peak(i, v)
        }
        return best
    }

    private fun emptyRecovery(status: MetricStatus, post: Int = 0) =
        HrRecoveryInfo(null, status, null, null, null, post)

    private fun buildRecovery(session: NormalizedSession, p: Prepared): HrRecoveryInfo {
        if (session.coverage.hrPct < K_MIN_COV) return emptyRecovery(MetricStatus.INSUFFICIENT_HR)
        val pk = peakIndex(p) ?: return emptyRecovery(MetricStatus.INSUFFICIENT_HR)
        val pi = pk.i
        val value = pk.value
        val peakSample = p.s[pi]
        var segEnd = pi
        while (segEnd + 1 < p.n && p.s[segEnd + 1].segment == peakSample.segment) segEnd++
        val last = p.s[p.n - 1]
        var post = last.movingSec - peakSample.movingSec
        val segEndMoving = p.s[segEnd].movingSec - peakSample.movingSec
        if (segEndMoving < CURVE_CONSTANTS.RECOVERY_SEC && segEnd < p.n - 1) {
            post = last.elapsedSec - peakSample.elapsedSec
        }
        val peakHr = ri(value)
        val peakAt = ri(peakSample.movingSec)
        val postI = ri(post)
        if (post < CURVE_CONSTANTS.RECOVERY_SEC) {
            return HrRecoveryInfo(null, MetricStatus.INSUFFICIENT_POST_PEAK, peakHr, peakAt, null, postI)
        }
        val target = peakSample.elapsedSec + CURVE_CONSTANTS.RECOVERY_SEC
        var sum = 0.0
        var cnt = 0
        for (i in pi until p.n) {
            val e = p.s[i].elapsedSec
            if (e > target + CURVE_CONSTANTS.RECOVERY_WINDOW_HALF_SEC) break
            val h = p.s[i].hr
            if (abs(e - target) <= CURVE_CONSTANTS.RECOVERY_WINDOW_HALF_SEC && h != null) { sum += h; cnt++ }
        }
        if (cnt == 0 && p.n > 1 && p.totalMoving / p.n > 2.5) {
            for (i in pi until p.n) {
                val e = p.s[i].elapsedSec
                if (e > target + 10.0) break
                val h = p.s[i].hr
                if (abs(e - target) <= 10.0 && h != null) { sum += h; cnt++ }
            }
        }
        if (cnt == 0) {
            return HrRecoveryInfo(null, MetricStatus.INSUFFICIENT_POST_PEAK, peakHr, peakAt, null, postI)
        }
        val at60 = sum / cnt
        return HrRecoveryInfo(ri(value - at60), MetricStatus.OK, peakHr, peakAt, ri(at60), postI)
    }

    fun build(session: NormalizedSession): CurveSummary {
        val p = prepare(session)
        val m = session.meta
        val cov = session.coverage
        val all = range(0, p.n)
        val splitRes = buildSplits(session, p)
        val drift = buildDrift(session, p)
        val terrain = buildTerrain(session, p)
        val cadence = buildCadence(p, terrain, cov.speedPct >= K_MIN_COV)
        val recovery = buildRecovery(session, p)

        val dist = m.totalDistanceM
        val rawAvgPace = if (dist != null && dist >= 50 && p.totalMoving > 0) p.totalMoving / 60 / (dist / 1000) else null
        val avgPace = if (rawAvgPace != null && rawAvgPace <= 30) rawAvgPace else null
        val avgHr = wmean(p, all) { p.s[it].hr?.toDouble() }
        val avgCad = wmean(p, all) { p.s[it].cadenceSpm?.toDouble() }
        var maxHr: Int? = null
        for (x in p.s) {
            val h = x.hr
            if (h != null && (maxHr == null || h > maxHr)) maxHr = h
        }
        var gain: Int? = null
        var loss: Int? = null
        if (cov.altitudePct >= K_MIN_COV) {
            val h = hysteresis(p, all)
            gain = ri(h.first)
            loss = ri(h.second)
        }

        val flags = ArrayList<String>(splitRes.flags)
        if (cov.hrPct < K_MIN_COV || drift.status == MetricStatus.INSUFFICIENT_HR) flags.add("hr_dropout")
        if (cov.cadencePct < K_MIN_COV || cadence.status == MetricStatus.INSUFFICIENT_CADENCE) flags.add("cadence_dropout")
        if (!m.isIndoor && cov.distancePct < K_MIN_COV) flags.add("gps_dropout")
        if (cov.altitudePct < K_MIN_COV) flags.add("no_altitude")
        if (m.isIndoor) flags.add("indoor")
        if (p.n > 0 && p.s[p.n - 1].segment > 0) flags.add("paused")
        if (drift.terrainConfounded) flags.add("terrain_confounded_drift")
        if (cadence.overstride.flag) flags.add("overstride_downhill")
        if (recovery.peakHr != null && recovery.postPeakSec < CURVE_CONSTANTS.PEAK_NEAR_END_SEC) flags.add("peak_near_end")

        return CurveSummary(
            schema = "hh.curve.v1",
            session = CurveSessionInfo(
                sport = m.sport,
                indoor = m.isIndoor,
                startIso = m.startTimeIso,
                movingSec = ri(p.totalMoving),
                elapsedSec = ri(m.totalElapsedSec),
                distM = dist?.let { ri(it) },
                avgPace = avgPace?.let { r2(it) },
                avgHr = avgHr?.let { ri(it) },
                maxHr = maxHr,
                avgCad = avgCad?.let { ri(it) },
                gainM = gain,
                lossM = loss,
                coverage = cov
            ),
            splits = splitRes.splits,
            cardiacDrift = drift,
            terrain = terrain.out,
            cadenceDecay = cadence,
            hrRecovery60s = recovery,
            flags = flags
        )
    }

    fun downsampleForChart(
        session: NormalizedSession,
        maxPoints: Int = CURVE_CONSTANTS.CHART_MAX_POINTS_ANDROID
    ): List<ChartPoint> {
        val p = prepare(session)
        if (p.n == 0) return emptyList()
        val tt = p.totalMoving
        val bucketSec = max(1.0, ceil(tt / max(1, maxPoints)))
        val peak = if (session.coverage.hrPct >= K_MIN_COV) peakIndex(p) else null
        val groups = HashMap<Int, ArrayList<Int>>()
        for (i in 0 until p.n) {
            val b = floor(p.s[i].movingSec / bucketSec).toInt()
            groups.getOrPut(b) { ArrayList() }.add(i)
        }
        val keys = groups.keys.sorted()
        val out = ArrayList<ChartPoint>()
        var prevSeg = p.s[0].segment
        fun nullPoint(t: Double) = ChartPoint(t, null, null, null, null, null, null)
        for (key in keys) {
            val ids = groups[key]!!
            val t = r0(key * bucketSec + bucketSec / 2)
            val seg0 = p.s[ids[0]].segment
            val spans = ids.any { p.s[it].segment != seg0 }
            if (seg0 != prevSeg && out.isNotEmpty()) out.add(nullPoint(r0(key * bucketSec)))
            prevSeg = p.s[ids[ids.size - 1]].segment
            if (spans) { out.add(nullPoint(t)); continue }
            val hr = wmean(p, ids) { p.s[it].hr?.toDouble() }
            val cad = wmean(p, ids) { p.s[it].cadenceSpm?.toDouble() }
            val alt = wmean(p, ids) { p.s[it].altitudeM }
            val sp = wmean(p, ids) { p.s[it].speedMps }
            val gr = wmean(p, ids) { p.grade[it] }
            var d: Double? = null
            for (i in ids) if (p.s[i].distanceM != null) d = p.s[i].distanceM
            val hasPeak = peak != null && ids.contains(peak.i)
            out.add(
                ChartPoint(
                    t = t,
                    dKm = d?.let { r2(it / 1000) },
                    hr = if (hasPeak && peak != null) ri(peak.value) else hr?.let { ri(it) },
                    pace = if (sp != null && sp >= CURVE_CONSTANTS.MIN_SPEED_MPS && 1000 / sp / 60 <= 30) r2(1000 / sp / 60) else null,
                    cad = cad?.let { ri(it) },
                    alt = alt?.let { r1(it) },
                    grade = gr?.let { r1(it) }
                )
            )
        }
        return out
    }
}
