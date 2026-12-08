export type PeriodMode = 'day' | 'week' | 'month';
export type WorkspaceView = 'overview' | 'nutrition' | 'workout' | 'bodycomp' | 'sleep' | 'gym';
export type NutritionScope = 'period' | 'all';
export type WorkoutFilter = 'all' | 'run' | 'strength' | 'mobility' | 'other';
export type BodyDeviceFilter = 'all' | 'visbody' | 'huawei' | 'evolt';
export type GymMuscleFilter = 'all' | 'lower' | 'push' | 'pull' | 'core';
export type ToastType = 'info' | 'success' | 'error';

export interface ToastItem {
  id: number;
  message: string;
  type: ToastType;
}

export interface RawSheetRow {
  _raw: (string | number | boolean)[];
  [key: string]: string | number | boolean | (string | number | boolean)[];
}

export interface MealEntry {
  date: string;
  mealType: string;
  menu: string;
  calories: number;
  protein: number;
  carbs: number;
  fat: number;
  sugar: number;
  fiber: number;
  sodium: number;
  micros: Record<string, number>;
  note: string;
}

export interface WorkoutEntry {
  date: string;
  fullDateTime: string;
  type: string;
  distance: number;
  duration: string;
  calories: number;
  pace: string;
  elevation: number;
  steps: number;
  avgHr: number;
  maxHr: number;
  trainingEffect: string;
  recoveryHrs: number;
  cadence: number;
  maxCadence: number;
  strideCm: number;
  vertOscCm: number;
  gctMs: number;
  elevationLoss: number;
  powerW: number;
  notes: string;
}

export interface BodyCompEntry {
  date: string;
  source: string;
  weight: number;
  fatPct: number;
  fatKg: number;
  smm: number;
  leanMass: number;
  visceral: number;
  waterPct: number;
  waterKg: number;
  icf: number;
  ecf: number;
  proteinPct: number;
  mineralKg: number;
  bioAge: number;
  bwi: number;
  bmr: number;
  tee: number;
  waistCm: number;
  whr: number;
  apt: number;
  shoulderDeg: number;
  thighCm: number;
  leftArmLean: number;
  rightArmLean: number;
  torsoLean: number;
  leftLegLean: number;
  rightLegLean: number;
  leftArmFat: number;
  rightArmFat: number;
  torsoFat: number;
  leftLegFat: number;
  rightLegFat: number;
  notes: string;
}

export interface SleepEntry {
  date: string;
  bedtime: string;
  wakeUp: string;
  totalSleep: string;
  score: number;
  deepSleep: string;
  lightSleep: string;
  remSleep: string;
  awakeTimes: number;
  deepContinuity: number;
  breathingQuality: number;
  avgHr: number;
  avgHrv: number;
  spo2: number;
  respRate: number;
  notes: string;
}

export interface GymEntry {
  logId: string;
  date: string;
  dayOfWeek: string;
  done: boolean;
  exercise: string;
  targetMuscle: string;
  setsReps: string;
  topWeight: number;
  actualWeights: string;
  cues: string;
}

export interface WeekMeta {
  key: string;
  weekNo: number;
  label: string;
  dates: string[];
}

export interface MonthMeta {
  key: string;
  label: string;
  dates: string[];
}

export interface PeriodContext {
  mode: PeriodMode;
  modeLabel: string;
  title: string;
  dates: string[];
}

export interface DayEnergy {
  date: string;
  calIn: number;
  calOut: number;
  calDeficit: number;
  activeBurn: number;
  tef: number;
  bmr: number;
  protein: number;
  carbs: number;
  fat: number;
  sugar: number;
  fiber: number;
  sodium: number;
  mealsCount: number;
  workoutsCount: number;
  workoutTitle: string;
  micros: Record<string, number>;
}

export interface PeriodAggregate {
  dailyRows: DayEnergy[];
  daysCount: number;
  calIn: number;
  calOut: number;
  calDeficit: number;
  activeBurn: number;
  tef: number;
  protein: number;
  carbs: number;
  fat: number;
  sugar: number;
  fiber: number;
  sodium: number;
  mealsCount: number;
  workoutsCount: number;
  proteinGoalDays: number;
  avgCalIn: number;
  avgCalOut: number;
  avgDeficit: number;
  avgProtein: number;
  avgCarbs: number;
  avgFat: number;
  avgSugar: number;
  avgFiber: number;
  avgSodium: number;
  estFatKg: number;
  micros: Record<string, number>;
}

export interface ModalityStat {
  type: string;
  emoji: string;
  count: number;
  durationMin: number;
  calories: number;
}

export interface MonthlyReelData {
  monthCode: string;
  monthTitleTh: string;
  totalWorkoutDurationMin: number;
  totalIntakeKcal: number;
  totalBurnKcal: number;
  netBalanceKcal: number;
  runDistanceKm: number;
  runElevationGainM: number;
  runDurationMin: number;
  runSessionsCount: number;
  modalityStats: ModalityStat[];
}

export interface MicronutrientGroup {
  name: string;
  color: string;
  border: string;
  items: [string, number][];
}

export interface AllTelemetryState {
  dashboardData: RawSheetRow[];
  nutritionData: MealEntry[];
  nutritionHeaders: string[];
  workoutData: WorkoutEntry[];
  bodycompData: BodyCompEntry[];
  sleepData: SleepEntry[];
  gymData: GymEntry[];
}
