package com.originhooks.app.ui.miuix

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.originhooks.app.ui.ChineseStrings
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.RussianStrings
import com.originhooks.app.ui.TraditionalChineseStrings
import com.originhooks.app.ui.VietnameseStrings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * Automatically generated illustrative preview animations.
 *
 * Every feature gets a small looping animation without any manual screenshots or GIFs:
 * the preview is drawn procedurally with Compose Canvas. If real media is later added under
 * assets/previews/<featureId>/, it automatically replaces this generated preview.
 */

private val C_BG = Color(0xFF0B0F15)
private val C_PANEL = Color(0xFF161C26)
private val C_PANEL2 = Color(0xFF202A39)
private val C_WELL = Color(0xFF0F172A)
private val C_STROKE = Color(0xFF334155)
private val C_TEXT = Color(0xFFF1F5F9)
private val C_MUTED = Color(0xFF94A3B8)
private val C_GREEN = Color(0xFF34D399)
private val C_BLUE = Color(0xFF60A5FA)
private val C_CYAN = Color(0xFF22D3EE)
private val C_AMBER = Color(0xFFFBBF24)
private val C_RED = Color(0xFFF87171)
private val C_VIOLET = Color(0xFFA78BFA)

private enum class AutoScene {
    CRT,
    GAMECUBE_UNLOCK,
    GAMECUBE_TEMPS,
    GAMECUBE_PERF,
    GAMECUBE_UGMP,
    ROG_HUD,
    INSTALLER,
    CHARGE_BYPASS,
    PIN_PAD,
    TOUCH,
    WIFI_FLOW,
    NOTIF_HIDE,
    FLASH_NOTIF,
    LOCK_NOTIF,
    CALL_BANNER,
    ISLAND,
    STATUS_BAR,
    BADGE,
    CHAT_BUBBLES,
    SEARCH,
    LAUNCHER_UNLOCK,
    FREEFORM,
    RECENTS,
    WORKBENCH,
    CLIPBOARD,
    PRIVACY,
    SCREENSHOT,
    AUDIO_FOCUS,
    HDR,
    TIMER,
    OTA_BLOCK,
    NETWORK,
    GENERIC,
}


private object GameCubeSkin {
    private val cache = mutableMapOf<String, ImageBitmap?>()
    @Volatile private var warmed = false
    @Volatile private var appContext: Context? = null

    fun warm(context: Context) {
        if (warmed) return
        appContext = context.applicationContext
        warmed = true
        val names = listOf(
            "cpu_00000","cpu_00015","cpu_00030","cpu_00045",
            "gpu_00000","gpu_00015","gpu_00030","gpu_00045",
            "ic_performance_mode_monster_plus_light_effect",
            "ic_mode_shift_bar_bg_light","ic_mode_shift_bar_bg_heavy",
            "ic_esports_mode_selected_1","ic_esports_mode_selected_2",
            "ic_launcher_battery","ic_battery_charge_inner_60",
            "ic_performance_setting_on","ic_performance_setting_off",
            "performance_mode_power_saving_button_bg","performance_mode_balance_button_bg",
            "performance_mode_monster_button_bg","performance_mode_monster_plus_button_bg",
            "ic_performance_monster_text_selected","ic_performance_monster_text_unselected",
            "ic_performance_monster_plus_text_selected","ic_performance_monster_plus_text_unselected",
            "ic_esports_mode_on","ic_esports_mode_off",
            "ic_frame_interpolation_on","ic_frame_interpolation_off",
            "ic_game_super_resolution_on","ic_game_super_resolution_off",
            "ic_game_light_effect_on","ic_game_light_effect_off",
            "performance_mode_shift_bar_border_bg"
        )
        for (n in names) load(n)
    }

    private fun load(name: String): ImageBitmap? {
        if (cache.containsKey(name)) return cache[name]
        val ctx = appContext ?: return null
        val bmp = runCatching {
            // KPL skin PNGs live once in assets/kpl_skin (shared with the module ZIP generator
            // and MonsterKplModeHook); the old duplicate previews/gamecube_kpl folder was removed.
            ctx.assets.open("kpl_skin/$name.png").use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
        }.getOrNull()
        cache[name] = bmp
        return bmp
    }

    fun get(name: String): ImageBitmap? = cache[name] ?: load(name)

    fun frame(prefix: String, t: Float, frameCount: Int = 60): ImageBitmap? {
        val idx = ((t * frameCount).toInt() % frameCount).coerceIn(0, frameCount - 1)
        return get("%s_%05d".format(prefix, idx))
    }
}

private fun DrawScope.drawSkin(name: String, x: Float, y: Float, w: Float, h: Float, alpha: Float = 1f) {
    val bmp = GameCubeSkin.get(name) ?: return
    drawImage(
        image = bmp,
        dstOffset = IntOffset(x.toInt(), y.toInt()),
        dstSize = IntSize(w.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1)),
        alpha = alpha,
    )
}

private fun DrawScope.drawSkinFrame(prefix: String, t: Float, frameCount: Int, x: Float, y: Float, w: Float, h: Float, alpha: Float = 1f) {
    val bmp = GameCubeSkin.frame(prefix, t, frameCount) ?: return
    drawImage(
        image = bmp,
        dstOffset = IntOffset(x.toInt(), y.toInt()),
        dstSize = IntSize(w.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1)),
        alpha = alpha,
    )
}
private fun sceneFor(featureId: String): AutoScene = when (featureId) {
    "crt_screen_off" -> AutoScene.CRT
    "gamecube_unlock" -> AutoScene.GAMECUBE_UNLOCK
    "gamecube_panel_temps" -> AutoScene.GAMECUBE_TEMPS
    "gamecube_perf_stats" -> AutoScene.GAMECUBE_PERF
    "ultra_game_mode_plus" -> AutoScene.GAMECUBE_UGMP
    "rog_realtime_hud" -> AutoScene.ROG_HUD
    "clean_package_installer" -> AutoScene.INSTALLER
    "auto_bypass_charge" -> AutoScene.CHARGE_BYPASS
    "random_pin_pad" -> AutoScene.PIN_PAD
    "touchdot_custom_pointer" -> AutoScene.TOUCH
    "systemui_wifi_flow" -> AutoScene.WIFI_FLOW
    "hide_dev_mode_notif",
    "per_app_headsup_block",
    "block_domestic_prompts",
    "systemui_ai_to_history",
    -> AutoScene.NOTIF_HIDE
    "flash_notification" -> AutoScene.FLASH_NOTIF
    "keep_lockscreen_notif" -> AutoScene.LOCK_NOTIF
    "compact_call_banner" -> AutoScene.CALL_BANNER
    "island_all_apps" -> AutoScene.ISLAND
    "custom_status_bar" -> AutoScene.STATUS_BAR
    "universal_badge" -> AutoScene.BADGE
    "chat_bubbles" -> AutoScene.CHAT_BUBBLES
    "circle_to_search" -> AutoScene.SEARCH
    "unlock_third_party_launcher" -> AutoScene.LAUNCHER_UNLOCK
    "multi_freeform", "force_freeform_all" -> AutoScene.FREEFORM
    "recents_stealth" -> AutoScene.RECENTS
    "atom_workbench" -> AutoScene.WORKBENCH
    "clipboard_overlay" -> AutoScene.CLIPBOARD
    "vivo_privacy_control", "block_silent_reboot" -> AutoScene.PRIVACY
    "smartshot_keep_show_touches", "disable_flag_secure" -> AutoScene.SCREENSHOT
    "multi_audio_focus" -> AutoScene.AUDIO_FOCUS
    "disable_hdr_boost" -> AutoScene.HDR
    "strongauth_timeout" -> AutoScene.TIMER
    "block_vivo_ota" -> AutoScene.OTA_BLOCK
    "disable_bg_net_restrict", "unlock_cn_gms", "fcm_fix", "keep_accessibility" -> AutoScene.NETWORK
    else -> AutoScene.GENERIC
}

private const val PREVIEW_CYCLE_DURATION_MS = 5600

@Composable
fun AutoFeaturePreview(
    featureId: String,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    remember(ctx) { GameCubeSkin.warm(ctx); true }
    val originScene = remember(featureId) { originSceneFor(featureId) }
    if (originScene != null) {
        val assetsVersion = OriginPreviewAssets.version
        LaunchedEffect(ctx) { OriginPreviewAssets.load(ctx) }
        val lang = when (LocalAppStrings.current) {
            VietnameseStrings -> "vi"
            RussianStrings -> "ru"
            ChineseStrings, TraditionalChineseStrings -> "zh"
            else -> "en"
        }
        val clock = remember { SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date()) }
        val tm = rememberTextMeasurer()
        val transition = rememberInfiniteTransition(label = "auto_preview_origin")
        val phase = transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = PREVIEW_CYCLE_DURATION_MS, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "auto_preview_origin_phase",
        )
        Canvas(modifier = modifier) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f || assetsVersion < 0) return@Canvas
            drawOriginPreview(originScene, phase.value.coerceIn(0f, 0.9999f), w, h, tm, lang, clock)
        }
        return
    }
    val tm = rememberTextMeasurer()
    val scene = remember(featureId) { sceneFor(featureId) }
    val transition = rememberInfiniteTransition(label = "auto_preview")
    val phase = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = PREVIEW_CYCLE_DURATION_MS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "auto_preview_phase",
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val t = phase.value.coerceIn(0f, 0.9999f)
        drawScene(scene, t, w, h, tm)
    }
}

@OptIn(ExperimentalTextApi::class)
private fun DrawScope.label(
    tm: TextMeasurer,
    text: String,
    x: Float,
    y: Float,
    px: Float,
    color: Color,
    weight: FontWeight = FontWeight.SemiBold,
    mono: Boolean = false,
    italic: Boolean = false,
    center: Boolean = false,
    alpha: Float = 1f,
) {
    if (px <= 0.5f) return
    val style = TextStyle(
        color = color.copy(alpha = (color.alpha * alpha).coerceIn(0f, 1f)),
        fontSize = px.toSp(),
        fontWeight = weight,
        fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
        fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
    )
    val layout = tm.measure(AnnotatedString(text), style)
    val tx = if (center) x - layout.size.width / 2f else x
    drawText(layout, topLeft = Offset(tx, y))
}

private fun DrawScope.box(
    color: Color,
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    r: Float,
    alpha: Float = 1f,
) {
    if (w <= 0f || h <= 0f || alpha <= 0.001f) return
    drawRoundRect(
        color = color.copy(alpha = (color.alpha * alpha).coerceIn(0f, 1f)),
        topLeft = Offset(x, y),
        size = Size(w, h),
        cornerRadius = CornerRadius(r.coerceAtLeast(0f), r.coerceAtLeast(0f)),
    )
}

private fun DrawScope.outline(
    color: Color,
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    r: Float,
    stroke: Float,
    alpha: Float = 1f,
) {
    if (w <= 0f || h <= 0f || alpha <= 0.001f) return
    drawRoundRect(
        color = color.copy(alpha = (color.alpha * alpha).coerceIn(0f, 1f)),
        topLeft = Offset(x, y),
        size = Size(w, h),
        cornerRadius = CornerRadius(r.coerceAtLeast(0f), r.coerceAtLeast(0f)),
        style = Stroke(width = stroke.coerceAtLeast(1f)),
    )
}

private fun seg(t: Float, a: Float, b: Float): Float = ((t - a) / (b - a)).coerceIn(0f, 1f)

private fun easeOut(x: Float): Float {
    val v = 1f - x.coerceIn(0f, 1f)
    return 1f - v * v
}

private fun easeInOut(x: Float): Float {
    val v = x.coerceIn(0f, 1f)
    return if (v < 0.5f) 2f * v * v else 1f - (-2f * v + 2f).let { it * it } / 2f
}

private fun sine(t: Float, freq: Float = 1f, phase: Float = 0f): Float =
    sin((t * freq + phase) * 2.0 * PI).toFloat()

private fun wave01(t: Float, freq: Float = 1f, phase: Float = 0f): Float =
    0.5f + 0.5f * sine(t, freq, phase)

private fun DrawScope.pillBadge(
    tm: TextMeasurer,
    text: String,
    cx: Float,
    cy: Float,
    textPx: Float,
    active: Boolean,
    color: Color,
) {
    val hh = textPx * 1.5f
    val ww = textPx * (text.length * 0.75f + 1.6f)
    val alpha = if (active) 1f else 0.28f
    box(color, cx - ww / 2f, cy - hh / 2f, ww, hh, hh / 2f, alpha = 0.18f * alpha)
    outline(color, cx - ww / 2f, cy - hh / 2f, ww, hh, hh / 2f, stroke = 1.5f, alpha = alpha)
    label(tm, text, cx, cy - textPx * 0.62f, textPx, color, weight = FontWeight.Bold, mono = true, center = true, alpha = alpha)
}

private fun DrawScope.miniAppIcon(
    x: Float,
    y: Float,
    s: Float,
    color: Color,
    alpha: Float = 1f,
) {
    box(color, x, y, s, s, s * 0.26f, alpha = alpha)
    box(Color.White, x + s * 0.26f, y + s * 0.26f, s * 0.22f, s * 0.22f, s * 0.07f, alpha = 0.85f * alpha)
    box(Color.White, x + s * 0.52f, y + s * 0.52f, s * 0.22f, s * 0.22f, s * 0.07f, alpha = 0.85f * alpha)
}

private fun DrawScope.notificationCard(
    tm: TextMeasurer,
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    alpha: Float = 1f,
    accent: Color = C_BLUE,
    text: String = "Notification",
) {
    box(C_PANEL2, x, y, w, h, h * 0.22f, alpha = alpha)
    outline(C_STROKE, x, y, w, h, h * 0.22f, stroke = 1f, alpha = alpha)
    drawCircle(accent.copy(alpha = 0.9f * alpha), radius = h * 0.18f, center = Offset(x + h * 0.34f, y + h / 2f))
    label(tm, text, x + h * 0.62f, y + h * 0.18f, h * 0.30f, C_TEXT, alpha = alpha * 0.92f)
    box(Color.White, x + h * 0.62f, y + h * 0.62f, w * 0.42f, h * 0.10f, h * 0.05f, alpha = alpha * 0.16f)
}

private fun DrawScope.drawScene(
    scene: AutoScene,
    t: Float,
    w: Float,
    h: Float,
    tm: TextMeasurer,
) {
    // CRT preview: pure black screen with two white lines collapsing to the centre.
    if (scene == AutoScene.CRT) {
        drawRect(Color.Black)
        sceneCrt(t, w, h, tm)
        return
    }

    // Backdrop shared by every scene.
    drawRect(C_BG)
    drawCircle(
        color = C_BLUE.copy(alpha = 0.09f + 0.04f * wave01(t, 1f)),
        radius = h * 0.62f,
        center = Offset(w * (0.86f + 0.05f * sine(t, 1f)), h * 0.12f),
    )
    for (i in 1..4) {
        val y = h * i / 5f
        drawLine(Color.White.copy(alpha = 0.028f), Offset(0f, y), Offset(w, y), strokeWidth = 1f)
    }

    when (scene) {
        AutoScene.CRT -> sceneCrt(t, w, h, tm)
        AutoScene.GAMECUBE_UNLOCK -> sceneGameCubeUnlock(t, w, h, tm)
        AutoScene.GAMECUBE_TEMPS -> sceneGameCubeTemps(t, w, h, tm)
        AutoScene.GAMECUBE_PERF -> sceneGameCubePerf(t, w, h, tm)
        AutoScene.GAMECUBE_UGMP -> sceneGameCubeUgmp(t, w, h, tm)
        AutoScene.ROG_HUD -> sceneRogHud(t, w, h, tm)
        AutoScene.INSTALLER -> sceneInstaller(t, w, h, tm)
        AutoScene.CHARGE_BYPASS -> sceneChargeBypass(t, w, h, tm)
        AutoScene.PIN_PAD -> scenePinPad(t, w, h, tm)
        AutoScene.TOUCH -> sceneTouch(t, w, h, tm)
        AutoScene.WIFI_FLOW -> sceneWifiFlow(t, w, h, tm)
        AutoScene.NOTIF_HIDE -> sceneNotifHide(t, w, h, tm)
        AutoScene.FLASH_NOTIF -> sceneFlashNotif(t, w, h, tm)
        AutoScene.LOCK_NOTIF -> sceneLockNotif(t, w, h, tm)
        AutoScene.CALL_BANNER -> sceneCallBanner(t, w, h, tm)
        AutoScene.ISLAND -> sceneIsland(t, w, h, tm)
        AutoScene.STATUS_BAR -> sceneStatusBar(t, w, h, tm)
        AutoScene.BADGE -> sceneBadge(t, w, h, tm)
        AutoScene.CHAT_BUBBLES -> sceneChatBubbles(t, w, h, tm)
        AutoScene.SEARCH -> sceneSearch(t, w, h, tm)
        AutoScene.LAUNCHER_UNLOCK -> sceneLauncherUnlock(t, w, h, tm)
        AutoScene.FREEFORM -> sceneFreeform(t, w, h, tm)
        AutoScene.RECENTS -> sceneRecents(t, w, h, tm)
        AutoScene.WORKBENCH -> sceneWorkbench(t, w, h, tm)
        AutoScene.CLIPBOARD -> sceneClipboard(t, w, h, tm)
        AutoScene.PRIVACY -> scenePrivacy(t, w, h, tm)
        AutoScene.SCREENSHOT -> sceneScreenshot(t, w, h, tm)
        AutoScene.AUDIO_FOCUS -> sceneAudioFocus(t, w, h, tm)
        AutoScene.HDR -> sceneHdr(t, w, h, tm)
        AutoScene.TIMER -> sceneTimer(t, w, h, tm)
        AutoScene.OTA_BLOCK -> sceneOtaBlock(t, w, h, tm)
        AutoScene.NETWORK -> sceneNetwork(t, w, h, tm)
        AutoScene.GENERIC -> sceneGeneric(t, w, h, tm)
    }
}

/* ------------------------------------------------------------------------- */
/* Scenes                                                                     */
/* ------------------------------------------------------------------------- */

private val CRT_RED = Color(0xFFFF2D55)
private val CRT_CYAN = Color(0xFF00E5FF)

private fun DrawScope.sceneCrt(t: Float, w: Float, h: Float, tm: TextMeasurer) {
    val cx = w * 0.5f
    val cy = h * 0.5f

    val intro = easeOut(seg(t, 0.02f, 0.12f))
    val collapse = easeInOut(seg(t, 0.12f, 0.58f))
    val shrink = easeInOut(seg(t, 0.62f, 0.94f))
    val fade = 1f - easeInOut(seg(t, 0.66f, 0.94f))
    if (fade <= 0.001f) return

    val gap = h * 0.34f * (1f - collapse)
    val halfWidth = w * 0.5f * (0.92f - 0.86f * shrink) * (0.20f + 0.80f * intro)
    val thickness = maxOf(2.2f, h * 0.020f) * (0.70f + 0.30f * intro)
    val split = maxOf(1.5f, h * (0.010f + 0.016f * collapse)) * (0.85f + 0.15f * wave01(t, 2f))
    val brightness = (0.94f + 0.06f * wave01(t, 5f)) * fade

    if (gap > 0.75f) {
        drawCrtLine(cx, halfWidth, cy - gap, thickness, split, brightness)
        drawCrtLine(cx, halfWidth, cy + gap, thickness, split, brightness)
    } else {
        drawCrtLine(cx, halfWidth, cy, thickness, split, brightness)
    }
}

private fun DrawScope.drawCrtLine(
    cx: Float,
    halfWidth: Float,
    y: Float,
    thickness: Float,
    split: Float,
    alpha: Float,
) {
    if (alpha <= 0.001f || halfWidth <= 0.5f) return
    val x0 = cx - halfWidth
    val x1 = cx + halfWidth
    val splitX = split * 0.55f

    // Soft red/cyan bloom fringes.
    drawLine(
        color = CRT_RED.copy(alpha = 0.26f * alpha),
        start = Offset(x0 - splitX, y - split),
        end = Offset(x1 - splitX, y - split),
        strokeWidth = thickness * 4.6f,
        cap = StrokeCap.Round,
        blendMode = BlendMode.Screen,
    )
    drawLine(
        color = CRT_CYAN.copy(alpha = 0.26f * alpha),
        start = Offset(x0 + splitX, y + split),
        end = Offset(x1 + splitX, y + split),
        strokeWidth = thickness * 4.6f,
        cap = StrokeCap.Round,
        blendMode = BlendMode.Screen,
    )

    // Chromatic aberration: red channel shifted up-left, cyan shifted down-right.
    drawLine(
        color = CRT_RED.copy(alpha = 0.90f * alpha),
        start = Offset(x0 - splitX, y - split),
        end = Offset(x1 - splitX, y - split),
        strokeWidth = thickness * 0.95f,
        cap = StrokeCap.Round,
        blendMode = BlendMode.Screen,
    )
    drawLine(
        color = CRT_CYAN.copy(alpha = 0.90f * alpha),
        start = Offset(x0 + splitX, y + split),
        end = Offset(x1 + splitX, y + split),
        strokeWidth = thickness * 0.95f,
        cap = StrokeCap.Round,
        blendMode = BlendMode.Screen,
    )

    // White hot core with a soft halo.
    drawLine(
        color = Color.White.copy(alpha = 0.22f * alpha),
        start = Offset(x0, y),
        end = Offset(x1, y),
        strokeWidth = thickness * 3.4f,
        cap = StrokeCap.Round,
        blendMode = BlendMode.Screen,
    )
    drawLine(
        color = Color.White.copy(alpha = 0.97f * alpha),
        start = Offset(x0, y),
        end = Offset(x1, y),
        strokeWidth = thickness,
        cap = StrokeCap.Round,
    )
}

private fun DrawScope.sceneGameCubeUnlock(t: Float, w: Float, h: Float, tm: TextMeasurer) {
    box(C_PANEL, w * 0.08f, h * 0.14f, w * 0.84f, h * 0.72f, h * 0.06f)
    outline(C_STROKE, w * 0.08f, h * 0.14f, w * 0.84f, h * 0.72f, h * 0.06f, 1.5f)

    // Stylised game scene on the left.
    val gx = w * 0.14f
    val gy = h * 0.23f
    val gw = w * 0.36f
    val gh = h * 0.44f
    box(C_WELL, gx, gy, gw, gh, h * 0.03f)
    drawCircle(C_CYAN.copy(alpha = 0.22f), radius = gh * 0.26f, center = Offset(gx + gw * 0.72f, gy + gh * 0.30f))
    val hills = Path().apply {
        moveTo(gx, gy + gh)
        lineTo(gx + gw * 0.30f, gy + gh * 0.58f)
        lineTo(gx + gw * 0.58f, gy + gh * 0.80f)
        lineTo(gx + gw, gy + gh * 0.50f)
        lineTo(gx + gw, gy + gh)
        close()
    }
    drawPath(hills, C_BLUE.copy(alpha = 0.24f))

    // Performance overlay on the right.
    val prog = easeOut(seg(t, 0.08f, 0.72f))
    val fps = (60 + 84 * prog).roundToInt()
    val px = w * 0.56f
    val py = h * 0.21f
    val pw = w * 0.30f
    val ph = h * 0.46f
    box(C_PANEL2, px, py, pw, ph, h * 0.035f)
    outline(C_STROKE, px, py, pw, ph, h * 0.035f, 1.5f)
    label(tm, "FPS", px + pw / 2f, py + ph * 0.08f, h * 0.055f, C_MUTED, mono = true, center = true)
    label(
        tm,
        fps.toString(),
        px + pw / 2f,
        py + ph * 0.21f,
        h * 0.20f,
        if (prog > 0.86f) C_GREEN else C_BLUE,
        weight = FontWeight.Bold,
        mono = true,
        center = true,
    )
    val barX = px + pw * 0.15f
    val barY = py + ph * 0.64f
    val barW = pw * 0.70f
    val barH = h * 0.040f
    box(C_WELL, barX, barY, barW, barH, barH / 2f)
    box(if (prog > 0.86f) C_GREEN else C_BLUE, barX, barY, barW * (0.42f + 0.58f * prog), barH, barH / 2f)

    val active = t in 0.42f..0.92f
    pillBadge(tm, "FI", w * 0.21f, h * 0.73f, h * 0.05f, active, C_VIOLET)
    pillBadge(tm, "SR 1.5K", w * 0.41f, h * 0.73f, h * 0.05f, active, C_CYAN)
    label(tm, "60 → 144", w * 0.5f, h * 0.085f, h * 0.06f, C_MUTED, mono = true, center = true)
}

/* ------------------------------------------------------------------------- */
/* GameCube side-panel scenes (temperatures & performance stats)             */
/* ------------------------------------------------------------------------- */

private val GC_YELLOW = Color(0xFFF6C945)
private val GC_BLUE = Color(0xFF5BC8F5)
private val GC_AMBER = Color(0xFFF5A623)
private val GC_PANEL = Color(0xE8121419)
private val GC_RAIL = Color(0xE60E1014)
private val GC_TEXT = Color(0xFFF2F5F8)
private val GC_MUTED = Color(0xFF98A2AE)

private data class GcLayout(
    val px: Float,
    val py: Float,
    val pw: Float,
    val ph: Float,
    val pad: Float,
)

private fun DrawScope.gcBackdrop(t: Float, w: Float, h: Float) {
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xFF1A353F), Color(0xFF15342C), Color(0xFF0D1A14)),
            startY = 0f,
            endY = h,
        ),
        size = Size(w, h),
    )
    drawCircle(
        color = GC_BLUE.copy(alpha = 0.10f + 0.03f * wave01(t, 1f)),
        radius = h * 0.55f,
        center = Offset(w * 0.78f, h * 0.08f),
    )
    val hills = Path().apply {
        moveTo(0f, h * 0.84f)
        lineTo(w * 0.20f, h * 0.60f)
        lineTo(w * 0.42f, h * 0.78f)
        lineTo(w * 0.68f, h * 0.54f)
        lineTo(w, h * 0.72f)
        lineTo(w, h)
        lineTo(0f, h)
        close()
    }
    drawPath(hills, Color(0xFF0E231C).copy(alpha = 0.72f))
    drawCircle(Color(0xFF102A22).copy(alpha = 0.62f), radius = h * 0.30f, center = Offset(w * 0.88f, h * 0.44f))
    drawCircle(Color(0xFF0D241D).copy(alpha = 0.72f), radius = h * 0.36f, center = Offset(w * 0.05f, h * 0.52f))
    drawRect(Color.Black.copy(alpha = 0.18f), size = Size(w, h))
}

private fun DrawScope.gcSidebar(t: Float, x: Float, y: Float, w: Float, h: Float, activeTab: Int) {
    val cx = x + w * 0.5f
    val active = GC_YELLOW
    val inactive = Color(0xFF9AA3AD)
    val stroke = maxOf(1.4f, w * 0.065f)

    // Gauge / performance tab.
    val gaugeCy = y + h * 0.15f
    val gr = w * 0.27f
    val gaugeColor = if (activeTab == 0) active else inactive
    drawArc(
        color = gaugeColor,
        startAngle = -210f,
        sweepAngle = 240f,
        useCenter = false,
        topLeft = Offset(cx - gr, gaugeCy - gr),
        size = Size(gr * 2f, gr * 2f),
        style = Stroke(width = stroke, cap = StrokeCap.Round),
    )
    val needleAng = Math.toRadians(-50.0 + 18.0 * sine(t, 1f))
    val needleLen = gr * 0.72f
    drawLine(
        color = gaugeColor,
        start = Offset(cx, gaugeCy + gr * 0.10f),
        end = Offset(
            cx + (kotlin.math.cos(needleAng) * needleLen).toFloat(),
            gaugeCy + gr * 0.10f + (kotlin.math.sin(needleAng) * needleLen).toFloat(),
        ),
        strokeWidth = stroke,
        cap = StrokeCap.Round,
    )
    drawCircle(gaugeColor, radius = stroke * 0.8f, center = Offset(cx, gaugeCy + gr * 0.10f))
    // Wrapped caption bars under the active tab icon.
    val barColor = if (activeTab == 0) active else inactive
    val barAlpha = if (activeTab == 0) 0.85f else 0.35f
    for (i in 0..2) {
        val bw = w * when (i) {
            0 -> 0.50f
            1 -> 0.42f
            else -> 0.30f
        }
        box(
            barColor.copy(alpha = (barAlpha - i * 0.12f).coerceAtLeast(0.15f)),
            cx - bw / 2f,
            gaugeCy + gr + h * (0.040f + i * 0.024f),
            bw,
            maxOf(1.4f, h * 0.012f),
            h * 0.006f,
        )
    }

    // Gamepad tab.
    val padCy = y + h * 0.47f
    val padW = w * 0.56f
    val padH = padW * 0.62f
    val padColor = if (activeTab == 1) active else inactive
    outline(padColor, cx - padW / 2f, padCy - padH / 2f, padW, padH, padH * 0.45f, stroke)
    drawLine(padColor, Offset(cx - padW * 0.22f, padCy), Offset(cx - padW * 0.04f, padCy), stroke, StrokeCap.Round)
    drawLine(padColor, Offset(cx - padW * 0.13f, padCy - padH * 0.18f), Offset(cx - padW * 0.13f, padCy + padH * 0.18f), stroke, StrokeCap.Round)
    drawCircle(padColor, radius = maxOf(1.2f, w * 0.045f), center = Offset(cx + padW * 0.16f, padCy - padH * 0.12f))
    drawCircle(padColor, radius = maxOf(1.2f, w * 0.045f), center = Offset(cx + padW * 0.28f, padCy + padH * 0.10f))

    // Divider + pencil tab.
    drawLine(Color.White.copy(alpha = 0.14f), Offset(cx - w * 0.22f, y + h * 0.64f), Offset(cx + w * 0.22f, y + h * 0.64f), 1f)
    val penCy = y + h * 0.77f
    val penColor = if (activeTab == 2) active else Color(0xFFD7DCE2)
    drawCircle(Color.White.copy(alpha = 0.12f), radius = w * 0.27f, center = Offset(cx, penCy))
    drawLine(
        penColor,
        Offset(cx - w * 0.12f, penCy + w * 0.12f),
        Offset(cx + w * 0.13f, penCy - w * 0.13f),
        maxOf(1.6f, w * 0.085f),
        StrokeCap.Round,
    )
    drawLine(
        penColor,
        Offset(cx - w * 0.16f, penCy + w * 0.16f),
        Offset(cx - w * 0.08f, penCy + w * 0.08f),
        maxOf(1.1f, w * 0.05f),
        StrokeCap.Round,
    )
}

private fun DrawScope.gcPanelFrame(t: Float, w: Float, h: Float, activeTab: Int = 0): GcLayout {
    gcBackdrop(t, w, h)
    val top = h * 0.06f
    val ph = h * 0.88f
    val railX = w * 0.045f
    val railW = maxOf(w * 0.075f, ph * 0.13f)
    val px = railX + railW + w * 0.014f
    val pw = w * 0.955f - px

    box(GC_RAIL, railX, top, railW, ph, ph * 0.11f)
    outline(Color.White.copy(alpha = 0.07f), railX, top, railW, ph, ph * 0.11f, maxOf(1f, ph * 0.005f))
    gcSidebar(t, railX, top, railW, ph, activeTab)

    box(GC_PANEL, px, top, pw, ph, ph * 0.10f)
    outline(Color.White.copy(alpha = 0.09f), px, top, pw, ph, ph * 0.10f, maxOf(1f, ph * 0.005f))
    return GcLayout(px, top, pw, ph, pw * 0.065f)
}

private fun DrawScope.gcRing(
    tm: TextMeasurer,
    cx: Float,
    cy: Float,
    r: Float,
    fraction: Float,
    value: String,
    unit: String,
    alpha: Float = 1f,
) {
    val stroke = maxOf(2f, r * 0.17f)
    val sweep = 240f * fraction.coerceIn(0f, 1f)
    drawCircle(
        color = Color.White.copy(alpha = 0.09f * alpha),
        radius = r,
        center = Offset(cx, cy),
        style = Stroke(width = stroke),
    )
    drawArc(
        color = GC_BLUE.copy(alpha = 0.22f * alpha),
        startAngle = -210f,
        sweepAngle = sweep,
        useCenter = false,
        topLeft = Offset(cx - r, cy - r),
        size = Size(r * 2f, r * 2f),
        style = Stroke(width = stroke * 1.9f, cap = StrokeCap.Round),
        blendMode = BlendMode.Screen,
    )
    drawArc(
        color = GC_BLUE.copy(alpha = 0.95f * alpha),
        startAngle = -210f,
        sweepAngle = sweep,
        useCenter = false,
        topLeft = Offset(cx - r, cy - r),
        size = Size(r * 2f, r * 2f),
        style = Stroke(width = stroke, cap = StrokeCap.Round),
    )
    label(tm, value, cx, cy - r * 0.70f, r * 0.72f, Color.White.copy(alpha = 0.96f * alpha), weight = FontWeight.SemiBold, center = true)
    label(tm, unit, cx, cy + r * 0.22f, r * 0.40f, GC_MUTED.copy(alpha = 0.95f * alpha), weight = FontWeight.Normal, center = true)
}

private fun DrawScope.gcStatsColumns(
    tm: TextMeasurer,
    x: Float,
    cy: Float,
    w: Float,
    canvasH: Float,
    fps: Int,
) {
    val cols = listOf("0.0h" to "Play time", fps.toString() to "FPS", "88%" to "Battery")
    val colW = w / cols.size.toFloat()
    val valuePx = canvasH * 0.058f
    val captionPx = canvasH * 0.040f
    cols.forEachIndexed { i, (value, caption) ->
        val cx = x + colW * (i + 0.5f)
        label(tm, value, cx, cy - canvasH * 0.070f, valuePx, Color.White.copy(alpha = 0.95f), weight = FontWeight.SemiBold, center = true)
        label(tm, caption, cx, cy + canvasH * 0.014f, captionPx, GC_MUTED, weight = FontWeight.Normal, center = true)
    }
}

private fun DrawScope.gcModeChips(
    tm: TextMeasurer,
    t: Float,
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    canvasH: Float,
) {
    val gap = w * 0.02f
    val w1 = w * 0.40f
    val w2 = w * 0.28f
    val w3 = w - w1 - w2 - 2f * gap
    val r = h / 2f
    val fs = minOf(h * 0.46f, canvasH * 0.042f)

    box(Color.White.copy(alpha = 0.07f), x, y, w1, h, r)
    outline(Color.White.copy(alpha = 0.08f), x, y, w1, h, r, 1f)
    label(tm, "Energy save", x + w1 / 2f, y + h / 2f - fs * 0.62f, fs, GC_MUTED, weight = FontWeight.Normal, center = true)

    val bx = x + w1 + gap
    val glow = 0.16f + 0.14f * wave01(t, 1f)
    outline(GC_BLUE.copy(alpha = glow), bx - 1f, y - 1f, w2 + 2f, h + 2f, r + 1f, maxOf(3f, h * 0.10f))
    box(Color(0xFF9EDCFA), bx, y, w2, h, r)
    label(tm, "Balance", bx + w2 / 2f, y + h / 2f - fs * 0.62f, fs, Color(0xFF0C1D2A), weight = FontWeight.Bold, center = true)

    val mx = bx + w2 + gap
    box(Color.White.copy(alpha = 0.07f), mx, y, w3, h, r)
    outline(Color.White.copy(alpha = 0.08f), mx, y, w3, h, r, 1f)
    label(tm, "MONSTER", mx + w3 / 2f, y + h / 2f - fs * 0.62f, fs * 0.88f, Color(0xFFF3F5F7), weight = FontWeight.Bold, italic = true, center = true)
}

private fun oneDecimal(v: Float): String = ((v * 10f).roundToInt() / 10f).toString()

private fun DrawScope.gcTempPill(
    tm: TextMeasurer,
    t: Float,
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    canvasH: Float,
    text: String,
    phase: Float,
) {
    val pulse = 0.50f + 0.50f * wave01(t, 1f, phase)
    val r = h / 2f
    outline(GC_AMBER.copy(alpha = 0.12f + 0.18f * pulse), x - 1f, y - 1f, w + 2f, h + 2f, r + 1f, maxOf(3f, h * 0.11f))
    box(GC_AMBER.copy(alpha = 0.10f + 0.05f * pulse), x, y, w, h, r)
    outline(GC_AMBER, x, y, w, h, r, maxOf(1.8f, h * 0.055f))
    val fs = minOf(h * 0.44f, canvasH * 0.047f)
    label(tm, text, x + w / 2f, y + h / 2f - fs * 0.62f, fs, Color(0xFFFFC768), weight = FontWeight.SemiBold, center = true)
}

private fun DrawScope.gcGrid(x: Float, y: Float, w: Float, h: Float, rows: Int, cols: Int) {
    for (i in 1 until rows) {
        val gy = y + h * i / rows.toFloat()
        drawLine(Color.White.copy(alpha = 0.055f), Offset(x + w * 0.03f, gy), Offset(x + w * 0.97f, gy), 1f)
    }
    for (i in 1 until cols) {
        val gx = x + w * i / cols.toFloat()
        drawLine(Color.White.copy(alpha = 0.04f), Offset(gx, y + h * 0.05f), Offset(gx, y + h * 0.95f), 1f)
    }
}

private fun DrawScope.gcTempGraph(
    t: Float,
    tm: TextMeasurer,
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    canvasH: Float,
) {
    val r = h * 0.15f
    box(Color(0x66090C10), x, y, w, h, r)
    outline(Color.White.copy(alpha = 0.09f), x, y, w, h, r, 1.2f)
    gcGrid(x, y, w, h, rows = 4, cols = 6)

    val padX = w * 0.05f
    val gw = w * 0.90f
    val topY = y + h * 0.24f
    val botY = y + h * 0.88f
    val cpuPath = Path()
    val batPath = Path()
    val n = 44
    for (i in 0..n) {
        val fx = i / n.toFloat()
        val px = x + padX + gw * fx
        val cpuN = 0.42f +
            0.16f * sin((fx * 5.0 + t).toDouble() * 2.0 * PI).toFloat() +
            0.06f * sin((fx * 13.0 - t * 2.0).toDouble() * 2.0 * PI).toFloat()
        val batN = 0.72f +
            0.09f * sin((fx * 4.0 + t * 0.8).toDouble() * 2.0 * PI).toFloat() +
            0.04f * sin((fx * 11.0 + t).toDouble() * 2.0 * PI).toFloat()
        val cpuY = topY + (botY - topY) * cpuN.coerceIn(0.05f, 0.95f)
        val batY = topY + (botY - topY) * batN.coerceIn(0.05f, 0.95f)
        if (i == 0) {
            cpuPath.moveTo(px, cpuY)
            batPath.moveTo(px, batY)
        } else {
            cpuPath.lineTo(px, cpuY)
            batPath.lineTo(px, batY)
        }
    }
    val lineW = maxOf(1.8f, h * 0.032f)
    val glowW = maxOf(4.5f, h * 0.085f)
    drawPath(batPath, GC_BLUE.copy(alpha = 0.22f), style = Stroke(glowW, cap = StrokeCap.Round), blendMode = BlendMode.Screen)
    drawPath(batPath, GC_BLUE, style = Stroke(lineW, cap = StrokeCap.Round))
    drawPath(cpuPath, GC_AMBER.copy(alpha = 0.22f), style = Stroke(glowW, cap = StrokeCap.Round), blendMode = BlendMode.Screen)
    drawPath(cpuPath, GC_AMBER, style = Stroke(lineW, cap = StrokeCap.Round))

    // Sliding cursor bar, like the stock GameCube graph.
    val mx = x + padX + gw * (0.80f + 0.03f * sine(t, 1f))
    drawLine(
        color = Color(0xFF39A9FF).copy(alpha = 0.80f),
        start = Offset(mx, y + h * 0.12f),
        end = Offset(mx, y + h * 0.88f),
        strokeWidth = maxOf(1.6f, h * 0.028f),
        cap = StrokeCap.Round,
    )

    // Legend.
    val fs = canvasH * 0.038f
    val lx = x + w * 0.045f
    val ly = y + h * 0.06f
    drawCircle(GC_AMBER, radius = fs * 0.30f, center = Offset(lx + fs * 0.3f, ly + fs * 0.65f))
    label(tm, "CPU", lx + fs * 0.85f, ly, fs, GC_MUTED, weight = FontWeight.Normal)
    val lx2 = lx + fs * 3.6f
    drawCircle(GC_BLUE, radius = fs * 0.30f, center = Offset(lx2 + fs * 0.3f, ly + fs * 0.65f))
    label(tm, "BAT", lx2 + fs * 0.85f, ly, fs, GC_MUTED, weight = FontWeight.Normal)
}

private fun DrawScope.gcFpsGraph(
    t: Float,
    tm: TextMeasurer,
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    canvasH: Float,
) {
    val r = h * 0.13f
    box(Color(0x66090C10), x, y, w, h, r)
    outline(Color.White.copy(alpha = 0.09f), x, y, w, h, r, 1.2f)
    gcGrid(x, y, w, h, rows = 4, cols = 6)

    val padX = w * 0.045f
    val gw = w * 0.91f
    val topY = y + h * 0.34f
    val botY = y + h * 0.86f
    fun valueAt(fx: Float): Float {
        val base = 0.58f +
            0.22f * sin((fx * 4.5 + t).toDouble() * 2.0 * PI).toFloat() +
            0.10f * sin((fx * 11.0 - t * 2.0).toDouble() * 2.0 * PI).toFloat()
        return base.coerceIn(0.06f, 1f)
    }
    val line = Path()
    val area = Path()
    val n = 46
    area.moveTo(x + padX, botY)
    for (i in 0..n) {
        val fx = i / n.toFloat()
        val px = x + padX + gw * fx
        val py = botY - (botY - topY) * valueAt(fx)
        if (i == 0) line.moveTo(px, py) else line.lineTo(px, py)
        area.lineTo(px, py)
    }
    area.lineTo(x + padX + gw, botY)
    area.close()
    drawPath(
        path = area,
        brush = Brush.verticalGradient(
            colors = listOf(GC_BLUE.copy(alpha = 0.26f), GC_BLUE.copy(alpha = 0.02f)),
            startY = topY,
            endY = botY,
        ),
    )
    val lineW = maxOf(2f, h * 0.036f)
    drawPath(line, GC_BLUE.copy(alpha = 0.24f), style = Stroke(maxOf(5f, h * 0.095f), cap = StrokeCap.Round), blendMode = BlendMode.Screen)
    drawPath(line, GC_BLUE, style = Stroke(lineW, cap = StrokeCap.Round))

    // Right-edge marker bar + live end point.
    val mx = x + padX + gw * 0.93f
    drawLine(
        color = Color(0xFF39A9FF).copy(alpha = 0.85f),
        start = Offset(mx, topY - h * 0.06f),
        end = Offset(mx, botY),
        strokeWidth = maxOf(2.2f, h * 0.055f),
        cap = StrokeCap.Round,
    )
    val endX = x + padX + gw
    val endY = botY - (botY - topY) * valueAt(1f)
    drawCircle(GC_BLUE.copy(alpha = 0.28f), radius = maxOf(5f, h * 0.10f), center = Offset(endX, endY))
    drawCircle(Color.White, radius = maxOf(2f, h * 0.036f), center = Offset(endX, endY))

    // Live readout.
    val fs = canvasH * 0.040f
    label(tm, "FPS", x + w * 0.045f, y + h * 0.07f, fs, GC_MUTED, weight = FontWeight.Normal)
    val liveFps = 56 + (wave01(t, 1f) * 4f).roundToInt()
    label(tm, liveFps.toString(), x + w * 0.045f + fs * 2.2f, y + h * 0.04f, fs * 1.5f, GC_TEXT, weight = FontWeight.SemiBold)
}

private fun DrawScope.gcSlider(t: Float, x: Float, y: Float, w: Float, canvasH: Float) {
    val trackH = maxOf(2.5f, canvasH * 0.010f)
    val knobR = maxOf(5f, canvasH * 0.028f)
    val frac = 0.55f + 0.04f * sine(t, 1f)
    box(Color.White.copy(alpha = 0.18f), x, y - trackH / 2f, w, trackH, trackH / 2f)
    box(Color.White.copy(alpha = 0.55f), x, y - trackH / 2f, w * frac, trackH, trackH / 2f)
    val kx = x + w * frac
    drawCircle(GC_YELLOW.copy(alpha = 0.22f), radius = knobR * 1.9f, center = Offset(kx, y))
    drawCircle(GC_YELLOW, radius = knobR, center = Offset(kx, y), style = Stroke(width = knobR * 0.55f))
    drawCircle(Color(0xFF14171C), radius = knobR * 0.55f, center = Offset(kx, y))
}

private fun DrawScope.sceneGameCubeTemps(t: Float, w: Float, h: Float, tm: TextMeasurer) {
    val g = gcPanelFrame(t, w, h, activeTab = 0)
    val px = g.px
    val py = g.py
    val pw = g.pw
    val ph = g.ph
    val pad = g.pad

    // Top rings + stats.
    val ringR = ph * 0.095f
    val ringCy = py + ph * 0.185f
    val ring1Cx = px + pad + ringR
    val ring2Cx = ring1Cx + ringR * 2f + ringR * 0.75f
    gcRing(tm, ring1Cx, ringCy, ringR, 0.62f + 0.06f * sine(t, 1f), "2,57", "GHz")
    gcRing(tm, ring2Cx, ringCy, ringR, 0.48f + 0.05f * sine(t, 1f, 0.35f), "770", "MHz")
    // Real KPL skin frames (UGMP assets, used with author permission)
    val ringD = ringR * 2.2f
    drawSkinFrame("cpu", t, 60, ring1Cx - ringD / 2f, ringCy - ringD / 2f, ringD, ringD, 0.95f)
    drawSkinFrame("gpu", t, 60, ring2Cx - ringD / 2f, ringCy - ringD / 2f, ringD, ringD, 0.95f)
    val statsX = ring2Cx + ringR + pw * 0.05f
    val statsW = px + pw - pad - statsX
    if (statsW > pw * 0.25f) {
        val fps = 60 + (sine(t, 2f) * 2f).roundToInt()
        gcStatsColumns(tm, statsX, ringCy, statsW, h, fps)
    }

    // Mode chips.
    gcModeChips(tm, t, px + pad, py + ph * 0.345f, pw - 2f * pad, ph * 0.105f, h)

    // Temperature pills (feature highlight).
    val cpuTemp = 45.1f + 1.1f * sine(t, 1f, 0.10f)
    val batTemp = 35.7f + 0.6f * sine(t, 1f, 0.45f)
    val pillsY = py + ph * 0.475f
    val pillsH = ph * 0.115f
    val pillsW = pw - 2f * pad
    val pillGap = pillsW * 0.035f
    val pillW = (pillsW - pillGap) / 2f
    gcTempPill(tm, t, px + pad, pillsY, pillW, pillsH, h, "CPU ${oneDecimal(cpuTemp)}°C", 0f)
    gcTempPill(tm, t, px + pad + pillW + pillGap, pillsY, pillW, pillsH, h, "Battery ${oneDecimal(batTemp)}°C", 0.45f)

    // Temperature history graph.
    val gx = px + pad
    val gy = py + ph * 0.625f
    val gw = pw - 2f * pad
    val gh = py + ph * 0.925f - gy
    gcTempGraph(t, tm, gx, gy, gw, gh, h)
}

private fun DrawScope.sceneGameCubePerf(t: Float, w: Float, h: Float, tm: TextMeasurer) {
    val g = gcPanelFrame(t, w, h, activeTab = 0)
    val px = g.px
    val py = g.py
    val pw = g.pw
    val ph = g.ph
    val pad = g.pad

    // Top rings + stats.
    val ringR = ph * 0.088f
    val ringCy = py + ph * 0.170f
    val ring1Cx = px + pad + ringR
    val ring2Cx = ring1Cx + ringR * 2f + ringR * 0.70f
    gcRing(tm, ring1Cx, ringCy, ringR, 0.66f + 0.07f * sine(t, 1f), "2,57", "GHz")
    gcRing(tm, ring2Cx, ringCy, ringR, 0.52f + 0.06f * sine(t, 1f, 0.35f), "770", "MHz")
    // Real KPL skin frames (UGMP assets, used with author permission)
    val ringD = ringR * 2.2f
    drawSkinFrame("cpu", t, 60, ring1Cx - ringD / 2f, ringCy - ringD / 2f, ringD, ringD, 0.95f)
    drawSkinFrame("gpu", t, 60, ring2Cx - ringD / 2f, ringCy - ringD / 2f, ringD, ringD, 0.95f)
    val statsX = ring2Cx + ringR + pw * 0.05f
    val statsW = px + pw - pad - statsX
    val liveFps = 58 + (wave01(t, 1f) * 3f).roundToInt()
    if (statsW > pw * 0.25f) {
        gcStatsColumns(tm, statsX, ringCy, statsW, h, liveFps)
    }

    // Mode chips.
    gcModeChips(tm, t, px + pad, py + ph * 0.300f, pw - 2f * pad, ph * 0.095f, h)

    // FPS graph.
    val gx = px + pad
    val gy = py + ph * 0.425f
    val gw = pw - 2f * pad
    val gh = ph * 0.265f
    gcFpsGraph(t, tm, gx, gy, gw, gh, h)

    // Session stats lines.
    val avgFps = 60 + (sine(t, 1f) * 2f).roundToInt()
    val minFps = 42 + (wave01(t, 1f) * 5f).roundToInt()
    val lowFps = 38 + (wave01(t, 1f, 0.30f) * 4f).roundToInt()
    val ping = 6 + (wave01(t, 2f) * 2f).roundToInt()
    val currentMa = 467 + (sine(t, 1f) * 38f).roundToInt()
    val linePx = h * 0.042f
    label(tm, "FPS avg $avgFps · min $minFps · 1% low $lowFps", gx, py + ph * 0.725f, linePx, GC_TEXT, weight = FontWeight.Normal, alpha = 0.94f)
    label(tm, "Ping $ping ms · -$currentMa mA", gx, py + ph * 0.790f, linePx, GC_TEXT, weight = FontWeight.Normal, alpha = 0.88f)
    label(tm, "RAM 869 MB · free 3.5 GB", gx, py + ph * 0.855f, linePx, GC_MUTED, weight = FontWeight.Normal, alpha = 0.96f)

    // Bottom refresh-rate slider.
    gcSlider(t, gx, py + ph * 0.940f, gw, h)
}

private fun DrawScope.sceneGameCubeUgmp(t: Float, w: Float, h: Float, tm: TextMeasurer) {
    val g = gcPanelFrame(t, w, h, activeTab = 0)
    val px = g.px
    val py = g.py
    val pw = g.pw
    val ph = g.ph
    val pad = g.pad
    val innerX = px + pad
    val innerW = pw - 2f * pad

    // Monster+ is the featured mode for most of the loop; briefly showcase plain Monster.
    val monsterPlusActive = t < 0.72f
    val activeMode = if (monsterPlusActive) 3 else 2

    // Header: animated light effect + product title + KPL badge.
    val headY = py + ph * 0.035f
    val headH = ph * 0.105f
    val glowName = if (monsterPlusActive) "ic_performance_mode_monster_plus_light_effect" else "ic_performance_mode_monster_light_effect"
    drawSkin(glowName, innerX, headY, headH * 276f / 72f, headH, 0.55f + 0.35f * wave01(t, 2f))
    val titlePx = minOf(headH * 0.58f, h * 0.060f)
    label(tm, "Ultra Game Mode Plus", innerX + headH * 1.35f, headY + headH * 0.16f, titlePx, GC_TEXT, weight = FontWeight.SemiBold)
    val badgePx = minOf(headH * 0.34f, h * 0.036f)
    val badgeText = "KPL v7.4"
    val badgeCx = innerX + innerW - badgePx * (badgeText.length * 0.75f + 1.6f) / 2f
    pillBadge(tm, badgeText, badgeCx, headY + headH * 0.48f, badgePx, active = true, color = Color(0xFFA78BFA))

    // Four performance mode tiles (Power save / Balance / MONSTER / MONSTER+).
    val modeGap = innerW * 0.022f
    val modeW = (innerW - 3f * modeGap) / 4f
    val modeH = minOf(modeW * 120f / 276f, ph * 0.155f).coerceAtLeast(ph * 0.085f)
    val modeY = py + ph * 0.175f
    val modeBgs = listOf(
        "performance_mode_power_saving_button_bg",
        "performance_mode_balance_button_bg",
        "performance_mode_monster_button_bg",
        "performance_mode_monster_plus_button_bg",
    )
    val modeLabels = listOf("Power save", "Balance", "MONSTER", "MONSTER+")
    val modeGlows = listOf(
        "ic_performance_mode_power_saving_light_effect",
        "ic_performance_mode_balance_light_effect",
        "ic_performance_mode_monster_light_effect",
        "ic_performance_mode_monster_plus_light_effect",
    )
    val modePx = minOf(modeH * 0.30f, h * 0.032f)
    for (i in 0 until 4) {
        val mx = innerX + (modeW + modeGap) * i
        val selected = i == activeMode
        val selAlpha = if (selected) 1f else 0.55f
        if (selected) {
            val glowW = modeW * 1.14f
            val glowH = modeH * 0.60f
            drawSkin(modeGlows[i], mx - (glowW - modeW) / 2f, modeY - (glowH - modeH) / 2f, glowW, glowH, 0.45f + 0.35f * wave01(t, 2f))
        }
        drawSkin(modeBgs[i], mx, modeY, modeW, modeH, selAlpha)
        if (i >= 2) {
            val txtName = when (i) {
                2 -> if (selected) "ic_performance_monster_text_selected" else "ic_performance_monster_text_unselected"
                else -> if (selected) "ic_performance_monster_plus_text_selected" else "ic_performance_monster_plus_text_unselected"
            }
            drawSkin(txtName, mx, modeY, modeW, modeH, if (selected) 1f else 0.72f)
        } else {
            label(
                tm,
                modeLabels[i],
                mx + modeW / 2f,
                modeY + modeH * 0.5f - modePx * 0.62f,
                modePx,
                if (selected) Color.White else GC_MUTED,
                weight = if (selected) FontWeight.Bold else FontWeight.Normal,
                center = true,
            )
        }
        if (selected) {
            outline(GC_YELLOW.copy(alpha = 0.55f + 0.25f * wave01(t, 2f)), mx, modeY, modeW, modeH, modeH * 0.22f, maxOf(1.6f, modeH * 0.05f))
        }
    }

    // Feature toggles row with real KPL icons from UGMP.
    val featY = py + ph * 0.420f
    val featGap = innerW * 0.022f
    val featW = (innerW - 3f * featGap) / 4f
    val featH = ph * 0.385f
    val featIconsOn = listOf("ic_esports_mode_on", "ic_frame_interpolation_on", "ic_game_super_resolution_on", "ic_game_light_effect_on")
    val featIconsOff = listOf("ic_esports_mode_off", "ic_frame_interpolation_off", "ic_game_super_resolution_off", "ic_game_light_effect_off")
    val featLabels = listOf("eSports", "Frame Interp.", "Super Res.", "Light FX")
    val iconD = minOf(featW * 0.62f, featH * 0.58f)
    val featPx = minOf(featW * 0.13f, h * 0.040f)
    for (i in 0 until 4) {
        val fx = innerX + (featW + featGap) * i
        val on = wave01(t, 1f, i * 0.21f) > 0.28f
        box(Color(0xFF0A0E13), fx, featY, featW, featH, featH * 0.16f)
        outline(if (on) GC_BLUE.copy(alpha = 0.45f + 0.25f * wave01(t, 2f, i * 0.17f)) else Color.White.copy(alpha = 0.08f), fx, featY, featW, featH, featH * 0.16f, maxOf(1.2f, h * 0.004f))
        val icx = fx + featW / 2f - iconD / 2f
        val icy = featY + featH * 0.14f
        if (on) {
            drawCircle(GC_BLUE.copy(alpha = 0.16f + 0.10f * wave01(t, 2f, i * 0.17f)), radius = iconD * 0.62f, center = Offset(fx + featW / 2f, icy + iconD / 2f))
        }
        drawSkin(if (on) featIconsOn[i] else featIconsOff[i], icx, icy, iconD, iconD, if (on) 1f else 0.62f)
        label(tm, featLabels[i], fx + featW / 2f, icy + iconD + (featH - (icy - featY) - iconD) * 0.22f, featPx, if (on) GC_TEXT else GC_MUTED, weight = FontWeight.Medium, center = true)
    }

    // KPL shift bar footer.
    val barY = py + ph * 0.855f
    val barH = ph * 0.095f
    drawSkin("performance_mode_shift_bar_border_bg", innerX, barY, innerW, barH, 0.92f)
    val statusPx = minOf(barH * 0.40f, h * 0.036f)
    label(
        tm,
        if (monsterPlusActive) "MONSTER+ · 144 Hz · KPL skin" else "MONSTER · 120 Hz · KPL skin",
        innerX + innerW / 2f,
        barY + barH * 0.5f - statusPx * 0.64f,
        statusPx,
        if (monsterPlusActive) GC_YELLOW else GC_TEXT,
        weight = FontWeight.SemiBold,
        center = true,
    )
}

private fun DrawScope.sceneRogHud(t: Float, w: Float, h: Float, tm: TextMeasurer) {
    // Dim game background.
    box(C_PANEL, w * 0.12f, h * 0.16f, w * 0.76f, h * 0.68f, h * 0.055f)
    val bg = Path().apply {
        moveTo(w * 0.12f, h * 0.84f)
        lineTo(w * 0.34f, h * 0.54f)
        lineTo(w * 0.55f, h * 0.72f)
        lineTo(w * 0.88f, h * 0.44f)
        lineTo(w * 0.88f, h * 0.84f)
        close()
    }
    drawPath(bg, C_BLUE.copy(alpha = 0.16f))

    // Floating translucent ROG-style HUD.
    val hy = h * 0.22f + sine(t, 1f) * h * 0.012f
    val hx = w * 0.46f
    val hw = w * 0.42f
    val hh = h * 0.47f
    box(Color(0xCC0B0F15), hx, hy, hw, hh, h * 0.045f)
    outline(C_RED.copy(alpha = 0.55f + 0.25f * wave01(t, 2f)), hx, hy, hw, hh, h * 0.045f, 1.8f)
    label(tm, "ROG HUD", hx + hw * 0.09f, hy + hh * 0.10f, h * 0.050f, C_RED, mono = true)
    label(tm, "${58 + (wave01(t, 2f) * 4f).roundToInt()}", hx + hw * 0.09f, hy + hh * 0.24f, h * 0.17f, C_TEXT, weight = FontWeight.Bold, mono = true)
    label(tm, "FPS", hx + hw * 0.60f, hy + hh * 0.32f, h * 0.045f, C_MUTED, mono = true)
    for (i in 0 until 3) {
        val by = hy + hh * (0.60f + i * 0.11f)
        box(C_PANEL2, hx + hw * 0.09f, by, hw * 0.80f, h * 0.035f, h * 0.018f)
        box(if (i == 0) C_RED else C_CYAN, hx + hw * 0.09f, by, hw * 0.80f * (0.35f + 0.5f * wave01(t, 1f, i * 0.33f)), h * 0.035f, h * 0.018f)
    }
    label(tm, "OVERLAY", w * 0.24f, h * 0.56f, h * 0.045f, C_MUTED, mono = true, alpha = 0.8f)
}

private fun DrawScope.sceneInstaller(t: Float, w: Float, h: Float, tm: TextMeasurer) {
    // Dimmed home screen behind.
    val cols = 4
    for (r in 0 until 3) {
        for (c in 0 until cols) {
            miniAppIcon(
                w * (0.10f + c * 0.115f),
                h * (0.08f + r * 0.17f),
                h * 0.10f,
                C_PANEL2,
                alpha = 0.65f,
            )
        }
    }
    drawRect(Color.Black.copy(alpha = 0.35f))

    val slide = easeOut(seg(t, 0.0f, 0.24f))
    val sheetH = h * 0.64f
    val sheetX = w * 0.12f
    val sheetW = w * 0.76f
    val sheetY = h - sheetH * slide
    box(C_PANEL2, sheetX, sheetY, sheetW, sheetH, h * 0.06f)
    outline(C_STROKE, sheetX, sheetY, sheetW, sheetH, h * 0.06f, 1.5f)
    val iconSize = h * 0.20f
    val ix = sheetX + sheetW * 0.5f - iconSize / 2f
    val iy = sheetY + sheetH * 0.12f
    box(C_BLUE, ix, iy, iconSize, iconSize, iconSize * 0.25f)
    box(Color.White, ix + iconSize * 0.28f, iy + iconSize * 0.28f, iconSize * 0.44f, iconSize * 0.12f, iconSize * 0.06f, alpha = 0.9f)
    box(Color.White, ix + iconSize * 0.28f, iy + iconSize * 0.48f, iconSize * 0.30f, iconSize * 0.10f, iconSize * 0.05f, alpha = 0.7f)
    label(tm, "app.apk", sheetX + sheetW / 2f, sheetY + sheetH * 0.37f, h * 0.055f, C_TEXT, center = true)
    label(tm, "Clean installer", sheetX + sheetW / 2f, sheetY + sheetH * 0.47f, h * 0.042f, C_MUTED, weight = FontWeight.Normal, center = true, alpha = 0.85f)

    val prog = easeInOut(seg(t, 0.28f, 0.72f))
    val bx = sheetX + sheetW * 0.12f
    val bw = sheetW * 0.76f
    val by = sheetY + sheetH * 0.62f
    val bh = h * 0.045f
    box(C_WELL, bx, by, bw, bh, bh / 2f)
    box(if (prog >= 0.999f) C_GREEN else C_BLUE, bx, by, bw * prog, bh, bh / 2f)
    val done = prog >= 0.999f
    label(
        tm,
        if (done) "Installed" else "Installing…",
        sheetX + sheetW / 2f,
        sheetY + sheetH * 0.73f,
        h * 0.048f,
        if (done) C_GREEN else C_MUTED,
        center = true,
        alpha = 0.95f,
    )
    label(tm, "no ads · no extra prompts", sheetX + sheetW / 2f, sheetY + sheetH * 0.85f, h * 0.036f, C_MUTED, weight = FontWeight.Normal, center = true, alpha = 0.65f)
}

private fun DrawScope.sceneChargeBypass(t: Float, w: Float, h: Float, tm: TextMeasurer) {
    val bw = w * 0.44f
    val bh = h * 0.38f
    val bx = (w - bw) / 2f - w * 0.02f
    val by = h * 0.22f
    val capW = w * 0.045f
    val capH = bh * 0.36f
    box(C_STROKE, bx + bw + h * 0.015f, by + (bh - capH) / 2f, capW, capH, capW * 0.35f)
    outline(C_TEXT, bx, by, bw, bh, h * 0.055f, stroke = maxOf(2f, h * 0.018f), alpha = 0.85f)

    val fillProg = easeOut(seg(t, 0.02f, 0.42f))
    val bypass = seg(t, 0.50f, 0.68f)
    val fillFrac = 0.78f * fillProg
    val pad = h * 0.045f
    val innerW = (bw - pad * 2f) * fillFrac
    val innerH = bh - pad * 2f
    box(if (bypass > 0.5f) C_AMBER else C_GREEN, bx + pad, by + pad, innerW, innerH, h * 0.025f, alpha = 0.9f)
    label(tm, "${(fillFrac * 100f).roundToInt()}%", w * 0.5f, by + bh * 0.34f, h * 0.12f, C_TEXT, weight = FontWeight.Bold, mono = true, center = true)

    if (bypass > 0.01f) {
        val bolt = Path().apply {
            val cx = w * 0.5f
            val cy = h * 0.72f
            val s = h * 0.075f
            moveTo(cx + s * 0.15f, cy - s * 0.9f)
            lineTo(cx - s * 0.50f, cy + s * 0.05f)
            lineTo(cx - s * 0.05f, cy + s * 0.05f)
            lineTo(cx - s * 0.20f, cy + s * 0.90f)
            lineTo(cx + s * 0.50f, cy - s * 0.12f)
            lineTo(cx + s * 0.05f, cy - s * 0.12f)
            close()
        }
        drawPath(bolt, C_AMBER.copy(alpha = bypass))
        pillBadge(tm, "BYPASS", w * 0.5f, h * 0.86f, h * 0.042f, true, C_AMBER)
    } else {
        label(tm, "charging", w * 0.5f, h * 0.78f, h * 0.05f, C_MUTED, center = true, alpha = 0.8f)
    }
}

private fun DrawScope.scenePinPad(t: Float, w: Float, h: Float, tm: TextMeasurer) {
    // Left: lock and PIN dots.
    val lx = w * 0.27f
    val ly = h * 0.34f
    val lockW = h * 0.16f
    val lockH = h * 0.13f
    outline(C_AMBER, lx - lockW * 0.30f, ly - lockH * 1.05f, lockW * 0.60f, lockH, lockH * 0.5f, stroke = h * 0.028f)
    box(C_PANEL2, lx - lockW * 0.55f, ly - lockH * 0.35f, lockW * 1.10f, lockH, lockH * 0.20f)
    drawCircle(C_AMBER, radius = h * 0.018f, center = Offset(lx, ly + lockH * 0.20f))
    val dots = 6
    val filled = (seg(t, 0.08f, 0.62f) * dots).toInt().coerceIn(0, dots)
    for (i in 0 until dots) {
        val dx = w * 0.11f + i * w * 0.065f
        val on = i < filled
        drawCircle(
            color = if (on) C_BLUE else C_STROKE,
            radius = h * 0.022f,
            center = Offset(dx, h * 0.66f),
        )
    }

    // Right: shuffled keypad.
    val layouts = listOf(
        listOf("7", "2", "9", "4", "1", "8", "3", "6", "5"),
        listOf("3", "8", "1", "6", "2", "9", "5", "4", "7"),
        listOf("9", "4", "6", "2", "7", "3", "8", "1", "5"),
    )
    val layout = layouts[((t * 3f).toInt()) % layouts.size]
    val activeKey = if (t in 0.08f..0.80f) (((t - 0.08f) / 0.72f * 9f).toInt() % 9) else -1
    val kx = w * 0.49f
    val ky = h * 0.20f
    val kw = w * 0.40f
    val kh = h * 0.60f
    val cell = minOf(kw / 3f, kh / 3f)
    val startX = kx + (kw - cell * 3f) / 2f
    val startY = ky + (kh - cell * 3f) / 2f
    for (i in 0 until 9) {
        val col = i % 3
        val row = i / 3
        val x = startX + col * cell
        val y = startY + row * cell
        val pad = cell * 0.08f
        val isActive = i == activeKey
        box(if (isActive) C_BLUE.copy(alpha = 0.30f) else C_PANEL2, x + pad, y + pad, cell - pad * 2f, cell - pad * 2f, cell * 0.22f)
        outline(if (isActive) C_BLUE else C_STROKE, x + pad, y + pad, cell - pad * 2f, cell - pad * 2f, cell * 0.22f, 1.2f)
        label(tm, layout[i], x + cell / 2f, y + cell * 0.22f, cell * 0.42f, if (isActive) C_TEXT else C_MUTED, weight = FontWeight.Bold, mono = true, center = true)
    }
}

private fun DrawScope.sceneTouch(t: Float, w: Float, h: Float, tm: TextMeasurer) {
    // Mock content behind the pointer.
    box(C_PANEL, w * 0.10f, h * 0.16f, w * 0.80f, h * 0.68f, h * 0.05f)
    outline(C_STROKE, w * 0.10f, h * 0.16f, w * 0.80f, h * 0.68f, h * 0.05f, 1.2f)
    for (i in 0 until 3) {
        box(C_PANEL2, w * 0.18f, h * (0.25f + i * 0.17f), w * 0.44f, h * 0.075f, h * 0.03f)
    }
    val move = easeInOut(seg(t, 0.06f, 0.74f))
    val px = w * (0.24f + 0.52f * move)
    val py = h * (0.66f - 0.32f * move + 0.05f * sine(t, 1.5f))
    // Ripple.
    val ripple = (t * 1.7f) % 1f
    drawCircle(C_CYAN.copy(alpha = (1f - ripple) * 0.45f), radius = h * (0.05f + 0.14f * ripple), center = Offset(px, py), style = Stroke(width = maxOf(2f, h * 0.012f)))
    // Custom pointer.
    drawCircle(Color.Black.copy(alpha = 0.35f), radius = h * 0.055f, center = Offset(px + 2f, py + 4f))
    drawCircle(C_CYAN, radius = h * 0.045f, center = Offset(px, py))
    drawCircle(C_BG, radius = h * 0.020f, center = Offset(px, py))
    outline(Color.White.copy(alpha = 0.9f), px - h * 0.065f, py - h * 0.065f, h * 0.13f, h * 0.13f, h * 0.065f, 1.5f)
    label(tm, "touch pointer", w * 0.5f, h * 0.88f, h * 0.045f, C_MUTED, center = true, alpha = 0.8f)
}

private fun DrawScope.sceneWifiFlow(t: Float, w: Float, h: Float, tm: TextMeasurer) {
    // Status bar strip.
    val bx = w * 0.08f
    val by = h * 0.16f
    val bw = w * 0.84f
    val bh = h * 0.20f
    box(C_PANEL, bx, by, bw, bh, bh * 0.45f)
    outline(C_STROKE, bx, by, bw, bh, bh * 0.45f, 1.2f)
    label(tm, "12:30", bx + bw * 0.06f, by + bh * 0.24f, h * 0.075f, C_TEXT, weight = FontWeight.Bold, mono = true)
    // Wifi / mobile flow text cycling inside the status bar.
    val phase = (t * 2f) % 1f
    val text = if (phase < 0.5f) "Wi-Fi 1.2 GB" else "5G 320 MB"
    val textAlpha = 0.65f + 0.35f * wave01(t, 2f)
    box(C_BLUE.copy(alpha = 0.18f), bx + bw * 0.33f, by + bh * 0.20f, bw * 0.55f, bh * 0.60f, bh * 0.3f)
    label(tm, text, bx + bw * 0.605f, by + bh * 0.30f, h * 0.060f, C_BLUE, mono = true, center = true, alpha = textAlpha)
    // Traffic graph.
    val gx = w * 0.14f
    val gy = h * 0.48f
    val gw = w * 0.72f
    val gh = h * 0.34f
    box(C_PANEL, gx, gy, gw, gh, h * 0.045f)
    val path = Path()
    for (i in 0..30) {
        val x = gx + gw * i / 30f
        val y = gy + gh * (0.55f - 0.28f * sine(t, 1f, i * 0.12f) - 0.10f * sine(t, 2f, i * 0.07f))
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawPath(path, C_CYAN, style = Stroke(width = maxOf(2f, h * 0.016f), cap = StrokeCap.Round))
    label(tm, "traffic in status bar", w * 0.5f, h * 0.87f, h * 0.040f, C_MUTED, center = true, alpha = 0.75f)
}

private fun DrawScope.sceneNotifHide(t: Float, w: Float, h: Float, tm: TextMeasurer) {
    // Mock status bar + banner sliding out with a block mark.
    val appear = easeOut(seg(t, 0.02f, 0.24f))
    val hide = easeInOut(seg(t, 0.48f, 0.74f))
    val cardW = w * 0.74f
    val cardH = h * 0.22f
    val cx = (w - cardW) / 2f
    val cy = h * 0.20f - (cardH + h * 0.05f) * hide
    val alpha = appear * (1f - hide)
    notificationCard(tm, cx, cy, cardW, cardH, alpha = alpha.coerceIn(0f, 1f), accent = C_AMBER, text = "Banner")
    if (hide > 0.05f) {
        val r = h * 0.16f
        drawCircle(C_RED.copy(alpha = 0.16f * hide), radius = r, center = Offset(w * 0.5f, h * 0.54f))
        drawCircle(C_RED, radius = h * 0.022f, center = Offset(w * 0.5f, h * 0.54f))
        val sx = w * 0.5f
        val sy = h * 0.54f
        drawLine(C_RED, Offset(sx - r * 0.4f, sy - r * 0.4f), Offset(sx + r * 0.4f, sy + r * 0.4f), strokeWidth = h * 0.025f, cap = StrokeCap.Round)
    }
    label(tm, "blocked", w * 0.5f, h * 0.78f, h * 0.055f, C_RED, center = true, alpha = (0.35f + 0.65f * hide).coerceIn(0f, 1f))
}

private fun DrawScope.sceneFlashNotif(t: Float, w: Float, h: Float, tm: TextMeasurer) {
    notificationCard(tm, w * 0.13f, h * 0.24f, w * 0.74f, h * 0.20f, accent = C_AMBER, text = "New message")
    // Flash pulse from the top edge.
    val p = seg(t, 0.30f, 0.82f)
    val flash = wave01(p, 2f)
    drawCircle(C_AMBER.copy(alpha = 0.18f + 0.28f * flash), radius = h * (0.10f + 0.14f * p), center = Offset(w * 0.5f, h * 0.06f))
    drawCircle(Color.White.copy(alpha = 0.55f * flash), radius = h * 0.035f, center = Offset(w * 0.5f, h * 0.06f))
    for (i in 0 until 6) {
        val ang = i * PI / 3.0
        val r1 = h * (0.10f + 0.22f * p)
        val r2 = r1 + h * 0.07f
        drawLine(
            color = C_AMBER.copy(alpha = 0.65f * flash),
            start = Offset(w * 0.5f + (cosd(ang) * r1).toFloat(), h * 0.10f + (sind(ang) * r1).toFloat()),
            end = Offset(w * 0.5f + (cosd(ang) * r2).toFloat(), h * 0.10f + (sind(ang) * r2).toFloat()),
            strokeWidth = h * 0.018f,
            cap = StrokeCap.Round,
        )
    }
    label(tm, "LED flash", w * 0.5f, h * 0.72f, h * 0.055f, C_AMBER, center = true)
    box(Color.White, w * 0.24f, h * 0.84f, w * 0.52f, h * 0.035f, h * 0.018f, alpha = 0.18f + 0.30f * flash)
}

private fun DrawScope.sceneLockNotif(t: Float, w: Float, h: Float, tm: TextMeasurer) {
    // Lockscreen clock + persistent notification.
    label(tm, "12:30", w * 0.5f, h * 0.12f, h * 0.17f, C_TEXT, weight = FontWeight.Light, center = true)
    val lockS = h * 0.10f
    val lx = w * 0.39f
    val ly = h * 0.19f
    outline(C_MUTED, lx, ly, lockS, lockS, lockS * 0.2f, stroke = h * 0.022f)
    drawCircle(C_GREEN, radius = h * 0.018f, center = Offset(lx + lockS * 0.5f, ly + lockS * 0.5f))
    for (i in 0 until 2) {
        val y = h * (0.42f + i * 0.24f)
        val pulse = if (i == 0) 0.75f + 0.25f * wave01(t, 2f) else 0.85f
        notificationCard(tm, w * 0.12f, y, w * 0.76f, h * 0.19f, alpha = pulse, accent = if (i == 0) C_CYAN else C_MUTED, text = if (i == 0) "Message" else "Reminder")
    }
    label(tm, "kept on lockscreen", w * 0.5f, h * 0.88f, h * 0.040f, C_MUTED, center = true, alpha = 0.75f)
}

private fun DrawScope.sceneCallBanner(t: Float, w: Float, h: Float, tm: TextMeasurer) {
    val p = easeOut(seg(t, 0.06f, 0.28f))
    val px = w * 0.14f
    val py = h * 0.20f
    val pw = w * 0.72f
    val ph = h * 0.17f
    // Compact pill banner.
    box(C_PANEL2, px, py, pw * (0.55f + 0.45f * p), ph, ph / 2f)
    outline(C_GREEN.copy(alpha = 0.55f), px, py, pw * (0.55f + 0.45f * p), ph, ph / 2f, 1.2f)
    drawCircle(C_GREEN.copy(alpha = 0.18f + 0.12f * wave01(t, 2f)), radius = ph * 0.30f, center = Offset(px + ph * 0.5f, py + ph / 2f))
    label(tm, "Caller", px + ph * 0.95f, py + ph * 0.18f, h * 0.055f, C_TEXT)
    label(tm, "incoming call", px + ph * 0.95f, py + ph * 0.55f, h * 0.038f, C_MUTED, weight = FontWeight.Normal, alpha = 0.85f)
    drawCircle(C_GREEN, radius = ph * 0.20f, center = Offset(px + pw - ph * 0.45f, py + ph / 2f))
    // Big banner is crossed out -> compact alternative.
    val by = h * 0.54f
    box(C_PANEL, w * 0.16f, by, w * 0.68f, h * 0.24f, h * 0.045f, alpha = 0.55f)
    outline(C_STROKE, w * 0.16f, by, w * 0.68f, h * 0.24f, h * 0.045f, 1.2f, alpha = 0.7f)
    drawLine(C_RED, Offset(w * 0.28f, by + h * 0.04f), Offset(w * 0.72f, by + h * 0.20f), strokeWidth = h * 0.022f, cap = StrokeCap.Round)
    label(tm, "compact", w * 0.5f, h * 0.86f, h * 0.045f, C_GREEN, center = true)
}

private fun DrawScope.sceneIsland(t: Float, w: Float, h: Float, tm: TextMeasurer) {
    val expand = easeInOut(seg(t, 0.12f, 0.50f)) * (1f - easeInOut(seg(t, 0.68f, 0.92f)))
    val pw = h * 0.20f + (w * 0.58f - h * 0.20f) * expand
    val ph = h * 0.15f
    val px = w * 0.5f - pw / 2f
    val py = h * 0.20f
    box(Color.Black, px, py, pw, ph, ph / 2f)
    outline(C_STROKE, px, py, pw, ph, ph / 2f, 1.2f)
    drawCircle(C_CYAN, radius = ph * 0.28f, center = Offset(px + ph * 0.50f, py + ph / 2f))
    if (expand > 0.55f) {
        val a = ((expand - 0.55f) / 0.45f).coerceIn(0f, 1f)
        label(tm, "app content", px + ph * 0.90f, py + ph * 0.30f, h * 0.050f, C_TEXT, alpha = a)
        box(C_CYAN.copy(alpha = 0.7f * a), px + pw - ph * 1.10f, py + ph * 0.36f, ph * 0.55f, ph * 0.28f, ph * 0.14f)
    }
    // Halo ring hinting at the island.
    drawCircle(C_CYAN.copy(alpha = 0.10f + 0.08f * wave01(t, 2f)), radius = h * 0.22f, center = Offset(w * 0.5f, h * 0.56f), style = Stroke(width = 1.5f))
    label(tm, "all apps in island", w * 0.5f, h * 0.68f, h * 0.048f, C_MUTED, center = true, alpha = 0.8f)
}

private fun DrawScope.sceneStatusBar(t: Float, w: Float, h: Float, tm: TextMeasurer) {
    val bx = w * 0.08f
    val by = h * 0.20f
    val bw = w * 0.84f
    val bh = h * 0.22f
    box(C_PANEL, bx, by, bw, bh, bh * 0.42f)
    outline(C_STROKE, bx, by, bw, bh, bh * 0.42f, 1.2f)
    val blink = if ((t * 2f) % 1f < 0.55f) ":" else " "
    label(tm, "12$blink" + "30", bx + bw * 0.07f, by + bh * 0.22f, h * 0.085f, C_TEXT, weight = FontWeight.Bold, mono = true)
    // Center island dot.
    box(Color.Black, w * 0.5f - bw * 0.14f, by + bh * 0.20f, bw * 0.28f, bh * 0.60f, bh * 0.30f)
    // Custom battery ring + network speed.
    val cx = bx + bw * 0.78f
    val cy = by + bh / 2f
    drawCircle(C_STROKE, radius = bh * 0.22f, center = Offset(cx, cy), style = Stroke(width = h * 0.014f))
    drawArc(
        color = C_GREEN,
        startAngle = -90f,
        sweepAngle = 360f * (0.55f + 0.25f * wave01(t, 1f)),
        useCenter = false,
        topLeft = Offset(cx - bh * 0.22f, cy - bh * 0.22f),
        size = Size(bh * 0.44f, bh * 0.44f),
        style = Stroke(width = h * 0.018f, cap = StrokeCap.Round),
    )
    label(tm, "${(48 + (wave01(t, 1f) * 30f)).roundToInt()} KB/s", w * 0.5f, h * 0.58f, h * 0.060f, C_CYAN, mono = true, center = true)
    label(tm, "custom status bar", w * 0.5f, h * 0.78f, h * 0.048f, C_MUTED, center = true, alpha = 0.8f)
}

private fun DrawScope.sceneBadge(t: Float, w: Float, h: Float, tm: TextMeasurer) {
    val cols = 4
    for (r in 0 until 2) {
        for (c in 0 until cols) {
            val active = r == 0 && c == 1
            val x = w * (0.16f + c * 0.185f)
            val y = h * (0.18f + r * 0.38f)
            val s = h * 0.20f
            miniAppIcon(x, y, s, if (active) C_BLUE else C_PANEL2)
            if (active) {
                val count = 1 + ((t * 3f) % 1f * 99f).toInt().coerceAtMost(99)
                val bx = x + s * 0.78f
                val by = y + s * 0.12f
                val rBadge = s * 0.30f
                drawCircle(C_RED, radius = rBadge, center = Offset(bx, by))
                label(tm, if (count > 99) "99+" else count.toString(), bx, by - s * 0.14f, s * 0.25f, Color.White, weight = FontWeight.Bold, mono = true, center = true)
            }
        }
    }
    label(tm, "badges for every app", w * 0.5f, h * 0.86f, h * 0.042f, C_MUTED, center = true, alpha = 0.75f)
}

private fun DrawScope.sceneChatBubbles(t: Float, w: Float, h: Float, tm: TextMeasurer) {
    val slide = easeOut(seg(t, 0.08f, 0.34f))
    val panelW = w * 0.56f
    val panelH = h * 0.58f
    val px = w * 0.10f
    val py = h * 0.20f
    box(C_PANEL, px, py, panelW, panelH, h * 0.05f)
    outline(C_STROKE, px, py, panelW, panelH, h * 0.05f, 1.2f)
    listOf("Hi!", "How are you?", "Good 👍").forEachIndexed { i, msg ->
        val p = easeOut(seg(t, 0.20f + i * 0.14f, 0.42f + i * 0.14f))
        val bubbleW = panelW * (0.40f + 0.10f * i)
        val x = if (i % 2 == 0) px + panelW * 0.08f else px + panelW * 0.92f - bubbleW
        val y = py + panelH * (0.14f + i * 0.25f)
        box(if (i % 2 == 0) C_BLUE.copy(alpha = 0.35f) else C_PANEL2, x, y + (1f - p) * h * 0.08f, bubbleW, h * 0.14f, h * 0.045f, alpha = p)
        label(tm, msg, x + bubbleW / 2f, y + h * 0.03f + (1f - p) * h * 0.08f, h * 0.045f, C_TEXT, center = true, alpha = p)
    }
    // Floating chat bubble on the right.
    val cx = w * 0.80f
    val cy = h * 0.52f + (1f - slide) * h * 0.20f
    drawCircle(C_GREEN, radius = h * 0.115f, center = Offset(cx, cy))
    drawCircle(C_GREEN.copy(alpha = 0.16f), radius = h * (0.14f + 0.07f * wave01(t, 2f)), center = Offset(cx, cy))
    box(C_BG, cx - h * 0.055f, cy - h * 0.025f, h * 0.11f, h * 0.05f, h * 0.02f)
    label(tm, "bubble", cx, h * 0.80f, h * 0.042f, C_MUTED, center = true, alpha = 0.75f)
}

private fun DrawScope.sceneSearch(t: Float, w: Float, h: Float, tm: TextMeasurer) {
    // App grid background.
    for (r in 0 until 2) {
        for (c in 0 until 4) {
            miniAppIcon(w * (0.13f + c * 0.20f), h * (0.12f + r * 0.25f), h * 0.14f, C_PANEL2, alpha = 0.75f)
        }
    }
    val ring = seg(t, 0.10f, 0.50f)
    val cx = w * 0.5f
    val cy = h * 0.54f
    val r = h * 0.24f
    drawArc(
        color = C_CYAN,
        startAngle = -90f,
        sweepAngle = 360f * easeInOut(ring),
        useCenter = false,
        topLeft = Offset(cx - r, cy - r),
        size = Size(r * 2f, r * 2f),
        style = Stroke(width = h * 0.030f, cap = StrokeCap.Round),
    )
    val expand = easeOut(seg(t, 0.50f, 0.78f))
    if (expand > 0f) {
        val bw = w * (0.22f + 0.56f * expand)
        val bh = h * 0.17f
        val bx = w * 0.5f - bw / 2f
        val by = h * 0.76f - bh / 2f
        box(C_PANEL2, bx, by, bw, bh, bh / 2f)
        outline(C_CYAN.copy(alpha = 0.85f), bx, by, bw, bh, bh / 2f, 1.5f)
        drawCircle(C_CYAN, radius = bh * 0.16f, center = Offset(bx + bh * 0.55f, by + bh / 2f), style = Stroke(width = h * 0.018f))
        drawLine(C_CYAN, Offset(bx + bh * 0.90f, by + bh * 0.85f), Offset(bx + bh * 1.12f, by + bh * 1.08f), strokeWidth = h * 0.018f, cap = StrokeCap.Round)
        val blink = if ((t * 4f) % 1f < 0.5f) 1f else 0.2f
        box(Color.White, bx + bh * 1.10f, by + bh * 0.32f, bw * 0.35f, bh * 0.10f, bh * 0.05f, alpha = 0.35f * blink)
    }
    label(tm, "circle to search", cx, h * 0.90f, h * 0.042f, C_MUTED, center = true, alpha = 0.75f)
}

private fun DrawScope.sceneLauncherUnlock(t: Float, w: Float, h: Float, tm: TextMeasurer) {
    val open = easeInOut(seg(t, 0.20f, 0.56f))
    val icons = listOf(C_BLUE, C_VIOLET, C_CYAN)
    icons.forEachIndexed { i, color ->
        val x = w * (0.14f + i * 0.25f)
        val y = h * 0.24f
        val s = h * 0.24f
        miniAppIcon(x, y, s, C_PANEL2)
        box(color, x + s * 0.20f, y + s * 0.20f, s * 0.60f, s * 0.60f, s * 0.16f, alpha = 0.85f)
        if (i == 1) {
            val selected = t > 0.55f
            outline(if (selected) C_GREEN else C_STROKE, x - 5f, y - 5f, s + 10f, s + 10f, s * 0.30f, 2f)
        }
    }
    // Padlock above.
    val lx = w * 0.5f
    val ly = h * 0.62f
    val lw = h * 0.20f
    val lh = h * 0.15f
    box(C_PANEL2, lx - lw / 2f, ly, lw, lh, lh * 0.2f)
    val shackle = Path().apply {
        // Open shackle shifts right as it unlocks.
        val shift = open * lw * 0.30f
        moveTo(lx - lw * 0.26f + shift, ly)
        lineTo(lx - lw * 0.26f + shift, ly - lh * 0.42f)
        cubicTo(lx - lw * 0.26f + shift, ly - lh * 0.85f, lx + lw * 0.26f + shift, ly - lh * 0.85f, lx + lw * 0.26f + shift, ly - lh * 0.42f)
        lineTo(lx + lw * 0.26f + shift, ly - lh * 0.25f)
    }
    drawPath(shackle, if (open > 0.5f) C_GREEN else C_MUTED, style = Stroke(width = h * 0.028f, cap = StrokeCap.Round))
    if (open > 0.85f) {
        drawCircle(C_GREEN.copy(alpha = 0.16f), radius = h * 0.20f, center = Offset(lx, ly + lh / 2f))
        label(tm, "✓", lx, ly + lh * 0.18f, h * 0.11f, C_GREEN, weight = FontWeight.Bold, center = true)
    }
    label(tm, "third-party launcher", w * 0.5f, h * 0.86f, h * 0.045f, C_MUTED, center = true, alpha = 0.8f)
}

private fun DrawScope.sceneFreeform(t: Float, w: Float, h: Float, tm: TextMeasurer) {
    // Two/three floating windows over a desktop.
    box(C_PANEL, w * 0.08f, h * 0.14f, w * 0.84f, h * 0.72f, h * 0.055f)
    outline(C_STROKE, w * 0.08f, h * 0.14f, w * 0.84f, h * 0.72f, h * 0.055f, 1.2f)
    val drift = sine(t, 1f) * h * 0.025f
    // Window 1.
    box(C_PANEL2, w * 0.15f, h * 0.22f + drift, w * 0.40f, h * 0.32f, h * 0.035f)
    outline(C_BLUE, w * 0.15f, h * 0.22f + drift, w * 0.40f, h * 0.32f, h * 0.035f, 1.8f)
    box(C_BLUE.copy(alpha = 0.6f), w * 0.19f, h * 0.26f + drift, w * 0.14f, h * 0.035f, h * 0.017f)
    drawerHandle(w * 0.15f + w * 0.40f - 8f, h * 0.22f + drift + h * 0.32f - 8f, h * 0.028f, C_BLUE)
    // Window 2.
    box(C_PANEL2, w * 0.44f, h * 0.46f - drift, w * 0.42f, h * 0.30f, h * 0.035f)
    outline(C_VIOLET, w * 0.44f, h * 0.46f - drift, w * 0.42f, h * 0.30f, h * 0.035f, 1.8f)
    box(C_VIOLET.copy(alpha = 0.6f), w * 0.48f, h * 0.50f - drift, w * 0.16f, h * 0.035f, h * 0.017f)
    drawerHandle(w * 0.44f + w * 0.42f - 8f, h * 0.46f - drift + h * 0.30f - 8f, h * 0.028f, C_VIOLET)
    label(tm, "floating windows", w * 0.5f, h * 0.90f, h * 0.045f, C_MUTED, center = true, alpha = 0.8f)
}

private fun DrawScope.drawerHandle(x: Float, y: Float, r: Float, color: Color) {
    drawCircle(color, radius = r, center = Offset(x, y))
    drawCircle(C_BG, radius = r * 0.35f, center = Offset(x, y))
}

private fun DrawScope.sceneRecents(t: Float, w: Float, h: Float, tm: TextMeasurer) {
    val slide = easeInOut(seg(t, 0.35f, 0.70f)) * (1f - easeInOut(seg(t, 0.82f, 0.96f)))
    val cards = listOf(C_BLUE, C_VIOLET, C_GREEN)
    cards.forEachIndexed { i, color ->
        val depth = (i - 1) * h * 0.025f
        val cw = w * 0.36f
        val ch = h * 0.54f
        val x = w * (0.14f + i * 0.21f)
        val y = h * 0.20f + depth + if (i == 1) slide * h * 0.16f else 0f
        val alpha = if (i == 1) (1f - 0.75f * slide).coerceIn(0.2f, 1f) else 0.85f
        box(C_PANEL2, x, y, cw, ch, h * 0.045f, alpha = alpha)
        outline(color, x, y, cw, ch, h * 0.045f, 1.6f, alpha = alpha)
        box(color.copy(alpha = 0.35f * alpha), x + cw * 0.12f, y + ch * 0.10f, cw * 0.76f, ch * 0.34f, h * 0.025f)
        box(Color.White, x + cw * 0.14f, y + ch * 0.52f, cw * 0.50f, h * 0.030f, h * 0.015f, alpha = 0.22f * alpha)
        box(Color.White, x + cw * 0.14f, y + ch * 0.61f, cw * 0.32f, h * 0.030f, h * 0.015f, alpha = 0.14f * alpha)
    }
    if (slide > 0.15f) {
        label(tm, "hidden", w * 0.5f, h * 0.82f, h * 0.050f, C_GREEN, center = true, alpha = slide)
    }
}

private fun DrawScope.sceneWorkbench(t: Float, w: Float, h: Float, tm: TextMeasurer) {
    val panelOut = easeOut(seg(t, 0.10f, 0.38f)) * (1f - 0.55f * easeInOut(seg(t, 0.78f, 0.96f)))
    box(C_PANEL, w * 0.08f, h * 0.14f, w * 0.84f, h * 0.72f, h * 0.055f)
    outline(C_STROKE, w * 0.08f, h * 0.14f, w * 0.84f, h * 0.72f, h * 0.055f, 1.2f)
    // Main app area.
    box(C_WELL, w * 0.13f, h * 0.19f, w * 0.44f, h * 0.44f, h * 0.035f)
    label(tm, "main app", w * 0.35f, h * 0.36f, h * 0.050f, C_MUTED, center = true, alpha = 0.8f)
    // Side workbench panel sliding in.
    val pw = w * 0.34f
    val px = w * 0.58f + (1f - panelOut) * w * 0.30f
    box(C_PANEL2, px, h * 0.19f, pw, h * 0.62f, h * 0.035f)
    outline(C_CYAN, px, h * 0.19f, pw, h * 0.62f, h * 0.035f, 1.6f)
    label(tm, "WORKBENCH", px + pw / 2f, h * 0.24f, h * 0.034f, C_CYAN, mono = true, center = true)
    listOf(C_BLUE, C_GREEN, C_AMBER).forEachIndexed { i, color ->
        val s = pw * 0.26f
        val ix = px + pw / 2f - s / 2f
        val iy = h * (0.33f + i * 0.14f)
        box(color, ix, iy, s, s, s * 0.25f, alpha = panelOut.coerceIn(0f, 1f))
    }
    label(tm, "side apps stay alive", w * 0.5f, h * 0.90f, h * 0.042f, C_MUTED, center = true, alpha = 0.75f)
}

private fun DrawScope.sceneClipboard(t: Float, w: Float, h: Float, tm: TextMeasurer) {
    // Keyboard hint at the bottom.
    for (r in 0 until 2) {
        for (c in 0 until 6) {
            box(C_PANEL2, w * (0.10f + c * 0.14f), h * (0.72f + r * 0.11f), w * 0.11f, h * 0.075f, h * 0.022f, alpha = 0.65f)
        }
    }
    val pop = easeOut(seg(t, 0.08f, 0.30f))
    val cw = w * 0.58f
    val ch = h * 0.38f
    val cx = w * 0.5f - cw / 2f
    val cy = h * 0.20f + (1f - pop) * h * 0.10f
    box(C_PANEL2, cx, cy, cw, ch, h * 0.045f)
    outline(C_CYAN.copy(alpha = 0.6f + 0.3f * wave01(t, 2f)), cx, cy, cw, ch, h * 0.045f, 1.6f)
    label(tm, "CLIPBOARD", cx + cw * 0.50f, cy + ch * 0.14f, h * 0.042f, C_CYAN, mono = true, center = true)
    label(tm, "copied text", cx + cw * 0.50f, cy + ch * 0.36f, h * 0.058f, C_TEXT, center = true)
    box(C_CYAN.copy(alpha = 0.85f), cx + cw * 0.36f, cy + ch * 0.62f, cw * 0.28f, h * 0.055f, h * 0.027f)
    label(tm, "paste", cx + cw * 0.50f, cy + ch * 0.68f, h * 0.038f, C_BG, weight = FontWeight.Bold, center = true)
}

private fun DrawScope.scenePrivacy(t: Float, w: Float, h: Float, tm: TextMeasurer) {
    val cx = w * 0.5f
    val cy = h * 0.46f
    val r = h * 0.24f
    val pulse = 0.75f + 0.25f * wave01(t, 2f)
    // Tracker nodes around the shield.
    for (i in 0 until 6) {
        val ang = i * PI / 3.0 + 0.4
        val nx = cx + (cosd(ang) * r * 1.65).toFloat()
        val ny = cy + (sind(ang) * r * 1.25).toFloat()
        drawLine(C_STROKE.copy(alpha = 0.65f), Offset(cx, cy), Offset(nx, ny), strokeWidth = 1.5f)
        drawCircle(if (i % 2 == 0) C_RED.copy(alpha = 0.65f) else C_AMBER.copy(alpha = 0.65f), radius = h * 0.028f, center = Offset(nx, ny))
    }
    // Shield shape.
    val shield = Path().apply {
        moveTo(cx, cy - r)
        lineTo(cx + r * 0.82f, cy - r * 0.58f)
        lineTo(cx + r * 0.82f, cy + r * 0.15f)
        cubicTo(cx + r * 0.82f, cy + r * 0.68f, cx + r * 0.30f, cy + r * 0.95f, cx, cy + r * 1.05f)
        cubicTo(cx - r * 0.30f, cy + r * 0.95f, cx - r * 0.82f, cy + r * 0.68f, cx - r * 0.82f, cy + r * 0.15f)
        lineTo(cx - r * 0.82f, cy - r * 0.58f)
        close()
    }
    drawPath(shield, C_GREEN.copy(alpha = 0.16f * pulse))
    drawPath(shield, C_GREEN.copy(alpha = 0.9f), style = Stroke(width = h * 0.025f))
    // Checkmark.
    val check = Path().apply {
        moveTo(cx - r * 0.32f, cy + r * 0.04f)
        lineTo(cx - r * 0.06f, cy + r * 0.30f)
        lineTo(cx + r * 0.38f, cy - r * 0.22f)
    }
    drawPath(check, C_GREEN, style = Stroke(width = h * 0.038f, cap = StrokeCap.Round))
    label(tm, "telemetry blocked", cx, h * 0.84f, h * 0.045f, C_MUTED, center = true, alpha = 0.85f)
}

private fun DrawScope.sceneScreenshot(t: Float, w: Float, h: Float, tm: TextMeasurer) {
    // Mock screen inside capture frame.
    val fx = w * 0.18f
    val fy = h * 0.14f
    val fw = w * 0.64f
    val fh = h * 0.68f
    box(C_PANEL, fx, fy, fw, fh, h * 0.04f)
    for (i in 0 until 3) {
        box(C_PANEL2, fx + fw * 0.15f, fy + fh * (0.16f + i * 0.20f), fw * (0.62f - i * 0.08f), fh * 0.10f, h * 0.03f)
    }
    // Scan line.
    val scan = (t * 1.5f) % 1f
    val sy = fy + fh * scan
    val grad = androidx.compose.ui.graphics.Brush.verticalGradient(
        colors = listOf(Color.Transparent, C_CYAN.copy(alpha = 0.35f), Color.Transparent),
        startY = sy - h * 0.07f,
        endY = sy + h * 0.07f,
    )
    drawRect(grad, topLeft = Offset(fx, fy), size = Size(fw, fh))
    drawLine(C_CYAN.copy(alpha = 0.8f), Offset(fx, sy), Offset(fx + fw, sy), strokeWidth = 1.6f)
    // Capture corner brackets.
    val cl = h * 0.10f
    val st = maxOf(2f, h * 0.020f)
    listOf(
        Triple(Offset(fx, fy), Offset(fx + cl, fy), Offset(fx, fy + cl)),
        Triple(Offset(fx + fw, fy), Offset(fx + fw - cl, fy), Offset(fx + fw, fy + cl)),
        Triple(Offset(fx, fy + fh), Offset(fx + cl, fy + fh), Offset(fx, fy + fh - cl)),
        Triple(Offset(fx + fw, fy + fh), Offset(fx + fw - cl, fy + fh), Offset(fx + fw, fy + fh - cl)),
    ).forEach { (corner, a, b) ->
        drawLine(C_WHITE_ISH, corner, a, strokeWidth = st, cap = StrokeCap.Round)
        drawLine(C_WHITE_ISH, corner, b, strokeWidth = st, cap = StrokeCap.Round)
    }
    // Kept touch dot.
    val dotX = fx + fw * 0.62f
    val dotY = fy + fh * 0.62f
    drawCircle(C_CYAN.copy(alpha = 0.20f), radius = h * 0.085f, center = Offset(dotX, dotY))
    drawCircle(C_CYAN, radius = h * 0.035f, center = Offset(dotX, dotY))
    drawCircle(C_BG, radius = h * 0.014f, center = Offset(dotX, dotY))
    label(tm, "touch indicator kept", w * 0.5f, h * 0.87f, h * 0.042f, C_MUTED, center = true, alpha = 0.8f)
}

private val C_WHITE_ISH = Color(0xFFE2E8F0)

private fun DrawScope.sceneAudioFocus(t: Float, w: Float, h: Float, tm: TextMeasurer) {
    // Two audio sources playing at the same time.
    val panels = listOf(C_BLUE, C_VIOLET)
    panels.forEachIndexed { p, color ->
        val px = w * (0.10f + p * 0.44f)
        val py = h * 0.20f
        val pw = w * 0.36f
        val ph = h * 0.56f
        box(C_PANEL, px, py, pw, ph, h * 0.05f)
        outline(color.copy(alpha = 0.8f), px, py, pw, ph, h * 0.05f, 1.5f)
        drawCircle(color, radius = h * 0.10f, center = Offset(px + pw / 2f, py + ph * 0.30f))
        label(tm, if (p == 0) "MUSIC" else "VIDEO", px + pw / 2f, py + ph * 0.50f, h * 0.040f, C_MUTED, mono = true, center = true)
        // Equalizer bars.
        val bars = 7
        val bw = pw / (bars * 2f + 1f)
        for (i in 0 until bars) {
            val frac = 0.25f + 0.70f * wave01(t, 2f + p * 0.5f, i * 0.13f + p * 0.21f)
            val bh = ph * 0.28f * frac
            val bx = px + bw + i * bw * 2f
            val by = py + ph * 0.86f - bh
            box(color, bx, by, bw, bh, bw * 0.35f, alpha = 0.85f)
        }
    }
    label(tm, "two apps · sound together", w * 0.5f, h * 0.86f, h * 0.042f, C_MUTED, center = true, alpha = 0.8f)
}

private fun DrawScope.sceneHdr(t: Float, w: Float, h: Float, tm: TextMeasurer) {
    // Screen with brightness/HDR wave being tamed.
    val sx = w * 0.16f
    val sy = h * 0.20f
    val sw = w * 0.68f
    val sh = h * 0.50f
    box(C_PANEL, sx, sy, sw, sh, h * 0.045f)
    outline(C_STROKE, sx, sy, sw, sh, h * 0.045f, 1.2f)
    val boost = seg(t, 0.15f, 0.55f) * (1f - 0.75f * easeInOut(seg(t, 0.60f, 0.90f)))
    // Wave/sun glow.
    drawCircle(C_AMBER.copy(alpha = 0.10f + 0.45f * boost), radius = sh * (0.22f + 0.18f * boost), center = Offset(sx + sw * 0.5f, sy + sh * 0.48f))
    for (i in 0 until 3) {
        val y = sy + sh * (0.60f + i * 0.09f)
        box(C_AMBER.copy(alpha = 0.30f + 0.35f * boost), sx + sw * 0.16f, y, sw * 0.68f, h * 0.028f, h * 0.014f)
    }
    label(tm, "HDR", sx + sw * 0.5f, sy + sh * 0.14f, h * 0.055f, C_AMBER, mono = true, center = true)
    // Slider representing reduced boost.
    val bx = w * 0.22f
    val by = h * 0.80f
    val bw = w * 0.56f
    val bh = h * 0.040f
    box(C_WELL, bx, by, bw, bh, bh / 2f)
    box(C_AMBER, bx, by, bw * (0.85f - 0.40f * boost), bh, bh / 2f)
    drawCircle(C_TEXT, radius = h * 0.045f, center = Offset(bx + bw * (0.85f - 0.40f * boost), by + bh / 2f))
}

private fun DrawScope.sceneTimer(t: Float, w: Float, h: Float, tm: TextMeasurer) {
    val cx = w * 0.5f
    val cy = h * 0.46f
    val r = h * 0.26f
    val prog = easeInOut(seg(t, 0.10f, 0.85f))
    drawCircle(C_STROKE, radius = r, center = Offset(cx, cy), style = Stroke(width = h * 0.055f))
    drawArc(
        color = C_AMBER,
        startAngle = -90f,
        sweepAngle = 360f * prog,
        useCenter = false,
        topLeft = Offset(cx - r, cy - r),
        size = Size(r * 2f, r * 2f),
        style = Stroke(width = h * 0.055f, cap = StrokeCap.Round),
    )
    val seconds = (60 - (55 * prog).roundToInt()).coerceAtLeast(5)
    label(tm, "${seconds}s", cx, cy - h * 0.075f, h * 0.14f, C_TEXT, weight = FontWeight.Bold, mono = true, center = true)
    // Small lock in the centre bottom.
    box(C_AMBER, cx - h * 0.05f, cy + h * 0.11f, h * 0.10f, h * 0.085f, h * 0.022f)
    outline(C_AMBER, cx - h * 0.032f, cy + h * 0.055f, h * 0.064f, h * 0.085f, h * 0.038f, stroke = h * 0.018f)
    label(tm, "auth timeout", cx, h * 0.84f, h * 0.048f, C_MUTED, center = true, alpha = 0.85f)
}

private fun DrawScope.sceneOtaBlock(t: Float, w: Float, h: Float, tm: TextMeasurer) {
    val cx = w * 0.5f
    // Update card.
    box(C_PANEL, w * 0.18f, h * 0.18f, w * 0.64f, h * 0.48f, h * 0.055f)
    outline(C_STROKE, w * 0.18f, h * 0.18f, w * 0.64f, h * 0.48f, h * 0.055f, 1.3f)
    // Arrow up (update) inside circle.
    drawCircle(C_PANEL2, radius = h * 0.12f, center = Offset(cx, h * 0.36f))
    val arrow = Path().apply {
        moveTo(cx, h * 0.29f)
        lineTo(cx + h * 0.075f, h * 0.39f)
        lineTo(cx + h * 0.025f, h * 0.39f)
        lineTo(cx + h * 0.025f, h * 0.43f)
        lineTo(cx - h * 0.025f, h * 0.43f)
        lineTo(cx - h * 0.025f, h * 0.39f)
        lineTo(cx - h * 0.075f, h * 0.39f)
        close()
    }
    drawPath(arrow, C_MUTED)
    label(tm, "System update", cx, h * 0.53f, h * 0.055f, C_TEXT, center = true)
    // Stopped progress bar.
    val bx = w * 0.28f
    val bw = w * 0.44f
    val by = h * 0.68f
    val bh = h * 0.040f
    box(C_WELL, bx, by, bw, bh, bh / 2f)
    box(C_RED.copy(alpha = 0.85f), bx, by, bw * 0.35f, bh, bh / 2f)
    // Blocked cross.
    val crossP = easeOut(seg(t, 0.20f, 0.50f))
    if (crossP > 0.02f) {
        val r = h * 0.095f * crossP
        drawCircle(C_RED.copy(alpha = 0.18f), radius = r * 1.25f, center = Offset(cx, h * 0.78f))
        drawCircle(C_RED, radius = r, center = Offset(cx, h * 0.78f), style = Stroke(width = h * 0.022f))
        val o = r * 0.42f
        drawLine(C_RED, Offset(cx - o, h * 0.78f - o), Offset(cx + o, h * 0.78f + o), strokeWidth = h * 0.024f, cap = StrokeCap.Round)
        drawLine(C_RED, Offset(cx + o, h * 0.78f - o), Offset(cx - o, h * 0.78f + o), strokeWidth = h * 0.024f, cap = StrokeCap.Round)
    }
}

private fun DrawScope.sceneNetwork(t: Float, w: Float, h: Float, tm: TextMeasurer) {
    val cx = w * 0.5f
    val cy = h * 0.46f
    // Orbit rings.
    for (i in 0 until 3) {
        val r = h * (0.18f + i * 0.09f)
        drawCircle(C_STROKE.copy(alpha = 0.75f), radius = r, center = Offset(cx, cy), style = Stroke(width = 1.3f))
    }
    // Center node.
    drawCircle(C_BLUE.copy(alpha = 0.18f + 0.12f * wave01(t, 2f)), radius = h * 0.16f, center = Offset(cx, cy))
    drawCircle(C_BLUE, radius = h * 0.075f, center = Offset(cx, cy))
    // Packets moving between outer nodes and the centre.
    for (i in 0 until 4) {
        val ang = i * PI / 2.0 + 0.6
        val dist = h * 0.18f + h * 0.18f * ((t * 1.2f + i * 0.25f) % 1f)
        val nx = cx + (cosd(ang) * dist).toFloat()
        val ny = cy + (sind(ang) * dist).toFloat()
        drawCircle(if (i % 2 == 0) C_CYAN else C_GREEN, radius = h * 0.022f, center = Offset(nx, ny))
        val ox = cx + (cosd(ang) * h * 0.40f).toFloat()
        val oy = cy + (sind(ang) * h * 0.34f).toFloat()
        drawCircle(C_PANEL2, radius = h * 0.040f, center = Offset(ox, oy))
        outline(C_STROKE, ox - h * 0.040f, oy - h * 0.040f, h * 0.080f, h * 0.080f, h * 0.040f, 1.2f)
    }
    label(tm, "network / service unlocked", w * 0.5f, h * 0.84f, h * 0.042f, C_MUTED, center = true, alpha = 0.8f)
}

private fun DrawScope.sceneGeneric(t: Float, w: Float, h: Float, tm: TextMeasurer) {
    val cx = w * 0.5f
    val cy = h * 0.44f
    val on = wave01(t, 1f) > 0.35f
    val pulse = 0.55f + 0.45f * wave01(t, 2f)
    // Glow rings.
    drawCircle(C_BLUE.copy(alpha = 0.10f * pulse), radius = h * 0.32f, center = Offset(cx, cy))
    drawCircle(C_BLUE.copy(alpha = 0.08f * pulse), radius = h * 0.44f, center = Offset(cx, cy), style = Stroke(width = 1.5f))
    // Big animated toggle.
    val tw = w * 0.34f
    val th = h * 0.20f
    val tx = cx - tw / 2f
    val ty = cy - th / 2f
    box(if (on) C_BLUE.copy(alpha = 0.55f) else C_PANEL2, tx, ty, tw, th, th / 2f)
    outline(if (on) C_BLUE else C_STROKE, tx, ty, tw, th, th / 2f, 1.8f)
    val knobX = if (on) tx + tw - th / 2f else tx + th / 2f
    drawCircle(C_TEXT, radius = th * 0.36f, center = Offset(knobX, ty + th / 2f))
    label(tm, if (on) "ON" else "OFF", cx, cy + th * 0.85f, h * 0.060f, if (on) C_GREEN else C_MUTED, weight = FontWeight.Bold, mono = true, center = true)
}

// Small trig aliases using degrees in radians style (input already in radians).
private fun cosd(rad: Double): Double = kotlin.math.cos(rad)
private fun sind(rad: Double): Double = kotlin.math.sin(rad)
