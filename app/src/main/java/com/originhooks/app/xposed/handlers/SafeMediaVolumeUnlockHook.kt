package com.originhooks.app.xposed.handlers

import android.content.SharedPreferences
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface

/**
 * Based on Z10-Vip SafeMediaVolumeUnlockHook (GPL-3.0, Copyright (C) 2026 minhkhoi1516).
 * Modified for OriginHooks: preference-driven toggle, OS5 + OS6 target methods.
 *
 * Removes Safe Media Volume warnings, automatic headphone volume lowering and
 * Computed Sound Dose (CSD) dialogs in system_server:
 *  - AudioService: displaySafeVolumeWarning(), isVolumeProtectOpen(),
 *    isSafeMediaVolumeSupport(String), isCsdEnabled(), isCsdAsAFeatureEnabled() -> false
 *  - VivoAudioServiceExtension (OS6): isSafeMediaVolumeSupport(String) -> false
 *  - SoundDoseHelper: willDisplayWarningAfterCheckVolume(), raiseVolumeDisplaySafeMediaVolume(),
 *    isCsdEnabled(), isCsdAsAFeatureEnabled() -> false;
 *    enforceSafeMediaVolume(), enforceSafeMediaVolumeIfActive() -> no-op
 */
class SafeMediaVolumeUnlockHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey =
        HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_SAFE_MEDIA_VOLUME_UNLOCK)

    @Volatile
    private var enabled: Boolean = false

    fun install(classLoader: ClassLoader) {
        reloadConfig()
        var hooked = 0

        hooked += hookBoolean(
            classLoader,
            "com.android.server.audio.AudioService",
            setOf(
                "displaySafeVolumeWarning",
                "isVolumeProtectOpen",
                "isSafeMediaVolumeSupport",
                "isCsdEnabled",
                "isCsdAsAFeatureEnabled",
            ),
        )
        hooked += hookBoolean(
            classLoader,
            "com.android.server.audio.VivoAudioServiceExtension",
            setOf("isSafeMediaVolumeSupport"),
            optional = true,
        )
        hooked += hookBoolean(
            classLoader,
            "com.android.server.audio.SoundDoseHelper",
            setOf(
                "willDisplayWarningAfterCheckVolume",
                "raiseVolumeDisplaySafeMediaVolume",
                "isCsdEnabled",
                "isCsdAsAFeatureEnabled",
            ),
        )
        hooked += hookVoid(
            classLoader,
            "com.android.server.audio.SoundDoseHelper",
            setOf("enforceSafeMediaVolume", "enforceSafeMediaVolumeIfActive"),
        )

        module.log(Log.INFO, TAG, "Installed SafeMediaVolumeUnlockHook (hooked=$hooked, enabled=$enabled)")
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key != null && key != enabledKey) return
        val previous = enabled
        reloadConfig()
        if (previous != enabled) {
            module.log(Log.INFO, TAG, "SafeMediaVolumeUnlock " + if (enabled) "enabled" else "disabled")
        }
    }

    private fun reloadConfig() {
        enabled = runCatching {
            prefsProvider()?.getBoolean(enabledKey, false) == true
        }.getOrDefault(false)
    }

    private fun hookBoolean(
        classLoader: ClassLoader,
        className: String,
        names: Set<String>,
        optional: Boolean = false,
    ): Int {
        val cls = runCatching { Class.forName(className, false, classLoader) }.getOrNull()
        if (cls == null) {
            if (!optional) module.log(Log.WARN, TAG, "$className not found")
            return 0
        }
        var count = 0
        for (m in cls.declaredMethods) {
            if (m.name !in names) continue
            if (m.returnType != Boolean::class.javaPrimitiveType) continue
            runCatching {
                m.isAccessible = true
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (enabled) false else chain.proceed()
                    }
                count++
            }.onFailure { module.log(Log.WARN, TAG, "hook ${cls.simpleName}.${m.name} failed: ${it.message}") }
        }
        if (count > 0) module.log(Log.INFO, TAG, "hooked ${cls.simpleName} (${count} boolean)")
        return count
    }

    private fun hookVoid(
        classLoader: ClassLoader,
        className: String,
        names: Set<String>,
    ): Int {
        val cls = runCatching { Class.forName(className, false, classLoader) }.getOrNull() ?: return 0
        var count = 0
        for (m in cls.declaredMethods) {
            if (m.name !in names) continue
            if (m.returnType != Void.TYPE) continue
            runCatching {
                m.isAccessible = true
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (enabled) null else chain.proceed()
                    }
                count++
            }.onFailure { module.log(Log.WARN, TAG, "hook ${cls.simpleName}.${m.name} failed: ${it.message}") }
        }
        if (count > 0) module.log(Log.INFO, TAG, "hooked ${cls.simpleName} (${count} void)")
        return count
    }

    companion object {
        private const val TAG = "OriginHooks.SafeMediaVolume"
    }
}
