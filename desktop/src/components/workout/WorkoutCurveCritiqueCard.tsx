import { Sparkles, RefreshCw } from 'lucide-react';
import type { CurveCritique } from '../../types/health';
import type { CurveCritiqueFallbackReason } from '../../services/geminiCurveCoach';

interface Props {
  critique: CurveCritique | null;
  loading: boolean;
  fallbackReason: CurveCritiqueFallbackReason | null;
  hasApiKey: boolean;
  onRegenerate: () => void;
  onOpenSettings?: () => void;
}

export function WorkoutCurveCritiqueCard({ critique, loading, fallbackReason, hasApiKey, onRegenerate, onOpenSettings }: Props) {
  let pill: { text: string; cls: string } | null = null;
  if (critique) {
    if (critique.source === 'gemini') {
      pill = { text: critique.model ?? 'gemini', cls: 'bg-emerald-500/15 text-emerald-300 border-emerald-400/30' };
    } else if (fallbackReason === 'invalid_json') {
      pill = { text: 'ออฟไลน์ (AI ตอบไม่สมบูรณ์)', cls: 'bg-amber-400/15 text-amber-300 border-amber-400/35' };
    } else {
      pill = { text: 'ออฟไลน์', cls: 'bg-slate-500/15 text-slate-300 border-slate-400/30' };
    }
  }

  return (
    <div className="crystal-card crystal-card-violet rounded-2xl p-4 space-y-3" data-testid="curve-critique">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex items-center gap-2 text-violet-300 text-xs font-bold">
          <Sparkles className="w-4 h-4" aria-hidden="true" />
          <span>AI Coach วิเคราะห์กราฟการออกกำลังกาย</span>
        </div>
        <div className="flex items-center gap-2">
          {pill && <span className={`px-2 py-0.5 rounded-full border text-[10px] font-bold ${pill.cls}`}>{pill.text}</span>}
          <button
            type="button"
            onClick={onRegenerate}
            disabled={loading}
            className="crystal-btn-ghost rounded-xl px-3 py-1.5 text-xs font-semibold inline-flex items-center gap-1.5 cursor-pointer disabled:opacity-50"
          >
            <RefreshCw className={`w-3.5 h-3.5 ${loading ? 'animate-spin' : ''}`} aria-hidden="true" />
            วิเคราะห์ใหม่
          </button>
        </div>
      </div>

      {loading && !critique ? (
        <div className="space-y-2 animate-pulse" aria-live="polite">
          <p className="text-[11px] text-slate-400">AI Coach กำลังวิเคราะห์พฤติกรรมกราฟ...</p>
          <div className="h-3 rounded bg-slate-500/20" />
          <div className="h-3 rounded bg-slate-500/20 w-5/6" />
          <div className="h-3 rounded bg-slate-500/20 w-2/3" />
        </div>
      ) : critique ? (
        <>
          <div className="bg-violet-500/10 border border-violet-400/25 rounded-xl px-3.5 py-2.5 text-sm font-bold text-white">{critique.headlineTh}</div>
          <div className="grid grid-cols-1 md:grid-cols-3 gap-2.5 text-[12px] leading-relaxed">
            <div>
              <div className="text-[10px] font-bold text-slate-400 mb-0.5">การคุมเพซ (Pacing)</div>
              <p className="text-slate-200">{critique.pacingTh}</p>
            </div>
            <div>
              <div className="text-[10px] font-bold text-slate-400 mb-0.5">แรงตามความชัน (Terrain)</div>
              <p className="text-slate-200">{critique.terrainTh}</p>
            </div>
            <div>
              <div className="text-[10px] font-bold text-slate-400 mb-0.5">ความล้า &amp; ฟื้นตัว (Fatigue)</div>
              <p className="text-slate-200">{critique.fatigueTh}</p>
            </div>
          </div>
          <div>
            <div className="text-[11px] font-bold text-slate-300 mb-1">คำแนะนำสำหรับซ้อมครั้งถัดไป:</div>
            <ol className="list-decimal pl-5 space-y-0.5 text-[12px] text-slate-200">
              {critique.recommendationsTh.map((r, i) => (
                <li key={i}>{r}</li>
              ))}
            </ol>
          </div>
        </>
      ) : null}

      <div className="flex flex-wrap items-center justify-between gap-2 text-[10px] text-slate-500">
        <span>หมายเหตุ: วิเคราะห์จากสรุปพฤติกรรมกราฟ (ไม่ส่งพิกัด GPS หรือชื่อไฟล์) เพื่อการฝึกซ้อมเท่านั้น ไม่ใช่คำแนะนำทางการแพทย์</span>
        {!hasApiKey && onOpenSettings && (
          <button type="button" onClick={onOpenSettings} className="text-violet-300 underline cursor-pointer">
            ตั้งค่า Gemini API Key
          </button>
        )}
      </div>
    </div>
  );
}
