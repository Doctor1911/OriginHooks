package com.originhooks.app.xposed.handlers

import android.content.SharedPreferences
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.RectF
import android.os.IBinder
import android.os.Handler
import android.os.Looper
import android.os.Parcel
import android.util.Log
import android.view.Choreographer
import android.view.Surface
import android.view.SurfaceControl
import android.view.View
import android.widget.TextView
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Hardware-accelerated Projective Trapezoid Genie & Liquid Warp App Open/Close Animation
 * for OriginOS Launcher (`com.bbk.launcher2`, Dual OriginOS 5 + OriginOS 6).
 *
 * Clean-room MIT implementation with two native GPU engines:
 * 1. **Projective Perspective Genie** (`auto` / `bottom` / `top`, default):
 *    Intercepts desktop icon open/close transitions (`WIN_TOF_ICON` / `WIN_TOF_CENTER`) in
 *    `BBKLauncher2` and drives both the live app leash and the floating icon surface at full
 *    display refresh rate via `Choreographer` + `Matrix.setPolyToPoly` +
 *    `SurfaceControl.Transaction.setPerspective(sc, perspx, perspy)`:
 *    - Upper-half icons pinch the TOP edge toward the icon's X (`/   \`).
 *    - Lower-half icons pinch the BOTTOM edge toward the icon's X (`\   /`).
 *    - Horizontal UI lines remain strictly horizontal with smooth critically-damped timing
 *      and full mid-flight interruptibility.
 * 2. **OriginOS 6 Liquid Warp** (`sf_liquid`):
 *    Enables Vivo's built-in SurfaceFlinger `WindowTransition.isSupportDeform` curved mesh.
 */
class LauncherGenieAnimHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_LAUNCHER_GENIE_ANIM)

    @Volatile private var enabled: Boolean = false
    @Volatile private var genieStyle: String = HookPreferences.GENIE_STYLE_AUTO
    @Volatile private var intensityPct: Int = HookPreferences.GENIE_INTENSITY_DEFAULT
    @Volatile private var stretchPct: Int = HookPreferences.GENIE_STRETCH_DEFAULT
    @Volatile private var throwHeightPct: Int = HookPreferences.GENIE_THROW_HEIGHT_DEFAULT
    @Volatile private var cornerRadiusPct: Int = HookPreferences.GENIE_CORNER_RADIUS_DEFAULT
    @Volatile private var stiffness: Int = HookPreferences.GENIE_STIFFNESS_DEFAULT
    @Volatile private var applyOnOpen: Boolean = true
    @Volatile private var applyOnClose: Boolean = true
    @Volatile private var keepDynamicBlur: Boolean = true

    private val mainHandler = Handler(Looper.getMainLooper())
    private val handleSeq = AtomicInteger(SYNTHETIC_HANDLE_BASE)
    private val activeSessions = ConcurrentHashMap<Int, GenieSession>()

    @Volatile private var frameScheduled = false
    private val choreographerCallback = Choreographer.FrameCallback { frameTimeNanos ->
        frameScheduled = false
        stepAllSessions(frameTimeNanos)
    }

    // Reflection caches for hidden SurfaceControl.Transaction APIs
    private var setMatrixMethod: Method? = null
    private var setPerspectiveMethod: Method? = null
    private var setRelativeLayerMethod: Method? = null
    private var setCornerRadiusG2Method: Method? = null
    private var setCornerRadiusMethod: Method? = null
    @Volatile private var perspectiveChecked = false
    @Volatile private var perspectiveAvailable = false
    private val pendingReleaseOverlays = Collections.synchronizedList(ArrayList<IconOverlay>())

    // Reflection caches for SF Liquid Warp fallback (WindowTransition)
    @Volatile private var wtFieldsResolved: Boolean = false
    private var transitField: Field? = null
    private var isOpenAnimField: Field? = null
    private var displayWidthField: Field? = null
    private var displayHeightField: Field? = null
    private var motionBlurField: Field? = null
    private var rectAnimField: Field? = null
    private var startRectField: Field? = null
    private var targetRectField: Field? = null
    private var windowEffectStyleField: Field? = null
    private var dyBlurEnabledField: Field? = null
    private var deformEnabledField: Field? = null
    private var deformTypeField: Field? = null
    private var handSpeedField: Field? = null
    private var deformSpringField: Field? = null
    private var winEffectFlagField: Field? = null
    private var springModelCtor: Constructor<*>? = null

    // Reflection caches for BBKLauncher2 transition runtime (w5, apptransition.c, p.h, p.v)
    private var w5WindowInfoField: Field? = null
    private var w5IconHelperField: Field? = null
    private var w5AnimTypeField: Field? = null
    private var w5SupportSfField: Field? = null
    private var w5TransitionObjField: Field? = null
    private var w5IconWindowInfoField: Field? = null
    private var w5SetHandleMethod: Method? = null
    private var w5NotifyStartMethod: Method? = null
    private var hSetFloatingMethod: Method? = null
    private var hHideMethod: Method? = null
    private var hGetIconWindowMethod: Method? = null
    private var iconWindowHideMethod: Method? = null
    private var vSingletonMethod: Method? = null
    private var vSetSfStateMethod: Method? = null
    private var z2SingletonMethod: Method? = null
    private var z2FirstFrameNotifyMethod: Method? = null
    private var wtGetLauncherScMethod: Method? = null
    @Volatile private var loggedSessionCount = 0

    fun install(cl: ClassLoader) {
        activeInstance = this
        reloadConfig()
        resolveSurfaceControlExtras()
        val hookedOs6 = hookPerspectiveStrategy(cl)
        if (!hookedOs6) {
            hookOs5PerspectiveStrategy(cl)
        }
        hookWindowTransitionLiquidFallback(cl)
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key != null &&
            key != enabledKey &&
            key != HookPreferences.KEY_GENIE_STYLE &&
            key != HookPreferences.KEY_GENIE_INTENSITY &&
            key != HookPreferences.KEY_GENIE_STRETCH &&
            key != HookPreferences.KEY_GENIE_THROW_HEIGHT &&
            key != HookPreferences.KEY_GENIE_CORNER_RADIUS &&
            key != HookPreferences.KEY_GENIE_STIFFNESS &&
            key != HookPreferences.KEY_GENIE_ON_OPEN &&
            key != HookPreferences.KEY_GENIE_ON_CLOSE &&
            key != HookPreferences.KEY_GENIE_KEEP_BLUR
        ) {
            return
        }
        reloadConfig()
        if (!enabled) {
            mainHandler.post { cancelAllSessions(finishCleanly = true) }
        }
    }

    fun cleanupForHotReload() {
        enabled = false
        wtFieldsResolved = false
        loggedSessionCount = 0
        mainHandler.post {
            cancelAllSessions(finishCleanly = true)
            mainHandler.removeCallbacksAndMessages(null)
        }
        if (activeInstance === this) {
            activeInstance = null
        }
    }

    private fun reloadConfig() {
        val prefs = runCatching { prefsProvider() }.getOrNull() ?: return
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        genieStyle = runCatching {
            prefs.getString(HookPreferences.KEY_GENIE_STYLE, HookPreferences.GENIE_STYLE_AUTO)
        }.getOrNull().takeIf { it in HookPreferences.VALID_GENIE_STYLES }
            ?: HookPreferences.GENIE_STYLE_AUTO
        intensityPct = runCatching {
            prefs.getInt(HookPreferences.KEY_GENIE_INTENSITY, HookPreferences.GENIE_INTENSITY_DEFAULT)
        }.getOrDefault(HookPreferences.GENIE_INTENSITY_DEFAULT)
            .coerceIn(HookPreferences.GENIE_INTENSITY_MIN, HookPreferences.GENIE_INTENSITY_MAX)
        stretchPct = runCatching {
            prefs.getInt(HookPreferences.KEY_GENIE_STRETCH, HookPreferences.GENIE_STRETCH_DEFAULT)
        }.getOrDefault(HookPreferences.GENIE_STRETCH_DEFAULT)
            .coerceIn(HookPreferences.GENIE_STRETCH_MIN, HookPreferences.GENIE_STRETCH_MAX)
        throwHeightPct = runCatching {
            prefs.getInt(HookPreferences.KEY_GENIE_THROW_HEIGHT, HookPreferences.GENIE_THROW_HEIGHT_DEFAULT)
        }.getOrDefault(HookPreferences.GENIE_THROW_HEIGHT_DEFAULT)
            .coerceIn(HookPreferences.GENIE_THROW_HEIGHT_MIN, HookPreferences.GENIE_THROW_HEIGHT_MAX)
        cornerRadiusPct = runCatching {
            prefs.getInt(HookPreferences.KEY_GENIE_CORNER_RADIUS, HookPreferences.GENIE_CORNER_RADIUS_DEFAULT)
        }.getOrDefault(HookPreferences.GENIE_CORNER_RADIUS_DEFAULT)
            .coerceIn(HookPreferences.GENIE_CORNER_RADIUS_MIN, HookPreferences.GENIE_CORNER_RADIUS_MAX)
        stiffness = runCatching {
            prefs.getInt(HookPreferences.KEY_GENIE_STIFFNESS, HookPreferences.GENIE_STIFFNESS_DEFAULT)
        }.getOrDefault(HookPreferences.GENIE_STIFFNESS_DEFAULT)
            .coerceIn(HookPreferences.GENIE_STIFFNESS_MIN, HookPreferences.GENIE_STIFFNESS_MAX)
        applyOnOpen = runCatching { prefs.getBoolean(HookPreferences.KEY_GENIE_ON_OPEN, true) }.getOrDefault(true)
        applyOnClose = runCatching { prefs.getBoolean(HookPreferences.KEY_GENIE_ON_CLOSE, true) }.getOrDefault(true)
        keepDynamicBlur = runCatching { prefs.getBoolean(HookPreferences.KEY_GENIE_KEEP_BLUR, true) }.getOrDefault(true)
    }

    private fun resolveSurfaceControlExtras() {
        if (perspectiveChecked) return
        perspectiveChecked = true
        val txCls = SurfaceControl.Transaction::class.java
        setMatrixMethod = runCatching {
            txCls.getDeclaredMethod(
                "setMatrix",
                SurfaceControl::class.java,
                Float::class.javaPrimitiveType,
                Float::class.javaPrimitiveType,
                Float::class.javaPrimitiveType,
                Float::class.javaPrimitiveType,
            ).apply { isAccessible = true }
        }.getOrNull()
        setPerspectiveMethod = runCatching {
            txCls.getDeclaredMethod(
                "setPerspective",
                SurfaceControl::class.java,
                Float::class.javaPrimitiveType,
                Float::class.javaPrimitiveType,
            ).apply { isAccessible = true }
        }.getOrNull()
        setRelativeLayerMethod = runCatching {
            txCls.getDeclaredMethod(
                "setRelativeLayer",
                SurfaceControl::class.java,
                SurfaceControl::class.java,
                Int::class.javaPrimitiveType,
            ).apply { isAccessible = true }
        }.getOrNull()
        setCornerRadiusG2Method = runCatching {
            txCls.getDeclaredMethod(
                "setCornerRadius",
                SurfaceControl::class.java,
                Float::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType,
            ).apply { isAccessible = true }
        }.getOrNull()
        setCornerRadiusMethod = runCatching {
            txCls.getDeclaredMethod(
                "setCornerRadius",
                SurfaceControl::class.java,
                Float::class.javaPrimitiveType,
            ).apply { isAccessible = true }
        }.getOrNull()
        // OriginOS 5 exposes only the 4-float affine setMatrix; OriginOS 6+ adds setPerspective.
        // The engine works on both: on OS5 applyProjectiveTransform falls back to the affine part.
        perspectiveAvailable = setMatrixMethod != null
        module.log(
            if (perspectiveAvailable) Log.INFO else Log.WARN,
            TAG,
            "SurfaceControl perspective engine available=$perspectiveAvailable " +
                "(matrix=${setMatrixMethod != null}, perspective=${setPerspectiveMethod != null}, " +
                "mode=${if (setPerspectiveMethod != null) "projective" else "affine"})",
        )
    }

    // ---- Engine 1A: OriginOS 6 Projective Perspective Genie (Fast Path + Dynamic R8 Discovery) ----

    private fun hookPerspectiveStrategy(cl: ClassLoader): Boolean {
        if (!perspectiveAvailable) return false
        var t0Cls = loadClassOrNull(cl, CLASS_SF_STRATEGY)
        var animServerCls = loadClassOrNull(cl, CLASS_ANIM_SERVER)
        var w5Cls = loadClassOrNull(cl, CLASS_WINDOW_ANIM_HELPER)

        // Dynamic structural fallback if R8 renamed p.n / d.t0 / apptransition.w5 in a newer OS 6 build
        if (animServerCls == null && loadClassOrNull(cl, CLASS_WINDOW_TRANSITION) != null) {
            animServerCls = discoverOs6AnimServer(cl)
        }
        if (t0Cls != null && w5Cls == null) {
            w5Cls = t0Cls.declaredMethods
                .firstOrNull {
                    it.returnType == Int::class.javaPrimitiveType &&
                        it.parameterCount == 1 &&
                        !it.parameterTypes[0].isPrimitive
                }?.parameterTypes?.get(0)
        }
        if (t0Cls == null || animServerCls == null || w5Cls == null) {
            module.log(
                Log.INFO,
                TAG,
                "OS 6 perspective classes absent (t0=${t0Cls != null}, srv=${animServerCls != null}, w5=${w5Cls != null}) — checking OS 5 bridge",
            )
            return false
        }

        resolveRuntimeHandles(cl, w5Cls)

        // 1. Hook startAnim(w5) -> int (fast path "l", fallback to unique (w5)->int method)
        if (hookedClasses.add(t0Cls)) {
            val startMethod = runCatching {
                t0Cls.getDeclaredMethod("l", w5Cls)
            }.getOrNull() ?: t0Cls.declaredMethods.firstOrNull {
                it.parameterCount == 1 &&
                    it.parameterTypes[0] == w5Cls &&
                    it.returnType == Int::class.javaPrimitiveType
            }
            if (startMethod != null && startMethod.returnType == Int::class.javaPrimitiveType) {
                startMethod.isAccessible = true
                runCatching {
                    module.hook(startMethod)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val inst = activeInstance
                            val w5 = chain.getArg(0)
                            if (inst != null && w5 != null && inst.shouldUsePerspectiveEngine()) {
                                val synthetic = inst.tryStartPerspectiveSession(w5)
                                if (synthetic != null) {
                                    return@intercept synthetic
                                }
                            }
                            chain.proceed()
                        }
                    module.log(Log.INFO, TAG, "Hooked OS 6 SFAnimStrategy.${startMethod.name} for 120fps Perspective Genie")
                }.onFailure { err ->
                    module.log(Log.WARN, TAG, "Failed hooking OS 6 SFAnimStrategy: ${err.message}")
                }
            }
        }

        // 2. Hook AnimationServer lifecycle methods (fast-path names + signature fallback for R8 resilience)
        if (hookedClasses.add(animServerCls)) {
            hookAnimServerMethodCompat(
                animServerCls,
                fastName = "a",
                matcher = { it.parameterCount == 2 && it.parameterTypes[0] == Int::class.javaPrimitiveType && it.returnType == Void.TYPE },
            ) { inst, handle, _ ->
                inst.cancelSession(handle, finishCleanly = true)
                null
            }
            hookAnimServerMethodCompat(
                animServerCls,
                fastName = "c",
                matcher = { it.parameterCount == 1 && it.parameterTypes[0] == Int::class.javaPrimitiveType && it.returnType == Float::class.javaPrimitiveType },
            ) { inst, handle, _ ->
                inst.getSessionProgress(handle)
            }
            hookAnimServerMethodCompat(
                animServerCls,
                fastName = "m",
                matcher = { it.parameterCount == 1 && it.parameterTypes[0] == Int::class.javaPrimitiveType && ArrayList::class.java.isAssignableFrom(it.returnType) },
            ) { inst, handle, _ ->
                inst.interruptSessionForUpSlide(handle)
            }
            hookAnimServerMethodCompat(
                animServerCls,
                fastName = "o",
                matcher = { it.parameterCount == 2 && it.parameterTypes[0] == Int::class.javaPrimitiveType && it.parameterTypes[1] == RectF::class.java },
            ) { inst, handle, args ->
                val rect = args.getOrNull(1) as? RectF
                if (rect != null) inst.updateSessionTargetRect(handle, rect)
                null
            }
            hookAnimServerMethodCompat(
                animServerCls,
                fastName = "g",
                matcher = {
                    it.parameterCount == 3 &&
                        it.parameterTypes[0] == Int::class.javaPrimitiveType &&
                        it.parameterTypes[1] == Float::class.javaPrimitiveType &&
                        it.parameterTypes[2] == Float::class.javaPrimitiveType
                },
            ) { inst, handle, args ->
                val ox = (args.getOrNull(1) as? Number)?.toFloat() ?: 0f
                val oy = (args.getOrNull(2) as? Number)?.toFloat() ?: 0f
                inst.updateSessionOffset(handle, ox, oy)
                null
            }
            animServerCls.declaredMethods
                .filter {
                    it.parameterCount == 3 &&
                        it.parameterTypes[0] == Int::class.javaPrimitiveType &&
                        List::class.java.isAssignableFrom(it.parameterTypes[1])
                }
                .forEach { m ->
                    hookSingleAnimServerMethod(m) { inst, handle, args ->
                        @Suppress("UNCHECKED_CAST")
                        val list = args.getOrNull(1) as? List<SurfaceControl>
                        if (list != null) inst.updateSessionLeashes(handle, list)
                        null
                    }
                }
            // Reverse hooks: (int, boolean, ...) -> boolean
            animServerCls.declaredMethods
                .filter {
                    it.parameterCount >= 3 &&
                        it.parameterTypes[0] == Int::class.javaPrimitiveType &&
                        it.parameterTypes[1] == Boolean::class.javaPrimitiveType &&
                        it.returnType == Boolean::class.javaPrimitiveType
                }
                .forEach { m ->
                    hookSingleAnimServerMethod(m) { inst, handle, args ->
                        val newIsOpen = (args.getOrNull(1) as? Boolean) ?: false
                        inst.reverseSession(handle, newIsOpen)
                    }
                }
            module.log(Log.INFO, TAG, "Hooked OS 6 AnimationServer (${animServerCls.name}) lifecycle methods")
        }
        return true
    }

    private fun discoverOs6AnimServer(cl: ClassLoader): Class<*>? {
        for (ch in 'a'..'z') {
            val cand = loadClassOrNull(cl, "p.$ch") ?: continue
            val hasProgress = cand.declaredMethods.any {
                it.parameterCount == 1 && it.parameterTypes[0] == Int::class.javaPrimitiveType &&
                    it.returnType == Float::class.javaPrimitiveType
            }
            val hasInterrupt = cand.declaredMethods.any {
                it.parameterCount == 1 && it.parameterTypes[0] == Int::class.javaPrimitiveType &&
                    ArrayList::class.java.isAssignableFrom(it.returnType)
            }
            val hasRetarget = cand.declaredMethods.any {
                it.parameterCount == 2 && it.parameterTypes[0] == Int::class.javaPrimitiveType &&
                    it.parameterTypes[1] == RectF::class.java
            }
            if (hasProgress && hasInterrupt && hasRetarget) return cand
        }
        return null
    }

    private fun hookAnimServerMethodCompat(
        cls: Class<*>,
        fastName: String,
        matcher: (Method) -> Boolean,
        handler: (LauncherGenieAnimHook, Int, List<Any?>) -> Any?,
    ) {
        val m = cls.declaredMethods.firstOrNull { it.name == fastName && matcher(it) }
            ?: cls.declaredMethods.firstOrNull(matcher)
            ?: return
        hookSingleAnimServerMethod(m, handler)
    }

    private fun hookSingleAnimServerMethod(
        m: Method,
        handler: (LauncherGenieAnimHook, Int, List<Any?>) -> Any?,
    ) {
        runCatching {
            m.isAccessible = true
            module.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val inst = activeInstance
                    val handle = (chain.getArg(0) as? Int) ?: -1
                    if (inst != null && handle >= SYNTHETIC_HANDLE_BASE) {
                        return@intercept handler(inst, handle, chain.args)
                    }
                    chain.proceed()
                }
        }
    }

    // ---- Engine 1B: OriginOS 5 Projective Perspective Genie (quickstepAppTransition.remote.*) ----

    private fun hookOs5PerspectiveStrategy(cl: ClassLoader) {
        if (!perspectiveAvailable) return
        val transCls = loadClassOrNull(cl, CLASS_OS5_TRANSITION) ?: return
        val launcherAppCls = loadClassOrNull(cl, CLASS_OS5_LAUNCHER_APP_TRANSITION) ?: return

        // Fast path on verified OS 5 build (remote.b), dynamic structural fallback across remote.{a..z}
        var bridgeCls: Class<*>? = loadClassOrNull(cl, "$OS5_REMOTE_PKG.b")
        var startMethod: Method? = bridgeCls?.let {
            findStaticMethodBySig(it, Int::class.javaPrimitiveType!!, launcherAppCls)
        }
        if (bridgeCls == null || startMethod == null) {
            bridgeCls = null
            startMethod = null
            for (ch in 'a'..'z') {
                val cand = loadClassOrNull(cl, "$OS5_REMOTE_PKG.$ch") ?: continue
                val startCand = findStaticMethodBySig(cand, Int::class.javaPrimitiveType!!, launcherAppCls)
                val hasProgress = findStaticMethodBySig(
                    cand,
                    Float::class.javaPrimitiveType!!,
                    Int::class.javaPrimitiveType!!,
                ) != null
                val hasInterrupt = findStaticMethodBySig(
                    cand,
                    ArrayList::class.java,
                    Int::class.javaPrimitiveType!!,
                ) != null
                if (startCand != null && hasProgress && hasInterrupt) {
                    bridgeCls = cand
                    startMethod = startCand
                    break
                }
            }
        }
        if (bridgeCls == null || startMethod == null) return
        if (!hookedClasses.add(bridgeCls)) return

        val fields = resolveOs5TransitionFields(transCls, launcherAppCls, cl) ?: return

        runCatching {
            startMethod.isAccessible = true
            module.hook(startMethod)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val inst = activeInstance
                    val transObj = chain.getArg(0)
                    if (inst != null && transObj != null && inst.shouldUsePerspectiveEngine()) {
                        val synthetic = inst.tryStartOs5PerspectiveSession(transObj, fields)
                        if (synthetic != null) {
                            return@intercept synthetic
                        }
                    }
                    chain.proceed()
                }
        }

        // Hook static lifecycle methods on the OS 5 remote bridge for synthetic handles
        val intVoidMethods = bridgeCls.declaredMethods
            .filter {
                Modifier.isStatic(it.modifiers) &&
                    it.returnType == Void.TYPE &&
                    it.parameterCount == 1 &&
                    it.parameterTypes[0] == Int::class.javaPrimitiveType
            }
            .sortedBy { it.name }
        intVoidMethods.firstOrNull()?.let { cancelM ->
            hookSingleAnimServerMethod(cancelM) { inst, handle, _ ->
                inst.cancelSession(handle, finishCleanly = true)
                null
            }
        }
        findStaticMethodBySig(bridgeCls, Float::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!)?.let { m ->
            hookSingleAnimServerMethod(m) { inst, handle, _ -> inst.getSessionProgress(handle) }
        }
        findStaticMethodBySig(bridgeCls, ArrayList::class.java, Int::class.javaPrimitiveType!!)?.let { m ->
            hookSingleAnimServerMethod(m) { inst, handle, _ -> inst.interruptSessionForUpSlide(handle) }
        }
        findStaticMethodBySig(bridgeCls, Void.TYPE, Int::class.javaPrimitiveType!!, RectF::class.java)?.let { m ->
            hookSingleAnimServerMethod(m) { inst, handle, args ->
                (args.getOrNull(1) as? RectF)?.let { inst.updateSessionTargetRect(handle, it) }
                null
            }
        }
        findStaticMethodBySig(
            bridgeCls,
            Void.TYPE,
            Int::class.javaPrimitiveType!!,
            Float::class.javaPrimitiveType!!,
            Float::class.javaPrimitiveType!!,
        )?.let { m ->
            hookSingleAnimServerMethod(m) { inst, handle, args ->
                val ox = (args.getOrNull(1) as? Number)?.toFloat() ?: 0f
                val oy = (args.getOrNull(2) as? Number)?.toFloat() ?: 0f
                inst.updateSessionOffset(handle, ox, oy)
                null
            }
        }
        findStaticMethodBySig(bridgeCls, Void.TYPE, Int::class.javaPrimitiveType!!, ArrayList::class.java)?.let { m ->
            hookSingleAnimServerMethod(m) { inst, handle, args ->
                @Suppress("UNCHECKED_CAST")
                val list = args.getOrNull(1) as? List<SurfaceControl>
                if (list != null) inst.updateSessionLeashes(handle, list)
                null
            }
        }
        bridgeCls.declaredMethods
            .filter {
                Modifier.isStatic(it.modifiers) &&
                    it.returnType == Boolean::class.javaPrimitiveType &&
                    it.parameterCount >= 2 &&
                    it.parameterTypes[0] == Int::class.javaPrimitiveType &&
                    it.parameterTypes[1] == Boolean::class.javaPrimitiveType
            }
            .forEach { m ->
                hookSingleAnimServerMethod(m) { inst, handle, args ->
                    inst.reverseSession(handle, (args.getOrNull(1) as? Boolean) ?: false)
                }
            }

        module.log(Log.INFO, TAG, "Hooked OS 5 remote Genie bridge (${bridgeCls.name}.${startMethod.name})")
    }

    private fun resolveOs5TransitionFields(
        transCls: Class<*>,
        launcherAppCls: Class<*>,
        cl: ClassLoader,
    ): Os5Fields? {
        val openF = findTypedField(transCls, "c", Boolean::class.javaPrimitiveType!!)
            ?: transCls.declaredFields.firstOrNull { !Modifier.isStatic(it.modifiers) && it.type == Boolean::class.javaPrimitiveType }
                ?.apply { isAccessible = true }
            ?: return null
        val binderF = findTypedField(transCls, "d", IBinder::class.java)
            ?: transCls.declaredFields.firstOrNull { !Modifier.isStatic(it.modifiers) && it.type == IBinder::class.java }
                ?.apply { isAccessible = true }
        val targetsF = findTypedField(transCls, "e", ArrayList::class.java)
            ?: transCls.declaredFields.firstOrNull { !Modifier.isStatic(it.modifiers) && it.type == ArrayList::class.java }
                ?.apply { isAccessible = true }
            ?: return null

        val rectFields = launcherAppCls.declaredFields
            .filter { !Modifier.isStatic(it.modifiers) && it.type == RectF::class.java }
            .onEach { it.isAccessible = true }
        val startRectF = findTypedField(launcherAppCls, "x", RectF::class.java) ?: rectFields.getOrNull(0) ?: return null
        val targetRectF = findTypedField(launcherAppCls, "y", RectF::class.java) ?: rectFields.getOrNull(1) ?: return null

        val floatFields = launcherAppCls.declaredFields
            .filter { !Modifier.isStatic(it.modifiers) && it.type == Float::class.javaPrimitiveType }
            .onEach { it.isAccessible = true }
        val startRadiusF = findTypedField(launcherAppCls, "A", Float::class.javaPrimitiveType!!) ?: floatFields.getOrNull(8)
        val targetRadiusF = findTypedField(launcherAppCls, "B", Float::class.javaPrimitiveType!!) ?: floatFields.getOrNull(9)
        val springParamsF = findTypedField(launcherAppCls, "E", FloatArray::class.java)
            ?: launcherAppCls.declaredFields.firstOrNull { !Modifier.isStatic(it.modifiers) && it.type == FloatArray::class.java }
                ?.apply { isAccessible = true }
        val showIconF = findTypedField(launcherAppCls, "j", Boolean::class.javaPrimitiveType!!)
            ?: launcherAppCls.declaredFields.firstOrNull { !Modifier.isStatic(it.modifiers) && it.type == Boolean::class.javaPrimitiveType }
                ?.apply { isAccessible = true }

        val iconCtrlCls = loadClassOrNull(cl, CLASS_OS5_ICON_CONTROLLER)
        val iconCtrlInstF = iconCtrlCls?.declaredFields
            ?.firstOrNull { Modifier.isStatic(it.modifiers) && it.type == iconCtrlCls }
            ?.apply { isAccessible = true }

        return Os5Fields(
            openField = openF,
            binderField = binderF,
            targetsField = targetsF,
            startRectField = startRectF,
            targetRectField = targetRectF,
            startRadiusField = startRadiusF,
            targetRadiusField = targetRadiusF,
            springParamsField = springParamsF,
            showIconField = showIconF,
            iconControllerInstanceField = iconCtrlInstF,
        )
    }

    private fun tryStartOs5PerspectiveSession(transObj: Any, f: Os5Fields): Int? {
        val isOpen = runCatching { f.openField.getBoolean(transObj) }.getOrNull() ?: return null
        if (isOpen && !applyOnOpen) return null
        if (!isOpen && !applyOnClose) return null

        val startRect = runCatching { f.startRectField.get(transObj) as? RectF }
            .getOrNull()?.takeIf { !it.isEmpty } ?: return null
        val targetRect = runCatching { f.targetRectField.get(transObj) as? RectF }
            .getOrNull()?.takeIf { !it.isEmpty } ?: return null
        val startRadius = runCatching { f.startRadiusField?.getFloat(transObj) }.getOrNull() ?: 60f
        val targetRadius = runCatching { f.targetRadiusField?.getFloat(transObj) }.getOrNull() ?: 60f

        val dm = Resources.getSystem().displayMetrics
        val screenW = dm.widthPixels.coerceAtLeast(1080)
        val screenH = dm.heightPixels.coerceAtLeast(1920)

        val targetsList = runCatching { f.targetsField.get(transObj) as? List<*> }.getOrNull() ?: return null
        val extracted = extractLeashTargets(targetsList.toTypedArray(), null, isOpen, screenW, screenH)
        if (extracted.appLeashes.isEmpty()) return null

        val springParams = runCatching { f.springParamsField?.get(transObj) as? FloatArray }.getOrNull()
        val initVx = if (!isOpen && springParams != null && springParams.size > 19) {
            springParams[18].takeIf { it.isFinite() }?.coerceIn(-1800f, 1800f) ?: 0f
        } else {
            0f
        }
        val initVy = if (!isOpen && springParams != null && springParams.size > 19) {
            springParams[19].takeIf { it.isFinite() }?.coerceIn(-1800f, 1800f) ?: 0f
        } else {
            0f
        }

        val showIcon = runCatching { f.showIconField?.getBoolean(transObj) }.getOrNull() ?: true
        val iconBitmap = if (showIcon) extractOs5IconBitmap(f) else null

        // Extract Runnable callbacks from the OS 5 transition remote binder. The binder class
        // (`j.c`) declares three Runnable fields in this order:
        //   [0] onAnimationFinished (also invoked for unfinished cancel, transact code 1/10002)
        //   [1] onFirstFrame (transact code 10001)
        //   [2] onUnfinished (transact code 10002, may be null)
        // Previous code ran field [0] at start and field [1] again at finish, which fired the
        // launcher's "animation end" callback before the animation even began and left the
        // workspace/home state stuck half-way (intermittent Genie + shrunken home on swipe-up).
        val binder = runCatching { f.binderField?.get(transObj) as? IBinder }.getOrNull()
        val runnableFields = binder?.javaClass?.declaredFields
            ?.filter { !Modifier.isStatic(it.modifiers) && it.type == Runnable::class.java }
            ?: emptyList()
        val runnables = runnableFields.map { rf ->
            runCatching { rf.apply { isAccessible = true }.get(binder) as? Runnable }.getOrNull()
        }
        val onEnd = runnables.getOrNull(0)
        val onFirstFrame = runnables.getOrNull(1)

        // A new transition must never run concurrently with a stale synthetic session: both would
        // drive the same leashes through competing choreographer frames and leave the launcher
        // surface shrunk or the Genie animation dropped. Finish any previous session cleanly first.
        for (stale in activeSessions.values.toList()) {
            finishSession(stale, restoreFinalState = true, immediateCleanup = true)
        }
        flushPendingReleaseOverlays()
        val handle = handleSeq.getAndIncrement()
        val iconRect = RectF(if (isOpen) startRect else targetRect)
        val pinchTop = when (genieStyle) {
            HookPreferences.GENIE_STYLE_TOP -> true
            HookPreferences.GENIE_STYLE_BOTTOM -> false
            else -> iconRect.centerY() < screenH * 0.5f
        }
        val speedScale = (420f / stiffness.toFloat()).coerceIn(0.75f, 1.55f)
        val durationMs = ((if (isOpen) 320f else 360f) * speedScale).toLong().coerceIn(220L, 620L)
        val maxPinch = (0.34f * (intensityPct / 100f)).coerceIn(0f, 0.44f)
        val stretchFactor = (0.24f * (stretchPct / 100f)).coerceIn(0f, 0.36f)
        val throwScale = (throwHeightPct / 100f).coerceIn(0f, 2.0f)
        val radiusScale = (cornerRadiusPct / 100f).coerceIn(0f, 2.0f)

        val iconOverlay = if (iconBitmap != null && !iconBitmap.isRecycled) {
            createIconOverlaySurface(iconBitmap, extracted.appLeashes.first().sc, null, screenW.toFloat(), screenH.toFloat())
        } else {
            null
        }

        val session = GenieSession(
            handle = handle,
            isOpen = isOpen,
            startRect = RectF(startRect),
            targetRect = RectF(targetRect),
            iconRect = iconRect,
            startRadius = startRadius,
            targetRadius = targetRadius,
            initVx = initVx,
            initVy = initVy,
            screenW = screenW.toFloat(),
            screenH = screenH.toFloat(),
            pinchTop = pinchTop,
            maxPinch = maxPinch,
            stretchFactor = stretchFactor,
            throwScale = throwScale,
            radiusScale = radiusScale,
            durationMs = durationMs,
            leashes = extracted.appLeashes.toMutableList(),
            homeLeashes = extracted.homeLeashes.toMutableList(),
            launcherSc = null,
            iconOverlay = iconOverlay,
            hVar = null,
            onFirstFrame = onFirstFrame,
            onEnd = onEnd,
            startTimeMs = -1L,
        )
        activeSessions[handle] = session
        applySessionFrame(session, -1L)
        mainHandler.post { scheduleNextChoreographerFrame() }
        return handle
    }

    private fun extractOs5IconBitmap(f: Os5Fields): Bitmap? {
        val ctrl = runCatching { f.iconControllerInstanceField?.get(null) }.getOrNull() ?: return null
        return runCatching {
            val infoField = ctrl.javaClass.declaredFields
                .firstOrNull { it.type.name.endsWith("IconInfo") }
                ?.apply { isAccessible = true }
            val info = infoField?.get(ctrl) ?: return@runCatching null
            val bmpField = info.javaClass.declaredFields
                .firstOrNull { it.type == Bitmap::class.java }
                ?.apply { isAccessible = true }
            (bmpField?.get(info) as? Bitmap)?.takeIf { !it.isRecycled }
        }.getOrNull()
    }

    private fun loadClassOrNull(cl: ClassLoader, name: String): Class<*>? =
        runCatching { Class.forName(name, false, cl) }.getOrNull()

    private fun findStaticMethodBySig(cls: Class<*>, retType: Class<*>, vararg params: Class<*>): Method? =
        cls.declaredMethods.firstOrNull { m ->
            Modifier.isStatic(m.modifiers) &&
                m.returnType == retType &&
                m.parameterCount == params.size &&
                m.parameterTypes.contentEquals(params)
        }

    private fun resolveRuntimeHandles(cl: ClassLoader, w5Cls: Class<*>) {
        w5WindowInfoField = findFieldByName(w5Cls, "d")
        w5IconHelperField = findFieldByName(w5Cls, "f")
        w5AnimTypeField = findTypedField(w5Cls, "g", Int::class.javaPrimitiveType!!)
        w5SupportSfField = findTypedField(w5Cls, "i", Boolean::class.javaPrimitiveType!!)
        w5TransitionObjField = findFieldByName(w5Cls, "a")
        w5IconWindowInfoField = findFieldByName(w5Cls, "b")
        w5SetHandleMethod = runCatching {
            w5Cls.getDeclaredMethod("G", Int::class.javaPrimitiveType).apply { isAccessible = true }
        }.getOrNull()
        w5NotifyStartMethod = runCatching {
            w5Cls.getDeclaredMethod("y").apply { isAccessible = true }
        }.getOrNull()

        runCatching {
            val hCls = Class.forName(CLASS_ICON_WINDOW_INFO, false, cl)
            hSetFloatingMethod = hCls.getDeclaredMethod(
                "v",
                Boolean::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
            ).apply { isAccessible = true }
            hHideMethod = hCls.getDeclaredMethod("n").apply { isAccessible = true }
            hGetIconWindowMethod = hCls.getDeclaredMethod("i").apply { isAccessible = true }
        }
        runCatching {
            val gCls = Class.forName(CLASS_ICON_WINDOW, false, cl)
            iconWindowHideMethod = gCls.getDeclaredMethod("h").apply { isAccessible = true }
        }
        runCatching {
            val vCls = Class.forName(CLASS_ICON_WINDOW_MGR, false, cl)
            vSingletonMethod = vCls.getDeclaredMethod("l").apply { isAccessible = true }
            vSetSfStateMethod = vCls.getDeclaredMethod("B", Int::class.javaPrimitiveType).apply { isAccessible = true }
        }
        runCatching {
            val z2Cls = Class.forName(CLASS_LAUNCHER_TRANSITION_MGR, false, cl)
            z2SingletonMethod = z2Cls.getDeclaredMethod("S0").apply { isAccessible = true }
            z2FirstFrameNotifyMethod = z2Cls.getDeclaredMethod("X3").apply { isAccessible = true }
        }
        runCatching {
            val wtCls = Class.forName(CLASS_WINDOW_TRANSITION, false, cl)
            wtGetLauncherScMethod = wtCls.getDeclaredMethod("c", View::class.java).apply {
                isAccessible = true
            }
        }
    }

    private fun shouldUsePerspectiveEngine(): Boolean =
        enabled && perspectiveAvailable && genieStyle != HookPreferences.GENIE_STYLE_SF_LIQUID

    private fun tryStartPerspectiveSession(w5: Any): Int? {
        val supportSf = runCatching { w5SupportSfField?.getBoolean(w5) == true }.getOrDefault(false)
        if (!supportSf) return null

        val animType = runCatching { w5AnimTypeField?.getInt(w5) ?: -1 }.getOrDefault(-1)
        // Only intercept normal Launcher app transitions (type 3 or 4); leave Atomic Island (12),
        // FloatingWindow (17), and reverse (1) untouched.
        if (animType != 3 && animType != 4) return null

        val transObj = runCatching { w5TransitionObjField?.get(w5) }.getOrNull() ?: return null
        val transClsName = transObj.javaClass.name
        if (transClsName != CLASS_LAUNCHER_APP_TRANSITION && transClsName != CLASS_LAUNCHER_APP_TRANSITION_2) {
            return null
        }

        // Check transit type on base Transition (`a` = 1 WIN_TOF_ICON, 2 WIN_TOF_CENTER)
        val transitVal = runCatching {
            val f = findFieldInHierarchy(transObj.javaClass, "a")
            if (f != null && f.type == Int::class.javaPrimitiveType) f.getInt(transObj) else 1
        }.getOrDefault(1)
        if (transitVal != TRANSIT_WIN_TOF_ICON && transitVal != TRANSIT_WIN_TOF_CENTER) return null

        val cObj = runCatching { w5WindowInfoField?.get(w5) }.getOrNull() ?: return null
        val cCls = cObj.javaClass
        val isOpen = runCatching { findTypedField(cCls, "c", Boolean::class.javaPrimitiveType!!)?.getBoolean(cObj) }
            .getOrNull() ?: return null
        if (isOpen && !applyOnOpen) return null
        if (!isOpen && !applyOnClose) return null

        val startRect = runCatching { findTypedField(cCls, "d", RectF::class.java)?.get(cObj) as? RectF }
            .getOrNull()?.takeIf { !it.isEmpty } ?: return null
        val targetRect = runCatching { findTypedField(cCls, "e", RectF::class.java)?.get(cObj) as? RectF }
            .getOrNull()?.takeIf { !it.isEmpty } ?: return null
        val startRadius = runCatching { findTypedField(cCls, "j", Float::class.javaPrimitiveType!!)?.getFloat(cObj) }
            .getOrNull() ?: 60f
        val targetRadius = runCatching { findTypedField(cCls, "k", Float::class.javaPrimitiveType!!)?.getFloat(cObj) }
            .getOrNull() ?: 60f

        val onEnd = runCatching { findTypedField(cCls, "B", Runnable::class.java)?.get(cObj) as? Runnable }.getOrNull()
        val onFirstFrame = runCatching { findTypedField(cCls, "C", Runnable::class.java)?.get(cObj) as? Runnable }.getOrNull()
        val showIcon = runCatching { findTypedField(cCls, "x", Boolean::class.javaPrimitiveType!!)?.getBoolean(cObj) }
            .getOrNull() ?: true

        val dm = Resources.getSystem().displayMetrics
        val screenW = runCatching {
            val f = findFieldInHierarchy(transObj.javaClass, "j")
            if (f != null && f.type == Int::class.javaPrimitiveType) f.getInt(transObj) else 0
        }.getOrDefault(0).takeIf { it > 0 } ?: dm.widthPixels.coerceAtLeast(1080)
        val screenH = runCatching {
            val f = findFieldInHierarchy(transObj.javaClass, "k")
            if (f != null && f.type == Int::class.javaPrimitiveType) f.getInt(transObj) else 0
        }.getOrDefault(0).takeIf { it > 0 } ?: dm.heightPixels.coerceAtLeast(1920)

        val targetsRaw = runCatching { findFieldByName(cCls, "a")?.get(cObj) as? Array<*> }.getOrNull()
        val primaryTarget = runCatching { findFieldByName(cCls, "M")?.get(cObj) }.getOrNull()
        val extracted = if (targetsRaw != null) {
            extractLeashTargets(targetsRaw, primaryTarget, isOpen, screenW, screenH)
        } else {
            ExtractedTargets(extractFakeAppLeash(cObj, cCls, screenW, screenH), emptyList())
        }
        val leashes = extracted.appLeashes
        val homeLeashes = extracted.homeLeashes
        if (leashes.isEmpty()) return null

        val iconBitmap = if (showIcon) extractIconBitmap(w5) else null
        val hVar = runCatching { w5IconWindowInfoField?.get(w5) }.getOrNull()
        val launcherSc = resolveLauncherSurfaceControl(w5)

        // Extract gesture release velocity (px/s) from apptransition.c.f767r[18..19] on Close
        val springParams = runCatching { findFieldByName(cCls, "r")?.get(cObj) as? FloatArray }.getOrNull()
        val initVx = if (!isOpen && springParams != null && springParams.size > 19) {
            springParams[18].takeIf { it.isFinite() }?.coerceIn(-1800f, 1800f) ?: 0f
        } else {
            0f
        }
        val initVy = if (!isOpen && springParams != null && springParams.size > 19) {
            springParams[19].takeIf { it.isFinite() }?.coerceIn(-1800f, 1800f) ?: 0f
        } else {
            0f
        }

        // Flush any held icon overlay from a previous close before starting a new transition
        flushPendingReleaseOverlays()

        val handle = handleSeq.getAndIncrement()
        val iconRect = RectF(if (isOpen) startRect else targetRect)
        val pinchTop = when (genieStyle) {
            HookPreferences.GENIE_STYLE_TOP -> true
            HookPreferences.GENIE_STYLE_BOTTOM -> false
            else -> iconRect.centerY() < screenH * 0.5f
        }

        // Map stiffness (200..700, default 420) to critically-damped duration:
        // Open ~240–380ms (default 320ms), Close ~270–430ms (default 360ms).
        val speedScale = (420f / stiffness.toFloat()).coerceIn(0.75f, 1.55f)
        val durationMs = ((if (isOpen) 320f else 360f) * speedScale).toLong().coerceIn(220L, 620L)
        // Map intensityPct (0..150, default 100) to horizontal pinch factor (0..0.44) so the
        // projective Jacobian `(1 - pinch)^2` preserves visible rounded corners on ALL 4 vertices.
        val maxPinch = (0.34f * (intensityPct / 100f)).coerceIn(0f, 0.44f)
        val stretchFactor = (0.24f * (stretchPct / 100f)).coerceIn(0f, 0.36f)
        val throwScale = (throwHeightPct / 100f).coerceIn(0f, 2.0f)
        val radiusScale = (cornerRadiusPct / 100f).coerceIn(0f, 2.0f)

        val iconOverlay = if (iconBitmap != null && !iconBitmap.isRecycled) {
            createIconOverlaySurface(iconBitmap, leashes.first().sc, launcherSc, screenW.toFloat(), screenH.toFloat())
        } else {
            null
        }

        val session = GenieSession(
            handle = handle,
            isOpen = isOpen,
            startRect = RectF(startRect),
            targetRect = RectF(targetRect),
            iconRect = iconRect,
            startRadius = startRadius,
            targetRadius = targetRadius,
            initVx = initVx,
            initVy = initVy,
            screenW = screenW.toFloat(),
            screenH = screenH.toFloat(),
            pinchTop = pinchTop,
            maxPinch = maxPinch,
            stretchFactor = stretchFactor,
            throwScale = throwScale,
            radiusScale = radiusScale,
            durationMs = durationMs,
            leashes = leashes.toMutableList(),
            homeLeashes = homeLeashes.toMutableList(),
            launcherSc = launcherSc,
            iconOverlay = iconOverlay,
            hVar = hVar,
            onFirstFrame = onFirstFrame,
            onEnd = onEnd,
            startTimeMs = -1L,
        )

        for (stale in activeSessions.values.toList()) {
            finishSession(stale, restoreFinalState = true, immediateCleanup = true)
        }
        flushPendingReleaseOverlays()
        activeSessions[handle] = session

        // Notify Launcher state machine identically to stock SFAnimStrategy.l(w5)
        runCatching { w5SetHandleMethod?.invoke(w5, handle) }
        runCatching {
            if (hVar != null) {
                hSetFloatingMethod?.invoke(hVar, true, handle)
                // Hide stock static floating icon view (OS 6) / IconWindow (OS 5) so only our warped icon draws
                if (iconOverlay != null) {
                    hHideMethod?.invoke(hVar)
                    val iconWin = hGetIconWindowMethod?.invoke(hVar)
                    if (iconWin != null) iconWindowHideMethod?.invoke(iconWin)
                }
            }
        }
        runCatching { w5NotifyStartMethod?.invoke(w5) }

        if (loggedSessionCount < 4) {
            loggedSessionCount++
            module.log(
                Log.INFO,
                TAG,
                "Started 120fps Perspective Genie (handle=$handle, isOpen=$isOpen, pinchTop=$pinchTop, " +
                    "maxPinch=$maxPinch, dur=${durationMs}ms, apps=${leashes.size}, home=${homeLeashes.size}, " +
                    "icon=${iconOverlay != null}, parented=${iconOverlay?.parentedToLauncher == true}, " +
                    "v=(${initVx.toInt()},${initVy.toInt()}))",
            )
        }

        // Apply Frame 0 (rawT=0, exact startRect, zero pinch) synchronously right now so Swipe-Up release
        // has ZERO 1-frame jump or crop snap while waiting for the next VSync.
        applySessionFrame(session, -1L)
        mainHandler.post { scheduleNextChoreographerFrame() }
        return handle
    }

    private fun extractLeashTargets(
        targetsRaw: Array<*>,
        primaryTarget: Any?,
        isOpen: Boolean,
        screenW: Int,
        screenH: Int,
    ): ExtractedTargets {
        val appLeashes = ArrayList<LeashInfo>(targetsRaw.size)
        val homeLeashes = ArrayList<LeashInfo>(2)
        val expectedAppMode = if (isOpen) MODE_OPENING else MODE_CLOSING

        for (target in targetsRaw) {
            if (target == null) continue
            val info = extractSingleTarget(target, screenW, screenH) ?: continue
            val tCls = target.javaClass
            val activityType = runCatching {
                findFieldInHierarchy(tCls, "activityType")?.getInt(target) ?: ACTIVITY_TYPE_STANDARD
            }.getOrDefault(ACTIVITY_TYPE_STANDARD)
            val mode = runCatching {
                findFieldInHierarchy(tCls, "mode")?.getInt(target) ?: expectedAppMode
            }.getOrDefault(expectedAppMode)
            val launcherTarget = isLauncherTarget(target)

            // `x2.c` rewrites some ActivityType.HOME targets to STANDARD before the launcher calls
            // the remote transition bridge. Relying on activityType alone therefore classified the
            // home leash as an app leash on some swipes and our projective transform shrank the
            // launcher itself. Identify home by component/task info as well.
            if (activityType == ACTIVITY_TYPE_HOME || activityType == ACTIVITY_TYPE_RECENTS || launcherTarget) {
                homeLeashes.add(info)
            } else if (mode == expectedAppMode) {
                appLeashes.add(info)
            }
        }

        if (appLeashes.isEmpty() && primaryTarget != null) {
            extractSingleTarget(primaryTarget, screenW, screenH)?.let { appLeashes.add(it) }
        }
        return ExtractedTargets(appLeashes, homeLeashes)
    }

    private fun isLauncherTarget(target: Any): Boolean {
        val tCls = target.javaClass
        val componentStr = runCatching {
            (findFieldInHierarchy(tCls, "compentName")?.get(target) as? String)
                ?: (findFieldInHierarchy(tCls, "componentName")?.get(target) as? String)
        }.getOrNull()
        if (componentStr != null && componentStr.startsWith(LAUNCHER_PACKAGE_PREFIX)) return true

        fun taskInfoBelongsToLauncher(taskInfo: Any?): Boolean {
            if (taskInfo == null) return false
            val tiCls = taskInfo.javaClass
            for (name in arrayOf("baseActivity", "topActivity", "realActivity")) {
                val comp = runCatching { findFieldInHierarchy(tiCls, name)?.get(taskInfo) }.getOrNull() ?: continue
                val pkg = runCatching {
                    comp.javaClass.getMethod("getPackageName").invoke(comp) as? String
                }.getOrNull()
                if (pkg == LAUNCHER_PACKAGE) return true
            }
            return false
        }

        val directTaskInfo = runCatching { findFieldInHierarchy(tCls, "taskInfo")?.get(target) }.getOrNull()
        if (taskInfoBelongsToLauncher(directTaskInfo)) return true
        val appObj = runCatching { findFieldInHierarchy(tCls, "app")?.get(target) }.getOrNull()
        if (appObj != null) {
            val appTaskInfo = runCatching {
                findFieldInHierarchy(appObj.javaClass, "taskInfo")?.get(appObj)
            }.getOrNull()
            if (taskInfoBelongsToLauncher(appTaskInfo)) return true
        }
        return false
    }

    private fun extractSingleTarget(target: Any, screenW: Int, screenH: Int): LeashInfo? {
        val tCls = target.javaClass
        val leashCompat = runCatching { findFieldInHierarchy(tCls, "leash")?.get(target) }.getOrNull()
        val sc = runCatching {
            when (leashCompat) {
                is SurfaceControl -> leashCompat
                null -> null
                else -> {
                    val m = leashCompat.javaClass.methods.firstOrNull {
                        it.name == "getSurfaceControl" && it.parameterCount == 0
                    }
                    m?.invoke(leashCompat) as? SurfaceControl
                }
            }
        }.getOrNull() ?: return null
        if (!sc.isValid) return null

        val bounds = runCatching {
            val direct = findFieldInHierarchy(tCls, "screenSpaceBounds")?.get(target) as? Rect
                ?: findFieldInHierarchy(tCls, "sourceContainerBounds")?.get(target) as? Rect
            if (direct != null && !direct.isEmpty) {
                Rect(direct)
            } else {
                val appTarget = findFieldInHierarchy(tCls, "app")?.get(target)
                val b = appTarget?.javaClass?.let { ac ->
                    findFieldInHierarchy(ac, "screenSpaceBounds")?.get(appTarget) as? Rect
                }
                if (b != null && !b.isEmpty) Rect(b) else null
            }
        }.getOrNull() ?: Rect(0, 0, screenW, screenH)
        return LeashInfo(sc, bounds)
    }

    private fun extractFakeAppLeash(cObj: Any, cCls: Class<*>, screenW: Int, screenH: Int): List<LeashInfo> {
        val fakeApp = runCatching { findFieldByName(cCls, "b")?.get(cObj) }.getOrNull() ?: return emptyList()
        val sc = runCatching {
            fakeApp.javaClass.declaredFields
                .firstOrNull { it.type == SurfaceControl::class.java }
                ?.apply { isAccessible = true }
                ?.get(fakeApp) as? SurfaceControl
        }.getOrNull() ?: return emptyList()
        if (!sc.isValid) return emptyList()
        val bounds = runCatching {
            fakeApp.javaClass.declaredFields
                .firstOrNull { it.type == Rect::class.java }
                ?.apply { isAccessible = true }
                ?.get(fakeApp) as? Rect
        }.getOrNull()?.takeIf { !it.isEmpty } ?: Rect(0, 0, screenW, screenH)
        return listOf(LeashInfo(sc, Rect(bounds)))
    }

    private fun extractIconBitmap(w5: Any): Bitmap? {
        val helper = runCatching { w5IconHelperField?.get(w5) }.getOrNull() ?: return null
        val primary = runCatching {
            val m = helper.javaClass.methods.firstOrNull { it.name == "j" && it.parameterCount == 0 }
            val iconInfo = m?.invoke(helper) ?: return@runCatching null
            val bmpField = iconInfo.javaClass.declaredFields.firstOrNull { it.type == Bitmap::class.java }
            (bmpField?.apply { isAccessible = true }?.get(iconInfo) as? Bitmap)?.takeIf { !it.isRecycled }
        }.getOrNull()
        if (primary != null) return primary

        // Fallback: render the Launcher icon View's top compound drawable (BubbleTextView) if h.k bitmap is absent
        return runCatching {
            val viewMethod = helper.javaClass.methods.firstOrNull { it.name == "l" && it.parameterCount == 0 }
            val view = viewMethod?.invoke(helper) as? View ?: return@runCatching null
            val drawable = (view as? TextView)?.compoundDrawablesRelative?.getOrNull(1)
                ?: (view as? TextView)?.compoundDrawables?.getOrNull(1)
                ?: return@runCatching null
            val dw = drawable.bounds.width().takeIf { it > 0 } ?: drawable.intrinsicWidth.takeIf { it > 0 } ?: 160
            val dh = drawable.bounds.height().takeIf { it > 0 } ?: drawable.intrinsicHeight.takeIf { it > 0 } ?: 160
            val size = max(dw, dh).coerceIn(64, 320)
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val oldBounds = Rect(drawable.bounds)
            try {
                drawable.setBounds(0, 0, size, size)
                drawable.draw(canvas)
            } finally {
                drawable.bounds = oldBounds
            }
            bmp
        }.getOrNull()
    }

    private fun resolveLauncherSurfaceControl(w5: Any): SurfaceControl? {
        val view = runCatching {
            val helper = w5IconHelperField?.get(w5) ?: return@runCatching null
            val m = helper.javaClass.methods.firstOrNull { it.name == "l" && it.parameterCount == 0 }
            m?.invoke(helper) as? View
        }.getOrNull()
        return runCatching { wtGetLauncherScMethod?.invoke(null, view) as? SurfaceControl }
            .getOrNull()?.takeIf { it.isValid }
    }

    private fun createIconOverlaySurface(
        bmp: Bitmap,
        appLeash: SurfaceControl,
        launcherSc: SurfaceControl?,
        screenW: Float,
        screenH: Float,
    ): IconOverlay? = runCatching {
        val iconW = bmp.width.coerceAtLeast(1)
        val iconH = bmp.height.coerceAtLeast(1)
        // Build a portrait-aspect TRANSPARENT buffer with the 1:1 icon centered vertically, with extra
        // vertical headroom so strong trapezoid pinching keeps a strict 1:1 icon logo and NEVER paints
        // a dark/black backdrop ring into the icon bitmap's transparent adaptive-icon margin.
        val screenAspect = (screenH / max(1f, screenW)).coerceIn(1.2f, 2.6f)
        val bufW = iconW
        val bufH = (iconW * screenAspect * 1.45f).toInt().coerceAtLeast(iconH)

        val attachToLauncher = launcherSc != null && launcherSc.isValid
        val builder = SurfaceControl.Builder()
            .setName("OriginHooks_GenieIcon")
            .setBufferSize(bufW, bufH)
            .setFormat(PixelFormat.RGBA_8888)
            .setOpaque(false)
        // Parent to launcherSc (matching BBKLauncher2's native IconWindow in d.t0.w) so the overlay stays
        // guaranteed visible across Swipe-Up Recents leashes AND survives appLeash teardown on landing.
        if (attachToLauncher) {
            builder.setParent(launcherSc)
        }
        val sc = builder.build()
        val surface = Surface(sc)
        try {
            val canvas = runCatching { surface.lockHardwareCanvas() }.getOrNull() ?: surface.lockCanvas(null)
            canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            val topOffset = ((bufH - iconH) * 0.5f)
            canvas.drawBitmap(bmp, 0f, topOffset, null)
            surface.unlockCanvasAndPost(canvas)
        } finally {
            surface.release()
        }
        SurfaceControl.Transaction().use { tx ->
            if (appLeash.isValid && invokeSetRelativeLayer(tx, sc, appLeash, 1)) {
                // Layered directly above the app leash during the flight
            } else if (launcherSc != null && launcherSc.isValid) {
                invokeSetRelativeLayer(tx, sc, launcherSc, 1)
            } else {
                tx.setLayer(sc, 1000)
            }
            tx.setAlpha(sc, 0f)
            tx.setVisibility(sc, true)
            tx.apply()
        }
        IconOverlay(sc, bufW.toFloat(), bufH.toFloat(), iconH.toFloat(), attachToLauncher)
    }.getOrNull()

    private fun scheduleNextChoreographerFrame() {
        if (frameScheduled || activeSessions.isEmpty()) return
        frameScheduled = true
        Choreographer.getInstance().postFrameCallback(choreographerCallback)
    }

    private fun stepAllSessions(frameTimeNanos: Long) {
        if (activeSessions.isEmpty()) return
        val nowMs = frameTimeNanos / 1_000_000L
        val snapshot = activeSessions.values.toList()
        for (session in snapshot) {
            if (!session.finished) {
                applySessionFrame(session, nowMs)
            }
        }
        if (activeSessions.isNotEmpty()) {
            scheduleNextChoreographerFrame()
        }
    }

    private fun applySessionFrame(session: GenieSession, nowMs: Long) {
        if (session.finished) return

        val rawT = if (nowMs < 0L) {
            // Synchronous Frame 0 on start: exact startRect, zero pinch, zero jump
            0f
        } else {
            if (session.startTimeMs < 0L) {
                session.startTimeMs = nowMs
            }
            val elapsed = (nowMs - session.startTimeMs).coerceAtLeast(0L)
            (elapsed.toFloat() / session.durationMs.toFloat()).coerceIn(0f, 1f)
        }
        session.progress = rawT

        // Smooth critically-damped ease: gentle start from swipe-up gesture, crisp finish on landing.
        val u = criticallyDampedEaseOut(rawT, if (session.isOpen) 4.8f else 4.4f)
        val uW = u
        // On Close, converge height faster than width (matching stock OriginOS) so the card collapses
        // into a clean 1:1 squircle BEFORE arriving at the icon instead of dangling 3x taller over neighboring rows.
        val uH = if (session.isOpen) {
            u
        } else {
            1f - (1f - u).coerceIn(0f, 1f).pow(1.60f)
        }

        // Pure upward throw arc on Close (negative Y in Android screen coords) finishing cleanly by rawT = 0.62
        // so the icon never drops downward on Frame 1 or arrives offset at landing.
        val momDx: Float
        val momDy: Float
        if (!session.isOpen && session.throwScale > 0.01f && rawT > 0f && rawT < 0.65f) {
            val arcPhase = smoothstep(0.0f, 0.22f, rawT) * (1f - smoothstep(0.28f, 0.62f, rawT))
            val speedBoost = (abs(session.initVy) / 1400f).coerceIn(0.45f, 1.35f)
            val liftPx = 58f * session.throwScale * speedBoost
            momDy = (-liftPx * arcPhase).coerceIn(-160f, 0f)
            val vxPx = (session.initVx * 0.045f * session.throwScale).coerceIn(-90f, 90f)
            momDx = vxPx * arcPhase
        } else {
            momDx = 0f
            momDy = 0f
        }

        // Smooth bell envelope (0 at t=0 and cleanly 0 well before t=1) so entry has zero Frame-1 snap
        // and final landing settles smoothly onto exact targetRect with zero pinch/stretch distortion.
        val bellEnv = if (rawT <= 0f || rawT >= 1f) {
            0f
        } else if (session.isOpen) {
            smoothstep(0.04f, 0.22f, rawT) * (1f - smoothstep(0.44f, 0.78f, rawT))
        } else {
            smoothstep(0.08f, 0.34f, rawT) * (1f - smoothstep(0.52f, 0.76f, rawT))
        }
        val pinch = session.maxPinch * bellEnv
        val stretchMult = 1f + session.stretchFactor * (if (session.isOpen) 0.75f else 0.50f) * bellEnv

        val curCx = lerp(session.startRect.centerX(), session.targetRect.centerX(), u) + session.offsetX + momDx
        val curCy = lerp(session.startRect.centerY(), session.targetRect.centerY(), u) + session.offsetY + momDy
        val curW = lerp(session.startRect.width(), session.targetRect.width(), uW).coerceAtLeast(2f)
        val curH = (lerp(session.startRect.height(), session.targetRect.height(), uH) * stretchMult)
            .coerceIn(2f, session.screenH)
        var curL = curCx - curW * 0.5f
        var curT = curCy - curH * 0.5f
        var curR = curCx + curW * 0.5f
        var curB = curCy + curH * 0.5f

        if (session.isOpen) {
            // Keep Open bounds inside screen vertically so bottom rounded corners are never pushed off-screen
            if (curB > session.screenH) {
                val shift = curB - session.screenH
                curB = session.screenH
                curT = (curT - shift).coerceAtLeast(0f)
            }
            if (curT < 0f) {
                val shift = -curT
                curT = 0f
                curB = (curB + shift).coerceAtMost(session.screenH)
            }
        } else {
            // Prevent the closing funnel from overshooting past the target icon into neighboring rows
            val anchorWeight = smoothstep(0.25f, 0.75f, rawT)
            if (!session.pinchTop) {
                val maxAllowedB = lerp(max(session.startRect.bottom, session.targetRect.bottom), session.targetRect.bottom, anchorWeight)
                if (curB > maxAllowedB) {
                    val delta = curB - maxAllowedB
                    curB -= delta
                    curT -= delta
                }
            } else {
                val minAllowedT = lerp(min(session.startRect.top, session.targetRect.top), session.targetRect.top, anchorWeight)
                if (curT < minAllowedT) {
                    val delta = minAllowedT - curT
                    curT += delta
                    curB += delta
                }
            }
        }
        session.curRect.set(curL, curT, curR, curB)

        // Blend user radiusScale toward 1.0 near endpoints so Open/Close land cleanly on display/icon corner radii
        val midRadiusScale = lerp(1f, session.radiusScale, smoothstep(0.0f, 0.15f, rawT) * (1f - smoothstep(0.75f, 0.96f, rawT)))
        val effectiveRadiusScale = if (session.radiusScale <= 0.01f) 0f else midRadiusScale
        val rawRadius = lerp(session.startRadius, session.targetRadius, u).coerceAtLeast(0f) * effectiveRadiusScale
        val maxRadiusRatio = (0.24f * effectiveRadiusScale).coerceIn(0f, 0.44f)
        val curRadius = min(rawRadius, min(curW, curH) * maxRadiusRatio)
        session.curRadius = curRadius

        // Compute the 4 trapezoid destination corners anchored on the icon's X position
        val anchorX = (session.iconRect.centerX() + session.offsetX).coerceIn(curL, curR)
        val pinchedL = curL + (anchorX - curL) * pinch
        val pinchedR = curR - (curR - anchorX) * pinch

        val dst = session.tmpDst
        if (session.pinchTop) {
            // Upper-half icon -> pinch TOP edge (/   \)
            dst[0] = pinchedL; dst[1] = curT
            dst[2] = pinchedR; dst[3] = curT
            dst[4] = curR; dst[5] = curB
            dst[6] = curL; dst[7] = curB
        } else {
            // Lower-half icon -> pinch BOTTOM edge (\   /)
            dst[0] = curL; dst[1] = curT
            dst[2] = curR; dst[3] = curT
            dst[4] = pinchedR; dst[5] = curB
            dst[6] = pinchedL; dst[7] = curB
        }

        // Crossfade between live app UI and warped icon surface (finishes cleanly as bellEnv hits 0)
        val hasIcon = session.iconOverlay != null
        val appAlpha: Float
        val iconAlpha: Float
        if (hasIcon) {
            if (session.isOpen) {
                appAlpha = smoothstep(0.02f, 0.26f, rawT)
                iconAlpha = 1f - smoothstep(0.08f, 0.30f, rawT)
            } else {
                appAlpha = 1f - smoothstep(0.38f, 0.76f, rawT)
                iconAlpha = smoothstep(0.32f, 0.68f, rawT)
            }
        } else {
            appAlpha = if (session.isOpen) {
                smoothstep(0.0f, 0.14f, rawT)
            } else {
                1f - smoothstep(0.75f, 1.0f, rawT)
            }
            iconAlpha = 0f
        }
        session.curAlpha = appAlpha

        // Keep home leash at 1.0x full-screen so Vivo's blurred home scrim never pulls inward
        // away from the 4 screen edges and exposes a sharp unblurred wallpaper seam.
        val hasHomeLeash = session.homeLeashes.any { it.sc.isValid }
        val homeScale = 1f
        val homeTx = 0f
        val homeTy = 0f

        SurfaceControl.Transaction().use { tx ->
            for (home in session.homeLeashes) {
                if (!home.sc.isValid) continue
                invokeSetPerspective(tx, home.sc, 0f, 0f)
                invokeSetMatrix(tx, home.sc, 1f, 0f, 0f, 1f)
                tx.setPosition(home.sc, 0f, 0f)
                tx.setAlpha(home.sc, 1f)
                if (!session.isOpen) {
                    tx.setVisibility(home.sc, true)
                }
            }

            // On Close, keep the full uncropped app intact during early flight (0..25%), then gently
            // center-crop vertically as it shrinks into the icon so splash logos are NEVER sliced in half!
            val cropWeight = if (session.isOpen) {
                1f - smoothstep(0.05f, 0.48f, rawT)
            } else {
                smoothstep(0.25f, 0.85f, rawT)
            }

            for (info in session.leashes) {
                if (!info.sc.isValid) continue
                val appW = info.bounds.width().coerceAtLeast(1).toFloat()
                val appH = info.bounds.height().coerceAtLeast(1).toFloat()
                val aspectH = (appW * (curH / curW)).coerceIn(appW * 0.85f, appH)
                val cropH = lerp(appH, aspectH, cropWeight).toInt().coerceIn(1, info.bounds.height().coerceAtLeast(1))
                val cropTop = ((info.bounds.height() - cropH) * 0.5f).toInt().coerceAtLeast(0)
                val cropBottom = (cropTop + cropH).coerceAtMost(info.bounds.height().coerceAtLeast(1))
                session.tmpCrop.set(0, cropTop, info.bounds.width().coerceAtLeast(1), cropBottom)

                val src = session.tmpSrc
                src[0] = 0f; src[1] = cropTop.toFloat()
                src[2] = appW; src[3] = cropTop.toFloat()
                src[4] = appW; src[5] = cropBottom.toFloat()
                src[6] = 0f; src[7] = cropBottom.toFloat()

                applyProjectiveTransform(tx, info.sc, session.tmpMatrix, session.tmpValues, src, dst)
                tx.setCrop(info.sc, session.tmpCrop)
                val scaleX = (curW / appW).coerceAtLeast(0.05f)
                setCornerRadiusCompat(tx, info.sc, (curRadius / scaleX).coerceAtLeast(0f))
                tx.setAlpha(info.sc, appAlpha)
                tx.setVisibility(info.sc, true)
            }

            session.iconOverlay?.let { icon ->
                if (icon.sc.isValid) {
                    if (iconAlpha > 0.005f) {
                        // Compensate for the trapezoid's mid-height horizontal width `(1 - 0.5 * pinch) * curW`
                        // so circular/square app icons stay strictly 1:1 instead of stretching into vertical ovals.
                        val effectiveW = (curW * (1f - 0.5f * pinch)).coerceAtLeast(2f)
                        val desiredSrcH = (icon.width * (curH / effectiveW)).coerceIn(icon.iconHeight, icon.height)
                        val cropTop = ((icon.height - desiredSrcH) * 0.5f).coerceAtLeast(0f)
                        val cropBottom = (cropTop + desiredSrcH).coerceAtMost(icon.height)
                        session.tmpCrop.set(
                            0,
                            cropTop.toInt(),
                            icon.width.toInt().coerceAtLeast(1),
                            cropBottom.toInt().coerceAtLeast(cropTop.toInt() + 1),
                        )

                        val src = session.tmpSrc
                        src[0] = 0f; src[1] = cropTop
                        src[2] = icon.width; src[3] = cropTop
                        src[4] = icon.width; src[5] = cropBottom
                        src[6] = 0f; src[7] = cropBottom

                        // Convert screen-space dst into launcherSc local coordinates if parented to launcherSc
                        val iconDst = if (icon.parentedToLauncher && hasHomeLeash && homeScale > 0.05f) {
                            val invS = 1f / homeScale
                            val ld = session.tmpIconDst
                            var i = 0
                            while (i < 8) {
                                ld[i] = (dst[i] - homeTx) * invS
                                ld[i + 1] = (dst[i + 1] - homeTy) * invS
                                i += 2
                            }
                            ld
                        } else {
                            dst
                        }

                        applyProjectiveTransform(tx, icon.sc, session.tmpMatrix, session.tmpValues, src, iconDst)
                        tx.setCrop(icon.sc, session.tmpCrop)
                        val iconScale = (curW / icon.width).coerceAtLeast(0.05f)
                        setCornerRadiusCompat(tx, icon.sc, (curRadius / iconScale).coerceAtLeast(0f))
                        tx.setAlpha(icon.sc, iconAlpha)
                        tx.setVisibility(icon.sc, true)
                    } else {
                        tx.setAlpha(icon.sc, 0f)
                        tx.setVisibility(icon.sc, false)
                    }
                }
            }
            tx.apply()
        }

        if (nowMs >= 0L && !session.firstFrameDispatched) {
            session.firstFrameDispatched = true
            runCatching { session.onFirstFrame?.run() }
            runCatching {
                val z2 = z2SingletonMethod?.invoke(null)
                if (z2 != null) z2FirstFrameNotifyMethod?.invoke(z2)
            }
        }

        if (rawT >= 1f) {
            finishSession(session, restoreFinalState = true)
        }
    }

    private fun applyProjectiveTransform(
        tx: SurfaceControl.Transaction,
        sc: SurfaceControl,
        matrix: Matrix,
        values: FloatArray,
        src: FloatArray,
        dst: FloatArray,
    ) {
        matrix.reset()
        val ok = matrix.setPolyToPoly(src, 0, dst, 0, 4)
        if (!ok) {
            val sx = ((dst[2] - dst[0]) / max(1f, src[2] - src[0])).coerceAtLeast(0.01f)
            val sy = ((dst[7] - dst[1]) / max(1f, src[7] - src[1])).coerceAtLeast(0.01f)
            invokeSetMatrix(tx, sc, sx, 0f, 0f, sy)
            tx.setPosition(sc, dst[0], dst[1])
            invokeSetPerspective(tx, sc, 0f, 0f)
            return
        }
        matrix.getValues(values)
        val w = values[8]
        val invW = if (abs(w) > 1e-6f) 1f / w else 1f
        val dsdx = values[0] * invW
        val dtdy = values[1] * invW
        val txPos = values[2] * invW
        val dtdx = values[3] * invW
        val dsdy = values[4] * invW
        val tyPos = values[5] * invW

        invokeSetMatrix(tx, sc, dsdx, dtdx, dtdy, dsdy)
        tx.setPosition(sc, txPos, tyPos)
        if (setPerspectiveMethod != null) {
            val perspx = values[6] * invW
            val perspy = values[7] * invW
            invokeSetPerspective(tx, sc, perspx, perspy)
        }
    }

    private fun invokeSetMatrix(
        tx: SurfaceControl.Transaction,
        sc: SurfaceControl,
        dsdx: Float,
        dtdx: Float,
        dtdy: Float,
        dsdy: Float,
    ) {
        runCatching { setMatrixMethod?.invoke(tx, sc, dsdx, dtdx, dtdy, dsdy) }
    }

    private fun invokeSetPerspective(tx: SurfaceControl.Transaction, sc: SurfaceControl, px: Float, py: Float) {
        val m = setPerspectiveMethod ?: return
        runCatching { m.invoke(tx, sc, px, py) }
    }

    private fun invokeSetRelativeLayer(
        tx: SurfaceControl.Transaction,
        sc: SurfaceControl,
        relativeTo: SurfaceControl,
        z: Int,
    ): Boolean = runCatching {
        val m = setRelativeLayerMethod ?: return@runCatching false
        m.invoke(tx, sc, relativeTo, z)
        true
    }.getOrDefault(false)

    private fun setCornerRadiusCompat(tx: SurfaceControl.Transaction, sc: SurfaceControl, radius: Float) {
        val g2 = setCornerRadiusG2Method
        if (g2 != null && runCatching { g2.invoke(tx, sc, radius, true) }.isSuccess) {
            return
        }
        val std = setCornerRadiusMethod
        if (std != null) {
            runCatching { std.invoke(tx, sc, radius) }
        }
    }

    private fun releaseIconOverlayNow(icon: IconOverlay) {
        pendingReleaseOverlays.remove(icon)
        runCatching {
            if (icon.sc.isValid) {
                SurfaceControl.Transaction().use { tx ->
                    invokeSetPerspective(tx, icon.sc, 0f, 0f)
                    tx.setVisibility(icon.sc, false)
                    tx.reparent(icon.sc, null)
                    tx.apply()
                }
            }
            icon.sc.release()
        }
    }

    private fun flushPendingReleaseOverlays() {
        val staleOverlays = synchronized(pendingReleaseOverlays) {
            ArrayList(pendingReleaseOverlays).also { pendingReleaseOverlays.clear() }
        }
        for (icon in staleOverlays) {
            releaseIconOverlayNow(icon)
        }
    }

    private fun finishSession(
        session: GenieSession,
        restoreFinalState: Boolean,
        immediateCleanup: Boolean = false,
    ) {
        if (session.finished) return
        session.finished = true
        activeSessions.remove(session.handle)

        val deferIconRemove = !immediateCleanup && !session.isOpen && restoreFinalState && session.iconOverlay != null
        SurfaceControl.Transaction().use { tx ->
            for (home in session.homeLeashes) {
                if (!home.sc.isValid) continue
                invokeSetPerspective(tx, home.sc, 0f, 0f)
                invokeSetMatrix(tx, home.sc, 1f, 0f, 0f, 1f)
                tx.setPosition(home.sc, 0f, 0f)
                tx.setAlpha(home.sc, 1f)
                if (!session.isOpen) {
                    tx.setVisibility(home.sc, true)
                }
            }
            for (info in session.leashes) {
                if (!info.sc.isValid) continue
                // Always restore every property touched by applySessionFrame, even on
                // interruption/cancel; otherwise a half-applied matrix/crop/alpha can stick to
                // the surface and leave the next frame shrunken or invisible.
                invokeSetPerspective(tx, info.sc, 0f, 0f)
                invokeSetMatrix(tx, info.sc, 1f, 0f, 0f, 1f)
                tx.setPosition(info.sc, 0f, 0f)
                tx.setCrop(info.sc, info.bounds)
                setCornerRadiusCompat(tx, info.sc, 0f)
                if (restoreFinalState && !session.isOpen) {
                    tx.setAlpha(info.sc, 0f)
                } else {
                    tx.setAlpha(info.sc, 1f)
                    tx.setVisibility(info.sc, true)
                }
            }
            if (deferIconRemove) {
                // Anchor the 1:1 icon overlay cleanly on targetRect above launcherSc while
                // finishRecentsAnimation Binder IPC (~100ms) restores the real home icon underneath.
                val icon = session.iconOverlay
                if (icon.sc.isValid) {
                    val tr = session.targetRect
                    val cropTop = ((icon.height - icon.iconHeight) * 0.5f).coerceAtLeast(0f)
                    val cropBottom = (cropTop + icon.iconHeight).coerceAtMost(icon.height)
                    session.tmpCrop.set(
                        0,
                        cropTop.toInt(),
                        icon.width.toInt().coerceAtLeast(1),
                        cropBottom.toInt().coerceAtLeast(cropTop.toInt() + 1),
                    )
                    val sx = (tr.width() / max(1f, icon.width)).coerceAtLeast(0.05f)
                    val sy = (tr.height() / max(1f, icon.iconHeight)).coerceAtLeast(0.05f)
                    invokeSetPerspective(tx, icon.sc, 0f, 0f)
                    invokeSetMatrix(tx, icon.sc, sx, 0f, 0f, sy)
                    tx.setPosition(icon.sc, tr.left, tr.top - cropTop * sy)
                    tx.setCrop(icon.sc, session.tmpCrop)
                    val landR = min(session.targetRadius, min(tr.width(), tr.height()) * 0.23f)
                    setCornerRadiusCompat(tx, icon.sc, (landR / sx).coerceAtLeast(0f))
                    val lsc = session.launcherSc
                    if (lsc != null && lsc.isValid) {
                        invokeSetRelativeLayer(tx, icon.sc, lsc, 1)
                    }
                    tx.setAlpha(icon.sc, 1f)
                    tx.setVisibility(icon.sc, true)
                }
            } else {
                session.iconOverlay?.let { icon ->
                    if (icon.sc.isValid) {
                        invokeSetPerspective(tx, icon.sc, 0f, 0f)
                        tx.setVisibility(icon.sc, false)
                        tx.reparent(icon.sc, null)
                    }
                    runCatching { icon.sc.release() }
                }
            }
            tx.apply()
        }

        // Notify Launcher completion cleanly
        runCatching {
            val vInst = vSingletonMethod?.invoke(null)
            if (vInst != null) vSetSfStateMethod?.invoke(vInst, 1)
        }
        runCatching {
            val h = session.hVar
            if (h != null) {
                hHideMethod?.invoke(h)
                hSetFloatingMethod?.invoke(h, false, session.handle)
            }
        }
        val onEnd = session.onEnd
        if (onEnd != null) {
            mainHandler.post { runCatching { onEnd.run() } }
        }

        if (deferIconRemove) {
            val icon = session.iconOverlay
            pendingReleaseOverlays.add(icon)
            mainHandler.postDelayed({ releaseIconOverlayNow(icon) }, CLOSE_ICON_HOLD_MS)
        }
    }

    private fun cancelSession(handle: Int, finishCleanly: Boolean) {
        val session = activeSessions[handle] ?: return
        mainHandler.post { finishSession(session, restoreFinalState = finishCleanly, immediateCleanup = true) }
    }

    private fun cancelAllSessions(finishCleanly: Boolean) {
        frameScheduled = false
        runCatching { Choreographer.getInstance().removeFrameCallback(choreographerCallback) }
        val snapshot = activeSessions.values.toList()
        for (session in snapshot) {
            finishSession(session, restoreFinalState = finishCleanly, immediateCleanup = true)
        }
        flushPendingReleaseOverlays()
    }

    private fun getSessionProgress(handle: Int): Float = activeSessions[handle]?.progress ?: 1f

    private fun interruptSessionForUpSlide(handle: Int): ArrayList<Float> {
        val session = activeSessions[handle]
        if (session == null) {
            return ArrayList()
        }
        val r = RectF(session.curRect)
        val radius = session.curRadius
        val alpha = session.curAlpha
        mainHandler.post { finishSession(session, restoreFinalState = false) }
        return arrayListOf(r.left, r.top, r.right, r.bottom, radius, alpha)
    }

    private fun reverseSession(handle: Int, newIsOpen: Boolean): Boolean {
        val session = activeSessions[handle] ?: return false
        mainHandler.post {
            if (session.finished) return@post
            session.isOpen = newIsOpen
            session.startRect.set(session.curRect)
            if (newIsOpen) {
                session.targetRect.set(0f, 0f, session.screenW, session.screenH)
            } else {
                session.targetRect.set(session.iconRect)
            }
            session.startRadius = session.curRadius
            session.startTimeMs = -1L
            scheduleNextChoreographerFrame()
        }
        return true
    }

    private fun updateSessionTargetRect(handle: Int, rect: RectF) {
        val session = activeSessions[handle] ?: return
        if (!session.isOpen && !rect.isEmpty) {
            session.targetRect.set(rect)
            session.iconRect.set(rect)
        }
    }

    private fun updateSessionOffset(handle: Int, ox: Float, oy: Float) {
        val session = activeSessions[handle] ?: return
        session.offsetX = ox
        session.offsetY = oy
    }

    private fun updateSessionLeashes(handle: Int, newLeashes: List<SurfaceControl>) {
        val session = activeSessions[handle] ?: return
        if (newLeashes.isEmpty()) return
        val copy = newLeashes.filter { it.isValid }
        if (copy.isEmpty()) return
        mainHandler.post {
            if (session.finished) return@post
            val dm = Resources.getSystem().displayMetrics
            val defaultBounds = Rect(0, 0, dm.widthPixels, dm.heightPixels)
            val homeScs = session.homeLeashes.map { it.sc }
            session.leashes.clear()
            for (sc in copy) {
                if (sc.isValid && homeScs.none { it == sc }) {
                    session.leashes.add(LeashInfo(sc, defaultBounds))
                }
            }
            val firstSc = session.leashes.firstOrNull()?.sc
            val icon = session.iconOverlay
            if (firstSc != null && firstSc.isValid && icon != null && icon.sc.isValid) {
                SurfaceControl.Transaction().use { tx ->
                    invokeSetRelativeLayer(tx, icon.sc, firstSc, 1)
                    tx.apply()
                }
            }
        }
    }

    // ---- Engine 2: OriginOS 6 Native SurfaceFlinger Curved Liquid Warp (WindowTransition.isSupportDeform) ----

    private fun hookWindowTransitionLiquidFallback(cl: ClassLoader) {
        val windowTransCls = runCatching { Class.forName(CLASS_WINDOW_TRANSITION, false, cl) }.getOrNull() ?: return
        if (!hookedClasses.add(windowTransCls)) return

        val writeToParcel = runCatching {
            windowTransCls.getDeclaredMethod("writeToParcel", Parcel::class.java, Int::class.javaPrimitiveType)
        }.getOrNull() ?: return

        runCatching {
            writeToParcel.isAccessible = true
            module.hook(writeToParcel)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val inst = activeInstance
                    val self = chain.thisObject
                    if (inst != null && self != null && inst.enabled &&
                        inst.genieStyle == HookPreferences.GENIE_STYLE_SF_LIQUID
                    ) {
                        inst.applySfLiquidDeform(self)
                    }
                    chain.proceed()
                }
            module.log(Log.INFO, TAG, "Hooked WindowTransition.writeToParcel for OriginOS 6 Liquid Warp mode")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Failed hooking WindowTransition.writeToParcel: ${err.message}")
        }
    }

    private fun applySfLiquidDeform(transition: Any) {
        if (transition.javaClass.name != CLASS_LAUNCHER_APP_TRANSITION) return
        if (!ensureWindowTransitionFieldsResolved(transition)) return

        val transit = runCatching { transitField?.getInt(transition) }.getOrNull() ?: return
        if (transit != TRANSIT_WIN_TOF_ICON && transit != TRANSIT_WIN_TOF_CENTER) return

        val isOpen = runCatching { isOpenAnimField?.getBoolean(transition) }.getOrNull() ?: return
        if (isOpen && !applyOnOpen) return
        if (!isOpen && !applyOnClose) return

        val ctor = springModelCtor ?: return
        val scale = intensityPct / 100f
        // Keep deform peak within SurfaceFlinger's calibrated [0.3, 1.0] range to prevent icon edge overhang
        val peak = (0.85f * scale).coerceIn(0.3f, 1.0f)
        val deformType = resolveSfLiquidDeformType(transition, isOpen)
        val throwIntensity = (220f * scale).coerceIn(60f, 520f)
        val springStiffness = if (isOpen) stiffness.toFloat() else (stiffness * 0.85f).coerceIn(180f, 650f)

        val deformSpring = runCatching {
            ctor.newInstance(
                "deform",
                if (isOpen) peak else 0f,
                if (isOpen) 0f else peak,
                0,
                1.0f,
                springStiffness,
                if (isOpen) 0.005f else 0.008f,
                0f,
            )
        }.getOrNull() ?: return

        runCatching {
            motionBlurField?.setBoolean(transition, false)
            var dyBlurOn = dyBlurEnabledField?.getBoolean(transition) == true
            if (!keepDynamicBlur && dyBlurOn) {
                dyBlurEnabledField?.setBoolean(transition, false)
                dyBlurOn = false
            }
            windowEffectStyleField?.setInt(transition, if (dyBlurOn) 3 else 1)
            winEffectFlagField?.setInt(transition, 1)
            deformEnabledField?.setBoolean(transition, true)
            deformTypeField?.setInt(transition, deformType)
            handSpeedField?.setFloat(transition, throwIntensity)
            deformSpringField?.set(transition, deformSpring)
        }
    }

    private fun resolveSfLiquidDeformType(transition: Any, isOpen: Boolean): Int {
        val displayW = runCatching { displayWidthField?.getInt(transition) ?: 0 }
            .getOrDefault(0).takeIf { it > 0 } ?: 1080
        val rectData = runCatching { rectAnimField?.get(transition) }.getOrNull()
        val iconRect = if (rectData != null) {
            runCatching { (if (isOpen) startRectField else targetRectField)?.get(rectData) as? RectF }.getOrNull()
        } else {
            null
        }
        if (iconRect == null || iconRect.isEmpty) return DEFORM_SYMMETRIC
        val halfW = displayW * 0.5f
        val dxRatio = (iconRect.centerX() - halfW) / halfW
        return when {
            abs(dxRatio) < 0.22f -> DEFORM_SYMMETRIC
            dxRatio > 0f -> DEFORM_RIGHT_CURVE
            else -> DEFORM_LEFT_CURVE
        }
    }

    @Synchronized
    private fun ensureWindowTransitionFieldsResolved(transition: Any): Boolean {
        if (wtFieldsResolved) {
            return deformEnabledField != null &&
                deformTypeField != null &&
                handSpeedField != null &&
                deformSpringField != null &&
                springModelCtor != null
        }
        wtFieldsResolved = true

        val launcherCls = transition.javaClass
        val windowCls = launcherCls.superclass ?: return false
        val baseCls = windowCls.superclass ?: return false

        transitField = findTypedField(baseCls, "a", Int::class.javaPrimitiveType!!)
        isOpenAnimField = findTypedField(baseCls, "d", Boolean::class.javaPrimitiveType!!)
            ?: baseCls.declaredFields.firstOrNull { it.type == Boolean::class.javaPrimitiveType }?.apply {
                isAccessible = true
            }
        displayWidthField = findTypedField(baseCls, "j", Int::class.javaPrimitiveType!!)
        displayHeightField = findTypedField(baseCls, "k", Int::class.javaPrimitiveType!!)

        val springFieldSample = windowCls.declaredFields.firstOrNull { f ->
            !f.type.isPrimitive && findSpringModelCtor(f.type) != null
        }
        val springCls = springFieldSample?.type
        springModelCtor = springCls?.let { findSpringModelCtor(it) }

        val rectDataF = findRectAnimField(windowCls)
        rectAnimField = rectDataF
        if (rectDataF != null) {
            val rectFields = rectDataF.type.declaredFields
                .filter { it.type == RectF::class.java }
                .onEach { it.isAccessible = true }
            startRectField = rectFields.firstOrNull { it.name == "a" } ?: rectFields.getOrNull(0)
            targetRectField = rectFields.firstOrNull { it.name == "b" } ?: rectFields.getOrNull(1)
        }

        motionBlurField = findTypedField(windowCls, "o", Boolean::class.javaPrimitiveType!!)
        windowEffectStyleField = findTypedField(windowCls, "t", Int::class.javaPrimitiveType!!)
        dyBlurEnabledField = findTypedField(windowCls, "u", Boolean::class.javaPrimitiveType!!)
        deformEnabledField = findTypedField(windowCls, "w", Boolean::class.javaPrimitiveType!!)
        deformTypeField = findTypedField(windowCls, "x", Int::class.javaPrimitiveType!!)
        handSpeedField = findTypedField(windowCls, "y", Float::class.javaPrimitiveType!!)
        if (springCls != null) {
            deformSpringField = findTypedField(windowCls, "z", springCls)
        }
        winEffectFlagField = findTypedField(launcherCls, "D", Int::class.javaPrimitiveType!!)
            ?: launcherCls.declaredFields.firstOrNull { it.type == Int::class.javaPrimitiveType }?.apply {
                isAccessible = true
            }

        return deformEnabledField != null &&
            deformTypeField != null &&
            handSpeedField != null &&
            deformSpringField != null &&
            springModelCtor != null
    }

    // ---- Math & Reflection Helpers ----

    private fun criticallyDampedEaseOut(t: Float, k: Float = 4.6f): Float {
        if (t <= 0f) return 0f
        if (t >= 1f) return 1f
        val raw = 1f - (1f + k * t) * exp((-k * t).toDouble()).toFloat()
        val end = 1f - (1f + k) * exp((-k).toDouble()).toFloat()
        return (raw / end).coerceIn(0f, 1f)
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        if (edge1 <= edge0) return if (x >= edge1) 1f else 0f
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun findFieldByName(cls: Class<*>, name: String): Field? =
        runCatching { cls.getDeclaredField(name).apply { isAccessible = true } }.getOrNull()

    private fun findFieldInHierarchy(cls: Class<*>, name: String): Field? {
        var cur: Class<*>? = cls
        while (cur != null && cur != Any::class.java) {
            val f = runCatching { cur.getDeclaredField(name).apply { isAccessible = true } }.getOrNull()
            if (f != null) return f
            cur = cur.superclass
        }
        return null
    }

    private fun findTypedField(cls: Class<*>, name: String, expectedType: Class<*>): Field? =
        runCatching {
            val f = cls.getDeclaredField(name)
            if (f.type == expectedType) {
                f.isAccessible = true
                f
            } else {
                null
            }
        }.getOrNull()

    private fun findRectAnimField(windowCls: Class<*>): Field? {
        val primary = runCatching { windowCls.getDeclaredField("q") }.getOrNull()
        if (primary != null && primary.type.declaredFields.count { it.type == RectF::class.java } >= 2) {
            primary.isAccessible = true
            return primary
        }
        return windowCls.declaredFields.firstOrNull { f ->
            !f.type.isPrimitive && f.type.declaredFields.count { it.type == RectF::class.java } >= 2
        }?.apply { isAccessible = true }
    }

    private fun findSpringModelCtor(cls: Class<*>): Constructor<*>? =
        runCatching {
            cls.getDeclaredConstructor(
                String::class.java,
                Float::class.javaPrimitiveType,
                Float::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Float::class.javaPrimitiveType,
                Float::class.javaPrimitiveType,
                Float::class.javaPrimitiveType,
                Float::class.javaPrimitiveType,
            ).apply { isAccessible = true }
        }.getOrNull()

    private data class Os5Fields(
        val openField: Field,
        val binderField: Field?,
        val targetsField: Field,
        val startRectField: Field,
        val targetRectField: Field,
        val startRadiusField: Field?,
        val targetRadiusField: Field?,
        val springParamsField: Field?,
        val showIconField: Field?,
        val iconControllerInstanceField: Field?,
    )

    private data class LeashInfo(
        val sc: SurfaceControl,
        val bounds: Rect,
    )

    private data class ExtractedTargets(
        val appLeashes: List<LeashInfo>,
        val homeLeashes: List<LeashInfo>,
    )

    private data class IconOverlay(
        val sc: SurfaceControl,
        val width: Float,
        val height: Float,
        val iconHeight: Float,
        val parentedToLauncher: Boolean,
    )

    private class GenieSession(
        val handle: Int,
        @Volatile var isOpen: Boolean,
        val startRect: RectF,
        val targetRect: RectF,
        val iconRect: RectF,
        @Volatile var startRadius: Float,
        val targetRadius: Float,
        val initVx: Float,
        val initVy: Float,
        val screenW: Float,
        val screenH: Float,
        val pinchTop: Boolean,
        val maxPinch: Float,
        val stretchFactor: Float,
        val throwScale: Float,
        val radiusScale: Float,
        val durationMs: Long,
        val leashes: MutableList<LeashInfo>,
        val homeLeashes: MutableList<LeashInfo>,
        val launcherSc: SurfaceControl?,
        val iconOverlay: IconOverlay?,
        val hVar: Any?,
        val onFirstFrame: Runnable?,
        val onEnd: Runnable?,
        @Volatile var startTimeMs: Long,
    ) {
        val curRect = RectF(startRect)
        @Volatile var curRadius: Float = startRadius
        @Volatile var curAlpha: Float = 1f
        @Volatile var progress: Float = 0f
        @Volatile var offsetX: Float = 0f
        @Volatile var offsetY: Float = 0f
        @Volatile var firstFrameDispatched: Boolean = false
        @Volatile var finished: Boolean = false

        val tmpMatrix = Matrix()
        val tmpValues = FloatArray(9)
        val tmpSrc = FloatArray(8)
        val tmpDst = FloatArray(8)
        val tmpIconDst = FloatArray(8)
        val tmpCrop = Rect()
    }

    companion object {
        private const val TAG = "OriginHooks/LauncherGenie"
        private const val CLASS_WINDOW_TRANSITION = "apptransition.sfanim.WindowTransition"
        private const val CLASS_LAUNCHER_APP_TRANSITION = "apptransition.sfanim.LauncherAppTransition"
        private const val CLASS_LAUNCHER_APP_TRANSITION_2 = "apptransition.sfanim.LauncherAppTransition2"
        private const val CLASS_SF_STRATEGY = "d.t0"
        private const val CLASS_ANIM_SERVER = "p.n"
        private const val CLASS_WINDOW_ANIM_HELPER = "apptransition.w5"
        private const val CLASS_ICON_WINDOW_INFO = "p.h"
        private const val CLASS_ICON_WINDOW = "p.g"
        private const val CLASS_ICON_WINDOW_MGR = "p.v"
        private const val CLASS_LAUNCHER_TRANSITION_MGR = "apptransition.z2"
        private const val OS5_REMOTE_PKG = "com.bbk.launcher2.quickstepAppTransition.remote"
        private const val CLASS_OS5_TRANSITION = "$OS5_REMOTE_PKG.Transition"
        private const val CLASS_OS5_LAUNCHER_APP_TRANSITION = "$OS5_REMOTE_PKG.LauncherAppTransition"
        private const val CLASS_OS5_ICON_CONTROLLER = "com.android.quickstep.transition.iconcontroller.IconController"
        private const val LAUNCHER_PACKAGE = "com.bbk.launcher2"
        private const val LAUNCHER_PACKAGE_PREFIX = "com.bbk.launcher2/"

        private const val SYNTHETIC_HANDLE_BASE = 900_000
        private const val CLOSE_ICON_HOLD_MS = 100L
        private const val TRANSIT_WIN_TOF_ICON = 1
        private const val TRANSIT_WIN_TOF_CENTER = 2
        private const val MODE_OPENING = 0
        private const val MODE_CLOSING = 1
        private const val ACTIVITY_TYPE_STANDARD = 1
        private const val ACTIVITY_TYPE_HOME = 2
        private const val ACTIVITY_TYPE_RECENTS = 3

        private const val DEFORM_SYMMETRIC = 2
        private const val DEFORM_RIGHT_CURVE = 4
        private const val DEFORM_LEFT_CURVE = 5

        @Volatile private var activeInstance: LauncherGenieAnimHook? = null
        private val hookedClasses: MutableSet<Class<*>> =
            Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    }
}
