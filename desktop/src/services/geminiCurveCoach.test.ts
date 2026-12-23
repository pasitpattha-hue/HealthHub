import { installMemoryStorage } from '../utils/__fixtures__/memoryStorage';
import { buildFixtures } from '../utils/__fixtures__/curveFixtures';
import { parseActivityFile } from '../utils/activity';
import { buildCurveSummary } from '../utils/curveEngine';
import type { CurveSummary } from '../types/health';
import {
  DEFAULT_GEMINI_MODEL,
  extractGeminiText,
  fetchAvailableGeminiModels,
  GEMINI_KEY_STORAGE,
  GEMINI_MODEL_STORAGE,
  getCachedGeminiModels,
  getGeminiApiKey,
  getGeminiKeyLast4,
  getGeminiModel,
  hydrateGeminiKeyFromDesktopStore,
  normalizeGeminiModelId,
  removeGeminiApiKey,
  requestCurveCritique,
  resetGeminiKeyMemoryForTests,
  saveGeminiApiKey,
  testGeminiConnection,
  validateCritiqueJson,
} from './geminiCurveCoach';

async function summary(): Promise<CurveSummary> {
  const f = buildFixtures().find((x) => x.name === 'hill_repeats')!;
  const r = await parseActivityFile(f.bytes, f.fileName);
  if (!r.ok) throw new Error(r.error);
  return buildCurveSummary(r.session);
}

const good = { headlineTh: 'ดี', pacingTh: 'p', terrainTh: 't', fatigueTh: 'f', recommendationsTh: ['a', 'b'] };
const gem = (text: string, status = 200) =>
  new Response(JSON.stringify({ candidates: [{ content: { parts: [{ text }] } }] }), { status });

describe('geminiCurveCoach', () => {
  beforeEach(() => {
    installMemoryStorage();
    resetGeminiKeyMemoryForTests();
    delete (window as { HealthHubDesktop?: unknown }).HealthHubDesktop;
  });

  afterEach(() => {
    resetGeminiKeyMemoryForTests();
    delete (window as { HealthHubDesktop?: unknown }).HealthHubDesktop;
  });

  it('uses Gemini 4 Helium default model, preserves Gemini 4 model ids, and stores only the key in localStorage', () => {
    expect(getGeminiModel()).toBe(DEFAULT_GEMINI_MODEL);
    expect(DEFAULT_GEMINI_MODEL).toBe('gemini-4-helium');
    expect(normalizeGeminiModelId('gemini-4-hydrogen')).toBe('gemini-4-hydrogen');
    expect(normalizeGeminiModelId('gemini-4-carbon')).toBe('gemini-4-carbon');
    localStorage.setItem(GEMINI_MODEL_STORAGE, 'gemini-4-hydrogen');
    expect(getGeminiModel()).toBe('gemini-4-hydrogen');
    saveGeminiApiKey('  AQ.Ab8RNTestKey8F2A ');
    expect(localStorage.getItem(GEMINI_KEY_STORAGE)).toBe('AQ.Ab8RNTestKey8F2A');
    expect(getGeminiKeyLast4()).toBe('8F2A');
    removeGeminiApiKey();
    expect(getGeminiKeyLast4()).toBe('');
  });

  it('no key -> offline critique without any network call', async () => {
    const f = vi.fn();
    const r = await requestCurveCritique(await summary(), { fetchImpl: f as unknown as typeof fetch });
    expect(r.fallbackReason).toBe('no_key');
    expect(r.critique.source).toBe('offline');
    expect(f).not.toHaveBeenCalled();
  });

  it('sends the key in the x-goog-api-key header only and never in the URL', async () => {
    const f = vi.fn(async () => gem(JSON.stringify(good)));
    const r = await requestCurveCritique(await summary(), { apiKey: 'SECRETKEY1234', fetchImpl: f as unknown as typeof fetch, online: true });
    expect(r.fallbackReason).toBeNull();
    expect(r.critique.source).toBe('gemini');
    expect(r.critique.model).toBe('gemini-4-helium');
    const [url, init] = f.mock.calls[0] as unknown as [string, RequestInit];
    expect(url).not.toContain('SECRETKEY1234');
    expect(url).not.toContain('key=');
    expect((init.headers as Record<string, string>)['x-goog-api-key']).toBe('SECRETKEY1234');
    const body = String(init.body);
    expect(body).toContain('hh.curve.v1');
    expect(body).not.toMatch(/"lat"|"lon"|SECRETKEY/);
    expect(JSON.parse(body).generationConfig.responseMimeType).toBe('application/json');
  });

  it('falls back offline on invalid JSON, HTTP errors, network errors and offline mode', async () => {
    const s = await summary();
    const run = (impl: () => Promise<Response>, extra = {}) =>
      requestCurveCritique(s, { apiKey: 'k', fetchImpl: vi.fn(impl) as unknown as typeof fetch, online: true, ...extra });
    expect((await run(async () => gem('not json'))).fallbackReason).toBe('invalid_json');
    expect((await run(async () => gem(JSON.stringify({ ...good, recommendationsTh: [] })))).fallbackReason).toBe('invalid_json');
    expect((await run(async () => gem('{}', 500))).fallbackReason).toBe('http');
    expect((await run(async () => Promise.reject(new TypeError('x')))).fallbackReason).toBe('network');
    expect((await run(async () => gem(JSON.stringify(good)), { online: false })).fallbackReason).toBe('offline');
  });

  it('tries the next fallback model when the first is not found or rate limited (429)', async () => {
    const f = vi.fn().mockResolvedValueOnce(new Response('{}', { status: 404 })).mockResolvedValueOnce(gem(JSON.stringify(good)));
    const r = await requestCurveCritique(await summary(), { apiKey: 'k', fetchImpl: f as unknown as typeof fetch, online: true });
    expect(r.critique.model).toBe('gemini-3.5-flash-lite');
    expect(f).toHaveBeenCalledTimes(2);

    const f429 = vi.fn().mockResolvedValueOnce(new Response('{}', { status: 429 })).mockResolvedValueOnce(gem(JSON.stringify(good)));
    const r2 = await requestCurveCritique(await summary(), { apiKey: 'k', fetchImpl: f429 as unknown as typeof fetch, online: true });
    expect(r2.critique.model).toBe('gemini-3.5-flash-lite');
    expect(r2.fallbackReason).toBeNull();
  });

  it('skips Gemini 4 thought parts when extracting response text', () => {
    const text = extractGeminiText({
      candidates: [
        {
          content: {
            parts: [
              { thought: true, text: 'thinking...' },
              { text: '{"headlineTh":"ok"}' },
            ],
          },
        },
      ],
    });
    expect(text).toBe('{"headlineTh":"ok"}');
  });

  it('discovers live Google AI generateContent models via header auth, ranks Gemini 4 first, filters non-chat models, and caches them', async () => {
    const f = vi.fn(async () =>
      new Response(
        JSON.stringify({
          models: [
            { name: 'models/embedding-001', supportedGenerationMethods: ['embedContent'] },
            { name: 'models/gemini-2.5-flash-tts', displayName: 'TTS', supportedGenerationMethods: ['generateContent'] },
            { name: 'models/gemini-nano-banana-3', displayName: 'Nano Banana', supportedGenerationMethods: ['generateContent'] },
            { name: 'models/gemini-2.5-pro', displayName: 'Gemini 2.5 Pro', supportedGenerationMethods: ['generateContent'] },
            { name: 'models/gemini-flash-latest', displayName: 'Gemini Flash Latest', supportedGenerationMethods: ['generateContent'] },
            { name: 'models/gemini-3-flash-preview', displayName: 'Gemini 3 Flash Preview', supportedGenerationMethods: ['generateContent'] },
            { name: 'models/gemini-4-carbon', displayName: 'Gemini 4 Carbon', supportedGenerationMethods: ['generateContent'] },
            { name: 'models/gemini-4-helium', displayName: 'Gemini 4 Helium', supportedGenerationMethods: ['generateContent'] },
          ],
        }),
        { status: 200 },
      ),
    );

    const res = await fetchAvailableGeminiModels({ apiKey: 'KEY_HEADER_ONLY', fetchImpl: f as unknown as typeof fetch });
    expect(res.ok).toBe(true);
    expect(res.models.map((m) => m.id)).toEqual([
      'gemini-4-helium',
      'gemini-4-carbon',
      'gemini-flash-latest',
      'gemini-3-flash-preview',
      'gemini-2.5-pro',
    ]);
    const [url, init] = f.mock.calls[0] as unknown as [string, RequestInit];
    expect(url).toContain('/v1beta/models?pageSize=100');
    expect(url).not.toContain('KEY_HEADER_ONLY');
    expect((init.headers as Record<string, string>)['x-goog-api-key']).toBe('KEY_HEADER_ONLY');
    expect(getCachedGeminiModels()).toHaveLength(5);
  });

  it('validates schema limits', () => {
    expect(validateCritiqueJson(JSON.stringify(good))).not.toBeNull();
    expect(validateCritiqueJson(JSON.stringify({ ...good, headlineTh: 'x'.repeat(601) }))).toBeNull();
    expect(validateCritiqueJson(JSON.stringify({ ...good, recommendationsTh: ['a', 'b', 'c', 'd'] }))).toBeNull();
  });

  it('connection test reports success and errors in Thai', async () => {
    const ok = await testGeminiConnection({ apiKey: 'k', fetchImpl: vi.fn(async () => gem('OK')) as unknown as typeof fetch });
    expect(ok.ok).toBe(true);
    const bad = await testGeminiConnection({ apiKey: 'k', fetchImpl: vi.fn(async () => gem('', 403)) as unknown as typeof fetch });
    expect(bad.ok).toBe(false);
    expect(bad.messageTh).toContain('403');
  });

  it('stores Gemini key in Electron private store and strips plaintext localStorage on Desktop', async () => {
    const store: Record<string, unknown> = {};
    const writePrivateAuth = vi.fn(async (patch: Record<string, unknown>) => {
      for (const [k, v] of Object.entries(patch)) {
        if (v === null) delete store[k];
        else store[k] = v;
      }
      return { ...store };
    });
    const readPrivateAuth = vi.fn(async () => ({ ...store }));
    window.HealthHubDesktop = { isElectron: true, readPrivateAuth, writePrivateAuth };

    saveGeminiApiKey('  AIzaSyDesktop1234  ');
    expect(writePrivateAuth).toHaveBeenCalledWith({ geminiApiKey: 'AIzaSyDesktop1234' });
    expect(localStorage.getItem(GEMINI_KEY_STORAGE)).toBeNull();
    expect(getGeminiKeyLast4()).toBe('1234');
    expect(getGeminiApiKey()).toBe('AIzaSyDesktop1234');

    removeGeminiApiKey();
    expect(writePrivateAuth).toHaveBeenLastCalledWith({ geminiApiKey: null });
    expect(getGeminiKeyLast4()).toBe('');
  });

  it('migrates legacy localStorage Gemini key into Electron private store on hydration and critique', async () => {
    const store: Record<string, unknown> = {};
    const writePrivateAuth = vi.fn(async (patch: Record<string, unknown>) => {
      Object.assign(store, patch);
      return { ...store };
    });
    const readPrivateAuth = vi.fn(async () => ({ ...store }));
    localStorage.setItem(GEMINI_KEY_STORAGE, 'AIzaSyLegacy5678');
    window.HealthHubDesktop = { isElectron: true, readPrivateAuth, writePrivateAuth };

    const hydrated = await hydrateGeminiKeyFromDesktopStore();
    expect(hydrated).toBe('AIzaSyLegacy5678');
    expect(writePrivateAuth).toHaveBeenCalledWith({ geminiApiKey: 'AIzaSyLegacy5678' });
    expect(localStorage.getItem(GEMINI_KEY_STORAGE)).toBeNull();

    // Also verifies cold start hydration inside requestCurveCritique when memory is reset
    resetGeminiKeyMemoryForTests();
    const f = vi.fn(async () => gem(JSON.stringify(good)));
    const r = await requestCurveCritique(await summary(), { fetchImpl: f as unknown as typeof fetch, online: true });
    expect(r.critique.source).toBe('gemini');
    expect(f).toHaveBeenCalledTimes(1);
  });
});
