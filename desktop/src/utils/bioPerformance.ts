import type { BodyCompEntry, MealEntry, SleepEntry, WorkoutEntry } from '../types/health';

export interface AdaptiveTdeeInput {
  nutritionData: MealEntry[];
  bodycompData: BodyCompEntry[];
  fallbackTdee: number;
  windowDays?: number;
}

export interface AdaptiveTdeeResult {
  adaptiveTdee: number;
  theoreticalTdee: number;
  deltaVsTheoretical: number;
  avgDailyIntakeKcal: number;
  weightDeltaKg: number;
  spanDays: number;
  calorieDays: number;
  weightPoints: number;
  confidence: 'high' | 'medium' | 'low' | 'insufficient';
  recommendationTh: string;
}

export interface RecoveryReadinessInput {
  sleepData: SleepEntry[];
  workoutData: WorkoutEntry[];
  nutritionData: MealEntry[];
  bodycompData: BodyCompEntry[];
  targetDate: string;
}

export interface RecoveryReadinessFactor {
  label: string;
  value: string;
  score: number;
  maxScore: number;
  tone: 'good' | 'warn' | 'bad';
}

export interface RecoveryReadinessResult {
  score: number;
  zone: 'ready' | 'moderate' | 'recover';
  labelTh: string;
  actionTh: string;
  factors: RecoveryReadinessFactor[];
}

const isoDateOnly = (raw: string): string => (raw || '').slice(0, 10);

const diffDaysIso = (startIso: string, endIso: string): number => {
  const s = new Date(`${startIso}T00:00:00Z`).getTime();
  const e = new Date(`${endIso}T00:00:00Z`).getTime();
  if (!Number.isFinite(s) || !Number.isFinite(e)) return 0;
  return Math.round((e - s) / 86_400_000);
};

/**
 * Parses duration strings such as "7h 30m", "7:30", "450", "7.5", or "7 ชม. 20 นาที".
 */
export function parseSleepHours(totalSleep: string): number {
  const raw = (totalSleep || '').trim();
  if (!raw) return 0;

  const colonMatch = raw.match(/(\d+)\s*:\s*(\d+)/);
  if (colonMatch) {
    const h = Number(colonMatch[1]);
    const m = Number(colonMatch[2]);
    if (Number.isFinite(h) && Number.isFinite(m)) return Math.round((h + m / 60) * 100) / 100;
  }

  const hmMatch = raw.match(/(\d+(?:\.\d+)?)\s*(?:h|hr|hrs|ชม\.?)\s*(?:(\d+)\s*(?:m|min|นาที))?/i);
  if (hmMatch) {
    const h = Number(hmMatch[1]);
    const m = hmMatch[2] ? Number(hmMatch[2]) : 0;
    if (Number.isFinite(h) && Number.isFinite(m)) return Math.round((h + m / 60) * 100) / 100;
  }

  const num = Number(raw.replace(/[^\d.]/g, ''));
  if (!Number.isFinite(num) || num <= 0) return 0;
  // Treat plain values > 24 as minutes (e.g. 450 -> 7.5h)
  return num > 24 ? Math.round((num / 60) * 100) / 100 : Math.round(num * 100) / 100;
}

/**
 * Empirical Adaptive TDEE calibration using actual intake vs smoothed body weight trend (7,700 kcal/kg).
 */
export function calculateAdaptiveTdee(input: AdaptiveTdeeInput): AdaptiveTdeeResult {
  const theoreticalTdee = Math.max(1000, Math.round(input.fallbackTdee || 2000));
  const windowDays = Math.max(7, input.windowDays ?? 21);

  const weights = input.bodycompData
    .filter((b) => b.weight > 20 && /^\d{4}-\d{2}-\d{2}/.test(isoDateOnly(b.date)))
    .map((b) => ({ date: isoDateOnly(b.date), weight: b.weight }))
    .sort((a, b) => a.date.localeCompare(b.date));

  const latestWeightDate = weights.length > 0 ? weights[weights.length - 1].date : '';
  const windowWeights = latestWeightDate
    ? weights.filter((w) => diffDaysIso(w.date, latestWeightDate) <= windowDays)
    : [];

  const dailyKcalMap = new Map<string, number>();
  for (const meal of input.nutritionData) {
    const d = isoDateOnly(meal.date);
    if (!/^\d{4}-\d{2}-\d{2}$/.test(d)) continue;
    dailyKcalMap.set(d, (dailyKcalMap.get(d) || 0) + Math.max(0, Number(meal.calories) || 0));
  }

  const anchorDate =
    latestWeightDate ||
    Array.from(dailyKcalMap.keys()).sort().pop() ||
    '';

  const validCalDays = Array.from(dailyKcalMap.entries()).filter(
    ([d, kcal]) =>
      kcal >= 600 &&
      (!anchorDate || (diffDaysIso(d, anchorDate) >= 0 && diffDaysIso(d, anchorDate) <= windowDays))
  );

  const spanDays =
    windowWeights.length >= 2
      ? diffDaysIso(windowWeights[0].date, windowWeights[windowWeights.length - 1].date)
      : 0;

  if (windowWeights.length < 2 || spanDays < 5 || validCalDays.length < 4) {
    return {
      adaptiveTdee: theoreticalTdee,
      theoreticalTdee,
      deltaVsTheoretical: 0,
      avgDailyIntakeKcal:
        validCalDays.length > 0
          ? Math.round(validCalDays.reduce((s, [, k]) => s + k, 0) / validCalDays.length)
          : 0,
      weightDeltaKg: 0,
      spanDays,
      calorieDays: validCalDays.length,
      weightPoints: windowWeights.length,
      confidence: 'insufficient',
      recommendationTh:
        'ต้องการน้ำหนักอย่างน้อย 2 ครั้ง (ห่าง ≥ 5 วัน) และบันทึกแคลอรี ≥ 4 วัน เพื่อคำนวณ TDEE จริง',
    };
  }

  const sliceSize = windowWeights.length >= 4 ? 2 : 1;
  const startSlice = windowWeights.slice(0, sliceSize);
  const endSlice = windowWeights.slice(-sliceSize);
  const startWeight = startSlice.reduce((s, w) => s + w.weight, 0) / startSlice.length;
  const endWeight = endSlice.reduce((s, w) => s + w.weight, 0) / endSlice.length;
  const weightDeltaKg = Math.round((endWeight - startWeight) * 100) / 100;

  const avgDailyIntakeKcal = Math.round(
    validCalDays.reduce((s, [, k]) => s + k, 0) / validCalDays.length
  );
  const rawAdaptive = Math.round(avgDailyIntakeKcal - (weightDeltaKg * 7700) / spanDays);
  const adaptiveTdee = Math.min(5000, Math.max(1000, rawAdaptive));
  const deltaVsTheoretical = adaptiveTdee - theoreticalTdee;

  const confidence: AdaptiveTdeeResult['confidence'] =
    spanDays >= 14 && validCalDays.length >= 10
      ? 'high'
      : spanDays >= 7 && validCalDays.length >= 5
        ? 'medium'
        : 'low';

  let recommendationTh = 'TDEE จริงใกล้เคียงสูตรคำนวณ — รักษาเป้าระยะนี้ต่อได้ดี';
  if (deltaVsTheoretical >= 120) {
    recommendationTh = `เผาผลาญจริงสูงกว่าสูตร +${deltaVsTheoretical} kcal/วัน — เพิ่มโควตาอาหารได้เล็กน้อยหากอ่อนล้า`;
  } else if (deltaVsTheoretical <= -120) {
    recommendationTh = `เผาผลาญจริงต่ำกว่าสูตร ${deltaVsTheoretical} kcal/วัน — ลดแคลอรีเบาๆ หรือเพิ่ม NEAT/ก้าวเดิน`;
  }

  return {
    adaptiveTdee,
    theoreticalTdee,
    deltaVsTheoretical,
    avgDailyIntakeKcal,
    weightDeltaKg,
    spanDays,
    calorieDays: validCalDays.length,
    weightPoints: windowWeights.length,
    confidence,
    recommendationTh,
  };
}

/**
 * Computes a 0-100 daily Recovery Readiness Score combining Sleep, Training Load, Fueling, and RHR trend.
 */
export function calculateRecoveryReadiness(
  input: RecoveryReadinessInput
): RecoveryReadinessResult {
  const targetIso = isoDateOnly(input.targetDate);
  const inTrailing = (rawDate: string, maxDaysAgo: number): boolean => {
    const d = diffDaysIso(isoDateOnly(rawDate), targetIso);
    return d >= 0 && d <= maxDaysAgo;
  };

  // 1. Sleep (35 pts)
  const latestSleep =
    input.sleepData
      .filter((s) => inTrailing(s.date, 1))
      .sort((a, b) => isoDateOnly(b.date).localeCompare(isoDateOnly(a.date)))[0] ||
    [...input.sleepData].sort((a, b) => isoDateOnly(b.date).localeCompare(isoDateOnly(a.date)))[0];

  let sleepPts = 20;
  let sleepValue = 'ไม่มีข้อมูล';
  if (latestSleep) {
    const hrs = parseSleepHours(latestSleep.totalSleep);
    if (latestSleep.score > 0) {
      sleepPts = Math.round((Math.min(100, latestSleep.score) / 100) * 32);
      sleepValue = `${latestSleep.score} คะแนน${hrs > 0 ? ` (${hrs} ชม.)` : ''}`;
    } else if (hrs > 0) {
      sleepPts = hrs >= 7.5 ? 32 : hrs >= 6.5 ? 25 : hrs >= 5.5 ? 16 : 8;
      sleepValue = `${hrs} ชม.`;
    }
    if (latestSleep.avgHrv >= 45) {
      sleepPts = Math.min(35, sleepPts + 3);
    }
  }

  // 2. Training Load Balance (25 pts)
  const recentWorkouts = input.workoutData.filter((w) => inTrailing(w.date, 2));
  const trailingWorkoutKcal = Math.round(
    recentWorkouts.reduce((s, w) => s + Math.max(0, Number(w.calories) || 0), 0)
  );
  const maxRecoveryHrs = recentWorkouts.reduce(
    (m, w) => Math.max(m, Number(w.recoveryHrs) || 0),
    0
  );
  let loadPts = 22;
  if (trailingWorkoutKcal > 1800 || maxRecoveryHrs >= 48) {
    loadPts = 10;
  } else if (trailingWorkoutKcal > 1100 || maxRecoveryHrs >= 30) {
    loadPts = 17;
  } else if (trailingWorkoutKcal === 0) {
    loadPts = 23;
  }

  // 3. Protein & Fueling (25 pts)
  const latestBody = [...input.bodycompData]
    .filter((b) => b.weight > 20)
    .sort((a, b) => isoDateOnly(b.date).localeCompare(isoDateOnly(a.date)))[0];
  const proteinTarget = latestBody ? Math.max(90, Math.round(latestBody.weight * 1.6)) : 120;

  const recentMeals = input.nutritionData.filter((m) => inTrailing(m.date, 2));
  const mealByDay = new Map<string, { p: number; kcal: number }>();
  for (const m of recentMeals) {
    const d = isoDateOnly(m.date);
    const cur = mealByDay.get(d) || { p: 0, kcal: 0 };
    cur.p += Math.max(0, Number(m.protein) || 0);
    cur.kcal += Math.max(0, Number(m.calories) || 0);
    mealByDay.set(d, cur);
  }
  const dayValues = Array.from(mealByDay.values()).filter((v) => v.kcal >= 400);
  let fuelPts = 15;
  let fuelValue = 'รอข้อมูลอาหาร';
  if (dayValues.length > 0) {
    const avgP = dayValues.reduce((s, v) => s + v.p, 0) / dayValues.length;
    const avgKcal = dayValues.reduce((s, v) => s + v.kcal, 0) / dayValues.length;
    const pRatio = Math.min(1, avgP / proteinTarget);
    const kcalBonus = avgKcal >= 1200 ? 7 : avgKcal >= 900 ? 4 : 2;
    fuelPts = Math.min(25, Math.round(pRatio * 18) + kcalBonus);
    fuelValue = `${Math.round(avgP)}/${proteinTarget} g`;
  }

  // 4. Resting HR Trend (15 pts)
  const hrEntries = input.sleepData.filter((s) => s.avgHr > 35 && inTrailing(s.date, 14));
  let hrPts = 11;
  let hrValue = 'ปกติ';
  if (latestSleep && latestSleep.avgHr > 35 && hrEntries.length >= 2) {
    const baselineHr = hrEntries.reduce((s, e) => s + e.avgHr, 0) / hrEntries.length;
    const delta = latestSleep.avgHr - baselineHr;
    if (delta <= 2) {
      hrPts = 15;
      hrValue = `${latestSleep.avgHr} bpm (นิ่ง)`;
    } else if (delta <= 5) {
      hrPts = 10;
      hrValue = `${latestSleep.avgHr} bpm (+${Math.round(delta)})`;
    } else {
      hrPts = 5;
      hrValue = `${latestSleep.avgHr} bpm (สูง +${Math.round(delta)})`;
    }
  } else if (latestSleep && latestSleep.avgHr > 35) {
    hrPts = 12;
    hrValue = `${latestSleep.avgHr} bpm`;
  }

  const score = Math.min(100, Math.max(0, sleepPts + loadPts + fuelPts + hrPts));
  let zone: RecoveryReadinessResult['zone'] = 'moderate';
  let labelTh = 'พร้อมระดับกลาง (Moderate)';
  let actionTh = 'ซ้อมคุมจังหวะ Zone 2–3 หรือเวทระดับกลางได้ เน้นโปรตีนและน้ำให้ครบ';
  if (score >= 75) {
    zone = 'ready';
    labelTh = 'พร้อมลุยเต็มที่ (Ready)';
    actionTh = 'เหมาะกับวันซ้อมหนัก (Interval / เพิ่มน้ำหนักเวท) ร่างกายฟื้นตัวดีมาก';
  } else if (score < 50) {
    zone = 'recover';
    labelTh = 'ควรพักฟื้น (Recover)';
    actionTh = 'ลดความหนักลงเป็นเดินเบา/ยืดเหยียด เข้านอนเร็วขึ้นและเติมโปรตีน';
  }

  const toneFor = (pts: number, max: number): RecoveryReadinessFactor['tone'] => {
    const r = pts / max;
    return r >= 0.72 ? 'good' : r >= 0.45 ? 'warn' : 'bad';
  };

  return {
    score,
    zone,
    labelTh,
    actionTh,
    factors: [
      { label: 'การนอน', value: sleepValue, score: sleepPts, maxScore: 35, tone: toneFor(sleepPts, 35) },
      { label: 'โหลดซ้อม 3 วัน', value: `${trailingWorkoutKcal} kcal`, score: loadPts, maxScore: 25, tone: toneFor(loadPts, 25) },
      { label: 'โปรตีน & พลังงาน', value: fuelValue, score: fuelPts, maxScore: 25, tone: toneFor(fuelPts, 25) },
      { label: 'ชีพจรพักฟื้น', value: hrValue, score: hrPts, maxScore: 15, tone: toneFor(hrPts, 15) },
    ],
  };
}
