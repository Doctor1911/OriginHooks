package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.RectF
import android.os.Build
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Array as ReflectArray
import java.lang.reflect.Field
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap

/**
 * Download Return-to-Island Exit Animation in OriginOS Launcher (`com.bbk.launcher2`,
 * Dual OriginOS 5 + OriginOS 6).
 *
 * Adapted from NeOrigin's `LauncherIslandHook` (https://github.com/NeFaniZzz/NeOrigin,
 * Copyright (c) 2026 NeFaniZzz — NeOrigin Non-Commercial License).
 *
 * When a user swipes home from an actively downloading app, hooks `VivoIslandController` and
 * `VivoOtherActivityGestureProcessor` so the app smoothly collapses directly into the Atomic Island
 * capsule (inspired by NeOrigin's `LauncherIslandHook`).
 */
class IslandLauncherHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_ISLAND_ALL_APPS)

    @Volatile private var enabled: Boolean = false
    @Volatile private var liveEventsEnabled: Boolean = true
    @Volatile private var downloadsEnabled: Boolean = true
    @Volatile private var exitAnimEnabled: Boolean = true

    @Volatile private var context: Context? = null
    private var downloadReceiver: BroadcastReceiver? = null
    private val activeDownloadingPackages: MutableSet<String> =
        Collections.newSetFromMap(ConcurrentHashMap())

    @SuppressLint("PrivateApi")
    fun install(cl: ClassLoader) {
        activeInstance = this
        reloadConfig()
        hookApplicationOnCreate()
        runCatching {
            val at = Class.forName("android.app.ActivityThread")
            at.getMethod("currentApplication").invoke(null) as? Application
        }.getOrNull()?.let { registerReceiver(it) }
        hookVivoIslandController(cl)
        hookGestureProcessor(cl)
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key != null &&
            key != enabledKey &&
            key != HookPreferences.KEY_ISLAND_LIVE_EVENTS &&
            key != HookPreferences.KEY_ISLAND_DOWNLOADS_ENABLED &&
            key != HookPreferences.KEY_ISLAND_DOWNLOAD_EXIT_ANIM
        ) {
            return
        }
        reloadConfig()
    }

    fun cleanupForHotReload() {
        enabled = false
        downloadReceiver?.let { r -> runCatching { context?.unregisterReceiver(r) } }
        downloadReceiver = null
        activeDownloadingPackages.clear()
        if (activeInstance === this) {
            activeInstance = null
        }
    }

    private fun reloadConfig() {
        val prefs = runCatching { prefsProvider() }.getOrNull() ?: return
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        liveEventsEnabled = runCatching { prefs.getBoolean(HookPreferences.KEY_ISLAND_LIVE_EVENTS, true) }.getOrDefault(true)
        downloadsEnabled = runCatching { prefs.getBoolean(HookPreferences.KEY_ISLAND_DOWNLOADS_ENABLED, true) }.getOrDefault(true)
        exitAnimEnabled = runCatching { prefs.getBoolean(HookPreferences.KEY_ISLAND_DOWNLOAD_EXIT_ANIM, true) }.getOrDefault(true)
    }

    private fun isActive(): Boolean = enabled && liveEventsEnabled && downloadsEnabled && exitAnimEnabled

    private fun hookApplicationOnCreate() {
        if (!hookedClasses.add(Application::class.java)) return
        runCatching {
            val m = Application::class.java.getDeclaredMethod("onCreate").apply { isAccessible = true }
            module.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val res = chain.proceed()
                    (chain.thisObject as? Context)?.let { activeInstance?.registerReceiver(it) }
                    res
                }
        }
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    @Synchronized
    private fun registerReceiver(ctx: Context?) {
        if (ctx == null || downloadReceiver != null) return
        val appCtx = ctx.applicationContext ?: ctx
        context = appCtx
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                val pkg = intent?.getStringExtra(EXTRA_PACKAGE) ?: return
                val active = intent.getBooleanExtra(EXTRA_ACTIVE, false)
                if (active) {
                    activeDownloadingPackages.add(pkg)
                } else {
                    activeDownloadingPackages.remove(pkg)
                }
            }
        }
        val filter = IntentFilter(ACTION_DOWNLOAD_STATE)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appCtx.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                appCtx.registerReceiver(receiver, filter)
            }
            downloadReceiver = receiver
            module.log(Log.INFO, TAG, "Registered download-state receiver in Launcher")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Failed registering launcher receiver: ${err.message}")
        }
    }

    private fun hookVivoIslandController(cl: ClassLoader) {
        val ctrlCls = runCatching { Class.forName(CLASS_VIVO_ISLAND_CONTROLLER, false, cl) }.getOrNull()
        if (ctrlCls != null && hookedClasses.add(ctrlCls)) {
            ctrlCls.declaredConstructors.forEach { ctor ->
                runCatching {
                    ctor.isAccessible = true
                    module.hook(ctor)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            for (i in 0 until chain.args.size) {
                                val arg = chain.getArg(i)
                                if (arg is Context) {
                                    activeInstance?.registerReceiver(arg)
                                    break
                                }
                            }
                            res
                        }
                }
            }
            ctrlCls.declaredMethods.filter { it.name == "checkPackageNameEquity" }.forEach { m ->
                runCatching {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val inst = activeInstance
                            if (inst != null && inst.isActive() && inst.activeDownloadingPackages.isNotEmpty()) {
                                val a0 = chain.args.getOrNull(0)
                                if (a0 != null && inst.isAnyTargetDownloading(a0)) {
                                    return@intercept true
                                }
                                val a1 = chain.args.getOrNull(1) as? String
                                if (a1 != null && inst.activeDownloadingPackages.contains(a1)) {
                                    return@intercept true
                                }
                            }
                            chain.proceed()
                        }
                }
            }
            module.log(Log.INFO, TAG, "Hooked VivoIslandController for Download Exit Animation")
        }

        val innerCls = runCatching { Class.forName("$CLASS_VIVO_ISLAND_CONTROLLER\$1", false, cl) }.getOrNull()
        if (innerCls != null && hookedClasses.add(innerCls)) {
            innerCls.declaredMethods.filter { it.name == "isIslandAnima" }.forEach { m ->
                runCatching {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val inst = activeInstance
                            if (inst != null && inst.isActive() && inst.activeDownloadingPackages.isNotEmpty()) {
                                val first = chain.args.getOrNull(0) as? String
                                if (first != null && inst.activeDownloadingPackages.contains(first)) {
                                    inst.ensureCurrentPackageSet(chain.thisObject, first)
                                    return@intercept true
                                }
                                for (arg in chain.args) {
                                    if (arg != null && arg.javaClass.isArray && inst.isAnyTargetDownloading(arg)) {
                                        return@intercept true
                                    }
                                }
                            }
                            chain.proceed()
                        }
                }
            }
            innerCls.declaredMethods.filter { it.name == "isIslandAnima2" }.forEach { m ->
                runCatching {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val inst = activeInstance
                            if (inst != null && inst.isActive() && inst.activeDownloadingPackages.isNotEmpty()) {
                                for (arg in chain.args) {
                                    if (arg != null && arg.javaClass.isArray && inst.isAnyTargetDownloading(arg)) {
                                        return@intercept true
                                    }
                                }
                            }
                            chain.proceed()
                        }
                }
            }
            innerCls.declaredMethods.filter { it.name == "isIslandExist" }.forEach { m ->
                runCatching {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val inst = activeInstance
                            if (inst != null && inst.isActive() && inst.activeDownloadingPackages.isNotEmpty()) {
                                return@intercept true
                            }
                            chain.proceed()
                        }
                }
            }
        }
    }

    private fun hookGestureProcessor(cl: ClassLoader) {
        val procCls = runCatching { Class.forName(CLASS_GESTURE_PROCESSOR, false, cl) }.getOrNull() ?: return
        if (!hookedClasses.add(procCls)) return
        for (mName in arrayOf("resetForToHomeFinished", "setSfAppToHomeAnimListener")) {
            procCls.declaredMethods.filter { it.name == mName }.forEach { m ->
                runCatching {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            activeInstance?.checkAndSetReturnToIsland(chain.thisObject)
                            chain.proceed()
                        }
                }
            }
        }
        module.log(Log.INFO, TAG, "Hooked VivoOtherActivityGestureProcessor for Download Exit Animation")
    }

    private fun checkAndSetReturnToIsland(processor: Any?) {
        if (!isActive() || activeDownloadingPackages.isEmpty() || processor == null) return
        runCatching {
            val taskInfo = getObjField(processor, "mRunningTaskInfo")
            if (taskInfo == null) {
                setBoolField(processor, "mIsReturnToIsland", true)
                return
            }
            val act = (getObjField(taskInfo, "realActivity") ?: getObjField(taskInfo, "baseActivity"))?.toString()
            if (act != null && activeDownloadingPackages.any { act.contains(it) }) {
                setBoolField(processor, "mIsReturnToIsland", true)
            }
        }
    }

    private fun ensureCurrentPackageSet(innerObj: Any?, pkg: String) {
        if (innerObj == null) return
        runCatching {
            val outer = getObjField(innerObj, "this$0") ?: return
            setObjField(outer, "mCurrentPackageName", pkg)
            val rect = getObjField(outer, "mIslandRectF") as? RectF
            if (rect == null || rect.isEmpty) {
                setObjField(outer, "mIslandRectF", RectF(400f, 30f, 680f, 120f))
            }
        }
    }

    private fun isAnyTargetDownloading(arr: Any?): Boolean {
        if (arr == null || !arr.javaClass.isArray) return false
        return runCatching {
            val len = ReflectArray.getLength(arr)
            for (i in 0 until len) {
                val item = ReflectArray.get(arr, i) ?: continue
                val str = (getObjField(item, "packageName") as? String)
                    ?: getObjField(item, "component")?.toString()
                    ?: continue
                if (activeDownloadingPackages.any { str.contains(it) }) return true
            }
            false
        }.getOrDefault(false)
    }

    private fun findField(cls: Class<*>, name: String): Field? {
        var cur: Class<*>? = cls
        while (cur != null) {
            runCatching { return cur.getDeclaredField(name).apply { isAccessible = true } }
            cur = cur.superclass
        }
        return null
    }

    private fun getObjField(obj: Any, name: String): Any? =
        runCatching { findField(obj.javaClass, name)?.get(obj) }.getOrNull()

    private fun setObjField(obj: Any, name: String, value: Any?) {
        runCatching { findField(obj.javaClass, name)?.set(obj, value) }
    }

    private fun setBoolField(obj: Any, name: String, value: Boolean) {
        runCatching { findField(obj.javaClass, name)?.setBoolean(obj, value) }
    }

    companion object {
        private const val TAG = "OriginHooks/IslandLauncher"
        private const val CLASS_VIVO_ISLAND_CONTROLLER = "com.android.quickstep.sysytemui.VivoIslandController"
        private const val CLASS_GESTURE_PROCESSOR =
            "com.android.quickstep.gesture.otheractivity.VivoOtherActivityGestureProcessor"
        const val ACTION_DOWNLOAD_STATE = "com.originhooks.action.ISLAND_DOWNLOAD_STATE"
        const val EXTRA_PACKAGE = "package"
        const val EXTRA_ACTIVE = "active"

        @Volatile private var activeInstance: IslandLauncherHook? = null
        private val hookedClasses: MutableSet<Class<*>> =
            Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    }
}
