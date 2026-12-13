import { useEffect, useMemo, useState } from 'react';
import { Area, CartesianGrid, ComposedChart, Line, ReferenceDot, ReferenceLine, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts';
import type { ChartPoint, CurveSummary } from '../../types/health';
import { CRYSTAL_AXIS_TICK, CRYSTAL_GRID_STROKE, CRYSTAL_TOOLTIP_STYLE } from '../chartTheme';
import { fmtDuration, fmtPace } from './curveFormat';

type SeriesId = 'alt' | 'hr' | 'pace' | 'cad';

const SERIES: Array<{ id: SeriesId; label: string; color: string }> = [
  { id: 'alt', label: 'ความชัน', color: '#10B981' },
  { id: 'hr', label: 'หัวใจ (HR)', color: '#F43F5E' },
  { id: 'pace', label: 'เพซ', color: '#38BDF8' },
  { id: 'cad', label: 'รอบขา', color: '#A78BFA' },
];

function useIsDark(): boolean {
  const read = () => typeof document !== 'undefined' && document.documentElement.classList.contains('dark');
  const [dark, setDark] = useState(read);
  useEffect(() => {
    if (typeof MutationObserver === 'undefined') return;
    const obs = new MutationObserver(() => setDark(read()));
    obs.observe(document.documentElement, { attributes: true, attributeFilter: ['class'] });
    return () => obs.disconnect();
  }, []);
  return dark;
}

/** Split label for the tooltip header (km splits matched by distance, quarters by time). */
export function splitLabelFor(point: ChartPoint, summary: CurveSummary): string | null {
  const splits = summary.splits;
  if (!splits.length) return null;
  if (splits[0].kind === 'km') {
    if (point.dKm === null) return null;
    let acc = 0;
    for (const s of splits) {
      acc += s.distM ?? 0;
      if (point.dKm * 1000 <= acc) return `Split #${s.i} (km)`;
    }
    return `Split #${splits[splits.length - 1].i} (km)`;
  }
  const total = summary.session.movingSec || 1;
  return `Q${Math.min(4, Math.floor((point.t / total) * 4) + 1)}`;
}

function gradeChip(g: number | null): { text: string; cls: string } | null {
  if (g === null) return null;
  const sign = g > 0 ? '+' : '';
  if (g > 3) return { text: `ขึ้นชัน ${sign}${g.toFixed(1)}%`, cls: '#FDA4AF' };
  if (g < -3) return { text: `ลงชัน ${g.toFixed(1)}%`, cls: '#7DD3FC' };
  return { text: `ทางราบ ${sign}${g.toFixed(1)}%`, cls: '#CBD5E1' };
}

interface TooltipProps {
  active?: boolean;
  payload?: Array<{ payload: ChartPoint }>;
  summary: CurveSummary;
  cadUnit: string;
}

function CurveChartTooltip({ active, payload, summary, cadUnit }: TooltipProps) {
  if (!active || !payload?.length) return null;
  const p = payload[0].payload;
  const split = splitLabelFor(p, summary);
  const chip = gradeChip(p.grade);
  const row = (color: string, text: string) => (
    <div style={{ color: '#F8FAFC', display: 'flex', alignItems: 'center', gap: 6, fontSize: 12 }}>
      <span style={{ width: 8, height: 8, borderRadius: 999, background: color, display: 'inline-block' }} />
      {text}
    </div>
  );
  return (
    <div style={{ ...CRYSTAL_TOOLTIP_STYLE, padding: '8px 10px', color: '#F8FAFC' }}>
      <div style={{ color: '#CBD5E1', fontSize: 11, fontWeight: 700, marginBottom: 4 }}>
        เวลา {fmtDuration(p.t)}
        {p.dKm !== null ? ` • กม. ${p.dKm.toFixed(2)}` : ''}
      </div>
      {(split || chip) && (
        <div style={{ color: '#94A3B8', fontSize: 11, marginBottom: 4 }}>
          {split}
          {chip && <span style={{ marginLeft: 6, color: chip.cls, fontWeight: 700 }}>{chip.text}</span>}
        </div>
      )}
      {row('#F43F5E', p.hr !== null ? `หัวใจ: ${p.hr} bpm` : 'หัวใจ: — (สัญญาณขาด)')}
      {row('#38BDF8', p.pace !== null ? `เพซ: ${p.pace > 15 ? '>15:00' : fmtPace(p.pace)} /km` : 'เพซ: —')}
      {row('#A78BFA', p.cad !== null ? `รอบขา: ${p.cad} ${cadUnit}` : 'รอบขา: —')}
      {row('#10B981', p.alt !== null ? `ความสูง: ${Math.round(p.alt)} m` : 'ความสูง: —')}
    </div>
  );
}

interface Props {
  points: ChartPoint[];
  summary: CurveSummary;
}

export function WorkoutCurveChart({ points, summary }: Props) {
  const dark = useIsDark();
  const cov = summary.session.coverage;
  const available: Record<SeriesId, boolean> = {
    alt: cov.altitudePct >= 1,
    hr: cov.hrPct >= 1,
    pace: cov.speedPct >= 1,
    cad: cov.cadencePct >= 1,
  };
  const [enabled, setEnabled] = useState<Record<SeriesId, boolean>>({ alt: true, hr: true, pace: true, cad: true });
  const show = (id: SeriesId) => enabled[id] && available[id];
  const anyShown = SERIES.some((s) => show(s.id));
  const cadUnit = summary.session.sport === 'cycling' ? 'rpm' : 'spm';

  const data = useMemo(() => points.map((p) => ({ ...p, paceView: p.pace !== null ? Math.min(p.pace, 15) : null })), [points]);
  const hrVals = points.map((p) => p.hr).filter((v): v is number => v !== null);
  const cadVals = points.map((p) => p.cad).filter((v): v is number => v !== null);
  const hrDomain: [number, number] = hrVals.length ? [Math.max(40, Math.min(...hrVals) - 10), Math.max(...hrVals) + 10] : [40, 200];
  const cadDomain: [number, number] = cadVals.length ? [Math.max(80, Math.min(...cadVals) - 15), Math.max(...cadVals) + 15] : [80, 220];

  const rec = summary.hrRecovery60s;
  const peakPoint = useMemo(() => {
    if (rec.peakHr === null || rec.peakAtSec === null) return null;
    let best: ChartPoint | null = null;
    for (const p of points) {
      if (p.hr === null) continue;
      if (best === null || Math.abs(p.t - (rec.peakAtSec as number)) < Math.abs(best.t - (rec.peakAtSec as number))) best = p;
    }
    return best;
  }, [points, rec.peakHr, rec.peakAtSec]);

  const grid = dark ? CRYSTAL_GRID_STROKE : 'rgba(15, 23, 42, 0.08)';
  const paceColor = dark ? '#38BDF8' : '#0284C7';
  const splitLines = summary.splits.length > 0 && summary.splits.length <= 25 && summary.splits[0].kind === 'km';
  const splitXs = useMemo(() => {
    if (!splitLines) return [];
    // km boundaries expressed on the time axis via the nearest chart point by distance
    const xs: number[] = [];
    let acc = 0;
    for (const s of summary.splits.slice(0, -1)) {
      acc += s.distM ?? 0;
      const target = acc / 1000;
      let best: ChartPoint | null = null;
      for (const p of points) {
        if (p.dKm === null) continue;
        if (best === null || Math.abs(p.dKm - target) < Math.abs((best.dKm as number) - target)) best = p;
      }
      if (best) xs.push(best.t);
    }
    return xs;
  }, [splitLines, summary.splits, points]);

  return (
    <div className="space-y-2" data-testid="curve-chart">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="text-[11px] text-slate-400">
          {summary.session.distM !== null && cov.distancePct >= 80
            ? 'แกนเวลาเคลื่อนที่ (Moving Time) • ชี้จุดเพื่อดูระยะ km และช่วง Split'
            : 'แกนเวลาเคลื่อนที่ (Moving Time)'}
        </p>
        <div className="flex flex-wrap gap-1.5" role="group" aria-label="เลือกเส้นกราฟ">
          {SERIES.map((s) => {
            const on = show(s.id);
            return (
              <button
                key={s.id}
                type="button"
                disabled={!available[s.id]}
                aria-pressed={on}
                onClick={() => setEnabled((e) => ({ ...e, [s.id]: !e[s.id] }))}
                className={`px-2.5 py-1 rounded-full text-[11px] font-semibold border transition cursor-pointer disabled:opacity-40 disabled:cursor-not-allowed ${
                  on ? 'text-white' : 'text-slate-400 crystal-btn-ghost'
                }`}
                style={on ? { background: `${s.color}33`, borderColor: `${s.color}88` } : undefined}
                title={available[s.id] ? undefined : 'ไม่มีข้อมูล'}
              >
                {s.label}
                {!available[s.id] ? ' (ไม่มีข้อมูล)' : ''}
              </button>
            );
          })}
        </div>
      </div>
      {!anyShown ? (
        <div className="crystal-well rounded-2xl p-6 text-center text-xs text-slate-400">เลือกอย่างน้อย 1 เส้นกราฟเพื่อแสดงผล</div>
      ) : (
        <div className="crystal-well rounded-2xl p-3 h-[280px] sm:h-[320px]">
          <ResponsiveContainer width="100%" height="100%">
            <ComposedChart data={data} margin={{ top: 10, right: 6, left: -6, bottom: 0 }}>
              <defs>
                <linearGradient id="curveAltFill" x1="0" y1="0" x2="0" y2="1">
                  <stop offset="0%" stopColor="rgba(16, 185, 129, 0.22)" />
                  <stop offset="100%" stopColor="rgba(16, 185, 129, 0.02)" />
                </linearGradient>
              </defs>
              <CartesianGrid stroke={grid} vertical={false} />
              <XAxis dataKey="t" tick={CRYSTAL_AXIS_TICK} axisLine={false} tickLine={false} tickFormatter={(v: number) => fmtDuration(v)} minTickGap={36} />
              <YAxis yAxisId="alt" hide domain={['dataMin - 15', 'dataMax + 25']} />
              <YAxis yAxisId="hr" tick={{ fill: '#F43F5E', fontSize: 11 }} axisLine={false} tickLine={false} width={38} domain={hrDomain} hide={!show('hr')} />
              <YAxis
                yAxisId="pace"
                orientation="right"
                reversed
                tick={{ fill: paceColor, fontSize: 11 }}
                axisLine={false}
                tickLine={false}
                width={42}
                domain={['dataMin', 'dataMax']}
                tickFormatter={(v: number) => fmtPace(v)}
                hide={!show('pace')}
              />
              <YAxis yAxisId="cad" hide domain={cadDomain} />
              <Tooltip content={<CurveChartTooltip summary={summary} cadUnit={cadUnit} />} />
              {splitXs.map((x) => (
                <ReferenceLine key={x} x={x} stroke="rgba(148,163,184,0.16)" strokeDasharray="2 4" yAxisId="hr" />
              ))}
              {show('alt') && (
                <Area yAxisId="alt" type="monotone" dataKey="alt" stroke="#10B981" strokeOpacity={0.65} strokeWidth={1.25} fill="url(#curveAltFill)" connectNulls={false} isAnimationActive={false} />
              )}
              {show('hr') && <Line yAxisId="hr" type="monotone" dataKey="hr" stroke="#F43F5E" strokeWidth={2} dot={false} connectNulls={false} isAnimationActive={false} />}
              {show('pace') && <Line yAxisId="pace" type="monotone" dataKey="paceView" stroke={paceColor} strokeWidth={2} dot={false} connectNulls={false} isAnimationActive={false} />}
              {show('cad') && (
                <Line yAxisId="cad" type="monotone" dataKey="cad" stroke="#A78BFA" strokeWidth={1.6} strokeDasharray="4 2" dot={false} connectNulls={false} isAnimationActive={false} />
              )}
              {show('hr') && peakPoint && rec.peakHr !== null && (
                <ReferenceDot yAxisId="hr" x={peakPoint.t} y={rec.peakHr} r={5} fill="#F43F5E" stroke="#F8FAFC" strokeWidth={2} label={{ value: `Peak ${rec.peakHr}`, position: 'top', fill: '#F43F5E', fontSize: 11 }} />
              )}
            </ComposedChart>
          </ResponsiveContainer>
        </div>
      )}
    </div>
  );
}
