export type PeriodMode = 'day' | 'week' | 'month';
export type WorkspaceView = 'overview' | 'nutrition' | 'workout' | 'bodycomp' | 'sleep' | 'gym' | 'medical';
export type MedicalSubTab = 'visits' | 'medications' | 'vaccines' | 'labs' | 'ice';
export type NutritionScope = 'period' | 'all';
export type WorkoutFilter = 'all' | 'run' | 'strength' | 'mobility' | 'other';
export type BodyDeviceFilter = 'all' | 'visbody' | 'huawei' | 'evolt';
export type GymMuscleFilter = 'all' | 'lower' | 'push' | 'pull' | 'core';
export type ToastType = 'info' | 'success' | 'error';

export type SourceApp = 'health_hub';
export type TaxDeductionCategory =
  | 'health_insurance'
  | 'life_insurance'
  | 'parent_health_insurance'
  | 'other';
export type InsuranceClaimStatus = 'none' | 'pending' | 'approved' | 'rejected';
export type LabResultStatus = 'normal' | 'borderline' | 'abnormal';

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

export interface MedicalVisitEntry {
  visitId: string;
  date: string;
  hospital: string;
  doctor: string;
  symptoms: string;
  diagnosis: string;
  totalCost: number;
  insuranceClaimStatus: InsuranceClaimStatus;
  claimAmount: number;
  netOutOfPocket: number;
  claimReceivedDate: string;
  externalRefId: string;
  claimRefId: string;
  attachmentDriveUrl: string;
  followUpDate?: string;
  notes: string;
}

export interface MedicationEntry {
  medId: string;
  name: string;
  dosage: string;
  schedule: string;
  startDate: string;
  endDate: string;
  isOngoing: boolean;
  linkedVisitId: string;
  cost: number;
  notes: string;
}

export interface VaccineEntry {
  vaccineId: string;
  name: string;
  doseNumber: number;
  dateAdministered: string;
  hospital: string;
  nextBoosterDate: string;
  lotNumber: string;
  cost: number;
  externalRefId: string;
}

export interface LabResultEntry {
  labId: string;
  date: string;
  facility: string;
  metricName: string;
  value: number;
  unit: string;
  refMin: number;
  refMax: number;
  status: LabResultStatus;
}

export interface IceProfile {
  bloodType: string;
  drugAllergies: string;
  foodAllergies: string;
  chronicConditions: string;
  emergencyContactName: string;
  emergencyContactPhone: string;
  insurancePolicyNo: string;
  insuranceHotline: string;
  socialSecurityHospital: string;
}

export interface HubLedgerEvent {
  externalRefId: string;
  sourceApp: SourceApp;
  sourceYear: number;
  type: 'income' | 'expense';
  subCategory: string;
  amount: number;
  date: string;
  title: string;
  note: string;
  suggestedWalletId?: string;
  taxDeductible: boolean;
  taxCategory: TaxDeductionCategory;
  linkedEntityId: string;
  status: 'pending_review';
  updatedAt: string;
}

export interface UpcomingObligation {
  obligationId: string;
  sourceApp: SourceApp;
  title: string;
  dueDate: string;
  estimatedAmount: number;
  confidence: 'exact' | 'historical_avg' | 'baseline';
  remainingDays: number;
  categoryHint: string;
  updatedAt: string;
}

export interface HealthHubProfileGoals {
  bmrKcal: number;
  neatKcal: number;
  proteinTargetG: number;
  targetWeightKg: number;
  targetBodyFatPct: number;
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
  medicalVisits?: MedicalVisitEntry[];
  medications?: MedicationEntry[];
  vaccines?: VaccineEntry[];
  labResults?: LabResultEntry[];
  iceProfile?: IceProfile;
  profileGoals?: HealthHubProfileGoals;
  activeYear?: number;
}

// ---------- Activity file ingestion (Workout Curve Engine, hh.curve.v1) ----------
export type ActivityFileFormat = 'fit' | 'tcx' | 'gpx' | 'strava';
export type ActivitySource = 'drive' | 'local' | 'strava';
export type ActivitySport = 'running' | 'trail_running' | 'walking' | 'hiking' | 'cycling' | 'treadmill' | 'other';

/** One normalized ~1 Hz sample. A null field means missing or invalid. Values are never fabricated. */
export interface TelemetrySample {
  timestamp: number;
  elapsedSec: number;
  movingSec: number;
  segment: number;
  hr: number | null;
  speedMps: number | null;
  paceMinKm: number | null;
  cadenceSpm: number | null;
  altitudeM: number | null;
  distanceM: number | null;
  lat?: number | null;
  lon?: number | null;
}

export interface ActivitySessionMeta {
  id: string;
  source: ActivitySource;
  format: ActivityFileFormat;
  fileName: string;
  driveFileId?: string;
  driveModifiedTime?: string;
  sport: ActivitySport;
  startTimeIso: string;
  totalElapsedSec: number;
  totalMovingSec: number;
  totalDistanceM: number | null;
  deviceHint?: string;
  isIndoor: boolean;
}

export interface ChannelCoverage {
  hrPct: number;
  speedPct: number;
  cadencePct: number;
  altitudePct: number;
  distancePct: number;
}

export type ParseWarningCode =
  | 'CRC_MISMATCH'
  | 'TRUNCATED'
  | 'CHAINED_FIT_IGNORED'
  | 'TIMESTAMP_REORDERED'
  | 'DUPLICATE_TIMESTAMPS'
  | 'CADENCE_DOUBLED'
  | 'SPEED_DERIVED_FROM_DISTANCE'
  | 'DISTANCE_DERIVED_FROM_SPEED'
  | 'DISTANCE_DERIVED_FROM_GPS'
  | 'OUT_OF_RANGE_VALUES_DROPPED';

export type ParseErrorCode =
  | 'EMPTY_FILE'
  | 'TOO_LARGE'
  | 'UNSUPPORTED_FORMAT'
  | 'CORRUPT_HEADER'
  | 'XML_INVALID'
  | 'NO_RECORDS'
  | 'GZIP_FAILED';

export interface NormalizedSession {
  meta: ActivitySessionMeta;
  samples: TelemetrySample[];
  coverage: ChannelCoverage;
  warnings: ParseWarningCode[];
}

export type ActivityParseResult =
  | { ok: true; session: NormalizedSession }
  | { ok: false; error: ParseErrorCode; messageTh: string };

export type MetricStatus =
  | 'ok'
  | 'too_short'
  | 'insufficient_hr'
  | 'insufficient_speed'
  | 'insufficient_cadence'
  | 'no_altitude'
  | 'no_distance'
  | 'insufficient_post_peak'
  | 'zero_baseline';

export interface CurveSplit {
  i: number;
  kind: 'km' | 'quarter';
  partial: boolean;
  distM: number | null;
  durSec: number;
  pace: number | null;
  hr: number | null;
  cad: number | null;
  gainM: number;
  lossM: number;
  gradePct: number | null;
}

export interface TerrainBucket {
  sec: number;
  pctTime: number;
  distM: number | null;
  pace: number | null;
  hr: number | null;
  cad: number | null;
  gradePct: number | null;
}

export interface CurveSummary {
  schema: 'hh.curve.v1';
  session: {
    sport: ActivitySport;
    indoor: boolean;
    startIso: string;
    movingSec: number;
    elapsedSec: number;
    distM: number | null;
    avgPace: number | null;
    avgHr: number | null;
    maxHr: number | null;
    avgCad: number | null;
    gainM: number | null;
    lossM: number | null;
    coverage: ChannelCoverage;
  };
  splits: CurveSplit[];
  cardiacDrift: { pct: number | null; status: MetricStatus; ef1: number | null; ef2: number | null; terrainConfounded: boolean };
  terrain: { status: MetricStatus; up: TerrainBucket | null; flat: TerrainBucket | null; down: TerrainBucket | null };
  cadenceDecay: {
    pct: number | null;
    status: MetricStatus;
    first20: number | null;
    last20: number | null;
    overstride: {
      status: MetricStatus;
      flag: boolean;
      downCad: number | null;
      flatCad: number | null;
      downStrideM: number | null;
      flatStrideM: number | null;
    };
  };
  hrRecovery60s: {
    dropBpm: number | null;
    status: MetricStatus;
    peakHr: number | null;
    peakAtSec: number | null;
    hrAt60: number | null;
    postPeakSec: number;
  };
  flags: string[];
}

export interface ChartPoint {
  t: number;
  dKm: number | null;
  hr: number | null;
  pace: number | null;
  cad: number | null;
  alt: number | null;
  grade: number | null;
}

export interface CurveCritique {
  source: 'gemini' | 'offline';
  model?: string;
  headlineTh: string;
  pacingTh: string;
  terrainTh: string;
  fatigueTh: string;
  recommendationsTh: string[];
  createdAtIso: string;
}

export interface DriveActivityFile {
  id: string;
  name: string;
  mimeType: string;
  sizeBytes: number | null;
  modifiedTime: string;
  format: ActivityFileFormat;
  gzipped: boolean;
}
