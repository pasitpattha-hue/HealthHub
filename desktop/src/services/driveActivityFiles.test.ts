import { installMemoryStorage } from '../utils/__fixtures__/memoryStorage';
import { GoogleAuthExpiredError } from './googleSheetsDirectSync';
import {
  buildActivityFilesQuery,
  classifyActivityName,
  downloadDriveActivityFile,
  DriveFileTooLargeError,
  DriveInsufficientPermissionError,
  listHealthSyncActivityFiles,
  resolveHealthSyncFolderId,
  setHealthSyncFolderName,
  HS_FOLDER_ID_KEY,
} from './driveActivityFiles';

const json = (body: unknown, status = 200) => new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } });

describe('driveActivityFiles', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    installMemoryStorage();
  });

  it('classifies activity names strictly by extension', () => {
    expect(classifyActivityName('run.FIT')).toEqual({ format: 'fit', gzipped: false });
    expect(classifyActivityName('run.tcx.gz')).toEqual({ format: 'tcx', gzipped: true });
    expect(classifyActivityName('morning.gpx')).toEqual({ format: 'gpx', gzipped: false });
    expect(classifyActivityName('trail.GPX.GZ')).toEqual({ format: 'gpx', gzipped: true });
    expect(classifyActivityName('profile.fitness.pdf')).toBeNull();
  });

  it('lists files from the Health Sync folder and filters substring matches', async () => {
    const calls: string[] = [];
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string) => {
        calls.push(String(url));
        if (String(url).includes('google-apps.folder')) return json({ files: [{ id: 'F1', modifiedTime: '2026-01-01T00:00:00Z' }] });
        return json({
          nextPageToken: 'n2',
          files: [
            { id: 'a', name: 'run1.fit', size: '2048', modifiedTime: '2026-12-13T00:00:00Z' },
            { id: 'b', name: 'notes.fitness.txt', modifiedTime: '2026-12-12T00:00:00Z' },
            { id: 'c', name: 'run2.tcx.gz', size: '100', modifiedTime: '2026-12-11T00:00:00Z' },
          ],
        });
      }),
    );
    const page = await listHealthSyncActivityFiles('tok');
    expect(page.files.map((f) => f.id)).toEqual(['a', 'c']);
    expect(page.files[1].gzipped).toBe(true);
    expect(page.searchedWholeDrive).toBe(false);
    expect(page.nextPageToken).toBe('n2');
    expect(localStorage.getItem(HS_FOLDER_ID_KEY)).toBe('F1');
    expect(decodeURIComponent(calls[1].replace(/\+/g, ' '))).toContain("'F1' in parents");
  });

  it('falls back to a whole-Drive search when the folder is missing', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string) => (String(url).includes('google-apps.folder') ? json({ files: [] }) : json({ files: [{ id: 'x', name: 'a.fit' }] }))),
    );
    const page = await listHealthSyncActivityFiles('tok');
    expect(page.searchedWholeDrive).toBe(true);
    expect(page.files).toHaveLength(1);
    expect(buildActivityFilesQuery(null)).not.toContain('in parents');
  });

  it('maps 401 to GoogleAuthExpiredError and 403 insufficient scope to a dedicated error', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => json({ error: 'x' }, 401)));
    await expect(resolveHealthSyncFolderId('tok')).rejects.toBeInstanceOf(GoogleAuthExpiredError);
    vi.stubGlobal('fetch', vi.fn(async () => json({ error: { errors: [{ reason: 'insufficientPermissions' }] } }, 403)));
    await expect(resolveHealthSyncFolderId('tok')).rejects.toBeInstanceOf(DriveInsufficientPermissionError);
  });

  it('retries once on 5xx', async () => {
    const f = vi.fn().mockResolvedValueOnce(json({}, 503)).mockResolvedValueOnce(json({ files: [] }));
    vi.stubGlobal('fetch', f);
    await expect(resolveHealthSyncFolderId('tok', undefined, { retryDelayMs: 1 })).resolves.toBeNull();
    expect(f).toHaveBeenCalledTimes(2);
  });

  it('rejects files over 50 MB before downloading', async () => {
    const f = vi.fn();
    vi.stubGlobal('fetch', f);
    await expect(
      downloadDriveActivityFile('tok', { id: 'big', name: 'b.fit', mimeType: '', sizeBytes: 51 * 1024 * 1024, modifiedTime: '', format: 'fit', gzipped: false }),
    ).rejects.toBeInstanceOf(DriveFileTooLargeError);
    expect(f).not.toHaveBeenCalled();
  });

  it('downloads bytes with alt=media and a bearer header', async () => {
    const f = vi.fn(async () => new Response(new Uint8Array([1, 2, 3])));
    vi.stubGlobal('fetch', f);
    const bytes = await downloadDriveActivityFile('tok', { id: 'a b', name: 'a.fit', mimeType: '', sizeBytes: 3, modifiedTime: '', format: 'fit', gzipped: false });
    expect([...bytes]).toEqual([1, 2, 3]);
    const [url, init] = f.mock.calls[0] as unknown as [string, RequestInit];
    expect(url).toContain('alt=media');
    expect((init.headers as Record<string, string>).Authorization).toBe('Bearer tok');
  });

  it('changing the folder name invalidates the cached folder id', () => {
    localStorage.setItem(HS_FOLDER_ID_KEY, 'old');
    setHealthSyncFolderName('My Folder');
    expect(localStorage.getItem(HS_FOLDER_ID_KEY)).toBeNull();
  });
});
