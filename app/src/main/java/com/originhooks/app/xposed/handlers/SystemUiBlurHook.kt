package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.WindowManager
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap

/**
 * Feature #19 (com.android.systemui & com.vivo.systemuiplugin):
 * Ported from Mooga's BlurStyleController + IslandCapsuleBlurController, heavily optimized for
 * low CPU / zero-allocation hot paths on both OriginOS 5 (Android 15) and OriginOS 6 (Android 16).
 *
 * Performance optimizations:
 * - Lazy hook installation: View.setMaterial* / BlurMaterial / VivoBackgroundBlurDrawable hooks
 *   are NOT installed unless at least one blur/alpha scale actually differs from 100%.
 * - Global-mode fast path: when per-scene mode is OFF (default), skips 24-level View parent
 *   traversal, getViewRootImpl() reflection, and ThreadLocal tagging completely.
 * - Full negative caching: anchorClassCache, idNameSceneCache, surfaceClassCache, and
 *   geometryFields use lock-free ConcurrentHashMap and cache both hits and misses.
 * - Zero-allocation no-op bypass: avoids chain.args.toTypedArray() / boxing whenever effective
 *   scale is 1.0f.
 * - TTL-cached Island system blur probe (2s) to avoid repeated reflection during capsule animations.
 */
class SystemUiBlurHook(
    private val module: XposedModule,
    private val prefsProvider: () -> SharedPreferences?,
) {
    enum class BlurScene(val suffix: String, val hasRadius: Boolean, val hasAlpha: Boolean) {
        SHADE("shade", true, false),
        VOLUME("volume", true, true),
        KEYGUARD("keyguard", true, false),
        POPUP("popup", false, true),
        ISLAND("island", true, true),
        OTHER("other", true, true),
    }

    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_SYSTEMUI_BLUR_STYLE)

    @Volatile private var enabled: Boolean = false
    @Volatile private var islandUnifyEnabled: Boolean = true
    @Volatile private var perSceneEnabled: Boolean = false
    @Volatile private var globalRadiusScale: Float = 1f
    @Volatile private var globalAlphaScale: Float = 1f
    @Volatile private var anyRadiusScaled: Boolean = false
    @Volatile private var anyAlphaScaled: Boolean = false
    @Volatile private var anyScalingActive: Boolean = false
    @Volatile private var volumeDiffersFromOther: Boolean = false

    @Volatile private var isSystemUiHostProcess: Boolean = false
    @Volatile private var hostClassLoader: ClassLoader? = null
    @Volatile private var hostPackageName: String = ""
    @Volatile private var scalingHooksInstalled: Boolean = false
    @Volatile private var lastForceStopToken: String? = null
    private val processStartWallMs: Long = System.currentTimeMillis()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val radiusScales = FloatArray(BlurScene.entries.size) { 1f }
    private val alphaScales = FloatArray(BlurScene.entries.size) { 1f }

    private val threadScene = ThreadLocal<BlurScene>()
    private val geometryFields = ConcurrentHashMap<String, Any>()
    private val anchorClassCache = ConcurrentHashMap<Class<*>, Int>()
    private val idNameSceneCache = ConcurrentHashMap<Int, Int>()
    private val surfaceClassCache = ConcurrentHashMap<Class<*>, Boolean>()

    @Volatile private var getViewRootImplMethod: Method? = null
    @Volatile private var windowAttributesField: Field? = null
    @Volatile private var windowTypeProbeFailed: Boolean = false

    // Island capsule blur state (loaded inside SystemUIPlugin ClassLoader)
    private val hookedPluginLoaders = Collections.synchronizedSet(
        Collections.newSetFromMap(WeakHashMap<ClassLoader, Boolean>()),
    )
    @Volatile private var lastPluginClassLoader: ClassLoader? = null
    @Volatile private var islandBlurActive: Boolean = false
    @Volatile private var islandAnimatorRef: WeakReference<Any?> = WeakReference(null)
    @Volatile private var islandContainerRef: WeakReference<View?> = WeakReference(null)
    @Volatile private var islandUpdateBlurMethod: Method? = null
    @Volatile private var islandBlurVisibleField: Field? = null
    @Volatile private var islandAnimatorContainerField: Field? = null
    @Volatile private var islandConfigGetInstance: Method? = null
    @Volatile private var islandConfigSInstance: Field? = null
    @Volatile private var islandConfigBlurSwitch: Method? = null
    @Volatile private var islandConfigLowPower: Method? = null
    @Volatile private var cachedIslandBlurAvail: Boolean = false
    @Volatile private var cachedIslandBlurAvailAtMs: Long = 0L

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader, packageName: String) {
        hostClassLoader = classLoader
        hostPackageName = packageName
        if (packageName == FeatureRegistry.PKG_SYSTEMUI) {
            isSystemUiHostProcess = true
        }
        reloadConfig()
        if (anyScalingActive) {
            ensureBlurScalingHooksInstalled()
        } else {
            module.log(Log.INFO, TAG, "Installed in $packageName (blur scaling idle: 0 View hooks active)")
        }
        tryHookIslandPlugin(classLoader)
    }

    @Synchronized
    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun ensureBlurScalingHooksInstalled() {
        if (scalingHooksInstalled) return
        val cl = hostClassLoader ?: return
        scalingHooksInstalled = true

        val mounted = ArrayList<String>()
        hookViewSurface(cl, mounted)
        if (hookBlurMaterialTokens(cl)) {
            mounted.add("BlurMaterial.token")
        }
        if (isSystemUiHostProcess) {
            hookBlurDrawableStack(cl, mounted)
        }
        module.log(Log.INFO, TAG, "Mounted ${mounted.size} blur scaling hooks in $hostPackageName: $mounted")
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == HookPreferences.KEY_FORCE_STOP_REQUEST) {
            handleSystemUiRestartRequest()
            return
        }
        if (key == null || key == enabledKey || key.startsWith("blur_")) {
            val prevIsland = islandUnifyEnabled
            cachedIslandBlurAvailAtMs = 0L
            reloadConfig()
            if (anyScalingActive && !scalingHooksInstalled) {
                ensureBlurScalingHooksInstalled()
            }
            if (key == HookPreferences.KEY_BLUR_ISLAND_UNIFY || key == enabledKey || prevIsland != islandUnifyEnabled) {
                if (!enabled || !islandUnifyEnabled) {
                    islandBlurActive = false
                }
                postIslandUpdateBlur(false)
            } else {
                reapplyIslandMaterialIfActive()
            }
        }
    }

    fun exportState(out: MutableMap<String, Any>) {
        lastPluginClassLoader?.let { out["blur_plugin_cl"] = it }
    }

    fun restoreState(saved: Map<*, *>) {
        val pluginCl = saved["blur_plugin_cl"] as? ClassLoader ?: return
        tryHookIslandPlugin(pluginCl)
    }

    private fun handleSystemUiRestartRequest() {
        if (!isSystemUiHostProcess) return
        val raw = runCatching {
            prefsProvider()?.getString(HookPreferences.KEY_FORCE_STOP_REQUEST, null)
        }.getOrNull() ?: return
        if (raw == lastForceStopToken) return
        lastForceStopToken = raw

        val sep = raw.lastIndexOf('|')
        if (sep <= 0) return
        val pkgPart = raw.substring(0, sep)
        val ts = raw.substring(sep + 1).toLongOrNull() ?: return
        val now = System.currentTimeMillis()
        // Reject stale tokens or anything older than this process's start time to prevent restart loops
        if (ts <= processStartWallMs || kotlin.math.abs(now - ts) > 15_000L) return

        val targets = pkgPart.split(',').map { it.trim() }
        if (FeatureRegistry.PKG_SYSTEMUI !in targets) return

        module.log(Log.INFO, TAG, "Restarting com.android.systemui on user request (pid=${Process.myPid()})")
        mainHandler.postDelayed({
            Process.killProcess(Process.myPid())
        }, 120L)
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        if (prefs == null) {
            enabled = false
            anyRadiusScaled = false
            anyAlphaScaled = false
            anyScalingActive = false
            volumeDiffersFromOther = false
            return
        }
        val isOn = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        enabled = isOn
        islandUnifyEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_BLUR_ISLAND_UNIFY, true)
        }.getOrDefault(true)
        val perScene = runCatching {
            prefs.getBoolean(HookPreferences.KEY_BLUR_PER_SCENE, false)
        }.getOrDefault(false)
        perSceneEnabled = perScene

        val globalRadiusPct = runCatching {
            prefs.getInt(HookPreferences.KEY_BLUR_RADIUS_SCALE, 100).coerceIn(0, 200)
        }.getOrDefault(100)
        val globalAlphaPct = runCatching {
            prefs.getInt(HookPreferences.KEY_BLUR_ALPHA_SCALE, 100).coerceIn(0, 200)
        }.getOrDefault(100)

        val gRadius = globalRadiusPct / 100f
        val gAlpha = globalAlphaPct / 100f
        globalRadiusScale = gRadius
        globalAlphaScale = gAlpha

        var hasRadiusChange = false
        var hasAlphaChange = false

        for (scene in BlurScene.entries) {
            val rScale = if (perScene && scene.hasRadius) {
                runCatching {
                    prefs.getInt(HookPreferences.blurSceneRadiusKey(scene.suffix), globalRadiusPct).coerceIn(0, 200)
                }.getOrDefault(globalRadiusPct) / 100f
            } else {
                gRadius
            }
            val aScale = if (perScene && scene.hasAlpha) {
                runCatching {
                    prefs.getInt(HookPreferences.blurSceneAlphaKey(scene.suffix), globalAlphaPct).coerceIn(0, 200)
                }.getOrDefault(globalAlphaPct) / 100f
            } else {
                gAlpha
            }
            radiusScales[scene.ordinal] = rScale
            alphaScales[scene.ordinal] = aScale
            if (rScale != 1f) hasRadiusChange = true
            if (aScale != 1f) hasAlphaChange = true
        }

        anyRadiusScaled = isOn && hasRadiusChange
        anyAlphaScaled = isOn && hasAlphaChange
        anyScalingActive = anyRadiusScaled || anyAlphaScaled
        volumeDiffersFromOther = perScene && (
            radiusScales[BlurScene.VOLUME.ordinal] != radiusScales[BlurScene.OTHER.ordinal] ||
                alphaScales[BlurScene.VOLUME.ordinal] != alphaScales[BlurScene.OTHER.ordinal]
            )
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun tryHookIslandPlugin(cl: ClassLoader?) {
        if (cl == null) return
        if (!hookedPluginLoaders.add(cl)) return

        val hooked = runCatching {
            val animCls = Class.forName("com.vivo.island.animation.ContainerAnimatorCommon", false, cl)
            val cfgCls = Class.forName("com.vivo.island.animation.IslandAnimConfigsCommon", false, cl)
            val support = runCatching { cfgCls.getField("SUPPORT_REAL_TIME_BLUR").getBoolean(null) }.getOrDefault(false)
            val debugOn = runCatching { cfgCls.getField("DEBUG_ENABLE_ISLAND_BLUR").getBoolean(null) }.getOrDefault(false)
            if (!support || !debugOn) {
                module.log(Log.INFO, TAG, "Island blur flags off on ROM, skipping island capsule unify")
                return@runCatching true
            }

            val utilCls = Class.forName("com.vivo.island.animation.IslandAnimationConfigUtils", false, cl)
            islandConfigGetInstance = utilCls.getDeclaredMethod("getInstance", Context::class.java)
            islandConfigSInstance = utilCls.getDeclaredField("sInstance").apply { isAccessible = true }
            islandConfigBlurSwitch = utilCls.getDeclaredMethod("isRealtimeBlurSwitchEnable")
            islandConfigLowPower = utilCls.getDeclaredMethod("isLowPowerModeOn")
            islandAnimatorContainerField = findFieldInHierarchy(animCls, "mContainer")
            islandBlurVisibleField = findFieldInHierarchy(animCls, "mBlurVisible")

            lastPluginClassLoader = cl
            var hooks = 0

            findMethodInHierarchy(animCls, "updateBlurAppearance", Boolean::class.javaPrimitiveType!!)?.let { m ->
                islandUpdateBlurMethod = m
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val animator = chain.thisObject
                        if (animator != null && islandAnimatorRef.get() !== animator) {
                            islandAnimatorRef = WeakReference(animator)
                            runCatching {
                                val container = islandAnimatorContainerField?.get(animator) as? View
                                if (container != null) {
                                    islandContainerRef = WeakReference(container)
                                }
                            }
                        }
                        val z = chain.getArg(0) as? Boolean
                        if (z == null || !enabled || !islandUnifyEnabled) {
                            return@intercept chain.proceed()
                        }
                        val effective = if (!z && isIslandSystemBlurAvailable()) true else z
                        islandBlurActive = effective
                        if (effective == z) chain.proceed() else chain.proceed(arrayOf<Any>(effective))
                    }
                hooks++
            }

            findMethodInHierarchy(animCls, "getPaintColor")?.let { m ->
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (enabled && islandUnifyEnabled && islandBlurActive) {
                            return@intercept 0
                        }
                        chain.proceed()
                    }
                hooks++
            }

            module.log(Log.INFO, TAG, "Hooked IslandCapsuleBlur ($hooks/2 surfaces)")
            hooks > 0
        }.getOrDefault(false)

        if (!hooked) {
            hookedPluginLoaders.remove(cl)
        }
    }

    private fun isIslandSystemBlurAvailable(): Boolean {
        val now = SystemClock.uptimeMillis()
        if (now - cachedIslandBlurAvailAtMs < ISLAND_AVAIL_CACHE_TTL_MS && cachedIslandBlurAvailAtMs != 0L) {
            return cachedIslandBlurAvail
        }
        val avail = runCatching {
            val inst = islandConfigSInstance?.get(null)
                ?: islandConfigGetInstance?.invoke(null, resolveAppContext())
                ?: return@runCatching false
            val switchOn = (islandConfigBlurSwitch?.invoke(inst) as? Boolean) == true
            val lowPower = (islandConfigLowPower?.invoke(inst) as? Boolean) == true
            switchOn && !lowPower
        }.getOrDefault(false)
        cachedIslandBlurAvail = avail
        cachedIslandBlurAvailAtMs = now
        return avail
    }

    private fun postIslandUpdateBlur(z: Boolean) {
        val container = islandContainerRef.get() ?: return
        val animator = islandAnimatorRef.get() ?: return
        val method = islandUpdateBlurMethod ?: return
        container.post {
            runCatching { method.invoke(animator, z) }
        }
    }

    private fun reapplyIslandMaterialIfActive() {
        val container = islandContainerRef.get() ?: return
        val animator = islandAnimatorRef.get() ?: return
        val uba = islandUpdateBlurMethod ?: return
        container.post {
            runCatching {
                val bv = islandBlurVisibleField
                if (bv != null) {
                    bv.setBoolean(animator, false)
                    uba.invoke(animator, false)
                }
            }
        }
    }

    @SuppressLint("PrivateApi")
    private fun resolveAppContext(): Context? = runCatching {
        Class.forName("android.app.ActivityThread")
            .getMethod("currentApplication")
            .invoke(null) as? Context
    }.getOrNull()

    private fun radiusScaleOf(scene: BlurScene): Float = radiusScales[scene.ordinal]
    private fun alphaScaleOf(scene: BlurScene): Float = alphaScales[scene.ordinal]
    private fun gentleAlphaScaleOf(alphaScale: Float): Float = (alphaScale * 0.5f) + 0.5f

    private fun classifyScene(receiver: Any?): BlurScene {
        if (!perSceneEnabled) return BlurScene.OTHER
        if (receiver !is View) return BlurScene.OTHER
        var matched: BlurScene? = null
        var cur: View? = receiver
        var depth = 0
        while (cur != null && depth < MAX_PARENT_DEPTH) {
            val hit = matchAnchor(cur.javaClass)
            if (hit != null) {
                matched = hit
                break
            }
            cur = cur.parent as? View
            depth++
        }
        if (matched == BlurScene.ISLAND || matched == BlurScene.VOLUME ||
            matched == BlurScene.KEYGUARD || matched == BlurScene.SHADE
        ) {
            return matched
        }
        if (volumeDiffersFromOther) {
            if (idSceneOf(receiver) == BlurScene.VOLUME || windowTypeOf(receiver) == WINDOW_TYPE_VOLUME_OVERLAY) {
                return BlurScene.VOLUME
            }
        }
        if (matched == BlurScene.POPUP) return BlurScene.POPUP
        return if (isNotificationSurface(receiver)) BlurScene.SHADE else BlurScene.OTHER
    }

    private fun idSceneOf(view: View): BlurScene? {
        val id = view.id
        if (id == -1 || id == 0) return null
        val cached = idNameSceneCache[id]
        if (cached != null) {
            return if (cached >= 0) BLUR_SCENES[cached] else null
        }
        val name = runCatching { view.resources.getResourceEntryName(id) }.getOrNull()
        val ordinal = if (name == "volume_dialog") BlurScene.VOLUME.ordinal else NO_MATCH
        idNameSceneCache[id] = ordinal
        return if (ordinal >= 0) BLUR_SCENES[ordinal] else null
    }

    private fun matchAnchor(cls: Class<*>): BlurScene? {
        val cached = anchorClassCache[cls]
        if (cached != null) {
            return if (cached >= 0) BLUR_SCENES[cached] else null
        }
        val simple = cls.simpleName
        val hit = when {
            simple == "DynamicCapsuleContainer" -> BlurScene.ISLAND
            simple == "VivoVolumeSeekbar" || simple.startsWith("VolumeDialog") -> BlurScene.VOLUME
            simple.startsWith("Keyguard") ||
                simple == "BouncerBlurView" ||
                simple == "ChargeBlurView" ||
                simple == "BaseRealtimeBlurView" ||
                simple == "BlurRenderView" -> BlurScene.KEYGUARD
            simple in SHADE_ANCHORS -> BlurScene.SHADE
            simple in POPUP_ANCHORS -> BlurScene.POPUP
            else -> null
        }
        // Cache BOTH hits and misses so common Views (FrameLayout, LinearLayout, TextView, etc.)
        // never re-run cls.simpleName or Set lookups on subsequent frames.
        anchorClassCache[cls] = hit?.ordinal ?: NO_MATCH
        return hit
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun windowTypeOf(view: View): Int? {
        if (windowTypeProbeFailed) return null
        return runCatching {
            val m = getViewRootImplMethod ?: view.javaClass.getMethod("getViewRootImpl")
                .apply { isAccessible = true }.also { getViewRootImplMethod = it }
            val root = m.invoke(view) ?: return@runCatching null
            val f = windowAttributesField ?: root.javaClass.getField("mWindowAttributes")
                .also { windowAttributesField = it }
            (f.get(root) as? WindowManager.LayoutParams)?.type
        }.onFailure {
            windowTypeProbeFailed = true
        }.getOrNull()
    }

    private fun isNotificationSurface(receiver: Any?): Boolean {
        if (receiver == null) return false
        val cls = receiver.javaClass
        surfaceClassCache[cls]?.let { return it }
        var cur: Class<*>? = cls
        var hit = false
        while (cur != null && cur != Any::class.java) {
            val s = cur.simpleName
            if (s == "NotificationBackgroundView" || s == "NotificationHeaderView" || s == "VivoNotificationBlockMenu") {
                hit = true
                break
            }
            cur = cur.superclass
        }
        surfaceClassCache[cls] = hit
        return hit
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookViewSurface(cl: ClassLoader, mounted: MutableList<String>) {
        val viewCls = runCatching { cl.loadClass("android.view.View") }.getOrNull() ?: return
        val facadeAlpha = hookFloat(viewCls, "setMaterialAlpha", isRadius = false)
        if (facadeAlpha) mounted.add("View.setMaterialAlpha")

        val facadeRadius = hookFloat(viewCls, "setMaterialBlurRadius", isRadius = true)
        if (facadeRadius) mounted.add("View.setMaterialBlurRadius")

        val facadeC10 = hookCustomized(viewCls, "setMaterialCustomized", 10)
        if (facadeC10) mounted.add("View.setMaterialCustomized(10)")
        val facadeC13 = hookCustomized(viewCls, "setMaterialCustomized", 13)
        if (facadeC13) mounted.add("View.setMaterialCustomized(13)")

        if (hookMaskFusion(viewCls)) mounted.add("View.setMaterialMaskFusion")
        if (hookMaterialTagger(viewCls, "setMaterial")) mounted.add("View.setMaterial")
        if (hookMaterialTagger(viewCls, "setMaterialForce")) mounted.add("View.setMaterialForce")

        val candidates = ArrayList<Class<*>>(2).apply {
            add(viewCls)
            runCatching { cl.loadClass("android.view.VivoViewImpl") }.getOrNull()?.let { add(it) }
        }
        if (!facadeAlpha) {
            for (c in candidates) {
                if (hookFloat(c, "setBlurAlpha", isRadius = false)) {
                    mounted.add("${c.simpleName}.setBlurAlpha")
                }
                if (hookFloat(c, "setWindowBlurAlpha", isRadius = false)) {
                    mounted.add("${c.simpleName}.setWindowBlurAlpha")
                }
            }
        }
        if (!facadeRadius) {
            for (c in candidates) {
                if (hookFloat(c, "setBlurRadius", isRadius = true)) {
                    mounted.add("${c.simpleName}.setBlurRadius")
                }
                if (hookFloat(c, "setWindowBlurRadius", isRadius = true)) {
                    mounted.add("${c.simpleName}.setWindowBlurRadius")
                }
            }
        }
        if (!facadeC10 && !facadeC13) {
            for (c in candidates) {
                for (name in arrayOf("setBlurCustomized", "setWindowBlurCustomized")) {
                    if (hookCustomized(c, name, 10)) mounted.add("${c.simpleName}.$name(10)")
                    if (hookCustomized(c, name, 13)) mounted.add("${c.simpleName}.$name(13)")
                }
            }
        }
    }

    private fun hookFloat(
        cls: Class<*>,
        name: String,
        isRadius: Boolean,
    ): Boolean = runCatching {
        val m = cls.getDeclaredMethod(name, Float::class.javaPrimitiveType)
        module.hook(m)
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept { chain ->
                val active = if (isRadius) anyRadiusScaled else anyAlphaScaled
                if (!active) return@intercept chain.proceed()
                val receiver = chain.thisObject
                if (isNotificationSurface(receiver)) return@intercept chain.proceed()

                val scale = if (!perSceneEnabled) {
                    if (isRadius) globalRadiusScale else globalAlphaScale
                } else {
                    val scene = classifyScene(receiver)
                    if (isRadius) radiusScaleOf(scene) else alphaScaleOf(scene)
                }
                if (scale == 1f) return@intercept chain.proceed()

                val v = chain.getArg(0) as? Float ?: return@intercept chain.proceed()
                val out = if (isRadius) {
                    (v * scale).coerceAtLeast(0f)
                } else {
                    (v * scale).coerceIn(0f, 1f)
                }
                if (out == v) chain.proceed() else chain.proceed(arrayOf<Any>(out))
            }
        true
    }.getOrDefault(false)

    private fun hookCustomized(cls: Class<*>, name: String, argCount: Int): Boolean = runCatching {
        val ft = Float::class.javaPrimitiveType!!
        val it = Int::class.javaPrimitiveType!!
        val params = if (argCount == 10) {
            arrayOf(ft, ft, it, ft, it, it, ft, it, ft, it)
        } else {
            arrayOf(ft, ft, it, ft, it, it, ft, it, it, ft, it, ft, it)
        }
        val m = cls.getDeclaredMethod(name, *params)
        val opacityIdx = if (argCount == 10) intArrayOf(3, 6) else intArrayOf(3, 6, 9)
        val finalOpacityIdx = if (argCount == 10) 8 else 11

        module.hook(m)
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept { chain ->
                if (!anyScalingActive) return@intercept chain.proceed()
                val receiver = chain.thisObject
                val rScale: Float
                val rawAlphaScale: Float
                if (!perSceneEnabled) {
                    rScale = globalRadiusScale
                    rawAlphaScale = globalAlphaScale
                } else {
                    val scene = classifyScene(receiver)
                    rScale = radiusScaleOf(scene)
                    rawAlphaScale = alphaScaleOf(scene)
                }
                if (rScale == 1f && rawAlphaScale == 1f) {
                    return@intercept chain.proceed()
                }

                val notif = isNotificationSurface(receiver)
                val args = chain.args.toTypedArray()
                if (rScale != 1f) {
                    (args[0] as? Float)?.let { r ->
                        args[0] = (r * rScale).coerceAtLeast(0f)
                    }
                }
                if (rawAlphaScale != 1f) {
                    val aScale = if (notif) gentleAlphaScaleOf(rawAlphaScale) else rawAlphaScale
                    for (idx in opacityIdx) {
                        (args[idx] as? Float)?.let { op ->
                            args[idx] = (op * aScale).coerceIn(0f, 1f)
                        }
                    }
                    if (!notif) {
                        (args[finalOpacityIdx] as? Float)?.let { op ->
                            args[finalOpacityIdx] = (op * rawAlphaScale).coerceIn(0f, 1f)
                        }
                    }
                }
                chain.proceed(args)
            }
        true
    }.getOrDefault(false)

    private fun hookMaskFusion(cls: Class<*>): Boolean = runCatching {
        val ft = Float::class.javaPrimitiveType!!
        val it = Int::class.javaPrimitiveType!!
        val m = cls.getDeclaredMethod("setMaterialMaskFusion", ft, it, ft, it, it, ft, it, ft, it)
        val idxArr = intArrayOf(2, 5, 7)
        module.hook(m)
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept { chain ->
                if (!anyAlphaScaled) return@intercept chain.proceed()
                val scale = if (!perSceneEnabled) {
                    globalAlphaScale
                } else {
                    alphaScaleOf(classifyScene(chain.thisObject))
                }
                if (scale == 1f) return@intercept chain.proceed()

                val args = chain.args.toTypedArray()
                for (idx in idxArr) {
                    (args[idx] as? Float)?.let { op ->
                        args[idx] = (op * scale).coerceIn(0f, 1f)
                    }
                }
                chain.proceed(args)
            }
        true
    }.getOrDefault(false)

    private fun hookMaterialTagger(cls: Class<*>, name: String): Boolean = runCatching {
        val it = Int::class.javaPrimitiveType!!
        val m = cls.getDeclaredMethod(name, it, it)
        module.hook(m)
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept { chain ->
                // When per-scene mode is OFF, every scene shares the global scales — skip
                // classifyScene() and ThreadLocal overhead entirely.
                if (!anyScalingActive || !perSceneEnabled) {
                    return@intercept chain.proceed()
                }
                val scene = classifyScene(chain.thisObject)
                threadScene.set(scene)
                try {
                    chain.proceed()
                } finally {
                    threadScene.remove()
                }
            }
        true
    }.getOrDefault(false)

    private fun hookBlurMaterialTokens(cl: ClassLoader): Boolean = runCatching {
        val matCls = cl.loadClass("android.view.blur.BlurMaterial")
        val geoCls = cl.loadClass("android.view.blur.IVivoBlurRender\$BlurGeometry")
        val m = matCls.getDeclaredMethod("resolveBlurGeometryByStyle", geoCls, Int::class.javaPrimitiveType)
        module.hook(m)
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept { chain ->
                val result = chain.proceed()
                if (anyScalingActive) {
                    val rScale: Float
                    val aScale: Float
                    if (!perSceneEnabled) {
                        rScale = globalRadiusScale
                        aScale = globalAlphaScale
                    } else {
                        val scene = threadScene.get() ?: BlurScene.OTHER
                        rScale = radiusScaleOf(scene)
                        aScale = alphaScaleOf(scene)
                    }
                    val geo = chain.getArg(0)
                    if (geo != null) {
                        if (rScale != 1f) {
                            scaleFloatField(geo, "mBlurRadius", rScale, clamp01 = false)
                        }
                        if (aScale != 1f) {
                            scaleFloatField(geo, "mMaskOpacity_1", aScale, clamp01 = true)
                            scaleFloatField(geo, "mMaskOpacity_2", aScale, clamp01 = true)
                            scaleFloatField(geo, "mFinalOpacity", aScale, clamp01 = true)
                        }
                    }
                }
                result
            }
        true
    }.getOrDefault(false)

    private fun scaleFloatField(target: Any, name: String, scale: Float, clamp01: Boolean) {
        val cached = geometryFields[name]
        val field: Field? = when {
            cached is Field -> cached
            cached === FIELD_MISSING -> null
            else -> {
                val f = runCatching { target.javaClass.getField(name) }.getOrNull()
                geometryFields[name] = f ?: FIELD_MISSING
                f
            }
        }
        if (field == null) return
        runCatching {
            val scaled = field.getFloat(target) * scale
            field.setFloat(target, if (clamp01) scaled.coerceIn(0f, 1f) else scaled.coerceAtLeast(0f))
        }
    }

    private fun hookBlurDrawableStack(cl: ClassLoader, mounted: MutableList<String>) {
        val drawableCls = runCatching { cl.loadClass("com.vivo.blur.VivoBackgroundBlurDrawable") }.getOrNull()
            ?: return
        runCatching {
            val m = drawableCls.getDeclaredMethod("setBlurRadius", Int::class.javaPrimitiveType)
            module.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (!anyRadiusScaled) return@intercept chain.proceed()
                    val scale = radiusScaleOf(BlurScene.SHADE)
                    if (scale == 1f) return@intercept chain.proceed()
                    val r = chain.getArg(0) as? Int ?: return@intercept chain.proceed()
                    val scaled = (r * scale).toInt().coerceAtLeast(0)
                    if (scaled == r) chain.proceed() else chain.proceed(arrayOf<Any>(scaled))
                }
            mounted.add("Drawable.setBlurRadius")
        }
        if (hookColorAlpha(drawableCls, "setColor")) mounted.add("Drawable.setColor")
        if (hookColorAlpha(drawableCls, "setFallbackColor")) mounted.add("Drawable.setFallbackColor")
    }

    private fun hookColorAlpha(cls: Class<*>, name: String): Boolean = runCatching {
        val m = cls.getDeclaredMethod(name, Int::class.javaPrimitiveType)
        module.hook(m)
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept { chain ->
                if (!anyAlphaScaled) return@intercept chain.proceed()
                val scale = alphaScaleOf(BlurScene.SHADE)
                if (scale == 1f) return@intercept chain.proceed()
                val color = chain.getArg(0) as? Int ?: return@intercept chain.proceed()
                val a = (color ushr 24) and 0xFF
                val scaledA = (a * scale).toInt().coerceIn(0, 255)
                if (scaledA == a) {
                    chain.proceed()
                } else {
                    chain.proceed(arrayOf<Any>((color and 0x00FFFFFF) or (scaledA shl 24)))
                }
            }
        true
    }.getOrDefault(false)

    private fun findFieldInHierarchy(cls: Class<*>, name: String): Field? {
        var cur: Class<*>? = cls
        while (cur != null && cur != Any::class.java) {
            val f = runCatching { cur.getDeclaredField(name).apply { isAccessible = true } }.getOrNull()
            if (f != null) return f
            cur = cur.superclass
        }
        return null
    }

    private fun findMethodInHierarchy(cls: Class<*>, name: String, vararg params: Class<*>): Method? {
        var cur: Class<*>? = cls
        while (cur != null && cur != Any::class.java) {
            val m = runCatching { cur.getDeclaredMethod(name, *params).apply { isAccessible = true } }.getOrNull()
            if (m != null) return m
            cur = cur.superclass
        }
        return null
    }

    companion object {
        private const val TAG = "OriginHooks/BlurStyle"
        private const val MAX_PARENT_DEPTH = 24
        private const val WINDOW_TYPE_VOLUME_OVERLAY = 2020
        private const val NO_MATCH = -1
        private const val ISLAND_AVAIL_CACHE_TTL_MS = 2_000L
        private val FIELD_MISSING = Any()
        private val BLUR_SCENES = BlurScene.entries.toTypedArray()

        private val SHADE_ANCHORS = setOf(
            "NotificationShade", "ShadeLayout", "NotificationStackScrollLayout",
            "PhoneStatusBarView", "VivoPanelViewHolder", "GlanceableHubContainer",
            "QSPanel", "QSContainerImpl", "QsFrame", "VivoQSCenter",
            "VivoQsStatusContainer", "QsPagedPage", "NonInterceptingScrollView",
            "PageIndicator", "QuickStatusBarHeader", "VivoQuickStatusBarHeader",
        )
        private val POPUP_ANCHORS = setOf("VCustomRoundRectLayout", "VListPopupWindow", "VSpinner")
    }
}
