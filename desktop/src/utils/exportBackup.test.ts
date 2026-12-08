import { describe, expect, it } from 'vitest';
import type { AllTelemetryState } from '../types/health';
import {
  DEFAULT_SPREADSHEET_ID,
  EXPORT_TAB_NAMES,
  GOOGLE_DRIVE_FOLDER,
  JSON_BACKUP_FILENAME,
  PRIMARY_WORKBOOK_NAME,
} from './constants';
import {
  buildExcelWorkbookXml,
  buildMultiTabCsv,
  escapeCsvCell,
  escapeXml,
  getDefaultExportFilenames,
  parseJsonBackup,
  serializeJsonBackup,
} from './exportBackup';

const sampleTelemetry: AllTelemetryState = {
  dashboardData: [],
  nutritionHeaders: ['Date', 'Meal', 'Menu', 'Calories', 'Protein', 'Carbs', 'Fat', 'Sugar', 'Fiber', 'Sodium', 'Note'],
  nutritionData: [
    {
      date: '15/11/2026',
      mealType: 'มื้อเช้า',
      menu: 'Chicken & "Eggs", <Lean>',
      calories: 550,
      protein: 48,
      carbs: 42,
      fat: 16,
      sugar: 3,
      fiber: 6,
      sodium: 480,
      micros: { Magnesium: 120, 'Omega-3': 900 },
      note: 'High protein & clean',
    },
  ],
  workoutData: [
    {
      date: '15/11/2026',
      fullDateTime: '15/11/2026 06:15',
      type: 'Trail Run',
      distance: 10.5,
      duration: '01:05:00',
      calories: 640,
      pace: '6:11',
      elevation: 310,
      steps: 12100,
      avgHr: 149,
      maxHr: 171,
      trainingEffect: '3.6',
      recoveryHrs: 20,
      cadence: 174,
      maxCadence: 186,
      strideCm: 94,
      vertOscCm: 8.1,
      gctMs: 242,
      elevationLoss: 305,
      powerW: 275,
      notes: 'Steady Z2 climb',
    },
  ],
  bodycompData: [
    {
      date: '15/11/2026',
      source: 'VISBODY 3D',
      weight: 68.5,
      fatPct: 16.2,
      fatKg: 11.1,
      smm: 31.4,
      leanMass: 57.4,
      visceral: 5,
      waterPct: 60.1,
      waterKg: 41.2,
      icf: 25.1,
      ecf: 16.1,
      proteinPct: 18.2,
      mineralKg: 3.5,
      bioAge: 28,
      bwi: 1.0,
      bmr: 1500,
      tee: 2350,
      waistCm: 78,
      whr: 0.81,
      apt: 2.2,
      shoulderDeg: 0.4,
      thighCm: 54,
      leftArmLean: 3.1,
      rightArmLean: 3.2,
      torsoLean: 25.2,
      leftLegLean: 9.2,
      rightLegLean: 9.3,
      leftArmFat: 0.8,
      rightArmFat: 0.8,
      torsoFat: 5.6,
      leftLegFat: 1.9,
      rightLegFat: 1.9,
      notes: 'Baseline scan',
    },
  ],
  sleepData: [
    {
      date: '15/11/2026',
      bedtime: '23:00',
      wakeUp: '06:30',
      totalSleep: '7h 30m',
      score: 88,
      deepSleep: '24%',
      lightSleep: '52%',
      remSleep: '24%',
      awakeTimes: 1,
      deepContinuity: 84,
      breathingQuality: 95,
      avgHr: 51,
      avgHrv: 68,
      spo2: 98,
      respRate: 14,
      notes: 'Deep recovery',
    },
  ],
  gymData: [
    {
      logId: 'G-01',
      date: '15/11/2026',
      dayOfWeek: 'Sun',
      done: true,
      exercise: 'Romanian Deadlift',
      targetMuscle: 'Hamstrings/Glutes',
      setsReps: '4x10',
      topWeight: 80,
      actualWeights: '60/70/80/80',
      cues: 'Keep neutral spine',
    },
  ],
};

describe('HealthHub Excel, CSV, and JSON Backup utilities', () => {
  it('escapes XML and CSV values safely', () => {
    expect(escapeXml(`A & B <C> "D" 'E'`)).toBe('A &amp; B &lt;C&gt; &quot;D&quot; &apos;E&apos;');
    expect(escapeCsvCell('plain')).toBe('plain');
    expect(escapeCsvCell('a, "b"\nc')).toBe('"a, ""b""\nc"');
    expect(escapeCsvCell(null)).toBe('');
  });

  it('builds a valid 6-tab SpreadsheetML (.xls) Excel workbook', () => {
    const xml = buildExcelWorkbookXml(sampleTelemetry);
    expect(xml).toContain('<?mso-application progid="Excel.Sheet"?>');
    expect(xml).toContain('xmlns:ss="urn:schemas-microsoft-com:office:spreadsheet"');

    Object.values(EXPORT_TAB_NAMES).forEach((tabName) => {
      expect(xml).toContain(`<Worksheet ss:Name="${tabName}">`);
    });

    // Properly XML-escaped menu string & numeric cells
    expect(xml).toContain('Chicken &amp; &quot;Eggs&quot;, &lt;Lean&gt;');
    expect(xml).toContain('<Data ss:Type="Number">550</Data>');
    expect(xml).toContain('<Data ss:Type="Number">640</Data>');
    expect(xml).toContain('<Data ss:Type="String">Romanian Deadlift</Data>');
  });

  it('builds a UTF-8 BOM multi-tab CSV bundle with all 6 sections', () => {
    const csv = buildMultiTabCsv(sampleTelemetry);
    expect(csv.startsWith('\uFEFF')).toBe(true);
    Object.values(EXPORT_TAB_NAMES).forEach((tabName) => {
      expect(csv).toContain(`# TAB: ${tabName}`);
    });
    expect(csv).toContain('"Chicken & ""Eggs"", <Lean>"');
    expect(csv).toContain('Trail Run,10.5,01:05:00,640');
    expect(csv).toContain('G-01,15/11/2026,Sun,TRUE,Romanian Deadlift');
  });

  it('serializes and parses HealthHub JSON backup round-trip without leaking Sheet IDs', () => {
    const json = serializeJsonBackup(sampleTelemetry, {
      spreadsheetId: DEFAULT_SPREADSHEET_ID,
      exportedAt: '2026-11-15T10:00:00.000Z',
    });

    expect(json).not.toContain(DEFAULT_SPREADSHEET_ID);
    const rawObj = JSON.parse(json) as Record<string, unknown>;
    expect(rawObj.schemaVersion).toBe(1);
    expect(rawObj.driveFolder).toBe(GOOGLE_DRIVE_FOLDER);
    expect(rawObj.workbookName).toBe(PRIMARY_WORKBOOK_NAME);
    expect(rawObj.spreadsheetIdConfigured).toBe(false);

    const restored = parseJsonBackup(json);
    expect(restored.driveFolder).toBe(GOOGLE_DRIVE_FOLDER);
    expect(restored.workbookName).toBe(PRIMARY_WORKBOOK_NAME);
    expect(restored.exportedAt).toBe('2026-11-15T10:00:00.000Z');
    expect(restored.telemetry.nutritionData).toHaveLength(1);
    expect(restored.telemetry.nutritionData[0].menu).toBe('Chicken & "Eggs", <Lean>');
    expect(restored.telemetry.workoutData[0].distance).toBe(10.5);
    expect(restored.telemetry.bodycompData[0].bmr).toBe(1500);
    expect(restored.telemetry.sleepData[0].score).toBe(88);
    expect(restored.telemetry.gymData[0].done).toBe(true);
  });

  it('rejects invalid JSON or unrelated payloads during backup import', () => {
    expect(() => parseJsonBackup('{bad json')).toThrow();
    expect(() => parseJsonBackup('{"hello": "world"}')).toThrow();
  });

  it('generates clean default filenames matching 2026_HealthHub and /HealthHub/', () => {
    const names = getDefaultExportFilenames(new Date(2026, 10, 15));
    expect(names.excel).toBe('2026_HealthHub_2026-11-15.xls');
    expect(names.csv).toBe('2026_HealthHub_2026-11-15.csv');
    expect(names.json).toBe(JSON_BACKUP_FILENAME);
  });
});
