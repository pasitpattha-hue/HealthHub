import type { ActivityParseResult, ActivitySource, ParseErrorCode } from '../../types/health';
import { decodeFit, FitHeaderError, FIT_EPOCH_OFFSET_SEC } from './fitDecoder';
import { ACTIVITY_ERROR_MESSAGES_TH, fitSportLabel, normalizeSession } from './normalizeSession';
import { parseGpx } from './gpxParser';
import { parseTcx, XmlInvalidError } from './tcxParser';
import type { RawActivity, RawPoint } from './tcxParser';

export { ACTIVITY_ERROR_MESSAGES_TH } from './normalizeSession';

export const MAX_ACTIVITY_BYTES = 50 * 1024 * 1024;

export interface ParseActivityOptions {
  source?: ActivitySource;
  driveFileId?: string;
  driveModifiedTime?: string;
  /** override the stable id key (otherwise Drive id or sha256-16 of the bytes) */
  idKey?: string;
}

function err(code: ParseErrorCode): ActivityParseResult {
  return { ok: false, error: code, messageTh: ACTIVITY_ERROR_MESSAGES_TH[code] };
}

async function gunzip(bytes: Uint8Array): Promise<Uint8Array> {
  if (typeof DecompressionStream === 'undefined') throw new Error('no DecompressionStream');
  const source = new ReadableStream<Uint8Array>({
    start(controller) {
      controller.enqueue(bytes);
      controller.close();
    },
  });
  const stream = source.pipeThrough(new DecompressionStream('gzip') as unknown as ReadableWritablePair<Uint8Array, Uint8Array>);
  const reader = stream.getReader();
  const chunks: Uint8Array[] = [];
  let total = 0;
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    total += value.length;
    if (total > MAX_ACTIVITY_BYTES) {
      await reader.cancel();
      throw new RangeError('too large');
    }
    chunks.push(value);
  }
  const out = new Uint8Array(total);
  let off = 0;
  for (const c of chunks) {
    out.set(c, off);
    off += c.length;
  }
  return out;
}

export async function sha256Hex16(bytes: Uint8Array): Promise<string> {
  try {
    const digest = await crypto.subtle.digest('SHA-256', bytes as BufferSource);
    return Array.from(new Uint8Array(digest))
      .slice(0, 8)
      .map((b) => b.toString(16).padStart(2, '0'))
      .join('');
  } catch {
    let h = 2166136261;
    for (let i = 0; i < bytes.length; i++) {
      h ^= bytes[i];
      h = Math.imul(h, 16777619);
    }
    return (h >>> 0).toString(16).padStart(8, '0') + bytes.length.toString(16).padStart(8, '0');
  }
}

function isFit(b: Uint8Array): boolean {
  return b.length >= 12 && (b[0] === 12 || b[0] === 14) && b[8] === 0x2e && b[9] === 0x46 && b[10] === 0x49 && b[11] === 0x54;
}

function fitToRaw(bytes: Uint8Array): RawActivity {
  const r = decodeFit(bytes);
  const tsCount = new Map<number, number>();
  for (const rec of r.records) tsCount.set(rec.ts, (tsCount.get(rec.ts) ?? 0) + 1);
  const hasGps = r.records.some((rec) => rec.lat !== null && rec.lon !== null);
  const filtered = hasGps
    ? r.records.filter(
        (rec) =>
          !((tsCount.get(rec.ts) ?? 0) > 2 &&
            rec.lat === null &&
            rec.lon === null &&
            rec.hr === null &&
            rec.cad === null &&
            rec.dist === null),
      )
    : r.records;

  // Strip Huawei -1.0 m missing-altitude sentinel when mixed with genuine elevated readings.
  const negOne = filtered.filter((rec) => rec.alt !== null && Math.abs(rec.alt + 1) < 1e-6).length;
  const above10 = filtered.filter((rec) => rec.alt !== null && rec.alt > 10).length;
  const stripNegOneAlt = filtered.length > 0 && negOne >= filtered.length * 0.2 && above10 >= filtered.length * 0.1;

  const points: RawPoint[] = filtered.map((rec) => ({
    tMs: (rec.ts + FIT_EPOCH_OFFSET_SEC) * 1000,
    lat: rec.lat,
    lon: rec.lon,
    alt: stripNegOneAlt && rec.alt !== null && Math.abs(rec.alt + 1) < 1e-6 ? null : rec.alt,
    hr: rec.hr,
    cadRpm: rec.cad,
    distM: rec.dist,
    speed: rec.speed,
  }));
  const timerGaps: { stopMs: number; startMs: number }[] = [];
  const evs = [...r.events].sort((a, b) => a.ts - b.ts);
  let stop: number | null = null;
  for (const e of evs) {
    if (e.eventType === 4 || e.eventType === 1 || e.eventType === 9) {
      if (stop === null) stop = e.ts;
    } else if (e.eventType === 0 && stop !== null) {
      if (e.ts > stop) timerGaps.push({ stopMs: (stop + FIT_EPOCH_OFFSET_SEC) * 1000, startMs: (e.ts + FIT_EPOCH_OFFSET_SEC) * 1000 });
      stop = null;
    }
  }
  const deviceHint = r.manufacturer !== null ? `fit:${r.manufacturer}${r.product !== null ? '/' + r.product : ''}` : undefined;
  return {
    format: 'fit',
    sportLabel: fitSportLabel(r.sport, r.subSport),
    points,
    trackStarts: [],
    timerGaps,
    deviceHint,
    warnings: r.warnings,
  };
}

/** Never throws. Maps every failure to a ParseErrorCode with a Thai message. */
export async function parseActivityFile(
  input: Uint8Array,
  fileName: string,
  opts: ParseActivityOptions = {},
): Promise<ActivityParseResult> {
  try {
    if (!input || input.length === 0) return err('EMPTY_FILE');
    if (input.length > MAX_ACTIVITY_BYTES) return err('TOO_LARGE');
    let bytes = input;
    if (bytes.length >= 2 && bytes[0] === 0x1f && bytes[1] === 0x8b) {
      try {
        bytes = await gunzip(bytes);
      } catch (e) {
        return err(e instanceof RangeError ? 'TOO_LARGE' : 'GZIP_FAILED');
      }
      if (bytes.length === 0) return err('EMPTY_FILE');
    }
    const source: ActivitySource = opts.source ?? (opts.driveFileId ? 'drive' : 'local');
    const idKey = opts.idKey ?? opts.driveFileId ?? (await sha256Hex16(bytes));
    const normOpts = {
      fileName,
      source,
      idKey,
      driveFileId: opts.driveFileId,
      driveModifiedTime: opts.driveModifiedTime,
    };
    if (isFit(bytes)) {
      try {
        return normalizeSession(fitToRaw(bytes), normOpts);
      } catch (e) {
        if (e instanceof FitHeaderError) return err('CORRUPT_HEADER');
        return err('NO_RECORDS');
      }
    }
    const head = new TextDecoder('utf-8').decode(bytes.subarray(0, 600)).replace(/^\uFEFF/, '');
    if (head.includes('<TrainingCenterDatabase')) {
      try {
        const text = new TextDecoder('utf-8').decode(bytes);
        return normalizeSession(parseTcx(text), normOpts);
      } catch (e) {
        if (e instanceof XmlInvalidError) return err('XML_INVALID');
        return err('NO_RECORDS');
      }
    }
    if (head.includes('<gpx')) {
      try {
        const text = new TextDecoder('utf-8').decode(bytes);
        return normalizeSession(parseGpx(text), normOpts);
      } catch (e) {
        if (e instanceof XmlInvalidError) return err('XML_INVALID');
        return err('NO_RECORDS');
      }
    }
    if (/\.tcx(\.gz)?$/i.test(fileName) || /\.gpx(\.gz)?$/i.test(fileName)) return err('XML_INVALID');
    if (/\.fit(\.gz)?$/i.test(fileName)) return err('CORRUPT_HEADER');
    return err('UNSUPPORTED_FORMAT');
  } catch {
    return err('NO_RECORDS');
  }
}
