import { useEffect, useRef, useState } from 'react';
import {
  CalendarPlus,
  Copy,
  Database,
  FileSpreadsheet,
  FileText,
  HardDriveDownload,
  HardDriveUpload,
  SlidersHorizontal,
  Sparkles,
  X,
} from 'lucide-react';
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

interface SettingsModalProps {
  isOpen: boolean;
  spreadsheetId: string;
  gasUrl: string;
  activeYear: number;
  telemetry: AllTelemetryState;
  onClose: () => void;
  onSave: (sheetId: string, gasUrl: string) => void;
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
  onClose,
  onSave,
  onImportBackup,
  onYearlyRollover,
  onToast,
}: SettingsModalProps) {
  const [sheetInput, setSheetInput] = useState(spreadsheetId);
  const [gasInput, setGasInput] = useState(gasUrl);
  const fileInputRef = useRef<HTMLInputElement | null>(null);

  useEffect(() => {
    if (isOpen) {
      setSheetInput(spreadsheetId);
      setGasInput(gasUrl);
    }
  }, [isOpen, spreadsheetId, gasUrl]);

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
            onChange={(e) => setSheetInput(e.target.value)}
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
