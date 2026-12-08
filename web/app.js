/**
 * HealthHub Crystal v6.1 — Full-Telemetry Web & Desktop Executive Suite
 * Dynamically maps all 6 Google Sheets tabs:
 *   1. 📊 DASHBOARD
 *   2. 🥗 NUTRITION (55 Columns: Macros + 44 Micronutrients & Bioactives)
 *   3. 🏃 WORKOUT (20 Columns: Trail/Run Dynamics, TE, Recovery, Power)
 *   4. ⚖️ BODYCOMP (38 Columns: Multi-Device + Visbody 3D Posture + Evolt 360 Segmental)
 *   5. 😴 SLEEP (16 Columns: Deep/Light/REM, HRV, RHR, SpO2, Breathing)
 *   6. 💪 GYM_CHECKLIST (10 Columns: Chronological Strength Log + Personal Records)
 */

const DEFAULT_SPREADSHEET_ID = 'YOUR_GOOGLE_SPREADSHEET_ID';
const DEFAULT_GAS_URL = 'https://script.google.com/macros/s/AKfycbzHealthHubV4SyncEndpoint/exec';
const TEMPLATE_COPY_URL = 'https://docs.google.com/spreadsheets/d/YOUR_GOOGLE_SPREADSHEET_ID/copy';

const DEFAULT_BMR_KCAL = 1458; // Latest calibrated Visbody baseline (dynamically overridden from BODYCOMP)
const NEAT_KCAL = 400;
const TEF_FACTOR = 0.10;
const PROTEIN_TARGET_G = 120;

let appState = {
  spreadsheetId: localStorage.getItem('healthhub_sheet_id') || DEFAULT_SPREADSHEET_ID,
  gasUrl: localStorage.getItem('healthhub_gas_url') || DEFAULT_GAS_URL,
  activeView: 'overview',
  periodMode: 'day', // 'day' | 'week' | 'month'
  nutritionScope: 'period',
  workoutFilter: 'all',
  bodyDeviceFilter: 'all',
  gymMuscleFilter: 'all',
  selectedDate: '',
  selectedWeek: '',
  selectedMonth: '',
  dates: [],
  weeks: [],
  months: [],
  dashboardData: [],
  nutritionData: [],
  nutritionHeaders: [],
  workoutData: [],
  bodycompData: [],
  sleepData: [],
  gymData: [],
  charts: {
    macro: null,
    energy: null,
    workoutTrend: null,
    bodyCompTrend: null,
    sleepTrend: null
  }
};

document.addEventListener('DOMContentLoaded', () => {
  if (window.lucide) lucide.createIcons();
  updateHeaderDbInfo();
  syncData();
});

document.addEventListener('keydown', (e) => {
  if (e.key === 'Escape') {
    ['settingsModal', 'addMealModal', 'ecosystemModal', 'reelModal'].forEach(id => {
      const el = document.getElementById(id);
      if (el && !el.classList.contains('hidden')) el.classList.add('hidden');
    });
  }
});

function showCrystalToast(message, type = 'info') {
  const container = document.getElementById('crystalToastContainer');
  if (!container) return;
  const styles = {
    success: 'border-emerald-400/40 text-emerald-200',
    error: 'border-rose-400/45 text-rose-200',
    info: 'border-sky-400/40 text-sky-100'
  };
  const dotColors = {
    success: 'bg-emerald-400',
    error: 'bg-rose-400',
    info: 'bg-sky-400'
  };
  const toast = document.createElement('div');
  toast.className = `crystal-toast pointer-events-auto crystal-card rounded-2xl px-4 py-3 text-xs font-medium flex items-center gap-2.5 border ${styles[type] || styles.info}`;
  toast.innerHTML = `<span class="w-2 h-2 rounded-full shrink-0 ${dotColors[type] || dotColors.info}"></span><span class="leading-snug">${message}</span>`;
  container.appendChild(toast);
  setTimeout(() => {
    toast.style.opacity = '0';
    toast.style.transform = 'translateY(8px)';
    toast.style.transition = 'all 0.2s ease';
    setTimeout(() => toast.remove(), 220);
  }, 3600);
}

function updateHeaderDbInfo() {
  const isMaster = appState.spreadsheetId === DEFAULT_SPREADSHEET_ID;
  const idEl = document.getElementById('sheetIdDisplay');
  if (idEl) idEl.textContent = `ID: ${appState.spreadsheetId.slice(0, 8)}...${appState.spreadsheetId.slice(-4)}`;
  const badge = document.getElementById('sheetBadge');
  if (badge) {
    badge.textContent = isMaster ? 'Master Hub' : 'Custom Sheet';
    badge.className = isMaster
      ? 'text-[10px] font-bold px-2.5 py-0.5 rounded-full bg-emerald-400/15 text-emerald-300 border border-emerald-400/30'
      : 'text-[10px] font-bold px-2.5 py-0.5 rounded-full bg-amber-400/15 text-amber-300 border border-amber-400/30';
  }
  const link = document.getElementById('openSheetLink');
  if (link) link.href = `https://docs.google.com/spreadsheets/d/${appState.spreadsheetId}/edit`;
}

function extractSpreadsheetId(input) {
  if (!input) return DEFAULT_SPREADSHEET_ID;
  const trimmed = input.trim();
  const match = trimmed.match(/\/spreadsheets\/d\/([a-zA-Z0-9-_]+)/);
  if (match && match[1]) return match[1];
  if (!trimmed.includes('/') && trimmed.length > 20) return trimmed;
  return DEFAULT_SPREADSHEET_ID;
}

function toDisplayDate(raw) {
  if (!raw) return '';
  const clean = String(raw).trim().replace(/['"]/g, '');
  const dateToken = clean.split(/[\sT]/)[0];
  if (dateToken.includes('/')) return dateToken;
  if (dateToken.includes('-')) {
    const parts = dateToken.split('-');
    if (parts.length === 3) return `${parts[2]}/${parts[1]}/${parts[0]}`;
  }
  return dateToken;
}

function toIsoDate(raw) {
  if (!raw) return '';
  const display = toDisplayDate(raw);
  const parts = display.split('/');
  if (parts.length === 3) {
    return `${parts[2]}-${parts[1].padStart(2, '0')}-${parts[0].padStart(2, '0')}`;
  }
  return raw;
}

function parseNum(val, fallback = 0) {
  if (val === null || val === undefined) return fallback;
  const s = String(val).replace(/,/g, '').replace(/%/g, '').trim();
  if (!s || s === '-') return fallback;
  const n = parseFloat(s);
  return isNaN(n) ? fallback : n;
}

function escapeHtml(str) {
  return String(str || '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

function getActiveBmr() {
  const latestWithBmr = appState.bodycompData.find(b => b.bmr > 800);
  if (latestWithBmr) {
    return { bmr: Math.round(latestWithBmr.bmr), source: latestWithBmr.source };
  }
  return { bmr: DEFAULT_BMR_KCAL, source: 'Baseline' };
}

function getActiveBmrKcal() {
  return getActiveBmr().bmr;
}

async function fetchSheetData(sheetName) {
  const encodedSheet = encodeURIComponent(sheetName);
  const url = `https://docs.google.com/spreadsheets/d/${appState.spreadsheetId}/gviz/tq?sheet=${encodedSheet}`;
  try {
    const res = await fetch(url);
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    const text = await res.text();
    const start = text.indexOf('{');
    const end = text.lastIndexOf('}');
    if (start !== -1 && end !== -1) {
      const json = JSON.parse(text.substring(start, end + 1));
      return parseGvizJson(json);
    }
    return { cols: [], rows: [] };
  } catch (err) {
    console.warn(`Error fetching ${sheetName}:`, err);
    return { cols: [], rows: [] };
  }
}

function parseGvizJson(json) {
  if (!json || !json.table || !json.table.rows) return { cols: [], rows: [] };
  const cols = (json.table.cols || []).map(c => (c.label || '').trim());
  const rows = json.table.rows.map(r => {
    const row = {};
    (r.c || []).forEach((cell, idx) => {
      const colName = cols[idx] || `col_${idx}`;
      row[colName] = cell ? (cell.f !== undefined && cell.f !== null ? cell.f : (cell.v !== undefined && cell.v !== null ? cell.v : '')) : '';
    });
    row._raw = (r.c || []).map(c => c ? (c.f !== undefined && c.f !== null ? c.f : (c.v !== undefined && c.v !== null ? c.v : '')) : '');
    return row;
  });
  return { cols, rows };
}

async function syncData() {
  const syncBtn = document.getElementById('syncBtn');
  const syncIcon = document.getElementById('syncIcon');
  const syncText = document.getElementById('syncText');

  syncBtn.disabled = true;
  syncIcon.classList.add('animate-spin');
  syncText.textContent = 'กำลังซิงค์...';

  try {
    const [dashRes, nutRes, wkRes, bodyRes, sleepRes, gymRes] = await Promise.all([
      fetchSheetData('📊 DASHBOARD'),
      fetchSheetData('🥗 NUTRITION'),
      fetchSheetData('🏃 WORKOUT'),
      fetchSheetData('⚖️ BODYCOMP'),
      fetchSheetData('😴 SLEEP'),
      fetchSheetData('💪 GYM_CHECKLIST')
    ]);

    appState.dashboardData = dashRes.rows;
    appState.nutritionHeaders = nutRes.cols;
    appState.nutritionData = parseNutritionData(nutRes.rows, nutRes.cols);
    appState.workoutData = parseWorkoutData(wkRes.rows);
    appState.bodycompData = parseBodycompData(bodyRes.rows);
    appState.sleepData = parseSleepData(sleepRes.rows);
    appState.gymData = parseGymData(gymRes.rows);

    extractAvailableDates();
    updateNavBadges();
    renderDateSelector();
    renderOverview();
    renderActiveWorkspace();

    const now = new Date();
    const timeStr = `${now.toLocaleDateString('th-TH')} ${now.toLocaleTimeString('th-TH', { hour: '2-digit', minute: '2-digit' })}`;
    document.getElementById('lastSyncLabel').textContent = `ซิงค์ล่าสุด: ${timeStr}`;
    localStorage.setItem('healthhub_last_sync', timeStr);
    showCrystalToast(`ซิงค์ข้อมูลครบ 6 แท็บแล้ว (${appState.nutritionData.length} มื้อ, ${appState.workoutData.length} กิจกรรม, ${appState.gymData.length} เซ็ตเวท)`, 'success');
  } catch (e) {
    console.error('Sync failed:', e);
    showCrystalToast('เกิดข้อผิดพลาดในการดึงข้อมูลจาก Google Sheets: ' + e.message, 'error');
  } finally {
    syncBtn.disabled = false;
    syncIcon.classList.remove('animate-spin');
    syncText.textContent = 'ซิงค์ชีต';
  }
}

function updateNavBadges() {
  const setTxt = (id, val) => { const el = document.getElementById(id); if (el) el.textContent = val; };
  setTxt('navCount-nutrition', appState.nutritionData.length);
  setTxt('navCount-workout', appState.workoutData.length);
  setTxt('navCount-bodycomp', appState.bodycompData.length);
  setTxt('navCount-sleep', appState.sleepData.length);
  setTxt('navCount-gym', appState.gymData.length);
}

function formatMacroNum(val) {
  const num = Number(val) || 0;
  return Number.isInteger(num) ? num : Number(num.toFixed(1));
}

function getFieldByKeywords(rowObj, fallbackIdx, ...keywords) {
  const raw = rowObj._raw || [];
  for (const key of Object.keys(rowObj)) {
    if (key === '_raw') continue;
    const lower = key.toLowerCase();
    if (keywords.some(kw => lower.includes(kw.toLowerCase()))) {
      return rowObj[key];
    }
  }
  return raw[fallbackIdx];
}

// ============================================================================
// DATA PARSERS — FULL SCHEMA EXTRACTION (55 / 20 / 38 / 16 / 10 COLS)
// ============================================================================

function parseNutritionData(rows, cols = []) {
  const noteIdx = cols.findIndex(h => /หมายเหตุ|note/i.test(h));
  const resolvedNoteIdx = noteIdx >= 0 ? noteIdx : Math.max(10, cols.length - 1);

  return rows.map(r => {
    const raw = r._raw || [];
    const micros = {};
    const maxCol = Math.min(resolvedNoteIdx, raw.length, cols.length || raw.length);
    for (let i = 10; i < maxCol; i++) {
      const header = cols[i] || '';
      if (!header || /^col_\d+$/.test(header)) continue;
      const val = parseNum(raw[i], 0);
      if (val > 0) micros[header] = val;
    }

    const noteVal = (r['หมายเหตุ'] !== undefined ? r['หมายเหตุ'] : raw[resolvedNoteIdx]) || '';
    return {
      date: toDisplayDate(raw[0]),
      mealType: raw[1] || 'มื้อหลัก',
      menu: raw[2] || '',
      calories: Math.round(parseNum(raw[3], 0)),
      protein: parseNum(raw[4], 0),
      carbs: parseNum(raw[5], 0),
      fat: parseNum(raw[6], 0),
      sugar: parseNum(raw[7], 0),
      fiber: parseNum(raw[8], 0),
      sodium: Math.round(parseNum(raw[9], 0)),
      micros,
      note: String(noteVal).trim() === '0' ? '' : String(noteVal).trim()
    };
  })
    .filter(item => item.date && /^\d{2}\/\d{2}\/\d{4}$/.test(item.date) && item.menu)
    .sort((a, b) => toIsoDate(b.date).localeCompare(toIsoDate(a.date)));
}

function parseWorkoutData(rows) {
  return rows.map(r => {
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
      notes: String(getFieldByKeywords(r, 19, 'notes', 'หมายเหตุ') || '').trim()
    };
  })
    .filter(item => item.date && /^\d{2}\/\d{2}\/\d{4}$/.test(item.date) && item.type)
    .sort((a, b) => toIsoDate(b.date).localeCompare(toIsoDate(a.date)));
}

function parseBodycompData(rows) {
  return rows.map(r => {
    const raw = r._raw || [];
    const noteVal = getFieldByKeywords(r, raw.length - 1, 'coach comments', 'notes', 'หมายเหตุ');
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
      notes: String(noteVal || '').trim() === '0' ? '' : String(noteVal || '').trim()
    };
  })
    .filter(item => item.date && /^\d{2}\/\d{2}\/\d{4}$/.test(item.date) && item.weight > 0)
    .sort((a, b) => toIsoDate(b.date).localeCompare(toIsoDate(a.date)));
}

function parseSleepData(rows) {
  return rows.map(r => {
    const raw = r._raw || [];
    const noteVal = getFieldByKeywords(r, 15, 'notes', 'หมายเหตุ');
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
      notes: String(noteVal || '').trim() === '0' ? '' : String(noteVal || '').trim()
    };
  })
    .filter(item => item.date && /^\d{2}\/\d{2}\/\d{4}$/.test(item.date) && (item.score > 0 || item.totalSleep))
    .sort((a, b) => toIsoDate(b.date).localeCompare(toIsoDate(a.date)));
}

function parseGymData(rows) {
  return rows.map(r => {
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
      cues: String(raw[9] || '').trim()
    };
  })
    .filter(item => item.exercise)
    .sort((a, b) => toIsoDate(b.date).localeCompare(toIsoDate(a.date)));
}

function getWeekMetaFromDisplayDate(displayDate) {
  const iso = toIsoDate(displayDate);
  const parts = iso.split('-').map(Number);
  if (parts.length !== 3 || parts.some(isNaN)) return null;
  const d = new Date(Date.UTC(parts[0], parts[1] - 1, parts[2]));
  const dayNum = d.getUTCDay() || 7; // Mon=1..Sun=7
  const mon = new Date(d);
  mon.setUTCDate(d.getUTCDate() - (dayNum - 1));
  const sun = new Date(mon);
  sun.setUTCDate(mon.getUTCDate() + 6);

  // ISO week number
  const thu = new Date(mon);
  thu.setUTCDate(mon.getUTCDate() + 3);
  const yearStart = new Date(Date.UTC(thu.getUTCFullYear(), 0, 1));
  const weekNo = Math.ceil((((thu - yearStart) / 86400000) + 1) / 7);
  const pad2 = n => String(n).padStart(2, '0');
  const key = `${thu.getUTCFullYear()}-W${pad2(weekNo)}`;
  const startLabel = `${pad2(mon.getUTCDate())}/${pad2(mon.getUTCMonth() + 1)}`;
  const endLabel = `${pad2(sun.getUTCDate())}/${pad2(sun.getUTCMonth() + 1)}/${sun.getUTCFullYear()}`;
  return { key, weekNo, label: `W${pad2(weekNo)}: ${startLabel}–${endLabel}` };
}

function formatThaiMonthShort(ym) {
  const [y, m] = String(ym || '').split('-');
  const names = ['', 'ม.ค.', 'ก.พ.', 'มี.ค.', 'เม.ย.', 'พ.ค.', 'มิ.ย.', 'ก.ค.', 'ส.ค.', 'ก.ย.', 'ต.ค.', 'พ.ย.', 'ธ.ค.'];
  const idx = parseInt(m, 10) || 0;
  return idx >= 1 && idx <= 12 ? `${names[idx]} ${y}` : ym;
}

function extractAvailableDates() {
  const dateSet = new Set();
  const isValid = (d) => d && /^\d{2}\/\d{2}\/\d{4}$/.test(d);
  appState.dashboardData.forEach(r => { const d = toDisplayDate((r._raw || [])[1]); if (isValid(d)) dateSet.add(d); });
  appState.nutritionData.forEach(item => { if (isValid(item.date)) dateSet.add(item.date); });
  appState.workoutData.forEach(item => { if (isValid(item.date)) dateSet.add(item.date); });
  appState.dates = Array.from(dateSet).sort((a, b) => toIsoDate(b).localeCompare(toIsoDate(a)));

  // Build available Weeks (Mon-Sun) and Months from actual dates
  const weekMap = new Map();
  const monthMap = new Map();
  appState.dates.forEach(d => {
    const wk = getWeekMetaFromDisplayDate(d);
    if (wk) {
      if (!weekMap.has(wk.key)) weekMap.set(wk.key, { ...wk, dates: [] });
      weekMap.get(wk.key).dates.push(d);
    }
    const ym = toIsoDate(d).slice(0, 7);
    if (ym && ym.length === 7) {
      if (!monthMap.has(ym)) monthMap.set(ym, { key: ym, label: formatThaiMonthShort(ym), dates: [] });
      monthMap.get(ym).dates.push(d);
    }
  });

  appState.weeks = Array.from(weekMap.values()).sort((a, b) => b.key.localeCompare(a.key));
  appState.months = Array.from(monthMap.values()).sort((a, b) => b.key.localeCompare(a.key));

  if (appState.dates.length > 0 && !appState.dates.includes(appState.selectedDate)) {
    appState.selectedDate = appState.dates[0];
  }
  if (appState.weeks.length > 0 && !appState.weeks.some(w => w.key === appState.selectedWeek)) {
    appState.selectedWeek = appState.weeks[0].key;
  }
  if (appState.months.length > 0 && !appState.months.some(m => m.key === appState.selectedMonth)) {
    appState.selectedMonth = appState.months[0].key;
  }
}

function setPeriodMode(mode) {
  if (!['day', 'week', 'month'].includes(mode)) return;
  appState.periodMode = mode;
  ['day', 'week', 'month'].forEach(m => {
    const btn = document.getElementById(`periodMode-${m}`);
    if (!btn) return;
    btn.className = m === mode
      ? 'px-2.5 py-1.5 rounded-lg font-bold bg-sky-400/20 text-sky-300 border border-sky-400/40 cursor-pointer transition'
      : 'px-2.5 py-1.5 rounded-lg font-semibold text-slate-400 hover:text-white border border-transparent cursor-pointer transition';
  });
  renderDateSelector();
  renderOverview();
  renderActiveWorkspace();
}

function renderDateSelector() {
  const select = document.getElementById('dateSelect');
  if (!select) return;
  select.innerHTML = '';

  if (appState.periodMode === 'week') {
    appState.weeks.forEach(w => {
      const opt = document.createElement('option');
      opt.value = w.key;
      opt.textContent = `${w.label} (${w.dates.length} วัน)`;
      opt.selected = (w.key === appState.selectedWeek);
      opt.className = 'bg-obsidian-card text-white';
      select.appendChild(opt);
    });
  } else if (appState.periodMode === 'month') {
    appState.months.forEach(m => {
      const opt = document.createElement('option');
      opt.value = m.key;
      opt.textContent = `${m.label} (${m.dates.length} วัน)`;
      opt.selected = (m.key === appState.selectedMonth);
      opt.className = 'bg-obsidian-card text-white';
      select.appendChild(opt);
    });
  } else {
    appState.dates.forEach(d => {
      const opt = document.createElement('option');
      opt.value = d;
      opt.textContent = d;
      opt.selected = (d === appState.selectedDate);
      opt.className = 'bg-obsidian-card text-white';
      select.appendChild(opt);
    });
  }
}

function onPeriodValueChanged(val) {
  if (appState.periodMode === 'week') appState.selectedWeek = val;
  else if (appState.periodMode === 'month') appState.selectedMonth = val;
  else appState.selectedDate = val;

  renderOverview();
  renderActiveWorkspace();
}

function onDateChanged(newDate) {
  appState.selectedDate = newDate;
  onPeriodValueChanged(newDate);
}

function getActivePeriodContext() {
  if (appState.periodMode === 'week') {
    const wk = appState.weeks.find(w => w.key === appState.selectedWeek) || appState.weeks[0];
    return {
      mode: 'week',
      modeLabel: 'รายสัปดาห์',
      title: wk ? wk.label : 'สัปดาห์ล่าสุด',
      dates: wk ? wk.dates : []
    };
  }
  if (appState.periodMode === 'month') {
    const mo = appState.months.find(m => m.key === appState.selectedMonth) || appState.months[0];
    return {
      mode: 'month',
      modeLabel: 'รายเดือน',
      title: mo ? mo.label : 'เดือนล่าสุด',
      dates: mo ? mo.dates : []
    };
  }
  return {
    mode: 'day',
    modeLabel: 'รายวัน',
    title: appState.selectedDate || 'ล่าสุด',
    dates: appState.selectedDate ? [appState.selectedDate] : []
  };
}

function computeSingleDayEnergy(date) {
  const dayMeals = appState.nutritionData.filter(m => m.date === date);
  const dayWorkouts = appState.workoutData.filter(w => w.date === date);
  const dashRow = appState.dashboardData.find(r => toDisplayDate((r._raw || [])[1]) === date);
  const rawDash = dashRow ? (dashRow._raw || []) : [];
  const { bmr } = getActiveBmr();

  let calIn = 0, protein = 0, carbs = 0, fat = 0, sugar = 0, fiber = 0, sodium = 0;
  const micros = {};

  if (dayMeals.length > 0) {
    dayMeals.forEach(m => {
      calIn += m.calories || 0;
      protein += m.protein || 0;
      carbs += m.carbs || 0;
      fat += m.fat || 0;
      sugar += m.sugar || 0;
      fiber += m.fiber || 0;
      sodium += m.sodium || 0;
      Object.entries(m.micros || {}).forEach(([k, v]) => {
        micros[k] = (micros[k] || 0) + v;
      });
    });
  } else if (rawDash[2] && parseInt(rawDash[2])) {
    calIn = parseInt(String(rawDash[2]).replace(/,/g, '')) || 0;
    const macroStr = String(rawDash[3] || '');
    const pM = macroStr.match(/([\d.]+)\s*P/i);
    const cM = macroStr.match(/([\d.]+)\s*C/i);
    const fM = macroStr.match(/([\d.]+)\s*F/i);
    protein = pM ? parseFloat(pM[1]) : 0;
    carbs = cM ? parseFloat(cM[1]) : 0;
    fat = fM ? parseFloat(fM[1]) : 0;
  }

  let activeBurn = dayWorkouts.reduce((acc, w) => acc + (w.calories || 0), 0);
  let workoutTitle = dayWorkouts.map(w => w.type).join(' + ') || 'วันพักฟื้น';
  if (activeBurn === 0 && rawDash[5]) {
    const m = String(rawDash[5]).match(/([\d,]+)\s*kcal/);
    if (m) activeBurn = parseInt(m[1].replace(/,/g, '')) || 0;
    workoutTitle = String(rawDash[5]);
  }

  const tef = Math.round(calIn * TEF_FACTOR);
  const calOut = bmr + NEAT_KCAL + tef + activeBurn;
  const calDeficit = calIn - calOut; // negative = deficit, positive = surplus

  return {
    date,
    calIn,
    calOut,
    calDeficit,
    activeBurn,
    tef,
    bmr,
    protein: formatMacroNum(protein),
    carbs: formatMacroNum(carbs),
    fat: formatMacroNum(fat),
    sugar: formatMacroNum(sugar),
    fiber: formatMacroNum(fiber),
    sodium,
    mealsCount: dayMeals.length,
    workoutsCount: dayWorkouts.length,
    workoutTitle,
    micros
  };
}

function computePeriodAggregate(dates) {
  const ordered = [...dates].sort((a, b) => toIsoDate(a).localeCompare(toIsoDate(b)));
  const dailyRows = ordered.map(d => computeSingleDayEnergy(d));
  const daysCount = Math.max(1, dailyRows.length);

  let calIn = 0, calOut = 0, calDeficit = 0, activeBurn = 0, tef = 0;
  let protein = 0, carbs = 0, fat = 0, sugar = 0, fiber = 0, sodium = 0;
  let mealsCount = 0, workoutsCount = 0, proteinGoalDays = 0;
  const micros = {};

  dailyRows.forEach(r => {
    calIn += r.calIn;
    calOut += r.calOut;
    calDeficit += r.calDeficit;
    activeBurn += r.activeBurn;
    tef += r.tef;
    protein += r.protein;
    carbs += r.carbs;
    fat += r.fat;
    sugar += r.sugar;
    fiber += r.fiber;
    sodium += r.sodium;
    mealsCount += r.mealsCount;
    workoutsCount += r.workoutsCount;
    if (r.protein >= PROTEIN_TARGET_G) proteinGoalDays++;
    Object.entries(r.micros).forEach(([k, v]) => {
      micros[k] = (micros[k] || 0) + v;
    });
  });

  return {
    dailyRows,
    daysCount: dailyRows.length,
    calIn,
    calOut,
    calDeficit,
    activeBurn,
    tef,
    protein: formatMacroNum(protein),
    carbs: formatMacroNum(carbs),
    fat: formatMacroNum(fat),
    sugar: formatMacroNum(sugar),
    fiber: formatMacroNum(fiber),
    sodium,
    mealsCount,
    workoutsCount,
    proteinGoalDays,
    avgCalIn: Math.round(calIn / daysCount),
    avgCalOut: Math.round(calOut / daysCount),
    avgDeficit: Math.round(calDeficit / daysCount),
    avgProtein: formatMacroNum(protein / daysCount),
    avgCarbs: formatMacroNum(carbs / daysCount),
    avgFat: formatMacroNum(fat / daysCount),
    avgSugar: formatMacroNum(sugar / daysCount),
    avgFiber: formatMacroNum(fiber / daysCount),
    avgSodium: Math.round(sodium / daysCount),
    estFatKg: Number((calDeficit / 7700).toFixed(2)),
    micros
  };
}

// ============================================================================
// 6-MODULE WORKSPACE ROUTER
// ============================================================================
const WORKSPACE_VIEWS = ['overview', 'nutrition', 'workout', 'bodycomp', 'sleep', 'gym'];

function switchWorkspace(view) {
  if (!WORKSPACE_VIEWS.includes(view)) view = 'overview';
  appState.activeView = view;

  WORKSPACE_VIEWS.forEach(v => {
    const btn = document.getElementById(`navBtn-${v}`);
    const section = document.getElementById(`view-${v}`);
    if (btn) {
      if (v === view) {
        btn.className = 'px-3.5 py-2 rounded-xl text-xs font-bold flex items-center gap-2 shrink-0 cursor-pointer transition bg-sky-400/20 text-sky-300 border border-sky-400/40';
      } else {
        btn.className = 'px-3.5 py-2 rounded-xl text-xs font-semibold flex items-center gap-2 shrink-0 cursor-pointer transition text-slate-400 hover:text-white hover:bg-white/5 border border-transparent';
      }
    }
    if (section) {
      if (v === view) section.classList.remove('hidden');
      else section.classList.add('hidden');
    }
  });

  renderActiveWorkspace();
}

function switchTab(tab) {
  switchWorkspace(tab);
}

function renderActiveWorkspace() {
  if (appState.activeView === 'overview') renderOverview();
  else if (appState.activeView === 'nutrition') renderNutritionView();
  else if (appState.activeView === 'workout') renderWorkoutView();
  else if (appState.activeView === 'bodycomp') renderBodycompView();
  else if (appState.activeView === 'sleep') renderSleepView();
  else if (appState.activeView === 'gym') renderGymView();
}

// ============================================================================
// VIEW 1: OVERVIEW COMMAND CENTER
// ============================================================================
function renderOverview() {
  renderDailyExecutiveMetrics(appState.selectedDate);
  renderOverviewPulse();
  renderOverviewCharts();
}

function renderDailyExecutiveMetrics() {
  const ctx = getActivePeriodContext();
  const agg = computePeriodAggregate(ctx.dates);
  const { bmr, source: bmrSource } = getActiveBmr();
  const isMulti = ctx.mode !== 'day';

  const latestBody = appState.bodycompData.find(b => ctx.dates.includes(b.date)) || appState.bodycompData[0] || {};
  const latestAptScan = appState.bodycompData.find(b => b.apt > 0) || latestBody;

  // Period Context Ribbon
  const tagEl = document.getElementById('periodSummaryTag');
  const daysEl = document.getElementById('periodDaysBadge');
  const fatEl = document.getElementById('periodFatPaceBadge');
  if (tagEl) tagEl.textContent = `${ctx.modeLabel} • ${ctx.title}`;
  if (daysEl) daysEl.textContent = `${agg.daysCount} วันที่มีบันทึก (${agg.mealsCount} มื้อ)`;
  if (fatEl) {
    const fatSign = agg.estFatKg > 0 ? '+' : '';
    fatEl.textContent = `คาดการณ์เปลี่ยนแปลงไขมัน: ${fatSign}${agg.estFatKg} kg (${agg.calDeficit <= 0 ? 'ลดไขมัน' : 'สะสมพลังงาน'})`;
    fatEl.className = `text-[11px] font-semibold tabular-nums ${agg.calDeficit <= 0 ? 'text-emerald-300' : 'text-amber-300'}`;
  }

  // KPI 1: Cal Deficit / Net Balance
  const netValElem = document.getElementById('netBalanceValue');
  const netBadge = document.getElementById('netStatusBadge');
  const netBalance = agg.calDeficit;
  netValElem.textContent = (netBalance > 0 ? '+' : '') + netBalance.toLocaleString();
  const threshold = 150 * Math.max(1, agg.daysCount);
  if (netBalance < -threshold) {
    netValElem.className = 'text-3xl font-extrabold tracking-tight text-emerald-300';
    netBadge.textContent = 'Calorie Deficit';
    netBadge.className = 'text-[10px] font-bold px-2.5 py-0.5 rounded-full bg-emerald-400/15 text-emerald-300 border border-emerald-400/30';
  } else if (netBalance > threshold) {
    netValElem.className = 'text-3xl font-extrabold tracking-tight text-rose-400';
    netBadge.textContent = 'Calorie Surplus';
    netBadge.className = 'text-[10px] font-bold px-2.5 py-0.5 rounded-full bg-rose-400/15 text-rose-300 border border-rose-400/30';
  } else {
    netValElem.className = 'text-3xl font-extrabold tracking-tight text-sky-300';
    netBadge.textContent = 'Maintenance';
    netBadge.className = 'text-[10px] font-bold px-2.5 py-0.5 rounded-full bg-sky-400/15 text-sky-300 border border-sky-400/30';
  }
  document.getElementById('netFormulaSubtitle').textContent = `Cal In ${agg.calIn.toLocaleString()} − Cal Out ${agg.calOut.toLocaleString()}`;
  const netAvgEl = document.getElementById('netAvgSubtitle');
  if (netAvgEl) {
    netAvgEl.textContent = isMulti
      ? `เฉลี่ย ${agg.avgDeficit > 0 ? '+' : ''}${agg.avgDeficit.toLocaleString()} kcal/วัน • Est. ${agg.estFatKg > 0 ? '+' : ''}${agg.estFatKg} kg`
      : `ประมาณการไขมัน: ${agg.estFatKg > 0 ? '+' : ''}${agg.estFatKg} kg`;
  }

  // KPI 2: Cal In (Intake)
  document.getElementById('intakeValue').textContent = agg.calIn.toLocaleString();
  const inBadge = document.getElementById('intakeAvgBadge');
  if (inBadge) inBadge.textContent = isMulti ? `เฉลี่ย ${agg.avgCalIn.toLocaleString()}/วัน` : 'Intake';
  document.getElementById('macroSubtitle').textContent = isMulti
    ? `เฉลี่ย ${agg.avgProtein}P / ${agg.avgCarbs}C / ${agg.avgFat}F ต่อวัน`
    : `${agg.protein}P / ${agg.carbs}C / ${agg.fat}F`;
  document.getElementById('sugarSodiumSummary').textContent = isMulti
    ? `เฉลี่ย Sugar ${agg.avgSugar}g • Fiber ${agg.avgFiber}g • Na ${agg.avgSodium.toLocaleString()}mg/วัน`
    : `Sugar ${agg.sugar}g • Fiber ${agg.fiber}g • Na ${agg.sodium.toLocaleString()}mg`;

  // KPI 3: Cal Out (TDEE)
  document.getElementById('tdeeValue').textContent = agg.calOut.toLocaleString();
  document.getElementById('bmrSourceBadge').textContent = isMulti ? `เฉลี่ย ${agg.avgCalOut.toLocaleString()}/วัน` : `BMR ${bmr}`;
  document.getElementById('tdeeFormulaSubtitle').textContent = isMulti
    ? `BMR ${bmr} (${bmrSource}) × ${agg.daysCount} วัน + NEAT + TEF ${agg.tef.toLocaleString()}`
    : `BMR ${bmr} (${bmrSource}) + NEAT ${NEAT_KCAL} + TEF ${agg.tef}`;
  const singleWorkoutTitle = agg.dailyRows[0]?.workoutTitle || 'วันพักฟื้น';
  document.getElementById('activeBurnSummary').textContent = isMulti
    ? `Active Burn รวม: ${agg.activeBurn.toLocaleString()} kcal (${agg.workoutsCount} เซสชัน)`
    : `Active: ${agg.activeBurn.toLocaleString()} kcal (${singleWorkoutTitle.slice(0, 28)})`;

  // KPI 4: Body & APT
  document.getElementById('weightValue').textContent = latestBody.weight ? latestBody.weight.toFixed(1) : '—';
  document.getElementById('bodyCompSubtitle').textContent = `SMM: ${(latestBody.smm || 0).toFixed(1)} kg | Fat: ${(latestBody.fatPct || 0).toFixed(1)}%`;
  document.getElementById('aptSummary').textContent = latestAptScan.apt ? `Pelvis APT: ${latestAptScan.apt.toFixed(1)} cm` : 'Pelvis APT: —';
  document.getElementById('weightSourceBadge').textContent = latestBody.source || 'Scale';

  // Protein Progress Tracker (daily value in Day mode, daily average in Week/Month mode)
  const displayProtein = isMulti ? agg.avgProtein : agg.protein;
  const proteinPct = Math.min(100, Math.round((displayProtein / PROTEIN_TARGET_G) * 100));
  document.getElementById('proteinGramsDisplay').textContent = isMulti
    ? `${displayProtein} / ${PROTEIN_TARGET_G} g/วัน`
    : `${displayProtein} / ${PROTEIN_TARGET_G} g`;
  document.getElementById('proteinPctBadge').textContent = `${proteinPct}%`;
  document.getElementById('proteinProgressBar').style.width = `${proteinPct}%`;

  const gap = formatMacroNum(Math.max(0, PROTEIN_TARGET_G - displayProtein));
  const gapText = document.getElementById('proteinGapText');
  if (isMulti) {
    gapText.textContent = `ถึงเป้า ${agg.proteinGoalDays}/${agg.daysCount} วัน • รวม ${agg.protein.toLocaleString()}g`;
    gapText.className = agg.avgProtein >= PROTEIN_TARGET_G ? 'text-emerald-300 font-bold' : 'text-amber-300 font-bold';
  } else if (gap === 0) {
    gapText.textContent = 'ครบเป้าหมาย 120g แล้ว';
    gapText.className = 'text-emerald-300 font-bold';
  } else {
    gapText.textContent = `ขาดอีก ${gap}g`;
    gapText.className = 'text-rose-400 font-bold';
  }

  const bioEl = document.getElementById('overviewBioactiveCount');
  if (bioEl) bioEl.textContent = `สารอาหารย่อยช่วงนี้: ${Object.keys(agg.micros).length} ชนิด`;
}

function renderOverviewPulse() {
  const latestWk = appState.workoutData[0];
  if (latestWk) {
    document.getElementById('pulseWorkoutVal').textContent = latestWk.distance > 0
      ? `${latestWk.distance.toFixed(1)} km`
      : `${latestWk.calories} kcal`;
    document.getElementById('pulseWorkoutSub').textContent = `${latestWk.type} • ${latestWk.date}`;
  }
  const latestSl = appState.sleepData[0];
  if (latestSl) {
    document.getElementById('pulseSleepVal').textContent = `Score ${latestSl.score}`;
    document.getElementById('pulseSleepSub').textContent = `HRV ${latestSl.avgHrv}ms • ${latestSl.totalSleep}`;
  }
  const topLift = [...appState.gymData].sort((a, b) => b.topWeight - a.topWeight)[0];
  if (topLift) {
    document.getElementById('pulsePrVal').textContent = `${topLift.topWeight} kg`;
    document.getElementById('pulsePrSub').textContent = topLift.exercise;
  }
}

const CRYSTAL_TOOLTIP = {
  backgroundColor: 'rgba(10, 16, 29, 0.95)',
  titleColor: '#F8FAFC',
  bodyColor: '#CBD5E1',
  borderColor: 'rgba(56, 189, 248, 0.35)',
  borderWidth: 1,
  padding: 10,
  cornerRadius: 12,
  boxPadding: 5
};

function renderOverviewCharts() {
  const ctx = getActivePeriodContext();
  let chartDates = [];

  if (ctx.mode === 'day') {
    const idx = appState.dates.indexOf(appState.selectedDate);
    const startIdx = idx >= 0 ? idx : 0;
    chartDates = appState.dates.slice(startIdx, startIdx + 7).reverse();
  } else {
    chartDates = [...ctx.dates].sort((a, b) => toIsoDate(a).localeCompare(toIsoDate(b)));
  }

  const macroTitleEl = document.getElementById('macroChartTitle');
  const energyTitleEl = document.getElementById('energyChartTitle');
  if (macroTitleEl) {
    macroTitleEl.textContent = ctx.mode === 'day'
      ? `สัดส่วนมาโคร 7 วัน (ถึง ${ctx.title})`
      : `สัดส่วนมาโคร${ctx.modeLabel} (${ctx.title})`;
  }
  if (energyTitleEl) {
    energyTitleEl.textContent = ctx.mode === 'day'
      ? `Cal In vs Cal Out vs Cal Deficit (7 วัน)`
      : `Cal In vs Cal Out vs Cal Deficit — ${ctx.title}`;
  }

  const rows = chartDates.map(d => computeSingleDayEnergy(d));
  const shortLabels = rows.map(r => r.date.slice(0, 5));
  const proteinData = rows.map(r => r.protein);
  const carbsData = rows.map(r => r.carbs);
  const fatData = rows.map(r => r.fat);
  const intakeData = rows.map(r => r.calIn);
  const tdeeData = rows.map(r => r.calOut);
  const netData = rows.map(r => r.calDeficit);

  const ctxMacro = document.getElementById('macroChart')?.getContext('2d');
  if (ctxMacro) {
    if (appState.charts.macro) appState.charts.macro.destroy();
    appState.charts.macro = new Chart(ctxMacro, {
      type: 'bar',
      data: {
        labels: shortLabels,
        datasets: [
          { type: 'bar', label: 'โปรตีน (g)', data: proteinData, backgroundColor: 'rgba(52, 211, 153, 0.82)', borderRadius: 4, stack: 'm' },
          { type: 'bar', label: 'คาร์บ (g)', data: carbsData, backgroundColor: 'rgba(251, 191, 36, 0.78)', borderRadius: 4, stack: 'm' },
          { type: 'bar', label: 'ไขมัน (g)', data: fatData, backgroundColor: 'rgba(167, 139, 250, 0.78)', borderRadius: 4, stack: 'm' },
          { type: 'line', label: 'เป้าโปรตีน 120g', data: shortLabels.map(() => PROTEIN_TARGET_G), borderColor: '#38BDF8', borderDash: [5, 5], borderWidth: 1.75, pointRadius: 0, fill: false, order: 0 }
        ]
      },
      options: {
        responsive: true,
        maintainAspectRatio: false,
        interaction: { mode: 'index', intersect: false },
        plugins: { tooltip: CRYSTAL_TOOLTIP, legend: { labels: { color: '#94A3B8', font: { size: 11 }, usePointStyle: true, pointStyleWidth: 8 } } },
        scales: {
          x: { stacked: true, grid: { color: 'rgba(255,255,255,0.05)' }, ticks: { color: '#94A3B8', font: { size: 10 }, maxRotation: 45 } },
          y: { stacked: true, grid: { color: 'rgba(255,255,255,0.05)' }, ticks: { color: '#94A3B8', font: { size: 11 }, callback: v => `${v}g` } }
        }
      }
    });
  }

  const ctxEnergy = document.getElementById('energyChart')?.getContext('2d');
  if (ctxEnergy) {
    if (appState.charts.energy) appState.charts.energy.destroy();
    appState.charts.energy = new Chart(ctxEnergy, {
      data: {
        labels: shortLabels,
        datasets: [
          { type: 'bar', label: 'Cal In (kcal)', data: intakeData, backgroundColor: 'rgba(56, 189, 248, 0.72)', borderRadius: 5, yAxisID: 'y' },
          { type: 'bar', label: 'Cal Out (kcal)', data: tdeeData, backgroundColor: 'rgba(251, 191, 36, 0.65)', borderRadius: 5, yAxisID: 'y' },
          { type: 'line', label: 'Cal Deficit / Net', data: netData, borderColor: '#34D399', backgroundColor: '#34D399', borderWidth: 2.25, pointRadius: rows.length > 15 ? 2.5 : 4, tension: 0.25, yAxisID: 'yNet' }
        ]
      },
      options: {
        responsive: true,
        maintainAspectRatio: false,
        interaction: { mode: 'index', intersect: false },
        plugins: { tooltip: CRYSTAL_TOOLTIP, legend: { labels: { color: '#94A3B8', font: { size: 11 }, usePointStyle: true, pointStyleWidth: 8 } } },
        scales: {
          x: { grid: { color: 'rgba(255,255,255,0.05)' }, ticks: { color: '#94A3B8', font: { size: 10 }, maxRotation: 45 } },
          y: { position: 'left', grid: { color: 'rgba(255,255,255,0.05)' }, ticks: { color: '#94A3B8', font: { size: 11 } } },
          yNet: { position: 'right', grid: { drawOnChartArea: false }, ticks: { color: '#34D399', font: { size: 11 }, callback: v => (v > 0 ? `+${v}` : `${v}`) } }
        }
      }
    });
  }
}

// ============================================================================
// VIEW 2: NUTRITION & 44-COLUMN MICRONUTRIENT MATRIX (PERIOD-AWARE)
// ============================================================================
function setNutritionScope(scope) {
  appState.nutritionScope = scope;
  const periodBtn = document.getElementById('nutritionScopeDay');
  const allBtn = document.getElementById('nutritionScopeAll');
  if (periodBtn && allBtn) {
    periodBtn.className = scope !== 'all'
      ? 'px-3 py-1.5 rounded-xl text-xs font-bold bg-sky-400/20 text-sky-300 border border-sky-400/40 cursor-pointer'
      : 'px-3 py-1.5 rounded-xl text-xs font-semibold crystal-btn-ghost cursor-pointer';
    allBtn.className = scope === 'all'
      ? 'px-3 py-1.5 rounded-xl text-xs font-bold bg-sky-400/20 text-sky-300 border border-sky-400/40 cursor-pointer'
      : 'px-3 py-1.5 rounded-xl text-xs font-semibold crystal-btn-ghost cursor-pointer';
  }
  renderNutritionView();
}

function renderNutritionView() {
  const ctx = getActivePeriodContext();
  const agg = computePeriodAggregate(ctx.dates);
  const isMulti = ctx.mode !== 'day';
  const dateSet = new Set(ctx.dates);

  const subEl = document.getElementById('nutritionPeriodSubtitle');
  if (subEl) subEl.textContent = `${ctx.modeLabel}: ${ctx.title} (${agg.daysCount} วัน • ${agg.mealsCount} มื้อ)`;

  document.getElementById('nutCalIn').textContent = `${agg.calIn.toLocaleString()} kcal`;
  document.getElementById('nutCalInAvg').textContent = isMulti ? `เฉลี่ย ${agg.avgCalIn.toLocaleString()} kcal/วัน` : `${agg.mealsCount} มื้อ`;

  document.getElementById('nutCalOut').textContent = `${agg.calOut.toLocaleString()} kcal`;
  document.getElementById('nutCalOutAvg').textContent = isMulti ? `เฉลี่ย ${agg.avgCalOut.toLocaleString()} kcal/วัน` : `Active ${agg.activeBurn.toLocaleString()} kcal`;

  const defEl = document.getElementById('nutCalDeficit');
  defEl.textContent = `${agg.calDeficit > 0 ? '+' : ''}${agg.calDeficit.toLocaleString()} kcal`;
  defEl.className = `text-lg font-extrabold mt-0.5 ${agg.calDeficit <= 0 ? 'text-emerald-300' : 'text-rose-400'}`;
  document.getElementById('nutCalDeficitAvg').textContent = isMulti
    ? `เฉลี่ย ${agg.avgDeficit > 0 ? '+' : ''}${agg.avgDeficit}/วัน • ${agg.estFatKg > 0 ? '+' : ''}${agg.estFatKg} kg`
    : (agg.calDeficit <= 0 ? 'Deficit ลดไขมัน' : 'Surplus พลังงานเกิน');

  document.getElementById('nutProteinVal').textContent = isMulti ? `${agg.avgProtein} g/วัน` : `${agg.protein} g`;
  document.getElementById('nutProteinAvg').textContent = isMulti
    ? `รวม ${agg.protein.toLocaleString()}g • ถึงเป้า ${agg.proteinGoalDays}/${agg.daysCount} วัน`
    : `เป้าหมาย 120g (${Math.round((agg.protein / PROTEIN_TARGET_G) * 100)}%)`;

  document.getElementById('nutCarbFatVal').textContent = isMulti
    ? `${agg.avgCarbs}C / ${agg.avgFat}F`
    : `${agg.carbs}C / ${agg.fat}F`;
  document.getElementById('nutCarbFatAvg').textContent = isMulti
    ? `เฉลี่ยต่อวัน (รวม ${agg.carbs}C / ${agg.fat}F)`
    : `คาร์บ ${agg.carbs}g • ไขมัน ${agg.fat}g`;

  document.getElementById('nutSodSugVal').textContent = isMulti
    ? `Na ${agg.avgSodium.toLocaleString()}mg`
    : `Na ${agg.sodium.toLocaleString()}mg`;
  document.getElementById('nutSodSugAvg').textContent = isMulti
    ? `เฉลี่ย Sugar ${agg.avgSugar}g • Fiber ${agg.avgFiber}g/วัน`
    : `Sugar ${agg.sugar}g • Fiber ${agg.fiber}g`;

  const tbody = document.getElementById('nutritionTableBody');
  const periodMeals = appState.nutritionData.filter(m => dateSet.has(m.date));
  const displayMeals = appState.nutritionScope === 'all' ? appState.nutritionData.slice(0, 50) : periodMeals;

  if (displayMeals.length === 0) {
    tbody.innerHTML = `<tr><td colspan="10" class="p-8 text-center text-slate-500">ไม่มีข้อมูลมื้ออาหารในช่วง ${escapeHtml(ctx.title)}</td></tr>`;
  } else {
    const sumCal = displayMeals.reduce((s, m) => s + m.calories, 0);
    const sumPro = formatMacroNum(displayMeals.reduce((s, m) => s + m.protein, 0));
    const sumCarb = formatMacroNum(displayMeals.reduce((s, m) => s + m.carbs, 0));
    const sumFat = formatMacroNum(displayMeals.reduce((s, m) => s + m.fat, 0));
    const sumSod = displayMeals.reduce((s, m) => s + m.sodium, 0);

    tbody.innerHTML = displayMeals.slice(0, 120).map(m => `
      <tr>
        <td class="p-3.5 text-slate-400 font-mono whitespace-nowrap">${escapeHtml(m.date)}</td>
        <td class="p-3.5 whitespace-nowrap"><span class="px-2 py-0.5 rounded-full bg-sky-400/12 text-sky-300 border border-sky-400/25 text-[10px] font-bold">${escapeHtml(m.mealType)}</span></td>
        <td class="p-3.5 font-semibold text-white min-w-[200px]">${escapeHtml(m.menu)}</td>
        <td class="p-3.5 text-sky-300 font-bold font-mono">${m.calories.toLocaleString()}</td>
        <td class="p-3.5 text-emerald-300 font-mono">${formatMacroNum(m.protein)}g</td>
        <td class="p-3.5 text-amber-300 font-mono">${formatMacroNum(m.carbs)}g</td>
        <td class="p-3.5 text-violet-300 font-mono">${formatMacroNum(m.fat)}g</td>
        <td class="p-3.5 text-slate-300 font-mono whitespace-nowrap">${formatMacroNum(m.sugar)}g / ${formatMacroNum(m.fiber)}g</td>
        <td class="p-3.5 font-mono ${m.sodium > 1200 ? 'text-rose-400 font-bold' : 'text-slate-300'}">${m.sodium.toLocaleString()}mg</td>
        <td class="p-3.5 text-slate-400 max-w-xs truncate" title="${escapeHtml(m.note)}">${escapeHtml(m.note || '-')}</td>
      </tr>
    `).join('') + (appState.nutritionScope !== 'all' ? `
      <tr class="bg-sky-400/10 border-t border-sky-400/30 font-bold">
        <td class="p-3.5 text-sky-300" colspan="3">รวม${ctx.modeLabel} (${displayMeals.length} มื้อ • ${agg.daysCount} วัน)</td>
        <td class="p-3.5 text-sky-300 font-mono">${sumCal.toLocaleString()} kcal</td>
        <td class="p-3.5 text-emerald-300 font-mono">${sumPro}g</td>
        <td class="p-3.5 text-amber-300 font-mono">${sumCarb}g</td>
        <td class="p-3.5 text-violet-300 font-mono">${sumFat}g</td>
        <td class="p-3.5 text-slate-400 font-mono">${agg.sugar}g / ${agg.fiber}g</td>
        <td class="p-3.5 text-white font-mono">${sumSod.toLocaleString()}mg</td>
        <td class="p-3.5 text-emerald-300 font-mono">${isMulti ? `เฉลี่ย ${agg.avgCalIn} kcal/วัน` : '100% ตรงยอด'}</td>
      </tr>
    ` : '');
  }

  // Categorized 44-column micronutrient & bioactive matrix (Total + Avg/day)
  const totals = agg.micros || {};
  const groups = [
    { name: 'แร่ธาตุ & อิเล็กโทรไลต์', color: 'text-sky-300', border: 'border-sky-400/25', match: /potassium|magnesium|zinc|iron|แคลเซียม|calcium/i, items: [] },
    { name: 'กรดอะมิโน & Performance', color: 'text-emerald-300', border: 'border-emerald-400/25', match: /bcaa|creatine|carnitine|collagen|caffeine|theanine/i, items: [] },
    { name: 'กรดไขมัน & ลิพิด', color: 'text-amber-300', border: 'border-amber-400/25', match: /omega|epa|dha|mct|คอลเลสเตอรอล|lecithin|phosphatidyl/i, items: [] },
    { name: 'วิตามินรวม (A, B-Complex, C, D, E, K2)', color: 'text-violet-300', border: 'border-violet-400/25', match: /วิตามิน|vitamin|thiamine|riboflavin|niacin|folic|biotin|choline|inositol/i, items: [] },
    { name: 'สารต้านอนุมูลอิสระ & Phytonutrients', color: 'text-rose-300', border: 'border-rose-400/25', match: /.*/, items: [] }
  ];

  const activeEntries = Object.entries(totals).filter(([, v]) => v > 0);
  activeEntries.forEach(([key, val]) => {
    const target = groups.find(g => g.match.test(key));
    if (target) target.items.push([key, val]);
  });

  document.getElementById('micronutrientDateLabel').textContent = `${ctx.modeLabel}: ${ctx.title} • รวมจาก ${periodMeals.length} มื้อ (${agg.daysCount} วัน)`;
  document.getElementById('micronutrientActiveBadge').textContent = `${activeEntries.length} สารอาหารที่ตรวจพบ`;

  const grid = document.getElementById('micronutrientGroupsGrid');
  if (activeEntries.length === 0) {
    grid.innerHTML = `<div class="crystal-well rounded-2xl p-5 text-xs text-slate-400 col-span-full text-center">ยังไม่มีบันทึกคอลัมน์สารอาหารย่อยในช่วง ${escapeHtml(ctx.title)}</div>`;
    return;
  }

  const divDays = Math.max(1, agg.daysCount);
  grid.innerHTML = groups.filter(g => g.items.length > 0).map(g => `
    <div class="crystal-well rounded-2xl p-4 border ${g.border} space-y-2.5">
      <div class="flex items-center justify-between">
        <span class="text-xs font-bold ${g.color}">${g.name}</span>
        <span class="text-[10px] text-slate-500 font-mono">${g.items.length} ชนิด</span>
      </div>
      <div class="space-y-1.5">
        ${g.items.map(([k, v]) => `
          <div class="flex items-center justify-between text-[11px] border-b border-white/[0.04] pb-1">
            <span class="text-slate-300 truncate pr-2">${escapeHtml(k)}</span>
            <span class="font-mono font-bold text-white shrink-0">${formatMacroNum(v).toLocaleString()}${isMulti ? ` <span class="text-[10px] text-slate-400 font-normal">(${formatMacroNum(v / divDays)}/d)</span>` : ''}</span>
          </div>
        `).join('')}
      </div>
    </div>
  `).join('');
}

// ============================================================================
// VIEW 3: RUNNING, TRAIL & BIOMECHANICS LAB (20 COLUMNS)
// ============================================================================
function setWorkoutFilter(f) {
  appState.workoutFilter = f;
  renderWorkoutView();
}

function classifyWorkoutGroup(type) {
  const t = (type || '').toLowerCase();
  if (t.includes('run') || t.includes('trail') || t.includes('ultra') || t.includes('วิ่ง')) return 'run';
  if (t.includes('strength') || t.includes('weight') || t.includes('เวท')) return 'strength';
  if (t.includes('pilates') || t.includes('yoga') || t.includes('stretch')) return 'mobility';
  return 'other';
}

function renderWorkoutView() {
  const filters = [
    { id: 'all', label: 'ทั้งหมด' },
    { id: 'run', label: 'วิ่ง / เทรล' },
    { id: 'strength', label: 'Strength' },
    { id: 'mobility', label: 'Pilates / Yoga' },
    { id: 'other', label: 'อื่นๆ' }
  ];
  document.getElementById('workoutFilterBar').innerHTML = filters.map(f => `
    <button onclick="setWorkoutFilter('${f.id}')" class="px-3 py-1.5 rounded-xl text-xs cursor-pointer transition ${
      appState.workoutFilter === f.id
        ? 'font-bold bg-sky-400/20 text-sky-300 border border-sky-400/40'
        : 'font-semibold crystal-btn-ghost'
    }">${f.label}</button>
  `).join('');

  const filtered = appState.workoutFilter === 'all'
    ? appState.workoutData
    : appState.workoutData.filter(w => classifyWorkoutGroup(w.type) === appState.workoutFilter);

  const totalDist = filtered.reduce((s, w) => s + w.distance, 0);
  const totalElev = filtered.reduce((s, w) => s + w.elevation, 0);
  const totalBurn = filtered.reduce((s, w) => s + w.calories, 0);
  const withCad = filtered.filter(w => w.cadence > 0);
  const withGct = filtered.filter(w => w.gctMs > 0);
  const avgCad = withCad.length ? Math.round(withCad.reduce((s, w) => s + w.cadence, 0) / withCad.length) : 0;
  const avgGct = withGct.length ? Math.round(withGct.reduce((s, w) => s + w.gctMs, 0) / withGct.length) : 0;
  const maxRun = [...filtered].sort((a, b) => b.distance - a.distance)[0];

  document.getElementById('wkKpiDist').textContent = `${totalDist.toFixed(1)} km`;
  document.getElementById('wkKpiSessions').textContent = `${filtered.length} เซสชัน`;
  document.getElementById('wkKpiElev').textContent = `+${totalElev.toLocaleString()} m`;
  document.getElementById('wkKpiBurn').textContent = `${totalBurn.toLocaleString()}`;
  document.getElementById('wkKpiCadGct').textContent = `${avgCad || '—'} / ${avgGct || '—'}`;
  document.getElementById('wkKpiMaxRun').textContent = maxRun && maxRun.distance > 0 ? `${maxRun.distance.toFixed(1)} km` : '—';
  document.getElementById('wkKpiMaxRunSub').textContent = maxRun && maxRun.distance > 0 ? `+${maxRun.elevation.toLocaleString()}m • ${maxRun.date}` : '—';

  const runSeries = filtered.filter(w => w.distance > 0).slice(0, 15).reverse();
  const ctx = document.getElementById('workoutTrendChart')?.getContext('2d');
  if (ctx) {
    if (appState.charts.workoutTrend) appState.charts.workoutTrend.destroy();
    appState.charts.workoutTrend = new Chart(ctx, {
      data: {
        labels: runSeries.map(w => w.date.slice(0, 5)),
        datasets: [
          { type: 'bar', label: 'ระยะทาง (km)', data: runSeries.map(w => w.distance), backgroundColor: 'rgba(56, 189, 248, 0.72)', borderRadius: 6, yAxisID: 'y' },
          { type: 'line', label: 'Elevation D+ (m)', data: runSeries.map(w => w.elevation), borderColor: '#34D399', backgroundColor: '#34D399', borderWidth: 2, pointRadius: 4, tension: 0.25, yAxisID: 'yElev' }
        ]
      },
      options: {
        responsive: true,
        maintainAspectRatio: false,
        interaction: { mode: 'index', intersect: false },
        plugins: { tooltip: CRYSTAL_TOOLTIP, legend: { labels: { color: '#94A3B8', font: { size: 11 }, usePointStyle: true } } },
        scales: {
          x: { grid: { color: 'rgba(255,255,255,0.05)' }, ticks: { color: '#94A3B8', font: { size: 11 } } },
          y: { position: 'left', grid: { color: 'rgba(255,255,255,0.05)' }, ticks: { color: '#38BDF8', callback: v => `${v}km` } },
          yElev: { position: 'right', grid: { drawOnChartArea: false }, ticks: { color: '#34D399', callback: v => `+${v}m` } }
        }
      }
    });
  }

  const tbody = document.getElementById('workoutTableBody');
  if (filtered.length === 0) {
    tbody.innerHTML = `<tr><td colspan="11" class="p-8 text-center text-slate-500">ไม่มีข้อมูลในหมวดนี้</td></tr>`;
    return;
  }
  tbody.innerHTML = filtered.slice(0, 50).map(w => {
    const dynParts = [];
    if (w.cadence > 0) dynParts.push(`${w.cadence} spm`);
    if (w.gctMs > 0) dynParts.push(`GCT ${w.gctMs}ms`);
    if (w.vertOscCm > 0) dynParts.push(`VO ${w.vertOscCm}cm`);
    if (w.strideCm > 0) dynParts.push(`Str ${w.strideCm}cm`);
    if (w.powerW > 0) dynParts.push(`${w.powerW}W`);

    const teStr = [w.trainingEffect && w.trainingEffect !== '-' ? w.trainingEffect : '', w.recoveryHrs > 0 ? `Rec ${w.recoveryHrs}h` : ''].filter(Boolean).join(' • ');
    const elevStr = w.elevation > 0 ? `+${w.elevation.toLocaleString()}m${w.elevationLoss > 0 ? ` / -${w.elevationLoss.toLocaleString()}m` : ''}` : '—';
    const hrStr = w.avgHr > 0 ? `${w.avgHr}${w.maxHr > 0 ? ` / ${w.maxHr}` : ''} bpm` : '—';

    return `
      <tr>
        <td class="p-3.5 text-slate-400 font-mono whitespace-nowrap">${escapeHtml(w.fullDateTime || w.date)}</td>
        <td class="p-3.5 whitespace-nowrap"><span class="px-2 py-0.5 rounded-full bg-sky-400/12 text-sky-300 border border-sky-400/25 text-[10px] font-bold">${escapeHtml(w.type)}</span></td>
        <td class="p-3.5 text-sky-300 font-bold font-mono whitespace-nowrap">${w.distance > 0 ? w.distance.toFixed(2) + ' km' : '—'}</td>
        <td class="p-3.5 text-slate-200 font-mono whitespace-nowrap">${escapeHtml(w.duration || '—')}</td>
        <td class="p-3.5 text-amber-300 font-mono whitespace-nowrap">${escapeHtml(w.pace && w.pace !== '-' ? w.pace : '—')}</td>
        <td class="p-3.5 text-emerald-300 font-bold font-mono whitespace-nowrap">${w.calories.toLocaleString()} kcal</td>
        <td class="p-3.5 text-slate-300 font-mono whitespace-nowrap">${elevStr}</td>
        <td class="p-3.5 text-rose-300 font-mono whitespace-nowrap">${hrStr}</td>
        <td class="p-3.5 text-violet-300 font-mono text-[11px] whitespace-nowrap">${dynParts.join(' • ') || '—'}</td>
        <td class="p-3.5 text-slate-300 text-[11px] whitespace-nowrap">${escapeHtml(teStr || '—')}</td>
        <td class="p-3.5 text-slate-400 max-w-xs truncate" title="${escapeHtml(w.notes)}">${escapeHtml(w.notes && w.notes !== '-' ? w.notes : '—')}</td>
      </tr>
    `;
  }).join('');
}

// ============================================================================
// VIEW 4: BODY COMPOSITION 3D & POSTURE LAB (38 COLUMNS)
// ============================================================================
function setBodyDeviceFilter(dev) {
  appState.bodyDeviceFilter = dev;
  renderBodycompView();
}

function classifyBodyDevice(src) {
  const s = (src || '').toLowerCase();
  if (s.includes('visbody')) return 'visbody';
  if (s.includes('evolt')) return 'evolt';
  if (s.includes('huawei')) return 'huawei';
  return 'other';
}

function renderBodycompView() {
  const filters = [
    { id: 'all', label: 'ทุกเครื่องวัด' },
    { id: 'visbody', label: 'VISBODY 3D' },
    { id: 'huawei', label: 'Huawei Scale' },
    { id: 'evolt', label: 'Evolt 360' }
  ];
  document.getElementById('bodyDeviceFilterBar').innerHTML = filters.map(f => `
    <button onclick="setBodyDeviceFilter('${f.id}')" class="px-3 py-1.5 rounded-xl text-xs cursor-pointer transition ${
      appState.bodyDeviceFilter === f.id
        ? 'font-bold bg-violet-400/20 text-violet-300 border border-violet-400/40'
        : 'font-semibold crystal-btn-ghost'
    }">${f.label}</button>
  `).join('');

  const visbodyScans = appState.bodycompData.filter(b => b.apt > 0 || classifyBodyDevice(b.source) === 'visbody');
  const latestPosture = visbodyScans[0];
  const oldestPosture = visbodyScans[visbodyScans.length - 1];
  if (latestPosture) {
    document.getElementById('postureScanDate').textContent = `${latestPosture.source} • ${latestPosture.date}`;
    const aptDelta = oldestPosture && oldestPosture.apt > 0 && latestPosture.apt > 0
      ? (latestPosture.apt - oldestPosture.apt).toFixed(1)
      : null;
    document.getElementById('aptDeltaBadge').textContent = aptDelta !== null
      ? `APT ${Number(aptDelta) <= 0 ? aptDelta : '+' + aptDelta} cm`
      : `APT ${latestPosture.apt || '—'} cm`;

    const postureTiles = [
      { label: 'Pelvis APT', val: latestPosture.apt ? `${latestPosture.apt} cm` : '—', col: 'text-emerald-300' },
      { label: 'Shoulder Tilt', val: latestPosture.shoulderDeg ? `${latestPosture.shoulderDeg}°` : '—', col: 'text-amber-300' },
      { label: 'Waist / Hip', val: latestPosture.whr ? `${latestPosture.whr}` : '—', col: 'text-sky-300' },
      { label: 'รอบเอวกลาง', val: latestPosture.waistCm ? `${latestPosture.waistCm} cm` : '—', col: 'text-white' },
      { label: 'รอบต้นขา', val: latestPosture.thighCm ? `${latestPosture.thighCm} cm` : '—', col: 'text-violet-300' },
      { label: 'Dynamic BMR', val: latestPosture.bmr ? `${Math.round(latestPosture.bmr)} kcal` : '—', col: 'text-sky-300' }
    ];
    document.getElementById('postureMetricsGrid').innerHTML = postureTiles.map(t => `
      <div class="crystal-well rounded-xl p-3">
        <div class="text-[10px] text-slate-400">${t.label}</div>
        <div class="text-sm font-extrabold ${t.col} mt-0.5">${t.val}</div>
      </div>
    `).join('');
    document.getElementById('postureNotesBox').textContent = latestPosture.notes || 'ไม่มีหมายเหตุเพิ่มเติม';
  }

  const segScan = appState.bodycompData.find(b => b.leftArmLean > 0 || b.leftLegLean > 0);
  if (segScan) {
    document.getElementById('segmentalScanDate').textContent = `${segScan.source} • ${segScan.date}`;
    document.getElementById('segmentalBioAgeBadge').textContent = segScan.bioAge ? `Bio Age ${segScan.bioAge} ปี` : 'Segmental';
    const pairs = [
      { label: 'แขนซ้าย / แขนขวา (Lean)', l: segScan.leftArmLean, r: segScan.rightArmLean, unit: 'kg', col: 'from-sky-400 to-cyan-300' },
      { label: 'ขาซ้าย / ขาขวา (Lean)', l: segScan.leftLegLean, r: segScan.rightLegLean, unit: 'kg', col: 'from-emerald-400 to-teal-300' },
      { label: 'แขนซ้าย / แขนขวา (Fat)', l: segScan.leftArmFat, r: segScan.rightArmFat, unit: 'kg', col: 'from-amber-400 to-orange-300' },
      { label: 'ขาซ้าย / ขาขวา (Fat)', l: segScan.leftLegFat, r: segScan.rightLegFat, unit: 'kg', col: 'from-violet-400 to-purple-300' }
    ];
    document.getElementById('segmentalBarsContainer').innerHTML = pairs.map(p => {
      const sum = (p.l + p.r) || 1;
      const lPct = Math.round((p.l / sum) * 100);
      const diff = (p.l - p.r).toFixed(2);
      return `
        <div class="crystal-well rounded-xl p-3 space-y-1.5 text-xs">
          <div class="flex justify-between items-center">
            <span class="text-slate-300 font-medium">${p.label}</span>
            <span class="font-mono text-[11px] text-slate-400">L ${p.l}${p.unit} vs R ${p.r}${p.unit} (${Number(diff) >= 0 ? '+' : ''}${diff})</span>
          </div>
          <div class="w-full h-2 rounded-full bg-white/10 overflow-hidden flex">
            <div class="h-full bg-gradient-to-r ${p.col}" style="width:${lPct}%"></div>
          </div>
        </div>
      `;
    }).join('') + `
      <div class="crystal-well rounded-xl p-3 flex justify-between items-center text-xs">
        <span class="text-slate-300">ลำตัว (Torso Lean / Fat)</span>
        <span class="font-mono font-bold text-white">${segScan.torsoLean} kg Lean &bull; <span class="text-amber-300">${segScan.torsoFat} kg Fat</span></span>
      </div>
    `;
  } else {
    document.getElementById('segmentalBarsContainer').innerHTML = `<div class="crystal-well rounded-2xl p-4 text-xs text-slate-400">ยังไม่มีข้อมูล Segmental จากเครื่อง Evolt 360</div>`;
  }

  const filtered = appState.bodyDeviceFilter === 'all'
    ? appState.bodycompData
    : appState.bodycompData.filter(b => classifyBodyDevice(b.source) === appState.bodyDeviceFilter);

  const series = [...filtered].reverse();
  const ctx = document.getElementById('bodyCompTrendChart')?.getContext('2d');
  if (ctx) {
    if (appState.charts.bodyCompTrend) appState.charts.bodyCompTrend.destroy();
    appState.charts.bodyCompTrend = new Chart(ctx, {
      type: 'line',
      data: {
        labels: series.map(b => b.date.slice(0, 5)),
        datasets: [
          { label: 'น้ำหนัก (kg)', data: series.map(b => b.weight), borderColor: '#38BDF8', backgroundColor: '#38BDF8', tension: 0.3, pointRadius: 4, yAxisID: 'y' },
          { label: 'กล้ามเนื้อ SMM (kg)', data: series.map(b => b.smm || null), borderColor: '#34D399', backgroundColor: '#34D399', tension: 0.3, pointRadius: 4, yAxisID: 'ySub' },
          { label: 'ไขมัน (%)', data: series.map(b => b.fatPct || null), borderColor: '#FB7185', backgroundColor: '#FB7185', borderDash: [4, 4], tension: 0.3, pointRadius: 3, yAxisID: 'ySub' }
        ]
      },
      options: {
        responsive: true,
        maintainAspectRatio: false,
        interaction: { mode: 'index', intersect: false },
        plugins: { tooltip: CRYSTAL_TOOLTIP, legend: { labels: { color: '#94A3B8', font: { size: 11 }, usePointStyle: true } } },
        scales: {
          x: { grid: { color: 'rgba(255,255,255,0.05)' }, ticks: { color: '#94A3B8', font: { size: 11 } } },
          y: { position: 'left', grid: { color: 'rgba(255,255,255,0.05)' }, ticks: { color: '#38BDF8', callback: v => `${v}kg` } },
          ySub: { position: 'right', grid: { drawOnChartArea: false }, ticks: { color: '#34D399' } }
        }
      }
    });
  }

  const tbody = document.getElementById('bodycompTableBody');
  tbody.innerHTML = filtered.map(b => `
    <tr>
      <td class="p-3.5 text-slate-400 font-mono whitespace-nowrap">${escapeHtml(b.date)}</td>
      <td class="p-3.5 whitespace-nowrap"><span class="px-2 py-0.5 rounded-full bg-violet-400/15 text-violet-300 border border-violet-400/25 text-[10px] font-bold">${escapeHtml(b.source)}</span></td>
      <td class="p-3.5 text-white font-bold font-mono">${b.weight.toFixed(2)} kg</td>
      <td class="p-3.5 text-rose-300 font-mono">${b.fatPct ? b.fatPct.toFixed(1) + '%' : '—'}${b.fatKg ? ` (${b.fatKg}kg)` : ''}</td>
      <td class="p-3.5 text-emerald-300 font-bold font-mono">${b.smm ? b.smm.toFixed(1) + ' kg' : '—'}</td>
      <td class="p-3.5 text-sky-300 font-mono">${b.waterPct ? b.waterPct.toFixed(1) + '%' : '—'}</td>
      <td class="p-3.5 text-amber-300 font-mono">${b.bmr ? Math.round(b.bmr) : '—'}</td>
      <td class="p-3.5 text-slate-300 font-mono">${b.visceral || '—'}${b.whr ? ` / ${b.whr}` : ''}</td>
      <td class="p-3.5 text-violet-300 font-mono">${b.apt ? b.apt + 'cm' : '—'}${b.shoulderDeg ? ` / ${b.shoulderDeg}°` : ''}</td>
      <td class="p-3.5 text-slate-400 max-w-xs truncate" title="${escapeHtml(b.notes)}">${escapeHtml(b.notes || '—')}</td>
    </tr>
  `).join('');
}

// ============================================================================
// VIEW 5: SLEEP & HRV RECOVERY LAB (16 COLUMNS)
// ============================================================================
function extractPct(str) {
  const m = String(str || '').match(/(\d+)\s*%/);
  return m ? parseInt(m[1], 10) : 0;
}

function renderSleepView() {
  const data = appState.sleepData;
  const recent7 = data.slice(0, 7);
  const latest = data[0];

  const avgScore = recent7.length ? Math.round(recent7.reduce((s, r) => s + r.score, 0) / recent7.length) : 0;
  const hrvList = recent7.filter(r => r.avgHrv > 0);
  const avgHrv = hrvList.length ? Math.round(hrvList.reduce((s, r) => s + r.avgHrv, 0) / hrvList.length) : 0;
  const hrList = recent7.filter(r => r.avgHr > 0);
  const avgHr = hrList.length ? Math.round(hrList.reduce((s, r) => s + r.avgHr, 0) / hrList.length) : 0;

  document.getElementById('slKpiScore').textContent = avgScore || '—';
  document.getElementById('slKpiLatestScore').textContent = latest ? `คืนล่าสุด: ${latest.score}` : '—';
  document.getElementById('slKpiHrv').textContent = avgHrv ? `${avgHrv} ms` : '—';
  document.getElementById('slKpiLatestHrv').textContent = latest ? `ล่าสุด: ${latest.avgHrv} ms` : '—';
  document.getElementById('slKpiHr').textContent = avgHr ? `${avgHr}` : '—';
  document.getElementById('slKpiSpo2').textContent = latest && latest.spo2 ? `${latest.spo2}% / ${latest.respRate || '—'}` : '—';
  document.getElementById('slKpiBreath').textContent = latest && latest.breathingQuality ? `Breathing Quality ${latest.breathingQuality}` : 'SpO2 / brpm';
  document.getElementById('slKpiDur').textContent = latest ? latest.totalSleep : '—';
  document.getElementById('slKpiBedWake').textContent = latest ? `${latest.bedtime} – ${latest.wakeUp} (${latest.date})` : '—';

  if (latest) {
    document.getElementById('sleepStageSubtitle').textContent = `${latest.date} • ${latest.totalSleep} • ตื่น ${latest.awakeTimes} ครั้ง`;
    const stages = [
      { label: 'Deep Sleep (หลับลึก)', raw: latest.deepSleep, pct: extractPct(latest.deepSleep), color: 'from-violet-500 to-purple-300', text: 'text-violet-300' },
      { label: 'Light Sleep (หลับตื้น)', raw: latest.lightSleep, pct: extractPct(latest.lightSleep), color: 'from-sky-500 to-cyan-300', text: 'text-sky-300' },
      { label: 'REM Sleep (ฝัน/ฟื้นฟูสมอง)', raw: latest.remSleep, pct: extractPct(latest.remSleep), color: 'from-emerald-500 to-teal-300', text: 'text-emerald-300' }
    ];
    document.getElementById('sleepStagesBars').innerHTML = stages.map(st => `
      <div class="space-y-1 text-xs">
        <div class="flex justify-between">
          <span class="text-slate-300">${st.label}</span>
          <span class="font-mono font-bold ${st.text}">${escapeHtml(st.raw || '—')}</span>
        </div>
        <div class="w-full h-2 rounded-full bg-white/10 overflow-hidden">
          <div class="h-full rounded-full bg-gradient-to-r ${st.color}" style="width:${Math.min(100, st.pct)}%"></div>
        </div>
      </div>
    `).join('');
    document.getElementById('sleepLatestNotes').textContent = latest.notes || 'ไม่มีหมายเหตุการนอน';
  }

  const series = data.slice(0, 14).reverse();
  const ctx = document.getElementById('sleepTrendChart')?.getContext('2d');
  if (ctx) {
    if (appState.charts.sleepTrend) appState.charts.sleepTrend.destroy();
    appState.charts.sleepTrend = new Chart(ctx, {
      data: {
        labels: series.map(s => s.date.slice(0, 5)),
        datasets: [
          { type: 'bar', label: 'Sleep Score', data: series.map(s => s.score), backgroundColor: 'rgba(167, 139, 250, 0.55)', borderRadius: 6, yAxisID: 'y' },
          { type: 'line', label: 'Avg HRV (ms)', data: series.map(s => s.avgHrv || null), borderColor: '#38BDF8', backgroundColor: '#38BDF8', borderWidth: 2.25, pointRadius: 4, tension: 0.3, yAxisID: 'yHrv' }
        ]
      },
      options: {
        responsive: true,
        maintainAspectRatio: false,
        interaction: { mode: 'index', intersect: false },
        plugins: { tooltip: CRYSTAL_TOOLTIP, legend: { labels: { color: '#94A3B8', font: { size: 11 }, usePointStyle: true } } },
        scales: {
          x: { grid: { color: 'rgba(255,255,255,0.05)' }, ticks: { color: '#94A3B8', font: { size: 11 } } },
          y: { position: 'left', min: 40, max: 100, grid: { color: 'rgba(255,255,255,0.05)' }, ticks: { color: '#A78BFA' } },
          yHrv: { position: 'right', grid: { drawOnChartArea: false }, ticks: { color: '#38BDF8', callback: v => `${v}ms` } }
        }
      }
    });
  }

  const tbody = document.getElementById('sleepTableBody');
  tbody.innerHTML = data.slice(0, 40).map(s => `
    <tr>
      <td class="p-3.5 text-slate-400 font-mono whitespace-nowrap">${escapeHtml(s.date)}</td>
      <td class="p-3.5 text-slate-300 font-mono whitespace-nowrap">${escapeHtml(s.bedtime)} – ${escapeHtml(s.wakeUp)}</td>
      <td class="p-3.5 text-white font-bold font-mono whitespace-nowrap">${escapeHtml(s.totalSleep)}</td>
      <td class="p-3.5 font-bold font-mono ${s.score >= 80 ? 'text-emerald-300' : (s.score >= 70 ? 'text-amber-300' : 'text-rose-400')}">${s.score}</td>
      <td class="p-3.5 text-[11px] font-mono whitespace-nowrap"><span class="text-violet-300">${extractPct(s.deepSleep)}%D</span> / <span class="text-sky-300">${extractPct(s.lightSleep)}%L</span> / <span class="text-emerald-300">${extractPct(s.remSleep)}%R</span></td>
      <td class="p-3.5 text-slate-300 font-mono whitespace-nowrap">${s.awakeTimes}x / ${s.deepContinuity || '—'}</td>
      <td class="p-3.5 font-mono whitespace-nowrap"><span class="text-rose-300">${s.avgHr}</span> / <span class="text-sky-300 font-bold">${s.avgHrv}ms</span></td>
      <td class="p-3.5 text-emerald-300 font-mono whitespace-nowrap">${s.spo2 ? s.spo2 + '%' : '—'} • ${s.respRate ? s.respRate + ' brpm' : '—'}</td>
      <td class="p-3.5 text-slate-400 max-w-xs truncate" title="${escapeHtml(s.notes)}">${escapeHtml(s.notes || '—')}</td>
    </tr>
  `).join('');
}

// ============================================================================
// VIEW 6: CHRONOLOGICAL STRENGTH LOG & PERSONAL RECORDS (GYM_CHECKLIST)
// ============================================================================
function setGymMuscleFilter(m) {
  appState.gymMuscleFilter = m;
  renderGymView();
}

function classifyMuscleGroup(muscle) {
  const s = (muscle || '').toLowerCase();
  if (s.includes('quad') || s.includes('glute') || s.includes('hamstring') || s.includes('leg') || s.includes('calv') || s.includes('adduct')) return 'lower';
  if (s.includes('chest') || s.includes('pec') || s.includes('shoulder') || s.includes('delt') || s.includes('tricep') || s.includes('push')) return 'push';
  if (s.includes('back') || s.includes('lat') || s.includes('row') || s.includes('bicep') || s.includes('pull')) return 'pull';
  return 'core';
}

function renderGymView() {
  const filters = [
    { id: 'all', label: 'ทุกกล้ามเนื้อ' },
    { id: 'lower', label: 'ขา / ก้น / น่อง' },
    { id: 'push', label: 'อก / ไหล่ / Push' },
    { id: 'pull', label: 'หลัง / Pull' },
    { id: 'core', label: 'แกนกลาง / อื่นๆ' }
  ];
  document.getElementById('gymMuscleFilterBar').innerHTML = filters.map(f => `
    <button onclick="setGymMuscleFilter('${f.id}')" class="px-3 py-1.5 rounded-xl text-xs cursor-pointer transition ${
      appState.gymMuscleFilter === f.id
        ? 'font-bold bg-amber-400/20 text-amber-300 border border-amber-400/40'
        : 'font-semibold crystal-btn-ghost'
    }">${f.label}</button>
  `).join('');

  const filtered = appState.gymMuscleFilter === 'all'
    ? appState.gymData
    : appState.gymData.filter(g => classifyMuscleGroup(g.targetMuscle) === appState.gymMuscleFilter);

  const prMap = new Map();
  filtered.forEach(g => {
    if (g.topWeight <= 0) return;
    const key = g.exercise.trim();
    const prev = prMap.get(key);
    if (!prev || g.topWeight > prev.topWeight) prMap.set(key, g);
  });
  const topPrs = Array.from(prMap.values()).sort((a, b) => b.topWeight - a.topWeight).slice(0, 8);
  document.getElementById('gymTotalSessionsBadge').textContent = `${filtered.length} บันทึก • ${prMap.size} ท่า`;

  document.getElementById('gymPrWall').innerHTML = topPrs.length > 0 ? topPrs.map(pr => `
    <div class="crystal-well rounded-2xl p-3.5 border border-amber-400/20 flex flex-col justify-between gap-1">
      <div class="flex items-start justify-between gap-2">
        <span class="text-xs font-bold text-white leading-snug">${escapeHtml(pr.exercise)}</span>
        <span class="text-sm font-extrabold text-amber-300 font-mono shrink-0">${pr.topWeight} kg</span>
      </div>
      <div class="text-[10px] text-sky-300 truncate">${escapeHtml(pr.targetMuscle || 'Strength')}</div>
      <div class="text-[10px] text-slate-500 font-mono">${escapeHtml(pr.setsReps)} • ${escapeHtml(pr.date)}</div>
    </div>
  `).join('') : `<div class="text-xs text-slate-400 col-span-full">ยังไม่มีข้อมูลน้ำหนักสูงสุดในหมวดนี้</div>`;

  const tbody = document.getElementById('gymTableBody');
  if (filtered.length === 0) {
    tbody.innerHTML = `<tr><td colspan="8" class="p-8 text-center text-slate-500">ไม่มีข้อมูลเวทเทรนนิ่งในหมวดนี้</td></tr>`;
    return;
  }
  tbody.innerHTML = filtered.map(g => `
    <tr>
      <td class="p-3.5 whitespace-nowrap">
        <div class="text-white font-mono font-semibold">${escapeHtml(g.date || '—')}</div>
        <div class="text-[10px] text-slate-400">${escapeHtml(g.dayOfWeek)}</div>
      </td>
      <td class="p-3.5 whitespace-nowrap">${g.done
        ? '<span class="px-2 py-0.5 rounded-full bg-emerald-400/15 text-emerald-300 border border-emerald-400/30 text-[10px] font-bold">Done</span>'
        : '<span class="px-2 py-0.5 rounded-full bg-white/5 text-slate-400 border border-white/10 text-[10px]">Planned</span>'}</td>
      <td class="p-3.5 font-semibold text-white min-w-[160px]">${escapeHtml(g.exercise)}</td>
      <td class="p-3.5 text-sky-300 whitespace-nowrap">${escapeHtml(g.targetMuscle || '—')}</td>
      <td class="p-3.5 text-slate-200 font-mono whitespace-nowrap">${escapeHtml(g.setsReps)}</td>
      <td class="p-3.5 text-amber-300 font-extrabold font-mono whitespace-nowrap">${g.topWeight > 0 ? g.topWeight + ' kg' : 'BW'}</td>
      <td class="p-3.5 text-slate-300 font-mono text-[11px] max-w-[200px] truncate" title="${escapeHtml(g.actualWeights)}">${escapeHtml(g.actualWeights || '—')}</td>
      <td class="p-3.5 text-slate-400 text-[11px] max-w-md">${escapeHtml(g.cues || '—')}</td>
    </tr>
  `).join('');
}

// ============================================================================
// MODALS: SETTINGS, ADD MEAL, ECOSYSTEM
// ============================================================================
function openSettingsModal() {
  document.getElementById('settingSheetId').value = appState.spreadsheetId;
  document.getElementById('settingGasUrl').value = appState.gasUrl;
  document.getElementById('settingsModal').classList.remove('hidden');
}
function closeSettingsModal() { document.getElementById('settingsModal').classList.add('hidden'); }
function resetToMasterSheet() {
  document.getElementById('settingSheetId').value = DEFAULT_SPREADSHEET_ID;
  document.getElementById('settingGasUrl').value = DEFAULT_GAS_URL;
  saveSettings();
}
function saveSettings() {
  const newId = extractSpreadsheetId(document.getElementById('settingSheetId').value);
  const newGas = document.getElementById('settingGasUrl').value.trim();
  appState.spreadsheetId = newId;
  appState.gasUrl = newGas;
  localStorage.setItem('healthhub_sheet_id', newId);
  localStorage.setItem('healthhub_gas_url', newGas);
  updateHeaderDbInfo();
  closeSettingsModal();
  syncData();
}

function openAddMealModal() {
  document.getElementById('newMealDate').value = appState.selectedDate || toDisplayDate(new Date().toISOString().split('T')[0]);
  document.getElementById('addMealModal').classList.remove('hidden');
}
function closeAddMealModal() { document.getElementById('addMealModal').classList.add('hidden'); }

async function submitNewMeal() {
  const date = document.getElementById('newMealDate').value.trim();
  const mealType = document.getElementById('newMealType').value;
  const menu = document.getElementById('newMealMenu').value.trim();
  const cal = parseInt(document.getElementById('newMealCal').value) || 0;
  const pro = parseFloat(document.getElementById('newMealPro').value) || 0;
  const carb = parseFloat(document.getElementById('newMealCarb').value) || 0;
  const fat = parseFloat(document.getElementById('newMealFat').value) || 0;
  const sodium = parseInt(document.getElementById('newMealSodium').value) || 0;
  const note = document.getElementById('newMealNote').value.trim();

  if (!menu) {
    showCrystalToast('กรุณากรอกชื่อเมนูอาหาร', 'error');
    return;
  }

  appState.nutritionData.unshift({
    date, mealType, menu, calories: cal, protein: pro, carbs: carb, fat,
    sugar: 0, fiber: 0, sodium, micros: {}, note
  });

  closeAddMealModal();
  updateNavBadges();
  renderOverview();
  if (appState.activeView === 'nutrition') renderNutritionView();

  if (appState.gasUrl && appState.gasUrl.startsWith('https://script.google.com')) {
    try {
      await fetch(appState.gasUrl, {
        method: 'POST',
        mode: 'no-cors',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ action: 'nutrition', date, meal: mealType, menu, calories: cal, protein: pro, carbs: carb, fat, sodium, note })
      });
      showCrystalToast('บันทึกข้อมูลเรียบร้อยและกำลังส่งเข้า Google Sheets', 'success');
    } catch (e) {
      console.warn('Could not post to GAS endpoint:', e);
    }
  } else {
    showCrystalToast('บันทึกมื้ออาหารในหน้าจอแล้ว', 'success');
  }
}

function openEcosystemModal() { document.getElementById('ecosystemModal').classList.remove('hidden'); }
function closeEcosystemModal() { document.getElementById('ecosystemModal').classList.add('hidden'); }

/**
 * ============================================================================
 * Monthly Instagram Reel Showcase (1080x1920 9:16)
 * ============================================================================
 */
let reelState = {
  selectedMonth: '',
  bgImage: null,
  computedData: null
};

function parseDurationMinutes(val) {
  if (!val) return 0;
  if (typeof val === 'number') return Math.round(val);
  const str = String(val).trim();
  if (!str) return 0;
  if (str.includes(':')) {
    const parts = str.split(':').map(p => parseInt(p) || 0);
    if (parts.length === 3) return parts[0] * 60 + parts[1] + Math.round(parts[2] / 60);
    if (parts.length === 2) return parts[0] + Math.round(parts[1] / 60);
  }
  const num = parseInt(str.replace(/[^\d]/g, ''));
  return isNaN(num) ? 0 : num;
}

function formatMonthTitleTh(monthCode) {
  if (!monthCode) return '';
  const parts = monthCode.split('-');
  if (parts.length < 2) return monthCode;
  const monthNames = ['', 'มกราคม', 'กุมภาพันธ์', 'มีนาคม', 'เมษายน', 'พฤษภาคม', 'มิถุนายน', 'กรกฎาคม', 'สิงหาคม', 'กันยายน', 'ตุลาคม', 'พฤศจิกายน', 'ธันวาคม'];
  const mIdx = parseInt(parts[1], 10) || 1;
  return `${(mIdx >= 1 && mIdx <= 12) ? monthNames[mIdx] : parts[1]} ${parts[0]}`;
}

function extractAvailableMonths() {
  const months = new Set();
  appState.dates.forEach(d => { const iso = toIsoDate(d); if (iso && iso.length >= 7) months.add(iso.slice(0, 7)); });
  appState.workoutData.forEach(w => { const iso = toIsoDate(w.date); if (iso && iso.length >= 7) months.add(iso.slice(0, 7)); });
  if (months.size === 0) {
    const now = new Date();
    months.add(`${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}`);
  }
  return Array.from(months).sort().reverse();
}

function computeMonthlyReelData(monthCode) {
  const bmr = getActiveBmrKcal();
  const monthWorkouts = appState.workoutData.filter(w => { const iso = toIsoDate(w.date); return iso && iso.startsWith(monthCode); });
  const monthDates = new Set();
  appState.dates.forEach(d => { const iso = toIsoDate(d); if (iso && iso.startsWith(monthCode)) monthDates.add(d); });
  monthWorkouts.forEach(w => { const iso = toIsoDate(w.date); if (iso && iso.startsWith(monthCode)) monthDates.add(w.date); });
  appState.nutritionData.forEach(n => { const iso = toIsoDate(n.date); if (iso && iso.startsWith(monthCode)) monthDates.add(n.date); });

  let totalIntake = 0, totalTdee = 0, totalWorkoutMin = 0;
  monthWorkouts.forEach(w => { totalWorkoutMin += parseDurationMinutes(w.duration); });

  monthDates.forEach(date => {
    const dayMeals = appState.nutritionData.filter(m => m.date === date);
    const dayW = monthWorkouts.filter(w => w.date === date);
    const dayIntake = dayMeals.reduce((acc, m) => acc + (m.calories || 0), 0);
    const dayActiveBurn = dayW.reduce((acc, w) => acc + (w.calories || 0), 0);
    const tef = Math.round(dayIntake * TEF_FACTOR);
    totalIntake += dayIntake;
    totalTdee += (bmr + NEAT_KCAL + tef + dayActiveBurn);
  });

  if (totalTdee === 0 && monthDates.size > 0) totalTdee = monthDates.size * (bmr + NEAT_KCAL);
  const netBalance = totalIntake - totalTdee;

  const runWorkouts = monthWorkouts.filter(w => /run|trail|ultra|วิ่ง|jog/i.test(w.type || ''));
  let runDistanceKm = 0, runElevationM = 0, runDurationMin = 0;
  runWorkouts.forEach(w => {
    runDistanceKm += (w.distance || 0);
    runElevationM += (w.elevation || 0);
    runDurationMin += parseDurationMinutes(w.duration);
  });

  const modalityMap = {};
  monthWorkouts.forEach(w => {
    const rawType = (w.type || '').trim();
    const low = rawType.toLowerCase();
    let normType = rawType || 'ออกกำลังกาย', emoji = '⚡';
    if (low.includes('run') || low.includes('trail') || low.includes('วิ่ง')) { normType = 'วิ่ง / เทรล'; emoji = '🏃'; }
    else if (low.includes('pilates')) { normType = 'พิลาทิส (Pilates)'; emoji = '🧘'; }
    else if (low.includes('yoga')) { normType = 'โยคะ (Yoga)'; emoji = '🧘'; }
    else if (low.includes('strength') || low.includes('weight') || low.includes('gym')) { normType = 'ยกเวท (Strength)'; emoji = '🏋️'; }

    if (!modalityMap[normType]) modalityMap[normType] = { type: normType, emoji, count: 0, durationMin: 0, calories: 0 };
    modalityMap[normType].count += 1;
    modalityMap[normType].durationMin += parseDurationMinutes(w.duration);
    modalityMap[normType].calories += (w.calories || 0);
  });

  return {
    monthCode,
    monthTitleTh: formatMonthTitleTh(monthCode),
    totalWorkoutDurationMin: totalWorkoutMin,
    totalIntakeKcal: totalIntake,
    totalBurnKcal: totalTdee,
    netBalanceKcal: netBalance,
    runDistanceKm,
    runElevationGainM: runElevationM,
    runDurationMin,
    runSessionsCount: runWorkouts.length,
    modalityStats: Object.values(modalityMap).sort((a, b) => b.durationMin - a.durationMin)
  };
}

function openReelModal() {
  const months = extractAvailableMonths();
  const select = document.getElementById('reelMonthSelect');
  select.innerHTML = '';
  months.forEach(m => {
    const opt = document.createElement('option');
    opt.value = m;
    opt.textContent = formatMonthTitleTh(m);
    opt.className = 'bg-obsidian-card text-white';
    select.appendChild(opt);
  });
  if (!reelState.selectedMonth || !months.includes(reelState.selectedMonth)) reelState.selectedMonth = months[0] || '2026-11';
  select.value = reelState.selectedMonth;
  document.getElementById('reelModal').classList.remove('hidden');
  updateReelShowcase();
}
function closeReelModal() { document.getElementById('reelModal').classList.add('hidden'); }
function onReelMonthChanged(val) { reelState.selectedMonth = val; updateReelShowcase(); }

function onReelPhotoSelected(event) {
  const file = event.target.files && event.target.files[0];
  if (!file) return;
  const reader = new FileReader();
  reader.onload = (e) => {
    const img = new Image();
    img.onload = () => {
      reelState.bgImage = img;
      document.getElementById('clearPhotoBtn').classList.remove('hidden');
      document.getElementById('uploadPhotoLabel').textContent = `รูปถ่าย: ${file.name.slice(0, 20)}...`;
      renderReelCanvas();
    };
    img.src = e.target.result;
  };
  reader.readAsDataURL(file);
}

function clearReelPhoto() {
  reelState.bgImage = null;
  document.getElementById('reelPhotoInput').value = '';
  document.getElementById('clearPhotoBtn').classList.add('hidden');
  document.getElementById('uploadPhotoLabel').textContent = 'เลือกรูปถ่ายสำหรับพื้นหลัง (ภาพแนวตั้งสวยสุด)';
  renderReelCanvas();
}

function updateReelShowcase() {
  const data = computeMonthlyReelData(reelState.selectedMonth);
  reelState.computedData = data;
  document.getElementById('reelStatRunDist').textContent = `${data.runDistanceKm.toFixed(1)} km`;
  document.getElementById('reelStatRunElev').textContent = `+${data.runElevationGainM} m (${data.runSessionsCount} รอบ)`;
  const netKcal = Math.abs(data.netBalanceKcal).toLocaleString();
  const netEl = document.getElementById('reelStatNet');
  if (data.netBalanceKcal < 0) {
    netEl.textContent = `-${netKcal} kcal Deficit`;
    netEl.className = 'text-sm font-extrabold text-emerald-300';
  } else {
    netEl.textContent = `+${netKcal} kcal Surplus`;
    netEl.className = 'text-sm font-extrabold text-amber-300';
  }
  document.getElementById('reelStatIntakeTdee').textContent = `In: ${data.totalIntakeKcal.toLocaleString()} | TDEE: ${data.totalBurnKcal.toLocaleString()}`;
  const h = Math.floor(data.totalWorkoutDurationMin / 60);
  const m = data.totalWorkoutDurationMin % 60;
  document.getElementById('reelStatDuration').textContent = `${h} ชม. ${m} นาที`;
  document.getElementById('reelStatModalities').textContent = data.modalityStats.slice(0, 3).map(s => s.type.split(' ')[0]).join(', ') || 'ยังไม่มีข้อมูล';
  document.getElementById('reelCaptionText').value = generateReelCaption(data);
  renderReelCanvas();
}

function generateReelCaption(data) {
  const h = Math.floor(data.totalWorkoutDurationMin / 60);
  const m = data.totalWorkoutDurationMin % 60;
  const netLabel = data.netBalanceKcal < 0 ? `Deficit: -${Math.abs(data.netBalanceKcal).toLocaleString()} kcal` : `Surplus: +${data.netBalanceKcal.toLocaleString()} kcal`;
  const modalitiesText = data.modalityStats.map(s => `${s.emoji || '•'} ${s.type} (${s.count} ครั้ง, ${Math.floor(s.durationMin / 60)}h${s.durationMin % 60}m)`).join('\n• ');
  return `สรุปผลงานประจำเดือน ${data.monthTitleTh}\n\nเวลาออกกำลังกายรวม: ${h} ชม. ${m} นาที\nวิ่งสะสม: ${data.runDistanceKm.toFixed(1)} km (Elevation +${data.runElevationGainM} m)\nEnergy Balance: ${netLabel}\n(Intake ${data.totalIntakeKcal.toLocaleString()} kcal | TDEE ${data.totalBurnKcal.toLocaleString()} kcal)\n\nกิจกรรมทั้งหมด:\n• ${modalitiesText}\n\n#HealthHubCrystal #TrailRunning #FitnessReels`;
}

function copyReelCaption() {
  const txt = document.getElementById('reelCaptionText').value;
  if (!txt) return;
  navigator.clipboard.writeText(txt).then(() => {
    showCrystalToast('คัดลอกแคปชั่นสำหรับลง IG เรียบร้อยแล้ว', 'success');
  }).catch(() => {
    showCrystalToast('ไม่สามารถคัดลอกได้อัตโนมัติ กรุณาคัดลอกด้วยตนเอง', 'error');
  });
}

function drawRoundedRect(ctx, x, y, width, height, radius, fillStyle, strokeStyle, lineWidth) {
  ctx.beginPath();
  ctx.moveTo(x + radius, y);
  ctx.lineTo(x + width - radius, y);
  ctx.quadraticCurveTo(x + width, y, x + width, y + radius);
  ctx.lineTo(x + width, y + height - radius);
  ctx.quadraticCurveTo(x + width, y + height, x + width - radius, y + height);
  ctx.lineTo(x + radius, y + height);
  ctx.quadraticCurveTo(x, y + height, x, y + height - radius);
  ctx.lineTo(x, y + radius);
  ctx.quadraticCurveTo(x, y, x + radius, y);
  ctx.closePath();
  if (fillStyle) { ctx.fillStyle = fillStyle; ctx.fill(); }
  if (strokeStyle && lineWidth) { ctx.strokeStyle = strokeStyle; ctx.lineWidth = lineWidth; ctx.stroke(); }
}

function renderReelCanvas() {
  const canvas = document.getElementById('reelPreviewCanvas');
  if (!canvas || !reelState.computedData) return;
  const ctx = canvas.getContext('2d');
  const data = reelState.computedData;
  const w = 1080, h = 1920;
  canvas.width = w; canvas.height = h;

  if (reelState.bgImage) {
    const img = reelState.bgImage;
    const scale = Math.max(w / img.width, h / img.height);
    ctx.drawImage(img, (w - img.width * scale) / 2, (h - img.height * scale) / 2, img.width * scale, img.height * scale);
    const og = ctx.createLinearGradient(0, 0, 0, h);
    og.addColorStop(0, 'rgba(6, 9, 17, 0.78)');
    og.addColorStop(0.5, 'rgba(6, 9, 17, 0.76)');
    og.addColorStop(1, 'rgba(6, 9, 17, 0.96)');
    ctx.fillStyle = og; ctx.fillRect(0, 0, w, h);
  } else {
    const bg = ctx.createLinearGradient(0, 0, w, h);
    bg.addColorStop(0, '#060911'); bg.addColorStop(0.5, '#0A1224'); bg.addColorStop(1, '#060911');
    ctx.fillStyle = bg; ctx.fillRect(0, 0, w, h);
    const g1 = ctx.createRadialGradient(200, 300, 20, 200, 300, 520);
    g1.addColorStop(0, 'rgba(56, 189, 248, 0.14)'); g1.addColorStop(1, 'rgba(56, 189, 248, 0)');
    ctx.fillStyle = g1; ctx.fillRect(0, 0, w, h);
  }

  drawRoundedRect(ctx, 60, 80, 380, 48, 24, 'rgba(56, 189, 248, 0.16)', 'rgba(125, 211, 252, 0.4)', 2);
  ctx.font = '700 20px "Outfit", sans-serif'; ctx.fillStyle = '#7DD3FC';
  ctx.fillText('HEALTHHUB CRYSTAL', 92, 111);
  ctx.font = '800 62px "Outfit", "Noto Sans Thai", sans-serif'; ctx.fillStyle = '#FFFFFF';
  ctx.fillText(data.monthTitleTh, 60, 200);
  ctx.font = '500 22px "Outfit", "Noto Sans Thai", sans-serif'; ctx.fillStyle = '#94A3B8';
  ctx.fillText('MONTHLY PERFORMANCE & TELEMETRY', 60, 240);

  // Card 1: Running
  drawRoundedRect(ctx, 60, 280, 960, 430, 32, 'rgba(14, 22, 39, 0.88)', 'rgba(56, 189, 248, 0.35)', 2);
  ctx.font = '700 22px "Outfit", "Noto Sans Thai", sans-serif'; ctx.fillStyle = '#38BDF8';
  ctx.fillText('RUNNING & TRAIL SPOTLIGHT', 100, 335);
  ctx.font = '800 84px "Outfit", sans-serif'; ctx.fillStyle = '#7DD3FC';
  ctx.fillText(data.runDistanceKm.toFixed(1), 100, 440);
  ctx.font = '700 36px "Outfit", sans-serif'; ctx.fillStyle = '#94A3B8';
  ctx.fillText('km', 100 + ctx.measureText(data.runDistanceKm.toFixed(1)).width + 65, 440);
  ctx.font = '700 42px "Outfit", sans-serif'; ctx.fillStyle = '#FFFFFF';
  ctx.fillText(`+${data.runElevationGainM} m`, 100, 560);
  ctx.fillText(`${Math.floor(data.runDurationMin / 60)}h ${data.runDurationMin % 60}m`, 430, 560);
  ctx.fillText(`${data.runSessionsCount} ครั้ง`, 740, 560);
  ctx.font = '500 20px "Outfit", "Noto Sans Thai", sans-serif'; ctx.fillStyle = '#94A3B8';
  ctx.fillText('Elevation Gain', 100, 598); ctx.fillText('เวลาวิ่งสะสม', 430, 598); ctx.fillText('จำนวนเซสชัน', 740, 598);

  // Card 2: Energy Balance
  drawRoundedRect(ctx, 60, 740, 960, 370, 32, 'rgba(14, 22, 39, 0.88)', 'rgba(52, 211, 153, 0.35)', 2);
  ctx.font = '700 22px "Outfit", "Noto Sans Thai", sans-serif'; ctx.fillStyle = '#34D399';
  ctx.fillText('METABOLIC & ENERGY BALANCE', 100, 795);
  const isDeficit = data.netBalanceKcal < 0;
  ctx.font = '800 60px "Outfit", "Noto Sans Thai", sans-serif';
  ctx.fillStyle = isDeficit ? '#34D399' : '#FBBF24';
  ctx.fillText(`${isDeficit ? '-' : '+'}${Math.abs(data.netBalanceKcal).toLocaleString()} kcal`, 100, 885);
  ctx.font = '700 24px "Outfit", "Noto Sans Thai", sans-serif';
  ctx.fillStyle = isDeficit ? '#6EE7B7' : '#FCD34D';
  ctx.fillText(isDeficit ? 'Calorie Deficit สุทธิ' : 'Calorie Surplus สุทธิ', 100, 925);
  drawRoundedRect(ctx, 100, 995, 390, 85, 20, 'rgba(56, 189, 248, 0.1)', 'rgba(56, 189, 248, 0.25)', 1.5);
  ctx.font = '500 18px "Outfit", "Noto Sans Thai", sans-serif'; ctx.fillStyle = '#94A3B8'; ctx.fillText('Intake รับเข้า', 125, 1028);
  ctx.font = '700 28px "Outfit", sans-serif'; ctx.fillStyle = '#7DD3FC'; ctx.fillText(`${data.totalIntakeKcal.toLocaleString()} kcal`, 125, 1064);
  drawRoundedRect(ctx, 510, 995, 410, 85, 20, 'rgba(251, 191, 36, 0.1)', 'rgba(251, 191, 36, 0.25)', 1.5);
  ctx.font = '500 18px "Outfit", "Noto Sans Thai", sans-serif'; ctx.fillStyle = '#94A3B8'; ctx.fillText('TDEE เผาผลาญรวม', 535, 1028);
  ctx.font = '700 28px "Outfit", sans-serif'; ctx.fillStyle = '#FBBF24'; ctx.fillText(`${data.totalBurnKcal.toLocaleString()} kcal`, 535, 1064);

  // Card 3: Total Time
  drawRoundedRect(ctx, 60, 1140, 960, 260, 32, 'rgba(14, 22, 39, 0.88)', 'rgba(251, 191, 36, 0.35)', 2);
  ctx.font = '700 22px "Outfit", "Noto Sans Thai", sans-serif'; ctx.fillStyle = '#FBBF24';
  ctx.fillText('TOTAL TRAINING TIME', 100, 1195);
  ctx.font = '800 66px "Outfit", "Noto Sans Thai", sans-serif'; ctx.fillStyle = '#FFFFFF';
  ctx.fillText(`${Math.floor(data.totalWorkoutDurationMin / 60)} ชม. ${data.totalWorkoutDurationMin % 60} นาที`, 100, 1285);
  ctx.font = '500 22px "Outfit", "Noto Sans Thai", sans-serif'; ctx.fillStyle = '#94A3B8';
  ctx.fillText(`เฉลี่ย ~${(data.totalWorkoutDurationMin / 60 / 4.3).toFixed(1)} ชั่วโมงต่อสัปดาห์`, 100, 1335);

  // Card 4: Modalities
  drawRoundedRect(ctx, 60, 1430, 960, 340, 32, 'rgba(14, 22, 39, 0.88)', 'rgba(167, 139, 250, 0.35)', 2);
  ctx.font = '700 22px "Outfit", "Noto Sans Thai", sans-serif'; ctx.fillStyle = '#A78BFA';
  ctx.fillText('ACTIVITY BREAKDOWN', 100, 1485);
  data.modalityStats.slice(0, 4).forEach((m, idx) => {
    const ry = 1545 + idx * 52;
    ctx.font = '700 24px "Outfit", "Noto Sans Thai", sans-serif'; ctx.fillStyle = '#FFFFFF';
    ctx.fillText(`${m.emoji || '•'} ${m.type}`, 100, ry);
    const durStr = Math.floor(m.durationMin / 60) > 0 ? `${Math.floor(m.durationMin / 60)}h ${m.durationMin % 60}m` : `${m.durationMin % 60}m`;
    ctx.font = '500 22px "Outfit", "Noto Sans Thai", sans-serif'; ctx.fillStyle = '#CBD5E1';
    ctx.fillText(`${m.count} ครั้ง  •  ${durStr}  •  ${m.calories.toLocaleString()} kcal`, 520, ry);
  });

  ctx.font = '600 20px "Outfit", sans-serif'; ctx.fillStyle = '#64748B'; ctx.textAlign = 'center';
  ctx.fillText('HEALTHHUB CRYSTAL • FULL-TELEMETRY SUITE', w / 2, 1840);
  ctx.textAlign = 'left';
}

function downloadReelImage() {
  const canvas = document.getElementById('reelPreviewCanvas');
  if (!canvas) return;
  const a = document.createElement('a');
  a.href = canvas.toDataURL('image/png');
  a.download = `HealthHub_Crystal_Reel_${reelState.selectedMonth || 'showcase'}.png`;
  document.body.appendChild(a);
  a.click();
  document.body.removeChild(a);
}
