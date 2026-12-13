import { describe, expect, it } from 'vitest';
import {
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
        '', '', 'Samitivej Hospital', '', '(SSH) Cardiology Unit', '', 'Biochemistry',
        'Dr. A', 'Sample Patient', 'M', '1994-01-01', 32, 'HN-1', '1812000001', 'Lipid Set',
        '', 'Blood', 'HDL-Cholesterol', 36, 'mg/dL', 'L', 'Below reference range', '>40', 40, '-',
      ]),
      makeRow([
        'LAB-20261130-04', '2026-11-30', '', '2026-11-30 10:30', '2026-11-30 10:53',
        '', '', 'Samitivej Hospital', '', '(SSH) Cardiology Unit', '', 'Biochemistry',
        'Dr. A', 'Sample Patient', 'M', '1994-01-01', 32, 'HN-1', '1812000001', 'Lipid Set',
        '', 'Blood', 'LDL Direct', 148, 'mg/dL', 'H', 'Above reference range (Borderline high)', '<130', 0, 130,
      ]),
    ];

    const parsed = parseLabResultsData(rows, cols);
    expect(parsed).toHaveLength(2);
    expect(parsed[0].facility).toBe('Samitivej Hospital');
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
      'Discharge Home Med (PO)', 'Tab. Nexprofast', 'Esomeprazole', '40 mg', 'PO (กิน)',
      'OD (วันละ 1 ครั้ง)', 3, 'Gastric protection', 'False', 'Completed', '', 'Before breakfast',
    ];
    const row: Record<string, unknown> = { _raw: raw };
    cols.forEach((c, i) => (row[c] = raw[i]));

    const meds = parseMedicationsData([row as never], cols);
    expect(meds).toHaveLength(1);
    expect(meds[0].name).toBe('Tab. Nexprofast (Esomeprazole)');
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
      'VIS-20261130-01', '2026-11-30', '10:25', 'Samitivej Hospital', '(SSH) Cardiology Unit',
      'Biochemistry', 'Dr. Somkid', 'HN-01', '1812194707', 32, 'Outpatient / Lab Checkup',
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
