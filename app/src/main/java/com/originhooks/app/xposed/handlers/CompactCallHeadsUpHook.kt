package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.app.Notification
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PorterDuff
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.service.notification.StatusBarNotification
import android.util.Log
import android.view.View
import android.widget.ImageView
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.function.Consumer

/**
 * Feature #14 (com.android.systemui): Forces incoming VoIP / messaging calls (Zalo, Messenger,
 * Telegram, WhatsApp, etc.) to appear as a compact top Heads-Up call banner instead of taking over
 * full-screen whenever the screen is awake and unlocked — matching Global / Pixel Android behavior.
 *
 * Supports OriginOS 5 (Android 15), OriginOS 6 (Android 16), and OriginOS 7 (Android 17):
 *  - Legacy pipeline (OS 5/6): NotificationInterruptStateProviderImpl
 *  - Modern pipeline (OS 6/7 / Android 17): VisualInterruptionDecisionProviderImpl + FullScreenIntentDecisionProvider
 *  - HeadsUp persistence: HeadsUpManagerImpl (OS 6 0-arg unpinAll & OS 7 1-arg unpinAll + onShadeOrQsExpanded)
 *    with BaseHeadsUpManager / HeadsUpManagerPhone fallback (OS 5)
 *  - Swipe-to-hide HUN without deleting notification: NotificationSwipeHelper + SwipeHelper hierarchy lookup
 *  - Freeform drag block & CallStyle expand chevron styling
 */
class CompactCallHeadsUpHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_COMPACT_CALL_BANNER)

    @Volatile private var enabled: Boolean = false
    @Volatile private var includeAllCallApps: Boolean = true

    private val providerFieldsCache = ConcurrentHashMap<Class<*>, Pair<Field?, Field?>>()
    @Volatile private var isDreamingMethod: Method? = null
    @Volatile private var isDozingMethod: Method? = null
    @Volatile private var getStateMethod: Method? = null
    @Volatile private var entrySbnField: Field? = null
    @Volatile private var entryKeyField: Field? = null
    @Volatile private var entryRowField: Field? = null
    @Volatile private var noFsiExpectedToHunLegacy: Any? = null
    @Volatile private var noFsiExpectedToHunModern: Any? = null
    @Volatile private var vidpDecisionImplCtor: Constructor<*>? = null

    @Volatile private var headsUpManagerInstance: Any? = null
    @Volatile private var hunEntryMapField: Field? = null
    @Volatile private var hunEntryField: Field? = null
    @Volatile private var hunNotifPipelineField: Field? = null
    @Volatile private var hunShadeExpandedField: Field? = null
    @Volatile private var hunShowNotifMethod: Method? = null
    @Volatile private var hunRemoveNotifMethod: Method? = null

    @Volatile private var rowEntryField: Field? = null
    @Volatile private var rowIsHeadsUpField: Field? = null
    @Volatile private var rowUserReleaseHunField: Field? = null
    @Volatile private var rowHeadsUpMgrField: Field? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private val userDismissedCallKeys: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap())
    private val shadeUnpinnedCallKeys: ConcurrentHashMap<String, Any> = ConcurrentHashMap()

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader) {
        reloadConfig()
        initNotificationEntryFields(classLoader)
        hookInterruptStateProvider(classLoader)
        hookHeadsUpManager(classLoader)
        hookExpandableNotificationRow(classLoader)
        hookNotificationSwipeHelper(classLoader)
        hookCallTemplateExpandButton(classLoader)
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_CALL_BANNER_ALL_APPS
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
        includeAllCallApps = runCatching {
            prefs.getBoolean(HookPreferences.KEY_CALL_BANNER_ALL_APPS, true)
        }.getOrDefault(true)
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun initNotificationEntryFields(classLoader: ClassLoader) {
        val entryCls = runCatching {
            Class.forName(
                "com.android.systemui.statusbar.notification.collection.NotificationEntry",
                false,
                classLoader,
            )
        }.getOrNull() ?: return
        entrySbnField = findFieldInHierarchy(entryCls, "mSbn")
        entryKeyField = findFieldInHierarchy(entryCls, "mKey")
        entryRowField = findFieldInHierarchy(entryCls, "row")
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookInterruptStateProvider(classLoader: ClassLoader) {
        val entryCls = runCatching {
            Class.forName(
                "com.android.systemui.statusbar.notification.collection.NotificationEntry",
                false,
                classLoader,
            )
        }.getOrNull()
        if (entryCls == null) {
            module.log(Log.ERROR, TAG, "NotificationEntry class not found")
            return
        }

        var legacyHooked = 0
        var modernHooked = 0
        var legacyErr: Throwable? = null
        var modernErr: Throwable? = null

        // Layer 1: Legacy NotificationInterruptStateProviderImpl (OriginOS 5 & 6)
        runCatching {
            val providerCls = Class.forName(
                "com.android.systemui.statusbar.notification.interruption.NotificationInterruptStateProviderImpl",
                false,
                classLoader,
            )
            val decisionEnumCls = Class.forName(
                "com.android.systemui.statusbar.notification.interruption.NotificationInterruptStateProvider\$FullScreenIntentDecision",
                false,
                classLoader,
            )
            noFsiExpectedToHunLegacy = decisionEnumCls.enumConstants?.firstOrNull { c ->
                (c as? Enum<*>)?.name == "NO_FSI_EXPECTED_TO_HUN"
            }

            if (noFsiExpectedToHunLegacy != null) {
                runCatching {
                    val checkHeadsUpMethod = providerCls.getDeclaredMethod(
                        "checkHeadsUp",
                        entryCls,
                        Boolean::class.javaPrimitiveType,
                    )
                    module.hook(checkHeadsUpMethod)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (enabled) {
                                val entry = chain.getArg(0)
                                if (isDeviceAwakeAndUnlocked(chain.thisObject) && isIncomingCallNotification(entry)) {
                                    return@intercept true
                                }
                            }
                            chain.proceed()
                        }
                    legacyHooked++
                }

                runCatching {
                    val getFsiDecisionMethod = providerCls.getDeclaredMethod(
                        "getFullScreenIntentDecision",
                        entryCls,
                    )
                    module.hook(getFsiDecisionMethod)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (enabled) {
                                val entry = chain.getArg(0)
                                val hunDecision = noFsiExpectedToHunLegacy
                                if (hunDecision != null &&
                                    isDeviceAwakeAndUnlocked(chain.thisObject) &&
                                    isIncomingCallNotification(entry)
                                ) {
                                    return@intercept hunDecision
                                }
                            }
                            chain.proceed()
                        }
                    legacyHooked++
                }
            }
            if (legacyHooked > 0) {
                module.log(Log.INFO, TAG, "Hooked NotificationInterruptStateProviderImpl ($legacyHooked methods, OS 5/6)")
            }
        }.onFailure { legacyErr = it }

        // Layer 2: Modern VisualInterruptionDecisionProviderImpl + FullScreenIntentDecisionProvider (Android 16/17 / OriginOS 7)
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
            vidpDecisionImplCtor = decCls?.declaredConstructors?.firstOrNull { c ->
                c.parameterCount == 2 &&
                    c.parameterTypes[0] == Boolean::class.javaPrimitiveType &&
                    c.parameterTypes[1] == String::class.java
            }?.apply { isAccessible = true }

            if (vidpDecisionImplCtor != null) {
                for (m in vidpCls.declaredMethods) {
                    if ((m.name == "makeUnloggedHeadsUpDecision" || m.name == "makeAndLogHeadsUpDecision") &&
                        m.parameterCount >= 1 &&
                        m.parameterTypes[0].isAssignableFrom(entryCls)
                    ) {
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (enabled) {
                                    val entry = chain.getArg(0)
                                    val ctor = vidpDecisionImplCtor
                                    if (ctor != null &&
                                        isDeviceAwakeAndUnlocked(chain.thisObject) &&
                                        isIncomingCallNotification(entry)
                                    ) {
                                        val allowHun = runCatching {
                                            ctor.newInstance(true, "originhooks_call_banner")
                                        }.getOrNull()
                                        if (allowHun != null) return@intercept allowHun
                                    }
                                }
                                chain.proceed()
                            }
                        modernHooked++
                    }
                }
            }

            // Hook FullScreenIntentDecisionProvider.makeFullScreenIntentDecision (Android 16/17)
            runCatching {
                val fsiProviderCls = Class.forName(
                    "com.android.systemui.statusbar.notification.interruption.FullScreenIntentDecisionProvider",
                    false,
                    classLoader,
                )
                val fsiDecisionEnumCls = Class.forName(
                    "com.android.systemui.statusbar.notification.interruption.FullScreenIntentDecisionProvider\$DecisionImpl",
                    false,
                    classLoader,
                )
                noFsiExpectedToHunModern = fsiDecisionEnumCls.enumConstants?.firstOrNull { c ->
                    (c as? Enum<*>)?.name == "NO_FSI_EXPECTED_TO_HUN"
                } ?: fsiDecisionEnumCls.enumConstants?.firstOrNull { c ->
                    (c as? Enum<*>)?.name == "NO_FSI_SHOW_STICKY_HUN"
                }

                if (noFsiExpectedToHunModern != null) {
                    for (m in fsiProviderCls.declaredMethods) {
                        if (m.name == "makeFullScreenIntentDecision" &&
                            m.parameterCount >= 1 &&
                            m.parameterTypes[0].isAssignableFrom(entryCls)
                        ) {
                            module.hook(m)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    if (enabled) {
                                        val entry = chain.getArg(0)
                                        val hunDecision = noFsiExpectedToHunModern
                                        if (hunDecision != null &&
                                            isDeviceAwakeAndUnlocked(chain.thisObject) &&
                                            isIncomingCallNotification(entry)
                                        ) {
                                            return@intercept hunDecision
                                        }
                                    }
                                    chain.proceed()
                                }
                            modernHooked++
                        }
                    }
                }
            }

            if (modernHooked > 0) {
                module.log(
                    Log.INFO,
                    TAG,
                    "Hooked VisualInterruptionDecisionProviderImpl / FullScreenIntentDecisionProvider ($modernHooked methods, OS 6/7)",
                )
            }
        }.onFailure { modernErr = it }

        if (legacyHooked == 0 && modernHooked == 0) {
            module.log(
                Log.ERROR,
                TAG,
                "Failed to hook both legacy NotificationInterruptStateProviderImpl and modern VisualInterruptionDecisionProviderImpl",
                modernErr ?: legacyErr,
            )
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookHeadsUpManager(classLoader: ClassLoader) {
        val entryCls = runCatching {
            Class.forName(
                "com.android.systemui.statusbar.notification.collection.NotificationEntry",
                false,
                classLoader,
            )
        }.getOrNull() ?: return

        // OriginOS 6 & 7 (Android 16/17): HeadsUpManagerImpl
        val modernHunCls = runCatching {
            Class.forName(
                "com.android.systemui.statusbar.notification.headsup.HeadsUpManagerImpl",
                false,
                classLoader,
            )
        }.getOrNull()

        if (modernHunCls != null) {
            val hunEntryCls = runCatching {
                Class.forName(
                    "com.android.systemui.statusbar.notification.headsup.HeadsUpManagerImpl\$HeadsUpEntry",
                    false,
                    classLoader,
                )
            }.getOrNull()

            hunEntryMapField = findFieldInHierarchy(modernHunCls, "mHeadsUpEntryMap")
            hunNotifPipelineField = findFieldInHierarchy(modernHunCls, "mNotifPipeline")
            hunShadeExpandedField = findFieldInHierarchy(modernHunCls, "mIsShadeOrQsExpanded")
                ?: findFieldInHierarchy(modernHunCls, "mIsExpanded")
            hunEntryField = hunEntryCls?.let { findFieldInHierarchy(it, "mEntry") }

            // Match showNotification dynamically: (entry) on OS 7 or (entry, boolean) on OS 6
            val showCandidates = findMethodsInHierarchy(modernHunCls, "showNotification").filter { m ->
                m.parameterCount in 1..2 && m.parameterTypes[0].isAssignableFrom(entryCls)
            }
            hunShowNotifMethod = showCandidates.minByOrNull { it.parameterCount }
            var showHooked = 0
            for (showMethod in showCandidates) {
                runCatching {
                    module.hook(showMethod)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            headsUpManagerInstance = chain.thisObject
                            val entry = chain.getArg(0)
                            if (enabled && isIncomingCallNotification(entry)) {
                                extractEntryKey(entry)?.let { key ->
                                    userDismissedCallKeys.remove(key)
                                    shadeUnpinnedCallKeys.remove(key)
                                }
                            }
                            chain.proceed()
                        }
                    showHooked++
                }
            }

            // Pick best removeNotification overload across OS 6 & OS 7
            hunRemoveNotifMethod = selectRemoveNotificationMethod(modernHunCls)

            // Match unpinAll dynamically: () on OS 6 or (boolean) on OS 7
            var unpinHooked = 0
            for (unpinMethod in findMethodsInHierarchy(modernHunCls, "unpinAll")) {
                if (unpinMethod.parameterCount <= 1) {
                    runCatching {
                        module.hook(unpinMethod)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val mgr = chain.thisObject
                                headsUpManagerInstance = mgr
                                if (enabled && mgr != null) {
                                    captureActiveCallsBeforeUnpin(mgr)
                                }
                                chain.proceed()
                            }
                        unpinHooked++
                    }
                }
            }

            // Shade-collapse listener: prefer direct onShadeOrQsExpanded (OS 7 / AOSP 17), fallback to Consumer lambda (OS 6)
            val shadeHooked = hookDirectShadeExpanded(modernHunCls) || hookShadeExpandedConsumer(classLoader, modernHunCls)

            module.log(
                Log.INFO,
                TAG,
                "Hooked HeadsUpManagerImpl call persistence (OS 6/7: show=$showHooked, unpin=$unpinHooked, shade=$shadeHooked)",
            )
            return
        }

        // OriginOS 5 (Android 15): BaseHeadsUpManager + HeadsUpManagerPhone
        runCatching {
            val baseHunCls = Class.forName(
                "com.android.systemui.statusbar.policy.BaseHeadsUpManager",
                false,
                classLoader,
            )
            val phoneHunCls = runCatching {
                Class.forName(
                    "com.android.systemui.statusbar.phone.HeadsUpManagerPhone",
                    false,
                    classLoader,
                )
            }.getOrNull()
            val hunEntryCls = Class.forName(
                "com.android.systemui.statusbar.policy.BaseHeadsUpManager\$HeadsUpEntry",
                false,
                classLoader,
            )

            val targetCls = phoneHunCls ?: baseHunCls
            hunEntryMapField = findFieldInHierarchy(targetCls, "mHeadsUpEntryMap")
            hunNotifPipelineField = findFieldInHierarchy(targetCls, "mNotifPipeline")
            hunShadeExpandedField = findFieldInHierarchy(targetCls, "mIsExpanded")
                ?: findFieldInHierarchy(targetCls, "mIsShadeOrQsExpanded")
            hunEntryField = findFieldInHierarchy(hunEntryCls, "mEntry")

            val showCandidates = findMethodsInHierarchy(targetCls, "showNotification").filter { m ->
                m.parameterCount in 1..2 && m.parameterTypes[0].isAssignableFrom(entryCls)
            }
            hunShowNotifMethod = showCandidates.minByOrNull { it.parameterCount }
            hunRemoveNotifMethod = selectRemoveNotificationMethod(targetCls)

            for (showMethod in showCandidates) {
                runCatching {
                    module.hook(showMethod)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            headsUpManagerInstance = chain.thisObject
                            val entry = chain.getArg(0)
                            if (enabled && isIncomingCallNotification(entry)) {
                                extractEntryKey(entry)?.let { key ->
                                    userDismissedCallKeys.remove(key)
                                    shadeUnpinnedCallKeys.remove(key)
                                }
                            }
                            chain.proceed()
                        }
                }
            }

            for (unpinMethod in findMethodsInHierarchy(baseHunCls, "unpinAll")) {
                if (unpinMethod.parameterCount <= 1) {
                    runCatching {
                        module.hook(unpinMethod)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val mgr = chain.thisObject
                                headsUpManagerInstance = mgr
                                if (enabled && mgr != null) {
                                    captureActiveCallsBeforeUnpin(mgr)
                                }
                                chain.proceed()
                            }
                    }
                }
            }

            phoneHunCls?.let { hookDirectShadeExpanded(it) }
            module.log(Log.INFO, TAG, "Hooked BaseHeadsUpManager / HeadsUpManagerPhone call persistence (OS 5)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "HeadsUpManager hook skipped (OS 5/6/7): ${err.message}")
        }
    }

    private fun selectRemoveNotificationMethod(cls: Class<*>): Method? {
        val candidates = findMethodsInHierarchy(cls, "removeNotification").filter { m ->
            m.parameterCount >= 2 && m.parameterTypes[0] == String::class.java
        }
        // Prefer canonical overloads in descending specificity across OS 6, OS 7, and OS 5
        return candidates.firstOrNull { m ->
            val p = m.parameterTypes
            p.size == 3 && p[1] == String::class.java && p[2] == Boolean::class.javaPrimitiveType
        } ?: candidates.firstOrNull { m ->
            val p = m.parameterTypes
            p.size == 3 && p[1] == Boolean::class.javaPrimitiveType && p[2] == String::class.java
        } ?: candidates.firstOrNull { m ->
            val p = m.parameterTypes
            p.size == 4 && p[1] == Boolean::class.javaPrimitiveType &&
                p[2] == Boolean::class.javaPrimitiveType && p[3] == String::class.java
        } ?: candidates.firstOrNull { m ->
            val p = m.parameterTypes
            p.size == 3 && p[1] == Boolean::class.javaPrimitiveType && p[2] == Boolean::class.javaPrimitiveType
        } ?: candidates.firstOrNull { m ->
            val p = m.parameterTypes
            p.size == 2 && p[1] == Boolean::class.javaPrimitiveType
        }
    }

    private fun hookDirectShadeExpanded(hunCls: Class<*>): Boolean {
        val methods = findMethodsInHierarchy(hunCls, "onShadeOrQsExpanded").filter { it.parameterCount == 1 }
        if (methods.isEmpty()) return false
        var hooked = false
        for (onExpandedMethod in methods) {
            runCatching {
                module.hook(onExpandedMethod)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val mgr = chain.thisObject
                        val wasExpanded = runCatching {
                            mgr?.let { hunShadeExpandedField?.getBoolean(it) } ?: false
                        }.getOrDefault(false)
                        val res = chain.proceed()
                        val nowExpanded = runCatching {
                            mgr?.let { hunShadeExpandedField?.getBoolean(it) } ?: false
                        }.getOrDefault(false)

                        if (enabled && mgr != null && wasExpanded && !nowExpanded && shadeUnpinnedCallKeys.isNotEmpty()) {
                            headsUpManagerInstance = mgr
                            mainHandler.postDelayed({ restoreUnpinnedCallsIfAlive(mgr) }, 160L)
                        }
                        res
                    }
                hooked = true
            }
        }
        return hooked
    }

    private fun findFieldInHierarchy(startCls: Class<*>, name: String): Field? {
        var cur: Class<*>? = startCls
        while (cur != null && cur != Any::class.java) {
            val f = runCatching { cur.getDeclaredField(name).apply { isAccessible = true } }.getOrNull()
            if (f != null) return f
            cur = cur.superclass
        }
        return null
    }

    private fun findFieldByTypeInHierarchy(startCls: Class<*>, targetType: Class<*>): Field? {
        var cur: Class<*>? = startCls
        while (cur != null && cur != Any::class.java) {
            val f = cur.declaredFields.firstOrNull { targetType.isAssignableFrom(it.type) }
                ?.apply { isAccessible = true }
            if (f != null) return f
            cur = cur.superclass
        }
        return null
    }

    private fun findMethodsInHierarchy(startCls: Class<*>, name: String): List<Method> {
        val out = ArrayList<Method>()
        val seen = HashSet<String>()
        var cur: Class<*>? = startCls
        while (cur != null && cur != Any::class.java) {
            for (m in cur.declaredMethods) {
                if (m.name == name) {
                    val sig = "${m.name}(${m.parameterTypes.joinToString(",") { it.name }})"
                    if (seen.add(sig)) {
                        m.isAccessible = true
                        out.add(m)
                    }
                }
            }
            cur = cur.superclass
        }
        return out
    }

    private fun hookShadeExpandedConsumer(classLoader: ClassLoader, hunCls: Class<*>): Boolean {
        for (i in 0..15) {
            val lambdaName = "com.android.systemui.statusbar.notification.headsup.HeadsUpManagerImpl\$\$ExternalSyntheticLambda$i"
            val lambdaCls = runCatching { Class.forName(lambdaName, false, classLoader) }.getOrNull()
                ?: continue
            if (!Consumer::class.java.isAssignableFrom(lambdaCls)) continue
            val mgrField = lambdaCls.declaredFields.firstOrNull { it.type == hunCls }
                ?.apply { isAccessible = true }
                ?: continue
            val acceptMethod = runCatching {
                lambdaCls.getDeclaredMethod("accept", Any::class.java)
            }.getOrNull() ?: continue

            module.hook(acceptMethod)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val mgr = runCatching { mgrField.get(chain.thisObject) }.getOrNull()
                    val wasExpanded = runCatching {
                        mgr?.let { hunShadeExpandedField?.getBoolean(it) } ?: false
                    }.getOrDefault(false)
                    val res = chain.proceed()
                    val nowExpanded = runCatching {
                        mgr?.let { hunShadeExpandedField?.getBoolean(it) } ?: false
                    }.getOrDefault(false)

                    if (enabled && mgr != null && wasExpanded && !nowExpanded && shadeUnpinnedCallKeys.isNotEmpty()) {
                        headsUpManagerInstance = mgr
                        mainHandler.postDelayed({ restoreUnpinnedCallsIfAlive(mgr) }, 160L)
                    }
                    res
                }
            module.log(Log.INFO, TAG, "Hooked shade-collapse listener on $lambdaName")
            return true
        }
        return false
    }

    private fun captureActiveCallsBeforeUnpin(mgr: Any) {
        val map = runCatching { hunEntryMapField?.get(mgr) as? Map<*, *> }.getOrNull() ?: return
        for ((k, v) in map) {
            val key = k as? String ?: continue
            if (key in userDismissedCallKeys) continue
            val entry = runCatching { v?.let { hunEntryField?.get(it) } }.getOrNull() ?: continue
            if (!isIncomingCallNotification(entry)) continue

            // If user explicitly swiped up on the HUN, Vivo sets row.mUserReleaseHeadsUp = true
            val row = runCatching { entryRowField?.get(entry) }.getOrNull()
            val userReleased = runCatching {
                row?.let { rowUserReleaseHunField?.getBoolean(it) } ?: false
            }.getOrDefault(false)
            if (userReleased) {
                userDismissedCallKeys.add(key)
                shadeUnpinnedCallKeys.remove(key)
                continue
            }
            shadeUnpinnedCallKeys[key] = entry
        }
    }

    private fun restoreUnpinnedCallsIfAlive(mgr: Any) {
        if (!enabled) {
            shadeUnpinnedCallKeys.clear()
            return
        }
        val stillExpanded = runCatching { hunShadeExpandedField?.getBoolean(mgr) ?: false }.getOrDefault(false)
        if (stillExpanded) return

        val snapshot = HashMap(shadeUnpinnedCallKeys)
        shadeUnpinnedCallKeys.clear()
        if (snapshot.isEmpty()) return

        val currentMap = runCatching { hunEntryMapField?.get(mgr) as? Map<*, *> }.getOrNull()
        val pipeline = runCatching { hunNotifPipelineField?.get(mgr) }.getOrNull()
        val getEntryMethod = pipeline?.let { p ->
            runCatching { p.javaClass.getMethod("getEntry", String::class.java) }.getOrNull()
        }
        val showMethod = hunShowNotifMethod ?: return

        for ((key, savedEntry) in snapshot) {
            if (key in userDismissedCallKeys) continue
            if (currentMap?.containsKey(key) == true) continue

            val liveEntry = if (pipeline != null && getEntryMethod != null) {
                runCatching { getEntryMethod.invoke(pipeline, key) }.getOrNull()
            } else {
                savedEntry
            }
            if (liveEntry == null || !isIncomingCallNotification(liveEntry)) continue

            runCatching {
                if (showMethod.parameterCount == 2) {
                    showMethod.invoke(mgr, liveEntry, false)
                } else {
                    showMethod.invoke(mgr, liveEntry)
                }
                module.log(Log.INFO, TAG, "Re-pinned active call heads-up after shade close: $key")
            }
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookExpandableNotificationRow(classLoader: ClassLoader) {
        runCatching {
            val rowCls = Class.forName(
                "com.android.systemui.statusbar.notification.row.ExpandableNotificationRow",
                false,
                classLoader,
            )
            rowEntryField = findFieldInHierarchy(rowCls, "mEntry")
            rowIsHeadsUpField = findFieldInHierarchy(rowCls, "mIsHeadsUp")
            rowUserReleaseHunField = findFieldInHierarchy(rowCls, "mUserReleaseHeadsUp")
            rowHeadsUpMgrField = findFieldInHierarchy(rowCls, "mHeadsUpManager")

            // Fix #3: Disable OriginOS Freeform / Small Window drag-launch on incoming call rows
            val supportFreeform = rowCls.getDeclaredMethod("supportFreeFormMode")
            module.hook(supportFreeform)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (enabled) {
                        val entry = runCatching { rowEntryField?.get(chain.thisObject) }.getOrNull()
                        if (isIncomingCallNotification(entry)) {
                            return@intercept false
                        }
                    }
                    chain.proceed()
                }

            module.log(Log.INFO, TAG, "Hooked ExpandableNotificationRow.supportFreeFormMode()")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "ExpandableNotificationRow hook skipped: ${err.message}")
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookNotificationSwipeHelper(classLoader: ClassLoader) {
        runCatching {
            val swipeCls = Class.forName(
                "com.android.systemui.statusbar.notification.stack.NotificationSwipeHelper",
                false,
                classLoader,
            )
            val rowCls = Class.forName(
                "com.android.systemui.statusbar.notification.row.ExpandableNotificationRow",
                false,
                classLoader,
            )

            // Fix #2: Swiping horizontally on a floating call HUN only hides the HUN, keeping the notification in Shade!
            // Scan both NotificationSwipeHelper and superclass SwipeHelper for OS 5 / OS 6 / OS 7 compatibility.
            var hooked = 0
            val targets = buildList {
                addAll(
                    findMethodsInHierarchy(swipeCls, "dismiss").filter { m ->
                        m.parameterCount >= 2 && View::class.java.isAssignableFrom(m.parameterTypes[0])
                    },
                )
                val dismissChildAll = findMethodsInHierarchy(swipeCls, "dismissChild").filter { m ->
                    m.parameterCount >= 2 && View::class.java.isAssignableFrom(m.parameterTypes[0])
                }
                // Prefer the 3-arg (View, float, boolean) entry point; fall back to others if renamed/refactored
                val threeArg = dismissChildAll.filter { it.parameterCount == 3 }
                if (threeArg.isNotEmpty()) {
                    addAll(threeArg)
                } else {
                    addAll(dismissChildAll.take(2))
                }
            }

            for (m in targets) {
                runCatching {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val view = chain.getArg(0) as? View
                            if (enabled && view != null && handleCallHunHorizontalSwipe(view, rowCls)) {
                                return@intercept null
                            }
                            chain.proceed()
                        }
                    hooked++
                }
            }

            if (hooked > 0) {
                module.log(Log.INFO, TAG, "Hooked NotificationSwipeHelper for call HUN swipe-to-hide ($hooked methods)")
            } else {
                module.log(Log.WARN, TAG, "NotificationSwipeHelper: no dismiss/dismissChild methods found")
            }
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "NotificationSwipeHelper hook skipped: ${err.message}")
        }
    }

    private fun handleCallHunHorizontalSwipe(view: View, rowCls: Class<*>): Boolean {
        if (!rowCls.isInstance(view)) return false
        val isHun = runCatching { rowIsHeadsUpField?.getBoolean(view) ?: false }.getOrDefault(false)
        if (!isHun) return false

        val entry = runCatching { rowEntryField?.get(view) }.getOrNull() ?: return false
        if (!isIncomingCallNotification(entry)) return false

        val key = extractEntryKey(entry) ?: return false
        val mgr = runCatching { rowHeadsUpMgrField?.get(view) }.getOrNull()
            ?: headsUpManagerInstance
            ?: return false
        val removeMethod = hunRemoveNotifMethod ?: return false

        userDismissedCallKeys.add(key)
        shadeUnpinnedCallKeys.remove(key)

        runCatching {
            val paramTypes = removeMethod.parameterTypes
            when {
                paramTypes.size == 4 && paramTypes[1] == Boolean::class.javaPrimitiveType &&
                    paramTypes[2] == Boolean::class.javaPrimitiveType && paramTypes[3] == String::class.java -> {
                    // OS 7 / AOSP 17: removeNotification(String key, boolean releaseImmediately, boolean animate, String reason)
                    removeMethod.invoke(mgr, key, true, true, "userSwipeCallHun")
                }
                paramTypes.size == 3 && paramTypes[1] == String::class.java -> {
                    // OS 6: removeNotification(String key, String reason, boolean ignoreEarliestRemovalTime)
                    removeMethod.invoke(mgr, key, "userSwipeCallHun", true)
                }
                paramTypes.size == 3 && paramTypes[1] == Boolean::class.javaPrimitiveType &&
                    paramTypes[2] == String::class.java -> {
                    // OS 7 / AOSP 17: removeNotification(String key, boolean releaseImmediately, String reason)
                    removeMethod.invoke(mgr, key, true, "userSwipeCallHun")
                }
                paramTypes.size == 3 -> {
                    // OS 5 HeadsUpManagerPhone: removeNotification(String key, boolean releaseImmediately, boolean animate)
                    removeMethod.invoke(mgr, key, true, true)
                }
                else -> {
                    // OS 5 BaseHeadsUpManager: removeNotification(String key, boolean releaseImmediately)
                    removeMethod.invoke(mgr, key, true)
                }
            }
        }
        // Reset horizontal translation/alpha so the row looks normal inside the Notification Shade
        view.post {
            view.translationX = 0f
            view.alpha = 1f
        }
        module.log(Log.INFO, TAG, "Hid call HUN without deleting shade notification: $key")
        return true
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookCallTemplateExpandButton(classLoader: ClassLoader) {
        runCatching {
            val wrapperCls = Class.forName(
                "com.android.systemui.statusbar.notification.row.wrapper.NotificationCallTemplateViewWrapper",
                false,
                classLoader,
            )
            val rowCls = Class.forName(
                "com.android.systemui.statusbar.notification.row.ExpandableNotificationRow",
                false,
                classLoader,
            )
            val expandBtnField = wrapperCls.getDeclaredField("expandBtn").apply { isAccessible = true }

            val onUpdated = wrapperCls.getDeclaredMethod("onContentUpdated", rowCls)
            module.hook(onUpdated)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val res = chain.proceed()
                    if (enabled) {
                        val btn = runCatching { expandBtnField.get(chain.thisObject) as? View }.getOrNull()
                        if (btn != null) {
                            styleCallExpandButtonToMatchVivo(btn)
                            btn.post { styleCallExpandButtonToMatchVivo(btn) }
                        }
                    }
                    res
                }

            module.log(Log.INFO, TAG, "Hooked NotificationCallTemplateViewWrapper expand chevron styling")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "NotificationCallTemplateViewWrapper hook skipped: ${err.message}")
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun styleCallExpandButtonToMatchVivo(expandBtn: View) {
        runCatching {
            val cls = expandBtn.javaClass
            val pillView = runCatching {
                cls.getDeclaredField("mPillView").apply { isAccessible = true }.get(expandBtn) as? View
            }.getOrNull()
            val iconView = runCatching {
                cls.getDeclaredField("mIconView").apply { isAccessible = true }.get(expandBtn) as? ImageView
            }.getOrNull()

            // Remove AOSP's solid white pill background so it blends seamlessly with OriginOS cards
            pillView?.let { pill ->
                pill.background = null
                pill.backgroundTintList = null
            }

            // Tint chevron arrow to match OriginOS's subtle secondary chevron on normal notifications
            val isNight = (expandBtn.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            val chevronColor = if (isNight) {
                Color.argb(0x99, 0xFF, 0xFF, 0xFF)
            } else {
                Color.argb(0x88, 0x00, 0x00, 0x00)
            }
            iconView?.let { icon ->
                icon.clearColorFilter()
                icon.setColorFilter(chevronColor, PorterDuff.Mode.SRC_IN)
            }
        }
    }

    private fun resolveProviderFields(providerCls: Class<*>): Pair<Field?, Field?> {
        return providerFieldsCache.getOrPut(providerCls) {
            val pmField = findFieldInHierarchy(providerCls, "mPowerManager")
                ?: findFieldInHierarchy(providerCls, "powerManager")
                ?: findFieldByTypeInHierarchy(providerCls, PowerManager::class.java)
            val sbField = findFieldInHierarchy(providerCls, "mStatusBarStateController")
                ?: findFieldInHierarchy(providerCls, "statusBarStateController")
                ?: providerCls.declaredFields.firstOrNull {
                    it.type.simpleName.contains("StatusBarStateController", ignoreCase = true)
                }?.apply { isAccessible = true }
            pmField to sbField
        }
    }

    private fun isDeviceAwakeAndUnlocked(providerObj: Any?): Boolean {
        if (providerObj == null) return false
        val (pmField, sbField) = resolveProviderFields(providerObj.javaClass)
        val pm = runCatching { pmField?.get(providerObj) as? PowerManager }.getOrNull()
            ?: return false
        if (!pm.isInteractive) return false

        val sbCtrl = runCatching { sbField?.get(providerObj) }.getOrNull()
            ?: return false

        val dreamingM = isDreamingMethod ?: sbCtrl.javaClass.getMethod("isDreaming").also {
            isDreamingMethod = it
        }
        val dozingM = isDozingMethod ?: sbCtrl.javaClass.getMethod("isDozing").also {
            isDozingMethod = it
        }
        val stateM = getStateMethod ?: sbCtrl.javaClass.getMethod("getState").also {
            getStateMethod = it
        }

        val dreaming = runCatching { dreamingM.invoke(sbCtrl) as? Boolean ?: false }.getOrDefault(false)
        val dozing = runCatching { dozingM.invoke(sbCtrl) as? Boolean ?: false }.getOrDefault(false)
        val state = runCatching { stateM.invoke(sbCtrl) as? Int ?: 1 }.getOrDefault(1)

        return !dreaming && !dozing && state != 1
    }

    private fun isIncomingCallNotification(entry: Any?): Boolean {
        if (entry == null) return false
        val sbn = extractStatusBarNotification(entry) ?: return false
        val notif = sbn.notification ?: return false
        if (notif.fullScreenIntent == null) return false

        if (notif.category == Notification.CATEGORY_ALARM) return false

        val pkg = sbn.packageName.orEmpty()
        if (pkg in EXCLUDED_PACKAGES) return false

        if (pkg in KNOWN_VOIP_PACKAGES) return true

        if (!includeAllCallApps) return false

        if (notif.category == Notification.CATEGORY_CALL) return true
        val template = notif.extras?.getString(Notification.EXTRA_TEMPLATE)
        if (template != null && template.contains("CallStyle", ignoreCase = true)) {
            return true
        }
        return false
    }

    private fun extractStatusBarNotification(entry: Any): StatusBarNotification? {
        entrySbnField?.let { f ->
            return runCatching { f.get(entry) as? StatusBarNotification }.getOrNull()
        }
        return runCatching {
            val m = entry.javaClass.getMethod("getSbn")
            m.invoke(entry) as? StatusBarNotification
        }.getOrNull()
    }

    private fun extractEntryKey(entry: Any?): String? {
        if (entry == null) return null
        entryKeyField?.let { f ->
            return runCatching { f.get(entry) as? String }.getOrNull()
        }
        return runCatching {
            entry.javaClass.getMethod("getKey").invoke(entry) as? String
        }.getOrNull()
    }

    companion object {
        private const val TAG = "OriginHooks/CallBanner"

        private val KNOWN_VOIP_PACKAGES = setOf(
            "com.zing.zalo",
            "com.facebook.orca",
            "com.facebook.mlite",
            "com.facebook.katana",
            "org.telegram.messenger",
            "org.telegram.messenger.web",
            "org.thunderdog.challegram",
            "com.whatsapp",
            "com.whatsapp.w4b",
            "com.viber.voip",
            "com.discord",
            "jp.naver.line.android",
            "com.tencent.mm",
            "com.microsoft.teams",
            "com.skype.raider",
            "us.zoom.videomeetings",
            "com.google.android.apps.tachyon",
            "org.thoughtcrime.securesms",
            "com.instagram.android",
            "com.snapchat.android",
        )

        private val EXCLUDED_PACKAGES = setOf(
            "com.android.deskclock",
            "com.google.android.deskclock",
            "com.android.BBKClock",
            "com.vivo.alarmclock",
        )
    }
}
