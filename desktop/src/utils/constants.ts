import type { IceProfile, SourceApp } from '../types/health';

export const DEFAULT_SPREADSHEET_ID = 'YOUR_GOOGLE_SPREADSHEET_ID';
export const DEFAULT_GAS_URL = 'https://script.google.com/macros/s/AKfycbzHealthHubV4SyncEndpoint/exec';
export const TEMPLATE_COPY_URL = 'https://docs.google.com/spreadsheets/d/YOUR_GOOGLE_SPREADSHEET_ID/copy';

export const SOURCE_APP: SourceApp = 'health_hub';
export const GOOGLE_DRIVE_FOLDER = '/HealthHub/';
export const SUPPORTED_YEARS = [2026, 2027] as const;
export const DEFAULT_ACTIVE_YEAR = 2026;
export const PRIMARY_WORKBOOK_NAME = '2026_HealthHub';
export const JSON_BACKUP_FILENAME = 'healthhub_backup.json';

export function getWorkbookNameForYear(year: number): string {
  return `${year}_HealthHub`;
}

export const DEFAULT_BMR_KCAL = 1608;
export const NEAT_KCAL = 400;
export const TEF_FACTOR = 0.10;
export const PROTEIN_TARGET_G = 120;

export const DEFAULT_ICE_PROFILE: IceProfile = {
  bloodType: 'O+',
  drugAllergies: 'ไม่มีประวัติแพ้ยา (No known drug allergy)',
  foodAllergies: 'ไม่มีประวัติแพ้อาหาร (No known food allergy)',
  chronicConditions: 'ไม่มีโรคประจำตัว (None)',
  emergencyContactName: 'ผู้ติดต่อฉุกเฉิน (Demo Contact)',
  emergencyContactPhone: '080-000-0000',
  insurancePolicyNo: 'HEALTH-DEMO-2026',
  insuranceHotline: '1766',
  socialSecurityHospital: 'รพ.สมิติเวชศรีราชา (Samitivej Sriracha Hospital)',
};

export const SHEET_NAMES = {
  dashboard: '📊 DASHBOARD',
  nutrition: '🥗 NUTRITION',
  workout: '🏃 WORKOUT',
  bodycomp: '⚖️ BODYCOMP',
  sleep: '😴 SLEEP',
  gym: '💪 GYM_CHECKLIST',
  weeklyPlan: '📅 WEEKLY_PLAN',
  medicalVisits: '🏥 MEDICAL_VISITS',
  medications: '💊 MEDICATIONS',
  vaccines: '💉 VACCINES',
  labResults: '🧪 LAB_RESULTS',
  iceProfile: '🆘 ICE_PROFILE',
  hubOutbox: '🔗 HUB_OUTBOX',
  upcomingObligations: '📅 UPCOMING_OBLIGATIONS',
} as const;

export const EXPORT_TAB_NAMES = {
  dashboard: 'DASHBOARD',
  nutrition: 'NUTRITION',
  workout: 'WORKOUT',
  bodycomp: 'BODYCOMP',
  sleep: 'SLEEP',
  gym: 'GYM_CHECKLIST',
  medicalVisits: 'MEDICAL_VISITS',
  medications: 'MEDICATIONS',
  vaccines: 'VACCINES',
  labResults: 'LAB_RESULTS',
  iceProfile: 'ICE_PROFILE',
  hubOutbox: 'HUB_OUTBOX',
  upcomingObligations: 'UPCOMING_OBLIGATIONS',
} as const;

export const STORAGE_KEYS = {
  sheetId: 'healthhub_sheet_id',
  gasUrl: 'healthhub_gas_url',
  lastSync: 'healthhub_last_sync',
  activeYear: 'healthhub_active_year',
  medicalLocalState: 'healthhub_medical_state_v7',
} as const;
