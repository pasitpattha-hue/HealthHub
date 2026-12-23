import { describe, expect, it } from 'vitest';
import {
  calculateAdaptiveTdee,
  calculateRecoveryReadiness,
  parseSleepHours,
} from './bioPerformance';
import type { BodyCompEntry, MealEntry, SleepEntry, WorkoutEntry } from '../types/health';

const meal = (date: string, calories: number, protein = 120): MealEntry =>
  ({ date, calories, protein, carbs: 180, fat: 60, mealType: 'รวม', menu: 'x', sugar: 0, fiber: 0, sodium: 0, micros: {}, note: '' }) as MealEntry;

const body = (date: string, weight: number): BodyCompEntry =>
  ({ date, weight, bmr: 1650, tee: 2200 }) as BodyCompEntry;

const sleep = (date: string, score: number, totalSleep: string, avgHr = 56, avgHrv = 52): SleepEntry =>
  ({ date, score, totalSleep, avgHr, avgHrv }) as SleepEntry;

const workout = (date: string, calories: number, recoveryHrs = 16): WorkoutEntry =>
  ({ date, calories, recoveryHrs, type: 'Run' }) as WorkoutEntry;

describe('bioPerformance', () => {
  it('parses sleep hours from multiple formats', () => {
    expect(parseSleepHours('7h 30m')).toBe(7.5);
    expect(parseSleepHours('7:30')).toBe(7.5);
    expect(parseSleepHours('450')).toBe(7.5);
    expect(parseSleepHours('8.2')).toBe(8.2);
    expect(parseSleepHours('7 ชม. 30 นาที')).toBe(7.5);
    expect(parseSleepHours('')).toBe(0);
  });

  it('calibrates empirical Adaptive TDEE from weight trend and calorie intake', () => {
    const nutritionData = Array.from({ length: 14 }, (_, i) => {
      const d = String(i + 1).padStart(2, '0');
      return meal(`2026-12-${d}`, 1800, 130);
    });
    const bodycompData = [
      body('2026-12-01', 70.0),
      body('2026-12-15', 69.5),
    ];

    const res = calculateAdaptiveTdee({
      nutritionData,
      bodycompData,
      fallbackTdee: 2200,
    });
    // Losing 0.5kg over 14 days => +275 kcal/day deficit => 1800 + 275 = 2075
    expect(res.confidence).toBe('high');
    expect(res.adaptiveTdee).toBe(2075);
    expect(res.deltaVsTheoretical).toBe(-125);

    const empty = calculateAdaptiveTdee({ nutritionData: [], bodycompData: [], fallbackTdee: 2100 });
    expect(empty.confidence).toBe('insufficient');
    expect(empty.adaptiveTdee).toBe(2100);
  });

  it('scores Recovery Readiness into ready vs recover zones accurately', () => {
    const readyRes = calculateRecoveryReadiness({
      sleepData: [sleep('2026-12-23', 90, '8h 0m', 55, 58), sleep('2026-12-20', 82, '7h 30m', 56, 52)],
      workoutData: [workout('2026-12-22', 350, 16)],
      nutritionData: [meal('2026-12-22', 2000, 130), meal('2026-12-23', 1950, 125)],
      bodycompData: [body('2026-12-23', 70)],
      targetDate: '2026-12-23',
    });
    expect(readyRes.zone).toBe('ready');
    expect(readyRes.score).toBeGreaterThanOrEqual(75);

    const recoverRes = calculateRecoveryReadiness({
      sleepData: [sleep('2026-12-23', 42, '4h 30m', 70, 28), sleep('2026-12-18', 85, '7h 45m', 55, 52)],
      workoutData: [workout('2026-12-22', 1100, 52), workout('2026-12-23', 950, 48)],
      nutritionData: [meal('2026-12-23', 1000, 40)],
      bodycompData: [body('2026-12-23', 70)],
      targetDate: '2026-12-23',
    });
    expect(recoverRes.zone).toBe('recover');
    expect(recoverRes.score).toBeLessThan(50);
  });
});
