import { motion } from 'motion/react';
import {
  Activity,
  ArrowRight,
  BarChart3,
  BedDouble,
  Cloud,
  Dumbbell,
  Footprints,
  Plus,
  RefreshCw,
  Scale,
  ShieldAlert,
  ShieldCheck,
  TrendingUp,
} from 'lucide-react';
import {
  Bar,
  CartesianGrid,
  ComposedChart,
  Legend,
  Line,
  ReferenceLine,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';
import type { AllTelemetryState, PeriodContext, WorkspaceView } from '../../types/health';
import { NEAT_KCAL, PROTEIN_TARGET_G } from '../../utils/constants';
import { formatMacroNum, toIsoDate } from '../../utils/format';
import { computePeriodAggregate, computeSingleDayEnergy, getActiveBmr } from '../../utils/telemetry';
import { calculateAdaptiveTdee, calculateRecoveryReadiness } from '../../utils/bioPerformance';
import { CRYSTAL_AXIS_TICK, CRYSTAL_GRID_STROKE, CRYSTAL_TOOLTIP_STYLE } from '../chartTheme';
import { AnimatedNumber, BENTO_SPRING, SegmentedProgressBar } from '../motion/MotionPrimitives';

interface OverviewViewProps {
  ctx: PeriodContext;
  dates: string[];
  selectedDate: string;
  telemetry: AllTelemetryState;
  onSwitchWorkspace: (view: WorkspaceView) => void;
  onOpenAddMeal?: () => void;
  onSyncDrive?: () => void;
  isSyncing?: boolean;
  onOpenIceCard?: () => void;
}

export function OverviewView({
  ctx,
  dates,
  selectedDate,
  telemetry,
  onSwitchWorkspace,
  onOpenAddMeal,
  onSyncDrive,
  isSyncing = false,
  onOpenIceCard,
}: OverviewViewProps) {
  const agg = computePeriodAggregate(ctx.dates, telemetry);
  const { bmr, source: bmrSource } = getActiveBmr(telemetry.bodycompData);
  const isMulti = ctx.mode !== 'day';

  const latestBody =
    telemetry.bodycompData.find((b) => ctx.dates.includes(b.date)) ||
    telemetry.bodycompData[0] ||
    null;
  const latestAptScan = telemetry.bodycompData.find((b) => b.apt > 0) || latestBody;

  const netBalance = agg.calDeficit; // calIn - calOut
  const remainingBudget = agg.calOut - agg.calIn; // positive = remaining quota under TDEE
  const threshold = 150 * Math.max(1, agg.daysCount);
  const intakeRatioPct = agg.calOut > 0 ? Math.min(100, Math.round((agg.calIn / agg.calOut) * 100)) : 0;

  const netTone =
    netBalance < -threshold
      ? {
          valClass: 'text-3xl sm:text-4xl font-extrabold tracking-tight text-emerald-600 dark:text-emerald-400',
          barClass: 'bg-emerald-600 dark:bg-emerald-500',
          badgeText: 'Calorie Deficit (ลดไขมัน)',
          badgeClass:
            'text-[11px] font-bold px-2.5 py-0.5 rounded-full bg-emerald-50 dark:bg-emerald-950/60 text-emerald-700 dark:text-emerald-300 border border-emerald-200 dark:border-emerald-800',
        }
      : netBalance > threshold
        ? {
            valClass: 'text-3xl sm:text-4xl font-extrabold tracking-tight text-rose-600 dark:text-rose-400',
            barClass: 'bg-rose-500',
            badgeText: 'Calorie Surplus (เกิน TDEE)',
            badgeClass:
              'text-[11px] font-bold px-2.5 py-0.5 rounded-full bg-rose-50 dark:bg-rose-950/60 text-rose-700 dark:text-rose-300 border border-rose-200 dark:border-rose-800',
          }
        : {
            valClass: 'text-3xl sm:text-4xl font-extrabold tracking-tight text-slate-900 dark:text-slate-100',
            barClass: 'bg-emerald-600 dark:bg-emerald-500',
            badgeText: 'Maintenance (สมดุล TDEE)',
            badgeClass:
              'text-[11px] font-bold px-2.5 py-0.5 rounded-full bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300 border border-slate-200 dark:border-slate-700',
          };

  const displayProtein = isMulti ? agg.avgProtein : agg.protein;
  const proteinPct = Math.min(100, Math.round((displayProtein / PROTEIN_TARGET_G) * 100));
  const proteinGapNum = Math.max(0, PROTEIN_TARGET_G - displayProtein);
  const proteinGap = formatMacroNum(proteinGapNum);
  const isProteinMet = proteinGapNum <= 0.5;

  const latestWk = telemetry.workoutData[0];
  const latestSl = telemetry.sleepData[0];
  const topLift = [...telemetry.gymData].sort((a, b) => b.topWeight - a.topWeight)[0];

  let chartDates: string[];
  if (ctx.mode === 'day') {
    const idx = dates.indexOf(selectedDate);
    const startIdx = idx >= 0 ? idx : 0;
    chartDates = dates.slice(startIdx, startIdx + 7).reverse();
  } else {
    chartDates = [...ctx.dates].sort((a, b) => toIsoDate(a).localeCompare(toIsoDate(b)));
  }

  const chartRows = chartDates.map((d) => {
    const r = computeSingleDayEnergy(d, telemetry);
    return {
      label: r.date.slice(0, 5),
      protein: r.protein,
      carbs: r.carbs,
      fat: r.fat,
      calIn: r.calIn,
      calOut: r.calOut,
      calDeficit: r.calDeficit,
    };
  });

  const fatSign = agg.estFatKg > 0 ? '+' : '';
  const singleWorkoutTitle = agg.dailyRows[0]?.workoutTitle || 'วันพักฟื้น';

  return (
    <section className="space-y-4">
      {/* 1-Tap Manual Quick Action Strip */}
      <div
        aria-label="ทางลัดใช้งานด่วนประจำวัน"
        className="grid grid-cols-2 lg:grid-cols-4 gap-2.5"
      >
        <button
          type="button"
          onClick={() => (onOpenAddMeal ? onOpenAddMeal() : onSwitchWorkspace('nutrition'))}
          className="min-h-11 px-3.5 py-2.5 rounded-2xl bg-[var(--cta-primary-bg)] hover:bg-[var(--cta-primary-hover)] text-[var(--cta-primary-text)] text-xs sm:text-sm font-bold shadow-sm flex items-center justify-center gap-2 transition-colors cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500"
        >
          <Plus className="w-4 h-4 shrink-0" />
          <span className="truncate">+ บันทึกมื้ออาหาร</span>
        </button>

        <button
          type="button"
          onClick={() => onSwitchWorkspace('workout')}
          className="bento-card-surface min-h-11 px-3.5 py-2.5 rounded-2xl hover:bg-slate-50 dark:hover:bg-slate-800 text-slate-800 dark:text-slate-100 text-xs sm:text-sm font-semibold shadow-2xs flex items-center justify-center gap-2 transition-colors cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500"
        >
          <Footprints className="w-4 h-4 text-emerald-600 dark:text-emerald-400 shrink-0" />
          <span className="truncate">ซิงค์กราฟวิ่ง (.fit/.tcx)</span>
        </button>

        <button
          type="button"
          disabled={isSyncing}
          onClick={() => onSyncDrive?.()}
          className="bento-card-surface min-h-11 px-3.5 py-2.5 rounded-2xl hover:bg-slate-50 dark:hover:bg-slate-800 text-slate-800 dark:text-slate-100 text-xs sm:text-sm font-semibold shadow-2xs flex items-center justify-center gap-2 transition-colors cursor-pointer disabled:opacity-60 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500"
        >
          {isSyncing ? (
            <RefreshCw className="w-4 h-4 text-emerald-600 dark:text-emerald-400 animate-spin shrink-0" />
          ) : (
            <Cloud className="w-4 h-4 text-emerald-600 dark:text-emerald-400 shrink-0" />
          )}
          <span className="truncate">{isSyncing ? 'กำลังซิงค์...' : 'ซิงค์ Google Drive'}</span>
        </button>

        <button
          type="button"
          onClick={() => (onOpenIceCard ? onOpenIceCard() : onSwitchWorkspace('medical'))}
          className="bento-card-surface min-h-11 px-3.5 py-2.5 rounded-2xl hover:bg-rose-50/60 dark:hover:bg-rose-950/30 text-slate-800 dark:text-slate-100 text-xs sm:text-sm font-semibold shadow-2xs flex items-center justify-center gap-2 transition-colors cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500"
        >
          <ShieldAlert className="w-4 h-4 text-rose-600 dark:text-rose-400 shrink-0" />
          <span className="truncate">บัตรฉุกเฉิน ICE</span>
        </button>
      </div>

      {/* Active Period Context Ribbon */}
      <div className="crystal-card rounded-2xl px-4 py-2.5 flex flex-wrap items-center justify-between gap-2 text-xs">
        <div className="flex items-center gap-2 flex-wrap">
          <span className="w-2 h-2 rounded-full bg-emerald-500" />
          <span className="font-bold text-slate-900 dark:text-slate-100">
            {ctx.modeLabel} &bull; {ctx.title}
          </span>
          <span className="text-[11px] font-semibold px-2.5 py-0.5 rounded-full bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300 border border-slate-200 dark:border-slate-700 tabular-nums">
            {agg.daysCount} วันที่มีบันทึก ({agg.mealsCount} มื้อ)
          </span>
        </div>
        <span
          className={`text-[11px] font-semibold tabular-nums ${
            agg.calDeficit <= 0 ? 'text-emerald-600 dark:text-emerald-400' : 'text-amber-600 dark:text-amber-400'
          }`}
        >
          คาดการณ์เปลี่ยนแปลงไขมัน: {fatSign}
          {agg.estFatKg} kg ({agg.calDeficit <= 0 ? 'ลดไขมัน' : 'สะสมพลังงาน'})
        </span>
      </div>

      {/* PRIMARY DUAL-HERO: (1) Mint Net Calories & Remaining TDEE Budget + (2) Peach Protein Target */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
        {/* Hero 1: Mint Bento Net Calories / Remaining Budget */}
        <motion.div
          initial={{ opacity: 0, y: 10 }}
          animate={{ opacity: 1, y: 0 }}
          transition={BENTO_SPRING}
          className="bento-mint lg:col-span-7 rounded-[28px] p-5 sm:p-6 flex flex-col justify-between gap-4 shadow-sm"
        >
          <div className="flex items-start justify-between gap-3 flex-wrap">
            <div className="space-y-1">
              <div className="flex items-center gap-2">
                <span className="w-8 h-8 rounded-xl bg-[var(--bento-mint-pill)] flex items-center justify-center text-[var(--bento-mint-text)]">
                  <Scale className="w-4 h-4" />
                </span>
                <span className="text-xs font-bold uppercase tracking-wide text-[var(--bento-mint-muted)]">
                  สมดุลแคลอรี่ &amp; งบคงเหลือ (Intake vs TDEE)
                </span>
              </div>
              <div className="flex items-baseline gap-2 flex-wrap pt-1 tabular-nums">
                <span className="text-3xl sm:text-4xl font-extrabold tracking-tight text-[var(--bento-mint-text)]">
                  <AnimatedNumber
                    value={Math.abs(remainingBudget)}
                    format={(n) =>
                      remainingBudget >= 0
                        ? `เหลือ ${Math.round(n).toLocaleString()}`
                        : `เกิน +${Math.round(n).toLocaleString()}`
                    }
                  />
                </span>
                <span className="text-sm font-semibold text-[var(--bento-mint-muted)]">
                  kcal (สุทธิ {(netBalance > 0 ? '+' : '') + netBalance.toLocaleString()} kcal)
                </span>
              </div>
            </div>
            <span className={netTone.badgeClass}>{netTone.badgeText}</span>
          </div>

          <div className="space-y-2">
            <div className="flex items-center justify-between text-xs tabular-nums">
              <span className="font-semibold text-[var(--bento-mint-text)]">
                รับเข้า (Cal In): <strong className="font-bold">{agg.calIn.toLocaleString()}</strong> kcal
                {isMulti ? ` (เฉลี่ย ${agg.avgCalIn.toLocaleString()}/วัน)` : ''}
              </span>
              <span className="font-semibold text-[var(--bento-mint-muted)]">
                เผาผลาญ TDEE: <strong className="font-bold">{agg.calOut.toLocaleString()}</strong> kcal ({intakeRatioPct}%)
              </span>
            </div>
            <div className="w-full h-3 rounded-full bg-black/10 dark:bg-white/15 overflow-hidden">
              <motion.div
                initial={{ width: 0 }}
                animate={{ width: `${intakeRatioPct}%` }}
                transition={BENTO_SPRING}
                className={`h-full rounded-full ${netTone.barClass}`}
              />
            </div>
            <p className="text-[11px] text-[var(--bento-mint-muted)] tabular-nums">
              {isMulti
                ? `TDEE รวม ${agg.daysCount} วัน = BMR ${bmr} (${bmrSource}) × ${agg.daysCount} + NEAT + TEF ${agg.tef.toLocaleString()} + Active ${agg.activeBurn.toLocaleString()} kcal`
                : `TDEE วันนี้ = BMR ${bmr} (${bmrSource}) + NEAT ${NEAT_KCAL} + TEF ${agg.tef} + Active ${agg.activeBurn.toLocaleString()} kcal (${singleWorkoutTitle.slice(0, 28)})`}
            </p>
          </div>

          {/* Quiet Demoted Secondary Macros & Micronutrients */}
          <div className="pt-3 border-t border-black/10 dark:border-white/15 flex items-center justify-between gap-2 flex-wrap text-[11px] text-[var(--bento-mint-muted)] tabular-nums">
            <span>
              {isMulti
                ? `สารอาหารรองเฉลี่ย/วัน: คาร์บ ${agg.avgCarbs}g • ไขมัน ${agg.avgFat}g • น้ำตาล ${agg.avgSugar}g • ไฟเบอร์ ${agg.avgFiber}g • โซเดียม ${agg.avgSodium.toLocaleString()} mg`
                : `สารอาหารรองวันนี้: คาร์บ ${agg.carbs}g • ไขมัน ${agg.fat}g • น้ำตาล ${agg.sugar}g • ไฟเบอร์ ${agg.fiber}g • โซเดียม ${agg.sodium.toLocaleString()} mg`}
            </span>
          </div>
        </motion.div>

        {/* Hero 2: Peach Bento Protein Target Progress */}
        <motion.div
          initial={{ opacity: 0, y: 10 }}
          animate={{ opacity: 1, y: 0 }}
          transition={{ ...BENTO_SPRING, delay: 0.05 }}
          className="bento-peach lg:col-span-5 rounded-[28px] p-5 sm:p-6 flex flex-col justify-between gap-4 shadow-sm"
        >
          <div className="flex items-start justify-between gap-2">
            <div className="flex items-center gap-2">
              <span className="w-8 h-8 rounded-xl bg-[var(--bento-peach-pill)] flex items-center justify-center text-[var(--bento-peach-text)]">
                <ShieldCheck className="w-4 h-4" />
              </span>
              <div>
                <h2 className="text-xs font-bold uppercase tracking-wide text-[var(--bento-peach-text)]">
                  เป้าหมายโปรตีนหลัก ({PROTEIN_TARGET_G} g/วัน)
                </h2>
                <p className="text-[11px] text-[var(--bento-peach-muted)]">รักษามวลกล้ามเนื้อและอัตราเผาผลาญ</p>
              </div>
            </div>
            <span className="text-xs font-bold px-2.5 py-0.5 rounded-full tabular-nums bg-[var(--bento-peach-pill)] text-[var(--bento-peach-text)]">
              {proteinPct}%
            </span>
          </div>

          <div className="space-y-3">
            <div className="flex items-baseline gap-2 tabular-nums">
              <span className="text-3xl sm:text-4xl font-extrabold tracking-tight text-[var(--bento-peach-text)]">
                <AnimatedNumber value={displayProtein} format={(n) => `${Math.round(n)}`} />
              </span>
              <span className="text-sm font-semibold text-[var(--bento-peach-muted)]">
                / {PROTEIN_TARGET_G} g{isMulti ? ' (เฉลี่ย/วัน)' : ''}
              </span>
            </div>

            <SegmentedProgressBar
              percentage={proteinPct}
              segments={10}
              activeColorClass="bg-orange-600 dark:bg-orange-400"
              trackColorClass="bg-black/10 dark:bg-white/15"
              heightClass="h-3"
              ariaLabel={`ความคืบหน้าโปรตีน ${proteinPct}%`}
            />

            <p className="text-xs font-medium tabular-nums">
              {isMulti ? (
                <span className="text-[var(--bento-peach-text)]">
                  ถึงเป้า {agg.proteinGoalDays}/{agg.daysCount} วัน &bull; โปรตีนรวม {agg.protein.toLocaleString()} g
                </span>
              ) : isProteinMet ? (
                <span className="text-emerald-700 dark:text-emerald-300 font-semibold">
                  ครบเป้าหมายโปรตีน {PROTEIN_TARGET_G} g แล้ว
                </span>
              ) : (
                <span className="text-[var(--bento-peach-text)]">
                  ขาดโปรตีนอีก <strong className="font-extrabold">{proteinGap} g</strong> เพื่อให้ครบเป้าหมายวันนี้
                </span>
              )}
            </p>
          </div>

          <div className="pt-3 border-t border-black/10 dark:border-white/15 flex items-center justify-between">
            <span className="text-[11px] text-[var(--bento-peach-muted)] tabular-nums">
              บันทึกแล้ว {agg.mealsCount} มื้อ
            </span>
            <button
              type="button"
              onClick={() => onSwitchWorkspace('nutrition')}
              className="inline-flex items-center gap-1 text-xs font-bold text-[var(--bento-peach-text)] hover:underline cursor-pointer rounded-lg px-1.5 py-0.5 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-orange-500"
            >
              <span>ดูรายละเอียดมื้ออาหาร</span>
              <ArrowRight className="w-3.5 h-3.5" />
            </button>
          </div>
        </motion.div>
      </div>

      {/* Supporting Cross-Domain Telemetry Strip (Keyboard-Accessible Buttons) */}
      <div className="grid grid-cols-2 lg:grid-cols-4 gap-3">
        <button
          type="button"
          onClick={() => onSwitchWorkspace('bodycomp')}
          className="crystal-card rounded-2xl p-4 text-left flex flex-col justify-between gap-1.5 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500"
        >
          <div className="flex items-center justify-between gap-2 w-full">
            <span className="text-[11px] font-semibold text-slate-500 dark:text-slate-400">ร่างกาย &amp; APT</span>
            <Activity className="w-3.5 h-3.5 text-slate-400" />
          </div>
          <div className="text-lg font-bold text-slate-900 dark:text-slate-100 tabular-nums">
            {latestBody?.weight ? `${latestBody.weight.toFixed(1)} kg` : '—'}
          </div>
          <div className="text-[11px] text-slate-500 dark:text-slate-400 truncate tabular-nums w-full">
            SMM {(latestBody?.smm || 0).toFixed(1)}kg &bull; Fat {(latestBody?.fatPct || 0).toFixed(1)}%
            {latestAptScan?.apt ? ` • APT ${latestAptScan.apt.toFixed(1)}` : ''}
          </div>
        </button>

        <button
          type="button"
          onClick={() => onSwitchWorkspace('workout')}
          className="crystal-card rounded-2xl p-4 text-left flex flex-col justify-between gap-1.5 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500"
        >
          <div className="flex items-center justify-between gap-2 w-full">
            <span className="text-[11px] font-semibold text-slate-500 dark:text-slate-400">วิ่ง / คาร์ดิโอล่าสุด</span>
            <Footprints className="w-3.5 h-3.5 text-emerald-600 dark:text-emerald-400" />
          </div>
          <div className="text-lg font-bold text-slate-900 dark:text-slate-100 tabular-nums">
            {latestWk
              ? latestWk.distance > 0
                ? `${latestWk.distance.toFixed(1)} km`
                : `${latestWk.calories} kcal`
              : '—'}
          </div>
          <div className="text-[11px] text-slate-500 dark:text-slate-400 truncate tabular-nums w-full">
            {latestWk ? `${latestWk.type} • ${latestWk.date}` : 'ยังไม่มีบันทึก'}
          </div>
        </button>

        <button
          type="button"
          onClick={() => onSwitchWorkspace('sleep')}
          className="crystal-card rounded-2xl p-4 text-left flex flex-col justify-between gap-1.5 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500"
        >
          <div className="flex items-center justify-between gap-2 w-full">
            <span className="text-[11px] font-semibold text-slate-500 dark:text-slate-400">การนอน &amp; HRV</span>
            <BedDouble className="w-3.5 h-3.5 text-slate-400" />
          </div>
          <div className="text-lg font-bold text-slate-900 dark:text-slate-100 tabular-nums">
            {latestSl ? `Score ${latestSl.score}` : '—'}
          </div>
          <div className="text-[11px] text-slate-500 dark:text-slate-400 truncate tabular-nums w-full">
            {latestSl ? `HRV ${latestSl.avgHrv} ms • ${latestSl.totalSleep}` : 'ยังไม่มีบันทึก'}
          </div>
        </button>

        <button
          type="button"
          onClick={() => onSwitchWorkspace('gym')}
          className="crystal-card rounded-2xl p-4 text-left flex flex-col justify-between gap-1.5 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500"
        >
          <div className="flex items-center justify-between gap-2 w-full">
            <span className="text-[11px] font-semibold text-slate-500 dark:text-slate-400">สถิติเวทสูงสุด (PR)</span>
            <Dumbbell className="w-3.5 h-3.5 text-slate-400" />
          </div>
          <div className="text-lg font-bold text-slate-900 dark:text-slate-100 tabular-nums">
            {topLift ? `${topLift.topWeight} kg` : '—'}
          </div>
          <div className="text-[11px] text-slate-500 dark:text-slate-400 truncate w-full">
            {topLift ? topLift.exercise : 'ยังไม่มีบันทึก'}
          </div>
        </button>
      </div>

      {/* Bio-Performance Lab: Recovery Readiness & Adaptive TDEE */}
      {(() => {
        const latestDate = selectedDate || new Date().toISOString().slice(0, 10);
        const fallbackTdee =
          agg.daysCount > 0 && agg.calOut > 0 ? Math.round(agg.calOut / agg.daysCount) : 2100;
        const tdeeRes = calculateAdaptiveTdee({
          nutritionData: telemetry.nutritionData,
          bodycompData: telemetry.bodycompData,
          fallbackTdee,
        });
        const readiness = calculateRecoveryReadiness({
          sleepData: telemetry.sleepData,
          workoutData: telemetry.workoutData,
          nutritionData: telemetry.nutritionData,
          bodycompData: telemetry.bodycompData,
          targetDate: latestDate,
        });

        const confLabelMap = {
          high: 'แม่นยำสูง',
          medium: 'กำลังปรับจูน',
          low: 'ข้อมูลเบื้องต้น',
          insufficient: 'รอข้อมูลเพิ่ม',
        } as const;

        return (
          <div className="crystal-card rounded-3xl p-5 grid grid-cols-1 lg:grid-cols-2 gap-4">
            <div className="crystal-well rounded-2xl p-4 space-y-2.5">
              <div className="flex items-center justify-between gap-2 flex-wrap">
                <div>
                  <h3 className="text-sm font-bold text-slate-900 dark:text-slate-100">
                    ความพร้อมร่างกายวันนี้
                  </h3>
                  <p className="text-[11px] text-slate-500 dark:text-slate-400">
                    {readiness.labelTh}
                  </p>
                </div>
                <span
                  className={`text-2xl font-extrabold tabular-nums ${
                    readiness.zone === 'ready'
                      ? 'text-emerald-600 dark:text-emerald-400'
                      : readiness.zone === 'moderate'
                        ? 'text-amber-600 dark:text-amber-400'
                        : 'text-rose-600 dark:text-rose-400'
                  }`}
                >
                  {readiness.score}
                  <span className="text-xs font-semibold text-slate-400">/100</span>
                </span>
              </div>
              <p className="text-[11px] text-slate-600 dark:text-slate-300 leading-snug">
                {readiness.actionTh}
              </p>
              <details className="pt-1">
                <summary className="cursor-pointer text-[11px] font-semibold text-emerald-700 dark:text-emerald-400 select-none">
                  ดูรายละเอียดคะแนน 4 ด้าน
                </summary>
                <div className="grid grid-cols-2 gap-2 text-[11px] mt-2">
                  {readiness.factors.map((f) => (
                    <div
                      key={f.label}
                      className="rounded-xl bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800 px-2.5 py-2"
                    >
                      <div className="flex items-center justify-between gap-1 text-slate-500 dark:text-slate-400">
                        <span className="truncate">{f.label}</span>
                        <span className="font-bold tabular-nums text-slate-700 dark:text-slate-200">
                          {f.score}/{f.maxScore}
                        </span>
                      </div>
                      <div
                        className={`font-semibold truncate mt-0.5 ${
                          f.tone === 'good'
                            ? 'text-emerald-600 dark:text-emerald-400'
                            : f.tone === 'warn'
                              ? 'text-amber-600 dark:text-amber-400'
                              : 'text-rose-600 dark:text-rose-400'
                        }`}
                      >
                        {f.value}
                      </div>
                    </div>
                  ))}
                </div>
              </details>
            </div>

            <div className="crystal-well rounded-2xl p-4 flex flex-col justify-between gap-2.5">
              <div className="space-y-1.5">
                <div className="flex items-center justify-between gap-2 flex-wrap">
                  <div>
                    <h3 className="text-sm font-bold text-slate-900 dark:text-slate-100">
                      พลังงานที่ใช้จริงต่อวัน (TDEE)
                    </h3>
                    <p className="text-[11px] text-slate-500 dark:text-slate-400">
                      คำนวณจากน้ำหนักจริงเทียบอาหาร 21 วันล่าสุด
                    </p>
                  </div>
                  <span className="text-[10px] font-bold px-2 py-0.5 rounded-full bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300 border border-slate-200 dark:border-slate-700">
                    {confLabelMap[tdeeRes.confidence]}
                  </span>
                </div>
                <div className="flex items-baseline gap-2 pt-1">
                  <span className="text-3xl font-extrabold tabular-nums text-emerald-600 dark:text-emerald-400">
                    {tdeeRes.adaptiveTdee.toLocaleString()}
                  </span>
                  <span className="text-xs text-slate-500 dark:text-slate-400">kcal/วัน</span>
                  {tdeeRes.deltaVsTheoretical !== 0 && (
                    <span
                      className={`text-xs font-bold tabular-nums ${
                        tdeeRes.deltaVsTheoretical > 0 ? 'text-emerald-600' : 'text-amber-600'
                      }`}
                    >
                      {tdeeRes.deltaVsTheoretical > 0 ? '+' : ''}
                      {tdeeRes.deltaVsTheoretical} เทียบสูตร
                    </span>
                  )}
                </div>
                <p className="text-[11px] text-slate-600 dark:text-slate-300 leading-snug">
                  {tdeeRes.recommendationTh}
                </p>
              </div>
              <details className="pt-1">
                <summary className="cursor-pointer text-[11px] font-semibold text-emerald-700 dark:text-emerald-400 select-none">
                  ดูรายละเอียดการคำนวณ
                </summary>
                <div className="grid grid-cols-3 gap-2 text-[11px] mt-2">
                  <div className="rounded-xl bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800 p-2 text-center">
                    <div className="text-slate-400">กินเฉลี่ย/วัน</div>
                    <div className="font-bold tabular-nums text-slate-800 dark:text-slate-100">
                      {tdeeRes.avgDailyIntakeKcal > 0 ? tdeeRes.avgDailyIntakeKcal.toLocaleString() : '-'}
                    </div>
                  </div>
                  <div className="rounded-xl bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800 p-2 text-center">
                    <div className="text-slate-400">น้ำหนักเปลี่ยน</div>
                    <div className="font-bold tabular-nums text-slate-800 dark:text-slate-100">
                      {tdeeRes.spanDays > 0
                        ? `${tdeeRes.weightDeltaKg > 0 ? '+' : ''}${tdeeRes.weightDeltaKg} kg`
                        : '-'}
                    </div>
                  </div>
                  <div className="rounded-xl bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800 p-2 text-center">
                    <div className="text-slate-400">ช่วงข้อมูล</div>
                    <div className="font-bold tabular-nums text-slate-800 dark:text-slate-100">
                      {tdeeRes.spanDays > 0 ? `${tdeeRes.spanDays} วัน` : '-'}
                    </div>
                  </div>
                </div>
              </details>
            </div>
          </div>
        );
      })()}

      {/* Dual Charts */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-5">
        <div className="crystal-card rounded-3xl p-5">
          <div className="flex items-center gap-2.5 mb-4">
            <span className="w-8 h-8 rounded-xl bg-emerald-50 dark:bg-emerald-950/60 border border-emerald-200 dark:border-emerald-800 flex items-center justify-center text-emerald-600 dark:text-emerald-400">
              <BarChart3 className="w-4 h-4" />
            </span>
            <div>
              <h3 className="text-sm font-bold text-slate-900 dark:text-slate-100">
                {ctx.mode === 'day'
                  ? `แนวโน้มโปรตีน & มาโคร 7 วัน (ถึง ${ctx.title})`
                  : `แนวโน้มโปรตีน & มาโคร${ctx.modeLabel} (${ctx.title})`}
              </h3>
              <p className="text-[11px] text-slate-500 dark:text-slate-400">
                โปรตีน (สีมรกต) เทียบเส้นเป้าหมาย {PROTEIN_TARGET_G}g/วัน
              </p>
            </div>
          </div>
          <div className="crystal-well rounded-2xl p-3 h-72">
            <ResponsiveContainer width="100%" height="100%">
              <ComposedChart data={chartRows} margin={{ top: 8, right: 8, left: -12, bottom: 0 }}>
                <CartesianGrid stroke={CRYSTAL_GRID_STROKE} vertical={false} />
                <XAxis dataKey="label" tick={CRYSTAL_AXIS_TICK} axisLine={false} tickLine={false} />
                <YAxis tick={CRYSTAL_AXIS_TICK} axisLine={false} tickLine={false} tickFormatter={(v) => `${v}g`} />
                <Tooltip contentStyle={CRYSTAL_TOOLTIP_STYLE} />
                <Legend wrapperStyle={{ fontSize: 11, color: '#94A3B8' }} />
                <Bar dataKey="protein" name="โปรตีน (g)" stackId="m" fill="rgba(16, 185, 129, 0.9)" radius={[0, 0, 0, 0]} />
                <Bar dataKey="carbs" name="คาร์บ (g)" stackId="m" fill="rgba(148, 163, 184, 0.55)" />
                <Bar dataKey="fat" name="ไขมัน (g)" stackId="m" fill="rgba(100, 116, 139, 0.45)" radius={[4, 4, 0, 0]} />
                <ReferenceLine
                  y={PROTEIN_TARGET_G}
                  stroke="#059669"
                  strokeDasharray="5 5"
                  strokeWidth={1.75}
                  label={{ value: `เป้า ${PROTEIN_TARGET_G}g`, fill: '#10b981', fontSize: 10, position: 'insideTopRight' }}
                />
              </ComposedChart>
            </ResponsiveContainer>
          </div>
        </div>

        <div className="crystal-card rounded-3xl p-5">
          <div className="flex items-center gap-2.5 mb-4">
            <span className="w-8 h-8 rounded-xl bg-emerald-50 dark:bg-emerald-950/60 border border-emerald-200 dark:border-emerald-800 flex items-center justify-center text-emerald-600 dark:text-emerald-400">
              <TrendingUp className="w-4 h-4" />
            </span>
            <div>
              <h3 className="text-sm font-bold text-slate-900 dark:text-slate-100">
                {ctx.mode === 'day'
                  ? 'แคลอรี่รับเข้า vs เผาผลาญ TDEE (7 วัน)'
                  : `แคลอรี่รับเข้า vs เผาผลาญ TDEE — ${ctx.title}`}
              </h3>
              <p className="text-[11px] text-slate-500 dark:text-slate-400">
                แกนซ้าย Cal In / TDEE เทียบแกนขวา Cal Deficit / สุทธิ
              </p>
            </div>
          </div>
          <div className="crystal-well rounded-2xl p-3 h-72">
            <ResponsiveContainer width="100%" height="100%">
              <ComposedChart data={chartRows} margin={{ top: 8, right: 4, left: -8, bottom: 0 }}>
                <CartesianGrid stroke={CRYSTAL_GRID_STROKE} vertical={false} />
                <XAxis dataKey="label" tick={CRYSTAL_AXIS_TICK} axisLine={false} tickLine={false} />
                <YAxis yAxisId="left" tick={CRYSTAL_AXIS_TICK} axisLine={false} tickLine={false} />
                <YAxis
                  yAxisId="right"
                  orientation="right"
                  tick={{ fill: '#10B981', fontSize: 11 }}
                  axisLine={false}
                  tickLine={false}
                  tickFormatter={(v) => (v > 0 ? `+${v}` : `${v}`)}
                />
                <Tooltip contentStyle={CRYSTAL_TOOLTIP_STYLE} />
                <Legend wrapperStyle={{ fontSize: 11, color: '#94A3B8' }} />
                <Bar yAxisId="left" dataKey="calIn" name="รับเข้า Cal In (kcal)" fill="rgba(16, 185, 129, 0.78)" radius={[4, 4, 0, 0]} />
                <Bar yAxisId="left" dataKey="calOut" name="เผาผลาญ TDEE (kcal)" fill="rgba(148, 163, 184, 0.55)" radius={[4, 4, 0, 0]} />
                <Line
                  yAxisId="right"
                  type="monotone"
                  dataKey="calDeficit"
                  name="แคลอรี่สุทธิ (Net)"
                  stroke="#059669"
                  strokeWidth={2.25}
                  dot={{ r: chartRows.length > 15 ? 2 : 4, fill: '#10B981' }}
                />
              </ComposedChart>
            </ResponsiveContainer>
          </div>
        </div>
      </div>
    </section>
  );
}
