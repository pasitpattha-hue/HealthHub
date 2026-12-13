package com.example.data.remote

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

data class OtaReleaseInfo(
    val tagName: String,
    val versionName: String,
    val currentVersionName: String,
    val isUpdateAvailable: Boolean,
    val changelog: String,
    val apkDownloadUrl: String?,
    val apkFileName: String?,
    val apkSizeBytes: Long,
    val htmlUrl: String,
    val noReleasePublishedYet: Boolean = false,
)

/**
 * Self-hosted GitHub Releases OTA updater for HealthHub Android.
 */
object HealthHubOtaUpdater {

    const val GITHUB_OWNER = "pasitpattha-hue"
    const val GITHUB_REPO = "HealthHub"
    const val RELEASES_API_URL =
        "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"
    const val RELEASES_HTML_URL =
        "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases"
    private const val APK_MIME_TYPE = "application/vnd.android.package-archive"

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    fun normalizeVersionTag(rawTag: String): String {
        return rawTag.trim().removePrefix("v").removePrefix("V").trim()
    }

    private data class ParsedSemVer(
        val coreParts: List<Int>,
        val preRelease: List<String>,
    )

    private fun parseSemVer(raw: String): ParsedSemVer {
        val cleaned = normalizeVersionTag(raw).substringBefore('+').trim()
        val dashIdx = cleaned.indexOf('-')
        val coreStr = if (dashIdx >= 0) cleaned.substring(0, dashIdx) else cleaned
        val preStr = if (dashIdx >= 0) cleaned.substring(dashIdx + 1) else ""

        val coreParts = coreStr
            .split('.')
            .map { seg -> seg.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
            .ifEmpty { listOf(0) }

        val preParts = if (preStr.isBlank()) {
            emptyList()
        } else {
            preStr.split('.').filter { it.isNotBlank() }
        }
        return ParsedSemVer(coreParts, preParts)
    }

    /**
     * Compares two semantic version strings (`> 0` when [remoteVersion] is newer than [localVersion]).
     */
    fun compareSemVer(remoteVersion: String, localVersion: String): Int {
        val r = parseSemVer(remoteVersion)
        val l = parseSemVer(localVersion)
        val maxLen = maxOf(r.coreParts.size, l.coreParts.size)
        for (i in 0 until maxLen) {
            val rv = r.coreParts.getOrElse(i) { 0 }
            val lv = l.coreParts.getOrElse(i) { 0 }
            if (rv != lv) return rv.compareTo(lv)
        }

        if (r.preRelease.isEmpty() && l.preRelease.isEmpty()) return 0
        if (r.preRelease.isEmpty()) return 1
        if (l.preRelease.isEmpty()) return -1

        val maxPre = maxOf(r.preRelease.size, l.preRelease.size)
        for (i in 0 until maxPre) {
            val rp = r.preRelease.getOrNull(i) ?: return -1
            val lp = l.preRelease.getOrNull(i) ?: return 1
            val rNum = rp.toIntOrNull()
            val lNum = lp.toIntOrNull()
            val cmp = when {
                rNum != null && lNum != null -> rNum.compareTo(lNum)
                rNum != null -> -1
                lNum != null -> 1
                else -> rp.compareTo(lp, ignoreCase = true)
            }
            if (cmp != 0) return cmp
        }
        return 0
    }

    fun isNewerVersion(remoteTagOrVersion: String, currentVersion: String): Boolean {
        return compareSemVer(remoteTagOrVersion, currentVersion) > 0
    }

    fun parseReleaseJson(
        rawJson: String,
        currentVersion: String = BuildConfig.VERSION_NAME,
    ): OtaReleaseInfo {
        val json = JSONObject(rawJson)
        val tagName = json.optString("tag_name", "").trim()
        val normalizedRemote = normalizeVersionTag(tagName)
        val normalizedCurrent = normalizeVersionTag(currentVersion)
        val body = json.optString("body", "").trim()
        val htmlUrl = json.optString("html_url", RELEASES_HTML_URL).ifBlank { RELEASES_HTML_URL }

        var apkUrl: String? = null
        var apkName: String? = null
        var apkSize = 0L
        val assets = json.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "")
                val url = asset.optString("browser_download_url", "")
                if (name.endsWith(".apk", ignoreCase = true) && url.isNotBlank()) {
                    apkUrl = url
                    apkName = name
                    apkSize = asset.optLong("size", 0L)
                    break
                }
            }
        }

        return OtaReleaseInfo(
            tagName = tagName.ifBlank { "v$normalizedCurrent" },
            versionName = normalizedRemote.ifBlank { normalizedCurrent },
            currentVersionName = normalizedCurrent,
            isUpdateAvailable = normalizedRemote.isNotBlank() && isNewerVersion(normalizedRemote, normalizedCurrent),
            changelog = body.ifBlank { "ไม่มีรายละเอียดการเปลี่ยนแปลง" },
            apkDownloadUrl = apkUrl,
            apkFileName = apkName,
            apkSizeBytes = apkSize,
            htmlUrl = htmlUrl,
            noReleasePublishedYet = false,
        )
    }

    suspend fun checkLatestRelease(
        currentVersion: String = BuildConfig.VERSION_NAME,
    ): Result<OtaReleaseInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(RELEASES_API_URL)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "HealthHub-Android/${normalizeVersionTag(currentVersion)}")
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (resp.code == 404) {
                    val normalizedCurrent = normalizeVersionTag(currentVersion)
                    return@runCatching OtaReleaseInfo(
                        tagName = "v$normalizedCurrent",
                        versionName = normalizedCurrent,
                        currentVersionName = normalizedCurrent,
                        isUpdateAvailable = false,
                        changelog = "ยังไม่มี Release ที่เผยแพร่บน GitHub (สร้าง Tag vX.Y.Z เพื่อเริ่ม OTA)",
                        apkDownloadUrl = null,
                        apkFileName = null,
                        apkSizeBytes = 0L,
                        htmlUrl = RELEASES_HTML_URL,
                        noReleasePublishedYet = true,
                    )
                }
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("GitHub API HTTP ${resp.code}")
                }
                parseReleaseJson(raw, currentVersion)
            }
        }
    }

    fun getCachedUpdateApkFile(context: Context): File {
        val otaDir = File(context.cacheDir, "ota")
        if (!otaDir.exists()) otaDir.mkdirs()
        return File(otaDir, "HealthHub-update.apk")
    }

    suspend fun downloadApkToCache(
        context: Context,
        downloadUrl: String,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val targetFile = getCachedUpdateApkFile(context)
            val partFile = File(targetFile.parentFile, "HealthHub-update.apk.part")
            if (partFile.exists()) partFile.delete()

            val req = Request.Builder()
                .url(downloadUrl)
                .header("Accept", "application/octet-stream")
                .header("User-Agent", "HealthHub-Android/${BuildConfig.VERSION_NAME}")
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("ดาวน์โหลด APK ไม่สำเร็จ (HTTP ${resp.code})")
                }
                val body = resp.body ?: throw IllegalStateException("ไม่พบข้อมูลไฟล์ APK")
                val total = body.contentLength()
                var downloaded = 0L
                val buffer = ByteArray(16 * 1024)

                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { output ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            onProgress(downloaded, total)
                        }
                        output.flush()
                    }
                }
            }

            if (targetFile.exists()) targetFile.delete()
            if (!partFile.renameTo(targetFile)) {
                partFile.copyTo(targetFile, overwrite = true)
                partFile.delete()
            }
            targetFile
        }
    }

    fun buildApkFileProviderUri(context: Context, apkFile: File): Uri {
        return FileProvider.getUriForFile(
            context,
            "${BuildConfig.APPLICATION_ID}.fileprovider",
            apkFile,
        )
    }

    fun launchDirectSystemInstall(context: Context, apkFile: File): Result<Unit> {
        if (!apkFile.exists()) {
            return Result.failure(IllegalStateException("ไม่พบไฟล์ APK ที่ดาวน์โหลดไว้"))
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(settingsIntent) }
            return Result.failure(
                IllegalStateException("กรุณาอนุญาต 'ติดตั้งแอปที่ไม่รู้จัก' ให้ HealthHub แล้วกดติดตั้งอีกครั้ง")
            )
        }

        return runCatching {
            val uri = buildApkFileProviderUri(context, apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, APK_MIME_TYPE)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }
}
