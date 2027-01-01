package com.originhooks.app.diagnostics

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import com.originhooks.app.BuildConfig
import com.originhooks.app.impact.ImpactStore
import com.originhooks.app.perf.PerfSessionStore
import com.originhooks.app.xposed.diag.HookDiagnosticTracker
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Diagnostics ContentProvider supporting:
 * 1. Ephemeral nonce-gated live probe reports (`method == "report"`).
 * 2. UID-verified passive startup check-ins (`method == "checkin"`) cached per boot & app version
 *    so on-demand target apps (PackageInstaller, FinaSU, SmartShot, GameCube, Updater) retain
 *    their verified hook health even after Android/OriginOS freezes or stops them.
 */
class DiagnosticsProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val payload = extras?.getString(HookDiagnosticTracker.EXTRA_PAYLOAD) ?: return null
        val maxLen = if (method == HookDiagnosticTracker.METHOD_PERF_SESSION) {
            MAX_PERF_PAYLOAD_CHARS
        } else {
            MAX_PAYLOAD_CHARS
        }
        if (payload.length > maxLen) return null
        return when (method) {
            HookDiagnosticTracker.METHOD_REPORT -> {
                val accepted = DiagnosticsProbeSession.acceptReport(arg, payload)
                if (accepted) Bundle().apply { putBoolean("ok", true) } else null
            }
            HookDiagnosticTracker.METHOD_CHECKIN -> {
                val ctx = context ?: return null
                val accepted = DiagCheckinStore.acceptCheckin(ctx, Binder.getCallingUid(), arg, payload)
                if (accepted) Bundle().apply { putBoolean("ok", true) } else null
            }
            HookDiagnosticTracker.METHOD_IMPACT -> {
                val ctx = context ?: return null
                val accepted = ImpactStore.acceptBatch(ctx, Binder.getCallingUid(), arg, payload)
                if (accepted) Bundle().apply { putBoolean("ok", true) } else null
            }
            HookDiagnosticTracker.METHOD_PERF_SESSION -> {
                val ctx = context ?: return null
                val accepted = PerfSessionStore.acceptIncomingSession(ctx, Binder.getCallingUid(), arg, payload)
                if (accepted) Bundle().apply { putBoolean("ok", true) } else null
            }
            else -> null
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    companion object {
        private const val MAX_PAYLOAD_CHARS = 196_608
        private const val MAX_PERF_PAYLOAD_CHARS = 450_000
    }
}

object DiagnosticsProbeSession {
    @Volatile
    private var activeNonce: String? = null
    @Volatile
    private var expiresAtMs: Long = 0L

    private val reports = ConcurrentHashMap<String, ProcessDiagSnapshot>()

    fun begin(nonce: String, ttlMs: Long = 5_000L) {
        reports.clear()
        activeNonce = nonce
        expiresAtMs = System.currentTimeMillis() + ttlMs
    }

    fun end(): List<ProcessDiagSnapshot> {
        activeNonce = null
        expiresAtMs = 0L
        return reports.values.sortedWith(
            compareByDescending<ProcessDiagSnapshot> { it.isSystemServer }
                .thenBy { it.packageName }
                .thenBy { it.processName },
        )
    }

    fun currentCount(): Int = reports.size

    fun hasResponded(scope: String): Boolean =
        reports.values.any { FeatureScopeCatalog.matchesSnapshot(scope, it) }

    fun acceptReport(nonce: String?, rawJson: String): Boolean {
        val expected = activeNonce ?: return false
        if (nonce.isNullOrBlank() || nonce != expected) return false
        if (System.currentTimeMillis() > expiresAtMs) return false
        val snap = parseSnapshot(rawJson) ?: return false
        val key = "${snap.packageName}|${snap.processName}|${snap.pid}"
        reports[key] = snap
        return true
    }

    internal fun parseSnapshot(rawJson: String, fromCacheAtMs: Long? = null): ProcessDiagSnapshot? {
        return runCatching {
            val root = JSONObject(rawJson)
            val processName = root.optString("processName", "")
            val packageName = root.optString("packageName", processName)
            val isSystemServer = root.optBoolean("isSystemServer", false)
            val pid = root.optInt("pid", -1)
            val uptimeSec = root.optLong("uptimeSec", 0L)
            val hotReloadCount = root.optInt("hotReloadCount", 0)
            val frameworkName = root.optString("frameworkName", "")
            val apiVersion = root.optInt("apiVersion", 0)
            val remotePrefsKeyCount = root.optInt("remotePrefsKeyCount", -1)
            val moduleWarnings = root.optJSONArray("moduleWarnings").toStringList()
            val moduleErrors = root.optJSONArray("moduleErrors").toStringList()

            val featuresMap = LinkedHashMap<String, FeatureProcessSnapshot>()
            val featuresObj = root.optJSONObject("features")
            if (featuresObj != null) {
                val keys = featuresObj.keys()
                while (keys.hasNext()) {
                    val fid = keys.next()
                    val fObj = featuresObj.optJSONObject(fid) ?: continue
                    val hitsMap = LinkedHashMap<String, Int>()
                    val hitsObj = fObj.optJSONObject("hookHits")
                    if (hitsObj != null) {
                        val hk = hitsObj.keys()
                        while (hk.hasNext()) {
                            val name = hk.next()
                            hitsMap[name] = hitsObj.optInt(name, 0)
                        }
                    } else {
                        // Backwards compat with older hookNames array
                        fObj.optJSONArray("hookNames").toStringList().forEach { name ->
                            hitsMap[name] = 0
                        }
                    }
                    val totalHits = fObj.optLong("totalHits", hitsMap.values.sum().toLong())
                    featuresMap[fid] = FeatureProcessSnapshot(
                        featureId = fid,
                        processName = processName,
                        packageName = packageName,
                        installStarted = fObj.optBoolean("started", false),
                        installFinished = fObj.optBoolean("finished", false),
                        hooksInstalled = fObj.optInt("hooks", 0),
                        totalHits = totalHits,
                        hookHits = hitsMap,
                        warnings = fObj.optJSONArray("warnings").toStringList(),
                        errors = fObj.optJSONArray("errors").toStringList(),
                        infos = fObj.optJSONArray("infos").toStringList(),
                    )
                }
            }

            val inspectionsMap = LinkedHashMap<String, List<ClassInspectionDump>>()
            val inspObj = root.optJSONObject("inspections")
            if (inspObj != null) {
                val ik = inspObj.keys()
                while (ik.hasNext()) {
                    val fid = ik.next()
                    val arr = inspObj.optJSONArray(fid) ?: continue
                    val dumps = ArrayList<ClassInspectionDump>(arr.length())
                    for (i in 0 until arr.length()) {
                        val cObj = arr.optJSONObject(i) ?: continue
                        val outerFound = if (cObj.has("outerFound")) cObj.optBoolean("outerFound") else null
                        dumps += ClassInspectionDump(
                            className = cObj.optString("className", ""),
                            found = cObj.optBoolean("found", false),
                            outerFound = outerFound,
                            superClass = cObj.optString("superClass", ""),
                            totalMethods = cObj.optInt("totalMethods", 0),
                            methods = cObj.optJSONArray("methods").toStringList(),
                            totalFields = cObj.optInt("totalFields", 0),
                            fields = cObj.optJSONArray("fields").toStringList(),
                        )
                    }
                    if (dumps.isNotEmpty()) {
                        inspectionsMap[fid] = dumps
                    }
                }
            }

            ProcessDiagSnapshot(
                processName = processName,
                packageName = packageName,
                isSystemServer = isSystemServer,
                pid = pid,
                uptimeSec = uptimeSec,
                hotReloadCount = hotReloadCount,
                frameworkName = frameworkName,
                apiVersion = apiVersion,
                remotePrefsKeyCount = remotePrefsKeyCount,
                moduleWarnings = moduleWarnings,
                moduleErrors = moduleErrors,
                features = featuresMap,
                inspections = inspectionsMap,
                fromCacheAtMs = fromCacheAtMs,
            )
        }.getOrNull()
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null || length() == 0) return emptyList()
        val out = ArrayList<String>(length())
        for (i in 0 until length()) {
            val s = optString(i, "")
            if (s.isNotEmpty()) out.add(s)
        }
        return out
    }
}

object DiagCheckinStore {
    private const val PREFS_NAME = "originhooks_diag_checkin"
    private const val MAX_ENTRIES = 32

    private fun currentBootToken(context: Context): String {
        val bootCount = runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
        }.getOrDefault(0)
        val bootId = runCatching {
            File("/proc/sys/kernel/random/boot_id").takeIf { it.canRead() }?.readText()?.trim().orEmpty()
        }.getOrDefault("")
        return if (bootId.isNotEmpty()) "bc${bootCount}_$bootId" else "bc$bootCount"
    }

    private fun currentAppLastUpdateTime(context: Context): Long = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
    }.getOrDefault(0L)

    fun acceptCheckin(
        context: Context,
        callingUid: Int,
        declaredPkg: String?,
        rawJson: String,
    ): Boolean {
        val snap = DiagnosticsProbeSession.parseSnapshot(rawJson) ?: return false
        val pkg = snap.packageName.ifBlank { declaredPkg.orEmpty() }
        if (pkg.isBlank() || pkg == "android") return false

        // Verify caller identity via Binder UID so untrusted apps cannot spoof another package
        val pm = context.packageManager
        val verified = if (callingUid == Process.SYSTEM_UID) {
            runCatching { pm.getPackageInfo(pkg, 0); true }.getOrDefault(false)
        } else {
            val callerPkgs = runCatching { pm.getPackagesForUid(callingUid)?.toSet().orEmpty() }.getOrDefault(emptySet())
            pkg in callerPkgs
        }
        if (!verified) return false

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val bootToken = currentBootToken(context)
        val key = "${snap.packageName}|${snap.processName}"
        val wrapped = JSONObject().apply {
            put("bootToken", bootToken)
            put("appVersionCode", BuildConfig.VERSION_CODE)
            put("appLastUpdateTime", currentAppLastUpdateTime(context))
            put("checkedInAtMs", System.currentTimeMillis())
            put("payload", rawJson)
        }
        runCatching {
            val editor = prefs.edit()
            if (prefs.all.size >= MAX_ENTRIES && !prefs.contains(key)) {
                prefs.all.keys.firstOrNull()?.let { editor.remove(it) }
            }
            editor.putString(key, wrapped.toString()).apply()
        }
        return true
    }

    fun loadValidCheckins(context: Context): List<ProcessDiagSnapshot> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val bootToken = currentBootToken(context)
        val curVersion = BuildConfig.VERSION_CODE
        val curLastUpdateTime = currentAppLastUpdateTime(context)
        val result = mutableListOf<ProcessDiagSnapshot>()
        val staleKeys = mutableListOf<String>()

        for ((key, value) in prefs.all) {
            val str = value as? String ?: continue
            val parsed = runCatching {
                val obj = JSONObject(str)
                val cachedUpdateTime = obj.optLong("appLastUpdateTime", -1L)
                if (
                    obj.optString("bootToken") != bootToken ||
                    obj.optInt("appVersionCode", -1) != curVersion ||
                    (curLastUpdateTime > 0L && cachedUpdateTime != curLastUpdateTime)
                ) {
                    staleKeys += key
                    null
                } else {
                    val ts = obj.optLong("checkedInAtMs", 0L).takeIf { it > 0L }
                    val payload = obj.optString("payload", "")
                    DiagnosticsProbeSession.parseSnapshot(payload, fromCacheAtMs = ts)
                }
            }.getOrNull()
            if (parsed != null) {
                result += parsed
            }
        }
        if (staleKeys.isNotEmpty()) {
            runCatching {
                val editor = prefs.edit()
                staleKeys.forEach { editor.remove(it) }
                editor.apply()
            }
        }
        return result
    }
}
