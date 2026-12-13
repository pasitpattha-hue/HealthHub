import { useState } from 'react';
import { Sparkles } from 'lucide-react';
import {
  GEMINI_SUPPORTED_MODELS,
  getGeminiKeyLast4,
  getGeminiModel,
  removeGeminiApiKey,
  saveGeminiApiKey,
  setGeminiModel,
  testGeminiConnection,
} from '../../services/geminiCurveCoach';
import { getHealthSyncFolderName, HEALTH_SYNC_FOLDER_NAME, setHealthSyncFolderName } from '../../services/driveActivityFiles';

interface Props {
  onToast: (message: string, type?: 'success' | 'error' | 'info') => void;
}

/** Settings card: Gemini API key (localStorage only), model selector and Health Sync Drive folder override. */
export function GeminiCoachSettingsCard({ onToast }: Props) {
  const [keyInput, setKeyInput] = useState('');
  const [last4, setLast4] = useState(() => getGeminiKeyLast4());
  const [model, setModel] = useState(() => getGeminiModel());
  const [folder, setFolder] = useState(() => getHealthSyncFolderName());
  const [testing, setTesting] = useState(false);
  const [testResult, setTestResult] = useState<{ ok: boolean; text: string } | null>(null);

  const canTest = keyInput.trim().length > 0 || last4 !== '';

  const save = () => {
    if (!keyInput.trim()) return;
    saveGeminiApiKey(keyInput);
    setKeyInput('');
    setLast4(getGeminiKeyLast4());
    setTestResult(null);
    onToast('บันทึก Gemini API Key ในเครื่องนี้แล้ว', 'success');
  };

  const remove = () => {
    removeGeminiApiKey();
    setLast4('');
    setKeyInput('');
    setTestResult(null);
    onToast('ลบ Gemini API Key แล้ว (กลับไปใช้โหมดออฟไลน์)', 'info');
  };

  const test = async () => {
    setTesting(true);
    setTestResult(null);
    const res = await testGeminiConnection({ apiKey: keyInput.trim() || undefined, model });
    setTesting(false);
    setTestResult({ ok: res.ok, text: res.messageTh });
  };

  const saveFolder = () => {
    setHealthSyncFolderName(folder);
    setFolder(getHealthSyncFolderName());
  };

  return (
    <div id="settingGeminiSection" className="crystal-well rounded-2xl p-4 border border-violet-400/25 space-y-3">
      <div className="flex items-center justify-between gap-2">
        <div className="flex items-center gap-2 text-violet-300 text-xs font-bold">
          <Sparkles className="w-4 h-4" aria-hidden="true" />
          <span>AI Coach (Gemini) &amp; Health Sync Drive</span>
        </div>
        {last4 && (
          <span className="px-2 py-0.5 rounded-full text-[10px] font-bold bg-emerald-500/15 text-emerald-300 border border-emerald-400/30">
            บันทึกคีย์แล้ว ••••{last4}
          </span>
        )}
      </div>

      <div className="space-y-1.5">
        <label htmlFor="settingGeminiApiKey" className="text-xs font-semibold text-slate-300">
          Gemini API Key (เก็บเฉพาะในเครื่องนี้ผ่าน localStorage เท่านั้น)
        </label>
        <input
          id="settingGeminiApiKey"
          type="password"
          autoComplete="off"
          spellCheck={false}
          value={keyInput}
          onChange={(e) => setKeyInput(e.target.value)}
          placeholder={last4 ? `บันทึกไว้แล้ว (••••${last4}) — พิมพ์คีย์ใหม่เพื่อแทนที่` : 'วาง Gemini API Key (AIza...) — ไม่บังคับ (มีโหมดออฟไลน์)'}
          className="crystal-input w-full rounded-xl px-3 py-2 text-xs font-mono"
        />
        <div className="flex flex-wrap gap-2">
          <button type="button" onClick={save} disabled={!keyInput.trim()} className="crystal-btn-primary rounded-xl px-3 py-1.5 text-xs font-semibold cursor-pointer disabled:opacity-50">
            บันทึกคีย์
          </button>
          <button type="button" onClick={() => void test()} disabled={!canTest || testing} className="crystal-btn-ghost rounded-xl px-3 py-1.5 text-xs font-semibold cursor-pointer disabled:opacity-50">
            {testing ? 'กำลังทดสอบ...' : 'ทดสอบการเชื่อมต่อ'}
          </button>
          {last4 && (
            <button type="button" onClick={remove} className="crystal-btn-ghost rounded-xl px-3 py-1.5 text-xs font-semibold text-rose-300 cursor-pointer">
              ลบคีย์
            </button>
          )}
        </div>
        {testResult && (
          <p role="status" className={`text-[11px] ${testResult.ok ? 'text-emerald-300' : 'text-rose-300'}`}>
            {testResult.ok ? '✓ ' : '✕ '}
            {testResult.text}
          </p>
        )}
      </div>

      <div className="space-y-1.5">
        <label htmlFor="settingGeminiModel" className="text-xs font-semibold text-slate-300">
          โมเดล Gemini สำหรับวิเคราะห์กราฟ
        </label>
        <select
          id="settingGeminiModel"
          value={model}
          onChange={(e) => {
            setModel(e.target.value);
            setGeminiModel(e.target.value);
          }}
          className="crystal-input w-full rounded-xl px-3 py-2 text-xs"
        >
          {GEMINI_SUPPORTED_MODELS.map((m) => (
            <option key={m.id} value={m.id}>
              {m.label} — {m.tag}
            </option>
          ))}
        </select>
      </div>

      <div className="space-y-1.5">
        <label htmlFor="settingHealthSyncFolder" className="text-xs font-semibold text-slate-300">
          โฟลเดอร์ Health Sync บน Google Drive (ไม่บังคับ)
        </label>
        <input
          id="settingHealthSyncFolder"
          type="text"
          value={folder}
          onChange={(e) => setFolder(e.target.value)}
          onBlur={saveFolder}
          onKeyDown={(e) => e.key === 'Enter' && saveFolder()}
          placeholder={HEALTH_SYNC_FOLDER_NAME}
          className="crystal-input w-full rounded-xl px-3 py-2 text-xs"
        />
        <p className="text-[11px] text-slate-400">หากไม่พบโฟลเดอร์นี้ ระบบจะค้นหาไฟล์ .fit/.tcx ทั้งไดรฟ์อัตโนมัติ</p>
      </div>

      <p className="text-[10px] text-slate-500 leading-relaxed">
        คีย์ถูกเก็บใน localStorage ของเครื่องนี้เท่านั้น ไม่ถูกส่งไป Google Drive, ไม่รวมใน JSON Backup และไม่เขียนลง healthhub-local.json
      </p>
    </div>
  );
}
