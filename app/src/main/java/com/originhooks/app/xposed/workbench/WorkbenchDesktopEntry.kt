package com.originhooks.app.xposed.workbench

import android.app.ActivityManager
import android.app.Application
import android.app.Instrumentation
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.util.SparseArray
import android.view.SurfaceControl
import io.github.libxposed.api.XposedInterface
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * SystemUI entry broadcast receiver + leash/UI self-check + Launcher direct intercept.
 * Ported from FuckWB v2.1.6 DesktopEntry & LauncherEntryHook.
 */
internal object WorkbenchDesktopEntry {
    const val ACTION_ENTER_WORKBENCH = "com.originhooks.app.action.ENTER_WORKBENCH"
    private const val TAG = "OriginHooks.WB.Entry"
    private const val CONTROLLER = "com.android.wm.shell.vivomultitask.VivoMultiTaskController"
    private const val DRAG_MANAGER = "com.android.wm.shell.vivomultitask.VivoMultiTaskDragEventManager"
    private const val PROXY = "com.vivo.smartmultiwindow.SystemServicesProxy"
    private const val ENTER_FROM_LAUNCHER = 8
    private const val EXIT_REASON_BUTTON = 3
    private const val MAX_ENTER_RETRY = 2
    private const val MULTITASK_WINDOWING_MODE = 100
    private const val VERIFY_POLL_MS = 500L
    private const val VERIFY_WINDOW_MS = 3000L

    @Volatile
    private var controller: Any? = null
    @Volatile
    private var coordinator: Any? = null
    @Volatile
    private var moduleLoader: ClassLoader? = null

    private val installed = AtomicBoolean(false)
    private val lastEnter = AtomicLong(0L)
    private val repairChecked = AtomicBoolean(false)
    private val main = Handler(Looper.getMainLooper())

    fun install(
        module: XposedInterface,
        classLoader: ClassLoader,
        prefsProvider: () -> SharedPreferences?,
    ) {
        moduleLoader = classLoader
        WorkbenchClassWatch.watch(module, classLoader, CONTROLLER) { m, cls ->
            runCatching {
                val ctor = cls.declaredConstructors.maxByOrNull { it.parameterCount } ?: return@runCatching
                ctor.isAccessible = true
                m.hook(ctor).intercept { chain ->
                    val res = chain.proceed()
                    val self = chain.thisObject
                    controller = self
                    coordinator = runCatching {
                        self?.javaClass?.getMethod("getVivoMultiTaskHandler")?.invoke(self)
                    }.getOrNull()
                    m.log(Log.INFO, TAG, "Captured VivoMultiTaskController (coordinator=${coordinator != null})")
                    res
                }
            }
        }
        registerCurrentApplication(classLoader, prefsProvider)
        hookApplicationLifecycle(module, classLoader, prefsProvider)
        main.postDelayed({
            if (WorkbenchGates.isEnabled(prefsProvider)) {
                runOnShellDelayed(0L) {
                    if (resolveCoordinator(moduleLoader) != null) {
                        ensureLeash("startup")
                    }
                }
            }
        }, 2500L)
    }

    private fun registerCurrentApplication(
        classLoader: ClassLoader,
        prefsProvider: () -> SharedPreferences?,
    ) {
        runCatching {
            val at = Class.forName("android.app.ActivityThread")
                .getMethod("currentActivityThread").invoke(null)
            val app = at.javaClass.getMethod("getApplication").invoke(at) as? Application
            registerReceiver(app, classLoader, prefsProvider)
        }
    }

    private fun hookApplicationLifecycle(
        module: XposedInterface,
        classLoader: ClassLoader,
        prefsProvider: () -> SharedPreferences?,
    ) {
        runCatching {
            val attach = Application::class.java.getDeclaredMethod("attach", Context::class.java)
            attach.isAccessible = true
            module.hook(attach).intercept { chain ->
                val res = chain.proceed()
                registerReceiver(chain.thisObject as? Application, classLoader, prefsProvider)
                res
            }
        }
        runCatching {
            val onCreate = Instrumentation::class.java.getDeclaredMethod("callApplicationOnCreate", Application::class.java)
            onCreate.isAccessible = true
            module.hook(onCreate).intercept { chain ->
                val res = chain.proceed()
                registerReceiver(chain.args.firstOrNull() as? Application, classLoader, prefsProvider)
                res
            }
        }
    }

    private fun registerReceiver(
        app: Application?,
        classLoader: ClassLoader,
        prefsProvider: () -> SharedPreferences?,
    ) {
        if (app == null || !installed.compareAndSet(false, true)) return
        runCatching {
            app.registerReceiver(
                object : BroadcastReceiver() {
                    override fun onReceive(context: Context, intent: Intent) {
                        if (intent.action == ACTION_ENTER_WORKBENCH && WorkbenchGates.isEnabled(prefsProvider)) {
                            enter(context, classLoader)
                        }
                    }
                },
                IntentFilter(ACTION_ENTER_WORKBENCH),
                Context.RECEIVER_EXPORTED,
            )
            Log.i(TAG, "Registered Workbench desktop entry broadcast receiver")
        }.onFailure { err ->
            installed.set(false)
            Log.e(TAG, "Failed registering workbench broadcast receiver", err)
        }
    }

    private fun enter(context: Context, classLoader: ClassLoader) {
        val now = SystemClock.elapsedRealtime()
        val prev = lastEnter.get()
        if (now - prev < 1200L || !lastEnter.compareAndSet(prev, now)) return
        val dispatched = runOnShell {
            runCatching {
                enterInner(context, classLoader)
            }.onFailure { err ->
                lastEnter.set(0L)
                Log.e(TAG, "Workbench enter failed", err)
            }
        }
        if (!dispatched) {
            Log.w(TAG, "Shell executor unavailable; aborting workbench enter")
        }
    }

    private fun enterInner(context: Context, classLoader: ClassLoader) {
        val coord = resolveCoordinator(classLoader) ?: return
        if (boolOf(coord, "isVivoMultiTaskActive")) {
            runCatching {
                controller?.javaClass?.getMethod("exitFromVivoMultiTask", Int::class.javaPrimitiveType)
                    ?.invoke(controller, EXIT_REASON_BUTTON)
            }
            return
        }
        if (!ensureLeash("enter")) return
        if (!ensureWorkbenchUi(coord, context)) return
        callEnter(context, classLoader, ENTER_FROM_LAUNCHER)
        verifyEntered(context, classLoader, attempt = 1, elapsedMs = 0L)
    }

    private fun verifyEntered(context: Context, classLoader: ClassLoader, attempt: Int, elapsedMs: Long) {
        runOnShellDelayed(VERIFY_POLL_MS) {
            val coord = coordinator ?: return@runOnShellDelayed
            val active = boolOf(coord, "isVivoMultiTaskActive") ||
                boolOf(coord, "isInEnterPendingAnimation") ||
                boolOf(coord, "isVivoMultiTaskVisible") ||
                boolOf(coord, "isInPendingTransition")
            if (active) return@runOnShellDelayed
            val nextElapsed = elapsedMs + VERIFY_POLL_MS
            if (nextElapsed < VERIFY_WINDOW_MS) {
                verifyEntered(context, classLoader, attempt, nextElapsed)
                return@runOnShellDelayed
            }
            if (attempt > MAX_ENTER_RETRY) return@runOnShellDelayed
            callEnter(context, classLoader, ENTER_FROM_LAUNCHER)
            verifyEntered(context, classLoader, attempt + 1, 0L)
        }
    }

    private fun callEnter(context: Context, classLoader: ClassLoader, way: Int) {
        runCatching {
            val proxyCls = runCatching { Class.forName(PROXY, false, classLoader) }
                .getOrElse { Class.forName(PROXY, false, context.classLoader ?: ClassLoader.getSystemClassLoader()) }
            val inst = proxyCls.getMethod("getInstance", Context::class.java).invoke(null, context)
            proxyCls.getMethod("enterVivoMultiTask", Int::class.javaPrimitiveType).invoke(inst, way)
        }.onFailure { err ->
            Log.e(TAG, "enterVivoMultiTask($way) failed", err)
        }
    }

    private fun ensureWorkbenchUi(coord: Any, context: Context): Boolean = runCatching {
        val uiModel = coord.javaClass.getMethod("getVivoMultiTaskUiModel").invoke(coord) ?: return@runCatching false
        val leash = leashOf(coord) ?: return@runCatching false
        val rootInfo = coord.javaClass.getMethod("getMultiRootTaskInfo").invoke(coord) ?: return@runCatching false
        var uiMgr = uiModel.javaClass.getMethod("getVivoMultiTaskUiManager").invoke(uiModel)
        var surface = uiMgr?.let { surfaceOf(it) }
        if (uiMgr != null && surface != null) return@runCatching true

        val cfg = fieldOf(rootInfo, "configuration") as? Configuration ?: context.resources.configuration
        if (uiMgr == null) {
            uiModel.javaClass.getMethod(
                "recoveryAppWindowUi",
                SurfaceControl::class.java,
                ActivityManager.RunningTaskInfo::class.java,
                Int::class.javaPrimitiveType,
            ).invoke(uiModel, leash, rootInfo, ENTER_FROM_LAUNCHER)
            uiMgr = uiModel.javaClass.getMethod("getVivoMultiTaskUiManager").invoke(uiModel)
            surface = uiMgr?.let { surfaceOf(it) }
        }
        if (uiMgr != null && surface == null) {
            val mgrCtx = (fieldOf(uiMgr, "mContext") as? Context) ?: context
            uiMgr.javaClass.getMethod(
                "init",
                Context::class.java,
                Configuration::class.java,
                Boolean::class.javaPrimitiveType,
            ).invoke(uiMgr, mgrCtx, cfg, true)
            surface = surfaceOf(uiMgr)
        }
        uiMgr != null && surface != null
    }.getOrDefault(false)

    fun ensureLeash(reason: String): Boolean {
        val coord = resolveCoordinator(moduleLoader) ?: return false
        if (leashOf(coord) != null) return true
        if (!repairChecked.compareAndSet(false, true) && reason == "startup") return false
        return runCatching {
            val org = coord.javaClass.getMethod("getTaskOrganizer").invoke(coord) ?: return@runCatching false
            val tasks = fieldOf(org, "mTasks") as? SparseArray<*> ?: return@runCatching false
            var foundTask: ActivityManager.RunningTaskInfo? = null
            var foundLeash: SurfaceControl? = null
            for (i in 0 until tasks.size()) {
                val entry = tasks.valueAt(i) ?: continue
                val ti = entry.javaClass.getMethod("getTaskInfo").invoke(entry) as? ActivityManager.RunningTaskInfo
                    ?: continue
                val wm = runCatching {
                    ti.javaClass.getMethod("getWindowingMode").invoke(ti) as? Int
                }.getOrNull()
                if (wm == MULTITASK_WINDOWING_MODE) {
                    foundTask = ti
                    foundLeash = entry.javaClass.getMethod("getLeash").invoke(entry) as? SurfaceControl
                    break
                }
            }
            if (foundTask != null && foundLeash != null) {
                coord.javaClass.getMethod(
                    "onTaskAppeared",
                    ActivityManager.RunningTaskInfo::class.java,
                    SurfaceControl::class.java,
                ).invoke(coord, foundTask, foundLeash)
                leashOf(coord) != null
            } else {
                false
            }
        }.getOrDefault(false)
    }

    fun runOnShell(action: () -> Unit): Boolean {
        val exec = shellExecutor() ?: return false
        return runCatching {
            exec.javaClass.getMethod("execute", Runnable::class.java).invoke(exec, Runnable { action() })
            true
        }.getOrDefault(false)
    }

    private fun runOnShellDelayed(delayMs: Long, action: () -> Unit): Boolean {
        val exec = shellExecutor() ?: return false
        return runCatching {
            exec.javaClass.getMethod("executeDelayed", Runnable::class.java, Long::class.javaPrimitiveType)
                .invoke(exec, Runnable { action() }, delayMs)
            true
        }.getOrDefault(false)
    }

    private fun shellExecutor(): Any? = runCatching {
        if (controller == null) resolveCoordinator(moduleLoader)
        controller?.let { it.javaClass.getMethod("getRemoteCallExecutor").invoke(it) }
    }.getOrNull()

    private fun resolveCoordinator(classLoader: ClassLoader?): Any? {
        coordinator?.let { return it }
        val cl = classLoader ?: moduleLoader ?: ClassLoader.getSystemClassLoader()
        val found = runCatching {
            val cls = Class.forName(DRAG_MANAGER, false, cl)
            val inst = cls.getMethod("getInstance").invoke(null)
            val f = cls.getDeclaredField("mMultiTaskCoordinator").apply { isAccessible = true }
            f.get(inst)
        }.getOrNull() ?: return null
        coordinator = found
        controller = runCatching { found.javaClass.getMethod("getVivoMultiTaskController").invoke(found) }.getOrNull()
        return found
    }

    private fun leashOf(coord: Any): Any? = runCatching {
        coord.javaClass.getMethod("getMultiRootLeash").invoke(coord)
    }.getOrNull()

    private fun surfaceOf(uiManager: Any): Any? = runCatching {
        uiManager.javaClass.getMethod("getSurfaceControl").invoke(uiManager)
    }.getOrNull()

    private fun boolOf(obj: Any?, method: String): Boolean = runCatching {
        obj?.javaClass?.getMethod(method)?.invoke(obj) == true
    }.getOrDefault(false)

    private fun fieldOf(obj: Any?, name: String): Any? {
        if (obj == null) return null
        return runCatching {
            val f = obj.javaClass.getDeclaredField(name).apply { isAccessible = true }
            f.get(obj)
        }.getOrNull()
    }
}

internal object WorkbenchLauncherEntryHook {
    private const val TAG = "OriginHooks.WB.Launcher"
    private const val OWNER_PKG = com.originhooks.app.BuildConfig.APPLICATION_ID
    private const val SYSTEMUI_PKG = "com.android.systemui"

    fun install(
        module: XposedInterface,
        classLoader: ClassLoader,
        prefsProvider: () -> SharedPreferences?,
    ) {
        runCatching {
            val method = Class.forName("android.app.Instrumentation", false, classLoader)
                .declaredMethods
                .firstOrNull { it.name == "execStartActivity" && it.parameterTypes.size == 7 }
                ?: return@runCatching
            method.isAccessible = true
            module.hook(method).intercept { chain ->
                if (!WorkbenchGates.isEnabled(prefsProvider)) return@intercept chain.proceed()
                val intent = chain.args.firstOrNull { it is Intent } as? Intent
                val comp = intent?.component
                if (comp?.packageName == OWNER_PKG && comp.className.endsWith("WorkbenchEntryActivity")) {
                    val ctx = chain.args.firstOrNull { it is Context } as? Context
                    if (ctx != null) {
                        runCatching {
                            ctx.sendBroadcast(
                                Intent(WorkbenchDesktopEntry.ACTION_ENTER_WORKBENCH).setPackage(SYSTEMUI_PKG),
                            )
                        }
                    }
                    return@intercept null
                }
                chain.proceed()
            }
            module.log(Log.INFO, TAG, "Hooked Launcher Instrumentation.execStartActivity for zero-flash Workbench shortcut")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Launcher entry hook skipped: ${err.message}")
        }
    }
}
