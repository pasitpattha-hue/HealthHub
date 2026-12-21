package com.example.domain.curve

import com.example.data.health.CurveCritique
import com.example.data.health.CurveSummary
import com.example.ui.theme.AppLanguage
import java.time.Instant
import java.util.Locale
import kotlin.math.floor

/**
 * Deterministic offline critique: same [CurveSummary] -> same strings.
 * Thai text is a 1:1 port of desktop/src/utils/curveHeuristicCoach.ts; English mirrors it.
 * Field names keep the `...Th` suffix (hh.curve.v1) but carry the requested language.
 */
object CurveHeuristicCoach {

    private fun n(v: Double?): String = CurveSummaryJson.num(v)
    private fun n(v: Int?): String = v?.toString() ?: "-"

    private fun fmtPace(p: Double?): String {
        if (p == null) return "-"
        val m = floor(p).toInt()
        val s = floor((p - m) * 60 + 0.5).toInt()
        return if (s == 60) "${m + 1}:00" else "$m:${s.toString().padStart(2, '0')}"
    }

    private fun sportName(sport: String, th: Boolean): String = if (th) {
        when (sport) {
            "running" -> "วิ่ง"
            "trail_running" -> "วิ่งเทรล"
            "walking" -> "เดิน"
            "hiking" -> "เดินป่า/ฮันไทก์"
            "cycling" -> "ปั่นจักรยาน"
            "treadmill" -> "วิ่งลู่"
            else -> "ออกกำลังกาย"
        }
    } else {
        when (sport) {
            "running" -> "Run"
            "trail_running" -> "Trail run"
            "walking" -> "Walk"
            "hiking" -> "Hike"
            "cycling" -> "Ride"
            "treadmill" -> "Treadmill run"
            else -> "Workout"
        }
    }

    fun critique(
        s: CurveSummary,
        language: AppLanguage = AppLanguage.TH,
        createdAtIso: String = Instant.now().toString(),
        concurrentMetrics: ConcurrentMetricsContext? = null
    ): CurveCritique {
        val th = language == AppLanguage.TH
        fun t(thText: String, enText: String) = if (th) thText else enText

        val sess = s.session
        val flags = s.flags.toSet()
        val km = sess.distM?.let { String.format(Locale.US, "%.2f", it / 1000.0) }
        val mins = floor(sess.movingSec / 60.0 + 0.5).toInt()
        val isDailyWalk = concurrentMetrics?.activityCategory == ActivityCategory.DAILY_WALK

        val headline = buildString {
            append(if (isDailyWalk) t("เดินระหว่างวัน", "Daily walk") else sportName(sess.sport.wire, th))
            if (km != null) append(t(" $km กม.", " $km km"))
            append(t(" ใน $mins นาที", " in $mins min"))
            if (sess.avgPace != null) append(t(" เพซเฉลี่ย ${fmtPace(sess.avgPace)} /กม.", ", avg pace ${fmtPace(sess.avgPace)} /km"))
            if (sess.avgHr != null) append(t(" HR เฉลี่ย ${sess.avgHr} bpm", ", avg HR ${sess.avgHr} bpm"))
            append('.')
        }

        // pacing
        var pacing = when {
            "positive_split" in flags -> t(
                "ครึ่งหลังช้ากว่าครึ่งแรกเกิน 3% (positive split) แปลว่าออกตัวเร็วเกินกำลังช่วงต้น",
                "The second half was more than 3% slower than the first (positive split), so the start was likely too fast"
            )
            "negative_split" in flags -> t(
                "ครึ่งหลังเร็วกว่าครึ่งแรกเกิน 3% (negative split) การคุมเพซดี",
                "The second half was more than 3% faster than the first (negative split): well paced"
            )
            s.splits.any { it.pace != null } -> t(
                "เพซครึ่งแรกและครึ่งหลังใกล้เคียงกัน (ต่างไม่เกิน 3%) คุมจังหวะได้สม่ำเสมอ",
                "First and second half pace were within 3%: steady pacing"
            )
            else -> t("ข้อมูลเพซไม่พอสำหรับประเมินการคุมจังหวะ", "Not enough pace data to judge pacing")
        }
        if ("late_fade" in flags) {
            pacing += t(" และช่วงสุดท้ายช้าลงชัดเจน (เกิน 8% จากเพซกลาง)", " and the final stretch slowed clearly (over 8% vs median pace)")
        }
        pacing += "."

        // terrain
        val tr = s.terrain
        var terrain: String
        if (tr.status != com.example.data.health.MetricStatus.OK) {
            terrain = if (tr.status == com.example.data.health.MetricStatus.NO_ALTITUDE) {
                t("ไม่มีข้อมูลความสูงที่เชื่อถือได้ จึงวิเคราะห์ภูมิประเทศไม่ได้", "No reliable altitude data, so terrain cannot be analysed")
            } else {
                t("ไม่มีข้อมูลระยะทางพอสำหรับแยกภูมิประเทศ", "Not enough distance data to split by terrain")
            }
        } else {
            val parts = ArrayList<String>()
            tr.up?.let { parts.add(t("ทางขึ้น ${n(it.pctTime)}% ของเวลา เพซ ${fmtPace(it.pace)} HR ${n(it.hr)}", "Uphill ${n(it.pctTime)}% of time, pace ${fmtPace(it.pace)} HR ${n(it.hr)}")) }
            tr.flat?.let { parts.add(t("ทางราบ ${n(it.pctTime)}% เพซ ${fmtPace(it.pace)} HR ${n(it.hr)}", "Flat ${n(it.pctTime)}% pace ${fmtPace(it.pace)} HR ${n(it.hr)}")) }
            tr.down?.let { parts.add(t("ทางลง ${n(it.pctTime)}% เพซ ${fmtPace(it.pace)} HR ${n(it.hr)}", "Downhill ${n(it.pctTime)}% pace ${fmtPace(it.pace)} HR ${n(it.hr)}")) }
            terrain = if (parts.isNotEmpty()) parts.joinToString(" | ")
            else t("ช่วงภูมิประเทศแต่ละแบบสั้นเกินไปที่จะประเมิน", "Each terrain type was too short to assess")
            if (s.cadenceDecay.overstride.flag) {
                terrain += t(
                    " | ขาลงจังหวะก้าวลดลงแต่ก้าวยาวขึ้น มีสัญญาณก้าวเกิน (overstride)",
                    " | Downhill cadence dropped while stride grew: possible overstride"
                )
            }
        }
        terrain += "."

        // fatigue
        val f = ArrayList<String>()
        val d = s.cardiacDrift
        if (d.status == com.example.data.health.MetricStatus.OK && d.pct != null) {
            val lvl = when {
                d.pct < 5 -> t("หัวใจกับความเร็วสัมพันธ์กันดี", "HR and speed stayed well coupled")
                d.pct <= 10 -> t("หัวใจเริ่มทำงานหนักขึ้นปานกลางเมื่อเทียบกับความเร็ว", "HR worked moderately harder relative to speed")
                else -> t("หัวใจทำงานหนักขึ้นมากเมื่อเทียบกับความเร็ว", "HR worked much harder relative to speed")
            }
            val caveat = if (d.terrainConfounded) t(" แต่ภูมิประเทศสองครึ่งต่างกัน ค่านี้จึงอาจคลาดเคลื่อน", " but the two halves had different terrain, so this may be skewed") else ""
            f.add("Cardiac drift ${n(d.pct)}% ($lvl$caveat)")
        } else {
            f.add(t("Cardiac drift ประเมินไม่ได้ (ข้อมูลไม่พอ)", "Cardiac drift unavailable (not enough data)"))
        }
        val c = s.cadenceDecay
        if (c.status == com.example.data.health.MetricStatus.OK && c.pct != null) {
            val lvl = when {
                c.pct <= 3 -> t("คงที่", "stable")
                c.pct <= 7 -> t("ลดลงเล็กน้อย", "mildly lower")
                else -> t("ลดลงชัดเจน", "notably lower")
            }
            f.add(t("จังหวะก้าวช่วงท้ายเทียบช่วงต้น $lvl (${n(c.pct)}%)", "Late-run cadence vs early run: $lvl (${n(c.pct)}%)"))
        } else {
            f.add(t("การเปลี่ยนจังหวะก้าวประเมินไม่ได้", "Cadence change unavailable"))
        }
        val r = s.hrRecovery60s
        if (r.status == com.example.data.health.MetricStatus.OK && r.dropBpm != null) {
            val lvl = when {
                r.dropBpm >= 25 -> t("ดี", "good")
                r.dropBpm >= 12 -> t("ปานกลาง", "fair")
                else -> t("ค่อนข้างน้อย", "low")
            }
            f.add(t("HR ลดลง ${r.dropBpm} bpm ใน 60 วินาทีหลังจุดสูงสุด ($lvl)", "HR fell ${r.dropBpm} bpm within 60 s after the peak ($lvl)"))
        } else if ("peak_near_end" in flags || r.status == com.example.data.health.MetricStatus.INSUFFICIENT_POST_PEAK) {
            f.add(t("จุด HR สูงสุดอยู่ใกล้ท้ายไฟล์ จึงวัดการฟื้นตัว 60 วินาทีไม่ได้", "The HR peak was near the end of the file, so 60 s recovery could not be measured"))
        } else {
            f.add(t("การฟื้นตัวของ HR ประเมินไม่ได้", "HR recovery unavailable"))
        }
        val ctxNote = concurrentMetrics?.let { ctx ->
            val bits = mutableListOf<String>()
            ctx.sameDaySleep?.takeIf { it.score > 0 || it.avgHrvMs > 0 }?.let { sl ->
                val sPart = buildString {
                    if (sl.score > 0) append(t("คะแนน ${sl.score}", "score ${sl.score}"))
                    if (sl.avgHrvMs > 0) {
                        if (isNotEmpty()) append(" ")
                        append("HRV ${sl.avgHrvMs}ms")
                    }
                }
                bits.add(t("การนอนวันเดียวกัน $sPart", "Same-day sleep $sPart"))
            }
            ctx.driveCompanion?.let { dc ->
                dc.windowAvgSpo2?.let { bits.add("SpO2 $it%") }
                dc.windowAvgStress?.let { bits.add("Stress $it") }
                dc.dailyTotalSteps?.let { bits.add(t("ก้าวทั้งวัน $it", "Daily steps $it")) }
            }
            ctx.sameDayNutrition?.takeIf { it.intakeKcal > 0 }?.let { nut ->
                bits.add(t("โภชนาการ ${nut.intakeKcal} kcal (P ${nut.proteinG}g)", "Nutrition ${nut.intakeKcal} kcal (P ${nut.proteinG}g)"))
            }
            if (bits.isEmpty()) "" else t(" ค่าสุขภาพร่วม: ", " Concurrent context: ") + bits.joinToString(" • ") + "."
        }.orEmpty()
        val fatigue = f.joinToString(" | ") + "." + ctxNote + t(
            " (ผลนี้เป็นข้อมูลประกอบการฝึก ไม่ใช่คำแนะนำทางการแพทย์)",
            " (Training information only, not medical advice)"
        )

        // recommendations (fixed order, first 3)
        val rec = ArrayList<String>()
        if (d.status == com.example.data.health.MetricStatus.OK && d.pct != null && d.pct > 10 && !d.terrainConfounded) {
            rec.add(t(
                "ช่วงท้ายหัวใจทำงานหนักขึ้นเมื่อเทียบกับความเร็ว ลองคุมเพซครึ่งแรกให้ช้าลง 5–10 วินาที/กม. และเติมน้ำ/เกลือแร่",
                "Late in the run HR worked harder relative to speed. Slow the first half by 5-10 s/km and keep up fluids/electrolytes"
            ))
        }
        if ("positive_split" in flags) rec.add(t(
            "ออกตัวให้ช้าลงเล็กน้อยใน 2 กม.แรก แล้วค่อยเร่งเมื่ออุ่นเครื่องเสร็จ เพื่อลด positive split",
            "Start slightly easier in the first 2 km, then build once warmed up to reduce the positive split"
        ))
        if (s.cadenceDecay.overstride.flag) rec.add(t(
            "ทางลง: ก้าวสั้นลงและเพิ่มจังหวะก้าวให้ใกล้ทางราบ เพื่อลดแรงกระแทก",
            "Downhill: shorten your stride and raise cadence closer to flat-ground cadence to reduce impact"
        ))
        if (c.status == com.example.data.health.MetricStatus.OK && c.pct != null && c.pct > 7) rec.add(t(
            "จังหวะก้าวตกช่วงท้าย เพิ่มเวิร์กเอาต์ความแข็งแรงขา/แกนกลางลำตัว และฝึกวิ่งช่วงท้ายให้ล้า",
            "Cadence faded late. Add leg/core strength work and practise running the final stretch on tired legs"
        ))
        if (r.dropBpm != null && r.dropBpm < 12 && "peak_near_end" in flags) rec.add(t(
            "จุด HR สูงสุดอยู่ใกล้ท้าย ค่าการฟื้นตัวจึงจำกัด ลองเดินผ่อนต่ออีก 1–2 นาทีเพื่อวัดการฟื้นตัว",
            "The HR peak was near the end so recovery data is limited. Walk an extra 1-2 minutes to capture recovery"
        ))
        if ("hr_dropout" in flags) rec.add(t(
            "สัญญาณ HR ขาดช่วง ตรวจสายรัดนาฬิกาให้พอดีเพื่อข้อมูลที่แม่นยำขึ้น",
            "HR signal dropped out. Check the watch strap fit for more accurate data"
        ))
        if ("late_fade" in flags) rec.add(t(
            "ช่วงท้ายเพซตก ลองเพิ่มระยะวิ่งยาวทีละน้อยและกินพลังงานระหว่างวิ่ง",
            "Pace faded late. Build long-run distance gradually and fuel during the run"
        ))
        if (rec.isEmpty()) rec.add(t(
            "ข้อมูลรอบนี้ไม่พบสัญญาณผิดปกติเด่นชัด ทำต่อเนื่องและเพิ่มภาระทีละน้อย",
            "No standout warning signs in this session. Stay consistent and progress load gradually"
        ))

        return CurveCritique(
            source = "offline",
            model = null,
            headlineTh = headline,
            pacingTh = pacing,
            terrainTh = terrain,
            fatigueTh = fatigue,
            recommendationsTh = rec.take(3),
            createdAtIso = createdAtIso
        )
    }
}
