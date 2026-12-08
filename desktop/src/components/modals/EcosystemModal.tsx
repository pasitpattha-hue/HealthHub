import { Share2, X } from 'lucide-react';

interface EcosystemModalProps {
  isOpen: boolean;
  onClose: () => void;
}

export function EcosystemModal({ isOpen, onClose }: EcosystemModalProps) {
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
      <div className="crystal-card rounded-3xl max-w-xl w-full p-6 space-y-4 max-h-[88vh] overflow-y-auto">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2.5">
            <span className="w-9 h-9 rounded-xl bg-sky-400/15 border border-sky-400/30 flex items-center justify-center text-sky-300">
              <Share2 className="w-4 h-4" />
            </span>
            <div>
              <h3 className="text-base font-bold text-white">Health Ecosystem Hub</h3>
              <p className="text-[11px] text-slate-400">Samsung Health, MyFitnessPal &amp; Huawei Health</p>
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

        <div className="crystal-well rounded-2xl p-4 border border-emerald-400/25 text-xs text-slate-300 leading-relaxed">
          <strong className="text-emerald-300 block mb-1">ศูนย์กลางซิงค์อัตโนมัติผ่าน Android Health Connect</strong>
          ข้อมูลมื้ออาหารที่บันทึกผ่าน Desktop หรือกล้อง AI บน Android จะลง <strong>Google Sheets</strong> และซิงค์เข้า{' '}
          <strong>Health Connect</strong> ให้แอปสุขภาพอื่นใช้งานร่วมกันได้ทันที
        </div>

        <div className="crystal-well rounded-2xl p-4 space-y-1.5 border border-sky-400/20 text-xs">
          <div className="font-bold text-white">Samsung Health &bull; Native Health Connect</div>
          <div className="text-slate-400">Samsung Health &gt; Settings &gt; Health Connect &gt; เปิดสิทธิ์ Nutrition และ Weight</div>
        </div>

        <div className="crystal-well rounded-2xl p-4 space-y-1.5 border border-amber-400/20 text-xs">
          <div className="font-bold text-white">MyFitnessPal &bull; Diary Bridge</div>
          <div className="text-slate-400">MyFitnessPal &gt; More &gt; Apps &amp; Devices &gt; Health Connect &gt; Connect</div>
        </div>

        <div className="crystal-well rounded-2xl p-4 space-y-1.5 border border-rose-400/20 text-xs">
          <div className="font-bold text-white">Huawei Health &bull; Health Sync Bridge</div>
          <div className="text-slate-400">เชื่อมต่อ Huawei Watch GT 6 Pro / Scale 3 BLE ผ่านแอป Health Sync &rarr; Health Connect</div>
        </div>

        <button
          type="button"
          onClick={onClose}
          className="w-full py-2.5 px-3 rounded-xl crystal-btn-ghost text-xs font-semibold cursor-pointer"
        >
          ปิดหน้าต่าง
        </button>
      </div>
    </div>
  );
}
