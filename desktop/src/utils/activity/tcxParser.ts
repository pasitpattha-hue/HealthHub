import type { ActivityFileFormat, ParseWarningCode } from '../../types/health';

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
  format: ActivityFileFormat;
  /** raw sport label: fit sport/sub_sport mapped by caller; for TCX/GPX/Strava the sport attribute */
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

export function xmlTextOf(el: Element | null | undefined): string | null {
  const t = el?.textContent?.trim();
  return t ? t : null;
}

export function xmlNumOf(el: Element | null | undefined): number | null {
  const t = xmlTextOf(el);
  if (t === null) return null;
  const n = Number(t);
  return Number.isFinite(n) ? n : null;
}

export function xmlChild(el: Element, local: string): Element | null {
  for (const c of Array.from(el.children)) {
    if (c.localName === local) return c;
  }
  return null;
}

export function xmlDescendant(el: Element, local: string): Element | null {
  const list = el.getElementsByTagNameNS('*', local);
  return list.length ? list[0] : null;
}

export function parseXmlDocStrict(text: string): Document {
  const clean = text.charCodeAt(0) === 0xfeff ? text.slice(1) : text;
  if (/<!DOCTYPE/i.test(clean)) throw new XmlInvalidError('doctype');
  const doc = new DOMParser().parseFromString(clean, 'application/xml');
  if (doc.getElementsByTagName('parsererror').length > 0 || !doc.documentElement) throw new XmlInvalidError('parsererror');
  return doc;
}

export function parseTcx(text: string): RawActivity {
  const doc = parseXmlDocStrict(text);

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
      const timeStr = xmlTextOf(xmlChild(tp, 'Time'));
      if (!timeStr) continue;
      const tMs = Date.parse(timeStr);
      if (!Number.isFinite(tMs)) continue;
      const pos = xmlChild(tp, 'Position');
      const hrEl = xmlChild(tp, 'HeartRateBpm');
      const hr = hrEl ? xmlNumOf(xmlChild(hrEl, 'Value')) : null;
      let cad = xmlNumOf(xmlChild(tp, 'Cadence'));
      const tpx = xmlDescendant(tp, 'TPX');
      let speed: number | null = null;
      if (tpx) {
        speed = xmlNumOf(xmlChild(tpx, 'Speed'));
        const rc = xmlNumOf(xmlChild(tpx, 'RunCadence'));
        if (rc !== null) cad = rc;
      }
      points.push({
        tMs,
        lat: pos ? xmlNumOf(xmlChild(pos, 'LatitudeDegrees')) : null,
        lon: pos ? xmlNumOf(xmlChild(pos, 'LongitudeDegrees')) : null,
        alt: xmlNumOf(xmlChild(tp, 'AltitudeMeters')),
        hr,
        cadRpm: cad,
        distM: xmlNumOf(xmlChild(tp, 'DistanceMeters')),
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
