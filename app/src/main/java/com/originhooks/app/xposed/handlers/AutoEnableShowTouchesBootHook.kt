package com.originhooks.app.xposed.handlers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule

/**
 * Companion system_server hook for Feature #1:
 * Automatically enables Settings.System.show_touches = 1 on device boot / unlock
 * when both Feature #1 and its "auto-enable on reboot" sub-option are turned on.
 */
class AutoEnableShowTouchesBootHook(
    private val module: XposedModule,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val featureEnabledKey = HookPreferences.featureEnabledKey(
        FeatureRegistry.FEATURE_SMARTSHOT_KEEP_SHOW_TOUCHES,
    )
    private val autoBootKey = HookPreferences.KEY_SMARTSHOT_AUTO_ENABLE_ON_BOOT

    @Volatile private var systemContext: Context? = null
    @Volatile private var receiverRegistered = false
    private val mainHandler = Handler(Looper.getMainLooper())

    fun install(classLoader: ClassLoader) {
        runCatching {
            val cls = Class.forName("com.android.server.input.InputManagerService", false, classLoader)
            for (method in cls.declaredMethods) {
                if (method.name == "systemRunning") {
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            captureContext(chain.thisObject)
                            registerBootReceiver()
                            // Run once shortly after systemRunning, and again on BOOT_COMPLETED / USER_UNLOCKED
                            mainHandler.postDelayed({ maybeEnableShowTouches("systemRunning") }, 3_000L)
                            res
                        }
                }
            }
            module.log(Log.INFO, TAG, "Hooked InputManagerService.systemRunning for boot auto-enable")
        }.onFailure { err ->
            module.log(Log.ERROR, TAG, "Failed to install boot auto-enable hook", err)
        }
    }

    private fun captureContext(ims: Any?) {
        if (ims == null || systemContext != null) return
        runCatching {
            val f = ims.javaClass.getDeclaredField("mContext")
            f.isAccessible = true
            val v = f.get(ims)
            if (v is Context) systemContext = v
        }
    }

    private fun registerBootReceiver() {
        if (receiverRegistered) return
        val ctx = systemContext ?: return
        receiverRegistered = true

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val action = intent?.action ?: return
                mainHandler.postDelayed({ maybeEnableShowTouches(action) }, 1_000L)
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BOOT_COMPLETED)
            addAction(Intent.ACTION_LOCKED_BOOT_COMPLETED)
            addAction(Intent.ACTION_USER_UNLOCKED)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                ctx.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                ctx.registerReceiver(receiver, filter)
            }
        }.onFailure { err ->
            receiverRegistered = false
            module.log(Log.WARN, TAG, "Failed to register boot receiver", err)
        }
    }

    private fun maybeEnableShowTouches(trigger: String) {
        val ctx = systemContext ?: return
        val prefs = prefsProvider() ?: return
        val featureOn = runCatching { prefs.getBoolean(featureEnabledKey, false) }.getOrDefault(false)
        val autoBootOn = runCatching { prefs.getBoolean(autoBootKey, false) }.getOrDefault(false)
        if (!featureOn || !autoBootOn) return

        val token = Binder.clearCallingIdentity()
        try {
            val cr = ctx.contentResolver
            val current = Settings.System.getInt(cr, "show_touches", 0)
            if (current != 1) {
                Settings.System.putInt(cr, "show_touches", 1)
                module.log(Log.INFO, TAG, "Auto-enabled show_touches=1 on $trigger")
            }
        } catch (err: Throwable) {
            module.log(Log.ERROR, TAG, "Failed to auto-enable show_touches on $trigger", err)
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    companion object {
        private const val TAG = "OriginHooks/BootShowTouches"
    }
}
