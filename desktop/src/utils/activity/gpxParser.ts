import { mapSportLabel } from './normalizeSession';
import {
  parseXmlDocStrict,
  xmlChild,
  xmlDescendant,
  xmlNumOf,
  xmlTextOf,
} from './tcxParser';
import type { RawActivity, RawPoint } from './tcxParser';

function numericGpxSport(code: string): string | null {
  switch (code) {
    case '9':
      return 'Running';
    case '1':
    case '17':
      return 'Cycling';
    case '4':
      return 'Hiking';
    case '10':
    case '11':
      return 'Walking';
    case '16':
      return 'Indoor Run';
    default:
      return null;
  }
}

function resolveGpxSportLabel(typeLabel: string | null, nameLabel: string | null): string {
  const t = (typeLabel ?? '').trim();
  const nm = (nameLabel ?? '').trim();
  const isDigits = /^\d+$/.test(t);
  if (t && !isDigits && mapSportLabel(t) !== 'other') return t;
  if (nm && mapSportLabel(nm) !== 'other') return nm;
  if (isDigits) {
    const mapped = numericGpxSport(t);
    if (mapped !== null) return mapped;
  }
  return t || nm || 'Running';
}

function attrNum(el: Element, name: string): number | null {
  const raw = el.getAttribute(name)?.trim();
  if (!raw) return null;
  const n = Number(raw);
  return Number.isFinite(n) ? n : null;
}

function extNum(ext: Element | null, names: string[]): number | null {
  if (!ext) return null;
  for (const name of names) {
    const v = xmlNumOf(xmlDescendant(ext, name));
    if (v !== null) return v;
  }
  return null;
}

/** Parses GPX 1.0/1.1 XML into RawActivity (namespace-agnostic, XXE-hardened). */
export function parseGpx(text: string): RawActivity {
  const doc = parseXmlDocStrict(text);
  const points: RawPoint[] = [];
  const trackStarts: number[] = [];

  const trk = doc.getElementsByTagNameNS('*', 'trk')[0] ?? null;
  const typeText = trk ? xmlTextOf(xmlChild(trk, 'type')) : null;
  const nameText = trk ? xmlTextOf(xmlChild(trk, 'name')) : null;
  const sportLabel = resolveGpxSportLabel(typeText, nameText);

  const segs = Array.from(doc.getElementsByTagNameNS('*', 'trkseg'));
  let first = true;
  for (const seg of segs) {
    const startIdx = points.length;
    for (const pt of Array.from(seg.children)) {
      if (pt.localName !== 'trkpt') continue;
      const timeStr = xmlTextOf(xmlChild(pt, 'time'));
      if (!timeStr) continue;
      const tMs = Date.parse(timeStr);
      if (!Number.isFinite(tMs)) continue;
      const ext = xmlChild(pt, 'extensions');
      points.push({
        tMs,
        lat: attrNum(pt, 'lat'),
        lon: attrNum(pt, 'lon'),
        alt: xmlNumOf(xmlChild(pt, 'ele')),
        hr: extNum(ext, ['hr', 'heartrate']),
        cadRpm: extNum(ext, ['cad', 'cadence']),
        distM: extNum(ext, ['distance']),
        speed: extNum(ext, ['speed']),
      });
    }
    if (points.length > startIdx) {
      if (!first) trackStarts.push(startIdx);
      first = false;
    }
  }
  return { format: 'gpx', sportLabel, points, trackStarts, timerGaps: [], warnings: [] };
}
