import { describe, expect, it } from 'vitest';
import type { AllTelemetryState, RawSheetRow } from '../types/health';
import { DEFAULT_SPREADSHEET_ID } from './constants';
import { extractSpreadsheetId, toDisplayDate, toIsoDate } from './format';
import {
  parseBodycompData,
  parseGymData,
  parseNutritionData,
  parseSleepData,
  parseWorkoutData,
} from './parsers';
import {
  computeMonthlyReelData,
  computePeriodAggregate,
  computeSingleDayEnergy,
} from './telemetry';

function makeRawRow(values: (string | number | boolean)[], cols: string[] = []): RawSheetRow {
  const row: RawSheetRow = { _raw: values };
  values.forEach((v, i) => {
    const key = cols[i] || `col_${i}`;
    row[key] = v;
  });
  return row;
}

describe('HealthHub formatting & parsers', () => {
  it('extracts spreadsheet ID from URL or raw ID', () => {
    expect(
      extractSpreadsheetId('https://docs.google.com/spreadsheets/d/1AbCdEfGhIjKlMnOpQrStUvWxYz123456/edit#gid=0')
    ).toBe('1AbCdEfGhIjKlMnOpQrStUvWxYz123456');
    expect(extractSpreadsheetId('1AbCdEfGhIjKlMnOpQrStUvWxYz123456')).toBe('1AbCdEfGhIjKlMnOpQrStUvWxYz123456');
    expect(extractSpreadsheetId('')).toBe(DEFAULT_SPREADSHEET_ID);
  });

  it('normalizes dates between display dd/MM/yyyy and ISO yyyy-MM-dd', () => {
    expect(toDisplayDate('2026-11-15T08:30:00')).toBe('15/11/2026');
    expect(toDisplayDate('15/11/2026 12:00')).toBe('15/11/2026');
    expect(toIsoDate('15/11/2026')).toBe('2026-11-15');
  });

  it('parses nutrition rows including micronutrients', () => {
    const cols = [
      'Date', 'Meal', 'Menu', 'Calories', 'Protein', 'Carbs', 'Fat', 'Sugar', 'Fiber', 'Sodium',
      'Magnesium (mg)', 'Omega-3 (mg)', 'หมายเหตุ',
    ];
    const rows = [
      makeRawRow(['15/11/2026', 'มื้อเช้า', 'อกไก่ไข่ต้ม', 520, 48, 40, 14, 2, 5, 620, 120, 800, 'Clean'], cols),
    ];
    const parsed = parseNutritionData(rows, cols);
    expect(parsed).toHaveLength(1);
    expect(parsed[0].calories).toBe(520);
    expect(parsed[0].protein).toBe(48);
    expect(parsed[0].micros['Magnesium (mg)']).toBe(120);
    expect(parsed[0].note).toBe('Clean');
  });

  it('parses workout, bodycomp, sleep, and gym rows', () => {
    const wkCols = [
      'Date', 'Type', 'Distance', 'Duration', 'Calories', 'Pace', 'Elevation Gain', 'Steps',
      'Avg HR', 'Max HR', 'Training Effect', 'Recovery', 'Avg Cadence', 'Max Cadence',
      'Stride', 'Vertical Oscillation', 'Ground Contact', 'Elevation Loss', 'Running Power', 'Notes',
    ];
    const workouts = parseWorkoutData([
      makeRawRow(['15/11/2026 06:00', 'Trail Run', 12.5, '01:25:00', 780, '6:48', 420, 15000, 148, 172, '3.8', 24, 174, 188, 95, 8.2, 245, 410, 290, 'Good trail'], wkCols),
    ]);
    expect(workouts[0].distance).toBe(12.5);
    expect(workouts[0].elevation).toBe(420);
    expect(workouts[0].gctMs).toBe(245);

    const bodyCols = Array.from({ length: 38 }, () => '');
    bodyCols[0] = 'Date';
    bodyCols[1] = 'Source';
    bodyCols[2] = 'Weight';
    bodyCols[5] = 'SMM';
    bodyCols[20] = 'BMR';
    bodyCols[24] = 'APT';
    const bodyValues: (string | number)[] = Array.from({ length: 38 }, () => '');
    bodyValues[0] = '15/11/2026';
    bodyValues[1] = 'VISBODY 3D';
    bodyValues[2] = 68.4;
    bodyValues[5] = 31.2;
    bodyValues[20] = 1520;
    bodyValues[24] = 2.4;
    const body = parseBodycompData([makeRawRow(bodyValues, bodyCols)]);
    expect(body[0].bmr).toBe(1520);
    expect(body[0].apt).toBe(2.4);

    const sleep = parseSleepData([
      makeRawRow(['15/11/2026', '23:00', '06:30', '7h 30m', 86, '22%', '54%', '24%', 1, 82, 94, 52, 64, 98, 14, 'Rested']),
    ]);
    expect(sleep[0].score).toBe(86);
    expect(sleep[0].avgHrv).toBe(64);

    const gym = parseGymData([
      makeRawRow(['G1', '15/11/2026', 'Sun', 'TRUE', 'Romanian Deadlift', 'Hamstrings/Glutes', '4x10', 80, '60/70/80/80', 'Hinge clean']),
    ]);
    expect(gym[0].done).toBe(true);
    expect(gym[0].topWeight).toBe(80);
  });
});

describe('Energy balance and monthly reel telemetry', () => {
  const sampleState: AllTelemetryState = {
    dashboardData: [],
    nutritionHeaders: [],
    nutritionData: [
      {
        date: '15/11/2026',
        mealType: 'มื้อเช้า',
        menu: 'Whey + Oats',
        calories: 600,
        protein: 50,
        carbs: 65,
        fat: 12,
        sugar: 8,
        fiber: 7,
        sodium: 300,
        micros: { Zinc: 5 },
        note: '',
      },
      {
        date: '15/11/2026',
        mealType: 'มื้อเย็น',
        menu: 'Salmon Rice',
        calories: 900,
        protein: 75,
        carbs: 80,
        fat: 28,
        sugar: 4,
        fiber: 4,
        sodium: 950,
        micros: { 'Omega-3': 1200 },
        note: '',
      },
    ],
    workoutData: [
      {
        date: '15/11/2026',
        fullDateTime: '15/11/2026 06:00',
        type: 'Trail Run',
        distance: 10,
        duration: '01:05:00',
        calories: 650,
        pace: '6:30',
        elevation: 320,
        steps: 12000,
        avgHr: 150,
        maxHr: 170,
        trainingEffect: '3.5',
        recoveryHrs: 20,
        cadence: 172,
        maxCadence: 184,
        strideCm: 92,
        vertOscCm: 8,
        gctMs: 240,
        elevationLoss: 315,
        powerW: 270,
        notes: '',
      },
    ],
    bodycompData: [
      {
        date: '15/11/2026',
        source: 'VISBODY 3D',
        weight: 68,
        fatPct: 16,
        fatKg: 10.8,
        smm: 31,
        leanMass: 57.2,
        visceral: 5,
        waterPct: 60,
        waterKg: 40.8,
        icf: 25,
        ecf: 15.8,
        proteinPct: 18,
        mineralKg: 3.5,
        bioAge: 28,
        bwi: 1,
        bmr: 1500,
        tee: 2300,
        waistCm: 78,
        whr: 0.81,
        apt: 2.1,
        shoulderDeg: 0.5,
        thighCm: 54,
        leftArmLean: 3.1,
        rightArmLean: 3.2,
        torsoLean: 25,
        leftLegLean: 9.2,
        rightLegLean: 9.3,
        leftArmFat: 0.8,
        rightArmFat: 0.8,
        torsoFat: 5.5,
        leftLegFat: 1.8,
        rightLegFat: 1.8,
        notes: '',
      },
    ],
    sleepData: [],
    gymData: [],
  };

  it('computes Cal In, Cal Out (BMR + NEAT + TEF + Active), and Cal Deficit accurately', () => {
    const day = computeSingleDayEnergy('15/11/2026', sampleState);
    // Cal In = 600 + 900 = 1500; TEF = 150; BMR = 1500; NEAT = 400; Active = 650 => Cal Out = 2700; Deficit = -1200
    expect(day.calIn).toBe(1500);
    expect(day.tef).toBe(150);
    expect(day.calOut).toBe(2700);
    expect(day.calDeficit).toBe(-1200);
    expect(day.protein).toBe(125);

    const agg = computePeriodAggregate(['15/11/2026'], sampleState);
    expect(agg.proteinGoalDays).toBe(1);
    expect(agg.estFatKg).toBe(-0.16);
  });

  it('aggregates monthly reel stats cleanly', () => {
    const reel = computeMonthlyReelData('2026-11', ['15/11/2026'], sampleState);
    expect(reel.runDistanceKm).toBe(10);
    expect(reel.runElevationGainM).toBe(320);
    expect(reel.totalIntakeKcal).toBe(1500);
    expect(reel.totalBurnKcal).toBe(2700);
    expect(reel.netBalanceKcal).toBe(-1200);
    expect(reel.totalWorkoutDurationMin).toBe(65);
  });
});
