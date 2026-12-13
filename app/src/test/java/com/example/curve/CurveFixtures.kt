package com.example.curve

import com.example.data.health.ActivityParseResult
import com.example.data.health.NormalizedSession
import com.example.domain.curve.ActivityFileParser
import com.example.domain.curve.FitDecoder
import java.io.ByteArrayOutputStream
import kotlin.math.roundToLong

/** One synthetic 1 Hz sample used to generate FIT/TCX bytes programmatically (no binary fixtures committed). */
data class SynthPoint(
    val t: Int,
    val hr: Int?,
    val speed: Double?,
    /** One-foot cadence (rpm) as stored by FIT/TCX. */
    val cadRaw: Int?,
    val alt: Double?,
    val dist: Double?
)

/** Minimal FIT writer: file_id, sport, record, event and session messages. */
class FitWriter(private val bigEndian: Boolean = false) {

    class Field(val num: Int, val size: Int, val baseType: Int)

    private val body = ByteArrayOutputStream()

    private fun writeInt(out: ByteArrayOutputStream, v: Long, size: Int) {
        val bytes = ByteArray(size) { i -> ((v shr (8 * i)) and 0xFF).toByte() }
        if (bigEndian) bytes.reverse()
        out.write(bytes)
    }

    fun define(local: Int, global: Int, fields: List<Field>, devFields: List<Field> = emptyList()) {
        body.write((0x40 or local) or (if (devFields.isNotEmpty()) 0x20 else 0))
        body.write(0) // reserved
        body.write(if (bigEndian) 1 else 0)
        writeInt(body, global.toLong(), 2)
        body.write(fields.size)
        for (f in fields) { body.write(f.num); body.write(f.size); body.write(f.baseType) }
        if (devFields.isNotEmpty()) {
            body.write(devFields.size)
            for (f in devFields) { body.write(f.num); body.write(f.size); body.write(f.baseType) }
        }
    }

    /** null value => invalid sentinel (all 0xFF bytes), except sint32 handled by caller via explicit values. */
    fun data(local: Int, fields: List<Field>, values: List<Long?>, devBytes: Int = 0, compressedOffset: Int? = null) {
        if (compressedOffset != null) {
            body.write(0x80 or (local shl 5) or (compressedOffset and 0x1F))
        } else {
            body.write(local)
        }
        for ((i, f) in fields.withIndex()) {
            val v = values[i]
            if (v == null) {
                for (k in 0 until f.size) body.write(0xFF)
            } else {
                writeInt(body, v, f.size)
            }
        }
        repeat(devBytes) { body.write(0xAB) }
    }

    fun build(corruptCrc: Boolean = false): ByteArray {
        val data = body.toByteArray()
        val out = ByteArrayOutputStream()
        out.write(14); out.write(0x20)
        out.write(0x10); out.write(0x08)
        for (i in 0 until 4) out.write(((data.size.toLong() shr (8 * i)) and 0xFF).toInt())
        out.write('.'.code); out.write('F'.code); out.write('I'.code); out.write('T'.code)
        out.write(0); out.write(0) // header CRC (ignored by decoder)
        out.write(data)
        val head = out.toByteArray()
        var crc = FitDecoder.crc(head, 0, head.size)
        if (corruptCrc) crc = crc xor 0x00FF
        out.write(crc and 0xFF)
        out.write((crc shr 8) and 0xFF)
        return out.toByteArray()
    }
}

object CurveFixtures {
    const val FIT_START_TS = 1_100_000_000L // FIT seconds (2023-11)
    private val U8 = 0x02
    private val U16 = 0x84
    private val U32 = 0x86
    private val S32 = 0x85
    private val ENUM = 0x00

    /** Generate 1 Hz points. [alt] gets the cumulative distance in metres. */
    fun points(
        durationSec: Int,
        speed: (Int) -> Double? = { 3.0 },
        hr: (Int) -> Int? = { 150 },
        cadRaw: (Int) -> Int? = { 85 },
        alt: (Double) -> Double? = { 10.0 },
        skip: (Int) -> Boolean = { false },
        withDistance: Boolean = true
    ): List<SynthPoint> {
        val out = ArrayList<SynthPoint>(durationSec)
        var dist = 0.0
        for (t in 0 until durationSec) {
            val sp = speed(t)
            if (t > 0) dist += (speed(t - 1) ?: 0.0)
            if (skip(t)) continue
            out.add(SynthPoint(t, hr(t), sp, cadRaw(t), alt(dist), if (withDistance) dist else null))
        }
        return out
    }

    fun buildFit(
        pts: List<SynthPoint>,
        sport: Int = 1,
        subSport: Int = 0,
        bigEndian: Boolean = false,
        compressedTimestamps: Boolean = false,
        devFields: Boolean = false,
        timerEvents: List<Pair<Int, Int>> = emptyList(), // (t, eventType) event=0 (timer)
        corruptCrc: Boolean = false,
        withGps: Boolean = false,
        withAltitude: Boolean = true
    ): ByteArray {
        val w = FitWriter(bigEndian)
        // file_id
        val fid = listOf(
            FitWriter.Field(0, 1, ENUM), FitWriter.Field(1, 2, U16), FitWriter.Field(2, 2, U16)
        )
        w.define(1, 0, fid)
        w.data(1, fid, listOf(4L, 255L, 1234L))
        // sport
        val sp = listOf(FitWriter.Field(0, 1, ENUM), FitWriter.Field(1, 1, ENUM))
        w.define(2, 12, sp)
        w.data(2, sp, listOf(sport.toLong(), subSport.toLong()))

        val recFields = ArrayList<FitWriter.Field>().apply {
            add(FitWriter.Field(253, 4, U32))
            add(FitWriter.Field(3, 1, U8))
            add(FitWriter.Field(73, 4, U32))
            if (withAltitude) add(FitWriter.Field(78, 4, U32))
            add(FitWriter.Field(5, 4, U32))
            add(FitWriter.Field(4, 1, U8))
            if (withGps) { add(FitWriter.Field(0, 4, S32)); add(FitWriter.Field(1, 4, S32)) }
        }
        val devDef = if (devFields) listOf(FitWriter.Field(0, 3, 0x0D), FitWriter.Field(1, 2, 0x0D)) else emptyList()
        // local 0: full timestamp; local 3: compressed-timestamp variant (no field 253)
        w.define(0, 20, recFields, devDef)
        val compFields = recFields.filter { it.num != 253 }
        if (compressedTimestamps) w.define(3, 20, compFields, devDef)

        val evFields = listOf(FitWriter.Field(253, 4, U32), FitWriter.Field(0, 1, ENUM), FitWriter.Field(1, 1, ENUM))
        if (timerEvents.isNotEmpty()) w.define(4, 21, evFields)

        fun values(p: SynthPoint, includeTs: Boolean): List<Long?> {
            val v = ArrayList<Long?>()
            if (includeTs) v.add(FIT_START_TS + p.t)
            v.add(p.hr?.toLong())
            v.add(p.speed?.let { (it * 1000).roundToLong() })
            if (withAltitude) v.add(p.alt?.let { ((it + 500) * 5).roundToLong() })
            v.add(p.dist?.let { (it * 100).roundToLong() })
            v.add(p.cadRaw?.toLong())
            if (withGps) { v.add(500_000_000L); v.add(1_100_000_000L) }
            return v
        }

        val evQueue = timerEvents.sortedBy { it.first }.toMutableList()
        var first = true
        for (p in pts) {
            while (evQueue.isNotEmpty() && evQueue.first().first <= p.t) {
                val e = evQueue.removeAt(0)
                w.data(4, evFields, listOf(FIT_START_TS + e.first, 0L, e.second.toLong()))
            }
            if (compressedTimestamps && !first) {
                w.data(3, compFields, values(p, false), devBytes = if (devFields) 5 else 0, compressedOffset = ((FIT_START_TS + p.t) and 0x1F).toInt())
            } else {
                w.data(0, recFields, values(p, true), devBytes = if (devFields) 5 else 0)
            }
            first = false
        }
        // session
        val ses = listOf(
            FitWriter.Field(253, 4, U32), FitWriter.Field(2, 4, U32), FitWriter.Field(5, 1, ENUM),
            FitWriter.Field(6, 1, ENUM), FitWriter.Field(7, 4, U32), FitWriter.Field(8, 4, U32)
        )
        w.define(5, 18, ses)
        val last = pts.last().t
        w.data(5, ses, listOf(FIT_START_TS + last, FIT_START_TS, sport.toLong(), subSport.toLong(), last * 1000L, last * 1000L))
        return w.build(corruptCrc)
    }

    fun buildTcx(
        pts: List<SynthPoint>,
        sport: String = "Running",
        runCadenceNs3: Boolean = true,
        namespaced: Boolean = true,
        doctype: Boolean = false
    ): ByteArray {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        if (doctype) sb.append("<!DOCTYPE foo [<!ENTITY xxe SYSTEM \"file:///etc/passwd\">]>\n")
        sb.append("<TrainingCenterDatabase xmlns=\"http://www.garmin.com/xmlschemas/TrainingCenterDatabase/v2\" ")
        sb.append("xmlns:ns3=\"http://www.garmin.com/xmlschemas/ActivityExtension/v2\">\n")
        sb.append("<Activities><Activity Sport=\"$sport\"><Lap StartTime=\"2026-12-13T23:10:00Z\"><Track>\n")
        val base = java.time.Instant.parse("2026-12-13T23:10:00Z").toEpochMilli()
        for (p in pts) {
            sb.append("<Trackpoint><Time>").append(java.time.Instant.ofEpochMilli(base + p.t * 1000L)).append("</Time>")
            if (p.alt != null) sb.append("<AltitudeMeters>").append(p.alt).append("</AltitudeMeters>")
            if (p.dist != null) sb.append("<DistanceMeters>").append(p.dist).append("</DistanceMeters>")
            if (p.hr != null) sb.append("<HeartRateBpm><Value>").append(p.hr).append("</Value></HeartRateBpm>")
            if (p.speed != null || p.cadRaw != null) {
                val ns = if (namespaced) "ns3:" else ""
                sb.append("<Extensions><${ns}TPX>")
                if (p.speed != null) sb.append("<${ns}Speed>").append(p.speed).append("</${ns}Speed>")
                if (p.cadRaw != null && runCadenceNs3) sb.append("<${ns}RunCadence>").append(p.cadRaw).append("</${ns}RunCadence>")
                sb.append("</${ns}TPX></Extensions>")
            }
            sb.append("</Trackpoint>\n")
        }
        sb.append("</Track></Lap></Activity></Activities></TrainingCenterDatabase>\n")
        return sb.toString().toByteArray(Charsets.UTF_8)
    }

    fun parseOk(bytes: ByteArray, name: String = "x.fit"): NormalizedSession {
        val r = ActivityFileParser.parse(bytes, name)
        check(r is ActivityParseResult.Success) { "parse failed: $r" }
        return r.session
    }
}
