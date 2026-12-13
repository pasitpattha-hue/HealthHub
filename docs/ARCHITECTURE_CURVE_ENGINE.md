# Architecture: HealthHub Workout Curve Engine (`2026_HealthHub`)

- **Owner:** Role 2 — System Architect / Tech Lead
- **Inputs:** `docs/PROJECT_PLAN.md` (Role 1), source audit of baseline `43cb909` (`main`, v7.1.0)
- **Status:** Approved at Human Approval Gate (2026-12-14). Locked for Role 4 implementation.
- **Applies to:** Phase 1A (Desktop parser, engine, Drive fetch), Phase 1B (Desktop overlay and AI coach), Phase 1C (Android parity)

> Keywords: **MUST** = required for acceptance, **SHOULD** = strong default (a deviation needs a note in the PR), **MAY** = optional.

---

## 0. Decisions at a Glance

| # | Decision | Rationale |
|---|----------|-----------|
| D1 | **Our own minimal FIT decoder** in TypeScript and Kotlin (about 350 LOC each). Only the `file_id`, `session`, `lap`, `record`, `event` and `sport` messages are decoded; all other messages are skipped by size. **No new runtime dependency.** | `fit-file-parser@6.2.12` needs the `buffer` polyfill (a Node global) and is about 1.6 MB unpacked. `@garmin/fitsdk@21.223.0` is about 1.5 MB unpacked, has a non-MIT license, and has no matching Kotlin artifact. A shared spec on both platforms keeps the results identical. |
| D2 | TCX is parsed with built-in XML parsers: `DOMParser` (Desktop renderer and jsdom in Vitest) and `javax.xml.parsers.SAXParser` (Android and the plain JVM). External entities and DTDs are disabled. | No dependency. SAX keeps Android memory flat for large files. |
| D3 | The curve engine lives in **new pure modules**, which `telemetry.ts` and `HealthTelemetryFormatter.kt` re-export or delegate to. | `HealthTelemetryFormatter.kt` imports UI theme and ViewModel types, so pure-JVM JUnit tests on it are awkward. `telemetry.ts` is already 490 lines. |
| D4 | **Room stays at v7.** Curve summaries and critiques are cached in app-private JSON files (Android) and `localStorage` (Desktop). Raw samples are **never** persisted or sent to Sheets. | Meets the hard boundaries: Room migrations `1..7`, the 20-column `🏃 WORKOUT` tab and the other 13 tabs stay unchanged. |
| D5 | Drive discovery uses the existing `drive.readonly` token. It looks for the default Health Sync folder **`Health Sync Activities`** first, then falls back to a search by file extension. | No new OAuth scope. The extension fallback still works when the folder name differs. |
| D6 | Desktop Gemini runs as a direct REST call from the renderer. The key is sent in the `x-goog-api-key` **header**, never in the URL. The key is stored only in `localStorage`. | Matches Android's `generateContent` convention. Keeps the key out of URLs and logs, and out of `healthhub-local.json` (see §5.1). |
| D7 | Every AI path has a **deterministic offline heuristic critique** in Thai, built from the same compact JSON. | Works with no key or no network, and gives QA a stable result to test. |
| D8 | Inbound `.fit`/`.tcx` handling is **separate from** `HuaweiHealthSyncManager.kt`, which stays outbound-only (nutrition and weight push). | Single responsibility. There is no risk of regressions in the HMS push. |

```mermaid
flowchart LR
  W["Huawei Watch GT6"] --> HH["Huawei Health"] --> HS["Health Sync"]
  HS --> HC["Health Connect (existing)"]
  HS --> GD["Google Drive: Health Sync Activities/*.fit|*.tcx"]
  GD -->|"drive.readonly, alt=media"| DF["Drive Activity Fetcher"]
  LF["Local dropzone / file picker"] --> PR
  DF --> PR["Activity Parser (FIT / TCX)"]
  PR --> NS["NormalizedSession + TelemetrySample[]"]
  NS --> CE["Curve Feature Engine"]
  CE --> CS["CurveSummary JSON (hh.curve.v1)"]
  CE --> CH["ChartPoint[] (downsampled)"]
  CS --> AI{"Gemini key + online?"}
  AI -->|yes| GM["Gemini generateContent"]
  AI -->|no or error| OH["Offline heuristic critique"]
  GM --> CC["CurveCritique"]
  OH --> CC
  CS --> CA[("Local cache: summary + critique")]
  CC --> CA
  HHS["HuaweiHealthSyncManager (outbound HMS push only)"] -.unchanged.-> HMS["HMS Health Kit"]
```

---

## 1. Module Layout (new files are marked NEW)

### 1.1 Desktop (`desktop/src/`)

| Path | Kind | Responsibility |
|------|------|----------------|
| `types/health.ts` | EXTEND (additive) | Curve types (§2.1). Existing interfaces are not changed. |
| `utils/activity/fitDecoder.ts` | NEW | Binary FIT decoder: `Uint8Array` → raw message lists (§3.2) |
| `utils/activity/tcxParser.ts` | NEW | TCX XML → raw trackpoints (§3.3) |
| `utils/activity/normalizeSession.ts` | NEW | Raw → `NormalizedSession` (§3.4) |
| `utils/activity/index.ts` | NEW | `parseActivityFile(bytes, fileName): ActivityParseResult` (format sniffing + gzip) |
| `utils/curveEngine.ts` | NEW | Feature extraction, `CurveSummary` builder, downsampler (§4) |
| `utils/curveHeuristicCoach.ts` | NEW | Offline Thai critique (§6.3) |
| `utils/telemetry.ts` | EXTEND | `export { buildCurveSummary, downsampleForChart } from './curveEngine'` only. Existing functions stay unchanged. |
| `utils/parsers.ts` | EXTEND (optional) | `export { parseActivityFile } from './activity'`. Sheet parsers stay unchanged. |
| `services/driveActivityFiles.ts` | NEW | Drive list and download (§5.2). Reuses `getActiveGoogleAccessToken()` and `GoogleAuthExpiredError`. |
| `services/geminiCurveCoach.ts` | NEW | Gemini REST client and key storage helpers (§6.1) |
| `services/curveCache.ts` | NEW | Bounded `localStorage` cache (§7.1) |
| `components/views/WorkoutView.tsx` | EXTEND (Phase 1B) | Hosts the new panel. Existing filters, KPIs, chart and table stay unchanged. |
| `components/modals/SettingsModal.tsx` | EXTEND (Phase 1B) | Gemini key and model fields (§6.1) |

> `googleDriveAuth.ts` itself is **not** modified. Scopes already include `drive.readonly`.

### 1.2 Android (`app/src/main/java/com/example/`)

| Path | Kind | Responsibility |
|------|------|----------------|
| `data/health/HealthSyncModels.kt` | EXTEND (additive) | Curve data classes (§2.2). Existing classes stay unchanged. |
| `domain/curve/FitDecoder.kt` | NEW | Same spec as the TS decoder. Pure Kotlin, **no `android.*` imports**. |
| `domain/curve/TcxParser.kt` | NEW | SAX-based, XXE-hardened |
| `domain/curve/SessionNormalizer.kt` | NEW | Same rules as `normalizeSession.ts` |
| `domain/curve/CurveFeatureEngine.kt` | NEW | Same algorithms and rounding as `curveEngine.ts` |
| `domain/curve/CurveSummaryJson.kt` | NEW | `org.json` serialization of `hh.curve.v1` (stable key order) |
| `domain/curve/CurveHeuristicCoach.kt` | NEW | Offline critique (Thai and English) |
| `domain/HealthTelemetryFormatter.kt` | EXTEND | Thin delegators such as `buildCurveSummary(session) = CurveFeatureEngine.build(session)` |
| `data/remote/HealthHubGoogleDriveClient.kt` | EXTEND | `listHealthSyncActivityFiles()` and `downloadActivityFile()` (§5.3) |
| `data/remote/GeminiService.kt` | EXTEND | `suspend fun critiqueWorkoutCurve(...)` (§6.2) |
| `data/local/CurveCacheStore.kt` | NEW | `filesDir/curve_cache/` JSON LRU (§7.2). **Not Room.** |
| `data/health/HuaweiHealthSyncManager.kt` | **UNCHANGED** (KDoc note only, optional) | Stays outbound-only (§5.4) |

> `org.json` ships with Android. For pure-JVM tests it is stubbed unless Robolectric runs, so `CurveSummaryJson` tests MUST run under Robolectric (already a `testImplementation`) **or** the engine tests MUST assert on the data classes and test only serialization under Robolectric. Recommended: engine tests on data classes (plain JUnit), plus one Robolectric serialization test.

---

## 2. Type Extensions (additive only)

### 2.1 TypeScript (`desktop/src/types/health.ts`, appended)

```ts
// ---------- Activity file ingestion ----------
export type ActivityFileFormat = 'fit' | 'tcx';
export type ActivitySource = 'drive' | 'local';
export type ActivitySport = 'running' | 'trail_running' | 'walking' | 'hiking' | 'cycling' | 'treadmill' | 'other';

/** One normalized ~1 Hz sample. A null field means missing or invalid. Values are never fabricated. */
export interface TelemetrySample {
  timestamp: number;        // epoch ms (UTC)
  elapsedSec: number;       // wall-clock seconds since the first sample
  movingSec: number;        // cumulative seconds, excluding pause gaps
  segment: number;          // increments after each pause gap (0-based)
  hr: number | null;        // bpm, 30..230
  speedMps: number | null;  // m/s, 0..30
  paceMinKm: number | null; // min/km, derived; null when speed < 0.5 m/s or pace > 30
  cadenceSpm: number | null;// steps/min (both feet), 0..260
  altitudeM: number | null; // m, -500..9000 (raw; smoothing happens in the engine)
  distanceM: number | null; // cumulative m, non-decreasing
  lat?: number | null;      // degrees (kept for future map support; not sent to AI)
  lon?: number | null;
}

export interface ActivitySessionMeta {
  id: string;                    // `${source}:${driveFileId|sha256-16}`
  source: ActivitySource;
  format: ActivityFileFormat;
  fileName: string;
  driveFileId?: string;
  driveModifiedTime?: string;
  sport: ActivitySport;
  startTimeIso: string;          // UTC ISO-8601
  totalElapsedSec: number;
  totalMovingSec: number;
  totalDistanceM: number | null;
  deviceHint?: string;           // e.g. FIT file_id manufacturer/product if present
  isIndoor: boolean;             // true when there is no GPS and the distance came from the device/accelerometer only, or sport === 'treadmill'
}

export interface ChannelCoverage {        // % of moving time with valid values
  hrPct: number; speedPct: number; cadencePct: number; altitudePct: number; distancePct: number;
}

export type ParseWarningCode =
  | 'CRC_MISMATCH' | 'TRUNCATED' | 'CHAINED_FIT_IGNORED' | 'TIMESTAMP_REORDERED'
  | 'DUPLICATE_TIMESTAMPS' | 'CADENCE_DOUBLED' | 'SPEED_DERIVED_FROM_DISTANCE'
  | 'DISTANCE_DERIVED_FROM_SPEED' | 'OUT_OF_RANGE_VALUES_DROPPED';

export type ParseErrorCode =
  | 'EMPTY_FILE' | 'TOO_LARGE' | 'UNSUPPORTED_FORMAT' | 'CORRUPT_HEADER'
  | 'XML_INVALID' | 'NO_RECORDS' | 'GZIP_FAILED';

export interface NormalizedSession {
  meta: ActivitySessionMeta;
  samples: TelemetrySample[];
  coverage: ChannelCoverage;
  warnings: ParseWarningCode[];
}

export type ActivityParseResult =
  | { ok: true; session: NormalizedSession }
  | { ok: false; error: ParseErrorCode; messageTh: string };

// ---------- Curve features ----------
export type MetricStatus =
  | 'ok' | 'too_short' | 'insufficient_hr' | 'insufficient_speed' | 'insufficient_cadence'
  | 'no_altitude' | 'no_distance' | 'insufficient_post_peak' | 'zero_baseline';

export interface CurveSplit {
  i: number;                    // 1-based
  kind: 'km' | 'quarter';
  partial: boolean;             // last km split shorter than 1000 m
  distM: number | null;
  durSec: number;               // moving seconds
  pace: number | null;          // min/km, 2 dp
  hr: number | null;            // avg bpm, int
  cad: number | null;           // avg spm, int
  gainM: number; lossM: number; // int
  gradePct: number | null;      // avg grade, 1 dp
}

export interface TerrainBucket {
  sec: number; pctTime: number; distM: number | null;
  pace: number | null; hr: number | null; cad: number | null; gradePct: number | null;
}

export interface CurveSummary {             // == compact JSON contract (§4.8)
  schema: 'hh.curve.v1';
  session: {
    sport: ActivitySport; indoor: boolean; startIso: string;
    movingSec: number; elapsedSec: number; distM: number | null;
    avgPace: number | null; avgHr: number | null; maxHr: number | null; avgCad: number | null;
    gainM: number | null; lossM: number | null;
    coverage: ChannelCoverage;
  };
  splits: CurveSplit[];
  cardiacDrift: { pct: number | null; status: MetricStatus; ef1: number | null; ef2: number | null; terrainConfounded: boolean };
  terrain: { status: MetricStatus; up: TerrainBucket | null; flat: TerrainBucket | null; down: TerrainBucket | null };
  cadenceDecay: {
    pct: number | null; status: MetricStatus; first20: number | null; last20: number | null;
    overstride: { status: MetricStatus; flag: boolean; downCad: number | null; flatCad: number | null; downStrideM: number | null; flatStrideM: number | null };
  };
  hrRecovery60s: { dropBpm: number | null; status: MetricStatus; peakHr: number | null; peakAtSec: number | null; hrAt60: number | null; postPeakSec: number };
  flags: string[];                          // machine flags, e.g. 'positive_split', 'late_fade', 'hr_dropout'
}

export interface ChartPoint {               // downsampled, for Recharts
  t: number;                                // movingSec (bucket centre)
  dKm: number | null; hr: number | null; pace: number | null;
  cad: number | null; alt: number | null; grade: number | null;
}

export interface CurveCritique {
  source: 'gemini' | 'offline';
  model?: string;
  headlineTh: string;
  pacingTh: string;
  terrainTh: string;
  fatigueTh: string;
  recommendationsTh: string[];   // 1..3 items
  createdAtIso: string;
}
```

**Compatibility:** `WorkoutEntry`, `AllTelemetryState` and all sheet types are untouched. The new types are opt-in, and the new state lives only in `WorkoutView` local state (or a new hook). `AllTelemetryState` gets **no** new required field, so backup export/import (`exportBackup.ts`) keeps working byte-for-byte.

### 2.2 Kotlin (`HealthSyncModels.kt`, appended)

The data classes mirror §2.1 one-to-one, with Kotlin names and nullable `Double?` / `Int?`:

```kotlin
enum class ActivityFileFormat { FIT, TCX }
enum class ActivitySource { DRIVE, LOCAL }
enum class ActivitySport { RUNNING, TRAIL_RUNNING, WALKING, HIKING, CYCLING, TREADMILL, OTHER }
enum class MetricStatus { OK, TOO_SHORT, INSUFFICIENT_HR, INSUFFICIENT_SPEED, INSUFFICIENT_CADENCE,
    NO_ALTITUDE, NO_DISTANCE, INSUFFICIENT_POST_PEAK, ZERO_BASELINE }

data class TelemetrySample(
    val timestampMs: Long, val elapsedSec: Double, val movingSec: Double, val segment: Int,
    val hr: Int?, val speedMps: Double?, val paceMinKm: Double?, val cadenceSpm: Int?,
    val altitudeM: Double?, val distanceM: Double?, val lat: Double? = null, val lon: Double? = null
)
data class ActivitySessionMeta(/* same fields as TS */)
data class ChannelCoverage(val hrPct: Double, val speedPct: Double, val cadencePct: Double,
    val altitudePct: Double, val distancePct: Double)
data class NormalizedSession(val meta: ActivitySessionMeta, val samples: List<TelemetrySample>,
    val coverage: ChannelCoverage, val warnings: List<String>)
sealed class ActivityParseResult {
    data class Success(val session: NormalizedSession) : ActivityParseResult()
    data class Failure(val code: String, val messageTh: String) : ActivityParseResult()
}
data class CurveSplit(/* i, kind, partial, distM, durSec, pace, hr, cad, gainM, lossM, gradePct */)
data class TerrainBucket(/* ... */)
data class CurveSummary(/* mirrors TS, schema = "hh.curve.v1" */)
data class CurveCritique(val source: String, val model: String?, val headlineTh: String,
    val pacingTh: String, val terrainTh: String, val fatigueTh: String,
    val recommendationsTh: List<String>, val createdAtIso: String)
data class DriveActivityFile(val id: String, val name: String, val mimeType: String,
    val sizeBytes: Long?, val modifiedTime: String, val format: ActivityFileFormat, val gzipped: Boolean)
```

- These are plain data classes, **not `@Entity`**. `AppDatabase.entities`, `version = 7` and `ALL_MIGRATIONS` stay unchanged.
- `WorkoutEntity` (Room) and `HealthSyncResult` stay unchanged.

---

## 3. `.fit` / `.tcx` Parsing Strategy

### 3.1 Entry point, sniffing, limits

`parseActivityFile(bytes: Uint8Array, fileName: string): Promise<ActivityParseResult>` (Kotlin: `ActivityFileParser.parse(bytes: ByteArray, fileName: String)`).

1. `bytes.length == 0` → `EMPTY_FILE`. `bytes.length > 50 MB` (after gunzip, too) → `TOO_LARGE`.
2. Gzip magic `1F 8B` → gunzip first. Desktop uses `DecompressionStream('gzip')` (Chromium, Electron 45). Android uses `GZIPInputStream`, bounded to 50 MB. Failure → `GZIP_FAILED`.
3. FIT when byte[8..11] == ASCII `.FIT` (header size 12 or 14). TCX when the first 512 decoded chars (BOM stripped) contain `<TrainingCenterDatabase`. Otherwise `UNSUPPORTED_FORMAT`. **The file extension is a hint only.**
4. Parsing MUST NOT throw out of the entry point. Every exception maps to a `ParseErrorCode` with a Thai message (§8.3).
5. On Desktop, parsing runs on the main thread for files up to 5 MB. Larger files SHOULD be parsed in a Vite module Web Worker (`new Worker(new URL('./activity/parse.worker.ts', import.meta.url), { type: 'module' })`). On Android, parsing runs on `Dispatchers.Default`.

### 3.2 Minimal FIT decoder (shared spec, TS and Kotlin)

**File header:** byte0 = header size (12|14), byte1 = protocol version, bytes2-3 = profile version (LE), bytes4-7 = data size (LE uint32), bytes8-11 = `.FIT`, bytes12-13 = header CRC (when size is 14). `dataSize` larger than the remaining bytes → decode what is available and add warning `TRUNCATED`.

**Record header byte:**
- `bit7 == 0` → normal header: `bit6` = definition message, `bit5` = developer data flag (definitions only), `bits0-3` = local message type (0..15).
- `bit7 == 1` → compressed timestamp header: `bits5-6` = local type (0..3), `bits0-4` = time offset. Timestamp = `lastTs + ((offset - (lastTs & 0x1F)) & 0x1F)`. Every decoded timestamp field updates `lastTs`.

**Definition message:** reserved(1), architecture(1: 0 = LE, 1 = BE), global message number(2, in that endianness), field count(1), then `count × {fieldDefNum(1), size(1), baseType(1)}`. When the developer flag is set: devFieldCount(1) + `n × 3` bytes, whose total size is **skipped** in data messages. Definitions are stored in `localDefs[0..15]`. A data message whose local type has no definition → stop decoding and add warning `TRUNCATED`; keep what was decoded so far.

**Base types and invalid sentinels (MUST be treated as null):** enum/uint8 `0xFF`, sint8 `0x7F`, uint16 `0xFFFF`, sint16 `0x7FFF`, uint32 `0xFFFFFFFF`, sint32 `0x7FFFFFFF`, uint8z/uint16z/uint32z `0`. Fields with a size that does not match the base type, and array fields, are read only when needed. Otherwise they are skipped.

**Decoded messages and fields** (scale/offset: value = raw / scale − offset):

| Global # | Message | Fields used |
|---|---|---|
| 0 | file_id | 0 type, 1 manufacturer, 2 product, 4 time_created |
| 12 | sport | 0 sport, 1 sub_sport |
| 18 | session | 0 event, 2 start_time, 5 sport, 6 sub_sport, 7 total_elapsed_time (/1000 s), 8 total_timer_time (/1000 s), 9 total_distance (/100 m) |
| 19 | lap | 2 start_time, 7, 8, 9 (same scales). Used only as a fallback for pause detection. |
| 20 | record | 253 timestamp, 0 position_lat, 1 position_long (semicircles × 180/2³¹), 2 altitude (/5 − 500 m), 3 heart_rate (bpm), 4 cadence (rpm), 53 fractional_cadence (/128), 5 distance (/100 m), 6 speed (/1000 m/s), 73 enhanced_speed (/1000), 78 enhanced_altitude (/5 − 500) |
| 21 | event | 253 timestamp, 0 event (0 = timer), 1 event_type (0 start, 1 stop, 4 stop_all) |

- **Time base:** FIT timestamps are seconds since `1989-12-31T00:00:00Z`, so `epochMs = (fitTs + 631065600) * 1000`.
- **Precedence:** `enhanced_speed` over `speed`, and `enhanced_altitude` over `altitude`.
- **Sport mapping:** 1 running (sub_sport 3 trail → `trail_running`, 1 treadmill → `treadmill`), 11 walking, 17 hiking, 2 cycling, else `other`.
- **CRC:** compute the FIT CRC-16 (nibble table `0x0000,0xCC01,0xD801,…`) over header plus data. A mismatch adds warning `CRC_MISMATCH` and **does not reject the file** (Health Sync re-encodes, and dropping the data is worse than showing it with a warning).
- **Chained FIT** (bytes left after `headerSize + dataSize + 2`): decode only the first file and add warning `CHAINED_FIT_IGNORED`.
- Developer data fields, `hrv`, `device_info`, `gps_metadata` and all unknown messages are skipped by size. The decoder MUST never allocate per unknown field.

**Why not a library (evaluation):**

| Option | Browser/Electron renderer | Size | Deps / license | Kotlin parity |
|---|---|---|---|---|
| `fit-file-parser@6.2.12` | Needs the `buffer` polyfill (Node global) | ~1.6 MB unpacked | `buffer` / MIT | — |
| `@garmin/fitsdk@21.223.0` | ✓ (ESM) | ~1.5 MB unpacked (full profile) | none / Garmin FIT SDK license (review needed) | — (separate Java SDK, different API) |
| **Own minimal decoder** | ✓ (`DataView`, no globals) | ~10 KB source | none / repo license | ✓ same spec, same tests |

`@garmin/fitsdk` MAY be added later as a **devDependency test oracle** only, to cross-check our decoder on fixture files. That needs separate approval because it changes `package.json`.

### 3.3 TCX parsing

- **Desktop:** `new DOMParser().parseFromString(text, 'application/xml')`. If the result contains a `parsererror` element → `XML_INVALID`. DOMParser does not fetch external entities. Reject any text containing `<!DOCTYPE` (defense in depth).
- **Android:** `SAXParserFactory` with `setNamespaceAware(true)`, feature `http://apache.org/xml/features/disallow-doctype-decl = true` (wrapped in `runCatching`, with a fallback that disables `external-general-entities` and `external-parameter-entities`). SAX keeps memory proportional to output, not to the DOM.
- **Elements (namespace-agnostic, match by local name):** `Activity@Sport` (Running|Biking|Other), `Lap@StartTime`, `Trackpoint/Time` (ISO-8601), `HeartRateBpm/Value`, `DistanceMeters`, `AltitudeMeters`, `Position/LatitudeDegrees|LongitudeDegrees`, `Cadence` (rpm), and the extension `TPX/Speed` (m/s) and `TPX/RunCadence` (rpm, one foot).
- **Pause detection** is based on time gaps only (TCX has no timer events). Separate `<Track>` elements inside a lap also start a new segment.

### 3.4 Normalization rules (`normalizeSession`, identical on both platforms)

Applied in this order:

1. **Order and dedupe:** stable-sort by timestamp (add warning `TIMESTAMP_REORDERED` when needed). When timestamps are equal, merge the samples field by field, so the later non-null value wins (add warning `DUPLICATE_TIMESTAMPS`).
2. **Range validation → null:** hr ∉ [30,230], speed ∉ [0,30], cadence ∉ [0,260] (after doubling), altitude ∉ [−500,9000], distance < 0 (add warning `OUT_OF_RANGE_VALUES_DROPPED`, at most once).
3. **Cadence unit:** FIT `cadence + fractional_cadence` and TCX `RunCadence` are **one-foot rpm**. For sports running, trail_running, treadmill, walking and hiking, multiply by 2 (spm). Safety net: if the sport is running-type and the median of non-zero cadence is below 120, assume one-foot rpm and double it (add warning `CADENCE_DOUBLED`). Cycling cadence stays rpm.
4. **Distance monotonic:** if `d[i] < d[i-1]`, set `d[i] = null`. Missing distance with valid speed is derived as `d = Σ speed·dt` (only when ≥ 80% of samples lack distance; add warning `DISTANCE_DERIVED_FROM_SPEED`).
5. **Speed derivation:** when speed is null but distance exists, `speed = Δd/Δt` over a centred 5 s window (add warning `SPEED_DERIVED_FROM_DISTANCE`).
6. **Pause gaps:** a gap means `t[i] − t[i−1] > 10 s`, **or** time between a FIT timer `stop`/`stop_all` and the next `start`. Each gap increments `segment`, and the gap time does **not** count toward `movingSec`. Samples are never interpolated across a gap. Charts get a null point to break the line (§4.9).
7. **Stationary within a segment:** speed < 0.5 m/s gives `paceMinKm = null`. These samples still count as moving time (for example a hill hike stop of under 10 s). A pace above 30 min/km also gives null.
8. **Derived fields:** `elapsedSec = (t − t0)/1000`. `movingSec` = cumulative `min(dt, 10)` within segments. `paceMinKm = 1000 / speed / 60`.
9. **Sample weights** (used by all averages): `w_i = clamp(t[i+1] − t[i], 0, 5) s`. The last sample of a segment gets `w = 1`. Gap intervals get `w = 0`. **All averages are time-weighted over samples where the channel is non-null.**
10. **Coverage:** `channelPct = Σ w_i[channel non-null] / Σ w_i × 100`, 1 dp.
11. **Dropout policy:** values are never forward-filled in `samples`. Each metric declares a minimum coverage within its own window (§4). Below the minimum, it returns `null` with a `status`. A channel with coverage under 60% adds a flag such as `hr_dropout`.
12. **Result:** if fewer than 30 valid samples remain, or `totalMovingSec` is under 60 → `NO_RECORDS`.
13. **Indoor:** `isIndoor = (no lat/lon in ≥ 95% of samples) || sport === 'treadmill'`.

---

## 4. Curve Feature Extraction (`curveEngine.ts` ≡ `CurveFeatureEngine.kt`)

All constants live in one exported object, `CURVE_CONSTANTS`, mirrored on both platforms. QA tests MUST import the constants rather than hardcode them.

```ts
export const CURVE_CONSTANTS = {
  PAUSE_GAP_SEC: 10, MAX_WEIGHT_SEC: 5, MIN_SPEED_MPS: 0.5,
  ALT_MEDIAN_WINDOW: 5, GRADE_HALF_WINDOW_M: 25, GRADE_MIN_RUN_M: 10, GRADE_CLAMP_PCT: 45,
  ELEV_HYSTERESIS_M: 3, UPHILL_PCT: 3, DOWNHILL_PCT: -3,
  KM_SPLIT_MIN_TOTAL_M: 2000, KM_SPLIT_MIN_DIST_COVERAGE: 80, PARTIAL_SPLIT_MIN_M: 200, MAX_SPLITS: 60,
  DRIFT_WARMUP_MAX_SEC: 600, DRIFT_WARMUP_FRAC: 0.10, DRIFT_MIN_SEC: 1200, MIN_COVERAGE_PCT: 60,
  DRIFT_TERRAIN_CONFOUND_M: 50,
  CADENCE_MIN_SESSION_SEC: 600, CADENCE_MIN_SPEED_MPS: 1.0, OVERSTRIDE_MIN_DOWNHILL_SEC: 120,
  OVERSTRIDE_CAD_DROP_PCT: 3, OVERSTRIDE_STRIDE_GAIN_PCT: 10,
  PEAK_SMOOTH_SEC: 5, RECOVERY_SEC: 60, RECOVERY_WINDOW_HALF_SEC: 5,
  CHART_MAX_POINTS_DESKTOP: 600, CHART_MAX_POINTS_ANDROID: 300,
} as const;
```

### 4.1 Altitude smoothing and grade

1. `altS` = rolling **median** over 5 samples within the same segment (nulls skipped; null if fewer than 3 valid values).
2. **Grade** at sample i: find `j` = the latest sample with `d[i] − d[j] ≥ 25 m` and `k` = the earliest sample with `d[k] − d[i] ≥ 25 m`, both in the same segment. `grade = (altS[k] − altS[j]) / (d[k] − d[j]) × 100`, clamped to ±45. If `d[k] − d[j] < 10 m` or an input is null → `grade = null`. Implementation: two-pointer O(n).
3. **Elevation gain/loss** (session and per split): hysteresis on `altS`. Keep an anchor. When `altS − anchor ≥ +3`, add the difference to gain and move the anchor. When `≤ −3`, add to loss and move the anchor. Reset the anchor at each segment start. If altitude coverage is under 60%, `gainM`/`lossM` = null at session level (splits report 0).

### 4.2 Splits

- **Per-km mode** when `totalDistanceM ≥ 2000` **and** `coverage.distancePct ≥ 80` **and** not (`isIndoor && speedPct < 60`).
  - A boundary k·1000 m is crossed between samples a and b. The crossing time is linearly interpolated (`t = t_a + (k·1000 − d_a)/(d_b − d_a) · (t_b − t_a)`), and only moving time is counted.
  - The last split is kept as `partial: true` when it is ≥ 200 m. Otherwise it is merged into the previous split.
  - If the split count exceeds 60, use 2 km splits (then 5 km), so each split covers N km. The `i` numbering continues, and `distM` shows the true length.
- **Quarter fallback** otherwise: 4 equal **moving-time** quarters (`kind: 'quarter'`, `distM` null when distance is unavailable).
- **Per split:** `durSec` = moving seconds. `pace = (durSec/60) / (distM/1000)` (null if distM is null or < 50). `hr`/`cad` = time-weighted mean (null if coverage within the split is under 60%). `gainM`/`lossM` = hysteresis within the split. `gradePct` = time-weighted mean grade.
- **Flags:** `positive_split` when the pace of the second half of the distance (or Q3+Q4) is more than 3% slower than the first half. `negative_split` when it is more than 3% faster.

### 4.3 `cardiacDriftPct` (Pa:Hr decoupling via Efficiency Factor)

```text
warmup   = min(600, 0.10 × totalMovingSec)
window   = moving time in (warmup, totalMovingSec]
if window.duration < 1200 s                 → pct=null, status='too_short'
half1/2  = split window at its moving-time midpoint
pairs    = samples with hr ≠ null AND speed ≠ null AND speed ≥ 0.5
for each half: if Σw(pairs)/Σw(all) < 60%:
             hr missing  → status='insufficient_hr'
             speed missing → status='insufficient_speed'   (e.g. treadmill without speed)
EF_h     = Σ(w·speed) / Σ(w·hr)  over pairs in half h      (m/s per bpm; ef reported ×1000, 2 dp)
if EF1 == 0 or not finite                   → pct=null, status='zero_baseline'
pct      = (EF1 − EF2) / EF1 × 100   (1 dp; positive = HR rose relative to speed = decoupling)
terrainConfounded = |netElev(half2) − netElev(half1)| > 50 m   (uses altS; false if no altitude)
```

**Badge thresholds** (for UI/heuristic): `< 5%` ✓ good aerobic coupling · `5–10%` moderate · `> 10%` high drift. Negative values mean HR fell relative to speed (fine). When `terrainConfounded` is true, the badge shows a "terrain" caveat, and AI/heuristic MUST mention it.

### 4.4 `terrainBreakdown`

- Requires `coverage.altitudePct ≥ 60` and `distancePct ≥ 60`. Otherwise `status: 'no_altitude'` or `'no_distance'`, and all buckets are null.
- Each sample with a non-null grade is assigned to **up** (`> +3`), **down** (`< −3`) or **flat** (`−3..+3` inclusive).
- **Per bucket:** `sec` = Σw, `pctTime` = sec / Σw(graded) × 100 (1 dp), `distM` = Σ(speed·w), `pace` from distM/sec, plus time-weighted `hr`, `cad` and `gradePct`. A bucket with `sec < 30` → null (not enough to judge).

### 4.5 `cadenceDecayPct` and downhill overstride

```text
if totalMovingSec < 600                       → status='too_short'
eligible = cad ≠ null AND cad > 0 AND speed ≥ 1.0
first20  = moving time [0, 20%) ; last20 = (80%, 100%]
if eligible coverage in either window < 60%   → status='insufficient_cadence'
pct = (mean(first20) − mean(last20)) / mean(first20) × 100   (1 dp; positive = cadence dropped)
```

**Badge:** `≤ 3%` ✓ stable · `3–7%` mild fatigue · `> 7%` notable decay.

**Overstride check** (requires terrain status ok and ≥ 120 s eligible downhill and ≥ 120 s eligible flat):
- `strideM = speed / (cad / 60)` (metres per step), time-weighted per bucket.
- `flag = downCad < flatCad × (1 − 0.03) AND downStrideM > flatStrideM × (1 + 0.10)`.
- Otherwise `overstride.status` = `'no_altitude' | 'insufficient_cadence' | 'too_short'`, with `flag: false`.

### 4.6 `peakHrRecovery60s`

```text
hrS      = 5 s centred time-based rolling mean of hr (null if < 3 valid values in the window)
peak     = max(hrS); ties → earliest; peakAtSec = movingSec at the peak
postPeak = movingSec_end − peakAtSec  (moving time only; a pause right after the peak counts as wall time:
           use elapsedSec instead when the peak's segment ends within 60 s, because HR still falls during the stop)
hrAt60   = mean(raw hr) over samples with |t − (tPeak + 60)| ≤ 5 s   (t = elapsedSec)
if postPeak < 60 s OR no samples in that window
         → dropBpm=null, status='insufficient_post_peak', postPeakSec reported (int)
dropBpm  = round(peak − hrAt60)          (may be ≤ 0 if effort continued; still status 'ok')
```

**Badge (heuristic, not medical):** `≥ 25 bpm` ✓ good · `12–24` fair · `< 12` low (often because effort continued after the peak, and the heuristic says so). Add flag `peak_near_end` if `postPeak < 120`.

### 4.7 Session-level aggregates

`avgPace` comes from total distance / moving time (not the mean of paces). `avgHr`/`avgCad` are time-weighted. `maxHr` = max raw hr. **Flags vocabulary (closed set):** `positive_split`, `negative_split`, `late_fade` (last split pace > 8% slower than the median split), `hr_dropout`, `cadence_dropout`, `gps_dropout`, `no_altitude`, `indoor`, `paused` (≥ 1 gap), `terrain_confounded_drift`, `overstride_downhill`, `peak_near_end`.

### 4.8 Compact behavioral JSON contract (`hh.curve.v1`)

- **Source of truth:** the `CurveSummary` interface (§2.1) and the Kotlin data class. The serializer MUST emit keys in the declared order, omit `lat`/`lon`/device IDs/file names/Drive IDs (privacy), and apply these **rounding** rules:

| Kind | Rule |
|---|---|
| pace (min/km) | 2 dp |
| %, grade, EF×1000 | 1 dp (EF 2 dp) |
| hr, cadence, seconds, metres, elevation | integer (`Math.round` / `roundToInt`, half away from zero, using `Math.sign(x)*Math.round(Math.abs(x))` in TS for parity with Kotlin) |
| coverage | 1 dp |
| null | emitted as `null` (never omitted, so the schema stays fixed) |

- **Size budget:** ≤ 6 KB JSON for a 60-split session (about 1.5k tokens). For sessions over 60 km the split merging in §4.2 keeps it bounded.
- **Example** (illustrative values only, not real data; arrays and buckets are shortened):

```json
{"schema":"hh.curve.v1","session":{"sport":"trail_running","indoor":false,"startIso":"2026-12-13T23:10:00Z","movingSec":5420,"elapsedSec":5600,"distM":14210,"avgPace":6.36,"avgHr":152,"maxHr":178,"avgCad":168,"gainM":612,"lossM":598,"coverage":{"hrPct":99.2,"speedPct":97.8,"cadencePct":96.5,"altitudePct":100.0,"distancePct":100.0}},
 "splits":[{"i":1,"kind":"km","partial":false,"distM":1000,"durSec":352,"pace":5.87,"hr":141,"cad":172,"gainM":12,"lossM":3,"gradePct":0.9}],
 "cardiacDrift":{"pct":6.4,"status":"ok","ef1":21.35,"ef2":19.98,"terrainConfounded":false},
 "terrain":{"status":"ok","up":{"sec":1900,"pctTime":35.1,"distM":3900,"pace":8.12,"hr":161,"cad":158,"gradePct":9.4},"flat":null,"down":null},
 "cadenceDecay":{"pct":4.2,"status":"ok","first20":172,"last20":165,"overstride":{"status":"ok","flag":true,"downCad":163,"flatCad":171,"downStrideM":1.22,"flatStrideM":1.05}},
 "hrRecovery60s":{"dropBpm":21,"status":"ok","peakHr":178,"peakAtSec":4310,"hrAt60":157,"postPeakSec":1110},
 "flags":["positive_split","overstride_downhill","paused"]}
```

### 4.9 Chart downsampling (`downsampleForChart(session, maxPoints)`)

- **Bucket averaging by moving time:** `bucketSec = max(1, ceil(totalMovingSec / maxPoints))`. Each bucket gives one `ChartPoint`: `t` = bucket centre, `hr`/`cad`/`alt` = time-weighted means, `pace` from mean speed (not the mean of paces), `grade` = mean grade, `dKm` = last distance / 1000 (2 dp).
- **Gap rule:** a bucket that spans a pause gap, or has no valid value for a channel, gives `null` for that channel. Recharts uses `connectNulls={false}` so lines break honestly.
- **Peak preservation:** the bucket that contains the §4.6 peak uses `hr = peak` (so the badge and the chart agree).
- **Limits:** Desktop ≤ 600 points (Recharts hover stays smooth). Android ≤ 300 points (Compose `Canvas`). Downsampling runs once and is memoized by `session.meta.id`.
- **Pace axis:** inverted (faster = up). Pace values above 15 min/km are clipped for display only (not in the JSON) to keep the axis readable.

---

## 5. Google Drive Discovery and Fetch

### 5.1 Common rules

- **Scope:** reuse `drive.readonly` (already granted on both platforms). **No scope change, and no forced re-consent.**
- **Discovery** (both platforms, same queries):
  1. Folder lookup: `q = name = 'Health Sync Activities' and mimeType = 'application/vnd.google-apps.folder' and trashed = false`, `spaces=drive`, `fields=files(id,name,modifiedTime)`. If several folders match, use the newest. The resolved folder ID is cached locally (Desktop `localStorage` key `healthhub_hs_activity_folder_v1`, Android `SettingEntity` key `hs_activity_folder_id` in the **existing** `settings` table, a key/value row with no schema change). Users MAY override the folder name in Settings.
  2. File list (folder found): `q = '<folderId>' in parents and trashed = false and (name contains '.fit' or name contains '.tcx')`, `orderBy=modifiedTime desc`, `pageSize=50`, `fields=nextPageToken,files(id,name,mimeType,size,modifiedTime)`.
  3. Fallback (no folder): the same query without the parent clause, plus `spaces=drive`, limited to 50 results. The UI labels it "ค้นหาทั้งไดรฟ์" (searched the whole Drive).
  4. Client-side filter: accept names ending with `.fit`, `.tcx`, `.fit.gz` or `.tcx.gz` (case-insensitive). `name contains` is a substring match, so this filter is mandatory.
- **Download:** `GET https://www.googleapis.com/drive/v3/files/{id}?alt=media` with `Authorization: Bearer`. Reject before download when `size > 50 MB` (`TOO_LARGE`). Read as bytes (`arrayBuffer()` / `body.bytes()` with a bounded read), never as text, because FIT is binary and TCX may be gzipped.
- **Errors:**
  - `401` → `GoogleAuthExpiredError` (Desktop, reuse the class from `googleSheetsDirectSync.ts`) or `GoogleAuthExpiredException` (Android, existing class).
  - `403` with `insufficientPermissions` → Thai message asking the user to sign in to Gmail again (an old token without `drive.readonly`).
  - `404` → file removed. Refresh the list.
  - `429`/`5xx` → one retry after 1.5 s, then surface the error.
  - Network errors → Thai offline message.
- **Dedupe key:** `driveFileId + ':' + modifiedTime`, used for the cache (§7).
- **Never** write, move or delete Drive activity files (the scope is read-only anyway).

### 5.2 Desktop (`services/driveActivityFiles.ts`)

```ts
export interface DriveActivityFile { id: string; name: string; mimeType: string; sizeBytes: number | null;
  modifiedTime: string; format: ActivityFileFormat; gzipped: boolean }

export async function resolveHealthSyncFolderId(token: string, folderName?: string): Promise<string | null>;
export async function listHealthSyncActivityFiles(token: string, opts?: { folderId?: string | null; pageToken?: string; pageSize?: number }):
  Promise<{ files: DriveActivityFile[]; nextPageToken: string | null; searchedWholeDrive: boolean }>;
export async function downloadDriveActivityFile(token: string, file: DriveActivityFile, signal?: AbortSignal): Promise<Uint8Array>;
```

- The caller gets its token via `getActiveGoogleAccessToken()`. `null` → UI state "auth-required". The service never stores tokens.
- On `GoogleAuthExpiredError`, the UI calls the existing sign-in flow (`signInWithGoogleDrive()`), then retries **once**. This matches the current Sheets sync behavior in `App.tsx`.
- `AbortController` cancels a download when the user picks another file.
- **CORS:** Drive v3 `alt=media` supports bearer-token CORS from `http://127.0.0.1:4183` (the Electron local server) and from the Vite dev origin, the same as the existing `appDataFolder` `alt=media` read. No Electron main-process changes are needed.

### 5.3 Android (`HealthHubGoogleDriveClient.kt` additions)

```kotlin
suspend fun resolveHealthSyncFolderId(accessToken: String, folderName: String = HEALTH_SYNC_FOLDER_NAME): String?   // Dispatchers.IO
suspend fun listHealthSyncActivityFiles(accessToken: String, folderId: String?, pageToken: String? = null, pageSize: Int = 50): DriveActivityPage
suspend fun downloadActivityFile(accessToken: String, file: DriveActivityFile, maxBytes: Long = 50L * 1024 * 1024): ByteArray
const val HEALTH_SYNC_FOLDER_NAME = "Health Sync Activities"
```

- Reuse the existing `httpClient` (20 s connect / 35 s read) and `checkAuthOrThrow(code, label)`.
- Download stream: read `response.body!!.source()` into a `Buffer` with a hard cap; abort with `TOO_LARGE` past `maxBytes`.
- **Token:** the caller uses `HealthHubGoogleAuthManager.getValidAccessTokenSilently(context)`. On `GoogleAuthExpiredException` → `clearCachedAccessToken(context)`, fetch the token silently again, and retry **once**. If it is still failing, the UI shows sign-in.
- Existing `readAppDataConfig`, the workbook functions and the 14-tab pull/append functions stay **unchanged**.

### 5.4 Coordination with `HuaweiHealthSyncManager.kt` and Health Connect

- `HuaweiHealthSyncManager` remains **outbound-only** (nutrition facts and body weight → HMS Health Kit). The curve feature **does not call it, extend it or change its scopes**. Optional: one KDoc line pointing to the inbound path (`domain/curve` + Drive fetch).
- **Inbound GT6 workouts** reach HealthHub through two independent existing paths: Health Connect (summary values, existing code) and Drive `.fit`/`.tcx` (new curve path). The curve path is **read-only and display/AI-only**. It never writes `WorkoutEntity`, Health Connect records or Sheets rows, so double counting of calories or workouts cannot happen.
- **Linking to existing workout rows (display only):** a curve session is matched to a `WorkoutEntry` (Desktop) or `WorkoutEntity` (Android) when the start times differ by ≤ 3 min (`WorkoutEntry.fullDateTime`, local time Asia/Bangkok) and the distance differs by ≤ 10% (or distance is missing on either side). The match only shows a "มีกราฟ" (has a curve) chip on the row and pre-selects the curve. If there is no match, the curve still renders on its own.
- **Future** (backlog, not MVP): read `ExerciseSessionRecord` + `HeartRateRecord`/`SpeedRecord` series from Health Connect as a third source for the same `NormalizedSession`.

---

## 6. Gemini Integration

### 6.1 Desktop client (`services/geminiCurveCoach.ts`)

- **Key storage:** `localStorage['healthhub_gemini_api_key_v1']`, and the model in `localStorage['healthhub_gemini_model_v1']` (default `gemini-4-hydrogen`, locked at Human Approval Gate to mirror Android `GeminiService.DEFAULT_GEMINI_MODEL`). The fallback list mirrors Android's `FALLBACK_MODELS`; the IDs MUST be copied from `GeminiService.kt` at implementation time, not hardcoded here differently.
- **Settings UI (`SettingsModal.tsx`):** a password-type input (`autocomplete="off"`), plus "ทดสอบการเชื่อมต่อ" (test connection) and "ลบคีย์" (remove key). The UI shows only the last 4 characters after saving.
- **MUST NOT:**
  - add the key to `healthhub-local.json` or the `/healthhub-local-config.json` endpoint (`electron/main.cjs` serves that endpoint over unauthenticated local HTTP).
  - put it in `.env`/`VITE_*`, because Vite inlines `VITE_*` into the bundle.
  - include it in backup export.
  - log it.
- **Request:**
  - `POST https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent`
  - Headers: `x-goog-api-key: <key>` (header, **not** the `?key=` query used on Android, so URLs in DevTools/network logs carry no secret) and `Content-Type: application/json`.
  - Body: `systemInstruction` (coach role, Thai, cautious non-medical language) + `contents[0].parts[0].text` = a short instruction + the `CurveSummary` JSON string.
  - `generationConfig`: `{ temperature: 0.4, maxOutputTokens: 900, responseMimeType: 'application/json', responseSchema: <CurveCritique schema without source/model/createdAtIso> }`.
- **Timeout and fallback:** 25 s via `AbortController`. On a 404/400 "model not found" response, try the next fallback model (at most 2 tries).
- **Response handling:** parse `candidates[0].content.parts[0].text` as JSON, then validate it. All 4 text fields must be non-empty strings of at most 600 chars, and recommendations must be 1–3 items. If validation fails → use the offline heuristic, and the UI shows the badge "ออฟไลน์ (AI ตอบไม่สมบูรณ์)" (offline: incomplete AI answer).
- **Fallback triggers** (each one → `buildOfflineCurveCritique(summary)`): no key, `navigator.onLine === false`, network error, timeout, HTTP ≥ 400 after retries, or invalid JSON. The UI always shows which source produced the critique.
- **Privacy:** only `CurveSummary` is sent. It contains no GPS, no file names and no account data, and raw samples are **never** sent.
- **Security risk (accepted for MVP):** `localStorage` is readable by any script in the renderer. That is acceptable because the renderer loads only bundled code (`contextIsolation: true`, `nodeIntegration: false`). **Hardening backlog:** move the key behind Electron `safeStorage` via a preload IPC (`HealthHubDesktop.secureStore`), which needs `main.cjs`/`preload.cjs` changes.

### 6.2 Android (`GeminiService.kt` addition)

```kotlin
suspend fun critiqueWorkoutCurve(
    summary: CurveSummary,
    language: AppLanguage = AppLanguage.TH,
    apiKeyOverride: String? = null
): Result<CurveCritique> = withContext(Dispatchers.IO) { /* ... */ }
```

- Reuse `resolveGeminiApiKey(apiKeyOverride)`, `executeGenerateContent(apiKey, requestJson)` (which already handles model fallback) and the existing OkHttp client. Request body as on Desktop (`responseMimeType: application/json`, temperature 0.4).
- **Offline fallback:** if the key is blank or `"MY_GEMINI_API_KEY"`, or the call/parse fails → `Result.success(CurveHeuristicCoach.critique(summary, language))` with `source = "offline"`. This matches the existing pattern (`estimateMealFromBitmapSignature`, `generateContextAwareCoachReply`). Robolectric resolves the key to `""`, so unit tests deterministically hit the fallback.
- **Note for Developer:** the existing `executeGenerateContent` puts the key in the URL query. **Do not log** `request.url` or exception messages that may contain the URL. When logging, keep the current `Log.w(TAG, "Model $model failed with HTTP ...")` style (no URL).

### 6.3 Prompt and offline heuristic

- **Prompt skeleton** (Thai output, both platforms share the same text constant):
  - Role: endurance coach analysing a *behavioral curve*. Use only the numbers given. Do not invent values. If `status != ok`, say the metric is unavailable. Use non-medical language.
  - Output keys: `headlineTh`, `pacingTh` (splits, positive/negative split, late fade), `terrainTh` (up/flat/down pace and HR cost, overstride), `fatigueTh` (cardiac drift, with the terrain caveat, cadence decay, HR recovery), `recommendationsTh` (1–3 concrete, actionable items).
- **Offline heuristic** (`curveHeuristicCoach`): a rule table driven by `CurveSummary`. Rules are evaluated in a fixed order, and the first 3 recommendation hits are kept. Examples:
  - drift > 10 and not terrain-confounded → "ช่วงท้ายหัวใจทำงานหนักขึ้นเมื่อเทียบกับความเร็ว ลองคุมเพซครึ่งแรกให้ช้าลง 5–10 วินาที/กม. และเติมน้ำ/เกลือแร่" (HR worked harder in the second half relative to speed; slow the first-half pace by 5–10 s/km and take fluids and electrolytes).
  - `overstride.flag` → a downhill cadence and short-step cue.
  - cadence decay > 7 → fatigue and a strength cue.
  - `dropBpm < 12` and `peak_near_end` → explains that the peak was near the end, so the recovery measurement is limited.
  - Each missing metric gives one sentence that it is unavailable.
  - Output is deterministic: the same input always gives the same strings (QA snapshot tests).

---

## 7. Caching and Persistence (no Room or Sheets changes)

### 7.1 Desktop (`services/curveCache.ts`)

- **Storage:** `localStorage['healthhub_curve_cache_v1']` = `{ v: 1, entries: Array<{ key, summary: CurveSummary, chart: ChartPoint[] | null, critique: CurveCritique | null, savedAt }> }`.
- **Key:** `drive:<fileId>:<modifiedTime>` or `local:<sha256(bytes) first 16 hex>` (`crypto.subtle.digest`).
- **LRU:** at most 20 entries and at most 1.5 MB serialized. When over the limit, `chart` is dropped first, then the oldest entries. On a `QuotaExceededError` the cache is cleared and the error ignored. The cache MUST NOT break the app.
- **Critique invalidation:** when the summary hash changes (schema bump) or the user presses "วิเคราะห์ใหม่" (analyse again).
- **Not cached:** raw samples (Drive is the source; a re-download is cheap) and API keys.

### 7.2 Android (`data/local/CurveCacheStore.kt`)

- **Location:** `context.filesDir/curve_cache/<sha1(key)>.json`, with the same entry shape and key scheme as Desktop. App-private storage, covered by the app's existing backup rules (no new rule is added).
- **LRU:** 30 files or 3 MB, pruned by `lastModified` after each write. I/O runs on `Dispatchers.IO`. A corrupt file is deleted and treated as a cache miss.
- **Room:** **no new entity, no `version = 8`, no migration.** The only DB touch allowed is reading/writing the `hs_activity_folder_id` key/value row in the existing `settings` table (same `SettingEntity`, no schema change). If the Developer prefers zero DB touch, use `SharedPreferences` instead; both are acceptable.

### 7.3 Google Sheets

**No writes from the curve feature.** The 20-column `🏃 WORKOUT` tab and the other 13 tabs, `HEALTHHUB_THIRTEEN_TABS`, `parsers.ts` sheet mappings and `HealthHubGoogleDriveClient` tab logic stay unchanged.

---

## 8. Implementation Notes for Developer (Role 4)

### 8.1 Order of work

1. TS types → `fitDecoder` → `tcxParser` → `normalizeSession` → `curveEngine` → `curveHeuristicCoach`, each with tests (Phase 1A core).
2. `driveActivityFiles` + `curveCache` → `WorkoutView` panel + `SettingsModal` Gemini fields + `geminiCurveCoach` (1A Drive + 1B).
3. Kotlin port in `domain/curve` using **the same fixtures and expected JSON** → Drive client methods → `GeminiService.critiqueWorkoutCurve` → `CurveCacheStore` → UI (1C).

### 8.2 Rules

- **No new runtime dependencies** in `desktop/package.json` or `app/build.gradle.kts`. Any test-only dependency needs a separate approval.
- Pure modules (`utils/activity/*`, `curveEngine.ts`, `domain/curve/*`) MUST NOT import React, Recharts, `window`, `android.*`, Compose or the theme. `DOMParser` is the only browser API allowed in `tcxParser.ts`, and `DecompressionStream` the only one in `activity/index.ts`.
- Use `DataView` with an explicit endianness per definition, never `Buffer`. Kotlin uses `ByteBuffer.order(...)` or manual shifts with `toInt() and 0xFF`.
- **Parity:** both platforms MUST produce byte-identical `hh.curve.v1` JSON for the shared fixtures (§9.1). Watch out for rounding (`Math.round` in JS rounds −2.5 to −2, Kotlin `roundToInt` gives −3), so use the sign-aware helper from §4.8 on both sides. The JSON key order must also match.
- Thai user-facing strings live next to the error codes (`ACTIVITY_ERROR_MESSAGES_TH`). Logs use the codes only, never file contents.
- **Performance targets** (mid-range laptop / Pixel-class phone): a 2 h 1 Hz FIT (~7,200 records, ~250 KB) parses and builds features in < 150 ms on Desktop and < 400 ms on Android. Downsampling < 20 ms. No full-file text copy for FIT.
- **WorkoutView:** keep all existing sections. Add the curve panel **above** the existing 15-session chart, collapsed by default when no curve is loaded. The layout itself is specified by Role 3 (`docs/UI_SPEC_WORKOUT_CURVE.md`).
- **OTA/CI:** no change to `release-ota.yml`, `otaService.ts` or `HealthHubOtaUpdater.kt`. CI already runs `npm run typecheck && npm run lint && npm test` and `./gradlew testDebugUnitTest assembleRelease`; the new code MUST pass them.

### 8.3 Error → Thai message map (minimum)

| Code | Message (Thai) |
|---|---|
| EMPTY_FILE | ไฟล์ว่างเปล่า ไม่มีข้อมูลการออกกำลังกาย |
| TOO_LARGE | ไฟล์ใหญ่เกิน 50 MB |
| UNSUPPORTED_FORMAT | รองรับเฉพาะไฟล์ .fit และ .tcx |
| CORRUPT_HEADER | ไฟล์ .fit เสียหาย อ่านส่วนหัวไม่ได้ |
| XML_INVALID | ไฟล์ .tcx ไม่ใช่ XML ที่ถูกต้อง |
| NO_RECORDS | ไม่พบข้อมูลรายวินาทีที่ใช้งานได้ในไฟล์นี้ |
| GZIP_FAILED | แตกไฟล์ .gz ไม่สำเร็จ |
| auth-required | กรุณาเข้าสู่ระบบ Gmail เพื่อดึงไฟล์จาก Google Drive |
| auth-expired | สิทธิ์เข้าถึง Google หมดอายุ กรุณาเข้าสู่ระบบใหม่ |
| empty-folder | ไม่พบไฟล์ .fit/.tcx ในโฟลเดอร์ Health Sync Activities |

---

## 9. Testability Notes for QA/QC (Role 5)

### 9.1 Fixtures (`desktop/src/utils/__fixtures__/curve/` and a copy in `app/src/test/resources/curve/`)

Fixtures are generated by a small committed script (`scripts/gen-curve-fixtures.mjs`, Node, dev-only, not bundled). It writes **synthetic** FIT/TCX files with known values, so expected metrics are exact. Real GT6 exports MAY be added only after personal data is removed (no GPS or start-time precision beyond the date).

| Fixture | Shape | Expected highlights |
|---|---|---|
| `flat_steady_10k` | 1 Hz, 3.0 m/s constant, HR 150 constant, cad 170, alt 10 m | 10 km splits, pace 5.56, drift 0.0, decay 0.0, terrain all flat |
| `drift_10pct` | constant speed, HR ramps 140→155 linearly after warm-up | drift = value computed by the §4.3 formula for the generated series (asserted ±0.1) |
| `hill_repeats` | 5× (400 m @ +8%, 400 m @ −8%) | up/down buckets populated, gain ≈ loss ≈ 160 m ±3 (hysteresis) |
| `overstride_downhill` | downhill cad −5%, stride +15% vs flat | `overstride.flag = true` |
| `hr_dropout` | HR null for 45% of the second half | drift `insufficient_hr`, flag `hr_dropout`, other metrics ok |
| `gps_dropout_indoor` | no lat/lon, no distance, speed present | quarter splits, `indoor: true`, terrain `no_altitude`/`no_distance` |
| `treadmill_no_speed` | HR + cadence only | drift `insufficient_speed`, quarters with `distM: null` |
| `paused_run` | 2 gaps of 120 s and 15 s, plus FIT timer stop/start | `movingSec` excludes the gaps, segment count 3, chart nulls at the gaps |
| `short_8min` | 480 s | drift `too_short`, cadence `too_short`, quarters |
| `peak_at_end` | peak 30 s before the end | `insufficient_post_peak`, `postPeakSec = 30` |
| `cadence_one_foot` | cadence 85 rpm running | doubled to 170, warning `CADENCE_DOUBLED` |
| `compressed_ts.fit` | compressed-timestamp headers | timestamps identical to the normal-header twin |
| `big_endian.fit` | architecture = 1 definitions | values identical to the LE twin |
| `dev_fields.fit` | developer data fields present | skipped without error |
| `crc_bad.fit` | 1 byte of CRC flipped | ok + `CRC_MISMATCH` |
| `truncated.fit` | cut at 60% | ok with partial samples + `TRUNCATED` |
| `garbage.bin`, `empty.fit`, `not_xml.tcx`, `doctype_xxe.tcx`, `huge_51mb` | invalid inputs | the matching `ParseErrorCode`, **no thrown exception** |
| `tcx_runcadence_ns3.tcx` | Garmin `ns3:TPX` extensions | speed and run cadence read correctly |
| `gzipped.tcx.gz` | gzip | same output as the plain file |

### 9.2 Required test suites

- **Desktop (Vitest, jsdom):** `utils/activity/fitDecoder.test.ts`, `tcxParser.test.ts`, `normalizeSession.test.ts`, `utils/curveEngine.test.ts`, `utils/curveHeuristicCoach.test.ts`, `services/driveActivityFiles.test.ts` (mock `fetch`: 200 list, folder fallback, 401 → `GoogleAuthExpiredError`, 403, size > 50 MB rejected before download), `services/geminiCurveCoach.test.ts` (mock `fetch`; no key → offline; invalid JSON → offline; **assert the key is in the header and absent from the URL**), `services/curveCache.test.ts` (LRU, quota error).
- **Android (JUnit / Robolectric):** `CurveFeatureEngineTest`, `FitDecoderTest`, `TcxParserTest` (including the XXE doctype being rejected), `CurveParityTest` (loads `expected/*.json` produced by the TS suite and asserts equality), `DriveActivityClientTest` (MockWebServer is not in deps: test the pure query builders and parsers as `internal fun`, matching the existing `buildWorkbookSearchQuery` style), `GeminiCurveCritiqueTest` (Robolectric gives an empty key, so the offline result is deterministic).
- **Parity gate:** the TS suite writes `expected/<fixture>.json`, committed. The Kotlin suite MUST match it byte for byte. Any intentional algorithm change bumps `schema` to `hh.curve.v2` and regenerates both.

### 9.3 Regression checks (must stay green)

- `cd desktop && npm run typecheck && npm run lint && npm test` (existing `parsers.test.ts`, `telemetry.test.ts`, `otaAndDriveSync.test.ts`, … all unchanged and passing).
- `./gradlew.bat testDebugUnitTest assembleDebug`. `AppDatabase` stays at version 7 with 6 migrations (assert `AppDatabase.ALL_MIGRATIONS.size == 6` in a test).
- WorkoutView: the 5 KPI cards, the 15-session chart and the 20-column table render unchanged with no curve loaded (snapshot or RTL test if one exists; otherwise a manual checklist).
- **Secret hygiene:** `git status` shows no `.env`, `healthhub-local.json`, `google-services.json`, `agconnect-services.json` or keystore files. `grep -r "x-goog-api-key\|generativelanguage" desktop/src` shows only `geminiCurveCoach.ts`.

### 9.4 Manual acceptance (with real GT6 data, run by the user)

1. A Health Sync export of one run in `Health Sync Activities` is listed and loads within 3 s on Wi-Fi.
2. The same file dropped locally gives an identical summary (same cache key family, different source).
3. With no Gemini key, an offline critique appears, labelled offline. With a key, the critique is labelled with the model name.
4. Desktop and Android show the same badge values for the same file.

---

## 10. Risks and Open Questions

| Risk / question | Impact | Mitigation / owner |
|---|---|---|
| The Health Sync export folder name may differ per user or version (`Health Sync Activities` is the documented default, not verified against this user's Drive) | Discovery misses files | Extension-search fallback plus a folder override in Settings. **PM/user to confirm with one real export.** |
| Huawei-origin FIT files may omit cadence/altitude or use non-standard fields | Some metrics `null` | Metric status plus coverage flags; the UI explains why |
| Cadence unit ambiguity (one-foot vs both feet) | Wrong decay/stride | Sport-based doubling plus the median < 120 safety net, covered by a fixture |
| Barometric vs GPS altitude noise | Inflated gain, noisy grade | Median-5 smoothing, 25 m grade window, 3 m hysteresis |
| Desktop key in `localStorage` | Readable by renderer scripts | Accepted for MVP (bundled code only). `safeStorage` IPC in backlog. |
| Android `executeGenerateContent` puts the key in the URL query (existing code) | Possible leak via logs/proxies | Do not log URLs. Consider moving to the header in a separate refactor (out of scope). |
| Gemini model IDs drift | 404 from the API | Reuse the Android model list plus fallback, and show the model used |
| Token expiry during a large download | Failed fetch | One silent refresh and retry. 50 MB cap. AbortController. |

**Decisions needed from PM / human owner before coding:**
1. Approve "no new runtime dependency" (own FIT decoder) over `@garmin/fitsdk`/`fit-file-parser`.
2. Approve the Desktop Gemini key in `localStorage` for MVP (with the `safeStorage` hardening in backlog).
3. Confirm the Health Sync Drive folder name from one real export.

> No conflict with `docs/PROJECT_PLAN.md` hard boundaries was found: Room v7, the Sheets schemas and the OTA pipelines all stay unchanged.
