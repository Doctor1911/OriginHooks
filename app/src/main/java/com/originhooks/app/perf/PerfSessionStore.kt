package com.originhooks.app.perf

import android.content.Context
import android.os.Process
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * Atomic file-backed persistence for Scene-style performance recording sessions
 * under `filesDir/perf_sessions/<id>.json`.
 */
object PerfSessionStore {

    private const val DIR_NAME = "perf_sessions"
    private const val MAX_STORED_SESSIONS = 50
    private val SAFE_ID_REGEX = Regex("^[A-Za-z0-9_-]{4,64}$")

    private val lock = Any()
    private val _version = MutableStateFlow(0L)
    val version: StateFlow<Long> = _version.asStateFlow()

    private fun sessionsDir(context: Context): File =
        File(context.filesDir, DIR_NAME).apply { if (!exists()) mkdirs() }

    private fun sanitizeId(raw: String): String {
        val cleaned = raw.replace(Regex("[^A-Za-z0-9_-]"), "_")
        return if (SAFE_ID_REGEX.matches(cleaned)) cleaned else "perf_${System.currentTimeMillis()}"
    }

    /**
     * Accepts a Binder-UID-verified session JSON pushed from GameCube or a hooked process
     * via [com.originhooks.app.diagnostics.DiagnosticsProvider].
     */
    fun acceptIncomingSession(
        context: Context,
        callingUid: Int,
        declaredPkg: String?,
        rawJson: String,
    ): Boolean {
        val verified = verifyCaller(context, callingUid, declaredPkg.orEmpty().trim())
        if (!verified) return false
        val session = PerfSessionCodec.fromJson(rawJson) ?: return false
        if (session.samples.isEmpty()) return false
        return saveSession(context, session)
    }

    fun saveSession(context: Context, session: PerfSession): Boolean {
        val safeId = sanitizeId(session.id)
        val normalized = if (safeId == session.id) session else session.copy(id = safeId)
        val json = runCatching { PerfSessionCodec.toJson(normalized) }.getOrNull() ?: return false

        val ok = synchronized(lock) {
            runCatching {
                val dir = sessionsDir(context)
                val target = File(dir, "$safeId.json")
                val tmp = File(dir, "$safeId.json.tmp")
                tmp.writeText(json, Charsets.UTF_8)
                if (!tmp.renameTo(target)) {
                    target.writeText(json, Charsets.UTF_8)
                    tmp.delete()
                }
                pruneOldLocked(dir)
                true
            }.getOrDefault(false)
        }
        if (ok) {
            _version.value = _version.value + 1L
        }
        return ok
    }

    fun listSessions(context: Context): List<PerfSession> {
        return synchronized(lock) {
            val dir = sessionsDir(context)
            val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".json") } ?: return emptyList()
            files.mapNotNull { f ->
                runCatching { PerfSessionCodec.fromJson(f.readText(Charsets.UTF_8)) }.getOrNull()
            }.sortedByDescending { it.startedAtMs }
        }
    }

    fun loadSession(context: Context, id: String): PerfSession? {
        val safeId = sanitizeId(id)
        return synchronized(lock) {
            val file = File(sessionsDir(context), "$safeId.json")
            if (!file.isFile) return null
            runCatching { PerfSessionCodec.fromJson(file.readText(Charsets.UTF_8)) }.getOrNull()
        }
    }

    fun updateNote(context: Context, id: String, note: String): PerfSession? {
        val current = loadSession(context, id) ?: return null
        val updated = current.copy(note = note.trim().take(240))
        return if (saveSession(context, updated)) updated else null
    }

    fun deleteSession(context: Context, id: String): Boolean {
        val safeId = sanitizeId(id)
        val removed = synchronized(lock) {
            val file = File(sessionsDir(context), "$safeId.json")
            file.exists() && file.delete()
        }
        if (removed) {
            _version.value = _version.value + 1L
        }
        return removed
    }

    private fun pruneOldLocked(dir: File) {
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".json") } ?: return
        if (files.size <= MAX_STORED_SESSIONS) return
        val sorted = files.sortedByDescending { it.lastModified() }
        for (i in MAX_STORED_SESSIONS until sorted.size) {
            runCatching { sorted[i].delete() }
        }
    }

    private fun verifyCaller(context: Context, callingUid: Int, declaredPkg: String): Boolean {
        if (callingUid == Process.myUid() || callingUid == Process.SYSTEM_UID) {
            return true
        }
        if (declaredPkg.isBlank()) return false
        val pm = context.packageManager
        val callerPkgs = runCatching {
            pm.getPackagesForUid(callingUid)?.toSet().orEmpty()
        }.getOrDefault(emptySet())
        return declaredPkg in callerPkgs
    }
}
