import { act } from 'react';
import { createRoot } from 'react-dom/client';
import { renderToString } from 'react-dom/server';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { AllTelemetryState, PeriodContext } from '../../types/health';
import { DEFAULT_GAS_URL, DEFAULT_ICE_PROFILE, DEFAULT_SPREADSHEET_ID } from '../../utils/constants';
import { installMemoryStorage } from '../../utils/__fixtures__/memoryStorage';
import { OverviewView } from '../views/OverviewView';
import { SettingsModal } from './SettingsModal';

const SAMPLE_TELEMETRY: AllTelemetryState = {
  dashboardData: [],
  nutritionHeaders: [],
  nutritionData: [
    {
      date: '13/12/2026',
      mealType: 'มื้อกลางวัน',
      menu: 'อกไก่ย่าง + ข้าวกล้อง',
      calories: 560,
      protein: 48,
      carbs: 55,
      fat: 14,
      sugar: 3,
      fiber: 5,
      sodium: 620,
      note: '-',
      micros: {},
    },
  ],
  workoutData: [],
  bodycompData: [],
  sleepData: [],
  gymData: [],
  medicalVisits: [],
  medications: [],
  vaccines: [],
  labResults: [],
  iceProfile: DEFAULT_ICE_PROFILE,
  activeYear: 2026,
};

const SAMPLE_CTX: PeriodContext = {
  mode: 'day',
  modeLabel: 'รายวัน',
  title: '13/12/2026',
  dates: ['13/12/2026'],
};

describe('ECRS Redesign — Settings Progressive Disclosure & Overview Command Center', () => {
  (globalThis as unknown as { IS_REACT_ACT_ENVIRONMENT?: boolean }).IS_REACT_ACT_ENVIRONMENT = true;
  let root: ReturnType<typeof createRoot> | null = null;
  let host: HTMLDivElement | null = null;

  beforeEach(() => {
    if (typeof globalThis.ResizeObserver === 'undefined') {
      globalThis.ResizeObserver = class {
        observe() {}
        unobserve() {}
        disconnect() {}
      };
    }
    installMemoryStorage();
    host = document.createElement('div');
    document.body.appendChild(host);
    root = createRoot(host);
  });

  afterEach(async () => {
    await act(async () => {
      root?.unmount();
    });
    host?.remove();
    root = null;
    host = null;
    vi.restoreAllMocks();
  });

  it('auto-collapses Advanced settings when Gmail OAuth or Spreadsheet is connected, and expands on click', async () => {
    await act(async () => {
      root!.render(
        <SettingsModal
          isOpen={true}
          spreadsheetId="1ConfiguredDemoSheetId999"
          gasUrl={DEFAULT_GAS_URL}
          activeYear={2026}
          telemetry={SAMPLE_TELEMETRY}
          googleAuth={{
            isSignedIn: true,
            accessToken: 'demo-token',
            expiresAt: Date.now() + 60_000,
            user: { email: 'demo@example.com', name: 'Demo User' },
            clientId: 'demo-client-id',
          }}
          onClose={() => {}}
          onSave={() => {}}
          onImportBackup={() => {}}
          onYearlyRollover={() => {}}
          onToast={() => {}}
        />
      );
    });

    expect(host!.textContent).toContain('บัญชี Gmail & ซิงค์ Google Drive (1-Tap Sync)');
    expect(host!.textContent).toContain('อัปเดตแอป OTA');
    expect(host!.textContent).toContain('AI Coach / สถานะโมเดล Gemini');
    const modelSelect = host!.querySelector('#settingGeminiModel') as HTMLSelectElement | null;
    expect(modelSelect).not.toBeNull();
    expect(modelSelect!.className).toContain('w-full');
    expect(modelSelect!.className).toContain('min-w-0');

    const toggle = host!.querySelector('[data-testid="settings-advanced-toggle"]') as HTMLButtonElement;
    expect(toggle).not.toBeNull();
    expect(toggle.getAttribute('aria-expanded')).toBe('false');
    expect(host!.querySelector('#settingSheetId')).toBeNull();
    expect(host!.querySelector('#settingGasUrl')).toBeNull();

    await act(async () => {
      toggle.click();
    });

    expect(toggle.getAttribute('aria-expanded')).toBe('true');
    expect(host!.querySelector('#settingSheetId')).not.toBeNull();
    expect(host!.querySelector('#settingGasUrl')).not.toBeNull();
    expect(host!.textContent).toContain('สำรองไฟล์ 13 แท็บ & Rollover ข้ามปี');
  });

  it('auto-expands Advanced settings when neither Gmail nor Spreadsheet is configured', () => {
    const html = renderToString(
      <SettingsModal
        isOpen={true}
        spreadsheetId={DEFAULT_SPREADSHEET_ID}
        gasUrl={DEFAULT_GAS_URL}
        activeYear={2026}
        telemetry={SAMPLE_TELEMETRY}
        onClose={() => {}}
        onSave={() => {}}
        onImportBackup={() => {}}
        onYearlyRollover={() => {}}
        onToast={() => {}}
      />
    );
    expect(html).toContain('aria-expanded="true"');
    expect(html).toContain('settingSheetId');
    expect(html).toContain('settingGasUrl');
  });

  it('renders 1-Tap Manual Quick Action Strip & Calories + Protein Hero in OverviewView', async () => {
    const onOpenAddMeal = vi.fn();
    const onSyncDrive = vi.fn();
    const onOpenIceCard = vi.fn();
    const onSwitchWorkspace = vi.fn();

    await act(async () => {
      root!.render(
        <OverviewView
          ctx={SAMPLE_CTX}
          dates={['13/12/2026']}
          selectedDate="13/12/2026"
          telemetry={SAMPLE_TELEMETRY}
          onSwitchWorkspace={onSwitchWorkspace}
          onOpenAddMeal={onOpenAddMeal}
          onSyncDrive={onSyncDrive}
          onOpenIceCard={onOpenIceCard}
        />
      );
    });

    expect(host!.textContent).toContain('สมดุลแคลอรี่ & งบคงเหลือ (Intake vs TDEE)');
    expect(host!.textContent).toContain('เป้าหมายโปรตีนหลัก (120 g/วัน)');
    expect(host!.textContent).toContain('สารอาหารรองวันนี้: คาร์บ 55g');

    const findBtn = (label: string) =>
      Array.from(host!.querySelectorAll('button')).find((b) => b.textContent?.includes(label))!;

    await act(async () => {
      findBtn('+ บันทึกมื้ออาหาร').click();
      findBtn('ซิงค์กราฟวิ่ง (.fit/.tcx)').click();
      findBtn('ซิงค์ Google Drive').click();
      findBtn('บัตรฉุกเฉิน ICE').click();
    });

    expect(onOpenAddMeal).toHaveBeenCalledTimes(1);
    expect(onSwitchWorkspace).toHaveBeenCalledWith('workout');
    expect(onSyncDrive).toHaveBeenCalledTimes(1);
    expect(onOpenIceCard).toHaveBeenCalledTimes(1);
  });

  it('renders 1-click self-update button when desktop updater bridge is available', async () => {
    const installDesktopUpdate = vi.fn().mockResolvedValue({ started: true, version: '7.6.0' });
    (window as { HealthHubDesktop?: unknown }).HealthHubDesktop = {
      isElectron: true,
      installDesktopUpdate,
    };

    try {
      await act(async () => {
        root!.render(
          <SettingsModal
            isOpen={true}
            spreadsheetId="1ConfiguredDemoSheetId999"
            gasUrl={DEFAULT_GAS_URL}
            activeYear={2026}
            telemetry={SAMPLE_TELEMETRY}
            initialOtaInfo={{
              tagName: 'v7.6.0',
              versionName: '7.6.0',
              currentVersionName: '7.5.0',
              isUpdateAvailable: true,
              changelog: 'Auto-update test release',
              releaseUrl: 'https://github.com/pasitpattha-hue/HealthHub/releases/tag/v7.6.0',
              pcZipDownloadUrl:
                'https://github.com/pasitpattha-hue/HealthHub/releases/download/v7.6.0/HealthHub-v7.6.0-pc-portable.zip',
              pcZipFileName: 'HealthHub-v7.6.0-pc-portable.zip',
              noReleasePublishedYet: false,
            }}
            onClose={() => {}}
            onSave={() => {}}
            onImportBackup={() => {}}
            onYearlyRollover={() => {}}
            onToast={() => {}}
          />
        );
      });

      const btn = host!.querySelector('[data-testid="ota-self-update-btn"]') as HTMLButtonElement | null;
      expect(btn).not.toBeNull();
      expect(btn!.textContent).toContain('อัปเดตอัตโนมัติ & รีสตาร์ท');

      await act(async () => {
        btn!.click();
      });

      expect(installDesktopUpdate).toHaveBeenCalledWith({
        downloadUrl:
          'https://github.com/pasitpattha-hue/HealthHub/releases/download/v7.6.0/HealthHub-v7.6.0-pc-portable.zip',
        version: '7.6.0',
        fileName: 'HealthHub-v7.6.0-pc-portable.zip',
      });
    } finally {
      delete (window as { HealthHubDesktop?: unknown }).HealthHubDesktop;
    }
  });
});
