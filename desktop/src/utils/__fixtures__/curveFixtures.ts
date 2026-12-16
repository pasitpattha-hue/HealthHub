import { fitCrc } from '../../utils/activity/fitDecoder';

/**
 * Synthetic, deterministic activity fixtures (no personal data).
 * Used by Vitest and by the committed generator test that writes fixtures + expected JSON
 * for the Kotlin parity suite.
 */

export interface GenSample {
  t: number; // seconds since start
  hr: number | null;
  speed: number | null;
  cad: number | null; // steps per minute (both feet)
  alt: number | null;
  dist: number | null;
  lat: number | null;
  lon: number | null;
}

export const FIXTURE_START_UNIX = 1767247200; // 2026-01-01T06:00:00Z
export const FIT_EPOCH = 631065600;

export interface SeriesOpts {
  durationSec: number;
  speed?: (t: number) => number | null;
  hr?: (t: number) => number | null;
  cad?: (t: number) => number | null;
  alt?: (t: number, dist: number) => number | null;
  gps?: boolean;
  withDist?: boolean;
  /** time ranges [from,to) with no records (pauses) */
  gaps?: [number, number][];
}

export function series(o: SeriesOpts): GenSample[] {
  const out: GenSample[] = [];
  let dist = 0;
  const inGap = (t: number) => (o.gaps ?? []).some(([a, b]) => t >= a && t < b);
  for (let t = 0; t <= o.durationSec; t++) {
    const sp = o.speed ? o.speed(t) : 3;
    if (!inGap(t) && t > 0 && sp !== null) dist += sp;
    if (inGap(t)) continue;
    const gps = o.gps !== false;
    out.push({
      t,
      hr: o.hr ? o.hr(t) : 150,
      speed: sp,
      cad: o.cad ? o.cad(t) : 170,
      alt: o.alt ? o.alt(t, dist) : 10,
      dist: o.withDist === false ? null : dist,
      lat: gps ? 13.7 + dist * 9e-6 : null,
      lon: gps ? 100.5 + dist * 4e-6 : null,
    });
  }
  return out;
}

// ---------------- FIT writer ----------------

export interface FitBuildOpts {
  bigEndian?: boolean;
  compressed?: boolean;
  devFields?: boolean;
  sport?: number;
  subSport?: number;
  timerEvents?: { t: number; type: number }[];
  badCrc?: boolean;
  truncateFrac?: number;
}

class Buf {
  bytes: number[] = [];
  constructor(private le: boolean) {}
  u8(v: number) {
    this.bytes.push(v & 0xff);
  }
  u16(v: number) {
    if (this.le) this.bytes.push(v & 0xff, (v >> 8) & 0xff);
    else this.bytes.push((v >> 8) & 0xff, v & 0xff);
  }
  u32(v: number) {
    const x = v >>> 0;
    if (this.le) this.bytes.push(x & 0xff, (x >>> 8) & 0xff, (x >>> 16) & 0xff, (x >>> 24) & 0xff);
    else this.bytes.push((x >>> 24) & 0xff, (x >>> 16) & 0xff, (x >>> 8) & 0xff, x & 0xff);
  }
}

const U32_INVALID = 0xffffffff;
const S32_INVALID = 0x7fffffff;

export function buildFit(samples: GenSample[], o: FitBuildOpts = {}): Uint8Array {
  const le = !o.bigEndian;
  const b = new Buf(le);
  const ts = (t: number) => FIXTURE_START_UNIX + t - FIT_EPOCH;
  const def = (local: number, global: number, fields: [number, number, number][], dev: [number, number, number][] = []) => {
    b.u8(0x40 | (dev.length ? 0x20 : 0) | local);
    b.u8(0);
    b.u8(le ? 0 : 1);
    b.u16(global);
    b.u8(fields.length);
    for (const f of fields) {
      b.u8(f[0]);
      b.u8(f[1]);
      b.u8(f[2]);
    }
    if (dev.length) {
      b.u8(dev.length);
      for (const f of dev) {
        b.u8(f[0]);
        b.u8(f[1]);
        b.u8(f[2]);
      }
    }
  };
  // file_id
  def(0, 0, [
    [0, 1, 0x00],
    [1, 2, 0x84],
    [4, 4, 0x86],
  ]);
  b.u8(0);
  b.u8(0);
  b.u16(255);
  b.u32(ts(0));
  // sport
  def(0, 12, [
    [0, 1, 0x00],
    [1, 1, 0x00],
  ]);
  b.u8(0);
  b.u8(o.sport ?? 1);
  b.u8(o.subSport ?? 0);
  // record definitions
  const recFields: [number, number, number][] = [
    [253, 4, 0x86],
    [0, 4, 0x85],
    [1, 4, 0x85],
    [5, 4, 0x86],
    [3, 1, 0x02],
    [4, 1, 0x02],
    [73, 4, 0x86],
    [78, 4, 0x86],
  ];
  def(1, 20, recFields, o.devFields ? [[0, 2, 0x84]] : []);
  const compFields = recFields.slice(1);
  if (o.compressed) def(2, 20, compFields);
  // event definition
  def(3, 21, [
    [253, 4, 0x86],
    [0, 1, 0x00],
    [1, 1, 0x00],
  ]);

  const events = [...(o.timerEvents ?? [])].sort((x, y) => x.t - y.t);
  let ei = 0;
  const writeEvents = (upTo: number) => {
    while (ei < events.length && events[ei].t <= upTo) {
      b.u8(3);
      b.u32(ts(events[ei].t));
      b.u8(0);
      b.u8(events[ei].type);
      ei++;
    }
  };

  const body = (s: GenSample) => {
    b.u32(s.lat === null ? S32_INVALID : Math.round((s.lat * 2147483648) / 180));
    b.u32(s.lon === null ? S32_INVALID : Math.round((s.lon * 2147483648) / 180));
    b.u32(s.dist === null ? U32_INVALID : Math.round(s.dist * 100));
    b.u8(s.hr === null ? 0xff : s.hr);
    b.u8(s.cad === null ? 0xff : Math.round(s.cad / 2));
    b.u32(s.speed === null ? U32_INVALID : Math.round(s.speed * 1000));
    b.u32(s.alt === null ? U32_INVALID : Math.round((s.alt + 500) * 5));
  };

  let lastT = -1000;
  for (const s of samples) {
    writeEvents(s.t);
    const dt = s.t - lastT;
    if (o.compressed && dt >= 1 && dt <= 31) {
      b.u8(0x80 | (2 << 5) | (ts(s.t) & 0x1f));
      body(s);
    } else {
      b.u8(1);
      b.u32(ts(s.t));
      body(s);
      if (o.devFields) b.u16(0x1234);
    }
    lastT = s.t;
  }
  writeEvents(1e9);
  // session
  const last = samples[samples.length - 1];
  def(0, 18, [
    [2, 4, 0x86],
    [5, 1, 0x00],
    [6, 1, 0x00],
    [7, 4, 0x86],
    [8, 4, 0x86],
    [9, 4, 0x86],
  ]);
  b.u8(0);
  b.u32(ts(0));
  b.u8(o.sport ?? 1);
  b.u8(o.subSport ?? 0);
  b.u32(last.t * 1000);
  b.u32(last.t * 1000);
  b.u32(Math.round((last.dist ?? 0) * 100));

  const data = b.bytes;
  const out: number[] = [];
  out.push(14, 0x20);
  out.push(0x62, 0x08); // profile version LE
  out.push(data.length & 0xff, (data.length >> 8) & 0xff, (data.length >> 16) & 0xff, (data.length >>> 24) & 0xff);
  out.push(0x2e, 0x46, 0x49, 0x54);
  out.push(0, 0);
  out.push(...data);
  const u8 = Uint8Array.from(out);
  let crc = fitCrc(u8, 0, u8.length);
  if (o.badCrc) crc ^= 0x1;
  const full = new Uint8Array(u8.length + 2);
  full.set(u8, 0);
  full[u8.length] = crc & 0xff;
  full[u8.length + 1] = (crc >> 8) & 0xff;
  if (o.truncateFrac !== undefined) return full.slice(0, Math.floor(full.length * o.truncateFrac));
  return full;
}

// ---------------- TCX writer ----------------

export function buildTcx(samples: GenSample[], opts: { sport?: string; ns3?: boolean; tracks?: number[] } = {}): string {
  const iso = (t: number) => new Date((FIXTURE_START_UNIX + t) * 1000).toISOString();
  const trackBreaks = new Set(opts.tracks ?? []);
  const parts: string[] = [];
  parts.push('<?xml version="1.0" encoding="UTF-8"?>');
  parts.push(
    '<TrainingCenterDatabase xmlns="http://www.garmin.com/xmlschemas/TrainingCenterDatabase/v2" xmlns:ns3="http://www.garmin.com/xmlschemas/ActivityExtension/v2">',
  );
  parts.push(`<Activities><Activity Sport="${opts.sport ?? 'Running'}"><Id>${iso(0)}</Id><Lap StartTime="${iso(0)}"><Track>`);
  for (const s of samples) {
    if (trackBreaks.has(s.t)) parts.push('</Track><Track>');
    let tp = `<Trackpoint><Time>${iso(s.t)}</Time>`;
    if (s.lat !== null && s.lon !== null) {
      tp += `<Position><LatitudeDegrees>${s.lat.toFixed(6)}</LatitudeDegrees><LongitudeDegrees>${s.lon.toFixed(6)}</LongitudeDegrees></Position>`;
    }
    if (s.alt !== null) tp += `<AltitudeMeters>${s.alt.toFixed(1)}</AltitudeMeters>`;
    if (s.dist !== null) tp += `<DistanceMeters>${s.dist.toFixed(1)}</DistanceMeters>`;
    if (s.hr !== null) tp += `<HeartRateBpm><Value>${s.hr}</Value></HeartRateBpm>`;
    if (opts.ns3 && (s.speed !== null || s.cad !== null)) {
      tp += '<Extensions><ns3:TPX>';
      if (s.speed !== null) tp += `<ns3:Speed>${s.speed.toFixed(3)}</ns3:Speed>`;
      if (s.cad !== null) tp += `<ns3:RunCadence>${Math.round(s.cad / 2)}</ns3:RunCadence>`;
      tp += '</ns3:TPX></Extensions>';
    }
    tp += '</Trackpoint>';
    parts.push(tp);
  }
  parts.push('</Track></Lap></Activity></Activities></TrainingCenterDatabase>');
  return parts.join('\n');
}

// ---------------- GPX writer ----------------

export function buildGpx(samples: GenSample[], opts: { sport?: string; tracks?: number[] } = {}): string {
  const iso = (t: number) => new Date((FIXTURE_START_UNIX + t) * 1000).toISOString();
  const trackBreaks = new Set(opts.tracks ?? []);
  const parts: string[] = [];
  parts.push('<?xml version="1.0" encoding="UTF-8"?>');
  parts.push('<gpx version="1.1" creator="Health" xmlns="http://www.topografix.com/GPX/1/1">');
  parts.push(`<trk><type>${opts.sport ?? 'Outdoor run'}</type><trkseg>`);
  for (const s of samples) {
    if (trackBreaks.has(s.t)) parts.push('</trkseg><trkseg>');
    if (s.lat === null || s.lon === null) continue;
    let pt = `<trkpt lat="${s.lat.toFixed(6)}" lon="${s.lon.toFixed(6)}">`;
    if (s.alt !== null) pt += `<ele>${s.alt.toFixed(1)}</ele>`;
    pt += `<time>${iso(s.t)}</time>`;
    if (s.hr !== null || s.cad !== null) {
      pt += '<extensions><gpxtpx:TrackPointExtension xmlns:gpxtpx="http://www.garmin.com/xmlschemas/TrackPointExtension/v1">';
      if (s.hr !== null) pt += `<gpxtpx:hr>${s.hr}</gpxtpx:hr>`;
      if (s.cad !== null) pt += `<gpxtpx:cad>${Math.round(s.cad / 2)}</gpxtpx:cad>`;
      pt += '</gpxtpx:TrackPointExtension></extensions>';
    }
    pt += '</trkpt>';
    parts.push(pt);
  }
  parts.push('</trkseg></trk></gpx>');
  return parts.join('\n');
}

function buildHuaweiMultirateFit(): Uint8Array {
  const base = series({
    durationSec: 2400,
    speed: () => 2.5,
    hr: (t) => (t < 1200 ? 148 : 152),
    cad: () => 168,
    alt: (_t, dist) => 50 + Math.sin(dist / 300) * 60,
    withDist: false,
  });
  const le = false;
  const b = new Buf(le);
  const ts = (t: number) => FIXTURE_START_UNIX + t - FIT_EPOCH;
  const def = (local: number, global: number, fields: [number, number, number][]) => {
    b.u8(0x40 | local);
    b.u8(0);
    b.u8(1);
    b.u16(global);
    b.u8(fields.length);
    for (const f of fields) {
      b.u8(f[0]);
      b.u8(f[1]);
      b.u8(f[2]);
    }
  };
  def(0, 12, [[0, 1, 0x00], [1, 1, 0x00]]);
  b.u8(0); b.u8(1); b.u8(3);
  def(1, 20, [
    [253, 4, 0x86],
    [0, 4, 0x85],
    [1, 4, 0x85],
    [3, 1, 0x02],
    [2, 2, 0x84],
    [6, 2, 0x84],
    [4, 1, 0x02],
  ]);
  // 200 duplicate speed-only header records at t=0
  for (let i = 0; i < 200; i++) {
    b.u8(1);
    b.u32(ts(0));
    b.u32(S32_INVALID);
    b.u32(S32_INVALID);
    b.u8(0xff);
    b.u16(Math.round((-1 + 500) * 5));
    b.u16(1200);
    b.u8(0xff);
  }
  for (const s of base) {
    const isSlow = s.t % 5 === 0;
    b.u8(1);
    b.u32(ts(s.t));
    b.u32(Math.round(((s.lat ?? 0) * 2147483648) / 180));
    b.u32(Math.round(((s.lon ?? 0) * 2147483648) / 180));
    b.u8(isSlow && s.hr !== null ? s.hr : 0xff);
    b.u16(Math.round(((isSlow && s.alt !== null ? s.alt : -1) + 500) * 5));
    b.u16(64536); // Huawei missing-speed sentinel
    b.u8(isSlow && s.cad !== null ? Math.round(s.cad / 2) : 0xff);
  }
  const data = b.bytes;
  const out: number[] = [14, 0x20, 0x62, 0x08, data.length & 0xff, (data.length >> 8) & 0xff, (data.length >> 16) & 0xff, (data.length >>> 24) & 0xff, 0x2e, 0x46, 0x49, 0x54, 0, 0, ...data];
  const u8 = Uint8Array.from(out);
  const crc = fitCrc(u8, 0, u8.length);
  const full = new Uint8Array(u8.length + 2);
  full.set(u8, 0);
  full[u8.length] = crc & 0xff;
  full[u8.length + 1] = (crc >> 8) & 0xff;
  return full;
}

// ---------------- fixture catalogue ----------------

export interface FixtureDef {
  name: string;
  fileName: string;
  bytes: Uint8Array;
}

const enc = (s: string) => new TextEncoder().encode(s);

export function repeatSegments<T>(rep: number, pattern: T[]): T[] {
  const out: T[] = [];
  for (let i = 0; i < rep; i++) out.push(...pattern);
  return out;
}
/** Distance-driven series: speed/cadence depend on the current section. */
export function sectionSeries(
  segs: { len: number; grade: number; speed: number; cad: number }[],
  hr: (t: number) => number | null = () => 150,
): GenSample[] {
  const total = segs.reduce((a, s) => a + s.len, 0);
  const out: GenSample[] = [];
  let d = 0;
  let alt = 100;
  let t = 0;
  while (d < total) {
    let acc = 0;
    let seg = segs[segs.length - 1];
    for (const sg of segs) {
      acc += sg.len;
      if (d < acc) {
        seg = sg;
        break;
      }
    }
    if (t > 0) {
      d += seg.speed;
      alt += (seg.speed * seg.grade) / 100;
    }
    out.push({
      t,
      hr: hr(t),
      speed: seg.speed,
      cad: seg.cad,
      alt,
      dist: d,
      lat: 13.7 + d * 9e-6,
      lon: 100.5 + d * 4e-6,
    });
    t++;
  }
  return out;
}

export function buildFixtures(): FixtureDef[] {
  const out: FixtureDef[] = [];
  const add = (name: string, fileName: string, bytes: Uint8Array) => out.push({ name, fileName, bytes });
  const addFit = (name: string, s: GenSample[], o?: FitBuildOpts) => add(name, `${name}.fit`, buildFit(s, o));

  addFit('flat_steady_10k', series({ durationSec: 3333, speed: () => 3.0, hr: () => 150, cad: () => 170 }));

  addFit(
    'drift_10pct',
    series({
      durationSec: 3000,
      speed: () => 3.0,
      hr: (t) => (t < 300 ? 140 : Math.round(140 + ((t - 300) / 2700) * 15)),
      cad: () => 170,
    }),
  );

  const hillSegs = repeatSegments(5, [
    { len: 400, grade: 8, speed: 2.4, cad: 160 },
    { len: 400, grade: -8, speed: 3.6, cad: 172 },
  ]);
  addFit('hill_repeats', sectionSeries(hillSegs, (t) => 140 + (t % 200) / 10), { sport: 1, subSport: 3 });

  const overSegs = repeatSegments(3, [
    { len: 600, grade: 0, speed: 3.0, cad: 170 },
    { len: 600, grade: -5, speed: 3.6, cad: 161 },
  ]);
  addFit('overstride_downhill', sectionSeries(overSegs, () => 150));

  addFit(
    'hr_dropout',
    series({
      durationSec: 2400,
      hr: (t) => (t >= 1500 && t < 1990 ? null : 150),
    }),
  );

  addFit('gps_dropout_indoor', series({ durationSec: 1800, gps: false, withDist: false, alt: () => null }));

  addFit(
    'treadmill_no_speed',
    series({ durationSec: 1800, gps: false, withDist: false, speed: () => null, alt: () => null }),
    { sport: 1, subSport: 1 },
  );

  addFit(
    'paused_run',
    series({
      durationSec: 1800,
      gaps: [
        [600, 720],
        [1200, 1215],
      ],
    }),
    {
      timerEvents: [
        { t: 600, type: 4 },
        { t: 720, type: 0 },
        { t: 1200, type: 4 },
        { t: 1215, type: 0 },
      ],
    },
  );

  addFit('short_8min', series({ durationSec: 480 }));

  addFit(
    'peak_at_end',
    series({
      durationSec: 1500,
      hr: (t) => Math.max(120, 185 - Math.abs(t - 1470)),
    }),
  );

  addFit('cadence_one_foot', series({ durationSec: 900, cad: () => 170 }));

  const base = series({ durationSec: 900, alt: (t) => 20 + Math.sin(t / 60) * 3 });
  addFit('base_twin', base);
  addFit('compressed_ts', base, { compressed: true });
  addFit('big_endian', base, { bigEndian: true });
  addFit('dev_fields', base, { devFields: true });
  addFit('crc_bad', base, { badCrc: true });
  addFit('truncated', base, { truncateFrac: 0.6 });

  add('tcx_runcadence_ns3', 'tcx_runcadence_ns3.tcx', enc(buildTcx(series({ durationSec: 900 }), { ns3: true })));
  add('tcx_plain', 'tcx_plain.tcx', enc(buildTcx(series({ durationSec: 900 }), { ns3: true, sport: 'Running' })));

  add('huawei_multirate_trail', 'huawei_multirate_trail.fit', buildHuaweiMultirateFit());
  const indoor5s = series({
    durationSec: 900,
    gps: false,
    withDist: false,
    speed: () => null,
    cad: () => null,
    alt: () => null,
    hr: (t) => (t === 300 ? 165 : t >= 355 && t <= 365 ? 130 : t < 300 ? 120 + Math.round(t / 10) : 130),
  }).filter((s) => s.t % 5 === 0);
  addFit('healthsync_5s_indoor', indoor5s, { sport: 10, subSport: 0 });
  add(
    'gpx_trail_run',
    'gpx_trail_run.gpx',
    enc(
      buildGpx(
        series({
          durationSec: 1500,
          speed: () => 2.5,
          hr: () => null,
          cad: () => null,
          alt: (_t, dist) => 50 + Math.sin(dist / 250) * 40,
          withDist: false,
        }),
        { sport: 'Outdoor run' },
      ),
    ),
  );

  // Health Sync FIT where cumulative distance spikes by +9 km then bloats each minute (+100 m),
  // while GPS coordinates show the true ~4.1 km route.
  const corruptDist = series({
    durationSec: 1500,
    speed: () => 2.5,
    alt: (_t, dist) => 45 + Math.sin(dist / 300) * 25,
  }).map((s) => ({
    ...s,
    dist: s.dist === null ? null : s.dist + (s.t >= 2 ? 9000 + Math.floor(s.t / 60) * 100 : 0),
  }));
  addFit('healthsync_corrupt_dist', corruptDist, { sport: 1, subSport: 0 });

  add('garbage', 'garbage.bin', Uint8Array.from([1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16]));
  add('empty', 'empty.fit', new Uint8Array(0));
  add('not_xml', 'not_xml.tcx', enc('this is not xml at all'));
  add(
    'doctype_xxe',
    'doctype_xxe.tcx',
    enc('<?xml version="1.0"?><!DOCTYPE foo [<!ENTITY xxe SYSTEM "file:///etc/passwd">]><TrainingCenterDatabase>&xxe;</TrainingCenterDatabase>'),
  );
  return out;
}

