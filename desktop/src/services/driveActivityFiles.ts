import type { ActivityFileFormat, DriveActivityFile } from '../types/health';
import { ACTIVITY_ERROR_MESSAGES_TH } from '../utils/activity';
import { GoogleAuthExpiredError } from './googleSheetsDirectSync';

export const HEALTH_SYNC_FOLDER_NAME = 'Health Sync Activities';
export const HS_FOLDER_ID_KEY = 'healthhub_hs_activity_folder_v1';
export const HS_FOLDER_NAME_KEY = 'healthhub_hs_activity_folder_name_v1';
export const MAX_ACTIVITY_DOWNLOAD_BYTES = 50 * 1024 * 1024;

const DRIVE_FILES = 'https://www.googleapis.com/drive/v3/files';

export class DriveInsufficientPermissionError extends Error {
  constructor() {
    super('บัญชี Gmail นี้ยังไม่ได้อนุญาตสิทธิ์อ่าน Google Drive กรุณาเข้าสู่ระบบใหม่');
    this.name = 'DriveInsufficientPermissionError';
  }
}
export class DriveFileNotFoundError extends Error {
  constructor() {
    super('ไม่พบไฟล์นี้บน Google Drive (อาจถูกลบแล้ว) กรุณารีเฟรชรายการ');
    this.name = 'DriveFileNotFoundError';
  }
}
export class DriveOfflineError extends Error {
  constructor() {
    super('เชื่อมต่อ Google Drive ไม่ได้ ตรวจสอบอินเทอร์เน็ตแล้วลองใหม่');
    this.name = 'DriveOfflineError';
  }
}
export class DriveFileTooLargeError extends Error {
  constructor() {
    super('ไฟล์ใหญ่เกิน 50 MB');
    this.name = 'DriveFileTooLargeError';
  }
}

export interface DriveRequestOptions {
  /** delay before the single retry on 429/5xx (default 1500 ms) */
  retryDelayMs?: number;
  signal?: AbortSignal;
}

function readLs(key: string): string {
  try {
    return localStorage.getItem(key) ?? '';
  } catch {
    return '';
  }
}

export function getHealthSyncFolderName(): string {
  return readLs(HS_FOLDER_NAME_KEY).trim() || HEALTH_SYNC_FOLDER_NAME;
}

/** Saving a new name (or clearing) invalidates the cached folder ID. */
export function setHealthSyncFolderName(name: string): void {
  try {
    const trimmed = name.trim();
    if (!trimmed || trimmed === HEALTH_SYNC_FOLDER_NAME) localStorage.removeItem(HS_FOLDER_NAME_KEY);
    else localStorage.setItem(HS_FOLDER_NAME_KEY, trimmed);
    localStorage.removeItem(HS_FOLDER_ID_KEY);
  } catch {
    /* storage unavailable: ignore */
  }
}

export function classifyActivityName(name: string): { format: ActivityFileFormat; gzipped: boolean } | null {
  const n = name.toLowerCase();
  if (n.endsWith('.fit.gz')) return { format: 'fit', gzipped: true };
  if (n.endsWith('.tcx.gz')) return { format: 'tcx', gzipped: true };
  if (n.endsWith('.gpx.gz')) return { format: 'gpx', gzipped: true };
  if (n.endsWith('.fit')) return { format: 'fit', gzipped: false };
  if (n.endsWith('.tcx')) return { format: 'tcx', gzipped: false };
  if (n.endsWith('.gpx')) return { format: 'gpx', gzipped: false };
  return null;
}

const escQ = (s: string) => s.replace(/\\/g, '\\\\').replace(/'/g, "\\'");

export function buildFolderQuery(folderName: string): string {
  return `name = '${escQ(folderName)}' and mimeType = 'application/vnd.google-apps.folder' and trashed = false`;
}

export function buildActivityFilesQuery(folderId: string | null): string {
  const ext = "(name contains '.fit' or name contains '.tcx' or name contains '.gpx')";
  return folderId ? `'${escQ(folderId)}' in parents and trashed = false and ${ext}` : `trashed = false and ${ext}`;
}

const sleep = (ms: number) => new Promise<void>((r) => setTimeout(r, ms));

async function driveFetch(url: string, token: string, opts: DriveRequestOptions): Promise<Response> {
  const attempt = async (): Promise<Response> => {
    try {
      return await fetch(url, { headers: { Authorization: `Bearer ${token}` }, signal: opts.signal });
    } catch (e) {
      if (e instanceof DOMException && e.name === 'AbortError') throw e;
      throw new DriveOfflineError();
    }
  };
  let res = await attempt();
  if (res.status === 429 || res.status >= 500) {
    await sleep(opts.retryDelayMs ?? 1500);
    res = await attempt();
  }
  if (res.status === 401) throw new GoogleAuthExpiredError(ACTIVITY_ERROR_MESSAGES_TH['auth-expired']);
  if (res.status === 403) {
    let reason = '';
    try {
      reason = JSON.stringify(await res.clone().json());
    } catch {
      /* ignore */
    }
    if (/insufficientPermissions|ACCESS_TOKEN_SCOPE_INSUFFICIENT/i.test(reason)) throw new DriveInsufficientPermissionError();
    throw new Error(`Google Drive ปฏิเสธการเข้าถึง (HTTP 403)`);
  }
  if (res.status === 404) throw new DriveFileNotFoundError();
  if (!res.ok) throw new Error(`Google Drive ตอบกลับผิดพลาด (HTTP ${res.status})`);
  return res;
}

export async function resolveHealthSyncFolderId(token: string, folderName?: string, opts: DriveRequestOptions = {}): Promise<string | null> {
  const name = folderName?.trim() || getHealthSyncFolderName();
  const params = new URLSearchParams({
    q: buildFolderQuery(name),
    spaces: 'drive',
    fields: 'files(id,name,modifiedTime)',
    orderBy: 'modifiedTime desc',
    pageSize: '10',
  });
  const res = await driveFetch(`${DRIVE_FILES}?${params.toString()}`, token, opts);
  const json = (await res.json()) as { files?: { id: string; modifiedTime?: string }[] };
  const files = [...(json.files ?? [])].sort((a, b) => (b.modifiedTime ?? '').localeCompare(a.modifiedTime ?? ''));
  return files[0]?.id ?? null;
}

export interface DriveActivityPage {
  files: DriveActivityFile[];
  nextPageToken: string | null;
  searchedWholeDrive: boolean;
  folderId: string | null;
}

export async function listHealthSyncActivityFiles(
  token: string,
  listOpts: { folderId?: string | null; pageToken?: string; pageSize?: number; folderName?: string } = {},
  opts: DriveRequestOptions = {},
): Promise<DriveActivityPage> {
  let folderId = listOpts.folderId;
  if (folderId === undefined) {
    const cached = readLs(HS_FOLDER_ID_KEY);
    folderId = cached || (await resolveHealthSyncFolderId(token, listOpts.folderName, opts));
    if (folderId && !cached) {
      try {
        localStorage.setItem(HS_FOLDER_ID_KEY, folderId);
      } catch {
        /* ignore */
      }
    }
  }
  const params = new URLSearchParams({
    q: buildActivityFilesQuery(folderId),
    spaces: 'drive',
    orderBy: 'modifiedTime desc',
    pageSize: String(listOpts.pageSize ?? 50),
    fields: 'nextPageToken,files(id,name,mimeType,size,modifiedTime)',
  });
  if (listOpts.pageToken) params.set('pageToken', listOpts.pageToken);
  const res = await driveFetch(`${DRIVE_FILES}?${params.toString()}`, token, opts);
  const json = (await res.json()) as {
    nextPageToken?: string;
    files?: { id: string; name: string; mimeType?: string; size?: string; modifiedTime?: string }[];
  };
  const files: DriveActivityFile[] = [];
  for (const f of json.files ?? []) {
    const cls = classifyActivityName(f.name);
    if (!cls) continue; // `name contains` is substring match: filter strictly by extension
    files.push({
      id: f.id,
      name: f.name,
      mimeType: f.mimeType ?? 'application/octet-stream',
      sizeBytes: f.size !== undefined && Number.isFinite(Number(f.size)) ? Number(f.size) : null,
      modifiedTime: f.modifiedTime ?? '',
      format: cls.format,
      gzipped: cls.gzipped,
    });
  }
  return { files, nextPageToken: json.nextPageToken ?? null, searchedWholeDrive: !folderId, folderId: folderId ?? null };
}

export async function downloadDriveActivityFile(token: string, file: DriveActivityFile, opts: DriveRequestOptions = {}): Promise<Uint8Array> {
  if (file.sizeBytes !== null && file.sizeBytes > MAX_ACTIVITY_DOWNLOAD_BYTES) throw new DriveFileTooLargeError();
  const res = await driveFetch(`${DRIVE_FILES}/${encodeURIComponent(file.id)}?alt=media`, token, opts);
  const buf = new Uint8Array(await res.arrayBuffer());
  if (buf.length > MAX_ACTIVITY_DOWNLOAD_BYTES) throw new DriveFileTooLargeError();
  return buf;
}

export type CompanionCsvMetricKind =
  | 'hr'
  | 'steps'
  | 'spo2'
  | 'stress'
  | 'calories'
  | 'sleep'
  | 'weight'
  | 'activity';

export interface DriveCompanionCsvFile {
  id: string;
  name: string;
  sizeBytes: number | null;
  modifiedTime: string;
  metricKind: CompanionCsvMetricKind;
}

export const MAX_COMPANION_CSV_BYTES = 5 * 1024 * 1024;

export function classifyCompanionCsvKind(name: string): CompanionCsvMetricKind | null {
  const n = name.toLowerCase();
  if (!n.endsWith('.csv')) return null;
  if (/heart|hr_|bpm|pulse/.test(n)) return 'hr';
  if (/step/.test(n)) return 'steps';
  if (/oxygen|spo2/.test(n)) return 'spo2';
  if (/stress/.test(n)) return 'stress';
  if (/calor|energy/.test(n)) return 'calories';
  if (/sleep/.test(n)) return 'sleep';
  if (/weight|body/.test(n)) return 'weight';
  if (/activit|workout|health sync/.test(n)) return 'activity';
  return null;
}

export async function listHealthSyncCompanionCsvFiles(
  token: string,
  opts: DriveRequestOptions = {},
): Promise<DriveCompanionCsvFile[]> {
  const q =
    "trashed = false and name contains '.csv' and (" +
    "name contains 'Heart' or name contains 'Steps' or name contains 'Oxygen' or " +
    "name contains 'SpO2' or name contains 'Stress' or name contains 'Sleep' or " +
    "name contains 'Calories' or name contains 'Weight' or name contains 'Activity' or " +
    "name contains 'Health Sync')";
  const params = new URLSearchParams({
    q,
    spaces: 'drive',
    orderBy: 'modifiedTime desc',
    pageSize: '40',
    fields: 'files(id,name,size,modifiedTime)',
  });
  const res = await driveFetch(`${DRIVE_FILES}?${params.toString()}`, token, opts);
  const json = (await res.json()) as {
    files?: { id: string; name: string; size?: string; modifiedTime?: string }[];
  };
  const out: DriveCompanionCsvFile[] = [];
  for (const f of json.files ?? []) {
    const metricKind = classifyCompanionCsvKind(f.name);
    if (!metricKind) continue;
    out.push({
      id: f.id,
      name: f.name,
      sizeBytes: f.size !== undefined && Number.isFinite(Number(f.size)) ? Number(f.size) : null,
      modifiedTime: f.modifiedTime ?? '',
      metricKind,
    });
  }
  return out;
}

export async function downloadDriveTextFile(
  token: string,
  fileId: string,
  declaredSizeBytes: number | null = null,
  opts: DriveRequestOptions = {},
): Promise<string> {
  if (declaredSizeBytes !== null && declaredSizeBytes > MAX_COMPANION_CSV_BYTES) {
    throw new Error('ไฟล์ CSV ใหญ่เกิน 5 MB');
  }
  const res = await driveFetch(`${DRIVE_FILES}/${encodeURIComponent(fileId)}?alt=media`, token, opts);
  return await res.text();
}
