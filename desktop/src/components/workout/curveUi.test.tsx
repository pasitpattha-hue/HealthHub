import { act } from 'react';
import { createRoot } from 'react-dom/client';
import { renderToString } from 'react-dom/server';
import { afterEach, describe, expect, it, vi } from 'vitest';
import type { DriveActivityFile } from '../../types/health';
import { buildFixtures } from '../../utils/__fixtures__/curveFixtures';
import { parseActivityFile } from '../../utils/activity';
import { buildCurveSummary } from '../../utils/curveEngine';
import { buildOfflineCurveCritique } from '../../utils/curveHeuristicCoach';
import type { CurveSummary } from '../../types/health';
import { WorkoutCurveBadges, WorkoutCurveSplits, WorkoutCurveTerrain } from './WorkoutCurveBadges';
import { WorkoutCurveCritiqueCard } from './WorkoutCurveCritiqueCard';
import { WorkoutView } from '../views/WorkoutView';
import { installMemoryStorage } from '../../utils/__fixtures__/memoryStorage';
import { WorkoutCurvePanel } from './WorkoutCurvePanel';

const mockGetToken = vi.fn<() => string | null>();
const mockListDrive = vi.fn();
const mockDownloadDrive = vi.fn();
const mockListCompanion = vi.fn().mockResolvedValue([]);

vi.mock('../../services/googleDriveAuth', () => ({
  getActiveGoogleAccessToken: () => mockGetToken(),
}));

vi.mock('../../services/driveActivityFiles', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../services/driveActivityFiles')>();
  return {
    ...actual,
    listHealthSyncActivityFiles: (...args: unknown[]) => mockListDrive(...args),
    downloadDriveActivityFile: (...args: unknown[]) => mockDownloadDrive(...args),
    listHealthSyncCompanionCsvFiles: (...args: unknown[]) => mockListCompanion(...args),
  };
});

async function summary(name: string): Promise<CurveSummary> {
  const f = buildFixtures().find((x) => x.name === name)!;
  const r = await parseActivityFile(f.bytes, f.fileName);
  if (!r.ok) throw new Error(r.error);
  return buildCurveSummary(r.session);
}

describe('curve UI (server render)', () => {
  beforeEach(() => {
    if (typeof globalThis.ResizeObserver === 'undefined') {
      globalThis.ResizeObserver = class {
        observe() {}
        unobserve() {}
        disconnect() {}
      };
    }
    installMemoryStorage();
  });

  it('renders three badges with thresholds, the terrain caveat and the non-medical footer', async () => {
    const html = renderToString(<WorkoutCurveBadges summary={await summary('overstride_downhill')} />);
    expect(html).toContain('Cardiac Drift');
    expect(html).toContain('Cadence Decay');
    expect(html).toContain('60s HR Recovery');
    expect(html).toContain('Downhill Overstride');
    expect(html).toContain('ไม่ใช่เกณฑ์วินิจฉัยทางการแพทย์');
    // too_short drift shows the plain-language reason, not a misleading 0%
    expect(html).toContain('เซสชันสั้นกว่า 20 นาทีหลังวอร์มอัพ');
  });

  it('shows a calm empty state for terrain without altitude and quarter-split heading', async () => {
    const s = await summary('treadmill_no_speed');
    expect(renderToString(<WorkoutCurveTerrain summary={s} />)).toContain('ต้อง ≥60%');
    expect(renderToString(<WorkoutCurveSplits summary={s} />)).toContain('Quarter Fallback');
  });

  it('shows the offline source pill and the incomplete-AI pill', async () => {
    const s = await summary('hill_repeats');
    const critique = buildOfflineCurveCritique(s, '2026-01-01T00:00:00Z');
    const base = { critique, loading: false, hasApiKey: false, onRegenerate: () => {} };
    expect(renderToString(<WorkoutCurveCritiqueCard {...base} fallbackReason="no_key" />)).toContain('ออฟไลน์');
    expect(renderToString(<WorkoutCurveCritiqueCard {...base} fallbackReason="invalid_json" />)).toContain('ออฟไลน์ (AI ตอบไม่สมบูรณ์)');
    expect(renderToString(<WorkoutCurveCritiqueCard {...base} fallbackReason="no_key" onOpenSettings={() => {}} />)).toContain('ตั้งค่า Gemini API Key');
  });

  it('WorkoutView keeps the existing 5 KPI cards, chart and table with the curve launcher collapsed', () => {
    const html = renderToString(<WorkoutView workoutData={[]} filter="all" onChangeFilter={() => {}} />);
    expect(html).toContain('Workout Curve Intelligence (.fit / .tcx)');
    expect(html).toContain('Sync .fit/.tcx จาก Drive');
    expect(html).toContain('ระยะวิ่งสะสม');
    expect(html).toContain('กราฟระยะทาง');
    expect(html).toContain('ไม่มีข้อมูลในหมวดนี้');
    expect(html).not.toContain('data-testid="curve-chart"');
  });
});
describe('WorkoutCurvePanel interactive Drive sync & abort regressions (BUG-1B-01)', () => {
  (globalThis as unknown as { IS_REACT_ACT_ENVIRONMENT?: boolean }).IS_REACT_ACT_ENVIRONMENT = true;
  let root: ReturnType<typeof createRoot> | null = null;
  let host: HTMLDivElement | null = null;

  beforeEach(() => {
    if (typeof globalThis.ResizeObserver === 'undefined') {
      globalThis.ResizeObserver = class {
        observe() {}
        unobserve() {}
        disconnect() {}
      };
    }
    installMemoryStorage();
    mockGetToken.mockReset();
    mockListDrive.mockReset();
    mockDownloadDrive.mockReset();
    host = document.createElement('div');
    document.body.appendChild(host);
    root = createRoot(host);
  });

  afterEach(async () => {
    await act(async () => {
      root?.unmount();
    });
    host?.remove();
    root = null;
    host = null;
    vi.restoreAllMocks();
  });

  it('keeps Drive Sync, local file picker, and dashed dropzone usable when unauthenticated', async () => {
    mockGetToken.mockReturnValue(null);
    await act(async () => {
      root!.render(<WorkoutCurvePanel />);
    });

    const syncBtn = Array.from(host!.querySelectorAll('button')).find((b) => b.textContent?.includes('Sync .fit/.tcx จาก Drive'))!;
    expect(syncBtn.disabled).toBe(false);

    await act(async () => {
      syncBtn.click();
    });

    const alert = host!.querySelector('[role="alert"]');
    expect(alert?.textContent).toContain('กรุณาเข้าสู่ระบบ Gmail เพื่อดึงไฟล์จาก Google Drive');
    expect(host!.textContent).not.toContain('กำลังค้นหาไฟล์ .fit/.tcx บน Google Drive...');

    const localBtn = Array.from(host!.querySelectorAll('button')).find((b) => b.textContent?.includes('เลือกไฟล์ในเครื่อง'))!;
    expect(syncBtn.disabled).toBe(false);
    expect(localBtn.disabled).toBe(false);
    expect(host!.textContent).toContain('ลากไฟล์ .fit / .tcx จาก Health Sync หรือคลิกเลือกไฟล์');
  });

  it('ignores aborted older Drive downloads so rapid switching keeps newer request busy until completion', async () => {
    const shortBytes = buildFixtures().find((x) => x.name === 'short_8min')!.bytes;
    const files: DriveActivityFile[] = [
      { id: 'f1', name: 'run1.fit', mimeType: 'application/octet-stream', sizeBytes: 1024, modifiedTime: '2026-12-13T01:00:00Z', format: 'fit', gzipped: false },
      { id: 'f2', name: 'run2.fit', mimeType: 'application/octet-stream', sizeBytes: shortBytes.length, modifiedTime: '2026-12-13T02:00:00Z', format: 'fit', gzipped: false },
    ];
    mockGetToken.mockReturnValue('valid-token');
    mockListDrive.mockResolvedValue({ files, nextPageToken: null, searchedWholeDrive: false });

    let resolveSecond!: (bytes: Uint8Array) => void;
    mockDownloadDrive.mockImplementation((_token: string, file: DriveActivityFile, opts?: { signal?: AbortSignal }) => {
      if (file.id === 'f1') {
        return new Promise((_resolve, reject) => {
          opts?.signal?.addEventListener('abort', () => reject(new DOMException('Aborted', 'AbortError')));
        });
      }
      return new Promise<Uint8Array>((resolve) => {
        resolveSecond = resolve;
      });
    });

    await act(async () => {
      root!.render(<WorkoutCurvePanel />);
    });

    const syncBtn = () => Array.from(host!.querySelectorAll('button')).find((b) => b.textContent?.includes('Sync .fit/.tcx จาก Drive'))!;
    await act(async () => {
      syncBtn().click();
    });

    const btn1 = Array.from(host!.querySelectorAll('button')).find((b) => b.textContent?.includes('run1.fit'))!;
    const btn2 = Array.from(host!.querySelectorAll('button')).find((b) => b.textContent?.includes('run2.fit'))!;

    await act(async () => {
      btn1.click();
      btn2.click();
    });

    expect(host!.textContent).toContain('กำลังดาวน์โหลด run2.fit...');
    expect(syncBtn().disabled).toBe(true);

    await act(async () => {
      resolveSecond(shortBytes);
    });
    await act(async () => {
      await new Promise((r) => setTimeout(r, 20));
    });

    expect(syncBtn().disabled).toBe(false);
    expect(host!.querySelector('[data-testid="curve-badges"]')).not.toBeNull();
  });

  it('groups .fit + .tcx duplicates and filters Drive sessions cleanly by selected date', async () => {
    const files: DriveActivityFile[] = [
      { id: 'f17', name: '2026.12.17 20.06-TRAINING.fit', mimeType: 'application/octet-stream', sizeBytes: 7057, modifiedTime: '2026-12-17T15:57:17Z', format: 'fit', gzipped: false },
      { id: 't17', name: '2026.12.17 20.06-TRAINING.tcx', mimeType: 'application/xml', sizeBytes: 70681, modifiedTime: '2026-12-17T15:57:21Z', format: 'tcx', gzipped: false },
      { id: 'f14', name: '2026.12.14 16.34-RUNNING.fit', mimeType: 'application/octet-stream', sizeBytes: 24000, modifiedTime: '2026-12-14T10:30:00Z', format: 'fit', gzipped: false },
    ];
    mockGetToken.mockReturnValue('valid-token');
    mockListDrive.mockResolvedValue({ files, nextPageToken: null, searchedWholeDrive: false });

    await act(async () => {
      root!.render(<WorkoutCurvePanel />);
    });

    const syncBtn = Array.from(host!.querySelectorAll('button')).find((b) => b.textContent?.includes('Sync .fit/.tcx จาก Drive'))!;
    await act(async () => {
      syncBtn.click();
    });

    // Auto-selects newest date (17 ธ.ค.) and deduplicates 20.06-TRAINING (.fit primary + TCX alt)
    expect(host!.textContent).toContain('2026.12.17 20.06-TRAINING.fit');
    expect(host!.textContent).not.toContain('2026.12.14 16.34-RUNNING.fit');
    expect(host!.textContent).toContain('1 / 2 เซสชัน');

    // Switch to 14 ธ.ค.
    const dec14Btn = Array.from(host!.querySelectorAll('button')).find((b) => b.textContent?.includes('14 ธ.ค.'))!;
    await act(async () => {
      dec14Btn.click();
    });
    expect(host!.textContent).toContain('2026.12.14 16.34-RUNNING.fit');
    expect(host!.textContent).not.toContain('2026.12.17 20.06-TRAINING.fit');
  });

  it('consolidates daily walk segments into one expandable rollup card separate from workouts', async () => {
    const files: DriveActivityFile[] = [
      { id: 'r1', name: '2026.12.18 06.30-RUNNING.fit', mimeType: 'application/octet-stream', sizeBytes: 24000, modifiedTime: '2026-12-18T00:00:00Z', format: 'fit', gzipped: false },
      { id: 'w1', name: '2026.12.18 08.15-WALKING.tcx', mimeType: 'application/xml', sizeBytes: 12000, modifiedTime: '2026-12-18T01:20:00Z', format: 'tcx', gzipped: false },
      { id: 'w2', name: '2026.12.18 17.50-WALKING.fit', mimeType: 'application/octet-stream', sizeBytes: 8000, modifiedTime: '2026-12-18T11:00:00Z', format: 'fit', gzipped: false },
    ];
    mockGetToken.mockReturnValue('valid-token');
    mockListDrive.mockResolvedValue({ files, nextPageToken: null, searchedWholeDrive: false });

    await act(async () => {
      root!.render(<WorkoutCurvePanel />);
    });

    const syncBtn = Array.from(host!.querySelectorAll('button')).find((b) => b.textContent?.includes('Sync .fit/.tcx จาก Drive'))!;
    await act(async () => {
      syncBtn.click();
    });

    expect(host!.textContent).toContain('ออกกำลังกาย (1)');
    expect(host!.textContent).toContain('เดินระหว่างวัน (2)');
    const rollup = host!.querySelector('[data-testid="daily-walk-rollup-2026-12-18"]');
    expect(rollup).not.toBeNull();
    expect(rollup?.textContent).toContain('รวม 2 ช่วง');
    expect(rollup?.textContent).toContain('08:15 – 17:50');
  });
});