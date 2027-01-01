package com.originhooks.app.xposed.diag

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * In-process lightweight diagnostic recorder for OriginHooks Xposed hooks.
 * Captures install counts, warnings, install-time errors, and runtime hook exceptions
 * per feature across every hooked process, and replies asynchronously to nonce-verified
 * diagnostic probes initiated from the OriginHooks Settings UI.
 */
object HookDiagnosticTracker {

    const val PROVIDER_AUTHORITY = "io.github.doctor1911.originhooks.diagnostics"
    const val METHOD_REPORT = "report"
    const val METHOD_CHECKIN = "checkin"
    const val METHOD_IMPACT = "impact"
    const val METHOD_PERF_SESSION = "perf_session"
    const val EXTRA_PAYLOAD = "payload"

    private const val MAX_HOOK_NAMES = 48
    private const val MAX_WARNINGS = 8
    private const val MAX_ERRORS = 10
    private const val MAX_INFOS = 3
    private const val MAX_PROCESS_EVENTS = 20
    private const val MAX_INSPECT_METHODS = 45
    private const val MAX_INSPECT_FIELDS = 25
    private const val MAX_INSPECT_CLASSES_PER_PROCESS = 24

    class FeatureRecord(val featureId: String) {
        @Volatile
        var installStarted: Boolean = false
        @Volatile
        var installFinished: Boolean = false
        val hooksInstalled = AtomicInteger(0)
        val hookHits = ConcurrentHashMap<String, AtomicInteger>()
        val warnings = CopyOnWriteArrayList<String>()
        val errors = CopyOnWriteArrayList<String>()
        val lastInfos = CopyOnWriteArrayList<String>()
        private val runtimeErrorKeys = ConcurrentHashMap.newKeySet<String>()

        fun registerHook(name: String): AtomicInteger? {
            hooksInstalled.incrementAndGet()
            val existing = hookHits[name]
            if (existing != null) return existing
            if (hookHits.size >= MAX_HOOK_NAMES) return null
            return hookHits.computeIfAbsent(name) { AtomicInteger(0) }
        }

        fun addWarning(msg: String) {
            val trimmed = msg.trim().take(240)
            if (trimmed.isEmpty()) return
            if (warnings.contains(trimmed)) return
            if (warnings.size >= MAX_WARNINGS) {
                runCatching { warnings.removeAt(0) }
            }
            warnings.add(trimmed)
        }

        fun addError(msg: String) {
            val trimmed = msg.trim().take(320)
            if (trimmed.isEmpty()) return
            if (errors.contains(trimmed)) return
            if (errors.size >= MAX_ERRORS) {
                runCatching { errors.removeAt(0) }
            }
            errors.add(trimmed)
        }

        fun addRuntimeError(key: String, msg: String) {
            if (runtimeErrorKeys.size >= MAX_ERRORS) return
            if (runtimeErrorKeys.add(key)) {
                addError(msg)
            }
        }

        fun addInfo(msg: String) {
            val trimmed = msg.trim().take(200)
            if (trimmed.isEmpty()) return
            if (lastInfos.size >= MAX_INFOS) {
                runCatching { lastInfos.removeAt(0) }
            }
            lastInfos.add(trimmed)
        }

        fun toJson(): JSONObject = JSONObject().apply {
            put("id", featureId)
            put("started", installStarted)
            put("finished", installFinished)
            put("hooks", hooksInstalled.get())
            var totalHits = 0L
            val hitsObj = JSONObject()
            for ((name, counter) in hookHits) {
                val c = counter.get()
                totalHits += c
                hitsObj.put(name, c)
            }
            put("totalHits", totalHits)
            put("hookHits", hitsObj)
            put("warnings", JSONArray(warnings.toList()))
            put("errors", JSONArray(errors.toList()))
            put("infos", JSONArray(lastInfos.toList()))
        }
    }

    @Volatile
    var processName: String = ""
        private set
    @Volatile
    var packageName: String = ""
        private set
    @Volatile
    var isSystemServer: Boolean = false
        private set
    @Volatile
    var frameworkName: String = ""
        private set
    @Volatile
    var apiVersion: Int = 0
        private set
    @Volatile
    private var loadedAtElapsedMs: Long = SystemClock.elapsedRealtime()
    private val hotReloadCount = AtomicInteger(0)
    @Volatile
    private var lastHandledProbeToken: String = ""

    private val featureRecords = ConcurrentHashMap<String, FeatureRecord>()
    private val moduleWarnings = CopyOnWriteArrayList<String>()
    private val moduleErrors = CopyOnWriteArrayList<String>()
    private val classLoaders = CopyOnWriteArrayList<ClassLoader>()

    fun registerClassLoader(cl: ClassLoader?) {
        if (cl == null) return
        if (!classLoaders.contains(cl) && classLoaders.size < 16) {
            classLoaders.add(cl)
        }
    }

    fun recordProcessLoaded(
        processName: String,
        isSystemServer: Boolean,
        frameworkName: String,
        apiVersion: Int,
    ) {
        this.processName = processName
        this.isSystemServer = isSystemServer
        if (isSystemServer && this.packageName.isEmpty()) {
            this.packageName = "android"
        }
        this.frameworkName = frameworkName
        this.apiVersion = apiVersion
        this.loadedAtElapsedMs = SystemClock.elapsedRealtime()
    }

    fun recordPackageLoaded(packageName: String) {
        if (packageName.isNotBlank()) {
            this.packageName = packageName
        }
    }

    fun recordHotReloaded(
        processName: String,
        packageName: String?,
        isSystemServer: Boolean,
        frameworkName: String,
        apiVersion: Int,
    ) {
        featureRecords.clear()
        moduleWarnings.clear()
        moduleErrors.clear()
        this.processName = processName
        this.packageName = packageName ?: if (isSystemServer) "android" else ""
        this.isSystemServer = isSystemServer
        this.frameworkName = frameworkName
        this.apiVersion = apiVersion
        hotReloadCount.incrementAndGet()
    }

    private fun record(featureId: String): FeatureRecord =
        featureRecords.computeIfAbsent(featureId) { FeatureRecord(it) }

    fun markInstallStart(featureId: String) {
        record(featureId).installStarted = true
    }

    fun markInstallFinish(featureId: String) {
        record(featureId).installFinished = true
    }

    fun recordHookInstalled(featureId: String, targetName: String): AtomicInteger? {
        return record(featureId).registerHook(targetName)
    }

    fun recordInfo(featureId: String, tag: String?, msg: String) {
        val prefix = if (!tag.isNullOrBlank()) "[$tag] " else ""
        record(featureId).addInfo("$prefix$msg")
    }

    fun recordWarning(featureId: String, tag: String?, msg: String, tr: Throwable? = null) {
        val formatted = formatLogLine(tag, msg, tr)
        record(featureId).addWarning(formatted)
    }

    fun recordError(featureId: String, tag: String?, msg: String, tr: Throwable? = null) {
        val formatted = formatLogLine(tag, msg, tr)
        record(featureId).addError(formatted)
    }

    fun recordRuntimeException(featureId: String, targetName: String, tr: Throwable) {
        val dedupeKey = "$targetName:${tr.javaClass.name}"
        val summary = "Runtime @ $targetName: ${formatThrowable(tr)}"
        record(featureId).addRuntimeError(dedupeKey, summary)
    }

    fun recordModuleWarning(msg: String, tr: Throwable? = null) {
        val line = formatLogLine(null, msg, tr).take(240)
        if (moduleWarnings.contains(line)) return
        if (moduleWarnings.size >= MAX_PROCESS_EVENTS) {
            runCatching { moduleWarnings.removeAt(0) }
        }
        moduleWarnings.add(line)
    }

    fun recordModuleError(msg: String, tr: Throwable? = null) {
        val line = formatLogLine(null, msg, tr).take(320)
        if (moduleErrors.contains(line)) return
        if (moduleErrors.size >= MAX_PROCESS_EVENTS) {
            runCatching { moduleErrors.removeAt(0) }
        }
        moduleErrors.add(line)
    }

    fun toJson(
        remotePrefsKeyCount: Int,
        inspectFeatureIds: Set<String> = emptySet(),
    ): JSONObject {
        val uptimeSec = ((SystemClock.elapsedRealtime() - loadedAtElapsedMs) / 1000L).coerceAtLeast(0L)
        val featuresObj = JSONObject()
        for ((id, rec) in featureRecords) {
            featuresObj.put(id, rec.toJson())
        }
        val inspectionsObj = buildClassInspections(inspectFeatureIds)
        return JSONObject().apply {
            put("processName", processName.ifBlank { packageName })
            put("packageName", packageName.ifBlank { if (isSystemServer) "android" else processName })
            put("isSystemServer", isSystemServer)
            put("pid", Process.myPid())
            put("uptimeSec", uptimeSec)
            put("hotReloadCount", hotReloadCount.get())
            put("frameworkName", frameworkName)
            put("apiVersion", apiVersion)
            put("remotePrefsKeyCount", remotePrefsKeyCount)
            put("moduleWarnings", JSONArray(moduleWarnings.toList()))
            put("moduleErrors", JSONArray(moduleErrors.toList()))
            put("features", featuresObj)
            if (inspectionsObj.length() > 0) {
                put("inspections", inspectionsObj)
            }
        }
    }

    /**
     * Safely inspects target class methods & fields via Reflection (`initialize = false`)
     * for requested features or features inside this process that have errors / 0 hooks.
     */
    private fun buildClassInspections(explicitFeatureIds: Set<String>): JSONObject {
        val result = JSONObject()
        val targetFeatureIds = LinkedHashSet<String>()
        // Include requested features that are relevant to this process
        for (fid in explicitFeatureIds) {
            if (featureRecords.containsKey(fid)) {
                targetFeatureIds.add(fid)
            }
        }
        // Automatically inspect any feature in this process that failed or attached 0 hooks
        for ((fid, rec) in featureRecords) {
            if (rec.errors.isNotEmpty() || (rec.installFinished && rec.hooksInstalled.get() == 0)) {
                targetFeatureIds.add(fid)
            }
        }
        if (targetFeatureIds.isEmpty()) return result

        var inspectedClassCount = 0
        for (fid in targetFeatureIds) {
            val candidates = FeatureClassTargets.classesFor(fid)
            if (candidates.isEmpty()) continue
            val featureDump = JSONArray()
            for (clsName in candidates) {
                if (inspectedClassCount >= MAX_INSPECT_CLASSES_PER_PROCESS) break
                inspectedClassCount++
                featureDump.put(inspectSingleClass(clsName))
            }
            if (featureDump.length() > 0) {
                result.put(fid, featureDump)
            }
        }
        return result
    }

    private fun inspectSingleClass(className: String): JSONObject {
        val obj = JSONObject().apply { put("className", className) }
        val loaded: Class<*>? = findClassNoInit(className)
        if (loaded == null) {
            obj.put("found", false)
            // If inner class, check whether enclosing outer class exists as a hint
            if (className.contains('$')) {
                val outer = className.substringBefore('$')
                obj.put("outerFound", findClassNoInit(outer) != null)
            }
            return obj
        }

        obj.put("found", true)
        obj.put("superClass", loaded.superclass?.name.orEmpty())
        val methodsArr = JSONArray()
        runCatching {
            val methods = loaded.declaredMethods
                .filter { !it.isSynthetic && !it.isBridge }
                .sortedWith(compareBy({ it.name }, { it.parameterCount }))
            obj.put("totalMethods", methods.size)
            for (m in methods.take(MAX_INSPECT_METHODS)) {
                val mod = if (Modifier.isStatic(m.modifiers)) "static " else ""
                val params = m.parameterTypes.joinToString(",") { it.simpleName }
                methodsArr.put("$mod${m.name}($params):${m.returnType.simpleName}")
            }
        }
        obj.put("methods", methodsArr)

        val fieldsArr = JSONArray()
        runCatching {
            val fields = loaded.declaredFields
                .filter { !it.isSynthetic }
                .sortedBy { it.name }
            obj.put("totalFields", fields.size)
            for (f in fields.take(MAX_INSPECT_FIELDS)) {
                val mod = if (Modifier.isStatic(f.modifiers)) "static " else ""
                fieldsArr.put("$mod${f.name}:${f.type.simpleName}")
            }
        }
        obj.put("fields", fieldsArr)
        return obj
    }

    private fun findClassNoInit(className: String): Class<*>? {
        for (cl in classLoaders) {
            val c = runCatching { Class.forName(className, false, cl) }.getOrNull()
            if (c != null) return c
        }
        return runCatching { Class.forName(className, false, HookDiagnosticTracker::class.java.classLoader) }.getOrNull()
    }

    /**
     * Responds asynchronously to a diagnostic probe written to RemotePreferences by the OriginHooks app.
     * Token format: `<nonce>|<timestamp>[|<comma-separated featureIds to reflect-inspect>]`.
     */
    fun respondToProbeAsync(rawToken: String?, remotePrefsKeyCount: Int) {
        if (rawToken.isNullOrBlank()) return
        val parts = rawToken.split('|')
        val nonce = parts.getOrNull(0)?.trim().orEmpty()
        if (nonce.length < 8) return
        if (rawToken == lastHandledProbeToken) return
        lastHandledProbeToken = rawToken

        val inspectIds = parts.getOrNull(2)
            ?.split(',')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.toSet()
            .orEmpty()

        runCatching {
            val worker = Thread({
                runCatching {
                    val payloadJson = toJson(remotePrefsKeyCount, inspectIds).toString()
                    val ctx = resolveProcessContext() ?: return@runCatching
                    val uri = Uri.parse("content://$PROVIDER_AUTHORITY")
                    val extras = Bundle().apply {
                        putString(EXTRA_PAYLOAD, payloadJson)
                    }
                    ctx.contentResolver.call(uri, METHOD_REPORT, nonce, extras)
                }
            }, "OH-DiagProbe")
            worker.isDaemon = true
            worker.start()
        }
    }

    /**
     * Passively posts a one-time install snapshot to [DiagnosticsProvider] shortly after
     * an on-demand package loads so OriginHooks remembers its verified hook health even if
     * Android/OriginOS later freezes or kills the background app process.
     */
    fun scheduleCheckinAsync(remotePrefsKeyCountProvider: () -> Int, delayMs: Long = 1_500L) {
        if (isSystemServer) return
        val pkg = packageName.ifBlank { processName }
        if (pkg.isBlank()) return
        runCatching {
            val worker = Thread({
                runCatching {
                    if (delayMs > 0L) Thread.sleep(delayMs)
                    val ctx = resolveProcessContext() ?: return@runCatching
                    val keyCount = runCatching { remotePrefsKeyCountProvider() }.getOrDefault(-1)
                    val payloadJson = toJson(keyCount).toString()
                    val uri = Uri.parse("content://$PROVIDER_AUTHORITY")
                    val extras = Bundle().apply {
                        putString(EXTRA_PAYLOAD, payloadJson)
                    }
                    ctx.contentResolver.call(uri, METHOD_CHECKIN, pkg, extras)
                }
            }, "OH-DiagCheckin")
            worker.isDaemon = true
            worker.start()
        }
    }

    internal fun currentPackageTag(): String =
        if (isSystemServer) "system" else packageName.ifBlank { processName }

    internal fun resolveProcessContext(): Context? {
        return runCatching {
            val atCls = Class.forName("android.app.ActivityThread")
            if (!isSystemServer) {
                val app = runCatching {
                    atCls.getMethod("currentApplication").invoke(null) as? Context
                }.getOrNull()
                if (app != null) return@runCatching app
            }
            val at = atCls.getMethod("currentActivityThread").invoke(null) ?: return@runCatching null
            if (!isSystemServer) {
                val app = runCatching {
                    atCls.getMethod("getApplication").invoke(at) as? Context
                }.getOrNull()
                if (app != null) return@runCatching app
            }
            runCatching {
                atCls.getMethod("getSystemContext").invoke(at) as? Context
            }.getOrNull()
        }.getOrNull()
    }

    private fun formatLogLine(tag: String?, msg: String, tr: Throwable?): String {
        val prefix = if (!tag.isNullOrBlank()) "[$tag] " else ""
        return if (tr != null) {
            "$prefix$msg — ${formatThrowable(tr)}"
        } else {
            "$prefix$msg"
        }
    }

    private fun formatThrowable(tr: Throwable): String {
        val topFrame = tr.stackTrace.firstOrNull { frame ->
            frame.className.startsWith("com.originhooks.")
        } ?: tr.stackTrace.firstOrNull()
        val loc = topFrame?.let { " @ ${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }.orEmpty()
        val msg = tr.message?.take(120)?.let { ": $it" }.orEmpty()
        return "${tr.javaClass.simpleName}$msg$loc"
    }
}
