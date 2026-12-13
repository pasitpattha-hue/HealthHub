import type { ParseWarningCode } from '../../types/health';

export interface RawPoint {
  tMs: number;
  lat: number | null;
  lon: number | null;
  alt: number | null;
  hr: number | null;
  cadRpm: number | null;
  distM: number | null;
  speed: number | null;
}

export interface RawActivity {
  format: 'fit' | 'tcx';
  /** raw sport label: fit sport/sub_sport mapped by caller; for TCX the Activity@Sport attribute */
  sportLabel: string;
  points: RawPoint[];
  /** indices into points that begin a new track (forces a pause segment) */
  trackStarts: number[];
  /** FIT timer stop -> next start windows, epoch ms */
  timerGaps: { stopMs: number; startMs: number }[];
  deviceHint?: string;
  warnings: ParseWarningCode[];
}

export class XmlInvalidError extends Error {}

function textOf(el: Element | null | undefined): string | null {
  const t = el?.textContent?.trim();
  return t ? t : null;
}

function numOf(el: Element | null | undefined): number | null {
  const t = textOf(el);
  if (t === null) return null;
  const n = Number(t);
  return Number.isFinite(n) ? n : null;
}

function child(el: Element, local: string): Element | null {
  for (const c of Array.from(el.children)) {
    if (c.localName === local) return c;
  }
  return null;
}

function descendant(el: Element, local: string): Element | null {
  const list = el.getElementsByTagNameNS('*', local);
  return list.length ? list[0] : null;
}

export function parseTcx(text: string): RawActivity {
  const clean = text.charCodeAt(0) === 0xfeff ? text.slice(1) : text;
  if (/<!DOCTYPE/i.test(clean)) throw new XmlInvalidError('doctype');
  const doc = new DOMParser().parseFromString(clean, 'application/xml');
  if (doc.getElementsByTagName('parsererror').length > 0 || !doc.documentElement) throw new XmlInvalidError('parsererror');

  const points: RawPoint[] = [];
  const trackStarts: number[] = [];
  const activity = doc.getElementsByTagNameNS('*', 'Activity')[0] ?? null;
  const sportLabel = activity?.getAttribute('Sport') ?? 'Other';

  const tracks = Array.from(doc.getElementsByTagNameNS('*', 'Track'));
  let first = true;
  for (const track of tracks) {
    const startIdx = points.length;
    for (const tp of Array.from(track.children)) {
      if (tp.localName !== 'Trackpoint') continue;
      const timeStr = textOf(child(tp, 'Time'));
      if (!timeStr) continue;
      const tMs = Date.parse(timeStr);
      if (!Number.isFinite(tMs)) continue;
      const pos = child(tp, 'Position');
      const hrEl = child(tp, 'HeartRateBpm');
      const hr = hrEl ? numOf(child(hrEl, 'Value')) : null;
      let cad = numOf(child(tp, 'Cadence'));
      const tpx = descendant(tp, 'TPX');
      let speed: number | null = null;
      if (tpx) {
        speed = numOf(child(tpx, 'Speed'));
        const rc = numOf(child(tpx, 'RunCadence'));
        if (rc !== null) cad = rc;
      }
      points.push({
        tMs,
        lat: pos ? numOf(child(pos, 'LatitudeDegrees')) : null,
        lon: pos ? numOf(child(pos, 'LongitudeDegrees')) : null,
        alt: numOf(child(tp, 'AltitudeMeters')),
        hr,
        cadRpm: cad,
        distM: numOf(child(tp, 'DistanceMeters')),
        speed,
      });
    }
    if (points.length > startIdx) {
      if (!first) trackStarts.push(startIdx);
      first = false;
    }
  }
  return { format: 'tcx', sportLabel, points, trackStarts, timerGaps: [], warnings: [] };
}
