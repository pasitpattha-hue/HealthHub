import { describe, expect, it } from 'vitest';
import type { AllTelemetryState } from '../types/health';
import { buildHubOutbox, buildUpcomingObligations, computeNetOutOfPocket, roundMoney } from './hubOutbox';

const sampleMedicalTelemetry: AllTelemetryState = {
  dashboardData: [],
  nutritionHeaders: [],
  nutritionData: [],
  workoutData: [],
  bodycompData: [],
  sleepData: [],
  gymData: [],
  activeYear: 2026,
  medicalVisits: [
    {
      visitId: 'MV-101',
      date: '2026-12-05',
      hospital: 'รพ.ตัวอย่าง เมดิคอล',
      doctor: 'นพ.สมชาย ใจดี',
      symptoms: 'ตรวจสุขภาพประจำปี + เจ็บเข่า',
      diagnosis: 'Runner Knee',
      totalCost: 2450.5,
      insuranceClaimStatus: 'approved',
      claimAmount: 1950.25,
      netOutOfPocket: 500.25,
      claimReceivedDate: '2026-12-10',
      externalRefId: 'hh_visit_MV-101',
      claimRefId: 'hh_claim_MV-101',
      attachmentDriveUrl: '',
      followUpDate: '2027-01-15',
      notes: 'กายภาพบำบัด 1 ครั้ง',
    },
  ],
  medications: [
    {
      medId: 'MED-01',
      name: 'Vitamin D3 2000 IU',
      dosage: '1 cap',
      schedule: 'หลังอาหารเช้า',
      startDate: '2026-11-01',
      endDate: '',
      isOngoing: true,
      linkedVisitId: 'MV-101',
      cost: 420.0,
      notes: 'เสริมกระดูก',
    },
  ],
  vaccines: [
    {
      vaccineId: 'VAX-01',
      name: 'Influenza 4 Strains',
      doseNumber: 1,
      dateAdministered: '2026-10-15',
      hospital: 'รพ.ตัวอย่าง เมดิคอล',
      nextBoosterDate: '2027-10-15',
      lotNumber: 'LOT-DEMO-99',
      cost: 890.0,
      externalRefId: 'hh_vax_VAX-01',
    },
  ],
};

describe('hubOutbox & medical finance calculations', () => {
  it('computes netOutOfPocket accurately with 2-decimal precision', () => {
    expect(roundMoney(123.456)).toBe(123.46);
    expect(computeNetOutOfPocket(2450.5, 'approved', 1950.25)).toBe(500.25);
    expect(computeNetOutOfPocket(2450.5, 'pending', 1950.25)).toBe(2450.5);
    expect(computeNetOutOfPocket(1000, 'approved', 1500)).toBe(0);
  });

  it('builds HUB_OUTBOX events for medical expenses (health_insurance) and approved claim income', () => {
    const events = buildHubOutbox(sampleMedicalTelemetry, { updatedAt: '2026-12-11T00:00:00.000Z' });
    expect(events).toHaveLength(4);

    const claimIncome = events.find((e) => e.externalRefId === 'hh_claim_MV-101');
    expect(claimIncome).toBeDefined();
    expect(claimIncome?.type).toBe('income');
    expect(claimIncome?.amount).toBe(1950.25);
    expect(claimIncome?.sourceApp).toBe('health_hub');
    expect(claimIncome?.status).toBe('pending_review');
    expect(claimIncome?.taxDeductible).toBe(false);

    const visitExpense = events.find((e) => e.externalRefId === 'hh_visit_MV-101');
    expect(visitExpense?.type).toBe('expense');
    expect(visitExpense?.amount).toBe(2450.5);
    expect(visitExpense?.taxDeductible).toBe(true);
    expect(visitExpense?.taxCategory).toBe('health_insurance');

    const vaxExpense = events.find((e) => e.externalRefId === 'hh_vax_VAX-01');
    expect(vaxExpense?.amount).toBe(890);
    expect(vaxExpense?.taxCategory).toBe('health_insurance');
  });

  it('builds UPCOMING_OBLIGATIONS for vaccine boosters and medical follow-ups', () => {
    const obligations = buildUpcomingObligations(sampleMedicalTelemetry, {
      todayIso: '2026-12-20',
      updatedAt: '2026-12-20T00:00:00.000Z',
    });
    expect(obligations).toHaveLength(2);
    expect(obligations[0].obligationId).toBe('hh_followup_MV-101');
    expect(obligations[0].remainingDays).toBe(26);
    expect(obligations[1].obligationId).toBe('hh_vax_booster_VAX-01');
    expect(obligations[1].categoryHint).toBe('vaccine_booster');
  });
});
