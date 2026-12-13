import type { CurveSummary, WorkoutEntry } from '../types/health';

const BANGKOK_OFFSET_MS = 7 * 3600 * 1000;
const MATCH_MAX_DELTA_MS = 3 * 60 * 1000;
const MATCH_MAX_DIST_RATIO = 0.1;

/** Parses `dd/mm/yyyy HH:MM[:SS]` (Asia/Bangkok wall time, as stored in the sheet) into epoch ms. */
export function parseWorkoutDateTime(full: string): number | null {
  const m = /^\s*(\d{1,2})\/(\d{1,2})\/(\d{4})[ T](\d{1,2}):(\d{2})(?::(\d{2}))?/.exec(full);
  if (!m) return null;
  let year = Number(m[3]);
  if (year > 2400) year -= 543;
  const ms = Date.UTC(year, Number(m[2]) - 1, Number(m[1]), Number(m[4]), Number(m[5]), Number(m[6] ?? 0));
  return Number.isFinite(ms) ? ms - BANGKOK_OFFSET_MS : null;
}

/** ARCHITECTURE §5.4: start within 3 min and distance within 10% (or distance missing on either side). */
export function curveMatchesWorkout(entry: WorkoutEntry, summary: Pick<CurveSummary, 'session'>): boolean {
  const t = parseWorkoutDateTime(entry.fullDateTime);
  const start = Date.parse(summary.session.startIso);
  if (t === null || !Number.isFinite(start)) return false;
  if (Math.abs(t - start) > MATCH_MAX_DELTA_MS) return false;
  const curveKm = summary.session.distM === null ? null : summary.session.distM / 1000;
  if (curveKm === null || !(entry.distance > 0)) return true;
  return Math.abs(entry.distance - curveKm) / Math.max(entry.distance, curveKm) <= MATCH_MAX_DIST_RATIO;
}

export function findMatchingCurveKey(
  entry: WorkoutEntry,
  curves: Array<{ key: string; summary: Pick<CurveSummary, 'session'> }>,
): string | null {
  for (const c of curves) if (curveMatchesWorkout(entry, c.summary)) return c.key;
  return null;
}
