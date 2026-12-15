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
    private const val LATEST_WEB_URL =
        "https://github.com/Doctor1911/OriginHooks/releases/latest"

    suspend fun checkForUpdates(): UpdateCheckResult = withContext(Dispatchers.IO) {
        val apiResult = fetchFromGitHubApi()
        if (apiResult !is UpdateCheckResult.Failed) {
            return@withContext apiResult
        }
        // Fallback to GitHub web redirect (immune to 60 req/hr API IP rate-limit HTTP 403/429)
        val webResult = fetchFromLatestRedirect()
        if (webResult !is UpdateCheckResult.Failed) {
            webResult
        } else {
            apiResult
        }
    }

    private fun fetchFromGitHubApi(): UpdateCheckResult {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(RELEASES_API_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 8_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "OriginHooks/${BuildConfig.VERSION_NAME}")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                return UpdateCheckResult.Failed("HTTP $code")
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val arr = JSONArray(body)
            if (arr.length() == 0) {
                return UpdateCheckResult.UpToDate(BuildConfig.VERSION_NAME)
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
                UpdateCheckResult.UpToDate(BuildConfig.VERSION_NAME)
            } else if (isNewerVersion(latest.tagName, BuildConfig.VERSION_NAME)) {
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

    private fun fetchFromLatestRedirect(): UpdateCheckResult {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(LATEST_WEB_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
                instanceFollowRedirects = false
                connectTimeout = 8_000
                readTimeout = 8_000
                setRequestProperty("User-Agent", "OriginHooks/${BuildConfig.VERSION_NAME}")
            }
            val code = conn.responseCode
            val location = conn.getHeaderField("Location").orEmpty().trim()
            val tagMarker = "/releases/tag/"
            val idx = location.indexOf(tagMarker)
            if (code in 300..399 && idx >= 0) {
                val tag = location.substring(idx + tagMarker.length)
                    .substringBefore('?')
                    .substringBefore('#')
                    .trim()
                if (tag.isEmpty()) return UpdateCheckResult.Failed("Empty release tag")
                val htmlUrl = if (location.startsWith("http")) location else "$REPO_URL/releases/tag/$tag"
                val apkUrl = "$REPO_URL/releases/download/$tag/OriginHooks-$tag.apk"
                val pre = tag.contains("beta", ignoreCase = true) ||
                    tag.contains("alpha", ignoreCase = true) ||
                    tag.contains("rc", ignoreCase = true)
                val info = ReleaseInfo(
                    tagName = tag,
                    title = "OriginHooks $tag",
                    isPrerelease = pre,
                    htmlUrl = htmlUrl,
                    apkDownloadUrl = apkUrl,
                    notes = "",
                )
                if (isNewerVersion(info.tagName, BuildConfig.VERSION_NAME)) {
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
