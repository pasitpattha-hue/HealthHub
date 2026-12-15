import type { ParseWarningCode } from '../../types/health';

/** Minimal zero-dependency FIT decoder (file_id, sport, session, lap, record, event). Pure: DataView only. */

export const FIT_EPOCH_OFFSET_SEC = 631065600;

export interface FitRawRecord {
  ts: number; // FIT seconds
  lat: number | null;
  lon: number | null;
  alt: number | null;
  hr: number | null;
  cad: number | null; // rpm incl. fractional
  dist: number | null; // m
  speed: number | null; // m/s
}

export interface FitRawEvent {
  ts: number;
  event: number;
  eventType: number;
}

export interface FitDecodeResult {
  records: FitRawRecord[];
  events: FitRawEvent[];
  laps: { startTs: number | null; elapsedSec: number | null }[];
  sport: number | null;
  subSport: number | null;
  sessionStartTs: number | null;
  totalElapsedSec: number | null;
  totalTimerSec: number | null;
  totalDistanceM: number | null;
  manufacturer: number | null;
  product: number | null;
  warnings: ParseWarningCode[];
}

export class FitHeaderError extends Error {}

interface FieldDef {
  num: number;
  size: number;
  baseType: number;
}
interface MsgDef {
  global: number;
  littleEndian: boolean;
  fields: FieldDef[];
  devBytes: number;
  totalSize: number;
}

const CRC_TABLE = [
  0x0000, 0xcc01, 0xd801, 0x1400, 0xf001, 0x3c00, 0x2800, 0xe401, 0xa001, 0x6c00, 0x7800, 0xb401, 0x5000, 0x9c01, 0x8801, 0x4400,
];

export function fitCrc(bytes: Uint8Array, start: number, end: number): number {
  let crc = 0;
  for (let i = start; i < end; i++) {
    const b = bytes[i];
    let tmp = CRC_TABLE[crc & 0xf];
    crc = (crc >> 4) & 0x0fff;
    crc = crc ^ tmp ^ CRC_TABLE[b & 0xf];
    tmp = CRC_TABLE[crc & 0xf];
    crc = (crc >> 4) & 0x0fff;
    crc = crc ^ tmp ^ CRC_TABLE[(b >> 4) & 0xf];
  }
  return crc;
}

/** Base type number (low 5 bits) -> [size, kind]. Returns undefined for unknown types. */
function readNumber(dv: DataView, off: number, size: number, baseType: number, le: boolean): number | null {
  const bt = baseType & 0x1f;
  switch (bt) {
    case 0: // enum
    case 2: // uint8
    case 10: // uint8z -> invalid 0
    case 13: {
      // byte
      if (size < 1) return null;
      const v = dv.getUint8(off);
      if (bt === 10) return v === 0 ? null : v;
      return v === 0xff ? null : v;
    }
    case 1: {
      if (size < 1) return null;
      const v = dv.getInt8(off);
      return v === 0x7f ? null : v;
    }
    case 3: {
      if (size < 2) return null;
      const v = dv.getInt16(off, le);
      return v === 0x7fff ? null : v;
    }
    case 4:
    case 11: {
      if (size < 2) return null;
      const v = dv.getUint16(off, le);
      if (bt === 11) return v === 0 ? null : v;
      return v === 0xffff ? null : v;
    }
    case 5: {
      if (size < 4) return null;
      const v = dv.getInt32(off, le);
      return v === 0x7fffffff ? null : v;
    }
    case 6:
    case 12: {
      if (size < 4) return null;
      const v = dv.getUint32(off, le);
      if (bt === 12) return v === 0 ? null : v;
      return v === 0xffffffff ? null : v;
    }
    default:
      return null;
  }
}

const SEMI = 180 / 2147483648;

export function decodeFit(bytes: Uint8Array): FitDecodeResult {
  const warnings: ParseWarningCode[] = [];
  const out: FitDecodeResult = {
    records: [],
    events: [],
    laps: [],
    sport: null,
    subSport: null,
    sessionStartTs: null,
    totalElapsedSec: null,
    totalTimerSec: null,
    totalDistanceM: null,
    manufacturer: null,
    product: null,
    warnings,
  };
  if (bytes.length < 12) throw new FitHeaderError('short');
  const dv = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  const headerSize = bytes[0];
  if (headerSize !== 12 && headerSize !== 14) throw new FitHeaderError('header size');
  if (bytes[8] !== 0x2e || bytes[9] !== 0x46 || bytes[10] !== 0x49 || bytes[11] !== 0x54) throw new FitHeaderError('sig');
  const dataSize = dv.getUint32(4, true);
  let dataEnd = headerSize + dataSize;
  let crcOk = true;
  if (dataEnd + 2 > bytes.length) {
    warnings.push('TRUNCATED');
    dataEnd = bytes.length;
    crcOk = false;
  } else {
    const fileCrc = dv.getUint16(dataEnd, true);
    if (fileCrc !== 0 && fitCrc(bytes, 0, dataEnd) !== fileCrc) crcOk = false;
    if (bytes.length > dataEnd + 2) warnings.push('CHAINED_FIT_IGNORED');
  }
  if (!crcOk && !warnings.includes('TRUNCATED')) warnings.push('CRC_MISMATCH');

  const defs: (MsgDef | undefined)[] = Array.from({ length: 16 }, () => undefined);
  let pos = headerSize;
  let lastTs = 0;

  while (pos < dataEnd) {
    const hdr = bytes[pos++];
    let localType: number;
    let isDef = false;
    let hasDev = false;
    let compressed = false;
    let timeOffset = 0;
    if (hdr & 0x80) {
      compressed = true;
      localType = (hdr >> 5) & 0x03;
      timeOffset = hdr & 0x1f;
    } else {
      isDef = (hdr & 0x40) !== 0;
      hasDev = (hdr & 0x20) !== 0;
      localType = hdr & 0x0f;
    }

    if (isDef) {
      if (pos + 5 > dataEnd) {
        warnings.push('TRUNCATED');
        break;
      }
      pos += 1; // reserved
      const arch = bytes[pos++];
      const le = arch === 0;
      const global = dv.getUint16(pos, le);
      pos += 2;
      const count = bytes[pos++];
      if (pos + count * 3 > dataEnd) {
        warnings.push('TRUNCATED');
        break;
      }
      const fields: FieldDef[] = [];
      let total = 0;
      for (let i = 0; i < count; i++) {
        fields.push({ num: bytes[pos], size: bytes[pos + 1], baseType: bytes[pos + 2] });
        total += bytes[pos + 1];
        pos += 3;
      }
      let devBytes = 0;
      if (hasDev) {
        if (pos >= dataEnd) {
          warnings.push('TRUNCATED');
          break;
        }
        const dc = bytes[pos++];
        if (pos + dc * 3 > dataEnd) {
          warnings.push('TRUNCATED');
          break;
        }
        for (let i = 0; i < dc; i++) {
          devBytes += bytes[pos + 1];
          pos += 3;
        }
      }
      defs[localType] = { global, littleEndian: le, fields, devBytes, totalSize: total + devBytes };
      continue;
    }

    const def = defs[localType];
    if (!def) {
      warnings.push('TRUNCATED');
      break;
    }
    if (pos + def.totalSize > dataEnd) {
      warnings.push('TRUNCATED');
      break;
    }

    if (compressed) {
      lastTs = lastTs + ((timeOffset - (lastTs & 0x1f)) & 0x1f);
    }

    const g = def.global;
    const interesting = g === 0 || g === 12 || g === 18 || g === 19 || g === 20 || g === 21;
    if (interesting) {
      const f = new Map<number, number>();
      let off = pos;
      for (const fd of def.fields) {
        if (fd.size > 0 && (fd.baseType & 0x1f) <= 13) {
          const v = readNumber(dv, off, fd.size, fd.baseType, def.littleEndian);
          if (v !== null) f.set(fd.num, v);
        }
        off += fd.size;
      }
      const ts = f.get(253);
      if (ts !== undefined) lastTs = ts;
      const curTs = compressed ? lastTs : ts ?? null;
      switch (g) {
        case 0:
          out.manufacturer = f.get(1) ?? null;
          out.product = f.get(2) ?? null;
          break;
        case 12:
          if (out.sport === null) {
            out.sport = f.get(0) ?? null;
            out.subSport = f.get(1) ?? null;
          }
          break;
        case 18:
          if (out.sessionStartTs === null) {
            out.sessionStartTs = f.get(2) ?? null;
            if (f.has(5)) out.sport = f.get(5) ?? out.sport;
            if (f.has(6)) out.subSport = f.get(6) ?? out.subSport;
            out.totalElapsedSec = f.has(7) ? f.get(7)! / 1000 : null;
            out.totalTimerSec = f.has(8) ? f.get(8)! / 1000 : null;
            out.totalDistanceM = f.has(9) ? f.get(9)! / 100 : null;
          }
          break;
        case 19:
          out.laps.push({ startTs: f.get(2) ?? null, elapsedSec: f.has(7) ? f.get(7)! / 1000 : null });
          break;
        case 21:
          if (curTs !== null && f.get(0) === 0 && f.has(1)) {
            out.events.push({ ts: curTs, event: 0, eventType: f.get(1)! });
          }
          break;
        case 20: {
          if (curTs === null) break;
          const enhAlt = f.get(78);
          const alt = enhAlt !== undefined ? enhAlt / 5 - 500 : f.has(2) ? f.get(2)! / 5 - 500 : null;
          const enhSpd = f.get(73);
          const legSpd = f.get(6);
          // Huawei writes 64536 (0xFC18, signed -1000) in uint16 field 6 as a missing-speed sentinel.
          const speed = enhSpd !== undefined ? enhSpd / 1000 : legSpd !== undefined && legSpd < 64536 ? legSpd / 1000 : null;
          const cadRaw = f.get(4);
          const cad = cadRaw !== undefined ? cadRaw + (f.has(53) ? f.get(53)! / 128 : 0) : null;
          out.records.push({
            ts: curTs,
            lat: f.has(0) ? f.get(0)! * SEMI : null,
            lon: f.has(1) ? f.get(1)! * SEMI : null,
            alt,
            hr: f.get(3) ?? null,
            cad,
            dist: f.has(5) ? f.get(5)! / 100 : null,
            speed,
          });
          break;
        }
      }
    }
    pos += def.totalSize;
  }
  return out;
}
