import type {
  AllTelemetryState,
  BodyCompEntry,
  BodyDeviceFilter,
  DayEnergy,
  GymMuscleFilter,
  MicronutrientGroup,
  ModalityStat,
  MonthMeta,
  MonthlyReelData,
  PeriodAggregate,
  PeriodContext,
  PeriodMode,
  WeekMeta,
  WorkoutFilter,
} from '../types/health';
import { DEFAULT_BMR_KCAL, NEAT_KCAL, PROTEIN_TARGET_G, TEF_FACTOR } from './constants';
import {
  formatMacroNum,
  formatMonthTitleTh,
  formatThaiMonthShort,
  getWeekMetaFromDisplayDate,
  parseDurationMinutes,
  toDisplayDate,
  toIsoDate,
} from './format';

export function getActiveBmr(bodycompData: BodyCompEntry[]): { bmr: number; source: string } {
  const latestWithBmr = bodycompData.find((b) => b.bmr > 800);
  if (latestWithBmr) {
    return { bmr: Math.round(latestWithBmr.bmr), source: latestWithBmr.source };
  }
  return { bmr: DEFAULT_BMR_KCAL, source: 'Baseline' };
}

export function extractAvailablePeriods(data: Pick<AllTelemetryState, 'dashboardData' | 'nutritionData' | 'workoutData'>): {
  dates: string[];
  weeks: WeekMeta[];
  months: MonthMeta[];
} {
  const dateSet = new Set<string>();
  const isValid = (d: string) => Boolean(d && /^\d{2}\/\d{2}\/\d{4}$/.test(d));

  data.dashboardData.forEach((r) => {
    const d = toDisplayDate((r._raw || [])[1]);
    if (isValid(d)) dateSet.add(d);
  });
  data.nutritionData.forEach((item) => {
    if (isValid(item.date)) dateSet.add(item.date);
  });
  data.workoutData.forEach((item) => {
    if (isValid(item.date)) dateSet.add(item.date);
  });

  const dates = Array.from(dateSet).sort((a, b) => toIsoDate(b).localeCompare(toIsoDate(a)));
  const weekMap = new Map<string, WeekMeta>();
  const monthMap = new Map<string, MonthMeta>();

  dates.forEach((d) => {
    const wk = getWeekMetaFromDisplayDate(d);
    if (wk) {
      if (!weekMap.has(wk.key)) weekMap.set(wk.key, { ...wk, dates: [] });
      weekMap.get(wk.key)!.dates.push(d);
    }
    const ym = toIsoDate(d).slice(0, 7);
    if (ym && ym.length === 7) {
      if (!monthMap.has(ym)) monthMap.set(ym, { key: ym, label: formatThaiMonthShort(ym), dates: [] });
      monthMap.get(ym)!.dates.push(d);
    }
  });

  return {
    dates,
    weeks: Array.from(weekMap.values()).sort((a, b) => b.key.localeCompare(a.key)),
    months: Array.from(monthMap.values()).sort((a, b) => b.key.localeCompare(a.key)),
  };
}

export function getActivePeriodContext(params: {
  periodMode: PeriodMode;
  selectedDate: string;
  selectedWeek: string;
  selectedMonth: string;
  weeks: WeekMeta[];
  months: MonthMeta[];
}): PeriodContext {
  const { periodMode, selectedDate, selectedWeek, selectedMonth, weeks, months } = params;
  if (periodMode === 'week') {
    const wk = weeks.find((w) => w.key === selectedWeek) || weeks[0];
    return {
      mode: 'week',
      modeLabel: 'รายสัปดาห์',
      title: wk ? wk.label : 'สัปดาห์ล่าสุด',
      dates: wk ? wk.dates : [],
    };
  }
  if (periodMode === 'month') {
    const mo = months.find((m) => m.key === selectedMonth) || months[0];
    return {
      mode: 'month',
      modeLabel: 'รายเดือน',
      title: mo ? mo.label : 'เดือนล่าสุด',
      dates: mo ? mo.dates : [],
    };
  }
  return {
    mode: 'day',
    modeLabel: 'รายวัน',
    title: selectedDate || 'ล่าสุด',
    dates: selectedDate ? [selectedDate] : [],
  };
}

export function computeSingleDayEnergy(date: string, state: AllTelemetryState): DayEnergy {
  const dayMeals = state.nutritionData.filter((m) => m.date === date);
  const dayWorkouts = state.workoutData.filter((w) => w.date === date);
  const dashRow = state.dashboardData.find((r) => toDisplayDate((r._raw || [])[1]) === date);
  const rawDash = dashRow ? dashRow._raw || [] : [];
  const { bmr } = getActiveBmr(state.bodycompData);

  let calIn = 0;
  let protein = 0;
  let carbs = 0;
  let fat = 0;
  let sugar = 0;
  let fiber = 0;
  let sodium = 0;
  const micros: Record<string, number> = {};

  if (dayMeals.length > 0) {
    dayMeals.forEach((m) => {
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
  } else if (rawDash[2] && parseInt(String(rawDash[2]), 10)) {
    calIn = parseInt(String(rawDash[2]).replace(/,/g, ''), 10) || 0;
    const macroStr = String(rawDash[3] || '');
    const pM = macroStr.match(/([\d.]+)\s*P/i);
    const cM = macroStr.match(/([\d.]+)\s*C/i);
    const fM = macroStr.match(/([\d.]+)\s*F/i);
    protein = pM ? parseFloat(pM[1]) : 0;
    carbs = cM ? parseFloat(cM[1]) : 0;
    fat = fM ? parseFloat(fM[1]) : 0;
  }

  let activeBurn = dayWorkouts.reduce((acc, w) => acc + (w.calories || 0), 0);
  let workoutTitle = dayWorkouts.map((w) => w.type).join(' + ') || 'วันพักฟื้น';
  if (activeBurn === 0 && rawDash[5]) {
    const m = String(rawDash[5]).match(/([\d,]+)\s*kcal/);
    if (m) activeBurn = parseInt(m[1].replace(/,/g, ''), 10) || 0;
    workoutTitle = String(rawDash[5]);
  }

  const tef = Math.round(calIn * TEF_FACTOR);
  const calOut = bmr + NEAT_KCAL + tef + activeBurn;
  const calDeficit = calIn - calOut;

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
    micros,
  };
}

export function computePeriodAggregate(dates: string[], state: AllTelemetryState): PeriodAggregate {
  const ordered = [...dates].sort((a, b) => toIsoDate(a).localeCompare(toIsoDate(b)));
  const dailyRows = ordered.map((d) => computeSingleDayEnergy(d, state));
  const daysCount = Math.max(1, dailyRows.length);

  let calIn = 0;
  let calOut = 0;
  let calDeficit = 0;
  let activeBurn = 0;
  let tef = 0;
  let protein = 0;
  let carbs = 0;
  let fat = 0;
  let sugar = 0;
  let fiber = 0;
  let sodium = 0;
  let mealsCount = 0;
  let workoutsCount = 0;
  let proteinGoalDays = 0;
  const micros: Record<string, number> = {};

  dailyRows.forEach((r) => {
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
    micros,
  };
}

export function extractAvailableMonths(dates: string[], workoutData: AllTelemetryState['workoutData']): string[] {
  const months = new Set<string>();
  dates.forEach((d) => {
    const iso = toIsoDate(d);
    if (iso && iso.length >= 7) months.add(iso.slice(0, 7));
  });
  workoutData.forEach((w) => {
    const iso = toIsoDate(w.date);
    if (iso && iso.length >= 7) months.add(iso.slice(0, 7));
  });
  if (months.size === 0) {
    const now = new Date();
    months.add(`${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}`);
  }
  return Array.from(months).sort().reverse();
}

export function computeMonthlyReelData(
  monthCode: string,
  dates: string[],
  state: Pick<AllTelemetryState, 'bodycompData' | 'workoutData' | 'nutritionData'>
): MonthlyReelData {
  const { bmr } = getActiveBmr(state.bodycompData);
  const monthWorkouts = state.workoutData.filter((w) => {
    const iso = toIsoDate(w.date);
    return Boolean(iso && iso.startsWith(monthCode));
  });
  const monthDates = new Set<string>();
  dates.forEach((d) => {
    const iso = toIsoDate(d);
    if (iso && iso.startsWith(monthCode)) monthDates.add(d);
  });
  monthWorkouts.forEach((w) => {
    const iso = toIsoDate(w.date);
    if (iso && iso.startsWith(monthCode)) monthDates.add(w.date);
  });
  state.nutritionData.forEach((n) => {
    const iso = toIsoDate(n.date);
    if (iso && iso.startsWith(monthCode)) monthDates.add(n.date);
  });

  let totalIntake = 0;
  let totalTdee = 0;
  let totalWorkoutMin = 0;
  monthWorkouts.forEach((w) => {
    totalWorkoutMin += parseDurationMinutes(w.duration);
  });

  monthDates.forEach((date) => {
    const dayMeals = state.nutritionData.filter((m) => m.date === date);
    const dayW = monthWorkouts.filter((w) => w.date === date);
    const dayIntake = dayMeals.reduce((acc, m) => acc + (m.calories || 0), 0);
    const dayActiveBurn = dayW.reduce((acc, w) => acc + (w.calories || 0), 0);
    const tef = Math.round(dayIntake * TEF_FACTOR);
    totalIntake += dayIntake;
    totalTdee += bmr + NEAT_KCAL + tef + dayActiveBurn;
  });

  if (totalTdee === 0 && monthDates.size > 0) {
    totalTdee = monthDates.size * (bmr + NEAT_KCAL);
  }
  const netBalance = totalIntake - totalTdee;

  const runWorkouts = monthWorkouts.filter((w) => /run|trail|ultra|วิ่ง|jog/i.test(w.type || ''));
  let runDistanceKm = 0;
  let runElevationM = 0;
  let runDurationMin = 0;
  runWorkouts.forEach((w) => {
    runDistanceKm += w.distance || 0;
    runElevationM += w.elevation || 0;
    runDurationMin += parseDurationMinutes(w.duration);
  });

  const modalityMap: Record<string, ModalityStat> = {};
  monthWorkouts.forEach((w) => {
    const rawType = (w.type || '').trim();
    const low = rawType.toLowerCase();
    let normType = rawType || 'ออกกำลังกาย';
    let emoji = '⚡';
    if (low.includes('run') || low.includes('trail') || low.includes('วิ่ง')) {
      normType = 'วิ่ง / เทรล';
      emoji = '🏃';
    } else if (low.includes('pilates')) {
      normType = 'พิลาทิส (Pilates)';
      emoji = '🧘';
    } else if (low.includes('yoga')) {
      normType = 'โยคะ (Yoga)';
      emoji = '🧘';
    } else if (low.includes('strength') || low.includes('weight') || low.includes('gym')) {
      normType = 'ยกเวท (Strength)';
      emoji = '🏋️';
    }

    if (!modalityMap[normType]) {
      modalityMap[normType] = { type: normType, emoji, count: 0, durationMin: 0, calories: 0 };
    }
    modalityMap[normType].count += 1;
    modalityMap[normType].durationMin += parseDurationMinutes(w.duration);
    modalityMap[normType].calories += w.calories || 0;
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
    modalityStats: Object.values(modalityMap).sort((a, b) => b.durationMin - a.durationMin),
  };
}

export function generateReelCaption(data: MonthlyReelData): string {
  const h = Math.floor(data.totalWorkoutDurationMin / 60);
  const m = data.totalWorkoutDurationMin % 60;
  const netLabel =
    data.netBalanceKcal < 0
      ? `Deficit: -${Math.abs(data.netBalanceKcal).toLocaleString()} kcal`
      : `Surplus: +${data.netBalanceKcal.toLocaleString()} kcal`;
  const modalitiesText = data.modalityStats
    .map(
      (s) =>
        `${s.emoji || '•'} ${s.type} (${s.count} ครั้ง, ${Math.floor(s.durationMin / 60)}h${s.durationMin % 60}m)`
    )
    .join('\n• ');

  return `สรุปผลงานประจำเดือน ${data.monthTitleTh}\n\nเวลาออกกำลังกายรวม: ${h} ชม. ${m} นาที\nวิ่งสะสม: ${data.runDistanceKm.toFixed(1)} km (Elevation +${data.runElevationGainM} m)\nEnergy Balance: ${netLabel}\n(Intake ${data.totalIntakeKcal.toLocaleString()} kcal | TDEE ${data.totalBurnKcal.toLocaleString()} kcal)\n\nกิจกรรมทั้งหมด:\n• ${modalitiesText}\n\n#HealthHubCrystal #TrailRunning #FitnessReels`;
}

export function classifyWorkoutGroup(type: string): Exclude<WorkoutFilter, 'all'> {
  const t = (type || '').toLowerCase();
  if (t.includes('run') || t.includes('trail') || t.includes('ultra') || t.includes('วิ่ง')) return 'run';
  if (t.includes('strength') || t.includes('weight') || t.includes('เวท')) return 'strength';
  if (t.includes('pilates') || t.includes('yoga') || t.includes('stretch')) return 'mobility';
  return 'other';
}

export function classifyBodyDevice(src: string): Exclude<BodyDeviceFilter, 'all'> | 'other' {
  const s = (src || '').toLowerCase();
  if (s.includes('visbody')) return 'visbody';
  if (s.includes('evolt')) return 'evolt';
  if (s.includes('huawei')) return 'huawei';
  return 'other';
}

export function classifyMuscleGroup(muscle: string): Exclude<GymMuscleFilter, 'all'> {
  const s = (muscle || '').toLowerCase();
  if (
    s.includes('quad') ||
    s.includes('glute') ||
    s.includes('hamstring') ||
    s.includes('leg') ||
    s.includes('calv') ||
    s.includes('adduct')
  ) {
    return 'lower';
  }
  if (
    s.includes('chest') ||
    s.includes('pec') ||
    s.includes('shoulder') ||
    s.includes('delt') ||
    s.includes('tricep') ||
    s.includes('push')
  ) {
    return 'push';
  }
  if (s.includes('back') || s.includes('lat') || s.includes('row') || s.includes('bicep') || s.includes('pull')) {
    return 'pull';
  }
  return 'core';
}

export function groupMicronutrients(totals: Record<string, number>): {
  activeCount: number;
  groups: MicronutrientGroup[];
} {
  const rules: Array<{ name: string; color: string; border: string; match: RegExp; items: [string, number][] }> = [
    {
      name: 'แร่ธาตุ & อิเล็กโทรไลต์',
      color: 'text-sky-300',
      border: 'border-sky-400/25',
      match: /potassium|magnesium|zinc|iron|แคลเซียม|calcium/i,
      items: [],
    },
    {
      name: 'กรดอะมิโน & Performance',
      color: 'text-emerald-300',
      border: 'border-emerald-400/25',
      match: /bcaa|creatine|carnitine|collagen|caffeine|theanine/i,
      items: [],
    },
    {
      name: 'กรดไขมัน & ลิพิด',
      color: 'text-amber-300',
      border: 'border-amber-400/25',
      match: /omega|epa|dha|mct|คอลเลสเตอรอล|lecithin|phosphatidyl/i,
      items: [],
    },
    {
      name: 'วิตามินรวม (A, B-Complex, C, D, E, K2)',
      color: 'text-violet-300',
      border: 'border-violet-400/25',
      match: /วิตามิน|vitamin|thiamine|riboflavin|niacin|folic|biotin|choline|inositol/i,
      items: [],
    },
    {
      name: 'สารต้านอนุมูลอิสระ & Phytonutrients',
      color: 'text-rose-300',
      border: 'border-rose-400/25',
      match: /.*/,
      items: [],
    },
  ];

  const activeEntries = Object.entries(totals).filter(([, v]) => v > 0);
  activeEntries.forEach(([key, val]) => {
    const target = rules.find((g) => g.match.test(key));
    if (target) target.items.push([key, val]);
  });

  return {
    activeCount: activeEntries.length,
    groups: rules
      .filter((g) => g.items.length > 0)
      .map(({ name, color, border, items }) => ({ name, color, border, items })),
  };
}

// Workout Curve Engine (hh.curve.v1) - see docs/ARCHITECTURE_CURVE_ENGINE.md
export { buildCurveSummary, downsampleForChart, serializeCurveSummary, CURVE_CONSTANTS } from './curveEngine';

