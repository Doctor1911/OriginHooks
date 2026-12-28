package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.os.Binder
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.lang.reflect.Method

/**
 * Hides or restores Android/OriginOS's floating rotate-screen suggestion button
 * (`FloatingRotationButton` in SystemUI & UpSlide) directly at the framework source
 * (`com.android.server.wm.DisplayRotation` & `StatusBarManagerService`) on
 * OriginOS 5 (API 35), OriginOS 6 (API 36), and OriginOS 7 (API 37).
 *
 * Works across both 3-button navigation (`com.android.systemui`) and full-screen gestures
 * (`com.vivo.upslide`), defeating ART AOT inlining via `OrientationListener` deoptimization
 * plus a direct `StatusBarManagerInternal.onProposedRotationChanged` hook, with live toggle
 * via `Settings.Secure.show_rotation_suggestions`.
 */
class HideRotationSuggestionHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_HIDE_ROTATION_SUGGESTION)

    @Volatile private var enabled: Boolean = false
    @Volatile private var appliedHide: Boolean = false
    @Volatile private var initialSyncDone: Boolean = false
    @Volatile private var showSuggestionsField: Field? = null
    @Volatile private var contextField: Field? = null
    @Volatile private var updateOrientationListenerMethod: Method? = null
    @Volatile private var displayRotationRef: Any? = null

    private val syncLock = Any()
    private var mainHandler: Handler? = null
    private var pendingSyncRunnable: Runnable? = null

    private fun getMainHandler(): Handler? {
        mainHandler?.let { return it }
        val looper = Looper.getMainLooper() ?: return null
        return Handler(looper).also { mainHandler = it }
    }

    @SuppressLint("PrivateApi")
    fun install(cl: ClassLoader) {
        reloadConfig()
        var hooked = 0
        runCatching {
            val drCls = Class.forName("com.android.server.wm.DisplayRotation", false, cl)
            showSuggestionsField = runCatching {
                drCls.getDeclaredField("mShowRotationSuggestions").apply { isAccessible = true }
            }.getOrNull()
            contextField = runCatching {
                drCls.getDeclaredField("mContext").apply { isAccessible = true }
            }.getOrNull()
            updateOrientationListenerMethod = runCatching {
                drCls.getDeclaredMethod("updateOrientationListener").apply { isAccessible = true }
            }.getOrNull()

            // Deoptimize OrientationListener.onProposedRotationChanged so ART AOT cannot
            // inline private sendProposedRotationChangeToStatusBarInternal or package-private
            // dispatchProposedRotation inside services.odex.
            deoptimizeOrientationListener(cl)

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
                                    val prev = runCatching {
                                        showSuggestionsField?.getInt(chain.thisObject)
                                    }.getOrNull()
                                    if (prev != 0) {
                                        runCatching { showSuggestionsField?.setInt(chain.thisObject, 0) }
                                        runCatching { updateOrientationListenerMethod?.invoke(chain.thisObject) }
                                    }
                                    if (!initialSyncDone) {
                                        if (isActivityManagerReady() && syncSetting(hide = true, quietOnFailure = true)) {
                                            initialSyncDone = true
                                        } else {
                                            scheduleInitialSyncRetry()
                                        }
                                    }
                                }
                                res
                            }
                        hooked++
                    }
                }
            }
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Failed to hook DisplayRotation: ${err.message}")
        }

        // Hook StatusBarManagerInternal.onProposedRotationChanged inside StatusBarManagerService.
        // Because this is a public interface override, ART cannot inline across the interface
        // boundary; blocking it stops BOTH SystemUI 3-button and UpSlide gesture rotation buttons.
        hooked += hookStatusBarManagerProposedRotation(cl)

        if (enabled) {
            if (isActivityManagerReady() && syncSetting(hide = true, quietOnFailure = true)) {
                initialSyncDone = true
            } else {
                scheduleInitialSyncRetry()
            }
        }
        module.log(Log.INFO, TAG, "Hooked rotation suggestion pipeline ($hooked methods, enabled=$enabled)")
    }

    @SuppressLint("PrivateApi")
    private fun deoptimizeOrientationListener(cl: ClassLoader) {
        runCatching {
            val olCls = Class.forName(
                "com.android.server.wm.DisplayRotation\$OrientationListener",
                false,
                cl,
            )
            for (m in olCls.declaredMethods) {
                if (m.name == "onProposedRotationChanged" &&
                    m.parameterCount == 1 &&
                    m.parameterTypes[0] == Int::class.javaPrimitiveType
                ) {
                    m.isAccessible = true
                    module.deoptimize(m)
                }
            }
        }.onFailure { err ->
            module.log(Log.INFO, TAG, "OrientationListener deoptimize skipped: ${err.message}")
        }
    }

    @SuppressLint("PrivateApi")
    private fun hookStatusBarManagerProposedRotation(cl: ClassLoader): Int {
        var count = 0
        runCatching {
            val sbsCls = Class.forName("com.android.server.statusbar.StatusBarManagerService", false, cl)
            val candidates = LinkedHashSet<Class<*>>()
            candidates.addAll(sbsCls.declaredClasses)
            for (i in 1..5) {
                runCatching {
                    candidates.add(Class.forName("${sbsCls.name}\$$i", false, cl))
                }
            }
            for (inner in candidates) {
                for (m in inner.declaredMethods) {
                    if (m.name != "onProposedRotationChanged") continue
                    val p = m.parameterTypes
                    val matches3 = p.size == 3 &&
                        p[0] == Int::class.javaPrimitiveType &&
                        p[1] == Int::class.javaPrimitiveType &&
                        p[2] == Boolean::class.javaPrimitiveType
                    val matches2 = p.size == 2 &&
                        p[0] == Int::class.javaPrimitiveType &&
                        p[1] == Boolean::class.javaPrimitiveType
                    if (!matches3 && !matches2) continue
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (enabled) {
                                return@intercept null
                            }
                            chain.proceed()
                        }
                    count++
                }
            }
        }.onFailure { err ->
            module.log(Log.INFO, TAG, "StatusBarManagerService rotation hook skipped: ${err.message}")
        }
        return count
    }

    private fun scheduleInitialSyncRetry(attempt: Int = 0) {
        synchronized(syncLock) {
            if (pendingSyncRunnable != null && attempt == 0) return
            val handler = getMainHandler() ?: return
            pendingSyncRunnable?.let { handler.removeCallbacks(it) }
            val r = Runnable {
                synchronized(syncLock) { pendingSyncRunnable = null }
                if (!enabled || initialSyncDone) return@Runnable
                val isFinalAttempt = attempt >= MAX_BOOT_SYNC_RETRIES
                if (isActivityManagerReady() && syncSetting(hide = true, quietOnFailure = !isFinalAttempt)) {
                    initialSyncDone = true
                } else if (!isFinalAttempt) {
                    scheduleInitialSyncRetry(attempt + 1)
                }
            }
            pendingSyncRunnable = r
            handler.postDelayed(r, BOOT_SYNC_RETRY_MS)
        }
    }

    private fun cancelPendingSync() {
        synchronized(syncLock) {
            pendingSyncRunnable?.let { mainHandler?.removeCallbacks(it) }
            pendingSyncRunnable = null
        }
    }

    fun cleanupForHotReload() {
        enabled = false
        initialSyncDone = false
        cancelPendingSync()
        mainHandler = null
        showSuggestionsField = null
        contextField = null
        updateOrientationListenerMethod = null
        displayRotationRef = null
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key != null && key != enabledKey) return
        val wasEnabled = enabled
        reloadConfig()
        if (enabled) {
            if (isActivityManagerReady() && syncSetting(hide = true)) {
                initialSyncDone = true
            } else {
                scheduleInitialSyncRetry()
            }
        } else {
            cancelPendingSync()
            if (wasEnabled || appliedHide) {
                syncSetting(hide = false)
            }
        }
    }

    private fun reloadConfig() {
        val prefs = runCatching { prefsProvider() }.getOrNull() ?: return
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
    }

    @SuppressLint("PrivateApi")
    private fun isActivityManagerReady(): Boolean = runCatching {
        Class.forName("android.app.ActivityManager")
            .getMethod("getService")
            .invoke(null) != null
    }.getOrDefault(false)

    @SuppressLint("PrivateApi")
    private fun syncSetting(hide: Boolean, quietOnFailure: Boolean = false): Boolean {
        if (!isActivityManagerReady()) return false
        val dr = displayRotationRef
        val ctx = runCatching {
            (dr?.let { contextField?.get(it) as? Context }) ?: run {
                val at = Class.forName("android.app.ActivityThread")
                val cur = at.getMethod("currentActivityThread").invoke(null)
                at.getMethod("getSystemContext").invoke(cur) as? Context
            }
        }.getOrNull() ?: return false

        val desired = if (hide) 0 else 1
        appliedHide = hide
        val token = Binder.clearCallingIdentity()
        return try {
            val current = runCatching {
                Settings.Secure.getInt(ctx.contentResolver, "show_rotation_suggestions", -1)
            }.getOrDefault(-1)
            if (current != desired) {
                Settings.Secure.putInt(ctx.contentResolver, "show_rotation_suggestions", desired)
            }
            if (dr != null) {
                runCatching { showSuggestionsField?.setInt(dr, desired) }
                runCatching { updateOrientationListenerMethod?.invoke(dr) }
            }
            true
        } catch (err: Throwable) {
            val level = if (quietOnFailure) Log.INFO else Log.WARN
            module.log(level, TAG, "Failed to update show_rotation_suggestions=$desired: ${err.message}")
            false
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    companion object {
        private const val TAG = "OriginHooks/HideRotSuggest"
        private const val BOOT_SYNC_RETRY_MS = 4_000L
        private const val MAX_BOOT_SYNC_RETRIES = 15
    }
}
