import type {
  BodyCompEntry,
  GymEntry,
  MealEntry,
  RawSheetRow,
  SleepEntry,
  WorkoutEntry,
} from '../types/health';
import { parseNum, toDisplayDate, toIsoDate } from './format';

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

export function parseGvizJson(json: GvizJson | null | undefined): ParsedGvizTable {
  if (!json || !json.table || !json.table.rows) return { cols: [], rows: [] };
  const cols = (json.table.cols || []).map((c) => (c.label || '').trim());
  const rows: RawSheetRow[] = json.table.rows.map((r) => {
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
  for (const key of Object.keys(rowObj)) {
    if (key === '_raw') continue;
    const lower = key.toLowerCase();
    if (keywords.some((kw) => lower.includes(kw.toLowerCase()))) {
      const val = rowObj[key];
      if (!Array.isArray(val)) return val;
    }
  }
  return raw[fallbackIdx];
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
        spo2: Math.round(parseNum(getFieldByKeywords(r, 13, 'spo2'), 0)),
        respRate: Math.round(parseNum(getFieldByKeywords(r, 14, 'respiratory'), 0)),
        notes: noteStr === '0' ? '' : noteStr,
      };
    })
    .filter((item) => item.date && /^\d{2}\/\d{2}\/\d{4}$/.test(item.date) && (item.score > 0 || Boolean(item.totalSleep)))
    .sort((a, b) => toIsoDate(b.date).localeCompare(toIsoDate(a.date)));
}

export function parseGymData(rows: RawSheetRow[]): GymEntry[] {
  return rows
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
    .filter((item) => Boolean(item.exercise))
    .sort((a, b) => toIsoDate(b.date).localeCompare(toIsoDate(a.date)));
}
