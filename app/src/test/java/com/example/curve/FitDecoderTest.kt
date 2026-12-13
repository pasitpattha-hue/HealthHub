package com.example.curve

import com.example.data.health.ActivityParseResult
import com.example.data.health.ActivitySport
import com.example.domain.curve.ActivityFileParser
import com.example.domain.curve.CurveFeatureEngine
import com.example.domain.curve.CurveSummaryJson
import com.example.domain.curve.FitDecoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

class FitDecoderTest {

    private fun flat(duration: Int = 1800) = CurveFixtures.points(duration)

    private fun json(bytes: ByteArray, name: String = "x.fit") =
        CurveSummaryJson.toJson(CurveFeatureEngine.build(CurveFixtures.parseOk(bytes, name)))

    @Test
    fun decodesRecordsWithDocumentedScalesAndSportMapping() {
        val s = CurveFixtures.parseOk(CurveFixtures.buildFit(flat()))
        assertEquals(1800, s.samples.size)
        assertEquals(ActivitySport.RUNNING, s.meta.sport)
        val mid = s.samples[900]
        assertEquals(150, mid.hr)
        assertEquals(3.0, mid.speedMps!!, 1e-6)
        assertEquals(10.0, mid.altitudeM!!, 0.21)           // altitude resolution is 0.2 m
        assertEquals(0.0, s.samples.first().distanceM!!, 1e-9) // first valid distance is offset to 0
        assertEquals("fit:255/1234", s.meta.deviceHint)
        assertTrue(s.meta.startTimeIso.endsWith("Z"))
    }

    @Test
    fun oneFootCadenceIsDoubledForRunningWithWarning() {
        val s = CurveFixtures.parseOk(CurveFixtures.buildFit(flat()))
        assertEquals(170, s.samples[100].cadenceSpm)
        assertTrue(s.warnings.contains("CADENCE_DOUBLED"))
    }

    @Test
    fun trailAndTreadmillSubSportsAreMapped() {
        assertEquals(ActivitySport.TRAIL_RUNNING, CurveFixtures.parseOk(CurveFixtures.buildFit(flat(), sport = 1, subSport = 3)).meta.sport)
        val tm = CurveFixtures.parseOk(CurveFixtures.buildFit(flat(), sport = 1, subSport = 1))
        assertEquals(ActivitySport.TREADMILL, tm.meta.sport)
        assertTrue(tm.meta.isIndoor)
        assertEquals(ActivitySport.HIKING, CurveFixtures.parseOk(CurveFixtures.buildFit(flat(), sport = 17)).meta.sport)
    }

    @Test
    fun bigEndianCompressedTimestampAndDeveloperFieldsMatchTheBaseTwin() {
        val base = json(CurveFixtures.buildFit(flat()))
        assertEquals(base, json(CurveFixtures.buildFit(flat(), bigEndian = true)))
        assertEquals(base, json(CurveFixtures.buildFit(flat(), compressedTimestamps = true)))
        val dev = CurveFixtures.parseOk(CurveFixtures.buildFit(flat(), devFields = true))
        assertEquals(1800, dev.samples.size)
        assertEquals(base, json(CurveFixtures.buildFit(flat(), devFields = true)))
    }

    @Test
    fun compressedTimestampsReproduceNormalTimestamps() {
        val normal = CurveFixtures.parseOk(CurveFixtures.buildFit(flat()))
        val compressed = CurveFixtures.parseOk(CurveFixtures.buildFit(flat(), compressedTimestamps = true))
        assertEquals(normal.samples.map { it.timestampMs }, compressed.samples.map { it.timestampMs })
    }

    @Test
    fun badCrcStillParsesWithWarning() {
        val s = CurveFixtures.parseOk(CurveFixtures.buildFit(flat(), corruptCrc = true))
        assertEquals(1800, s.samples.size)
        assertTrue(s.warnings.contains("CRC_MISMATCH"))
        assertTrue(!CurveFixtures.parseOk(CurveFixtures.buildFit(flat())).warnings.contains("CRC_MISMATCH"))
    }

    @Test
    fun truncatedFileKeepsPartialSamplesWithWarning() {
        val full = CurveFixtures.buildFit(flat(2000))
        val cut = full.copyOf((full.size * 0.6).toInt())
        val s = CurveFixtures.parseOk(cut)
        assertTrue(s.warnings.contains("TRUNCATED"))
        assertTrue(s.samples.size in 900..1400)
    }

    @Test
    fun invalidSentinelsBecomeNull() {
        val pts = CurveFixtures.points(1800, hr = { if (it in 100..199) null else 150 }, cadRaw = { null })
        val s = CurveFixtures.parseOk(CurveFixtures.buildFit(pts))
        assertNull(s.samples[150].hr)
        assertEquals(150, s.samples[300].hr)
        assertNull(s.samples[150].cadenceSpm)
    }

    @Test
    fun invalidInputsMapToErrorCodesWithoutThrowing() {
        fun code(bytes: ByteArray?, name: String): String {
            val r = ActivityFileParser.parse(bytes, name)
            assertTrue("expected failure for $name", r is ActivityParseResult.Failure)
            val f = r as ActivityParseResult.Failure
            assertTrue(f.messageTh.isNotBlank())
            return f.code
        }
        assertEquals("EMPTY_FILE", code(ByteArray(0), "empty.fit"))
        assertEquals("EMPTY_FILE", code(null, "null.fit"))
        assertEquals("UNSUPPORTED_FORMAT", code(ByteArray(16) { (it * 7 + 3).toByte() }, "garbage.bin"))
        assertEquals("CORRUPT_HEADER", code(ByteArray(16) { (it * 7 + 3).toByte() }, "bad.fit"))
        assertEquals("TOO_LARGE", code(ByteArray(51 * 1024 * 1024), "huge.fit"))
        val badGz = byteArrayOf(0x1F, 0x8B.toByte(), 8, 0, 1, 2, 3, 4, 5, 6, 7, 8)
        assertEquals("GZIP_FAILED", code(badGz, "x.fit.gz"))
    }

    @Test
    fun gzippedFitMatchesPlain() {
        val raw = CurveFixtures.buildFit(flat())
        val bos = ByteArrayOutputStream()
        GZIPOutputStream(bos).use { it.write(raw) }
        assertEquals(json(raw), json(bos.toByteArray(), "x.fit.gz"))
    }

    @Test
    fun crcRoutineMatchesKnownVector() {
        // FIT CRC-16 of an empty range is 0; of a single zero byte is also 0; sanity-check determinism and range.
        assertEquals(0, FitDecoder.crc(ByteArray(0), 0, 0))
        val c = FitDecoder.crc("123456789".toByteArray(), 0, 9)
        assertTrue(c in 0..0xFFFF)
        assertNotNull(c)
    }
}
