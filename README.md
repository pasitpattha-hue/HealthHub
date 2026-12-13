# ⚡ HealthHub (`2026_HealthHub` v7.0.0 Command Center)

ระบบติดตามและวิเคราะห์สุขภาพ โภชนาการ การออกกำลังกาย องค์ประกอบร่างกาย และประวัติการรักษาพยาบาลแบบครบวงจร รองรับทั้ง **Android Native (`app/`, Jetpack Compose + Material 3 + Room v7 + Health Connect + Gemini AI)** และ **Desktop Command Center (`desktop/`, Electron + React 19 + TypeScript + Vite)** เชื่อมต่อข้อมูลผ่าน Google Sheets / Apps Script และส่งออก `HUB_OUTBOX` สู่ Money Expense

---

## 📁 โครงสร้างโปรเจกต์ (Project Structure)

| โฟลเดอร์ / ไฟล์ | หน้าที่ |
| :--- | :--- |
| `app/` | แอป **Android Native** (Jetpack Compose, Room DB v7 พร้อม Explicit Migrations `1..7`, Health Connect, Huawei Health, Gemini Camera Meal Analyzer, `MedicalScreen`, `VaccineReminderWorker`) |
| `desktop/` | แอป **Desktop Command Center (Electron + React 19 + TypeScript + Vite + Recharts)** พร้อม Build เป็น `HealthHub Crystal.exe` |
| `start-desktop.*` | ตัวเปิดใช้งานบนเครื่อง (`start-desktop.bat` / `.ps1` / `.vbs` / `.pyw`) เรียก `desktop/release/win-unpacked/HealthHub Crystal.exe` หรือโหมดพัฒนาใน `desktop/` (ลบโฟลเดอร์ `web/` รุ่นเก่าออกแล้ว) |
| `desktop/Create-Desktop-Shortcut.bat` | สคริปต์สร้าง Shortcut ของแอป Desktop |

---

## ✨ ฟีเจอร์หลัก (Key Features v7.0.0)

### Android Native (`app/`)
1. **Priority Daily Command Center (`CommandScreen` + `CommandTopBarAndFilters` / `CommandHeroAndAnalyticsSection` / `CommandMealsAndCoachSection`):** สรุปพลังงานประจำวัน (Intake vs TDEE = BMR + NEAT + TEF + Active), โปรตีน, โซเดียม, น้ำดื่ม, คะแนนการนอน และทางลัดเข้าสู่ Medical & 2-Sec ICE
2. **Gemini Camera Meal Analyzer (`AiSnapScreen` + `AiSnapComponents` / `AiSnapFormSections`):** ถ่ายภาพหรือเลือกรูปอาหารส่งให้ Gemini API วิเคราะห์แคลอรีและสารอาหารอัตโนมัติ พร้อมคำนวณ Atwater 4-4-9
3. **Medical & Records + 2-Sec Offline ICE (`MedicalScreen` + `VaccineReminderWorker`):** บันทึกพบแพทย์ & เคลมประกัน, ยาต่อเนื่อง, วัคซีน + แจ้งเตือนเข็มกระตุ้นผ่าน WorkManager, ผลตรวจเลือด (`LAB_RESULTS`), และบัตรฉุกเฉินออฟไลน์ 2 วินาที (`ICE_PROFILE`)
4. **Bidirectional Health Connect Sync (`GoogleHealthSyncManager` + `HealthConnectNutritionMapper` / `HealthConnectLedgerStore`):** อ่านพลังงานเผาผลาญจาก Health Connect และบันทึกมื้ออาหาร/น้ำหนัก/น้ำดื่มกลับลงระบบ
5. **DateNormalizer (`util/DateNormalizer.kt`):** แปลงวันที่แบบผสมทั้ง `DD/MM/YYYY`, `YYYY-MM-DD`, `Date(Y,M,D)` และเลข Serial ของ Excel/Google Sheets (เช่น `46361.0` → `2026-12-05`)

### Desktop App (`desktop/`)
- **7 มุมมองหลัก:** `OverviewView`, `NutritionView`, `WorkoutView`, `BodycompView`, `SleepView`, `GymView` และ **`MedicalView`** (แยก Sub-tabs: Visits/Claims, Medications, Vaccines, Lab Results, 2-Sec ICE Card)
- **Shared Hub Contract (`HUB_OUTBOX` & `UPCOMING_OBLIGATIONS`):** ส่งออกค่ารักษาพยาบาล/ยา/วัคซีน (`type='expense'`, `taxCategory='health_insurance'`) และเงินเคลมประกันสุขภาพ (`type='income'`) พร้อมรายการนัดหมาย/วัคซีนเข็มกระตุ้น (`sourceApp='health_hub'`, ทศนิยม 2 ตำแหน่ง)
- **Yearly Rollover & Year Switcher (`2026_HealthHub` ↔ `2027_HealthHub`):** ยกยอด Profile/Goals, WeeklyPlan (`GYM_CHECKLIST`), ยาต่อเนื่อง (`isOngoing`), ประวัติวัคซีน, บัตร ICE และ Lab Baselines ล่าสุด ไปยังปีใหม่ พร้อมเริ่ม Log รายวันใหม่
- **1-Click Export & Backup:** รองรับ **Export Excel Workbook (`.xls` SpreadsheetML ครบ 13 แท็บ)**, **Export Multi-Tab CSV (`.csv` UTF-8 BOM)** และ **Export/Import JSON Backup (`healthhub_backup.json`)** ในหน้า Settings

---

## 🖥️ การใช้งานประจำวันบน PC (Desktop)

1. **เปิดใช้งานแอป Desktop ที่ Build ไว้แล้ว:**
   - รัน `desktop\release\win-unpacked\HealthHub Crystal.exe` หรือสร้าง Shortcut ผ่าน `desktop\Create-Desktop-Shortcut.bat`
2. **รันโหมดพัฒนา / ทดสอบจาก Source (`desktop/`):**
   ```bash
   cd desktop
   npm install
   npm run dev           # รัน Web Dev Server (Vite)
   npm run desktop:dev   # Build และเปิดผ่าน Electron
   npm run desktop:build # Build เป็น Windows app ใน desktop/release/
   ```

---

## 📈 Workout Curve Intelligence (.fit / .tcx)

วิเคราะห์ "พฤติกรรมของกราฟ" ของแต่ละเซสชัน (ไม่ใช่แค่ค่า Max/Min/Avg) จากไฟล์ที่ Health Sync ส่งออกไป Google Drive

**Workflow:** Huawei Watch GT6 → Huawei Health → Health Sync → Google Drive (`Health Sync Activities/*.fit|*.tcx`) → HealthHub (Desktop แท็บ Workout / Android Insights) → สรุป `hh.curve.v1` (splits, cardiac drift, terrain, cadence decay, 60s HR recovery) → Gemini AI Coach (หรือโค้ชออฟไลน์เมื่อไม่มีคีย์/เน็ต)

- **ตั้งค่าต้นทาง (Huawei Watch GT6 → Health Sync → Google Drive):** ซิงค์กิจกรรมจากนาฬิกาเข้าแอป **Huawei Health** แล้วตั้งค่าแอป **Health Sync** บนมือถือให้เชื่อมต้นทาง Huawei Health และเปิดส่งออกไฟล์กิจกรรม (`.fit` หรือ `.tcx` รวมถึง `.gz`) อัตโนมัติไปยัง **Google Drive** (ไฟล์จะถูกเก็บในโฟลเดอร์ `Health Sync Activities` ของบัญชี Google นั้น)
- **ตัวอ่านไฟล์:** FIT decoder และ TCX parser เขียนเองแบบ zero-dependency (TypeScript + Kotlin) ผลลัพธ์ JSON เหมือนกันทุก byte (ดู `desktop/src/utils/__fixtures__/curve/expected/` และ `CurveParityTest`)
- **Desktop (`WorkoutView`):** เข้าสู่ระบบด้วยบัญชี **Gmail (Google OAuth)** เดียวกับที่เชื่อม Health Sync แล้วเปิดแท็บ **วิ่ง & คาร์ดิโอ (`Workout`)** กด `Sync .fit/.tcx จาก Drive` เพื่อเลือกโหลดไฟล์จากรายการล่าสุด หรือใช้ปุ่ม `เลือกไฟล์ในเครื่อง` / ลากไฟล์ `.fit` / `.tcx` / `.gz` ลงกล่อง Dropzone ได้ทันที (ไฟล์สูงสุด 50 MB และใช้งาน Dropzone ได้แม้ยังไม่ล็อกอิน Drive)
- **Android (`Insights` → `Workout` & แบนเนอร์หน้า `Command`):** เข้าสู่ระบบด้วย **Gmail (Google OAuth)** เดียวกัน เปิดหน้า **Insights → แท็บ Workout** แล้วกด `ซิงค์ .fit/.tcx จาก Drive` แอปจะดึงรายการไฟล์ โหลดเซสชันล่าสุดให้อัตโนมัติ และสลับดูไฟล์อื่นได้จากแถบ `ไฟล์ล่าสุด` (`Recent files`) พร้อมแบนเนอร์ลัด (`ดูกราฟ` / `Inspect`) บนหน้า `Command` เมื่อมีกราฟล่าสุดในแคช
- **โฟลเดอร์ Google Drive:** ค้นหาโฟลเดอร์ `Health Sync Activities` เป็นค่าเริ่มต้น หากไม่พบจะค้นหาไฟล์ `.fit` / `.tcx` ทั้งไดรฟ์อัตโนมัติ (บน Desktop เปลี่ยนชื่อโฟลเดอร์ได้ใน `Settings → AI Coach (Gemini) & Health Sync Drive`)
- **Gemini AI Coach & โหมดออฟไลน์ (ไม่บังคับใส่คีย์):**
  - **Desktop:** ตั้งค่าคีย์ใน `Settings → AI Coach (Gemini) & Health Sync Drive` (รองรับเลือกโมเดลและปุ่มทดสอบการเชื่อมต่อ) เก็บเฉพาะใน `localStorage` ของเครื่องนี้ ส่งผ่าน header `x-goog-api-key` เท่านั้น ไม่ลง URL / `healthhub-local.json` / JSON Backup และไม่ต้องตั้ง environment variable
  - **Android:** ตั้งค่าคีย์ในหน้า `Settings` ของแอป (หรือ `GEMINI_API_KEY` ตอน Build)
  - **Offline Fallback:** หากไม่ได้ใส่คีย์ คีย์ขัดข้อง หรือออฟไลน์ ทั้ง Desktop และ Android จะสลับไปใช้โค้ชวิเคราะห์เชิงกฎ (Deterministic Offline Heuristic Coach) อัตโนมัติพร้อมป้ายกำกับโหมดออฟไลน์
- **ความเป็นส่วนตัว:** ใช้สิทธิ์อ่านไฟล์แบบ `drive.readonly` ส่งให้ Gemini เฉพาะ JSON สรุป `hh.curve.v1` (ไม่มีพิกัด GPS ไม่มีชื่อไฟล์) และไม่เขียนข้อมูลกราฟกลับไป Google Sheets / Room (Room ยังเป็น v7)
- **ข้อควรระวัง:** ค่า Cardiac Drift / Cadence Decay / HR Recovery เป็นตัวชี้วัดเชิงพฤติกรรมการฝึก ไม่ใช่เกณฑ์วินิจฉัยทางการแพทย์

สร้างไฟล์ทดสอบ/ค่าคาดหวังใหม่หลังแก้อัลกอริทึม (ต้อง bump schema เป็น `hh.curve.v2` หากเปลี่ยนความหมาย):

```powershell
cd desktop
$env:CURVE_WRITE_FIXTURES='1'; npx vitest run src/utils/curveParity.test.ts; Remove-Item Env:\CURVE_WRITE_FIXTURES
```

## 🛠️ Build Toolchain & คำสั่งตรวจสอบ (Android & Desktop)

### Android Toolchain (`app/`)
| Component | Version |
| :--- | :--- |
| **Gradle** | `9.8.0` |
| **Android Gradle Plugin (AGP)** | `9.1.1` |
| **Kotlin / Compose Compiler** | `2.2.10` |
| **KSP / Google Services / Secrets** | `2.3.5` / `4.5.0` / `2.0.1` |
| **Compile / Target SDK** | `API 36.1` (`minSdk = 26`, `JDK 21`) |

### คำสั่ง Build & Test
```bash
# Desktop (TypeScript + Oxlint + Vitest + Vite + Electron Build)
cd desktop
npm run typecheck
npm run lint
npm test
npm run desktop:build
```

```powershell
# Android (กรณีใช้ Android Studio JBR บน Windows)
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
.\gradlew.bat testDebugUnitTest assembleDebug
```

---

## 🔒 ความปลอดภัยและข้อมูลส่วนตัว (Privacy Notice)

- ไฟล์ `.env`, `.env.local`, `desktop/healthhub-local.json`, `debug.keystore`, `local.properties`, `app/google-services.json`, `release-artifacts/` และ Build Outputs ถูกกันไว้ใน `.gitignore` แล้ว
- Android ใช้ `android:allowBackup="false"`, `network_security_config.xml` (บังคับ HTTPS เป็นค่าเริ่มต้น อนุญาต HTTP เฉพาะ `localhost` / `127.0.0.1` / `10.0.2.2`) และ Room Explicit `Migration` (เวอร์ชัน 1→7 ไม่ลบฐานข้อมูลเดิมเมื่ออัปเกรด)
- ชุดข้อมูลเริ่มต้นใน [SeedData.kt](app/src/main/java/com/example/data/local/SeedData.kt) และค่า `YOUR_GOOGLE_SPREADSHEET_ID` ใน Repository เป็น **Dummy Data** ทั้งหมด — กรุณาใส่ Google Sheet URL และ `GEMINI_API_KEY` ของคุณเองใน `.env`, `desktop/healthhub-local.json` (gitignored) หรือหน้า Settings ของแอปเมื่อใช้งานจริง
