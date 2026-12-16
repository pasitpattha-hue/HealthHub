import type {
  ActivityFileFormat,
  ActivityParseResult,
  ActivitySessionMeta,
  ActivitySource,
  ActivitySport,
  ChannelCoverage,
  ParseWarningCode,
  TelemetrySample,
} from '../../types/health';
import type { RawActivity, RawPoint } from './tcxParser';

export const ACTIVITY_ERROR_MESSAGES_TH: Record<string, string> = {
  EMPTY_FILE: 'ไฟล์ว่างเปล่า ไม่มีข้อมูลการออกกำลังกาย',
  TOO_LARGE: 'ไฟล์ใหญ่เกิน 50 MB',
  UNSUPPORTED_FORMAT: 'รองรับเฉพาะไฟล์ .fit, .tcx และ .gpx',
  CORRUPT_HEADER: 'ไฟล์ .fit เสียหาย อ่านส่วนหัวไม่ได้',
  XML_INVALID: 'ไฟล์ .tcx ไม่ใช่ XML ที่ถูกต้อง',
  NO_RECORDS: 'ไม่พบข้อมูลรายวินาทีที่ใช้งานได้ในไฟล์นี้',
  GZIP_FAILED: 'แตกไฟล์ .gz ไม่สำเร็จ',
  'auth-required': 'กรุณาเข้าสู่ระบบ Gmail เพื่อดึงไฟล์จาก Google Drive',
  'auth-expired': 'สิทธิ์เข้าถึง Google หมดอายุ กรุณาเข้าสู่ระบบใหม่',
  'empty-folder': 'ไม่พบไฟล์ .fit/.tcx ในโฟลเดอร์ Health Sync Activities',
};

export const NORMALIZE_CONSTANTS = {
  PAUSE_GAP_SEC: 10,
  MAX_WEIGHT_SEC: 5,
  MIN_SPEED_MPS: 0.5,
  MIN_VALID_SAMPLES: 30,
  MIN_MOVING_SEC: 60,
  HR_MIN: 30,
  HR_MAX: 230,
  SPEED_MAX: 30,
  CAD_MAX: 260,
  ALT_MIN: -500,
  ALT_MAX: 9000,
} as const;

export interface NormalizeOptions {
  fileName: string;
  source: ActivitySource;
  /** stable id suffix: Drive file id, or sha256-16 for local files */
  idKey: string;
  driveFileId?: string;
  driveModifiedTime?: string;
}

/** FIT sport / sub_sport -> ActivitySport label understood by `mapSportLabel`. */
export function fitSportLabel(sport: number | null, sub: number | null): string {
  switch (sport) {
    case 1:
      if (sub === 3) return 'trail_running';
      if (sub === 1) return 'treadmill';
      return 'running';
    case 11:
      return 'walking';
    case 17:
      return 'hiking';
    case 2:
      return 'cycling';
    default:
      return 'other';
  }
}

export function mapSportLabel(label: string): ActivitySport {
  switch (label.trim().toLowerCase()) {
    case 'running':
    case 'run':
    case 'outdoor run':
    case 'virtualrun':
    case 'virtual_run':
      return 'running';
    case 'trail_running':
    case 'trail run':
    case 'trailrun':
      return 'trail_running';
    case 'treadmill':
    case 'indoor run':
    case 'indoor_run':
    case 'treadmill running':
      return 'treadmill';
    case 'walking':
    case 'walk':
      return 'walking';
    case 'hiking':
    case 'hike':
      return 'hiking';
    case 'cycling':
    case 'biking':
    case 'ride':
    case 'virtualride':
    case 'ebikeride':
      return 'cycling';
    default:
      return 'other';
  }
}

const RUN_TYPE: ActivitySport[] = ['running', 'trail_running', 'treadmill'];
const FOOT_TYPE: ActivitySport[] = ['running', 'trail_running', 'treadmill', 'walking', 'hiking'];

function median(values: number[]): number | null {
  if (!values.length) return null;
  const s = [...values].sort((a, b) => a - b);
  const m = s.length >> 1;
  return s.length % 2 ? s[m] : (s[m - 1] + s[m]) / 2;
}

/** Sample weights: clamp(dt, 0, 5); last sample of a segment gets 1; gap intervals 0. */
export function sampleWeights(samples: { timestamp: number; segment: number }[]): number[] {
  const w = Array.from({ length: samples.length }, () => 0);
  for (let i = 0; i < samples.length; i++) {
    const next = samples[i + 1];
    if (!next || next.segment !== samples[i].segment) {
      w[i] = 1;
    } else {
      const dt = (next.timestamp - samples[i].timestamp) / 1000;
      w[i] = Math.min(Math.max(dt, 0), NORMALIZE_CONSTANTS.MAX_WEIGHT_SEC);
    }
  }
  return w;
}

export function round1(v: number): number {
  return signRound(v * 10) / 10;
}

export function signRound(v: number): number {
  return Math.sign(v) * Math.round(Math.abs(v));
}

interface WorkPoint extends RawPoint {
  trackStart: boolean;
}

export function normalizeSession(raw: RawActivity, opts: NormalizeOptions): ActivityParseResult {
  const C = NORMALIZE_CONSTANTS;
  const warnings = new Set<ParseWarningCode>(raw.warnings);
  const sport = mapSportLabel(raw.sportLabel);

  // 1. order + dedupe
  const trackStartSet = new Set(raw.trackStarts);
  let pts: WorkPoint[] = raw.points.map((p, i) => ({ ...p, trackStart: trackStartSet.has(i) }));
  let reordered = false;
  for (let i = 1; i < pts.length; i++) {
    if (pts[i].tMs < pts[i - 1].tMs) {
      reordered = true;
      break;
    }
  }
  if (reordered) {
    warnings.add('TIMESTAMP_REORDERED');
    pts = pts.map((p, i) => ({ p, i })).sort((a, b) => a.p.tMs - b.p.tMs || a.i - b.i).map((x) => x.p);
  }
  const merged: WorkPoint[] = [];
  for (const p of pts) {
    const last = merged[merged.length - 1];
    if (last && last.tMs === p.tMs) {
      warnings.add('DUPLICATE_TIMESTAMPS');
      last.lat = p.lat ?? last.lat;
      last.lon = p.lon ?? last.lon;
      last.alt = p.alt ?? last.alt;
      last.hr = p.hr ?? last.hr;
      last.cadRpm = p.cadRpm ?? last.cadRpm;
      last.distM = p.distM ?? last.distM;
      last.speed = p.speed ?? last.speed;
      last.trackStart = last.trackStart || p.trackStart;
    } else {
      merged.push({ ...p });
    }
  }
  pts = merged;

  // drop points recorded while the timer was stopped
  if (raw.timerGaps.length) {
    pts = pts.filter((p) => !raw.timerGaps.some((g) => p.tMs > g.stopMs && p.tMs < g.startMs));
  }
  if (pts.length < C.MIN_VALID_SAMPLES) return fail('NO_RECORDS');

  // 3. cadence unit (before range validation so the 0..260 check sees spm)
  const rawCad = pts.map((p) => p.cadRpm).filter((v): v is number => v !== null && v > 0);
  const medCad = median(rawCad);
  const alreadySpm = rawCad.length > 0 && rawCad.filter((v) => v > 130).length > rawCad.length * 0.05;
  let doubleCad = false;
  if (RUN_TYPE.includes(sport)) {
    doubleCad = medCad !== null && medCad < 120 && !alreadySpm;
    if (doubleCad) warnings.add('CADENCE_DOUBLED');
  } else if (FOOT_TYPE.includes(sport)) {
    doubleCad = !alreadySpm;
  }

  // 2. range validation
  let dropped = false;
  const inRange = (v: number | null, lo: number, hi: number): number | null => {
    if (v === null) return null;
    if (!Number.isFinite(v) || v < lo || v > hi) {
      dropped = true;
      return null;
    }
    return v;
  };
  for (const p of pts) {
    p.hr = inRange(p.hr, C.HR_MIN, C.HR_MAX);
    p.speed = inRange(p.speed, 0, C.SPEED_MAX);
    p.cadRpm = inRange(p.cadRpm === null ? null : doubleCad ? p.cadRpm * 2 : p.cadRpm, 0, C.CAD_MAX);
    p.alt = inRange(p.alt, C.ALT_MIN, C.ALT_MAX);
    if (p.distM !== null && (!Number.isFinite(p.distM) || p.distM < 0)) {
      p.distM = null;
      dropped = true;
    }
  }
  if (dropped) warnings.add('OUT_OF_RANGE_VALUES_DROPPED');

  // 6. segments (computed before speed/distance derivation)
  const n = pts.length;
  const segment = Array.from({ length: n }, () => 0);
  const movingSec = Array.from({ length: n }, () => 0);
  const gapMs = C.PAUSE_GAP_SEC * 1000;
  for (let i = 1; i < n; i++) {
    const dt = pts[i].tMs - pts[i - 1].tMs;
    let newSeg = dt > gapMs || pts[i].trackStart;
    if (!newSeg && raw.timerGaps.length) {
      newSeg = raw.timerGaps.some((g) => g.stopMs >= pts[i - 1].tMs && g.stopMs < pts[i].tMs);
    }
    segment[i] = segment[i - 1] + (newSeg ? 1 : 0);
    movingSec[i] = movingSec[i - 1] + (newSeg ? 0 : Math.min(dt / 1000, C.PAUSE_GAP_SEC));
  }

  // 6b. sub-6-second multi-rate sensor alignment (interpolates slow 5s HR/cadence/altitude onto 1Hz GPS)
  const alignChannel = (get: (p: WorkPoint) => number | null, set: (p: WorkPoint, v: number) => void) => {
    let segStart = 0;
    while (segStart < n) {
      let segEnd = segStart;
      while (segEnd + 1 < n && segment[segEnd + 1] === segment[segStart]) segEnd++;
      let firstIdx = -1;
      let prevIdx = -1;
      for (let i = segStart; i <= segEnd; i++) {
        const curV = get(pts[i]);
        if (curV === null) continue;
        if (firstIdx < 0) firstIdx = i;
        if (prevIdx >= 0 && i - prevIdx > 1) {
          const dt = pts[i].tMs - pts[prevIdx].tMs;
          if (dt > 0 && dt <= 6000) {
            const prevV = get(pts[prevIdx]) as number;
            for (let k = prevIdx + 1; k < i; k++) {
              const frac = (pts[k].tMs - pts[prevIdx].tMs) / dt;
              set(pts[k], prevV + frac * (curV - prevV));
            }
          }
        }
        prevIdx = i;
      }
      if (firstIdx > segStart && pts[firstIdx].tMs - pts[segStart].tMs <= 5000) {
        const fv = get(pts[firstIdx]) as number;
        for (let k = segStart; k < firstIdx; k++) set(pts[k], fv);
      }
      if (prevIdx >= segStart && prevIdx < segEnd && pts[segEnd].tMs - pts[prevIdx].tMs <= 5000) {
        const lv = get(pts[prevIdx]) as number;
        for (let k = prevIdx + 1; k <= segEnd; k++) set(pts[k], lv);
      }
      segStart = segEnd + 1;
    }
  };
  alignChannel((p) => p.alt, (p, v) => { p.alt = v; });
  alignChannel((p) => p.hr, (p, v) => { p.hr = v; });
  alignChannel((p) => p.cadRpm, (p, v) => { p.cadRpm = v; });

  // 4. distance monotonic
  let maxD = -Infinity;
  for (const p of pts) {
    if (p.distM === null) continue;
    if (p.distM < maxD) p.distM = null;
    else maxD = p.distM;
  }
  const withDist = pts.filter((p) => p.distM !== null).length;
  const withSpeed = pts.filter((p) => p.speed !== null).length;
  const withGps = pts.filter((p) => p.lat !== null && p.lon !== null).length;

  const computeGpsDist = (): number[] => {
    const out = Array.from({ length: n }, () => 0);
    const EARTH_R = 6371000;
    const RAD = Math.PI / 180;
    let d = 0;
    let prevIdx = -1;
    for (let i = 0; i < n; i++) {
      if (i > 0 && segment[i] !== segment[i - 1]) prevIdx = -1;
      const lat = pts[i].lat;
      const lon = pts[i].lon;
      if (lat !== null && lon !== null) {
        if (prevIdx >= 0) {
          const pLat = pts[prevIdx].lat as number;
          const pLon = pts[prevIdx].lon as number;
          const dLat = (lat - pLat) * RAD;
          const dLon = (lon - pLon) * RAD;
          const sLat = Math.sin(dLat / 2);
          const sLon = Math.sin(dLon / 2);
          const h = Math.min(1, sLat * sLat + Math.cos(pLat * RAD) * Math.cos(lat * RAD) * sLon * sLon);
          const stepM = 2 * EARTH_R * Math.asin(Math.sqrt(h));
          const dtSec = (pts[i].tMs - pts[prevIdx].tMs) / 1000;
          if (dtSec > 0 && stepM / Math.max(dtSec, 0.5) <= C.SPEED_MAX) {
            d += stepM;
          }
        }
        prevIdx = i;
      }
      out[i] = d;
    }
    return out;
  };

  const computeSpeedDist = (): number[] => {
    const out = Array.from({ length: n }, () => 0);
    let d = 0;
    for (let i = 0; i < n; i++) {
      if (i > 0 && segment[i] === segment[i - 1]) {
        const dt = Math.min((pts[i].tMs - pts[i - 1].tMs) / 1000, C.PAUSE_GAP_SEC);
        d += (pts[i].speed ?? 0) * dt;
      }
      out[i] = d;
    }
    return out;
  };

  let distReplaced = false;
  if (withDist >= n * 0.2) {
    let firstRecDist: number | null = null;
    let lastRecDist: number | null = null;
    let prevDistIdx = -1;
    let impossibleJumpM = 0;
    for (let i = 0; i < n; i++) {
      const d = pts[i].distM;
      if (d === null) continue;
      if (firstRecDist === null) firstRecDist = d;
      lastRecDist = d;
      if (prevDistIdx >= 0) {
        const dd = d - (pts[prevDistIdx].distM as number);
        const dtSec = (pts[i].tMs - pts[prevDistIdx].tMs) / 1000;
        const sameSeg = segment[i] === segment[prevDistIdx];
        const maxStep = Math.max(dtSec, 1) * C.SPEED_MAX * 1.5;
        if ((sameSeg && dd > Math.max(80, maxStep)) || (!sameSeg && dtSec <= 30 && dd > Math.max(250, maxStep))) {
          impossibleJumpM += dd;
        }
      }
      prevDistIdx = i;
    }
    const recSpan = firstRecDist !== null && lastRecDist !== null ? lastRecDist - firstRecDist : 0;
    const hasImpossibleJumps = recSpan > 200 && impossibleJumpM > Math.max(250, recSpan * 0.1);
    if (hasImpossibleJumps && withGps >= n * 0.6) {
      const gpsDist = computeGpsDist();
      const gpsTotal = gpsDist[n - 1];
      if (gpsTotal >= 200 && (recSpan > gpsTotal * 1.5 || recSpan < gpsTotal * 0.4)) {
        for (let i = 0; i < n; i++) pts[i].distM = gpsDist[i];
        warnings.add('OUT_OF_RANGE_VALUES_DROPPED');
        warnings.add('DISTANCE_DERIVED_FROM_GPS');
        distReplaced = true;
      }
    } else if (hasImpossibleJumps && withGps < n * 0.6 && withSpeed >= n * 0.2) {
      const speedDist = computeSpeedDist();
      const speedTotal = speedDist[n - 1];
      if (speedTotal >= 200 && (recSpan > speedTotal * 1.5 || recSpan < speedTotal * 0.4)) {
        for (let i = 0; i < n; i++) pts[i].distM = speedDist[i];
        warnings.add('OUT_OF_RANGE_VALUES_DROPPED');
        warnings.add('DISTANCE_DERIVED_FROM_SPEED');
        distReplaced = true;
      }
    }
  }

  if (!distReplaced) {
    if (withDist < n * 0.2 && withGps >= n * 0.6 && withSpeed < n * 0.6) {
      const gpsDist = computeGpsDist();
      for (let i = 0; i < n; i++) pts[i].distM = gpsDist[i];
      warnings.add('DISTANCE_DERIVED_FROM_GPS');
    } else if (withDist < n * 0.2 && withSpeed >= n * 0.2) {
      const speedDist = computeSpeedDist();
      for (let i = 0; i < n; i++) pts[i].distM = speedDist[i];
      warnings.add('DISTANCE_DERIVED_FROM_SPEED');
    }
  }

  // 5. speed derivation (centred 5 s window)
  let speedDerived = false;
  for (let i = 0; i < n; i++) {
    if (pts[i].speed !== null || pts[i].distM === null) continue;
    let j = i;
    while (j > 0 && segment[j - 1] === segment[i] && pts[i].tMs - pts[j - 1].tMs <= 2500) j--;
    let k = i;
    while (k < n - 1 && segment[k + 1] === segment[i] && pts[k + 1].tMs - pts[i].tMs <= 2500) k++;
    while (j < i && pts[j].distM === null) j++;
    while (k > i && pts[k].distM === null) k--;
    const dtSec = (pts[k].tMs - pts[j].tMs) / 1000;
    if (k > j && dtSec > 0 && pts[j].distM !== null && pts[k].distM !== null) {
      const v = ((pts[k].distM as number) - (pts[j].distM as number)) / dtSec;
      if (v >= 0 && v <= C.SPEED_MAX) {
        pts[i].speed = v;
        speedDerived = true;
      }
    }
  }
  if (speedDerived) warnings.add('SPEED_DERIVED_FROM_DISTANCE');

  const firstDist = pts.find((p) => p.distM !== null)?.distM ?? 0;
  const t0 = pts[0].tMs;
  const samples: TelemetrySample[] = pts.map((p, i) => {
    const speed = p.speed;
    const pace = speed !== null && speed >= C.MIN_SPEED_MPS ? 1000 / speed / 60 : null;
    return {
      timestamp: p.tMs,
      elapsedSec: (p.tMs - t0) / 1000,
      movingSec: movingSec[i],
      segment: segment[i],
      hr: p.hr,
      speedMps: speed,
      paceMinKm: pace !== null && pace <= 30 ? pace : null,
      cadenceSpm: p.cadRpm === null ? null : Math.round(p.cadRpm),
      altitudeM: p.alt,
      distanceM: p.distM === null ? null : p.distM - firstDist,
      lat: p.lat,
      lon: p.lon,
    };
  });

  const totalMovingSec = movingSec[n - 1];
  if (totalMovingSec < C.MIN_MOVING_SEC) return fail('NO_RECORDS');

  // coverage
  const w = sampleWeights(samples);
  const wSum = w.reduce((a, b) => a + b, 0) || 1;
  const cov = (pick: (s: TelemetrySample) => unknown) => {
    let s = 0;
    for (let i = 0; i < n; i++) if (pick(samples[i]) !== null) s += w[i];
    return round1((s / wSum) * 100);
  };
  const coverage: ChannelCoverage = {
    hrPct: cov((s) => s.hr),
    speedPct: cov((s) => s.speedMps),
    cadencePct: cov((s) => s.cadenceSpm),
    altitudePct: cov((s) => s.altitudeM),
    distancePct: cov((s) => s.distanceM),
  };

  const noGps = samples.filter((s) => s.lat == null || s.lon == null).length >= n * 0.95;
  const lastDist = [...samples].reverse().find((s) => s.distanceM !== null)?.distanceM ?? null;
  const meta: ActivitySessionMeta = {
    id: `${opts.source}:${opts.idKey}`,
    source: opts.source,
    format: raw.format as ActivityFileFormat,
    fileName: opts.fileName,
    driveFileId: opts.driveFileId,
    driveModifiedTime: opts.driveModifiedTime,
    sport,
    startTimeIso: new Date(t0).toISOString().replace(/\.\d{3}Z$/, 'Z'),
    totalElapsedSec: samples[n - 1].elapsedSec,
    totalMovingSec,
    totalDistanceM: lastDist,
    deviceHint: raw.deviceHint,
    isIndoor: noGps || sport === 'treadmill',
  };
  return { ok: true, session: { meta, samples, coverage, warnings: [...warnings] } };

  function fail(error: 'NO_RECORDS'): ActivityParseResult {
    return { ok: false, error, messageTh: ACTIVITY_ERROR_MESSAGES_TH[error] };
  }
}
