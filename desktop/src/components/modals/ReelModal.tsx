import { type ChangeEvent, useEffect, useMemo, useRef, useState } from 'react';
import { Clapperboard, Download, Upload, X } from 'lucide-react';
import type { AllTelemetryState, MonthlyReelData, ToastType } from '../../types/health';
import { formatMonthTitleTh } from '../../utils/format';
import {
  computeMonthlyReelData,
  extractAvailableMonths,
  generateReelCaption,
} from '../../utils/telemetry';

interface ReelModalProps {
  isOpen: boolean;
  dates: string[];
  telemetry: Pick<AllTelemetryState, 'bodycompData' | 'workoutData' | 'nutritionData'>;
  onClose: () => void;
  onToast: (message: string, type?: ToastType) => void;
}

function drawRoundedRect(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  width: number,
  height: number,
  radius: number,
  fillStyle?: string,
  strokeStyle?: string,
  lineWidth?: number
) {
  ctx.beginPath();
  ctx.moveTo(x + radius, y);
  ctx.lineTo(x + width - radius, y);
  ctx.quadraticCurveTo(x + width, y, x + width, y + radius);
  ctx.lineTo(x + width, y + height - radius);
  ctx.quadraticCurveTo(x + width, y + height, x + width - radius, y + height);
  ctx.lineTo(x + radius, y + height);
  ctx.quadraticCurveTo(x, y + height, x, y + height - radius);
  ctx.lineTo(x, y + radius);
  ctx.quadraticCurveTo(x, y, x + radius, y);
  ctx.closePath();
  if (fillStyle) {
    ctx.fillStyle = fillStyle;
    ctx.fill();
  }
  if (strokeStyle && lineWidth) {
    ctx.strokeStyle = strokeStyle;
    ctx.lineWidth = lineWidth;
    ctx.stroke();
  }
}

function renderReelToCanvas(
  canvas: HTMLCanvasElement,
  data: MonthlyReelData,
  bgImage: HTMLImageElement | null
) {
  const ctx = canvas.getContext('2d');
  if (!ctx) return;

  const w = 1080;
  const h = 1920;
  canvas.width = w;
  canvas.height = h;

  if (bgImage) {
    const scale = Math.max(w / bgImage.width, h / bgImage.height);
    ctx.drawImage(
      bgImage,
      (w - bgImage.width * scale) / 2,
      (h - bgImage.height * scale) / 2,
      bgImage.width * scale,
      bgImage.height * scale
    );
    const og = ctx.createLinearGradient(0, 0, 0, h);
    og.addColorStop(0, 'rgba(6, 9, 17, 0.78)');
    og.addColorStop(0.5, 'rgba(6, 9, 17, 0.76)');
    og.addColorStop(1, 'rgba(6, 9, 17, 0.96)');
    ctx.fillStyle = og;
    ctx.fillRect(0, 0, w, h);
  } else {
    const bg = ctx.createLinearGradient(0, 0, w, h);
    bg.addColorStop(0, '#060911');
    bg.addColorStop(0.5, '#0A1224');
    bg.addColorStop(1, '#060911');
    ctx.fillStyle = bg;
    ctx.fillRect(0, 0, w, h);
    const g1 = ctx.createRadialGradient(200, 300, 20, 200, 300, 520);
    g1.addColorStop(0, 'rgba(56, 189, 248, 0.14)');
    g1.addColorStop(1, 'rgba(56, 189, 248, 0)');
    ctx.fillStyle = g1;
    ctx.fillRect(0, 0, w, h);
  }

  drawRoundedRect(ctx, 60, 80, 380, 48, 24, 'rgba(56, 189, 248, 0.16)', 'rgba(125, 211, 252, 0.4)', 2);
  ctx.font = '700 20px "Outfit", sans-serif';
  ctx.fillStyle = '#7DD3FC';
  ctx.fillText('HEALTHHUB CRYSTAL', 92, 111);
  ctx.font = '800 62px "Outfit", "Noto Sans Thai", sans-serif';
  ctx.fillStyle = '#FFFFFF';
  ctx.fillText(data.monthTitleTh, 60, 200);
  ctx.font = '500 22px "Outfit", "Noto Sans Thai", sans-serif';
  ctx.fillStyle = '#94A3B8';
  ctx.fillText('MONTHLY PERFORMANCE & TELEMETRY', 60, 240);

  // Card 1: Running
  drawRoundedRect(ctx, 60, 280, 960, 430, 32, 'rgba(14, 22, 39, 0.88)', 'rgba(56, 189, 248, 0.35)', 2);
  ctx.font = '700 22px "Outfit", "Noto Sans Thai", sans-serif';
  ctx.fillStyle = '#38BDF8';
  ctx.fillText('RUNNING & TRAIL SPOTLIGHT', 100, 335);
  ctx.font = '800 84px "Outfit", sans-serif';
  ctx.fillStyle = '#7DD3FC';
  ctx.fillText(data.runDistanceKm.toFixed(1), 100, 440);
  ctx.font = '700 36px "Outfit", sans-serif';
  ctx.fillStyle = '#94A3B8';
  ctx.fillText('km', 100 + ctx.measureText(data.runDistanceKm.toFixed(1)).width + 65, 440);
  ctx.font = '700 42px "Outfit", sans-serif';
  ctx.fillStyle = '#FFFFFF';
  ctx.fillText(`+${data.runElevationGainM} m`, 100, 560);
  ctx.fillText(`${Math.floor(data.runDurationMin / 60)}h ${data.runDurationMin % 60}m`, 430, 560);
  ctx.fillText(`${data.runSessionsCount} ครั้ง`, 740, 560);
  ctx.font = '500 20px "Outfit", "Noto Sans Thai", sans-serif';
  ctx.fillStyle = '#94A3B8';
  ctx.fillText('Elevation Gain', 100, 598);
  ctx.fillText('เวลาวิ่งสะสม', 430, 598);
  ctx.fillText('จำนวนเซสชัน', 740, 598);

  // Card 2: Energy Balance
  drawRoundedRect(ctx, 60, 740, 960, 370, 32, 'rgba(14, 22, 39, 0.88)', 'rgba(52, 211, 153, 0.35)', 2);
  ctx.font = '700 22px "Outfit", "Noto Sans Thai", sans-serif';
  ctx.fillStyle = '#34D399';
  ctx.fillText('METABOLIC & ENERGY BALANCE', 100, 795);
  const isDeficit = data.netBalanceKcal < 0;
  ctx.font = '800 60px "Outfit", "Noto Sans Thai", sans-serif';
  ctx.fillStyle = isDeficit ? '#34D399' : '#FBBF24';
  ctx.fillText(`${isDeficit ? '-' : '+'}${Math.abs(data.netBalanceKcal).toLocaleString()} kcal`, 100, 885);
  ctx.font = '700 24px "Outfit", "Noto Sans Thai", sans-serif';
  ctx.fillStyle = isDeficit ? '#6EE7B7' : '#FCD34D';
  ctx.fillText(isDeficit ? 'Calorie Deficit สุทธิ' : 'Calorie Surplus สุทธิ', 100, 925);

  drawRoundedRect(ctx, 100, 995, 390, 85, 20, 'rgba(56, 189, 248, 0.1)', 'rgba(56, 189, 248, 0.25)', 1.5);
  ctx.font = '500 18px "Outfit", "Noto Sans Thai", sans-serif';
  ctx.fillStyle = '#94A3B8';
  ctx.fillText('Intake รับเข้า', 125, 1028);
  ctx.font = '700 28px "Outfit", sans-serif';
  ctx.fillStyle = '#7DD3FC';
  ctx.fillText(`${data.totalIntakeKcal.toLocaleString()} kcal`, 125, 1064);

  drawRoundedRect(ctx, 510, 995, 410, 85, 20, 'rgba(251, 191, 36, 0.1)', 'rgba(251, 191, 36, 0.25)', 1.5);
  ctx.font = '500 18px "Outfit", "Noto Sans Thai", sans-serif';
  ctx.fillStyle = '#94A3B8';
  ctx.fillText('TDEE เผาผลาญรวม', 535, 1028);
  ctx.font = '700 28px "Outfit", sans-serif';
  ctx.fillStyle = '#FBBF24';
  ctx.fillText(`${data.totalBurnKcal.toLocaleString()} kcal`, 535, 1064);

  // Card 3: Total Time
  drawRoundedRect(ctx, 60, 1140, 960, 260, 32, 'rgba(14, 22, 39, 0.88)', 'rgba(251, 191, 36, 0.35)', 2);
  ctx.font = '700 22px "Outfit", "Noto Sans Thai", sans-serif';
  ctx.fillStyle = '#FBBF24';
  ctx.fillText('TOTAL TRAINING TIME', 100, 1195);
  ctx.font = '800 66px "Outfit", "Noto Sans Thai", sans-serif';
  ctx.fillStyle = '#FFFFFF';
  ctx.fillText(
    `${Math.floor(data.totalWorkoutDurationMin / 60)} ชม. ${data.totalWorkoutDurationMin % 60} นาที`,
    100,
    1285
  );
  ctx.font = '500 22px "Outfit", "Noto Sans Thai", sans-serif';
  ctx.fillStyle = '#94A3B8';
  ctx.fillText(`เฉลี่ย ~${(data.totalWorkoutDurationMin / 60 / 4.3).toFixed(1)} ชั่วโมงต่อสัปดาห์`, 100, 1335);

  // Card 4: Modalities
  drawRoundedRect(ctx, 60, 1430, 960, 340, 32, 'rgba(14, 22, 39, 0.88)', 'rgba(167, 139, 250, 0.35)', 2);
  ctx.font = '700 22px "Outfit", "Noto Sans Thai", sans-serif';
  ctx.fillStyle = '#A78BFA';
  ctx.fillText('ACTIVITY BREAKDOWN', 100, 1485);
  data.modalityStats.slice(0, 4).forEach((m, idx) => {
    const ry = 1545 + idx * 52;
    ctx.font = '700 24px "Outfit", "Noto Sans Thai", sans-serif';
    ctx.fillStyle = '#FFFFFF';
    ctx.fillText(`${m.emoji || '•'} ${m.type}`, 100, ry);
    const durStr =
      Math.floor(m.durationMin / 60) > 0
        ? `${Math.floor(m.durationMin / 60)}h ${m.durationMin % 60}m`
        : `${m.durationMin % 60}m`;
    ctx.font = '500 22px "Outfit", "Noto Sans Thai", sans-serif';
    ctx.fillStyle = '#CBD5E1';
    ctx.fillText(`${m.count} ครั้ง  •  ${durStr}  •  ${m.calories.toLocaleString()} kcal`, 520, ry);
  });

  ctx.font = '600 20px "Outfit", sans-serif';
  ctx.fillStyle = '#64748B';
  ctx.textAlign = 'center';
  ctx.fillText('HEALTHHUB CRYSTAL • FULL-TELEMETRY SUITE', w / 2, 1840);
  ctx.textAlign = 'left';
}

export function ReelModal({ isOpen, dates, telemetry, onClose, onToast }: ReelModalProps) {
  const months = useMemo(
    () => extractAvailableMonths(dates, telemetry.workoutData),
    [dates, telemetry.workoutData]
  );
  const [selectedMonth, setSelectedMonth] = useState<string>('');
  const [bgImage, setBgImage] = useState<HTMLImageElement | null>(null);
  const [photoLabel, setPhotoLabel] = useState('เลือกรูปถ่ายสำหรับพื้นหลัง (ภาพแนวตั้งสวยสุด)');
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const fileInputRef = useRef<HTMLInputElement | null>(null);

  useEffect(() => {
    if (isOpen && (!selectedMonth || !months.includes(selectedMonth))) {
      setSelectedMonth(months[0] || '2026-11');
    }
  }, [isOpen, months, selectedMonth]);

  const activeMonth = selectedMonth || months[0] || '2026-11';
  const reelData = useMemo(
    () => computeMonthlyReelData(activeMonth, dates, telemetry),
    [activeMonth, dates, telemetry]
  );
  const caption = useMemo(() => generateReelCaption(reelData), [reelData]);

  useEffect(() => {
    if (isOpen && canvasRef.current) {
      renderReelToCanvas(canvasRef.current, reelData, bgImage);
    }
  }, [isOpen, reelData, bgImage]);

  if (!isOpen) return null;

  const handlePhotoChange = (e: ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const reader = new FileReader();
    reader.onload = (ev) => {
      const img = new Image();
      img.onload = () => {
        setBgImage(img);
        setPhotoLabel(`รูปถ่าย: ${file.name.slice(0, 20)}...`);
      };
      img.src = String(ev.target?.result || '');
    };
    reader.readAsDataURL(file);
  };

  const handleClearPhoto = () => {
    setBgImage(null);
    setPhotoLabel('เลือกรูปถ่ายสำหรับพื้นหลัง (ภาพแนวตั้งสวยสุด)');
    if (fileInputRef.current) fileInputRef.current.value = '';
  };

  const handleCopyCaption = () => {
    if (!caption) return;
    navigator.clipboard
      .writeText(caption)
      .then(() => onToast('คัดลอกแคปชั่นสำหรับลง IG เรียบร้อยแล้ว', 'success'))
      .catch(() => onToast('ไม่สามารถคัดลอกได้อัตโนมัติ กรุณาคัดลอกด้วยตนเอง', 'error'));
  };

  const handleDownload = () => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const a = document.createElement('a');
    a.href = canvas.toDataURL('image/png');
    a.download = `HealthHub_Crystal_Reel_${activeMonth || 'showcase'}.png`;
    document.body.appendChild(a);
    a.click();
    document.body.removeChild(a);
  };

  const h = Math.floor(reelData.totalWorkoutDurationMin / 60);
  const m = reelData.totalWorkoutDurationMin % 60;
  const netKcal = Math.abs(reelData.netBalanceKcal).toLocaleString();

  return (
    <div
      role="dialog"
      aria-modal="true"
      onClick={(e) => {
        if (e.target === e.currentTarget) onClose();
      }}
      className="fixed inset-0 bg-black/80 backdrop-blur-md z-50 flex items-center justify-center p-3 sm:p-5 overflow-y-auto"
    >
      <div className="crystal-card rounded-3xl max-w-4xl w-full p-5 sm:p-6 space-y-5 max-h-[92vh] overflow-y-auto">
        <div className="flex items-center justify-between border-b border-white/[0.08] pb-3.5">
          <div className="flex items-center gap-3">
            <span className="w-9 h-9 rounded-xl bg-amber-400/15 border border-amber-400/30 flex items-center justify-center text-amber-300">
              <Clapperboard className="w-4 h-4" />
            </span>
            <div>
              <h3 className="text-base font-bold text-white">Monthly Crystal Reel Showcase (9:16 HD)</h3>
              <p className="text-xs text-slate-400">
                ส่งออกภาพสรุประยะวิ่ง, Elevation, Energy Balance และเวลาซ้อม 1080&times;1920
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="ปิด"
            className="w-8 h-8 rounded-full crystal-btn-ghost flex items-center justify-center cursor-pointer"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
          <div className="lg:col-span-7 space-y-4">
            <div className="crystal-well rounded-2xl p-4 space-y-2">
              <label htmlFor="reelMonthSelect" className="text-xs font-bold text-slate-300 block">
                เลือกเดือนที่ต้องการสรุป
              </label>
              <select
                id="reelMonthSelect"
                value={activeMonth}
                onChange={(e) => setSelectedMonth(e.target.value)}
                className="crystal-input w-full rounded-xl px-3 py-2 text-sm font-semibold cursor-pointer"
              >
                {months.map((mo) => (
                  <option key={mo} value={mo} className="bg-obsidian-card text-white">
                    {formatMonthTitleTh(mo)}
                  </option>
                ))}
              </select>
            </div>

            <div className="crystal-well rounded-2xl p-4 space-y-2.5">
              <div className="flex items-center justify-between">
                <span className="text-xs font-bold text-slate-300">รูปพื้นหลัง (Custom Background)</span>
                {bgImage && (
                  <button
                    type="button"
                    onClick={handleClearPhoto}
                    className="text-[11px] text-rose-400 hover:text-rose-300 cursor-pointer"
                  >
                    ลบรูป
                  </button>
                )}
              </div>
              <label className="flex items-center justify-center gap-2 px-4 py-2.5 rounded-xl bg-white/[0.03] border border-dashed border-white/20 hover:border-sky-400/60 cursor-pointer transition text-xs text-slate-300">
                <Upload className="w-4 h-4 text-sky-400" />
                <span>{photoLabel}</span>
                <input
                  ref={fileInputRef}
                  type="file"
                  accept="image/*"
                  onChange={handlePhotoChange}
                  className="hidden"
                />
              </label>
            </div>

            <div className="crystal-well rounded-2xl p-4 grid grid-cols-2 gap-2.5 text-xs tabular-nums">
              <div className="bg-white/[0.03] p-3 rounded-xl border border-sky-400/20">
                <span className="text-slate-400 text-[10px] block">ระยะวิ่งรวม</span>
                <span className="text-sm font-extrabold text-sky-300">{reelData.runDistanceKm.toFixed(1)} km</span>
                <span className="text-[10px] text-slate-400 block">
                  +{reelData.runElevationGainM} m ({reelData.runSessionsCount} รอบ)
                </span>
              </div>
              <div className="bg-white/[0.03] p-3 rounded-xl border border-emerald-400/20">
                <span className="text-slate-400 text-[10px] block">Intake vs TDEE</span>
                <span
                  className={`text-sm font-extrabold ${
                    reelData.netBalanceKcal < 0 ? 'text-emerald-300' : 'text-amber-300'
                  }`}
                >
                  {reelData.netBalanceKcal < 0 ? `-${netKcal} kcal Deficit` : `+${netKcal} kcal Surplus`}
                </span>
                <span className="text-[10px] text-slate-400 block">
                  In: {reelData.totalIntakeKcal.toLocaleString()} | TDEE: {reelData.totalBurnKcal.toLocaleString()}
                </span>
              </div>
              <div className="bg-white/[0.03] p-3 rounded-xl border border-amber-400/20">
                <span className="text-slate-400 text-[10px] block">เวลาซ้อมทั้งหมด</span>
                <span className="text-sm font-extrabold text-amber-300">
                  {h} ชม. {m} นาที
                </span>
              </div>
              <div className="bg-white/[0.03] p-3 rounded-xl border border-violet-400/20">
                <span className="text-slate-400 text-[10px] block">กิจกรรมหลัก</span>
                <span className="text-xs font-semibold text-slate-200">
                  {reelData.modalityStats.slice(0, 3).map((s) => s.type.split(' ')[0]).join(', ') || 'ยังไม่มีข้อมูล'}
                </span>
              </div>
            </div>

            <div className="crystal-well rounded-2xl p-4 space-y-2">
              <div className="flex items-center justify-between">
                <label htmlFor="reelCaptionText" className="text-xs font-bold text-slate-300">
                  แคปชั่น IG / Story
                </label>
                <button
                  type="button"
                  onClick={handleCopyCaption}
                  className="text-xs font-bold text-sky-300 hover:text-sky-200 cursor-pointer"
                >
                  คัดลอก
                </button>
              </div>
              <textarea
                id="reelCaptionText"
                rows={3}
                readOnly
                value={caption}
                className="crystal-input w-full rounded-xl p-2.5 text-xs text-slate-300"
              />
            </div>

            <button
              type="button"
              onClick={handleDownload}
              className="w-full py-3 px-4 rounded-xl crystal-btn-primary font-bold text-xs flex items-center justify-center gap-2 cursor-pointer"
            >
              <Download className="w-4 h-4" />
              <span>ดาวน์โหลดภาพ IG Reel (1080&times;1920 PNG)</span>
            </button>
          </div>

          <div className="lg:col-span-5 flex flex-col items-center">
            <div className="relative w-[260px] sm:w-[295px] aspect-[9/16] rounded-[30px] p-2 bg-gradient-to-b from-slate-700/80 via-slate-900 to-black shadow-2xl border border-white/15 flex items-center justify-center">
              <div className="relative w-full h-full rounded-[22px] overflow-hidden bg-black flex items-center justify-center">
                <canvas ref={canvasRef} width={1080} height={1920} className="w-full h-full object-contain" />
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}
