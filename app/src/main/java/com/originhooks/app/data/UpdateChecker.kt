package com.originhooks.app.data

import com.originhooks.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

data class ReleaseInfo(
    val tagName: String,
    val title: String,
    val isPrerelease: Boolean,
    val htmlUrl: String,
    val apkDownloadUrl: String?,
    val notes: String,
)

sealed class UpdateCheckResult {
    data class UpdateAvailable(val release: ReleaseInfo) : UpdateCheckResult()
    data class UpToDate(val currentVersion: String) : UpdateCheckResult()
    data class Failed(val reason: String) : UpdateCheckResult()
}

object UpdateChecker {
    const val REPO_URL = "https://github.com/Doctor1911/OriginHooks"
    private const val RELEASES_API_URL =
        "https://api.github.com/repos/Doctor1911/OriginHooks/releases?per_page=5"

    suspend fun checkForUpdates(): UpdateCheckResult = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(RELEASES_API_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 8_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "OriginHooks/${BuildConfig.VERSION_NAME}")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                return@withContext UpdateCheckResult.Failed("HTTP $code")
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val arr = JSONArray(body)
            if (arr.length() == 0) {
                return@withContext UpdateCheckResult.UpToDate(BuildConfig.VERSION_NAME)
            }

            // Pick the first non-draft release (includes Pre-release / Beta builds)
            var latest: ReleaseInfo? = null
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (obj.optBoolean("draft", false)) continue
                val tag = obj.optString("tag_name", "").trim()
                if (tag.isEmpty()) continue
                val name = obj.optString("name", tag).trim().ifEmpty { tag }
                val pre = obj.optBoolean("prerelease", false)
                val htmlUrl = obj.optString("html_url", REPO_URL)
                val notes = obj.optString("body", "").trim()

                var apkUrl: String? = null
                val assets = obj.optJSONArray("assets")
                if (assets != null) {
                    for (j in 0 until assets.length()) {
                        val a = assets.optJSONObject(j) ?: continue
                        val aName = a.optString("name", "")
                        if (aName.endsWith(".apk", ignoreCase = true)) {
                            apkUrl = a.optString("browser_download_url", "").takeIf { it.isNotBlank() }
                            break
                        }
                    }
                }
                latest = ReleaseInfo(
                    tagName = tag,
                    title = name,
                    isPrerelease = pre,
                    htmlUrl = htmlUrl,
                    apkDownloadUrl = apkUrl,
                    notes = notes,
                )
                break
            }

            if (latest == null) {
                return@withContext UpdateCheckResult.UpToDate(BuildConfig.VERSION_NAME)
            }
            if (isNewerVersion(latest.tagName, BuildConfig.VERSION_NAME)) {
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
