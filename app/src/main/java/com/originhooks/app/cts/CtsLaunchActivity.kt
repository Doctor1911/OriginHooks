package com.originhooks.app.cts

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.data.HookPreferences

/**
 * Transparent helper activity launched from CtsTileService in its own isolated task
 * (taskAffinity="" + singleInstance) so the Quick Settings panel collapses cleanly
 * without ever pulling OriginHooks' MainActivity task to the foreground.
 */
class CtsLaunchActivity : Activity() {

    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        }
        mainHandler.postDelayed(
            {
                val ok = HookPreferences.requestTriggerCts(OriginHooksApplication.currentService)
                if (!ok) {
                    Toast.makeText(
                        applicationContext,
                        "Enable OriginHooks + system scope in LSPosed first",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
                finishAndRemoveTask()
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    @Suppress("DEPRECATION")
                    overridePendingTransition(0, 0)
                }
            },
            180L,
        )
    }
}
