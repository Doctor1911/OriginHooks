package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.SharedPreferences
import android.os.Binder
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
import kotlin.math.abs

/**
 * Pure-LSPosed bridge inside system_server that executes 1-tap forceStopPackage()
 * for OriginHooks' whitelisted target apps without requiring root (su).
 *
 * Triggered exclusively via OriginHooks' own RemotePreferences (only writable by OriginHooks).
 */
class ForceStopBridgeHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    @Volatile private var systemClassLoader: ClassLoader? = null
    @Volatile private var amsInstance: Any? = null
    @Volatile private var forceStopMethod: Method? = null
    @Volatile private var lastProcessedToken: String? = null
    @Volatile private var lastSystemUiRestartElapsedMs: Long = 0L
    @Volatile private var cleanedUp: Boolean = false
    private val mainHandler = Handler(Looper.getMainLooper())

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader) {
        systemClassLoader = classLoader
        runCatching {
            val amsClass = Class.forName(
                "com.android.server.am.ActivityManagerService",
                false,
                classLoader,
            )

            val forceStop = amsClass.getDeclaredMethod(
                "forceStopPackage",
                String::class.java,
                Int::class.javaPrimitiveType,
            ).apply { isAccessible = true }
            forceStopMethod = forceStop

            var hookedCount = 0
            for (method in amsClass.declaredMethods) {
                if (method.name == "systemReady") {
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            amsInstance = chain.thisObject
                            chain.proceed()
                        }
                    hookedCount++
                }
            }

            if (hookedCount == 0) {
                for (ctor in amsClass.declaredConstructors) {
                    module.hook(ctor)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            amsInstance = chain.thisObject
                            res
                        }
                }
            }

            module.log(Log.INFO, TAG, "Installed ForceStopBridgeHook (systemReady hooks=$hookedCount)")
        }.onFailure { err ->
            module.log(Log.ERROR, TAG, "Failed to install ForceStopBridgeHook", err)
        }
    }

    fun exportState(out: MutableMap<String, Any>) {
        amsInstance?.let { out["fs_ams"] = it }
        if (lastSystemUiRestartElapsedMs > 0L) {
            out["fs_last_sysui_ms"] = lastSystemUiRestartElapsedMs
        }
    }

    fun restoreState(saved: Map<*, *>) {
        amsInstance = saved["fs_ams"]
        (saved["fs_last_sysui_ms"] as? Long)?.let { lastSystemUiRestartElapsedMs = it }
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        mainHandler.removeCallbacksAndMessages(null)
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp || key != HookPreferences.KEY_FORCE_STOP_REQUEST) return
        val raw = runCatching {
            prefsProvider()?.getString(HookPreferences.KEY_FORCE_STOP_REQUEST, null)
        }.getOrNull() ?: return

        if (raw == lastProcessedToken) return
        lastProcessedToken = raw

        val sep = raw.lastIndexOf('|')
        if (sep <= 0) return
        val pkgPart = raw.substring(0, sep)
        val ts = raw.substring(sep + 1).toLongOrNull() ?: return

        if (abs(System.currentTimeMillis() - ts) > 30_000L) return

        val allRequested = pkgPart.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        val targets = allRequested.filter { it in ALLOWED_PACKAGES }
        val rejected = allRequested.filterNot { it in ALLOWED_PACKAGES }
        if (rejected.isNotEmpty()) {
            module.log(Log.WARN, TAG, "Ignored non-whitelisted forceStop packages: $rejected")
        }
        if (targets.isEmpty()) return

        mainHandler.post {
            executeForceStop(targets)
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun resolveAms(): Any? {
        amsInstance?.let { return it }
        return runCatching {
            val smCls = Class.forName("android.os.ServiceManager", false, systemClassLoader)
            smCls.getMethod("getService", String::class.java).invoke(null, "activity")
        }.getOrNull()?.also { amsInstance = it }
    }

    private fun executeForceStop(packages: List<String>) {
        val ams = resolveAms()
        if (ams == null) {
            module.log(Log.WARN, TAG, "ActivityManagerService unavailable for forceStop: $packages")
            return
        }
        val method = forceStopMethod ?: runCatching {
            ams.javaClass.getMethod(
                "forceStopPackage",
                String::class.java,
                Int::class.javaPrimitiveType,
            ).apply { isAccessible = true }
        }.getOrNull()?.also { forceStopMethod = it }

        val token = Binder.clearCallingIdentity()
        try {
            for (pkg in packages) {
                if (pkg == FeatureRegistry.PKG_SYSTEMUI) {
                    // SystemUI is android:persistent="true", so forceStopPackage() ignores it.
                    // Guard against rapid consecutive kills which trip LSPosed's SafeMode watchdog
                    // ("System UI crashed too many times, stop all modules and enter safe mode").
                    val nowElapsed = SystemClock.elapsedRealtime()
                    val sinceLast = nowElapsed - lastSystemUiRestartElapsedMs
                    if (lastSystemUiRestartElapsedMs > 0L && sinceLast in 0L until SYSTEMUI_RESTART_COOLDOWN_MS) {
                        val remainSec = ((SYSTEMUI_RESTART_COOLDOWN_MS - sinceLast) + 999L) / 1000L
                        module.log(
                            Log.WARN,
                            TAG,
                            "Skipped SystemUI restart (cooldown ${remainSec}s remaining) to prevent LSPosed Safe Mode",
                        )
                        continue
                    }
                    lastSystemUiRestartElapsedMs = nowElapsed
                    // Record current PID and kill only if SystemUiBlurHook didn't already self-restart it.
                    val pidBefore = findRunningProcessPids(ams, FeatureRegistry.PKG_SYSTEMUI).firstOrNull() ?: -1
                    if (pidBefore > 0) {
                        mainHandler.postDelayed({
                            if (cleanedUp) return@postDelayed
                            val innerToken = Binder.clearCallingIdentity()
                            try {
                                val pidsNow = findRunningProcessPids(ams, FeatureRegistry.PKG_SYSTEMUI)
                                if (pidBefore in pidsNow) {
                                    Process.killProcess(pidBefore)
                                    module.log(Log.INFO, TAG, "Restarted persistent com.android.systemui (pid=$pidBefore)")
                                }
                            } finally {
                                Binder.restoreCallingIdentity(innerToken)
                            }
                        }, 400L)
                    }
                    continue
                }

                if (pkg == FeatureRegistry.PKG_VIVO_FINGERPRINTUI) {
                    // FingerprintUI is android:persistent="true" running inside shared process "com.vivo.biometrics"
                    // (together with FaceUI). forceStopPackage() ignores persistent apps, so kill the process directly
                    // and let ActivityManagerService immediately respawn it with LSPosed hooks attached.
                    val pids = findRunningProcessPids(ams, pkg) +
                        findRunningProcessPids(ams, FeatureRegistry.PROC_VIVO_BIOMETRICS)
                    for (pid in pids.distinct()) {
                        if (pid > 0 && pid != Process.myPid()) {
                            runCatching {
                                Process.killProcess(pid)
                                module.log(Log.INFO, TAG, "Restarted persistent FingerprintUI / com.vivo.biometrics (pid=$pid)")
                            }
                        }
                    }
                    continue
                }

                if (pkg == FeatureRegistry.PKG_VIVO_GAMECUBE) {
                    // Never call forceStopPackage() or kill com.vivo.gamecube:daemon (GameDaemonService),
                    // otherwise GameWatch loses its u0 binding and the GameCube sidebar stops launching
                    // until reboot. Only restart the UI/sidebar processes (:assistantui and main UI).
                    val list = runCatching {
                        @Suppress("UNCHECKED_CAST")
                        ams.javaClass.getMethod("getRunningAppProcesses")
                            .invoke(ams) as? List<ActivityManager.RunningAppProcessInfo>
                    }.getOrNull().orEmpty()
                    for (info in list) {
                        val pName = info.processName ?: continue
                        if (pName == FeatureRegistry.PKG_VIVO_GAMECUBE ||
                            pName == "${FeatureRegistry.PKG_VIVO_GAMECUBE}:assistantui"
                        ) {
                            if (info.pid > 0 && info.pid != Process.myPid()) {
                                runCatching {
                                    Process.killProcess(info.pid)
                                    module.log(Log.INFO, TAG, "Restarted GameCube UI process $pName (pid=${info.pid}) keeping :daemon alive")
                                }
                            }
                        }
                    }
                    continue
                }

                if (method != null) {
                    runCatching {
                        method.invoke(ams, pkg, USER_ALL)
                        module.log(Log.INFO, TAG, "Force-stopped $pkg (USER_ALL)")
                    }.onFailure {
                        runCatching {
                            method.invoke(ams, pkg, 0)
                            module.log(Log.INFO, TAG, "Force-stopped $pkg (user 0 fallback)")
                        }.onFailure { err ->
                            module.log(Log.ERROR, TAG, "Failed to force-stop $pkg", err)
                        }
                    }
                }

                // Fallback for persistent / protected Vivo processes (e.g. com.vivo.daemonService, com.vivo.smartshot)
                // that survive forceStopPackage(): kill any still-running PIDs belonging to this package directly.
                val remainingPids = findRunningProcessPids(ams, pkg)
                for (pid in remainingPids) {
                    if (pid > 0 && pid != Process.myPid()) {
                        runCatching {
                            Process.killProcess(pid)
                            module.log(Log.INFO, TAG, "Killed persistent/remaining process for $pkg (pid=$pid)")
                        }
                    }
                }
            }
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun findRunningProcessPids(ams: Any, pkg: String): List<Int> = runCatching {
        val list = ams.javaClass.getMethod("getRunningAppProcesses").invoke(ams) as? List<ActivityManager.RunningAppProcessInfo>
        list.orEmpty()
            .filter { info ->
                info.processName == pkg ||
                    info.processName.startsWith("$pkg:") ||
                    info.pkgList?.contains(pkg) == true
            }
            .map { it.pid }
            .distinct()
    }.getOrDefault(emptyList())

    companion object {
        private const val TAG = "OriginHooks/ForceStop"
        private const val USER_ALL = -1
        private const val SYSTEMUI_RESTART_COOLDOWN_MS = 12_000L

        private val ALLOWED_PACKAGES: Set<String> = setOf(
            FeatureRegistry.PKG_VIVO_SMARTSHOT,
            FeatureRegistry.PKG_BBK_UPDATER,
            FeatureRegistry.PKG_VIVO_DAEMON,
            FeatureRegistry.PKG_SYSTEMUI,
            FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN,
            FeatureRegistry.PKG_VIVO_GAMECUBE,
            FeatureRegistry.PKG_VIVO_FINGERPRINTUI,
            FeatureRegistry.PKG_BBK_LAUNCHER,
            FeatureRegistry.PKG_AOSP_LAUNCHER,
            FeatureRegistry.PKG_VIVO_UPSLIDE,
            FeatureRegistry.PKG_VIVO_RECENTS,
            FeatureRegistry.PKG_SETTINGS,
            FeatureRegistry.PKG_VIVO_SPS,
            FeatureRegistry.PKG_VIVO_MUSIC_WIDGET,
            FeatureRegistry.PKG_VIVO_AOD,
            FeatureRegistry.PKG_VIVO_NIGHTPEARL,
            FeatureRegistry.PKG_PACKAGE_INSTALLER,
            FeatureRegistry.PKG_VIVO_MOODCUBE,
            FeatureRegistry.PKG_GOOGLE_APP,
        )
    }
}
