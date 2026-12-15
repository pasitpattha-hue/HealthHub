import type {
  ChartPoint,
  CurveSplit,
  CurveSummary,
  MetricStatus,
  NormalizedSession,
  TelemetrySample,
  TerrainBucket,
} from '../types/health';
import { sampleWeights } from './activity/normalizeSession';

/** All tunables in one place. Mirrored 1:1 by CurveFeatureEngine.kt (parity gate). */
export const CURVE_CONSTANTS = {
  PAUSE_GAP_SEC: 10,
  MAX_WEIGHT_SEC: 5,
  MIN_SPEED_MPS: 0.5,
  ALT_MEDIAN_WINDOW: 5,
  GRADE_HALF_WINDOW_M: 25,
  GRADE_MIN_RUN_M: 10,
  GRADE_CLAMP_PCT: 45,
  ELEV_HYSTERESIS_M: 3,
  UPHILL_PCT: 3,
  DOWNHILL_PCT: -3,
  KM_SPLIT_MIN_TOTAL_M: 2000,
  KM_SPLIT_MIN_DIST_COVERAGE: 80,
  PARTIAL_SPLIT_MIN_M: 200,
  MAX_SPLITS: 60,
  DRIFT_WARMUP_MAX_SEC: 600,
  DRIFT_WARMUP_FRAC: 0.1,
  DRIFT_MIN_SEC: 1200,
  MIN_COVERAGE_PCT: 60,
  DRIFT_TERRAIN_CONFOUND_M: 50,
  CADENCE_MIN_SESSION_SEC: 600,
  CADENCE_MIN_SPEED_MPS: 1.0,
  OVERSTRIDE_MIN_DOWNHILL_SEC: 120,
  OVERSTRIDE_CAD_DROP_PCT: 3,
  OVERSTRIDE_STRIDE_GAIN_PCT: 10,
  PEAK_SMOOTH_SEC: 5,
  RECOVERY_SEC: 60,
  RECOVERY_WINDOW_HALF_SEC: 5,
  TERRAIN_MIN_BUCKET_SEC: 30,
  SPLIT_POSITIVE_PCT: 3,
  LATE_FADE_PCT: 8,
  PEAK_NEAR_END_SEC: 120,
  CHART_MAX_POINTS_DESKTOP: 600,
  CHART_MAX_POINTS_ANDROID: 300,
} as const;

const K = CURVE_CONSTANTS;

/** Sign-aware rounding (half away from zero) so TS and Kotlin agree. */
export function sr(v: number): number {
  return Math.sign(v) * Math.round(Math.abs(v));
}
const r0 = (v: number) => sr(v);
const r1 = (v: number) => sr(v * 10) / 10;
const r2 = (v: number) => sr(v * 100) / 100;

interface Prepared {
  s: TelemetrySample[];
  n: number;
  w: number[];
  altS: (number | null)[];
  grade: (number | null)[];
  totalMoving: number;
}

const prepCache = new WeakMap<NormalizedSession, Prepared>();

function medianOf(a: number[]): number {
  const s = [...a].sort((x, y) => x - y);
  const m = s.length >> 1;
  return s.length % 2 ? s[m] : (s[m - 1] + s[m]) / 2;
}

function prepare(session: NormalizedSession): Prepared {
  const hit = prepCache.get(session);
  if (hit) return hit;
  const s = session.samples;
  const n = s.length;
  const w = sampleWeights(s);
  const altS: (number | null)[] = Array.from({ length: n }, () => null);
  const half = K.ALT_MEDIAN_WINDOW >> 1;
  for (let i = 0; i < n; i++) {
    const vals: number[] = [];
    for (let j = Math.max(0, i - half); j <= Math.min(n - 1, i + half); j++) {
      if (s[j].segment !== s[i].segment) continue;
      const a = s[j].altitudeM;
      if (a !== null) vals.push(a);
    }
    altS[i] = vals.length >= 3 ? medianOf(vals) : null;
  }
  const grade: (number | null)[] = Array.from({ length: n }, () => null);
  for (let i = 0; i < n; i++) {
    const di = s[i].distanceM;
    if (di === null) continue;
    let j = -1;
    for (let a = i; a >= 0; a--) {
      if (s[a].segment !== s[i].segment) break;
      const da = s[a].distanceM;
      if (da !== null && di - da >= K.GRADE_HALF_WINDOW_M) {
        j = a;
        break;
      }
    }
    let k = -1;
    for (let b = i; b < n; b++) {
      if (s[b].segment !== s[i].segment) break;
      const db = s[b].distanceM;
      if (db !== null && db - di >= K.GRADE_HALF_WINDOW_M) {
        k = b;
        break;
      }
    }
    if (j < 0 || k < 0) continue;
    const dj = s[j].distanceM as number;
    const dk = s[k].distanceM as number;
    const aj = altS[j];
    const ak = altS[k];
    if (aj === null || ak === null || dk - dj < K.GRADE_MIN_RUN_M) continue;
    let g = ((ak - aj) / (dk - dj)) * 100;
    g = Math.max(-K.GRADE_CLAMP_PCT, Math.min(K.GRADE_CLAMP_PCT, g));
    grade[i] = g;
  }
  const p: Prepared = { s, n, w, altS, grade, totalMoving: n ? s[n - 1].movingSec : 0 };
  prepCache.set(session, p);
  return p;
}

/** time-weighted mean of f over indices where f is non-null and pred holds. */
function wmean(p: Prepared, idx: number[], f: (i: number) => number | null): number | null {
  let sw = 0;
  let sv = 0;
  for (const i of idx) {
    const v = f(i);
    if (v === null) continue;
    sw += p.w[i];
    sv += p.w[i] * v;
  }
  return sw > 0 ? sv / sw : null;
}

function covOf(p: Prepared, idx: number[], f: (i: number) => boolean): number {
  let all = 0;
  let ok = 0;
  for (const i of idx) {
    all += p.w[i];
    if (f(i)) ok += p.w[i];
  }
  return all > 0 ? (ok / all) * 100 : 0;
}

function hysteresis(p: Prepared, idx: number[]): { gain: number; loss: number } {
  let gain = 0;
  let loss = 0;
  let anchor: number | null = null;
  let seg = -1;
  for (const i of idx) {
    if (p.s[i].segment !== seg) {
      seg = p.s[i].segment;
      anchor = null;
    }
    const a = p.altS[i];
    if (a === null) continue;
    if (anchor === null) {
      anchor = a;
      continue;
    }
    const d = a - anchor;
    if (d >= K.ELEV_HYSTERESIS_M) {
      gain += d;
      anchor = a;
    } else if (d <= -K.ELEV_HYSTERESIS_M) {
      loss += -d;
      anchor = a;
    }
  }
  return { gain, loss };
}

function range(a: number, b: number): number[] {
  const r: number[] = [];
  for (let i = a; i < b; i++) r.push(i);
  return r;
}

// ---------------- splits ----------------

function movingAtDistance(p: Prepared, x: number): number {
  let prev = -1;
  for (let i = 0; i < p.n; i++) {
    const d = p.s[i].distanceM;
    if (d === null) continue;
    if (d >= x) {
      if (prev < 0) return p.s[i].movingSec;
      const dp = p.s[prev].distanceM as number;
      if (d === dp) return p.s[i].movingSec;
      const f = (x - dp) / (d - dp);
      return p.s[prev].movingSec + f * (p.s[i].movingSec - p.s[prev].movingSec);
    }
    prev = i;
  }
  return p.totalMoving;
}

function splitStats(p: Prepared, idx: number[], i: number, kind: 'km' | 'quarter', partial: boolean, distM: number | null, durSec: number): CurveSplit {
  const hrCov = covOf(p, idx, (k) => p.s[k].hr !== null);
  const cadCov = covOf(p, idx, (k) => p.s[k].cadenceSpm !== null);
  const hr = hrCov >= K.MIN_COVERAGE_PCT ? wmean(p, idx, (k) => p.s[k].hr) : null;
  const cad = cadCov >= K.MIN_COVERAGE_PCT ? wmean(p, idx, (k) => p.s[k].cadenceSpm) : null;
  const g = wmean(p, idx, (k) => p.grade[k]);
  const h = hysteresis(p, idx);
  const pace = distM !== null && distM >= 50 && durSec > 0 ? durSec / 60 / (distM / 1000) : null;
  return {
    i,
    kind,
    partial,
    distM: distM === null ? null : r0(distM),
    durSec: r0(durSec),
    pace: pace === null ? null : r2(pace),
    hr: hr === null ? null : r0(hr),
    cad: cad === null ? null : r0(cad),
    gainM: r0(h.gain),
    lossM: r0(h.loss),
    gradePct: g === null ? null : r1(g),
  };
}

interface SplitResult {
  splits: CurveSplit[];
  flags: string[];
  paceFirstHalf: number | null;
  paceSecondHalf: number | null;
}

function buildSplits(session: NormalizedSession, p: Prepared): SplitResult {
  const cov = session.coverage;
  const total = session.meta.totalDistanceM;
  const kmMode =
    total !== null &&
    total >= K.KM_SPLIT_MIN_TOTAL_M &&
    cov.distancePct >= K.KM_SPLIT_MIN_DIST_COVERAGE &&
    !(session.meta.isIndoor && cov.speedPct < K.MIN_COVERAGE_PCT);
  const flags: string[] = [];
  const splits: CurveSplit[] = [];
  let first: number | null = null;
  let second: number | null = null;

  if (kmMode && total !== null) {
    const steps = [1, 2, 5, 10, 25, 50, 100];
    let N = 1;
    for (const st of steps) {
      N = st;
      if (Math.ceil(total / 1000 / st) <= K.MAX_SPLITS) break;
    }
    const len = 1000 * N;
    const full = Math.floor(total / len);
    const rem = total - full * len;
    const hasPartial = rem >= K.PARTIAL_SPLIT_MIN_M || full === 0;
    const count = full + (hasPartial ? 1 : 0);
    const buckets: number[][] = Array.from({ length: count }, () => []);
    let cur = 0;
    for (let i = 0; i < p.n; i++) {
      const d = p.s[i].distanceM;
      if (d !== null) cur = Math.min(Math.floor(d / len), count - 1);
      buckets[cur].push(i);
    }
    for (let k = 0; k < count; k++) {
      const startD = k * len;
      const isLast = k === count - 1;
      const endD = isLast ? total : (k + 1) * len;
      const t0 = movingAtDistance(p, startD);
      const t1 = isLast ? p.totalMoving : movingAtDistance(p, endD);
      const partial = hasPartial && isLast && rem < len && full > 0;
      splits.push(splitStats(p, buckets[k], k + 1, 'km', partial, endD - startD, t1 - t0));
    }
    // halves by distance
    const th = movingAtDistance(p, total / 2);
    const h1 = th / 60 / (total / 2 / 1000);
    const h2 = (p.totalMoving - th) / 60 / (total / 2 / 1000);
    first = h1;
    second = h2;
  } else {
    const T = p.totalMoving;
    const buckets: number[][] = [[], [], [], []];
    for (let i = 0; i < p.n; i++) {
      const q = Math.min(3, Math.floor((p.s[i].movingSec / (T || 1)) * 4));
      buckets[q].push(i);
    }
    const distOk = cov.distancePct >= K.MIN_COVERAGE_PCT;
    for (let q = 0; q < 4; q++) {
      let distM: number | null = null;
      if (distOk) {
        const ds = buckets[q].map((i) => p.s[i].distanceM).filter((v): v is number => v !== null);
        if (ds.length >= 2) distM = ds[ds.length - 1] - ds[0];
        else if (ds.length === 1) distM = 0;
      }
      splits.push(splitStats(p, buckets[q], q + 1, 'quarter', false, distM, T / 4));
    }
    const half1 = [...buckets[0], ...buckets[1]];
    const half2 = [...buckets[2], ...buckets[3]];
    const sp1 = covOf(p, half1, (i) => p.s[i].speedMps !== null) >= K.MIN_COVERAGE_PCT ? wmean(p, half1, (i) => p.s[i].speedMps) : null;
    const sp2 = covOf(p, half2, (i) => p.s[i].speedMps !== null) >= K.MIN_COVERAGE_PCT ? wmean(p, half2, (i) => p.s[i].speedMps) : null;
    if (sp1 && sp2 && sp1 >= K.MIN_SPEED_MPS && sp2 >= K.MIN_SPEED_MPS) {
      first = 1000 / sp1 / 60;
      second = 1000 / sp2 / 60;
    }
  }

  if (first !== null && second !== null && first > 0) {
    const ratio = (second - first) / first;
    if (ratio > K.SPLIT_POSITIVE_PCT / 100) flags.push('positive_split');
    else if (ratio < -K.SPLIT_POSITIVE_PCT / 100) flags.push('negative_split');
  }
  const paces = splits.filter((x) => !x.partial && x.pace !== null).map((x) => x.pace as number);
  const lastFull = [...splits].reverse().find((x) => !x.partial && x.pace !== null);
  if (paces.length >= 4 && lastFull && lastFull.pace !== null) {
    const med = medianOf(paces);
    if (lastFull.pace > med * (1 + K.LATE_FADE_PCT / 100)) flags.push('late_fade');
  }
  return { splits, flags, paceFirstHalf: first, paceSecondHalf: second };
}

// ---------------- builders ----------------

function netElev(p: Prepared, idx: number[]): number | null {
  let firstV: number | null = null;
  let lastV: number | null = null;
  for (const i of idx) {
    const a = p.altS[i];
    if (a === null) continue;
    if (firstV === null) firstV = a;
    lastV = a;
  }
  return firstV === null || lastV === null ? null : lastV - firstV;
}

function buildDrift(session: NormalizedSession, p: Prepared): CurveSummary['cardiacDrift'] {
  const T = p.totalMoving;
  const warm = Math.min(K.DRIFT_WARMUP_MAX_SEC, K.DRIFT_WARMUP_FRAC * T);
  const winDur = T - warm;
  const empty = (status: MetricStatus): CurveSummary['cardiacDrift'] => ({ pct: null, status, ef1: null, ef2: null, terrainConfounded: false });
  if (winDur < K.DRIFT_MIN_SEC) return empty('too_short');
  const mid = warm + winDur / 2;
  const h1: number[] = [];
  const h2: number[] = [];
  for (let i = 0; i < p.n; i++) {
    const m = p.s[i].movingSec;
    if (m <= warm) continue;
    (m <= mid ? h1 : h2).push(i);
  }
  const isPair = (i: number) => p.s[i].hr !== null && p.s[i].speedMps !== null && (p.s[i].speedMps as number) >= K.MIN_SPEED_MPS;
  const ef: number[] = [];
  for (const half of [h1, h2]) {
    const c = covOf(p, half, isPair);
    if (c < K.MIN_COVERAGE_PCT) {
      const hrC = covOf(p, half, (i) => p.s[i].hr !== null);
      return empty(hrC < K.MIN_COVERAGE_PCT ? 'insufficient_hr' : 'insufficient_speed');
    }
    let num = 0;
    let den = 0;
    for (const i of half) {
      if (!isPair(i)) continue;
      num += p.w[i] * (p.s[i].speedMps as number);
      den += p.w[i] * (p.s[i].hr as number);
    }
    ef.push(den > 0 ? num / den : 0);
  }
  const [e1, e2] = ef;
  if (!(e1 > 0) || !Number.isFinite(e1)) return empty('zero_baseline');
  const pct = ((e1 - e2) / e1) * 100;
  let confounded = false;
  if (session.coverage.altitudePct >= K.MIN_COVERAGE_PCT) {
    const n1 = netElev(p, h1);
    const n2 = netElev(p, h2);
    confounded = n1 !== null && n2 !== null && Math.abs(n2 - n1) > K.DRIFT_TERRAIN_CONFOUND_M;
  }
  return { pct: r1(pct), status: 'ok', ef1: r2(e1 * 1000), ef2: r2(e2 * 1000), terrainConfounded: confounded };
}

type Bucket = 'up' | 'flat' | 'down';
function bucketOf(g: number): Bucket {
  return g > K.UPHILL_PCT ? 'up' : g < K.DOWNHILL_PCT ? 'down' : 'flat';
}

function buildTerrain(session: NormalizedSession, p: Prepared): { out: CurveSummary['terrain']; idx: Record<Bucket, number[]> } {
  const idx: Record<Bucket, number[]> = { up: [], flat: [], down: [] };
  const none = (status: MetricStatus) => ({ out: { status, up: null, flat: null, down: null }, idx });
  if (session.coverage.altitudePct < K.MIN_COVERAGE_PCT) return none('no_altitude');
  if (session.coverage.distancePct < K.MIN_COVERAGE_PCT) return none('no_distance');
  let gradedSec = 0;
  for (let i = 0; i < p.n; i++) {
    const g = p.grade[i];
    if (g === null) continue;
    idx[bucketOf(g)].push(i);
    gradedSec += p.w[i];
  }
  const mk = (b: Bucket): TerrainBucket | null => {
    const ids = idx[b];
    let sec = 0;
    let dist = 0;
    for (const i of ids) {
      sec += p.w[i];
      const sp = p.s[i].speedMps;
      if (sp !== null) dist += sp * p.w[i];
    }
    if (sec < K.TERRAIN_MIN_BUCKET_SEC) return null;
    const hr = wmean(p, ids, (i) => p.s[i].hr);
    const cad = wmean(p, ids, (i) => p.s[i].cadenceSpm);
    const gr = wmean(p, ids, (i) => p.grade[i]);
    return {
      sec: r0(sec),
      pctTime: r1((sec / (gradedSec || 1)) * 100),
      distM: r0(dist),
      pace: dist > 0 ? r2(sec / 60 / (dist / 1000)) : null,
      hr: hr === null ? null : r0(hr),
      cad: cad === null ? null : r0(cad),
      gradePct: gr === null ? null : r1(gr),
    };
  };
  return { out: { status: 'ok', up: mk('up'), flat: mk('flat'), down: mk('down') }, idx };
}

function buildCadence(
  p: Prepared,
  terrain: { out: CurveSummary['terrain']; idx: Record<Bucket, number[]> },
  speedAvail: boolean,
): CurveSummary['cadenceDecay'] {
  const T = p.totalMoving;
  const elig = (i: number) => {
    const c = p.s[i].cadenceSpm;
    const sp = p.s[i].speedMps;
    if (c === null || c <= 0) return false;
    // When the speed channel is absent (e.g. treadmill without speed) eligibility needs cadence only.
    return !speedAvail || (sp !== null && sp >= K.CADENCE_MIN_SPEED_MPS);
  };
  const ov = (status: MetricStatus): CurveSummary['cadenceDecay']['overstride'] => ({
    status,
    flag: false,
    downCad: null,
    flatCad: null,
    downStrideM: null,
    flatStrideM: null,
  });
  if (T < K.CADENCE_MIN_SESSION_SEC) {
    return { pct: null, status: 'too_short', first20: null, last20: null, overstride: ov('too_short') };
  }
  const w1: number[] = [];
  const w2: number[] = [];
  for (let i = 0; i < p.n; i++) {
    const m = p.s[i].movingSec;
    if (m < 0.2 * T) w1.push(i);
    if (m > 0.8 * T) w2.push(i);
  }
  let pct: number | null = null;
  let status: MetricStatus = 'ok';
  let f20: number | null = null;
  let l20: number | null = null;
  if (covOf(p, w1, elig) < K.MIN_COVERAGE_PCT || covOf(p, w2, elig) < K.MIN_COVERAGE_PCT) {
    status = 'insufficient_cadence';
  } else {
    const a = wmean(p, w1, (i) => (elig(i) ? p.s[i].cadenceSpm : null)) as number;
    const b = wmean(p, w2, (i) => (elig(i) ? p.s[i].cadenceSpm : null)) as number;
    pct = r1(((a - b) / a) * 100);
    f20 = r0(a);
    l20 = r0(b);
  }

  // overstride
  let overstride: CurveSummary['cadenceDecay']['overstride'];
  if (terrain.out.status !== 'ok') {
    overstride = ov(terrain.out.status);
  } else {
    const dIdx = terrain.idx.down.filter(elig);
    const fIdx = terrain.idx.flat.filter(elig);
    const secOf = (ids: number[]) => ids.reduce((s, i) => s + p.w[i], 0);
    if (secOf(dIdx) < K.OVERSTRIDE_MIN_DOWNHILL_SEC || secOf(fIdx) < K.OVERSTRIDE_MIN_DOWNHILL_SEC) {
      overstride = ov('insufficient_cadence');
    } else {
      const cad = (ids: number[]) => wmean(p, ids, (i) => p.s[i].cadenceSpm) as number;
      const stride = (ids: number[]) => wmean(p, ids, (i) => (p.s[i].speedMps as number) / ((p.s[i].cadenceSpm as number) / 60)) as number;
      const dc = cad(dIdx);
      const fc = cad(fIdx);
      const ds = stride(dIdx);
      const fs = stride(fIdx);
      const flag = dc < fc * (1 - K.OVERSTRIDE_CAD_DROP_PCT / 100) && ds > fs * (1 + K.OVERSTRIDE_STRIDE_GAIN_PCT / 100);
      overstride = { status: 'ok', flag, downCad: r0(dc), flatCad: r0(fc), downStrideM: r2(ds), flatStrideM: r2(fs) };
    }
  }
  return { pct, status, first20: f20, last20: l20, overstride };
}

function buildRecovery(session: NormalizedSession, p: Prepared): CurveSummary['hrRecovery60s'] {
  const empty = (status: MetricStatus, post = 0): CurveSummary['hrRecovery60s'] => ({
    dropBpm: null,
    status,
    peakHr: null,
    peakAtSec: null,
    hrAt60: null,
    postPeakSec: post,
  });
  if (session.coverage.hrPct < K.MIN_COVERAGE_PCT) return empty('insufficient_hr');
  const idx = peakIndex(p);
  if (idx === null) return empty('insufficient_hr');
  const { i: pi, value } = idx;
  const peakSample = p.s[pi];
  let segEnd = pi;
  while (segEnd + 1 < p.n && p.s[segEnd + 1].segment === peakSample.segment) segEnd++;
  const last = p.s[p.n - 1];
  let post = last.movingSec - peakSample.movingSec;
  const segEndMoving = p.s[segEnd].movingSec - peakSample.movingSec;
  if (segEndMoving < K.RECOVERY_SEC && segEnd < p.n - 1) {
    post = last.elapsedSec - peakSample.elapsedSec;
  }
  const base = {
    peakHr: r0(value),
    peakAtSec: r0(peakSample.movingSec),
    postPeakSec: r0(post),
  };
  if (post < K.RECOVERY_SEC) return { dropBpm: null, status: 'insufficient_post_peak', hrAt60: null, ...base };
  const target = peakSample.elapsedSec + K.RECOVERY_SEC;
  let vals: number[] = [];
  for (let i = pi; i < p.n; i++) {
    const e = p.s[i].elapsedSec;
    if (e > target + K.RECOVERY_WINDOW_HALF_SEC) break;
    if (Math.abs(e - target) <= K.RECOVERY_WINDOW_HALF_SEC && p.s[i].hr !== null) vals.push(p.s[i].hr as number);
  }
  if (!vals.length && p.n > 1 && p.totalMoving / p.n > 2.5) {
    for (let i = pi; i < p.n; i++) {
      const e = p.s[i].elapsedSec;
      if (e > target + 10) break;
      if (Math.abs(e - target) <= 10 && p.s[i].hr !== null) vals.push(p.s[i].hr as number);
    }
  }
  if (!vals.length) return { dropBpm: null, status: 'insufficient_post_peak', hrAt60: null, ...base };
  const at60 = vals.reduce((a, b) => a + b, 0) / vals.length;
  return { dropBpm: r0(value - at60), status: 'ok', hrAt60: r0(at60), ...base };
}

/** 5 s centred time-based rolling mean of hr (with coarse-rate neighbour fallback); returns earliest max. */
function peakIndex(p: Prepared): { i: number; value: number } | null {
  let best: { i: number; value: number } | null = null;
  const half = (K.PEAK_SMOOTH_SEC / 2) * 1000;
  let lo = 0;
  let hi = 0;
  for (let i = 0; i < p.n; i++) {
    const t = p.s[i].timestamp;
    while (lo < p.n && p.s[lo].timestamp < t - half) lo++;
    if (hi < i) hi = i;
    while (hi + 1 < p.n && p.s[hi + 1].timestamp <= t + half) hi++;
    let sum = 0;
    let c = 0;
    if (hi - lo + 1 >= 3) {
      for (let j = lo; j <= hi; j++) {
        const h = p.s[j].hr;
        if (h !== null) {
          sum += h;
          c++;
        }
      }
      if (c < 3) continue;
    } else {
      for (let j = Math.max(0, i - 1); j <= Math.min(p.n - 1, i + 1); j++) {
        if (p.s[j].segment !== p.s[i].segment) continue;
        if (Math.abs(p.s[j].timestamp - t) > 15000) continue;
        const h = p.s[j].hr;
        if (h !== null) {
          sum += h;
          c++;
        }
      }
      if (c < 2) continue;
    }
    const v = sum / c;
    if (best === null || v > best.value) best = { i, value: v };
  }
  return best;
}

export function buildCurveSummary(session: NormalizedSession): CurveSummary {
  const p = prepare(session);
  const m = session.meta;
  const cov = session.coverage;
  const all = range(0, p.n);
  const splitRes = buildSplits(session, p);
  const drift = buildDrift(session, p);
  const terrain = buildTerrain(session, p);
  const cadence = buildCadence(p, terrain, cov.speedPct >= K.MIN_COVERAGE_PCT);
  const recovery = buildRecovery(session, p);

  const dist = m.totalDistanceM;
  const rawAvgPace = dist !== null && dist >= 50 && p.totalMoving > 0 ? p.totalMoving / 60 / (dist / 1000) : null;
  const avgPace = rawAvgPace !== null && rawAvgPace <= 30 ? rawAvgPace : null;
  const avgHr = wmean(p, all, (i) => p.s[i].hr);
  const avgCad = wmean(p, all, (i) => p.s[i].cadenceSpm);
  let maxHr: number | null = null;
  for (const x of p.s) if (x.hr !== null && (maxHr === null || x.hr > maxHr)) maxHr = x.hr;
  let gain: number | null = null;
  let loss: number | null = null;
  if (cov.altitudePct >= K.MIN_COVERAGE_PCT) {
    const h = hysteresis(p, all);
    gain = r0(h.gain);
    loss = r0(h.loss);
  }

  const flags: string[] = [...splitRes.flags];
  if (cov.hrPct < K.MIN_COVERAGE_PCT || drift.status === 'insufficient_hr') flags.push('hr_dropout');
  if (cov.cadencePct < K.MIN_COVERAGE_PCT || cadence.status === 'insufficient_cadence') flags.push('cadence_dropout');
  if (!m.isIndoor && cov.distancePct < K.MIN_COVERAGE_PCT) flags.push('gps_dropout');
  if (cov.altitudePct < K.MIN_COVERAGE_PCT) flags.push('no_altitude');
  if (m.isIndoor) flags.push('indoor');
  if (p.n && p.s[p.n - 1].segment > 0) flags.push('paused');
  if (drift.terrainConfounded) flags.push('terrain_confounded_drift');
  if (cadence.overstride.flag) flags.push('overstride_downhill');
  if (recovery.peakHr !== null && recovery.postPeakSec < K.PEAK_NEAR_END_SEC) flags.push('peak_near_end');

  return {
    schema: 'hh.curve.v1',
    session: {
      sport: m.sport,
      indoor: m.isIndoor,
      startIso: m.startTimeIso,
      movingSec: r0(p.totalMoving),
      elapsedSec: r0(m.totalElapsedSec),
      distM: dist === null ? null : r0(dist),
      avgPace: avgPace === null ? null : r2(avgPace),
      avgHr: avgHr === null ? null : r0(avgHr),
      maxHr,
      avgCad: avgCad === null ? null : r0(avgCad),
      gainM: gain,
      lossM: loss,
      coverage: { ...cov },
    },
    splits: splitRes.splits,
    cardiacDrift: drift,
    terrain: terrain.out,
    cadenceDecay: cadence,
    hrRecovery60s: recovery,
    flags,
  };
}

export function serializeCurveSummary(s: CurveSummary): string {
  return JSON.stringify(s);
}

export function downsampleForChart(session: NormalizedSession, maxPoints: number): ChartPoint[] {
  const p = prepare(session);
  if (!p.n) return [];
  const T = p.totalMoving;
  const bucketSec = Math.max(1, Math.ceil(T / Math.max(1, maxPoints)));
  const peak = session.coverage.hrPct >= K.MIN_COVERAGE_PCT ? peakIndex(p) : null;
  const groups = new Map<number, number[]>();
  for (let i = 0; i < p.n; i++) {
    const b = Math.floor(p.s[i].movingSec / bucketSec);
    const g = groups.get(b);
    if (g) g.push(i);
    else groups.set(b, [i]);
  }
  const keys = [...groups.keys()].sort((a, b) => a - b);
  const out: ChartPoint[] = [];
  let prevSeg = p.s[0].segment;
  for (const key of keys) {
    const ids = groups.get(key) as number[];
    const t = r0(key * bucketSec + bucketSec / 2);
    const seg0 = p.s[ids[0]].segment;
    const spans = ids.some((i) => p.s[i].segment !== seg0);
    if (seg0 !== prevSeg && out.length) {
      out.push({ t: r0(key * bucketSec), dKm: null, hr: null, pace: null, cad: null, alt: null, grade: null });
    }
    prevSeg = p.s[ids[ids.length - 1]].segment;
    if (spans) {
      out.push({ t, dKm: null, hr: null, pace: null, cad: null, alt: null, grade: null });
      continue;
    }
    const hr = wmean(p, ids, (i) => p.s[i].hr);
    const cad = wmean(p, ids, (i) => p.s[i].cadenceSpm);
    const alt = wmean(p, ids, (i) => p.s[i].altitudeM);
    const sp = wmean(p, ids, (i) => p.s[i].speedMps);
    const gr = wmean(p, ids, (i) => p.grade[i]);
    let d: number | null = null;
    for (const i of ids) if (p.s[i].distanceM !== null) d = p.s[i].distanceM;
    const hasPeak = peak !== null && ids.includes(peak.i);
    out.push({
      t,
      dKm: d === null ? null : r2(d / 1000),
      hr: hasPeak && peak ? r0(peak.value) : hr === null ? null : r0(hr),
      pace: sp !== null && sp >= K.MIN_SPEED_MPS && 1000 / sp / 60 <= 30 ? r2(1000 / sp / 60) : null,
      cad: cad === null ? null : r0(cad),
      alt: alt === null ? null : r1(alt),
      grade: gr === null ? null : r1(gr),
    });
  }
  return out;
}
