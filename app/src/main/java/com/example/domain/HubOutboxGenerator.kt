package com.example.domain

import com.example.data.local.MedicalVisitEntity
import com.example.data.local.MedicationEntity
import com.example.data.local.VaccineEntity
import com.example.util.DateNormalizer
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToLong

data class HubLedgerEvent(
    val externalRefId: String,
    val sourceApp: String = "health_hub",
    val sourceYear: Int,
    val type: String, // income | expense
    val subCategory: String,
    val amount: Double,
    val date: String,
    val title: String,
    val note: String = "",
    val suggestedWalletId: String = "",
    val taxDeductible: Boolean,
    val taxCategory: String, // health_insurance | life_insurance | parent_health_insurance | other
    val linkedEntityId: String,
    val status: String = "pending_review",
    val updatedAt: String
)

data class UpcomingObligation(
    val obligationId: String,
    val sourceApp: String = "health_hub",
    val title: String,
    val dueDate: String,
    val estimatedAmount: Double,
    val confidence: String, // exact | historical_avg | baseline
    val remainingDays: Int,
    val categoryHint: String,
    val updatedAt: String
)

/**
 * Generates Money Expense Hub Outbox (`HUB_OUTBOX`) and `UPCOMING_OBLIGATIONS`
 * events matching the Shared 4-App Hub Contract.
 */
object HubOutboxGenerator {

    fun roundMoney(amount: Double): Double {
        if (!amount.isFinite()) return 0.0
        return (amount * 100.0).roundToLong() / 100.0
    }

    fun computeNetOutOfPocket(
        totalCost: Double,
        claimStatus: String,
        claimAmount: Double
    ): Double {
        val safeCost = roundMoney(totalCost).coerceAtLeast(0.0)
        val safeClaim = if (claimStatus.equals("approved", ignoreCase = true)) {
            roundMoney(claimAmount).coerceAtLeast(0.0)
        } else {
            0.0
        }
        return roundMoney((safeCost - safeClaim).coerceAtLeast(0.0))
    }

    fun buildHubOutbox(
        visits: List<MedicalVisitEntity>,
        medications: List<MedicationEntity>,
        vaccines: List<VaccineEntity>,
        sourceYear: Int = 2026,
        updatedAt: String = LocalDate.now().toString()
    ): List<HubLedgerEvent> {
        val events = mutableListOf<HubLedgerEvent>()

        for (visit in visits) {
            val visitIso = DateNormalizer.normalizeToIsoDate(visit.date).ifBlank { "$sourceYear-01-01" }
            val visitYear = visitIso.take(4).toIntOrNull() ?: sourceYear
            val cost = roundMoney(visit.totalCost)
            if (cost > 0.0) {
                events.add(
                    HubLedgerEvent(
                        externalRefId = visit.externalRefId.ifBlank { "hh_visit_${visit.visitId}" },
                        sourceYear = visitYear,
                        type = "expense",
                        subCategory = "ค่ารักษาพยาบาล",
                        amount = cost,
                        date = visitIso,
                        title = "${visit.hospital.ifBlank { "คลินิก/โรงพยาบาล" }}: ${visit.diagnosis.ifBlank { visit.symptoms.ifBlank { "ตรวจรักษา" } }}",
                        note = visit.notes,
                        taxDeductible = true,
                        taxCategory = "health_insurance",
                        linkedEntityId = visit.visitId,
                        updatedAt = updatedAt
                    )
                )
            }

            val claimAmt = roundMoney(visit.claimAmount)
            if (visit.insuranceClaimStatus.equals("approved", ignoreCase = true) && claimAmt > 0.0) {
                val claimIso = DateNormalizer.normalizeToIsoDate(visit.claimReceivedDate).ifBlank { visitIso }
                val claimYear = claimIso.take(4).toIntOrNull() ?: visitYear
                events.add(
                    HubLedgerEvent(
                        externalRefId = visit.claimRefId.ifBlank { "hh_claim_${visit.visitId}" },
                        sourceYear = claimYear,
                        type = "income",
                        subCategory = "เคลมประกันสุขภาพ",
                        amount = claimAmt,
                        date = claimIso,
                        title = "เคลมประกันสุขภาพ: ${visit.hospital.ifBlank { visit.visitId }}",
                        note = "รับชดเชยจาก Visit ${visit.visitId}",
                        taxDeductible = false,
                        taxCategory = "other",
                        linkedEntityId = visit.visitId,
                        updatedAt = updatedAt
                    )
                )
            }
        }

        for (med in medications) {
            val cost = roundMoney(med.cost)
            if (cost <= 0.0) continue
            val medIso = DateNormalizer.normalizeToIsoDate(med.startDate).ifBlank { "$sourceYear-01-01" }
            val medYear = medIso.take(4).toIntOrNull() ?: sourceYear
            events.add(
                HubLedgerEvent(
                    externalRefId = "hh_med_${med.medId}",
                    sourceYear = medYear,
                    type = "expense",
                    subCategory = "ค่ายาและเวชภัณฑ์",
                    amount = cost,
                    date = medIso,
                    title = "ยา: ${med.name}${if (med.dosage.isNotBlank()) " (${med.dosage})" else ""}",
                    note = med.schedule.ifBlank { med.notes },
                    taxDeductible = true,
                    taxCategory = "health_insurance",
                    linkedEntityId = med.medId,
                    updatedAt = updatedAt
                )
            )
        }

        for (vax in vaccines) {
            val cost = roundMoney(vax.cost)
            if (cost <= 0.0) continue
            val vaxIso = DateNormalizer.normalizeToIsoDate(vax.dateAdministered).ifBlank { "$sourceYear-01-01" }
            val vaxYear = vaxIso.take(4).toIntOrNull() ?: sourceYear
            events.add(
                HubLedgerEvent(
                    externalRefId = vax.externalRefId.ifBlank { "hh_vax_${vax.vaccineId}" },
                    sourceYear = vaxYear,
                    type = "expense",
                    subCategory = "ค่าวัคซีน",
                    amount = cost,
                    date = vaxIso,
                    title = "วัคซีน: ${vax.name} (เข็มที่ ${vax.doseNumber})",
                    note = listOf(vax.hospital, vax.lotNumber).filter { it.isNotBlank() }.joinToString(" • "),
                    taxDeductible = true,
                    taxCategory = "health_insurance",
                    linkedEntityId = vax.vaccineId,
                    updatedAt = updatedAt
                )
            )
        }

        return events.sortedByDescending { it.date }
    }

    fun buildUpcomingObligations(
        vaccines: List<VaccineEntity>,
        visits: List<MedicalVisitEntity>,
        todayIso: String = LocalDate.now().toString(),
        updatedAt: String = todayIso
    ): List<UpcomingObligation> {
        val today = try { LocalDate.parse(todayIso) } catch (_: Exception) { LocalDate.now() }
        val obligations = mutableListOf<UpcomingObligation>()

        for (vax in vaccines) {
            val boosterIso = DateNormalizer.normalizeToIsoDate(vax.nextBoosterDate)
            if (boosterIso.isBlank()) continue
            val due = try { LocalDate.parse(boosterIso) } catch (_: Exception) { continue }
            val days = ChronoUnit.DAYS.between(today, due).toInt()
            if (days < -7) continue

            obligations.add(
                UpcomingObligation(
                    obligationId = "hh_vax_booster_${vax.vaccineId}",
                    title = "ฉีดวัคซีนเข็มกระตุ้น: ${vax.name} (เข็ม ${vax.doseNumber + 1})",
                    dueDate = boosterIso,
                    estimatedAmount = roundMoney(vax.cost),
                    confidence = if (vax.cost > 0.0) "historical_avg" else "baseline",
                    remainingDays = days,
                    categoryHint = "vaccine_booster",
                    updatedAt = updatedAt
                )
            )
        }

        for (visit in visits) {
            val followUpIso = DateNormalizer.normalizeToIsoDate(visit.followUpDate)
            if (followUpIso.isBlank()) continue
            val due = try { LocalDate.parse(followUpIso) } catch (_: Exception) { continue }
            val days = ChronoUnit.DAYS.between(today, due).toInt()
            if (days < -7) continue

            obligations.add(
                UpcomingObligation(
                    obligationId = "hh_followup_${visit.visitId}",
                    title = "นัดติดตามอาการ: ${visit.hospital} (${visit.diagnosis.ifBlank { "Follow-up" }})",
                    dueDate = followUpIso,
                    estimatedAmount = roundMoney(visit.totalCost),
                    confidence = if (visit.totalCost > 0.0) "historical_avg" else "baseline",
                    remainingDays = days,
                    categoryHint = "medical_followup",
                    updatedAt = updatedAt
                )
            )
        }

        return obligations.sortedBy { it.dueDate }
    }
}
