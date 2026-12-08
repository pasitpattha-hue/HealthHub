import { useEffect, useState } from 'react';
import { PlusCircle, X } from 'lucide-react';
import type { MealEntry } from '../../types/health';
import { toDisplayDate } from '../../utils/format';

interface AddMealModalProps {
  isOpen: boolean;
  defaultDate: string;
  onClose: () => void;
  onSubmit: (meal: MealEntry) => void;
}

export function AddMealModal({ isOpen, defaultDate, onClose, onSubmit }: AddMealModalProps) {
  const [date, setDate] = useState('');
  const [mealType, setMealType] = useState('มื้อกลางวัน');
  const [menu, setMenu] = useState('');
  const [calories, setCalories] = useState('');
  const [protein, setProtein] = useState('');
  const [carbs, setCarbs] = useState('');
  const [fat, setFat] = useState('');
  const [sodium, setSodium] = useState('');
  const [note, setNote] = useState('');

  useEffect(() => {
    if (isOpen) {
      setDate(defaultDate || toDisplayDate(new Date().toISOString().split('T')[0]));
      setMealType('มื้อกลางวัน');
      setMenu('');
      setCalories('');
      setProtein('');
      setCarbs('');
      setFat('');
      setSodium('');
      setNote('');
    }
  }, [isOpen, defaultDate]);

  if (!isOpen) return null;

  const handleSave = () => {
    onSubmit({
      date: date.trim(),
      mealType,
      menu: menu.trim(),
      calories: parseInt(calories, 10) || 0,
      protein: parseFloat(protein) || 0,
      carbs: parseFloat(carbs) || 0,
      fat: parseFloat(fat) || 0,
      sugar: 0,
      fiber: 0,
      sodium: parseInt(sodium, 10) || 0,
      micros: {},
      note: note.trim(),
    });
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
      <div className="crystal-card crystal-card-emerald rounded-3xl max-w-md w-full p-6 space-y-4 max-h-[90vh] overflow-y-auto">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2.5">
            <span className="w-9 h-9 rounded-xl bg-emerald-400/15 border border-emerald-400/30 flex items-center justify-center text-emerald-300">
              <PlusCircle className="w-4 h-4" />
            </span>
            <h3 className="text-base font-bold text-white">บันทึกมื้ออาหารใหม่</h3>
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

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 text-xs">
          <div className="space-y-1">
            <label htmlFor="newMealDate" className="text-slate-300 font-medium">
              วันที่ (dd/MM/yyyy)
            </label>
            <input
              id="newMealDate"
              type="text"
              value={date}
              onChange={(e) => setDate(e.target.value)}
              className="crystal-input w-full rounded-xl px-3 py-2 font-mono"
            />
          </div>
          <div className="space-y-1">
            <label htmlFor="newMealType" className="text-slate-300 font-medium">
              มื้ออาหาร
            </label>
            <select
              id="newMealType"
              value={mealType}
              onChange={(e) => setMealType(e.target.value)}
              className="crystal-input w-full rounded-xl px-3 py-2"
            >
              <option value="มื้อเช้า">มื้อเช้า (Breakfast)</option>
              <option value="มื้อกลางวัน">มื้อกลางวัน (Lunch)</option>
              <option value="มื้อเย็น">มื้อเย็น (Dinner)</option>
              <option value="อาหารว่าง">อาหารว่าง (Snack)</option>
              <option value="ก่อนออกกำลังกาย">Pre-Workout</option>
              <option value="หลังออกกำลังกาย">Post-Workout</option>
            </select>
          </div>
        </div>

        <div className="space-y-1 text-xs">
          <label htmlFor="newMealMenu" className="text-slate-300 font-medium">
            เมนูอาหาร
          </label>
          <input
            id="newMealMenu"
            type="text"
            value={menu}
            onChange={(e) => setMenu(e.target.value)}
            placeholder="เช่น อกไก่ย่าง ข้าวกล้อง บรอกโคลี"
            className="crystal-input w-full rounded-xl px-3 py-2"
          />
        </div>

        <div className="grid grid-cols-2 sm:grid-cols-4 gap-2.5 text-xs">
          <div className="space-y-1">
            <label htmlFor="newMealCal" className="text-slate-300 font-medium">
              แคลอรี่
            </label>
            <input
              id="newMealCal"
              type="number"
              value={calories}
              onChange={(e) => setCalories(e.target.value)}
              placeholder="550"
              className="crystal-input w-full rounded-xl px-2.5 py-2 font-mono"
            />
          </div>
          <div className="space-y-1">
            <label htmlFor="newMealPro" className="text-slate-300 font-medium">
              โปรตีน (g)
            </label>
            <input
              id="newMealPro"
              type="number"
              value={protein}
              onChange={(e) => setProtein(e.target.value)}
              placeholder="45"
              className="crystal-input w-full rounded-xl px-2.5 py-2 font-mono text-emerald-300"
            />
          </div>
          <div className="space-y-1">
            <label htmlFor="newMealCarb" className="text-slate-300 font-medium">
              คาร์บ (g)
            </label>
            <input
              id="newMealCarb"
              type="number"
              value={carbs}
              onChange={(e) => setCarbs(e.target.value)}
              placeholder="50"
              className="crystal-input w-full rounded-xl px-2.5 py-2 font-mono text-amber-300"
            />
          </div>
          <div className="space-y-1">
            <label htmlFor="newMealFat" className="text-slate-300 font-medium">
              ไขมัน (g)
            </label>
            <input
              id="newMealFat"
              type="number"
              value={fat}
              onChange={(e) => setFat(e.target.value)}
              placeholder="12"
              className="crystal-input w-full rounded-xl px-2.5 py-2 font-mono text-violet-300"
            />
          </div>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 text-xs">
          <div className="space-y-1">
            <label htmlFor="newMealSodium" className="text-slate-300 font-medium">
              โซเดียม (mg)
            </label>
            <input
              id="newMealSodium"
              type="number"
              value={sodium}
              onChange={(e) => setSodium(e.target.value)}
              placeholder="650"
              className="crystal-input w-full rounded-xl px-3 py-2 font-mono"
            />
          </div>
          <div className="space-y-1">
            <label htmlFor="newMealNote" className="text-slate-300 font-medium">
              หมายเหตุ
            </label>
            <input
              id="newMealNote"
              type="text"
              value={note}
              onChange={(e) => setNote(e.target.value)}
              placeholder="เช่น ดื่มน้ำตามมากๆ"
              className="crystal-input w-full rounded-xl px-3 py-2"
            />
          </div>
        </div>

        <div className="flex gap-2.5 pt-2">
          <button
            type="button"
            onClick={onClose}
            className="flex-1 py-2.5 px-3 rounded-xl crystal-btn-ghost text-xs font-semibold cursor-pointer"
          >
            ยกเลิก
          </button>
          <button
            type="button"
            onClick={handleSave}
            className="flex-1 py-2.5 px-3 rounded-xl crystal-btn-primary text-xs font-bold cursor-pointer"
          >
            บันทึกเข้า Google Sheets
          </button>
        </div>
      </div>
    </div>
  );
}
