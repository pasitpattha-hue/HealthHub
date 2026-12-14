import {
  Calendar,
  Clapperboard,
  Dumbbell,
  ExternalLink,
  Footprints,
  HeartPulse,
  LayoutDashboard,
  Moon,
  Plus,
  RefreshCw,
  ScanLine,
  Share2,
  SlidersHorizontal,
  Stethoscope,
  Utensils,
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
  const isUnconfigured = !spreadsheetId || spreadsheetId === DEFAULT_SPREADSHEET_ID;
  const sheetUrl = `https://docs.google.com/spreadsheets/d/${spreadsheetId}/edit`;

  const navItems: Array<{
    id: WorkspaceView;
    label: string;
    icon: typeof LayoutDashboard;
    count?: number;
  }> = [
    { id: 'overview', label: 'ภาพรวมสุขภาพ', icon: LayoutDashboard },
    { id: 'nutrition', label: 'โภชนาการ & โปรตีน', icon: Utensils, count: counts.nutrition },
    { id: 'workout', label: 'วิ่ง & คาร์ดิโอ', icon: Footprints, count: counts.workout },
    { id: 'bodycomp', label: 'สรีระ & มวลกล้ามเนื้อ', icon: ScanLine, count: counts.bodycomp },
    { id: 'sleep', label: 'การนอน & HRV', icon: Moon, count: counts.sleep },
    { id: 'gym', label: 'เวทเทรนนิ่ง & PRs', icon: Dumbbell, count: counts.gym },
    { id: 'medical', label: 'การแพทย์ & บัตร ICE', icon: Stethoscope, count: counts.medical },
  ];

  return (
    <header className="sticky top-0 z-40 crystal-header px-4 sm:px-6 py-3">
      <div className="max-w-7xl mx-auto flex flex-col gap-3">
        <div className="flex items-center justify-between gap-3 flex-wrap">
          <div className="flex items-center gap-3">
            <div className="w-10 h-10 rounded-xl bg-emerald-600 text-white flex items-center justify-center shadow-sm">
              <HeartPulse className="w-5 h-5" />
            </div>
            <div>
              <div className="flex items-center gap-2">
                <h1 className="text-base sm:text-lg font-bold tracking-tight text-slate-900 dark:text-slate-100">
                  HealthHub
                </h1>
                <span
                  className={
                    isUnconfigured
                      ? 'text-[10px] font-bold px-2.5 py-0.5 rounded-full bg-amber-50 dark:bg-amber-950/50 text-amber-700 dark:text-amber-300 border border-amber-200 dark:border-amber-800'
                      : 'text-[10px] font-bold px-2.5 py-0.5 rounded-full bg-emerald-50 dark:bg-emerald-950/60 text-emerald-700 dark:text-emerald-300 border border-emerald-200 dark:border-emerald-800'
                  }
                >
                  {isUnconfigured ? 'ยังไม่ผูกชีต' : 'เชื่อมต่อแล้ว'}
                </span>
              </div>
              <p className="text-[11px] text-slate-500 dark:text-slate-400 flex items-center gap-2 flex-wrap">
                <span>{lastSyncLabel}</span>
              </p>
            </div>
          </div>

          <div className="flex items-center gap-2 flex-wrap">
            <select
              value={activeYear}
              onChange={(e) => onChangeYear(Number(e.target.value))}
              aria-label="เลือกปีฐานข้อมูล"
              className="h-9 rounded-xl px-2.5 text-xs font-semibold tabular-nums bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-200 border border-slate-200 dark:border-slate-700 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500"
            >
              {SUPPORTED_YEARS.map((yr) => (
                <option key={yr} value={yr}>
                  {yr}_HealthHub
                </option>
              ))}
            </select>

            <div
              className="inline-flex items-center rounded-xl bg-slate-100 dark:bg-slate-800 p-0.5 border border-slate-200 dark:border-slate-700 text-xs"
              role="group"
              aria-label="เลือกช่วงเวลา"
            >
              {PERIOD_MODES.map((m) => (
                <button
                  key={m.id}
                  type="button"
                  onClick={() => onChangePeriodMode(m.id)}
                  className={
                    periodMode === m.id
                      ? 'px-2.5 py-1 rounded-lg font-semibold bg-white dark:bg-slate-900 text-emerald-700 dark:text-emerald-300 shadow-xs cursor-pointer transition focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500'
                      : 'px-2.5 py-1 rounded-lg font-medium text-slate-500 dark:text-slate-400 hover:text-slate-900 dark:hover:text-slate-100 cursor-pointer transition focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500'
                  }
                >
                  {m.label}
                </button>
              ))}
            </div>

            <div className="flex items-center gap-1.5 h-9 rounded-xl px-3 text-xs bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-200 border border-slate-200 dark:border-slate-700">
              <Calendar className="w-3.5 h-3.5 text-emerald-600 dark:text-emerald-400" />
              <select
                value={selectedPeriodValue}
                onChange={(e) => onChangePeriodValue(e.target.value)}
                aria-label="เลือกช่วงวันที่"
                className="bg-transparent font-semibold tabular-nums cursor-pointer pr-1 max-w-[210px] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500"
              >
                {periodMode === 'week' &&
                  weeks.map((w) => (
                    <option key={w.key} value={w.key}>
                      {w.label} ({w.dates.length} วัน)
                    </option>
                  ))}
                {periodMode === 'month' &&
                  months.map((m) => (
                    <option key={m.key} value={m.key}>
                      {m.label} ({m.dates.length} วัน)
                    </option>
                  ))}
                {periodMode === 'day' &&
                  (dates.length > 0 ? (
                    dates.map((d) => (
                      <option key={d} value={d}>
                        {d}
                      </option>
                    ))
                  ) : (
                    <option value="">กำลังโหลด...</option>
                  ))}
              </select>
            </div>

            <button
              type="button"
              disabled={isSyncing}
              onClick={onSync}
              className="crystal-btn-primary flex items-center gap-1.5 h-9 px-3.5 rounded-xl text-xs font-bold cursor-pointer disabled:opacity-70 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500"
            >
              <RefreshCw className={`w-3.5 h-3.5 ${isSyncing ? 'animate-spin' : ''}`} />
              <span>{isSyncing ? 'กำลังซิงค์...' : 'ซิงค์ Google Drive'}</span>
            </button>

            <button
              type="button"
              onClick={onOpenAddMeal}
              className="crystal-btn-ghost flex items-center gap-1.5 h-9 px-3 rounded-xl text-xs font-semibold cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500"
              title="บันทึกมื้ออาหาร"
            >
              <Plus className="w-3.5 h-3.5 text-emerald-600 dark:text-emerald-400" />
              <span className="hidden sm:inline">+ บันทึกมื้ออาหาร</span>
            </button>

            <button
              type="button"
              onClick={onOpenReel}
              className="crystal-btn-ghost flex items-center gap-1.5 h-9 px-3 rounded-xl text-xs font-semibold cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500"
              title="สร้างภาพสรุปรายเดือน IG Reel"
            >
              <Clapperboard className="w-3.5 h-3.5 text-amber-500" />
              <span className="hidden lg:inline">สรุป Reel</span>
            </button>

            <button
              type="button"
              onClick={onOpenEcosystem}
              aria-label="เชื่อมต่อแอปสุขภาพ"
              className="crystal-btn-ghost flex items-center justify-center w-9 h-9 rounded-xl cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500"
              title="เชื่อมต่อ Samsung Health, MFP, Huawei"
            >
              <Share2 className="w-4 h-4" />
            </button>

            {!isUnconfigured && (
              <a
                href={sheetUrl}
                target="_blank"
                rel="noopener noreferrer"
                aria-label="เปิด Google Sheets"
                className="crystal-btn-ghost flex items-center justify-center w-9 h-9 rounded-xl focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500"
                title="เปิด Google Sheets"
              >
                <ExternalLink className="w-4 h-4" />
              </a>
            )}

            <button
              type="button"
              onClick={onOpenSettings}
              aria-label="การตั้งค่า"
              className="crystal-btn-ghost flex items-center justify-center w-9 h-9 rounded-xl cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500"
              title="ตั้งค่าฐานข้อมูล & Google Drive"
            >
              <SlidersHorizontal className="w-4 h-4" />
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
                    ? 'px-3.5 py-2 rounded-xl text-xs font-bold flex items-center gap-2 shrink-0 cursor-pointer transition bg-emerald-50 dark:bg-emerald-950/60 text-emerald-700 dark:text-emerald-300 border border-emerald-200 dark:border-emerald-800 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500'
                    : 'px-3.5 py-2 rounded-xl text-xs font-semibold flex items-center gap-2 shrink-0 cursor-pointer transition text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-slate-100 hover:bg-slate-100 dark:hover:bg-slate-800 border border-transparent focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-500'
                }
              >
                <Icon className="w-3.5 h-3.5" />
                <span>{item.label}</span>
                {item.count !== undefined && (
                  <span className="text-[10px] px-1.5 py-0.5 rounded-full bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300 font-semibold tabular-nums">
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
