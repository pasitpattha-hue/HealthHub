package com.example.data.local

import android.content.Context
import com.example.data.health.ChartPoint
import com.example.data.health.CurveCritique
import com.example.data.health.CurveSummary
import com.example.domain.curve.CurveSummaryJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * App-private JSON LRU cache for workout curve summaries, chart points and critiques.
 * Lives in `filesDir/curve_cache/<sha1(key)>.json`. NOT Room: no entity, no schema version change.
 * Raw samples and API keys are never stored. A corrupt file is deleted and treated as a cache miss.
 */
class CurveCacheStore(private val dir: File) {

    constructor(context: Context) : this(File(context.filesDir, DIR_NAME))

    data class Entry(
        val key: String,
        val summary: CurveSummary,
        val chart: List<ChartPoint>?,
        val critique: CurveCritique?,
        /** Language code ("TH"/"EN") the critique text was written in. */
        val critiqueLang: String?,
        val savedAtMs: Long
    )

    companion object {
        const val DIR_NAME = "curve_cache"
        const val MAX_FILES = 30
        const val MAX_TOTAL_BYTES = 3L * 1024 * 1024

        fun fileNameForKey(key: String): String {
            val digest = MessageDigest.getInstance("SHA-1").digest(key.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { String.format("%02x", it.toInt() and 0xFF) } + ".json"
        }

        /** Same key scheme as Desktop: `drive:<fileId>:<modifiedTime>`. */
        fun driveKey(fileId: String, modifiedTime: String): String = "drive:$fileId:$modifiedTime"
    }

    private fun fileFor(key: String) = File(dir, fileNameForKey(key))

    private fun encode(e: Entry): String = buildString {
        append("{\"v\":1,\"key\":").append(CurveSummaryJson.quote(e.key))
        append(",\"savedAt\":").append(e.savedAtMs)
        append(",\"summary\":").append(CurveSummaryJson.toJson(e.summary))
        append(",\"chart\":").append(e.chart?.let { CurveSummaryJson.chartToJson(it) } ?: "null")
        append(",\"critique\":").append(e.critique?.let { CurveSummaryJson.critiqueToJson(it) } ?: "null")
        append(",\"critiqueLang\":").append(e.critiqueLang?.let { CurveSummaryJson.quote(it) } ?: "null")
        append('}')
    }

    private fun decode(file: File): Entry? {
        return try {
            val o = JSONObject(file.readText(Charsets.UTF_8))
            if (o.optInt("v") != 1) throw IllegalStateException("version")
            val summary = CurveSummaryJson.fromObject(o.getJSONObject("summary")) ?: throw IllegalStateException("summary")
            Entry(
                key = o.getString("key"),
                summary = summary,
                chart = CurveSummaryJson.chartFromJson(o.optJSONArray("chart")),
                critique = CurveSummaryJson.critiqueFromObject(o.optJSONObject("critique")),
                critiqueLang = if (o.isNull("critiqueLang")) null else o.optString("critiqueLang"),
                savedAtMs = o.optLong("savedAt", file.lastModified())
            )
        } catch (_: Exception) {
            runCatching { file.delete() }
            null
        }
    }

    suspend fun get(key: String): Entry? = withContext(Dispatchers.IO) {
        val f = fileFor(key)
        if (!f.isFile) return@withContext null
        val e = decode(f)
        if (e != null) runCatching { f.setLastModified(System.currentTimeMillis()) }
        e
    }

    /** Most recently saved entry (used by the dashboard quick banner). */
    suspend fun latest(): Entry? = withContext(Dispatchers.IO) {
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".json") }.orEmpty()
        var best: Entry? = null
        for (f in files.sortedByDescending { it.lastModified() }) {
            val e = decode(f) ?: continue
            if (best == null || e.savedAtMs > best.savedAtMs) best = e
        }
        best
    }

    suspend fun put(entry: Entry): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            if (!dir.exists()) dir.mkdirs()
            val target = fileFor(entry.key)
            val tmp = File(dir, target.name + ".tmp")
            tmp.writeText(encode(entry), Charsets.UTF_8)
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                target.writeText(tmp.readText(Charsets.UTF_8), Charsets.UTF_8)
                tmp.delete()
            }
            prune()
            true
        }.getOrDefault(false)
    }

    suspend fun updateCritique(key: String, critique: CurveCritique?, lang: String?): Boolean {
        val existing = get(key) ?: return false
        return put(existing.copy(critique = critique, critiqueLang = lang, savedAtMs = existing.savedAtMs))
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        dir.listFiles()?.forEach { runCatching { it.delete() } }
        Unit
    }

    /** Prune by `lastModified` (oldest first) until within [MAX_FILES] and [MAX_TOTAL_BYTES]. */
    internal fun prune() {
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".json") }
            ?.sortedBy { it.lastModified() }?.toMutableList() ?: return
        var total = files.sumOf { it.length() }
        while (files.isNotEmpty() && (files.size > MAX_FILES || total > MAX_TOTAL_BYTES)) {
            val oldest = files.removeAt(0)
            total -= oldest.length()
            runCatching { oldest.delete() }
        }
    }
}
