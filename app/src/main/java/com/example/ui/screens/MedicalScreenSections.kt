package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.IceProfileEntity
import com.example.data.local.LabResultEntity
import com.example.data.local.MedicalVisitEntity
import com.example.data.local.MedicationEntity
import com.example.data.local.VaccineEntity
import com.example.domain.HubOutboxGenerator
import com.example.domain.YearlyRolloverManager
import com.example.ui.components.CrystalButton
import com.example.ui.components.CrystalCard
import com.example.ui.components.CrystalPill
import com.example.ui.components.CrystalSurfaceWell
import com.example.ui.theme.ChillaxRoundedDisplayFamily
import com.example.ui.theme.CrystalGlassWell
import com.example.ui.theme.CrystalIce
import com.example.ui.theme.EmeraldMist
import com.example.ui.theme.SoftCoralRose
import com.example.ui.theme.SpecularBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarmChampagne
import com.example.ui.theme.tr
import java.util.Locale

@Composable
private fun MedicalInputField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, color = TextSecondary, fontSize = 11.sp) },
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary,
            focusedBorderColor = CrystalIce,
            unfocusedBorderColor = SpecularBorder,
            focusedContainerColor = CrystalGlassWell,
            unfocusedContainerColor = CrystalGlassWell
        )
    )
}

@Composable
internal fun MedicalVisitsTabSection(
    activeYear: Int,
    visits: List<MedicalVisitEntity>,
    onAddVisit: (MedicalVisitEntity) -> Unit,
    onDeleteVisit: (Long) -> Unit
) {
    var date by remember(activeYear) { mutableStateOf("$activeYear-12-05") }
    var hospital by remember { mutableStateOf("") }
    var diagnosis by remember { mutableStateOf("") }
    var cost by remember { mutableStateOf("") }
    var claimStatus by remember { mutableStateOf("none") }
    var claimAmount by remember { mutableStateOf("") }
    var followUp by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        CrystalCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = tr("🏥 เพิ่มประวัติพบแพทย์", "🏥 Add Medical Visit"),
                    color = CrystalIce,
                    fontFamily = ChillaxRoundedDisplayFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                MedicalInputField(tr("โรงพยาบาล / คลินิก", "Hospital / Clinic"), hospital, { hospital = it })
                MedicalInputField(tr("การวินิจฉัย / อาการ", "Diagnosis / Symptoms"), diagnosis, { diagnosis = it })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MedicalInputField(tr("วันที่ (YYYY-MM-DD)", "Date"), date, { date = it }, Modifier.weight(1f))
                    MedicalInputField(tr("ค่าใช้จ่าย (บาท)", "Total Cost"), cost, { cost = it }, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MedicalInputField(tr("เคลม (none/pending/approved)", "Claim Status"), claimStatus, { claimStatus = it }, Modifier.weight(1f))
                    MedicalInputField(tr("ยอดเคลม (บาท)", "Claim Amount"), claimAmount, { claimAmount = it }, Modifier.weight(1f))
                }
                MedicalInputField(tr("วันนัดติดตาม (ถ้ามี YYYY-MM-DD)", "Follow-up Date (optional)"), followUp, { followUp = it })
                CrystalButton(
                    text = tr("บันทึกประวัติพบแพทย์", "Save Medical Visit"),
                    icon = Icons.Default.Add,
                    onClick = {
                        if (hospital.isBlank()) return@CrystalButton
                        val vId = "MV-${System.currentTimeMillis()}"
                        val total = HubOutboxGenerator.roundMoney(cost.toDoubleOrNull() ?: 0.0)
                        val claim = HubOutboxGenerator.roundMoney(claimAmount.toDoubleOrNull() ?: 0.0)
                        onAddVisit(
                            MedicalVisitEntity(
                                visitId = vId,
                                date = date.trim(),
                                hospital = hospital.trim(),
                                diagnosis = diagnosis.trim(),
                                totalCost = total,
                                insuranceClaimStatus = claimStatus.trim().lowercase().ifBlank { "none" },
                                claimAmount = claim,
                                netOutOfPocket = HubOutboxGenerator.computeNetOutOfPocket(total, claimStatus, claim),
                                claimReceivedDate = if (claimStatus.equals("approved", true)) date.trim() else "",
                                externalRefId = "hh_visit_$vId",
                                claimRefId = "hh_claim_$vId",
                                followUpDate = followUp.trim()
                            )
                        )
                        hospital = ""; diagnosis = ""; cost = ""; claimAmount = ""; followUp = ""
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        visits.forEach { v ->
            CrystalSurfaceWell(modifier = Modifier.fillMaxWidth(), cornerRadius = 14.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(text = v.hospital, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            CrystalPill(text = v.insuranceClaimStatus, accentColor = if (v.insuranceClaimStatus == "approved") EmeraldMist else WarmChampagne)
                        }
                        Text(text = "${v.date} • ${v.diagnosis.ifBlank { v.symptoms }}", color = TextSecondary, fontSize = 11.sp)
                        Text(
                            text = "฿${String.format(Locale.US, "%,.2f", v.totalCost)} • Net ฿${String.format(Locale.US, "%,.2f", v.netOutOfPocket)}",
                            color = CrystalIce,
                            fontSize = 11.sp
                        )
                    }
                    IconButton(onClick = { onDeleteVisit(v.id) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = SoftCoralRose)
                    }
                }
            }
        }
    }
}

@Composable
internal fun MedicationsTabSection(
    activeYear: Int,
    medications: List<MedicationEntity>,
    onAddMedication: (MedicationEntity) -> Unit,
    onDeleteMedication: (Long) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var dosage by remember { mutableStateOf("") }
    var schedule by remember { mutableStateOf("") }
    var cost by remember { mutableStateOf("") }
    var isOngoing by remember { mutableStateOf(true) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        CrystalCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = tr("💊 เพิ่มยา / อาหารเสริม", "💊 Add Medication"), color = CrystalIce, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                MedicalInputField(tr("ชื่อยา", "Medication Name"), name, { name = it })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MedicalInputField(tr("ขนาด", "Dosage"), dosage, { dosage = it }, Modifier.weight(1f))
                    MedicalInputField(tr("ค่ายา (บาท)", "Cost"), cost, { cost = it }, Modifier.weight(1f))
                }
                MedicalInputField(tr("วิธีรับประทาน", "Schedule"), schedule, { schedule = it })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = isOngoing, onCheckedChange = { isOngoing = it })
                    Text(text = tr("ใช้ต่อเนื่อง (ยกยอดเมื่อ Rollover)", "Ongoing (carry over on Rollover)"), color = TextPrimary, fontSize = 12.sp)
                }
                CrystalButton(
                    text = tr("บันทึกรายการยา", "Save Medication"),
                    icon = Icons.Default.Add,
                    onClick = {
                        if (name.isBlank()) return@CrystalButton
                        onAddMedication(
                            MedicationEntity(
                                medId = "MED-${System.currentTimeMillis()}",
                                name = name.trim(),
                                dosage = dosage.trim(),
                                schedule = schedule.trim(),
                                startDate = "$activeYear-12-05",
                                isOngoing = isOngoing,
                                cost = HubOutboxGenerator.roundMoney(cost.toDoubleOrNull() ?: 0.0)
                            )
                        )
                        name = ""; dosage = ""; schedule = ""; cost = ""
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        medications.forEach { m ->
            CrystalSurfaceWell(modifier = Modifier.fillMaxWidth(), cornerRadius = 14.dp) {
                Row(modifier = Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = "${m.name} ${m.dosage}".trim(), color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(text = "${m.schedule} • ${if (m.isOngoing) "Ongoing" else "Completed"} • ฿${String.format(Locale.US, "%,.2f", m.cost)}", color = TextSecondary, fontSize = 11.sp)
                    }
                    IconButton(onClick = { onDeleteMedication(m.id) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = SoftCoralRose)
                    }
                }
            }
        }
    }
}

@Composable
internal fun VaccinesTabSection(
    activeYear: Int,
    vaccines: List<VaccineEntity>,
    onAddVaccine: (VaccineEntity) -> Unit,
    onDeleteVaccine: (Long) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var dateAdmin by remember(activeYear) { mutableStateOf("$activeYear-12-05") }
    var nextBooster by remember(activeYear) { mutableStateOf("${activeYear + 1}-12-05") }
    var cost by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        CrystalCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = tr("💉 บันทึกวัคซีน & แจ้งเตือนเข็มกระตุ้น", "💉 Add Vaccine & Booster Reminder"), color = CrystalIce, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                MedicalInputField(tr("ชื่อวัคซีน", "Vaccine Name"), name, { name = it })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MedicalInputField(tr("วันที่ฉีด", "Date Administered"), dateAdmin, { dateAdmin = it }, Modifier.weight(1f))
                    MedicalInputField(tr("นัดกระตุ้นถัดไป", "Next Booster"), nextBooster, { nextBooster = it }, Modifier.weight(1f))
                }
                MedicalInputField(tr("ค่าใช้จ่าย (บาท)", "Cost"), cost, { cost = it })
                CrystalButton(
                    text = tr("บันทึกวัคซีน & ตั้งเตือน WorkManager", "Save Vaccine & Schedule Reminder"),
                    icon = Icons.Default.Add,
                    onClick = {
                        if (name.isBlank()) return@CrystalButton
                        val vId = "VAX-${System.currentTimeMillis()}"
                        onAddVaccine(
                            VaccineEntity(
                                vaccineId = vId,
                                name = name.trim(),
                                doseNumber = 1,
                                dateAdministered = dateAdmin.trim(),
                                nextBoosterDate = nextBooster.trim(),
                                cost = HubOutboxGenerator.roundMoney(cost.toDoubleOrNull() ?: 0.0),
                                externalRefId = "hh_vax_$vId"
                            )
                        )
                        name = ""; cost = ""
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        vaccines.forEach { vx ->
            CrystalSurfaceWell(modifier = Modifier.fillMaxWidth(), cornerRadius = 14.dp) {
                Row(modifier = Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = "${vx.name} (เข็ม ${vx.doseNumber})", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(text = "ฉีด ${vx.dateAdministered} • กระตุ้น ${vx.nextBoosterDate.ifBlank { "-" }} • ฿${String.format(Locale.US, "%,.2f", vx.cost)}", color = TextSecondary, fontSize = 11.sp)
                    }
                    IconButton(onClick = { onDeleteVaccine(vx.id) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = SoftCoralRose)
                    }
                }
            }
        }
    }
}

@Composable
internal fun LabResultsTabSection(
    activeYear: Int,
    labResults: List<LabResultEntity>,
    onAddLabResult: (LabResultEntity) -> Unit,
    onDeleteLabResult: (Long) -> Unit
) {
    var metric by remember { mutableStateOf("HbA1c") }
    var value by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf("%") }
    var refMin by remember { mutableStateOf("4.0") }
    var refMax by remember { mutableStateOf("5.6") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        CrystalCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = tr("🧪 บันทึกผลตรวจเลือด (Lab Baselines)", "🧪 Add Lab Result"), color = CrystalIce, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MedicalInputField(tr("ค่าที่ตรวจ (เช่น HbA1c, LDL)", "Metric"), metric, { metric = it }, Modifier.weight(1f))
                    MedicalInputField(tr("ผลลัพธ์", "Value"), value, { value = it }, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MedicalInputField(tr("หน่วย", "Unit"), unit, { unit = it }, Modifier.weight(1f))
                    MedicalInputField("Min", refMin, { refMin = it }, Modifier.weight(1f))
                    MedicalInputField("Max", refMax, { refMax = it }, Modifier.weight(1f))
                }
                CrystalButton(
                    text = tr("บันทึกผลแล็บ", "Save Lab Result"),
                    icon = Icons.Default.Add,
                    onClick = {
                        val v = value.toDoubleOrNull() ?: return@CrystalButton
                        val mn = refMin.toDoubleOrNull() ?: 0.0
                        val mx = refMax.toDoubleOrNull() ?: 0.0
                        val status = if (mx > mn && (v < mn || v > mx)) "abnormal" else "normal"
                        onAddLabResult(
                            LabResultEntity(
                                labId = "LAB-${System.currentTimeMillis()}",
                                date = "$activeYear-12-05",
                                facility = "Lab",
                                metricName = metric.trim(),
                                value = v,
                                unit = unit.trim(),
                                refMin = mn,
                                refMax = mx,
                                status = status
                            )
                        )
                        value = ""
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        labResults.forEach { l ->
            val pillAccent = when (l.status) {
                "normal" -> EmeraldMist
                "borderline" -> WarmChampagne
                else -> SoftCoralRose
            }
            val isQualitativeImaging = l.value == 0.0 && l.unit.startsWith("Imaging", ignoreCase = true)
            val headlineText = if (isQualitativeImaging) l.metricName else "${l.metricName}: ${l.value} ${l.unit}".trim()
            val refLabel = when {
                isQualitativeImaging -> l.unit
                l.refMin > 0.0 && l.refMax > 0.0 -> "Ref ${l.refMin}–${l.refMax}"
                l.refMax > 0.0 -> "Ref < ${l.refMax}"
                l.refMin > 0.0 -> "Ref > ${l.refMin}"
                else -> "Ref -"
            }
            CrystalSurfaceWell(modifier = Modifier.fillMaxWidth(), cornerRadius = 14.dp) {
                Row(modifier = Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(text = headlineText, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.weight(1f, fill = false))
                            CrystalPill(text = l.status, accentColor = pillAccent)
                        }
                        Text(
                            text = listOfNotNull(
                                l.date.takeIf { it.isNotBlank() },
                                l.facility.takeIf { it.isNotBlank() },
                                refLabel
                            ).joinToString(" • "),
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    IconButton(onClick = { onDeleteLabResult(l.id) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = SoftCoralRose)
                    }
                }
            }
        }
    }
}

@Composable
internal fun IceAndRolloverTabSection(
    activeYear: Int,
    ice: IceProfileEntity,
    onSaveIceProfile: (IceProfileEntity) -> Unit,
    onExecuteRollover: (Int) -> Unit
) {
    var bloodType by remember(ice) { mutableStateOf(ice.bloodType) }
    var drugAllergies by remember(ice) { mutableStateOf(ice.drugAllergies) }
    var foodAllergies by remember(ice) { mutableStateOf(ice.foodAllergies) }
    var chronic by remember(ice) { mutableStateOf(ice.chronicConditions) }
    var contactName by remember(ice) { mutableStateOf(ice.emergencyContactName) }
    var contactPhone by remember(ice) { mutableStateOf(ice.emergencyContactPhone) }
    var policyNo by remember(ice) { mutableStateOf(ice.insurancePolicyNo) }
    var hotline by remember(ice) { mutableStateOf(ice.insuranceHotline) }
    var ssoHosp by remember(ice) { mutableStateOf(ice.socialSecurityHospital) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        CrystalCard(modifier = Modifier.fillMaxWidth(), accentGlow = SoftCoralRose) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = "🆘 2-SEC OFFLINE ICE PROFILE", color = SoftCoralRose, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MedicalInputField(tr("กรุ๊ปเลือด", "Blood Type"), bloodType, { bloodType = it }, Modifier.weight(1f))
                    MedicalInputField(tr("เบอร์ฉุกเฉิน", "ICE Phone"), contactPhone, { contactPhone = it }, Modifier.weight(1f))
                }
                MedicalInputField(tr("ชื่อผู้ติดต่อฉุกเฉิน", "Emergency Contact"), contactName, { contactName = it })
                MedicalInputField(tr("ประวัติแพ้ยา", "Drug Allergies"), drugAllergies, { drugAllergies = it })
                MedicalInputField(tr("ประวัติแพ้อาหาร", "Food Allergies"), foodAllergies, { foodAllergies = it })
                MedicalInputField(tr("โรคประจำตัว", "Chronic Conditions"), chronic, { chronic = it })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MedicalInputField(tr("เลขกรมธรรม์ประกัน", "Policy No"), policyNo, { policyNo = it }, Modifier.weight(1f))
                    MedicalInputField(tr("สายด่วนประกัน", "Hotline"), hotline, { hotline = it }, Modifier.weight(1f))
                }
                MedicalInputField(tr("รพ.สิทธิประกันสังคม", "Social Security Hospital"), ssoHosp, { ssoHosp = it })
                CrystalButton(
                    text = tr("บันทึกบัตรฉุกเฉิน ICE", "Save Offline ICE Card"),
                    icon = Icons.Default.Save,
                    onClick = {
                        onSaveIceProfile(
                            ice.copy(
                                bloodType = bloodType.trim(),
                                drugAllergies = drugAllergies.trim(),
                                foodAllergies = foodAllergies.trim(),
                                chronicConditions = chronic.trim(),
                                emergencyContactName = contactName.trim(),
                                emergencyContactPhone = contactPhone.trim(),
                                insurancePolicyNo = policyNo.trim(),
                                insuranceHotline = hotline.trim(),
                                socialSecurityHospital = ssoHosp.trim()
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        val nextYear = activeYear + 1
        CrystalCard(modifier = Modifier.fillMaxWidth(), accentGlow = CrystalIce) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = tr(
                        "📅 Yearly Rollover (${YearlyRolloverManager.workbookNameForYear(activeYear)} → ${YearlyRolloverManager.workbookNameForYear(nextYear)})",
                        "📅 Yearly Rollover (${YearlyRolloverManager.workbookNameForYear(activeYear)} → ${YearlyRolloverManager.workbookNameForYear(nextYear)})"
                    ),
                    color = CrystalIce,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                Text(
                    text = tr(
                        "ยกยอดแผนซ้อม ยาต่อเนื่อง วัคซีน บัตร ICE และผลแล็บล่าสุดไปปี $nextYear และเริ่ม Log รายวันใหม่",
                        "Carries over WeeklyPlan, ongoing meds, vaccines, ICE card & lab baselines to $nextYear with fresh daily logs."
                    ),
                    color = TextSecondary,
                    fontSize = 11.sp
                )
                CrystalButton(
                    text = tr("Rollover สู่ ${nextYear}_HealthHub", "Rollover to ${nextYear}_HealthHub"),
                    icon = Icons.Default.EventRepeat,
                    onClick = { onExecuteRollover(nextYear) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
