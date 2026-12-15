package com.example.domain.curve

import com.example.data.health.ActivityFileFormat
import com.example.data.health.ActivityParseResult
import com.example.data.health.ActivitySource
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import kotlin.math.abs

/**
 * Entry point for `.fit` / `.tcx` (optionally gzipped) bytes. Never throws: every failure maps to a
 * [ActivityParseResult.Failure] with a Thai message. Pure JVM (no android.*).
 * Mirrors desktop/src/utils/activity/index.ts.
 */
object ActivityFileParser {

    const val MAX_ACTIVITY_BYTES = 50 * 1024 * 1024

    private fun err(code: String) = ActivityParseResult.Failure(code, ACTIVITY_ERROR_MESSAGES_TH[code].orEmpty())

    private class TooLargeException : Exception()

    private fun gunzip(bytes: ByteArray): ByteArray {
        GZIPInputStream(ByteArrayInputStream(bytes)).use { input ->
            val out = ByteArrayOutputStream(bytes.size * 4)
            val buf = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val read = input.read(buf)
                if (read < 0) break
                total += read
                if (total > MAX_ACTIVITY_BYTES) throw TooLargeException()
                out.write(buf, 0, read)
            }
            return out.toByteArray()
        }
    }

    fun sha256Hex16(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(16)
        for (i in 0 until 8) sb.append(String.format("%02x", digest[i].toInt() and 0xFF))
        return sb.toString()
    }

    private fun fitToRaw(bytes: ByteArray): RawActivity {
        val r = FitDecoder.decode(bytes)
        val epoch = FitDecoder.FIT_EPOCH_OFFSET_SEC
        val tsCount = HashMap<Long, Int>(r.records.size)
        for (rec in r.records) tsCount[rec.ts] = (tsCount[rec.ts] ?: 0) + 1
        val hasGps = r.records.any { it.lat != null && it.lon != null }
        val filtered = if (hasGps) {
            r.records.filter { rec ->
                !((tsCount[rec.ts] ?: 0) > 2 &&
                    rec.lat == null && rec.lon == null &&
                    rec.hr == null && rec.cad == null && rec.dist == null)
            }
        } else {
            r.records
        }
        val negOne = filtered.count { rec -> rec.alt != null && abs(rec.alt + 1.0) < 1e-6 }
        val above10 = filtered.count { rec -> rec.alt != null && rec.alt > 10.0 }
        val stripNegOneAlt = filtered.isNotEmpty() && negOne >= filtered.size * 0.2 && above10 >= filtered.size * 0.1

        val points = filtered.map { rec ->
            RawPoint(
                tMs = (rec.ts + epoch) * 1000,
                lat = rec.lat,
                lon = rec.lon,
                alt = if (stripNegOneAlt && rec.alt != null && abs(rec.alt + 1.0) < 1e-6) null else rec.alt,
                hr = rec.hr?.toDouble(),
                cadRpm = rec.cad,
                distM = rec.dist,
                speed = rec.speed
            )
        }
        val timerGaps = ArrayList<TimerGap>()
        var stop: Long? = null
        for (e in r.events.sortedBy { it.ts }) {
            if (e.eventType == 4 || e.eventType == 1 || e.eventType == 9) {
                if (stop == null) stop = e.ts
            } else if (e.eventType == 0 && stop != null) {
                if (e.ts > stop) timerGaps.add(TimerGap((stop + epoch) * 1000, (e.ts + epoch) * 1000))
                stop = null
            }
        }
        val mfr = r.manufacturer
        val prod = r.product
        val deviceHint = if (mfr != null) "fit:$mfr${if (prod != null) "/$prod" else ""}" else null
        return RawActivity(
            format = ActivityFileFormat.FIT,
            sportLabel = SessionNormalizer.fitSportLabel(r.sport, r.subSport),
            points = points,
            trackStarts = emptyList(),
            timerGaps = timerGaps,
            deviceHint = deviceHint,
            warnings = r.warnings.toList()
        )
    }

    private fun looksLikeTcx(bytes: ByteArray): Boolean {
        val len = minOf(bytes.size, 600)
        var head = String(bytes, 0, len, Charsets.UTF_8)
        if (head.startsWith("\uFEFF")) head = head.substring(1)
        return head.contains("<TrainingCenterDatabase")
    }

    private fun looksLikeGpx(bytes: ByteArray): Boolean {
        val len = minOf(bytes.size, 600)
        var head = String(bytes, 0, len, Charsets.UTF_8)
        if (head.startsWith("\uFEFF")) head = head.substring(1)
        return head.contains("<gpx")
    }

    fun parse(
        input: ByteArray?,
        fileName: String,
        source: ActivitySource? = null,
        driveFileId: String? = null,
        driveModifiedTime: String? = null,
        idKey: String? = null
    ): ActivityParseResult {
        try {
            if (input == null || input.isEmpty()) return err("EMPTY_FILE")
            if (input.size > MAX_ACTIVITY_BYTES) return err("TOO_LARGE")
            var bytes = input
            if (bytes.size >= 2 && bytes[0] == 0x1F.toByte() && bytes[1] == 0x8B.toByte()) {
                bytes = try {
                    gunzip(bytes)
                } catch (_: TooLargeException) {
                    return err("TOO_LARGE")
                } catch (_: Exception) {
                    return err("GZIP_FAILED")
                }
                if (bytes.isEmpty()) return err("EMPTY_FILE")
            }
            val src = source ?: if (driveFileId != null) ActivitySource.DRIVE else ActivitySource.LOCAL
            val key = idKey ?: driveFileId ?: sha256Hex16(bytes)
            val opts = NormalizeOptions(fileName, src, key, driveFileId, driveModifiedTime)
            if (FitDecoder.isFit(bytes)) {
                return try {
                    SessionNormalizer.normalize(fitToRaw(bytes), opts)
                } catch (_: FitDecoder.FitHeaderException) {
                    err("CORRUPT_HEADER")
                } catch (_: Exception) {
                    err("NO_RECORDS")
                }
            }
            if (looksLikeTcx(bytes)) {
                return try {
                    SessionNormalizer.normalize(TcxParser.parse(bytes), opts)
                } catch (_: XmlInvalidException) {
                    err("XML_INVALID")
                } catch (_: Exception) {
                    err("NO_RECORDS")
                }
            }
            if (looksLikeGpx(bytes)) {
                return try {
                    SessionNormalizer.normalize(GpxParser.parse(bytes), opts)
                } catch (_: XmlInvalidException) {
                    err("XML_INVALID")
                } catch (_: Exception) {
                    err("NO_RECORDS")
                }
            }
            val lower = fileName.lowercase()
            if (lower.endsWith(".tcx") || lower.endsWith(".tcx.gz") ||
                lower.endsWith(".gpx") || lower.endsWith(".gpx.gz")
            ) return err("XML_INVALID")
            if (lower.endsWith(".fit") || lower.endsWith(".fit.gz")) return err("CORRUPT_HEADER")
            return err("UNSUPPORTED_FORMAT")
        } catch (_: Throwable) {
            return err("NO_RECORDS")
        }
    }
}
