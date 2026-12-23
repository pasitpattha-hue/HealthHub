import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { AnimatePresence, MotionConfig, motion } from 'motion/react';
import {
  BedDouble,
  Cloud,
  Download,
  Dumbbell,
  Footprints,
  HeartPulse,
  LayoutDashboard,
  Moon,
  Plus,
  RefreshCw,
  ScanLine,
  Settings,
  Stethoscope,
  Sun,
  Utensils,
  X,
} from 'lucide-react';
import { ToastContainer } from './components/ToastContainer';
import { AnimatedNumber, BENTO_SPRING } from './components/motion/MotionPrimitives';
import { AddMealModal } from './components/modals/AddMealModal';
import { SettingsModal } from './components/modals/SettingsModal';
import { BodycompView } from './components/views/BodycompView';
import { GymView } from './components/views/GymView';
import { MedicalView } from './components/views/MedicalView';
import { NutritionView } from './components/views/NutritionView';
import { OverviewView } from './components/views/OverviewView';
import { SleepView } from './components/views/SleepView';
import { WorkoutView } from './components/views/WorkoutView';
import type {
  AllTelemetryState,
  BodyDeviceFilter,
  GymMuscleFilter,
  IceProfile,
  LabResultEntry,
  MealEntry,
  MedicalSubTab,
  MedicalVisitEntry,
  MedicationEntry,
  MonthMeta,
  NutritionScope,
  PeriodMode,
  ToastItem,
  ToastType,
  VaccineEntry,
  WeekMeta,
  WorkoutFilter,
  WorkspaceView,
} from './types/health';
import {
  DEFAULT_ACTIVE_YEAR,
  DEFAULT_GAS_URL,
  DEFAULT_ICE_PROFILE,
  DEFAULT_SPREADSHEET_ID,
  SHEET_NAMES,
  STORAGE_KEYS,
  SUPPORTED_YEARS,
} from './utils/constants';
import {
  fetchSheetData,
  type ParsedGvizTable,
  parseBodycompData,
  parseGymData,
  parseIceProfileData,
  parseLabResultsData,
  parseMedicalVisitsData,
  parseMedicationsData,
  parseNutritionData,
  parseSleepData,
  parseVaccinesData,
  parseWorkoutData,
} from './utils/parsers';
import { extractAvailablePeriods, getActivePeriodContext } from './utils/telemetry';
import { isPlaceholderGasUrl } from './utils/format';
import { createDemoTelemetryState } from './utils/demoSeed';
import { executeYearlyRollover } from './utils/yearlyRollover';
import {
  clearStoredGoogleAuth,
  ensureFreshGoogleAccessToken,
  getDesktopGoogleAuthStatus,
  getStoredGoogleAuthState,
  getStoredGoogleClientId,
  saveDesktopGoogleClientSecret,
  setStoredGoogleClientId,
  signInWithGoogleDrive,
  signOutGoogleDrive,
  type DesktopGoogleAuthStatus,
  type GoogleDriveAuthState,
} from './services/googleDriveAuth';
import { PersonalOsSwitcher } from './components/PersonalOsSwitcher';
import {
  appendMealViaSheetsApi,
  buildMealDeleteKey,
  buildMedicalDeleteKey,
  consumePendingSheetDelete,
  deleteMealViaSheetsApi,
  deleteMedicalRecordViaSheetsApi,
  enqueuePendingSheetDelete,
  filterPendingDeletedById,
  filterPendingDeletedMeals,
  flushPendingSheetDeletesViaSheetsApi,
  GoogleAuthExpiredError,
  normalizeDateForMatch,
  syncHealthHubViaDirectDrive,
} from './services/googleSheetsDirectSync';
import {
  canSelfUpdateDesktop,
  checkLatestGithubRelease,
  HEALTHHUB_DESKTOP_VERSION,
  type DesktopOtaProgress,
  type DesktopOtaReleaseInfo,
} from './services/otaService';

interface StoredMedicalState {
  medicalVisits: MedicalVisitEntry[];
  medications: MedicationEntry[];
  vaccines: VaccineEntry[];
  labResults: LabResultEntry[];
  iceProfile: IceProfile;
}

function sanitizeStoredIceProfile(ice?: IceProfile): IceProfile {
  if (!ice) return DEFAULT_ICE_PROFILE;
  const polluted =
    /\d{1,2}\/\d{1,2}\/20\d{2}/.test(ice.drugAllergies || '') ||
    /^\d+(\.\d+)?$/.test((ice.foodAllergies || '').trim()) ||
    (ice.emergencyContactName || '').includes('น้ำตาล') ||
    (ice.emergencyContactName || '').includes('Na ');
  return polluted ? DEFAULT_ICE_PROFILE : ice;
}

function loadStoredMedicalState(): StoredMedicalState {
  try {
    const raw = localStorage.getItem(STORAGE_KEYS.medicalLocalState);
    if (raw) {
      const parsed = JSON.parse(raw) as Partial<StoredMedicalState>;
      return {
        medicalVisits: Array.isArray(parsed.medicalVisits) ? parsed.medicalVisits : [],
        medications: Array.isArray(parsed.medications) ? parsed.medications : [],
        vaccines: Array.isArray(parsed.vaccines) ? parsed.vaccines : [],
        labResults: Array.isArray(parsed.labResults) ? parsed.labResults : [],
        iceProfile: sanitizeStoredIceProfile(parsed.iceProfile),
      };
    }
  } catch {
    // ignore corrupted local storage
  }
  return {
    medicalVisits: [],
    medications: [],
    vaccines: [],
    labResults: [],
    iceProfile: DEFAULT_ICE_PROFILE,
  };
}

const initialMedical = loadStoredMedicalState();

const EMPTY_TELEMETRY: AllTelemetryState = {
  dashboardData: [],
  nutritionData: [],
  nutritionHeaders: [],
  workoutData: [],
  bodycompData: [],
  sleepData: [],
  gymData: [],
  medicalVisits: initialMedical.medicalVisits,
  medications: initialMedical.medications,
  vaccines: initialMedical.vaccines,
  labResults: initialMedical.labResults,
  iceProfile: initialMedical.iceProfile,
  activeYear: DEFAULT_ACTIVE_YEAR,
};

export function App() {
  const [spreadsheetId, setSpreadsheetId] = useState<string>(
    () => localStorage.getItem(STORAGE_KEYS.sheetId) || DEFAULT_SPREADSHEET_ID
  );
  const [gasUrl, setGasUrl] = useState<string>(
    () => localStorage.getItem(STORAGE_KEYS.gasUrl) || DEFAULT_GAS_URL
  );
  const [lastSyncLabel, setLastSyncLabel] = useState<string>('กำลังเชื่อมต่อฐานข้อมูล...');
  const [isSyncing, setIsSyncing] = useState<boolean>(false);
  const [googleAuth, setGoogleAuth] = useState<GoogleDriveAuthState>(() => getStoredGoogleAuthState());
  const [desktopAuthStatus, setDesktopAuthStatus] = useState<DesktopGoogleAuthStatus>({
    hasRefreshToken: false,
    hasClientSecret: false,
  });
  const [isGoogleAuthBusy, setIsGoogleAuthBusy] = useState<boolean>(false);

  useEffect(() => {
    void getDesktopGoogleAuthStatus().then(setDesktopAuthStatus);
  }, []);
  const [theme, setTheme] = useState<'light' | 'dark'>(() => {
    return localStorage.getItem('money-expense-theme') === 'dark' ? 'dark' : 'light';
  });

  useEffect(() => {
    const root = document.documentElement;
    if (theme === 'dark') root.classList.add('dark');
    else root.classList.remove('dark');
    localStorage.setItem('money-expense-theme', theme);
  }, [theme]);

  const [activeYear, setActiveYear] = useState<number>(() => {
    const saved = Number(localStorage.getItem(STORAGE_KEYS.activeYear));
    return Number.isFinite(saved) && saved >= 2026 ? saved : DEFAULT_ACTIVE_YEAR;
  });
  const [activeView, setActiveView] = useState<WorkspaceView>('overview');
  const [medicalInitialTab, setMedicalInitialTab] = useState<MedicalSubTab>('visits');
  const [medicalTabNonce, setMedicalTabNonce] = useState<number>(0);
  const [periodMode, setPeriodMode] = useState<PeriodMode>('day');
  const [nutritionScope, setNutritionScope] = useState<NutritionScope>('period');
  const [workoutFilter, setWorkoutFilter] = useState<WorkoutFilter>('all');
  const [bodyDeviceFilter, setBodyDeviceFilter] = useState<BodyDeviceFilter>('all');
  const [gymMuscleFilter, setGymMuscleFilter] = useState<GymMuscleFilter>('all');

  const [telemetry, setTelemetry] = useState<AllTelemetryState>(EMPTY_TELEMETRY);
  const [dates, setDates] = useState<string[]>([]);
  const [weeks, setWeeks] = useState<WeekMeta[]>([]);
  const [months, setMonths] = useState<MonthMeta[]>([]);
  const [selectedDate, setSelectedDate] = useState<string>('');
  const [selectedWeek, setSelectedWeek] = useState<string>('');
  const [selectedMonth, setSelectedMonth] = useState<string>('');

  const [isSettingsOpen, setIsSettingsOpen] = useState(false);
  const [isAddMealOpen, setIsAddMealOpen] = useState(false);
  const [otaInfo, setOtaInfo] = useState<DesktopOtaReleaseInfo | null>(null);
  const [otaDismissed, setOtaDismissed] = useState(false);
  const [otaProgress, setOtaProgress] = useState<DesktopOtaProgress | null>(null);
  const [isInstallingOta, setIsInstallingOta] = useState(false);
  const [otaInstallError, setOtaInstallError] = useState<string | null>(null);

  useEffect(() => {
    const unsubscribe = window.HealthHubDesktop?.onOtaProgress?.((progress) => {
      setOtaProgress(progress);
      if (progress.stage === 'error') {
        setIsInstallingOta(false);
        setOtaInstallError(progress.message);
      }
    });
    return () => {
      unsubscribe?.();
    };
  }, []);

  useEffect(() => {
    if (import.meta.env.MODE === 'test') return;
    let cancelled = false;
    const timer = window.setTimeout(() => {
      checkLatestGithubRelease(HEALTHHUB_DESKTOP_VERSION)
        .then((info) => {
          if (!cancelled && info.isUpdateAvailable) {
            setOtaInfo(info);
          }
        })
        .catch(() => {
          // Silent background check failure
        });
    }, 1500);
    return () => {
      cancelled = true;
      window.clearTimeout(timer);
    };
  }, []);

  const [toasts, setToasts] = useState<ToastItem[]>([]);
  const toastCounterRef = useRef(0);

  const showToast = useCallback((message: string, type: ToastType = 'info') => {
    const id = ++toastCounterRef.current;
    setToasts((prev) => [...prev, { id, message, type }]);
    window.setTimeout(() => {
      setToasts((prev) => prev.filter((t) => t.id !== id));
    }, 3800);
  }, []);

  const handleInstallDesktopUpdate = useCallback(
    async (info: DesktopOtaReleaseInfo) => {
      if (!info.pcZipDownloadUrl) {
        setOtaInstallError('ไม่พบไฟล์อัปเดต Windows Portable (.zip) ใน Release นี้');
        return;
      }
      const installer = window.HealthHubDesktop?.installDesktopUpdate;
      if (!installer) {
        window.open(info.pcZipDownloadUrl, '_blank', 'noopener,noreferrer');
        return;
      }
      setIsInstallingOta(true);
      setOtaInstallError(null);
      setOtaProgress({
        stage: 'downloading',
        percent: 0,
        message: `กำลังเตรียมดาวน์โหลด ${info.tagName}...`,
      });
      try {
        await installer({
          downloadUrl: info.pcZipDownloadUrl,
          version: info.versionName,
          fileName: info.pcZipFileName,
        });
        showToast(`กำลังติดตั้ง ${info.tagName} และรีสตาร์ทโปรแกรม...`, 'success');
      } catch (err) {
        const msg = err instanceof Error ? err.message : 'อัปเดตอัตโนมัติไม่สำเร็จ';
        setIsInstallingOta(false);
        setOtaInstallError(msg);
        showToast(msg, 'error');
      }
    },
    [showToast]
  );

  const applyTelemetryState = useCallback((nextTelemetry: AllTelemetryState) => {
    const periods = extractAvailablePeriods(nextTelemetry);
    setTelemetry(nextTelemetry);
    setDates(periods.dates);
    setWeeks(periods.weeks);
    setMonths(periods.months);

    setSelectedDate((prev) =>
      periods.dates.length > 0 && !periods.dates.includes(prev) ? periods.dates[0] : prev
    );
    setSelectedWeek((prev) =>
      periods.weeks.length > 0 && !periods.weeks.some((w) => w.key === prev)
        ? periods.weeks[0].key
        : prev
    );
    setSelectedMonth((prev) =>
      periods.months.length > 0 && !periods.months.some((m) => m.key === prev)
        ? periods.months[0].key
        : prev
    );
  }, []);

  const syncData = useCallback(
    async (
      targetSheetId: string = spreadsheetId,
      opts?: {
        accessToken?: string;
        preferDriveRestore?: boolean;
        targetGasUrl?: string;
        targetYear?: number;
      }
    ) => {
      setIsSyncing(true);
      try {
        const token = opts?.accessToken ?? (await ensureFreshGoogleAccessToken());
        if (!opts?.accessToken && token) {
          setGoogleAuth(getStoredGoogleAuthState());
        }
        const resolvedYear = opts?.targetYear ?? activeYear;
        const resolvedGas = opts?.targetGasUrl ?? gasUrl;

        const applyTables = (
          tables: {
            dashRes: ParsedGvizTable;
            nutRes: ParsedGvizTable;
            wkRes: ParsedGvizTable;
            bodyRes: ParsedGvizTable;
            sleepRes: ParsedGvizTable;
            gymRes: ParsedGvizTable;
            weeklyPlanRes?: ParsedGvizTable;
            visitRes: ParsedGvizTable;
            medRes: ParsedGvizTable;
            vaxRes: ParsedGvizTable;
            labRes: ParsedGvizTable;
            iceRes: ParsedGvizTable;
          },
          yearForState: number,
          viaLabel: string
        ) => {
          const parsedVisits = parseMedicalVisitsData(tables.visitRes.rows, tables.visitRes.cols);
          const parsedMeds = parseMedicationsData(tables.medRes.rows, tables.medRes.cols);
          const parsedVax = parseVaccinesData(tables.vaxRes.rows, tables.vaxRes.cols);
          const parsedLabs = parseLabResultsData(tables.labRes.rows, tables.labRes.cols);
          const parsedIce = parseIceProfileData(tables.iceRes.rows, tables.iceRes.cols);
          const storedMed = loadStoredMedicalState();

          const nextNutrition = filterPendingDeletedMeals(
            parseNutritionData(tables.nutRes.rows, tables.nutRes.cols)
          );
          const nextVisits = filterPendingDeletedById(
            parsedVisits.length > 0 ? parsedVisits : storedMed.medicalVisits,
            SHEET_NAMES.medicalVisits,
            (v) => v.visitId
          );
          const nextMeds = filterPendingDeletedById(
            parsedMeds.length > 0 ? parsedMeds : storedMed.medications,
            SHEET_NAMES.medications,
            (m) => m.medId
          );
          const nextVax = filterPendingDeletedById(
            parsedVax.length > 0 ? parsedVax : storedMed.vaccines.filter((v) => !v.vaccineId.includes('DEMO')),
            SHEET_NAMES.vaccines,
            (vx) => vx.vaccineId
          );
          const nextLabs = filterPendingDeletedById(
            parsedLabs.length > 0 ? parsedLabs : storedMed.labResults,
            SHEET_NAMES.labResults,
            (l) => l.labId
          );

          const nextTelemetry: AllTelemetryState = {
            dashboardData: tables.dashRes.rows,
            nutritionHeaders: tables.nutRes.cols,
            nutritionData: nextNutrition,
            workoutData: parseWorkoutData(tables.wkRes.rows),
            bodycompData: parseBodycompData(tables.bodyRes.rows),
            sleepData: parseSleepData(tables.sleepRes.rows),
            gymData: parseGymData(
              tables.gymRes.rows,
              tables.weeklyPlanRes?.rows ?? [],
              tables.weeklyPlanRes?.cols ?? []
            ),
            medicalVisits: nextVisits,
            medications: nextMeds,
            vaccines: nextVax,
            labResults: nextLabs,
            iceProfile: parsedIce || sanitizeStoredIceProfile(storedMed.iceProfile),
            activeYear: yearForState,
          };

          applyTelemetryState(nextTelemetry);

          const now = new Date();
          const timeStr = `${now.toLocaleDateString('th-TH')} ${now.toLocaleTimeString('th-TH', {
            hour: '2-digit',
            minute: '2-digit',
          })}`;
          setLastSyncLabel(`ซิงค์ล่าสุด (${viaLabel}): ${timeStr}`);
          localStorage.setItem(STORAGE_KEYS.lastSync, timeStr);
          showToast(
            `ซิงค์ข้อมูลครบ via ${viaLabel} แล้ว (${nextTelemetry.nutritionData.length} มื้อ, ${nextTelemetry.workoutData.length} กิจกรรม, ${nextTelemetry.gymData.length} เซ็ตเวท)`,
            'success'
          );
        };

        let shouldFallbackToGviz = !token;
        let fallbackSheetId = targetSheetId;

        if (token) {
          try {
            if (targetSheetId && targetSheetId !== DEFAULT_SPREADSHEET_ID) {
              await flushPendingSheetDeletesViaSheetsApi(token, targetSheetId);
            }
            const driveRes = await syncHealthHubViaDirectDrive({
              accessToken: token,
              spreadsheetId: targetSheetId,
              gasUrl: resolvedGas,
              activeYear: resolvedYear,
              preferDriveRestore: opts?.preferDriveRestore,
            });
            if (driveRes.spreadsheetId && driveRes.spreadsheetId !== targetSheetId) {
              setSpreadsheetId(driveRes.spreadsheetId);
              localStorage.setItem(STORAGE_KEYS.sheetId, driveRes.spreadsheetId);
            }
            if (driveRes.discoveredGasUrl && !isPlaceholderGasUrl(driveRes.discoveredGasUrl)) {
              setGasUrl(driveRes.discoveredGasUrl);
              localStorage.setItem(STORAGE_KEYS.gasUrl, driveRes.discoveredGasUrl);
            }
            const nextYear = driveRes.restoredActiveYear ?? resolvedYear;
            if (nextYear !== activeYear) {
              setActiveYear(nextYear);
              localStorage.setItem(STORAGE_KEYS.activeYear, String(nextYear));
            }
            const emptyTable: ParsedGvizTable = { cols: [], rows: [] };
            applyTables(
              {
                dashRes: driveRes.tablesByTab[SHEET_NAMES.dashboard] ?? emptyTable,
                nutRes: driveRes.tablesByTab[SHEET_NAMES.nutrition] ?? emptyTable,
                wkRes: driveRes.tablesByTab[SHEET_NAMES.workout] ?? emptyTable,
                bodyRes: driveRes.tablesByTab[SHEET_NAMES.bodycomp] ?? emptyTable,
                sleepRes: driveRes.tablesByTab[SHEET_NAMES.sleep] ?? emptyTable,
                gymRes: driveRes.tablesByTab[SHEET_NAMES.gym] ?? emptyTable,
                weeklyPlanRes: driveRes.tablesByTab[SHEET_NAMES.weeklyPlan] ?? emptyTable,
                visitRes: driveRes.tablesByTab[SHEET_NAMES.medicalVisits] ?? emptyTable,
                medRes: driveRes.tablesByTab[SHEET_NAMES.medications] ?? emptyTable,
                vaxRes: driveRes.tablesByTab[SHEET_NAMES.vaccines] ?? emptyTable,
                labRes: driveRes.tablesByTab[SHEET_NAMES.labResults] ?? emptyTable,
                iceRes: driveRes.tablesByTab[SHEET_NAMES.iceProfile] ?? emptyTable,
              },
              nextYear,
              'Google Drive'
            );
            return;
          } catch (driveErr) {
            if (driveErr instanceof GoogleAuthExpiredError) {
              clearStoredGoogleAuth();
              setGoogleAuth(getStoredGoogleAuthState());
              if (fallbackSheetId && fallbackSheetId !== DEFAULT_SPREADSHEET_ID) {
                shouldFallbackToGviz = true;
              } else {
                throw driveErr;
              }
            } else {
              throw driveErr;
            }
          }
        }

        if (shouldFallbackToGviz) {
          const hasConfiguredSheet = Boolean(
            fallbackSheetId &&
              fallbackSheetId.trim() !== '' &&
              fallbackSheetId.trim() !== DEFAULT_SPREADSHEET_ID
          );
          if (!hasConfiguredSheet && isPlaceholderGasUrl(resolvedGas)) {
            applyTelemetryState(createDemoTelemetryState(resolvedYear));
            setLastSyncLabel('โหมดตัวอย่าง (Demo Data) — เชื่อม Gmail ในตั้งค่าเพื่อซิงค์จริง');
            return;
          }
          const [
            dashRes,
            nutRes,
            wkRes,
            bodyRes,
            sleepRes,
            gymRes,
            weeklyPlanRes,
            visitRes,
            medRes,
            vaxRes,
            labRes,
            iceRes,
          ] = await Promise.all([
            fetchSheetData(fallbackSheetId, SHEET_NAMES.dashboard),
            fetchSheetData(fallbackSheetId, SHEET_NAMES.nutrition),
            fetchSheetData(fallbackSheetId, SHEET_NAMES.workout),
            fetchSheetData(fallbackSheetId, SHEET_NAMES.bodycomp),
            fetchSheetData(fallbackSheetId, SHEET_NAMES.sleep),
            fetchSheetData(fallbackSheetId, SHEET_NAMES.gym),
            fetchSheetData(fallbackSheetId, SHEET_NAMES.weeklyPlan),
            fetchSheetData(fallbackSheetId, SHEET_NAMES.medicalVisits),
            fetchSheetData(fallbackSheetId, SHEET_NAMES.medications),
            fetchSheetData(fallbackSheetId, SHEET_NAMES.vaccines),
            fetchSheetData(fallbackSheetId, SHEET_NAMES.labResults),
            fetchSheetData(fallbackSheetId, SHEET_NAMES.iceProfile),
          ]);

          applyTables(
            {
              dashRes,
              nutRes,
              wkRes,
              bodyRes,
              sleepRes,
              gymRes,
              weeklyPlanRes,
              visitRes,
              medRes,
              vaxRes,
              labRes,
              iceRes,
            },
            resolvedYear,
            'Google Sheets'
          );
        }
      } catch (err) {
        const msg = err instanceof Error ? err.message : String(err);
        showToast(`เกิดข้อผิดพลาดในการดึงข้อมูลจาก Google Sheets: ${msg}`, 'error');
      } finally {
        setIsSyncing(false);
      }
    },
    [spreadsheetId, gasUrl, activeYear, showToast, applyTelemetryState]
  );

  const handleGoogleSignIn = useCallback(
    async (clientIdInput?: string) => {
      setIsGoogleAuthBusy(true);
      try {
        const nextAuth = await signInWithGoogleDrive(clientIdInput);
        setGoogleAuth(nextAuth);
        void getDesktopGoogleAuthStatus().then(setDesktopAuthStatus);
        if (nextAuth.accessToken) {
          await syncData(spreadsheetId, {
            accessToken: nextAuth.accessToken,
            preferDriveRestore: true,
          });
        }
      } catch (err) {
        const msg = err instanceof Error ? err.message : String(err);
        showToast(msg, 'error');
      } finally {
        setIsGoogleAuthBusy(false);
      }
    },
    [syncData, spreadsheetId, showToast]
  );

  const handleGoogleSyncNow = useCallback(async () => {
    const token = await ensureFreshGoogleAccessToken();
    setGoogleAuth(getStoredGoogleAuthState());
    if (!token) {
      await handleGoogleSignIn();
      return;
    }
    await syncData(spreadsheetId, { accessToken: token, preferDriveRestore: false });
  }, [handleGoogleSignIn, syncData, spreadsheetId]);

  const handleQuickDriveSync = useCallback(async () => {
    const token = await ensureFreshGoogleAccessToken();
    setGoogleAuth(getStoredGoogleAuthState());
    const hasConfiguredSheet = Boolean(
      spreadsheetId && spreadsheetId.trim() !== '' && spreadsheetId.trim() !== DEFAULT_SPREADSHEET_ID
    );
    if (!token && !hasConfiguredSheet) {
      await handleGoogleSignIn();
      return;
    }
    await syncData(spreadsheetId, token ? { accessToken: token, preferDriveRestore: false } : undefined);
  }, [handleGoogleSignIn, syncData, spreadsheetId]);

  const handleSaveGoogleClientSecret = useCallback(
    async (secret: string) => {
      const next = await saveDesktopGoogleClientSecret(secret);
      setDesktopAuthStatus(next);
      showToast(
        secret.trim()
          ? 'บันทึก Google Client Secret แบบเข้ารหัสแล้ว — เข้าสู่ระบบ Gmail เพื่อรับ Refresh Token อัตโนมัติ'
          : 'ล้าง Google Client Secret เรียบร้อยแล้ว',
        'info'
      );
    },
    [showToast]
  );

  const handleOpenIceCard = useCallback(() => {
    setMedicalInitialTab('ice');
    setMedicalTabNonce((n) => n + 1);
    setActiveView('medical');
  }, []);

  const handleGoogleSignOut = useCallback(async () => {
    setIsGoogleAuthBusy(true);
    try {
      const nextAuth = await signOutGoogleDrive();
      setGoogleAuth(nextAuth);
      void getDesktopGoogleAuthStatus().then(setDesktopAuthStatus);
      showToast('ออกจากระบบบัญชี Gmail แล้ว (ยังใช้ GViz / GAS เดิมได้)', 'info');
    } finally {
      setIsGoogleAuthBusy(false);
    }
  }, [showToast]);

  const persistMedicalSlice = useCallback((next: AllTelemetryState) => {
    try {
      const slice: StoredMedicalState = {
        medicalVisits: next.medicalVisits || [],
        medications: next.medications || [],
        vaccines: next.vaccines || [],
        labResults: next.labResults || [],
        iceProfile: next.iceProfile || DEFAULT_ICE_PROFILE,
      };
      localStorage.setItem(STORAGE_KEYS.medicalLocalState, JSON.stringify(slice));
    } catch {
      // ignore storage quota errors
    }
  }, []);

  const updateMedicalTelemetry = useCallback(
    (updater: (prev: AllTelemetryState) => AllTelemetryState, toastMsg?: string) => {
      setTelemetry((prev) => {
        const next = updater(prev);
        persistMedicalSlice(next);
        return next;
      });
      if (toastMsg) showToast(toastMsg, 'success');
    },
    [persistMedicalSlice, showToast]
  );

  const handleChangeYear = useCallback(
    (year: number) => {
      setActiveYear(year);
      localStorage.setItem(STORAGE_KEYS.activeYear, String(year));
      setTelemetry((prev) => ({ ...prev, activeYear: year }));
      showToast(`เปลี่ยนปีฐานข้อมูลเป็น ${year}_HealthHub`, 'info');
    },
    [showToast]
  );

  const handleYearlyRollover = useCallback(
    (targetYear: number) => {
      const { nextState, summary } = executeYearlyRollover({ ...telemetry, activeYear }, targetYear);
      setActiveYear(targetYear);
      localStorage.setItem(STORAGE_KEYS.activeYear, String(targetYear));
      persistMedicalSlice(nextState);
      applyTelemetryState(nextState);
      setIsSettingsOpen(false);
      showToast(
        `Rollover สู่ ${summary.workbookName} สำเร็จ (ยาต่อเนื่อง ${summary.carriedOverOngoingMedsCount}, วัคซีน ${summary.carriedOverVaccinesCount}, Lab Baselines ${summary.carriedOverLabBaselinesCount})`,
        'success'
      );
    },
    [telemetry, activeYear, persistMedicalSlice, applyTelemetryState, showToast]
  );

  const handleImportBackup = useCallback(
    (importedTelemetry: AllTelemetryState, label: string) => {
      applyTelemetryState(importedTelemetry);
      setLastSyncLabel(`นำเข้าจากไฟล์สำรอง: ${label}`);
      showToast(
        `นำเข้า JSON Backup สำเร็จ (${importedTelemetry.nutritionData.length} มื้อ, ${importedTelemetry.workoutData.length} กิจกรรม, ${importedTelemetry.gymData.length} เซ็ตเวท)`,
        'success'
      );
    },
    [applyTelemetryState, showToast]
  );

  useEffect(() => {
    let cancelled = false;
    const bootstrapSync = async () => {
      let targetId = spreadsheetId;
      let targetGas = gasUrl;
      const needsSheetId = !targetId || targetId === DEFAULT_SPREADSHEET_ID;
      const needsGasUrl = isPlaceholderGasUrl(gasUrl);
      const needsClientId = !getStoredGoogleClientId();
      if (needsSheetId || needsGasUrl || needsClientId) {
        try {
          const res = await fetch('/healthhub-local-config.json', { cache: 'no-store' });
          if (res.ok) {
            const cfg = (await res.json()) as {
              spreadsheetId?: string;
              gasUrl?: string;
              googleClientId?: string;
            };
            const localId = typeof cfg.spreadsheetId === 'string' ? cfg.spreadsheetId.trim() : '';
            const localGas = typeof cfg.gasUrl === 'string' ? cfg.gasUrl.trim() : '';
            const localClientId =
              typeof cfg.googleClientId === 'string' ? cfg.googleClientId.trim() : '';
            if (needsSheetId && localId && localId !== DEFAULT_SPREADSHEET_ID) {
              targetId = localId;
              if (!cancelled) {
                setSpreadsheetId(localId);
                localStorage.setItem(STORAGE_KEYS.sheetId, localId);
              }
            }
            if (needsGasUrl && localGas && !isPlaceholderGasUrl(localGas) && !cancelled) {
              targetGas = localGas;
              setGasUrl(localGas);
              localStorage.setItem(STORAGE_KEYS.gasUrl, localGas);
            }
            if (needsClientId && localClientId && !cancelled) {
              setStoredGoogleClientId(localClientId);
              setGoogleAuth(getStoredGoogleAuthState());
            }
          }
        } catch {
          // ignore when not served with local runtime config
        }
      }
      if (!cancelled) {
        void syncData(targetId, { targetGasUrl: targetGas });
      }
    };
    void bootstrapSync();
    return () => {
      cancelled = true;
    };
    // Initial sync on mount only; explicit sheet changes call syncData directly.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        setIsSettingsOpen(false);
        setIsAddMealOpen(false);
      }
    };
    document.addEventListener('keydown', onKeyDown);
    return () => document.removeEventListener('keydown', onKeyDown);
  }, []);

  const periodContext = useMemo(
    () =>
      getActivePeriodContext({
        periodMode,
        selectedDate,
        selectedWeek,
        selectedMonth,
        weeks,
        months,
      }),
    [periodMode, selectedDate, selectedWeek, selectedMonth, weeks, months]
  );

  const selectedPeriodValue =
    periodMode === 'week' ? selectedWeek : periodMode === 'month' ? selectedMonth : selectedDate;

  const handlePeriodValueChange = (val: string) => {
    if (periodMode === 'week') setSelectedWeek(val);
    else if (periodMode === 'month') setSelectedMonth(val);
    else setSelectedDate(val);
  };

  const handleSaveSettings = (newSheetId: string, newGasUrl: string) => {
    setSpreadsheetId(newSheetId);
    setGasUrl(newGasUrl);
    localStorage.setItem(STORAGE_KEYS.sheetId, newSheetId);
    localStorage.setItem(STORAGE_KEYS.gasUrl, newGasUrl);
    setIsSettingsOpen(false);
    void syncData(newSheetId);
  };

  const handleSubmitMeal = async (meal: MealEntry) => {
    if (!meal.menu) {
      showToast('กรุณากรอกชื่อเมนูอาหาร', 'error');
      return;
    }

    consumePendingSheetDelete(SHEET_NAMES.nutrition, buildMealDeleteKey(meal));
    setTelemetry((prev) => ({
      ...prev,
      nutritionData: [meal, ...prev.nutritionData],
    }));
    setIsAddMealOpen(false);

    const token = await ensureFreshGoogleAccessToken();
    setGoogleAuth(getStoredGoogleAuthState());
    if (token && spreadsheetId && spreadsheetId !== DEFAULT_SPREADSHEET_ID) {
      try {
        const directOk = await appendMealViaSheetsApi(token, spreadsheetId, meal);
        if (directOk) {
          showToast('บันทึกมื้ออาหารเข้า Google Sheets (Direct API) เรียบร้อยแล้ว', 'success');
          return;
        }
      } catch (err) {
        if (err instanceof GoogleAuthExpiredError) {
          clearStoredGoogleAuth();
          setGoogleAuth(getStoredGoogleAuthState());
        } else {
          console.warn('Direct Sheets append failed, trying GAS fallback:', err);
        }
      }
    }

    if (!isPlaceholderGasUrl(gasUrl)) {
      try {
        const safeNote = (meal.note || '').trim() || '-';
        const row = [
          meal.date,
          meal.mealType || 'มื้อหลัก',
          meal.menu,
          meal.calories || 0,
          meal.protein || 0,
          meal.carbs || 0,
          meal.fat || 0,
          meal.sugar || 0,
          meal.fiber || 0,
          meal.sodium || 0,
          /^-?\d+(\.\d+)?$/.test(safeNote) && safeNote !== '-' ? `หมายเหตุ: ${safeNote}` : safeNote,
        ];
        const res = await fetch(gasUrl, {
          method: 'POST',
          headers: { 'Content-Type': 'text/plain;charset=utf-8' },
          body: JSON.stringify({
            action: 'nutrition',
            date: meal.date,
            meal: meal.mealType,
            menu: meal.menu,
            calories: meal.calories,
            protein: meal.protein,
            carbs: meal.carbs,
            fat: meal.fat,
            sugar: meal.sugar || 0,
            fiber: meal.fiber || 0,
            sodium: meal.sodium,
            note: row[10],
            nutrition: [row],
          }),
        });
        const text = await res.text();
        let ok = false;
        try {
          const parsed = JSON.parse(text) as { status?: string; ok?: boolean };
          ok = parsed.status === 'ok' || parsed.ok === true;
        } catch {
          ok = false;
        }
        if (ok) {
          showToast('บันทึกมื้ออาหารเข้า Google Sheets เรียบร้อยแล้ว', 'success');
        } else {
          showToast('บันทึกในหน้าจอแล้ว แต่ส่งเข้า Google Sheets ไม่สำเร็จ', 'error');
        }
      } catch (e) {
        console.warn('Could not post to GAS endpoint:', e);
        showToast('บันทึกในหน้าจอแล้ว (ไม่สามารถเชื่อมต่อ GAS Web App ได้)', 'error');
      }
    } else {
      showToast('บันทึกมื้ออาหารในหน้าจอแล้ว (ตั้งค่า GAS Web App URL เพื่อส่งเข้าชีต)', 'info');
    }
  };

  const handleDeleteMeal = useCallback(
    async (meal: MealEntry) => {
      const targetKey = buildMealDeleteKey(meal);
      setTelemetry((prev) => {
        const idx = prev.nutritionData.findIndex(
          (m) => buildMealDeleteKey(m) === targetKey && (m.mealType || '') === (meal.mealType || '')
        );
        const fallbackIdx =
          idx >= 0 ? idx : prev.nutritionData.findIndex((m) => buildMealDeleteKey(m) === targetKey);
        if (fallbackIdx < 0) return prev;
        return {
          ...prev,
          nutritionData: prev.nutritionData.filter((_, i) => i !== fallbackIdx),
        };
      });

      const token = await ensureFreshGoogleAccessToken();
      setGoogleAuth(getStoredGoogleAuthState());
      if (token && spreadsheetId && spreadsheetId !== DEFAULT_SPREADSHEET_ID) {
        try {
          const res = await deleteMealViaSheetsApi(token, spreadsheetId, meal);
          if (res !== 'failed') {
            showToast('ลบมื้ออาหารออกจากเครื่องและ Google Sheets แล้ว', 'success');
            return;
          }
        } catch (err) {
          if (err instanceof GoogleAuthExpiredError) {
            clearStoredGoogleAuth();
            setGoogleAuth(getStoredGoogleAuthState());
          }
        }
      }

      enqueuePendingSheetDelete({
        tabName: SHEET_NAMES.nutrition,
        key: targetKey,
        dateIso: normalizeDateForMatch(meal.date),
        mealType: meal.mealType || '',
        menu: meal.menu,
        calories: Math.round(Number(meal.calories) || 0),
      });
      showToast('ลบในเครื่องแล้ว (จะลบใน Google Sheets อัตโนมัติเมื่อซิงค์)', 'info');
    },
    [spreadsheetId, showToast]
  );

  const handleDeleteMedicalRow = useCallback(
    async (tabName: string, recordId: string, labelTh: string) => {
      const key = buildMedicalDeleteKey(tabName, recordId);
      const token = await ensureFreshGoogleAccessToken();
      setGoogleAuth(getStoredGoogleAuthState());
      if (token && spreadsheetId && spreadsheetId !== DEFAULT_SPREADSHEET_ID) {
        try {
          const res = await deleteMedicalRecordViaSheetsApi(token, spreadsheetId, tabName, recordId);
          if (res !== 'failed') {
            showToast(`ลบ${labelTh}ออกจากเครื่องและ Google Sheets แล้ว`, 'success');
            return;
          }
        } catch (err) {
          if (err instanceof GoogleAuthExpiredError) {
            clearStoredGoogleAuth();
            setGoogleAuth(getStoredGoogleAuthState());
          }
        }
      }
      enqueuePendingSheetDelete({
        tabName,
        key,
        recordId,
      });
      showToast(`ลบ${labelTh}ในเครื่องแล้ว (จะลบใน Google Sheets เมื่อซิงค์)`, 'info');
    },
    [spreadsheetId, showToast]
  );

  const activeMeals = useMemo(
    () =>
      selectedDate
        ? telemetry.nutritionData.filter((m) => m.date === selectedDate)
        : telemetry.nutritionData,
    [telemetry.nutritionData, selectedDate]
  );
  const heroKcal = useMemo(
    () => Math.round(activeMeals.reduce((s, m) => s + (m.calories || 0), 0)),
    [activeMeals]
  );
  const heroProtein = useMemo(
    () => Math.round(activeMeals.reduce((s, m) => s + (m.protein || 0), 0)),
    [activeMeals]
  );

  const medicalCount =
    (telemetry.medicalVisits?.length || 0) +
    (telemetry.medications?.length || 0) +
    (telemetry.vaccines?.length || 0) +
    (telemetry.labResults?.length || 0);

  const navItems: Array<{
    id: WorkspaceView;
    label: string;
    shortLabel: string;
    icon: typeof LayoutDashboard;
    badge?: number;
  }> = [
    { id: 'overview', label: 'ภาพรวมสุขภาพ', shortLabel: 'ภาพรวม', icon: LayoutDashboard },
    {
      id: 'nutrition',
      label: 'โภชนาการ & โปรตีน',
      shortLabel: 'โภชนาการ',
      icon: Utensils,
      badge: telemetry.nutritionData.length,
    },
    {
      id: 'workout',
      label: 'วิ่ง & คาร์ดิโอ',
      shortLabel: 'วิ่ง/เทรล',
      icon: Footprints,
      badge: telemetry.workoutData.length,
    },
    {
      id: 'gym',
      label: 'เวทเทรนนิ่ง & PRs',
      shortLabel: 'เวท',
      icon: Dumbbell,
      badge: telemetry.gymData.length,
    },
    {
      id: 'bodycomp',
      label: 'สรีระ & มวลกล้ามเนื้อ',
      shortLabel: 'สรีระ',
      icon: ScanLine,
      badge: telemetry.bodycompData.length,
    },
    {
      id: 'sleep',
      label: 'การนอน & HRV',
      shortLabel: 'การนอน',
      icon: BedDouble,
      badge: telemetry.sleepData.length,
    },
    {
      id: 'medical',
      label: 'การแพทย์ & บัตร ICE',
      shortLabel: 'การแพทย์',
      icon: Stethoscope,
      badge: medicalCount || undefined,
    },
  ];
  const mobileNavItems = [navItems[0], navItems[1], navItems[2], navItems[3], navItems[6]];

  return (
    <MotionConfig reducedMotion="user">
    <div className="min-h-screen overflow-x-clip bg-[var(--surface-canvas)] text-slate-900 dark:text-slate-100 flex flex-col md:flex-row transition-colors duration-200">
      <ToastContainer toasts={toasts} />

      {/* Unified Mintday Bento PC Left Sidebar */}
      <aside className="hidden md:flex md:w-64 md:flex-col md:fixed md:inset-y-0 bg-[var(--surface-card)] border-r border-[var(--surface-border)] z-30">
        <div className="p-5 border-b border-[var(--surface-border)]">
          <div className="flex items-center gap-2.5">
            <div className="w-9 h-9 rounded-2xl bg-[var(--cta-primary-bg)] text-[var(--cta-primary-text)] flex items-center justify-center font-bold shadow-sm">
              <HeartPulse className="w-5 h-5" />
            </div>
            <div>
              <h1 className="font-bold text-slate-900 dark:text-slate-100 leading-tight">HealthHub</h1>
              <p className="text-[11px] text-slate-500 dark:text-slate-400">แคลอรี่ &bull; โปรตีน &bull; สุขภาพ</p>
            </div>
          </div>

          <div className="bento-mint mt-4 p-3.5 rounded-2xl shadow-xs">
            <p className="text-[11px] font-semibold text-[var(--bento-mint-muted)]">
              พลังงาน{selectedDate ? ` (${selectedDate})` : ''}
            </p>
            <p className="text-lg font-extrabold tracking-tight mt-0.5 text-[var(--bento-mint-text)]">
              <AnimatedNumber value={heroKcal} format={(n) => `${Math.round(n).toLocaleString()} kcal`} />
            </p>
            <div className="flex justify-between text-[11px] text-[var(--bento-mint-muted)] mt-2 pt-2 border-t border-black/10 dark:border-white/15 tabular-nums">
              <span>โปรตีน {heroProtein} g</span>
              <span>ปี {activeYear}</span>
            </div>
          </div>
        </div>

        <nav className="flex-1 p-3 space-y-1 overflow-y-auto">
          {navItems.map((item) => {
            const Icon = item.icon;
            const isActive = activeView === item.id;
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => setActiveView(item.id)}
                className={`relative w-full flex items-center justify-between gap-2 px-3.5 py-2.5 rounded-2xl text-sm font-semibold transition-colors cursor-pointer ${
                  isActive
                    ? 'text-emerald-900 dark:text-emerald-200'
                    : 'text-slate-600 dark:text-slate-300 hover:bg-slate-100/80 dark:hover:bg-slate-800/70 hover:text-slate-900 dark:hover:text-slate-100'
                }`}
              >
                {isActive && (
                  <motion.span
                    layoutId="hh-desktop-nav-pill"
                    transition={BENTO_SPRING}
                    className="absolute inset-0 rounded-2xl bg-[var(--bento-mint-from)]/80 dark:bg-emerald-950/80 border border-[var(--bento-mint-border)]"
                  />
                )}
                <span className="relative z-10 flex items-center gap-3 truncate">
                  <Icon
                    className={`w-5 h-5 shrink-0 ${
                      isActive ? 'text-emerald-800 dark:text-emerald-300' : 'text-slate-400 dark:text-slate-500'
                    }`}
                  />
                  <span className="truncate">{item.label}</span>
                </span>
                {item.badge !== undefined && item.badge > 0 && (
                  <span className="relative z-10 px-1.5 py-0.5 rounded-full text-[10px] font-bold bg-black/5 dark:bg-white/10 text-slate-700 dark:text-slate-200 tabular-nums">
                    {item.badge}
                  </span>
                )}
              </button>
            );
          })}
        </nav>

        <div className="p-3 border-t border-[var(--surface-border)]">
          <button
            type="button"
            onClick={() => setIsAddMealOpen(true)}
            className="w-full min-h-11 flex items-center justify-center gap-2 px-4 py-2.5 rounded-full bg-[var(--cta-primary-bg)] hover:bg-[var(--cta-primary-hover)] text-[var(--cta-primary-text)] text-sm font-bold shadow-sm transition-colors cursor-pointer"
          >
            <Plus className="w-4 h-4" />
            <span>บันทึกมื้ออาหาร</span>
          </button>
        </div>
      </aside>

      {/* Main Content Area */}
      <div className="flex-1 min-w-0 md:pl-64 flex flex-col min-h-screen">
        <header className="sticky top-0 z-20 bg-white/90 dark:bg-slate-900/90 backdrop-blur-md border-b border-slate-200 dark:border-slate-800 px-3 sm:px-4 py-3 flex items-center justify-between gap-2 flex-wrap">
          <div className="flex items-center gap-2 min-w-0 md:hidden">
            <div className="w-8 h-8 shrink-0 rounded-lg bg-emerald-600 text-white flex items-center justify-center">
              <HeartPulse className="w-4 h-4" />
            </div>
            <div className="min-w-0">
              <h1 className="font-bold text-[13px] text-slate-900 dark:text-slate-100 leading-tight truncate">
                HealthHub
              </h1>
              <p className="text-[11px] text-emerald-600 dark:text-emerald-400 font-medium truncate">
                ปี {activeYear}
              </p>
            </div>
          </div>

          <div className="hidden md:flex items-center gap-3">
            <h2 className="text-lg font-bold text-slate-900 dark:text-slate-100">
              {navItems.find((i) => i.id === activeView)?.label}
            </h2>
            <span className="text-xs text-slate-400">{lastSyncLabel}</span>
          </div>

          <div className="min-w-0 max-w-full flex items-center gap-1.5 sm:gap-2 flex-wrap">
            <div className="inline-flex rounded-xl bg-slate-100 dark:bg-slate-800 p-0.5 border border-slate-200 dark:border-slate-700">
              {(
                [
                  ['day', 'วัน'],
                  ['week', 'สัปดาห์'],
                  ['month', 'เดือน'],
                ] as Array<[PeriodMode, string]>
              ).map(([mode, lbl]) => (
                <button
                  key={mode}
                  type="button"
                  onClick={() => setPeriodMode(mode)}
                  className={`px-2.5 py-1 rounded-lg text-xs font-medium transition-colors cursor-pointer ${
                    periodMode === mode
                      ? 'bg-white dark:bg-slate-900 text-emerald-700 dark:text-emerald-300 shadow-xs'
                      : 'text-slate-500 dark:text-slate-400'
                  }`}
                >
                  {lbl}
                </button>
              ))}
            </div>

            <select
              aria-label="เลือกช่วงเวลา"
              value={selectedPeriodValue}
              onChange={(e) => handlePeriodValueChange(e.target.value)}
              className="h-9 px-2.5 rounded-xl text-xs font-medium bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-200 border border-slate-200 dark:border-slate-700 max-w-40 min-w-0 truncate"
            >
              {periodMode === 'day' &&
                dates.map((d) => (
                  <option key={d} value={d}>
                    {d}
                  </option>
                ))}
              {periodMode === 'week' &&
                weeks.map((w) => (
                  <option key={w.key} value={w.key}>
                    {w.label}
                  </option>
                ))}
              {periodMode === 'month' &&
                months.map((m) => (
                  <option key={m.key} value={m.key}>
                    {m.label}
                  </option>
                ))}
            </select>

            <select
              aria-label="เลือกปีฐานข้อมูล"
              value={activeYear}
              onChange={(e) => handleChangeYear(Number(e.target.value))}
              className="h-9 px-2 rounded-xl text-xs font-semibold bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-200 border border-slate-200 dark:border-slate-700"
            >
              {SUPPORTED_YEARS.map((yr) => (
                <option key={yr} value={yr}>
                  {yr}
                </option>
              ))}
            </select>

            <button
              type="button"
              onClick={() => setTheme((prev) => (prev === 'dark' ? 'light' : 'dark'))}
              title={theme === 'dark' ? 'เปลี่ยนเป็นโหมดสว่าง' : 'เปลี่ยนเป็นโหมดมืด'}
              className="inline-flex items-center justify-center h-9 w-9 rounded-xl bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-200 hover:bg-slate-200 dark:hover:bg-slate-700 border border-transparent dark:border-slate-700 transition-colors cursor-pointer"
            >
              {theme === 'dark' ? (
                <Sun className="w-4 h-4 text-amber-400" />
              ) : (
                <Moon className="w-4 h-4 text-slate-600" />
              )}
            </button>

            <button
              type="button"
              onClick={() => void syncData()}
              disabled={isSyncing}
              className="inline-flex items-center justify-center gap-1.5 h-9 px-3 rounded-xl text-xs font-medium bg-emerald-50 dark:bg-emerald-950/50 text-emerald-700 dark:text-emerald-300 border border-emerald-200 dark:border-emerald-800 hover:bg-emerald-100 transition-colors cursor-pointer"
            >
              {isSyncing ? (
                <>
                  <RefreshCw className="w-3.5 h-3.5 animate-spin" />
                  <span className="hidden sm:inline">กำลังซิงค์...</span>
                </>
              ) : (
                <>
                  <Cloud className="w-3.5 h-3.5" />
                  <span className="hidden sm:inline">ซิงค์ Sheets</span>
                </>
              )}
            </button>

            <PersonalOsSwitcher currentApp="health_hub" />

            <button
              type="button"
              onClick={() => setIsSettingsOpen(true)}
              className="inline-flex items-center justify-center gap-1.5 h-9 px-2.5 sm:px-3 rounded-xl text-xs font-semibold bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-200 hover:bg-slate-200 dark:hover:bg-slate-700 border border-slate-200 dark:border-slate-700 transition-colors cursor-pointer"
              title="ตั้งค่า / อัปเดตแอป OTA / Google Sheets"
              aria-label="ตั้งค่าและอัปเดตแอป OTA"
            >
              <Settings className="w-4 h-4" />
              <span className="hidden sm:inline">ตั้งค่า / OTA</span>
            </button>
          </div>
        </header>

        {otaInfo?.isUpdateAvailable && !otaDismissed && (
          <div className="px-4 md:px-6 pt-3 max-w-6xl w-full mx-auto">
            <div className="rounded-2xl border border-emerald-300 dark:border-emerald-700 bg-emerald-50/95 dark:bg-emerald-950/70 px-4 py-2.5 flex flex-wrap items-center justify-between gap-3 shadow-xs">
              <div className="flex items-center gap-2.5 min-w-0 flex-1">
                <Download className="w-4 h-4 text-emerald-700 dark:text-emerald-300 shrink-0" />
                <div className="min-w-0 flex-1">
                  <div className="text-xs font-bold text-emerald-900 dark:text-emerald-100 truncate">
                    มีอัปเดตใหม่ {otaInfo.tagName} พร้อมติดตั้ง (ปัจจุบัน v{HEALTHHUB_DESKTOP_VERSION})
                  </div>
                  {(isInstallingOta || otaProgress?.stage === 'downloading' || otaProgress?.stage === 'extracting' || otaProgress?.stage === 'applying') && (
                    <div className="mt-1 space-y-1">
                      <div className="text-[11px] text-emerald-800 dark:text-emerald-200 truncate">
                        {otaProgress?.message || 'กำลังดาวน์โหลด...'}
                      </div>
                      <div className="w-full max-w-xs h-1.5 rounded-full bg-emerald-200 dark:bg-emerald-900 overflow-hidden">
                        <div
                          className="h-full bg-emerald-600 dark:bg-emerald-400 transition-all duration-150"
                          style={{ width: `${Math.max(4, Math.min(100, otaProgress?.percent ?? 0))}%` }}
                        />
                      </div>
                    </div>
                  )}
                  {otaInstallError && (
                    <div className="text-[11px] text-rose-700 dark:text-rose-300 mt-0.5 truncate">
                      {otaInstallError}
                    </div>
                  )}
                </div>
              </div>
              <div className="flex items-center gap-2 shrink-0">
                {canSelfUpdateDesktop() && otaInfo.pcZipDownloadUrl ? (
                  <button
                    type="button"
                    disabled={isInstallingOta}
                    onClick={() => void handleInstallDesktopUpdate(otaInfo)}
                    className="crystal-btn-primary rounded-xl px-3 py-1.5 text-xs font-semibold cursor-pointer disabled:opacity-60"
                  >
                    {isInstallingOta ? 'กำลังอัปเดต...' : 'อัปเดตและรีสตาร์ทอัตโนมัติ'}
                  </button>
                ) : (
                  <button
                    type="button"
                    onClick={() => setIsSettingsOpen(true)}
                    className="crystal-btn-primary rounded-xl px-3 py-1.5 text-xs font-semibold cursor-pointer"
                  >
                    เปิดตั้งค่า OTA
                  </button>
                )}
                {!isInstallingOta && (
                  <button
                    type="button"
                    aria-label="ปิดการแจ้งเตือนอัปเดต"
                    onClick={() => setOtaDismissed(true)}
                    className="p-1 rounded-lg text-emerald-700 dark:text-emerald-300 hover:bg-emerald-200/60 dark:hover:bg-emerald-900/60 cursor-pointer"
                  >
                    <X className="w-4 h-4" />
                  </button>
                )}
              </div>
            </div>
          </div>
        )}

        <main className="flex-1 p-4 md:p-6 pb-28 md:pb-8 max-w-6xl w-full mx-auto space-y-5">
        <AnimatePresence mode="wait">
          <motion.div
            key={activeView}
            initial={{ opacity: 0, y: 6 }}
            animate={{ opacity: 1, y: 0 }}
            exit={{ opacity: 0, y: -4 }}
            transition={{ duration: 0.16, ease: 'easeOut' }}
            className="space-y-5"
          >
        {activeView === 'overview' && (
          <OverviewView
            ctx={periodContext}
            dates={dates}
            selectedDate={selectedDate}
            telemetry={telemetry}
            onSwitchWorkspace={(view) => {
              if (view === 'medical') setMedicalInitialTab('visits');
              setActiveView(view);
            }}
            onOpenAddMeal={() => setIsAddMealOpen(true)}
            onSyncDrive={() => void handleQuickDriveSync()}
            isSyncing={isSyncing}
            onOpenIceCard={handleOpenIceCard}
          />
        )}
        {activeView === 'nutrition' && (
          <NutritionView
            ctx={periodContext}
            telemetry={telemetry}
            scope={nutritionScope}
            onChangeScope={setNutritionScope}
            onOpenAddMeal={() => setIsAddMealOpen(true)}
            onDeleteMeal={(meal) => void handleDeleteMeal(meal)}
          />
        )}
        {activeView === 'workout' && (
          <WorkoutView
            workoutData={telemetry.workoutData}
            sleepData={telemetry.sleepData}
            nutritionData={telemetry.nutritionData}
            bodycompData={telemetry.bodycompData}
            filter={workoutFilter}
            onChangeFilter={setWorkoutFilter}
            onGoogleSignIn={() => handleGoogleSignIn()}
            onOpenSettings={() => setIsSettingsOpen(true)}
            onToast={showToast}
          />
        )}
        {activeView === 'bodycomp' && (
          <BodycompView
            bodycompData={telemetry.bodycompData}
            filter={bodyDeviceFilter}
            onChangeFilter={setBodyDeviceFilter}
          />
        )}
        {activeView === 'sleep' && <SleepView sleepData={telemetry.sleepData} />}
        {activeView === 'gym' && (
          <GymView
            gymData={telemetry.gymData}
            filter={gymMuscleFilter}
            onChangeFilter={setGymMuscleFilter}
          />
        )}
        {activeView === 'medical' && (
          <MedicalView
            telemetry={telemetry}
            activeYear={activeYear}
            initialSubTab={medicalInitialTab}
            subTabNonce={medicalTabNonce}
            onAddVisit={(visit) =>
              updateMedicalTelemetry(
                (prev) => ({ ...prev, medicalVisits: [visit, ...(prev.medicalVisits || [])] }),
                `บันทึกพบแพทย์: ${visit.hospital}`
              )
            }
            onDeleteVisit={(visitId) => {
              updateMedicalTelemetry(
                (prev) => ({
                  ...prev,
                  medicalVisits: (prev.medicalVisits || []).filter((v) => v.visitId !== visitId),
                }),
                'กำลังลบประวัติพบแพทย์...'
              );
              void handleDeleteMedicalRow(SHEET_NAMES.medicalVisits, visitId, 'ประวัติพบแพทย์');
            }}
            onAddMedication={(med) =>
              updateMedicalTelemetry(
                (prev) => ({ ...prev, medications: [med, ...(prev.medications || [])] }),
                `เพิ่มยา: ${med.name}`
              )
            }
            onDeleteMedication={(medId) => {
              updateMedicalTelemetry(
                (prev) => ({
                  ...prev,
                  medications: (prev.medications || []).filter((m) => m.medId !== medId),
                }),
                'กำลังลบรายการยา...'
              );
              void handleDeleteMedicalRow(SHEET_NAMES.medications, medId, 'รายการยา');
            }}
            onAddVaccine={(vaccine) =>
              updateMedicalTelemetry(
                (prev) => ({ ...prev, vaccines: [vaccine, ...(prev.vaccines || [])] }),
                `บันทึกวัคซีน: ${vaccine.name}`
              )
            }
            onDeleteVaccine={(vaccineId) => {
              updateMedicalTelemetry(
                (prev) => ({
                  ...prev,
                  vaccines: (prev.vaccines || []).filter((vx) => vx.vaccineId !== vaccineId),
                }),
                'กำลังลบรายการวัคซีน...'
              );
              void handleDeleteMedicalRow(SHEET_NAMES.vaccines, vaccineId, 'รายการวัคซีน');
            }}
            onAddLabResult={(lab) =>
              updateMedicalTelemetry(
                (prev) => ({ ...prev, labResults: [lab, ...(prev.labResults || [])] }),
                `บันทึกผลแล็บ: ${lab.metricName}`
              )
            }
            onDeleteLabResult={(labId) => {
              updateMedicalTelemetry(
                (prev) => ({
                  ...prev,
                  labResults: (prev.labResults || []).filter((l) => l.labId !== labId),
                }),
                'กำลังลบผลแล็บ...'
              );
              void handleDeleteMedicalRow(SHEET_NAMES.labResults, labId, 'ผลแล็บ');
            }}
            onSaveIceProfile={(iceProfile) =>
              updateMedicalTelemetry(
                (prev) => ({ ...prev, iceProfile }),
                'บันทึกบัตรฉุกเฉิน ICE เรียบร้อยแล้ว'
              )
            }
          />
        )}
          </motion.div>
        </AnimatePresence>
        </main>
      </div>

      {/* Mobile Floating Frosted Pill Dock + Integrated Quick Add Meal Button */}
      <div className="md:hidden fixed bottom-3 inset-x-3 z-30 pointer-events-none flex items-center justify-center gap-2">
        <nav className="pointer-events-auto flex-1 max-w-[340px] rounded-full bg-white/88 dark:bg-slate-900/88 backdrop-blur-xl border border-slate-200/80 dark:border-slate-700/70 shadow-lg shadow-slate-900/10 dark:shadow-black/45 p-1">
          <div className="grid grid-cols-5 h-13">
            {mobileNavItems.map((item) => {
              const Icon = item.icon;
              const isActive = activeView === item.id;
              return (
                <button
                  key={item.id}
                  type="button"
                  onClick={() => setActiveView(item.id)}
                  className={`relative flex flex-col items-center justify-center gap-0.5 rounded-full text-[10px] font-semibold transition-colors cursor-pointer ${
                    isActive
                      ? 'text-emerald-900 dark:text-emerald-200'
                      : 'text-slate-500 dark:text-slate-400'
                  }`}
                >
                  {isActive && (
                    <motion.span
                      layoutId="hh-mobile-nav-pill"
                      transition={BENTO_SPRING}
                      className="absolute inset-0 rounded-full bg-[var(--bento-mint-from)]/90 dark:bg-emerald-900/70 border border-[var(--bento-mint-border)]"
                    />
                  )}
                  <Icon
                    className={`relative z-10 w-4.5 h-4.5 ${
                      isActive ? 'text-emerald-900 dark:text-emerald-200' : 'text-slate-400 dark:text-slate-500'
                    }`}
                  />
                  <span className="relative z-10 truncate max-w-full px-0.5 leading-tight">{item.shortLabel}</span>
                </button>
              );
            })}
          </div>
        </nav>

        <motion.button
          type="button"
          whileTap={{ scale: 0.92 }}
          transition={BENTO_SPRING}
          onClick={() => setIsAddMealOpen(true)}
          aria-label="บันทึกมื้ออาหาร"
          className="pointer-events-auto shrink-0 w-13 h-13 rounded-full bg-[var(--cta-primary-bg)] hover:bg-[var(--cta-primary-hover)] text-[var(--cta-primary-text)] shadow-lg shadow-slate-900/20 flex items-center justify-center cursor-pointer"
        >
          <Plus className="w-6 h-6" />
        </motion.button>
      </div>

      <SettingsModal
        isOpen={isSettingsOpen}
        spreadsheetId={spreadsheetId}
        gasUrl={gasUrl}
        activeYear={activeYear}
        telemetry={telemetry}
        googleAuth={googleAuth}
        desktopAuthStatus={desktopAuthStatus}
        isGoogleAuthBusy={isGoogleAuthBusy}
        isSyncing={isSyncing}
        initialOtaInfo={otaInfo}
        otaProgress={otaProgress}
        isInstallingOta={isInstallingOta}
        otaInstallError={otaInstallError}
        onInstallDesktopUpdate={(info) => void handleInstallDesktopUpdate(info)}
        onClose={() => setIsSettingsOpen(false)}
        onSave={handleSaveSettings}
        onGoogleSignIn={(clientId) => void handleGoogleSignIn(clientId)}
        onGoogleSyncNow={() => void handleGoogleSyncNow()}
        onGoogleSignOut={() => void handleGoogleSignOut()}
        onSaveGoogleClientSecret={handleSaveGoogleClientSecret}
        onImportBackup={handleImportBackup}
        onYearlyRollover={handleYearlyRollover}
        onToast={showToast}
      />
      <AddMealModal
        isOpen={isAddMealOpen}
        defaultDate={selectedDate}
        onClose={() => setIsAddMealOpen(false)}
        onSubmit={(meal) => void handleSubmitMeal(meal)}
      />
    </div>
    </MotionConfig>
  );
}

export default App;
