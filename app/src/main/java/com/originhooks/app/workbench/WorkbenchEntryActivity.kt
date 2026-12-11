package com.originhooks.app.workbench

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.xposed.workbench.WorkbenchDesktopEntry

/**
 * Fallback transparent Activity for the pinned Atom Workbench desktop shortcut.
 * When LauncherEntryHook is active, tapping the shortcut intercepts execStartActivity directly
 * before this Activity ever launches. If invoked directly, it broadcasts ENTER_WORKBENCH and
 * finishes immediately without surfacing OriginHooks' main task.
 */
class WorkbenchEntryActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        }
        runCatching {
            sendBroadcast(
                Intent(WorkbenchDesktopEntry.ACTION_ENTER_WORKBENCH)
                    .setPackage(FeatureRegistry.PKG_SYSTEMUI),
            )
        }
        finishAndRemoveTask()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }
}
