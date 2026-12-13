import type {
  BodyCompEntry,
  GymEntry,
  IceProfile,
  InsuranceClaimStatus,
  LabResultEntry,
  LabResultStatus,
  MealEntry,
  MedicalVisitEntry,
  MedicationEntry,
  RawSheetRow,
  SleepEntry,
  VaccineEntry,
  WorkoutEntry,
} from '../types/health';
import { DEFAULT_ICE_PROFILE } from './constants';
import { normalizeToIsoDate } from './dateNormalizer';
import { parseNum, toDisplayDate, toIsoDate } from './format';
import { computeNetOutOfPocket, roundMoney } from './hubOutbox';

interface GvizCell {
  v?: string | number | boolean | null;
  f?: string | null;
}

interface GvizJson {
  table?: {
    cols?: Array<{ label?: string }>;
    rows?: Array<{ c?: Array<GvizCell | null> }>;
  };
}

export interface ParsedGvizTable {
  cols: string[];
  rows: RawSheetRow[];
}

function normalizeHeaderKey(raw: string): string {
  return String(raw || '')
    .trim()
    .toLowerCase()
    .replace(/[\s_\-()/]+/g, '');
}

export function parseGvizJson(json: GvizJson | null | undefined): ParsedGvizTable {
  if (!json || !json.table || !json.table.rows) return { cols: [], rows: [] };
  let cols = (json.table.cols || []).map((c) => (c.label || '').trim());
  let sourceRows = json.table.rows;

  // When all columns are text, Google gviz leaves cols.label blank and puts header cells in rows[0]
  if (cols.every((c) => !c) && sourceRows.length > 0) {
    const firstCells = (sourceRows[0].c || []).map((cell) => {
      if (!cell) return '';
      const val =
        cell.f !== undefined && cell.f !== null
          ? cell.f
          : cell.v !== undefined && cell.v !== null
            ? cell.v
            : '';
      return String(val).trim();
    });
    if (firstCells.some((v) => /[a-zA-Zก-๙]/.test(v) && !/^\d{1,2}\/\d{1,2}\/\d{4}$/.test(v))) {
      cols = firstCells;
      sourceRows = sourceRows.slice(1);
    }
  }

  const rows: RawSheetRow[] = sourceRows.map((r) => {
    const row: RawSheetRow = { _raw: [] };
    (r.c || []).forEach((cell, idx) => {
      const colName = cols[idx] || `col_${idx}`;
      const val = cell
        ? cell.f !== undefined && cell.f !== null
          ? cell.f
          : cell.v !== undefined && cell.v !== null
            ? cell.v
            : ''
        : '';
      row[colName] = val;
      row._raw.push(val);
    });
    return row;
  });
  return { cols, rows };
}

export async function fetchSheetData(spreadsheetId: string, sheetName: string): Promise<ParsedGvizTable> {
  const encodedSheet = encodeURIComponent(sheetName);
  const url = `https://docs.google.com/spreadsheets/d/${spreadsheetId}/gviz/tq?sheet=${encodedSheet}`;
  try {
    const res = await fetch(url);
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    const text = await res.text();
    const start = text.indexOf('{');
    const end = text.lastIndexOf('}');
    if (start !== -1 && end !== -1) {
      const json = JSON.parse(text.substring(start, end + 1)) as GvizJson;
      return parseGvizJson(json);
    }
    return { cols: [], rows: [] };
  } catch (err) {
    console.warn(`Error fetching ${sheetName}:`, err);
    return { cols: [], rows: [] };
  }
}

export function getFieldByKeywords(
  rowObj: RawSheetRow,
  fallbackIdx: number,
  ...keywords: string[]
): string | number | boolean | undefined {
  const raw = rowObj._raw || [];
  const entries = Object.keys(rowObj)
    .filter((k) => k !== '_raw' && !/^col_\d+$/.test(k))
    .map((k) => ({ key: k, norm: normalizeHeaderKey(k) }));
  const normKeywords = keywords.map((kw) => normalizeHeaderKey(kw)).filter(Boolean);

  // 1. Exact normalized match in keyword priority order ('Unit' wins over 'Location_Unit')
  for (const nkw of normKeywords) {
    const hit = entries.find((e) => e.norm === nkw);
    if (hit) {
      const val = rowObj[hit.key];
      if (!Array.isArray(val)) return val;
    }
  }
  // 2. Substring normalized match in keyword priority order ('Medication_Name' wins over 'Hospital_Name')
  for (const nkw of normKeywords) {
    const hit = entries.find((e) => e.norm.includes(nkw));
    if (hit) {
      const val = rowObj[hit.key];
      if (!Array.isArray(val)) return val;
    }
  }
  return fallbackIdx >= 0 ? raw[fallbackIdx] : undefined;
}

function hasAnyExpectedHeader(
  rows: RawSheetRow[],
  cols: string[] = [],
  ...expectedKeywords: string[]
): boolean {
  const headerKeys =
    cols.filter(Boolean).length > 0
      ? cols
      : rows.length > 0
        ? Object.keys(rows[0]).filter((k) => k !== '_raw' && !/^col_\d+$/.test(k))
        : [];
  const normHeaders = headerKeys.map((h) => normalizeHeaderKey(h)).filter(Boolean);
  if (normHeaders.length === 0) return false;
  return expectedKeywords.some((kw) => {
    const nkw = normalizeHeaderKey(kw);
    return normHeaders.some((h) => h === nkw || h.includes(nkw));
  });
}

export function parseNutritionData(rows: RawSheetRow[], cols: string[] = []): MealEntry[] {
  const noteIdx = cols.findIndex((h) => /หมายเหตุ|note/i.test(h));
  const resolvedNoteIdx = noteIdx >= 0 ? noteIdx : Math.max(10, cols.length - 1);

  return rows
    .map((r): MealEntry => {
      const raw = r._raw || [];
      const micros: Record<string, number> = {};
      const maxCol = Math.min(resolvedNoteIdx, raw.length, cols.length || raw.length);
      for (let i = 10; i < maxCol; i++) {
        const header = cols[i] || '';
        if (!header || /^col_\d+$/.test(header)) continue;
        const val = parseNum(raw[i], 0);
        if (val > 0) micros[header] = val;
      }

      const noteRaw = r['หมายเหตุ'] !== undefined ? r['หมายเหตุ'] : raw[resolvedNoteIdx];
      const noteStr = String(noteRaw ?? '').trim();

      return {
        date: toDisplayDate(raw[0]),
        mealType: String(raw[1] || 'มื้อหลัก'),
        menu: String(raw[2] || ''),
        calories: Math.round(parseNum(raw[3], 0)),
        protein: parseNum(raw[4], 0),
        carbs: parseNum(raw[5], 0),
        fat: parseNum(raw[6], 0),
        sugar: parseNum(raw[7], 0),
        fiber: parseNum(raw[8], 0),
        sodium: Math.round(parseNum(raw[9], 0)),
        micros,
        note: noteStr === '0' ? '' : noteStr,
      };
    })
    .filter((item) => item.date && /^\d{2}\/\d{2}\/\d{4}$/.test(item.date) && item.menu)
    .sort((a, b) => toIsoDate(b.date).localeCompare(toIsoDate(a.date)));
}

export function parseWorkoutData(rows: RawSheetRow[]): WorkoutEntry[] {
  return rows
    .map((r): WorkoutEntry => {
      const raw = r._raw || [];
      return {
        date: toDisplayDate(raw[0]),
        fullDateTime: String(raw[0] || '').trim(),
        type: String(raw[1] || 'Workout').trim(),
        distance: parseNum(getFieldByKeywords(r, 2, 'distance', 'ระยะทาง'), 0),
        duration: String(getFieldByKeywords(r, 3, 'duration', 'เวลา') || '').trim(),
        calories: Math.round(parseNum(getFieldByKeywords(r, 4, 'calories', 'แคล', 'พลังงาน'), 0)),
        pace: String(getFieldByKeywords(r, 5, 'pace', 'เพซ') || '').trim(),
        elevation: Math.round(parseNum(getFieldByKeywords(r, 6, 'elevation gain', 'ความชัน'), 0)),
        steps: Math.round(parseNum(getFieldByKeywords(r, 7, 'steps', 'ก้าว'), 0)),
        avgHr: Math.round(parseNum(getFieldByKeywords(r, 8, 'avg hr', 'หัวใจ'), 0)),
        maxHr: Math.round(parseNum(getFieldByKeywords(r, 9, 'max hr'), 0)),
        trainingEffect: String(getFieldByKeywords(r, 10, 'training effect') || '').trim(),
        recoveryHrs: Math.round(parseNum(getFieldByKeywords(r, 11, 'recovery'), 0)),
        cadence: Math.round(parseNum(getFieldByKeywords(r, 12, 'avg cadence', 'รอบขา'), 0)),
        maxCadence: Math.round(parseNum(getFieldByKeywords(r, 13, 'max cadence'), 0)),
        strideCm: Math.round(parseNum(getFieldByKeywords(r, 14, 'stride'), 0)),
        vertOscCm: parseNum(getFieldByKeywords(r, 15, 'vertical oscillation'), 0),
        gctMs: Math.round(parseNum(getFieldByKeywords(r, 16, 'ground contact', 'gct'), 0)),
        elevationLoss: Math.round(parseNum(getFieldByKeywords(r, 17, 'elevation loss'), 0)),
        powerW: Math.round(parseNum(getFieldByKeywords(r, 18, 'running power', 'watts'), 0)),
        notes: String(getFieldByKeywords(r, 19, 'notes', 'หมายเหตุ') || '').trim(),
      };
    })
    .filter((item) => item.date && /^\d{2}\/\d{2}\/\d{4}$/.test(item.date) && item.type)
    .sort((a, b) => toIsoDate(b.date).localeCompare(toIsoDate(a.date)));
}

export function parseBodycompData(rows: RawSheetRow[]): BodyCompEntry[] {
  return rows
    .map((r): BodyCompEntry => {
      const raw = r._raw || [];
      const noteVal = getFieldByKeywords(r, raw.length - 1, 'coach comments', 'notes', 'หมายเหตุ');
      const noteStr = String(noteVal ?? '').trim();
      return {
        date: toDisplayDate(raw[0]),
        source: String(raw[1] || 'Scale').trim(),
        weight: parseNum(getFieldByKeywords(r, 2, 'weight', 'น้ำหนัก'), 0),
        fatPct: parseNum(getFieldByKeywords(r, 3, 'body fat (%)', 'ไขมัน (%)'), 0),
        fatKg: parseNum(getFieldByKeywords(r, 4, 'body fat (kg)'), 0),
        smm: parseNum(getFieldByKeywords(r, 5, 'skeletal muscle', 'smm'), 0),
        leanMass: parseNum(getFieldByKeywords(r, 6, 'lean body mass'), 0),
        visceral: Math.round(parseNum(getFieldByKeywords(r, 7, 'visceral fat level', 'ไขมันช่องท้อง'), 0)),
        waterPct: parseNum(getFieldByKeywords(r, 11, 'body water (%)'), 0),
        waterKg: parseNum(getFieldByKeywords(r, 12, 'body water (kg)'), 0),
        icf: parseNum(getFieldByKeywords(r, 13, 'intracellular'), 0),
        ecf: parseNum(getFieldByKeywords(r, 14, 'extracellular'), 0),
        proteinPct: parseNum(getFieldByKeywords(r, 15, 'protein (%)'), 0),
        mineralKg: parseNum(getFieldByKeywords(r, 17, 'mineral'), 0),
        bioAge: Math.round(parseNum(getFieldByKeywords(r, 18, 'bio age'), 0)),
        bwi: parseNum(getFieldByKeywords(r, 19, 'bwi'), 0),
        bmr: parseNum(getFieldByKeywords(r, 20, 'bmr'), 0),
        tee: parseNum(getFieldByKeywords(r, 21, 'tee'), 0),
        waistCm: parseNum(getFieldByKeywords(r, 22, 'abdominal', 'waist'), 0),
        whr: parseNum(getFieldByKeywords(r, 23, 'waist to hip'), 0),
        apt: parseNum(getFieldByKeywords(r, 24, 'anterior pelvic tilt', 'pelvic', 'apt'), 0),
        shoulderDeg: parseNum(getFieldByKeywords(r, 25, 'shoulder imbalance'), 0),
        thighCm: parseNum(getFieldByKeywords(r, 26, 'thigh'), 0),
        leftArmLean: parseNum(getFieldByKeywords(r, 27, 'left arm lean'), 0),
        rightArmLean: parseNum(getFieldByKeywords(r, 28, 'right arm lean'), 0),
        torsoLean: parseNum(getFieldByKeywords(r, 29, 'torso lean'), 0),
        leftLegLean: parseNum(getFieldByKeywords(r, 30, 'left leg lean'), 0),
        rightLegLean: parseNum(getFieldByKeywords(r, 31, 'right leg lean'), 0),
        leftArmFat: parseNum(getFieldByKeywords(r, 32, 'left arm fat'), 0),
        rightArmFat: parseNum(getFieldByKeywords(r, 33, 'right arm fat'), 0),
        torsoFat: parseNum(getFieldByKeywords(r, 34, 'torso fat'), 0),
        leftLegFat: parseNum(getFieldByKeywords(r, 35, 'left leg fat'), 0),
        rightLegFat: parseNum(getFieldByKeywords(r, 36, 'right leg fat'), 0),
        notes: noteStr === '0' ? '' : noteStr,
      };
    })
    .filter((item) => item.date && /^\d{2}\/\d{2}\/\d{4}$/.test(item.date) && item.weight > 0)
    .sort((a, b) => toIsoDate(b.date).localeCompare(toIsoDate(a.date)));
}

export function parseSleepData(rows: RawSheetRow[]): SleepEntry[] {
  return rows
    .map((r): SleepEntry => {
      const raw = r._raw || [];
      const noteVal = getFieldByKeywords(r, 15, 'notes', 'หมายเหตุ');
      const noteStr = String(noteVal ?? '').trim();
      return {
        date: toDisplayDate(raw[0]),
        bedtime: String(raw[1] || '').trim(),
        wakeUp: String(raw[2] || '').trim(),
        totalSleep: String(getFieldByKeywords(r, 3, 'total sleep', 'เวลานอนรวม') || '').trim(),
        score: Math.round(parseNum(getFieldByKeywords(r, 4, 'sleep score', 'คะแนน'), 0)),
        deepSleep: String(getFieldByKeywords(r, 5, 'deep sleep', 'หลับลึก') || '').trim(),
        lightSleep: String(getFieldByKeywords(r, 6, 'light sleep') || '').trim(),
        remSleep: String(getFieldByKeywords(r, 7, 'rem sleep') || '').trim(),
        awakeTimes: Math.round(parseNum(getFieldByKeywords(r, 8, 'awake'), 0)),
        deepContinuity: Math.round(parseNum(getFieldByKeywords(r, 9, 'continuity'), 0)),
        breathingQuality: Math.round(parseNum(getFieldByKeywords(r, 10, 'breathing'), 0)),
        avgHr: Math.round(parseNum(getFieldByKeywords(r, 11, 'avg sleep hr', 'หัวใจ'), 0)),
        avgHrv: Math.round(parseNum(getFieldByKeywords(r, 12, 'hrv'), 0)),
        spo2: (() => {
          const rawSpo2 = parseNum(getFieldByKeywords(r, 13, 'spo2'), 0);
          return rawSpo2 > 0 && rawSpo2 <= 1 ? Math.round(rawSpo2 * 100) : Math.round(rawSpo2);
        })(),
        respRate: Math.round(parseNum(getFieldByKeywords(r, 14, 'respiratory'), 0)),
        notes: noteStr === '0' ? '' : noteStr,
      };
    })
    .filter((item) => item.date && /^\d{2}\/\d{2}\/\d{4}$/.test(item.date) && (item.score > 0 || Boolean(item.totalSleep)))
    .sort((a, b) => toIsoDate(b.date).localeCompare(toIsoDate(a.date)));
}

export function parseGymData(
  rows: RawSheetRow[],
  weeklyPlanRows: RawSheetRow[] = [],
  weeklyPlanCols: string[] = []
): GymEntry[] {
  const parsedGym = rows
    .map((r): GymEntry => {
      const raw = r._raw || [];
      return {
        logId: String(raw[0] || '').trim(),
        date: toDisplayDate(raw[1]),
        dayOfWeek: String(raw[2] || '').trim(),
        done: String(raw[3]).toUpperCase() === 'TRUE',
        exercise: String(raw[4] || '').trim(),
        targetMuscle: String(raw[5] || '').trim(),
        setsReps: String(raw[6] || '').trim(),
        topWeight: parseNum(raw[7], 0),
        actualWeights: String(raw[8] || '').trim(),
        cues: String(raw[9] || '').trim(),
      };
    })
    .filter((item) => Boolean(item.exercise));

  if (
    weeklyPlanRows.length > 0 &&
    hasAnyExpectedHeader(weeklyPlanRows, weeklyPlanCols, 'planid', 'dayofweek', 'programtitle', 'focusprogram')
  ) {
    const coveredDays = new Set(parsedGym.map((g) => g.dayOfWeek));
    const latestDate = parsedGym.map((g) => g.date).find(Boolean) || '';
    for (const r of weeklyPlanRows) {
      const planId = String(getFieldByKeywords(r, 0, 'planid', 'id') || '').trim();
      const dayOfWeek = String(getFieldByKeywords(r, 1, 'dayofweek', 'วัน') || '').trim();
      const programTitle = String(
        getFieldByKeywords(r, 2, 'programtitle', 'focusprogram', 'program') || ''
      ).trim();
      const targetFocus = String(
        getFieldByKeywords(r, 3, 'targetfocus', 'targetdurationdist', 'target') || ''
      ).trim();
      const keySessions = String(
        getFieldByKeywords(r, 4, 'keysessions', 'notesprotocol', 'notes') || ''
      ).trim();
      if (!dayOfWeek || !programTitle || coveredDays.has(dayOfWeek)) continue;
      const isRest = /พัก|rest/i.test(programTitle);
      parsedGym.push({
        logId: planId || 'PLAN',
        date: latestDate,
        dayOfWeek,
        done: isRest,
        exercise: programTitle,
        targetMuscle: targetFocus || (isRest ? 'Recovery' : 'Weekly Plan'),
        setsReps: isRest ? 'Active Recovery' : '1 Session',
        topWeight: 0,
        actualWeights: '-',
        cues: keySessions,
      });
    }
  }

  return parsedGym.sort((a, b) => toIsoDate(b.date).localeCompare(toIsoDate(a.date)));
}

function normalizeClaimStatus(raw: unknown): InsuranceClaimStatus {
  const s = String(raw ?? '').trim().toLowerCase();
  if (!s || s === '-' || s === 'none' || s === 'n/a') return 'none';
  if (s === 'pending' || s === 'approved' || s === 'rejected') return s;
  if (s.includes('approve') || s.includes('อนุมัติ') || s.includes('paid')) return 'approved';
  if (s.includes('pend') || s.includes('รอ') || s.includes('submit')) return 'pending';
  if (s.includes('reject') || s.includes('ปฏิเสธ') || s.includes('deny')) return 'rejected';
  return 'none';
}

function parseRefBoundsFromRange(rangeRaw: unknown): [number, number] {
  const clean = String(rangeRaw ?? '').replace(/,/g, '').trim();
  if (!clean || clean === '-') return [0, 0];
  const lt = clean.match(/<\s*=?\s*(\d+(?:\.\d+)?)/);
  if (lt) return [0, Number(lt[1]) || 0];
  const gt = clean.match(/>\s*=?\s*(\d+(?:\.\d+)?)/);
  if (gt) return [Number(gt[1]) || 0, 0];
  const dash = clean.match(/(\d+(?:\.\d+)?)\s*[-–~]\s*(\d+(?:\.\d+)?)/);
  if (dash) return [Number(dash[1]) || 0, Number(dash[2]) || 0];
  return [0, 0];
}

function normalizeLabStatus(
  rawStatus: unknown,
  rawFlag: unknown,
  value: number,
  refMin: number,
  refMax: number
): LabResultStatus {
  const s = String(rawStatus ?? '').trim().toLowerCase();
  const fl = String(rawFlag ?? '').trim().toUpperCase();
  if (s === 'normal' || s === 'borderline' || s === 'abnormal') return s;
  if (s.includes('borderline') || s.startsWith('improving') || fl === 'B') return 'borderline';
  if (['H', 'L', 'HH', 'LL', 'A', 'ABNORMAL', 'CRITICAL'].includes(fl)) return 'abnormal';
  if (/^(above|below|high|low|abnormal)/.test(s)) return 'abnormal';
  if (/^(normal|no acute|calculated)/.test(s) || fl === 'N') return 'normal';
  if ((refMax > 0 && value > refMax) || (refMin > 0 && value < refMin)) return 'abnormal';
  return 'normal';
}

export function parseMedicalVisitsData(rows: RawSheetRow[], cols: string[] = []): MedicalVisitEntry[] {
  if (!hasAnyExpectedHeader(rows, cols, 'visitid', 'hospitalname', 'hospital', 'chiefcomplaint', 'diagnosis', 'โรงพยาบาล')) {
    return [];
  }
  return rows
    .map((r, idx): MedicalVisitEntry => {
      const visitId = String(getFieldByKeywords(r, 0, 'visitid') || `MV-${idx + 1}`).trim();
      const date = normalizeToIsoDate(getFieldByKeywords(r, 1, 'date', 'วันที่'));
      const totalCost = roundMoney(parseNum(getFieldByKeywords(r, -1, 'totalcostthb', 'totalcost', 'cost', 'ค่าใช้จ่าย'), 0));
      const insuranceClaimStatus = normalizeClaimStatus(
        getFieldByKeywords(r, -1, 'insuranceclaimstatus', 'claimstatus', 'สถานะเคลม')
      );
      const claimAmount = roundMoney(parseNum(getFieldByKeywords(r, -1, 'claimamountthb', 'claimamount', 'ยอดเคลม'), 0));
      const parsedNet = parseNum(getFieldByKeywords(r, -1, 'netoutofpocket'), -1);
      const netOutOfPocket =
        parsedNet >= 0 ? roundMoney(parsedNet) : computeNetOutOfPocket(totalCost, insuranceClaimStatus, claimAmount);

      const visitType = String(getFieldByKeywords(r, -1, 'visittype') || '').trim();
      const rawSymptoms = String(
        getFieldByKeywords(r, -1, 'symptoms', 'chiefcomplaintpanel', 'chiefcomplaint', 'อาการ') || ''
      ).trim();
      const symptoms = [visitType, rawSymptoms].filter((x) => x && x !== '-').join(' • ');
      const diagnosis =
        String(getFieldByKeywords(r, -1, 'diagnosis', 'keyfindingssummary', 'keyfindings', 'วินิจฉัย') || '').trim() ||
        symptoms;

      return {
        visitId,
        date,
        hospital: String(getFieldByKeywords(r, 2, 'hospitalname', 'hospital', 'clinic', 'โรงพยาบาล') || '').trim(),
        doctor: String(getFieldByKeywords(r, -1, 'doctor', 'แพทย์') || '').trim(),
        symptoms,
        diagnosis,
        totalCost,
        insuranceClaimStatus,
        claimAmount,
        netOutOfPocket,
        claimReceivedDate: normalizeToIsoDate(getFieldByKeywords(r, -1, 'claimreceiveddate')),
        externalRefId: String(getFieldByKeywords(r, -1, 'externalrefid') || `hh_visit_${visitId}`).trim(),
        claimRefId: String(getFieldByKeywords(r, -1, 'claimrefid') || `hh_claim_${visitId}`).trim(),
        attachmentDriveUrl: String(
          getFieldByKeywords(r, -1, 'attachmentdriveurl', 'attachmenturl', 'sourcefileurl') || ''
        ).trim(),
        notes: String(getFieldByKeywords(r, -1, 'notes', 'หมายเหตุ') || '').trim(),
        followUpDate: normalizeToIsoDate(getFieldByKeywords(r, -1, 'followupdate', 'followup', 'นัดติดตาม')),
      };
    })
    .filter((v) => Boolean(v.date && (v.hospital || v.diagnosis || v.symptoms)))
    .sort((a, b) => b.date.localeCompare(a.date));
}

export function parseMedicationsData(rows: RawSheetRow[], cols: string[] = []): MedicationEntry[] {
  if (!hasAnyExpectedHeader(rows, cols, 'medid', 'medicationname', 'ชื่อยา', 'dosage', 'dose')) {
    return [];
  }
  return rows
    .map((r, idx): MedicationEntry => {
      const baseName = String(getFieldByKeywords(r, -1, 'medicationname', 'drugname', 'ชื่อยา', 'name') || '').trim();
      const generic = String(getFieldByKeywords(r, -1, 'genericactiveingredient', 'generic') || '').trim();
      const fullName =
        generic && generic !== '-' && !baseName.toLowerCase().includes(generic.toLowerCase())
          ? `${baseName} (${generic})`
          : baseName;
      const doseRaw = String(getFieldByKeywords(r, -1, 'dosage', 'dose', 'ขนาด') || '').trim();
      const routeRaw = String(getFieldByKeywords(r, -1, 'route') || '').trim();
      const dosage = [doseRaw, routeRaw].filter((x) => x && x !== '-').join(' • ');

      const ongoingRaw = String(getFieldByKeywords(r, -1, 'isongoing', 'ongoing') ?? '').trim().toUpperCase();
      const statusRaw = String(getFieldByKeywords(r, -1, 'status') ?? '').trim().toUpperCase();
      const isOngoing =
        ongoingRaw === 'TRUE' ||
        ongoingRaw === '1' ||
        ongoingRaw === 'YES' ||
        (!ongoingRaw && statusRaw === 'ACTIVE');

      const phase = String(getFieldByKeywords(r, -1, 'phasesetting') || '').trim();
      const indication = String(getFieldByKeywords(r, -1, 'indicationpurpose', 'indication') || '').trim();
      const rawNotes = String(getFieldByKeywords(r, -1, 'notes', 'หมายเหตุ') || '').trim();
      const notes = [phase, indication, rawNotes].filter((x) => x && x !== '-').join(' • ');

      return {
        medId: String(getFieldByKeywords(r, 0, 'medid') || `MED-${idx + 1}`).trim(),
        name: baseName === '-' ? '' : fullName,
        dosage,
        schedule: String(getFieldByKeywords(r, -1, 'schedule', 'frequency', 'ความถี่', 'เวลา') || '').trim(),
        startDate: normalizeToIsoDate(getFieldByKeywords(r, -1, 'startdate', 'วันที่เริ่ม', 'start')),
        endDate: normalizeToIsoDate(getFieldByKeywords(r, -1, 'enddate', 'วันที่สิ้นสุด', 'end')),
        isOngoing,
        linkedVisitId: String(getFieldByKeywords(r, -1, 'linkedvisitid', 'visitid') || '').trim(),
        cost: roundMoney(parseNum(getFieldByKeywords(r, -1, 'cost', 'ราคา'), 0)),
        notes,
      };
    })
    .filter((m) => Boolean(m.name));
}

export function parseVaccinesData(rows: RawSheetRow[], cols: string[] = []): VaccineEntry[] {
  if (!hasAnyExpectedHeader(rows, cols, 'vaccineid', 'vaxid', 'vaccinename', 'วัคซีน', 'dateadministered', 'nextboosterdate')) {
    return [];
  }
  return rows
    .map((r, idx): VaccineEntry => {
      const vaccineId = String(getFieldByKeywords(r, 0, 'vaccineid', 'vaxid') || `VAX-${idx + 1}`).trim();
      return {
        vaccineId,
        name: String(getFieldByKeywords(r, 1, 'vaccinename', 'วัคซีน', 'name') || '').trim(),
        doseNumber: Math.max(1, Math.round(parseNum(getFieldByKeywords(r, 2, 'dosenumber', 'dose'), 1))),
        dateAdministered: normalizeToIsoDate(getFieldByKeywords(r, 3, 'dateadministered', 'date')),
        hospital: String(getFieldByKeywords(r, -1, 'hospitalname', 'hospital', 'โรงพยาบาล') || '').trim(),
        nextBoosterDate: normalizeToIsoDate(getFieldByKeywords(r, -1, 'nextboosterdate', 'booster')),
        lotNumber: String(getFieldByKeywords(r, -1, 'lotnumber', 'lot') || '').trim(),
        cost: roundMoney(parseNum(getFieldByKeywords(r, -1, 'cost', 'ราคา'), 0)),
        externalRefId: String(getFieldByKeywords(r, -1, 'externalrefid') || `hh_vax_${vaccineId}`).trim(),
      };
    })
    .filter((v) => Boolean(v.name && v.dateAdministered))
    .sort((a, b) => b.dateAdministered.localeCompare(a.dateAdministered));
}

export function parseLabResultsData(rows: RawSheetRow[], cols: string[] = []): LabResultEntry[] {
  if (!hasAnyExpectedHeader(rows, cols, 'labid', 'testname', 'metricname', 'panelname', 'referencerange')) {
    return [];
  }
  return rows
    .map((r, idx): LabResultEntry => {
      const rawResultField = getFieldByKeywords(r, -1, 'result', 'value', 'ผลตรวจ', 'ผลลัพธ์');
      const rawResultStr = String(rawResultField ?? '').trim();
      const value = parseNum(rawResultField, 0);
      const [rangeMin, rangeMax] = parseRefBoundsFromRange(getFieldByKeywords(r, -1, 'referencerange'));
      const rawMin = getFieldByKeywords(r, -1, 'refmin', 'min');
      const rawMax = getFieldByKeywords(r, -1, 'refmax', 'max');
      const refMin = rawMin !== undefined && String(rawMin).trim() !== '-' ? parseNum(rawMin, rangeMin) : rangeMin;
      const refMax = rawMax !== undefined && String(rawMax).trim() !== '-' ? parseNum(rawMax, rangeMax) : rangeMax;
      const unitRaw = String(getFieldByKeywords(r, -1, 'unit', 'หน่วย') || '').trim();
      const rawStatus = String(getFieldByKeywords(r, -1, 'status') ?? '').trim();
      const displayUnit =
        !rawResultStr && /^imaging$/i.test(unitRaw) && rawStatus
          ? `Imaging • ${rawStatus}`
          : unitRaw === '-'
            ? ''
            : unitRaw;
      return {
        labId: String(getFieldByKeywords(r, 0, 'labid') || `LAB-${idx + 1}`).trim(),
        date: normalizeToIsoDate(getFieldByKeywords(r, 1, 'date', 'วันที่')),
        facility: String(getFieldByKeywords(r, -1, 'hospitalname', 'facility', 'โรงพยาบาล', 'clinic') || '').trim(),
        metricName: String(getFieldByKeywords(r, -1, 'testname', 'metricname', 'metric', 'รายการตรวจ') || '').trim(),
        value,
        unit: displayUnit,
        refMin,
        refMax,
        status: normalizeLabStatus(
          rawStatus,
          getFieldByKeywords(r, -1, 'flag'),
          value,
          refMin,
          refMax
        ),
      };
    })
    .filter((l) => Boolean(l.date && l.metricName && l.metricName !== '-'))
    .sort((a, b) => b.date.localeCompare(a.date));
}

export function parseIceProfileData(rows: RawSheetRow[], cols: string[] = []): IceProfile | undefined {
  if (!hasAnyExpectedHeader(rows, cols, 'bloodtype', 'กรุ๊ปเลือด', 'drugallergies', 'emergencycontact', 'insurancepolicyno')) {
    return undefined;
  }
  const first = rows.find((r) => (r._raw || []).some((cell) => String(cell || '').trim().length > 0));
  if (!first) return undefined;
  return {
    bloodType: String(getFieldByKeywords(first, 0, 'bloodtype', 'กรุ๊ปเลือด') || DEFAULT_ICE_PROFILE.bloodType).trim(),
    drugAllergies: String(getFieldByKeywords(first, 1, 'drugallergies', 'แพ้ยา') || DEFAULT_ICE_PROFILE.drugAllergies).trim(),
    foodAllergies: String(getFieldByKeywords(first, 2, 'foodallergies', 'แพ้อาหาร') || DEFAULT_ICE_PROFILE.foodAllergies).trim(),
    chronicConditions: String(getFieldByKeywords(first, 3, 'chronicconditions', 'โรคประจำตัว') || DEFAULT_ICE_PROFILE.chronicConditions).trim(),
    emergencyContactName: String(getFieldByKeywords(first, 4, 'emergencycontactname', 'contactname') || DEFAULT_ICE_PROFILE.emergencyContactName).trim(),
    emergencyContactPhone: String(getFieldByKeywords(first, 5, 'emergencycontactphone', 'phone') || DEFAULT_ICE_PROFILE.emergencyContactPhone).trim(),
    insurancePolicyNo: String(getFieldByKeywords(first, 6, 'insurancepolicyno', 'policy') || DEFAULT_ICE_PROFILE.insurancePolicyNo).trim(),
    insuranceHotline: String(getFieldByKeywords(first, 7, 'insurancehotline', 'hotline') || DEFAULT_ICE_PROFILE.insuranceHotline).trim(),
    socialSecurityHospital: String(getFieldByKeywords(first, 8, 'socialsecurityhospital', 'sso') || DEFAULT_ICE_PROFILE.socialSecurityHospital).trim(),
  };
}

// Activity file (.fit / .tcx) parsing - see docs/ARCHITECTURE_CURVE_ENGINE.md
export { parseActivityFile } from './activity';

