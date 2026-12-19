package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.os.IBinder
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Method
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap

/**
 * Feature #35 (system_server, Dual OriginOS 5 + OriginOS 6, zero su):
 * Disable HDR / Ultra HDR / XDR Brightness Boost.
 *
 * Stops the screen from suddenly brightening when scrolling past HDR videos or Ultra HDR / XDR
 * photos (TikTok, Douyin, Facebook, Instagram, YouTube, Gallery, Chrome...) while keeping normal
 * manual brightness and outdoor sunlight HBM completely intact.
 *
 * Hooks both AOSP HDR listeners (HighBrightnessModeController, HdrBrightnessModifier, HdrClamper),
 * Vivo's native LCM/XDR controllers (VivoLcmBrightnessController, VivoLcmBrightnessManager,
 * AppHdrController), and dynamically catches any SurfaceControlHdrLayerInfoListener subclass.
 */
class DisableHdrBoostHook(
    private val module: XposedModule,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_DISABLE_HDR_BOOST)

    @Volatile private var enabled: Boolean = false

    private val hookedListenerClasses = ConcurrentHashMap.newKeySet<String>()
    private val trackedListeners: MutableMap<Any, IBinder> =
        Collections.synchronizedMap(WeakHashMap())
    private val trackedAppHdrControllers: MutableSet<Any> =
        Collections.newSetFromMap(Collections.synchronizedMap(WeakHashMap()))

    fun install(classLoader: ClassLoader) {
        reloadConfig()
        var hookedCount = 0

        for (className in KNOWN_HDR_LISTENER_CLASSES) {
            val cls = runCatching { classLoader.loadClass(className) }.getOrNull() ?: continue
            if (hookOnHdrInfoChangedForClass(cls)) {
                hookedCount++
            }
        }

        // Dynamic fallback: catch any additional SurfaceControlHdrLayerInfoListener subclass on OS 5/6/7
        hookBaseListenerRegister(classLoader)

        // Vivo XDR direct SurfaceFlinger triggers (AppHdrController)
        if (hookAppHdrController(classLoader)) {
            hookedCount++
        }

        module.log(
            Log.INFO,
            TAG,
            "Installed DisableHdrBoostHook in system_server (hooked=$hookedCount, enabled=$enabled)",
        )
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null || key == enabledKey) {
            val prev = enabled
            reloadConfig()
            if (!prev && enabled) {
                clearActiveHdrBoostNow()
            }
        }
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        enabled = if (prefs != null) {
            runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        } else {
            false
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookBaseListenerRegister(classLoader: ClassLoader) {
        runCatching {
            val baseCls = classLoader.loadClass("android.view.SurfaceControlHdrLayerInfoListener")
            val registerMethod = baseCls.getDeclaredMethod("register", IBinder::class.java)
            module.hook(registerMethod)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val listener = chain.thisObject
                    val token = chain.args.getOrNull(0) as? IBinder
                    if (listener != null) {
                        if (token != null) {
                            trackedListeners[listener] = token
                        }
                        hookOnHdrInfoChangedForClass(listener.javaClass)
                    }
                    chain.proceed()
                }
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Skip SurfaceControlHdrLayerInfoListener.register hook: ${err.message}")
        }
    }

    private fun hookOnHdrInfoChangedForClass(cls: Class<*>): Boolean {
        val name = cls.name
        if (!hookedListenerClasses.add(name)) {
            return false
        }
        val methods = findOnHdrInfoChangedMethods(cls)
        if (methods.isEmpty()) {
            hookedListenerClasses.remove(name)
            return false
        }

        var anyHooked = false
        for (method in methods) {
            runCatching {
                module.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val target = chain.thisObject
                        val token = chain.args.getOrNull(0) as? IBinder
                        if (target != null && token != null) {
                            trackedListeners[target] = token
                        }
                        if (!enabled) {
                            return@intercept chain.proceed()
                        }

                        // Zero out HDR layer presence & ratio -> keeps panel at exact normal SDR brightness
                        val patched = chain.args.toTypedArray()
                        if (patched.size >= 5) {
                            patched[1] = 0 // numberOfHdrLayers = 0
                            patched[2] = 0 // maxW = 0
                            patched[3] = 0 // maxH = 0
                            patched[4] = 0 // flags = 0
                        }
                        if (patched.size >= 6) {
                            patched[5] = 1.0f // maxDesiredHdrSdrRatio = 1.0f (no HDR headroom boost)
                        }
                        chain.proceed(patched)
                    }
                anyHooked = true
            }.onFailure { err ->
                module.log(Log.WARN, TAG, "Failed hooking $name.onHdrInfoChanged: ${err.message}")
            }
        }
        return anyHooked
    }

    private fun findOnHdrInfoChangedMethods(cls: Class<*>): List<Method> {
        val result = ArrayList<Method>()
        for (m in cls.declaredMethods) {
            if (m.name != "onHdrInfoChanged") continue
            val p = m.parameterTypes
            // 6-arg (Android 14/15/16): (IBinder, int, int, int, int, float)
            val is6Arg = p.size == 6 &&
                IBinder::class.java.isAssignableFrom(p[0]) &&
                p[1] == Int::class.javaPrimitiveType &&
                p[2] == Int::class.javaPrimitiveType &&
                p[3] == Int::class.javaPrimitiveType &&
                p[4] == Int::class.javaPrimitiveType &&
                p[5] == Float::class.javaPrimitiveType
            // 5-arg legacy fallback: (IBinder, int, int, int, int)
            val is5Arg = p.size == 5 &&
                IBinder::class.java.isAssignableFrom(p[0]) &&
                p[1] == Int::class.javaPrimitiveType &&
                p[2] == Int::class.javaPrimitiveType &&
                p[3] == Int::class.javaPrimitiveType &&
                p[4] == Int::class.javaPrimitiveType
            if (is6Arg || is5Arg) {
                result.add(m)
            }
        }
        return result
    }

    private fun hookAppHdrController(classLoader: ClassLoader): Boolean {
        val cls = runCatching {
            classLoader.loadClass("com.android.server.display.color.AppHdrController")
        }.getOrNull() ?: return false

        var anyHooked = false

        // 1. onHdrInfoChanged on AppHdrController itself
        if (hookOnHdrInfoChangedForClass(cls)) {
            anyHooked = true
        }

        // 2. setXdrEnabled(boolean) -> force false when enabled
        runCatching {
            val m = cls.getDeclaredMethod("setXdrEnabled", Boolean::class.javaPrimitiveType)
            module.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    chain.thisObject?.let { trackedAppHdrControllers.add(it) }
                    if (enabled && chain.args.getOrNull(0) == true) {
                        val patched = chain.args.toTypedArray()
                        patched[0] = false
                        return@intercept chain.proceed(patched)
                    }
                    chain.proceed()
                }
            anyHooked = true
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Skip AppHdrController.setXdrEnabled hook: ${err.message}")
        }

        // 3. setVideoBrightenMultiple(float) -> force 1.0f when enabled
        runCatching {
            val m = cls.getDeclaredMethod("setVideoBrightenMultiple", Float::class.javaPrimitiveType)
            module.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    chain.thisObject?.let { trackedAppHdrControllers.add(it) }
                    val mult = chain.args.getOrNull(0) as? Float ?: 1.0f
                    if (enabled && mult > 1.0f) {
                        val patched = chain.args.toTypedArray()
                        patched[0] = 1.0f
                        return@intercept chain.proceed(patched)
                    }
                    chain.proceed()
                }
            anyHooked = true
        }

        return anyHooked
    }

    /**
     * Immediately drops any currently active HDR/XDR brightness boost when the user toggles
     * this feature ON while an HDR photo or video is already visible on screen.
     */
    private fun clearActiveHdrBoostNow() {
        val snapshot = synchronized(trackedListeners) { trackedListeners.entries.toList() }
        for ((listener, token) in snapshot) {
            runCatching {
                val methods = findOnHdrInfoChangedMethods(listener.javaClass)
                for (m in methods) {
                    m.isAccessible = true
                    if (m.parameterTypes.size == 6) {
                        m.invoke(listener, token, 0, 0, 0, 0, 1.0f)
                    } else if (m.parameterTypes.size == 5) {
                        m.invoke(listener, token, 0, 0, 0, 0)
                    }
                }
            }
        }
        val controllers = synchronized(trackedAppHdrControllers) { trackedAppHdrControllers.toList() }
        for (ctrl in controllers) {
            runCatching {
                val m = ctrl.javaClass.getDeclaredMethod("setXdrEnabled", Boolean::class.javaPrimitiveType)
                m.isAccessible = true
                m.invoke(ctrl, false)
            }
            runCatching {
                val m = ctrl.javaClass.getDeclaredMethod("setVideoBrightenMultiple", Float::class.javaPrimitiveType)
                m.isAccessible = true
                m.invoke(ctrl, 1.0f)
            }
        }
    }

    companion object {
        private const val TAG = "OriginHooks/DisableHdrBoost"

        private val KNOWN_HDR_LISTENER_CLASSES = listOf(
            // AOSP Android 14 / 15 / 16
            "com.android.server.display.HighBrightnessModeController\$HdrListener",
            "com.android.server.display.brightness.clamper.HdrBrightnessModifier\$1",
            "com.android.server.display.brightness.clamper.HdrClamper\$HdrLayerInfoListener",
            // Vivo OriginOS 5 & 6 LCM / XDR controllers
            "com.android.server.display.brightness.VivoLcmBrightnessController\$HdrListener",
            "com.android.server.display.brightness.VivoLcmBrightnessManager\$HdrListener",
            "com.android.server.display.brightness.VivoLcdHdrBrightness\$HdrListener",
        )
    }
}
