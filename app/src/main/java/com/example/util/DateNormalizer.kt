package com.example.util

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Normalizes mixed spreadsheet date values (DD/MM/YYYY strings, ISO YYYY-MM-DD
 * strings/timestamps, gviz Date(Y,M,D), and Excel/Google Sheets serial numbers
 * such as 46361.0) into standard ISO YYYY-MM-DD or DD/MM/YYYY display format.
 */
object DateNormalizer {

    private val EXCEL_EPOCH: LocalDate = LocalDate.of(1899, 12, 30)
    private const val MIN_EXCEL_SERIAL = 20_000.0
    private const val MAX_EXCEL_SERIAL = 80_000.0

    private val GVIZ_DATE_REGEX = Regex("""^Date\(\s*(\d{4})\s*,\s*(\d{1,2})\s*,\s*(\d{1,2})(?:\s*,.*)?\)$""", RegexOption.IGNORE_CASE)
    private val NUMERIC_SERIAL_REGEX = Regex("""^\d+(?:\.\d+)?$""")
    private val SLASH_DATE_REGEX = Regex("""^(\d{1,2})/(\d{1,2})/(\d{4})$""")
    private val ISO_DATE_REGEX = Regex("""^(\d{4})-(\d{1,2})-(\d{1,2})$""")
    private val DISPLAY_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.US)

    private fun normalizeYear(rawYear: Int): Int {
        return if (rawYear in 2400..2700) rawYear - 543 else rawYear
    }

    private fun safeLocalDate(year: Int, month: Int, day: Int): LocalDate? {
        if (year !in 1900..2150 || month !in 1..12 || day !in 1..31) return null
        return try {
            LocalDate.of(year, month, day)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Converts an Excel / Google Sheets serial number (e.g. 46361.0 -> 2026-12-05)
     * into ISO YYYY-MM-DD, returning empty string if out of bounds.
     */
    fun excelSerialToIsoDate(serial: Double): String {
        if (!serial.isFinite() || serial < MIN_EXCEL_SERIAL || serial > MAX_EXCEL_SERIAL) {
            return ""
        }
        return try {
            EXCEL_EPOCH.plusDays(serial.toLong()).toString()
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * Converts mixed date values (DD/MM/YYYY, YYYY-MM-DD, timestamps, gviz Date(Y,M,D),
     * or Excel serial numbers like 46361.0) into ISO YYYY-MM-DD.
     */
    fun normalizeToIsoDate(raw: Any?): String {
        if (raw == null || raw is Boolean) return ""
        if (raw is Number) {
            return excelSerialToIsoDate(raw.toDouble())
        }

        val clean = raw.toString().trim().replace("\"", "").replace("'", "")
        if (clean.isBlank()) return ""

        GVIZ_DATE_REGEX.matchEntire(clean)?.let { match ->
            val year = normalizeYear(match.groupValues[1].toIntOrNull() ?: return "")
            val month = (match.groupValues[2].toIntOrNull() ?: return "") + 1
            val day = match.groupValues[3].toIntOrNull() ?: return ""
            return safeLocalDate(year, month, day)?.toString() ?: ""
        }

        if (NUMERIC_SERIAL_REGEX.matches(clean)) {
            val serial = clean.toDoubleOrNull() ?: return ""
            return excelSerialToIsoDate(serial)
        }

        val datePart = clean.split(Regex("[\\sT]")).firstOrNull() ?: clean

        SLASH_DATE_REGEX.matchEntire(datePart)?.let { match ->
            val day = match.groupValues[1].toIntOrNull() ?: return ""
            val month = match.groupValues[2].toIntOrNull() ?: return ""
            val year = normalizeYear(match.groupValues[3].toIntOrNull() ?: return "")
            return safeLocalDate(year, month, day)?.toString() ?: ""
        }

        ISO_DATE_REGEX.matchEntire(datePart)?.let { match ->
            val year = normalizeYear(match.groupValues[1].toIntOrNull() ?: return "")
            val month = match.groupValues[2].toIntOrNull() ?: return ""
            val day = match.groupValues[3].toIntOrNull() ?: return ""
            return safeLocalDate(year, month, day)?.toString() ?: ""
        }

        return ""
    }

    /**
     * Converts any supported date value into DD/MM/YYYY display format.
     */
    fun normalizeToDisplayDate(raw: Any?): String {
        val iso = normalizeToIsoDate(raw)
        if (iso.isBlank()) return ""
        return try {
            LocalDate.parse(iso).format(DISPLAY_FORMATTER)
        } catch (_: Exception) {
            ""
        }
    }
}
