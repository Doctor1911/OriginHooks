package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.graphics.Point
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Feature #18 (system_server): Multiple Floating Windows + Optional Pad Freeform Bounds
 * + Optional Auto 3-Col Mini Grid & Keep Pos (Dual OriginOS 5 + OriginOS 6).
 *
 * Combines:
 * - Multi-freeform engine for both Android 15 (OriginOS 5) and Android 16 (OriginOS 6)
 *   with a live 2..10 simultaneous visible floating windows limit.
 * - Optional Pad Freeform Bounds toggle (temporarily sets VivoFreeformUtils.sIsPadDevice = true
 *   while VivoFreeformTaskBoundsHelper.getFreeformDefaultBounds runs for regular windows).
 * - Optional Auto 3-Col Mini Grid & Keep Pos (Right -> Center -> Left across rows, using
 *   VivoFreeformTaskController public APIs + declared-method reflection so package-private WM
 *   methods never fail silently, and protecting already-visible mini windows from jumping on drag).
 */
class MultiFreeformHook(
    private val module: XposedModule,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_MULTI_FREEFORM)

    @Volatile private var enabled: Boolean = false
    @Volatile private var maxWindows: Int = 2
    @Volatile private var padBoundsEnabled: Boolean = false
    @Volatile private var miniGridEnabled: Boolean = false

    // Keep-Pos tracking for Auto 3-Col Mini Grid (taskId -> slot index / exact rect / short-term reservation)
    private val taskSlotMap = ConcurrentHashMap<Int, Int>()
    private val taskMiniRectMap = ConcurrentHashMap<Int, Rect>()
    private val recentAssignedMap = ConcurrentHashMap<Int, Pair<Rect, Long>>()
    @Volatile private var lastBoundsHelperRef: WeakReference<Any>? = null
    @Volatile private var lastControllerRef: WeakReference<Any>? = null
    @Volatile private var wmClassLoader: ClassLoader? = null

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader) {
        wmClassLoader = classLoader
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
            hookMiniBoundsTracking(controllerCls)
        }
        if (boundsCls != null) {
            hookDefaultBounds(utilsCls, boundsCls)
        }
        val boundsUtilsCls = runCatching { Class.forName(CLS_BOUNDS_UTILS, false, classLoader) }.getOrNull()
        if (boundsUtilsCls != null) {
            hookMiniRestoreHooks(boundsUtilsCls)
        }
        val gestureListenerCls = runCatching { Class.forName(CLS_GESTURE_LISTENER, false, classLoader) }.getOrNull()
        if (gestureListenerCls != null) {
            hookRelativeMiniBounds(gestureListenerCls)
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_MULTI_FREEFORM_LIMIT ||
            key == HookPreferences.KEY_MULTI_FREEFORM_PAD_BOUNDS ||
            key == HookPreferences.KEY_MULTI_FREEFORM_MINI_GRID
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
        miniGridEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_MULTI_FREEFORM_MINI_GRID, false)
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
                            chain.thisObject?.let { lastControllerRef = WeakReference(it) }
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
                        val controller = chain.thisObject
                        if (controller != null) lastControllerRef = WeakReference(controller)
                        if (!enabled) return@intercept chain.proceed()
                        val limit = maxWindows
                        if (limit <= 2 || controller == null) return@intercept chain.proceed()

                        val tasksList = readField(controller, "mVivoFreeformTasks") as? List<*>
                            ?: return@intercept null

                        val visiblePairs = ArrayList<Pair<Any, Any>>()
                        for (idx in tasksList.size - 1 downTo 0) {
                            val item = tasksList[idx] ?: continue
                            val task = invokeMethodAny(item, "getTask") ?: continue
                            val visible = invokeMethodAny(controller, "isVisibleFreeformTask", task) as? Boolean ?: false
                            if (visible) {
                                val topAct = invokeMethodAny(task, "getTopMostActivity")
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
                        val wmService = readField(controller, "mWmService")
                        val atmService = readField(wmService, "mAtmService")
                        for (i in 0 until excess) {
                            val targetIdx = (visiblePairs.size - 1) - i
                            if (targetIdx !in visiblePairs.indices) continue
                            val (task, topAct) = visiblePairs[targetIdx]
                            runCatching {
                                task.javaClass.getDeclaredField("mFreeFormLayerBoost")
                                    .apply { isAccessible = true }
                                    .setBoolean(task, false)
                            }
                            val appToken = readField(topAct, "appToken") as? IBinder
                            if (appToken != null && atmService != null) {
                                invokeMethodAny(atmService, "miniMizeWindowVivoFreeformMode", appToken, true)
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

    private fun hookDefaultBounds(utilsCls: Class<*>?, boundsCls: Class<*>) {
        val padField = utilsCls?.let {
            runCatching { it.getDeclaredField("sIsPadDevice").apply { isAccessible = true } }.getOrNull()
        }

        var count = 0
        for (m in boundsCls.declaredMethods) {
            if (m.name != "getFreeformDefaultBounds") continue
            val paramTypes = m.parameterTypes
            val isBundleOverload = paramTypes.size == 1 && paramTypes[0] == Bundle::class.java
            val intParamIndices = paramTypes.indices.filter { paramTypes[it] == Int::class.javaPrimitiveType }

            runCatching {
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val self = chain.thisObject
                        if (self != null) lastBoundsHelperRef = WeakReference(self)
                        if (!enabled) return@intercept chain.proceed()

                        var isMini = false
                        var skipTaskId = -1
                        var displayId = 0
                        if (isBundleOverload) {
                            val b = chain.args.firstOrNull() as? Bundle
                            if (b != null) {
                                isMini = b.getBoolean("isMiniFreeform", false)
                                skipTaskId = b.getInt("skipTaskId", -1)
                                displayId = b.getInt("display_id", 0)
                            }
                        } else if (chain.args.size >= 2 && chain.args[1] is Boolean) {
                            isMini = chain.args[1] as Boolean
                            if (intParamIndices.isNotEmpty()) {
                                skipTaskId = (chain.args.getOrNull(intParamIndices.first()) as? Int) ?: -1
                            }
                            if (intParamIndices.size >= 3) {
                                displayId = (chain.args.getOrNull(intParamIndices.last()) as? Int) ?: 0
                            }
                        }

                        val applyPad = padBoundsEnabled && padField != null && !(miniGridEnabled && isMini)
                        var prevPad: Boolean? = null
                        if (applyPad) {
                            runCatching {
                                prevPad = padField!!.getBoolean(null)
                                padField.setBoolean(null, true)
                            }
                        }
                        val out = try {
                            chain.proceed()
                        } finally {
                            prevPad?.let { orig ->
                                runCatching { padField?.setBoolean(null, orig) }
                            }
                        }

                        if (miniGridEnabled && isMini && self != null && out is Rect && !out.isEmpty) {
                            return@intercept resolveMiniGridBounds(self, out, skipTaskId, displayId)
                        }
                        out
                    }
                count++
            }
        }
        if (count > 0) {
            module.log(Log.INFO, TAG, "Hooked VivoFreeformTaskBoundsHelper.getFreeformDefaultBounds ($count overloads)")
        }
    }

    private fun hookMiniBoundsTracking(controllerCls: Class<*>) {
        var count = 0
        for (m in controllerCls.declaredMethods) {
            if (m.name == "setMiniFreeformBounds" || m.name == "setFreeformBoundsWhenMiniToMinimized") {
                runCatching {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            chain.thisObject?.let { lastControllerRef = WeakReference(it) }
                            val res = chain.proceed()
                            if (enabled && miniGridEnabled) {
                                val task = chain.args.getOrNull(0)
                                val rect = chain.args.getOrNull(1) as? Rect
                                val taskId = extractTaskId(task)
                                if (taskId > 0 && rect != null && !rect.isEmpty) {
                                    // User dragged or system committed a mini position -> remember exact spot
                                    // and clear old grid slot preference so custom drag spot wins.
                                    rememberMiniPosition(taskId, rect, clearSlot = true)
                                }
                            }
                            res
                        }
                    count++
                }
            } else if (m.name == "removeVivoFreeformTask" && m.parameterCount >= 1) {
                runCatching {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            chain.thisObject?.let { lastControllerRef = WeakReference(it) }
                            if (enabled && miniGridEnabled) {
                                val taskId = extractTaskId(chain.args.getOrNull(0))
                                if (taskId > 0) {
                                    taskSlotMap.remove(taskId)
                                    taskMiniRectMap.remove(taskId)
                                    recentAssignedMap.remove(taskId)
                                }
                            }
                            chain.proceed()
                        }
                    count++
                }
            }
        }
        if (count > 0) {
            module.log(Log.INFO, TAG, "Hooked VivoFreeformTaskController mini-grid tracking ($count methods)")
        }
    }

    private fun hookMiniRestoreHooks(boundsUtilsCls: Class<*>) {
        var count = 0
        for (m in boundsUtilsCls.declaredMethods) {
            if (m.name == "getFreeformBoundsWhenMiniToRegular" && m.parameterCount == 1) {
                runCatching {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (enabled && miniGridEnabled) {
                                val task = chain.args.firstOrNull()
                                val taskId = extractTaskId(task)
                                if (task != null && taskId > 0) {
                                    val curBounds = getTaskDisplayBounds(task)
                                    if (curBounds != null && !curBounds.isEmpty) {
                                        rememberMiniPosition(taskId, curBounds)
                                    }
                                    recentAssignedMap.remove(taskId)
                                }
                            }
                            chain.proceed()
                        }
                    count++
                }
            } else if (m.name == "adjustFreeformBoundsWhenUnMinimized" && m.parameterCount == 3) {
                runCatching {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (enabled && miniGridEnabled) {
                                val task = chain.args.getOrNull(0)
                                val originBounds = chain.args.getOrNull(1) as? Rect
                                val way = chain.args.getOrNull(2) as? String
                                val taskId = extractTaskId(task)

                                // 1. Preserve our assigned 3-col grid position when shrinking regular -> mini
                                //    (prevents VivoMiniFreeformGestureHelper from forcing endX back to right corner)
                                if (way == "regularToMini" && taskId > 0 && originBounds != null && !originBounds.isEmpty) {
                                    val recent = recentAssignedMap[taskId]
                                    if (recent != null && (SystemClock.elapsedRealtime() - recent.second) <= REGULAR_TO_MINI_LOCK_MS) {
                                        val assigned = recent.first
                                        val w = originBounds.width()
                                        val h = originBounds.height()
                                        return@intercept Rect(assigned.left, assigned.top, assigned.left + w, assigned.top + h)
                                    }
                                }

                                // 2. Un-minimizing back into mini mode: keep saved spot if free, else pick grid slot
                                if (task != null && originBounds != null && !originBounds.isEmpty &&
                                    way == "unMinimize" && isMiniFreeformTask(task)
                                ) {
                                    val helper = lastBoundsHelperRef?.get()
                                    val displayId = (invokeMethodAny(task, "getDisplayId") as? Int) ?: 0
                                    if (helper != null) {
                                        val occupied = collectOccupiedMiniRects(helper, displayId, taskId)
                                        if (!isRectOccupied(originBounds, occupied)) {
                                            if (taskId > 0) {
                                                rememberMiniPosition(taskId, originBounds)
                                                recentAssignedMap[taskId] = Rect(originBounds) to SystemClock.elapsedRealtime()
                                            }
                                            return@intercept Rect(originBounds)
                                        }
                                        return@intercept resolveMiniGridBounds(helper, originBounds, taskId, displayId)
                                    }
                                }
                            }
                            chain.proceed()
                        }
                    count++
                }
            }
        }
        if (count > 0) {
            module.log(Log.INFO, TAG, "Hooked VivoFreeformTaskBoundsUtils mini-grid restore ($count methods)")
        }
    }

    private fun hookRelativeMiniBounds(gestureListenerCls: Class<*>) {
        var count = 0
        for (m in gestureListenerCls.declaredMethods) {
            if (m.name == "getRelativeMiniFreeformDefaultBounds" && m.parameterCount == 2) {
                val singleGetter = runCatching {
                    gestureListenerCls.declaredMethods.firstOrNull {
                        it.name == "getMiniFreeformDefaultBounds" && it.parameterCount == 1
                    }?.apply { isAccessible = true }
                }.getOrNull() ?: continue
                runCatching {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (enabled && miniGridEnabled) {
                                val self = chain.thisObject
                                val miniTask = chain.args.getOrNull(0)
                                if (self != null && miniTask != null) {
                                    val direct = runCatching { singleGetter.invoke(self, miniTask) as? Rect }.getOrNull()
                                    if (direct != null && !direct.isEmpty) {
                                        return@intercept direct
                                    }
                                }
                            }
                            chain.proceed()
                        }
                    count++
                }
            }
        }
        if (count > 0) {
            module.log(Log.INFO, TAG, "Hooked VivoFreeformGesturesPointerEventListener relative mini bounds ($count)")
        }
    }

    /**
     * Auto 3-Col Mini Grid & Keep Pos:
     * Places mini freeform windows neatly in 3 columns ordered Right -> Center -> Left across rows,
     * restores a task to its exact saved position/slot when unoccupied, and NEVER teleports a task
     * that is already visible in mini mode (prevents jumping during user drag/interaction).
     */
    private fun resolveMiniGridBounds(
        boundsHelper: Any,
        baseRect: Rect,
        skipTaskId: Int,
        displayId: Int,
    ): Rect {
        return runCatching {
            val w = baseRect.width()
            val h = baseRect.height()
            if (w <= 0 || h <= 0) return@runCatching baseRect

            val now = SystemClock.elapsedRealtime()

            // 0a. Deduplicate immediate back-to-back queries for the same task
            //     (VivoMiniFreeformGestureHelper.moveToMiniFreeformDefaultPosition calls twice in 1ms)
            if (skipTaskId > 0) {
                val recent = recentAssignedMap[skipTaskId]
                if (recent != null && (now - recent.second) <= DEDUP_WINDOW_MS) {
                    val r = recent.first
                    if (abs(r.width() - w) <= w / 3 && abs(r.height() - h) <= h / 3) {
                        return@runCatching Rect(r.left, r.top, r.left + w, r.top + h)
                    }
                }
            }

            val wmService = readField(boundsHelper, "mWMService") ?: return@runCatching baseRect
            val gesturesHelper = readField(boundsHelper, "mHelper")

            val rotation = getDisplayRotation(wmService, displayId)
            val isLandscape = rotation == 1 || rotation == 3
            val screenRect = getScreenBounds(boundsHelper, wmService, rotation, displayId)
                ?: return@runCatching baseRect

            val edgeGapX = readIntField(gesturesHelper, "mMiniFreeformDefaultGapWidth", 24).coerceAtLeast(12)
            val topGapY = readIntField(gesturesHelper, "mMiniFreeformDefaultGapHeight", 24).coerceAtLeast(12)
            val betweenGapY = readIntField(gesturesHelper, "mMiniFreeformDefaultGapHeightBetween", 28).coerceAtLeast(16)
            val statusBarH = readIntField(gesturesHelper, "mStatusBarHeight", 0).coerceAtLeast(0)

            val top0 = maxOf(screenRect.top + topGapY, statusBarH + (topGapY / 3))
            val maxLeft = (screenRect.right - w).coerceAtLeast(screenRect.left)
            val maxTop = (screenRect.bottom - h).coerceAtLeast(top0)

            // 0b. CRITICAL ANTI-JUMP GUARD: If this task is ALREADY visible in mini mode on screen
            //     (e.g. user is dragging/tapping it and isNeedSkipMoveToMini / WM Shell queries default bounds),
            //     preserve its current on-screen position instead of jumping it to another slot!
            if (skipTaskId > 0) {
                val liveMiniRect = findCurrentVisibleMiniBounds(boundsHelper, displayId, skipTaskId)
                if (liveMiniRect != null && !liveMiniRect.isEmpty) {
                    val keepL = liveMiniRect.left.coerceIn(screenRect.left, maxLeft)
                    val keepT = liveMiniRect.top.coerceIn(top0, maxTop)
                    return@runCatching Rect(keepL, keepT, keepL + w, keepT + h)
                }
            }

            val screenW = screenRect.width()
            // Evenly distribute 3 columns across any phone/tablet width without forcing artificial overlap
            val gapX = when {
                !isLandscape && screenW >= 3 * w + 16 -> ((screenW - 3 * w) / 4).coerceIn(8, edgeGapX.coerceAtLeast(24))
                !isLandscape && screenW > 3 * w -> ((screenW - 3 * w) / 2).coerceAtLeast(4)
                else -> edgeGapX
            }

            fun slotRect(slot: Int): Rect {
                val col = slot % MINI_GRID_COLS // 0 = Right, 1 = Center, 2 = Left
                val row = slot / MINI_GRID_COLS
                val rawLeft = when (col) {
                    0 -> screenRect.right - gapX - w
                    1 -> screenRect.left + (screenW - w) / 2
                    else -> screenRect.left + gapX
                }
                val left = rawLeft.coerceIn(screenRect.left, maxLeft)

                val stepY = (h + betweenGapY).coerceAtLeast(1)
                val maxRows = ((screenRect.bottom - top0 + betweenGapY) / stepY).coerceAtLeast(1)
                val effRow = row % maxRows
                val wrapNudge = (row / maxRows) * betweenGapY.coerceAtLeast(20)
                val top = (top0 + effRow * stepY + wrapNudge).coerceIn(top0, maxTop)
                return Rect(left, top, left + w, top + h)
            }

            val occupied = collectOccupiedMiniRects(boundsHelper, displayId, skipTaskId)

            // 1. Keep Pos: restore exact remembered rect/slot for this task if unoccupied
            if (skipTaskId > 0) {
                val savedRect = taskMiniRectMap[skipTaskId]
                if (savedRect != null &&
                    abs(savedRect.width() - w) <= w / 3 &&
                    abs(savedRect.height() - h) <= h / 3
                ) {
                    val left = savedRect.left.coerceIn(screenRect.left, maxLeft)
                    val top = savedRect.top.coerceIn(top0, maxTop)
                    val candidate = Rect(left, top, left + w, top + h)
                    if (!isRectOccupied(candidate, occupied)) {
                        recentAssignedMap[skipTaskId] = Rect(candidate) to now
                        return@runCatching candidate
                    }
                }
                val savedSlot = taskSlotMap[skipTaskId]
                if (savedSlot != null) {
                    val candidate = slotRect(savedSlot)
                    if (!isRectOccupied(candidate, occupied)) {
                        rememberMiniPosition(skipTaskId, candidate, explicitSlot = savedSlot)
                        recentAssignedMap[skipTaskId] = Rect(candidate) to now
                        return@runCatching candidate
                    }
                }
            }

            // 2. Auto 3-Col Mini Grid: find first unoccupied slot (Right -> Center -> Left, row by row)
            for (slot in 0 until MINI_GRID_MAX_SLOTS) {
                val candidate = slotRect(slot)
                if (!isRectOccupied(candidate, occupied)) {
                    if (skipTaskId > 0) {
                        rememberMiniPosition(skipTaskId, candidate, explicitSlot = slot)
                        recentAssignedMap[skipTaskId] = Rect(candidate) to now
                    }
                    return@runCatching candidate
                }
            }

            // 3. Overflow fallback
            val fallbackSlot = occupied.size % MINI_GRID_MAX_SLOTS
            val fallback = slotRect(fallbackSlot)
            if (skipTaskId > 0) {
                rememberMiniPosition(skipTaskId, fallback, explicitSlot = fallbackSlot)
                recentAssignedMap[skipTaskId] = Rect(fallback) to now
            }
            fallback
        }.getOrDefault(baseRect)
    }

    private fun getDisplayRotation(wmService: Any, displayId: Int): Int {
        if (displayId == 0) {
            (invokeMethodAny(wmService, "getDefaultDisplayRotation") as? Int)?.let { return it }
        }
        val root = readField(wmService, "mRoot")
        val dc = root?.let { invokeMethodAny(it, "getDisplayContent", displayId) }
        return (dc?.let { invokeMethodAny(it, "getRotation") as? Int }) ?: 0
    }

    private fun getScreenBounds(boundsHelper: Any, wmService: Any, rotation: Int, displayId: Int): Rect? {
        val fromHelper = invokeMethodAny(boundsHelper, "getScreenSize", rotation, rotation, false, displayId) as? Rect
        if (fromHelper != null && !fromHelper.isEmpty) {
            return Rect(fromHelper)
        }
        val pt = Point()
        invokeMethodAny(wmService, "getBaseDisplaySize", displayId, pt)
        if (pt.x > 0 && pt.y > 0) {
            return if (rotation == 1 || rotation == 3) {
                Rect(0, 0, maxOf(pt.x, pt.y), minOf(pt.x, pt.y))
            } else {
                Rect(0, 0, minOf(pt.x, pt.y), maxOf(pt.x, pt.y))
            }
        }
        return null
    }

    private fun resolveTaskController(): Any? {
        lastControllerRef?.get()?.let { return it }
        val cl = wmClassLoader ?: return null
        val vfwmCls = runCatching { Class.forName(CLS_VIVO_FREEFORM_WM, false, cl) }.getOrNull() ?: return null
        val vfwm = runCatching {
            vfwmCls.getDeclaredMethod("getInstance").apply { isAccessible = true }.invoke(null)
        }.getOrNull() ?: return null
        val ctrl = invokeMethodAny(vfwm, "getVivoFreeformTaskController") ?: return null
        lastControllerRef = WeakReference(ctrl)
        return ctrl
    }

    private fun findVisibleFreeformTasks(boundsHelper: Any, displayId: Int): List<Any> {
        // Primary: VivoFreeformTaskController.getVisibleFreeformTasks(int) (public on OS 5 & OS 6)
        val ctrl = resolveTaskController()
        if (ctrl != null) {
            val list = invokeMethodAny(ctrl, "getVisibleFreeformTasks", displayId) as? List<*>
            if (list != null) {
                return list.filterNotNull()
            }
        }
        // Fallback: TaskDisplayArea via package-private-safe declared method reflection
        val wmService = readField(boundsHelper, "mWMService") ?: return emptyList()
        val root = readField(wmService, "mRoot") ?: return emptyList()
        val dc = invokeMethodAny(root, "getDisplayContent", displayId) ?: return emptyList()
        val tda = invokeMethodAny(dc, "getDefaultTaskDisplayArea") ?: return emptyList()
        val list = (invokeMethodAny(tda, "getVisibleFreeformTasks") as? List<*>)
            ?: (invokeMethodAny(tda, "getTaskVisibleFreeformTasks") as? List<*>)
            ?: return emptyList()
        return list.filterNotNull()
    }

    private fun findCurrentVisibleMiniBounds(boundsHelper: Any, displayId: Int, taskId: Int): Rect? {
        val visibleTasks = findVisibleFreeformTasks(boundsHelper, displayId)
        for (task in visibleTasks) {
            if (extractTaskId(task) != taskId) continue
            // Only treat as already-in-mini if it's genuinely in mini mode (not mid-transition from regular)
            val alreadyMini = invokeMethodAny(task, "isVivoFreeformMiniWindowMode") == true
            val movingToDefault = invokeMethodAny(task, "isMovingToDefaultMiniFreeformRect") == true
            if (alreadyMini && !movingToDefault) {
                return getTaskDisplayBounds(task)
            }
        }
        return null
    }

    private fun collectOccupiedMiniRects(boundsHelper: Any, displayId: Int, skipTaskId: Int): List<Rect> {
        val occupied = ArrayList<Rect>()
        val now = SystemClock.elapsedRealtime()

        // Prune expired reservations and include active recent assignments for rapid transitions
        val iter = recentAssignedMap.entries.iterator()
        while (iter.hasNext()) {
            val (tid, pair) = iter.next()
            val age = now - pair.second
            if (age > RECENT_ASSIGN_EXPIRE_MS) {
                iter.remove()
            } else if (age <= RECENT_ASSIGN_ACTIVE_MS && tid != skipTaskId) {
                occupied.add(pair.first)
            }
        }

        val visibleTasks = findVisibleFreeformTasks(boundsHelper, displayId)
        for (task in visibleTasks) {
            val tid = extractTaskId(task)
            if (skipTaskId > 0 && tid == skipTaskId) continue
            if (!isMiniFreeformTask(task)) continue
            val r = getTaskDisplayBounds(task)
            if (r != null && !r.isEmpty) {
                occupied.add(Rect(r))
            }
        }

        return occupied
    }

    private fun isRectOccupied(candidate: Rect, occupied: List<Rect>): Boolean {
        val minOverlapW = (candidate.width() / 4).coerceAtLeast(1)
        val minOverlapH = (candidate.height() / 4).coerceAtLeast(1)
        val inter = Rect()
        for (occ in occupied) {
            if (inter.setIntersect(candidate, occ) &&
                inter.width() > minOverlapW &&
                inter.height() > minOverlapH
            ) {
                return true
            }
        }
        return false
    }

    private fun rememberMiniPosition(
        taskId: Int,
        rect: Rect,
        explicitSlot: Int? = null,
        clearSlot: Boolean = false,
    ) {
        if (taskId <= 0 || rect.isEmpty) return
        if (taskMiniRectMap.size > MAX_REMEMBERED_TASKS) {
            taskMiniRectMap.clear()
            taskSlotMap.clear()
        }
        taskMiniRectMap[taskId] = Rect(rect)
        if (clearSlot) {
            taskSlotMap.remove(taskId)
        } else if (explicitSlot != null) {
            taskSlotMap[taskId] = explicitSlot
        }
    }

    private fun isMiniFreeformTask(task: Any): Boolean {
        if (invokeMethodAny(task, "isVivoFreeformMiniWindowMode") == true) return true
        return invokeMethodAny(task, "isMovingToDefaultMiniFreeformRect") == true
    }

    private fun getTaskDisplayBounds(task: Any): Rect? {
        // Primary: VivoFreeformTaskController.getVivoFreeformTaskDisplayBounds(Task) (public on OS 5 & 6)
        val ctrl = resolveTaskController()
        if (ctrl != null) {
            val r = invokeMethodAny(ctrl, "getVivoFreeformTaskDisplayBounds", task) as? Rect
            if (r != null && !r.isEmpty) return Rect(r)
        }
        // Fallback: TaskDisplayArea.getVivoFreeformTaskDisplayBounds(Task)
        val tda = invokeMethodAny(task, "getDisplayArea") ?: return null
        val r = invokeMethodAny(tda, "getVivoFreeformTaskDisplayBounds", task) as? Rect
        return r?.takeIf { !it.isEmpty }?.let { Rect(it) }
    }

    private fun extractTaskId(task: Any?): Int {
        if (task == null) return -1
        return (readField(task, "mTaskId") as? Int) ?: -1
    }

    private fun readField(obj: Any?, name: String): Any? {
        if (obj == null) return null
        var c: Class<*>? = obj.javaClass
        while (c != null) {
            runCatching {
                return c.getDeclaredField(name).apply { isAccessible = true }.get(obj)
            }
            c = c.superclass
        }
        return null
    }

    private fun readIntField(obj: Any?, name: String, fallback: Int): Int {
        val v = readField(obj, name) as? Int
        return if (v != null && v > 0) v else fallback
    }

    private fun invokeMethodAny(obj: Any, name: String, vararg args: Any?): Any? {
        var c: Class<*>? = obj.javaClass
        while (c != null) {
            for (m in c.declaredMethods) {
                if (m.name != name || m.parameterCount != args.size) continue
                if (!paramsMatch(m.parameterTypes, args)) continue
                return runCatching {
                    m.isAccessible = true
                    m.invoke(obj, *args)
                }.getOrNull()
            }
            c = c.superclass
        }
        return null
    }

    private fun paramsMatch(paramTypes: Array<Class<*>>, args: Array<out Any?>): Boolean {
        for (i in paramTypes.indices) {
            val arg = args[i]
            val p = paramTypes[i]
            if (arg == null) {
                if (p.isPrimitive) return false
                continue
            }
            if (p.isInstance(arg)) continue
            val ok = when (p) {
                Int::class.javaPrimitiveType -> arg is Int
                Boolean::class.javaPrimitiveType -> arg is Boolean
                Float::class.javaPrimitiveType -> arg is Float
                Long::class.javaPrimitiveType -> arg is Long
                Double::class.javaPrimitiveType -> arg is Double
                else -> false
            }
            if (!ok) return false
        }
        return true
    }

    companion object {
        private const val TAG = "OriginHooks/MultiFreeform"
        private const val CLS_UTILS = "com.android.server.wm.VivoFreeformUtils"
        private const val CLS_VIVO_FREEFORM_WM = "com.android.server.wm.VivoFreeformWindowManager"
        private const val CLS_CONTROLLER = "com.android.server.wm.VivoFreeformTaskController"
        private const val CLS_BOUNDS_HELPER = "com.android.server.wm.VivoFreeformTaskBoundsHelper"
        private const val CLS_BOUNDS_UTILS = "com.android.server.wm.VivoFreeformTaskBoundsUtils"
        private const val CLS_GESTURE_LISTENER = "com.android.server.wm.VivoFreeformGesturesPointerEventListener"
        private const val CLS_DISPLAY_AREA = "com.android.server.wm.TaskDisplayArea"
        private const val MINI_GRID_COLS = 3
        private const val MINI_GRID_MAX_SLOTS = 12
        private const val DEDUP_WINDOW_MS = 450L
        private const val REGULAR_TO_MINI_LOCK_MS = 1000L
        private const val RECENT_ASSIGN_ACTIVE_MS = 1500L
        private const val RECENT_ASSIGN_EXPIRE_MS = 3500L
        private const val MAX_REMEMBERED_TASKS = 64
    }
}
