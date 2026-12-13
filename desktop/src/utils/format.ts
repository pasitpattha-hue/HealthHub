import { DEFAULT_SPREADSHEET_ID } from './constants';
import { normalizeToDisplayDate, normalizeToIsoDate } from './dateNormalizer';

export function extractSpreadsheetId(input: string): string {
  if (!input) return DEFAULT_SPREADSHEET_ID;
  const trimmed = input.trim();
  if (trimmed.includes('script.google.com') || trimmed.startsWith('AKfycb')) {
    return DEFAULT_SPREADSHEET_ID;
  }
  const match = trimmed.match(/\/spreadsheets\/d\/([a-zA-Z0-9-_]+)/);
  if (match && match[1] && !match[1].startsWith('AKfycb')) return match[1];
  if (!trimmed.includes('/') && trimmed.length > 20 && !trimmed.startsWith('AKfycb')) return trimmed;
  return DEFAULT_SPREADSHEET_ID;
}

export function isPlaceholderGasUrl(url: string): boolean {
  const trimmed = String(url || '').trim();
  if (!trimmed || !trimmed.startsWith('https://script.google.com/macros/s/')) return true;
  return (
    trimmed.includes('AKfycbzHealthHubV4SyncEndpoint') ||
    trimmed.includes('YOUR_') ||
    trimmed.includes('/xxxx/')
  );
}

export function toDisplayDate(raw: unknown): string {
  return normalizeToDisplayDate(raw);
}

export function toIsoDate(raw: string): string {
  if (!raw) return '';
  return normalizeToIsoDate(raw) || raw;
}

export function parseNum(val: unknown, fallback = 0): number {
  if (val === null || val === undefined) return fallback;
  const s = String(val).replace(/,/g, '').replace(/%/g, '').trim();
  if (!s || s === '-') return fallback;
  const n = parseFloat(s);
  return Number.isNaN(n) ? fallback : n;
}

export function formatMacroNum(val: number): number {
  const num = Number(val) || 0;
  return Number.isInteger(num) ? num : Number(num.toFixed(1));
}

export function getWeekMetaFromDisplayDate(
  displayDate: string
): { key: string; weekNo: number; label: string } | null {
  const iso = toIsoDate(displayDate);
  const parts = iso.split('-').map(Number);
  if (parts.length !== 3 || parts.some(Number.isNaN)) return null;

  const d = new Date(Date.UTC(parts[0], parts[1] - 1, parts[2]));
  const dayNum = d.getUTCDay() || 7; // Mon=1..Sun=7
  const mon = new Date(d);
  mon.setUTCDate(d.getUTCDate() - (dayNum - 1));
  const sun = new Date(mon);
  sun.setUTCDate(mon.getUTCDate() + 6);

  const thu = new Date(mon);
  thu.setUTCDate(mon.getUTCDate() + 3);
  const yearStart = new Date(Date.UTC(thu.getUTCFullYear(), 0, 1));
  const weekNo = Math.ceil(((thu.getTime() - yearStart.getTime()) / 86400000 + 1) / 7);
  const pad2 = (n: number) => String(n).padStart(2, '0');
  const key = `${thu.getUTCFullYear()}-W${pad2(weekNo)}`;
  const startLabel = `${pad2(mon.getUTCDate())}/${pad2(mon.getUTCMonth() + 1)}`;
  const endLabel = `${pad2(sun.getUTCDate())}/${pad2(sun.getUTCMonth() + 1)}/${sun.getUTCFullYear()}`;
  return { key, weekNo, label: `W${pad2(weekNo)}: ${startLabel}–${endLabel}` };
}

export function formatThaiMonthShort(ym: string): string {
  const [y, m] = String(ym || '').split('-');
  const names = ['', 'ม.ค.', 'ก.พ.', 'มี.ค.', 'เม.ย.', 'พ.ค.', 'มิ.ย.', 'ก.ค.', 'ส.ค.', 'ก.ย.', 'ต.ค.', 'พ.ย.', 'ธ.ค.'];
  const idx = parseInt(m, 10) || 0;
  return idx >= 1 && idx <= 12 ? `${names[idx]} ${y}` : ym;
}

export function formatMonthTitleTh(monthCode: string): string {
  if (!monthCode) return '';
  const parts = monthCode.split('-');
  if (parts.length < 2) return monthCode;
  const monthNames = [
    '', 'มกราคม', 'กุมภาพันธ์', 'มีนาคม', 'เมษายน', 'พฤษภาคม', 'มิถุนายน',
    'กรกฎาคม', 'สิงหาคม', 'กันยายน', 'ตุลาคม', 'พฤศจิกายน', 'ธันวาคม',
  ];
  const mIdx = parseInt(parts[1], 10) || 1;
  return `${mIdx >= 1 && mIdx <= 12 ? monthNames[mIdx] : parts[1]} ${parts[0]}`;
}

export function parseDurationMinutes(val: unknown): number {
  if (!val) return 0;
  if (typeof val === 'number') return Math.round(val);
  const str = String(val).trim();
  if (!str) return 0;
  if (str.includes(':')) {
    const parts = str.split(':').map((p) => parseInt(p, 10) || 0);
    if (parts.length === 3) return parts[0] * 60 + parts[1] + Math.round(parts[2] / 60);
    if (parts.length === 2) return parts[0] + Math.round(parts[1] / 60);
  }
  const num = parseInt(str.replace(/[^\d]/g, ''), 10);
  return Number.isNaN(num) ? 0 : num;
}

export function extractPct(str: string): number {
  const m = String(str || '').match(/(\d+)\s*%/);
  return m ? parseInt(m[1], 10) : 0;
}
