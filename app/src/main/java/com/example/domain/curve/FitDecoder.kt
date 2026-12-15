package com.example.domain.curve

/**
 * Minimal zero-dependency FIT decoder (file_id, sport, session, lap, record, event).
 * Pure Kotlin: no android.* imports. Mirrors desktop/src/utils/activity/fitDecoder.ts.
 */
object FitDecoder {

    const val FIT_EPOCH_OFFSET_SEC = 631065600L

    class FitHeaderException(message: String) : Exception(message)

    data class FitRawRecord(
        val ts: Long,
        val lat: Double?,
        val lon: Double?,
        val alt: Double?,
        val hr: Int?,
        val cad: Double?,
        val dist: Double?,
        val speed: Double?
    )

    data class FitRawEvent(val ts: Long, val event: Int, val eventType: Int)

    data class FitLap(val startTs: Long?, val elapsedSec: Double?)

    class FitDecodeResult {
        val records = ArrayList<FitRawRecord>()
        val events = ArrayList<FitRawEvent>()
        val laps = ArrayList<FitLap>()
        var sport: Int? = null
        var subSport: Int? = null
        var sessionStartTs: Long? = null
        var totalElapsedSec: Double? = null
        var totalTimerSec: Double? = null
        var totalDistanceM: Double? = null
        var manufacturer: Int? = null
        var product: Int? = null
        val warnings = ArrayList<String>()
    }

    private class FieldDef(val num: Int, val size: Int, val baseType: Int)

    private class MsgDef(
        val global: Int,
        val littleEndian: Boolean,
        val fields: List<FieldDef>,
        val totalSize: Int
    )

    private val CRC_TABLE = intArrayOf(
        0x0000, 0xcc01, 0xd801, 0x1400, 0xf001, 0x3c00, 0x2800, 0xe401,
        0xa001, 0x6c00, 0x7800, 0xb401, 0x5000, 0x9c01, 0x8801, 0x4400
    )

    private const val SEMI = 180.0 / 2147483648.0

    fun crc(bytes: ByteArray, start: Int, end: Int): Int {
        var crc = 0
        for (i in start until end) {
            val b = bytes[i].toInt() and 0xFF
            var tmp = CRC_TABLE[crc and 0xF]
            crc = (crc shr 4) and 0x0FFF
            crc = crc xor tmp xor CRC_TABLE[b and 0xF]
            tmp = CRC_TABLE[crc and 0xF]
            crc = (crc shr 4) and 0x0FFF
            crc = crc xor tmp xor CRC_TABLE[(b shr 4) and 0xF]
        }
        return crc
    }

    private fun u8(b: ByteArray, o: Int): Int = b[o].toInt() and 0xFF

    private fun u16(b: ByteArray, o: Int, le: Boolean): Int =
        if (le) u8(b, o) or (u8(b, o + 1) shl 8) else (u8(b, o) shl 8) or u8(b, o + 1)

    private fun u32(b: ByteArray, o: Int, le: Boolean): Long {
        val v = if (le) {
            u8(b, o).toLong() or (u8(b, o + 1).toLong() shl 8) or
                (u8(b, o + 2).toLong() shl 16) or (u8(b, o + 3).toLong() shl 24)
        } else {
            (u8(b, o).toLong() shl 24) or (u8(b, o + 1).toLong() shl 16) or
                (u8(b, o + 2).toLong() shl 8) or u8(b, o + 3).toLong()
        }
        return v and 0xFFFFFFFFL
    }

    /** Returns the decoded numeric value or null for invalid sentinels / unsupported types. */
    private fun readNumber(b: ByteArray, off: Int, size: Int, baseType: Int, le: Boolean): Long? {
        val bt = baseType and 0x1F
        return when (bt) {
            0, 2, 10, 13 -> {
                if (size < 1) return null
                val v = u8(b, off)
                if (bt == 10) (if (v == 0) null else v.toLong()) else (if (v == 0xFF) null else v.toLong())
            }
            1 -> {
                if (size < 1) return null
                val v = b[off].toInt()
                if (v == 0x7F) null else v.toLong()
            }
            3 -> {
                if (size < 2) return null
                val v = u16(b, off, le).toShort().toInt()
                if (v == 0x7FFF) null else v.toLong()
            }
            4, 11 -> {
                if (size < 2) return null
                val v = u16(b, off, le)
                if (bt == 11) (if (v == 0) null else v.toLong()) else (if (v == 0xFFFF) null else v.toLong())
            }
            5 -> {
                if (size < 4) return null
                val v = u32(b, off, le).toInt()
                if (v == 0x7FFFFFFF) null else v.toLong()
            }
            6, 12 -> {
                if (size < 4) return null
                val v = u32(b, off, le)
                if (bt == 12) (if (v == 0L) null else v) else (if (v == 0xFFFFFFFFL) null else v)
            }
            else -> null
        }
    }

    fun isFit(b: ByteArray): Boolean =
        b.size >= 12 && (u8(b, 0) == 12 || u8(b, 0) == 14) &&
            u8(b, 8) == 0x2E && u8(b, 9) == 0x46 && u8(b, 10) == 0x49 && u8(b, 11) == 0x54

    @Throws(FitHeaderException::class)
    fun decode(bytes: ByteArray): FitDecodeResult {
        val out = FitDecodeResult()
        val warnings = out.warnings
        if (bytes.size < 12) throw FitHeaderException("short")
        val headerSize = u8(bytes, 0)
        if (headerSize != 12 && headerSize != 14) throw FitHeaderException("header size")
        if (!isFit(bytes)) throw FitHeaderException("sig")
        val dataSize = u32(bytes, 4, true)
        var dataEndL = headerSize.toLong() + dataSize
        var crcOk = true
        if (dataEndL + 2 > bytes.size) {
            warnings.add("TRUNCATED")
            dataEndL = bytes.size.toLong()
            crcOk = false
        } else {
            val de = dataEndL.toInt()
            val fileCrc = u16(bytes, de, true)
            if (fileCrc != 0 && crc(bytes, 0, de) != fileCrc) crcOk = false
            if (bytes.size > de + 2) warnings.add("CHAINED_FIT_IGNORED")
        }
        if (!crcOk && !warnings.contains("TRUNCATED")) warnings.add("CRC_MISMATCH")
        val dataEnd = dataEndL.toInt()

        val defs = arrayOfNulls<MsgDef>(16)
        var pos = headerSize
        var lastTs = 0L

        while (pos < dataEnd) {
            val hdr = u8(bytes, pos++)
            val localType: Int
            var isDef = false
            var hasDev = false
            var compressed = false
            var timeOffset = 0
            if (hdr and 0x80 != 0) {
                compressed = true
                localType = (hdr shr 5) and 0x03
                timeOffset = hdr and 0x1F
            } else {
                isDef = (hdr and 0x40) != 0
                hasDev = (hdr and 0x20) != 0
                localType = hdr and 0x0F
            }

            if (isDef) {
                if (pos + 5 > dataEnd) { warnings.add("TRUNCATED"); break }
                pos += 1 // reserved
                val arch = u8(bytes, pos++)
                val le = arch == 0
                val global = u16(bytes, pos, le)
                pos += 2
                val count = u8(bytes, pos++)
                if (pos + count * 3 > dataEnd) { warnings.add("TRUNCATED"); break }
                val fields = ArrayList<FieldDef>(count)
                var total = 0
                for (i in 0 until count) {
                    val size = u8(bytes, pos + 1)
                    fields.add(FieldDef(u8(bytes, pos), size, u8(bytes, pos + 2)))
                    total += size
                    pos += 3
                }
                var devBytes = 0
                if (hasDev) {
                    if (pos >= dataEnd) { warnings.add("TRUNCATED"); break }
                    val dc = u8(bytes, pos++)
                    if (pos + dc * 3 > dataEnd) { warnings.add("TRUNCATED"); break }
                    for (i in 0 until dc) {
                        devBytes += u8(bytes, pos + 1)
                        pos += 3
                    }
                }
                defs[localType] = MsgDef(global, le, fields, total + devBytes)
                continue
            }

            val def = defs[localType]
            if (def == null) { warnings.add("TRUNCATED"); break }
            if (pos + def.totalSize > dataEnd) { warnings.add("TRUNCATED"); break }

            if (compressed) {
                lastTs += ((timeOffset - (lastTs and 0x1F).toInt()) and 0x1F).toLong()
            }

            val g = def.global
            val interesting = g == 0 || g == 12 || g == 18 || g == 19 || g == 20 || g == 21
            if (interesting) {
                val f = HashMap<Int, Long>(16)
                var off = pos
                for (fd in def.fields) {
                    if (fd.size > 0 && (fd.baseType and 0x1F) <= 13) {
                        val v = readNumber(bytes, off, fd.size, fd.baseType, def.littleEndian)
                        if (v != null) f[fd.num] = v
                    }
                    off += fd.size
                }
                val ts = f[253]
                if (ts != null) lastTs = ts
                val curTs: Long? = if (compressed) lastTs else ts
                when (g) {
                    0 -> {
                        out.manufacturer = f[1]?.toInt()
                        out.product = f[2]?.toInt()
                    }
                    12 -> if (out.sport == null) {
                        out.sport = f[0]?.toInt()
                        out.subSport = f[1]?.toInt()
                    }
                    18 -> if (out.sessionStartTs == null) {
                        out.sessionStartTs = f[2]
                        if (f.containsKey(5)) out.sport = f[5]?.toInt() ?: out.sport
                        if (f.containsKey(6)) out.subSport = f[6]?.toInt() ?: out.subSport
                        out.totalElapsedSec = f[7]?.let { it / 1000.0 }
                        out.totalTimerSec = f[8]?.let { it / 1000.0 }
                        out.totalDistanceM = f[9]?.let { it / 100.0 }
                    }
                    19 -> out.laps.add(FitLap(f[2], f[7]?.let { it / 1000.0 }))
                    21 -> {
                        val ev = f[0]
                        val et = f[1]
                        if (curTs != null && ev == 0L && et != null) {
                            out.events.add(FitRawEvent(curTs, 0, et.toInt()))
                        }
                    }
                    20 -> if (curTs != null) {
                        val enhAlt = f[78]
                        val alt = when {
                            enhAlt != null -> enhAlt / 5.0 - 500.0
                            f.containsKey(2) -> f[2]!! / 5.0 - 500.0
                            else -> null
                        }
                        val enhSpd = f[73]
                        val legSpd = f[6]
                        // Huawei writes 64536 (0xFC18, signed -1000) in uint16 field 6 as a missing-speed sentinel.
                        val speed = when {
                            enhSpd != null -> enhSpd / 1000.0
                            legSpd != null && legSpd < 64536L -> legSpd / 1000.0
                            else -> null
                        }
                        val cadRaw = f[4]
                        val cad = if (cadRaw != null) {
                            cadRaw.toDouble() + (f[53]?.let { it / 128.0 } ?: 0.0)
                        } else null
                        out.records.add(
                            FitRawRecord(
                                ts = curTs,
                                lat = f[0]?.let { it * SEMI },
                                lon = f[1]?.let { it * SEMI },
                                alt = alt,
                                hr = f[3]?.toInt(),
                                cad = cad,
                                dist = f[5]?.let { it / 100.0 },
                                speed = speed
                            )
                        )
                    }
                }
            }
            pos += def.totalSize
        }
        return out
    }
}
