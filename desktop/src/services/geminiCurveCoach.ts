import type { CurveCritique, CurveSummary } from '../types/health';
import { buildOfflineCurveCritique } from '../utils/curveHeuristicCoach';
import { serializeCurveSummary } from '../utils/curveEngine';

export const GEMINI_KEY_STORAGE = 'healthhub_gemini_api_key_v1';
export const GEMINI_MODEL_STORAGE = 'healthhub_gemini_model_v1';
/** Mirrors Android GeminiService.DEFAULT_GEMINI_MODEL / FALLBACK_MODELS / SUPPORTED_MODELS. */
export const DEFAULT_GEMINI_MODEL = 'gemini-4-hydrogen';
export const GEMINI_FALLBACK_MODELS = ['gemini-4-hydrogen', 'gemini-3-flash-preview', 'gemini-3.1-flash-lite', 'gemini-3.8-flash'] as const;
export const GEMINI_SUPPORTED_MODELS: Array<{ id: string; label: string; tag: string }> = [
  { id: 'gemini-4-hydrogen', label: 'Gemini 4 Hydrogen', tag: 'แนะนำ' },
  { id: 'gemini-3-flash-preview', label: 'Gemini 3 Flash Preview', tag: 'เสถียร' },
  { id: 'gemini-3.1-flash-lite', label: 'Gemini 3.1 Flash Lite', tag: 'ประหยัด' },
  { id: 'gemini-3.8-flash', label: 'Gemini 3.8 Flash', tag: 'Legacy' },
];
const GEMINI_ENDPOINT = 'https://generativelanguage.googleapis.com/v1beta/models';
const REQUEST_TIMEOUT_MS = 25_000;
const MAX_FIELD_CHARS = 600;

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
  return m || DEFAULT_GEMINI_MODEL;
}
export function setGeminiModel(model: string): void {
  const m = model.trim();
  if (!m || m === DEFAULT_GEMINI_MODEL) ls()?.removeItem(GEMINI_MODEL_STORAGE);
  else ls()?.setItem(GEMINI_MODEL_STORAGE, m);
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
  const preferred = opts.model ?? getGeminiModel();
  const models: string[] = [preferred, ...GEMINI_FALLBACK_MODELS.filter((m) => m !== preferred)].slice(0, 2);
  let discoveredTried = false;
  for (let i = 0; i < models.length; i += 1) {
    const model = models[i];
    const out = await callGemini({ apiKey, model, body, fetchImpl: opts.fetchImpl, timeoutMs: opts.timeoutMs });
    if (out.kind === 'model_missing') {
      if (!discoveredTried && i === models.length - 1) {
        discoveredTried = true;
        try {
          const f = opts.fetchImpl ?? fetch;
          const listRes = await f(`${GEMINI_ENDPOINT}?pageSize=100`, {
            headers: { 'x-goog-api-key': apiKey },
          });
          if (listRes.ok) {
            const data = (await listRes.json()) as {
              models?: Array<{ name?: string; supportedGenerationMethods?: string[] }>;
            };
            for (const m of data.models ?? []) {
              const id = (m.name ?? '').replace(/^models\//, '').trim();
              if (
                id &&
                !models.includes(id) &&
                (m.supportedGenerationMethods ?? []).includes('generateContent') &&
                !/(embedding|imagen|veo|aqa|tts|audio)/i.test(id)
              ) {
                models.push(id);
                if (models.length >= 5) break;
              }
            }
          }
        } catch {
          // Ignore live model discovery failure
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
  const model = opts.model ?? getGeminiModel();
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
