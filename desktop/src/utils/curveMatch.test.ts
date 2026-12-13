import type { WorkoutEntry } from '../types/health';
import { curveMatchesWorkout, findMatchingCurveKey, parseWorkoutDateTime } from './curveMatch';

const entry = (over: Partial<WorkoutEntry> = {}) => ({ fullDateTime: '01/01/2026 13:01', distance: 10, ...over }) as WorkoutEntry;
// 2026-01-01T06:00:00Z == 13:00 Asia/Bangkok
const sum = (distM: number | null, startIso = '2026-01-01T06:00:00Z') => ({ session: { startIso, distM } }) as never;

describe('curveMatch', () => {
  it('parses Bangkok wall time to epoch', () => {
    expect(parseWorkoutDateTime('01/01/2026 13:00')).toBe(Date.parse('2026-01-01T06:00:00Z'));
    expect(parseWorkoutDateTime('01/01/2569 13:00')).toBe(Date.parse('2026-01-01T06:00:00Z'));
    expect(parseWorkoutDateTime('garbage')).toBeNull();
  });

  it('matches within 3 minutes and 10% distance', () => {
    expect(curveMatchesWorkout(entry(), sum(10200))).toBe(true);
    expect(curveMatchesWorkout(entry({ fullDateTime: '01/01/2026 13:04' }), sum(10000))).toBe(false);
    expect(curveMatchesWorkout(entry(), sum(12000))).toBe(false);
  });

  it('matches when distance is missing on either side', () => {
    expect(curveMatchesWorkout(entry({ distance: 0 }), sum(10000))).toBe(true);
    expect(curveMatchesWorkout(entry(), sum(null))).toBe(true);
  });

  it('returns the first matching cached curve key', () => {
    expect(findMatchingCurveKey(entry(), [{ key: 'a', summary: sum(30000) }, { key: 'b', summary: sum(10000) }])).toBe('b');
    expect(findMatchingCurveKey(entry({ fullDateTime: '' }), [{ key: 'a', summary: sum(10000) }])).toBeNull();
  });
});
