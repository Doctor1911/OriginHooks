package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Feature #24 (com.vivo.systemuiplugin & com.android.systemui, Dual OriginOS 5 + OriginOS 6):
 * OriginOS 7-style Spring Physics for Atomic Island — STRICTLY NO BLUR / NO RenderEffect!
 *
 * Verified directly by diffing `com.vivo.island.animation.IslandAnimConfigsCommon` across
 * OriginOS 5 (`SystemUIPlugin 15.0.5.230`), OriginOS 6, and OriginOS 7:
 * - On OriginOS 6, `updateMainCapsuleSpring(CapsuleSpringProperty, DynamicCapsule, int, int, int)`
 *   lacks OS 7's kinetic appear/disappear/card-bloom/width-update spring configs (`0->2`, `2->0`,
 *   `0->4`, `4->0`, and `2->2` velocity=6.0f). We backport those exact pure-spring parameters
 *   with zero blur overhead!
 * - On OriginOS 5, `updateMainCapsuleSpring(DynamicCapsule, int, int)` and `springConfig*` use
 *   sluggish default stiffness (`100f–200f`). We tune `DynamicCapsule.setSpring(axis, damping, stiffness)`
 *   to smooth, elastic OS 7-inspired spring physics.
 */
class IslandSpringAnimHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_ISLAND_ALL_APPS)

    @Volatile private var featureEnabled: Boolean = false
    @Volatile private var springEnabled: Boolean = true
    @Volatile private var preset: String = HookPreferences.ISLAND_SPRING_OS7
    @Volatile private var springSpeedPct: Int = 100
    @Volatile private var springBouncePct: Int = 100

    private val hookedConfigClasses: MutableSet<Class<*>> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    private val hookedCapsuleClasses: MutableSet<Class<*>> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    private val loadClassHookInstalled = AtomicBoolean(false)

    private val fieldCache = Collections.synchronizedMap(HashMap<String, Field?>())
    private val methodCache = Collections.synchronizedMap(HashMap<String, Method?>())

    fun install(classLoader: ClassLoader) {
        reloadConfig()
        tryHookIn(classLoader)
    }

    fun cleanupForHotReload() {
        featureEnabled = false
        springEnabled = false
        fieldCache.clear()
        methodCache.clear()
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_ISLAND_OS7_SPRING ||
            key == HookPreferences.KEY_ISLAND_SPRING_PRESET ||
            key == HookPreferences.KEY_ISLAND_SPRING_SPEED ||
            key == HookPreferences.KEY_ISLAND_SPRING_BOUNCE
        ) {
            reloadConfig()
        }
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        if (prefs == null) {
            featureEnabled = false
            return
        }
        featureEnabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        springEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_ISLAND_OS7_SPRING, true)
        }.getOrDefault(true)
        preset = runCatching {
            prefs.getString(HookPreferences.KEY_ISLAND_SPRING_PRESET, HookPreferences.ISLAND_SPRING_OS7)
        }.getOrNull().takeIf {
            it == HookPreferences.ISLAND_SPRING_OS7 ||
                it == HookPreferences.ISLAND_SPRING_SNAPPY ||
                it == HookPreferences.ISLAND_SPRING_ELASTIC
        } ?: HookPreferences.ISLAND_SPRING_OS7
        springSpeedPct = runCatching {
            prefs.getInt(HookPreferences.KEY_ISLAND_SPRING_SPEED, 100)
        }.getOrDefault(100).coerceIn(60, 160)
        springBouncePct = runCatching {
            prefs.getInt(HookPreferences.KEY_ISLAND_SPRING_BOUNCE, 100)
        }.getOrDefault(100).coerceIn(50, 160)
    }

    private fun isActive(): Boolean = featureEnabled && springEnabled

    private fun tryHookIn(cl: ClassLoader) {
        runCatching {
            val cfgCls = Class.forName(CLASS_ISLAND_ANIM_CONFIGS, false, cl)
            hookAnimConfigsClass(cfgCls)
        }
        runCatching {
            val capCls = Class.forName(CLASS_DYNAMIC_CAPSULE, false, cl)
            hookDynamicCapsuleClass(capCls)
        }
    }

    /**
     * Hooks `com.vivo.island.widget.DynamicCapsule.applySpring`, `applySubSpring`, and
     * `setExpansion` directly so EVERY transition (2->4, 3->4, 4->1, 1->3, 3->3, SubCapsule,
     * swipe snap-back, and card content expansion) obeys the user's selected Preset + Speed +
     * Bounce sliders without being overwritten by Vivo's `SpringForce.setDurationParams(...)`!
     */
    @SuppressLint("PrivateApi")
    private fun hookDynamicCapsuleClass(capCls: Class<*>) {
        if (!hookedCapsuleClasses.add(capCls)) return
        var hooked = 0

        for (m in capCls.declaredMethods) {
            val p = m.parameterTypes
            val isApplySpring = (m.name == "applySpring" || m.name == "applySubSpring") &&
                p.size == 7 &&
                p[1] == Float::class.javaPrimitiveType &&
                p[2] == Float::class.javaPrimitiveType &&
                p[3] == Float::class.javaPrimitiveType &&
                p[4] == Float::class.javaPrimitiveType &&
                p[5] == Float::class.javaPrimitiveType &&
                p[6] == Float::class.javaPrimitiveType
            if (isApplySpring) {
                m.isAccessible = true
                val isSub = m.name == "applySubSpring"
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (!isActive()) return@intercept chain.proceed()
                        val anim = chain.getArg(0)
                        val vel = (chain.getArg(1) as? Float) ?: 0f
                        val target = (chain.getArg(2) as? Float) ?: 0f
                        val d1 = (chain.getArg(3) as? Float) ?: 0f
                        val b1 = (chain.getArg(4) as? Float) ?: 0f
                        val d2 = (chain.getArg(5) as? Float) ?: 0f
                        val b2 = (chain.getArg(6) as? Float) ?: 0f

                        val tune = currentSpringTuning()
                        val newVel = vel * tune.speedFactor

                        if (d2 > 0f && d1 > 0f) {
                            // 2-phase duration spring (e.g. Dual-Cap 1->3 split/merge, SubCapsule)
                            // SpringForce.setDurationParams(d1,b1,d2,b2) requires d1>0, d2>0, b1>=0, b2>0!
                            val nd1 = (d1 / tune.speedFactor).coerceIn(0.08f, 1.80f)
                            val nb1 = (b1 * tune.bounceFactor).coerceIn(0.0f, 5.50f)
                            val nd2 = (d2 / tune.speedFactor).coerceIn(0.10f, 2.40f)
                            val nb2 = (b2 * tune.bounceFactor).coerceIn(0.05f, 4.50f)
                            return@intercept chain.proceed(arrayOf<Any?>(anim, newVel, target, nd1, nb1, nd2, nb2))
                        } else if (d1 > 0f) {
                            // 1-phase duration spring (e.g. 2->4 expand, 4->1 collapse, 1/4->2, 2->2)
                            val nd1 = (d1 / tune.speedFactor).coerceIn(0.09f, 1.80f)
                            val nb1 = if (b1 > 0f) {
                                (b1 * tune.bounceFactor).coerceIn(0.0f, 1.80f)
                            } else if (tune.bounceFactor > 1.35f) {
                                ((tune.bounceFactor - 1.35f) * 0.24f).coerceIn(0.0f, 0.45f)
                            } else {
                                0.0f
                            }
                            return@intercept chain.proceed(arrayOf<Any?>(anim, newVel, target, nd1, nb1, 0f, 0f))
                        } else {
                            // Pure SpringForce path (0->2, 2->0, 3->4, 3->3, swipe snap-back, App<->Island)
                            if (anim != null) {
                                val damp = if (isSub) tune.subDamping else tune.morphDamping
                                val stiff = if (isSub) tune.subStiffness else tune.morphStiffness
                                tuneSpringAnimationForce(anim, damp, stiff)
                            }
                            return@intercept chain.proceed(arrayOf<Any?>(anim, newVel, target, d1, b1, d2, b2))
                        }
                    }
                hooked++
            } else if (m.name == "setExpansion" &&
                p.size == 2 &&
                p[0] == Float::class.javaPrimitiveType &&
                p[1] == Boolean::class.javaPrimitiveType
            ) {
                m.isAccessible = true
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        if (isActive()) {
                            val self = chain.thisObject
                            val expAnim = self?.let { resolveField(it.javaClass, "mExpansionSpring")?.get(it) }
                            if (expAnim != null) {
                                val tune = currentSpringTuning()
                                tuneSpringAnimationForce(expAnim, tune.morphDamping, tune.morphStiffness)
                            }
                        }
                        res
                    }
                hooked++
            }
        }

        if (hooked > 0) {
            module.log(Log.INFO, TAG, "Hooked DynamicCapsule direct spring engine ($hooked methods)")
        }
    }

    private fun tuneSpringAnimationForce(springAnim: Any, damping: Float, stiffness: Float) {
        runCatching {
            val getSpring = resolveMethod(springAnim.javaClass, "getSpring") ?: return
            val force = getSpring.invoke(springAnim) ?: return
            val setDamp = resolveMethod(force.javaClass, "setDampingRatio", Float::class.javaPrimitiveType!!)
            val setStiff = resolveMethod(force.javaClass, "setStiffness", Float::class.javaPrimitiveType!!)
            setDamp?.invoke(force, damping)
            setStiff?.invoke(force, stiffness)
        }
    }

    // Dynamic SystemUIPlugin ClassLoader discovery is handled centrally by
    // OriginHooksModule.listenForSystemUiPluginClassLoader() via BaseDexClassLoader,
    // avoiding global ClassLoader.loadClass interception overhead on SystemUI startup.

    private fun hookAnimConfigsClass(cfgCls: Class<*>) {
        if (!hookedConfigClasses.add(cfgCls)) return
        var hooked = 0

        for (m in cfgCls.declaredMethods) {
            when {
                // OriginOS 6 / 7 signature: updateMainCapsuleSpring(CapsuleSpringProperty, DynamicCapsule, int, int, int)
                m.name == "updateMainCapsuleSpring" && m.parameterCount == 5 -> {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (isActive()) {
                                val prop = chain.getArg(0)
                                val capsule = chain.getArg(1)
                                val oldState = (chain.getArg(2) as? Int) ?: -1
                                val newState = (chain.getArg(3) as? Int) ?: -1
                                val prevState = (chain.getArg(4) as? Int) ?: -1
                                if (prop != null && capsule != null) {
                                    applyOs7MainSpring(prop, capsule, oldState, newState, prevState)
                                }
                            }
                            res
                        }
                    hooked++
                }

                // OriginOS 5 signature: updateMainCapsuleSpring(DynamicCapsule, int, int)
                m.name == "updateMainCapsuleSpring" && m.parameterCount == 3 -> {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (isActive()) {
                                val capsule = chain.getArg(0)
                                val newState = (chain.getArg(2) as? Int) ?: 0
                                if (capsule != null) {
                                    applyOs5MainSpring(capsule, newState)
                                }
                            }
                            res
                        }
                    hooked++
                }

                // OriginOS 5 / 6: updateSubCapsuleSpring
                m.name == "updateSubCapsuleSpring" && (m.parameterCount == 3 || m.parameterCount == 5) -> {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (isActive()) {
                                val isFive = m.parameterCount == 5
                                val prop = if (isFive) chain.getArg(0) else null
                                val capsule = if (isFive) chain.getArg(1) else chain.getArg(0)
                                val tune = currentSpringTuning()
                                if (capsule != null) {
                                    invokeSetSpring(capsule, "x", tune.subDamping, tune.subStiffness)
                                    invokeSetSpring(capsule, "left", tune.subDamping, tune.subStiffness)
                                    invokeSetSpring(capsule, "right", tune.subDamping, tune.subStiffness)
                                }
                                if (prop != null) {
                                    val delayField = resolveField(prop.javaClass, "widthDelay")
                                    if (delayField != null) {
                                        runCatching {
                                            val curDelay = delayField.getLong(prop)
                                            if (curDelay > 0L) {
                                                delayField.setLong(prop, (curDelay / tune.speedFactor).toLong().coerceIn(20L, 180L))
                                            }
                                        }
                                    }
                                }
                            }
                            res
                        }
                    hooked++
                }

                // Both OS 5 & OS 6: springConfigAppToIsland(CapsuleSpringProperty, DynamicCapsule)
                m.name == "springConfigAppToIsland" && m.parameterCount == 2 -> {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (isActive()) {
                                val capsule = chain.getArg(1)
                                if (capsule != null) {
                                    val p = currentPresetParams()
                                    invokeSetSpring(capsule, "left", p.appToIslandDamping, p.appToIslandStiffness)
                                    invokeSetSpring(capsule, "right", p.appToIslandDamping, p.appToIslandStiffness)
                                    invokeSetSpring(capsule, "top", (p.appToIslandDamping + 0.08f).coerceAtMost(0.95f), p.appToIslandStiffness)
                                    invokeSetSpring(capsule, "bottom", (p.appToIslandDamping + 0.08f).coerceAtMost(0.95f), p.appToIslandStiffness)
                                }
                            }
                            res
                        }
                    hooked++
                }

                // Both OS 5 & OS 6: springConfigIslandToApp(CapsuleSpringProperty, DynamicCapsule)
                m.name == "springConfigIslandToApp" && m.parameterCount == 2 -> {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (isActive()) {
                                val capsule = chain.getArg(1)
                                if (capsule != null) {
                                    val p = currentPresetParams()
                                    invokeSetSpring(capsule, "left", p.islandToAppDamping, p.islandToAppStiffness)
                                    invokeSetSpring(capsule, "right", p.islandToAppDamping, p.islandToAppStiffness)
                                    invokeSetSpring(capsule, "top", p.islandToAppDamping, p.islandToAppStiffness * 0.92f)
                                    invokeSetSpring(capsule, "bottom", (p.islandToAppDamping - 0.05f).coerceAtLeast(0.75f), p.islandToAppStiffness * 0.92f)
                                }
                            }
                            res
                        }
                    hooked++
                }
            }
        }

        if (hooked > 0) {
            module.log(Log.INFO, TAG, "Hooked IslandAnimConfigsCommon ($hooked methods, no-blur spring physics)")
        }
    }

    /**
     * Backports OriginOS 7's exact spring physics parameters onto OriginOS 6's `CapsuleSpringProperty`
     * for all transitions OS 6 omitted (`0->2`, `2->0`, `0->4`, `4->0`, `2->2` width morph) + smooths
     * base stiffness/damping according to the user's selected preset. Zero blur / RenderEffect.
     */
    private fun applyOs7MainSpring(
        prop: Any,
        capsule: Any,
        oldState: Int,
        newState: Int,
        prevState: Int,
    ) {
        val p = currentPresetParams()
        val baseDamp = if (newState == 0) p.collapseDamping else p.morphDamping
        val baseStiff = if (newState == 0) p.collapseStiffness else p.morphStiffness
        invokeSetSpring(capsule, "left", baseDamp, baseStiff)
        invokeSetSpring(capsule, "right", baseDamp, baseStiff)
        invokeSetSpring(capsule, "top", baseDamp, baseStiff)
        invokeSetSpring(capsule, "bottom", baseDamp, baseStiff)
        invokeSetSpring(capsule, "x", p.morphDamping, baseStiff)

        // Note: DynamicCapsule.applySpring() hook already applies `speedFactor` & `bounceFactor`
        // to all non-zero `duration*` / `bounce*` fields, so we provide clean stock OS 7 baseline
        // durations/bounces here for states OS 6 omitted (`0->2`, `2->0`, `0->4`, `4->0`, `3->4`,
        // `2->2`, `3->3`) to avoid double-scaling!
        when {
            // Single Island Appear (0 -> 2): OS 7 kinetic bloom
            oldState == 0 && newState == 2 -> {
                setFloat(prop, "velocityLeft", 120.0f)
                setFloat(prop, "durationLeft1", 0.56f)
                setFloat(prop, "bounceLeft1", 0.34f)
                setFloat(prop, "velocityRight", 120.0f)
                setFloat(prop, "durationRight1", 0.56f)
                setFloat(prop, "bounceRight1", 0.34f)
                setFloat(prop, "velocityTop", 0.0f)
                setFloat(prop, "durationTop1", 0.25f)
                setFloat(prop, "bounceTop1", 0.0f)
                setFloat(prop, "velocityBottom", 0.0f)
                setFloat(prop, "durationBottom1", 0.25f)
                setFloat(prop, "bounceBottom1", 0.0f)
            }

            // Single Island Disappear (2 -> 0): OS 7 clean retraction
            oldState == 2 && newState == 0 -> {
                setFloat(prop, "velocityLeft", 0.0f)
                setFloat(prop, "durationLeft1", 0.44f)
                setFloat(prop, "bounceLeft1", 0.0f)
                setFloat(prop, "velocityRight", 0.0f)
                setFloat(prop, "durationRight1", 0.44f)
                setFloat(prop, "bounceRight1", 0.0f)
                setFloat(prop, "velocityTop", 0.0f)
                setFloat(prop, "durationTop1", 0.32f)
                setFloat(prop, "bounceTop1", 0.0f)
                setFloat(prop, "velocityBottom", 0.0f)
                setFloat(prop, "durationBottom1", 0.32f)
                setFloat(prop, "bounceBottom1", 0.0f)
            }

            // Big Card Appear directly (0 -> 4): OS 7 silky card expansion
            oldState == 0 && newState == 4 -> {
                setFloat(prop, "velocityLeft", 120.0f)
                setFloat(prop, "durationLeft1", 0.56f)
                setFloat(prop, "bounceLeft1", 0.34f)
                setFloat(prop, "velocityRight", 120.0f)
                setFloat(prop, "durationRight1", 0.56f)
                setFloat(prop, "bounceRight1", 0.34f)
                setFloat(prop, "velocityTop", 120.0f)
                setFloat(prop, "durationTop1", 0.56f)
                setFloat(prop, "bounceTop1", 0.34f)
                setFloat(prop, "velocityBottom", 120.0f)
                setFloat(prop, "durationBottom1", 0.56f)
                setFloat(prop, "bounceBottom1", 0.34f)
            }

            // Big Card Disappear (4 -> 0): OS 7 crisp close
            oldState == 4 && newState == 0 -> {
                setFloat(prop, "velocityLeft", 0.0f)
                setFloat(prop, "durationLeft1", 0.44f)
                setFloat(prop, "bounceLeft1", 0.0f)
                setFloat(prop, "velocityRight", 0.0f)
                setFloat(prop, "durationRight1", 0.44f)
                setFloat(prop, "bounceRight1", 0.0f)
                setFloat(prop, "velocityTop", 0.0f)
                setFloat(prop, "durationTop1", 0.44f)
                setFloat(prop, "bounceTop1", 0.0f)
                setFloat(prop, "velocityBottom", 0.0f)
                setFloat(prop, "durationBottom1", 0.44f)
                setFloat(prop, "bounceBottom1", 0.0f)
            }

            // Dual-Cap -> Big Card Expand (3 -> 4): OS 6 omitted duration/bounce here!
            oldState == 3 && newState == 4 -> {
                setFloat(prop, "durationLeft1", 0.56f)
                setFloat(prop, "bounceLeft1", 0.30f)
                setFloat(prop, "durationRight1", 0.56f)
                setFloat(prop, "bounceRight1", 0.30f)
                setFloat(prop, "durationBottom1", 0.56f)
                setFloat(prop, "bounceBottom1", 0.30f)
            }

            // Single Island width update (2 -> 2) or Dual-Cap swap (3 -> 3)
            (oldState == 2 && newState == 2) || (oldState == 3 && newState == 3) -> {
                val curDur = getFloat(prop, "durationLeft1")
                if (curDur <= 0f) {
                    setFloat(prop, "durationLeft1", 0.52f)
                    setFloat(prop, "bounceLeft1", 0.32f)
                    setFloat(prop, "durationRight1", 0.52f)
                    setFloat(prop, "bounceRight1", 0.32f)
                }
            }
        }
    }

    private fun applyOs5MainSpring(capsule: Any, newState: Int) {
        val p = currentPresetParams()
        val damp = if (newState == 0) p.collapseDamping else p.morphDamping
        val stiff = if (newState == 0) p.collapseStiffness else p.morphStiffness
        invokeSetSpring(capsule, "left", damp, stiff)
        invokeSetSpring(capsule, "right", damp, stiff)
        invokeSetSpring(capsule, "top", damp, stiff)
        invokeSetSpring(capsule, "bottom", damp, stiff)
    }

    private fun invokeSetSpring(capsule: Any, axis: String, damping: Float, stiffness: Float) {
        runCatching {
            val m: Method = capsule.javaClass.getMethod(
                "setSpring",
                String::class.java,
                Float::class.javaPrimitiveType,
                Float::class.javaPrimitiveType,
            )
            m.invoke(capsule, axis, damping, stiffness)
        }
    }

    private fun resolveField(cls: Class<*>, name: String): Field? {
        val key = "${cls.name}#$name"
        if (fieldCache.containsKey(key)) return fieldCache[key]
        val f = runCatching { cls.getField(name).apply { isAccessible = true } }.getOrNull()
            ?: runCatching { cls.getDeclaredField(name).apply { isAccessible = true } }.getOrNull()
        fieldCache[key] = f
        return f
    }

    private fun resolveMethod(cls: Class<*>, name: String, vararg params: Class<*>): Method? {
        val key = "${cls.name}#$name#${params.size}"
        if (methodCache.containsKey(key)) return methodCache[key]
        val m = runCatching { cls.getMethod(name, *params).apply { isAccessible = true } }.getOrNull()
            ?: runCatching { cls.getDeclaredMethod(name, *params).apply { isAccessible = true } }.getOrNull()
        methodCache[key] = m
        return m
    }

    private data class DirectSpringTuning(
        val speedFactor: Float,
        val bounceFactor: Float,
        val morphDamping: Float,
        val morphStiffness: Float,
        val subDamping: Float,
        val subStiffness: Float,
    )

    private fun currentSpringTuning(): DirectSpringTuning {
        val p = currentPresetParams()
        val presetSpeed = when (preset) {
            HookPreferences.ISLAND_SPRING_SNAPPY -> 1.55f
            HookPreferences.ISLAND_SPRING_ELASTIC -> 0.92f
            else -> 1.10f // OS 7 balanced — noticeably cleaner than stock OS 6
        }
        val presetBounce = when (preset) {
            HookPreferences.ISLAND_SPRING_SNAPPY -> 0.52f
            HookPreferences.ISLAND_SPRING_ELASTIC -> 2.10f
            else -> 1.35f // OS 7 lively bounce
        }
        val speedSlider = (springSpeedPct / 100f).coerceIn(0.60f, 1.60f)
        val bounceSlider = (springBouncePct / 100f).coerceIn(0.50f, 1.60f)
        val speedFactor = (presetSpeed * speedSlider).coerceIn(0.45f, 2.50f)
        val bounceFactor = (presetBounce * bounceSlider).coerceIn(0.20f, 3.30f)
        return DirectSpringTuning(
            speedFactor = speedFactor,
            bounceFactor = bounceFactor,
            morphDamping = p.morphDamping,
            morphStiffness = p.morphStiffness,
            subDamping = p.subDamping,
            subStiffness = p.subStiffness,
        )
    }

    private fun setFloat(obj: Any, fieldName: String, value: Float) {
        val f = resolveField(obj.javaClass, fieldName) ?: return
        runCatching { f.setFloat(obj, value) }
    }

    private fun getFloat(obj: Any, fieldName: String): Float {
        val f = resolveField(obj.javaClass, fieldName) ?: return 0f
        return runCatching { f.getFloat(obj) }.getOrDefault(0f)
    }

    private data class SpringPresetParams(
        val durScale: Float,
        val bounceScale: Float,
        val velScale: Float,
        val morphDamping: Float,
        val morphStiffness: Float,
        val collapseDamping: Float,
        val collapseStiffness: Float,
        val subDamping: Float,
        val subStiffness: Float,
        val appToIslandDamping: Float,
        val appToIslandStiffness: Float,
        val islandToAppDamping: Float,
        val islandToAppStiffness: Float,
    )

    private fun currentPresetParams(): SpringPresetParams {
        val base = when (preset) {
            HookPreferences.ISLAND_SPRING_SNAPPY -> SpringPresetParams(
                durScale = 0.62f,
                bounceScale = 0.52f,
                velScale = 1.45f,
                morphDamping = 0.88f,
                morphStiffness = 520f,
                collapseDamping = 0.95f,
                collapseStiffness = 600f,
                subDamping = 0.85f,
                subStiffness = 500f,
                appToIslandDamping = 0.86f,
                appToIslandStiffness = 460f,
                islandToAppDamping = 0.93f,
                islandToAppStiffness = 380f,
            )
            HookPreferences.ISLAND_SPRING_ELASTIC -> SpringPresetParams(
                durScale = 1.08f,
                bounceScale = 2.10f,
                velScale = 1.35f,
                morphDamping = 0.50f,
                morphStiffness = 240f,
                collapseDamping = 0.78f,
                collapseStiffness = 290f,
                subDamping = 0.46f,
                subStiffness = 230f,
                appToIslandDamping = 0.56f,
                appToIslandStiffness = 250f,
                islandToAppDamping = 0.76f,
                islandToAppStiffness = 210f,
            )
            else -> SpringPresetParams(
                // OriginOS 7 lively balanced physics (distinctly more responsive than OS 6)
                durScale = 0.90f,
                bounceScale = 1.35f,
                velScale = 1.15f,
                morphDamping = 0.66f,
                morphStiffness = 300f,
                collapseDamping = 0.88f,
                collapseStiffness = 360f,
                subDamping = 0.62f,
                subStiffness = 290f,
                appToIslandDamping = 0.72f,
                appToIslandStiffness = 310f,
                islandToAppDamping = 0.84f,
                islandToAppStiffness = 260f,
            )
        }
        val speedMul = (springSpeedPct / 100f).coerceIn(0.60f, 1.60f)
        val bounceMul = (springBouncePct / 100f).coerceIn(0.50f, 1.60f)
        val stiffMul = Math.pow(speedMul.toDouble(), 1.80).toFloat()
        val dampDelta = (1.0f - bounceMul) * 0.28f
        return SpringPresetParams(
            durScale = (base.durScale / speedMul).coerceIn(0.32f, 1.90f),
            bounceScale = (base.bounceScale * bounceMul).coerceIn(0.20f, 3.30f),
            velScale = (base.velScale * speedMul).coerceIn(0.50f, 2.20f),
            morphDamping = (base.morphDamping + dampDelta).coerceIn(0.36f, 0.96f),
            morphStiffness = (base.morphStiffness * stiffMul).coerceIn(95f, 1100f),
            collapseDamping = (base.collapseDamping + dampDelta * 0.55f).coerceIn(0.62f, 0.98f),
            collapseStiffness = (base.collapseStiffness * stiffMul).coerceIn(120f, 1150f),
            subDamping = (base.subDamping + dampDelta).coerceIn(0.36f, 0.95f),
            subStiffness = (base.subStiffness * stiffMul).coerceIn(95f, 1050f),
            appToIslandDamping = (base.appToIslandDamping + dampDelta * 0.70f).coerceIn(0.42f, 0.96f),
            appToIslandStiffness = (base.appToIslandStiffness * stiffMul).coerceIn(110f, 980f),
            islandToAppDamping = (base.islandToAppDamping + dampDelta * 0.55f).coerceIn(0.58f, 0.98f),
            islandToAppStiffness = (base.islandToAppStiffness * stiffMul).coerceIn(100f, 880f),
        )
    }

    companion object {
        private const val TAG = "OriginHooks/IslandSpring"
        private const val CLASS_ISLAND_ANIM_CONFIGS = "com.vivo.island.animation.IslandAnimConfigsCommon"
        private const val CLASS_DYNAMIC_CAPSULE = "com.vivo.island.widget.DynamicCapsule"
    }
}
