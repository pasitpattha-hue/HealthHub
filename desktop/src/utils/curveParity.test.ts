import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { buildFixtures } from './__fixtures__/curveFixtures';
import { parseActivityFile } from './activity';
import { buildCurveSummary, serializeCurveSummary } from './curveEngine';

/**
 * Parity gate. The committed `__fixtures__/curve/expected/*.json` files are the byte-exact `hh.curve.v1`
 * output that the Kotlin suite (CurveParityTest) must reproduce.
 *
 * Regenerate (also copies fixtures to app/src/test/resources/curve):
 *   CURVE_WRITE_FIXTURES=1 npx vitest run src/utils/curveParity.test.ts
 */
const here = dirname(fileURLToPath(import.meta.url));
const outDir = join(here, '__fixtures__', 'curve');
const appDir = resolve(here, '..', '..', '..', 'app', 'src', 'test', 'resources', 'curve');
const WRITE = process.env.CURVE_WRITE_FIXTURES === '1';

interface ManifestEntry {
  file: string;
  ok: boolean;
  error?: string;
  warnings: string[];
}

describe('curve parity fixtures', () => {
  it('matches the committed expected JSON for every fixture', async () => {
    const manifest: Record<string, ManifestEntry> = {};
    const expected: Record<string, string> = {};
    for (const f of buildFixtures()) {
      const r = await parseActivityFile(f.bytes, f.fileName, { source: 'local', idKey: f.name });
      if (r.ok) {
        manifest[f.name] = { file: f.fileName, ok: true, warnings: [...r.session.warnings].sort() };
        expected[f.name] = serializeCurveSummary(buildCurveSummary(r.session)) + '\n';
      } else {
        manifest[f.name] = { file: f.fileName, ok: false, error: r.error, warnings: [] };
      }
    }
    const manifestJson = JSON.stringify(manifest, null, 2) + '\n';

    if (WRITE) {
      for (const dir of [outDir, appDir]) {
        mkdirSync(join(dir, 'expected'), { recursive: true });
        for (const f of buildFixtures()) writeFileSync(join(dir, f.fileName), f.bytes);
        for (const [name, json] of Object.entries(expected)) writeFileSync(join(dir, 'expected', `${name}.json`), json);
        writeFileSync(join(dir, 'expected', '_manifest.json'), manifestJson);
      }
    }

    expect(existsSync(join(outDir, 'expected', '_manifest.json')), 'run with CURVE_WRITE_FIXTURES=1 first').toBe(true);
    expect(readFileSync(join(outDir, 'expected', '_manifest.json'), 'utf8')).toBe(manifestJson);
    for (const [name, json] of Object.entries(expected)) {
      expect(readFileSync(join(outDir, 'expected', `${name}.json`), 'utf8'), name).toBe(json);
    }
  }, 20000);
});
