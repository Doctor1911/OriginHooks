package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.SystemClock
import android.provider.Settings
import android.text.format.Formatter
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.GregorianCalendar
import java.util.concurrent.ExecutorService

/**
 * Feature #7: Adds Wi-Fi data usage display (Today only, or Today + This Month) alongside
 * Mobile Data (4G/5G) at the bottom of the OriginOS Notification Center (VivoFlowDisplayView).
 *
 * Behavior when enabled:
 * - Only Wi-Fi connected (mobile data off)  -> shows Wi-Fi line (if Wi-Fi toggle ON)
 * - Only Mobile data on (Wi-Fi off)         -> shows Mobile/SIM line(s) (if Mobile toggle ON)
 * - Both Wi-Fi + Mobile data on             -> shows both (Line 1: Wi-Fi, Line 2: Mobile/SIM),
 *                                              or whichever source(s) are enabled in settings.
 */
class SystemUiWifiFlowHook(
    private val module: XposedModule,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(
        FeatureRegistry.FEATURE_SYSTEMUI_WIFI_FLOW,
    )

    @Volatile private var nfcInstance: Any? = null
    @Volatile private var lastForceStatsUpdateElapsed = 0L

    private val captureActive = ThreadLocal<Boolean>()
    private val capturedFlow1 = ThreadLocal<String?>()
    private val capturedFlow2 = ThreadLocal<String?>()

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader) {
        runCatching {
            val nfcCls = Class.forName(NFC_CLASS, false, classLoader)
            val cmdQueueCls = Class.forName(VIVO_CMD_QUEUE_CLASS, false, classLoader)
            val flowRunnableCls = Class.forName("$NFC_CLASS\$FlowDataRunnable", false, classLoader)

            val fieldContext = findField(nfcCls, "mContext")
            val fieldWifiConn = findField(nfcCls, "mWIFIConn")
            val fieldMobileConn = findField(nfcCls, "mMobileConn")
            val fieldSubs = findField(nfcCls, "mSubscriptionInfos")
            val fieldCmdQueue = findField(nfcCls, "mVivoCommandQueue")
            val fieldFlowSwitch = findField(nfcCls, "mFlowDataSwitchState")
            val fieldPool = findField(nfcCls, "mFlowDataThreadPoolEx")
            val fieldFlowRunnable = findField(nfcCls, "mFlowDataRunnable")
            val fieldPanelState = findField(nfcCls, "mPanelState")
            val fieldScreenOn = findField(nfcCls, "mScreenOn")
            val fieldOuterNfc = findField(flowRunnableCls, "this$0")

            val calcFlowMethod = cmdQueueCls.getDeclaredMethod(
                "calculateSimcardFlow",
                String::class.java,
                String::class.java,
            ).apply { isAccessible = true }

            // Capture NetworkFlowController instance on constructor / start()
            for (ctor in nfcCls.declaredConstructors) {
                module.hook(ctor)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        nfcInstance = chain.thisObject
                        res
                    }
            }
            runCatching {
                val startMethod = nfcCls.getDeclaredMethod("start")
                module.hook(startMethod)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        nfcInstance = chain.thisObject
                        chain.proceed()
                    }
            }

            // Intercept VivoCommandQueue.calculateSimcardFlow while our FlowDataRunnable wrapper
            // captures stock mobile SIM strings so we don't flash intermediate values.
            module.hook(calcFlowMethod)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (captureActive.get() == true) {
                        capturedFlow1.set(chain.getArg(0) as? String)
                        capturedFlow2.set(chain.getArg(1) as? String)
                        return@intercept null
                    }
                    chain.proceed()
                }

            // Hook FlowDataRunnable.run() to combine Wi-Fi + Mobile data lines per user settings
            val runMethod = flowRunnableCls.getDeclaredMethod("run")
            module.hook(runMethod)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (!isEnabled()) {
                        return@intercept chain.proceed()
                    }
                    val runnableObj = chain.thisObject
                    val nfc = fieldOuterNfc?.get(runnableObj) ?: nfcInstance
                    if (nfc == null) {
                        return@intercept chain.proceed()
                    }
                    nfcInstance = nfc

                    val ctx = fieldContext?.get(nfc) as? Context
                    val cmdQueue = fieldCmdQueue?.get(nfc)
                    if (ctx == null || cmdQueue == null) {
                        return@intercept chain.proceed()
                    }

                    val wifiConn = fieldWifiConn?.getBoolean(nfc) == true
                    val subsSize = (fieldSubs?.get(nfc) as? List<*>)?.size ?: 0
                    val mobileDataSetting = runCatching {
                        Settings.Global.getInt(ctx.contentResolver, "mobile_data", 0) == 1
                    }.getOrDefault(false)
                    val mobileConn = (fieldMobileConn?.getBoolean(nfc) == true) || (mobileDataSetting && subsSize > 0)

                    val showWifi = isShowWifiEnabled()
                    val showMobile = isShowMobileEnabled()
                    val wantWifi = wifiConn && showWifi
                    val wantMobile = mobileConn && showMobile

                    if (!wantWifi && !wantMobile) {
                        calcFlowMethod.invoke(cmdQueue, null, null)
                        return@intercept null
                    }

                    var simLine1: String? = null
                    var simLine2: String? = null

                    if (wantMobile) {
                        val origSwitch = fieldFlowSwitch?.getBoolean(nfc) == true
                        try {
                            fieldFlowSwitch?.setBoolean(nfc, true)
                            captureActive.set(true)
                            capturedFlow1.set(null)
                            capturedFlow2.set(null)
                            chain.proceed()
                            simLine1 = capturedFlow1.get()
                            simLine2 = capturedFlow2.get()
                        } finally {
                            captureActive.set(false)
                            fieldFlowSwitch?.setBoolean(nfc, origSwitch)
                        }
                    }

                    val wifiLine = if (wantWifi) {
                        buildWifiFlowString(ctx, classLoader, isPeriodBoth())
                    } else {
                        null
                    }

                    val out1: String?
                    val out2: String?
                    when {
                        wantWifi && wantMobile -> {
                            val mobilePrimary = simLine1?.takeIf { it.isNotBlank() }
                                ?: simLine2?.takeIf { it.isNotBlank() }
                            out1 = wifiLine
                            out2 = mobilePrimary
                        }
                        wantWifi -> {
                            out1 = wifiLine
                            out2 = null
                        }
                        else -> {
                            out1 = simLine1
                            out2 = simLine2
                        }
                    }

                    calcFlowMethod.invoke(cmdQueue, out1, out2)
                    null
                }

            // Ensure FlowDataRunnable still fires on shade expand / stats update even if Vivo's
            // stock "Show data usage" system setting (mFlowDataSwitchState) is OFF.
            runCatching {
                val receiverCls = Class.forName("$NFC_CLASS\$3", false, classLoader)
                val rxOuter = findField(receiverCls, "this$0")
                val onReceive = receiverCls.getDeclaredMethod(
                    "onReceive",
                    Context::class.java,
                    Intent::class.java,
                )
                module.hook(onReceive)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        if (!isEnabled()) return@intercept res
                        val nfc = rxOuter?.get(chain.thisObject) ?: return@intercept res
                        nfcInstance = nfc
                        val intent = chain.getArg(1) as? Intent ?: return@intercept res
                        val action = intent.action
                        val stockSwitchOn = fieldFlowSwitch?.getBoolean(nfc) == true
                        if (!stockSwitchOn) {
                            val shouldTrigger = when (action) {
                                "vivo.intent.action.STATUS_BAR_STATE_CHANGED" ->
                                    intent.getStringExtra("state") == "expand"
                                "com.android.server.action.NETWORK_STATS_UPDATED" ->
                                    (fieldPanelState?.getBoolean(nfc) == true) &&
                                        (fieldScreenOn?.getBoolean(nfc) == true)
                                else -> false
                            }
                            if (shouldTrigger) {
                                triggerFlowRefresh(nfc, fieldPool, fieldFlowRunnable)
                            }
                        }
                        res
                    }
            }.onFailure { err ->
                module.log(Log.WARN, TAG, "mFlowDataReceiver hook skipped", err)
            }

            // Trigger immediate refresh when Wi-Fi state changes while shade may be open
            runCatching {
                for (m in nfcCls.declaredMethods) {
                    if (m.name == "setWifiIndicators") {
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val nfc = chain.thisObject
                                nfcInstance = nfc
                                val before = fieldWifiConn?.getBoolean(nfc) == true
                                val res = chain.proceed()
                                val after = fieldWifiConn?.getBoolean(nfc) == true
                                if (isEnabled() && before != after && fieldPanelState?.getBoolean(nfc) == true) {
                                    triggerFlowRefresh(nfc, fieldPool, fieldFlowRunnable)
                                }
                                res
                            }
                    }
                }
            }

            module.log(Log.INFO, TAG, "Installed SystemUiWifiFlowHook")
        }.onFailure { err ->
            module.log(Log.ERROR, TAG, "Failed to install SystemUiWifiFlowHook", err)
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null || key == enabledKey || key.startsWith("wifi_flow_")) {
            val nfc = nfcInstance ?: return
            runCatching {
                val nfcCls = nfc.javaClass
                val fieldPool = findField(nfcCls, "mFlowDataThreadPoolEx")
                val fieldFlowRunnable = findField(nfcCls, "mFlowDataRunnable")
                triggerFlowRefresh(nfc, fieldPool, fieldFlowRunnable)
            }
        }
    }

    fun exportState(out: MutableMap<String, Any>) {
        nfcInstance?.let { out["wifi_flow_nfc"] = it }
    }

    fun restoreState(saved: Map<*, *>) {
        nfcInstance = saved["wifi_flow_nfc"]
    }

    private fun triggerFlowRefresh(nfc: Any, fieldPool: Field?, fieldFlowRunnable: Field?) {
        runCatching {
            val runnable = fieldFlowRunnable?.get(nfc) as? Runnable ?: return
            val pool = fieldPool?.get(nfc) as? ExecutorService
            if (pool != null) {
                pool.execute(runnable)
            } else {
                Thread(runnable, "OriginHooks-WifiFlow").start()
            }
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun buildWifiFlowString(
        context: Context,
        classLoader: ClassLoader,
        includeMonth: Boolean,
    ): String? = runCatching {
        val mgrCls = Class.forName(VIVO_STATS_MGR_CLASS, false, classLoader)
        val tplCls = Class.forName(VIVO_NET_TEMPLATE_CLASS, false, classLoader)

        val getInstance = mgrCls.getMethod("getInstance", Context::class.java)
        val mgr = getInstance.invoke(null, context) ?: return@runCatching null

        val sessionField = findField(mgrCls, "mStatsSession")
        if (sessionField?.get(mgr) == null) {
            mgrCls.getDeclaredMethod("openStatsSession").apply { isAccessible = true }.invoke(mgr)
        }

        // Throttle forceUpdate to once every 3s for fresh Wi-Fi counters
        val nowElapsed = SystemClock.elapsedRealtime()
        if (nowElapsed - lastForceStatsUpdateElapsed >= 3000L) {
            lastForceStatsUpdateElapsed = nowElapsed
            runCatching {
                val svcField = findField(mgrCls, "mStatsService")
                val svc = svcField?.get(mgr)
                svc?.javaClass?.getMethod("forceUpdate")?.invoke(svc)
            }
        }

        val session = sessionField?.get(mgr)
        // OriginOS 5 exposes NetworkTemplate.buildTemplateWifiWildcard() directly;
        // OriginOS 6 wraps it via TARGET.getObjFunc(...)
        val wrappedTemplate = runCatching {
            tplCls.getMethod("buildTemplateWifiWildcard").invoke(null)
        }.getOrNull() ?: run {
            val targetField = tplCls.getField("TARGET")
            val compatTarget = targetField.get(null)
            val emptyClassArray = emptyArray<Class<*>>()
            val emptyObjArray = emptyArray<Any>()
            val getObjFunc: Method = compatTarget.javaClass.getMethod(
                "getObjFunc",
                Any::class.java,
                String::class.java,
                emptyClassArray.javaClass,
                emptyObjArray.javaClass,
            )
            val rawWifiTemplate = getObjFunc.invoke(
                compatTarget,
                null,
                "buildTemplateWifiWildcard",
                emptyClassArray,
                emptyObjArray,
            ) ?: return@runCatching null
            tplCls.getConstructor(Any::class.java).newInstance(rawWifiTemplate)
        }

        val getSummaryMethod = session?.let { s ->
            runCatching {
                s.javaClass.getDeclaredMethod(
                    "getDeviceSummaryForNetwork",
                    tplCls,
                    Long::class.javaPrimitiveType,
                    Long::class.javaPrimitiveType,
                ).apply { isAccessible = true }
            }.getOrNull()
        }
        val queryPeriodMethod = runCatching {
            mgrCls.getMethod(
                "queryPeriodUsage",
                tplCls,
                Long::class.javaPrimitiveType,
                Long::class.javaPrimitiveType,
            )
        }.getOrNull()
        if (getSummaryMethod == null && queryPeriodMethod == null) return@runCatching null

        val now = System.currentTimeMillis()
        val calToday = GregorianCalendar().apply {
            timeInMillis = now
            set(GregorianCalendar.HOUR_OF_DAY, 0)
            set(GregorianCalendar.MINUTE, 0)
            set(GregorianCalendar.SECOND, 0)
            set(GregorianCalendar.MILLISECOND, 0)
        }
        val todayStart = calToday.timeInMillis
        val todayEnd = todayStart + 86_399_999L

        val todayBytes = queryBytes(getSummaryMethod, session, queryPeriodMethod, mgr, wrappedTemplate, todayStart, todayEnd)
        val todayFormatted = formatBytes(context, classLoader, todayBytes)
        val todayLabel = formatLocalizedUsage(context, "vivo_flow_data_used_today_info", todayFormatted, "Today: %s")

        if (!includeMonth) {
            return@runCatching "Wi-Fi  $todayLabel"
        }

        val calMonth = GregorianCalendar().apply {
            timeInMillis = now
            set(GregorianCalendar.DAY_OF_MONTH, 1)
            set(GregorianCalendar.HOUR_OF_DAY, 0)
            set(GregorianCalendar.MINUTE, 0)
            set(GregorianCalendar.SECOND, 0)
            set(GregorianCalendar.MILLISECOND, 0)
        }
        val monthStart = calMonth.timeInMillis
        val monthBytes = queryBytes(getSummaryMethod, session, queryPeriodMethod, mgr, wrappedTemplate, monthStart, now)
        val monthFormatted = formatBytes(context, classLoader, monthBytes)
        val monthLabel = formatLocalizedUsage(context, "vivo_flow_data_used_this_month", monthFormatted, "Month: %s")

        "Wi-Fi  $todayLabel  $monthLabel"
    }.onFailure { err ->
        module.log(Log.WARN, TAG, "buildWifiFlowString error", err)
    }.getOrNull()

    private fun queryBytes(
        getSummaryMethod: Method?,
        session: Any?,
        queryPeriodMethod: Method?,
        mgr: Any,
        wrappedTemplate: Any,
        startMs: Long,
        endMs: Long,
    ): Long {
        if (getSummaryMethod != null && session != null) {
            val fromSession = runCatching {
                val statsObj = getSummaryMethod.invoke(session, wrappedTemplate, startMs, endMs) ?: return@runCatching null
                val getValues = statsObj.javaClass.methods.firstOrNull {
                    it.name == "getValues" && it.parameterCount == 2
                } ?: return@runCatching null
                val entry = getValues.invoke(statsObj, 0, null) ?: return@runCatching null
                val rx = (entry.javaClass.getMethod("getRxBytes").invoke(entry) as? Long) ?: 0L
                val tx = (entry.javaClass.getMethod("getTxBytes").invoke(entry) as? Long) ?: 0L
                (rx + tx).coerceAtLeast(0L)
            }.getOrNull()
            if (fromSession != null) return fromSession
        }
        if (queryPeriodMethod != null) {
            val fromMgr = runCatching {
                (queryPeriodMethod.invoke(mgr, wrappedTemplate, startMs, endMs) as? Long)?.coerceAtLeast(0L)
            }.getOrNull()
            if (fromMgr != null) return fromMgr
        }
        return 0L
    }

    private fun formatBytes(context: Context, classLoader: ClassLoader, bytes: Long): String {
        val formatted = runCatching {
            val fmtCls = Class.forName(VIVO_DATA_FORMATTER_CLASS, false, classLoader)
            // OS 6: getVivoDataUsageTest(Context, long)
            runCatching {
                val m = fmtCls.getMethod("getVivoDataUsageTest", Context::class.java, Long::class.javaPrimitiveType)
                (m.invoke(null, context, bytes) as? String)?.takeIf { it.isNotBlank() }
            }.getOrNull()
                // OS 5: getVivoDataUsageTest(long, Context) (reversed parameter order)
                ?: runCatching {
                    val m = fmtCls.getMethod("getVivoDataUsageTest", Long::class.javaPrimitiveType, Context::class.java)
                    (m.invoke(null, bytes, context) as? String)?.takeIf { it.isNotBlank() }
                }.getOrNull()
                // Fallback: DataFormatter.format(Context, long)
                ?: runCatching {
                    val m = fmtCls.getMethod("format", Context::class.java, Long::class.javaPrimitiveType)
                    (m.invoke(null, context, bytes) as? String)?.takeIf { it.isNotBlank() }
                }.getOrNull()
        }.getOrNull()
        return formatted ?: Formatter.formatShortFileSize(context, bytes)
    }

    @SuppressLint("DiscouragedApi")
    private fun formatLocalizedUsage(
        context: Context,
        resName: String,
        value: String,
        fallbackFormat: String,
    ): String {
        val resId = runCatching {
            context.resources.getIdentifier(resName, "string", context.packageName)
        }.getOrDefault(0)
        if (resId != 0) {
            return runCatching { context.resources.getString(resId, value) }
                .getOrDefault(String.format(fallbackFormat, value))
        }
        return String.format(fallbackFormat, value)
    }

    private fun findField(cls: Class<*>, name: String): Field? = runCatching {
        cls.getDeclaredField(name).apply { isAccessible = true }
    }.getOrNull()

    private fun isEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(enabledKey, false) == true
    }.getOrDefault(false)

    private fun isShowWifiEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(HookPreferences.KEY_WIFI_FLOW_SHOW_WIFI, true) ?: true
    }.getOrDefault(true)

    private fun isShowMobileEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(HookPreferences.KEY_WIFI_FLOW_SHOW_MOBILE, true) ?: true
    }.getOrDefault(true)

    private fun isPeriodBoth(): Boolean = runCatching {
        prefsProvider()?.getString(
            HookPreferences.KEY_WIFI_FLOW_PERIOD_MODE,
            HookPreferences.WIFI_FLOW_PERIOD_BOTH,
        ) != HookPreferences.WIFI_FLOW_PERIOD_TODAY
    }.getOrDefault(true)

    companion object {
        private const val TAG = "OriginHooks/WifiFlow"
        private const val NFC_CLASS =
            "com.vivo.systemui.statusbar.network.controller.NetworkFlowController"
        private const val VIVO_CMD_QUEUE_CLASS =
            "com.vivo.systemui.statusbar.VivoCommandQueue"
        private const val VIVO_STATS_MGR_CLASS =
            "com.vivo.systemui.statusbar.network.info.VivoNetworkStatsManager"
        private const val VIVO_NET_TEMPLATE_CLASS =
            "com.vivo.systemui.statusbar.network.info.NetworkTemplate"
        private const val VIVO_DATA_FORMATTER_CLASS =
            "com.vivo.systemui.statusbar.network.info.DataFormatter"
    }
}
