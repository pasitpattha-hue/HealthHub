package com.example.ui.viewmodel

import android.app.Application
import com.example.data.health.ActivityParseResult
import com.example.data.health.ActivitySource
import com.example.data.health.ChartPoint
import com.example.data.health.CurveCritique
import com.example.data.health.CurveSummary
import com.example.data.health.DriveActivityFile
import com.example.data.local.CurveCacheStore
import com.example.data.remote.GeminiService
import com.example.data.remote.GoogleAuthExpiredException
import com.example.data.remote.HealthHubGoogleAuthManager
import com.example.data.remote.HealthHubGoogleDriveClient
import com.example.domain.HealthTelemetryFormatter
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
    val searchedWholeDrive: Boolean = false,
    val selectedFileId: String? = null,
    val summary: CurveSummary? = null,
    val chart: List<ChartPoint> = emptyList(),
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
    private val cache: CurveCacheStore = CurveCacheStore(app)
) {
    private val _state = MutableStateFlow(WorkoutCurveUiState())
    val state: StateFlow<WorkoutCurveUiState> = _state.asStateFlow()

    private var job: Job? = null
    private var currentKey: String? = null

    private val prefs by lazy { app.getSharedPreferences("healthhub_curve_prefs", android.content.Context.MODE_PRIVATE) }

    fun initialize(isRobolectric: Boolean) {
        if (isRobolectric) return
        scope.launch {
            val latest = runCatching { cache.latest() }.getOrNull() ?: return@launch
            if (_state.value.summary != null) return@launch
            currentKey = latest.key
            _state.update {
                it.copy(
                    status = CurveLoadStatus.READY,
                    summary = latest.summary,
                    chart = latest.chart.orEmpty(),
                    critique = latest.critique,
                    selectedFileId = latest.key.removePrefix("drive:").substringBefore(':').takeIf { id -> latest.key.startsWith("drive:") && id.isNotBlank() }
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
        val code = (e as? HealthHubGoogleDriveClient.DriveActivityException)?.code ?: "ERROR"
        _state.update {
            it.copy(
                status = CurveLoadStatus.ERROR,
                errorCode = code,
                errorDetailTh = (e as? HealthHubGoogleDriveClient.DriveActivityException)?.message,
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
                val page = withDriveToken { tk ->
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
                    listing
                } ?: return@launch
                if (page.files.isEmpty()) {
                    _state.update {
                        it.copy(status = CurveLoadStatus.EMPTY_FOLDER, files = emptyList(), searchedWholeDrive = page.searchedWholeDrive)
                    }
                    return@launch
                }
                _state.update {
                    it.copy(
                        status = if (it.summary != null) CurveLoadStatus.READY else CurveLoadStatus.LISTING,
                        files = page.files,
                        searchedWholeDrive = page.searchedWholeDrive
                    )
                }
                if (_state.value.summary == null) selectFileInternal(page.files.first())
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
            val res = HealthTelemetryFormatter.parseActivityFile(
                bytes, file.name, ActivitySource.DRIVE, file.id, file.modifiedTime
            )
            if (res is ActivityParseResult.Success) {
                val summary = HealthTelemetryFormatter.buildCurveSummary(res.session)
                val chart = HealthTelemetryFormatter.downsampleCurveForChart(res.session)
                Triple(summary, chart, res.session.warnings)
            } else res
        }
        when (parsed) {
            is ActivityParseResult.Failure -> _state.update {
                it.copy(status = CurveLoadStatus.ERROR, errorCode = parsed.code, errorDetailTh = parsed.messageTh)
            }
            is Triple<*, *, *> -> {
                @Suppress("UNCHECKED_CAST")
                val summary = parsed.first as CurveSummary
                @Suppress("UNCHECKED_CAST")
                val chart = parsed.second as List<ChartPoint>
                @Suppress("UNCHECKED_CAST")
                val warnings = parsed.third as List<String>
                cache.put(CurveCacheStore.Entry(key, summary, chart, null, null, System.currentTimeMillis()))
                _state.update {
                    it.copy(status = CurveLoadStatus.READY, summary = summary, chart = chart, warnings = warnings, critique = null)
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

    private suspend fun requestCritique(force: Boolean) {
        val summary = _state.value.summary ?: return
        val lang = language()
        if (!force && _state.value.critique != null) return
        _state.update { it.copy(critiqueLoading = true) }
        val critique = geminiService.critiqueWorkoutCurve(summary, lang).getOrNull()
        _state.update { it.copy(critique = critique, critiqueLoading = false) }
        val key = currentKey
        if (critique != null && key != null) runCatching { cache.updateCritique(key, critique, lang.code) }
    }

    private companion object {
        const val PREF_FOLDER_ID = "hs_activity_folder_id"
    }
}
