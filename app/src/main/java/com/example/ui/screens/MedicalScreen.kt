package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.IceProfileEntity
import com.example.data.local.LabResultEntity
import com.example.data.local.MedicalVisitEntity
import com.example.data.local.MedicationEntity
import com.example.data.local.SeedData
import com.example.data.local.VaccineEntity
import com.example.domain.HubLedgerEvent
import com.example.domain.HubOutboxGenerator
import com.example.domain.UpcomingObligation
import com.example.ui.components.CrystalCard
import com.example.ui.components.CrystalIconButton
import com.example.ui.components.CrystalPill
import com.example.ui.theme.ChillaxRoundedDisplayFamily
import com.example.ui.theme.CrystalGlassElevated
import com.example.ui.theme.CrystalIce
import com.example.ui.theme.CrystalIceLight
import com.example.ui.theme.EmeraldMist
import com.example.ui.theme.OutfitBodyFamily
import com.example.ui.theme.SoftCoralRose
import com.example.ui.theme.SpecularBorder
import com.example.ui.theme.TextOnCrystal
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarmChampagne
import com.example.ui.theme.tr
import java.util.Locale

@Composable
fun MedicalScreen(
    activeYear: Int,
    visits: List<MedicalVisitEntity>,
    medications: List<MedicationEntity>,
    vaccines: List<VaccineEntity>,
    labResults: List<LabResultEntity>,
    iceProfile: IceProfileEntity?,
    hubOutbox: List<HubLedgerEvent>,
    upcomingObligations: List<UpcomingObligation>,
    initialSubTab: Int = 0,
    onBack: () -> Unit,
    onSwitchYear: (Int) -> Unit,
    onExecuteRollover: (Int) -> Unit,
    onAddVisit: (MedicalVisitEntity) -> Unit,
    onDeleteVisit: (Long) -> Unit,
    onAddMedication: (MedicationEntity) -> Unit,
    onDeleteMedication: (Long) -> Unit,
    onAddVaccine: (VaccineEntity) -> Unit,
    onDeleteVaccine: (Long) -> Unit,
    onAddLabResult: (LabResultEntity) -> Unit,
    onDeleteLabResult: (Long) -> Unit,
    onSaveIceProfile: (IceProfileEntity) -> Unit
) {
    var selectedSubTab by remember(initialSubTab) {
        mutableIntStateOf(initialSubTab.coerceIn(0, 4))
    }
    val subTabs = listOf(
        tr("พบแพทย์", "Visits"),
        tr("ยาต่อเนื่อง", "Meds"),
        tr("วัคซีน", "Vaccines"),
        tr("ผลแล็บ", "Labs"),
        tr("บัตร ICE", "ICE Card")
    )

    val effectiveIce = iceProfile ?: SeedData.initialIceProfile
    val totalSpent = HubOutboxGenerator.roundMoney(
        visits.sumOf { it.totalCost } + medications.sumOf { it.cost } + vaccines.sumOf { it.cost }
    )
    val totalClaimed = HubOutboxGenerator.roundMoney(
        visits.filter { it.insuranceClaimStatus.equals("approved", ignoreCase = true) }.sumOf { it.claimAmount }
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("medical_screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CrystalIconButton(
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = tr("กลับ", "Back"),
                        onClick = onBack,
                        tint = TextPrimary,
                        sizeDp = 38.dp,
                        testTag = "medical_back_button"
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "MEDICAL & RECORDS • ${activeYear}_HealthHub",
                            color = SoftCoralRose,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = tr("ประวัติแพทย์ ยา วัคซีน แล็บ & ICE", "Medical, Meds, Vaccines & ICE"),
                            color = TextPrimary,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(2026, 2027).forEach { yr ->
                        val active = activeYear == yr
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) CrystalIce else CrystalGlassElevated)
                                .clickable { onSwitchYear(yr) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "$yr",
                                color = if (active) TextOnCrystal else TextSecondary,
                                fontFamily = ChillaxRoundedDisplayFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }

        // Clinical Finance + Hub Outbox + 2-Sec ICE Summary
        item {
            CrystalCard(modifier = Modifier.fillMaxWidth(), accentGlow = SoftCoralRose) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = tr("ค่าใช้จ่ายการแพทย์รวม ($activeYear)", "Medical Total ($activeYear)"),
                                color = TextSecondary,
                                fontFamily = OutfitBodyFamily,
                                fontSize = 11.sp
                            )
                            Text(
                                text = "฿${String.format(Locale.US, "%,.2f", totalSpent)}",
                                color = TextPrimary,
                                fontFamily = ChillaxRoundedDisplayFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 22.sp
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            CrystalPill(
                                text = "HUB_OUTBOX: ${hubOutbox.size}",
                                accentColor = CrystalIce
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = tr(
                                    "เคลมได้ ฿${String.format(Locale.US, "%,.2f", totalClaimed)} • นัด ${upcomingObligations.size}",
                                    "Claimed ฿${String.format(Locale.US, "%,.2f", totalClaimed)} • Upcoming ${upcomingObligations.size}"
                                ),
                                color = EmeraldMist,
                                fontSize = 11.sp
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(SoftCoralRose.copy(alpha = 0.14f))
                            .border(1.dp, SoftCoralRose.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                            .clickable { selectedSubTab = 4 }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "🆘 ICE: ${effectiveIce.bloodType} • แพ้ยา: ${effectiveIce.drugAllergies}",
                            color = TextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = effectiveIce.emergencyContactPhone,
                            color = WarmChampagne,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }

        // Sub-Tab Selector
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(subTabs) { idx, label ->
                    val active = selectedSubTab == idx
                    Box(
                        modifier = Modifier
                            .testTag("medical_subtab_$idx")
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (active) Brush.linearGradient(listOf(CrystalIceLight, CrystalIce))
                                else Brush.verticalGradient(listOf(CrystalGlassElevated, CrystalGlassElevated))
                            )
                            .border(1.dp, if (active) CrystalIceLight else SpecularBorder, RoundedCornerShape(12.dp))
                            .clickable { selectedSubTab = idx }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = label,
                            color = if (active) TextOnCrystal else TextSecondary,
                            fontFamily = ChillaxRoundedDisplayFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }

        when (selectedSubTab) {
            0 -> item { MedicalVisitsTabSection(activeYear, visits, onAddVisit, onDeleteVisit) }
            1 -> item { MedicationsTabSection(activeYear, medications, onAddMedication, onDeleteMedication) }
            2 -> item { VaccinesTabSection(activeYear, vaccines, onAddVaccine, onDeleteVaccine) }
            3 -> item { LabResultsTabSection(activeYear, labResults, onAddLabResult, onDeleteLabResult) }
            else -> item { IceAndRolloverTabSection(activeYear, effectiveIce, onSaveIceProfile, onExecuteRollover) }
        }
    }
}
