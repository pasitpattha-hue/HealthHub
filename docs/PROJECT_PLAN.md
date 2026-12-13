# Project Plan: HealthHub Workout Curve Intelligence (`2026_HealthHub`)

- **Repository:** `https://github.com/pasitpattha-hue/HealthHub` (`D:\Develop\HealthHub`)
- **Audited Baseline:** Commit `43cb909` (`main` branch, `v7.1.0`)
- **Owner / Role:** Project Manager (Role 1)
- **Data Pipeline:** `Huawei Watch GT6 -> Huawei Health -> Health Sync -> (1) Health Connect + (2) Google Drive Auto-Export (.fit & .tcx second-by-second streams: timestamp, heart_rate, speed, cadence, altitude, distance)`

## 1. Objective

Extend the existing Google Drive, Huawei Health Sync, and Telemetry infrastructure across `desktop/` and `app/` to:
1. Parse `.fit` and `.tcx` activity files exported by Health Sync into normalized time-series samples.
2. Compute segmented behavioral curve metrics (`splits`, `cardiacDriftPct`, `terrainBreakdown`, `cadenceDecayPct`, `peakHrRecovery60s`).
3. Render synchronized multi-axis telemetry charts and status badges in the Crystal UI.
4. Feed compact behavioral JSON to Gemini AI so it critiques pacing, terrain effort, and fatigue patterns instead of relying solely on Max/Min/Average summaries.

---

## 2. Verified Codebase Audit Summary (Baseline `43cb909`)

### 2.1 Desktop Command Center (`desktop/`)
- **Stack:** Electron `45.6.1`, React `19.1.0`, TypeScript `5.8.3`, Vite `6.3.5`, Recharts `2.15.3`, Vitest `3.1.3`, oxlint `1.97.0` (`desktop/package.json`). Currently has **no** `.fit` parser dependency installed.
- **`desktop/src/services/googleDriveAuth.ts`:** `HEALTHHUB_GOOGLE_SCOPES` **already includes** `https://www.googleapis.com/auth/drive.readonly` alongside `drive.appdata`, `drive.file`, `spreadsheets`, `userinfo.email`, and `userinfo.profile`. Supports both Electron local OAuth callback (`http://127.0.0.1:4183/oauth2callback`) and browser GIS. No OAuth scope breaking change is needed.
- **`desktop/src/services/googleSheetsDirectSync.ts`:** Currently queries `appDataFolder` (`healthhub-config.json`) and `spaces=drive` (`*_HealthHub` spreadsheets). Needs extension/companion functions to locate Health Sync `.fit`/`.tcx` folders/files and download binary/XML payloads (`alt=media`).
- **`desktop/src/types/health.ts`, `desktop/src/utils/parsers.ts`, `desktop/src/utils/telemetry.ts`:** Currently handle the 20-column `WorkoutEntry` sheet summaries, daily/period energy, monthly reels, and `classifyWorkoutGroup()`. No `.fit`/`.tcx` parser or behavioral curve extraction engine exists yet.
- **`desktop/src/components/views/WorkoutView.tsx` & `desktop/src/components/chartTheme.ts`:** Currently render workout filter pills, 5 KPI cards, a 15-session bar/line `ComposedChart`, and a 20-column workout table. Ready to host the Drive sync button, local `.fit`/`.tcx` dropzone, synchronized multi-series Recharts overlay, curve metric badges, and AI Coach Critique panel.
- **Critical Audit Gap — Desktop Gemini Client:** Desktop currently has **no Gemini API client and no Gemini API Key setting** in `desktop/src/components/modals/SettingsModal.tsx`, `localStorage`, or `healthhub-local.json`. Phase 1B must include a lightweight Gemini REST client (matching Android's `generativelanguage.googleapis.com/v1beta/models/...:generateContent` convention), optional user-supplied API key stored locally (never committed), and a deterministic offline heuristic curve critique fallback when no API key is configured.

### 2.2 Android Native (`app/`)
- **Stack:** Kotlin / Jetpack Compose Material 3 (`compileSdk` 36, `minSdk` 26, `targetSdk` 36, `versionName` `"7.1.0"`), Room DB `version = 7` (`AppDatabase.kt`, `Entities.kt`, `HealthDao.kt`), OkHttp, Play Services Auth, HMS Health Kit, Health Connect, Secrets Gradle Plugin, OTA via `HealthHubOtaUpdater.kt` + `.github/workflows/release-ota.yml`.
- **`app/src/main/java/com/example/data/remote/HealthHubGoogleAuthManager.kt`:** `REQUIRED_SCOPES` **already includes** `Scope("https://www.googleapis.com/auth/drive.readonly")`.
- **`app/src/main/java/com/example/data/remote/HealthHubGoogleDriveClient.kt`:** Handles `appDataFolder` config, `${year}_HealthHub` spreadsheet search/creation, and 14-tab batch pull/append (`🏃 WORKOUT` has 20 fixed columns). Needs `.fit`/`.tcx` file listing and `alt=media` byte/text fetch methods.
- **`app/src/main/java/com/example/data/health/HuaweiHealthSyncManager.kt`:** Currently performs **outbound push** of Nutrition (`DT_INSTANTANEOUS_NUTRITION_FACTS`) and Body Weight (`DT_INSTANTANEOUS_BODY_WEIGHT`) to HMS Core Health Kit. Inbound Huawei Watch GT6 workouts arrive via Health Sync -> Health Connect + Google Drive `.fit`/`.tcx`. Phase 1C must preserve outbound HMS sync untouched while coordinating inbound `.fit`/`.tcx` curve ingestion cleanly alongside `HuaweiHealthSyncManager.kt`, `HealthSyncModels.kt`, and `HealthConnectSyncDelegate.kt`.
- **`app/src/main/java/com/example/domain/HealthTelemetryFormatter.kt` & `app/src/main/java/com/example/data/remote/GeminiService.kt`:** `HealthTelemetryFormatter` formats telemetry summaries; `GeminiService` already supports live Gemini calls (`DEFAULT_GEMINI_MODEL = "gemini-4-hydrogen"` + fallbacks) and offline heuristic fallbacks in `chatWithHealthCoach`. Ideal extension point for compact behavioral curve JSON formatting and workout curve critique.
- **`app/src/main/java/com/example/data/local/AppDatabase.kt` & `Entities.kt`:** Room DB is at `version = 7` with migrations `1..7`; `WorkoutEntity` stores scalar summary columns.
- **`app/src/main/java/com/example/ui/screens/InsightsScreen.kt` & `CommandHeroAndAnalyticsSection.kt`:** `InsightsScreen` Tab 0 (`Running, Trail & Workout Biomechanics`) and `CommandHeroAndAnalyticsSection.kt` / `CrystalComponents.kt` provide the UI anchors for Phase 1C curve badges and AI Coach critique.

### 2.3 Hard Non-Breaking Constraints & Security Guardrails
1. **Room DB Migrations (`1..7`):** Do NOT break existing Room migrations `1..7` in `AppDatabase.kt`. Prefer zero-schema-change caching (e.g., app-private cache files, existing `settings` table, or in-memory state) unless Architect justifies a strictly safe additive migration with migration tests.
2. **Google Sheets 20-Column Schema:** Do NOT alter the existing 20-column `🏃 WORKOUT` schema or any of the other 13 tab schemas in `HealthHubGoogleDriveClient.kt` and `desktop/src/utils/parsers.ts`.
3. **OTA Pipelines:** Do NOT break `HealthHubOtaUpdater.kt`, `desktop/src/services/otaService.ts`, or `.github/workflows/release-ota.yml` (`./gradlew testDebugUnitTest assembleRelease` and `cd desktop && npm ci && npm run desktop:build`).
4. **Secret Hygiene:** Never commit, log, or stage `.env`, `desktop/healthhub-local.json`, `google-services.json`, `agconnect-services.json`, or release keystores.

---

## 3. Milestones, User Stories & Acceptance Criteria

### Phase 1A — Desktop `.fit`/`.tcx` Parser, Curve Feature Extraction Engine & Drive Fetcher
- **Target Files:** `desktop/src/types/health.ts`, `desktop/src/utils/parsers.ts`, `desktop/src/utils/telemetry.ts`, `desktop/src/services/googleDriveAuth.ts` (and/or Drive activity helper sharing `getActiveGoogleAccessToken()`), `desktop/src/utils/parsers.test.ts`, `desktop/src/utils/telemetry.test.ts`.

#### US-1A.1: Parse `.fit` and `.tcx` Activity Streams
- **Story:** As an athlete/user, I want HealthHub Desktop to parse both `.fit` binary and `.tcx` XML files exported by Health Sync into normalized `TelemetrySample[]` (`timestamp`, `elapsedSec`, `hr`, `speedMps`, `paceMinKm`, `cadenceSpm`, `altitudeM`, `distanceM`) plus session metadata.
- **Acceptance Criteria:**
  - Parses valid `.fit` and `.tcx` files into ordered `TelemetrySample[]` records with derived `elapsedSec` and `paceMinKm`.
  - Gracefully handles GPS, HR, or cadence dropouts, paused gaps, missing optional fields, and corrupt/empty files without throwing uncaught exceptions.
  - Keeps renderer bundle lightweight and fully compatible with both Vite browser runtime and Electron (no broken Node-only globals).

#### US-1A.2: Curve Feature Extraction Engine
- **Story:** As an athlete/user, I want the telemetry engine in `desktop/src/utils/telemetry.ts` to extract segmented behavioral curve features and emit a compact JSON summary for Gemini AI.
- **Acceptance Criteria:**
  - Computes and outputs:
    1. `splits`: per-km breakdown (or 4-quarter fallback for short/indoor sessions) with Pace, Avg HR, Avg Cadence, Elevation Gain/Loss.
    2. `cardiacDriftPct`: Efficiency Factor (`Speed / HR`) comparison between First Half vs. Second Half.
    3. `terrainBreakdown`: segmented metrics across `Uphill (> +3%)`, `Downhill (< -3%)`, and `Flat (-3%..+3%)`.
    4. `cadenceDecayPct`: First 20% vs. Last 20% cadence comparison plus downhill overstriding check.
    5. `peakHrRecovery60s`: Maximum HR peak detection plus bpm drop over the following 60 seconds (or null/status when trailing samples are < 60s).
  - Compact JSON payload has deterministic rounding and low token footprint suitable for Gemini prompts.
  - Covered by Vitest unit tests (`desktop/src/utils/telemetry.test.ts` & `parsers.test.ts`) for flat runs, steep hill climbs, sensor dropouts, and short sessions.

#### US-1A.3: Google Drive `.fit`/`.tcx` Folder Fetcher
- **Story:** As a signed-in user, I want HealthHub Desktop to discover and download `.fit`/`.tcx` activity files exported by Health Sync from my Google Drive using the existing `drive.readonly` OAuth scope.
- **Acceptance Criteria:**
  - Uses existing `getActiveGoogleAccessToken()` / OAuth session in `googleDriveAuth.ts` without forcing extra OAuth scopes if already authorized.
  - Discovers Health Sync activity files/folders cleanly, lists recent `.fit`/`.tcx` activities, and downloads selected file contents (`alt=media`).
  - Handles HTTP 401 expiry, empty folders, and missing sign-in gracefully with clear user-facing Thai error messages.

---

### Phase 1B — Desktop Interactive Recharts Telemetry Overlay & AI Coach Curve Critique
- **Target Files:** `desktop/src/components/views/WorkoutView.tsx`, `desktop/src/components/chartTheme.ts`, `desktop/src/components/modals/SettingsModal.tsx` (optional local Gemini API key), `desktop/src/App.tsx` (auth/toast wiring), and a lightweight Desktop Gemini curve critique client.

#### US-1B.1: One-Click Drive Sync & Local File Dropzone
- **Story:** As a Desktop user in `WorkoutView.tsx`, I want a one-click "Sync `.fit`/`.tcx` from Drive" button (with recent activity selector) and a local drag-and-drop / file picker dropzone so I can inspect any workout curve immediately.
- **Acceptance Criteria:**
  - Supports both Drive-fetched and locally dropped `.fit`/`.tcx` files.
  - Displays distinct loading, empty, unsupported-file, and auth-required states aligned with Crystal UI styling.
  - Preserves all existing `WorkoutView` filters, KPI cards, 15-session trend chart, and 20-column workout table.

#### US-1B.2: Synchronized Multi-Axis Recharts Telemetry Overlay
- **Story:** As an athlete/user, I want a multi-series synchronized Recharts visualization showing Elevation area background alongside Heart Rate, Pace, and Cadence curves.
- **Acceptance Criteria:**
  - Uses `desktop/src/components/chartTheme.ts` tokens (`CRYSTAL_TOOLTIP_STYLE`, `CRYSTAL_AXIS_TICK`, `CRYSTAL_GRID_STROKE`).
  - Hover tooltip shows synchronized exact split/grade context (`elapsedSec`/distance, grade %, HR, pace, cadence, altitude).
  - Downsamples/decimates dense second-by-second streams cleanly to keep Recharts hover interactions responsive.

#### US-1B.3: Behavioral Status Badges & Gemini AI Coach Curve Critique Panel
- **Story:** As an athlete/user, I want at-a-glance status badges for `Cardiac Drift %`, `Cadence Decay %`, and `60s HR Recovery`, plus a Gemini AI Coach Critique panel analyzing pacing, terrain effort, and fatigue patterns from the compact behavioral JSON.
- **Acceptance Criteria:**
  - Renders status badges for Cardiac Drift %, Cadence Decay %, and 60s HR Recovery with clear threshold states.
  - Sends only the compact behavioral curve JSON (never raw thousands of samples) to Gemini AI when configured, and falls back deterministically to an offline heuristic curve critique in Thai when no Gemini API key is set or offline.
  - Any optional Desktop Gemini API key input in `SettingsModal.tsx` is stored locally only and never committed.

---

### Phase 1C — Android `.fit`/`.tcx` Reader, Drive Auto-Fetch & Gemini Coach Integration
- **Target Files:** `app/src/main/java/com/example/data/health/HealthSyncModels.kt`, `app/src/main/java/com/example/data/health/HuaweiHealthSyncManager.kt`, `app/src/main/java/com/example/data/remote/HealthHubGoogleDriveClient.kt`, `app/src/main/java/com/example/domain/HealthTelemetryFormatter.kt`, `app/src/main/java/com/example/data/remote/GeminiService.kt`, `app/src/main/java/com/example/ui/screens/InsightsScreen.kt`, `app/src/main/java/com/example/ui/screens/CommandHeroAndAnalyticsSection.kt`, `app/src/test/java/com/example/`.

#### US-1C.1: Android Google Drive `.fit`/`.tcx` Discovery & Fetch
- **Story:** As an Android user signed in with Gmail, I want `HealthHubGoogleDriveClient.kt` to discover and fetch `.fit`/`.tcx` files exported by Health Sync on Google Drive.
- **Acceptance Criteria:**
  - Uses existing `HealthHubGoogleAuthManager` (`drive.readonly` scope) and throws `GoogleAuthExpiredException` on HTTP 401.
  - Executes on `Dispatchers.IO` and preserves existing `appDataFolder` config and 14-tab Sheets sync behavior.

#### US-1C.2: Kotlin `.fit`/`.tcx` Reader & Curve Feature Parity
- **Story:** As an Android user, I want a lightweight Kotlin `.fit`/`.tcx` parser and Curve Feature Extraction Engine in `HealthTelemetryFormatter.kt` (backed by models in `HealthSyncModels.kt`) coordinated cleanly with `HuaweiHealthSyncManager.kt`.
- **Acceptance Criteria:**
  - Computes `splits`, `cardiacDriftPct`, `terrainBreakdown`, `cadenceDecayPct`, and `peakHrRecovery60s` with semantics matching the Desktop engine.
  - Preserves outbound HMS nutrition/weight push in `HuaweiHealthSyncManager.kt` and keeps Room DB v7 migrations `1..7` untouched/safe.
  - Verified by JUnit unit tests in `app/src/test/java/com/example/`.

#### US-1C.3: Android Gemini Curve Critique & Crystal UI Surfacing
- **Story:** As an Android user, I want `GeminiService.kt` to critique my workout curve from compact behavioral JSON and display curve badges + critique inside `InsightsScreen.kt` (Tab 0) / `CommandHeroAndAnalyticsSection.kt`.
- **Acceptance Criteria:**
  - `GeminiService.kt` generates pacing, terrain effort, and fatigue critique from compact behavioral JSON (with offline fallback when `GEMINI_API_KEY` is absent/offline).
  - UI surfaces badges and critique cleanly using `CrystalComponents.kt` design tokens.
  - `./gradlew.bat testDebugUnitTest assembleDebug` passes cleanly with zero regressions.

---

## 4. Scope Boundaries & Future / Backlog (Out of MVP Scope)

Items explicitly **excluded** from active MVP tasks to prevent scope creep (logged here for future sprints):
- **Interactive GPS Map Tiles:** Plotting polyline tracks over Leaflet, Mapbox, or Google Maps.
- **Third-Party Cloud OAuth:** Direct Strava, Garmin Connect, or Polar Flow API integrations.
- **Live BLE Sensor Streaming:** Real-time Bluetooth heart-rate strap or watch live telemetry streaming.
- **Multi-Workout Curve Comparison:** Overlaying two separate `.fit`/`.tcx` sessions on the same Recharts axis.
- **Sheets Schema Expansion:** Adding raw time-series arrays into the 20-column `🏃 WORKOUT` Google Sheet tab.
- **Breaking Room DB / OTA Changes:** Breaking Room v7 migrations (`1..7`) or altering `.github/workflows/release-ota.yml` release artifact formats.

---

## 5. Multi-Agent Workflow & Gate Tracker

| Role | Responsibility | Target Deliverable | Status |
| :--- | :--- | :--- | :--- |
| **Role 1: Project Manager** | Audit codebase, define milestones, user stories, acceptance criteria, and scope fences | `/docs/PROJECT_PLAN.md` | **DONE** |
| **Role 2: System Architect / Tech Lead** | Design `.fit`/`.tcx` parsing, curve algorithms, Drive fetch contracts, Gemini client/JSON contract, persistence/caching | `/docs/ARCHITECTURE_CURVE_ENGINE.md` | **DONE** |
| **Role 3: UX/UI Specialist** | Design `WorkoutView.tsx` & Android Crystal UI overlays, tooltips, badges, dropzone, and states | `/docs/UI_SPEC_WORKOUT_CURVE.md` | **DONE** |
| **HUMAN APPROVAL GATE** | Summarize `/docs/PROJECT_PLAN.md`, `/docs/ARCHITECTURE_CURVE_ENGINE.md`, and `/docs/UI_SPEC_WORKOUT_CURVE.md` for explicit user confirmation | User approval before code changes | **APPROVED (2026-12-14)** |
| **Role 4: Full-Stack / App Developer** | Implement Desktop & Android changes strictly following `/docs/*.md` | `desktop/` & `app/` code changes | **DONE (Verified in qa-report.md Cycle 2/3)** |
| **Role 5: QA/QC Engineer** | Write Vitest & JUnit tests for `.fit`/`.tcx`, hill climbs, drift, splits, HR recovery; max 3 debug loops | `desktop/src/utils/*.test.ts`, `app/src/test/` | **DONE (PASS — docs/qa-report.md)** |
| **Role 6: DevOps / Release Engineer** | Run Desktop & Android verification suites, verify secret hygiene & OTA workflows, update `README.md` | Verification report & `README.md` | **DONE (PASS — docs/deployment.md & README.md)** |
---

## 6. Approved Human Gate Decisions (Locked 2026-12-14)

The human owner approved all three `/docs/` specs with the recommended defaults:
1. **FIT Parser Strategy:** Custom minimal zero-dependency FIT decoder in TypeScript and Kotlin (~350 LOC each; zero new runtime dependencies in `desktop/package.json` or `app/build.gradle.kts`).
2. **Desktop Gemini API Key Storage:** `localStorage['healthhub_gemini_api_key_v1']` for MVP, sent strictly via the `x-goog-api-key` HTTP header (never URL query, never `healthhub-local.json`, never backup exports); Electron `safeStorage` IPC remains in Backlog.
3. **Desktop Default Gemini Model:** Aligned to `gemini-4-hydrogen` (matching Android `GeminiService.DEFAULT_GEMINI_MODEL`), with fallback list mirroring Android `GeminiService.FALLBACK_MODELS`.
4. **Health Sync Drive Folder Name:** Default `Health Sync Activities` with automatic whole-Drive `.fit`/`.tcx` extension fallback (`ค้นหาทั้งไดรฟ์` / `Whole Drive`) + Settings override.
5. **Android Phase 1C Activity Input:** Google Drive `.fit`/`.tcx` sync as primary input (no local `OpenDocument` file picker required for MVP).
6. **Android Dashboard Quick Banner (`CommandHeroAndAnalyticsSection.kt`):** Render `WorkoutCurveQuickBanner` only when at least 1 workout curve has been synced/cached (`latestSummary != null`).
