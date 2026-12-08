export const DEFAULT_SPREADSHEET_ID = 'YOUR_GOOGLE_SPREADSHEET_ID';
export const DEFAULT_GAS_URL = 'https://script.google.com/macros/s/AKfycbzHealthHubV4SyncEndpoint/exec';
export const TEMPLATE_COPY_URL = 'https://docs.google.com/spreadsheets/d/YOUR_GOOGLE_SPREADSHEET_ID/copy';

export const GOOGLE_DRIVE_FOLDER = '/HealthHub/';
export const PRIMARY_WORKBOOK_NAME = '2026_HealthHub';
export const JSON_BACKUP_FILENAME = 'healthhub_backup.json';

export const DEFAULT_BMR_KCAL = 1458;
export const NEAT_KCAL = 400;
export const TEF_FACTOR = 0.10;
export const PROTEIN_TARGET_G = 120;

export const SHEET_NAMES = {
  dashboard: '📊 DASHBOARD',
  nutrition: '🥗 NUTRITION',
  workout: '🏃 WORKOUT',
  bodycomp: '⚖️ BODYCOMP',
  sleep: '😴 SLEEP',
  gym: '💪 GYM_CHECKLIST',
} as const;

export const EXPORT_TAB_NAMES = {
  dashboard: 'DASHBOARD',
  nutrition: 'NUTRITION',
  workout: 'WORKOUT',
  bodycomp: 'BODYCOMP',
  sleep: 'SLEEP',
  gym: 'GYM_CHECKLIST',
} as const;

export const STORAGE_KEYS = {
  sheetId: 'healthhub_sheet_id',
  gasUrl: 'healthhub_gas_url',
  lastSync: 'healthhub_last_sync',
} as const;
