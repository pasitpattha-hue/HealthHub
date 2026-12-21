import {
  Bar,
  CartesianGrid,
  ComposedChart,
  Legend,
  Line,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';
import { useCallback, useMemo, useState } from 'react';
import { Activity, Calendar } from 'lucide-react';
import type {
  BodyCompEntry,
  MealEntry,
  SleepEntry,
  WorkoutEntry,
  WorkoutFilter,
} from '../../types/health';
import { listCurveCacheEntries } from '../../services/curveCache';
import { buildAvailableActivityDates, formatThaiShortDate } from '../../utils/activityDateIndex';
import { findMatchingCurveKey } from '../../utils/curveMatch';
import { toIsoDate } from '../../utils/format';
import { WorkoutCurvePanel } from '../workout/WorkoutCurvePanel';
import type { RequestedCurve } from '../workout/WorkoutCurvePanel';
import { classifyWorkoutGroup } from '../../utils/telemetry';
import { CRYSTAL_AXIS_TICK, CRYSTAL_GRID_STROKE, CRYSTAL_TOOLTIP_STYLE } from '../chartTheme';

interface WorkoutViewProps {
  workoutData: WorkoutEntry[];
  sleepData?: SleepEntry[];
  nutritionData?: MealEntry[];
  bodycompData?: BodyCompEntry[];
  filter: WorkoutFilter;
  onChangeFilter: (f: WorkoutFilter) => void;
  /** Workout Curve Intelligence: Google sign-in / settings hooks supplied by App */
  onGoogleSignIn?: () => Promise<void> | void;
  onOpenSettings?: () => void;
  onToast?: (message: string, type?: 'success' | 'error' | 'info') => void;
}

const WORKOUT_FILTERS: Array<{ id: WorkoutFilter; label: string }> = [
  { id: 'all', label: 'ทั้งหมด' },
  { id: 'run', label: 'วิ่ง / เทรล' },
  { id: 'strength', label: 'Strength' },
  { id: 'mobility', label: 'Pilates / Yoga' },
  { id: 'other', label: 'อื่นๆ' },
];

export function WorkoutView({
  workoutData,
  sleepData = [],
  nutritionData = [],
  bodycompData = [],
  filter,
  onChangeFilter,
  onGoogleSignIn,
  onOpenSettings,
  onToast,
}: WorkoutViewProps) {
  const [requestedCurve, setRequestedCurve] = useState<RequestedCurve | null>(null);
  const [selectedDateIso, setSelectedDateIso] = useState<string | null>(null);
  const [cacheVersion, setCacheVersion] = useState(0);
  const refreshChips = useCallback(() => setCacheVersion((v) => v + 1), []);
  // eslint-disable-next-line react-hooks/exhaustive-deps
  const cachedCurves = useMemo(() => listCurveCacheEntries(), [cacheVersion]);
  const availableDates = useMemo(
    () => buildAvailableActivityDates({ workouts: workoutData }),
    [workoutData],
  );
  const filtered =
    filter === 'all' ? workoutData : workoutData.filter((w) => classifyWorkoutGroup(w.type) === filter);
  const displayedWorkouts = useMemo(
    () => (selectedDateIso ? filtered.filter((w) => toIsoDate(w.date) === selectedDateIso) : filtered),
    [filtered, selectedDateIso],
  );
  const selectedDayWorkouts = useMemo(
    () => (selectedDateIso ? workoutData.filter((w) => toIsoDate(w.date) === selectedDateIso) : []),
    [workoutData, selectedDateIso],
  );

  const totalDist = filtered.reduce((s, w) => s + w.distance, 0);
  const totalElev = filtered.reduce((s, w) => s + w.elevation, 0);
  const totalBurn = filtered.reduce((s, w) => s + w.calories, 0);
  const withCad = filtered.filter((w) => w.cadence > 0);
  const withGct = filtered.filter((w) => w.gctMs > 0);
  const avgCad = withCad.length
    ? Math.round(withCad.reduce((s, w) => s + w.cadence, 0) / withCad.length)
    : 0;
  const avgGct = withGct.length
    ? Math.round(withGct.reduce((s, w) => s + w.gctMs, 0) / withGct.length)
    : 0;
  const maxRun = [...filtered].sort((a, b) => b.distance - a.distance)[0];

  const runSeries = filtered
    .filter((w) => w.distance > 0)
    .slice(0, 15)
    .reverse()
    .map((w) => ({
      label: w.date.slice(0, 5),
      distance: w.distance,
      elevation: w.elevation,
    }));

  return (
    <section className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-lg font-bold text-white">วิ่งเทรล &amp; ชีวกลศาสตร์การออกกำลังกาย</h2>
          <p className="text-xs text-slate-400">
            ข้อมูลครบทั้ง 20 คอลัมน์: ระยะทาง ความชัน เพซ หัวใจ Training Effect การฟื้นตัว GCT และ Running Power
          </p>
        </div>
        <div className="flex items-center gap-1.5 flex-wrap">
          {WORKOUT_FILTERS.map((f) => (
            <button
              key={f.id}
              type="button"
              onClick={() => onChangeFilter(f.id)}
              className={`px-3 py-1.5 rounded-xl text-xs cursor-pointer transition ${
                filter === f.id
                  ? 'font-bold bg-sky-400/20 text-sky-300 border border-sky-400/40'
                  : 'font-semibold crystal-btn-ghost'
              }`}
            >
              {f.label}
            </button>
          ))}
        </div>
      </div>

      <div className="grid grid-cols-2 lg:grid-cols-5 gap-3.5 tabular-nums">
        <div className="crystal-card rounded-2xl p-4">
          <span className="text-[11px] text-slate-400">ระยะวิ่งสะสม</span>
          <div className="text-2xl font-extrabold text-sky-300 mt-1">{totalDist.toFixed(1)} km</div>
          <span className="text-[10px] text-slate-500">{filtered.length} เซสชัน</span>
        </div>
        <div className="crystal-card rounded-2xl p-4">
          <span className="text-[11px] text-slate-400">ความชันสะสม (D+)</span>
          <div className="text-2xl font-extrabold text-emerald-300 mt-1">+{totalElev.toLocaleString()} m</div>
          <span className="text-[10px] text-slate-500">Elevation Gain</span>
        </div>
        <div className="crystal-card rounded-2xl p-4">
          <span className="text-[11px] text-slate-400">เผาผลาญรวม</span>
          <div className="text-2xl font-extrabold text-amber-300 mt-1">{totalBurn.toLocaleString()}</div>
          <span className="text-[10px] text-slate-500">Active kcal</span>
        </div>
        <div className="crystal-card rounded-2xl p-4">
          <span className="text-[11px] text-slate-400">รอบขา / GCT เฉลี่ย</span>
          <div className="text-xl font-extrabold text-violet-300 mt-1">
            {avgCad || '—'} / {avgGct || '—'}
          </div>
          <span className="text-[10px] text-slate-500">spm / ms</span>
        </div>
        <div className="crystal-card rounded-2xl p-4 col-span-2 lg:col-span-1">
          <span className="text-[11px] text-slate-400">เรซ/เทรลสูงสุด</span>
          <div className="text-xl font-extrabold text-rose-300 mt-1">
            {maxRun && maxRun.distance > 0 ? `${maxRun.distance.toFixed(1)} km` : '—'}
          </div>
          <span className="text-[10px] text-slate-500 truncate block">
            {maxRun && maxRun.distance > 0 ? `+${maxRun.elevation.toLocaleString()}m • ${maxRun.date}` : '—'}
          </span>
        </div>
      </div>

      {(availableDates.length > 0 || selectedDateIso !== null) && (
        <div className="crystal-card rounded-2xl p-3.5 space-y-3" data-testid="workout-date-selector">
          <div className="flex flex-wrap items-center justify-between gap-2.5">
            <div className="flex items-center gap-2 text-xs font-bold text-white">
              <Calendar className="w-4 h-4 text-sky-300 shrink-0" aria-hidden="true" />
              <span>เลือกวันที่ดูกิจกรรม</span>
              {selectedDateIso && (
                <span className="px-2 py-0.5 rounded-full text-[10px] font-semibold bg-sky-400/15 text-sky-300 border border-sky-400/30">
                  {formatThaiShortDate(selectedDateIso)} ({selectedDayWorkouts.length} กิจกรรม)
                </span>
              )}
            </div>
            <div className="flex items-center gap-2">
              <input
                type="date"
                aria-label="เลือกวันที่กิจกรรม"
                value={selectedDateIso ?? ''}
                onChange={(e) => setSelectedDateIso(e.target.value || null)}
                className="crystal-well rounded-lg px-2.5 py-1 text-xs text-slate-200 border border-slate-500/25 cursor-pointer"
              />
              {selectedDateIso && (
                <button
                  type="button"
                  onClick={() => setSelectedDateIso(null)}
                  className="crystal-btn-ghost rounded-lg px-2.5 py-1 text-[11px] font-semibold cursor-pointer"
                >
                  ทุกวัน
                </button>
              )}
            </div>
          </div>

          <div className="flex items-center gap-1.5 overflow-x-auto pb-1">
            <button
              type="button"
              onClick={() => setSelectedDateIso(null)}
              className={`shrink-0 px-3 py-1.5 rounded-xl text-xs cursor-pointer transition ${
                selectedDateIso === null
                  ? 'font-bold bg-sky-400/20 text-sky-300 border border-sky-400/40'
                  : 'font-semibold crystal-btn-ghost'
              }`}
            >
              ทุกวัน
            </button>
            {availableDates.slice(0, 14).map((d) => {
              const isSelected = selectedDateIso === d.dateIso;
              return (
                <button
                  key={d.dateIso}
                  type="button"
                  onClick={() => setSelectedDateIso(d.dateIso)}
                  className={`shrink-0 px-3 py-1.5 rounded-xl text-xs cursor-pointer transition tabular-nums ${
                    isSelected
                      ? 'font-bold bg-sky-400/20 text-sky-300 border border-sky-400/40'
                      : 'font-semibold crystal-btn-ghost'
                  }`}
                >
                  {d.shortLabel} ({d.workoutCount})
                </button>
              );
            })}
          </div>

          {selectedDateIso && (
            <div className="pt-1 border-t border-slate-500/15">
              {selectedDayWorkouts.length === 0 ? (
                <p className="text-xs text-slate-400 py-1">ไม่พบบันทึกกิจกรรมในชีตของวันที่เลือก</p>
              ) : (
                <div className="grid grid-cols-1 md:grid-cols-2 gap-2.5">
                  {selectedDayWorkouts.map((w, idx) => {
                    const curveKey = findMatchingCurveKey(w, cachedCurves);
                    const metaBits: string[] = [];
                    if (w.distance > 0) metaBits.push(`${w.distance.toFixed(2)} km`);
                    if (w.duration) metaBits.push(w.duration);
                    if (w.pace && w.pace !== '-') metaBits.push(`เพซ ${w.pace}`);
                    if (w.elevation > 0) metaBits.push(`+${w.elevation}m`);
                    if (w.avgHr > 0) metaBits.push(`HR ${w.avgHr}${w.maxHr > 0 ? `/${w.maxHr}` : ''}`);
                    if (w.cadence > 0) metaBits.push(`${w.cadence} spm`);
                    return (
                      <div
                        key={`day-${w.fullDateTime}-${w.type}-${idx}`}
                        className="crystal-well rounded-xl p-3 flex flex-col gap-1.5"
                      >
                        <div className="flex items-center justify-between gap-2">
                          <div className="flex items-center gap-2 min-w-0">
                            <span className="px-2 py-0.5 rounded-full bg-sky-400/15 text-sky-300 border border-sky-400/30 text-[10px] font-bold truncate">
                              {w.type}
                            </span>
                            {curveKey && (
                              <button
                                type="button"
                                onClick={() => setRequestedCurve({ key: curveKey, nonce: Date.now() })}
                                className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full bg-emerald-500/15 text-emerald-300 border border-emerald-400/30 text-[10px] font-bold cursor-pointer"
                              >
                                <Activity className="w-2.5 h-2.5" aria-hidden="true" />
                                เปิดกราฟ
                              </button>
                            )}
                          </div>
                          <span className="text-xs font-bold text-emerald-300 tabular-nums shrink-0">
                            {w.calories.toLocaleString()} kcal
                          </span>
                        </div>
                        <p className="text-[11px] text-slate-200 tabular-nums">{metaBits.join(' • ') || w.fullDateTime || w.date}</p>
                        {w.notes && w.notes !== '-' && (
                          <p className="text-[10px] text-slate-400 truncate" title={w.notes}>
                            {w.notes}
                          </p>
                        )}
                      </div>
                    );
                  })}
                </div>
              )}
            </div>
          )}
        </div>
      )}

      <WorkoutCurvePanel
        onGoogleSignIn={onGoogleSignIn}
        onOpenSettings={onOpenSettings}
        onToast={onToast}
        requested={requestedCurve}
        onCacheChanged={refreshChips}
        selectedDateIso={selectedDateIso}
        onSelectDateIso={setSelectedDateIso}
        workoutData={workoutData}
        sleepData={sleepData}
        nutritionData={nutritionData}
        bodycompData={bodycompData}
      />

      <div className="crystal-card rounded-3xl p-5">
        <div className="mb-3">
          <h3 className="text-sm font-bold text-white">กราฟระยะทาง &amp; ความชัน (15 เซสชันวิ่งล่าสุด)</h3>
          <p className="text-[11px] text-slate-400">เทียบระยะทาง (km) กับความชันสะสม Elevation Gain (m)</p>
        </div>
        <div className="crystal-well rounded-2xl p-3 h-64">
          <ResponsiveContainer width="100%" height="100%">
            <ComposedChart data={runSeries} margin={{ top: 8, right: 6, left: -10, bottom: 0 }}>
              <CartesianGrid stroke={CRYSTAL_GRID_STROKE} vertical={false} />
              <XAxis dataKey="label" tick={CRYSTAL_AXIS_TICK} axisLine={false} tickLine={false} />
              <YAxis
                yAxisId="left"
                tick={{ fill: '#38BDF8', fontSize: 11 }}
                axisLine={false}
                tickLine={false}
                tickFormatter={(v) => `${v}km`}
              />
              <YAxis
                yAxisId="right"
                orientation="right"
                tick={{ fill: '#34D399', fontSize: 11 }}
                axisLine={false}
                tickLine={false}
                tickFormatter={(v) => `+${v}m`}
              />
              <Tooltip contentStyle={CRYSTAL_TOOLTIP_STYLE} />
              <Legend wrapperStyle={{ fontSize: 11, color: '#94A3B8' }} />
              <Bar yAxisId="left" dataKey="distance" name="ระยะทาง (km)" fill="rgba(56, 189, 248, 0.72)" radius={[6, 6, 0, 0]} />
              <Line
                yAxisId="right"
                type="monotone"
                dataKey="elevation"
                name="Elevation D+ (m)"
                stroke="#34D399"
                strokeWidth={2}
                dot={{ r: 4, fill: '#34D399' }}
              />
            </ComposedChart>
          </ResponsiveContainer>
        </div>
      </div>

      <div className="crystal-card rounded-3xl overflow-hidden">
        <div className="overflow-x-auto max-h-[520px]">
          <table className="w-full text-left border-collapse crystal-table text-xs tabular-nums">
            <thead className="text-[11px] uppercase tracking-wider text-slate-400">
              <tr>
                <th className="p-3.5">วัน / เวลา</th>
                <th className="p-3.5">ประเภท</th>
                <th className="p-3.5">ระยะทาง</th>
                <th className="p-3.5">เวลา</th>
                <th className="p-3.5">เพซ</th>
                <th className="p-3.5">เผาผลาญ</th>
                <th className="p-3.5">ความชัน (+ / -)</th>
                <th className="p-3.5">HR (เฉลี่ย/สูงสุด)</th>
                <th className="p-3.5">Running Dynamics</th>
                <th className="p-3.5">Training Effect / ฟื้นตัว</th>
                <th className="p-3.5">หมายเหตุ</th>
              </tr>
            </thead>
            <tbody>
              {displayedWorkouts.length === 0 ? (
                <tr>
                  <td colSpan={11} className="p-8 text-center text-slate-500">
                    {selectedDateIso ? (
                      <span className="inline-flex items-center gap-2">
                        <span>ไม่พบกิจกรรมในวันที่ {formatThaiShortDate(selectedDateIso)}</span>
                        <button
                          type="button"
                          onClick={() => setSelectedDateIso(null)}
                          className="underline text-sky-300 cursor-pointer"
                        >
                          แสดงทุกวัน
                        </button>
                      </span>
                    ) : (
                      'ไม่มีข้อมูลในหมวดนี้'
                    )}
                  </td>
                </tr>
              ) : (
                displayedWorkouts.slice(0, 50).map((w, idx) => {
                  const dynParts: string[] = [];
                  if (w.cadence > 0) dynParts.push(`${w.cadence} spm`);
                  if (w.gctMs > 0) dynParts.push(`GCT ${w.gctMs}ms`);
                  if (w.vertOscCm > 0) dynParts.push(`VO ${w.vertOscCm}cm`);
                  if (w.strideCm > 0) dynParts.push(`Str ${w.strideCm}cm`);
                  if (w.powerW > 0) dynParts.push(`${w.powerW}W`);

                  const teStr = [
                    w.trainingEffect && w.trainingEffect !== '-' ? w.trainingEffect : '',
                    w.recoveryHrs > 0 ? `Rec ${w.recoveryHrs}h` : '',
                  ]
                    .filter(Boolean)
                    .join(' • ');
                  const elevStr =
                    w.elevation > 0
                      ? `+${w.elevation.toLocaleString()}m${w.elevationLoss > 0 ? ` / -${w.elevationLoss.toLocaleString()}m` : ''}`
                      : '—';
                  const hrStr = w.avgHr > 0 ? `${w.avgHr}${w.maxHr > 0 ? ` / ${w.maxHr}` : ''} bpm` : '—';

                  const curveKey = findMatchingCurveKey(w, cachedCurves);

                  return (
                    <tr key={`${w.fullDateTime}-${w.type}-${idx}`}>
                      <td className="p-3.5 text-slate-400 font-mono whitespace-nowrap">{w.fullDateTime || w.date}</td>
                      <td className="p-3.5 whitespace-nowrap">
                        <span className="px-2 py-0.5 rounded-full bg-sky-400/12 text-sky-300 border border-sky-400/25 text-[10px] font-bold">
                          {w.type}
                        </span>
                        {curveKey && (
                          <button
                            type="button"
                            onClick={() => setRequestedCurve({ key: curveKey, nonce: Date.now() })}
                            className="ml-1.5 inline-flex items-center gap-1 px-2 py-0.5 rounded-full bg-emerald-500/15 text-emerald-300 border border-emerald-400/30 text-[10px] font-bold cursor-pointer"
                            title="เปิดกราฟ Telemetry ของเซสชันนี้"
                          >
                            <Activity className="w-2.5 h-2.5" aria-hidden="true" />
                            มีกราฟ
                          </button>
                        )}
                      </td>
                      <td className="p-3.5 text-sky-300 font-bold font-mono whitespace-nowrap">
                        {w.distance > 0 ? `${w.distance.toFixed(2)} km` : '—'}
                      </td>
                      <td className="p-3.5 text-slate-200 font-mono whitespace-nowrap">{w.duration || '—'}</td>
                      <td className="p-3.5 text-amber-300 font-mono whitespace-nowrap">
                        {w.pace && w.pace !== '-' ? w.pace : '—'}
                      </td>
                      <td className="p-3.5 text-emerald-300 font-bold font-mono whitespace-nowrap">
                        {w.calories.toLocaleString()} kcal
                      </td>
                      <td className="p-3.5 text-slate-300 font-mono whitespace-nowrap">{elevStr}</td>
                      <td className="p-3.5 text-rose-300 font-mono whitespace-nowrap">{hrStr}</td>
                      <td className="p-3.5 text-violet-300 font-mono text-[11px] whitespace-nowrap">
                        {dynParts.join(' • ') || '—'}
                      </td>
                      <td className="p-3.5 text-slate-300 text-[11px] whitespace-nowrap">{teStr || '—'}</td>
                      <td className="p-3.5 text-slate-400 max-w-xs truncate" title={w.notes}>
                        {w.notes && w.notes !== '-' ? w.notes : '—'}
                      </td>
                    </tr>
                  );
                })
              )}
            </tbody>
          </table>
        </div>
      </div>
    </section>
  );
}
