package com.originhooks.app.xposed.workbench

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import android.view.MotionEvent
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.util.Locale

internal fun readWorkbenchSysProp(key: String): String = runCatching {
    val cls = Class.forName("android.os.SystemProperties")
    (cls.getMethod("get", String::class.java).invoke(null, key) as? String).orEmpty()
}.getOrDefault("")

internal fun isFoldOrTabletDevice(): Boolean {
    val type = readWorkbenchSysProp("ro.vivo.device.type").lowercase(Locale.ROOT)
    return listOf("fold", "flip", "tablet", "pad").any { type.contains(it) }
}

internal object WorkbenchEnterAngleRelaxer {
    private const val TAG = "OriginHooks.WB.Angle"

    fun install(
        module: XposedInterface,
        classLoader: ClassLoader,
        prefsProvider: () -> SharedPreferences?,
    ) {
        runCatching {
            val cls = try {
                Class.forName("com.android.wm.shell.vivomultitask.VivoMultiTaskGestureHelper", false, classLoader)
            } catch (_: ClassNotFoundException) {
                return
            }
            val method = cls.declaredMethods.firstOrNull {
                it.name == "passedAngleForEnterMultiTask" && it.parameterCount == 2
            } ?: return@runCatching
            method.isAccessible = true
            val downXField = cls.getDeclaredField("mTouchDownX").apply { isAccessible = true }
            val downYField = cls.getDeclaredField("mTouchDownY").apply { isAccessible = true }

            module.hook(method).intercept { chain ->
                if (!WorkbenchGates.isEnabled(prefsProvider)) return@intercept chain.proceed()
                val self = chain.thisObject ?: return@intercept chain.proceed()
                val curX = chain.args.getOrNull(0) as? Int ?: return@intercept chain.proceed()
                val curY = chain.args.getOrNull(1) as? Int ?: return@intercept chain.proceed()
                val dx = runCatching { curX - downXField.getInt(self) }.getOrNull() ?: return@intercept chain.proceed()
                val dy = runCatching { curY - downYField.getInt(self) }.getOrNull() ?: return@intercept chain.proceed()
                if (dx > 0 || dy > 0 || (dx >= 0 && dy >= 0)) {
                    chain.proceed()
                } else {
                    true
                }
            }
            module.log(Log.INFO, TAG, "Hooked passedAngleForEnterMultiTask")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Angle relaxer skipped: ${err.message}")
        }
    }
}

internal object WorkbenchFoldStateForcer {
    private const val TAG = "OriginHooks.WB.Fold"
    private const val COORDINATOR = "com.android.wm.shell.vivomultitask.VivoMultiTaskCoordinator"

    fun install(
        module: XposedInterface,
        classLoader: ClassLoader,
        prefsProvider: () -> SharedPreferences?,
    ) {
        if (isFoldOrTabletDevice()) return
        WorkbenchClassWatch.watch(module, classLoader, COORDINATOR) { m, cls ->
            hookCoordinator(m, cls, classLoader, prefsProvider)
        }
    }

    private fun hookCoordinator(
        module: XposedInterface,
        cls: Class<*>,
        classLoader: ClassLoader,
        prefsProvider: () -> SharedPreferences?,
    ) {
        runCatching {
            val foldField: Field? = runCatching {
                cls.getDeclaredField("mIsFolded").apply { isAccessible = true }
            }.getOrNull()

            cls.declaredMethods
                .firstOrNull { it.name == "getFoldState" && it.parameterCount == 0 }
                ?.let { method ->
                    method.isAccessible = true
                    module.hook(method).intercept { chain ->
                        if (!WorkbenchGates.isLayoutActive(prefsProvider)) return@intercept chain.proceed()
                        if (foldField != null) {
                            runCatching { foldField.setBoolean(chain.thisObject, false) }
                        }
                        false
                    }
                    module.log(Log.INFO, TAG, "Hooked getFoldState() -> false")
                }

            val listenerCls = findDeviceStateListener(cls, classLoader)
            if (listenerCls != null && foldField != null) {
                val onChanged = listenerCls.declaredMethods.firstOrNull { it.name == "onDeviceStateChanged" }
                val outerField = listenerCls.declaredFields.firstOrNull { it.type == cls }
                if (onChanged != null && outerField != null) {
                    onChanged.isAccessible = true
                    outerField.isAccessible = true
                    module.hook(onChanged).intercept { chain ->
                        if (!WorkbenchGates.isLayoutActive(prefsProvider)) return@intercept chain.proceed()
                        val ok = runCatching {
                            val outer = outerField.get(chain.thisObject)
                            if (outer != null) foldField.setBoolean(outer, false)
                        }.isSuccess
                        if (ok) null else chain.proceed()
                    }
                }
            }

            if (foldField != null) {
                for (ctor in cls.declaredConstructors) {
                    ctor.isAccessible = true
                    module.hook(ctor).intercept { chain ->
                        val res = chain.proceed()
                        if (WorkbenchGates.isLayoutActive(prefsProvider)) {
                            runCatching { foldField.setBoolean(chain.thisObject, false) }
                        }
                        res
                    }
                }
                cls.declaredMethods
                    .firstOrNull { it.name == "onDisplayConfigurationChanged" }
                    ?.let { m ->
                        m.isAccessible = true
                        module.hook(m).intercept { chain ->
                            if (WorkbenchGates.isLayoutActive(prefsProvider)) {
                                runCatching { foldField.setBoolean(chain.thisObject, false) }
                            }
                            chain.proceed()
                        }
                    }
            }
        }.onFailure { err ->
            module.log(Log.ERROR, TAG, "Failed hooking FoldStateForcer", err)
        }
    }

    private fun findDeviceStateListener(cls: Class<*>, classLoader: ClassLoader): Class<*>? {
        for (inner in cls.declaredClasses) {
            if (inner.declaredMethods.any { it.name == "onDeviceStateChanged" }) {
                return inner
            }
        }
        for (i in 1..30) {
            val candidate = runCatching { Class.forName("${cls.name}\$$i", false, classLoader) }.getOrNull()
                ?: continue
            if (candidate.declaredMethods.any { it.name == "onDeviceStateChanged" }) {
                return candidate
            }
        }
        return null
    }
}

internal object WorkbenchGestureEnterFallback {
    private const val TAG = "OriginHooks.WB.Fallback"
    private const val HELPER = "com.android.wm.shell.vivomultitask.VivoMultiTaskGestureHelper"

    fun install(
        module: XposedInterface,
        classLoader: ClassLoader,
        prefsProvider: () -> SharedPreferences?,
    ) {
        val type = readWorkbenchSysProp("ro.vivo.device.type").lowercase(Locale.ROOT)
        if (type in setOf("foldable", "flip", "tablet")) return

        WorkbenchClassWatch.watch(module, classLoader, HELPER) { m, cls ->
            hookHelper(m, cls, prefsProvider)
        }
    }

    private fun hookHelper(
        module: XposedInterface,
        cls: Class<*>,
        prefsProvider: () -> SharedPreferences?,
    ) {
        runCatching {
            val method = cls.declaredMethods.firstOrNull { it.name == "onSlideEnterUpOrCancel" }
                ?: return@runCatching
            method.isAccessible = true
            val startedField = cls.getDeclaredField("mGestureEnterStarted").apply { isAccessible = true }
            val contextField = cls.getDeclaredField("mContext").apply { isAccessible = true }
            val coordField = cls.getDeclaredField("mMultiTaskCoordinator").apply { isAccessible = true }
            val downXField = cls.getDeclaredField("mTouchDownX").apply { isAccessible = true }
            val downYField = cls.getDeclaredField("mTouchDownY").apply { isAccessible = true }

            module.hook(method).intercept { chain ->
                if (!WorkbenchGates.isEnabled(prefsProvider)) return@intercept chain.proceed()
                val self = chain.thisObject
                val started = runCatching { startedField.getBoolean(self) }.getOrDefault(false)
                val ctx = runCatching { contextField.get(self) }.getOrNull()
                val coord = runCatching { coordField.get(self) }.getOrNull()
                val inward = runCatching {
                    val downX = downXField.getInt(self)
                    val downY = downYField.getInt(self)
                    val ev = chain.args.getOrNull(1) as? MotionEvent
                    if (ev == null || (downX == 0 && downY == 0)) {
                        false
                    } else {
                        val dx = downX - ev.x
                        val dy = downY - ev.y
                        dx > 0f && dy > 0f && (dx + dy) > 150f
                    }
                }.getOrDefault(false)

                val result = chain.proceed()
                val alreadyInWorkbench = coord != null && (
                    invokeBool(coord, "isVivoMultiTaskActive") ||
                        invokeBool(coord, "isVivoMultiTaskVisible") ||
                        invokeBool(coord, "isInVivoMultiTaskMode")
                    )

                if (!alreadyInWorkbench && (started || inward) && ctx != null && coord != null && self != null) {
                    if (!WorkbenchAppFilterHook.isUiForegroundAllowed(ctx as? Context)) {
                        return@intercept result
                    }
                    val cl = cls.classLoader ?: ClassLoader.getSystemClassLoader()
                    val t = Thread({
                        runCatching { Thread.sleep(400L) }
                        if (!WorkbenchGates.isEnabled(prefsProvider)) return@Thread
                        val active = invokeBool(coord, "isVivoMultiTaskActive") ||
                            invokeBool(coord, "isInEnterPendingAnimation") ||
                            invokeBool(coord, "isVivoMultiTaskVisible") ||
                            invokeBool(coord, "isInPendingTransition")
                        if (active) return@Thread
                        val way = if (fromLauncher(self)) 8 else 1
                        WorkbenchDesktopEntry.runOnShell {
                            if (WorkbenchDesktopEntry.ensureLeash("gesture")) {
                                enterDirectly(ctx, cl, way)
                            }
                        }
                    }, "originhooks-wb-fallback")
                    t.isDaemon = true
                    t.start()
                }
                result
            }
            module.log(Log.INFO, TAG, "Hooked onSlideEnterUpOrCancel fallback")
        }.onFailure { err ->
            module.log(Log.ERROR, TAG, "Failed hooking gesture enter fallback", err)
        }
    }

    private fun enterDirectly(ctx: Any, classLoader: ClassLoader, way: Int): Boolean = runCatching {
        val proxyCls = Class.forName("com.vivo.smartmultiwindow.SystemServicesProxy", false, classLoader)
        val inst = proxyCls.getMethod("getInstance", Context::class.java).invoke(null, ctx)
        proxyCls.getMethod("enterVivoMultiTask", Int::class.javaPrimitiveType).invoke(inst, way)
        true
    }.getOrDefault(false)

    private fun fromLauncher(helper: Any): Boolean = runCatching {
        val f = helper.javaClass.getDeclaredField("mEnterMultiTaskTarget").apply { isAccessible = true }
        val target = f.get(helper) ?: return@runCatching false
        val taskInfo = runCatching { target.javaClass.getField("taskInfo").get(target) }
            .getOrElse { target.javaClass.getMethod("getTaskInfo").invoke(target) }
            ?: return@runCatching false
        val activityType = taskInfo.javaClass.getMethod("getActivityType").invoke(taskInfo) as? Int
        activityType == 2
    }.getOrDefault(false)

    private fun invokeBool(obj: Any, methodName: String): Boolean = runCatching {
        val m = obj.javaClass.getDeclaredMethod(methodName).apply { isAccessible = true }
        (m.invoke(obj) as? Boolean) == true
    }.getOrDefault(false)
}
