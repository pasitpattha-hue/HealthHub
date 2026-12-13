package com.example.curve

import com.example.data.health.ActivityParseResult
import com.example.data.health.ActivitySource
import com.example.data.health.MetricStatus
import com.example.domain.HealthTelemetryFormatter
import com.example.domain.curve.CURVE_CONSTANTS
import com.example.ui.theme.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies the public [HealthTelemetryFormatter] curve delegators end-to-end across FIT/TCX parsing,
 * flat vs. hill climbs, cardiac drift, terrain splits, cadence decay / overstride, 60s HR recovery,
 * chart downsampling, compact JSON privacy, and bilingual offline coach critiques.
 */
class HealthTelemetryFormatterCurveTest {

    @Test
    fun parsesFitAndTcxAndRejectsInvalidInputsViaPublicFormatter() {
        val fitBytes = CurveFixtures.buildFit(CurveFixtures.points(900))
        val fitResult = HealthTelemetryFormatter.parseActivityFile(fitBytes, "run.fit", ActivitySource.LOCAL)
        assertTrue(fitResult is ActivityParseResult.Success)
        val fitSession = (fitResult as ActivityParseResult.Success).session
        assertEquals(900, fitSession.samples.size)
        assertEquals(170, fitSession.samples[50].cadenceSpm)

        val tcxBytes = CurveFixtures.buildTcx(CurveFixtures.points(600), runCadenceNs3 = true, namespaced = true)
        val tcxResult = HealthTelemetryFormatter.parseActivityFile(tcxBytes, "run.tcx")
        assertTrue(tcxResult is ActivityParseResult.Success)
        assertEquals(170, (tcxResult as ActivityParseResult.Success).session.samples[50].cadenceSpm)

        val xxe = CurveFixtures.buildTcx(CurveFixtures.points(60), doctype = true)
        val xxeResult = HealthTelemetryFormatter.parseActivityFile(xxe, "xxe.tcx")
        assertTrue(xxeResult is ActivityParseResult.Failure)
        assertEquals("XML_INVALID", (xxeResult as ActivityParseResult.Failure).code)

        val emptyResult = HealthTelemetryFormatter.parseActivityFile(ByteArray(0), "empty.fit")
        assertTrue(emptyResult is ActivityParseResult.Failure)
        assertEquals("EMPTY_FILE", (emptyResult as ActivityParseResult.Failure).code)
    }

    @Test
    fun computesFlatVsClimbDriftOverstrideAndRecoveryViaPublicFormatter() {
        // 1. Flat 10k baseline
        val flatSession = (HealthTelemetryFormatter.parseActivityFile(
            CurveFixtures.buildFit(CurveFixtures.points(3333)), "flat.fit"
        ) as ActivityParseResult.Success).session
        val flat = HealthTelemetryFormatter.buildCurveSummary(flatSession)
        assertEquals(10, flat.splits.size)
        assertEquals(100.0, flat.terrain.flat!!.pctTime, 0.1)
        assertEquals(0.0, flat.cardiacDrift.pct!!, 0.05)

        // 2. Sustained climb (> 50 m net elevation difference between halves -> terrainConfounded)
        val climbPts = ArrayList<SynthPoint>()
        var dist = 0.0
        var alt = 100.0
        for (t in 0 until 2400) {
            val sp = if (t < 1200) 3.0 else 2.2
            val grade = if (t < 1200) 0.0 else 0.06
            val hr = if (t < 1200) 145 else 168
            climbPts.add(SynthPoint(t, hr, sp, 84, alt, dist))
            dist += sp
            alt += sp * grade
        }
        val climbSession = (HealthTelemetryFormatter.parseActivityFile(
            CurveFixtures.buildFit(climbPts), "climb.fit"
        ) as ActivityParseResult.Success).session
        val climb = HealthTelemetryFormatter.buildCurveSummary(climbSession)
        assertEquals(MetricStatus.OK, climb.terrain.status)
        assertNotNull(climb.terrain.up)
        assertTrue(climb.cardiacDrift.terrainConfounded)
        assertTrue("terrain_confounded_drift" in climb.flags)

        // 3. Downhill overstride + cadence decay
        val ovPts = ArrayList<SynthPoint>()
        var ovDist = 0.0
        var ovAlt = 250.0
        for (t in 0 until 1200) {
            val down = t >= 600
            val sp = if (down) 3.6 else 3.0
            val cad = if (down) 78 else 86
            ovPts.add(SynthPoint(t, 150, sp, cad, ovAlt, ovDist))
            ovDist += sp
            if (down) ovAlt -= sp * 0.06
        }
        val ovSession = (HealthTelemetryFormatter.parseActivityFile(
            CurveFixtures.buildFit(ovPts), "overstride.fit"
        ) as ActivityParseResult.Success).session
        val ov = HealthTelemetryFormatter.buildCurveSummary(ovSession)
        assertEquals(MetricStatus.OK, ov.cadenceDecay.status)
        assertTrue(ov.cadenceDecay.pct!! > 7.0)
        assertTrue(ov.cadenceDecay.overstride.flag)
        assertTrue("overstride_downhill" in ov.flags)

        // 4. 60s HR recovery (valid mid-run peak drop >= 25 bpm)
        val recPts = CurveFixtures.points(
            1200,
            hr = { t -> if (t in 895..905) 182 else if (t in 950..966) 150 else 145 }
        )
        val recSession = (HealthTelemetryFormatter.parseActivityFile(
            CurveFixtures.buildFit(recPts), "recovery.fit"
        ) as ActivityParseResult.Success).session
        val recSummary = HealthTelemetryFormatter.buildCurveSummary(recSession)
        assertEquals(MetricStatus.OK, recSummary.hrRecovery60s.status)
        assertEquals(32, recSummary.hrRecovery60s.dropBpm)
    }

    @Test
    fun downsamplesChartsWithPauseGapsSerializesPrivatelyAndBuildsBilingualCritiques() {
        val pausedPts = CurveFixtures.points(1800, skip = { it in 600 until 720 })
        val pausedSession = (HealthTelemetryFormatter.parseActivityFile(
            CurveFixtures.buildFit(pausedPts, timerEvents = listOf(600 to 4, 720 to 0)),
            "secret_name_run.fit"
        ) as ActivityParseResult.Success).session
        val summary = HealthTelemetryFormatter.buildCurveSummary(pausedSession)
        val chart = HealthTelemetryFormatter.downsampleCurveForChart(pausedSession)
        assertTrue(chart.size <= CURVE_CONSTANTS.CHART_MAX_POINTS_ANDROID)
        assertTrue(chart.any { it.hr == null && it.pace == null })

        val json = HealthTelemetryFormatter.serializeCurveSummary(summary)
        assertTrue(json.contains("\"schema\":\"hh.curve.v1\""))
        assertFalse(json.contains("\"lat\""))
        assertFalse(json.contains("secret_name_run.fit"))

        val th = HealthTelemetryFormatter.buildOfflineCurveCritique(summary, AppLanguage.TH)
        val en = HealthTelemetryFormatter.buildOfflineCurveCritique(summary, AppLanguage.EN)
        assertEquals("offline", th.source)
        assertEquals("offline", en.source)
        assertTrue(th.recommendationsTh.size in 1..3)
        assertTrue(en.recommendationsTh.size in 1..3)
    }

    @Test
    fun formatsBannerSubtitleSignedForPositiveZeroAndNegativeHrRecovery() {
        val baseSession = (HealthTelemetryFormatter.parseActivityFile(
            CurveFixtures.buildFit(CurveFixtures.points(900)), "base.fit"
        ) as ActivityParseResult.Success).session
        val baseSummary = HealthTelemetryFormatter.buildCurveSummary(baseSession)

        val pos = baseSummary.copy(
            hrRecovery60s = baseSummary.hrRecovery60s.copy(status = MetricStatus.OK, dropBpm = 21)
        )
        assertTrue(com.example.ui.screens.curveBannerSubtitle(pos).endsWith("HRR -21 bpm"))

        val zero = baseSummary.copy(
            hrRecovery60s = baseSummary.hrRecovery60s.copy(status = MetricStatus.OK, dropBpm = 0)
        )
        assertTrue(com.example.ui.screens.curveBannerSubtitle(zero).endsWith("HRR -0 bpm"))

        val neg = baseSummary.copy(
            hrRecovery60s = baseSummary.hrRecovery60s.copy(status = MetricStatus.OK, dropBpm = -5)
        )
        val negSubtitle = com.example.ui.screens.curveBannerSubtitle(neg)
        assertFalse("must not double-negate: $negSubtitle", negSubtitle.contains("--5"))
        assertTrue(negSubtitle.endsWith("HRR +5 bpm"))
    }
}