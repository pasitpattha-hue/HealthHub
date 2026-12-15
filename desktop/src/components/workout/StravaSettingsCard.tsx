import { useEffect, useState } from 'react';
import { Activity, ExternalLink, LogOut } from 'lucide-react';
import {
  clearStravaAuth,
  exchangeStravaAuthorizationCode,
  getStoredStravaAuth,
  hydrateStravaAuthFromDesktopStore,
  isStravaConfigured,
  saveStravaAuth,
  testStravaConnection,
} from '../../services/stravaService';

interface Props {
  onToast: (message: string, type?: 'success' | 'error' | 'info') => void;
}

export function StravaSettingsCard({ onToast }: Props) {
  const [clientId, setClientId] = useState(() => getStoredStravaAuth()?.clientId ?? '');
  const [clientSecret, setClientSecret] = useState('');
  const [refreshToken, setRefreshToken] = useState('');
  const [athleteName, setAthleteName] = useState(() => getStoredStravaAuth()?.athleteName ?? '');
  const [configured, setConfigured] = useState(() => isStravaConfigured());
  const [busy, setBusy] = useState(false);
  const [status, setStatus] = useState<{ ok: boolean; text: string } | null>(null);

  useEffect(() => {
    void hydrateStravaAuthFromDesktopStore().then((a) => {
      if (a) {
        if (a.clientId) setClientId(a.clientId);
        if (a.athleteName) setAthleteName(a.athleteName);
        setConfigured(Boolean(a.clientId && a.clientSecret && a.refreshToken));
      }
    });
  }, []);

  const canConnectOAuth =
    Boolean(window?.HealthHubDesktop?.authorizeStrava) &&
    clientId.trim().length > 0 &&
    (clientSecret.trim().length > 0 || Boolean(getStoredStravaAuth()?.clientSecret));

  const saveAndTest = async () => {
    const existing = getStoredStravaAuth();
    const cid = clientId.trim() || existing?.clientId || '';
    const sec = clientSecret.trim() || existing?.clientSecret || '';
    const ref = refreshToken.trim() || existing?.refreshToken || '';
    if (!cid || !sec || !ref) {
      setStatus({ ok: false, text: 'กรุณากรอก Client ID, Client Secret และ Refresh Token ให้ครบ (หรือกดเชื่อมต่อผ่านเบราว์เซอร์)' });
      return;
    }
    setBusy(true);
    setStatus(null);
    saveStravaAuth({
      clientId: cid,
      clientSecret: sec,
      refreshToken: ref,
      athleteName: existing?.athleteName,
    });
    const res = await testStravaConnection();
    setBusy(false);
    setConfigured(res.ok);
    if (res.athleteName) setAthleteName(res.athleteName);
    if (res.ok) {
      setClientSecret('');
      setRefreshToken('');
      onToast(res.messageTh, 'success');
    }
    setStatus({ ok: res.ok, text: res.messageTh });
  };

  const connectViaBrowser = async () => {
    const existing = getStoredStravaAuth();
    const cid = clientId.trim() || existing?.clientId || '';
    const sec = clientSecret.trim() || existing?.clientSecret || '';
    if (!cid || !sec || !window?.HealthHubDesktop?.authorizeStrava) return;
    setBusy(true);
    setStatus(null);
    try {
      const { code } = await window.HealthHubDesktop.authorizeStrava({ clientId: cid });
      const auth = await exchangeStravaAuthorizationCode({ clientId: cid, clientSecret: sec, code });
      setConfigured(true);
      setAthleteName(auth.athleteName || '');
      setClientSecret('');
      setRefreshToken('');
      const msg = `เชื่อมต่อ Strava สำเร็จ${auth.athleteName ? ` (${auth.athleteName})` : ''}`;
      setStatus({ ok: true, text: msg });
      onToast(msg, 'success');
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'เชื่อมต่อ Strava ไม่สำเร็จ';
      setStatus({ ok: false, text: msg });
    } finally {
      setBusy(false);
    }
  };

  const disconnect = () => {
    clearStravaAuth();
    setConfigured(false);
    setAthleteName('');
    setClientSecret('');
    setRefreshToken('');
    setStatus(null);
    onToast('ตัดการเชื่อมต่อ Strava แล้ว', 'info');
  };

  return (
    <div id="settingStravaSection" className="crystal-well rounded-2xl p-4 border border-slate-200 dark:border-slate-800 space-y-3">
      <div className="flex items-center justify-between gap-2 flex-wrap">
        <div className="flex items-center gap-2 text-slate-900 dark:text-slate-100 text-xs font-bold">
          <Activity className="w-4 h-4 text-orange-500" aria-hidden="true" />
          <span>Strava Direct Sync (API v3)</span>
        </div>
        {configured ? (
          <span className="px-2 py-0.5 rounded-full text-[10px] font-bold bg-orange-50 dark:bg-orange-950/50 text-orange-700 dark:text-orange-300 border border-orange-200 dark:border-orange-800">
            เชื่อมต่อแล้ว{athleteName ? ` • ${athleteName}` : ''}
          </span>
        ) : (
          <span className="px-2 py-0.5 rounded-full text-[10px] font-medium bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300 border border-slate-200 dark:border-slate-700">
            ยังไม่เชื่อมต่อ
          </span>
        )}
      </div>

      <p className="text-[11px] text-slate-500 dark:text-slate-400 leading-relaxed">
        ดึงรายการวิ่งและข้อมูลรายวินาที (HR, Cadence, Pace, Elevation) จาก Strava โดยตรง และสำรองขึ้น Google Drive appDataFolder เพื่อใช้บนมือถืออัตโนมัติ
      </p>
      <p className="text-[11px] text-amber-600 dark:text-amber-300/90 leading-relaxed bg-amber-500/10 border border-amber-500/20 rounded-xl px-3 py-2">
        หมายเหตุ: ปัจจุบัน Strava เปิดให้สร้าง API Application เฉพาะบัญชี Subscriber หากใช้บัญชี Strava ฟรี แนะนำซิงก์ผ่าน Health Sync → Google Drive หรือกด Export Original (.fit) จากหน้าเว็บ Strava แทนได้ฟรีครบทุกค่า (HR, Cadence, GPS, ความชัน)
      </p>

      <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
        <div>
          <label htmlFor="settingStravaClientId" className="block text-[11px] font-semibold text-slate-700 dark:text-slate-300 mb-1">
            Strava Client ID
          </label>
          <input
            id="settingStravaClientId"
            type="text"
            value={clientId}
            onChange={(e) => setClientId(e.target.value)}
            placeholder="เช่น 123456"
            className="crystal-input w-full rounded-xl px-3 py-2 text-xs font-mono focus-visible:ring-2 focus-visible:ring-orange-500"
          />
        </div>
        <div>
          <label htmlFor="settingStravaClientSecret" className="block text-[11px] font-semibold text-slate-700 dark:text-slate-300 mb-1">
            Strava Client Secret
          </label>
          <input
            id="settingStravaClientSecret"
            type="password"
            autoComplete="off"
            value={clientSecret}
            onChange={(e) => setClientSecret(e.target.value)}
            placeholder={configured ? 'บันทึกไว้แล้ว — ใส่ใหม่เพื่อเปลี่ยน' : 'Client Secret'}
            className="crystal-input w-full rounded-xl px-3 py-2 text-xs font-mono focus-visible:ring-2 focus-visible:ring-orange-500"
          />
        </div>
      </div>

      <div>
        <label htmlFor="settingStravaRefreshToken" className="block text-[11px] font-semibold text-slate-700 dark:text-slate-300 mb-1">
          Refresh Token (ไม่บังคับหากกดเชื่อมต่อผ่านเบราว์เซอร์)
        </label>
        <input
          id="settingStravaRefreshToken"
          type="password"
          autoComplete="off"
          value={refreshToken}
          onChange={(e) => setRefreshToken(e.target.value)}
          placeholder={configured ? 'บันทึกไว้แล้ว — ใส่ใหม่เพื่อเปลี่ยน' : 'Refresh Token'}
          className="crystal-input w-full rounded-xl px-3 py-2 text-xs font-mono focus-visible:ring-2 focus-visible:ring-orange-500"
        />
      </div>

      <div className="flex flex-wrap gap-2">
        {canConnectOAuth && (
          <button
            type="button"
            disabled={busy}
            onClick={() => void connectViaBrowser()}
            className="crystal-btn-primary rounded-xl px-3 py-1.5 text-xs font-semibold inline-flex items-center gap-1.5 cursor-pointer disabled:opacity-50"
          >
            <ExternalLink className="w-3.5 h-3.5" aria-hidden="true" />
            <span>{busy ? 'กำลังเชื่อมต่อ...' : 'เชื่อมต่อผ่านเบราว์เซอร์ Strava'}</span>
          </button>
        )}
        <button
          type="button"
          disabled={busy}
          onClick={() => void saveAndTest()}
          className="crystal-btn-ghost rounded-xl px-3 py-1.5 text-xs font-semibold cursor-pointer disabled:opacity-50"
        >
          {busy ? 'กำลังทดสอบ...' : 'บันทึก & ทดสอบ'}
        </button>
        {configured && (
          <button
            type="button"
            disabled={busy}
            onClick={disconnect}
            className="crystal-btn-ghost rounded-xl px-3 py-1.5 text-xs font-semibold text-rose-600 dark:text-rose-300 inline-flex items-center gap-1 cursor-pointer disabled:opacity-50"
          >
            <LogOut className="w-3.5 h-3.5" aria-hidden="true" />
            <span>ตัดการเชื่อมต่อ</span>
          </button>
        )}
      </div>

      {status && (
        <p role="status" className={`text-[11px] font-medium ${status.ok ? 'text-emerald-600 dark:text-emerald-400' : 'text-rose-600 dark:text-rose-400'}`}>
          {status.ok ? '✓ ' : '✕ '}
          {status.text}
        </p>
      )}
    </div>
  );
}
