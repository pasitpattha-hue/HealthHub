import {
  Calendar,
  Clapperboard,
  Dumbbell,
  ExternalLink,
  Footprints,
  LayoutDashboard,
  Moon,
  Plus,
  RefreshCw,
  ScanLine,
  Share2,
  SlidersHorizontal,
  Stethoscope,
  Utensils,
  Zap,
} from 'lucide-react';
import type { MonthMeta, PeriodMode, WeekMeta, WorkspaceView } from '../types/health';
import { DEFAULT_SPREADSHEET_ID, SUPPORTED_YEARS } from '../utils/constants';

interface HeaderProps {
  spreadsheetId: string;
  lastSyncLabel: string;
  isSyncing: boolean;
  activeYear: number;
  onChangeYear: (year: number) => void;
  periodMode: PeriodMode;
  onChangePeriodMode: (mode: PeriodMode) => void;
  selectedPeriodValue: string;
  onChangePeriodValue: (val: string) => void;
  dates: string[];
  weeks: WeekMeta[];
  months: MonthMeta[];
  activeView: WorkspaceView;
  onSwitchWorkspace: (view: WorkspaceView) => void;
  counts: {
    nutrition: number;
    workout: number;
    bodycomp: number;
    sleep: number;
    gym: number;
    medical: number;
  };
  onSync: () => void;
  onOpenAddMeal: () => void;
  onOpenReel: () => void;
  onOpenEcosystem: () => void;
  onOpenSettings: () => void;
}

const PERIOD_MODES: Array<{ id: PeriodMode; label: string }> = [
  { id: 'day', label: 'รายวัน' },
  { id: 'week', label: 'รายสัปดาห์' },
  { id: 'month', label: 'รายเดือน' },
];

export function Header({
  spreadsheetId,
  lastSyncLabel,
  isSyncing,
  activeYear,
  onChangeYear,
  periodMode,
  onChangePeriodMode,
  selectedPeriodValue,
  onChangePeriodValue,
  dates,
  weeks,
  months,
  activeView,
  onSwitchWorkspace,
  counts,
  onSync,
  onOpenAddMeal,
  onOpenReel,
  onOpenEcosystem,
  onOpenSettings,
}: HeaderProps) {
  const isMaster = spreadsheetId === DEFAULT_SPREADSHEET_ID;
  const sheetUrl = `https://docs.google.com/spreadsheets/d/${spreadsheetId}/edit`;

  const navItems: Array<{
    id: WorkspaceView;
    label: string;
    icon: typeof LayoutDashboard;
    count?: number;
  }> = [
    { id: 'overview', label: 'ภาพรวม', icon: LayoutDashboard },
    { id: 'nutrition', label: 'โภชนาการ & 55 สารอาหาร', icon: Utensils, count: counts.nutrition },
    { id: 'workout', label: 'วิ่งเทรล & ชีวกลศาสตร์', icon: Footprints, count: counts.workout },
    { id: 'bodycomp', label: 'สรีระ 3D & APT', icon: ScanLine, count: counts.bodycomp },
    { id: 'sleep', label: 'การนอน & HRV', icon: Moon, count: counts.sleep },
    { id: 'gym', label: 'เวทเทรนนิ่ง & PRs', icon: Dumbbell, count: counts.gym },
    { id: 'medical', label: 'การแพทย์ & ICE', icon: Stethoscope, count: counts.medical },
  ];

  return (
    <header className="sticky top-0 z-40 crystal-header px-4 sm:px-6 py-3">
      <div className="max-w-7xl mx-auto flex flex-col gap-3">
        <div className="flex items-center justify-between gap-3 flex-wrap">
          <div className="flex items-center gap-3">
            <div className="w-10 h-10 rounded-2xl bg-gradient-to-br from-sky-300/25 via-sky-500/20 to-emerald-400/15 border border-sky-300/40 flex items-center justify-center shadow-lg shadow-sky-500/15">
              <Zap className="w-5 h-5 text-sky-300" />
            </div>
            <div>
              <div className="flex items-center gap-2">
                <h1 className="text-base sm:text-lg font-bold tracking-tight text-white">HealthHub Crystal</h1>
                <span
                  className={
                    isMaster
                      ? 'text-[10px] font-bold px-2.5 py-0.5 rounded-full bg-emerald-400/15 text-emerald-300 border border-emerald-400/30'
                      : 'text-[10px] font-bold px-2.5 py-0.5 rounded-full bg-amber-400/15 text-amber-300 border border-amber-400/30'
                  }
                >
                  {isMaster ? 'Master Hub' : 'Custom Sheet'}
                </span>
              </div>
              <p className="text-[11px] text-slate-400 flex items-center gap-2 flex-wrap">
                <span>{lastSyncLabel}</span>
                <span className="text-slate-600 hidden sm:inline">&bull;</span>
                <span className="font-mono text-[10px] text-slate-500 hidden sm:inline">
                  ID: {spreadsheetId.slice(0, 8)}...{spreadsheetId.slice(-4)}
                </span>
              </p>
            </div>
          </div>

          <div className="flex items-center gap-2 flex-wrap">
            <select
              value={activeYear}
              onChange={(e) => onChangeYear(Number(e.target.value))}
              aria-label="เลือกปีฐานข้อมูล"
              className="crystal-well rounded-xl px-2.5 py-1.5 text-xs font-mono font-bold text-sky-300 bg-obsidian-card focus:outline-none cursor-pointer"
            >
              {SUPPORTED_YEARS.map((yr) => (
                <option key={yr} value={yr} className="bg-obsidian-card text-white">
                  {yr}_HealthHub
                </option>
              ))}
            </select>

            <div className="crystal-well inline-flex items-center rounded-xl p-0.5 text-[11px]" role="group" aria-label="เลือกช่วงเวลา">
              {PERIOD_MODES.map((m) => (
                <button
                  key={m.id}
                  type="button"
                  onClick={() => onChangePeriodMode(m.id)}
                  className={
                    periodMode === m.id
                      ? 'px-2.5 py-1.5 rounded-lg font-bold bg-sky-400/20 text-sky-300 border border-sky-400/40 cursor-pointer transition'
                      : 'px-2.5 py-1.5 rounded-lg font-semibold text-slate-400 hover:text-white border border-transparent cursor-pointer transition'
                  }
                >
                  {m.label}
                </button>
              ))}
            </div>

            <div className="crystal-well flex items-center gap-1.5 rounded-xl px-3 py-1.5 text-xs text-slate-300">
              <Calendar className="w-3.5 h-3.5 text-sky-400" />
              <select
                value={selectedPeriodValue}
                onChange={(e) => onChangePeriodValue(e.target.value)}
                aria-label="เลือกช่วงวันที่"
                className="bg-transparent text-white font-semibold focus:outline-none cursor-pointer pr-1 max-w-[210px]"
              >
                {periodMode === 'week' &&
                  weeks.map((w) => (
                    <option key={w.key} value={w.key} className="bg-obsidian-card text-white">
                      {w.label} ({w.dates.length} วัน)
                    </option>
                  ))}
                {periodMode === 'month' &&
                  months.map((m) => (
                    <option key={m.key} value={m.key} className="bg-obsidian-card text-white">
                      {m.label} ({m.dates.length} วัน)
                    </option>
                  ))}
                {periodMode === 'day' &&
                  (dates.length > 0 ? (
                    dates.map((d) => (
                      <option key={d} value={d} className="bg-obsidian-card text-white">
                        {d}
                      </option>
                    ))
                  ) : (
                    <option value="" className="bg-obsidian-card text-white">
                      กำลังโหลด...
                    </option>
                  ))}
              </select>
            </div>

            <button
              type="button"
              disabled={isSyncing}
              onClick={onSync}
              className="crystal-btn-primary flex items-center gap-1.5 px-3.5 py-2 rounded-xl text-xs font-bold cursor-pointer disabled:opacity-70"
            >
              <RefreshCw className={`w-3.5 h-3.5 ${isSyncing ? 'animate-spin' : ''}`} />
              <span>{isSyncing ? 'กำลังซิงค์...' : 'ซิงค์ชีต'}</span>
            </button>

            <button
              type="button"
              onClick={onOpenAddMeal}
              className="crystal-btn-ghost flex items-center gap-1.5 px-3 py-2 rounded-xl text-xs font-semibold cursor-pointer text-emerald-300 border-emerald-400/30"
              title="เพิ่มมื้ออาหาร"
            >
              <Plus className="w-3.5 h-3.5" />
              <span className="hidden sm:inline">เพิ่มอาหาร</span>
            </button>

            <button
              type="button"
              onClick={onOpenReel}
              className="crystal-btn-ghost flex items-center gap-1.5 px-3 py-2 rounded-xl text-xs font-semibold cursor-pointer"
              title="สร้างภาพสรุปรายเดือน IG Reel"
            >
              <Clapperboard className="w-3.5 h-3.5 text-amber-300" />
              <span className="hidden lg:inline">Reel</span>
            </button>

            <button
              type="button"
              onClick={onOpenEcosystem}
              className="crystal-btn-ghost flex items-center justify-center w-9 h-9 rounded-xl cursor-pointer"
              title="เชื่อมต่อ Samsung Health, MFP, Huawei"
            >
              <Share2 className="w-4 h-4 text-sky-300" />
            </button>

            <a
              href={sheetUrl}
              target="_blank"
              rel="noopener noreferrer"
              className="crystal-btn-ghost flex items-center justify-center w-9 h-9 rounded-xl"
              title="เปิด Google Sheets"
            >
              <ExternalLink className="w-4 h-4 text-slate-300" />
            </a>

            <button
              type="button"
              onClick={onOpenSettings}
              className="crystal-btn-ghost flex items-center justify-center w-9 h-9 rounded-xl cursor-pointer"
              title="ตั้งค่าฐานข้อมูล"
            >
              <SlidersHorizontal className="w-4 h-4 text-slate-300" />
            </button>
          </div>
        </div>

        <nav aria-label="Workspace Modules" className="flex items-center gap-1.5 overflow-x-auto pb-0.5">
          {navItems.map((item) => {
            const Icon = item.icon;
            const active = activeView === item.id;
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => onSwitchWorkspace(item.id)}
                className={
                  active
                    ? 'px-3.5 py-2 rounded-xl text-xs font-bold flex items-center gap-2 shrink-0 cursor-pointer transition bg-sky-400/20 text-sky-300 border border-sky-400/40'
                    : 'px-3.5 py-2 rounded-xl text-xs font-semibold flex items-center gap-2 shrink-0 cursor-pointer transition text-slate-400 hover:text-white hover:bg-white/5 border border-transparent'
                }
              >
                <Icon className="w-3.5 h-3.5" />
                <span>{item.label}</span>
                {item.count !== undefined && (
                  <span className="text-[10px] px-1.5 py-0.2 rounded-full bg-white/10 text-slate-300 font-mono">
                    {item.count}
                  </span>
                )}
              </button>
            );
          })}
        </nav>
      </div>
    </header>
  );
}
