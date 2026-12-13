import { cadenceLevel, driftLevel, fmtDuration, fmtPace, recoveryLevel, visibleWarnings } from './curveFormat';

describe('curveFormat', () => {
  it('formats pace and duration', () => {
    expect(fmtPace(5.5)).toBe('5:30');
    expect(fmtPace(5.999)).toBe('6:00');
    expect(fmtPace(null)).toBe('—');
    expect(fmtDuration(3725)).toBe('1:02:05');
    expect(fmtDuration(125)).toBe('02:05');
  });

  it('uses the documented badge thresholds (boundaries inclusive as specified)', () => {
    expect(driftLevel(4.99).tone).toBe('good');
    expect(driftLevel(5).tone).toBe('warn');
    expect(driftLevel(10).tone).toBe('warn');
    expect(driftLevel(10.01).tone).toBe('bad');
    expect(cadenceLevel(3).tone).toBe('good');
    expect(cadenceLevel(3.01).tone).toBe('warn');
    expect(cadenceLevel(7.01).tone).toBe('bad');
    expect(recoveryLevel(25).tone).toBe('good');
    expect(recoveryLevel(12).tone).toBe('warn');
    expect(recoveryLevel(11).tone).toBe('bad');
  });

  it('hides silent parse fixes from the warning strip', () => {
    expect(visibleWarnings(['TIMESTAMP_REORDERED', 'CRC_MISMATCH'], ['indoor', 'positive_split'])).toEqual(['CRC_MISMATCH', 'indoor']);
  });
});
