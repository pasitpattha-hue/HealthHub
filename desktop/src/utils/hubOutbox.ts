import type {
  AllTelemetryState,
  HubLedgerEvent,
  InsuranceClaimStatus,
  UpcomingObligation,
} from '../types/health';
import { DEFAULT_ACTIVE_YEAR, SOURCE_APP } from './constants';
import { normalizeToIsoDate } from './dateNormalizer';

export function roundMoney(n: number): number {
  return Math.round((Number.isFinite(n) ? n : 0) * 100) / 100;
}

export function computeNetOutOfPocket(
  totalCost: number,
  claimStatus: InsuranceClaimStatus,
  claimAmount: number
): number {
  const safeCost = Math.max(0, roundMoney(totalCost));
  const safeClaim = claimStatus === 'approved' ? Math.max(0, roundMoney(claimAmount)) : 0;
  return Math.max(0, roundMoney(safeCost - safeClaim));
}

function diffDays(fromIso: string, toIso: string): number {
  const a = Date.parse(`${fromIso}T00:00:00Z`);
  const b = Date.parse(`${toIso}T00:00:00Z`);
  if (!Number.isFinite(a) || !Number.isFinite(b)) return 0;
  return Math.round((b - a) / 86_400_000);
}

/**
 * Generates Money Expense Hub Outbox events (`HUB_OUTBOX`) from medical visits,
 * approved insurance reimbursements, ongoing/purchased medications, and vaccines.
 */
export function buildHubOutbox(
  telemetry: Pick<AllTelemetryState, 'medicalVisits' | 'medications' | 'vaccines' | 'activeYear'>,
  options?: { sourceYear?: number; updatedAt?: string }
): HubLedgerEvent[] {
  const sourceYear = options?.sourceYear ?? telemetry.activeYear ?? DEFAULT_ACTIVE_YEAR;
  const updatedAt = options?.updatedAt ?? new Date().toISOString();
  const events: HubLedgerEvent[] = [];

  for (const visit of telemetry.medicalVisits || []) {
    const visitIsoDate = normalizeToIsoDate(visit.date) || `${sourceYear}-01-01`;
    const visitYear = Number(visitIsoDate.slice(0, 4)) || sourceYear;
    const cost = roundMoney(visit.totalCost);

    if (cost > 0) {
      events.push({
        externalRefId: visit.externalRefId || `hh_visit_${visit.visitId}`,
        sourceApp: SOURCE_APP,
        sourceYear: visitYear,
        type: 'expense',
        subCategory: 'ค่ารักษาพยาบาล',
        amount: cost,
        date: visitIsoDate,
        title: `${visit.hospital || 'คลินิก/โรงพยาบาล'}: ${visit.diagnosis || visit.symptoms || 'ตรวจรักษา'}`,
        note: visit.notes || '',
        taxDeductible: true,
        taxCategory: 'health_insurance',
        linkedEntityId: visit.visitId,
        status: 'pending_review',
        updatedAt,
      });
    }

    const claimAmt = roundMoney(visit.claimAmount);
    if (visit.insuranceClaimStatus === 'approved' && claimAmt > 0) {
      const claimDate = normalizeToIsoDate(visit.claimReceivedDate) || visitIsoDate;
      events.push({
        externalRefId: visit.claimRefId || `hh_claim_${visit.visitId}`,
        sourceApp: SOURCE_APP,
        sourceYear: Number(claimDate.slice(0, 4)) || visitYear,
        type: 'income',
        subCategory: 'เคลมประกันสุขภาพ',
        amount: claimAmt,
        date: claimDate,
        title: `เคลมประกันสุขภาพ: ${visit.hospital || visit.visitId}`,
        note: `รับชดเชยจาก Visit ${visit.visitId}`,
        taxDeductible: false,
        taxCategory: 'other',
        linkedEntityId: visit.visitId,
        status: 'pending_review',
        updatedAt,
      });
    }
  }

  for (const med of telemetry.medications || []) {
    const cost = roundMoney(med.cost);
    if (cost <= 0) continue;
    const startIso = normalizeToIsoDate(med.startDate) || `${sourceYear}-01-01`;
    events.push({
      externalRefId: `hh_med_${med.medId}`,
      sourceApp: SOURCE_APP,
      sourceYear: Number(startIso.slice(0, 4)) || sourceYear,
      type: 'expense',
      subCategory: 'ค่ายาและเวชภัณฑ์',
      amount: cost,
      date: startIso,
      title: `ยา: ${med.name}${med.dosage ? ` (${med.dosage})` : ''}`,
      note: med.schedule || med.notes || '',
      taxDeductible: true,
      taxCategory: 'health_insurance',
      linkedEntityId: med.medId,
      status: 'pending_review',
      updatedAt,
    });
  }

  for (const vax of telemetry.vaccines || []) {
    const cost = roundMoney(vax.cost);
    if (cost <= 0) continue;
    const vaxIso = normalizeToIsoDate(vax.dateAdministered) || `${sourceYear}-01-01`;
    events.push({
      externalRefId: vax.externalRefId || `hh_vax_${vax.vaccineId}`,
      sourceApp: SOURCE_APP,
      sourceYear: Number(vaxIso.slice(0, 4)) || sourceYear,
      type: 'expense',
      subCategory: 'ค่าวัคซีน',
      amount: cost,
      date: vaxIso,
      title: `วัคซีน: ${vax.name} (เข็มที่ ${vax.doseNumber})`,
      note: vax.hospital ? `${vax.hospital} Lot ${vax.lotNumber}`.trim() : vax.lotNumber,
      taxDeductible: true,
      taxCategory: 'health_insurance',
      linkedEntityId: vax.vaccineId,
      status: 'pending_review',
      updatedAt,
    });
  }

  return events.sort((a, b) => b.date.localeCompare(a.date));
}

/**
 * Generates upcoming obligations (`UPCOMING_OBLIGATIONS`) for vaccine booster
 * due dates and scheduled medical follow-up appointments.
 */
export function buildUpcomingObligations(
  telemetry: Pick<AllTelemetryState, 'vaccines' | 'medicalVisits'>,
  options?: { todayIso?: string; updatedAt?: string }
): UpcomingObligation[] {
  const todayIso = options?.todayIso ?? new Date().toISOString().slice(0, 10);
  const updatedAt = options?.updatedAt ?? new Date().toISOString();
  const obligations: UpcomingObligation[] = [];

  for (const vax of telemetry.vaccines || []) {
    const boosterIso = normalizeToIsoDate(vax.nextBoosterDate);
    if (!boosterIso) continue;
    const remainingDays = diffDays(todayIso, boosterIso);
    if (remainingDays < -7) continue;

    obligations.push({
      obligationId: `hh_vax_booster_${vax.vaccineId}`,
      sourceApp: SOURCE_APP,
      title: `ฉีดวัคซีนเข็มกระตุ้น: ${vax.name} (เข็ม ${vax.doseNumber + 1})`,
      dueDate: boosterIso,
      estimatedAmount: roundMoney(vax.cost),
      confidence: vax.cost > 0 ? 'historical_avg' : 'baseline',
      remainingDays,
      categoryHint: 'vaccine_booster',
      updatedAt,
    });
  }

  for (const visit of telemetry.medicalVisits || []) {
    const followUpIso = normalizeToIsoDate(visit.followUpDate);
    if (!followUpIso) continue;
    const remainingDays = diffDays(todayIso, followUpIso);
    if (remainingDays < -7) continue;

    obligations.push({
      obligationId: `hh_followup_${visit.visitId}`,
      sourceApp: SOURCE_APP,
      title: `นัดติดตามอาการ: ${visit.hospital} (${visit.diagnosis || visit.doctor || 'Follow-up'})`,
      dueDate: followUpIso,
      estimatedAmount: roundMoney(visit.totalCost),
      confidence: visit.totalCost > 0 ? 'historical_avg' : 'baseline',
      remainingDays,
      categoryHint: 'medical_followup',
      updatedAt,
    });
  }

  return obligations.sort((a, b) => a.dueDate.localeCompare(b.dueDate));
}
