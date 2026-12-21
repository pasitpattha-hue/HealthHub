import type { CurveCritique, CurveSummary } from '../types/health';
import type { ConcurrentMetricsContext } from '../services/healthSyncCompanion';

/** Deterministic offline Thai critique: same CurveSummary -> same strings. */

const fmtPace = (p: number | null): string => {
  if (p === null) return '-';
  const m = Math.floor(p);
  const s = Math.round((p - m) * 60);
  return s === 60 ? `${m + 1}:00` : `${m}:${String(s).padStart(2, '0')}`;
};

const SPORT_TH: Record<string, string> = {
  running: 'วิ่ง',
  trail_running: 'วิ่งเทรล',
  walking: 'เดิน',
  hiking: 'เดินป่า/ฮันไทก์',
  cycling: 'ปั่นจักรยาน',
  treadmill: 'วิ่งลู่',
  other: 'ออกกำลังกาย',
};

export function buildOfflineCurveCritique(
  s: CurveSummary,
  createdAtIso: string = new Date().toISOString(),
  concurrentMetrics?: ConcurrentMetricsContext,
): CurveCritique {
  const sess = s.session;
  const flags = new Set(s.flags);
  const km = sess.distM !== null ? (sess.distM / 1000).toFixed(2) : null;
  const mins = Math.round(sess.movingSec / 60);
  const isDailyWalk = concurrentMetrics?.activityCategory === 'daily_walk';

  const sportLabel = isDailyWalk ? 'เดินระหว่างวัน' : (SPORT_TH[sess.sport] ?? 'ออกกำลังกาย');
  const headlineTh =
    `${sportLabel}${km ? ` ${km} กม.` : ''} ใน ${mins} นาที` +
    (sess.avgPace !== null ? ` เพซเฉลี่ย ${fmtPace(sess.avgPace)} /กม.` : '') +
    (sess.avgHr !== null ? ` HR เฉลี่ย ${sess.avgHr} bpm` : '') +
    '.';

  // pacing
  let pacingTh: string;
  if (flags.has('positive_split')) {
    pacingTh = 'ครึ่งหลังช้ากว่าครึ่งแรกเกิน 3% (positive split) แปลว่าออกตัวเร็วเกินกำลังช่วงต้น';
  } else if (flags.has('negative_split')) {
    pacingTh = 'ครึ่งหลังเร็วกว่าครึ่งแรกเกิน 3% (negative split) การคุมเพซดี';
  } else if (s.splits.some((x) => x.pace !== null)) {
    pacingTh = 'เพซครึ่งแรกและครึ่งหลังใกล้เคียงกัน (ต่างไม่เกิน 3%) คุมจังหวะได้สม่ำเสมอ';
  } else {
    pacingTh = 'ข้อมูลเพซไม่พอสำหรับประเมินการคุมจังหวะ';
  }
  if (flags.has('late_fade')) pacingTh += ' และช่วงสุดท้ายช้าลงชัดเจน (เกิน 8% จากเพซกลาง)';
  pacingTh += '.';

  // terrain
  const t = s.terrain;
  let terrainTh: string;
  if (t.status !== 'ok') {
    terrainTh = t.status === 'no_altitude' ? 'ไม่มีข้อมูลความสูงที่เชื่อถือได้ จึงวิเคราะห์ภูมิประเทศไม่ได้' : 'ไม่มีข้อมูลระยะทางพอสำหรับแยกภูมิประเทศ';
  } else {
    const parts: string[] = [];
    if (t.up) parts.push(`ทางขึ้น ${t.up.pctTime}% ของเวลา เพซ ${fmtPace(t.up.pace)} HR ${t.up.hr ?? '-'}`);
    if (t.flat) parts.push(`ทางราบ ${t.flat.pctTime}% เพซ ${fmtPace(t.flat.pace)} HR ${t.flat.hr ?? '-'}`);
    if (t.down) parts.push(`ทางลง ${t.down.pctTime}% เพซ ${fmtPace(t.down.pace)} HR ${t.down.hr ?? '-'}`);
    terrainTh = parts.length ? parts.join(' | ') : 'ช่วงภูมิประเทศแต่ละแบบสั้นเกินไปที่จะประเมิน';
    if (s.cadenceDecay.overstride.flag) terrainTh += ' | ขาลงจังหวะก้าวลดลงแต่ก้าวยาวขึ้น มีสัญญาณก้าวเกิน (overstride)';
  }
  terrainTh += '.';

  // fatigue
  const f: string[] = [];
  const d = s.cardiacDrift;
  if (d.status === 'ok' && d.pct !== null) {
    const lvl = d.pct < 5 ? 'หัวใจกับความเร็วสัมพันธ์กันดี' : d.pct <= 10 ? 'หัวใจเริ่มทำงานหนักขึ้นปานกลางเมื่อเทียบกับความเร็ว' : 'หัวใจทำงานหนักขึ้นมากเมื่อเทียบกับความเร็ว';
    f.push(`Cardiac drift ${d.pct}% (${lvl}${d.terrainConfounded ? ' แต่ภูมิประเทศสองครึ่งต่างกัน ค่านี้จึงอาจคลาดเคลื่อน' : ''})`);
  } else {
    f.push('Cardiac drift ประเมินไม่ได้ (ข้อมูลไม่พอ)');
  }
  const c = s.cadenceDecay;
  if (c.status === 'ok' && c.pct !== null) {
    const lvl = c.pct <= 3 ? 'คงที่' : c.pct <= 7 ? 'ลดลงเล็กน้อย' : 'ลดลงชัดเจน';
    f.push(`จังหวะก้าวช่วงท้ายเทียบช่วงต้น ${lvl} (${c.pct}%)`);
  } else {
    f.push('การเปลี่ยนจังหวะก้าวประเมินไม่ได้');
  }
  const r = s.hrRecovery60s;
  if (r.status === 'ok' && r.dropBpm !== null) {
    const lvl = r.dropBpm >= 25 ? 'ดี' : r.dropBpm >= 12 ? 'ปานกลาง' : 'ค่อนข้างน้อย';
    f.push(`HR ลดลง ${r.dropBpm} bpm ใน 60 วินาทีหลังจุดสูงสุด (${lvl})`);
  } else if (flags.has('peak_near_end') || r.status === 'insufficient_post_peak') {
    f.push('จุด HR สูงสุดอยู่ใกล้ท้ายไฟล์ จึงวัดการฟื้นตัว 60 วินาทีไม่ได้');
  } else {
    f.push('การฟื้นตัวของ HR ประเมินไม่ได้');
  }
  let fatigueTh = f.join(' | ') + '.';
  if (concurrentMetrics) {
    const ctxBits: string[] = [];
    const sl = concurrentMetrics.sameDaySleep;
    if (sl && (sl.score > 0 || sl.avgHrv > 0)) {
      ctxBits.push(`การนอนวันเดียวกัน${sl.score > 0 ? ` คะแนน ${sl.score}` : ''}${sl.avgHrv > 0 ? ` HRV ${sl.avgHrv}ms` : ''}`);
    }
    const dc = concurrentMetrics.driveCompanion;
    if (dc) {
      if (dc.windowAvgSpo2 !== null) ctxBits.push(`SpO2 ช่วงเวลานั้น ${dc.windowAvgSpo2}%`);
      if (dc.windowAvgStress !== null) ctxBits.push(`Stress ${dc.windowAvgStress}`);
      if (dc.dailyTotalSteps !== null) ctxBits.push(`ก้าวทั้งวัน ${dc.dailyTotalSteps.toLocaleString('en-US')}`);
    }
    const nut = concurrentMetrics.sameDayNutrition;
    if (nut && nut.intakeKcal > 0) {
      ctxBits.push(`โภชนาการวันนั้น ${nut.intakeKcal} kcal (P ${nut.proteinG}g)`);
    }
    if (ctxBits.length > 0) {
      fatigueTh += ` ค่าสุขภาพร่วม: ${ctxBits.join(' • ')}.`;
    }
  }
  fatigueTh += ' (ผลนี้เป็นข้อมูลประกอบการฝึก ไม่ใช่คำแนะนำทางการแพทย์)';

  // recommendations (fixed order, first 3)
  const rec: string[] = [];
  if (d.status === 'ok' && d.pct !== null && d.pct > 10 && !d.terrainConfounded) {
    rec.push('ช่วงท้ายหัวใจทำงานหนักขึ้นเมื่อเทียบกับความเร็ว ลองคุมเพซครึ่งแรกให้ช้าลง 5–10 วินาที/กม. และเติมน้ำ/เกลือแร่');
  }
  if (flags.has('positive_split')) rec.push('ออกตัวให้ช้าลงเล็กน้อยใน 2 กม.แรก แล้วค่อยเร่งเมื่ออุ่นเครื่องเสร็จ เพื่อลด positive split');
  if (s.cadenceDecay.overstride.flag) rec.push('ทางลง: ก้าวสั้นลงและเพิ่มจังหวะก้าวให้ใกล้ทางราบ เพื่อลดแรงกระแทก');
  if (c.status === 'ok' && c.pct !== null && c.pct > 7) rec.push('จังหวะก้าวตกช่วงท้าย เพิ่มเวิร์กเอาต์ความแข็งแรงขา/แกนกลางลำตัว และฝึกวิ่งช่วงท้ายให้ล้า');
  if (r.dropBpm !== null && r.dropBpm < 12 && flags.has('peak_near_end')) {
    rec.push('จุด HR สูงสุดอยู่ใกล้ท้าย ค่าการฟื้นตัวจึงจำกัด ลองเดินผ่อนต่ออีก 1–2 นาทีเพื่อวัดการฟื้นตัว');
  }
  if (flags.has('hr_dropout')) rec.push('สัญญาณ HR ขาดช่วง ตรวจสายรัดนาฬิกาให้พอดีเพื่อข้อมูลที่แม่นยำขึ้น');
  if (flags.has('late_fade')) rec.push('ช่วงท้ายเพซตก ลองเพิ่มระยะวิ่งยาวทีละน้อยและกินพลังงานระหว่างวิ่ง');
  if (!rec.length) rec.push('ข้อมูลรอบนี้ไม่พบสัญญาณผิดปกติเด่นชัด ทำต่อเนื่องและเพิ่มภาระทีละน้อย');

  return {
    source: 'offline',
    headlineTh,
    pacingTh,
    terrainTh,
    fatigueTh,
    recommendationsTh: rec.slice(0, 3),
    createdAtIso,
  };
}
