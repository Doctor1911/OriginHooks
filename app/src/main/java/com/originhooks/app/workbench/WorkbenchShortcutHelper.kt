package com.originhooks.app.workbench

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import com.originhooks.app.R
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.xposed.workbench.WorkbenchDesktopEntry

object WorkbenchShortcutHelper {
    const val SHORTCUT_ID = "originhooks_atom_workbench"

    fun launchWorkbenchNow(context: Context): Boolean = runCatching {
        context.sendBroadcast(
            Intent(WorkbenchDesktopEntry.ACTION_ENTER_WORKBENCH)
                .setPackage(FeatureRegistry.PKG_SYSTEMUI),
        )
        true
    }.getOrDefault(false)

    fun isPinned(context: Context): Boolean = runCatching {
        val sm = context.getSystemService(ShortcutManager::class.java) ?: return@runCatching false
        sm.pinnedShortcuts.any { it.id == SHORTCUT_ID && it.isEnabled }
    }.getOrDefault(false)

    enum class PinResult {
        REQUESTED,
        ALREADY_PINNED,
        UNSUPPORTED,
        FAILED,
    }

    fun requestPinShortcut(
        context: Context,
        shortLabel: String,
        longLabel: String,
    ): PinResult {
        if (isPinned(context)) return PinResult.ALREADY_PINNED
        return runCatching {
            val sm = context.getSystemService(ShortcutManager::class.java)
                ?: return PinResult.UNSUPPORTED
            if (!sm.isRequestPinShortcutSupported) return PinResult.UNSUPPORTED
            val launchIntent = Intent(context, WorkbenchEntryActivity::class.java)
                .setAction(Intent.ACTION_MAIN)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            val info = ShortcutInfo.Builder(context, SHORTCUT_ID)
                .setShortLabel(shortLabel)
                .setLongLabel(longLabel)
                .setIcon(Icon.createWithResource(context, R.drawable.ic_workbench_shortcut))
                .setIntent(launchIntent)
                .setLongLived(true)
                .build()
            if (sm.requestPinShortcut(info, null)) PinResult.REQUESTED else PinResult.FAILED
        }.getOrDefault(PinResult.FAILED)
    }
}
