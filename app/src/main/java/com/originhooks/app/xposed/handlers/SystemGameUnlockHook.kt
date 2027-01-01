package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.IInterface
import android.os.Process
import android.os.SystemClock
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min

/**
 * `system_server` Companion for GameCube Unlock (`vivo-services.jar`, OriginOS 5 / 6 / 7).
 *
 * All target classes are unobfuscated across OriginOS 5, 6, and 7 (no DexKit required):
 * 1. **Real Hardware VAA (`VAAController`)**: unlocks `isVAAGlesWhitelistApp(String)` and
 *    `isVAAVulkanWhitelistApp(String)` for any non-empty game package when the device hardware
 *    actually reports `SUPPORT_VAA_GLES` / `SUPPORT_VAA_VULKAN`, so `dispatchVAAEnabled()` fires
 *    for non-whitelisted games.
 * 2. **System Thermal FPS & MEMC / VSR Clamp (opt-in, default OFF)**:
 *    - Clamps temperatures passed to `MEMCController.onTemperatureChanged(String, double)` and
 *      `VSRController.onTemperatureChanged(String, double)` to `35.0°C`, keeping high FPS/SR tiers
 *      active and clearing `mOverheatForICMEMC` cleanly.
 *    - Rejects `"Thermal*"` / `PowerScene` thermal (`90050`) requests in `SceneManager.acquireRefreshRate`
 *      (`com.vivo.services.rrm` on OS 6/7, `com.vivo.services.rms.display` on OS 5), preventing both
 *      display Hz step-down (`Power 90050` / `FixRate 105000`) and per-PID `FramePacing`
 *      `FLAG_FP_SET_LIMIT_FPS` caps from throttling native game FPS — and releases already-active
 *      thermal requests immediately when enabled mid-game.
 *    - Clamps non-critical thermal status (`LIGHT..SEVERE`, strictly `< CRITICAL`) and thermal
 *      headroom (`> 0.35f`) reported to third-party apps via `ThermalManagerService` (OS 5/6/7) and
 *      `VivoThermalManagerService` (OS 6/7) so games using Android ADPF / Unity / TGPA don't drop
 *      from 120 to 90 FPS while preserving system services and `CRITICAL`/`EMERGENCY`/`SHUTDOWN`.
 * 3. **TouchScreen High-Rate Series Unlock (`TouchScreenService`)**: on `Y`/`T`/`V`-series devices
 *    where stock zeroes out `touchScreenSupportHighRateMode()` despite HAL support, returns the
 *    real VTS HAL `vts-high-rate-support` value without spoofing unsupported hardware.
 */
class SystemGameUnlockHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val masterKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_GAMECUBE_UNLOCK)

    @Volatile private var cleanedUp: Boolean = false
    @Volatile private var masterEnabled: Boolean = false
    @Volatile private var vaaEnabled: Boolean = true
    @Volatile private var noThermalCapEnabled: Boolean = false
    @Volatile private var maxTouchRateEnabled: Boolean = true

    @Volatile private var halGetDevicesInfoMethod: Method? = null
    @Volatile private var touchSupportField: Field? = null

    @Volatile private var systemClassLoader: ClassLoader? = null
    @Volatile private var sceneManagerRef: Any? = null
    @Volatile private var sceneManagerReleaseMethod: Method? = null
    @Volatile private var sceneManagerRequestsField: Field? = null
    @Volatile private var sceneManagerMainHandlerField: Field? = null
    @Volatile private var reqReasonField: Field? = null
    @Volatile private var reqPriorityField: Field? = null
    @Volatile private var lastSceneHandler: Handler? = null
    @Volatile private var lastThermalBlockLogMs: Long = 0L

    // ThermalManagerService & VivoThermalManagerService state (third-party apps only; CRITICAL+ untouched)
    private val thirdPartyStatusListeners = ConcurrentHashMap<IBinder, Any>()
    private val thirdPartyHeadroomListeners = ConcurrentHashMap<IBinder, Boolean>()
    private val thirdPartyUidCache = ConcurrentHashMap<Int, Boolean>()
    private val thirdPartyAppIdCache = ConcurrentHashMap<Int, Boolean>()

    @Volatile private var tmsInstanceRef: Any? = null
    @Volatile private var tmsContextRef: Context? = null
    @Volatile private var tmsContextField: Field? = null
    @Volatile private var tmsStatusField: Field? = null
    @Volatile private var tmsStubOuterField: Field? = null
    @Volatile private var statusListenerOnChangeMethod: Method? = null
    @Volatile private var headroomListenerOnChangeMethod: Method? = null
    @Volatile private var headroomDataHeadroomField: Field? = null
    @Volatile private var headroomDataForecastField: Field? = null
    @Volatile private var headroomDataSecondsField: Field? = null
    @Volatile private var headroomDataThresholdsField: Field? = null
    @Volatile private var fgThreadGetHandlerMethod: Method? = null
    @Volatile private var vtmsContextRef: Context? = null
    @Volatile private var vtmsContextField: Field? = null
    @Volatile private var vtmsObserverUidField: Field? = null
    @Volatile private var vtmsValueStatusField: Field? = null

    private val releaseThermalRunnable = Runnable {
        if (!cleanedUp && isNoThermalCapActive) {
            releaseActiveThermalRequestsOnSceneThread()
        }
    }

    private val isVaaActive: Boolean
        get() = !cleanedUp && masterEnabled && vaaEnabled

    private val isNoThermalCapActive: Boolean
        get() = !cleanedUp && masterEnabled && noThermalCapEnabled

    private val isMaxTouchRateActive: Boolean
        get() = !cleanedUp && masterEnabled && maxTouchRateEnabled

    fun install(classLoader: ClassLoader) {
        cleanedUp = false
        systemClassLoader = classLoader
        reloadConfig()
        val hookedVaa = hookVaaController(classLoader)
        val hookedThermal = hookSystemThermalControllers(classLoader)
        val hookedThermalFps = hookThermalRefreshRateLimiter(classLoader)
        val hookedThermalSvc = hookThermalManagerService(classLoader) +
            hookVivoThermalManagerService(classLoader)
        val hookedTouch = hookTouchScreenSeriesGate(classLoader)
        module.log(
            Log.INFO,
            TAG,
            "Installed (vaa=$hookedVaa thermal=$hookedThermal thermalFps=$hookedThermalFps thermalSvc=$hookedThermalSvc touch=$hookedTouch)",
        )
        if (isNoThermalCapActive && hookedThermalFps > 0) {
            scheduleReleaseActiveThermalRequests()
        }
    }

    fun exportState(out: MutableMap<String, Any>) {
        pruneDeadListeners()
        if (thirdPartyStatusListeners.isNotEmpty()) {
            out[STATE_KEY_STATUS_LISTENERS] = HashMap(thirdPartyStatusListeners)
        }
        if (thirdPartyHeadroomListeners.isNotEmpty()) {
            out[STATE_KEY_HEADROOM_LISTENERS] = HashMap(thirdPartyHeadroomListeners)
        }
        if (thirdPartyAppIdCache.isNotEmpty()) {
            out[STATE_KEY_APPID_CACHE] = HashMap(thirdPartyAppIdCache)
        }
        tmsInstanceRef?.let { out[STATE_KEY_TMS_REF] = it }
        tmsContextRef?.let { out[STATE_KEY_TMS_CTX] = it }
        vtmsContextRef?.let { out[STATE_KEY_VTMS_CTX] = it }
    }

    fun restoreState(saved: Map<*, *>) {
        if (cleanedUp) return
        (saved[STATE_KEY_STATUS_LISTENERS] as? Map<*, *>)?.forEach { (k, v) ->
            val binder = k as? IBinder
            if (binder != null && v != null && binder.isBinderAlive) {
                thirdPartyStatusListeners[binder] = v
            }
        }
        (saved[STATE_KEY_HEADROOM_LISTENERS] as? Map<*, *>)?.forEach { (k, v) ->
            val binder = k as? IBinder
            if (binder != null && v == true && binder.isBinderAlive) {
                thirdPartyHeadroomListeners[binder] = true
            }
        }
        (saved[STATE_KEY_APPID_CACHE] as? Map<*, *>)?.forEach { (k, v) ->
            val appId = (k as? Number)?.toInt()
            if (appId != null && v is Boolean) {
                thirdPartyAppIdCache[appId] = v
            }
        }
        saved[STATE_KEY_TMS_REF]?.let { tmsInstanceRef = it }
        (saved[STATE_KEY_TMS_CTX] as? Context)?.let { tmsContextRef = it }
        (saved[STATE_KEY_VTMS_CTX] as? Context)?.let { vtmsContextRef = it }
        if (isNoThermalCapActive) {
            scheduleReleaseActiveThermalRequests()
            notifyTrackedStatusListenersCool()
        }
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        masterEnabled = false
        vaaEnabled = false
        noThermalCapEnabled = false
        maxTouchRateEnabled = false
        runCatching { lastSceneHandler?.removeCallbacks(releaseThermalRunnable) }
        lastSceneHandler = null
        systemClassLoader = null
        sceneManagerRef = null
        sceneManagerReleaseMethod = null
        sceneManagerRequestsField = null
        sceneManagerMainHandlerField = null
        reqReasonField = null
        reqPriorityField = null
        halGetDevicesInfoMethod = null
        touchSupportField = null
        tmsContextField = null
        tmsStatusField = null
        tmsStubOuterField = null
        statusListenerOnChangeMethod = null
        headroomListenerOnChangeMethod = null
        headroomDataHeadroomField = null
        headroomDataForecastField = null
        headroomDataSecondsField = null
        headroomDataThresholdsField = null
        fgThreadGetHandlerMethod = null
        vtmsContextField = null
        vtmsObserverUidField = null
        vtmsValueStatusField = null
        thirdPartyUidCache.clear()
        // Keep listener maps, appId cache, and TMS/VTMS refs until exportState() runs right after.
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key != null &&
            key != masterKey &&
            key != HookPreferences.KEY_GAMECUBE_UNLOCK_VAA &&
            key != HookPreferences.KEY_GAMECUBE_UNLOCK_MEMC_NO_THERMAL_CAP &&
            key != HookPreferences.KEY_GAMECUBE_UNLOCK_MAX_TOUCH_RATE
        ) {
            return
        }
        val wasNoThermal = isNoThermalCapActive
        reloadConfig()
        module.log(
            Log.INFO,
            TAG,
            "Prefs updated (vaa=$isVaaActive noThermal=$isNoThermalCapActive touch=$isMaxTouchRateActive)",
        )
        if (!wasNoThermal && isNoThermalCapActive) {
            scheduleReleaseActiveThermalRequests()
            notifyTrackedStatusListenersCool()
        }
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        masterEnabled = runCatching { prefs?.getBoolean(masterKey, false) == true }.getOrDefault(false)
        vaaEnabled = runCatching {
            prefs?.getBoolean(HookPreferences.KEY_GAMECUBE_UNLOCK_VAA, true) ?: true
        }.getOrDefault(true)
        noThermalCapEnabled = runCatching {
            prefs?.getBoolean(HookPreferences.KEY_GAMECUBE_UNLOCK_MEMC_NO_THERMAL_CAP, false) == true
        }.getOrDefault(false)
        maxTouchRateEnabled = runCatching {
            prefs?.getBoolean(HookPreferences.KEY_GAMECUBE_UNLOCK_MAX_TOUCH_RATE, true) ?: true
        }.getOrDefault(true)
    }

    private fun hookVaaController(classLoader: ClassLoader): Int {
        var count = 0
        runCatching {
            val cls = Class.forName("com.vivo.services.game.vaa.VAAController", false, classLoader)
            val supportGlesField = runCatching {
                cls.getDeclaredField("SUPPORT_VAA_GLES").apply { isAccessible = true }
            }.getOrNull()
            val supportVulkanField = runCatching {
                cls.getDeclaredField("SUPPORT_VAA_VULKAN").apply { isAccessible = true }
            }.getOrNull()

            val pairs = listOf(
                "isVAAGlesWhitelistApp" to supportGlesField,
                "isVAAVulkanWhitelistApp" to supportVulkanField,
            )
            for ((methodName, supportField) in pairs) {
                runCatching {
                    val m = cls.getDeclaredMethod(methodName, String::class.java).apply {
                        isAccessible = true
                    }
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (isVaaActive) {
                                val pkg = chain.getArg(0) as? String
                                val hwSupported = runCatching {
                                    supportField?.getBoolean(null) ?: true
                                }.getOrDefault(false)
                                if (hwSupported && !pkg.isNullOrEmpty()) {
                                    return@intercept true
                                }
                            }
                            chain.proceed()
                        }
                    count++
                }
            }
        }.onFailure { err ->
            module.log(Log.DEBUG, TAG, "VAAController hook skipped: ${err.message}")
        }
        return count
    }

    private fun hookSystemThermalControllers(classLoader: ClassLoader): Int {
        var count = 0
        val targets = listOf(
            "com.vivo.services.game.memc.MEMCController",
            "com.vivo.services.game.sr.VSRController",
        )
        for (clsName in targets) {
            runCatching {
                val cls = Class.forName(clsName, false, classLoader)
                val m = cls.getDeclaredMethod(
                    "onTemperatureChanged",
                    String::class.java,
                    java.lang.Double.TYPE,
                ).apply { isAccessible = true }
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (isNoThermalCapActive) {
                            val temp = (chain.getArg(1) as? Number)?.toDouble() ?: 0.0
                            if (temp > COOL_CLAMP_TEMP_C) {
                                return@intercept chain.proceed(arrayOf(chain.getArg(0), COOL_CLAMP_TEMP_C))
                            }
                        }
                        chain.proceed()
                    }
                count++
            }.onFailure { err ->
                module.log(Log.DEBUG, TAG, "$clsName thermal hook skipped: ${err.message}")
            }
        }
        return count
    }

    private fun hookThermalRefreshRateLimiter(classLoader: ClassLoader): Int {
        for (clsName in SCENE_MANAGER_CANDIDATES) {
            val cls = runCatching { Class.forName(clsName, false, classLoader) }.getOrNull() ?: continue
            val acquireMethod = cls.declaredMethods.firstOrNull { m ->
                val p = m.parameterTypes
                m.name == "acquireRefreshRate" &&
                    m.returnType == java.lang.Boolean.TYPE &&
                    p.size >= MIN_SCENE_ACQUIRE_PARAMS &&
                    p[0] == String::class.java &&
                    p[1] == String::class.java &&
                    p[2] == String::class.java &&
                    p[SCENE_PRIORITY_ARG_INDEX] == Integer.TYPE
            } ?: continue

            sceneManagerReleaseMethod = runCatching {
                cls.getDeclaredMethod("releaseRefreshRate", String::class.java).apply {
                    isAccessible = true
                }
            }.getOrNull()
            sceneManagerRequestsField = runCatching {
                cls.getDeclaredField("mRequests").apply { isAccessible = true }
            }.getOrNull()
            sceneManagerMainHandlerField = runCatching {
                cls.getDeclaredField("mMainHandler").apply { isAccessible = true }
            }.getOrNull()

            return runCatching {
                acquireMethod.isAccessible = true
                module.hook(acquireMethod)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (!cleanedUp) {
                            val sm = chain.thisObject
                            if (sm != null && sceneManagerRef !== sm) {
                                sceneManagerRef = sm
                            }
                        }
                        if (isNoThermalCapActive) {
                            val sceneName = chain.getArg(1) as? String
                            val reason = chain.getArg(2) as? String
                            val relPriority = (chain.getArg(SCENE_PRIORITY_ARG_INDEX) as? Number)?.toInt() ?: 0
                            if (isThermalRefreshRateRequest(sceneName, reason, relPriority)) {
                                val now = SystemClock.uptimeMillis()
                                if (now - lastThermalBlockLogMs >= THERMAL_BLOCK_LOG_INTERVAL_MS) {
                                    lastThermalBlockLogMs = now
                                    module.log(
                                        Log.INFO,
                                        TAG,
                                        "Blocked thermal FPS cap (scene=$sceneName reason=$reason prio=$relPriority)",
                                    )
                                }
                                return@intercept false
                            }
                        }
                        chain.proceed()
                    }
                1
            }.onFailure { err ->
                module.log(Log.DEBUG, TAG, "$clsName.acquireRefreshRate hook skipped: ${err.message}")
            }.getOrDefault(0)
        }
        return 0
    }

    private fun isThermalRefreshRateRequest(
        sceneName: String?,
        reason: String?,
        relPriority: Int,
    ): Boolean {
        if (reason != null && reason.startsWith(THERMAL_REASON_PREFIX, ignoreCase = true)) {
            return true
        }
        return sceneName == SCENE_POWER && relPriority == POWER_THERMAL_REL_PRIORITY
    }

    private fun resolveSceneManagerLive(): Any? {
        sceneManagerRef?.let { return it }
        val cl = systemClassLoader ?: return null
        for (rraName in RRA_CANDIDATES) {
            val sm = runCatching {
                val rraCls = Class.forName(rraName, false, cl)
                val inst = rraCls.getMethod("getInstance").invoke(null) ?: return@runCatching null
                val field = rraCls.getDeclaredField("mSceneManager").apply { isAccessible = true }
                field.get(inst)
            }.getOrNull()
            if (sm != null) {
                sceneManagerRef = sm
                return sm
            }
        }
        return null
    }

    private fun scheduleReleaseActiveThermalRequests() {
        if (cleanedUp || !isNoThermalCapActive) return
        val sm = resolveSceneManagerLive() ?: return
        val handler = runCatching { sceneManagerMainHandlerField?.get(sm) as? Handler }.getOrNull() ?: return
        lastSceneHandler = handler
        handler.removeCallbacks(releaseThermalRunnable)
        handler.post(releaseThermalRunnable)
    }

    private fun releaseActiveThermalRequestsOnSceneThread() {
        val sm = sceneManagerRef ?: return
        val requestsField = sceneManagerRequestsField ?: return
        val releaseMethod = sceneManagerReleaseMethod ?: return
        val staleHandles = ArrayList<String>()

        runCatching {
            synchronized(sm) {
                val map = requestsField.get(sm) as? Map<*, *> ?: return@synchronized
                for ((key, value) in map) {
                    val handle = key as? String ?: continue
                    val req = value ?: continue
                    if (isThermalRequestObject(req)) {
                        staleHandles.add(handle)
                    }
                }
            }
            var released = 0
            for (handle in staleHandles) {
                if (cleanedUp || !isNoThermalCapActive) break
                val ok = runCatching { releaseMethod.invoke(sm, handle) as? Boolean == true }
                    .getOrDefault(false)
                if (ok) released++
            }
            if (released > 0) {
                module.log(Log.INFO, TAG, "Released $released active thermal FPS cap request(s)")
            }
        }.onFailure { err ->
            module.log(Log.DEBUG, TAG, "releaseActiveThermalRequests failed: ${err.message}")
        }
    }

    private fun isThermalRequestObject(req: Any): Boolean {
        val reasonField = reqReasonField ?: runCatching {
            req.javaClass.getDeclaredField("reason").apply { isAccessible = true }
        }.getOrNull()?.also { reqReasonField = it }
        val priorityField = reqPriorityField ?: runCatching {
            req.javaClass.getDeclaredField("priority").apply { isAccessible = true }
        }.getOrNull()?.also { reqPriorityField = it }

        val reason = runCatching { reasonField?.get(req) as? String }.getOrNull()
        if (reason != null && reason.startsWith(THERMAL_REASON_PREFIX, ignoreCase = true)) {
            return true
        }
        val priority = runCatching { (priorityField?.get(req) as? Number)?.toInt() ?: 0 }.getOrDefault(0)
        return priority == POWER_THERMAL_ABS_PRIORITY
    }

    @SuppressLint("PrivateApi")
    private fun hookThermalManagerService(classLoader: ClassLoader): Int {
        var count = 0
        val tmsCls = runCatching { Class.forName(CLS_THERMAL_MANAGER_SERVICE, false, classLoader) }
            .getOrNull() ?: return 0
        val stubBaseCls = runCatching { Class.forName(CLS_ITHERMAL_SERVICE_STUB, false, classLoader) }
            .getOrNull() ?: return 0
        val statusListenerCls = runCatching { Class.forName(CLS_ITHERMAL_STATUS_LISTENER, false, classLoader) }
            .getOrNull()

        tmsContextField = runCatching {
            findFieldInHierarchy(tmsCls, "mContext")?.apply { isAccessible = true }
        }.getOrNull()
        tmsStatusField = runCatching {
            tmsCls.getDeclaredField("mStatus").apply { isAccessible = true }
        }.getOrNull()
        statusListenerOnChangeMethod = statusListenerCls?.let { cls ->
            runCatching { cls.getMethod("onStatusChange", Integer.TYPE) }.getOrNull()
        }

        val stubCls = discoverThermalStubClass(classLoader, tmsCls, stubBaseCls) ?: return 0
        tmsStubOuterField = runCatching {
            stubCls.declaredFields.firstOrNull { f -> f.type == tmsCls }?.apply { isAccessible = true }
        }.getOrNull()

        count += hookThermalStubMethods(stubCls)
        count += hookThermalPostMethods(tmsCls, statusListenerCls)
        return count
    }

    @SuppressLint("PrivateApi")
    private fun discoverThermalStubClass(
        classLoader: ClassLoader,
        tmsCls: Class<*>,
        stubBaseCls: Class<*>,
    ): Class<*>? {
        // Live discovery succeeds immediately on LSPosed Hot Reload and also captures tmsInstanceRef
        val liveService = runCatching {
            val sm = Class.forName("android.os.ServiceManager", false, classLoader)
            sm.getMethod("getService", String::class.java).invoke(null, "thermalservice")
        }.getOrNull()
        if (liveService != null && stubBaseCls.isAssignableFrom(liveService.javaClass)) {
            val outer = runCatching {
                liveService.javaClass.declaredFields
                    .firstOrNull { it.type == tmsCls }
                    ?.apply { isAccessible = true }
                    ?.get(liveService)
            }.getOrNull()
            if (outer != null) {
                captureTmsInstance(outer)
            }
            return liveService.javaClass
        }
        // Cold-boot fallback: anonymous Stub is $1 on OS 5 and $2 on OS 6/7
        for (idx in 1..MAX_ANON_INNER_PROBE) {
            val candidate = runCatching {
                Class.forName("$CLS_THERMAL_MANAGER_SERVICE\$$idx", false, classLoader)
            }.getOrNull() ?: continue
            if (stubBaseCls.isAssignableFrom(candidate)) return candidate
        }
        return null
    }

    private fun hookThermalStubMethods(stubCls: Class<*>): Int {
        var count = 0

        // 1. getCurrentThermalStatus() -> int
        runCatching {
            val m = stubCls.getDeclaredMethod("getCurrentThermalStatus").apply { isAccessible = true }
            module.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val callingUid = Binder.getCallingUid()
                    val tms = resolveTmsFromStub(chain.thisObject)
                    val isThirdParty = isNoThermalCapActive && isThirdPartyAppUid(callingUid, tmsContextRef)
                    val orig = (chain.proceed() as? Number)?.toInt() ?: 0
                    if (isThirdParty && orig in 1 until THERMAL_STATUS_CRITICAL) {
                        return@intercept 0
                    }
                    if (tms != null && tmsInstanceRef == null) captureTmsInstance(tms)
                    orig
                }
            count++
        }

        // 2. getThermalHeadroom(int forecastSeconds) -> float
        runCatching {
            val m = stubCls.getDeclaredMethod("getThermalHeadroom", Integer.TYPE).apply {
                isAccessible = true
            }
            module.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val callingUid = Binder.getCallingUid()
                    val tms = resolveTmsFromStub(chain.thisObject)
                    val isThirdParty = isNoThermalCapActive && isThirdPartyAppUid(callingUid, tmsContextRef)
                    val orig = (chain.proceed() as? Number)?.toFloat() ?: Float.NaN
                    if (isThirdParty && !orig.isNaN() && orig > SAFE_HEADROOM_CLAMP) {
                        val realStatus = readTmsStatus(tms)
                        if (realStatus < THERMAL_STATUS_CRITICAL) {
                            return@intercept SAFE_HEADROOM_CLAMP
                        }
                    }
                    orig
                }
            count++
        }

        // 3. registerThermalStatusListener / unregisterThermalStatusListener
        runCatching {
            val reg = stubCls.declaredMethods.firstOrNull { m ->
                m.name == "registerThermalStatusListener" && m.parameterCount == 1
            }
            if (reg != null) {
                reg.isAccessible = true
                module.hook(reg)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val callingUid = Binder.getCallingUid()
                        resolveTmsFromStub(chain.thisObject)
                        val listener = chain.getArg(0)
                        val binder = (listener as? IInterface)?.asBinder()
                        val track = binder != null && isThirdPartyAppUid(callingUid, tmsContextRef)
                        if (track && listener != null) {
                            if (thirdPartyStatusListeners.size >= MAX_TRACKED_LISTENERS) {
                                pruneDeadListeners()
                            }
                            thirdPartyStatusListeners[binder!!] = listener
                        }
                        val ok = chain.proceed() as? Boolean == true
                        if (track && !ok && binder != null) {
                            thirdPartyStatusListeners.remove(binder)
                        }
                        ok
                    }
                count++
            }
            val unreg = stubCls.declaredMethods.firstOrNull { m ->
                m.name == "unregisterThermalStatusListener" && m.parameterCount == 1
            }
            if (unreg != null) {
                unreg.isAccessible = true
                module.hook(unreg)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val binder = (chain.getArg(0) as? IInterface)?.asBinder()
                        if (binder != null) thirdPartyStatusListeners.remove(binder)
                        chain.proceed()
                    }
                count++
            }
        }

        // 4. registerThermalHeadroomListener / unregisterThermalHeadroomListener (OS 6 / 7)
        runCatching {
            val reg = stubCls.declaredMethods.firstOrNull { m ->
                m.name == "registerThermalHeadroomListener" && m.parameterCount == 1
            }
            if (reg != null) {
                reg.isAccessible = true
                module.hook(reg)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val callingUid = Binder.getCallingUid()
                        resolveTmsFromStub(chain.thisObject)
                        val binder = (chain.getArg(0) as? IInterface)?.asBinder()
                        val track = binder != null && isThirdPartyAppUid(callingUid, tmsContextRef)
                        if (track) {
                            if (thirdPartyHeadroomListeners.size >= MAX_TRACKED_LISTENERS) {
                                pruneDeadListeners()
                            }
                            thirdPartyHeadroomListeners[binder!!] = true
                        }
                        val ok = chain.proceed() as? Boolean == true
                        if (track && !ok && binder != null) {
                            thirdPartyHeadroomListeners.remove(binder)
                        }
                        ok
                    }
                count++
            }
            val unreg = stubCls.declaredMethods.firstOrNull { m ->
                m.name == "unregisterThermalHeadroomListener" && m.parameterCount == 1
            }
            if (unreg != null) {
                unreg.isAccessible = true
                module.hook(unreg)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val binder = (chain.getArg(0) as? IInterface)?.asBinder()
                        if (binder != null) thirdPartyHeadroomListeners.remove(binder)
                        chain.proceed()
                    }
                count++
            }
        }
        return count
    }

    private fun hookThermalPostMethods(
        tmsCls: Class<*>,
        statusListenerCls: Class<*>?,
    ): Int {
        var count = 0

        // OS 5: postStatusListener(IThermalStatusListener), OS 6/7: postStatusListenerLocked(IThermalStatusListener)
        runCatching {
            val postStatus = tmsCls.declaredMethods.firstOrNull { m ->
                (m.name == "postStatusListenerLocked" || m.name == "postStatusListener") &&
                    m.parameterCount == 1 &&
                    (statusListenerCls == null || m.parameterTypes[0] == statusListenerCls)
            }
            if (postStatus != null) {
                postStatus.isAccessible = true
                module.hook(postStatus)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val tms = chain.thisObject
                        if (tms != null && tmsInstanceRef == null) captureTmsInstance(tms)
                        if (isNoThermalCapActive) {
                            val listener = chain.getArg(0)
                            val binder = (listener as? IInterface)?.asBinder()
                            if (listener != null && binder != null && thirdPartyStatusListeners.containsKey(binder)) {
                                val realStatus = readTmsStatus(tms)
                                if (realStatus in 1 until THERMAL_STATUS_CRITICAL &&
                                    postCoolStatusOnFgThread(listener)
                                ) {
                                    return@intercept null
                                }
                            }
                        }
                        chain.proceed()
                    }
                count++
            }
        }

        // OS 6/7: postHeadroomListenerLocked(IThermalHeadroomListener, HeadroomCallbackData)
        runCatching {
            val postHeadroom = tmsCls.declaredMethods.firstOrNull { m ->
                m.name.startsWith("postHeadroomListener") && m.parameterCount == 2
            }
            if (postHeadroom != null) {
                val listenerParamCls = postHeadroom.parameterTypes[0]
                val dataParamCls = postHeadroom.parameterTypes[1]
                headroomListenerOnChangeMethod = runCatching {
                    listenerParamCls.getMethod(
                        "onHeadroomChange",
                        java.lang.Float.TYPE,
                        java.lang.Float.TYPE,
                        Integer.TYPE,
                        FloatArray::class.java,
                    )
                }.getOrNull()
                headroomDataHeadroomField = runCatching {
                    dataParamCls.getDeclaredField("mHeadroom").apply { isAccessible = true }
                }.getOrNull()
                headroomDataForecastField = runCatching {
                    dataParamCls.getDeclaredField("mForecastHeadroom").apply { isAccessible = true }
                }.getOrNull()
                headroomDataSecondsField = runCatching {
                    dataParamCls.getDeclaredField("mForecastSeconds").apply { isAccessible = true }
                }.getOrNull()
                headroomDataThresholdsField = runCatching {
                    dataParamCls.getDeclaredField("mHeadroomThresholds").apply { isAccessible = true }
                }.getOrNull()

                postHeadroom.isAccessible = true
                module.hook(postHeadroom)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (isNoThermalCapActive) {
                            val listener = chain.getArg(0)
                            val data = chain.getArg(1)
                            val binder = (listener as? IInterface)?.asBinder()
                            if (listener != null &&
                                data != null &&
                                binder != null &&
                                thirdPartyHeadroomListeners.containsKey(binder) &&
                                readTmsStatus(chain.thisObject) < THERMAL_STATUS_CRITICAL &&
                                tryPostClampedHeadroomOnFgThread(listener, data)
                            ) {
                                return@intercept null
                            }
                        }
                        chain.proceed()
                    }
                count++
            }
        }
        return count
    }

    private fun hookVivoThermalManagerService(classLoader: ClassLoader): Int {
        var count = 0
        val vtmsCls = runCatching {
            Class.forName(CLS_VIVO_THERMAL_MANAGER_SERVICE, false, classLoader)
        }.getOrNull() ?: return 0

        vtmsContextField = runCatching {
            vtmsCls.getDeclaredField("mContext").apply { isAccessible = true }
        }.getOrNull()

        // 1. getCurrentVivoThermalStatus(int type) -> int
        runCatching {
            val m = vtmsCls.getDeclaredMethod("getCurrentVivoThermalStatus", Integer.TYPE).apply {
                isAccessible = true
            }
            module.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val callingUid = Binder.getCallingUid()
                    val ctx = resolveVtmsContext(chain.thisObject)
                    val isThirdParty = isNoThermalCapActive && isThirdPartyAppUid(callingUid, ctx)
                    val orig = (chain.proceed() as? Number)?.toInt() ?: 0
                    if (isThirdParty && orig in 1 until THERMAL_STATUS_CRITICAL) {
                        return@intercept 0
                    }
                    orig
                }
            count++
        }

        // 2. registerVivoThermalStatusListener: warm UID cache outside mLock
        runCatching {
            val reg = vtmsCls.declaredMethods.firstOrNull { m ->
                m.name == "registerVivoThermalStatusListener" && m.parameterCount == 3
            }
            if (reg != null) {
                reg.isAccessible = true
                module.hook(reg)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val callingUid = Binder.getCallingUid()
                        val ctx = resolveVtmsContext(chain.thisObject)
                        isThirdPartyAppUid(callingUid, ctx)
                        chain.proceed()
                    }
                count++
            }
        }

        // 3. postStatusListener(ThermalValue, IThermalStatusListener, ThermalObserver)
        runCatching {
            val post = vtmsCls.declaredMethods.firstOrNull { m ->
                m.name == "postStatusListener" && m.parameterCount == 3
            }
            if (post != null) {
                val valueCls = post.parameterTypes[0]
                val observerCls = post.parameterTypes[2]
                vtmsValueStatusField = runCatching {
                    valueCls.getDeclaredField("status").apply { isAccessible = true }
                }.getOrNull()
                vtmsObserverUidField = runCatching {
                    observerCls.getDeclaredField("observerUid").apply { isAccessible = true }
                }.getOrNull()

                post.isAccessible = true
                module.hook(post)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (isNoThermalCapActive) {
                            val value = chain.getArg(0)
                            val observer = chain.getArg(2)
                            val appId = runCatching {
                                (vtmsObserverUidField?.get(observer) as? Number)?.toInt() ?: 0
                            }.getOrDefault(0)
                            if (appId >= Process.FIRST_APPLICATION_UID &&
                                thirdPartyAppIdCache[appId] == true
                            ) {
                                val status = runCatching {
                                    (vtmsValueStatusField?.get(value) as? Number)?.toInt() ?: 0
                                }.getOrDefault(0)
                                if (status in 1 until THERMAL_STATUS_CRITICAL) {
                                    return@intercept null
                                }
                            }
                        }
                        chain.proceed()
                    }
                count++
            }
        }
        return count
    }

    private fun resolveTmsFromStub(stubObj: Any?): Any? {
        if (stubObj == null) return tmsInstanceRef
        val outer = runCatching { tmsStubOuterField?.get(stubObj) }.getOrNull()
        if (outer != null) {
            captureTmsInstance(outer)
            return outer
        }
        return tmsInstanceRef
    }

    private fun captureTmsInstance(tms: Any) {
        if (tmsInstanceRef !== tms) {
            tmsInstanceRef = tms
        }
        if (tmsContextRef == null) {
            runCatching {
                (tmsContextField?.get(tms) as? Context)?.let { tmsContextRef = it }
            }
        }
    }

    private fun resolveVtmsContext(vtms: Any?): Context? {
        vtmsContextRef?.let { return it }
        if (vtms == null) return tmsContextRef
        val ctx = runCatching { vtmsContextField?.get(vtms) as? Context }.getOrNull()
        if (ctx != null) {
            vtmsContextRef = ctx
            return ctx
        }
        return tmsContextRef
    }

    private fun readTmsStatus(tms: Any?): Int {
        val target = tms ?: tmsInstanceRef ?: return 0
        return runCatching { (tmsStatusField?.get(target) as? Number)?.toInt() ?: 0 }.getOrDefault(0)
    }

    private fun isThirdPartyAppUid(callingUid: Int, ctx: Context?): Boolean {
        val appId = if (callingUid >= 0) callingUid % PER_USER_RANGE else -1
        if (appId < Process.FIRST_APPLICATION_UID) return false
        thirdPartyUidCache[callingUid]?.let { return it }
        val resolvedCtx = ctx ?: tmsContextRef ?: vtmsContextRef ?: return false
        val isThirdParty = runCatching {
            val token = Binder.clearCallingIdentity()
            try {
                val pm = resolvedCtx.packageManager ?: return@runCatching false
                val pkgs = pm.getPackagesForUid(callingUid)
                if (pkgs.isNullOrEmpty()) return@runCatching false
                pkgs.all { pkg ->
                    val ai = pm.getApplicationInfo(pkg, 0)
                    (ai.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) == 0
                }
            } finally {
                Binder.restoreCallingIdentity(token)
            }
        }.getOrDefault(false)
        if (thirdPartyUidCache.size >= MAX_UID_CACHE_SIZE) {
            thirdPartyUidCache.clear()
        }
        if (thirdPartyAppIdCache.size >= MAX_UID_CACHE_SIZE) {
            thirdPartyAppIdCache.clear()
        }
        thirdPartyUidCache[callingUid] = isThirdParty
        thirdPartyAppIdCache[appId] = isThirdParty
        return isThirdParty
    }

    private fun resolveFgHandler(): Handler? {
        val cl = systemClassLoader ?: return null
        val m = fgThreadGetHandlerMethod ?: runCatching {
            Class.forName(CLS_FG_THREAD, false, cl).getMethod("getHandler")
        }.getOrNull()?.also { fgThreadGetHandlerMethod = it } ?: return null
        return runCatching { m.invoke(null) as? Handler }.getOrNull()
    }

    private fun postCoolStatusOnFgThread(listener: Any): Boolean {
        val handler = resolveFgHandler() ?: return false
        val onChange = statusListenerOnChangeMethod ?: return false
        return handler.post {
            if (!cleanedUp) {
                runCatching { onChange.invoke(listener, 0) }
            }
        }
    }

    private fun tryPostClampedHeadroomOnFgThread(listener: Any, data: Any): Boolean {
        val headroom = runCatching {
            (headroomDataHeadroomField?.get(data) as? Number)?.toFloat() ?: Float.NaN
        }.getOrDefault(Float.NaN)
        val forecast = runCatching {
            (headroomDataForecastField?.get(data) as? Number)?.toFloat() ?: Float.NaN
        }.getOrDefault(Float.NaN)
        val needsClamp = (!headroom.isNaN() && headroom > SAFE_HEADROOM_CLAMP) ||
            (!forecast.isNaN() && forecast > SAFE_HEADROOM_CLAMP)
        if (!needsClamp) return false

        val handler = resolveFgHandler() ?: return false
        val onChange = headroomListenerOnChangeMethod ?: return false
        val seconds = runCatching {
            (headroomDataSecondsField?.get(data) as? Number)?.toInt() ?: 0
        }.getOrDefault(0)
        val thresholds = runCatching {
            headroomDataThresholdsField?.get(data) as? FloatArray
        }.getOrNull()
        val clampedHeadroom = if (headroom.isNaN()) headroom else min(headroom, SAFE_HEADROOM_CLAMP)
        val clampedForecast = if (forecast.isNaN()) forecast else min(forecast, SAFE_HEADROOM_CLAMP)
        return handler.post {
            if (!cleanedUp && !clampedHeadroom.isNaN()) {
                runCatching {
                    onChange.invoke(listener, clampedHeadroom, clampedForecast, seconds, thresholds)
                }
            }
        }
    }

    private fun notifyTrackedStatusListenersCool() {
        if (cleanedUp || !isNoThermalCapActive) return
        val realStatus = readTmsStatus(tmsInstanceRef)
        if (realStatus !in 1 until THERMAL_STATUS_CRITICAL) return
        pruneDeadListeners()
        for ((_, listener) in thirdPartyStatusListeners) {
            postCoolStatusOnFgThread(listener)
        }
    }

    private fun pruneDeadListeners() {
        thirdPartyStatusListeners.keys.removeIf { !it.isBinderAlive }
        thirdPartyHeadroomListeners.keys.removeIf { !it.isBinderAlive }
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

    private fun hookTouchScreenSeriesGate(classLoader: ClassLoader): Int {
        return runCatching {
            val svcCls = Class.forName(
                "com.vivo.services.touchscreen.TouchScreenService",
                false,
                classLoader,
            )
            val halCls = Class.forName(
                "com.vivo.services.touchscreen.TouchScreenHalInterface",
                false,
                classLoader,
            )
            halGetDevicesInfoMethod = halCls.getDeclaredMethod(
                "touchScreenGetDevicesInfo",
                Integer.TYPE,
                String::class.java,
            ).apply { isAccessible = true }
            touchSupportField = runCatching {
                svcCls.getDeclaredField("isSupportMutiRate").apply { isAccessible = true }
            }.getOrNull()

            val m = svcCls.getDeclaredMethod("touchScreenSupportHighRateMode").apply {
                isAccessible = true
            }
            module.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val orig = (chain.proceed() as? Number)?.toInt() ?: 0
                    if (orig > 0 || !isMaxTouchRateActive) return@intercept orig
                    val rawHal = runCatching {
                        val s = halGetDevicesInfoMethod?.invoke(null, 0, "vts-high-rate-support") as? String
                        s?.trim()?.toIntOrNull() ?: 0
                    }.getOrDefault(0)
                    if (rawHal > 0) {
                        runCatching {
                            val self = chain.thisObject
                            if (self != null) touchSupportField?.setInt(self, rawHal)
                        }
                        return@intercept rawHal
                    }
                    orig
                }
            1
        }.onFailure { err ->
            module.log(Log.DEBUG, TAG, "TouchScreenService hook skipped: ${err.message}")
        }.getOrDefault(0)
    }

    companion object {
        private const val TAG = "OriginHooks/SystemGameUnlock"
        private const val COOL_CLAMP_TEMP_C = 35.0
        private const val MIN_SCENE_ACQUIRE_PARAMS = 16
        private const val SCENE_PRIORITY_ARG_INDEX = 9
        private const val SCENE_POWER = "Power"
        private const val POWER_THERMAL_REL_PRIORITY = 50
        private const val POWER_THERMAL_ABS_PRIORITY = 90_050
        private const val THERMAL_REASON_PREFIX = "Thermal"
        private const val THERMAL_BLOCK_LOG_INTERVAL_MS = 15_000L

        private const val CLS_THERMAL_MANAGER_SERVICE = "com.android.server.power.ThermalManagerService"
        private const val CLS_VIVO_THERMAL_MANAGER_SERVICE = "com.android.server.power.VivoThermalManagerService"
        private const val CLS_ITHERMAL_SERVICE_STUB = "android.os.IThermalService\$Stub"
        private const val CLS_ITHERMAL_STATUS_LISTENER = "android.os.IThermalStatusListener"
        private const val CLS_FG_THREAD = "com.android.server.FgThread"
        private const val THERMAL_STATUS_CRITICAL = 4
        private const val SAFE_HEADROOM_CLAMP = 0.35f
        private const val MAX_ANON_INNER_PROBE = 6
        private const val MAX_TRACKED_LISTENERS = 256
        private const val MAX_UID_CACHE_SIZE = 512
        private const val PER_USER_RANGE = 100_000

        private const val STATE_KEY_STATUS_LISTENERS = "sys_game_unlock_status_listeners"
        private const val STATE_KEY_HEADROOM_LISTENERS = "sys_game_unlock_headroom_listeners"
        private const val STATE_KEY_APPID_CACHE = "sys_game_unlock_appid_cache"
        private const val STATE_KEY_TMS_REF = "sys_game_unlock_tms_ref"
        private const val STATE_KEY_TMS_CTX = "sys_game_unlock_tms_ctx"
        private const val STATE_KEY_VTMS_CTX = "sys_game_unlock_vtms_ctx"

        private val SCENE_MANAGER_CANDIDATES = listOf(
            "com.vivo.services.rrm.SceneManager",
            "com.vivo.services.rms.display.SceneManager",
        )
        private val RRA_CANDIDATES = listOf(
            "com.vivo.services.rrm.RefreshRateAdjuster",
            "com.vivo.services.rms.display.RefreshRateAdjuster",
        )
    }
}
