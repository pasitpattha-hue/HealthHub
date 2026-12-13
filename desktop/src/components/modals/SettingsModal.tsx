import { useEffect, useRef, useState } from 'react';
import {
  CalendarPlus,
  CheckCircle2,
  Copy,
  Database,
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
  X,
} from 'lucide-react';
import {
  HEALTHHUB_ELECTRON_REDIRECT_URI,
  setStoredGoogleClientId,
  type GoogleDriveAuthState,
} from '../../services/googleDriveAuth';
import {
  checkLatestGithubRelease,
  HEALTHHUB_DESKTOP_VERSION,
  HEALTHHUB_GITHUB_RELEASES_URL,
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

interface SettingsModalProps {
  isOpen: boolean;
  spreadsheetId: string;
  gasUrl: string;
  activeYear: number;
  telemetry: AllTelemetryState;
  googleAuth?: GoogleDriveAuthState;
  isGoogleAuthBusy?: boolean;
  isSyncing?: boolean;
  onClose: () => void;
  onSave: (sheetId: string, gasUrl: string) => void;
  onGoogleSignIn?: (clientIdInput: string) => void;
  onGoogleSyncNow?: () => void;
  onGoogleSignOut?: () => void;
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
  isGoogleAuthBusy = false,
  isSyncing = false,
  onClose,
  onSave,
  onGoogleSignIn,
  onGoogleSyncNow,
  onGoogleSignOut,
  onImportBackup,
  onYearlyRollover,
  onToast,
}: SettingsModalProps) {
  const [sheetInput, setSheetInput] = useState(spreadsheetId);
  const [gasInput, setGasInput] = useState(gasUrl);
  const [googleClientIdInput, setGoogleClientIdInput] = useState(googleAuth.clientId);
  const [checkingOta, setCheckingOta] = useState(false);
  const [otaInfo, setOtaInfo] = useState<DesktopOtaReleaseInfo | null>(null);
  const [otaError, setOtaError] = useState<string | null>(null);
  const fileInputRef = useRef<HTMLInputElement | null>(null);

  useEffect(() => {
    if (isOpen) {
      setSheetInput(spreadsheetId);
      setGasInput(gasUrl);
      setGoogleClientIdInput(googleAuth.clientId);
    }
  }, [isOpen, spreadsheetId, gasUrl, googleAuth.clientId]);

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

  return (
    <div
      role="dialog"
      aria-modal="true"
      onClick={(e) => {
        if (e.target === e.currentTarget) onClose();
      }}
      className="fixed inset-0 bg-black/75 backdrop-blur-md z-50 flex items-center justify-center p-4"
    >
      <div className="crystal-card rounded-3xl max-w-lg w-full p-6 space-y-5 max-h-[90vh] overflow-y-auto">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2.5">
            <span className="w-9 h-9 rounded-xl bg-sky-400/15 border border-sky-400/30 flex items-center justify-center text-sky-300">
              <SlidersHorizontal className="w-4 h-4" />
            </span>
            <div>
              <h3 className="text-base font-bold text-white">ตั้งค่าฐานข้อมูล &amp; Google Drive</h3>
              <p className="text-[11px] text-slate-400">
                Primary Sheet: <span className="font-mono text-sky-300">{activeWorkbookName}</span> &bull; Drive{' '}
                <span className="font-mono text-emerald-300">{GOOGLE_DRIVE_FOLDER}</span>
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="ปิด"
            className="w-8 h-8 rounded-full crystal-btn-ghost flex items-center justify-center cursor-pointer"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        {/* Gmail OAuth + Google Drive Direct Sync */}
        <div className="crystal-well rounded-2xl p-4 border border-emerald-400/25 space-y-3">
          <div className="flex items-center justify-between gap-2 flex-wrap">
            <div className="flex items-center gap-2 text-emerald-300 text-xs font-bold">
              {googleAuth.isSignedIn ? (
                <CheckCircle2 className="w-4 h-4 text-emerald-400" />
              ) : (
                <LogIn className="w-4 h-4 text-emerald-400" />
              )}
              <span>เข้าสู่ระบบด้วย Gmail (Google Drive Auto-Restore &amp; Sheets v4)</span>
            </div>
            {googleAuth.isSignedIn && (
              <span className="text-[11px] px-2 py-0.5 rounded-full bg-emerald-500/15 text-emerald-300 font-medium">
                เชื่อมต่อแล้ว
              </span>
            )}
          </div>

          {googleAuth.isSignedIn ? (
            <div className="space-y-2.5">
              <div className="rounded-xl bg-white/5 border border-white/10 p-3 text-xs space-y-1">
                <div className="font-semibold text-white">
                  {googleAuth.user?.name || googleAuth.user?.email || 'บัญชี Gmail'}
                </div>
                {googleAuth.user?.email && (
                  <div className="text-slate-300 font-mono text-[11px]">{googleAuth.user.email}</div>
                )}
                <div className="text-[11px] text-slate-400">
                  ค้นหาไฟล์ {activeWorkbookName} และกู้คืน/สำรองค่าตั้งจาก Google Drive อัตโนมัติ ไม่ต้องวาง Apps Script URL
                </div>
              </div>
              <div className="flex items-center gap-2 flex-wrap">
                <button
                  type="button"
                  disabled={isGoogleAuthBusy || isSyncing}
                  onClick={() => onGoogleSyncNow?.()}
                  className="crystal-btn-primary rounded-xl px-4 py-1.5 text-xs font-semibold inline-flex items-center gap-1.5 cursor-pointer disabled:opacity-50"
                >
                  <RefreshCw className={`w-3.5 h-3.5 ${isSyncing ? 'animate-spin' : ''}`} />
                  <span>{isSyncing ? 'กำลังซิงค์ Drive...' : 'ซิงค์ Google Drive ทันที'}</span>
                </button>
                <button
                  type="button"
                  disabled={isGoogleAuthBusy || isSyncing}
                  onClick={() => onGoogleSignOut?.()}
                  className="crystal-btn-ghost rounded-xl px-3 py-1.5 text-xs font-medium inline-flex items-center gap-1.5 cursor-pointer disabled:opacity-50"
                >
                  <LogOut className="w-3.5 h-3.5" />
                  <span>ออกจากระบบ</span>
                </button>
              </div>
            </div>
          ) : (
            <div className="space-y-2.5">
              <p className="text-[11px] text-slate-300 leading-relaxed">
                เข้าสู่ระบบด้วย Gmail เพื่อดึงไฟล์ <span className="font-mono text-sky-300">{activeWorkbookName}</span>{' '}
                และค่าตั้งเดิมจาก <span className="font-mono text-sky-300">drive.google.com</span>{' '}
                กลับมาทันทีโดยไม่ต้องวาง Apps Script URL เอง
              </p>
              <div>
                <label htmlFor="settingGoogleClientId" className="block text-[11px] text-slate-400 mb-1">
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
                  className="crystal-input rounded-xl px-3 py-2 text-xs w-full font-mono"
                />
              </div>
              <div className="text-[10px] text-slate-400 leading-relaxed">
                Authorized Redirect URI (สำหรับ Electron/PC):{' '}
                <span className="font-mono text-sky-300 select-all">{HEALTHHUB_ELECTRON_REDIRECT_URI}</span>
              </div>
              <button
                type="button"
                disabled={isGoogleAuthBusy || isSyncing}
                onClick={() => onGoogleSignIn?.(googleClientIdInput)}
                className="crystal-btn-primary rounded-xl px-4 py-2 text-xs font-semibold inline-flex items-center gap-2 cursor-pointer disabled:opacity-50"
              >
                <LogIn className="w-3.5 h-3.5" />
                <span>
                  {isGoogleAuthBusy ? 'กำลังเปิดเบราว์เซอร์เข้าสู่ระบบ Gmail...' : 'เข้าสู่ระบบด้วย Gmail & กู้คืนจาก Drive'}
                </span>
              </button>
            </div>
          )}
        </div>

        <GeminiCoachSettingsCard onToast={onToast} />

        <div className="crystal-well rounded-2xl p-4 border border-amber-400/25 space-y-2.5">
          <div className="flex items-center gap-2 text-amber-300 text-xs font-bold">
            <Sparkles className="w-4 h-4" />
            <span>สำหรับผู้ใช้ใหม่: คัดลอก Template ชีตส่วนตัว ({activeWorkbookName})</span>
          </div>
          <p className="text-[11px] text-slate-400 leading-relaxed">
            เก็บ Google Sheet หลักไว้ในโฟลเดอร์ Google Drive <span className="font-mono text-slate-200">{GOOGLE_DRIVE_FOLDER}</span>{' '}
            พร้อมแท็บ DASHBOARD, NUTRITION, WORKOUT, BODYCOMP, SLEEP และ GYM_CHECKLIST แล้วนำลิงก์มาวางด้านล่าง
          </p>
          <a
            href={TEMPLATE_COPY_URL}
            target="_blank"
            rel="noopener noreferrer"
            className="w-full flex items-center justify-center gap-2 py-2.5 px-4 rounded-xl bg-amber-400/15 hover:bg-amber-400/25 text-amber-300 border border-amber-400/35 text-xs font-bold transition"
          >
            <Copy className="w-3.5 h-3.5" />
            <span>สร้าง Google Sheet ใหม่ (Make a Copy)</span>
          </a>
        </div>

        <div className="space-y-1.5">
          <label htmlFor="settingSheetId" className="text-xs font-semibold text-slate-300">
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
            className="crystal-input w-full rounded-xl px-3.5 py-2.5 text-xs font-mono"
          />
        </div>

        <div className="space-y-1.5">
          <label htmlFor="settingGasUrl" className="text-xs font-semibold text-slate-300">
            GAS Web App URL (สำหรับส่งข้อมูลเข้าชีต)
          </label>
          <input
            id="settingGasUrl"
            type="text"
            value={gasInput}
            onChange={(e) => setGasInput(e.target.value)}
            placeholder="https://script.google.com/macros/s/.../exec"
            className="crystal-input w-full rounded-xl px-3.5 py-2.5 text-xs font-mono"
          />
        </div>

        <div className="crystal-well rounded-2xl p-4 border border-sky-400/25 space-y-3">
          <div className="flex items-center justify-between gap-2">
            <div className="flex items-center gap-2 text-sky-300 text-xs font-bold">
              <Database className="w-4 h-4" />
              <span>Export Excel / CSV &amp; JSON Backup ({GOOGLE_DRIVE_FOLDER})</span>
            </div>
            <span className="text-[10px] font-mono text-slate-400">{totalRecords} records</span>
          </div>
          <p className="text-[11px] text-slate-400 leading-relaxed">
            ส่งออกไฟล์เปิดใน Microsoft Excel ได้ทันที (ครบ 6 แท็บ) หรือสำรอง/กู้คืนไฟล์ JSON สำหรับเก็บในโฟลเดอร์ Google Drive{' '}
            <span className="font-mono text-slate-200">{GOOGLE_DRIVE_FOLDER}</span>
          </p>
          <div className="grid grid-cols-2 gap-2">
            <button
              type="button"
              onClick={handleExportExcel}
              className="flex items-center justify-center gap-1.5 py-2 px-3 rounded-xl bg-emerald-400/15 hover:bg-emerald-400/25 text-emerald-300 border border-emerald-400/35 text-xs font-bold cursor-pointer transition"
            >
              <FileSpreadsheet className="w-3.5 h-3.5" />
              <span>Export Excel (.xls)</span>
            </button>
            <button
              type="button"
              onClick={handleExportCsv}
              className="flex items-center justify-center gap-1.5 py-2 px-3 rounded-xl bg-sky-400/15 hover:bg-sky-400/25 text-sky-300 border border-sky-400/35 text-xs font-bold cursor-pointer transition"
            >
              <FileText className="w-3.5 h-3.5" />
              <span>Export Multi-Tab CSV</span>
            </button>
            <button
              type="button"
              onClick={handleExportJson}
              className="flex items-center justify-center gap-1.5 py-2 px-3 rounded-xl crystal-btn-ghost text-xs font-semibold cursor-pointer"
            >
              <HardDriveDownload className="w-3.5 h-3.5 text-amber-300" />
              <span>Export JSON Backup</span>
            </button>
            <button
              type="button"
              onClick={() => fileInputRef.current?.click()}
              className="flex items-center justify-center gap-1.5 py-2 px-3 rounded-xl crystal-btn-ghost text-xs font-semibold cursor-pointer"
            >
              <HardDriveUpload className="w-3.5 h-3.5 text-violet-300" />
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
        </div>

        <div className="crystal-well rounded-2xl p-4 border border-violet-400/25 space-y-2.5">
          <div className="flex items-center gap-2 text-violet-300 text-xs font-bold">
            <CalendarPlus className="w-4 h-4" />
            <span>Yearly Rollover ({activeWorkbookName} &rarr; {getWorkbookNameForYear(nextYear)})</span>
          </div>
          <p className="text-[11px] text-slate-400 leading-relaxed">
            ยกยอด Profile/Goals, WeeklyPlan, ยาต่อเนื่อง (Ongoing), ประวัติวัคซีน, บัตรฉุกเฉิน ICE และผลแล็บล่าสุด (Lab Baselines) ไปยังปี {nextYear} พร้อมเริ่ม Log รายวันใหม่
          </p>
          <button
            type="button"
            onClick={() => onYearlyRollover(nextYear)}
            className="w-full flex items-center justify-center gap-2 py-2 px-3 rounded-xl bg-violet-400/15 hover:bg-violet-400/25 text-violet-200 border border-violet-400/35 text-xs font-bold cursor-pointer transition"
          >
            <CalendarPlus className="w-3.5 h-3.5" />
            <span>Rollover สู่ {getWorkbookNameForYear(nextYear)}</span>
          </button>
        </div>

        {/* GitHub Releases OTA Version Check */}
        <div className="crystal-well rounded-2xl p-4 border border-emerald-400/20 space-y-2.5">
          <div className="flex items-center justify-between gap-2 flex-wrap">
            <div className="flex items-center gap-2 text-xs font-bold text-emerald-300">
              <RefreshCw className={`w-4 h-4 ${checkingOta ? 'animate-spin' : ''}`} />
              <span>อัปเดตแอป OTA (GitHub Releases) &bull; ปัจจุบัน v{HEALTHHUB_DESKTOP_VERSION}</span>
            </div>
            <div className="flex items-center gap-2">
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
                className="crystal-btn-ghost rounded-xl px-3 py-1.5 text-xs font-semibold cursor-pointer disabled:opacity-50"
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
                className="crystal-btn-primary rounded-xl px-3 py-1.5 text-xs font-semibold inline-flex items-center gap-1.5 cursor-pointer"
              >
                <ExternalLink className="w-3.5 h-3.5" />
                <span>เปิดหน้า GitHub Release</span>
              </button>
            </div>
          </div>

          {otaError && <div className="text-xs text-rose-400">{otaError}</div>}

          {otaInfo && (
            <div
              className={`rounded-xl p-3 text-xs space-y-1 border ${
                otaInfo.isUpdateAvailable
                  ? 'bg-emerald-500/10 border-emerald-400/30 text-emerald-200'
                  : 'bg-white/5 border-white/10 text-slate-300'
              }`}
            >
              <div className="font-semibold">
                {otaInfo.noReleasePublishedYet
                  ? `ยังไม่มี Release บน GitHub (v${otaInfo.currentVersionName})`
                  : otaInfo.isUpdateAvailable
                    ? `พบเวอร์ชันใหม่ ${otaInfo.tagName}!`
                    : `เป็นเวอร์ชันล่าสุดแล้ว (${otaInfo.tagName})`}
              </div>
              <div className="text-[11px] opacity-90 whitespace-pre-line">{otaInfo.changelog}</div>
              <div className="flex flex-wrap gap-3 pt-1">
                {otaInfo.apkDownloadUrl && (
                  <button
                    type="button"
                    onClick={() =>
                      window.open(otaInfo.apkDownloadUrl, '_blank', 'noopener,noreferrer')
                    }
                    className="text-[11px] font-semibold text-sky-300 hover:underline cursor-pointer"
                  >
                    ดาวน์โหลด Android OTA APK ({otaInfo.apkFileName || 'HealthHub.apk'})
                  </button>
                )}
                {otaInfo.pcZipDownloadUrl && (
                  <button
                    type="button"
                    onClick={() =>
                      window.open(otaInfo.pcZipDownloadUrl, '_blank', 'noopener,noreferrer')
                    }
                    className="text-[11px] font-semibold text-emerald-300 hover:underline cursor-pointer"
                  >
                    ดาวน์โหลด PC Portable ({otaInfo.pcZipFileName || 'HealthHub-pc.zip'})
                  </button>
                )}
              </div>
            </div>
          )}
        </div>

        <div className="flex gap-2.5 pt-1">
          <button
            type="button"
            onClick={() => onSave(DEFAULT_SPREADSHEET_ID, DEFAULT_GAS_URL)}
            className="flex-1 py-2.5 px-3 rounded-xl crystal-btn-ghost text-xs font-semibold cursor-pointer"
          >
            รีเซ็ต Master Sheet
          </button>
          <button
            type="button"
            onClick={() => onSave(extractSpreadsheetId(sheetInput), gasInput.trim())}
            className="flex-1 py-2.5 px-3 rounded-xl crystal-btn-primary text-xs font-bold cursor-pointer"
          >
            บันทึกการตั้งค่า
          </button>
        </div>
      </div>
    </div>
  );
}
