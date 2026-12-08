import type { AllTelemetryState, DayEnergy } from '../types/health';
import {
  DEFAULT_ACTIVE_YEAR,
  DEFAULT_ICE_PROFILE,
  DEFAULT_SPREADSHEET_ID,
  EXPORT_TAB_NAMES,
  GOOGLE_DRIVE_FOLDER,
  JSON_BACKUP_FILENAME,
  PRIMARY_WORKBOOK_NAME,
  getWorkbookNameForYear,
} from './constants';
import { buildHubOutbox, buildUpcomingObligations } from './hubOutbox';
import { computeSingleDayEnergy, extractAvailablePeriods } from './telemetry';

export type CellValue = string | number | boolean | null | undefined;

export interface ExportSheetTab {
  name: string;
  headers: string[];
  rows: CellValue[][];
}

export interface HealthHubJsonBackup {
  schemaVersion: 1;
  app: 'HealthHub';
  driveFolder: string;
  workbookName: string;
  exportedAt: string;
  spreadsheetIdConfigured: boolean;
  counts: {
    dashboard: number;
    nutrition: number;
    workout: number;
    bodycomp: number;
    sleep: number;
    gym: number;
  };
  telemetry: AllTelemetryState;
}

export function escapeXml(value: string): string {
  return value
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&apos;');
}

export function escapeCsvCell(value: CellValue): string {
  if (value === null || value === undefined) return '';
  const str = String(value);
  if (/[",\r\n]/.test(str)) {
    return `"${str.replace(/"/g, '""')}"`;
  }
  return str;
}

function buildDashboardEnergyRows(telemetry: AllTelemetryState): DayEnergy[] {
  const { dates } = extractAvailablePeriods(telemetry);
  return dates.map((d) => computeSingleDayEnergy(d, telemetry));
}

export function buildExportTabs(telemetry: AllTelemetryState): ExportSheetTab[] {
  const dailyEnergyRows = buildDashboardEnergyRows(telemetry);

  const dashboardTab: ExportSheetTab = {
    name: EXPORT_TAB_NAMES.dashboard,
    headers: [
      'Date',
      'Intake (kcal)',
      'TDEE (kcal)',
      'Net Balance (kcal)',
      'Active Burn (kcal)',
      'TEF (kcal)',
      'BMR (kcal)',
      'Protein (g)',
      'Carbs (g)',
      'Fat (g)',
      'Sugar (g)',
      'Fiber (g)',
      'Sodium (mg)',
      'Meals Count',
      'Workouts Count',
      'Workout Title',
    ],
    rows: dailyEnergyRows.map((d) => [
      d.date,
      d.calIn,
      d.calOut,
      d.calDeficit,
      d.activeBurn,
      d.tef,
      d.bmr,
      d.protein,
      d.carbs,
      d.fat,
      d.sugar,
      d.fiber,
      d.sodium,
      d.mealsCount,
      d.workoutsCount,
      d.workoutTitle,
    ]),
  };

  const nutritionTab: ExportSheetTab = {
    name: EXPORT_TAB_NAMES.nutrition,
    headers: [
      'Date',
      'Meal Type',
      'Menu',
      'Calories (kcal)',
      'Protein (g)',
      'Carbs (g)',
      'Fat (g)',
      'Sugar (g)',
      'Fiber (g)',
      'Sodium (mg)',
      'Micronutrients',
      'Note',
    ],
    rows: telemetry.nutritionData.map((m) => [
      m.date,
      m.mealType,
      m.menu,
      m.calories,
      m.protein,
      m.carbs,
      m.fat,
      m.sugar,
      m.fiber,
      m.sodium,
      Object.keys(m.micros || {}).length > 0 ? JSON.stringify(m.micros) : '',
      m.note,
    ]),
  };

  const workoutTab: ExportSheetTab = {
    name: EXPORT_TAB_NAMES.workout,
    headers: [
      'Date',
      'Full DateTime',
      'Type',
      'Distance (km)',
      'Duration',
      'Calories (kcal)',
      'Pace',
      'Elevation Gain (m)',
      'Steps',
      'Avg HR',
      'Max HR',
      'Training Effect',
      'Recovery (hrs)',
      'Cadence',
      'Max Cadence',
      'Stride (cm)',
      'Vert Osc (cm)',
      'GCT (ms)',
      'Elevation Loss (m)',
      'Power (W)',
      'Notes',
    ],
    rows: telemetry.workoutData.map((w) => [
      w.date,
      w.fullDateTime,
      w.type,
      w.distance,
      w.duration,
      w.calories,
      w.pace,
      w.elevation,
      w.steps,
      w.avgHr,
      w.maxHr,
      w.trainingEffect,
      w.recoveryHrs,
      w.cadence,
      w.maxCadence,
      w.strideCm,
      w.vertOscCm,
      w.gctMs,
      w.elevationLoss,
      w.powerW,
      w.notes,
    ]),
  };

  const bodycompTab: ExportSheetTab = {
    name: EXPORT_TAB_NAMES.bodycomp,
    headers: [
      'Date',
      'Source',
      'Weight (kg)',
      'Body Fat (%)',
      'Body Fat (kg)',
      'SMM (kg)',
      'Lean Mass (kg)',
      'Visceral Fat',
      'Water (%)',
      'Water (kg)',
      'ICF',
      'ECF',
      'Protein (%)',
      'Mineral (kg)',
      'Bio Age',
      'BWI',
      'BMR (kcal)',
      'TEE (kcal)',
      'Waist (cm)',
      'WHR',
      'APT (cm)',
      'Shoulder (deg)',
      'Thigh (cm)',
      'Notes',
    ],
    rows: telemetry.bodycompData.map((b) => [
      b.date,
      b.source,
      b.weight,
      b.fatPct,
      b.fatKg,
      b.smm,
      b.leanMass,
      b.visceral,
      b.waterPct,
      b.waterKg,
      b.icf,
      b.ecf,
      b.proteinPct,
      b.mineralKg,
      b.bioAge,
      b.bwi,
      b.bmr,
      b.tee,
      b.waistCm,
      b.whr,
      b.apt,
      b.shoulderDeg,
      b.thighCm,
      b.notes,
    ]),
  };

  const sleepTab: ExportSheetTab = {
    name: EXPORT_TAB_NAMES.sleep,
    headers: [
      'Date',
      'Bedtime',
      'Wake Up',
      'Total Sleep',
      'Score',
      'Deep Sleep',
      'Light Sleep',
      'REM Sleep',
      'Awake Times',
      'Deep Continuity',
      'Breathing Quality',
      'Avg HR',
      'Avg HRV',
      'SpO2',
      'Resp Rate',
      'Notes',
    ],
    rows: telemetry.sleepData.map((s) => [
      s.date,
      s.bedtime,
      s.wakeUp,
      s.totalSleep,
      s.score,
      s.deepSleep,
      s.lightSleep,
      s.remSleep,
      s.awakeTimes,
      s.deepContinuity,
      s.breathingQuality,
      s.avgHr,
      s.avgHrv,
      s.spo2,
      s.respRate,
      s.notes,
    ]),
  };

  const gymTab: ExportSheetTab = {
    name: EXPORT_TAB_NAMES.gym,
    headers: [
      'Log ID',
      'Date',
      'Day Of Week',
      'Done',
      'Exercise',
      'Target Muscle',
      'Sets x Reps',
      'Top Weight (kg)',
      'Actual Weights',
      'Cues',
    ],
    rows: telemetry.gymData.map((g) => [
      g.logId,
      g.date,
      g.dayOfWeek,
      g.done ? 'TRUE' : 'FALSE',
      g.exercise,
      g.targetMuscle,
      g.setsReps,
      g.topWeight,
      g.actualWeights,
      g.cues,
    ]),
  };

  return [
    dashboardTab,
    nutritionTab,
    workoutTab,
    bodycompTab,
    sleepTab,
    gymTab,
    {
      name: EXPORT_TAB_NAMES.medicalVisits,
      headers: [
        'visitId', 'date', 'hospital', 'doctor', 'symptoms', 'diagnosis', 'totalCost',
        'insuranceClaimStatus', 'claimAmount', 'netOutOfPocket', 'claimReceivedDate',
        'externalRefId', 'claimRefId', 'attachmentDriveUrl', 'notes', 'followUpDate',
      ],
      rows: (telemetry.medicalVisits || []).map((v) => [
        v.visitId, v.date, v.hospital, v.doctor, v.symptoms, v.diagnosis, v.totalCost,
        v.insuranceClaimStatus, v.claimAmount, v.netOutOfPocket, v.claimReceivedDate,
        v.externalRefId, v.claimRefId, v.attachmentDriveUrl, v.notes, v.followUpDate || '',
      ]),
    },
    {
      name: EXPORT_TAB_NAMES.medications,
      headers: ['medId', 'name', 'dosage', 'schedule', 'startDate', 'endDate', 'isOngoing', 'linkedVisitId', 'cost', 'notes'],
      rows: (telemetry.medications || []).map((m) => [
        m.medId, m.name, m.dosage, m.schedule, m.startDate, m.endDate,
        m.isOngoing ? 'TRUE' : 'FALSE', m.linkedVisitId, m.cost, m.notes,
      ]),
    },
    {
      name: EXPORT_TAB_NAMES.vaccines,
      headers: ['vaccineId', 'name', 'doseNumber', 'dateAdministered', 'hospital', 'nextBoosterDate', 'lotNumber', 'cost', 'externalRefId'],
      rows: (telemetry.vaccines || []).map((vx) => [
        vx.vaccineId, vx.name, vx.doseNumber, vx.dateAdministered, vx.hospital,
        vx.nextBoosterDate, vx.lotNumber, vx.cost, vx.externalRefId,
      ]),
    },
    {
      name: EXPORT_TAB_NAMES.labResults,
      headers: ['labId', 'date', 'facility', 'metricName', 'value', 'unit', 'refMin', 'refMax', 'status'],
      rows: (telemetry.labResults || []).map((l) => [
        l.labId, l.date, l.facility, l.metricName, l.value, l.unit, l.refMin, l.refMax, l.status,
      ]),
    },
    {
      name: EXPORT_TAB_NAMES.iceProfile,
      headers: [
        'bloodType', 'drugAllergies', 'foodAllergies', 'chronicConditions',
        'emergencyContactName', 'emergencyContactPhone', 'insurancePolicyNo',
        'insuranceHotline', 'socialSecurityHospital',
      ],
      rows: [
        (() => {
          const ice = telemetry.iceProfile || DEFAULT_ICE_PROFILE;
          return [
            ice.bloodType, ice.drugAllergies, ice.foodAllergies, ice.chronicConditions,
            ice.emergencyContactName, ice.emergencyContactPhone, ice.insurancePolicyNo,
            ice.insuranceHotline, ice.socialSecurityHospital,
          ];
        })(),
      ],
    },
    {
      name: EXPORT_TAB_NAMES.hubOutbox,
      headers: [
        'externalRefId', 'sourceApp', 'sourceYear', 'type', 'subCategory', 'amount',
        'date', 'title', 'note', 'suggestedWalletId', 'taxDeductible', 'taxCategory',
        'linkedEntityId', 'status', 'updatedAt',
      ],
      rows: buildHubOutbox(telemetry).map((ev) => [
        ev.externalRefId, ev.sourceApp, ev.sourceYear, ev.type, ev.subCategory, ev.amount,
        ev.date, ev.title, ev.note, ev.suggestedWalletId || '', ev.taxDeductible ? 'TRUE' : 'FALSE',
        ev.taxCategory, ev.linkedEntityId, ev.status, ev.updatedAt,
      ]),
    },
    {
      name: EXPORT_TAB_NAMES.upcomingObligations,
      headers: [
        'obligationId', 'sourceApp', 'title', 'dueDate', 'estimatedAmount',
        'confidence', 'remainingDays', 'categoryHint', 'updatedAt',
      ],
      rows: buildUpcomingObligations(telemetry).map((ob) => [
        ob.obligationId, ob.sourceApp, ob.title, ob.dueDate, ob.estimatedAmount,
        ob.confidence, ob.remainingDays, ob.categoryHint, ob.updatedAt,
      ]),
    },
  ];
}

function renderSpreadsheetMlCell(value: CellValue, isHeader = false): string {
  const styleAttr = isHeader ? ' ss:StyleID="Header"' : '';
  if (typeof value === 'number' && Number.isFinite(value)) {
    return `<Cell${styleAttr}><Data ss:Type="Number">${value}</Data></Cell>`;
  }
  const text = value === null || value === undefined ? '' : String(value);
  return `<Cell${styleAttr}><Data ss:Type="String">${escapeXml(text)}</Data></Cell>`;
}

/**
 * Generates an Excel-openable multi-tab SpreadsheetML (.xls) workbook containing
 * DASHBOARD, NUTRITION, WORKOUT, BODYCOMP, SLEEP, and GYM_CHECKLIST worksheets.
 */
export function buildExcelWorkbookXml(telemetry: AllTelemetryState): string {
  const tabs = buildExportTabs(telemetry);
  const worksheetsXml = tabs
    .map((tab) => {
      const headerRow = `<Row>${tab.headers.map((h) => renderSpreadsheetMlCell(h, true)).join('')}</Row>`;
      const dataRows = tab.rows
        .map((row) => `<Row>${row.map((cell) => renderSpreadsheetMlCell(cell)).join('')}</Row>`)
        .join('\n');
      return [
        `  <Worksheet ss:Name="${escapeXml(tab.name.slice(0, 31))}">`,
        '    <Table>',
        `      ${headerRow}`,
        dataRows ? `      ${dataRows}` : '',
        '    </Table>',
        '  </Worksheet>',
      ]
        .filter(Boolean)
        .join('\n');
    })
    .join('\n');

  return [
    '<?xml version="1.0" encoding="UTF-8"?>',
    '<?mso-application progid="Excel.Sheet"?>',
    '<Workbook xmlns="urn:schemas-microsoft-com:office:spreadsheet"',
    '  xmlns:o="urn:schemas-microsoft-com:office:office"',
    '  xmlns:x="urn:schemas-microsoft-com:office:excel"',
    '  xmlns:ss="urn:schemas-microsoft-com:office:spreadsheet">',
    '  <Styles>',
    '    <Style ss:ID="Header">',
    '      <Font ss:Bold="1" ss:Color="#FFFFFF"/>',
    '      <Interior ss:Color="#0F172A" ss:Pattern="Solid"/>',
    '    </Style>',
    '  </Styles>',
    worksheetsXml,
    '</Workbook>',
  ].join('\n');
}

/**
 * Generates a UTF-8 BOM multi-tab CSV bundle with clear tab section headers
 * compatible with Microsoft Excel and Google Sheets import.
 */
export function buildMultiTabCsv(telemetry: AllTelemetryState): string {
  const tabs = buildExportTabs(telemetry);
  const sections = tabs.map((tab) => {
    const lines = [
      `# TAB: ${tab.name}`,
      tab.headers.map(escapeCsvCell).join(','),
      ...tab.rows.map((row) => row.map(escapeCsvCell).join(',')),
    ];
    return lines.join('\r\n');
  });
  return `\uFEFF${sections.join('\r\n\r\n')}`;
}

/**
 * Serializes all HealthHub telemetry into a portable JSON backup compatible with
 * Google Drive `/HealthHub/healthhub_backup.json` (never embeds secrets or raw tokens).
 */
export function serializeJsonBackup(
  telemetry: AllTelemetryState,
  options?: { spreadsheetId?: string; exportedAt?: string }
): string {
  const spreadsheetId = options?.spreadsheetId || '';
  const activeYear = telemetry.activeYear ?? DEFAULT_ACTIVE_YEAR;
  const payload: HealthHubJsonBackup = {
    schemaVersion: 1,
    app: 'HealthHub',
    driveFolder: GOOGLE_DRIVE_FOLDER,
    workbookName: getWorkbookNameForYear(activeYear),
    exportedAt: options?.exportedAt || new Date().toISOString(),
    spreadsheetIdConfigured: Boolean(spreadsheetId && spreadsheetId !== DEFAULT_SPREADSHEET_ID),
    counts: {
      dashboard: telemetry.dashboardData.length,
      nutrition: telemetry.nutritionData.length,
      workout: telemetry.workoutData.length,
      bodycomp: telemetry.bodycompData.length,
      sleep: telemetry.sleepData.length,
      gym: telemetry.gymData.length,
    },
    telemetry,
  };
  return JSON.stringify(payload, null, 2);
}

export interface ParsedJsonBackupResult {
  telemetry: AllTelemetryState;
  exportedAt: string;
  workbookName: string;
  driveFolder: string;
}

/**
 * Parses and validates a HealthHub JSON backup file for 1-click restore.
 */
export function parseJsonBackup(rawText: string): ParsedJsonBackupResult {
  let parsed: unknown;
  try {
    parsed = JSON.parse(rawText);
  } catch {
    throw new Error('ไฟล์ JSON ไม่ถูกต้อง (Invalid JSON format)');
  }

  if (!parsed || typeof parsed !== 'object') {
    throw new Error('โครงสร้างไฟล์สำรองไม่ถูกต้อง');
  }

  const record = parsed as Record<string, unknown>;
  const source = (
    record.telemetry && typeof record.telemetry === 'object' ? record.telemetry : record
  ) as Record<string, unknown>;

  const hasKnownKey =
    Array.isArray(source.nutritionData) ||
    Array.isArray(source.workoutData) ||
    Array.isArray(source.bodycompData) ||
    Array.isArray(source.sleepData) ||
    Array.isArray(source.gymData) ||
    Array.isArray(source.dashboardData) ||
    Array.isArray(source.medicalVisits) ||
    Array.isArray(source.medications) ||
    Array.isArray(source.vaccines) ||
    Array.isArray(source.labResults);

  if (!hasKnownKey) {
    throw new Error('ไม่พบข้อมูล HealthHub telemetry ในไฟล์ JSON นี้');
  }

  const telemetry: AllTelemetryState = {
    dashboardData: Array.isArray(source.dashboardData) ? source.dashboardData : [],
    nutritionHeaders: Array.isArray(source.nutritionHeaders)
      ? source.nutritionHeaders.map((h) => String(h))
      : [],
    nutritionData: Array.isArray(source.nutritionData) ? source.nutritionData : [],
    workoutData: Array.isArray(source.workoutData) ? source.workoutData : [],
    bodycompData: Array.isArray(source.bodycompData) ? source.bodycompData : [],
    sleepData: Array.isArray(source.sleepData) ? source.sleepData : [],
    gymData: Array.isArray(source.gymData) ? source.gymData : [],
    medicalVisits: Array.isArray(source.medicalVisits) ? source.medicalVisits : [],
    medications: Array.isArray(source.medications) ? source.medications : [],
    vaccines: Array.isArray(source.vaccines) ? source.vaccines : [],
    labResults: Array.isArray(source.labResults) ? source.labResults : [],
    iceProfile: source.iceProfile && typeof source.iceProfile === 'object' ? (source.iceProfile as AllTelemetryState['iceProfile']) : undefined,
    activeYear: typeof source.activeYear === 'number' ? source.activeYear : DEFAULT_ACTIVE_YEAR,
  };

  return {
    telemetry,
    exportedAt: typeof record.exportedAt === 'string' ? record.exportedAt : new Date().toISOString(),
    workbookName: typeof record.workbookName === 'string' ? record.workbookName : PRIMARY_WORKBOOK_NAME,
    driveFolder: typeof record.driveFolder === 'string' ? record.driveFolder : GOOGLE_DRIVE_FOLDER,
  };
}

export function getExportDateStamp(now: Date = new Date()): string {
  const y = now.getFullYear();
  const m = String(now.getMonth() + 1).padStart(2, '0');
  const d = String(now.getDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
}

export function getDefaultExportFilenames(now: Date = new Date()): {
  excel: string;
  csv: string;
  json: string;
} {
  const stamp = getExportDateStamp(now);
  return {
    excel: `${PRIMARY_WORKBOOK_NAME}_${stamp}.xls`,
    csv: `${PRIMARY_WORKBOOK_NAME}_${stamp}.csv`,
    json: JSON_BACKUP_FILENAME,
  };
}

export function triggerFileDownload(content: string, filename: string, mimeType: string): void {
  const blob = new Blob([content], { type: mimeType });
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement('a');
  anchor.href = url;
  anchor.download = filename;
  document.body.appendChild(anchor);
  anchor.click();
  document.body.removeChild(anchor);
  URL.revokeObjectURL(url);
}
