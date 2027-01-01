package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.app.Notification
import android.content.SharedPreferences
import android.service.notification.StatusBarNotification
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.impact.ImpactMetric
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.xposed.diag.HookImpactReporter
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Modifier

/**
 * Feature #23 (com.android.systemui): OS 7-inspired Per-App Heads-Up Banner Blocker.
 *
 * Suppresses floating drop-down Heads-Up notifications for user-selected packages while keeping
 * all notifications intact in the Notification Shade, Lockscreen, and App Badges.
 *
 * Verified compatible on both OriginOS 5 (Android 15) and OriginOS 6 (Android 16).
 */
class PerAppHeadsUpBlockHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_PER_APP_HEADSUP_BLOCK)

    @Volatile private var enabled: Boolean = false
    @Volatile private var allowCallsAndAlarms: Boolean = true
    @Volatile private var blockedPackages: Set<String> = emptySet()

    @Volatile private var entrySbnField: Field? = null
    @Volatile private var decisionImplCtor: Constructor<*>? = null

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader) {
        reloadConfig()
        val entryCls = runCatching {
            Class.forName(
                "com.android.systemui.statusbar.notification.collection.NotificationEntry",
                false,
                classLoader,
            )
        }.getOrNull() ?: return

        entrySbnField = runCatching {
            entryCls.getDeclaredField("mSbn").apply { isAccessible = true }
        }.getOrNull()

        var hookedCount = 0

        // Layer 1: NotificationInterruptStateProviderImpl (OS 5 & OS 6)
        runCatching {
            val provCls = Class.forName(
                "com.android.systemui.statusbar.notification.interruption.NotificationInterruptStateProviderImpl",
                false,
                classLoader,
            )
            for (m in provCls.declaredMethods) {
                if ((m.name == "checkHeadsUp" || m.name == "shouldHeadsUp" || m.name == "checkHeadsUpCommon") &&
                    !Modifier.isAbstract(m.modifiers) &&
                    !m.isBridge &&
                    !m.isSynthetic &&
                    m.returnType == Boolean::class.javaPrimitiveType &&
                    m.parameterCount >= 1 &&
                    m.parameterTypes[0].isAssignableFrom(entryCls)
                ) {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (shouldBlockEntry(chain.getArg(0))) {
                                return@intercept false
                            }
                            chain.proceed()
                        }
                    hookedCount++
                }
            }
        }

        // Layer 2: VisualInterruptionDecisionProviderImpl (Android 15/16 modern pipeline)
        runCatching {
            val vidpCls = Class.forName(
                "com.android.systemui.statusbar.notification.interruption.VisualInterruptionDecisionProviderImpl",
                false,
                classLoader,
            )
            val decCls = runCatching {
                Class.forName(
                    "com.android.systemui.statusbar.notification.interruption.VisualInterruptionDecisionProviderImpl\$DecisionImpl",
                    false,
                    classLoader,
                )
            }.getOrNull()
            decisionImplCtor = decCls?.declaredConstructors?.firstOrNull { c ->
                c.parameterCount == 2 &&
                    c.parameterTypes[0] == Boolean::class.javaPrimitiveType &&
                    c.parameterTypes[1] == String::class.java
            }?.apply { isAccessible = true }

            for (m in vidpCls.declaredMethods) {
                if ((m.name == "makeAndLogHeadsUpDecision" || m.name == "makeUnloggedHeadsUpDecision") &&
                    !Modifier.isAbstract(m.modifiers) &&
                    !m.isBridge &&
                    !m.isSynthetic &&
                    m.parameterCount >= 1 &&
                    m.parameterTypes[0].isAssignableFrom(entryCls)
                ) {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (shouldBlockEntry(chain.getArg(0))) {
                                val ctor = decisionImplCtor
                                if (ctor != null) {
                                    val blocked = runCatching {
                                        ctor.newInstance(false, "originhooks_headsup_blocked")
                                    }.getOrNull()
                                    if (blocked != null) return@intercept blocked
                                }
                            }
                            chain.proceed()
                        }
                    hookedCount++
                }
            }
        }

        // Layer 3: HeadsUpManagerImpl (OS 6/7) & BaseHeadsUpManager / HeadsUpManagerPhone (OS 5) safety net
        val hunCandidates = arrayOf(
            "com.android.systemui.statusbar.notification.headsup.HeadsUpManagerImpl",
            "com.android.systemui.statusbar.policy.BaseHeadsUpManager",
            "com.android.systemui.statusbar.phone.HeadsUpManagerPhone",
            "com.android.systemui.statusbar.policy.HeadsUpManager",
        )
        for (clsName in hunCandidates) {
            runCatching {
                val hunCls = Class.forName(clsName, false, classLoader)
                if (hunCls.isInterface) return@runCatching
                for (m in hunCls.declaredMethods) {
                    if (m.name == "showNotification" &&
                        !Modifier.isAbstract(m.modifiers) &&
                        !m.isBridge &&
                        !m.isSynthetic &&
                        m.parameterCount >= 1 &&
                        m.parameterTypes[0].isAssignableFrom(entryCls)
                    ) {
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (shouldBlockEntry(chain.getArg(0))) {
                                    return@intercept null
                                }
                                chain.proceed()
                            }
                        hookedCount++
                    }
                }
            }
        }

        module.log(Log.INFO, TAG, "Installed PerAppHeadsUpBlockHook ($hookedCount hooks)")
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_HEADSUP_BLOCK_LIST ||
            key == HookPreferences.KEY_HEADSUP_ALLOW_CALLS
        ) {
            reloadConfig()
        }
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        if (prefs == null) {
            enabled = false
            blockedPackages = emptySet()
            return
        }
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        allowCallsAndAlarms = runCatching {
            prefs.getBoolean(HookPreferences.KEY_HEADSUP_ALLOW_CALLS, true)
        }.getOrDefault(true)
        blockedPackages = HookPreferences.parsePackageSet(
            runCatching { prefs.getString(HookPreferences.KEY_HEADSUP_BLOCK_LIST, "") }.getOrNull(),
        )
    }

    private fun shouldBlockEntry(entry: Any?): Boolean {
        if (!enabled || entry == null) return false
        val blocked = blockedPackages
        if (blocked.isEmpty()) return false
        val sbn = extractSbn(entry) ?: return false
        val pkg = sbn.packageName ?: return false
        if (pkg !in blocked) return false

        if (allowCallsAndAlarms) {
            val n = sbn.notification
            if (n != null) {
                val cat = n.category
                if (cat == Notification.CATEGORY_CALL || cat == Notification.CATEGORY_ALARM) {
                    return false
                }
                val template = n.extras?.getString(Notification.EXTRA_TEMPLATE)
                if (template == Notification.CallStyle::class.java.name) {
                    return false
                }
            }
        }
        val dedupeKey = "hu_${sbn.key ?: pkg}"
        HookImpactReporter.record(
            metricKey = ImpactMetric.HEADSUP_BLOCKED.key,
            cooldownMs = 2_000L,
            cooldownKey = dedupeKey,
        )
        return true
    }

    fun cleanupForHotReload() {
        enabled = false
        blockedPackages = emptySet()
        entrySbnField = null
        decisionImplCtor = null
    }

    private fun extractSbn(entry: Any): StatusBarNotification? = runCatching {
        (entrySbnField?.get(entry) as? StatusBarNotification)
            ?: (entry.javaClass.getMethod("getSbn").invoke(entry) as? StatusBarNotification)
    }.getOrNull()

    companion object {
        private const val TAG = "OriginHooks/HeadsUpBlock"
    }
}
