import type {
  BodyCompEntry,
  CurveSummary,
  MealEntry,
  SleepEntry,
  WorkoutEntry,
} from '../types/health';
import type { ActivityCategory } from '../utils/activityDateIndex';
import { classifyParsedSession, extractStravaDateIso } from '../utils/activityDateIndex';
import { curveMatchesWorkout } from '../utils/curveMatch';
import { toIsoDate } from '../utils/format';
import type { CompanionCsvMetricKind } from './driveActivityFiles';

export interface CompanionCsvContent {
  fileName: string;
  metricKind: CompanionCsvMetricKind;
  text: string;
}

export interface DriveCompanionMetrics {
  windowAvgHr: number | null;
  windowMaxHr: number | null;
  windowMinHr: number | null;
  windowSteps: number | null;
  dailyTotalSteps: number | null;
  windowAvgSpo2: number | null;
  windowMinSpo2: number | null;
  windowAvgStress: number | null;
  windowCaloriesKcal: number | null;
  sources: string[];
}

export interface ConcurrentMetricsContext {
  activityCategory: ActivityCategory;
  dateIso: string;
  matchedSheetWorkout?: {
    type: string;
    calories: number;
    trainingEffect?: string;
    recoveryHrs?: number;
    gctMs?: number;
    vertOscCm?: number;
    powerW?: number;
    strideCm?: number;
    steps?: number;
    notes?: string;
  };
  sameDaySleep?: {
    totalSleep: string;
    score: number;
    avgHrv: number;
    avgHr: number;
    spo2: number;
    deepSleep: string;
  };
  sameDayNutrition?: {
    intakeKcal: number;
    proteinG: number;
    carbsG: number;
    fatG: number;
    sodiumMg: number;
    mealsCount: number;
  };
  latestBodyComp?: {
    weightKg: number;
    bodyFatPct: number;
    smmKg: number;
  };
  driveCompanion?: DriveCompanionMetrics;
}

const BANGKOK_OFFSET_MS = 7 * 3600 * 1000;
const WINDOW_PAD_MS = 15 * 60 * 1000;

function splitCsvLine(line: string, delimiter: string): string[] {
  const out: string[] = [];
  let cur = '';
  let inQuotes = false;
  for (let i = 0; i < line.length; i += 1) {
    const ch = line[i];
    if (ch === '"') {
      if (inQuotes && line[i + 1] === '"') {
        cur += '"';
        i += 1;
      } else {
        inQuotes = !inQuotes;
      }
    } else if (ch === delimiter && !inQuotes) {
      out.push(cur.trim());
      cur = '';
    } else {
      cur += ch;
    }
  }
  out.push(cur.trim());
  return out;
}

function parseFlexibleTimestampMs(raw: string): { epochMs: number; dateIso: string } | null {
  const t = raw.trim();
  if (!t) return null;

  // Epoch ms or seconds
  if (/^\d{10,13}$/.test(t)) {
    const n = Number(t);
    const ms = t.length === 10 ? n * 1000 : n;
    if (!Number.isFinite(ms)) return null;
    const bkk = new Date(ms + BANGKOK_OFFSET_MS);
    return { epochMs: ms, dateIso: bkk.toISOString().slice(0, 10) };
  }

  // yyyy-MM-dd HH:mm[:ss] or yyyy.MM.dd HH:mm[:ss] or ISO
  let m = /^(\d{4})[.\-/](\d{1,2})[.\-/](\d{1,2})(?:[ T](\d{1,2}):(\d{2})(?::(\d{2}))?(Z|[+-]\d{2}:?\d{2})?)?/.exec(t);
  if (m) {
    const year = Number(m[1]);
    const month = Number(m[2]);
    const day = Number(m[3]);
    const hh = Number(m[4] ?? 0);
    const mm = Number(m[5] ?? 0);
    const ss = Number(m[6] ?? 0);
    const tz = m[7];
    if (tz) {
      const parsed = Date.parse(t);
      if (Number.isFinite(parsed)) {
        const bkk = new Date(parsed + BANGKOK_OFFSET_MS);
        return { epochMs: parsed, dateIso: bkk.toISOString().slice(0, 10) };
      }
    }
    const utcMs = Date.UTC(year, month - 1, day, hh, mm, ss) - BANGKOK_OFFSET_MS;
    const dateIso = `${year}-${String(month).padStart(2, '0')}-${String(day).padStart(2, '0')}`;
    return { epochMs: utcMs, dateIso };
  }

  // dd/MM/yyyy [HH:mm[:ss]]
  m = /^(\d{1,2})[.\-/](\d{1,2})[.\-/](\d{4})(?:[ T](\d{1,2}):(\d{2})(?::(\d{2}))?)?/.exec(t);
  if (m) {
    const day = Number(m[1]);
    const month = Number(m[2]);
    let year = Number(m[3]);
    if (year > 2400) year -= 543;
    const hh = Number(m[4] ?? 0);
    const mm = Number(m[5] ?? 0);
    const ss = Number(m[6] ?? 0);
    const utcMs = Date.UTC(year, month - 1, day, hh, mm, ss) - BANGKOK_OFFSET_MS;
    const dateIso = `${year}-${String(month).padStart(2, '0')}-${String(day).padStart(2, '0')}`;
    return { epochMs: utcMs, dateIso };
  }

  return null;
}

function parseNumericCell(raw: string | undefined): number | null {
  if (!raw) return null;
  const cleaned = raw.replace(/,/g, '').replace(/[^\d.-]/g, '').trim();
  if (!cleaned) return null;
  const n = Number(cleaned);
  return Number.isFinite(n) ? n : null;
}

function findColumnIndex(headers: string[], patterns: RegExp[]): number {
  for (const re of patterns) {
    const idx = headers.findIndex((h) => re.test(h));
    if (idx >= 0) return idx;
  }
  return -1;
}

export function extractDriveCsvMetricsForWindow(
  csvFilesContent: CompanionCsvContent[],
  startMs: number,
  endMs: number,
  dateIso: string,
): DriveCompanionMetrics | undefined {
  if (!csvFilesContent.length) return undefined;
  const winStart = startMs - WINDOW_PAD_MS;
  const winEnd = endMs + WINDOW_PAD_MS;

  const hrVals: number[] = [];
  const spo2Vals: number[] = [];
  const stressVals: number[] = [];
  let winSteps = 0;
  let hasWinSteps = false;
  let dailySteps = 0;
  let hasDailySteps = false;
  let winCal = 0;
  let hasWinCal = false;
  const matchedSources = new Set<string>();

  for (const file of csvFilesContent) {
    const lines = file.text
      .replace(/^\uFEFF/, '')
      .split(/\r?\n/)
      .map((l) => l.trim())
      .filter(Boolean);
    if (lines.length < 2) continue;

    const first = lines[0];
    const delimiter = (first.match(/;/g)?.length ?? 0) > (first.match(/,/g)?.length ?? 0) ? ';' : ',';
    const headers = splitCsvLine(first, delimiter).map((h) => h.toLowerCase());

    const tsIdx = findColumnIndex(headers, [/^date.?time$/, /timestamp/, /^start/, /^date$/, /^time$/]);
    if (tsIdx < 0) continue;

    const hrIdx = findColumnIndex(headers, [/heart\s*rate/, /\bbpm\b/, /\bhr\b/, /pulse/]);
    const stepsIdx = findColumnIndex(headers, [/step/]);
    const spo2Idx = findColumnIndex(headers, [/spo2/, /oxygen/, /saturation/]);
    const stressIdx = findColumnIndex(headers, [/stress/]);
    const calIdx = findColumnIndex(headers, [/calor/, /kcal/, /energy/]);

    let fileMatched = false;
    for (let i = 1; i < lines.length; i += 1) {
      const cols = splitCsvLine(lines[i], delimiter);
      const ts = parseFlexibleTimestampMs(cols[tsIdx] ?? '');
      if (!ts) continue;

      const sameDay = ts.dateIso === dateIso;
      const inWindow = ts.epochMs >= winStart && ts.epochMs <= winEnd;

      if (sameDay && stepsIdx >= 0 && (file.metricKind === 'steps' || file.metricKind === 'activity')) {
        const sVal = parseNumericCell(cols[stepsIdx]);
        if (sVal !== null && sVal >= 0 && sVal < 200_000) {
          dailySteps += sVal;
          hasDailySteps = true;
          fileMatched = true;
        }
      }

      if (!inWindow) continue;

      if (hrIdx >= 0 && (file.metricKind === 'hr' || file.metricKind === 'activity')) {
        const v = parseNumericCell(cols[hrIdx]);
        if (v !== null && v >= 30 && v <= 230) {
          hrVals.push(v);
          fileMatched = true;
        }
      }
      if (stepsIdx >= 0 && (file.metricKind === 'steps' || file.metricKind === 'activity')) {
        const v = parseNumericCell(cols[stepsIdx]);
        if (v !== null && v >= 0 && v < 100_000) {
          winSteps += v;
          hasWinSteps = true;
          fileMatched = true;
        }
      }
      if (spo2Idx >= 0 && (file.metricKind === 'spo2' || file.metricKind === 'activity')) {
        const v = parseNumericCell(cols[spo2Idx]);
        if (v !== null && v >= 70 && v <= 100) {
          spo2Vals.push(v);
          fileMatched = true;
        }
      }
      if (stressIdx >= 0 && (file.metricKind === 'stress' || file.metricKind === 'activity')) {
        const v = parseNumericCell(cols[stressIdx]);
        if (v !== null && v >= 0 && v <= 100) {
          stressVals.push(v);
          fileMatched = true;
        }
      }
      if (calIdx >= 0 && (file.metricKind === 'calories' || file.metricKind === 'activity')) {
        const v = parseNumericCell(cols[calIdx]);
        if (v !== null && v >= 0 && v <= 10_000) {
          winCal += v;
          hasWinCal = true;
          fileMatched = true;
        }
      }
    }

    if (fileMatched) matchedSources.add(file.fileName);
  }

  if (matchedSources.size === 0) return undefined;

  const avg = (arr: number[]) =>
    arr.length ? Math.round((arr.reduce((a, b) => a + b, 0) / arr.length) * 10) / 10 : null;

  return {
    windowAvgHr: hrVals.length ? Math.round(hrVals.reduce((a, b) => a + b, 0) / hrVals.length) : null,
    windowMaxHr: hrVals.length ? Math.round(Math.max(...hrVals)) : null,
    windowMinHr: hrVals.length ? Math.round(Math.min(...hrVals)) : null,
    windowSteps: hasWinSteps ? Math.round(winSteps) : null,
    dailyTotalSteps: hasDailySteps ? Math.round(dailySteps) : null,
    windowAvgSpo2: avg(spo2Vals),
    windowMinSpo2: spo2Vals.length ? Math.round(Math.min(...spo2Vals) * 10) / 10 : null,
    windowAvgStress: stressVals.length ? Math.round(stressVals.reduce((a, b) => a + b, 0) / stressVals.length) : null,
    windowCaloriesKcal: hasWinCal ? Math.round(winCal) : null,
    sources: Array.from(matchedSources),
  };
}

export function buildConcurrentMetricsContext(params: {
  summary: CurveSummary;
  workouts?: WorkoutEntry[];
  sleepData?: SleepEntry[];
  nutritionData?: MealEntry[];
  bodycompData?: BodyCompEntry[];
  companionCsvContent?: CompanionCsvContent[];
}): ConcurrentMetricsContext {
  const { summary } = params;
  const dateIso = extractStravaDateIso(summary.session.startIso) || summary.session.startIso.slice(0, 10);
  const startMs = Date.parse(summary.session.startIso);
  const endMs = Number.isFinite(startMs)
    ? startMs + Math.max(summary.session.elapsedSec, summary.session.movingSec, 0) * 1000
    : NaN;

  const matchedSheet = (params.workouts ?? []).find((w) => curveMatchesWorkout(w, summary)) ?? null;
  const activityCategory = classifyParsedSession(summary, matchedSheet);

  const sameDaySleepRaw = (params.sleepData ?? []).find((s) => toIsoDate(s.date) === dateIso);
  const sameDayMeals = (params.nutritionData ?? []).filter((m) => toIsoDate(m.date) === dateIso);
  const latestBodyRaw =
    (params.bodycompData ?? []).find((b) => toIsoDate(b.date) <= dateIso) ??
    (params.bodycompData ?? [])[0];

  const driveCompanion =
    Number.isFinite(startMs) && Number.isFinite(endMs) && (params.companionCsvContent?.length ?? 0) > 0
      ? extractDriveCsvMetricsForWindow(params.companionCsvContent!, startMs, endMs, dateIso)
      : undefined;

  const ctx: ConcurrentMetricsContext = {
    activityCategory,
    dateIso,
  };

  if (matchedSheet) {
    ctx.matchedSheetWorkout = {
      type: matchedSheet.type,
      calories: matchedSheet.calories,
      ...(matchedSheet.trainingEffect && matchedSheet.trainingEffect !== '-' ? { trainingEffect: matchedSheet.trainingEffect } : {}),
      ...(matchedSheet.recoveryHrs > 0 ? { recoveryHrs: matchedSheet.recoveryHrs } : {}),
      ...(matchedSheet.gctMs > 0 ? { gctMs: matchedSheet.gctMs } : {}),
      ...(matchedSheet.vertOscCm > 0 ? { vertOscCm: matchedSheet.vertOscCm } : {}),
      ...(matchedSheet.powerW > 0 ? { powerW: matchedSheet.powerW } : {}),
      ...(matchedSheet.strideCm > 0 ? { strideCm: matchedSheet.strideCm } : {}),
      ...(matchedSheet.steps > 0 ? { steps: matchedSheet.steps } : {}),
      ...(matchedSheet.notes && matchedSheet.notes !== '-' ? { notes: matchedSheet.notes.slice(0, 120) } : {}),
    };
  }

  if (sameDaySleepRaw) {
    ctx.sameDaySleep = {
      totalSleep: sameDaySleepRaw.totalSleep,
      score: sameDaySleepRaw.score,
      avgHrv: sameDaySleepRaw.avgHrv,
      avgHr: sameDaySleepRaw.avgHr,
      spo2: sameDaySleepRaw.spo2,
      deepSleep: sameDaySleepRaw.deepSleep,
    };
  }

  if (sameDayMeals.length > 0) {
    ctx.sameDayNutrition = {
      intakeKcal: Math.round(sameDayMeals.reduce((s, m) => s + m.calories, 0)),
      proteinG: Math.round(sameDayMeals.reduce((s, m) => s + m.protein, 0) * 10) / 10,
      carbsG: Math.round(sameDayMeals.reduce((s, m) => s + m.carbs, 0) * 10) / 10,
      fatG: Math.round(sameDayMeals.reduce((s, m) => s + m.fat, 0) * 10) / 10,
      sodiumMg: Math.round(sameDayMeals.reduce((s, m) => s + m.sodium, 0)),
      mealsCount: sameDayMeals.length,
    };
  }

  if (latestBodyRaw) {
    ctx.latestBodyComp = {
      weightKg: latestBodyRaw.weight,
      bodyFatPct: latestBodyRaw.fatPct,
      smmKg: latestBodyRaw.smm,
    };
  }

  if (driveCompanion) {
    ctx.driveCompanion = driveCompanion;
  }

  return ctx;
}

export function serializeConcurrentMetrics(ctx: ConcurrentMetricsContext): string {
  return JSON.stringify(ctx);
}
