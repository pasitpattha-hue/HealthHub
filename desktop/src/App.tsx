import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Header } from './components/Header';
import { ToastContainer } from './components/ToastContainer';
import { AddMealModal } from './components/modals/AddMealModal';
import { EcosystemModal } from './components/modals/EcosystemModal';
import { ReelModal } from './components/modals/ReelModal';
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
} from './utils/constants';
import {
  fetchSheetData,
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
import { executeYearlyRollover } from './utils/yearlyRollover';

interface StoredMedicalState {
  medicalVisits: MedicalVisitEntry[];
  medications: MedicationEntry[];
  vaccines: VaccineEntry[];
  labResults: LabResultEntry[];
  iceProfile: IceProfile;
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
        iceProfile: parsed.iceProfile || DEFAULT_ICE_PROFILE,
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

  const [activeYear, setActiveYear] = useState<number>(() => {
    const saved = Number(localStorage.getItem(STORAGE_KEYS.activeYear));
    return Number.isFinite(saved) && saved >= 2026 ? saved : DEFAULT_ACTIVE_YEAR;
  });
  const [activeView, setActiveView] = useState<WorkspaceView>('overview');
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
  const [isEcosystemOpen, setIsEcosystemOpen] = useState(false);
  const [isReelOpen, setIsReelOpen] = useState(false);

  const [toasts, setToasts] = useState<ToastItem[]>([]);
  const toastCounterRef = useRef(0);

  const showToast = useCallback((message: string, type: ToastType = 'info') => {
    const id = ++toastCounterRef.current;
    setToasts((prev) => [...prev, { id, message, type }]);
    window.setTimeout(() => {
      setToasts((prev) => prev.filter((t) => t.id !== id));
    }, 3800);
  }, []);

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
    async (targetSheetId: string = spreadsheetId) => {
      setIsSyncing(true);
      try {
        const [
          dashRes,
          nutRes,
          wkRes,
          bodyRes,
          sleepRes,
          gymRes,
          visitRes,
          medRes,
          vaxRes,
          labRes,
          iceRes,
        ] = await Promise.all([
          fetchSheetData(targetSheetId, SHEET_NAMES.dashboard),
          fetchSheetData(targetSheetId, SHEET_NAMES.nutrition),
          fetchSheetData(targetSheetId, SHEET_NAMES.workout),
          fetchSheetData(targetSheetId, SHEET_NAMES.bodycomp),
          fetchSheetData(targetSheetId, SHEET_NAMES.sleep),
          fetchSheetData(targetSheetId, SHEET_NAMES.gym),
          fetchSheetData(targetSheetId, SHEET_NAMES.medicalVisits),
          fetchSheetData(targetSheetId, SHEET_NAMES.medications),
          fetchSheetData(targetSheetId, SHEET_NAMES.vaccines),
          fetchSheetData(targetSheetId, SHEET_NAMES.labResults),
          fetchSheetData(targetSheetId, SHEET_NAMES.iceProfile),
        ]);

        const parsedVisits = parseMedicalVisitsData(visitRes.rows);
        const parsedMeds = parseMedicationsData(medRes.rows);
        const parsedVax = parseVaccinesData(vaxRes.rows);
        const parsedLabs = parseLabResultsData(labRes.rows);
        const parsedIce = parseIceProfileData(iceRes.rows);
        const storedMed = loadStoredMedicalState();

        const nextTelemetry: AllTelemetryState = {
          dashboardData: dashRes.rows,
          nutritionHeaders: nutRes.cols,
          nutritionData: parseNutritionData(nutRes.rows, nutRes.cols),
          workoutData: parseWorkoutData(wkRes.rows),
          bodycompData: parseBodycompData(bodyRes.rows),
          sleepData: parseSleepData(sleepRes.rows),
          gymData: parseGymData(gymRes.rows),
          medicalVisits: parsedVisits.length > 0 ? parsedVisits : storedMed.medicalVisits,
          medications: parsedMeds.length > 0 ? parsedMeds : storedMed.medications,
          vaccines: parsedVax.length > 0 ? parsedVax : storedMed.vaccines,
          labResults: parsedLabs.length > 0 ? parsedLabs : storedMed.labResults,
          iceProfile: parsedIce || storedMed.iceProfile,
          activeYear,
        };

        applyTelemetryState(nextTelemetry);

        const now = new Date();
        const timeStr = `${now.toLocaleDateString('th-TH')} ${now.toLocaleTimeString('th-TH', {
          hour: '2-digit',
          minute: '2-digit',
        })}`;
        setLastSyncLabel(`ซิงค์ล่าสุด: ${timeStr}`);
        localStorage.setItem(STORAGE_KEYS.lastSync, timeStr);
        showToast(
          `ซิงค์ข้อมูลครบ 6 แท็บแล้ว (${nextTelemetry.nutritionData.length} มื้อ, ${nextTelemetry.workoutData.length} กิจกรรม, ${nextTelemetry.gymData.length} เซ็ตเวท)`,
          'success'
        );
      } catch (err) {
        const msg = err instanceof Error ? err.message : String(err);
        showToast(`เกิดข้อผิดพลาดในการดึงข้อมูลจาก Google Sheets: ${msg}`, 'error');
      } finally {
        setIsSyncing(false);
      }
    },
    [spreadsheetId, activeYear, showToast, applyTelemetryState]
  );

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
      if (!targetId || targetId === 'YOUR_GOOGLE_SPREADSHEET_ID') {
        try {
          const res = await fetch('/healthhub-local-config.json', { cache: 'no-store' });
          if (res.ok) {
            const cfg = (await res.json()) as { spreadsheetId?: string; gasUrl?: string };
            const localId = typeof cfg.spreadsheetId === 'string' ? cfg.spreadsheetId.trim() : '';
            const localGas = typeof cfg.gasUrl === 'string' ? cfg.gasUrl.trim() : '';
            if (localId && localId !== 'YOUR_GOOGLE_SPREADSHEET_ID') {
              targetId = localId;
              if (!cancelled) {
                setSpreadsheetId(localId);
                localStorage.setItem(STORAGE_KEYS.sheetId, localId);
                if (localGas) {
                  setGasUrl(localGas);
                  localStorage.setItem(STORAGE_KEYS.gasUrl, localGas);
                }
              }
            }
          }
        } catch {
          // ignore when not served with local runtime config
        }
      }
      if (!cancelled) {
        void syncData(targetId);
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
        setIsEcosystemOpen(false);
        setIsReelOpen(false);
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

    setTelemetry((prev) => ({
      ...prev,
      nutritionData: [meal, ...prev.nutritionData],
    }));
    setIsAddMealOpen(false);

    if (gasUrl && gasUrl.startsWith('https://script.google.com')) {
      try {
        await fetch(gasUrl, {
          method: 'POST',
          mode: 'no-cors',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({
            action: 'nutrition',
            date: meal.date,
            meal: meal.mealType,
            menu: meal.menu,
            calories: meal.calories,
            protein: meal.protein,
            carbs: meal.carbs,
            fat: meal.fat,
            sodium: meal.sodium,
            note: meal.note,
          }),
        });
        showToast('บันทึกข้อมูลเรียบร้อยและกำลังส่งเข้า Google Sheets', 'success');
      } catch (e) {
        console.warn('Could not post to GAS endpoint:', e);
        showToast('บันทึกมื้ออาหารในหน้าจอแล้ว', 'success');
      }
    } else {
      showToast('บันทึกมื้ออาหารในหน้าจอแล้ว', 'success');
    }
  };

  return (
    <div className="min-h-screen flex flex-col">
      <div className="obsidian-canvas" />
      <div className="obsidian-grid" />
      <ToastContainer toasts={toasts} />

      <Header
        spreadsheetId={spreadsheetId}
        lastSyncLabel={lastSyncLabel}
        isSyncing={isSyncing}
        activeYear={activeYear}
        onChangeYear={handleChangeYear}
        periodMode={periodMode}
        onChangePeriodMode={setPeriodMode}
        selectedPeriodValue={selectedPeriodValue}
        onChangePeriodValue={handlePeriodValueChange}
        dates={dates}
        weeks={weeks}
        months={months}
        activeView={activeView}
        onSwitchWorkspace={setActiveView}
        counts={{
          nutrition: telemetry.nutritionData.length,
          workout: telemetry.workoutData.length,
          bodycomp: telemetry.bodycompData.length,
          sleep: telemetry.sleepData.length,
          gym: telemetry.gymData.length,
          medical:
            (telemetry.medicalVisits?.length || 0) +
            (telemetry.medications?.length || 0) +
            (telemetry.vaccines?.length || 0) +
            (telemetry.labResults?.length || 0),
        }}
        onSync={() => void syncData()}
        onOpenAddMeal={() => setIsAddMealOpen(true)}
        onOpenReel={() => setIsReelOpen(true)}
        onOpenEcosystem={() => setIsEcosystemOpen(true)}
        onOpenSettings={() => setIsSettingsOpen(true)}
      />

      <main className="flex-1 max-w-7xl w-full mx-auto px-4 sm:px-6 py-5 space-y-5">
        {activeView === 'overview' && (
          <OverviewView
            ctx={periodContext}
            dates={dates}
            selectedDate={selectedDate}
            telemetry={telemetry}
            onSwitchWorkspace={setActiveView}
          />
        )}
        {activeView === 'nutrition' && (
          <NutritionView
            ctx={periodContext}
            telemetry={telemetry}
            scope={nutritionScope}
            onChangeScope={setNutritionScope}
            onOpenAddMeal={() => setIsAddMealOpen(true)}
          />
        )}
        {activeView === 'workout' && (
          <WorkoutView
            workoutData={telemetry.workoutData}
            filter={workoutFilter}
            onChangeFilter={setWorkoutFilter}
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
            onAddVisit={(visit) =>
              updateMedicalTelemetry(
                (prev) => ({ ...prev, medicalVisits: [visit, ...(prev.medicalVisits || [])] }),
                `บันทึกพบแพทย์: ${visit.hospital}`
              )
            }
            onDeleteVisit={(visitId) =>
              updateMedicalTelemetry(
                (prev) => ({
                  ...prev,
                  medicalVisits: (prev.medicalVisits || []).filter((v) => v.visitId !== visitId),
                }),
                'ลบประวัติพบแพทย์แล้ว'
              )
            }
            onAddMedication={(med) =>
              updateMedicalTelemetry(
                (prev) => ({ ...prev, medications: [med, ...(prev.medications || [])] }),
                `เพิ่มยา: ${med.name}`
              )
            }
            onDeleteMedication={(medId) =>
              updateMedicalTelemetry(
                (prev) => ({
                  ...prev,
                  medications: (prev.medications || []).filter((m) => m.medId !== medId),
                }),
                'ลบรายการยาแล้ว'
              )
            }
            onAddVaccine={(vaccine) =>
              updateMedicalTelemetry(
                (prev) => ({ ...prev, vaccines: [vaccine, ...(prev.vaccines || [])] }),
                `บันทึกวัคซีน: ${vaccine.name}`
              )
            }
            onDeleteVaccine={(vaccineId) =>
              updateMedicalTelemetry(
                (prev) => ({
                  ...prev,
                  vaccines: (prev.vaccines || []).filter((vx) => vx.vaccineId !== vaccineId),
                }),
                'ลบรายการวัคซีนแล้ว'
              )
            }
            onAddLabResult={(lab) =>
              updateMedicalTelemetry(
                (prev) => ({ ...prev, labResults: [lab, ...(prev.labResults || [])] }),
                `บันทึกผลแล็บ: ${lab.metricName}`
              )
            }
            onDeleteLabResult={(labId) =>
              updateMedicalTelemetry(
                (prev) => ({
                  ...prev,
                  labResults: (prev.labResults || []).filter((l) => l.labId !== labId),
                }),
                'ลบผลแล็บแล้ว'
              )
            }
            onSaveIceProfile={(iceProfile) =>
              updateMedicalTelemetry(
                (prev) => ({ ...prev, iceProfile }),
                'บันทึกบัตรฉุกเฉิน ICE เรียบร้อยแล้ว'
              )
            }
          />
        )}
      </main>

      <footer className="border-t border-white/[0.06] py-5 px-6 text-center text-[11px] text-slate-500">
        HealthHub Crystal v7.0 Full-Telemetry + Medical Hub React + Electron Suite &bull; 55-Col Nutrition &bull; Trail Biomechanics &bull; Body 3D &bull; Sleep HRV &bull; Medical &amp; ICE
      </footer>

      <SettingsModal
        isOpen={isSettingsOpen}
        spreadsheetId={spreadsheetId}
        gasUrl={gasUrl}
        activeYear={activeYear}
        telemetry={telemetry}
        onClose={() => setIsSettingsOpen(false)}
        onSave={handleSaveSettings}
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
      <EcosystemModal isOpen={isEcosystemOpen} onClose={() => setIsEcosystemOpen(false)} />
      <ReelModal
        isOpen={isReelOpen}
        dates={dates}
        telemetry={telemetry}
        onClose={() => setIsReelOpen(false)}
        onToast={showToast}
      />
    </div>
  );
}

export default App;
