package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Android power menu (ported from ZeroXWare AospElementsHook via OriginHooks-Fork).
 *
 * Vivo's SystemUI loads its power menu from SystemUIPlugin (VivoGlobalActionImp).
 * VivoPluginCrashHelper.isDisable(ComponentName) is the switch SystemUI uses to skip a broken
 * plugin component and fall back to the stock AOSP global actions. Returning true for the power
 * menu component gives Android's own power menu.
 *
 * Safety guard (same as ZeroXWare): if SystemUI restarts twice in a row within 60 seconds while
 * the AOSP power menu is selected, the toggle is turned off automatically so a boot loop can
 * never keep SystemUI crashing.
 */
class AospPowerMenuHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_AOSP_POWER_MENU)
    private val installed = Collections.synchronizedSet(
        Collections.newSetFromMap(WeakHashMap<ClassLoader, Boolean>()),
    )
    private val mainHandler = Handler(Looper.getMainLooper())

    /** Cached for the lifetime of this SystemUI process. */
    @Volatile
    private var disabled: Boolean? = null

    @Volatile
    private var cleanedUp: Boolean = false

    @Volatile
    private var appContext: Context? = null

    fun install(classLoader: ClassLoader) {
        if (!installed.add(classLoader)) return
        val cls = runCatching { Class.forName(HELPER, false, classLoader) }.getOrNull()
        if (cls == null) {
            module.log(Log.WARN, TAG, "CLASS_MISSING $HELPER")
            return
        }
        val method = runCatching {
            cls.getDeclaredMethod("isDisable", ComponentName::class.java)
        }.getOrNull()
        if (method == null) {
            module.log(Log.WARN, TAG, "UNSUPPORTED_SIGNATURE $HELPER#isDisable(ComponentName)")
            return
        }
        runCatching {
            method.isAccessible = true
            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (cleanedUp) return@intercept chain.proceed()
                    val res = chain.proceed()
                    if (res == true) return@intercept res
                    val component = chain.getArg(0) as? ComponentName
                        ?: return@intercept res
                    if (component.className == POWER && isPowerMenuDisabled()) true else res
                }
            module.log(Log.INFO, TAG, "AOSP power menu hook installed")
        }.onFailure { module.log(Log.WARN, TAG, "INSTALL_ERROR ${it.message}") }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null || key == enabledKey) {
            disabled = null
        }
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        mainHandler.removeCallbacksAndMessages(null)
        disabled = null
        installed.clear()
        appContext = null
    }

    private fun isPowerMenuDisabled(): Boolean {
        disabled?.let { return it }
        return synchronized(this) {
            disabled?.let { return@synchronized it }
            val prefs = prefsProvider()
            val wanted = runCatching { prefs?.getBoolean(enabledKey, false) == true }.getOrDefault(false)
            var result = false
            if (wanted) {
                val local = localPrefs()
                if (local != null) {
                    val guard = runCatching { local.getInt(GUARD_KEY, 0) }.getOrDefault(0)
                    if (guard >= 2) {
                        runCatching { local.edit().putInt(GUARD_KEY, 0).apply() }
                        module.log(
                            Log.WARN,
                            TAG,
                            "GUARD: SystemUI restarted twice with AOSP power menu; restored vivo power menu",
                        )
                        result = false
                    } else {
                        val expected = guard + 1
                        runCatching { local.edit().putInt(GUARD_KEY, expected).apply() }
                        mainHandler.postDelayed({
                            if (cleanedUp) return@postDelayed
                            runCatching {
                                if (local.getInt(GUARD_KEY, 0) == expected) {
                                    local.edit().putInt(GUARD_KEY, 0).apply()
                                }
                            }
                        }, STABLE_MS)
                        module.log(Log.INFO, TAG, "AOSP power menu enabled")
                        result = true
                    }
                } else {
                    // No Context yet: fall back to an in-process counter that still protects
                    // against repeated failed activations within this SystemUI process.
                    val guard = memoryGuard.incrementAndGet()
                    if (guard >= 2) {
                        memoryGuard.set(0)
                        module.log(
                            Log.WARN,
                            TAG,
                            "GUARD(in-memory): repeated AOSP power menu activation; restored vivo power menu",
                        )
                        result = false
                    } else {
                        mainHandler.postDelayed({
                            if (!cleanedUp) memoryGuard.set(0)
                        }, STABLE_MS)
                        module.log(Log.INFO, TAG, "AOSP power menu enabled (in-memory guard)")
                        result = true
                    }
                }
            } else {
                localPrefs()?.let { local ->
                    runCatching { local.edit().putInt(GUARD_KEY, 0).apply() }
                }
            }
            disabled = result
            result
        }
    }

    private fun localPrefs(): SharedPreferences? {
        val ctx = appContext ?: resolveSystemUiContext()
        if (ctx == null) return null
        appContext = ctx
        return runCatching {
            ctx.getSharedPreferences(LOCAL_PREFS, Context.MODE_PRIVATE)
        }.getOrNull()
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun resolveSystemUiContext(): Context? {
        val at = runCatching { Class.forName("android.app.ActivityThread") }.getOrNull() ?: return null
        runCatching {
            (at.getMethod("currentApplication").invoke(null) as? Application)?.applicationContext
        }.getOrNull()?.let { return it }
        return runCatching {
            val thread = at.getMethod("currentActivityThread").invoke(null) ?: return@runCatching null
            at.getMethod("getSystemUiContext").invoke(thread) as? Context
        }.getOrNull()
    }

    companion object {
        private const val TAG = "OriginHooks/AospPowerMenu"
        private const val HELPER = "com.vivo.systemui.plugin.VivoPluginCrashHelper"
        private const val POWER = "com.vivo.systemuiplugin.systemui.statusbar.globalactions.VivoGlobalActionImp"
        private const val LOCAL_PREFS = "originhooks_aosp_power_menu"
        private const val GUARD_KEY = "aosp_power_menu_guard"
        private const val STABLE_MS = 60_000L
        private val memoryGuard = AtomicInteger(0)
    }
}
