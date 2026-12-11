package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.KeyguardManager
import android.content.Context
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings

/**
 * Shared native ContextualSearchManagerService launcher used across system_server,
 * com.android.systemui, and com.vivo.upslide (Android 15/16, API 35/36).
 */
object CtsNativeLauncher {

    const val ENTRYPOINT_LONG_PRESS_NAV_HANDLE = 1
    const val ENTRYPOINT_LONG_PRESS_HOME = 2

    private val mainHandler = Handler(Looper.getMainLooper())

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun canLaunchFromNavigation(context: Context, classLoader: ClassLoader): Boolean {
        return runCatching {
            val km = context.getSystemService(KeyguardManager::class.java) ?: return false
            val pm = context.getSystemService(PowerManager::class.java) ?: return false
            val am = context.getSystemService(ActivityManager::class.java) ?: return false
            if (km.isKeyguardLocked || !pm.isInteractive || am.lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE) {
                return false
            }
            val currentUser = getCurrentUser(classLoader)
            val getIntForUser = Settings.Secure::class.java.getMethod(
                "getIntForUser",
                android.content.ContentResolver::class.java,
                String::class.java,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
            )
            val setupComplete = getIntForUser.invoke(
                null,
                context.contentResolver,
                "user_setup_complete",
                0,
                currentUser,
            ) as? Int ?: 0
            setupComplete == 1
        }.getOrDefault(false)
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun startContextualSearch(
        classLoader: ClassLoader,
        entrypoint: Int = ENTRYPOINT_LONG_PRESS_NAV_HANDLE,
        clearIdentity: Boolean = false,
    ): Boolean {
        val token = if (clearIdentity) Binder.clearCallingIdentity() else 0L
        return try {
            val smCls = Class.forName("android.os.ServiceManager", false, classLoader)
            val binder = smCls.getMethod("getService", String::class.java)
                .invoke(null, "contextual_search") as? IBinder ?: return false
            val stubCls = Class.forName(
                "android.app.contextualsearch.IContextualSearchManager\$Stub",
                false,
                classLoader,
            )
            val svc = stubCls.getMethod("asInterface", IBinder::class.java)
                .invoke(null, binder) ?: return false
            val currentUser = getCurrentUser(classLoader)
            // OriginOS 6 (Android 16) exposes startContextualSearchAsUser(int, int);
            // OriginOS 5 (Android 15) exposes startContextualSearch(int).
            val startAsUser = runCatching {
                svc.javaClass.getMethod(
                    "startContextualSearchAsUser",
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                )
            }.getOrNull()
            if (startAsUser != null) {
                startAsUser.invoke(svc, entrypoint, currentUser)
            } else {
                val startStandard = svc.javaClass.getMethod(
                    "startContextualSearch",
                    Int::class.javaPrimitiveType,
                )
                startStandard.invoke(svc, entrypoint)
            }
            true
        } catch (_: Throwable) {
            false
        } finally {
            if (clearIdentity) {
                Binder.restoreCallingIdentity(token)
            }
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun launchFromNavigation(
        context: Context,
        classLoader: ClassLoader,
        entrypoint: Int,
        delayMs: Long = 0L,
        beforeStart: (() -> Unit)? = null,
    ): Boolean {
        if (!canLaunchFromNavigation(context, classLoader)) return false
        runCatching { beforeStart?.invoke() }
        val safeDelay = delayMs.coerceIn(0L, 1000L)
        if (safeDelay > 0L) {
            mainHandler.postDelayed(
                { startContextualSearch(classLoader, entrypoint, clearIdentity = false) },
                safeDelay,
            )
            return true
        }
        return startContextualSearch(classLoader, entrypoint, clearIdentity = false)
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun getCurrentUser(classLoader: ClassLoader): Int = runCatching {
        val amCls = Class.forName("android.app.ActivityManager", false, classLoader)
        (amCls.getMethod("getCurrentUser").invoke(null) as? Int) ?: 0
    }.getOrDefault(0)
}
