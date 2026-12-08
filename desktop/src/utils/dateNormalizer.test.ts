import { describe, expect, it } from 'vitest';
import {
  excelSerialToIsoDate,
  normalizeToDisplayDate,
  normalizeToIsoDate,
} from './dateNormalizer';

describe('dateNormalizer', () => {
  it('converts Excel serial numbers (including fractional timestamps) to YYYY-MM-DD', () => {
    expect(excelSerialToIsoDate(46361.0)).toBe('2026-12-05');
    expect(normalizeToIsoDate(46361.0)).toBe('2026-12-05');
    expect(normalizeToIsoDate(46361.75)).toBe('2026-12-05');
    expect(normalizeToIsoDate('46361.0')).toBe('2026-12-05');
    expect(normalizeToIsoDate('46361')).toBe('2026-12-05');
    expect(normalizeToDisplayDate(46361.0)).toBe('05/12/2026');
  });

  it('converts DD/MM/YYYY strings and timestamps to YYYY-MM-DD', () => {
    expect(normalizeToIsoDate('05/12/2026')).toBe('2026-12-05');
    expect(normalizeToIsoDate('5/1/2026')).toBe('2026-01-05');
    expect(normalizeToIsoDate('15/11/2026 12:00')).toBe('2026-11-15');
    expect(normalizeToIsoDate('04/11/2569')).toBe('2026-11-04');
  });

  it('normalizes ISO dates, ISO timestamps, and gviz Date(...) notation', () => {
    expect(normalizeToIsoDate('2026-11-15')).toBe('2026-11-15');
    expect(normalizeToIsoDate('2026-11-15T08:30:00')).toBe('2026-11-15');
    expect(normalizeToIsoDate('2026-07-01 19:29')).toBe('2026-07-01');
    expect(normalizeToIsoDate('Date(2026,11,5)')).toBe('2026-12-05');
    expect(normalizeToDisplayDate('2026-11-15T08:30:00')).toBe('15/11/2026');
  });

  it('rejects invalid calendar dates, non-date labels, and out-of-range numbers', () => {
    expect(normalizeToIsoDate('')).toBe('');
    expect(normalizeToIsoDate(null)).toBe('');
    expect(normalizeToIsoDate(undefined)).toBe('');
    expect(normalizeToIsoDate('อาหารว่าง')).toBe('');
    expect(normalizeToIsoDate('🍽️ รายละเอียดมื้ออาหาร (04/11/2026)')).toBe('');
    expect(normalizeToIsoDate('31/02/2026')).toBe('');
    expect(normalizeToIsoDate('120')).toBe('');
    expect(normalizeToIsoDate(120)).toBe('');
  });
});
