package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Modifier

/**
 * Feature #18 (system_server): Multiple Floating Windows + Optional Pad Freeform Bounds.
 *
 * Combines:
 * - VivoTool's multi-freeform engine for both Android 15 (OriginOS 5) and Android 16 (OriginOS 6)
 *   with a live 2..10 simultaneous visible floating windows limit.
 * - Mooga's Pad Freeform Bounds toggle (temporarily sets VivoFreeformUtils.sIsPadDevice = true
 *   while VivoFreeformTaskBoundsHelper.getFreeformDefaultBounds runs).
 */
class MultiFreeformHook(
    private val module: XposedModule,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_MULTI_FREEFORM)

    @Volatile private var enabled: Boolean = false
    @Volatile private var maxWindows: Int = 2
    @Volatile private var padBoundsEnabled: Boolean = false

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader) {
        reloadConfig()
        val utilsCls = runCatching { Class.forName(CLS_UTILS, false, classLoader) }.getOrNull()
        val controllerCls = runCatching { Class.forName(CLS_CONTROLLER, false, classLoader) }.getOrNull()
        val boundsCls = runCatching { Class.forName(CLS_BOUNDS_HELPER, false, classLoader) }.getOrNull()

        if (utilsCls != null) {
            hookNotSupportMulti(utilsCls)
        }
        if (controllerCls != null) {
            if (Build.VERSION.SDK_INT >= 36) {
                hookControllerAndroid16(controllerCls)
            } else {
                hookControllerAndroid15(controllerCls)
            }
        }
        if (utilsCls != null && boundsCls != null) {
            hookPadDefaultBounds(utilsCls, boundsCls)
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_MULTI_FREEFORM_LIMIT ||
            key == HookPreferences.KEY_MULTI_FREEFORM_PAD_BOUNDS
        ) {
            reloadConfig()
        }
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        if (prefs == null) {
            enabled = false
            return
        }
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        maxWindows = runCatching {
            prefs.getInt(HookPreferences.KEY_MULTI_FREEFORM_LIMIT, 2).coerceIn(2, 10)
        }.getOrDefault(2)
        padBoundsEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_MULTI_FREEFORM_PAD_BOUNDS, false)
        }.getOrDefault(false)
    }

    private fun hookNotSupportMulti(utilsCls: Class<*>) {
        var count = 0
        for (m in utilsCls.declaredMethods) {
            if (m.name != "notSupportMultiVisibleFreeform") continue
            if (m.returnType != Boolean::class.javaPrimitiveType && m.returnType != Boolean::class.javaObjectType) {
                continue
            }
            runCatching {
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (enabled) return@intercept false
                        chain.proceed()
                    }
                count++
            }
        }
        if (count > 0) {
            module.log(Log.INFO, TAG, "Hooked VivoFreeformUtils.notSupportMultiVisibleFreeform ($count overloads)")
        }
    }

    private fun hookControllerAndroid16(controllerCls: Class<*>) {
        var hookedQuota = false
        for (m in controllerCls.declaredMethods) {
            if (m.name == "getVivoFreeformTasksMaxShowNum" &&
                !Modifier.isStatic(m.modifiers) &&
                m.returnType == Int::class.javaPrimitiveType &&
                m.parameterCount == 2 &&
                m.parameterTypes[0] == Int::class.javaPrimitiveType &&
                m.parameterTypes[1].name == CLS_DISPLAY_AREA
            ) {
                runCatching {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val limit = maxWindows
                            if (enabled && limit > 2 && chain.getArg(0) == 0 && chain.getArg(1) != null) {
                                return@intercept limit
                            }
                            chain.proceed()
                        }
                    hookedQuota = true
                }
            }
        }
        if (hookedQuota) {
            for (m in controllerCls.declaredMethods) {
                if (m.name == "minimizeCurrentVisibleFreeformTaskIfNeed" ||
                    m.name == "minimizeGameFreeformIfNeed"
                ) {
                    runCatching { module.deoptimize(m) }
                }
            }
            module.log(Log.INFO, TAG, "Hooked Android 16 getVivoFreeformTasksMaxShowNum (limit 2..10)")
        } else {
            // Fallback in case an OS 6 build lacks getVivoFreeformTasksMaxShowNum
            hookControllerAndroid15(controllerCls)
        }
    }

    private fun hookControllerAndroid15(controllerCls: Class<*>) {
        var count = 0
        for (m in controllerCls.declaredMethods) {
            if (m.name != "minimizeCurrentVisibleFreeformTaskIfNeed") continue
            if (m.returnType != Void.TYPE) continue
            runCatching {
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (!enabled) return@intercept chain.proceed()
                        val limit = maxWindows
                        if (limit <= 2) return@intercept chain.proceed()

                        val controller = chain.thisObject ?: return@intercept chain.proceed()
                        val tasksField = runCatching {
                            controller.javaClass.getDeclaredField("mVivoFreeformTasks").apply { isAccessible = true }
                        }.getOrNull()
                        val tasksList = runCatching { tasksField?.get(controller) as? List<*> }.getOrNull()
                            ?: return@intercept null

                        val visiblePairs = ArrayList<Pair<Any, Any>>()
                        val isVisibleMethod = runCatching {
                            controller.javaClass.methods.firstOrNull {
                                it.name == "isVisibleFreeformTask" && it.parameterCount == 1
                            }
                        }.getOrNull()
                        for (idx in tasksList.size - 1 downTo 0) {
                            val item = tasksList[idx] ?: continue
                            val task = runCatching {
                                item.javaClass.getMethod("getTask").invoke(item)
                            }.getOrNull() ?: continue
                            val visible = runCatching {
                                isVisibleMethod?.invoke(controller, task) as? Boolean ?: false
                            }.getOrDefault(false)
                            if (visible) {
                                val topAct = runCatching {
                                    task.javaClass.getMethod("getTopMostActivity").invoke(task)
                                }.getOrNull()
                                if (topAct != null) {
                                    visiblePairs.add(task to topAct)
                                }
                            }
                        }

                        val reserveOne = (runCatching { chain.getArg(0) as? Boolean }.getOrNull() == true)
                        val allowedCount = if (reserveOne) (limit - 1).coerceAtLeast(1) else limit
                        if (visiblePairs.size <= allowedCount) {
                            return@intercept null
                        }

                        val excess = visiblePairs.size - allowedCount
                        val wmService = runCatching {
                            controller.javaClass.getDeclaredField("mWmService")
                                .apply { isAccessible = true }.get(controller)
                        }.getOrNull()
                        val atmService = runCatching {
                            wmService?.javaClass?.getDeclaredField("mAtmService")
                                ?.apply { isAccessible = true }?.get(wmService)
                        }.getOrNull()

                        val minimizeMethod = atmService?.javaClass?.methods?.firstOrNull {
                            it.name == "miniMizeWindowVivoFreeformMode" && it.parameterCount == 2
                        }

                        for (i in 0 until excess) {
                            val targetIdx = (visiblePairs.size - 1) - i
                            if (targetIdx !in visiblePairs.indices) continue
                            val (task, topAct) = visiblePairs[targetIdx]
                            runCatching {
                                task.javaClass.getDeclaredField("mFreeFormLayerBoost")
                                    .apply { isAccessible = true }
                                    .setBoolean(task, false)
                            }
                            val appToken = runCatching {
                                topAct.javaClass.getDeclaredField("appToken")
                                    .apply { isAccessible = true }
                                    .get(topAct) as? IBinder
                            }.getOrNull()
                            if (appToken != null && atmService != null && minimizeMethod != null) {
                                runCatching { minimizeMethod.invoke(atmService, appToken, true) }
                            }
                        }
                        null
                    }
                count++
            }
        }
        if (count > 0) {
            module.log(Log.INFO, TAG, "Hooked Android 15 minimizeCurrentVisibleFreeformTaskIfNeed ($count overloads)")
        }
    }

    private fun hookPadDefaultBounds(utilsCls: Class<*>, boundsCls: Class<*>) {
        val padField = runCatching {
            utilsCls.getDeclaredField("sIsPadDevice").apply { isAccessible = true }
        }.getOrNull() ?: return

        var count = 0
        for (m in boundsCls.declaredMethods) {
            if (m.name != "getFreeformDefaultBounds") continue
            runCatching {
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (!enabled || !padBoundsEnabled) {
                            return@intercept chain.proceed()
                        }
                        var prev: Boolean? = null
                        runCatching {
                            prev = padField.getBoolean(null)
                            padField.setBoolean(null, true)
                        }
                        try {
                            chain.proceed()
                        } finally {
                            prev?.let { orig ->
                                runCatching { padField.setBoolean(null, orig) }
                            }
                        }
                    }
                count++
            }
        }
        if (count > 0) {
            module.log(Log.INFO, TAG, "Hooked VivoFreeformTaskBoundsHelper.getFreeformDefaultBounds ($count overloads)")
        }
    }

    companion object {
        private const val TAG = "OriginHooks/MultiFreeform"
        private const val CLS_UTILS = "com.android.server.wm.VivoFreeformUtils"
        private const val CLS_CONTROLLER = "com.android.server.wm.VivoFreeformTaskController"
        private const val CLS_BOUNDS_HELPER = "com.android.server.wm.VivoFreeformTaskBoundsHelper"
        private const val CLS_DISPLAY_AREA = "com.android.server.wm.TaskDisplayArea"
    }
}
