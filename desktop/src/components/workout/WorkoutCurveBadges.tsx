import { useState } from 'react';
import { AlertOctagon, AlertTriangle, CheckCircle2 } from 'lucide-react';
import type { CurveSummary, TerrainBucket } from '../../types/health';
import {
  cadenceLevel,
  cadenceStatusTh,
  driftLevel,
  driftStatusTh,
  fmtDuration,
  fmtPace,
  recoveryLevel,
  recoveryStatusTh,
  TONE_CLASS,
} from './curveFormat';
import type { Level } from './curveFormat';

function Pill({ level }: { level: Level }) {
  const Icon = level.tone === 'good' ? CheckCircle2 : level.tone === 'warn' ? AlertTriangle : AlertOctagon;
  return (
    <span className={`inline-flex items-center gap-1 px-2 py-0.5 rounded-full border text-[10px] font-bold ${TONE_CLASS[level.tone]}`}>
      <Icon className="w-3 h-3" aria-hidden="true" />
      {level.label}
    </span>
  );
}

const AMBER_PILL = 'inline-flex px-2 py-0.5 rounded-full border text-[10px] font-bold bg-amber-400/15 text-amber-300 border-amber-400/35';

export function WorkoutCurveBadges({ summary }: { summary: CurveSummary }) {
  const d = summary.cardiacDrift;
  const c = summary.cadenceDecay;
  const r = summary.hrRecovery60s;
  const unit = summary.session.sport === 'cycling' ? 'rpm' : 'spm';
  const nearEnd = summary.flags.includes('peak_near_end');

  return (
    <div className="grid grid-cols-1 md:grid-cols-3 gap-3.5 tabular-nums" data-testid="curve-badges">
      <div className="crystal-card rounded-2xl p-4 space-y-1.5">
        <div className="flex items-center justify-between gap-2">
          <span className="text-[11px] text-slate-400 font-semibold">Cardiac Drift</span>
          {d.status === 'ok' && d.pct !== null && <Pill level={driftLevel(d.pct)} />}
        </div>
        <div className="text-2xl font-extrabold text-white">{d.pct !== null ? `${d.pct > 0 ? '+' : ''}${d.pct.toFixed(1)}%` : '—'}</div>
        {d.status === 'ok' ? (
          <div className="text-[11px] text-slate-400 space-y-1">
            <div>
              EF {d.ef1} → {d.ef2}
              {d.pct !== null && d.pct < 0 ? ' • หัวใจคงที่/ลดลงเทียบความเร็ว' : ''}
            </div>
            {d.terrainConfounded && (
              <div className="space-y-1">
                <span className={AMBER_PILL}>terrain</span>
                <div>ความชันครึ่งแรก/หลังต่างกัน &gt;50m อาจมีผลต่อค่าดริฟต์</div>
              </div>
            )}
          </div>
        ) : (
          <div className="text-[11px] text-slate-400">{driftStatusTh(d.status)}</div>
        )}
      </div>

      <div className="crystal-card rounded-2xl p-4 space-y-1.5">
        <div className="flex items-center justify-between gap-2">
          <span className="text-[11px] text-slate-400 font-semibold">Cadence Decay</span>
          {c.status === 'ok' && c.pct !== null && <Pill level={cadenceLevel(c.pct)} />}
        </div>
        <div className="text-2xl font-extrabold text-white">{c.pct !== null ? `${c.pct.toFixed(1)}%` : '—'}</div>
        {c.status === 'ok' ? (
          <div className="text-[11px] text-slate-400">
            20% แรก {c.first20} → 20% ท้าย {c.last20} {unit}
          </div>
        ) : (
          <div className="text-[11px] text-slate-400">{cadenceStatusTh(c.status)}</div>
        )}
        {c.overstride.flag && (
          <div className="space-y-1">
            <span className={AMBER_PILL}>Downhill Overstride</span>
            <div className="text-[11px] text-slate-400">
              ลงเขารอบขา {c.overstride.downCad} vs ทางราบ {c.overstride.flatCad} {unit} • ก้าว {c.overstride.downStrideM}m vs{' '}
              {c.overstride.flatStrideM}m
            </div>
          </div>
        )}
      </div>

      <div className="crystal-card rounded-2xl p-4 space-y-1.5">
        <div className="flex items-center justify-between gap-2">
          <span className="text-[11px] text-slate-400 font-semibold">60s HR Recovery</span>
          {r.status === 'ok' && r.dropBpm !== null && <Pill level={recoveryLevel(r.dropBpm)} />}
        </div>
        <div className="text-2xl font-extrabold text-white">
          {r.dropBpm !== null ? `${r.dropBpm >= 0 ? '-' : '+'}${Math.abs(r.dropBpm)} bpm` : '—'}
        </div>
        {r.status === 'ok' ? (
          <div className="text-[11px] text-slate-400 space-y-1">
            <div>
              Peak {r.peakHr} → หลัง 60 วิ {r.hrAt60} bpm
            </div>
            {r.dropBpm !== null && r.dropBpm < 12 && <div>มักเกิดจากการยังออกแรงต่อเนื่องหลังพีค</div>}
          </div>
        ) : (
          <div className="text-[11px] text-slate-400">{recoveryStatusTh(r.status, r.postPeakSec)}</div>
        )}
        {nearEnd && (
          <div className="space-y-1">
            <span className="inline-flex px-2 py-0.5 rounded-full border text-[10px] font-bold bg-sky-400/15 text-sky-300 border-sky-400/35">
              พีคใกล้จบ
            </span>
            <div className="text-[11px] text-slate-400">จุด HR สูงสุดอยู่ช่วงท้าย (&lt;2 นาทีก่อนจบ)</div>
          </div>
        )}
        <div className="text-[10px] text-slate-500">ค่าเชิงพฤติกรรมฝึกซ้อม ไม่ใช่เกณฑ์วินิจฉัยทางการแพทย์</div>
      </div>
    </div>
  );
}

const BUCKETS: Array<{ id: 'up' | 'flat' | 'down'; label: string; color: string }> = [
  { id: 'up', label: 'ขึ้นชัน > +3%', color: '#F43F5E' },
  { id: 'flat', label: 'ทางราบ ±3%', color: '#38BDF8' },
  { id: 'down', label: 'ลงชัน < -3%', color: '#10B981' },
];

export function WorkoutCurveTerrain({ summary }: { summary: CurveSummary }) {
  const t = summary.terrain;
  return (
    <div className="crystal-well rounded-2xl p-4 space-y-3" data-testid="curve-terrain">
      <h4 className="text-xs font-bold text-white">สัดส่วนตามความชัน (Terrain Breakdown)</h4>
      {t.status !== 'ok' ? (
        <p className="text-[11px] text-slate-400">ไม่มีข้อมูลความสูง/ระยะทางเพียงพอสำหรับแยกช่วงความชัน (ต้อง ≥60%)</p>
      ) : (
        <>
          <div className="h-2 rounded-full overflow-hidden flex bg-slate-700/30" role="img" aria-label="สัดส่วนเวลาตามความชัน">
            {BUCKETS.map((b) => {
              const v: TerrainBucket | null = t[b.id];
              return v ? <div key={b.id} style={{ width: `${v.pctTime}%`, background: b.color }} /> : null;
            })}
          </div>
          <table className="w-full text-xs tabular-nums text-left">
            <thead className="text-[10px] uppercase tracking-wider text-slate-400">
              <tr>
                <th className="py-1 pr-2">ช่วงความชัน</th>
                <th className="py-1 pr-2">เวลา (%)</th>
                <th className="py-1 pr-2">เพซ</th>
                <th className="py-1 pr-2">HR</th>
                <th className="py-1 pr-2">รอบขา</th>
                <th className="py-1">เกรดเฉลี่ย</th>
              </tr>
            </thead>
            <tbody>
              {BUCKETS.map((b) => {
                const v = t[b.id];
                return v ? (
                  <tr key={b.id}>
                    <td className="py-1 pr-2 text-slate-300">
                      <span className="inline-block w-2 h-2 rounded-full mr-1.5" style={{ background: b.color }} />
                      {b.label}
                    </td>
                    <td className="py-1 pr-2 text-slate-200">{v.pctTime}%</td>
                    <td className="py-1 pr-2 text-slate-200">{fmtPace(v.pace)}/km</td>
                    <td className="py-1 pr-2 text-slate-200">{v.hr ?? '—'}</td>
                    <td className="py-1 pr-2 text-slate-200">{v.cad ?? '—'}</td>
                    <td className="py-1 text-slate-200">{v.gradePct ?? '—'}%</td>
                  </tr>
                ) : (
                  <tr key={b.id}>
                    <td className="py-1 pr-2 text-slate-400">{b.label}</td>
                    <td colSpan={5} className="py-1 text-slate-500">
                      &lt; 30 วินาที (ข้อมูลไม่พอประเมิน)
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </>
      )}
    </div>
  );
}

export function WorkoutCurveSplits({ summary }: { summary: CurveSummary }) {
  const [showAll, setShowAll] = useState(false);
  const splits = summary.splits;
  const kind = splits[0]?.kind ?? 'km';
  const visible = showAll || splits.length <= 10 ? splits : splits.slice(0, 6);
  const flags = summary.flags;
  return (
    <div className="crystal-well rounded-2xl p-4 space-y-2.5" data-testid="curve-splits">
      <h4 className="text-xs font-bold text-white">
        {kind === 'km' ? `Splits รายกิโลเมตร (${splits.length})` : 'Splits 4 ช่วงเวลา (Quarter Fallback)'}
      </h4>
      <div className="flex flex-wrap gap-1.5">
        {flags.includes('positive_split') && <span className={AMBER_PILL}>Positive Split (ครึ่งหลังช้าลง)</span>}
        {flags.includes('negative_split') && (
          <span className="inline-flex px-2 py-0.5 rounded-full border text-[10px] font-bold bg-emerald-500/15 text-emerald-300 border-emerald-400/30">
            Negative Split (ครึ่งหลังเร็วขึ้น)
          </span>
        )}
        {flags.includes('late_fade') && (
          <span className="inline-flex px-2 py-0.5 rounded-full border text-[10px] font-bold bg-rose-500/15 text-rose-300 border-rose-400/35">
            Late Fade (กม.ท้ายช้าลง &gt;8%)
          </span>
        )}
      </div>
      <div className="max-h-52 overflow-y-auto">
        <table className="w-full text-xs tabular-nums text-left crystal-table">
          <thead className="text-[10px] uppercase tracking-wider text-slate-400">
            <tr>
              <th className="py-1 pr-2">#</th>
              <th className="py-1 pr-2">ระยะ</th>
              <th className="py-1 pr-2">เวลา</th>
              <th className="py-1 pr-2">เพซ</th>
              <th className="py-1 pr-2">HR</th>
              <th className="py-1 pr-2">รอบขา</th>
              <th className="py-1 pr-2">D+ / D-</th>
              <th className="py-1">เกรด %</th>
            </tr>
          </thead>
          <tbody>
            {visible.map((s) => (
              <tr key={s.i}>
                <td className="py-1 pr-2 text-slate-300">
                  {s.i}
                  {s.partial && <span className="ml-1 text-[9px] text-slate-500">ไม่เต็มกม.</span>}
                </td>
                <td className="py-1 pr-2 text-slate-200">{s.distM !== null ? `${(s.distM / 1000).toFixed(2)} km` : '—'}</td>
                <td className="py-1 pr-2 text-slate-200">{fmtDuration(s.durSec)}</td>
                <td className="py-1 pr-2 text-amber-300">{fmtPace(s.pace)}</td>
                <td className="py-1 pr-2 text-rose-300">{s.hr ?? '—'}</td>
                <td className="py-1 pr-2 text-violet-300">{s.cad ?? '—'}</td>
                <td className="py-1 pr-2 text-slate-200">
                  +{s.gainM} / -{s.lossM}
                </td>
                <td className="py-1 text-slate-200">{s.gradePct ?? '—'}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {splits.length > 10 && (
        <button type="button" onClick={() => setShowAll((v) => !v)} className="crystal-btn-ghost rounded-xl px-3 py-1 text-[11px] font-semibold cursor-pointer">
          {showAll ? 'ย่อรายการ' : `แสดงครบทั้ง ${splits.length} splits`}
        </button>
      )}
    </div>
  );
}
