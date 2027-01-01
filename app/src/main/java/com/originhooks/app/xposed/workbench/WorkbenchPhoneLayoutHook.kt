package com.originhooks.app.xposed.workbench

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Point
import android.graphics.Rect
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.widget.AdapterView
import android.widget.TextView
import android.widget.Toast
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.Collections
import java.util.Locale
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Full bar-phone layout calibration, layout lock, strip synchronization,
 * exit button relocation, and top-pill layout/exit menu hooks for Atom Workbench.
 * Ported from FuckWB v2.1.6 PhoneLayoutHook.
 */
internal object WorkbenchPhoneLayoutHook {
    private const val TAG = "OriginHooks.WB.Layout"
    private const val COORD = "com.android.wm.shell.vivomultitask.VivoMultiTaskCoordinator"
    private const val EXIT_VIEW = "com.android.wm.shell.vivomultitask.vivomultitaskui.VivoMultiTaskExitView"
    private const val LOC = "com.android.wm.shell.vivomultitask.vivomultitaskui.VivoMultiTaskLocationManager"
    private const val MENU = "com.android.wm.shell.common.split.vivo.ListPopMenuView"
    private const val STATE = "com.android.wm.shell.vivomultitask.VivoMultiTaskState"
    private const val UI = "com.android.wm.shell.vivomultitask.vivomultitaskui.VivoMultiTaskUiModel"
    private const val UI_MANAGER = "com.android.wm.shell.vivomultitask.VivoMultiTaskUiManager"
    private const val UTIL = "com.android.wm.shell.vivomultitask.vivomultitaskui.VivoMultiTaskUiUtil"
    private const val HELPER = "com.android.wm.shell.vivomultitask.utils.VivoMultiTaskHelper"
    private const val POINT_INFO = "com.android.wm.shell.vivomultitask.vivomultitaskui.VivoMultiTaskPointInfo"

    private const val MENU_TYPE = "originhooks_wb_switch_layout"
    private const val EXIT_MENU_TYPE = "originhooks_wb_exit_workbench"

    @Volatile
    private var installed = false

    private val scope = ThreadLocal<Frame?>()
    private val allowManualSwitch = ThreadLocal<Boolean>()
    private val menuItems: MutableMap<Any, Any> = Collections.synchronizedMap(WeakHashMap())
    private val exitMenuItems: MutableMap<Any, Any> = Collections.synchronizedMap(WeakHashMap())
    private val manualLayouts: MutableMap<Any, Boolean> = Collections.synchronizedMap(WeakHashMap())

    private data class Frame(
        val ctx: Context,
        val w: Int,
        val h: Int,
        val rotation: Int,
    ) {
        val portrait: Boolean get() = rotation == 0 || rotation == 2
    }

    fun install(
        module: XposedInterface,
        classLoader: ClassLoader,
        prefsProvider: () -> SharedPreferences?,
    ) {
        if (isFoldOrTabletDevice()) return
        WorkbenchClassWatch.watch(module, classLoader, LOC) { m, cls ->
            installLocationHooks(m, cls, prefsProvider)
        }
    }

    private fun installLocationHooks(
        module: XposedInterface,
        locCls: Class<*>,
        prefsProvider: () -> SharedPreferences?,
    ) {
        if (installed) return
        synchronized(this) {
            if (installed) return
            runCatching {
                val cl = locCls.classLoader ?: return@runCatching
                val stateCls = Class.forName(STATE, false, cl)
                val utilCls = Class.forName(UTIL, false, cl)
                val contextField = field(locCls, "mContext")
                val getBound = utilCls.getMethod("getVivoMultiTaskBound")
                val getTopActivityBounds = stateCls.getMethod("getTopActivityBounds")
                val getTaskAspectRatio = stateCls.getMethod("getTaskAspectRatio")
                val isPcRemote = utilCls.getMethod("isPCRemoteControlApp", stateCls)
                val findClosestRatio = locCls.getMethod("findClosestRatio", Float::class.javaPrimitiveType)

                fun resolveFrame(locObj: Any): Frame {
                    scope.get()?.let { return it }
                    val ctx = contextField.get(locObj) as Context
                    val rect = getBound.invoke(null) as Rect
                    require(rect.width() > 0 && rect.height() > 0)
                    return Frame(ctx, rect.width(), rect.height(), rotation(ctx.resources.configuration))
                }

                fun computeChildSize(
                    locObj: Any,
                    stateObj: Any?,
                    portrait: Boolean,
                    topBottom: Boolean,
                ): Point {
                    val f = resolveFrame(locObj)
                    if (stateObj == null) {
                        return WorkbenchPhoneLayout.normalChildSize(f.ctx, portrait, topBottom, f.w, f.h)
                    }
                    val bounds = getTopActivityBounds.invoke(stateObj) as Rect
                    if (bounds.width() <= 0 || bounds.height() <= 0) {
                        return WorkbenchPhoneLayout.normalChildSize(f.ctx, portrait, topBottom, f.w, f.h)
                    }
                    val taskPortrait = bounds.height() > bounds.width()
                    val rawRatio = runCatching { (getTaskAspectRatio.invoke(stateObj) as Number).toFloat() }
                        .getOrDefault(Float.NaN)
                    val safeRatio = WorkbenchPhoneLayout.safeTaskRatio(bounds, taskPortrait, rawRatio)
                    val landRatio = if (!topBottom && !taskPortrait) {
                        val isPc = runCatching { isPcRemote.invoke(null, stateObj) == true }.getOrDefault(false)
                        if (isPc) {
                            val closest = runCatching {
                                (findClosestRatio.invoke(locObj, safeRatio) as Number).toFloat()
                            }.getOrDefault(safeRatio)
                            if (!closest.isNaN() && !closest.isInfinite() && closest > 0f) closest else safeRatio
                        } else {
                            safeRatio
                        }
                    } else {
                        safeRatio
                    }
                    return WorkbenchPhoneLayout.childSize(
                        f.ctx,
                        portrait,
                        topBottom,
                        f.w,
                        f.h,
                        taskPortrait,
                        safeRatio,
                        landRatio,
                    )
                }

                fun computeChildSizes(
                    locObj: Any,
                    states: List<*>,
                    portrait: Boolean,
                    topBottom: Boolean,
                ): List<Point> {
                    require(states.size <= 4)
                    return states.map { computeChildSize(locObj, it, portrait, topBottom) }
                }

                fun computeChildPoints(
                    locObj: Any,
                    states: List<*>,
                    portrait: Boolean,
                    topBottom: Boolean,
                ): ArrayList<Any> {
                    val f = resolveFrame(locObj)
                    val sizes = computeChildSizes(locObj, states, portrait, topBottom)
                    return WorkbenchPhoneLayout.childPointInfos(cl, f.ctx, sizes, portrait, topBottom, f.w, f.h)
                }

                var hookedCount = 0
                fun replace(
                    name: String,
                    params: Array<Class<*>>,
                    handler: (Any, List<Any?>) -> Any?,
                ) {
                    runCatching {
                        val m = locCls.getDeclaredMethod(name, *params)
                        m.isAccessible = true
                        val errCount = AtomicInteger()
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (!WorkbenchGates.isLayoutActive(prefsProvider)) return@intercept chain.proceed()
                                val self = chain.thisObject ?: return@intercept chain.proceed()
                                val out = runCatching { handler(self, chain.args) }.onFailure { err ->
                                    if (errCount.incrementAndGet() <= 3) {
                                        module.log(Log.WARN, TAG, "$name fallback: ${err.message}")
                                    }
                                }.getOrNull()
                                out ?: chain.proceed()
                            }
                        hookedCount++
                    }.onFailure { err ->
                        module.log(Log.WARN, TAG, "Skip hook $name: ${err.message}")
                    }
                }

                val boolT = Boolean::class.javaPrimitiveType!!
                val intT = Int::class.javaPrimitiveType!!

                for (topBottom in listOf(false, true)) {
                    val suffix = if (topBottom) "TopBottom" else "LeftRight"
                    replace("getMainTaskPointInfo$suffix", arrayOf(stateCls, boolT)) { self, args ->
                        val f = resolveFrame(self)
                        val portrait = args[1] as Boolean
                        val bounds = getTopActivityBounds.invoke(args[0]) as Rect
                        val rect = WorkbenchPhoneLayout.mainTaskRect(f.ctx, portrait, topBottom, f.w, f.h, bounds)
                        WorkbenchPhoneLayout.toPointInfo(cl, rect)
                    }
                    replace("getPointInfoList$suffix", arrayOf(List::class.java, boolT)) { self, args ->
                        @Suppress("UNCHECKED_CAST")
                        val states = args[0] as List<*>
                        val portrait = args[1] as Boolean
                        computeChildPoints(self, states, portrait, topBottom)
                    }
                    for (isWidth in listOf(false, true)) {
                        val dim = if (isWidth) "Width" else "Height"
                        replace("getVivoMultiTask$dim$suffix", arrayOf(stateCls, boolT)) { self, args ->
                            val pt = computeChildSize(self, args[0], args[1] as Boolean, topBottom)
                            if (isWidth) pt.x else pt.y
                        }
                    }
                    replace("getTopOffset$suffix", arrayOf(List::class.java, intT, boolT)) { self, args ->
                        val f = resolveFrame(self)
                        val states = args[0] as List<*>
                        val idx = args[1] as Int
                        val portrait = args[2] as Boolean
                        val sizes = computeChildSizes(self, states, portrait, topBottom)
                        WorkbenchPhoneLayout.childOffset(f.ctx, sizes, portrait, topBottom, f.w, f.h, idx)
                    }
                }

                replace("getMainTaskPointInfo", arrayOf(stateCls, boolT, boolT)) { self, args ->
                    val f = resolveFrame(self)
                    val bounds = getTopActivityBounds.invoke(args[0]) as Rect
                    val portrait = args[1] as Boolean
                    val topBottom = args[2] as Boolean
                    val rect = WorkbenchPhoneLayout.mainTaskRect(f.ctx, portrait, topBottom, f.w, f.h, bounds)
                    WorkbenchPhoneLayout.toPointInfo(cl, rect)
                }
                replace("getPointInfoList", arrayOf(List::class.java, boolT, boolT)) { self, args ->
                    computeChildPoints(self, args[0] as List<*>, args[1] as Boolean, args[2] as Boolean)
                }
                replace("getPointInfoLeftRight", arrayOf(ArrayList::class.java, intT, boolT)) { self, args ->
                    val pts = computeChildPoints(self, args[0] as List<*>, args[2] as Boolean, false)
                    pts.getOrNull(args[1] as Int)
                }

                val simpleGetters = listOf(
                    "getVerticalNormalItemWidth",
                    "getVerticalNormalItemHeight",
                    "getTopBottomItemNormalWidth",
                    "getTopBottomItemNormalHeight",
                    "getHorizontalNormalItemWidth",
                    "getHorizontalNormalItemHeight",
                    "getHorizontalTopMargin",
                    "getHorizontalRecyclerviewSurfaceHeight",
                    "getHorizontalRecyclerviewHeight",
                    "getVerticalLeftOffset",
                    "getVerticalRecyclerviewWidth",
                    "getVerticalPerspectiveHeight",
                    "getHorizontalPerspectiveWidth",
                )
                for (name in simpleGetters) {
                    replace(name, arrayOf(boolT)) { self, args ->
                        val f = resolveFrame(self)
                        val portrait = args[0] as Boolean
                        when (name) {
                            "getVerticalNormalItemWidth" -> WorkbenchPhoneLayout.verticalNormalItemWidth(f.ctx, portrait, f.w, f.h)
                            "getVerticalNormalItemHeight" -> WorkbenchPhoneLayout.verticalNormalItemHeight(f.ctx, portrait, f.w, f.h)
                            "getTopBottomItemNormalWidth", "getHorizontalNormalItemWidth" ->
                                WorkbenchPhoneLayout.topBottomItemNormalWidth(f.ctx, portrait, f.w, f.h)
                            "getTopBottomItemNormalHeight", "getHorizontalNormalItemHeight" ->
                                WorkbenchPhoneLayout.topBottomItemNormalHeight(f.ctx, portrait, f.w, f.h)
                            "getHorizontalTopMargin" -> WorkbenchPhoneLayout.horizontalTopMargin(f.ctx, portrait)
                            "getHorizontalRecyclerviewSurfaceHeight", "getHorizontalRecyclerviewHeight" ->
                                WorkbenchPhoneLayout.horizontalRecyclerviewSurfaceHeight(f.ctx, portrait, f.w, f.h)
                            "getVerticalLeftOffset" -> WorkbenchPhoneLayout.verticalLeftOffset(f.ctx, portrait)
                            "getVerticalRecyclerviewWidth" -> WorkbenchPhoneLayout.verticalRecyclerviewWidth(f.ctx, portrait, f.w, f.h)
                            "getVerticalPerspectiveHeight" -> WorkbenchPhoneLayout.displayHeight(portrait, f.w, f.h)
                            "getHorizontalPerspectiveWidth" -> WorkbenchPhoneLayout.displayWidth(portrait, f.w, f.h)
                            else -> null
                        }
                    }
                }

                for (topBottom in listOf(false, true)) {
                    val suffix = if (topBottom) "TopBottom" else "LeftRight"
                    val methodName = "getPerspectiveRatio$suffix"
                    val hasOs7Sig = runCatching {
                        locCls.getDeclaredMethod(methodName, intT, boolT)
                    }.isSuccess
                    if (hasOs7Sig) {
                        replace(methodName, arrayOf(intT, boolT)) { self, args ->
                            val f = resolveFrame(self)
                            val portrait = (args.getOrNull(1) as? Boolean) ?: f.portrait
                            val normal = WorkbenchPhoneLayout.normalChildSize(f.ctx, portrait, topBottom, f.w, f.h)
                            WorkbenchPhoneLayout.perspectiveRatio(
                                f.ctx,
                                portrait,
                                topBottom,
                                if (topBottom) normal.y else normal.x,
                            )
                        }
                    } else {
                        replace(methodName, arrayOf(intT)) { self, _ ->
                            val f = resolveFrame(self)
                            val normal = WorkbenchPhoneLayout.normalChildSize(f.ctx, f.portrait, topBottom, f.w, f.h)
                            WorkbenchPhoneLayout.perspectiveRatio(
                                f.ctx,
                                f.portrait,
                                topBottom,
                                if (topBottom) normal.y else normal.x,
                            )
                        }
                    }
                }

                installUiScopes(module, cl, getBound, prefsProvider)
                installTopBottomStatePositionReapply(module, cl, getBound, prefsProvider)
                installNullPointInfoGuard(module, cl, getBound, prefsProvider)
                installLayoutStateLock(module, cl, prefsProvider)
                installStripSynchronization(module, cl, prefsProvider)
                installExitButtonRelocation(module, cl, prefsProvider)
                WorkbenchAppPicker.install(module, cl, prefsProvider)
                installLayoutMenu(module, cl, prefsProvider)

                installed = true
                module.log(Log.INFO, TAG, "Phone layout hooks installed (count=$hookedCount)")
            }.onFailure { err ->
                module.log(Log.ERROR, TAG, "Failed installing PhoneLayoutHook", err)
            }
        }
    }

    private fun installUiScopes(
        module: XposedInterface,
        classLoader: ClassLoader,
        getBound: Method,
        prefsProvider: () -> SharedPreferences?,
    ) {
        WorkbenchClassWatch.watch(module, classLoader, COORD) { m, cls ->
            runCatching {
                val method = cls.getDeclaredMethod(
                    "onDisplayConfigurationChanged",
                    Int::class.javaPrimitiveType,
                    Configuration::class.java,
                )
                method.isAccessible = true
                m.hook(method).intercept { chain ->
                    if (!WorkbenchGates.isLayoutActive(prefsProvider)) return@intercept chain.proceed()
                    val prev = scope.get()
                    val next = runCatching {
                        val cfg = chain.args[1] as Configuration
                        val self = chain.thisObject!!
                        val ctx = field(cls, "mContext").get(self) as Context
                        val bounds = windowBounds(cfg)
                        require(bounds.width() > 0 && bounds.height() > 0)
                        val cfgCtx = ctx.createConfigurationContext(cfg)
                        Frame(cfgCtx, bounds.width(), bounds.height(), rotation(cfg))
                    }.getOrNull()
                    if (next != null) scope.set(next)
                    try {
                        chain.proceed()
                    } finally {
                        if (prev == null) scope.remove() else scope.set(prev)
                    }
                }
            }
        }

        WorkbenchClassWatch.watch(module, classLoader, UI) { m, cls ->
            val targets = setOf("onDisplayChange", "initAppWindowUi", "animateMove", "animateMoveForSort")
            cls.declaredMethods.filter { it.name in targets }.forEach { method ->
                method.isAccessible = true
                m.hook(method).intercept { chain ->
                    if (!WorkbenchGates.isLayoutActive(prefsProvider)) return@intercept chain.proceed()
                    val prev = scope.get()
                    val next = if (prev != null && method.name.startsWith("animate")) {
                        prev
                    } else {
                        runCatching {
                            val self = chain.thisObject!!
                            val ctx = field(cls, "mContext").get(self) as Context
                            val cfg = when (method.name) {
                                "onDisplayChange" -> chain.args[0] as Configuration
                                "initAppWindowUi" -> {
                                    val taskInfo = chain.args[1]!!
                                    field(taskInfo.javaClass, "configuration").get(taskInfo) as Configuration
                                }
                                else -> ctx.resources.configuration
                            }
                            var bounds = windowBounds(cfg)
                            if (method.name in setOf("onDisplayChange", "initAppWindowUi") ||
                                bounds.width() <= 0 || bounds.height() <= 0
                            ) {
                                bounds = getBound.invoke(null) as Rect
                            }
                            require(bounds.width() > 0 && bounds.height() > 0)
                            val rot = if (method.name.startsWith("animate")) {
                                (cls.getMethod("getRotation").invoke(self) as Number).toInt()
                            } else {
                                rotation(cfg)
                            }
                            Frame(ctx.createConfigurationContext(cfg), bounds.width(), bounds.height(), rot)
                        }.getOrNull()
                    }
                    if (next != null) scope.set(next)
                    try {
                        chain.proceed()
                    } finally {
                        if (prev == null) scope.remove() else scope.set(prev)
                    }
                }
            }
        }
    }

    private fun installTopBottomStatePositionReapply(
        module: XposedInterface,
        classLoader: ClassLoader,
        getBound: Method,
        prefsProvider: () -> SharedPreferences?,
    ) {
        WorkbenchClassWatch.watch(module, classLoader, COORD) { m, cls ->
            runCatching {
                val stateCls = Class.forName(STATE, false, classLoader)
                val pointInfoCls = Class.forName(POINT_INFO, false, classLoader)
                val method = cls.getDeclaredMethod("computeTaskStatesPositions").apply { isAccessible = true }
                m.hook(method).intercept { chain ->
                    val res = chain.proceed()
                    if (!WorkbenchGates.isLayoutActive(prefsProvider)) return@intercept res
                    runCatching {
                        val self = chain.thisObject ?: return@runCatching
                        if (!field(cls, "isUseTopBottomUI").getBoolean(self)) return@runCatching
                        val list = field(cls, "mVivoMultiTaskStatesList").get(self) as? List<*> ?: return@runCatching
                        val mainState = list.firstOrNull { st ->
                            st != null && stateCls.getMethod("isMainTask").invoke(st) == true
                        } ?: return@runCatching
                        val ctx = field(cls, "mContext").get(self) as Context
                        val cfg = ctx.resources.configuration
                        val rect = getBound.invoke(null) as Rect
                        val rot = rotation(cfg)
                        val portrait = rot == 0 || rot == 2
                        val appBounds = stateCls.getMethod("getTopActivityBounds").invoke(mainState) as Rect
                        val target = WorkbenchPhoneLayout.mainTaskRect(ctx, portrait, true, rect.width(), rect.height(), appBounds)
                        stateCls.getMethod("setPointInfo", pointInfoCls)
                            .invoke(mainState, WorkbenchPhoneLayout.toPointInfo(classLoader, target))
                    }
                    res
                }
            }
        }
    }

    /**
     * Prevents SystemUI crashes on bar-phone ROMs (e.g. V2352A / OriginOS 6) where
     * `VivoMultiTaskCoordinator.computeTaskStatesPositions()` invokes `updateVivoMultiTaskInfoToTask()`
     * while a task in `mVivoMultiTaskStatesList` (often a newly added task in Top-Bottom layout)
     * still has `pointInfo == null`, causing `VivoMultiTaskPointInfo.convertToFloatArray()` NPE.
     */
    private fun installNullPointInfoGuard(
        module: XposedInterface,
        classLoader: ClassLoader,
        getBound: Method,
        prefsProvider: () -> SharedPreferences?,
    ) {
        val repairedLogs = AtomicInteger()

        WorkbenchClassWatch.watch(module, classLoader, COORD) { m, cls ->
            runCatching {
                val stateCls = Class.forName(STATE, false, classLoader)
                val pointInfoCls = Class.forName(POINT_INFO, false, classLoader)
                val getPointInfo = stateCls.getMethod("getPointInfo")
                val setPointInfo = stateCls.getMethod("setPointInfo", pointInfoCls)
                val isMainTask = stateCls.getMethod("isMainTask")
                val getTopActivityBounds = stateCls.getMethod("getTopActivityBounds")

                val methods = cls.declaredMethods.filter { it.name == "updateVivoMultiTaskInfoToTask" }
                for (method in methods) {
                    method.isAccessible = true
                    m.hook(method).intercept { chain ->
                        if (WorkbenchGates.isLayoutActive(prefsProvider)) {
                            runCatching {
                                val self = chain.thisObject ?: return@runCatching
                                val list = (field(cls, "mVivoMultiTaskStatesList").get(self) as? List<*>)
                                    ?.filterNotNull()
                                    .orEmpty()
                                val argStates = chain.args.filter { it != null && stateCls.isInstance(it) }
                                val allStates = if (argStates.isEmpty()) list else (list + argStates).distinct()
                                if (allStates.none { getPointInfo.invoke(it) == null }) return@runCatching

                                val ctx = field(cls, "mContext").get(self) as Context
                                val cfg = ctx.resources.configuration
                                val boundRect = runCatching { getBound.invoke(null) as? Rect }.getOrNull()
                                    ?.takeIf { it.width() > 0 && it.height() > 0 }
                                    ?: windowBounds(cfg)
                                val w = boundRect.width().coerceAtLeast(1)
                                val h = boundRect.height().coerceAtLeast(1)
                                val rot = rotation(cfg)
                                val portrait = rot == 0 || rot == 2
                                val topBottom = runCatching { field(cls, "isUseTopBottomUI").getBoolean(self) }
                                    .getOrDefault(false)

                                val childStates = allStates.filter {
                                    runCatching { isMainTask.invoke(it) != true }.getOrDefault(true)
                                }
                                val normalChild = WorkbenchPhoneLayout.normalChildSize(ctx, portrait, topBottom, w, h)
                                val childPts = if (childStates.isNotEmpty()) {
                                    val count = minOf(4, childStates.size)
                                    val sizes = List(count) { normalChild }
                                    runCatching {
                                        WorkbenchPhoneLayout.childPointInfos(classLoader, ctx, sizes, portrait, topBottom, w, h)
                                    }.getOrNull().orEmpty()
                                } else {
                                    emptyList()
                                }

                                var repaired = 0
                                var childIdx = 0
                                for (st in allStates) {
                                    val isMain = runCatching { isMainTask.invoke(st) == true }.getOrDefault(false)
                                    if (getPointInfo.invoke(st) == null) {
                                        val ptInfo = if (isMain) {
                                            val appBounds = runCatching { getTopActivityBounds.invoke(st) as? Rect }
                                                .getOrNull()
                                                ?.takeIf { it.width() > 0 && it.height() > 0 }
                                                ?: Rect(0, 0, w, h)
                                            val target = WorkbenchPhoneLayout.mainTaskRect(ctx, portrait, topBottom, w, h, appBounds)
                                            WorkbenchPhoneLayout.toPointInfo(classLoader, target)
                                        } else {
                                            childPts.getOrNull(childIdx)
                                                ?: childPts.lastOrNull()
                                                ?: WorkbenchPhoneLayout.toPointInfo(
                                                    classLoader,
                                                    Rect(0, 0, normalChild.x.coerceAtLeast(1), normalChild.y.coerceAtLeast(1)),
                                                )
                                        }
                                        setPointInfo.invoke(st, ptInfo)
                                        repaired++
                                    }
                                    if (!isMain) childIdx++
                                }
                                if (repaired > 0 && repairedLogs.incrementAndGet() <= 10) {
                                    module.log(
                                        Log.WARN,
                                        TAG,
                                        "Repaired $repaired null PointInfo(s) before updateVivoMultiTaskInfoToTask (topBottom=$topBottom)",
                                    )
                                }
                            }
                        }
                        chain.proceed()
                    }
                }
            }
        }

        // Secondary safety net directly on VivoMultiTaskHelper.updateVivoMultiTaskInfoToTask
        WorkbenchClassWatch.watch(module, classLoader, HELPER) { m, cls ->
            runCatching {
                val stateCls = Class.forName(STATE, false, classLoader)
                val pointInfoCls = Class.forName(POINT_INFO, false, classLoader)
                val getPointInfo = stateCls.getMethod("getPointInfo")
                val setPointInfo = stateCls.getMethod("setPointInfo", pointInfoCls)

                val methods = cls.declaredMethods.filter { it.name == "updateVivoMultiTaskInfoToTask" }
                for (method in methods) {
                    method.isAccessible = true
                    m.hook(method).intercept { chain ->
                        if (WorkbenchGates.isLayoutActive(prefsProvider)) {
                            runCatching {
                                fun ensureState(st: Any) {
                                    if (stateCls.isInstance(st) && getPointInfo.invoke(st) == null) {
                                        val rect = runCatching { getBound.invoke(null) as? Rect }
                                            .getOrNull()
                                            ?.takeIf { it.width() > 0 && it.height() > 0 }
                                            ?: Rect(0, 0, 1080, 1920)
                                        setPointInfo.invoke(st, WorkbenchPhoneLayout.toPointInfo(classLoader, rect))
                                    }
                                }
                                for (arg in chain.args) {
                                    if (arg == null) continue
                                    if (stateCls.isInstance(arg)) {
                                        ensureState(arg)
                                    } else if (arg is List<*>) {
                                        arg.filterNotNull().forEach(::ensureState)
                                    }
                                }
                            }
                        }
                        chain.proceed()
                    }
                }
            }
        }
    }

    private fun installLayoutStateLock(
        module: XposedInterface,
        classLoader: ClassLoader,
        prefsProvider: () -> SharedPreferences?,
    ) {
        WorkbenchClassWatch.watch(module, classLoader, COORD) { m, cls ->
            runCatching {
                val transInfoCls = Class.forName("android.window.TransitionInfo", false, classLoader)
                val txCls = Class.forName("android.view.SurfaceControl\$Transaction", false, classLoader)
                val updateMethod = cls.getDeclaredMethod("updateTaskStates", IBinder::class.java, transInfoCls, txCls)
                updateMethod.isAccessible = true
                m.hook(updateMethod).intercept { chain ->
                    if (!WorkbenchGates.isLayoutActive(prefsProvider)) return@intercept chain.proceed()
                    val self = chain.thisObject ?: return@intercept chain.proceed()
                    val supportField = field(cls, "mIsSupportTopBottomUI")
                    val orig = supportField.getBoolean(self)
                    val landscape = isLandscapeCoordinator(self, cls)
                    val lockedTopBottom = manualLayouts[self]
                    if (landscape && orig) {
                        supportField.setBoolean(self, false)
                    } else if (!landscape && lockedTopBottom == true && !orig) {
                        supportField.setBoolean(self, true)
                    }
                    try {
                        chain.proceed()
                    } finally {
                        supportField.setBoolean(self, orig)
                    }
                }
            }
            runCatching {
                val switchMethods = cls.declaredMethods.filter { it.name == "isNeedSwitchLayout" }
                for (switchMethod in switchMethods) {
                    switchMethod.isAccessible = true
                    m.hook(switchMethod).intercept { chain ->
                        if (!WorkbenchGates.isLayoutActive(prefsProvider)) return@intercept chain.proceed()
                        val self = chain.thisObject
                        if (self != null && isLandscapeCoordinator(self, cls) &&
                            runCatching { field(cls, "isUseTopBottomUI").getBoolean(self) }.getOrDefault(false)
                        ) {
                            return@intercept true
                        }
                        if (self != null && manualLayouts.containsKey(self)) {
                            return@intercept false
                        }
                        chain.proceed()
                    }
                }
            }
            runCatching {
                val directMethods = cls.declaredMethods.filter {
                    it.name == "switchLayoutDirectly" || it.name == "switchLayout" || it.name == "switchLayoutIfNeed"
                }
                for (directMethod in directMethods) {
                    directMethod.isAccessible = true
                    m.hook(directMethod).intercept { chain ->
                        if (!WorkbenchGates.isLayoutActive(prefsProvider)) return@intercept chain.proceed()
                        if (allowManualSwitch.get() == true) return@intercept chain.proceed()
                        val self = chain.thisObject ?: return@intercept chain.proceed()
                        val locked = manualLayouts[self] ?: return@intercept chain.proceed()
                        if (isLandscapeCoordinator(self, cls)) return@intercept chain.proceed()
                        val requestedTopBottom = chain.args.firstOrNull { it is Boolean } as? Boolean
                        if (requestedTopBottom == null || requestedTopBottom != locked) {
                            return@intercept null
                        }
                        chain.proceed()
                    }
                }
            }
        }
    }

    private fun installStripSynchronization(
        module: XposedInterface,
        classLoader: ClassLoader,
        prefsProvider: () -> SharedPreferences?,
    ) {
        for (topBottom in listOf(false, true)) {
            val sub = if (topBottom) {
                "topbottomui.VivoMultiTaskTopBottomRecyclerView"
            } else {
                "leftrightui.VivoMultiTaskLeftRightRecyclerView"
            }
            WorkbenchClassWatch.watch(
                module,
                classLoader,
                "com.android.wm.shell.vivomultitask.vivomultitaskui.$sub",
            ) { m, cls ->
                for (name in listOf("setRecycleViewData", "displayChange")) {
                    runCatching {
                        val method = if (name == "displayChange") {
                            cls.getDeclaredMethod(name, Int::class.javaPrimitiveType)
                        } else {
                            cls.getDeclaredMethod(name, ArrayList::class.java, Boolean::class.javaPrimitiveType)
                        }
                        method.isAccessible = true
                        m.hook(method).intercept { chain ->
                            val res = chain.proceed()
                            if (!WorkbenchGates.isLayoutActive(prefsProvider)) return@intercept res
                            if (name != "setRecycleViewData" || chain.args.getOrNull(1) == true) {
                                runCatching {
                                    val self = chain.thisObject ?: return@runCatching
                                    synchronizeStrip(self, topBottom)
                                }
                            }
                            res
                        }
                    }
                }
            }
        }
    }

    private fun synchronizeStrip(recyclerObj: Any, topBottom: Boolean) {
        val cls = recyclerObj.javaClass
        val lm = field(cls, "mLayoutManager").get(recyclerObj) ?: return
        val getPad = if (topBottom) "getPaddingLeft" else "getPaddingTop"
        val updateOffset = if (topBottom) "updateLayoutManagerLeftOffset" else "updateLayoutManagerTopOffset"
        val before = lm.javaClass.getMethod(getPad).invoke(lm)
        cls.getMethod(updateOffset).invoke(recyclerObj)
        val after = lm.javaClass.getMethod(getPad).invoke(lm)
        val view = recyclerObj as View
        if (before != after) {
            val intT = Int::class.javaPrimitiveType!!
            lm.javaClass.getMethod("scrollToPositionWithOffset", intT, intT).invoke(lm, 0, 0)
        }
        val computing = cls.getMethod("isComputingLayout").invoke(recyclerObj) == true
        if (computing) {
            view.post {
                runCatching {
                    if (view.isAttachedToWindow && cls.getMethod("isComputingLayout").invoke(recyclerObj) != true) {
                        cls.getMethod("invalidateItemDecorations").invoke(recyclerObj)
                        view.requestLayout()
                    }
                }
            }
        } else {
            cls.getMethod("invalidateItemDecorations").invoke(recyclerObj)
            view.requestLayout()
        }
    }

    private fun installExitButtonRelocation(
        module: XposedInterface,
        classLoader: ClassLoader,
        prefsProvider: () -> SharedPreferences?,
    ) {
        WorkbenchClassWatch.watch(module, classLoader, EXIT_VIEW) { m, cls ->
            runCatching {
                val method = cls.getDeclaredMethod(
                    "onTouchUp",
                    Class.forName(COORD, false, classLoader),
                    Boolean::class.javaPrimitiveType,
                )
                method.isAccessible = true
                m.hook(method).intercept { chain ->
                    val shouldHide = WorkbenchGates.isLayoutActive(prefsProvider) &&
                        !WorkbenchGates.isShowExitButton(prefsProvider)
                    if (shouldHide) null else chain.proceed()
                }
            }
        }

        WorkbenchClassWatch.watch(module, classLoader, UI_MANAGER) { m, cls ->
            runCatching {
                val initMethod = cls.declaredMethods.firstOrNull { it.name == "init" && it.parameterCount == 3 }
                if (initMethod != null) {
                    initMethod.isAccessible = true
                    m.hook(initMethod).intercept { chain ->
                        val res = chain.proceed()
                        if (WorkbenchGates.isLayoutActive(prefsProvider)) {
                            applyExitButtonVisibility(cls, chain.thisObject, WorkbenchGates.isShowExitButton(prefsProvider))
                        }
                        res
                    }
                }
                for (name in listOf("recovery", "setConfiguration", "hideExitBtnIfNeed", "showExitBtnInAnim")) {
                    cls.declaredMethods.filter { it.name == name }.forEach { method ->
                        method.isAccessible = true
                        m.hook(method).intercept { chain ->
                            val res = chain.proceed()
                            if (WorkbenchGates.isLayoutActive(prefsProvider)) {
                                applyExitButtonVisibility(cls, chain.thisObject, WorkbenchGates.isShowExitButton(prefsProvider))
                            }
                            res
                        }
                    }
                }
                cls.declaredMethods
                    .filter { it.name == "isExitBtnNeedShow" && it.parameterCount == 0 }
                    .forEach { method ->
                        method.isAccessible = true
                        m.hook(method).intercept { chain ->
                            if (WorkbenchGates.isLayoutActive(prefsProvider)) {
                                if (WorkbenchGates.isShowExitButton(prefsProvider)) {
                                    true
                                } else {
                                    false
                                }
                            } else {
                                chain.proceed()
                            }
                        }
                    }
            }
        }
    }

    private fun applyExitButtonVisibility(cls: Class<*>, obj: Any?, show: Boolean) {
        if (obj == null) return
        runCatching {
            val view = field(cls, "mBtnExit").get(obj) as? View ?: return
            if (show) {
                view.visibility = View.VISIBLE
                view.alpha = 1f
            } else {
                view.visibility = View.GONE
                view.alpha = 0f
            }
        }
    }

    private fun installLayoutMenu(
        module: XposedInterface,
        classLoader: ClassLoader,
        prefsProvider: () -> SharedPreferences?,
    ) {
        WorkbenchClassWatch.watch(module, classLoader, COORD) { m, cls ->
            for (name in listOf("onExitVivoMultiTaskFinished", "reset", "releaseMultiTaskStatesList")) {
                cls.declaredMethods.filter { it.name == name }.forEach { method ->
                    method.isAccessible = true
                    m.hook(method).intercept { chain ->
                        chain.thisObject?.let { manualLayouts.remove(it) }
                        chain.proceed()
                    }
                }
            }
        }

        WorkbenchClassWatch.watch(module, classLoader, MENU) { m, menuCls ->
            runCatching {
                val cl = menuCls.classLoader ?: return@runCatching
                val itemCls = Class.forName("com.android.wm.shell.common.split.vivo.ListPopMenuView\$PopMenuItem", false, cl)
                val adapterCls = Class.forName("com.android.wm.shell.common.split.vivo.ListPopMenuView\$ListPopmenuAdapter", false, cl)
                val listField = field(menuCls, "mListMultiTask")
                val getType = itemCls.getDeclaredMethod("getType").apply { isAccessible = true }
                val getSymbolId = itemCls.getDeclaredMethod("getSymbolID").apply { isAccessible = true }
                val getImageId = itemCls.getDeclaredMethod("getImageID").apply { isAccessible = true }
                val getText = itemCls.getDeclaredMethod("getText").apply { isAccessible = true }

                val setEnable = menuCls.getDeclaredMethod(
                    "setEnableForMultitask",
                    Boolean::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                ).apply { isAccessible = true }

                m.hook(setEnable).intercept { chain ->
                    val res = chain.proceed()
                    if (!WorkbenchGates.isLayoutActive(prefsProvider)) return@intercept res
                    runCatching {
                        val self = chain.thisObject ?: return@runCatching
                        @Suppress("UNCHECKED_CAST")
                        val list = listField.get(self) as MutableList<Any>
                        val ctor = findPopMenuItemCtor(itemCls, menuCls) ?: return@runCatching
                        if (list.none { getType.invoke(it) == MENU_TYPE }) {
                            val item = menuItems.getOrPut(self) {
                                createMenuItem(menuCls, self, getSymbolId, getImageId, getText, ctor, MENU_TYPE, "mRotateSplit")
                            }
                            list.add(0, item)
                        }
                        if (list.none { getType.invoke(it) == EXIT_MENU_TYPE }) {
                            val item = exitMenuItems.getOrPut(self) {
                                createMenuItem(menuCls, self, getSymbolId, getImageId, getText, ctor, EXIT_MENU_TYPE, "mMultiTaskCloseApp")
                            }
                            list.add(item)
                        }
                    }
                    res
                }

                val getView = adapterCls.declaredMethods.firstOrNull {
                    it.name == "getView" && it.parameterCount == 3
                }
                if (getView != null) {
                    getView.isAccessible = true
                    m.hook(getView).intercept { chain ->
                        val res = chain.proceed()
                        if (!WorkbenchGates.isLayoutActive(prefsProvider)) return@intercept res
                        runCatching {
                            val self = chain.thisObject ?: return@runCatching
                            val item = adapterCls.getMethod("getItem", Int::class.javaPrimitiveType)
                                .invoke(self, chain.args[0]) ?: return@runCatching
                            if (res is View) {
                                val type = getType.invoke(item)
                                val label = when (type) {
                                    MENU_TYPE -> localizedSwitchLayoutLabel()
                                    EXIT_MENU_TYPE -> localizedExitWorkbenchLabel()
                                    else -> null
                                }
                                if (label != null) {
                                    val tag = res.tag ?: return@runCatching
                                    val tv = field(tag.javaClass, "textView").get(tag) as? TextView
                                    tv?.text = label
                                }
                            }
                        }
                        res
                    }
                }

                val onItemClick = menuCls.getDeclaredMethod(
                    "onItemClick",
                    AdapterView::class.java,
                    View::class.java,
                    Int::class.javaPrimitiveType,
                    Long::class.javaPrimitiveType,
                ).apply { isAccessible = true }

                m.hook(onItemClick).intercept { chain ->
                    if (!WorkbenchGates.isLayoutActive(prefsProvider)) return@intercept chain.proceed()
                    val self = chain.thisObject ?: return@intercept chain.proceed()
                    val clickedType = runCatching {
                        if (field(menuCls, "mCurrentType").get(self) != "multitask") return@runCatching null
                        val list = listField.get(self) as List<*>
                        val pos = chain.args[2] as Int
                        val item = list.getOrNull(pos) ?: return@runCatching null
                        getType.invoke(item) as? String
                    }.getOrNull()

                    if (clickedType != MENU_TYPE && clickedType != EXIT_MENU_TYPE) {
                        return@intercept chain.proceed()
                    }

                    runCatching {
                        val proxy = field(menuCls, "mProxy").get(self)!!
                        val splitCtrl = field(proxy.javaClass, "mSplitScreenController").get(proxy)!!
                        val handler = splitCtrl.javaClass.getMethod("getVivoMultiTaskHandler").invoke(splitCtrl)!!
                        val hCls = handler.javaClass

                        val busy = listOf("isInPendingTransition", "isInSwitchLayoutAnimation", "isInPendingAddAnimation")
                            .any { mName ->
                                runCatching {
                                    val dm = hCls.getDeclaredMethod(mName).apply { isAccessible = true }
                                    dm.invoke(handler) == true
                                }.getOrDefault(false)
                            }
                        if (busy) {
                            val ctx = field(menuCls, "mContext").get(self) as? Context
                            if (ctx != null) {
                                Toast.makeText(ctx, localizedWaitAnimToast(), Toast.LENGTH_SHORT).show()
                            }
                            return@runCatching
                        }

                        if (hCls.getMethod("isVivoMultiTaskActive").invoke(handler) != true) {
                            return@runCatching
                        }

                        val lastClick = field(menuCls, "mLastClickTime").getLong(self)
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastClick < 500L) return@runCatching
                        field(menuCls, "mLastClickTime").setLong(self, now)

                        val boolT = Boolean::class.javaPrimitiveType!!
                        val intT = Int::class.javaPrimitiveType!!
                        if (clickedType == EXIT_MENU_TYPE) {
                            val controller = field(splitCtrl.javaClass, "mVivoMultiTaskController").get(splitCtrl)!!
                            hCls.getMethod("setExitMultiTaskWay", intT).invoke(handler, 1)
                            hCls.getMethod("hideShowGuideIfNeed", boolT).invoke(handler, false)
                            controller.javaClass.getMethod("exitFromVivoMultiTask", intT).invoke(controller, 3)
                        } else {
                            val nextTopBottom = !field(hCls, "isUseTopBottomUI").getBoolean(handler)
                            allowManualSwitch.set(true)
                            try {
                                hCls.getMethod("switchLayoutDirectly", boolT).invoke(handler, nextTopBottom)
                            } finally {
                                allowManualSwitch.remove()
                            }
                            if (field(hCls, "isUseTopBottomUI").getBoolean(handler) == nextTopBottom) {
                                manualLayouts[handler] = nextTopBottom
                            }
                        }
                        menuCls.getMethod("hide").invoke(self)
                    }.onFailure { err ->
                        module.log(Log.ERROR, TAG, "Workbench menu action failed ($clickedType)", err)
                    }
                    null
                }
            }.onFailure { err ->
                module.log(Log.WARN, TAG, "Layout menu hook failed: ${err.message}")
            }
        }
    }

    private fun findPopMenuItemCtor(itemCls: Class<*>, menuCls: Class<*>): Constructor<*>? {
        return itemCls.declaredConstructors.firstOrNull { ctor ->
            val types = ctor.parameterTypes
            types.isNotEmpty() &&
                types.last() == String::class.java &&
                types.count { it == Int::class.javaPrimitiveType } == 3 &&
                types.count { it == menuCls } in 1..2
        }?.apply { isAccessible = true }
    }

    private fun createMenuItem(
        menuCls: Class<*>,
        menuObj: Any,
        getSymbolId: Method,
        getImageId: Method,
        getText: Method,
        ctor: Constructor<*>,
        typeStr: String,
        templateFieldName: String,
    ): Any {
        val template = field(menuCls, templateFieldName).get(menuObj)!!
        val ints = arrayOf(
            getSymbolId.invoke(template),
            getImageId.invoke(template),
            getText.invoke(template),
        )
        var intIdx = 0
        val args = ctor.parameterTypes.map { pt ->
            when (pt) {
                menuCls -> menuObj
                Int::class.javaPrimitiveType -> ints[intIdx++]
                Boolean::class.javaPrimitiveType -> true
                String::class.java -> typeStr
                else -> throw IllegalArgumentException("Unsupported PopMenuItem ctor param: $pt")
            }
        }.toTypedArray()
        return ctor.newInstance(*args)
    }

    private fun isLandscapeCoordinator(obj: Any, cls: Class<*>): Boolean = runCatching {
        val ctx = field(cls, "mContext").get(obj) as Context
        val cfg = ctx.resources.configuration
        if (cfg.orientation == Configuration.ORIENTATION_LANDSCAPE) return@runCatching true
        val b = windowBounds(cfg)
        b.width() > b.height()
    }.getOrDefault(false)

    private fun rotation(cfg: Configuration): Int = runCatching {
        val wc = field(Configuration::class.java, "windowConfiguration").get(cfg)!!
        val rot = (wc.javaClass.getMethod("getRotation").invoke(wc) as Number).toInt()
        require(rot in 0..3)
        rot
    }.getOrElse {
        if (cfg.orientation == Configuration.ORIENTATION_LANDSCAPE) 1 else 0
    }

    private fun windowBounds(cfg: Configuration): Rect {
        val wc = field(Configuration::class.java, "windowConfiguration").get(cfg)!!
        val rect = wc.javaClass.getMethod("getBounds").invoke(wc) as Rect
        return Rect(rect)
    }

    private fun field(cls: Class<*>, name: String): Field {
        var cur: Class<*>? = cls
        while (cur != null) {
            try {
                return cur.getDeclaredField(name).apply { isAccessible = true }
            } catch (_: NoSuchFieldException) {
                cur = cur.superclass
            }
        }
        throw NoSuchFieldException("${cls.name}.$name")
    }

    private fun localizedSwitchLayoutLabel(): String = when (Locale.getDefault().language.lowercase(Locale.ROOT)) {
        "vi" -> "Đổi bố cục"
        "ru" -> "Сменить макет"
        "zh" -> "切换布局"
        else -> "Switch Layout"
    }

    private fun localizedExitWorkbenchLabel(): String = when (Locale.getDefault().language.lowercase(Locale.ROOT)) {
        "vi" -> "Thoát khỏi bàn làm việc"
        "ru" -> "Выйти из рабочей области"
        "zh" -> "退出工作台"
        else -> "Exit Workbench"
    }

    private fun localizedWaitAnimToast(): String = when (Locale.getDefault().language.lowercase(Locale.ROOT)) {
        "vi" -> "Vui lòng đợi hoạt ảnh Bàn làm việc hoàn tất"
        "ru" -> "Дождитесь завершения анимации"
        "zh" -> "请等待工作台动画完成"
        else -> "Please wait for workbench animation"
    }
}
