import type { ActivityFileFormat, CurveSummary, DriveActivityFile, WorkoutEntry } from '../types/health';
import type { StravaActivityItem } from '../services/stravaService';
import { toIsoDate } from './format';

export type ActivitySportGroup = 'run' | 'cycling' | 'training' | 'walking' | 'other';
export type ActivityCategory = 'workout' | 'daily_walk';

export interface DriveActivityMeta {
  dateIso: string;
  timeLabel: string;
  sportTag: string;
  sportLabelTh: string;
  sportGroup: ActivitySportGroup;
  category: ActivityCategory;
  stemKey: string;
  priority: number;
}

export interface DriveActivitySessionGroup {
  meta: DriveActivityMeta;
  primary: DriveActivityFile;
  alternates: DriveActivityFile[];
}

export interface DailyWalkRollup {
  dateIso: string;
  shortLabel: string;
  segments: DriveActivitySessionGroup[];
  timeRangeLabel: string;
  segmentCount: number;
  primaryFile: DriveActivityFile;
}

export interface ConsolidatedDriveFeed {
  workouts: DriveActivitySessionGroup[];
  dailyWalkRollups: DailyWalkRollup[];
  allGroups: DriveActivitySessionGroup[];
}

export interface ActivityDateBucket {
  dateIso: string;
  displayDate: string;
  shortLabel: string;
  workoutCount: number;
  curveCount: number;
  totalCount: number;
}

const BANGKOK_OFFSET_MS = 7 * 3600 * 1000;
const THAI_MONTHS_SHORT = [
  '', 'ม.ค.', 'ก.พ.', 'มี.ค.', 'เม.ย.', 'พ.ค.', 'มิ.ย.',
  'ก.ค.', 'ส.ค.', 'ก.ย.', 'ต.ค.', 'พ.ย.', 'ธ.ค.',
];

const HEALTH_SYNC_RE =
  /^(\d{4})[.\-_](\d{2})[.\-_](\d{2})[\s_T](\d{2})[.\-_:](\d{2})(?:-(.+?))?(?:\.(?:fit|tcx|gpx)(?:\.gz)?)?$/i;
const ISO_DATE_IN_NAME_RE = /(\d{4})[.\-_](\d{2})[.\-_](\d{2})/;
const COMPACT_DATE_IN_NAME_RE = /(\d{4})(0[1-9]|1[0-2])([0-2]\d|3[01])/;
const STRIP_EXT_RE = /\.(fit|tcx|gpx)(?:\.gz)?$/i;

function classifySport(rawTag: string): {
  sportTag: string;
  sportLabelTh: string;
  sportGroup: ActivitySportGroup;
  priority: number;
} {
  const upper = rawTag.trim().toUpperCase();
  if (/RUN|JOG|TRAIL|MARATHON|TREADMILL/.test(upper)) {
    return { sportTag: upper || 'RUNNING', sportLabelTh: 'วิ่ง', sportGroup: 'run', priority: 0 };
  }
  if (/CYCL|BIKE|RIDING|SPIN/.test(upper)) {
    return { sportTag: upper || 'CYCLING', sportLabelTh: 'ปั่นจักรยาน', sportGroup: 'cycling', priority: 0 };
  }
  if (/TRAIN|STRENGTH|GYM|WORKOUT|WEIGHT|YOGA|PILATES|CORE|HIIT|FITNESS/.test(upper)) {
    return { sportTag: upper || 'TRAINING', sportLabelTh: 'ฝึกซ้อม', sportGroup: 'training', priority: 1 };
  }
  if (/WALK|HIKE/.test(upper)) {
    return { sportTag: upper || 'WALKING', sportLabelTh: 'เดิน', sportGroup: 'walking', priority: 2 };
  }
  return { sportTag: upper || 'ACTIVITY', sportLabelTh: 'กิจกรรม', sportGroup: 'other', priority: 3 };
}

function toBangkokIsoParts(isoTimestamp: string): { dateIso: string; timeLabel: string } {
  const ms = Date.parse(isoTimestamp);
  if (!Number.isFinite(ms)) return { dateIso: '', timeLabel: '' };
  const bkk = new Date(ms + BANGKOK_OFFSET_MS);
  const y = bkk.getUTCFullYear();
  const m = String(bkk.getUTCMonth() + 1).padStart(2, '0');
  const d = String(bkk.getUTCDate()).padStart(2, '0');
  const hh = String(bkk.getUTCHours()).padStart(2, '0');
  const mm = String(bkk.getUTCMinutes()).padStart(2, '0');
  return { dateIso: `${y}-${m}-${d}`, timeLabel: `${hh}:${mm}` };
}

function formatRank(format: ActivityFileFormat, gzipped: boolean): number {
  const base = format === 'fit' ? 0 : format === 'tcx' ? 2 : 4;
  return base + (gzipped ? 1 : 0);
}

export function extractStravaDateIso(startDateIso: string): string {
  return toBangkokIsoParts(startDateIso).dateIso;
}

export function extractStravaTimeLabel(startDateIso: string): string {
  return toBangkokIsoParts(startDateIso).timeLabel;
}

export function formatThaiShortDate(dateIso: string): string {
  const parts = dateIso.split('-');
  if (parts.length !== 3) return dateIso;
  const m = Number(parts[1]);
  const d = Number(parts[2]);
  if (!Number.isFinite(m) || !Number.isFinite(d) || m < 1 || m > 12) return dateIso;
  return `${d} ${THAI_MONTHS_SHORT[m]}`;
}

export function formatDisplayDateFromIso(dateIso: string): string {
  const parts = dateIso.split('-');
  if (parts.length !== 3) return dateIso;
  return `${parts[2]}/${parts[1]}/${parts[0]}`;
}

const WORKOUT_WALK_HINT_RE = /WORKOUT|BRISK|FITNESS|POWER|TREADMILL|HIKE|TRAIL/i;

function parseTimeMinutes(timeLabel: string): number | null {
  const m = /^(\d{1,2}):(\d{2})$/.exec(timeLabel.trim());
  if (!m) return null;
  const hh = Number(m[1]);
  const mm = Number(m[2]);
  if (!Number.isFinite(hh) || !Number.isFinite(mm) || hh < 0 || hh > 23 || mm < 0 || mm > 59) return null;
  return hh * 60 + mm;
}

function classifyPreDownloadCategory(
  file: DriveActivityFile,
  sportGroup: ActivitySportGroup,
  sportTag: string,
): ActivityCategory {
  if (sportGroup === 'run' || sportGroup === 'cycling' || sportGroup === 'training') {
    return 'workout';
  }
  if (sportGroup === 'walking' || /STEPS|DAILY/i.test(sportTag) || /WALK|STEPS|DAILY/i.test(file.name)) {
    if (WORKOUT_WALK_HINT_RE.test(file.name)) return 'workout';
    const sz = file.sizeBytes ?? 0;
    if (file.format === 'fit' && sz > 20 * 1024) return 'workout';
    if (file.format === 'tcx' && sz > 80 * 1024) return 'workout';
    return 'daily_walk';
  }
  return 'workout';
}

function areSportsCompatible(a: ActivitySportGroup, b: ActivitySportGroup): boolean {
  return a === b || a === 'other' || b === 'other';
}

/**
 * Post-parse refinement distinguishing structured workouts from incidental daily walks.
 */
export function classifyParsedSession(
  summary: Pick<CurveSummary, 'session'>,
  matchedWorkout?: WorkoutEntry | null,
): ActivityCategory {
  if (matchedWorkout) return 'workout';
  const sport = summary.session.sport;
  if (sport === 'walking') {
    const movingSec = summary.session.movingSec ?? 0;
    const avgHr = summary.session.avgHr;
    const distM = summary.session.distM;
    const avgPace = summary.session.avgPace;
    const isIntentionalWorkout =
      movingSec >= 1200 &&
      ((avgHr !== null && avgHr >= 110) ||
        (distM !== null && distM >= 1800) ||
        (avgPace !== null && avgPace <= 11.0));
    return isIntentionalWorkout ? 'workout' : 'daily_walk';
  }
  if (sport === 'other') {
    const avgHr = summary.session.avgHr;
    if (avgHr !== null && avgHr < 115 && summary.session.movingSec < 900) return 'daily_walk';
  }
  return 'workout';
}

/**
 * Extracts local date, time, sport category, and deduplication stem key from a Drive activity file.
 * Parses Health Sync / watch filenames first, falling back to `modifiedTime` in Asia/Bangkok (UTC+7).
 */
export function extractDriveFileMeta(file: DriveActivityFile): DriveActivityMeta {
  const trimmed = file.name.trim();
  const hs = HEALTH_SYNC_RE.exec(trimmed);
  if (hs) {
    const dateIso = `${hs[1]}-${hs[2]}-${hs[3]}`;
    const timeLabel = `${hs[4]}:${hs[5]}`;
    const sport = classifySport(hs[6] ?? '');
    const category = classifyPreDownloadCategory(file, sport.sportGroup, sport.sportTag);
    return {
      dateIso,
      timeLabel,
      sportTag: sport.sportTag,
      sportLabelTh: sport.sportLabelTh,
      sportGroup: sport.sportGroup,
      category,
      stemKey: `${dateIso}|${timeLabel}|${sport.sportTag}`,
      priority: sport.priority,
    };
  }

  const modParts = toBangkokIsoParts(file.modifiedTime);
  const isoInName = ISO_DATE_IN_NAME_RE.exec(trimmed);
  const compactInName = COMPACT_DATE_IN_NAME_RE.exec(trimmed);
  const dateIso = isoInName
    ? `${isoInName[1]}-${isoInName[2]}-${isoInName[3]}`
    : compactInName
      ? `${compactInName[1]}-${compactInName[2]}-${compactInName[3]}`
      : modParts.dateIso;

  const baseStem = trimmed.replace(STRIP_EXT_RE, '').trim().toLowerCase() || trimmed.toLowerCase();
  const sport = classifySport(baseStem);
  const category = classifyPreDownloadCategory(file, sport.sportGroup, sport.sportTag);
  return {
    dateIso,
    timeLabel: modParts.timeLabel,
    sportTag: sport.sportTag,
    sportLabelTh: sport.sportLabelTh,
    sportGroup: sport.sportGroup,
    category,
    stemKey: `${dateIso}|${baseStem}`,
    priority: sport.priority,
  };
}

/**
 * Groups duplicate activity exports (.fit + .tcx + .gpx for the same session, including ±5 min
 * export timestamp jitter for compatible sports) into one entry, choosing `.fit` > `.tcx` > `.gpx`.
 */
export function groupDriveFilesBySession(files: DriveActivityFile[]): DriveActivitySessionGroup[] {
  const buckets: Array<{ meta: DriveActivityMeta; files: DriveActivityFile[] }> = [];
  const byStem = new Map<string, { meta: DriveActivityMeta; files: DriveActivityFile[] }>();

  for (const file of files) {
    const meta = extractDriveFileMeta(file);
    const exact = byStem.get(meta.stemKey);
    if (exact) {
      exact.files.push(file);
      if (meta.priority < exact.meta.priority) exact.meta = meta;
      continue;
    }

    const mins = parseTimeMinutes(meta.timeLabel);
    const fuzzy =
      mins !== null
        ? buckets.find((b) => {
            if (b.meta.dateIso !== meta.dateIso) return false;
            const bm = parseTimeMinutes(b.meta.timeLabel);
            if (bm === null || Math.abs(bm - mins) > 5) return false;
            return areSportsCompatible(b.meta.sportGroup, meta.sportGroup);
          })
        : undefined;

    if (fuzzy) {
      fuzzy.files.push(file);
      if (meta.priority < fuzzy.meta.priority) fuzzy.meta = meta;
    } else {
      const bucket = { meta, files: [file] };
      byStem.set(meta.stemKey, bucket);
      buckets.push(bucket);
    }
  }

  const groups: DriveActivitySessionGroup[] = [];
  for (const bucket of buckets) {
    const ordered = [...bucket.files].sort((a, b) => {
      const rankDiff = formatRank(a.format, a.gzipped) - formatRank(b.format, b.gzipped);
      if (rankDiff !== 0) return rankDiff;
      return (b.sizeBytes ?? 0) - (a.sizeBytes ?? 0);
    });
    const [primary, ...alternates] = ordered;
    groups.push({ meta: bucket.meta, primary, alternates });
  }

  return groups.sort((a, b) => {
    const dateCmp = b.meta.dateIso.localeCompare(a.meta.dateIso);
    if (dateCmp !== 0) return dateCmp;
    if (a.meta.priority !== b.meta.priority) return a.meta.priority - b.meta.priority;
    return b.meta.timeLabel.localeCompare(a.meta.timeLabel);
  });
}

/**
 * Separates consolidated Drive sessions into distinct workouts and one daily rollup card per date
 * for incidental daily walks.
 */
export function consolidateDriveActivities(
  files: DriveActivityFile[],
  loggedWorkouts: WorkoutEntry[] = [],
): ConsolidatedDriveFeed {
  const allGroups = groupDriveFilesBySession(files);
  const sheetWorkoutDates = new Set(
    loggedWorkouts.map((w) => toIsoDate(w.date)).filter((d) => /^\d{4}-\d{2}-\d{2}$/.test(d)),
  );
  const workouts: DriveActivitySessionGroup[] = [];
  const walksByDate = new Map<string, DriveActivitySessionGroup[]>();

  for (const g of allGroups) {
    const isMatchedSheetWalk =
      g.meta.category === 'daily_walk' &&
      sheetWorkoutDates.has(g.meta.dateIso) &&
      loggedWorkouts.some(
        (w) => toIsoDate(w.date) === g.meta.dateIso && /walk|hike/i.test(w.type),
      );
    const effectiveCategory: ActivityCategory = isMatchedSheetWalk ? 'workout' : g.meta.category;
    const normalizedGroup: DriveActivitySessionGroup =
      effectiveCategory === g.meta.category
        ? g
        : { ...g, meta: { ...g.meta, category: effectiveCategory } };

    if (effectiveCategory === 'workout') {
      workouts.push(normalizedGroup);
    } else {
      const list = walksByDate.get(g.meta.dateIso) ?? [];
      list.push(normalizedGroup);
      walksByDate.set(g.meta.dateIso, list);
    }
  }

  const dailyWalkRollups: DailyWalkRollup[] = Array.from(walksByDate.entries())
    .sort((a, b) => b[0].localeCompare(a[0]))
    .map(([dateIso, segments]) => {
      const orderedByTime = [...segments].sort((a, b) => a.meta.timeLabel.localeCompare(b.meta.timeLabel));
      const times = orderedByTime.map((s) => s.meta.timeLabel).filter(Boolean);
      const timeRangeLabel =
        times.length >= 2 && times[0] !== times[times.length - 1]
          ? `${times[0]} – ${times[times.length - 1]}`
          : (times[0] ?? '—');
      const primaryFile = [...segments].sort((a, b) => (b.primary.sizeBytes ?? 0) - (a.primary.sizeBytes ?? 0))[0]
        .primary;
      return {
        dateIso,
        shortLabel: formatThaiShortDate(dateIso),
        segments: orderedByTime,
        timeRangeLabel,
        segmentCount: segments.length,
        primaryFile,
      };
    });

  return { workouts, dailyWalkRollups, allGroups };
}

/**
 * Builds a unified newest-first list of active dates across logged sheet workouts, Drive curve sessions, and Strava.
 */
export function buildAvailableActivityDates(params: {
  workouts?: WorkoutEntry[];
  driveFiles?: DriveActivityFile[];
  stravaItems?: StravaActivityItem[];
}): ActivityDateBucket[] {
  const buckets = new Map<string, { workoutCount: number; curveCount: number }>();
  const touch = (iso: string) => {
    if (!/^\d{4}-\d{2}-\d{2}$/.test(iso)) return null;
    let b = buckets.get(iso);
    if (!b) {
      b = { workoutCount: 0, curveCount: 0 };
      buckets.set(iso, b);
    }
    return b;
  };

  for (const w of params.workouts ?? []) {
    const iso = toIsoDate(w.date);
    const b = touch(iso);
    if (b) b.workoutCount += 1;
  }

  for (const g of groupDriveFilesBySession(params.driveFiles ?? [])) {
    const b = touch(g.meta.dateIso);
    if (b) b.curveCount += 1;
  }

  for (const s of params.stravaItems ?? []) {
    const iso = extractStravaDateIso(s.startDateIso);
    const b = touch(iso);
    if (b) b.curveCount += 1;
  }

  return Array.from(buckets.entries())
    .sort((a, b) => b[0].localeCompare(a[0]))
    .map(([dateIso, counts]) => ({
      dateIso,
      displayDate: formatDisplayDateFromIso(dateIso),
      shortLabel: formatThaiShortDate(dateIso),
      workoutCount: counts.workoutCount,
      curveCount: counts.curveCount,
      totalCount: counts.workoutCount + counts.curveCount,
    }));
}
