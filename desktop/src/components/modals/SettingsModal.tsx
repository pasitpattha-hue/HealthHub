import { useEffect, useState } from 'react';
import { Copy, SlidersHorizontal, Sparkles, X } from 'lucide-react';
import { DEFAULT_GAS_URL, DEFAULT_SPREADSHEET_ID, TEMPLATE_COPY_URL } from '../../utils/constants';
import { extractSpreadsheetId } from '../../utils/format';

interface SettingsModalProps {
  isOpen: boolean;
  spreadsheetId: string;
  gasUrl: string;
  onClose: () => void;
  onSave: (sheetId: string, gasUrl: string) => void;
}

export function SettingsModal({
  isOpen,
  spreadsheetId,
  gasUrl,
  onClose,
  onSave,
}: SettingsModalProps) {
  const [sheetInput, setSheetInput] = useState(spreadsheetId);
  const [gasInput, setGasInput] = useState(gasUrl);

  useEffect(() => {
    if (isOpen) {
      setSheetInput(spreadsheetId);
      setGasInput(gasUrl);
    }
  }, [isOpen, spreadsheetId, gasUrl]);

  if (!isOpen) return null;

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
              <h3 className="text-base font-bold text-white">ตั้งค่าฐานข้อมูล Google Sheets</h3>
              <p className="text-[11px] text-slate-400">ซิงค์ข้อมูลข้ามอุปกรณ์ Android &amp; Desktop</p>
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
            <span>สำหรับผู้ใช้ใหม่: คัดลอก Template ชีตส่วนตัว</span>
          </div>
          <p className="text-[11px] text-slate-400 leading-relaxed">
            คัดลอกโครงสร้างครบทุกแท็บพร้อมสูตรคำนวณ แล้วนำลิงก์มาวางด้านล่าง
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
            placeholder="วาง URL ชีต หรือ ID ที่นี่..."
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
