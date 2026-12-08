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
