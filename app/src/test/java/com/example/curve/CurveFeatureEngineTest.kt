package com.example.curve

import com.example.data.health.CurveSummary
import com.example.data.health.MetricStatus
import com.example.data.health.NormalizedSession
import com.example.data.health.ActivitySport
import com.example.domain.curve.CURVE_CONSTANTS
import com.example.domain.curve.CurveFeatureEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CurveFeatureEngineTest {

    private class Piece(val lengthM: Double, val gradePct: Double, val speed: Double, val cadRaw: Int)

    /** Second-by-second points following a terrain profile (alt integrates grade over distance). */
    private fun terrain(pieces: List<Piece>, hr: (Int) -> Int? = { 150 }): List<SynthPoint> {
        val out = ArrayList<SynthPoint>()
        var dist = 0.0
        var alt = 100.0
        var t = 0
        for (p in pieces) {
            var covered = 0.0
            while (covered < p.lengthM) {
                out.add(SynthPoint(t, hr(t), p.speed, p.cadRaw, alt, dist))
                dist += p.speed
                alt += p.speed * p.gradePct / 100.0
                covered += p.speed
                t++
            }
        }
        return out
    }

    private fun summaryOf(pts: List<SynthPoint>, name: String = "x.fit", sport: Int = 1, sub: Int = 0,
                          withAltitude: Boolean = true, events: List<Pair<Int, Int>> = emptyList()): Pair<NormalizedSession, CurveSummary> {
        val s = CurveFixtures.parseOk(CurveFixtures.buildFit(pts, sport = sport, subSport = sub, withAltitude = withAltitude, timerEvents = events), name)
        return s to CurveFeatureEngine.build(s)
    }

    @Test
    fun constantsAreTheDocumentedOnes() {
        assertEquals(10, CURVE_CONSTANTS.PAUSE_GAP_SEC)
        assertEquals(300, CURVE_CONSTANTS.CHART_MAX_POINTS_ANDROID)
        assertEquals(25, CURVE_CONSTANTS.GRADE_HALF_WINDOW_M)
        assertEquals(60, CURVE_CONSTANTS.MAX_SPLITS)
    }

    @Test
    fun flatSteadyRunHasEvenSplitsNoDriftAndFlatTerrainOnly() {
        val (_, s) = summaryOf(CurveFixtures.points(3333))
        assertEquals("hh.curve.v1", s.schema)
        assertEquals(ActivitySport.RUNNING, s.session.sport)
        assertEquals(10, s.splits.size)
        assertTrue(s.splits.all { it.kind == "km" })
        assertEquals(5.56, s.session.avgPace!!, 0.005)
        assertTrue(s.splits.first().pace!! in 5.55..5.57)
        assertEquals(MetricStatus.OK, s.cardiacDrift.status)
        assertEquals(0.0, s.cardiacDrift.pct!!, 0.05)
        assertEquals(0.0, s.cadenceDecay.pct!!, 0.05)
        assertEquals(MetricStatus.OK, s.terrain.status)
        assertNull(s.terrain.up)
        assertNull(s.terrain.down)
        assertNotNull(s.terrain.flat)
        assertEquals(0, s.session.gainM)
        assertEquals(170, s.session.avgCad)
        assertFalse(s.flags.contains("positive_split"))
        assertFalse(s.flags.contains("negative_split"))
    }

    @Test
    fun steepClimbIsDetectedAsUphillWithHigherCostThanFlat() {
        val flat = terrain(listOf(Piece(6000.0, 0.0, 3.0, 85)))
        val climb = terrain(listOf(Piece(3000.0, 0.0, 3.0, 85), Piece(3000.0, 8.0, 2.2, 82)), hr = { if (it < 1000) 150 else 170 })
        val (_, f) = summaryOf(flat)
        val (_, c) = summaryOf(climb)
        assertNull(f.terrain.up)
        val up = c.terrain.up
        assertNotNull(up)
        assertEquals(8.0, up!!.gradePct!!, 0.8)
        assertTrue(up.pace!! > c.terrain.flat!!.pace!!)
        assertTrue(up.hr!! > c.terrain.flat!!.hr!!)
        assertTrue(c.session.gainM!! > 200)
    }

    @Test
    fun cardiacDriftMatchesTheEfficiencyFactorFormula() {
        val pts = CurveFixtures.points(3600, hr = { t -> if (t <= 600) 140 else 140 + (15.0 * (t - 600) / 3000.0).toInt() })
        val (_, s) = summaryOf(pts)
        assertEquals(MetricStatus.OK, s.cardiacDrift.status)
        // warm-up 360 s; HR half means ~142.9 vs ~150.9 => 1 - h1/h2 ~ 5.3 %
        assertEquals(5.3, s.cardiacDrift.pct!!, 0.5)
        assertTrue(s.cardiacDrift.ef1!! > s.cardiacDrift.ef2!!)
        assertFalse(s.cardiacDrift.terrainConfounded)
    }

    @Test
    fun driftIsTooShortForShortSessions() {
        val (_, s) = summaryOf(CurveFixtures.points(480))
        assertEquals(MetricStatus.TOO_SHORT, s.cardiacDrift.status)
        assertNull(s.cardiacDrift.pct)
        assertEquals(MetricStatus.TOO_SHORT, s.cadenceDecay.status)
        assertEquals(4, s.splits.size)
        assertTrue(s.splits.all { it.kind == "quarter" })
    }

    @Test
    fun terrainSplitsOnHillRepeatsAndOverstrideFlag() {
        val pieces = ArrayList<Piece>()
        pieces.add(Piece(400.0, 0.0, 3.0, 85))
        repeat(5) {
            pieces.add(Piece(400.0, 8.0, 2.6, 84))
            pieces.add(Piece(400.0, -8.0, 3.6, 80))
        }
        pieces.add(Piece(400.0, 0.0, 3.0, 85))
        val (_, s) = summaryOf(terrain(pieces))
        assertEquals(MetricStatus.OK, s.terrain.status)
        assertNotNull(s.terrain.up)
        assertNotNull(s.terrain.down)
        assertNotNull(s.terrain.flat)
        assertEquals(160.0, s.session.gainM!!.toDouble(), 14.0)
        assertEquals(160.0, s.session.lossM!!.toDouble(), 14.0)
        assertTrue(s.terrain.up!!.gradePct!! > 3.0)
        assertTrue(s.terrain.down!!.gradePct!! < -3.0)
        assertEquals(MetricStatus.OK, s.cadenceDecay.overstride.status)
        assertTrue("downhill cadence drops and stride grows", s.cadenceDecay.overstride.flag)
        assertTrue(s.flags.contains("overstride_downhill"))
        assertTrue(s.cadenceDecay.overstride.downStrideM!! > s.cadenceDecay.overstride.flatStrideM!!)
    }

    @Test
    fun cadenceDecayComparesFirstAndLastTwentyPercent() {
        val (_, s) = summaryOf(CurveFixtures.points(3000, cadRaw = { if (it >= 2400) 79 else 85 }))
        assertEquals(MetricStatus.OK, s.cadenceDecay.status)
        assertEquals(170, s.cadenceDecay.first20)
        assertEquals(158, s.cadenceDecay.last20)
        assertEquals(7.1, s.cadenceDecay.pct!!, 0.2)
    }

    @Test
    fun positiveSplitAndLateFadeFlags() {
        val (_, pos) = summaryOf(CurveFixtures.points(3600, speed = { if (it < 1800) 3.2 else 3.0 }))
        assertTrue(pos.flags.contains("positive_split"))
        val (_, neg) = summaryOf(CurveFixtures.points(3600, speed = { if (it < 1800) 3.0 else 3.2 }))
        assertTrue(neg.flags.contains("negative_split"))
    }

    @Test
    fun hrRecoveryMeasuresSixtySecondDropAfterPeak() {
        val pts = CurveFixtures.points(3000, hr = { t -> if (t in 1500..1510) 185 else 150 })
        val (_, s) = summaryOf(pts)
        val r = s.hrRecovery60s
        assertEquals(MetricStatus.OK, r.status)
        assertEquals(185, r.peakHr)
        assertEquals(35.0, r.dropBpm!!.toDouble(), 1.0)
        assertEquals(150, r.hrAt60)
        assertTrue(r.postPeakSec > 1000)
        assertFalse(s.flags.contains("peak_near_end"))
    }

    @Test
    fun hrRecoveryIsUnavailableWhenPeakIsNearTheEnd() {
        val pts = CurveFixtures.points(3000, hr = { t -> if (t >= 2970) 190 else 150 })
        val (_, s) = summaryOf(pts)
        val r = s.hrRecovery60s
        assertEquals(MetricStatus.INSUFFICIENT_POST_PEAK, r.status)
        assertNull(r.dropBpm)
        assertTrue("postPeak=${r.postPeakSec}", r.postPeakSec in 20..30)
        assertTrue(s.flags.contains("peak_near_end"))
    }

    @Test
    fun heartRateDropoutMarksDriftInsufficientAndFlagsIt() {
        val pts = CurveFixtures.points(3000, hr = { t -> if (t >= 1500 && t % 20 < 9) null else 150 })
        val (_, s) = summaryOf(pts)
        assertEquals(MetricStatus.INSUFFICIENT_HR, s.cardiacDrift.status)
        assertNull(s.cardiacDrift.pct)
        assertTrue(s.flags.contains("hr_dropout"))
        assertEquals(MetricStatus.OK, s.cadenceDecay.status)      // other metrics still computed
        // never forward-filled: dropped HR stays null in the samples
        val session = CurveFixtures.parseOk(CurveFixtures.buildFit(pts))
        assertNull(session.samples[1500].hr)
    }

    @Test
    fun indoorWithoutGpsOrAltitudeUsesNoAltitudeTerrainAndIndoorFlag() {
        val pts = CurveFixtures.points(1800, withDistance = false)
        val (session, s) = summaryOf(pts, withAltitude = false)
        assertTrue(session.meta.isIndoor)
        assertEquals(MetricStatus.NO_ALTITUDE, s.terrain.status)
        assertEquals(MetricStatus.NO_ALTITUDE, s.cadenceDecay.overstride.status)
        assertTrue(s.flags.containsAll(listOf("indoor", "no_altitude")))
        assertNull(s.session.gainM)
        assertTrue(session.warnings.contains("DISTANCE_DERIVED_FROM_SPEED"))
    }

    @Test
    fun treadmillWithoutSpeedYieldsQuartersAndInsufficientSpeedDrift() {
        val pts = CurveFixtures.points(1800, speed = { null }, withDistance = false)
        val (_, s) = summaryOf(pts, sport = 1, sub = 1, withAltitude = false)
        assertEquals(MetricStatus.INSUFFICIENT_SPEED, s.cardiacDrift.status)
        assertEquals(4, s.splits.size)
        assertTrue(s.splits.all { it.kind == "quarter" && it.distM == null })
        assertEquals(MetricStatus.OK, s.cadenceDecay.status)       // cadence needs no speed when speed channel is absent
    }

    @Test
    fun pausesExcludeGapTimeAndBreakTheChart() {
        val pts = CurveFixtures.points(3000, skip = { it in 1000..1119 || it in 2000..2014 })
        val (session, s) = summaryOf(pts, events = listOf(999 to 4, 1120 to 0))
        assertEquals(2862.0, session.meta.totalMovingSec, 3.0)
        assertTrue(session.samples.last().segment >= 2)
        assertTrue(s.flags.contains("paused"))
        val chart = CurveFeatureEngine.downsampleForChart(session)
        assertTrue(chart.size <= CURVE_CONSTANTS.CHART_MAX_POINTS_ANDROID)
        assertTrue("chart must contain a null break at a pause", chart.any { it.hr == null && it.pace == null && it.cad == null && it.alt == null })
    }

    @Test
    fun timerStopDropsRecordsRecordedWhileStopped() {
        // records exist during the stopped window; they must be dropped (FIT timer stop/start)
        val pts = CurveFixtures.points(2000)
        val (session, _) = summaryOf(pts, events = listOf(500 to 4, 600 to 0))
        assertTrue(session.samples.none { it.elapsedSec > 500 && it.elapsedSec < 600 })
    }

    @Test
    fun chartIsBoundedAndPeakIsPreserved() {
        val pts = CurveFixtures.points(3600, hr = { t -> if (t in 1800..1806) 190 else 150 })
        val session = CurveFixtures.parseOk(CurveFixtures.buildFit(pts))
        val chart = CurveFeatureEngine.downsampleForChart(session)
        assertTrue(chart.size <= 300)
        assertEquals(190, chart.mapNotNull { it.hr }.max())
    }

    @Test
    fun buildIsDeterministic() {
        val pts = CurveFixtures.points(2400, hr = { 140 + it / 100 })
        val (_, a) = summaryOf(pts)
        val (_, b) = summaryOf(pts)
        assertEquals(a, b)
    }
}
