import { describe, expect, it } from 'vitest';
import type { AllTelemetryState } from '../types/health';
import { DEFAULT_ICE_PROFILE } from './constants';
import { executeYearlyRollover, extractLatestLabBaselines } from './yearlyRollover';

describe('yearlyRollover', () => {
  const state2026: AllTelemetryState = {
    activeYear: 2026,
    dashboardData: [{ _raw: ['1', '15/11/2026', '2000'] }],
    nutritionHeaders: ['Date', 'Meal'],
    nutritionData: [
      {
        date: '15/11/2026',
        mealType: 'มื้อเช้า',
        menu: 'Oats',
        calories: 400,
        protein: 25,
        carbs: 50,
        fat: 10,
        sugar: 4,
        fiber: 6,
        sodium: 200,
        micros: {},
        note: '',
      },
    ],
    workoutData: [],
    bodycompData: [],
    sleepData: [],
    gymData: [
      {
        logId: 'G1',
        date: '15/11/2026',
        dayOfWeek: 'Sun',
        done: true,
        exercise: 'Incline Press',
        targetMuscle: 'Chest',
        setsReps: '3x10',
        topWeight: 20,
        actualWeights: '20/20/20',
        cues: 'Slow eccentric',
      },
    ],
    medicalVisits: [
      {
        visitId: 'MV-1',
        date: '2026-10-01',
        hospital: 'Demo Clinic',
        doctor: 'Dr. Demo',
        symptoms: 'Checkup',
        diagnosis: 'Healthy',
        totalCost: 1200,
        insuranceClaimStatus: 'none',
        claimAmount: 0,
        netOutOfPocket: 1200,
        claimReceivedDate: '',
        externalRefId: 'hh_visit_MV-1',
        claimRefId: 'hh_claim_MV-1',
        attachmentDriveUrl: '',
        notes: '',
      },
    ],
    medications: [
      {
        medId: 'M-1',
        name: 'Ongoing Med',
        dosage: '10mg',
        schedule: 'Daily',
        startDate: '2026-01-01',
        endDate: '',
        isOngoing: true,
        linkedVisitId: '',
        cost: 0,
        notes: '',
      },
      {
        medId: 'M-2',
        name: 'Completed Antibiotic',
        dosage: '500mg',
        schedule: '7 days',
        startDate: '2026-06-01',
        endDate: '2026-06-08',
        isOngoing: false,
        linkedVisitId: 'MV-1',
        cost: 300,
        notes: '',
      },
    ],
    vaccines: [
      {
        vaccineId: 'V-1',
        name: 'Flu Shot',
        doseNumber: 1,
        dateAdministered: '2026-10-01',
        hospital: 'Demo Clinic',
        nextBoosterDate: '2027-10-01',
        lotNumber: 'L1',
        cost: 800,
        externalRefId: 'hh_vax_V-1',
      },
    ],
    labResults: [
      {
        labId: 'L-1',
        date: '2026-03-01',
        facility: 'Lab A',
        metricName: 'HbA1c',
        value: 5.5,
        unit: '%',
        refMin: 4.0,
        refMax: 5.6,
        status: 'normal',
      },
      {
        labId: 'L-2',
        date: '2026-11-01',
        facility: 'Lab A',
        metricName: 'HbA1c',
        value: 5.3,
        unit: '%',
        refMin: 4.0,
        refMax: 5.6,
        status: 'normal',
      },
    ],
    iceProfile: { ...DEFAULT_ICE_PROFILE, bloodType: 'A+' },
  };

  it('extracts latest lab baseline per metricName', () => {
    const baselines = extractLatestLabBaselines(state2026.labResults || []);
    expect(baselines).toHaveLength(1);
    expect(baselines[0].labId).toBe('L-2');
    expect(baselines[0].value).toBe(5.3);
  });

  it('rolls over 2026_HealthHub to 2027_HealthHub carrying over plans, ongoing meds, vaccines, ICE, and lab baselines', () => {
    const { nextState, summary } = executeYearlyRollover(state2026, 2027);
    expect(summary.workbookName).toBe('2027_HealthHub');
    expect(summary.carriedOverGymPlanCount).toBe(1);
    expect(summary.carriedOverOngoingMedsCount).toBe(1);
    expect(summary.carriedOverVaccinesCount).toBe(1);
    expect(summary.carriedOverLabBaselinesCount).toBe(1);
    expect(summary.clearedDailyLogsCount).toBe(2); // 1 nutrition + 1 2026 medicalVisit

    expect(nextState.activeYear).toBe(2027);
    expect(nextState.nutritionData).toHaveLength(0);
    expect(nextState.medicalVisits).toHaveLength(0);
    expect(nextState.gymData[0].done).toBe(false);
    expect(nextState.medications).toHaveLength(1);
    expect(nextState.medications?.[0].medId).toBe('M-1');
    expect(nextState.vaccines).toHaveLength(1);
    expect(nextState.labResults?.[0].value).toBe(5.3);
    expect(nextState.iceProfile?.bloodType).toBe('A+');
  });
});
