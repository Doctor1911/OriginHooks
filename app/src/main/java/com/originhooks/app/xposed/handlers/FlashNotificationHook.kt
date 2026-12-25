package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.SharedPreferences
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Binder
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.StatusBarNotification
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * Feature #30 (system_server, Dual OriginOS 5 + OriginOS 6):
 * Camera Flash Notification (Nháy đèn Flash thông báo cho mọi ứng dụng).
 *
 * OriginOS's built-in "Flash notification" only supports Incoming Calls, SMS, and Calendar events.
 * Running inside `system_server` (UID 1000 — zero background app drain, native CameraManager
 * torch permission on both Android 15 / OS 5 and Android 16 / OS 6):
 * - Primary hook: `com.android.server.notification.NotificationAttentionHelper.buzzBeepBlinkLocked`
 *   (AOSP Android 15 & 16 / OriginOS 5 & 6 notification alert pipeline).
 * - Fallback hooks: `NotificationManagerService.buzzBeepBlinkLocked` (older ROMs) or
 *   `NotificationManagerService.notifyListenersPostedAndLogLocked`.
 * - Resolves system Context reliably via NotificationAttentionHelper/NMS, AMS.systemReady,
 *   or ActivityThread.currentActivityThread().getSystemContext() so test flash never fails with null Context.
 * - Prefers rear flash cameraId "0" (matching VivoFlashlightController) with automatic fallback
 *   to other rear flash IDs or VivoFlashlightController.getInstance(ctx).setFlashLight().
 */
class FlashNotificationHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_FLASH_NOTIF)

    @Volatile private var systemClassLoader: ClassLoader? = null
    @Volatile private var enabled: Boolean = false
    @Volatile private var allAppsMode: Boolean = true
    @Volatile private var selectedPackages: Set<String> = emptySet()
    @Volatile private var onlyScreenOff: Boolean = true
    @Volatile private var respectDnd: Boolean = true
    @Volatile private var blinkCount: Int = 2
    @Volatile private var blinkMs: Int = 200
    @Volatile private var lastTestToken: String = ""

    @Volatile private var systemContext: Context? = null
    @Volatile private var attentionHelperInstance: Any? = null
    @Volatile private var attentionContextField: Field? = null
    @Volatile private var nmsInstance: Any? = null
    @Volatile private var nmsContextField: Field? = null
    @Volatile private var nmsGetContextMethod: Method? = null
    @Volatile private var recordGetSbnMethod: Method? = null
    @Volatile private var recordSbnField: Field? = null
    @Volatile private var recordGetImportanceMethod: Method? = null
    @Volatile private var recordIsInterceptedMethod: Method? = null

    @Volatile private var flashThread: HandlerThread? = null
    @Volatile private var flashHandler: Handler? = null
    @Volatile private var rearFlashCameraId: String? = null
    @Volatile private var torchCallbackRegistered: Boolean = false
    @Volatile private var registeredCameraManager: CameraManager? = null
    @Volatile private var registeredTorchCallback: CameraManager.TorchCallback? = null
    @Volatile private var torchOnByUser: Boolean = false
    @Volatile private var cameraUnavailable: Boolean = false
    @Volatile private var lastFlashTriggerMs: Long = 0L
    private val flashingByUs = AtomicBoolean(false)

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader) {
        systemClassLoader = classLoader
        reloadConfig()
        hookActivityManagerContext(classLoader)
        hookNotificationPipeline(classLoader)
    }

    fun exportState(out: MutableMap<String, Any>) {
        systemContext?.let { out["flash_sys_ctx"] = it }
        attentionHelperInstance?.let { out["flash_nah"] = it }
        nmsInstance?.let { out["flash_nms"] = it }
    }

    fun restoreState(saved: Map<*, *>) {
        systemContext = saved["flash_sys_ctx"] as? Context
        attentionHelperInstance = saved["flash_nah"]
        nmsInstance = saved["flash_nms"]
        reloadConfig()
    }

    fun cleanupForHotReload() {
        enabled = false
        synchronized(this) {
            val cm = registeredCameraManager
            val cb = registeredTorchCallback
            registeredCameraManager = null
            registeredTorchCallback = null
            torchCallbackRegistered = false
            if (cm != null && cb != null) {
                runCatching { cm.unregisterTorchCallback(cb) }
            }
            flashHandler?.removeCallbacksAndMessages(null)
            flashHandler = null
            runCatching { flashThread?.quitSafely() }
            flashThread = null
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_FLASH_NOTIF_ALL_APPS ||
            key == HookPreferences.KEY_FLASH_NOTIF_APP_LIST ||
            key == HookPreferences.KEY_FLASH_NOTIF_SCREEN_OFF_ONLY ||
            key == HookPreferences.KEY_FLASH_NOTIF_RESPECT_DND ||
            key == HookPreferences.KEY_FLASH_NOTIF_BLINK_COUNT ||
            key == HookPreferences.KEY_FLASH_NOTIF_BLINK_MS ||
            key == HookPreferences.KEY_FLASH_NOTIF_TEST_REQUEST
        ) {
            val prevToken = lastTestToken
            reloadConfig()
            val curToken = lastTestToken
            if ((key == null || key == HookPreferences.KEY_FLASH_NOTIF_TEST_REQUEST) &&
                curToken.isNotEmpty() &&
                curToken != prevToken &&
                isFreshTestToken(curToken)
            ) {
                module.log(Log.INFO, TAG, "Received live test flash request ($curToken)")
                triggerFlashSequence(isTest = true)
            }
        }
    }

    private fun isFreshTestToken(token: String): Boolean {
        val sep = token.lastIndexOf('|')
        if (sep <= 0) return true
        val ts = token.substring(sep + 1).toLongOrNull() ?: return true
        return abs(System.currentTimeMillis() - ts) <= 30_000L
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        if (prefs == null) {
            enabled = false
            return
        }
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        allAppsMode = runCatching {
            prefs.getBoolean(HookPreferences.KEY_FLASH_NOTIF_ALL_APPS, true)
        }.getOrDefault(true)
        selectedPackages = HookPreferences.parsePackageSet(
            runCatching { prefs.getString(HookPreferences.KEY_FLASH_NOTIF_APP_LIST, "") }.getOrNull(),
        )
        onlyScreenOff = runCatching {
            prefs.getBoolean(HookPreferences.KEY_FLASH_NOTIF_SCREEN_OFF_ONLY, true)
        }.getOrDefault(true)
        respectDnd = runCatching {
            prefs.getBoolean(HookPreferences.KEY_FLASH_NOTIF_RESPECT_DND, true)
        }.getOrDefault(true)
        blinkCount = runCatching {
            prefs.getInt(HookPreferences.KEY_FLASH_NOTIF_BLINK_COUNT, 2)
        }.getOrDefault(2).coerceIn(1, 6)
        blinkMs = runCatching {
            prefs.getInt(HookPreferences.KEY_FLASH_NOTIF_BLINK_MS, 200)
        }.getOrDefault(200).coerceIn(100, 500)
        lastTestToken = runCatching {
            prefs.getString(HookPreferences.KEY_FLASH_NOTIF_TEST_REQUEST, "")
        }.getOrNull().orEmpty()
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookActivityManagerContext(cl: ClassLoader) {
        runCatching {
            val amsCls = Class.forName("com.android.server.am.ActivityManagerService", false, cl)
            val ctxField = findFieldInHierarchy(amsCls, "mContext") ?: return
            for (method in amsCls.declaredMethods) {
                if (method.name != "systemReady") continue
                module.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (systemContext == null) {
                            systemContext = runCatching { ctxField.get(chain.thisObject) as? Context }.getOrNull()
                        }
                        chain.proceed()
                    }
            }
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookNotificationPipeline(cl: ClassLoader) {
        // 1. Primary path for Android 15 (OriginOS 5) & Android 16 (OriginOS 6):
        //    NotificationAttentionHelper.buzzBeepBlinkLocked(NotificationRecord, Signals) -> int
        val hookedAttentionHelper = hookNotificationAttentionHelper(cl)
        if (hookedAttentionHelper > 0) {
            module.log(
                Log.INFO,
                TAG,
                "Hooked NotificationAttentionHelper.buzzBeepBlinkLocked ($hookedAttentionHelper methods)",
            )
            return
        }

        // 2. Fallback path for Android 14 or custom ROMs where buzzBeepBlinkLocked remains on NMS
        runCatching {
            val nmsCls = Class.forName("com.android.server.notification.NotificationManagerService", false, cl)
            nmsContextField = findFieldInHierarchy(nmsCls, "mContext")
            nmsGetContextMethod = runCatching { nmsCls.getMethod("getContext") }.getOrNull()

            var hookedBuzz = 0
            for (method in nmsCls.declaredMethods) {
                if (method.name == "buzzBeepBlinkLocked" && method.parameterCount >= 1) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (nmsInstance == null) nmsInstance = chain.thisObject
                            val res = chain.proceed()
                            if (enabled) {
                                handleNotificationRecord(chain.getArg(0), buzzResult = res as? Int)
                            }
                            res
                        }
                    hookedBuzz++
                }
            }

            if (hookedBuzz > 0) {
                module.log(Log.INFO, TAG, "Hooked NotificationManagerService.buzzBeepBlinkLocked ($hookedBuzz methods)")
                return
            }

            var hookedFallback = 0
            for (method in nmsCls.declaredMethods) {
                if (method.name == "notifyListenersPostedAndLogLocked" && method.parameterCount >= 1) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (nmsInstance == null) nmsInstance = chain.thisObject
                            val res = chain.proceed()
                            if (enabled) {
                                handleNotificationRecord(chain.getArg(0), buzzResult = null)
                            }
                            res
                        }
                    hookedFallback++
                }
            }
            module.log(Log.INFO, TAG, "Hooked NotificationManagerService fallback ($hookedFallback methods)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "NotificationManagerService flash hook failed: ${err.message}")
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookNotificationAttentionHelper(cl: ClassLoader): Int {
        return runCatching {
            val nahCls = Class.forName("com.android.server.notification.NotificationAttentionHelper", false, cl)
            attentionContextField = findFieldInHierarchy(nahCls, "mContext")
            var hooked = 0
            for (method in nahCls.declaredMethods) {
                if (method.name != "buzzBeepBlinkLocked" || method.parameterCount < 1) continue
                method.isAccessible = true
                module.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (attentionHelperInstance == null) {
                            attentionHelperInstance = chain.thisObject
                            if (systemContext == null) {
                                systemContext = runCatching {
                                    attentionContextField?.get(chain.thisObject) as? Context
                                }.getOrNull()
                            }
                        }
                        val res = chain.proceed()
                        if (enabled) {
                            handleNotificationRecord(chain.getArg(0), buzzResult = res as? Int)
                        }
                        res
                    }
                hooked++
            }
            hooked
        }.getOrDefault(0)
    }

    private fun handleNotificationRecord(record: Any?, buzzResult: Int?) {
        if (record == null) return
        val sbn = extractSbn(record) ?: return
        val pkg = sbn.packageName
        if (pkg.isNullOrEmpty()) return

        val isOriginHooksTest = pkg == ORIGINHOOKS_PACKAGE && sbn.tag == TEST_NOTIF_TAG

        if (!isOriginHooksTest) {
            if (allAppsMode) {
                if (pkg in NOISY_SYSTEM_PACKAGES || pkg.startsWith("com.qualcomm.")) return
            } else {
                if (pkg !in selectedPackages) return
            }
        }

        val notif = sbn.notification ?: return
        val flags = notif.flags
        if ((flags and Notification.FLAG_ONGOING_EVENT) != 0) return
        if ((flags and Notification.FLAG_FOREGROUND_SERVICE) != 0) return
        if ((flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val importance = extractImportance(record)
        if (!isOriginHooksTest && importance in 0 until NotificationManager.IMPORTANCE_DEFAULT) return

        // Filter out explicitly silent updates / group-suppressed / silent-flagged notifications
        // while keeping flash active when the phone ringer is simply on Silent/Vibrate mode.
        if (buzzResult != null && !isOriginHooksTest) {
            if ((buzzResult and MUTE_SILENT_MASK) != 0) return
            if (respectDnd && (buzzResult and MUTE_REASON_DND) != 0) return
        }

        if (respectDnd && isRecordIntercepted(record)) return

        val ctx = resolveContext() ?: return
        if (onlyScreenOff) {
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
            if (pm?.isInteractive == true) return
        }
        if (respectDnd) {
            val zenMode = runCatching {
                Settings.Global.getInt(ctx.contentResolver, "zen_mode", 0)
            }.getOrDefault(0)
            if (zenMode != 0) return
        }

        val now = SystemClock.elapsedRealtime()
        if (!isOriginHooksTest && now - lastFlashTriggerMs < COOLDOWN_MS) return
        lastFlashTriggerMs = now

        if (isOriginHooksTest) {
            module.log(Log.INFO, TAG, "Triggered camera flash for OriginHooks test notification")
        }
        triggerFlashSequence(isTest = false)
    }

    private fun triggerFlashSequence(isTest: Boolean) {
        val ctx = resolveContext()
        if (ctx == null) {
            module.log(Log.WARN, TAG, "Cannot trigger flash (isTest=$isTest): system Context unavailable")
            return
        }
        val handler = ensureFlashHandler()
        val count = blinkCount.coerceIn(1, 6)
        val durationMs = blinkMs.coerceIn(100, 500).toLong()

        handler.post {
            if (!flashingByUs.compareAndSet(false, true)) return@post
            val token = Binder.clearCallingIdentity()
            var cm: CameraManager? = null
            var camId: String? = null
            var usedVivoFallback = false
            try {
                cm = ctx.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
                if (cm != null) {
                    ensureTorchCallback(cm, handler)
                    camId = resolveRearFlashCameraId(cm)
                }

                // Never disrupt active camera or turn off a user-enabled flashlight
                if (!isTest && (torchOnByUser || cameraUnavailable)) {
                    return@post
                }
                if (isTest && cameraUnavailable) {
                    return@post
                }

                for (i in 0 until count) {
                    if (!isTest && onlyScreenOff) {
                        val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
                        if (pm?.isInteractive == true) break
                    }
                    val turnedOn = setTorchState(ctx, cm, camId, true)
                    if (!turnedOn) {
                        usedVivoFallback = setVivoFlashlightFallback(ctx, true)
                        if (!usedVivoFallback) break
                    }
                    Thread.sleep(durationMs)
                    if (usedVivoFallback) {
                        setVivoFlashlightFallback(ctx, false)
                    } else {
                        setTorchState(ctx, cm, camId, false)
                    }
                    if (i < count - 1) {
                        Thread.sleep(durationMs)
                    }
                }
            } catch (err: Throwable) {
                module.log(Log.WARN, TAG, "Flash sequence skipped: ${err.message}")
            } finally {
                if (usedVivoFallback) {
                    setVivoFlashlightFallback(ctx, false)
                } else if (cm != null && camId != null) {
                    runCatching { cm.setTorchMode(camId, false) }
                }
                Binder.restoreCallingIdentity(token)
                // Brief settle delay before re-enabling external torch state tracking
                handler.postDelayed({ flashingByUs.set(false) }, 120L)
            }
        }
    }

    private fun setTorchState(ctx: Context, cm: CameraManager?, camId: String?, on: Boolean): Boolean {
        if (cm == null || camId.isNullOrEmpty()) return false
        return runCatching {
            cm.setTorchMode(camId, on)
            true
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "CameraManager.setTorchMode($camId, $on) failed: ${err.message}")
            // Reset cached cameraId so next attempt re-resolves cleanly
            rearFlashCameraId = null
        }.getOrDefault(false)
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun setVivoFlashlightFallback(ctx: Context, on: Boolean): Boolean {
        val cl = systemClassLoader ?: ctx.classLoader
        return runCatching {
            val ctrlCls = Class.forName("com.android.server.policy.key.VivoFlashlightController", false, cl)
            val inst = ctrlCls.getMethod("getInstance", Context::class.java).invoke(null, ctx)
                ?: return@runCatching false
            ctrlCls.getMethod("setFlashLight", Boolean::class.javaPrimitiveType).invoke(inst, on)
            true
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "VivoFlashlightController fallback failed: ${err.message}")
        }.getOrDefault(false)
    }

    private fun ensureFlashHandler(): Handler {
        val existing = flashHandler
        if (existing != null) return existing
        synchronized(this) {
            val again = flashHandler
            if (again != null) return again
            val thread = HandlerThread("OriginHooks-FlashNotif").apply { start() }
            flashThread = thread
            return Handler(thread.looper).also { flashHandler = it }
        }
    }

    private fun ensureTorchCallback(cm: CameraManager, handler: Handler) {
        if (torchCallbackRegistered) return
        synchronized(this) {
            if (torchCallbackRegistered) return
            runCatching {
                val cb = object : CameraManager.TorchCallback() {
                    override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                        if (cameraId == rearFlashCameraId && !flashingByUs.get()) {
                            torchOnByUser = enabled
                            cameraUnavailable = false
                        }
                    }

                    override fun onTorchModeUnavailable(cameraId: String) {
                        if (cameraId == rearFlashCameraId && !flashingByUs.get()) {
                            cameraUnavailable = true
                        }
                    }
                }
                cm.registerTorchCallback(cb, handler)
                registeredCameraManager = cm
                registeredTorchCallback = cb
                torchCallbackRegistered = true
            }
        }
    }

    private fun resolveRearFlashCameraId(cm: CameraManager): String? {
        rearFlashCameraId?.let { return it }
        return runCatching {
            var firstRearId: String? = null
            var fallbackId: String? = null
            for (id in cm.cameraIdList) {
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                if (!hasFlash) continue
                if (fallbackId == null) fallbackId = id
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                if (facing == CameraCharacteristics.LENS_FACING_BACK) {
                    // VivoFlashlightController strictly prefers cameraId "0" on multi-lens Vivo/iQOO devices
                    if (id == "0") {
                        rearFlashCameraId = id
                        return id
                    }
                    if (firstRearId == null) firstRearId = id
                }
            }
            val chosen = firstRearId ?: fallbackId
            rearFlashCameraId = chosen
            chosen
        }.getOrNull()
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun resolveContext(): Context? {
        systemContext?.let { return it }

        val nah = attentionHelperInstance
        if (nah != null) {
            val fromNah = runCatching { attentionContextField?.get(nah) as? Context }.getOrNull()
            if (fromNah != null) {
                systemContext = fromNah
                return fromNah
            }
        }

        val nms = nmsInstance
        if (nms != null) {
            val fromMethod = runCatching { nmsGetContextMethod?.invoke(nms) as? Context }.getOrNull()
            if (fromMethod != null) {
                systemContext = fromMethod
                return fromMethod
            }
            val fromField = runCatching { nmsContextField?.get(nms) as? Context }.getOrNull()
            if (fromField != null) {
                systemContext = fromField
                return fromField
            }
        }

        val fromAt = runCatching {
            val atCls = Class.forName("android.app.ActivityThread")
            val at = atCls.getMethod("currentActivityThread").invoke(null) ?: return@runCatching null
            (atCls.getMethod("getSystemContext").invoke(at) as? Context)
                ?: (atCls.getMethod("getApplication").invoke(at) as? Context)
        }.getOrNull()
        if (fromAt != null) {
            systemContext = fromAt
            return fromAt
        }
        return null
    }

    private fun extractSbn(record: Any): StatusBarNotification? {
        if (record is StatusBarNotification) return record
        val cls = record.javaClass
        if (recordGetSbnMethod == null || recordGetSbnMethod?.declaringClass != cls) {
            recordGetSbnMethod = runCatching { cls.getMethod("getSbn") }.getOrNull()
        }
        val fromMethod = runCatching { recordGetSbnMethod?.invoke(record) as? StatusBarNotification }.getOrNull()
        if (fromMethod != null) return fromMethod
        if (recordSbnField == null || recordSbnField?.declaringClass != cls) {
            recordSbnField = findFieldInHierarchy(cls, "sbn")
        }
        return runCatching { recordSbnField?.get(record) as? StatusBarNotification }.getOrNull()
    }

    private fun extractImportance(record: Any): Int {
        val cls = record.javaClass
        if (recordGetImportanceMethod == null || recordGetImportanceMethod?.declaringClass != cls) {
            recordGetImportanceMethod = runCatching { cls.getMethod("getImportance") }.getOrNull()
        }
        return runCatching {
            (recordGetImportanceMethod?.invoke(record) as? Int) ?: NotificationManager.IMPORTANCE_DEFAULT
        }.getOrDefault(NotificationManager.IMPORTANCE_DEFAULT)
    }

    private fun isRecordIntercepted(record: Any): Boolean {
        val cls = record.javaClass
        if (recordIsInterceptedMethod == null || recordIsInterceptedMethod?.declaringClass != cls) {
            recordIsInterceptedMethod = runCatching { cls.getMethod("isIntercepted") }.getOrNull()
        }
        return runCatching {
            (recordIsInterceptedMethod?.invoke(record) as? Boolean) ?: false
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
        private const val TAG = "OriginHooks/FlashNotif"
        private const val COOLDOWN_MS = 1500L
        const val ORIGINHOOKS_PACKAGE = "io.github.doctor1911.originhooks"
        const val TEST_NOTIF_TAG = "flash_notif_test"

        // Bitmask values from AOSP NotificationAttentionHelper (Android 15 & 16)
        private const val MUTE_REASON_SILENT_UPDATE = 64
        private const val MUTE_REASON_POST_SILENTLY = 128
        private const val MUTE_REASON_DND = 512
        private const val MUTE_REASON_GROUP_ALERT = 1024
        private const val MUTE_REASON_FLAG_SILENT = 2048
        private const val MUTE_SILENT_MASK =
            MUTE_REASON_SILENT_UPDATE or
                MUTE_REASON_POST_SILENTLY or
                MUTE_REASON_GROUP_ALERT or
                MUTE_REASON_FLAG_SILENT

        private val NOISY_SYSTEM_PACKAGES = setOf(
            "android",
            "com.android.systemui",
            "com.android.providers.downloads",
            "com.android.bluetooth",
            "com.android.nfc",
            "com.android.vending",
            "com.vivo.abe",
            "com.vivo.daemonService",
            "com.vivo.pem",
            "com.iqoo.powersaving",
            "com.iqoo.secure",
        )
    }
}
