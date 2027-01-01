package com.originhooks.app.data

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import com.originhooks.app.BuildConfig
import com.originhooks.app.touchdot.TouchDotStorage
import io.github.libxposed.service.XposedService
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class BackupPreview(
    val uri: Uri,
    val appVersionName: String,
    val exportedAtMs: Long,
    val hookCount: Int,
    val uiCount: Int,
    val rawJson: String,
)

sealed interface BackupResult {
    data class Success(val totalItems: Int) : BackupResult
    data class Failed(val reason: String) : BackupResult
}

sealed interface RestoreResult {
    data class Success(
        val hookCount: Int,
        val uiCount: Int,
        val syncedToLsposed: Boolean,
    ) : RestoreResult

    data class Failed(val reason: String) : RestoreResult
}

object BackupRestoreManager {
    private const val APP_TAG = "OriginHooks"
    private const val FORMAT_VERSION = 1
    private const val KEY_PENDING_REMOTE_SYNC = "pending_remote_sync"

    private val EPHEMERAL_HOOK_KEYS = setOf(
        HookPreferences.KEY_FORCE_STOP_REQUEST,
        HookPreferences.KEY_DIAG_PROBE_REQUEST,
        HookPreferences.KEY_CTS_TRIGGER_REQUEST,
        HookPreferences.KEY_FCM_RECONNECT_REQUEST,
        HookPreferences.KEY_PRIVACY_ACTION_REQUEST,
        HookPreferences.KEY_FLASH_NOTIF_TEST_REQUEST,
        HookPreferences.KEY_SF_APPLY_REQUEST,
    )

    private val UI_KEYS_TO_BACKUP = setOf(
        "theme_mode",
        "use_monet",
        "language",
        "ui_scale_percent",
        "auto_check_update",
        "theme_ui_style",
        "theme_key_color",
        "theme_text_color",
        "theme_pure_black",
        "theme_palette_style",
        "theme_color_spec",
        "theme_extract_bg_color",
        "theme_dynamic_bg_muted",
        "theme_dynamic_bg_speed",
        "theme_video_engine",
        "theme_bg_blur",
        "theme_bg_scrim",
        "theme_card_alpha",
        "theme_hero_scrim",
        "theme_custom_home_title",
        "theme_hide_home_subtitle",
        "theme_hide_home_decor",
        "theme_hero_mascot_size_pct",
        "theme_hero_mascot_fling_pct",
        "theme_floating_bottom_bar",
        "theme_show_new_fix_badges",
        "theme_features_grid_layout",
    )

    fun defaultBackupFileName(): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        return "OriginHooks_backup_$stamp.json"
    }

    fun exportToUri(
        context: Context,
        service: XposedService?,
        uri: Uri,
    ): BackupResult {
        return runCatching {
            val mergedHooks = LinkedHashMap<String, Any?>()
            HookPreferences.getLocalMirrorPrefs(context).all.forEach { (k, v) ->
                if (k !in EPHEMERAL_HOOK_KEYS) mergedHooks[k] = v
            }
            HookPreferences.getRemotePrefs(service)?.all?.forEach { (k, v) ->
                if (k !in EPHEMERAL_HOOK_KEYS) mergedHooks[k] = v
            }

            val uiMap = LinkedHashMap<String, Any?>()
            HookPreferences.getUiPrefs(context).all.forEach { (k, v) ->
                if (k in UI_KEYS_TO_BACKUP) uiMap[k] = v
            }

            val root = JSONObject().apply {
                put("app", APP_TAG)
                put("formatVersion", FORMAT_VERSION)
                put("exportedAtMs", System.currentTimeMillis())
                put("appVersionName", BuildConfig.VERSION_NAME)
                put("appVersionCode", BuildConfig.VERSION_CODE)
                put("hooks", encodePrefsMap(mergedHooks))
                put("ui", encodePrefsMap(uiMap))
            }

            val payload = root.toString(2)
            val stream = context.contentResolver.openOutputStream(uri, "wt")
                ?: return BackupResult.Failed("Cannot open output stream")
            stream.use { os ->
                os.write(payload.toByteArray(Charsets.UTF_8))
                os.flush()
            }
            BackupResult.Success(mergedHooks.size + uiMap.size)
        }.getOrElse { err ->
            BackupResult.Failed(err.message ?: err.javaClass.simpleName)
        }
    }

    fun inspectBackupUri(context: Context, uri: Uri): Result<BackupPreview> {
        return runCatching {
            val stream = context.contentResolver.openInputStream(uri)
                ?: error("Cannot open file")
            val raw = stream.use { it.bufferedReader(Charsets.UTF_8).readText() }
            val root = JSONObject(raw)
            val app = root.optString("app", "")
            require(app == APP_TAG) { "Invalid backup file" }
            val hooksObj = root.optJSONObject("hooks")
            val uiObj = root.optJSONObject("ui")
            require(hooksObj != null || uiObj != null) { "Backup contains no settings" }

            var hookCount = 0
            if (hooksObj != null) {
                val it = hooksObj.keys()
                while (it.hasNext()) {
                    val k = it.next()
                    if (k !in EPHEMERAL_HOOK_KEYS) hookCount++
                }
            }
            var uiCount = 0
            if (uiObj != null) {
                val it = uiObj.keys()
                while (it.hasNext()) {
                    val k = it.next()
                    if (k in UI_KEYS_TO_BACKUP) uiCount++
                }
            }

            BackupPreview(
                uri = uri,
                appVersionName = root.optString("appVersionName", "?"),
                exportedAtMs = root.optLong("exportedAtMs", 0L),
                hookCount = hookCount,
                uiCount = uiCount,
                rawJson = raw,
            )
        }
    }

    fun restoreFromPreview(
        context: Context,
        service: XposedService?,
        preview: BackupPreview,
    ): RestoreResult {
        return runCatching {
            val root = JSONObject(preview.rawJson)
            require(root.optString("app", "") == APP_TAG) { "Invalid backup file" }

            val hooksObj = root.optJSONObject("hooks")
            val uiObj = root.optJSONObject("ui")

            val localMirror = HookPreferences.getLocalMirrorPrefs(context)
            val remotePrefs = HookPreferences.getRemotePrefs(service)

            var restoredHooks = 0
            var syncedToLsposed = false
            if (hooksObj != null) {
                val localEditor = localMirror.edit().clear()
                val remoteEditor = remotePrefs?.edit()?.clear()
                val keys = hooksObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (key in EPHEMERAL_HOOK_KEYS) continue
                    val entry = hooksObj.optJSONObject(key) ?: continue
                    if (applyTypedEntry(localEditor, key, entry)) {
                        if (remoteEditor != null) {
                            applyTypedEntry(remoteEditor, key, entry)
                        }
                        restoredHooks++
                    }
                }
                localEditor.commit()
                syncedToLsposed = remoteEditor?.commit() == true
                HookPreferences.getUiPrefs(context).edit()
                    .putBoolean(KEY_PENDING_REMOTE_SYNC, !syncedToLsposed && restoredHooks > 0)
                    .apply()
                runCatching { TouchDotStorage.sendReloadBroadcast(context) }
            }

            var restoredUi = 0
            if (uiObj != null) {
                val uiEditor = HookPreferences.getUiPrefs(context).edit()
                val keys = uiObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (key !in UI_KEYS_TO_BACKUP) continue
                    val entry = uiObj.optJSONObject(key) ?: continue
                    if (key == "ui_scale_percent") {
                        val rawVal = entry.optInt("v", 100).coerceIn(75, 125)
                        uiEditor.putInt(key, rawVal)
                        restoredUi++
                    } else if (applyTypedEntry(uiEditor, key, entry)) {
                        restoredUi++
                    }
                }
                uiEditor.apply()
            }

            RestoreResult.Success(
                hookCount = restoredHooks,
                uiCount = restoredUi,
                syncedToLsposed = syncedToLsposed,
            )
        }.getOrElse { err ->
            RestoreResult.Failed(err.message ?: err.javaClass.simpleName)
        }
    }

    /**
     * Automatically pushes locally restored settings into LSPosed RemotePreferences as soon as
     * XposedService binds (for example, when a user restores a JSON backup before enabling the
     * module in LSPosed or after switching applicationId to io.github.doctor1911.originhooks).
     */
    fun syncLocalMirrorToRemoteIfNeeded(context: Context, service: XposedService?): Boolean {
        val remotePrefs = HookPreferences.getRemotePrefs(service) ?: return false
        val localAll = HookPreferences.getLocalMirrorPrefs(context).all
        if (localAll.isEmpty()) return false

        val uiPrefs = HookPreferences.getUiPrefs(context)
        val pendingFlag = uiPrefs.getBoolean(KEY_PENDING_REMOTE_SYNC, false)
        val remoteAll = runCatching { remotePrefs.all }.getOrDefault(emptyMap())

        val missingKeys = localAll.keys.filter { key ->
            key !in EPHEMERAL_HOOK_KEYS && !remoteAll.containsKey(key)
        }
        if (!pendingFlag && missingKeys.isEmpty()) return false

        return runCatching {
            val editor = remotePrefs.edit()
            if (pendingFlag) {
                editor.clear()
            }
            var written = 0
            for ((key, value) in localAll) {
                if (key in EPHEMERAL_HOOK_KEYS || value == null) continue
                if (!pendingFlag && remoteAll.containsKey(key)) continue
                when (value) {
                    is Boolean -> {
                        editor.putBoolean(key, value)
                        written++
                    }
                    is Int -> {
                        editor.putInt(key, value)
                        written++
                    }
                    is Long -> {
                        editor.putLong(key, value)
                        written++
                    }
                    is Float -> {
                        editor.putFloat(key, value)
                        written++
                    }
                    is String -> {
                        editor.putString(key, value)
                        written++
                    }
                    is Set<*> -> {
                        val copy = LinkedHashSet<String>()
                        value.filterIsInstance<String>().forEach { copy.add(it) }
                        editor.putStringSet(key, copy)
                        written++
                    }
                }
            }
            val ok = if (written > 0 || pendingFlag) editor.commit() else true
            if (ok && pendingFlag) {
                uiPrefs.edit().putBoolean(KEY_PENDING_REMOTE_SYNC, false).apply()
            }
            if (ok && written > 0) {
                runCatching { TouchDotStorage.sendReloadBroadcast(context) }
            }
            ok && written > 0
        }.getOrDefault(false)
    }

    private fun encodePrefsMap(map: Map<String, Any?>): JSONObject {
        val obj = JSONObject()
        for ((key, value) in map) {
            if (value == null) continue
            val item = JSONObject()
            when (value) {
                is Boolean -> {
                    item.put("t", "b")
                    item.put("v", value)
                }
                is Int -> {
                    item.put("t", "i")
                    item.put("v", value)
                }
                is Long -> {
                    item.put("t", "l")
                    item.put("v", value)
                }
                is Float -> {
                    item.put("t", "f")
                    item.put("v", value.toDouble())
                }
                is String -> {
                    item.put("t", "s")
                    item.put("v", value)
                }
                is Set<*> -> {
                    val arr = JSONArray()
                    value.filterIsInstance<String>().forEach { arr.put(it) }
                    item.put("t", "ss")
                    item.put("v", arr)
                }
                else -> continue
            }
            obj.put(key, item)
        }
        return obj
    }

    private fun applyTypedEntry(
        editor: SharedPreferences.Editor,
        key: String,
        entry: JSONObject,
    ): Boolean {
        return when (entry.optString("t", "")) {
            "b" -> {
                editor.putBoolean(key, entry.optBoolean("v", false))
                true
            }
            "i" -> {
                editor.putInt(key, entry.optInt("v", 0))
                true
            }
            "l" -> {
                editor.putLong(key, entry.optLong("v", 0L))
                true
            }
            "f" -> {
                editor.putFloat(key, entry.optDouble("v", 0.0).toFloat())
                true
            }
            "s" -> {
                editor.putString(key, entry.optString("v", ""))
                true
            }
            "ss" -> {
                val arr = entry.optJSONArray("v") ?: JSONArray()
                val set = LinkedHashSet<String>()
                for (i in 0 until arr.length()) {
                    set.add(arr.optString(i, ""))
                }
                editor.putStringSet(key, set)
                true
            }
            else -> false
        }
    }
}
