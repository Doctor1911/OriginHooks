package com.originhooks.app.xposed.workbench

import android.content.ContentResolver
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Core feature gates & system_server hooks for Atom Workbench (ported from FuckWB v2.1.6).
 */
internal object WorkbenchGates {
    private const val TAG = "OriginHooks.WB.Gates"
    private const val FEATURE_KEY = "vivo.software.multitask"
    private const val VERSION_OVERRIDE = "2.0"
    private const val SETTINGS_DELAY_MS = 25_000L
    private const val USER_ALL = -2

    private val SECURE_KEYS = arrayOf(
        "vivo_multi_task_slide_enter_gesture",
        "vivo_multi_task_auto_top_bottom",
        "vivo_multi_task_realtime_active",
    )

    private val featureHookInstalled = AtomicBoolean(false)
    private val uiMultiResumeHookInstalled = AtomicBoolean(false)
    private val settingsFixed = AtomicBoolean(false)

    /**
     * Latched true once Workbench static flags (SUPPORT_VIVO_MULTI_TASK) have been unlocked
     * during this boot session. Keeps bar-phone layout calibration active even if the user
     * toggles #15 OFF before rebooting, preventing fallback to broken foldable geometry.
     */
    @Volatile
    var sessionUnlocked: Boolean = false

    val TARGET_PACKAGES = setOf(
        FeatureRegistry.PKG_SYSTEMUI,
        FeatureRegistry.PKG_BBK_LAUNCHER,
        FeatureRegistry.PKG_AOSP_LAUNCHER,
        FeatureRegistry.PKG_VIVO_RECENTS,
        FeatureRegistry.PKG_VIVO_UPSLIDE,
        FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN,
        FeatureRegistry.PKG_SETTINGS,
    )

    fun isWorkbenchProcess(isSystemServer: Boolean, processName: String): Boolean {
        if (isSystemServer) return true
        return TARGET_PACKAGES.any { pkg ->
            processName == pkg || processName.startsWith("$pkg:")
        }
    }

    fun isUiProcess(processName: String): Boolean {
        return processName.contains("systemui") ||
            processName.contains("launcher") ||
            processName.contains("recents")
    }

    /** Origin Workbench relies on OriginOS 6+ framework classes (Android 16 / API 36+). */
    fun isSupported(): Boolean = Build.VERSION.SDK_INT >= 36

    fun isEnabled(prefsProvider: () -> SharedPreferences?): Boolean {
        if (!isSupported()) return false
        val key = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_ATOM_WORKBENCH)
        return prefsProvider()?.getBoolean(key, false) == true
    }

    fun isLayoutActive(prefsProvider: () -> SharedPreferences?): Boolean {
        if (!isSupported()) return false
        return sessionUnlocked || isEnabled(prefsProvider)
    }

    fun isShowExitButton(prefsProvider: () -> SharedPreferences?): Boolean {
        return prefsProvider()?.getBoolean(HookPreferences.KEY_WB_SHOW_EXIT_BUTTON, true) != false
    }

    fun isKeepSideAppsRunning(prefsProvider: () -> SharedPreferences?): Boolean {
        return isEnabled(prefsProvider) &&
            prefsProvider()?.getBoolean(HookPreferences.KEY_WB_KEEP_SIDE_APPS_RUNNING, true) != false
    }

    fun installCore(
        module: XposedInterface,
        classLoader: ClassLoader,
        prefsProvider: () -> SharedPreferences?,
    ) {
        if (!isSupported() || !isEnabled(prefsProvider)) return
        sessionUnlocked = true
        installFeatureFlagHook(module, classLoader, prefsProvider)
        WorkbenchFlagForcer.forceIfLoaded(
            module,
            classLoader,
            "com.vivo.multitask.VivoMultiTaskConstants",
            "SUPPORT_VIVO_MULTI_TASK",
        )
        WorkbenchFlagForcer.forceIfLoaded(
            module,
            classLoader,
            "android.util.VivoFreeformUtil",
            "SUPPORT_VIVO_MULTI_TASK",
        )
        WorkbenchClassWatch.watch(module, classLoader, "com.vivo.multitask.VivoMultiTaskConstants") { m, cls ->
            if (isEnabled(prefsProvider)) {
                WorkbenchFlagForcer.forceOn(m, cls, "SUPPORT_VIVO_MULTI_TASK")
            }
        }
        WorkbenchClassWatch.watch(module, classLoader, "android.util.VivoFreeformUtil") { m, cls ->
            if (isEnabled(prefsProvider)) {
                WorkbenchFlagForcer.forceOn(m, cls, "SUPPORT_VIVO_MULTI_TASK")
            }
        }
    }

    private fun installFeatureFlagHook(
        module: XposedInterface,
        classLoader: ClassLoader,
        prefsProvider: () -> SharedPreferences?,
    ) {
        if (!featureHookInstalled.compareAndSet(false, true)) return
        runCatching {
            val ftFeature = Class.forName("android.util.FtFeature", false, classLoader)
            val isSupport = ftFeature.getDeclaredMethod("isFeatureSupport", String::class.java)
            isSupport.isAccessible = true
            module.hook(isSupport).intercept { chain ->
                val feature = chain.args.firstOrNull() as? String
                if (feature != null && feature.startsWith(FEATURE_KEY) && isEnabled(prefsProvider)) {
                    true
                } else {
                    chain.proceed()
                }
            }
            val getAttr = ftFeature.getDeclaredMethod(
                "getFeatureAttribute",
                String::class.java,
                String::class.java,
                String::class.java,
            )
            getAttr.isAccessible = true
            module.hook(getAttr).intercept { chain ->
                val feature = chain.args.getOrNull(0) as? String
                val attr = chain.args.getOrNull(1) as? String
                if (feature != null && feature.startsWith(FEATURE_KEY) && attr == "version" && isEnabled(prefsProvider)) {
                    VERSION_OVERRIDE
                } else {
                    chain.proceed()
                }
            }
            module.log(Log.INFO, TAG, "Hooked FtFeature.isFeatureSupport + getFeatureAttribute(version->2.0)")
        }.onFailure { err ->
            featureHookInstalled.set(false)
            module.log(Log.ERROR, TAG, "Failed hooking FtFeature", err)
        }
    }

    fun installSystemServer(
        module: XposedInterface,
        classLoader: ClassLoader,
        prefsProvider: () -> SharedPreferences?,
    ) {
        if (!isSupported() || !isEnabled(prefsProvider)) return
        sessionUnlocked = true
        installCore(module, classLoader, prefsProvider)
        WorkbenchFlagForcer.forceIfLoaded(
            module,
            classLoader,
            "com.android.server.wm.VivoMultiTaskManagerService",
            "SUPPORT_VIVO_MULTI_TASK",
        )
        WorkbenchClassWatch.watch(module, classLoader, "com.android.server.wm.VivoMultiTaskManagerService") { m, cls ->
            if (isEnabled(prefsProvider)) {
                WorkbenchFlagForcer.forceOn(m, cls, "SUPPORT_VIVO_MULTI_TASK")
            }
        }
        hookReturnTrue(
            module,
            classLoader,
            "com.android.server.wm.VivoMultiTaskManagerService",
            "isSupportVivoMultiTask",
            prefsProvider,
        )
        hookReturnTrue(
            module,
            classLoader,
            "com.android.server.wm.ActivityTaskManagerService",
            "isSupportVivoMultiTask",
            prefsProvider,
        )
        installMultiResumeHook(module, classLoader, prefsProvider)
        scheduleSettingsEnsure(module, prefsProvider)
    }

    /**
     * Prevents OriginOS WindowOrganizerController / Task from marking side-strip Workbench
     * tasks (`windowingMode == 100`) as `mForceInvisible = true`, which causes `TaskFragment.getVisibility()`
     * to return `INVISIBLE` and pauses/stops background apps whenever the user switches tabs in Workbench.
     */
    private fun installMultiResumeHook(
        module: XposedInterface,
        classLoader: ClassLoader,
        prefsProvider: () -> SharedPreferences?,
    ) {
        runCatching {
            val taskCls = Class.forName("com.android.server.wm.Task", false, classLoader)
            val tfCls = Class.forName("com.android.server.wm.TaskFragment", false, classLoader)
            val getRootTask = tfCls.getDeclaredMethod("getRootTask").apply { isAccessible = true }
            val getWindowingMode = Class.forName("com.android.server.wm.ConfigurationContainer", false, classLoader)
                .getMethod("getWindowingMode")

            fun isInVivoMultiTask(obj: Any?): Boolean {
                if (obj == null) return false
                return runCatching {
                    val root = getRootTask.invoke(obj) ?: obj
                    (getWindowingMode.invoke(root) as? Int) == 100
                }.getOrDefault(false)
            }

            val setForceInvisible = taskCls.getDeclaredMethod("setForceInvisible", Boolean::class.javaPrimitiveType)
                .apply { isAccessible = true }
            module.hook(setForceInvisible).intercept { chain ->
                val forceHide = chain.args.firstOrNull() as? Boolean == true
                if (forceHide && isKeepSideAppsRunning(prefsProvider) && isInVivoMultiTask(chain.thisObject)) {
                    return@intercept null
                }
                chain.proceed()
            }

            val getForceInvisible = taskCls.getDeclaredMethod("getForceInvisible")
                .apply { isAccessible = true }
            module.hook(getForceInvisible).intercept { chain ->
                if (isKeepSideAppsRunning(prefsProvider) && isInVivoMultiTask(chain.thisObject)) {
                    return@intercept false
                }
                chain.proceed()
            }

            runCatching {
                val setPauseAdvance = tfCls.getDeclaredMethod("setPauseAdvanceFlag", Boolean::class.javaPrimitiveType)
                    .apply { isAccessible = true }
                module.hook(setPauseAdvance).intercept { chain ->
                    val pauseAdv = chain.args.firstOrNull() as? Boolean == true
                    if (pauseAdv && isKeepSideAppsRunning(prefsProvider) && isInVivoMultiTask(chain.thisObject)) {
                        return@intercept null
                    }
                    chain.proceed()
                }
            }

            module.log(Log.INFO, TAG, "Hooked Workbench Multi-Resume (Task.setForceInvisible / getForceInvisible)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Workbench Multi-Resume hook skipped: ${err.message}")
        }
    }

    fun installUi(
        module: XposedInterface,
        classLoader: ClassLoader,
        prefsProvider: () -> SharedPreferences?,
    ) {
        if (!isSupported()) return
        if (isEnabled(prefsProvider)) {
            sessionUnlocked = true
        }
        WorkbenchEnterAngleRelaxer.install(module, classLoader, prefsProvider)
        WorkbenchFoldStateForcer.install(module, classLoader, prefsProvider)
        WorkbenchGestureEnterFallback.install(module, classLoader, prefsProvider)
        WorkbenchPhoneLayoutHook.install(module, classLoader, prefsProvider)
        installUiMultiResumeHook(module, classLoader, prefsProvider)
    }

    /**
     * SystemUI-side companion to [installMultiResumeHook] (works on OriginOS 5 & 6).
     *
     * Without this, `VivoMultiTaskPolicyManager` still marks non-whitelisted side-strip apps
     * (e.g. TikTok, browsers, video apps not in `DEFAULT_ACTIVE_APPS_LIST`, or under thermal /
     * memory / task-count limits) with `isUseSnapshot = true`, causing
     * `VivoMultiTaskCoordinator.updateTaskVisibility()` to paint a frozen static screenshot
     * bitmap (`taskContentView.setImageBitmap(...)`) over the live surface while `system_server`
     * keeps the task RESUMED (so audio continues playing while visuals appear frozen).
     *
     * Dead processes killed by LMK (`isDieButNotRemove() == true`) are still allowed to use
     * snapshots so they don't render as black cards.
     */
    private fun installUiMultiResumeHook(
        module: XposedInterface,
        classLoader: ClassLoader,
        prefsProvider: () -> SharedPreferences?,
    ) {
        if (!uiMultiResumeHookInstalled.compareAndSet(false, true)) return

        val stateClassName = "com.android.wm.shell.vivomultitask.VivoMultiTaskState"
        val policyClassName = "com.android.wm.shell.vivomultitask.policy.VivoMultiTaskPolicyManager"
        val coordClassName = "com.android.wm.shell.vivomultitask.VivoMultiTaskCoordinator"

        fun isDeadState(stateObj: Any): Boolean = runCatching {
            val m = stateObj.javaClass.getMethod("isDieButNotRemove")
            m.invoke(stateObj) == true
        }.getOrDefault(false)

        fun isStateVisible(stateObj: Any): Boolean = runCatching {
            val info = stateObj.javaClass.getMethod("getTaskInfo").invoke(stateObj) ?: return@runCatching false
            runCatching { info.javaClass.getMethod("isVisible").invoke(info) == true }
                .getOrElse {
                    val f = info.javaClass.getField("isVisible")
                    f.getBoolean(info)
                }
        }.getOrDefault(false)

        // 1. Ironclad OS 5 & OS 6 guard on VivoMultiTaskState.setUseSnapshot(boolean)
        WorkbenchClassWatch.watch(module, classLoader, stateClassName) { m, cls ->
            runCatching {
                val isDieMethod = runCatching { cls.getMethod("isDieButNotRemove") }.getOrNull()
                val methods = cls.declaredMethods.filter {
                    it.name == "setUseSnapshot" &&
                        it.parameterCount == 1 &&
                        it.parameterTypes[0] == Boolean::class.javaPrimitiveType
                }
                for (method in methods) {
                    method.isAccessible = true
                    val returnsVoid = method.returnType == Void.TYPE
                    m.hook(method).intercept { chain ->
                        val wantSnapshot = chain.args.firstOrNull() as? Boolean == true
                        if (wantSnapshot && isKeepSideAppsRunning(prefsProvider)) {
                            val self = chain.thisObject
                            val isDead = self != null && isDieMethod != null &&
                                runCatching { isDieMethod.invoke(self) == true }.getOrDefault(false)
                            if (!isDead) {
                                return@intercept if (returnsVoid) null else self
                            }
                        }
                        chain.proceed()
                    }
                }
                if (methods.isNotEmpty()) {
                    m.log(Log.INFO, TAG, "Hooked VivoMultiTaskState.setUseSnapshot (live-surface guard)")
                }
            }.onFailure { err ->
                m.log(Log.WARN, TAG, "VivoMultiTaskState.setUseSnapshot hook skipped: ${err.message}")
            }
        }

        // 2. PolicyManager hooks: prevent limit policy from freezing side apps or firing toasts / invisible markers
        WorkbenchClassWatch.watch(module, classLoader, policyClassName) { m, cls ->
            runCatching {
                var hooked = 0
                cls.declaredMethods
                    .filter { it.name == "updateUseSnapshotFlag" }
                    .forEach { method ->
                        method.isAccessible = true
                        m.hook(method).intercept { chain ->
                            if (!isKeepSideAppsRunning(prefsProvider)) return@intercept chain.proceed()
                            val states = chain.args.firstOrNull() as? List<*>
                            states?.forEach { st ->
                                if (st != null && !isDeadState(st)) {
                                    runCatching {
                                        st.javaClass.getMethod("setUseSnapshot", Boolean::class.javaPrimitiveType)
                                            .invoke(st, false)
                                    }
                                }
                            }
                            null
                        }
                        hooked++
                    }

                cls.declaredMethods
                    .filter { it.name == "isNeedForceStopApp" }
                    .forEach { method ->
                        method.isAccessible = true
                        m.hook(method).intercept { chain ->
                            if (isKeepSideAppsRunning(prefsProvider)) false else chain.proceed()
                        }
                        hooked++
                    }

                cls.declaredMethods
                    .filter { it.name == "showToastIfNeed" || it.name == "notifyWhenTaskInvisible" }
                    .forEach { method ->
                        method.isAccessible = true
                        m.hook(method).intercept { chain ->
                            if (isKeepSideAppsRunning(prefsProvider)) null else chain.proceed()
                        }
                        hooked++
                    }

                if (hooked > 0) {
                    m.log(Log.INFO, TAG, "Hooked VivoMultiTaskPolicyManager live multi-resume (count=$hooked)")
                }
            }.onFailure { err ->
                m.log(Log.WARN, TAG, "VivoMultiTaskPolicyManager hook skipped: ${err.message}")
            }
        }

        // 3. Coordinator hooks: clear snapshot flags before updateTaskVisibility so bitmaps are cleared,
        //    and block invisibleTasksFromVivoMultiTask stop transitions.
        WorkbenchClassWatch.watch(module, classLoader, coordClassName) { m, cls ->
            runCatching {
                val statesField = runCatching {
                    cls.getDeclaredField("mVivoMultiTaskStatesList").apply { isAccessible = true }
                }.getOrNull()

                cls.declaredMethods
                    .filter { it.name == "updateTaskVisibility" && it.parameterCount == 0 }
                    .forEach { method ->
                        method.isAccessible = true
                        m.hook(method).intercept { chain ->
                            if (isKeepSideAppsRunning(prefsProvider) && statesField != null) {
                                runCatching {
                                    val self = chain.thisObject ?: return@runCatching
                                    val states = statesField.get(self) as? List<*> ?: return@runCatching
                                    for (st in states) {
                                        if (st == null || isDeadState(st)) continue
                                        val useSnap = runCatching {
                                            st.javaClass.getMethod("isUseSnapshot").invoke(st) == true
                                        }.getOrDefault(false)
                                        if (useSnap && isStateVisible(st)) {
                                            runCatching {
                                                st.javaClass.getMethod("setUseSnapshot", Boolean::class.javaPrimitiveType)
                                                    .invoke(st, false)
                                            }
                                        }
                                    }
                                }
                            }
                            chain.proceed()
                        }
                    }

                cls.declaredMethods
                    .filter { it.name == "invisibleTasksFromVivoMultiTask" }
                    .forEach { method ->
                        method.isAccessible = true
                        val returnsBool = method.returnType == Boolean::class.javaPrimitiveType
                        m.hook(method).intercept { chain ->
                            if (isKeepSideAppsRunning(prefsProvider)) {
                                if (returnsBool) false else null
                            } else {
                                chain.proceed()
                            }
                        }
                    }

                m.log(Log.INFO, TAG, "Hooked VivoMultiTaskCoordinator live visibility guard")
            }.onFailure { err ->
                m.log(Log.WARN, TAG, "VivoMultiTaskCoordinator visibility hook skipped: ${err.message}")
            }
        }
    }

    fun hookSettingsDeviceType(
        module: XposedInterface,
        classLoader: ClassLoader,
        prefsProvider: () -> SharedPreferences?,
    ) {
        if (!isSupported() || !isEnabled(prefsProvider)) return
        val candidates = listOf(
            "com.vivo.settings.utils.DeviceUtils" to "isFoldable", // OriginOS 5 / 6
            "com.originui.core.utils.VDeviceUtils" to "isFold",    // OriginOS 7
        )
        var hookedAny = false
        for ((className, methodName) in candidates) {
            runCatching {
                val cls = Class.forName(className, false, classLoader)
                val method = cls.declaredMethods.firstOrNull {
                    it.name == methodName && it.parameterCount == 0
                } ?: return@runCatching
                method.isAccessible = true
                module.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (isEnabled(prefsProvider) && isWorkbenchSettingsCaller()) {
                            true
                        } else {
                            chain.proceed()
                        }
                    }
                hookedAny = true
                module.log(
                    Log.INFO,
                    TAG,
                    "Hooked ${cls.simpleName}.$methodName() (scoped to Workbench Settings only)",
                )
            }
        }
        if (!hookedAny) {
            module.log(
                Log.WARN,
                TAG,
                "DeviceUtils.isFoldable / VDeviceUtils.isFold hook skipped: neither class found",
            )
        }
    }

    /**
     * Restricts `DeviceUtils.isFoldable() -> true` strictly to Atom Workbench / Shortcuts &
     * Accessibility / Search Index callers inside `com.android.settings`.
     * Returning `true` globally breaks bar-phone layouts in About Phone
     * (`ThemeDeviceFragmentRom15`, `OriginDeviceSettingsActivity`), Display Settings,
     * ActivityEmbedding, etc.
     */
    private fun isWorkbenchSettingsCaller(): Boolean {
        val trace = Thread.currentThread().stackTrace
        val limit = minOf(trace.size, 22)
        for (i in 3 until limit) {
            val cls = trace[i].className
            if (cls.startsWith("com.vivo.settings.foldscreenarea.") ||
                cls.startsWith("com.vivo.settings.ShortcutsAccessibilitySettings") ||
                cls.startsWith("com.vivo.settings.vcindex.VFoldScreenAreaSettings") ||
                cls.startsWith("com.android.settings.search.SearchIndexableResources") ||
                cls.contains("WorkBench", ignoreCase = true) ||
                cls.contains("MultiTask", ignoreCase = true)
            ) {
                return true
            }
            // Fast short-circuit for About Phone / DeviceInfo screens
            if (cls.startsWith("com.vivo.settings.deviceinfo.")) {
                return false
            }
        }
        return false
    }

    private fun hookReturnTrue(
        module: XposedInterface,
        classLoader: ClassLoader,
        className: String,
        methodName: String,
        prefsProvider: () -> SharedPreferences?,
    ) {
        runCatching {
            val cls = Class.forName(className, false, classLoader)
            val method = cls.declaredMethods.firstOrNull { it.name == methodName && it.parameterCount == 0 }
                ?: return@runCatching
            method.isAccessible = true
            module.hook(method).intercept { chain ->
                if (isEnabled(prefsProvider)) true else chain.proceed()
            }
            module.log(Log.INFO, TAG, "Hooked $className#$methodName -> true")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Skipped $className#$methodName: ${err.message}")
        }
    }

    private fun scheduleSettingsEnsure(
        module: XposedInterface,
        prefsProvider: () -> SharedPreferences?,
    ) {
        if (!settingsFixed.compareAndSet(false, true)) return
        val thread = Thread({
            runCatching { Thread.sleep(SETTINGS_DELAY_MS) }
            if (!isEnabled(prefsProvider)) return@Thread
            runCatching { ensureSettingsNow(module) }
                .onFailure { err -> module.log(Log.ERROR, TAG, "Failed ensuring workbench secure settings", err) }
        }, "originhooks-wb-settings")
        thread.isDaemon = true
        thread.start()
    }

    private fun ensureSettingsNow(module: XposedInterface) {
        val ctx = systemContext() ?: return
        val cr = ctx.contentResolver
        for (key in SECURE_KEYS) {
            val cur = secureGetInt(cr, key)
            if (cur != 1) {
                val ok = securePutInt(cr, key, 1)
                module.log(Log.INFO, TAG, "Ensure Secure.$key: $cur -> ${secureGetInt(cr, key)} (ok=$ok)")
            }
        }
    }

    private fun systemContext(): Context? = runCatching {
        val atCls = Class.forName("android.app.ActivityThread")
        val current = atCls.getMethod("currentActivityThread").invoke(null)
        atCls.getMethod("getSystemContext").invoke(current) as? Context
    }.getOrNull()

    private fun secureGetInt(cr: ContentResolver, key: String): Int {
        return runCatching {
            val m = Settings.Secure::class.java.getMethod(
                "getIntForUser",
                ContentResolver::class.java,
                String::class.java,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
            )
            m.invoke(null, cr, key, -1, USER_ALL) as Int
        }.getOrElse {
            runCatching { Settings.Secure.getInt(cr, key, -1) }.getOrDefault(-1)
        }
    }

    private fun securePutInt(cr: ContentResolver, key: String, value: Int): Boolean {
        return runCatching {
            val m = Settings.Secure::class.java.getMethod(
                "putIntForUser",
                ContentResolver::class.java,
                String::class.java,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
            )
            m.invoke(null, cr, key, value, USER_ALL) as Boolean
        }.getOrElse {
            runCatching { Settings.Secure.putInt(cr, key, value) }.getOrDefault(false)
        }
    }
}
