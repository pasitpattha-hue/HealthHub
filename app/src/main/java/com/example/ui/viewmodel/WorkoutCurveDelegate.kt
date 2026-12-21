package com.example.ui.viewmodel

import android.app.Application
import com.example.data.health.ActivityParseResult
import com.example.data.health.ActivitySource
import com.example.data.health.ChartPoint
import com.example.data.health.CurveCritique
import com.example.data.health.CurveSummary
import com.example.data.health.DriveActivityFile
import com.example.data.local.BodyCompEntity
import com.example.data.local.CurveCacheStore
import com.example.data.local.MealEntity
import com.example.data.local.SleepEntity
import com.example.data.local.WorkoutEntity
import com.example.data.remote.GeminiService
import com.example.data.remote.GoogleAuthExpiredException
import com.example.data.remote.HealthHubGoogleAuthManager
import com.example.data.remote.HealthHubGoogleDriveClient
import com.example.data.remote.StravaActivityItem
import com.example.data.remote.StravaCurveClient
import com.example.domain.HealthTelemetryFormatter
import com.example.domain.curve.ActivityCategory
import com.example.domain.curve.ActivityDateGrouping
import com.example.domain.curve.CompanionCsvContent
import com.example.domain.curve.ConcurrentMetricsContext
import com.example.domain.curve.DriveCompanionCsvFile
import com.example.domain.curve.HealthSyncCompanionMetrics
import com.example.ui.theme.AppLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class CurveLoadStatus { IDLE, LISTING, DOWNLOADING, READY, EMPTY_FOLDER, AUTH_REQUIRED, AUTH_EXPIRED, ERROR }

/** UI state for the Workout Curve lab card (Insights Tab 0) and the dashboard quick banner. */
data class WorkoutCurveUiState(
    val status: CurveLoadStatus = CurveLoadStatus.IDLE,
    val files: List<DriveActivityFile> = emptyList(),
    val companionCsvFiles: List<DriveCompanionCsvFile> = emptyList(),
    val stravaActivities: List<StravaActivityItem> = emptyList(),
    val stravaConnected: Boolean = false,
    val searchedWholeDrive: Boolean = false,
    val selectedFileId: String? = null,
    val selectedStravaId: Long? = null,
    val summary: CurveSummary? = null,
    val chart: List<ChartPoint> = emptyList(),
    val activityCategory: ActivityCategory? = null,
    val concurrentMetrics: ConcurrentMetricsContext? = null,
    val critique: CurveCritique? = null,
    val critiqueLoading: Boolean = false,
    /** Parser/Drive error: short code (e.g. NO_RECORDS, NETWORK) plus Thai detail text when available. */
    val errorCode: String? = null,
    val errorDetailTh: String? = null,
    val warnings: List<String> = emptyList()
)

/**
 * Orchestrates read-only Drive discovery/download, parsing (Dispatchers.Default), the JSON cache and
 * the Gemini critique. Never touches Room, Sheets or Health Connect.
 */
class WorkoutCurveDelegate(
    private val app: Application,
    private val scope: CoroutineScope,
    private val geminiService: GeminiService,
    private val language: () -> AppLanguage,
    private val isSignedIn: () -> Boolean,
    private val cache: CurveCacheStore = CurveCacheStore(app),
    private val workoutsProvider: () -> List<WorkoutEntity> = { emptyList() },
    private val sleepProvider: () -> List<SleepEntity> = { emptyList() },
    private val mealsProvider: () -> List<MealEntity> = { emptyList() },
    private val bodyCompProvider: () -> List<BodyCompEntity> = { emptyList() }
) {
    private val _state = MutableStateFlow(WorkoutCurveUiState())
    val state: StateFlow<WorkoutCurveUiState> = _state.asStateFlow()

    private var job: Job? = null
    private var currentKey: String? = null

    private val prefs by lazy { app.getSharedPreferences("healthhub_curve_prefs", android.content.Context.MODE_PRIVATE) }

    fun initialize(isRobolectric: Boolean) {
        if (isRobolectric) return
        scope.launch {
            val stravaOk = runCatching { StravaCurveClient.isConfigured(app) }.getOrDefault(false)
            val latest = runCatching { cache.latest() }.getOrNull()
            if (latest == null) {
                _state.update { it.copy(stravaConnected = stravaOk) }
                return@launch
            }
            if (_state.value.summary != null) {
                _state.update { it.copy(stravaConnected = stravaOk) }
                return@launch
            }
            currentKey = latest.key
            _state.update {
                it.copy(
                    status = CurveLoadStatus.READY,
                    stravaConnected = stravaOk,
                    summary = latest.summary,
                    chart = latest.chart.orEmpty(),
                    critique = latest.critique,
                    selectedFileId = latest.key.removePrefix("drive:").substringBefore(':').takeIf { id -> latest.key.startsWith("drive:") && id.isNotBlank() },
                    selectedStravaId = latest.key.removePrefix("strava:").toLongOrNull().takeIf { latest.key.startsWith("strava:") }
                )
            }
        }
    }

    private suspend fun token(forceRefresh: Boolean): String? {
        if (forceRefresh) HealthHubGoogleAuthManager.clearCachedAccessToken(app)
        return HealthHubGoogleAuthManager.getValidAccessTokenSilently(app)
    }

    /** Runs [block] with a silent token; on 401 clears the cached token, refreshes silently and retries once. */
    private suspend fun <T> withDriveToken(block: suspend (String) -> T): T? {
        var t = token(false)
        if (t.isNullOrBlank()) {
            _state.update { it.copy(status = CurveLoadStatus.AUTH_REQUIRED, errorCode = null, errorDetailTh = null) }
            return null
        }
        return try {
            block(t)
        } catch (_: GoogleAuthExpiredException) {
            t = token(true)
            if (t.isNullOrBlank()) {
                _state.update { it.copy(status = CurveLoadStatus.AUTH_EXPIRED) }
                null
            } else {
                try {
                    block(t)
                } catch (_: GoogleAuthExpiredException) {
                    _state.update { it.copy(status = CurveLoadStatus.AUTH_EXPIRED) }
                    null
                }
            }
        }
    }

    private fun setError(e: Throwable) {
        val code = (e as? HealthHubGoogleDriveClient.DriveActivityException)?.code
            ?: (e as? StravaCurveClient.StravaException)?.code
            ?: "ERROR"
        val detail = (e as? HealthHubGoogleDriveClient.DriveActivityException)?.message
            ?: (e as? StravaCurveClient.StravaException)?.message
            ?: e.message
        _state.update {
            it.copy(
                status = CurveLoadStatus.ERROR,
                errorCode = code,
                errorDetailTh = detail,
                critiqueLoading = false
            )
        }
    }

    fun syncFromDrive() {
        if (!isSignedIn()) {
            _state.update { it.copy(status = CurveLoadStatus.AUTH_REQUIRED) }
            return
        }
        job?.cancel()
        job = scope.launch {
            _state.update { it.copy(status = CurveLoadStatus.LISTING, errorCode = null, errorDetailTh = null) }
            try {
                val pageAndCsv = withDriveToken { tk ->
                    var folderId = prefs.getString(PREF_FOLDER_ID, null)?.takeIf { it.isNotBlank() }
                    var listing = if (folderId != null) {
                        runCatching { HealthHubGoogleDriveClient.listHealthSyncActivityFiles(tk, folderId) }
                            .onFailure { if (it is GoogleAuthExpiredException) throw it }
                            .getOrNull()
                    } else null
                    if (listing == null || listing.files.isEmpty()) {
                        folderId = HealthHubGoogleDriveClient.resolveHealthSyncFolderId(tk)
                        prefs.edit().apply {
                            if (folderId != null) putString(PREF_FOLDER_ID, folderId) else remove(PREF_FOLDER_ID)
                        }.apply()
                        listing = HealthHubGoogleDriveClient.listHealthSyncActivityFiles(tk, folderId)
                    }
                    val csvFiles = runCatching {
                        HealthHubGoogleDriveClient.listHealthSyncCompanionCsvFiles(tk)
                    }.getOrDefault(emptyList())
                    listing to csvFiles
                } ?: return@launch
                val (page, csvFiles) = pageAndCsv
                if (page.files.isEmpty()) {
                    _state.update {
                        it.copy(
                            status = CurveLoadStatus.EMPTY_FOLDER,
                            files = emptyList(),
                            companionCsvFiles = csvFiles,
                            searchedWholeDrive = page.searchedWholeDrive
                        )
                    }
                    return@launch
                }
                _state.update {
                    it.copy(
                        status = if (it.summary != null) CurveLoadStatus.READY else CurveLoadStatus.LISTING,
                        files = page.files,
                        companionCsvFiles = csvFiles,
                        searchedWholeDrive = page.searchedWholeDrive
                    )
                }
                if (_state.value.summary == null) {
                    ActivityDateGrouping.pickPreferredInitialFile(page.files)?.let { selectFileInternal(it) }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e)
            }
        }
    }

    fun selectFile(file: DriveActivityFile) {
        job?.cancel()
        job = scope.launch {
            try {
                selectFileInternal(file)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e)
            }
        }
    }

    /** Load and analyze a user-selected local `.fit`, `.tcx`, `.gpx`, or `.gz` document URI. */
    fun loadLocalUri(uri: android.net.Uri, displayNameHint: String? = null) {
        job?.cancel()
        job = scope.launch {
            _state.update {
                it.copy(
                    status = CurveLoadStatus.DOWNLOADING,
                    selectedFileId = null,
                    selectedStravaId = null,
                    errorCode = null,
                    errorDetailTh = null,
                    critique = null
                )
            }
            try {
                val (fileName, bytes) = withContext(Dispatchers.IO) {
                    val resolvedName = displayNameHint?.takeIf { it.isNotBlank() } ?: runCatching {
                        app.contentResolver.query(
                            uri,
                            arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                            null,
                            null,
                            null
                        )?.use { cursor ->
                            val idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                            if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
                        }
                    }.getOrNull()?.takeIf { it.isNotBlank() } ?: "activity.fit"

                    val maxBytes = 50 * 1024 * 1024
                    val raw = app.contentResolver.openInputStream(uri)?.use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(16 * 1024)
                        var total = 0
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            total += read
                            if (total > maxBytes) {
                                throw HealthHubGoogleDriveClient.DriveActivityException("TOO_LARGE", "ไฟล์ใหญ่เกิน 50 MB")
                            }
                            out.write(buf, 0, read)
                        }
                        out.toByteArray()
                    } ?: throw HealthHubGoogleDriveClient.DriveActivityException("EMPTY_FILE", "ไม่สามารถเปิดไฟล์ที่เลือกได้")
                    resolvedName to raw
                }

                val parsed = withContext(Dispatchers.Default) {
                    parseOutcome(
                        res = HealthTelemetryFormatter.parseActivityFile(bytes, fileName, ActivitySource.LOCAL),
                        overrideSessionId = null
                    )
                }

                when (parsed) {
                    is CurveParseOutcome.Failed -> {
                        val fail = parsed.failure
                        _state.update {
                            it.copy(status = CurveLoadStatus.ERROR, errorCode = fail.code, errorDetailTh = fail.messageTh)
                        }
                    }
                    is CurveParseOutcome.Ready -> {
                        val key = "local:${parsed.sessionId}"
                        currentKey = key
                        cache.put(CurveCacheStore.Entry(key, parsed.summary, parsed.chart, null, null, System.currentTimeMillis()))
                        _state.update {
                            it.copy(
                                status = CurveLoadStatus.READY,
                                summary = parsed.summary,
                                chart = parsed.chart,
                                warnings = parsed.warnings,
                                critique = null
                            )
                        }
                        requestCritique(force = false)
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e)
            }
        }
    }

    private suspend fun selectFileInternal(file: DriveActivityFile) {
        val key = CurveCacheStore.driveKey(file.id, file.modifiedTime)
        currentKey = key
        _state.update {
            it.copy(
                selectedFileId = file.id, errorCode = null, errorDetailTh = null,
                status = CurveLoadStatus.DOWNLOADING, critique = null
            )
        }
        val cached = cache.get(key)
        if (cached != null && cached.chart != null) {
            _state.update {
                it.copy(
                    status = CurveLoadStatus.READY, summary = cached.summary, chart = cached.chart,
                    critique = cached.critique.takeIf { cached.critiqueLang == language().code },
                    warnings = emptyList()
                )
            }
            if (_state.value.critique == null) requestCritique(force = false)
            return
        }
        val bytes = withDriveToken { tk -> HealthHubGoogleDriveClient.downloadActivityFile(tk, file) } ?: return
        val parsed = withContext(Dispatchers.Default) {
            parseOutcome(
                HealthTelemetryFormatter.parseActivityFile(
                    bytes, file.name, ActivitySource.DRIVE, file.id, file.modifiedTime
                ),
                overrideSessionId = file.id
            )
        }
        when (parsed) {
            is CurveParseOutcome.Failed -> _state.update {
                it.copy(status = CurveLoadStatus.ERROR, errorCode = parsed.failure.code, errorDetailTh = parsed.failure.messageTh)
            }
            is CurveParseOutcome.Ready -> {
                cache.put(CurveCacheStore.Entry(key, parsed.summary, parsed.chart, null, null, System.currentTimeMillis()))
                _state.update {
                    it.copy(status = CurveLoadStatus.READY, summary = parsed.summary, chart = parsed.chart, warnings = parsed.warnings, critique = null)
                }
                requestCritique(force = false)
            }
        }
    }

    fun syncFromStrava() {
        job?.cancel()
        job = scope.launch {
            _state.update { it.copy(status = CurveLoadStatus.LISTING, errorCode = null, errorDetailTh = null) }
            try {
                if (!StravaCurveClient.isConfigured(app) && isSignedIn()) {
                    val cfg = runCatching {
                        withDriveToken { tk -> HealthHubGoogleDriveClient.readAppDataConfig(tk)?.second }
                    }.getOrNull()
                    if (cfg != null) {
                        StravaCurveClient.saveCredentialsFromDrive(
                            context = app,
                            clientId = cfg.stravaClientId,
                            clientSecret = cfg.stravaClientSecret,
                            refreshToken = cfg.stravaRefreshToken,
                            athleteName = cfg.stravaAthleteName
                        )
                    }
                }
                if (!StravaCurveClient.isConfigured(app)) {
                    _state.update {
                        it.copy(
                            status = CurveLoadStatus.ERROR,
                            stravaConnected = false,
                            errorCode = "STRAVA_NOT_CONFIGURED",
                            errorDetailTh = "ยังไม่ได้ตั้งค่า Strava API กรุณาใส่ใน Settings หรือซิงก์จาก Desktop ก่อน"
                        )
                    }
                    return@launch
                }
                val items = StravaCurveClient.listActivities(app)
                if (items.isEmpty()) {
                    _state.update {
                        it.copy(
                            status = if (it.summary != null) CurveLoadStatus.READY else CurveLoadStatus.IDLE,
                            stravaConnected = true,
                            stravaActivities = emptyList(),
                            errorCode = "STRAVA_EMPTY",
                            errorDetailTh = "ไม่พบกิจกรรมใน Strava"
                        )
                    }
                    return@launch
                }
                _state.update {
                    it.copy(
                        status = if (it.summary != null) CurveLoadStatus.READY else CurveLoadStatus.LISTING,
                        stravaConnected = true,
                        stravaActivities = items
                    )
                }
                if (_state.value.summary == null) selectStravaActivityInternal(items.first())
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e)
            }
        }
    }

    fun selectStravaActivity(item: StravaActivityItem) {
        job?.cancel()
        job = scope.launch {
            try {
                selectStravaActivityInternal(item)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                setError(e)
            }
        }
    }

    private suspend fun selectStravaActivityInternal(item: StravaActivityItem) {
        val key = "strava:${item.id}"
        currentKey = key
        _state.update {
            it.copy(
                selectedStravaId = item.id, selectedFileId = null,
                errorCode = null, errorDetailTh = null,
                status = CurveLoadStatus.DOWNLOADING, critique = null
            )
        }
        val cached = cache.get(key)
        if (cached != null && cached.chart != null) {
            _state.update {
                it.copy(
                    status = CurveLoadStatus.READY, summary = cached.summary, chart = cached.chart,
                    critique = cached.critique.takeIf { cached.critiqueLang == language().code },
                    warnings = emptyList()
                )
            }
            if (_state.value.critique == null) requestCritique(force = false)
            return
        }
        val parsed = withContext(Dispatchers.Default) {
            parseOutcome(StravaCurveClient.fetchActivitySession(app, item), overrideSessionId = key)
        }
        when (parsed) {
            is CurveParseOutcome.Failed -> _state.update {
                it.copy(status = CurveLoadStatus.ERROR, errorCode = parsed.failure.code, errorDetailTh = parsed.failure.messageTh)
            }
            is CurveParseOutcome.Ready -> {
                cache.put(CurveCacheStore.Entry(key, parsed.summary, parsed.chart, null, null, System.currentTimeMillis()))
                _state.update {
                    it.copy(status = CurveLoadStatus.READY, summary = parsed.summary, chart = parsed.chart, warnings = parsed.warnings, critique = null)
                }
                requestCritique(force = false)
            }
        }
    }

    /** Re-run the AI/offline critique for the loaded curve (the "วิเคราะห์ใหม่" button). */
    fun reanalyze() {
        job?.cancel()
        job = scope.launch { requestCritique(force = true) }
    }

    private suspend fun buildConcurrentMetrics(summary: CurveSummary): ConcurrentMetricsContext {
        val dateIso = ActivityDateGrouping.extractIsoDateBangkok(summary.session.startIso)
            .ifBlank { summary.session.startIso.take(10) }
        val ym = dateIso.take(7)
        val csvContents = mutableListOf<CompanionCsvContent>()
        val candidates = _state.value.companionCsvFiles.filter { f ->
            f.name.contains(dateIso) || f.name.contains(ym) ||
                f.name.contains(dateIso.replace("-", ".")) ||
                f.name.contains(ym.replace("-", ".")) ||
                f.modifiedTime.startsWith(dateIso) ||
                f.modifiedTime.startsWith(ym)
        }.take(6)
        if (candidates.isNotEmpty() && isSignedIn()) {
            val tk = runCatching { token(false) }.getOrNull()
            if (!tk.isNullOrBlank()) {
                for (csv in candidates) {
                    runCatching {
                        val txt = HealthHubGoogleDriveClient.downloadDriveTextFile(tk, csv.id, csv.sizeBytes)
                        csvContents.add(CompanionCsvContent(csv.name, csv.metricKind, txt))
                    }
                }
            }
        }
        return HealthSyncCompanionMetrics.buildContext(
            summary = summary,
            workouts = workoutsProvider(),
            sleepRecords = sleepProvider(),
            meals = mealsProvider(),
            bodyComps = bodyCompProvider(),
            companionCsvFiles = csvContents
        )
    }

    private suspend fun requestCritique(force: Boolean) {
        val summary = _state.value.summary ?: return
        val lang = language()
        if (!force && _state.value.critique != null) return
        _state.update { it.copy(critiqueLoading = true) }
        val concurrent = buildConcurrentMetrics(summary)
        _state.update {
            it.copy(
                activityCategory = concurrent.activityCategory,
                concurrentMetrics = concurrent
            )
        }
        val critique = geminiService.critiqueWorkoutCurve(
            summary = summary,
            language = lang,
            concurrentMetrics = concurrent
        ).getOrNull()
        _state.update { it.copy(critique = critique, critiqueLoading = false) }
        val key = currentKey
        if (critique != null && key != null) runCatching { cache.updateCritique(key, critique, lang.code) }
    }

    private fun parseOutcome(
        res: ActivityParseResult,
        overrideSessionId: String?
    ): CurveParseOutcome = when (res) {
        is ActivityParseResult.Success -> CurveParseOutcome.Ready(
            sessionId = overrideSessionId ?: res.session.meta.id,
            summary = HealthTelemetryFormatter.buildCurveSummary(res.session),
            chart = HealthTelemetryFormatter.downsampleCurveForChart(res.session),
            warnings = res.session.warnings
        )
        is ActivityParseResult.Failure -> CurveParseOutcome.Failed(res)
    }

    private sealed interface CurveParseOutcome {
        data class Ready(
            val sessionId: String,
            val summary: CurveSummary,
            val chart: List<ChartPoint>,
            val warnings: List<String>
        ) : CurveParseOutcome

        data class Failed(val failure: ActivityParseResult.Failure) : CurveParseOutcome
    }

    private companion object {
        const val PREF_FOLDER_ID = "hs_activity_folder_id"
    }
}
