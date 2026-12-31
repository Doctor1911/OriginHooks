package com.originhooks.app.xposed.handlers

import android.app.Service
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import org.luckypray.dexkit.DexKitBridge
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.WeakHashMap

/**
 * Removes intrusive low-battery restrictions across 5 independently configurable Vivo / OriginOS targets
 * while keeping real thermal & 0%-shutdown safety guards intact:
 *
 * 1. Camera (`com.android.camera`): skips low-battery forced-exit countdown dialog
 *    (`DefaultUICtlHandler.doLimitBatteryFinish` + `ExitCameraStrategyImpl` DexKit fallback),
 *    keeps `ShutterButton` enabled, and unlocks low-battery Flash / Aura Light (`FeatureConfig`,
 *    `MenuStateWrapper_Flash`, `FlashPresenter`).
 * 2. System Flashlight & Control Center (`com.vivo.daemonService`, `com.vivo.systemuiplugin`):
 *    prevents auto-shutoff on low-power/super-power-save and clears `VivoLowerPowerModeControllerImpl.isLowBattery`.
 * 3. Origin Workbench / Nano Window (`com.android.systemui`, `com.bbk.launcher2`):
 *    prevents `VivoMultiTaskPolicyManager` from stopping nano-window apps below 20% battery
 *    while preserving temperature & memory limits.
 * 4. Always-On Display / NightPearl (`com.vivo.daemonService`):
 *    keeps AOD enabled below 10% battery via dynamic DexKit hooks on `DeviceUtils.isLowBattery`
 *    and NightPearl low-battery shutoff callback (reason 15), preserving real displayed battery %.
 * 5. SystemUI Low-Battery Dialog & Sound (`com.android.systemui`):
 *    suppresses `PowerWarningsManager` low-battery dialog/notification/sound and `LowPowerIsland`
 *    while keeping critical 0% shutdown countdown (`showShutDownOrLastModeDialog`) untouched.
 *
 * Compatible with OriginOS 5 (API 35), OriginOS 6 (API 36), and OriginOS 7 (API 37).
 */
class LowBatteryUnlockHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    @Volatile
    private var cleanedUp = false

    @Volatile
    private var masterEnabled = false

    @Volatile
    private var cameraEnabled = true

    @Volatile
    private var flashlightEnabled = true

    @Volatile
    private var workbenchEnabled = true

    @Volatile
    private var aodEnabled = true

    @Volatile
    private var sysUiDialogEnabled = true

    private val lock = Any()
    private val hookedPluginClassLoaders = WeakHashMap<ClassLoader, Boolean>()
    private val trackedPolicyManagers = WeakHashMap<Any, Boolean>()

    @Volatile
    private var batteryPercentField: Field? = null

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        val masterKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_LOW_BATTERY_UNLOCK)
        if (key != null && key != masterKey && !key.startsWith(KEY_PREFIX)) return
        reloadConfig()
        if (masterEnabled && workbenchEnabled) {
            refreshTrackedWorkbenchBattery()
        }
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        synchronized(lock) {
            hookedPluginClassLoaders.clear()
            trackedPolicyManagers.clear()
        }
        batteryPercentField = null
    }

    fun installCamera(cl: ClassLoader, appInfo: ApplicationInfo?) {
        cleanedUp = false
        reloadConfig()
        var hooked = 0
        hooked += hookCameraExitDialog(cl)
        hooked += hookCameraShutterLowBattery(cl)
        hooked += hookCameraFlashLowBattery(cl)
        hooked += hookCameraFeatureConfig(cl)
        hooked += hookCameraExitStrategyDexKit(cl, appInfo)
        module.log(Log.INFO, TAG, "Installed Camera low-battery hooks ($hooked, enabled=${masterEnabled && cameraEnabled})")
    }

    fun installSystemUi(cl: ClassLoader) {
        cleanedUp = false
        reloadConfig()
        var sysUiHooks = 0
        sysUiHooks += hookSystemUiPowerWarnings(cl)
        sysUiHooks += hookSystemUiLowPowerIsland(cl)
        val wbHooks = installWorkbenchInternal(cl)
        module.log(
            Log.INFO,
            TAG,
            "Installed SystemUI low-battery hooks (warnings=$sysUiHooks, workbench=$wbHooks, " +
                "dialog=${masterEnabled && sysUiDialogEnabled}, wb=${masterEnabled && workbenchEnabled})",
        )
    }

    fun installSystemUiPlugin(pluginCl: ClassLoader) {
        if (cleanedUp) return
        synchronized(lock) {
            if (hookedPluginClassLoaders[pluginCl] == true) return
            hookedPluginClassLoaders[pluginCl] = true
        }
        reloadConfig()
        var hooked = 0
        hooked += hookPluginFlashlightSps(pluginCl)
        hooked += hookPluginLowPowerController(pluginCl)
        if (hooked > 0) {
            module.log(
                Log.INFO,
                TAG,
                "Installed SystemUIPlugin low-battery hooks ($hooked, flashlight=${masterEnabled && flashlightEnabled})",
            )
        }
    }

    fun installLauncher(cl: ClassLoader) {
        cleanedUp = false
        reloadConfig()
        val wbHooks = installWorkbenchInternal(cl)
        if (wbHooks > 0) {
            module.log(
                Log.INFO,
                TAG,
                "Installed Launcher Workbench low-battery hooks ($wbHooks, enabled=${masterEnabled && workbenchEnabled})",
            )
        }
    }

    fun installDaemonService(cl: ClassLoader, appInfo: ApplicationInfo?) {
        cleanedUp = false
        reloadConfig()
        val flashHooks = hookDaemonFlashlightService(cl)
        val aodHooks = hookDaemonNightPearlAodDexKit(cl, appInfo)
        module.log(
            Log.INFO,
            TAG,
            "Installed DaemonService low-battery hooks (flash=$flashHooks, aod=$aodHooks, " +
                "flashOn=${masterEnabled && flashlightEnabled}, aodOn=${masterEnabled && aodEnabled})",
        )
    }

    private fun reloadConfig() {
        val prefs = prefsProvider() ?: return
        masterEnabled = prefs.getBoolean(
            HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_LOW_BATTERY_UNLOCK),
            false,
        )
        cameraEnabled = prefs.getBoolean(HookPreferences.KEY_LOW_BATT_CAMERA, true)
        flashlightEnabled = prefs.getBoolean(HookPreferences.KEY_LOW_BATT_FLASHLIGHT, true)
        workbenchEnabled = prefs.getBoolean(HookPreferences.KEY_LOW_BATT_WORKBENCH, true)
        aodEnabled = prefs.getBoolean(HookPreferences.KEY_LOW_BATT_AOD, true)
        sysUiDialogEnabled = prefs.getBoolean(HookPreferences.KEY_LOW_BATT_SYSUI_DIALOG, true)
    }

    // -------------------------------------------------------------------------
    // 1. Camera (com.android.camera)
    // -------------------------------------------------------------------------

    private fun hookCameraExitDialog(cl: ClassLoader): Int = runCatching {
        val cls = Class.forName(CAMERA_UI_CTL_CLASS, false, cl)
        var count = 0
        for (m in cls.declaredMethods) {
            if (m.name != "doLimitBatteryFinish") continue
            module.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (!cleanedUp && masterEnabled && cameraEnabled) {
                        return@intercept null
                    }
                    chain.proceed()
                }
            count++
        }
        count
    }.getOrDefault(0)

    private fun hookCameraShutterLowBattery(cl: ClassLoader): Int = runCatching {
        val cls = Class.forName(CAMERA_SHUTTER_CLASS, false, cl)
        var count = 0
        for (m in cls.declaredMethods) {
            if (m.name != "setIsLowBattery" || m.parameterTypes.size != 1) continue
            if (m.parameterTypes[0] != Boolean::class.javaPrimitiveType) continue
            module.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (!cleanedUp && masterEnabled && cameraEnabled && (chain.getArg(0) as? Boolean) == true) {
                        return@intercept chain.proceed(arrayOf(false))
                    }
                    chain.proceed()
                }
            count++
        }
        count
    }.getOrDefault(0)

    private fun hookCameraFlashLowBattery(cl: ClassLoader): Int {
        var count = 0
        val targets = listOf(
            CAMERA_FLASH_WRAPPER_CLASS to "isLowBatteryDisableV2",
            CAMERA_FLASH_PRESENTER_CLASS to "isLowBatteryDisableV1",
        )
        for ((className, methodName) in targets) {
            count += runCatching {
                val cls = Class.forName(className, false, cl)
                var local = 0
                for (m in cls.declaredMethods) {
                    if (m.name != methodName || m.parameterTypes.isNotEmpty()) continue
                    if (m.returnType != Boolean::class.javaPrimitiveType) continue
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (!cleanedUp && masterEnabled && cameraEnabled) {
                                return@intercept false
                            }
                            chain.proceed()
                        }
                    local++
                }
                local
            }.getOrDefault(0)
        }
        return count
    }

    private fun hookCameraFeatureConfig(cl: ClassLoader): Int = runCatching {
        val classesToHook = LinkedHashSet<Class<*>>()
        runCatching {
            val holder = Class.forName(CAMERA_FEATURE_CONFIG_CLASS, false, cl)
            val inst = holder.getDeclaredField("instance").apply { isAccessible = true }.get(null)
            var cur: Class<*>? = inst?.javaClass
            while (cur != null && cur != Any::class.java) {
                classesToHook.add(cur)
                cur = cur.superclass
            }
        }
        runCatching {
            classesToHook.add(Class.forName(CAMERA_FEATURE_CONFIG_COMMON_CLASS, false, cl))
        }
        val hookedMethods = HashSet<Method>()
        var count = 0
        for (cls in classesToHook) {
            for (m in cls.declaredMethods) {
                if (m.parameterTypes.isNotEmpty() || Modifier.isAbstract(m.modifiers)) continue
                if (!hookedMethods.add(m)) continue
                when (m.name) {
                    "getLowBatteryThreshold" -> if (m.returnType == Int::class.javaPrimitiveType) {
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (!cleanedUp && masterEnabled && cameraEnabled) return@intercept 0
                                chain.proceed()
                            }
                        count++
                    }
                    "isSupportLowBatteryFlash", "isSupportLowBatteryFlashV2" ->
                        if (m.returnType == Boolean::class.javaPrimitiveType) {
                            module.hook(m)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    if (!cleanedUp && masterEnabled && cameraEnabled) return@intercept false
                                    chain.proceed()
                                }
                            count++
                        }
                }
            }
        }
        count
    }.getOrDefault(0)

    private fun hookCameraExitStrategyDexKit(cl: ClassLoader, appInfo: ApplicationInfo?): Int {
        val apkPath = appInfo?.sourceDir ?: return 0
        return runCatching {
            System.loadLibrary("dexkit")
            DexKitBridge.create(apkPath).use { bridge ->
                val classes = bridge.findClass {
                    matcher {
                        usingStrings("ExitCameraStrategyImpl", " bl_low : ")
                    }
                }
                var count = 0
                for (cd in classes) {
                    val clazz = runCatching { Class.forName(cd.name, false, cl) }.getOrNull() ?: continue
                    for (m in clazz.declaredMethods) {
                        val pts = m.parameterTypes
                        if (pts.size != 6) continue
                        if (pts[2] != Double::class.javaPrimitiveType ||
                            pts[3] != Long::class.javaPrimitiveType ||
                            pts[4] != Int::class.javaPrimitiveType
                        ) {
                            continue
                        }
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (!cleanedUp && masterEnabled && cameraEnabled) {
                                    val battery = (chain.getArg(4) as? Int) ?: FULL_BATTERY_PCT
                                    if (battery < FULL_BATTERY_PCT) {
                                        return@intercept chain.proceed(
                                            arrayOf(
                                                chain.getArg(0),
                                                chain.getArg(1),
                                                chain.getArg(2),
                                                chain.getArg(3),
                                                FULL_BATTERY_PCT,
                                                chain.getArg(5),
                                            ),
                                        )
                                    }
                                }
                                chain.proceed()
                            }
                        count++
                    }
                }
                count
            }
        }.getOrDefault(0)
    }

    // -------------------------------------------------------------------------
    // 2. Flashlight & Control Center Low-Battery
    // -------------------------------------------------------------------------

    private fun hookDaemonFlashlightService(cl: ClassLoader): Int = runCatching {
        val cls = Class.forName(DAEMON_FLASHLIGHT_SERVICE_CLASS, false, cl)
        var count = 0
        for (m in cls.declaredMethods) {
            if (m.name != "onStartCommand" || m.parameterTypes.size != 3) continue
            module.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (!cleanedUp && masterEnabled && flashlightEnabled) {
                        val intent = chain.getArg(0) as? Intent
                        if (intent?.action == ACTION_SUPER_POWER_SAVE_SEND &&
                            intent.getStringExtra("sps_action") == "entered"
                        ) {
                            runCatching { (chain.thisObject as? Service)?.stopSelf() }
                            return@intercept Service.START_NOT_STICKY
                        }
                    }
                    chain.proceed()
                }
            count++
        }
        count
    }.getOrDefault(0)

    private fun hookPluginFlashlightSps(pluginCl: ClassLoader): Int = runCatching {
        val cls = Class.forName(PLUGIN_FLASHLIGHT_CONTROLLER_CLASS, false, pluginCl)
        var count = 0
        for (m in cls.declaredMethods) {
            if (m.name != "superPowerSaveChanged") continue
            module.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (!cleanedUp && masterEnabled && flashlightEnabled) {
                        return@intercept null
                    }
                    chain.proceed()
                }
            count++
        }
        count
    }.getOrDefault(0)

    private fun hookPluginLowPowerController(pluginCl: ClassLoader): Int = runCatching {
        val cls = Class.forName(PLUGIN_LOW_POWER_CONTROLLER_CLASS, false, pluginCl)
        var count = 0
        for (m in cls.declaredMethods) {
            if (m.name != "isLowBattery" || m.parameterTypes.isNotEmpty()) continue
            if (m.returnType != Boolean::class.javaPrimitiveType) continue
            module.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (!cleanedUp && masterEnabled && flashlightEnabled) {
                        return@intercept false
                    }
                    chain.proceed()
                }
            count++
        }
        count
    }.getOrDefault(0)

    // -------------------------------------------------------------------------
    // 3. Origin Workbench / Nano Window (< 20% app-stop prevention)
    // -------------------------------------------------------------------------

    private fun installWorkbenchInternal(cl: ClassLoader): Int {
        var count = 0
        val mgrCls = runCatching { Class.forName(WORKBENCH_POLICY_CLASS, false, cl) }.getOrNull() ?: return 0
        if (batteryPercentField == null) {
            batteryPercentField = runCatching {
                mgrCls.getDeclaredField("mBatteryPercent").apply { isAccessible = true }
            }.getOrNull()
        }

        // Hook PolicyReceiver.onReceive to skip low-battery update & snapshot stop while keeping thermal/camera events
        count += runCatching {
            val receiverCls = Class.forName(WORKBENCH_POLICY_RECEIVER_CLASS, false, cl)
            val outerField = receiverCls.declaredFields.firstOrNull { it.type == mgrCls }?.apply {
                isAccessible = true
            }
            var local = 0
            for (m in receiverCls.declaredMethods) {
                if (m.name != "onReceive" || m.parameterTypes.size != 2) continue
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val outer = runCatching { outerField?.get(chain.thisObject) }.getOrNull()
                        if (outer != null) trackPolicyManager(outer)
                        val intent = chain.getArg(1) as? Intent
                        if (!cleanedUp && masterEnabled && workbenchEnabled &&
                            intent?.action == Intent.ACTION_BATTERY_CHANGED
                        ) {
                            if (outer != null) ensureHealthyBatteryField(outer)
                            return@intercept null
                        }
                        chain.proceed()
                    }
                local++
            }
            local
        }.getOrDefault(0)

        // Hook calculatePolicy & notifySwitchSnapshot on VivoMultiTaskPolicyManager
        for (m in mgrCls.declaredMethods) {
            when (m.name) {
                "calculatePolicy" -> {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val inst = chain.thisObject
                            if (inst != null) {
                                trackPolicyManager(inst)
                                if (!cleanedUp && masterEnabled && workbenchEnabled) {
                                    ensureHealthyBatteryField(inst)
                                }
                            }
                            chain.proceed()
                        }
                    count++
                }
                "notifySwitchSnapshot" -> if (m.parameterTypes.size == 1 && m.parameterTypes[0] == String::class.java) {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val inst = chain.thisObject
                            if (inst != null) trackPolicyManager(inst)
                            val reason = chain.getArg(0) as? String
                            if (!cleanedUp && masterEnabled && workbenchEnabled &&
                                reason.equals("low battery", ignoreCase = true)
                            ) {
                                return@intercept null
                            }
                            chain.proceed()
                        }
                    count++
                }
            }
        }
        return count
    }

    private fun trackPolicyManager(instance: Any) {
        synchronized(lock) {
            trackedPolicyManagers[instance] = true
        }
    }

    private fun ensureHealthyBatteryField(instance: Any) {
        val field = batteryPercentField ?: return
        runCatching {
            val current = field.getInt(instance)
            if (current < WORKBENCH_LOW_BATT_THRESHOLD) {
                field.setInt(instance, FULL_BATTERY_PCT)
            }
        }
    }

    private fun refreshTrackedWorkbenchBattery() {
        val snapshot = synchronized(lock) { trackedPolicyManagers.keys.toList() }
        for (inst in snapshot) {
            ensureHealthyBatteryField(inst)
        }
    }

    // -------------------------------------------------------------------------
    // 4. Always-On Display / NightPearl (< 10% shutoff prevention in DaemonService)
    // -------------------------------------------------------------------------

    private fun hookDaemonNightPearlAodDexKit(cl: ClassLoader, appInfo: ApplicationInfo?): Int {
        val apkPath = appInfo?.sourceDir ?: return 0
        return runCatching {
            System.loadLibrary("dexkit")
            DexKitBridge.create(apkPath).use { bridge ->
                var count = 0
                count += hookNightPearlDeviceUtilsLowBattery(bridge, cl)
                count += hookNightPearlLowBatteryCallback(bridge, cl)
                count
            }
        }.getOrDefault(0)
    }

    private fun hookNightPearlDeviceUtilsLowBattery(bridge: DexKitBridge, cl: ClassLoader): Int {
        val paramsClasses = bridge.findClass {
            matcher { usingStrings("ParamsStateUtils") }
        }
        val sysInfoClasses = bridge.findClass {
            matcher { usingStrings("SystemInformationReceiver init batteryPercent is ") }
        }
        val deviceUtilsClasses = bridge.findClass {
            matcher { usingStrings("DeviceUtils", "isLongScreen width = ") }
        }
        val deviceUtilsClassNames = deviceUtilsClasses.map { it.name }.toSet()
        val sysInfoClassNames = sysInfoClasses.map { it.name }.toSet()
        if (paramsClasses.isEmpty() || deviceUtilsClassNames.isEmpty()) return 0

        var count = 0
        for (pc in paramsClasses) {
            val intGetters = pc.methods.filter {
                !Modifier.isStatic(it.modifiers) && it.paramCount == 0 && it.returnTypeName == "int"
            }
            for (getter in intGetters) {
                val callers = getter.callers
                val calledBySysInfo = sysInfoClassNames.isEmpty() ||
                    callers.any { it.declaredClassName in sysInfoClassNames }
                if (!calledBySysInfo) continue

                val deviceUtilsCallers = callers.filter { caller ->
                    caller.declaredClassName in deviceUtilsClassNames &&
                        Modifier.isStatic(caller.modifiers) &&
                        caller.paramCount == 0 &&
                        caller.returnTypeName == "boolean"
                }
                for (target in deviceUtilsCallers) {
                    val m = runCatching { target.getMethodInstance(cl) }.getOrNull() ?: continue
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (!cleanedUp && masterEnabled && aodEnabled) {
                                return@intercept false
                            }
                            chain.proceed()
                        }
                    count++
                }
            }
        }
        return count
    }

    private fun hookNightPearlLowBatteryCallback(bridge: DexKitBridge, cl: ClassLoader): Int {
        val callbackImpls = bridge.findClass {
            matcher {
                interfaces {
                    add(NIGHTPEARL_CALLBACK_IFACE)
                }
            }
        }
        var count = 0
        for (cd in callbackImpls) {
            val cls = runCatching { Class.forName(cd.name, false, cl) }.getOrNull() ?: continue
            for (m in cls.declaredMethods) {
                val pts = m.parameterTypes
                if (pts.size != 2 ||
                    pts[0] != Boolean::class.javaPrimitiveType ||
                    pts[1] != Int::class.javaPrimitiveType ||
                    m.returnType != Void.TYPE
                ) {
                    continue
                }
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (!cleanedUp && masterEnabled && aodEnabled) {
                            val enable = (chain.getArg(0) as? Boolean) ?: true
                            val reason = (chain.getArg(1) as? Int) ?: -1
                            if (!enable && reason == NIGHTPEARL_REASON_LOW_BATTERY) {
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

    // -------------------------------------------------------------------------
    // 5. SystemUI Low-Battery Dialog, Notification, Sound & Island
    // -------------------------------------------------------------------------

    private fun hookSystemUiPowerWarnings(cl: ClassLoader): Int = runCatching {
        val cls = Class.forName(SYSUI_POWER_WARNINGS_CLASS, false, cl)
        val suppressedMethods = setOf(
            "showSaveModeWarning",
            "showLowBatteryWarningNotification",
            "playLowBatterySound",
        )
        var count = 0
        for (m in cls.declaredMethods) {
            if (m.name !in suppressedMethods) continue
            module.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (!cleanedUp && masterEnabled && sysUiDialogEnabled) {
                        return@intercept null
                    }
                    chain.proceed()
                }
            count++
        }
        count
    }.getOrDefault(0)

    private fun hookSystemUiLowPowerIsland(cl: ClassLoader): Int = runCatching {
        val cls = Class.forName(SYSUI_LOW_POWER_ISLAND_CLASS, false, cl)
        var count = 0
        for (m in cls.declaredMethods) {
            if (m.name != "showLowBatteryIsland") continue
            module.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (!cleanedUp && masterEnabled && sysUiDialogEnabled) {
                        return@intercept null
                    }
                    chain.proceed()
                }
            count++
        }
        count
    }.getOrDefault(0)

    companion object {
        private const val TAG = "OriginHooks/LowBattery"
        private const val KEY_PREFIX = "low_batt_"
        private const val FULL_BATTERY_PCT = 100
        private const val WORKBENCH_LOW_BATT_THRESHOLD = 20
        private const val NIGHTPEARL_REASON_LOW_BATTERY = 15
        private const val ACTION_SUPER_POWER_SAVE_SEND = "intent.action.super_power_save_send"

        private const val CAMERA_UI_CTL_CLASS = "com.android.camera.ui.ext.DefaultUICtlHandler"
        private const val CAMERA_SHUTTER_CLASS = "com.android.camera.ui.commonui.ShutterButton"
        private const val CAMERA_FLASH_WRAPPER_CLASS =
            "com.android.camera.ui.commonui.topui.extension.domain.wrappers.MenuStateWrapper_Flash"
        private const val CAMERA_FLASH_PRESENTER_CLASS =
            "com.android.camera.ui.commonui.topui.presenters.FlashPresenter"
        private const val CAMERA_FEATURE_CONFIG_CLASS = "com.android.camera.featureconfig.FeatureConfig"
        private const val CAMERA_FEATURE_CONFIG_COMMON_CLASS =
            "com.android.camera.featureconfig.FeatureConfig_common"

        private const val DAEMON_FLASHLIGHT_SERVICE_CLASS =
            "com.vivo.daemonService.flashlight.VivoFlashlightService"
        private const val NIGHTPEARL_CALLBACK_IFACE = "com.vivo.services.nightpearl.c"

        private const val PLUGIN_FLASHLIGHT_CONTROLLER_CLASS =
            "com.vivo.systemuiplugin.systemui.statusbar.policy.VivoFlashlightControllerImpl"
        private const val PLUGIN_LOW_POWER_CONTROLLER_CLASS =
            "com.vivo.systemuiplugin.systemui.qs.controllers.impl.VivoLowerPowerModeControllerImpl"

        private const val WORKBENCH_POLICY_CLASS =
            "com.android.wm.shell.vivomultitask.policy.VivoMultiTaskPolicyManager"
        private const val WORKBENCH_POLICY_RECEIVER_CLASS =
            "com.android.wm.shell.vivomultitask.policy.VivoMultiTaskPolicyManager\$PolicyReceiver"

        private const val SYSUI_POWER_WARNINGS_CLASS = "com.vivo.systemui.power.PowerWarningsManager"
        private const val SYSUI_LOW_POWER_ISLAND_CLASS = "com.vivo.systemui.statusbar.island.LowPowerIsland"
    }
}
