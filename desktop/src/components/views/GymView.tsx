import { Trophy } from 'lucide-react';
import type { GymEntry, GymMuscleFilter } from '../../types/health';
import { classifyMuscleGroup } from '../../utils/telemetry';

interface GymViewProps {
  gymData: GymEntry[];
  filter: GymMuscleFilter;
  onChangeFilter: (f: GymMuscleFilter) => void;
}

const GYM_FILTERS: Array<{ id: GymMuscleFilter; label: string }> = [
  { id: 'all', label: 'ทุกกล้ามเนื้อ' },
  { id: 'lower', label: 'ขา / ก้น / น่อง' },
  { id: 'push', label: 'อก / ไหล่ / Push' },
  { id: 'pull', label: 'หลัง / Pull' },
  { id: 'core', label: 'แกนกลาง / อื่นๆ' },
];

export function GymView({ gymData, filter, onChangeFilter }: GymViewProps) {
  const filtered =
    filter === 'all' ? gymData : gymData.filter((g) => classifyMuscleGroup(g.targetMuscle) === filter);

  const prMap = new Map<string, GymEntry>();
  filtered.forEach((g) => {
    if (g.topWeight <= 0) return;
    const key = g.exercise.trim();
    const prev = prMap.get(key);
    if (!prev || g.topWeight > prev.topWeight) prMap.set(key, g);
  });
  const topPrs = Array.from(prMap.values())
    .sort((a, b) => b.topWeight - a.topWeight)
    .slice(0, 8);

  return (
    <section className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-lg font-bold text-white">บันทึกเวทเทรนนิ่ง &amp; สถิติสูงสุด (Personal Records)</h2>
          <p className="text-xs text-slate-400">
            จัดกลุ่มตามวันที่ซ้อม กล้ามเนื้อเป้าหมาย ประวัติการไต่ระดับน้ำหนักจริง และ Coach Cues จาก GYM_CHECKLIST
          </p>
        </div>
        <div className="flex items-center gap-1.5 flex-wrap">
          {GYM_FILTERS.map((f) => (
            <button
              key={f.id}
              type="button"
              onClick={() => onChangeFilter(f.id)}
              className={`px-3 py-1.5 rounded-xl text-xs cursor-pointer transition ${
                filter === f.id
                  ? 'font-bold bg-amber-400/20 text-amber-300 border border-amber-400/40'
                  : 'font-semibold crystal-btn-ghost'
              }`}
            >
              {f.label}
            </button>
          ))}
        </div>
      </div>

      {/* Personal Records Wall */}
      <div className="crystal-card crystal-card-champagne rounded-3xl p-5 space-y-3.5">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2.5">
            <span className="w-8 h-8 rounded-xl bg-amber-400/15 border border-amber-400/30 flex items-center justify-center text-amber-300">
              <Trophy className="w-4 h-4" />
            </span>
            <div>
              <h3 className="text-sm font-bold text-white">สถิติสูงสุดแต่ละท่า (Top Lift Personal Records)</h3>
              <p className="text-[11px] text-slate-400">คำนวณอัตโนมัติจาก Max_Weight_kg ทุกเซสชัน</p>
            </div>
          </div>
          <span className="text-[10px] font-bold px-2.5 py-1 rounded-full bg-amber-400/15 text-amber-300 border border-amber-400/30">
            {filtered.length} บันทึก &bull; {prMap.size} ท่า
          </span>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3 tabular-nums">
          {topPrs.length > 0 ? (
            topPrs.map((pr) => (
              <div
                key={pr.exercise}
                className="crystal-well rounded-2xl p-3.5 border border-amber-400/20 flex flex-col justify-between gap-1"
              >
                <div className="flex items-start justify-between gap-2">
                  <span className="text-xs font-bold text-white leading-snug">{pr.exercise}</span>
                  <span className="text-sm font-extrabold text-amber-300 font-mono shrink-0">{pr.topWeight} kg</span>
                </div>
                <div className="text-[10px] text-sky-300 truncate">{pr.targetMuscle || 'Strength'}</div>
                <div className="text-[10px] text-slate-500 font-mono">
                  {pr.setsReps} &bull; {pr.date}
                </div>
              </div>
            ))
          ) : (
            <div className="text-xs text-slate-400 col-span-full">ยังไม่มีข้อมูลน้ำหนักสูงสุดในหมวดนี้</div>
          )}
        </div>
      </div>

      {/* Chronological Strength Log Table */}
      <div className="crystal-card rounded-3xl overflow-hidden">
        <div className="overflow-x-auto max-h-[540px]">
          <table className="w-full text-left border-collapse crystal-table text-xs tabular-nums">
            <thead className="text-[11px] uppercase tracking-wider text-slate-400">
              <tr>
                <th className="p-3.5">วันที่ / วัน</th>
                <th className="p-3.5">สถานะ</th>
                <th className="p-3.5">ท่าฝึก</th>
                <th className="p-3.5">กล้ามเนื้อเป้าหมาย</th>
                <th className="p-3.5">เซ็ต &times; ครั้ง</th>
                <th className="p-3.5">Max (kg)</th>
                <th className="p-3.5">น้ำหนักจริงแต่ละเซ็ต</th>
                <th className="p-3.5">Coach Cues &amp; Volume</th>
              </tr>
            </thead>
            <tbody>
              {filtered.length === 0 ? (
                <tr>
                  <td colSpan={8} className="p-8 text-center text-slate-500">
                    ไม่มีข้อมูลเวทเทรนนิ่งในหมวดนี้
                  </td>
                </tr>
              ) : (
                filtered.map((g, idx) => (
                  <tr key={`${g.logId}-${g.date}-${g.exercise}-${idx}`}>
                    <td className="p-3.5 whitespace-nowrap">
                      <div className="text-white font-mono font-semibold">{g.date || '—'}</div>
                      <div className="text-[10px] text-slate-400">{g.dayOfWeek}</div>
                    </td>
                    <td className="p-3.5 whitespace-nowrap">
                      {g.done ? (
                        <span className="px-2 py-0.5 rounded-full bg-emerald-400/15 text-emerald-300 border border-emerald-400/30 text-[10px] font-bold">
                          Done
                        </span>
                      ) : (
                        <span className="px-2 py-0.5 rounded-full bg-white/5 text-slate-400 border border-white/10 text-[10px]">
                          Planned
                        </span>
                      )}
                    </td>
                    <td className="p-3.5 font-semibold text-white min-w-[160px]">{g.exercise}</td>
                    <td className="p-3.5 text-sky-300 whitespace-nowrap">{g.targetMuscle || '—'}</td>
                    <td className="p-3.5 text-slate-200 font-mono whitespace-nowrap">{g.setsReps}</td>
                    <td className="p-3.5 text-amber-300 font-extrabold font-mono whitespace-nowrap">
                      {g.topWeight > 0 ? `${g.topWeight} kg` : 'BW'}
                    </td>
                    <td className="p-3.5 text-slate-300 font-mono text-[11px] max-w-[200px] truncate" title={g.actualWeights}>
                      {g.actualWeights || '—'}
                    </td>
                    <td className="p-3.5 text-slate-400 text-[11px] max-w-md">{g.cues || '—'}</td>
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
