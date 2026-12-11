package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule

/**
 * Feature #5: Replaces the KernelSU block_vivo_ota system.prop module with pure LSPosed hooks.
 *
 * - Inside com.bbk.updater: transforms ro.vivo.product.version.incremental (e.g. 16.1.20.1.W10.V000L1
 *   -> 16.1.20.999) so Vivo OTA believes the device is already on a newer build, without faking the
 *   build version system-wide.
 * - Inside com.bbk.updater & com.vivo.daemonService: optionally hides abnormal storage space
 *   (ro.vendor.seed.notification.isEnable_2 = 0) and device error notifications
 *   (ro.vendor.seed.notification.isEnable_1 / isEnable_3 = 0).
 */
class BlockVivoOtaHook(
    private val module: XposedModule,
    private val packageName: String,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(
        FeatureRegistry.FEATURE_BLOCK_VIVO_OTA,
    )

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install() {
        runCatching {
            val sysProps = Class.forName("android.os.SystemProperties")

            runCatching {
                val get1 = sysProps.getDeclaredMethod("get", String::class.java)
                module.hook(get1)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val key = chain.getArg(0) as? String
                        val override = resolveStringOverride(key) { chain.proceed() as? String }
                        override ?: chain.proceed()
                    }
            }

            runCatching {
                val get2 = sysProps.getDeclaredMethod("get", String::class.java, String::class.java)
                module.hook(get2)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val key = chain.getArg(0) as? String
                        val override = resolveStringOverride(key) { chain.proceed() as? String }
                        override ?: chain.proceed()
                    }
            }

            runCatching {
                val getInt = sysProps.getDeclaredMethod(
                    "getInt",
                    String::class.java,
                    Int::class.javaPrimitiveType,
                )
                module.hook(getInt)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val key = chain.getArg(0) as? String
                        if (shouldSuppressSeedNotif(key)) {
                            return@intercept 0
                        }
                        chain.proceed()
                    }
            }

            module.log(Log.INFO, TAG, "Hooked SystemProperties in $packageName")
        }.onFailure { err ->
            module.log(Log.ERROR, TAG, "Failed to hook SystemProperties in $packageName", err)
        }
    }

    private inline fun resolveStringOverride(
        key: String?,
        originalProvider: () -> String?,
    ): String? {
        if (key == null || !isEnabled()) return null

        if (key == PROP_INCREMENTAL_VERSION && packageName == FeatureRegistry.PKG_BBK_UPDATER) {
            val realVal = originalProvider().orEmpty()
            val forged = transformOtaVersion(realVal)
            if (forged != null && forged != realVal) {
                module.log(Log.INFO, TAG, "Spoofed $PROP_INCREMENTAL_VERSION: $realVal -> $forged")
                return forged
            }
            return realVal
        }

        if (shouldSuppressSeedNotif(key)) {
            module.log(Log.INFO, TAG, "Suppressed $key -> 0 in $packageName")
            return "0"
        }

        return null
    }

    private fun shouldSuppressSeedNotif(key: String?): Boolean {
        if (key == null || !isEnabled()) return false
        return when (key) {
            PROP_SEED_NOTIF_SPACE -> isSpaceNotifBlocked()
            PROP_SEED_NOTIF_DEVICE_1, PROP_SEED_NOTIF_DEVICE_3 -> isDeviceNotifBlocked()
            else -> false
        }
    }

    private fun isEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(enabledKey, false) == true
    }.getOrDefault(false)

    private fun isSpaceNotifBlocked(): Boolean = runCatching {
        prefsProvider()?.getBoolean(HookPreferences.KEY_OTA_BLOCK_SPACE_NOTIF, false) == true
    }.getOrDefault(false)

    private fun isDeviceNotifBlocked(): Boolean = runCatching {
        prefsProvider()?.getBoolean(HookPreferences.KEY_OTA_BLOCK_DEVICE_NOTIF, false) == true
    }.getOrDefault(false)

    companion object {
        private const val TAG = "OriginHooks/BlockOta"
        const val PROP_INCREMENTAL_VERSION = "ro.vivo.product.version.incremental"
        const val PROP_SEED_NOTIF_DEVICE_1 = "ro.vendor.seed.notification.isEnable_1"
        const val PROP_SEED_NOTIF_SPACE = "ro.vendor.seed.notification.isEnable_2"
        const val PROP_SEED_NOTIF_DEVICE_3 = "ro.vendor.seed.notification.isEnable_3"

        private val VERSION_PREFIX_REGEX = Regex("""^(\d+\.\d+\.\d+)(\..*)?$""")

        fun transformOtaVersion(raw: String): String? {
            val clean = raw.trim()
            if (clean.isEmpty()) return null
            val match = VERSION_PREFIX_REGEX.matchEntire(clean) ?: return null
            return "${match.groupValues[1]}.999"
        }
    }
}
