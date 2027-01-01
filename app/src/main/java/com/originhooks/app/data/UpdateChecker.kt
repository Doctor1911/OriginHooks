package com.originhooks.app.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.originhooks.app.BuildConfig
import com.originhooks.app.model.UpdateChannel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

data class ReleaseInfo(
    val tagName: String,
    val title: String,
    val isPrerelease: Boolean,
    val htmlUrl: String,
    val apkDownloadUrl: String?,
    val notes: String,
    val directApkDownloadUrl: String? = apkDownloadUrl,
    val commitSha: String? = null,
    val publishedEpochSec: Long? = null,
    val viaProxy: Boolean = false,
)

sealed class UpdateCheckResult {
    data class UpdateAvailable(val release: ReleaseInfo) : UpdateCheckResult()
    data class UpToDate(val currentVersion: String) : UpdateCheckResult()
    data class Failed(val reason: String) : UpdateCheckResult()
}

object UpdateChecker {
    const val REPO_URL = "https://github.com/Doctor1911/OriginHooks"
    const val DEFAULT_GH_PROXY = "https://gh-proxy.org/"
    private const val PART_CACHE_TTL_MS = 10L * 60L * 1000L
    private const val APK_CACHE_TTL_MS = 24L * 60L * 60L * 1000L
    private val GH_PROXY_MIRRORS = listOf(
        "https://gh-proxy.org/",
        "https://ghfast.top/",
    )

    private const val RELEASES_API_URL =
        "https://api.github.com/repos/Doctor1911/OriginHooks/releases?per_page=10"
    private const val NIGHTLY_RELEASE_API_URL =
        "https://api.github.com/repos/Doctor1911/OriginHooks/releases/tags/nightly"
    private const val LATEST_WEB_URL =
        "https://github.com/Doctor1911/OriginHooks/releases/latest"
    private const val NIGHTLY_WEB_URL =
        "https://github.com/Doctor1911/OriginHooks/releases/tag/nightly"

    private val COMMIT_MARKER_REGEX = Regex("""commit:\s*([0-9a-fA-F]{7,12})""", RegexOption.IGNORE_CASE)
    private val NIGHTLY_APK_SHA_REGEX = Regex("""OriginHooks-nightly-\d{8}-([0-9a-fA-F]{7,12})\.apk""")
    private val RELEASE_TAG_HREF_REGEX = Regex("""/Doctor1911/OriginHooks/releases/tag/([^"'\s<>?#]+)""")
    private val BUILT_AT_ICT_REGEX = Regex(
        """Built at:(?:\*\*|</strong>)?\s*(\d{4}-\d{2}-\d{2}\s+\d{2}:\d{2})\s+ICT""",
        RegexOption.IGNORE_CASE,
    )

    fun proxifyUrl(rawUrl: String, proxyBase: String = DEFAULT_GH_PROXY): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return trimmed
        if (GH_PROXY_MIRRORS.any { trimmed.startsWith(it, ignoreCase = true) }) return trimmed
        val base = if (proxyBase.endsWith('/')) proxyBase else "$proxyBase/"
        return base + trimmed
    }

    suspend fun checkForUpdates(
        channel: UpdateChannel = UpdateChannel.STABLE,
        useGhProxy: Boolean = false,
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        when (channel) {
            UpdateChannel.STABLE -> checkStableUpdates(useGhProxy)
            UpdateChannel.NIGHTLY -> checkNightlyUpdates(useGhProxy)
        }
    }

    /**
     * Downloads the release APK into `cacheDir/updates/` with automatic direct / gh-proxy fallback
     * and ZIP/APK header validation, reporting 0..100 progress.
     */
    suspend fun downloadApkToCache(
        context: Context,
        release: ReleaseInfo,
        preferGhProxy: Boolean,
        onProgress: (Int) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        val rawDirect = release.directApkDownloadUrl ?: release.apkDownloadUrl
            ?: return@withContext Result.failure(IllegalStateException("No APK URL"))
        val candidates = buildDownloadCandidates(rawDirect, preferGhProxy)
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        // Clean up any older cached APKs before downloading
        dir.listFiles()?.forEach { runCatching { it.delete() } }

        val safeTag = release.tagName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "latest" }
        val targetFile = File(dir, "OriginHooks-$safeTag.apk")
        val partFile = File(dir, "OriginHooks-$safeTag.apk.part")

        var lastError: Throwable? = null
        for (candidateUrl in candidates) {
            runCatching { partFile.delete() }
            val attempt = runCatching {
                streamApkWithRedirects(candidateUrl, partFile, onProgress)
                if (partFile.length() < 100_000L || !hasZipMagicHeader(partFile)) {
                    error("Downloaded file is not a valid APK")
                }
                if (targetFile.exists()) targetFile.delete()
                if (!partFile.renameTo(targetFile)) {
                    partFile.copyTo(targetFile, overwrite = true)
                    partFile.delete()
                }
                targetFile
            }
            if (attempt.isSuccess) {
                return@withContext attempt
            }
            lastError = attempt.exceptionOrNull()
        }
        runCatching { partFile.delete() }
        Result.failure(lastError ?: IllegalStateException("Download failed"))
    }

    /**
     * Removes stale cached update APKs in `cacheDir/updates/` on app startup so completed
     * updates or abandoned downloads do not linger indefinitely in app cache.
     */
    fun cleanupStaleCachedApks(context: Context) {
        val dir = File(context.cacheDir, "updates")
        if (!dir.isDirectory) return
        val appLastUpdateTime = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager
                    .getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
                    .lastUpdateTime
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
            }
        } catch (_: Throwable) {
            0L
        }
        val now = System.currentTimeMillis()
        dir.listFiles()?.forEach { file ->
            if (!file.isFile) return@forEach
            val ageMs = now - file.lastModified()
            val shouldDelete = when {
                file.name.endsWith(".part") -> ageMs > PART_CACHE_TTL_MS
                file.name.endsWith(".apk") -> {
                    (appLastUpdateTime > 0L && file.lastModified() <= appLastUpdateTime) ||
                        ageMs > APK_CACHE_TTL_MS
                }
                else -> false
            }
            if (shouldDelete) {
                try {
                    file.delete()
                } catch (_: Throwable) {
                    // Best-effort cache cleanup.
                }
            }
        }
    }

    /**
     * Launches Android's system PackageInstaller for [apkFile] via FileProvider.
     * Returns `true` if the installer UI was launched, or `false` if the user must first grant
     * "Install unknown apps" permission (in which case the system permission screen is opened).
     */
    fun launchApkInstaller(context: Context, apkFile: File): Boolean {
        if (!apkFile.isFile || apkFile.length() <= 0L) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(permIntent) }
            return false
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(installIntent)
        return true
    }

    private fun buildDownloadCandidates(rawUrl: String, preferGhProxy: Boolean): List<String> {
        val cleanDirect = GH_PROXY_MIRRORS.fold(rawUrl.trim()) { acc, mirror ->
            if (acc.startsWith(mirror, ignoreCase = true)) acc.removePrefix(mirror) else acc
        }
        val proxied = GH_PROXY_MIRRORS.map { proxifyUrl(cleanDirect, it) }
        return if (preferGhProxy) {
            (proxied + cleanDirect).distinct()
        } else {
            (listOf(cleanDirect) + proxied).distinct()
        }
    }

    private fun streamApkWithRedirects(
        startUrl: String,
        destFile: File,
        onProgress: (Int) -> Unit,
    ) {
        var currentUrl = startUrl
        var conn: HttpURLConnection? = null
        try {
            var redirects = 0
            while (redirects < 6) {
                conn?.disconnect()
                conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = false
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    setRequestProperty("User-Agent", "OriginHooks/${BuildConfig.VERSION_NAME}")
                }
                val code = conn.responseCode
                if (code in 300..399) {
                    val loc = conn.getHeaderField("Location").orEmpty().trim()
                    if (loc.isEmpty()) error("HTTP $code without Location")
                    currentUrl = if (loc.startsWith("http", ignoreCase = true)) loc else URL(URL(currentUrl), loc).toString()
                    redirects++
                    continue
                }
                if (code !in 200..299) error("HTTP $code")
                val total = conn.contentLengthLong
                onProgress(0)
                conn.inputStream.use { input ->
                    FileOutputStream(destFile).use { output ->
                        val buf = ByteArray(16_384)
                        var downloaded = 0L
                        var lastPct = -1
                        while (true) {
                            val read = input.read(buf)
                            if (read < 0) break
                            output.write(buf, 0, read)
                            downloaded += read
                            if (total > 0L) {
                                val pct = ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    onProgress(pct)
                                }
                            }
                        }
                        output.flush()
                    }
                }
                onProgress(100)
                return
            }
            error("Too many redirects")
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun hasZipMagicHeader(file: File): Boolean = runCatching {
        file.inputStream().use { ins ->
            val hdr = ByteArray(4)
            ins.read(hdr) == 4 && hdr[0] == 0x50.toByte() && hdr[1] == 0x4B.toByte() &&
                hdr[2] == 0x03.toByte() && hdr[3] == 0x04.toByte()
        }
    }.getOrDefault(false)

    private fun checkStableUpdates(useGhProxy: Boolean): UpdateCheckResult {
        val apiResult = fetchStableFromApi(useGhProxy)
        if (apiResult !is UpdateCheckResult.Failed) {
            return apiResult
        }
        // Fallback 1: Direct GitHub /releases/latest redirect (immune to API 60 req/hr limit)
        val webResult = fetchStableFromLatestRedirect(useGhProxy = useGhProxy, viaProxyFallback = false)
        if (webResult !is UpdateCheckResult.Failed) {
            return webResult
        }
        // Fallback 2: gh-proxy mirror check (for networks where github.com is slow/blocked)
        val proxyResult = fetchStableViaGhProxy()
        return if (proxyResult !is UpdateCheckResult.Failed) proxyResult else apiResult
    }

    private fun checkNightlyUpdates(useGhProxy: Boolean): UpdateCheckResult {
        val apiResult = fetchNightlyFromApi(useGhProxy)
        if (apiResult !is UpdateCheckResult.Failed) {
            return apiResult
        }
        // Fallback: fetch nightly release page via direct or gh-proxy mirror
        val webResult = fetchNightlyFromWeb(useGhProxy)
        return if (webResult !is UpdateCheckResult.Failed) webResult else apiResult
    }

    private fun fetchStableFromApi(useGhProxy: Boolean): UpdateCheckResult {
        var conn: HttpURLConnection? = null
        return try {
            conn = openConnection(RELEASES_API_URL, acceptJson = true)
            val code = conn.responseCode
            if (code !in 200..299) {
                return UpdateCheckResult.Failed("HTTP $code")
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val arr = JSONArray(body)
            var latest: ReleaseInfo? = null
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (obj.optBoolean("draft", false)) continue
                val tag = obj.optString("tag_name", "").trim()
                if (tag.isEmpty() || tag.equals("nightly", ignoreCase = true)) continue
                // Stable channel skips rolling nightly / pre-release builds
                if (obj.optBoolean("prerelease", false)) continue
                latest = parseReleaseObject(obj, useGhProxy = useGhProxy, viaProxy = useGhProxy)
                break
            }

            if (latest == null) {
                UpdateCheckResult.UpToDate(BuildConfig.VERSION_NAME)
            } else if (BuildConfig.IS_NIGHTLY_BUILD || isNewerVersion(latest.tagName, BuildConfig.VERSION_NAME)) {
                UpdateCheckResult.UpdateAvailable(latest)
            } else {
                UpdateCheckResult.UpToDate(BuildConfig.VERSION_NAME)
            }
        } catch (err: Throwable) {
            UpdateCheckResult.Failed(err.message ?: err.javaClass.simpleName)
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun fetchStableFromLatestRedirect(
        useGhProxy: Boolean,
        viaProxyFallback: Boolean,
    ): UpdateCheckResult {
        var conn: HttpURLConnection? = null
        return try {
            conn = openConnection(LATEST_WEB_URL, method = "HEAD", followRedirects = false)
            val code = conn.responseCode
            val location = conn.getHeaderField("Location").orEmpty().trim()
            val tagMarker = "/releases/tag/"
            val idx = location.indexOf(tagMarker)
            if (code in 300..399 && idx >= 0) {
                val tag = location.substring(idx + tagMarker.length)
                    .substringBefore('?')
                    .substringBefore('#')
                    .trim()
                if (tag.isEmpty() || tag.equals("nightly", ignoreCase = true)) {
                    return UpdateCheckResult.Failed("Empty release tag")
                }
                val htmlUrl = if (location.startsWith("http")) location else "$REPO_URL/releases/tag/$tag"
                val applyProxy = useGhProxy || viaProxyFallback
                val info = ReleaseInfo(
                    tagName = tag,
                    title = "OriginHooks $tag",
                    isPrerelease = false,
                    htmlUrl = htmlUrl,
                    apkDownloadUrl = null,
                    notes = "",
                    directApkDownloadUrl = null,
                    viaProxy = applyProxy,
                )
                if (BuildConfig.IS_NIGHTLY_BUILD || isNewerVersion(info.tagName, BuildConfig.VERSION_NAME)) {
                    UpdateCheckResult.UpdateAvailable(info)
                } else {
                    UpdateCheckResult.UpToDate(BuildConfig.VERSION_NAME)
                }
            } else {
                UpdateCheckResult.Failed("HTTP $code")
            }
        } catch (err: Throwable) {
            UpdateCheckResult.Failed(err.message ?: err.javaClass.simpleName)
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun fetchStableViaGhProxy(): UpdateCheckResult {
        for (mirror in GH_PROXY_MIRRORS) {
            var conn: HttpURLConnection? = null
            try {
                val url = proxifyUrl(LATEST_WEB_URL, mirror)
                conn = openConnection(url, method = "GET", followRedirects = true)
                val code = conn.responseCode
                if (code !in 200..299) continue
                val body = conn.inputStream.bufferedReader().use { it.readText().take(64_000) }
                val finalUrl = conn.url?.toString().orEmpty()
                val tag = extractTagFromUrl(finalUrl)
                    ?: RELEASE_TAG_HREF_REGEX.findAll(body)
                        .map { it.groupValues[1].trim() }
                        .firstOrNull { it.isNotEmpty() && !it.equals("nightly", ignoreCase = true) }
                    ?: continue
                val apkHrefMatch = Regex(
                    """/Doctor1911/OriginHooks/releases/download/[^"'\s<>]+\.apk""",
                ).find(body)
                val directApk = apkHrefMatch?.value?.let { "https://github.com$it" }
                val info = ReleaseInfo(
                    tagName = tag,
                    title = "OriginHooks $tag",
                    isPrerelease = false,
                    htmlUrl = "$REPO_URL/releases/tag/$tag",
                    apkDownloadUrl = directApk?.let { proxifyUrl(it, mirror) },
                    notes = "",
                    directApkDownloadUrl = directApk,
                    viaProxy = directApk != null,
                )
                return if (BuildConfig.IS_NIGHTLY_BUILD || isNewerVersion(info.tagName, BuildConfig.VERSION_NAME)) {
                    UpdateCheckResult.UpdateAvailable(info)
                } else {
                    UpdateCheckResult.UpToDate(BuildConfig.VERSION_NAME)
                }
            } catch (_: Throwable) {
                // Try next mirror
            } finally {
                runCatching { conn?.disconnect() }
            }
        }
        return UpdateCheckResult.Failed("gh-proxy unreachable")
    }

    private fun fetchNightlyFromApi(useGhProxy: Boolean): UpdateCheckResult {
        var conn: HttpURLConnection? = null
        return try {
            conn = openConnection(NIGHTLY_RELEASE_API_URL, acceptJson = true)
            val code = conn.responseCode
            if (code == 404) {
                return UpdateCheckResult.UpToDate("nightly")
            }
            if (code !in 200..299) {
                return UpdateCheckResult.Failed("HTTP $code")
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val obj = JSONObject(body)
            val info = parseReleaseObject(obj, useGhProxy = useGhProxy, viaProxy = useGhProxy)
            evaluateNightlyResult(info)
        } catch (err: Throwable) {
            UpdateCheckResult.Failed(err.message ?: err.javaClass.simpleName)
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun fetchNightlyFromWeb(useGhProxy: Boolean): UpdateCheckResult {
        val candidates = if (useGhProxy) {
            GH_PROXY_MIRRORS.map { proxifyUrl(NIGHTLY_WEB_URL, it) to it } + (NIGHTLY_WEB_URL to null)
        } else {
            listOf(NIGHTLY_WEB_URL to null) + GH_PROXY_MIRRORS.map { proxifyUrl(NIGHTLY_WEB_URL, it) to it }
        }
        for ((url, mirror) in candidates) {
            var conn: HttpURLConnection? = null
            try {
                conn = openConnection(url, method = "GET", followRedirects = true)
                val code = conn.responseCode
                if (code !in 200..299) continue
                val body = conn.inputStream.bufferedReader().use { it.readText().take(96_000) }
                val apkMatch = NIGHTLY_APK_SHA_REGEX.find(body)
                val sha = COMMIT_MARKER_REGEX.find(body)?.groupValues?.getOrNull(1)
                    ?: apkMatch?.groupValues?.getOrNull(1)
                val apkName = apkMatch?.value
                val directApk = apkName?.let { "$REPO_URL/releases/download/nightly/$it" }
                val applyProxy = useGhProxy || mirror != null
                val proxyBase = mirror ?: DEFAULT_GH_PROXY
                val builtEpoch = parseBuiltAtIctEpochSec(body)
                val info = ReleaseInfo(
                    tagName = if (!sha.isNullOrBlank()) "nightly-$sha" else "nightly",
                    title = if (!sha.isNullOrBlank()) "OriginHooks Nightly ($sha)" else "OriginHooks Nightly",
                    isPrerelease = true,
                    htmlUrl = NIGHTLY_WEB_URL,
                    apkDownloadUrl = directApk?.let { if (applyProxy) proxifyUrl(it, proxyBase) else it },
                    notes = "",
                    directApkDownloadUrl = directApk,
                    commitSha = sha,
                    publishedEpochSec = builtEpoch,
                    viaProxy = applyProxy && directApk != null,
                )
                return evaluateNightlyResult(info)
            } catch (_: Throwable) {
                // Try next candidate
            } finally {
                runCatching { conn?.disconnect() }
            }
        }
        return UpdateCheckResult.Failed("Nightly feed unreachable")
    }

    private fun evaluateNightlyResult(info: ReleaseInfo): UpdateCheckResult {
        val remoteSha = info.commitSha?.trim().orEmpty()
        val localSha = BuildConfig.GIT_SHA.trim()
        val currentLabel = if (BuildConfig.IS_NIGHTLY_BUILD) {
            "nightly · $localSha"
        } else {
            "${BuildConfig.VERSION_NAME} · $localSha"
        }
        val isSameCommit = remoteSha.isNotEmpty() &&
            localSha.isNotEmpty() &&
            remoteSha.equals(localSha, ignoreCase = true)
        if (isSameCommit) {
            return UpdateCheckResult.UpToDate(currentLabel)
        }
        val localCommitEpoch = BuildConfig.GIT_COMMIT_EPOCH_SEC
        val remoteEpoch = info.publishedEpochSec ?: 0L
        if (localCommitEpoch > 0L && remoteEpoch > 0L && remoteEpoch <= localCommitEpoch) {
            return UpdateCheckResult.UpToDate(currentLabel)
        }
        return UpdateCheckResult.UpdateAvailable(info)
    }

    private fun parseIsoUtcEpochSec(raw: String?): Long? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        return runCatching {
            val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            fmt.parse(text)?.time?.div(1000L)
        }.getOrNull()
    }

    private fun parseBuiltAtIctEpochSec(text: String): Long? {
        val stamp = BUILT_AT_ICT_REGEX.find(text)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        if (stamp.isEmpty()) return null
        return runCatching {
            val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("GMT+07:00")
            }
            fmt.parse(stamp)?.time?.div(1000L)
        }.getOrNull()
    }

    private fun parseReleaseObject(
        obj: JSONObject,
        useGhProxy: Boolean,
        viaProxy: Boolean,
    ): ReleaseInfo {
        val rawTag = obj.optString("tag_name", "").trim()
        val name = obj.optString("name", rawTag).trim().ifEmpty { rawTag }
        val pre = obj.optBoolean("prerelease", false)
        val htmlUrl = obj.optString("html_url", REPO_URL)
        val notes = obj.optString("body", "").trim()

        var datedApkUrl: String? = null
        var datedApkUpdatedAt: String? = null
        var fallbackApkUrl: String? = null
        var fallbackApkUpdatedAt: String? = null
        var shaFromAsset: String? = null
        val assets = obj.optJSONArray("assets")
        if (assets != null) {
            for (j in 0 until assets.length()) {
                val a = assets.optJSONObject(j) ?: continue
                val aName = a.optString("name", "")
                if (!aName.endsWith(".apk", ignoreCase = true)) continue
                val dl = a.optString("browser_download_url", "").takeIf { it.isNotBlank() } ?: continue
                val assetTs = a.optString("updated_at", "").ifBlank { a.optString("created_at", "") }
                val m = NIGHTLY_APK_SHA_REGEX.find(aName)
                if (m != null) {
                    shaFromAsset = m.groupValues[1]
                    datedApkUrl = dl
                    datedApkUpdatedAt = assetTs
                } else if (fallbackApkUrl == null) {
                    fallbackApkUrl = dl
                    fallbackApkUpdatedAt = assetTs
                }
            }
        }
        val directApk = datedApkUrl ?: fallbackApkUrl
        val selectedAssetUpdatedAt = if (datedApkUrl != null) datedApkUpdatedAt else fallbackApkUpdatedAt
        val commitSha = COMMIT_MARKER_REGEX.find(notes)?.groupValues?.getOrNull(1) ?: shaFromAsset
        val publishedEpochSec = parseBuiltAtIctEpochSec(notes)
            ?: parseIsoUtcEpochSec(selectedAssetUpdatedAt)
            ?: parseIsoUtcEpochSec(obj.optString("published_at", ""))
        val displayTag = if (rawTag.equals("nightly", ignoreCase = true) && !commitSha.isNullOrBlank()) {
            "nightly-$commitSha"
        } else {
            rawTag
        }
        val resolvedDownload = if (directApk != null && useGhProxy) proxifyUrl(directApk) else directApk

        return ReleaseInfo(
            tagName = displayTag,
            title = name,
            isPrerelease = pre,
            htmlUrl = htmlUrl,
            apkDownloadUrl = resolvedDownload,
            notes = notes,
            directApkDownloadUrl = directApk,
            commitSha = commitSha,
            publishedEpochSec = publishedEpochSec,
            viaProxy = viaProxy && resolvedDownload != null,
        )
    }

    private fun extractTagFromUrl(url: String): String? {
        val marker = "/releases/tag/"
        val idx = url.indexOf(marker)
        if (idx < 0) return null
        return url.substring(idx + marker.length)
            .substringBefore('?')
            .substringBefore('#')
            .trim()
            .takeIf { it.isNotEmpty() && !it.equals("nightly", ignoreCase = true) }
    }

    private fun openConnection(
        url: String,
        method: String = "GET",
        acceptJson: Boolean = false,
        followRedirects: Boolean = true,
    ): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod = method
        instanceFollowRedirects = followRedirects
        connectTimeout = 8_000
        readTimeout = 8_000
        if (acceptJson) {
            setRequestProperty("Accept", "application/vnd.github+json")
        }
        setRequestProperty("User-Agent", "OriginHooks/${BuildConfig.VERSION_NAME}")
    }

    internal fun isNewerVersion(remoteTag: String, localVersion: String): Boolean {
        val r = parseSemver(remoteTag)
        val l = parseSemver(localVersion)
        for (i in 0..2) {
            if (r[i] != l[i]) return r[i] > l[i]
        }
        // Same numeric version: stable beats beta/pre-release
        val rBeta = remoteTag.contains("beta", ignoreCase = true) ||
            remoteTag.contains("alpha", ignoreCase = true) ||
            remoteTag.contains("rc", ignoreCase = true)
        val lBeta = localVersion.contains("beta", ignoreCase = true) ||
            localVersion.contains("alpha", ignoreCase = true) ||
            localVersion.contains("rc", ignoreCase = true)
        return !rBeta && lBeta
    }

    private fun parseSemver(raw: String): IntArray {
        val clean = raw.trim().removePrefix("v").removePrefix("V")
            .substringBefore('-')
            .substringBefore(' ')
        val parts = clean.split('.')
        return intArrayOf(
            parts.getOrNull(0)?.toIntOrNull() ?: 0,
            parts.getOrNull(1)?.toIntOrNull() ?: 0,
            parts.getOrNull(2)?.toIntOrNull() ?: 0,
        )
    }
}
