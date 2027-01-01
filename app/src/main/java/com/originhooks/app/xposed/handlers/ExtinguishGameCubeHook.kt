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
 * Injects a native "Tắt màn / Extinguish" tile directly into GameCube's Game Tools grid
 * (`EdgeFunctionsAdapter`) right alongside ROG Info via [GameCubeSidebarInjector].
 *
 * Tapping the tile opens an in-panel GameCube customization page (via [GameCubePanelHost])
 * matching stock GameCube tools:
 *  - Prominent "Turn Screen Off Now" CTA button
 *  - Screen-off mode selector (Display Power Off vs OLED Brightness -1)
 *  - Auto-wake timer selector (Off / 15m / 30m / 60m / 2h)
 *  - Touch lock, Wake with Volume keys, and Floating Pill toggles synced live to
 *    `system_server` (`ExtinguishSystemHook`) and `com.android.systemui` (`ExtinguishUiHook`).
 */
class ExtinguishGameCubeHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_EXTINGUISH_SCREEN_OFF)

    @Volatile private var appContext: Context? = null
    @Volatile private var enabled: Boolean = false
    @Volatile private var showSidebarBtn: Boolean = true
    @Volatile private var mode: String = HookPreferences.EXTINGUISH_MODE_POWER_OFF
    @Volatile private var quickTimerMin: Int = 0
    @Volatile private var wakeVolume: Boolean = true
    @Volatile private var touchLock: Boolean = true
    @Volatile private var floatingBtn: Boolean = false
    @Volatile private var localOverridesLoaded: Boolean = false

    private val tileProvider = object : GameCubeSidebarInjector.TileProvider {
        override val id: String = "extinguish_screen_off"

        override fun isVisible(): Boolean = enabled && showSidebarBtn

        override fun bindTile(adapter: Any, itemView: View, bgOn: Drawable?, bgOff: Drawable?) {
            val ctx = itemView.context ?: return
            appContext = ctx.applicationContext
            restoreLocalOverridesIfNeeded(ctx.applicationContext)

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
                openExtinguishPanel(itemView)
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
                setOnLongClickListener(null)
                isLongClickable = false
            }

            labelTv?.apply {
                val baseLabel = localizedTileLabel()
                text = if (quickTimerMin > 0) "$baseLabel\n(${formatTimerShort(quickTimerMin)})" else baseLabel
                setTextColor(0xCCFFFFFF.toInt())
                visibility = View.VISIBLE
                setOnClickListener(onClick)
                setOnLongClickListener(null)
                isLongClickable = false
            }
        }

        override fun clearTile(itemView: View) {
            GameCubeSidebarInjector.clearDefaultTileListeners(itemView)
        }

        override fun customizeTitle(ctx: Context): String = localizedTileLabel()

        override fun createCustomizeIcon(ctx: Context): Drawable =
            ExtinguishTileIconDrawable(Color.WHITE, false)
    }

    fun install(cl: ClassLoader) {
        reloadConfig()
        GameCubeSidebarInjector.register(module, cl, tileProvider)
        module.log(Log.INFO, TAG, "Registered Extinguish tile in GameCube sidebar (enabled=$enabled show=$showSidebarBtn)")
    }

    fun cleanupForHotReload() {
        localOverridesLoaded = false
        GameCubeSidebarInjector.unregister(tileProvider.id)
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key != null &&
            key != enabledKey &&
            key != HookPreferences.KEY_EXTINGUISH_GAMECUBE_BTN &&
            key != HookPreferences.KEY_EXTINGUISH_MODE &&
            key != HookPreferences.KEY_EXTINGUISH_TIMER_MIN &&
            key != HookPreferences.KEY_EXTINGUISH_WAKE_VOLUME &&
            key != HookPreferences.KEY_EXTINGUISH_TOUCH_LOCK &&
            key != HookPreferences.KEY_EXTINGUISH_FLOATING_BTN
        ) {
            return
        }
        if (key != null) {
            clearLocalOverride(key)
        }
        reloadConfig()
        appContext?.let { applyLocalOverrides(it) }
        if (key == HookPreferences.KEY_EXTINGUISH_GAMECUBE_BTN && showSidebarBtn) {
            GameCubeSidebarInjector.unhideInCustomize(tileProvider.id)
        }
        GameCubeSidebarInjector.notifyAllAdapters()
    }

    private fun reloadConfig() {
        val prefs = runCatching { prefsProvider() }.getOrNull() ?: return
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        showSidebarBtn = runCatching {
            prefs.getBoolean(HookPreferences.KEY_EXTINGUISH_GAMECUBE_BTN, true)
        }.getOrDefault(true)
        mode = runCatching {
            prefs.getString(HookPreferences.KEY_EXTINGUISH_MODE, HookPreferences.EXTINGUISH_MODE_POWER_OFF)
        }.getOrNull().takeIf {
            it == HookPreferences.EXTINGUISH_MODE_POWER_OFF ||
                it == HookPreferences.EXTINGUISH_MODE_BRIGHTNESS_NEG1
        } ?: HookPreferences.EXTINGUISH_MODE_POWER_OFF
        quickTimerMin = runCatching {
            prefs.getInt(HookPreferences.KEY_EXTINGUISH_TIMER_MIN, 0)
        }.getOrDefault(0).coerceIn(0, 240)
        wakeVolume = runCatching {
            prefs.getBoolean(HookPreferences.KEY_EXTINGUISH_WAKE_VOLUME, true)
        }.getOrDefault(true)
        touchLock = runCatching {
            prefs.getBoolean(HookPreferences.KEY_EXTINGUISH_TOUCH_LOCK, true)
        }.getOrDefault(true)
        floatingBtn = runCatching {
            prefs.getBoolean(HookPreferences.KEY_EXTINGUISH_FLOATING_BTN, false)
        }.getOrDefault(false)
    }

    private fun restoreLocalOverridesIfNeeded(ctx: Context) {
        if (localOverridesLoaded) return
        synchronized(this) {
            if (localOverridesLoaded) return
            applyLocalOverrides(ctx)
            localOverridesLoaded = true
        }
    }

    private fun applyLocalOverrides(ctx: Context) {
        val sp = runCatching {
            ctx.getSharedPreferences(LOCAL_PREFS, Context.MODE_PRIVATE)
        }.getOrNull() ?: return
        if (sp.contains(ovKey(HookPreferences.KEY_EXTINGUISH_MODE))) {
            val saved = sp.getString(ovKey(HookPreferences.KEY_EXTINGUISH_MODE), null)
            if (saved == HookPreferences.EXTINGUISH_MODE_POWER_OFF ||
                saved == HookPreferences.EXTINGUISH_MODE_BRIGHTNESS_NEG1
            ) {
                mode = saved
            }
        }
        if (sp.contains(ovKey(HookPreferences.KEY_EXTINGUISH_TIMER_MIN))) {
            quickTimerMin = sp.getInt(ovKey(HookPreferences.KEY_EXTINGUISH_TIMER_MIN), quickTimerMin).coerceIn(0, 240)
        }
        if (sp.contains(ovKey(HookPreferences.KEY_EXTINGUISH_WAKE_VOLUME))) {
            wakeVolume = sp.getBoolean(ovKey(HookPreferences.KEY_EXTINGUISH_WAKE_VOLUME), wakeVolume)
        }
        if (sp.contains(ovKey(HookPreferences.KEY_EXTINGUISH_TOUCH_LOCK))) {
            touchLock = sp.getBoolean(ovKey(HookPreferences.KEY_EXTINGUISH_TOUCH_LOCK), touchLock)
        }
        if (sp.contains(ovKey(HookPreferences.KEY_EXTINGUISH_FLOATING_BTN))) {
            floatingBtn = sp.getBoolean(ovKey(HookPreferences.KEY_EXTINGUISH_FLOATING_BTN), floatingBtn)
        }
    }

    private fun persistStringOverride(key: String, value: String) {
        val ctx = appContext ?: return
        runCatching {
            ctx.getSharedPreferences(LOCAL_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(ovKey(key), value)
                .apply()
        }
    }

    private fun persistIntOverride(key: String, value: Int) {
        val ctx = appContext ?: return
        runCatching {
            ctx.getSharedPreferences(LOCAL_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putInt(ovKey(key), value)
                .apply()
        }
    }

    private fun persistBoolOverride(key: String, value: Boolean) {
        val ctx = appContext ?: return
        runCatching {
            ctx.getSharedPreferences(LOCAL_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(ovKey(key), value)
                .apply()
        }
    }

    private fun clearLocalOverride(key: String) {
        val ctx = appContext ?: return
        runCatching {
            ctx.getSharedPreferences(LOCAL_PREFS, Context.MODE_PRIVATE)
                .edit()
                .remove(ovKey(key))
                .apply()
        }
    }

    private fun ovKey(key: String): String = "ov_$key"

    private fun openExtinguishPanel(anchorView: View) {
        val opened = GameCubePanelHost.openSubPanel(
            panelId = tileProvider.id,
            anchorView = anchorView,
            title = localizedTileLabel(),
        ) { panelCtx, dismiss ->
            buildExtinguishPanel(panelCtx, dismiss)
        }
        if (!opened) {
            triggerExtinguishFromGameCube(anchorView.context)
        }
    }

    private fun buildExtinguishPanel(ctx: Context, dismiss: () -> Unit): View {
        val (scroll, content) = GameCubePanelHost.createScrollBody(ctx)

        // Prominent top CTA to cut screen power immediately
        content.addView(
            GameCubePanelHost.createPrimaryActionButton(ctx, tr("Tắt màn ngay", "Turn Screen Off Now", "立即息屏挂机", "Выключить экран")) {
                dismiss()
                triggerExtinguishFromGameCube(ctx)
            },
        )

        content.addView(GameCubePanelHost.createDivider(ctx))
        content.addView(
            GameCubePanelHost.createSectionLabel(
                ctx,
                tr("Chế độ & Hẹn giờ", "Mode & Auto-Wake Timer", "模式与定时亮屏", "Режим и таймер"),
            ),
        )

        content.addView(
            GameCubePanelHost.createSegmentedRow(
                ctx = ctx,
                title = tr("Chế độ tắt màn", "Screen-off mode", "息屏方式", "Режим выключения"),
                options = listOf(
                    HookPreferences.EXTINGUISH_MODE_POWER_OFF to tr("Cắt nguồn màn", "Power Off", "面板断电", "Питание"),
                    HookPreferences.EXTINGUISH_MODE_BRIGHTNESS_NEG1 to tr("Độ sáng -1", "Brightness -1", "亮度 -1", "Яркость -1"),
                ),
                initial = mode,
                stacked = true,
            ) { selected ->
                mode = selected
                persistStringOverride(HookPreferences.KEY_EXTINGUISH_MODE, selected)
                broadcastConfig(ctx)
            },
        )

        content.addView(
            GameCubePanelHost.createHintText(
                ctx,
                tr(
                    "Cắt nguồn màn tiết kiệm pin nhất; chọn Độ sáng -1 nếu game bị khựng.",
                    "Power Off saves the most battery; use Brightness -1 if a game pauses.",
                    "面板断电最省电；若游戏卡顿可切换亮度 -1。",
                    "Отключение питания экономит максимум заряда; Яркость -1 — запасной вариант.",
                ),
            ),
        )

        content.addView(
            GameCubePanelHost.createSegmentedRow(
                ctx = ctx,
                title = tr("Hẹn giờ tự bật lại", "Auto-wake timer", "定时自动亮屏", "Таймер пробуждения"),
                options = listOf(
                    0 to tr("Tắt", "Off", "关", "Выкл"),
                    15 to "15m",
                    30 to "30m",
                    60 to "60m",
                    120 to "2h",
                ),
                initial = quickTimerMin,
                stacked = true,
            ) { selectedMin ->
                quickTimerMin = selectedMin
                persistIntOverride(HookPreferences.KEY_EXTINGUISH_TIMER_MIN, selectedMin)
                broadcastConfig(ctx)
                GameCubeSidebarInjector.notifyAllAdapters()
            },
        )

        content.addView(GameCubePanelHost.createDivider(ctx))
        content.addView(
            GameCubePanelHost.createSectionLabel(
                ctx,
                tr("Bảo vệ & Đánh thức", "Safety & Controls", "防误触与唤醒", "Защита и пробуждение"),
            ),
        )

        content.addView(
            GameCubePanelHost.createSwitchRow(
                ctx = ctx,
                title = tr("Khóa cảm ứng khi tắt màn", "Lock touch while off", "息屏时锁定触控", "Блокировка касаний"),
                subtitle = tr("Chống chạm nhầm • chạm 5 lần khẩn cấp để mở", "Blocks pocket taps • 5 quick taps wakes", "防误触 • 连续点击5次可紧急唤醒", "Защита от нажатий • 5 касаний разбудят"),
                initialChecked = touchLock,
            ) { checked ->
                touchLock = checked
                persistBoolOverride(HookPreferences.KEY_EXTINGUISH_TOUCH_LOCK, checked)
                broadcastConfig(ctx)
            }.first,
        )

        content.addView(
            GameCubePanelHost.createSwitchRow(
                ctx = ctx,
                title = tr("Phím Âm lượng để mở lại", "Wake with Volume keys", "音量键唤醒屏幕", "Пробуждение кнопкой громкости"),
                subtitle = tr("Phím Nguồn luôn đánh thức ngay lập tức", "Power key always wakes immediately", "电源键始终可立即亮屏", "Кнопка питания всегда включает экран"),
                initialChecked = wakeVolume,
            ) { checked ->
                wakeVolume = checked
                persistBoolOverride(HookPreferences.KEY_EXTINGUISH_WAKE_VOLUME, checked)
                broadcastConfig(ctx)
            }.first,
        )

        content.addView(
            GameCubePanelHost.createSwitchRow(
                ctx = ctx,
                title = tr("Nút nổi ngoài game", "Floating pill button", "悬浮开关按钮", "Плавающая кнопка"),
                subtitle = tr("Hiện nút tắt màn nhanh trên màn hình hệ thống", "Show quick screen-off edge pill", "在屏幕边缘显示快捷息屏浮球", "Быстрая кнопка на краю экрана"),
                initialChecked = floatingBtn,
            ) { checked ->
                floatingBtn = checked
                persistBoolOverride(HookPreferences.KEY_EXTINGUISH_FLOATING_BTN, checked)
                broadcastConfig(ctx)
            }.first,
        )

        return scroll
    }

    private fun broadcastConfig(ctx: Context) {
        runCatching {
            val intent = Intent(ExtinguishSystemHook.ACTION_CONTROL).apply {
                putExtra(ExtinguishSystemHook.EXTRA_CMD, "config")
                putExtra(ExtinguishSystemHook.EXTRA_MODE, mode)
                putExtra(ExtinguishSystemHook.EXTRA_TIMER_MIN, quickTimerMin)
                putExtra(ExtinguishSystemHook.EXTRA_WAKE_VOLUME, wakeVolume)
                putExtra(ExtinguishSystemHook.EXTRA_TOUCH_LOCK, touchLock)
                putExtra(ExtinguishSystemHook.EXTRA_FLOATING_BTN, floatingBtn)
            }
            ctx.sendBroadcast(intent)
        }
    }

    private fun triggerExtinguishFromGameCube(ctx: Context) {
        Toast.makeText(ctx, localizedTriggerToast(), Toast.LENGTH_SHORT).show()
        runCatching {
            val intent = Intent(ExtinguishSystemHook.ACTION_CONTROL).apply {
                putExtra(ExtinguishSystemHook.EXTRA_CMD, "off")
                putExtra(ExtinguishSystemHook.EXTRA_DELAY_MS, 1300L)
                putExtra(ExtinguishSystemHook.EXTRA_MODE, mode)
                putExtra(ExtinguishSystemHook.EXTRA_TIMER_MIN, quickTimerMin)
                putExtra(ExtinguishSystemHook.EXTRA_WAKE_VOLUME, wakeVolume)
                putExtra(ExtinguishSystemHook.EXTRA_TOUCH_LOCK, touchLock)
                putExtra(ExtinguishSystemHook.EXTRA_FLOATING_BTN, floatingBtn)
            }
            ctx.sendBroadcast(intent)
        }
    }

    private fun formatTimerShort(min: Int): String = if (min >= 120 && min % 60 == 0) "${min / 60}h" else "${min}m"

    private fun tr(vi: String, en: String, zh: String, ru: String): String =
        when (Locale.getDefault().language.lowercase(Locale.ROOT)) {
            "vi" -> vi
            "zh" -> zh
            "ru" -> ru
            else -> en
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
        private const val LOCAL_PREFS = "originhooks_extinguish_local"
    }
}
