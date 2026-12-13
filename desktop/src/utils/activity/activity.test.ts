import { gzipSync } from 'node:zlib';
import { buildFit, buildFixtures, buildTcx, series } from '../__fixtures__/curveFixtures';
import { decodeFit, FitHeaderError } from './fitDecoder';
import { MAX_ACTIVITY_BYTES, parseActivityFile } from './index';
import { buildCurveSummary, serializeCurveSummary } from '../curveEngine';

const fx = new Map(buildFixtures().map((f) => [f.name, f]));
const parse = async (name: string) => {
  const f = fx.get(name)!;
  return parseActivityFile(f.bytes, f.fileName);
};

describe('FIT decoder', () => {
  it('decodes records, sport and session from a synthetic file', () => {
    const r = decodeFit(fx.get('base_twin')!.bytes);
    expect(r.records.length).toBe(901);
    expect(r.sport).toBe(1);
    expect(r.warnings).toEqual([]);
    expect(r.records[10].hr).toBe(150);
    expect(r.records[10].speed).toBeCloseTo(3, 3);
  });

  it('rejects bad headers', () => {
    expect(() => decodeFit(new Uint8Array(4))).toThrow(FitHeaderError);
    expect(() => decodeFit(Uint8Array.from([14, 0x20, 0, 0, 0, 0, 0, 0, 1, 2, 3, 4, 0, 0]))).toThrow(FitHeaderError);
  });

  it('big-endian, compressed-timestamp and developer-field files equal the LE twin', async () => {
    const base = await parse('base_twin');
    expect(base.ok).toBe(true);
    for (const name of ['big_endian', 'compressed_ts', 'dev_fields']) {
      const r = await parse(name);
      expect(r.ok, name).toBe(true);
      if (r.ok && base.ok) {
        expect(r.session.samples.length, name).toBe(base.session.samples.length);
        expect(r.session.samples.map((s) => [s.timestamp, s.hr, s.speedMps, s.cadenceSpm, s.distanceM])).toEqual(
          base.session.samples.map((s) => [s.timestamp, s.hr, s.speedMps, s.cadenceSpm, s.distanceM]),
        );
        expect(r.session.warnings).not.toContain('TRUNCATED');
      }
    }
  });

  it('flags CRC mismatch without rejecting, and truncation with partial samples', async () => {
    const bad = await parse('crc_bad');
    expect(bad.ok && bad.session.warnings).toContain('CRC_MISMATCH');
    const cut = await parse('truncated');
    expect(cut.ok).toBe(true);
    if (cut.ok) {
      expect(cut.session.warnings).toContain('TRUNCATED');
      expect(cut.session.samples.length).toBeGreaterThan(300);
      expect(cut.session.samples.length).toBeLessThan(900);
    }
  });
});

describe('parseActivityFile', () => {
  it('maps invalid inputs to error codes without throwing', async () => {
    const expectErr = async (bytes: Uint8Array, name: string, code: string) => {
      const r = await parseActivityFile(bytes, name);
      expect(r.ok).toBe(false);
      if (!r.ok) {
        expect(r.error).toBe(code);
        expect(r.messageTh.length).toBeGreaterThan(3);
      }
    };
    await expectErr(fx.get('empty')!.bytes, 'empty.fit', 'EMPTY_FILE');
    await expectErr(fx.get('garbage')!.bytes, 'garbage.bin', 'UNSUPPORTED_FORMAT');
    await expectErr(fx.get('not_xml')!.bytes, 'not_xml.tcx', 'XML_INVALID');
    await expectErr(fx.get('doctype_xxe')!.bytes, 'doctype_xxe.tcx', 'XML_INVALID');
    await expectErr(new Uint8Array(MAX_ACTIVITY_BYTES + 1), 'huge.fit', 'TOO_LARGE');
    await expectErr(Uint8Array.from([0x1f, 0x8b, 1, 2, 3]), 'bad.tcx.gz', 'GZIP_FAILED');
    // valid FIT header but no records
    const noRec = buildFit(series({ durationSec: 5 }));
    await expectErr(noRec, 'tiny.fit', 'NO_RECORDS');
  });

  it('reads Garmin ns3 TPX speed and run cadence from TCX (one-foot cadence doubled)', async () => {
    const r = await parse('tcx_runcadence_ns3');
    expect(r.ok).toBe(true);
    if (r.ok) {
      const s = r.session.samples[100];
      expect(s.speedMps).toBeCloseTo(3, 2);
      expect(s.cadenceSpm).toBe(170);
      expect(r.session.meta.format).toBe('tcx');
    }
  });

  it('gunzips .tcx.gz to the same summary as the plain file', async () => {
    const plain = buildTcx(series({ durationSec: 900 }), { ns3: true });
    const bytes = new TextEncoder().encode(plain);
    const a = await parseActivityFile(bytes, 'a.tcx', { source: 'local', idKey: 'k' });
    const b = await parseActivityFile(new Uint8Array(gzipSync(bytes)), 'a.tcx.gz', { source: 'local', idKey: 'k' });
    expect(a.ok && b.ok).toBe(true);
    if (a.ok && b.ok) {
      expect(serializeCurveSummary(buildCurveSummary(b.session))).toBe(serializeCurveSummary(buildCurveSummary(a.session)));
    }
  });

  it('splits segments on pauses and excludes gap time from moving time', async () => {
    const r = await parse('paused_run');
    expect(r.ok).toBe(true);
    if (r.ok) {
      const segs = new Set(r.session.samples.map((s) => s.segment));
      expect(segs.size).toBe(3);
      expect(r.session.meta.totalMovingSec).toBeGreaterThan(1650);
      expect(r.session.meta.totalMovingSec).toBeLessThan(1670);
      expect(r.session.meta.totalElapsedSec).toBe(1800);
    }
  });

  it('doubles one-foot running cadence and records the warning', async () => {
    const r = await parse('cadence_one_foot');
    expect(r.ok && r.session.warnings).toContain('CADENCE_DOUBLED');
    expect(r.ok && r.session.samples[50].cadenceSpm).toBe(170);
  });

  it('derives distance from speed when the file has none (indoor)', async () => {
    const r = await parse('gps_dropout_indoor');
    expect(r.ok).toBe(true);
    if (r.ok) {
      expect(r.session.meta.isIndoor).toBe(true);
      expect(r.session.warnings).toContain('DISTANCE_DERIVED_FROM_SPEED');
    }
  });

  it('never leaks lat/lon or file names into the compact summary JSON', async () => {
    const r = await parse('flat_steady_10k');
    expect(r.ok).toBe(true);
    if (r.ok) {
      const json = serializeCurveSummary(buildCurveSummary(r.session));
      expect(json).not.toMatch(/"lat"|"lon"|\.fit|fileName/i);
      expect(json.length).toBeLessThan(6 * 1024);
    }
  });
});
