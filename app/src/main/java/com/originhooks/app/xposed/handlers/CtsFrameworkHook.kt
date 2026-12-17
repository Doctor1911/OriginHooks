package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.PixelFormat
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SurfaceControl
import android.view.ViewConfiguration
import android.view.WindowManager
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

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
    @Volatile private var wmsInstance: Any? = null
    @Volatile private var pointerEventListenerProxy: Any? = null
    @Volatile private var pointerListenerRegistered: Boolean = false
    @Volatile private var googleLiveProjectionActive: Boolean = false
    @Volatile private var windowAttrsField: Field? = null
    @Volatile private var windowSurfaceControlField: Field? = null
    @Volatile private var windowOwningPackageMethod: Method? = null
    @Volatile private var windowSetSkipScreenshotMethod: Method? = null
    @Volatile private var txSetSkipScreenshotMethod: Method? = null
    private val trackedGoogleOverlays: MutableMap<Any, Boolean> =
        Collections.synchronizedMap(WeakHashMap())
    private val cornerDetector = CornerSwipeDetector()
    private val mainHandler = Handler(Looper.getMainLooper())

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader) {
        if (Build.VERSION.SDK_INT < 35) return
        systemClassLoader = classLoader

        installProviderAndBootHooks(classLoader)
        installPermissionBypass(classLoader)
        installLiveTranslateProjectionFix(classLoader)
        installOverlayOpacityTrustedHook(classLoader)
        installHomeKeyHook(classLoader)
        installPowerAssistantHook(classLoader)
        mainHandler.postDelayed({
            syncCornerSmallWindowOverride()
            ensureCornerPointerListenerRegistered()
        }, 4_500L)
        mainHandler.postDelayed({
            syncCornerSmallWindowOverride()
            ensureCornerPointerListenerRegistered()
        }, 12_000L)
    }

    fun cleanupForHotReload() {
        unregisterCornerPointerListener()
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi", "DiscouragedApi")
    private fun installProviderAndBootHooks(cl: ClassLoader) {
        // SystemServer.startOtherServices + Resources.getString(int) only matter when CTS is enabled at boot.
        // Skipping them when CTS is disabled avoids global Resources.getString interception during soft-reboot.
        if (!isEnabled()) return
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

            // Deoptimize MediaProjection.setRecordingOverlay (API 36+) & SystemServer.startOtherServices
            if (Build.VERSION.SDK_INT >= 36) {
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

            // Enable SystemServer.deviceHasConfigString(Context, int) boot check for CTS.
            // On OriginOS 5 (Android 15 / API 35), Vivo's vendor resource table shifts the CTS
            // boot check resource ID to match `config_ethernet_tcp_buffers` (from OriginCTS 0.10.3).
            val os5VendorResId = if (Build.VERSION.SDK_INT == 35) {
                Resources.getSystem().getIdentifier(
                    "config_ethernet_tcp_buffers",
                    "string",
                    "android",
                )
            } else {
                0
            }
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
                        val ctxArg = chain.getArg(0) as? Context
                        val id = chain.getArg(1) as? Int ?: 0
                        val dynamicResId = runCatching {
                            ctxArg?.resources?.getIdentifier(
                                "config_defaultContextualSearchPackageName",
                                "string",
                                "android",
                            ) ?: resId
                        }.getOrDefault(resId)
                        val matchedPrimary = (dynamicResId != 0 && id == dynamicResId) || (id == resId)
                        val matchedOs5Vendor = os5VendorResId != 0 && id == os5VendorResId
                        if ((matchedPrimary || matchedOs5Vendor) && isEnabled()) {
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

    /**
     * Fixes Google Circle to Search Live Translate ("Scroll and Translate") on OriginOS 5 (Android 15)
     * and OriginOS 6 (Android 16) builds that lack Android 16 QPR1's privileged
     * `ContextualSearchManagerService.getMediaProjection` / `setRecordingOverlay`:
     *
     * 1. Auto-grants full-display MediaProjection permission to `com.google.android.googlequicksearchbox`
     *    in `MediaProjectionManagerService$BinderService.hasProjectionPermission`, skipping the
     *    repeated "Record or share screen with Google" (Single app / Entire screen) prompt.
     * 2. While Google's MediaProjection session is active, sets SurfaceFlinger `SKIP_SCREENSHOT`
     *    on Google's floating/translucent Live Translate overlay windows (and clears `isSecureLocked`
     *    on those overlay windows so they are never blacked out). This stops Google's MediaProjection
     *    from capturing its own translated overlay — eliminating the 500ms translate -> revert ->
     *    1-2s infinite flicker loop on OriginOS 5 & 6.
     */
    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun installLiveTranslateProjectionFix(cl: ClassLoader) {
        // 1. MediaProjectionManagerService hooks (identical structure on OS 5 & OS 6)
        runCatching {
            val mpmsCls = Class.forName(
                "com.android.server.media.projection.MediaProjectionManagerService",
                false,
                cl,
            )
            val binderCls = Class.forName(
                "com.android.server.media.projection.MediaProjectionManagerService\$BinderService",
                false,
                cl,
            )
            val mpCls = Class.forName(
                "com.android.server.media.projection.MediaProjectionManagerService\$MediaProjection",
                false,
                cl,
            )
            val pkgField = mpCls.getDeclaredField("packageName").apply { isAccessible = true }

            // Auto-grant full-display MediaProjection for Google Live Translate (skips consent popup)
            runCatching {
                val hasPerm = binderCls.getDeclaredMethod(
                    "hasProjectionPermission",
                    Int::class.javaPrimitiveType,
                    String::class.java,
                )
                module.hook(hasPerm)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val pkg = chain.getArg(1) as? String
                        if (pkg == FeatureRegistry.PKG_GOOGLE_APP && isEnabled() && isLiveTranslateEnabled()) {
                            return@intercept true
                        }
                        chain.proceed()
                    }
            }

            // Track active Google MediaProjection lifecycle (OS 5: stopProjectionLocked(MP), OS 6: stopProjectionLocked(MP, int))
            mpmsCls.declaredMethods
                .filter { it.name == "startProjectionLocked" && it.parameterCount >= 1 }
                .forEach { method ->
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val proj = chain.args.getOrNull(0)
                            val pkg = runCatching { proj?.let { pkgField.get(it) as? String } }.getOrNull()
                            if (pkg == FeatureRegistry.PKG_GOOGLE_APP && isEnabled() && isLiveTranslateEnabled()) {
                                googleLiveProjectionActive = true
                                applySkipScreenshotToTrackedGoogleOverlays(true)
                                module.log(Log.INFO, TAG, "Google Live Translate projection started -> SKIP_SCREENSHOT active")
                            }
                            chain.proceed()
                        }
                }

            mpmsCls.declaredMethods
                .filter { it.name == "stopProjectionLocked" && it.parameterCount >= 1 }
                .forEach { method ->
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val proj = chain.args.getOrNull(0)
                            val pkg = runCatching { proj?.let { pkgField.get(it) as? String } }.getOrNull()
                            val res = chain.proceed()
                            if (pkg == FeatureRegistry.PKG_GOOGLE_APP && googleLiveProjectionActive) {
                                googleLiveProjectionActive = false
                                applySkipScreenshotToTrackedGoogleOverlays(false)
                                module.log(Log.INFO, TAG, "Google Live Translate projection stopped -> SKIP_SCREENSHOT cleared")
                            }
                            res
                        }
                }

            module.log(Log.INFO, TAG, "Installed Live Translate MediaProjection hooks")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Live Translate MediaProjection hooks skipped", err)
        }

        // 2. WindowState & WindowManagerService hooks to exclude Google's translation overlay from MediaProjection
        runCatching {
            val wsCls = Class.forName("com.android.server.wm.WindowState", false, cl)
            windowAttrsField = findFieldInHierarchy(wsCls, "mAttrs")
            windowSurfaceControlField = findFieldInHierarchy(wsCls, "mSurfaceControl")
            windowOwningPackageMethod = runCatching {
                wsCls.getDeclaredMethod("getOwningPackage").apply { isAccessible = true }
            }.getOrNull()
            windowSetSkipScreenshotMethod = runCatching {
                wsCls.getDeclaredMethod("setSkipScreenshot", Boolean::class.javaPrimitiveType)
                    .apply { isAccessible = true }
            }.getOrNull()
            txSetSkipScreenshotMethod = runCatching {
                SurfaceControl.Transaction::class.java.getDeclaredMethod(
                    "setSkipScreenshot",
                    SurfaceControl::class.java,
                    Boolean::class.javaPrimitiveType,
                ).apply { isAccessible = true }
            }.getOrNull()

            // Mark Google overlay windows on initial SurfaceControl creation (zero first-frame leak)
            wsCls.declaredMethods
                .filter { it.name == "setInitialSurfaceControlProperties" && it.parameterCount == 1 }
                .forEach { method ->
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            val win = chain.thisObject
                            if (win != null && isEnabled() && isLiveTranslateEnabled() && isGoogleOverlayWindow(win)) {
                                trackedGoogleOverlays[win] = googleLiveProjectionActive
                                if (googleLiveProjectionActive) {
                                    invokeWindowSetSkipScreenshot(win, true)
                                }
                            }
                            res
                        }
                }

            // Prevent Vivo relayout/vivoFLags from clearing SKIP_SCREENSHOT while Live Translate is active
            windowSetSkipScreenshotMethod?.let { setSkipM ->
                module.hook(setSkipM)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val win = chain.thisObject
                        val skip = chain.args.getOrNull(0) as? Boolean ?: false
                        if (!skip && win != null && googleLiveProjectionActive &&
                            isEnabled() && isLiveTranslateEnabled() && isGoogleOverlayWindow(win)
                        ) {
                            trackedGoogleOverlays[win] = true
                            return@intercept chain.proceed(arrayOf(true))
                        }
                        chain.proceed()
                    }
            }

            // Catch already-created Google overlay windows becoming visible during Live Translate
            runCatching {
                val wmsCls = Class.forName("com.android.server.wm.WindowManagerService", false, cl)
                wmsCls.declaredMethods
                    .filter { it.name == "onWindowVisible" && it.parameterCount == 1 }
                    .forEach { method ->
                        method.isAccessible = true
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val res = chain.proceed()
                                val win = chain.args.getOrNull(0)
                                if (win != null && isEnabled() && isLiveTranslateEnabled() && isGoogleOverlayWindow(win)) {
                                    if (googleLiveProjectionActive) {
                                        trackedGoogleOverlays[win] = true
                                        invokeWindowSetSkipScreenshot(win, true)
                                    } else if (trackedGoogleOverlays[win] == true) {
                                        trackedGoogleOverlays[win] = false
                                        invokeWindowSetSkipScreenshot(win, false)
                                    } else {
                                        trackedGoogleOverlays.putIfAbsent(win, false)
                                    }
                                }
                                res
                            }
                    }
            }

            // 2b. OriginCTS v0.10.6 CaptureExclusion: hook WindowStateAnimator.createSurfaceLocked
            //     so Google's Live Translate overlay gets SKIP_SCREENSHOT immediately on surface creation.
            runCatching {
                val wsaCls = Class.forName("com.android.server.wm.WindowStateAnimator", false, cl)
                val mWinField = findFieldInHierarchy(wsaCls, "mWin")
                if (mWinField != null) {
                    wsaCls.declaredMethods
                        .filter { it.name == "createSurfaceLocked" && it.parameterCount == 0 }
                        .forEach { method ->
                            method.isAccessible = true
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    val res = chain.proceed()
                                    val win = runCatching { mWinField.get(chain.thisObject) }.getOrNull()
                                    if (win != null && isEnabled() && isLiveTranslateEnabled() && isGoogleOverlayWindow(win)) {
                                        trackedGoogleOverlays[win] = googleLiveProjectionActive
                                        if (googleLiveProjectionActive) {
                                            invokeWindowSetSkipScreenshot(win, true)
                                        }
                                    }
                                    res
                                }
                        }
                }
            }

            module.log(Log.INFO, TAG, "Installed Live Translate overlay SKIP_SCREENSHOT hooks")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Live Translate overlay SKIP_SCREENSHOT hooks skipped", err)
        }
    }

    /**
     * OriginCTS v0.10.6 OverlayOpacityHook (system_server side, Dual OS 5 + OS 6):
     * Marks ONLY Google App's `TYPE_APPLICATION_OVERLAY` windows as trusted overlays when
     * configured opacity > 80%. This allows Live Translate text overlays to render at 100%
     * opacity with zero touch-blocking bugs WITHOUT disabling Android's global
     * `maximum_obscuring_opacity_for_touch` security check for other apps!
     */
    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun installOverlayOpacityTrustedHook(cl: ClassLoader) {
        runCatching {
            val wsCls = Class.forName("com.android.server.wm.WindowState", false, cl)
            if (windowAttrsField == null) windowAttrsField = findFieldInHierarchy(wsCls, "mAttrs")
            if (windowOwningPackageMethod == null) {
                windowOwningPackageMethod = runCatching {
                    wsCls.getDeclaredMethod("getOwningPackage").apply { isAccessible = true }
                }.getOrNull()
            }

            // Deoptimize callers that may inline isWindowTrustedOverlay / isTrustedOverlay
            val wsDeoptNames = setOf(
                "setInitialSurfaceControlProperties",
                "updateTrustedOverlay",
                "prepareSurfaces",
                "makeSurface",
                "getInputConfig",
                "fillInputWindowInfo",
            )
            for (m in wsCls.declaredMethods) {
                if (m.name in wsDeoptNames) {
                    runCatching { module.deoptimize(m) }
                }
            }
            runCatching {
                val imCls = Class.forName("com.android.server.wm.InputMonitor", false, cl)
                for (m in imCls.declaredMethods) {
                    if (m.name == "populateInputWindowHandle") {
                        runCatching { module.deoptimize(m) }
                    }
                }
            }

            var hooked = 0
            for (m in wsCls.declaredMethods) {
                if ((m.name == "isWindowTrustedOverlay" || m.name == "isTrustedOverlay") &&
                    m.parameterCount == 0 &&
                    m.returnType == Boolean::class.javaPrimitiveType
                ) {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val win = chain.thisObject
                            if (win != null && isEnabled() && isLiveTranslateEnabled() &&
                                getOverlayOpacityPercent() > 80 && isGoogleAppOverlayType(win)
                            ) {
                                return@intercept true
                            }
                            chain.proceed()
                        }
                    hooked++
                }
            }
            module.log(Log.INFO, TAG, "Installed CTS OverlayOpacity trusted-overlay hooks ($hooked)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "CTS OverlayOpacity trusted-overlay hooks skipped: ${err.message}")
        }
    }

    private fun isGoogleAppOverlayType(win: Any): Boolean = runCatching {
        val attrs = windowAttrsField?.get(win) as? WindowManager.LayoutParams ?: return@runCatching false
        if (attrs.type != WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY) return@runCatching false
        val pkg = (windowOwningPackageMethod?.invoke(win) as? String) ?: attrs.packageName
        pkg == FeatureRegistry.PKG_GOOGLE_APP
    }.getOrDefault(false)

    private fun isGoogleOverlayWindow(win: Any): Boolean = runCatching {
        val attrs = windowAttrsField?.get(win) as? WindowManager.LayoutParams ?: return@runCatching false
        val pkg = (windowOwningPackageMethod?.invoke(win) as? String) ?: attrs.packageName
        if (pkg != FeatureRegistry.PKG_GOOGLE_APP) return@runCatching false
        if (attrs.type >= 1000) return@runCatching true
        if ((attrs.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) != 0) return@runCatching true
        if ((attrs.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) != 0) return@runCatching true
        if (attrs.format == PixelFormat.TRANSLUCENT || attrs.format == PixelFormat.TRANSPARENT) return@runCatching true
        false
    }.getOrDefault(false)

    private fun invokeWindowSetSkipScreenshot(win: Any, skip: Boolean) {
        runCatching {
            windowSetSkipScreenshotMethod?.invoke(win, skip)
        }
    }

    private fun applySkipScreenshotToTrackedGoogleOverlays(skip: Boolean) {
        val txMethod = txSetSkipScreenshotMethod ?: return
        val scField = windowSurfaceControlField ?: return
        val snapshot = synchronized(trackedGoogleOverlays) {
            trackedGoogleOverlays.entries.map { it.key to it.value }
        }
        if (snapshot.isEmpty()) return

        val tx = SurfaceControl.Transaction()
        var appliedAny = false
        try {
            for ((win, wasForced) in snapshot) {
                if (!skip && !wasForced) continue
                val sc = runCatching { scField.get(win) as? SurfaceControl }.getOrNull() ?: continue
                if (!sc.isValid) continue
                runCatching {
                    txMethod.invoke(tx, sc, skip)
                    trackedGoogleOverlays[win] = skip
                    appliedAny = true
                }
            }
            if (appliedAny) {
                tx.apply()
            }
        } catch (err: Throwable) {
            module.log(Log.WARN, TAG, "applySkipScreenshotToTrackedGoogleOverlays($skip) failed", err)
        } finally {
            runCatching { tx.close() }
        }
    }

    private fun findFieldInHierarchy(cls: Class<*>, name: String): Field? {
        var cur: Class<*>? = cls
        while (cur != null) {
            val found = runCatching {
                cur.getDeclaredField(name).apply { isAccessible = true }
            }.getOrNull()
            if (found != null) return found
            cur = cur.superclass
        }
        return null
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
            val shown = (showMethod.invoke(vims, args, 3, null, null, null) as? Boolean) == true
            if (!shown && isAssistantRecoveryEnabled()) {
                // OriginCTS v0.10.6 AssistantRecovery: if OriginOS froze/killed Google's :interactor,
                // kick-start VoiceInteractionService recovery and retry once.
                runCatching {
                    val vimsLocalCls = Class.forName(
                        "com.android.server.voiceinteraction.VoiceInteractionManagerService\$LocalService",
                        false,
                        cl,
                    )
                    val lsCls = Class.forName("com.android.server.LocalServices", false, cl)
                    val localSvc = lsCls.getMethod("getService", Class::class.java)
                        .invoke(null, Class.forName("android.service.voice.VoiceInteractionManagerInternal", false, cl))
                    if (localSvc != null) {
                        val outerField = localSvc.javaClass.declaredFields.firstOrNull { it.name.startsWith("this$") }
                            ?.apply { isAccessible = true }
                        val outerVims = outerField?.get(localSvc)
                        val mServiceStub = outerVims?.javaClass?.getDeclaredField("mServiceStub")
                            ?.apply { isAccessible = true }?.get(outerVims)
                        val resetM = mServiceStub?.javaClass?.declaredMethods?.firstOrNull {
                            it.name == "initForUser" && it.parameterCount == 1
                        }?.apply { isAccessible = true }
                        val amCls = Class.forName("android.app.ActivityManager", false, cl)
                        val uid = (amCls.getMethod("getCurrentUser").invoke(null) as? Int) ?: 0
                        resetM?.invoke(mServiceStub, uid)
                        module.log(Log.INFO, TAG, "AssistantRecovery: triggered VoiceInteractionService initForUser($uid)")
                    }
                    // Retry once after recovery
                    val retried = (showMethod.invoke(vims, args, 3, null, null, null) as? Boolean) == true
                    if (retried) return true
                }
            }
            shown
        } catch (_: Throwable) {
            false
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null || key == enabledKey || key == HookPreferences.KEY_CTS_CORNER_SWIPE) {
            mainHandler.post {
                syncCornerSmallWindowOverride()
                ensureCornerPointerListenerRegistered()
            }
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

    private fun isLiveTranslateEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(HookPreferences.KEY_CTS_LIVE_TRANSLATE, true) ?: true
    }.getOrDefault(true)

    private fun getOverlayOpacityPercent(): Int = runCatching {
        (prefsProvider()?.getInt(HookPreferences.KEY_CTS_OVERLAY_OPACITY, 100) ?: 100).coerceIn(50, 100)
    }.getOrDefault(100)

    private fun isAssistantRecoveryEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(HookPreferences.KEY_CTS_ASSISTANT_RECOVERY, true) ?: true
    }.getOrDefault(true)

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun ensureCornerPointerListenerRegistered() {
        if (pointerListenerRegistered) return
        val cl = systemClassLoader ?: return
        runCatching {
            val smCls = Class.forName("android.os.ServiceManager", false, cl)
            val wms = smCls.getMethod("getService", String::class.java).invoke(null, "window") ?: return
            val listenerCls = Class.forName(
                "android.view.WindowManagerPolicyConstants\$PointerEventListener",
                false,
                cl,
            )
            val proxy = Proxy.newProxyInstance(cl, arrayOf(listenerCls)) { p, method, args ->
                when (method.name) {
                    "onPointerEvent" -> {
                        val evt = args?.getOrNull(0) as? MotionEvent
                        if (evt != null) {
                            cornerDetector.onPointerEvent(evt)
                        }
                        null
                    }
                    "equals" -> p === args?.getOrNull(0)
                    "hashCode" -> System.identityHashCode(p)
                    "toString" -> "OriginHooksCornerPointerListener"
                    else -> null
                }
            }
            val registerM = wms.javaClass.getMethod(
                "registerPointerEventListener",
                listenerCls,
                Int::class.javaPrimitiveType,
            )
            val token = Binder.clearCallingIdentity()
            try {
                registerM.invoke(wms, proxy, 0)
            } finally {
                Binder.restoreCallingIdentity(token)
            }
            wmsInstance = wms
            pointerEventListenerProxy = proxy
            pointerListenerRegistered = true
            module.log(Log.INFO, TAG, "Registered full-corner PointerEventListener (48dp x 48dp, 20°-70°, 36dp)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Corner PointerEventListener registration skipped: ${err.message}")
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun unregisterCornerPointerListener() {
        val wms = wmsInstance ?: return
        val proxy = pointerEventListenerProxy ?: return
        val cl = systemClassLoader ?: return
        pointerListenerRegistered = false
        pointerEventListenerProxy = null
        runCatching {
            val listenerCls = Class.forName(
                "android.view.WindowManagerPolicyConstants\$PointerEventListener",
                false,
                cl,
            )
            val unregisterM = wms.javaClass.getMethod(
                "unregisterPointerEventListener",
                listenerCls,
                Int::class.javaPrimitiveType,
            )
            val token = Binder.clearCallingIdentity()
            try {
                unregisterM.invoke(wms, proxy, 0)
            } finally {
                Binder.restoreCallingIdentity(token)
            }
        }
    }

    /**
     * Full-screen bottom-left corner swipe detector mirroring Vivo's exact Small Window
     * (`BBKLauncher2` NavigationTouchRegionHelper + SmartWindowConsumer) thresholds:
     * - Corner touch zone: 48dp x 48dp at bottom-left `(0..48dp, H-48dp..H)`
     * - Slop gate: `scaledTouchSlop`
     * - Valid diagonal angle: `20° < atan2(dy, dx) < 70°` (preserves <20° Back and >70° Home)
     * - Trigger distance: `36dp` drag (or `24dp` quick flick on ACTION_UP)
     */
    private inner class CornerSwipeDetector {
        private var tracking = false
        private var passedSlop = false
        private var triggered = false
        private var activePointerId = -1
        private var downX = 0f
        private var downY = 0f
        private var lastTriggerElapsedMs = 0L

        fun onPointerEvent(event: MotionEvent) {
            if (!isEnabled() || !isCornerSwipeEnabled()) {
                reset()
                return
            }
            val ctx = resolveSystemContext() ?: return
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    reset()
                    if (event.pointerCount != 1 || event.getToolType(0) != MotionEvent.TOOL_TYPE_FINGER) {
                        return
                    }
                    if (isKeyguardLocked(ctx)) return
                    val dm = ctx.resources.displayMetrics
                    val screenHeight = resolveFullScreenHeight(ctx, dm.heightPixels)
                    val cornerPx = CORNER_ZONE_DP * dm.density
                    val x = event.rawX
                    val y = event.rawY
                    if (x in 0f..cornerPx && y >= screenHeight - cornerPx) {
                        tracking = true
                        activePointerId = event.getPointerId(0)
                        downX = x
                        downY = y
                    }
                }

                MotionEvent.ACTION_MOVE -> {
                    if (!tracking || triggered) return
                    val idx = event.findPointerIndex(activePointerId)
                    if (idx < 0 || event.pointerCount != 1) {
                        reset()
                        return
                    }
                    val dx = event.getRawX(idx) - downX
                    val dy = downY - event.getRawY(idx)
                    val dist = hypot(dx, dy)
                    val dm = ctx.resources.displayMetrics
                    val slop = ViewConfiguration.get(ctx).scaledTouchSlop.toFloat()

                    if (!passedSlop) {
                        if (dist <= slop) return
                        passedSlop = true
                        if (!isValidCornerAngle(dx, dy)) {
                            reset()
                            return
                        }
                    }

                    val dragThresholdPx = CORNER_DRAG_THRESHOLD_DP * dm.density
                    if (dist >= dragThresholdPx && isValidCornerAngle(dx, dy)) {
                        fireCtsFromCorner(ctx, "corner_drag")
                    }
                }

                MotionEvent.ACTION_POINTER_DOWN -> {
                    if (tracking && !triggered) reset()
                }

                MotionEvent.ACTION_UP -> {
                    if (tracking && !triggered) {
                        val idx = event.findPointerIndex(activePointerId).let { if (it >= 0) it else 0 }
                        val dx = event.getRawX(idx) - downX
                        val dy = downY - event.getRawY(idx)
                        val dist = hypot(dx, dy)
                        val quickFlickPx = CORNER_FLICK_THRESHOLD_DP * ctx.resources.displayMetrics.density
                        if (dist >= quickFlickPx && isValidCornerAngle(dx, dy)) {
                            fireCtsFromCorner(ctx, "corner_flick")
                        }
                    }
                    reset()
                }

                MotionEvent.ACTION_CANCEL -> reset()
            }
        }

        private fun isValidCornerAngle(dx: Float, dy: Float): Boolean {
            if (dx <= 0f || dy <= 0f) return false
            val deg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble()))
            return deg > CORNER_MIN_ANGLE_DEG && deg < CORNER_MAX_ANGLE_DEG
        }

        private fun fireCtsFromCorner(ctx: Context, source: String) {
            val now = SystemClock.elapsedRealtime()
            if (now - lastTriggerElapsedMs < CORNER_COOLDOWN_MS) return
            lastTriggerElapsedMs = now
            triggered = true

            val cl = systemClassLoader ?: return
            val delayMs = getTriggerDelayMs()
            mainHandler.post {
                performLightHaptic(ctx)
                if (delayMs > 0L) {
                    mainHandler.postDelayed(
                        { CtsNativeLauncher.startContextualSearch(cl, CtsNativeLauncher.ENTRYPOINT_LONG_PRESS_NAV_HANDLE, clearIdentity = true) },
                        delayMs,
                    )
                } else {
                    CtsNativeLauncher.startContextualSearch(
                        cl,
                        CtsNativeLauncher.ENTRYPOINT_LONG_PRESS_NAV_HANDLE,
                        clearIdentity = true,
                    )
                }
                module.log(Log.INFO, TAG, "Triggered Circle to Search via $source (48dp corner)")
            }
        }

        private fun resolveFullScreenHeight(ctx: Context, fallback: Int): Int = runCatching {
            val wm = ctx.getSystemService(WindowManager::class.java)
            val h = wm?.maximumWindowMetrics?.bounds?.height() ?: 0
            if (h > 0) h else fallback
        }.getOrDefault(fallback)

        private fun isKeyguardLocked(ctx: Context): Boolean = runCatching {
            val km = ctx.getSystemService(KeyguardManager::class.java)
            km?.isKeyguardLocked == true
        }.getOrDefault(false)

        private fun performLightHaptic(ctx: Context) {
            runCatching {
                val vibrator = ctx.getSystemService(Vibrator::class.java) ?: return@runCatching
                vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
            }
        }

        private fun reset() {
            tracking = false
            passedSlop = false
            triggered = false
            activePointerId = -1
        }
    }

    companion object {
        private const val TAG = "OriginHooks/CtsFramework"
        private const val CSMS_CLASS =
            "com.android.server.contextualsearch.ContextualSearchManagerService"
        private const val KEY_VIVO_LEFT_BOTTOM_CORNER =
            "navigation_gesture_left_bottom_corner_side"
        private const val VALUE_CORNER_NONE = "side_none"
        // Exact Vivo Small Window (BBKLauncher2 NavigationTouchRegionHelper + SmartWindowConsumer) thresholds
        private const val CORNER_ZONE_DP = 48f
        private const val CORNER_DRAG_THRESHOLD_DP = 36f
        private const val CORNER_FLICK_THRESHOLD_DP = 24f
        private const val CORNER_MIN_ANGLE_DEG = 20.0
        private const val CORNER_MAX_ANGLE_DEG = 70.0
        private const val CORNER_COOLDOWN_MS = 450L
    }
}
