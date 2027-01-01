package com.originhooks.app.xposed.handlers

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Binder
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import org.json.JSONObject
import java.lang.ref.WeakReference
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap

/**
 * Unlocks OriginOS Video Display Enhancement (SDR2HDR visual enhancement),
 * Q1/Nova hardware Video Frame Interpolation (MEMC), and Video Super Resolution (AISR)
 * for all installed launcher user apps, with an optional toggle to keep video MEMC active
 * when danmaku / bullet comments are rendered on screen.
 *
 * Pure system_server hook (zero su, existing `system` scope). All newly injected user apps
 * default to OFF so users opt in per app through stock OriginOS Settings. Gracefully skips
 * unavailable classes/fields on non-Nova/Q1 devices and across OriginOS 5 / 6 / 7.
 */
class VideoDisplayEnhanceHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_VIDEO_DISPLAY_ENHANCE)

    @Volatile private var cleanedUp = false
    @Volatile private var enabled = false
    @Volatile private var unlockSdr2Hdr = true
    @Volatile private var unlockNovaMemc = true
    @Volatile private var unlockNovaAisr = true
    @Volatile private var ignoreDanmaku = false

    @Volatile private var lastNovaSyncElapsedMs = 0L
    @Volatile private var lastSdrSyncElapsedMs = 0L

    @Volatile private var systemClassLoader: ClassLoader? = null
    @Volatile private var sdr2HdrControllerRef: WeakReference<Any>? = null
    @Volatile private var novaWhiteListRef: WeakReference<Any>? = null

    private val injectedSdr2HdrMapPkgs = ConcurrentHashMap.newKeySet<String>()
    private val injectedSdr2HdrListPkgs = ConcurrentHashMap.newKeySet<String>()
    private val injectedSdr2HdrSwitchPkgs = ConcurrentHashMap.newKeySet<String>()

    private val injectedNovaMapPkgs = ConcurrentHashMap.newKeySet<String>()
    private val injectedNovaMemcSupportPkgs = ConcurrentHashMap.newKeySet<String>()
    private val injectedNovaMemcSwitchPkgs = ConcurrentHashMap.newKeySet<String>()
    private val injectedNovaAisrSupportPkgs = ConcurrentHashMap.newKeySet<String>()
    private val injectedNovaAisrSwitchPkgs = ConcurrentHashMap.newKeySet<String>()

    fun install(classLoader: ClassLoader) {
        cleanedUp = false
        systemClassLoader = classLoader
        reloadConfig()

        val sdrCount = hookSdr2HdrSw(classLoader)
        val novaCount = hookNovaWhiteList(classLoader)
        val dmCount = hookDanmakuGate(classLoader)

        module.log(
            Log.INFO,
            TAG,
            "Installed VideoDisplayEnhanceHook in system_server " +
                "(sdr2hdr=$sdrCount, nova=$novaCount, danmaku=$dmCount, enabled=$enabled)",
        )
        // Do not call applyCurrentStateNow() synchronously during cold boot (onSystemServerStarting):
        // reading static singleton fields too early forces premature <clinit> of DisplayEnhance classes
        // before FtFeature/LcmFeature/DisplayEnhanceManagerService finish bootstrapping.
        // Cold boot sync runs naturally via parserAppInfo / loadXmlResource hooks; Hot Reload sync runs
        // inside restoreState().
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key == null || key == enabledKey || key in SUB_KEYS) {
            reloadConfig()
            applyCurrentStateNow(bypassCooldown = true)
        }
    }

    fun exportState(out: MutableMap<String, Any>) {
        sdr2HdrControllerRef?.get()?.let { out[STATE_SDR_REF] = it }
        novaWhiteListRef?.get()?.let { out[STATE_NOVA_REF] = it }
    }

    fun restoreState(saved: Map<*, *>) {
        addStrings(saved[STATE_SDR_MAP], injectedSdr2HdrMapPkgs)
        addStrings(saved[STATE_SDR_LIST], injectedSdr2HdrListPkgs)
        addStrings(saved[STATE_SDR_SWITCH], injectedSdr2HdrSwitchPkgs)
        addStrings(saved[STATE_NOVA_MAP], injectedNovaMapPkgs)
        addStrings(saved[STATE_NOVA_MEMC_SUP], injectedNovaMemcSupportPkgs)
        addStrings(saved[STATE_NOVA_MEMC_SW], injectedNovaMemcSwitchPkgs)
        addStrings(saved[STATE_NOVA_AISR_SUP], injectedNovaAisrSupportPkgs)
        addStrings(saved[STATE_NOVA_AISR_SW], injectedNovaAisrSwitchPkgs)
        saved[STATE_SDR_REF]?.let {
            sdr2HdrControllerRef = WeakReference(it)
        }
        saved[STATE_NOVA_REF]?.let {
            novaWhiteListRef = WeakReference(it)
        }
        // Safe to run immediately during Hot Reload because system_server services are already running.
        applyCurrentStateNow(bypassCooldown = true)
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        restoreSdr2HdrStock()
        restoreNovaStock(restoreMemc = true, restoreAisr = true)
        systemClassLoader = null
    }

    private fun addStrings(value: Any?, target: MutableSet<String>) {
        val list = value as? Collection<*> ?: return
        for (item in list) {
            if (item is String) {
                target.add(item)
            }
        }
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        if (prefs == null) {
            enabled = false
            unlockSdr2Hdr = true
            unlockNovaMemc = true
            unlockNovaAisr = true
            ignoreDanmaku = false
            return
        }
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        unlockSdr2Hdr = runCatching {
            prefs.getBoolean(HookPreferences.KEY_VDE_UNLOCK_SDR2HDR, true)
        }.getOrDefault(true)
        unlockNovaMemc = runCatching {
            prefs.getBoolean(HookPreferences.KEY_VDE_UNLOCK_NOVA_MEMC, true)
        }.getOrDefault(true)
        unlockNovaAisr = runCatching {
            prefs.getBoolean(HookPreferences.KEY_VDE_UNLOCK_NOVA_AISR, true)
        }.getOrDefault(true)
        ignoreDanmaku = runCatching {
            prefs.getBoolean(HookPreferences.KEY_VDE_IGNORE_DANMAKU, false)
        }.getOrDefault(false)
    }

    private fun applyCurrentStateNow(bypassCooldown: Boolean) {
        if (cleanedUp) return
        if (enabled && unlockSdr2Hdr) {
            findSdr2HdrController()?.let { syncSdr2HdrApps(it, forceSave = false, bypassCooldown = bypassCooldown) }
        } else {
            restoreSdr2HdrStock()
        }

        if (enabled && (unlockNovaMemc || unlockNovaAisr)) {
            if (!unlockNovaMemc || !unlockNovaAisr) {
                restoreNovaStock(
                    restoreMemc = !unlockNovaMemc,
                    restoreAisr = !unlockNovaAisr,
                )
            }
            findNovaWhiteList()?.let { syncNovaApps(it, bypassCooldown = bypassCooldown) }
        } else {
            restoreNovaStock(restoreMemc = true, restoreAisr = true)
        }
    }

    private fun hookSdr2HdrSw(classLoader: ClassLoader): Int {
        var count = 0
        runCatching {
            val sdrCls = Class.forName(CLS_SDR2HDR_SW, false, classLoader)

            findMethod(sdrCls, "parserAppInfo")?.let { parserMethod ->
                module.hook(parserMethod)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val result = chain.proceed()
                        val self = chain.thisObject
                        if (self != null) {
                            sdr2HdrControllerRef = WeakReference(self)
                            if (!cleanedUp && enabled && unlockSdr2Hdr) {
                                syncSdr2HdrApps(self, forceSave = true, bypassCooldown = true)
                            }
                        }
                        result
                    }
                count++
            }

            findMethod(sdrCls, "getSupportAppList")?.let { getListMethod ->
                module.hook(getListMethod)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val self = chain.thisObject
                        if (self != null && self.javaClass.name.endsWith("Sdr2HdrSwDisplayEnhanceController")) {
                            sdr2HdrControllerRef = WeakReference(self)
                            if (!cleanedUp && enabled && unlockSdr2Hdr) {
                                syncSdr2HdrApps(self, forceSave = false, bypassCooldown = false)
                            }
                        }
                        chain.proceed()
                    }
                count++
            }

            findMethod(sdrCls, "setPackageSettingState", String::class.java, Int::class.javaPrimitiveType!!)?.let { setPkg ->
                module.hook(setPkg)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val self = chain.thisObject
                        val pkg = chain.args.getOrNull(0) as? String
                        if (self != null && !pkg.isNullOrEmpty()) {
                            sdr2HdrControllerRef = WeakReference(self)
                            if (!cleanedUp && enabled && unlockSdr2Hdr) {
                                ensureSdr2HdrEntry(self, pkg)
                            }
                        }
                        chain.proceed()
                    }
                count++
            }
        }.onFailure { err ->
            module.log(Log.INFO, TAG, "Skip Sdr2HdrSwDisplayEnhanceController hooks: ${err.message}")
        }
        return count
    }

    private fun hookNovaWhiteList(classLoader: ClassLoader): Int {
        var count = 0
        runCatching {
            val wlCls = Class.forName(CLS_NOVA_WHITELIST, false, classLoader)

            findMethod(wlCls, "loadXmlResource", String::class.java)?.let { loadMethod ->
                module.hook(loadMethod)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val result = chain.proceed()
                        val self = chain.thisObject
                        if (self != null) {
                            novaWhiteListRef = WeakReference(self)
                            if (!cleanedUp && enabled && (unlockNovaMemc || unlockNovaAisr)) {
                                syncNovaApps(self, bypassCooldown = true)
                            }
                        }
                        result
                    }
                count++
            }

            findMethod(wlCls, "getSupportPkgList", Int::class.javaPrimitiveType!!)?.let { getSupportMethod ->
                module.hook(getSupportMethod)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val self = chain.thisObject
                        val type = chain.args.getOrNull(0) as? Int
                        if (self != null && type != null) {
                            novaWhiteListRef = WeakReference(self)
                            val shouldSync = (type == TYPE_MEMC && unlockNovaMemc) ||
                                (type == TYPE_AISR && unlockNovaAisr)
                            if (!cleanedUp && enabled && shouldSync) {
                                syncNovaApps(self, bypassCooldown = false)
                            }
                        }
                        chain.proceed()
                    }
                count++
            }

            findMethod(wlCls, "getAppSwitchList", Int::class.javaPrimitiveType!!)?.let { getSwitchMethod ->
                module.hook(getSwitchMethod)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val self = chain.thisObject
                        val type = chain.args.getOrNull(0) as? Int
                        if (self != null && type != null) {
                            novaWhiteListRef = WeakReference(self)
                            val shouldSync = (type == TYPE_MEMC && unlockNovaMemc) ||
                                (type == TYPE_AISR && unlockNovaAisr)
                            if (!cleanedUp && enabled && shouldSync) {
                                syncNovaApps(self, bypassCooldown = false)
                            }
                        }
                        chain.proceed()
                    }
                count++
            }
        }.onFailure { err ->
            module.log(Log.INFO, TAG, "Skip DisplayEnhanceNovaWhiteList hooks: ${err.message}")
        }
        return count
    }

    private fun hookDanmakuGate(classLoader: ClassLoader): Int {
        var count = 0
        for (clsName in NOVA_CONTROLLER_CLASSES) {
            runCatching {
                val ctrlCls = Class.forName(clsName, false, classLoader)
                findMethod(ctrlCls, "notifyDanmaku", Boolean::class.javaPrimitiveType!!, String::class.java)?.let { m ->
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (!cleanedUp && enabled && ignoreDanmaku && chain.args.getOrNull(0) == true) {
                                return@intercept chain.proceed(arrayOf(false, chain.args.getOrNull(1)))
                            }
                            chain.proceed()
                        }
                    count++
                }
            }.onFailure { err ->
                module.log(Log.INFO, TAG, "Skip $clsName.notifyDanmaku hook: ${err.message}")
            }
        }
        return count
    }

    private fun findSdr2HdrController(): Any? {
        sdr2HdrControllerRef?.get()?.let { return it }
        val cl = systemClassLoader ?: return null
        return runCatching {
            val cls = Class.forName(CLS_SDR2HDR_SW, false, cl)
            val field = findField(cls, "mSdr2HdrSwController") ?: return null
            val instance = field.get(null) ?: return null
            sdr2HdrControllerRef = WeakReference(instance)
            instance
        }.getOrNull()
    }

    private fun findNovaWhiteList(): Any? {
        novaWhiteListRef?.get()?.let { return it }
        val cl = systemClassLoader ?: return null
        return runCatching {
            val cls = Class.forName(CLS_NOVA_WHITELIST, false, cl)
            val field = findField(cls, "sDisplayEnhanceNovaWhiteList") ?: return null
            val instance = field.get(null) ?: return null
            novaWhiteListRef = WeakReference(instance)
            instance
        }.getOrNull()
    }

    @Suppress("UNCHECKED_CAST")
    private fun ensureSdr2HdrEntry(controller: Any, pkg: String) {
        runCatching {
            val cls = controller.javaClass
            val mapField = findField(cls, "mPackageSdr2HdrSwMap") ?: return
            val listField = findField(cls, "mAppPackageList") ?: return
            val lockField = findField(cls, "mAppSwitchLock") ?: return

            val lock = lockField.get(controller) ?: return
            val pkgMap = mapField.get(controller) as? MutableMap<String, Any> ?: return
            val pkgList = listField.get(controller) as? MutableList<String> ?: return
            val infoCls = Class.forName(
                "$CLS_SDR2HDR_SW\$PackageSdr2HdrSwInfo",
                false,
                cls.classLoader,
            )

            synchronized(lock) {
                if (!pkgMap.containsKey(pkg)) {
                    val info = createPackageSdr2HdrSwInfo(infoCls, controller) ?: return
                    pkgMap[pkg] = info
                    injectedSdr2HdrMapPkgs.add(pkg)
                }
                if (!pkgList.contains(pkg)) {
                    pkgList.add(pkg)
                    injectedSdr2HdrListPkgs.add(pkg)
                }
            }
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "ensureSdr2HdrEntry failed: ${err.message}")
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun syncSdr2HdrApps(controller: Any, forceSave: Boolean, bypassCooldown: Boolean) {
        val nowMs = SystemClock.elapsedRealtime()
        if (!bypassCooldown && !forceSave && lastSdrSyncElapsedMs > 0L && nowMs - lastSdrSyncElapsedMs < SYNC_COOLDOWN_MS) {
            return
        }
        lastSdrSyncElapsedMs = nowMs

        runCatching {
            val cls = controller.javaClass
            val ctxField = findField(cls, "mContext") ?: return
            val mapField = findField(cls, "mPackageSdr2HdrSwMap") ?: return
            val listField = findField(cls, "mAppPackageList") ?: return
            val switchField = findField(cls, "mAppSwitch") ?: return
            val lockField = findField(cls, "mAppSwitchLock") ?: return

            val ctx = ctxField.get(controller) as? Context ?: return
            val lock = lockField.get(controller) ?: return
            val pkgMap = mapField.get(controller) as? MutableMap<String, Any> ?: return
            val pkgList = listField.get(controller) as? MutableList<String> ?: return
            val appSwitch = switchField.get(controller) as? MutableMap<String, Int> ?: return

            var savedJson = JSONObject()
            val readToken = Binder.clearCallingIdentity()
            try {
                val raw = Settings.System.getString(ctx.contentResolver, KEY_SDR2HDR_APPS)
                if (!raw.isNullOrEmpty()) {
                    savedJson = runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
                }
            } finally {
                Binder.restoreCallingIdentity(readToken)
            }

            val candidates = queryCandidateUserApps(ctx)
            val infoCls = Class.forName(
                "$CLS_SDR2HDR_SW\$PackageSdr2HdrSwInfo",
                false,
                cls.classLoader,
            )
            var changed = false

            synchronized(lock) {
                for (pkg in candidates) {
                    if (!pkgMap.containsKey(pkg)) {
                        val info = createPackageSdr2HdrSwInfo(infoCls, controller) ?: continue
                        pkgMap[pkg] = info
                        injectedSdr2HdrMapPkgs.add(pkg)
                    }
                    if (!pkgList.contains(pkg)) {
                        pkgList.add(pkg)
                        injectedSdr2HdrListPkgs.add(pkg)
                    }
                    if (!appSwitch.containsKey(pkg)) {
                        val state = if (savedJson.has(pkg)) savedJson.optInt(pkg, 0) else 0
                        appSwitch[pkg] = state
                        injectedSdr2HdrSwitchPkgs.add(pkg)
                        changed = true
                    }
                }
            }

            if (changed || forceSave) {
                val saveToken = Binder.clearCallingIdentity()
                try {
                    val putMethod = findMethod(cls, "putAppSwitchSetting")
                    if (putMethod != null) {
                        putMethod.invoke(controller)
                    } else {
                        val json = synchronized(lock) { JSONObject(appSwitch).toString() }
                        Settings.System.putString(ctx.contentResolver, KEY_SDR2HDR_APPS, json)
                    }
                } finally {
                    Binder.restoreCallingIdentity(saveToken)
                }
            }
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "syncSdr2HdrApps failed: ${err.message}")
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun restoreSdr2HdrStock() {
        if (injectedSdr2HdrMapPkgs.isEmpty() &&
            injectedSdr2HdrListPkgs.isEmpty() &&
            injectedSdr2HdrSwitchPkgs.isEmpty()
        ) {
            return
        }
        val controller = findSdr2HdrController() ?: run {
            injectedSdr2HdrMapPkgs.clear()
            injectedSdr2HdrListPkgs.clear()
            injectedSdr2HdrSwitchPkgs.clear()
            return
        }
        var restoredOk = false
        runCatching {
            val cls = controller.javaClass
            val mapField = findField(cls, "mPackageSdr2HdrSwMap")
            val listField = findField(cls, "mAppPackageList")
            val switchField = findField(cls, "mAppSwitch")
            val lockField = findField(cls, "mAppSwitchLock") ?: return

            val lock = lockField.get(controller) ?: return
            val pkgMap = mapField?.get(controller) as? MutableMap<String, Any>
            val pkgList = listField?.get(controller) as? MutableList<String>
            val appSwitch = switchField?.get(controller) as? MutableMap<String, Int>

            synchronized(lock) {
                if (pkgMap != null) {
                    injectedSdr2HdrMapPkgs.forEach { pkgMap.remove(it) }
                }
                if (pkgList != null) {
                    pkgList.removeAll(injectedSdr2HdrListPkgs)
                }
                if (appSwitch != null) {
                    injectedSdr2HdrSwitchPkgs.forEach { appSwitch.remove(it) }
                }
            }
            restoredOk = true
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "restoreSdr2HdrStock failed: ${err.message}")
        }
        if (restoredOk) {
            injectedSdr2HdrMapPkgs.clear()
            injectedSdr2HdrListPkgs.clear()
            injectedSdr2HdrSwitchPkgs.clear()
        }
    }

    private fun loadSeenSet(ctx: Context, featureKey: String, legacyRaw: String?): LinkedHashSet<String> {
        val result = LinkedHashSet<String>()
        val raw = Settings.System.getString(ctx.contentResolver, featureKey) ?: legacyRaw
        if (!raw.isNullOrEmpty()) {
            raw.split(',').forEach { entry ->
                val trimmed = entry.trim()
                if (trimmed.isNotEmpty()) {
                    result.add(trimmed)
                }
            }
        }
        return result
    }

    @Suppress("UNCHECKED_CAST")
    private fun syncNovaApps(whiteList: Any, bypassCooldown: Boolean) {
        val nowMs = SystemClock.elapsedRealtime()
        if (!bypassCooldown && lastNovaSyncElapsedMs > 0L && nowMs - lastNovaSyncElapsedMs < SYNC_COOLDOWN_MS) {
            return
        }
        lastNovaSyncElapsedMs = nowMs

        runCatching {
            val cls = whiteList.javaClass
            val ctxField = findField(cls, "mContext") ?: return
            val lockField = findField(cls, "mSupportPkgLock") ?: return
            val pkgMapField = findField(cls, "mPackageWhiteListMap") ?: return

            val ctx = ctxField.get(whiteList) as? Context ?: return
            val lock = lockField.get(whiteList) ?: return
            val pkgMap = pkgMapField.get(whiteList) as? MutableMap<String, Any> ?: return
            val supportMemc = findField(cls, "mSupportMemcPkgList")?.get(whiteList) as? MutableList<String>
            val memcSwitch = findField(cls, "mMemcAppSwitch")?.get(whiteList) as? MutableMap<String, Int>
            val memcOff = findField(cls, "mMemcAppSwitchOffList")?.get(whiteList) as? MutableList<String>
            val supportAisr = findField(cls, "mSupportAisrPkgList")?.get(whiteList) as? MutableList<String>
            val aisrSwitch = findField(cls, "mAisrAppSwitch")?.get(whiteList) as? MutableMap<String, Int>
            val aisrOff = findField(cls, "mAisrAppSwitchOffList")?.get(whiteList) as? MutableList<String>

            val canMemc = unlockNovaMemc && supportMemc != null && memcSwitch != null && memcOff != null
            val canAisr = unlockNovaAisr && supportAisr != null && aisrSwitch != null && aisrOff != null
            if (!canMemc && !canAisr) return

            val memcSeen: LinkedHashSet<String>
            val aisrSeen: LinkedHashSet<String>
            val readToken = Binder.clearCallingIdentity()
            try {
                val legacyRaw = Settings.System.getString(ctx.contentResolver, KEY_NOVA_SEEN_LEGACY)
                memcSeen = loadSeenSet(ctx, KEY_NOVA_SEEN_MEMC, legacyRaw)
                aisrSeen = loadSeenSet(ctx, KEY_NOVA_SEEN_AISR, legacyRaw)
            } finally {
                Binder.restoreCallingIdentity(readToken)
            }

            val candidates = queryCandidateUserApps(ctx)
            var memcSupportChanged = false
            var memcOffChanged = false
            var aisrOffChanged = false
            var memcSeenChanged = false
            var aisrSeenChanged = false
            var memcOffSnapshot: ArrayList<String>? = null
            var aisrOffSnapshot: ArrayList<String>? = null
            var supportMemcSnapshot: ArrayList<String>? = null
            var memcSeenSnapshot: String? = null
            var aisrSeenSnapshot: String? = null

            synchronized(lock) {
                val existingSample = pkgMap.values.firstOrNull()
                val canInsertNestedMap = existingSample == null || existingSample is Map<*, *>
                if (!canInsertNestedMap) {
                    module.log(
                        Log.WARN,
                        TAG,
                        "Skip Nova sync: unexpected mPackageWhiteListMap value type ${existingSample?.javaClass?.name}",
                    )
                    return
                }

                for (pkg in candidates) {
                    if (!pkgMap.containsKey(pkg)) {
                        pkgMap[pkg] = HashMap<String, Any>()
                        injectedNovaMapPkgs.add(pkg)
                    }

                    if (unlockNovaMemc && supportMemc != null && memcSwitch != null && memcOff != null) {
                        val isNewMemc = !memcSeen.contains(pkg)
                        if (!supportMemc.contains(pkg)) {
                            supportMemc.add(pkg)
                            injectedNovaMemcSupportPkgs.add(pkg)
                            memcSupportChanged = true
                        }
                        if (!memcSwitch.containsKey(pkg)) {
                            if (isNewMemc && !memcOff.contains(pkg)) {
                                memcOff.add(pkg)
                                memcOffChanged = true
                            }
                            memcSwitch[pkg] = if (memcOff.contains(pkg)) 0 else 1
                            injectedNovaMemcSwitchPkgs.add(pkg)
                        }
                        if (isNewMemc) {
                            memcSeen.add(pkg)
                            memcSeenChanged = true
                        }
                    }

                    if (unlockNovaAisr && supportAisr != null && aisrSwitch != null && aisrOff != null) {
                        val isNewAisr = !aisrSeen.contains(pkg)
                        if (!supportAisr.contains(pkg)) {
                            supportAisr.add(pkg)
                            injectedNovaAisrSupportPkgs.add(pkg)
                        }
                        if (!aisrSwitch.containsKey(pkg)) {
                            if (isNewAisr && !aisrOff.contains(pkg)) {
                                aisrOff.add(pkg)
                                aisrOffChanged = true
                            }
                            aisrSwitch[pkg] = if (aisrOff.contains(pkg)) 0 else 1
                            injectedNovaAisrSwitchPkgs.add(pkg)
                        }
                        if (isNewAisr) {
                            aisrSeen.add(pkg)
                            aisrSeenChanged = true
                        }
                    }
                }

                if (memcOffChanged && memcOff != null) memcOffSnapshot = ArrayList(memcOff)
                if (aisrOffChanged && aisrOff != null) aisrOffSnapshot = ArrayList(aisrOff)
                if (memcSupportChanged && supportMemc != null) supportMemcSnapshot = ArrayList(supportMemc)
                if (memcSeenChanged) memcSeenSnapshot = memcSeen.joinToString(",")
                if (aisrSeenChanged) aisrSeenSnapshot = aisrSeen.joinToString(",")
            }

            if (memcOffSnapshot == null &&
                aisrOffSnapshot == null &&
                supportMemcSnapshot == null &&
                memcSeenSnapshot == null &&
                aisrSeenSnapshot == null
            ) {
                return
            }

            val writeToken = Binder.clearCallingIdentity()
            try {
                val putSwitch = findPutAppSwitchMethod(cls)
                var memcOffPersisted = memcOffSnapshot == null
                var aisrOffPersisted = aisrOffSnapshot == null
                memcOffSnapshot?.let { snapshot ->
                    if (putSwitch != null) {
                        memcOffPersisted = runCatching {
                            putSwitch.invoke(whiteList, TYPE_MEMC, snapshot)
                            true
                        }.getOrDefault(false)
                    }
                }
                aisrOffSnapshot?.let { snapshot ->
                    if (putSwitch != null) {
                        aisrOffPersisted = runCatching {
                            putSwitch.invoke(whiteList, TYPE_AISR, snapshot)
                            true
                        }.getOrDefault(false)
                    }
                }
                supportMemcSnapshot?.let { snapshot ->
                    val putSupport = findPutSupportListMethod(cls)
                    if (putSupport != null) {
                        putSupport.invoke(whiteList, snapshot, KEY_MEMC_SUPPORT)
                    } else {
                        Settings.System.putString(
                            ctx.contentResolver,
                            KEY_MEMC_SUPPORT,
                            snapshot.joinToString(","),
                        )
                    }
                }
                // Only record newly-seen packages after their default-OFF switch state actually persisted
                // so a missing/incompatible putAppSwitchSetting never causes apps to silently flip ON.
                if (memcOffPersisted) {
                    memcSeenSnapshot?.let {
                        Settings.System.putString(ctx.contentResolver, KEY_NOVA_SEEN_MEMC, it)
                    }
                }
                if (aisrOffPersisted) {
                    aisrSeenSnapshot?.let {
                        Settings.System.putString(ctx.contentResolver, KEY_NOVA_SEEN_AISR, it)
                    }
                }
            } finally {
                Binder.restoreCallingIdentity(writeToken)
            }
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "syncNovaApps failed: ${err.message}")
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun restoreNovaStock(restoreMemc: Boolean, restoreAisr: Boolean) {
        val hasMemc = restoreMemc &&
            (injectedNovaMemcSupportPkgs.isNotEmpty() || injectedNovaMemcSwitchPkgs.isNotEmpty())
        val hasAisr = restoreAisr &&
            (injectedNovaAisrSupportPkgs.isNotEmpty() || injectedNovaAisrSwitchPkgs.isNotEmpty())
        val hasMap = restoreMemc && restoreAisr && injectedNovaMapPkgs.isNotEmpty()
        if (!hasMemc && !hasAisr && !hasMap) return

        val whiteList = findNovaWhiteList() ?: run {
            if (restoreMemc) {
                injectedNovaMemcSupportPkgs.clear()
                injectedNovaMemcSwitchPkgs.clear()
            }
            if (restoreAisr) {
                injectedNovaAisrSupportPkgs.clear()
                injectedNovaAisrSwitchPkgs.clear()
            }
            if (restoreMemc && restoreAisr) injectedNovaMapPkgs.clear()
            return
        }

        var memcSnapshotToSave: ArrayList<String>? = null
        var ctxRef: Context? = null
        val cls = whiteList.javaClass

        var restoredOk = false
        runCatching {
            val ctxField = findField(cls, "mContext")
            val lockField = findField(cls, "mSupportPkgLock") ?: return
            val pkgMapField = findField(cls, "mPackageWhiteListMap")
            val supportMemcField = findField(cls, "mSupportMemcPkgList")
            val supportAisrField = findField(cls, "mSupportAisrPkgList")
            val memcSwitchField = findField(cls, "mMemcAppSwitch")
            val aisrSwitchField = findField(cls, "mAisrAppSwitch")

            ctxRef = ctxField?.get(whiteList) as? Context
            val lock = lockField.get(whiteList) ?: return
            val pkgMap = pkgMapField?.get(whiteList) as? MutableMap<String, Any>
            val supportMemc = supportMemcField?.get(whiteList) as? MutableList<String>
            val supportAisr = supportAisrField?.get(whiteList) as? MutableList<String>
            val memcSwitch = memcSwitchField?.get(whiteList) as? MutableMap<String, Int>
            val aisrSwitch = aisrSwitchField?.get(whiteList) as? MutableMap<String, Int>

            synchronized(lock) {
                if (hasMemc) {
                    if (supportMemc != null && supportMemc.removeAll(injectedNovaMemcSupportPkgs)) {
                        memcSnapshotToSave = ArrayList(supportMemc)
                    }
                    if (memcSwitch != null) {
                        injectedNovaMemcSwitchPkgs.forEach { memcSwitch.remove(it) }
                    }
                }
                if (hasAisr) {
                    if (supportAisr != null) {
                        supportAisr.removeAll(injectedNovaAisrSupportPkgs)
                    }
                    if (aisrSwitch != null) {
                        injectedNovaAisrSwitchPkgs.forEach { aisrSwitch.remove(it) }
                    }
                }
                if (pkgMap != null) {
                    val keepSet = HashSet<String>()
                    if (!restoreMemc) {
                        keepSet.addAll(injectedNovaMemcSupportPkgs)
                        keepSet.addAll(injectedNovaMemcSwitchPkgs)
                    }
                    if (!restoreAisr) {
                        keepSet.addAll(injectedNovaAisrSupportPkgs)
                        keepSet.addAll(injectedNovaAisrSwitchPkgs)
                    }
                    injectedNovaMapPkgs.forEach { pkg ->
                        if (pkg !in keepSet) {
                            pkgMap.remove(pkg)
                        }
                    }
                }
            }
            restoredOk = true
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "restoreNovaStock failed: ${err.message}")
        }

        val snapshot = memcSnapshotToSave
        val ctx = ctxRef
        if (snapshot != null && ctx != null) {
            runCatching {
                val writeToken = Binder.clearCallingIdentity()
                try {
                    val putSupport = findPutSupportListMethod(cls)
                    if (putSupport != null) {
                        putSupport.invoke(whiteList, snapshot, KEY_MEMC_SUPPORT)
                    } else {
                        Settings.System.putString(
                            ctx.contentResolver,
                            KEY_MEMC_SUPPORT,
                            snapshot.joinToString(","),
                        )
                    }
                } finally {
                    Binder.restoreCallingIdentity(writeToken)
                }
            }.onFailure { err ->
                module.log(Log.WARN, TAG, "restoreNovaStock write failed: ${err.message}")
            }
        }

        if (restoredOk) {
            if (restoreMemc) {
                injectedNovaMemcSupportPkgs.clear()
                injectedNovaMemcSwitchPkgs.clear()
            }
            if (restoreAisr) {
                injectedNovaAisrSupportPkgs.clear()
                injectedNovaAisrSwitchPkgs.clear()
            }
            if (restoreMemc && restoreAisr) {
                injectedNovaMapPkgs.clear()
            } else {
                val keep = HashSet<String>()
                keep.addAll(injectedNovaMemcSupportPkgs)
                keep.addAll(injectedNovaMemcSwitchPkgs)
                keep.addAll(injectedNovaAisrSupportPkgs)
                keep.addAll(injectedNovaAisrSwitchPkgs)
                injectedNovaMapPkgs.retainAll(keep)
            }
        }
    }

    private fun queryCandidateUserApps(ctx: Context): List<String> {
        val result = LinkedHashSet<String>()
        val token = Binder.clearCallingIdentity()
        try {
            val pm: PackageManager = ctx.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = pm.queryIntentActivities(intent, 0)
            for (ri in resolved) {
                val ai = ri?.activityInfo?.applicationInfo ?: continue
                if ((ai.flags and ApplicationInfo.FLAG_SYSTEM) == 0 && !ai.packageName.isNullOrEmpty()) {
                    result.add(ai.packageName)
                }
            }
        } catch (t: Throwable) {
            module.log(Log.WARN, TAG, "queryCandidateUserApps failed: ${t.message}")
        } finally {
            Binder.restoreCallingIdentity(token)
        }
        return ArrayList(result)
    }

    private fun createPackageSdr2HdrSwInfo(infoCls: Class<*>, controller: Any): Any? {
        val instance = infoCls.declaredConstructors.firstNotNullOfOrNull { ctor: Constructor<*> ->
            runCatching {
                ctor.isAccessible = true
                val params = ctor.parameterTypes
                when {
                    params.isEmpty() -> ctor.newInstance()
                    params.size == 1 && params[0].isInstance(controller) -> ctor.newInstance(controller)
                    params.size == 2 && params[0].isInstance(controller) && !params[1].isPrimitive ->
                        ctor.newInstance(controller, null)
                    else -> null
                }
            }.getOrNull()
        } ?: return null

        return runCatching {
            findField(infoCls, "colorMode")?.setInt(instance, DEFAULT_VIDEO_COLOR_MODE)
            findField(infoCls, "colorModeConfig")?.setBoolean(instance, true)
            instance
        }.getOrNull()
    }

    private fun findPutAppSwitchMethod(cls: Class<*>): Method? {
        var cur: Class<*>? = cls
        while (cur != null && cur != Any::class.java) {
            val match = cur.declaredMethods.firstOrNull { m ->
                m.name == "putAppSwitchSetting" &&
                    m.parameterCount == 2 &&
                    m.parameterTypes[0] == Int::class.javaPrimitiveType &&
                    m.parameterTypes[1].isAssignableFrom(ArrayList::class.java)
            }
            if (match != null) return match.apply { isAccessible = true }
            cur = cur.superclass
        }
        return null
    }

    private fun findPutSupportListMethod(cls: Class<*>): Method? {
        var cur: Class<*>? = cls
        while (cur != null && cur != Any::class.java) {
            val match = cur.declaredMethods.firstOrNull { m ->
                m.name == "putAppSupportList" &&
                    m.parameterCount == 2 &&
                    m.parameterTypes[0].isAssignableFrom(ArrayList::class.java) &&
                    m.parameterTypes[1] == String::class.java
            }
            if (match != null) return match.apply { isAccessible = true }
            cur = cur.superclass
        }
        return null
    }

    private fun findField(cls: Class<*>, name: String): Field? {
        var cur: Class<*>? = cls
        while (cur != null && cur != Any::class.java) {
            try {
                return cur.getDeclaredField(name).apply { isAccessible = true }
            } catch (_: NoSuchFieldException) {
                cur = cur.superclass
            }
        }
        return null
    }

    private fun findMethod(cls: Class<*>, name: String, vararg params: Class<*>): Method? {
        var cur: Class<*>? = cls
        while (cur != null && cur != Any::class.java) {
            try {
                return cur.getDeclaredMethod(name, *params).apply { isAccessible = true }
            } catch (_: NoSuchMethodException) {
                cur = cur.superclass
            }
        }
        return null
    }

    companion object {
        private const val TAG = "OriginHooks/VideoDisplayEnhance"
        private const val CLS_SDR2HDR_SW =
            "com.android.server.display.color.displayenhance.Sdr2HdrSwDisplayEnhanceController"
        private const val CLS_NOVA_WHITELIST =
            "com.android.server.display.color.displayenhance.DisplayEnhanceNovaWhiteList"
        private val NOVA_CONTROLLER_CLASSES = arrayOf(
            "com.android.server.display.color.displayenhance.NovaUsecaseControllerV3",
            "com.android.server.display.color.displayenhance.NovaUsecaseControllerV2",
            "com.android.server.display.color.displayenhance.NovaUsecaseControllerV1",
        )

        private const val TYPE_MEMC = 0
        private const val TYPE_AISR = 8
        private const val DEFAULT_VIDEO_COLOR_MODE = 259
        private const val SYNC_COOLDOWN_MS = 5_000L

        private const val KEY_SDR2HDR_APPS = "sdr2hdr_software_apps_switch_setting"
        private const val KEY_MEMC_SUPPORT = "memc_apps_support_list"
        private const val KEY_NOVA_SEEN_LEGACY = "originhooks_vde_nova_seen"
        private const val KEY_NOVA_SEEN_MEMC = "originhooks_vde_nova_seen_memc"
        private const val KEY_NOVA_SEEN_AISR = "originhooks_vde_nova_seen_aisr"

        private val SUB_KEYS = setOf(
            HookPreferences.KEY_VDE_UNLOCK_SDR2HDR,
            HookPreferences.KEY_VDE_UNLOCK_NOVA_MEMC,
            HookPreferences.KEY_VDE_UNLOCK_NOVA_AISR,
            HookPreferences.KEY_VDE_IGNORE_DANMAKU,
        )

        private const val STATE_SDR_MAP = "vde_sdr_map"
        private const val STATE_SDR_LIST = "vde_sdr_list"
        private const val STATE_SDR_SWITCH = "vde_sdr_switch"
        private const val STATE_NOVA_MAP = "vde_nova_map"
        private const val STATE_NOVA_MEMC_SUP = "vde_nova_memc_sup"
        private const val STATE_NOVA_MEMC_SW = "vde_nova_memc_sw"
        private const val STATE_NOVA_AISR_SUP = "vde_nova_aisr_sup"
        private const val STATE_NOVA_AISR_SW = "vde_nova_aisr_sw"
        private const val STATE_SDR_REF = "vde_sdr_ref"
        private const val STATE_NOVA_REF = "vde_nova_ref"
    }
}
