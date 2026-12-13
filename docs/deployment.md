# Deployment & Release-Readiness Record: HealthHub Workout Curve Intelligence (`2026_HealthHub`)

- **Role:** Role 6 — DevOps / Release Engineer
- **Repository:** `D:\Develop\HealthHub` (branch `main`, baseline commit `43cb909`, releasing `v7.2.0` / `versionCode = 70200`)
- **Schema & Feature Scope:** Workout Curve Intelligence (`.fit` / `.tcx` / `.gz`, schema `hh.curve.v1`) across Desktop (`desktop/`) and Android (`app/`)
- **QA Gate Status:** **PASS / GO for `v7.2.0`** (`docs/qa-report.md` §1–§10, Fix Cycle 2/3 + post-DevOps `assembleRelease` & `:app:lintVitalRelease` audit)
- **Release Execution Scope:** Applied `v7.2.0` (`versionCode = 70200`) bump across `desktop/package.json`, `desktop/src/services/otaService.ts`, `desktop/src/services/otaAndDriveSync.test.ts`, and `app/build.gradle.kts`, added `.gitattributes` LF/binary fixture enforcement, and updated rollback storage key names (`DOC-01`) prior to tagging `v7.2.0`.
- **Record Date:** `2026-12-14`

---

## 1. Reference Baselines Verified

- Architecture specification: `docs/ARCHITECTURE_CURVE_ENGINE.md`
- QA/QC verification report: `docs/qa-report.md`
- CI / OTA release workflow: `.github/workflows/release-ota.yml`
- End-user & developer documentation: `README.md` (`Workout Curve Intelligence (.fit / .tcx)` section polished for end-to-end Huawei Watch GT6 -> Health Sync -> Google Drive -> Gmail OAuth -> HealthHub Desktop/Android -> optional Gemini API key & offline fallback)

---

## 2. Desktop Verification (`desktop/`)

- **Toolchain:** Node `v26.13.1`, npm `11.20.0`, TypeScript, Oxlint, Vitest `v3.2.7`, Vite `v6.4.6`
- **Command Run:** `cd D:\Develop\HealthHub\desktop && npm run typecheck && npm run lint && npm test && npm run build`

| Check | Command | Result | Observed Output |
|---|---|---|---|
| TypeScript | `npm run typecheck` (`tsc --noEmit`) | **PASS** | Exit code `0`, `0` type errors |
| Linter | `npm run lint` (`oxlint src`) | **PASS** | `0` warnings, `0` errors across `66` files (`96` rules, `23ms`) |
| Unit / UI / Parity Tests | `npm test` (`vitest run`) | **PASS** | `17` test files passed (`17`), `100` tests passed (`100`) in `7.50s` (incl. `curveParity.test.ts` across `23` fixtures and `curveUi.test.tsx` `6/6`) |
| Production Bundle | `npm run build` (`tsc --noEmit && vite build`) | **PASS** | `2087` modules transformed and built in `4.85s` |

### Built `desktop/dist` Bundle Artifacts
- `dist\index.html` (`1150` bytes)
- `dist\icon.ico` (`9421` bytes)
- `dist\assets\parse.worker-COON3VrY.js` (`26191` bytes — dedicated Web Worker bundle)
- `dist\assets\index-CD1-CmHR.js` (`298188` bytes)
- `dist\assets\index-BeLOOCGK.css` (`61616` bytes)
- `dist\assets\vendor-charts-D5pwRIhX.js` (`429754` bytes)
- `dist\assets\vendor-react-C83MwftR.js` (`223305` bytes)
- `dist\assets\vendor-icons-B_lcZUfy.js` (`25487` bytes)

- **CI Compatibility Note:** `desktop/package.json` updates `"version"` to `"7.2.0"` while `desktop/package-lock.json` remains untouched (verified compatible with CI `npm ci && npm run desktop:build` in `.github/workflows/release-ota.yml`). (`npm run desktop:build` / `electron-builder --win dir` is executed by CI `build-desktop-win` on `windows-latest` or locally on demand.)

---

## 3. Android Verification (`app/`)

- **Toolchain:** `JAVA_HOME = C:\Program Files\Android\Android Studio\jbr`, `ANDROID_HOME = %LOCALAPPDATA%\Android\Sdk`, Gradle `9.8.0`, AGP `9.1.1`, Kotlin `2.2.10`, Compile/Target SDK `API 36.1` (`minSdk = 26`)
- **Command Run:** `.\gradlew.bat testDebugUnitTest assembleDebug --console=plain`
- **Build Outcome:** **BUILD SUCCESSFUL in 20s** (`51` actionable tasks: `2` executed, `49` up-to-date)

### JUnit XML Verification (`app/build/test-results/testDebugUnitTest/*.xml`)
- **Aggregate:** **15 suites, 90 tests, 0 failures, 0 errors, 0 skipped**
  - `com.example.curve.CurveParityTest`: `1` test (`23/23` fixtures in `app/src/test/resources/curve/expected/_manifest.json` matched byte-for-byte against TypeScript `hh.curve.v1` JSON)
  - `com.example.curve.DatabaseVersionGuardTest`: `1` test (verified `AppDatabase` stays at `version = 7` with `ALL_MIGRATIONS.size == 6`)
  - `com.example.curve.CurveFeatureEngineTest`: `17` tests
  - `com.example.curve.FitDecoderTest`: `11` tests
  - `com.example.curve.TcxParserTest`: `9` tests
  - `com.example.curve.CurveSummaryJsonAndCoachTest`: `7` tests
  - `com.example.curve.DriveActivityClientTest`: `5` tests
  - `com.example.curve.HealthTelemetryFormatterCurveTest`: `4` tests
  - `com.example.curve.CurveCacheStoreTest`: `3` tests
  - `com.example.curve.GeminiCurveCritiqueTest`: `2` tests
  - `com.example.ExampleRobolectricTest`: `14` tests
  - `com.example.HealthHubOtaAndDriveConfigTest`: `5` tests
  - `com.example.AiSnapAndSheetSyncBugFixTest`: `4` tests
  - `com.example.MedicalHubAndRolloverTest`: `4` tests
  - `com.example.DateNormalizerTest`: `3` tests
- **Built Artifact:** `app\build\outputs\apk\debug\app-debug.apk` (`23424597` bytes). Signed release APK (`assembleRelease`) runs in CI job `build-android` using GitHub Actions keystore secrets.

---

## 4. OTA Pipeline & Protected Files Integrity

All 8 protected files show **0 diff lines** against `43cb909` (`git diff 43cb909` and `git status --porcelain` empty, working-tree git blobs identical to `43cb909`):

| Protected Path | Verification | SHA-256 |
|---|---|---|
| `.github/workflows/release-ota.yml` | Unchanged (`0` diff; triggers `push.tags: v*` & `workflow_dispatch`) | `FAE7A6286E2EF52F0B54C860E5E9E8EB7F936037E248B04B7AF7AFCDEBD03553` |
| `desktop/package.json` | Version bumped `7.1.0` -> `7.2.0`; scripts & deps intact | (release bump applied) |
| `desktop/package-lock.json` | Unchanged (`0` diff; `npm ci` lockfile intact) | `436A9E279C228B63806D1C4EF7C509B328B229848BFEEC33777D2F91EB0F90A4` |
| `app/build.gradle.kts` | Fallback version bumped `701`/`7.1.0` -> `70200`/`7.2.0` | (release bump applied) |
| `app/src/main/java/com/example/data/remote/HealthHubOtaUpdater.kt` | Unchanged (`0` diff) | `D06616A8AA87FCE0DAF89C98132FD7270BC7268AFD49FD4DF463FE0BE68AFEBA` |
| `desktop/src/services/otaService.ts` | Unchanged (`0` diff) | `1E43CFC037997D6C466E91DAFFA0B3044A0E025BE5A7602936694BF22D562745` |
| `app/src/main/java/com/example/data/local/AppDatabase.kt` | Unchanged (`0` diff; `version = 7`, `MIGRATION_1_2`..`MIGRATION_6_7`) | `A819AD66340C71A3EB2D303867130229BC0C77B8935A60AEEFDE5A7A1B06D730` |
| `app/src/main/java/com/example/data/health/HuaweiHealthSyncManager.kt` | Unchanged (`0` diff; outbound HMS push isolated) | `2E5D8AE7AE772EBD4E3E5AA9A3032D896C0C50D7691988A9E70265F93EFA3BA9` |

---

## 5. Secret & Git Hygiene Audit

- **Git State:** `HEAD` remains on `main` at `43cb909` with **0 staged files**, **0 commits**, **0 tags**, and **0 pushes** performed.
- **Sensitive Files Check (`git status --porcelain -uall`):** **0** occurrences of `.env`, `.env.*`, `desktop/healthhub-local.json`, `google-services.json`, `agconnect-services.json`, `*.jks`, `*.keystore`, `*.pem`, `*.key`, `*.p12`, or `*.pfx` in modified or untracked files.
- **Secret Pattern Scan:** Regex scan across all modified and untracked text files for Google API keys (`AIza...`), OAuth access tokens (`ya29....`), OAuth client secrets (`GOCSPX-...`), GitHub tokens (`ghp_...`, `github_pat_...`), and private key PEM headers returned **0 matches**.
- **Desktop Gemini Header Isolation:** `x-goog-api-key|generativelanguage` scan across `desktop/src` matches only `desktop/src/services/geminiCurveCoach.ts` (line 16 endpoint constant, line 105 `x-goog-api-key` header) and `desktop/src/services/geminiCurveCoach.test.ts` (asserting key stays in header and absent from URL).

---

## 6. Release Procedure & Rollback Runbook

### 6.1 Publishing a Release (Human Owner)
1. Review working-tree changes (`git status` and `git diff`), then stage and commit on `main`.
2. Optional local Windows Electron sanity build:
   ```powershell
   cd D:\Develop\HealthHub\desktop
   npm ci
   npm run desktop:build
   ```
3. Trigger `.github/workflows/release-ota.yml` by pushing an annotated version tag (e.g. `git tag -a v7.2.0 -m "Release v7.2.0: HealthHub Workout Curve Intelligence" && git push origin v7.2.0`) or dispatching the workflow manually via GitHub Actions `workflow_dispatch` with `tag_name`.
4. Confirm CI produces both release assets on the GitHub Release page:
   - `HealthHub-<tag>-android.apk` (signed release APK built after `testDebugUnitTest`)
   - `HealthHub-<tag>-pc-portable.zip` (Windows portable `release\win-unpacked\*` archive built after `typecheck`, `lint`, `test`, and `desktop:build`)

### 6.2 Rollback Procedure
- **Database & Sheets Impact:** **Zero migration rollback required.** Android Room stays at `v7` (`ALL_MIGRATIONS` `1..7` unchanged), and all 14 Google Sheets tabs remain untouched. Curve summaries and critiques live strictly in ephemeral client caches (`localStorage` key `healthhub_curve_cache_v1` — plus optional `healthhub_hs_activity_folder_v1`, `healthhub_hs_activity_folder_name_v1`, `healthhub_gemini_api_key_v1`, and `healthhub_gemini_model_v1` — on Desktop; `filesDir/curve_cache/` JSON files on Android), which can be safely ignored or cleared independently.
- **Before Commit (Working Tree Only):** Discard specific files with `git restore <path>` (or remove untracked curve files after owner confirmation).
- **After Commit / Before Tag:** Revert the feature commit on `main` via `git revert <commit-sha>`.
- **After Tag / OTA Published:**
  1. Revert the commit on `main` (`git revert <commit-sha>`).
  2. Delete or mark the faulty GitHub Release as pre-release/draft in GitHub UI so OTA clients stop resolving it as latest, and push a higher patch tag (e.g. `v7.2.1`) from the reverted `main` commit so already-updated clients receive a forward OTA update cleanly without requiring app uninstall.

---

## 7. Remaining Manual Acceptance Checks (`ARCHITECTURE_CURVE_ENGINE.md` §9.4)

The following checks require real user credentials and physical Huawei Watch GT6 data exported by Health Sync:

1. **Live Drive Discovery & Speed:** Sign in with Gmail OAuth on Desktop and Android and confirm one real Huawei Watch GT6 export in Google Drive `Health Sync Activities` lists and loads within `3 s` on Wi-Fi (confirming the live folder name matches `Health Sync Activities` or setting a custom folder name in Desktop Settings).
2. **Drive vs Local Dropzone Parity:** Drop the exact same exported `.fit`/`.tcx` file locally onto Desktop `WorkoutCurvePanel` and confirm an identical `hh.curve.v1` summary.
3. **Gemini Key & Offline Fallback UI:** With no Gemini key set, confirm the offline heuristic critique displays with the offline badge; with a valid key configured, confirm live Gemini critique displays the exact active Gemini model badge on both Desktop and Android.
4. **Cross-Platform Badge & Physical Android Spot-Check:** Confirm identical metric badge values between Desktop and Android for the same real GT6 workout file, and verify touch scrubbing and TH/EN labels on a physical Android device or emulator.
