import {
  Activity,
  BarChart3,
  Flame,
  Scale,
  ShieldCheck,
  TrendingUp,
  Utensils,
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
import { CRYSTAL_AXIS_TICK, CRYSTAL_GRID_STROKE, CRYSTAL_TOOLTIP_STYLE } from '../chartTheme';

interface OverviewViewProps {
  ctx: PeriodContext;
  dates: string[];
  selectedDate: string;
  telemetry: AllTelemetryState;
  onSwitchWorkspace: (view: WorkspaceView) => void;
}

export function OverviewView({
  ctx,
  dates,
  selectedDate,
  telemetry,
  onSwitchWorkspace,
}: OverviewViewProps) {
  const agg = computePeriodAggregate(ctx.dates, telemetry);
  const { bmr, source: bmrSource } = getActiveBmr(telemetry.bodycompData);
  const isMulti = ctx.mode !== 'day';

  const latestBody =
    telemetry.bodycompData.find((b) => ctx.dates.includes(b.date)) ||
    telemetry.bodycompData[0] ||
    null;
  const latestAptScan = telemetry.bodycompData.find((b) => b.apt > 0) || latestBody;

  const netBalance = agg.calDeficit;
  const threshold = 150 * Math.max(1, agg.daysCount);
  const netTone =
    netBalance < -threshold
      ? {
          valClass: 'text-3xl font-extrabold tracking-tight text-emerald-300',
          badgeText: 'Calorie Deficit',
          badgeClass:
            'text-[10px] font-bold px-2.5 py-0.5 rounded-full bg-emerald-400/15 text-emerald-300 border border-emerald-400/30',
        }
      : netBalance > threshold
        ? {
            valClass: 'text-3xl font-extrabold tracking-tight text-rose-400',
            badgeText: 'Calorie Surplus',
            badgeClass:
              'text-[10px] font-bold px-2.5 py-0.5 rounded-full bg-rose-400/15 text-rose-300 border border-rose-400/30',
          }
        : {
            valClass: 'text-3xl font-extrabold tracking-tight text-sky-300',
            badgeText: 'Maintenance',
            badgeClass:
              'text-[10px] font-bold px-2.5 py-0.5 rounded-full bg-sky-400/15 text-sky-300 border border-sky-400/30',
          };

  const displayProtein = isMulti ? agg.avgProtein : agg.protein;
  const proteinPct = Math.min(100, Math.round((displayProtein / PROTEIN_TARGET_G) * 100));
  const proteinGap = formatMacroNum(Math.max(0, PROTEIN_TARGET_G - displayProtein));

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
    <section className="space-y-5">
      {/* Active Period Context Ribbon */}
      <div className="crystal-card rounded-2xl px-4 py-2.5 flex flex-wrap items-center justify-between gap-2 text-xs">
        <div className="flex items-center gap-2 flex-wrap">
          <span className="w-2 h-2 rounded-full bg-sky-400 shadow-[0_0_8px_#38BDF8]" />
          <span className="font-bold text-white">
            {ctx.modeLabel} &bull; {ctx.title}
          </span>
          <span className="text-[10px] font-bold px-2 py-0.5 rounded-full bg-sky-400/15 text-sky-300 border border-sky-400/30">
            {agg.daysCount} วันที่มีบันทึก ({agg.mealsCount} มื้อ)
          </span>
        </div>
        <span
          className={`text-[11px] font-semibold tabular-nums ${
            agg.calDeficit <= 0 ? 'text-emerald-300' : 'text-amber-300'
          }`}
        >
          คาดการณ์เปลี่ยนแปลงไขมัน: {fatSign}
          {agg.estFatKg} kg ({agg.calDeficit <= 0 ? 'ลดไขมัน' : 'สะสมพลังงาน'})
        </span>
      </div>

      {/* 4 Executive KPI Cards */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
        <div className="crystal-card crystal-card-emerald rounded-3xl p-5 flex flex-col justify-between gap-3">
          <div className="flex items-center justify-between gap-2">
            <div className="flex items-center gap-2">
              <span className="w-8 h-8 rounded-xl bg-emerald-400/12 border border-emerald-400/30 flex items-center justify-center text-emerald-300">
                <Scale className="w-4 h-4" />
              </span>
              <span className="text-xs font-semibold text-slate-300">Cal Deficit / Net</span>
            </div>
            <span className={netTone.badgeClass}>{netTone.badgeText}</span>
          </div>
          <div>
            <div className="flex items-baseline gap-1.5 tabular-nums">
              <span className={netTone.valClass}>
                {(netBalance > 0 ? '+' : '') + netBalance.toLocaleString()}
              </span>
              <span className="text-xs text-slate-400 font-medium">kcal</span>
            </div>
            <p className="text-[11px] text-slate-400 mt-1 truncate">
              Cal In {agg.calIn.toLocaleString()} &minus; Cal Out {agg.calOut.toLocaleString()}
            </p>
            <p className="text-[10px] text-emerald-300/90 mt-0.5 truncate">
              {isMulti
                ? `เฉลี่ย ${agg.avgDeficit > 0 ? '+' : ''}${agg.avgDeficit.toLocaleString()} kcal/วัน • Est. ${fatSign}${agg.estFatKg} kg`
                : `ประมาณการไขมัน: ${fatSign}${agg.estFatKg} kg`}
            </p>
          </div>
        </div>

        <div
          className="crystal-card rounded-3xl p-5 flex flex-col justify-between gap-3 cursor-pointer"
          onClick={() => onSwitchWorkspace('nutrition')}
        >
          <div className="flex items-center justify-between gap-2">
            <div className="flex items-center gap-2">
              <span className="w-8 h-8 rounded-xl bg-sky-400/12 border border-sky-400/30 flex items-center justify-center text-sky-300">
                <Utensils className="w-4 h-4" />
              </span>
              <span className="text-xs font-semibold text-slate-300">Cal In (รับเข้า)</span>
            </div>
            <span className="text-[10px] font-bold px-2 py-0.5 rounded-full bg-sky-400/12 text-sky-300 border border-sky-400/25">
              {isMulti ? `เฉลี่ย ${agg.avgCalIn.toLocaleString()}/วัน` : 'Intake'}
            </span>
          </div>
          <div>
            <div className="flex items-baseline gap-1.5 tabular-nums">
              <span className="text-3xl font-extrabold tracking-tight text-sky-300">
                {agg.calIn.toLocaleString()}
              </span>
              <span className="text-xs text-slate-400 font-medium">kcal</span>
            </div>
            <p className="text-[11px] text-slate-300 mt-1 truncate">
              {isMulti
                ? `เฉลี่ย ${agg.avgProtein}P / ${agg.avgCarbs}C / ${agg.avgFat}F ต่อวัน`
                : `${agg.protein}P / ${agg.carbs}C / ${agg.fat}F`}
            </p>
            <p className="text-[10px] text-slate-500 mt-0.5 truncate">
              {isMulti
                ? `เฉลี่ย Sugar ${agg.avgSugar}g • Fiber ${agg.avgFiber}g • Na ${agg.avgSodium.toLocaleString()}mg/วัน`
                : `Sugar ${agg.sugar}g • Fiber ${agg.fiber}g • Na ${agg.sodium.toLocaleString()}mg`}
            </p>
          </div>
        </div>

        <div
          className="crystal-card crystal-card-champagne rounded-3xl p-5 flex flex-col justify-between gap-3 cursor-pointer"
          onClick={() => onSwitchWorkspace('workout')}
        >
          <div className="flex items-center justify-between gap-2">
            <div className="flex items-center gap-2">
              <span className="w-8 h-8 rounded-xl bg-amber-400/12 border border-amber-400/30 flex items-center justify-center text-amber-300">
                <Flame className="w-4 h-4" />
              </span>
              <span className="text-xs font-semibold text-slate-300">Cal Out (เผาผลาญ)</span>
            </div>
            <span className="text-[10px] font-bold px-2 py-0.5 rounded-full bg-amber-400/12 text-amber-300 border border-amber-400/25">
              {isMulti ? `เฉลี่ย ${agg.avgCalOut.toLocaleString()}/วัน` : `BMR ${bmr}`}
            </span>
          </div>
          <div>
            <div className="flex items-baseline gap-1.5 tabular-nums">
              <span className="text-3xl font-extrabold tracking-tight text-amber-300">
                {agg.calOut.toLocaleString()}
              </span>
              <span className="text-xs text-slate-400 font-medium">kcal</span>
            </div>
            <p className="text-[11px] text-slate-400 mt-1 truncate">
              {isMulti
                ? `BMR ${bmr} (${bmrSource}) × ${agg.daysCount} วัน + NEAT + TEF ${agg.tef.toLocaleString()}`
                : `BMR ${bmr} (${bmrSource}) + NEAT ${NEAT_KCAL} + TEF ${agg.tef}`}
            </p>
            <p className="text-[10px] text-emerald-300/90 mt-0.5 truncate">
              {isMulti
                ? `Active Burn รวม: ${agg.activeBurn.toLocaleString()} kcal (${agg.workoutsCount} เซสชัน)`
                : `Active: ${agg.activeBurn.toLocaleString()} kcal (${singleWorkoutTitle.slice(0, 28)})`}
            </p>
          </div>
        </div>

        <div
          className="crystal-card crystal-card-violet rounded-3xl p-5 flex flex-col justify-between gap-3 cursor-pointer"
          onClick={() => onSwitchWorkspace('bodycomp')}
        >
          <div className="flex items-center justify-between gap-2">
            <div className="flex items-center gap-2">
              <span className="w-8 h-8 rounded-xl bg-violet-400/12 border border-violet-400/30 flex items-center justify-center text-violet-300">
                <Activity className="w-4 h-4" />
              </span>
              <span className="text-xs font-semibold text-slate-300">ร่างกาย &amp; APT</span>
            </div>
            <span className="text-[10px] font-bold px-2 py-0.5 rounded-full bg-violet-400/12 text-violet-300 border border-violet-400/25">
              {latestBody?.source || 'Scale'}
            </span>
          </div>
          <div>
            <div className="flex items-baseline gap-1.5 tabular-nums">
              <span className="text-3xl font-extrabold tracking-tight text-white">
                {latestBody?.weight ? latestBody.weight.toFixed(1) : '—'}
              </span>
              <span className="text-xs text-slate-400 font-medium">kg</span>
            </div>
            <p className="text-[11px] text-slate-300 mt-1 truncate">
              SMM: {(latestBody?.smm || 0).toFixed(1)} kg | Fat: {(latestBody?.fatPct || 0).toFixed(1)}%
            </p>
            <p className="text-[10px] text-violet-300/90 mt-0.5 truncate">
              {latestAptScan?.apt ? `Pelvis APT: ${latestAptScan.apt.toFixed(1)} cm` : 'Pelvis APT: —'}
            </p>
          </div>
        </div>
      </div>

      {/* Protein Target + Cross-Domain Snapshot Strip */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
        <div className="lg:col-span-7 crystal-card rounded-3xl p-5 flex flex-col justify-between gap-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex items-center gap-2.5">
              <span className="w-8 h-8 rounded-xl bg-sky-400/12 border border-sky-400/30 flex items-center justify-center text-sky-300">
                <ShieldCheck className="w-4 h-4" />
              </span>
              <div>
                <h2 className="text-sm font-bold text-white">เป้าหมายโปรตีนรักษาฐานกล้ามเนื้อ (120g / วัน)</h2>
                <p className="text-[11px] text-slate-400">
                  <span>สถานะ: </span>
                  {isMulti ? (
                    <span className={agg.avgProtein >= PROTEIN_TARGET_G ? 'text-emerald-300 font-bold' : 'text-amber-300 font-bold'}>
                      ถึงเป้า {agg.proteinGoalDays}/{agg.daysCount} วัน &bull; รวม {agg.protein.toLocaleString()}g
                    </span>
                  ) : proteinGap === 0 ? (
                    <span className="text-emerald-300 font-bold">ครบเป้าหมาย 120g แล้ว</span>
                  ) : (
                    <span className="text-rose-400 font-bold">ขาดอีก {proteinGap}g</span>
                  )}
                  <span className="mx-1.5 text-slate-600">&bull;</span>
                  <span className="text-sky-300 font-medium">
                    สารอาหารย่อยช่วงนี้: {Object.keys(agg.micros).length} ชนิด
                  </span>
                </p>
              </div>
            </div>
            <div className="flex items-center gap-2 tabular-nums">
              <span className="text-lg font-extrabold text-sky-300">
                {isMulti ? `${displayProtein} / ${PROTEIN_TARGET_G} g/วัน` : `${displayProtein} / ${PROTEIN_TARGET_G} g`}
              </span>
              <span className="text-xs font-bold px-2.5 py-0.5 rounded-full bg-sky-400/15 text-sky-300 border border-sky-400/30">
                {proteinPct}%
              </span>
            </div>
          </div>
          <div className="w-full h-3 rounded-full crystal-well overflow-hidden p-0.5">
            <div
              className="h-full rounded-full bg-gradient-to-r from-sky-500 via-sky-300 to-emerald-300 transition-all duration-700 shadow-[0_0_12px_rgba(56,189,248,0.5)]"
              style={{ width: `${proteinPct}%` }}
            />
          </div>
        </div>

        <div className="lg:col-span-5 grid grid-cols-3 gap-3">
          <div
            onClick={() => onSwitchWorkspace('workout')}
            className="crystal-card rounded-2xl p-3.5 cursor-pointer flex flex-col justify-between"
          >
            <span className="text-[10px] font-bold uppercase tracking-wider text-sky-300">ล่าสุด: วิ่ง/ซ้อม</span>
            <div className="text-base font-extrabold text-white mt-1 tabular-nums">
              {latestWk
                ? latestWk.distance > 0
                  ? `${latestWk.distance.toFixed(1)} km`
                  : `${latestWk.calories} kcal`
                : '—'}
            </div>
            <div className="text-[10px] text-slate-400 truncate mt-0.5">
              {latestWk ? `${latestWk.type} • ${latestWk.date}` : 'กำลังโหลด'}
            </div>
          </div>
          <div
            onClick={() => onSwitchWorkspace('sleep')}
            className="crystal-card rounded-2xl p-3.5 cursor-pointer flex flex-col justify-between"
          >
            <span className="text-[10px] font-bold uppercase tracking-wider text-violet-300">ล่าสุด: นอน/HRV</span>
            <div className="text-base font-extrabold text-white mt-1 tabular-nums">
              {latestSl ? `Score ${latestSl.score}` : '—'}
            </div>
            <div className="text-[10px] text-slate-400 truncate mt-0.5">
              {latestSl ? `HRV ${latestSl.avgHrv}ms • ${latestSl.totalSleep}` : 'กำลังโหลด'}
            </div>
          </div>
          <div
            onClick={() => onSwitchWorkspace('gym')}
            className="crystal-card rounded-2xl p-3.5 cursor-pointer flex flex-col justify-between"
          >
            <span className="text-[10px] font-bold uppercase tracking-wider text-amber-300">สถิติสูงสุด PR</span>
            <div className="text-base font-extrabold text-white mt-1 tabular-nums">
              {topLift ? `${topLift.topWeight} kg` : '—'}
            </div>
            <div className="text-[10px] text-slate-400 truncate mt-0.5">
              {topLift ? topLift.exercise : 'กำลังโหลด'}
            </div>
          </div>
        </div>
      </div>

      {/* Dual Charts */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-5">
        <div className="crystal-card rounded-3xl p-5">
          <div className="flex items-center gap-2.5 mb-4">
            <span className="w-8 h-8 rounded-xl bg-sky-400/12 border border-sky-400/25 flex items-center justify-center text-sky-300">
              <BarChart3 className="w-4 h-4" />
            </span>
            <div>
              <h3 className="text-sm font-bold text-white">
                {ctx.mode === 'day'
                  ? `สัดส่วนมาโคร 7 วัน (ถึง ${ctx.title})`
                  : `สัดส่วนมาโคร${ctx.modeLabel} (${ctx.title})`}
              </h3>
              <p className="text-[11px] text-slate-400">Protein, Carbs, Fat (g) พร้อมเส้นเป้าหมายโปรตีน 120g</p>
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
                <Bar dataKey="protein" name="โปรตีน (g)" stackId="m" fill="rgba(52, 211, 153, 0.85)" radius={[0, 0, 0, 0]} />
                <Bar dataKey="carbs" name="คาร์บ (g)" stackId="m" fill="rgba(251, 191, 36, 0.82)" />
                <Bar dataKey="fat" name="ไขมัน (g)" stackId="m" fill="rgba(167, 139, 250, 0.82)" radius={[4, 4, 0, 0]} />
                <ReferenceLine
                  y={PROTEIN_TARGET_G}
                  stroke="#38BDF8"
                  strokeDasharray="5 5"
                  strokeWidth={1.75}
                  label={{ value: 'เป้า 120g', fill: '#38BDF8', fontSize: 10, position: 'insideTopRight' }}
                />
              </ComposedChart>
            </ResponsiveContainer>
          </div>
        </div>

        <div className="crystal-card rounded-3xl p-5">
          <div className="flex items-center gap-2.5 mb-4">
            <span className="w-8 h-8 rounded-xl bg-emerald-400/12 border border-emerald-400/25 flex items-center justify-center text-emerald-300">
              <TrendingUp className="w-4 h-4" />
            </span>
            <div>
              <h3 className="text-sm font-bold text-white">
                {ctx.mode === 'day'
                  ? 'Cal In vs Cal Out vs Cal Deficit (7 วัน)'
                  : `Cal In vs Cal Out vs Cal Deficit — ${ctx.title}`}
              </h3>
              <p className="text-[11px] text-slate-400">แกนซ้าย Cal In / Cal Out เทียบแกนขวา Cal Deficit / Surplus</p>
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
                  tick={{ fill: '#34D399', fontSize: 11 }}
                  axisLine={false}
                  tickLine={false}
                  tickFormatter={(v) => (v > 0 ? `+${v}` : `${v}`)}
                />
                <Tooltip contentStyle={CRYSTAL_TOOLTIP_STYLE} />
                <Legend wrapperStyle={{ fontSize: 11, color: '#94A3B8' }} />
                <Bar yAxisId="left" dataKey="calIn" name="Cal In (kcal)" fill="rgba(56, 189, 248, 0.75)" radius={[4, 4, 0, 0]} />
                <Bar yAxisId="left" dataKey="calOut" name="Cal Out (kcal)" fill="rgba(251, 191, 36, 0.68)" radius={[4, 4, 0, 0]} />
                <Line
                  yAxisId="right"
                  type="monotone"
                  dataKey="calDeficit"
                  name="Cal Deficit / Net"
                  stroke="#34D399"
                  strokeWidth={2.25}
                  dot={{ r: chartRows.length > 15 ? 2 : 4, fill: '#34D399' }}
                />
              </ComposedChart>
            </ResponsiveContainer>
          </div>
        </div>
      </div>
    </section>
  );
}
