import { describe, expect, it } from 'vitest';
import type { DriveActivityFile, WorkoutEntry } from '../types/health';
import type { StravaActivityItem } from '../services/stravaService';
import {
  buildAvailableActivityDates,
  consolidateDriveActivities,
  extractDriveFileMeta,
  extractStravaDateIso,
  extractStravaTimeLabel,
  formatThaiShortDate,
  groupDriveFilesBySession,
} from './activityDateIndex';

const driveFile = (
  id: string,
  name: string,
  format: 'fit' | 'tcx' | 'gpx',
  modifiedTime = '2026-12-17T15:57:00Z',
): DriveActivityFile => ({
  id,
  name,
  mimeType: 'application/octet-stream',
  sizeBytes: format === 'fit' ? 1024 : 8192,
  modifiedTime,
  format,
  gzipped: false,
});

describe('activityDateIndex', () => {
  it('extracts local date, time, and sport from Health Sync filenames and falls back to Bangkok modifiedTime', () => {
    const hs = extractDriveFileMeta(driveFile('1', '2026.12.17 20.06-TRAINING.fit', 'fit'));
    expect(hs.dateIso).toBe('2026-12-17');
    expect(hs.timeLabel).toBe('20:06');
    expect(hs.sportLabelTh).toBe('ฝึกซ้อม');
    expect(hs.sportGroup).toBe('training');

    const run = extractDriveFileMeta(driveFile('2', '2026.12.14 16.34-RUNNING.fit', 'fit'));
    expect(run.dateIso).toBe('2026-12-14');
    expect(run.sportLabelTh).toBe('วิ่ง');
    expect(run.sportGroup).toBe('run');

    // Undated filename falls back to Asia/Bangkok (2026-12-17T18:00:00Z -> 2026-12-18 01:00 ICT)
    const fallback = extractDriveFileMeta(driveFile('3', 'run1.fit', 'fit', '2026-12-17T18:00:00Z'));
    expect(fallback.dateIso).toBe('2026-12-18');
    expect(fallback.timeLabel).toBe('01:00');
  });

  it('deduplicates .fit + .tcx pairs of the same session preferring .fit primary and sorting run before walk', () => {
    const groups = groupDriveFilesBySession([
      driveFile('t1', '2026.12.17 20.06-TRAINING.tcx', 'tcx'),
      driveFile('f1', '2026.12.17 20.06-TRAINING.fit', 'fit'),
      driveFile('w1', '2026.12.17 18.28-WALKING.tcx', 'tcx'),
      driveFile('r1', '2026.12.17 18.28-RUNNING.fit', 'fit'),
      driveFile('r2', '2026.12.14 16.34-RUNNING.tcx', 'tcx'),
    ]);

    expect(groups).toHaveLength(4);
    expect(groups[0].primary.id).toBe('r1');
    expect(groups[1].primary.id).toBe('f1');
    expect(groups[1].alternates.map((a) => a.id)).toEqual(['t1']);
    expect(groups[2].primary.id).toBe('w1');
    expect(groups[3].primary.id).toBe('r2');
  });

  it('builds a unified newest-first date index across workouts, Drive files, and Strava', () => {
    const workouts: Partial<WorkoutEntry>[] = [
      { date: '17/12/2026', type: 'Outdoor Run' },
      { date: '17/12/2026', type: 'Yoga' },
      { date: '14/12/2026', type: 'Outdoor Run' },
    ];
    const stravaItems: Partial<StravaActivityItem>[] = [
      { id: 101, startDateIso: '2026-12-16T18:30:00Z' }, // 2026-12-17 01:30 BKK
    ];
    const dates = buildAvailableActivityDates({
      workouts: workouts as WorkoutEntry[],
      driveFiles: [
        driveFile('f1', '2026.12.17 20.06-TRAINING.fit', 'fit'),
        driveFile('t1', '2026.12.17 20.06-TRAINING.tcx', 'tcx'),
        driveFile('f2', '2026.12.15 19.00-RUNNING.fit', 'fit'),
      ],
      stravaItems: stravaItems as StravaActivityItem[],
    });

    expect(dates.map((d) => d.dateIso)).toEqual(['2026-12-17', '2026-12-15', '2026-12-14']);
    expect(dates[0].workoutCount).toBe(2);
    expect(dates[0].curveCount).toBe(2); // 1 deduplicated Drive session + 1 Strava session
    expect(dates[0].shortLabel).toBe('17 ธ.ค.');
    expect(formatThaiShortDate('2026-12-15')).toBe('15 ธ.ค.');
    expect(extractStravaDateIso('2026-12-16T18:30:00Z')).toBe('2026-12-17');
    expect(extractStravaTimeLabel('2026-12-16T18:30:00Z')).toBe('01:30');
  });

  it('merges ±5 min jitter exports of compatible sports and rolls up daily walks into 1 card per date', () => {
    const feed = consolidateDriveActivities([
      driveFile('r1', '2026.12.18 06.30-RUNNING.fit', 'fit'),
      driveFile('r2', '2026.12.18 06.34-ACTIVITY.tcx', 'tcx'),
      driveFile('w1', '2026.12.18 08.15-WALKING.tcx', 'tcx'),
      driveFile('w2', '2026.12.18 12.20-WALKING.tcx', 'tcx'),
      driveFile('w3', '2026.12.18 17.50-WALKING.fit', 'fit'),
    ]);

    expect(feed.workouts).toHaveLength(1);
    expect(feed.workouts[0].primary.id).toBe('r1');
    expect(feed.workouts[0].alternates.map((a) => a.id)).toEqual(['r2']);
    expect(feed.workouts[0].meta.category).toBe('workout');

    expect(feed.dailyWalkRollups).toHaveLength(1);
    expect(feed.dailyWalkRollups[0].segmentCount).toBe(3);
    expect(feed.dailyWalkRollups[0].timeRangeLabel).toBe('08:15 – 17:50');
  });
});
