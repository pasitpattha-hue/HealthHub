package com.example.domain.curve

import com.example.data.health.ActivitySport
import com.example.data.health.CadenceDecayInfo
import com.example.data.health.CardiacDriftInfo
import com.example.data.health.ChannelCoverage
import com.example.data.health.ChartPoint
import com.example.data.health.CurveCritique
import com.example.data.health.CurveSessionInfo
import com.example.data.health.CurveSplit
import com.example.data.health.CurveSummary
import com.example.data.health.HrRecoveryInfo
import com.example.data.health.MetricStatus
import com.example.data.health.OverstrideInfo
import com.example.data.health.TerrainBucket
import com.example.data.health.TerrainInfo
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal

/**
 * Stable-key-order serialization of the compact `hh.curve.v1` contract.
 *
 * [toJson] is hand-written (no org.json) so it is deterministic and unit-testable on a plain JVM:
 * keys follow the declared interface order, `null` is always emitted, numbers print like
 * `JSON.stringify` (integral doubles without ".0"). Values are already rounded by
 * [CurveFeatureEngine] using the sign-aware helper shared with the TS engine.
 * [fromJson] (cache restore) uses org.json and therefore needs Android/Robolectric.
 */
object CurveSummaryJson {

    /** JS-compatible number formatting (`-0` -> `0`, `100.0` -> `100`). */
    fun num(v: Double?): String {
        if (v == null || v.isNaN() || v.isInfinite()) return "null"
        if (v == 0.0) return "0"
        if (v == Math.rint(v) && Math.abs(v) < 1e15) return v.toLong().toString()
        return BigDecimal.valueOf(v).stripTrailingZeros().toPlainString()
    }

    private fun num(v: Int?): String = v?.toString() ?: "null"

    fun quote(s: String): String {
        val sb = StringBuilder(s.length + 2)
        sb.append('"')
        for (c in s) {
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                else -> if (c < ' ') sb.append(String.format("\\u%04x", c.code)) else sb.append(c)
            }
        }
        sb.append('"')
        return sb.toString()
    }

    private fun coverageJson(c: ChannelCoverage): String =
        "{\"hrPct\":${num(c.hrPct)},\"speedPct\":${num(c.speedPct)},\"cadencePct\":${num(c.cadencePct)}," +
            "\"altitudePct\":${num(c.altitudePct)},\"distancePct\":${num(c.distancePct)}}"

    private fun sessionJson(s: CurveSessionInfo): String =
        "{\"sport\":${quote(s.sport.wire)},\"indoor\":${s.indoor},\"startIso\":${quote(s.startIso)}," +
            "\"movingSec\":${s.movingSec},\"elapsedSec\":${s.elapsedSec},\"distM\":${num(s.distM)}," +
            "\"avgPace\":${num(s.avgPace)},\"avgHr\":${num(s.avgHr)},\"maxHr\":${num(s.maxHr)}," +
            "\"avgCad\":${num(s.avgCad)},\"gainM\":${num(s.gainM)},\"lossM\":${num(s.lossM)}," +
            "\"coverage\":${coverageJson(s.coverage)}}"

    private fun splitJson(x: CurveSplit): String =
        "{\"i\":${x.i},\"kind\":${quote(x.kind)},\"partial\":${x.partial},\"distM\":${num(x.distM)}," +
            "\"durSec\":${x.durSec},\"pace\":${num(x.pace)},\"hr\":${num(x.hr)},\"cad\":${num(x.cad)}," +
            "\"gainM\":${x.gainM},\"lossM\":${x.lossM},\"gradePct\":${num(x.gradePct)}}"

    private fun bucketJson(b: TerrainBucket?): String =
        if (b == null) "null" else
            "{\"sec\":${b.sec},\"pctTime\":${num(b.pctTime)},\"distM\":${num(b.distM)},\"pace\":${num(b.pace)}," +
                "\"hr\":${num(b.hr)},\"cad\":${num(b.cad)},\"gradePct\":${num(b.gradePct)}}"

    private fun driftJson(d: CardiacDriftInfo): String =
        "{\"pct\":${num(d.pct)},\"status\":${quote(d.status.wire)},\"ef1\":${num(d.ef1)},\"ef2\":${num(d.ef2)}," +
            "\"terrainConfounded\":${d.terrainConfounded}}"

    private fun terrainJson(t: TerrainInfo): String =
        "{\"status\":${quote(t.status.wire)},\"up\":${bucketJson(t.up)},\"flat\":${bucketJson(t.flat)}," +
            "\"down\":${bucketJson(t.down)}}"

    private fun overstrideJson(o: OverstrideInfo): String =
        "{\"status\":${quote(o.status.wire)},\"flag\":${o.flag},\"downCad\":${num(o.downCad)}," +
            "\"flatCad\":${num(o.flatCad)},\"downStrideM\":${num(o.downStrideM)},\"flatStrideM\":${num(o.flatStrideM)}}"

    private fun cadenceJson(c: CadenceDecayInfo): String =
        "{\"pct\":${num(c.pct)},\"status\":${quote(c.status.wire)},\"first20\":${num(c.first20)}," +
            "\"last20\":${num(c.last20)},\"overstride\":${overstrideJson(c.overstride)}}"

    /**
     * Key order mirrors the TS engine's actual output (parity gate): when a peak was found the object is
     * `{dropBpm,status,hrAt60,peakHr,peakAtSec,postPeakSec}`; the "no peak" object keeps the declared order.
     */
    private fun recoveryJson(r: HrRecoveryInfo): String =
        if (r.peakHr != null) {
            "{\"dropBpm\":${num(r.dropBpm)},\"status\":${quote(r.status.wire)},\"hrAt60\":${num(r.hrAt60)}," +
                "\"peakHr\":${num(r.peakHr)},\"peakAtSec\":${num(r.peakAtSec)},\"postPeakSec\":${r.postPeakSec}}"
        } else {
            "{\"dropBpm\":${num(r.dropBpm)},\"status\":${quote(r.status.wire)},\"peakHr\":null," +
                "\"peakAtSec\":null,\"hrAt60\":null,\"postPeakSec\":${r.postPeakSec}}"
        }

    fun toJson(s: CurveSummary): String = buildString {
        append("{\"schema\":").append(quote(s.schema))
        append(",\"session\":").append(sessionJson(s.session))
        append(",\"splits\":[").append(s.splits.joinToString(",") { splitJson(it) }).append(']')
        append(",\"cardiacDrift\":").append(driftJson(s.cardiacDrift))
        append(",\"terrain\":").append(terrainJson(s.terrain))
        append(",\"cadenceDecay\":").append(cadenceJson(s.cadenceDecay))
        append(",\"hrRecovery60s\":").append(recoveryJson(s.hrRecovery60s))
        append(",\"flags\":[").append(s.flags.joinToString(",") { quote(it) }).append("]}")
    }

    // ---------------- restore (org.json) ----------------

    private fun JSONObject.dbl(k: String): Double? = if (isNull(k) || !has(k)) null else optDouble(k).takeIf { !it.isNaN() }
    private fun JSONObject.int(k: String): Int? = if (isNull(k) || !has(k)) null else optInt(k)

    private fun bucketFrom(o: JSONObject?): TerrainBucket? = o?.let {
        TerrainBucket(it.optInt("sec"), it.optDouble("pctTime"), it.int("distM"), it.dbl("pace"), it.int("hr"), it.int("cad"), it.dbl("gradePct"))
    }

    fun fromJson(raw: String): CurveSummary? = runCatching { fromObject(JSONObject(raw)) }.getOrNull()

    fun fromObject(o: JSONObject): CurveSummary? {
        if (o.optString("schema") != "hh.curve.v1") return null
        val se = o.getJSONObject("session")
        val cv = se.getJSONObject("coverage")
        val splits = o.getJSONArray("splits").let { arr ->
            List(arr.length()) { idx ->
                val x = arr.getJSONObject(idx)
                CurveSplit(
                    i = x.getInt("i"), kind = x.getString("kind"), partial = x.getBoolean("partial"),
                    distM = x.int("distM"), durSec = x.getInt("durSec"), pace = x.dbl("pace"),
                    hr = x.int("hr"), cad = x.int("cad"), gainM = x.getInt("gainM"), lossM = x.getInt("lossM"),
                    gradePct = x.dbl("gradePct")
                )
            }
        }
        val d = o.getJSONObject("cardiacDrift")
        val t = o.getJSONObject("terrain")
        val c = o.getJSONObject("cadenceDecay")
        val ov = c.getJSONObject("overstride")
        val r = o.getJSONObject("hrRecovery60s")
        val flagsArr = o.getJSONArray("flags")
        return CurveSummary(
            schema = "hh.curve.v1",
            session = CurveSessionInfo(
                sport = ActivitySport.fromWire(se.optString("sport")),
                indoor = se.optBoolean("indoor"),
                startIso = se.optString("startIso"),
                movingSec = se.optInt("movingSec"),
                elapsedSec = se.optInt("elapsedSec"),
                distM = se.int("distM"), avgPace = se.dbl("avgPace"), avgHr = se.int("avgHr"),
                maxHr = se.int("maxHr"), avgCad = se.int("avgCad"), gainM = se.int("gainM"), lossM = se.int("lossM"),
                coverage = ChannelCoverage(
                    cv.optDouble("hrPct"), cv.optDouble("speedPct"), cv.optDouble("cadencePct"),
                    cv.optDouble("altitudePct"), cv.optDouble("distancePct")
                )
            ),
            splits = splits,
            cardiacDrift = CardiacDriftInfo(
                d.dbl("pct"), MetricStatus.fromWire(d.optString("status")), d.dbl("ef1"), d.dbl("ef2"),
                d.optBoolean("terrainConfounded")
            ),
            terrain = TerrainInfo(
                MetricStatus.fromWire(t.optString("status")),
                bucketFrom(t.optJSONObject("up")), bucketFrom(t.optJSONObject("flat")), bucketFrom(t.optJSONObject("down"))
            ),
            cadenceDecay = CadenceDecayInfo(
                c.dbl("pct"), MetricStatus.fromWire(c.optString("status")), c.int("first20"), c.int("last20"),
                OverstrideInfo(
                    MetricStatus.fromWire(ov.optString("status")), ov.optBoolean("flag"),
                    ov.int("downCad"), ov.int("flatCad"), ov.dbl("downStrideM"), ov.dbl("flatStrideM")
                )
            ),
            hrRecovery60s = HrRecoveryInfo(
                r.int("dropBpm"), MetricStatus.fromWire(r.optString("status")), r.int("peakHr"),
                r.int("peakAtSec"), r.int("hrAt60"), r.optInt("postPeakSec")
            ),
            flags = List(flagsArr.length()) { flagsArr.getString(it) }
        )
    }

    // ---------------- chart + critique (cache helpers) ----------------

    fun chartToJson(points: List<ChartPoint>): String =
        points.joinToString(",", "[", "]") {
            "[${num(it.t)},${num(it.dKm)},${num(it.hr)},${num(it.pace)},${num(it.cad)},${num(it.alt)},${num(it.grade)}]"
        }

    fun chartFromJson(arr: JSONArray?): List<ChartPoint>? {
        if (arr == null) return null
        return runCatching {
            List(arr.length()) { i ->
                val a = arr.getJSONArray(i)
                fun d(ix: Int): Double? = if (a.isNull(ix)) null else a.getDouble(ix)
                fun n(ix: Int): Int? = if (a.isNull(ix)) null else a.getInt(ix)
                ChartPoint(a.getDouble(0), d(1), n(2), d(3), n(4), d(5), d(6))
            }
        }.getOrNull()
    }

    fun critiqueToJson(c: CurveCritique): String =
        "{\"source\":${quote(c.source)},\"model\":${c.model?.let { quote(it) } ?: "null"}," +
            "\"headlineTh\":${quote(c.headlineTh)},\"pacingTh\":${quote(c.pacingTh)},\"terrainTh\":${quote(c.terrainTh)}," +
            "\"fatigueTh\":${quote(c.fatigueTh)},\"recommendationsTh\":${c.recommendationsTh.joinToString(",", "[", "]") { quote(it) }}," +
            "\"createdAtIso\":${quote(c.createdAtIso)},\"aiIncomplete\":${c.aiIncomplete}}"

    fun critiqueFromObject(o: JSONObject?): CurveCritique? {
        if (o == null) return null
        return runCatching {
            val recs = o.getJSONArray("recommendationsTh")
            CurveCritique(
                source = o.getString("source"),
                model = if (o.isNull("model")) null else o.optString("model"),
                headlineTh = o.getString("headlineTh"),
                pacingTh = o.getString("pacingTh"),
                terrainTh = o.getString("terrainTh"),
                fatigueTh = o.getString("fatigueTh"),
                recommendationsTh = List(recs.length()) { recs.getString(it) },
                createdAtIso = o.getString("createdAtIso"),
                aiIncomplete = o.optBoolean("aiIncomplete", false)
            )
        }.getOrNull()
    }
}
