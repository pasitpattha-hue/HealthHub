import type { CurveCritique, CurveSummary } from '../types/health';
import { buildOfflineCurveCritique } from '../utils/curveHeuristicCoach';
import { serializeCurveSummary } from '../utils/curveEngine';

export const GEMINI_KEY_STORAGE = 'healthhub_gemini_api_key_v1';
export const GEMINI_MODEL_STORAGE = 'healthhub_gemini_model_v1';
export const GEMINI_MODELS_CACHE_STORAGE = 'healthhub_gemini_models_cache_v1';
/** Evergreen Google alias so newly released Gemini models work automatically without code edits. */
export const DEFAULT_GEMINI_MODEL = 'gemini-flash-latest';
export const GEMINI_FALLBACK_MODELS = ['gemini-flash-latest', 'gemini-2.5-flash', 'gemini-2.5-flash-lite'] as const;

export interface GeminiModelOption {
  id: string;
  label: string;
  tag: string;
  description?: string;
}

export const GEMINI_SUPPORTED_MODELS: GeminiModelOption[] = [
  { id: 'gemini-flash-latest', label: 'Gemini Flash Latest', tag: 'อัตโนมัติ' },
];
const LEGACY_DEAD_MODELS = new Set(['gemini-4-hydrogen', 'gemini-3.8-flash']);
const GEMINI_ENDPOINT = 'https://generativelanguage.googleapis.com/v1beta/models';
const REQUEST_TIMEOUT_MS = 25_000;
const MAX_FIELD_CHARS = 600;

export function normalizeGeminiModelId(raw: string | null | undefined): string {
  const m = (raw ?? '').trim();
  if (!m || LEGACY_DEAD_MODELS.has(m.toLowerCase())) return DEFAULT_GEMINI_MODEL;
  return m;
}

export type CurveCritiqueFallbackReason = 'no_key' | 'offline' | 'network' | 'timeout' | 'http' | 'invalid_json';

export interface CurveCritiqueResult {
  critique: CurveCritique;
  /** null when Gemini produced the critique */
  fallbackReason: CurveCritiqueFallbackReason | null;
}

export const CURVE_SYSTEM_PROMPT_TH =
  'คุณคือโค้ชวิ่งสายความทนทาน วิเคราะห์ "พฤติกรรมของกราฟ" ของการออกกำลังกายจากข้อมูลสรุป JSON (schema hh.curve.v1) ' +
  'ใช้เฉพาะตัวเลขที่ให้มา ห้ามแต่งค่าเพิ่ม หาก status ของเมตริกไม่ใช่ "ok" ให้บอกว่าเมตริกนั้นไม่พร้อมใช้งาน ' +
  'ใช้ภาษาไทยที่กระชับ เป็นภาษาการฝึกซ้อม ไม่ใช่คำแนะนำทางการแพทย์ ' +
  'ตอบเป็น JSON ที่มีคีย์ headlineTh, pacingTh (splits, positive/negative split, late fade), ' +
  'terrainTh (เพซและหัวใจเมื่อขึ้น/ราบ/ลง และ overstride), ' +
  'fatigueTh (cardiac drift พร้อมข้อควรระวังเรื่องภูมิประเทศ, cadence decay, การฟื้นตัวของ HR), ' +
  'recommendationsTh (อาร์เรย์ 1-3 ข้อที่ทำได้จริง) แต่ละข้อความไม่เกิน 600 ตัวอักษร';

const RESPONSE_SCHEMA = {
  type: 'OBJECT',
  properties: {
    headlineTh: { type: 'STRING' },
    pacingTh: { type: 'STRING' },
    terrainTh: { type: 'STRING' },
    fatigueTh: { type: 'STRING' },
    recommendationsTh: { type: 'ARRAY', items: { type: 'STRING' } },
  },
  required: ['headlineTh', 'pacingTh', 'terrainTh', 'fatigueTh', 'recommendationsTh'],
};

function ls(): Storage | null {
  try {
    return localStorage;
  } catch {
    return null;
  }
}

let memoryGeminiKey: string | null = null;

function hasDesktopPrivateStore(): boolean {
  return (
    typeof window !== 'undefined' &&
    typeof window.HealthHubDesktop?.writePrivateAuth === 'function'
  );
}

export function resetGeminiKeyMemoryForTests(): void {
  memoryGeminiKey = null;
}

export function getGeminiApiKey(): string {
  if (hasDesktopPrivateStore() && memoryGeminiKey) {
    return memoryGeminiKey;
  }
  return ls()?.getItem(GEMINI_KEY_STORAGE)?.trim() ?? '';
}

export function saveGeminiApiKey(key: string): void {
  const k = key.trim();
  if (!k) return;
  if (hasDesktopPrivateStore()) {
    memoryGeminiKey = k;
    try {
      void window.HealthHubDesktop?.writePrivateAuth?.({ geminiApiKey: k });
    } catch {
      /* ignore */
    }
    ls()?.removeItem(GEMINI_KEY_STORAGE);
    return;
  }
  ls()?.setItem(GEMINI_KEY_STORAGE, k);
}

export function removeGeminiApiKey(): void {
  memoryGeminiKey = null;
  ls()?.removeItem(GEMINI_KEY_STORAGE);
  if (hasDesktopPrivateStore()) {
    try {
      void window.HealthHubDesktop?.writePrivateAuth?.({ geminiApiKey: null });
    } catch {
      /* ignore */
    }
  }
}

/**
 * Hydrates Gemini API Key from Electron's safeStorage-encrypted private store into memory,
 * and migrates any legacy plaintext localStorage key into the encrypted store once.
 */
export async function hydrateGeminiKeyFromDesktopStore(): Promise<string> {
  const readFn = typeof window !== 'undefined' ? window.HealthHubDesktop?.readPrivateAuth : undefined;
  if (typeof readFn !== 'function') {
    return getGeminiApiKey();
  }
  try {
    const priv = await readFn();
    const fromPriv = typeof priv?.geminiApiKey === 'string' ? priv.geminiApiKey.trim() : '';
    const legacyLs = ls()?.getItem(GEMINI_KEY_STORAGE)?.trim() ?? '';
    if (fromPriv) {
      memoryGeminiKey = fromPriv;
      if (legacyLs) ls()?.removeItem(GEMINI_KEY_STORAGE);
      return fromPriv;
    }
    if (legacyLs) {
      memoryGeminiKey = legacyLs;
      await window.HealthHubDesktop?.writePrivateAuth?.({ geminiApiKey: legacyLs });
      ls()?.removeItem(GEMINI_KEY_STORAGE);
      return legacyLs;
    }
  } catch {
    /* ignore */
  }
  return getGeminiApiKey();
}
/** Only the last 4 characters ever leave this module for display. */
export function getGeminiKeyLast4(): string {
  const k = getGeminiApiKey();
  return k ? k.slice(-4) : '';
}
export function getGeminiModel(): string {
  const m = ls()?.getItem(GEMINI_MODEL_STORAGE)?.trim();
  const normalized = normalizeGeminiModelId(m);
  if (m && normalized !== m) {
    ls()?.removeItem(GEMINI_MODEL_STORAGE);
  }
  return normalized;
}
export function setGeminiModel(model: string): void {
  const m = normalizeGeminiModelId(model);
  if (!m || m === DEFAULT_GEMINI_MODEL) ls()?.removeItem(GEMINI_MODEL_STORAGE);
  else ls()?.setItem(GEMINI_MODEL_STORAGE, m);
}

export function getCachedGeminiModels(): GeminiModelOption[] {
  try {
    const raw = ls()?.getItem(GEMINI_MODELS_CACHE_STORAGE);
    if (!raw) return [];
    const parsed = JSON.parse(raw) as { models?: GeminiModelOption[] };
    return Array.isArray(parsed?.models)
      ? parsed.models.filter((m) => m && typeof m.id === 'string' && m.id.trim().length > 0)
      : [];
  } catch {
    return [];
  }
}

export function parseAvailableGeminiModelsPayload(data: unknown): GeminiModelOption[] {
  const obj = data && typeof data === 'object' ? (data as { models?: unknown[] }) : null;
  const rows = Array.isArray(obj?.models) ? obj.models : [];
  const excludedRe = /(?:^|-)(?:tts|embedding|aqa|lyria|veo|imagen|robotics|computer-use|native-audio)(?:$|-)/i;
  const options: GeminiModelOption[] = [];
  const seen = new Set<string>();

  for (const rawItem of rows) {
    if (!rawItem || typeof rawItem !== 'object') continue;
    const item = rawItem as {
      name?: string;
      displayName?: string;
      description?: string;
      supportedGenerationMethods?: unknown[];
    };
    const id = String(item.name ?? '').replace(/^models\//, '').trim();
    if (!id || seen.has(id) || !/^gemini/i.test(id)) continue;
    const methods = Array.isArray(item.supportedGenerationMethods)
      ? item.supportedGenerationMethods.map(String)
      : [];
    if (!methods.includes('generateContent')) continue;
    if (excludedRe.test(id)) continue;
    seen.add(id);

    const tag = id.endsWith('-latest')
      ? 'อัตโนมัติ'
      : /lite/i.test(id)
        ? 'ประหยัด'
        : /pro/i.test(id)
          ? 'Pro'
          : /flash/i.test(id)
            ? 'เร็ว'
            : 'Gemini';

    options.push({
      id,
      label: item.displayName?.trim() || id,
      tag,
      description: item.description?.trim() || undefined,
    });
  }

  const scoreModel = (id: string): number => {
    if (id === DEFAULT_GEMINI_MODEL) return 10_000;
    if (id.endsWith('-latest')) return 9_000;
    const verMatch = /gemini-(\d+(?:\.\d+)?)/i.exec(id);
    const ver = verMatch ? parseFloat(verMatch[1]) * 100 : 0;
    const flashBonus = /flash/i.test(id) ? 30 : 0;
    const stableBonus = /(preview|exp)/i.test(id) ? 0 : 10;
    return ver + flashBonus + stableBonus;
  };

  options.sort((a, b) => scoreModel(b.id) - scoreModel(a.id) || a.id.localeCompare(b.id));
  return options;
}

export interface DiscoverModelsResult {
  ok: boolean;
  models: GeminiModelOption[];
  errorTh?: string;
}

export async function fetchAvailableGeminiModels(opts: {
  apiKey?: string;
  fetchImpl?: typeof fetch;
  timeoutMs?: number;
} = {}): Promise<DiscoverModelsResult> {
  if (!opts.apiKey && !getGeminiApiKey()) {
    await hydrateGeminiKeyFromDesktopStore();
  }
  const apiKey = (opts.apiKey ?? getGeminiApiKey()).trim();
  const cached = getCachedGeminiModels();
  if (!apiKey) {
    return {
      ok: false,
      models: cached.length > 0 ? cached : [...GEMINI_SUPPORTED_MODELS],
      errorTh: 'ยังไม่มี Gemini API Key',
    };
  }

  const f = opts.fetchImpl ?? fetch;
  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort(), opts.timeoutMs ?? 15_000);
  try {
    const res = await f(`${GEMINI_ENDPOINT}?pageSize=100`, {
      method: 'GET',
      headers: { 'x-goog-api-key': apiKey },
      signal: ctrl.signal,
    });
    if (!res.ok) {
      return {
        ok: false,
        models: cached.length > 0 ? cached : [...GEMINI_SUPPORTED_MODELS],
        errorTh: `ดึงรายการโมเดลไม่สำเร็จ (HTTP ${res.status})`,
      };
    }
    const payload = (await res.json()) as unknown;
    const discovered = parseAvailableGeminiModelsPayload(payload);
    if (discovered.length === 0) {
      return {
        ok: false,
        models: cached.length > 0 ? cached : [...GEMINI_SUPPORTED_MODELS],
        errorTh: 'ไม่พบโมเดลที่รองรับ generateContent ในบัญชีนี้',
      };
    }
    try {
      ls()?.setItem(
        GEMINI_MODELS_CACHE_STORAGE,
        JSON.stringify({ updatedAt: new Date().toISOString(), models: discovered }),
      );
    } catch {
      /* ignore quota errors */
    }
    return { ok: true, models: discovered };
  } catch (e) {
    const msg =
      e instanceof DOMException && e.name === 'AbortError'
        ? 'หมดเวลาค้นหาโมเดล Gemini'
        : 'เชื่อมต่อ Google AI ไม่ได้ ตรวจสอบอินเทอร์เน็ต';
    return {
      ok: false,
      models: cached.length > 0 ? cached : [...GEMINI_SUPPORTED_MODELS],
      errorTh: msg,
    };
  } finally {
    clearTimeout(timer);
  }
}

interface CallOptions {
  apiKey: string;
  model: string;
  body: unknown;
  fetchImpl?: typeof fetch;
  timeoutMs?: number;
}

type CallOutcome =
  | { kind: 'ok'; text: string; model: string }
  | { kind: 'model_missing' }
  | { kind: 'timeout' }
  | { kind: 'network' }
  | { kind: 'http'; status: number };

async function callGemini(o: CallOptions): Promise<CallOutcome> {
  const f = o.fetchImpl ?? fetch;
  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort(), o.timeoutMs ?? REQUEST_TIMEOUT_MS);
  try {
    const res = await f(`${GEMINI_ENDPOINT}/${encodeURIComponent(o.model)}:generateContent`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'x-goog-api-key': o.apiKey },
      body: JSON.stringify(o.body),
      signal: ctrl.signal,
    });
    if (res.status === 404 || res.status === 400) return { kind: 'model_missing' };
    if (!res.ok) return { kind: 'http', status: res.status };
    const json = (await res.json()) as { candidates?: { content?: { parts?: { text?: string }[] } }[] };
    const text = json.candidates?.[0]?.content?.parts?.[0]?.text;
    return typeof text === 'string' ? { kind: 'ok', text, model: o.model } : { kind: 'http', status: 200 };
  } catch (e) {
    if (e instanceof DOMException && e.name === 'AbortError') return { kind: 'timeout' };
    return { kind: 'network' };
  } finally {
    clearTimeout(timer);
  }
}

export function validateCritiqueJson(text: string): Omit<CurveCritique, 'source' | 'model' | 'createdAtIso'> | null {
  let obj: unknown;
  try {
    obj = JSON.parse(text);
  } catch {
    return null;
  }
  if (!obj || typeof obj !== 'object') return null;
  const o = obj as Record<string, unknown>;
  const field = (k: string): string | null => {
    const v = o[k];
    return typeof v === 'string' && v.trim().length > 0 && v.length <= MAX_FIELD_CHARS ? v.trim() : null;
  };
  const headlineTh = field('headlineTh');
  const pacingTh = field('pacingTh');
  const terrainTh = field('terrainTh');
  const fatigueTh = field('fatigueTh');
  const recs = o.recommendationsTh;
  if (!headlineTh || !pacingTh || !terrainTh || !fatigueTh) return null;
  if (!Array.isArray(recs) || recs.length < 1 || recs.length > 3) return null;
  if (!recs.every((r) => typeof r === 'string' && r.trim().length > 0 && r.length <= MAX_FIELD_CHARS)) return null;
  return { headlineTh, pacingTh, terrainTh, fatigueTh, recommendationsTh: (recs as string[]).map((r) => r.trim()) };
}

export interface RequestCritiqueOptions {
  fetchImpl?: typeof fetch;
  now?: () => string;
  timeoutMs?: number;
  /** override key (tests); defaults to localStorage */
  apiKey?: string;
  model?: string;
  online?: boolean;
}

/** Gemini critique with deterministic offline fallback. Only `summary` (no GPS / file names) is sent. */
export async function requestCurveCritique(summary: CurveSummary, opts: RequestCritiqueOptions = {}): Promise<CurveCritiqueResult> {
  const nowIso = (opts.now ?? (() => new Date().toISOString()))();
  const offline = (reason: CurveCritiqueFallbackReason): CurveCritiqueResult => ({
    critique: buildOfflineCurveCritique(summary, nowIso),
    fallbackReason: reason,
  });
  if (!opts.apiKey && !getGeminiApiKey()) {
    await hydrateGeminiKeyFromDesktopStore();
  }
  const apiKey = (opts.apiKey ?? getGeminiApiKey()).trim();
  if (!apiKey) return offline('no_key');
  const online = opts.online ?? (typeof navigator === 'undefined' ? true : navigator.onLine !== false);
  if (!online) return offline('offline');

  const body = {
    systemInstruction: { parts: [{ text: CURVE_SYSTEM_PROMPT_TH }] },
    contents: [{ role: 'user', parts: [{ text: `วิเคราะห์ข้อมูลสรุปกราฟต่อไปนี้:\n${serializeCurveSummary(summary)}` }] }],
    generationConfig: {
      temperature: 0.4,
      maxOutputTokens: 900,
      responseMimeType: 'application/json',
      responseSchema: RESPONSE_SCHEMA,
    },
  };
  const preferred = normalizeGeminiModelId(opts.model ?? getGeminiModel());
  const models: string[] = [preferred, ...GEMINI_FALLBACK_MODELS.filter((m) => m !== preferred)].slice(0, 2);
  let discoveredTried = false;
  for (let i = 0; i < models.length; i += 1) {
    const model = models[i];
    const out = await callGemini({ apiKey, model, body, fetchImpl: opts.fetchImpl, timeoutMs: opts.timeoutMs });
    if (out.kind === 'model_missing') {
      if (!discoveredTried && i === models.length - 1) {
        discoveredTried = true;
        const live = await fetchAvailableGeminiModels({ apiKey, fetchImpl: opts.fetchImpl, timeoutMs: opts.timeoutMs });
        for (const m of live.models) {
          if (!models.includes(m.id)) {
            models.push(m.id);
            if (models.length >= 6) break;
          }
        }
      }
      continue;
    }
    if (out.kind === 'timeout') return offline('timeout');
    if (out.kind === 'network') return offline('network');
    if (out.kind === 'http') return offline('http');
    const valid = validateCritiqueJson(out.text);
    if (!valid) return offline('invalid_json');
    return { critique: { source: 'gemini', model: out.model, ...valid, createdAtIso: nowIso }, fallbackReason: null };
  }
  return offline('http');
}

export interface GeminiTestResult {
  ok: boolean;
  model: string;
  ms: number;
  messageTh: string;
}

export async function testGeminiConnection(opts: { apiKey?: string; model?: string; fetchImpl?: typeof fetch; timeoutMs?: number } = {}): Promise<GeminiTestResult> {
  if (!opts.apiKey && !getGeminiApiKey()) {
    await hydrateGeminiKeyFromDesktopStore();
  }
  const apiKey = (opts.apiKey ?? getGeminiApiKey()).trim();
  const model = normalizeGeminiModelId(opts.model ?? getGeminiModel());
  if (!apiKey) return { ok: false, model, ms: 0, messageTh: 'ยังไม่มี Gemini API Key' };
  const started = Date.now();
  const out = await callGemini({
    apiKey,
    model,
    body: { contents: [{ role: 'user', parts: [{ text: 'ตอบสั้นๆ ว่า OK' }] }], generationConfig: { maxOutputTokens: 8, temperature: 0 } },
    fetchImpl: opts.fetchImpl,
    timeoutMs: opts.timeoutMs ?? 15_000,
  });
  const ms = Date.now() - started;
  if (out.kind === 'ok') return { ok: true, model, ms, messageTh: `เชื่อมต่อสำเร็จ • ${model} (${ms.toLocaleString('en-US')} ms)` };
  if (out.kind === 'timeout') return { ok: false, model, ms, messageTh: 'หมดเวลาเชื่อมต่อ Gemini' };
  if (out.kind === 'network') return { ok: false, model, ms, messageTh: 'เชื่อมต่อ Gemini ไม่ได้ ตรวจสอบอินเทอร์เน็ต' };
  if (out.kind === 'model_missing') return { ok: false, model, ms, messageTh: 'ไม่พบโมเดลนี้ หรือคีย์ไม่ถูกต้อง (HTTP 400/404)' };
  return { ok: false, model, ms, messageTh: `Gemini ตอบกลับผิดพลาด (HTTP ${out.status})` };
}
