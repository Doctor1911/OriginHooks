package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.os.IBinder
import android.util.Log
import android.util.SparseIntArray
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Field
import java.lang.reflect.Method

/**
 * Feature #21 (system_server, Dual OriginOS 5 + OriginOS 6):
 * Lockscreen StrongAuth 3-Day Password Timeout Customizer.
 *
 * Verified identical class & method signatures on both OriginOS 5 (API 35) and OriginOS 6 (API 36):
 * 1. `com.android.server.locksettings.VivoLockSettingsStrongAuthImpl`:
 *    - `getBBKStrongAuthTimeout(DevicePolicyManager, int)` -> custom days (1..365) or disabled (~10 years)
 *    - `getBBKNonStrongBiometricTimeout(long, int)` -> optional non-strong biometric timeout extension
 *    - `getBBKConvenienceLevelStrongauthTimeout(int)` -> optional convenience-level timeout extension
 * 2. `com.android.server.locksettings.LockSettingsStrongAuth`:
 *    - `rescheduleStrongAuthTimeoutAlarm(long, int)` -> skip scheduling timeout alarm when disabled
 *    - `requireStrongAuth(int strongAuthReason, int userId)` -> suppress timeout-only reasons
 *      (`STRONG_AUTH_REQUIRED_AFTER_TIMEOUT = 16`, and optionally `128` / `8192`) while NEVER
 *      touching cold-boot FBE (`1`) or user lockdown (`32`).
 */
class StrongAuthTimeoutHook(
    private val module: XposedModule,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_STRONGAUTH_TIMEOUT)

    @Volatile private var enabled: Boolean = false
    @Volatile private var disableTimeout: Boolean = false
    @Volatile private var customDays: Int = 30
    @Volatile private var relaxBiometricIdle: Boolean = false

    @Volatile private var systemClassLoader: ClassLoader? = null
    @Volatile private var storageManagerObj: Any? = null
    @Volatile private var storageCeUnlockedMethod: Method? = null
    @Volatile private var strongAuthForUserField: Field? = null
    @Volatile private var strongAuthDefaultFlagsField: Field? = null
    @Volatile private var strongAuthNoLongerMethod: Method? = null
    @Volatile private var sysPropsGetBoolMethod: Method? = null

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader) {
        systemClassLoader = classLoader
        reloadConfig()
        hookVivoStrongAuthImpl(classLoader)
        hookAospStrongAuth(classLoader)
        hookLockSettingsService(classLoader)
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_STRONGAUTH_DISABLE_TIMEOUT ||
            key == HookPreferences.KEY_STRONGAUTH_DAYS ||
            key == HookPreferences.KEY_STRONGAUTH_BIOMETRIC_IDLE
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
        disableTimeout = runCatching {
            prefs.getBoolean(HookPreferences.KEY_STRONGAUTH_DISABLE_TIMEOUT, false)
        }.getOrDefault(false)
        customDays = runCatching {
            prefs.getInt(HookPreferences.KEY_STRONGAUTH_DAYS, 30)
        }.getOrDefault(30).coerceIn(1, 365)
        relaxBiometricIdle = runCatching {
            prefs.getBoolean(HookPreferences.KEY_STRONGAUTH_BIOMETRIC_IDLE, false)
        }.getOrDefault(false)
    }

    private fun computeTimeoutMs(): Long = if (disableTimeout) {
        DISABLED_TIMEOUT_MS
    } else {
        customDays.toLong() * DAY_MS
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookVivoStrongAuthImpl(cl: ClassLoader) {
        runCatching {
            val cls = Class.forName(
                "com.android.server.locksettings.VivoLockSettingsStrongAuthImpl",
                false,
                cl,
            )
            var hooked = 0
            for (method in cls.declaredMethods) {
                when (method.name) {
                    "getBBKStrongAuthTimeout" -> {
                        method.isAccessible = true
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (enabled) {
                                    return@intercept computeTimeoutMs()
                                }
                                chain.proceed()
                            }
                        hooked++
                    }

                    "getBBKNonStrongBiometricTimeout",
                    "getBBKConvenienceLevelStrongauthTimeout",
                    -> {
                        method.isAccessible = true
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (enabled && (disableTimeout || relaxBiometricIdle)) {
                                    return@intercept computeTimeoutMs()
                                }
                                chain.proceed()
                            }
                        hooked++
                    }
                }
            }
            module.log(Log.INFO, TAG, "Hooked VivoLockSettingsStrongAuthImpl ($hooked methods)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "VivoLockSettingsStrongAuthImpl hook skipped: ${err.message}")
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookAospStrongAuth(cl: ClassLoader) {
        runCatching {
            val cls = Class.forName(
                "com.android.server.locksettings.LockSettingsStrongAuth",
                false,
                cl,
            )
            strongAuthForUserField = findFieldInHierarchy(cls, "mStrongAuthForUser")
            strongAuthDefaultFlagsField = findFieldInHierarchy(cls, "mDefaultStrongAuthFlags")
            strongAuthNoLongerMethod = runCatching {
                cls.getDeclaredMethod(
                    "noLongerRequireStrongAuth",
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                ).apply { isAccessible = true }
            }.getOrNull()

            var hooked = 0
            for (method in cls.declaredMethods) {
                when (method.name) {
                    "rescheduleStrongAuthTimeoutAlarm" -> {
                        method.isAccessible = true
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (enabled && disableTimeout) {
                                    return@intercept null
                                }
                                chain.proceed()
                            }
                        hooked++
                    }

                    "requireStrongAuth" -> {
                        val params = method.parameterTypes
                        if (params.size >= 2 &&
                            params[0] == Int::class.javaPrimitiveType &&
                            params[1] == Int::class.javaPrimitiveType
                        ) {
                            method.isAccessible = true
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    if (enabled) {
                                        val reason = chain.getArg(0) as? Int ?: 0
                                        val userId = chain.getArg(1) as? Int ?: 0
                                        if (disableTimeout && reason == STRONG_AUTH_REQUIRED_AFTER_TIMEOUT) {
                                            module.log(Log.INFO, TAG, "Suppressed 72h StrongAuth timeout (reason=$reason)")
                                            return@intercept null
                                        }
                                        if ((disableTimeout || relaxBiometricIdle) &&
                                            (reason == STRONG_AUTH_REQUIRED_AFTER_NON_STRONG_BIOMETRICS_TIMEOUT ||
                                                reason == CONVENIENCE_LEVEL_STRONGAUTH_TIMEOUT)
                                        ) {
                                            module.log(Log.INFO, TAG, "Suppressed biometric idle StrongAuth timeout (reason=$reason)")
                                            return@intercept null
                                        }
                                        if ((reason and STRONG_AUTH_REQUIRED_AFTER_BOOT) != 0 &&
                                            userId >= 0 && isCeAlreadyUnlocked(userId)
                                        ) {
                                            val stripped = reason and STRONG_AUTH_REQUIRED_AFTER_BOOT.inv()
                                            module.log(Log.INFO, TAG, "Soft-reboot: stripped AFTER_BOOT in requireStrongAuth(u$userId)")
                                            if (stripped == 0) return@intercept null
                                            val newArgs = chain.args.toTypedArray()
                                            newArgs[0] = stripped
                                            return@intercept chain.proceed(newArgs)
                                        }
                                    }
                                    chain.proceed()
                                }
                            hooked++
                        }
                    }

                    "handleAddStrongAuthTracker" -> {
                        if (method.parameterCount == 1) {
                            method.isAccessible = true
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    val res = chain.proceed()
                                    if (enabled) {
                                        val tracker = chain.getArg(0)
                                        val self = chain.thisObject
                                        if (tracker != null && self != null) {
                                            clearSoftRebootFlagForTracker(self, tracker)
                                        }
                                    }
                                    res
                                }
                            hooked++
                        }
                    }

                    "handleRequireStrongAuthOneUser" -> {
                        if (method.parameterCount == 2 &&
                            method.parameterTypes[0] == Int::class.javaPrimitiveType &&
                            method.parameterTypes[1] == Int::class.javaPrimitiveType
                        ) {
                            method.isAccessible = true
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    if (enabled) {
                                        val reason = chain.getArg(0) as? Int ?: 0
                                        val userId = chain.getArg(1) as? Int ?: 0
                                        if (userId >= 0 && isCeAlreadyUnlocked(userId)) {
                                            val self = chain.thisObject
                                            if (self != null) seedUnlockedUserStrongAuth(self, userId)
                                            if ((reason and STRONG_AUTH_REQUIRED_AFTER_BOOT) != 0) {
                                                val stripped = reason and STRONG_AUTH_REQUIRED_AFTER_BOOT.inv()
                                                if (stripped == 0) return@intercept null
                                                return@intercept chain.proceed(arrayOf(stripped, userId))
                                            }
                                        }
                                    }
                                    chain.proceed()
                                }
                            hooked++
                        }
                    }

                    "notifyStrongAuthTrackers" -> {
                        if (method.parameterCount == 2 &&
                            method.parameterTypes[0] == Int::class.javaPrimitiveType &&
                            method.parameterTypes[1] == Int::class.javaPrimitiveType
                        ) {
                            method.isAccessible = true
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    if (enabled) {
                                        val reason = chain.getArg(0) as? Int ?: 0
                                        val userId = chain.getArg(1) as? Int ?: 0
                                        if ((reason and STRONG_AUTH_REQUIRED_AFTER_BOOT) != 0 &&
                                            userId >= 0 && isCeAlreadyUnlocked(userId)
                                        ) {
                                            return@intercept chain.proceed(
                                                arrayOf(reason and STRONG_AUTH_REQUIRED_AFTER_BOOT.inv(), userId),
                                            )
                                        }
                                    }
                                    chain.proceed()
                                }
                            hooked++
                        }
                    }

                    "getStrongAuthForUserInstantly" -> {
                        if (method.parameterCount == 1 &&
                            method.parameterTypes[0] == Int::class.javaPrimitiveType
                        ) {
                            method.isAccessible = true
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    val res = chain.proceed() as? Int ?: return@intercept null
                                    val userId = chain.getArg(0) as? Int ?: 0
                                    if (enabled && (res and STRONG_AUTH_REQUIRED_AFTER_BOOT) != 0 &&
                                        userId >= 0 && isCeAlreadyUnlocked(userId)
                                    ) {
                                        return@intercept res and STRONG_AUTH_REQUIRED_AFTER_BOOT.inv()
                                    }
                                    res
                                }
                            hooked++
                        }
                    }
                }
            }
            module.log(Log.INFO, TAG, "Hooked LockSettingsStrongAuth ($hooked methods)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "LockSettingsStrongAuth hook skipped: ${err.message}")
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookLockSettingsService(cl: ClassLoader) {
        runCatching {
            val lssCls = Class.forName("com.android.server.locksettings.LockSettingsService", false, cl)
            val mStorageField = findFieldInHierarchy(lssCls, "mStorageManager")
            val mStrongAuthField = findFieldInHierarchy(lssCls, "mStrongAuth")
            var hooked = 0

            for (method in lssCls.declaredMethods) {
                when (method.name) {
                    "getStrongAuthForUser", "getStrongAuthForUserInstantly" -> {
                        if (method.parameterCount == 1 &&
                            method.parameterTypes[0] == Int::class.javaPrimitiveType
                        ) {
                            method.isAccessible = true
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    if (storageManagerObj == null && mStorageField != null) {
                                        storageManagerObj = runCatching { mStorageField.get(chain.thisObject) }.getOrNull()
                                    }
                                    val res = chain.proceed() as? Int ?: return@intercept null
                                    val userId = chain.getArg(0) as? Int ?: 0
                                    if (enabled && (res and STRONG_AUTH_REQUIRED_AFTER_BOOT) != 0 &&
                                        userId >= 0 && isCeAlreadyUnlocked(userId)
                                    ) {
                                        return@intercept res and STRONG_AUTH_REQUIRED_AFTER_BOOT.inv()
                                    }
                                    res
                                }
                            hooked++
                        }
                    }

                    "systemReady" -> {
                        if (method.parameterCount == 0) {
                            method.isAccessible = true
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    val res = chain.proceed()
                                    if (storageManagerObj == null && mStorageField != null) {
                                        storageManagerObj = runCatching { mStorageField.get(chain.thisObject) }.getOrNull()
                                    }
                                    if (enabled && isCeAlreadyUnlocked(0)) {
                                        val sa = runCatching { mStrongAuthField?.get(chain.thisObject) }.getOrNull()
                                        if (sa != null) {
                                            runCatching {
                                                strongAuthNoLongerMethod?.invoke(sa, STRONG_AUTH_REQUIRED_AFTER_BOOT, 0)
                                                module.log(Log.INFO, TAG, "Soft-reboot systemReady: cleared AFTER_BOOT StrongAuth for user 0")
                                            }
                                        }
                                    }
                                    res
                                }
                            hooked++
                        }
                    }

                    "onBootPhase" -> {
                        if (method.parameterCount == 1 &&
                            method.parameterTypes[0] == Int::class.javaPrimitiveType
                        ) {
                            method.isAccessible = true
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    val res = chain.proceed()
                                    val phase = chain.getArg(0) as? Int ?: 0
                                    if (storageManagerObj == null && mStorageField != null) {
                                        storageManagerObj = runCatching { mStorageField.get(chain.thisObject) }.getOrNull()
                                    }
                                    if (enabled && (phase == 550 || phase == 1000) && isCeAlreadyUnlocked(0)) {
                                        val sa = runCatching { mStrongAuthField?.get(chain.thisObject) }.getOrNull()
                                        if (sa != null) {
                                            runCatching {
                                                strongAuthNoLongerMethod?.invoke(sa, STRONG_AUTH_REQUIRED_AFTER_BOOT, 0)
                                            }
                                        }
                                    }
                                    res
                                }
                            hooked++
                        }
                    }
                }
            }
            module.log(Log.INFO, TAG, "Hooked LockSettingsService soft-reboot StrongAuth ($hooked methods)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "LockSettingsService hook skipped: ${err.message}")
        }
    }

    private fun seedUnlockedUserStrongAuth(strongAuthObj: Any, userId: Int) {
        runCatching {
            val map = strongAuthForUserField?.get(strongAuthObj) as? SparseIntArray ?: return
            if (map.indexOfKey(userId) < 0) {
                val defFlags = runCatching { strongAuthDefaultFlagsField?.getInt(strongAuthObj) ?: 1 }.getOrDefault(1)
                map.put(userId, defFlags and STRONG_AUTH_REQUIRED_AFTER_BOOT.inv())
            } else {
                val cur = map.get(userId)
                if ((cur and STRONG_AUTH_REQUIRED_AFTER_BOOT) != 0) {
                    map.put(userId, cur and STRONG_AUTH_REQUIRED_AFTER_BOOT.inv())
                }
            }
        }
    }

    private fun clearSoftRebootFlagForTracker(strongAuthObj: Any, tracker: Any) {
        runCatching {
            val map = strongAuthForUserField?.get(strongAuthObj) as? SparseIntArray ?: return
            val defFlags = runCatching { strongAuthDefaultFlagsField?.getInt(strongAuthObj) ?: 1 }.getOrDefault(1)
            val notifyM = tracker.javaClass.getMethod(
                "onStrongAuthRequiredChanged",
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
            )

            // Always ensure primary user 0 has AFTER_BOOT stripped if CE is already unlocked (soft reboot)
            if (isCeAlreadyUnlocked(0)) {
                val cur0 = map.get(0, defFlags)
                val cleared0 = cur0 and STRONG_AUTH_REQUIRED_AFTER_BOOT.inv()
                map.put(0, cleared0)
                runCatching { notifyM.invoke(tracker, cleared0, 0) }
            }

            // Also strip AFTER_BOOT for any other already-decrypted secondary users in mStrongAuthForUser
            for (i in 0 until map.size()) {
                val uid = map.keyAt(i)
                if (uid <= 0) continue
                val flags = map.valueAt(i)
                if ((flags and STRONG_AUTH_REQUIRED_AFTER_BOOT) != 0 && isCeAlreadyUnlocked(uid)) {
                    val cleared = flags and STRONG_AUTH_REQUIRED_AFTER_BOOT.inv()
                    map.put(uid, cleared)
                    runCatching { notifyM.invoke(tracker, cleared, uid) }
                }
            }
        }
    }

    /**
     * Strictly distinguishes a Soft Reboot (CE already decrypted in kernel keyring) from a Cold
     * Reboot (CE still locked until primary credential entry). NEVER returns true on Cold Reboot!
     */
    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun isCeAlreadyUnlocked(userId: Int): Boolean {
        if (userId < 0) return false
        // 1. Primary signal: `sys.user.<id>.ce_available` is set to "true" ONLY after CE decrypts,
        //    persists across soft reboots (init stays alive), and is false on every cold reboot.
        val propAvailable = runCatching {
            val m = sysPropsGetBoolMethod ?: Class.forName("android.os.SystemProperties", false, systemClassLoader)
                .getMethod("getBoolean", String::class.java, Boolean::class.javaPrimitiveType)
                .also { sysPropsGetBoolMethod = it }
            (m.invoke(null, "sys.user.$userId.ce_available", false) as? Boolean) == true
        }.getOrDefault(false)
        if (propAvailable) return true

        // 2. Fallback: query IStorageManager.isCeStorageUnlocked(userId) / isUserKeyUnlocked(userId)
        return runCatching {
            val sm = storageManagerObj ?: run {
                val smCls = Class.forName("android.os.ServiceManager", false, systemClassLoader)
                val binder = smCls.getMethod("getService", String::class.java).invoke(null, "mount") as? IBinder
                    ?: return@runCatching false
                val stubCls = Class.forName("android.os.storage.IStorageManager\$Stub", false, systemClassLoader)
                stubCls.getMethod("asInterface", IBinder::class.java).invoke(null, binder)?.also {
                    storageManagerObj = it
                }
            } ?: return@runCatching false

            val checkM = storageCeUnlockedMethod ?: run {
                runCatching {
                    sm.javaClass.getMethod("isCeStorageUnlocked", Int::class.javaPrimitiveType)
                }.getOrNull() ?: runCatching {
                    sm.javaClass.getMethod("isUserKeyUnlocked", Int::class.javaPrimitiveType)
                }.getOrNull()
            }?.also { storageCeUnlockedMethod = it } ?: return@runCatching false

            (checkM.invoke(sm, userId) as? Boolean) == true
        }.getOrDefault(false)
    }

    private fun findFieldInHierarchy(cls: Class<*>, name: String): Field? {
        var cur: Class<*>? = cls
        while (cur != null) {
            val f = runCatching { cur.getDeclaredField(name).apply { isAccessible = true } }.getOrNull()
            if (f != null) return f
            cur = cur.superclass
        }
        return null
    }

    companion object {
        private const val TAG = "OriginHooks/StrongAuth"
        private const val DAY_MS = 86_400_000L
        // ~10 years in ms (safe against SystemClock.elapsedRealtime() + timeout Long overflow)
        private const val DISABLED_TIMEOUT_MS = 3650L * DAY_MS

        private const val STRONG_AUTH_REQUIRED_AFTER_BOOT = 1
        private const val STRONG_AUTH_REQUIRED_AFTER_TIMEOUT = 16
        private const val STRONG_AUTH_REQUIRED_AFTER_NON_STRONG_BIOMETRICS_TIMEOUT = 128
        private const val CONVENIENCE_LEVEL_STRONGAUTH_TIMEOUT = 8192
    }
}
