package com.example.domain.curve

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.max

/** Display-only link between a curve session and an existing workout row ("มีกราฟ" chip). */
object CurveMatching {

    private val BANGKOK: ZoneId = ZoneId.of("Asia/Bangkok")

    /**
     * Matches when the Asia/Bangkok calendar date equals [workoutDateIso] (`yyyy-MM-dd`; the workout row has no
     * start time) and the distance differs by <= 10% (or either distance is missing).
     */
    fun matchesWorkout(startIso: String, curveDistM: Int?, workoutDateIso: String, workoutKm: Double): Boolean {
        val curveDate = runCatching { Instant.parse(startIso).atZone(BANGKOK).toLocalDate() }.getOrNull() ?: return false
        val wDate = runCatching { LocalDate.parse(workoutDateIso.trim().take(10)) }.getOrNull() ?: return false
        if (curveDate != wDate) return false
        if (curveDistM == null || curveDistM <= 0 || workoutKm <= 0.0) return true
        val wM = workoutKm * 1000.0
        return abs(curveDistM - wM) / max(curveDistM.toDouble(), wM) <= 0.10
    }
}
