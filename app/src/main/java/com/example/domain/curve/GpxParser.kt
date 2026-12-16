package com.example.domain.curve

import com.example.data.health.ActivityFileFormat
import com.example.data.health.ActivitySport
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import javax.xml.parsers.SAXParserFactory

/**
 * SAX-based GPX 1.0/1.1 parser (namespace-agnostic, XXE-hardened: DOCTYPE rejected).
 * Mirrors desktop/src/utils/activity/gpxParser.ts. Pure JVM, no android.* imports.
 */
object GpxParser {

    @Throws(XmlInvalidException::class)
    fun parse(bytes: ByteArray): RawActivity {
        if (TcxParser.containsDoctype(bytes)) throw XmlInvalidException("doctype")
        val factory = SAXParserFactory.newInstance()
        factory.isNamespaceAware = true
        runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            .onFailure {
                runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            }
        val handler = GpxHandler()
        try {
            val parser = factory.newSAXParser()
            parser.parse(InputSource(ByteArrayInputStream(bytes)), handler)
        } catch (e: XmlInvalidException) {
            throw e
        } catch (e: Exception) {
            throw XmlInvalidException(e::class.java.simpleName)
        }
        return RawActivity(
            format = ActivityFileFormat.GPX,
            sportLabel = resolveGpxSportLabel(handler.trkType, handler.trkName),
            points = handler.points,
            trackStarts = handler.trackStarts,
            timerGaps = emptyList(),
            deviceHint = null,
            warnings = emptyList()
        )
    }

    private fun numericGpxSport(code: String): String? = when (code) {
        "9" -> "Running"
        "1", "17" -> "Cycling"
        "4" -> "Hiking"
        "10", "11" -> "Walking"
        "16" -> "Indoor Run"
        else -> null
    }

    private fun resolveGpxSportLabel(typeLabel: String?, nameLabel: String?): String {
        val t = typeLabel?.trim().orEmpty()
        val nm = nameLabel?.trim().orEmpty()
        val isDigits = t.isNotEmpty() && t.all { it.isDigit() }
        if (t.isNotEmpty() && !isDigits && SessionNormalizer.mapSportLabel(t) != ActivitySport.OTHER) return t
        if (nm.isNotEmpty() && SessionNormalizer.mapSportLabel(nm) != ActivitySport.OTHER) return nm
        if (isDigits) {
            val mapped = numericGpxSport(t)
            if (mapped != null) return mapped
        }
        return t.ifEmpty { nm.ifEmpty { "Running" } }
    }

    private class GpxHandler : DefaultHandler() {
        val points = ArrayList<RawPoint>()
        val trackStarts = ArrayList<Int>()
        var trkType: String? = null
        var trkName: String? = null

        private val stack = ArrayList<String>()
        private val text = StringBuilder()
        private var capturing = false

        private var firstSeg = true
        private var segStartIdx = 0

        private var inTrk = false
        private var inTrkpt = false
        private var inExt = false
        private var tTime: Long? = null
        private var tLat: Double? = null
        private var tLon: Double? = null
        private var tAlt: Double? = null
        private var tHr: Double? = null
        private var tCad: Double? = null
        private var tDist: Double? = null
        private var tSpeed: Double? = null

        override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
            val name = localName?.takeIf { it.isNotEmpty() } ?: qName?.substringAfter(':') ?: ""
            val parentName = stack.lastOrNull()
            stack.add(name)
            capturing = false
            when (name) {
                "trk" -> inTrk = true
                "trkseg" -> segStartIdx = points.size
                "trkpt" -> if (parentName == "trkseg") {
                    inTrkpt = true
                    inExt = false
                    tTime = null
                    tLat = attributes?.getValue("lat")?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() }
                    tLon = attributes?.getValue("lon")?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() }
                    tAlt = null
                    tHr = null
                    tCad = null
                    tDist = null
                    tSpeed = null
                }
                "extensions" -> if (inTrkpt && parentName == "trkpt") inExt = true
            }
            if (inTrk && !inTrkpt && parentName == "trk" && ((name == "type" && trkType == null) || (name == "name" && trkName == null))) {
                capturing = true
                text.setLength(0)
            } else if (inTrkpt) {
                val lower = name.lowercase()
                capturing = when {
                    !inExt && parentName == "trkpt" && (name == "time" || name == "ele") -> true
                    inExt && lower in setOf("hr", "heartrate", "cad", "cadence", "distance", "speed") -> true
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
                if (inTrk && !inTrkpt && name == "type") {
                    if (s.isNotEmpty() && trkType == null) trkType = s
                } else if (inTrk && !inTrkpt && name == "name") {
                    if (s.isNotEmpty() && trkName == null) trkName = s
                } else if (inTrkpt) {
                    when (name.lowercase()) {
                        "time" -> tTime = TcxParser.parseTimeMs(s)
                        "ele" -> tAlt = num
                        "hr", "heartrate" -> if (tHr == null) tHr = num
                        "cad", "cadence" -> if (tCad == null) tCad = num
                        "distance" -> if (tDist == null) tDist = num
                        "speed" -> if (tSpeed == null) tSpeed = num
                    }
                }
                capturing = false
            }
            when (name) {
                "extensions" -> if (inTrkpt) inExt = false
                "trkpt" -> if (inTrkpt) {
                    inTrkpt = false
                    inExt = false
                    val t = tTime
                    if (t != null) {
                        points.add(
                            RawPoint(
                                tMs = t, lat = tLat, lon = tLon, alt = tAlt,
                                hr = tHr, cadRpm = tCad, distM = tDist, speed = tSpeed
                            )
                        )
                    }
                }
                "trkseg" -> if (points.size > segStartIdx) {
                    if (!firstSeg) trackStarts.add(segStartIdx)
                    firstSeg = false
                }
                "trk" -> inTrk = false
            }
            if (stack.isNotEmpty()) stack.removeAt(stack.size - 1)
        }
    }
}
