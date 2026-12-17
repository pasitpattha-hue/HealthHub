import { gzipSync } from 'node:zlib';
import { describe, expect, it } from 'vitest';
import { buildFixtures, buildTcx, series } from './__fixtures__/curveFixtures';
import {
  parseActivityFile,
  parseGvizJson,
  parseGymData,
  parseIceProfileData,
  parseLabResultsData,
  parseMedicalVisitsData,
  parseMedicationsData,
  parseSleepData,
  parseVaccinesData,
} from './parsers';

describe('HealthHub v6.4 expanded sheet schema parsers', () => {
  it('maps 35-column LAB_RESULTS Test_Name, Result, exact Unit, Hospital_Name, and Status/Flag accurately', () => {
    const cols = [
      'Lab_ID', 'Date', 'Collected_DateTime', 'Received_DateTime', 'Reported_DateTime',
      'Authorised_DateTime', 'Printed_DateTime', 'Hospital_Name', 'Hospital_Address_Contact',
      'Location_Unit', 'Room_Bed', 'Lab_Department', 'Doctor', 'Patient_Name', 'Sex', 'DOB',
      'Age_At_Test', 'HN', 'Lab_Episode', 'Panel_Name', 'Accreditation', 'Specimen',
      'Test_Name', 'Result', 'Unit', 'Flag', 'Status', 'Reference_Range', 'Ref_Min', 'Ref_Max',
    ];
    const makeRow = (cells: (string | number)[]) => {
      const r: Record<string, string | number | (string | number)[]> = { _raw: cells };
      cols.forEach((c, idx) => {
        r[c] = cells[idx] ?? '';
      });
      return r as never;
    };

    const rows = [
      makeRow([
        'LAB-20261130-03', '2026-11-30', '', '2026-11-30 10:30', '2026-11-30 10:53',
        '', '', 'Metro General Hospital', '', '(MGH) Wellness Unit', '', 'Biochemistry',
        'Dr. A', 'Sample Patient', 'M', '1996-01-01', 30, 'HN-1', '1900200030', 'Lipid Set',
        '', 'Blood', 'HDL-Cholesterol', 36, 'mg/dL', 'L', 'Below reference range', '>40', 40, '-',
      ]),
      makeRow([
        'LAB-20261130-04', '2026-11-30', '', '2026-11-30 10:30', '2026-11-30 10:53',
        '', '', 'Metro General Hospital', '', '(MGH) Wellness Unit', '', 'Biochemistry',
        'Dr. A', 'Sample Patient', 'M', '1996-01-01', 30, 'HN-1', '1900200030', 'Lipid Set',
        '', 'Blood', 'LDL Direct', 148, 'mg/dL', 'H', 'Above reference range (Borderline high)', '<130', 0, 130,
      ]),
    ];

    const parsed = parseLabResultsData(rows, cols);
    expect(parsed).toHaveLength(2);
    expect(parsed[0].facility).toBe('Metro General Hospital');
    expect(parsed[0].metricName).toBe('HDL-Cholesterol');
    expect(parsed[0].value).toBe(36);
    expect(parsed[0].unit).toBe('mg/dL');
    expect(parsed[0].refMin).toBe(40);
    expect(parsed[0].refMax).toBe(0);
    expect(parsed[0].status).toBe('abnormal');

    expect(parsed[1].metricName).toBe('LDL Direct');
    expect(parsed[1].value).toBe(148);
    expect(parsed[1].status).toBe('borderline');
  });

  it('maps 18-column MEDICATIONS Medication_Name + Generic, Dose + Route, Frequency, and Visit_ID without colliding with Hospital_Name', () => {
    const cols = [
      'Med_ID', 'Start_Date', 'End_Date', 'Visit_ID', 'Hospital_Name', 'Prescribing_Doctor',
      'Phase_Setting', 'Medication_Name', 'Generic_Active_Ingredient', 'Dose', 'Route',
      'Frequency', 'Duration_Days', 'Indication_Purpose', 'Is_Ongoing', 'Status', 'Source_File_URL', 'Notes',
    ];
    const raw = [
      'MED-01', '2026-04-13', '2026-04-15', 'VIS-01', 'Mountain Clinic', 'Dr. B',
      'Discharge Home Med (PO)', 'Tab. GastroDemo', 'Omeprazole', '40 mg', 'PO (กิน)',
      'OD (วันละ 1 ครั้ง)', 3, 'Gastric protection', 'False', 'Completed', '', 'Before breakfast',
    ];
    const row: Record<string, unknown> = { _raw: raw };
    cols.forEach((c, i) => (row[c] = raw[i]));

    const meds = parseMedicationsData([row as never], cols);
    expect(meds).toHaveLength(1);
    expect(meds[0].name).toBe('Tab. GastroDemo (Omeprazole)');
    expect(meds[0].dosage).toBe('40 mg • PO (กิน)');
    expect(meds[0].schedule).toBe('OD (วันละ 1 ครั้ง)');
    expect(meds[0].linkedVisitId).toBe('VIS-01');
    expect(meds[0].isOngoing).toBe(false);
  });

  it('maps 18-column MEDICAL_VISITS without reading Lab_Episode as Claim_Amount_THB', () => {
    const cols = [
      'Visit_ID', 'Date', 'Time', 'Hospital_Name', 'Location_Unit', 'Department', 'Doctor',
      'HN', 'Lab_Episode', 'Patient_Age', 'Visit_Type', 'Chief_Complaint_Panel',
      'Key_Findings_Summary', 'Total_Cost_THB', 'Claim_Amount_THB', 'Claim_Status', 'Attachment_URL', 'Notes',
    ];
    const raw = [
      'VIS-20261130-01', '2026-11-30', '10:25', 'Metro General Hospital', '(MGH) Wellness Unit',
      'Biochemistry', 'Dr. Demo', 'HN-01', '1900200030', 30, 'Outpatient / Lab Checkup',
      'Lipid panel check', 'Chol 196, TG 55, HDL 36, LDL 148', 0, 0, '-', '', 'Fasting checkup',
    ];
    const row: Record<string, unknown> = { _raw: raw };
    cols.forEach((c, i) => (row[c] = raw[i]));

    const visits = parseMedicalVisitsData([row as never], cols);
    expect(visits).toHaveLength(1);
    expect(visits[0].claimAmount).toBe(0);
    expect(visits[0].insuranceClaimStatus).toBe('none');
    expect(visits[0].diagnosis).toContain('Chol 196');
    expect(visits[0].externalRefId).toBe('hh_visit_VIS-20261130-01');
  });

  it('rejects Google gviz DASHBOARD fallback when ICE_PROFILE or VACCINES tab does not exist', () => {
    const dashCols = ['', 'วันที่', 'พลังงานรับเข้า (kcal)', 'โปรตีน / คาร์บ / ไขมัน (g)'];
    const dashRaw = ['', '13/12/2026', '1905', '95.6P / 193.5C / 80.7F'];
    const dashRow: Record<string, unknown> = { _raw: dashRaw };
    dashCols.forEach((c, i) => (dashRow[c || `col_${i}`] = dashRaw[i]));

    expect(parseIceProfileData([dashRow as never], dashCols)).toBeUndefined();
    expect(parseVaccinesData([dashRow as never], dashCols)).toEqual([]);
  });

  it('normalizes fractional SpO2 (0.97 -> 97%) and promotes all-text gviz headers for WEEKLY_PLAN', () => {
    const sleepRow: Record<string, unknown> = {
      _raw: ['12/12/2026', '01:00', '08:00', '7h 0m', 82, '25%', '55%', '20%', 1, 75, 96, 58, 72, 0.97, 15, ''],
      'Total Sleep': '7h 0m',
      'Sleep Score': 82,
      'SpO2 (%)': 0.97,
    };
    const sleeps = parseSleepData([sleepRow as never]);
    expect(sleeps[0].spo2).toBe(97);

    const gvizWeekly = parseGvizJson({
      table: {
        cols: [{ label: '' }, { label: '' }, { label: '' }, { label: '' }, { label: '' }],
        rows: [
          { c: [{ v: 'Plan_ID' }, { v: 'Day_of_Week' }, { v: 'Program_Title' }, { v: 'Target_Focus' }, { v: 'Key_Sessions' }] },
          { c: [{ v: 'P-01' }, { v: 'วันอาทิตย์' }, { v: 'พักผ่อนเต็มที่ (Full Rest Day)' }, { v: 'Recovery' }, { v: 'Active stretching 15m' }] },
        ],
      },
    });
    expect(gvizWeekly.cols[0]).toBe('Plan_ID');
    const gymMerged = parseGymData([], gvizWeekly.rows, gvizWeekly.cols);
    expect(gymMerged).toHaveLength(1);
    expect(gymMerged[0].dayOfWeek).toBe('วันอาทิตย์');
    expect(gymMerged[0].exercise).toContain('Full Rest Day');
  });
});
describe('Workout Curve activity file parser via public parsers.ts export', () => {
  const fixtures = new Map(buildFixtures().map((f) => [f.name, f]));

  it('parses .fit binaries (flat & steep trail) into ordered TelemetrySample[] with doubled 1-foot cadence', async () => {
    const flat = fixtures.get('flat_steady_10k')!;
    const flatRes = await parseActivityFile(flat.bytes, flat.fileName, { source: 'local', idKey: 'qa-flat' });
    expect(flatRes.ok).toBe(true);
    if (flatRes.ok) {
      expect(flatRes.session.meta.format).toBe('fit');
      expect(flatRes.session.meta.sport).toBe('running');
      expect(flatRes.session.samples.length).toBe(3334);
      expect(flatRes.session.samples[0].elapsedSec).toBe(0);
      expect(flatRes.session.samples[10].paceMinKm).toBeCloseTo(5.56, 2);
      expect(flatRes.session.samples[10].cadenceSpm).toBe(170);
      expect(flatRes.session.coverage.hrPct).toBe(100);
      expect(flatRes.session.coverage.distancePct).toBe(100);
    }

    const hill = fixtures.get('hill_repeats')!;
    const hillRes = await parseActivityFile(hill.bytes, hill.fileName);
    expect(hillRes.ok).toBe(true);
    if (hillRes.ok) {
      expect(hillRes.session.meta.sport).toBe('trail_running');
      expect(hillRes.session.meta.isIndoor).toBe(false);
    }
  });

  it('parses .tcx XML (ns3:TPX extensions) and .tcx.gz identically via content sniffing', async () => {
    const tcxFix = fixtures.get('tcx_runcadence_ns3')!;
    const resTcx = await parseActivityFile(tcxFix.bytes, 'renamed.bin');
    expect(resTcx.ok).toBe(true);
    if (resTcx.ok) {
      expect(resTcx.session.meta.format).toBe('tcx');
      expect(resTcx.session.samples[60].speedMps).toBeCloseTo(3.0, 2);
      expect(resTcx.session.samples[60].cadenceSpm).toBe(170);
    }

    const rawTcxBytes = new TextEncoder().encode(buildTcx(series({ durationSec: 600 }), { ns3: true }));
    const plainRes = await parseActivityFile(rawTcxBytes, 'run.tcx', { source: 'local', idKey: 'same' });
    const gzRes = await parseActivityFile(new Uint8Array(gzipSync(rawTcxBytes)), 'run.tcx.gz', { source: 'local', idKey: 'same' });
    expect(plainRes.ok && gzRes.ok).toBe(true);
    if (plainRes.ok && gzRes.ok) {
      expect(gzRes.session.samples).toEqual(plainRes.session.samples);
      expect(gzRes.session.coverage).toEqual(plainRes.session.coverage);
    }
  });

  it('preserves pause segments and recovers valid data with warnings on CRC mismatch or truncation', async () => {
    const paused = await parseActivityFile(fixtures.get('paused_run')!.bytes, 'paused_run.fit');
    expect(paused.ok).toBe(true);
    if (paused.ok) {
      expect(new Set(paused.session.samples.map((s) => s.segment)).size).toBe(3);
      expect(paused.session.meta.totalMovingSec).toBeLessThan(paused.session.meta.totalElapsedSec - 130);
    }

    const badCrc = await parseActivityFile(fixtures.get('crc_bad')!.bytes, 'crc_bad.fit');
    expect(badCrc.ok && badCrc.session.warnings.includes('CRC_MISMATCH')).toBe(true);

    const truncated = await parseActivityFile(fixtures.get('truncated')!.bytes, 'truncated.fit');
    expect(truncated.ok && truncated.session.warnings.includes('TRUNCATED')).toBe(true);
  });

  it('rejects empty, unsupported, malformed XML, and XXE doctype inputs without throwing', async () => {
    const cases: Array<[string, string, string]> = [
      ['empty', 'empty.fit', 'EMPTY_FILE'],
      ['garbage', 'garbage.bin', 'UNSUPPORTED_FORMAT'],
      ['not_xml', 'not_xml.tcx', 'XML_INVALID'],
      ['doctype_xxe', 'doctype_xxe.tcx', 'XML_INVALID'],
    ];
    for (const [key, fileName, expectedCode] of cases) {
      const r = await parseActivityFile(fixtures.get(key)!.bytes, fileName);
      expect(r.ok).toBe(false);
      if (!r.ok) {
        expect(r.error).toBe(expectedCode);
        expect(r.messageTh.length).toBeGreaterThan(3);
      }
    }
  });
});