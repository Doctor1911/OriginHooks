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
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Feature #30 (system_server, Dual OriginOS 5 + OriginOS 6):
 * Camera Flash Notification (Nháy đèn Flash thông báo cho mọi ứng dụng).
 *
 * OriginOS's built-in "Flash notification" only supports Incoming Calls, SMS, and Calendar events.
 * Running inside `system_server` (UID 1000 — zero background app drain, native CameraManager
 * torch permission on both Android 15 / OS 5 and Android 16 / OS 6):
 * - Hooks `NotificationManagerService.buzzBeepBlinkLocked(NotificationRecord)` (with fallback to
 *   `notifyListenersPostedAndLogLocked`) so only genuine alerting notifications trigger the flash.
 * - Respects per-app / all-apps filter, screen-off-only toggle, Do Not Disturb (ZenMode +
 *   `record.isIntercepted()`), ongoing/summary/silent notification filtering, and active camera
 *   or user-enabled flashlight safety via `CameraManager.TorchCallback`.
 */
class FlashNotificationHook(
    private val module: XposedModule,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_FLASH_NOTIF)

    @Volatile private var enabled: Boolean = false
    @Volatile private var allAppsMode: Boolean = true
    @Volatile private var selectedPackages: Set<String> = emptySet()
    @Volatile private var onlyScreenOff: Boolean = true
    @Volatile private var respectDnd: Boolean = true
    @Volatile private var blinkCount: Int = 2
    @Volatile private var blinkMs: Int = 200
    @Volatile private var lastTestToken: String = ""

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
    @Volatile private var torchOnByUser: Boolean = false
    @Volatile private var cameraUnavailable: Boolean = false
    @Volatile private var lastFlashTriggerMs: Long = 0L
    private val flashingByUs = AtomicBoolean(false)

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader) {
        reloadConfig()
        hookNotificationManagerService(classLoader)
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
            if (key == HookPreferences.KEY_FLASH_NOTIF_TEST_REQUEST &&
                lastTestToken.isNotEmpty() &&
                lastTestToken != prevToken
            ) {
                triggerFlashSequence(isTest = true)
            }
        }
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
    private fun hookNotificationManagerService(cl: ClassLoader) {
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
                                handleNotificationRecord(chain.getArg(0))
                            }
                            res
                        }
                    hookedBuzz++
                }
            }

            if (hookedBuzz == 0) {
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
                                    handleNotificationRecord(chain.getArg(0))
                                }
                                res
                            }
                        hookedFallback++
                    }
                }
                module.log(Log.INFO, TAG, "Hooked NotificationManagerService fallback ($hookedFallback methods)")
            } else {
                module.log(Log.INFO, TAG, "Hooked NotificationManagerService.buzzBeepBlinkLocked ($hookedBuzz methods)")
            }
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "NotificationManagerService flash hook failed: ${err.message}")
        }
    }

    private fun handleNotificationRecord(record: Any?) {
        if (record == null) return
        val sbn = extractSbn(record) ?: return
        val pkg = sbn.packageName
        if (pkg.isNullOrEmpty()) return

        if (allAppsMode) {
            if (pkg in NOISY_SYSTEM_PACKAGES || pkg.startsWith("com.qualcomm.")) return
        } else {
            if (pkg !in selectedPackages) return
        }

        val notif = sbn.notification ?: return
        val flags = notif.flags
        if ((flags and Notification.FLAG_ONGOING_EVENT) != 0) return
        if ((flags and Notification.FLAG_FOREGROUND_SERVICE) != 0) return
        if ((flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val importance = extractImportance(record)
        if (importance in 0 until NotificationManager.IMPORTANCE_DEFAULT) return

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
        if (now - lastFlashTriggerMs < COOLDOWN_MS) return
        lastFlashTriggerMs = now

        triggerFlashSequence(isTest = false)
    }

    private fun triggerFlashSequence(isTest: Boolean) {
        val ctx = resolveContext() ?: return
        val handler = ensureFlashHandler()
        val count = blinkCount.coerceIn(1, 6)
        val durationMs = blinkMs.coerceIn(100, 500).toLong()

        handler.post {
            if (!flashingByUs.compareAndSet(false, true)) return@post
            val token = Binder.clearCallingIdentity()
            var cm: CameraManager? = null
            var camId: String? = null
            try {
                cm = ctx.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return@post
                ensureTorchCallback(cm, handler)
                camId = resolveRearFlashCameraId(cm) ?: return@post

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
                    cm.setTorchMode(camId, true)
                    Thread.sleep(durationMs)
                    cm.setTorchMode(camId, false)
                    if (i < count - 1) {
                        Thread.sleep(durationMs)
                    }
                }
            } catch (err: Throwable) {
                module.log(Log.WARN, TAG, "Flash sequence skipped: ${err.message}")
            } finally {
                if (cm != null && camId != null) {
                    runCatching { cm.setTorchMode(camId, false) }
                }
                Binder.restoreCallingIdentity(token)
                // Brief settle delay before re-enabling external torch state tracking
                handler.postDelayed({ flashingByUs.set(false) }, 120L)
            }
        }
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
                cm.registerTorchCallback(
                    object : CameraManager.TorchCallback() {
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
                    },
                    handler,
                )
                torchCallbackRegistered = true
            }
        }
    }

    private fun resolveRearFlashCameraId(cm: CameraManager): String? {
        rearFlashCameraId?.let { return it }
        return runCatching {
            var fallbackId: String? = null
            for (id in cm.cameraIdList) {
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                if (!hasFlash) continue
                if (fallbackId == null) fallbackId = id
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                if (facing == CameraCharacteristics.LENS_FACING_BACK) {
                    rearFlashCameraId = id
                    return id
                }
            }
            rearFlashCameraId = fallbackId
            fallbackId
        }.getOrNull()
    }

    private fun resolveContext(): Context? {
        val nms = nmsInstance ?: return null
        val fromMethod = runCatching { nmsGetContextMethod?.invoke(nms) as? Context }.getOrNull()
        if (fromMethod != null) return fromMethod
        return runCatching { nmsContextField?.get(nms) as? Context }.getOrNull()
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
