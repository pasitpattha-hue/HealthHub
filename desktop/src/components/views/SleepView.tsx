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
import type { SleepEntry } from '../../types/health';
import { extractPct } from '../../utils/format';
import { CRYSTAL_AXIS_TICK, CRYSTAL_GRID_STROKE, CRYSTAL_TOOLTIP_STYLE } from '../chartTheme';

interface SleepViewProps {
  sleepData: SleepEntry[];
}

export function SleepView({ sleepData }: SleepViewProps) {
  const recent7 = sleepData.slice(0, 7);
  const latest = sleepData[0];

  const avgScore = recent7.length ? Math.round(recent7.reduce((s, r) => s + r.score, 0) / recent7.length) : 0;
  const hrvList = recent7.filter((r) => r.avgHrv > 0);
  const avgHrv = hrvList.length ? Math.round(hrvList.reduce((s, r) => s + r.avgHrv, 0) / hrvList.length) : 0;
  const hrList = recent7.filter((r) => r.avgHr > 0);
  const avgHr = hrList.length ? Math.round(hrList.reduce((s, r) => s + r.avgHr, 0) / hrList.length) : 0;

  const stages = latest
    ? [
        { label: 'Deep Sleep (หลับลึก)', raw: latest.deepSleep, pct: extractPct(latest.deepSleep), color: 'from-violet-500 to-purple-300', text: 'text-violet-300' },
        { label: 'Light Sleep (หลับตื้น)', raw: latest.lightSleep, pct: extractPct(latest.lightSleep), color: 'from-sky-500 to-cyan-300', text: 'text-sky-300' },
        { label: 'REM Sleep (ฝัน/ฟื้นฟูสมอง)', raw: latest.remSleep, pct: extractPct(latest.remSleep), color: 'from-emerald-500 to-teal-300', text: 'text-emerald-300' },
      ]
    : [];

  const series = sleepData
    .slice(0, 14)
    .reverse()
    .map((s) => ({
      label: s.date.slice(0, 5),
      score: s.score,
      avgHrv: s.avgHrv || null,
    }));

  return (
    <section className="space-y-5">
      <div>
        <h2 className="text-lg font-bold text-white">การนอนหลับ &amp; การฟื้นตัวระบบประสาท (Sleep &amp; HRV)</h2>
        <p className="text-xs text-slate-400">
          ครบทุก 16 คอลัมน์จาก Huawei Watch GT 6 Pro: ระยะหลับ Deep/Light/REM, HRV, RHR, SpO2 และคุณภาพการหายใจ
        </p>
      </div>

      {/* Sleep Recovery KPIs */}
      <div className="grid grid-cols-2 lg:grid-cols-5 gap-3.5 tabular-nums">
        <div className="crystal-card crystal-card-violet rounded-2xl p-4">
          <span className="text-[11px] text-slate-400">Sleep Score เฉลี่ย 7 คืน</span>
          <div className="text-2xl font-extrabold text-violet-300 mt-1">{avgScore || '—'}</div>
          <span className="text-[10px] text-slate-500">{latest ? `คืนล่าสุด: ${latest.score}` : '—'}</span>
        </div>
        <div className="crystal-card rounded-2xl p-4">
          <span className="text-[11px] text-slate-400">HRV เฉลี่ย (ms)</span>
          <div className="text-2xl font-extrabold text-sky-300 mt-1">{avgHrv ? `${avgHrv} ms` : '—'}</div>
          <span className="text-[10px] text-slate-500">{latest ? `ล่าสุด: ${latest.avgHrv} ms` : '—'}</span>
        </div>
        <div className="crystal-card rounded-2xl p-4">
          <span className="text-[11px] text-slate-400">Avg Sleep HR</span>
          <div className="text-2xl font-extrabold text-rose-300 mt-1">{avgHr || '—'}</div>
          <span className="text-[10px] text-slate-500">bpm ขณะหลับ</span>
        </div>
        <div className="crystal-card rounded-2xl p-4">
          <span className="text-[11px] text-slate-400">SpO2 / การหายใจ</span>
          <div className="text-xl font-extrabold text-emerald-300 mt-1">
            {latest && latest.spo2 ? `${latest.spo2}% / ${latest.respRate || '—'}` : '—'}
          </div>
          <span className="text-[10px] text-slate-500">
            {latest && latest.breathingQuality ? `Breathing Quality ${latest.breathingQuality}` : 'SpO2 / brpm'}
          </span>
        </div>
        <div className="crystal-card rounded-2xl p-4 col-span-2 lg:col-span-1">
          <span className="text-[11px] text-slate-400">เวลานอนล่าสุด</span>
          <div className="text-xl font-extrabold text-white mt-1">{latest ? latest.totalSleep : '—'}</div>
          <span className="text-[10px] text-slate-500">
            {latest ? `${latest.bedtime} – ${latest.wakeUp} (${latest.date})` : '—'}
          </span>
        </div>
      </div>

      {/* Sleep Architecture + HRV Trend Chart */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-5">
        <div className="lg:col-span-4 crystal-card rounded-3xl p-5 flex flex-col justify-between gap-4">
          <div>
            <h3 className="text-sm font-bold text-white">โครงสร้างการนอนคืนล่าสุด</h3>
            <p className="text-[11px] text-slate-400 mt-0.5">
              {latest ? `${latest.date} • ${latest.totalSleep} • ตื่น ${latest.awakeTimes} ครั้ง` : 'Deep / Light / REM'}
            </p>
          </div>
          <div className="space-y-3">
            {stages.map((st) => (
              <div key={st.label} className="space-y-1 text-xs">
                <div className="flex justify-between">
                  <span className="text-slate-300">{st.label}</span>
                  <span className={`font-mono font-bold ${st.text}`}>{st.raw || '—'}</span>
                </div>
                <div className="w-full h-2 rounded-full bg-white/10 overflow-hidden">
                  <div
                    className={`h-full rounded-full bg-gradient-to-r ${st.color}`}
                    style={{ width: `${Math.min(100, st.pct)}%` }}
                  />
                </div>
              </div>
            ))}
          </div>
          <div className="crystal-well rounded-2xl p-3 text-[11px] text-slate-300 leading-relaxed">
            {latest?.notes || 'ไม่มีหมายเหตุการนอน'}
          </div>
        </div>

        <div className="lg:col-span-8 crystal-card rounded-3xl p-5">
          <div className="mb-3">
            <h3 className="text-sm font-bold text-white">แนวโน้ม Sleep Score &amp; HRV (14 คืนล่าสุด)</h3>
            <p className="text-[11px] text-slate-400">ติดตามความสมดุลระบบประสาท Parasympathetic หลังซ้อมหนัก/แข่งเทรล</p>
          </div>
          <div className="crystal-well rounded-2xl p-3 h-64">
            <ResponsiveContainer width="100%" height="100%">
              <ComposedChart data={series} margin={{ top: 8, right: 6, left: -12, bottom: 0 }}>
                <CartesianGrid stroke={CRYSTAL_GRID_STROKE} vertical={false} />
                <XAxis dataKey="label" tick={CRYSTAL_AXIS_TICK} axisLine={false} tickLine={false} />
                <YAxis yAxisId="left" domain={[40, 100]} tick={{ fill: '#A78BFA', fontSize: 11 }} axisLine={false} tickLine={false} />
                <YAxis
                  yAxisId="right"
                  orientation="right"
                  tick={{ fill: '#38BDF8', fontSize: 11 }}
                  axisLine={false}
                  tickLine={false}
                  tickFormatter={(v) => `${v}ms`}
                />
                <Tooltip contentStyle={CRYSTAL_TOOLTIP_STYLE} />
                <Legend wrapperStyle={{ fontSize: 11, color: '#94A3B8' }} />
                <Bar yAxisId="left" dataKey="score" name="Sleep Score" fill="rgba(167, 139, 250, 0.55)" radius={[6, 6, 0, 0]} />
                <Line
                  yAxisId="right"
                  type="monotone"
                  dataKey="avgHrv"
                  name="Avg HRV (ms)"
                  stroke="#38BDF8"
                  strokeWidth={2.25}
                  dot={{ r: 4, fill: '#38BDF8' }}
                  connectNulls
                />
              </ComposedChart>
            </ResponsiveContainer>
          </div>
        </div>
      </div>

      {/* 16-Column Sleep Table */}
      <div className="crystal-card rounded-3xl overflow-hidden">
        <div className="overflow-x-auto max-h-[480px]">
          <table className="w-full text-left border-collapse crystal-table text-xs tabular-nums">
            <thead className="text-[11px] uppercase tracking-wider text-slate-400">
              <tr>
                <th className="p-3.5">วันที่</th>
                <th className="p-3.5">เข้านอน - ตื่น</th>
                <th className="p-3.5">เวลานอนรวม</th>
                <th className="p-3.5">Score</th>
                <th className="p-3.5">Deep / Light / REM</th>
                <th className="p-3.5">ตื่น / ต่อเนื่อง</th>
                <th className="p-3.5">HR / HRV</th>
                <th className="p-3.5">SpO2 / หายใจ</th>
                <th className="p-3.5">หมายเหตุ</th>
              </tr>
            </thead>
            <tbody>
              {sleepData.length === 0 ? (
                <tr>
                  <td colSpan={9} className="p-8 text-center text-slate-500">
                    ไม่มีข้อมูลการนอนหลับ
                  </td>
                </tr>
              ) : (
                sleepData.slice(0, 40).map((s, idx) => (
                  <tr key={`${s.date}-${s.bedtime}-${idx}`}>
                    <td className="p-3.5 text-slate-400 font-mono whitespace-nowrap">{s.date}</td>
                    <td className="p-3.5 text-slate-300 font-mono whitespace-nowrap">
                      {s.bedtime} &ndash; {s.wakeUp}
                    </td>
                    <td className="p-3.5 text-white font-bold font-mono whitespace-nowrap">{s.totalSleep}</td>
                    <td
                      className={`p-3.5 font-bold font-mono ${
                        s.score >= 80 ? 'text-emerald-300' : s.score >= 70 ? 'text-amber-300' : 'text-rose-400'
                      }`}
                    >
                      {s.score}
                    </td>
                    <td className="p-3.5 text-[11px] font-mono whitespace-nowrap">
                      <span className="text-violet-300">{extractPct(s.deepSleep)}%D</span> /{' '}
                      <span className="text-sky-300">{extractPct(s.lightSleep)}%L</span> /{' '}
                      <span className="text-emerald-300">{extractPct(s.remSleep)}%R</span>
                    </td>
                    <td className="p-3.5 text-slate-300 font-mono whitespace-nowrap">
                      {s.awakeTimes}x / {s.deepContinuity || '—'}
                    </td>
                    <td className="p-3.5 font-mono whitespace-nowrap">
                      <span className="text-rose-300">{s.avgHr}</span> /{' '}
                      <span className="text-sky-300 font-bold">{s.avgHrv}ms</span>
                    </td>
                    <td className="p-3.5 text-emerald-300 font-mono whitespace-nowrap">
                      {s.spo2 ? `${s.spo2}%` : '—'} &bull; {s.respRate ? `${s.respRate} brpm` : '—'}
                    </td>
                    <td className="p-3.5 text-slate-400 max-w-xs truncate" title={s.notes}>
                      {s.notes || '—'}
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
