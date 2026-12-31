package com.originhooks.app

import android.app.Application
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.originhooks.app.data.BackupRestoreManager
import com.originhooks.app.data.RootShellHelper
import com.originhooks.app.data.UpdateChecker
import com.originhooks.app.diagnostics.DiagnosticsEngine
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import org.lsposed.hiddenapibypass.HiddenApiBypass
import java.util.concurrent.CopyOnWriteArrayList

class OriginHooksApplication : Application() {

    fun interface ServiceStateListener {
        fun onServiceChanged(service: XposedService?)
    }

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                HiddenApiBypass.addHiddenApiExemptions("")
            } catch (_: Throwable) {
                // Best-effort hidden API exemption for app-process diagnostics.
            }
        }
        RootShellHelper.init()
        Thread({
            try {
                UpdateChecker.cleanupStaleCachedApks(applicationContext)
                DiagnosticsEngine.cleanupStaleCachedReports(applicationContext)
            } catch (_: Throwable) {
                // Best-effort startup cache cleanup.
            }
        }, "oh-cache-cleanup").apply {
            isDaemon = true
            start()
        }
        XposedServiceHelper.registerListener(object : XposedServiceHelper.OnServiceListener {
            override fun onServiceBind(service: XposedService) {
                currentService = service
                BackupRestoreManager.syncLocalMirrorToRemoteIfNeeded(applicationContext, service)
                notifyListeners(service)
            }

            override fun onServiceDied(service: XposedService) {
                if (currentService === service) {
                    currentService = null
                    notifyListeners(null)
                }
            }
        })
    }

    companion object {
        private val mainHandler = Handler(Looper.getMainLooper())
        private val listeners = CopyOnWriteArrayList<ServiceStateListener>()

        @Volatile
        var currentService: XposedService? = null
            private set

        fun addListener(listener: ServiceStateListener) {
            listeners.addIfAbsent(listener)
            listener.onServiceChanged(currentService)
        }

        fun removeListener(listener: ServiceStateListener) {
            listeners.remove(listener)
        }

        private fun notifyListeners(service: XposedService?) {
            mainHandler.post {
                for (l in listeners) {
                    l.onServiceChanged(service)
                }
            }
        }
    }
}
