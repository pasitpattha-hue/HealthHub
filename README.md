# ⚡ HealthHub (`2026_HealthHub` Command Center)

ระบบติดตามและวิเคราะห์สุขภาพ โภชนาการ การออกกำลังกาย และองค์ประกอบร่างกายแบบครบวงจร รองรับทั้ง **Android Native (Jetpack Compose + Material 3 + Room + Health Connect + Gemini AI)** และ **Desktop Command Center (Electron + React + TypeScript)** เชื่อมต่อข้อมูลผ่าน Google Sheets / Apps Script

---

## 📁 โครงสร้างโปรเจกต์ (Project Structure)

| โฟลเดอร์ / ไฟล์ | หน้าที่ |
| :--- | :--- |
| `app/` | แอป **Android Native** (Jetpack Compose, Room DB พร้อม Explicit Migrations, Health Connect, Huawei Health, Gemini Camera Meal Analyzer) |
| `desktop/` | แอป **Desktop หลัก (Electron + React 19 + TypeScript + Vite + Recharts)** พร้อม Build เป็น `HealthHub Crystal.exe` |
| `web/` | เวอร์ชัน Web Dashboard แบบ Lightweight Legacy Fallback สำหรับ `start-desktop.*` (ลบโฟลเดอร์ `public/` ที่ซ้ำซ้อนออกแล้ว) |
| `start-desktop.*` | ตัวเปิดใช้งานบนเครื่อง (`start-desktop.bat` เปิด `HealthHub Crystal.exe` ก่อน และ Fallback ไป `web/` ผ่าน `.vbs`/`.pyw`/`.ps1`) |
| `desktop/Create-Desktop-Shortcut.bat` | สคริปต์สร้าง Shortcut ของแอป Desktop |

---

## ✨ ฟีเจอร์หลัก (Key Features)

### Android Native (`app/`)
1. **Priority Daily Command Center (`CommandScreen`):** สรุปภาพรวมพลังงานประจำวัน (Intake vs TDEE = BMR + NEAT + TEF + Active), โปรตีน, โซเดียม, น้ำดื่ม และคะแนนการนอน
2. **Gemini Camera Meal Analyzer (`AiSnapScreen`):** ถ่ายภาพหรือเลือกรูปอาหารส่งให้ Gemini API วิเคราะห์แคลอรีและสารอาหารอัตโนมัติ พร้อมคำนวณ Atwater 4-4-9
3. **Weekly Charts & Monthly Reel (`WeeklyMacronutrientChart`, `MonthlyReelExporter`):** กราฟสรุปรายสัปดาห์และการ์ดสรุปผลรายเดือน
4. **Bidirectional Health Connect Sync (`GoogleHealthSyncManager`):** อ่านพลังงานเผาผลาญจาก Health Connect และบันทึกมื้ออาหารกลับลงระบบ

### Desktop App (`desktop/`)
- **6 มุมมองหลัก:** `OverviewView`, `NutritionView`, `WorkoutView`, `BodycompView`, `SleepView`, `GymView`
- **Google Drive & Google Sheets (`2026_HealthHub`):** เชื่อมต่อ Google Sheet หลักในโฟลเดอร์ Google Drive `/HealthHub/` (แท็บ `DASHBOARD`, `NUTRITION`, `WORKOUT`, `BODYCOMP`, `SLEEP`, `GYM_CHECKLIST`) ตั้งค่า Spreadsheet ID/URL และ GAS Endpoint ได้ในหน้า **Settings** (`desktop/src/utils/constants.ts` ใช้ค่า Placeholder `YOUR_GOOGLE_SPREADSHEET_ID`)
- **1-Click Export & Backup:** รองรับ **Export Excel Workbook (`.xls` SpreadsheetML ครบ 6 แท็บ)**, **Export Multi-Tab CSV (`.csv` UTF-8 BOM)** และ **Export/Import JSON Backup (`healthhub_backup.json`)** ในหน้า Settings

---

## 🖥️ การใช้งานประจำวันบน PC (Desktop)

1. **เปิดใช้งานแอป Desktop ที่ Build ไว้แล้ว:**
   - รัน `desktop\release\win-unpacked\HealthHub Crystal.exe` (หาก Build แล้ว) หรือสร้าง Shortcut ผ่าน `desktop\Create-Desktop-Shortcut.bat`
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
# Desktop (TypeScript + Oxlint + Vitest + Vite Build)
cd desktop
npm run typecheck
npm run lint
npm test
npm run build
```

```powershell
# Android (กรณีใช้ Android Studio JBR บน Windows)
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
gradle :app:compileDebugKotlin --no-daemon
```

---

## 🔒 ความปลอดภัยและข้อมูลส่วนตัว (Privacy Notice)

- ไฟล์ `.env`, `.env.local`, `debug.keystore`, `local.properties`, `app/google-services.json`, `release-artifacts/` และ Build Outputs ถูกกันไว้ใน `.gitignore` แล้ว
- Android ใช้ `android:allowBackup="false"`, `network_security_config.xml` (บังคับ HTTPS เป็นค่าเริ่มต้น อนุญาต HTTP เฉพาะ `localhost` / `127.0.0.1` / `10.0.2.2`) และ Room Explicit `Migration` (ไม่ลบฐานข้อมูลเดิมเมื่ออัปเกรดเวอร์ชัน)
- ชุดข้อมูลเริ่มต้นใน [SeedData.kt](app/src/main/java/com/example/data/local/SeedData.kt) และค่า `YOUR_GOOGLE_SPREADSHEET_ID` ใน Repository เป็น **Dummy Data** ทั้งหมด — กรุณาใส่ Google Sheet URL และ `GEMINI_API_KEY` ของคุณเองใน `.env` หรือหน้า Settings ของแอปเมื่อใช้งานจริง
