package com.example.domain.curve

import com.example.data.health.ActivityFileFormat
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import javax.xml.parsers.SAXParserFactory

/** Raw (pre-normalization) trackpoint. A null channel means "absent in the file". */
class RawPoint(
    var tMs: Long,
    var lat: Double? = null,
    var lon: Double? = null,
    var alt: Double? = null,
    var hr: Double? = null,
    var cadRpm: Double? = null,
    var distM: Double? = null,
    var speed: Double? = null
)

class TimerGap(val stopMs: Long, val startMs: Long)

class RawActivity(
    val format: ActivityFileFormat,
    val sportLabel: String,
    val points: List<RawPoint>,
    /** Indices into [points] that begin a new track (forces a pause segment). */
    val trackStarts: List<Int>,
    val timerGaps: List<TimerGap>,
    val deviceHint: String?,
    val warnings: List<String>
)

class XmlInvalidException(message: String) : Exception(message)

/**
 * SAX-based TCX parser (namespace-agnostic, XXE-hardened: DOCTYPE rejected).
 * Mirrors desktop/src/utils/activity/tcxParser.ts. Pure JVM, no android.* imports.
 */
object TcxParser {

    @Throws(XmlInvalidException::class)
    fun parse(bytes: ByteArray): RawActivity {
        if (containsDoctype(bytes)) throw XmlInvalidException("doctype")
        val factory = SAXParserFactory.newInstance()
        factory.isNamespaceAware = true
        runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            .onFailure {
                runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            }
        val handler = TcxHandler()
        try {
            val parser = factory.newSAXParser()
            val src = InputSource(ByteArrayInputStream(bytes))
            parser.parse(src, handler)
        } catch (e: XmlInvalidException) {
            throw e
        } catch (e: Exception) {
            throw XmlInvalidException(e::class.java.simpleName)
        }
        return RawActivity(
            format = ActivityFileFormat.TCX,
            sportLabel = handler.sportLabel ?: "Other",
            points = handler.points,
            trackStarts = handler.trackStarts,
            timerGaps = emptyList(),
            deviceHint = null,
            warnings = emptyList()
        )
    }

    /** Case-insensitive scan for `<!DOCTYPE` (ASCII/UTF-8 and UTF-16 byte patterns). */
    internal fun containsDoctype(bytes: ByteArray): Boolean {
        val needle = "<!doctype"
        val n = needle.length
        // UTF-8 / single-byte
        run {
            var i = 0
            val limit = bytes.size - n
            while (i <= limit) {
                var ok = true
                var j = 0
                while (j < n) {
                    var c = bytes[i + j].toInt() and 0xFF
                    if (c in 'A'.code..'Z'.code) c += 32
                    if (c != needle[j].code) { ok = false; break }
                    j++
                }
                if (ok) return true
                i++
            }
        }
        // UTF-16 (LE/BE) with NUL interleaving
        for (stride in intArrayOf(2)) {
            for (phase in 0..1) {
                var i = 0
                val limit = bytes.size - n * stride - 1
                while (i <= limit) {
                    var ok = true
                    var j = 0
                    while (j < n) {
                        val a = bytes[i + j * stride + phase].toInt() and 0xFF
                        val z = bytes[i + j * stride + (1 - phase)].toInt() and 0xFF
                        var c = a
                        if (c in 'A'.code..'Z'.code) c += 32
                        if (z != 0 || c != needle[j].code) { ok = false; break }
                        j++
                    }
                    if (ok) return true
                    i++
                }
            }
        }
        return false
    }

    internal fun parseTimeMs(raw: String): Long? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        return runCatching { Instant.parse(s).toEpochMilli() }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(s).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { LocalDateTime.parse(s).toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrNull()
    }

    private class TcxHandler : DefaultHandler() {
        val points = ArrayList<RawPoint>()
        val trackStarts = ArrayList<Int>()
        var sportLabel: String? = null

        private val stack = ArrayList<String>()
        private val text = StringBuilder()
        private var capturing = false

        private var firstTrack = true
        private var trackStartIdx = 0

        private var inTrackpoint = false
        private var tTime: Long? = null
        private var tLat: Double? = null
        private var tLon: Double? = null
        private var tAlt: Double? = null
        private var tHr: Double? = null
        private var tCad: Double? = null
        private var tRunCad: Double? = null
        private var tDist: Double? = null
        private var tSpeed: Double? = null
        private var seenTpx = false
        private var inFirstTpx = false

        private fun parent(depth: Int = 1): String? = stack.getOrNull(stack.size - 1 - depth)

        override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
            val name = localName?.takeIf { it.isNotEmpty() } ?: qName?.substringAfter(':') ?: ""
            val parentName = stack.lastOrNull()
            stack.add(name)
            capturing = false
            when (name) {
                "Activity" -> if (sportLabel == null) sportLabel = attributes?.getValue("Sport") ?: "Other"
                "Track" -> trackStartIdx = points.size
                "Trackpoint" -> if (parentName == "Track") {
                    inTrackpoint = true
                    tTime = null; tLat = null; tLon = null; tAlt = null; tHr = null
                    tCad = null; tRunCad = null; tDist = null; tSpeed = null
                    seenTpx = false; inFirstTpx = false
                }
                "TPX" -> if (inTrackpoint && !seenTpx) { seenTpx = true; inFirstTpx = true }
            }
            if (inTrackpoint) {
                val p = parentName
                capturing = when (name) {
                    "Time", "AltitudeMeters", "DistanceMeters", "Cadence" -> p == "Trackpoint"
                    "LatitudeDegrees", "LongitudeDegrees" -> p == "Position"
                    "Value" -> p == "HeartRateBpm"
                    "Speed", "RunCadence" -> p == "TPX" && inFirstTpx
                    else -> false
                }
                if (capturing) text.setLength(0)
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            if (capturing) text.append(ch, start, length)
        }

        override fun endElement(uri: String?, localName: String?, qName: String?) {
            val name = stack.lastOrNull() ?: ""
            if (capturing) {
                val s = text.toString().trim()
                val num = s.toDoubleOrNull()?.takeIf { it.isFinite() }
                val p = parent(0)
                when (name) {
                    "Time" -> tTime = parseTimeMs(s)
                    "AltitudeMeters" -> tAlt = num
                    "DistanceMeters" -> tDist = num
                    "Cadence" -> tCad = num
                    "LatitudeDegrees" -> tLat = num
                    "LongitudeDegrees" -> tLon = num
                    "Value" -> tHr = num
                    "Speed" -> tSpeed = num
                    "RunCadence" -> tRunCad = num
                }
                capturing = false
                @Suppress("UNUSED_VARIABLE") val unused = p
            }
            when (name) {
                "TPX" -> inFirstTpx = false
                "Trackpoint" -> if (inTrackpoint) {
                    inTrackpoint = false
                    val t = tTime
                    if (t != null) {
                        points.add(
                            RawPoint(
                                tMs = t, lat = tLat, lon = tLon, alt = tAlt, hr = tHr,
                                cadRpm = tRunCad ?: tCad, distM = tDist, speed = tSpeed
                            )
                        )
                    }
                }
                "Track" -> if (points.size > trackStartIdx) {
                    if (!firstTrack) trackStarts.add(trackStartIdx)
                    firstTrack = false
                }
            }
            if (stack.isNotEmpty()) stack.removeAt(stack.size - 1)
        }
    }
}
