import { buildFixtures } from './__fixtures__/curveFixtures';
import { parseActivityFile } from './activity';
import { buildCurveSummary, CURVE_CONSTANTS, downsampleForChart, serializeCurveSummary, sr } from './curveEngine';
import type { CurveSummary, NormalizedSession } from '../types/health';

const fixtures = new Map(buildFixtures().map((f) => [f.name, f]));
async function summary(name: string): Promise<{ s: CurveSummary; session: NormalizedSession }> {
  const f = fixtures.get(name)!;
  const r = await parseActivityFile(f.bytes, f.fileName);
  if (!r.ok) throw new Error(`${name}: ${r.error}`);
  return { s: buildCurveSummary(r.session), session: r.session };
}

describe('curve engine', () => {
  it('rounds half away from zero (parity with Kotlin)', () => {
    expect(sr(-2.5)).toBe(-3);
    expect(sr(2.5)).toBe(3);
    expect(sr(-0.4)).toBe(-0);
  });

  it('flat steady run: km splits, zero drift/decay, all flat terrain', async () => {
    const { s } = await summary('flat_steady_10k');
    expect(s.schema).toBe('hh.curve.v1');
    expect(s.splits).toHaveLength(10);
    expect(s.splits.every((x) => x.kind === 'km')).toBe(true);
    expect(s.splits[0].pace).toBeCloseTo(5.56, 2);
    expect(s.splits[9].partial).toBe(true);
    expect(s.cardiacDrift.pct).toBe(0);
    expect(s.cadenceDecay.pct).toBe(0);
    expect(s.terrain.up).toBeNull();
    expect(s.terrain.down).toBeNull();
    expect(s.terrain.flat?.pctTime).toBe(100);
    expect(s.flags).toEqual([]);
  });

  it('cardiac drift follows the EF formula for a linear HR ramp', async () => {
    const { s } = await summary('drift_10pct');
    expect(s.cardiacDrift.status).toBe('ok');
    // speed constant 3 m/s; EF = speed/HR per half. Expected ~5% (HR ramps 140->155 after warm-up).
    expect(s.cardiacDrift.pct as number).toBeGreaterThan(4.5);
    expect(s.cardiacDrift.pct as number).toBeLessThan(5.5);
    expect(s.cardiacDrift.ef1 as number).toBeGreaterThan(s.cardiacDrift.ef2 as number);
    expect(s.cardiacDrift.terrainConfounded).toBe(false);
  });

  it('hill repeats populate up/down buckets and gain approximates loss', async () => {
    const { s } = await summary('hill_repeats');
    expect(s.terrain.status).toBe('ok');
    expect(s.terrain.up?.gradePct as number).toBeGreaterThan(6);
    expect(s.terrain.down?.gradePct as number).toBeLessThan(-6);
    expect(s.terrain.up?.pace as number).toBeGreaterThan(s.terrain.down?.pace as number);
    expect(s.session.gainM as number).toBeGreaterThan(135);
    expect(s.session.gainM as number).toBeLessThan(165);
    expect(Math.abs((s.session.gainM as number) - (s.session.lossM as number))).toBeLessThan(10);
  });

  it('flags downhill overstride (cadence down, stride up)', async () => {
    const { s } = await summary('overstride_downhill');
    expect(s.cadenceDecay.overstride.status).toBe('ok');
    expect(s.cadenceDecay.overstride.flag).toBe(true);
    expect(s.flags).toContain('overstride_downhill');
    expect(s.cadenceDecay.overstride.downStrideM as number).toBeGreaterThan(s.cadenceDecay.overstride.flatStrideM as number);
  });

  it('HR dropout degrades only the affected metrics', async () => {
    const { s } = await summary('hr_dropout');
    expect(s.cardiacDrift.status).toBe('insufficient_hr');
    expect(s.flags).toContain('hr_dropout');
    expect(s.splits.length).toBeGreaterThan(0);
    expect(s.terrain.status).toBe('ok');
  });

  it('indoor / no-GPS run: indoor flag, no altitude, derived distance splits', async () => {
    const { s } = await summary('gps_dropout_indoor');
    expect(s.session.indoor).toBe(true);
    expect(s.terrain.status).toBe('no_altitude');
    expect(s.session.gainM).toBeNull();
    expect(s.flags).toEqual(expect.arrayContaining(['indoor', 'no_altitude']));
  });

  it('treadmill without speed: drift insufficient_speed and quarter splits without distance', async () => {
    const { s } = await summary('treadmill_no_speed');
    expect(s.cardiacDrift.status).toBe('insufficient_speed');
    expect(s.splits).toHaveLength(4);
    expect(s.splits.every((x) => x.kind === 'quarter' && x.distM === null && x.pace === null)).toBe(true);
    expect(s.cadenceDecay.status).toBe('ok');
  });

  it('paused run: moving time excludes pauses, chart has null breaks', async () => {
    const { s, session } = await summary('paused_run');
    expect(s.session.movingSec).toBeLessThan(s.session.elapsedSec - 130);
    expect(s.flags).toContain('paused');
    const pts = downsampleForChart(session, 300);
    expect(pts.some((p) => p.hr === null && p.pace === null)).toBe(true);
  });

  it('8-minute session: drift and cadence decay are too_short, quarters used for splits only when distance short', async () => {
    const { s } = await summary('short_8min');
    expect(s.cardiacDrift.status).toBe('too_short');
    expect(s.cadenceDecay.status).toBe('too_short');
    expect(s.splits.every((x) => x.kind === 'quarter')).toBe(true);
  });

  it('peak 30 s before the end: recovery is insufficient_post_peak with postPeakSec 30', async () => {
    const { s } = await summary('peak_at_end');
    expect(s.hrRecovery60s.status).toBe('insufficient_post_peak');
    expect(s.hrRecovery60s.postPeakSec).toBe(30);
    expect(s.hrRecovery60s.peakHr).toBe(184);
    expect(s.flags).toContain('peak_near_end');
  });

  it('hill session reports a 60 s HR recovery drop when HR falls after the peak', async () => {
    const { s } = await summary('hill_repeats');
    expect(s.hrRecovery60s.status).toBe('ok');
    expect(s.hrRecovery60s.dropBpm).not.toBeNull();
  });

  it('is deterministic and compact', async () => {
    const a = serializeCurveSummary((await summary('hill_repeats')).s);
    const b = serializeCurveSummary((await summary('hill_repeats')).s);
    expect(a).toBe(b);
    expect(a.length).toBeLessThan(6 * 1024);
    expect(Object.keys(JSON.parse(a))).toEqual(['schema', 'session', 'splits', 'cardiacDrift', 'terrain', 'cadenceDecay', 'hrRecovery60s', 'flags']);
  });

  it('downsamples to at most the requested points and keeps the HR peak', async () => {
    const { s, session } = await summary('hill_repeats');
    const pts = downsampleForChart(session, 100);
    expect(pts.length).toBeLessThanOrEqual(110);
    expect(Math.max(...pts.map((p) => p.hr ?? 0))).toBe(s.hrRecovery60s.peakHr);
    expect(CURVE_CONSTANTS.CHART_MAX_POINTS_DESKTOP).toBe(600);
  });
});
