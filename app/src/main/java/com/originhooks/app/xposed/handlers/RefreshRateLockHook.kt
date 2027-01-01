package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.lang.reflect.Method

/**
 * Screen Refresh Rate Lock (OriginOS 5 / 6 / 7 — Android 15 / 16 / 17, `system_server`).
 *
 * Uses Vivo's native RMS `FixRate` refresh-rate voting engine (inspired by
 * `AndroPlus-org/vivo-HighRefresh-NoRoot`) directly inside `system_server`:
 * - `sceneName = "FixRate"`, `priority = -1` (104999 < 105000 preserves DC1P / anti-flicker dimming
 *   while still outranking all non-FixRate system/app scenes).
 * - `flags = 14` (`FLAG_USE_PRIVATE_FPS | USE_VSYNC_DFPS | IGNORE_BRIGHTNESS`), omitting
 *   `FLAG_USE_OWN_CONFIG_BITS` so Vivo's `ConfigBitsManager` picks valid panel config bits.
 * - Ping-pong handles (`900101L` / `900102L`) acquire the new vote before releasing the previous
 *   vote so transitions between target refresh rates never dip.
 * - Supports `All Apps`, `Blacklist`, and `Whitelist` scopes by observing foreground activity
 *   changes (`ActivityTaskManagerService.setLastResumedActivityUncheckLocked` +
 *   `DisplayContent.setFocusedApp`) asynchronously on the main looper (never holding WM's lock).
 * - Full LSPosed Hot Reload safety: releases both handles on teardown and re-acquires cleanly on
 *   reload without leaving stuck refresh-rate votes.
 */
class RefreshRateLockHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_REFRESH_RATE_LOCK)

    @Volatile private var enabled: Boolean = false
    @Volatile private var targetHz: Int = HookPreferences.REFRESH_RATE_DEFAULT_HZ
    @Volatile private var scopeMode: String = HookPreferences.RR_SCOPE_ALL
    @Volatile private var blacklist: Set<String> = emptySet()
    @Volatile private var whitelist: Set<String> = emptySet()
    @Volatile private var cleanedUp: Boolean = false

    @Volatile private var systemClassLoader: ClassLoader? = null
    @Volatile private var atmsRef: Any? = null
    @Volatile private var currentForegroundPkg: String? = null

    // Strictly confined to voteLock (and normally evaluated on mainHandler) to avoid races
    // between rapid app switches, pref updates, and Hot Reload teardown.
    private val voteLock = Any()
    private var activeHandle: Long = 0L
    private var activeAppliedHz: Int = 0
    private var bootstrapAttempt: Int = 0

    // Cached reflection handles (cleared on cleanupForHotReload)
    @Volatile private var cachedAtmsLastResumedField: Field? = null
    @Volatile private var cachedActivityPkgField: Field? = null
    @Volatile private var cachedActivityDisplayIdMethod: Method? = null
    @Volatile private var cachedDisplayContentIdMethod: Method? = null
    @Volatile private var cachedDisplayContentIdField: Field? = null

    @Volatile private var cachedRraClass: Class<*>? = null
    @Volatile private var cachedRraGetInstance: Method? = null
    @Volatile private var cachedRraAcquire16: Method? = null
    @Volatile private var cachedRraRelease: Method? = null
    @Volatile private var cachedRraResolved: Boolean = false

    @Volatile private var cachedRmServerClass: Class<*>? = null
    @Volatile private var cachedRmGetInstance: Method? = null
    @Volatile private var cachedRmAcquire16: Method? = null
    @Volatile private var cachedRmRelease: Method? = null
    @Volatile private var cachedRmResolved: Boolean = false

    private val mainHandler = Handler(Looper.getMainLooper())

    private val evaluateRunnable = Runnable {
        if (!cleanedUp) {
            evaluateAndApplyOnMain()
        }
    }

    private val bootstrapRunnable = Runnable {
        if (cleanedUp) return@Runnable
        reloadConfig()
        evaluateAndApplyOnMain()
    }

    fun install(classLoader: ClassLoader) {
        cleanedUp = false
        systemClassLoader = classLoader
        reloadConfig()

        var hookedCount = 0
        if (hookActivityTaskManager(classLoader)) hookedCount++
        if (hookDisplayContentFocus(classLoader)) hookedCount++
        if (hookRmServerInitialize(classLoader)) hookedCount++

        tryDiscoverAtmsLive()

        module.log(
            Log.INFO,
            TAG,
            "Installed RefreshRateLockHook (hooked=$hookedCount, enabled=$enabled, targetHz=$targetHz, scope=$scopeMode)",
        )

        if (enabled && targetHz > 0) {
            bootstrapAttempt = 0
            mainHandler.postDelayed(bootstrapRunnable, 2_500L)
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_REFRESH_RATE_TARGET_HZ ||
            key == HookPreferences.KEY_REFRESH_RATE_SCOPE_MODE ||
            key == HookPreferences.KEY_REFRESH_RATE_BLACKLIST ||
            key == HookPreferences.KEY_REFRESH_RATE_WHITELIST
        ) {
            reloadConfig()
            bootstrapAttempt = 0
            scheduleEvaluate(delayMs = 0L)
        }
    }

    fun exportState(out: MutableMap<String, Any>) {
        currentForegroundPkg?.let { out[STATE_KEY_FG_PKG] = it }
        atmsRef?.let { out[STATE_KEY_ATMS_REF] = it }
    }

    fun restoreState(saved: Map<*, *>) {
        if (cleanedUp) return
        (saved[STATE_KEY_FG_PKG] as? String)?.takeIf { it.isNotEmpty() }?.let {
            currentForegroundPkg = it
        }
        saved[STATE_KEY_ATMS_REF]?.let {
            atmsRef = it
        }
        reloadConfig()
        bootstrapAttempt = 0
        mainHandler.removeCallbacks(bootstrapRunnable)
        scheduleEvaluate(delayMs = 150L)
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        enabled = false
        mainHandler.removeCallbacksAndMessages(null)
        synchronized(voteLock) {
            releaseAllVotesSafely()
            activeHandle = 0L
            activeAppliedHz = 0
        }
        // Keep currentForegroundPkg & atmsRef intact so exportState() can transfer them
        // right after cleanupForHotReload() in OriginHooksModule.onHotReloading().
        systemClassLoader = null
        cachedAtmsLastResumedField = null
        cachedActivityPkgField = null
        cachedActivityDisplayIdMethod = null
        cachedDisplayContentIdMethod = null
        cachedDisplayContentIdField = null
        cachedRraClass = null
        cachedRraGetInstance = null
        cachedRraAcquire16 = null
        cachedRraRelease = null
        cachedRraResolved = false
        cachedRmServerClass = null
        cachedRmGetInstance = null
        cachedRmAcquire16 = null
        cachedRmRelease = null
        cachedRmResolved = false
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        if (prefs == null) {
            enabled = false
            return
        }
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        targetHz = runCatching {
            val raw = prefs.getInt(
                HookPreferences.KEY_REFRESH_RATE_TARGET_HZ,
                HookPreferences.REFRESH_RATE_DEFAULT_HZ,
            )
            if (raw <= 0) 0 else raw.coerceIn(HookPreferences.REFRESH_RATE_MIN_HZ, HookPreferences.REFRESH_RATE_MAX_HZ)
        }.getOrDefault(HookPreferences.REFRESH_RATE_DEFAULT_HZ)
        scopeMode = runCatching {
            when (prefs.getString(HookPreferences.KEY_REFRESH_RATE_SCOPE_MODE, HookPreferences.RR_SCOPE_ALL)) {
                HookPreferences.RR_SCOPE_BLACKLIST -> HookPreferences.RR_SCOPE_BLACKLIST
                HookPreferences.RR_SCOPE_WHITELIST -> HookPreferences.RR_SCOPE_WHITELIST
                else -> HookPreferences.RR_SCOPE_ALL
            }
        }.getOrDefault(HookPreferences.RR_SCOPE_ALL)
        blacklist = parsePackageSet(
            runCatching { prefs.getString(HookPreferences.KEY_REFRESH_RATE_BLACKLIST, "").orEmpty() }
                .getOrDefault(""),
        )
        whitelist = parsePackageSet(
            runCatching { prefs.getString(HookPreferences.KEY_REFRESH_RATE_WHITELIST, "").orEmpty() }
                .getOrDefault(""),
        )
    }

    private fun parsePackageSet(raw: String): Set<String> {
        if (raw.isBlank()) return emptySet()
        return raw.split(',', '\n', ';', ' ')
            .asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    private fun hookActivityTaskManager(classLoader: ClassLoader): Boolean {
        val atmsCls = runCatching {
            classLoader.loadClass(CLS_ATMS)
        }.getOrNull() ?: return false

        val method = runCatching {
            atmsCls.declaredMethods.firstOrNull { m ->
                m.name == "setLastResumedActivityUncheckLocked" && m.parameterTypes.size >= 1
            }
        }.getOrNull() ?: return false

        return runCatching {
            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val res = chain.proceed()
                    if (!cleanedUp) {
                        chain.thisObject?.let { atmsRef = it }
                        val activityRecord = chain.args.getOrNull(0)
                        if (activityRecord != null) {
                            onActivityFocusedOnDisplay(activityRecord, explicitDisplayId = null)
                        }
                    }
                    res
                }
            true
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Failed hooking ATMS.setLastResumedActivityUncheckLocked: ${err.message}")
        }.getOrDefault(false)
    }

    private fun hookDisplayContentFocus(classLoader: ClassLoader): Boolean {
        val dcCls = runCatching {
            classLoader.loadClass(CLS_DISPLAY_CONTENT)
        }.getOrNull() ?: return false

        val method = runCatching {
            dcCls.declaredMethods.firstOrNull { m ->
                m.name == "setFocusedApp" && m.parameterTypes.size == 1
            }
        }.getOrNull() ?: return false

        return runCatching {
            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val res = chain.proceed()
                    if (!cleanedUp) {
                        val newFocus = chain.args.getOrNull(0)
                        if (newFocus != null) {
                            val displayId = extractDisplayContentId(chain.thisObject)
                            onActivityFocusedOnDisplay(newFocus, explicitDisplayId = displayId)
                        }
                    }
                    res
                }
            true
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Failed hooking DisplayContent.setFocusedApp: ${err.message}")
        }.getOrDefault(false)
    }

    private fun hookRmServerInitialize(classLoader: ClassLoader): Boolean {
        val rmCls = runCatching {
            classLoader.loadClass(CLS_RM_SERVER)
        }.getOrNull() ?: return false

        val method = runCatching {
            rmCls.getDeclaredMethod("initialize", Context::class.java)
        }.getOrNull() ?: return false

        return runCatching {
            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val res = chain.proceed()
                    if (!cleanedUp && enabled && targetHz > 0) {
                        bootstrapAttempt = 0
                        mainHandler.removeCallbacks(bootstrapRunnable)
                        mainHandler.postDelayed(bootstrapRunnable, 3_000L)
                    }
                    res
                }
            true
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Failed hooking RMServer.initialize: ${err.message}")
        }.getOrDefault(false)
    }

    private fun onActivityFocusedOnDisplay(activityRecord: Any, explicitDisplayId: Int?) {
        val displayId = explicitDisplayId ?: extractActivityDisplayId(activityRecord)
        if (displayId != 0) return
        val pkg = extractActivityPackageName(activityRecord) ?: return
        if (pkg == currentForegroundPkg) return
        currentForegroundPkg = pkg
        // Only need to re-evaluate on app switches when feature is active and scoped per-app.
        if (enabled && targetHz > 0 && scopeMode != HookPreferences.RR_SCOPE_ALL) {
            scheduleEvaluate(delayMs = 0L)
        }
    }

    private fun scheduleEvaluate(delayMs: Long) {
        mainHandler.removeCallbacks(evaluateRunnable)
        if (delayMs <= 0L) {
            mainHandler.post(evaluateRunnable)
        } else {
            mainHandler.postDelayed(evaluateRunnable, delayMs)
        }
    }

    private fun shouldLockForCurrentState(): Boolean {
        if (cleanedUp || !enabled || targetHz <= 0) return false
        return when (scopeMode) {
            HookPreferences.RR_SCOPE_ALL -> true
            HookPreferences.RR_SCOPE_BLACKLIST -> {
                val pkg = resolveCurrentForegroundPackage()
                pkg == null || pkg !in blacklist
            }
            HookPreferences.RR_SCOPE_WHITELIST -> {
                val pkg = resolveCurrentForegroundPackage()
                pkg != null && pkg in whitelist
            }
            else -> true
        }
    }

    private fun resolveCurrentForegroundPackage(): String? {
        currentForegroundPkg?.takeIf { it.isNotEmpty() }?.let { return it }
        val atms = atmsRef ?: tryDiscoverAtmsLive() ?: return null
        val lastRec = runCatching {
            val f = cachedAtmsLastResumedField ?: findFieldInHierarchy(atms.javaClass, "mLastResumedActivity")?.also {
                it.isAccessible = true
                cachedAtmsLastResumedField = it
            }
            f?.get(atms)
        }.getOrNull() ?: return null
        val pkg = extractActivityPackageName(lastRec)
        if (!pkg.isNullOrEmpty()) {
            currentForegroundPkg = pkg
        }
        return pkg
    }

    private fun evaluateAndApplyOnMain() {
        var retryDelayMs: Long? = null
        synchronized(voteLock) {
            if (cleanedUp) return
            val shouldLock = shouldLockForCurrentState()
            val desiredHz = targetHz

            if (!shouldLock) {
                if (activeHandle != 0L || activeAppliedHz != 0 || !enabled || desiredHz <= 0) {
                    releaseAllVotesSafely()
                    if (activeAppliedHz != 0) {
                        module.log(
                            Log.INFO,
                            TAG,
                            "Released refresh rate lock (enabled=$enabled, targetHz=$desiredHz, scope=$scopeMode, fg=$currentForegroundPkg)",
                        )
                    }
                    activeHandle = 0L
                    activeAppliedHz = 0
                }
                return
            }

            if (activeHandle != 0L && activeAppliedHz == desiredHz) {
                return
            }

            val prevHandle = activeHandle
            val nextHandle = if (prevHandle == HANDLE_A) HANDLE_B else HANDLE_A

            val acquired = acquireVoteSafely(nextHandle, desiredHz)
            if (acquired) {
                if (prevHandle != 0L && prevHandle != nextHandle) {
                    releaseVoteSafely(prevHandle)
                }
                activeHandle = nextHandle
                activeAppliedHz = desiredHz
                bootstrapAttempt = 0
                module.log(
                    Log.INFO,
                    TAG,
                    "Locked refresh rate to ${desiredHz}Hz (handle=$nextHandle, scope=$scopeMode, fg=$currentForegroundPkg)",
                )
            } else if (bootstrapAttempt < BOOTSTRAP_RETRY_DELAYS_MS.size) {
                retryDelayMs = BOOTSTRAP_RETRY_DELAYS_MS[bootstrapAttempt]
                bootstrapAttempt++
            } else {
                module.log(Log.WARN, TAG, "Unable to acquire ${desiredHz}Hz FixRate vote after retries")
            }
        }
        val delay = retryDelayMs
        if (delay != null && !cleanedUp) {
            mainHandler.removeCallbacks(bootstrapRunnable)
            mainHandler.postDelayed(bootstrapRunnable, delay)
        }
    }

    private fun acquireVoteSafely(handle: Long, fps: Int): Boolean {
        val token = Binder.clearCallingIdentity()
        try {
            // Path 1: Direct RefreshRateAdjuster (returns >0L on success, -1L if early-boot not ready)
            when (tryAcquireViaRefreshRateAdjuster(handle, fps)) {
                VoteResult.SUCCESS -> return true
                VoteResult.NOT_READY -> return false
                VoteResult.UNAVAILABLE -> Unit
            }

            // Path 2: Direct RMServer singleton (stable public wrapper across OS 5 / 6 / 7)
            if (tryAcquireViaRmServer(handle, fps)) {
                return true
            }

            // Path 3: Raw Binder transact to "rms" service (exact VivoHz parcel format, no interface token)
            return tryAcquireViaRawBinder(handle, fps)
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    private fun releaseAllVotesSafely() {
        val token = Binder.clearCallingIdentity()
        try {
            releaseVoteInner(HANDLE_A)
            releaseVoteInner(HANDLE_B)
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    private fun releaseVoteSafely(handle: Long) {
        val token = Binder.clearCallingIdentity()
        try {
            releaseVoteInner(handle)
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    private fun releaseVoteInner(handle: Long) {
        if (tryReleaseViaRefreshRateAdjuster(handle)) return
        if (tryReleaseViaRmServer(handle)) return
        tryReleaseViaRawBinder(handle)
    }

    private enum class VoteResult {
        SUCCESS,
        NOT_READY,
        UNAVAILABLE,
    }

    private fun ensureRraReflection() {
        if (cachedRraResolved) return
        cachedRraResolved = true
        val cl = systemClassLoader ?: return
        for (clsName in RRA_CLASS_CANDIDATES) {
            val cls = runCatching { cl.loadClass(clsName) }.getOrNull() ?: continue
            val getInst = runCatching { cls.getMethod("getInstance") }.getOrNull() ?: continue
            val acquire16 = runCatching {
                cls.getMethod(
                    "acquireRefreshRate",
                    Long::class.javaPrimitiveType,
                    String::class.java,
                    String::class.java,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                )
            }.getOrNull() ?: continue
            val release = runCatching {
                cls.getMethod(
                    "releaseRefreshRate",
                    Int::class.javaPrimitiveType,
                    Long::class.javaPrimitiveType,
                )
            }.getOrNull() ?: continue
            cachedRraClass = cls
            cachedRraGetInstance = getInst
            cachedRraAcquire16 = acquire16
            cachedRraRelease = release
            return
        }
    }

    private fun tryAcquireViaRefreshRateAdjuster(handle: Long, fps: Int): VoteResult {
        ensureRraReflection()
        val getInst = cachedRraGetInstance ?: return VoteResult.UNAVAILABLE
        val acquire = cachedRraAcquire16 ?: return VoteResult.UNAVAILABLE
        return runCatching {
            val inst = getInst.invoke(null) ?: return VoteResult.NOT_READY
            val ret = acquire.invoke(
                inst,
                handle,
                SCENE_FIX_RATE,
                REASON_TAG,
                REQ_DISPLAY_ALL,
                0,
                fps,
                0,
                0,
                0,
                PRIORITY_FIX_RATE_DC_SAFE,
                0,
                CALLER_SYSTEM_SERVER,
                0,
                FLAGS_VIVO_HZ,
                0,
                0,
            )
            when (ret) {
                is Long -> if (ret > 0L) VoteResult.SUCCESS else VoteResult.NOT_READY
                else -> VoteResult.SUCCESS
            }
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "RefreshRateAdjuster acquire failed: ${err.message}")
        }.getOrDefault(VoteResult.UNAVAILABLE)
    }

    private fun tryReleaseViaRefreshRateAdjuster(handle: Long): Boolean {
        ensureRraReflection()
        val getInst = cachedRraGetInstance ?: return false
        val release = cachedRraRelease ?: return false
        return runCatching {
            val inst = getInst.invoke(null) ?: return false
            release.invoke(inst, CALLER_SYSTEM_SERVER, handle)
            true
        }.getOrDefault(false)
    }

    private fun ensureRmServerReflection() {
        if (cachedRmResolved) return
        cachedRmResolved = true
        val cl = systemClassLoader ?: return
        val cls = runCatching { cl.loadClass(CLS_RM_SERVER) }.getOrNull() ?: return
        val getInst = runCatching { cls.getMethod("getInstance") }.getOrNull() ?: return
        val acquire16 = runCatching {
            cls.getMethod(
                "acquireRefreshRate",
                Long::class.javaPrimitiveType,
                String::class.java,
                String::class.java,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
            )
        }.getOrNull() ?: return
        val release = runCatching {
            cls.getMethod(
                "releaseRefreshRate",
                Int::class.javaPrimitiveType,
                Long::class.javaPrimitiveType,
            )
        }.getOrNull() ?: return
        cachedRmServerClass = cls
        cachedRmGetInstance = getInst
        cachedRmAcquire16 = acquire16
        cachedRmRelease = release
    }

    private fun tryAcquireViaRmServer(handle: Long, fps: Int): Boolean {
        ensureRmServerReflection()
        val getInst = cachedRmGetInstance ?: return false
        val acquire = cachedRmAcquire16 ?: return false
        return runCatching {
            val inst = getInst.invoke(null) ?: return false
            acquire.invoke(
                inst,
                handle,
                SCENE_FIX_RATE,
                REASON_TAG,
                REQ_DISPLAY_ALL,
                0,
                fps,
                0,
                0,
                0,
                PRIORITY_FIX_RATE_DC_SAFE,
                0,
                CALLER_SYSTEM_SERVER,
                0,
                FLAGS_VIVO_HZ,
                0,
                0,
            )
            true
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "RMServer acquire failed: ${err.message}")
        }.getOrDefault(false)
    }

    private fun tryReleaseViaRmServer(handle: Long): Boolean {
        ensureRmServerReflection()
        val getInst = cachedRmGetInstance ?: return false
        val release = cachedRmRelease ?: return false
        return runCatching {
            val inst = getInst.invoke(null) ?: return false
            release.invoke(inst, CALLER_SYSTEM_SERVER, handle)
            true
        }.getOrDefault(false)
    }

    @SuppressLint("PrivateApi")
    private fun getRmsServiceBinder(): IBinder? {
        return runCatching {
            val sm = Class.forName("android.os.ServiceManager")
            val getService = sm.getMethod("getService", String::class.java)
            getService.invoke(null, "rms") as? IBinder
        }.getOrNull()
    }

    private fun tryAcquireViaRawBinder(handle: Long, fps: Int): Boolean {
        val binder = getRmsServiceBinder() ?: return false
        val data = Parcel.obtain()
        return try {
            // Vivo RMNative.onTransact uses raw parcel without interface token.
            data.writeLong(handle)
            data.writeString(SCENE_FIX_RATE)
            data.writeString(REASON_TAG)
            data.writeInt(REQ_DISPLAY_ALL)
            data.writeInt(0)
            data.writeInt(fps)
            data.writeInt(0)
            data.writeInt(0)
            data.writeInt(0)
            data.writeInt(PRIORITY_FIX_RATE_DC_SAFE)
            data.writeInt(0)
            data.writeInt(CALLER_SYSTEM_SERVER)
            data.writeInt(0)
            data.writeInt(FLAGS_VIVO_HZ)
            data.writeInt(0)
            data.writeInt(0)
            binder.transact(TX_ACQUIRE_REFRESH_RATE_V2, data, null, IBinder.FLAG_ONEWAY)
        } catch (err: Throwable) {
            module.log(Log.WARN, TAG, "Raw RMS binder acquire failed: ${err.message}")
            false
        } finally {
            data.recycle()
        }
    }

    private fun tryReleaseViaRawBinder(handle: Long): Boolean {
        val binder = getRmsServiceBinder() ?: return false
        val data = Parcel.obtain()
        return try {
            data.writeInt(CALLER_SYSTEM_SERVER)
            data.writeLong(handle)
            binder.transact(TX_RELEASE_REFRESH_RATE, data, null, IBinder.FLAG_ONEWAY)
        } catch (_: Throwable) {
            false
        } finally {
            data.recycle()
        }
    }

    @SuppressLint("PrivateApi")
    private fun tryDiscoverAtmsLive(): Any? {
        atmsRef?.let { return it }
        val discovered = runCatching {
            val sm = Class.forName("android.os.ServiceManager")
            val getService = sm.getMethod("getService", String::class.java)
            val svc = getService.invoke(null, "activity_task") ?: return@runCatching null
            if (svc.javaClass.name == CLS_ATMS) svc else null
        }.getOrNull()
        if (discovered != null) {
            atmsRef = discovered
        }
        return discovered
    }

    private fun extractActivityPackageName(activityRecord: Any): String? {
        val direct = runCatching {
            val f = cachedActivityPkgField ?: findFieldInHierarchy(activityRecord.javaClass, "packageName")?.also {
                it.isAccessible = true
                cachedActivityPkgField = it
            }
            f?.get(activityRecord) as? String
        }.getOrNull()
        if (!direct.isNullOrEmpty()) return direct

        return runCatching {
            val infoField = findFieldInHierarchy(activityRecord.javaClass, "info") ?: return@runCatching null
            infoField.isAccessible = true
            val info = infoField.get(activityRecord) ?: return@runCatching null
            val pkgField = findFieldInHierarchy(info.javaClass, "packageName") ?: return@runCatching null
            pkgField.isAccessible = true
            pkgField.get(info) as? String
        }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    private fun extractActivityDisplayId(activityRecord: Any): Int {
        return runCatching {
            val m = cachedActivityDisplayIdMethod
                ?: findNoArgMethodInHierarchy(activityRecord.javaClass, "getDisplayId")?.also {
                    it.isAccessible = true
                    cachedActivityDisplayIdMethod = it
                }
            (m?.invoke(activityRecord) as? Int) ?: 0
        }.getOrDefault(0)
    }

    private fun extractDisplayContentId(displayContent: Any?): Int {
        if (displayContent == null) return 0
        return runCatching {
            val m = cachedDisplayContentIdMethod
                ?: findNoArgMethodInHierarchy(displayContent.javaClass, "getDisplayId")?.also {
                    it.isAccessible = true
                    cachedDisplayContentIdMethod = it
                }
            if (m != null) {
                return@runCatching (m.invoke(displayContent) as? Int) ?: 0
            }
            val f = cachedDisplayContentIdField
                ?: findFieldInHierarchy(displayContent.javaClass, "mDisplayId")?.also {
                    it.isAccessible = true
                    cachedDisplayContentIdField = it
                }
            (f?.get(displayContent) as? Int) ?: 0
        }.getOrDefault(0)
    }

    private fun findFieldInHierarchy(cls: Class<*>, name: String): Field? {
        var cur: Class<*>? = cls
        while (cur != null && cur != Any::class.java) {
            val f = runCatching { cur.getDeclaredField(name) }.getOrNull()
            if (f != null) return f
            cur = cur.superclass
        }
        return null
    }

    private fun findNoArgMethodInHierarchy(cls: Class<*>, name: String): Method? {
        var cur: Class<*>? = cls
        while (cur != null && cur != Any::class.java) {
            val m = runCatching { cur.getDeclaredMethod(name) }.getOrNull()
            if (m != null) return m
            cur = cur.superclass
        }
        return null
    }

    companion object {
        private const val TAG = "OriginHooks/RefreshRateLock"

        private const val CLS_ATMS = "com.android.server.wm.ActivityTaskManagerService"
        private const val CLS_DISPLAY_CONTENT = "com.android.server.wm.DisplayContent"
        private const val CLS_RM_SERVER = "com.vivo.services.rms.RMServer"

        private val RRA_CLASS_CANDIDATES = listOf(
            "com.vivo.services.rrm.RefreshRateAdjuster",
            "com.vivo.services.rms.display.RefreshRateAdjuster",
        )

        private const val SCENE_FIX_RATE = "FixRate"
        private const val REASON_TAG = "OriginHooksHz"
        private const val REQ_DISPLAY_ALL = -1

        // FixRate priority = 105000 + (-1) = 104999 (< 105000 preserves DC1P anti-flicker dimming).
        private const val PRIORITY_FIX_RATE_DC_SAFE = -1
        private const val CALLER_SYSTEM_SERVER = 0

        // FLAG_USE_PRIVATE_FPS (2) | USE_VSYNC_DFPS (4) | IGNORE_BRIGHTNESS (8) = 14
        private const val FLAGS_VIVO_HZ = 14

        // Distinct ping-pong handles clear of system_server's low counters and external tools.
        private const val HANDLE_A = 900101L
        private const val HANDLE_B = 900102L

        private const val TX_RELEASE_REFRESH_RATE = 24
        private const val TX_ACQUIRE_REFRESH_RATE_V2 = 31

        private const val STATE_KEY_FG_PKG = "rr_last_fg_pkg"
        private const val STATE_KEY_ATMS_REF = "rr_atms_ref"

        private val BOOTSTRAP_RETRY_DELAYS_MS = longArrayOf(3_000L, 5_000L, 8_000L, 12_000L, 20_000L, 30_000L)
    }
}
