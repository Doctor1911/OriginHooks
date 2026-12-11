package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Resources
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import kotlin.math.abs

/**
 * Feature #9 (system_server side): Ported from OriginCTS v0.10.1 to Modern libxposed API 102.
 *
 * 1. Enables native ContextualSearchManagerService boot condition & syncs default provider to Google.
 * 2. Permits platform-signed com.android.systemui and com.vivo.upslide to invoke startContextualSearch.
 * 3. Hooks Home button long-press (DisplayHomeButtonHandler) -> Circle to Search.
 * 4. Hooks Power key long-press (VivoInputPolicy.startJoviVoiceByPowerKey) -> Google Assistant / Gemini.
 * 5. Handles RemotePreferences trigger requests from OriginHooks' Quick Settings Tile / Test button.
 */
class CtsFrameworkHook(
    private val module: XposedModule,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(
        FeatureRegistry.FEATURE_CIRCLE_TO_SEARCH,
    )

    @Volatile private var systemClassLoader: ClassLoader? = null
    @Volatile private var systemContext: Context? = null
    @Volatile private var savedPrevLeftBottomCorner: String? = null
    @Volatile private var lastTriggerToken: String? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader) {
        if (Build.VERSION.SDK_INT < 35) return
        systemClassLoader = classLoader

        installProviderAndBootHooks(classLoader)
        installPermissionBypass(classLoader)
        installHomeKeyHook(classLoader)
        installPowerAssistantHook(classLoader)
        mainHandler.postDelayed({ syncCornerSmallWindowOverride() }, 4_500L)
        mainHandler.postDelayed({ syncCornerSmallWindowOverride() }, 12_000L)
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi", "DiscouragedApi")
    private fun installProviderAndBootHooks(cl: ClassLoader) {
        runCatching {
            val resId = Resources.getSystem().getIdentifier(
                "config_defaultContextualSearchPackageName",
                "string",
                "android",
            )
            if (resId == 0) {
                module.log(Log.WARN, TAG, "config_defaultContextualSearchPackageName resource not found")
                return
            }

            // Deoptimize MediaProjection.setRecordingOverlay & SystemServer.startOtherServices
            runCatching {
                val mpCls = Class.forName(
                    "com.android.server.media.projection.MediaProjectionManagerService\$MediaProjection",
                    false,
                    cl,
                )
                for (m in mpCls.declaredMethods) {
                    if (m.name.contains("setRecordingOverlay")) {
                        runCatching { module.deoptimize(m) }
                    }
                }
            }
            runCatching {
                val ssCls = Class.forName("com.android.server.SystemServer", false, cl)
                for (m in ssCls.declaredMethods) {
                    if (m.name == "startOtherServices") {
                        runCatching { module.deoptimize(m) }
                    }
                }
            }

            // Sync Resources.getString(resId) -> Google package
            val getString = Resources::class.java.getDeclaredMethod("getString", Int::class.javaPrimitiveType)
            module.hook(getString)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val id = chain.getArg(0) as? Int ?: 0
                    if (id == resId && isEnabled()) {
                        return@intercept FeatureRegistry.PKG_GOOGLE_APP
                    }
                    chain.proceed()
                }

            // Enable SystemServer.deviceHasConfigString(Context, int) boot check for CTS
            runCatching {
                val ssCls = Class.forName("com.android.server.SystemServer", false, cl)
                val deviceHasConfig = ssCls.getDeclaredMethod(
                    "deviceHasConfigString",
                    Context::class.java,
                    Int::class.javaPrimitiveType,
                )
                module.hook(deviceHasConfig)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val id = chain.getArg(1) as? Int ?: 0
                        if (id == resId && isEnabled()) {
                            return@intercept true
                        }
                        chain.proceed()
                    }
            }

            // Force ContextualSearchManagerService.getContextualSearchPackageName() -> Google
            runCatching {
                val csmsCls = Class.forName(CSMS_CLASS, false, cl)
                val getPkg = csmsCls.getDeclaredMethod("getContextualSearchPackageName")
                module.hook(getPkg)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (isEnabled()) {
                            return@intercept FeatureRegistry.PKG_GOOGLE_APP
                        }
                        chain.proceed()
                    }
            }

            module.log(Log.INFO, TAG, "Installed CTS boot & provider hooks")
        }.onFailure { err ->
            module.log(Log.ERROR, TAG, "Failed to install CTS provider hooks", err)
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun installPermissionBypass(cl: ClassLoader) {
        runCatching {
            val stubCls = Class.forName("$CSMS_CLASS\$ContextualSearchManagerStub", false, cl)
            for (m in stubCls.declaredMethods) {
                if (m.name == "startContextualSearch" || m.name == "startContextualSearchAsUser") {
                    runCatching { module.deoptimize(m) }
                }
            }

            val csmsCls = Class.forName(CSMS_CLASS, false, cl)
            val enforcePerm = csmsCls.getDeclaredMethod("enforcePermission", String::class.java)
            val getContext = csmsCls.getMethod("getContext")

            module.hook(enforcePerm)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    try {
                        chain.proceed()
                    } catch (se: SecurityException) {
                        val func = chain.getArg(0) as? String
                        if (isEnabled() && func == "startContextualSearch") {
                            val allowed = runCatching {
                                val ctx = getContext.invoke(chain.thisObject) as? Context ?: return@runCatching false
                                if (systemContext == null) systemContext = ctx
                                val pm = ctx.packageManager
                                val pkgs = pm.getPackagesForUid(Binder.getCallingUid()).orEmpty()
                                pkgs.any { pkg ->
                                    (pkg == FeatureRegistry.PKG_SYSTEMUI || pkg == FeatureRegistry.PKG_VIVO_UPSLIDE) &&
                                        pm.checkSignatures("android", pkg) == PackageManager.SIGNATURE_MATCH &&
                                        (pm.getApplicationInfo(pkg, 0).flags and ApplicationInfo.FLAG_SYSTEM) != 0
                                }
                            }.getOrDefault(false)
                            if (allowed) {
                                return@intercept null
                            }
                        }
                        throw se
                    }
                }

            module.log(Log.INFO, TAG, "Installed CTS permission bridge")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "CTS permission bridge skipped", err)
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun installHomeKeyHook(cl: ClassLoader) {
        runCatching {
            val cls = Class.forName(
                "com.android.server.policy.PhoneWindowManager\$DisplayHomeButtonHandler",
                false,
                cl,
            )
            for (m in cls.declaredMethods) {
                if (m.name.contains("handleHomeButton")) {
                    runCatching { module.deoptimize(m) }
                }
            }

            val fieldDisplayId = cls.getDeclaredField("mDisplayId").apply { isAccessible = true }
            val fieldHomeConsumed = cls.getDeclaredField("mHomeConsumed").apply { isAccessible = true }
            val fieldOuter = cls.getDeclaredField("this$0").apply { isAccessible = true }
            val pwmCls = Class.forName("com.android.server.policy.PhoneWindowManager", false, cl)
            val fieldContext = pwmCls.getDeclaredField("mContext").apply { isAccessible = true }

            val longPress = cls.getDeclaredMethod("handleLongPressOnHome", KeyEvent::class.java)
            module.hook(longPress)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (isEnabled() && isGestureHoldEnabled()) {
                        val keyEvent = chain.getArg(0) as? KeyEvent
                        val handler = chain.thisObject
                        if (keyEvent != null &&
                            handler != null &&
                            keyEvent.keyCode == KeyEvent.KEYCODE_HOME &&
                            !keyEvent.isCanceled &&
                            fieldDisplayId.getInt(handler) == 0 &&
                            !fieldHomeConsumed.getBoolean(handler)
                        ) {
                            val outer = fieldOuter.get(handler)
                            val ctx = outer?.let { fieldContext.get(it) as? Context }
                            if (ctx != null && systemContext == null) systemContext = ctx
                            if (ctx != null && CtsNativeLauncher.launchFromNavigation(
                                    ctx,
                                    cl,
                                    CtsNativeLauncher.ENTRYPOINT_LONG_PRESS_HOME,
                                    delayMs = getTriggerDelayMs(),
                                ) {
                                    fieldHomeConsumed.setBoolean(handler, true)
                                }
                            ) {
                                return@intercept null
                            }
                        }
                    }
                    chain.proceed()
                }
            module.log(Log.INFO, TAG, "Installed Home key long-press CTS hook")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Home key CTS hook skipped", err)
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun installPowerAssistantHook(cl: ClassLoader) {
        runCatching {
            val policyCls = Class.forName("com.android.server.policy.VivoInputPolicy", false, cl)
            runCatching {
                val implCls = Class.forName("com.android.server.policy.VivoPhoneWindowManagerImpl", false, cl)
                val m = implCls.getDeclaredMethod("startJoviVoiceByPowerKey")
                module.deoptimize(m)
            }

            val startJovi = policyCls.getDeclaredMethod("startJoviVoiceByPowerKey")
            val fieldHandled = policyCls.getDeclaredField("mPowerKeyHandledByJovi").apply { isAccessible = true }

            module.hook(startJovi)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (isEnabled() && isPowerGeminiEnabled()) {
                        val policy = chain.thisObject
                        if (policy != null && isPowerAssistantAllowed(policy, cl) && showGoogleAssistant(cl)) {
                            fieldHandled.setBoolean(policy, true)
                            module.log(Log.INFO, TAG, "Power hold -> Google Assistant / Gemini")
                            return@intercept true
                        }
                    }
                    chain.proceed()
                }
            module.log(Log.INFO, TAG, "Installed Power key -> Gemini hook")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Power key -> Gemini hook skipped", err)
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun isPowerAssistantAllowed(policy: Any, cl: ClassLoader): Boolean = runCatching {
        val cls = policy.javaClass
        val pwm = cls.getDeclaredField("mPhoneWindowManager").apply { isAccessible = true }.get(policy)
        val setupComplete = pwm?.javaClass?.getMethod("isUserSetupComplete")?.invoke(pwm) as? Boolean ?: false
        if (!setupComplete) return@runCatching false

        val supportAiKey = cls.getDeclaredField("mIsSupportAiKey").apply { isAccessible = true }.getBoolean(policy)
        if (supportAiKey) return@runCatching false

        val inUnderWater = cls.getDeclaredField("mInUnderWaterCamera").apply { isAccessible = true }.getBoolean(policy)
        if (inUnderWater) {
            val topCam = cls.getDeclaredMethod("topActivityIsCamera").apply { isAccessible = true }
                .invoke(policy) as? Boolean ?: false
            if (topCam) return@runCatching false
        }

        val localServices = Class.forName("com.android.server.LocalServices", false, cl)
        val getService = localServices.getMethod("getService", Class::class.java)
        val nmInternal = getService.invoke(
            null,
            Class.forName("com.android.server.notification.NotificationManagerInternal", false, cl),
        ) ?: return@runCatching false
        val pmInternal = getService.invoke(
            null,
            Class.forName("android.os.PowerManagerInternal", false, cl),
        ) ?: return@runCatching false

        val isMeditation = nmInternal.javaClass.getMethod("isMeditationMode").invoke(nmInternal) as? Boolean ?: false
        val lastMode = pmInternal.javaClass.getMethod("getLastModeStatus").invoke(pmInternal) as? Int ?: 0
        !isMeditation && lastMode != 1
    }.getOrDefault(false)

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun showGoogleAssistant(cl: ClassLoader): Boolean {
        val token = Binder.clearCallingIdentity()
        return try {
            val smCls = Class.forName("android.os.ServiceManager", false, cl)
            val binder = smCls.getMethod("getService", String::class.java)
                .invoke(null, "voiceinteraction") as? IBinder ?: return false
            val stubCls = Class.forName(
                "com.android.internal.app.IVoiceInteractionManagerService\$Stub",
                false,
                cl,
            )
            val vims = stubCls.getMethod("asInterface", IBinder::class.java).invoke(null, binder) ?: return false
            val active = vims.javaClass.getMethod("getActiveServiceComponentName")
                .invoke(vims) as? ComponentName
            if (active == null || active.packageName != FeatureRegistry.PKG_GOOGLE_APP) {
                return false
            }
            val args = Bundle().apply {
                putInt("invocation_type", 6)
                putLong("invocation_time_ms", SystemClock.elapsedRealtime())
            }
            val showMethod = vims.javaClass.methods.firstOrNull {
                it.name == "showSessionForActiveService" && it.parameterCount == 5
            } ?: return false
            (showMethod.invoke(vims, args, 3, null, null, null) as? Boolean) == true
        } catch (_: Throwable) {
            false
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null || key == enabledKey || key == HookPreferences.KEY_CTS_CORNER_SWIPE) {
            mainHandler.post { syncCornerSmallWindowOverride() }
        }
        if (key != HookPreferences.KEY_CTS_TRIGGER_REQUEST) return
        val raw = runCatching {
            prefsProvider()?.getString(HookPreferences.KEY_CTS_TRIGGER_REQUEST, null)
        }.getOrNull() ?: return
        if (raw == lastTriggerToken) return
        lastTriggerToken = raw

        val sep = raw.lastIndexOf('|')
        if (sep <= 0) return
        val entrypoint = raw.substring(0, sep).toIntOrNull() ?: CtsNativeLauncher.ENTRYPOINT_LONG_PRESS_NAV_HANDLE
        val ts = raw.substring(sep + 1).toLongOrNull() ?: return
        if (abs(System.currentTimeMillis() - ts) > 10_000L) return

        val cl = systemClassLoader ?: return
        val delayMs = getTriggerDelayMs()
        if (delayMs > 0L) {
            mainHandler.postDelayed(
                { CtsNativeLauncher.startContextualSearch(cl, entrypoint, clearIdentity = true) },
                delayMs,
            )
        } else {
            mainHandler.post {
                CtsNativeLauncher.startContextualSearch(cl, entrypoint, clearIdentity = true)
            }
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun resolveSystemContext(): Context? {
        systemContext?.let { return it }
        return runCatching {
            val atCls = Class.forName("android.app.ActivityThread", false, systemClassLoader)
            val app = atCls.getMethod("currentApplication").invoke(null) as? Context
            if (app != null) {
                systemContext = app
                return@runCatching app
            }
            val currentAt = atCls.getMethod("currentActivityThread").invoke(null)
            val sysCtx = currentAt?.javaClass?.getMethod("getSystemContext")?.invoke(currentAt) as? Context
            if (sysCtx != null) systemContext = sysCtx
            sysCtx
        }.getOrNull()
    }

    /**
     * Automatically disables OriginOS's conflicting bottom-left Small Window corner gesture
     * (`navigation_gesture_left_bottom_corner_side` -> `"side_none"`) while CTS corner swipe is active,
     * and restores the previous value if the user turns CTS corner swipe off.
     */
    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun syncCornerSmallWindowOverride() {
        val ctx = resolveSystemContext() ?: return
        val wantOverride = isEnabled() && isCornerSwipeEnabled()
        val token = Binder.clearCallingIdentity()
        try {
            val cr = ctx.contentResolver
            val current = runCatching {
                Settings.Secure.getString(cr, KEY_VIVO_LEFT_BOTTOM_CORNER)
            }.getOrNull()
            if (wantOverride) {
                if (current != VALUE_CORNER_NONE) {
                    if (savedPrevLeftBottomCorner == null && !current.isNullOrEmpty()) {
                        savedPrevLeftBottomCorner = current
                    }
                    putSecureStringCurrentUser(cr, KEY_VIVO_LEFT_BOTTOM_CORNER, VALUE_CORNER_NONE)
                    module.log(
                        Log.INFO,
                        TAG,
                        "Disabled Vivo bottom-left small window gesture ($current -> $VALUE_CORNER_NONE) for CTS corner swipe",
                    )
                }
            } else {
                val prev = savedPrevLeftBottomCorner
                if (prev != null && current == VALUE_CORNER_NONE) {
                    putSecureStringCurrentUser(cr, KEY_VIVO_LEFT_BOTTOM_CORNER, prev)
                    savedPrevLeftBottomCorner = null
                    module.log(Log.INFO, TAG, "Restored Vivo bottom-left corner gesture -> $prev")
                }
            }
        } catch (err: Throwable) {
            module.log(Log.WARN, TAG, "syncCornerSmallWindowOverride failed", err)
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun putSecureStringCurrentUser(
        cr: android.content.ContentResolver,
        key: String,
        value: String,
    ) {
        val putForUser = runCatching {
            val amCls = Class.forName("android.app.ActivityManager", false, systemClassLoader)
            val userId = (amCls.getMethod("getCurrentUser").invoke(null) as? Int) ?: 0
            val m = Settings.Secure::class.java.getMethod(
                "putStringForUser",
                android.content.ContentResolver::class.java,
                String::class.java,
                String::class.java,
                Int::class.javaPrimitiveType,
            )
            m.invoke(null, cr, key, value, userId)
            true
        }.getOrDefault(false)
        if (!putForUser) {
            Settings.Secure.putString(cr, key, value)
        }
    }

    private fun getTriggerDelayMs(): Long = runCatching {
        (prefsProvider()?.getInt(HookPreferences.KEY_CTS_TRIGGER_DELAY_MS, 0) ?: 0)
            .coerceIn(0, 1000)
            .toLong()
    }.getOrDefault(0L)

    private fun isEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(enabledKey, false) == true
    }.getOrDefault(false)

    private fun isGestureHoldEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(HookPreferences.KEY_CTS_GESTURE_HOLD, true) ?: true
    }.getOrDefault(true)

    private fun isCornerSwipeEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(HookPreferences.KEY_CTS_CORNER_SWIPE, true) ?: true
    }.getOrDefault(true)

    private fun isPowerGeminiEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(HookPreferences.KEY_CTS_POWER_GEMINI, true) ?: true
    }.getOrDefault(true)

    companion object {
        private const val TAG = "OriginHooks/CtsFramework"
        private const val CSMS_CLASS =
            "com.android.server.contextualsearch.ContextualSearchManagerService"
        private const val KEY_VIVO_LEFT_BOTTOM_CORNER =
            "navigation_gesture_left_bottom_corner_side"
        private const val VALUE_CORNER_NONE = "side_none"
    }
}
