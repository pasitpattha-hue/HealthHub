import { installMemoryStorage } from '../utils/__fixtures__/memoryStorage';
import type { CurveCritique, CurveSummary } from '../types/health';
import { CURVE_CACHE_KEY, CURVE_CACHE_MAX_ENTRIES, driveCacheKey, getCurveCacheEntry, listCurveCacheEntries, putCurveCacheEntry, setCurveCacheCritique } from './curveCache';

const summary = (n: number) => ({ schema: 'hh.curve.v1', n }) as unknown as CurveSummary;

describe('curveCache', () => {
  beforeEach(() => {
    installMemoryStorage();
  });

  it('stores and reads entries, and updates critique', () => {
    const key = driveCacheKey('f1', 'm1');
    putCurveCacheEntry({ key, summary: summary(1), chart: [], critique: null }, 1);
    expect(getCurveCacheEntry(key)?.critique).toBeNull();
    const c = { source: 'offline' } as CurveCritique;
    setCurveCacheCritique(key, c, 2);
    expect(getCurveCacheEntry(key)?.critique).toEqual(c);
  });

  it('keeps at most 20 entries (LRU by savedAt)', () => {
    for (let i = 0; i < 25; i++) putCurveCacheEntry({ key: `k${i}`, summary: summary(i), chart: null, critique: null }, i);
    const keys = listCurveCacheEntries().map((e) => e.key);
    expect(keys).toHaveLength(CURVE_CACHE_MAX_ENTRIES);
    expect(keys).toContain('k24');
    expect(keys).not.toContain('k0');
  });

  it('survives corrupt storage and quota errors', () => {
    localStorage.setItem(CURVE_CACHE_KEY, '{broken');
    expect(listCurveCacheEntries()).toEqual([]);
    const spy = vi.spyOn(localStorage, 'setItem').mockImplementation(() => {
      throw new DOMException('full', 'QuotaExceededError');
    });
    expect(() => putCurveCacheEntry({ key: 'a', summary: summary(1), chart: null, critique: null })).not.toThrow();
    spy.mockRestore();
  });

  it('drops chart points first when the serialized cache is too large', () => {
    const big = Array.from({ length: 20000 }, (_, i) => ({ t: i, dKm: 1, hr: 1, pace: 1, cad: 1, alt: 1, grade: 1 }));
    for (let i = 0; i < 4; i++) putCurveCacheEntry({ key: `b${i}`, summary: summary(i), chart: big, critique: null }, i);
    const entries = listCurveCacheEntries();
    expect(entries.length).toBeGreaterThan(0);
    expect(entries.every((e) => e.chart === null)).toBe(true);
  });
});
