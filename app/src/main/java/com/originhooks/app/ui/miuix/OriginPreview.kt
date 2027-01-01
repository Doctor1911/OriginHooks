@file:OptIn(ExperimentalTextApi::class)

package com.originhooks.app.ui.miuix

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import android.graphics.Rect as AndroidRect
import android.graphics.RectF as AndroidRectF
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * OriginOS 5-style preview scenes.
 *
 * The previews are rendered in a virtual 1260px-wide phone coordinate space (the same
 * logical width as the real device) and scaled into the canvas. Real system pieces are
 * used wherever possible: the stock wallpaper is bundled from this device and launcher
 * icons / localized app names are resolved from PackageManager at runtime, so the
 * illustrations match what OriginOS actually shows on the phone.
 */

internal enum class OriginScene {
    TouchDot, ScreenshotTouches, FlagSecure, BgNetRestrict, UnlockGms, OtaBlock, AiHistory, WifiFlow,
    DevNotif, CircleSearch, FcmFix, Clipboard, LauncherUnlock, DomesticPrompts, CallBanner, Workbench,
    PowerMenu, Freeform, Privacy, PerAppHeadsup, StrongAuth, Recents, Island, Badge,
    AudioFocus, LockNotif, StatusBar, FlashNotif, Installer, ChargeBypass, Accessibility, HdrBoost,
    PinPad, SafeVolume, WindowEffects, SettingsCask, HomeCylinder, Graviboard, StatusBarDoubleTap, PlayerLyrics,
    YandexMapsIsland, GoogleFeed, SoftRebootSlide, AospVolumePanel, IslandBluetooth, IslandFlashlight,
    IslandLock, SystemFont, PowerMenuPlus, IslandLsposedNotif, NotifGapFix, SettingsHomeEntry, DualSimSignalStack,
    ExtinguishScreenOff, HideDeviceAdmins, HideRotationSuggestion, IslandAodMusic, IslandGlow, IslandLyricStrip,
    IslandSystemEvents, GenieAnim, CorePatch, InstallerLocker, VolteVowifi,
    MusicCoverFlip, CustomFingerprint, ElasticBouncer, LauncherIconSize, HideHomePill, PixelHome,
    CenteredNotifClock, MaterialNotifications, PopOutButtons, ControlCenter, Ios26ControlCenter, LockscreenLiquid,
    LowBatteryUnlock, VideoDisplayEnhance, ControlCenterMediaArtFill, NoStorageRestrict, RefreshRateLock,
    LockscreenClockTemplates, PerfBenchmark, UpslideEarlyBack, RecentsRamInfo,
    Generic,
}

internal fun originSceneFor(featureId: String): OriginScene? = when (featureId) {
    "crt_screen_off", "gamecube_unlock", "gamecube_panel_temps", "gamecube_perf_stats", "rog_realtime_hud", "ultra_game_mode_plus" -> null
    "status_bar_double_tap" -> OriginScene.StatusBarDoubleTap
    "window_style_effects" -> OriginScene.WindowEffects
    "settings_cask_scroll" -> OriginScene.SettingsCask
    "launcher_cylinder_fx" -> OriginScene.HomeCylinder
    "launcher_graviboard" -> OriginScene.Graviboard
    "touchdot_custom_pointer" -> OriginScene.TouchDot
    "smartshot_keep_show_touches" -> OriginScene.ScreenshotTouches
    "disable_flag_secure" -> OriginScene.FlagSecure
    "disable_bg_net_restrict" -> OriginScene.BgNetRestrict
    "unlock_cn_gms" -> OriginScene.UnlockGms
    "block_vivo_ota" -> OriginScene.OtaBlock
    "systemui_ai_to_history" -> OriginScene.AiHistory
    "systemui_wifi_flow" -> OriginScene.WifiFlow
    "hide_dev_mode_notif" -> OriginScene.DevNotif
    "circle_to_search" -> OriginScene.CircleSearch
    "fcm_fix" -> OriginScene.FcmFix
    "clipboard_overlay" -> OriginScene.Clipboard
    "unlock_third_party_launcher" -> OriginScene.LauncherUnlock
    "block_domestic_prompts" -> OriginScene.DomesticPrompts
    "compact_call_banner" -> OriginScene.CallBanner
    "atom_workbench" -> OriginScene.Workbench
    "block_silent_reboot" -> OriginScene.PowerMenu
    "multi_freeform", "force_freeform_all" -> OriginScene.Freeform
    "vivo_privacy_control" -> OriginScene.Privacy
    "per_app_headsup_block" -> OriginScene.PerAppHeadsup
    "strongauth_timeout" -> OriginScene.StrongAuth
    "recents_stealth" -> OriginScene.Recents
    "island_all_apps" -> OriginScene.Island
    "universal_badge" -> OriginScene.Badge
    "multi_audio_focus" -> OriginScene.AudioFocus
    "keep_lockscreen_notif" -> OriginScene.LockNotif
    "custom_status_bar" -> OriginScene.StatusBar
    "flash_notification" -> OriginScene.FlashNotif
    "clean_package_installer" -> OriginScene.Installer
    "auto_bypass_charge" -> OriginScene.ChargeBypass
    "keep_accessibility" -> OriginScene.Accessibility
    "disable_hdr_boost" -> OriginScene.HdrBoost
    "random_pin_pad" -> OriginScene.PinPad
    "safe_media_volume_unlock" -> OriginScene.SafeVolume
    "player_lyrics" -> OriginScene.PlayerLyrics
    "yandex_maps_island" -> OriginScene.YandexMapsIsland
    "google_feed" -> OriginScene.GoogleFeed
    "aosp_volume_panel" -> OriginScene.AospVolumePanel
    "aosp_power_menu" -> OriginScene.PowerMenuPlus
    "island_lock" -> OriginScene.IslandLock
    "system_font" -> OriginScene.SystemFont
    "power_menu_plus" -> OriginScene.PowerMenuPlus
    "island_lsposed_notif" -> OriginScene.IslandLsposedNotif
    "notif_gap_fix" -> OriginScene.NotifGapFix
    "settings_home_entry" -> OriginScene.SettingsHomeEntry
    "dual_sim_signal_stack" -> OriginScene.DualSimSignalStack
    "extinguish_screen_off" -> OriginScene.ExtinguishScreenOff
    "hide_device_admins" -> OriginScene.HideDeviceAdmins
    "hide_rotation_suggestion" -> OriginScene.HideRotationSuggestion
    "island_aod_music" -> OriginScene.IslandAodMusic
    "island_glow" -> OriginScene.IslandGlow
    "island_lyric_strip" -> OriginScene.IslandLyricStrip
    "island_system_events" -> OriginScene.IslandSystemEvents
    "launcher_genie_anim" -> OriginScene.GenieAnim
    "core_patch" -> OriginScene.CorePatch
    "installer_locker" -> OriginScene.InstallerLocker
    "volte_vowifi" -> OriginScene.VolteVowifi
    "music_island_visualizer" -> OriginScene.Island
    "island_music_cover_flip" -> OriginScene.PlayerLyrics
    "island_music_play_panel" -> OriginScene.PlayerLyrics
    "music_cover_flip" -> OriginScene.MusicCoverFlip
    "custom_fingerprint_icon" -> OriginScene.CustomFingerprint
    "keyguard_elastic_bouncer" -> OriginScene.ElasticBouncer
    "launcher_icon_size" -> OriginScene.LauncherIconSize
    "launcher_hide_home_pill" -> OriginScene.HideHomePill
    "launcher_shake_physics" -> OriginScene.Graviboard
    "launcher_pixel_home" -> OriginScene.PixelHome
    "centered_notif_clock" -> OriginScene.CenteredNotifClock
    "material_notifications" -> OriginScene.MaterialNotifications
    "aosp_volume_bar" -> OriginScene.AospVolumePanel
    "pop_out_buttons" -> OriginScene.PopOutButtons
    "freestyle_control_center" -> OriginScene.ControlCenter
    "ios26_control_center" -> OriginScene.Ios26ControlCenter
    "lockscreen_liquid_theme" -> OriginScene.LockscreenLiquid
    "low_battery_unlock" -> OriginScene.LowBatteryUnlock
    "video_display_enhance" -> OriginScene.VideoDisplayEnhance
    "cc_media_art_fill" -> OriginScene.ControlCenterMediaArtFill
    "no_storage_restrict" -> OriginScene.NoStorageRestrict
    "refresh_rate_lock" -> OriginScene.RefreshRateLock
    "lockscreen_clock_templates" -> OriginScene.LockscreenClockTemplates
    "perf_benchmark" -> OriginScene.PerfBenchmark
    "upslide_early_back_fix" -> OriginScene.UpslideEarlyBack
    "recents_ram_info" -> OriginScene.RecentsRamInfo
    else -> OriginScene.Generic
}

/* ------------------------------------------------------------------------- */
/* Real assets: wallpaper + launcher icons                                   */
/* ------------------------------------------------------------------------- */

internal enum class AppSlot(val pkgs: List<String>, val color: Long, val glyph: String) {
    Messages(listOf("com.android.mms"), 0xFF34C759, "M"),
    Phone(listOf("com.android.contacts", "com.android.phone"), 0xFF34C759, "P"),
    Settings(listOf("com.android.settings"), 0xFF8E8E93, "S"),
    Camera(listOf("com.android.camera"), 0xFF636366, "C"),
    Gallery(listOf("com.vivo.gallery", "com.vivo.base.gallery"), 0xFFFF9F0A, "G"),
    Music(listOf("com.android.bbkmusic"), 0xFFFF375F, "♪"),
    Clock(listOf("com.android.BBKClock"), 0xFF1C1C1E, "C"),
    Weather(listOf("com.vivo.weather"), 0xFF3B82F6, "W"),
    Browser(listOf("com.android.browser"), 0xFF3B82F6, "B"),
    Files(listOf("com.android.filemanager"), 0xFFFF9F0A, "F"),
    Notes(listOf("com.android.notes"), 0xFFFFCC00, "N"),
    Store(listOf("com.bbk.appstore"), 0xFF34C759, "S"),
    YouTube(listOf("app.morphe.android.youtube", "com.google.android.youtube"), 0xFFFF0033, "Y"),
    Maps(listOf("com.google.android.apps.maps"), 0xFF34A853, "M"),
    Gmail(listOf("com.google.android.gm"), 0xFFEA4335, "G"),
    Calendar(listOf("com.google.android.calendar"), 0xFF4285F4, "C"),
    Drive(listOf("com.google.android.apps.docs"), 0xFFFBBC04, "D"),
    Gms(listOf("com.google.android.gms"), 0xFF4285F4, "G"),
    Launcher(listOf("com.bbk.launcher2"), 0xFF5E5CE6, "L"),
    Activity(listOf("de.szalkowski.activitylauncher.oss"), 0xFFFF9F0A, "A"),
    Game(listOf("com.vivo.game", "com.vivo.gamecube"), 0xFFFF453A, "G"),
}

internal object OriginPreviewAssets {
    data class AppIcon(val bmp: ImageBitmap, val label: String)

    var version by mutableIntStateOf(0)
        private set

    private var started = false
    private var loaded = false
    private var wallpaper: ImageBitmap? = null
    private var blurryWallpaper: ImageBitmap? = null
    private val icons = mutableMapOf<AppSlot, AppIcon>()

    suspend fun load(context: Context) {
        if (loaded || started) return
        started = true
        val appCtx = context.applicationContext
        val result = withContext(Dispatchers.IO) {
            val wpBmp = runCatching {
                appCtx.assets.open("previews/origin/wallpaper.jpg").use {
                    BitmapFactory.decodeStream(it)
                }
            }.getOrNull()
            val wp = wpBmp?.asImageBitmap()
            val blurry = wpBmp?.let { runCatching { blurWallpaper(it).asImageBitmap() }.getOrNull() }
            val pm = appCtx.packageManager
            val map = HashMap<AppSlot, AppIcon>()
            for (slot in AppSlot.values()) {
                for (pkg in slot.pkgs) {
                    val r = runCatching {
                        val ai = pm.getApplicationInfo(pkg, 0)
                        val d = pm.getApplicationIcon(ai)
                        val bmp = Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888)
                        val c = AndroidCanvas(bmp)
                        d.setBounds(0, 0, 144, 144)
                        d.draw(c)
                        AppIcon(bmp.asImageBitmap(), pm.getApplicationLabel(ai).toString())
                    }
                    if (r.isSuccess) {
                        map[slot] = r.getOrThrow()
                        break
                    }
                }
            }
            wp to (blurry to map)
        }
        wallpaper = result.first
        blurryWallpaper = result.second.first
        icons.clear()
        icons.putAll(result.second.second)
        loaded = true
        version++
    }

    /** Small downscaled + box-blurred copy of the wallpaper for soft backdrops. */
    private fun blurWallpaper(src: Bitmap): Bitmap {
        val w = 56
        val h = (src.height.toFloat() / src.width * w).roundToInt().coerceAtLeast(1)
        val small = Bitmap.createScaledBitmap(src, w, h, true).copy(Bitmap.Config.ARGB_8888, true)
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        val tmp = IntArray(w * h)
        repeat(3) {
            for (y in 0 until h) {
                for (x in 0 until w) {
                    var a = 0; var r = 0; var g = 0; var b = 0; var n = 0
                    for (dy in -2..2) {
                        val yy = (y + dy).coerceIn(0, h - 1)
                        for (dx in -2..2) {
                            val xx = (x + dx).coerceIn(0, w - 1)
                            val c = px[yy * w + xx]
                            a += (c ushr 24) and 0xFF
                            r += (c ushr 16) and 0xFF
                            g += (c ushr 8) and 0xFF
                            b += c and 0xFF
                            n++
                        }
                    }
                    tmp[y * w + x] = ((a / n) shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
                }
            }
            System.arraycopy(tmp, 0, px, 0, px.size)
        }
        small.setPixels(px, 0, w, 0, 0, w, h)
        return small
    }

    fun wall(): ImageBitmap? = wallpaper
    fun blurryWall(): ImageBitmap? = blurryWallpaper
    fun icon(slot: AppSlot): AppIcon? = icons[slot]
    fun label(slot: AppSlot): String = icons[slot]?.label ?: slot.name
}

/* ------------------------------------------------------------------------- */
/* OriginOS 5 palette + virtual phone constants                              */
/* ------------------------------------------------------------------------- */

private val OC_BG = Color(0xFF000000)
private val OC_CARD = Color(0xFF1C1C1E)
private val OC_CARD2 = Color(0xFF2C2C2E)
private val OC_CARD3 = Color(0xFF3A3A3C)
private val OC_LINE = Color(0x1FFFFFFF)
private val OC_TEXT = Color(0xFFF5F5F7)
private val OC_MUTED = Color(0xFF98989F)
private val OC_BLUE = Color(0xFF4D7CFE)
private val OC_GREEN = Color(0xFF34C759)
private val OC_ORANGE = Color(0xFFFF9F0A)
private val OC_RED = Color(0xFFFF453A)
private val OC_YELLOW = Color(0xFFFFD60A)
private val OC_PURPLE = Color(0xFFBF5AF2)
private val OC_TEAL = Color(0xFF64D2FF)

private const val VW = 1260f

internal fun DrawScope.drawOriginPreview(
    scene: OriginScene,
    t: Float,
    w: Float,
    h: Float,
    tm: TextMeasurer,
    lang: String,
    clock: String,
) {
    val k = w / VW
    if (k <= 0f) return
    withTransform({ scale(k, k, pivot = Offset.Zero) }) {
        renderOriginScene(scene, t, VW, h / k, tm, lang, clock)
    }
}

/* ------------------------------------------------------------------------- */
/* Localized sample strings (preview-only)                                   */
/* ------------------------------------------------------------------------- */

private fun pv(lang: String, ru: String, en: String, vi: String, zh: String): String = when (lang) {
    "ru" -> ru
    "vi" -> vi
    "zh" -> zh
    else -> en
}

/* ------------------------------------------------------------------------- */
/* Low level draw helpers (virtual phone coordinates)                        */
/* ------------------------------------------------------------------------- */

private fun DrawScope.rrect(color: Color, x: Float, y: Float, w: Float, h: Float, r: Float = 0f, alpha: Float = 1f) {
    if (w <= 0f || h <= 0f || alpha <= 0.002f) return
    drawRoundRect(
        color = color.copy(alpha = (color.alpha * alpha).coerceIn(0f, 1f)),
        topLeft = Offset(x, y),
        size = Size(w, h),
        cornerRadius = CornerRadius(r.coerceAtLeast(0f), r.coerceAtLeast(0f)),
    )
}

private fun DrawScope.rrect(brush: Brush, x: Float, y: Float, w: Float, h: Float, r: Float = 0f, alpha: Float = 1f) {
    if (w <= 0f || h <= 0f || alpha <= 0.002f) return
    drawRoundRect(
        brush = brush,
        topLeft = Offset(x, y),
        size = Size(w, h),
        cornerRadius = CornerRadius(r.coerceAtLeast(0f), r.coerceAtLeast(0f)),
        alpha = alpha.coerceIn(0f, 1f),
    )
}

private fun DrawScope.rstroke(color: Color, x: Float, y: Float, w: Float, h: Float, r: Float = 0f, stroke: Float = 2f, alpha: Float = 1f) {
    if (w <= 0f || h <= 0f || alpha <= 0.002f) return
    drawRoundRect(
        color = color.copy(alpha = (color.alpha * alpha).coerceIn(0f, 1f)),
        topLeft = Offset(x, y),
        size = Size(w, h),
        cornerRadius = CornerRadius(r.coerceAtLeast(0f), r.coerceAtLeast(0f)),
        style = Stroke(width = stroke.coerceAtLeast(1f)),
    )
}

private fun DrawScope.txt(
    tm: TextMeasurer,
    text: String,
    x: Float,
    y: Float,
    size: Float,
    color: Color,
    weight: FontWeight = FontWeight.Normal,
    alpha: Float = 1f,
    maxWidth: Float? = null,
    mono: Boolean = false,
    shadow: Boolean = false,
) {
    if (text.isEmpty() || size <= 0.5f || alpha <= 0.003f) return
    val style = TextStyle(
        color = color.copy(alpha = (color.alpha * alpha).coerceIn(0f, 1f)),
        fontSize = size.toSp(),
        fontWeight = weight,
        fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
    )
    fun layout(style: TextStyle) = if (maxWidth != null) {
        tm.measure(
            AnnotatedString(text),
            style,
            overflow = TextOverflow.Ellipsis,
            maxLines = 1,
            softWrap = false,
            constraints = Constraints(maxWidth = maxWidth.roundToInt().coerceAtLeast(1)),
        )
    } else {
        tm.measure(AnnotatedString(text), style)
    }
    if (shadow) {
        val sh = layout(style.copy(color = Color.Black.copy(alpha = 0.35f * alpha)))
        drawText(sh, topLeft = Offset(x + 1.5f, y + 2.5f))
    }
    drawText(layout(style), topLeft = Offset(x, y))
}

private fun DrawScope.txtW(tm: TextMeasurer, text: String, x: Float, y: Float, size: Float, color: Color, weight: FontWeight = FontWeight.Normal, alpha: Float = 1f, maxWidth: Float? = null, shadow: Boolean = false): Float {
    val style = TextStyle(
        color = Color.Transparent,
        fontSize = size.toSp(),
        fontWeight = weight,
    )
    val layout = tm.measure(AnnotatedString(text), style)
    return layout.size.width.toFloat()
}

private fun DrawScope.txtC(
    tm: TextMeasurer,
    text: String,
    cx: Float,
    y: Float,
    size: Float,
    color: Color,
    weight: FontWeight = FontWeight.Normal,
    alpha: Float = 1f,
    maxWidth: Float? = null,
    shadow: Boolean = false,
) {
    if (text.isEmpty()) return
    val style = TextStyle(color = Color.Transparent, fontSize = size.toSp(), fontWeight = weight)
    val mw = maxWidth ?: VW
    val probe = tm.measure(
        AnnotatedString(text),
        style,
        overflow = TextOverflow.Ellipsis,
        maxLines = 1,
        softWrap = false,
        constraints = Constraints(maxWidth = mw.roundToInt().coerceAtLeast(1)),
    )
    txt(tm, text, cx - probe.size.width / 2f, y, size, color, weight, alpha, maxWidth, shadow = shadow)
}

private fun DrawScope.txtR(
    tm: TextMeasurer,
    text: String,
    right: Float,
    y: Float,
    size: Float,
    color: Color,
    weight: FontWeight = FontWeight.Normal,
    alpha: Float = 1f,
    shadow: Boolean = false,
) {
    if (text.isEmpty()) return
    val style = TextStyle(color = Color.Transparent, fontSize = size.toSp(), fontWeight = weight)
    val probe = tm.measure(AnnotatedString(text), style)
    txt(tm, text, right - probe.size.width, y, size, color, weight, alpha, shadow = shadow)
}

private fun DrawScope.pIcon(tm: TextMeasurer, slot: AppSlot, cx: Float, cy: Float, size: Float, alpha: Float = 1f) {
    if (alpha <= 0.003f || size <= 0.5f) return
    val ic = OriginPreviewAssets.icon(slot)
    if (ic != null) {
        val s = size.roundToInt().coerceAtLeast(1)
        drawImage(
            image = ic.bmp,
            dstOffset = IntOffset((cx - size / 2f).roundToInt(), (cy - size / 2f).roundToInt()),
            dstSize = IntSize(s, s),
            alpha = alpha.coerceIn(0f, 1f),
        )
    } else {
        val x = cx - size / 2f
        val y = cy - size / 2f
        rrect(Color(slot.color), x, y, size, size, size * 0.26f, alpha)
        txtC(tm, slot.glyph, cx, cy - size * 0.30f, size * 0.46f, Color.White, FontWeight.Bold, alpha)
    }
}

private fun DrawScope.pIconTint(tm: TextMeasurer, slot: AppSlot, cx: Float, cy: Float, size: Float, alpha: Float = 1f) = pIcon(tm, slot, cx, cy, size, alpha)

/* ------------------------------------------------------------------------- */
/* Common OriginOS 5 chrome                                                  */
/* ------------------------------------------------------------------------- */

private fun DrawScope.oWallpaper(W: Float, H: Float, dim: Float = 0f, topShade: Float = 0.22f) {
    val wp = OriginPreviewAssets.wall()
    if (wp != null) {
        // Cover-crop the portrait wallpaper to the landscape preview area. Drawing through
        // the native canvas with explicit rects keeps the scaling exact on every device.
        val bmp = wp.asAndroidBitmap()
        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            val cover = maxOf(W / bmp.width, H / bmp.height)
            val dw = bmp.width * cover
            val dh = bmp.height * cover
            val left = (W - dw) / 2f
            nc.drawBitmap(bmp, AndroidRect(0, 0, bmp.width, bmp.height), AndroidRectF(left, 0f, left + dw, dh), null)
        }
    } else {
        drawRect(
            brush = Brush.verticalGradient(listOf(Color(0xFFD96B27), Color(0xFFF3B46A), Color(0xFFE9D9C8)), startY = 0f, endY = H),
            topLeft = Offset.Zero,
            size = Size(W, H),
        )
    }
    if (topShade > 0f) {
        drawRect(
            brush = Brush.verticalGradient(listOf(Color.Black.copy(alpha = topShade), Color.Transparent), startY = 0f, endY = 170f),
            topLeft = Offset.Zero,
            size = Size(W, 190f),
        )
    }
    if (dim > 0f) drawRect(Color.Black.copy(alpha = dim.coerceIn(0f, 1f)), size = Size(W, H))
}

private fun DrawScope.oBolt(cx: Float, cy: Float, s: Float, color: Color, alpha: Float = 1f) {
    val p = Path().apply {
        moveTo(cx + s * 0.16f, cy - s * 0.95f)
        lineTo(cx - s * 0.52f, cy + s * 0.08f)
        lineTo(cx - s * 0.06f, cy + s * 0.08f)
        lineTo(cx - s * 0.20f, cy + s * 0.95f)
        lineTo(cx + s * 0.52f, cy - s * 0.10f)
        lineTo(cx + s * 0.06f, cy - s * 0.10f)
        close()
    }
    drawPath(p, color.copy(alpha = color.alpha * alpha))
}

private fun DrawScope.oWifiArc(cx: Float, cy: Float, r: Float, color: Color, alpha: Float = 1f) {
    for (i in 0 until 3) {
        val rr = r * (0.36f + i * 0.32f)
        drawArc(
            color = color.copy(alpha = color.alpha * alpha),
            startAngle = -135f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = Offset(cx - rr, cy - rr),
            size = Size(rr * 2f, rr * 2f),
            style = Stroke(width = r * 0.17f, cap = StrokeCap.Round),
        )
    }
    drawCircle(color.copy(alpha = color.alpha * alpha), radius = r * 0.11f, center = Offset(cx, cy))
}

private fun DrawScope.oSignalBars(left: Float, bottom: Float, width: Float, height: Float, color: Color, alpha: Float = 1f) {
    for (i in 0 until 4) {
        val bw = width / 7f
        val bh = height * (0.30f + i * 0.23f)
        rrect(color, left + i * bw * 1.75f, bottom - bh, bw, bh, bw * 0.35f, alpha)
    }
}

private fun DrawScope.oCheck(cx: Float, cy: Float, s: Float, color: Color, stroke: Float = 7f, alpha: Float = 1f) {
    val p = Path().apply {
        moveTo(cx - s * 0.48f, cy + s * 0.02f)
        lineTo(cx - s * 0.12f, cy + s * 0.36f)
        lineTo(cx + s * 0.52f, cy - s * 0.34f)
    }
    drawPath(p, color, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round), alpha = alpha)
}

private fun DrawScope.oCross(cx: Float, cy: Float, s: Float, color: Color, stroke: Float = 7f, alpha: Float = 1f) {
    drawLine(color, Offset(cx - s * 0.42f, cy - s * 0.42f), Offset(cx + s * 0.42f, cy + s * 0.42f), stroke, StrokeCap.Round, alpha = alpha)
    drawLine(color, Offset(cx + s * 0.42f, cy - s * 0.42f), Offset(cx - s * 0.42f, cy + s * 0.42f), stroke, StrokeCap.Round, alpha = alpha)
}

private fun DrawScope.oChevron(x: Float, cy: Float, s: Float, color: Color, alpha: Float = 0.45f, left: Boolean = false) {
    val p = Path().apply {
        if (left) {
            moveTo(x + s * 0.35f, cy - s * 0.55f)
            lineTo(x - s * 0.25f, cy)
            lineTo(x + s * 0.35f, cy + s * 0.55f)
        } else {
            moveTo(x - s * 0.25f, cy - s * 0.55f)
            lineTo(x + s * 0.35f, cy)
            lineTo(x - s * 0.25f, cy + s * 0.55f)
        }
    }
    drawPath(p, color, style = Stroke(width = s * 0.20f, cap = StrokeCap.Round, join = StrokeJoin.Round), alpha = alpha)
}

private fun DrawScope.oLockShape(cx: Float, cy: Float, s: Float, color: Color, alpha: Float = 1f) {
    rrect(color, cx - s * 0.42f, cy - s * 0.05f, s * 0.84f, s * 0.64f, s * 0.14f, alpha)
    drawArc(
        color = color.copy(alpha = color.alpha * alpha),
        startAngle = 180f,
        sweepAngle = 180f,
        useCenter = false,
        topLeft = Offset(cx - s * 0.30f, cy - s * 0.52f),
        size = Size(s * 0.60f, s * 0.62f),
        style = Stroke(width = s * 0.15f, cap = StrokeCap.Round),
    )
}

private fun DrawScope.oSwitch(x: Float, cy: Float, on: Boolean, progress: Float = if (on) 1f else 0f, w: Float = 96f, h: Float = 56f, tint: Color = OC_BLUE) {
    val p = progress.coerceIn(0f, 1f)
    val y = cy - h / 2f
    rrect(Color(0xFF3A3A3C), x, y, w, h, h / 2f)
    if (p > 0.001f) {
        rrect(Brush.horizontalGradient(listOf(OC_BLUE, tint), startX = x, endX = x + w), x, y, w, h, h / 2f, p.coerceAtMost(1f))
    }
    val knobR = h * 0.40f
    val knobX = x + h / 2f + (w - h) * p
    drawCircle(Color.Black.copy(alpha = 0.18f), radius = knobR + 1.5f, center = Offset(knobX, cy + 1.5f))
    drawCircle(Color.White, radius = knobR, center = Offset(knobX, cy))
}

private fun DrawScope.oStatusBar(
    tm: TextMeasurer,
    clock: String,
    t: Float,
    speed: String? = null,
    battery: Int = 43,
    charging: Boolean = true,
    darkIcons: Boolean = false,
    notifSlots: List<AppSlot> = listOf(AppSlot.Messages, AppSlot.Store),
    islandExpand: Float = 0f,
    islandSlot: AppSlot = AppSlot.Messages,
    islandText: String? = null,
    islandProgress: Float = 0f,
    islandAlpha: Float = 1f,
    ringBattery: Boolean = false,
) {
    val fg = if (darkIcons) Color(0xFF111111) else Color.White
    val cx = 630f
    // Time on the left.
    if (islandExpand <= 0.02f || islandAlpha <= 0.02f) {
        txt(tm, clock, 60f, 40f, 42f, fg, FontWeight.SemiBold, shadow = !darkIcons)
        var nx = 60f + clock.length * 27f + 20f
        for (slot in notifSlots.take(3)) {
            if (nx > 330f) break
            pIcon(tm, slot, nx + 17f, 64f, 36f, if (darkIcons) 0.9f else 1f)
            nx += 46f
        }
    }

    // Right cluster, built right-to-left.
    val pillW = 92f
    val pillH = 44f
    var right = 1200f
    if (charging) {
        val bx = right - 20f
        oBolt(bx, 64f, 20f, OC_YELLOW)
        right -= 44f
    }
    // Battery pill with the percentage inside (OriginOS 5 charging style) or a custom ring.
    val pillX = right - pillW
    val pillColor = if (darkIcons) Color(0xFF111111) else Color.White.copy(alpha = 0.94f)
    val pillText = if (darkIcons) Color.White else Color(0xFF161616)
    if (ringBattery) {
        val rcx = right - 34f
        val rcy = 64f
        val rr = 27f
        drawCircle(fg.copy(alpha = 0.22f), radius = rr, center = Offset(rcx, rcy), style = Stroke(8f))
        drawArc(OC_GREEN, -90f, 360f * (battery / 100f).coerceIn(0f, 1f), false, Offset(rcx - rr, rcy - rr), Size(rr * 2f, rr * 2f), style = Stroke(8f, cap = StrokeCap.Round))
        txtC(tm, battery.toString(), rcx, rcy - 16f, 26f, fg, FontWeight.Bold)
        right = rcx - rr - 18f
    } else {
        rrect(pillColor, pillX, 42f, pillW, pillH, pillH / 2f)
        txtC(tm, battery.toString(), pillX + pillW * 0.48f, 48f, 29f, pillText, FontWeight.Bold)
        // tiny battery nub
        rrect(pillColor, pillX + pillW + 3f, 55f, 5f, 18f, 2.5f, 0.75f)
        right = pillX - 20f
    }
    // Wi-Fi
    oWifiArc(right - 24f, 76f, 26f, fg, if (darkIcons) 0.95f else 1f)
    right -= 68f
    // 4G
    txtR(tm, "4G", right, 46f, 25f, fg, FontWeight.SemiBold, shadow = !darkIcons)
    right -= 42f
    // optional network speed (two lines like the real status bar)
    if (speed != null) {
        val parts = speed.split(" ", limit = 2)
        txtR(tm, parts[0], right, 34f, 24f, fg, FontWeight.Medium, shadow = !darkIcons)
        txtR(tm, parts.getOrElse(1) { "KB/s" }, right, 60f, 24f, fg, FontWeight.Medium, 0.9f, shadow = !darkIcons)
        right -= 86f
    }
    // Signal bars
    oSignalBars(right - 44f, 78f, 44f, 34f, fg, if (darkIcons) 0.95f else 1f)

    // Virtual front-camera cutout when the island is idle.
    if (islandAlpha <= 0.02f) {
        drawCircle(Color.Black.copy(alpha = 0.85f), radius = 9f, center = Offset(cx, 58f))
    }
    if (islandAlpha > 0.02f) {
        val e = islandExpand.coerceIn(0f, 1f)
        val pw = 230f + (650f - 230f) * easeInOut(e)
        val ph = 86f
        val px = cx - pw / 2f
        val py = 26f
        rrect(Color(0xFF050505), px, py, pw, ph, ph / 2f, islandAlpha)
        rstroke(Color(0x33FFFFFF), px, py, pw, ph, ph / 2f, 2.5f, islandAlpha * 0.8f)
        // camera lens
        drawCircle(Color(0xFF16171B), radius = 15f, center = Offset(px + 46f, py + ph / 2f), alpha = islandAlpha)
        drawCircle(Color(0xFF283248), radius = 6f, center = Offset(px + 46f, py + ph / 2f), alpha = islandAlpha * 0.9f)
        if (e > 0.15f && islandSlot != null) {
            val a = ((e - 0.15f) / 0.5f).coerceIn(0f, 1f) * islandAlpha
            pIcon(tm, islandSlot, px + 108f, py + ph / 2f, 58f, a)
            if (islandText != null) {
                txt(tm, islandText, px + 152f, py + 20f, 31f, OC_TEXT, FontWeight.Medium, a, maxWidth = pw - 280f)
            }
            // live waveform bars
            val barsX = px + pw - 92f
            val barsLeft = 4
            for (i in 0 until barsLeft) {
                val frac = 0.28f + 0.72f * (0.5f + 0.5f * sin((t * 2.4f + i * 0.23f) * 2.0 * PI).toFloat())
                val bh = 34f * frac
                rrect(if (i == 0) OC_ORANGE else Color.White.copy(alpha = 0.92f), barsX + i * 14f, py + ph / 2f - bh / 2f, 7f, bh, 3.5f, a)
            }
        }
    }
}

private fun DrawScope.oHomeGrid(
    tm: TextMeasurer,
    t: Float,
    W: Float,
    H: Float,
    rows: List<List<AppSlot>> = listOf(
        listOf(AppSlot.Messages, AppSlot.Browser, AppSlot.Gallery, AppSlot.Camera),
        listOf(AppSlot.Music, AppSlot.Settings, AppSlot.Clock, AppSlot.Weather),
    ),
    startY: Float = 310f,
    rowStep: Float = 136f,
    iconSize: Float = 100f,
    showLabels: Boolean = true,
    dim: Float = 0f,
    iconAlpha: Float = 1f,
) {
    if (dim > 0f) drawRect(Color.Black.copy(alpha = dim), size = Size(W, H))
    val cellW = (VW - 120f) / 4f
    rows.forEachIndexed { r, row ->
        row.forEachIndexed { c, slot ->
            val cx = 60f + cellW * c + cellW / 2f
            val cy = startY + r * rowStep
            pIcon(tm, slot, cx, cy, iconSize, iconAlpha)
            if (showLabels) {
                txtC(tm, OriginPreviewAssets.label(slot), cx, cy + iconSize * 0.54f, 24f, Color.White, FontWeight.Medium, 0.95f * iconAlpha, maxWidth = cellW - 18f, shadow = true)
            }
        }
    }
}

private fun DrawScope.oDock(tm: TextMeasurer, H: Float, slots: List<AppSlot> = listOf(AppSlot.Phone, AppSlot.Messages, AppSlot.Browser, AppSlot.Gallery), cy: Float = H - 70f, iconAlpha: Float = 1f) {
    val step = (VW - 260f) / 4f
    slots.forEachIndexed { i, slot ->
        pIcon(tm, slot, 130f + step * i + step / 2f, cy, 96f, iconAlpha)
    }
}

private fun DrawScope.oGestureBar(y: Float, alpha: Float = 0.85f) {
    rrect(Color.White, 630f - 190f, y, 380f, 12f, 6f, alpha)
}

private fun DrawScope.oHeadsUp(
    tm: TextMeasurer,
    t: Float,
    slot: AppSlot,
    title: String,
    body: String,
    time: String,
    x: Float = 78f,
    y: Float = 168f,
    w: Float = 1104f,
    h: Float = 196f,
    alpha: Float = 1f,
    accent: Color? = null,
    showTime: Boolean = true,
    badge: String? = null,
) {
    if (alpha <= 0.003f) return
    rrect(Color.Black.copy(alpha = 0.22f * alpha), x, y + 10f, w, h, 54f)
    rrect(Color(0xFF28282C), x, y, w, h, 54f, 0.96f * alpha)
    rstroke(Color(0x1FFFFFFF), x, y, w, h, 54f, 2f, alpha)
    if (accent != null) {
        rstroke(accent.copy(alpha = 0.55f * alpha), x, y, w, h, 54f, 3f, alpha)
    }
    pIcon(tm, slot, x + 92f, y + h / 2f, 96f, alpha)
    val tx = x + 166f
    txt(tm, title, tx, y + 38f, 37f, OC_TEXT, FontWeight.SemiBold, alpha, maxWidth = w - 340f)
    txt(tm, body, tx, y + 92f, 33f, Color(0xFFD1D1D6), FontWeight.Normal, alpha * 0.95f, maxWidth = w - 340f)
    if (showTime) {
        txt(tm, time, x + w - 46f, y + 44f, 27f, OC_MUTED, FontWeight.Normal, alpha, maxWidth = 120f)
    }
    if (badge != null) {
        val bw = 34f + badge.length * 21f
        rrect(OC_RED, x + w - bw - 36f, y + h / 2f - 24f, bw, 48f, 24f, alpha)
        txtC(tm, badge, x + w - bw / 2f - 36f, y + h / 2f - 17f, 27f, Color.White, FontWeight.Bold, alpha)
    }
}

private fun DrawScope.oSheet(tm: TextMeasurer, title: String, y: Float, H: Float, alpha: Float = 1f): Float {
    rrect(Color.Black.copy(alpha = 0.5f * alpha), 0f, 0f, VW, H)
    val top = y
    rrect(OC_CARD, 0f, top, VW, H - top + 80f, 64f, alpha)
    rrect(Color(0x55FFFFFF), 570f, top + 20f, 120f, 10f, 5f, alpha * 0.8f)
    txt(tm, title, 60f, top + 62f, 46f, OC_TEXT, FontWeight.Bold, alpha)
    return top + 150f
}

private fun DrawScope.oCircleButton(cx: Float, cy: Float, r: Float, bg: Color, alpha: Float = 1f, content: DrawScope.() -> Unit) {
    drawCircle(bg.copy(alpha = bg.alpha * alpha), radius = r, center = Offset(cx, cy))
    content()
}

private fun DrawScope.oWarningShield(tm: TextMeasurer, cx: Float, cy: Float, s: Float, color: Color, alpha: Float = 1f) {
    val p = Path().apply {
        moveTo(cx, cy - s * 0.55f)
        lineTo(cx + s * 0.46f, cy - s * 0.34f)
        lineTo(cx + s * 0.46f, cy + s * 0.10f)
        cubicTo(cx + s * 0.46f, cy + s * 0.40f, cx + s * 0.16f, cy + s * 0.54f, cx, cy + s * 0.60f)
        cubicTo(cx - s * 0.16f, cy + s * 0.54f, cx - s * 0.46f, cy + s * 0.40f, cx - s * 0.46f, cy + s * 0.10f)
        lineTo(cx - s * 0.46f, cy - s * 0.34f)
        close()
    }
    drawPath(p, color.copy(alpha = 0.22f * alpha))
    drawPath(p, color, style = Stroke(width = s * 0.085f, join = StrokeJoin.Round), alpha = alpha)
    oCheck(cx, cy + s * 0.02f, s * 0.46f, color, stroke = s * 0.085f, alpha = alpha)
}

private fun easeOut(x: Float): Float {
    val v = 1f - x.coerceIn(0f, 1f)
    return 1f - v * v
}

private fun easeIn(x: Float): Float {
    val v = x.coerceIn(0f, 1f)
    return v * v
}

private fun easeInOut(x: Float): Float {
    val v = x.coerceIn(0f, 1f)
    return if (v < 0.5f) 2f * v * v else 1f - (-2f * v + 2f).let { it * it } / 2f
}

private fun pseg(t: Float, a: Float, b: Float): Float = ((t - a) / (b - a)).coerceIn(0f, 1f)

private fun pwave(t: Float, freq: Float = 1f, phase: Float = 0f): Float =
    0.5f + 0.5f * sin((t * freq + phase) * 2.0 * PI).toFloat()

/* ------------------------------------------------------------------------- */
/* Scene dispatcher                                                          */
/* ------------------------------------------------------------------------- */

private fun DrawScope.renderOriginScene(scene: OriginScene, t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    when (scene) {
        OriginScene.TouchDot -> sceneOTouchDot(t, W, H, tm, lang, clock)
        OriginScene.ScreenshotTouches -> sceneOScreenshotTouches(t, W, H, tm, lang, clock)
        OriginScene.FlagSecure -> sceneOFlagSecure(t, W, H, tm, lang, clock)
        OriginScene.BgNetRestrict -> sceneOBgNetRestrict(t, W, H, tm, lang, clock)
        OriginScene.UnlockGms -> sceneOUnlockGms(t, W, H, tm, lang, clock)
        OriginScene.OtaBlock -> sceneOOtaBlock(t, W, H, tm, lang, clock)
        OriginScene.AiHistory -> sceneOAiHistory(t, W, H, tm, lang, clock)
        OriginScene.WifiFlow -> sceneOWifiFlow(t, W, H, tm, lang, clock)
        OriginScene.DevNotif -> sceneODevNotif(t, W, H, tm, lang, clock)
        OriginScene.CircleSearch -> sceneOCircleSearch(t, W, H, tm, lang, clock)
        OriginScene.FcmFix -> sceneOFcmFix(t, W, H, tm, lang, clock)
        OriginScene.Clipboard -> sceneOClipboard(t, W, H, tm, lang, clock)
        OriginScene.LauncherUnlock -> sceneOLauncherUnlock(t, W, H, tm, lang, clock)
        OriginScene.DomesticPrompts -> sceneODomesticPrompts(t, W, H, tm, lang, clock)
        OriginScene.CallBanner -> sceneOCallBanner(t, W, H, tm, lang, clock)
        OriginScene.Workbench -> sceneOWorkbench(t, W, H, tm, lang, clock)
        OriginScene.PowerMenu -> sceneOPowerMenu(t, W, H, tm, lang, clock)
        OriginScene.Freeform -> sceneOFreeform(t, W, H, tm, lang, clock)
        OriginScene.Privacy -> sceneOPrivacy(t, W, H, tm, lang, clock)
        OriginScene.PerAppHeadsup -> sceneOPerAppHeadsup(t, W, H, tm, lang, clock)
        OriginScene.StrongAuth -> sceneOStrongAuth(t, W, H, tm, lang, clock)
        OriginScene.Recents -> sceneORecents(t, W, H, tm, lang, clock)
        OriginScene.Island -> sceneOIsland(t, W, H, tm, lang, clock)
        OriginScene.Badge -> sceneOBadge(t, W, H, tm, lang, clock)
        OriginScene.AudioFocus -> sceneOAudioFocus(t, W, H, tm, lang, clock)
        OriginScene.LockNotif -> sceneOLockNotif(t, W, H, tm, lang, clock)
        OriginScene.StatusBar -> sceneOStatusBar(t, W, H, tm, lang, clock)
        OriginScene.FlashNotif -> sceneOFlashNotif(t, W, H, tm, lang, clock)
        OriginScene.Installer -> sceneOInstaller(t, W, H, tm, lang, clock)
        OriginScene.ChargeBypass -> sceneOChargeBypass(t, W, H, tm, lang, clock)
        OriginScene.Accessibility -> sceneOAccessibility(t, W, H, tm, lang, clock)
        OriginScene.HdrBoost -> sceneOHdrBoost(t, W, H, tm, lang, clock)
        OriginScene.PinPad -> sceneOPinPad(t, W, H, tm, lang, clock)
        OriginScene.SafeVolume -> sceneOSafeVolume(t, W, H, tm, lang, clock)
        OriginScene.WindowEffects -> sceneOWindowStyleEffects(t, W, H, tm, lang, clock)
        OriginScene.SettingsCask -> sceneOSettingsCask(t, W, H, tm, lang, clock)
        OriginScene.HomeCylinder -> sceneOHomeCylinder(t, W, H, tm, lang, clock)
        OriginScene.Graviboard -> sceneOGraviboard(t, W, H, tm, lang, clock)
        OriginScene.StatusBarDoubleTap -> sceneOStatusBarDoubleTap(t, W, H, tm, lang, clock)
        OriginScene.PlayerLyrics -> sceneOPlayerLyrics(t, W, H, tm, lang, clock)
        OriginScene.YandexMapsIsland -> sceneOYandexMapsIsland(t, W, H, tm, lang, clock)
        OriginScene.GoogleFeed -> sceneOGoogleFeed(t, W, H, tm, lang, clock)
        OriginScene.SoftRebootSlide -> sceneOSoftRebootSlide(t, W, H, tm, lang, clock)
        OriginScene.AospVolumePanel -> sceneOAospVolumePanel(t, W, H, tm, lang, clock)
        OriginScene.IslandBluetooth -> sceneOIslandBluetooth(t, W, H, tm, lang, clock)
        OriginScene.IslandFlashlight -> sceneOIslandFlashlight(t, W, H, tm, lang, clock)
        OriginScene.IslandLock -> sceneOIslandLock(t, W, H, tm, lang, clock)
        OriginScene.SystemFont -> sceneOSystemFont(t, W, H, tm, lang, clock)
        OriginScene.PowerMenuPlus -> sceneOPowerMenuPlus(t, W, H, tm, lang, clock)
        OriginScene.IslandLsposedNotif -> sceneOIslandLsposedNotif(t, W, H, tm, lang, clock)
        OriginScene.NotifGapFix -> sceneONotifGapFix(t, W, H, tm, lang, clock)
        OriginScene.SettingsHomeEntry -> sceneOSettingsHomeEntry(t, W, H, tm, lang, clock)
        OriginScene.DualSimSignalStack -> sceneODualSimSignalStack(t, W, H, tm, lang, clock)
        OriginScene.ExtinguishScreenOff -> sceneOExtinguishScreenOff(t, W, H, tm, lang, clock)
        OriginScene.HideDeviceAdmins -> sceneOHideDeviceAdmins(t, W, H, tm, lang, clock)
        OriginScene.HideRotationSuggestion -> sceneOHideRotationSuggestion(t, W, H, tm, lang, clock)
        OriginScene.IslandAodMusic -> sceneOIslandAodMusic(t, W, H, tm, lang, clock)
        OriginScene.IslandGlow -> sceneOIslandGlow(t, W, H, tm, lang, clock)
        OriginScene.IslandLyricStrip -> sceneOIslandLyricStrip(t, W, H, tm, lang, clock)
        OriginScene.IslandSystemEvents -> sceneOIslandSystemEvents(t, W, H, tm, lang, clock)
        OriginScene.GenieAnim -> sceneOLauncherGenie(t, W, H, tm, lang, clock)
        OriginScene.CorePatch -> sceneOCorePatch(t, W, H, tm, lang, clock)
        OriginScene.InstallerLocker -> sceneOInstallerLocker(t, W, H, tm, lang, clock)
        OriginScene.VolteVowifi -> sceneOVolteVowifi(t, W, H, tm, lang, clock)
        OriginScene.MusicCoverFlip -> sceneOMusicCoverFlip(t, W, H, tm, lang, clock)
        OriginScene.CustomFingerprint -> sceneOCustomFingerprint(t, W, H, tm, lang, clock)
        OriginScene.ElasticBouncer -> sceneOElasticBouncer(t, W, H, tm, lang, clock)
        OriginScene.LauncherIconSize -> sceneOLauncherIconSize(t, W, H, tm, lang, clock)
        OriginScene.HideHomePill -> sceneOHideHomePill(t, W, H, tm, lang, clock)
        OriginScene.PixelHome -> sceneOPixelHome(t, W, H, tm, lang, clock)
        OriginScene.CenteredNotifClock -> sceneOCenteredNotifClock(t, W, H, tm, lang, clock)
        OriginScene.MaterialNotifications -> sceneOMaterialNotifications(t, W, H, tm, lang, clock)
        OriginScene.PopOutButtons -> sceneOPopOutButtons(t, W, H, tm, lang, clock)
        OriginScene.ControlCenter -> sceneOControlCenter(t, W, H, tm, lang, clock)
        OriginScene.Ios26ControlCenter -> sceneOIos26ControlCenter(t, W, H, tm, lang, clock)
        OriginScene.LockscreenLiquid -> sceneOLockscreenLiquid(t, W, H, tm, lang, clock)
        OriginScene.LowBatteryUnlock -> sceneOLowBatteryUnlock(t, W, H, tm, lang, clock)
        OriginScene.VideoDisplayEnhance -> sceneOVideoDisplayEnhance(t, W, H, tm, lang, clock)
        OriginScene.ControlCenterMediaArtFill -> sceneOControlCenterMediaArtFill(t, W, H, tm, lang, clock)
        OriginScene.NoStorageRestrict -> sceneONoStorageRestrict(t, W, H, tm, lang, clock)
        OriginScene.RefreshRateLock -> sceneORefreshRateLock(t, W, H, tm, lang, clock)
        OriginScene.LockscreenClockTemplates -> sceneOLockscreenClockTemplates(t, W, H, tm, lang, clock)
        OriginScene.PerfBenchmark -> sceneOPerfBenchmark(t, W, H, tm, lang, clock)
        OriginScene.UpslideEarlyBack -> sceneOUpslideEarlyBack(t, W, H, tm, lang, clock)
        OriginScene.RecentsRamInfo -> sceneORecentsRamInfo(t, W, H, tm, lang, clock)
        OriginScene.Generic -> sceneOGeneric(t, W, H, tm, lang, clock)
    }
}

private data class CornerQuad(val cx: Float, val cy: Float, val dx: Float, val dy: Float)

private fun DrawScope.oWallThumb(x: Float, y: Float, w: Float, h: Float, r: Float) {
    val clip = Path().apply { addRoundRect(RoundRect(Rect(x, y, x + w, y + h), CornerRadius(r, r))) }
    clipPath(clip) {
        val wp = OriginPreviewAssets.wall()
        if (wp != null) {
            val cover = maxOf(w / wp.width, h / wp.height)
            val srcW = (w / cover).coerceAtMost(wp.width.toFloat()).roundToInt().coerceAtLeast(1)
            val srcH = (h / cover).coerceAtMost(wp.height.toFloat()).roundToInt().coerceAtLeast(1)
            val srcX = ((wp.width - srcW) / 2).coerceAtLeast(0)
            val srcY = ((wp.height - srcH) * 0.25f).roundToInt().coerceAtLeast(0)
            drawImage(
                image = wp,
                srcOffset = IntOffset(srcX, srcY),
                srcSize = IntSize(srcW, srcH),
                dstOffset = IntOffset(x.roundToInt(), y.roundToInt()),
                dstSize = IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1)),
            )
        } else {
            drawRect(Color(0xFFE08A45), topLeft = Offset(x, y), size = Size(w, h))
        }
    }
}

private fun DrawScope.oSparkle(cx: Float, cy: Float, r: Float, color: Color, alpha: Float = 1f) {
    val p = Path().apply {
        moveTo(cx, cy - r)
        cubicTo(cx + r * 0.12f, cy - r * 0.28f, cx + r * 0.28f, cy - r * 0.12f, cx + r, cy)
        cubicTo(cx + r * 0.28f, cy + r * 0.12f, cx + r * 0.12f, cy + r * 0.28f, cx, cy + r)
        cubicTo(cx - r * 0.12f, cy + r * 0.28f, cx - r * 0.28f, cy + r * 0.12f, cx - r, cy)
        cubicTo(cx - r * 0.28f, cy - r * 0.12f, cx - r * 0.12f, cy - r * 0.28f, cx, cy - r)
        close()
    }
    drawPath(p, color.copy(alpha = color.alpha * alpha))
}

private fun DrawScope.oAiIcon(cx: Float, cy: Float, size: Float, alpha: Float = 1f) {
    rrect(Brush.linearGradient(listOf(Color(0xFF5B8CFF), Color(0xFF9B5BFF)), start = Offset(cx - size / 2, cy - size / 2), end = Offset(cx + size / 2, cy + size / 2)), cx - size / 2, cy - size / 2, size, size, size * 0.27f, alpha)
    oSparkle(cx - size * 0.08f, cy, size * 0.34f, Color.White, alpha)
    oSparkle(cx + size * 0.26f, cy - size * 0.24f, size * 0.12f, Color.White, alpha * 0.9f)
}

private fun DrawScope.oPillChip(tm: TextMeasurer, text: String, cx: Float, cy: Float, bg: Color, fg: Color, alpha: Float = 1f, size: Float = 30f, slot: AppSlot? = null, check: Boolean = false, cross: Boolean = false) {
    if (alpha <= 0.003f) return
    val probe = tm.measure(AnnotatedString(text), TextStyle(fontSize = size.toSp(), fontWeight = FontWeight.SemiBold))
    val iconW = if (slot != null || check || cross) size * 1.25f else 0f
    val w = probe.size.width + size * 1.4f + iconW
    val h = size * 1.75f
    rrect(bg, cx - w / 2f, cy - h / 2f, w, h, h / 2f, 0.92f * alpha)
    var tx = cx - (probe.size.width + iconW) / 2f
    val iy = cy
    if (slot != null) {
        pIcon(tm, slot, tx + size * 0.5f, iy, size * 1.1f, alpha)
        tx += iconW
    } else if (check) {
        oCheck(tx + size * 0.5f, iy, size * 0.82f, fg, stroke = size * 0.17f, alpha = alpha)
        tx += iconW
    } else if (cross) {
        oCross(tx + size * 0.5f, iy, size * 0.72f, fg, stroke = size * 0.17f, alpha = alpha)
        tx += iconW
    }
    txt(tm, text, tx, cy - size * 0.66f, size, fg, FontWeight.SemiBold, alpha)
}

private fun DrawScope.oSectionLabel(tm: TextMeasurer, text: String, x: Float, y: Float, alpha: Float = 1f) {
    txt(tm, text.uppercase(), x, y, 26f, OC_MUTED, FontWeight.SemiBold, alpha)
}

/* ------------------------------------------------------------------------- */
/* Scenes                                                                    */
/* ------------------------------------------------------------------------- */

private fun DrawScope.sceneOTouchDot(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H)
    oStatusBar(tm, clock, t, notifSlots = listOf(AppSlot.Messages))
    oHomeGrid(tm, t, W, H)
    oDock(tm, H)

    val move = easeInOut(pseg(t, 0.04f, 0.74f))
    val px = 210f + 770f * move
    val py = 430f - 60f * sin(move * PI * 2).toFloat()

    // Soft trail.
    for (i in 1..5) {
        val m2 = easeInOut(pseg(t - i * 0.028f, 0.04f, 0.74f))
        val tx = 210f + 770f * m2
        val ty = 430f - 60f * sin(m2 * PI * 2).toFloat()
        drawCircle(OC_TEAL.copy(alpha = (0.20f - i * 0.032f).coerceAtLeast(0f)), radius = 22f - i * 2.5f, center = Offset(tx, ty))
    }
    // Tap ripple.
    val rip = (t * 2.6f) % 1f
    drawCircle(OC_TEAL.copy(alpha = (1f - rip) * 0.55f), radius = 30f + 78f * rip, center = Offset(px, py), style = Stroke(width = 5f))
    // Custom touch pointer (OriginOS touchdot style).
    drawCircle(Color.Black.copy(alpha = 0.22f), radius = 30f, center = Offset(px + 2f, py + 4f))
    drawCircle(Color.White.copy(alpha = 0.95f), radius = 28f, center = Offset(px, py))
    drawCircle(OC_TEAL, radius = 21f, center = Offset(px, py))
    drawCircle(Color.White, radius = 8f, center = Offset(px, py))
    // Tap pulse on the pointer.
    val pulse = (pwave(t, 2f) * 0.35f + 0.65f)
    drawCircle(Color.White.copy(alpha = 0.22f * pulse), radius = 40f + 5f * pulse, center = Offset(px, py), style = Stroke(width = 3f))
}

private fun DrawScope.sceneOScreenshotTouches(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H)
    oStatusBar(tm, clock, t, notifSlots = listOf(AppSlot.Messages))
    oHomeGrid(tm, t, W, H, dim = 0.28f)
    oDock(tm, H, iconAlpha = 0.7f)

    // Screen recording pill stops halfway through, yet the "Show taps" dot stays active.
    val stopped = t >= 0.48f
    val pillW = 356f
    val pillX = 72f
    val pillY = 148f
    rrect(Color.Black.copy(alpha = 0.30f), pillX + 4f, pillY + 8f, pillW, 76f, 38f)
    rrect(if (stopped) Color(0xFF23252C) else Color(0xFF2B181A), pillX, pillY, pillW, 76f, 38f, 0.96f)
    rstroke(if (stopped) Color(0x28FFFFFF) else OC_RED.copy(alpha = 0.55f), pillX, pillY, pillW, 76f, 38f, 2f)
    if (!stopped) {
        val blink = 0.45f + 0.55f * pwave(t, 3f)
        drawCircle(OC_RED.copy(alpha = blink), radius = 14f, center = Offset(pillX + 42f, pillY + 38f))
        val secs = (t / 0.48f * 8f).roundToInt().coerceIn(0, 8)
        txt(tm, "REC 00:0$secs", pillX + 74f, pillY + 21f, 30f, OC_TEXT, FontWeight.SemiBold)
    } else {
        rrect(OC_MUTED, pillX + 30f, pillY + 26f, 24f, 24f, 5f)
        txt(tm, pv(lang, "Запись завершена", "Recording stopped", "Đã dừng quay", "录屏已结束"), pillX + 70f, pillY + 22f, 26f, OC_MUTED, FontWeight.Medium, maxWidth = pillW - 90f)
    }

    // Moving white touch indicator stays visible both during AND after screen recording stops.
    val dotX = 630f + 220f * sin((t * 1.4f) * 2.0 * PI).toFloat()
    val dotY = 330f + 56f * cos((t * 1.4f) * 2.0 * PI).toFloat()
    drawCircle(Color.White.copy(alpha = 0.24f), radius = 44f, center = Offset(dotX, dotY))
    drawCircle(Color.White.copy(alpha = 0.94f), radius = 24f, center = Offset(dotX, dotY))
    rstroke(OC_TEAL, dotX - 30f, dotY - 30f, 60f, 60f, 30f, 3.5f, 0.85f)

    // System setting row card showing "Show taps" remains ON after recording stops.
    val cardY = H - 232f
    rrect(Color.Black.copy(alpha = 0.28f), 74f, cardY + 8f, 1112f, 118f, 40f)
    rrect(Color(0xFF1F2127), 70f, cardY, 1112f, 118f, 40f, 0.96f)
    rstroke(OC_GREEN.copy(alpha = if (stopped) 0.55f else 0.20f), 70f, cardY, 1112f, 118f, 40f, 2.5f)
    drawCircle(Color.White.copy(alpha = 0.92f), radius = 16f, center = Offset(132f, cardY + 59f))
    drawCircle(OC_TEAL.copy(alpha = 0.35f), radius = 28f, center = Offset(132f, cardY + 59f))
    txt(tm, pv(lang, "Отображать касания", "Show taps", "Hiển thị thao tác chạm", "显示点按操作"), 186f, cardY + 26f, 34f, OC_TEXT, FontWeight.SemiBold, maxWidth = 760f)
    txt(
        tm,
        if (stopped) {
            pv(lang, "Остаётся включённым после записи", "Stays enabled after recording", "Vẫn bật sau khi dừng quay", "录屏结束后保持开启")
        } else {
            pv(lang, "Активно во время записи экрана", "Active while screen recording", "Đang bật khi quay màn hình", "录屏期间保持开启")
        },
        186f,
        cardY + 70f,
        24f,
        if (stopped) OC_GREEN else OC_MUTED,
        FontWeight.Medium,
        maxWidth = 760f,
    )
    oSwitch(1062f, cardY + 59f, true, 1f, tint = OC_GREEN)

    val chipA = pseg(t, 0.52f, 0.68f)
    oPillChip(tm, pv(lang, "Точка касания не сбрасывается", "Show taps preserved", "Không tự tắt dấu chấm chạm", "点按显示不被关闭"), 630f, H - 46f, Color(0xFF232326), OC_GREEN, chipA * 0.95f, check = true)
}

private fun DrawScope.sceneOFlagSecure(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    // Banking / wallet app screen.
    drawRect(Brush.verticalGradient(listOf(Color(0xFF0D1220), Color(0xFF141B2E)), startY = 0f, endY = H), size = Size(W, H))
    oStatusBar(tm, clock, t, notifSlots = listOf(AppSlot.Messages), battery = 43, charging = true)
    txt(tm, pv(lang, "Кошелёк", "Wallet", "Ví", "钱包"), 60f, 124f, 50f, OC_TEXT, FontWeight.Bold)
    // Balance card.
    rrect(Brush.linearGradient(listOf(Color(0xFF3858D6), Color(0xFF7B4DFF)), start = Offset(60f, 200f), end = Offset(1200f, 436f)), 60f, 200f, 1140f, 236f, 46f)
    txt(tm, pv(lang, "Баланс", "Balance", "Số dư", "余额"), 116f, 236f, 28f, Color.White.copy(alpha = 0.82f))
    val balance = when (lang) { "ru" -> "12 480 ₽"; "vi" -> "1.250.000 ₫"; "zh" -> "¥ 1 280"; else -> "$ 164.20" }
    txt(tm, balance, 116f, 282f, 60f, Color.White, FontWeight.Bold)
    txt(tm, "•••• 4821", 116f, 378f, 27f, Color.White.copy(alpha = 0.75f), mono = true)
    // Transaction rows.
    val rows = listOf(
        Triple(AppSlot.Store, pv(lang, "Магазин", "Store", "Cửa hàng", "商店"), "-1 290"),
        Triple(AppSlot.Music, pv(lang, "Подписка", "Subscription", "Gói đăng ký", "订阅"), "-299"),
    )
    rows.forEachIndexed { i, (slot, title, amount) ->
        val y = 458f + i * 104f
        rrect(OC_CARD, 60f, y, 1140f, 92f, 32f)
        pIcon(tm, slot, 126f, y + 46f, 56f)
        txt(tm, title, 180f, y + 26f, 32f, OC_TEXT, FontWeight.Medium)
        txtR(tm, amount, 1150f, y + 26f, 32f, OC_MUTED, FontWeight.Medium)
    }

    // Screenshot protection loop: blocked -> allowed.
    val blockA = pseg(t, 0.05f, 0.16f) * (1f - pseg(t, 0.30f, 0.40f))
    if (blockA > 0.01f) {
        drawRect(Color.Black.copy(alpha = 0.62f * blockA), size = Size(W, H))
        drawCircle(Color(0xFF2C2C2E).copy(alpha = blockA), radius = 96f, center = Offset(630f, H * 0.46f - 40f))
        oLockShape(630f, H * 0.46f - 34f, 82f, OC_ORANGE, blockA)
        txtC(tm, pv(lang, "Скриншоты запрещены", "Screenshots blocked", "Đã chặn chụp màn hình", "禁止截屏"), 630f, H * 0.46f + 90f, 40f, OC_TEXT, FontWeight.SemiBold, blockA)
    }
    val flash = pseg(t, 0.40f, 0.46f) * (1f - pseg(t, 0.46f, 0.56f))
    if (flash > 0.01f) drawRect(Color.White.copy(alpha = 0.55f * flash), size = Size(W, H))
    val okA = pseg(t, 0.52f, 0.68f)
    if (okA > 0.01f) {
        // Capture frame.
        val cl = 58f
        for ((cx, cy, dx, dy) in listOf(
            CornerQuad(40f, 130f, 1f, 1f), CornerQuad(1220f, 130f, -1f, 1f),
            CornerQuad(40f, H - 34f, 1f, -1f), CornerQuad(1220f, H - 34f, -1f, -1f),
        )) {
            drawLine(Color.White.copy(alpha = 0.85f * okA), Offset(cx, cy), Offset(cx + dx * cl, cy), 6f, StrokeCap.Round)
            drawLine(Color.White.copy(alpha = 0.85f * okA), Offset(cx, cy), Offset(cx, cy + dy * cl), 6f, StrokeCap.Round)
        }
        val slide = easeOut(pseg(t, 0.58f, 0.8f))
        val tx = 52f
        val ty = H - 166f + (1f - slide) * 100f
        rrect(Color(0xFF1C1C1E), tx - 5f, ty - 5f, 230f, 154f, 32f, slide)
        rrect(Brush.linearGradient(listOf(Color(0xFF3858D6), Color(0xFF7B4DFF)), start = Offset(tx, ty), end = Offset(tx + 220f, ty + 144f)), tx, ty, 220f, 144f, 28f, slide)
        txt(tm, balance, tx + 26f, ty + 44f, 40f, Color.White, FontWeight.Bold, slide)
        oPillChip(tm, pv(lang, "Разрешено", "Allowed", "Đã cho phép", "已允许"), 880f, H - 78f, Color(0xFF1C1C1E), OC_GREEN, okA * 0.96f, check = true)
    }
}

private fun DrawScope.sceneOBgNetRestrict(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    drawRect(OC_BG, size = Size(W, H))
    oStatusBar(tm, clock, t, notifSlots = emptyList(), islandAlpha = 0f)
    oChevron(72f, 124f, 38f, OC_TEXT, 0.9f, left = true)
    txt(tm, OriginPreviewAssets.label(AppSlot.Settings), 60f, 148f, 58f, OC_TEXT, FontWeight.Bold)

    val flip = easeInOut(pseg(t, 0.26f, 0.52f))
    val on = flip > 0.5f

    val cardY = 242f
    rrect(OC_CARD, 48f, cardY, 1164f, 280f, 48f)
    pIcon(tm, AppSlot.Messages, 122f, cardY + 68f, 76f)
    txt(tm, OriginPreviewAssets.label(AppSlot.Messages), 186f, cardY + 28f, 36f, OC_TEXT, FontWeight.SemiBold, maxWidth = 520f)
    txt(tm, pv(lang, "Приложение", "App", "Ứng dụng", "应用"), 186f, cardY + 78f, 27f, OC_MUTED, maxWidth = 520f)
    oSwitch(1084f, cardY + 68f, on, flip)
    drawRect(OC_LINE, Offset(186f, cardY + 128f), Size(984f, 2f))

    // Cloud upload/download glyph.
    drawCircle(OC_BLUE.copy(alpha = 0.18f), radius = 38f, center = Offset(124f, cardY + 204f))
    val pulse = 0.5f + 0.5f * pwave(t, 2f)
    drawLine(OC_TEAL, Offset(124f, cardY + 204f - 15f - 4f * pulse), Offset(124f, cardY + 204f + 15f), 6f, StrokeCap.Round)
    drawLine(OC_TEAL, Offset(112f, cardY + 204f - 5f - 4f * pulse), Offset(124f, cardY + 204f - 17f - 4f * pulse), 6f, StrokeCap.Round)
    drawLine(OC_TEAL, Offset(136f, cardY + 204f - 5f - 4f * pulse), Offset(124f, cardY + 204f - 17f - 4f * pulse), 6f, StrokeCap.Round)
    txt(tm, pv(lang, "Фоновая сеть", "Background data", "Dữ liệu nền", "后台联网"), 186f, cardY + 158f, 34f, OC_TEXT, FontWeight.Medium)
    txt(tm, pv(lang, "Ограничение фоновой активности", "Background activity limit", "Giới hạn hoạt động nền", "后台活动限制"), 186f, cardY + 204f, 27f, OC_MUTED, maxWidth = 860f)

    // Status row below.
    val statusColor = if (on) OC_GREEN else OC_RED
    rrect(OC_CARD, 48f, cardY + 300f, 1164f, 92f, 38f)
    drawCircle(statusColor.copy(alpha = 0.18f), radius = 30f, center = Offset(122f, cardY + 346f))
    if (on) oCheck(122f, cardY + 346f, 28f, statusColor, 6f) else oCross(122f, cardY + 346f, 24f, statusColor, 6f)
    txt(tm, if (on) pv(lang, "Доступ к сети разрешён", "Network access allowed", "Đã cho phép truy cập mạng", "已允许联网") else pv(lang, "Фоновая сеть ограничена", "Background data restricted", "Đã hạn chế dữ liệu nền", "后台联网已限制"), 180f, cardY + 322f, 33f, OC_TEXT, FontWeight.Medium, maxWidth = 980f)
}

private fun DrawScope.sceneOUnlockGms(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    drawRect(OC_BG, size = Size(W, H))
    oStatusBar(tm, clock, t, notifSlots = emptyList(), islandAlpha = 0f)
    oChevron(72f, 124f, 38f, OC_TEXT, 0.9f, left = true)
    txt(tm, pv(lang, "Сервисы Google", "Google services", "Dịch vụ Google", "Google 服务"), 60f, 146f, 56f, OC_TEXT, FontWeight.Bold)

    val cardY = 222f
    rrect(OC_CARD, 48f, cardY, 1164f, 190f, 48f)
    drawCircle(OC_BLUE.copy(alpha = 0.20f), radius = 38f, center = Offset(120f, cardY + 62f))
    oCheck(120f, cardY + 62f, 34f, OC_GREEN, 7f)
    txt(tm, pv(lang, "Доступ к сервисам Google", "Google services access", "Truy cập dịch vụ Google", "Google 服务访问"), 180f, cardY + 34f, 34f, OC_TEXT, FontWeight.Medium, maxWidth = 800f)
    txt(tm, pv(lang, "Разблокировано для РФ", "Unlocked for CN region", "Đã mở khóa theo khu vực", "已解除区域限制"), 180f, cardY + 78f, 27f, OC_MUTED, maxWidth = 800f)
    oSwitch(1084f, cardY + 62f, true, easeOut(pseg(t, 0.12f, 0.34f)))
    drawRect(OC_LINE, Offset(180f, cardY + 122f), Size(990f, 2f))
    txt(tm, pv(lang, "Фоновая синхронизация и push", "Background sync & push", "Đồng bộ nền & push", "后台同步与推送"), 180f, cardY + 140f, 28f, OC_MUTED, maxWidth = 900f)

    // Google apps card.
    val slots = listOf(AppSlot.Gms to pv(lang, "Сервисы Google Play", "Google Play services", "Dịch vụ Google Play", "Google Play 服务"), AppSlot.Maps to OriginPreviewAssets.label(AppSlot.Maps), AppSlot.Gmail to OriginPreviewAssets.label(AppSlot.Gmail), AppSlot.Calendar to OriginPreviewAssets.label(AppSlot.Calendar))
    val listY = 428f
    val rowH = 54f
    rrect(OC_CARD, 48f, listY, 1164f, rowH * slots.size + 20f, 44f)
    slots.forEachIndexed { i, (slot, title) ->
        val y = listY + 10f + i * rowH
        val a = easeOut(pseg(t, 0.22f + i * 0.09f, 0.42f + i * 0.09f))
        pIcon(tm, slot, 112f, y + rowH / 2f, 46f, a)
        txt(tm, title, 164f, y + 10f, 29f, OC_TEXT, FontWeight.Medium, a, maxWidth = 760f)
        if (i < 2) {
            rrect(OC_GREEN.copy(alpha = 0.16f * a), 1036f, y + 10f, 124f, 36f, 18f, a)
            txtC(tm, pv(lang, "Работает", "Ready", "Sẵn sàng", "可用"), 1098f, y + 14f, 23f, OC_GREEN, FontWeight.SemiBold, a)
        } else {
            oChevron(1130f, y + rowH / 2f, 26f, OC_MUTED, 0.5f * a)
        }
        if (i < slots.lastIndex) drawRect(OC_LINE, Offset(164f, y + rowH - 1f), Size(1000f, 1.5f))
    }
}

private fun DrawScope.sceneOOtaBlock(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    drawRect(OC_BG, size = Size(W, H))
    oStatusBar(tm, clock, t, notifSlots = emptyList(), islandAlpha = 0f)
    oChevron(72f, 124f, 38f, OC_TEXT, 0.9f, left = true)
    txt(tm, pv(lang, "Обновление системы", "System update", "Cập nhật hệ thống", "系统更新"), 60f, 146f, 56f, OC_TEXT, FontWeight.Bold)

    val cardY = 222f
    val cardH = 304f
    rrect(OC_CARD, 48f, cardY, 1164f, cardH, 48f)
    val prog = easeOut(pseg(t, 0.08f, 0.40f)) * 0.34f
    // Update icon.
    val iy = cardY + 74f
    drawCircle(OC_BLUE.copy(alpha = 0.16f), radius = 50f, center = Offset(630f, iy))
    if (prog < 0.999f || t < 0.45f) {
        val ang = -90f + 360f * ((t * 1.2f) % 1f)
        drawArc(OC_BLUE, ang, 70f, false, Offset(630f - 50f, iy - 50f), Size(100f, 100f), style = Stroke(7f, cap = StrokeCap.Round))
    }
    drawLine(OC_BLUE, Offset(630f, iy + 20f), Offset(630f, iy - 18f), 8f, StrokeCap.Round)
    drawLine(OC_BLUE, Offset(630f - 18f, iy - 2f), Offset(630f, iy - 20f), 8f, StrokeCap.Round)
    drawLine(OC_BLUE, Offset(630f + 18f, iy - 2f), Offset(630f, iy - 20f), 8f, StrokeCap.Round)

    txtC(tm, pv(lang, "Новая версия", "New version", "Phiên bản mới", "新版本"), 630f, cardY + 136f, 26f, OC_MUTED, maxWidth = 700f)
    txtC(tm, "PD2425_A_15.0.19.5", 630f, cardY + 166f, 40f, OC_TEXT, FontWeight.SemiBold, maxWidth = 1000f)
    // Progress bar.
    val bx = 150f
    val bw = 960f
    val by = cardY + 250f
    rrect(Color(0xFF2C2C2E), bx, by, bw, 12f, 6f)
    rrect(OC_BLUE, bx, by, bw * prog, 12f, 6f)

    // Blocked stamp.
    val stamp = easeOut(pseg(t, 0.44f, 0.64f))
    if (stamp > 0.01f) {
        val s = 0.78f + 0.22f * stamp
        val sy = cardY + 164f
        drawCircle(OC_RED.copy(alpha = 0.16f * stamp), radius = 88f * s, center = Offset(630f, sy))
        drawCircle(OC_RED.copy(alpha = 0.92f * stamp), radius = 68f * s, center = Offset(630f, sy), style = Stroke(11f * s))
        oCross(630f, sy, 52f * s, OC_RED, stroke = 12f * s, alpha = stamp)
    }
    // Auto-update row.
    rrect(OC_CARD, 48f, cardY + 320f, 1164f, 84f, 36f)
    txt(tm, pv(lang, "Автообновление", "Auto update", "Tự động cập nhật", "自动更新"), 96f, cardY + 344f, 33f, OC_TEXT, FontWeight.Medium)
    oSwitch(1084f, cardY + 362f, false, 0f)

    val chipA = pseg(t, 0.62f, 0.78f)
    oPillChip(tm, pv(lang, "Обновление заблокировано", "Update blocked", "Đã chặn cập nhật", "更新已拦截"), 630f, H - 30f, Color(0xFF2A1B1C), OC_RED, chipA * 0.98f, cross = true)
}

private fun DrawScope.sceneOAiHistory(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.72f, topShade = 0.34f)
    oStatusBar(tm, clock, t, notifSlots = emptyList(), islandAlpha = 0f)

    // Notification Center header: clock on left, top-right AI button remapped to History / Settings / App.
    txt(tm, clock, 68f, 114f, 64f, OC_TEXT, FontWeight.SemiBold, shadow = true)
    txt(tm, pv(lang, "Центр уведомлений", "Notification Center", "Trung tâm thông báo", "通知中心"), 68f, 190f, 26f, OC_MUTED, FontWeight.Medium)

    val morph = easeInOut(pseg(t, 0.22f, 0.44f))
    val bx = 1134f
    val by = 156f
    val pulse = 0.5f + 0.5f * pwave(t, 2f)
    drawCircle(OC_TEAL.copy(alpha = 0.22f * morph * pulse), radius = 64f, center = Offset(bx, by))
    drawCircle(if (morph > 0.5f) Color(0xFF233245) else Color(0xFF2B2834), radius = 48f, center = Offset(bx, by))
    drawCircle(if (morph > 0.5f) OC_TEAL else Color(0xFF9B7BFF), radius = 48f, center = Offset(bx, by), style = Stroke(3.5f))
    if (morph < 0.5f) {
        oAiIcon(bx, by, 54f, 1f - morph * 2f)
    } else {
        val hiA = (morph - 0.5f) * 2f
        drawArc(OC_TEAL, -40f, 280f, false, Offset(bx - 21f, by - 21f), Size(42f, 42f), style = Stroke(5.5f, cap = StrokeCap.Round), alpha = hiA)
        drawLine(OC_TEAL, Offset(bx, by), Offset(bx, by - 12f), 5f, StrokeCap.Round, alpha = hiA)
        drawLine(OC_TEAL, Offset(bx, by), Offset(bx + 10f, by + 6f), 5f, StrokeCap.Round, alpha = hiA)
    }

    // Callout arrow showing the remapped top-right button action.
    val open = easeOut(pseg(t, 0.48f, 0.68f))
    val cardY = 256f + (1f - open) * 28f
    rrect(Color.Black.copy(alpha = 0.28f), 68f, cardY + 8f, 1124f, 268f, 46f)
    rrect(Color(0xFF1F2128), 64f, cardY, 1124f, 268f, 46f, 0.96f)
    rstroke(if (open > 0.3f) OC_TEAL.copy(alpha = 0.45f) else Color(0x22FFFFFF), 64f, cardY, 1124f, 268f, 46f, 2f)
    txt(
        tm,
        if (open > 0.3f) {
            pv(lang, "История уведомлений", "Notification history", "Lịch sử thông báo", "通知历史记录")
        } else {
            pv(lang, "Уведомления", "Notifications", "Thông báo", "通知")
        },
        106f,
        cardY + 26f,
        32f,
        if (open > 0.3f) OC_TEAL else OC_TEXT,
        FontWeight.SemiBold,
        maxWidth = 820f,
    )
    listOf(
        Pair(AppSlot.Messages, pv(lang, "Новое сообщение · 2 мин назад", "New message · 2m ago", "Tin nhắn mới · 2 phút trước", "新消息 · 2分钟前")),
        Pair(AppSlot.Settings, pv(lang, "Настройки / выбранное приложение", "Settings / custom app shortcut", "Cài đặt / ứng dụng tùy chọn", "设置 / 自定义应用快捷方式")),
    ).forEachIndexed { idx, (slot, line) ->
        val ry = cardY + 88f + idx * 82f
        rrect(Color(0xFF2A2D36), 102f, ry, 1048f, 68f, 24f, 0.92f)
        pIcon(tm, slot, 146f, ry + 34f, 44f)
        txt(tm, line, 190f, ry + 18f, 27f, OC_TEXT, FontWeight.Medium, maxWidth = 900f)
    }

    val chipA = pseg(t, 0.56f, 0.72f)
    oPillChip(tm, pv(lang, "Кнопка AI → История / Настройки / Приложение", "AI button → History / Settings / App", "Nút AI → Lịch sử / Cài đặt / Ứng dụng", "AI 按钮 → 通知历史 / 设置 / 应用"), 630f, H - 46f, Color(0xFF222226), OC_GREEN, chipA * 0.96f, check = true)
}

private fun DrawScope.sceneOWifiFlow(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    // Notification Center bottom footer displaying Wi-Fi & Mobile data usage (Today / Month).
    oWallpaper(W, H, dim = 0.74f, topShade = 0.34f)
    oStatusBar(tm, clock, t, notifSlots = emptyList(), islandAlpha = 0f)
    txt(tm, clock, 68f, 108f, 58f, OC_TEXT, FontWeight.SemiBold, shadow = true)

    // Two sample notifications inside the Notification Center.
    listOf(
        Pair(AppSlot.Messages, pv(lang, "Привет! Как дела?", "Hey! How are you?", "Chào bạn! Khỏe không?", "嗨！最近怎么样？")),
        Pair(AppSlot.Weather, pv(lang, "Без осадков сегодня", "Clear sky today", "Trời quang hôm nay", "今天晴朗无雨")),
    ).forEachIndexed { i, (slot, msg) ->
        val ny = 192f + i * 114f
        rrect(Color(0xFF23252C), 64f, ny, 1132f, 96f, 34f, 0.92f)
        pIcon(tm, slot, 118f, ny + 48f, 54f)
        txt(tm, OriginPreviewAssets.label(slot), 166f, ny + 18f, 28f, OC_TEXT, FontWeight.SemiBold, maxWidth = 700f)
        txt(tm, msg, 166f, ny + 54f, 24f, OC_MUTED, FontWeight.Normal, maxWidth = 860f)
    }

    // Highlighted Notification Center footer showing Wi-Fi + 5G usage.
    val showBoth = t >= 0.48f
    val fy = H - 220f
    val glow = 0.55f + 0.45f * pwave(t, 2f)
    rrect(Color.Black.copy(alpha = 0.28f), 68f, fy + 8f, 1124f, 112f, 38f)
    rrect(Color(0xFF1D2430), 64f, fy, 1124f, 112f, 38f, 0.98f)
    rstroke(OC_TEAL.copy(alpha = 0.45f + 0.35f * glow), 64f, fy, 1124f, 112f, 38f, 3f)
    oWifiArc(124f, fy + 68f, 30f, OC_TEAL)
    val usageLine = if (!showBoth) {
        pv(lang, "Wi-Fi сегодня: 1,42 ГБ · Месяц: 38,6 ГБ", "Wi-Fi today: 1.42 GB · Month: 38.6 GB", "Wi-Fi hôm nay: 1,42 GB · Tháng này: 38,6 GB", "今日 Wi-Fi：1.42 GB · 本月：38.6 GB")
    } else {
        pv(lang, "Wi-Fi: 1,42 ГБ  |  5G: 486 МБ", "Wi-Fi: 1.42 GB  |  5G: 486 MB", "Wi-Fi: 1,42 GB  |  5G: 486 MB", "Wi-Fi：1.42 GB  |  5G：486 MB")
    }
    txt(tm, usageLine, 178f, fy + 24f, 31f, OC_TEXT, FontWeight.SemiBold, maxWidth = 960f)
    txt(tm, pv(lang, "Нижняя панель Центра уведомлений", "Notification Center bottom footer", "Khu vực dưới cùng Trung tâm thông báo", "通知中心底部区域"), 178f, fy + 66f, 23f, OC_TEAL, FontWeight.Medium, maxWidth = 960f)

    oPillChip(tm, pv(lang, "Трафик Wi-Fi в Центре уведомлений", "Wi-Fi usage in Notification Center", "Dung lượng Wi-Fi ở Trung tâm thông báo", "通知中心显示 Wi-Fi 流量"), 630f, H - 46f, Color(0xFF222226), OC_GREEN, 0.95f, check = true)
}

private fun DrawScope.sceneODevNotif(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.55f, topShade = 0.4f)
    oStatusBar(tm, clock, t, notifSlots = listOf(AppSlot.Messages))
    txt(tm, clock, 60f, 118f, 70f, OC_TEXT, FontWeight.Light, alpha = 0.9f)

    val leave = easeInOut(pseg(t, 0.46f, 0.68f))
    val a1 = easeOut(pseg(t, 0.04f, 0.2f)) * (1f - leave)
    val cardH = 180f
    val y1 = 206f - leave * 120f
    if (a1 > 0.01f) {
        rrect(Color(0xFF28282C), 48f, y1, 1164f, cardH, 48f, 0.95f * a1)
        rstroke(Color(0x1FFFFFFF), 48f, y1, 1164f, cardH, 48f, 2f, a1)
        pIcon(tm, AppSlot.Settings, 132f, y1 + 90f, 80f, a1)
        txt(tm, pv(lang, "Режим разработчика", "Developer options", "Tùy chọn nhà phát triển", "开发者选项"), 196f, y1 + 32f, 33f, OC_TEXT, FontWeight.SemiBold, a1, maxWidth = 770f)
        txt(tm, pv(lang, "Отладка по USB включена", "USB debugging is on", "Gỡ lỗi USB đang bật", "USB 调试已开启"), 196f, y1 + 80f, 29f, Color(0xFFD1D1D6), alpha = a1, maxWidth = 770f)
        txt(tm, clock, 1160f, y1 + 36f, 26f, OC_MUTED, alpha = a1)
    }
    // Remaining hush notification card below.
    val y2start = 206f + cardH + 16f
    val shift = easeInOut(pseg(t, 0.52f, 0.72f))
    val yy2 = y2start - (leave * 104f) - (cardH + 16f) * shift
    rrect(Color(0xFF28282C), 48f, yy2, 1164f, 164f, 48f, 0.95f)
    rstroke(Color(0x1FFFFFFF), 48f, yy2, 1164f, 164f, 48f, 2f)
    pIcon(tm, AppSlot.Messages, 132f, yy2 + 82f, 78f)
    txt(tm, OriginPreviewAssets.label(AppSlot.Messages), 196f, yy2 + 28f, 33f, OC_TEXT, FontWeight.SemiBold, maxWidth = 700f)
    txt(tm, pv(lang, "Привет! Как дела?", "Hey! How are you?", "Chào bạn! Khỏe không?", "你好！最近怎么样？"), 196f, yy2 + 76f, 29f, Color(0xFFD1D1D6), maxWidth = 800f)
    txt(tm, clock, 1160f, yy2 + 32f, 26f, OC_MUTED)

    val chipA = pseg(t, 0.64f, 0.78f)
    oPillChip(tm, pv(lang, "Уведомление скрыто", "Notification hidden", "Đã ẩn thông báo", "通知已隐藏"), 630f, H - 34f, Color(0xFF222226), OC_GREEN, chipA * 0.96f, check = true)
}

private fun DrawScope.sceneOCircleSearch(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H)
    oStatusBar(tm, clock, t, notifSlots = listOf(AppSlot.Messages))
    val panelP = easeOut(pseg(t, 0.44f, 0.68f)) * (1f - easeIn(pseg(t, 0.88f, 0.98f)))
    oHomeGrid(tm, t, W, H, dim = 0.38f * panelP)
    oDock(tm, H)

    // Finger circle-to-search gesture.
    val sweep = easeInOut(pseg(t, 0.06f, 0.40f))
    val circleA = (1f - pseg(t, 0.52f, 0.72f))
    if (sweep > 0.01f && circleA > 0.01f) {
        val r = 150f
        val cx = 630f
        val cy = 400f
        drawCircle(Color.Black.copy(alpha = 0.22f * circleA), radius = r + 12f, center = Offset(cx, cy), style = Stroke(34f))
        drawArc(Color.White.copy(alpha = 0.95f * circleA), -90f, 360f * sweep, false, Offset(cx - r, cy - r), Size(r * 2f, r * 2f), style = Stroke(22f, cap = StrokeCap.Round))
        drawArc(OC_TEAL.copy(alpha = 0.85f * circleA), -90f, 360f * sweep, false, Offset(cx - r, cy - r), Size(r * 2f, r * 2f), style = Stroke(9f, cap = StrokeCap.Round))
        // Finger position along the circle.
        val ang = (-90f + 360f * sweep) * PI / 180.0
        val fx = cx + (cos(ang) * r).toFloat()
        val fy = cy + (sin(ang) * r).toFloat()
        drawCircle(Color.Black.copy(alpha = 0.25f * circleA), radius = 36f, center = Offset(fx + 2f, fy + 4f))
        drawCircle(Color.White.copy(alpha = 0.95f * circleA), radius = 33f, center = Offset(fx, fy))
        drawCircle(OC_TEAL.copy(alpha = circleA), radius = 22f, center = Offset(fx, fy))
        drawCircle(Color.White.copy(alpha = circleA), radius = 8f, center = Offset(fx, fy))
    }

    // Search panel sliding from the bottom.
    if (panelP > 0.01f) {
        val top = H - 330f * panelP
        rrect(OC_CARD, 0f, top, W, 420f, 56f, 0.98f)
        rrect(Color(0x55FFFFFF), 570f, top + 20f, 120f, 10f, 5f, 0.8f)
        val barX = 52f
        val barY = top + 62f
        rrect(Color(0xFF2C2C2E), barX, barY, 1156f, 100f, 50f)
        // Magnifier.
        drawCircle(OC_MUTED, radius = 17f, center = Offset(112f, barY + 48f), style = Stroke(6f))
        drawLine(OC_MUTED, Offset(124f, barY + 60f), Offset(138f, barY + 74f), 6f, StrokeCap.Round)
        txt(tm, pv(lang, "Поиск на экране", "Search your screen", "Tìm trên màn hình", "搜索屏幕"), 162f, barY + 30f, 36f, OC_MUTED, maxWidth = 760f)
        // Real app result chips.
        val slots = listOf(AppSlot.Messages, AppSlot.Settings, AppSlot.Browser)
        slots.forEachIndexed { i, slot ->
            val rx = 240f + i * 390f
            val ry = barY + 148f
            rrect(Color(0xFF2C2C2E), rx - 150f, ry, 300f, 80f, 40f)
            pIcon(tm, slot, rx - 104f, ry + 40f, 52f)
            txt(tm, OriginPreviewAssets.label(slot), rx - 64f, ry + 22f, 29f, OC_TEXT, FontWeight.Medium, maxWidth = 190f)
        }
        oGestureBar(H - 26f, 0.7f * panelP)
    }
}

private fun DrawScope.oKeyboard(tm: TextMeasurer, lang: String, y: Float, H: Float) {
    rrect(Color(0xFF1D1D20), 0f, y, VW, H - y + 40f, 0f)
    val rows = if (lang == "ru") {
        listOf(
            listOf("й", "ц", "у", "к", "е", "н", "г", "ш", "щ", "з", "х"),
            listOf("ф", "ы", "в", "а", "п", "р", "о", "л", "д", "ж", "э"),
            listOf("я", "ч", "с", "м", "и", "т", "ь", "б", "ю", "ъ"),
        )
    } else {
        listOf(
            listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
            listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
            listOf("z", "x", "c", "v", "b", "n", "m"),
        )
    }
    val top = y + 18f
    val gap = 9f
    val rowH = ((H - top - 10f - 3f * gap) / 4f).coerceAtMost(64f)
    rows.forEachIndexed { r, keys ->
        val totalW = VW - 24f - r * 64f
        val kw = (totalW - gap * (keys.size - 1)) / keys.size
        val startX = 12f + (r * 32f)
        keys.forEachIndexed { i, ch ->
            val kx = startX + i * (kw + gap)
            val ky = top + r * (rowH + gap)
            rrect(Color(0xFF3A3A3D), kx, ky, kw, rowH, 14f)
            txtC(tm, ch, kx + kw / 2f, ky + rowH * 0.14f, 34f, OC_TEXT, FontWeight.Normal)
        }
    }
    val by = top + 3 * (rowH + gap)
    val shiftW = 120f
    val backW = 120f
    rrect(Color(0xFF2C2C2F), 14f, by, shiftW, rowH, 14f)
    txtC(tm, "⇧", 14f + shiftW / 2f, by + rowH * 0.12f, 36f, OC_TEXT)
    rrect(Color(0xFF2C2C2F), 14f + shiftW + gap, by, 200f, rowH, 14f)
    txtC(tm, "123", 14f + shiftW + gap + 100f, by + rowH * 0.16f, 30f, OC_TEXT)
    val spaceX = 14f + shiftW + gap + 200f + gap
    val spaceW = (VW - backW - 14f - gap) - spaceX
    rrect(Color(0xFF3A3A3D), spaceX, by, spaceW, rowH, 14f)
    txtC(tm, pv(lang, "Пробел", "Space", "Dấu cách", "空格"), spaceX + spaceW / 2f, by + rowH * 0.18f, 30f, OC_TEXT)
    rrect(Color(0xFF2C2C2F), VW - backW - 14f, by, backW, rowH, 14f)
    txtC(tm, "⌫", VW - backW / 2f - 14f, by + rowH * 0.12f, 36f, OC_TEXT)
}

private fun DrawScope.sceneOFcmFix(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    val wake = easeOut(pseg(t, 0.04f, 0.26f))
    oWallpaper(W, H, dim = 0.55f * (1f - wake * 0.65f), topShade = 0.3f)
    oStatusBar(tm, "", t, notifSlots = emptyList(), islandAlpha = 0f)
    // Big lock-screen clock.
    val ca = 0.35f + 0.65f * wake
    txtC(tm, clock, 630f, 104f, 138f, OC_TEXT, FontWeight.Light, ca, shadow = false)
    txtC(tm, pv(lang, "Понедельник, 22 декабря", "Monday, December 22", "Thứ Hai, 22 tháng 12", "12月22日 星期一"), 630f, 270f, 31f, OC_TEXT.copy(alpha = 0.85f), FontWeight.Medium, ca)

    // Delayed push arriving.
    val enter = easeOut(pseg(t, 0.30f, 0.48f))
    val y = 342f + (1f - enter) * 150f
    val a = pseg(t, 0.30f, 0.42f)
    if (a > 0.01f) {
        oHeadsUp(
            tm, t, AppSlot.Messages, OriginPreviewAssets.label(AppSlot.Messages),
            pv(lang, "Новое сообщение · Привет! Как дела?", "New message · Hey! How are you?", "Tin nhắn mới · Chào bạn! Khỏe không?", "新消息 · 你好！最近怎么样？"),
            clock, y = y, h = 178f, alpha = a,
        )
    }
    val chipA = pseg(t, 0.54f, 0.7f)
    oPillChip(tm, pv(lang, "Push доставлен после пробуждения", "Push delivered after wake", "Đã nhận push sau khi đánh thức", "唤醒后已收到推送"), 630f, H - 34f, Color(0xFF222226), OC_GREEN, chipA * 0.96f, check = true)
}

private fun DrawScope.sceneOClipboard(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    drawRect(OC_BG, size = Size(W, H))
    oStatusBar(tm, clock, t, notifSlots = emptyList(), islandAlpha = 0f)
    // Chat header.
    oChevron(48f, 150f, 34f, OC_BLUE, 0.95f, left = true)
    drawCircle(Brush.linearGradient(listOf(Color(0xFF56CCF2), Color(0xFF2F80ED)), start = Offset(190f, 114f), end = Offset(260f, 184f)), radius = 32f, center = Offset(148f, 150f))
    txt(tm, OriginPreviewAssets.label(AppSlot.Messages), 194f, 130f, 38f, OC_TEXT, FontWeight.SemiBold)
    drawRect(OC_LINE, Offset(0f, 206f), Size(W, 2f))

    val kbTop = H - 236f
    // Conversation.
    val inY = 216f
    rrect(Color(0xFF2C2C2E), 56f, inY, 470f, 62f, 30f)
    txt(tm, pv(lang, "Скинь ссылку, пожалуйста", "Send me the link please", "Gửi mình link nhé", "请发一下链接"), 84f, inY + 14f, 28f, OC_TEXT, maxWidth = 420f)
    val outY = inY + 72f
    rrect(OC_BLUE, 690f, outY, 510f, 62f, 30f)
    txt(tm, pv(lang, "Сейчас отправлю", "Sending it now", "Gửi ngay đây", "这就发"), 718f, outY + 14f, 28f, Color.White, maxWidth = 456f)

    // Input bar.
    val pasteP = easeInOut(pseg(t, 0.46f, 0.62f))
    val inputY = kbTop - 96f
    rrect(Color(0xFF1C1C1E), 40f, inputY, 1060f, 78f, 39f)
    val pasted = pasteP > 0.55f
    txt(tm, pv(lang, "https://example.com", "https://example.com", "https://example.com", "https://example.com"), 82f, inputY + 19f, 31f, if (pasted) OC_TEXT else OC_MUTED, FontWeight.Normal, if (pasted) 1f else 0.65f, maxWidth = 900f)
    val sendA = 0.35f + 0.65f * pasteP
    drawCircle(OC_BLUE.copy(alpha = sendA), radius = 30f, center = Offset(1050f, inputY + 39f))
    drawLine(Color.White, Offset(1050f, inputY + 54f), Offset(1050f, inputY + 24f), 6f, StrokeCap.Round)
    drawLine(Color.White, Offset(1038f, inputY + 36f), Offset(1050f, inputY + 23f), 6f, StrokeCap.Round)
    drawLine(Color.White, Offset(1062f, inputY + 36f), Offset(1050f, inputY + 23f), 6f, StrokeCap.Round)

    // Keyboard.
    oKeyboard(tm, lang, kbTop, H)

    // Clipboard suggestion pill floating above the keyboard.
    val pop = easeOut(pseg(t, 0.08f, 0.26f)) * (1f - easeInOut(pseg(t, 0.62f, 0.76f)))
    if (pop > 0.01f) {
        val py = inputY - 172f + (1f - pop) * 40f
        rrect(Color.Black.copy(alpha = 0.3f * pop), 56f, py + 8f, 1148f, 116f, 44f, pop)
        rrect(Color(0xFF2A2A2E), 56f, py, 1148f, 116f, 44f, 0.98f * pop)
        rstroke(Color(0x26FFFFFF), 56f, py, 1148f, 116f, 44f, 2f, pop)
        drawCircle(OC_BLUE.copy(alpha = 0.2f * pop), radius = 34f, center = Offset(118f, py + 58f))
        // clipboard glyph
        rrect(OC_BLUE.copy(alpha = pop), 104f, py + 44f, 28f, 34f, 6f)
        drawRect(OC_BLUE.copy(alpha = pop), Offset(110f, py + 54f), Size(16f, 3f))
        drawRect(OC_BLUE.copy(alpha = pop), Offset(110f, py + 63f), Size(12f, 3f))
        txt(tm, pv(lang, "https://example.com", "https://example.com", "https://example.com", "https://example.com"), 170f, py + 26f, 32f, OC_TEXT, FontWeight.Medium, pop, maxWidth = 600f)
        txt(tm, pv(lang, "Буфер обмена", "Clipboard", "Bộ nhớ tạm", "剪贴板"), 170f, py + 66f, 25f, OC_MUTED, alpha = pop)
        // Paste button.
        val btnA = 1f - pseg(t, 0.36f, 0.46f)
        rrect(OC_BLUE.copy(alpha = 0.95f * pop * btnA), 880f, py + 26f, 288f, 64f, 32f, pop)
        txtC(tm, pv(lang, "Вставить", "Paste", "Dán", "粘贴"), 1024f, py + 40f, 30f, Color.White, FontWeight.SemiBold, pop * btnA)
        // Tap ripple.
        val tap = pseg(t, 0.34f, 0.42f)
        if (tap > 0f && tap < 1f) {
            drawCircle(Color.White.copy(alpha = (1f - tap) * 0.5f), radius = 30f + 60f * tap, center = Offset(1024f, py + 58f), style = Stroke(5f))
        }
    }
}

private fun DrawScope.sceneOLauncherUnlock(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H)
    oStatusBar(tm, clock, t, notifSlots = listOf(AppSlot.Messages))
    oHomeGrid(tm, t, W, H, dim = 0.42f)
    oDock(tm, H, iconAlpha = 0.7f)

    val sheetIn = easeOut(pseg(t, 0.04f, 0.26f))
    val sheetOut = easeIn(pseg(t, 0.74f, 0.9f))
    val p = sheetIn * (1f - sheetOut)
    val pick = easeInOut(pseg(t, 0.38f, 0.52f))
    if (p > 0.01f) {
        val top = H - 420f * p
        rrect(Color.Black.copy(alpha = 0.4f * p), 0f, 0f, W, H)
        rrect(OC_CARD, 0f, top, W, 480f, 56f, 0.99f)
        rrect(Color(0x55FFFFFF), 570f, top + 20f, 120f, 10f, 5f)
        txt(tm, pv(lang, "Приложение главного экрана", "Home app", "Ứng dụng màn hình chính", "主屏幕应用"), 60f, top + 62f, 44f, OC_TEXT, FontWeight.Bold, maxWidth = 1100f)
        val rows = listOf(
            Triple(AppSlot.Launcher, "OriginOS", pv(lang, "Системный", "System", "Hệ thống", "系统")),
            Triple(AppSlot.Activity, OriginPreviewAssets.label(AppSlot.Activity), pv(lang, "Сторонний лаунчер", "Third-party launcher", "Trình khởi chạy bên thứ ba", "第三方启动器")),
        )
        rows.forEachIndexed { i, (slot, title, sub) ->
            val y = top + 150f + i * 122f
            rrect(Color(0xFF26262A), 44f, y, 1172f, 108f, 36f)
            pIcon(tm, slot, 112f, y + 54f, 68f)
            txt(tm, title, 172f, y + 18f, 35f, OC_TEXT, FontWeight.Medium, maxWidth = 600f)
            txt(tm, sub, 172f, y + 60f, 26f, OC_MUTED, maxWidth = 600f)
            val selected = if (i == 1) pick else 1f - pick
            drawCircle(Color(0xFF48484A), radius = 25f, center = Offset(1136f, y + 54f), style = Stroke(4f))
            if (selected > 0.01f) {
                drawCircle(OC_BLUE, radius = 25f * selected, center = Offset(1136f, y + 54f))
                oCheck(1136f, y + 54f, 26f * selected, Color.White, stroke = 6f, alpha = selected)
            }
        }
        // Tap ripple on the second row.
        val tap = pseg(t, 0.32f, 0.42f)
        if (tap > 0f && tap < 1f) {
            drawCircle(Color.White.copy(alpha = (1f - tap) * 0.28f), radius = 40f + 80f * tap, center = Offset(1136f, top + 150f + 122f + 54f), style = Stroke(5f))
        }
    }
    val doneA = pseg(t, 0.86f, 0.96f)
    if (doneA > 0.01f) {
        oPillChip(tm, pv(lang, "Сторонний лаунчер выбран", "Third-party launcher selected", "Đã chọn trình khởi chạy bên thứ ba", "已选择第三方启动器"), 630f, H - 70f, Color(0xFF222226), OC_GREEN, doneA * 0.96f, check = true)
    }
}

private fun DrawScope.sceneODomesticPrompts(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.55f)
    oStatusBar(tm, clock, t, notifSlots = emptyList())
    oHomeGrid(tm, t, W, H, dim = 0.34f, startY = 390f, rowStep = 122f, iconSize = 86f, showLabels = false)

    val switched = easeInOut(pseg(t, 0.38f, 0.56f))
    // Left card: V-Appstore CN redirect blocked.
    val cardY = 166f
    rrect(Color(0xFF241B1E), 60f, cardY, 520f, 290f, 44f, 0.96f)
    rstroke(OC_RED.copy(alpha = 0.45f), 60f, cardY, 520f, 290f, 44f, 2.5f)
    pIcon(tm, AppSlot.Store, 134f, cardY + 74f, 68f, 0.65f)
    txt(tm, "V-Appstore (CN)", 192f, cardY + 46f, 32f, OC_TEXT, FontWeight.SemiBold, 0.7f, maxWidth = 360f)
    txt(tm, pv(lang, "Перенаправление", "Store redirect", "Chuyển hướng CN", "跳转应用商店"), 192f, cardY + 90f, 24f, OC_RED, FontWeight.Medium, maxWidth = 360f)
    drawCircle(OC_RED.copy(alpha = 0.18f), radius = 44f, center = Offset(320f, cardY + 206f))
    oCross(320f, cardY + 206f, 38f, OC_RED, stroke = 8f)

    // Arrow from blocked V-Appstore to Google Play.
    val arrowA = 0.4f + 0.6f * switched
    drawLine(OC_GREEN.copy(alpha = arrowA), Offset(594f, cardY + 145f), Offset(666f, cardY + 145f), 7f, StrokeCap.Round)
    drawLine(OC_GREEN.copy(alpha = arrowA), Offset(646f, cardY + 125f), Offset(666f, cardY + 145f), 7f, StrokeCap.Round)
    drawLine(OC_GREEN.copy(alpha = arrowA), Offset(646f, cardY + 165f), Offset(666f, cardY + 145f), 7f, StrokeCap.Round)

    // Right card: Google Play opens directly without CN install verification prompt.
    rrect(Color(0xFF1A2622), 680f, cardY, 520f, 290f, 44f, 0.96f)
    rstroke(OC_GREEN.copy(alpha = 0.35f + 0.5f * switched), 680f, cardY, 520f, 290f, 44f, 3f)
    pIcon(tm, AppSlot.Gms, 754f, cardY + 74f, 68f)
    txt(tm, "Google Play", 812f, cardY + 46f, 34f, OC_TEXT, FontWeight.Bold, maxWidth = 360f)
    txt(tm, pv(lang, "Прямое открытие", "Opens directly", "Mở trực tiếp", "直接打开"), 812f, cardY + 90f, 24f, OC_GREEN, FontWeight.Medium, maxWidth = 360f)
    rrect(OC_GREEN.copy(alpha = 0.22f + 0.2f * switched), 744f, cardY + 174f, 392f, 68f, 34f)
    txtC(tm, pv(lang, "Установить", "Install", "Cài đặt", "安装"), 940f, cardY + 190f, 30f, OC_GREEN, FontWeight.Bold)

    oPillChip(tm, pv(lang, "Без V-Appstore и CN-запросов", "No V-Appstore redirects or CN prompts", "Chặn V-Appstore & cảnh báo CN", "拦截应用商店跳转与弹窗"), 630f, H - 52f, Color(0xFF222226), OC_GREEN, pseg(t, 0.45f, 0.62f) * 0.96f, check = true)
}

private fun DrawScope.sceneOCallBanner(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H)
    oStatusBar(tm, clock, t, notifSlots = listOf(AppSlot.Messages))
    oHomeGrid(tm, t, W, H, dim = 0.5f)
    oDock(tm, H, iconAlpha = 0.55f)

    val enter = easeOut(pseg(t, 0.04f, 0.24f))
    val y = 150f - (1f - enter) * 200f
    val a = enter
    // Compact call banner.
    rrect(Color.Black.copy(alpha = 0.22f * a), 62f, y + 10f, 1136f, 190f, 66f, a)
    rrect(Color(0xFF28282C), 62f, y, 1136f, 190f, 66f, 0.96f * a)
    rstroke(Color(0x1FFFFFFF), 62f, y, 1136f, 190f, 66f, 2f, a)
    // Caller avatar.
    val caller = pv(lang, "Алексей", "Alex", "Minh", "联系人")
    val initial = caller.firstOrNull()?.uppercase() ?: "M"
    drawCircle(Brush.linearGradient(listOf(Color(0xFF5B8CFF), Color(0xFF9B5BFF)), start = Offset(100f, y + 46f), end = Offset(196f, y + 142f)), radius = 50f, center = Offset(148f, y + 95f), alpha = a)
    txtC(tm, initial, 148f, y + 62f, 48f, Color.White, FontWeight.SemiBold, a)
    txt(tm, caller, 226f, y + 42f, 38f, OC_TEXT, FontWeight.SemiBold, a, maxWidth = 420f)
    txt(tm, pv(lang, "Входящий вызов", "Incoming call", "Cuộc gọi đến", "来电"), 226f, y + 96f, 31f, Color(0xFFD1D1D6), alpha = a)
    // Answer / decline round buttons.
    val pulse = 0.5f + 0.5f * pwave(t, 2f)
    drawCircle(OC_GREEN.copy(alpha = 0.20f * pulse * a), radius = 58f, center = Offset(958f, y + 95f))
    drawCircle(OC_GREEN, radius = 44f, center = Offset(958f, y + 95f), alpha = a)
    // phone glyph (answer)
    val pp = Path().apply {
        moveTo(938f, y + 82f)
        cubicTo(942f, y + 96f, 956f, y + 110f, 970f, y + 114f)
        lineTo(978f, y + 104f)
        cubicTo(972f, y + 100f, 964f, y + 96f, 960f, y + 90f)
        lineTo(948f, y + 100f)
        cubicTo(940f, y + 92f, 934f, y + 84f, 930f, y + 78f)
        close()
    }
    drawPath(pp, Color.White, alpha = a)
    drawCircle(OC_RED, radius = 44f, center = Offset(1080f, y + 95f), alpha = a)
    drawLine(Color.White.copy(alpha = a), Offset(1064f, y + 79f), Offset(1096f, y + 111f), 8f, StrokeCap.Round)
    drawLine(Color.White.copy(alpha = a), Offset(1096f, y + 79f), Offset(1064f, y + 111f), 8f, StrokeCap.Round)

    oPillChip(tm, pv(lang, "Компактный баннер вызова", "Compact call banner", "Banner cuộc gọi gọn nhẹ", "紧凑来电横幅"), 630f, H - 76f, Color(0xFF222226), OC_GREEN, pseg(t, 0.4f, 0.58f) * 0.95f, check = true)
}

private fun DrawScope.sceneOWorkbench(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.55f)
    oStatusBar(tm, clock, t, notifSlots = emptyList())
    // Main app window.
    val mx = 44f
    val my = 142f
    val mw = 760f
    val mh = H - 242f
    rrect(Color(0xFF141418), mx, my, mw, mh, 44f)
    rstroke(Color(0x1FFFFFFF), mx, my, mw, mh, 44f, 2f)
    pIcon(tm, AppSlot.Browser, mx + 54f, my + 48f, 44f)
    txt(tm, OriginPreviewAssets.label(AppSlot.Browser), mx + 90f, my + 32f, 28f, OC_TEXT, FontWeight.Medium, maxWidth = 380f)
    rrect(Color(0xFF26262A), mx + 30f, my + 86f, mw - 60f, 54f, 27f)
    drawCircle(OC_MUTED, radius = 10f, center = Offset(mx + 66f, my + 113f), style = Stroke(4f))
    txt(tm, "vivo.com", mx + 92f, my + 98f, 25f, OC_MUTED)
    oWallThumb(mx + 30f, my + 160f, mw - 60f, 150f, 30f)
    txt(tm, pv(lang, "Главная страница", "Home page", "Trang chủ", "主页"), mx + 34f, my + 324f, 31f, OC_TEXT, FontWeight.SemiBold, maxWidth = 600f)
    for (i in 0 until 2) {
        rrect(Color(0xFF2C2C2E), mx + 34f, my + 368f + i * 30f, (mw - 68f) * (0.82f - i * 0.22f), 18f, 9f)
    }

    // Workbench side panel sliding from the right.
    val panel = easeOut(pseg(t, 0.10f, 0.36f))
    val px = 838f + (1f - panel) * 440f
    val py = 142f
    val pw = 400f
    val ph = H - 242f
    rrect(Color.Black.copy(alpha = 0.28f * panel), px + 8f, py + 12f, pw, ph, 44f, panel)
    rrect(Color(0xFF222227), px, py, pw, ph, 44f, 0.97f * panel)
    rstroke(Color(0x22FFFFFF), px, py, pw, ph, 44f, 2f, panel)
    rrect(Color(0x55FFFFFF), px + pw / 2f - 44f, py + 16f, 88f, 8f, 4f, panel)
    txtC(tm, "Atomic Workbench", px + pw / 2f, py + 36f, 26f, OC_MUTED, FontWeight.SemiBold, panel, maxWidth = 360f)
    val slots = listOf(AppSlot.Messages, AppSlot.Settings, AppSlot.Gallery)
    slots.forEachIndexed { i, slot ->
        val iy = py + 88f + i * 86f
        rrect(Color(0xFF2E2E33), px + 38f, iy, pw - 76f, 72f, 26f, panel)
        pIcon(tm, slot, px + 90f, iy + 36f, 50f, panel)
        txt(tm, OriginPreviewAssets.label(slot), px + 136f, iy + 20f, 27f, OC_TEXT, FontWeight.Medium, panel, maxWidth = 230f)
    }
    // side handle tab
    rrect(OC_TEAL.copy(alpha = 0.85f * panel), px + pw - 8f, py + ph / 2f - 48f, 14f, 96f, 7f, panel)
    val chipA = pseg(t, 0.42f, 0.58f)
    oPillChip(tm, pv(lang, "Боковое окно открыто", "Side panel opened", "Đã mở bảng bên", "侧边窗口已打开"), 440f, H - 34f, Color(0xFF222226), OC_GREEN, chipA * 0.95f, check = true)
}

private fun DrawScope.sceneOPowerMenu(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.55f)
    oStatusBar(tm, clock, t, notifSlots = emptyList())
    oHomeGrid(tm, t, W, H, dim = 0.25f)
    val enter = easeOut(pseg(t, 0.04f, 0.26f))
    val sheetH = 390f
    val top = H - sheetH * enter + 10f
    rrect(Color.Black.copy(alpha = 0.35f * enter), 0f, 0f, W, H)
    rrect(Color(0xFF1C1C1E), 0f, top, W, sheetH + 120f, 56f, 0.985f * enter.coerceAtLeast(0.2f))
    rrect(Color(0x55FFFFFF), 570f, top + 18f, 120f, 10f, 5f, 0.8f * enter)
    txt(tm, pv(lang, "Питание", "Power", "Nguồn", "电源"), 60f, top + 44f, 40f, OC_TEXT, FontWeight.Bold, enter)

    val rows = listOf(
        Triple(OC_ORANGE, pv(lang, "Выключить", "Power off", "Tắt nguồn", "关机"), 0),
        Triple(OC_RED, pv(lang, "Перезагрузка", "Reboot", "Khởi động lại", "重启"), 1),
        Triple(OC_MUTED, pv(lang, "Экстренный режим", "Emergency", "Chế độ khẩn cấp", "紧急模式"), 2),
    )
    val tapReboot = 0.40f
    val shield = easeOut(pseg(t, 0.46f, 0.64f))
    rows.forEachIndexed { i, (color, title, _) ->
        val y = top + 94f + i * 76f
        val pressed = i == 1 && t in tapReboot..(tapReboot + 0.16f)
        rrect(if (pressed) Color(0xFF2E2E33) else Color(0xFF26262A), 44f, y, 1172f, 68f, 30f, enter)
        val cy = y + 34f
        drawCircle(color.copy(alpha = if (i == 1 && shield > 0.01f) 0.25f else 1f), radius = 23f, center = Offset(112f, cy), alpha = enter)
        if (i == 0) {
            drawCircle(Color.White, radius = 12f, center = Offset(112f, cy), style = Stroke(4.5f), alpha = enter)
            drawLine(Color.White, Offset(112f, cy - 17f), Offset(112f, cy), 4.5f, StrokeCap.Round, alpha = enter)
        } else if (i == 1) {
            drawArc(Color.White, -60f, 280f, false, Offset(112f - 13f, cy - 13f), Size(26f, 26f), style = Stroke(4.5f, cap = StrokeCap.Round), alpha = enter)
            drawLine(Color.White, Offset(112f + 9f, cy - 14f), Offset(112f + 15f, cy - 9f), 4.5f, StrokeCap.Round, alpha = enter)
            drawLine(Color.White, Offset(112f + 9f, cy - 14f), Offset(112f + 5f, cy - 5f), 4.5f, StrokeCap.Round, alpha = enter)
        } else {
            drawLine(Color.White, Offset(112f, cy - 12f), Offset(112f, cy + 10f), 5f, StrokeCap.Round, alpha = enter)
            drawCircle(Color.White, radius = 3.5f, center = Offset(112f, cy + 17f), alpha = enter)
        }
        txt(tm, title, 162f, y + 20f, 32f, OC_TEXT, FontWeight.Medium, enter, maxWidth = 600f)
        if (i == 1 && shield > 0.01f) {
            oWarningShield(tm, 1140f, cy, 46f * (0.7f + 0.3f * shield), OC_GREEN, shield)
        }
    }
    if (shield > 0.01f) {
        oPillChip(tm, pv(lang, "Тихая перезагрузка заблокирована", "Silent reboot blocked", "Đã chặn khởi động lại ngầm", "已阻止静默重启"), 630f, H - 34f, Color(0xFF1B2A1E), OC_GREEN, shield, check = true)
    }
}

private fun DrawScope.sceneOFreeform(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H)
    oStatusBar(tm, clock, t, notifSlots = listOf(AppSlot.Messages))
    oHomeGrid(tm, t, W, H, dim = 0.5f)
    val drift = sin(t * 2.0 * PI).toFloat() * 6f
    val resizing = easeInOut(pseg(t, 0.30f, 0.72f))

    // Window A: browser.
    val ax = 56f
    val ay = 150f + drift
    val aw = 580f
    val ah = 300f
    rrect(Color.Black.copy(alpha = 0.35f), ax + 8f, ay + 14f, aw, ah, 40f)
    rrect(Color(0xFF1C1C1E), ax, ay, aw, ah, 40f)
    rstroke(Color(0x22FFFFFF), ax, ay, aw, ah, 40f, 2f)
    rrect(Color(0x55FFFFFF), ax + aw / 2f - 34f, ay + 14f, 68f, 8f, 4f)
    pIcon(tm, AppSlot.Browser, ax + 44f, ay + 66f, 44f)
    txt(tm, OriginPreviewAssets.label(AppSlot.Browser), ax + 78f, ay + 50f, 28f, OC_TEXT, FontWeight.Medium, maxWidth = 420f)
    oWallThumb(ax + 24f, ay + 104f, aw - 48f, 134f, 24f)
    txt(tm, pv(lang, "Свободное окно", "Floating window", "Cửa sổ nổi", "悬浮窗"), ax + 28f, ay + 248f, 27f, OC_MUTED, maxWidth = 500f)
    drawCircle(OC_TEAL, radius = 11f, center = Offset(ax + aw - 28f, ay + ah - 28f))
    drawCircle(Color.White, radius = 4f, center = Offset(ax + aw - 28f, ay + ah - 28f))

    // Window B: messages, resizable from bottom-right corner.
    val bx = 610f
    val by = 286f - drift
    val bw = 580f + 24f * resizing
    val bh = 250f + 26f * resizing
    rrect(Color.Black.copy(alpha = 0.35f), bx + 8f, by + 14f, bw, bh, 40f)
    rrect(Color(0xFF1C1C1E), bx, by, bw, bh, 40f)
    rstroke(Color(0x22FFFFFF), bx, by, bw, bh, 40f, 2f)
    rrect(Color(0x55FFFFFF), bx + bw / 2f - 34f, by + 14f, 68f, 8f, 4f)
    pIcon(tm, AppSlot.Messages, bx + 46f, by + 68f, 46f)
    txt(tm, OriginPreviewAssets.label(AppSlot.Messages), bx + 82f, by + 52f, 28f, OC_TEXT, FontWeight.Medium, maxWidth = 380f)
    rrect(Color(0xFF2C2C2E), bx + 26f, by + 110f, 300f, 62f, 26f)
    txt(tm, pv(lang, "Привет! Как дела?", "Hey! How are you?", "Chào bạn! Khỏe không?", "你好！最近怎么样？"), bx + 48f, by + 126f, 26f, OC_TEXT, maxWidth = 260f)
    rrect(OC_BLUE, bx + bw - 286f, by + 190f, 260f, 58f, 26f)
    txt(tm, pv(lang, "Отлично!", "Great!", "Tuyệt!", "很好！"), bx + bw - 262f, by + 204f, 26f, Color.White, maxWidth = 220f)
    // resize corner
    val hx = bx + bw - 28f
    val hy = by + bh - 28f
    drawArc(OC_BLUE, 0f, 90f, false, Offset(hx - 30f, hy - 30f), Size(60f, 60f), style = Stroke(6f, cap = StrokeCap.Round))
    drawCircle(Color.White, radius = 13f, center = Offset(hx, hy))
    drawCircle(OC_BLUE, radius = 8f, center = Offset(hx, hy))

    oPillChip(tm, pv(lang, "Два приложения одновременно", "Two apps at once", "Hai ứng dụng cùng lúc", "同时运行两个应用"), 630f, H - 40f, Color(0xFF222226), OC_GREEN, pseg(t, 0.5f, 0.66f) * 0.95f, check = true)
}

private fun DrawScope.sceneOPrivacy(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.62f)
    oStatusBar(tm, clock, t, notifSlots = emptyList(), islandAlpha = 0f)

    val off = easeInOut(pseg(t, 0.28f, 0.52f))
    val py = 122f
    rrect(Color.Black.copy(alpha = 0.25f), 50f, py + 10f, 1160f, 434f, 52f)
    rrect(Color(0xFF1C1C1E), 50f, py, 1160f, 434f, 52f, 0.98f)
    rstroke(Color(0x1FFFFFFF), 50f, py, 1160f, 434f, 52f, 2f)
    txt(tm, pv(lang, "Телеметрия Vivo (CN)", "Vivo Telemetry Services", "Dịch vụ thu thập dữ liệu Vivo", "vivo 后台遥测服务"), 96f, py + 36f, 38f, OC_TEXT, FontWeight.Bold, maxWidth = 960f)
    drawRect(OC_LINE, Offset(96f, py + 98f), Size(1068f, 2f))

    val rows = listOf(
        Triple("VCode Analytics", pv(lang, "Сбор статистики использования", "Usage telemetry uploader", "Gửi dữ liệu sử dụng ngầm", "后台使用数据上报"), 0),
        Triple("BBK LogSystem", pv(lang, "Фоновые отчёты диагностики", "Background diagnostic logs", "Nhật ký chẩn đoán chạy ngầm", "后台诊断日志服务"), 1),
        Triple("DataCollect", pv(lang, "Облачная аналитика", "Cloud analytics daemon", "Thu thập dữ liệu đám mây", "云端数据收集服务"), 2),
    )
    rows.forEachIndexed { idx, (name, sub, _) ->
        val ry = py + 124f + idx * 96f
        val rowOff = easeInOut(pseg(t, 0.22f + idx * 0.08f, 0.44f + idx * 0.08f))
        drawCircle(if (rowOff > 0.5f) OC_GREEN.copy(alpha = 0.16f) else OC_ORANGE.copy(alpha = 0.16f), radius = 32f, center = Offset(128f, ry + 34f))
        drawCircle(if (rowOff > 0.5f) OC_GREEN else OC_ORANGE, radius = 12f, center = Offset(128f, ry + 34f))
        txt(tm, name, 184f, ry + 6f, 32f, OC_TEXT, FontWeight.SemiBold, maxWidth = 720f)
        txt(
            tm,
            if (rowOff > 0.5f) pv(lang, "Отключено · меньше нагрузки", "Disabled · cooler & lighter", "Đã tắt · máy nhẹ & mát hơn", "已停用 · 更省电更流畅") else sub,
            184f,
            ry + 46f,
            23f,
            if (rowOff > 0.5f) OC_GREEN else OC_MUTED,
            maxWidth = 740f,
        )
        oSwitch(1066f, ry + 34f, rowOff < 0.5f, 1f - rowOff, tint = OC_ORANGE)
    }

    val chipA = pseg(t, 0.56f, 0.72f)
    oPillChip(tm, pv(lang, "Службы телеметрии отключены", "Telemetry services disabled", "Đã tắt dịch vụ thu thập dữ liệu", "后台遥测服务已关闭"), 630f, H - 46f, Color(0xFF222226), OC_GREEN, chipA * 0.96f, check = true)
}

private fun DrawScope.sceneOPerAppHeadsup(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H)
    oStatusBar(tm, clock, t, notifSlots = listOf(AppSlot.Messages, AppSlot.Store))
    oHomeGrid(tm, t, W, H, dim = 0.42f)
    oDock(tm, H, iconAlpha = 0.7f)

    // Ghost of the blocked banner bounces back.
    val ghostIn = easeOut(pseg(t, 0.28f, 0.40f))
    val ghostOut = easeIn(pseg(t, 0.40f, 0.52f))
    if (ghostIn > 0.01f && ghostOut < 0.99f) {
        val gy = 168f - (1f - ghostIn) * 190f + ghostOut * 210f
        oHeadsUp(
            tm, t, AppSlot.Store, pv(lang, "Скидки недели", "Weekly deals", "Ưu đãi tuần này", "每周优惠"),
            pv(lang, "Только сегодня −50% на всё!", "Today only −50% off everything!", "Chỉ hôm nay giảm 50% toàn bộ!", "仅限今天全场 5 折！"),
            clock, y = gy, alpha = (1f - ghostOut) * 0.95f, accent = OC_ORANGE,
        )
    }
    // Allowed banner stays.
    val a = easeOut(pseg(t, 0.04f, 0.2f))
    val y = 168f - (1f - a) * 180f
    if (a > 0.01f) {
        oHeadsUp(
            tm, t, AppSlot.Messages, OriginPreviewAssets.label(AppSlot.Messages),
            pv(lang, "Привет! Как дела?", "Hey! How are you?", "Chào bạn! Khỏe không?", "你好！最近怎么样？"),
            clock, y = y, alpha = a,
        )
    }
    val chipA = pseg(t, 0.6f, 0.76f)
    oPillChip(tm, pv(lang, "Без всплывающих уведомлений", "No heads-up banners", "Không có thông báo nổi", "不弹出横幅通知"), 630f, H - 72f, Color(0xFF222226), OC_GREEN, chipA * 0.96f, slot = AppSlot.Store)
}

private fun DrawScope.oLockClock(tm: TextMeasurer, clock: String, lang: String, y: Float = 116f, size: Float = 156f, alpha: Float = 1f) {
    txtC(tm, clock, 630f, y, size, OC_TEXT, FontWeight.Light, alpha)
    txtC(tm, pv(lang, "Понедельник, 22 декабря", "Monday, December 22", "Thứ Hai, 22 tháng 12", "12月22日 星期一"), 630f, y + size * 1.24f, 33f, OC_TEXT.copy(alpha = 0.86f), FontWeight.Medium, alpha)
}

private fun DrawScope.oFingerprint(cx: Float, cy: Float, r: Float, color: Color, alpha: Float = 1f) {
    for (i in 0 until 3) {
        val rr = r * (0.34f + i * 0.24f)
        drawArc(color.copy(alpha = color.alpha * alpha), -160f + i * 12f, 250f - i * 30f, false, Offset(cx - rr, cy - rr * 0.86f), Size(rr * 2f, rr * 1.9f), style = Stroke(r * 0.11f, cap = StrokeCap.Round))
    }
    drawLine(color.copy(alpha = color.alpha * alpha), Offset(cx, cy - r * 0.30f), Offset(cx, cy + r * 0.38f), r * 0.11f, StrokeCap.Round)
}

private fun DrawScope.sceneOStrongAuth(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.34f, topShade = 0.3f)
    oStatusBar(tm, "", t, notifSlots = emptyList(), islandAlpha = 0f)
    oLockClock(tm, clock, lang, y = 104f, size = 148f)

    val extend = easeInOut(pseg(t, 0.24f, 0.58f))
    val days = (3 + 27 * extend).roundToInt()
    val cy = 412f
    rrect(Color.Black.copy(alpha = 0.20f), 146f, cy - 68f + 8f, 968f, 136f, 68f)
    rrect(Color(0xFF232326), 146f, cy - 68f, 968f, 136f, 68f, 0.96f)
    rstroke(OC_TEAL.copy(alpha = 0.25f + 0.45f * extend), 146f, cy - 68f, 968f, 136f, 68f, 2.5f)
    drawCircle(OC_BLUE.copy(alpha = 0.18f), radius = 44f, center = Offset(238f, cy))
    oFingerprint(238f, cy, 34f, OC_TEAL, 0.85f + 0.15f * pwave(t, 2f))
    drawArc(OC_TEAL, -90f, 360f * (0.12f + 0.88f * extend), false, Offset(238f - 50f, cy - 50f), Size(100f, 100f), style = Stroke(6f, cap = StrokeCap.Round))
    txt(tm, pv(lang, "Лимит пароля (72 ч)", "StrongAuth PIN cycle", "Chu kỳ nhập lại PIN (3 ngày)", "密码重验周期 (72小时)"), 312f, cy - 44f, 34f, OC_TEXT, FontWeight.SemiBold, maxWidth = 540f)
    txt(tm, pv(lang, "Отпечаток работает дольше", "Fingerprint stays active longer", "Dùng vân tay không bị hỏi PIN", "更长时间免重输锁屏密码"), 312f, cy + 4f, 25f, OC_MUTED, maxWidth = 540f)
    val badgeText = pv(lang, "$days дн.", "${days}d", "$days ngày", "${days}天")
    rrect(OC_TEAL.copy(alpha = 0.18f), 896f, cy - 34f, 184f, 68f, 34f)
    txtC(tm, badgeText, 988f, cy - 20f, 30f, OC_TEAL, FontWeight.Bold)
    oPillChip(tm, pv(lang, "3 дня → 30 дней (1–365 дн.)", "3 days → 30 days (1–365d)", "3 ngày → 30 ngày (1–365 ngày)", "3 天 → 30 天（1–365天）"), 630f, H - 46f, Color(0xFF222226), OC_GREEN, pseg(t, 0.5f, 0.66f) * 0.95f, check = true)
}

private fun DrawScope.oAppCardPreview(tm: TextMeasurer, slot: AppSlot, x: Float, y: Float, w: Float, h: Float, alpha: Float) {
    rrect(Color.Black.copy(alpha = 0.28f * alpha), x + 4f, y + 12f, w, h, 40f, alpha)
    rrect(Color(0xFF1C1C1E), x, y, w, h, 40f, alpha)
    rstroke(Color(0x22FFFFFF), x, y, w, h, 40f, 2f, alpha)
    when (slot) {
        AppSlot.Settings -> {
            rrect(Color(0xFF26262A), x + 18f, y + 18f, w - 36f, 46f, 18f, alpha)
            for (i in 0 until 3) {
                val ry = y + 84f + i * 58f
                pIcon(tm, listOf(AppSlot.Settings, AppSlot.Weather, AppSlot.Clock)[i], x + 42f, ry + 20f, 34f, alpha)
                rrect(Color(0xFF3A3A3D), x + 72f, ry + 10f, w * (0.5f - i * 0.06f), 12f, 6f, alpha)
                rrect(Color(0xFF3A3A3D), x + 72f, ry + 28f, w * 0.3f, 9f, 4.5f, alpha * 0.7f)
            }
        }
        AppSlot.Gallery -> {
            oWallThumb(x + 16f, y + 16f, w - 32f, h * 0.44f, 28f)
            rrect(Color(0xFF3A3A3D), x + 24f, y + h * 0.52f, w * 0.55f, 14f, 7f, alpha)
            rrect(Color(0xFF3A3A3D), x + 24f, y + h * 0.52f + 28f, w * 0.36f, 12f, 6f, alpha * 0.7f)
            for (i in 0 until 3) rrect(Color(0xFF2C2C2E), x + 20f + i * (w - 40f) / 3f, y + h * 0.70f, (w - 52f) / 3f, h * 0.2f, 14f, alpha)
        }
        else -> {
            rrect(Color(0xFF2C2C2E), x + 18f, y + 20f, w * 0.62f, 42f, 21f, alpha)
            rrect(Color(0xFF2C2C2E), x + w * 0.36f, y + 76f, w * 0.58f, 42f, 21f, alpha)
            rrect(Color(0xFF2C2C2E), x + 18f, y + 132f, w * 0.5f, 42f, 21f, alpha)
        }
    }
}

private fun DrawScope.sceneORecents(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.62f, topShade = 0.25f)
    oStatusBar(tm, clock, t, notifSlots = emptyList())

    val hide = easeInOut(pseg(t, 0.34f, 0.62f))
    val cardW = 356f
    val gap = 26f
    val slots = listOf(AppSlot.Settings, AppSlot.Messages, AppSlot.Gallery)
    // Middle (secret) card collapses; side cards move towards the centre.
    val positions = floatArrayOf(
        72f + hide * (cardW + gap) * 0.5f,
        630f - cardW / 2f,
        832f - hide * (cardW + gap) * 0.5f,
    )
    val cardY = 196f
    val cardH = (H - 300f).coerceAtLeast(180f)
    slots.forEachIndexed { i, slot ->
        if (i == 1 && hide > 0.98f) return@forEachIndexed
        val alpha = if (i == 1) 1f - hide else 1f
        val scale = if (i == 1) 1f - 0.16f * hide else 1f
        val cx = positions[i] + cardW / 2f
        val x = cx - cardW * scale / 2f
        val y = cardY + (1f - scale) * cardH * 0.5f + (cardH * (1f - scale) * 0.5f)
        // app chip above the card
        pIcon(tm, slot, cx - 64f, 146f, 52f, alpha)
        txt(tm, OriginPreviewAssets.label(slot), cx - 28f, 128f, 28f, OC_TEXT, FontWeight.Medium, alpha, maxWidth = 190f, shadow = true)
        oAppCardPreview(tm, slot, x, y, cardW * scale, cardH * scale, alpha)
        if (i == 1) {
            // Eye-off hint while the secret card is removed.
            val icx = cx
            val icy = cardY + cardH / 2f
            if (hide > 0.05f) {
                drawCircle(Color.Black.copy(alpha = 0.5f * hide), radius = 56f, center = Offset(icx, icy))
                drawArc(OC_RED, -40f, 260f, false, Offset(icx - 26f, icy - 26f), Size(52f, 52f), style = Stroke(6f, cap = StrokeCap.Round), alpha = hide)
                drawLine(OC_RED, Offset(icx - 26f, icy + 26f), Offset(icx + 26f, icy - 26f), 6f, StrokeCap.Round, alpha = hide)
            }
        }
    }
    // Clear-all pill.
    rrect(Color(0xFF2A2A2E), 490f, H - 86f, 280f, 62f, 31f, 0.92f)
    txtC(tm, pv(lang, "Очистить", "Clear all", "Xóa tất cả", "清除全部"), 630f, H - 70f, 28f, OC_TEXT, FontWeight.Medium, 0.9f)
    val chipA = pseg(t, 0.64f, 0.8f)
    oPillChip(tm, pv(lang, "Приложение скрыто из недавних", "App hidden from recents", "Đã ẩn ứng dụng khỏi gần đây", "应用已从最近任务中隐藏"), 630f, H - 150f, Color(0xFF222226), OC_GREEN, chipA * 0.95f, check = true)
}

private fun DrawScope.sceneOIsland(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H)
    val islandA = pseg(t, 0.05f, 0.15f) * (1f - pseg(t, 0.92f, 0.99f))
    val expand = easeInOut(pseg(t, 0.22f, 0.40f)) * (1f - easeInOut(pseg(t, 0.68f, 0.84f)))
    val title = OriginPreviewAssets.label(AppSlot.Messages) + " · " + pv(lang, "Привет! Как дела?", "Hey! How are you?", "Chào bạn! Khỏe không?", "你好！最近怎么样？")
    oStatusBar(
        tm, clock, t, notifSlots = if (islandA > 0.5f) emptyList() else listOf(AppSlot.Store),
        islandAlpha = islandA, islandExpand = expand, islandSlot = AppSlot.Messages, islandText = title,
    )
    oHomeGrid(tm, t, W, H, dim = 0.28f, startY = 340f)
    oDock(tm, H, iconAlpha = 0.85f)
    // Incoming app icon flying into the island as it expands.
    val fly = pseg(t, 0.14f, 0.30f)
    if (fly > 0.02f && fly < 0.98f) {
        val fx = 210f + (540f - 210f) * easeInOut(fly)
        val fy = 360f - (360f - 70f) * easeInOut(fly)
        pIcon(tm, AppSlot.Messages, fx, fy, 108f - 40f * fly, 1f - pseg(t, 0.24f, 0.3f))
        drawCircle(OC_TEAL.copy(alpha = 0.35f * (1f - fly)), radius = 30f + 60f * fly, center = Offset(fx, fy), style = Stroke(4f))
    }
    oPillChip(tm, pv(lang, "Уведомление приложения на острове", "App notification in the island", "Thông báo ứng dụng trên đảo", "应用通知上岛"), 630f, H - 60f, Color(0xFF222226), OC_GREEN, pseg(t, 0.5f, 0.66f) * 0.95f, slot = AppSlot.Messages)
}

private fun DrawScope.sceneOBadge(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H)
    oStatusBar(tm, clock, t, notifSlots = listOf(AppSlot.Messages, AppSlot.Store))
    val slots = listOf(
        AppSlot.Messages to "12",
        AppSlot.Store to "3",
        AppSlot.Gallery to "7",
        AppSlot.Camera to "1",
        AppSlot.Music to "99+",
        AppSlot.Settings to "2",
        AppSlot.Clock to "1",
        AppSlot.Weather to "4",
    )
    val cellW = (VW - 120f) / 4f
    val startY = 330f
    val rowStep = 170f
    val baseA = easeOut(pseg(t, 0.04f, 0.22f))
    slots.forEachIndexed { idx, (slot, badge) ->
        val r = idx / 4
        val c = idx % 4
        val cx = 60f + cellW * c + cellW / 2f
        val cy = startY + r * rowStep
        pIcon(tm, slot, cx, cy, 108f)
        txtC(tm, OriginPreviewAssets.label(slot), cx, cy + 62f, 28f, Color.White, FontWeight.Medium, 0.95f, maxWidth = cellW - 18f, shadow = true)
        val pop = easeOut(pseg(t, 0.10f + idx * 0.045f, 0.26f + idx * 0.045f))
        if (pop > 0.01f) {
            val label = if (idx == 0) {
                val n = (1 + ((t * 3f) % 1f) * 99f).toInt().coerceAtMost(99)
                if (n >= 99) "99+" else n.toString()
            } else badge
            val bw = 26f + label.length * 17f
            val bh = 44f
            val bx = cx + 26f
            val by = cy - 44f
            val s = 0.6f + 0.4f * pop
            rrect(OC_RED, bx - bw * s / 2f, by - bh * s / 2f, bw * s, bh * s, bh * s / 2f, pop)
            txtC(tm, label, bx, by - 13f * s, 26f * s, Color.White, FontWeight.Bold, pop)
        }
    }
    oPillChip(tm, pv(lang, "Бейджи для всех приложений", "Badges for every app", "Huy hiệu cho mọi ứng dụng", "所有应用角标"), 630f, H - 46f, Color(0xFF222226), OC_GREEN, pseg(t, 0.5f, 0.66f) * 0.95f, check = true)
}

private fun DrawScope.oMediaCard(tm: TextMeasurer, t: Float, slot: AppSlot, title: String, x: Float, y: Float, w: Float, h: Float, seed: Float) {
    rrect(Color.Black.copy(alpha = 0.25f), x + 4f, y + 10f, w, h, 48f)
    rrect(Color(0xFF232326), x, y, w, h, 48f, 0.96f)
    rstroke(Color(0x1FFFFFFF), x, y, w, h, 48f, 2f)
    // Album art tile.
    val artS = 150f
    rrect(Brush.linearGradient(listOf(if (seed < 0.5f) Color(0xFFFF375F) else Color(0xFFFF0033), if (seed < 0.5f) Color(0xFF7B2FF7) else Color(0xFF7B1E1E)), start = Offset(x + 28f, y + 28f), end = Offset(x + 28f + artS, y + 28f + artS)), x + 28f, y + 28f, artS, artS, 34f)
    pIcon(tm, slot, x + 28f + artS / 2f, y + 28f + artS / 2f, 84f)
    txt(tm, title, x + 200f, y + 38f, 34f, OC_TEXT, FontWeight.SemiBold, maxWidth = w - 230f)
    txt(tm, OriginPreviewAssets.label(slot), x + 200f, y + 86f, 27f, OC_MUTED, maxWidth = w - 230f)
    // Live equalizer.
    for (i in 0 until 5) {
        val frac = 0.25f + 0.75f * pwave(t, 2.2f + seed, i * 0.17f + seed)
        val bh = 44f * frac
        rrect(if (i % 2 == 0) OC_TEAL else OC_GREEN, x + 202f + i * 20f, y + 140f - bh, 11f, bh, 5.5f, 0.9f)
    }
    // Progress line.
    val py = y + h - 64f
    rrect(Color(0xFF3A3A3D), x + 28f, py, w - 56f, 10f, 5f)
    val prog = 0.25f + 0.5f * ((t + seed * 0.3f) % 1f)
    rrect(if (seed < 0.5f) OC_GREEN else OC_RED, x + 28f, py, (w - 56f) * prog, 10f, 5f)
    drawCircle(Color.White, radius = 13f, center = Offset(x + 28f + (w - 56f) * prog, py + 5f))
    // Play button.
    val playX = x + w - 74f
    val playY = y + h - 108f
    drawCircle(Color.White.copy(alpha = 0.14f), radius = 36f, center = Offset(playX, playY))
    val p = Path().apply {
        moveTo(playX - 10f, playY - 17f)
        lineTo(playX + 18f, playY)
        lineTo(playX - 10f, playY + 17f)
        close()
    }
    drawPath(p, Color.White)
    txt(tm, "1:24", x + 28f, y + h - 108f, 26f, OC_MUTED)
}

private fun DrawScope.sceneOAudioFocus(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.62f, topShade = 0.28f)
    oStatusBar(tm, clock, t, notifSlots = listOf(AppSlot.Music, AppSlot.YouTube))
    val cw = 552f
    val ch = 340f
    oMediaCard(tm, t, AppSlot.Music, pv(lang, "Музыка", "Music", "Nhạc", "音乐"), 48f, 154f, cw, ch, 0.10f)
    oMediaCard(tm, t, AppSlot.YouTube, pv(lang, "Видео", "Video", "Video", "视频"), 660f, 154f, cw, ch, 0.65f)
    // Shared volume slider.
    val y = 516f
    drawCircle(OC_MUTED, radius = 26f, center = Offset(82f, y), alpha = 0.8f)
    drawLine(OC_MUTED.copy(alpha = 0.85f), Offset(96f, y - 14f), Offset(112f, y), 5f, StrokeCap.Round)
    drawLine(OC_MUTED.copy(alpha = 0.85f), Offset(96f, y + 14f), Offset(112f, y), 5f, StrokeCap.Round)
    rrect(Color(0xFF3A3A3D), 134f, y - 7f, 1010f, 14f, 7f)
    rrect(OC_TEAL, 134f, y - 7f, 1010f * (0.62f + 0.08f * pwave(t, 2f)), 14f, 7f)
    drawCircle(Color.White, radius = 16f, center = Offset(134f + 1010f * (0.62f + 0.08f * pwave(t, 2f)), y))
    oPillChip(tm, pv(lang, "Звук двух приложений одновременно", "Two apps playing sound together", "Hai ứng dụng phát âm thanh cùng lúc", "两个应用同时发声"), 630f, H - 34f, Color(0xFF222226), OC_GREEN, pseg(t, 0.35f, 0.52f) * 0.95f, check = true)
}

private fun DrawScope.sceneOLockNotif(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.30f, topShade = 0.3f)
    oStatusBar(tm, "", t, notifSlots = emptyList(), islandAlpha = 0f)
    oLockClock(tm, clock, lang, y = 74f, size = 132f)

    val enter = easeOut(pseg(t, 0.06f, 0.26f))
    val cardH = 132f
    val y1 = 300f - (1f - enter) * 140f
    val pulse = 0.5f + 0.5f * pwave(t, 2f)
    rrect(Color(0xFF26262A), 54f, y1, 1152f, cardH, 44f, 0.96f * enter)
    rstroke(OC_GREEN.copy(alpha = (0.25f + 0.35f * pulse) * enter), 54f, y1, 1152f, cardH, 44f, 3f, enter)
    pIcon(tm, AppSlot.Messages, 126f, y1 + cardH / 2f, 76f, enter)
    txt(tm, OriginPreviewAssets.label(AppSlot.Messages), 190f, y1 + 24f, 32f, OC_TEXT, FontWeight.SemiBold, enter, maxWidth = 660f)
    txt(tm, pv(lang, "Привет! Как дела?", "Hey! How are you?", "Chào bạn! Khỏe không?", "你好！最近怎么样？"), 190f, y1 + 70f, 29f, Color(0xFFD1D1D6), alpha = enter, maxWidth = 760f)
    // pin icon
    drawCircle(OC_GREEN.copy(alpha = 0.2f * enter), radius = 30f, center = Offset(1158f, y1 + cardH / 2f))
    oLockShape(1158f, y1 + cardH / 2f - 2f, 30f, OC_GREEN, enter)

    val y2 = y1 + cardH + 18f
    val a2 = easeOut(pseg(t, 0.2f, 0.38f))
    if (a2 > 0.01f) {
        rrect(Color(0xFF26262A), 54f, y2, 1152f, cardH, 44f, 0.94f * a2)
        pIcon(tm, AppSlot.Weather, 126f, y2 + cardH / 2f, 76f, a2)
        txt(tm, OriginPreviewAssets.label(AppSlot.Weather), 190f, y2 + 24f, 32f, OC_TEXT, FontWeight.SemiBold, a2, maxWidth = 660f)
        txt(tm, pv(lang, "Весь день без осадков", "Dry all day", "Khô ráo cả ngày", "全天无雨"), 190f, y2 + 70f, 29f, Color(0xFFD1D1D6), alpha = a2, maxWidth = 760f)
        txt(tm, clock, 1150f, y2 + 28f, 26f, OC_MUTED, alpha = a2)
    }
    oPillChip(tm, pv(lang, "Уведомления остаются на экране блокировки", "Notifications stay on the lock screen", "Thông báo vẫn hiển thị trên màn hình khóa", "通知保留在锁屏上"), 630f, H - 36f, Color(0xFF222226), OC_GREEN, pseg(t, 0.5f, 0.66f) * 0.95f, check = true)
}

private fun DrawScope.sceneOStatusBar(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.36f)
    oHomeGrid(tm, t, W, H, dim = 0.44f, startY = 390f, rowStep = 122f, iconSize = 86f)
    oDock(tm, H, iconAlpha = 0.65f)

    // Expanded 2-line status bar preview matching OriginHooks CustomStatusBarHook.
    val sec = (((t * 6f).toInt() + 10) % 60).toString().padStart(2, '0')
    val fullTime = "$clock:$sec"
    // Top real-scale status bar strip.
    txt(tm, fullTime, 48f, 22f, 34f, OC_TEXT, FontWeight.SemiBold)
    txt(tm, pv(lang, "29/12 · Пн", "29/12 · Mon", "29/12 · 21/11", "12/29 · 农历廿一"), 48f, 62f, 24f, Color(0xFFFF6B6B), FontWeight.SemiBold)
    rrect(Color(0xFF050505), 510f, 28f, 240f, 54f, 27f)
    oWifiArc(974f, 52f, 22f, OC_TEXT)
    txtR(tm, "85.01%", 1212f, 22f, 32f, OC_TEXT, FontWeight.SemiBold)
    txtR(tm, "28.5°C -210mA 120FPS", 1212f, 62f, 22f, OC_GREEN, FontWeight.SemiBold)

    // Magnified 2-line status bar callout card.
    val glow = 0.5f + 0.5f * pwave(t, 1.8f)
    val cw = 1120f
    val ch = 204f
    val cx = 630f
    val cy = 286f
    rrect(Color.Black.copy(alpha = 0.28f), cx - cw / 2f + 4f, cy - ch / 2f + 10f, cw, ch, 48f)
    rrect(Color(0xFF1E2027), cx - cw / 2f, cy - ch / 2f, cw, ch, 48f, 0.97f)
    rstroke(OC_TEAL.copy(alpha = 0.35f + 0.35f * glow), cx - cw / 2f, cy - ch / 2f, cw, ch, 48f, 2.5f)
    // Left 2-line cluster (Clock+Seconds + Date / Lunar / Custom text).
    txt(tm, fullTime, cx - cw / 2f + 44f, cy - 72f, 54f, OC_TEXT, FontWeight.Bold)
    txt(tm, pv(lang, "29/12 · Пн · Имя", "29/12 · Mon · Label", "29/12 · 21/11 ÂL", "12/29 · 农历 · 自定义"), cx - cw / 2f + 44f, cy + 6f, 32f, Color(0xFFFF6B6B), FontWeight.SemiBold, maxWidth = 480f)
    // Right 2-line cluster (Battery + Temp / Current / FPS).
    oWifiArc(cx + 212f, cy - 28f, 30f, OC_TEXT)
    oSignalBars(cx + 124f, cy - 20f, 44f, 36f, OC_TEXT)
    txtR(tm, "85.01%", cx + cw / 2f - 44f, cy - 68f, 48f, OC_TEXT, FontWeight.Bold)
    txtR(tm, "28.5°C -210mA 120FPS", cx + cw / 2f - 44f, cy + 10f, 30f, OC_GREEN, FontWeight.SemiBold)

    oPillChip(tm, pv(lang, "2-строчная строка состояния", "2-line expanded status bar", "Thanh trạng thái 2 dòng mở rộng", "双行扩展状态栏"), 630f, H - 46f, Color(0xFF222226), OC_GREEN, pseg(t, 0.35f, 0.55f) * 0.96f, check = true)
}

private fun DrawScope.sceneOFlashNotif(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    // Screen-off (AOD) black canvas.
    drawRect(Color.Black, size = Size(W, H))
    drawCircle(Color(0xFF24140A).copy(alpha = 0.35f), radius = 280f + 20f * pwave(t, 1f), center = Offset(630f, H * 0.46f))
    txtC(tm, clock, 630f, 150f, 116f, Color(0xFF8E8E93), FontWeight.Light)
    txtC(tm, pv(lang, "Понедельник, 22 декабря", "Monday, December 22", "Thứ Hai, 22 tháng 12", "12月22日 星期一"), 630f, 292f, 29f, Color(0xFF636366), FontWeight.Medium)

    // Incoming notification on AOD.
    val pulse = (sin(t * 4f * PI).toFloat() + 1f) / 2f
    val a = pseg(t, 0.05f, 0.18f) * (0.55f + 0.45f * pulse)
    rrect(Color(0xFF1C1C1E), 210f, 372f, 840f, 122f, 44f, 0.92f)
    pIcon(tm, AppSlot.Messages, 290f, 433f, 70f)
    txt(tm, OriginPreviewAssets.label(AppSlot.Messages), 338f, 396f, 31f, OC_TEXT, FontWeight.SemiBold)
    txt(tm, pv(lang, "Новое сообщение", "New message", "Tin nhắn mới", "新消息"), 338f, 440f, 28f, OC_MUTED)
    drawCircle(OC_ORANGE.copy(alpha = 0.25f + 0.65f * pulse), radius = 15f, center = Offset(1012f, 433f))

    // Camera flash LED glow at the top-left of the back panel.
    val ledX = 156f
    val ledY = 74f
    val glow = 0.25f + 0.75f * pulse
    for (i in 0 until 3) {
        drawCircle(OC_YELLOW.copy(alpha = (0.10f - i * 0.028f) * glow), radius = 80f + i * 70f + 60f * pulse, center = Offset(ledX, ledY))
        drawCircle(Color.White.copy(alpha = 0.10f * glow), radius = 50f + i * 40f + 30f * pulse, center = Offset(ledX, ledY))
    }
    drawCircle(OC_YELLOW.copy(alpha = 0.95f * glow), radius = 26f, center = Offset(ledX, ledY))
    drawCircle(Color.White.copy(alpha = 0.95f * pulse), radius = 13f, center = Offset(ledX, ledY))
    for (i in 0 until 8) {
        val ang = i * PI / 4.0 + t * 0.8
        val r1 = 40f + 16f * pulse
        val r2 = r1 + 34f * pulse
        drawLine(OC_YELLOW.copy(alpha = 0.55f * glow), Offset(ledX + (cos(ang) * r1).toFloat(), ledY + (sin(ang) * r1).toFloat()), Offset(ledX + (cos(ang) * r2).toFloat(), ledY + (sin(ang) * r2).toFloat()), 6f, StrokeCap.Round)
    }
}

private fun DrawScope.sceneOInstaller(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.55f)
    oStatusBar(tm, clock, t, notifSlots = emptyList())
    oHomeGrid(tm, t, W, H, dim = 0.2f)
    val enter = easeOut(pseg(t, 0.03f, 0.24f))
    val sheetH = 430f
    val top = H - sheetH * enter + 20f
    rrect(Color(0xFF1C1C1E), 0f, top, W, sheetH + 160f, 56f, 0.99f * enter.coerceAtLeast(0.2f))
    rrect(Color(0x55FFFFFF), 570f, top + 18f, 120f, 10f, 5f, 0.8f * enter)
    // APK icon.
    val iconS = 104f
    val ix = 630f - iconS / 2f
    val iy = top + 44f
    rrect(Brush.linearGradient(listOf(Color(0xFF4D7CFE), Color(0xFF7B4DFF)), start = Offset(ix, iy), end = Offset(ix + iconS, iy + iconS)), ix, iy, iconS, iconS, 28f, enter)
    rrect(Color.White.copy(alpha = 0.95f * enter), ix + 28f, iy + 34f, 48f, 13f, 6.5f)
    rrect(Color.White.copy(alpha = 0.75f * enter), ix + 28f, iy + 56f, 34f, 11f, 5.5f)
    txtC(tm, pv(lang, "Приложение.apk", "App.apk", "Ứng dụng.apk", "应用.apk"), 630f, top + 160f, 38f, OC_TEXT, FontWeight.Bold, enter, maxWidth = 1000f)
    txtC(tm, pv(lang, "v1.0.0 · 42,6 МБ", "v1.0.0 · 42.6 MB", "v1.0.0 · 42,6 MB", "v1.0.0 · 42.6 MB"), 630f, top + 212f, 26f, OC_MUTED, alpha = enter)

    val prog = easeInOut(pseg(t, 0.26f, 0.64f))
    val done = prog >= 0.999f
    val bx = 150f
    val bw = 960f
    val by = top + 262f
    if (prog > 0.01f && !done) {
        rrect(Color(0xFF2C2C2E), bx, by, bw, 12f, 6f, enter)
        rrect(OC_BLUE, bx, by, bw * prog, 12f, 6f, enter)
        txtC(tm, "${(prog * 100).roundToInt()}%", 630f, by + 22f, 25f, OC_MUTED, alpha = enter)
    } else if (done) {
        txtC(tm, pv(lang, "Установлено", "Installed", "Đã cài đặt", "已安装"), 630f, by - 2f, 28f, OC_GREEN, FontWeight.Medium, enter)
    }
    // Primary button.
    val btnY = top + 314f
    val btnW = 840f
    val press = pseg(t, 0.14f, 0.22f)
    val scale = 1f - 0.04f * if (press > 0f && press < 1f) (1f - (press - 0.5f).let { kotlin.math.abs(it) * 2f }) else 0f
    rrect(if (done) OC_GREEN else OC_BLUE, 630f - btnW * scale / 2f, btnY + 78f * (1f - scale), btnW * scale, 78f * scale, 39f * scale, enter)
    val btnText = when {
        done -> pv(lang, "Открыть", "Open", "Mở", "打开")
        press > 0f -> pv(lang, "Установка…", "Installing…", "Đang cài đặt…", "正在安装…")
        else -> pv(lang, "Установить", "Install", "Cài đặt", "安装")
    }
    txtC(tm, btnText, 630f, btnY + 18f, 34f, Color.White, FontWeight.SemiBold, enter)
    val tap = pseg(t, 0.12f, 0.22f)
    if (tap > 0f && tap < 1f) {
        drawCircle(Color.White.copy(alpha = (1f - tap) * 0.45f), radius = 40f + 110f * tap, center = Offset(630f, btnY + 39f), style = Stroke(6f))
    }
}

private fun DrawScope.sceneOChargeBypass(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.32f, topShade = 0.3f)
    oStatusBar(tm, "", t, notifSlots = emptyList(), battery = 78, charging = true, islandAlpha = 0f)
    oLockClock(tm, clock, lang, y = 116f, size = 150f)

    val bypass = easeInOut(pseg(t, 0.36f, 0.56f))
    val cy = 418f
    rrect(Color.Black.copy(alpha = 0.22f), 278f, cy - 74f + 8f, 704f, 148f, 74f)
    rrect(Color(0xFF1F1F23), 278f, cy - 74f, 704f, 148f, 74f, 0.95f)
    rstroke(Color(0x22FFFFFF), 278f, cy - 74f, 704f, 148f, 74f, 2f)
    // Battery ring.
    val rcx = 372f
    drawCircle(OC_TEXT.copy(alpha = 0.18f), radius = 48f, center = Offset(rcx, cy), style = Stroke(13f))
    drawArc(if (bypass > 0.5f) OC_ORANGE else OC_GREEN, -90f, 360f * 0.78f, false, Offset(rcx - 48f, cy - 48f), Size(96f, 96f), style = Stroke(13f, cap = StrokeCap.Round))
    txtC(tm, "78", rcx, cy - 28f, 42f, OC_TEXT, FontWeight.Bold)
    oBolt(rcx + 76f, cy, 28f, if (bypass > 0.5f) OC_ORANGE else OC_YELLOW)
    // Labels cross-fade.
    val titleA = (1f - bypass * 2f).coerceAtLeast(0f)
    val titleB = ((bypass - 0.5f) * 2f).coerceAtLeast(0f)
    txt(tm, pv(lang, "Зарядка", "Charging", "Đang sạc", "充电中"), 464f, cy - 46f, 38f, OC_TEXT, FontWeight.SemiBold, titleA.coerceAtLeast(if (bypass <= 0.5f) 0.2f else 0f), maxWidth = 480f)
    txt(tm, pv(lang, "Обход зарядки", "Bypass charging", "Sạc bỏ qua pin", "旁路充电"), 464f, cy - 46f, 38f, OC_ORANGE, FontWeight.SemiBold, titleB, maxWidth = 480f)
    txt(tm, pv(lang, "Питание напрямую от адаптера", "Powering directly from adapter", "Nguồn trực tiếp từ củ sạc", "由适配器直接供电"), 464f, cy + 4f, 27f, OC_MUTED, maxWidth = 480f)
    // Animated power flow dots.
    for (i in 0 until 4) {
        val p = ((t * 2.4f + i * 0.25f) % 1f)
        val dx = 464f + 440f * p
        drawCircle((if (bypass > 0.5f) OC_ORANGE else OC_GREEN).copy(alpha = (1f - p) * 0.8f), radius = 6f, center = Offset(dx, cy + 54f))
    }
    oPillChip(tm, pv(lang, "Батарея не заряжается · питание от сети", "Battery idle · powered by adapter", "Pin không sạc · nguồn từ củ sạc", "电池不充电 · 适配器供电"), 630f, H - 44f, Color(0xFF222226), OC_ORANGE, pseg(t, 0.54f, 0.7f) * 0.96f, check = true)
}

private fun DrawScope.sceneOAccessibility(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    drawRect(OC_BG, size = Size(W, H))
    oStatusBar(tm, clock, t, notifSlots = emptyList(), islandAlpha = 0f)
    oChevron(72f, 124f, 38f, OC_TEXT, 0.9f, left = true)
    txt(tm, pv(lang, "Специальные возможности", "Accessibility", "Trợ năng", "无障碍"), 60f, 146f, 52f, OC_TEXT, FontWeight.Bold, maxWidth = 1140f)

    val on2 = easeInOut(pseg(t, 0.26f, 0.46f))
    val rows = listOf(
        Triple(AppSlot.Settings, 1f, 1f),
        Triple(AppSlot.Activity, on2, on2),
        Triple(AppSlot.Notes, 0f, 0f),
    )
    val cardY = 226f
    val rowH = 96f
    rrect(OC_CARD, 48f, cardY, 1164f, rowH * 3 + 16f, 46f)
    rows.forEachIndexed { i, (slot, sw, _) ->
        val y = cardY + 8f + i * rowH
        pIcon(tm, slot, 118f, y + rowH / 2f, 60f)
        txt(tm, OriginPreviewAssets.label(slot), 172f, y + 14f, 33f, OC_TEXT, FontWeight.Medium, maxWidth = 700f)
        val on = sw > 0.5f
        txt(tm, if (on) pv(lang, "Служба активна", "Service active", "Dịch vụ đang chạy", "服务运行中") else pv(lang, "Выключено", "Off", "Đã tắt", "已关闭"), 172f, y + 55f, 26f, if (on) OC_GREEN else OC_MUTED, maxWidth = 700f)
        oSwitch(1076f, y + rowH / 2f, on, sw, tint = OC_GREEN)
        if (i < rows.lastIndex) drawRect(OC_LINE, Offset(172f, y + rowH), Size(988f, 1.5f))
    }
    // Clock chip to show it survives time passing.
    val chipA = pseg(t, 0.5f, 0.66f)
    oPillChip(tm, pv(lang, "Служба не отключается системой", "Service is kept alive", "Dịch vụ không bị tắt", "服务保持启用"), 630f, H - 36f, Color(0xFF222226), OC_GREEN, chipA * 0.95f, check = true)
}

private fun DrawScope.sceneOHdrBoost(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.08f, topShade = 0.42f)
    // Dramatic light flash while "HDR boost" is active, then tamed.
    val boost = pseg(t, 0.08f, 0.34f) * (1f - easeInOut(pseg(t, 0.42f, 0.68f)))
    if (boost > 0.01f) drawRect(Color.White.copy(alpha = 0.28f * boost), size = Size(W, H))
    drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent, Color.Black.copy(alpha = 0.6f)), startY = 0f, endY = H), size = Size(W, H))
    oStatusBar(tm, clock, t, notifSlots = emptyList(), islandAlpha = 0f)
    // HDR / SDR badge.
    val sw = easeInOut(pseg(t, 0.42f, 0.58f))
    val hdrA = 1f - sw
    val sdrA = sw
    rrect(Color.Black.copy(alpha = 0.45f), 1080f, 152f, 126f, 56f, 28f, hdrA)
    rrect(OC_YELLOW, 1090f, 158f, 106f, 44f, 22f, 0.95f * hdrA)
    txtC(tm, "HDR", 1143f, 168f, 27f, Color.Black, FontWeight.Bold, hdrA)
    rrect(Color.Black.copy(alpha = 0.45f), 1080f, 152f, 126f, 56f, 28f, sdrA)
    rstroke(Color.White.copy(alpha = 0.6f), 1090f, 158f, 106f, 44f, 22f, 2.5f, sdrA)
    txtC(tm, "SDR", 1143f, 168f, 27f, Color.White, FontWeight.Bold, sdrA)

    // Play button.
    val playA = 0.55f + 0.45f * pwave(t, 1f)
    drawCircle(Color.Black.copy(alpha = 0.35f), radius = 72f, center = Offset(630f, H * 0.48f))
    val p = Path().apply {
        val cx = 630f
        val cy = H * 0.48f
        moveTo(cx - 20f, cy - 34f)
        lineTo(cx + 36f, cy)
        lineTo(cx - 20f, cy + 34f)
        close()
    }
    drawPath(p, Color.White.copy(alpha = playA))

    // Brightness card (auto boost disabled -> manual, lower).
    val cardY = H - 168f
    rrect(Color.Black.copy(alpha = 0.42f), 56f, cardY, 1148f, 96f, 40f)
    txt(tm, pv(lang, "Яркость", "Brightness", "Độ sáng", "亮度"), 86f, cardY + 4f, 24f, OC_MUTED)
    // sun icon
    drawCircle(OC_YELLOW, radius = 12f, center = Offset(122f, cardY + 58f))
    for (i in 0 until 8) {
        val ang = i * PI / 4.0
        drawLine(OC_YELLOW, Offset(122f + (cos(ang) * 18f).toFloat(), cardY + 58f + (sin(ang) * 18f).toFloat()), Offset(122f + (cos(ang) * 24f).toFloat(), cardY + 58f + (sin(ang) * 24f).toFloat()), 4f, StrokeCap.Round)
    }
    val level = 0.78f - 0.36f * easeInOut(pseg(t, 0.42f, 0.68f))
    rrect(Color(0xFF3A3A3D), 166f, cardY + 51f, 820f, 14f, 7f)
    rrect(Color.White, 166f, cardY + 51f, 820f * level, 14f, 7f)
    drawCircle(Color.White, radius = 18f, center = Offset(166f + 820f * level, cardY + 58f))
    txtC(tm, "${(level * 100).roundToInt()}%", 1110f, cardY + 40f, 28f, OC_TEXT, FontWeight.Medium)
    // Video progress bar at the very bottom.
    txt(tm, "1:24", 60f, H - 42f, 24f, Color.White.copy(alpha = 0.85f), mono = true)
    rrect(Color.White.copy(alpha = 0.3f), 156f, H - 28f, 760f, 8f, 4f)
    rrect(OC_RED, 156f, H - 28f, 320f, 8f, 4f)
    txt(tm, "3:30", 940f, H - 42f, 24f, Color.White.copy(alpha = 0.85f), mono = true)
}

private fun DrawScope.sceneOPinPad(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.44f, topShade = 0.35f)
    oStatusBar(tm, "", t, notifSlots = emptyList(), islandAlpha = 0f)
    txtC(tm, clock, 630f, 52f, 116f, OC_TEXT, FontWeight.Light)
    txtC(tm, pv(lang, "Понедельник, 22 декабря", "Monday, December 22", "Thứ Hai, 22 tháng 12", "12月22日 星期一"), 630f, 196f, 29f, OC_TEXT.copy(alpha = 0.86f), FontWeight.Medium)

    // PIN dots.
    val dots = 6
    val filled = (easeInOut(pseg(t, 0.10f, 0.62f)) * dots).toInt().coerceIn(0, dots)
    val dotW = 52f
    val dotsStart = 630f - (dots - 1) * dotW / 2f
    for (i in 0 until dots) {
        val dx = dotsStart + i * dotW
        drawCircle(if (i < filled) Color.White else Color.White.copy(alpha = 0.28f), radius = 14f, center = Offset(dx, 264f))
        if (i < filled) drawCircle(OC_TEAL.copy(alpha = 0.3f), radius = 22f, center = Offset(dx, 264f), style = Stroke(3f))
    }

    // Shuffled keypad.
    val seed = (t * 4f).toInt()
    val rnd = java.util.Random(seed * 977L + 13L)
    val digits = mutableListOf("1", "2", "3", "4", "5", "6", "7", "8", "9")
    java.util.Collections.shuffle(digits, rnd)
    val active = if (t > 0.08f && t < 0.80f) ((t - 0.08f) / 0.72f * 9f).toInt().coerceIn(0, 8) else -1
    val cellW = 300f
    val cellH = 68f
    val startX = 630f - cellW * 1.5f
    val top = 300f
    for (i in 0 until 9) {
        val col = i % 3
        val row = i / 3
        val cx = startX + col * cellW + cellW / 2f
        val cy = top + row * cellH + cellH / 2f
        if (i == active) {
            rrect(Color.White.copy(alpha = 0.16f), cx - 86f, cy - 32f, 172f, 64f, 32f)
            val tap = ((t - 0.08f) / 0.72f * 9f) % 1f
            drawCircle(OC_TEAL.copy(alpha = (1f - tap) * 0.5f), radius = 34f + 46f * tap, center = Offset(cx, cy), style = Stroke(5f))
        }
        txtC(tm, digits[i], cx, cy - 27f, 44f, OC_TEXT, FontWeight.Medium)
    }
    // Bottom row: fingerprint / 0 / backspace.
    val by = top + 3 * cellH + cellH / 2f
    oFingerprint(startX + cellW / 2f, by, 30f, OC_TEAL, 0.9f)
    txtC(tm, "0", startX + cellW * 1.5f, by - 27f, 44f, OC_TEXT, FontWeight.Medium)
    // backspace glyph
    val bx = startX + cellW * 2f + cellW / 2f
    val bp = Path().apply {
        moveTo(bx - 30f, by)
        lineTo(bx - 14f, by - 20f)
        lineTo(bx + 26f, by - 20f)
        lineTo(bx + 26f, by + 20f)
        lineTo(bx - 14f, by + 20f)
        close()
    }
    drawPath(bp, OC_TEXT, style = Stroke(5f, join = StrokeJoin.Round))
    oCross(bx + 6f, by, 20f, OC_TEXT, stroke = 5f)
    val chipA = pseg(t, 0.56f, 0.7f)
    if (chipA > 0.01f) {
        // Only show when there is room below the keypad.
        if (H > 560f) {
            oPillChip(tm, pv(lang, "Цифры перемешаны", "Digits shuffled", "Các số đã được xáo trộn", "数字已随机排列"), 630f, H - 34f, Color(0xFF222226), OC_GREEN, chipA * 0.95f, check = true)
        }
    }
}

private fun DrawScope.sceneOSafeVolume(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H)
    oStatusBar(tm, clock, t, notifSlots = listOf(AppSlot.Music))
    oHomeGrid(tm, t, W, H, dim = 0.55f)
    oDock(tm, H, iconAlpha = 0.6f)

    // Headphone volume glides smoothly past the 70% safe-media threshold to 100% without a warning dialog.
    val lvl = 0.48f + 0.52f * easeInOut(pseg(t, 0.12f, 0.66f))
    val px = 950f
    val py = 148f
    val pw = 250f
    val ph = (H - 246f).coerceAtLeast(300f)
    rrect(Color.Black.copy(alpha = 0.3f), px + 6f, py + 12f, pw, ph, 74f)
    rrect(Color(0xFF232326), px, py, pw, ph, 74f, 0.97f)
    rstroke(Color(0x22FFFFFF), px, py, pw, ph, 74f, 2f)
    val ncx = px + pw / 2f
    drawCircle(OC_MUTED.copy(alpha = 0.22f), radius = 44f, center = Offset(ncx, py + 66f))
    txtC(tm, "🎧", ncx, py + 38f, 44f, OC_TEXT)
    val trackTop = py + 140f
    val trackBottom = py + ph - 108f
    val trackH = trackBottom - trackTop
    val trackX = ncx - 12f
    rrect(Color(0xFF3A3A3D), trackX, trackTop, 24f, trackH, 12f)
    val frac = lvl.coerceIn(0f, 1f)
    val knobY = trackBottom - trackH * frac
    rrect(Brush.verticalGradient(listOf(OC_TEAL, OC_BLUE), startY = knobY, endY = trackBottom), trackX, knobY, 24f, trackBottom - knobY, 12f)
    // 70% safe-media threshold marker.
    val markY = trackBottom - trackH * 0.70f
    rrect(OC_ORANGE.copy(alpha = 0.85f), trackX - 18f, markY - 2f, 60f, 4f, 2f)
    txt(tm, "70%", trackX + 46f, markY - 14f, 22f, OC_ORANGE)
    drawCircle(Color.White, radius = 26f, center = Offset(ncx, knobY))
    drawCircle(OC_TEAL, radius = 10f, center = Offset(ncx, knobY))
    txtC(tm, "🔊", ncx, trackBottom + 30f, 38f, OC_TEXT)

    // Crossed-out "High volume warning" card on the left showing the popup is suppressed.
    val pastSafe = lvl >= 0.70f
    val pct = (lvl * 100f).roundToInt()
    rrect(if (pastSafe) OC_TEAL else Color(0xFF232326), 764f, knobY - 36f, 152f, 72f, 36f, 0.97f)
    txtC(tm, "$pct%", 840f, knobY - 22f, 34f, if (pastSafe) Color.Black else OC_TEXT, FontWeight.Bold)

    val cardA = pseg(t, 0.36f, 0.54f)
    if (cardA > 0.01f) {
        rrect(Color(0xFF241D20), 76f, 228f, 624f, 168f, 38f, 0.94f * cardA)
        rstroke(OC_RED.copy(alpha = 0.45f), 76f, 228f, 624f, 168f, 38f, 2.5f, cardA)
        drawCircle(OC_RED.copy(alpha = 0.18f), radius = 34f, center = Offset(142f, 312f), alpha = cardA)
        oCross(142f, 312f, 28f, OC_RED, stroke = 6f, alpha = cardA)
        txt(tm, pv(lang, "Предупреждение о громкости", "High volume warning", "Cảnh báo âm lượng cao", "高音量安全警告"), 198f, 266f, 28f, OC_TEXT, FontWeight.SemiBold, cardA, maxWidth = 470f)
        txt(tm, pv(lang, "Подавлено · звук не снижается", "Suppressed · no auto-lower", "Đã tắt · không tự hạ âm lượng", "已拦截 · 不再自动降音量"), 198f, 314f, 23f, OC_GREEN, FontWeight.Medium, cardA, maxWidth = 470f)
    }

    oPillChip(tm, pv(lang, "Без предупреждения о безопасной громкости", "No safe media volume warning", "Tắt cảnh báo âm lượng tai nghe (70–100%)", "解除安全音量警告与自动降音"), 630f, H - 46f, Color(0xFF222226), OC_GREEN, pseg(t, 0.50f, 0.68f) * 0.95f, check = true)
}


private fun easeOutBack(x: Float): Float {
    val c1 = 1.70158f
    val c3 = c1 + 1f
    val v = x.coerceIn(0f, 1f)
    val q = v - 1f
    return 1f + c3 * q * q * q + c1 * q * q
}

private fun oWrapHalf(v: Float, total: Int): Float {
    val m = ((v % total) + total) % total
    return if (m > total / 2f) m - total else m
}

private fun DrawScope.oFireworkBurst(t: Float, start: Float, end: Float, cx: Float, cy: Float, color: Color) {
    val p = pseg(t, start, end)
    if (p <= 0f || p >= 1f) return
    val fade = 1f - p
    drawCircle(color.copy(alpha = 0.20f * fade), radius = 34f + 120f * easeOut(p), center = Offset(cx, cy))
    for (i in 0 until 16) {
        val ang = i * (2.0 * PI / 16.0) + start * 2.0
        val r1 = (26f + 112f * easeOut(p)) * (0.72f + 0.28f * ((i * 7) % 5) / 4f)
        val r0 = r1 * 0.42f
        val x0 = cx + cos(ang).toFloat() * r0
        val y0 = cy + sin(ang).toFloat() * r0
        val x1 = cx + cos(ang).toFloat() * r1
        val y1 = cy + sin(ang).toFloat() * r1 + 16f * p * p
        drawLine(color.copy(alpha = 0.90f * fade), Offset(x0, y0), Offset(x1, y1), 5f, StrokeCap.Round)
        drawCircle(Color.White.copy(alpha = 0.80f * fade), radius = 5f * fade, center = Offset(x1, y1))
    }
}

private fun DrawScope.oDoubleTapRipple(t: Float, time: Float, x: Float, y: Float, color: Color) {
    val p = pseg(t, time, time + 0.14f)
    if (p <= 0f || p >= 1f) return
    val fade = 1f - p
    drawCircle(color.copy(alpha = 0.58f * fade), radius = 16f + 46f * p, center = Offset(x, y), style = Stroke(5f, cap = StrokeCap.Round))
    drawCircle(color.copy(alpha = 0.82f * fade), radius = 8f + 11f * p, center = Offset(x, y))
}

private fun DrawScope.oCaskIcon(tm: TextMeasurer, kind: Int, cx: Float, cy: Float, size: Float, color: Color) {
    rrect(color, cx - size / 2f, cy - size / 2f, size, size, size * 0.28f, 0.92f)
    when (kind) {
        0 -> oWifiArc(cx, cy + size * 0.14f, size * 0.34f, Color.White)
        1 -> {
            drawCircle(Color.White, radius = size * 0.13f, center = Offset(cx, cy))
            for (i in 0 until 8) {
                val ang = i * PI / 4.0
                drawLine(
                    Color.White,
                    Offset(cx + (cos(ang) * size * 0.21f).toFloat(), cy + (sin(ang) * size * 0.21f).toFloat()),
                    Offset(cx + (cos(ang) * size * 0.29f).toFloat(), cy + (sin(ang) * size * 0.29f).toFloat()),
                    size * 0.055f,
                    StrokeCap.Round,
                )
            }
        }
        2 -> txtC(tm, "♪", cx, cy - size * 0.28f, size * 0.58f, Color.White, FontWeight.Bold)
        else -> {
            val bw = size * 0.54f
            val bh = size * 0.30f
            rstroke(Color.White, cx - bw / 2f + size * 0.04f, cy - bh / 2f, bw, bh, bh * 0.28f, size * 0.07f)
            rrect(Color.White, cx - bw / 2f + size * 0.11f, cy - bh / 2f + size * 0.07f, (bw - size * 0.14f) * 0.74f, bh - size * 0.14f, bh * 0.18f)
            rrect(Color.White, cx + bw / 2f + size * 0.03f, cy - size * 0.055f, size * 0.065f, size * 0.11f, size * 0.03f)
        }
    }
}

private fun DrawScope.sceneOWindowStyleEffects(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.26f, topShade = 0.36f)

    // Aurora ribbons drifting across the sky.
    val auroraA = 0.62f + 0.22f * pwave(t, 1f)
    for (i in 0 until 3) {
        val y = H * (0.23f + i * 0.105f) + 22f * sin((t * 1.3f + i * 0.27f) * 2.0 * PI).toFloat()
        val path = Path().apply {
            moveTo(-60f, y)
            cubicTo(W * 0.22f, y - 70f - i * 18f, W * 0.38f, y + 76f, W * 0.58f, y + 10f)
            cubicTo(W * 0.76f, y - 56f, W * 0.90f, y + 38f, W + 60f, y - 18f)
            lineTo(W + 60f, y + 62f + i * 14f)
            cubicTo(W * 0.84f, y + 110f, W * 0.62f, y + 70f, W * 0.46f, y + 108f)
            cubicTo(W * 0.28f, y + 148f, W * 0.10f, y + 82f, -60f, y + 128f)
            close()
        }
        val cols = when (i) {
            0 -> listOf(Color(0xFF34D399), Color(0xFF22D3EE))
            1 -> listOf(Color(0xFF60A5FA), Color(0xFFA78BFA))
            else -> listOf(Color(0xFFF472B6), Color(0xFF60A5FA))
        }.map { it.copy(alpha = 0.24f * auroraA) }
        drawPath(path, Brush.verticalGradient(cols, startY = H * 0.10f, endY = H * 0.62f))
    }

    oStatusBar(tm, "", t, notifSlots = emptyList(), islandAlpha = 0f)
    oLockClock(tm, clock, lang, y = H * 0.105f, size = 118f)

    // Twinkling stars.
    for (i in 0 until 18) {
        val sx = 46f + ((i * 197 + 53) % 1168).toFloat()
        val sy = 32f + ((i * 113 + 37) % (H * 0.72f).toInt().coerceAtLeast(80)).toFloat()
        val a = 0.30f + 0.70f * pwave(t, 2f + (i % 3), i * 0.17f)
        oSparkle(sx, sy, 5f + (i % 3) * 2f, Color.White, a * 0.9f)
    }

    // Falling snow.
    for (i in 0 until 26) {
        val speed = 0.52f + (i % 5) * 0.10f
        val yy = ((i * 97f + t * H * speed) % (H + 60f)) - 30f
        val xx = (i * 173f + 30f * sin((t * 2f + i * 0.13f) * 2.0 * PI).toFloat() + W * 2f) % W
        drawCircle(Color.White.copy(alpha = 0.74f), radius = 4f + (i % 4) * 2.1f, center = Offset(xx, yy))
    }

    // Sakura petals.
    for (i in 0 until 14) {
        val speed = 0.42f + (i % 4) * 0.10f
        val yy = ((i * 149f + t * H * speed) % (H + 80f)) - 40f
        val xx = (i * 263f + 66f * sin((t * 1.6f + i * 0.21f) * 2.0 * PI).toFloat() + W * 2f) % W
        val dir = if (i % 2 == 0) 1f else -1f
        withTransform({ rotate(dir * (70f * t + i * 23f), pivot = Offset(xx, yy)) }) {
            drawOval(Color(0xFFFFB7C5).copy(alpha = 0.86f), topLeft = Offset(xx - 11f, yy - 6f), size = Size(22f, 12f))
        }
    }

    // Fireworks bursts at two spots.
    oFireworkBurst(t, 0.18f, 0.44f, W * 0.27f, H * 0.34f, OC_ORANGE)
    oFireworkBurst(t, 0.50f, 0.76f, W * 0.73f, H * 0.30f, OC_TEAL)

    oPillChip(
        tm,
        pv(lang, "13 живых эффектов · 4 сезонные темы", "13 live effects · 4 season themes", "13 hiệu ứng trực tiếp · 4 chủ đề mùa", "13 种动态特效 · 4 种季节主题"),
        630f,
        H - 42f,
        Color(0xFF222226),
        OC_GREEN,
        pseg(t, 0.12f, 0.28f) * 0.96f,
        check = true,
    )
}

private fun DrawScope.sceneOSettingsCask(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    drawRect(Color(0xFF0C0C0F), size = Size(W, H))
    drawCircle(OC_BLUE.copy(alpha = 0.10f), radius = W * 0.42f, center = Offset(W * 0.5f, H * 0.16f))
    oStatusBar(tm, clock, t, notifSlots = emptyList(), islandAlpha = 0f)
    txt(tm, pv(lang, "Настройки", "Settings", "Cài đặt", "设置"), 60f, 118f, 54f, OC_TEXT, FontWeight.Bold)

    data class CaskRow(val title: String, val sub: String, val color: Color, val icon: Int)
    val rows = listOf(
        CaskRow("Wi-Fi", "192.168.1.24", Color(0xFF0A84FF), 0),
        CaskRow(pv(lang, "Экран и яркость", "Display & brightness", "Màn hình & độ sáng", "显示与亮度"), pv(lang, "Автояркость", "Auto-brightness", "Tự động", "自动亮度"), Color(0xFFFF9F0A), 1),
        CaskRow(pv(lang, "Звук и вибрация", "Sound & vibration", "Âm thanh & rung", "声音与振动"), pv(lang, "Звонок", "Ringtone", "Nhạc chuông", "铃声"), Color(0xFFFF375F), 2),
        CaskRow(pv(lang, "Батарея", "Battery", "Pin", "电池"), "76%", Color(0xFF34C759), 3),
    )
    val total = rows.size
    val scroll = t * total
    val clipTop = 196f
    val clipBottom = H - 112f
    val rowH = 108f
    val step = ((clipBottom - clipTop - rowH) / 2.65f).coerceIn(88f, 136f)
    val centerY = (clipTop + clipBottom) / 2f

    clipRect(0f, clipTop, W, clipBottom) {
        val items = rows.indices.map { it to oWrapHalf(it - scroll, total) }
            .filter { abs(it.second) < 1.95f }
            .sortedByDescending { abs(it.second) }
        for ((idx, pos) in items) {
            val ap = abs(pos)
            val sx = cos((pos * 0.56f).coerceIn(-1.25f, 1.25f)).coerceAtLeast(0.45f)
            val sy = 1f - 0.09f * ap
            val rowY = centerY + pos * step * 0.94f - rowH / 2f
            val parentA = (1f - 0.34f * ap / 1.95f).coerceIn(0.25f, 1f)
            val row = rows[idx]
            val focused = ap < 0.48f
            withTransform({
                scale(sx, sy, pivot = Offset(630f, rowY + rowH / 2f))
            }) {
                rrect(Color.Black.copy(alpha = 0.35f), 96f, rowY + 8f, 1068f, rowH, 34f)
                rrect(Color(0xFF1C1C1F), 90f, rowY, 1080f, rowH, 34f, 0.98f)
                if (focused) rstroke(OC_BLUE.copy(alpha = 0.55f), 90f, rowY, 1080f, rowH, 34f, 2.5f)
                oCaskIcon(tm, row.icon, 172f, rowY + rowH / 2f, 68f, row.color)
                txt(tm, row.title, 244f, rowY + rowH * 0.20f, 35f, OC_TEXT, FontWeight.SemiBold, maxWidth = 620f)
                txt(tm, row.sub, 244f, rowY + rowH * 0.56f, 27f, OC_MUTED, maxWidth = 620f)
                oChevron(1080f, rowY + rowH / 2f, 32f, OC_MUTED, 0.55f)
                if (parentA < 0.999f) {
                    rrect(Color(0xFF0C0C0F).copy(alpha = (1f - parentA) * 0.85f), 90f, rowY, 1080f, rowH, 34f)
                }
            }
        }
    }

    oPillChip(
        tm,
        pv(lang, "14 стилей · 3D-каскад прокрутки", "14 styles · 3D cask scroll", "14 kiểu · cuộn 3D Cask", "14 种样式 · 3D 桶形滚动"),
        630f,
        H - 40f,
        Color(0xFF222226),
        OC_GREEN,
        pseg(t, 0.12f, 0.28f) * 0.96f,
        check = true,
    )
}

private fun DrawScope.sceneOHomeCylinder(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.66f)
    drawRect(Color.Black.copy(alpha = 0.16f), size = Size(W, H))

    val total = 4
    val scroll = t * total
    val centerY = H * 0.48f
    val cardWBase = 480f
    val cardHBase = (H * 0.60f).coerceIn(286f, 436f)
    val rowsIcons = listOf(
        listOf(AppSlot.Messages, AppSlot.Browser, AppSlot.Gallery),
        listOf(AppSlot.Music, AppSlot.Settings, AppSlot.Clock),
    )
    val dockIcons = listOf(AppSlot.Phone, AppSlot.Messages, AppSlot.Browser, AppSlot.Gallery)
    val pages = (0 until total)
        .map { it to oWrapHalf(it - scroll, total) }
        .filter { abs(it.second) < 1.55f }
        .sortedByDescending { abs(it.second) }

    for ((_, pos) in pages) {
        val ap = abs(pos)
        val sx = (1f - 0.14f * ap).coerceAtLeast(0.55f)
        val cw = cardWBase * sx
        val ch = cardHBase * (1f - 0.055f * ap)
        val cx = 630f + pos * 390f
        val top = centerY - ch / 2f
        val left = cx - cw / 2f
        val clip = Path().apply { addRoundRect(RoundRect(Rect(left, top, left + cw, top + ch), CornerRadius(44f, 44f))) }
        clipPath(clip) {
            oWallThumb(left, top, cw, ch, 44f)
            drawRect(Color.Black.copy(alpha = 0.34f * ap.coerceIn(0f, 1f)), topLeft = Offset(left, top), size = Size(cw, ch))
            txtC(tm, "10:32", cx, top + ch * 0.065f, cw * 0.058f, Color.White, FontWeight.SemiBold, maxWidth = cw * 0.5f, shadow = true)
            val iconS = cw * 0.155f
            rowsIcons.forEachIndexed { rowIdx, list ->
                list.forEachIndexed { col, slot ->
                    val icx = cx + (col - 1) * cw * 0.27f
                    val icy = top + ch * (0.34f + rowIdx * 0.27f)
                    pIcon(tm, slot, icx, icy, iconS)
                }
            }
            dockIcons.forEachIndexed { i, slot ->
                pIcon(tm, slot, cx + (i - 1.5f) * cw * 0.22f, top + ch * 0.85f, iconS * 0.84f)
            }
        }
        rstroke(Color.White.copy(alpha = 0.26f - 0.10f * ap), left, top, cw, ch, 44f, 3f)
        // subtle cylinder highlight on the leading edge
        if (pos < -0.2f) {
            rrect(Color.White.copy(alpha = 0.08f), left + cw * 0.76f, top + 18f, cw * 0.16f, ch - 36f, 28f)
        }
    }

    // Page indicator dots.
    val activeIdx = ((scroll.toInt() % total) + total) % total
    val dotsY = H - 92f
    for (i in 0 until total) {
        val dotCx = 630f + (i - (total - 1) / 2f) * 34f
        drawCircle(
            if (i == activeIdx) OC_TEAL else Color.White.copy(alpha = 0.45f),
            radius = if (i == activeIdx) 9f else 6f,
            center = Offset(dotCx, dotsY),
        )
    }

    oPillChip(
        tm,
        pv(lang, "Цилиндровая прокрутка · 14 стилей", "Cylinder swipe · 14 styles", "Vuốt trang kiểu Cylinder · 14 kiểu", "圆柱翻页 · 14 种样式"),
        630f,
        H - 38f,
        Color(0xFF222226),
        OC_GREEN,
        0.96f,
        check = true,
    )
}

private fun DrawScope.sceneOGraviboard(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H)
    oStatusBar(tm, clock, t, notifSlots = emptyList())

    val cellW = (W - 120f) / 4f
    val startY = H * 0.36f
    val rowStep = H * 0.24f
    val iconSize = (H * 0.135f).coerceIn(74f, 102f)
    val floorY = H * 0.69f
    val slots = listOf(
        AppSlot.Messages, AppSlot.Browser, AppSlot.Gallery, AppSlot.Camera,
        AppSlot.Music, AppSlot.Settings, AppSlot.Clock, AppSlot.Weather,
    )
    val dropStart = 0.13f
    val springStart = 0.76f
    val springEnd = 0.97f
    val shakeA = pseg(t, 0.01f, 0.08f) * (1f - pseg(t, 0.10f, 0.16f))

    slots.forEachIndexed { idx, slot ->
        val col = idx % 4
        val row = idx / 4
        val gx = 60f + cellW * col + cellW / 2f
        val gy = startY + row * rowStep
        val delay = (idx % 4) * 0.012f + row * 0.018f
        val fall = easeIn(pseg(t, dropStart + delay, 0.51f + delay))
        val bounceT = ((t - (0.51f + delay)) / 0.22f).coerceIn(0f, 1f)
        val bounce = if (t > 0.51f + delay) -abs(sin(bounceT * PI * 2f).toFloat()) * 24f * (1f - bounceT) else 0f
        val scatter = (((idx * 37) % 21) - 10) * 0.9f
        val landedX = 60f + (W - 120f) * (idx + 0.5f) / 8f + scatter
        val landedY = floorY + bounce
        val dropX = gx + (landedX - gx) * fall
        val dropY = gy + (landedY - gy) * fall
        val back = easeOutBack(pseg(t, springStart + delay * 0.5f, springEnd))
        val cx = dropX + (gx - dropX) * back
        val cy = dropY + (gy - dropY) * back
        val wiggle = if (shakeA > 0.01f) 5f * shakeA * sin((t * 32f + idx * 0.7f) * PI).toFloat() else 0f
        val settle = 1f - pseg(t, 0.47f + delay, 0.56f + delay)
        val rot = (if (idx % 2 == 0) 1f else -1f) * 34f * fall * settle * (1f - back) + wiggle
        withTransform({ rotate(rot, pivot = Offset(cx + wiggle * 0.4f, cy)) }) {
            pIcon(tm, slot, cx + wiggle * 0.4f, cy, iconSize, 1f - 0.12f * fall * (1f - back))
        }
        val labelA = ((1f - fall) * pseg(back, 0.82f, 1f)).coerceIn(0f, 1f) * 0.95f
        if (labelA > 0.02f) {
            txtC(tm, OriginPreviewAssets.label(slot), cx, cy + iconSize * 0.58f, 24f, Color.White, FontWeight.Medium, labelA, maxWidth = cellW - 16f, shadow = true)
        }
    }

    // Floor shelf under the fallen icons.
    val floorA = pseg(t, 0.34f, 0.50f) * (1f - pseg(t, 0.84f, 0.97f))
    if (floorA > 0.02f) {
        rrect(Color.White.copy(alpha = 0.16f), 60f, floorY + iconSize * 0.56f, W - 120f, 4f, 2f, floorA)
    }

    // Shake motion arcs near the top.
    if (shakeA > 0.02f) {
        val cy = H * 0.21f
        for (side in 0 until 2) {
            val dir = if (side == 0) -1f else 1f
            for (ring in 0 until 2) {
                val rr = 52f + ring * 34f
                val cx = 630f + dir * (rr + 28f)
                drawArc(
                    OC_TEAL.copy(alpha = 0.55f * shakeA * (1f - ring * 0.3f)),
                    if (side == 0) 115f else -65f,
                    130f,
                    false,
                    Offset(cx - rr, cy - rr * 0.72f),
                    Size(rr * 2f, rr * 1.44f),
                    style = Stroke(5f, cap = StrokeCap.Round),
                )
            }
        }
    }

    oPillChip(
        tm,
        pv(lang, "Встряхните — иконки упадут", "Shake to drop icons", "Lắc để thả icon", "摇一摇让图标掉落"),
        630f,
        H - 40f,
        Color(0xFF222226),
        OC_GREEN,
        0.96f,
        check = true,
    )
}

private fun DrawScope.sceneOStatusBarDoubleTap(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H)
    oStatusBar(tm, clock, t, notifSlots = listOf(AppSlot.Messages), speed = "1,2 MB/s")
    oHomeGrid(tm, t, W, H, dim = 0.50f)
    oDock(tm, H, iconAlpha = 0.75f)

    val leftActive = pseg(t, 0.05f, 0.15f) * (1f - easeInOut(pseg(t, 0.36f, 0.46f)))
    val rightActive = pseg(t, 0.49f, 0.59f) * (1f - easeInOut(pseg(t, 0.86f, 0.96f)))

    // Highlight active status bar half.
    if (leftActive > 0.01f) rrect(OC_TEAL.copy(alpha = 0.22f * leftActive), 0f, 18f, 630f, 88f, 44f)
    if (rightActive > 0.01f) rrect(OC_BLUE.copy(alpha = 0.22f * rightActive), 630f, 18f, 630f, 88f, 44f)

    // Double-tap ripples: two quick taps on the left, then two on the right.
    oDoubleTapRipple(t, 0.06f, 190f, 64f, OC_TEAL)
    oDoubleTapRipple(t, 0.18f, 190f, 64f, OC_TEAL)
    oDoubleTapRipple(t, 0.50f, 1050f, 64f, OC_BLUE)
    oDoubleTapRipple(t, 0.62f, 1050f, 64f, OC_BLUE)

    // Magnified callout card.
    val cardW = 1080f
    val cardH = 190f
    val cardX = 90f
    val cardY = (H * 0.46f - cardH / 2f).coerceAtLeast(166f)
    rrect(Color.Black.copy(alpha = 0.35f), cardX + 6f, cardY + 10f, cardW, cardH, 44f)
    rrect(Color(0xFF1C1C1E), cardX, cardY, cardW, cardH, 44f, 0.96f)
    rstroke(Color(0x22FFFFFF), cardX, cardY, cardW, cardH, 44f, 2f)
    drawLine(Color(0x26FFFFFF), Offset(630f, cardY + 26f), Offset(630f, cardY + cardH - 26f), 2f)

    // Left action: lock.
    rrect(OC_TEAL.copy(alpha = 0.18f + 0.12f * leftActive), cardX + 28f, cardY + 34f, 108f, 108f, 32f)
    oLockShape(cardX + 82f, cardY + 88f, 48f, OC_TEAL, 0.95f)
    txt(tm, pv(lang, "Двойной тап слева", "Double-tap left", "Chạm đúp bên trái", "左侧双击"), cardX + 160f, cardY + 38f, 33f, OC_TEXT, FontWeight.SemiBold, maxWidth = 350f)
    txt(tm, pv(lang, "Блокировка экрана", "Lock screen", "Khóa màn hình", "锁定屏幕"), cardX + 160f, cardY + 94f, 25f, OC_TEAL, FontWeight.Medium, maxWidth = 350f)

    // Right action: screenshot / record / flashlight.
    rrect(OC_BLUE.copy(alpha = 0.16f + 0.12f * rightActive), cardX + cardW - 136f, cardY + 34f, 108f, 108f, 32f)
    drawRect(OC_BLUE, topLeft = Offset(cardX + cardW - 110f, cardY + 60f), size = Size(56f, 56f))
    drawRect(Color(0xFF1C1C1E), topLeft = Offset(cardX + cardW - 101f, cardY + 69f), size = Size(38f, 38f))
    drawCircle(OC_BLUE, radius = 10f, center = Offset(cardX + cardW - 82f, cardY + 88f))
    txt(tm, pv(lang, "Двойной тап справа", "Double-tap right", "Chạm đúp bên phải", "右侧双击"), 660f, cardY + 38f, 33f, OC_TEXT, FontWeight.SemiBold, maxWidth = 380f)
    txt(tm, pv(lang, "Скриншот · запись · фонарь", "Screenshot · record · torch", "Chụp · quay · đèn pin", "截屏 · 录屏 · 手电筒"), 660f, cardY + 94f, 24f, OC_BLUE, FontWeight.Medium, maxWidth = 350f)

    // Tap ripple on the callout halves too.
    oDoubleTapRipple(t, 0.09f, cardX + 82f, cardY + 88f, OC_TEAL)
    oDoubleTapRipple(t, 0.21f, cardX + 82f, cardY + 88f, OC_TEAL)
    oDoubleTapRipple(t, 0.53f, cardX + cardW - 82f, cardY + 88f, OC_BLUE)
    oDoubleTapRipple(t, 0.65f, cardX + cardW - 82f, cardY + 88f, OC_BLUE)

    oPillChip(
        tm,
        pv(lang, "Независимые действия слева и справа", "Independent left & right actions", "Hai vùng trái & phải độc lập", "左右两侧独立操作"),
        630f,
        H - 42f,
        Color(0xFF222226),
        OC_GREEN,
        pseg(t, 0.72f, 0.86f) * 0.96f,
        check = true,
    )
}

private fun DrawScope.oBlurredLyricsBackdrop(W: Float, H: Float) {
    val wp = OriginPreviewAssets.blurryWall()
    if (wp != null) {
        val bmp = wp.asAndroidBitmap()
        drawIntoCanvas { canvas ->
            val cover = maxOf((W + 40f) / bmp.width, (H + 40f) / bmp.height)
            val dw = bmp.width * cover
            val dh = bmp.height * cover
            val left = (W - dw) / 2f
            val top = (H - dh) / 2f
            val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG or AndroidPaint.FILTER_BITMAP_FLAG)
            canvas.nativeCanvas.drawBitmap(
                bmp,
                AndroidRect(0, 0, bmp.width, bmp.height),
                AndroidRectF(left, top, left + dw, top + dh),
                paint,
            )
        }
    } else if (OriginPreviewAssets.wall() != null) {
        oWallpaper(W, H, dim = 0.3f, topShade = 0f)
    } else {
        drawRect(
            brush = Brush.verticalGradient(
                listOf(Color(0xFF7A3420), Color(0xFFB86A43), Color(0xFF6D5A4A), Color(0xFF33403B)),
                startY = 0f,
                endY = H,
            ),
            size = Size(W, H),
        )
    }
    // Soft tint so the blurred wallpaper reads like the fullscreen player backdrop.
    drawRect(
        brush = Brush.verticalGradient(
            listOf(Color(0x33140A05), Color(0x1A14100C), Color(0x33202824)),
            startY = 0f,
            endY = H,
        ),
        size = Size(W, H),
    )
}

private fun DrawScope.oCastGlyph(cx: Float, cy: Float, s: Float, color: Color, alpha: Float = 1f) {
    val outline = Path().apply {
        moveTo(cx - s * 0.82f, cy + s * 0.36f)
        lineTo(cx - s * 0.82f, cy - s * 0.84f)
        lineTo(cx + s * 0.82f, cy - s * 0.84f)
        lineTo(cx + s * 0.82f, cy + s * 0.48f)
        lineTo(cx + s * 0.08f, cy + s * 0.48f)
    }
    drawPath(
        outline,
        color,
        style = Stroke(width = s * 0.20f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        alpha = alpha,
    )
    val ox = cx - s * 0.82f
    val oy = cy + s * 0.84f
    drawCircle(color, radius = s * 0.17f, center = Offset(ox, oy), alpha = alpha)
    drawArc(
        color, 270f, 90f, false,
        Offset(ox - s * 0.60f, oy - s * 0.60f), Size(s * 1.20f, s * 1.20f),
        style = Stroke(width = s * 0.20f, cap = StrokeCap.Round), alpha = alpha,
    )
    drawArc(
        color, 270f, 90f, false,
        Offset(ox - s * 1.08f, oy - s * 1.08f), Size(s * 2.16f, s * 2.16f),
        style = Stroke(width = s * 0.20f, cap = StrokeCap.Round), alpha = alpha,
    )
}

private fun DrawScope.oRepeatGlyph(cx: Float, cy: Float, s: Float, color: Color, alpha: Float = 1f) {
    val st = s * 0.20f
    drawLine(color, Offset(cx - s * 0.82f, cy - s * 0.46f), Offset(cx + s * 0.54f, cy - s * 0.46f), st, StrokeCap.Round, alpha = alpha)
    drawLine(color, Offset(cx + s * 0.22f, cy - s * 0.78f), Offset(cx + s * 0.58f, cy - s * 0.46f), st, StrokeCap.Round, alpha = alpha)
    drawLine(color, Offset(cx + s * 0.22f, cy - s * 0.14f), Offset(cx + s * 0.58f, cy - s * 0.46f), st, StrokeCap.Round, alpha = alpha)
    drawLine(color, Offset(cx + s * 0.82f, cy + s * 0.46f), Offset(cx - s * 0.54f, cy + s * 0.46f), st, StrokeCap.Round, alpha = alpha)
    drawLine(color, Offset(cx - s * 0.22f, cy + s * 0.14f), Offset(cx - s * 0.58f, cy + s * 0.46f), st, StrokeCap.Round, alpha = alpha)
    drawLine(color, Offset(cx - s * 0.22f, cy + s * 0.78f), Offset(cx - s * 0.58f, cy + s * 0.46f), st, StrokeCap.Round, alpha = alpha)
}

private fun DrawScope.oHexNutGlyph(cx: Float, cy: Float, s: Float, color: Color, alpha: Float, hole: Color) {
    val p = Path()
    for (i in 0 until 6) {
        val ang = (-90f + i * 60f) * PI.toFloat() / 180f
        val x = cx + cos(ang) * s
        val y = cy + sin(ang) * s
        if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
    }
    p.close()
    drawPath(p, color, alpha = alpha)
    drawCircle(hole, radius = s * 0.34f, center = Offset(cx, cy))
}

private fun DrawScope.oPlaylistGlyph(cx: Float, cy: Float, s: Float) {
    val pink = Color(0xFFFF4F7B)
    val purple = Color(0xFFB35CFF)
    for (i in 0 until 3) {
        rrect(
            pink,
            cx - s * 0.95f,
            cy - s * 0.62f + i * s * 0.42f,
            s * (if (i == 2) 0.50f else 0.72f),
            s * 0.17f,
            s * 0.085f,
        )
    }
    drawCircle(purple, radius = s * 0.27f, center = Offset(cx + s * 0.28f, cy + s * 0.52f))
    drawLine(purple, Offset(cx + s * 0.53f, cy + s * 0.45f), Offset(cx + s * 0.53f, cy - s * 0.50f), s * 0.19f, StrokeCap.Round)
    drawLine(purple, Offset(cx + s * 0.53f, cy - s * 0.50f), Offset(cx + s * 0.93f, cy - s * 0.30f), s * 0.19f, StrokeCap.Round)
    drawLine(purple, Offset(cx + s * 0.53f, cy - s * 0.20f), Offset(cx + s * 0.86f, cy - s * 0.02f), s * 0.19f, StrokeCap.Round)
}

private fun DrawScope.oSkipBackGlyph(cx: Float, cy: Float, s: Float, color: Color) {
    rrect(color, cx - s * 1.08f, cy - s * 0.90f, s * 0.30f, s * 1.80f, s * 0.15f)
    val p = Path().apply {
        moveTo(cx + s * 0.95f, cy - s * 0.95f)
        lineTo(cx + s * 0.95f, cy + s * 0.95f)
        lineTo(cx - s * 0.62f, cy)
        close()
    }
    drawPath(p, color)
}

private fun DrawScope.oSkipForwardGlyph(cx: Float, cy: Float, s: Float, color: Color) {
    rrect(color, cx + s * 0.78f, cy - s * 0.90f, s * 0.30f, s * 1.80f, s * 0.15f)
    val p = Path().apply {
        moveTo(cx - s * 0.95f, cy - s * 0.95f)
        lineTo(cx - s * 0.95f, cy + s * 0.95f)
        lineTo(cx + s * 0.62f, cy)
        close()
    }
    drawPath(p, color)
}

private fun DrawScope.oPlayGlyph(cx: Float, cy: Float, s: Float, color: Color) {
    val p = Path().apply {
        moveTo(cx - s * 0.85f, cy - s * 0.95f)
        lineTo(cx + s * 1.02f, cy)
        lineTo(cx - s * 0.85f, cy + s * 0.95f)
        close()
    }
    drawPath(p, color)
    drawPath(p, color, style = Stroke(width = s * 0.16f, join = StrokeJoin.Round))
}

private fun DrawScope.oHeartGlyph(cx: Float, cy: Float, s: Float, color: Color) {
    val p = Path().apply {
        moveTo(cx, cy + s * 0.92f)
        cubicTo(cx - s * 1.30f, cy + s * 0.18f, cx - s * 1.24f, cy - s * 0.92f, cx - s * 0.54f, cy - s * 0.92f)
        cubicTo(cx - s * 0.20f, cy - s * 0.92f, cx, cy - s * 0.56f, cx, cy - s * 0.36f)
        cubicTo(cx, cy - s * 0.56f, cx + s * 0.20f, cy - s * 0.92f, cx + s * 0.54f, cy - s * 0.92f)
        cubicTo(cx + s * 1.24f, cy - s * 0.92f, cx + s * 1.30f, cy + s * 0.18f, cx, cy + s * 0.92f)
        close()
    }
    drawPath(p, color, style = Stroke(width = s * 0.22f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.sceneOPlayerLyrics(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oBlurredLyricsBackdrop(W, H)

    val cw = 1000f
    val cardX = (W - cw) / 2f
    val cardY = 14f
    val cardBottom = H - 42f
    val ch = (cardBottom - cardY).coerceAtLeast(240f)
    val s = (ch / 520f).coerceIn(0.72f, 1f)
    val cr = 78f

    // Black rounded fullscreen player card.
    rrect(Color.Black.copy(alpha = 0.38f), cardX + 6f, cardY + 12f, cw, ch, cr)
    rrect(Color(0xFF050505), cardX, cardY, cw, ch, cr)
    rstroke(Color.White.copy(alpha = 0.07f), cardX, cardY, cw, ch, cr, 2f)

    // Top row icons: cast, repeat, settings nut.
    val iconY = cardY + 46f * s
    oCastGlyph(cardX + 108f, iconY, 21f * s, Color.White, 0.86f)
    oRepeatGlyph(cardX + 264f, iconY, 20f * s, Color(0xFF8E8E93), 0.78f)
    oHexNutGlyph(cardX + 892f, iconY, 21f * s, Color(0xFFD1D1D6), 0.86f, Color(0xFF050505))

    // Song title.
    val titleY = cardY + 82f * s
    txt(tm, "Magnetic", cardX + 56f, titleY, 62f * s, Color.White, FontWeight.Bold)

    // Vertical bands: title above the lyrics, progress + controls below.
    val clipTop = titleY + 64f * s
    val barY = cardY + ch - 132f * s
    val clipBottom = barY - 16f * s

    // Synced lyrics: the current line stays centered while the list scrolls up.
    val lrcX = cardX + 56f
    val lrcCenter = (clipTop + clipBottom) / 2f
    val lineH = 56f * s
    val lines = listOf(
        "Ooh, ooh",
        "♪",
        "Pull me close, magnetic",
        "♪",
        "Ooh, ooh, ooh",
        "Pull me close, magnetic",
    )
    val scroll = t * lines.size
    val base = scroll.toInt()
    val frac = scroll - base
    if (clipBottom > clipTop) {
        clipRect(left = cardX + 40f, top = clipTop, right = cardX + cw - 40f, bottom = clipBottom) {
            for (k in -3..3) {
                val pos = k - frac
                val dist = abs(pos)
                if (dist > 3.05f) continue
                val idx = ((base + k) % lines.size + lines.size) % lines.size
                val yc = lrcCenter + pos * lineH
                val fadeTop = ((yc - clipTop) / (30f * s)).coerceIn(0f, 1f)
                val fadeBottom = ((clipBottom - yc) / (30f * s)).coerceIn(0f, 1f)
                val edge = minOf(fadeTop, fadeBottom)
                if (edge <= 0.01f) continue
                val n = (1f - (dist / 3.2f)).coerceIn(0f, 1f)
                val focus = (1f - dist).coerceIn(0f, 1f)
                val alpha = (0.10f + 0.90f * n * n) * edge
                val size = (40f + 10f * focus) * s
                val textY = yc - size * 0.62f
                val weight = if (focus > 0.55f) FontWeight.SemiBold else FontWeight.Normal
                txt(
                    tm,
                    lines[idx],
                    lrcX,
                    textY,
                    size,
                    if (focus > 0.55f) Color(0xFFF5F5F7) else Color(0xFFB0B0B5),
                    weight,
                    alpha,
                    maxWidth = cw - 112f,
                )
            }
        }
    }

    // Progress bar + elapsed / total time.
    val progress = 0.25f + 0.07f * t
    val barX = cardX + 56f
    val barW = cw - 112f
    val barH = 7f * s
    rrect(Color(0xFF3A3A3C), barX, barY, barW, barH, barH / 2f)
    rrect(Color.White, barX, barY, barW * progress, barH, barH / 2f)
    drawCircle(Color.White, radius = 9.5f * s, center = Offset(barX + barW * progress, barY + barH / 2f))
    val totalSec = 181
    val curSec = (totalSec * progress).roundToInt().coerceAtMost(totalSec)
    val timeY = barY + 15f * s
    txt(tm, "%02d:%02d".format(curSec / 60, curSec % 60), barX, timeY, 25f * s, Color(0xFF98989F), FontWeight.Medium)
    txtR(tm, "%02d:%02d".format(totalSec / 60, totalSec % 60), barX + barW, timeY, 25f * s, Color(0xFF98989F), FontWeight.Medium)

    // Playback controls.
    val ctrlY = cardY + ch - 44f * s
    drawCircle(Color(0xFF17171A), radius = 30f * s, center = Offset(cardX + 120f, ctrlY))
    oPlaylistGlyph(cardX + 120f, ctrlY, 18f * s)
    oSkipBackGlyph(cardX + 310f, ctrlY, 20f * s, Color(0xFFF2F2F7))
    val playPulse = 1f + 0.04f * pwave(t, 2f)
    oPlayGlyph(cardX + 500f, ctrlY, 21f * s * playPulse, Color(0xFFE8573D))
    oSkipForwardGlyph(cardX + 690f, ctrlY, 20f * s, Color(0xFFF2F2F7))
    oHeartGlyph(cardX + 870f, ctrlY, 18f * s, Color(0xFF9A9A9F))

    // Gesture bar below the card.
    rrect(Color.White.copy(alpha = 0.72f), W / 2f - 130f, H - 25f, 260f, 9f, 4.5f)
}

private fun DrawScope.sceneOVolteVowifi(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    drawRect(OC_BG, size = Size(W, H))
    oStatusBar(tm, clock, t, notifSlots = emptyList(), islandAlpha = 0f)
    oChevron(72f, 124f, 38f, OC_TEXT, 0.9f, left = true)
    txt(tm, pv(lang, "Мобильная сеть", "Mobile network", "Mạng di động", "移动网络"), 60f, 146f, 58f, OC_TEXT, FontWeight.Bold, maxWidth = 1120f)

    // SIM summary.
    val cardY = 244f
    rrect(OC_CARD, 48f, cardY, 1164f, 146f, 40f)
    oSignalBars(102f, cardY + 96f, 58f, 46f, OC_GREEN)
    txt(tm, "SIM 1 · 5G", 194f, cardY + 28f, 34f, OC_TEXT, FontWeight.SemiBold)
    txt(tm, pv(lang, "Мобильный интернет включён", "Mobile data on", "Dữ liệu di động đang bật", "移动数据已开启"), 194f, cardY + 80f, 26f, OC_MUTED, maxWidth = 920f)

    val p1 = (easeInOut(pseg(t, 0.06f, 0.24f)) - easeInOut(pseg(t, 0.72f, 0.88f))).coerceIn(0f, 1f)
    val p2 = (easeInOut(pseg(t, 0.34f, 0.52f)) - easeInOut(pseg(t, 0.84f, 0.97f))).coerceIn(0f, 1f)
    val r1y = 430f
    rrect(OC_CARD, 48f, r1y, 1164f, 170f, 40f)
    txt(tm, "VoLTE", 100f, r1y + 32f, 38f, OC_TEXT, FontWeight.SemiBold)
    txt(tm, pv(lang, "Звонки через 4G/LTE", "Calls over 4G/LTE", "Gọi qua 4G/LTE", "通过 4G/LTE 通话"), 100f, r1y + 92f, 26f, OC_MUTED)
    oSwitch(1052f, r1y + 85f, p1 > 0.5f, p1, tint = OC_GREEN)
    if (p1 > 0.5f) oCheck(944f, r1y + 84f, 14f, OC_GREEN, 5f, 0.85f) else oCross(944f, r1y + 84f, 12f, OC_MUTED, 5f, 0.6f)

    val r2y = 636f
    rrect(OC_CARD, 48f, r2y, 1164f, 170f, 40f)
    txt(tm, pv(lang, "Вызовы по Wi-Fi", "Wi-Fi Calling", "Gọi qua Wi-Fi", "Wi-Fi 通话"), 100f, r2y + 32f, 38f, OC_TEXT, FontWeight.SemiBold, maxWidth = 760f)
    txt(tm, pv(lang, "Звонки по Wi-Fi (VoWiFi)", "Calls over Wi-Fi (VoWiFi)", "Gọi qua Wi-Fi (VoWiFi)", "通过 Wi-Fi 通话 (VoWiFi)"), 100f, r2y + 92f, 26f, OC_MUTED)
    oSwitch(1052f, r2y + 85f, p2 > 0.5f, p2, tint = OC_TEAL)
    if (p2 > 0.5f) oCheck(944f, r2y + 84f, 14f, OC_TEAL, 5f, 0.85f) else oCross(944f, r2y + 84f, 12f, OC_MUTED, 5f, 0.6f)

    // Real IMS status strip.
    val chipA = pseg(t, 0.5f, 0.66f).coerceIn(0f, 1f)
    rrect(Color(0xFF1C1C1E), 48f, 850f, 1164f, 118f, 36f, chipA)
    oWifiArc(130f, 932f, 30f, OC_TEAL, chipA)
    oSignalBars(180f, 942f, 50f, 38f, OC_GREEN, chipA)
    txt(tm, pv(lang, "Состояние берётся из IMS", "State comes from IMS", "Trạng thái lấy từ IMS", "状态来自 IMS"), 270f, 884f, 30f, OC_TEXT, FontWeight.SemiBold, chipA, maxWidth = 880f)
    oPillChip(tm, pv(lang, "Реальные переключатели", "Real switches", "Công tắc thật", "真实开关"), 630f, H - 44f, Color(0xFF222226), OC_GREEN, chipA * 0.95f, check = true)
}

private fun DrawScope.sceneOLauncherGenie(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.30f)
    oStatusBar(tm, clock, t, notifSlots = emptyList())
    oHomeGrid(tm, t, W, H, dim = 0.22f)
    oDock(tm, H, iconAlpha = 0.55f)

    // Genie warp: app expands from its desktop icon with a curved funnel trail.
    val p = (easeInOut(pseg(t, 0.06f, 0.46f)) - easeInOut(pseg(t, 0.74f, 0.95f))).coerceIn(0f, 1f)
    val iconX = 202f
    val iconY = 310f
    val cx = iconX + (630f - iconX) * p
    val cy = iconY + (1220f - iconY) * p
    val cw = 136f + (900f - 136f) * p
    val ch = 136f + (1260f - 136f) * p
    val left = cx - cw / 2f
    val right = cx + cw / 2f
    val topY = cy - ch / 2f

    // Funnel trail curves from the desktop icon to the expanding app card.
    val trailA = (1f - p * 0.55f).coerceIn(0.25f, 1f)
    for (i in 0 until 4) {
        val k = 1f - i * 0.14f
        val path = Path().apply {
            moveTo(iconX - 58f, iconY)
            cubicTo(left, iconY, left, topY, left, cy - ch * 0.22f)
            moveTo(iconX + 58f, iconY)
            cubicTo(right, iconY, right, topY, right, cy - ch * 0.22f)
        }
        drawPath(path, OC_TEAL.copy(alpha = 0.10f * trailA * (1f - i * 0.18f)), style = Stroke(width = 46f - i * 8f, cap = StrokeCap.Round))
    }
    // Ghost frames trailing behind the warping card.
    for (i in 1..4) {
        val gp = (p - i * 0.09f).coerceIn(0f, 1f)
        if (gp <= 0.01f) continue
        val gcx = iconX + (630f - iconX) * gp
        val gcy = iconY + (1220f - iconY) * gp
        val gcw = 136f + (900f - 136f) * gp
        val gch = 136f + (1260f - 136f) * gp
        rrect(OC_GREEN.copy(alpha = 0.14f / i), gcx - gcw / 2f, gcy - gch / 2f, gcw, gch, 44f)
    }

    // App card (Messages).
    rrect(Color.Black.copy(alpha = 0.30f), left + 8f, topY + 14f, cw, ch, 46f, p)
    rrect(OC_CARD, left, topY, cw, ch, 46f, 1f)
    rstroke(Color(0x33FFFFFF), left, topY, cw, ch, 46f, 2f)
    val headerA = pseg(p, 0.28f, 0.6f)
    pIcon(tm, AppSlot.Messages, left + 46f + 26f * p, topY + 40f + 26f * p, 44f + 18f * p, 0.95f)
    txt(tm, OriginPreviewAssets.label(AppSlot.Messages), left + 104f, topY + 42f, 26f + 10f * p, OC_TEXT, FontWeight.SemiBold, headerA, maxWidth = cw - 150f)
    if (headerA > 0.05f) {
        rrect(Color(0xFF2C2C2E), left + 28f, topY + 130f, cw * 0.55f, 64f, 26f, headerA)
        txt(tm, pv(lang, "Привет!", "Hi there!", "Xin chào!", "你好！"), left + 52f, topY + 146f, 28f, OC_TEXT, FontWeight.Normal, headerA, maxWidth = cw * 0.5f)
        rrect(OC_GREEN, right - cw * 0.46f, topY + 226f, cw * 0.40f, 62f, 26f, headerA * 0.95f)
        txt(tm, pv(lang, "Открыто", "Opened", "Đã mở", "已打开"), right - cw * 0.44f, topY + 242f, 26f, Color.White, FontWeight.SemiBold, headerA, maxWidth = cw * 0.36f)
    }
    // Genie label.
    oPillChip(tm, pv(lang, "Genie 120 Гц · GPU", "Genie 120fps · GPU", "Genie 120fps · GPU", "Genie 120fps · GPU"), 630f, H - 44f, Color(0xFF222226), OC_TEAL, 0.90f)
}

private fun DrawScope.sceneOCorePatch(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    drawRect(OC_BG, size = Size(W, H))
    oStatusBar(tm, clock, t, notifSlots = emptyList(), islandAlpha = 0f)
    oChevron(72f, 124f, 38f, OC_TEXT, 0.9f, left = true)
    txt(tm, pv(lang, "Установка APK", "APK install", "Cài đặt APK", "安装 APK"), 60f, 146f, 58f, OC_TEXT, FontWeight.Bold, maxWidth = 1100f)

    // APK card.
    val cardY = 250f
    rrect(OC_CARD, 48f, cardY, 1164f, 180f, 40f)
    val ix = 96f
    val iy = cardY + 38f
    rrect(Brush.linearGradient(listOf(Color(0xFF4D7CFE), Color(0xFF7B4DFF)), start = Offset(ix, iy), end = Offset(ix + 104f, iy + 104f)), ix, iy, 104f, 104f, 28f)
    rrect(Color.White.copy(alpha = 0.95f), ix + 28f, iy + 34f, 48f, 13f, 6.5f)
    rrect(Color.White.copy(alpha = 0.75f), ix + 28f, iy + 56f, 34f, 11f, 5.5f)
    txt(tm, pv(lang, "Приложение.apk", "App.apk", "Ứng dụng.apk", "应用.apk"), 236f, cardY + 44f, 36f, OC_TEXT, FontWeight.SemiBold, maxWidth = 760f)
    txt(tm, "v2.0.0 · minSdk 21", 236f, cardY + 96f, 26f, OC_MUTED, maxWidth = 760f)
    oCheck(1110f, cardY + 88f, 28f, OC_GREEN, 8f)

    // Bypass rows.
    val rows = listOf(
        pv(lang, "Проверка подписи", "Signature verification", "Kiểm tra chữ ký", "签名校验"),
        pv(lang, "Запрет даунгрейда", "Downgrade block", "Chặn hạ cấp", "降级限制"),
        pv(lang, "Несовпадение дайджеста", "Digest mismatch", "Sai digest", "摘要不一致"),
        pv(lang, "minSdk и Play Protect", "minSdk & Play Protect", "minSdk & Play Protect", "minSdk 与 Play Protect"),
    )
    val listY = 474f
    rrect(OC_CARD, 48f, listY, 1164f, 560f, 40f)
    rows.forEachIndexed { i, label ->
        val ry = listY + 32f + i * 128f
        val on = easeOut(pseg(t, 0.12f + i * 0.12f, 0.26f + i * 0.12f))
        rrect(OC_GREEN.copy(alpha = 0.16f * on), 88f, ry, 72f, 72f, 36f, 0.15f + 0.85f * on)
        oCheck(124f, ry + 36f, 18f, OC_GREEN, 6f, on)
        txt(tm, label, 190f, ry + 12f, 33f, OC_TEXT, FontWeight.Medium, 0.45f + 0.55f * on, maxWidth = 800f)
        txt(tm, pv(lang, "Обход активен", "Bypass active", "Đã bỏ qua", "已绕过"), 1064f, ry + 18f, 24f, OC_GREEN, FontWeight.Medium, on, maxWidth = 220f)
        if (i < rows.size - 1) drawRect(OC_LINE, Offset(190f, ry + 102f), Size(960f, 2f))
    }

    // Install progress.
    val prog = easeInOut(pseg(t, 0.62f, 0.88f))
    rrect(OC_BLUE.copy(alpha = 0.2f), 48f, 1070f, 1164f, 96f, 34f)
    rrect(OC_BLUE, 48f, 1070f, (1164f * prog).coerceAtLeast(34f), 96f, 34f, 0.9f)
    txtC(tm, if (prog < 0.99f) pv(lang, "Установка…", "Installing…", "Đang cài đặt…", "正在安装…") else pv(lang, "Установлено", "Installed", "Đã cài đặt", "已安装"), 630f, 1094f, 32f, Color.White, FontWeight.SemiBold)
    oPillChip(tm, pv(lang, "Проверки обойдены", "Checks bypassed", "Đã bỏ qua kiểm tra", "已绕过校验"), 630f, H - 44f, Color(0xFF222226), OC_GREEN, prog * 0.95f, check = true)
}

private fun DrawScope.sceneOInstallerLocker(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    drawRect(OC_BG, size = Size(W, H))
    oStatusBar(tm, clock, t, notifSlots = emptyList(), islandAlpha = 0f)
    oChevron(72f, 124f, 38f, OC_TEXT, 0.9f, left = true)
    txt(tm, pv(lang, "Установка приложений", "App installation", "Cài đặt ứng dụng", "应用安装"), 60f, 146f, 58f, OC_TEXT, FontWeight.Bold, maxWidth = 1120f)

    // Incoming install request.
    val cardY = 260f
    rrect(OC_CARD, 48f, cardY, 1164f, 220f, 44f)
    val ix = 96f
    val iy = cardY + 52f
    rrect(Brush.linearGradient(listOf(Color(0xFF4D7CFE), Color(0xFF7B4DFF)), start = Offset(ix, iy), end = Offset(ix + 112f, iy + 112f)), ix, iy, 112f, 112f, 30f)
    rrect(Color.White.copy(alpha = 0.95f), ix + 30f, iy + 36f, 52f, 14f, 7f)
    rrect(Color.White.copy(alpha = 0.75f), ix + 30f, iy + 60f, 36f, 12f, 6f)
    txt(tm, pv(lang, "Запрос на установку", "Install request", "Yêu cầu cài đặt", "安装请求"), 244f, cardY + 44f, 26f, OC_MUTED)
    txt(tm, pv(lang, "Приложение.apk", "App.apk", "Ứng dụng.apk", "应用.apk"), 244f, cardY + 88f, 38f, OC_TEXT, FontWeight.SemiBold, maxWidth = 720f)
    txt(tm, "Session · CONFIRM_INSTALL", 244f, cardY + 148f, 24f, OC_MUTED, maxWidth = 760f)
    // Lock badge.
    drawCircle(OC_ORANGE.copy(alpha = 0.18f), radius = 55f, center = Offset(1108f, cardY + 110f))
    oLockShape(1108f, cardY + 110f, 38f, OC_ORANGE)

    // Redirect arrow.
    val flow = (0.5f + 0.5f * pwave(t, 1f)).coerceIn(0f, 1f)
    val arrowY = 590f
    for (i in 0 until 3) {
        val a = (0.30f + 0.45f * (1f - kotlin.math.abs(flow - i / 2f))).coerceIn(0f, 1f)
        val ax = 630f - 70f + i * 70f
        val up = Path().apply {
            moveTo(ax - 14f, arrowY - 12f)
            lineTo(ax, arrowY)
            lineTo(ax - 14f, arrowY + 12f)
        }
        drawPath(up, OC_BLUE.copy(alpha = a), style = Stroke(7f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }

    // Selected installer card.
    val selY = 676f
    rrect(OC_CARD, 48f, selY, 1164f, 250f, 44f)
    rstroke(OC_BLUE.copy(alpha = 0.65f), 48f, selY, 1164f, 250f, 44f, 3f)
    val sx = 104f
    val sy = selY + 64f
    rrect(OC_BLUE, sx, sy, 120f, 120f, 34f)
    // package glyph
    drawLine(Color.White, Offset(sx + 34f, sy + 60f), Offset(sx + 86f, sy + 60f), 10f, StrokeCap.Round)
    drawLine(Color.White, Offset(sx + 60f, sy + 34f), Offset(sx + 60f, sy + 86f), 10f, StrokeCap.Round)
    txt(tm, pv(lang, "Выбранный установщик", "Preferred installer", "Trình cài đặt đã chọn", "首选安装器"), 260f, selY + 44f, 26f, OC_MUTED)
    txt(tm, "Aurora Store", 260f, selY + 92f, 42f, OC_TEXT, FontWeight.SemiBold, maxWidth = 720f)
    txt(tm, pv(lang, "Установка перенаправлена", "Install redirected", "Đã chuyển hướng cài đặt", "安装已重定向"), 260f, selY + 164f, 27f, OC_GREEN, FontWeight.Medium, maxWidth = 760f)
    oCheck(1108f, selY + 125f, 32f, OC_GREEN, 9f)

    // Uninstall option.
    val uy = 970f
    rrect(Color(0xFF1C1C1E), 48f, uy, 1164f, 96f, 34f)
    txt(tm, pv(lang, "Удаление приложений", "App uninstall", "Gỡ cài đặt ứng dụng", "卸载应用"), 100f, uy + 28f, 30f, OC_TEXT, FontWeight.Medium)
    val uOn = easeInOut(pseg(t, 0.35f, 0.55f))
    oSwitch(1052f, uy + 48f, uOn > 0.5f, uOn, w = 86f, h = 50f, tint = OC_GREEN)

    oPillChip(tm, pv(lang, "Установщик заблокирован", "Installer locked", "Đã khóa trình cài đặt", "安装器已锁定"), 630f, H - 44f, Color(0xFF222226), OC_GREEN, pseg(t, 0.5f, 0.68f) * 0.95f, check = true)
}

private fun DrawScope.sceneOGeneric(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    drawRect(OC_BG, size = Size(W, H))
    oStatusBar(tm, clock, t, notifSlots = emptyList(), islandAlpha = 0f)
    oChevron(72f, 124f, 38f, OC_TEXT, 0.9f, left = true)
    txt(tm, pv(lang, "Настройки", "Settings", "Cài đặt", "设置"), 60f, 146f, 58f, OC_TEXT, FontWeight.Bold)
    val flip = easeInOut(pseg(t, 0.2f, 0.48f))
    val on = flip > 0.5f
    val cardY = 240f
    rrect(OC_CARD, 48f, cardY, 1164f, 220f, 48f)
    pIcon(tm, AppSlot.Settings, 122f, cardY + 82f, 78f)
    txt(tm, pv(lang, "Функция включена", "Feature enabled", "Đã bật tính năng", "功能已开启"), 188f, cardY + 40f, 36f, OC_TEXT, FontWeight.SemiBold, maxWidth = 720f)
    txt(tm, pv(lang, "Применяется сразу", "Applied instantly", "Áp dụng ngay", "立即生效"), 188f, cardY + 88f, 27f, OC_MUTED)
    oSwitch(1084f, cardY + 82f, on, flip)
    drawRect(OC_LINE, Offset(188f, cardY + 142f), Size(980f, 2f))
    txt(tm, pv(lang, "Системная функция активна", "System feature is active", "Tính năng hệ thống đang hoạt động", "系统功能已生效"), 188f, cardY + 162f, 28f, OC_MUTED, maxWidth = 940f)
    oPillChip(tm, pv(lang, "Работает в системе", "Working in the system", "Đang hoạt động trong hệ thống", "已在系统中生效"), 630f, H - 36f, Color(0xFF222226), OC_GREEN, pseg(t, 0.5f, 0.66f) * 0.95f, check = true)
}


/* ------------------------------------------------------------------------- */
/* Preview scenes for fork-only and upstream 3.5.0 features                  */
/* ------------------------------------------------------------------------- */

private data class AdminAppRow(val letter: String, val color: Color, val title: String, val sub: String)

private fun DrawScope.oPvBluetooth(cx: Float, cy: Float, s: Float, color: Color, alpha: Float = 1f) {
    val p = Path().apply {
        moveTo(cx, cy - s)
        lineTo(cx + s * 0.58f, cy - s * 0.46f)
        lineTo(cx - s * 0.46f, cy + s * 0.46f)
        moveTo(cx, cy - s)
        lineTo(cx, cy + s)
        moveTo(cx + s * 0.58f, cy - s * 0.46f)
        lineTo(cx - s * 0.46f, cy - s * 0.46f)
        lineTo(cx + s * 0.46f, cy + s * 0.46f)
        lineTo(cx, cy + s)
    }
    drawPath(p, color.copy(alpha = color.alpha * alpha), style = Stroke(width = s * 0.17f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.oPvFlashlight(cx: Float, cy: Float, s: Float, color: Color, alpha: Float = 1f) {
    val p = Path().apply {
        moveTo(cx - s * 0.44f, cy - s * 0.72f)
        lineTo(cx + s * 0.44f, cy - s * 0.72f)
        lineTo(cx + s * 0.66f, cy - s * 0.34f)
        lineTo(cx + s * 0.28f, cy - s * 0.14f)
        lineTo(cx + s * 0.28f, cy + s * 0.72f)
        lineTo(cx - s * 0.28f, cy + s * 0.72f)
        lineTo(cx - s * 0.28f, cy - s * 0.14f)
        lineTo(cx - s * 0.66f, cy - s * 0.34f)
        close()
    }
    drawPath(p, color.copy(alpha = color.alpha * alpha))
    drawLine(Color.White.copy(alpha = 0.35f * alpha), Offset(cx - s * 0.26f, cy + s * 0.05f), Offset(cx - s * 0.26f, cy + s * 0.55f), s * 0.09f, StrokeCap.Round)
}

private fun DrawScope.oPvGoogleG(cx: Float, cy: Float, r: Float, alpha: Float = 1f) {
    val sw = r * 0.42f
    val box = Offset(cx - r, cy - r)
    val size = Size(r * 2f, r * 2f)
    drawArc(OC_BLUE, -42f, 84f, false, box, size, style = Stroke(sw, cap = StrokeCap.Butt), alpha = alpha)
    drawArc(OC_RED, 42f, 64f, false, box, size, style = Stroke(sw, cap = StrokeCap.Butt), alpha = alpha)
    drawArc(OC_YELLOW, 106f, 62f, false, box, size, style = Stroke(sw, cap = StrokeCap.Butt), alpha = alpha)
    drawArc(OC_GREEN, 168f, 108f, false, box, size, style = Stroke(sw, cap = StrokeCap.Butt), alpha = alpha)
    rrect(OC_BLUE, cx - r * 0.06f, cy - sw * 0.5f, r * 1.02f, sw, sw * 0.2f, alpha)
}

private fun DrawScope.sceneOYandexMapsIsland(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.42f)
    oStatusBar(tm, clock, t, notifSlots = emptyList(), islandAlpha = 0f)
    oHomeGrid(tm, t, W, H, dim = 0.36f, startY = 430f, rowStep = 128f, iconSize = 86f, showLabels = false)
    val enter = easeOut(pseg(t, 0.04f, 0.24f))
    // Compact island pill with the Maps icon and next maneuver distance.
    rrect(Color.Black.copy(alpha = 0.3f * enter), 630f - 110f, 34f, 220f, 76f, 38f, enter)
    rrect(Color(0xFF050505), 630f - 110f, 26f, 220f, 76f, 38f, 0.99f * enter)
    pIcon(tm, AppSlot.Maps, 630f - 68f, 64f, 46f, enter)
    txt(tm, pv(lang, "300 м", "300 m", "300 m", "300 米"), 630f - 32f, 45f, 30f, OC_TEXT, FontWeight.SemiBold, enter)

    val cardA = easeOut(pseg(t, 0.08f, 0.30f))
    val cardY = 124f - (1f - cardA) * 70f
    rrect(Color.Black.copy(alpha = 0.28f * cardA), 48f, cardY + 10f, 1164f, 296f, 54f)
    rrect(Color(0xFF1B1D22), 48f, cardY, 1164f, 296f, 54f, 0.98f * cardA)
    rstroke(OC_BLUE.copy(alpha = 0.5f * cardA), 48f, cardY, 1164f, 296f, 54f, 3f, cardA)
    // Turn arrow badge.
    drawCircle(OC_BLUE, radius = 50f, center = Offset(142f, cardY + 86f), alpha = cardA)
    val arrow = Path().apply {
        moveTo(142f, cardY + 114f)
        lineTo(142f, cardY + 76f)
        quadraticBezierTo(142f, cardY + 60f, 158f, cardY + 60f)
        lineTo(176f, cardY + 60f)
        moveTo(164f, cardY + 46f)
        lineTo(180f, cardY + 60f)
        lineTo(164f, cardY + 74f)
    }
    drawPath(arrow, Color.White, style = Stroke(width = 8f, cap = StrokeCap.Round, join = StrokeJoin.Round), alpha = cardA)
    txt(tm, pv(lang, "300 м", "300 m", "300 m", "300 米"), 218f, cardY + 34f, 66f, OC_TEXT, FontWeight.Bold, cardA)
    txt(tm, pv(lang, "Поверните направо", "Turn right", "Rẽ phải", "右转"), 218f, cardY + 116f, 32f, Color(0xFFD1D1D6), FontWeight.Medium, cardA, maxWidth = 560f)
    // ETA / distance on the right.
    txtR(tm, "12 " + pv(lang, "мин", "min", "phút", "分钟"), 1168f, cardY + 38f, 48f, OC_GREEN, FontWeight.Bold, cardA)
    txtR(tm, "4,2 " + pv(lang, "км", "km", "km", "公里"), 1168f, cardY + 102f, 30f, OC_MUTED, FontWeight.Medium, cardA)
    // Lane guidance.
    val laneY = cardY + 178f
    val laneH = 70f
    val lanes = 4
    for (i in 0 until lanes) {
        val lx = 108f + i * 94f
        val activeLane = i == 2
        rrect(if (activeLane) Color(0xFF223A63) else Color(0xFF262830), lx, laneY, 80f, laneH, 20f, cardA)
        if (activeLane) rstroke(OC_BLUE, lx, laneY, 80f, laneH, 20f, 2.5f, cardA)
        val ax = lx + 40f
        val ac = if (activeLane) Color.White else OC_MUTED
        val ap = Path().apply {
            moveTo(ax, laneY + 50f)
            lineTo(ax, laneY + 28f)
            if (i == 1) {
                moveTo(ax - 10f, laneY + 38f)
                lineTo(ax, laneY + 26f)
                lineTo(ax + 10f, laneY + 38f)
            } else if (i == 2) {
                moveTo(ax, laneY + 28f)
                quadraticBezierTo(ax, laneY + 18f, ax + 10f, laneY + 18f)
                lineTo(ax + 14f, laneY + 18f)
            } else if (i == 0) {
                moveTo(ax - 8f, laneY + 36f)
                lineTo(ax, laneY + 22f)
                lineTo(ax + 8f, laneY + 36f)
            } else {
                moveTo(ax - 12f, laneY + 24f)
                lineTo(ax, laneY + 24f)
                lineTo(ax, laneY + 46f)
                lineTo(ax - 8f, laneY + 38f)
                moveTo(ax, laneY + 46f)
                lineTo(ax + 8f, laneY + 38f)
            }
        }
        drawPath(ap, ac, style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round), alpha = cardA * 0.9f)
    }
    // Traffic light indicator.
    val tlX = 548f
    rrect(Color(0xFF101114), tlX, laneY - 4f, 62f, 78f, 20f, cardA)
    drawCircle(OC_RED.copy(alpha = 0.35f), radius = 9f, center = Offset(tlX + 31f, laneY + 14f), alpha = cardA)
    drawCircle(OC_YELLOW.copy(alpha = 0.35f), radius = 9f, center = Offset(tlX + 31f, laneY + 35f), alpha = cardA)
    val greenPulse = 0.75f + 0.25f * pwave(t, 1.5f)
    drawCircle(OC_GREEN.copy(alpha = greenPulse), radius = 9f, center = Offset(tlX + 31f, laneY + 56f), alpha = cardA)
    // Route progress line with car dot.
    val rx = 660f
    val ry = laneY + 36f
    val rw = 480f
    rrect(Color(0xFF33363E), rx, ry - 7f, rw, 14f, 7f, cardA)
    val prog = 0.30f + 0.55f * pwave(t, 0.5f)
    rrect(OC_BLUE, rx, ry - 7f, rw * prog, 14f, 7f, 0.95f * cardA)
    drawCircle(Color.White, radius = 16f, center = Offset(rx + rw * prog, ry), alpha = cardA)
    drawCircle(OC_BLUE, radius = 9f, center = Offset(rx + rw * prog, ry), alpha = cardA)
    txt(tm, pv(lang, "Яндекс Навигатор", "Yandex Navigator", "Yandex Navigator", "Yandex 导航"), rx, laneY - 38f, 24f, OC_MUTED, FontWeight.Medium, cardA)

    oPillChip(tm, pv(lang, "Подсказки Яндекс Карт на Острове", "Yandex Maps hints in the island", "Gợi ý Yandex Maps trên đảo", "Yandex 地图导航上岛"), 630f, H - 46f, Color(0xFF222226), OC_GREEN, pseg(t, 0.46f, 0.62f) * 0.96f, check = true, slot = AppSlot.Maps)
}

private fun DrawScope.sceneOGoogleFeed(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.18f)
    oStatusBar(tm, clock, t, notifSlots = emptyList())
    oHomeGrid(tm, t, W, H, dim = 0.22f, startY = 330f)
    oDock(tm, H, iconAlpha = 0.85f)
    val swipe = easeInOut(pseg(t, 0.10f, 0.42f))
    if (swipe > 0.01f) {
        val edge = W * swipe
        clipRect(0f, 0f, edge, H) {
            drawRect(Color(0xFF0E1014), size = Size(W, H))
            oPvGoogleG(104f, 62f, 28f, 1f)
            txt(tm, "Discover", 152f, 36f, 44f, OC_TEXT, FontWeight.SemiBold)
            drawCircle(OC_MUTED, radius = 13f, center = Offset(1088f, 60f), style = Stroke(5f))
            drawLine(OC_MUTED, Offset(1098f, 70f), Offset(1112f, 84f), 5f, StrokeCap.Round)
            drawCircle(OC_MUTED, radius = 24f, center = Offset(1152f, 62f))
            rrect(Color(0xFF20232A), 54f, 112f, 1152f, 76f, 38f)
            txt(tm, pv(lang, "Поиск в Google", "Search Google", "Tìm kiếm Google", "Google 搜索"), 112f, 130f, 30f, OC_MUTED)
            // Featured Discover card.
            rrect(Color(0xFF1C1F25), 54f, 218f, 1152f, 212f, 46f)
            rrect(Brush.linearGradient(listOf(Color(0xFF2B4C7E), Color(0xFF5B8CFF)), start = Offset(78f, 242f), end = Offset(438f, 406f)), 78f, 242f, 360f, 164f, 32f)
            oSparkle(258f, 324f, 44f, Color.White, 0.85f)
            txt(tm, pv(lang, "Подборка для вас", "For you", "Dành cho bạn", "为你推荐"), 472f, 260f, 38f, OC_TEXT, FontWeight.SemiBold, maxWidth = 690f)
            txt(tm, pv(lang, "Свежие новости и статьи", "Fresh stories and articles", "Tin tức và bài viết mới", "最新新闻与文章"), 472f, 318f, 27f, OC_MUTED, maxWidth = 680f)
            for (i in 0 until 2) {
                val yy = 462f + i * 112f
                rrect(Color(0xFF1C1F25), 54f, yy, 1152f, 98f, 36f)
                rrect(Brush.linearGradient(listOf(if (i == 0) Color(0xFF7B2FF7) else Color(0xFFFF7A18), if (i == 0) Color(0xFFFF375F) else Color(0xFFFFD60A)), start = Offset(78f, yy + 12f), end = Offset(184f, yy + 86f)), 78f, yy + 12f, 106f, 74f, 24f)
                txt(tm, if (i == 0) pv(lang, "Технологии · 5 мин", "Tech · 5 min", "Công nghệ · 5 phút", "科技 · 5 分钟") else pv(lang, "Наука · 8 мин", "Science · 8 min", "Khoa học · 8 phút", "科学 · 8 分钟"), 208f, yy + 20f, 28f, OC_TEXT, FontWeight.Medium, maxWidth = 940f)
                rrect(Color(0xFF2C3038), 208f, yy + 62f, 620f - i * 120f, 14f, 7f)
            }
        }
        drawRect(
            Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.55f * (1f - swipe * 0.4f)), Color.Transparent), startX = edge, endX = edge + 90f),
            topLeft = Offset(edge, 0f),
            size = Size(90f, H),
        )
    }
    oPillChip(tm, pv(lang, "Лента Google свайпом вправо", "Google feed on right swipe", "Lưới Google khi vuốt sang phải", "右滑打开 Google 信息流"), 630f, H - 52f, Color(0xFF222226), OC_GREEN, pseg(t, 0.48f, 0.64f) * 0.96f, check = true, slot = AppSlot.Gms)
}

private fun DrawScope.sceneOSoftRebootSlide(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.55f)
    oStatusBar(tm, clock, t, notifSlots = emptyList())
    oHomeGrid(tm, t, W, H, dim = 0.30f, startY = 280f, rowStep = 116f, iconSize = 82f, showLabels = false)
    val enter = easeOut(pseg(t, 0.02f, 0.22f))
    val sheetH = 470f
    val top = H - sheetH * enter + 8f
    rrect(Color.Black.copy(alpha = 0.40f * enter), 0f, 0f, W, H)
    rrect(Color(0xFF1C1C1E), 0f, top, W, sheetH + 140f, 56f, 0.99f * enter.coerceAtLeast(0.2f))
    rrect(Color(0x55FFFFFF), 570f, top + 18f, 120f, 10f, 5f, 0.8f * enter)
    txt(tm, pv(lang, "Питание", "Power", "Nguồn", "电源"), 60f, top + 44f, 40f, OC_TEXT, FontWeight.Bold, enter)
    val badge = pv(lang, "Только Android", "Android only", "Chỉ Android", "仅重启 Android")
    val bw = 80f + badge.length * 14f
    rrect(Color(0xFF1B2A1E), 1200f - bw, top + 44f, bw, 50f, 25f, 0.95f * enter)
    txtC(tm, badge, 1200f - bw / 2f, top + 55f, 24f, OC_GREEN, FontWeight.SemiBold, enter)

    // Slide-to-soft-reboot track.
    val tx = 84f
    val ty = top + 116f
    val tw = 1092f
    val th = 104f
    rrect(Color(0xFF26262A), tx, ty, tw, th, 52f, enter)
    val slide = easeInOut(pseg(t, 0.24f, 0.60f))
    val fillW = th + (tw - th) * slide
    rrect(Brush.horizontalGradient(listOf(Color(0xFF2C6BED), Color(0xFF7B5BFF)), startX = tx, endX = tx + tw), tx, ty, fillW, th, 52f, 0.95f * enter)
    val label = if (slide > 0.86f) pv(lang, "Отпустите для перезагрузки", "Release to soft reboot", "Thả để khởi động lại", "松手软重启") else pv(lang, "Проведите для мягкой перезагрузки", "Slide to soft reboot", "Trượt để khởi động lại mềm", "滑动以软重启")
    txtC(tm, label, tx + tw / 2f + 26f, ty + 34f, 31f, OC_TEXT, FontWeight.Medium, enter * 0.95f, maxWidth = tw - 170f)
    val kx = tx + th / 2f + (tw - th) * slide
    drawCircle(Color.Black.copy(alpha = 0.25f), radius = 42f, center = Offset(kx + 2f, ty + th / 2f + 4f), alpha = enter)
    drawCircle(Color.White, radius = 40f, center = Offset(kx, ty + th / 2f), alpha = enter)
    drawArc(Color(0xFF2C6BED), -60f, 280f, false, Offset(kx - 19f, ty + th / 2f - 19f), Size(38f, 38f), style = Stroke(6f, cap = StrokeCap.Round), alpha = enter)
    drawLine(Color(0xFF2C6BED), Offset(kx + 13f, ty + th / 2f - 21f), Offset(kx + 22f, ty + th / 2f - 13f), 6f, StrokeCap.Round, alpha = enter)
    drawLine(Color(0xFF2C6BED), Offset(kx + 13f, ty + th / 2f - 21f), Offset(kx + 7f, ty + th / 2f - 7f), 6f, StrokeCap.Round, alpha = enter)

    val rows = listOf(
        Triple(OC_ORANGE, pv(lang, "Выключить", "Power off", "Tắt nguồn", "关机"), 0),
        Triple(OC_MUTED, pv(lang, "Экстренный режим", "Emergency", "Chế độ khẩn cấp", "紧急模式"), 1),
    )
    rows.forEachIndexed { i, (color, title, _) ->
        val y = top + 246f + i * 72f
        rrect(Color(0xFF26262A), 44f, y, 1172f, 62f, 28f, enter)
        val cy = y + 31f
        drawCircle(color, radius = 20f, center = Offset(106f, cy), alpha = enter)
        if (i == 0) {
            drawCircle(Color.White, radius = 10f, center = Offset(106f, cy), style = Stroke(4f), alpha = enter)
            drawLine(Color.White, Offset(106f, cy - 14f), Offset(106f, cy), 4f, StrokeCap.Round, alpha = enter)
        } else {
            drawLine(Color.White, Offset(106f, cy - 10f), Offset(106f, cy + 8f), 4.5f, StrokeCap.Round, alpha = enter)
            drawCircle(Color.White, radius = 3.2f, center = Offset(106f, cy + 15f), alpha = enter)
        }
        txt(tm, title, 152f, y + 16f, 30f, OC_TEXT, FontWeight.Medium, enter)
    }
    oPillChip(tm, pv(lang, "Ядро и root сохраняются", "Kernel and root are kept", "Giữ nguyên nhân và root", "保留内核与 root"), 630f, top + 418f, Color(0xFF1B2A1E), OC_GREEN, pseg(t, 0.60f, 0.74f) * 0.95f, check = true)
}

private fun DrawScope.sceneOAospVolumePanel(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    // Side vertical AOSP Monet & Material 3 Expressive segmented pill volume bar.
    oWallpaper(W, H, dim = 0.44f)
    oStatusBar(tm, clock, t, notifSlots = emptyList())
    oHomeGrid(tm, t, W, H, dim = 0.38f, startY = 300f, rowStep = 124f, iconSize = 86f, showLabels = false)

    val enter = easeOut(pseg(t, 0.04f, 0.22f))
    val m3Style = t >= 0.50f
    val level = 0.38f + 0.46f * pwave(t, 1.3f)

    // Left comparison label card indicating style toggle (AOSP Monet vs Material 3 Expressive).
    val infoX = 110f
    val infoY = 236f
    rrect(Color.Black.copy(alpha = 0.25f * enter), infoX + 6f, infoY + 10f, 640f, 198f, 44f, enter)
    rrect(Color(0xFF1F222B), infoX, infoY, 640f, 198f, 44f, 0.95f * enter)
    rstroke(Color(0xFF8AB4F8).copy(alpha = 0.35f), infoX, infoY, 640f, 198f, 44f, 2f, enter)
    txt(
        tm,
        if (m3Style) "Material 3 Expressive" else "AOSP Monet",
        infoX + 42f,
        infoY + 38f,
        36f,
        Color(0xFFBFD4FF),
        FontWeight.Bold,
        enter,
    )
    txt(
        tm,
        if (m3Style) {
            pv(lang, "Сегментированный слайдер-капсула", "Segmented pill slider", "Thanh viên thuốc phân đoạn M3", "分段胶囊样式音量条")
        } else {
            pv(lang, "Вертикальная шкала Android Monet", "Vertical Android Monet bar", "Thanh âm lượng dọc AOSP Monet", "AOSP Monet 竖向音量条")
        },
        infoX + 42f,
        infoY + 96f,
        26f,
        OC_MUTED,
        FontWeight.Medium,
        enter,
        maxWidth = 560f,
    )
    // Two style indicator dots.
    rrect(if (!m3Style) Color(0xFF8AB4F8) else Color(0xFF3B404E), infoX + 42f, infoY + 150f, 48f, 12f, 6f, enter)
    rrect(if (m3Style) Color(0xFF8AB4F8) else Color(0xFF3B404E), infoX + 104f, infoY + 150f, 48f, 12f, 6f, enter)

    // Real right-edge vertical volume bar.
    val bx = 1048f + (1f - enter) * 180f
    val by = 148f
    val bw = 132f
    val bh = 428f
    // Top ringer mode pill.
    rrect(Color(0xFF282C36), bx + 16f, by, 100f, 82f, 41f, 0.96f * enter)
    txtC(tm, "🔔", bx + 66f, by + 20f, 34f, Color(0xFFD8E4FF), alpha = enter)

    // Vertical slider capsule.
    val sy = by + 98f
    val sh = 250f
    if (!m3Style) {
        rrect(Color(0xFF282C36), bx + 16f, sy, 100f, sh, 50f, 0.97f * enter)
        val fillH = (sh * level).coerceAtLeast(64f)
        rrect(Color(0xFFA8C7FA), bx + 16f, sy + sh - fillH, 100f, fillH, 50f, 0.98f * enter)
        txtC(tm, "♪", bx + 66f, sy + sh - 56f, 36f, Color(0xFF14223B), FontWeight.Bold, enter)
    } else {
        // Material 3 Expressive segmented pill slider with thin handle notch.
        val fillH = (sh * level).coerceIn(58f, sh - 46f)
        val splitY = sy + sh - fillH
        rrect(Color(0xFF2B303D), bx + 16f, sy, 100f, (splitY - sy - 14f).coerceAtLeast(12f), 28f, 0.97f * enter)
        rrect(Color(0xFFD0BCFF), bx + 8f, splitY - 6f, 116f, 12f, 6f, enter)
        rrect(Color(0xFFD0BCFF), bx + 16f, splitY + 14f, 100f, (sy + sh - splitY - 14f).coerceAtLeast(24f), 28f, 0.98f * enter)
        txtC(tm, "♪", bx + 66f, sy + sh - 54f, 34f, Color(0xFF28184B), FontWeight.Bold, enter)
    }

    // Bottom expand ("...") pill button.
    val ey = sy + sh + 16f
    rrect(Color(0xFF282C36), bx + 16f, ey, 100f, 64f, 32f, 0.96f * enter)
    for (d in -1..1) {
        drawCircle(Color(0xFFD8E4FF), radius = 5.5f, center = Offset(bx + 66f + d * 18f, ey + 32f), alpha = enter)
    }

    oPillChip(tm, pv(lang, "Панель громкости AOSP / Material 3", "AOSP Monet & Material 3 volume bar", "Thanh âm lượng AOSP / Material 3", "AOSP / Material 3 音量条"), 630f, H - 46f, Color(0xFF222226), OC_GREEN, pseg(t, 0.35f, 0.55f) * 0.96f, check = true)
}

private fun DrawScope.sceneOIslandBluetooth(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.42f)
    oStatusBar(tm, clock, t, notifSlots = emptyList(), islandAlpha = 0f)
    oHomeGrid(tm, t, W, H, dim = 0.32f, startY = 390f, rowStep = 122f, iconSize = 86f, showLabels = false)
    val enter = easeOut(pseg(t, 0.05f, 0.25f))
    val iw = 240f + 560f * enter
    val ix = 630f - iw / 2f
    rrect(Color.Black.copy(alpha = 0.35f * enter), ix + 6f, 38f, iw, 96f, 48f, enter)
    rrect(Color(0xFF050505), ix, 28f, iw, 96f, 48f, 0.99f * enter)
    rstroke(Color(0x33FFFFFF), ix, 28f, iw, 96f, 48f, 2.5f, 0.8f * enter)
    val pulse = 0.5f + 0.5f * pwave(t, 2f)
    drawCircle(OC_BLUE.copy(alpha = 0.18f * pulse * enter), radius = 44f + 8f * pulse, center = Offset(ix + 58f, 76f))
    drawCircle(OC_BLUE, radius = 32f, center = Offset(ix + 58f, 76f), alpha = enter)
    oPvBluetooth(ix + 58f, 76f, 19f, Color.White, enter)
    val a2 = pseg(t, 0.20f, 0.38f)
    if (a2 > 0.01f) {
        txt(tm, "Galaxy Buds3", ix + 108f, 44f, 32f, OC_TEXT, FontWeight.SemiBold, a2, maxWidth = iw - 260f)
        txt(tm, pv(lang, "Подключено", "Connected", "Đã kết nối", "已连接"), ix + 108f, 84f, 23f, OC_GREEN, FontWeight.Medium, a2)
        val bx = ix + iw - 118f
        rrect(Color(0xFF1B2A1E), bx, 54f, 88f, 44f, 22f, a2)
        txtC(tm, "82%", bx + 44f, 61f, 24f, OC_GREEN, FontWeight.Bold, a2)
    }
    // Connected device battery card.
    val cA = easeOut(pseg(t, 0.28f, 0.48f))
    val cy = 184f - (1f - cA) * 70f
    rrect(Color.Black.copy(alpha = 0.25f * cA), 76f, cy + 10f, 1108f, 208f, 52f)
    rrect(Color(0xFF1C1C1E), 76f, cy, 1108f, 208f, 52f, 0.98f * cA)
    rstroke(Color(0x1FFFFFFF), 76f, cy, 1108f, 208f, 52f, 2f, cA)
    for (i in 0 until 2) {
        val ex = 168f + i * 150f
        drawCircle(Color(0xFF2C2C31), radius = 46f, center = Offset(ex, cy + 70f), alpha = cA)
        val stemX = ex + if (i == 0) -20f else 20f
        rrect(Color(0xFFE9E9EE), stemX - 12f, cy + 82f, 24f, 56f, 12f, cA)
        drawCircle(Color(0xFFE9E9EE), radius = 22f, center = Offset(ex, cy + 72f), alpha = cA)
        drawCircle(Color(0xFF2C2C31), radius = 8f, center = Offset(ex, cy + 66f), alpha = cA)
        txtC(tm, if (i == 0) "L · 84%" else "R · 79%", ex, cy + 156f, 23f, OC_MUTED, FontWeight.Medium, cA)
    }
    txt(tm, "Galaxy Buds3", 480f, cy + 38f, 38f, OC_TEXT, FontWeight.SemiBold, cA, maxWidth = 420f)
    txt(tm, pv(lang, "Bluetooth-гарнитура", "Bluetooth headset", "Tai nghe Bluetooth", "蓝牙耳机"), 480f, cy + 92f, 26f, OC_MUTED, FontWeight.Normal, cA, maxWidth = 420f)
    // Battery bar on the right.
    val batX = 880f
    txtC(tm, "82%", batX + 120f, cy + 46f, 54f, OC_GREEN, FontWeight.Bold, cA)
    rrect(Color(0xFF2C2C31), batX, cy + 124f, 240f, 16f, 8f, cA)
    rrect(OC_GREEN, batX, cy + 124f, 240f * 0.82f, 16f, 8f, 0.95f * cA)
    rrect(Color(0xFF1B2A1E), 480f, cy + 140f, 270f, 42f, 21f, cA)
    txtC(tm, pv(lang, "Заряд в реальном времени", "Live battery level", "Pin thời gian thực", "实时电量"), 615f, cy + 149f, 22f, OC_GREEN, FontWeight.SemiBold, cA)

    oPillChip(tm, pv(lang, "Bluetooth-устройство на Острове", "Bluetooth device in the island", "Thiết bị Bluetooth trên đảo", "蓝牙设备上岛"), 630f, H - 46f, Color(0xFF222226), OC_GREEN, pseg(t, 0.46f, 0.62f) * 0.96f, check = true)
}

private fun DrawScope.sceneOIslandFlashlight(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.62f)
    val bright = 0.55f + 0.32f * pwave(t, 1.4f)
    val beam = Path().apply {
        moveTo(630f - 70f, H.toFloat() + 40f)
        lineTo(630f - 430f, -40f)
        lineTo(630f + 430f, -40f)
        lineTo(630f + 70f, H.toFloat() + 40f)
        close()
    }
    drawPath(
        beam,
        Brush.verticalGradient(
            listOf(Color(0xFFFFF3C4).copy(alpha = 0.42f * bright), Color(0xFFFFF3C4).copy(alpha = 0.04f)),
            startY = -40f,
            endY = H,
        ),
        alpha = 0.85f,
    )
    oStatusBar(tm, clock, t, notifSlots = emptyList(), islandAlpha = 0f)
    oHomeGrid(tm, t, W, H, dim = 0.28f, startY = 390f, rowStep = 122f, iconSize = 86f, showLabels = false, iconAlpha = 0.55f)
    val enter = easeOut(pseg(t, 0.04f, 0.24f))
    val cw = 260f + 720f * enter
    val cxLeft = 630f - cw / 2f
    rrect(Color.Black.copy(alpha = 0.35f * enter), cxLeft + 6f, 38f, cw, 170f, 56f)
    rrect(Color(0xFF0A0A0C), cxLeft, 28f, cw, 170f, 56f, 0.99f * enter)
    rstroke(Color(0x33FFFFFF), cxLeft, 28f, cw, 170f, 56f, 2.5f, 0.8f * enter)
    drawCircle(OC_YELLOW.copy(alpha = 0.20f * enter * (0.6f + 0.4f * bright)), radius = 48f, center = Offset(cxLeft + 66f, 76f))
    drawCircle(OC_YELLOW, radius = 34f, center = Offset(cxLeft + 66f, 76f), alpha = enter)
    oPvFlashlight(cxLeft + 66f, 76f, 20f, Color(0xFF1A1A1D), enter)
    val pct = (bright * 100f).roundToInt()
    txt(tm, pv(lang, "Фонарик", "Flashlight", "Đèn pin", "手电筒"), cxLeft + 118f, 44f, 32f, OC_TEXT, FontWeight.SemiBold, enter, maxWidth = cw - 290f)
    txt(tm, pv(lang, "Яркость $pct%", "Brightness $pct%", "Độ sáng $pct%", "亮度 $pct%"), cxLeft + 118f, 88f, 23f, OC_YELLOW, FontWeight.Medium, enter)
    oSwitch(cxLeft + cw - 134f, 70f, true, 1f, w = 92f, h = 52f, tint = OC_YELLOW)
    val slX = cxLeft + 118f
    val slW = cw - 190f
    val slY = 138f
    rrect(Color(0xFF2C2C2E), slX, slY, slW, 18f, 9f, enter)
    rrect(OC_YELLOW, slX, slY, slW * bright, 18f, 9f, 0.96f * enter)
    drawCircle(Color.White, radius = 17f, center = Offset(slX + slW * bright, slY + 9f), alpha = enter)
    // Beam angle indicator at the bottom left.
    val cA = easeOut(pseg(t, 0.28f, 0.46f))
    rrect(Color(0xFF1C1C1E), 84f, H - 154f, 330f, 96f, 44f, 0.95f * cA)
    rstroke(Color(0x22FFFFFF), 84f, H - 154f, 330f, 96f, 44f, 2f, cA)
    oPvFlashlight(134f, H - 106f, 19f, OC_YELLOW, cA)
    txt(tm, pv(lang, "Угол луча", "Beam angle", "Góc chùm sáng", "光束角度"), 176f, H - 136f, 22f, OC_MUTED, FontWeight.Medium, cA)
    val angle = 0.35f + 0.45f * pwave(t, 0.9f)
    rrect(Color(0xFF34343A), 176f, H - 92f, 196f, 12f, 6f, cA)
    rrect(OC_YELLOW, 176f, H - 92f, 196f * angle, 12f, 6f, 0.95f * cA)
    oPillChip(tm, pv(lang, "Управление фонариком из Острова", "Flashlight control in the island", "Điều khiển đèn pin trên đảo", "灵动岛控制手电筒"), 630f, H - 50f, Color(0xFF222226), OC_GREEN, pseg(t, 0.46f, 0.62f) * 0.96f, check = true)
}

private fun DrawScope.sceneOIslandLock(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    val unlocked = easeOut(pseg(t, 0.62f, 0.82f))
    oWallpaper(W, H, dim = 0.36f - 0.22f * unlocked, topShade = 0.3f)
    oStatusBar(tm, "", t, notifSlots = emptyList(), islandAlpha = 0f)
    oLockClock(tm, clock, lang, y = 136f - 30f * unlocked, size = 140f, alpha = 1f - unlocked)
    // Lock-screen notification card that fades as the phone unlocks.
    val na = (1f - unlocked) * easeOut(pseg(t, 0.04f, 0.20f))
    if (na > 0.01f) {
        rrect(Color(0xFF26262A), 54f, 390f, 1152f, 126f, 44f, 0.94f * na)
        pIcon(tm, AppSlot.Messages, 126f, 453f, 74f, na)
        txt(tm, OriginPreviewAssets.label(AppSlot.Messages), 190f, 414f, 32f, OC_TEXT, FontWeight.SemiBold, na, maxWidth = 640f)
        txt(tm, pv(lang, "Привет! Как дела?", "Hey! How are you?", "Chào bạn! Khỏe không?", "你好！最近怎么样？"), 190f, 460f, 29f, Color(0xFFD1D1D6), alpha = na, maxWidth = 860f)
    }
    // Home screen fades in after successful face unlock.
    if (unlocked > 0.01f) {
        oHomeGrid(tm, t, W, H, startY = 300f, rowStep = 126f, iconSize = 94f, iconAlpha = unlocked * 0.95f)
        oDock(tm, H, cy = H - 78f, iconAlpha = unlocked * 0.95f)
        oGestureBar(H - 26f, 0.8f * unlocked)
    }
    // Island pill with lock / face-scan ring.
    val scan = pseg(t, 0.10f, 0.56f)
    val iw = 300f + 300f * easeOut(pseg(t, 0.08f, 0.26f))
    val ix = 630f - iw / 2f
    rrect(Color.Black.copy(alpha = 0.35f), ix + 6f, 38f, iw, 96f, 48f)
    rrect(Color(0xFF050505), ix, 28f, iw, 96f, 48f)
    rstroke(Color(0x33FFFFFF), ix, 28f, iw, 96f, 48f, 2.5f, 0.8f)
    val icx = ix + 58f
    val icy = 76f
    val ringColor = if (unlocked > 0.5f) OC_GREEN else OC_TEAL
    drawCircle(ringColor.copy(alpha = 0.22f), radius = 38f, center = Offset(icx, icy), style = Stroke(7f))
    if (unlocked > 0.01f) {
        drawCircle(OC_GREEN.copy(alpha = 0.98f), radius = 33f, center = Offset(icx, icy), alpha = unlocked)
        oCheck(icx, icy, 30f, Color.White, stroke = 6f, alpha = unlocked)
    } else {
        drawArc(OC_TEAL, -90f + t * 300f, 110f * (0.4f + 0.6f * scan), false, Offset(icx - 38f, icy - 38f), Size(76f, 76f), style = Stroke(7f, cap = StrokeCap.Round))
        drawCircle(Color(0xFF16171B), radius = 29f, center = Offset(icx, icy))
        oLockShape(icx, icy + 1f, 28f, if (scan > 0.5f) OC_TEAL else OC_MUTED, 0.95f)
    }
    val titleA = pseg(t, 0.16f, 0.30f)
    val statusText = when {
        unlocked > 0.5f -> pv(lang, "Разблокировано", "Unlocked", "Đã mở khóa", "已解锁")
        scan > 0.45f -> pv(lang, "Сканирование лица", "Scanning face", "Đang quét khuôn mặt", "正在扫描面部")
        else -> pv(lang, "Разблокировка по лицу", "Face Unlock", "Mở khóa khuôn mặt", "人脸解锁")
    }
    // The live island draws a single centered status line (no subtitle).
    txt(tm, statusText, ix + 108f, 58f, 32f, OC_TEXT, FontWeight.SemiBold, titleA, maxWidth = iw - 140f)
    // Scan progress line under the pill.
    if (unlocked < 0.5f) {
        rrect(Color(0xFF2C2C2E), ix + 60f, 136f, iw - 120f, 8f, 4f, 0.9f)
        rrect(OC_TEAL, ix + 60f, 136f, (iw - 120f) * scan, 8f, 4f, 0.95f)
    }
    oPillChip(tm, pv(lang, "Замок в островке", "Lock in the island", "Khóa trên đảo", "灵动岛锁"), 630f, H - 46f, Color(0xFF222226), OC_GREEN, pseg(t, 0.66f, 0.80f) * 0.95f, check = true)
}

private fun DrawScope.sceneOSystemFont(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.72f)
    oStatusBar(tm, clock, t, notifSlots = emptyList(), islandAlpha = 0f)
    oChevron(72f, 126f, 36f, OC_TEXT, 0.9f, left = true)
    txt(tm, pv(lang, "Системный шрифт", "System font", "Phông hệ thống", "系统字体"), 58f, 146f, 50f, OC_TEXT, FontWeight.Bold)
    // Two font tiles, default vs custom.
    val pick = easeInOut(pseg(t, 0.16f, 0.42f))
    val ty = 232f
    rrect(Color(0xFF22242A), 48f, ty, 548f, 142f, 42f)
    rrect(OC_CARD2, 664f, ty, 548f, 142f, 42f)
    if (pick > 0.01f) rstroke(OC_ORANGE, 664f, ty, 548f, 142f, 42f, 3.5f, pick)
    drawCircle(Color(0xFF5E5E64), radius = 5f, center = Offset(126f, ty + 72f))
    drawLine(Color(0xFF5E5E64), Offset(74f, ty + 102f), Offset(178f, ty + 102f), 10f, StrokeCap.Round)
    txtC(tm, "Aa", 290f, ty + 26f, 78f, OC_MUTED, FontWeight.Normal)
    txt(tm, pv(lang, "Стандартный", "Default", "Mặc định", "默认"), 370f, ty + 54f, 27f, OC_MUTED, FontWeight.Medium, maxWidth = 200f)
    txtC(tm, "Aa", 906f, ty + 16f, 92f, OC_ORANGE, FontWeight.Bold)
    txt(tm, pv(lang, "Пользовательский", "Custom", "Tùy chỉnh", "自定义"), 990f, ty + 34f, 27f, OC_TEXT, FontWeight.SemiBold, maxWidth = 200f)
    txt(tm, "CustomFont.ttf", 990f, ty + 78f, 22f, OC_ORANGE, FontWeight.Medium, maxWidth = 200f)
    // Sample text card.
    val sy = 390f
    rrect(Color(0xFF1C1C1E), 48f, sy, 1164f, 112f, 40f)
    txt(tm, pv(lang, "Съешь же ещё этих мягких булок", "The quick brown fox jumps over the lazy dog", "Tiếng Việt: Trăm năm trong cõi người ta", "天地玄黄，宇宙洪荒"), 88f, sy + 18f, 33f, OC_TEXT, FontWeight.SemiBold, maxWidth = 1080f)
    txt(tm, pv(lang, "Жирность · интерлиньяж · пробелы · UPM", "Weight · line height · spacing · UPM", "Độ đậm · giãn dòng · khoảng cách · UPM", "字重 · 行距 · 间距 · UPM"), 88f, sy + 66f, 24f, OC_MUTED, FontWeight.Normal, maxWidth = 1080f)
    // Compact tuning sliders.
    val rows = listOf(
        Triple(pv(lang, "Жирность", "Weight", "Độ đậm", "字重"), 0.62f + 0.10f * pwave(t, 0.8f), "600"),
        Triple(pv(lang, "Интерлиньяж", "Line height", "Giãn dòng", "行距"), 0.46f + 0.08f * pwave(t, 1.1f), "1.15"),
        Triple(pv(lang, "Размер UPM", "UPM size", "Kích thước UPM", "UPM 大小"), 0.68f + 0.10f * pwave(t, 0.9f), "1024"),
    )
    rows.forEachIndexed { i, (label, value, num) ->
        val ry = 520f + i * 42f
        txt(tm, label, 66f, ry + 2f, 26f, Color(0xFFD1D1D6), FontWeight.Medium)
        val slX = 310f
        val slW = 770f
        rrect(Color(0xFF34343A), slX, ry + 10f, slW, 12f, 6f)
        rrect(OC_ORANGE, slX, ry + 10f, slW * value, 12f, 6f, 0.95f)
        drawCircle(Color.White, radius = 13f, center = Offset(slX + slW * value, ry + 16f))
        txtR(tm, num, 1170f, ry + 1f, 24f, OC_MUTED, FontWeight.Medium)
    }
    oPillChip(tm, pv(lang, "Свой шрифт без перезагрузки", "Custom font without reboot", "Phông tùy chỉnh không cần khởi động lại", "免重启更换字体"), 630f, H - 30f, Color(0xFF222226), OC_GREEN, pseg(t, 0.50f, 0.66f) * 0.95f, check = true)
}

private fun DrawScope.sceneOPowerMenuPlus(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.58f)
    oStatusBar(tm, clock, t, notifSlots = emptyList())
    oHomeGrid(tm, t, W, H, dim = 0.32f, startY = 280f, rowStep = 116f, iconSize = 82f, showLabels = false)
    val enter = easeOut(pseg(t, 0.02f, 0.22f))
    val sheetH = 486f
    val top = H - sheetH * enter + 8f
    rrect(Color.Black.copy(alpha = 0.42f * enter), 0f, 0f, W, H)
    rrect(Color(0xFF1A1A1E), 0f, top, W, sheetH + 140f, 56f, 0.99f * enter.coerceAtLeast(0.2f))
    rrect(Color(0x55FFFFFF), 570f, top + 18f, 120f, 10f, 5f, 0.8f * enter)
    txt(tm, pv(lang, "Питание+", "Power+", "Nguồn+", "电源+"), 60f, top + 44f, 40f, OC_TEXT, FontWeight.Bold, enter)
    // Hold-power shortcut ring.
    val hold = pwave(t, 0.8f)
    val hx = 1108f
    val hy = top + 70f
    drawCircle(Color(0xFF26262A), radius = 32f, center = Offset(hx, hy), alpha = enter)
    drawArc(OC_ORANGE, -90f, 360f * hold, false, Offset(hx - 32f, hy - 32f), Size(64f, 64f), style = Stroke(5f, cap = StrokeCap.Round), alpha = enter)
    drawArc(Color.White, -60f, 280f, false, Offset(hx - 13f, hy - 13f), Size(26f, 26f), style = Stroke(4.5f, cap = StrokeCap.Round), alpha = enter)
    drawLine(Color.White, Offset(hx, hy - 16f), Offset(hx, hy - 4f), 4.5f, StrokeCap.Round, alpha = enter)
    txtR(tm, pv(lang, "Быстрый вызов удержанием", "Quick hold shortcut", "Gọi nhanh bằng giữ", "长按快速呼出"), 1054f, top + 56f, 22f, OC_MUTED, FontWeight.Medium, enter)

    // Soft reboot slider.
    val tx = 84f
    val ty = top + 116f
    val tw = 1092f
    val th = 98f
    rrect(Color(0xFF26262A), tx, ty, tw, th, 49f, enter)
    val slide = 0.72f + 0.18f * pwave(t, 0.9f)
    rrect(Brush.horizontalGradient(listOf(Color(0xFF7B5BFF), Color(0xFF2C6BED)), startX = tx, endX = tx + tw), tx, ty, th + (tw - th) * slide, th, 49f, 0.92f * enter)
    txt(tm, pv(lang, "Мягкая перезагрузка", "Soft reboot", "Khởi động lại mềm", "软重启"), tx + 124f, ty + 16f, 31f, OC_TEXT, FontWeight.SemiBold, enter)
    txt(tm, pv(lang, "Ядро и Temp Root сохраняются", "Kernel and Temp Root preserved", "Giữ nhân và Temp Root", "保留内核与临时 Root"), tx + 124f, ty + 56f, 21f, Color(0xFFD7D2FF), FontWeight.Medium, enter)
    val kx = tx + th / 2f + (tw - th) * slide
    drawCircle(Color.White, radius = 37f, center = Offset(kx, ty + th / 2f), alpha = enter)
    drawArc(Color(0xFF7B5BFF), -60f, 280f, false, Offset(kx - 18f, ty + th / 2f - 18f), Size(36f, 36f), style = Stroke(5.5f, cap = StrokeCap.Round), alpha = enter)
    drawLine(Color(0xFF7B5BFF), Offset(kx + 12f, ty + th / 2f - 20f), Offset(kx + 20f, ty + th / 2f - 12f), 5.5f, StrokeCap.Round, alpha = enter)
    drawLine(Color(0xFF7B5BFF), Offset(kx + 12f, ty + th / 2f - 20f), Offset(kx + 7f, ty + th / 2f - 7f), 5.5f, StrokeCap.Round, alpha = enter)

    // Standard rows: reboot and power off.
    val r1y = top + 236f
    listOf(
        Triple(OC_BLUE, pv(lang, "Перезагрузить", "Restart", "Khởi động lại", "重启"), 0),
        Triple(OC_ORANGE, pv(lang, "Выключить", "Power off", "Tắt nguồn", "关机"), 1),
    ).forEachIndexed { i, (color, title, _) ->
        val y = r1y + i * 70f
        rrect(Color(0xFF26262A), 44f, y, 1172f, 60f, 28f, enter)
        drawCircle(color, radius = 19f, center = Offset(104f, y + 30f), alpha = enter)
        if (i == 0) {
            drawArc(Color.White, -60f, 280f, false, Offset(104f - 11f, y + 30f - 11f), Size(22f, 22f), style = Stroke(4f, cap = StrokeCap.Round), alpha = enter)
            drawLine(Color.White, Offset(104f + 8f, y + 30f - 12f), Offset(104f + 13f, y + 30f - 7f), 4f, StrokeCap.Round, alpha = enter)
        } else {
            drawCircle(Color.White, radius = 9f, center = Offset(104f, y + 30f), style = Stroke(3.8f), alpha = enter)
            drawLine(Color.White, Offset(104f, y + 30f - 13f), Offset(104f, y + 30f), 3.8f, StrokeCap.Round, alpha = enter)
        }
        txt(tm, title, 150f, y + 15f, 30f, OC_TEXT, FontWeight.Medium, enter)
    }
    // SOS row hidden with a cross.
    val sosA = 1f - 0.72f * easeInOut(pseg(t, 0.34f, 0.58f))
    val sosY = top + 378f
    rrect(Color(0xFF222226), 44f, sosY, 1172f, 58f, 28f, enter * 0.7f)
    rstroke(Color(0x22FFFFFF), 44f, sosY, 1172f, 58f, 28f, 2f, enter * 0.6f)
    drawCircle(OC_GREEN, radius = 18f, center = Offset(104f, sosY + 29f), alpha = enter * sosA)
    txt(tm, pv(lang, "Экстренный вызов (SOS)", "Emergency call (SOS)", "Gọi khẩn cấp (SOS)", "紧急呼叫 (SOS)"), 150f, sosY + 14f, 29f, OC_MUTED, FontWeight.Medium, enter * sosA)
    oCross(1130f, sosY + 29f, 28f, OC_RED, stroke = 5.5f, alpha = pseg(t, 0.34f, 0.58f) * enter)
    oPillChip(tm, pv(lang, "Soft Reboot и скрытый SOS", "Soft reboot and hidden SOS", "Khởi động lại mềm và ẩn SOS", "软重启并隐藏 SOS"), 630f, H - 22f, Color(0xFF1B2A1E), OC_GREEN, pseg(t, 0.52f, 0.68f) * 0.95f, check = true)
}

private fun DrawScope.sceneOIslandLsposedNotif(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.40f)
    oStatusBar(tm, clock, t, notifSlots = emptyList(), islandAlpha = 0f)
    oHomeGrid(tm, t, W, H, dim = 0.34f, startY = 380f, rowStep = 124f, iconSize = 90f)
    val enter = easeOut(pseg(t, 0.04f, 0.22f))
    val yield = easeInOut(pseg(t, 0.48f, 0.62f))
    val iw = 300f + 360f * enter
    val ix = 630f - iw / 2f
    rrect(Color.Black.copy(alpha = 0.35f * enter), ix + 6f, 38f, iw, 96f, 48f)
    rrect(Color(0xFF050505), ix, 28f, iw, 96f, 48f, 0.99f * enter)
    rstroke(Color(0x33FFFFFF), ix, 28f, iw, 96f, 48f, 2.5f, 0.8f * enter)
    // LSPosed notification content.
    val lspA = enter * (1f - yield)
    if (lspA > 0.01f) {
        rrect(Brush.linearGradient(listOf(Color(0xFF8A4BFF), Color(0xFF4B6BFF)), start = Offset(ix + 30f, 50f), end = Offset(ix + 94f, 114f)), ix + 30f, 50f, 64f, 64f, 20f, lspA)
        txtC(tm, "L", ix + 62f, 64f, 36f, Color.White, FontWeight.Bold, lspA)
        txt(tm, "LSPosed", ix + 112f, 44f, 31f, OC_TEXT, FontWeight.SemiBold, lspA)
        txt(tm, pv(lang, "Модуль обновлён", "Module updated", "Đã cập nhật mô-đun", "模块已更新"), ix + 112f, 84f, 23f, Color(0xFFC9B8FF), FontWeight.Medium, lspA)
    }
    // Music takes over the island.
    if (yield > 0.01f) {
        pIcon(tm, AppSlot.Music, ix + 64f, 76f, 54f, yield)
        txt(tm, pv(lang, "Музыка", "Music", "Nhạc", "音乐"), ix + 112f, 46f, 31f, OC_TEXT, FontWeight.SemiBold, yield)
        txt(tm, pv(lang, "Воспроизведение", "Now playing", "Đang phát", "正在播放"), ix + 112f, 86f, 23f, OC_GREEN, FontWeight.Medium, yield)
        val bx = ix + iw - 104f
        for (i in 0 until 4) {
            val frac = 0.28f + 0.72f * (0.5f + 0.5f * sin((t * 2.6f + i * 0.23f) * 2.0 * PI).toFloat())
            val bh = 38f * frac
            rrect(if (i == 0) OC_ORANGE else Color.White.copy(alpha = 0.92f), bx + i * 15f, 76f - bh / 2f, 8f, bh, 4f, yield)
        }
    }
    // Notification card below the island.
    val cardY = 176f
    val notifA = enter * (1f - yield)
    if (notifA > 0.01f) {
        rrect(Color.Black.copy(alpha = 0.25f * notifA), 64f, cardY + 10f, 1132f, 170f, 48f)
        rrect(Color(0xFF1F2027), 64f, cardY, 1132f, 170f, 48f, 0.98f * notifA)
        rstroke(Color(0x22FFFFFF), 64f, cardY, 1132f, 170f, 48f, 2f, notifA)
        rrect(Brush.linearGradient(listOf(Color(0xFF8A4BFF), Color(0xFF4B6BFF)), start = Offset(100f, cardY + 38f), end = Offset(182f, cardY + 120f)), 100f, cardY + 38f, 82f, 82f, 24f, notifA)
        txtC(tm, "L", 141f, cardY + 54f, 46f, Color.White, FontWeight.Bold, notifA)
        txt(tm, "LSPosed", 210f, cardY + 34f, 32f, OC_TEXT, FontWeight.SemiBold, notifA)
        txt(tm, pv(lang, "OriginHooks: модуль обновлён", "OriginHooks: module updated", "OriginHooks: đã cập nhật mô-đun", "OriginHooks：模块已更新"), 210f, cardY + 82f, 28f, Color(0xFFD1D1D6), FontWeight.Normal, notifA, maxWidth = 900f)
        txt(tm, pv(lang, "Перезапустите приложения", "Restart apps to apply", "Khởi động lại ứng dụng để áp dụng", "重启应用以生效"), 210f, cardY + 122f, 23f, OC_MUTED, FontWeight.Normal, notifA, maxWidth = 900f)
    }
    if (yield > 0.01f) {
        rrect(Color(0xFF1F2027), 164f, cardY + 20f, 932f, 122f, 42f, yield)
        rstroke(OC_GREEN.copy(alpha = 0.35f), 164f, cardY + 20f, 932f, 122f, 42f, 2.5f, yield)
        pIcon(tm, AppSlot.Music, 232f, cardY + 81f, 66f, yield)
        txt(tm, pv(lang, "Музыка получила приоритет", "Music took priority", "Nhạc được ưu tiên", "音乐已优先显示"), 292f, cardY + 50f, 32f, OC_TEXT, FontWeight.SemiBold, yield, maxWidth = 760f)
        txt(tm, pv(lang, "Уведомление LSPosed уступило Остров", "LSPosed notification yielded the island", "Thông báo LSPosed nhường đảo", "LSPosed 通知已让位"), 292f, cardY + 96f, 25f, OC_GREEN, FontWeight.Medium, yield, maxWidth = 760f)
    }
    oPillChip(tm, pv(lang, "Уведомления LSPosed уступают музыке", "LSPosed notifications yield to music", "Thông báo LSPosed nhường cho nhạc", "LSPosed 通知让位音乐"), 630f, H - 50f, Color(0xFF222226), OC_GREEN, pseg(t, 0.66f, 0.80f) * 0.95f, check = true)
}

private fun DrawScope.sceneONotifGapFix(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.74f, topShade = 0.34f)
    oStatusBar(tm, clock, t, notifSlots = emptyList(), islandAlpha = 0f)
    txt(tm, clock, 60f, 104f, 56f, OC_TEXT, FontWeight.SemiBold, shadow = true)
    txt(tm, pv(lang, "Понедельник, 22 декабря", "Monday, December 22", "Thứ Hai, 22 tháng 12", "12月22日 星期一"), 60f, 176f, 27f, Color(0xFFD1D1D6), FontWeight.Medium)
    // Quick tiles row.
    val tileSlots = listOf(AppSlot.Settings, AppSlot.Browser, AppSlot.Music, AppSlot.Messages)
    tileSlots.forEachIndexed { i, slot ->
        val cx = 120f + i * 130f
        drawCircle(Color(0xFF2C2C31), radius = 44f, center = Offset(cx, 282f), alpha = 0.9f)
        pIcon(tm, slot, cx, 282f, 48f)
    }
    // 4x2 media widget.
    val wy = 348f
    rrect(Color(0xFF232326), 48f, wy, 1164f, 142f, 44f, 0.97f)
    rrect(Brush.linearGradient(listOf(Color(0xFFFF375F), Color(0xFF7B2FF7)), start = Offset(72f, wy + 18f), end = Offset(178f, wy + 124f)), 72f, wy + 18f, 106f, 106f, 28f)
    pIcon(tm, AppSlot.Music, 125f, wy + 71f, 60f)
    txt(tm, pv(lang, "Медиакарточка 4×2", "4×2 media widget", "Tiện ích media 4×2", "4×2 媒体小组件"), 208f, wy + 28f, 31f, OC_TEXT, FontWeight.SemiBold, maxWidth = 660f)
    txt(tm, pv(lang, "Плеер в центре уведомлений", "Player in the notification center", "Trình phát trong trung tâm thông báo", "通知中心播放器"), 208f, wy + 78f, 25f, OC_MUTED, maxWidth = 700f)
    val pp = Path().apply {
        moveTo(1080f, wy + 48f)
        lineTo(1112f, wy + 71f)
        lineTo(1080f, wy + 94f)
        close()
    }
    drawPath(pp, Color.White)

    // Gap under the widget collapses.
    val fix = easeInOut(pseg(t, 0.22f, 0.56f))
    val gap = 128f * (1f - fix)
    val firstY = wy + 158f + gap
    if (gap > 8f) {
        val ga = (gap / 128f).coerceIn(0f, 1f)
        // dashed measuring bracket
        drawLine(OC_RED.copy(alpha = 0.8f * ga), Offset(34f, wy + 150f), Offset(34f, wy + 150f + gap), 4f, StrokeCap.Round)
        drawLine(OC_RED.copy(alpha = 0.8f * ga), Offset(24f, wy + 150f), Offset(44f, wy + 150f), 4f, StrokeCap.Round)
        drawLine(OC_RED.copy(alpha = 0.8f * ga), Offset(24f, wy + 150f + gap), Offset(44f, wy + 150f + gap), 4f, StrokeCap.Round)
        rrect(Color(0xFF3A2224), 760f, wy + 160f + gap / 2f - 27f, 370f, 54f, 27f, 0.92f * ga)
        txtC(tm, pv(lang, "Лишний пустой зазор", "Extra empty gap", "Khoảng trống thừa", "多余空白间隙"), 945f, wy + 160f + gap / 2f - 18f, 25f, Color(0xFFFF8A80), FontWeight.SemiBold, ga)
    }
    // Notifications.
    val cardH = 106f
    listOf(
        Triple(AppSlot.Messages, OriginPreviewAssets.label(AppSlot.Messages), pv(lang, "Привет! Как дела?", "Hey! How are you?", "Chào bạn! Khỏe không?", "你好！最近怎么样？")),
        Triple(AppSlot.Store, OriginPreviewAssets.label(AppSlot.Store), pv(lang, "Скидки недели −50%", "Weekly deals −50%", "Ưu đãi tuần này −50%", "每周优惠 5 折")),
        Triple(AppSlot.Weather, OriginPreviewAssets.label(AppSlot.Weather), pv(lang, "Весь день без осадков", "Dry all day", "Khô ráo cả ngày", "全天无雨")),
    ).forEachIndexed { i, (slot, title, body) ->
        val y = firstY + i * (cardH + 12f)
        if (y < H - 10f) {
            rrect(Color(0xFF26262A), 54f, y, 1152f, cardH, 38f, 0.96f)
            pIcon(tm, slot, 118f, y + cardH / 2f, 62f)
            txt(tm, title, 170f, y + 18f, 29f, OC_TEXT, FontWeight.SemiBold, maxWidth = 640f)
            txt(tm, body, 170f, y + 56f, 25f, Color(0xFFD1D1D6), maxWidth = 860f)
            txt(tm, clock, 1156f, y + 20f, 23f, OC_MUTED)
        }
    }
    oPillChip(tm, pv(lang, "Без пустого зазора в шторке", "No empty gap in the shade", "Không còn khoảng trống trong bảng thông báo", "通知栏不再有多余空白"), 630f, H - 34f, Color(0xFF1B2A1E), OC_GREEN, pseg(t, 0.62f, 0.78f) * 0.95f, check = true)
}

private fun DrawScope.sceneOSettingsHomeEntry(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.82f)
    oStatusBar(tm, clock, t, notifSlots = emptyList(), islandAlpha = 0f)
    txt(tm, pv(lang, "Настройки", "Settings", "Cài đặt", "设置"), 58f, 118f, 54f, OC_TEXT, FontWeight.Bold)
    // Search bar.
    rrect(Color(0xFF25262B), 48f, 200f, 1164f, 70f, 35f)
    drawCircle(OC_MUTED, radius = 12f, center = Offset(96f, 235f), style = Stroke(4.5f))
    drawLine(OC_MUTED, Offset(105f, 244f), Offset(118f, 257f), 4.5f, StrokeCap.Round)
    txt(tm, pv(lang, "Поиск настроек", "Search settings", "Tìm kiếm cài đặt", "搜索设置"), 142f, 224f, 27f, OC_MUTED)
    // Highlighted OriginHooks entry sliding in.
    val enter = easeOut(pseg(t, 0.06f, 0.26f))
    val ry = 294f - (1f - enter) * 36f
    val pulse = 0.5f + 0.5f * pwave(t, 1.6f)
    rrect(Color.Black.copy(alpha = 0.25f * enter), 48f, ry + 8f, 1164f, 94f, 40f, enter)
    rrect(Color(0xFF24262D), 48f, ry, 1164f, 94f, 40f, 0.98f * enter)
    rstroke(OC_ORANGE.copy(alpha = (0.35f + 0.45f * pulse) * enter), 48f, ry, 1164f, 94f, 40f, 3f, enter)
    rrect(Brush.linearGradient(listOf(Color(0xFFFF7A18), Color(0xFFFF3B30)), start = Offset(74f, ry + 16f), end = Offset(136f, ry + 78f)), 74f, ry + 16f, 62f, 62f, 18f, enter)
    txtC(tm, "OH", 105f, ry + 28f, 29f, Color.White, FontWeight.Bold, enter)
    txt(tm, "OriginHooks", 162f, ry + 17f, 32f, OC_TEXT, FontWeight.SemiBold, enter)
    txt(tm, pv(lang, "Модуль, функции и настройки", "Module, features and settings", "Mô-đun, tính năng và cài đặt", "模块、功能与设置"), 162f, ry + 56f, 23f, OC_MUTED, FontWeight.Normal, enter, maxWidth = 820f)
    // New badge.
    val bw = 176f
    rrect(Color(0xFF3A2A16), 1010f - bw, ry + 28f, bw, 38f, 19f, 0.95f * enter)
    txtC(tm, pv(lang, "Новый пункт", "New entry", "Mục mới", "新入口"), 1010f - bw / 2f, ry + 34f, 21f, OC_ORANGE, FontWeight.SemiBold, enter)
    oChevron(1160f, ry + 47f, 28f, OC_MUTED, 0.8f)
    // Touch ripple on the entry.
    val tap = pseg(t, 0.34f, 0.56f)
    if (tap > 0.01f && tap < 0.99f) {
        drawCircle(OC_ORANGE.copy(alpha = 0.22f * (1f - tap)), radius = 20f + 70f * tap, center = Offset(470f, ry + 48f), style = Stroke(5f))
    }
    // Standard settings rows below.
    val groupY = 410f
    rrect(Color(0xFF1D1E23), 48f, groupY, 1164f, 152f, 40f)
    val rows = listOf(
        Triple(AppSlot.Settings, pv(lang, "WLAN", "WLAN", "WLAN", "WLAN"), pv(lang, "Домашняя сеть", "Home network", "Mạng nhà", "家庭网络")),
        Triple(AppSlot.Activity, pv(lang, "Bluetooth", "Bluetooth", "Bluetooth", "蓝牙"), pv(lang, "Galaxy Buds3", "Galaxy Buds3", "Galaxy Buds3", "Galaxy Buds3")),
    )
    rows.forEachIndexed { i, (slot, title, sub) ->
        val rowY = groupY + i * 76f
        pIcon(tm, slot, 102f, rowY + 38f, 44f)
        txt(tm, title, 150f, rowY + 10f, 28f, OC_TEXT, FontWeight.Medium)
        txt(tm, sub, 150f, rowY + 44f, 21f, OC_MUTED, maxWidth = 760f)
        oChevron(1160f, rowY + 38f, 24f, OC_MUTED, 0.6f)
        if (i == 0) drawRect(OC_LINE, Offset(150f, rowY + 75f), Size(1030f, 2f))
    }
    oPillChip(tm, pv(lang, "Ярлык OriginHooks в Настройках", "OriginHooks entry in Settings", "Mục OriginHooks trong Cài đặt", "设置中的 OriginHooks 入口"), 630f, H - 34f, Color(0xFF222226), OC_GREEN, pseg(t, 0.56f, 0.72f) * 0.95f, check = true)
}

private fun DrawScope.sceneODualSimSignalStack(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.44f)
    oHomeGrid(tm, t, W, H, dim = 0.38f, startY = 470f, rowStep = 124f, iconSize = 86f, showLabels = false, iconAlpha = 0.8f)
    // Compact custom status bar with stacked dual-SIM signal.
    txt(tm, clock, 60f, 40f, 42f, Color.White, FontWeight.SemiBold, shadow = true)
    // Battery pill.
    rrect(Color.White.copy(alpha = 0.94f), 1054f, 42f, 92f, 44f, 22f)
    txtC(tm, "43", 1088f, 48f, 29f, Color(0xFF161616), FontWeight.Bold)
    rrect(Color.White.copy(alpha = 0.75f), 1149f, 55f, 5f, 18f, 2.5f, 0.75f)
    oWifiArc(1010f, 76f, 26f, Color.White)
    val stackX = 902f
    val pulse = 0.5f + 0.5f * pwave(t, 1.8f)
    // Highlight halo around the stacked icon.
    rrect(OC_TEAL.copy(alpha = 0.24f * pulse), stackX - 14f, 34f, 92f, 68f, 22f)
    for (row in 0 until 2) {
        val topY = 44f + row * 28f
        val label = if (row == 0) "5G" else "4G"
        val bars = if (row == 0) 3 else 4
        txt(tm, label, stackX, topY - 2f, 19f, if (row == 0) OC_TEAL else Color.White, FontWeight.Bold, shadow = true)
        for (i in 0 until 4) {
            val bh = 7f + i * 3f
            val lit = i < bars
            rrect(if (lit) (if (row == 0) OC_TEAL else Color.White) else Color.White.copy(alpha = 0.3f), stackX + 36f + i * 10f, topY + 16f - bh, 6f, bh, 1.5f, if (lit) 1f else 0.5f)
        }
    }
    // Connector + zoomed callout card.
    val ca = easeOut(pseg(t, 0.10f, 0.34f))
    drawLine(OC_TEAL.copy(alpha = 0.6f * ca), Offset(946f, 104f), Offset(946f, 150f), 4f, StrokeCap.Round, alpha = ca)
    val cx = 270f
    val cy = 150f
    val cw = 720f
    val ch = 244f
    rrect(Color.Black.copy(alpha = 0.3f * ca), cx + 8f, cy + 12f, cw, ch, 52f)
    rrect(Color(0xFF1B1D22), cx, cy, cw, ch, 52f, 0.98f * ca)
    rstroke(OC_TEAL.copy(alpha = 0.45f * ca), cx, cy, cw, ch, 52f, 3f, ca)
    txt(tm, pv(lang, "Двухъярусный сигнал", "Stacked dual-signal", "Tín hiệu xếp chồng", "双层信号图标"), cx + 44f, cy + 28f, 34f, OC_TEXT, FontWeight.SemiBold, ca)
    txt(tm, pv(lang, "SIM 1 и SIM 2 в одном компактном значке", "SIM 1 and SIM 2 in one compact icon", "SIM 1 và SIM 2 trong một biểu tượng", "SIM 1 和 SIM 2 合并显示"), cx + 44f, cy + 76f, 24f, OC_MUTED, FontWeight.Normal, ca, maxWidth = cw - 80f)
    // Big stacked icon on the left.
    val sx = cx + 74f
    val sy = cy + 118f
    rrect(Color(0xFF10262B), cx + 44f, cy + 112f, 250f, 112f, 30f, ca)
    rrect(OC_TEAL.copy(alpha = 0.25f * pulse), cx + 44f, cy + 112f, 250f, 112f, 30f, ca)
    for (row in 0 until 2) {
        val by = sy + 6f + row * 46f
        val label = if (row == 0) "5G" else "4G"
        txt(tm, label, sx - 24f, by - 8f, 27f, if (row == 0) OC_TEAL else OC_TEXT, FontWeight.Bold, ca)
        for (i in 0 until 4) {
            val bh = 16f + i * 8f
            val lit = i < (if (row == 0) 3 else 4)
            rrect(if (lit) (if (row == 0) OC_TEAL else Color.White) else Color.White.copy(alpha = 0.25f), sx + 44f + i * 18f, by + 32f - bh, 11f, bh, 3f, ca)
        }
    }
    // Right legend.
    rrect(OC_TEAL, cx + 336f, cy + 130f, 28f, 28f, 8f, ca)
    txt(tm, "SIM 1 · 5G", cx + 382f, cy + 126f, 28f, OC_TEXT, FontWeight.Medium, ca)
    rrect(Color.White.copy(alpha = 0.75f), cx + 336f, cy + 182f, 28f, 28f, 8f, ca)
    txt(tm, "SIM 2 · 4G", cx + 382f, cy + 178f, 28f, OC_TEXT, FontWeight.Medium, ca)
    oPillChip(tm, pv(lang, "Две SIM в одном двухъярусном значке", "Two SIMs in one stacked icon", "Hai SIM trong một biểu tượng xếp chồng", "双卡合并为双层图标"), 630f, H - 46f, Color(0xFF222226), OC_GREEN, pseg(t, 0.46f, 0.62f) * 0.96f, check = true)
}

private fun DrawScope.sceneOExtinguishScreenOff(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.60f)
    oStatusBar(tm, clock, t, notifSlots = emptyList(), islandAlpha = 0f)
    // Control center sheet.
    rrect(Color(0xFF18181C), 0f, 108f, W, H - 60f, 56f, 0.98f)
    rrect(Color(0x55FFFFFF), 570f, 128f, 120f, 10f, 5f, 0.8f)
    txt(tm, pv(lang, "Центр управления", "Control center", "Trung tâm điều khiển", "控制中心"), 60f, 162f, 40f, OC_TEXT, FontWeight.Bold)
    txt(tm, pv(lang, "Экран", "Display", "Màn hình", "屏幕"), 60f, 228f, 25f, OC_MUTED, FontWeight.SemiBold)
    val tileW = 252f
    val tileH = 148f
    val gap = 20f
    val startX = 60f
    val tiles = listOf(
        Triple(AppSlot.Settings, pv(lang, "WLAN", "WLAN", "WLAN", "WLAN"), Color(0xFF2563EB)),
        Triple(AppSlot.Activity, pv(lang, "Bluetooth", "Bluetooth", "Bluetooth", "蓝牙"), Color(0xFF2563EB)),
        Triple(AppSlot.Browser, pv(lang, "Автоповорот", "Auto-rotate", "Tự xoay", "自动旋转"), Color(0xFF4B5563)),
        Triple(AppSlot.Clock, pv(lang, "Погасить экран", "Extinguish", "Tắt màn hình", "熄屏"), OC_ORANGE),
    )
    tiles.forEachIndexed { i, (slot, label, color) ->
        val tx = startX + i * (tileW + gap)
        val ty = 264f
        rrect(if (i == 3) Color(0xFF3B2A14) else Color(0xFF25262B), tx, ty, tileW, tileH, 40f)
        if (i == 3) rstroke(OC_ORANGE, tx, ty, tileW, tileH, 40f, 3f)
        drawCircle(color, radius = 28f, center = Offset(tx + 48f, ty + 48f))
        if (i == 3) {
            rstroke(Color.White, tx + 31f, ty + 29f, 34f, 38f, 7f, 4.5f)
            drawLine(Color.White, Offset(tx + 28f, ty + 62f), Offset(tx + 68f, ty + 30f), 4.5f, StrokeCap.Round)
        } else {
            pIcon(tm, slot, tx + 48f, ty + 48f, 34f)
        }
        txt(tm, label, tx + 28f, ty + 94f, 25f, OC_TEXT, FontWeight.Medium, maxWidth = tileW - 48f)
    }
    // Touch ripple on the Extinguish tile.
    val tapX = startX + 3 * (tileW + gap) + tileW / 2f
    val tapY = 264f + tileH / 2f
    val tap = pseg(t, 0.16f, 0.38f)
    if (tap > 0.01f && tap < 0.99f) {
        drawCircle(OC_ORANGE.copy(alpha = 0.45f * (1f - tap)), radius = 16f + 76f * tap, center = Offset(tapX, tapY), style = Stroke(6f))
    }
    // Explanation tile row in the sheet.
    rrect(Color(0xFF24242A), 60f, 444f, 1140f, 104f, 40f)
    oPvFlashlight(118f, 496f, 20f, OC_ORANGE)
    txt(tm, pv(lang, "Выключение OLED-панели", "OLED panel power off", "Tắt nguồn bảng OLED", "关闭 OLED 面板供电"), 164f, 464f, 29f, OC_TEXT, FontWeight.SemiBold, maxWidth = 980f)
    txt(tm, pv(lang, "Плитка в шторке и кнопка в GameCube", "Shade tile and GameCube button", "Ô trong bảng điều khiển và nút GameCube", "控制中心磁贴与 GameCube 按钮"), 164f, 504f, 23f, OC_MUTED, maxWidth = 980f)

    // Screen turns off.
    val off = easeInOut(pseg(t, 0.40f, 0.56f))
    if (off > 0.01f) {
        drawRect(Color.Black.copy(alpha = off), size = Size(W, H))
        val textA = easeOut(pseg(t, 0.52f, 0.66f))
        if (textA > 0.01f) {
            rstroke(Color.White.copy(alpha = 0.35f * textA), 580f, H / 2f - 126f, 100f, 64f, 16f, 5f)
            drawLine(Color.White.copy(alpha = 0.35f * textA), Offset(630f, H / 2f - 92f), Offset(630f, H / 2f - 72f), 5f, StrokeCap.Round)
            txtC(tm, pv(lang, "Экран выключен", "Screen off", "Màn hình đã tắt", "屏幕已关闭"), 630f, H / 2f - 42f, 42f, Color.White.copy(alpha = 0.92f * textA), FontWeight.SemiBold, textA)
            txtC(tm, pv(lang, "Питание OLED отключено · коснитесь для включения", "OLED power off · tap to wake", "Đã ngắt nguồn OLED · chạm để bật", "OLED 已断电 · 轻触唤醒"), 630f, H / 2f + 28f, 25f, Color.White.copy(alpha = 0.55f * textA), FontWeight.Medium, textA, maxWidth = 1000f)
        }
    }
    oPillChip(tm, pv(lang, "Extinguish: экран без сна", "Extinguish: screen off without sleep", "Extinguish: tắt màn hình không ngủ", "Extinguish：熄屏不休眠"), 630f, H - 42f, Color(0xFF222226), OC_GREEN, pseg(t, 0.58f, 0.74f) * 0.96f, check = true)
}

private fun DrawScope.sceneOHideDeviceAdmins(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.82f)
    oStatusBar(tm, clock, t, notifSlots = emptyList(), islandAlpha = 0f)
    oChevron(72f, 124f, 36f, OC_TEXT, 0.9f, left = true)
    txt(tm, pv(lang, "Безопасность", "Security", "Bảo mật", "安全"), 58f, 142f, 50f, OC_TEXT, FontWeight.Bold)
    oSectionLabel(tm, pv(lang, "Администраторы устройства", "Device admins", "Quản trị thiết bị", "设备管理器"), 60f, 200f)
    val cardY = 232f
    rrect(Color(0xFF1C1C1E), 48f, cardY, 1164f, 264f, 44f)
    val apps = listOf(
        AdminAppRow("F", Color(0xFF34C759), pv(lang, "Find My Device", "Find My Device", "Tìm thiết bị", "查找设备"), pv(lang, "Активен", "Active", "Đang hoạt động", "已激活")),
        AdminAppRow("S", Color(0xFF5E5CE6), "Shelter", pv(lang, "Рабочий профиль", "Work profile", "Hồ sơ công việc", "工作资料")),
        AdminAppRow("T", Color(0xFFFF9F0A), "Test DPC", pv(lang, "Активен", "Active", "Đang hoạt động", "已激活")),
    )
    apps.forEachIndexed { i, (letter, color, title, sub) ->
        val rowY = cardY + i * 88f
        val hide = easeInOut(pseg(t, 0.20f + i * 0.07f, 0.42f + i * 0.07f))
        val rowA = 1f - 0.80f * hide
        rrect(color, 78f, rowY + 18f, 52f, 52f, 16f, rowA)
        txtC(tm, letter, 104f, rowY + 28f, 27f, Color.White, FontWeight.Bold, rowA)
        txt(tm, title, 154f, rowY + 18f, 29f, OC_TEXT, FontWeight.Medium, rowA, maxWidth = 620f)
        txt(tm, sub, 154f, rowY + 56f, 22f, if (hide > 0.5f) OC_GREEN else OC_MUTED, FontWeight.Medium, rowA, maxWidth = 620f)
        // Eye / eye-off indicator.
        val ex = 1112f
        val ey = rowY + 44f
        if (hide > 0.5f) {
            drawArc(Color(0xFF8E8E93), 0f, 360f, false, Offset(ex - 26f, ey - 16f), Size(52f, 32f), style = Stroke(4f), alpha = rowA)
            drawCircle(Color(0xFF8E8E93), radius = 7f, center = Offset(ex, ey), alpha = rowA)
            drawLine(OC_RED, Offset(ex - 24f, ey + 20f), Offset(ex + 24f, ey - 20f), 4.5f, StrokeCap.Round, alpha = rowA)
        } else {
            drawArc(Color(0xFF8E8E93), 0f, 360f, false, Offset(ex - 26f, ey - 16f), Size(52f, 32f), style = Stroke(4f), alpha = 0.85f)
            drawCircle(Color(0xFF8E8E93), radius = 7f, center = Offset(ex, ey), alpha = 0.85f)
        }
        if (i < 2) drawRect(OC_LINE, Offset(154f, rowY + 87f), Size(1000f, 2f))
    }
    // Hidden result summary.
    val sumA = easeOut(pseg(t, 0.50f, 0.68f))
    val sy = 516f
    rrect(Color(0xFF1B2A1E), 48f, sy, 1164f, 70f, 35f, 0.95f * sumA)
    rstroke(OC_GREEN.copy(alpha = 0.4f * sumA), 48f, sy, 1164f, 70f, 35f, 2.5f, sumA)
    drawCircle(OC_GREEN, radius = 20f, center = Offset(98f, sy + 35f), alpha = sumA)
    oCheck(98f, sy + 35f, 18f, Color.White, stroke = 4.5f, alpha = sumA)
    txt(tm, pv(lang, "Приложения видят: 0 администраторов", "Apps see: 0 device admins", "Ứng dụng thấy: 0 quản trị viên", "应用可见：0 个设备管理器"), 134f, sy + 20f, 27f, OC_GREEN, FontWeight.SemiBold, sumA, maxWidth = 1040f)
    oPillChip(tm, pv(lang, "Администраторы скрыты от выбранных приложений", "Admins hidden from selected apps", "Ẩn quản trị viên khỏi ứng dụng đã chọn", "对选定应用隐藏设备管理器"), 630f, H - 30f, Color(0xFF222226), OC_GREEN, pseg(t, 0.62f, 0.78f) * 0.95f, check = true)
}

private fun DrawScope.sceneOHideRotationSuggestion(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.20f)
    oStatusBar(tm, clock, t, notifSlots = emptyList())
    oHomeGrid(tm, t, W, H, dim = 0.22f, startY = 340f)
    oDock(tm, H, iconAlpha = 0.9f)
    // Auto-rotate off chip under the status bar.
    rrect(Color(0xFF222226), 360f, 118f, 540f, 62f, 31f, 0.94f)
    oLockShape(410f, 148f, 24f, OC_MUTED, 0.9f)
    txt(tm, pv(lang, "Автоповорот выключен", "Auto-rotate is off", "Tự xoay đang tắt", "自动旋转已关闭"), 444f, 132f, 26f, Color(0xFFD1D1D6), FontWeight.Medium, 0.95f)
    // Floating rotate suggestion button appears then gets hidden.
    val appear = easeOut(pseg(t, 0.08f, 0.24f)) * (1f - easeIn(pseg(t, 0.42f, 0.56f)))
    val hiddenA = easeOut(pseg(t, 0.50f, 0.66f))
    val cx = 1082f
    val cy = H - 174f
    if (appear > 0.01f) {
        val bob = sin(t * 4f * PI.toFloat()).toFloat() * 4f * appear
        rrect(Color.Black.copy(alpha = 0.3f * appear), cx - 64f, cy - 64f + bob + 8f, 128f, 128f, 64f)
        drawCircle(Color(0xFFE9E9EE), radius = 62f, center = Offset(cx, cy + bob), alpha = 0.96f * appear)
        withTransform({ rotate(-24f + 12f * sin(t * 6f * PI.toFloat()).toFloat(), pivot = Offset(cx, cy + bob)) }) {
            rstroke(Color(0xFF1C1C1E), cx - 18f, cy + bob - 32f, 36f, 64f, 9f, 5f, 0.9f * appear)
            drawCircle(Color(0xFF1C1C1E), radius = 3.5f, center = Offset(cx, cy + bob + 24f), alpha = appear)
        }
        drawArc(OC_BLUE, -120f, 90f, false, Offset(cx - 42f, cy + bob - 42f), Size(84f, 84f), style = Stroke(5f, cap = StrokeCap.Round), alpha = appear)
        drawArc(OC_BLUE, 60f, 90f, false, Offset(cx - 42f, cy + bob - 42f), Size(84f, 84f), style = Stroke(5f, cap = StrokeCap.Round), alpha = appear)
        // label
        rrect(Color(0xFF222226), cx - 230f, cy + bob - 30f, 142f, 60f, 30f, 0.94f * appear)
        txtC(tm, pv(lang, "Повернуть", "Rotate", "Xoay", "旋转"), cx - 159f, cy + bob - 19f, 25f, OC_TEXT, FontWeight.SemiBold, appear)
    }
    if (hiddenA > 0.01f) {
        // Dashed ghost slot showing the button no longer appears.
        drawCircle(Color.White.copy(alpha = 0.10f * hiddenA), radius = 62f, center = Offset(cx, cy))
        drawCircle(OC_RED.copy(alpha = 0.55f * hiddenA), radius = 62f, center = Offset(cx, cy), style = Stroke(4f))
        oCross(cx, cy, 46f, OC_RED, stroke = 8f, alpha = hiddenA)
        rrect(Color(0xFF3A2224), cx - 262f, cy - 30f, 176f, 60f, 30f, 0.94f * hiddenA)
        txtC(tm, pv(lang, "Скрыто", "Hidden", "Đã ẩn", "已隐藏"), cx - 174f, cy - 19f, 25f, Color(0xFFFF8A80), FontWeight.SemiBold, hiddenA)
    }
    oPillChip(tm, pv(lang, "Кнопка поворота больше не появляется", "Rotation suggestion stays hidden", "Nút xoay không còn xuất hiện", "不再弹出旋转按钮"), 630f, H - 46f, Color(0xFF222226), OC_GREEN, pseg(t, 0.58f, 0.74f) * 0.96f, check = true)
}

private fun DrawScope.sceneOIslandAodMusic(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    // Real OriginOS NightPearl AOD: dim clock + date + compact music row (rounded cover + Track｜Artist).
    drawRect(Color(0xFF040406), size = Size(W, H))
    txtC(tm, clock, 630f, 108f, 168f, Color(0xFFE8E8EC), FontWeight.Thin, 0.92f)
    txtC(tm, pv(lang, "Понедельник, 22 декабря", "Monday, December 22", "Thứ Hai, 22 tháng 12", "12月22日 星期一"), 630f, 294f, 30f, Color(0xFF8E8E93), FontWeight.Medium, 0.9f)

    // Compact horizontal AOD music row below the clock (matches NightPearl ll_aod_music_container).
    val glow = 0.5f + 0.5f * pwave(t, 0.8f)
    val rw = 590f
    val rx = 630f - rw / 2f
    val ry = 368f
    val rh = 92f
    rrect(Color(0xFF121216), rx, ry, rw, rh, 46f, 0.95f)
    rstroke(Color(0x28FFFFFF), rx, ry, rw, rh, 46f, 2f)
    // Small colorful rounded album cover replacing the monochrome music note icon.
    val artS = 60f
    val ax = rx + 22f
    val ay = ry + (rh - artS) / 2f
    rrect(Brush.linearGradient(listOf(Color(0xFFFF375F), Color(0xFFFF9F0A), Color(0xFF7B2FF7)), start = Offset(ax, ay), end = Offset(ax + artS, ay + artS)), ax, ay, artS, artS, 16f)
    drawCircle(Color.White.copy(alpha = 0.25f + 0.15f * glow), radius = 14f, center = Offset(ax + artS / 2f, ay + artS / 2f))
    txt(tm, "Magnetic｜ILLIT", ax + artS + 24f, ry + 26f, 32f, Color(0xFFEDEDEF), FontWeight.Medium, 0.95f, maxWidth = rw - 130f)

    // Small AOD badge & dim fingerprint icon below.
    rrect(Color(0xFF1C1C1E), 1010f, 54f, 190f, 48f, 24f, 0.9f)
    txtC(tm, "AOD", 1105f, 63f, 24f, Color(0xFFB0B0B5), FontWeight.SemiBold, 0.9f)
    oFingerprint(630f, H - 126f, 40f, Color(0xFF8E8E93), 0.55f)
    oPillChip(tm, pv(lang, "Обложка и трек на Always-On Display", "Cover art & track on Always-On Display", "Bìa nhạc & tên bài trên AOD", "息屏显示封面与歌曲"), 630f, H - 40f, Color(0xFF1C1C20), OC_GREEN, 0.95f, check = true)
}

private fun DrawScope.sceneOIslandGlow(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.52f)
    oStatusBar(tm, clock, t, notifSlots = emptyList(), islandAlpha = 0f)
    oHomeGrid(tm, t, W, H, dim = 0.36f, startY = 390f, rowStep = 122f, iconSize = 86f, showLabels = false)
    val modeF = t * 3f
    val mode = modeF.toInt().coerceIn(0, 2)
    val pulse = 0.55f + 0.45f * pwave(t, 2f)
    val colors = when (mode) {
        0 -> listOf(Color(0xFFFF4D8D), Color(0xFFBF5AF2), Color(0xFF7B2FF7))
        1 -> listOf(OC_RED, OC_ORANGE, OC_YELLOW, OC_GREEN, OC_TEAL, OC_BLUE, OC_PURPLE)
        else -> listOf(OC_TEAL, OC_BLUE, OC_GREEN)
    }
    val ix = 330f
    val iw = 600f
    val iy = 32f
    val ih = 100f
    // Breathing outer glow layers.
    for (i in 3 downTo 1) {
        val c = colors[i % colors.size]
        rrect(c.copy(alpha = 0.10f * pulse), ix - i * 11f, iy - i * 11f, iw + i * 22f, ih + i * 22f, 50f + i * 11f)
    }
    rrect(Color(0xFF050505), ix, iy, iw, ih, 50f)
    // Running neon border.
    drawRoundRect(
        brush = Brush.horizontalGradient(colors, startX = ix, endX = ix + iw),
        topLeft = Offset(ix - 4f, iy - 4f),
        size = Size(iw + 8f, ih + 8f),
        cornerRadius = CornerRadius(54f, 54f),
        style = Stroke(width = 6f),
        alpha = 0.80f + 0.20f * pulse,
    )
    pIcon(tm, AppSlot.Music, ix + 72f, 82f, 58f)
    txt(tm, "Magnetic", ix + 122f, 46f, 33f, OC_TEXT, FontWeight.SemiBold, maxWidth = 300f)
    txt(tm, "ILLIT", ix + 122f, 90f, 23f, OC_MUTED, FontWeight.Medium, maxWidth = 300f)
    for (i in 0 until 4) {
        val frac = 0.28f + 0.72f * (0.5f + 0.5f * sin((t * 2.6f + i * 0.23f) * 2.0 * PI).toFloat())
        val bh = 40f * frac
        rrect(if (i == 0) OC_ORANGE else Color.White.copy(alpha = 0.92f), ix + iw - 112f + i * 15f, 82f - bh / 2f, 8f, bh, 4f)
    }
    // Glow mode selector chips.
    val labels = listOf(
        pv(lang, "Автоцвет обложки", "Cover auto-color", "Màu bìa tự động", "封面自动取色"),
        "RGB",
        pv(lang, "Свой цвет", "Custom color", "Màu tùy chọn", "自定义颜色"),
    )
    val rowY = 190f
    val widths = listOf(360f, 170f, 270f)
    var total = widths.sum() + 20f * 2f
    var x = 630f - total / 2f
    labels.forEachIndexed { i, label ->
        val selected = i == mode
        rrect(if (selected) Color(0xFF2A2C36) else Color(0xFF1C1C20), x, rowY, widths[i], 68f, 34f, 0.95f)
        if (selected) rstroke(Color(0xFFB7D2FF), x, rowY, widths[i], 68f, 34f, 2.5f, 0.9f)
        txtC(tm, label, x + widths[i] / 2f, rowY + 18f, 25f, if (selected) OC_TEXT else OC_MUTED, if (selected) FontWeight.SemiBold else FontWeight.Medium, 0.96f, maxWidth = widths[i] - 40f)
        x += widths[i] + 20f
    }
    // Central media card tinted by the current glow palette.
    val cy = 300f
    rrect(Color.Black.copy(alpha = 0.25f), 300f, cy + 12f, 660f, 176f, 52f)
    rrect(Color(0xFF1D1D22), 300f, cy, 660f, 176f, 52f, 0.97f)
    drawRoundRect(
        brush = Brush.horizontalGradient(colors, startX = 300f, endX = 960f),
        topLeft = Offset(302f, cy + 2f),
        size = Size(656f, 172f),
        cornerRadius = CornerRadius(50f, 50f),
        style = Stroke(width = 3f),
        alpha = 0.55f + 0.25f * pulse,
    )
    rrect(Brush.linearGradient(listOf(Color(0xFFFF375F), Color(0xFF7B2FF7)), start = Offset(330f, cy + 30f), end = Offset(446f, cy + 146f)), 330f, cy + 30f, 116f, 116f, 30f)
    pIcon(tm, AppSlot.Music, 388f, cy + 88f, 64f)
    txt(tm, pv(lang, "Свечение Atomic Island", "Atomic Island glow", "Ánh sáng Atomic Island", "Atomic Island 光效"), 476f, cy + 44f, 32f, OC_TEXT, FontWeight.SemiBold, maxWidth = 450f)
    txt(tm, pv(lang, "Дышащая рамка · режим ${mode + 1}/3", "Breathing frame · mode ${mode + 1}/3", "Khung phát sáng · chế độ ${mode + 1}/3", "呼吸边框 · 模式 ${mode + 1}/3"), 476f, cy + 96f, 24f, Color(0xFFD1D1D6), FontWeight.Medium, maxWidth = 450f)
    oPillChip(tm, pv(lang, "Светящаяся рамка вокруг Острова", "Glowing frame around the island", "Khung phát sáng quanh đảo", "灵动岛发光边框"), 630f, H - 46f, Color(0xFF222226), OC_GREEN, pseg(t, 0.60f, 0.76f) * 0.96f, check = true)
}

private fun DrawScope.sceneOIslandLyricStrip(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.48f)
    oStatusBar(tm, clock, t, notifSlots = emptyList(), islandAlpha = 0f)
    oHomeGrid(tm, t, W, H, dim = 0.36f, startY = 430f, rowStep = 122f, iconSize = 86f, showLabels = false)
    // Expanded island pill.
    val ix = 360f
    val iw = 540f
    val iy = 28f
    val ih = 92f
    rrect(Color.Black.copy(alpha = 0.32f), ix + 6f, iy + 8f, iw, ih, 46f)
    rrect(Color(0xFF050505), ix, iy, iw, ih, 46f, 0.99f)
    rstroke(Color(0x33FFFFFF), ix, iy, iw, ih, 46f, 2.5f, 0.8f)
    pIcon(tm, AppSlot.Music, ix + 66f, iy + ih / 2f, 56f)
    txt(tm, "Magnetic", ix + 112f, iy + 18f, 31f, OC_TEXT, FontWeight.SemiBold, maxWidth = 300f)
    txt(tm, "ILLIT", ix + 112f, iy + 56f, 22f, OC_MUTED, FontWeight.Medium, maxWidth = 300f)
    for (i in 0 until 4) {
        val frac = 0.28f + 0.72f * (0.5f + 0.5f * sin((t * 2.6f + i * 0.23f) * 2.0 * PI).toFloat())
        val bh = 36f * frac
        rrect(if (i == 0) Color(0xFFFF6B9A) else Color.White.copy(alpha = 0.92f), ix + iw - 104f + i * 15f, iy + ih / 2f - bh / 2f, 8f, bh, 4f)
    }
    // Translucent lyric capsule below the island, tinted by album art.
    val sx = 300f
    val sy = 140f
    val sw = 660f
    val sh = 72f
    rrect(Color.Black.copy(alpha = 0.22f), sx + 6f, sy + 8f, sw, sh, 36f)
    rrect(Brush.horizontalGradient(listOf(Color(0xFFFF4D8D), Color(0xFF7B2FF7)), startX = sx, endX = sx + sw), sx, sy, sw, sh, 36f, 0.34f)
    rrect(Color(0x660E0E14), sx, sy, sw, sh, 36f)
    rstroke(Color(0x66FF8FB8), sx, sy, sw, sh, 36f, 2.5f, 0.9f)
    val lines = listOf(
        pv(lang, "Ты магнит — я притягиваюсь", "You are magnetic, I keep pulling close", "Em là nam châm, anh bị hút về", "你像磁铁 我被吸引"),
        pv(lang, "Каждый взгляд — новый виток", "Every look is a brand-new orbit", "Mỗi ánh nhìn là một quỹ đạo mới", "每一个眼神都是新轨道"),
        pv(lang, "Не отпускай меня", "Never let me go", "Đừng buông tay anh", "别放开我"),
    )
    val seg = (t * lines.size).coerceIn(0f, lines.size - 0.0001f)
    val idx = seg.toInt().coerceIn(0, lines.size - 1)
    val frac = seg - idx
    val line = lines[idx]
    txtC(tm, line, 630f, sy + 21f, 29f, Color(0xFFD1D1D6), FontWeight.Medium, 0.88f, maxWidth = sw - 60f)
    val fillX = sx + 16f + (sw - 32f) * frac
    clipRect(sx + 14f, sy, fillX, sy + sh) {
        txtC(tm, line, 630f, sy + 21f, 29f, Color(0xFFFFC1D9), FontWeight.Bold, 1f, maxWidth = sw - 60f)
    }
    // Little karaoke cursor dot.
    drawCircle(Color.White, radius = 5f, center = Offset(fillX, sy + sh / 2f), alpha = 0.9f)
    // Music control card floating below.
    val cA = 0.95f
    val cy = 252f
    rrect(Color.Black.copy(alpha = 0.25f), 116f, cy + 12f, 1028f, 220f, 52f)
    rrect(Color(0xFF1C1C20), 116f, cy, 1028f, 220f, 52f, 0.97f)
    rrect(Brush.linearGradient(listOf(Color(0xFFFF375F), Color(0xFF7B2FF7)), start = Offset(148f, cy + 34f), end = Offset(300f, cy + 186f)), 148f, cy + 34f, 152f, 152f, 38f)
    pIcon(tm, AppSlot.Music, 224f, cy + 110f, 86f)
    txt(tm, pv(lang, "Синхронный текст песни", "Synced song lyrics", "Lời bài hát đồng bộ", "同步歌词"), 332f, cy + 38f, 37f, OC_TEXT, FontWeight.SemiBold, cA, maxWidth = 700f)
    txt(tm, pv(lang, "Spotify · YouTube Music · и другие плееры", "Spotify · YouTube Music · and other players", "Spotify · YouTube Music · và trình phát khác", "Spotify · YouTube Music 等播放器"), 332f, cy + 92f, 25f, OC_MUTED, FontWeight.Medium, cA, maxWidth = 700f)
    // Progress bar + fake controls.
    val barX = 332f
    val barW = 740f
    val barY = cy + 164f
    rrect(Color(0xFF34343A), barX, barY, barW, 8f, 4f)
    rrect(Color(0xFFFF6B9A), barX, barY, barW * (0.25f + 0.08f * t), 8f, 4f, 0.95f)
    // Tiny equalizer under the track title.
    for (i in 0 until 5) {
        val frac2 = 0.25f + 0.75f * pwave(t, 2.4f, i * 0.17f)
        val bh = 26f * frac2
        rrect(Color(0xFFFF8FB8), 332f + i * 16f, cy + 140f - bh, 8f, bh, 4f, 0.9f)
    }
    oPillChip(tm, pv(lang, "Караоке-строка под Островом", "Karaoke lyric strip under the island", "Dòng karaoke dưới đảo", "灵动岛下方歌词条"), 630f, H - 46f, Color(0xFF222226), OC_GREEN, pseg(t, 0.58f, 0.74f) * 0.96f, check = true)
}

private fun DrawScope.sceneOIslandSystemEvents(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.48f)
    oStatusBar(tm, clock, t, notifSlots = emptyList(), islandAlpha = 0f)
    oHomeGrid(tm, t, W, H, dim = 0.38f, startY = 410f, rowStep = 122f, iconSize = 86f, showLabels = false)
    val f = t * 4f
    val phase = f.toInt().coerceIn(0, 3)
    val fp = (f - phase).coerceIn(0f, 1f)
    val enter = easeOut(pseg(t, 0.02f, 0.12f))
    val iw = 300f + 380f * enter
    val ix = 630f - iw / 2f
    val iy = 28f
    val ih = 100f
    rrect(Color.Black.copy(alpha = 0.35f * enter), ix + 6f, iy + 10f, iw, ih, 50f)
    rrect(Color(0xFF050505), ix, iy, iw, ih, 50f, 0.99f * enter)
    rstroke(Color(0x33FFFFFF), ix, iy, iw, ih, 50f, 2.5f, 0.8f * enter)
    val iconCx = ix + 64f
    val iconCy = iy + ih / 2f
    when (phase) {
        0 -> {
            // FlashCharge / battery.
            drawCircle(OC_YELLOW.copy(alpha = 0.18f), radius = 42f, center = Offset(iconCx, iconCy))
            drawCircle(OC_YELLOW, radius = 32f, center = Offset(iconCx, iconCy))
            oBolt(iconCx, iconCy, 19f, Color(0xFF1A1A1D))
            txt(tm, pv(lang, "FlashCharge 120 Вт", "FlashCharge 120W", "FlashCharge 120W", "FlashCharge 120W"), iconCx + 54f, iy + 24f, 30f, OC_TEXT, FontWeight.SemiBold, enter, maxWidth = iw - 260f)
            txt(tm, pv(lang, "Зарядка · 43%", "Charging · 43%", "Đang sạc · 43%", "充电中 · 43%"), iconCx + 54f, iy + 64f, 23f, OC_YELLOW, FontWeight.Medium, enter)
            val bx = ix + iw - 100f
            rstroke(Color.White.copy(alpha = 0.8f), bx, iy + 38f, 62f, 30f, 9f, 3.5f, 0.9f)
            rrect(Color.White.copy(alpha = 0.8f), bx + 66f, iy + 47f, 6f, 12f, 3f, 0.8f)
            rrect(OC_YELLOW, bx + 5f, iy + 43f, 52f * 0.43f, 20f, 5f, 0.95f)
            txtC(tm, "43%", bx + 31f, iy + 73f, 19f, OC_MUTED, FontWeight.Medium, 0.9f)
        }
        1 -> {
            // Bluetooth TWS battery.
            drawCircle(OC_BLUE.copy(alpha = 0.20f), radius = 42f, center = Offset(iconCx, iconCy))
            drawCircle(OC_BLUE, radius = 32f, center = Offset(iconCx, iconCy))
            oPvBluetooth(iconCx, iconCy, 19f, Color.White)
            txt(tm, "Galaxy Buds3", iconCx + 54f, iy + 24f, 30f, OC_TEXT, FontWeight.SemiBold, enter, maxWidth = iw - 220f)
            txt(tm, pv(lang, "Батарея TWS · 82%", "TWS battery · 82%", "Pin TWS · 82%", "耳机电池 · 82%"), iconCx + 54f, iy + 64f, 23f, OC_BLUE, FontWeight.Medium, enter)
            txtR(tm, "82%", ix + iw - 36f, iy + 30f, 34f, OC_GREEN, FontWeight.Bold, enter)
        }
        2 -> {
            // Flashlight with one-tap off button.
            drawCircle(OC_YELLOW.copy(alpha = 0.20f), radius = 42f, center = Offset(iconCx, iconCy))
            drawCircle(OC_YELLOW, radius = 32f, center = Offset(iconCx, iconCy))
            oPvFlashlight(iconCx, iconCy, 19f, Color(0xFF1A1A1D))
            txt(tm, pv(lang, "Фонарик включён", "Flashlight is on", "Đèn pin đang bật", "手电筒已开启"), iconCx + 54f, iy + 24f, 30f, OC_TEXT, FontWeight.SemiBold, enter, maxWidth = iw - 230f)
            txt(tm, pv(lang, "Нажмите, чтобы выключить", "Tap to turn off", "Chạm để tắt", "点击关闭"), iconCx + 54f, iy + 64f, 23f, OC_YELLOW, FontWeight.Medium, enter, maxWidth = iw - 220f)
            // Off button capsule.
            rrect(Color(0xFF2C2C31), ix + iw - 126f, iy + 28f, 90f, 46f, 23f, enter)
            txtC(tm, pv(lang, "Выкл", "Off", "Tắt", "关闭"), ix + iw - 81f, iy + 38f, 22f, OC_TEXT, FontWeight.SemiBold, enter)
        }
        else -> {
            // Microphone / camera privacy indicator.
            val pp = 0.55f + 0.45f * pwave(t, 2f)
            drawCircle(OC_GREEN.copy(alpha = 0.20f), radius = 42f, center = Offset(iconCx, iconCy))
            drawCircle(OC_GREEN.copy(alpha = 0.25f * pp), radius = 35f + 8f * pp, center = Offset(iconCx, iconCy))
            drawCircle(OC_GREEN, radius = 26f, center = Offset(iconCx, iconCy))
            txtC(tm, "●", iconCx, iconCy - 22f, 30f, Color(0xFF0A1A0E), FontWeight.Bold, 1f)
            txt(tm, pv(lang, "Микрофон используется", "Microphone in use", "Micrô đang được dùng", "麦克风正在使用"), iconCx + 54f, iy + 24f, 30f, OC_TEXT, FontWeight.SemiBold, enter, maxWidth = iw - 120f)
            txt(tm, pv(lang, "Индикатор камеры и микрофона", "Camera and microphone indicator", "Chỉ báo camera và micrô", "相机与麦克风指示器"), iconCx + 54f, iy + 64f, 23f, OC_GREEN, FontWeight.Medium, enter, maxWidth = iw - 120f)
        }
    }
    // Event selector row under the island.
    val rowY = 168f
    val labels = listOf(
        pv(lang, "Зарядка", "Charging", "Sạc", "充电"),
        "TWS",
        pv(lang, "Фонарик", "Flashlight", "Đèn pin", "手电筒"),
        pv(lang, "Приватность", "Privacy", "Riêng tư", "隐私"),
    )
    val chipW = 216f
    val gap = 16f
    val startX = 630f - (chipW * 4f + gap * 3f) / 2f
    labels.forEachIndexed { i, label ->
        val x = startX + i * (chipW + gap)
        val active = i == phase
        rrect(if (active) Color(0xFF243D2E) else Color(0xFF1C1C20), x, rowY, chipW, 56f, 28f, 0.95f)
        if (active) rstroke(OC_GREEN.copy(alpha = 0.55f), x, rowY, chipW, 56f, 28f, 2.5f, 0.95f)
        txtC(tm, label, x + chipW / 2f, rowY + 14f, 24f, if (active) OC_GREEN else OC_MUTED, if (active) FontWeight.SemiBold else FontWeight.Medium, 0.95f, maxWidth = chipW - 30f)
    }
    // Detail card for the active event.
    val ca = 0.96f
    val cy = 258f
    rrect(Color.Black.copy(alpha = 0.24f), 150f, cy + 12f, 960f, 152f, 48f)
    rrect(Color(0xFF1B1C21), 150f, cy, 960f, 152f, 48f, 0.97f)
    rstroke(Color(0x1FFFFFFF), 150f, cy, 960f, 152f, 48f, 2f, 0.9f)
    when (phase) {
        0 -> {
            drawCircle(OC_YELLOW.copy(alpha = 0.16f), radius = 38f, center = Offset(226f, cy + 76f))
            oBolt(226f, cy + 76f, 24f, OC_YELLOW)
            txt(tm, pv(lang, "Быстрая зарядка FlashCharge", "FlashCharge fast charging", "Sạc nhanh FlashCharge", "FlashCharge 闪充"), 292f, cy + 34f, 32f, OC_TEXT, FontWeight.SemiBold, ca, maxWidth = 760f)
            txt(tm, pv(lang, "Мощность и процент заряда на Острове", "Power and battery percentage in the island", "Công suất và phần trăm pin trên đảo", "灵动岛显示功率与电量"), 292f, cy + 88f, 25f, OC_MUTED, FontWeight.Medium, ca, maxWidth = 760f)
        }
        1 -> {
            drawCircle(OC_BLUE.copy(alpha = 0.16f), radius = 38f, center = Offset(226f, cy + 76f))
            oPvBluetooth(226f, cy + 76f, 24f, OC_BLUE)
            txt(tm, pv(lang, "Батарея Bluetooth-наушников TWS", "TWS Bluetooth earbuds battery", "Pin tai nghe Bluetooth TWS", "TWS 蓝牙耳机电池"), 292f, cy + 34f, 32f, OC_TEXT, FontWeight.SemiBold, ca, maxWidth = 760f)
            txt(tm, pv(lang, "Уровень заряда подключённого устройства", "Battery level of the connected device", "Mức pin của thiết bị đã kết nối", "已连接设备的电量"), 292f, cy + 88f, 25f, OC_MUTED, FontWeight.Medium, ca, maxWidth = 760f)
        }
        2 -> {
            drawCircle(OC_YELLOW.copy(alpha = 0.16f), radius = 38f, center = Offset(226f, cy + 76f))
            oPvFlashlight(226f, cy + 76f, 23f, OC_YELLOW)
            txt(tm, pv(lang, "Фонарик выключается в одно касание", "Flashlight turns off in one tap", "Tắt đèn pin chỉ với một chạm", "一键关闭手电筒"), 292f, cy + 34f, 32f, OC_TEXT, FontWeight.SemiBold, ca, maxWidth = 760f)
            txt(tm, pv(lang, "Кнопка выключения прямо в капсуле Острова", "Off button right in the island capsule", "Nút tắt ngay trong viên nang đảo", "灵动岛胶囊内直接关闭"), 292f, cy + 88f, 25f, OC_MUTED, FontWeight.Medium, ca, maxWidth = 760f)
        }
        else -> {
            drawCircle(OC_GREEN.copy(alpha = 0.16f), radius = 38f, center = Offset(226f, cy + 76f))
            drawCircle(OC_GREEN, radius = 13f, center = Offset(226f, cy + 76f))
            txt(tm, pv(lang, "Индикатор микрофона и камеры", "Microphone and camera indicator", "Chỉ báo micrô và camera", "麦克风与相机指示器"), 292f, cy + 34f, 32f, OC_TEXT, FontWeight.SemiBold, ca, maxWidth = 760f)
            txt(tm, pv(lang, "Зелёный индикатор активного доступа", "Green indicator for active access", "Chỉ báo xanh khi đang truy cập", "访问时的绿色指示"), 292f, cy + 88f, 25f, OC_MUTED, FontWeight.Medium, ca, maxWidth = 760f)
        }
    }
    oPillChip(tm, pv(lang, "Системные события на Острове", "System events in the island", "Sự kiện hệ thống trên đảo", "灵动岛系统事件"), 630f, H - 46f, Color(0xFF222226), OC_GREEN, pseg(t, 0.60f, 0.76f) * 0.96f, check = true)
}

private fun DrawScope.sceneOMusicCoverFlip(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oBlurredLyricsBackdrop(W, H)
    oStatusBar(tm, clock, t, notifSlots = emptyList(), islandAlpha = 1f, islandExpand = 1f)
    // Expanded Origin Island music capsule (covers the idle pill; islandExpand=1 suppresses the
    // left status clock which would otherwise sit under the capsule).
    val iw = 1040f
    val ix = 630f - iw / 2f
    rrect(Color.Black.copy(alpha = 0.35f), ix + 6f, 34f, iw, 112f, 56f)
    rrect(Color(0xFF050505), ix, 24f, iw, 112f, 56f, 0.99f)
    rstroke(Color(0x33FFFFFF), ix, 24f, iw, 112f, 56f, 2.5f, 0.8f)
    pIcon(tm, AppSlot.Music, ix + 68f, 80f, 62f)
    txt(tm, "Origin Player", ix + 126f, 42f, 30f, OC_TEXT, FontWeight.SemiBold)
    txt(tm, pv(lang, "Сейчас играет", "Now playing", "Đang phát", "正在播放"), ix + 126f, 80f, 23f, OC_MUTED, FontWeight.Medium)
    for (i in 0 until 4) {
        val frac = 0.28f + 0.72f * pwave(t, 2.4f, i * 0.17f)
        val bh = 36f * frac
        rrect(if (i == 0) OC_ORANGE else Color.White.copy(alpha = 0.92f), ix + iw - 116f + i * 15f, 80f - bh / 2f, 8f, bh, 4f)
    }

    // 3D Y-axis album card flip with a damped spring wobble after the swap.
    val flip = easeInOut(pseg(t, 0.22f, 0.56f))
    val wob = if (t > 0.56f) sin((t - 0.56f) * PI.toFloat() * 13f).toFloat() * (1f - pseg(t, 0.56f, 0.86f)) else 0f
    val angle = flip * PI.toFloat() + wob * 0.9f
    val front = cos(angle) >= 0f
    val sx = abs(cos(angle)).coerceAtLeast(0.04f)
    val cx = 630f
    val cy = 308f
    val cs = 258f
    rrect(Color.Black.copy(alpha = 0.30f), cx - cs / 2f + 6f, cy - cs / 2f + 14f, cs, cs, 52f)
    withTransform({
        scale(sx, 1f, pivot = Offset(cx, cy))
        rotate(wob * 5f, pivot = Offset(cx, cy))
    }) {
        if (front) {
            rrect(
                Brush.linearGradient(listOf(Color(0xFFFF375F), Color(0xFFB33DFF), Color(0xFF5B3DFF)), start = Offset(cx - cs / 2f, cy - cs / 2f), end = Offset(cx + cs / 2f, cy + cs / 2f)),
                cx - cs / 2f, cy - cs / 2f, cs, cs, 52f,
            )
            drawCircle(Color.White.copy(alpha = 0.20f), radius = 92f, center = Offset(cx, cy))
            drawCircle(Color.White.copy(alpha = 0.90f), radius = 46f, center = Offset(cx, cy), style = Stroke(10f))
            txtC(tm, "MAGNETIC", cx, cy - 16f, 32f, Color.White, FontWeight.Bold)
        } else {
            rrect(
                Brush.linearGradient(listOf(Color(0xFF00C6FB), Color(0xFF3B82F6), Color(0xFF7B2FF7)), start = Offset(cx - cs / 2f, cy - cs / 2f), end = Offset(cx + cs / 2f, cy + cs / 2f)),
                cx - cs / 2f, cy - cs / 2f, cs, cs, 52f,
            )
            oSparkle(cx, cy - 6f, 62f, Color.White, 0.9f)
            txtC(tm, "CHERISH", cx, cy + 72f, 30f, Color.White, FontWeight.Bold)
        }
        rstroke(Color.White.copy(alpha = 0.28f), cx - cs / 2f, cy - cs / 2f, cs, cs, 52f, 3f)
    }
    // Track metadata + playback controls.
    val accent = if (front) Color(0xFFFF6B9A) else OC_TEAL
    val title = if (front) "Magnetic" else "Cherish (My Love)"
    txtC(tm, title, 630f, 462f, 42f, OC_TEXT, FontWeight.Bold)
    txtC(tm, "ILLIT · Origin Player", 630f, 514f, 26f, OC_MUTED, FontWeight.Medium)
    val barY = 566f
    rrect(Color(0xFF3A3A40), 420f, barY, 420f, 8f, 4f)
    rrect(accent, 420f, barY, 420f * (0.22f + 0.10f * t), 8f, 4f, 0.96f)
    oSkipBackGlyph(492f, 618f, 17f, Color(0xFFF2F2F7))
    oPlayGlyph(630f, 618f, 20f, accent)
    oSkipForwardGlyph(768f, 618f, 17f, Color(0xFFF2F2F7))
    oPillChip(tm, pv(lang, "3D-переворот обложки на Острове", "3D cover flip on the island", "Lật bìa 3D trên đảo", "灵动岛 3D 封面翻转"), 630f, H - 34f, Color(0xFF222226), OC_GREEN, 0.96f, check = true)
}

private fun DrawScope.sceneOCustomFingerprint(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.46f, topShade = 0.30f)
    oStatusBar(tm, "", t, notifSlots = emptyList(), islandAlpha = 0f)
    oLockClock(tm, clock, lang, y = 56f, size = 104f)
    val cx = 630f
    val cy = 410f
    val pulse = pwave(t, 2f)
    val glow = 0.35f + 0.65f * pulse
    // Outer glow + pulsing fingerprint ring around the custom glyph.
    for (i in 3 downTo 1) {
        drawCircle(OC_TEAL.copy(alpha = 0.12f * glow), radius = 78f + i * 16f + 6f * pulse, center = Offset(cx, cy), style = Stroke(9f - i * 2f))
    }
    drawCircle(Color(0xFF14171D), radius = 80f, center = Offset(cx, cy))
    drawCircle(
        brush = Brush.linearGradient(listOf(Color(0xFF00C6FF), Color(0xFF7B5BFF)), start = Offset(cx - 68f, cy - 68f), end = Offset(cx + 68f, cy + 68f)),
        radius = 68f,
        center = Offset(cx, cy),
    )
    // Custom image glyph inside the mask.
    oSparkle(cx - 8f, cy + 4f, 36f, Color.White, 0.98f)
    oSparkle(cx + 32f, cy - 28f, 14f, Color.White, 0.9f)
    drawCircle(Color.White.copy(alpha = 0.85f), radius = 76f, center = Offset(cx, cy), style = Stroke(5f))
    drawArc(OC_TEAL, -90f, 320f * pulse, false, Offset(cx - 94f, cy - 94f), Size(188f, 188f), style = Stroke(6f, cap = StrokeCap.Round), alpha = 0.92f)
    // Shape mask selector chips.
    val masks = listOf(0f, 22f, 40f)
    masks.forEachIndexed { i, rad ->
        val mx = 480f + i * 90f
        val my = 556f
        val on = i == 1
        rrect(Color(0xFF202328), mx - 32f, my - 32f, 64f, 64f, rad, 0.95f)
        if (on) rstroke(OC_TEAL, mx - 32f, my - 32f, 64f, 64f, rad, 3.5f)
        oSparkle(mx, my, 17f, if (on) OC_TEAL else OC_MUTED, 0.95f)
    }
    txt(tm, pv(lang, "Своя иконка · маска · свечение", "Custom icon · mask · glow", "Biểu tượng · mặt nạ · hào quang", "自定义图标 · 遮罩 · 光晕"), 800f, 542f, 25f, Color(0xFFD1D1D6), FontWeight.Medium, 0.95f, maxWidth = 400f)
    oPillChip(tm, pv(lang, "Свой отпечаток на экране блокировки и AOD", "Custom fingerprint on lockscreen & AOD", "Vân tay tùy chỉnh trên khóa và AOD", "锁屏与息屏自定义指纹图标"), 630f, H - 34f, Color(0xFF222226), OC_GREEN, 0.96f, check = true)
}

private fun DrawScope.sceneOElasticBouncer(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.50f, topShade = 0.32f)
    oStatusBar(tm, "", t, notifSlots = emptyList(), islandAlpha = 0f)
    oLockClock(tm, clock, lang, y = 36f, size = 92f)
    val enter = easeOutBack(pseg(t, 0.02f, 0.26f))
    val top = 214f + (1f - enter) * 140f
    // PIN dots.
    val filled = (easeInOut(pseg(t, 0.10f, 0.48f)) * 4f).toInt().coerceIn(0, 4)
    for (i in 0 until 4) {
        val dx = 630f + (i - 1.5f) * 54f
        drawCircle(if (i < filled) Color.White else Color.White.copy(alpha = 0.30f), radius = 12f, center = Offset(dx, top - 22f))
        if (i < filled) drawCircle(OC_TEAL.copy(alpha = 0.3f), radius = 20f, center = Offset(dx, top - 22f), style = Stroke(3f))
    }
    // PIN keypad with springy press bounce per key.
    val cellW = 300f
    val cellH = 78f
    val startX = 630f - cellW * 1.5f
    val glyphs = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "", "0", "⌫")
    glyphs.forEachIndexed { i, glyph ->
        val col = i % 3
        val row = i / 3
        val cx = startX + col * cellW + cellW / 2f
        val cy = top + 44f + row * cellH + cellH / 2f
        val press = pseg(t, 0.14f + i * 0.052f, 0.32f + i * 0.052f)
        val sc = if (press <= 0f || press >= 1f) 1f else {
            val squash = if (press < 0.28f) sin(press / 0.28f * PI.toFloat()).toFloat() * 0.16f else 0f
            val rebound = if (press > 0.28f) {
                val rp = (press - 0.28f) / 0.72f
                sin(rp * PI.toFloat() * 2f).toFloat() * (1f - rp) * 0.16f
            } else 0f
            1f - squash + rebound
        }
        if (press > 0f && press < 1f) {
            rrect(Color.White.copy(alpha = 0.16f * sin(press * PI.toFloat()).toFloat()), cx - 84f, cy - 32f, 168f, 64f, 32f)
        }
        withTransform({ scale(sc, sc, pivot = Offset(cx, cy)) }) {
            when (i) {
                9 -> oFingerprint(cx, cy, 26f, OC_TEAL, 0.92f)
                11 -> {
                    val bp = Path().apply {
                        moveTo(cx - 28f, cy)
                        lineTo(cx - 12f, cy - 18f)
                        lineTo(cx + 24f, cy - 18f)
                        lineTo(cx + 24f, cy + 18f)
                        lineTo(cx - 12f, cy + 18f)
                        close()
                    }
                    drawPath(bp, OC_TEXT, style = Stroke(5f, join = StrokeJoin.Round))
                    oCross(cx + 6f, cy, 18f, OC_TEXT, stroke = 4.5f)
                }
                else -> txtC(tm, glyph, cx, cy - 26f, 42f, OC_TEXT, FontWeight.Medium)
            }
        }
    }
    oPillChip(tm, pv(lang, "Упругие клавиши и пружинящая панель", "Springy keys and elastic bouncer", "Phím nảy lò xo và bảng bung mượt", "弹性按键与弹入式面板"), 630f, H - 32f, Color(0xFF222226), OC_GREEN, 0.96f, check = true)
}

private fun DrawScope.sceneOLauncherIconSize(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H)
    oStatusBar(tm, clock, t, notifSlots = listOf(AppSlot.Messages))
    val wave = 0.5f - 0.5f * cos(t * 2f * PI.toFloat()).toFloat()
    val iconSize = 70f + 70f * wave
    val pct = iconSize.roundToInt()
    // Icon size control card.
    rrect(Color.Black.copy(alpha = 0.22f), 254f, 118f, 760f, 92f, 44f)
    rrect(Color(0xFF222226), 250f, 112f, 760f, 92f, 44f, 0.95f)
    txt(tm, pv(lang, "Размер значков", "Icon size", "Cỡ biểu tượng", "图标大小"), 290f, 126f, 27f, OC_TEXT, FontWeight.Medium)
    txtR(tm, "$pct%", 970f, 126f, 27f, OC_TEAL, FontWeight.Bold)
    val slX = 290f
    val slW = 680f
    rrect(Color(0xFF3A3A40), slX, 176f, slW, 12f, 6f)
    rrect(OC_TEAL, slX, 176f, slW * wave, 12f, 6f, 0.95f)
    drawCircle(Color.White, radius = 13f, center = Offset(slX + slW * wave, 182f))
    // Home grid scales between 70% and 140%, labels stay legible.
    oHomeGrid(tm, t, W, H, startY = 288f, rowStep = iconSize + 42f, iconSize = iconSize)
    oDock(tm, H, cy = H - 108f)
    oPillChip(tm, pv(lang, "Значки 70–150% без обрезки", "Icons 70–150% without clipping", "Biểu tượng 70–150% không bị cắt", "图标 70–150% 实时缩放"), 630f, H - 28f, Color(0xFF222226), OC_GREEN, 0.95f, check = true)
}

private fun DrawScope.sceneOHideHomePill(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H)
    oStatusBar(tm, clock, t, notifSlots = listOf(AppSlot.Messages))
    oHomeGrid(tm, t, W, H, startY = 300f, rowStep = 136f)
    oDock(tm, H)
    // Home navigation pill fades out.
    val hide = easeInOut(pseg(t, 0.10f, 0.30f))
    val homePillA = 0.85f * (1f - hide)
    if (homePillA > 0.01f) oGestureBar(H - 30f, homePillA)
    if (hide > 0.05f && t < 0.50f) {
        rstroke(Color.White.copy(alpha = 0.24f * hide), 440f, H - 36f, 380f, 12f, 6f, 2f, hide)
    }
    // App opens and the gesture pill returns inside the app.
    val appA = easeInOut(pseg(t, 0.46f, 0.68f))
    if (appA > 0.01f) {
        rrect(OC_BG, 0f, 104f, W, H - 104f, 44f, appA)
        txt(tm, pv(lang, "Настройки", "Settings", "Cài đặt", "设置"), 60f, 136f, 48f, OC_TEXT, FontWeight.Bold, appA)
        pIcon(tm, AppSlot.Settings, 108f, 268f, 72f, appA)
        txt(tm, pv(lang, "Приложения", "Apps", "Ứng dụng", "应用"), 172f, 236f, 32f, OC_TEXT, FontWeight.Medium, appA)
        txt(tm, pv(lang, "Системные настройки", "System settings", "Cài đặt hệ thống", "系统设置"), 172f, 280f, 24f, OC_MUTED, FontWeight.Normal, appA)
        rrect(Color(0xFF1C1C1E), 48f, 352f, 1164f, 148f, 40f, appA)
        pIcon(tm, AppSlot.Clock, 110f, 426f, 58f, appA)
        txt(tm, pv(lang, "Экран и яркость", "Display & brightness", "Màn hình & độ sáng", "显示与亮度"), 174f, 400f, 30f, OC_TEXT, FontWeight.Medium, appA)
        oChevron(1160f, 426f, 26f, OC_MUTED, 0.8f * appA)
        oGestureBar(H - 30f, 0.88f * appA)
    }
    val chip = if (t < 0.50f) {
        pv(lang, "Скрыто на рабочем столе", "Hidden on Home", "Ẩn ở màn hình chính", "桌面隐藏导航条")
    } else {
        pv(lang, "Возвращается в приложении", "Returns inside apps", "Hiện lại trong ứng dụng", "应用内恢复显示")
    }
    oPillChip(tm, chip, 630f, 132f, Color(0xFF222226), OC_GREEN, 0.95f, check = true)
}

private fun DrawScope.sceneOPixelHome(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.08f)
    oStatusBar(tm, clock, t, notifSlots = listOf(AppSlot.Messages))
    oHomeGrid(tm, t, W, H, startY = 240f, rowStep = 124f, iconSize = 84f)
    oPillChip(tm, pv(lang, "Pixel Dock и панель поиска", "Pixel dock & search bar", "Dock Pixel và thanh tìm kiếm", "Pixel 底栏与搜索栏"), 630f, 128f, Color(0xFF222226), OC_GREEN, 0.94f, check = true)
    // Pixel-style bottom search pill.
    val sy = 468f
    val sh = 84f
    rrect(Color.Black.copy(alpha = 0.22f), 76f, sy + 8f, 1108f, sh, 42f)
    rrect(Color(0xFFF2F2F4), 76f, sy, 1108f, sh, 42f, 0.96f)
    oPvGoogleG(134f, sy + sh / 2f, 24f, 1f)
    txt(tm, pv(lang, "Поиск в Google", "Search Google", "Tìm kiếm Google", "Google 搜索"), 182f, sy + 24f, 30f, Color(0xFF3C4043), FontWeight.Medium)
    // Voice search mic.
    val mx = 1016f
    val my = sy + sh / 2f
    rrect(Color(0xFF3C4043), mx - 7f, my - 18f, 14f, 26f, 7f)
    drawArc(Color(0xFF3C4043), 20f, 140f, false, Offset(mx - 13f, my - 10f), Size(26f, 28f), style = Stroke(3.5f, cap = StrokeCap.Round))
    drawLine(Color(0xFF3C4043), Offset(mx, my + 18f), Offset(mx, my + 24f), 3.5f, StrokeCap.Round)
    // Google Lens.
    val lx = 1098f
    drawCircle(OC_BLUE, radius = 17f, center = Offset(lx, my), style = Stroke(5f))
    drawCircle(OC_RED, radius = 5f, center = Offset(lx + 8f, my + 8f))
    drawCircle(OC_GREEN, radius = 4f, center = Offset(lx - 8f, my - 8f))
    oDock(tm, H, cy = H - 76f)
}

private fun DrawScope.sceneOCenteredNotifClock(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.72f, topShade = 0.30f)
    oStatusBar(tm, "", t, notifSlots = emptyList(), islandAlpha = 0f)
    val cx = 630f
    val pulse = 0.5f + 0.5f * pwave(t, 1f)
    // Liquid Glass capsule behind the large centered clock.
    rrect(
        Brush.linearGradient(listOf(Color.White.copy(alpha = 0.17f), Color.White.copy(alpha = 0.03f)), start = Offset(cx - 420f, 36f), end = Offset(cx + 420f, 268f)),
        220f, 38f, 820f, 232f, 92f, 0.70f + 0.20f * pulse,
    )
    rstroke(Color.White.copy(alpha = 0.22f), 220f, 38f, 820f, 232f, 92f, 2.5f, 0.9f)
    txtC(tm, clock, cx, 60f, 136f, Color.White.copy(alpha = 0.98f), FontWeight.Bold, shadow = true)
    txtC(tm, clock, cx - 2f, 56f, 136f, Color.White.copy(alpha = 0.20f), FontWeight.Bold, 0.8f)
    txtC(tm, pv(lang, "Понедельник, 22 декабря", "Monday, December 22", "Thứ Hai, 22 tháng 12", "12月22日 星期一"), cx, 226f, 29f, Color(0xFFE5E5EA), FontWeight.Medium, 0.95f)
    val items = listOf(
        Triple(AppSlot.Messages, OriginPreviewAssets.label(AppSlot.Messages), pv(lang, "Привет! Как дела?", "Hey! How are you?", "Chào bạn! Khỏe không?", "你好！最近怎么样？")),
        Triple(AppSlot.Store, OriginPreviewAssets.label(AppSlot.Store), pv(lang, "Скидки недели −50%", "Weekly deals −50%", "Ưu đãi tuần này −50%", "每周优惠 5 折")),
        Triple(AppSlot.Music, OriginPreviewAssets.label(AppSlot.Music), pv(lang, "Новый плейлист для вас", "New playlist for you", "Danh sách phát mới cho bạn", "为你推荐的新歌单")),
    )
    items.forEachIndexed { i, (slot, title, body) ->
        val y = 298f + i * 102f
        val a = easeOut(pseg(t, 0.08f + i * 0.06f, 0.24f + i * 0.06f))
        if (a > 0.01f) {
            rrect(Color(0xFF202126), 60f, y, 1140f, 92f, 42f, 0.94f * a)
            rstroke(Color(0x22FFFFFF), 60f, y, 1140f, 92f, 42f, 2f, a)
            pIcon(tm, slot, 126f, y + 46f, 60f, a)
            txt(tm, title, 178f, y + 18f, 29f, OC_TEXT, FontWeight.SemiBold, a, maxWidth = 620f)
            txt(tm, body, 178f, y + 52f, 24f, Color(0xFFD1D1D6), FontWeight.Normal, a, maxWidth = 820f)
            txtR(tm, clock, 1160f, y + 22f, 23f, OC_MUTED, FontWeight.Medium, a)
        }
    }
    oPillChip(tm, pv(lang, "Большие часы по центру шторки", "Large centered clock in the shade", "Đồng hồ lớn giữa bảng thông báo", "通知中心居中大时钟"), 630f, H - 28f, Color(0xFF222226), OC_GREEN, 0.95f, check = true)
}

private fun DrawScope.sceneOMaterialNotifications(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.76f, topShade = 0.30f)
    oStatusBar(tm, "", t, notifSlots = emptyList(), islandAlpha = 0f)
    txt(tm, pv(lang, "Уведомления", "Notifications", "Thông báo", "通知"), 70f, 106f, 52f, OC_TEXT, FontWeight.Bold)
    txtR(tm, clock, 1190f, 122f, 30f, OC_MUTED, FontWeight.Medium)
    val morph = easeOut(pseg(t, 0.08f, 0.34f))
    val margin = 44f + 44f * morph
    val radius = 28f + 38f * morph
    val cardW = VW - margin * 2f
    val rows = listOf(
        Triple(AppSlot.Messages, OriginPreviewAssets.label(AppSlot.Messages), pv(lang, "Привет! Как дела?", "Hey! How are you?", "Chào bạn! Khỏe không?", "你好！最近怎么样？")),
        Triple(AppSlot.Store, OriginPreviewAssets.label(AppSlot.Store), pv(lang, "Скидки недели −50%", "Weekly deals −50%", "Ưu đãi tuần này −50%", "每周优惠 5 折")),
        Triple(AppSlot.Gallery, OriginPreviewAssets.label(AppSlot.Gallery), pv(lang, "Новые фото за сегодня", "New photos today", "Ảnh mới hôm nay", "今日新照片")),
    )
    rows.forEachIndexed { i, (slot, title, body) ->
        val y = 196f + i * 130f
        val a = easeOut(pseg(t, 0.06f + i * 0.05f, 0.22f + i * 0.05f))
        if (a > 0.01f) {
            val tint = Color(slot.color)
            rrect(Color.Black.copy(alpha = 0.22f * a), margin + 4f, y + 8f, cardW, 112f, radius)
            rrect(Color(0xFF1F1D24), margin, y, cardW, 112f, radius, 0.96f * a)
            rrect(tint, margin, y, cardW, 112f, radius, 0.10f * morph * a)
            rstroke(Color.White.copy(alpha = 0.10f), margin, y, cardW, 112f, radius, 2f, a)
            drawCircle(tint.copy(alpha = 0.28f * a), radius = 40f, center = Offset(margin + 64f, y + 56f))
            pIcon(tm, slot, margin + 64f, y + 56f, 50f, a)
            txt(tm, title, margin + 124f, y + 22f, 30f, OC_TEXT, FontWeight.SemiBold, a, maxWidth = cardW - 270f)
            txt(tm, body, margin + 124f, y + 62f, 25f, Color(0xFFD1D1D6), FontWeight.Normal, a, maxWidth = cardW - 270f)
            txtR(tm, pv(lang, "сейчас", "now", "bây giờ", "现在"), margin + cardW - 40f, y + 22f, 22f, OC_MUTED, FontWeight.Medium, a)
        }
    }
    oPillChip(tm, pv(lang, "Material You · скругления и отступы", "Material You · corners & padding", "Material You · bo góc và lề", "Material You · 大圆角与边距"), 630f, H - 32f, Color(0xFF222226), OC_GREEN, 0.62f + 0.34f * morph, check = true)
}

private fun DrawScope.sceneOPopOutButtons(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.26f)
    oStatusBar(tm, clock, t, notifSlots = emptyList())
    oHomeGrid(tm, t, W, H, dim = 0.22f, startY = 290f, rowStep = 122f, iconSize = 86f, showLabels = false)
    oDock(tm, H, cy = H - 108f)
    val buttons = listOf(Triple(214f, 84f, 0.10f), Triple(410f, 62f, 0.56f))
    buttons.forEachIndexed { idx, (cy, half, start) ->
        val env = pseg(t, start, start + 0.06f) * (1f - pseg(t, start + 0.22f, start + 0.42f))
        val wob = sin((t - start) * 38f).toFloat() * (1f - pseg(t, start, start + 0.44f))
        val depth = (env * (1f + 0.35f * wob)).coerceIn(0f, 1.3f) * 50f
        // Physical side button nub on the right edge.
        rrect(Color(0xFF4A4D55), W - 8f, cy - half * 0.42f, 24f, half * 0.84f, 8f, 0.9f)
        if (depth > 0.5f) {
            val p = Path().apply {
                moveTo(W, cy - half)
                cubicTo(W - depth * 1.5f, cy - half * 0.86f, W - depth, cy - half * 0.42f, W - depth, cy)
                cubicTo(W - depth, cy + half * 0.42f, W - depth * 1.5f, cy + half * 0.86f, W, cy + half)
                close()
            }
            drawPath(p, Color.Black)
            drawPath(p, Color.White.copy(alpha = 0.20f), style = Stroke(3f, join = StrokeJoin.Round))
            // Callout label next to the active button.
            val label = if (idx == 0) pv(lang, "Громкость", "Volume", "Âm lượng", "音量键") else pv(lang, "Питание", "Power", "Nguồn", "电源键")
            val a = (depth / 50f).coerceIn(0f, 1f)
            rrect(Color(0xFF1C1D22), 786f, cy - 32f, 300f, 64f, 32f, 0.94f * a)
            rstroke(OC_TEAL.copy(alpha = 0.45f * a), 786f, cy - 32f, 300f, 64f, 32f, 2.5f, a)
            txtC(tm, label, 936f, cy - 18f, 27f, OC_TEXT, FontWeight.SemiBold, a)
        }
    }
    oPillChip(tm, pv(lang, "Край экрана пружинисто вдавливается", "Screen edge springs in on press", "Cạnh màn hình lún đàn hồi khi nhấn", "按压硬件键时边缘弹性内凹"), 630f, H - 30f, Color(0xFF222226), OC_GREEN, 0.95f, check = true)
}

private fun DrawScope.sceneOControlCenter(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    oWallpaper(W, H, dim = 0.58f, topShade = 0.20f)
    oStatusBar(tm, clock, t, notifSlots = emptyList(), islandAlpha = 0f)
    val pulse = 0.5f + 0.5f * pwave(t, 1.4f)
    // Header: '+' edit affordance on the left, power on the right.
    drawCircle(Color(0xFF2A2C33), radius = 30f, center = Offset(92f, 120f), alpha = 0.95f)
    drawCircle(OC_TEAL.copy(alpha = 0.35f * pulse), radius = 38f + 6f * pulse, center = Offset(92f, 120f), style = Stroke(3f))
    drawLine(Color.White, Offset(92f, 106f), Offset(92f, 134f), 6f, StrokeCap.Round)
    drawLine(Color.White, Offset(78f, 120f), Offset(106f, 120f), 6f, StrokeCap.Round)
    txt(tm, pv(lang, "Центр управления", "Control Center", "Trung tâm điều khiển", "控制中心"), 142f, 100f, 40f, OC_TEXT, FontWeight.Bold)
    drawCircle(Color(0xFF2A2C33), radius = 30f, center = Offset(1168f, 120f), alpha = 0.95f)
    drawArc(OC_RED, -60f, 280f, false, Offset(1150f, 102f), Size(36f, 36f), style = Stroke(5.5f, cap = StrokeCap.Round))
    drawLine(OC_RED, Offset(1168f, 101f), Offset(1168f, 114f), 5.5f, StrokeCap.Round)

    // Music player tile (2 columns wide).
    val tileY = 166f
    rrect(Color.Black.copy(alpha = 0.25f), 64f, tileY + 8f, 560f, 172f, 46f)
    rrect(Color(0xFF1D1E24), 60f, tileY, 560f, 172f, 46f, 0.96f)
    rrect(Brush.linearGradient(listOf(Color(0xFFFF375F), Color(0xFF7B2FF7)), start = Offset(84f, tileY + 22f), end = Offset(216f, tileY + 154f)), 84f, tileY + 22f, 132f, 132f, 34f)
    pIcon(tm, AppSlot.Music, 150f, tileY + 88f, 76f)
    txt(tm, "Magnetic", 236f, tileY + 24f, 32f, OC_TEXT, FontWeight.SemiBold, maxWidth = 340f)
    txt(tm, "ILLIT", 236f, tileY + 68f, 24f, OC_MUTED, FontWeight.Medium)
    oSkipBackGlyph(252f, tileY + 126f, 13f, Color(0xFFF2F2F7))
    oPlayGlyph(306f, tileY + 126f, 15f, Color(0xFFE8573D))
    oSkipForwardGlyph(360f, tileY + 126f, 13f, Color(0xFFF2F2F7))

    // Connectivity block (2x2 mini toggles).
    val conn = listOf(
        Triple(pv(lang, "WLAN", "Wi-Fi", "Wi-Fi", "WLAN"), Color(0xFF2F7CF6), 0),
        Triple("Bluetooth", Color(0xFF2F7CF6), 1),
        Triple(pv(lang, "Авиарежим", "Airplane", "Máy bay", "飞行模式"), Color(0xFF3B3E46), 2),
        Triple(pv(lang, "Данные", "Cellular", "Dữ liệu", "蜂窝数据"), Color(0xFF2FA85A), 3),
    )
    conn.forEachIndexed { i, (label, color, kind) ->
        val c = i % 2
        val r = i / 2
        val x = 656f + c * 266f
        val y = 182f + r * 82f
        rrect(Color(0xFF262830), x, y, 250f, 70f, 35f, 0.94f)
        drawCircle(color, radius = 26f, center = Offset(x + 38f, y + 35f))
        when (kind) {
            0 -> oWifiArc(x + 38f, y + 42f, 15f, Color.White)
            1 -> oPvBluetooth(x + 38f, y + 35f, 14f, Color.White)
            3 -> oSignalBars(x + 26f, y + 46f, 28f, 22f, Color.White)
            else -> {
                val ap = Path().apply {
                    moveTo(x + 38f, y + 21f)
                    lineTo(x + 42f, y + 33f)
                    lineTo(x + 52f, y + 38f)
                    lineTo(x + 42f, y + 38f)
                    lineTo(x + 40f, y + 49f)
                    lineTo(x + 36f, y + 49f)
                    lineTo(x + 34f, y + 38f)
                    lineTo(x + 24f, y + 38f)
                    lineTo(x + 34f, y + 33f)
                    close()
                }
                drawPath(ap, Color.White)
            }
        }
        txt(tm, label, x + 76f, y + 20f, 23f, OC_TEXT, FontWeight.Medium, maxWidth = 160f)
    }

    // 4-column quick toggle grid.
    val gridX = 60f
    val gap = 16f
    val tileW = (VW - 120f - gap * 3f) / 4f
    val row1 = listOf(
        Triple(pv(lang, "Фонарик", "Flashlight", "Đèn pin", "手电筒"), OC_YELLOW, 0),
        Triple(pv(lang, "Таймер", "Timer", "Hẹn giờ", "计时器"), Color(0xFF2A2C33), 1),
        Triple(pv(lang, "Запись", "Record", "Ghi màn hình", "录屏"), Color(0xFF2A2C33), 2),
        Triple(pv(lang, "Экономия", "Low Power", "Tiết kiệm pin", "低电量模式"), Color(0xFF2A2C33), 3),
    )
    row1.forEachIndexed { i, (label, bg, kind) ->
        val x = gridX + i * (tileW + gap)
        val y = 354f + sin(t * 2f * PI.toFloat() + i * 0.6f).toFloat() * 2.5f
        rrect(Color.Black.copy(alpha = 0.20f), x + 4f, y + 8f, tileW, 142f, 42f)
        rrect(bg, x, y, tileW, 142f, 42f, 0.96f)
        if (kind == 0) rstroke(OC_YELLOW.copy(alpha = 0.65f), x, y, tileW, 142f, 42f, 3f)
        val fg = if (kind == 0) Color(0xFF1A1A1D) else Color.White
        val icx = x + 52f
        val icy = y + 48f
        drawCircle(if (kind == 0) Color.Black.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.10f), radius = 28f, center = Offset(icx, icy))
        when (kind) {
            0 -> oPvFlashlight(icx, icy, 16f, fg)
            1 -> {
                drawCircle(fg, radius = 15f, center = Offset(icx, icy), style = Stroke(3.5f))
                drawLine(fg, Offset(icx, icy), Offset(icx, icy - 9f), 3.5f, StrokeCap.Round)
                drawLine(fg, Offset(icx, icy), Offset(icx + 7f, icy + 3f), 3.5f, StrokeCap.Round)
            }
            2 -> {
                drawCircle(OC_RED, radius = 11f, center = Offset(icx, icy))
                drawCircle(OC_RED.copy(alpha = 0.35f), radius = 17f, center = Offset(icx, icy), style = Stroke(3f))
            }
            else -> {
                rstroke(fg, icx - 16f, icy - 10f, 36f, 20f, 5f, 3.5f)
                rrect(fg, icx - 12f, icy - 6f, 12f, 12f, 3f)
                rrect(fg, icx + 22f, icy - 4f, 4f, 8f, 2f)
            }
        }
        txt(tm, label, x + 24f, y + 92f, 24f, if (kind == 0) fg else OC_TEXT, FontWeight.Medium, maxWidth = tileW - 44f)
        // Freestyle edit-mode indicators: top-left '-' badge + bottom-right resize arc.
        drawCircle(Color(0xFF555966), radius = 16f, center = Offset(x + 12f, y + 12f))
        drawLine(Color.White, Offset(x + 4f, y + 12f), Offset(x + 20f, y + 12f), 4f, StrokeCap.Round)
        drawArc(
            Color.White.copy(alpha = 0.88f),
            startAngle = 15f,
            sweepAngle = 60f,
            useCenter = false,
            topLeft = Offset(x + tileW - 58f, y + 142f - 58f),
            size = Size(50f, 50f),
            style = Stroke(width = 6f, cap = StrokeCap.Round),
        )
    }
    val row2 = listOf(
        Triple(pv(lang, "Фокус", "Focus", "Tập trung", "专注模式"), Color(0xFF9B7BFF), pv(lang, "Не беспокоить", "Do not disturb", "Không làm phiền", "勿扰")),
        Triple(pv(lang, "Тишина", "Silent", "Im lặng", "静音"), OC_RED, pv(lang, "Звук выключен", "Sound off", "Đã tắt âm", "已静音")),
        Triple(pv(lang, "Поворот", "Rotation", "Xoay", "旋转锁定"), OC_TEAL, pv(lang, "Блокировка", "Locked", "Đã khóa", "已锁定")),
        Triple(pv(lang, "Ночь", "Night", "Ban đêm", "深色模式"), Color(0xFF8E8E93), pv(lang, "Тёмная тема", "Dark theme", "Giao diện tối", "深色主题")),
    )
    row2.forEachIndexed { i, (label, color, sub) ->
        val x = gridX + i * (tileW + gap)
        val y = 516f + sin(t * 2f * PI.toFloat() + 1.2f + i * 0.6f).toFloat() * 2.5f
        rrect(Color(0xFF262830), x, y, tileW, 104f, 36f, 0.95f)
        drawCircle(color.copy(alpha = 0.22f), radius = 26f, center = Offset(x + 46f, y + 36f))
        drawCircle(color, radius = 12f, center = Offset(x + 46f, y + 36f))
        txt(tm, label, x + 82f, y + 18f, 23f, OC_TEXT, FontWeight.SemiBold, maxWidth = tileW - 110f)
        txt(tm, sub, x + 24f, y + 64f, 20f, OC_MUTED, FontWeight.Medium, 0.95f, maxWidth = tileW - 44f)
    }
    oPillChip(tm, pv(lang, "Редактор Freestyle · размер и порядок плиток", "Freestyle editor · resize & rearrange tiles", "Trình sửa Freestyle · đổi cỡ & xếp lại ô", "Freestyle 编辑 · 自由缩放与排序磁贴"), 630f, H - 28f, Color(0xFF222226), OC_GREEN, 0.95f, check = true)
}

private fun DrawScope.sceneOIos26ControlCenter(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    // iOS 26 Control Center: '+' / Running Services / Power header, 2x2 Connectivity card, vertical Volume & Brightness bars, circular tiles.
    oWallpaper(W, H, dim = 0.62f, topShade = 0.25f)
    val pulse = 0.5f + 0.5f * pwave(t, 1.4f)
    // Header: '+' left, running services center, power icon right.
    drawLine(OC_TEXT, Offset(96f, 44f), Offset(96f, 76f), 5.5f, StrokeCap.Round)
    drawLine(OC_TEXT, Offset(80f, 60f), Offset(112f, 60f), 5.5f, StrokeCap.Round)
    rrect(Color(0x33FFFFFF), 444f, 38f, 372f, 44f, 22f)
    txtC(tm, pv(lang, "1 активная служба", "1 running service", "1 dịch vụ đang chạy", "1 个服务运行中"), 630f, 48f, 22f, OC_TEXT, FontWeight.Medium)
    drawArc(OC_TEXT, -60f, 280f, false, Offset(1148f, 42f), Size(34f, 34f), style = Stroke(5f, cap = StrokeCap.Round))
    drawLine(OC_TEXT, Offset(1165f, 40f), Offset(1165f, 54f), 5f, StrokeCap.Round)

    // Left 2x2 Connectivity glass block (Wi-Fi large pill + Cellular + Airplane).
    val topY = 118f
    rrect(Color(0x521C1E26), 68f, topY, 536f, 296f, 52f)
    rstroke(Color(0x33FFFFFF), 68f, topY, 536f, 296f, 52f, 2f)
    drawCircle(Color(0xFF1A82FF), radius = 58f, center = Offset(164f, topY + 84f))
    oWifiArc(164f, topY + 98f, 30f, Color.White)
    txt(tm, "Wi-Fi", 252f, topY + 66f, 34f, OC_TEXT, FontWeight.SemiBold)
    drawRect(Color(0x22FFFFFF), Offset(104f, topY + 162f), Size(464f, 2f))
    drawCircle(Color(0xFF2B2E38), radius = 42f, center = Offset(188f, topY + 230f))
    oSignalBars(172f, topY + 244f, 32f, 26f, OC_MUTED)
    drawCircle(Color(0xFF2B2E38), radius = 42f, center = Offset(480f, topY + 230f))
    oPvBluetooth(480f, topY + 230f, 22f, OC_TEXT)

    // Right vertical Volume & Brightness bars (iOS 26 style).
    val volFrac = 0.34f + 0.30f * pulse
    val briFrac = 0.56f + 0.22f * (1f - pulse)
    listOf(Triple(636f, volFrac, Color(0xFF3B82F6)), Triple(926f, briFrac, Color(0xFFF59E0B))).forEachIndexed { idx, (bx, frac, accent) ->
        val bw = 264f
        val bh = 296f
        rrect(Color(0x521C1E26), bx, topY, bw, bh, 52f)
        rstroke(Color(0x33FFFFFF), bx, topY, bw, bh, 52f, 2f)
        val fh = (bh * frac).coerceAtLeast(86f)
        rrect(Color(0xFFE5E7EE), bx, topY + bh - fh, bw, fh, 52f, 0.94f)
        txtC(tm, if (idx == 0) "🔊" else "☀", bx + bw / 2f, topY + bh - 62f, 36f, accent)
    }

    // Circular glass quick toggles row below.
    val rowY = 446f
    val tileColors = listOf(Color(0xFF23252E), Color(0xFF23252E), Color(0xFFE5E7EE), Color(0xFF23252E))
    tileColors.forEachIndexed { idx, bg ->
        val cx = 190f + idx * 292f
        val cy = rowY + 74f
        drawCircle(bg, radius = 72f, center = Offset(cx, cy), alpha = 0.92f)
        drawCircle(Color(0x2EFFFFFF), radius = 72f, center = Offset(cx, cy), style = Stroke(2f))
        when (idx) {
            0 -> oPvFlashlight(cx, cy, 24f, Color.White)
            1 -> oLockShape(cx, cy, 34f, Color.White)
            2 -> drawCircle(Color(0xFF1A82FF), radius = 22f, center = Offset(cx, cy), style = Stroke(6f))
            else -> oPvBluetooth(cx, cy, 24f, Color.White)
        }
    }

    oPillChip(tm, pv(lang, "Центр управления iOS 26 · сетка 4 колонки", "iOS 26 Control Center · 4-column layout", "Trung tâm điều khiển iOS 26 · lưới 4 cột", "iOS 26 风格控制中心 · 四列布局"), 630f, H - 30f, Color(0xFF222226), OC_GREEN, 0.95f, check = true)
}

private fun DrawScope.sceneOLockscreenLiquid(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    // OriginOS 7 Liquid Glass / Jelly (Q弹) lockscreen wallpaper ripple & bounce preview.
    oWallpaper(W, H, dim = 0.24f, topShade = 0.25f)
    oStatusBar(tm, "", t, notifSlots = emptyList(), islandAlpha = 0f)
    oLockClock(tm, clock, lang, y = 78f, size = 148f)

    // Elastic jelly touch wave & ripple centered on a designated zone on the lockscreen.
    val wave = sin(t * 2f * PI.toFloat() * 2f).toFloat()
    val rx = 630f + 54f * sin(t * 2f * PI.toFloat()).toFloat()
    val ry = 414f + 22f * cos(t * 2f * PI.toFloat()).toFloat()
    val stretchX = 1f + 0.14f * wave
    val stretchY = 1f - 0.12f * wave

    // Soft glass refraction rings (water ripple + jelly bounce).
    for (ring in 1..3) {
        val phase = ((t * 1.4f + ring * 0.33f) % 1f)
        val rr = 56f + phase * 190f
        val a = (1f - phase) * 0.55f
        drawOval(
            color = Color(0xFF7CE7FF).copy(alpha = a),
            topLeft = Offset(rx - rr * stretchX, ry - rr * stretchY),
            size = Size(rr * 2f * stretchX, rr * 2f * stretchY),
            style = Stroke(width = 5f * (1f - phase * 0.5f)),
        )
    }

    // Translucent elastic jelly bubble distorting the region.
    val bw = 276f * stretchX
    val bh = 186f * stretchY
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(Color(0x66A5F3FC), Color(0x337B5BFF), Color(0x00FFFFFF)),
            center = Offset(rx - bw * 0.14f, ry - bh * 0.16f),
            radius = bw * 0.72f,
        ),
        topLeft = Offset(rx - bw / 2f, ry - bh / 2f),
        size = Size(bw, bh),
    )
    drawOval(
        color = Color(0x88FFFFFF),
        topLeft = Offset(rx - bw / 2f, ry - bh / 2f),
        size = Size(bw, bh),
        style = Stroke(width = 3f),
    )
    // Specular highlight arc.
    drawArc(
        color = Color.White.copy(alpha = 0.78f),
        startAngle = 205f,
        sweepAngle = 55f,
        useCenter = false,
        topLeft = Offset(rx - bw * 0.36f, ry - bh * 0.34f),
        size = Size(bw * 0.72f, bh * 0.68f),
        style = Stroke(width = 6f, cap = StrokeCap.Round),
    )

    // Interactive touch cursor dot.
    drawCircle(Color.White.copy(alpha = 0.35f), radius = 32f, center = Offset(rx, ry))
    drawCircle(Color.White, radius = 14f, center = Offset(rx, ry))

    oPillChip(tm, pv(lang, "Эффект желе и волн на экране блокировки", "Elastic jelly & water ripple lockscreen", "Hiệu ứng thạch đàn hồi & gợn sóng (OS 7)", "锁屏果冻弹跳与水波纹特效"), 630f, H - 40f, Color(0xFF222226), OC_GREEN, 0.95f, check = true)
}

private fun DrawScope.sceneOLowBatteryUnlock(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    // Low-Battery Limits Unlock: 5% battery state transitioning from stock Camera exit dialog to unlocked Camera, Flashlight, Workbench & AOD.
    drawRect(Color(0xFF0A0A0D), size = Size(W, H))
    oStatusBar(tm, clock, t, notifSlots = emptyList(), battery = 5, charging = false, islandAlpha = 0f)
    // Highlight the status bar battery pill in vivid red at 5%.
    rrect(OC_RED, 1108f, 42f, 92f, 44f, 22f)
    rrect(OC_RED, 1203f, 55f, 5f, 18f, 2.5f, 1f)
    txtC(tm, "5%", 1154f, 48f, 27f, Color.White, FontWeight.Bold)

    val unlock = easeInOut(pseg(t, 0.36f, 0.54f))
    val blockedAlpha = 1f - unlock
    val countdown = when {
        t < 0.13f -> 3
        t < 0.25f -> 2
        else -> 1
    }
    val shutterTap = pseg(t, 0.70f, 0.76f) * (1f - pseg(t, 0.76f, 0.86f))

    // Camera viewfinder frame.
    val vx = 52f
    val vy = 114f
    val vw = 1156f
    val vh = 342f
    val vr = 42f
    oWallThumb(vx, vy, vw, vh, vr)
    rrect(Color.Black, vx, vy, vw, vh, vr, 0.76f * blockedAlpha + 0.22f * unlock)
    if (shutterTap > 0.01f) {
        rrect(Color.White, vx, vy, vw, vh, vr, 0.26f * shutterTap)
    }
    rstroke(Color(0x2AFFFFFF), vx, vy, vw, vh, vr, 2.5f)

    // Subtle rule-of-thirds viewfinder grid when active.
    if (unlock > 0.05f) {
        val gridColor = Color.White.copy(alpha = 0.10f * unlock)
        drawLine(gridColor, Offset(vx + vw / 3f, vy + 24f), Offset(vx + vw / 3f, vy + vh - 24f), 1.5f)
        drawLine(gridColor, Offset(vx + vw * 2f / 3f, vy + 24f), Offset(vx + vw * 2f / 3f, vy + vh - 24f), 1.5f)
        drawLine(gridColor, Offset(vx + 24f, vy + vh / 3f), Offset(vx + vw - 24f, vy + vh / 3f), 1.5f)
        drawLine(gridColor, Offset(vx + 24f, vy + vh * 2f / 3f), Offset(vx + vw - 24f, vy + vh * 2f / 3f), 1.5f)
    }

    // Viewfinder top HUD: Flash indicator (left), PHOTO badge (center), Lock/Unlock status pill (right).
    val flashCx = vx + 52f
    val flashCy = vy + 39f
    drawCircle(
        color = if (unlock > 0.5f) OC_YELLOW.copy(alpha = 0.24f) else Color(0x552C2C2E),
        radius = 23f,
        center = Offset(flashCx, flashCy),
    )
    oBolt(flashCx, flashCy, 15f, if (unlock > 0.5f) OC_YELLOW else OC_MUTED)
    if (blockedAlpha > 0.05f) {
        drawLine(OC_RED, Offset(flashCx - 15f, flashCy - 15f), Offset(flashCx + 15f, flashCy + 15f), 4f, StrokeCap.Round, alpha = blockedAlpha)
    }

    rrect(Color.Black.copy(alpha = 0.45f), 532f, vy + 18f, 196f, 42f, 21f)
    txtC(tm, pv(lang, "ФОТО · 1x", "PHOTO · 1x", "ẢNH · 1x", "拍照 · 1x"), 630f, vy + 25f, 23f, OC_TEXT, FontWeight.SemiBold, 0.55f + 0.45f * unlock)

    val badgeX = vx + vw - 240f
    val badgeY = vy + 18f
    if (blockedAlpha > 0.02f) {
        rrect(Color(0xD93A1214), badgeX, badgeY, 216f, 42f, 21f, blockedAlpha)
        rstroke(OC_RED.copy(alpha = 0.65f), badgeX, badgeY, 216f, 42f, 21f, 2f, blockedAlpha)
        txtC(tm, pv(lang, "БЛОК < 5%", "LOCKED < 5%", "KHÓA < 5%", "低电受限"), badgeX + 108f, badgeY + 7f, 22f, OC_RED, FontWeight.Bold, blockedAlpha)
    }
    if (unlock > 0.02f) {
        rrect(Color(0xD910331D), badgeX, badgeY, 216f, 42f, 21f, unlock)
        rstroke(OC_GREEN.copy(alpha = 0.65f), badgeX, badgeY, 216f, 42f, 21f, 2f, unlock)
        txtC(tm, pv(lang, "АКТИВНА", "UNLOCKED", "ĐÃ MỞ KHÓA", "已解除限制"), badgeX + 108f, badgeY + 7f, 22f, OC_GREEN, FontWeight.Bold, unlock)
    }

    // Active Camera autofocus brackets & shutter button once unlocked.
    if (unlock > 0.05f) {
        val fcx = 590f
        val fcy = 308f
        val half = 54f * (1f - 0.05f * sin(t * 2f * PI.toFloat() * 2f).toFloat())
        val leg = 22f
        val fc = OC_YELLOW.copy(alpha = 0.92f * unlock)
        drawLine(fc, Offset(fcx - half, fcy - half), Offset(fcx - half + leg, fcy - half), 4.5f, StrokeCap.Round)
        drawLine(fc, Offset(fcx - half, fcy - half), Offset(fcx - half, fcy - half + leg), 4.5f, StrokeCap.Round)
        drawLine(fc, Offset(fcx + half, fcy - half), Offset(fcx + half - leg, fcy - half), 4.5f, StrokeCap.Round)
        drawLine(fc, Offset(fcx + half, fcy - half), Offset(fcx + half, fcy - half + leg), 4.5f, StrokeCap.Round)
        drawLine(fc, Offset(fcx - half, fcy + half), Offset(fcx - half + leg, fcy + half), 4.5f, StrokeCap.Round)
        drawLine(fc, Offset(fcx - half, fcy + half), Offset(fcx - half, fcy + half - leg), 4.5f, StrokeCap.Round)
        drawLine(fc, Offset(fcx + half, fcy + half), Offset(fcx + half - leg, fcy + half), 4.5f, StrokeCap.Round)
        drawLine(fc, Offset(fcx + half, fcy + half), Offset(fcx + half, fcy + half - leg), 4.5f, StrokeCap.Round)
        drawCircle(fc, radius = 4f, center = Offset(fcx, fcy))

        val scx = vx + vw - 98f
        val scy = 308f
        drawCircle(Color.White.copy(alpha = 0.95f * unlock), radius = 44f, center = Offset(scx, scy), style = Stroke(5f))
        drawCircle(Color.White.copy(alpha = 0.96f * unlock), radius = 33f * (1f - 0.14f * shutterTap), center = Offset(scx, scy))
    }

    // Stock Camera low-battery exit countdown dialog (dismisses cleanly on unlock).
    if (blockedAlpha > 0.01f) {
        val scale = 0.88f + 0.12f * blockedAlpha
        val dw = 650f * scale
        val dh = 224f * scale
        val dx = 630f - dw / 2f
        val dy = 310f - dh / 2f
        rrect(Color.Black.copy(alpha = 0.42f * blockedAlpha), dx + 4f, dy + 10f, dw, dh, 40f)
        rrect(Color(0xFF1F2024), dx, dy, dw, dh, 40f, 0.97f * blockedAlpha)
        rstroke(OC_RED.copy(alpha = 0.50f), dx, dy, dw, dh, 40f, 2.5f, blockedAlpha)
        // Red low-battery icon inside dialog.
        val bx = 630f - 26f * scale
        val by = dy + 22f * scale
        rstroke(OC_RED, bx, by, 48f * scale, 24f * scale, 6f * scale, 3f, blockedAlpha)
        rrect(OC_RED, bx + 5f * scale, by + 5f * scale, 10f * scale, 14f * scale, 3f * scale, blockedAlpha)
        rrect(OC_RED, bx + 50f * scale, by + 7f * scale, 4f * scale, 10f * scale, 2f * scale, blockedAlpha)

        txtC(
            tm,
            pv(lang, "Недостаточный заряд батареи", "Battery too low for Camera", "Pin quá yếu, không thể dùng máy ảnh", "电量不足，无法使用相机"),
            630f,
            dy + 58f * scale,
            27f * scale,
            OC_TEXT,
            FontWeight.SemiBold,
            blockedAlpha,
            maxWidth = dw - 44f,
        )
        txtC(
            tm,
            pv(lang, "Зарядите телефон как можно скорее", "Charge your phone as soon as possible", "Hãy sạc điện thoại sớm nhất có thể", "请尽快为手机充电"),
            630f,
            dy + 96f * scale,
            21f * scale,
            OC_MUTED,
            FontWeight.Normal,
            blockedAlpha,
            maxWidth = dw - 44f,
        )
        val btnW = 340f * scale
        val btnH = 52f * scale
        rrect(OC_RED.copy(alpha = 0.22f), 630f - btnW / 2f, dy + 144f * scale, btnW, btnH, btnH / 2f, blockedAlpha)
        txtC(
            tm,
            pv(lang, "Закрыть камеру ($countdown)", "Close Camera ($countdown)", "Đóng máy ảnh ($countdown)", "关闭相机 ($countdown)"),
            630f,
            dy + 154f * scale,
            24f * scale,
            OC_RED,
            FontWeight.Bold,
            blockedAlpha,
            maxWidth = btnW - 24f,
        )
    }

    // Row of 4 low-battery unlocked capability cards.
    val rowY = 472f
    val gap = 18f
    val tileW = (vw - gap * 3f) / 4f
    val tileH = 124f
    val caps = listOf(
        Triple(pv(lang, "Камера", "Camera", "Máy ảnh", "相机"), "< 5%" to pv(lang, "Фото + Flash", "Photo + Flash", "Ảnh + Flash", "拍照+闪光"), OC_GREEN),
        Triple(pv(lang, "Фонарик", "Flashlight", "Đèn pin", "手电筒"), "< 20%" to pv(lang, "Работает", "Always on", "Mở bình thường", "正常开启"), OC_YELLOW),
        Triple("Workbench", "< 20%" to pv(lang, "Без паузы", "Stays open", "Không tạm dừng", "不暂停"), OC_BLUE),
        Triple(pv(lang, "AOD · Увед.", "AOD · Alert", "AOD · C.báo", "息屏 · 提醒"), "< 10%" to pv(lang, "Без блоков", "No popups", "Không chặn", "不弹窗"), OC_PURPLE),
    )
    caps.forEachIndexed { i, (title, subPair, accent) ->
        val u = easeOut(pseg(t, 0.40f + i * 0.05f, 0.56f + i * 0.05f))
        val tx = vx + i * (tileW + gap)
        rrect(OC_CARD, tx, rowY, tileW, tileH, 32f, 0.96f)
        if (u > 0.02f) {
            rrect(accent, tx, rowY, tileW, tileH, 32f, 0.11f * u)
        }
        rstroke(if (u > 0.5f) accent.copy(alpha = 0.55f * u) else OC_LINE, tx, rowY, tileW, tileH, 32f, 2f)

        val icx = tx + 44f
        val icy = rowY + tileH / 2f
        if (i == 0) {
            pIcon(tm, AppSlot.Camera, icx, icy, 54f, 0.48f + 0.52f * u)
        } else {
            val tint = if (u > 0.5f) accent else OC_MUTED
            drawCircle(tint.copy(alpha = if (u > 0.5f) 0.22f else 0.12f), radius = 28f, center = Offset(icx, icy))
            when (i) {
                1 -> oPvFlashlight(icx, icy, 16f, tint)
                2 -> {
                    rrect(tint, icx - 16f, icy - 11f, 17f, 22f, 4f, 0.92f)
                    rrect(tint, icx + 4f, icy - 11f, 12f, 10f, 3f, 0.72f)
                    rrect(tint, icx + 4f, icy + 2f, 12f, 9f, 3f, 0.72f)
                }
                else -> {
                    drawCircle(tint, radius = 13f, center = Offset(icx, icy), style = Stroke(3.5f))
                    drawLine(tint, Offset(icx, icy), Offset(icx, icy - 8f), 3.5f, StrokeCap.Round)
                    drawLine(tint, Offset(icx, icy), Offset(icx + 6f, icy + 3f), 3.5f, StrokeCap.Round)
                }
            }
        }

        val labelX = tx + 84f
        txt(tm, title, labelX, rowY + 30f, 22f, OC_TEXT, FontWeight.SemiBold, 0.62f + 0.38f * u, maxWidth = tileW - 118f)
        val subText = if (u > 0.5f) subPair.second else subPair.first
        val subColor = if (u > 0.5f) accent else OC_RED
        txt(tm, subText, labelX, rowY + 68f, 20f, subColor, FontWeight.Medium, 0.95f, maxWidth = tileW - 96f)

        // Top-right corner status dot (red X -> green check).
        val bx = tx + tileW - 24f
        val by = rowY + 24f
        drawCircle(if (u > 0.5f) OC_GREEN.copy(alpha = 0.24f) else OC_RED.copy(alpha = 0.22f), radius = 13f, center = Offset(bx, by))
        if (u > 0.5f) {
            oCheck(bx, by, 13f, OC_GREEN, stroke = 3.5f, alpha = u)
        } else {
            oCross(bx, by, 11f, OC_RED, stroke = 3.5f, alpha = 1f - u)
        }
    }

    oPillChip(
        tm,
        pv(lang, "Заряд 5% · Камера, фонарик, Workbench и AOD работают", "5% battery · Camera, Flashlight, Workbench & AOD unlocked", "Pin 5% · Camera, Đèn pin, Workbench & AOD vẫn chạy", "5% 电量 · 解锁相机、手电筒、工作台与息屏"),
        630f,
        H - 42f,
        Color(0xFF222226),
        OC_GREEN,
        pseg(t, 0.52f, 0.68f) * 0.96f,
        size = 26f,
        check = true,
    )
}

private fun DrawScope.sceneOVideoDisplayEnhance(t: Float, W: Float, H: Float, tm: TextMeasurer, lang: String, clock: String) {
    drawRect(Color(0xFF0A0A0D), size = Size(W, H))
    oStatusBar(tm, clock, t, notifSlots = emptyList(), battery = 82, charging = false, islandAlpha = 0f)

    val sweep = easeInOut(pseg(t, 0.15f, 0.80f))
    val vx = 52f
    val vy = 112f
    val vw = 1156f
    val vh = 330f
    val vr = 42f

    // Base dimmed SDR side
    oWallThumb(vx, vy, vw, vh, vr)
    rrect(Color.Black, vx, vy, vw, vh, vr, 0.48f)

    // Enhanced HDR + Q1 MEMC/AISR side expands from right to left across the dimmed SDR side
    val splitX = vx + vw * (0.82f - 0.64f * sweep)
    val clipRight = Path().apply {
        addRoundRect(RoundRect(Rect(vx, vy, vx + vw, vy + vh), CornerRadius(vr, vr)))
    }
    clipPath(clipRight) {
        clipRect(left = splitX, top = vy, right = vx + vw, bottom = vy + vh) {
            oWallThumb(vx, vy, vw, vh, vr)
            rrect(Color(0xFF2563EB), vx, vy, vw, vh, vr, 0.10f)
        }
        drawLine(
            color = Color.White.copy(alpha = 0.9f),
            start = Offset(splitX, vy),
            end = Offset(splitX, vy + vh),
            strokeWidth = 4f,
        )
    }
    rstroke(Color(0x33FFFFFF), vx, vy, vw, vh, vr, 2.5f)

    // Left badge: SDR / 30fps
    rrect(Color.Black.copy(alpha = 0.62f), vx + 28f, vy + 24f, 210f, 52f, 26f)
    txtC(tm, "SDR · 30fps", vx + 133f, vy + 36f, 24f, OC_MUTED, FontWeight.SemiBold)

    // Right badge: HDR · 120fps
    rrect(Color(0xCC0F2E1A), vx + vw - 266f, vy + 24f, 238f, 52f, 26f)
    rstroke(OC_GREEN.copy(alpha = 0.7f), vx + vw - 266f, vy + 24f, 238f, 52f, 26f, 2f)
    txtC(tm, "HDR · 120fps", vx + vw - 147f, vy + 36f, 24f, OC_GREEN, FontWeight.Bold)

    // Feature cards below player
    val cardY = 472f
    val cardW = 368f
    val cardH = 124f
    val labels = listOf(
        Triple("SDR2HDR", pv(lang, "Видео HDR", "Visual Enh.", "Tăng cường", "视效增强"), OC_YELLOW),
        Triple("MEMC", pv(lang, "Плавность Q1", "Q1 Video FPS", "Nội suy Q1", "视频插帧"), OC_GREEN),
        Triple("AISR", pv(lang, "Четкость Q1", "Q1 Super Res", "Siêu nét Q1", "视频超分"), Color(0xFF38BDF8)),
    )
    labels.forEachIndexed { idx, (tag, sub, accent) ->
        val cx = vx + idx * (cardW + 26f)
        val u = easeInOut(pseg(t, 0.25f + idx * 0.12f, 0.45f + idx * 0.12f))
        rrect(Color(0xFF1A1A1F), cx, cardY, cardW, cardH, 28f)
        rstroke(accent.copy(alpha = 0.25f + 0.55f * u), cx, cardY, cardW, cardH, 28f, 2.5f)
        txtC(tm, tag, cx + cardW / 2f, cardY + 22f, 30f, accent, FontWeight.Bold, 0.6f + 0.4f * u)
        txtC(tm, sub, cx + cardW / 2f, cardY + 68f, 24f, OC_TEXT, FontWeight.Medium, 0.75f + 0.25f * u)
    }

    oPillChip(
        tm,
        pv(lang, "Все пользовательские приложения", "All user video apps unlocked", "Mở khóa mọi app video", "已解锁所有用户应用"),
        630f,
        H - 42f,
        Color(0xFF222226),
        OC_GREEN,
        pseg(t, 0.48f, 0.66f) * 0.96f,
        size = 26f,
        check = true,
    )
}

private fun DrawScope.sceneOControlCenterMediaArtFill(
    t: Float,
    W: Float,
    H: Float,
    tm: TextMeasurer,
    lang: String,
    clock: String,
) {
    // OriginOS Control Center 2x2 Media Tile morphing from small stock thumbnail to full-bleed album art.
    oWallpaper(W, H, dim = 0.62f, topShade = 0.28f)
    val fill = pseg(t, 0.14f, 0.38f)
    val cross = pseg(t, 0.62f, 0.80f)

    // Left stock Connectivity 2x2 tile for authentic Control Center context.
    val tileY = 104f
    val tileSize = 428f
    val leftX = 158f
    val rightX = 674f
    rrect(Color(0x521E2029), leftX, tileY, tileSize, tileSize, 56f)
    rstroke(Color(0x28FFFFFF), leftX, tileY, tileSize, tileSize, 56f, 2f)
    drawCircle(Color(0xFF1A82FF), radius = 64f, center = Offset(leftX + 114f, tileY + 116f))
    oWifiArc(leftX + 114f, tileY + 132f, 34f, Color.White)
    drawCircle(Color(0xFF2B2E38), radius = 64f, center = Offset(leftX + 314f, tileY + 116f))
    oSignalBars(leftX + 292f, tileY + 136f, 44f, 36f, OC_TEXT)
    drawCircle(Color(0xFF1A82FF), radius = 64f, center = Offset(leftX + 114f, tileY + 312f))
    oPvBluetooth(leftX + 114f, tileY + 312f, 26f, Color.White)
    drawCircle(Color(0xFF2B2E38), radius = 64f, center = Offset(leftX + 314f, tileY + 312f))
    oPvFlashlight(leftX + 314f, tileY + 312f, 26f, OC_MUTED)

    // Right 2x2 Media Tile (full-bleed album art crossfading between two vibrant covers).
    val cardClip = Path().apply {
        addRoundRect(RoundRect(Rect(rightX, tileY, rightX + tileSize, tileY + tileSize), CornerRadius(56f, 56f)))
    }
    clipPath(cardClip) {
        // Stock dark glass background
        drawRect(Color(0x70222430), Offset(rightX, tileY), Size(tileSize, tileSize))

        // Full-bleed album art #1 (warm sunset vinyl)
        if (fill > 0.01f) {
            val a1 = fill * (1f - cross)
            if (a1 > 0.01f) {
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color(0xFFFF6B4A).copy(alpha = a1),
                            Color(0xFF9B2C8A).copy(alpha = a1),
                            Color(0xFF1C1D42).copy(alpha = a1),
                        ),
                        start = Offset(rightX, tileY),
                        end = Offset(rightX + tileSize, tileY + tileSize),
                    ),
                    topLeft = Offset(rightX, tileY),
                    size = Size(tileSize, tileSize),
                )
                drawCircle(
                    color = Color(0xFFFFD166).copy(alpha = 0.82f * a1),
                    radius = 96f,
                    center = Offset(rightX + tileSize * 0.64f, tileY + tileSize * 0.34f),
                )
                drawOval(
                    color = Color(0x66120B2E).copy(alpha = 0.55f * a1),
                    topLeft = Offset(rightX - 40f, tileY + tileSize * 0.56f),
                    size = Size(tileSize + 80f, tileSize * 0.6f),
                )
            }
            // Full-bleed album art #2 (emerald/cyan aurora track after crossfade)
            val a2 = fill * cross
            if (a2 > 0.01f) {
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color(0xFF0EA5E9).copy(alpha = a2),
                            Color(0xFF10B981).copy(alpha = a2),
                            Color(0xFF0F172A).copy(alpha = a2),
                        ),
                        start = Offset(rightX, tileY),
                        end = Offset(rightX + tileSize, tileY + tileSize),
                    ),
                    topLeft = Offset(rightX, tileY),
                    size = Size(tileSize, tileSize),
                )
                drawCircle(
                    color = Color(0xFFA7F3D0).copy(alpha = 0.65f * a2),
                    radius = 112f,
                    center = Offset(rightX + tileSize * 0.36f, tileY + tileSize * 0.30f),
                )
            }
            // Dark gradient scrim for crisp foreground legibility
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0x28000000).copy(alpha = 0.25f * fill),
                        Color(0x66000000).copy(alpha = 0.45f * fill),
                        Color(0xAA000000).copy(alpha = 0.68f * fill),
                    ),
                    startY = tileY,
                    endY = tileY + tileSize,
                ),
                topLeft = Offset(rightX, tileY),
                size = Size(tileSize, tileSize),
            )
        }

        // Stock small corner thumbnail (fades out as full-bleed hides thumbnail)
        val thumbAlpha = 1f - fill
        if (thumbAlpha > 0.02f) {
            rrect(Color(0xFFFF6B4A), rightX + 34f, tileY + 34f, 114f, 114f, 24f, thumbAlpha)
            drawCircle(
                Color(0xFFFFD166).copy(alpha = 0.9f * thumbAlpha),
                radius = 30f,
                center = Offset(rightX + 91f, tileY + 91f),
            )
        }

        // Output device dot top-right
        drawCircle(Color(0x44FFFFFF), radius = 22f, center = Offset(rightX + tileSize - 54f, tileY + 56f))
        drawCircle(Color.White, radius = 8f, center = Offset(rightX + tileSize - 54f, tileY + 56f))

        // Song title & artist
        val trackTitle = if (cross > 0.5f) "Midnight Aurora" else "Golden Horizon"
        val artist = if (cross > 0.5f) "Synthwave • Hi-Res" else "Origin Sound • 4:3 Trim"
        txt(tm, trackTitle, rightX + 34f, tileY + 236f, 34f, Color.White, FontWeight.Bold, maxWidth = tileSize - 68f)
        txt(tm, artist, rightX + 34f, tileY + 282f, 24f, Color(0xCCFFFFFF), FontWeight.Medium, maxWidth = tileSize - 68f)

        // Prev / Pause / Next transport controls
        val ctrlY = tileY + 364f
        val cx = rightX + tileSize / 2f
        val prevP = Path().apply {
            moveTo(cx - 104f, ctrlY)
            lineTo(cx - 72f, ctrlY - 20f)
            lineTo(cx - 72f, ctrlY + 20f)
            close()
        }
        drawPath(prevP, Color.White)
        rrect(Color.White, cx - 112f, ctrlY - 18f, 6f, 36f, 3f)
        rrect(Color.White, cx - 16f, ctrlY - 22f, 11f, 44f, 4f)
        rrect(Color.White, cx + 5f, ctrlY - 22f, 11f, 44f, 4f)
        val nextP = Path().apply {
            moveTo(cx + 104f, ctrlY)
            lineTo(cx + 72f, ctrlY - 20f)
            lineTo(cx + 72f, ctrlY + 20f)
            close()
        }
        drawPath(nextP, Color.White)
        rrect(Color.White, cx + 106f, ctrlY - 18f, 6f, 36f, 3f)
    }
    rstroke(Color(0x33FFFFFF), rightX, tileY, tileSize, tileSize, 56f, 2.5f)

    oPillChip(
        tm,
        pv(
            lang,
            "Обложка на всю плитку · Hi-Res и обрезка 4:3",
            "Full-bleed album art · Hi-Res & 4:3 trim",
            "Bìa nhạc tràn viền · Hi-Res & cắt viền 4:3",
            "全铺专辑封面 · 高清匹配与 4:3 裁边",
        ),
        630f,
        H - 42f,
        Color(0xFF222226),
        OC_GREEN,
        fill * 0.96f,
        size = 26f,
        check = true,
    )
}

private fun DrawScope.sceneONoStorageRestrict(
    t: Float,
    W: Float,
    H: Float,
    tm: TextMeasurer,
    lang: String,
    clock: String,
) {
    // SAF / DocumentsUI picker unlocking Android/data, Android/obb, and Download folders.
    oWallpaper(W, H, dim = 0.68f, topShade = 0.25f)
    val unlock = easeOut(pseg(t, 0.24f, 0.52f))
    val blockAlpha = (1f - unlock).coerceIn(0f, 1f)

    val cardX = 110f
    val cardY = 64f
    val cardW = W - 220f
    val cardH = H - 156f
    rrect(Color(0xEE181A20), cardX, cardY, cardW, cardH, 44f)
    rstroke(if (unlock > 0.5f) OC_GREEN.copy(alpha = 0.45f * unlock) else OC_LINE, cardX, cardY, cardW, cardH, 44f, 2f)

    // Top path header (DocumentsUI breadcrumb)
    rrect(OC_CARD2, cardX + 28f, cardY + 26f, cardW - 56f, 64f, 20f)
    txt(
        tm,
        "Internal  ›  Android  ›  data",
        cardX + 54f,
        cardY + 42f,
        26f,
        OC_TEXT,
        FontWeight.SemiBold,
        maxWidth = cardW - 290f,
    )
    // Status tag inside header
    val tagW = 186f
    val tagX = cardX + cardW - 28f - tagW - 14f
    val tagColor = if (unlock > 0.5f) OC_GREEN else OC_RED
    rrect(tagColor.copy(alpha = 0.22f), tagX, cardY + 38f, tagW, 40f, 20f)
    txtC(
        tm,
        if (unlock > 0.5f) {
            pv(lang, "Открыто", "Unlocked", "Đã mở", "已解锁")
        } else {
            pv(lang, "Скрыто", "Blocked", "Bị chặn", "已限制")
        },
        tagX + tagW / 2f,
        cardY + 46f,
        22f,
        tagColor,
        FontWeight.Bold,
    )

    // Folder rows (Android/data, Android/obb, Download)
    val folders = listOf(
        Triple("Android/data", pv(lang, "Файлы приложений", "App private data", "Dữ liệu ứng dụng", "应用数据目录"), OC_BLUE),
        Triple("Android/obb", pv(lang, "Кэш и ресурсы игр", "Game OBB packages", "Gói tài nguyên game", "游戏数据包"), OC_PURPLE),
        Triple("Download", pv(lang, "Корневая папка загрузок", "Downloads root folder", "Thư mục gốc tải xuống", "下载根目录"), OC_TEAL),
    )
    val rowStartY = cardY + 114f
    val rowH = 74f
    val rowGap = 14f
    folders.forEachIndexed { idx, (name, sub, accent) ->
        val u = easeOut(pseg(t, 0.26f + idx * 0.07f, 0.48f + idx * 0.07f))
        val ry = rowStartY + idx * (rowH + rowGap)
        rrect(OC_CARD, cardX + 28f, ry, cardW - 56f, rowH, 22f, 0.96f)
        if (u > 0.02f) {
            rrect(accent, cardX + 28f, ry, cardW - 56f, rowH, 22f, 0.08f * u)
        }
        // Folder icon
        val fx = cardX + 52f
        val fy = ry + 18f
        val folderTint = if (u > 0.5f) accent else OC_MUTED
        rrect(folderTint, fx, fy + 8f, 44f, 30f, 8f, 0.55f + 0.45f * u)
        rrect(folderTint, fx, fy + 2f, 22f, 12f, 5f, 0.55f + 0.45f * u)

        txt(tm, name, fx + 64f, ry + 13f, 25f, OC_TEXT, FontWeight.SemiBold, 0.58f + 0.42f * u)
        txt(tm, sub, fx + 64f, ry + 43f, 20f, OC_MUTED, FontWeight.Normal, 0.85f)

        // Right icon: red X -> green checkmark
        val cx = cardX + cardW - 66f
        val cy = ry + rowH / 2f
        drawCircle(
            if (u > 0.5f) OC_GREEN.copy(alpha = 0.22f) else OC_RED.copy(alpha = 0.20f),
            radius = 18f,
            center = Offset(cx, cy),
        )
        if (u > 0.5f) {
            oCheck(cx, cy, 16f, OC_GREEN, stroke = 4f, alpha = u)
        } else {
            oCross(cx, cy, 13f, OC_RED, stroke = 3.5f, alpha = 1f - u)
        }
    }

    // Bottom SAF action bar: Red restriction banner morphs into active blue "USE THIS FOLDER" button
    val barY = cardY + cardH - 96f
    val barW = cardW - 56f
    if (blockAlpha > 0.02f) {
        rrect(OC_RED.copy(alpha = 0.20f), cardX + 28f, barY, barW, 68f, 24f, blockAlpha)
        rstroke(OC_RED.copy(alpha = 0.55f), cardX + 28f, barY, barW, 68f, 24f, 2f, blockAlpha)
        txtC(
            tm,
            pv(
                lang,
                "Нельзя использовать эту папку для защиты конфиденциальности",
                "Can't use this folder to protect your privacy",
                "Không thể dùng thư mục này để bảo vệ quyền riêng tư",
                "为保护您的隐私，无法使用此文件夹",
            ),
            cardX + cardW / 2f,
            barY + 20f,
            22f,
            OC_RED,
            FontWeight.SemiBold,
            blockAlpha,
            maxWidth = barW - 36f,
        )
    }
    if (unlock > 0.02f) {
        rrect(OC_BLUE, cardX + 28f, barY, barW, 68f, 24f, unlock)
        txtC(
            tm,
            pv(
                lang,
                "ИСПОЛЬЗОВАТЬ ЭТУ ПАПКУ",
                "USE THIS FOLDER",
                "SỬ DỤNG THƯ MỤC NÀY",
                "使用此文件夹",
            ),
            cardX + cardW / 2f,
            barY + 19f,
            25f,
            Color.White,
            FontWeight.Bold,
            unlock,
            maxWidth = barW - 36f,
        )
    }

    oPillChip(
        tm,
        pv(
            lang,
            "Прямой доступ + SAF · Android/data, obb, X-plore, MT, RAR",
            "Direct + SAF · Android/data, obb for X-plore, MT, RAR",
            "Trực tiếp + SAF · Mở Android/data, obb cho X-plore, MT, RAR",
            "直接访问 + SAF · 为文件管理器解锁 Android/data 与 obb",
        ),
        630f,
        H - 42f,
        Color(0xFF222226),
        OC_GREEN,
        pseg(t, 0.44f, 0.62f) * 0.96f,
        size = 26f,
        check = true,
    )
}

private fun DrawScope.sceneORefreshRateLock(
    t: Float,
    W: Float,
    H: Float,
    tm: TextMeasurer,
    lang: String,
    clock: String,
) {
    // Vivo RMS FixRate live refresh rate lock preview cycling 60 -> 90 -> 120 -> 144 Hz with scope pills.
    oWallpaper(W, H, dim = 0.66f, topShade = 0.28f)

    val rates = listOf(60, 90, 120, 144)
    val stepIdx = when {
        t < 0.22f -> 0
        t < 0.45f -> 1
        t < 0.68f -> 2
        else -> 3
    }
    val activeHz = rates[stepIdx]
    val activeAccent = when (stepIdx) {
        0 -> OC_MUTED
        1 -> OC_TEAL
        2 -> OC_BLUE
        else -> OC_GREEN
    }

    val cardX = 110f
    val cardY = 62f
    val cardW = W - 220f
    val cardH = H - 154f
    rrect(Color(0xEE181A22), cardX, cardY, cardW, cardH, 44f)
    rstroke(activeAccent.copy(alpha = 0.55f), cardX, cardY, cardW, cardH, 44f, 2.5f)

    // Left hero live Hz gauge
    val gaugeX = cardX + 36f
    val gaugeY = cardY + 34f
    val gaugeW = 410f
    val gaugeH = 220f
    rrect(OC_CARD, gaugeX, gaugeY, gaugeW, gaugeH, 32f)
    rrect(activeAccent, gaugeX, gaugeY, gaugeW, gaugeH, 32f, 0.12f)
    txt(
        tm,
        pv(lang, "ЧАСТОТА ЭКРАНА", "DISPLAY RATE", "TẦN SỐ QUÉT", "屏幕刷新率"),
        gaugeX + 30f,
        gaugeY + 26f,
        21f,
        OC_MUTED,
        FontWeight.SemiBold,
    )
    txt(
        tm,
        "$activeHz",
        gaugeX + 30f,
        gaugeY + 62f,
        96f,
        activeAccent,
        FontWeight.Bold,
        mono = true,
    )
    txt(
        tm,
        "Hz",
        gaugeX + 236f,
        gaugeY + 114f,
        40f,
        OC_TEXT,
        FontWeight.SemiBold,
    )
    txt(
        tm,
        "FixRate · DC1P Safe",
        gaugeX + 30f,
        gaugeY + 174f,
        21f,
        OC_GREEN,
        FontWeight.Medium,
    )

    // Right motion fluidity track (visualizes higher frame cadence at 144Hz)
    val trackX = gaugeX + gaugeW + 24f
    val trackW = cardW - 36f * 2 - gaugeW - 24f
    rrect(OC_CARD, trackX, gaugeY, trackW, gaugeH, 32f)
    txt(
        tm,
        pv(lang, "Плавность кадров", "Frame Motion", "Độ mượt khung hình", "帧率流畅度"),
        trackX + 28f,
        gaugeY + 26f,
        22f,
        OC_TEXT,
        FontWeight.SemiBold,
    )
    val barInnerX = trackX + 28f
    val barInnerW = trackW - 56f
    val orbY = gaugeY + 124f
    // Track rail
    rrect(OC_CARD3, barInnerX, orbY - 5f, barInnerW, 10f, 5f)
    // Motion cadence ticks (denser at higher Hz)
    val tickCount = when (stepIdx) {
        0 -> 7
        1 -> 11
        2 -> 15
        else -> 21
    }
    val phase = ((t * (1.2f + stepIdx * 0.45f)) % 1f)
    val orbX = barInnerX + 24f + (barInnerW - 48f) * (0.5f - 0.5f * kotlin.math.cos(phase * 2f * kotlin.math.PI).toFloat())
    for (i in 0 until tickCount) {
        val tx = barInnerX + (barInnerW * i) / (tickCount - 1).coerceAtLeast(1)
        val dist = kotlin.math.abs(tx - orbX)
        val glow = (1f - dist / 140f).coerceIn(0f, 1f)
        rrect(
            activeAccent,
            tx - 3f,
            orbY - 14f - glow * 16f,
            6f,
            28f + glow * 32f,
            3f,
            0.22f + glow * 0.78f,
        )
    }
    drawCircle(activeAccent.copy(alpha = 0.28f), radius = 30f, center = Offset(orbX, orbY))
    drawCircle(activeAccent, radius = 16f, center = Offset(orbX, orbY))
    txt(
        tm,
        pv(lang, "Мгновенно · Без перезагрузки", "Instant · No reboot", "Áp dụng ngay · Không cần khởi động lại", "即时生效 · 无需重启"),
        trackX + 28f,
        gaugeY + 174f,
        20f,
        OC_MUTED,
        FontWeight.Normal,
    )

    // Hz chip row (Auto / 60 / 90 / 120 / 144)
    val chipsY = gaugeY + gaugeH + 24f
    val chipLabels = listOf(pv(lang, "Авто", "Auto", "Tự động", "自动"), "60 Hz", "90 Hz", "120 Hz", "144 Hz")
    val chipGap = 14f
    val chipW = (cardW - 72f - chipGap * 4f) / 5f
    chipLabels.forEachIndexed { idx, label ->
        val selected = idx == stepIdx + 1
        val cx = cardX + 36f + idx * (chipW + chipGap)
        rrect(if (selected) activeAccent else OC_CARD2, cx, chipsY, chipW, 64f, 20f)
        txtC(
            tm,
            label,
            cx + chipW / 2f,
            chipsY + 18f,
            24f,
            if (selected) Color.White else OC_TEXT,
            if (selected) FontWeight.Bold else FontWeight.Medium,
        )
    }

    // App scope bar (All Apps / Blacklist / Whitelist)
    val scopeY = chipsY + 86f
    val scopes = listOf(
        pv(lang, "Все приложения", "All Apps", "Mọi ứng dụng", "全部应用"),
        pv(lang, "Чёрный список", "Blacklist", "Danh sách đen", "黑名单"),
        pv(lang, "Белый список", "Whitelist", "Danh sách trắng", "白名单"),
    )
    val activeScope = ((t * 3f).toInt()).coerceIn(0, 2)
    val scopeW = (cardW - 72f - 28f) / 3f
    scopes.forEachIndexed { idx, label ->
        val sel = idx == activeScope
        val sx = cardX + 36f + idx * (scopeW + 14f)
        rrect(if (sel) OC_BLUE.copy(alpha = 0.24f) else OC_CARD, sx, scopeY, scopeW, 56f, 18f)
        rstroke(if (sel) OC_BLUE else OC_LINE, sx, scopeY, scopeW, 56f, 18f, 2f)
        txtC(
            tm,
            label,
            sx + scopeW / 2f,
            scopeY + 15f,
            22f,
            if (sel) OC_BLUE else OC_MUTED,
            if (sel) FontWeight.Bold else FontWeight.Medium,
            maxWidth = scopeW - 16f,
        )
    }

    oPillChip(
        tm,
        pv(
            lang,
            "RMS FixRate · 60 / 90 / 120 / 144 Hz · По приложениям",
            "RMS FixRate · 60 / 90 / 120 / 144 Hz · Per-app scope",
            "RMS FixRate · 60 / 90 / 120 / 144 Hz · Theo ứng dụng",
            "RMS FixRate · 60/90/120/144Hz · 支持黑白名单",
        ),
        630f,
        H - 42f,
        Color(0xFF222226),
        OC_GREEN,
        0.96f,
        size = 26f,
        check = true,
    )
}

private fun DrawScope.sceneOLockscreenClockTemplates(
    t: Float,
    W: Float,
    H: Float,
    tm: TextMeasurer,
    lang: String,
    clock: String,
) {
    // OriginOS Lockscreen Clock Templates morphing between Monet Bubbles & Liquid Glass with 3-tab Editor bar.
    oWallpaper(W, H, dim = 0.48f, topShade = 0.22f)
    val toGlass = easeOut(pseg(t, 0.44f, 0.60f))
    val bubbleAlpha = (1f - toGlass).coerceIn(0f, 1f)
    val glassAlpha = toGlass.coerceIn(0f, 1f)

    // Top date line
    txtC(
        tm,
        pv(lang, "Чт, 31 дек", "Thu, Dec 31", "Thứ 5, 31 thg 12", "12月31日 周四"),
        W / 2f,
        62f,
        28f,
        Color.White.copy(alpha = 0.88f),
        FontWeight.Medium,
    )

    // Phase 1: Monet Bubble stacked clock (Zephyr / Stretch)
    if (bubbleAlpha > 0.02f) {
        val bx = W / 2f
        val topY = 112f
        val pillCol1 = Color(0xFF93C5FD)
        val pillCol2 = Color(0xFFC4B5FD)
        // Soft outer glow behind bubble digits
        drawCircle(pillCol1.copy(alpha = 0.20f * bubbleAlpha), radius = 148f, center = Offset(bx - 70f, topY + 120f))
        drawCircle(pillCol2.copy(alpha = 0.20f * bubbleAlpha), radius = 148f, center = Offset(bx + 70f, topY + 190f))
        txtC(tm, "15", bx - 16f, topY, 152f, Color(0xFF1E293B), FontWeight.Black, bubbleAlpha * 0.65f)
        txtC(tm, "15", bx - 22f, topY - 4f, 152f, pillCol1, FontWeight.Black, bubbleAlpha)
        txtC(tm, "51", bx + 22f, topY + 114f, 152f, Color(0xFF1E293B), FontWeight.Black, bubbleAlpha * 0.65f)
        txtC(tm, "51", bx + 16f, topY + 110f, 152f, pillCol2, FontWeight.Black, bubbleAlpha)
    }

    // Phase 2: Liquid Glass overlapping digits with frost rim-light (Cascade / Overlap)
    if (glassAlpha > 0.02f) {
        val gx = W / 2f
        val topY = 108f
        // Frosted glass slab backdrop accent
        rrect(Color(0x40FFFFFF), gx - 168f, topY + 12f, 336f, 266f, 52f, glassAlpha * 0.35f)
        rstroke(Color(0x88FFFFFF), gx - 168f, topY + 12f, 336f, 266f, 52f, 2.5f, glassAlpha * 0.65f)
        txtC(tm, "08", gx - 32f, topY + 4f, 150f, Color(0xCCEEF6FF), FontWeight.Bold, glassAlpha)
        txtC(tm, "36", gx + 34f, topY + 112f, 150f, Color(0xAAFFFFFF), FontWeight.Bold, glassAlpha)
    }

    // Bottom OriginOS Lockscreen Editor sheet with 3rd "More" tab highlighted
    val sheetX = 116f
    val sheetW = W - 232f
    val sheetY = H - 252f
    val sheetH = 166f
    rrect(Color(0xE8171920), sheetX, sheetY, sheetW, sheetH, 36f)
    rstroke(OC_LINE, sheetX, sheetY, sheetW, sheetH, 36f, 2f)

    // 3-tab segmented bar: Classic | Custom | More
    val tabLabels = listOf(
        pv(lang, "Классика", "Classic", "Cổ điển", "经典"),
        pv(lang, "Свои", "Custom", "Tùy chỉnh", "自定义"),
        pv(lang, "Больше", "More", "Thêm", "更多"),
    )
    val tabBarX = sheetX + 26f
    val tabBarY = sheetY + 18f
    val tabBarW = sheetW - 52f
    val tabW = tabBarW / 3f
    rrect(OC_CARD2, tabBarX, tabBarY, tabBarW, 48f, 24f)
    rrect(OC_BLUE, tabBarX + tabW * 2f + 4f, tabBarY + 4f, tabW - 8f, 40f, 20f)
    tabLabels.forEachIndexed { idx, label ->
        txtC(
            tm,
            label,
            tabBarX + idx * tabW + tabW / 2f,
            tabBarY + 11f,
            21f,
            if (idx == 2) Color.White else OC_MUTED,
            if (idx == 2) FontWeight.Bold else FontWeight.Medium,
        )
    }

    // Mini template cards row inside editor sheet
    val cardNames = listOf(
        pv(lang, "Зефир", "Zephyr", "Kẹo dẻo", "棉花糖"),
        pv(lang, "Тянучка", "Stretch", "Kéo giãn", "拉伸"),
        pv(lang, "Каскад", "Cascade", "Thác đổ", "层叠"),
        pv(lang, "Волна", "Wave", "Sóng lượn", "波浪"),
    )
    val activeCard = if (glassAlpha > 0.5f) 2 else 0
    val cardGap = 14f
    val miniW = (tabBarW - cardGap * 3f) / 4f
    val miniY = tabBarY + 62f
    cardNames.forEachIndexed { idx, name ->
        val sel = idx == activeCard
        val mx = tabBarX + idx * (miniW + cardGap)
        rrect(if (sel) OC_BLUE.copy(alpha = 0.24f) else OC_CARD, mx, miniY, miniW, 74f, 18f)
        rstroke(if (sel) OC_BLUE else OC_LINE, mx, miniY, miniW, 74f, 18f, 2f)
        txtC(
            tm,
            if (idx < 2) "15" else "08",
            mx + miniW / 2f,
            miniY + 8f,
            28f,
            if (idx < 2) Color(0xFF93C5FD) else Color(0xE0EEF6FF),
            FontWeight.Bold,
        )
        txtC(
            tm,
            name,
            mx + miniW / 2f,
            miniY + 44f,
            18f,
            if (sel) Color.White else OC_MUTED,
            if (sel) FontWeight.SemiBold else FontWeight.Normal,
            maxWidth = miniW - 12f,
        )
    }

    oPillChip(
        tm,
        pv(
            lang,
            "Вкладка «Больше» · Пузыри Monet, Жидкое стекло и AOD",
            "'More' tab · Monet Bubbles, Liquid Glass & smooth AOD",
            "Tab «Thêm» · Bong bóng Monet, Kính lỏng & AOD mượt",
            "「更多」标签 · 气泡 Monet、液态玻璃与丝滑息屏",
        ),
        630f,
        H - 42f,
        Color(0xFF222226),
        OC_GREEN,
        0.96f,
        size = 26f,
        check = true,
    )
}

private fun DrawScope.sceneOPerfBenchmark(
    t: Float,
    W: Float,
    H: Float,
    tm: TextMeasurer,
    lang: String,
    clock: String,
) {
    // Dark Scene-style report backdrop
    drawRect(Color(0xFF0E131B), Offset.Zero, Size(W, H))

    // Top status & floating REC pill
    val pulse = 0.5f + 0.5f * sin(t * 2f * PI.toFloat() * 2f)
    drawRoundRect(Color(0xFF171E2A), Offset(28f, 22f), Size(W - 56f, 92f), CornerRadius(22f, 22f))
    txtC(tm, "119.4", 120f, 32f, 36f, Color(0xFF34D399), FontWeight.Bold)
    txtC(tm, "AVG FPS", 120f, 76f, 18f, OC_MUTED, FontWeight.SemiBold)
    txtC(tm, "42.3°C", 340f, 34f, 32f, Color(0xFFF59E0B), FontWeight.Bold)
    txtC(tm, "SOC", 340f, 76f, 18f, OC_MUTED, FontWeight.SemiBold)
    txtC(tm, "3.82W", 560f, 34f, 32f, Color(0xFF38BDF8), FontWeight.Bold)
    txtC(tm, "POWER", 560f, 76f, 18f, OC_MUTED, FontWeight.SemiBold)

    // Pulsing floating FPS capsule pill on top-right
    val pillX = W - 246f
    val pillY = 38f
    drawRoundRect(Color(0xE0DC2626), Offset(pillX, pillY), Size(200f, 56f), CornerRadius(28f, 28f))
    drawCircle(
        color = Color.White.copy(alpha = 0.55f + 0.45f * pulse),
        radius = 8f,
        center = Offset(pillX + 28f, pillY + 28f),
    )
    txtC(tm, "120 · 01:14", pillX + 114f, pillY + 13f, 23f, Color.White, FontWeight.Bold)

    // Animated FPS & Temp dual-line chart panel
    val chartX = 28f
    val chartY = 132f
    val chartW = W - 56f
    val chartH = 220f
    drawRoundRect(Color(0xFF171E2A), Offset(chartX, chartY), Size(chartW, chartH), CornerRadius(24f, 24f))
    for (g in 1..3) {
        val gy = chartY + chartH * (g / 4f)
        drawLine(Color.White.copy(alpha = 0.08f), Offset(chartX + 24f, gy), Offset(chartX + chartW - 24f, gy), 1.5f)
    }
    val fpsPath = Path()
    val tempPath = Path()
    val steps = 26
    for (i in 0..steps) {
        val frac = i.toFloat() / steps
        val x = chartX + 28f + (chartW - 56f) * frac
        val phase = frac * 7.5f + t * 2f * PI.toFloat()
        val fpsY = chartY + 46f + sin(phase) * 14f + sin(phase * 2.3f) * 6f
        val tmpY = chartY + chartH - 58f - frac * 22f + cos(phase * 0.7f) * 5f
        if (i == 0) {
            fpsPath.moveTo(x, fpsY)
            tempPath.moveTo(x, tmpY)
        } else {
            fpsPath.lineTo(x, fpsY)
            tempPath.lineTo(x, tmpY)
        }
    }
    drawPath(fpsPath, Color(0xFF34D399), style = Stroke(width = 4.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawPath(tempPath, Color(0xFFF59E0B), style = Stroke(width = 3.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))

    // Animated Frame Time blue spikes card
    val ftY = chartY + chartH + 16f
    val ftH = 128f
    drawRoundRect(Color(0xFF171E2A), Offset(chartX, ftY), Size(chartW, ftH), CornerRadius(22f, 22f))
    val bars = 38
    for (i in 0 until bars) {
        val frac = i.toFloat() / (bars - 1)
        val bx = chartX + 30f + (chartW - 60f) * frac
        val spike = ((sin(frac * 14f + t * 6.28f) + 1f) * 0.5f)
        val tall = if ((i + (t * 8).toInt()) % 11 == 0) 0.78f else 0.18f + spike * 0.24f
        val bh = (ftH - 34f) * tall
        drawLine(
            color = if (tall > 0.6f) Color(0xFFF59E0B) else Color(0xFF3B82F6),
            start = Offset(bx, ftY + ftH - 16f),
            end = Offset(bx, ftY + ftH - 16f - bh),
            strokeWidth = 5.5f,
            cap = StrokeCap.Round,
        )
    }

    oPillChip(
        tm,
        pv(
            lang,
            "GameCube · Запись FPS, Frame Time, CPU/GPU, Power и PNG-отчёт",
            "GameCube tile · FPS, Frame Time, CPU/GPU, Power & PNG Report",
            "Nút GameCube · Ghi FPS, Frame Time, CPU/GPU, Công suất & Xuất PNG",
            "游戏魔盒按钮 · 帧率、帧时间、CPU/GPU、功耗与 PNG 报告",
        ),
        630f,
        H - 42f,
        Color(0xFF222226),
        OC_GREEN,
        0.96f,
        size = 24f,
        check = true,
    )
}

private fun DrawScope.sceneOUpslideEarlyBack(
    t: Float,
    W: Float,
    H: Float,
    tm: TextMeasurer,
    lang: String,
    clock: String,
) {
    // Dark card split: Left = Stock OS 5 early swipe closes to Launcher; Right = OriginHooks defers & navigates in-app
    drawRect(Color(0xFF10131A), Offset.Zero, Size(W, H))

    val padX = 30f
    val topY = 24f
    val gap = 24f
    val cardW = (W - padX * 2f - gap) / 2f
    val cardH = H - topY - 96f

    // Phase timeline across t in [0, 1]:
    // 0.00..0.28: early edge-back swipe enters from left edge
    // 0.28..0.60: stock drops to launcher | fixed buffers ("Hold") waiting for transition finish
    // 0.60..0.92: fixed replays back smoothly inside app (Page 2 -> Page 1)
    val swipeP = ((t - 0.05f) / 0.23f).coerceIn(0f, 1f)
    val holdP = ((t - 0.28f) / 0.30f).coerceIn(0f, 1f)
    val replayP = ((t - 0.58f) / 0.30f).coerceIn(0f, 1f)

    // --- LEFT PANEL: Stock OriginOS 5 (Closes to Home) ---
    val lx = padX
    drawRoundRect(Color(0xFF1A1E28), Offset(lx, topY), Size(cardW, cardH), CornerRadius(26f, 26f))
    txtC(
        tm,
        pv(lang, "Сток OriginOS 5", "Stock OriginOS 5", "Gốc OriginOS 5", "原生 OriginOS 5"),
        lx + cardW / 2f,
        topY + 18f,
        24f,
        Color(0xFFF87171),
        FontWeight.Bold,
    )

    // Mini screen inside left panel: home grid revealed as app shrinks away
    val scrPad = 24f
    val scrY = topY + 62f
    val scrW = cardW - scrPad * 2f
    val scrH = cardH - 122f
    val lScrX = lx + scrPad
    drawRoundRect(Color(0xFF121620), Offset(lScrX, scrY), Size(scrW, scrH), CornerRadius(20f, 20f))
    // Launcher icon dots underneath
    for (row in 0..1) {
        for (col in 0..3) {
            val ix = lScrX + 46f + col * ((scrW - 92f) / 3f)
            val iy = scrY + 52f + row * 68f
            drawRoundRect(
                color = Color(0xFF334155).copy(alpha = 0.55f + 0.45f * holdP),
                topLeft = Offset(ix - 18f, iy - 18f),
                size = Size(36f, 36f),
                cornerRadius = CornerRadius(10f, 10f),
            )
        }
    }
    // Shrinking app window exiting to launcher on early swipe
    val shrink = holdP * 0.58f
    val appW = scrW * (1f - shrink)
    val appH = scrH * (1f - shrink)
    val appX = lScrX + (scrW - appW) / 2f
    val appY = scrY + (scrH - appH) / 2f + holdP * 22f
    drawRoundRect(
        color = Color(0xFF283247).copy(alpha = (1f - holdP * 0.72f).coerceAtLeast(0.18f)),
        topLeft = Offset(appX, appY),
        size = Size(appW, appH),
        cornerRadius = CornerRadius(18f, 18f),
    )
    // Left-edge swipe pill + arrow on left screen
    val lArrowX = lScrX + 10f + swipeP * 44f
    val arrowMidY = scrY + scrH * 0.52f
    drawRoundRect(
        color = Color(0xCCEF4444),
        topLeft = Offset(lScrX + 4f, arrowMidY - 26f),
        size = Size(18f + swipeP * 38f, 52f),
        cornerRadius = CornerRadius(24f, 24f),
    )
    txtC(tm, "‹", lArrowX, arrowMidY - 17f, 30f, Color.White, FontWeight.Bold)
    txtC(
        tm,
        pv(lang, "✕ Вылет на рабочий стол", "✕ Closes to Launcher", "✕ Văng ra Màn hình chính", "✕ 直接退回桌面"),
        lx + cardW / 2f,
        topY + cardH - 44f,
        21f,
        Color(0xFFFCA5A5),
        FontWeight.SemiBold,
    )

    // --- RIGHT PANEL: OriginHooks Deferral (In-App Back) ---
    val rx = padX + cardW + gap
    drawRoundRect(Color(0xFF1A1E28), Offset(rx, topY), Size(cardW, cardH), CornerRadius(26f, 26f))
    txtC(
        tm,
        pv(lang, "OriginHooks · Задержка", "OriginHooks · Deferred", "OriginHooks · Trì hoãn", "OriginHooks · 延迟重放"),
        rx + cardW / 2f,
        topY + 18f,
        24f,
        OC_GREEN,
        FontWeight.Bold,
    )

    val rScrX = rx + scrPad
    drawRoundRect(Color(0xFF1E293B), Offset(rScrX, scrY), Size(scrW, scrH), CornerRadius(20f, 20f))
    // Underlying Page 1 card revealed smoothly during replay
    drawRoundRect(
        color = Color(0xFF263449),
        topLeft = Offset(rScrX + 16f, scrY + 16f),
        size = Size(scrW - 32f, scrH - 32f),
        cornerRadius = CornerRadius(14f, 14f),
    )
    txtC(tm, "Page 1", rScrX + scrW / 2f, scrY + scrH * 0.42f, 24f, OC_GREEN, FontWeight.Bold)

    // Top Page 2 card slides right cleanly on replay (stays in-app!)
    val slideX = replayP * (scrW * 0.85f)
    val page2Alpha = (1f - replayP * 0.9f).coerceAtLeast(0f)
    if (page2Alpha > 0.05f) {
        drawRoundRect(
            color = Color(0xFF334155).copy(alpha = page2Alpha),
            topLeft = Offset(rScrX + 16f + slideX, scrY + 16f),
            size = Size((scrW - 32f - slideX).coerceAtLeast(16f), scrH - 32f),
            cornerRadius = CornerRadius(14f, 14f),
        )
        if (replayP < 0.55f) {
            txtC(
                tm,
                "Page 2",
                rScrX + scrW / 2f + slideX * 0.4f,
                scrY + scrH * 0.42f,
                24f,
                Color.White.copy(alpha = page2Alpha),
                FontWeight.Bold,
            )
        }
    }

    // Left-edge swipe pill + amber Hold badge while waiting for transition finish
    val rArrowX = rScrX + 10f + swipeP * 44f
    val pillColor = if (replayP > 0.05f) OC_GREEN else Color(0xCCF59E0B)
    drawRoundRect(
        color = pillColor,
        topLeft = Offset(rScrX + 4f, arrowMidY - 26f),
        size = Size(18f + swipeP * 38f, 52f),
        cornerRadius = CornerRadius(24f, 24f),
    )
    txtC(tm, "‹", rArrowX, arrowMidY - 17f, 30f, Color.White, FontWeight.Bold)

    if (holdP > 0.05f && replayP < 0.25f) {
        val badgeW = 210f
        val badgeX = rScrX + (scrW - badgeW) / 2f
        val badgeY = scrY + scrH - 52f
        drawRoundRect(Color(0xE6D97706), Offset(badgeX, badgeY), Size(badgeW, 38f), CornerRadius(19f, 19f))
        txtC(
            tm,
            pv(lang, "Буфер ~1с...", "Buffering...", "Giữ cử chỉ...", "缓冲等待..."),
            rScrX + scrW / 2f,
            badgeY + 6f,
            20f,
            Color.White,
            FontWeight.SemiBold,
        )
    }

    txtC(
        tm,
        pv(lang, "✓ Назад внутри приложения", "✓ In-App Back Preserved", "✓ Quay lại đúng trong app", "✓ 正常返回应用内上一页"),
        rx + cardW / 2f,
        topY + cardH - 44f,
        21f,
        OC_GREEN,
        FontWeight.SemiBold,
    )

    oPillChip(
        tm,
        pv(
            lang,
            "OriginOS 5 · Отложенный повтор раннего свайпа «Назад» (UpSlide + SystemUI)",
            "OriginOS 5 · Defers early edge-back & KEYCODE_BACK until transition ends",
            "OriginOS 5 · Giữ cử chỉ vuốt ngược sớm cho đến khi chuyển cảnh xong",
            "OriginOS 5 · 延迟过早返回手势至过渡动画结束再重放",
        ),
        630f,
        H - 42f,
        Color(0xFF222226),
        OC_GREEN,
        0.96f,
        size = 24f,
        check = true,
    )
}

private fun DrawScope.sceneORecentsRamInfo(
    t: Float,
    W: Float,
    H: Float,
    tm: TextMeasurer,
    lang: String,
    clock: String,
) {
    // Blurred dark OriginOS Recents wallpaper backdrop
    drawRect(Color(0xFF101521), Offset.Zero, Size(W, H))
    oWallThumb(0f, 0f, W, H, 0f)
    drawRect(Color(0x990D111A), Offset.Zero, Size(W, H))

    // Animated card swipe-up cycle (ram drops as a card is dismissed)
    val swipeP = ((t - 0.30f) / 0.32f).coerceIn(0f, 1f)
    val easeSwipe = swipeP * swipeP * (3f - 2f * swipeP)
    val recoverP = ((t - 0.78f) / 0.18f).coerceIn(0f, 1f)
    val activeClear = if (recoverP > 0f) 1f - recoverP else easeSwipe

    // Stacked Recents cards
    val cardW = 248f
    val cardH = 356f
    val centerX = W * 0.5f - cardW * 0.5f
    val baseY = 128f

    // Left background card
    drawRoundRect(
        color = Color(0xFF1E293B).copy(alpha = 0.78f),
        topLeft = Offset(centerX - 186f, baseY + 34f),
        size = Size(cardW * 0.86f, cardH * 0.86f),
        cornerRadius = CornerRadius(28f, 28f),
    )
    drawRoundRect(
        color = Color.White.copy(alpha = 0.14f),
        topLeft = Offset(centerX - 186f, baseY + 34f),
        size = Size(cardW * 0.86f, cardH * 0.86f),
        cornerRadius = CornerRadius(28f, 28f),
        style = Stroke(width = 2f),
    )

    // Right background card
    drawRoundRect(
        color = Color(0xFF233047).copy(alpha = 0.86f),
        topLeft = Offset(centerX + 196f, baseY + 26f),
        size = Size(cardW * 0.88f, cardH * 0.88f),
        cornerRadius = CornerRadius(28f, 28f),
    )
    drawRoundRect(
        color = Color.White.copy(alpha = 0.16f),
        topLeft = Offset(centerX + 196f, baseY + 26f),
        size = Size(cardW * 0.88f, cardH * 0.88f),
        cornerRadius = CornerRadius(28f, 28f),
        style = Stroke(width = 2f),
    )

    // Center foreground card (lifts upward on swipe)
    val liftY = -activeClear * 170f
    val cardAlpha = (1f - activeClear * 0.88f).coerceIn(0.08f, 1f)
    drawRoundRect(
        color = Color(0xFF2B3A55).copy(alpha = cardAlpha),
        topLeft = Offset(centerX, baseY + liftY),
        size = Size(cardW, cardH),
        cornerRadius = CornerRadius(32f, 32f),
    )
    drawRoundRect(
        color = Color.White.copy(alpha = 0.24f * cardAlpha),
        topLeft = Offset(centerX, baseY + liftY),
        size = Size(cardW, cardH),
        cornerRadius = CornerRadius(32f, 32f),
        style = Stroke(width = 2.4f),
    )
    // Mini header icon + app bar inside front card
    drawCircle(
        color = Color(0xFF38BDF8).copy(alpha = cardAlpha),
        radius = 18f,
        center = Offset(centerX + 36f, baseY + liftY + 34f),
    )
    drawRoundRect(
        color = Color.White.copy(alpha = 0.30f * cardAlpha),
        topLeft = Offset(centerX + 66f, baseY + liftY + 24f),
        size = Size(112f, 18f),
        cornerRadius = CornerRadius(9f, 9f),
    )

    // Bottom Clear-All circle
    val clearCy = H - 102f
    drawCircle(Color(0x38FFFFFF), radius = 32f, center = Offset(W * 0.5f, clearCy))
    drawCircle(Color(0x55FFFFFF), radius = 32f, center = Offset(W * 0.5f, clearCy), style = Stroke(width = 2f))
    txtC(tm, "×", W * 0.5f, clearCy - 20f, 34f, Color.White, FontWeight.Medium)

    // Top-right corner Frosted Liquid Glass RAM pill (matches Clear-All button)
    val usedGb = 9.2f - activeClear * 1.6f
    val ratio = (usedGb / 16f).coerceIn(0.2f, 0.95f)
    val ramColor = if (ratio >= 0.54f) Color(0xFFFBBF24) else OC_GREEN
    val ramLabel = String.format(java.util.Locale.US, "%.1f / 16 GB", usedGb)
    val pillW = 244f
    val pillH = 66f
    val pillX = W - pillW - 38f
    val pillY = 34f
    drawRoundRect(
        brush = Brush.linearGradient(
            listOf(Color(0x4CEAF2FF), Color(0x2CD6E4FA)),
            start = Offset(pillX, pillY),
            end = Offset(pillX + pillW, pillY + pillH),
        ),
        topLeft = Offset(pillX, pillY),
        size = Size(pillW, pillH),
        cornerRadius = CornerRadius(33f, 33f),
    )
    drawRoundRect(
        brush = Brush.linearGradient(
            listOf(Color(0x88FFFFFF), Color(0x26FFFFFF), Color(0x5CFFFFFF)),
            start = Offset(pillX, pillY),
            end = Offset(pillX + pillW, pillY + pillH),
        ),
        topLeft = Offset(pillX, pillY),
        size = Size(pillW, pillH),
        cornerRadius = CornerRadius(33f, 33f),
        style = Stroke(width = 2.2f),
    )
    drawCircle(ramColor, radius = 8f, center = Offset(pillX + 28f, pillY + 26f))
    txtC(tm, ramLabel, pillX + 134f, pillY + 10f, 24f, Color.White, FontWeight.SemiBold)
    // Slim usage bar inside pill
    val barX = pillX + 22f
    val barY = pillY + 48f
    val barW = pillW - 44f
    drawRoundRect(Color(0x3DFFFFFF), Offset(barX, barY), Size(barW, 6f), CornerRadius(3f, 3f))
    drawRoundRect(ramColor, Offset(barX, barY), Size(barW * ratio, 6f), CornerRadius(3f, 3f))

    // Time stamp subtle top-left
    txtC(tm, clock, 92f, 44f, 26f, Color.White.copy(alpha = 0.65f), FontWeight.SemiBold)

    oPillChip(
        tm,
        pv(
            lang,
            "RAM в углу меню недавних · 4 угла, стиль и живое обновление",
            "Live Recents RAM badge · 4 corners, styles & instant swipe update",
            "RAM góc màn hình Đa nhiệm · 4 góc, nhiều kiểu & tự cập nhật",
            "最近任务角落内存显示 · 4 角落位置、多样式与实时刷新",
        ),
        630f,
        H - 42f,
        Color(0xFF222226),
        OC_GREEN,
        0.96f,
        size = 24f,
        check = true,
    )
}

// NEW_SCENES_END

