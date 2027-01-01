package com.originhooks.app.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.originhooks.app.BuildConfig
import com.originhooks.app.model.FeatureCategory
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.ui.AppStrings
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

enum class DevTestStatus(val code: String) {
    UNTESTED("UNTESTED"),
    OK("OK"),
    FAIL("FAIL"),
    ;

    companion object {
        fun fromCode(code: String?): DevTestStatus = when (code?.uppercase(Locale.US)) {
            "OK" -> OK
            "FAIL" -> FAIL
            else -> UNTESTED
        }
    }
}

enum class DevTestFilter {
    ALL,
    UNTESTED,
    OK,
    FAIL,
}

data class DevTestRecord(
    val status: DevTestStatus = DevTestStatus.UNTESTED,
    val note: String = "",
    val updatedAtMs: Long = 0L,
)

/**
 * Persists per-feature QA triage results for items under [FeatureCategory.DEV_TEST].
 *
 * Storage layers:
 * 1. App SharedPreferences (`originhooks_dev_test_qa`) for instant reactive UI reload.
 * 2. Auto-exported JSON via MediaStore (`Download/OriginHooks/dev_test_status.json`) so external
 *    tools / AI coding assistants can scan exact OK/FAIL/UNTESTED results without requiring root.
 * 3. Best-effort mirrors in `/sdcard/Originhooks/dev_test_status.json` (if writable) and
 *    app-external `getExternalFilesDir(null)/dev_test_status.json`.
 */
object DevTestStore {
    private const val PREFS_NAME = "originhooks_dev_test_qa"
    private const val KEY_RECORDS_JSON = "records_json"
    const val EXPORT_FILE_NAME = "dev_test_status.json"
    const val PUBLIC_RELATIVE_DISPLAY = "Download/OriginHooks/$EXPORT_FILE_NAME"

    private val ioExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "OriginHooks-DevTestExport").apply { isDaemon = true }
    }

    fun loadAll(context: Context): Map<String, DevTestRecord> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_RECORDS_JSON, null)
        if (!raw.isNullOrBlank()) {
            return parseRecordsJson(raw)
        }
        // Fallback recovery from external files dir if prefs were cleared
        val fallbackFile = runCatching {
            File(context.getExternalFilesDir(null), EXPORT_FILE_NAME)
        }.getOrNull()
        if (fallbackFile != null && fallbackFile.isFile) {
            val recovered = runCatching { parseExportedItemsJson(fallbackFile.readText()) }.getOrNull()
            if (!recovered.isNullOrEmpty()) {
                savePrefsOnly(context, recovered)
                return recovered
            }
        }
        return emptyMap()
    }

    fun updateStatus(
        context: Context,
        current: Map<String, DevTestRecord>,
        featureId: String,
        newStatus: DevTestStatus,
        strings: AppStrings,
    ): Map<String, DevTestRecord> {
        val prev = current[featureId] ?: DevTestRecord()
        val updated = current.toMutableMap()
        if (newStatus == DevTestStatus.UNTESTED && prev.note.isBlank()) {
            updated.remove(featureId)
        } else {
            updated[featureId] = prev.copy(
                status = newStatus,
                updatedAtMs = System.currentTimeMillis(),
            )
        }
        persistAndExportAsync(context, updated, strings)
        return updated
    }

    fun updateNote(
        context: Context,
        current: Map<String, DevTestRecord>,
        featureId: String,
        note: String,
        strings: AppStrings,
    ): Map<String, DevTestRecord> {
        val trimmed = note.trim()
        val prev = current[featureId] ?: DevTestRecord()
        val updated = current.toMutableMap()
        if (prev.status == DevTestStatus.UNTESTED && trimmed.isEmpty()) {
            updated.remove(featureId)
        } else {
            updated[featureId] = prev.copy(
                note = trimmed,
                updatedAtMs = System.currentTimeMillis(),
            )
        }
        persistAndExportAsync(context, updated, strings)
        return updated
    }

    fun persistAndExportAsync(
        context: Context,
        records: Map<String, DevTestRecord>,
        strings: AppStrings,
    ) {
        savePrefsOnly(context, records)
        val appCtx = context.applicationContext ?: context
        val snapshot = HashMap(records)
        val jsonText = buildExportJson(snapshot, strings)
        ioExecutor.execute {
            runCatching { writeToAppExternal(appCtx, jsonText) }
            runCatching { writeToMediaStoreDownloads(appCtx, jsonText) }
            runCatching { writeToOriginhooksDirectIfWritable(jsonText) }
        }
    }

    fun buildPlainTextSummary(
        records: Map<String, DevTestRecord>,
        strings: AppStrings,
    ): String {
        val devFeatures = FeatureRegistry.features.filter { it.category == FeatureCategory.DEV_TEST }
        val okList = mutableListOf<String>()
        val failList = mutableListOf<String>()
        val untestedList = mutableListOf<String>()

        for (f in devFeatures) {
            val rec = records[f.id] ?: DevTestRecord()
            val title = f.titleProvider(strings)
            val notePart = if (rec.note.isNotBlank()) " — ${rec.note}" else ""
            when (rec.status) {
                DevTestStatus.OK -> okList += "✓ ${f.id} ($title)$notePart"
                DevTestStatus.FAIL -> failList += "✕ ${f.id} ($title)$notePart"
                DevTestStatus.UNTESTED -> untestedList += "○ ${f.id} ($title)$notePart"
            }
        }

        return buildString {
            appendLine("=== OriginHooks Dev Test Report ===")
            appendLine("Device: ${Build.MODEL} • SDK ${Build.VERSION.SDK_INT} • v${BuildConfig.VERSION_NAME} (b${BuildConfig.VERSION_CODE})")
            appendLine("Summary: ${okList.size} OK / ${failList.size} FAIL / ${untestedList.size} UNTESTED (Total ${devFeatures.size})")
            appendLine("File: /sdcard/$PUBLIC_RELATIVE_DISPLAY")
            if (failList.isNotEmpty()) {
                appendLine()
                appendLine("[FAIL / LỖI (${failList.size})]")
                failList.forEach { appendLine(it) }
            }
            if (okList.isNotEmpty()) {
                appendLine()
                appendLine("[OK / HOÀN THIỆN (${okList.size})]")
                okList.forEach { appendLine(it) }
            }
            if (untestedList.isNotEmpty()) {
                appendLine()
                appendLine("[UNTESTED / CHƯA TEST (${untestedList.size})]")
                untestedList.forEach { appendLine(it) }
            }
        }.trimEnd()
    }

    private fun savePrefsOnly(context: Context, records: Map<String, DevTestRecord>) {
        val root = JSONObject()
        for ((id, rec) in records) {
            root.put(
                id,
                JSONObject().apply {
                    put("status", rec.status.code)
                    put("note", rec.note)
                    put("updatedAtMs", rec.updatedAtMs)
                },
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RECORDS_JSON, root.toString())
            .apply()
    }

    private fun parseRecordsJson(raw: String): Map<String, DevTestRecord> {
        val out = LinkedHashMap<String, DevTestRecord>()
        runCatching {
            val root = JSONObject(raw)
            val keys = root.keys()
            while (keys.hasNext()) {
                val id = keys.next()
                val obj = root.optJSONObject(id) ?: continue
                out[id] = DevTestRecord(
                    status = DevTestStatus.fromCode(obj.optString("status")),
                    note = obj.optString("note", ""),
                    updatedAtMs = obj.optLong("updatedAtMs", 0L),
                )
            }
        }
        return out
    }

    private fun parseExportedItemsJson(raw: String): Map<String, DevTestRecord> {
        val root = JSONObject(raw)
        val items = root.optJSONObject("items") ?: return emptyMap()
        val out = LinkedHashMap<String, DevTestRecord>()
        val keys = items.keys()
        while (keys.hasNext()) {
            val id = keys.next()
            val obj = items.optJSONObject(id) ?: continue
            val status = DevTestStatus.fromCode(obj.optString("status"))
            val note = obj.optString("note", "")
            val ts = obj.optLong("updatedAtMs", 0L)
            if (status != DevTestStatus.UNTESTED || note.isNotBlank()) {
                out[id] = DevTestRecord(status = status, note = note, updatedAtMs = ts)
            }
        }
        return out
    }

    private fun buildExportJson(
        records: Map<String, DevTestRecord>,
        strings: AppStrings,
    ): String {
        val devFeatures = FeatureRegistry.features.filter { it.category == FeatureCategory.DEV_TEST }
        val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US)

        val okArr = JSONArray()
        val failArr = JSONArray()
        val untestedArr = JSONArray()
        val itemsObj = JSONObject()

        for (f in devFeatures) {
            val rec = records[f.id] ?: DevTestRecord()
            val title = f.titleProvider(strings)
            val tsIso = if (rec.updatedAtMs > 0L) isoFmt.format(Date(rec.updatedAtMs)) else ""

            when (rec.status) {
                DevTestStatus.OK -> {
                    okArr.put(
                        JSONObject().apply {
                            put("id", f.id)
                            put("title", title)
                            if (rec.note.isNotBlank()) put("note", rec.note)
                        },
                    )
                }
                DevTestStatus.FAIL -> {
                    failArr.put(
                        JSONObject().apply {
                            put("id", f.id)
                            put("title", title)
                            put("note", rec.note)
                        },
                    )
                }
                DevTestStatus.UNTESTED -> {
                    untestedArr.put(f.id)
                }
            }

            itemsObj.put(
                f.id,
                JSONObject().apply {
                    put("status", rec.status.code)
                    put("title", title)
                    put("note", rec.note)
                    put("updatedAtMs", rec.updatedAtMs)
                    if (tsIso.isNotEmpty()) put("updatedAt", tsIso)
                },
            )
        }

        val root = JSONObject().apply {
            put("schemaVersion", 1)
            put("appVersionName", BuildConfig.VERSION_NAME)
            put("appVersionCode", BuildConfig.VERSION_CODE)
            put("androidSdk", Build.VERSION.SDK_INT)
            put("deviceModel", Build.MODEL ?: "")
            put("updatedAt", isoFmt.format(Date()))
            put(
                "summary",
                JSONObject().apply {
                    put("total", devFeatures.size)
                    put("ok", okArr.length())
                    put("fail", failArr.length())
                    put("untested", untestedArr.length())
                },
            )
            put("failFeatures", failArr)
            put("okFeatures", okArr)
            put("untestedFeatures", untestedArr)
            put("items", itemsObj)
        }
        return root.toString(2)
    }

    private fun writeToAppExternal(context: Context, jsonText: String) {
        val dir = context.getExternalFilesDir(null) ?: return
        if (!dir.exists()) dir.mkdirs()
        File(dir, EXPORT_FILE_NAME).writeText(jsonText, Charsets.UTF_8)
    }

    private fun writeToOriginhooksDirectIfWritable(jsonText: String) {
        val dir = File(Environment.getExternalStorageDirectory(), "Originhooks")
        if (dir.isDirectory && dir.canWrite()) {
            File(dir, EXPORT_FILE_NAME).writeText(jsonText, Charsets.UTF_8)
        }
    }

    private fun writeToMediaStoreDownloads(context: Context, jsonText: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val resolver = context.contentResolver
        val relPath = "${Environment.DIRECTORY_DOWNLOADS}/OriginHooks/"
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val bytes = jsonText.toByteArray(Charsets.UTF_8)

        // Try updating existing row owned by this app to avoid duplicate "(1)" files
        var existingUri = queryExistingMediaStoreUri(resolver, collection, relPath)
        if (existingUri != null) {
            val wrote = runCatching {
                resolver.openOutputStream(existingUri, "wt")?.use { out ->
                    out.write(bytes)
                    out.flush()
                }
                true
            }.getOrDefault(false)
            if (wrote) return
            runCatching { resolver.delete(existingUri, null, null) }
            existingUri = null
        }

        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, EXPORT_FILE_NAME)
            put(MediaStore.Downloads.MIME_TYPE, "application/json")
            put(MediaStore.Downloads.RELATIVE_PATH, relPath)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val inserted = resolver.insert(collection, values) ?: return
        val ok = runCatching {
            resolver.openOutputStream(inserted, "wt")?.use { out ->
                out.write(bytes)
                out.flush()
            }
            true
        }.getOrDefault(false)
        if (ok) {
            val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            runCatching { resolver.update(inserted, done, null, null) }
        } else {
            runCatching { resolver.delete(inserted, null, null) }
        }
    }

    private fun queryExistingMediaStoreUri(
        resolver: android.content.ContentResolver,
        collection: android.net.Uri,
        relPath: String,
    ): android.net.Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val projection = arrayOf(MediaStore.Downloads._ID)
        val selection = "${MediaStore.Downloads.DISPLAY_NAME} = ? AND ${MediaStore.Downloads.RELATIVE_PATH} = ?"
        val args = arrayOf(EXPORT_FILE_NAME, relPath)
        return runCatching {
            resolver.query(collection, projection, selection, args, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val id = cursor.getLong(0)
                    ContentUris.withAppendedId(collection, id)
                } else {
                    null
                }
            }
        }.getOrNull()
    }
}
