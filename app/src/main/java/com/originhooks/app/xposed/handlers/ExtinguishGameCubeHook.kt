package com.originhooks.app.xposed.handlers

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.util.Log
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.util.Locale

/**
 * Injects a native "Tắt màn / Extinguish" toggle tile directly into GameCube's Game Tools grid
 * (`EdgeFunctionsAdapter`) right alongside ROG Info via [GameCubeSidebarInjector].
 *
 *  - Tap: closes the sidebar naturally (1.3s grace delay) and cuts display power while the game
 *    keeps running at full speed in the foreground.
 *  - Long-press: cycles quick auto-wake timer (Off -> 15m -> 30m -> 60m).
 */
class ExtinguishGameCubeHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_EXTINGUISH_SCREEN_OFF)

    @Volatile private var enabled: Boolean = false
    @Volatile private var showSidebarBtn: Boolean = true
    @Volatile private var quickTimerMin: Int = 0

    private val tileProvider = object : GameCubeSidebarInjector.TileProvider {
        override val id: String = "extinguish_screen_off"

        override fun isVisible(): Boolean = enabled && showSidebarBtn

        override fun bindTile(adapter: Any, itemView: View, bgOn: Drawable?, bgOff: Drawable?) {
            val ctx = itemView.context ?: return
            val allImages = ArrayList<ImageView>(3)
            var labelTv: TextView? = null
            GameCubeSidebarInjector.collectTileViews(itemView, allImages) { tv ->
                if (labelTv == null) labelTv = tv
            }
            var iconView: ImageView? = null
            for (iv in allImages) {
                val simple = iv.javaClass.simpleName
                val resName = runCatching {
                    if (iv.id != View.NO_ID) ctx.resources.getResourceEntryName(iv.id) else ""
                }.getOrDefault("")
                if (resName.contains("red", ignoreCase = true) || resName.contains("dot", ignoreCase = true)) {
                    iv.visibility = View.GONE
                } else if (simple.contains("SwitchImage", ignoreCase = true) || resName.contains("icon", ignoreCase = true)) {
                    iconView = iv
                }
            }
            if (iconView == null) {
                iconView = allImages.firstOrNull { it.visibility == View.VISIBLE } ?: allImages.firstOrNull()
            }

            val onClick = View.OnClickListener {
                triggerExtinguishFromGameCube(ctx)
            }
            val onLongClick = View.OnLongClickListener {
                quickTimerMin = when (quickTimerMin) {
                    0 -> 15
                    15 -> 30
                    30 -> 60
                    else -> 0
                }
                Toast.makeText(ctx, localizedTimerToast(quickTimerMin), Toast.LENGTH_SHORT).show()
                GameCubeSidebarInjector.notifyAllAdapters()
                true
            }

            iconView?.apply {
                visibility = View.VISIBLE
                alpha = 1.0f
                foreground = null
                if (bgOff != null) {
                    background = bgOff.constantState?.newDrawable(ctx.resources)?.mutate() ?: bgOff
                }
                setImageDrawable(ExtinguishTileIconDrawable(Color.WHITE, quickTimerMin > 0))
                setOnClickListener(onClick)
                setOnLongClickListener(onLongClick)
            }

            labelTv?.apply {
                val baseLabel = localizedTileLabel()
                text = if (quickTimerMin > 0) "$baseLabel\n(${quickTimerMin}m)" else baseLabel
                visibility = View.VISIBLE
                setOnClickListener(onClick)
                setOnLongClickListener(onLongClick)
            }
        }

        override fun clearTile(itemView: View) {
            GameCubeSidebarInjector.clearDefaultTileListeners(itemView)
        }
    }

    fun install(cl: ClassLoader) {
        reloadConfig()
        GameCubeSidebarInjector.register(module, cl, tileProvider)
        module.log(Log.INFO, TAG, "Registered Extinguish tile in GameCube sidebar (enabled=$enabled show=$showSidebarBtn)")
    }

    fun cleanupForHotReload() {
        GameCubeSidebarInjector.unregister(tileProvider.id)
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key != null &&
            key != enabledKey &&
            key != HookPreferences.KEY_EXTINGUISH_GAMECUBE_BTN &&
            key != HookPreferences.KEY_EXTINGUISH_TIMER_MIN
        ) {
            return
        }
        reloadConfig()
        GameCubeSidebarInjector.notifyAllAdapters()
    }

    private fun reloadConfig() {
        val prefs = runCatching { prefsProvider() }.getOrNull() ?: return
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        showSidebarBtn = runCatching {
            prefs.getBoolean(HookPreferences.KEY_EXTINGUISH_GAMECUBE_BTN, true)
        }.getOrDefault(true)
        quickTimerMin = runCatching {
            prefs.getInt(HookPreferences.KEY_EXTINGUISH_TIMER_MIN, 0)
        }.getOrDefault(0).coerceIn(0, 240)
    }

    private fun triggerExtinguishFromGameCube(ctx: Context) {
        Toast.makeText(ctx, localizedTriggerToast(), Toast.LENGTH_SHORT).show()
        runCatching {
            val intent = Intent(ExtinguishSystemHook.ACTION_CONTROL).apply {
                putExtra(ExtinguishSystemHook.EXTRA_CMD, "off")
                putExtra(ExtinguishSystemHook.EXTRA_DELAY_MS, 1300L)
                if (quickTimerMin > 0) {
                    putExtra(ExtinguishSystemHook.EXTRA_TIMER_MIN, quickTimerMin)
                }
            }
            ctx.sendBroadcast(intent)
        }
    }

    private fun localizedTileLabel(): String = when (Locale.getDefault().language.lowercase(Locale.ROOT)) {
        "vi" -> "Tắt màn"
        "zh" -> "息屏挂机"
        "ru" -> "Гашение"
        "ja" -> "画面オフ"
        "ko" -> "화면 끄기"
        else -> "Screen Off"
    }

    private fun localizedTriggerToast(): String = when (Locale.getDefault().language.lowercase(Locale.ROOT)) {
        "vi" -> "Tắt màn sau 1s • Bấm Nguồn/Âm lượng để mở lại"
        "zh" -> "1秒后息屏挂机 • 按电源/音量键恢复"
        "ru" -> "Выключение экрана через 1с • Питание/Громкость — возврат"
        else -> "Screen off in 1s • Press Power/Volume to wake"
    }

    private fun localizedTimerToast(min: Int): String {
        val lang = Locale.getDefault().language.lowercase(Locale.ROOT)
        return if (min == 0) {
            when (lang) {
                "vi" -> "Hẹn giờ tự bật: Tắt"
                "zh" -> "定时亮屏：关闭"
                else -> "Auto-wake timer: Off"
            }
        } else {
            when (lang) {
                "vi" -> "Hẹn giờ tự bật: ${min} phút"
                "zh" -> "定时亮屏：${min} 分钟"
                else -> "Auto-wake timer: ${min}m"
            }
        }
    }

    private class ExtinguishTileIconDrawable(
        private val strokeColor: Int,
        private val hasTimer: Boolean,
    ) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = strokeColor
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = 0xFF38BDF8.toInt()
        }
        private val arc = RectF()

        override fun draw(canvas: Canvas) {
            val b = bounds
            val w = b.width().toFloat()
            val h = b.height().toFloat()
            if (w <= 0f || h <= 0f) return
            val cx = b.exactCenterX()
            val cy = b.exactCenterY()
            val s = minOf(w, h)
            paint.strokeWidth = s * 0.085f

            val r = s * 0.25f
            arc.set(cx - r, cy - r, cx + r, cy + r)
            canvas.drawArc(arc, -52f, 284f, false, paint)
            canvas.drawLine(cx, cy - r * 1.18f, cx, cy - r * 0.12f, paint)
            if (hasTimer) {
                canvas.drawCircle(cx + r * 0.95f, cy - r * 0.85f, s * 0.065f, dotPaint)
            }
        }

        override fun setAlpha(alpha: Int) {
            paint.alpha = alpha
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            paint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    companion object {
        private const val TAG = "OriginHooks/ExtinguishGC"
    }
}
