package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.impact.ImpactMetric
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.xposed.diag.HookImpactReporter
import io.github.libxposed.api.XposedInterface

import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/**
 * Feature #5: Replaces the KernelSU block_vivo_ota system.prop module with pure LSPosed hooks.
 *
 * - Inside com.bbk.updater: transforms Vivo/iQOO OTA version properties (e.g.
 *   `ro.vivo.product.version.incremental` `16.1.20.1.W10.V000L1` -> `16.999.999.999`, or
 *   `PD2463_A_16.1.20.1.W10.V000L1` -> `PD2463_A_16.999.999.999`) so Vivo OTA stays blocked
 *   across all future minor/patch builds of the same major OriginOS/Funtouch release without
 *   altering the system version seen by Settings or other apps.
 * - Inside com.bbk.updater & com.vivo.daemonService: optionally hides abnormal storage space
 *   (ro.vendor.seed.notification.isEnable_2 = 0) and device error notifications
 *   (ro.vendor.seed.notification.isEnable_1 / isEnable_3 = 0).
 */
class BlockVivoOtaHook(
    private val module: XposedInterface,
    private val packageName: String,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(
        FeatureRegistry.FEATURE_BLOCK_VIVO_OTA,
    )
    private val loggedSpoofKeys: MutableSet<String> =
        Collections.newSetFromMap(ConcurrentHashMap())
    @Volatile private var cleanedUp = false

    fun cleanupForHotReload() {
        cleanedUp = true
        loggedSpoofKeys.clear()
    }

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
        if (cleanedUp || key == null || !isEnabled()) return null

        if (key in OTA_VERSION_PROPS && packageName == FeatureRegistry.PKG_BBK_UPDATER) {
            val realVal = originalProvider().orEmpty()
            val forged = if (key == PROP_INCREMENTAL_VERSION) {
                transformOtaVersionNumeric(realVal)
            } else {
                transformOtaVersion(realVal)
            }
            if (forged != null && forged != realVal) {
                if (loggedSpoofKeys.add(key)) {
                    module.log(Log.INFO, TAG, "Spoofed $key: $realVal -> $forged")
                }
                HookImpactReporter.record(
                    metricKey = ImpactMetric.OTA_BLOCKED.key,
                    cooldownMs = 30_000L,
                    cooldownKey = "ota_spoof_$packageName",
                )
                return forged
            }
            return realVal
        }

        if (shouldSuppressSeedNotif(key)) {
            module.log(Log.INFO, TAG, "Suppressed $key -> 0 in $packageName")
            HookImpactReporter.record(
                metricKey = ImpactMetric.OTA_BLOCKED.key,
                cooldownMs = 30_000L,
                cooldownKey = "ota_seed_$key",
            )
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

        private val OTA_VERSION_PROPS = setOf(
            PROP_INCREMENTAL_VERSION,
            "ro.vivo.product.version",
            "ro.vivo.system.product.version",
            "ro.build.version.bbk",
            "ro.vivo.build.version.incremental",
            "ro.vivo.build.version",
            "ro.vivo.carton.version",
            "ro.vivo.default.version",
            "ro.vivo.dyn.product.version",
            "ro.vivo.dyn.software.version",
        )

        // Matches numeric builds (`16.1.20.1.W10.V000L1`) and prefixed Vivo/Funtouch builds
        // (`PD2463_A_16.1.20.1.W10.V000L1`), lifting to `<prefix><MAJOR>.999.999.999`.
        private val VERSION_MAJOR_REGEX = Regex("""^(.*?(?:^|[^0-9.]))?(\d+)\.\d+(?:\.\d+)*(?:[._-].*)?$""")

        fun transformOtaVersion(raw: String): String? {
            val clean = raw.trim()
            if (clean.isEmpty()) return null
            val match = VERSION_MAJOR_REGEX.matchEntire(clean) ?: return null
            val prefix = match.groupValues[1]
            val major = match.groupValues[2]
            return "$prefix$major.999.999.999"
        }

        fun transformOtaVersionNumeric(raw: String): String? {
            val clean = raw.trim()
            if (clean.isEmpty()) return null
            val match = VERSION_MAJOR_REGEX.matchEntire(clean) ?: return null
            val major = match.groupValues[2]
            return "$major.999.999.999"
        }
    }
}
