import type { AllTelemetryState, LabResultEntry } from '../types/health';
import { DEFAULT_BMR_KCAL, DEFAULT_ICE_PROFILE, NEAT_KCAL, PROTEIN_TARGET_G, getWorkbookNameForYear } from './constants';
import { normalizeToIsoDate } from './dateNormalizer';

export interface YearlyRolloverSummary {
  fromYear: number;
  toYear: number;
  workbookName: string;
  carriedOverGymPlanCount: number;
  carriedOverOngoingMedsCount: number;
  carriedOverVaccinesCount: number;
  carriedOverLabBaselinesCount: number;
  iceProfilePreserved: boolean;
  clearedDailyLogsCount: number;
}

/**
 * Selects the latest LabResultEntry per metricName so only the most recent
 * baseline measurement per biomarker rolls over into the new year.
 */
export function extractLatestLabBaselines(labResults: LabResultEntry[]): LabResultEntry[] {
  const latestByMetric = new Map<string, LabResultEntry>();
  for (const lab of labResults) {
    const key = lab.metricName.trim().toLowerCase();
    if (!key) continue;
    const existing = latestByMetric.get(key);
    const labIso = normalizeToIsoDate(lab.date);
    const existingIso = existing ? normalizeToIsoDate(existing.date) : '';
    if (!existing || labIso >= existingIso) {
      latestByMetric.set(key, lab);
    }
  }
  return Array.from(latestByMetric.values());
}

/**
 * Executes HealthHub Yearly Rollover (`YYYY_HealthHub` -> `(YYYY+1)_HealthHub`).
 * Carries over Profile/Goals, WeeklyPlan (`gymData`), active Medications (`isOngoing`),
 * Vaccine history, ICE Profile, and Lab Baselines while starting fresh daily logs.
 */
export function executeYearlyRollover(
  currentState: AllTelemetryState,
  targetYear: number
): { nextState: AllTelemetryState; summary: YearlyRolloverSummary } {
  const fromYear = currentState.activeYear ?? targetYear - 1;
  const targetYearPrefix = `${targetYear}-`;

  const weeklyPlanTemplates = (currentState.gymData || []).map((g) => ({
    ...g,
    done: false,
  }));

  const ongoingMeds = (currentState.medications || []).filter((m) => m.isOngoing);
  const vaccineHistory = [...(currentState.vaccines || [])];
  const labBaselines = extractLatestLabBaselines(currentState.labResults || []);
  const iceProfile = currentState.iceProfile || { ...DEFAULT_ICE_PROFILE };
  const profileGoals = currentState.profileGoals || {
    bmrKcal: DEFAULT_BMR_KCAL,
    neatKcal: NEAT_KCAL,
    proteinTargetG: PROTEIN_TARGET_G,
    targetWeightKg: 65,
    targetBodyFatPct: 15,
  };

  // Preserve only entries already recorded in the target year; clear old year daily logs
  const targetNutrition = (currentState.nutritionData || []).filter((n) =>
    normalizeToIsoDate(n.date).startsWith(targetYearPrefix)
  );
  const targetWorkouts = (currentState.workoutData || []).filter((w) =>
    normalizeToIsoDate(w.date).startsWith(targetYearPrefix)
  );
  const targetBodycomp = (currentState.bodycompData || []).filter((b) =>
    normalizeToIsoDate(b.date).startsWith(targetYearPrefix)
  );
  const targetSleep = (currentState.sleepData || []).filter((s) =>
    normalizeToIsoDate(s.date).startsWith(targetYearPrefix)
  );
  const targetVisits = (currentState.medicalVisits || []).filter((v) =>
    normalizeToIsoDate(v.date).startsWith(targetYearPrefix)
  );

  const clearedDailyLogsCount =
    (currentState.nutritionData?.length || 0) -
    targetNutrition.length +
    ((currentState.workoutData?.length || 0) - targetWorkouts.length) +
    ((currentState.bodycompData?.length || 0) - targetBodycomp.length) +
    ((currentState.sleepData?.length || 0) - targetSleep.length) +
    ((currentState.medicalVisits?.length || 0) - targetVisits.length);

  const nextState: AllTelemetryState = {
    dashboardData: [],
    nutritionHeaders: currentState.nutritionHeaders || [],
    nutritionData: targetNutrition,
    workoutData: targetWorkouts,
    bodycompData: targetBodycomp,
    sleepData: targetSleep,
    gymData: weeklyPlanTemplates,
    medicalVisits: targetVisits,
    medications: ongoingMeds,
    vaccines: vaccineHistory,
    labResults: labBaselines,
    iceProfile,
    profileGoals,
    activeYear: targetYear,
  };

  return {
    nextState,
    summary: {
      fromYear,
      toYear: targetYear,
      workbookName: getWorkbookNameForYear(targetYear),
      carriedOverGymPlanCount: weeklyPlanTemplates.length,
      carriedOverOngoingMedsCount: ongoingMeds.length,
      carriedOverVaccinesCount: vaccineHistory.length,
      carriedOverLabBaselinesCount: labBaselines.length,
      iceProfilePreserved: true,
      clearedDailyLogsCount,
    },
  };
}
