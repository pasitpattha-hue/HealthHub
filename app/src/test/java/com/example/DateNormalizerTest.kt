package com.example

import com.example.util.DateNormalizer
import org.junit.Assert.assertEquals
import org.junit.Test

class DateNormalizerTest {

    @Test
    fun convertsExcelSerialNumbersToIsoAndDisplayDates() {
        assertEquals("2026-12-05", DateNormalizer.excelSerialToIsoDate(46361.0))
        assertEquals("2026-12-05", DateNormalizer.normalizeToIsoDate(46361.0))
        assertEquals("2026-12-05", DateNormalizer.normalizeToIsoDate(46361.75))
        assertEquals("2026-12-05", DateNormalizer.normalizeToIsoDate("46361.0"))
        assertEquals("2026-12-05", DateNormalizer.normalizeToIsoDate("46361"))
        assertEquals("05/12/2026", DateNormalizer.normalizeToDisplayDate(46361.0))
    }

    @Test
    fun convertsSlashAndIsoDatesReliably() {
        assertEquals("2026-11-01", DateNormalizer.normalizeToIsoDate("01/11/2026"))
        assertEquals("2026-01-05", DateNormalizer.normalizeToIsoDate("5/1/2026"))
        assertEquals("2026-11-04", DateNormalizer.normalizeToIsoDate("04/11/2569"))
        assertEquals("2026-07-01", DateNormalizer.normalizeToIsoDate("2026-07-01 19:29"))
        assertEquals("2026-11-15", DateNormalizer.normalizeToIsoDate("2026-11-15T08:30:00"))
        assertEquals("2026-12-05", DateNormalizer.normalizeToIsoDate("Date(2026,11,5)"))
        assertEquals("01/11/2026", DateNormalizer.normalizeToDisplayDate("2026-11-01"))
    }

    @Test
    fun rejectsInvalidDatesAndNonDateText() {
        assertEquals("", DateNormalizer.normalizeToIsoDate(""))
        assertEquals("", DateNormalizer.normalizeToIsoDate(null))
        assertEquals("", DateNormalizer.normalizeToIsoDate("อาหารว่าง"))
        assertEquals("", DateNormalizer.normalizeToIsoDate("🍽️ รายละเอียดมื้ออาหารประจำวันล่าสุด (04/11/2026)"))
        assertEquals("", DateNormalizer.normalizeToIsoDate("30/02/2026"))
        assertEquals("", DateNormalizer.normalizeToIsoDate(120))
        assertEquals("", DateNormalizer.normalizeToIsoDate("120"))
    }
}
