import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { installMemoryStorage } from '../utils/__fixtures__/memoryStorage';
import { normalizeSession } from '../utils/activity/normalizeSession';
import { buildCurveSummary } from '../utils/curveEngine';
import {
  clearStravaAuth,
  getStoredStravaAuth,
  getValidStravaAccessToken,
  saveStravaAuth,
  stravaStreamsToRawActivity,
  STRAVA_AUTH_STORAGE_KEY,
} from './stravaService';
import type { StravaActivityItem } from './stravaService';

describe('stravaService', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    installMemoryStorage();
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('converts Strava streams (latlng, alt, hr, cadence, moving) into NormalizedSession & CurveSummary', () => {
    const item: StravaActivityItem = {
      id: 9000123456,
      name: 'Doi Suthep Trail Run',
      type: 'Run',
      sportType: 'TrailRun',
      startDateIso: '2026-12-14T09:30:00Z',
      distanceM: 600,
      movingTimeSec: 180,
      elapsedTimeSec: 210,
      elevationGainM: 40,
      avgHr: 155,
      maxHr: 170,
      avgCadence: 82,
      hasHeartrate: true,
      trainer: false,
    };

    const n = 210;
    const time: number[] = [];
    const distance: number[] = [];
    const latlng: Array<[number, number]> = [];
    const altitude: number[] = [];
    const velocity_smooth: number[] = [];
    const heartrate: number[] = [];
    const cadence: number[] = [];
    const moving: boolean[] = [];

    for (let i = 0; i < n; i++) {
      time.push(i);
      const isPaused = i >= 100 && i < 110;
      moving.push(!isPaused);
      const activeSec = i < 100 ? i : i < 110 ? 100 : i - 10;
      distance.push(activeSec * 3.0);
      latlng.push([18.8 + activeSec * 0.000025, 98.95]);
      altitude.push(350 + activeSec * 0.2);
      velocity_smooth.push(isPaused ? 0 : 3.0);
      heartrate.push(145 + Math.round(activeSec * 0.1));
      cadence.push(isPaused ? 0 : 84);
    }

    const raw = stravaStreamsToRawActivity(item, {
      time: { data: time },
      distance: { data: distance },
      latlng: { data: latlng },
      altitude: { data: altitude },
      velocity_smooth: { data: velocity_smooth },
      heartrate: { data: heartrate },
      cadence: { data: cadence },
      moving: { data: moving },
    });

    expect(raw.format).toBe('strava');
    expect(raw.timerGaps).toHaveLength(1);

    const parsed = normalizeSession(raw, {
      fileName: item.name,
      source: 'strava',
      idKey: String(item.id),
    });

    expect(parsed.ok).toBe(true);
    if (parsed.ok) {
      expect(parsed.session.meta.source).toBe('strava');
      expect(parsed.session.meta.sport).toBe('trail_running');
      expect(parsed.session.samples[20].cadenceSpm).toBe(168);
      expect(new Set(parsed.session.samples.map((s) => s.segment)).size).toBe(2);
      const summary = buildCurveSummary(parsed.session);
      expect(summary.session.distM).toBeGreaterThan(550);
      expect(summary.session.gainM).toBeGreaterThan(30);
    }
  });

  it('refreshes Strava OAuth tokens with form encoding and persists rotated refresh_token', async () => {
    saveStravaAuth({
      clientId: '99887',
      clientSecret: 'sec_demo_123',
      refreshToken: 'ref_old_1',
      accessToken: 'expired_tok',
      expiresAtSec: 1000,
    });

    const fetchMock = vi.fn(async (_input: RequestInfo | URL, init?: RequestInit) => {
      const headers = init?.headers as Record<string, string>;
      expect(headers['Content-Type']).toBe('application/x-www-form-urlencoded');
      expect(String(init?.body)).toContain('grant_type=refresh_token');
      expect(String(init?.body)).toContain('refresh_token=ref_old_1');
      return new Response(
        JSON.stringify({
          access_token: 'fresh_strava_access',
          refresh_token: 'ref_rotated_2',
          expires_at: Math.floor(Date.now() / 1000) + 7200,
          athlete: { firstname: 'Alex', lastname: 'Runner' },
        }),
        { status: 200, headers: { 'Content-Type': 'application/json' } },
      );
    });
    vi.stubGlobal('fetch', fetchMock);

    const token = await getValidStravaAccessToken();
    expect(token).toBe('fresh_strava_access');

    const updated = getStoredStravaAuth();
    expect(updated?.refreshToken).toBe('ref_rotated_2');
    expect(updated?.athleteName).toBe('Alex Runner');
    expect(localStorage.getItem(STRAVA_AUTH_STORAGE_KEY)).toContain('ref_rotated_2');

    clearStravaAuth();
    expect(getStoredStravaAuth()).toBeNull();
  });
});
