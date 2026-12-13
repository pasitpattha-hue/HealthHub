package com.example.curve

import com.example.data.health.CurveSummary
import com.example.domain.curve.CurveFeatureEngine
import com.example.domain.curve.CurveHeuristicCoach
import com.example.domain.curve.CurveMatching
import com.example.domain.curve.CurveSummaryJson
import com.example.domain.curve.round1
import com.example.domain.curve.signRound
import com.example.ui.theme.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CurveSummaryJsonAndCoachTest {

    private fun hilly(): CurveSummary {
        val pts = ArrayList<SynthPoint>()
        var dist = 0.0
        var alt = 100.0
        for (t in 0 until 3200) {
            val up = (t / 400) % 2 == 0
            pts.add(SynthPoint(t, 150 + (if (up) 12 else 0), 3.0, if (up) 84 else 80, alt, dist))
            dist += 3.0
            alt += if (up) 0.24 else -0.24
        }
        return CurveFeatureEngine.build(CurveFixtures.parseOk(CurveFixtures.buildFit(pts)))
    }

    @Test
    fun signAwareRoundingMatchesTheSharedSpec() {
        assertEquals(3.0, signRound(2.5), 0.0)
        assertEquals(-3.0, signRound(-2.5), 0.0)   // JS Math.round(-2.5) would give -2
        assertEquals(-2.0, signRound(-2.4), 0.0)
        assertEquals(0.0, signRound(-0.2), 0.0)
        assertEquals(1.3, round1(1.25), 1e-12)
        assertEquals(-1.3, round1(-1.25), 1e-12)
    }

    @Test
    fun numbersPrintLikeJsonStringify() {
        assertEquals("100", CurveSummaryJson.num(100.0))
        assertEquals("0", CurveSummaryJson.num(-0.0))
        assertEquals("5.56", CurveSummaryJson.num(5.56))
        assertEquals("-21.4", CurveSummaryJson.num(-21.4))
        assertEquals("null", CurveSummaryJson.num(null as Double?))
        assertEquals("0.01", CurveSummaryJson.num(0.01))
    }

    @Test
    fun jsonHasStableKeyOrderAndAlwaysEmitsNulls() {
        val json = CurveSummaryJson.toJson(hilly())
        val order = listOf(
            "\"schema\"", "\"session\"", "\"sport\"", "\"indoor\"", "\"startIso\"", "\"movingSec\"", "\"elapsedSec\"",
            "\"distM\"", "\"avgPace\"", "\"avgHr\"", "\"maxHr\"", "\"avgCad\"", "\"gainM\"", "\"lossM\"", "\"coverage\"",
            "\"splits\"", "\"cardiacDrift\"", "\"terrain\"", "\"cadenceDecay\"", "\"overstride\"", "\"hrRecovery60s\"", "\"flags\""
        )
        var last = -1
        for (k in order) {
            val i = json.indexOf(k)
            assertTrue("missing/out of order $k", i > last)
            last = i
        }
        assertTrue(json.startsWith("{\"schema\":\"hh.curve.v1\",\"session\":{\"sport\":\"running\""))
        assertFalse("no pretty printing", json.contains("\n") || json.contains(": "))
        // privacy: no GPS / file names / device ids
        assertFalse(json.contains("\"lat\"")); assertFalse(json.contains("\"lon\"")); assertFalse(json.contains("fileName")); assertFalse(json.contains("fit:"))
    }

    @Test
    fun jsonIsDeterministicAndBoundedForLongSessions() {
        val pts = CurveFixtures.points(17000, speed = { 3.4 })
        val summary = CurveFeatureEngine.build(CurveFixtures.parseOk(CurveFixtures.buildFit(pts)))
        val a = CurveSummaryJson.toJson(summary)
        assertEquals(a, CurveSummaryJson.toJson(summary))
        assertTrue("split count ${summary.splits.size}", summary.splits.size <= 60)
        assertTrue("size ${a.length}", a.length < 9000)
    }

    @Test
    fun offlineCoachIsDeterministicAndBilingual() {
        val s = hilly()
        val at = "2026-12-13T00:00:00Z"
        val th1 = CurveHeuristicCoach.critique(s, AppLanguage.TH, at)
        val th2 = CurveHeuristicCoach.critique(s, AppLanguage.TH, at)
        assertEquals(th1, th2)
        assertEquals("offline", th1.source)
        assertTrue(th1.headlineTh.any { it in '\u0E00'..'\u0E7F' })
        assertTrue(th1.recommendationsTh.size in 1..3)
        assertTrue(th1.fatigueTh.contains("ไม่ใช่คำแนะนำทางการแพทย์"))

        val en = CurveHeuristicCoach.critique(s, AppLanguage.EN, at)
        assertFalse(en.headlineTh.any { it in '\u0E00'..'\u0E7F' })
        assertTrue(en.fatigueTh.contains("not medical advice"))
        assertTrue(en.recommendationsTh.size in 1..3)
    }

    @Test
    fun offlineCoachExplainsUnavailableMetrics() {
        val short = CurveFeatureEngine.build(CurveFixtures.parseOk(CurveFixtures.buildFit(CurveFixtures.points(480))))
        val c = CurveHeuristicCoach.critique(short, AppLanguage.EN, "2026-12-13T00:00:00Z")
        assertTrue(c.fatigueTh.contains("unavailable"))
    }

    @Test
    fun curveMatchesWorkoutByBangkokDateAndDistance() {
        // 2026-12-13T23:10:00Z == 2026-12-14 06:10 in Asia/Bangkok
        assertTrue(CurveMatching.matchesWorkout("2026-12-13T23:10:00Z", 14210, "2026-12-14", 14.5))
        assertFalse(CurveMatching.matchesWorkout("2026-12-13T23:10:00Z", 14210, "2026-12-13", 14.2))
        assertFalse(CurveMatching.matchesWorkout("2026-12-13T23:10:00Z", 14210, "2026-12-14", 20.0))
        assertTrue(CurveMatching.matchesWorkout("2026-12-13T23:10:00Z", null, "2026-12-14", 20.0))
    }
}
