# Test Plan: HealthHub Workout Curve Intelligence (`2026_HealthHub`)

- **Owner:** Role 5 — QA / QC Engineer
- **Repository:** `D:\Develop\HealthHub` (Branch: `main`, Audited Baseline: `43cb909`, v7.1.0)
- **Verification Baselines (Single Source of Truth):**
  - `docs/PROJECT_PLAN.md` (including §6 Locked Human Gate Decisions, 2026-12-14)
  - `docs/ARCHITECTURE_CURVE_ENGINE.md` (`hh.curve.v1` contract, normalization, algorithms, Drive/Gemini/cache contracts)
  - `docs/UI_SPEC_WORKOUT_CURVE.md` (Desktop Crystal UI & Light/Dark contrast rules, Android Compose Crystal UI & bilingual `tr(th, en)` parity)
- **Target Scope:** Phase 1A (Desktop parsers, curve engine, Drive fetcher), Phase 1B (Desktop Recharts overlay, badges, Settings, Gemini/offline coach), Phase 1C (Android Kotlin parser/engine parity, Drive fetch, Gemini critique, Insights & Command UI)

---

## 1. Locked Human Gate Decisions & Hard Guardrails Under Test

1. **Zero-Dependency FIT/TCX Parsers:** Custom minimal FIT binary decoder + browser `DOMParser` / Android `SAXParser` (TCX) with zero new runtime dependencies in `desktop/package.json` or `app/build.gradle.kts`.
2. **Desktop Gemini Key Hygiene:** Stored exclusively in `localStorage['healthhub_gemini_api_key_v1']`, transmitted strictly in the `x-goog-api-key` HTTP header (never URL query, never `healthhub-local.json`, never JSON backup exports, never logged, only last 4 chars shown in DOM).
3. **Model Alignment:** Desktop default `gemini-4-hydrogen` with fallback list mirroring Android `GeminiService.kt` (`gemini-4-hydrogen`, `gemini-3-flash-preview`, `gemini-3.1-flash-lite`, `gemini-3.8-flash`).
4. **Drive Discovery:** Existing `drive.readonly` OAuth scope reused with default folder `Health Sync Activities`, automatic whole-Drive extension fallback (`ค้นหาทั้งไดรฟ์` / `Whole Drive`), and user override in Desktop Settings.
5. **Android Activity Source:** Google Drive `.fit`/`.tcx`/`.gz` sync as primary MVP input; `WorkoutCurveQuickBanner` rendered on Dashboard only when `latestSummary != null`.
6. **Non-Breaking Boundaries:** Room DB remains at `version = 7` with 6 migrations (`AppDatabase.ALL_MIGRATIONS.size == 6`); 20-column `🏃 WORKOUT` and other 13 Google Sheets tabs remain read/write-unchanged by curves; `HuaweiHealthSyncManager.kt` remains outbound-only (nutrition & body weight); OTA workflows remain intact.

---

## 2. Multi-Level Test Strategy

| Level | Scope | Tools / Runtime | Target Files |
|---|---|---|---|
| **L1: Ingestion & Normalization** | Binary FIT header/records/endianness/compressed-ts/dev-fields/CRC/truncation, TCX XML & `ns3:TPX`, gzip decompression, XXE/error handling, pause segmentation, 1-foot cadence doubling, speed/distance derivation | Vitest (`jsdom`), JUnit 4 | `desktop/src/utils/parsers.test.ts`, `desktop/src/utils/activity/activity.test.ts`, `app/src/test/java/com/example/curve/FitDecoderTest.kt`, `TcxParserTest.kt`, `HealthTelemetryFormatterCurveTest.kt` |
| **L2: Curve Feature Engine** | `splits` (per-km + partial merge + >60 multi-km merge + quarter fallback), `cardiacDrift` (warm-up exclusion, EF decoupling, terrain confounding >50m), `terrainBreakdown` (5-pt median alt, 25m grade window, 3m hysteresis, ±3% buckets), `cadenceDecay` (first/last 20% + downhill overstride), `hrRecovery60s` (5s smoothed peak, 60s window), `downsampleForChart` (≤600 Desktop / ≤300 Android, peak preservation, null gap breaks) | Vitest (`jsdom`), JUnit 4 | `desktop/src/utils/telemetry.test.ts`, `desktop/src/utils/curveEngine.test.ts`, `app/src/test/java/com/example/curve/CurveFeatureEngineTest.kt`, `HealthTelemetryFormatterCurveTest.kt` |
| **L3: Cross-Platform Byte Parity** | Byte-for-byte `hh.curve.v1` JSON & warning/error code parity between TS and Kotlin across all 23 fixtures (`_manifest.json` + `expected/*.json`) | Vitest + Robolectric (`CurveParityTest`) | `desktop/src/utils/curveParity.test.ts`, `app/src/test/java/com/example/curve/CurveParityTest.kt` |
| **L4: Services, Cache, Matching & AI Coach** | Drive folder lookup + whole-Drive fallback + pagination + 401/403/404/429/5xx + 50 MB cap, bounded LRU caches, workout row matching (`curveMatch`), Gemini header-only requests, schema validation, offline Thai/English deterministic fallback | Vitest (`jsdom`), JUnit 4 / Robolectric | `driveActivityFiles.test.ts`, `curveCache.test.ts`, `curveMatch.test.ts`, `geminiCurveCoach.test.ts`, `curveHeuristicCoach.test.ts`, `CurveRobolectricTests.kt`, `CurveSummaryJsonAndCoachTest.kt` |
| **L5: Crystal UI, Themes & Accessibility** | Collapsed launcher, local `.fit`/`.tcx` upload, Recharts multi-series chart + Light Mode dark-tooltip contrast + series toggles, 3 status badges + non-medical notes, Terrain & Splits tables, AI Coach card pills, `SettingsModal` masked key UX, Android `WorkoutCurveLabCard` & `WorkoutCurveQuickBanner` | React Testing Library (`curveUi.test.tsx`), Live Vite + `openbot_browser` (Light & Dark Mode) | `desktop/src/components/workout/curveUi.test.tsx`, live browser inspection |
| **L6: Regression & Secret Hygiene** | TypeScript typecheck, `oxlint`, Vite production build, `./gradlew.bat testDebugUnitTest assembleDebug`, protected files diff, `x-goog-api-key` / endpoint containment grep, Room v7 guard | CLI (`tsc`, `oxlint`, `vite`, `gradle`, `git`) | Repo-wide verification |

---

## 3. Requirements-to-Test Traceability Matrix

### Phase 1A — Ingestion, Curve Engine & Google Drive Discovery

| Test ID | Story / Spec Ref | Scenario & Input | Expected Result | Automated Test Location |
|---|---|---|---|---|
| **TC-1A-01** | US-1A.1 / Arch §3.2 | Valid FIT LE (`flat_steady_10k.fit`, `base_twin.fit`), big-endian (`big_endian.fit`), compressed timestamps (`compressed_ts.fit`), developer fields (`dev_fields.fit`) | `ok: true`; identical sample count, timestamps, HR, speed, cadence, distance across LE/BE/compressed/dev variants; dev fields skipped without error | `parsers.test.ts`, `activity.test.ts`, `FitDecoderTest.kt` |
| **TC-1A-02** | US-1A.1 / Arch §3.2 | Corrupt FIT CRC (`crc_bad.fit`) and truncated FIT (`truncated.fit`, 60%) | `ok: true` with partial/recovered samples and `CRC_MISMATCH` / `TRUNCATED` warnings; no uncaught exception | `parsers.test.ts`, `activity.test.ts`, `FitDecoderTest.kt` |
| **TC-1A-03** | US-1A.1 / Arch §3.1, §3.3 | TCX with Garmin `ns3:TPX` (`tcx_runcadence_ns3.tcx`) and `.tcx.gz` gzip payload | `Speed` and `RunCadence` parsed cleanly; `.tcx.gz` produces byte-identical `CurveSummary` JSON to plain `.tcx`; content sniffing ignores misleading extension | `parsers.test.ts`, `activity.test.ts`, `TcxParserTest.kt`, `HealthTelemetryFormatterCurveTest.kt` |
| **TC-1A-04** | US-1A.1 / Arch §3.1, §3.3, §8.3 | Invalid inputs: `empty.fit`, >50 MB buffer, `garbage.bin`, corrupt `.gz`, `not_xml.tcx`, `doctype_xxe.tcx` (`<!DOCTYPE`), <30 samples / <60s | Zero uncaught exceptions; returns `ok: false` with exact `EMPTY_FILE`, `TOO_LARGE`, `UNSUPPORTED_FORMAT`, `GZIP_FAILED`, `XML_INVALID`, `NO_RECORDS` and non-empty Thai `messageTh` | `parsers.test.ts`, `activity.test.ts`, `FitDecoderTest.kt`, `TcxParserTest.kt`, `HealthTelemetryFormatterCurveTest.kt` |
| **TC-1A-05** | US-1A.1 / Arch §3.4 | Pause gaps (`paused_run.fit` with 120s & 15s gaps + FIT timer stop/start) | 3 segments; `totalMovingSec` excludes gaps (~1,660s vs 1,800s elapsed); `paused` flag emitted | `parsers.test.ts`, `telemetry.test.ts`, `activity.test.ts`, `CurveFeatureEngineTest.kt` |
| **TC-1A-06** | US-1A.1 / Arch §3.4 | Cadence doubling (`cadence_one_foot.fit`, 85 rpm) vs 2-foot cadence (`>= 120`) | 85 rpm doubled to 170 spm with `CADENCE_DOUBLED` warning; 2-foot running cadence (`>= 120`) not double-multiplied | `parsers.test.ts`, `activity.test.ts`, `FitDecoderTest.kt` |
| **TC-1A-07** | US-1A.2 / Arch §4.1, §4.4 | Flat steady 10k vs steep hill climb / `hill_repeats.fit` (5× 400m ±8%) | Flat: 10 km splits (`partial: true` on 999m split #10), `terrain.flat.pctTime = 100`, `gainM = 0`; Hills: `terrain.up` > +6% & `terrain.down` < -6%, slower uphill pace, gain ≈ loss ≈ 135–165m | `telemetry.test.ts`, `curveEngine.test.ts`, `CurveFeatureEngineTest.kt`, `HealthTelemetryFormatterCurveTest.kt` |
| **TC-1A-08** | US-1A.2 / Arch §4.3 | `drift_10pct.fit` (HR 140→155), `short_8min.fit` (480s), `hr_dropout.fit` (45% H2 dropout), `treadmill_no_speed.fit`, sustained >50m H2 climb | `drift_10pct`: `status: 'ok'`, `ef1 > ef2`, `pct` ~5%; short: `too_short`; HR dropout: `insufficient_hr` + `hr_dropout`; no speed: `insufficient_speed`; >50m climb: `terrainConfounded: true` + `terrain_confounded_drift` | `telemetry.test.ts`, `curveEngine.test.ts`, `CurveFeatureEngineTest.kt`, `HealthTelemetryFormatterCurveTest.kt` |
| **TC-1A-09** | US-1A.2 / Arch §4.2, §4.5 | Splits & Cadence Decay: quarter fallback (`short_8min`, `treadmill_no_speed`), >60 km split merging, positive/negative split, late fade, cadence drop >7%, `overstride_downhill.fit` | Quarter fallback emits 4 `quarter` splits; >60 km merges to 2 km splits (`splits.length <= 60`); pacing flags accurate; `overstride.flag = true` when downhill cad drops >3% and stride rises >10% | `telemetry.test.ts`, `curveEngine.test.ts`, `CurveFeatureEngineTest.kt`, `HealthTelemetryFormatterCurveTest.kt` |
| **TC-1A-10** | US-1A.2 / Arch §4.6, §4.8, §4.9 | 60s HR recovery (mid-run peak vs `peak_at_end.fit`), chart downsampling, `hh.curve.v1` JSON privacy | Mid-run peak drop `>= 25 bpm` (`status: 'ok'`); `peak_at_end` returns `insufficient_post_peak`, `postPeakSec = 30`, `peak_near_end`; chart `<= 600` (Desktop) / `<= 300` (Android) with peak preserved & null pause breaks; JSON omits `lat`/`lon`/`fileName` | `telemetry.test.ts`, `curveEngine.test.ts`, `activity.test.ts`, `CurveFeatureEngineTest.kt`, `HealthTelemetryFormatterCurveTest.kt` |
| **TC-1A-11** | US-1A.3 / Arch §5.1, §5.2 | Drive folder resolution, whole-Drive fallback, substring extension filter, pagination, HTTP 401/403/404/429/5xx, >50 MB abort | Picks newest matching folder; falls back to whole Drive (`searchedWholeDrive: true`); filters only `.fit`/`.tcx`/`.fit.gz`/`.tcx.gz`; 401 → `GoogleAuthExpiredError`; >50 MB rejected pre-download | `driveActivityFiles.test.ts`, `DriveActivityClientTest` |

### Phase 1B — Desktop Crystal UI, Cache & AI Coach Critique

| Test ID | Story / Spec Ref | Scenario & Input | Expected Result | Automated / Visual Verification |
|---|---|---|---|---|
| **TC-1B-01** | US-1B.1 / UI §3.1, §3.3, §3.8 | `WorkoutView` collapsed default, Drive auth-required banner, local `.fit`/`.tcx` upload, existing KPI/chart/table preservation | Starts collapsed (`aria-expanded="false"`); preserves 5 KPIs, 15-session chart, 20-column table; clicking `"Sync .fit/.tcx จาก Drive"` without token shows Thai auth banner; local file upload expands panel with loaded chart & metrics | `curveUi.test.tsx`, Live Vite + `openbot_browser` |
| **TC-1B-02** | US-1B.1 / Arch §5.4, §7.1 | Bounded `curveCache` (20 entries / 1.5 MB LRU, quota error resilience) & `curveMatchesWorkout` (`<= 3 min` Asia/Bangkok & `<= 10%` dist) | Drops `chart` first then oldest entry on limit; ignores `QuotaExceededError`; `"มีกราฟ"` chip appears only on matching `WorkoutEntry` rows and opens cached curve | `curveCache.test.ts`, `curveMatch.test.ts`, `curveUi.test.tsx` |
| **TC-1B-03** | US-1B.2 / UI §3.4, §5.1 | Synchronized Recharts `<ComposedChart>` (`alt` area, `hr`, inverted `pace` clipped at 15 min/km, dashed `cad`, `Peak` marker), series toggles, Light & Dark contrast | All 4 series toggles update `aria-pressed`; custom tooltip uses dark surface (`rgba(10,16,29,0.95)`) with explicit `#F8FAFC` / `#CBD5E1` inline text colors immune to Light Mode `.text-white` override | Live Vite + `openbot_browser` (Light & Dark), `curveFormat.test.ts` |
| **TC-1B-04** | US-1B.3 / UI §3.5, §3.6 | 3 behavioral badges, Terrain & Splits cards, Gemini REST client & deterministic offline fallback | Badge labels/tones match thresholds; no-key/offline/invalid-JSON returns deterministic Thai `CurveHeuristicCoach` output (`ออฟไลน์` / `ออฟไลน์ (AI ตอบไม่สมบูรณ์)`); `SettingsModal` stores key in `localStorage` only, masks to `••••last4`, sends via `x-goog-api-key` header only | `geminiCurveCoach.test.ts`, `curveHeuristicCoach.test.ts`, `curveUi.test.tsx`, Live Vite + `openbot_browser` |

### Phase 1C — Android Native Parity, Drive Fetch, Gemini & Crystal UI

| Test ID | Story / Spec Ref | Scenario & Input | Expected Result | Automated Test Location |
|---|---|---|---|---|
| **TC-1C-01** | Parity Gate / Arch §9.2 | All 23 shared fixtures in `app/src/test/resources/curve/` (`_manifest.json` + `expected/*.json`) | `CurveParityTest` passes with 0 mismatches: identical warnings, failure codes, and byte-exact `hh.curve.v1` JSON | `CurveParityTest.kt`, `curveParity.test.ts` |
| **TC-1C-02** | US-1C.1 / Arch §5.3 | `HealthHubGoogleDriveClient` query builders, folder newest-wins parser, filename classifier, >50 MB pre-flight rejection | Accurate Drive queries, client-side `.fit`/`.tcx`/`.gz` filter, and `DriveActivityException("TOO_LARGE")` prior to HTTP call | `DriveActivityClientTest` (`CurveRobolectricTests.kt`) |
| **TC-1C-03** | US-1C.2 / Arch §1.2, §7.2 | `HealthTelemetryFormatter` thin delegators + `CurveCacheStore` JSON LRU (30 files / 3 MB, corrupt file cleanup) + `CurveMatching` | Delegates cleanly to `domain/curve/*`; `CurveCacheStore` round-trips summary/chart/critique/lang and deletes corrupt files; `CurveMatching` matches Asia/Bangkok date + 10% distance | `HealthTelemetryFormatterCurveTest.kt`, `CurveCacheStoreTest` (`CurveRobolectricTests.kt`), `CurveSummaryJsonAndCoachTest.kt` |
| **TC-1C-04** | US-1C.3 / UI §4 | `GeminiService.critiqueWorkoutCurve` offline fallback (TH & EN), `InsightsScreen` `WorkoutCurveLabCard` & `CommandHeroAndAnalyticsSection` `WorkoutCurveQuickBanner`, debug APK build | Deterministic TH/EN offline critique when key absent; `assembleDebug` succeeds with 0 compilation errors | `GeminiCurveCritiqueTest` (`CurveRobolectricTests.kt`), `HealthTelemetryFormatterCurveTest.kt`, `./gradlew.bat assembleDebug` |

### Security, Secret Hygiene & Regression Gate

| Test ID | Requirement | Verification Method | Expected Result |
|---|---|---|---|
| **TC-SEC-01** | Room v7 & Migrations 1..7 untouched | `DatabaseVersionGuardTest` + `git diff 43cb909 -- app/.../AppDatabase.kt` | `AppDatabase.ALL_MIGRATIONS.size == 6`, `version = 7`, empty git diff |
| **TC-SEC-02** | Protected files & zero new runtime dependencies | `git diff 43cb909 -- desktop/package.json app/build.gradle.kts HuaweiHealthSyncManager.kt release-ota.yml otaService.ts HealthHubOtaUpdater.kt` | Empty diff across all 7 protected files |
| **TC-SEC-03** | Secret hygiene & `x-goog-api-key` header isolation | `git status --short` + grep `x-goog-api-key\|generativelanguage` in `desktop/src` | No `.env`, `healthhub-local.json`, `google-services.json`, `agconnect-services.json`, or keystore files; grep matches `geminiCurveCoach.ts` (and its `.test.ts`) only |
| **TC-SEC-04** | Full build & lint regression | `npm run typecheck && npm run lint && npm test && npm run build` + `.\gradlew.bat testDebugUnitTest assembleDebug` | Zero TypeScript, oxlint, Vite build, JUnit, or Gradle errors |

---

## 4. Release Gate Criteria

1. **Automated Tests:** 100% pass across all Desktop Vitest suites and Android JUnit/Robolectric suites (0 failures, 0 skipped assertions).
2. **TS ↔ Kotlin Parity:** 100% byte-identical match on all 23 fixtures in `CurveParityTest` and `curveParity.test.ts`.
3. **Desktop Visual Quality:** Verified in both Light and Dark themes with zero console/runtime errors, readable tooltips, accurate badges, and working Settings controls.
4. **Guardrails:** Zero secret leaks, zero changes to protected files/Room v7/20-column Sheets schema/OTA pipelines, zero critical or blocking defects.