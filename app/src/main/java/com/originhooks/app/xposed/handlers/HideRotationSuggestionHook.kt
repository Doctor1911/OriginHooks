package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.os.Binder
import android.provider.Settings
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field

/**
 * Hides or restores Android/OriginOS's floating rotate-screen suggestion button
 * (`FloatingRotationButton` in SystemUI & UpSlide) directly at the framework source
 * (`com.android.server.wm.DisplayRotation`) on both OriginOS 5 (API 35) and OriginOS 6 (API 36).
 *
 * Works across both 3-button navigation (`com.android.systemui`) and full-screen gestures
 * (`com.vivo.upslide`), with live toggle via `Settings.Secure.show_rotation_suggestions`.
 */
class HideRotationSuggestionHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_HIDE_ROTATION_SUGGESTION)

    @Volatile private var enabled: Boolean = false
    @Volatile private var appliedHide: Boolean = false
    @Volatile private var showSuggestionsField: Field? = null
    @Volatile private var contextField: Field? = null
    @Volatile private var displayRotationRef: Any? = null

    @SuppressLint("PrivateApi")
    fun install(cl: ClassLoader) {
        reloadConfig()
        runCatching {
            val drCls = Class.forName("com.android.server.wm.DisplayRotation", false, cl)
            showSuggestionsField = runCatching {
                drCls.getDeclaredField("mShowRotationSuggestions").apply { isAccessible = true }
            }.getOrNull()
            contextField = runCatching {
                drCls.getDeclaredField("mContext").apply { isAccessible = true }
            }.getOrNull()

            var hooked = 0
            for (m in drCls.declaredMethods) {
                when {
                    m.name == "sendProposedRotationChangeToStatusBarInternal" &&
                        m.parameterCount == 2 &&
                        m.parameterTypes[0] == Int::class.javaPrimitiveType &&
                        m.parameterTypes[1] == Boolean::class.javaPrimitiveType -> {
                        m.isAccessible = true
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (displayRotationRef == null) displayRotationRef = chain.thisObject
                                if (enabled) {
                                    return@intercept null
                                }
                                chain.proceed()
                            }
                        hooked++
                    }

                    m.name == "dispatchProposedRotation" &&
                        m.parameterCount == 1 &&
                        m.parameterTypes[0] == Int::class.javaPrimitiveType -> {
                        m.isAccessible = true
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (displayRotationRef == null) displayRotationRef = chain.thisObject
                                if (enabled) {
                                    return@intercept null
                                }
                                chain.proceed()
                            }
                        hooked++
                    }

                    m.name == "updateSettings" && m.parameterCount == 0 -> {
                        m.isAccessible = true
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (displayRotationRef == null) displayRotationRef = chain.thisObject
                                val res = chain.proceed()
                                if (enabled) {
                                    runCatching { showSuggestionsField?.setInt(chain.thisObject, 0) }
                                }
                                res
                            }
                        hooked++
                    }
                }
            }
            if (enabled) {
                syncSetting(hide = true)
            }
            module.log(Log.INFO, TAG, "Hooked DisplayRotation ($hooked methods, enabled=$enabled)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Failed to hook DisplayRotation: ${err.message}")
        }
    }

    fun cleanupForHotReload() {
        enabled = false
        showSuggestionsField = null
        contextField = null
        displayRotationRef = null
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key != null && key != enabledKey) return
        val wasEnabled = enabled
        reloadConfig()
        if (enabled) {
            syncSetting(hide = true)
        } else if (wasEnabled || appliedHide) {
            syncSetting(hide = false)
        }
    }

    private fun reloadConfig() {
        val prefs = runCatching { prefsProvider() }.getOrNull() ?: return
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
    }

    @SuppressLint("PrivateApi")
    private fun syncSetting(hide: Boolean) {
        val dr = displayRotationRef
        val ctx = runCatching {
            (dr?.let { contextField?.get(it) as? Context }) ?: run {
                val at = Class.forName("android.app.ActivityThread")
                val cur = at.getMethod("currentActivityThread").invoke(null)
                at.getMethod("getSystemContext").invoke(cur) as? Context
            }
        }.getOrNull() ?: return

        val desired = if (hide) 0 else 1
        appliedHide = hide
        val token = Binder.clearCallingIdentity()
        try {
            Settings.Secure.putInt(ctx.contentResolver, "show_rotation_suggestions", desired)
            if (dr != null) {
                runCatching { showSuggestionsField?.setInt(dr, desired) }
            }
        } catch (err: Throwable) {
            module.log(Log.WARN, TAG, "Failed to update show_rotation_suggestions=$desired: ${err.message}")
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    companion object {
        private const val TAG = "OriginHooks/HideRotSuggest"
    }
}
