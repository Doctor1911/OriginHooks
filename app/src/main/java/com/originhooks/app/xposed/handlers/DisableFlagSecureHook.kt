package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.SharedPreferences
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.util.Collections

/**
 * Feature #16 (system + optional ScreenCapture helper in systemui/smartshot):
 * Disables Android FLAG_SECURE screenshot/screen-recording restrictions across apps
 * (incognito browsers, banking apps, Telegram secret chats, recents previews, casting)
 * and optionally blocks Android 14/15/16 screenshot & screen-recording detection callbacks.
 */
class DisableFlagSecureHook(
    private val module: XposedModule,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_DISABLE_FLAG_SECURE)

    @Volatile
    private var enabled: Boolean = false

    @Volatile
    private var blockDetection: Boolean = true

    fun installSystemServer(classLoader: ClassLoader) {
        reloadConfig()
        hookWindowStateIsSecure(classLoader)
        hookDevicePolicyScreenCapture(classLoader)
        hookSensitiveContentPackages(classLoader)
        hookScreenshotDetection(classLoader)
        hookScreenRecordingDetection(classLoader)
        hookScreenCaptureArgs(classLoader)
    }

    fun installCaptureHelper(classLoader: ClassLoader) {
        reloadConfig()
        hookScreenCaptureArgs(classLoader)
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_DISABLE_SECURE_BLOCK_DETECT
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
        blockDetection = runCatching {
            prefs.getBoolean(HookPreferences.KEY_DISABLE_SECURE_BLOCK_DETECT, true)
        }.getOrDefault(true)
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookWindowStateIsSecure(classLoader: ClassLoader) {
        runCatching {
            val wsCls = Class.forName("com.android.server.wm.WindowState", false, classLoader)
            val method = wsCls.declaredMethods.firstOrNull {
                it.name == "isSecureLocked" && it.parameterCount == 0
            }
            if (method != null) {
                method.isAccessible = true
                module.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (enabled) false else chain.proceed()
                    }
                module.log(Log.INFO, TAG, "Hooked WindowState.isSecureLocked()")
            }
        }.onFailure { err ->
            module.log(Log.ERROR, TAG, "Failed hooking WindowState.isSecureLocked()", err)
        }

        // Also hook WindowManagerService.isSecureLocked if present on OEM builds
        runCatching {
            val wmsCls = Class.forName("com.android.server.wm.WindowManagerService", false, classLoader)
            wmsCls.declaredMethods
                .filter { it.name == "isSecureLocked" || it.name == "hasSecureWindowOnScreen" }
                .forEach { method ->
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (enabled && method.returnType == Boolean::class.javaPrimitiveType) {
                                false
                            } else {
                                chain.proceed()
                            }
                        }
                }
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookDevicePolicyScreenCapture(classLoader: ClassLoader) {
        runCatching {
            val dpmCls = Class.forName(
                "com.android.server.devicepolicy.DevicePolicyManagerService",
                false,
                classLoader,
            )
            dpmCls.declaredMethods
                .filter { it.name == "getScreenCaptureDisabled" && it.returnType == Boolean::class.javaPrimitiveType }
                .forEach { method ->
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (enabled) false else chain.proceed()
                        }
                }
            module.log(Log.INFO, TAG, "Hooked DevicePolicyManagerService.getScreenCaptureDisabled")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "DevicePolicyManagerService hook skipped: ${err.message}")
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookSensitiveContentPackages(classLoader: ClassLoader) {
        runCatching {
            val cls = Class.forName(
                "com.android.server.wm.SensitiveContentPackages",
                false,
                classLoader,
            )
            cls.declaredMethods
                .filter {
                    it.name == "shouldBlockScreenCaptureForApp" &&
                        it.returnType == Boolean::class.javaPrimitiveType
                }
                .forEach { method ->
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (enabled) false else chain.proceed()
                        }
                }
            module.log(Log.INFO, TAG, "Hooked SensitiveContentPackages.shouldBlockScreenCaptureForApp")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "SensitiveContentPackages hook skipped: ${err.message}")
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookScreenshotDetection(classLoader: ClassLoader) {
        runCatching {
            val wmsCls = Class.forName("com.android.server.wm.WindowManagerService", false, classLoader)
            wmsCls.declaredMethods
                .filter { it.name == "notifyScreenshotListeners" }
                .forEach { method ->
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (enabled && blockDetection) {
                                Collections.emptyList<ComponentName>()
                            } else {
                                chain.proceed()
                            }
                        }
                }
            module.log(Log.INFO, TAG, "Hooked WindowManagerService.notifyScreenshotListeners")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "notifyScreenshotListeners hook skipped: ${err.message}")
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookScreenRecordingDetection(classLoader: ClassLoader) {
        runCatching {
            val ctrlCls = Class.forName(
                "com.android.server.wm.ScreenRecordingCallbackController",
                false,
                classLoader,
            )
            ctrlCls.declaredMethods
                .filter { it.name == "register" || it.name == "dispatchCallbacks" }
                .forEach { method ->
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (enabled && blockDetection) {
                                when (method.returnType) {
                                    Boolean::class.javaPrimitiveType -> false
                                    Int::class.javaPrimitiveType -> 0
                                    else -> null
                                }
                            } else {
                                chain.proceed()
                            }
                        }
                }
            module.log(Log.INFO, TAG, "Hooked ScreenRecordingCallbackController")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "ScreenRecordingCallbackController hook skipped: ${err.message}")
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookScreenCaptureArgs(classLoader: ClassLoader) {
        val candidateNames = listOf(
            "android.window.ScreenCapture\$CaptureArgs",
            "android.view.SurfaceControl\$CaptureArgs",
        )
        for (clsName in candidateNames) {
            runCatching {
                val cls = Class.forName(clsName, false, classLoader)
                val secureField = runCatching {
                    cls.getDeclaredField("mCaptureSecureLayers").apply { isAccessible = true }
                }.getOrNull() ?: return@runCatching
                val allowProtectedField = runCatching {
                    cls.getDeclaredField("mAllowProtected").apply { isAccessible = true }
                }.getOrNull()

                cls.declaredConstructors.forEach { ctor ->
                    ctor.isAccessible = true
                    module.hook(ctor)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (enabled) {
                                val self = chain.thisObject
                                if (self != null) {
                                    runCatching { secureField.setBoolean(self, true) }
                                    if (allowProtectedField != null) {
                                        runCatching { allowProtectedField.setBoolean(self, true) }
                                    }
                                }
                            }
                            res
                        }
                }
                module.log(Log.INFO, TAG, "Hooked $clsName constructors (mCaptureSecureLayers=true)")
            }
        }
    }

    companion object {
        private const val TAG = "OriginHooks/FlagSecure"
    }
}
