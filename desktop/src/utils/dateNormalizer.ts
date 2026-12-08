/**
 * Normalizes mixed HealthHub spreadsheet date values (DD/MM/YYYY strings,
 * YYYY-MM-DD ISO dates/timestamps, gviz Date(Y,M,D) strings, and Excel/Sheets
 * serial numbers such as 46361.0) into standard ISO YYYY-MM-DD or DD/MM/YYYY.
 */

const EXCEL_EPOCH_UTC_MS = Date.UTC(1899, 11, 30);
const MS_PER_DAY = 86_400_000;
const MIN_EXCEL_SERIAL = 20_000; // ~1954-10-03
const MAX_EXCEL_SERIAL = 80_000; // ~2119-01-13

function isValidCalendarDate(year: number, month: number, day: number): boolean {
  if (!Number.isInteger(year) || !Number.isInteger(month) || !Number.isInteger(day)) {
    return false;
  }
  if (year < 1900 || year > 2150 || month < 1 || month > 12 || day < 1 || day > 31) {
    return false;
  }
  const probe = new Date(Date.UTC(year, month - 1, day));
  return (
    probe.getUTCFullYear() === year &&
    probe.getUTCMonth() === month - 1 &&
    probe.getUTCDate() === day
  );
}

function formatIso(year: number, month: number, day: number): string {
  return `${String(year).padStart(4, '0')}-${String(month).padStart(2, '0')}-${String(day).padStart(2, '0')}`;
}

function normalizeYear(rawYear: number): number {
  if (rawYear >= 2400 && rawYear <= 2700) {
    return rawYear - 543;
  }
  return rawYear;
}

/**
 * Converts a spreadsheet serial number (Excel 1900 date system, e.g. 46361.0)
 * into an ISO YYYY-MM-DD string. Returns '' if out of valid calendar bounds.
 */
export function excelSerialToIsoDate(serial: number): string {
  if (!Number.isFinite(serial)) return '';
  if (serial < MIN_EXCEL_SERIAL || serial > MAX_EXCEL_SERIAL) return '';
  const wholeDays = Math.floor(serial);
  const utc = new Date(EXCEL_EPOCH_UTC_MS + wholeDays * MS_PER_DAY);
  const year = utc.getUTCFullYear();
  const month = utc.getUTCMonth() + 1;
  const day = utc.getUTCDate();
  return isValidCalendarDate(year, month, day) ? formatIso(year, month, day) : '';
}

/**
 * Normalizes mixed sheet dates (DD/MM/YYYY, YYYY-MM-DD, ISO timestamps,
 * gviz Date(Y,M,D), and Excel serial numbers like 46361.0) to YYYY-MM-DD.
 * Returns '' when the input is blank or not a valid date.
 */
export function normalizeToIsoDate(raw: unknown): string {
  if (raw === null || raw === undefined || typeof raw === 'boolean') return '';

  if (typeof raw === 'number') {
    return excelSerialToIsoDate(raw);
  }

  const clean = String(raw).trim().replace(/['"]/g, '');
  if (!clean) return '';

  // Handle Google Visualization Date(YYYY, M_zero_based, D, ...)
  const gvizMatch = clean.match(/^Date\(\s*(\d{4})\s*,\s*(\d{1,2})\s*,\s*(\d{1,2})(?:\s*,.*)?\)$/i);
  if (gvizMatch) {
    const year = normalizeYear(parseInt(gvizMatch[1], 10));
    const month = parseInt(gvizMatch[2], 10) + 1;
    const day = parseInt(gvizMatch[3], 10);
    return isValidCalendarDate(year, month, day) ? formatIso(year, month, day) : '';
  }

  // Handle numeric Excel serial string (e.g. "46361", "46361.0", "46361.75")
  if (/^\d+(?:\.\d+)?$/.test(clean)) {
    const num = Number(clean);
    return excelSerialToIsoDate(num);
  }

  // Extract first token before whitespace or 'T'
  const dateToken = clean.split(/[\sT]/)[0] || '';

  // DD/MM/YYYY or D/M/YYYY (Thai / Sheet display format)
  const slashMatch = dateToken.match(/^(\d{1,2})\/(\d{1,2})\/(\d{4})$/);
  if (slashMatch) {
    const day = parseInt(slashMatch[1], 10);
    const month = parseInt(slashMatch[2], 10);
    const year = normalizeYear(parseInt(slashMatch[3], 10));
    return isValidCalendarDate(year, month, day) ? formatIso(year, month, day) : '';
  }

  // YYYY-MM-DD or YYYY-M-D
  const isoMatch = dateToken.match(/^(\d{4})-(\d{1,2})-(\d{1,2})$/);
  if (isoMatch) {
    const year = normalizeYear(parseInt(isoMatch[1], 10));
    const month = parseInt(isoMatch[2], 10);
    const day = parseInt(isoMatch[3], 10);
    return isValidCalendarDate(year, month, day) ? formatIso(year, month, day) : '';
  }

  return '';
}

/**
 * Normalizes any supported date input into DD/MM/YYYY display format.
 * Returns '' if the input cannot be parsed as a valid date.
 */
export function normalizeToDisplayDate(raw: unknown): string {
  const iso = normalizeToIsoDate(raw);
  if (!iso) return '';
  const [y, m, d] = iso.split('-');
  return `${d}/${m}/${y}`;
}
