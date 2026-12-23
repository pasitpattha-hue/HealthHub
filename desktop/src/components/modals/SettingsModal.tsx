import { useEffect, useRef, useState } from 'react';
import {
  CalendarPlus,
  CheckCircle2,
  ChevronDown,
  Copy,
  Database,
  Download,
  ExternalLink,
  FileSpreadsheet,
  FileText,
  HardDriveDownload,
  HardDriveUpload,
  LogIn,
  LogOut,
  RefreshCw,
  SlidersHorizontal,
  Sparkles,
  Wrench,
  X,
} from 'lucide-react';
import {
  HEALTHHUB_ELECTRON_REDIRECT_URI,
  setStoredGoogleClientId,
  type DesktopGoogleAuthStatus,
  type GoogleDriveAuthState,
} from '../../services/googleDriveAuth';
import {
  canSelfUpdateDesktop,
  checkLatestGithubRelease,
  HEALTHHUB_DESKTOP_VERSION,
  HEALTHHUB_GITHUB_RELEASES_URL,
  type DesktopOtaProgress,
  type DesktopOtaReleaseInfo,
} from '../../services/otaService';
import type { AllTelemetryState, ToastType } from '../../types/health';
import {
  DEFAULT_GAS_URL,
  DEFAULT_SPREADSHEET_ID,
  GOOGLE_DRIVE_FOLDER,
  TEMPLATE_COPY_URL,
  getWorkbookNameForYear,
} from '../../utils/constants';
import {
  buildExcelWorkbookXml,
  buildMultiTabCsv,
  getDefaultExportFilenames,
  parseJsonBackup,
  serializeJsonBackup,
  triggerFileDownload,
} from '../../utils/exportBackup';
import { extractSpreadsheetId } from '../../utils/format';
import { GeminiCoachSettingsCard } from '../workout/GeminiCoachSettingsCard';
import { StravaSettingsCard } from '../workout/StravaSettingsCard';

interface SettingsModalProps {
  isOpen: boolean;
  spreadsheetId: string;
  gasUrl: string;
  activeYear: number;
  telemetry: AllTelemetryState;
  googleAuth?: GoogleDriveAuthState;
  desktopAuthStatus?: DesktopGoogleAuthStatus;
  isGoogleAuthBusy?: boolean;
  isSyncing?: boolean;
  initialOtaInfo?: DesktopOtaReleaseInfo | null;
  otaProgress?: DesktopOtaProgress | null;
  isInstallingOta?: boolean;
  otaInstallError?: string | null;
  onInstallDesktopUpdate?: (info: DesktopOtaReleaseInfo) => void;
  onClose: () => void;
  onSave: (sheetId: string, gasUrl: string) => void;
  onGoogleSignIn?: (clientIdInput: string) => void;
  onGoogleSyncNow?: () => void;
  onGoogleSignOut?: () => void;
  onSaveGoogleClientSecret?: (secret: string) => Promise<void> | void;
  onImportBackup: (telemetry: AllTelemetryState, label: string) => void;
  onYearlyRollover: (targetYear: number) => void;
  onToast: (message: string, type?: ToastType) => void;
}

export function SettingsModal({
  isOpen,
  spreadsheetId,
  gasUrl,
  activeYear,
  telemetry,
  googleAuth = { isSignedIn: false, accessToken: null, expiresAt: null, user: null, clientId: '' },
  desktopAuthStatus = { hasRefreshToken: false, hasClientSecret: false },
  isGoogleAuthBusy = false,
  isSyncing = false,
  initialOtaInfo = null,
  otaProgress = null,
  isInstallingOta = false,
  otaInstallError = null,
  onInstallDesktopUpdate,
  onClose,
  onSave,
  onGoogleSignIn,
  onGoogleSyncNow,
  onGoogleSignOut,
  onSaveGoogleClientSecret,
  onImportBackup,
  onYearlyRollover,
  onToast,
}: SettingsModalProps) {
  const isSheetConfigured = Boolean(
    spreadsheetId && spreadsheetId.trim() !== '' && spreadsheetId.trim() !== DEFAULT_SPREADSHEET_ID
  );
  const isConnected = Boolean(googleAuth.isSignedIn || isSheetConfigured);

  const [sheetInput, setSheetInput] = useState(spreadsheetId);
  const [gasInput, setGasInput] = useState(gasUrl);
  const [googleClientIdInput, setGoogleClientIdInput] = useState(googleAuth.clientId);
  const [googleClientSecretInput, setGoogleClientSecretInput] = useState('');
  const [showAdvanced, setShowAdvanced] = useState<boolean>(() => !isConnected);
  const [checkingOta, setCheckingOta] = useState(false);
  const [otaInfo, setOtaInfo] = useState<DesktopOtaReleaseInfo | null>(initialOtaInfo);
  const [otaError, setOtaError] = useState<string | null>(null);
  const [localInstallingOta, setLocalInstallingOta] = useState(false);
  const [localOtaInstallError, setLocalOtaInstallError] = useState<string | null>(null);
  const fileInputRef = useRef<HTMLInputElement | null>(null);

  useEffect(() => {
    if (initialOtaInfo) {
      setOtaInfo((prev) => prev || initialOtaInfo);
    }
  }, [initialOtaInfo]);

  const effectiveInstallingOta = isInstallingOta || localInstallingOta;
  const effectiveOtaInstallError = otaInstallError || localOtaInstallError;

  const triggerSelfUpdate = async (info: DesktopOtaReleaseInfo) => {
    if (onInstallDesktopUpdate) {
      onInstallDesktopUpdate(info);
      return;
    }
    if (!info.pcZipDownloadUrl) return;
    const installer = window.HealthHubDesktop?.installDesktopUpdate;
    if (!installer) {
      window.open(info.pcZipDownloadUrl, '_blank', 'noopener,noreferrer');
      return;
    }
    setLocalInstallingOta(true);
    setLocalOtaInstallError(null);
    try {
      await installer({
        downloadUrl: info.pcZipDownloadUrl,
        version: info.versionName,
        fileName: info.pcZipFileName,
      });
      onToast(`กำลังติดตั้ง ${info.tagName} และรีสตาร์ทโปรแกรม...`, 'success');
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'อัปเดตอัตโนมัติไม่สำเร็จ';
      setLocalInstallingOta(false);
      setLocalOtaInstallError(msg);
      onToast(msg, 'error');
    }
  };

  useEffect(() => {
    if (isOpen) {
      setSheetInput(spreadsheetId);
      setGasInput(gasUrl);
      setGoogleClientIdInput(googleAuth.clientId);
      const configured = Boolean(
        googleAuth.isSignedIn ||
          (spreadsheetId && spreadsheetId.trim() !== '' && spreadsheetId.trim() !== DEFAULT_SPREADSHEET_ID)
      );
      setShowAdvanced(!configured);
    }
  }, [isOpen, spreadsheetId, gasUrl, googleAuth.clientId, googleAuth.isSignedIn]);

  if (!isOpen) return null;

  const activeWorkbookName = getWorkbookNameForYear(activeYear);
  const nextYear = activeYear + 1;
  const totalRecords =
    telemetry.nutritionData.length +
    telemetry.workoutData.length +
    telemetry.bodycompData.length +
    telemetry.sleepData.length +
    telemetry.gymData.length +
    (telemetry.medicalVisits?.length || 0) +
    (telemetry.medications?.length || 0) +
    (telemetry.vaccines?.length || 0) +
    (telemetry.labResults?.length || 0);

  const handleExportExcel = () => {
    const filenames = getDefaultExportFilenames();
    const xml = buildExcelWorkbookXml(telemetry);
    triggerFileDownload(xml, filenames.excel, 'application/vnd.ms-excel;charset=utf-8');
    onToast(`ส่งออกไฟล์ Excel ครบ 13 แท็บแล้ว (${filenames.excel})`, 'success');
  };

  const handleExportCsv = () => {
    const filenames = getDefaultExportFilenames();
    const csv = buildMultiTabCsv(telemetry);
    triggerFileDownload(csv, filenames.csv, 'text/csv;charset=utf-8');
    onToast(`ส่งออกไฟล์ CSV ครบ 13 แท็บแล้ว (${filenames.csv})`, 'success');
  };

  const handleExportJson = () => {
    const filenames = getDefaultExportFilenames();
    const json = serializeJsonBackup(telemetry, { spreadsheetId });
    triggerFileDownload(json, filenames.json, 'application/json;charset=utf-8');
    onToast(`ส่งออก JSON Backup แล้ว (${filenames.json} สำหรับ ${GOOGLE_DRIVE_FOLDER})`, 'success');
  };

  const handleJsonFileSelected = async (event: React.ChangeEvent<HTMLInputElement>) => {
    const file = event.target.files?.[0];
    event.target.value = '';
    if (!file) return;
    try {
      const text = await file.text();
      const restored = parseJsonBackup(text);
      onImportBackup(restored.telemetry, `${restored.workbookName} (${file.name})`);
      onClose();
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'ไม่สามารถอ่านไฟล์สำรองได้';
      onToast(msg, 'error');
    }
  };

  const handleOpenAdvancedAndFocusKey = () => {
    setShowAdvanced(true);
    window.setTimeout(() => {
      document.getElementById('settingGeminiApiKey')?.focus();
    }, 60);
  };

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-labelledby="settings-modal-title"
      onClick={(e) => {
        if (e.target === e.currentTarget) onClose();
      }}
      className="fixed inset-0 bg-slate-950/70 backdrop-blur-sm z-50 flex items-center justify-center p-4"
    >
      <div className="crystal-card rounded-3xl max-w-xl w-full p-5 sm:p-6 space-y-4 max-h-[90vh] overflow-y-auto overflow-x-hidden">
        <div className="flex items-center justify-between gap-2">
          <div className="flex items-center gap-2.5">
            <span className="w-9 h-9 rounded-xl bg-emerald-50 dark:bg-emerald-950/60 border border-emerald-200 dark:border-emerald-800 flex items-center justify-center text-emerald-600 dark:text-emerald-400">
              <SlidersHorizontal className="w-4 h-4" />
            </span>
            <div>
              <h3 id="settings-modal-title" className="text-base font-bold text-slate-900 dark:text-slate-100">
                การตั้งค่า &amp; ซิงค์ข้อมูล
              </h3>
              <p className="text-[11px] text-slate-500 dark:text-slate-400">
                ฐานข้อมูล: <span className="font-mono font-semibold text-emerald-600 dark:text-emerald-400">{activeWorkbookName}</span>
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="ปิดหน้าต่างตั้งค่า"
            className="w-9 h-9 rounded-xl crystal-btn-ghost flex items-center justify-center cursor-pointer focus-visible:ring-2 focus-visible:ring-emerald-500"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        {/* PRIMARY CONTROL 1: Gmail OAuth + 1-Tap Google Drive Sync */}
        <div className="crystal-well rounded-2xl p-4 border border-emerald-200 dark:border-emerald-800/70 space-y-3">
          <div className="flex items-center justify-between gap-2 flex-wrap">
            <div className="flex items-center gap-2 text-slate-900 dark:text-slate-100 text-xs font-bold">
              {googleAuth.isSignedIn ? (
                <CheckCircle2 className="w-4 h-4 text-emerald-600 dark:text-emerald-400" />
              ) : (
                <LogIn className="w-4 h-4 text-emerald-600 dark:text-emerald-400" />
              )}
              <span>บัญชี Gmail &amp; ซิงค์ Google Drive (1-Tap Sync)</span>
            </div>
            <span
              className={`text-[11px] px-2.5 py-0.5 rounded-full font-semibold border ${
                googleAuth.isSignedIn
                  ? 'bg-emerald-50 dark:bg-emerald-950/60 text-emerald-700 dark:text-emerald-300 border-emerald-200 dark:border-emerald-800'
                  : isSheetConfigured
                    ? 'bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300 border-slate-200 dark:border-slate-700'
                    : 'bg-amber-50 dark:bg-amber-950/40 text-amber-700 dark:text-amber-300 border-amber-200 dark:border-amber-800'
              }`}
            >
              {googleAuth.isSignedIn
                ? 'เชื่อมต่อ Gmail แล้ว'
                : isSheetConfigured
                  ? 'โหมดชีตสำรอง'
                  : 'ยังไม่เชื่อมต่อ'}
            </span>
          </div>

          {googleAuth.isSignedIn ? (
            <div className="space-y-2.5">
              <div className="rounded-xl bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800 p-3 text-xs space-y-0.5">
                <div className="font-semibold text-slate-900 dark:text-slate-100">
                  {googleAuth.user?.name || googleAuth.user?.email || 'บัญชี Gmail'}
                </div>
                {googleAuth.user?.email && (
                  <div className="text-slate-600 dark:text-slate-300 font-mono text-[11px] break-all">{googleAuth.user.email}</div>
                )}
                <div className="text-[11px] text-slate-500 dark:text-slate-400">
                  กู้คืนและซิงค์ {activeWorkbookName} ผ่าน Google Drive &amp; Sheets v4 อัตโนมัติ
                </div>
              </div>
              <div className="flex items-center gap-2 flex-wrap">
                <button
                  type="button"
                  disabled={isGoogleAuthBusy || isSyncing}
                  onClick={() => onGoogleSyncNow?.()}
                  className="crystal-btn-primary rounded-xl px-4 py-2 text-xs font-semibold inline-flex items-center gap-1.5 cursor-pointer disabled:opacity-50 focus-visible:ring-2 focus-visible:ring-emerald-500"
                >
                  <RefreshCw className={`w-3.5 h-3.5 ${isSyncing ? 'animate-spin' : ''}`} />
                  <span>{isSyncing ? 'กำลังซิงค์ Drive...' : 'ซิงค์ Google Drive ทันที'}</span>
                </button>
                <button
                  type="button"
                  disabled={isGoogleAuthBusy || isSyncing}
                  onClick={() => onGoogleSignOut?.()}
                  className="crystal-btn-ghost rounded-xl px-3 py-2 text-xs font-medium inline-flex items-center gap-1.5 cursor-pointer disabled:opacity-50 focus-visible:ring-2 focus-visible:ring-emerald-500"
                >
                  <LogOut className="w-3.5 h-3.5" />
                  <span>ออกจากระบบ</span>
                </button>
              </div>
            </div>
          ) : (
            <div className="space-y-2.5">
              <p className="text-[11px] text-slate-600 dark:text-slate-300 leading-relaxed">
                เข้าสู่ระบบด้วย Gmail ครั้งเดียวเพื่อดึงไฟล์{' '}
                <span className="font-mono font-semibold text-emerald-600 dark:text-emerald-400">{activeWorkbookName}</span>{' '}
                และค่าตั้งจาก Google Drive อัตโนมัติ ไม่ต้องวางลิงก์ชีตหรือ Apps Script URL เอง
              </p>
              <div>
                <label htmlFor="settingGoogleClientId" className="block text-[11px] text-slate-500 dark:text-slate-400 mb-1">
                  Google OAuth Web Client ID (ใช้ร่วมกับ healthhub-local.json ได้)
                </label>
                <input
                  id="settingGoogleClientId"
                  type="text"
                  value={googleClientIdInput}
                  onChange={(e) => {
                    setGoogleClientIdInput(e.target.value);
                    setStoredGoogleClientId(e.target.value);
                  }}
                  placeholder="xxxxxxxxxxxx-xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx.apps.googleusercontent.com"
                  className="crystal-input rounded-xl px-3 py-2 text-xs w-full font-mono focus-visible:ring-2 focus-visible:ring-emerald-500"
                />
                <div className="text-[10px] text-slate-500 dark:text-slate-400 mt-1 break-all">
                  Redirect URI: <span className="font-mono select-all">{HEALTHHUB_ELECTRON_REDIRECT_URI}</span>
                </div>
              </div>
              <button
                type="button"
                disabled={isGoogleAuthBusy || isSyncing}
                onClick={() => onGoogleSignIn?.(googleClientIdInput)}
                className="crystal-btn-primary rounded-xl px-4 py-2 text-xs font-semibold inline-flex items-center gap-2 cursor-pointer disabled:opacity-50 focus-visible:ring-2 focus-visible:ring-emerald-500"
              >
                <LogIn className="w-3.5 h-3.5" />
                <span>
                  {isGoogleAuthBusy ? 'กำลังเปิดเบราว์เซอร์เข้าสู่ระบบ Gmail...' : 'เข้าสู่ระบบด้วย Gmail & กู้คืนจาก Drive'}
                </span>
              </button>
            </div>
          )}

          {typeof window !== 'undefined' && window.HealthHubDesktop?.saveGoogleClientSecret && (
            <div className="pt-2.5 border-t border-slate-200 dark:border-slate-700/70 space-y-1.5">
              <div className="flex items-center justify-between gap-2 flex-wrap">
                <span className="text-[11px] font-semibold text-slate-700 dark:text-slate-200">
                  ต่ออายุอัตโนมัติ (PKCE Refresh Token)
                </span>
                <span
                  className={`text-[10px] px-2 py-0.5 rounded-full font-semibold ${
                    desktopAuthStatus.hasRefreshToken
                      ? 'bg-emerald-50 dark:bg-emerald-950/60 text-emerald-700 dark:text-emerald-300 border border-emerald-200 dark:border-emerald-800'
                      : 'bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300 border border-slate-200 dark:border-slate-700'
                  }`}
                >
                  {desktopAuthStatus.hasRefreshToken
                    ? 'เปิดใช้งานแล้ว'
                    : desktopAuthStatus.hasClientSecret
                      ? 'มี Secret แล้ว (ล็อกอินใหม่เพื่อรับ Token)'
                      : 'ยังไม่ตั้งค่า Client Secret'}
                </span>
              </div>
              <div className="flex items-center gap-2">
                <input
                  type="password"
                  value={googleClientSecretInput}
                  onChange={(e) => setGoogleClientSecretInput(e.target.value)}
                  placeholder="Google Client Secret (เข้ารหัสด้วย DPAPI ในเครื่อง)"
                  className="crystal-input rounded-xl px-3 py-1.5 text-xs flex-1 font-mono"
                />
                <button
                  type="button"
                  onClick={() => {
                    void onSaveGoogleClientSecret?.(googleClientSecretInput);
                    setGoogleClientSecretInput('');
                  }}
                  className="crystal-btn-ghost rounded-xl px-3 py-1.5 text-xs font-semibold shrink-0 cursor-pointer"
                >
                  บันทึก
                </button>
              </div>
            </div>
          )}
        </div>

        {/* PRIMARY CONTROL 2: App OTA Update */}
        <div className="crystal-well rounded-2xl p-4 border border-slate-200 dark:border-slate-800 space-y-2.5">
          <div className="flex items-center justify-between gap-2 flex-wrap">
            <div className="flex items-center gap-2 text-xs font-bold text-slate-900 dark:text-slate-100">
              <RefreshCw className={`w-4 h-4 text-emerald-600 dark:text-emerald-400 ${checkingOta ? 'animate-spin' : ''}`} />
              <span>อัปเดตแอป OTA</span>
              <span className="px-2 py-0.5 rounded-full text-[10px] font-bold tabular-nums bg-emerald-50 dark:bg-emerald-950/60 text-emerald-700 dark:text-emerald-300 border border-emerald-200 dark:border-emerald-800">
                v{HEALTHHUB_DESKTOP_VERSION}
              </span>
            </div>
            <div className="flex items-center gap-2 flex-wrap">
              <button
                type="button"
                disabled={checkingOta}
                onClick={async () => {
                  setCheckingOta(true);
                  setOtaError(null);
                  try {
                    const info = await checkLatestGithubRelease(HEALTHHUB_DESKTOP_VERSION);
                    setOtaInfo(info);
                  } catch (err) {
                    setOtaError(err instanceof Error ? err.message : 'เช็กอัปเดตไม่สำเร็จ');
                  } finally {
                    setCheckingOta(false);
                  }
                }}
                className="crystal-btn-ghost rounded-xl px-3 py-1.5 text-xs font-semibold cursor-pointer disabled:opacity-50 focus-visible:ring-2 focus-visible:ring-emerald-500"
              >
                {checkingOta ? 'กำลังเช็ก...' : 'เช็กอัปเดตล่าสุด'}
              </button>
              <button
                type="button"
                onClick={() => {
                  window.open(
                    otaInfo?.releaseUrl || HEALTHHUB_GITHUB_RELEASES_URL,
                    '_blank',
                    'noopener,noreferrer'
                  );
                }}
                className="crystal-btn-primary rounded-xl px-3 py-1.5 text-xs font-semibold inline-flex items-center gap-1.5 cursor-pointer focus-visible:ring-2 focus-visible:ring-emerald-500"
              >
                <ExternalLink className="w-3.5 h-3.5" />
                <span>GitHub Release</span>
              </button>
            </div>
          </div>

          {otaError && <div className="text-xs text-rose-600 dark:text-rose-400">{otaError}</div>}

          {otaInfo && (
            <div
              className={`rounded-xl p-3 text-xs space-y-1 border ${
                otaInfo.isUpdateAvailable
                  ? 'bg-emerald-50 dark:bg-emerald-950/50 border-emerald-200 dark:border-emerald-800 text-emerald-800 dark:text-emerald-200'
                  : 'bg-white dark:bg-slate-900 border-slate-200 dark:border-slate-800 text-slate-700 dark:text-slate-300'
              }`}
            >
              <div className="font-semibold">
                {otaInfo.noReleasePublishedYet
                  ? `ยังไม่มี Release บน GitHub (v${otaInfo.currentVersionName})`
                  : otaInfo.isUpdateAvailable
                    ? `พบเวอร์ชันใหม่ ${otaInfo.tagName}!`
                    : `เป็นเวอร์ชันล่าสุดแล้ว (${otaInfo.tagName})`}
              </div>
              <div className="text-[11px] opacity-90 whitespace-pre-line break-words">{otaInfo.changelog}</div>
              {otaInfo.isUpdateAvailable && otaInfo.pcZipDownloadUrl && canSelfUpdateDesktop() && (
                <div className="pt-1.5 space-y-2">
                  <button
                    type="button"
                    data-testid="ota-self-update-btn"
                    disabled={effectiveInstallingOta}
                    onClick={() => void triggerSelfUpdate(otaInfo)}
                    className="crystal-btn-primary rounded-xl px-3.5 py-2 text-xs font-semibold inline-flex items-center gap-1.5 cursor-pointer disabled:opacity-60"
                  >
                    <Download className="w-3.5 h-3.5" />
                    <span>
                      {effectiveInstallingOta
                        ? 'กำลังดาวน์โหลด & ติดตั้ง...'
                        : `อัปเดตอัตโนมัติ & รีสตาร์ท (${otaInfo.tagName})`}
                    </span>
                  </button>
                  {effectiveInstallingOta && otaProgress && (
                    <div className="space-y-1">
                      <div className="flex items-center justify-between text-[11px] opacity-90 tabular-nums">
                        <span>{otaProgress.message}</span>
                        <span>{Math.max(0, Math.min(100, otaProgress.percent))}%</span>
                      </div>
                      <div className="w-full h-1.5 rounded-full bg-emerald-200 dark:bg-emerald-900 overflow-hidden">
                        <div
                          className="h-full bg-emerald-600 dark:bg-emerald-400 transition-all duration-150"
                          style={{ width: `${Math.max(4, Math.min(100, otaProgress.percent))}%` }}
                        />
                      </div>
                    </div>
                  )}
                  {effectiveOtaInstallError && (
                    <div className="text-[11px] text-rose-600 dark:text-rose-400">
                      {effectiveOtaInstallError}
                    </div>
                  )}
                </div>
              )}
              <div className="flex flex-wrap gap-3 pt-1">
                {otaInfo.apkDownloadUrl && (
                  <button
                    type="button"
                    onClick={() => window.open(otaInfo.apkDownloadUrl, '_blank', 'noopener,noreferrer')}
                    className="text-[11px] font-semibold text-emerald-700 dark:text-emerald-300 hover:underline cursor-pointer text-left break-all"
                  >
                    ดาวน์โหลด Android OTA APK ({otaInfo.apkFileName || 'HealthHub.apk'})
                  </button>
                )}
                {otaInfo.pcZipDownloadUrl && (
                  <button
                    type="button"
                    onClick={() => window.open(otaInfo.pcZipDownloadUrl, '_blank', 'noopener,noreferrer')}
                    className="text-[11px] font-semibold text-emerald-700 dark:text-emerald-300 hover:underline cursor-pointer text-left break-all"
                  >
                    ดาวน์โหลด PC Portable ({otaInfo.pcZipFileName || 'HealthHub-pc.zip'})
                  </button>
                )}
              </div>
            </div>
          )}
        </div>

        {/* PRIMARY CONTROL 3: AI Coach / Gemini Model Status */}
        <GeminiCoachSettingsCard
          mode="primary"
          onToast={onToast}
          onOpenAdvanced={handleOpenAdvancedAndFocusKey}
        />

        {/* PROGRESSIVE DISCLOSURE: Advanced Manual Fallback, API Key & Backups */}
        <div className="rounded-2xl border border-slate-200 dark:border-slate-800 overflow-hidden">
          <button
            type="button"
            aria-expanded={showAdvanced}
            data-testid="settings-advanced-toggle"
            onClick={() => setShowAdvanced((prev) => !prev)}
            className="w-full px-4 py-3 bg-slate-50 dark:bg-slate-900/80 hover:bg-slate-100 dark:hover:bg-slate-800/80 flex items-center justify-between gap-3 text-left transition-colors cursor-pointer focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-emerald-500"
          >
            <div className="flex items-center gap-2.5 min-w-0">
              <Wrench className="w-4 h-4 text-slate-500 dark:text-slate-400 shrink-0" />
              <div className="min-w-0">
                <div className="text-xs font-bold text-slate-800 dark:text-slate-100">
                  ตั้งค่าขั้นสูง &amp; สำรองข้อมูล (Advanced)
                </div>
                <div className="text-[11px] text-slate-500 dark:text-slate-400 truncate">
                  Spreadsheet ID, Apps Script URL, API Key ขั้นสูง, สำรองไฟล์ &amp; Rollover ข้ามปี
                </div>
              </div>
            </div>
            <ChevronDown
              className={`w-4 h-4 text-slate-500 shrink-0 transition-transform duration-200 ${
                showAdvanced ? 'rotate-180' : ''
              }`}
            />
          </button>

          {showAdvanced && (
            <div className="p-4 space-y-4 bg-white dark:bg-slate-950/60 border-t border-slate-200 dark:border-slate-800">
              {/* Manual Fallback: Spreadsheet ID & GAS URL */}
              <div className="crystal-well rounded-2xl p-4 border border-slate-200 dark:border-slate-800 space-y-3">
                <div className="flex items-center justify-between gap-2 flex-wrap">
                  <div className="flex items-center gap-2 text-xs font-bold text-slate-800 dark:text-slate-100">
                    <Sparkles className="w-4 h-4 text-amber-500" />
                    <span>เชื่อมต่อชีตแบบกำหนดเอง (Spreadsheet ID &amp; Apps Script)</span>
                  </div>
                  <a
                    href={TEMPLATE_COPY_URL}
                    target="_blank"
                    rel="noopener noreferrer"
                    className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-lg bg-amber-50 dark:bg-amber-950/40 hover:bg-amber-100 dark:hover:bg-amber-950/70 text-amber-700 dark:text-amber-300 border border-amber-200 dark:border-amber-800 text-[11px] font-semibold transition focus-visible:ring-2 focus-visible:ring-emerald-500"
                  >
                    <Copy className="w-3 h-3" />
                    <span>คัดลอก Template ชีตใหม่</span>
                  </a>
                </div>

                <div className="space-y-1.5">
                  <label htmlFor="settingSheetId" className="text-xs font-semibold text-slate-700 dark:text-slate-300">
                    Google Sheet URL หรือ Spreadsheet ID
                  </label>
                  <input
                    id="settingSheetId"
                    type="text"
                    value={sheetInput}
                    onChange={(e) => {
                      const val = e.target.value;
                      const trimmed = val.trim();
                      if (trimmed.includes('script.google.com') || trimmed.startsWith('AKfycb')) {
                        setGasInput(trimmed);
                      } else {
                        setSheetInput(val);
                      }
                    }}
                    placeholder="วาง URL ชีต 2026_HealthHub หรือ ID ที่นี่..."
                    className="crystal-input w-full rounded-xl px-3.5 py-2 text-xs font-mono focus-visible:ring-2 focus-visible:ring-emerald-500"
                  />
                </div>

                <div className="space-y-1.5">
                  <label htmlFor="settingGasUrl" className="text-xs font-semibold text-slate-700 dark:text-slate-300">
                    GAS Web App URL (Fallback สำหรับส่งข้อมูลเมื่อไม่ได้ใช้ Gmail OAuth)
                  </label>
                  <input
                    id="settingGasUrl"
                    type="text"
                    value={gasInput}
                    onChange={(e) => setGasInput(e.target.value)}
                    placeholder="https://script.google.com/macros/s/.../exec"
                    className="crystal-input w-full rounded-xl px-3.5 py-2 text-xs font-mono focus-visible:ring-2 focus-visible:ring-emerald-500"
                  />
                </div>

                <div className="flex gap-2 pt-1">
                  <button
                    type="button"
                    onClick={() => onSave(DEFAULT_SPREADSHEET_ID, DEFAULT_GAS_URL)}
                    className="flex-1 py-2 px-3 rounded-xl crystal-btn-ghost text-xs font-semibold cursor-pointer focus-visible:ring-2 focus-visible:ring-emerald-500"
                  >
                    รีเซ็ตค่าเริ่มต้น
                  </button>
                  <button
                    type="button"
                    onClick={() => onSave(extractSpreadsheetId(sheetInput), gasInput.trim())}
                    className="flex-1 py-2 px-3 rounded-xl crystal-btn-primary text-xs font-bold cursor-pointer focus-visible:ring-2 focus-visible:ring-emerald-500"
                  >
                    บันทึกชีต &amp; GAS URL
                  </button>
                </div>
              </div>

              {/* Advanced Gemini API Key & Drive Folder */}
              <GeminiCoachSettingsCard mode="advanced" onToast={onToast} />

              {/* Strava Direct API v3 Settings */}
              <StravaSettingsCard onToast={onToast} />

              {/* Export / Backup & Yearly Rollover */}
              <div className="crystal-well rounded-2xl p-4 border border-slate-200 dark:border-slate-800 space-y-3">
                <div className="flex items-center justify-between gap-2">
                  <div className="flex items-center gap-2 text-slate-900 dark:text-slate-100 text-xs font-bold">
                    <Database className="w-4 h-4 text-emerald-600 dark:text-emerald-400" />
                    <span>สำรองไฟล์ 13 แท็บ &amp; Rollover ข้ามปี</span>
                  </div>
                  <span className="text-[10px] font-mono text-slate-500 tabular-nums">{totalRecords} รายการ</span>
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                  <button
                    type="button"
                    onClick={handleExportExcel}
                    className="flex items-center justify-center gap-1.5 py-2 px-3 rounded-xl crystal-btn-ghost text-xs font-semibold cursor-pointer focus-visible:ring-2 focus-visible:ring-emerald-500"
                  >
                    <FileSpreadsheet className="w-3.5 h-3.5 text-emerald-600 dark:text-emerald-400" />
                    <span>Export Excel (.xls)</span>
                  </button>
                  <button
                    type="button"
                    onClick={handleExportCsv}
                    className="flex items-center justify-center gap-1.5 py-2 px-3 rounded-xl crystal-btn-ghost text-xs font-semibold cursor-pointer focus-visible:ring-2 focus-visible:ring-emerald-500"
                  >
                    <FileText className="w-3.5 h-3.5 text-emerald-600 dark:text-emerald-400" />
                    <span>Export Multi-Tab CSV</span>
                  </button>
                  <button
                    type="button"
                    onClick={handleExportJson}
                    className="flex items-center justify-center gap-1.5 py-2 px-3 rounded-xl crystal-btn-ghost text-xs font-semibold cursor-pointer focus-visible:ring-2 focus-visible:ring-emerald-500"
                  >
                    <HardDriveDownload className="w-3.5 h-3.5 text-amber-500" />
                    <span>Export JSON Backup</span>
                  </button>
                  <button
                    type="button"
                    onClick={() => fileInputRef.current?.click()}
                    className="flex items-center justify-center gap-1.5 py-2 px-3 rounded-xl crystal-btn-ghost text-xs font-semibold cursor-pointer focus-visible:ring-2 focus-visible:ring-emerald-500"
                  >
                    <HardDriveUpload className="w-3.5 h-3.5 text-slate-600 dark:text-slate-300" />
                    <span>Import JSON Backup</span>
                  </button>
                </div>
                <input
                  ref={fileInputRef}
                  type="file"
                  accept=".json,application/json"
                  onChange={(e) => void handleJsonFileSelected(e)}
                  className="hidden"
                />

                <div className="pt-2 border-t border-slate-200 dark:border-slate-800 space-y-2">
                  <p className="text-[11px] text-slate-500 dark:text-slate-400 leading-relaxed">
                    ยกยอดเป้าหมาย, ตารางเวท, ยาต่อเนื่อง, ประวัติวัคซีน, บัตรฉุกเฉิน ICE และผลแล็บล่าสุดไปยังปี {nextYear}
                  </p>
                  <button
                    type="button"
                    onClick={() => onYearlyRollover(nextYear)}
                    className="w-full flex items-center justify-center gap-2 py-2 px-3 rounded-xl crystal-btn-ghost text-xs font-bold cursor-pointer text-center break-words focus-visible:ring-2 focus-visible:ring-emerald-500"
                  >
                    <CalendarPlus className="w-3.5 h-3.5 text-emerald-600 dark:text-emerald-400 shrink-0" />
                    <span>Rollover ข้ามปี ({activeWorkbookName} &rarr; {getWorkbookNameForYear(nextYear)})</span>
                  </button>
                </div>
              </div>
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
