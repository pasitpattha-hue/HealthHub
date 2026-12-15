import type { ActivityParseResult } from '../types/health';
import { normalizeSession } from '../utils/activity/normalizeSession';
import type { RawActivity, RawPoint } from '../utils/activity/tcxParser';
import { getActiveGoogleAccessToken } from './googleDriveAuth';
import { backupStravaConfigToDrive, readDriveAppConfig } from './googleSheetsDirectSync';

export const STRAVA_AUTH_STORAGE_KEY = 'healthhub_strava_auth_v1';
const STRAVA_API_BASE = 'https://www.strava.com/api/v3';

export interface StravaStoredAuth {
  clientId: string;
  clientSecret: string;
  refreshToken: string;
  accessToken?: string;
  expiresAtSec?: number;
  athleteName?: string;
}

export interface StravaActivityItem {
  id: number;
  name: string;
  type: string;
  sportType: string;
  startDateIso: string;
  distanceM: number;
  movingTimeSec: number;
  elapsedTimeSec: number;
  elevationGainM: number;
  avgHr: number | null;
  maxHr: number | null;
  avgCadence: number | null;
  hasHeartrate: boolean;
  trainer: boolean;
}

export class StravaNotConfiguredError extends Error {
  constructor(message = 'ยังไม่ได้ตั้งค่า Strava API กรุณาเชื่อมต่อใน Settings ก่อน') {
    super(message);
    this.name = 'StravaNotConfiguredError';
  }
}

export class StravaAuthError extends Error {
  constructor(message = 'สิทธิ์เข้าถึง Strava หมดอายุหรือถูกยกเลิก กรุณาเชื่อมต่อใหม่') {
    super(message);
    this.name = 'StravaAuthError';
  }
}

function readStoredRaw(): StravaStoredAuth | null {
  try {
    if (typeof localStorage === 'undefined') return null;
    const raw = localStorage.getItem(STRAVA_AUTH_STORAGE_KEY);
    if (!raw) return null;
    const obj = JSON.parse(raw) as Partial<StravaStoredAuth>;
    if (!obj || typeof obj !== 'object') return null;
    const clientId = String(obj.clientId || '').trim();
    const clientSecret = String(obj.clientSecret || '').trim();
    const refreshToken = String(obj.refreshToken || '').trim();
    if (!clientId && !clientSecret && !refreshToken) return null;
    return {
      clientId,
      clientSecret,
      refreshToken,
      accessToken: typeof obj.accessToken === 'string' ? obj.accessToken.trim() : undefined,
      expiresAtSec: typeof obj.expiresAtSec === 'number' ? obj.expiresAtSec : undefined,
      athleteName: typeof obj.athleteName === 'string' ? obj.athleteName.trim() : undefined,
    };
  } catch {
    return null;
  }
}

export function getStoredStravaAuth(): StravaStoredAuth | null {
  return readStoredRaw();
}

export function isStravaConfigured(): boolean {
  const a = readStoredRaw();
  return Boolean(a && a.clientId && a.clientSecret && a.refreshToken);
}

export function saveStravaAuth(auth: StravaStoredAuth): void {
  const clean: StravaStoredAuth = {
    clientId: auth.clientId.trim(),
    clientSecret: auth.clientSecret.trim(),
    refreshToken: auth.refreshToken.trim(),
    ...(auth.accessToken?.trim() ? { accessToken: auth.accessToken.trim() } : {}),
    ...(typeof auth.expiresAtSec === 'number' && Number.isFinite(auth.expiresAtSec)
      ? { expiresAtSec: auth.expiresAtSec }
      : {}),
    ...(auth.athleteName?.trim() ? { athleteName: auth.athleteName.trim() } : {}),
  };
  try {
    if (typeof localStorage !== 'undefined') {
      localStorage.setItem(STRAVA_AUTH_STORAGE_KEY, JSON.stringify(clean));
    }
  } catch {
    /* ignore */
  }
  try {
    void window?.HealthHubDesktop?.writePrivateAuth?.({
      stravaClientId: clean.clientId || null,
      stravaClientSecret: clean.clientSecret || null,
      stravaRefreshToken: clean.refreshToken || null,
      stravaAccessToken: clean.accessToken || null,
      stravaExpiresAtSec: clean.expiresAtSec ?? null,
      stravaAthleteName: clean.athleteName || null,
    });
  } catch {
    /* ignore */
  }
}

export function clearStravaAuth(): void {
  try {
    if (typeof localStorage !== 'undefined') {
      localStorage.removeItem(STRAVA_AUTH_STORAGE_KEY);
    }
  } catch {
    /* ignore */
  }
  try {
    void window?.HealthHubDesktop?.writePrivateAuth?.({
      stravaClientId: null,
      stravaClientSecret: null,
      stravaRefreshToken: null,
      stravaAccessToken: null,
      stravaExpiresAtSec: null,
      stravaAthleteName: null,
    });
  } catch {
    /* ignore */
  }
}

/** Hydrates localStorage from Electron's private userData JSON store if localStorage is missing Strava tokens. */
export async function hydrateStravaAuthFromDesktopStore(): Promise<StravaStoredAuth | null> {
  const current = readStoredRaw();
  if (current && current.clientId && current.clientSecret && current.refreshToken) return current;
  try {
    const priv = await window?.HealthHubDesktop?.readPrivateAuth?.();
    if (!priv || typeof priv !== 'object') return current;
    const clientId = String(priv.stravaClientId || '').trim();
    const clientSecret = String(priv.stravaClientSecret || '').trim();
    const refreshToken = String(priv.stravaRefreshToken || '').trim();
    if (!clientId || !clientSecret || !refreshToken) return current;
    const merged: StravaStoredAuth = {
      clientId,
      clientSecret,
      refreshToken,
      accessToken: typeof priv.stravaAccessToken === 'string' ? priv.stravaAccessToken.trim() : undefined,
      expiresAtSec: typeof priv.stravaExpiresAtSec === 'number' ? priv.stravaExpiresAtSec : undefined,
      athleteName: typeof priv.stravaAthleteName === 'string' ? priv.stravaAthleteName.trim() : undefined,
    };
    if (typeof localStorage !== 'undefined') {
      localStorage.setItem(STRAVA_AUTH_STORAGE_KEY, JSON.stringify(merged));
    }
    return merged;
  } catch {
    return current;
  }
}

/** Hydrates Strava credentials from Electron private store or Google Drive appDataFolder if missing locally. */
export async function ensureStravaCredentialsReady(): Promise<boolean> {
  if (isStravaConfigured()) return true;
  await hydrateStravaAuthFromDesktopStore();
  if (isStravaConfigured()) return true;
  const gToken = getActiveGoogleAccessToken();
  if (!gToken) return false;
  try {
    const cfg = await readDriveAppConfig(gToken);
    if (cfg?.config.stravaClientId && cfg.config.stravaClientSecret && cfg.config.stravaRefreshToken) {
      saveStravaAuth({
        clientId: cfg.config.stravaClientId,
        clientSecret: cfg.config.stravaClientSecret,
        refreshToken: cfg.config.stravaRefreshToken,
        athleteName: cfg.config.stravaAthleteName,
      });
      return true;
    }
  } catch {
    /* ignore */
  }
  return false;
}

interface StravaTokenResponse {
  access_token?: string;
  refresh_token?: string;
  expires_at?: number;
  athlete?: { firstname?: string; lastname?: string; username?: string };
  message?: string;
}

async function postTokenForm(params: Record<string, string>, signal?: AbortSignal): Promise<StravaTokenResponse> {
  const body = new URLSearchParams(params);
  const res = await fetch(`${STRAVA_API_BASE}/oauth/token`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body,
    signal,
  });
  const json = (await res.json().catch(() => ({}))) as StravaTokenResponse;
  if (!res.ok || !json.access_token || !json.refresh_token) {
    if (res.status === 400 || res.status === 401) {
      throw new StravaAuthError(json.message || 'Strava Token ไม่ถูกต้องหรือหมดอายุ');
    }
    throw new Error(json.message || `Strava OAuth error (HTTP ${res.status})`);
  }
  return json;
}

function athleteDisplayName(a?: StravaTokenResponse['athlete']): string | undefined {
  if (!a) return undefined;
  const full = [a.firstname, a.lastname].filter(Boolean).join(' ').trim();
  return full || a.username?.trim() || undefined;
}

export async function exchangeStravaAuthorizationCode(params: {
  clientId: string;
  clientSecret: string;
  code: string;
}): Promise<StravaStoredAuth> {
  const res = await postTokenForm({
    client_id: params.clientId.trim(),
    client_secret: params.clientSecret.trim(),
    code: params.code.trim(),
    grant_type: 'authorization_code',
  });
  const auth: StravaStoredAuth = {
    clientId: params.clientId.trim(),
    clientSecret: params.clientSecret.trim(),
    refreshToken: res.refresh_token!,
    accessToken: res.access_token!,
    expiresAtSec: res.expires_at,
    athleteName: athleteDisplayName(res.athlete),
  };
  saveStravaAuth(auth);
  const gToken = getActiveGoogleAccessToken();
  if (gToken) void backupStravaConfigToDrive(gToken);
  return auth;
}

async function refreshStoredStravaToken(auth: StravaStoredAuth, signal?: AbortSignal): Promise<StravaStoredAuth> {
  const refreshOnce = async (candidate: StravaStoredAuth) => {
    const res = await postTokenForm(
      {
        client_id: candidate.clientId,
        client_secret: candidate.clientSecret,
        refresh_token: candidate.refreshToken,
        grant_type: 'refresh_token',
      },
      signal,
    );
    const updated: StravaStoredAuth = {
      ...candidate,
      refreshToken: res.refresh_token!,
      accessToken: res.access_token!,
      expiresAtSec: res.expires_at,
      athleteName: athleteDisplayName(res.athlete) ?? candidate.athleteName,
    };
    saveStravaAuth(updated);
    if (updated.refreshToken !== candidate.refreshToken) {
      const gToken = getActiveGoogleAccessToken();
      if (gToken) void backupStravaConfigToDrive(gToken);
    }
    return updated;
  };

  try {
    return await refreshOnce(auth);
  } catch (err) {
    if (err instanceof StravaAuthError) {
      const gToken = getActiveGoogleAccessToken();
      if (gToken) {
        const remote = await readDriveAppConfig(gToken).catch(() => null);
        const remoteRefresh = remote?.config.stravaRefreshToken?.trim();
        if (remoteRefresh && remoteRefresh !== auth.refreshToken) {
          return await refreshOnce({
            ...auth,
            clientId: remote?.config.stravaClientId || auth.clientId,
            clientSecret: remote?.config.stravaClientSecret || auth.clientSecret,
            refreshToken: remoteRefresh,
          });
        }
      }
    }
    throw err;
  }
}

export async function getValidStravaAccessToken(forceRefresh = false, signal?: AbortSignal): Promise<string> {
  await ensureStravaCredentialsReady();
  const auth = readStoredRaw();
  if (!auth || !auth.clientId || !auth.clientSecret || !auth.refreshToken) {
    throw new StravaNotConfiguredError();
  }
  const nowSec = Math.floor(Date.now() / 1000);
  if (!forceRefresh && auth.accessToken && auth.expiresAtSec && auth.expiresAtSec - 120 > nowSec) {
    return auth.accessToken;
  }
  const refreshed = await refreshStoredStravaToken(auth, signal);
  return refreshed.accessToken!;
}

async function stravaGetJson<T>(pathAndQuery: string, signal?: AbortSignal): Promise<T> {
  let token = await getValidStravaAccessToken(false, signal);
  let res = await fetch(`${STRAVA_API_BASE}${pathAndQuery}`, {
    headers: { Authorization: `Bearer ${token}` },
    signal,
  });
  if (res.status === 401) {
    token = await getValidStravaAccessToken(true, signal);
    res = await fetch(`${STRAVA_API_BASE}${pathAndQuery}`, {
      headers: { Authorization: `Bearer ${token}` },
      signal,
    });
  }
  if (res.status === 401) throw new StravaAuthError();
  if (!res.ok) throw new Error(`Strava API ตอบกลับผิดพลาด (HTTP ${res.status})`);
  return (await res.json()) as T;
}

export async function testStravaConnection(): Promise<{ ok: boolean; athleteName?: string; messageTh: string }> {
  try {
    const athlete = await stravaGetJson<{ firstname?: string; lastname?: string; username?: string }>('/athlete');
    const name = athleteDisplayName(athlete) || 'Strava Athlete';
    const current = readStoredRaw();
    if (current) {
      saveStravaAuth({ ...current, athleteName: name });
      const gToken = getActiveGoogleAccessToken();
      if (gToken) void backupStravaConfigToDrive(gToken);
    }
    return { ok: true, athleteName: name, messageTh: `เชื่อมต่อ Strava สำเร็จ (${name})` };
  } catch (err) {
    return {
      ok: false,
      messageTh: err instanceof Error ? err.message : 'เชื่อมต่อ Strava ไม่สำเร็จ',
    };
  }
}

interface RawStravaSummaryActivity {
  id: number;
  name?: string;
  type?: string;
  sport_type?: string;
  start_date?: string;
  distance?: number;
  moving_time?: number;
  elapsed_time?: number;
  total_elevation_gain?: number;
  average_heartrate?: number;
  max_heartrate?: number;
  average_cadence?: number;
  has_heartrate?: boolean;
  trainer?: boolean;
}

export async function listStravaActivities(
  page = 1,
  perPage = 30,
  signal?: AbortSignal,
): Promise<StravaActivityItem[]> {
  const rows = await stravaGetJson<RawStravaSummaryActivity[]>(
    `/athlete/activities?page=${page}&per_page=${perPage}`,
    signal,
  );
  return (rows || []).map((r) => ({
    id: r.id,
    name: r.name || r.sport_type || r.type || `Activity #${r.id}`,
    type: r.type || 'Run',
    sportType: r.sport_type || r.type || 'Run',
    startDateIso: r.start_date || new Date().toISOString(),
    distanceM: Number(r.distance) || 0,
    movingTimeSec: Number(r.moving_time) || 0,
    elapsedTimeSec: Number(r.elapsed_time) || 0,
    elevationGainM: Number(r.total_elevation_gain) || 0,
    avgHr: typeof r.average_heartrate === 'number' ? Math.round(r.average_heartrate) : null,
    maxHr: typeof r.max_heartrate === 'number' ? Math.round(r.max_heartrate) : null,
    avgCadence: typeof r.average_cadence === 'number' ? Math.round(r.average_cadence) : null,
    hasHeartrate: Boolean(r.has_heartrate),
    trainer: Boolean(r.trainer),
  }));
}

interface StravaStreamSet {
  time?: { data?: number[] };
  distance?: { data?: number[] };
  latlng?: { data?: Array<[number, number]> };
  altitude?: { data?: number[] };
  velocity_smooth?: { data?: number[] };
  heartrate?: { data?: number[] };
  cadence?: { data?: number[] };
  moving?: { data?: boolean[] };
}

export function stravaStreamsToRawActivity(activity: StravaActivityItem, streams: StravaStreamSet): RawActivity {
  const startMs = Date.parse(activity.startDateIso);
  const t0 = Number.isFinite(startMs) ? startMs : Date.now();
  const times = streams.time?.data ?? [];
  const dists = streams.distance?.data;
  const latlngs = streams.latlng?.data;
  const alts = streams.altitude?.data;
  const vels = streams.velocity_smooth?.data;
  const hrs = streams.heartrate?.data;
  const cads = streams.cadence?.data;
  const movs = streams.moving?.data;

  const points: RawPoint[] = [];
  const timerGaps: { stopMs: number; startMs: number }[] = [];
  let nonMovingStartMs: number | null = null;

  for (let i = 0; i < times.length; i++) {
    const tMs = t0 + Math.round(times[i] * 1000);
    const ll = latlngs?.[i];
    points.push({
      tMs,
      lat: ll && ll.length >= 2 && Number.isFinite(ll[0]) ? ll[0] : null,
      lon: ll && ll.length >= 2 && Number.isFinite(ll[1]) ? ll[1] : null,
      alt: alts && Number.isFinite(alts[i]) ? alts[i] : null,
      hr: hrs && Number.isFinite(hrs[i]) ? hrs[i] : null,
      cadRpm: cads && Number.isFinite(cads[i]) ? cads[i] : null,
      distM: dists && Number.isFinite(dists[i]) ? dists[i] : null,
      speed: vels && Number.isFinite(vels[i]) ? vels[i] : null,
    });
    if (movs && i < movs.length) {
      if (movs[i] === false) {
        if (nonMovingStartMs === null) nonMovingStartMs = tMs;
      } else if (nonMovingStartMs !== null) {
        if (tMs - nonMovingStartMs > 2000) {
          timerGaps.push({ stopMs: nonMovingStartMs, startMs: tMs });
        }
        nonMovingStartMs = null;
      }
    }
  }

  const sportLabel = activity.trainer && /run/i.test(activity.sportType) ? 'treadmill' : activity.sportType || activity.type;
  return {
    format: 'strava',
    sportLabel,
    points,
    trackStarts: [],
    timerGaps,
    deviceHint: 'strava:api',
    warnings: [],
  };
}

export async function fetchStravaActivitySession(
  activity: StravaActivityItem,
  signal?: AbortSignal,
): Promise<ActivityParseResult> {
  const keys = 'time,distance,latlng,altitude,velocity_smooth,heartrate,cadence,moving';
  const streams = await stravaGetJson<StravaStreamSet>(
    `/activities/${encodeURIComponent(String(activity.id))}/streams?keys=${keys}&key_by_type=true`,
    signal,
  );
  const raw = stravaStreamsToRawActivity(activity, streams);
  return normalizeSession(raw, {
    fileName: activity.name,
    source: 'strava',
    idKey: String(activity.id),
  });
}
