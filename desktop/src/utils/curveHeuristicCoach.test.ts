import { buildFixtures } from './__fixtures__/curveFixtures';
import { parseActivityFile } from './activity';
import { buildCurveSummary } from './curveEngine';
import { buildOfflineCurveCritique } from './curveHeuristicCoach';

const NOW = '2026-01-01T00:00:00.000Z';
async function crit(name: string) {
  const f = buildFixtures().find((x) => x.name === name)!;
  const r = await parseActivityFile(f.bytes, f.fileName);
  if (!r.ok) throw new Error(r.error);
  return { s: buildCurveSummary(r.session), c: buildOfflineCurveCritique(buildCurveSummary(r.session), NOW) };
}

describe('offline heuristic coach', () => {
  it('is deterministic and respects schema limits', async () => {
    for (const name of ['flat_steady_10k', 'hill_repeats', 'treadmill_no_speed', 'peak_at_end']) {
      const a = (await crit(name)).c;
      const b = (await crit(name)).c;
      expect(a).toEqual(b);
      expect(a.source).toBe('offline');
      for (const t of [a.headlineTh, a.pacingTh, a.terrainTh, a.fatigueTh]) {
        expect(t.length).toBeGreaterThan(5);
        expect(t.length).toBeLessThanOrEqual(600);
      }
      expect(a.recommendationsTh.length).toBeGreaterThanOrEqual(1);
      expect(a.recommendationsTh.length).toBeLessThanOrEqual(3);
    }
  });

  it('says metrics are unavailable instead of inventing numbers', async () => {
    const { c } = await crit('treadmill_no_speed');
    expect(c.terrainTh).toContain('ไม่มีข้อมูลความสูง');
    expect(c.fatigueTh).toContain('ประเมินไม่ได้');
  });

  it('adds overstride cue and mentions peak near the end', async () => {
    const o = (await crit('overstride_downhill')).c;
    expect(o.terrainTh).toContain('overstride');
    expect(o.recommendationsTh.some((x) => x.includes('ก้าวสั้น'))).toBe(true);
    const p = (await crit('peak_at_end')).c;
    expect(p.fatigueTh).toContain('ใกล้ท้าย');
  });
});
