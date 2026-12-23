import type { MealEntry, RawSheetRow } from '../types/health';
import { DEFAULT_SPREADSHEET_ID, SHEET_NAMES } from '../utils/constants';
import { isPlaceholderGasUrl } from '../utils/format';
import type { ParsedGvizTable } from '../utils/parsers';
import {
  getGeminiApiKey,
  getGeminiModel,
  saveGeminiApiKey,
  setGeminiModel,
} from './geminiCurveCoach';

export const HEALTHHUB_DRIVE_CONFIG_FILENAME = 'healthhub-config.json';
export const HEALTHHUB_DRIVE_FOLDER_NAME = 'HealthHub';

export const HEALTHHUB_THIRTEEN_TABS: string[] = [
  SHEET_NAMES.dashboard,
  SHEET_NAMES.nutrition,
  SHEET_NAMES.workout,
  SHEET_NAMES.bodycomp,
  SHEET_NAMES.sleep,
  SHEET_NAMES.gym,
  SHEET_NAMES.weeklyPlan,
  SHEET_NAMES.medicalVisits,
  SHEET_NAMES.medications,
  SHEET_NAMES.vaccines,
  SHEET_NAMES.labResults,
  SHEET_NAMES.iceProfile,
  SHEET_NAMES.hubOutbox,
  SHEET_NAMES.upcomingObligations,
];

const NUTRITION_HEADER_ROW = [
  'Date',
  'Meal',
  'Menu',
  'Calories',
  'Protein',
  'Carbs',
  'Fat',
  'Sugar',
  'Fiber',
  'Sodium',
  'หมายเหตุ',
];

export interface HealthHubDriveAppConfig {
  schemaVersion: number;
  spreadsheetId: string;
  gasUrl: string;
  activeYear: number;
  updatedAt: string;
  updatedBy: string;
  geminiApiKey?: string;
  geminiModel?: string;
  googleClientId?: string;
  githubReadToken?: string;
  stravaClientId?: string;
  stravaClientSecret?: string;
  stravaRefreshToken?: string;
  stravaAthleteName?: string;
}

export class GoogleAuthExpiredError extends Error {
  constructor(message = 'สิทธิ์เข้าถึง Gmail หมดอายุ กรุณาเข้าสู่ระบบใหม่อีกครั้ง') {
    super(message);
    this.name = 'GoogleAuthExpiredError';
  }
}

export function buildDriveConfigPayload(config: HealthHubDriveAppConfig): string {
  return JSON.stringify(config, null, 2);
}

export function parseDriveConfigPayload(raw: string): HealthHubDriveAppConfig | null {
  const trimmed = raw.trim();
  if (!trimmed) return null;
  try {
    const obj = JSON.parse(trimmed) as Partial<HealthHubDriveAppConfig>;
    if (!obj || typeof obj !== 'object') return null;
    return {
      schemaVersion: typeof obj.schemaVersion === 'number' ? obj.schemaVersion : 1,
      spreadsheetId: typeof obj.spreadsheetId === 'string' ? obj.spreadsheetId.trim() : '',
      gasUrl: typeof obj.gasUrl === 'string' ? obj.gasUrl.trim() : '',
      activeYear: typeof obj.activeYear === 'number' ? obj.activeYear : 2026,
      updatedAt: typeof obj.updatedAt === 'string' ? obj.updatedAt.trim() : '',
      updatedBy: typeof obj.updatedBy === 'string' ? obj.updatedBy.trim() : '',
      ...(typeof obj.geminiApiKey === 'string' && obj.geminiApiKey.trim()
        ? { geminiApiKey: obj.geminiApiKey.trim() }
        : {}),
      ...(typeof obj.geminiModel === 'string' && obj.geminiModel.trim()
        ? { geminiModel: obj.geminiModel.trim() }
        : {}),
      ...(typeof obj.googleClientId === 'string' && obj.googleClientId.trim()
        ? { googleClientId: obj.googleClientId.trim() }
        : {}),
      ...(typeof obj.githubReadToken === 'string' && obj.githubReadToken.trim()
        ? { githubReadToken: obj.githubReadToken.trim() }
        : {}),
      ...(typeof obj.stravaClientId === 'string' && obj.stravaClientId.trim()
        ? { stravaClientId: obj.stravaClientId.trim() }
        : {}),
      ...(typeof obj.stravaClientSecret === 'string' && obj.stravaClientSecret.trim()
        ? { stravaClientSecret: obj.stravaClientSecret.trim() }
        : {}),
      ...(typeof obj.stravaRefreshToken === 'string' && obj.stravaRefreshToken.trim()
        ? { stravaRefreshToken: obj.stravaRefreshToken.trim() }
        : {}),
      ...(typeof obj.stravaAthleteName === 'string' && obj.stravaAthleteName.trim()
        ? { stravaAthleteName: obj.stravaAthleteName.trim() }
        : {}),
    };
  } catch {
    return null;
  }
}

export function parseBatchGetValueRanges(rawJson: {
  valueRanges?: Array<{ range?: string; values?: unknown[][] }>;
}): Record<string, string[][]> {
  const out: Record<string, string[][]> = {};
  const list = rawJson.valueRanges;
  if (!Array.isArray(list)) return out;

  for (const item of list) {
    const rawRange = typeof item.range === 'string' ? item.range : '';
    const bangIdx = rawRange.indexOf('!');
    let title = (bangIdx >= 0 ? rawRange.slice(0, bangIdx) : rawRange).trim();
    if (title.startsWith("'") && title.endsWith("'") && title.length >= 2) {
      title = title.slice(1, -1).replace(/''/g, "'");
    }
    if (!title) continue;
    if (!Array.isArray(item.values)) {
      out[title] = [];
      continue;
    }
    out[title] = item.values.map((row) =>
      Array.isArray(row)
        ? row.map((cell) => (cell === null || cell === undefined ? '' : String(cell)))
        : []
    );
  }
  return out;
}

export function sheetValuesToParsedGvizTable(values: string[][] | undefined): ParsedGvizTable {
  if (!values || values.length === 0) return { cols: [], rows: [] };
  const cols = (values[0] || []).map((c) => c.trim());
  const rows: RawSheetRow[] = values.slice(1).map((rawRow) => {
    const row: RawSheetRow = { _raw: [] };
    const len = Math.max(cols.length, rawRow.length);
    for (let i = 0; i < len; i += 1) {
      const colName = cols[i] || `col_${i}`;
      const val = rawRow[i] ?? '';
      row[colName] = val;
      row._raw.push(val);
    }
    return row;
  });
  return { cols, rows };
}

export function buildMealSheetRow(meal: MealEntry): Array<string | number> {
  const rawNote = (meal.note || '').trim() || '-';
  const safeNote =
    /^-?\d+(\.\d+)?$/.test(rawNote) && rawNote !== '-' ? `หมายเหตุ: ${rawNote}` : rawNote;
  return [
    meal.date,
    meal.mealType || 'มื้อหลัก',
    meal.menu,
    meal.calories || 0,
    meal.protein || 0,
    meal.carbs || 0,
    meal.fat || 0,
    meal.sugar || 0,
    meal.fiber || 0,
    meal.sodium || 0,
    safeNote,
  ];
}

function checkAuthStatus(res: Response, label: string): void {
  if (res.status === 401) {
    throw new GoogleAuthExpiredError(`สิทธิ์เข้าถึง Google หมดอายุ (${label}) กรุณาเข้าสู่ระบบ Gmail ใหม่อีกครั้ง`);
  }
}

export async function readDriveAppConfig(
  accessToken: string
): Promise<{ fileId: string; config: HealthHubDriveAppConfig } | null> {
  const q = encodeURIComponent(`name = '${HEALTHHUB_DRIVE_CONFIG_FILENAME}' and trashed = false`);
  const listUrl = `https://www.googleapis.com/drive/v3/files?spaces=appDataFolder&q=${q}&orderBy=modifiedTime%20desc&pageSize=1&fields=files(id,name,modifiedTime)`;
  const listRes = await fetch(listUrl, {
    headers: { Authorization: `Bearer ${accessToken}` },
  });
  checkAuthStatus(listRes, 'appDataFolder list');
  if (!listRes.ok) return null;

  const listJson = (await listRes.json()) as { files?: Array<{ id?: string }> };
  const fileId = listJson.files?.[0]?.id?.trim() || '';
  if (!fileId) return null;

  const mediaRes = await fetch(
    `https://www.googleapis.com/drive/v3/files/${encodeURIComponent(fileId)}?alt=media`,
    { headers: { Authorization: `Bearer ${accessToken}` } }
  );
  checkAuthStatus(mediaRes, 'appDataFolder read');
  if (!mediaRes.ok) return null;

  const parsed = parseDriveConfigPayload(await mediaRes.text());
  if (!parsed) return null;
  return { fileId, config: parsed };
}

export async function saveDriveAppConfig(
  accessToken: string,
  config: HealthHubDriveAppConfig,
  knownFileId?: string | null
): Promise<boolean> {
  const payload = buildDriveConfigPayload(config);
  let existingId = typeof knownFileId === 'string' ? knownFileId : '';
  if (knownFileId === undefined) {
    try {
      existingId = (await readDriveAppConfig(accessToken))?.fileId || '';
    } catch (err) {
      if (err instanceof GoogleAuthExpiredError) throw err;
    }
  }

  if (existingId) {
    const patchRes = await fetch(
      `https://www.googleapis.com/upload/drive/v3/files/${encodeURIComponent(existingId)}?uploadType=media&fields=id`,
      {
        method: 'PATCH',
        headers: {
          Authorization: `Bearer ${accessToken}`,
          'Content-Type': 'application/json; charset=utf-8',
        },
        body: payload,
      }
    );
    checkAuthStatus(patchRes, 'appDataFolder patch');
    return patchRes.ok;
  }

  const boundary = `healthhub_cfg_${Date.now()}_${Math.random().toString(16).slice(2)}`;
  const metadata = JSON.stringify({
    name: HEALTHHUB_DRIVE_CONFIG_FILENAME,
    parents: ['appDataFolder'],
  });
  const multipartBody = [
    `--${boundary}`,
    'Content-Type: application/json; charset=UTF-8',
    '',
    metadata,
    `--${boundary}`,
    'Content-Type: application/json; charset=UTF-8',
    '',
    payload,
    `--${boundary}--`,
    '',
  ].join('\r\n');

  const createRes = await fetch(
    'https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id',
    {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${accessToken}`,
        'Content-Type': `multipart/related; boundary=${boundary}`,
      },
      body: multipartBody,
    }
  );
  checkAuthStatus(createRes, 'appDataFolder create');
  return createRes.ok;
}

export async function findHealthHubWorkbookInDrive(
  accessToken: string,
  year: number
): Promise<string | null> {
  const queries = [
    `name = '${year}_HealthHub' and mimeType = 'application/vnd.google-apps.spreadsheet' and trashed = false`,
    `name contains '_HealthHub' and mimeType = 'application/vnd.google-apps.spreadsheet' and trashed = false`,
  ];
  for (const qRaw of queries) {
    const q = encodeURIComponent(qRaw);
    const url = `https://www.googleapis.com/drive/v3/files?spaces=drive&q=${q}&orderBy=modifiedTime%20desc&pageSize=5&fields=files(id,name,modifiedTime)`;
    const res = await fetch(url, {
      headers: { Authorization: `Bearer ${accessToken}` },
    });
    checkAuthStatus(res, 'Drive search');
    if (!res.ok) continue;
    const json = (await res.json()) as { files?: Array<{ id?: string }> };
    const id = json.files?.[0]?.id?.trim() || '';
    if (id) return id;
  }
  return null;
}

async function findOrCreateHealthHubFolder(accessToken: string): Promise<string | null> {
  const q = encodeURIComponent(
    `name = '${HEALTHHUB_DRIVE_FOLDER_NAME}' and mimeType = 'application/vnd.google-apps.folder' and trashed = false`
  );
  const findRes = await fetch(
    `https://www.googleapis.com/drive/v3/files?spaces=drive&q=${q}&pageSize=1&fields=files(id,name)`,
    { headers: { Authorization: `Bearer ${accessToken}` } }
  );
  if (findRes.ok) {
    const json = (await findRes.json()) as { files?: Array<{ id?: string }> };
    const id = json.files?.[0]?.id?.trim() || '';
    if (id) return id;
  }
  const createRes = await fetch('https://www.googleapis.com/drive/v3/files?fields=id', {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${accessToken}`,
      'Content-Type': 'application/json; charset=utf-8',
    },
    body: JSON.stringify({
      name: HEALTHHUB_DRIVE_FOLDER_NAME,
      mimeType: 'application/vnd.google-apps.folder',
    }),
  });
  if (!createRes.ok) return null;
  const created = (await createRes.json()) as { id?: string };
  return created.id?.trim() || null;
}

export async function createHealthHubWorkbookInDrive(
  accessToken: string,
  year: number
): Promise<string | null> {
  const createRes = await fetch('https://sheets.googleapis.com/v4/spreadsheets?fields=spreadsheetId', {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${accessToken}`,
      'Content-Type': 'application/json; charset=utf-8',
    },
    body: JSON.stringify({
      properties: { title: `${year}_HealthHub` },
      sheets: HEALTHHUB_THIRTEEN_TABS.map((title) => ({ properties: { title } })),
    }),
  });
  checkAuthStatus(createRes, 'Sheets create');
  if (!createRes.ok) return null;

  const created = (await createRes.json()) as { spreadsheetId?: string };
  const spreadsheetId = created.spreadsheetId?.trim() || '';
  if (!spreadsheetId) return null;

  // Seed default NUTRITION header row so newly created sheets parse cleanly
  try {
    await fetch(
      `https://sheets.googleapis.com/v4/spreadsheets/${encodeURIComponent(spreadsheetId)}/values:batchUpdate`,
      {
        method: 'POST',
        headers: {
          Authorization: `Bearer ${accessToken}`,
          'Content-Type': 'application/json; charset=utf-8',
        },
        body: JSON.stringify({
          valueInputOption: 'RAW',
          data: [
            {
              range: `'${SHEET_NAMES.nutrition}'!A1`,
              majorDimension: 'ROWS',
              values: [NUTRITION_HEADER_ROW],
            },
          ],
        }),
      }
    );
  } catch {
    // ignore header seed errors
  }

  // Best-effort move into /HealthHub folder
  try {
    const folderId = await findOrCreateHealthHubFolder(accessToken);
    if (folderId) {
      const metaRes = await fetch(
        `https://www.googleapis.com/drive/v3/files/${encodeURIComponent(spreadsheetId)}?fields=parents`,
        { headers: { Authorization: `Bearer ${accessToken}` } }
      );
      let prevParents = '';
      if (metaRes.ok) {
        const metaJson = (await metaRes.json()) as { parents?: string[] };
        prevParents = Array.isArray(metaJson.parents) ? metaJson.parents.join(',') : '';
      }
      const removeParam = prevParents ? `&removeParents=${encodeURIComponent(prevParents)}` : '';
      await fetch(
        `https://www.googleapis.com/drive/v3/files/${encodeURIComponent(spreadsheetId)}?addParents=${encodeURIComponent(folderId)}${removeParam}&fields=id`,
        {
          method: 'PATCH',
          headers: {
            Authorization: `Bearer ${accessToken}`,
            'Content-Type': 'application/json; charset=utf-8',
          },
          body: '{}',
        }
      );
    }
  } catch {
    // ignore folder move failures
  }

  return spreadsheetId;
}

export async function pullHealthHubTabsViaSheetsApi(
  accessToken: string,
  spreadsheetId: string
): Promise<{ existingTitles: Set<string>; tablesByTab: Record<string, ParsedGvizTable> } | null> {
  const metaRes = await fetch(
    `https://sheets.googleapis.com/v4/spreadsheets/${encodeURIComponent(
      spreadsheetId
    )}?fields=spreadsheetId,sheets.properties.title`,
    { headers: { Authorization: `Bearer ${accessToken}` } }
  );
  checkAuthStatus(metaRes, 'Sheets metadata');
  if (metaRes.status === 404) return null;
  if (!metaRes.ok) {
    throw new Error(`Google Sheets API HTTP ${metaRes.status}`);
  }

  const metaJson = (await metaRes.json()) as {
    sheets?: Array<{ properties?: { title?: string } }>;
  };
  const existingTitles = new Set<string>();
  for (const s of metaJson.sheets ?? []) {
    const title = s.properties?.title?.trim();
    if (title) existingTitles.add(title);
  }

  const targetTabs = HEALTHHUB_THIRTEEN_TABS.filter((tab) => existingTitles.has(tab));
  if (targetTabs.length === 0) {
    return { existingTitles, tablesByTab: {} };
  }

  const rangesQuery = targetTabs.map((tab) => `ranges=${encodeURIComponent(`'${tab}'`)}`).join('&');
  const batchRes = await fetch(
    `https://sheets.googleapis.com/v4/spreadsheets/${encodeURIComponent(
      spreadsheetId
    )}/values:batchGet?${rangesQuery}&valueRenderOption=UNFORMATTED_VALUE&dateTimeRenderOption=FORMATTED_STRING`,
    { headers: { Authorization: `Bearer ${accessToken}` } }
  );
  checkAuthStatus(batchRes, 'Sheets batchGet');
  if (!batchRes.ok) {
    throw new Error(`Google Sheets batchGet HTTP ${batchRes.status}`);
  }

  const batchJson = (await batchRes.json()) as {
    valueRanges?: Array<{ range?: string; values?: unknown[][] }>;
  };
  const rawTabs = parseBatchGetValueRanges(batchJson);
  const tablesByTab: Record<string, ParsedGvizTable> = {};
  for (const tab of targetTabs) {
    tablesByTab[tab] = sheetValuesToParsedGvizTable(rawTabs[tab]);
  }
  return { existingTitles, tablesByTab };
}

export async function appendMealViaSheetsApi(
  accessToken: string,
  spreadsheetId: string,
  meal: MealEntry
): Promise<boolean> {
  const tabName = SHEET_NAMES.nutrition;
  const encodedId = encodeURIComponent(spreadsheetId);

  const metaRes = await fetch(
    `https://sheets.googleapis.com/v4/spreadsheets/${encodedId}?fields=sheets.properties.title`,
    { headers: { Authorization: `Bearer ${accessToken}` } }
  );
  checkAuthStatus(metaRes, 'Sheets metadata');
  if (!metaRes.ok) return false;

  const metaJson = (await metaRes.json()) as {
    sheets?: Array<{ properties?: { title?: string } }>;
  };
  const existingTitles = new Set<string>(
    (metaJson.sheets ?? []).map((s) => s.properties?.title?.trim() || '').filter(Boolean)
  );

  if (!existingTitles.has(tabName)) {
    const addRes = await fetch(`https://sheets.googleapis.com/v4/spreadsheets/${encodedId}:batchUpdate`, {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${accessToken}`,
        'Content-Type': 'application/json; charset=utf-8',
      },
      body: JSON.stringify({
        requests: [{ addSheet: { properties: { title: tabName } } }],
      }),
    });
    checkAuthStatus(addRes, 'Sheets addSheet');
    if (!addRes.ok) return false;
  }

  const checkRes = await fetch(
    `https://sheets.googleapis.com/v4/spreadsheets/${encodedId}/values/${encodeURIComponent(`'${tabName}'!A1:A1`)}`,
    { headers: { Authorization: `Bearer ${accessToken}` } }
  );
  checkAuthStatus(checkRes, 'Sheets header check');
  let hasHeader = true;
  if (checkRes.ok) {
    const checkJson = (await checkRes.json()) as { values?: unknown[][] };
    hasHeader = (checkJson.values?.length ?? 0) > 0;
  }

  const rows: Array<Array<string | number>> = [];
  if (!hasHeader) rows.push(NUTRITION_HEADER_ROW);
  rows.push(buildMealSheetRow(meal));

  const appendRes = await fetch(
    `https://sheets.googleapis.com/v4/spreadsheets/${encodedId}/values/${encodeURIComponent(
      `'${tabName}'!A1`
    )}:append?valueInputOption=RAW&insertDataOption=INSERT_ROWS`,
    {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${accessToken}`,
        'Content-Type': 'application/json; charset=utf-8',
      },
      body: JSON.stringify({
        majorDimension: 'ROWS',
        values: rows,
      }),
    }
  );
  checkAuthStatus(appendRes, 'Sheets append');
  return appendRes.ok;
}

export interface DirectDriveSyncResult {
  spreadsheetId: string;
  discoveredGasUrl?: string;
  restoredActiveYear?: number;
  tablesByTab: Record<string, ParsedGvizTable>;
}

export async function syncHealthHubViaDirectDrive(params: {
  accessToken: string;
  spreadsheetId: string;
  gasUrl: string;
  activeYear: number;
  preferDriveRestore?: boolean;
}): Promise<DirectDriveSyncResult> {
  const { accessToken, gasUrl, preferDriveRestore } = params;
  let targetSheetId = params.spreadsheetId.trim();
  let targetGasUrl = gasUrl.trim();
  let targetYear = params.activeYear;

  const isPlaceholderSheet = !targetSheetId || targetSheetId === DEFAULT_SPREADSHEET_ID;
  const appCfg = await readDriveAppConfig(accessToken);
  if (appCfg?.config) {
    const cfgSheet = appCfg.config.spreadsheetId.trim();
    if (cfgSheet && cfgSheet !== DEFAULT_SPREADSHEET_ID && (preferDriveRestore || isPlaceholderSheet)) {
      targetSheetId = cfgSheet;
    }
    if (
      appCfg.config.gasUrl &&
      !isPlaceholderGasUrl(appCfg.config.gasUrl) &&
      (preferDriveRestore || isPlaceholderGasUrl(targetGasUrl))
    ) {
      targetGasUrl = appCfg.config.gasUrl;
    }
    if (appCfg.config.activeYear >= 2026 && preferDriveRestore) {
      targetYear = appCfg.config.activeYear;
    }
    try {
      if (
        appCfg.config.geminiApiKey &&
        (preferDriveRestore || !getGeminiApiKey())
      ) {
        saveGeminiApiKey(appCfg.config.geminiApiKey);
      }
      if (typeof localStorage !== 'undefined') {
        if (
          appCfg.config.geminiModel &&
          (preferDriveRestore || !localStorage.getItem('healthhub_gemini_model_v1'))
        ) {
          setGeminiModel(appCfg.config.geminiModel);
        }
        if (
          appCfg.config.googleClientId &&
          (preferDriveRestore || !localStorage.getItem('healthhub_google_client_id'))
        ) {
          localStorage.setItem('healthhub_google_client_id', appCfg.config.googleClientId);
        }
        if (
          appCfg.config.githubReadToken &&
          (preferDriveRestore || !localStorage.getItem('healthhub_github_token'))
        ) {
          localStorage.setItem('healthhub_github_token', appCfg.config.githubReadToken);
        }
        if (appCfg.config.stravaClientId && appCfg.config.stravaClientSecret && appCfg.config.stravaRefreshToken) {
          const existingRaw = localStorage.getItem('healthhub_strava_auth_v1');
          let existingRefresh = '';
          try {
            existingRefresh = existingRaw ? String(JSON.parse(existingRaw)?.refreshToken || '') : '';
          } catch {
            existingRefresh = '';
          }
          if (preferDriveRestore || !existingRefresh) {
            let prevObj: Record<string, unknown> = {};
            try {
              prevObj = existingRaw ? (JSON.parse(existingRaw) as Record<string, unknown>) : {};
            } catch {
              prevObj = {};
            }
            const nextStrava = {
              ...prevObj,
              clientId: appCfg.config.stravaClientId,
              clientSecret: appCfg.config.stravaClientSecret,
              refreshToken: appCfg.config.stravaRefreshToken,
              ...(appCfg.config.stravaAthleteName ? { athleteName: appCfg.config.stravaAthleteName } : {}),
            };
            localStorage.setItem('healthhub_strava_auth_v1', JSON.stringify(nextStrava));
            void window?.HealthHubDesktop?.writePrivateAuth?.({
              stravaClientId: appCfg.config.stravaClientId,
              stravaClientSecret: appCfg.config.stravaClientSecret,
              stravaRefreshToken: appCfg.config.stravaRefreshToken,
              ...(appCfg.config.stravaAthleteName ? { stravaAthleteName: appCfg.config.stravaAthleteName } : {}),
            });
          }
        }
      }
    } catch {
      // Ignore storage access errors
    }
  }

  if (!targetSheetId || targetSheetId === DEFAULT_SPREADSHEET_ID) {
    const foundId =
      (await findHealthHubWorkbookInDrive(accessToken, targetYear)) ||
      (await createHealthHubWorkbookInDrive(accessToken, targetYear));
    if (!foundId) {
      throw new Error(`ไม่สามารถค้นหาหรือสร้างไฟล์ ${targetYear}_HealthHub ใน Google Drive ได้`);
    }
    targetSheetId = foundId;
  }

  const pulled = await pullHealthHubTabsViaSheetsApi(accessToken, targetSheetId);
  if (!pulled) {
    throw new Error(`ไม่พบไฟล์ Google Sheet (${targetSheetId}) บน Drive`);
  }

  // Backup healthhub-config.json to appDataFolder (Auth-bound settings on Google Drive)
  try {
    const lsGet = (k: string) => {
      try {
        return typeof localStorage !== 'undefined' ? (localStorage.getItem(k) || '').trim() : '';
      } catch {
        return '';
      }
    };
    const geminiKey = getGeminiApiKey();
    const geminiModel = getGeminiModel();
    const googleClientId = lsGet('healthhub_google_client_id');
    const githubReadToken = lsGet('healthhub_github_token');
    let stravaObj: {
      clientId?: string;
      clientSecret?: string;
      refreshToken?: string;
      athleteName?: string;
    } = {};
    try {
      const rawStrava = lsGet('healthhub_strava_auth_v1');
      if (rawStrava) stravaObj = JSON.parse(rawStrava) as typeof stravaObj;
    } catch {
      stravaObj = {};
    }

    await saveDriveAppConfig(
      accessToken,
      {
        schemaVersion: 1,
        spreadsheetId: targetSheetId,
        gasUrl: targetGasUrl,
        activeYear: targetYear,
        updatedAt: new Date().toISOString(),
        updatedBy: 'desktop',
        ...(geminiKey ? { geminiApiKey: geminiKey } : {}),
        ...(geminiModel ? { geminiModel } : {}),
        ...(googleClientId ? { googleClientId } : {}),
        ...(githubReadToken ? { githubReadToken } : {}),
        ...(stravaObj.clientId?.trim() ? { stravaClientId: stravaObj.clientId.trim() } : {}),
        ...(stravaObj.clientSecret?.trim() ? { stravaClientSecret: stravaObj.clientSecret.trim() } : {}),
        ...(stravaObj.refreshToken?.trim() ? { stravaRefreshToken: stravaObj.refreshToken.trim() } : {}),
        ...(stravaObj.athleteName?.trim() ? { stravaAthleteName: stravaObj.athleteName.trim() } : {}),
      },
      appCfg ? appCfg.fileId : null
    );
  } catch {
    // non-fatal config backup error
  }

  return {
    spreadsheetId: targetSheetId,
    discoveredGasUrl: !isPlaceholderGasUrl(targetGasUrl) ? targetGasUrl : undefined,
    restoredActiveYear: targetYear,
    tablesByTab: pulled.tablesByTab,
  };
}

export async function backupStravaConfigToDrive(accessToken: string): Promise<boolean> {
  try {
    let rawStrava = '';
    if (typeof localStorage !== 'undefined') {
      rawStrava = (localStorage.getItem('healthhub_strava_auth_v1') || '').trim();
    }
    if (!rawStrava) return false;
    const strava = JSON.parse(rawStrava) as {
      clientId?: string;
      clientSecret?: string;
      refreshToken?: string;
      athleteName?: string;
    };
    if (!strava.clientId?.trim() || !strava.clientSecret?.trim() || !strava.refreshToken?.trim()) return false;
    const existing = await readDriveAppConfig(accessToken);
    const base: HealthHubDriveAppConfig = existing?.config ?? {
      schemaVersion: 1,
      spreadsheetId:
        (typeof localStorage !== 'undefined' && localStorage.getItem('healthhub_sheet_id')) || DEFAULT_SPREADSHEET_ID,
      gasUrl: (typeof localStorage !== 'undefined' && localStorage.getItem('healthhub_gas_url')) || '',
      activeYear: 2026,
      updatedAt: new Date().toISOString(),
      updatedBy: 'desktop',
    };
    return await saveDriveAppConfig(
      accessToken,
      {
        ...base,
        updatedAt: new Date().toISOString(),
        updatedBy: 'desktop',
        stravaClientId: strava.clientId.trim(),
        stravaClientSecret: strava.clientSecret.trim(),
        stravaRefreshToken: strava.refreshToken.trim(),
        ...(strava.athleteName?.trim() ? { stravaAthleteName: strava.athleteName.trim() } : {}),
      },
      existing ? existing.fileId : null
    );
  } catch {
    return false;
  }
}

export type SheetRowDeleteResult = 'deleted' | 'not_found' | 'failed';

export interface PendingSheetDelete {
  tabName: string;
  key: string;
  dateIso?: string;
  mealType?: string;
  menu?: string;
  calories?: number;
  recordId?: string;
  count: number;
}

export const PENDING_SHEET_DELETES_STORAGE_KEY = 'healthhub_pending_sheet_deletes_v1';

export function normalizeDateForMatch(raw: string): string {
  const clean = (raw || '').trim().replace(/^['"]|['"]$/g, '');
  if (!clean) return '';
  const datePart = clean.split(/[\sT]/)[0] || clean;
  const iso = /^(\d{4})-(\d{1,2})-(\d{1,2})$/.exec(datePart);
  if (iso) {
    let y = Number(iso[1]);
    if (y >= 2400 && y <= 2700) y -= 543;
    return `${y}-${String(Number(iso[2])).padStart(2, '0')}-${String(Number(iso[3])).padStart(2, '0')}`;
  }
  const slash = /^(\d{1,2})\/(\d{1,2})\/(\d{4})$/.exec(datePart);
  if (slash) {
    let y = Number(slash[3]);
    if (y >= 2400 && y <= 2700) y -= 543;
    return `${y}-${String(Number(slash[2])).padStart(2, '0')}-${String(Number(slash[1])).padStart(2, '0')}`;
  }
  return datePart;
}

export function normalizeMealNameForMatch(raw: string): string {
  return (raw || '').trim().toLowerCase().replace(/\s+/g, ' ');
}

export function buildMealDeleteKey(meal: Pick<MealEntry, 'date' | 'menu' | 'calories'>): string {
  const dateIso = normalizeDateForMatch(meal.date);
  const name = normalizeMealNameForMatch(meal.menu);
  const cal = Math.round(Number(meal.calories) || 0);
  return `${SHEET_NAMES.nutrition}|${dateIso}|${name}|${cal}`;
}

export function buildMedicalDeleteKey(tabName: string, recordId: string): string {
  return `${tabName}|${(recordId || '').trim().toLowerCase()}`;
}

export function loadPendingSheetDeletes(): PendingSheetDelete[] {
  if (typeof localStorage === 'undefined') return [];
  try {
    const raw = localStorage.getItem(PENDING_SHEET_DELETES_STORAGE_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    if (!Array.isArray(parsed)) return [];
    return parsed.filter(
      (x): x is PendingSheetDelete =>
        Boolean(x && typeof x.tabName === 'string' && typeof x.key === 'string' && typeof x.count === 'number' && x.count > 0)
    );
  } catch {
    return [];
  }
}

export function savePendingSheetDeletes(list: PendingSheetDelete[]): void {
  if (typeof localStorage === 'undefined') return;
  try {
    if (list.length === 0) localStorage.removeItem(PENDING_SHEET_DELETES_STORAGE_KEY);
    else localStorage.setItem(PENDING_SHEET_DELETES_STORAGE_KEY, JSON.stringify(list));
  } catch {
    // ignore quota errors
  }
}

export function enqueuePendingSheetDelete(item: Omit<PendingSheetDelete, 'count'> & { count?: number }): PendingSheetDelete[] {
  const list = loadPendingSheetDeletes();
  const addCount = Math.max(1, item.count ?? 1);
  const idx = list.findIndex((cur) => cur.tabName === item.tabName && cur.key === item.key);
  const next =
    idx >= 0
      ? list.map((cur, i) => (i === idx ? { ...cur, count: cur.count + addCount } : cur))
      : [...list, { ...item, count: addCount }];
  savePendingSheetDeletes(next);
  return next;
}

export function consumePendingSheetDelete(tabName: string, key: string): PendingSheetDelete[] {
  const list = loadPendingSheetDeletes();
  const idx = list.findIndex((cur) => cur.tabName === tabName && cur.key === key);
  if (idx < 0) return list;
  const cur = list[idx];
  const next =
    cur.count <= 1
      ? list.filter((_, i) => i !== idx)
      : list.map((entry, i) => (i === idx ? { ...entry, count: entry.count - 1 } : entry));
  savePendingSheetDeletes(next);
  return next;
}

export function filterPendingDeletedMeals(
  meals: MealEntry[],
  pending: PendingSheetDelete[] = loadPendingSheetDeletes()
): MealEntry[] {
  const remaining = new Map<string, number>();
  for (const item of pending) {
    if (item.tabName === SHEET_NAMES.nutrition && item.count > 0) {
      remaining.set(item.key, (remaining.get(item.key) || 0) + item.count);
    }
  }
  if (remaining.size === 0) return meals;
  const keep = Array.from({ length: meals.length }, () => true);
  for (let i = meals.length - 1; i >= 0; i -= 1) {
    const key = buildMealDeleteKey(meals[i]);
    const left = remaining.get(key) || 0;
    if (left > 0) {
      keep[i] = false;
      remaining.set(key, left - 1);
    }
  }
  return meals.filter((_, i) => keep[i]);
}

export function filterPendingDeletedById<T>(
  items: T[],
  tabName: string,
  getId: (item: T) => string,
  pending: PendingSheetDelete[] = loadPendingSheetDeletes()
): T[] {
  const blocked = new Set<string>();
  for (const item of pending) {
    if (item.tabName === tabName && item.count > 0 && item.recordId) {
      blocked.add(item.recordId.trim().toLowerCase());
    }
  }
  if (blocked.size === 0) return items;
  return items.filter((item) => !blocked.has((getId(item) || '').trim().toLowerCase()));
}

export function findMatchingNutritionRowIndex(
  rows: string[][],
  meal: { dateIso?: string; date?: string; menu: string; calories: number; mealType?: string }
): number {
  const targetDate = normalizeDateForMatch(meal.dateIso || meal.date || '');
  const targetName = normalizeMealNameForMatch(meal.menu);
  const targetCal = Math.round(Number(meal.calories) || 0);
  const targetType = (meal.mealType || '').trim().toLowerCase();
  let fallbackIdx = -1;

  for (let i = rows.length - 1; i >= 1; i -= 1) {
    const row = rows[i] || [];
    if (normalizeDateForMatch(String(row[0] ?? '')) !== targetDate) continue;
    if (normalizeMealNameForMatch(String(row[2] ?? '')) !== targetName) continue;
    const rawCal = String(row[3] ?? '').replace(/,/g, '').trim();
    const rowCal = rawCal ? Math.round(Number(rawCal)) : -1;
    if (rowCal !== targetCal) continue;
    const rowType = String(row[1] ?? '').trim().toLowerCase();
    if (targetType && rowType === targetType) return i;
    if (fallbackIdx < 0) fallbackIdx = i;
  }
  return fallbackIdx;
}

export function findMatchingIdRowIndex(rows: string[][], recordId: string): number {
  const target = (recordId || '').trim().toLowerCase();
  if (!target) return -1;
  for (let i = rows.length - 1; i >= 1; i -= 1) {
    const cell = String((rows[i] || [])[0] ?? '').trim().toLowerCase();
    if (cell === target) return i;
  }
  return -1;
}

export async function deleteMatchingRowViaSheetsApi(
  accessToken: string,
  spreadsheetId: string,
  tabName: string,
  matchRow: (rows: string[][]) => number
): Promise<SheetRowDeleteResult> {
  const encodedId = encodeURIComponent(spreadsheetId);
  const metaRes = await fetch(
    `https://sheets.googleapis.com/v4/spreadsheets/${encodedId}?fields=sheets.properties(sheetId,title)`,
    { headers: { Authorization: `Bearer ${accessToken}` } }
  );
  checkAuthStatus(metaRes, 'Sheets metadata (delete)');
  if (!metaRes.ok) return 'failed';
  const metaJson = (await metaRes.json()) as {
    sheets?: Array<{ properties?: { sheetId?: number; title?: string } }>;
  };
  const sheet = (metaJson.sheets ?? []).find((s) => s.properties?.title?.trim() === tabName);
  const sheetId = sheet?.properties?.sheetId;
  if (typeof sheetId !== 'number') return 'not_found';

  const valRes = await fetch(
    `https://sheets.googleapis.com/v4/spreadsheets/${encodedId}/values/${encodeURIComponent(
      `'${tabName}'`
    )}?valueRenderOption=FORMATTED_VALUE`,
    { headers: { Authorization: `Bearer ${accessToken}` } }
  );
  checkAuthStatus(valRes, 'Sheets read (delete)');
  if (!valRes.ok) return 'failed';
  const valJson = (await valRes.json()) as { values?: unknown[][] };
  const rows = (valJson.values ?? []).map((r) => (Array.isArray(r) ? r.map((c) => String(c ?? '')) : []));
  const rowIndex = matchRow(rows);
  if (rowIndex < 1) return 'not_found';

  const delRes = await fetch(`https://sheets.googleapis.com/v4/spreadsheets/${encodedId}:batchUpdate`, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${accessToken}`,
      'Content-Type': 'application/json; charset=utf-8',
    },
    body: JSON.stringify({
      requests: [
        {
          deleteDimension: {
            range: {
              sheetId,
              dimension: 'ROWS',
              startIndex: rowIndex,
              endIndex: rowIndex + 1,
            },
          },
        },
      ],
    }),
  });
  checkAuthStatus(delRes, 'Sheets deleteDimension');
  return delRes.ok ? 'deleted' : 'failed';
}

export async function deleteMealViaSheetsApi(
  accessToken: string,
  spreadsheetId: string,
  meal: Pick<MealEntry, 'date' | 'menu' | 'calories' | 'mealType'>
): Promise<SheetRowDeleteResult> {
  return deleteMatchingRowViaSheetsApi(accessToken, spreadsheetId, SHEET_NAMES.nutrition, (rows) =>
    findMatchingNutritionRowIndex(rows, meal)
  );
}

export async function deleteMedicalRecordViaSheetsApi(
  accessToken: string,
  spreadsheetId: string,
  tabName: string,
  recordId: string
): Promise<SheetRowDeleteResult> {
  return deleteMatchingRowViaSheetsApi(accessToken, spreadsheetId, tabName, (rows) =>
    findMatchingIdRowIndex(rows, recordId)
  );
}

export async function flushPendingSheetDeletesViaSheetsApi(
  accessToken: string,
  spreadsheetId: string
): Promise<void> {
  if (!spreadsheetId || spreadsheetId === DEFAULT_SPREADSHEET_ID) return;
  const current = loadPendingSheetDeletes();
  if (current.length === 0) return;

  const remaining: PendingSheetDelete[] = [];
  for (const item of current) {
    let left = Math.max(1, item.count);
    while (left > 0) {
      let res: SheetRowDeleteResult = 'failed';
      try {
        res =
          item.tabName === SHEET_NAMES.nutrition
            ? await deleteMealViaSheetsApi(accessToken, spreadsheetId, {
                date: item.dateIso || '',
                menu: item.menu || '',
                calories: item.calories || 0,
                mealType: item.mealType || '',
              })
            : await deleteMedicalRecordViaSheetsApi(accessToken, spreadsheetId, item.tabName, item.recordId || '');
      } catch (err) {
        if (err instanceof GoogleAuthExpiredError) throw err;
        res = 'failed';
      }
      if (res === 'failed') break;
      left -= 1;
    }
    if (left > 0) {
      remaining.push({ ...item, count: left });
    }
  }
  savePendingSheetDeletes(remaining);
}
