package com.example.curve

import com.example.data.health.ActivityParseResult
import com.example.data.health.ActivitySport
import com.example.domain.curve.ActivityFileParser
import com.example.domain.curve.CurveFeatureEngine
import com.example.domain.curve.CurveSummaryJson
import com.example.domain.curve.TcxParser
import com.example.domain.curve.XmlInvalidException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

class TcxParserTest {

    private val pts = CurveFixtures.points(1500, speed = { 3.0 }, hr = { 150 }, cadRaw = { 85 })

    @Test
    fun parsesGarminNs3SpeedAndRunCadence() {
        val s = CurveFixtures.parseOk(CurveFixtures.buildTcx(pts), "run.tcx")
        assertEquals(ActivitySport.RUNNING, s.meta.sport)
        assertEquals(1500, s.samples.size)
        assertEquals(3.0, s.samples[10].speedMps!!, 1e-9)
        assertEquals(170, s.samples[10].cadenceSpm)          // one-foot rpm doubled for running
        assertEquals(150, s.samples[10].hr)
        assertEquals("2026-12-13T23:10:00Z", s.meta.startTimeIso)
        assertTrue(s.meta.isIndoor)                           // no Position elements -> no GPS
    }

    @Test
    fun matchesByLocalNameWithoutNamespacePrefixes() {
        val a = CurveFixtures.buildTcx(pts, namespaced = true)
        val b = CurveFixtures.buildTcx(pts, namespaced = false)
        fun j(bytes: ByteArray) = CurveSummaryJson.toJson(CurveFeatureEngine.build(CurveFixtures.parseOk(bytes, "x.tcx")))
        assertEquals(j(a), j(b))
    }

    @Test
    fun bikingMapsToCyclingWithoutDoubling() {
        val s = CurveFixtures.parseOk(CurveFixtures.buildTcx(pts, sport = "Biking"), "ride.tcx")
        assertEquals(ActivitySport.CYCLING, s.meta.sport)
        assertEquals(85, s.samples[10].cadenceSpm)
    }

    @Test
    fun doctypeIsRejectedAsXmlInvalid() {
        val xxe = CurveFixtures.buildTcx(pts, doctype = true)
        try {
            TcxParser.parse(xxe)
            fail("DOCTYPE must be rejected")
        } catch (_: XmlInvalidException) {
            // expected
        }
        val r = ActivityFileParser.parse(xxe, "doctype_xxe.tcx")
        assertTrue(r is ActivityParseResult.Failure)
        assertEquals("XML_INVALID", (r as ActivityParseResult.Failure).code)
        assertTrue(r.messageTh.isNotBlank())
    }

    @Test
    fun doctypeDetectionIsCaseInsensitiveAndCoversUtf16() {
        assertTrue(TcxParser.containsDoctype("<?xml?><!doctype x>".toByteArray()))
        assertTrue(TcxParser.containsDoctype("<!DocType x>".toByteArray(Charsets.UTF_16LE)))
        assertTrue(TcxParser.containsDoctype("<!DOCTYPE x>".toByteArray(Charsets.UTF_16BE)))
        assertFalse(TcxParser.containsDoctype(CurveFixtures.buildTcx(pts)))
    }

    @Test
    fun malformedXmlIsInvalid() {
        val broken = "<?xml version=\"1.0\"?><TrainingCenterDatabase><Activities><Activity Sport=\"Running\">".toByteArray()
        val r = ActivityFileParser.parse(broken, "broken.tcx")
        assertEquals("XML_INVALID", (r as ActivityParseResult.Failure).code)
        val notXml = ActivityFileParser.parse("not xml at all".toByteArray(), "not_xml.tcx")
        assertEquals("XML_INVALID", (notXml as ActivityParseResult.Failure).code)
    }

    @Test
    fun tcxWithoutTrackpointsReportsNoRecords() {
        val empty = ("<?xml version=\"1.0\"?><TrainingCenterDatabase xmlns=\"http://www.garmin.com/xmlschemas/TrainingCenterDatabase/v2\">" +
            "<Activities><Activity Sport=\"Running\"><Lap StartTime=\"2026-01-01T00:00:00Z\"><Track/></Lap></Activity></Activities></TrainingCenterDatabase>").toByteArray()
        val r = ActivityFileParser.parse(empty, "empty.tcx")
        assertEquals("NO_RECORDS", (r as ActivityParseResult.Failure).code)
    }

    @Test
    fun gzippedTcxMatchesPlain() {
        val raw = CurveFixtures.buildTcx(pts)
        val bos = ByteArrayOutputStream()
        GZIPOutputStream(bos).use { it.write(raw) }
        fun j(bytes: ByteArray, n: String) = CurveSummaryJson.toJson(CurveFeatureEngine.build(CurveFixtures.parseOk(bytes, n)))
        assertEquals(j(raw, "a.tcx"), j(bos.toByteArray(), "a.tcx.gz"))
    }

    @Test
    fun extensionIsOnlyAHint() {
        // A TCX payload named .fit is still parsed as TCX (content sniffing).
        val s = CurveFixtures.parseOk(CurveFixtures.buildTcx(pts), "misnamed.fit")
        assertEquals(1500, s.samples.size)
    }
}
