import { describe, expect, it } from 'vitest';
import { buildFixtures } from '../utils/__fixtures__/curveFixtures';
import { parseActivityFile } from '../utils/activity';
import { buildCurveSummary } from '../utils/curveEngine';
import {
  buildConcurrentMetricsContext,
  extractDriveCsvMetricsForWindow,
  serializeConcurrentMetrics,
} from './healthSyncCompanion';
import { classifyCompanionCsvKind } from './driveActivityFiles';

describe('healthSyncCompanion', () => {
  it('classifies Health Sync companion CSV filenames accurately', () => {
    expect(classifyCompanionCsvKind('Heart rate 2026.12.csv')).toBe('hr');
    expect(classifyCompanionCsvKind('Steps 2026-12-18.csv')).toBe('steps');
    expect(classifyCompanionCsvKind('Oxygen saturation SpO2.csv')).toBe('spo2');
    expect(classifyCompanionCsvKind('Stress 2026.12.csv')).toBe('stress');
    expect(classifyCompanionCsvKind('notes.txt')).toBeNull();
  });

  it('extracts overlapping HR, steps, SpO2, stress, and calories from Health Sync CSV files', () => {
    const startIso = '2026-12-18T00:00:00Z'; // 07:00 BKK
    const startMs = Date.parse(startIso);
    const endMs = startMs + 45 * 60 * 1000;

    const metrics = extractDriveCsvMetricsForWindow(
      [
        {
          fileName: 'Heart rate 2026.12.csv',
          metricKind: 'hr',
          text: [
            'DateTime,Heart rate',
            '2026-12-18 07:05,140',
            '2026-12-18 07:20,160',
            '2026-12-18 12:00,72',
          ].join('\n'),
        },
        {
          fileName: 'Steps 2026.12.csv',
          metricKind: 'steps',
          text: [
            'DateTime;Steps',
            '2026-12-18 07:15;2500',
            '2026-12-18 18:00;4000',
          ].join('\n'),
        },
        {
          fileName: 'Oxygen SpO2.csv',
          metricKind: 'spo2',
          text: 'DateTime,SpO2\n2026-12-18 07:10,98\n2026-12-18 07:30,96\n',
        },
        {
          fileName: 'Stress.csv',
          metricKind: 'stress',
          text: 'DateTime,Stress\n2026-12-18 07:15,38\n',
        },
      ],
      startMs,
      endMs,
      '2026-12-18',
    );

    expect(metrics).toBeDefined();
    expect(metrics?.windowAvgHr).toBe(150);
    expect(metrics?.windowMaxHr).toBe(160);
    expect(metrics?.windowSteps).toBe(2500);
    expect(metrics?.dailyTotalSteps).toBe(6500);
    expect(metrics?.windowAvgSpo2).toBe(97);
    expect(metrics?.windowAvgStress).toBe(38);
    expect(metrics?.sources).toHaveLength(4);
  });

  it('merges sleep, nutrition, bodycomp, and companion CSV into a serializable ConcurrentMetricsContext', async () => {
    const f = buildFixtures().find((x) => x.name === 'flat_steady_10k')!;
    const r = await parseActivityFile(f.bytes, f.fileName);
    if (!r.ok) throw new Error(r.error);
    const summary = buildCurveSummary(r.session);
    const dateIso = summary.session.startIso.slice(0, 10);
    const [y, m, d] = dateIso.split('-');
    const disp = `${d}/${m}/${y}`;

    const ctx = buildConcurrentMetricsContext({
      summary,
      sleepData: [
        {
          date: disp, bedtime: '23:00', wakeUp: '06:30', totalSleep: '7h 30m', score: 86,
          deepSleep: '1h 40m', lightSleep: '', remSleep: '', awakeTimes: 1, deepContinuity: 80,
          breathingQuality: 95, avgHr: 50, avgHrv: 78, spo2: 97, respRate: 15, notes: '',
        },
      ],
      nutritionData: [
        {
          date: disp, mealType: 'มื้อเช้า', menu: 'Eggs', calories: 450, protein: 35,
          carbs: 30, fat: 18, sugar: 2, fiber: 3, sodium: 420, micros: {}, note: '',
        },
      ],
      bodycompData: [
        {
          date: disp, source: 'Scale', weight: 70.1, fatPct: 18.2, fatKg: 12.7, smm: 31.2,
          leanMass: 57.4, visceral: 6, waterPct: 57, waterKg: 40, icf: 25, ecf: 15,
          proteinPct: 17, mineralKg: 3.1, bioAge: 28, bwi: 0, bmr: 1620, tee: 2200,
          waistCm: 80, whr: 0.85, apt: 8, shoulderDeg: 1, thighCm: 54,
          leftArmLean: 0, rightArmLean: 0, torsoLean: 0, leftLegLean: 0, rightLegLean: 0,
          leftArmFat: 0, rightArmFat: 0, torsoFat: 0, leftLegFat: 0, rightLegFat: 0, notes: '',
        },
      ],
    });

    expect(ctx.activityCategory).toBe('workout');
    expect(ctx.sameDaySleep?.avgHrv).toBe(78);
    expect(ctx.sameDayNutrition?.intakeKcal).toBe(450);
    expect(ctx.latestBodyComp?.weightKg).toBe(70.1);
    const json = serializeConcurrentMetrics(ctx);
    expect(json).toContain('sameDaySleep');
    expect(json).toContain('sameDayNutrition');
  });
});
