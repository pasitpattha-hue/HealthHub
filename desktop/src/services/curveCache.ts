import type { ChartPoint, CurveCritique, CurveSummary } from '../types/health';

export const CURVE_CACHE_KEY = 'healthhub_curve_cache_v1';
export const CURVE_CACHE_MAX_ENTRIES = 20;
export const CURVE_CACHE_MAX_BYTES = 1.5 * 1024 * 1024;

export interface CurveCacheEntry {
  key: string;
  summary: CurveSummary;
  chart: ChartPoint[] | null;
  critique: CurveCritique | null;
  savedAt: number;
}

interface CacheFile {
  v: 1;
  entries: CurveCacheEntry[];
}

export function driveCacheKey(fileId: string, modifiedTime: string): string {
  return `drive:${fileId}:${modifiedTime}`;
}
export function localCacheKey(hash16: string): string {
  return `local:${hash16}`;
}

function load(): CacheFile {
  try {
    const raw = localStorage.getItem(CURVE_CACHE_KEY);
    if (!raw) return { v: 1, entries: [] };
    const parsed = JSON.parse(raw) as CacheFile;
    if (parsed?.v !== 1 || !Array.isArray(parsed.entries)) return { v: 1, entries: [] };
    return parsed;
  } catch {
    return { v: 1, entries: [] };
  }
}

function enforceLimits(file: CacheFile): CacheFile {
  let entries = [...file.entries].sort((a, b) => b.savedAt - a.savedAt).slice(0, CURVE_CACHE_MAX_ENTRIES);
  const size = (e: CurveCacheEntry[]) => JSON.stringify({ v: 1, entries: e }).length;
  if (size(entries) > CURVE_CACHE_MAX_BYTES) {
    entries = entries.map((e) => ({ ...e, chart: null }));
  }
  while (entries.length > 1 && size(entries) > CURVE_CACHE_MAX_BYTES) entries.pop();
  return { v: 1, entries };
}

function save(file: CacheFile): void {
  try {
    localStorage.setItem(CURVE_CACHE_KEY, JSON.stringify(enforceLimits(file)));
  } catch {
    // QuotaExceededError or storage disabled: clear and carry on. The cache must never break the app.
    try {
      localStorage.removeItem(CURVE_CACHE_KEY);
    } catch {
      /* ignore */
    }
  }
}

export function getCurveCacheEntry(key: string): CurveCacheEntry | null {
  const hit = load().entries.find((e) => e.key === key);
  if (!hit || hit.summary?.schema !== 'hh.curve.v1') return null;
  return hit;
}

export function hasCurveCacheEntry(key: string): boolean {
  return getCurveCacheEntry(key) !== null;
}

export function putCurveCacheEntry(entry: Omit<CurveCacheEntry, 'savedAt'>, now: number = Date.now()): void {
  const file = load();
  file.entries = file.entries.filter((e) => e.key !== entry.key);
  file.entries.push({ ...entry, savedAt: now });
  save(file);
}

export function setCurveCacheCritique(key: string, critique: CurveCritique | null, now: number = Date.now()): void {
  const file = load();
  const e = file.entries.find((x) => x.key === key);
  if (!e) return;
  e.critique = critique;
  e.savedAt = now;
  save(file);
}

export function listCurveCacheEntries(): CurveCacheEntry[] {
  return load().entries.sort((a, b) => b.savedAt - a.savedAt);
}

export function clearCurveCache(): void {
  try {
    localStorage.removeItem(CURVE_CACHE_KEY);
  } catch {
    /* ignore */
  }
}
