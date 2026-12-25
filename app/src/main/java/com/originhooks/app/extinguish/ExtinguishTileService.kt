package com.originhooks.app.extinguish

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.R
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.xposed.handlers.ExtinguishSystemHook
import java.util.Locale

/**
 * Quick Settings Tile that triggers OriginHooks Extinguish (true screen-off background run)
 * via system_server without needing Shizuku or Accessibility.
 */
class ExtinguishTileService : TileService() {

    private val handler = Handler(Looper.getMainLooper())

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.let { tile ->
            tile.icon = Icon.createWithResource(this, R.drawable.ic_qs_extinguish)
            val enabled = HookPreferences.isFeatureEnabled(
                this,
                OriginHooksApplication.currentService,
                FeatureRegistry.FEATURE_EXTINGUISH_SCREEN_OFF,
            )
            tile.state = if (enabled) Tile.STATE_INACTIVE else Tile.STATE_UNAVAILABLE
            tile.updateTile()
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        super.onClick()
        val service = OriginHooksApplication.currentService
        val enabled = HookPreferences.isFeatureEnabled(
            this,
            service,
            FeatureRegistry.FEATURE_EXTINGUISH_SCREEN_OFF,
        )
        if (!enabled) {
            val msg = when (Locale.getDefault().language.lowercase(Locale.ROOT)) {
                "vi" -> "Hãy bật 'Tắt màn chạy ngầm (Extinguish)' trong OriginHooks trước"
                "zh" -> "请先在 OriginHooks 中开启「息屏挂机」"
                else -> "Enable 'Extinguish (Screen-Off Run)' in OriginHooks first"
            }
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            return
        }

        // Collapse shade smoothly using a short broadcast/dialog or delay before turning off panel
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            @Suppress("DEPRECATION")
            runCatching { sendBroadcast(Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS)) }
        }
        // Trigger both RemotePreferences (guaranteed cross-process) and direct broadcast
        HookPreferences.requestExtinguishAction(this, service, "toggle", delayMs = 750L)
        handler.postDelayed({
            runCatching {
                sendBroadcast(
                    Intent(ExtinguishSystemHook.ACTION_CONTROL).apply {
                        putExtra(ExtinguishSystemHook.EXTRA_CMD, "toggle")
                        putExtra(ExtinguishSystemHook.EXTRA_DELAY_MS, 250L)
                    },
                )
            }
        }, 120L)
    }
}
