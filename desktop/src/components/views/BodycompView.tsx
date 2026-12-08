import { GitCompare, ScanLine } from 'lucide-react';
import {
  CartesianGrid,
  Legend,
  Line,
  LineChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';
import type { BodyCompEntry, BodyDeviceFilter } from '../../types/health';
import { classifyBodyDevice } from '../../utils/telemetry';
import { CRYSTAL_AXIS_TICK, CRYSTAL_GRID_STROKE, CRYSTAL_TOOLTIP_STYLE } from '../chartTheme';

interface BodycompViewProps {
  bodycompData: BodyCompEntry[];
  filter: BodyDeviceFilter;
  onChangeFilter: (f: BodyDeviceFilter) => void;
}

const BODY_FILTERS: Array<{ id: BodyDeviceFilter; label: string }> = [
  { id: 'all', label: 'ทุกเครื่องวัด' },
  { id: 'visbody', label: 'VISBODY 3D' },
  { id: 'huawei', label: 'Huawei Scale' },
  { id: 'evolt', label: 'Evolt 360' },
];

export function BodycompView({ bodycompData, filter, onChangeFilter }: BodycompViewProps) {
  const visbodyScans = bodycompData.filter((b) => b.apt > 0 || classifyBodyDevice(b.source) === 'visbody');
  const latestPosture = visbodyScans[0];
  const oldestPosture = visbodyScans[visbodyScans.length - 1];
  const aptDelta =
    latestPosture && oldestPosture && oldestPosture.apt > 0 && latestPosture.apt > 0
      ? (latestPosture.apt - oldestPosture.apt).toFixed(1)
      : null;

  const postureTiles = latestPosture
    ? [
        { label: 'Pelvis APT', val: latestPosture.apt ? `${latestPosture.apt} cm` : '—', col: 'text-emerald-300' },
        { label: 'Shoulder Tilt', val: latestPosture.shoulderDeg ? `${latestPosture.shoulderDeg}°` : '—', col: 'text-amber-300' },
        { label: 'Waist / Hip', val: latestPosture.whr ? `${latestPosture.whr}` : '—', col: 'text-sky-300' },
        { label: 'รอบเอวกลาง', val: latestPosture.waistCm ? `${latestPosture.waistCm} cm` : '—', col: 'text-white' },
        { label: 'รอบต้นขา', val: latestPosture.thighCm ? `${latestPosture.thighCm} cm` : '—', col: 'text-violet-300' },
        { label: 'Dynamic BMR', val: latestPosture.bmr ? `${Math.round(latestPosture.bmr)} kcal` : '—', col: 'text-sky-300' },
      ]
    : [];

  const segScan = bodycompData.find((b) => b.leftArmLean > 0 || b.leftLegLean > 0);
  const segPairs = segScan
    ? [
        { label: 'แขนซ้าย / แขนขวา (Lean)', l: segScan.leftArmLean, r: segScan.rightArmLean, unit: 'kg', col: 'from-sky-400 to-cyan-300' },
        { label: 'ขาซ้าย / ขาขวา (Lean)', l: segScan.leftLegLean, r: segScan.rightLegLean, unit: 'kg', col: 'from-emerald-400 to-teal-300' },
        { label: 'แขนซ้าย / แขนขวา (Fat)', l: segScan.leftArmFat, r: segScan.rightArmFat, unit: 'kg', col: 'from-amber-400 to-orange-300' },
        { label: 'ขาซ้าย / ขาขวา (Fat)', l: segScan.leftLegFat, r: segScan.rightLegFat, unit: 'kg', col: 'from-violet-400 to-purple-300' },
      ]
    : [];

  const filtered =
    filter === 'all' ? bodycompData : bodycompData.filter((b) => classifyBodyDevice(b.source) === filter);

  const chartSeries = [...filtered].reverse().map((b) => ({
    label: b.date.slice(0, 5),
    weight: b.weight,
    smm: b.smm || null,
    fatPct: b.fatPct || null,
  }));

  return (
    <section className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-lg font-bold text-white">สรีระ 3D, มุมเชิงกราน APT &amp; สมมาตรกล้ามเนื้อ</h2>
          <p className="text-xs text-slate-400">
            วิเคราะห์ครบ 38 คอลัมน์ จาก Visbody 3D, Evolt 360 และ Huawei Scale 3 BLE
          </p>
        </div>
        <div className="flex items-center gap-1.5 flex-wrap">
          {BODY_FILTERS.map((f) => (
            <button
              key={f.id}
              type="button"
              onClick={() => onChangeFilter(f.id)}
              className={`px-3 py-1.5 rounded-xl text-xs cursor-pointer transition ${
                filter === f.id
                  ? 'font-bold bg-violet-400/20 text-violet-300 border border-violet-400/40'
                  : 'font-semibold crystal-btn-ghost'
              }`}
            >
              {f.label}
            </button>
          ))}
        </div>
      </div>

      {/* Visbody 3D Posture + Evolt 360 Segmental Symmetry */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-5">
        <div className="lg:col-span-6 crystal-card crystal-card-violet rounded-3xl p-5 space-y-4">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2.5">
              <span className="w-8 h-8 rounded-xl bg-violet-400/15 border border-violet-400/30 flex items-center justify-center text-violet-300">
                <ScanLine className="w-4 h-4" />
              </span>
              <div>
                <h3 className="text-sm font-bold text-white">Visbody 3D Posture &amp; Alignment</h3>
                <p className="text-[11px] text-slate-400">
                  {latestPosture ? `${latestPosture.source} • ${latestPosture.date}` : 'สแกนล่าสุด'}
                </p>
              </div>
            </div>
            <span className="text-[10px] font-bold px-2.5 py-0.5 rounded-full bg-emerald-400/15 text-emerald-300 border border-emerald-400/30">
              {aptDelta !== null
                ? `APT ${Number(aptDelta) <= 0 ? aptDelta : `+${aptDelta}`} cm`
                : `APT ${latestPosture?.apt || '—'} cm`}
            </span>
          </div>

          <div className="grid grid-cols-2 sm:grid-cols-3 gap-2.5 tabular-nums">
            {postureTiles.map((t) => (
              <div key={t.label} className="crystal-well rounded-xl p-3">
                <div className="text-[10px] text-slate-400">{t.label}</div>
                <div className={`text-sm font-extrabold ${t.col} mt-0.5`}>{t.val}</div>
              </div>
            ))}
          </div>

          <div className="crystal-well rounded-2xl p-3 text-[11px] text-slate-300 leading-relaxed">
            {latestPosture?.notes || 'ไม่มีหมายเหตุเพิ่มเติม'}
          </div>
        </div>

        <div className="lg:col-span-6 crystal-card rounded-3xl p-5 space-y-4">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2.5">
              <span className="w-8 h-8 rounded-xl bg-sky-400/15 border border-sky-400/30 flex items-center justify-center text-sky-300">
                <GitCompare className="w-4 h-4" />
              </span>
              <div>
                <h3 className="text-sm font-bold text-white">สมมาตรกล้ามเนื้อแยกส่วน (Segmental Lean/Fat)</h3>
                <p className="text-[11px] text-slate-400">
                  {segScan ? `${segScan.source} • ${segScan.date}` : 'Evolt 360 Scan'}
                </p>
              </div>
            </div>
            <span className="text-[10px] font-bold px-2.5 py-0.5 rounded-full bg-sky-400/15 text-sky-300 border border-sky-400/30">
              {segScan?.bioAge ? `Bio Age ${segScan.bioAge} ปี` : 'Segmental'}
            </span>
          </div>

          <div className="space-y-3">
            {segScan ? (
              <>
                {segPairs.map((p) => {
                  const sum = p.l + p.r || 1;
                  const lPct = Math.round((p.l / sum) * 100);
                  const diff = (p.l - p.r).toFixed(2);
                  return (
                    <div key={p.label} className="crystal-well rounded-xl p-3 space-y-1.5 text-xs">
                      <div className="flex justify-between items-center">
                        <span className="text-slate-300 font-medium">{p.label}</span>
                        <span className="font-mono text-[11px] text-slate-400">
                          L {p.l}
                          {p.unit} vs R {p.r}
                          {p.unit} ({Number(diff) >= 0 ? `+${diff}` : diff})
                        </span>
                      </div>
                      <div className="w-full h-2 rounded-full bg-white/10 overflow-hidden flex">
                        <div className={`h-full bg-gradient-to-r ${p.col}`} style={{ width: `${lPct}%` }} />
                      </div>
                    </div>
                  );
                })}
                <div className="crystal-well rounded-xl p-3 flex justify-between items-center text-xs">
                  <span className="text-slate-300">ลำตัว (Torso Lean / Fat)</span>
                  <span className="font-mono font-bold text-white">
                    {segScan.torsoLean} kg Lean &bull;{' '}
                    <span className="text-amber-300">{segScan.torsoFat} kg Fat</span>
                  </span>
                </div>
              </>
            ) : (
              <div className="crystal-well rounded-2xl p-4 text-xs text-slate-400">
                ยังไม่มีข้อมูล Segmental จากเครื่อง Evolt 360
              </div>
            )}
          </div>
        </div>
      </div>

      {/* Body Composition Trend Chart */}
      <div className="crystal-card rounded-3xl p-5">
        <div className="mb-3">
          <h3 className="text-sm font-bold text-white">แนวโน้มน้ำหนัก, มวลกล้ามเนื้อ (SMM) และไขมัน (%)</h3>
          <p className="text-[11px] text-slate-400">เลือกกรองตามเครื่องวัดด้านบนเพื่อดูเทรนด์ที่แม่นยำไม่กระโดดข้ามอุปกรณ์</p>
        </div>
        <div className="crystal-well rounded-2xl p-3 h-64">
          <ResponsiveContainer width="100%" height="100%">
            <LineChart data={chartSeries} margin={{ top: 8, right: 8, left: -10, bottom: 0 }}>
              <CartesianGrid stroke={CRYSTAL_GRID_STROKE} vertical={false} />
              <XAxis dataKey="label" tick={CRYSTAL_AXIS_TICK} axisLine={false} tickLine={false} />
              <YAxis
                yAxisId="left"
                domain={['auto', 'auto']}
                tick={{ fill: '#38BDF8', fontSize: 11 }}
                axisLine={false}
                tickLine={false}
                tickFormatter={(v) => `${v}kg`}
              />
              <YAxis
                yAxisId="right"
                orientation="right"
                domain={['auto', 'auto']}
                tick={{ fill: '#34D399', fontSize: 11 }}
                axisLine={false}
                tickLine={false}
              />
              <Tooltip contentStyle={CRYSTAL_TOOLTIP_STYLE} />
              <Legend wrapperStyle={{ fontSize: 11, color: '#94A3B8' }} />
              <Line
                yAxisId="left"
                type="monotone"
                dataKey="weight"
                name="น้ำหนัก (kg)"
                stroke="#38BDF8"
                strokeWidth={2}
                dot={{ r: 3.5, fill: '#38BDF8' }}
                connectNulls
              />
              <Line
                yAxisId="right"
                type="monotone"
                dataKey="smm"
                name="กล้ามเนื้อ SMM (kg)"
                stroke="#34D399"
                strokeWidth={2}
                dot={{ r: 3.5, fill: '#34D399' }}
                connectNulls
              />
              <Line
                yAxisId="right"
                type="monotone"
                dataKey="fatPct"
                name="ไขมัน (%)"
                stroke="#FB7185"
                strokeDasharray="4 4"
                strokeWidth={2}
                dot={{ r: 3, fill: '#FB7185' }}
                connectNulls
              />
            </LineChart>
          </ResponsiveContainer>
        </div>
      </div>

      {/* BodyComp History Table */}
      <div className="crystal-card rounded-3xl overflow-hidden">
        <div className="overflow-x-auto max-h-[460px]">
          <table className="w-full text-left border-collapse crystal-table text-xs tabular-nums">
            <thead className="text-[11px] uppercase tracking-wider text-slate-400">
              <tr>
                <th className="p-3.5">วันที่</th>
                <th className="p-3.5">เครื่องวัด</th>
                <th className="p-3.5">น้ำหนัก</th>
                <th className="p-3.5">ไขมัน (% / kg)</th>
                <th className="p-3.5">กล้ามเนื้อ SMM</th>
                <th className="p-3.5">น้ำในร่างกาย</th>
                <th className="p-3.5">BMR</th>
                <th className="p-3.5">Visceral / WHR</th>
                <th className="p-3.5">APT / ไหล่</th>
                <th className="p-3.5">หมายเหตุ</th>
              </tr>
            </thead>
            <tbody>
              {filtered.length === 0 ? (
                <tr>
                  <td colSpan={10} className="p-8 text-center text-slate-500">
                    ไม่มีข้อมูลสรีระในหมวดนี้
                  </td>
                </tr>
              ) : (
                filtered.map((b, idx) => (
                  <tr key={`${b.date}-${b.source}-${idx}`}>
                    <td className="p-3.5 text-slate-400 font-mono whitespace-nowrap">{b.date}</td>
                    <td className="p-3.5 whitespace-nowrap">
                      <span className="px-2 py-0.5 rounded-full bg-violet-400/15 text-violet-300 border border-violet-400/25 text-[10px] font-bold">
                        {b.source}
                      </span>
                    </td>
                    <td className="p-3.5 text-white font-bold font-mono">{b.weight.toFixed(2)} kg</td>
                    <td className="p-3.5 text-rose-300 font-mono">
                      {b.fatPct ? `${b.fatPct.toFixed(1)}%` : '—'}
                      {b.fatKg ? ` (${b.fatKg}kg)` : ''}
                    </td>
                    <td className="p-3.5 text-emerald-300 font-bold font-mono">
                      {b.smm ? `${b.smm.toFixed(1)} kg` : '—'}
                    </td>
                    <td className="p-3.5 text-sky-300 font-mono">{b.waterPct ? `${b.waterPct.toFixed(1)}%` : '—'}</td>
                    <td className="p-3.5 text-amber-300 font-mono">{b.bmr ? Math.round(b.bmr) : '—'}</td>
                    <td className="p-3.5 text-slate-300 font-mono">
                      {b.visceral || '—'}
                      {b.whr ? ` / ${b.whr}` : ''}
                    </td>
                    <td className="p-3.5 text-violet-300 font-mono">
                      {b.apt ? `${b.apt}cm` : '—'}
                      {b.shoulderDeg ? ` / ${b.shoulderDeg}°` : ''}
                    </td>
                    <td className="p-3.5 text-slate-400 max-w-xs truncate" title={b.notes}>
                      {b.notes || '—'}
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </div>
    </section>
  );
}
