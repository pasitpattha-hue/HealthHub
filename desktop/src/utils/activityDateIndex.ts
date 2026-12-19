import type { ActivityFileFormat, DriveActivityFile, WorkoutEntry } from '../types/health';
import type { StravaActivityItem } from '../services/stravaService';
import { toIsoDate } from './format';

export type ActivitySportGroup = 'run' | 'cycling' | 'training' | 'walking' | 'other';

export interface DriveActivityMeta {
  dateIso: string;
  timeLabel: string;
  sportTag: string;
  sportLabelTh: string;
  sportGroup: ActivitySportGroup;
  stemKey: string;
  priority: number;
}

export interface DriveActivitySessionGroup {
  meta: DriveActivityMeta;
  primary: DriveActivityFile;
  alternates: DriveActivityFile[];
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
    return {
      dateIso,
      timeLabel,
      sportTag: sport.sportTag,
      sportLabelTh: sport.sportLabelTh,
      sportGroup: sport.sportGroup,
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
  return {
    dateIso,
    timeLabel: modParts.timeLabel,
    sportTag: sport.sportTag,
    sportLabelTh: sport.sportLabelTh,
    sportGroup: sport.sportGroup,
    stemKey: `${dateIso}|${baseStem}`,
    priority: sport.priority,
  };
}

/**
 * Groups duplicate activity exports (.fit + .tcx + .gpx for the same session) into one entry,
 * choosing `.fit` > `.tcx` > `.gpx` as primary and preserving alternates.
 */
export function groupDriveFilesBySession(files: DriveActivityFile[]): DriveActivitySessionGroup[] {
  const byStem = new Map<string, { meta: DriveActivityMeta; files: DriveActivityFile[] }>();
  for (const file of files) {
    const meta = extractDriveFileMeta(file);
    const existing = byStem.get(meta.stemKey);
    if (existing) {
      existing.files.push(file);
    } else {
      byStem.set(meta.stemKey, { meta, files: [file] });
    }
  }

  const groups: DriveActivitySessionGroup[] = [];
  for (const bucket of byStem.values()) {
    const ordered = [...bucket.files].sort(
      (a, b) => formatRank(a.format, a.gzipped) - formatRank(b.format, b.gzipped),
    );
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
