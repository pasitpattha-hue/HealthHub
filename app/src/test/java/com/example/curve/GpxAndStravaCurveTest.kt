package com.example.curve

import com.example.data.health.ActivityFileFormat
import com.example.data.health.ActivityParseResult
import com.example.data.health.ActivitySource
import com.example.data.health.ActivitySport
import com.example.data.remote.StravaActivityItem
import com.example.data.remote.StravaCurveClient
import com.example.domain.curve.ActivityFileParser
import com.example.domain.curve.CurveFeatureEngine
import com.example.domain.curve.GpxParser
import com.example.domain.curve.NormalizeOptions
import com.example.domain.curve.SessionNormalizer
import com.example.domain.curve.XmlInvalidException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GpxAndStravaCurveTest {

    private fun buildSampleGpx(): ByteArray {
        val t0 = Instant.parse("2026-12-14T09:00:00Z").epochSecond
        val sb = StringBuilder()
        sb.append(
            """<?xml version="1.0" encoding="UTF-8"?>
            |<gpx version="1.1" creator="HealthHubTest" xmlns="http://www.topografix.com/GPX/1/1" xmlns:gpxtpx="http://www.garmin.com/xmlschemas/TrackPointExtension/v1">
            |<trk><name>Trail Test</name><type>Trail Run</type>
            |<trkseg>
            """.trimMargin()
        )
        for (i in 0 until 200) {
            if (i == 100) sb.append("</trkseg><trkseg>\n")
            val active = if (i < 100) i else i + 5
            val lat = 18.8000 + active * 0.00003
            val lon = 98.9500
            val ele = 320.0 + active * 0.25
            val hr = 142 + (i % 15)
            val cad = 83
            val iso = Instant.ofEpochSecond(t0 + active).toString()
            sb.append(
                """<trkpt lat="$lat" lon="$lon"><ele>$ele</ele><time>$iso</time><extensions><gpxtpx:TrackPointExtension><gpxtpx:hr>$hr</gpxtpx:hr><gpxtpx:cad>$cad</gpxtpx:cad></gpxtpx:TrackPointExtension></extensions></trkpt>
                """.trimIndent()
            )
        }
        sb.append("</trkseg></trk></gpx>")
        return sb.toString().toByteArray(Charsets.UTF_8)
    }

    @Test
    fun gpxParserHandlesMultiSegmentTrailRunAndDerivesGpsDistance() {
        val gpxBytes = buildSampleGpx()
        val raw = GpxParser.parse(gpxBytes)
        assertEquals(ActivityFileFormat.GPX, raw.format)
        assertEquals(200, raw.points.size)
        assertEquals(listOf(100), raw.trackStarts)

        val res = ActivityFileParser.parse(gpxBytes, "20261214Outdoor run.gpx", ActivitySource.LOCAL)
        assertTrue(res is ActivityParseResult.Success)
        val ok = res as ActivityParseResult.Success
        assertEquals(ActivitySport.TRAIL_RUNNING, ok.session.meta.sport)
        assertTrue(ok.session.warnings.contains("DISTANCE_DERIVED_FROM_GPS"))
        assertTrue((ok.session.meta.totalDistanceM ?: 0.0) > 500.0)
        assertEquals(166, ok.session.samples[10].cadenceSpm)
        assertEquals(2, ok.session.samples.map { it.segment }.distinct().size)
    }

    @Test
    fun gpxParserRejectsXxeDoctypeAsXmlInvalid() {
        val xxe = """<?xml version="1.0"?><!DOCTYPE gpx [<!ENTITY x SYSTEM "file:///etc/passwd">]><gpx/>""".toByteArray(Charsets.UTF_8)
        try {
            GpxParser.parse(xxe)
            fail("Expected DOCTYPE to be rejected")
        } catch (_: XmlInvalidException) {
            // expected
        }
        val res = ActivityFileParser.parse(xxe, "bad.gpx", ActivitySource.LOCAL)
        assertTrue(res is ActivityParseResult.Failure)
        assertEquals("XML_INVALID", (res as ActivityParseResult.Failure).code)
    }

    @Test
    fun gpxParserMapsNumericHealthSyncTypeAndTrackNameWithoutDoublingSpm() {
        val t0 = Instant.parse("2026-12-14T09:00:00Z").epochSecond
        fun gpx(trkName: String, trkType: String, withMixedSpm: Boolean = false): ByteArray {
            val pts = (0 until 90).joinToString("") { i ->
                val lat = 13.199 + i * 0.00003
                val iso = Instant.ofEpochSecond(t0 + i).toString()
                val ext = if (withMixedSpm) {
                    val cad = if (i < 66) 105 else 150
                    """<extensions><gpxtpx:TrackPointExtension><gpxtpx:cad>$cad</gpxtpx:cad></gpxtpx:TrackPointExtension></extensions>"""
                } else ""
                """<trkpt lat="$lat" lon="100.955"><ele>46.0</ele><time>$iso</time>$ext</trkpt>"""
            }
            return """<?xml version="1.0" encoding="UTF-8"?><gpx version="1.1" xmlns="http://www.topografix.com/GPX/1/1" xmlns:gpxtpx="http://www.garmin.com/xmlschemas/TrackPointExtension/v1"><trk><name>$trkName</name><type>$trkType</type><trkseg>$pts</trkseg></trk></gpx>""".toByteArray(Charsets.UTF_8)
        }

        val runRes = ActivityFileParser.parse(gpx("RUNNING", "9", withMixedSpm = true), "hs_run.gpx", ActivitySource.LOCAL)
        assertTrue(runRes is ActivityParseResult.Success)
        val okRun = runRes as ActivityParseResult.Success
        assertEquals(ActivitySport.RUNNING, okRun.session.meta.sport)
        assertTrue("Expected no CADENCE_DOUBLED", !okRun.session.warnings.contains("CADENCE_DOUBLED"))
        assertEquals(105, okRun.session.samples[10].cadenceSpm)
        assertEquals(150, okRun.session.samples[80].cadenceSpm)

        val walkRes = ActivityFileParser.parse(gpx("Morning Session", "10"), "hs_walk.gpx", ActivitySource.LOCAL)
        assertTrue(walkRes is ActivityParseResult.Success)
        assertEquals(ActivitySport.WALKING, (walkRes as ActivityParseResult.Success).session.meta.sport)
    }

    @Test
    fun stravaActivitiesAndStreamsConvertToValidCurveSummary() {
        val activitiesJson = """
            [
              {
                "id": 21341031069,
                "name": "Outdoor Run Trail",
                "type": "Run",
                "sport_type": "TrailRun",
                "start_date": "2026-12-14T09:30:00Z",
                "distance": 8790.0,
                "moving_time": 4200,
                "elapsed_time": 4500,
                "total_elevation_gain": 491.0,
                "average_heartrate": 161.4,
                "max_heartrate": 182.0,
                "average_cadence": 78.6,
                "has_heartrate": true,
                "trainer": false
              }
            ]
        """.trimIndent()
        val parsedList = StravaCurveClient.parseActivitiesResponse(activitiesJson)
        assertEquals(1, parsedList.size)
        val item: StravaActivityItem = parsedList.first()
        assertEquals(21341031069L, item.id)
        assertEquals(161, item.avgHr)
        assertEquals(79, item.avgCadence)

        val times = (0 until 180).joinToString(",")
        val dists = (0 until 180).joinToString(",") { ((if (it < 80) it else if (it < 90) 80 else it - 10) * 3.0).toString() }
        val latlngs = (0 until 180).joinToString(",") {
            val a = if (it < 80) it else if (it < 90) 80 else it - 10
            "[${18.8 + a * 0.000025},98.95]"
        }
        val alts = (0 until 180).joinToString(",") { (320.0 + it * 0.2).toString() }
        val vels = (0 until 180).joinToString(",") { if (it in 80..89) "0.0" else "3.0" }
        val hrs = (0 until 180).joinToString(",") { (145 + (it % 20)).toString() }
        val cads = (0 until 180).joinToString(",") { if (it in 80..89) "0" else "84" }
        val moving = (0 until 180).joinToString(",") { if (it in 80..89) "false" else "true" }

        val streamsJson = """
            {
              "time": {"data": [$times]},
              "distance": {"data": [$dists]},
              "latlng": {"data": [$latlngs]},
              "altitude": {"data": [$alts]},
              "velocity_smooth": {"data": [$vels]},
              "heartrate": {"data": [$hrs]},
              "cadence": {"data": [$cads]},
              "moving": {"data": [$moving]}
            }
        """.trimIndent()

        val raw = StravaCurveClient.streamsToRawActivity(item, streamsJson)
        assertEquals(ActivityFileFormat.STRAVA, raw.format)
        assertEquals(1, raw.timerGaps.size)

        val norm = SessionNormalizer.normalize(
            raw,
            NormalizeOptions(fileName = item.name, source = ActivitySource.STRAVA, idKey = item.id.toString())
        )
        assertTrue(norm is ActivityParseResult.Success)
        val ok = norm as ActivityParseResult.Success
        assertEquals(ActivitySport.TRAIL_RUNNING, ok.session.meta.sport)
        assertEquals(168, ok.session.samples[20].cadenceSpm)
        assertEquals(2, ok.session.samples.map { it.segment }.distinct().size)

        val summary = CurveFeatureEngine.build(ok.session)
        assertTrue((summary.session.distM ?: 0) > 480)
        assertTrue((summary.session.gainM ?: 0) > 25)
    }
}
