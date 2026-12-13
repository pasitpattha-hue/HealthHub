# UI/UX Specification: HealthHub Workout Curve Intelligence (`2026_HealthHub`)

- **Owner:** Role 3 — UX/UI Specialist
- **Inputs:**
  - `docs/PROJECT_PLAN.md` (Role 1 — Project Manager)
  - `docs/ARCHITECTURE_CURVE_ENGINE.md` (Role 2 — System Architect / Tech Lead; authoritative for `hh.curve.v1`, `ChartPoint`, badge thresholds, Drive states, `SettingsModal` rules, and `ACTIVITY_ERROR_MESSAGES_TH`)
  - Audited UI baseline `43cb909` (`main`, v7.1.0): `desktop/src/components/views/WorkoutView.tsx`, `chartTheme.ts`, `index.css`, `SettingsModal.tsx`, `App.tsx`; `app/src/main/java/com/example/ui/screens/InsightsScreen.kt`, `CommandHeroAndAnalyticsSection.kt`, `CrystalComponents.kt`, `Color.kt`, `Theme.kt`, `GeminiService.kt`
- **Status:** Approved at Human Approval Gate (2026-12-14). Locked for Role 4 implementation.
- **Applies to:** Phase 1B (Desktop Crystal UI & `SettingsModal`) and Phase 1C (Android Compose Crystal UI parity)

> Keywords: **MUST** = required for acceptance, **SHOULD** = strong default, **MAY** = optional.

---

## 1. Design Principles & Scope Guardrails

1. **Progressive Disclosure First:** `WorkoutView.tsx` must remain clean and familiar when no `.fit`/`.tcx` curve is loaded. The Curve Intelligence panel starts as a compact, single-row launcher above the existing 15-session chart and expands smoothly once the user clicks to open, drops a file, or syncs from Google Drive.
2. **Zero Regression on Existing Surfaces:**
   - Desktop keeps all 5 workout filter pills (`ทั้งหมด`, `วิ่ง / เทรล`, `Strength`, `Pilates / Yoga`, `อื่นๆ`), 5 KPI cards, the 15-session `ComposedChart`, and the 20-column workout table intact.
   - Android keeps the 7-day telemetry pulse, 3-tab selector (`Workout`, `Body`, `Sleep`), existing `WorkoutBiomechanicsTab` KPIs + 12-row list, `Copy 14-Day Context`, and all `CommandHeroAndAnalyticsSection` cards intact.
3. **Honest Telemetry Visualization:** Never interpolate across pauses or sensor dropouts (`connectNulls={false}` on Recharts; broken path segments on Android Compose `Canvas`). Always show non-`ok` `MetricStatus` reasons in plain language instead of showing misleading `0%` or `--`.
4. **Non-Medical Coaching Tone:** Every physiological metric (especially `60s HR Recovery`) and AI critique card uses performance/training language and includes a subtle non-medical note.
5. **Dual-Theme Desktop & Dark-Obsidian Android Parity:** Desktop supports both Light (`html:not(.dark)`) and Dark (`html.dark`) themes via `index.css` tokens; Android uses Dark Obsidian Crystal tokens from `Color.kt` and `CrystalComponents.kt`, with bilingual `tr(th, en)` support (`AppLanguage`).

---

## 2. User Journey & Interaction State Flow

```mermaid
flowchart TD
  Entry["WorkoutView (Desktop) / Insights Tab 0 (Android)"] --> Collapsed["Collapsed Launcher (default, no curve loaded)"]
  Collapsed -->|"Click 'Sync .fit/.tcx จาก Drive'"| AuthCheck{"Google access token valid?"}
  Collapsed -->|"Drop file / Click local picker"| LocalParse["Parse local .fit/.tcx/.gz"]
  Collapsed -->|"Click 'มีกราฟ' chip on matched row"| CacheCheck{"Cached curve exists?"}

  AuthCheck -->|"No token"| AuthPrompt["Inline Auth-Required State + Sign-in CTA"]
  AuthCheck -->|"Token present"| DriveList["Fetch Drive activity list (Health Sync Activities -> fallback whole Drive)"]
  DriveList -->|"401 expired"| ReAuth["Silent refresh / Re-auth once -> retry"]
  DriveList -->|"0 files"| EmptyFolder["Empty Folder State + Local Dropzone fallback"]
  DriveList -->|"Files found"| Picker["Recent Activity Picker (shows 'ค้นหาทั้งไดรฟ์' badge if fallback)"]
  Picker -->|"Select file"| CacheCheck

  CacheCheck -->|"Hit (summary + chart)"| RenderCurve["Render Multi-Series Chart + 3 Badges + Breakdowns"]
  CacheCheck -->|"Miss (or chart pruned)"| Download["Download alt=media (≤50MB, AbortController)"]
  Download --> LocalParse

  LocalParse -->|"ParseErrorCode"| ErrorBanner["Inline Error Banner (ACTIVITY_ERROR_MESSAGES_TH) + Retry"]
  LocalParse -->|"ok: true (may include warnings)"| Compute["buildCurveSummary + downsampleForChart"]
  Compute --> RenderCurve

  RenderCurve --> AiTrigger{"Cached critique exists?"}
  AiTrigger -->|"Yes"| ShowCritique["Render CurveCritique + Source Pill"]
  AiTrigger -->|"No / Click 'วิเคราะห์ใหม่'"| AiCall{"Gemini key + online?"}
  AiCall -->|"Yes"| Gemini["POST generateContent (x-goog-api-key header)"]
  AiCall -->|"No"| Offline["Offline Heuristic Critique ('ออฟไลน์')"]
  Gemini -->|"Valid JSON"| ShowCritique
  Gemini -->|"Invalid JSON"| OfflinePartial["Offline Heuristic ('ออฟไลน์ (AI ตอบไม่สมบูรณ์)')"]
  Gemini -->|"Error / Timeout"| Offline
```

---

## 3. Desktop UI Specification (`desktop/`)

### 3.1 Placement & Progressive Disclosure in `WorkoutView.tsx`

Vertical stack order inside `<section className="space-y-5">` of `WorkoutView.tsx`:

1. **Header + 5 Filter Pills** *(unchanged)*
2. **5 KPI Cards Grid (`grid-cols-2 lg:grid-cols-5`)** *(unchanged)*
3. **[NEW] `WorkoutCurvePanel`** — positioned **directly above** the 15-session `ComposedChart`.
   - **Default (Collapsed Launcher, no curve loaded):** compact `crystal-card crystal-card-emerald rounded-2xl px-4 py-3` bar (~60px height) showing title, subtitle, `"Sync .fit/.tcx จาก Drive"` primary button, `"เลือกไฟล์ในเครื่อง"` ghost button, and expand/collapse chevron. Also accepts drag-and-drop directly onto the collapsed bar (auto-expands on drag-over).
   - **Expanded (No Curve Loaded):** shows the Drive Activity Picker strip (if synced) + compact local Dropzone.
   - **Expanded (Curve Loaded):** shows the full Curve Intelligence workspace (Header & Source Switcher → Warning Strip if any → Synchronized Multi-Series Chart → 3 Behavioral Status Badges → Terrain & Splits Compact Breakdown → Gemini AI Coach Critique Panel), plus a `"ซ่อนแผงกราฟ"` / `"ล้างไฟล์"` control to return to collapsed mode.
4. **15-Session Distance & Elevation `ComposedChart`** *(unchanged)*
5. **20-Column Workout Table** *(unchanged structure; additive row chip only)*:
   - When a cached or listed Drive curve matches a `WorkoutEntry` row per `ARCHITECTURE_CURVE_ENGINE.md` §5.4 (`|startTime delta| ≤ 3 min` in `Asia/Bangkok` AND `|distance delta| ≤ 10%` or distance missing on either side), render an inline clickable chip beside the `ประเภท` pill:
     - Label: `มีกราฟ` (with tiny `Activity` icon, `px-2 py-0.5 rounded-full bg-emerald-500/15 text-emerald-300 border border-emerald-400/30 text-[10px] font-bold`).
     - Action: expands `WorkoutCurvePanel`, scrolls it smoothly into view, and loads/selects the matched curve (from cache or Drive download).
   - Unmatched curves still render normally in `WorkoutCurvePanel` without modifying any table row.

### 3.2 Desktop Wireframes (ASCII)

#### A. Collapsed Launcher State (Default)
```text
+----------------------------------------------------------------------------------+
| [Activity] Workout Curve Intelligence (.fit / .tcx)                              |
| วิเคราะห์กราฟเพซ หัวใจ รอบขา ความชัน และโค้ช AI จากไฟล์ Health Sync               |
|                     [ Sync .fit/.tcx จาก Drive ]  [ เลือกไฟล์ในเครื่อง ]   [ v ] |
+----------------------------------------------------------------------------------+
```

#### B. Expanded Curve Loaded State (Desktop ≥ 1024px)
```text
+----------------------------------------------------------------------------------+
| [Activity] Trail Run • 13 ธ.ค. 2026 06:12  [Drive] [14.21 km] [1:30:20] [+612m] |
| [เปลี่ยนไฟล์ / Sync Drive v]  [+ วางไฟล์ .fit/.tcx]              [ซ่อน]  [ล้าง] |
+----------------------------------------------------------------------------------+
| (Optional) [!] แจ้งเตือนข้อมูล: พบช่องว่างสัญญาณ HR (coverage 54%) • ตรวจพบหยุดพัก |
+----------------------------------------------------------------------------------+
| กราฟ Telemetry แบบซิงก์ (600 จุด)            [✓ ความชัน] [✓ HR] [✓ เพซ] [✓ รอบขา] |
| +------------------------------------------------------------------------------+ |
| | 200 bpm                                            * Peak 178 bpm   3:00 /km | |
| | 160 bpm   ~~~~~~/\~~~~    (gap)    ~~~~~/\~~~~                      6:00 /km | |
| | 120 bpm  /      \  /\             /    \     \                      9:00 /km | |
| |  Alt m  [shaded emerald/slate elevation area background]           15:00 /km | |
| |         0m       15m       30m       45m       60m       75m       90m       | |
| +------------------------------------------------------------------------------+ |
|                                                                                  |
| +------------------------+ +------------------------+ +------------------------+ |
| | CARDIAC DRIFT          | | CADENCE DECAY          | | 60s HR RECOVERY        | |
| | +6.4%      [ปานกลาง]   | | -4.2%    [ล้าเล็กน้อย] | | -21 bpm     [พอใช้]    | |
| | EF 21.35 -> 19.98      | | 172 -> 165 spm         | | Peak 178 -> 157 bpm    | |
| | (หากมี: [terrain])     | | [!] Downhill Overstride| | *ค่าเชิงพฤติกรรมฝึกซ้อม | |
| +------------------------+ +------------------------+ +------------------------+ |
|                                                                                  |
| +--------------------------------------+ +-------------------------------------+ |
| | สัดส่วนตามความชัน (Terrain Breakdown)  | | Splits รายกิโลเมตร (15 splits) [v]  | |
| | [Up 35%][Flat 40%][Down 25%]         | | [Positive Split]  [Late Fade]       | |
| | ขึ้นชัน >+3% | 8:12/km | 161bpm | 158 | | #1  1.0km  5:52  141bpm  172  +12m | |
| | ทางราบ ±3%  | 5:48/km | 148bpm | 171 | | #2  1.0km  5:58  146bpm  171  +18m | |
| | ลงชัน <-3%  | 5:35/km | 144bpm | 163 | | #3  1.0km  6:45  159bpm  164  +62m | |
| +--------------------------------------+ +-------------------------------------+ |
|                                                                                  |
| +------------------------------------------------------------------------------+ |
| | [Sparkles] AI Coach Curve Critique   [gemini-4-hydrogen]  [วิเคราะห์ใหม่]    | |
| | "คุมแรงช่วงแรกได้ดี แต่หัวใจเริ่มดีดช่วงขึ้นเขากิโลที่ 9-12 และก้าวขาลงเขายาวไป" | |
| | • การคุมเพซ (Pacing): ...                                                    | |
| | • แรงตามความชัน (Terrain): ...                                                | |
| | • ความล้า & ฟื้นตัว (Fatigue): ...                                            | |
| | คำแนะนำสำหรับซ้อมครั้งถัดไป:                                                   | |
| |   1. ...   2. ...   3. ...                                                   | |
| | หมายเหตุ: ข้อมูลเพื่อการวิเคราะห์การฝึกซ้อมเท่านั้น ไม่ใช่คำวินิจฉัยทางการแพทย์    | |
| +------------------------------------------------------------------------------+ |
+----------------------------------------------------------------------------------+
```

### 3.3 Drive Sync Bar, Recent Activity Picker & Local Dropzone

#### Drive Sync & Recent Activity Picker
- **Primary Button:** `Sync .fit/.tcx จาก Drive` (`crystal-btn-primary rounded-xl px-3.5 py-2 text-xs font-semibold inline-flex items-center gap-1.5`).
  - Idle icon: `CloudDownload` (from `lucide-react`); Loading icon: `RefreshCw` with `animate-spin`.
  - When `googleAuth.isSignedIn === false` (or `getActiveGoogleAccessToken() === null`): clicking opens the inline **Auth-Required Card** (see §3.8) with a direct `"เข้าสู่ระบบด้วย Gmail"` button wired to `App.tsx`'s existing `onGoogleSignIn` flow.
- **Picker Drawer / List (shown when ≥ 1 Drive file is listed):**
  - Header bar: `"ไฟล์จาก Google Drive (Health Sync Activities)"` (or custom folder name from Settings) + item count + `"รีเฟรช"` button.
  - **Whole-Drive Fallback Badge:** when `searchedWholeDrive === true`, display an amber pill next to the header:
    - Text: `ค้นหาทั้งไดรฟ์` (`bg-amber-400/15 text-amber-300 border border-amber-400/35 px-2 py-0.5 rounded-full text-[10px] font-bold`).
    - Tooltip / helper note: `"ไม่พบโฟลเดอร์ Health Sync Activities จึงค้นหาไฟล์ .fit/.tcx ทั้งไดรฟ์ (ตั้งค่าชื่อโฟลเดอร์ได้ใน Settings)"`.
  - **Activity Row Items** (scrollable list `max-h-56 overflow-y-auto divide-y` inside `crystal-well rounded-2xl`):
    - File name (truncated with full `title`), format pill (`FIT` sky / `TCX` violet + `.gz` micro-tag when `gzipped === true`), modified timestamp (formatted in `Asia/Bangkok`, e.g., `13 ธ.ค. 69 • 07:15`), human-readable size (`248 KB`; if `sizeBytes > 50 MB`, dim row, disable click, and show rose tag `>50 MB`), and `"แคชแล้ว"` emerald dot if present in `curveCache`.
    - Active selected file gets `bg-emerald-500/10 border-l-2 border-emerald-400`.
    - Switching files while a download is in progress cancels the prior request via `AbortController` immediately.
  - **Pagination:** if `nextPageToken !== null`, show a `"โหลดเพิ่มเติม"` ghost button at the bottom of the picker.

#### Local File Drag-and-Drop / Picker Dropzone
- **Dropzone surface:** `crystal-well rounded-2xl border-2 border-dashed border-slate-300 dark:border-slate-700 p-4 text-center transition`.
  - **Drag-over state:** `border-emerald-400 bg-emerald-500/10` with copy `"ปล่อยไฟล์เพื่อวิเคราะห์กราฟ (.fit, .tcx, .fit.gz, .tcx.gz)"`.
  - **Idle copy:** `"ลากไฟล์ .fit / .tcx จาก Health Sync หรือคลิกเลือกไฟล์ (สูงสุด 50 MB)"`.
  - **Hidden `<input type="file" accept=".fit,.tcx,.gz,.fit.gz,.tcx.gz" />`** triggered by clicking the dropzone or `"เลือกไฟล์ในเครื่อง"` button (`event.target.value = ''` after read so re-selecting the same file works).
  - When a curve is already loaded, the dropzone collapses into a compact `"วาง/เลือกไฟล์ .fit/.tcx ใหม่"` trigger button in the panel header (while the entire `WorkoutCurvePanel` container still listens for drag-over and shows a translucent drop overlay `"ปล่อยไฟล์เพื่อสลับดูกราฟนี้"`).

### 3.4 Synchronized Multi-Series Recharts Telemetry Overlay

#### Data & Theme Contract
- Input: memoized `ChartPoint[]` from `downsampleForChart(session, 600)` (≤ 600 points).
- Chart component: Recharts `<ComposedChart>` inside `<ResponsiveContainer width="100%" height={300}>` (or `h-[280px] sm:h-[320px]`) wrapped in `crystal-well rounded-2xl p-3`.
- Theme tokens imported from `desktop/src/components/chartTheme.ts`:
  - `CRYSTAL_TOOLTIP_STYLE`
  - `CRYSTAL_AXIS_TICK`
  - `CRYSTAL_GRID_STROKE` *(Note: in Light Mode, `rgba(255,255,255,0.06)` is nearly invisible on `#f8fafc`; Developer SHOULD use `CRYSTAL_GRID_STROKE` in dark mode and `'rgba(15, 23, 42, 0.08)'` in light mode.)*

#### Series Visual Tokens & Axes

| Series | `ChartPoint` key | Recharts Element | Stroke / Fill Token | Y-Axis | Formatting & Clipping Rules |
|---|---|---|---|---|---|
| **Elevation** | `alt` | `<Area>` (rendered first / behind lines) | Fill: vertical linearGradient `rgba(16, 185, 129, 0.22)` → `rgba(16, 185, 129, 0.02)`; Stroke: `#10B981` (1.25px, opacity 0.65) | `yAxisId="alt"` (hidden axis, domain `['dataMin - 15', 'dataMax + 25']`) | Shown in meters (`m`). Hidden automatically when `coverage.altitudePct < 1`. |
| **Heart Rate** | `hr` | `<Line>` (`type="monotone"`, `dot={false}`) | `#F43F5E` (Rose-500, `strokeWidth={2}`) | `yAxisId="hr"` (left, tick `#F43F5E`, unit `bpm`) | Domain `[Math.max(40, minHr - 10), maxHr + 10]`. `connectNulls={false}`. |
| **Pace** | `pace` | `<Line>` (`type="monotone"`, `dot={false}`) | `#38BDF8` (Sky-400 dark / `#0284C7` light, `strokeWidth={2}`) | `yAxisId="pace"` (right, **inverted `reversed={true}`** so faster pace is higher, tick `#38BDF8`) | Display value clipped at `15.0` min/km (`p != null ? Math.min(p, 15) : null`, never mutating `CurveSummary`). Tick formatter: `mm:ss`. `connectNulls={false}`. |
| **Cadence** | `cad` | `<Line>` (`type="monotone"`, `dot={false}`) | `#A78BFA` (Violet-400, `strokeWidth={1.6}`, `strokeDasharray="4 2"`) | `yAxisId="cad"` (hidden axis, domain `[Math.max(80, minCad - 15), maxCad + 15]`) | Shown in tooltip & legend; dashed stroke keeps visual separation from HR and Pace. `connectNulls={false}`. |

- **X-Axis:** `dataKey="t"` (moving seconds), formatted as `mm:ss` (or `h:mm:ss` for sessions ≥ 60 min). When `session.distM != null` and distance coverage ≥ 80%, the chart header shows `แกนเวลาเคลื่อนที่ (Moving Time) • ชี้จุดเพื่อดูระยะ km และช่วง Split`.
- **Peak HR Marker:** When `hrRecovery60s.peakHr !== null` and HR series is visible, render a Recharts `<ReferenceDot>` at the `ChartPoint` bucket matching `hrRecovery60s.peakAtSec` with `y={hrRecovery60s.peakHr}`, `r={5}`, `fill="#F43F5E"`, `stroke="#F8FAFC"`, `strokeWidth={2}`, and compact label `Peak ${peakHr}` (guaranteed to align because `downsampleForChart` preserves `peak` in that bucket per §4.9).
- **Series Toggle Pills (above chart, right-aligned):** 4 toggleable pill buttons (`ความชัน`, `หัวใจ (HR)`, `เพซ`, `รอบขา`). Default: all available series ON (any series with 0% coverage is shown disabled with `ไม่มีข้อมูล`). Must keep at least 1 series enabled or show a calm helper message `"เลือกอย่างน้อย 1 เส้นกราฟเพื่อแสดงผล"`.
- **Active Split Reference Lines (optional enhancement):** subtle vertical `<ReferenceLine>` markers at km/quarter boundaries (`stroke="rgba(148,163,184,0.16)"`, `strokeDasharray="2 4"`) when splits ≤ 25.

#### Synchronized Hover Tooltip Specification
Custom `<Tooltip content={<CurveChartTooltip ... />} />` styled with `CRYSTAL_TOOLTIP_STYLE` (**MUST** set explicit inline text colors `#F8FAFC` / `#CBD5E1` / `#94A3B8` inside the tooltip container so `index.css` Light Mode `main .text-white` overrides do not darken text inside the dark tooltip):

| Row | Value Format | Notes |
|---|---|---|
| **Header** | `เวลา 42:15 • กม. 6.84` | Omit `กม.` if `dKm === null` |
| **Context pill row** | `Split #7 (km)` or `Q3` + Grade chip: `ขึ้นชัน +6.4%` (rose/amber) / `ทางราบ +0.8%` (slate) / `ลงชัน -5.2%` (sky/emerald) | Matched by `dKm` (km splits) or `t` (quarter splits); omit grade chip if `grade === null` |
| **Heart Rate** | `หัวใจ: 164 bpm` (dot `#F43F5E`) | Shows `— (สัญญาณขาด)` if `hr === null` |
| **Pace** | `เพซ: 6:12 /km` (dot `#38BDF8`) | If raw pace > 15 min/km, show `>15:00 /km`; if `null`, `—` |
| **Cadence** | `รอบขา: 168 spm` (dot `#A78BFA`) | Cycling shows `rpm`; if `null`, `—` |
| **Altitude** | `ความสูง: 342 m` (dot `#10B981`) | Omit or `—` if `alt === null` |

### 3.5 Behavioral Status Badges & Compact Breakdowns

All thresholds strictly mirror `ARCHITECTURE_CURVE_ENGINE.md` §4.

#### A. 3-Column Behavioral Status Badges (`grid-cols-1 md:grid-cols-3 gap-3.5 tabular-nums`)

| Metric Card | Value Display | Status Thresholds & Pill Style | Secondary Context / Caveats | Non-`ok` `MetricStatus` Thai Display |
|---|---|---|---|---|
| **1. Cardiac Drift %** (`cardiacDrift`) | `pct != null ? "${pct > 0 ? '+' : ''}${pct.toFixed(1)}%" : "—"` | • `< 5%`: `คุมได้ดี` (Emerald: `bg-emerald-500/15 text-emerald-300 border-emerald-400/30`, icon `CheckCircle2`)<br>• `5–10%`: `ปานกลาง` (Amber: `bg-amber-400/15 text-amber-300 border-amber-400/35`, icon `AlertTriangle`)<br>• `> 10%`: `ดริฟต์สูง` (Rose: `bg-rose-500/15 text-rose-300 border-rose-400/35`, icon `AlertOctagon`) | • Subline: `EF ${ef1} → ${ef2}` (when `ok`)<br>• Negative `pct`: subline notes `"หัวใจคงที่/ลดลงเทียบความเร็ว"`<br>• **When `terrainConfounded === true`**: show mandatory amber caveat pill `terrain` (`bg-amber-400/15 text-amber-300 border-amber-400/35`) + helper text `"ความชันครึ่งแรก/หลังต่างกัน >50m อาจมีผลต่อค่าดริฟต์"` | • `too_short`: `"เซสชันสั้นกว่า 20 นาทีหลังวอร์มอัพ"`<br>• `insufficient_hr`: `"ข้อมูลหัวใจไม่ครบ (ต้อง ≥60%)"`<br>• `insufficient_speed`: `"ไม่มีข้อมูลความเร็วเพียงพอ"`<br>• `zero_baseline`: `"ค่าฐานครึ่งแรกคำนวณไม่ได้"` |
| **2. Cadence Decay %** (`cadenceDecay`) | `pct != null ? "${pct.toFixed(1)}%" : "—"` *(positive = cadence dropped)* | • `≤ 3%`: `รอบขาคงที่` (Emerald, `CheckCircle2`)<br>• `> 3% ถึง 7%`: `ล้าเล็กน้อย` (Amber, `AlertTriangle`)<br>• `> 7%`: `รอบขาตกชัด` (Rose, `AlertOctagon`) | • Subline: `20% แรก ${first20} → 20% ท้าย ${last20} spm` (or `rpm` for cycling)<br>• **When `overstride.flag === true`**: render inline amber/rose warning pill `Downhill Overstride` + subline `"ลงเขารอบขา ${downCad} vs ทางราบ ${flatCad} spm • ก้าว ${downStrideM}m vs ${flatStrideM}m"` | • `too_short`: `"เซสชันสั้นกว่า 10 นาที"`<br>• `insufficient_cadence`: `"ข้อมูลรอบขาไม่ครบใน 20% แรก/ท้าย"` |
| **3. 60s HR Recovery** (`hrRecovery60s`) | `dropBpm != null ? "${dropBpm >= 0 ? '-' : '+'}${Math.abs(dropBpm)} bpm" : "—"` | • `≥ 25 bpm`: `ฟื้นตัวดี` (Emerald, `CheckCircle2`)<br>• `12–24 bpm`: `พอใช้` (Amber, `AlertTriangle`)<br>• `< 12 bpm`: `ลดลงน้อย` (Rose, `AlertOctagon`) | • Subline: `Peak ${peakHr} → หลัง 60 วิ ${hrAt60} bpm`<br>• **When `flags` contains `peak_near_end`**: show sky/amber pill `พีคใกล้จบ` + note `"จุด HR สูงสุดอยู่ช่วงท้าย (<2 นาทีก่อนจบ)"`<br>• **When `dropBpm < 12` and `status === 'ok'`**: subline notes `"มักเกิดจากการยังออกแรงต่อเนื่องหลังพีค"`<br>• **Mandatory micro-footer:** `"ค่าเชิงพฤติกรรมฝึกซ้อม ไม่ใช่เกณฑ์วินิจฉัยทางการแพทย์"` | • `insufficient_post_peak`: `"เหลือข้อมูลหลังพีค ${postPeakSec} วิ (ต้อง ≥60 วิ)"`<br>• `insufficient_hr`: `"ข้อมูลหัวใจไม่เพียงพอ"` |

> **Threshold boundary consistency:**
> - `cardiacDrift`: `< 5.0` good, `5.0..10.0` inclusive moderate, `> 10.0` high.
> - `cadenceDecay`: `<= 3.0` stable, `> 3.0 && <= 7.0` mild, `> 7.0` notable.
> - `hrRecovery60s`: `>= 25` good, `12..24` inclusive fair, `< 12` low.

#### B. Compact Terrain Breakdown (`terrain`)
- Container: `crystal-well rounded-2xl p-4 space-y-3`.
- When `terrain.status === 'ok'`:
  - **Proportional Horizontal Stacked Bar** (height `8px`, `rounded-full overflow-hidden flex`):
    - `Uphill (> +3%)`: `#F43F5E` (Rose)
    - `Flat (-3%..+3%)`: `#38BDF8` (Sky)
    - `Downhill (< -3%)`: `#10B981` (Emerald)
  - **Compact 3-Row Table** (`tabular-nums text-xs`): columns `ช่วงความชัน`, `เวลา (%)`, `เพซ`, `HR`, `รอบขา`, `ความชันเฉลี่ย`.
  - If a bucket is `null` (duration `< 30s`), show muted row: `"< 30 วินาที (ข้อมูลไม่พอประเมิน)"`.
- When `terrain.status !== 'ok'` (`no_altitude` or `no_distance`):
  - Show calm empty state inside the well: `"ไม่มีข้อมูลความสูง/ระยะทางเพียงพอสำหรับแยกช่วงความชัน (ต้อง ≥60%)"`.

#### C. Compact Splits Summary (`splits`)
- Container: `crystal-well rounded-2xl p-4 space-y-2.5`.
- Header: `Splits รายกิโลเมตร (${splits.length})` when `kind === 'km'`, or `Splits 4 ช่วงเวลา (Quarter Fallback)` when `kind === 'quarter'`.
- Inline behavior chips from `summary.flags`:
  - `positive_split` → Amber chip `Positive Split (ครึ่งหลังช้าลง)`
  - `negative_split` → Emerald chip `Negative Split (ครึ่งหลังเร็วขึ้น)`
  - `late_fade` → Rose chip `Late Fade (กม.ท้ายช้าลง >8%)`
- Scrollable compact table (`max-h-52 overflow-y-auto crystal-table text-xs tabular-nums`):
  - Columns: `#`, `ระยะ`, `เวลา`, `เพซ`, `HR`, `รอบขา`, `D+ / D-`, `เกรด %`.
  - When `split.partial === true`, append muted tag `ไม่เต็มกม.` beside `#`.
  - If `splits.length > 10`, show first 6 rows by default with a `"แสดงครบทั้ง ${splits.length} splits"` expand toggle to avoid excessive page height.

### 3.6 Gemini AI Coach Curve Critique Panel

- Container: `crystal-card crystal-card-violet rounded-2xl p-4 space-y-3`.
- **Header Row:**
  - Left: `Sparkles` icon (violet) + `"AI Coach วิเคราะห์กราฟการออกกำลังกาย"`.
  - Right:
    - **Source Pill (mandatory):**
      - `source === 'gemini'` → Emerald/Violet pill showing exact `critique.model` (e.g. `gemini-4-hydrogen` or `gemini-3-flash-preview`).
      - `source === 'offline'` (normal offline/no-key/error) → Slate pill `ออฟไลน์`.
      - `source === 'offline'` (invalid/incomplete AI JSON fallback per §6.1) → Amber pill `ออฟไลน์ (AI ตอบไม่สมบูรณ์)`.
    - **Action Button:** `"วิเคราะห์ใหม่"` (`crystal-btn-ghost rounded-xl px-3 py-1.5 text-xs font-semibold inline-flex items-center gap-1.5`) — invalidates cached critique for the current curve and re-runs Gemini/heuristic. Disabled with spinner while generating.
- **Body Layout:**
  - **Headline Callout:** `critique.headlineTh` in `text-sm font-bold text-white` inside a subtle `bg-violet-500/10 border border-violet-400/25 rounded-xl px-3.5 py-2.5`.
  - **3 Structured Insight Blocks** (`grid-cols-1 md:grid-cols-3 gap-2.5`):
    1. `การคุมเพซ (Pacing)` → `critique.pacingTh`
    2. `แรงตามความชัน (Terrain)` → `critique.terrainTh`
    3. `ความล้า & ฟื้นตัว (Fatigue)` → `critique.fatigueTh`
  - **Actionable Recommendations (`1..3` items):** numbered list (`1.`, `2.`, `3.`) from `critique.recommendationsTh`.
  - **Footer Row:**
    - Left: `"หมายเหตุ: วิเคราะห์จากสรุปพฤติกรรมกราฟ (ไม่ส่งพิกัด GPS หรือชื่อไฟล์) เพื่อการฝึกซ้อมเท่านั้น ไม่ใช่คำแนะนำทางการแพทย์"`.
    - Right (only when no Gemini API key is saved): subtle link button `"ตั้งค่า Gemini API Key"` that opens `SettingsModal` scrolled to the Gemini section.

### 3.7 `SettingsModal.tsx` Additions

Add a new section card **directly below** the Gmail OAuth card (and above the Template / Sheet ID inputs) inside `SettingsModal.tsx`:

```text
+----------------------------------------------------------------------+
| [Sparkles] AI Coach (Gemini) & Health Sync Drive                     |
|                                               [บันทึกคีย์แล้ว ••••8F2A]|
+----------------------------------------------------------------------+
| Gemini API Key (เก็บเฉพาะในเครื่องนี้ผ่าน localStorage เท่านั้น)         |
| [ •••••••••••••••••••••••••••••••• ]  [ บันทึกคีย์ ] [ ทดสอบ ] [ ลบ ] |
| สถานะทดสอบ: ✓ เชื่อมต่อสำเร็จ • gemini-4-hydrogen (1,240 ms)          |
|                                                                      |
| โมเดล Gemini สำหรับวิเคราะห์กราฟ                                       |
| [ Gemini 4 Hydrogen — แนะนำ (เร็ว & ฉลาดสุด ~1.3s)              v ] |
|                                                                      |
| โฟลเดอร์ Health Sync บน Google Drive (ไม่บังคับ)                       |
| [ Health Sync Activities                                         ]   |
| หากไม่พบโฟลเดอร์นี้ ระบบจะค้นหาไฟล์ .fit/.tcx ทั้งไดรฟ์อัตโนมัติ        |
+----------------------------------------------------------------------+
```

**Strict Specifications for `SettingsModal.tsx`:**
1. **API Key Input:**
   - `<input id="settingGeminiApiKey" type="password" autoComplete="off" spellCheck={false} />` styled with `crystal-input rounded-xl px-3 py-2 text-xs font-mono`.
   - Placeholder when no key saved: `"วาง Gemini API Key (AIza...) — ไม่บังคับ (มีโหมดออฟไลน์)"`.
   - Placeholder when key is already saved: `"บันทึกไว้แล้ว (••••${last4}) — พิมพ์คีย์ใหม่เพื่อแทนที่"`.
   - **NEVER** pre-populate the raw saved key into the input `value` or render more than the last 4 characters anywhere in the DOM.
   - **Buttons:**
     - `"บันทึกคีย์"` (`crystal-btn-primary`): saves to `localStorage['healthhub_gemini_api_key_v1']`, clears the input field immediately, updates masked last-4 pill, and triggers `onToast('บันทึก Gemini API Key ในเครื่องนี้แล้ว', 'success')`.
     - `"ทดสอบการเชื่อมต่อ"` (`crystal-btn-ghost`, disabled when no key is typed or saved): calls `testGeminiConnection()` (using header `x-goog-api-key`, never URL query) and shows inline emerald success (`เชื่อมต่อสำเร็จ • {model} ({ms}ms)`) or rose error.
     - `"ลบคีย์"` (`crystal-btn-ghost text-rose-300`, shown/enabled only when a key is saved): removes `localStorage['healthhub_gemini_api_key_v1']` immediately and shows toast `"ลบ Gemini API Key แล้ว (กลับไปใช้โหมดออฟไลน์)"`.
2. **Model Selector (`localStorage['healthhub_gemini_model_v1']`):**
   - `<select>` (or radio pill cards) mirroring `GeminiService.SUPPORTED_MODELS` from Android:
     - `gemini-4-hydrogen` — Gemini 4 Hydrogen (`แนะนำ`)
     - `gemini-3-flash-preview` — Gemini 3 Flash Preview (`เสถียร`)
     - `gemini-3.1-flash-lite` — Gemini 3.1 Flash Lite (`ประหยัด`)
     - `gemini-3.8-flash` — Gemini 3.8 Flash (`Legacy`)
   - Saves immediately on change (or on Settings save). Note: see §7 Open Question #1 regarding default model alignment (`gemini-3-flash-preview` in Architecture §6.1 vs `gemini-4-hydrogen` in `GeminiService.kt`).
3. **Health Sync Drive Folder Name Override:**
   - `<input id="settingHealthSyncFolder" type="text" placeholder="Health Sync Activities" />` (default `"Health Sync Activities"`).
   - Clearing/saving a new name invalidates the cached folder ID (`localStorage['healthhub_hs_activity_folder_v1']`) so the next Drive sync re-resolves the folder.
4. **Secret Hygiene Guardrail:**
   - Helper caption explicitly informs the user: `"คีย์ถูกเก็บใน localStorage ของเครื่องนี้เท่านั้น ไม่ถูกส่งไป Google Drive, ไม่รวมใน JSON Backup และไม่เขียนลง healthhub-local.json"`.

### 3.8 Desktop Edge-Case & Interaction State Matrix

| State | Visual Treatment | Exact Copy (Thai) / Source | User Action Available |
|---|---|---|---|
| **Collapsed / Empty** | Single-row `crystal-card crystal-card-emerald` bar above 15-session chart | `"Workout Curve Intelligence (.fit / .tcx)"` | Sync Drive / Pick local file / Drop file / Expand |
| **Drag-Over** | Dashed border turns `#34D399`, subtle emerald tint overlay | `"ปล่อยไฟล์เพื่อวิเคราะห์กราฟ (.fit, .tcx, .fit.gz, .tcx.gz)"` | Drop file |
| **Auth Required** (`token === null`) | `crystal-well border-amber-400/30` banner inside panel | `ACTIVITY_ERROR_MESSAGES_TH['auth-required']`: `"กรุณาเข้าสู่ระบบ Gmail เพื่อดึงไฟล์จาก Google Drive"` | `"เข้าสู่ระบบด้วย Gmail"` button + local dropzone remains usable |
| **401 Token Expired** | Inline amber banner after single auto-refresh/re-auth fails | `ACTIVITY_ERROR_MESSAGES_TH['auth-expired']`: `"สิทธิ์เข้าถึง Google หมดอายุ กรุณาเข้าสู่ระบบใหม่"` | `"เข้าสู่ระบบใหม่"` button |
| **403 `insufficientPermissions`** | Inline amber banner | `"บัญชี Gmail นี้ยังไม่ได้อนุญาตสิทธิ์อ่าน Google Drive กรุณาเข้าสู่ระบบใหม่"` | `"เข้าสู่ระบบใหม่"` button |
| **Empty Drive Folder** | Calm `crystal-well` empty state with folder icon | `ACTIVITY_ERROR_MESSAGES_TH['empty-folder']`: `"ไม่พบไฟล์ .fit/.tcx ในโฟลเดอร์ Health Sync Activities"` | `"ตั้งค่าชื่อโฟลเดอร์"` (opens Settings) / `"เลือกไฟล์ในเครื่อง"` |
| **Loading — Listing Drive** | 3 skeleton rows (`animate-pulse`) + spinning `RefreshCw` | `"กำลังค้นหาไฟล์ .fit/.tcx บน Google Drive..."` | Cancel / Wait |
| **Loading — Downloading / Parsing** | Indeterminate progress bar inside chart well (`h-[280px]` skeleton placeholder) | `"กำลังดาวน์โหลด {fileName}..."` → `"กำลังประมวลผลข้อมูลรายวินาที..."` (Web Worker for > 5 MB) | Switch to another file (triggers `AbortController`) |
| **Loading — AI Critique** | 3 shimmer lines inside `crystal-card-violet` while chart & badges are ALREADY interactive | `"AI Coach กำลังวิเคราะห์พฤติกรรมกราฟ..."` | Chart & badges stay usable immediately |
| **Parse / Size / Format Errors** | Inline rose banner (`bg-rose-500/10 border border-rose-400/35 text-rose-200 rounded-xl p-3`) with `AlertCircle` icon | Must use exact `ACTIVITY_ERROR_MESSAGES_TH` map:<br>• `EMPTY_FILE`: `ไฟล์ว่างเปล่า ไม่มีข้อมูลการออกกำลังกาย`<br>• `TOO_LARGE`: `ไฟล์ใหญ่เกิน 50 MB`<br>• `UNSUPPORTED_FORMAT`: `รองรับเฉพาะไฟล์ .fit และ .tcx`<br>• `CORRUPT_HEADER`: `ไฟล์ .fit เสียหาย อ่านส่วนหัวไม่ได้`<br>• `XML_INVALID`: `ไฟล์ .tcx ไม่ใช่ XML ที่ถูกต้อง`<br>• `NO_RECORDS`: `ไม่พบข้อมูลรายวินาทีที่ใช้งานได้ในไฟล์นี้`<br>• `GZIP_FAILED`: `แตกไฟล์ .gz ไม่สำเร็จ` | Dismiss / Pick another file / Retry |
| **Non-Fatal Warnings** (`warnings` & `flags`) | Collapsible compact amber chip strip below panel header (never blocks rendering) | • `CRC_MISMATCH`: `"ค่า CRC ไม่ตรง (อ่านข้อมูลที่กู้ได้)"`<br>• `TRUNCATED`: `"ไฟล์ไม่สมบูรณ์ (แสดงข้อมูลเท่าที่อ่านได้)"`<br>• `CHAINED_FIT_IGNORED`: `"อ่านเฉพาะเซสชันแรกในไฟล์ FIT"`<br>• `CADENCE_DOUBLED`: `"ปรับรอบขาเป็น 2 ข้างอัตโนมัติ"`<br>• `SPEED_DERIVED_FROM_DISTANCE`: `"คำนวณความเร็วจากระยะทาง"`<br>• `DISTANCE_DERIVED_FROM_SPEED`: `"ประมาณระยะทางจากความเร็ว"`<br>• `OUT_OF_RANGE_VALUES_DROPPED`: `"ตัดค่าผิดปกติบางจุดออก"`<br>• `hr_dropout` / `cadence_dropout` / `gps_dropout`: `"สัญญาณ HR/รอบขา/GPS ขาดหายบางช่วง (<60%)"`<br>• `indoor`: `"โหมดในร่ม (ไม่มีพิกัด GPS)"` | Click to expand detail tooltip |
| **Offline / Fallback AI** | Normal `CurveCritique` layout; source pill switches cleanly without error alarm | Pill: `"ออฟไลน์"` or `"ออฟไลน์ (AI ตอบไม่สมบูรณ์)"` | `"วิเคราะห์ใหม่"` / `"ตั้งค่า Gemini API Key"` |

---

## 4. Android Phase 1C UI Specification (`app/`)

### 4.1 Design System & Token Mapping (`Color.kt` & `CrystalComponents.kt`)

| UI Role | Component / Modifier | Exact `Color.kt` Token | Typography (`Theme.kt`) |
|---|---|---|---|
| Section Container | `CrystalCard(cornerRadius = 22.dp, accentGlow = ...)` | `SmokedCrystal` (`#F20F172A`), `SpecularBorder` (`#FF1E293B`) | — |
| Chart / List Well | `CrystalSurfaceWell(cornerRadius = 18.dp)` | `CrystalGlassWell` (`#EB020617`), `CrystalDivider` (`#FF1E293B`) | — |
| Section Header | `CrystalSectionHeader(title, subtitle, icon, accentColor)` | `TextPrimary` (`#F8FAFC`), `TextSecondary` (`#94A3B8`) | `ChillaxRoundedDisplayFamily` 14sp Bold / `OutfitBodyFamily` 11sp |
| Primary Action | `CrystalButton(isPrimary = true)` | `CrystalIceLight` → `CrystalIce` (`#34D399` → `#10B981`), `TextOnCrystal` | `ChillaxRoundedDisplayFamily` 13sp Bold |
| Status / Source Pill | `CrystalPill(text, accentColor)` | Good: `EmeraldMist` (`#34D399`)<br>Moderate/Warn: `WarmChampagne` (`#F59E0B`)<br>High/Alert: `SoftCoralRose` (`#F43F5E`)<br>AI/Cadence: `CrystalViolet` (`#8B5CF6`)<br>Pace/Drive: `CrystalTeal` (`#14B8A6`) | `ChillaxRoundedDisplayFamily` 10–11sp Bold |
| Metric Value | `Text(...)` | `TextPrimary` or semantic accent | `ChillaxRoundedDisplayFamily` 18–20sp Bold |
| Metric Label / Subtext | `Text(...)` | `TextSecondary` (`#94A3B8`) / `TextTertiary` (`#64748B`) | `OutfitBodyFamily` 10–11sp |

### 4.2 Placement in `InsightsScreen.kt` (Tab 0: `WorkoutBiomechanicsTab`)

Inside `WorkoutBiomechanicsTab` (`Column(verticalArrangement = Arrangement.spacedBy(10.dp))`):
1. Existing `CrystalSectionHeader` (`วิ่งเทรล & ชีวกลศาสตร์` / `Trail & Running Biomechanics`) *(unchanged)*
2. Existing 3 `InsightMiniStat` cards (`Total Dist`, `Elev Gain`, `Active Burn`) *(unchanged)*
3. **[NEW] `WorkoutCurveLabCard`** (`CrystalCard`, collapsed to a compact sync card when no curve is loaded; expanded when a curve is selected or cached):
   - **Action Bar:** `CrystalButton` `"ซิงค์ .fit/.tcx จาก Drive"` / `"Sync .fit/.tcx from Drive"` + compact activity selector chip row (`LazyRow` of recent Drive files, showing `"ค้นหาทั้งไดรฟ์"` / `"Whole Drive"` `CrystalPill` when `searchedWholeDrive == true`).
   - **Lightweight Compose `Canvas` Multi-Series Chart** (`height = 190.dp` inside `CrystalSurfaceWell`):
     - Input: ≤ 300 `ChartPoint`s (`CURVE_CONSTANTS.CHART_MAX_POINTS_ANDROID`).
     - Draws:
       1. Subtle horizontal gridlines (`CrystalDivider.copy(alpha = 0.6f)`).
       2. Elevation filled `Path` (`EmeraldMist.copy(alpha = 0.18f)` fill + `EmeraldMist.copy(alpha = 0.6f)` stroke, 1.2.dp).
       3. HR `Path` (`SoftCoralRose`, 2.dp), Pace `Path` inverted & clipped ≤ 15 min/km (`CrystalTeal`, 2.dp), Cadence `Path` (`CrystalViolet`, 1.5.dp, dashed `PathEffect.dashPathEffect`).
       4. **Gap honesty:** start a new `moveTo` after any `null` sample so gaps never bridge across pauses/dropouts.
       5. **Peak HR marker:** filled circle (`SoftCoralRose`, radius 4.5.dp) with white inner ring at `peakAtSec`/`peakHr`.
     - **Interactive Scrub (lightweight):** `pointerInput(Unit) { detectTapGestures / detectHorizontalDragGestures }` selects the nearest `ChartPoint` index, draws a vertical hairline (`TextSecondary.copy(alpha = 0.5f)`), and updates a single compact 1-line readout bar directly above the `Canvas`:
       - Example: `42:15 • 6.8km • +6.4% • HR 164 • 6:12/km • 168 spm • 342m`.
     - **Series Toggle Chips:** compact `Row` of 4 toggle chips (`Elev`, `HR`, `Pace`, `Cad`) below the Canvas.
   - **3 Behavioral Status Mini-Cards** (`Row(horizontalArrangement = Arrangement.spacedBy(8.dp))` using `CrystalSurfaceWell(modifier = Modifier.weight(1f))`):
     - `Drift` (`+6.4%` + `CrystalPill` + `terrain` micro-tag if `terrainConfounded`)
     - `Cadence` (`-4.2%` + `CrystalPill` + `Overstride` micro-tag if `overstride.flag`)
     - `HRR 60s` (`-21 bpm` + `CrystalPill` + `Peak near end` micro-tag if `peak_near_end`)
     - Below the 3 cards: compact non-medical note (`OutfitBodyFamily`, 10sp, `TextTertiary`).
   - **Compact Terrain & Splits Well:**
     - Segmented 3-color terrain bar (`Up / Flat / Down` proportional width) + compact 3-line summary (`Up`, `Flat`, `Down` pace & HR).
     - Collapsible `"Splits (${splits.size})"` toggle showing top 4 splits (`#1..#4` or `Q1..Q4`) with `"ดูทั้งหมด"` / `"Show all"` toggle and `Positive/Negative Split` pill.
   - **AI Coach Curve Critique Card** (`CrystalCard(accentGlow = CrystalViolet, cornerRadius = 20.dp)`):
     - Header: `tr("โค้ช AI วิเคราะห์กราฟ", "AI Curve Coach")` + source `CrystalPill` (model name or `tr("ออฟไลน์", "Offline")`) + `"วิเคราะห์ใหม่"` / `"Retry"` compact pill button.
     - `headlineTh` bold callout, 3 concise sections (`Pacing`, `Terrain`, `Fatigue`), and 1–3 numbered recommendations.
4. Existing `CrystalSurfaceWell` 12-workout list *(unchanged, plus optional `CrystalPill(text = tr("มีกราฟ", "Curve"), accentColor = CrystalIceLight)` on rows matching a cached/listed Drive curve per §5.4)*.

### 4.3 Optional Compact Entry in `CommandHeroAndAnalyticsSection.kt`

Modeled directly after `MedicalQuickAccessBanner` (`cornerRadius = 20.dp`, single horizontal row `padding(horizontal = 16.dp, vertical = 12.dp)`):
- **Composable name:** `WorkoutCurveQuickBanner(latestSummary: CurveSummary?, onOpenWorkoutCurve: () -> Unit)`
- **Visibility:** shown only when `latestSummary != null` (so the main dashboard stays uncluttered until a curve has been synced/cached).
- **Content:**
  - Title: `tr("📈 วิเคราะห์กราฟวิ่งล่าสุด", "📈 Latest Workout Curve")`
  - Subtitle: e.g. `Drift +6.4% • Cad -4.2% • HRR -21 bpm` (respecting `null` → `—`)
  - Trailing: `CrystalPill(text = tr("ดูกราฟ", "Inspect"), accentColor = CrystalIce)`
  - Tap navigates to Insights Tab 0 (`WorkoutBiomechanicsTab`) with that curve pre-expanded.

### 4.4 Android Wireframe (390dp Portrait — Insights Tab 0)

```text
+------------------------------------------+
| [Run] วิ่งเทรล & ชีวกลศาสตร์               |
| [Dist 42.5km] [Elev +1420m] [Burn 3210]  |
+------------------------------------------+
| +--------------------------------------+ |
| | [Graph] กราฟวิ่งเชิงลึก (.fit/.tcx)   | |
| | [  ซิงค์ .fit/.tcx จาก Drive        ] | |
| | (ไฟล์ล่าสุด) [13Dec_Trail.fit*] [Whole]| |
| |                                      | |
| | 42:15 • 6.8km • +6.4% • HR164 • 6:12 | |
| | +----------------------------------+ | |
| | |     /\  *178        /\           | | |
| | |  ~~/  \~~~ (gap) ~~/  \~~        | | |
| | | [Elev filled area]               | | |
| | +----------------------------------+ | |
| | [✓Elev] [✓HR] [✓Pace] [✓Cad]         | |
| |                                      | |
| | [Drift +6.4%] [Cad -4.2%] [HRR -21]  | |
| | [ปานกลาง]     [ล้าเล็กน้อย] [พอใช้]    | |
| | *ไม่ใช่คำวินิจฉัยทางการแพทย์           | |
| |                                      | |
| | Terrain [===Up===|===Flat===|==Dn==] | |
| | Splits (15 km) [Positive Split]  [v] | |
| +--------------------------------------+ |
| +--------------------------------------+ |
| | [Sparkles] โค้ช AI วิเคราะห์กราฟ       | |
| | [gemini-4-hydrogen]     [วิเคราะห์ใหม่]| |
| | "คุมแรงช่วงแรกได้ดี แต่..."            | |
| | • Pacing: ... • Terrain: ...         | |
| | 1. ...  2. ...  3. ...               | |
| +--------------------------------------+ |
| +--------------------------------------+ |
| | 13/12 • Trail Run  [มีกราฟ] [680kcal]| |
| | 14.21 km • 90m • D+612m • HR 152     | |
| +--------------------------------------+ |
+------------------------------------------+
```

### 4.5 Android Bilingual Copy Table (`tr(th, en)`)

| Key / Element | Thai (`AppLanguage.TH`) | English (`AppLanguage.EN`) |
|---|---|---|
| Panel Title | `กราฟวิ่งเชิงลึก (.fit / .tcx)` | `Workout Curve Intelligence (.fit / .tcx)` |
| Drive Sync Button | `ซิงค์ .fit/.tcx จาก Drive` | `Sync .fit/.tcx from Drive` |
| Whole-Drive Pill | `ค้นหาทั้งไดรฟ์` | `Whole Drive` |
| Matched Row Pill | `มีกราฟ` | `Curve` |
| Cardiac Drift Label | `Cardiac Drift` | `Cardiac Drift` |
| Drift Good / Mod / High | `คุมได้ดี` / `ปานกลาง` / `ดริฟต์สูง` | `Good` / `Moderate` / `High Drift` |
| Drift Terrain Caveat | `มีผลจากความชัน` | `Terrain factor` |
| Cadence Decay Label | `Cadence Decay` | `Cadence Decay` |
| Decay Stable / Mild / High | `คงที่` / `ล้าเล็กน้อย` / `ตกชัด` | `Stable` / `Mild` / `Notable` |
| Downhill Overstride | `ก้าวลงเขายาว` | `Overstride` |
| HR Recovery Label | `60s HR Recovery` | `60s HR Recovery` |
| HRR Good / Fair / Low | `ฟื้นตัวดี` / `พอใช้` / `ลดลงน้อย` | `Good` / `Fair` / `Low` |
| Non-Medical Disclaimer | `ค่าเชิงพฤติกรรมฝึกซ้อม ไม่ใช่คำวินิจฉัยทางการแพทย์` | `Training behavior metric only, not medical advice` |
| AI Card Title | `โค้ช AI วิเคราะห์กราฟ` | `AI Curve Coach` |
| AI Offline Pill | `ออฟไลน์` | `Offline` |
| AI Partial Offline Pill | `ออฟไลน์ (AI ตอบไม่สมบูรณ์)` | `Offline (AI incomplete)` |
| Re-analyze Button | `วิเคราะห์ใหม่` | `Re-analyze` |
| Auth Required | `กรุณาเข้าสู่ระบบ Gmail เพื่อดึงไฟล์จาก Google Drive` | `Sign in with Gmail to fetch files from Google Drive` |
| Auth Expired | `สิทธิ์เข้าถึง Google หมดอายุ กรุณาเข้าสู่ระบบใหม่` | `Google sign-in expired. Please sign in again` |
| Empty Folder | `ไม่พบไฟล์ .fit/.tcx ในโฟลเดอร์ Health Sync Activities` | `No .fit/.tcx files found in Health Sync Activities` |

> Note: `CurveCritique` fields (`headlineTh`, `pacingTh`, `terrainTh`, `fatigueTh`, `recommendationsTh`) are typed with Thai-oriented names in `hh.curve.v1` / `ARCHITECTURE_CURVE_ENGINE.md` §2.2, while `GeminiService.critiqueWorkoutCurve` and `CurveHeuristicCoach.critique(summary, language)` already accept `language: AppLanguage` so Android renders Thai or English critique body text seamlessly without changing field names.

---

## 5. Accessibility, Contrast & Responsive Rules

1. **Color Contrast (WCAG 2.1 AA ≥ 4.5:1 text, ≥ 3:1 UI elements):**
   - **Desktop Light Mode (`html:not(.dark)`):** Relies on `index.css` high-contrast remapping (`text-white` → `#0f172a`, `text-emerald-300` → `#059669`, `text-sky-300` → `#0284c7`, `text-amber-300` → `#d97706`, `text-violet-300` → `#7c3aed`, `text-rose-300` → `#e11d48`). Always apply those standard utility classes so light mode remains legible.
   - **Tooltip Contrast Trap:** Because `CRYSTAL_TOOLTIP_STYLE` forces a dark background (`rgba(10, 16, 29, 0.95)`) even in Light Mode, custom tooltip JSX inside `WorkoutView` **MUST** use inline `style={{ color: '#F8FAFC' }}` / `#CBD5E1` / `#94A3B8` instead of Tailwind `.text-white`/`.text-slate-300` classes that `index.css` remaps to dark slate in Light Mode.
   - **Colorblind-Safe Encoding:** Every status badge pairs color with both an icon (`CheckCircle2`, `AlertTriangle`, `AlertOctagon`) and an explicit Thai/English text label. In the multi-series chart, Cadence uses a dashed line (`strokeDasharray="4 2"`), Elevation uses a filled area, and HR vs Pace use distinct hues (`#F43F5E` vs `#38BDF8`).
2. **Keyboard, Focus & Screen Readers (Desktop):**
   - Dropzone wrapper uses `<button type="button">` or `role="button" tabIndex={0}` with `Enter`/`Space` triggering the hidden file input, plus `aria-label="เลือกไฟล์ .fit หรือ .tcx จากเครื่อง"`.
   - Series toggle pills use `aria-pressed={isVisible}`.
   - Error and warning regions use `role="alert"` (for fatal errors) and `role="status"` (for loading & non-fatal warnings).
   - `SettingsModal` Gemini API Key input uses `id` + `<label htmlFor="settingGeminiApiKey">` and `autoComplete="off"`.
3. **Touch Targets & Compact Ergonomics (Android):**
   - All tappable controls (`CrystalButton`, series toggle chips, activity picker chips, `WorkoutCurveQuickBanner`) maintain ≥ `44.dp`–`48.dp` minimum touch height (or generous vertical padding).
   - Use `testTag` attributes on key Android nodes (`workout_curve_card`, `workout_curve_sync_button`, `workout_curve_canvas`, `workout_curve_critique_card`, `workout_curve_quick_banner`) to support Compose UI tests.
4. **Responsive Breakpoints (Desktop):**
   - `< 768px`: 3 behavioral badges stack 1-column; Terrain & Splits stack 1-column; AI Critique's 3 insight blocks stack 1-column.
   - `768px–1023px` (`md:`): 3 behavioral badges in 3 columns; AI Critique 3 insight blocks in 3 columns; Terrain & Splits stack 1-column.
   - `≥ 1024px` (`lg:`): Terrain Breakdown (left, 5 cols) + Splits Table (right, 7 cols) sit side-by-side (`lg:grid-cols-12`).

---

## 6. Developer Component & Acceptance Checklist (Role 4 Handoff)

### 6.1 Desktop (`desktop/src/`)
- [ ] **`WorkoutView.tsx` props extension (additive/optional):** accept optional `googleAuth`, `onGoogleSignIn`, `onOpenSettings`, `onToast` (all optional with safe defaults so existing callers/tests do not break).
- [ ] **New modular UI subcomponents (recommended under `desktop/src/components/workout/`):**
  - `WorkoutCurvePanel.tsx` — collapsed launcher, Drive sync/picker, local dropzone, state orchestration, warning/error banners.
  - `WorkoutCurveChart.tsx` — Recharts `ComposedChart` (`ChartPoint[]` ≤ 600), `connectNulls={false}`, inverted pace clipped at 15 min/km, peak HR `ReferenceDot`, series toggles, light-mode-safe custom tooltip.
  - `WorkoutCurveBadges.tsx` — 3 threshold-accurate behavioral badges (`Cardiac Drift`, `Cadence Decay` + overstride, `60s HR Recovery` + non-medical disclaimer) + `Terrain` & `Splits` compact cards.
  - `WorkoutCurveCritiqueCard.tsx` — `CurveCritique` layout, source pill (`model` vs `ออฟไลน์` vs `ออฟไลน์ (AI ตอบไม่สมบูรณ์)`), `"วิเคราะห์ใหม่"` button.
- [ ] **Row matching chip:** optional `"มีกราฟ"` chip in `WorkoutView.tsx` table rows matching `≤ 3 min` & `≤ 10%` distance (§5.4); zero change to the 20-column schema or 5 KPI cards or 15-session chart.
- [ ] **`SettingsModal.tsx`:** Gemini API Key (`type="password"`, `autoComplete="off"`, last-4 masked display, Save / Test / Remove), model selector mirroring Android `SUPPORTED_MODELS`, Health Sync Drive folder name override (default `Health Sync Activities`, clears cached folder ID on edit).
- [ ] **Verify Light & Dark Mode:** confirm custom Recharts tooltip text, grid stroke, badges, dropzone, and Settings inputs are high-contrast in both Light and Dark themes.
- [ ] **Verify Secret Hygiene:** raw Gemini API key never appears in `healthhub-local.json`, backup exports, URL query strings, or console logs.

### 6.2 Android (`app/src/main/java/com/example/ui/`)
- [ ] **`InsightsScreen.kt` (Tab 0 — `WorkoutBiomechanicsTab`):**
  - Add `WorkoutCurveLabCard` below the 3 summary `InsightMiniStat`s and above the existing 12-workout list.
  - Implement Drive `.fit`/`.tcx` sync button, recent activity chips (with `"ค้นหาทั้งไดรฟ์" / "Whole Drive"` pill), Compose `Canvas` multi-series chart (≤ 300 `ChartPoint`s, null-safe gap breaks, peak dot, touch scrub readout, series toggles), 3 behavioral badges, compact Terrain/Splits summary, and AI Coach Critique `CrystalCard`.
  - Add optional `"มีกราฟ" / "Curve"` `CrystalPill` to matched `WorkoutEntity` rows.
- [ ] **`CommandHeroAndAnalyticsSection.kt`:**
  - Add optional compact `WorkoutCurveQuickBanner` (matching `MedicalQuickAccessBanner` geometry) linking directly to Insights Tab 0.
- [ ] **Bilingual parity:** all new strings wrapped in `tr(th, en)` and verified in both `AppLanguage.TH` and `AppLanguage.EN`.
- [ ] **No Room/Sheets mutations:** UI triggers read-only Drive fetch + `CurveCacheStore` JSON cache only.

---

## 7. Open Questions for the Human Approval Gate

| # | Topic | Observation / Trade-off | Recommendation |
|---|---|---|---|
| 1 | **Default Gemini Model Alignment** | `ARCHITECTURE_CURVE_ENGINE.md` §6.1 lists default `gemini-3-flash-preview` while noting IDs must mirror Android's `GeminiService.kt`; `GeminiService.kt` currently sets `DEFAULT_GEMINI_MODEL = "gemini-4-hydrogen"` (with `gemini-3-flash-preview` as #2 in `FALLBACK_MODELS`). | Align Desktop default to `gemini-4-hydrogen` (mirroring `GeminiService.kt` directly) with automatic fallback to `gemini-3-flash-preview`, OR confirm if `gemini-3-flash-preview` is preferred as Desktop default. |
| 2 | **Android Local `.fit`/`.tcx` File Picker** | Phase 1C stories (`US-1C.1`–`US-1C.3`) require Google Drive `.fit`/`.tcx` discovery/fetch on Android, whereas Desktop has both Drive sync and local drag-and-drop. | Keep Drive sync as the primary Android action in MVP; optionally include a secondary `OpenDocument` local file picker icon button if the user also wants offline local `.fit`/`.tcx` import on Android. |
| 3 | **Dashboard Quick Entry Visibility (`CommandHeroAndAnalyticsSection.kt`)** | Showing `WorkoutCurveQuickBanner` on the main dashboard adds one compact row below `MedicalQuickAccessBanner`. | Show `WorkoutCurveQuickBanner` only once at least one curve has been synced/cached so the main dashboard stays uncluttered for non-running days. |

> **Contract Compliance Check:** This UI specification introduces zero changes to `hh.curve.v1`, `ChartPoint`, `ACTIVITY_ERROR_MESSAGES_TH`, Room DB v7, Google Sheets 14-tab schemas, or `HuaweiHealthSyncManager.kt`.
