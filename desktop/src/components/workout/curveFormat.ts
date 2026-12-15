import type { MetricStatus, ParseWarningCode } from '../../types/health';

export type Tone = 'good' | 'warn' | 'bad';

export interface Level {
  label: string;
  tone: Tone;
}

export function fmtPace(p: number | null | undefined): string {
  if (p === null || p === undefined || !Number.isFinite(p)) return '—';
  let m = Math.floor(p);
  let s = Math.round((p - m) * 60);
  if (s === 60) {
    m += 1;
    s = 0;
  }
  return `${m}:${String(s).padStart(2, '0')}`;
}

export function fmtDuration(sec: number | null | undefined): string {
  if (sec === null || sec === undefined || !Number.isFinite(sec)) return '—';
  const t = Math.max(0, Math.round(sec));
  const h = Math.floor(t / 3600);
  const m = Math.floor((t % 3600) / 60);
  const s = t % 60;
  return h > 0 ? `${h}:${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}` : `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
}

export function fmtBytes(n: number | null): string {
  if (n === null) return '—';
  if (n < 1024) return `${n} B`;
  if (n < 1024 * 1024) return `${Math.round(n / 1024)} KB`;
  return `${(n / 1024 / 1024).toFixed(1)} MB`;
}

export function fmtBangkok(iso: string): string {
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return '—';
  return new Intl.DateTimeFormat('th-TH', {
    timeZone: 'Asia/Bangkok',
    day: 'numeric',
    month: 'short',
    year: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  }).format(d);
}

export function driftLevel(pct: number): Level {
  if (pct < 5) return { label: 'คุมได้ดี', tone: 'good' };
  if (pct <= 10) return { label: 'ปานกลาง', tone: 'warn' };
  return { label: 'ดริฟต์สูง', tone: 'bad' };
}

export function cadenceLevel(pct: number): Level {
  if (pct <= 3) return { label: 'รอบขาคงที่', tone: 'good' };
  if (pct <= 7) return { label: 'ล้าเล็กน้อย', tone: 'warn' };
  return { label: 'รอบขาตกชัด', tone: 'bad' };
}

export function recoveryLevel(dropBpm: number): Level {
  if (dropBpm >= 25) return { label: 'ฟื้นตัวดี', tone: 'good' };
  if (dropBpm >= 12) return { label: 'พอใช้', tone: 'warn' };
  return { label: 'ลดลงน้อย', tone: 'bad' };
}

export const TONE_CLASS: Record<Tone, string> = {
  good: 'bg-emerald-500/15 text-emerald-300 border-emerald-400/30',
  warn: 'bg-amber-400/15 text-amber-300 border-amber-400/35',
  bad: 'bg-rose-500/15 text-rose-300 border-rose-400/35',
};

export function driftStatusTh(s: MetricStatus): string {
  switch (s) {
    case 'too_short':
      return 'เซสชันสั้นกว่า 20 นาทีหลังวอร์มอัพ';
    case 'insufficient_hr':
      return 'ข้อมูลหัวใจไม่ครบ (ต้อง ≥60%)';
    case 'insufficient_speed':
      return 'ไม่มีข้อมูลความเร็วเพียงพอ';
    case 'zero_baseline':
      return 'ค่าฐานครึ่งแรกคำนวณไม่ได้';
    default:
      return 'ข้อมูลไม่เพียงพอ';
  }
}

export function cadenceStatusTh(s: MetricStatus): string {
  switch (s) {
    case 'too_short':
      return 'เซสชันสั้นกว่า 10 นาที';
    case 'insufficient_cadence':
      return 'ข้อมูลรอบขาไม่ครบใน 20% แรก/ท้าย';
    default:
      return 'ข้อมูลไม่เพียงพอ';
  }
}

export function recoveryStatusTh(s: MetricStatus, postPeakSec: number): string {
  if (s === 'insufficient_post_peak') return `เหลือข้อมูลหลังพีค ${postPeakSec} วิ (ต้อง ≥60 วิ)`;
  return 'ข้อมูลหัวใจไม่เพียงพอ';
}

export const WARNING_TH: Partial<Record<ParseWarningCode | string, string>> = {
  CRC_MISMATCH: 'ค่า CRC ไม่ตรง (อ่านข้อมูลที่กู้ได้)',
  TRUNCATED: 'ไฟล์ไม่สมบูรณ์ (แสดงข้อมูลเท่าที่อ่านได้)',
  CHAINED_FIT_IGNORED: 'อ่านเฉพาะเซสชันแรกในไฟล์ FIT',
  CADENCE_DOUBLED: 'ปรับรอบขาเป็น 2 ข้างอัตโนมัติ',
  SPEED_DERIVED_FROM_DISTANCE: 'คำนวณความเร็วจากระยะทาง',
  DISTANCE_DERIVED_FROM_SPEED: 'ประมาณระยะทางจากความเร็ว',
  DISTANCE_DERIVED_FROM_GPS: 'คำนวณระยะทางจากพิกัด GPS',
  OUT_OF_RANGE_VALUES_DROPPED: 'ตัดค่าผิดปกติบางจุดออก',
  hr_dropout: 'สัญญาณ HR ขาดหายบางช่วง (<60%)',
  cadence_dropout: 'สัญญาณรอบขาขาดหายบางช่วง (<60%)',
  gps_dropout: 'สัญญาณ GPS/ระยะทางขาดหายบางช่วง (<60%)',
  indoor: 'โหมดในร่ม (ไม่มีพิกัด GPS)',
  paused: 'ตรวจพบการหยุดพักระหว่างทาง',
};

/** Warnings worth showing (TIMESTAMP_REORDERED / DUPLICATE_TIMESTAMPS are silent fixes). */
export function visibleWarnings(warnings: string[], flags: string[]): string[] {
  const out: string[] = [];
  for (const w of [...warnings, ...flags]) {
    if (WARNING_TH[w] && !out.includes(w)) out.push(w);
  }
  return out;
}
