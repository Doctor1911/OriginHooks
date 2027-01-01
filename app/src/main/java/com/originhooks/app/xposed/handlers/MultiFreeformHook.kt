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
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_MULTI_FREEFORM)

    @Volatile private var enabled: Boolean = false
    @Volatile private var maxWindows: Int = 2
    @Volatile private var padBoundsEnabled: Boolean = false
    @Volatile private var miniGridEnabled: Boolean = false
    @Volatile private var cleanedUp: Boolean = false

    // Keep-Pos tracking for Auto 3-Col Mini Grid (taskId -> grid slot / short-term reservation)
    private val taskSlotMap = ConcurrentHashMap<Int, Int>()
    private val recentAssignedMap = ConcurrentHashMap<Int, Pair<Rect, Long>>()
    private val activeMoveToMiniTaskId = ThreadLocal<Int>()
    @Volatile private var lastBoundsHelperRef: WeakReference<Any>? = null
    @Volatile private var lastControllerRef: WeakReference<Any>? = null
    @Volatile private var wmClassLoader: ClassLoader? = null

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader) {
        cleanedUp = false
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
        val miniGestureHelperCls = runCatching { Class.forName(CLS_MINI_GESTURE_HELPER, false, classLoader) }.getOrNull()
        if (miniGestureHelperCls != null) {
            hookMoveToMiniDefaultPosition(miniGestureHelperCls)
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun installSystemUi(classLoader: ClassLoader) {
        cleanedUp = false
        reloadConfig()
        val modelCls = runCatching { Class.forName(CLS_MINIMIZE_MODEL, false, classLoader) }.getOrNull() ?: return
        var count = 0
        for (m in modelCls.declaredMethods) {
            if (m.name != "moveTaskToFront" || m.parameterCount != 3) continue
            if (!List::class.java.isAssignableFrom(m.parameterTypes[2])) continue
            runCatching {
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (!cleanedUp && enabled) {
                            val visibleList = chain.args.getOrNull(2) as? List<*>
                            val limit = maxWindows
                            if (visibleList != null && visibleList.size < limit) {
                                // Stock WM Shell freezes AppIconFoldView for 5s when visibleList.size == 1
                                // (or 2 on fold/pad), expecting system_server to auto-minimize the visible
                                // task. With MultiFreeform enabled and visibleList.size < limit, no task
                                // will be evicted (unless both are games), so freezing leaves the right-edge
                                // FreeFormMinimizeView bubble stuck on screen after un-minimizing.
                                val self = chain.thisObject
                                val bean = chain.args.getOrNull(0)
                                if (!isTwoGameSwapConflict(self, bean, visibleList)) {
                                    return@intercept chain.proceed(arrayOf(bean, chain.args.getOrNull(1), null))
                                }
                            }
                        }
                        chain.proceed()
                    }
                count++
            }
        }
        if (count > 0) {
            module.log(Log.INFO, TAG, "Hooked SystemUI MinimizeModel.moveTaskToFront ($count) for multi-freeform bubble dismiss")
        }
    }

    private fun isTwoGameSwapConflict(model: Any?, bean: Any?, visibleList: List<*>): Boolean {
        if (model == null || bean == null || visibleList.isEmpty()) return false
        return runCatching {
            val taskWrapper = readField(bean, "mVivoFreeformTaskInfo") ?: return@runCatching false
            val incomingPkg = (invokeMethodAny(taskWrapper, "getPackageName") as? String)
                ?.takeIf { it.isNotEmpty() } ?: return@runCatching false
            val proxy = readField(model, "mSystemServicesProxy")
            val specialCls = runCatching {
                Class.forName(CLS_SPECIAL_LIST_UTILS, false, model.javaClass.classLoader)
            }.getOrNull()
            val isGameMethod = specialCls?.declaredMethods?.firstOrNull {
                it.name == "isGameApp" && it.parameterCount == 1 && it.parameterTypes[0] == String::class.java
            }?.apply { isAccessible = true }

            for (item in visibleList) {
                if (item == null) continue
                val baseComp = readField(item, "baseActivity") as? android.content.ComponentName
                val topComp = readField(item, "topActivity") as? android.content.ComponentName
                val visPkg = baseComp?.packageName ?: topComp?.packageName ?: continue
                if (visPkg == incomingPkg) continue
                if (proxy != null) {
                    val allGames = invokeMethodAny(proxy, "isAllGameApps", listOf(incomingPkg, visPkg)) as? Boolean
                    if (allGames == true) return@runCatching true
                }
                if (isGameMethod != null) {
                    val g1 = runCatching { isGameMethod.invoke(null, incomingPkg) as? Boolean }.getOrNull() == true
                    val g2 = runCatching { isGameMethod.invoke(null, visPkg) as? Boolean }.getOrNull() == true
                    if (g1 && g2) return@runCatching true
                }
            }
            false
        }.getOrDefault(false)
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        taskSlotMap.clear()
        recentAssignedMap.clear()
        activeMoveToMiniTaskId.remove()
        lastBoundsHelperRef = null
        lastControllerRef = null
        wmClassLoader = null
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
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
                        if (!cleanedUp && enabled) return@intercept false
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
                            if (cleanedUp) return@intercept chain.proceed()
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
                        if (cleanedUp) return@intercept chain.proceed()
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
                        if (cleanedUp) return@intercept chain.proceed()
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
            if (m.name == "updateVivoFreeformTaskInfo" &&
                m.parameterCount == 2 &&
                m.parameterTypes[1].name == CLS_VIVO_FREEFORM_TASK_INFO
            ) {
                runCatching {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (cleanedUp) return@intercept chain.proceed()
                            chain.thisObject?.let { lastControllerRef = WeakReference(it) }
                            val res = chain.proceed()
                            if (enabled && miniGridEnabled) {
                                val task = chain.args.getOrNull(0)
                                val info = chain.args.getOrNull(1)
                                val taskId = extractTaskId(task)
                                if (task != null && info != null && taskId > 0 && activeMoveToMiniTaskId.get() != taskId) {
                                    val extra = readField(info, "mExtra") as? Bundle
                                    val isUserMiniDragEnd = extra?.getBoolean("resetFocus", false) == true
                                    val isMini = invokeMethodAny(task, "isVivoFreeformMiniWindowMode") == true
                                    val movingDefault = invokeMethodAny(task, "isMovingToDefaultMiniFreeformRect") == true
                                    if (isUserMiniDragEnd && isMini && !movingDefault) {
                                        val rect = readField(info, "mDisplayBounds") as? Rect
                                        if (rect != null && !rect.isEmpty) {
                                            val displayId = (invokeMethodAny(task, "getDisplayId") as? Int) ?: 0
                                            snapRememberedSlotIfAligned(taskId, rect, displayId)
                                        }
                                    }
                                }
                            }
                            res
                        }
                    count++
                }
            } else if (m.name == "minimizeViewMoveToFrontMergeToOpen" &&
                m.parameterCount == 1 &&
                m.returnType == Boolean::class.javaPrimitiveType
            ) {
                runCatching {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val orig = chain.proceed() as? Boolean ?: false
                            if (orig || cleanedUp || !enabled || maxWindows <= 2) return@intercept orig
                            val self = chain.thisObject ?: return@intercept false
                            val task = chain.args.firstOrNull() ?: return@intercept false
                            return@intercept checkMergeToOpenWithLimit(self, task, maxWindows)
                        }
                    count++
                }
            } else if ((m.name == "removeVivoFreeformRootTask" || m.name == "removeVivoFreeformTask") &&
                m.parameterCount >= 1
            ) {
                runCatching {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (cleanedUp) return@intercept chain.proceed()
                            chain.thisObject?.let { lastControllerRef = WeakReference(it) }
                            if (enabled && miniGridEnabled) {
                                val taskId = extractTaskId(chain.args.getOrNull(0))
                                if (taskId > 0) {
                                    taskSlotMap.remove(taskId)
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
                            if (!cleanedUp && enabled && miniGridEnabled) {
                                val task = chain.args.firstOrNull()
                                val taskId = extractTaskId(task)
                                if (task != null && taskId > 0) {
                                    val curBounds = getTaskDisplayBounds(task)
                                    if (curBounds != null && !curBounds.isEmpty) {
                                        val displayId = (invokeMethodAny(task, "getDisplayId") as? Int) ?: 0
                                        snapRememberedSlotIfAligned(taskId, curBounds, displayId)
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
                            if (!cleanedUp && enabled && miniGridEnabled) {
                                val task = chain.args.getOrNull(0)
                                val originBounds = chain.args.getOrNull(1) as? Rect
                                val way = chain.args.getOrNull(2) as? String
                                val taskId = extractTaskId(task)

                                // 1. Preserve our assigned 3-col grid position when shrinking regular -> mini
                                //    (prevents VivoMiniFreeformGestureHelper from forcing endX back to right corner
                                //    when user corner-drags to a width slightly wider than defaultBounds.width())
                                if (way == "regularToMini" && taskId > 0 && originBounds != null && !originBounds.isEmpty) {
                                    val recent = recentAssignedMap[taskId]
                                    if (recent != null && (SystemClock.elapsedRealtime() - recent.second) <= REGULAR_TO_MINI_LOCK_MS) {
                                        val assigned = recent.first
                                        val w = originBounds.width()
                                        val h = originBounds.height()
                                        val slot = taskSlotMap[taskId]
                                        var left = when {
                                            w == assigned.width() -> assigned.left
                                            slot != null && slot % MINI_GRID_COLS == 0 -> assigned.right - w
                                            slot != null && slot % MINI_GRID_COLS == 1 -> assigned.centerX() - (w / 2)
                                            else -> assigned.left
                                        }
                                        var top = assigned.top
                                        val helper = lastBoundsHelperRef?.get()
                                        val wmService = readField(helper, "mWMService")
                                        val displayId = (task?.let { invokeMethodAny(it, "getDisplayId") } as? Int) ?: 0
                                        if (helper != null && wmService != null) {
                                            val rot = getDisplayRotation(wmService, displayId)
                                            val screenRect = getScreenBounds(helper, wmService, rot, displayId)
                                            if (screenRect != null && !screenRect.isEmpty) {
                                                left = left.coerceIn(screenRect.left, (screenRect.right - w).coerceAtLeast(screenRect.left))
                                                top = top.coerceIn(screenRect.top, (screenRect.bottom - h).coerceAtLeast(screenRect.top))
                                            }
                                        }
                                        val finalRect = Rect(left, top, left + w, top + h)
                                        recentAssignedMap[taskId] = Rect(finalRect) to SystemClock.elapsedRealtime()
                                        return@intercept finalRect
                                    }
                                }

                                // 2. Un-minimizing back into mini mode: snap to remembered/free 3-col grid slot
                                if (task != null && originBounds != null && !originBounds.isEmpty &&
                                    way == "unMinimize" && isMiniFreeformTask(task)
                                ) {
                                    val helper = lastBoundsHelperRef?.get()
                                    val displayId = (invokeMethodAny(task, "getDisplayId") as? Int) ?: 0
                                    if (helper != null) {
                                        return@intercept resolveMiniGridBounds(
                                            boundsHelper = helper,
                                            baseRect = originBounds,
                                            skipTaskId = taskId,
                                            displayId = displayId,
                                            allowLiveKeep = false,
                                        )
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
                            if (!cleanedUp && enabled && miniGridEnabled) {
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
            } else if (m.name == "isNeedSkipMoveToMini" &&
                m.parameterCount == 2 &&
                m.returnType == Boolean::class.javaPrimitiveType
            ) {
                runCatching {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (!cleanedUp && enabled && miniGridEnabled) {
                                val self = chain.thisObject
                                val task = chain.args.getOrNull(0)
                                val opType = (chain.args.getOrNull(1) as? Int) ?: -1
                                if (self != null && task != null && (opType == 22 || opType == 23 || opType == 40)) {
                                    val alreadyMini = invokeMethodAny(task, "isVivoFreeformMiniWindowMode") == true
                                    val movingDefault = invokeMethodAny(task, "isMovingToDefaultMiniFreeformRect") == true
                                    if (alreadyMini && !movingDefault) {
                                        val isMiniSized = invokeMethodAny(self, "isLessThanFreeformMiniWindowCritical", task) == true
                                        if (isMiniSized) {
                                            return@intercept true
                                        }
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
            module.log(Log.INFO, TAG, "Hooked VivoFreeformGesturesPointerEventListener mini hooks ($count)")
        }
    }

    private fun hookMoveToMiniDefaultPosition(miniGestureHelperCls: Class<*>) {
        var count = 0
        for (m in miniGestureHelperCls.declaredMethods) {
            if (m.name != "moveToMiniFreeformDefaultPosition") continue
            runCatching {
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (cleanedUp || !enabled || !miniGridEnabled) return@intercept chain.proceed()
                        val taskId = extractTaskId(chain.args.getOrNull(0))
                        if (taskId <= 0) return@intercept chain.proceed()
                        val prev = activeMoveToMiniTaskId.get()
                        activeMoveToMiniTaskId.set(taskId)
                        try {
                            chain.proceed()
                        } finally {
                            if (prev == null) {
                                activeMoveToMiniTaskId.remove()
                            } else {
                                activeMoveToMiniTaskId.set(prev)
                            }
                        }
                    }
                count++
            }
        }
        if (count > 0) {
            module.log(Log.INFO, TAG, "Hooked VivoMiniFreeformGestureHelper.moveToMiniFreeformDefaultPosition ($count)")
        }
    }

    private data class MiniGridLayout(
        val screenRect: Rect,
        val w: Int,
        val h: Int,
        val outerGapX: Int,
        val top0: Int,
        val betweenGapY: Int,
        val maxLeft: Int,
        val maxTop: Int,
    ) {
        fun slotRect(slot: Int): Rect {
            val col = slot % MINI_GRID_COLS // 0 = Right, 1 = Center, 2 = Left
            val row = slot / MINI_GRID_COLS
            val screenW = screenRect.width()
            val rawLeft = when (col) {
                0 -> screenRect.right - outerGapX - w
                1 -> screenRect.left + (screenW - w) / 2
                else -> screenRect.left + outerGapX
            }
            val left = rawLeft.coerceIn(screenRect.left, maxLeft)
            val stepY = (h + betweenGapY).coerceAtLeast(1)
            val maxRows = ((screenRect.bottom - top0 + betweenGapY) / stepY).coerceAtLeast(1)
            val effRow = row % maxRows
            val wrapNudge = (row / maxRows) * betweenGapY.coerceAtLeast(20)
            val top = (top0 + effRow * stepY + wrapNudge).coerceIn(top0, maxTop)
            return Rect(left, top, left + w, top + h)
        }
    }

    private fun buildMiniGridLayout(boundsHelper: Any, w: Int, h: Int, displayId: Int): MiniGridLayout? {
        val wmService = readField(boundsHelper, "mWMService") ?: return null
        val gesturesHelper = readField(boundsHelper, "mHelper")
        val rotation = getDisplayRotation(wmService, displayId)
        val isLandscape = rotation == 1 || rotation == 3
        val screenRect = getScreenBounds(boundsHelper, wmService, rotation, displayId) ?: return null

        val edgeGapX = readIntField(gesturesHelper, "mMiniFreeformDefaultGapWidth", 24).coerceAtLeast(12)
        val topGapY = readIntField(gesturesHelper, "mMiniFreeformDefaultGapHeight", 24).coerceAtLeast(12)
        val betweenGapY = readIntField(gesturesHelper, "mMiniFreeformDefaultGapHeightBetween", 28).coerceAtLeast(16)
        val statusBarH = readIntField(gesturesHelper, "mStatusBarHeight", 0).coerceAtLeast(0)

        val top0 = maxOf(screenRect.top + topGapY, statusBarH + (topGapY / 3))
        val maxLeft = (screenRect.right - w).coerceAtLeast(screenRect.left)
        val maxTop = (screenRect.bottom - h).coerceAtLeast(top0)
        val screenW = screenRect.width()

        // Respect Vivo MiniFreeFormPositionHelper's exact outer safe margin (mMiniFreeformDefaultGapWidth,
        // e.g. 60px on 1080p) whenever 3 columns fit comfortably so touching a slot 0/2 mini window never
        // triggers a WM Shell edge rebound!
        val outerGapX = when {
            !isLandscape && screenW >= 3 * w + 2 * edgeGapX + 16 -> edgeGapX
            !isLandscape && screenW >= 3 * w + 16 -> ((screenW - 3 * w) / 4).coerceIn(8, edgeGapX)
            !isLandscape && screenW > 3 * w -> ((screenW - 3 * w) / 2).coerceAtLeast(4)
            else -> edgeGapX
        }
        return MiniGridLayout(screenRect, w, h, outerGapX, top0, betweenGapY, maxLeft, maxTop)
    }

    private fun snapRememberedSlotIfAligned(taskId: Int, rect: Rect, displayId: Int) {
        if (taskId <= 0 || rect.isEmpty) return
        val helper = lastBoundsHelperRef?.get() ?: return
        val layout = buildMiniGridLayout(helper, rect.width(), rect.height(), displayId) ?: return
        val sr = layout.screenRect
        // Ignore off-screen edge-minimize drags and bottom delete-zone drags (y near bottom trash circle)
        val deleteZoneTop = sr.bottom - maxOf(rect.height() / 2, (sr.height() * 0.22f).toInt())
        if (rect.left < sr.left - (rect.width() / 4) ||
            rect.right > sr.right + (rect.width() / 4) ||
            rect.centerY() >= deleteZoneTop
        ) {
            return
        }
        var bestSlot = -1
        var bestDist = Int.MAX_VALUE
        val maxDx = (rect.width() * 0.38f).toInt().coerceAtLeast(36)
        val maxDy = (rect.height() * 0.38f).toInt().coerceAtLeast(36)
        for (slot in 0 until MINI_GRID_MAX_SLOTS) {
            val srSlot = layout.slotRect(slot)
            val dx = abs(rect.centerX() - srSlot.centerX())
            val dy = abs(rect.centerY() - srSlot.centerY())
            if (dx <= maxDx && dy <= maxDy) {
                val dist = dx + dy
                if (dist < bestDist) {
                    bestDist = dist
                    bestSlot = slot
                }
            }
        }
        if (bestSlot >= 0) {
            rememberSlot(taskId, bestSlot)
            module.log(Log.INFO, TAG, "MiniGrid remembered slot=$bestSlot task=$taskId from dragged $rect")
        }
    }

    /**
     * Auto 3-Col Mini Grid & Keep Pos:
     * Places mini freeform windows neatly in 3 columns ordered Right -> Center -> Left across rows,
     * restores a task to its remembered grid slot when unoccupied, and NEVER teleports a task
     * that is already visible in mini mode (prevents jumping during user drag/interaction).
     */
    private fun resolveMiniGridBounds(
        boundsHelper: Any,
        baseRect: Rect,
        skipTaskId: Int,
        displayId: Int,
        allowLiveKeep: Boolean = true,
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

            val layout = buildMiniGridLayout(boundsHelper, w, h, displayId) ?: return@runCatching baseRect

            // 0b. CRITICAL ANTI-JUMP GUARD: If this task is ALREADY visible in mini mode on screen
            //     and NOT actively transitioning via moveToMiniFreeformDefaultPosition()
            //     (note: on OS 6/7 VivoWOCImpl.onMiniFreeFormChangeStart sets isVivoFreeformMiniWindowMode(true)
            //     BEFORE calling moveToMiniFreeformDefaultPosition!), preserve its current on-screen mini position.
            val inMoveToMini = skipTaskId > 0 && activeMoveToMiniTaskId.get() == skipTaskId
            if (allowLiveKeep && skipTaskId > 0 && !inMoveToMini) {
                val liveMiniRect = findCurrentVisibleMiniBounds(boundsHelper, displayId, skipTaskId, w, h)
                if (liveMiniRect != null && !liveMiniRect.isEmpty) {
                    val keepL = liveMiniRect.left.coerceIn(layout.screenRect.left, layout.maxLeft)
                    val keepT = liveMiniRect.top.coerceIn(layout.top0, layout.maxTop)
                    return@runCatching Rect(keepL, keepT, keepL + w, keepT + h)
                }
            }

            val occupied = collectOccupiedMiniRects(boundsHelper, displayId, skipTaskId)

            // 1. Keep Slot: restore remembered 3-col grid slot for this task if unoccupied
            if (skipTaskId > 0) {
                val savedSlot = taskSlotMap[skipTaskId]
                if (savedSlot != null) {
                    val candidate = layout.slotRect(savedSlot)
                    if (!isRectOccupied(candidate, occupied)) {
                        rememberSlot(skipTaskId, savedSlot)
                        recentAssignedMap[skipTaskId] = Rect(candidate) to now
                        module.log(Log.INFO, TAG, "MiniGrid restore slot=$savedSlot task=$skipTaskId -> $candidate (occ=${occupied.size})")
                        return@runCatching candidate
                    }
                }
            }

            // 2. Auto 3-Col Mini Grid: find first unoccupied slot (Right -> Center -> Left, row by row)
            for (slot in 0 until MINI_GRID_MAX_SLOTS) {
                val candidate = layout.slotRect(slot)
                if (!isRectOccupied(candidate, occupied)) {
                    if (skipTaskId > 0) {
                        rememberSlot(skipTaskId, slot)
                        recentAssignedMap[skipTaskId] = Rect(candidate) to now
                    }
                    module.log(Log.INFO, TAG, "MiniGrid assign slot=$slot task=$skipTaskId -> $candidate (occ=${occupied.size}, inMove=$inMoveToMini)")
                    return@runCatching candidate
                }
            }

            // 3. Overflow fallback
            val fallbackSlot = occupied.size % MINI_GRID_MAX_SLOTS
            val fallback = layout.slotRect(fallbackSlot)
            if (skipTaskId > 0) {
                rememberSlot(skipTaskId, fallbackSlot)
                recentAssignedMap[skipTaskId] = Rect(fallback) to now
            }
            module.log(Log.INFO, TAG, "MiniGrid overflow slot=$fallbackSlot task=$skipTaskId -> $fallback (occ=${occupied.size})")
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

    private fun findCurrentVisibleMiniBounds(
        boundsHelper: Any,
        displayId: Int,
        taskId: Int,
        expectedMiniW: Int,
        expectedMiniH: Int,
    ): Rect? {
        val visibleTasks = findVisibleFreeformTasks(boundsHelper, displayId)
        for (task in visibleTasks) {
            if (extractTaskId(task) != taskId) continue
            // Only treat as already-in-mini if it's genuinely in mini mode AND already mini-sized
            // (not a regular window mid-transition whose flag was just flipped to true).
            val alreadyMini = invokeMethodAny(task, "isVivoFreeformMiniWindowMode") == true
            val movingToDefault = invokeMethodAny(task, "isMovingToDefaultMiniFreeformRect") == true
            if (alreadyMini && !movingToDefault) {
                val rect = getTaskDisplayBounds(task)
                if (rect != null &&
                    !rect.isEmpty &&
                    rect.width() <= (expectedMiniW * 1.35f).toInt() &&
                    rect.height() <= (expectedMiniH * 1.35f).toInt()
                ) {
                    return rect
                }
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

    private fun rememberSlot(taskId: Int, slot: Int) {
        if (taskId <= 0 || slot < 0) return
        if (taskSlotMap.size > MAX_REMEMBERED_TASKS) {
            taskSlotMap.clear()
        }
        taskSlotMap[taskId] = slot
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

    private fun checkMergeToOpenWithLimit(controller: Any, task: Any, limit: Int): Boolean {
        return runCatching {
            val attached = invokeMethodAny(task, "isAttached") == true
            val minimized = invokeMethodAny(task, "isFreeformAndMinimized") == true
            if (!attached || !minimized) return@runCatching false
            val tc = readField(task, "mTransitionController") ?: return@runCatching false
            val collectingType = (invokeMethodAny(tc, "getCollectingTransitionType") as? Int) ?: -1
            val isCollecting = invokeMethodAny(tc, "isCollecting", task) == true
            if (collectingType != 1 || !isCollecting) return@runCatching false
            val inject = invokeMethodAny(task, "getVivoInjectInstance") ?: return@runCatching false
            val startInfo = invokeMethodAny(inject, "getVivoFreeformStartInfo") as? Bundle ?: return@runCatching false
            if (startInfo.getString("entrance_way") != "minimizeView") return@runCatching false
            val displayId = (invokeMethodAny(task, "getDisplayId") as? Int) ?: 0
            val visibleTasks = invokeMethodAny(controller, "getVisibleFreeformTasks", displayId) as? List<*>
                ?: return@runCatching false
            visibleTasks.size < limit
        }.getOrDefault(false)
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
        // 1. Check public methods first — Class.getMethods() includes interface default methods
        //    such as IVivoTask.IVivoTaskExport.isVivoFreeformMiniWindowMode() /
        //    isMovingToDefaultMiniFreeformRect() which Class.getDeclaredMethods() never returns.
        for (m in obj.javaClass.methods) {
            if (m.name != name || m.parameterCount != args.size) continue
            if (!paramsMatch(m.parameterTypes, args)) continue
            return runCatching {
                m.isAccessible = true
                m.invoke(obj, *args)
            }.getOrNull()
        }
        // 2. Fallback to non-public declared methods up the superclass chain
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
        private const val CLS_MINI_GESTURE_HELPER = "com.android.server.wm.VivoMiniFreeformGestureHelper"
        private const val CLS_VIVO_FREEFORM_TASK_INFO = "vivo.app.vivofreeform.VivoFreeformTaskInfo"
        private const val CLS_DISPLAY_AREA = "com.android.server.wm.TaskDisplayArea"
        private const val CLS_MINIMIZE_MODEL = "com.android.wm.shell.vivofreeform.minimize.model.MinimizeModel"
        private const val CLS_SPECIAL_LIST_UTILS = "com.android.wm.shell.vivofreeform.utils.VivoFreeformSpecialListUtils"
        private const val MINI_GRID_COLS = 3
        private const val MINI_GRID_MAX_SLOTS = 12
        private const val DEDUP_WINDOW_MS = 450L
        private const val REGULAR_TO_MINI_LOCK_MS = 1000L
        private const val RECENT_ASSIGN_ACTIVE_MS = 1500L
        private const val RECENT_ASSIGN_EXPIRE_MS = 3500L
        private const val MAX_REMEMBERED_TASKS = 64
    }
}
