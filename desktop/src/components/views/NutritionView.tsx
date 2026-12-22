import { FlaskConical, Plus, Trash2 } from 'lucide-react';
import type { AllTelemetryState, MealEntry, NutritionScope, PeriodContext } from '../../types/health';
import { PROTEIN_TARGET_G } from '../../utils/constants';
import { formatMacroNum } from '../../utils/format';
import { computePeriodAggregate, groupMicronutrients } from '../../utils/telemetry';

interface NutritionViewProps {
  ctx: PeriodContext;
  telemetry: AllTelemetryState;
  scope: NutritionScope;
  onChangeScope: (scope: NutritionScope) => void;
  onOpenAddMeal: () => void;
  onDeleteMeal?: (meal: MealEntry) => void;
}

export function NutritionView({
  ctx,
  telemetry,
  scope,
  onChangeScope,
  onOpenAddMeal,
  onDeleteMeal,
}: NutritionViewProps) {
  const agg = computePeriodAggregate(ctx.dates, telemetry);
  const isMulti = ctx.mode !== 'day';
  const dateSet = new Set(ctx.dates);

  const periodMeals = telemetry.nutritionData.filter((m) => dateSet.has(m.date));
  const displayMeals = scope === 'all' ? telemetry.nutritionData.slice(0, 50) : periodMeals;

  const sumCal = displayMeals.reduce((s, m) => s + m.calories, 0);
  const sumPro = formatMacroNum(displayMeals.reduce((s, m) => s + m.protein, 0));
  const sumCarb = formatMacroNum(displayMeals.reduce((s, m) => s + m.carbs, 0));
  const sumFat = formatMacroNum(displayMeals.reduce((s, m) => s + m.fat, 0));
  const sumSod = displayMeals.reduce((s, m) => s + m.sodium, 0);

  const microSummary = groupMicronutrients(agg.micros || {});
  const divDays = Math.max(1, agg.daysCount);

  return (
    <section className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-lg font-bold text-white">โภชนาการ &amp; 55 สารอาหารเชิงลึก</h2>
          <p className="text-xs text-slate-400">
            {ctx.modeLabel}: {ctx.title} ({agg.daysCount} วัน &bull; {agg.mealsCount} มื้อ)
          </p>
        </div>
        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => onChangeScope('period')}
            className={
              scope !== 'all'
                ? 'px-3 py-1.5 rounded-xl text-xs font-bold bg-sky-400/20 text-sky-300 border border-sky-400/40 cursor-pointer'
                : 'px-3 py-1.5 rounded-xl text-xs font-semibold crystal-btn-ghost cursor-pointer'
            }
          >
            ตามช่วงที่เลือก
          </button>
          <button
            type="button"
            onClick={() => onChangeScope('all')}
            className={
              scope === 'all'
                ? 'px-3 py-1.5 rounded-xl text-xs font-bold bg-sky-400/20 text-sky-300 border border-sky-400/40 cursor-pointer'
                : 'px-3 py-1.5 rounded-xl text-xs font-semibold crystal-btn-ghost cursor-pointer'
            }
          >
            ล่าสุด 50 มื้อ
          </button>
          <button
            type="button"
            onClick={onOpenAddMeal}
            className="crystal-btn-primary px-3.5 py-1.5 rounded-xl text-xs font-bold flex items-center gap-1.5 cursor-pointer"
          >
            <Plus className="w-3.5 h-3.5" />
            <span>เพิ่มมื้ออาหาร</span>
          </button>
        </div>
      </div>

      {/* Period Energy + Core Nutrient Matrix */}
      <div className="grid grid-cols-2 md:grid-cols-3 lg:grid-cols-6 gap-3 tabular-nums">
        <div className="crystal-card rounded-2xl p-3.5">
          <span className="text-[10px] text-slate-400 block">Cal In (รับเข้า)</span>
          <div className="text-lg font-extrabold text-sky-300 mt-0.5">{agg.calIn.toLocaleString()} kcal</div>
          <span className="text-[10px] text-slate-500">
            {isMulti ? `เฉลี่ย ${agg.avgCalIn.toLocaleString()} kcal/วัน` : `${agg.mealsCount} มื้อ`}
          </span>
        </div>
        <div className="crystal-card rounded-2xl p-3.5">
          <span className="text-[10px] text-slate-400 block">Cal Out (เผาผลาญ)</span>
          <div className="text-lg font-extrabold text-amber-300 mt-0.5">{agg.calOut.toLocaleString()} kcal</div>
          <span className="text-[10px] text-slate-500">
            {isMulti ? `เฉลี่ย ${agg.avgCalOut.toLocaleString()} kcal/วัน` : `Active ${agg.activeBurn.toLocaleString()} kcal`}
          </span>
        </div>
        <div className="crystal-card rounded-2xl p-3.5">
          <span className="text-[10px] text-slate-400 block">Cal Deficit / Net</span>
          <div
            className={`text-lg font-extrabold mt-0.5 ${
              agg.calDeficit <= 0 ? 'text-emerald-300' : 'text-rose-400'
            }`}
          >
            {agg.calDeficit > 0 ? '+' : ''}
            {agg.calDeficit.toLocaleString()} kcal
          </div>
          <span className="text-[10px] text-slate-500">
            {isMulti
              ? `เฉลี่ย ${agg.avgDeficit > 0 ? '+' : ''}${agg.avgDeficit}/วัน • ${agg.estFatKg > 0 ? '+' : ''}${agg.estFatKg} kg`
              : agg.calDeficit <= 0
                ? 'Deficit ลดไขมัน'
                : 'Surplus พลังงานเกิน'}
          </span>
        </div>
        <div className="crystal-card rounded-2xl p-3.5">
          <span className="text-[10px] text-slate-400 block">โปรตีน (Protein)</span>
          <div className="text-lg font-extrabold text-emerald-300 mt-0.5">
            {isMulti ? `${agg.avgProtein} g/วัน` : `${agg.protein} g`}
          </div>
          <span className="text-[10px] text-slate-500">
            {isMulti
              ? `รวม ${agg.protein.toLocaleString()}g • ถึงเป้า ${agg.proteinGoalDays}/${agg.daysCount} วัน`
              : `เป้าหมาย 120g (${Math.round((agg.protein / PROTEIN_TARGET_G) * 100)}%)`}
          </span>
        </div>
        <div className="crystal-card rounded-2xl p-3.5">
          <span className="text-[10px] text-slate-400 block">คาร์บ / ไขมัน</span>
          <div className="text-base font-extrabold text-amber-300 mt-0.5">
            {isMulti ? `${agg.avgCarbs}C / ${agg.avgFat}F` : `${agg.carbs}C / ${agg.fat}F`}
          </div>
          <span className="text-[10px] text-slate-500">
            {isMulti ? `เฉลี่ยต่อวัน (รวม ${agg.carbs}C / ${agg.fat}F)` : `คาร์บ ${agg.carbs}g • ไขมัน ${agg.fat}g`}
          </span>
        </div>
        <div className="crystal-card rounded-2xl p-3.5">
          <span className="text-[10px] text-slate-400 block">โซเดียม / น้ำตาล / ใย</span>
          <div className="text-base font-extrabold text-rose-300 mt-0.5">
            {isMulti ? `Na ${agg.avgSodium.toLocaleString()}mg` : `Na ${agg.sodium.toLocaleString()}mg`}
          </div>
          <span className="text-[10px] text-slate-500">
            {isMulti
              ? `เฉลี่ย Sugar ${agg.avgSugar}g • Fiber ${agg.avgFiber}g/วัน`
              : `Sugar ${agg.sugar}g • Fiber ${agg.fiber}g`}
          </span>
        </div>
      </div>

      {/* Daily Meals Table */}
      <div className="crystal-card rounded-3xl overflow-hidden">
        <div className="overflow-x-auto max-h-[440px]">
          <table className="w-full text-left border-collapse crystal-table text-xs tabular-nums">
            <thead className="text-[11px] uppercase tracking-wider text-slate-400">
              <tr>
                <th className="p-3.5">วันที่</th>
                <th className="p-3.5">มื้อ</th>
                <th className="p-3.5">เมนูอาหาร</th>
                <th className="p-3.5">แคลอรี่</th>
                <th className="p-3.5 text-emerald-300">โปรตีน</th>
                <th className="p-3.5 text-amber-300">คาร์บ</th>
                <th className="p-3.5 text-violet-300">ไขมัน</th>
                <th className="p-3.5">น้ำตาล / ใยอาหาร</th>
                <th className="p-3.5">โซเดียม</th>
                <th className="p-3.5">หมายเหตุ</th>
                {onDeleteMeal && <th className="p-3.5 text-center w-12">ลบ</th>}
              </tr>
            </thead>
            <tbody>
              {displayMeals.length === 0 ? (
                <tr>
                  <td colSpan={onDeleteMeal ? 11 : 10} className="p-8 text-center text-slate-500">
                    ไม่มีข้อมูลมื้ออาหารในช่วง {ctx.title}
                  </td>
                </tr>
              ) : (
                <>
                  {displayMeals.slice(0, 120).map((m, idx) => (
                    <tr key={`${m.date}-${m.mealType}-${m.menu}-${idx}`}>
                      <td className="p-3.5 text-slate-400 font-mono whitespace-nowrap">{m.date}</td>
                      <td className="p-3.5 whitespace-nowrap">
                        <span className="px-2 py-0.5 rounded-full bg-sky-400/12 text-sky-300 border border-sky-400/25 text-[10px] font-bold">
                          {m.mealType}
                        </span>
                      </td>
                      <td className="p-3.5 font-semibold text-white min-w-[200px]">{m.menu}</td>
                      <td className="p-3.5 text-sky-300 font-bold font-mono">{m.calories.toLocaleString()}</td>
                      <td className="p-3.5 text-emerald-300 font-mono">{formatMacroNum(m.protein)}g</td>
                      <td className="p-3.5 text-amber-300 font-mono">{formatMacroNum(m.carbs)}g</td>
                      <td className="p-3.5 text-violet-300 font-mono">{formatMacroNum(m.fat)}g</td>
                      <td className="p-3.5 text-slate-300 font-mono whitespace-nowrap">
                        {formatMacroNum(m.sugar)}g / {formatMacroNum(m.fiber)}g
                      </td>
                      <td
                        className={`p-3.5 font-mono ${
                          m.sodium > 1200 ? 'text-rose-400 font-bold' : 'text-slate-300'
                        }`}
                      >
                        {m.sodium.toLocaleString()}mg
                      </td>
                      <td className="p-3.5 text-slate-400 max-w-xs truncate" title={m.note}>
                        {m.note || '-'}
                      </td>
                      {onDeleteMeal && (
                        <td className="p-2 text-center whitespace-nowrap">
                          <button
                            type="button"
                            onClick={() => onDeleteMeal(m)}
                            aria-label={`ลบมื้อ ${m.menu}`}
                            title="ลบมื้ออาหาร"
                            className="p-1.5 rounded-lg text-slate-400 hover:text-rose-500 hover:bg-rose-500/10 transition-colors cursor-pointer"
                          >
                            <Trash2 className="w-3.5 h-3.5" />
                          </button>
                        </td>
                      )}
                    </tr>
                  ))}
                  {scope !== 'all' && (
                    <tr className="bg-sky-400/10 border-t border-sky-400/30 font-bold">
                      <td className="p-3.5 text-sky-300" colSpan={3}>
                        รวม{ctx.modeLabel} ({displayMeals.length} มื้อ &bull; {agg.daysCount} วัน)
                      </td>
                      <td className="p-3.5 text-sky-300 font-mono">{sumCal.toLocaleString()} kcal</td>
                      <td className="p-3.5 text-emerald-300 font-mono">{sumPro}g</td>
                      <td className="p-3.5 text-amber-300 font-mono">{sumCarb}g</td>
                      <td className="p-3.5 text-violet-300 font-mono">{sumFat}g</td>
                      <td className="p-3.5 text-slate-400 font-mono">
                        {agg.sugar}g / {agg.fiber}g
                      </td>
                      <td className="p-3.5 text-white font-mono">{sumSod.toLocaleString()}mg</td>
                      <td className="p-3.5 text-emerald-300 font-mono">
                        {isMulti ? `เฉลี่ย ${agg.avgCalIn} kcal/วัน` : '100% ตรงยอด'}
                      </td>
                      {onDeleteMeal && <td className="p-2" />}
                    </tr>
                  )}
                </>
              )}
            </tbody>
          </table>
        </div>
      </div>

      {/* 44-Column Micronutrient & Bioactive Matrix */}
      <div className="crystal-card rounded-3xl p-5 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="flex items-center gap-2.5">
            <span className="w-8 h-8 rounded-xl bg-emerald-400/15 border border-emerald-400/30 flex items-center justify-center text-emerald-300">
              <FlaskConical className="w-4 h-4" />
            </span>
            <div>
              <h3 className="text-sm font-bold text-white">เมทริกซ์สารอาหารย่อย &amp; Bioactives ประจำวัน (44 คอลัมน์)</h3>
              <p className="text-[11px] text-slate-400">
                {ctx.modeLabel}: {ctx.title} &bull; รวมจาก {periodMeals.length} มื้อ ({agg.daysCount} วัน)
              </p>
            </div>
          </div>
          <span className="text-[11px] font-bold px-2.5 py-1 rounded-full bg-emerald-400/15 text-emerald-300 border border-emerald-400/30">
            {microSummary.activeCount} สารอาหารที่ตรวจพบ
          </span>
        </div>

        <div className="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-3.5">
          {microSummary.activeCount === 0 ? (
            <div className="crystal-well rounded-2xl p-5 text-xs text-slate-400 col-span-full text-center">
              ยังไม่มีบันทึกคอลัมน์สารอาหารย่อยในช่วง {ctx.title}
            </div>
          ) : (
            microSummary.groups.map((g) => (
              <div key={g.name} className={`crystal-well rounded-2xl p-4 border ${g.border} space-y-2.5`}>
                <div className="flex items-center justify-between">
                  <span className={`text-xs font-bold ${g.color}`}>{g.name}</span>
                  <span className="text-[10px] text-slate-500 font-mono">{g.items.length} ชนิด</span>
                </div>
                <div className="space-y-1.5">
                  {g.items.map(([k, v]) => (
                    <div
                      key={k}
                      className="flex items-center justify-between text-[11px] border-b border-white/[0.04] pb-1"
                    >
                      <span className="text-slate-300 truncate pr-2">{k}</span>
                      <span className="font-mono font-bold text-white shrink-0">
                        {formatMacroNum(v).toLocaleString()}
                        {isMulti && (
                          <span className="text-[10px] text-slate-400 font-normal">
                            {' '}
                            ({formatMacroNum(v / divDays)}/d)
                          </span>
                        )}
                      </span>
                    </div>
                  ))}
                </div>
              </div>
            ))
          )}
        </div>
      </div>
    </section>
  );
}
