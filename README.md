# HealthHub — Personal Metabolic, Running Curve & Medical Suite (v7.4.3)

![Release](https://img.shields.io/badge/Version-v7.4.3-FF6B2C?style=flat-square)
![Architecture](https://img.shields.io/badge/Architecture-Local--First%20%E2%80%A2%20Zero%20Server-0EA5E9?style=flat-square)
![Android](https://img.shields.io/badge/Android-8.0--16%20%E2%80%A2%20Jetpack%20Compose-3DDC84?style=flat-square)
![Desktop](https://img.shields.io/badge/Desktop-Windows%20Electron%20%2B%20React%2019-6366F1?style=flat-square)
![Privacy](https://img.shields.io/badge/Privacy-100%25%20User--Owned%20Data-F59E0B?style=flat-square)

**HealthHub** คือศูนย์บัญชาการสุขภาพ โภชนาการ การวิ่ง-เวท และข้อมูลการแพทย์แบบ **Local-First 100%** สำหรับ **Android (Jetpack Compose)** และ **Windows Desktop (Electron + React)** — ซิงค์ข้ามอุปกรณ์ตรงเข้า **Google Drive (`YYYY_HealthHub`)** และ **Health Connect** โดยไม่มีเซิร์ฟเวอร์กลาง ข้อมูลทุกอย่างเป็นของคุณ 100%

> **HealthHub** unifies daily energy balance (`BMR + NEAT + TEF + Active Burn`), Gemini AI meal photo scanning, zero-dependency `.fit`/`.tcx`/`.gpx` & Strava Workout Curve Intelligence, bidirectional Health Connect sync, offline 2-Sec Emergency ICE Card, and 2-way Google Drive (`YYYY_HealthHub` 14-tab workbook) sync across Android and Windows Desktop — with **$0 server cost** and zero third-party data lock-in.

---

## 📸 ภาพตัวอย่างหน้าจอจริง (Screenshots)

### 📱 Android — Gotoinc Dual-Theme Bento UI (Dark Charcoal & Light Pastel)
| Command Dashboard (Dark Charcoal) | Command Dashboard (Light Pastel) | 3-Ring Nutrition & Macros |
|---|---|---|
| <img src="docs/screenshots/android-gotoinc-dark.png" alt="Android Dark Bento Dashboard" width="260" /> | <img src="docs/screenshots/android-gotoinc-light.png" alt="Android Light Pastel Dashboard" width="260" /> | <img src="docs/screenshots/android-nutrition-rings.png" alt="Android 3-Ring Nutrition Tracker" width="260" /> |

### 💻 Windows Desktop — Overview, Workout Curve & 2-Sec ICE Medical Hub
| ภาพรวมพลังงาน & มาโคร 7 วัน | Workout Curve (.fit / .tcx / .gpx / Strava) | Medical Hub, ICE & Money Expense Outbox |
|---|---|---|
| ![Desktop Overview](docs/screenshots/desktop-overview.png) | ![Desktop Workout Curve](docs/screenshots/desktop-workout-curve.png) | ![Desktop Medical ICE](docs/screenshots/desktop-medical-ice.png) |

---

## ✨ จุดเด่นหลัก (Key Features)

- **🔥 Gotoinc Dual-Theme Bento & Gemini AI Meal Snap:** หน้าจอ Android โทน Charcoal Dark (`#121214`) และ Light Pastel (`#F7F8FA`) พร้อมคาร์ด KPI กราฟ Bezier, วงแหวน `Calories / Protein / Water` และ AI สแกนรูปอาหารแยกแคลอรี่-โปรตีน-โซเดียมแบบ 2 ภาษา (`TH / EN`)
- **📈 Zero-Dep Workout Curve Intelligence (`.fit` / `.tcx` / `.gpx` + Strava):** ตัวถอดรหัส binary `.fit` / XML `.tcx` / `.gpx` แบบ pure Kotlin + TypeScript (Parity 27/27 fixtures) พร้อม **Garmin `8-bit -> 16-bit` stride scaling**, กราฟ Pace/HR/Cadence/Altitude, **Cardiac Drift**, **Grade-Classified Splits**, **Cadence Decay**, **60s HR Recovery** และโค้ชวิเคราะห์ฟอร์มวิ่งทั้งโหมด Gemini AI และ Heuristic Offline
- **⌚ Smartwatch & Ecosystem Integration:** รองรับนำเข้าไฟล์วิ่งจาก Google Drive (`Health Sync Activities`), **Strava API v3**, **Health Connect** แบบ 2 ทิศทาง และ **Huawei Health Kit** พร้อมระบบ `Demo Mode` อัตโนมัติทันทีที่เปิดใช้งานครั้งแรก
- **🏥 Medical Hub, 2-Sec Offline ICE Card & `HUB_OUTBOX`:** รวมประวัติพบแพทย์ เคลมประกัน ยา วัคซีน ผลแล็บ และ **บัตรฉุกเฉิน 2 วินาทีแบบออฟไลน์** พร้อมคำนวณค่าใช้จ่ายสุทธิและส่ง `HUB_OUTBOX` เชื่อมต่อระบบบัญชีส่วนตัว
- **🔐 Electron `safeStorage` + 1-Pass Drive Config Sync:** เข้ารหัส OAuth & Gemini API Key ด้วย OS Credential Protection (`enc:v1:`) และสำรอง `healthhub-config.json` ไว้ใน Google Drive `appDataFolder` ส่วนตัวของคุณเพื่อ Restore ข้ามเครื่องอัตโนมัติ

---

## 🏗️ สถาปัตยกรรม Local-First (Zero Central Server)

```mermaid
flowchart LR
    subgraph Devices["📱💻 อุปกรณ์ของผู้ใช้ (Local-First 100%)"]
        AND["Android App (Compose Material 3)\nRoom SQLite v7 + Health Connect + HMS"]
        WIN["Windows Desktop (Electron + React 19)\nOS safeStorage (enc:v1) + Recharts"]
    end

    subgraph Cloud["☁️ บัญชีส่วนตัวของผู้ใช้ (Direct OAuth 2.0)"]
        GD["Google Drive & Sheets\n(YYYY_HealthHub 14 Tabs + appDataFolder)"]
        ST["Strava API v3\n(OAuth + Streams)"]
        AI["Gemini API (BYOK)\n(or Offline Heuristic Coach)"]
    end

    OTA["GitHub Releases OTA\n(.apk + portable .zip)"]

    AND <-->|"Direct Sheets/Drive API v4"| GD
    WIN <-->|"Direct Sheets/Drive API v4"| GD
    AND -.->|"Workout Streams"| ST
    WIN -.->|"Workout Streams"| ST
    AND -.->|"Direct BYOK / Offline"| AI
    WIN -.->|"Direct BYOK / Offline"| AI
    OTA -.->|"1-Tap Self Update"| AND
    OTA -.->|"Release Check"| WIN
```

---

## 🚀 เริ่มต้นใช้งานใน 3 ขั้นตอน (Quick Start)

1. **ดาวน์โหลดและเปิดใช้งานทันที (มาพร้อม Demo Data ในตัว):**
   - **Android (API 26–36):** ดาวน์โหลดไฟล์ `HealthHub-v*-android.apk` ล่าสุดจาก [GitHub Releases](https://github.com/pasitpattha-hue/HealthHub/releases/latest)
   - **Windows Desktop:** แตกไฟล์ `HealthHub-v*-pc-portable.zip` แล้วเปิดใช้งาน หรือรันโหมดพัฒนา `cd desktop && npm install && npm run desktop:dev` *(เปิดมาจะมีข้อมูลตัวอย่าง Demo Data ให้ลองเล่นทุกหน้าจอทันที)*
2. **เชื่อมต่อ Google Drive ส่วนตัว (`YYYY_HealthHub`):**
   - เข้า **ตั้งค่า (Settings)** → ใส่ Web/Android OAuth Client ID ของคุณแล้ว **เข้าสู่ระบบด้วย Gmail** — ระบบจะสร้างไฟล์ **`2026_HealthHub`** (14 แท็บ) ใน Google Drive ของคุณให้อัตโนมัติ พร้อม Sync ข้ามมือถือ ↔ คอม
3. **เปิด AI & Workout Curve (ไม่บังคับ):**
   - วาง **Gemini API Key** ของคุณเอง (BYOK) เพื่อเปิดกล้องสแกนอาหารและ AI โค้ชกราฟวิ่ง (หากไม่ใส่ ระบบยังมีโค้ช Heuristic Offline ให้ครบ)
   - โยนไฟล์ `.fit` / `.tcx` / `.gpx` จากนาฬิกา หรือเชื่อม **Strava / Health Sync** บน Google Drive ได้ทันที

---

## 📊 โครงสร้างข้อมูล 14 แท็บ (`YYYY_HealthHub` Workbook Schema)

| # | Sheet Tab | หน้าที่หลัก |
|---|---|---|
| 1 | `📊 DASHBOARD` | สรุปแคลอรี่รับเข้า/เผาผลาญรายวัน และ Target Progress |
| 2 | `🥗 NUTRITION` | บันทึกมื้ออาหาร มาโคร 6 ตัว โซเดียม และไมโครนิวเทรียนท์ |
| 3 | `🏃 WORKOUT` | Telemetry วิ่ง/เวท 20 คอลัมน์ (Pace, HR, Cadence, GCT, Power) |
| 4 | `⚖️ BODYCOMP` | น้ำหนัก %ไขมัน มวลกล้ามเนื้อ SMM และมุมกระดูกเชิงกราน APT |
| 5 | `😴 SLEEP` | คะแนนการนอน Deep/Light/REM Sleep, HRV, Resting HR และ SpO₂ |
| 6–7 | `💪 GYM_CHECKLIST` / `📅 WEEKLY_PLAN` | ตาราง Microcycle เวทเทรนนิ่ง น้ำหนักจริง และบันทึกเซ็ต/RPE |
| 8–11 | `🏥 MEDICAL_VISITS` / `💊 MEDICATIONS` / `💉 VACCINES` / `🧪 LAB_RESULTS` | ประวัติพบแพทย์ เคลมประกัน ยา วัคซีน และผลตรวจเลือด |
| 12 | `🆘 ICE_PROFILE` | บัตรข้อมูลฉุกเฉิน 2 วินาที (กรุ๊ปเลือด ประวัติแพ้ ผู้ติดต่อ ประกัน) |
| 13–14 | `🔗 HUB_OUTBOX` / `📅 UPCOMING_OBLIGATIONS` | Outbox ค่าใช้จ่ายสุขภาพ (ลดหย่อนภาษี) และแจ้งเตือนนัดแพทย์/วัคซีน |

---

<details>
<summary><strong>⚙️ สำหรับนักพัฒนา: Build, Verification & การตั้งค่า OAuth / OTA ส่วนตัว</strong></summary>

### Build & Test Commands
```powershell
# Desktop (Typecheck, Oxlint, 112+ Vitest tests incl. 27/27 Curve Parity, Production Vite Build)
cd desktop
npm ci
npm run typecheck && npm run lint && npm test && npm run build

# Android (Unit Tests + Robolectric + Release APK)
$env:JAVA_HOME = "<ANDROID_STUDIO_JBR_PATH>"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
.\gradlew.bat testDebugUnitTest assembleRelease
```

### Private OAuth & Environment Setup (Zero Secrets Committed)
- คัดลอก [`.env.example`](.env.example) เป็น `.env` (gitignored) หากต้องการฝังค่าเริ่มต้นใน build ส่วนตัว
- สร้าง **Google Cloud OAuth Client** (`External / Testing` + Test User เป็นอีเมลของคุณเอง ไม่ต้องผ่าน App Verification สำหรับใช้ส่วนตัว):
  - Scopes: `drive.appdata`, `drive.file`, `drive.readonly`, `spreadsheets`, `userinfo.email`, `userinfo.profile`
  - Desktop Redirect URI: `http://127.0.0.1:4183/oauth2callback`
- เอกสารสถาปัตยกรรมเชิงลึก: [`docs/ARCHITECTURE_CURVE_ENGINE.md`](docs/ARCHITECTURE_CURVE_ENGINE.md) และ [`docs/PROJECT_PLAN.md`](docs/PROJECT_PLAN.md)

</details>
