package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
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
    private val module: XposedModule,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_ISLAND_ALL_APPS)

    @Volatile private var featureEnabled: Boolean = false
    @Volatile private var springEnabled: Boolean = true
    @Volatile private var preset: String = HookPreferences.ISLAND_SPRING_OS7

    private val hookedConfigClasses: MutableSet<Class<*>> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    private val loadClassHookInstalled = AtomicBoolean(false)

    private val fieldCache = Collections.synchronizedMap(HashMap<String, Field?>())

    fun install(classLoader: ClassLoader) {
        reloadConfig()
        tryHookIn(classLoader)
        installDynamicClassLoaderHook()
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_ISLAND_OS7_SPRING ||
            key == HookPreferences.KEY_ISLAND_SPRING_PRESET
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
    }

    private fun isActive(): Boolean = featureEnabled && springEnabled

    private fun tryHookIn(cl: ClassLoader) {
        runCatching {
            val cfgCls = Class.forName(CLASS_ISLAND_ANIM_CONFIGS, false, cl)
            hookAnimConfigsClass(cfgCls)
        }
    }

    @SuppressLint("PrivateApi")
    private fun installDynamicClassLoaderHook() {
        if (!loadClassHookInstalled.compareAndSet(false, true)) return
        runCatching {
            val loadClassMethod = ClassLoader::class.java.getDeclaredMethod(
                "loadClass",
                String::class.java,
                Boolean::class.javaPrimitiveType,
            )
            loadClassMethod.isAccessible = true
            module.hook(loadClassMethod)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val res = chain.proceed()
                    if (chain.getArg(0) == CLASS_ISLAND_ANIM_CONFIGS) {
                        (res as? Class<*>)?.let { hookAnimConfigsClass(it) }
                    }
                    res
                }
        }
    }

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
                                val capsule = if (m.parameterCount == 5) chain.getArg(1) else chain.getArg(0)
                                if (capsule != null) {
                                    val p = currentPresetParams()
                                    invokeSetSpring(capsule, "x", p.subDamping, p.subStiffness)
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

        when {
            // Single Island Appear (0 -> 2): OS 7 kinetic bloom
            oldState == 0 && newState == 2 -> {
                val velW = 6.0f * p.velScale
                val durW = 0.65f * p.durScale
                val bncW = (0.30f * p.bounceScale).coerceIn(0f, 0.65f)
                val durH = 0.25f * p.durScale
                setFloat(prop, "velocityLeft", velW)
                setFloat(prop, "durationLeft1", durW)
                setFloat(prop, "bounceLeft1", bncW)
                setFloat(prop, "velocityRight", velW)
                setFloat(prop, "durationRight1", durW)
                setFloat(prop, "bounceRight1", bncW)
                setFloat(prop, "velocityTop", 0.0f)
                setFloat(prop, "durationTop1", durH)
                setFloat(prop, "bounceTop1", 0.0f)
                setFloat(prop, "velocityBottom", 0.0f)
                setFloat(prop, "durationBottom1", durH)
                setFloat(prop, "bounceBottom1", 0.0f)
            }

            // Single Island Disappear (2 -> 0): OS 7 clean retraction
            oldState == 2 && newState == 0 -> {
                val durW = 0.50f * p.durScale
                val durH = 0.35f * p.durScale
                setFloat(prop, "velocityLeft", 0.0f)
                setFloat(prop, "durationLeft1", durW)
                setFloat(prop, "bounceLeft1", 0.0f)
                setFloat(prop, "velocityRight", 0.0f)
                setFloat(prop, "durationRight1", durW)
                setFloat(prop, "bounceRight1", 0.0f)
                setFloat(prop, "velocityTop", 0.0f)
                setFloat(prop, "durationTop1", durH)
                setFloat(prop, "bounceTop1", 0.0f)
                setFloat(prop, "velocityBottom", 0.0f)
                setFloat(prop, "durationBottom1", durH)
                setFloat(prop, "bounceBottom1", 0.0f)
            }

            // Big Card Appear directly (0 -> 4): OS 7 silky card expansion
            oldState == 0 && newState == 4 -> {
                val vel = 6.0f * p.velScale
                val dur = 0.65f * p.durScale
                val bnc = (0.30f * p.bounceScale).coerceIn(0f, 0.60f)
                setFloat(prop, "velocityLeft", vel)
                setFloat(prop, "durationLeft1", dur)
                setFloat(prop, "bounceLeft1", bnc)
                setFloat(prop, "velocityRight", vel)
                setFloat(prop, "durationRight1", dur)
                setFloat(prop, "bounceRight1", bnc)
                setFloat(prop, "velocityTop", vel)
                setFloat(prop, "durationTop1", dur)
                setFloat(prop, "bounceTop1", bnc)
                setFloat(prop, "velocityBottom", vel)
                setFloat(prop, "durationBottom1", dur)
                setFloat(prop, "bounceBottom1", bnc)
            }

            // Big Card Disappear (4 -> 0): OS 7 crisp close
            oldState == 4 && newState == 0 -> {
                val dur = 0.50f * p.durScale
                setFloat(prop, "velocityLeft", 0.0f)
                setFloat(prop, "durationLeft1", dur)
                setFloat(prop, "bounceLeft1", 0.0f)
                setFloat(prop, "velocityRight", 0.0f)
                setFloat(prop, "durationRight1", dur)
                setFloat(prop, "bounceRight1", 0.0f)
                setFloat(prop, "velocityTop", 0.0f)
                setFloat(prop, "durationTop1", dur)
                setFloat(prop, "bounceTop1", 0.0f)
                setFloat(prop, "velocityBottom", 0.0f)
                setFloat(prop, "durationBottom1", dur)
                setFloat(prop, "bounceBottom1", 0.0f)
            }

            // Capsule -> Big Card Expand (2 -> 4): tune duration/bounce cleanly
            oldState == 2 && newState == 4 -> {
                val dur = 0.60f * p.durScale
                val bnc = (0.26f * p.bounceScale).coerceIn(0f, 0.55f)
                setFloat(prop, "durationLeft1", dur)
                setFloat(prop, "bounceLeft1", bnc)
                setFloat(prop, "durationRight1", dur)
                setFloat(prop, "bounceRight1", bnc)
                setFloat(prop, "durationBottom1", dur)
                setFloat(prop, "bounceBottom1", bnc)
            }

            // Single Island width update (2 -> 2): OS 7 upgrades velocity 0 -> 6.0f
            oldState == 2 && newState == 2 -> {
                val curDur = getFloat(prop, "durationLeft1")
                if (curDur > 0f) {
                    val vel = 6.0f * p.velScale
                    val dur = 0.65f * p.durScale
                    val bnc = (0.30f * p.bounceScale).coerceIn(0f, 0.60f)
                    setFloat(prop, "velocityLeft", vel)
                    setFloat(prop, "durationLeft1", dur)
                    setFloat(prop, "bounceLeft1", bnc)
                    setFloat(prop, "velocityRight", vel)
                    setFloat(prop, "durationRight1", dur)
                    setFloat(prop, "bounceRight1", bnc)
                }
            }

            // Card collapse back to Island (1 with prevState 4 -> 2)
            oldState == 1 && prevState == 4 && newState == 2 -> {
                val dur = 0.80f * p.durScale
                val bnc = (0.50f * p.bounceScale).coerceIn(0f, 0.70f)
                setFloat(prop, "durationLeft1", dur)
                setFloat(prop, "bounceLeft1", bnc)
                setFloat(prop, "durationRight1", dur)
                setFloat(prop, "bounceRight1", bnc)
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

    private fun currentPresetParams(): SpringPresetParams = when (preset) {
        HookPreferences.ISLAND_SPRING_SNAPPY -> SpringPresetParams(
            durScale = 0.74f,
            bounceScale = 0.70f,
            velScale = 1.15f,
            morphDamping = 0.84f,
            morphStiffness = 380f,
            collapseDamping = 0.94f,
            collapseStiffness = 440f,
            subDamping = 0.80f,
            subStiffness = 360f,
            appToIslandDamping = 0.84f,
            appToIslandStiffness = 340f,
            islandToAppDamping = 0.92f,
            islandToAppStiffness = 280f,
        )
        HookPreferences.ISLAND_SPRING_ELASTIC -> SpringPresetParams(
            durScale = 1.04f,
            bounceScale = 1.35f,
            velScale = 1.25f,
            morphDamping = 0.67f,
            morphStiffness = 250f,
            collapseDamping = 0.86f,
            collapseStiffness = 300f,
            subDamping = 0.64f,
            subStiffness = 240f,
            appToIslandDamping = 0.72f,
            appToIslandStiffness = 260f,
            islandToAppDamping = 0.84f,
            islandToAppStiffness = 220f,
        )
        else -> SpringPresetParams(
            // OriginOS 7 stock balanced physics
            durScale = 1.0f,
            bounceScale = 1.0f,
            velScale = 1.0f,
            morphDamping = 0.75f,
            morphStiffness = 270f,
            collapseDamping = 0.92f,
            collapseStiffness = 320f,
            subDamping = 0.70f,
            subStiffness = 260f,
            appToIslandDamping = 0.78f,
            appToIslandStiffness = 280f,
            islandToAppDamping = 0.88f,
            islandToAppStiffness = 230f,
        )
    }

    companion object {
        private const val TAG = "OriginHooks/IslandSpring"
        private const val CLASS_ISLAND_ANIM_CONFIGS = "com.vivo.island.animation.IslandAnimConfigsCommon"
    }
}
