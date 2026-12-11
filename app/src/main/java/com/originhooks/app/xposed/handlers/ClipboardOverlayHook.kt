package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.concurrent.Executor

/**
 * Feature #11 (com.android.systemui): Restores the native AOSP / Global ROM Clipboard Overlay
 * (bottom-left floating preview, EditTextActivity, Share, and sensitive-content masking).
 *
 * On OriginOS CN, all 84 com.android.systemui.clipboardoverlay.* classes and layouts remain intact
 * inside SystemUI.apk, but Vivo gutted ClipboardListener.start() into a no-op so it never registers
 * with ClipboardManager or UserTracker. Hooking start() and re-registering dynamically brings the
 * entire native feature back with instant live toggle support.
 */
class ClipboardOverlayHook(
    private val module: XposedModule,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_CLIPBOARD_OVERLAY)

    @Volatile private var listenerInstance: Any? = null
    @Volatile private var isRegistered: Boolean = false

    @Volatile private var clipboardMgrField: Field? = null
    @Volatile private var userTrackerField: Field? = null
    @Volatile private var callbackField: Field? = null
    @Volatile private var mainExecutorField: Field? = null

    private val mainHandler = Handler(Looper.getMainLooper())

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader) {
        runCatching {
            val cls = Class.forName(
                "com.android.systemui.clipboardoverlay.ClipboardListener",
                false,
                classLoader,
            )
            // OriginOS 6 (Android 16) uses mClipboardManagerForUser + UserTracker;
            // OriginOS 5 (Android 15) uses mClipboardManager directly without UserTracker.
            clipboardMgrField = runCatching {
                cls.getDeclaredField("mClipboardManagerForUser").apply { isAccessible = true }
            }.getOrNull() ?: runCatching {
                cls.getDeclaredField("mClipboardManager").apply { isAccessible = true }
            }.getOrNull() ?: throw NoSuchFieldException("mClipboardManagerForUser / mClipboardManager")

            userTrackerField = runCatching {
                cls.getDeclaredField("mUserTracker").apply { isAccessible = true }
            }.getOrNull()
            callbackField = runCatching {
                cls.getDeclaredField("mCallback").apply { isAccessible = true }
            }.getOrNull()
            mainExecutorField = runCatching {
                cls.getDeclaredField("mMainExecutor").apply { isAccessible = true }
            }.getOrNull()

            val startMethod = cls.getDeclaredMethod("start")
            module.hook(startMethod)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    listenerInstance = chain.thisObject
                    val res = chain.proceed()
                    mainHandler.post { syncRegistration() }
                    res
                }

            module.log(Log.INFO, TAG, "Hooked ClipboardListener.start()")
        }.onFailure { err ->
            module.log(Log.ERROR, TAG, "Failed to hook ClipboardListener", err)
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key != null && key != enabledKey) return
        mainHandler.post { syncRegistration() }
    }

    fun exportState(out: MutableMap<String, Any>) {
        listenerInstance?.let { out["clip_listener"] = it }
        out["clip_registered"] = isRegistered
    }

    fun restoreState(saved: Map<*, *>) {
        listenerInstance = saved["clip_listener"]
        isRegistered = saved["clip_registered"] as? Boolean ?: false
        mainHandler.post { syncRegistration() }
    }

    @Synchronized
    private fun syncRegistration() {
        val listener = listenerInstance ?: return
        val shouldEnable = isEnabled()
        if (shouldEnable == isRegistered) return

        val clipListener = listener as? ClipboardManager.OnPrimaryClipChangedListener ?: return
        val clipMgr = runCatching { clipboardMgrField?.get(listener) as? ClipboardManager }.getOrNull() ?: return
        val userTracker = runCatching { userTrackerField?.get(listener) }.getOrNull()
        val callback = runCatching { callbackField?.get(listener) }.getOrNull()
        val mainExecutor = runCatching { mainExecutorField?.get(listener) as? Executor }.getOrNull()

        if (shouldEnable) {
            runCatching {
                clipMgr.addPrimaryClipChangedListener(clipListener)
                if (userTracker != null && callback != null && mainExecutor != null) {
                    val addCb = findUserTrackerMethod(userTracker.javaClass, "addCallback", 2)
                    addCb?.invoke(userTracker, callback, mainExecutor)
                }
                isRegistered = true
                module.log(Log.INFO, TAG, "Registered native AOSP ClipboardOverlay listener")
            }.onFailure { err ->
                module.log(Log.ERROR, TAG, "Failed to register ClipboardListener", err)
            }
        } else {
            runCatching {
                clipMgr.removePrimaryClipChangedListener(clipListener)
                if (userTracker != null && callback != null) {
                    val removeCb = findUserTrackerMethod(userTracker.javaClass, "removeCallback", 1)
                    removeCb?.invoke(userTracker, callback)
                }
                isRegistered = false
                module.log(Log.INFO, TAG, "Unregistered ClipboardOverlay listener")
            }.onFailure { err ->
                module.log(Log.ERROR, TAG, "Failed to unregister ClipboardListener", err)
            }
        }
    }

    private fun findUserTrackerMethod(cls: Class<*>, name: String, paramCount: Int): Method? {
        return cls.methods.firstOrNull { it.name == name && it.parameterTypes.size == paramCount }
            ?: cls.declaredMethods.firstOrNull { it.name == name && it.parameterTypes.size == paramCount }
                ?.apply { isAccessible = true }
    }

    private fun isEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(enabledKey, false) == true
    }.getOrDefault(false)

    companion object {
        private const val TAG = "OriginHooks/Clipboard"
    }
}
