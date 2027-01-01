package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.app.Application
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.Icon
import android.hardware.camera2.CameraManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.content.SharedPreferences
import android.util.Log
import android.widget.Toast
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.util.Collections
import java.util.Locale
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * System Events on Atomic Island (`com.android.systemui` + `com.vivo.systemuiplugin`,
 * Dual OriginOS 5 + OriginOS 6 + OriginOS 7).
 *
 * Adapted from NeOrigin's `SystemEventsIslandHook` (https://github.com/NeFaniZzz/NeOrigin,
 * Copyright (c) 2026 NeFaniZzz — NeOrigin Non-Commercial License).
 *
 * Displays live Atomic Island capsules for:
 * - Charging & FlashCharge status (progress ring + charge type)
 * - Bluetooth / TWS earphone connection + battery percentage
 * - Flashlight active indicator with 1-tap toggle off
 * - Privacy indicator when Microphone or Camera is in active use (`AppOpsManager`)
 *
 * Uses cross-version SuperX templates (`leftTemplate=1`, `rightTemplate=2/4`) verified on both
 * OriginOS 5 and OriginOS 6, and cleans up all receivers, AppOps watchers, and handlers on Hot Reload.
 */
class IslandSystemEventsHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_ISLAND_SYSTEM_EVENTS)

    @Volatile private var enabled: Boolean = false
    @Volatile private var chargingEnabled: Boolean = true
    @Volatile private var bluetoothEnabled: Boolean = true
    @Volatile private var flashlightEnabled: Boolean = true
    @Volatile private var privacyEnabled: Boolean = true
    @Volatile private var batteryStyle: String = HookPreferences.ISLAND_SYS_BATTERY_CIRCLE
    @Volatile private var lowBatteryEnabled: Boolean = false
    @Volatile private var lowBatteryLevel: Int = 20
    @Volatile private var lowBatteryAlertedForCycle: Boolean = false
    @Volatile private var lastPreviewTs: Long = 0L

    @Volatile private var context: Context? = null
    @Volatile private var notifManager: NotificationManager? = null
    @Volatile private var flashlightController: Any? = null
    @Volatile private var flashlightOn: Boolean = false
    @Volatile private var micActive: Boolean = false
    @Volatile private var camActive: Boolean = false
    @Volatile private var btGraceUntil: Long = 0L
    @Volatile private var lastBtShownKey: String? = null
    @Volatile private var lastBtShownMs: Long = 0L
    @Volatile private var lastPluggedState: Int = -1
    @Volatile private var unlockGraceUntil: Long = 0L
    @Volatile private var camSuppressedUntilInactive: Boolean = false
    @Volatile private var privacyState: Int = 0

    private var registeredReceiver: BroadcastReceiver? = null
    private var privacyListener: AppOpsManager.OnOpActiveChangedListener? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val nodeSeq = AtomicInteger(10_000)

    private val cancelChargingRunnable = Runnable {
        cancelSysNotif(NOTIF_ID_CHARGING)
    }
    private val cancelBluetoothRunnable = Runnable {
        cancelSysNotif(NOTIF_ID_BLUETOOTH)
    }
    private val cancelLowBatteryRunnable = Runnable {
        cancelSysNotif(NOTIF_ID_LOW_BATTERY)
    }
    private val privacyRefreshRunnable = Runnable { refreshPrivacyIsland() }
    private var pendingChargingIntent: Intent? = null
    private val delayedChargingRunnable = Runnable {
        val ctx = ensureContext() ?: return@Runnable
        val intent = pendingChargingIntent ?: runCatching {
            ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull() ?: return@Runnable
        if (enabled && chargingEnabled) {
            showChargingIsland(ctx, intent)
        }
    }

    @SuppressLint("PrivateApi")
    fun installSystemUi(cl: ClassLoader, isPrimaryProcess: Boolean) {
        activeInstance = this
        reloadConfig()
        btGraceUntil = SystemClock.elapsedRealtime() + 2_500L

        if (isPrimaryProcess) {
            hookApplicationOnCreate()
            ensureContext()
            hookBluetoothClasses(cl)
            hookPrivacyClasses(cl)
        }
        hookFlashlightClasses(cl)
        hookIslandClickClasses(cl)
    }

    fun installPlugin(cl: ClassLoader) {
        activeInstance = this
        reloadConfig()
        hookFlashlightClasses(cl)
        hookBluetoothClasses(cl)
        hookPrivacyClasses(cl)
        hookIslandClickClasses(cl)
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key != null &&
            key != enabledKey &&
            key != HookPreferences.KEY_ISLAND_SYS_CHARGING &&
            key != HookPreferences.KEY_ISLAND_SYS_BLUETOOTH &&
            key != HookPreferences.KEY_ISLAND_SYS_FLASHLIGHT &&
            key != HookPreferences.KEY_ISLAND_SYS_PRIVACY &&
            key != HookPreferences.KEY_ISLAND_SYS_BATTERY_STYLE &&
            key != HookPreferences.KEY_ISLAND_SYS_LOW_BATTERY &&
            key != HookPreferences.KEY_ISLAND_SYS_LOW_BATTERY_LEVEL &&
            key != HookPreferences.KEY_ISLAND_SYS_BATTERY_PREVIEW_TS
        ) {
            return
        }
        val wasChargingActive = enabled && chargingEnabled
        val prevLowLevel = lowBatteryLevel
        val prevPreviewTs = lastPreviewTs
        reloadConfig()
        if (lowBatteryLevel != prevLowLevel) {
            lowBatteryAlertedForCycle = false
        }
        if (!enabled || !flashlightEnabled) hideFlashlightIsland()
        refreshPrivacyIsland()
        if (!enabled || !lowBatteryEnabled) cancelSysNotif(NOTIF_ID_LOW_BATTERY)

        val ctx = ensureContext()
        if (ctx != null && registeredReceiver != null) {
            if (enabled &&
                (key == HookPreferences.KEY_ISLAND_SYS_BATTERY_PREVIEW_TS || key == null) &&
                lastPreviewTs > 0L && lastPreviewTs != prevPreviewTs
            ) {
                showBatteryPreviewIsland(ctx)
                return
            }
            if (!wasChargingActive && enabled && chargingEnabled) {
                val sticky = runCatching {
                    ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                }.getOrNull()
                val plugged = sticky?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
                if (plugged > 0 && sticky != null) {
                    showChargingIsland(ctx, sticky)
                }
            }
        }
    }

    fun cleanupForHotReload() {
        enabled = false
        lowBatteryAlertedForCycle = false
        pendingChargingIntent = null
        unlockGraceUntil = 0L
        camSuppressedUntilInactive = false
        mainHandler.removeCallbacksAndMessages(null)
        hidePrivacyIsland()
        val ctx = context
        registeredReceiver?.let { r ->
            runCatching { ctx?.unregisterReceiver(r) }
        }
        registeredReceiver = null
        privacyListener?.let { listener ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                runCatching {
                    val appOps = ctx?.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
                    appOps?.stopWatchingActive(listener)
                }
            }
        }
        privacyListener = null
        if (activeInstance === this) {
            activeInstance = null
        }
    }

    @SuppressLint("PrivateApi")
    private fun ensureContext(): Context? {
        context?.let { return it }
        val app = runCatching {
            val at = Class.forName("android.app.ActivityThread")
            at.getMethod("currentApplication").invoke(null) as? Application
        }.getOrNull()
        if (app != null) {
            initContext(app)
        }
        return context
    }

    private fun reloadConfig() {
        val prefs = runCatching { prefsProvider() }.getOrNull() ?: return
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        chargingEnabled = runCatching { prefs.getBoolean(HookPreferences.KEY_ISLAND_SYS_CHARGING, true) }.getOrDefault(true)
        bluetoothEnabled = runCatching { prefs.getBoolean(HookPreferences.KEY_ISLAND_SYS_BLUETOOTH, true) }.getOrDefault(true)
        flashlightEnabled = runCatching { prefs.getBoolean(HookPreferences.KEY_ISLAND_SYS_FLASHLIGHT, true) }.getOrDefault(true)
        privacyEnabled = runCatching { prefs.getBoolean(HookPreferences.KEY_ISLAND_SYS_PRIVACY, true) }.getOrDefault(true)
        batteryStyle = runCatching {
            prefs.getString(HookPreferences.KEY_ISLAND_SYS_BATTERY_STYLE, HookPreferences.ISLAND_SYS_BATTERY_CIRCLE)
        }.getOrNull().let {
            when (it) {
                HookPreferences.ISLAND_SYS_BATTERY_HORIZONTAL,
                HookPreferences.ISLAND_SYS_BATTERY_VERTICAL -> it
                else -> HookPreferences.ISLAND_SYS_BATTERY_CIRCLE
            }
        }
        lowBatteryEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_ISLAND_SYS_LOW_BATTERY, false)
        }.getOrDefault(false)
        lowBatteryLevel = runCatching {
            prefs.getInt(HookPreferences.KEY_ISLAND_SYS_LOW_BATTERY_LEVEL, 20)
        }.getOrDefault(20).coerceIn(5, 50)
        lastPreviewTs = runCatching {
            prefs.getLong(HookPreferences.KEY_ISLAND_SYS_BATTERY_PREVIEW_TS, 0L)
        }.getOrDefault(0L)
    }

    private fun hookApplicationOnCreate() {
        if (!hookedAppOnCreate.add(Application::class.java)) return
        runCatching {
            val m = Application::class.java.getDeclaredMethod("onCreate").apply { isAccessible = true }
            module.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val res = chain.proceed()
                    (chain.thisObject as? Application)?.let { activeInstance?.initContext(it) }
                    res
                }
        }
    }

    @Synchronized
    private fun initContext(ctx: Context?) {
        if (ctx == null || context != null) return
        val appCtx = ctx.applicationContext ?: ctx
        context = appCtx
        val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        notifManager = nm
        if (nm != null) {
            runCatching {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "OriginHooks Island Events",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    enableVibration(false)
                    setSound(null, null)
                    setShowBadge(false)
                }
                nm.createNotificationChannel(ch)
            }
        }
        registerReceivers(appCtx)
        registerPrivacyWatcher(appCtx)
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun registerReceivers(appCtx: Context) {
        if (registeredReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                val action = intent?.action ?: return
                if (action == ACTION_TOGGLE_FLASHLIGHT) {
                    toggleFlashlightOff()
                    return
                }
                if (!enabled) return
                when (action) {
                    Intent.ACTION_POWER_CONNECTED -> {
                        if (chargingEnabled) {
                            val sticky = runCatching {
                                appCtx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                            }.getOrNull()
                            scheduleChargingIsland(sticky ?: intent)
                        }
                    }
                    Intent.ACTION_POWER_DISCONNECTED -> {
                        pendingChargingIntent = null
                        mainHandler.removeCallbacks(delayedChargingRunnable)
                        mainHandler.removeCallbacks(cancelChargingRunnable)
                        cancelSysNotif(NOTIF_ID_CHARGING)
                        lastPluggedState = 0
                    }
                    Intent.ACTION_BATTERY_CHANGED -> {
                        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
                        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                        val pct = if (level >= 0) ((level * 100) / scale).coerceIn(0, 100) else -1
                        if (plugged == 0 && lastPluggedState > 0) {
                            pendingChargingIntent = null
                            mainHandler.removeCallbacks(delayedChargingRunnable)
                            mainHandler.removeCallbacks(cancelChargingRunnable)
                            cancelSysNotif(NOTIF_ID_CHARGING)
                        } else if (plugged > 0 && lastPluggedState == 0 && chargingEnabled) {
                            scheduleChargingIsland(intent)
                        }
                        if (plugged > 0) {
                            lowBatteryAlertedForCycle = false
                            mainHandler.removeCallbacks(cancelLowBatteryRunnable)
                            cancelSysNotif(NOTIF_ID_LOW_BATTERY)
                        } else if (pct > lowBatteryLevel + 2) {
                            lowBatteryAlertedForCycle = false
                        } else if (lowBatteryEnabled && pct in 1..lowBatteryLevel && !lowBatteryAlertedForCycle) {
                            lowBatteryAlertedForCycle = true
                            showLowBatteryIsland(appCtx, pct)
                        }
                        lastPluggedState = plugged
                    }
                    BluetoothDevice.ACTION_ACL_CONNECTED,
                    "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED",
                    "android.bluetooth.a2dp.profile.action.CONNECTION_STATE_CHANGED",
                    "android.bluetooth.headset.profile.action.CONNECTION_STATE_CHANGED",
                    BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED -> {
                        if (!bluetoothEnabled || isBtGrace()) return
                        val isBatteryUpdate = action == "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
                        val isConnected = isBatteryUpdate ||
                            action == BluetoothDevice.ACTION_ACL_CONNECTED ||
                            intent.getIntExtra("android.bluetooth.profile.extra.STATE", -1) == 2 ||
                            intent.getIntExtra(BluetoothAdapter.EXTRA_CONNECTION_STATE, -1) == BluetoothAdapter.STATE_CONNECTED
                        if (isConnected) {
                            showBluetoothIslandFromIntent(intent, isBatteryUpdate)
                        }
                    }
                    Intent.ACTION_SCREEN_OFF -> {
                        unlockGraceUntil = 0L
                        refreshPrivacyIsland()
                    }
                    Intent.ACTION_SCREEN_ON -> refreshPrivacyIsland()
                    Intent.ACTION_USER_PRESENT -> {
                        unlockGraceUntil = SystemClock.uptimeMillis() + UNLOCK_CAMERA_GRACE_MS
                        refreshPrivacyIsland()
                    }
                }
            }
        }
        // Seed initial plugged state from sticky battery broadcast so unplug -> plug always triggers
        lastPluggedState = runCatching {
            appCtx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                ?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        }.getOrDefault(0)
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction("android.bluetooth.device.action.BATTERY_LEVEL_CHANGED")
            addAction("android.bluetooth.a2dp.profile.action.CONNECTION_STATE_CHANGED")
            addAction("android.bluetooth.headset.profile.action.CONNECTION_STATE_CHANGED")
            addAction(BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED)
            addAction(ACTION_TOGGLE_FLASHLIGHT)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appCtx.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                appCtx.registerReceiver(receiver, filter)
            }
            registeredReceiver = receiver
            module.log(Log.INFO, TAG, "Registered Island System Events receivers")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Failed registering receivers: ${err.message}")
        }
    }

    private fun scheduleChargingIsland(intent: Intent) {
        pendingChargingIntent = intent
        mainHandler.removeCallbacks(delayedChargingRunnable)
        // Delay 550ms so our timestamp wins over Vivo's native battery_charging bolt flash
        mainHandler.postDelayed(delayedChargingRunnable, 550L)
    }

    private fun registerPrivacyWatcher(appCtx: Context) {
        if (privacyListener != null || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val appOps = appCtx.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return
        val listener = AppOpsManager.OnOpActiveChangedListener { op, _, _, active ->
            when (op) {
                "android:record_audio",
                "android:phone_call_microphone",
                "android:receive_ambient_trigger_audio" -> micActive = active
                "android:camera",
                "android:phone_call_camera" -> camActive = active
            }
            mainHandler.post { refreshPrivacyIsland() }
        }
        val ops = arrayOf(
            "android:record_audio",
            "android:camera",
            "android:phone_call_microphone",
            "android:phone_call_camera",
        )
        runCatching {
            appOps.startWatchingActive(ops, appCtx.mainExecutor, listener)
            privacyListener = listener
            module.log(Log.INFO, TAG, "Registered AppOps mic/camera privacy watcher")
        }.onFailure {
            // Fallback to core 2 ops if OEM rejects phone_call ops
            runCatching {
                appOps.startWatchingActive(
                    arrayOf("android:record_audio", "android:camera"),
                    appCtx.mainExecutor,
                    listener,
                )
                privacyListener = listener
                module.log(Log.INFO, TAG, "Registered AppOps mic/camera privacy watcher (core ops)")
            }.onFailure { err ->
                module.log(Log.WARN, TAG, "Failed registering privacy watcher: ${err.message}")
            }
        }
    }

    private fun hookPrivacyClasses(cl: ClassLoader) {
        for (name in PRIVACY_CONTROLLER_CLASSES) {
            val cls = runCatching { Class.forName(name, false, cl) }.getOrNull() ?: continue
            if (!hookedPrivacyClasses.add(cls)) continue
            val methods = cls.declaredMethods.filter {
                it.name == "updateListAndNotifyChanges" ||
                    it.name == "notifyChanges" ||
                    it.name == "setPrivacyList"
            }
            for (m in methods) {
                runCatching {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            val inst = activeInstance ?: return@intercept res
                            val controller = chain.thisObject ?: return@intercept res
                            inst.handlePrivacyControllerUpdate(controller)
                            res
                        }
                }
            }
            if (methods.isNotEmpty()) {
                module.log(Log.INFO, TAG, "Hooked PrivacyItemController: ${cls.name}")
            }
        }
    }

    private fun handlePrivacyControllerUpdate(controller: Any) {
        ensureContext()
        if (!enabled || !privacyEnabled) {
            refreshPrivacyIsland()
            return
        }
        runCatching {
            val listObj = (findField(controller.javaClass, "privacyList")?.get(controller)
                ?: controller.javaClass.methods.firstOrNull {
                    it.name == "getPrivacyList" && it.parameterCount == 0
                }?.invoke(controller)) as? Collection<*> ?: return

            var hasMic = false
            var hasCam = false
            for (item in listObj) {
                if (item == null) continue
                val typeObj = item.javaClass.methods.firstOrNull {
                    it.name == "getPrivacyType" && it.parameterCount == 0
                }?.invoke(item) ?: findField(item.javaClass, "privacyType")?.get(item) ?: continue
                val typeName = typeObj.toString().uppercase(Locale.ROOT)
                if (typeName.contains("CAMERA")) hasCam = true
                if (typeName.contains("MICROPHONE")) hasMic = true
            }
            if (hasMic != micActive || hasCam != camActive) {
                micActive = hasMic
                camActive = hasCam
                mainHandler.post { refreshPrivacyIsland() }
            }
        }
    }

    private fun hookFlashlightClasses(cl: ClassLoader) {
        for (name in FLASHLIGHT_CLASSES) {
            val cls = runCatching { Class.forName(name, false, cl) }.getOrNull() ?: continue
            if (!hookedFlashlightClasses.add(cls)) continue
            val methods = cls.declaredMethods.filter { it.name == "dispatchModeChanged" && it.parameterCount >= 1 }
            for (m in methods) {
                runCatching {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            val inst = activeInstance ?: return@intercept res
                            inst.flashlightController = chain.thisObject
                            val isOn = chain.getArg(0) as? Boolean ?: false
                            inst.flashlightOn = isOn
                            if (inst.context == null && chain.thisObject != null) {
                                (findField(chain.thisObject!!.javaClass, "mContext")?.get(chain.thisObject) as? Context)
                                    ?.let { inst.initContext(it) }
                            }
                            if (isOn && inst.enabled && inst.flashlightEnabled) {
                                inst.showFlashlightIsland()
                            } else {
                                inst.hideFlashlightIsland()
                            }
                            res
                        }
                }
            }
            if (methods.isNotEmpty()) {
                module.log(Log.INFO, TAG, "Hooked FlashlightController: ${cls.name}")
            }
        }
    }

    private fun hookBluetoothClasses(cl: ClassLoader) {
        val btEventMgr = runCatching {
            Class.forName("com.android.settingslib.bluetooth.BluetoothEventManager", false, cl)
        }.getOrNull()
        if (btEventMgr != null && hookedBtClasses.add(btEventMgr)) {
            for (mName in arrayOf("dispatchActiveDeviceChanged", "dispatchDeviceAdded")) {
                btEventMgr.declaredMethods.filter { it.name == mName && it.parameterCount >= 1 }.forEach { m ->
                    runCatching {
                        m.isAccessible = true
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val res = chain.proceed()
                                val cachedDev = chain.getArg(0) ?: return@intercept res
                                activeInstance?.handleCachedBluetoothDevice(cachedDev)
                                res
                            }
                    }
                }
            }
        }
        for (name in BT_CONTROLLER_CLASSES) {
            val cls = runCatching { Class.forName(name, false, cl) }.getOrNull() ?: continue
            if (!hookedBtClasses.add(cls)) continue
            cls.declaredMethods.filter {
                (it.name == "onActiveDeviceChanged" || it.name == "onConnectionStateChanged") &&
                    it.parameterCount >= 1
            }.forEach { m ->
                runCatching {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            val inst = activeInstance ?: return@intercept res
                            if (inst.context == null && chain.thisObject != null) {
                                (findField(chain.thisObject!!.javaClass, "mContext")?.get(chain.thisObject) as? Context)
                                    ?.let { inst.initContext(it) }
                            }
                            val arg0 = chain.getArg(0) ?: return@intercept res
                            if (m.name == "onConnectionStateChanged") {
                                val state = chain.getArg(1) as? Int ?: -1
                                if (state != BluetoothAdapter.STATE_CONNECTED) return@intercept res
                            }
                            if (arg0 is BluetoothDevice) {
                                inst.handleRawBluetoothDevice(arg0)
                            } else {
                                inst.handleCachedBluetoothDevice(arg0)
                            }
                            res
                        }
                }
            }
        }
    }

    private fun hookIslandClickClasses(cl: ClassLoader) {
        val utilsCls = runCatching { Class.forName("com.vivo.island.utils.IslandUtils", false, cl) }.getOrNull()
        if (utilsCls != null && hookedClickClasses.add(utilsCls)) {
            utilsCls.declaredMethods.firstOrNull {
                it.name == "startPendingIntent" && it.parameterCount == 2
            }?.let { m ->
                runCatching {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val pi = chain.getArg(1) as? PendingIntent
                            val inst = activeInstance
                            if (inst != null && inst.flashlightOn && pi != null && isFlashlightPendingIntent(pi)) {
                                inst.toggleFlashlightOff()
                                return@intercept null
                            }
                            chain.proceed()
                        }
                }
            }
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun isFlashlightPendingIntent(pi: PendingIntent): Boolean {
        return runCatching {
            val getIntent = PendingIntent::class.java.getMethod("getIntent")
            val intent = getIntent.invoke(pi) as? Intent
            intent?.action == ACTION_TOGGLE_FLASHLIGHT
        }.getOrDefault(false)
    }

    private fun isBtGrace(): Boolean = SystemClock.elapsedRealtime() < btGraceUntil

    private fun handleCachedBluetoothDevice(cachedDev: Any) {
        if (!enabled || !bluetoothEnabled || isBtGrace()) return
        runCatching {
            val connected = cachedDev.javaClass.methods.firstOrNull {
                it.name == "isConnected" && it.parameterCount == 0
            }?.invoke(cachedDev) as? Boolean ?: false
            if (!connected) return
            val name = cachedDev.javaClass.methods.firstOrNull {
                it.name == "getName" && it.parameterCount == 0
            }?.invoke(cachedDev) as? String
            val battery = (cachedDev.javaClass.methods.firstOrNull {
                it.name == "getBatteryLevel" && it.parameterCount == 0
            }?.invoke(cachedDev) as? Int) ?: -1
            val addr = cachedDev.javaClass.methods.firstOrNull {
                it.name == "getAddress" && it.parameterCount == 0
            }?.invoke(cachedDev) as? String
            showBluetoothIslandDirect(name, battery, addr ?: name ?: "bt")
        }
    }

    @SuppressLint("MissingPermission")
    private fun handleRawBluetoothDevice(dev: BluetoothDevice) {
        if (!enabled || !bluetoothEnabled || isBtGrace()) return
        runCatching {
            val connected = dev.javaClass.methods.firstOrNull {
                it.name == "isConnected" && it.parameterCount == 0
            }?.invoke(dev) as? Boolean ?: false
            if (!connected) return
            val battery = (dev.javaClass.methods.firstOrNull {
                it.name == "getBatteryLevel" && it.parameterCount == 0
            }?.invoke(dev) as? Int) ?: -1
            showBluetoothIslandDirect(dev.name, battery, dev.address ?: dev.name ?: "bt")
        }
    }

    @SuppressLint("MissingPermission")
    private fun showBluetoothIslandFromIntent(intent: Intent, isBatteryUpdate: Boolean = false) {
        val dev = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        } ?: return
        var battery = intent.getIntExtra("android.bluetooth.device.extra.BATTERY_LEVEL", -1)
        if (battery < 0) {
            battery = runCatching {
                dev.javaClass.getMethod("getBatteryLevel").invoke(dev) as? Int ?: -1
            }.getOrDefault(-1)
        }
        val key = dev.address ?: dev.name ?: "bt"
        // For BATTERY_LEVEL_CHANGED, only update if we recently connected or battery became valid
        if (isBatteryUpdate && (battery !in 0..100 || (key != lastBtShownKey && SystemClock.uptimeMillis() - lastBtShownMs > 15_000L))) {
            return
        }
        showBluetoothIslandDirect(dev.name, battery, key, allowBatteryRefresh = isBatteryUpdate)
    }

    private fun showBluetoothIslandDirect(
        rawName: String?,
        battery: Int,
        dedupeKey: String,
        allowBatteryRefresh: Boolean = false,
    ) {
        val ctx = ensureContext() ?: return
        val nm = notifManager ?: return
        val now = SystemClock.uptimeMillis()
        if (!allowBatteryRefresh && dedupeKey == lastBtShownKey && now - lastBtShownMs < 2500L) return
        lastBtShownKey = dedupeKey
        lastBtShownMs = now

        val name = rawName?.trim()?.takeIf { it.isNotEmpty() }?.let {
            if (it.length > 12) it.take(11) + "…" else it
        } ?: "Bluetooth"
        val rightText = if (battery in 0..100) "$name $battery%" else "$name • ${localizedConnected()}"
        val accent = Color.parseColor("#2979FF")
        val icon = createColorCircleIcon(accent, "🎧")

        val leftInfo = Bundle().apply {
            if (icon != null) putParcelable("island.superx.leftInfo.icon", icon)
        }
        val rightInfo = Bundle().apply {
            putCharSequence("island.superx.rightInfo.content", rightText)
            if (battery in 0..100) putInt("island.superx.rightInfo.color", accent)
        }
        val islandBundle = Bundle().apply {
            putInt("island.superx.leftTemplate", 1)
            putInt("island.superx.rightTemplate", 4)
            putParcelable("island.superx.leftInfo", leftInfo)
            putParcelable("island.superx.rightInfo", rightInfo)
            putBoolean("island.superx.permanent", false)
            putBoolean("island.superx.forceShow", true)
            putInt("island.superx.showTime", 5)
            putInt("island.superx.priority", 2)
            putInt("island.superx.islandType", 1)
            putInt("island.superx.islandShowType", 2)
            putString("island.superx.business", "ORIGINHOOKS_BT")
        }

        val notif = Notification.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle(name)
            .setContentText(rightText)
            .setAutoCancel(true)
            .build().apply {
                extras.putInt("notification.superx.operation", 0)
                extras.putBoolean("notification.superx.islandNotify", true)
                extras.putParcelable("notification.superx.island", islandBundle)
                extras.putInt("notification.superx.displays", 272)
                extras.putInt("notification.superx.newNode", nodeSeq.incrementAndGet())
                extras.putBoolean("originhooks.synthetic.island", true)
            }
        runCatching { nm.notify(NOTIF_TAG, NOTIF_ID_BLUETOOTH, notif) }
        mainHandler.removeCallbacks(cancelBluetoothRunnable)
        mainHandler.postDelayed(cancelBluetoothRunnable, 5500L)
    }

    private fun showChargingIsland(ctx: Context, intent: Intent) {
        ensureContext()
        val nm = notifManager ?: return
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val pct = if (level >= 0) ((level * 100) / scale).coerceIn(0, 100) else 50
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val (title, color) = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> "FlashCharge $pct%" to Color.parseColor("#00E5FF")
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "${localizedWireless()} $pct%" to Color.parseColor("#7C4DFF")
            else -> "${localizedCharging()} $pct%" to Color.parseColor("#00E676")
        }
        val icon = createBatteryStyleIcon(pct, color, charging = true, style = batteryStyle)
        val leftInfo = Bundle().apply {
            if (icon != null) putParcelable("island.superx.leftInfo.icon", icon)
            putInt("island.superx.leftInfo.generatingStatus", 0)
        }
        val useProgressRight = batteryStyle == HookPreferences.ISLAND_SYS_BATTERY_CIRCLE
        val rightInfo = if (useProgressRight) {
            Bundle().apply {
                putInt("island.superx.rightInfo.progressValue", pct)
                putString("island.superx.rightInfo.progressContent", "$pct%")
                putInt("island.superx.rightInfo.progressColor", color)
                putInt("island.superx.rightInfo.progressBgColor", 0x33FFFFFF)
                putInt("island.superx.rightInfo.progressState", 1)
            }
        } else {
            Bundle().apply {
                putCharSequence("island.superx.rightInfo.content", title)
                putInt("island.superx.rightInfo.color", color)
            }
        }
        val islandBundle = Bundle().apply {
            putInt("island.superx.leftTemplate", 1)
            putInt("island.superx.rightTemplate", if (useProgressRight) 2 else 4)
            putParcelable("island.superx.leftInfo", leftInfo)
            putParcelable("island.superx.rightInfo", rightInfo)
            putBoolean("island.superx.permanent", false)
            putBoolean("island.superx.forceShow", true)
            putInt("island.superx.showTime", 6)
            // In Vivo SuperX, lower priority number wins: priority=2 + islandType=1 (ACTIVE_SUGGESTION)
            // beats Music (priority=4) and moves Music cleanly to mSideIsland until showTime expires.
            putInt("island.superx.priority", 2)
            putInt("island.superx.islandType", 1)
            putInt("island.superx.islandShowType", 2)
            putString("island.superx.business", "ORIGINHOOKS_BATTERY")
        }
        val notif = Notification.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_charging)
            .setContentTitle(title)
            .setContentText("$pct%")
            .setWhen(System.currentTimeMillis())
            .setAutoCancel(true)
            .build().apply {
                extras.putInt("notification.superx.operation", 0)
                extras.putBoolean("notification.superx.islandNotify", true)
                extras.putParcelable("notification.superx.island", islandBundle)
                extras.putInt("notification.superx.displays", 272)
                extras.putInt("notification.superx.newNode", nodeSeq.incrementAndGet())
                extras.putBoolean("originhooks.synthetic.island", true)
            }
        cancelSysNotif(NOTIF_ID_CHARGING)
        runCatching { nm.notify(NOTIF_TAG, NOTIF_ID_CHARGING, notif) }
            .onSuccess {
                module.log(Log.INFO, TAG, "Posted Charging Island (style=$batteryStyle pct=$pct%)")
            }
            .onFailure { err ->
                module.log(Log.WARN, TAG, "Failed posting Charging Island: ${err.message}")
            }
        mainHandler.removeCallbacks(cancelChargingRunnable)
        mainHandler.postDelayed(cancelChargingRunnable, 6500L)
    }

    private fun showLowBatteryIsland(ctx: Context, pct: Int) {
        ensureContext()
        val nm = notifManager ?: return
        val accent = if (pct <= 10) Color.parseColor("#FF3B30") else Color.parseColor("#FF9500")
        val label = "${localizedLowBattery()} $pct%"
        val icon = createBatteryStyleIcon(pct, accent, charging = false, style = batteryStyle)
        val leftInfo = Bundle().apply {
            if (icon != null) putParcelable("island.superx.leftInfo.icon", icon)
            putInt("island.superx.leftInfo.generatingStatus", 0)
        }
        val rightInfo = Bundle().apply {
            putCharSequence("island.superx.rightInfo.content", label)
            putInt("island.superx.rightInfo.color", accent)
        }
        val islandBundle = Bundle().apply {
            putInt("island.superx.leftTemplate", 1)
            putInt("island.superx.rightTemplate", 4)
            putParcelable("island.superx.leftInfo", leftInfo)
            putParcelable("island.superx.rightInfo", rightInfo)
            putBoolean("island.superx.permanent", false)
            putBoolean("island.superx.forceShow", true)
            putInt("island.superx.showTime", 6)
            // In Vivo SuperX, lower priority number wins: priority=2 + islandType=1 (ACTIVE_SUGGESTION)
            // beats Music (priority=4) and moves Music cleanly to mSideIsland until showTime expires.
            putInt("island.superx.priority", 2)
            putInt("island.superx.islandType", 1)
            putInt("island.superx.islandShowType", 2)
            putString("island.superx.business", "ORIGINHOOKS_BATTERY")
        }
        val notif = Notification.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(label)
            .setContentText("$pct%")
            .setWhen(System.currentTimeMillis())
            .setAutoCancel(true)
            .build().apply {
                extras.putInt("notification.superx.operation", 0)
                extras.putBoolean("notification.superx.islandNotify", true)
                extras.putParcelable("notification.superx.island", islandBundle)
                extras.putInt("notification.superx.displays", 272)
                extras.putInt("notification.superx.newNode", nodeSeq.incrementAndGet())
                extras.putBoolean("originhooks.synthetic.island", true)
            }
        cancelSysNotif(NOTIF_ID_LOW_BATTERY)
        runCatching { nm.notify(NOTIF_TAG, NOTIF_ID_LOW_BATTERY, notif) }
            .onSuccess {
                module.log(Log.INFO, TAG, "Posted Low Battery Island (style=$batteryStyle pct=$pct%)")
            }
        mainHandler.removeCallbacks(cancelLowBatteryRunnable)
        mainHandler.postDelayed(cancelLowBatteryRunnable, 6500L)
    }

    private fun showBatteryPreviewIsland(ctx: Context) {
        val sticky = runCatching {
            ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val plugged = sticky?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        if (plugged > 0 && sticky != null) {
            showChargingIsland(ctx, sticky)
        } else {
            val level = sticky?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = (sticky?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100).coerceAtLeast(1)
            val pct = if (level >= 0) ((level * 100) / scale).coerceIn(1, 100) else lowBatteryLevel
            if (lowBatteryEnabled && pct <= lowBatteryLevel) {
                showLowBatteryIsland(ctx, pct)
            } else {
                // Show crisp preview using current battery percentage & selected OS 7 icon style
                val synthetic = Intent(Intent.ACTION_BATTERY_CHANGED).apply {
                    putExtra(BatteryManager.EXTRA_LEVEL, pct)
                    putExtra(BatteryManager.EXTRA_SCALE, 100)
                    putExtra(BatteryManager.EXTRA_PLUGGED, BatteryManager.BATTERY_PLUGGED_AC)
                }
                showChargingIsland(ctx, synthetic)
            }
        }
    }

    private fun showFlashlightIsland() {
        val nm = notifManager ?: return
        val ctx = context ?: return
        val icon = createColorCircleIcon(Color.parseColor("#FFCC00"), "🔦")
        val togglePi = PendingIntent.getBroadcast(
            ctx,
            NOTIF_ID_FLASHLIGHT,
            Intent(ACTION_TOGGLE_FLASHLIGHT).setPackage(ctx.packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val text = localizedFlashlightPill()
        val leftInfo = Bundle().apply {
            if (icon != null) putParcelable("island.superx.leftInfo.icon", icon)
        }
        val rightInfo = Bundle().apply {
            putCharSequence("island.superx.rightInfo.content", text)
            putParcelable("island.superx.rightInfo.clickResp", togglePi)
        }
        val islandBundle = Bundle().apply {
            putInt("island.superx.leftTemplate", 1)
            putInt("island.superx.rightTemplate", 4)
            putParcelable("island.superx.leftInfo", leftInfo)
            putParcelable("island.superx.rightInfo", rightInfo)
            putParcelable("island.superx.clickResp", togglePi)
            putInt("island.superx.islandClick", 1)
            putBoolean("island.superx.permanent", true)
            putBoolean("island.superx.forceShow", true)
            putInt("island.superx.islandType", 0)
            putInt("island.superx.islandShowType", 2)
            putString("island.superx.business", "ORIGINHOOKS_FLASHLIGHT")
        }
        val notif = Notification.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_charging)
            .setContentTitle(text)
            .setContentText(localizedFlashlightTapOff())
            .setContentIntent(togglePi)
            .setOngoing(true)
            .build().apply {
                extras.putParcelable("notification.superx.island", islandBundle)
                extras.putInt("notification.superx.displays", 272)
                extras.putInt("notification.superx.newNode", nodeSeq.incrementAndGet())
                extras.putBoolean("originhooks.synthetic.island", true)
            }
        runCatching { nm.notify(NOTIF_TAG, NOTIF_ID_FLASHLIGHT, notif) }
    }

    private fun hideFlashlightIsland() {
        cancelSysNotif(NOTIF_ID_FLASHLIGHT)
    }

    private fun toggleFlashlightOff() {
        flashlightOn = false
        flashlightController?.let { ctrl ->
            runCatching {
                ctrl.javaClass.methods.firstOrNull {
                    it.name == "setFlashlight" && it.parameterCount == 1
                }?.invoke(ctrl, false)
            }
        }
        context?.let { ctx ->
            runCatching {
                val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return@runCatching
                for (id in cm.cameraIdList) {
                    runCatching { cm.setTorchMode(id, false) }
                }
            }
            mainHandler.post {
                runCatching { Toast.makeText(ctx, localizedFlashlightOffToast(), Toast.LENGTH_SHORT).show() }
            }
        }
        hideFlashlightIsland()
    }

    private fun refreshPrivacyIsland() {
        mainHandler.removeCallbacks(privacyRefreshRunnable)
        if (!enabled || !privacyEnabled) {
            hidePrivacyIsland()
            return
        }
        if (!camActive) {
            camSuppressedUntilInactive = false
        } else if (cameraLockedNow()) {
            camSuppressedUntilInactive = true
        }
        val camSuppressed = camActive && (camSuppressedUntilInactive || cameraLockedOrGraceNow())
        if (camSuppressed && !isKeyguardLockedNow()) {
            val remaining = unlockGraceUntil - SystemClock.uptimeMillis()
            if (remaining > 0L) {
                mainHandler.postDelayed(privacyRefreshRunnable, remaining + 50L)
            }
        }
        val showMic = micActive
        val showCam = camActive && !camSuppressed
        val state = (if (showMic) 1 else 0) or (if (showCam) 2 else 0)
        if (state == 0) {
            if (privacyState != 0) hidePrivacyIsland()
        } else if (state != privacyState) {
            showPrivacyIsland(showMic, showCam)
        }
    }

    private fun isKeyguardLockedNow(): Boolean = runCatching {
        (context ?: ensureContext())?.getSystemService(KeyguardManager::class.java)
            ?.isKeyguardLocked == true
    }.getOrDefault(false)

    private fun cameraLockedNow(): Boolean {
        if (isKeyguardLockedNow()) return true
        val ctx = context ?: ensureContext()
        val interactive = runCatching {
            ctx?.getSystemService(PowerManager::class.java)?.isInteractive ?: true
        }.getOrDefault(true)
        return !interactive
    }

    private fun cameraLockedOrGraceNow(): Boolean =
        cameraLockedNow() || SystemClock.uptimeMillis() < unlockGraceUntil

    private fun showPrivacyIsland(mic: Boolean, cam: Boolean) {
        val ctx = ensureContext() ?: return
        val nm = notifManager ?: return
        val emoji = if (cam) "📷" else "🎤"
        val label = localizedPrivacy(mic, cam)
        val icon = createColorCircleIcon(Color.parseColor("#34C759"), emoji)
        val leftInfo = Bundle().apply {
            if (icon != null) putParcelable("island.superx.leftInfo.icon", icon)
        }
        val rightInfo = Bundle().apply {
            putCharSequence("island.superx.rightInfo.content", label)
        }
        val islandBundle = Bundle().apply {
            putInt("island.superx.leftTemplate", 1)
            putInt("island.superx.rightTemplate", 4)
            putParcelable("island.superx.leftInfo", leftInfo)
            putParcelable("island.superx.rightInfo", rightInfo)
            putBoolean("island.superx.permanent", true)
            // forceShow = true is REQUIRED so the indicator also renders in fullscreen apps like Camera!
            putBoolean("island.superx.forceShow", true)
            putInt("island.superx.priority", 3)
            putInt("island.superx.islandType", 0)
            putInt("island.superx.islandShowType", 2)
            putString("island.superx.business", "BUSINESS_SYSTEM_ICON")
        }
        val notif = Notification.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle(label)
            .setContentText(label)
            .setOngoing(true)
            .build().apply {
                extras.putInt("notification.superx.operation", 0)
                extras.putBoolean("notification.superx.islandNotify", true)
                extras.putParcelable("notification.superx.island", islandBundle)
                extras.putInt("notification.superx.displays", 272)
                extras.putInt("notification.superx.newNode", nodeSeq.incrementAndGet())
                extras.putBoolean("originhooks.synthetic.island", true)
            }
        runCatching { nm.notify(NOTIF_TAG, NOTIF_ID_PRIVACY, notif) }
            .onSuccess {
                privacyState = (if (mic) 1 else 0) or (if (cam) 2 else 0)
            }
            .onFailure { err -> module.log(Log.WARN, TAG, "Failed posting privacy island: ${err.message}") }
    }

    private fun hidePrivacyIsland() {
        privacyState = 0
        cancelSysNotif(NOTIF_ID_PRIVACY)
    }

    private fun cancelSysNotif(id: Int) {
        val nm = notifManager ?: return
        runCatching { nm.cancel("VIVO_SUPERX_TAG", id) }
        runCatching { nm.cancel(NOTIF_TAG, id) }
        runCatching { nm.cancel(id) }
    }

    private fun createBatteryStyleIcon(
        pct: Int,
        accentColor: Int,
        charging: Boolean,
        style: String,
    ): Icon? = runCatching {
        val size = 96
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val clampedPct = pct.coerceIn(0, 100)
        val trackColor = Color.argb(66, 255, 255, 255)

        when (style) {
            HookPreferences.ISLAND_SYS_BATTERY_HORIZONTAL -> {
                // OriginOS 7 IslandHorBatteryIconView geometry (aspect ~25.3 : 14.4)
                val bodyW = 72f
                val bodyH = 44f
                val left = 8f
                val top = (size - bodyH) * 0.5f
                val corner = 11f
                val bodyRect = RectF(left, top, left + bodyW, top + bodyH)
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = trackColor
                    this.style = Paint.Style.FILL
                }
                canvas.drawRoundRect(bodyRect, corner, corner, bgPaint)

                // Positive terminal cap on right
                val capRect = RectF(left + bodyW + 3f, top + 12f, left + bodyW + 9f, top + bodyH - 12f)
                val capPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = if (clampedPct >= 100) accentColor else Color.argb(145, 255, 255, 255)
                }
                canvas.drawRoundRect(capRect, 3f, 3f, capPaint)

                // Filled level clipped to rounded body
                val fillW = (bodyW * clampedPct / 100f).coerceAtLeast(if (clampedPct > 0) 6f else 0f)
                if (fillW > 0f) {
                    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = accentColor
                        this.style = Paint.Style.FILL
                    }
                    canvas.save()
                    canvas.clipRect(bodyRect.left, bodyRect.top, bodyRect.left + fillW, bodyRect.bottom)
                    canvas.drawRoundRect(bodyRect, corner, corner, fillPaint)
                    canvas.restore()
                }
                drawBatteryGlyph(canvas, bodyRect.centerX(), bodyRect.centerY(), 26f, charging)
            }

            HookPreferences.ISLAND_SYS_BATTERY_VERTICAL -> {
                // OriginOS 7 IslandVerBatteryIconView geometry (aspect ~13.75 : 22.0)
                val bodyW = 48f
                val bodyH = 74f
                val left = (size - bodyW) * 0.5f
                val top = 16f
                val corner = 11f
                val bodyRect = RectF(left, top, left + bodyW, top + bodyH)

                // Positive terminal cap on top
                val capRect = RectF(left + 13f, top - 8f, left + bodyW - 13f, top - 2f)
                val capPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = if (clampedPct >= 100) accentColor else Color.argb(145, 255, 255, 255)
                }
                canvas.drawRoundRect(capRect, 3f, 3f, capPaint)

                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = trackColor
                    this.style = Paint.Style.FILL
                }
                canvas.drawRoundRect(bodyRect, corner, corner, bgPaint)

                // Filled level from bottom upward
                val fillH = (bodyH * clampedPct / 100f).coerceAtLeast(if (clampedPct > 0) 6f else 0f)
                if (fillH > 0f) {
                    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = accentColor
                        this.style = Paint.Style.FILL
                    }
                    canvas.save()
                    canvas.clipRect(bodyRect.left, bodyRect.bottom - fillH, bodyRect.right, bodyRect.bottom)
                    canvas.drawRoundRect(bodyRect, corner, corner, fillPaint)
                    canvas.restore()
                }
                drawBatteryGlyph(canvas, bodyRect.centerX(), bodyRect.centerY(), 28f, charging)
            }

            else -> {
                // OriginOS 7 IslandCirBatteryIconView geometry (circular progress ring)
                val strokeW = 12f
                val pad = strokeW * 0.5f + 6f
                val arcRect = RectF(pad, pad, size - pad, size - pad)
                val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.STROKE
                    strokeWidth = strokeW
                    strokeCap = Paint.Cap.ROUND
                    color = trackColor
                }
                canvas.drawCircle(size * 0.5f, size * 0.5f, (size - pad * 2f) * 0.5f, ringPaint)

                ringPaint.color = accentColor
                val sweep = (clampedPct * 360f / 100f).coerceAtLeast(if (clampedPct > 0) 10f else 0f)
                canvas.drawArc(arcRect, -90f, sweep, false, ringPaint)

                drawBatteryGlyph(canvas, size * 0.5f, size * 0.5f, 32f, charging)
            }
        }
        Icon.createWithBitmap(bmp)
    }.getOrNull()

    private fun drawBatteryGlyph(canvas: Canvas, cx: Float, cy: Float, glyphSize: Float, charging: Boolean) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
            setShadowLayer(4f, 0f, 1f, Color.argb(120, 0, 0, 0))
        }
        if (charging) {
            // Crisp vector lightning bolt centered at (cx, cy)
            val s = glyphSize * 0.5f
            val bolt = Path().apply {
                moveTo(cx + s * 0.14f, cy - s * 0.95f)
                lineTo(cx - s * 0.62f, cy + s * 0.10f)
                lineTo(cx - s * 0.04f, cy + s * 0.10f)
                lineTo(cx - s * 0.18f, cy + s * 0.95f)
                lineTo(cx + s * 0.62f, cy - s * 0.12f)
                lineTo(cx + s * 0.04f, cy - s * 0.12f)
                close()
            }
            canvas.drawPath(bolt, paint)
        } else {
            // Exclamation indicator for low battery
            val barW = glyphSize * 0.18f
            val barRect = RectF(cx - barW * 0.5f, cy - glyphSize * 0.38f, cx + barW * 0.5f, cy + glyphSize * 0.08f)
            canvas.drawRoundRect(barRect, barW * 0.5f, barW * 0.5f, paint)
            canvas.drawCircle(cx, cy + glyphSize * 0.28f, barW * 0.62f, paint)
        }
    }

    private fun createColorCircleIcon(bgColor: Int, glyph: String): Icon? = runCatching {
        val size = 96
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
        canvas.drawCircle(size * 0.5f, size * 0.5f, size * 0.5f, bgPaint)
        val txtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 46f
            textAlign = Paint.Align.CENTER
            color = Color.WHITE
        }
        val fm = txtPaint.fontMetrics
        canvas.drawText(glyph, size * 0.5f, size * 0.5f - (fm.top + fm.bottom) * 0.5f, txtPaint)
        Icon.createWithBitmap(bmp)
    }.getOrNull()

    private fun findField(cls: Class<*>, name: String): Field? {
        var cur: Class<*>? = cls
        while (cur != null) {
            runCatching { return cur.getDeclaredField(name).apply { isAccessible = true } }
            cur = cur.superclass
        }
        return null
    }

    private fun isVi(): Boolean = Locale.getDefault().language.equals("vi", ignoreCase = true)

    private fun localizedConnected(): String = if (isVi()) "Đã kết nối" else "Connected"
    private fun localizedCharging(): String = if (isVi()) "Đang sạc" else "Charging"
    private fun localizedWireless(): String = if (isVi()) "Sạc không dây" else "Wireless"
    private fun localizedLowBattery(): String = if (isVi()) "Pin yếu" else "Low battery"
    private fun localizedFlashlightPill(): String = if (isVi()) "Đèn pin • Tắt" else "Flashlight • Off"
    private fun localizedFlashlightTapOff(): String = if (isVi()) "Chạm để tắt đèn pin" else "Tap to turn off"
    private fun localizedFlashlightOffToast(): String = if (isVi()) "Đã tắt đèn pin" else "Flashlight turned off"
    private fun localizedPrivacy(mic: Boolean, cam: Boolean): String = when {
        mic && cam -> if (isVi()) "Mic & Camera" else "Mic & Cam"
        cam -> if (isVi()) "Camera đang bật" else "Camera active"
        else -> if (isVi()) "Micro đang bật" else "Mic active"
    }

    companion object {
        private const val TAG = "OriginHooks/IslandSysEvents"
        private const val CHANNEL_ID = "originhooks_island_sys_events_v2"
        private const val NOTIF_TAG = "originhooks_sys_island"
        private const val NOTIF_ID_FLASHLIGHT = 9801
        private const val NOTIF_ID_CHARGING = 9802
        private const val NOTIF_ID_BLUETOOTH = 9803
        private const val NOTIF_ID_PRIVACY = 9805
        private const val NOTIF_ID_LOW_BATTERY = 9806
        private const val UNLOCK_CAMERA_GRACE_MS = 1500L
        const val ACTION_TOGGLE_FLASHLIGHT = "com.originhooks.action.ISLAND_TOGGLE_FLASHLIGHT"

        private val FLASHLIGHT_CLASSES = arrayOf(
            "com.vivo.systemuiplugin.android.systemui.statusbar.policy.FlashlightControllerImpl",
            "com.vivo.systemuiplugin.systemui.statusbar.policy.VivoFlashlightControllerImpl",
            "com.android.systemui.statusbar.policy.FlashlightControllerImpl",
        )
        private val BT_CONTROLLER_CLASSES = arrayOf(
            "com.android.systemui.statusbar.policy.BluetoothControllerImpl",
            "com.vivo.systemuiplugin.systemui.qs.controllers.impl.VivoBluetoothControllerImpl",
        )
        private val PRIVACY_CONTROLLER_CLASSES = arrayOf(
            "com.android.systemui.privacy.PrivacyItemController",
        )

        @Volatile private var activeInstance: IslandSystemEventsHook? = null
        private val hookedAppOnCreate: MutableSet<Class<*>> =
            Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
        private val hookedFlashlightClasses: MutableSet<Class<*>> =
            Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
        private val hookedBtClasses: MutableSet<Class<*>> =
            Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
        private val hookedPrivacyClasses: MutableSet<Class<*>> =
            Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
        private val hookedClickClasses: MutableSet<Class<*>> =
            Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    }
}
