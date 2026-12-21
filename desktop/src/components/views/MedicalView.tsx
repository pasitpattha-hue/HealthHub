import { useEffect, useMemo, useState } from 'react';
import {
  Activity,
  AlertCircle,
  CalendarClock,
  FlaskConical,
  HeartPulse,
  PhoneCall,
  Pill,
  Plus,
  Receipt,
  ShieldAlert,
  Stethoscope,
  Syringe,
  Trash2,
} from 'lucide-react';
import type {
  AllTelemetryState,
  IceProfile,
  InsuranceClaimStatus,
  LabResultEntry,
  LabResultStatus,
  MedicalSubTab,
  MedicalVisitEntry,
  MedicationEntry,
  VaccineEntry,
} from '../../types/health';
import { DEFAULT_ICE_PROFILE } from '../../utils/constants';
import { buildHubOutbox, buildUpcomingObligations, computeNetOutOfPocket, roundMoney } from '../../utils/hubOutbox';

interface MedicalViewProps {
  telemetry: AllTelemetryState;
  activeYear: number;
  initialSubTab?: MedicalSubTab;
  subTabNonce?: number;
  onAddVisit: (visit: MedicalVisitEntry) => void;
  onDeleteVisit: (visitId: string) => void;
  onAddMedication: (med: MedicationEntry) => void;
  onDeleteMedication: (medId: string) => void;
  onAddVaccine: (vaccine: VaccineEntry) => void;
  onDeleteVaccine: (vaccineId: string) => void;
  onAddLabResult: (lab: LabResultEntry) => void;
  onDeleteLabResult: (labId: string) => void;
  onSaveIceProfile: (profile: IceProfile) => void;
}

const SUB_TABS: Array<{ id: MedicalSubTab; label: string; icon: typeof Stethoscope }> = [
  { id: 'visits', label: 'พบแพทย์ & เคลมประกัน', icon: Stethoscope },
  { id: 'medications', label: 'ยา & อาหารเสริม', icon: Pill },
  { id: 'vaccines', label: 'วัคซีน & นัดกระตุ้น', icon: Syringe },
  { id: 'labs', label: 'ผลตรวจเลือด (Labs)', icon: FlaskConical },
  { id: 'ice', label: 'บัตรฉุกเฉิน 2-Sec ICE', icon: ShieldAlert },
];

const CLAIM_BADGE: Record<InsuranceClaimStatus, string> = {
  none: 'bg-slate-500/20 text-slate-300 border-slate-500/30',
  pending: 'bg-amber-400/15 text-amber-300 border-amber-400/35',
  approved: 'bg-emerald-400/15 text-emerald-300 border-emerald-400/35',
  rejected: 'bg-rose-400/15 text-rose-300 border-rose-400/35',
};

const LAB_BADGE: Record<LabResultStatus, string> = {
  normal: 'bg-emerald-400/15 text-emerald-300 border-emerald-400/35',
  borderline: 'bg-amber-400/15 text-amber-300 border-amber-400/35',
  abnormal: 'bg-rose-400/15 text-rose-300 border-rose-400/35',
};

function fmtMoney(n: number): string {
  return roundMoney(n).toLocaleString('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
}

export function MedicalView({
  telemetry,
  activeYear,
  initialSubTab = 'visits',
  subTabNonce = 0,
  onAddVisit,
  onDeleteVisit,
  onAddMedication,
  onDeleteMedication,
  onAddVaccine,
  onDeleteVaccine,
  onAddLabResult,
  onDeleteLabResult,
  onSaveIceProfile,
}: MedicalViewProps) {
  const [subTab, setSubTab] = useState<MedicalSubTab>(initialSubTab);

  useEffect(() => {
    setSubTab(initialSubTab);
  }, [initialSubTab, subTabNonce]);

  const visits = telemetry.medicalVisits || [];
  const medications = telemetry.medications || [];
  const vaccines = telemetry.vaccines || [];
  const labResults = telemetry.labResults || [];
  const ice = telemetry.iceProfile || DEFAULT_ICE_PROFILE;

  const hubOutbox = useMemo(
    () => buildHubOutbox({ medicalVisits: visits, medications, vaccines, activeYear }),
    [visits, medications, vaccines, activeYear]
  );
  const obligations = useMemo(
    () => buildUpcomingObligations({ vaccines, medicalVisits: visits }),
    [vaccines, visits]
  );

  const totalSpent = useMemo(
    () =>
      roundMoney(
        visits.reduce((s, v) => s + (v.totalCost || 0), 0) +
          medications.reduce((s, m) => s + (m.cost || 0), 0) +
          vaccines.reduce((s, x) => s + (x.cost || 0), 0)
      ),
    [visits, medications, vaccines]
  );
  const totalClaimed = useMemo(
    () =>
      roundMoney(
        visits
          .filter((v) => v.insuranceClaimStatus === 'approved')
          .reduce((s, v) => s + (v.claimAmount || 0), 0)
      ),
    [visits]
  );
  const totalNet = roundMoney(Math.max(0, totalSpent - totalClaimed));

  // Form states
  const [visitDate, setVisitDate] = useState(`${activeYear}-12-05`);
  const [visitHospital, setVisitHospital] = useState('');
  const [visitDoctor, setVisitDoctor] = useState('');
  const [visitSymptoms, setVisitSymptoms] = useState('');
  const [visitDiagnosis, setVisitDiagnosis] = useState('');
  const [visitCost, setVisitCost] = useState('');
  const [visitClaimStatus, setVisitClaimStatus] = useState<InsuranceClaimStatus>('none');
  const [visitClaimAmt, setVisitClaimAmt] = useState('');
  const [visitFollowUp, setVisitFollowUp] = useState('');

  const [medName, setMedName] = useState('');
  const [medDosage, setMedDosage] = useState('');
  const [medSchedule, setMedSchedule] = useState('');
  const [medStart, setMedStart] = useState(`${activeYear}-12-05`);
  const [medCost, setMedCost] = useState('');
  const [medOngoing, setMedOngoing] = useState(true);

  const [vaxName, setVaxName] = useState('');
  const [vaxDose, setVaxDose] = useState('1');
  const [vaxDate, setVaxDate] = useState(`${activeYear}-12-05`);
  const [vaxHospital, setVaxHospital] = useState('');
  const [vaxBooster, setVaxBooster] = useState('');
  const [vaxLot, setVaxLot] = useState('');
  const [vaxCost, setVaxCost] = useState('');

  const [labDate, setLabDate] = useState(`${activeYear}-12-05`);
  const [labFacility, setLabFacility] = useState('');
  const [labMetric, setLabMetric] = useState('HbA1c');
  const [labValue, setLabValue] = useState('');
  const [labUnit, setLabUnit] = useState('%');
  const [labMin, setLabMin] = useState('4.0');
  const [labMax, setLabMax] = useState('5.6');

  const [iceDraft, setIceDraft] = useState<IceProfile>(ice);

  return (
    <div className="space-y-5">
      {/* Top Clinical Summary & 2-Sec ICE Strip */}
      <div className="grid grid-cols-1 lg:grid-cols-4 gap-3">
        <div className="crystal-card rounded-2xl p-4 space-y-1">
          <div className="text-[11px] text-slate-400 flex items-center gap-1.5">
            <Receipt className="w-3.5 h-3.5 text-rose-300" />
            <span>ค่ารักษา &amp; ยา/วัคซีนรวม ({activeYear})</span>
          </div>
          <div className="text-xl font-bold text-white font-mono">฿{fmtMoney(totalSpent)}</div>
          <div className="text-[11px] text-slate-400">
            เคลมได้ <span className="text-emerald-300 font-mono">฿{fmtMoney(totalClaimed)}</span> &bull; จ่ายสุทธิ{' '}
            <span className="text-amber-300 font-mono">฿{fmtMoney(totalNet)}</span>
          </div>
        </div>

        <div className="crystal-card rounded-2xl p-4 space-y-1">
          <div className="text-[11px] text-slate-400 flex items-center gap-1.5">
            <Activity className="w-3.5 h-3.5 text-sky-300" />
            <span>Money Expense HUB_OUTBOX</span>
          </div>
          <div className="text-xl font-bold text-sky-300 font-mono">{hubOutbox.length} events</div>
          <div className="text-[11px] text-slate-400">taxCategory: health_insurance • pending_review</div>
        </div>

        <div className="crystal-card rounded-2xl p-4 space-y-1">
          <div className="text-[11px] text-slate-400 flex items-center gap-1.5">
            <CalendarClock className="w-3.5 h-3.5 text-amber-300" />
            <span>นัด/วัคซีนถัดไป (UPCOMING)</span>
          </div>
          <div className="text-xl font-bold text-amber-300 font-mono">{obligations.length} รายการ</div>
          <div className="text-[11px] text-slate-400 truncate">
            {obligations[0] ? `${obligations[0].dueDate} • ${obligations[0].title}` : 'ยังไม่มีนัดหมายเร็วๆ นี้'}
          </div>
        </div>

        <button
          type="button"
          onClick={() => setSubTab('ice')}
          className="crystal-card rounded-2xl p-4 text-left border border-rose-400/40 bg-rose-500/10 hover:bg-rose-500/15 transition cursor-pointer space-y-1"
        >
          <div className="text-[11px] text-rose-300 font-bold flex items-center gap-1.5">
            <HeartPulse className="w-3.5 h-3.5" />
            <span>2-SEC OFFLINE ICE CARD</span>
          </div>
          <div className="text-lg font-bold text-white">
            กรุ๊ปเลือด {ice.bloodType} &bull; {ice.emergencyContactPhone}
          </div>
          <div className="text-[11px] text-rose-200/80 truncate">แพ้ยา: {ice.drugAllergies}</div>
        </button>
      </div>

      {/* Sub-Tabs Navigation */}
      <div className="crystal-well rounded-2xl p-1.5 flex items-center gap-1.5 overflow-x-auto">
        {SUB_TABS.map((t) => {
          const Icon = t.icon;
          const active = subTab === t.id;
          return (
            <button
              key={t.id}
              type="button"
              onClick={() => setSubTab(t.id)}
              className={
                active
                  ? 'px-3.5 py-2 rounded-xl text-xs font-bold flex items-center gap-2 shrink-0 cursor-pointer bg-rose-400/20 text-rose-200 border border-rose-400/40'
                  : 'px-3.5 py-2 rounded-xl text-xs font-semibold flex items-center gap-2 shrink-0 cursor-pointer text-slate-400 hover:text-white border border-transparent'
              }
            >
              <Icon className="w-3.5 h-3.5" />
              <span>{t.label}</span>
            </button>
          );
        })}
      </div>

      {/* Sub-Tab 1: MEDICAL_VISITS */}
      {subTab === 'visits' && (
        <div className="grid grid-cols-1 lg:grid-cols-3 gap-4">
          <div className="crystal-card rounded-2xl p-5 space-y-3">
            <h3 className="text-sm font-bold text-white flex items-center gap-2">
              <Plus className="w-4 h-4 text-rose-300" />
              <span>บันทึกพบแพทย์ / เคลมประกัน</span>
            </h3>
            <div className="space-y-2 text-xs">
              <input type="date" value={visitDate} onChange={(e) => setVisitDate(e.target.value)} className="crystal-input w-full rounded-xl px-3 py-2" />
              <input type="text" placeholder="โรงพยาบาล / คลินิก" value={visitHospital} onChange={(e) => setVisitHospital(e.target.value)} className="crystal-input w-full rounded-xl px-3 py-2" />
              <input type="text" placeholder="แพทย์ผู้ตรวจ" value={visitDoctor} onChange={(e) => setVisitDoctor(e.target.value)} className="crystal-input w-full rounded-xl px-3 py-2" />
              <input type="text" placeholder="อาการ" value={visitSymptoms} onChange={(e) => setVisitSymptoms(e.target.value)} className="crystal-input w-full rounded-xl px-3 py-2" />
              <input type="text" placeholder="การวินิจฉัย (Diagnosis)" value={visitDiagnosis} onChange={(e) => setVisitDiagnosis(e.target.value)} className="crystal-input w-full rounded-xl px-3 py-2" />
              <div className="grid grid-cols-2 gap-2">
                <input
                  type="number"
                  inputMode="decimal"
                  step="0.01"
                  placeholder="ค่าใช้จ่ายรวม (บาท)"
                  value={visitCost}
                  onChange={(e) => setVisitCost(e.target.value)}
                  className="crystal-input w-full rounded-xl px-3 py-2 font-mono"
                />
                <select
                  value={visitClaimStatus}
                  onChange={(e) => setVisitClaimStatus(e.target.value as InsuranceClaimStatus)}
                  className="crystal-input w-full rounded-xl px-3 py-2 bg-obsidian-card text-white"
                >
                  <option value="none">ไม่เคลม (none)</option>
                  <option value="pending">รอเคลม (pending)</option>
                  <option value="approved">อนุมัติ (approved)</option>
                  <option value="rejected">ไม่อนุมัติ (rejected)</option>
                </select>
              </div>
              <div className="grid grid-cols-2 gap-2">
                <input
                  type="number"
                  inputMode="decimal"
                  step="0.01"
                  placeholder="ยอดเคลม (บาท)"
                  value={visitClaimAmt}
                  onChange={(e) => setVisitClaimAmt(e.target.value)}
                  className="crystal-input w-full rounded-xl px-3 py-2 font-mono"
                />
                <input type="date" title="วันนัดติดตาม" value={visitFollowUp} onChange={(e) => setVisitFollowUp(e.target.value)} className="crystal-input w-full rounded-xl px-3 py-2" />
              </div>
              <button
                type="button"
                onClick={() => {
                  if (!visitHospital.trim()) return;
                  const visitId = `MV-${Date.now()}`;
                  const totalCost = roundMoney(parseFloat(visitCost) || 0);
                  const claimAmount = roundMoney(parseFloat(visitClaimAmt) || 0);
                  onAddVisit({
                    visitId,
                    date: visitDate,
                    hospital: visitHospital.trim(),
                    doctor: visitDoctor.trim(),
                    symptoms: visitSymptoms.trim(),
                    diagnosis: visitDiagnosis.trim(),
                    totalCost,
                    insuranceClaimStatus: visitClaimStatus,
                    claimAmount,
                    netOutOfPocket: computeNetOutOfPocket(totalCost, visitClaimStatus, claimAmount),
                    claimReceivedDate: visitClaimStatus === 'approved' ? visitDate : '',
                    externalRefId: `hh_visit_${visitId}`,
                    claimRefId: `hh_claim_${visitId}`,
                    attachmentDriveUrl: '',
                    followUpDate: visitFollowUp,
                    notes: '',
                  });
                  setVisitHospital('');
                  setVisitDoctor('');
                  setVisitSymptoms('');
                  setVisitDiagnosis('');
                  setVisitCost('');
                  setVisitClaimAmt('');
                  setVisitFollowUp('');
                }}
                className="crystal-btn-primary w-full py-2.5 rounded-xl font-bold cursor-pointer"
              >
                บันทึกประวัติพบแพทย์
              </button>
            </div>
          </div>

          <div className="lg:col-span-2 crystal-card rounded-2xl p-5 space-y-3">
            <h3 className="text-sm font-bold text-white">ประวัติการรักษาและเคลมประกัน ({visits.length})</h3>
            {visits.length === 0 ? (
              <p className="text-xs text-slate-400">ยังไม่มีประวัติพบแพทย์</p>
            ) : (
              <div className="space-y-2.5">
                {visits.map((v) => (
                  <div key={v.visitId} className="crystal-well rounded-xl p-3.5 flex items-start justify-between gap-3">
                    <div className="space-y-1 min-w-0">
                      <div className="flex items-center gap-2 flex-wrap">
                        <span className="text-xs font-mono text-sky-300">{v.date}</span>
                        <span className="text-xs font-bold text-white">{v.hospital}</span>
                        <span className={`text-[10px] px-2 py-0.5 rounded-full border font-semibold ${CLAIM_BADGE[v.insuranceClaimStatus]}`}>
                          {v.insuranceClaimStatus}
                        </span>
                      </div>
                      <p className="text-xs text-slate-300">
                        {v.diagnosis || v.symptoms || 'ตรวจรักษาทั่วไป'} {v.doctor ? `• ${v.doctor}` : ''}
                      </p>
                      <p className="text-[11px] font-mono text-slate-400">
                        ค่าใช้จ่าย: ฿{fmtMoney(v.totalCost)} &bull; เคลม: ฿{fmtMoney(v.claimAmount)} &bull; จ่ายสุทธิ: ฿{fmtMoney(v.netOutOfPocket)}
                      </p>
                    </div>
                    <button
                      type="button"
                      onClick={() => onDeleteVisit(v.visitId)}
                      aria-label="ลบประวัติพบแพทย์"
                      className="text-slate-500 hover:text-rose-400 p-1.5 cursor-pointer"
                    >
                      <Trash2 className="w-4 h-4" />
                    </button>
                  </div>
                ))}
              </div>
            )}
          </div>
        </div>
      )}

      {/* Sub-Tab 2: MEDICATIONS */}
      {subTab === 'medications' && (
        <div className="grid grid-cols-1 lg:grid-cols-3 gap-4">
          <div className="crystal-card rounded-2xl p-5 space-y-3">
            <h3 className="text-sm font-bold text-white">เพิ่มยา / อาหารเสริมต่อเนื่อง</h3>
            <div className="space-y-2 text-xs">
              <input type="text" placeholder="ชื่อยา / อาหารเสริม" value={medName} onChange={(e) => setMedName(e.target.value)} className="crystal-input w-full rounded-xl px-3 py-2" />
              <input type="text" placeholder="ขนาด (เช่น 1 เม็ด / 2000 IU)" value={medDosage} onChange={(e) => setMedDosage(e.target.value)} className="crystal-input w-full rounded-xl px-3 py-2" />
              <input type="text" placeholder="ตารางกิน (เช่น หลังอาหารเช้า)" value={medSchedule} onChange={(e) => setMedSchedule(e.target.value)} className="crystal-input w-full rounded-xl px-3 py-2" />
              <div className="grid grid-cols-2 gap-2">
                <input type="date" value={medStart} onChange={(e) => setMedStart(e.target.value)} className="crystal-input w-full rounded-xl px-3 py-2" />
                <input type="number" inputMode="decimal" step="0.01" placeholder="ค่ายา (บาท)" value={medCost} onChange={(e) => setMedCost(e.target.value)} className="crystal-input w-full rounded-xl px-3 py-2 font-mono" />
              </div>
              <label className="flex items-center gap-2 text-slate-300 cursor-pointer">
                <input type="checkbox" checked={medOngoing} onChange={(e) => setMedOngoing(e.target.checked)} />
                <span>ใช้ต่อเนื่อง (isOngoing — ยกยอดไปปีถัดไปอัตโนมัติ)</span>
              </label>
              <button
                type="button"
                onClick={() => {
                  if (!medName.trim()) return;
                  onAddMedication({
                    medId: `MED-${Date.now()}`,
                    name: medName.trim(),
                    dosage: medDosage.trim(),
                    schedule: medSchedule.trim(),
                    startDate: medStart,
                    endDate: '',
                    isOngoing: medOngoing,
                    linkedVisitId: '',
                    cost: roundMoney(parseFloat(medCost) || 0),
                    notes: '',
                  });
                  setMedName('');
                  setMedDosage('');
                  setMedSchedule('');
                  setMedCost('');
                }}
                className="crystal-btn-primary w-full py-2.5 rounded-xl font-bold cursor-pointer"
              >
                บันทึกรายการยา
              </button>
            </div>
          </div>

          <div className="lg:col-span-2 crystal-card rounded-2xl p-5 space-y-3">
            <h3 className="text-sm font-bold text-white">รายการยา &amp; อาหารเสริม ({medications.length})</h3>
            <div className="space-y-2.5">
              {medications.map((m) => (
                <div key={m.medId} className="crystal-well rounded-xl p-3.5 flex items-center justify-between gap-3">
                  <div className="min-w-0 flex-1">
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="text-xs font-bold text-white break-words">{m.name}</span>
                      <span className="text-[10px] px-2 py-0.5 rounded-full bg-sky-400/15 text-sky-300 border border-sky-400/30 shrink-0">
                        {m.isOngoing ? 'Ongoing' : 'Completed'}
                      </span>
                    </div>
                    <p className="text-xs text-slate-400 break-words">
                      {m.dosage} &bull; {m.schedule} &bull; เริ่ม {m.startDate} &bull; ฿{fmtMoney(m.cost)}
                    </p>
                  </div>
                  <button type="button" onClick={() => onDeleteMedication(m.medId)} aria-label="ลบยา" className="text-slate-500 hover:text-rose-400 p-1.5 cursor-pointer shrink-0">
                    <Trash2 className="w-4 h-4" />
                  </button>
                </div>
              ))}
            </div>
          </div>
        </div>
      )}

      {/* Sub-Tab 3: VACCINES */}
      {subTab === 'vaccines' && (
        <div className="grid grid-cols-1 lg:grid-cols-3 gap-4">
          <div className="crystal-card rounded-2xl p-5 space-y-3">
            <h3 className="text-sm font-bold text-white">บันทึกประวัติวัคซีน &amp; นัดกระตุ้น</h3>
            <div className="space-y-2 text-xs">
              <input type="text" placeholder="ชื่อวัคซีน (เช่น Influenza)" value={vaxName} onChange={(e) => setVaxName(e.target.value)} className="crystal-input w-full rounded-xl px-3 py-2" />
              <div className="grid grid-cols-2 gap-2">
                <input type="number" min="1" placeholder="เข็มที่" value={vaxDose} onChange={(e) => setVaxDose(e.target.value)} className="crystal-input w-full rounded-xl px-3 py-2" />
                <input type="number" inputMode="decimal" step="0.01" placeholder="ค่าวัคซีน (บาท)" value={vaxCost} onChange={(e) => setVaxCost(e.target.value)} className="crystal-input w-full rounded-xl px-3 py-2 font-mono" />
              </div>
              <input type="date" title="วันที่ฉีด" value={vaxDate} onChange={(e) => setVaxDate(e.target.value)} className="crystal-input w-full rounded-xl px-3 py-2" />
              <input type="date" title="วันนัดเข็มกระตุ้น (Next Booster)" value={vaxBooster} onChange={(e) => setVaxBooster(e.target.value)} className="crystal-input w-full rounded-xl px-3 py-2" />
              <input type="text" placeholder="โรงพยาบาล" value={vaxHospital} onChange={(e) => setVaxHospital(e.target.value)} className="crystal-input w-full rounded-xl px-3 py-2" />
              <input type="text" placeholder="Lot Number" value={vaxLot} onChange={(e) => setVaxLot(e.target.value)} className="crystal-input w-full rounded-xl px-3 py-2 font-mono" />
              <button
                type="button"
                onClick={() => {
                  if (!vaxName.trim()) return;
                  const vaccineId = `VAX-${Date.now()}`;
                  onAddVaccine({
                    vaccineId,
                    name: vaxName.trim(),
                    doseNumber: Math.max(1, parseInt(vaxDose, 10) || 1),
                    dateAdministered: vaxDate,
                    hospital: vaxHospital.trim(),
                    nextBoosterDate: vaxBooster,
                    lotNumber: vaxLot.trim(),
                    cost: roundMoney(parseFloat(vaxCost) || 0),
                    externalRefId: `hh_vax_${vaccineId}`,
                  });
                  setVaxName('');
                  setVaxHospital('');
                  setVaxBooster('');
                  setVaxLot('');
                  setVaxCost('');
                }}
                className="crystal-btn-primary w-full py-2.5 rounded-xl font-bold cursor-pointer"
              >
                บันทึกวัคซีน
              </button>
            </div>
          </div>

          <div className="lg:col-span-2 crystal-card rounded-2xl p-5 space-y-3">
            <h3 className="text-sm font-bold text-white">ประวัติวัคซีน ({vaccines.length})</h3>
            <div className="space-y-2.5">
              {vaccines.map((vx) => (
                <div key={vx.vaccineId} className="crystal-well rounded-xl p-3.5 flex items-center justify-between gap-3">
                  <div className="min-w-0 flex-1">
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="text-xs font-bold text-white break-words">
                        {vx.name} (เข็มที่ {vx.doseNumber})
                      </span>
                      {vx.nextBoosterDate && (
                        <span className="text-[10px] px-2 py-0.5 rounded-full bg-amber-400/15 text-amber-300 border border-amber-400/35 shrink-0">
                          กระตุ้น {vx.nextBoosterDate}
                        </span>
                      )}
                    </div>
                    <p className="text-xs text-slate-400 font-mono break-words">
                      ฉีด {vx.dateAdministered} &bull; {vx.hospital || '-'} &bull; Lot {vx.lotNumber || '-'} &bull; ฿{fmtMoney(vx.cost)}
                    </p>
                  </div>
                  <button type="button" onClick={() => onDeleteVaccine(vx.vaccineId)} aria-label="ลบวัคซีน" className="text-slate-500 hover:text-rose-400 p-1.5 cursor-pointer shrink-0">
                    <Trash2 className="w-4 h-4" />
                  </button>
                </div>
              ))}
            </div>
          </div>
        </div>
      )}

      {/* Sub-Tab 4: LAB_RESULTS */}
      {subTab === 'labs' && (
        <div className="grid grid-cols-1 lg:grid-cols-3 gap-4">
          <div className="crystal-card rounded-2xl p-5 space-y-3">
            <h3 className="text-sm font-bold text-white">บันทึกผลตรวจเลือด (Lab Baselines)</h3>
            <div className="space-y-2 text-xs">
              <input type="date" value={labDate} onChange={(e) => setLabDate(e.target.value)} className="crystal-input w-full rounded-xl px-3 py-2" />
              <input type="text" placeholder="สถานพยาบาล / Lab" value={labFacility} onChange={(e) => setLabFacility(e.target.value)} className="crystal-input w-full rounded-xl px-3 py-2" />
              <select value={labMetric} onChange={(e) => setLabMetric(e.target.value)} className="crystal-input w-full rounded-xl px-3 py-2 bg-obsidian-card text-white">
                <option value="HbA1c">HbA1c (%)</option>
                <option value="FBS">FBS (mg/dL)</option>
                <option value="LDL">LDL (mg/dL)</option>
                <option value="HDL">HDL (mg/dL)</option>
                <option value="Triglycerides">Triglycerides (mg/dL)</option>
                <option value="ALT">ALT (U/L)</option>
                <option value="Creatinine">Creatinine (mg/dL)</option>
              </select>
              <div className="grid grid-cols-2 gap-2">
                <input type="number" inputMode="decimal" step="0.01" placeholder="ค่าที่ตรวจได้" value={labValue} onChange={(e) => setLabValue(e.target.value)} className="crystal-input w-full rounded-xl px-3 py-2 font-mono" />
                <input type="text" placeholder="หน่วย" value={labUnit} onChange={(e) => setLabUnit(e.target.value)} className="crystal-input w-full rounded-xl px-3 py-2" />
              </div>
              <div className="grid grid-cols-2 gap-2">
                <input type="number" inputMode="decimal" step="0.01" placeholder="Ref Min" value={labMin} onChange={(e) => setLabMin(e.target.value)} className="crystal-input w-full rounded-xl px-3 py-2 font-mono" />
                <input type="number" inputMode="decimal" step="0.01" placeholder="Ref Max" value={labMax} onChange={(e) => setLabMax(e.target.value)} className="crystal-input w-full rounded-xl px-3 py-2 font-mono" />
              </div>
              <button
                type="button"
                onClick={() => {
                  const val = parseFloat(labValue);
                  if (!Number.isFinite(val)) return;
                  const min = parseFloat(labMin) || 0;
                  const max = parseFloat(labMax) || 0;
                  const status: LabResultStatus = max > min && (val < min || val > max) ? 'abnormal' : 'normal';
                  onAddLabResult({
                    labId: `LAB-${Date.now()}`,
                    date: labDate,
                    facility: labFacility.trim() || 'Lab',
                    metricName: labMetric,
                    value: val,
                    unit: labUnit.trim(),
                    refMin: min,
                    refMax: max,
                    status,
                  });
                  setLabValue('');
                }}
                className="crystal-btn-primary w-full py-2.5 rounded-xl font-bold cursor-pointer"
              >
                บันทึกผลแล็บ
              </button>
            </div>
          </div>

          <div className="lg:col-span-2 crystal-card rounded-2xl p-5 space-y-3">
            <h3 className="text-sm font-bold text-white">ผลตรวจแล็บล่าสุด ({labResults.length})</h3>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
              {labResults.map((l) => {
                const isImaging = l.value === 0 && /^imaging/i.test(l.unit);
                const refText =
                  l.refMin > 0 && l.refMax > 0
                    ? `Ref ${l.refMin}–${l.refMax}`
                    : l.refMax > 0
                      ? `Ref < ${l.refMax}`
                      : l.refMin > 0
                        ? `Ref > ${l.refMin}`
                        : '';
                return (
                  <div key={l.labId} className="crystal-well rounded-xl p-3.5 flex items-center justify-between gap-2">
                    <div className="min-w-0">
                      <div className="flex items-center gap-2 flex-wrap">
                        <span className="text-xs font-bold text-white">{l.metricName}</span>
                        <span className={`text-[10px] px-2 py-0.5 rounded-full border font-semibold ${LAB_BADGE[l.status]}`}>
                          {l.status}
                        </span>
                      </div>
                      <div className={`font-bold text-sky-300 ${isImaging ? 'text-xs mt-0.5' : 'text-base font-mono'}`}>
                        {isImaging ? l.unit : `${l.value} ${l.unit}`}
                      </div>
                      <div className="text-[11px] text-slate-400 font-mono truncate">
                        {[refText, l.facility, l.date].filter(Boolean).join(' • ')}
                      </div>
                    </div>
                    <button type="button" onClick={() => onDeleteLabResult(l.labId)} aria-label="ลบผลแล็บ" className="text-slate-500 hover:text-rose-400 p-1.5 cursor-pointer shrink-0">
                      <Trash2 className="w-4 h-4" />
                    </button>
                  </div>
                );
              })}
            </div>
          </div>
        </div>
      )}

      {/* Sub-Tab 5: ICE_PROFILE */}
      {subTab === 'ice' && (
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
          <div className="crystal-card rounded-2xl p-6 border border-rose-400/40 bg-gradient-to-br from-rose-950/30 to-slate-950/80 space-y-4">
            <div className="flex items-center justify-between">
              <div className="flex items-center gap-2 text-rose-300 font-bold text-sm">
                <AlertCircle className="w-5 h-5" />
                <span>IN CASE OF EMERGENCY (2-SEC OFFLINE CARD)</span>
              </div>
              <span className="px-3 py-1 rounded-full bg-rose-500/20 text-rose-200 border border-rose-400/40 font-mono font-bold text-sm">
                {ice.bloodType}
              </span>
            </div>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 text-xs">
              <div className="crystal-well rounded-xl p-3">
                <div className="text-slate-400">แพ้ยา (Drug Allergies)</div>
                <div className="text-rose-200 font-bold mt-1">{ice.drugAllergies}</div>
              </div>
              <div className="crystal-well rounded-xl p-3">
                <div className="text-slate-400">แพ้อาหาร (Food Allergies)</div>
                <div className="text-white font-semibold mt-1">{ice.foodAllergies}</div>
              </div>
              <div className="crystal-well rounded-xl p-3">
                <div className="text-slate-400">โรคประจำตัว (Conditions)</div>
                <div className="text-white font-semibold mt-1">{ice.chronicConditions}</div>
              </div>
              <div className="crystal-well rounded-xl p-3">
                <div className="text-slate-400">รพ.สิทธิประกันสังคม / หลัก</div>
                <div className="text-white font-semibold mt-1">{ice.socialSecurityHospital}</div>
              </div>
            </div>
            <div className="crystal-well rounded-xl p-3.5 flex flex-wrap items-center justify-between gap-2 text-xs">
              <div className="min-w-0 break-words">
                <div className="text-slate-400">ผู้ติดต่อฉุกเฉิน: {ice.emergencyContactName}</div>
                <div className="text-emerald-300 font-mono font-bold text-sm mt-0.5 flex items-center gap-1.5">
                  <PhoneCall className="w-3.5 h-3.5 shrink-0" />
                  <span>{ice.emergencyContactPhone}</span>
                </div>
              </div>
              <div className="text-left sm:text-right min-w-0 break-words">
                <div className="text-slate-400">ประกัน: {ice.insurancePolicyNo}</div>
                <div className="text-sky-300 font-mono font-bold mt-0.5">Hotline: {ice.insuranceHotline}</div>
              </div>
            </div>
          </div>

          <div className="crystal-card rounded-2xl p-5 space-y-2.5 text-xs">
            <h3 className="text-sm font-bold text-white">แก้ไขข้อมูลบัตรฉุกเฉิน ICE (Offline-First)</h3>
            <div className="grid grid-cols-2 gap-2">
              <input type="text" placeholder="กรุ๊ปเลือด (เช่น O+)" value={iceDraft.bloodType} onChange={(e) => setIceDraft({ ...iceDraft, bloodType: e.target.value })} className="crystal-input w-full min-w-0 rounded-xl px-3 py-2" />
              <input type="text" placeholder="เบอร์ฉุกเฉิน" value={iceDraft.emergencyContactPhone} onChange={(e) => setIceDraft({ ...iceDraft, emergencyContactPhone: e.target.value })} className="crystal-input w-full min-w-0 rounded-xl px-3 py-2" />
            </div>
            <input type="text" placeholder="ชื่อผู้ติดต่อฉุกเฉิน" value={iceDraft.emergencyContactName} onChange={(e) => setIceDraft({ ...iceDraft, emergencyContactName: e.target.value })} className="crystal-input w-full rounded-xl px-3 py-2" />
            <input type="text" placeholder="ประวัติแพ้ยา" value={iceDraft.drugAllergies} onChange={(e) => setIceDraft({ ...iceDraft, drugAllergies: e.target.value })} className="crystal-input w-full rounded-xl px-3 py-2" />
            <input type="text" placeholder="ประวัติแพ้อาหาร" value={iceDraft.foodAllergies} onChange={(e) => setIceDraft({ ...iceDraft, foodAllergies: e.target.value })} className="crystal-input w-full rounded-xl px-3 py-2" />
            <input type="text" placeholder="โรคประจำตัว" value={iceDraft.chronicConditions} onChange={(e) => setIceDraft({ ...iceDraft, chronicConditions: e.target.value })} className="crystal-input w-full rounded-xl px-3 py-2" />
            <div className="grid grid-cols-2 gap-2">
              <input type="text" placeholder="เลขกรมธรรม์ประกัน" value={iceDraft.insurancePolicyNo} onChange={(e) => setIceDraft({ ...iceDraft, insurancePolicyNo: e.target.value })} className="crystal-input w-full min-w-0 rounded-xl px-3 py-2" />
              <input type="text" placeholder="สายด่วนประกัน" value={iceDraft.insuranceHotline} onChange={(e) => setIceDraft({ ...iceDraft, insuranceHotline: e.target.value })} className="crystal-input w-full min-w-0 rounded-xl px-3 py-2" />
            </div>
            <input type="text" placeholder="โรงพยาบาลสิทธิประกันสังคม" value={iceDraft.socialSecurityHospital} onChange={(e) => setIceDraft({ ...iceDraft, socialSecurityHospital: e.target.value })} className="crystal-input w-full rounded-xl px-3 py-2" />
            <button
              type="button"
              onClick={() => onSaveIceProfile(iceDraft)}
              className="crystal-btn-primary w-full py-2.5 rounded-xl font-bold cursor-pointer"
            >
              บันทึกบัตรฉุกเฉิน ICE
            </button>
          </div>
        </div>
      )}
    </div>
  );
}
