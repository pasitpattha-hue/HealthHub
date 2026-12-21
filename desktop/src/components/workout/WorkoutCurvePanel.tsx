import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Activity, AlertCircle, Calendar, ChevronDown, ChevronUp, CloudDownload, FolderOpen, RefreshCw, Upload, X } from 'lucide-react';
import type {
  BodyCompEntry,
  ChartPoint,
  CurveCritique,
  CurveSummary,
  DriveActivityFile,
  MealEntry,
  SleepEntry,
  WorkoutEntry,
} from '../../types/health';
import {
  buildAvailableActivityDates,
  consolidateDriveActivities,
  extractStravaDateIso,
  extractStravaTimeLabel,
  formatThaiShortDate,
  groupDriveFilesBySession,
} from '../../utils/activityDateIndex';
import { driveCacheKey, getCurveCacheEntry, hasCurveCacheEntry, putCurveCacheEntry, setCurveCacheCritique } from '../../services/curveCache';
import {
  downloadDriveActivityFile,
  downloadDriveTextFile,
  DriveFileNotFoundError,
  DriveFileTooLargeError,
  DriveInsufficientPermissionError,
  DriveOfflineError,
  getHealthSyncFolderName,
  listHealthSyncActivityFiles,
  listHealthSyncCompanionCsvFiles,
} from '../../services/driveActivityFiles';
import type { DriveActivityPage, DriveCompanionCsvFile } from '../../services/driveActivityFiles';
import {
  buildConcurrentMetricsContext,
  type CompanionCsvContent,
  type ConcurrentMetricsContext,
} from '../../services/healthSyncCompanion';
import { getActiveGoogleAccessToken } from '../../services/googleDriveAuth';
import { GoogleAuthExpiredError } from '../../services/googleSheetsDirectSync';
import { getGeminiApiKey, requestCurveCritique } from '../../services/geminiCurveCoach';
import type { CurveCritiqueFallbackReason } from '../../services/geminiCurveCoach';
import {
  ensureStravaCredentialsReady,
  fetchStravaActivitySession,
  isStravaConfigured,
  listStravaActivities,
  StravaAuthError,
  StravaNotConfiguredError,
} from '../../services/stravaService';
import type { StravaActivityItem } from '../../services/stravaService';
import { ACTIVITY_ERROR_MESSAGES_TH, MAX_ACTIVITY_BYTES } from '../../utils/activity';
import { buildCurveSummary, CURVE_CONSTANTS, downsampleForChart } from '../../utils/curveEngine';
import { processActivityInBackground } from '../../utils/activity/background';
import { WorkoutCurveBadges, WorkoutCurveSplits, WorkoutCurveTerrain } from './WorkoutCurveBadges';
import { WorkoutCurveChart } from './WorkoutCurveChart';
import { WorkoutCurveCritiqueCard } from './WorkoutCurveCritiqueCard';
import { fmtBangkok, fmtBytes, fmtDuration, visibleWarnings, WARNING_TH } from './curveFormat';

export interface RequestedCurve {
  key: string;
  nonce: number;
}

interface Props {
  onGoogleSignIn?: () => Promise<void> | void;
  onOpenSettings?: () => void;
  onToast?: (message: string, type?: 'success' | 'error' | 'info') => void;
  /** set by a "มีกราฟ" chip click in the workout table */
  requested?: RequestedCurve | null;
  /** called whenever the curve cache changes so the table can refresh its chips */
  onCacheChanged?: () => void;
  /** optional controlled date filter (YYYY-MM-DD) from WorkoutView */
  selectedDateIso?: string | null;
  onSelectDateIso?: (iso: string | null) => void;
  /** optional telemetry for concurrent same-window analysis */
  workoutData?: WorkoutEntry[];
  sleepData?: SleepEntry[];
  nutritionData?: MealEntry[];
  bodycompData?: BodyCompEntry[];
}

interface Loaded {
  key: string;
  source: 'drive' | 'local' | 'strava';
  fileName: string;
  summary: CurveSummary;
  chart: ChartPoint[] | null;
  warnings: string[];
  critique: CurveCritique | null;
}

type Phase = 'idle' | 'listing' | 'downloading' | 'parsing' | 'strava-listing' | 'strava-loading';
type AuthIssue = 'required' | 'expired' | 'permission' | 'strava-required' | null;

const ACCEPT = '.fit,.tcx,.gpx,.gz,.fit.gz,.tcx.gz,.gpx.gz';
const BANNER_AMBER = 'crystal-well rounded-xl p-3 border border-amber-400/30 text-amber-200 text-xs flex flex-wrap items-center justify-between gap-2';

export function WorkoutCurvePanel({
  onGoogleSignIn,
  onOpenSettings,
  onToast,
  requested,
  onCacheChanged,
  selectedDateIso,
  onSelectDateIso,
  workoutData = [],
  sleepData = [],
  nutritionData = [],
  bodycompData = [],
}: Props) {
  const [expanded, setExpanded] = useState(false);
  const [phase, setPhase] = useState<Phase>('idle');
  const [fileLabel, setFileLabel] = useState('');
  const [authIssue, setAuthIssue] = useState<AuthIssue>(null);
  const [error, setError] = useState<string | null>(null);
  const [page, setPage] = useState<DriveActivityPage | null>(null);
  const [companionCsvFiles, setCompanionCsvFiles] = useState<DriveCompanionCsvFile[]>([]);
  const [activityFilter, setActivityFilter] = useState<'all' | 'workout' | 'daily_walk'>('all');
  const [expandedWalkDates, setExpandedWalkDates] = useState<Set<string>>(() => new Set());
  const [concurrentMetrics, setConcurrentMetrics] = useState<ConcurrentMetricsContext | null>(null);
  const [stravaList, setStravaList] = useState<StravaActivityItem[] | null>(null);
  const [emptyFolder, setEmptyFolder] = useState(false);
  const [loaded, setLoaded] = useState<Loaded | null>(null);
  const [critiqueLoading, setCritiqueLoading] = useState(false);
  const [fallbackReason, setFallbackReason] = useState<CurveCritiqueFallbackReason | null>(null);
  const [dragOver, setDragOver] = useState(false);
  const [warnOpen, setWarnOpen] = useState(false);
  const [internalDateIso, setInternalDateIso] = useState<string | null>(null);
  const userClearedDateRef = useRef(false);
  const abortRef = useRef<AbortController | null>(null);
  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const rootRef = useRef<HTMLDivElement | null>(null);
  const critiqueSeq = useRef(0);
  const reqSeqRef = useRef(0);

  const activeDateIso = selectedDateIso !== undefined ? selectedDateIso : internalDateIso;
  const setPanelDateIso = useCallback(
    (iso: string | null, userAction = true) => {
      if (userAction) userClearedDateRef.current = iso === null;
      setInternalDateIso(iso);
      onSelectDateIso?.(iso);
    },
    [onSelectDateIso],
  );

  const busy = phase !== 'idle';

  const resolveConcurrentMetrics = useCallback(
    async (summary: CurveSummary): Promise<ConcurrentMetricsContext> => {
      const dateIso = extractStravaDateIso(summary.session.startIso) || summary.session.startIso.slice(0, 10);
      const ym = dateIso.slice(0, 7);
      const csvContents: CompanionCsvContent[] = [];
      const token = getActiveGoogleAccessToken();
      if (token && companionCsvFiles.length > 0) {
        const candidates = companionCsvFiles
          .filter(
            (f) =>
              f.name.includes(dateIso) ||
              f.name.includes(ym) ||
              f.name.includes(dateIso.replace(/-/g, '.')) ||
              f.name.includes(ym.replace(/-/g, '.')) ||
              f.modifiedTime.startsWith(dateIso) ||
              f.modifiedTime.startsWith(ym),
          )
          .slice(0, 6);
        for (const f of candidates) {
          try {
            const text = await downloadDriveTextFile(token, f.id, f.sizeBytes);
            csvContents.push({ fileName: f.name, metricKind: f.metricKind, text });
          } catch {
            /* companion CSV download is best-effort */
          }
        }
      }
      return buildConcurrentMetricsContext({
        summary,
        workouts: workoutData,
        sleepData,
        nutritionData,
        bodycompData,
        companionCsvContent: csvContents,
      });
    },
    [bodycompData, companionCsvFiles, nutritionData, sleepData, workoutData],
  );

  const runCritique = useCallback(
    async (key: string, summary: CurveSummary, force: boolean) => {
      const seq = ++critiqueSeq.current;
      const concurrent = await resolveConcurrentMetrics(summary);
      if (seq !== critiqueSeq.current) return;
      setConcurrentMetrics(concurrent);
      if (!force) {
        const cached = getCurveCacheEntry(key)?.critique ?? null;
        if (cached) {
          setLoaded((l) => (l && l.key === key ? { ...l, critique: cached } : l));
          return;
        }
      }
      setCritiqueLoading(true);
      const res = await requestCurveCritique(summary, { concurrentMetrics: concurrent });
      if (seq !== critiqueSeq.current) return;
      setCritiqueLoading(false);
      setFallbackReason(res.fallbackReason);
      setCurveCacheCritique(key, res.critique);
      setLoaded((l) => (l && l.key === key ? { ...l, critique: res.critique } : l));
    },
    [resolveConcurrentMetrics],
  );

  const showLoaded = useCallback(
    (next: Loaded) => {
      setLoaded(next);
      setError(null);
      setExpanded(true);
      setFallbackReason(null);
      void runCritique(next.key, next.summary, false);
    },
    [runCritique],
  );

  const processBytes = useCallback(
    async (bytes: Uint8Array, fileName: string, source: 'drive' | 'local', drive?: DriveActivityFile, seq?: number) => {
      setPhase('parsing');
      const res = await processActivityInBackground(bytes, fileName, {
        source,
        driveFileId: drive?.id,
        driveModifiedTime: drive?.modifiedTime,
      });
      if (seq !== undefined && reqSeqRef.current !== seq) return;
      setPhase('idle');
      if (!res.ok) {
        setError(res.messageTh);
        return;
      }
      const key = source === 'drive' && drive ? driveCacheKey(drive.id, drive.modifiedTime) : res.meta.id;
      const prevCritique = getCurveCacheEntry(key)?.critique ?? null;
      putCurveCacheEntry({ key, summary: res.summary, chart: res.chart, critique: prevCritique });
      onCacheChanged?.();
      showLoaded({ key, source, fileName, summary: res.summary, chart: res.chart, warnings: res.warnings, critique: prevCritique });
    },
    [onCacheChanged, showLoaded],
  );

  const handleLocalFile = useCallback(
    async (file: File) => {
      const seq = ++reqSeqRef.current;
      abortRef.current?.abort();
      setAuthIssue(null);
      setError(null);
      setFileLabel(file.name);
      if (file.size > MAX_ACTIVITY_BYTES) {
        setPhase('idle');
        setError(ACTIVITY_ERROR_MESSAGES_TH.TOO_LARGE);
        return;
      }
      try {
        const buf = new Uint8Array(await file.arrayBuffer());
        if (reqSeqRef.current !== seq) return;
        await processBytes(buf, file.name, 'local', undefined, seq);
      } catch {
        if (reqSeqRef.current === seq) {
          setPhase('idle');
          setError(ACTIVITY_ERROR_MESSAGES_TH.NO_RECORDS);
        }
      }
    },
    [processBytes],
  );

  const describeDriveError = useCallback((e: unknown): AuthIssue | 'handled' => {
    if (e instanceof GoogleAuthExpiredError) return 'expired';
    if (e instanceof DriveInsufficientPermissionError) return 'permission';
    if (e instanceof DOMException && e.name === 'AbortError') return 'handled';
    if (e instanceof DriveFileTooLargeError || e instanceof DriveFileNotFoundError || e instanceof DriveOfflineError) {
      setError((e as Error).message);
      return 'handled';
    }
    setError(e instanceof Error ? e.message : 'เกิดข้อผิดพลาดกับ Google Drive');
    return 'handled';
  }, []);

  /** Runs a Drive action; on an expired token signs in once and retries once. */
  const withDriveToken = useCallback(
    async (seq: number, action: (token: string) => Promise<void>) => {
      setError(null);
      try {
        let token = getActiveGoogleAccessToken();
        if (!token) {
          setAuthIssue('required');
          setExpanded(true);
          return;
        }
        setAuthIssue(null);
        try {
          await action(token);
          return;
        } catch (e) {
          if (reqSeqRef.current !== seq) return;
          const kind = describeDriveError(e);
          if (kind === 'expired' && onGoogleSignIn) {
            await onGoogleSignIn();
            if (reqSeqRef.current !== seq) return;
            token = getActiveGoogleAccessToken();
            if (token) {
              try {
                await action(token);
                return;
              } catch (e2) {
                if (reqSeqRef.current !== seq) return;
                const k2 = describeDriveError(e2);
                if (k2 && k2 !== 'handled') setAuthIssue(k2);
                return;
              }
            }
          }
          if (kind && kind !== 'handled') setAuthIssue(kind);
        }
      } finally {
        if (reqSeqRef.current === seq) {
          setPhase('idle');
        }
      }
    },
    [describeDriveError, onGoogleSignIn],
  );

  const loadList = useCallback(
    async (pageToken?: string) => {
      const seq = ++reqSeqRef.current;
      setExpanded(true);
      setPhase('listing');
      setEmptyFolder(false);
      await withDriveToken(seq, async (token) => {
        const res = await listHealthSyncActivityFiles(token, { pageToken });
        if (reqSeqRef.current !== seq) return;
        if (!pageToken) {
          void Promise.resolve(listHealthSyncCompanionCsvFiles(token))
            .then((csvs) => {
              if (Array.isArray(csvs) && reqSeqRef.current === seq) setCompanionCsvFiles(csvs);
            })
            .catch(() => {
              /* companion CSV discovery is optional */
            });
        }
        let combinedFiles = res.files;
        setPage((prev) => {
          combinedFiles = pageToken && prev ? [...prev.files, ...res.files] : res.files;
          return pageToken && prev ? { ...res, files: combinedFiles } : res;
        });
        setEmptyFolder(res.files.length === 0 && !pageToken);
        if (!pageToken && combinedFiles.length > 0 && activeDateIso === null && !userClearedDateRef.current) {
          const newest = groupDriveFilesBySession(combinedFiles)[0]?.meta.dateIso;
          if (newest) setPanelDateIso(newest, false);
        }
      });
    },
    [activeDateIso, setPanelDateIso, withDriveToken],
  );

  const pickDriveFile = useCallback(
    async (file: DriveActivityFile) => {
      const seq = ++reqSeqRef.current;
      abortRef.current?.abort();
      const ctrl = new AbortController();
      abortRef.current = ctrl;
      setFileLabel(file.name);
      setError(null);
      const key = driveCacheKey(file.id, file.modifiedTime);
      const cached = getCurveCacheEntry(key);
      if (cached && cached.chart) {
        setPhase('idle');
        showLoaded({ key, source: 'drive', fileName: file.name, summary: cached.summary, chart: cached.chart, warnings: [], critique: cached.critique });
        return;
      }
      setPhase('downloading');
      await withDriveToken(seq, async (token) => {
        const bytes = await downloadDriveActivityFile(token, file, { signal: ctrl.signal });
        if (ctrl.signal.aborted || reqSeqRef.current !== seq) return;
        await processBytes(bytes, file.name, 'drive', file, seq);
      });
    },
    [processBytes, showLoaded, withDriveToken],
  );

  const loadStravaList = useCallback(async () => {
    const seq = ++reqSeqRef.current;
    abortRef.current?.abort();
    const ctrl = new AbortController();
    abortRef.current = ctrl;
    setExpanded(true);
    setError(null);
    setAuthIssue(null);
    setPhase('strava-listing');
    try {
      const ready = await ensureStravaCredentialsReady();
      if (reqSeqRef.current !== seq) return;
      if (!ready) {
        setAuthIssue('strava-required');
        setPhase('idle');
        return;
      }
      const items = await listStravaActivities(1, 30, ctrl.signal);
      if (reqSeqRef.current !== seq) return;
      setStravaList(items);
      if (items.length > 0 && activeDateIso === null && !userClearedDateRef.current) {
        const newest = extractStravaDateIso(items[0].startDateIso);
        if (newest) setPanelDateIso(newest, false);
      }
    } catch (e) {
      if (reqSeqRef.current !== seq) return;
      if (e instanceof DOMException && e.name === 'AbortError') return;
      if (e instanceof StravaNotConfiguredError || e instanceof StravaAuthError) {
        setAuthIssue('strava-required');
        setError(e.message);
      } else {
        setError(e instanceof Error ? e.message : 'ดึงข้อมูลจาก Strava ไม่สำเร็จ');
      }
    } finally {
      if (reqSeqRef.current === seq) setPhase('idle');
    }
  }, [activeDateIso, setPanelDateIso]);

  const pickStravaActivity = useCallback(
    async (item: StravaActivityItem) => {
      const seq = ++reqSeqRef.current;
      abortRef.current?.abort();
      const ctrl = new AbortController();
      abortRef.current = ctrl;
      setFileLabel(item.name);
      setError(null);
      setAuthIssue(null);
      const key = `strava:${item.id}`;
      const cached = getCurveCacheEntry(key);
      if (cached && cached.chart) {
        setPhase('idle');
        showLoaded({ key, source: 'strava', fileName: item.name, summary: cached.summary, chart: cached.chart, warnings: [], critique: cached.critique });
        return;
      }
      setPhase('strava-loading');
      try {
        const res = await fetchStravaActivitySession(item, ctrl.signal);
        if (ctrl.signal.aborted || reqSeqRef.current !== seq) return;
        if (!res.ok) {
          setError(res.messageTh);
          return;
        }
        const summary = buildCurveSummary(res.session);
        const chart = downsampleForChart(res.session, CURVE_CONSTANTS.CHART_MAX_POINTS_DESKTOP);
        const prevCritique = getCurveCacheEntry(key)?.critique ?? null;
        putCurveCacheEntry({ key, summary, chart, critique: prevCritique });
        onCacheChanged?.();
        showLoaded({ key, source: 'strava', fileName: item.name, summary, chart, warnings: res.session.warnings, critique: prevCritique });
      } catch (e) {
        if (reqSeqRef.current !== seq) return;
        if (e instanceof DOMException && e.name === 'AbortError') return;
        if (e instanceof StravaNotConfiguredError || e instanceof StravaAuthError) {
          setAuthIssue('strava-required');
          setError(e.message);
        } else {
          setError(e instanceof Error ? e.message : 'โหลดกราฟจาก Strava ไม่สำเร็จ');
        }
      } finally {
        if (reqSeqRef.current === seq) setPhase('idle');
      }
    },
    [onCacheChanged, showLoaded],
  );

  // open a cached curve requested by a table chip
  useEffect(() => {
    if (!requested) return;
    const entry = getCurveCacheEntry(requested.key);
    setExpanded(true);
    rootRef.current?.scrollIntoView?.({ behavior: 'smooth', block: 'start' });
    if (!entry) {
      setError('ไม่พบกราฟนี้ในแคชแล้ว กรุณา Sync ไฟล์ใหม่');
      return;
    }
    const isDrive = entry.key.startsWith('drive:');
    const isStrava = entry.key.startsWith('strava:');
    showLoaded({
      key: entry.key,
      source: isStrava ? 'strava' : isDrive ? 'drive' : 'local',
      fileName: isStrava ? 'Strava' : isDrive ? 'Google Drive' : 'ไฟล์ในเครื่อง',
      summary: entry.summary,
      chart: entry.chart,
      warnings: [],
      critique: entry.critique,
    });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [requested?.nonce]);

  useEffect(() => () => abortRef.current?.abort(), []);

  const onDrop = (e: React.DragEvent) => {
    e.preventDefault();
    setDragOver(false);
    const f = e.dataTransfer.files?.[0];
    if (f) void handleLocalFile(f);
  };
  const dragProps = {
    onDragOver: (e: React.DragEvent) => {
      e.preventDefault();
      if (!dragOver) setDragOver(true);
      setExpanded(true);
    },
    onDragLeave: () => setDragOver(false),
    onDrop,
  };

  const hasKey = getGeminiApiKey() !== '';
  const stravaReady = isStravaConfigured();
  const folderName = getHealthSyncFolderName();
  const summary = loaded?.summary ?? null;
  const warnings = summary && loaded ? visibleWarnings(loaded.warnings, summary.flags) : [];
  const consolidated = useMemo(
    () => consolidateDriveActivities(page?.files ?? [], workoutData),
    [page?.files, workoutData],
  );
  const driveSessions = consolidated.allGroups;
  const curveDateBuckets = useMemo(
    () => buildAvailableActivityDates({ driveFiles: page?.files, stravaItems: stravaList ?? undefined }),
    [page?.files, stravaList],
  );
  const visibleWorkoutSessions = useMemo(
    () =>
      activeDateIso
        ? consolidated.workouts.filter((s) => s.meta.dateIso === activeDateIso)
        : consolidated.workouts,
    [activeDateIso, consolidated.workouts],
  );
  const visibleWalkRollups = useMemo(
    () =>
      activeDateIso
        ? consolidated.dailyWalkRollups.filter((r) => r.dateIso === activeDateIso)
        : consolidated.dailyWalkRollups,
    [activeDateIso, consolidated.dailyWalkRollups],
  );
  const visibleDriveSessions = useMemo(
    () => (activeDateIso ? driveSessions.filter((s) => s.meta.dateIso === activeDateIso) : driveSessions),
    [activeDateIso, driveSessions],
  );
  const toggleWalkDate = (dateIso: string) => {
    setExpandedWalkDates((prev) => {
      const next = new Set(prev);
      if (next.has(dateIso)) next.delete(dateIso);
      else next.add(dateIso);
      return next;
    });
  };
  const visibleStravaItems = useMemo(
    () =>
      activeDateIso && stravaList
        ? stravaList.filter((a) => extractStravaDateIso(a.startDateIso) === activeDateIso)
        : (stravaList ?? []),
    [activeDateIso, stravaList],
  );

  const pickLocal = () => fileInputRef.current?.click();

  const hiddenInput = (
    <input
      ref={fileInputRef}
      type="file"
      accept={ACCEPT}
      className="hidden"
      aria-label="เลือกไฟล์ .fit หรือ .tcx"
      onChange={(e) => {
        const f = e.target.files?.[0];
        e.target.value = '';
        if (f) void handleLocalFile(f);
      }}
    />
  );

  return (
    <div ref={rootRef} className="relative" {...dragProps} data-testid="curve-panel">
      {hiddenInput}
      {dragOver && (
        <div className="absolute inset-0 z-10 rounded-2xl border-2 border-dashed border-emerald-400 bg-emerald-500/10 flex items-center justify-center text-sm font-bold text-emerald-300 pointer-events-none">
          {loaded ? 'ปล่อยไฟล์เพื่อสลับดูกราฟนี้' : 'ปล่อยไฟล์เพื่อวิเคราะห์กราฟ (.fit, .tcx, .gpx, .gz)'}
        </div>
      )}

      <div className="crystal-card crystal-card-emerald rounded-2xl px-4 py-3 space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-2.5 min-w-0">
            <Activity className="w-5 h-5 text-emerald-300 shrink-0" aria-hidden="true" />
            <div className="min-w-0">
              {loaded && summary ? (
                <>
                  <h3 className="text-sm font-bold text-white truncate">
                    {loaded.fileName} • {fmtBangkok(summary.session.startIso)}
                  </h3>
                  <p className="text-[11px] text-slate-400 tabular-nums">
                    {loaded.source === 'strava' ? 'Strava' : loaded.source === 'drive' ? 'Drive' : 'ในเครื่อง'}
                    {summary.session.distM !== null ? ` • ${(summary.session.distM / 1000).toFixed(2)} km` : ''} • {fmtDuration(summary.session.movingSec)}
                    {summary.session.gainM !== null ? ` • +${summary.session.gainM}m` : ''}
                  </p>
                </>
              ) : (
                <>
                  <h3 className="text-sm font-bold text-white">Workout Curve Intelligence (.fit / .tcx)</h3>
                  <p className="text-[11px] text-slate-400">วิเคราะห์กราฟเพซ หัวใจ รอบขา ความชัน และโค้ช AI จาก Health Sync (.fit/.tcx/.gpx) หรือ Strava</p>
                </>
              )}
            </div>
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={() => void loadList()}
              disabled={busy}
              className={`${stravaReady ? 'crystal-btn-ghost' : 'crystal-btn-primary'} rounded-xl px-3.5 py-2 text-xs font-semibold inline-flex items-center gap-1.5 cursor-pointer disabled:opacity-60`}
            >
              {phase === 'listing' ? <RefreshCw className="w-3.5 h-3.5 animate-spin" aria-hidden="true" /> : <CloudDownload className="w-3.5 h-3.5" aria-hidden="true" />}
              Sync .fit/.tcx จาก Drive
            </button>
            <button
              type="button"
              onClick={() => void loadStravaList()}
              disabled={busy}
              className={`${stravaReady ? 'crystal-btn-primary' : 'crystal-btn-ghost'} rounded-xl px-3.5 py-2 text-xs font-semibold inline-flex items-center gap-1.5 cursor-pointer disabled:opacity-60`}
            >
              {phase === 'strava-listing' ? <RefreshCw className="w-3.5 h-3.5 animate-spin" aria-hidden="true" /> : <Activity className="w-3.5 h-3.5" aria-hidden="true" />}
              Sync จาก Strava
            </button>
            <button type="button" onClick={pickLocal} disabled={busy} className="crystal-btn-ghost rounded-xl px-3.5 py-2 text-xs font-semibold inline-flex items-center gap-1.5 cursor-pointer disabled:opacity-60">
              <Upload className="w-3.5 h-3.5" aria-hidden="true" />
              {loaded ? 'วาง/เลือกไฟล์ .fit/.tcx ใหม่' : 'เลือกไฟล์ในเครื่อง'}
            </button>
            {loaded && (
              <button
                type="button"
                onClick={() => {
                  setLoaded(null);
                  setExpanded(false);
                }}
                className="crystal-btn-ghost rounded-xl px-2.5 py-2 text-xs font-semibold inline-flex items-center gap-1 cursor-pointer"
                title="ล้างไฟล์"
              >
                <X className="w-3.5 h-3.5" aria-hidden="true" />
                ล้าง
              </button>
            )}
            <button
              type="button"
              onClick={() => setExpanded((v) => !v)}
              aria-expanded={expanded}
              aria-label={expanded ? 'ซ่อนแผงกราฟ' : 'ขยายแผงกราฟ'}
              className="crystal-btn-ghost rounded-xl px-2.5 py-2 cursor-pointer"
            >
              {expanded ? <ChevronUp className="w-4 h-4" aria-hidden="true" /> : <ChevronDown className="w-4 h-4" aria-hidden="true" />}
            </button>
          </div>
        </div>

        {expanded && (
          <div className="space-y-3.5">
            {authIssue === 'required' && (
              <div className={BANNER_AMBER} role="alert">
                <span>{ACTIVITY_ERROR_MESSAGES_TH['auth-required']}</span>
                {onGoogleSignIn && (
                  <button type="button" onClick={() => void onGoogleSignIn()} className="crystal-btn-primary rounded-xl px-3 py-1.5 text-xs font-semibold cursor-pointer">
                    เข้าสู่ระบบด้วย Gmail
                  </button>
                )}
              </div>
            )}
            {(authIssue === 'expired' || authIssue === 'permission') && (
              <div className={BANNER_AMBER} role="alert">
                <span>{authIssue === 'expired' ? ACTIVITY_ERROR_MESSAGES_TH['auth-expired'] : 'บัญชี Gmail นี้ยังไม่ได้อนุญาตสิทธิ์อ่าน Google Drive กรุณาเข้าสู่ระบบใหม่'}</span>
                {onGoogleSignIn && (
                  <button type="button" onClick={() => void onGoogleSignIn()} className="crystal-btn-primary rounded-xl px-3 py-1.5 text-xs font-semibold cursor-pointer">
                    เข้าสู่ระบบใหม่
                  </button>
                )}
              </div>
            )}
            {authIssue === 'strava-required' && (
              <div className={BANNER_AMBER} role="alert">
                <span>
                  ยังไม่ได้ตั้งค่า Strava API (Strava เปิดให้สร้าง API Key เฉพาะบัญชี Subscriber — บัญชีฟรีใช้ปุ่ม Sync จาก Drive ผ่าน Health Sync หรือกด Export Original (.fit) จากเว็บ Strava มาวางได้เลย)
                </span>
                {onOpenSettings && (
                  <button type="button" onClick={onOpenSettings} className="crystal-btn-primary rounded-xl px-3 py-1.5 text-xs font-semibold cursor-pointer">
                    ตั้งค่า Strava
                  </button>
                )}
              </div>
            )}
            {error && (
              <div className="bg-rose-500/10 border border-rose-400/35 text-rose-200 rounded-xl p-3 text-xs flex items-start gap-2" role="alert">
                <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" />
                <span className="flex-1">{error}</span>
                <button type="button" onClick={() => setError(null)} className="underline cursor-pointer">
                  ปิด
                </button>
              </div>
            )}

            {(phase === 'listing' || phase === 'strava-listing') && (
              <div className="space-y-2 animate-pulse" aria-live="polite">
                <p className="text-[11px] text-slate-400">
                  {phase === 'strava-listing' ? 'กำลังดึงรายการกิจกรรมจาก Strava...' : 'กำลังค้นหาไฟล์ .fit/.tcx บน Google Drive...'}
                </p>
                <div className="h-8 rounded-xl bg-slate-500/15" />
                <div className="h-8 rounded-xl bg-slate-500/15" />
                <div className="h-8 rounded-xl bg-slate-500/15" />
              </div>
            )}

            {curveDateBuckets.length > 0 && (
              <div className="crystal-well rounded-2xl px-3 py-2 flex flex-wrap items-center gap-1.5" data-testid="curve-date-filter">
                <span className="inline-flex items-center gap-1 text-[11px] font-semibold text-slate-300 mr-1">
                  <Calendar className="w-3.5 h-3.5 text-emerald-300" aria-hidden="true" />
                  วันที่:
                </span>
                <button
                  type="button"
                  onClick={() => setPanelDateIso(null)}
                  className={`px-2.5 py-1 rounded-lg text-[11px] font-semibold cursor-pointer transition ${
                    activeDateIso === null
                      ? 'bg-emerald-400/20 text-emerald-300 border border-emerald-400/40'
                      : 'crystal-btn-ghost'
                  }`}
                >
                  ทุกวัน
                </button>
                {curveDateBuckets.slice(0, 12).map((d) => {
                  const selected = activeDateIso === d.dateIso;
                  return (
                    <button
                      key={d.dateIso}
                      type="button"
                      onClick={() => setPanelDateIso(d.dateIso)}
                      className={`px-2.5 py-1 rounded-lg text-[11px] font-semibold tabular-nums cursor-pointer transition ${
                        selected
                          ? 'bg-emerald-400/20 text-emerald-300 border border-emerald-400/40'
                          : 'crystal-btn-ghost'
                      }`}
                    >
                      {d.shortLabel} ({d.curveCount})
                    </button>
                  );
                })}
              </div>
            )}

            {stravaList && stravaList.length > 0 && (
              <div className="crystal-well rounded-2xl overflow-hidden">
                <div className="flex flex-wrap items-center justify-between gap-2 px-3.5 py-2.5 border-b border-slate-500/15">
                  <div className="flex items-center gap-2 text-xs font-bold text-white">
                    <span>กิจกรรมล่าสุดจาก Strava</span>
                    <span className="text-[10px] text-slate-400 font-normal">
                      {visibleStravaItems.length}
                      {activeDateIso ? ` / ${stravaList.length}` : ''} รายการ
                    </span>
                  </div>
                  <button type="button" onClick={() => void loadStravaList()} disabled={busy} className="crystal-btn-ghost rounded-lg px-2.5 py-1 text-[11px] font-semibold cursor-pointer disabled:opacity-60">
                    รีเฟรช
                  </button>
                </div>
                {visibleStravaItems.length === 0 ? (
                  <div className="px-3.5 py-2.5 flex items-center justify-between gap-2 text-xs text-slate-400">
                    <span>ไม่พบกิจกรรม Strava ของวันที่ {activeDateIso ? formatThaiShortDate(activeDateIso) : ''}</span>
                    <button type="button" onClick={() => setPanelDateIso(null)} className="underline text-emerald-300 cursor-pointer">
                      ดูไฟล์ทุกวัน
                    </button>
                  </div>
                ) : (
                  <ul className="max-h-56 overflow-y-auto divide-y divide-slate-500/10">
                    {visibleStravaItems.map((a) => {
                      const key = `strava:${a.id}`;
                      const active = loaded?.key === key;
                      const bkkTime = extractStravaTimeLabel(a.startDateIso);
                      return (
                        <li key={a.id}>
                          <button
                            type="button"
                            onClick={() => void pickStravaActivity(a)}
                            className={`w-full text-left px-3.5 py-2 flex items-center gap-2 text-xs transition cursor-pointer ${
                              active ? 'bg-orange-500/10 border-l-2 border-orange-400' : 'hover:bg-slate-500/10'
                            }`}
                          >
                            {bkkTime && (
                              <span className="text-[10px] text-slate-400 tabular-nums shrink-0">{bkkTime}</span>
                            )}
                            <span className="flex-1 truncate text-slate-100" title={a.name}>
                              {a.name}
                            </span>
                            <span className="px-1.5 py-0.5 rounded text-[9px] font-bold bg-orange-400/15 text-orange-300">
                              {a.sportType}
                            </span>
                            <span className="text-[10px] text-slate-400 tabular-nums whitespace-nowrap">
                              {(a.distanceM / 1000).toFixed(2)} km • {fmtDuration(a.movingTimeSec)}
                              {a.elevationGainM > 0 ? ` • +${Math.round(a.elevationGainM)}m` : ''}
                            </span>
                            <span className="text-[10px] text-slate-400 tabular-nums whitespace-nowrap">{fmtBangkok(a.startDateIso)}</span>
                            {hasCurveCacheEntry(key) && (
                              <span className="flex items-center gap-1 text-[9px] text-emerald-300">
                                <span className="w-1.5 h-1.5 rounded-full bg-emerald-400" />
                                แคชแล้ว
                              </span>
                            )}
                          </button>
                        </li>
                      );
                    })}
                  </ul>
                )}
              </div>
            )}

            {page && page.files.length > 0 && (
              <div className="crystal-well rounded-2xl overflow-hidden">
                <div className="flex flex-wrap items-center justify-between gap-2 px-3.5 py-2.5 border-b border-slate-500/15">
                  <div className="flex items-center gap-2 text-xs font-bold text-white">
                    <span>ไฟล์จาก Google Drive ({page.searchedWholeDrive ? 'ทั้งไดรฟ์' : folderName})</span>
                    <span className="text-[10px] text-slate-400 font-normal">
                      {visibleDriveSessions.length}
                      {activeDateIso ? ` / ${driveSessions.length}` : ''} เซสชัน
                    </span>
                    {page.searchedWholeDrive && (
                      <span
                        className="px-2 py-0.5 rounded-full text-[10px] font-bold bg-amber-400/15 text-amber-300 border border-amber-400/35"
                        title={`ไม่พบโฟลเดอร์ ${folderName} จึงค้นหาไฟล์ .fit/.tcx ทั้งไดรฟ์ (ตั้งค่าชื่อโฟลเดอร์ได้ใน Settings)`}
                      >
                        ค้นหาทั้งไดรฟ์
                      </span>
                    )}
                  </div>
                  <div className="flex flex-wrap items-center gap-2">
                    <div className="flex flex-wrap items-center gap-1" data-testid="drive-category-filter">
                      {([
                        ['all', `ทั้งหมด (${visibleDriveSessions.length})`],
                        ['workout', `ออกกำลังกาย (${visibleWorkoutSessions.length})`],
                        ['daily_walk', `เดินระหว่างวัน (${visibleWalkRollups.reduce((s, r) => s + r.segmentCount, 0)})`],
                      ] as const).map(([id, label]) => (
                        <button
                          key={id}
                          type="button"
                          onClick={() => setActivityFilter(id)}
                          className={`px-2 py-0.5 rounded-lg text-[10px] font-semibold cursor-pointer transition ${
                            activityFilter === id
                              ? 'bg-emerald-400/20 text-emerald-300 border border-emerald-400/40'
                              : 'crystal-btn-ghost text-slate-400'
                          }`}
                        >
                          {label}
                        </button>
                      ))}
                    </div>
                    <button type="button" onClick={() => void loadList()} disabled={busy} className="crystal-btn-ghost rounded-lg px-2.5 py-1 text-[11px] font-semibold cursor-pointer disabled:opacity-60">
                      รีเฟรช
                    </button>
                  </div>
                </div>
                {visibleDriveSessions.length === 0 ? (
                  <div className="px-3.5 py-2.5 flex flex-wrap items-center justify-between gap-2 text-xs text-slate-400">
                    <span>
                      ไม่พบไฟล์กราฟของวันที่นี้ในรายการที่ซิงค์ — กด &quot;ทุกวัน&quot; หรือ &quot;เลือกไฟล์ในเครื่อง (.fit/.tcx/.gpx)&quot;
                    </span>
                    <button type="button" onClick={() => setPanelDateIso(null)} className="underline text-emerald-300 cursor-pointer">
                      ทุกวัน
                    </button>
                  </div>
                ) : (
                  <ul className="max-h-64 overflow-y-auto divide-y divide-slate-500/10">
                    {activityFilter !== 'daily_walk' &&
                      visibleWorkoutSessions.map((session) => {
                        const f = session.primary;
                        const { meta, alternates } = session;
                        const tooBig = f.sizeBytes !== null && f.sizeBytes > MAX_ACTIVITY_BYTES;
                        const active = loaded?.key === driveCacheKey(f.id, f.modifiedTime);
                        const sportBadgeClass =
                          meta.sportGroup === 'run' || meta.sportGroup === 'cycling'
                            ? 'bg-emerald-400/15 text-emerald-300'
                            : meta.sportGroup === 'training'
                              ? 'bg-amber-400/15 text-amber-300'
                              : 'bg-sky-400/15 text-sky-300';
                        return (
                          <li key={f.id} className="flex items-center gap-1 pr-2">
                            <button
                              type="button"
                              disabled={tooBig}
                              onClick={() => void pickDriveFile(f)}
                              className={`flex-1 min-w-0 text-left px-3.5 py-2 flex items-center gap-2 text-xs transition cursor-pointer disabled:opacity-40 disabled:cursor-not-allowed ${
                                active ? 'bg-emerald-500/10 border-l-2 border-emerald-400' : 'hover:bg-slate-500/10'
                              }`}
                            >
                              <span className={`px-1.5 py-0.5 rounded text-[9px] font-bold shrink-0 ${sportBadgeClass}`}>
                                {meta.sportLabelTh}
                              </span>
                              {meta.timeLabel && (
                                <span className="text-[10px] text-slate-400 tabular-nums shrink-0">{meta.timeLabel}</span>
                              )}
                              <span className="flex-1 truncate text-slate-100" title={f.name}>
                                {f.name}
                              </span>
                              <span
                                className={`px-1.5 py-0.5 rounded text-[9px] font-bold shrink-0 ${
                                  f.format === 'fit' ? 'bg-sky-400/15 text-sky-300' : 'bg-violet-400/15 text-violet-300'
                                }`}
                              >
                                {f.format.toUpperCase()}
                                {f.gzipped ? '.gz' : ''}
                              </span>
                              <span className="text-[10px] text-slate-400 tabular-nums whitespace-nowrap hidden sm:inline">
                                {f.modifiedTime ? fmtBangkok(f.modifiedTime) : '—'}
                              </span>
                              <span className="text-[10px] text-slate-400 tabular-nums w-14 text-right shrink-0">{fmtBytes(f.sizeBytes)}</span>
                              {tooBig && <span className="text-[9px] font-bold text-rose-300">&gt;50 MB</span>}
                              {hasCurveCacheEntry(driveCacheKey(f.id, f.modifiedTime)) && (
                                <span className="flex items-center gap-1 text-[9px] text-emerald-300 shrink-0">
                                  <span className="w-1.5 h-1.5 rounded-full bg-emerald-400" />
                                  แคชแล้ว
                                </span>
                              )}
                            </button>
                            {alternates.map((alt) => (
                              <button
                                key={alt.id}
                                type="button"
                                disabled={alt.sizeBytes !== null && alt.sizeBytes > MAX_ACTIVITY_BYTES}
                                onClick={() => void pickDriveFile(alt)}
                                title={`เปิดไฟล์สำรอง ${alt.name}`}
                                className={`px-1.5 py-1 rounded text-[9px] font-bold cursor-pointer shrink-0 transition ${
                                  loaded?.key === driveCacheKey(alt.id, alt.modifiedTime)
                                    ? 'bg-violet-400/25 text-violet-200 border border-violet-400/40'
                                    : 'crystal-btn-ghost text-slate-400'
                                }`}
                              >
                                {alt.format.toUpperCase()}
                              </button>
                            ))}
                          </li>
                        );
                      })}
                    {activityFilter !== 'workout' &&
                      visibleWalkRollups.map((rollup) => {
                        const isOpen = expandedWalkDates.has(rollup.dateIso);
                        return (
                          <li key={`walk-rollup-${rollup.dateIso}`} className="bg-slate-500/5" data-testid={`daily-walk-rollup-${rollup.dateIso}`}>
                            <div className="flex flex-wrap items-center gap-2 px-3.5 py-2 text-xs">
                              <button
                                type="button"
                                onClick={() => toggleWalkDate(rollup.dateIso)}
                                className="flex-1 min-w-0 flex items-center gap-2 text-left cursor-pointer"
                              >
                                <span className="px-1.5 py-0.5 rounded text-[9px] font-bold bg-slate-400/20 text-slate-300 shrink-0">
                                  เดินระหว่างวัน
                                </span>
                                <span className="text-[11px] font-semibold text-slate-200 tabular-nums min-w-0 truncate">
                                  {rollup.shortLabel} • รวม {rollup.segmentCount} ช่วง
                                </span>
                                <span className="text-[10px] text-slate-400 tabular-nums shrink-0">{rollup.timeRangeLabel}</span>
                                <span className="text-[10px] text-slate-400 ml-auto shrink-0">{isOpen ? '▲ ซ่อนช่วง' : '▼ ดูแต่ละช่วง'}</span>
                              </button>
                              <button
                                type="button"
                                onClick={() => void pickDriveFile(rollup.primaryFile)}
                                className="px-2 py-0.5 rounded text-[10px] font-semibold crystal-btn-ghost text-sky-300 cursor-pointer shrink-0"
                              >
                                เปิดช่วงหลัก
                              </button>
                            </div>
                            {isOpen && (
                              <ul className="pl-6 pr-2 pb-1.5 divide-y divide-slate-500/10">
                                {rollup.segments.map((seg) => (
                                  <li key={seg.primary.id} className="flex items-center gap-2 py-1 text-[11px]">
                                    <button
                                      type="button"
                                      onClick={() => void pickDriveFile(seg.primary)}
                                      className="flex-1 min-w-0 text-left flex items-center gap-2 hover:text-emerald-300 cursor-pointer"
                                    >
                                      <span className="text-slate-400 tabular-nums">{seg.meta.timeLabel || '—'}</span>
                                      <span className="truncate text-slate-300">{seg.primary.name}</span>
                                      <span className="text-[10px] text-slate-500 ml-auto">{fmtBytes(seg.primary.sizeBytes)}</span>
                                    </button>
                                  </li>
                                ))}
                              </ul>
                            )}
                          </li>
                        );
                      })}
                  </ul>
                )}
                {page.nextPageToken && (
                  <div className="p-2 text-center border-t border-slate-500/15">
                    <button type="button" disabled={busy} onClick={() => void loadList(page.nextPageToken ?? undefined)} className="crystal-btn-ghost rounded-lg px-3 py-1 text-[11px] font-semibold cursor-pointer">
                      โหลดเพิ่มเติม
                    </button>
                  </div>
                )}
              </div>
            )}

            {emptyFolder && (
              <div className="crystal-well rounded-2xl p-4 flex flex-wrap items-center justify-between gap-2 text-xs text-slate-300">
                <span className="flex items-center gap-2">
                  <FolderOpen className="w-4 h-4 text-slate-400" aria-hidden="true" />
                  {ACTIVITY_ERROR_MESSAGES_TH['empty-folder']}
                </span>
                {onOpenSettings && (
                  <button type="button" onClick={onOpenSettings} className="crystal-btn-ghost rounded-lg px-3 py-1 text-[11px] font-semibold cursor-pointer">
                    ตั้งค่าชื่อโฟลเดอร์
                  </button>
                )}
              </div>
            )}

            {(phase === 'downloading' || phase === 'parsing' || phase === 'strava-loading') && (
              <div className="crystal-well rounded-2xl p-4 space-y-2" aria-live="polite">
                <p className="text-[11px] text-slate-300">
                  {phase === 'strava-loading'
                    ? `กำลังดึงข้อมูลรายวินาทีจาก Strava (${fileLabel})...`
                    : phase === 'downloading'
                      ? `กำลังดาวน์โหลด ${fileLabel}...`
                      : 'กำลังประมวลผลข้อมูลรายวินาที...'}
                </p>
                <div className="h-1.5 rounded-full bg-slate-500/20 overflow-hidden">
                  <div className="h-full w-1/3 rounded-full bg-emerald-400/70 animate-pulse" />
                </div>
                <div className="h-[200px] rounded-xl bg-slate-500/10 animate-pulse" />
              </div>
            )}

            {!loaded && phase === 'idle' && (
              <div
                role="button"
                tabIndex={0}
                onClick={pickLocal}
                onKeyDown={(e) => (e.key === 'Enter' || e.key === ' ') && pickLocal()}
                className={`crystal-well rounded-2xl border-2 border-dashed p-4 text-center text-xs text-slate-400 cursor-pointer transition ${
                  dragOver ? 'border-emerald-400 bg-emerald-500/10' : 'border-slate-300 dark:border-slate-700'
                }`}
              >
                ลากไฟล์ .fit / .tcx จาก Health Sync หรือคลิกเลือกไฟล์ (สูงสุด 50 MB)
              </div>
            )}

            {loaded && summary && (
              <>
                {warnings.length > 0 && (
                  <div className="rounded-xl border border-amber-400/25 bg-amber-400/5 px-3 py-2 text-[11px] text-amber-200">
                    <button type="button" onClick={() => setWarnOpen((v) => !v)} className="font-semibold cursor-pointer" aria-expanded={warnOpen}>
                      แจ้งเตือนข้อมูล ({warnings.length}) {warnOpen ? '▲' : '▼'}
                    </button>
                    {warnOpen && (
                      <ul className="mt-1 space-y-0.5 list-disc pl-4">
                        {warnings.map((w) => (
                          <li key={w}>{WARNING_TH[w]}</li>
                        ))}
                      </ul>
                    )}
                  </div>
                )}
                {loaded.chart && loaded.chart.length > 0 ? (
                  <WorkoutCurveChart points={loaded.chart} summary={summary} />
                ) : (
                  <div className="crystal-well rounded-2xl p-4 text-xs text-slate-400">กราฟถูกล้างจากแคชเพื่อประหยัดพื้นที่ โหลดไฟล์นี้อีกครั้งเพื่อดูกราฟ (ตัวชี้วัดด้านล่างยังใช้ได้)</div>
                )}
                {concurrentMetrics && (
                  <div
                    className="crystal-well rounded-2xl p-3 border border-sky-400/25 space-y-2"
                    data-testid="concurrent-metrics-card"
                  >
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <span className="text-[11px] font-bold text-slate-200">
                        สรุปประเภท &amp; ค่าสุขภาพช่วงเวลาเดียวกัน ({concurrentMetrics.dateIso})
                      </span>
                      <span
                        className={`px-2 py-0.5 rounded-full text-[10px] font-bold border ${
                          concurrentMetrics.activityCategory === 'workout'
                            ? 'bg-emerald-500/15 text-emerald-300 border-emerald-400/35'
                            : 'bg-slate-400/15 text-slate-300 border-slate-400/30'
                        }`}
                      >
                        {concurrentMetrics.activityCategory === 'workout'
                          ? 'ออกกำลังกาย (Workout)'
                          : 'เดินระหว่างวัน (Daily Walk)'}
                      </span>
                    </div>
                    <div className="flex flex-wrap gap-2 text-[11px] text-slate-300 tabular-nums">
                      {concurrentMetrics.matchedSheetWorkout && (
                        <span className="px-2 py-1 rounded-lg bg-sky-500/10 border border-sky-400/20 max-w-full break-words">
                          Sheet: {concurrentMetrics.matchedSheetWorkout.calories} kcal
                          {concurrentMetrics.matchedSheetWorkout.trainingEffect ? ` • TE ${concurrentMetrics.matchedSheetWorkout.trainingEffect}` : ''}
                          {concurrentMetrics.matchedSheetWorkout.recoveryHrs ? ` • ฟื้น ${concurrentMetrics.matchedSheetWorkout.recoveryHrs}h` : ''}
                          {concurrentMetrics.matchedSheetWorkout.powerW ? ` • ${concurrentMetrics.matchedSheetWorkout.powerW}W` : ''}
                          {concurrentMetrics.matchedSheetWorkout.gctMs ? ` • GCT ${concurrentMetrics.matchedSheetWorkout.gctMs}ms` : ''}
                        </span>
                      )}
                      {concurrentMetrics.driveCompanion && (
                        <span className="px-2 py-1 rounded-lg bg-emerald-500/10 border border-emerald-400/20 max-w-full break-words">
                          Health Sync CSV:
                          {concurrentMetrics.driveCompanion.windowAvgHr !== null ? ` HR ${concurrentMetrics.driveCompanion.windowAvgHr}/${concurrentMetrics.driveCompanion.windowMaxHr ?? '—'}` : ''}
                          {concurrentMetrics.driveCompanion.windowAvgSpo2 !== null ? ` • SpO2 ${concurrentMetrics.driveCompanion.windowAvgSpo2}%` : ''}
                          {concurrentMetrics.driveCompanion.windowAvgStress !== null ? ` • Stress ${concurrentMetrics.driveCompanion.windowAvgStress}` : ''}
                          {concurrentMetrics.driveCompanion.windowSteps !== null ? ` • ช่วงนี้ ${concurrentMetrics.driveCompanion.windowSteps.toLocaleString('en-US')} ก้าว` : ''}
                          {concurrentMetrics.driveCompanion.dailyTotalSteps !== null ? ` • ทั้งวัน ${concurrentMetrics.driveCompanion.dailyTotalSteps.toLocaleString('en-US')} ก้าว` : ''}
                        </span>
                      )}
                      {concurrentMetrics.sameDaySleep && (
                        <span className="px-2 py-1 rounded-lg bg-violet-500/10 border border-violet-400/20 max-w-full break-words">
                          การนอน: {concurrentMetrics.sameDaySleep.totalSleep}
                          {concurrentMetrics.sameDaySleep.score > 0 ? ` (${concurrentMetrics.sameDaySleep.score})` : ''}
                          {concurrentMetrics.sameDaySleep.avgHrv > 0 ? ` • HRV ${concurrentMetrics.sameDaySleep.avgHrv}ms` : ''}
                        </span>
                      )}
                      {concurrentMetrics.sameDayNutrition && (
                        <span className="px-2 py-1 rounded-lg bg-amber-500/10 border border-amber-400/20 max-w-full break-words">
                          โภชนาการ: {concurrentMetrics.sameDayNutrition.intakeKcal} kcal • P {concurrentMetrics.sameDayNutrition.proteinG}g
                        </span>
                      )}
                      {concurrentMetrics.latestBodyComp && (
                        <span className="px-2 py-1 rounded-lg bg-slate-500/15 border border-slate-400/20 max-w-full break-words">
                          น้ำหนัก: {concurrentMetrics.latestBodyComp.weightKg} kg
                          {concurrentMetrics.latestBodyComp.bodyFatPct > 0 ? ` (${concurrentMetrics.latestBodyComp.bodyFatPct}%)` : ''}
                        </span>
                      )}
                    </div>
                  </div>
                )}
                <WorkoutCurveBadges summary={summary} />
                <div className="grid grid-cols-1 lg:grid-cols-2 gap-3.5">
                  <WorkoutCurveTerrain summary={summary} />
                  <WorkoutCurveSplits summary={summary} />
                </div>
                <WorkoutCurveCritiqueCard
                  critique={loaded.critique}
                  loading={critiqueLoading}
                  fallbackReason={fallbackReason}
                  hasApiKey={hasKey}
                  onRegenerate={() => {
                    setCurveCacheCritique(loaded.key, null);
                    setLoaded((l) => (l ? { ...l, critique: null } : l));
                    void runCritique(loaded.key, summary, true);
                    onToast?.('กำลังวิเคราะห์ใหม่...', 'info');
                  }}
                  onOpenSettings={onOpenSettings}
                />
              </>
            )}
          </div>
        )}
      </div>
    </div>
  );
}
