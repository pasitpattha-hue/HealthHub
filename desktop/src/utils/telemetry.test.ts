import { describe, expect, it } from 'vitest';
import type { AllTelemetryState, RawSheetRow } from '../types/health';
import { DEFAULT_SPREADSHEET_ID } from './constants';
import { extractSpreadsheetId, toDisplayDate, toIsoDate } from './format';
import { buildFixtures, buildFit, sectionSeries, series } from './__fixtures__/curveFixtures';
import {
  parseActivityFile,
  parseBodycompData,
  parseGymData,
  parseNutritionData,
  parseSleepData,
  parseWorkoutData,
} from './parsers';
import {
  buildCurveSummary,
  CURVE_CONSTANTS,
  computeMonthlyReelData,
  computePeriodAggregate,
  computeSingleDayEnergy,
  downsampleForChart,
  serializeCurveSummary,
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
describe('Workout Curve feature extraction engine via public telemetry.ts exports', () => {
  const fixtures = new Map(buildFixtures().map((f) => [f.name, f]));

  async function parseAndSummarize(bytes: Uint8Array, fileName: string) {
    const parsed = await parseActivityFile(bytes, fileName, { source: 'local', idKey: fileName });
    if (!parsed.ok) throw new Error(`Expected parse ok for ${fileName}, got ${parsed.error}`);
    return { session: parsed.session, summary: buildCurveSummary(parsed.session) };
  }

  it('contrasts flat 10k vs steep hill climbs and detects terrain-confounded cardiac drift', async () => {
    const { summary: flat } = await parseAndSummarize(fixtures.get('flat_steady_10k')!.bytes, 'flat_steady_10k.fit');
    expect(flat.splits).toHaveLength(10);
    expect(flat.splits.every((s) => s.kind === 'km')).toBe(true);
    expect(flat.terrain.status).toBe('ok');
    expect(flat.terrain.flat?.pctTime).toBe(100);
    expect(flat.terrain.up).toBeNull();
    expect(flat.session.gainM).toBe(0);
    expect(flat.cardiacDrift.pct).toBe(0);

    const { summary: hill } = await parseAndSummarize(fixtures.get('hill_repeats')!.bytes, 'hill_repeats.fit');
    expect(hill.terrain.status).toBe('ok');
    expect(hill.terrain.up?.gradePct ?? 0).toBeGreaterThan(CURVE_CONSTANTS.UPHILL_PCT);
    expect(hill.terrain.down?.gradePct ?? 0).toBeLessThan(CURVE_CONSTANTS.DOWNHILL_PCT);
    expect(hill.terrain.up!.pace!).toBeGreaterThan(hill.terrain.down!.pace!);
    expect(hill.session.gainM ?? 0).toBeGreaterThan(130);

    // Sustained second-half climb > 50 m net elevation difference triggers terrainConfounded
    const climbFit = buildFit(
      sectionSeries(
        [
          { len: 3000, grade: 0, speed: 3.0, cad: 170 },
          { len: 3000, grade: 6, speed: 2.3, cad: 158 },
        ],
        (t) => (t < 1000 ? 145 : 165),
      ),
    );
    const { summary: climb } = await parseAndSummarize(climbFit, 'sustained_climb.fit');
    expect(climb.cardiacDrift.status).toBe('ok');
    expect(climb.cardiacDrift.terrainConfounded).toBe(true);
    expect(climb.flags).toContain('terrain_confounded_drift');
  });

  it('computes Cardiac Drift EF decoupling and handles short sessions and HR dropouts', async () => {
    const { summary: drift } = await parseAndSummarize(fixtures.get('drift_10pct')!.bytes, 'drift_10pct.fit');
    expect(drift.cardiacDrift.status).toBe('ok');
    expect(drift.cardiacDrift.ef1!).toBeGreaterThan(drift.cardiacDrift.ef2!);
    expect(drift.cardiacDrift.pct!).toBeGreaterThan(4.5);

    const { summary: shortRun } = await parseAndSummarize(fixtures.get('short_8min')!.bytes, 'short_8min.fit');
    expect(shortRun.session.movingSec).toBeLessThan(CURVE_CONSTANTS.DRIFT_MIN_SEC);
    expect(shortRun.cardiacDrift.status).toBe('too_short');
    expect(shortRun.splits).toHaveLength(4);
    expect(shortRun.splits.every((s) => s.kind === 'quarter')).toBe(true);

    const { summary: dropout } = await parseAndSummarize(fixtures.get('hr_dropout')!.bytes, 'hr_dropout.fit');
    expect(dropout.cardiacDrift.status).toBe('insufficient_hr');
    expect(dropout.flags).toContain('hr_dropout');
  });

  it('flags positive splits, negative splits, late fade, cadence decay, and downhill overstride', async () => {
    const fadeFit = buildFit(
      series({
        durationSec: 2000,
        speed: (t) => (t < 1000 ? 3.5 : t < 1650 ? 3.0 : 2.2),
        cad: (t) => (t < 400 ? 176 : t > 1600 ? 160 : 168),
      }),
    );
    const { summary: fade } = await parseAndSummarize(fadeFit, 'fade.fit');
    expect(fade.flags).toContain('positive_split');
    expect(fade.flags).toContain('late_fade');
    expect(fade.cadenceDecay.status).toBe('ok');
    expect(fade.cadenceDecay.first20).toBeGreaterThan(fade.cadenceDecay.last20!);
    expect(fade.cadenceDecay.pct!).toBeGreaterThan(7);

    const negFit = buildFit(
      series({
        durationSec: 1800,
        speed: (t) => (t < 900 ? 2.8 : 3.4),
      }),
    );
    const { summary: neg } = await parseAndSummarize(negFit, 'neg.fit');
    expect(neg.flags).toContain('negative_split');

    const { summary: overstride } = await parseAndSummarize(fixtures.get('overstride_downhill')!.bytes, 'overstride_downhill.fit');
    expect(overstride.cadenceDecay.overstride.status).toBe('ok');
    expect(overstride.cadenceDecay.overstride.flag).toBe(true);
    expect(overstride.cadenceDecay.overstride.downStrideM!).toBeGreaterThan(overstride.cadenceDecay.overstride.flatStrideM!);
    expect(overstride.flags).toContain('overstride_downhill');
  });

  it('measures 60s HR recovery, downsamples charts with gap breaks, and keeps compact JSON private', async () => {
    const recoveryFit = buildFit(
      series({
        durationSec: 1205,
        hr: (t) => (t >= 895 && t <= 905 ? 182 : t >= 950 && t <= 966 ? 150 : 145),
      }),
    );
    const { session: recSession, summary: rec } = await parseAndSummarize(recoveryFit, 'recovery_60s.fit');
    expect(rec.hrRecovery60s.status).toBe('ok');
    expect(rec.hrRecovery60s.peakHr).toBe(182);
    expect(rec.hrRecovery60s.hrAt60).toBe(150);
    expect(rec.hrRecovery60s.dropBpm).toBe(32);

    const chart = downsampleForChart(recSession, CURVE_CONSTANTS.CHART_MAX_POINTS_DESKTOP);
    expect(chart.length).toBeLessThanOrEqual(CURVE_CONSTANTS.CHART_MAX_POINTS_DESKTOP);
    expect(chart.some((p) => p.hr === 182)).toBe(true);

    const { session: pausedSession, summary: paused } = await parseAndSummarize(fixtures.get('paused_run')!.bytes, 'paused_run.fit');
    const pausedChart = downsampleForChart(pausedSession, CURVE_CONSTANTS.CHART_MAX_POINTS_DESKTOP);
    expect(paused.flags).toContain('paused');
    expect(pausedChart.some((p) => p.hr === null && p.pace === null)).toBe(true);

    const { summary: peakEnd } = await parseAndSummarize(fixtures.get('peak_at_end')!.bytes, 'peak_at_end.fit');
    expect(peakEnd.hrRecovery60s.status).toBe('insufficient_post_peak');
    expect(peakEnd.hrRecovery60s.postPeakSec).toBe(30);
    expect(peakEnd.flags).toContain('peak_near_end');

    const json = serializeCurveSummary(rec);
    expect(json).toContain('"schema":"hh.curve.v1"');
    expect(json).not.toMatch(/"lat"|"lon"|recovery_60s\.fit/);
  });
});