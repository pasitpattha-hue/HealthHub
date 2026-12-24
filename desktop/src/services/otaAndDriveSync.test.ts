import { afterEach, describe, expect, it, vi } from 'vitest';
import { installMemoryStorage } from '../utils/__fixtures__/memoryStorage';
import { getGeminiApiKey, resetGeminiKeyMemoryForTests } from './geminiCurveCoach';
import {
  buildDriveConfigPayload,
  buildMealDeleteKey,
  consumePendingSheetDelete,
  deleteMealViaSheetsApi,
  enqueuePendingSheetDelete,
  filterPendingDeletedMeals,
  flushPendingSheetDeletesViaSheetsApi,
  loadPendingSheetDeletes,
  parseBatchGetValueRanges,
  parseDriveConfigPayload,
  sheetValuesToParsedGvizTable,
  syncHealthHubViaDirectDrive,
} from './googleSheetsDirectSync';
import {
  HEALTHHUB_DESKTOP_VERSION,
  isAllowedDesktopOtaZipUrl,
  isNewerVersion,
  normalizeVersionTag,
  parseGithubReleasePayload,
} from './otaService';
import { SHEET_NAMES } from '../utils/constants';
import { parseNutritionData } from '../utils/parsers';

describe('otaService', () => {
  it('normalizes version tags and compares semver accurately', () => {
    expect(normalizeVersionTag('v7.1.0')).toBe('7.1.0');
    expect(normalizeVersionTag(' V7.2.0-beta.1 ')).toBe('7.2.0-beta.1');

    expect(isNewerVersion('7.10.4', HEALTHHUB_DESKTOP_VERSION)).toBe(true);
    expect(isNewerVersion('v7.10.0', '7.2.0')).toBe(true);
    expect(isNewerVersion('v7.1.0', '7.1.0')).toBe(false);
    expect(isNewerVersion('7.0.0', '7.1.0')).toBe(false);
    expect(isNewerVersion('7.2.0-rc.2', '7.2.0-rc.1')).toBe(true);
    expect(isNewerVersion('7.2.0', '7.2.0-rc.2')).toBe(true);
  });

  it('parses GitHub release JSON payload for APK and PC ZIP assets', () => {
    const info = parseGithubReleasePayload(
      {
        tag_name: 'v7.2.0',
        body: 'Added Gmail OAuth & Drive auto-restore',
        html_url: 'https://github.com/pasitpattha-hue/HealthHub/releases/tag/v7.2.0',
        assets: [
          {
            name: 'HealthHub-v7.2.0-android.apk',
            browser_download_url: 'https://example.com/HealthHub-v7.2.0-android.apk',
          },
          {
            name: 'HealthHub-v7.2.0-pc-portable.zip',
            browser_download_url: 'https://example.com/HealthHub-v7.2.0-pc-portable.zip',
          },
        ],
      },
      '7.1.0'
    );

    expect(info.tagName).toBe('v7.2.0');
    expect(info.versionName).toBe('7.2.0');
    expect(info.isUpdateAvailable).toBe(true);
    expect(info.apkFileName).toBe('HealthHub-v7.2.0-android.apk');
    expect(info.pcZipFileName).toBe('HealthHub-v7.2.0-pc-portable.zip');
  });

  it('validates allowed GitHub Release ZIP URLs for desktop self-update', () => {
    expect(
      isAllowedDesktopOtaZipUrl(
        'https://github.com/pasitpattha-hue/HealthHub/releases/download/v7.5.0/HealthHub-v7.5.0-pc-portable.zip'
      )
    ).toBe(true);
    expect(
      isAllowedDesktopOtaZipUrl(
        'http://github.com/pasitpattha-hue/HealthHub/releases/download/v7.5.0/HealthHub-v7.5.0-pc-portable.zip'
      )
    ).toBe(false);
    expect(
      isAllowedDesktopOtaZipUrl(
        'https://evil.example.com/pasitpattha-hue/HealthHub/releases/download/v7.5.0/HealthHub-v7.5.0-pc-portable.zip'
      )
    ).toBe(false);
    expect(
      isAllowedDesktopOtaZipUrl(
        'https://github.com/pasitpattha-hue/HealthHub/releases/download/v7.5.0/HealthHub-v7.5.0-android.apk'
      )
    ).toBe(false);
    expect(
      isAllowedDesktopOtaZipUrl(
        'https://github.com/pasitpattha-hue/HealthHub/releases/download/../evil.zip'
      )
    ).toBe(false);
  });
});

describe('googleSheetsDirectSync & Drive auto-restore', () => {
  afterEach(() => {
    resetGeminiKeyMemoryForTests();
    delete (window as { HealthHubDesktop?: unknown }).HealthHubDesktop;
    vi.unstubAllGlobals();
  });

  it('serializes and parses healthhub-config.json payload cleanly', () => {
    const raw = buildDriveConfigPayload({
      schemaVersion: 1,
      spreadsheetId: '1DemoHealthHubSheet123',
      gasUrl: 'https://script.google.com/macros/s/AKfycbDemo123/exec',
      activeYear: 2026,
      updatedAt: '2026-12-13T14:00:00Z',
      updatedBy: 'desktop',
      stravaClientId: '123456',
      stravaClientSecret: 'demo_secret',
      stravaRefreshToken: 'demo_refresh',
      stravaAthleteName: 'Alex Runner',
    });
    const parsed = parseDriveConfigPayload(raw);
    expect(parsed?.spreadsheetId).toBe('1DemoHealthHubSheet123');
    expect(parsed?.gasUrl).toBe('https://script.google.com/macros/s/AKfycbDemo123/exec');
    expect(parsed?.updatedBy).toBe('desktop');
    expect(parsed?.stravaClientId).toBe('123456');
    expect(parsed?.stravaClientSecret).toBe('demo_secret');
    expect(parsed?.stravaRefreshToken).toBe('demo_refresh');
    expect(parsed?.stravaAthleteName).toBe('Alex Runner');
    expect(parseDriveConfigPayload('not json')).toBeNull();
  });

  it('parses batchGet ranges and converts into ParsedGvizTable compatible with parsers', () => {
    const parsed = parseBatchGetValueRanges({
      valueRanges: [
        {
          range: `'${SHEET_NAMES.nutrition}'!A1:K2`,
          values: [
            ['Date', 'Meal', 'Menu', 'Calories', 'Protein', 'Carbs', 'Fat', 'Sugar', 'Fiber', 'Sodium', 'หมายเหตุ'],
            ['13/12/2026', 'มื้อเช้า', 'ไข่ต้ม 2 ฟอง', '150', '13', '1', '10', '0', '0', '140', '-'],
          ],
        },
        {
          range: `'${SHEET_NAMES.workout}'!A1:T1`,
        },
      ],
    });
    const table = sheetValuesToParsedGvizTable(parsed[SHEET_NAMES.nutrition]);
    const meals = parseNutritionData(table.rows, table.cols);
    expect(meals).toHaveLength(1);
    expect(meals[0]?.menu).toBe('ไข่ต้ม 2 ฟอง');
    expect(meals[0]?.calories).toBe(150);
    expect(parsed[SHEET_NAMES.workout]).toEqual([]);
  });

  it('auto-restores spreadsheetId from appDataFolder and pulls tabs via Sheets API v4', async () => {
    const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = typeof input === 'string' ? input : input.toString();
      const method = (init?.method || 'GET').toUpperCase();

      if (url.includes('spaces=appDataFolder') && method === 'GET') {
        return new Response(JSON.stringify({ files: [{ id: 'cfg_hh_1' }] }), { status: 200 });
      }
      if (url.includes('/drive/v3/files/cfg_hh_1?alt=media') && method === 'GET') {
        return new Response(
          JSON.stringify({
            schemaVersion: 1,
            spreadsheetId: '1RestoredHealthHubSheetId',
            gasUrl: 'https://script.google.com/macros/s/AKfycbRestoredHH/exec',
            activeYear: 2026,
            updatedAt: '2026-12-13T12:00:00Z',
            updatedBy: 'android',
            geminiApiKey: 'AIzaSyDriveSynced9999',
          }),
          { status: 200 }
        );
      }
      if (url.includes('sheets.googleapis.com/v4/spreadsheets/1RestoredHealthHubSheetId?fields=')) {
        return new Response(
          JSON.stringify({
            spreadsheetId: '1RestoredHealthHubSheetId',
            sheets: [{ properties: { title: SHEET_NAMES.nutrition } }],
          }),
          { status: 200 }
        );
      }
      if (url.includes('/values:batchGet')) {
        return new Response(
          JSON.stringify({
            valueRanges: [
              {
                range: `'${SHEET_NAMES.nutrition}'!A1:K2`,
                values: [
                  ['Date', 'Meal', 'Menu', 'Calories', 'Protein', 'Carbs', 'Fat', 'Sugar', 'Fiber', 'Sodium', 'หมายเหตุ'],
                  ['13/12/2026', 'มื้อเย็น', 'ปลาแซลมอนย่าง', '480', '38', '12', '28', '1', '2', '420', '-'],
                ],
              },
            ],
          }),
          { status: 200 }
        );
      }
      if (url.includes('/upload/drive/v3/files/cfg_hh_1?uploadType=media') && method === 'PATCH') {
        return new Response(JSON.stringify({ id: 'cfg_hh_1' }), { status: 200 });
      }
      return new Response('Unexpected URL: ' + url, { status: 500 });
    });

    installMemoryStorage();
    const privStore: Record<string, unknown> = {};
    window.HealthHubDesktop = {
      isElectron: true,
      readPrivateAuth: async () => ({ ...privStore }),
      writePrivateAuth: async (patch) => {
        Object.assign(privStore, patch);
        return { ...privStore };
      },
    };
    vi.stubGlobal('fetch', fetchMock);

    const res = await syncHealthHubViaDirectDrive({
      accessToken: 'ya29.mock-token',
      spreadsheetId: 'YOUR_GOOGLE_SPREADSHEET_ID',
      gasUrl: '',
      activeYear: 2026,
      preferDriveRestore: true,
    });

    expect(res.spreadsheetId).toBe('1RestoredHealthHubSheetId');
    expect(res.discoveredGasUrl).toBe('https://script.google.com/macros/s/AKfycbRestoredHH/exec');
    expect(getGeminiApiKey()).toBe('AIzaSyDriveSynced9999');
    expect(privStore.geminiApiKey).toBe('AIzaSyDriveSynced9999');
    expect(localStorage.getItem('healthhub_gemini_api_key_v1')).toBeNull();

    // 1-pass check: appDataFolder list + media read must each only run ONCE per sync
    const appDataListCalls = fetchMock.mock.calls.filter(([u]) => String(u).includes('spaces=appDataFolder'));
    expect(appDataListCalls).toHaveLength(1);

    const nutritionTable = res.tablesByTab[SHEET_NAMES.nutrition];
    expect(nutritionTable).toBeDefined();
    const meals = parseNutritionData(nutritionTable!.rows, nutritionTable!.cols);
    expect(meals).toHaveLength(1);
    expect(meals[0]?.menu).toBe('ปลาแซลมอนย่าง');
  });

  it('deletes matching meal rows via Sheets batchUpdate deleteDimension and handles offline tombstone queue', async () => {
    installMemoryStorage();
    const deletePayloads: Array<Record<string, unknown>> = [];
    const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = typeof input === 'string' ? input : input.toString();
      const method = (init?.method || 'GET').toUpperCase();
      if (url.includes('fields=sheets.properties(sheetId,title)') && method === 'GET') {
        return new Response(
          JSON.stringify({
            sheets: [{ properties: { sheetId: 42, title: SHEET_NAMES.nutrition } }],
          }),
          { status: 200 }
        );
      }
      if (url.includes('/values/') && method === 'GET') {
        return new Response(
          JSON.stringify({
            values: [
              ['Date', 'Meal', 'Menu', 'Calories'],
              ['22/12/2026', 'มื้อเช้า', 'ไข่ต้ม 2 ฟอง', '150'],
              ['2026-12-22', 'มื้อเย็น', 'ไข่ต้ม 2 ฟอง', '150'],
            ],
          }),
          { status: 200 }
        );
      }
      if (url.includes(':batchUpdate') && method === 'POST') {
        deletePayloads.push(JSON.parse(String(init?.body || '{}')) as Record<string, unknown>);
        return new Response(JSON.stringify({ replies: [{}] }), { status: 200 });
      }
      return new Response('{}', { status: 404 });
    });
    vi.stubGlobal('fetch', fetchMock);

    const meal = {
      date: '22/12/2026',
      mealType: 'มื้อเย็น',
      menu: 'ไข่ต้ม 2 ฟอง',
      calories: 150,
      protein: 13,
      carbs: 1,
      fat: 10,
      sugar: 0,
      fiber: 0,
      sodium: 140,
      note: '-',
      micros: {},
    };

    const res = await deleteMealViaSheetsApi('ya29.mock', '1SheetId123', meal);
    expect(res).toBe('deleted');
    expect(deletePayloads).toHaveLength(1);
    const req = (deletePayloads[0].requests as Array<{ deleteDimension: { range: Record<string, unknown> } }>)[0];
    expect(req.deleteDimension.range).toEqual({
      sheetId: 42,
      dimension: 'ROWS',
      startIndex: 2,
      endIndex: 3,
    });

    // Offline tombstone queue deduplicates exact count & flushes on sync
    const key = buildMealDeleteKey(meal);
    enqueuePendingSheetDelete({
      tabName: SHEET_NAMES.nutrition,
      key,
      dateIso: '2026-12-22',
      mealType: 'มื้อเย็น',
      menu: meal.menu,
      calories: 150,
    });
    expect(loadPendingSheetDeletes()).toHaveLength(1);
    const kept = filterPendingDeletedMeals([meal, { ...meal, mealType: 'มื้อเช้า' }]);
    expect(kept).toHaveLength(1);

    await flushPendingSheetDeletesViaSheetsApi('ya29.mock', '1SheetId123');
    expect(loadPendingSheetDeletes()).toHaveLength(0);
    expect(deletePayloads).toHaveLength(2);

    // Re-enqueue & consumeOne
    enqueuePendingSheetDelete({ tabName: SHEET_NAMES.nutrition, key, dateIso: '2026-12-22', menu: meal.menu, calories: 150 });
    consumePendingSheetDelete(SHEET_NAMES.nutrition, key);
    expect(loadPendingSheetDeletes()).toHaveLength(0);
  });
});
