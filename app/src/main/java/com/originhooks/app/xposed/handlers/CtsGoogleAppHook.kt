package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.ContentResolver
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.hardware.input.InputManager
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.matchers.MethodMatcher
import java.lang.reflect.Constructor
import java.lang.reflect.Executable
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.zip.ZipFile

/**
 * Feature #9 (Google App side — com.google.android.googlequicksearchbox):
 * 1. Unlocks Live Translate inside Circle to Search (ported from OriginCTS v0.10.1 using DexKit).
 * 2. Optional Device Spoof to Pixel 9 Pro XL (ported from MiCTS v2.6) for regions/builds where
 *    Google App gates Circle to Search by device model.
 */
class CtsGoogleAppHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(
        FeatureRegistry.FEATURE_CIRCLE_TO_SEARCH,
    )

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(
        classLoader: ClassLoader,
        appInfo: ApplicationInfo?,
        processName: String,
    ) {
        val isInteractor = processName == "${FeatureRegistry.PKG_GOOGLE_APP}:interactor"
        if (processName != FeatureRegistry.PKG_GOOGLE_APP &&
            processName != "${FeatureRegistry.PKG_GOOGLE_APP}:search" &&
            processName != "${FeatureRegistry.PKG_GOOGLE_APP}:googleapp" &&
            !isInteractor
        ) {
            return
        }

        // 1. Optional MiCTS-style Pixel device spoof
        if (isEnabled() && isDeviceSpoofEnabled()) {
            applyPixelDeviceSpoof(classLoader)
        }

        // 1b. Experimental Ok Google / Voice Match local permission & system-app gate bypass
        installVoiceMatchUnlockHooks(classLoader)

        if (isInteractor) return

        // 2. OriginCTS-style Live Translate unlock (feature flag + DexKit capability hook)
        installLiveTranslateFeatureHook(classLoader)
        if (appInfo != null) {
            installLiveTranslateCapabilityHook(classLoader, appInfo, processName)
        }

        // 3. OriginCTS v0.10.6 OverlayOpacityHook (Google App side):
        //    Allows Live Translate overlay to render cleanly at up to 100% opacity without
        //    requiring `settings put global maximum_obscuring_opacity_for_touch 1`.
        installOverlayOpacityHook(classLoader)
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun installOverlayOpacityHook(classLoader: ClassLoader) {
        val getOpacity: () -> Float = {
            (getOverlayOpacityPercent().coerceIn(50, 100) / 100f)
        }

        // 1. InputManager.getMaximumObscuringOpacityForTouch()
        runCatching {
            val m = InputManager::class.java.getDeclaredMethod("getMaximumObscuringOpacityForTouch")
            module.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (isEnabled() && isLiveTranslateEnabled()) {
                        return@intercept getOpacity()
                    }
                    chain.proceed()
                }
        }

        // 2. android.hardware.input.InputSettings.getMaximumObscuringOpacityForTouch(Context)
        runCatching {
            val cls = Class.forName("android.hardware.input.InputSettings", false, classLoader)
            for (m in cls.declaredMethods) {
                if (m.name != "getMaximumObscuringOpacityForTouch") continue
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (isEnabled() && isLiveTranslateEnabled()) {
                            return@intercept getOpacity()
                        }
                        chain.proceed()
                    }
            }
        }

        // 3. Settings.Global.getFloat / getString / getStringForUser for maximum_obscuring_opacity_for_touch
        runCatching {
            val globalCls = Settings.Global::class.java
            for (m in globalCls.declaredMethods) {
                if (m.name == "getFloat" && m.parameterTypes.size >= 2 &&
                    m.parameterTypes[0] == ContentResolver::class.java &&
                    m.parameterTypes[1] == String::class.java
                ) {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val key = chain.getArg(1) as? String
                            if (key == KEY_MAX_OBSCURING_OPACITY && isEnabled() && isLiveTranslateEnabled()) {
                                return@intercept getOpacity()
                            }
                            chain.proceed()
                        }
                } else if ((m.name == "getString" || m.name == "getStringForUser") &&
                    m.parameterTypes.size >= 2 &&
                    m.parameterTypes[0] == ContentResolver::class.java &&
                    m.parameterTypes[1] == String::class.java
                ) {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val key = chain.getArg(1) as? String
                            if (key == KEY_MAX_OBSCURING_OPACITY && isEnabled() && isLiveTranslateEnabled()) {
                                return@intercept getOpacity().toString()
                            }
                            chain.proceed()
                        }
                }
            }
        }

        // 4. WindowManagerGlobal.addView / updateViewLayout -> apply configured alpha on TYPE_APPLICATION_OVERLAY
        runCatching {
            val wmgCls = Class.forName("android.view.WindowManagerGlobal", false, classLoader)
            for (m in wmgCls.declaredMethods) {
                if (m.name != "addView" && m.name != "updateViewLayout") continue
                val lpIdx = m.parameterTypes.indexOfFirst { it == ViewGroup.LayoutParams::class.java }
                if (lpIdx < 0) continue
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (isEnabled() && isLiveTranslateEnabled()) {
                            val lp = chain.getArg(lpIdx) as? WindowManager.LayoutParams
                            if (lp != null && lp.type == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY) {
                                lp.alpha = getOpacity()
                            }
                        }
                        chain.proceed()
                    }
            }
        }

        module.log(Log.INFO, TAG, "Installed CTS OverlayOpacityHook in Google App")
    }

    private fun applyPixelDeviceSpoof(classLoader: ClassLoader) {
        runCatching {
            val buildCls = classLoader.loadClass("android.os.Build")
            setStaticField(buildCls, "MANUFACTURER", SPOOF_MANUFACTURER)
            setStaticField(buildCls, "BRAND", SPOOF_BRAND)
            setStaticField(buildCls, "MODEL", SPOOF_MODEL)
            setStaticField(buildCls, "DEVICE", SPOOF_DEVICE)
            module.log(Log.INFO, TAG, "Applied Pixel device spoof in Google App ($SPOOF_MODEL)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Device spoof skipped", err)
        }
    }

    private fun setStaticField(cls: Class<*>, fieldName: String, value: String) {
        val f = cls.getDeclaredField(fieldName)
        f.isAccessible = true
        f.set(null, value)
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun installLiveTranslateFeatureHook(classLoader: ClassLoader) {
        runCatching {
            val apmCls = Class.forName("android.app.ApplicationPackageManager", false, classLoader)

            val m1 = apmCls.getDeclaredMethod("hasSystemFeature", String::class.java)
            module.hook(m1)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val feat = chain.getArg(0) as? String
                    if (feat == FEATURE_LIVE_TRANSLATE && isEnabled() && isLiveTranslateEnabled()) {
                        return@intercept true
                    }
                    chain.proceed()
                }

            val m2 = apmCls.getDeclaredMethod(
                "hasSystemFeature",
                String::class.java,
                Int::class.javaPrimitiveType,
            )
            module.hook(m2)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val feat = chain.getArg(0) as? String
                    if (feat == FEATURE_LIVE_TRANSLATE && isEnabled() && isLiveTranslateEnabled()) {
                        return@intercept true
                    }
                    chain.proceed()
                }

            module.log(Log.INFO, TAG, "Hooked ApplicationPackageManager.hasSystemFeature for Live Translate")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Live Translate feature hook skipped", err)
        }
    }

    private fun installLiveTranslateCapabilityHook(
        classLoader: ClassLoader,
        appInfo: ApplicationInfo,
        processName: String,
    ) {
        runCatching {
            System.loadLibrary("dexkit")
            val apkPaths = buildList {
                appInfo.sourceDir?.let { add(it) }
                appInfo.splitSourceDirs?.let { addAll(it) }
            }

            val candidates = LinkedHashSet<Class<*>>()
            val toDeoptimize = LinkedHashSet<Executable>()

            for (path in apkPaths) {
                val hasDex = runCatching {
                    ZipFile(path).use { it.getEntry("classes.dex") != null }
                }.getOrDefault(false)
                if (!hasDex) continue

                DexKitBridge.create(path).use { bridge ->
                    val matches = bridge.findMethod(
                        FindMethod.create().matcher(
                            MethodMatcher.create()
                                .paramCount(0)
                                .returnType("int")
                                .usingNumbers(LIVE_TRANSLATE_ACTION_ID),
                        ),
                    )
                    for (md in matches) {
                        val cls = runCatching { md.getClassInstance(classLoader) }.getOrNull() ?: continue
                        val capMethod = resolveCapabilityMethod(cls) ?: continue
                        candidates.add(cls)

                        val capMatches = bridge.findMethod(
                            FindMethod.create().matcher(
                                MethodMatcher.create()
                                    .declaredClass(capMethod.declaringClass.name)
                                    .name(capMethod.name)
                                    .paramCount(0)
                                    .returnType("boolean"),
                            ),
                        )
                        for (cm in capMatches) {
                            toDeoptimize.add(capMethod)
                            for (caller in cm.invokes) {
                                // Keep caller resolution via getCallers() below
                            }
                            for (caller in cm.callers) {
                                runCatching {
                                    if (caller.isConstructor) {
                                        toDeoptimize.add(caller.getConstructorInstance(classLoader))
                                    } else if (caller.isMethod) {
                                        toDeoptimize.add(caller.getMethodInstance(classLoader))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (candidates.size != 1) {
                module.log(Log.INFO, TAG, "Live Translate DexKit candidates=${candidates.size} (skipped)")
                return
            }

            val actionClass = candidates.first()
            val capMethod = resolveCapabilityMethod(actionClass) ?: return
            for (exec in toDeoptimize) {
                runCatching { module.deoptimize(exec) }
            }

            module.hook(capMethod)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (isEnabled() && isLiveTranslateEnabled()) {
                        return@intercept true
                    }
                    chain.proceed()
                }

            module.log(
                Log.INFO,
                TAG,
                "Live Translate capability unlocked: action=${actionClass.name} method=$capMethod process=$processName",
            )
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "DexKit Live Translate hook skipped", err)
        }
    }

    private fun resolveCapabilityMethod(cls: Class<*>): Method? {
        if (findInstanceBooleanMethod(cls, "i") == null) return null
        var targetCtor: Constructor<*>? = null
        for (ctor in cls.declaredConstructors) {
            if (ctor.parameterCount == 3) {
                if (targetCtor != null) return null
                targetCtor = ctor
            }
        }
        val ctor = targetCtor ?: return null
        return findInstanceBooleanMethod(ctor.parameterTypes[1], "a")
    }

    private fun findInstanceBooleanMethod(cls: Class<*>, name: String): Method? {
        return runCatching {
            val m = cls.getDeclaredMethod(name)
            if (m.returnType == Boolean::class.javaPrimitiveType &&
                !Modifier.isStatic(m.modifiers) &&
                !Modifier.isAbstract(m.modifiers)
            ) {
                m
            } else {
                null
            }
        }.getOrNull()
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun installVoiceMatchUnlockHooks(classLoader: ClassLoader) {
        var hooked = 0

        // 1. Bypass in-process PackageManager / Context permission cache for Hotword permissions
        runCatching {
            val apmCls = Class.forName("android.app.ApplicationPackageManager", false, classLoader)
            for (m in apmCls.declaredMethods) {
                when (m.name) {
                    "checkPermission" -> if (m.parameterCount == 2 &&
                        m.parameterTypes[0] == String::class.java &&
                        m.parameterTypes[1] == String::class.java
                    ) {
                        m.isAccessible = true
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (isEnabled() && isVoiceMatchUnlockEnabled()) {
                                    val perm = chain.getArg(0) as? String
                                    val pkg = chain.getArg(1) as? String
                                    if (pkg == FeatureRegistry.PKG_GOOGLE_APP && perm in HOTWORD_PERMISSIONS) {
                                        return@intercept PackageManager.PERMISSION_GRANTED
                                    }
                                }
                                chain.proceed()
                            }
                        hooked++
                    }
                    "getApplicationInfo" -> if (m.parameterCount >= 1 &&
                        m.parameterTypes[0] == String::class.java &&
                        m.returnType == ApplicationInfo::class.java
                    ) {
                        m.isAccessible = true
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val res = chain.proceed()
                                if (isEnabled() && isVoiceMatchUnlockEnabled() &&
                                    chain.getArg(0) == FeatureRegistry.PKG_GOOGLE_APP &&
                                    res is ApplicationInfo
                                ) {
                                    res.flags = res.flags or ApplicationInfo.FLAG_SYSTEM
                                }
                                res
                            }
                        hooked++
                    }
                }
            }
        }

        runCatching {
            val ctxImplCls = Class.forName("android.app.ContextImpl", false, classLoader)
            for (m in ctxImplCls.declaredMethods) {
                if ((m.name == "checkSelfPermission" && m.parameterCount == 1 && m.parameterTypes[0] == String::class.java) ||
                    (m.name == "checkPermission" && m.parameterCount >= 3 && m.parameterTypes[0] == String::class.java)
                ) {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (isEnabled() && isVoiceMatchUnlockEnabled()) {
                                val perm = chain.getArg(0) as? String
                                if (perm in HOTWORD_PERMISSIONS) {
                                    return@intercept PackageManager.PERMISSION_GRANTED
                                }
                            }
                            chain.proceed()
                        }
                    hooked++
                }
            }
        }

        if (hooked > 0) {
            module.log(Log.INFO, TAG, "Installed Google App Voice Match unlock hooks ($hooked)")
        }
    }

    private fun isEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(enabledKey, false) == true
    }.getOrDefault(false)

    private fun isLiveTranslateEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(HookPreferences.KEY_CTS_LIVE_TRANSLATE, true) ?: true
    }.getOrDefault(true)

    private fun isDeviceSpoofEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(HookPreferences.KEY_CTS_DEVICE_SPOOF, false) == true
    }.getOrDefault(false)

    private fun isVoiceMatchUnlockEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(HookPreferences.KEY_CTS_VOICE_MATCH_UNLOCK, false) == true
    }.getOrDefault(false)

    private fun getOverlayOpacityPercent(): Int = runCatching {
        (prefsProvider()?.getInt(HookPreferences.KEY_CTS_OVERLAY_OPACITY, 100) ?: 100).coerceIn(50, 100)
    }.getOrDefault(100)

    companion object {
        private const val TAG = "OriginHooks/CtsGoogle"
        private const val FEATURE_LIVE_TRANSLATE =
            "com.google.android.feature.CONTEXTUAL_SEARCH_LIVE_TRANSLATE"
        private const val KEY_MAX_OBSCURING_OPACITY = "maximum_obscuring_opacity_for_touch"
        private const val LIVE_TRANSLATE_ACTION_ID = 271520
        private val HOTWORD_PERMISSIONS = setOf(
            "android.permission.CAPTURE_AUDIO_HOTWORD",
            "android.permission.MANAGE_HOTWORD_DETECTION",
            "android.permission.MANAGE_VOICE_KEYPHRASES",
            "android.permission.MANAGE_SOUND_TRIGGER",
            "android.permission.SOUND_TRIGGER_RUN_IN_BATTERY_SAVER",
            "android.permission.KEYPHRASE_ENROLLMENT_APPLICATION",
        )

        const val SPOOF_MANUFACTURER = "Google"
        const val SPOOF_BRAND = "google"
        const val SPOOF_MODEL = "Pixel 9 Pro XL"
        const val SPOOF_DEVICE = "komodo"
    }
}
