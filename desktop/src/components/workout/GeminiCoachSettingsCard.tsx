import { useCallback, useEffect, useMemo, useState } from 'react';
import { KeyRound, RefreshCw, Sparkles } from 'lucide-react';
import {
  DEFAULT_GEMINI_MODEL,
  fetchAvailableGeminiModels,
  GEMINI_SUPPORTED_MODELS,
  getCachedGeminiModels,
  getGeminiKeyLast4,
  getGeminiModel,
  hasEnvGeminiApiKey,
  hydrateGeminiKeyFromDesktopStore,
  removeGeminiApiKey,
  saveGeminiApiKey,
  setGeminiModel,
  testGeminiConnection,
} from '../../services/geminiCurveCoach';
import type { GeminiModelOption } from '../../services/geminiCurveCoach';
import { getHealthSyncFolderName, HEALTH_SYNC_FOLDER_NAME, setHealthSyncFolderName } from '../../services/driveActivityFiles';

interface Props {
  onToast: (message: string, type?: 'success' | 'error' | 'info') => void;
  mode?: 'full' | 'primary' | 'advanced';
  onOpenAdvanced?: () => void;
}

/** Settings card: Gemini API key (Electron safeStorage / browser localStorage), live model discovery and Health Sync Drive folder override. */
export function GeminiCoachSettingsCard({ onToast, mode = 'full', onOpenAdvanced }: Props) {
  const [keyInput, setKeyInput] = useState('');
  const [last4, setLast4] = useState(() => getGeminiKeyLast4());
  const [model, setModel] = useState(() => getGeminiModel());
  const [availableModels, setAvailableModels] = useState<GeminiModelOption[]>(() => {
    const cached = getCachedGeminiModels();
    return cached.length > 0 ? cached : [...GEMINI_SUPPORTED_MODELS];
  });
  const [loadingModels, setLoadingModels] = useState(false);
  const [modelNote, setModelNote] = useState<string | null>(null);
  const [folder, setFolder] = useState(() => getHealthSyncFolderName());
  const [testing, setTesting] = useState(false);
  const [testResult, setTestResult] = useState<{ ok: boolean; text: string } | null>(null);

  const discoverModels = useCallback(
    async (explicitKey?: string, silent = false) => {
      setLoadingModels(true);
      if (!silent) setModelNote(null);
      const res = await fetchAvailableGeminiModels({ apiKey: explicitKey?.trim() || undefined });
      setLoadingModels(false);
      if (res.models.length > 0) {
        setAvailableModels(res.models);
        const current = getGeminiModel();
        if (current !== DEFAULT_GEMINI_MODEL && !res.models.some((m) => m.id === current)) {
          setModel(res.models[0].id);
          setGeminiModel(res.models[0].id);
        }
      }
      if (res.ok) {
        setModelNote(`พบ ${res.models.length} โมเดลจาก Google AI`);
      } else if (!silent && res.errorTh) {
        setModelNote(res.errorTh);
      }
    },
    [],
  );

  useEffect(() => {
    let cancelled = false;
    void hydrateGeminiKeyFromDesktopStore().then((hydratedKey) => {
      if (cancelled) return;
      const l4 = getGeminiKeyLast4();
      setLast4(l4);
      if (hydratedKey || l4) {
        void discoverModels(hydratedKey || undefined, true);
      }
    });
    return () => {
      cancelled = true;
    };
  }, [discoverModels]);

  const selectOptions = useMemo(() => {
    if (availableModels.some((m) => m.id === model)) return availableModels;
    return [{ id: model, label: model, tag: 'เลือกอยู่' }, ...availableModels];
  }, [availableModels, model]);

  const groupedOptions = useMemo(() => {
    const g4: GeminiModelOption[] = [];
    const auto: GeminiModelOption[] = [];
    const other: GeminiModelOption[] = [];
    for (const m of selectOptions) {
      if (/^gemini-4/i.test(m.id) || /^gemini-helium$/i.test(m.id)) g4.push(m);
      else if (m.id.endsWith('-latest')) auto.push(m);
      else other.push(m);
    }
    return { g4, auto, other };
  }, [selectOptions]);

  const envActive = hasEnvGeminiApiKey() && last4 === '';
  const canTest = keyInput.trim().length > 0 || last4 !== '' || envActive;

  const renderGroupedSelectOptions = () => (
    <>
      {groupedOptions.g4.length > 0 && (
        <optgroup label="Gemini 4 (รุ่นใหม่ล่าสุด)">
          {groupedOptions.g4.map((m) => (
            <option key={m.id} value={m.id}>
              {m.label} ({m.id}) — {m.tag}
            </option>
          ))}
        </optgroup>
      )}
      {groupedOptions.auto.length > 0 && (
        <optgroup label="อัตโนมัติ (Evergreen)">
          {groupedOptions.auto.map((m) => (
            <option key={m.id} value={m.id}>
              {m.label} ({m.id}) — {m.tag}
            </option>
          ))}
        </optgroup>
      )}
      {groupedOptions.other.length > 0 && (
        <optgroup label="Gemini 3.x / 2.5 / อื่นๆ">
          {groupedOptions.other.map((m) => (
            <option key={m.id} value={m.id}>
              {m.label} ({m.id}) — {m.tag}
            </option>
          ))}
        </optgroup>
      )}
    </>
  );

  const save = () => {
    const trimmed = keyInput.trim();
    if (!trimmed) return;
    saveGeminiApiKey(trimmed);
    setKeyInput('');
    setLast4(getGeminiKeyLast4());
    setTestResult(null);
    onToast('บันทึก Gemini API Key ในเครื่องนี้แล้ว กำลังค้นหาโมเดล...', 'success');
    void discoverModels(trimmed, false);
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

  if (mode === 'primary') {
    return (
      <div
        id="settingGeminiSection"
        className="crystal-well rounded-2xl p-4 border border-slate-200 dark:border-slate-800 space-y-3 overflow-hidden"
      >
        <div className="flex items-center justify-between gap-2 flex-wrap">
          <div className="flex items-center gap-2 text-slate-900 dark:text-slate-100 text-xs font-bold">
            <Sparkles className="w-4 h-4 text-emerald-600 dark:text-emerald-400" aria-hidden="true" />
            <span>AI Coach / สถานะโมเดล Gemini</span>
          </div>
          {last4 ? (
            <span className="px-2.5 py-0.5 rounded-full text-[11px] font-semibold bg-emerald-50 dark:bg-emerald-950/60 text-emerald-700 dark:text-emerald-300 border border-emerald-200 dark:border-emerald-800">
              พร้อมใช้ ••••{last4}
            </span>
          ) : envActive ? (
            <span className="px-2.5 py-0.5 rounded-full text-[11px] font-semibold bg-emerald-50 dark:bg-emerald-950/60 text-emerald-700 dark:text-emerald-300 border border-emerald-200 dark:border-emerald-800">
              พร้อมใช้ (.env)
            </span>
          ) : (
            <span className="px-2.5 py-0.5 rounded-full text-[11px] font-medium bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300 border border-slate-200 dark:border-slate-700">
              โหมดโค้ชออฟไลน์อัตโนมัติ
            </span>
          )}
        </div>

        <div className="space-y-2 min-w-0">
          <label htmlFor="settingGeminiModel" className="sr-only">
            โมเดล Gemini สำหรับวิเคราะห์กราฟ
          </label>
          <select
            id="settingGeminiModel"
            value={model}
            onChange={(e) => {
              setModel(e.target.value);
              setGeminiModel(e.target.value);
            }}
            className="crystal-input block w-full min-w-0 max-w-full truncate rounded-xl px-3 py-2 text-xs focus-visible:ring-2 focus-visible:ring-emerald-500"
          >
            {renderGroupedSelectOptions()}
          </select>

          <div className="flex items-center gap-2 flex-wrap">
            {canTest && (
              <button
                type="button"
                onClick={() => void discoverModels(keyInput.trim() || undefined, false)}
                disabled={loadingModels}
                className="crystal-btn-ghost rounded-xl px-3 py-2 text-xs font-semibold inline-flex items-center gap-1.5 cursor-pointer disabled:opacity-50 focus-visible:ring-2 focus-visible:ring-emerald-500"
                title="ดึงรายชื่อโมเดลสดจาก Google AI (/v1beta/models)"
              >
                <RefreshCw className={`w-3.5 h-3.5 ${loadingModels ? 'animate-spin' : ''}`} />
                <span>{loadingModels ? 'กำลังค้นหา...' : 'ค้นหาโมเดล'}</span>
              </button>
            )}
            {canTest && (
              <button
                type="button"
                onClick={() => void test()}
                disabled={testing}
                className="crystal-btn-ghost rounded-xl px-3 py-2 text-xs font-semibold cursor-pointer disabled:opacity-50 focus-visible:ring-2 focus-visible:ring-emerald-500"
              >
                {testing ? 'กำลังทดสอบ...' : 'ทดสอบ AI'}
              </button>
            )}
            {onOpenAdvanced && (
              <button
                type="button"
                onClick={onOpenAdvanced}
                className="crystal-btn-ghost rounded-xl px-3 py-2 text-xs font-medium inline-flex items-center gap-1.5 cursor-pointer focus-visible:ring-2 focus-visible:ring-emerald-500"
              >
                <KeyRound className="w-3.5 h-3.5" />
                <span>{last4 ? 'จัดการคีย์' : 'ใส่ API Key'}</span>
              </button>
            )}
          </div>
        </div>

        {modelNote && (
          <p className="text-[11px] text-slate-600 dark:text-slate-400 break-words">{modelNote}</p>
        )}

        {testResult && (
          <p
            role="status"
            className={`text-[11px] font-medium break-words ${
              testResult.ok ? 'text-emerald-600 dark:text-emerald-400' : 'text-rose-600 dark:text-rose-400'
            }`}
          >
            {testResult.ok ? '✓ ' : '✕ '}
            {testResult.text}
          </p>
        )}
      </div>
    );
  }

  if (mode === 'advanced') {
    return (
      <div className="crystal-well rounded-2xl p-4 border border-slate-200 dark:border-slate-800 space-y-3">
        <div className="flex items-center justify-between gap-2 flex-wrap">
          <div className="flex items-center gap-2 text-slate-900 dark:text-slate-100 text-xs font-bold">
            <KeyRound className="w-4 h-4 text-emerald-600 dark:text-emerald-400" aria-hidden="true" />
            <span>ตั้งค่า API Key ขั้นสูง &amp; โฟลเดอร์ Health Sync Drive</span>
          </div>
          {last4 && (
            <span className="px-2 py-0.5 rounded-full text-[10px] font-bold bg-emerald-50 dark:bg-emerald-950/60 text-emerald-700 dark:text-emerald-300 border border-emerald-200 dark:border-emerald-800">
              บันทึกคีย์แล้ว ••••{last4}
            </span>
          )}
        </div>

        <div className="space-y-1.5">
          <label htmlFor="settingGeminiApiKey" className="text-xs font-semibold text-slate-700 dark:text-slate-300">
            Gemini API Key (เข้ารหัสในเครื่องผ่าน Electron safeStorage / เบราว์เซอร์ localStorage)
          </label>
          <input
            id="settingGeminiApiKey"
            type="password"
            autoComplete="off"
            spellCheck={false}
            value={keyInput}
            onChange={(e) => setKeyInput(e.target.value)}
            placeholder={
              last4
                ? `บันทึกไว้แล้ว (••••${last4}) — พิมพ์คีย์ใหม่เพื่อแทนที่`
                : 'วาง Google / Gemini API Key (AQ.... หรือ AIza...)'
            }
            className="crystal-input w-full rounded-xl px-3 py-2 text-xs font-mono focus-visible:ring-2 focus-visible:ring-emerald-500"
          />
          <div className="flex flex-wrap gap-2">
            <button
              type="button"
              onClick={save}
              disabled={!keyInput.trim()}
              className="crystal-btn-primary rounded-xl px-3 py-1.5 text-xs font-semibold cursor-pointer disabled:opacity-50 focus-visible:ring-2 focus-visible:ring-emerald-500"
            >
              บันทึกคีย์
            </button>
            <button
              type="button"
              onClick={() => void test()}
              disabled={!canTest || testing}
              className="crystal-btn-ghost rounded-xl px-3 py-1.5 text-xs font-semibold cursor-pointer disabled:opacity-50 focus-visible:ring-2 focus-visible:ring-emerald-500"
            >
              {testing ? 'กำลังทดสอบ...' : 'ทดสอบการเชื่อมต่อ'}
            </button>
            {last4 && (
              <button
                type="button"
                onClick={remove}
                className="crystal-btn-ghost rounded-xl px-3 py-1.5 text-xs font-semibold text-rose-600 dark:text-rose-300 cursor-pointer focus-visible:ring-2 focus-visible:ring-emerald-500"
              >
                ลบคีย์
              </button>
            )}
          </div>
          {testResult && (
            <p
              role="status"
              className={`text-[11px] font-medium ${
                testResult.ok ? 'text-emerald-600 dark:text-emerald-400' : 'text-rose-600 dark:text-rose-400'
              }`}
            >
              {testResult.ok ? '✓ ' : '✕ '}
              {testResult.text}
            </p>
          )}
        </div>

        <div className="space-y-1.5">
          <label htmlFor="settingHealthSyncFolder" className="text-xs font-semibold text-slate-700 dark:text-slate-300">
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
            className="crystal-input w-full rounded-xl px-3 py-2 text-xs focus-visible:ring-2 focus-visible:ring-emerald-500"
          />
          <p className="text-[11px] text-slate-500 dark:text-slate-400">
            หากไม่พบโฟลเดอร์นี้ ระบบจะค้นหาไฟล์ .fit/.tcx ทั้งไดรฟ์อัตโนมัติ
          </p>
        </div>

        <p className="text-[10px] text-slate-500 leading-relaxed">
          คีย์ถูกเก็บเฉพาะในเครื่องนี้ (เข้ารหัสผ่าน Electron safeStorage บน Desktop หรือ localStorage บนเว็บ) ไม่ถูกส่งไป Google Drive, ไม่รวมใน JSON Backup และไม่เขียนลง healthhub-local.json
        </p>
      </div>
    );
  }

  return (
    <div id="settingGeminiSection" className="crystal-well rounded-2xl p-4 border border-violet-400/25 space-y-3 overflow-hidden">
      <div className="flex items-center justify-between gap-2 flex-wrap">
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
          Gemini API Key (เข้ารหัสในเครื่องผ่าน Electron safeStorage / เบราว์เซอร์ localStorage)
        </label>
        <input
          id="settingGeminiApiKey"
          type="password"
          autoComplete="off"
          spellCheck={false}
          value={keyInput}
          onChange={(e) => setKeyInput(e.target.value)}
          placeholder={last4 ? `บันทึกไว้แล้ว (••••${last4}) — พิมพ์คีย์ใหม่เพื่อแทนที่` : 'วาง Google / Gemini API Key (AQ.... หรือ AIza...)'}
          className="crystal-input w-full rounded-xl px-3 py-2 text-xs font-mono focus-visible:ring-2 focus-visible:ring-emerald-500"
        />
        <div className="flex flex-wrap gap-2">
          <button type="button" onClick={save} disabled={!keyInput.trim()} className="crystal-btn-primary rounded-xl px-3 py-1.5 text-xs font-semibold cursor-pointer disabled:opacity-50 focus-visible:ring-2 focus-visible:ring-emerald-500">
            บันทึกคีย์
          </button>
          <button type="button" onClick={() => void test()} disabled={!canTest || testing} className="crystal-btn-ghost rounded-xl px-3 py-1.5 text-xs font-semibold cursor-pointer disabled:opacity-50 focus-visible:ring-2 focus-visible:ring-emerald-500">
            {testing ? 'กำลังทดสอบ...' : 'ทดสอบการเชื่อมต่อ'}
          </button>
          {last4 && (
            <button type="button" onClick={remove} className="crystal-btn-ghost rounded-xl px-3 py-1.5 text-xs font-semibold text-rose-300 cursor-pointer focus-visible:ring-2 focus-visible:ring-emerald-500">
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

      <div className="space-y-1.5 min-w-0">
        <div className="flex items-center justify-between gap-2 flex-wrap">
          <label htmlFor="settingGeminiModel" className="text-xs font-semibold text-slate-300">
            โมเดล Gemini สำหรับวิเคราะห์กราฟ
          </label>
          <button
            type="button"
            onClick={() => void discoverModels(keyInput.trim() || undefined, false)}
            disabled={!canTest || loadingModels}
            className="crystal-btn-ghost rounded-lg px-2.5 py-1 text-[11px] font-semibold inline-flex items-center gap-1 cursor-pointer disabled:opacity-50"
          >
            <RefreshCw className={`w-3 h-3 ${loadingModels ? 'animate-spin' : ''}`} />
            <span>{loadingModels ? 'กำลังค้นหา...' : 'ค้นหาโมเดล'}</span>
          </button>
        </div>
        <select
          id="settingGeminiModel"
          value={model}
          onChange={(e) => {
            setModel(e.target.value);
            setGeminiModel(e.target.value);
          }}
          className="crystal-input block w-full min-w-0 max-w-full truncate rounded-xl px-3 py-2 text-xs focus-visible:ring-2 focus-visible:ring-emerald-500"
        >
          {renderGroupedSelectOptions()}
        </select>
        {modelNote && <p className="text-[11px] text-slate-400 break-words">{modelNote}</p>}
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
          className="crystal-input w-full rounded-xl px-3 py-2 text-xs focus-visible:ring-2 focus-visible:ring-emerald-500"
        />
        <p className="text-[11px] text-slate-400">หากไม่พบโฟลเดอร์นี้ ระบบจะค้นหาไฟล์ .fit/.tcx ทั้งไดรฟ์อัตโนมัติ</p>
      </div>

      <p className="text-[10px] text-slate-500 leading-relaxed">
        คีย์ถูกเก็บเฉพาะในเครื่องนี้ (เข้ารหัสผ่าน Electron safeStorage บน Desktop หรือ localStorage บนเว็บ) ไม่ถูกส่งไป Google Drive, ไม่รวมใน JSON Backup และไม่เขียนลง healthhub-local.json
      </p>
    </div>
  );
}
