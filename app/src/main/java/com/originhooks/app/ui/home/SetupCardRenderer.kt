package com.originhooks.app.ui.home

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import com.originhooks.app.BuildConfig
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.model.HeroMascotStyle
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class SetupCardTheme(val key: String) {
    ORIGIN_DARK("origin_dark"),
    CLEAN_LIGHT("clean_light"),
    CYBER_NEON("cyber_neon"),
    AURORA_GLASS("aurora_glass");

    companion object {
        fun fromKey(key: String?): SetupCardTheme =
            entries.firstOrNull { it.key == key } ?: ORIGIN_DARK
    }
}

data class SetupCardData(
    val headline: String,
    val deviceModel: String,
    val originOsVersion: String,
    val androidVersion: String,
    val appVersion: String,
    val frameworkBanner: String,
    val isLsposedActive: Boolean,
    val enabledCount: Int,
    val confirmedCount: Int,
    val totalCount: Int,
    val highlightFeatures: List<String>,
    val remainingFeatureCount: Int,
    val mascotStyle: HeroMascotStyle,
    val companionMood: CompanionMood,
    val theme: SetupCardTheme,
    val includeMascot: Boolean,
    val includeFeatures: Boolean,
    val includeImpactStats: Boolean,
    val impactTodayTotal: Long,
    val impactAllTimeTotal: Long,
    val bypassDurationText: String,
    val labelHooksActive: String,
    val labelVerified: String,
    val labelFramework: String,
    val labelHighlights: String,
    val labelImpact: String,
    val labelToday: String,
    val labelTotal: String,
    val labelBypass: String,
    val labelMoreFmt: String,
    val statusActiveText: String,
    val statusStandbyText: String,
)

private data class CardPalette(
    val bgTop: Int,
    val bgBottom: Int,
    val orbA: Int,
    val orbB: Int,
    val surface: Int,
    val surfaceBorder: Int,
    val chipBg: Int,
    val chipText: Int,
    val title: Int,
    val subtitle: Int,
    val muted: Int,
    val accent: Int,
    val accentSecondary: Int,
)

private fun paletteFor(theme: SetupCardTheme): CardPalette = when (theme) {
    SetupCardTheme.ORIGIN_DARK -> CardPalette(
        bgTop = Color.parseColor("#0A101D"),
        bgBottom = Color.parseColor("#111D32"),
        orbA = Color.parseColor("#10B981"),
        orbB = Color.parseColor("#38BDF8"),
        surface = Color.argb(175, 22, 34, 56),
        surfaceBorder = Color.argb(65, 255, 255, 255),
        chipBg = Color.argb(50, 16, 185, 129),
        chipText = Color.parseColor("#D1FAE5"),
        title = Color.parseColor("#F8FAFC"),
        subtitle = Color.parseColor("#CBD5E1"),
        muted = Color.parseColor("#94A3B8"),
        accent = Color.parseColor("#34D399"),
        accentSecondary = Color.parseColor("#38BDF8"),
    )
    SetupCardTheme.CLEAN_LIGHT -> CardPalette(
        bgTop = Color.parseColor("#F5F8FD"),
        bgBottom = Color.parseColor("#E7EFFA"),
        orbA = Color.parseColor("#3B82F6"),
        orbB = Color.parseColor("#10B981"),
        surface = Color.argb(232, 255, 255, 255),
        surfaceBorder = Color.argb(38, 15, 23, 42),
        chipBg = Color.argb(26, 37, 99, 235),
        chipText = Color.parseColor("#1E3A8A"),
        title = Color.parseColor("#0F172A"),
        subtitle = Color.parseColor("#334155"),
        muted = Color.parseColor("#64748B"),
        accent = Color.parseColor("#2563EB"),
        accentSecondary = Color.parseColor("#059669"),
    )
    SetupCardTheme.CYBER_NEON -> CardPalette(
        bgTop = Color.parseColor("#090910"),
        bgBottom = Color.parseColor("#1A0B24"),
        orbA = Color.parseColor("#FF2E63"),
        orbB = Color.parseColor("#08D9D6"),
        surface = Color.argb(185, 22, 16, 36),
        surfaceBorder = Color.argb(95, 255, 46, 99),
        chipBg = Color.argb(48, 8, 217, 214),
        chipText = Color.parseColor("#CCFBF1"),
        title = Color.parseColor("#FFFFFF"),
        subtitle = Color.parseColor("#E2E8F0"),
        muted = Color.parseColor("#A5B4FC"),
        accent = Color.parseColor("#FF2E63"),
        accentSecondary = Color.parseColor("#08D9D6"),
    )
    SetupCardTheme.AURORA_GLASS -> CardPalette(
        bgTop = Color.parseColor("#0E1030"),
        bgBottom = Color.parseColor("#0A2B3C"),
        orbA = Color.parseColor("#8B5CF6"),
        orbB = Color.parseColor("#2DD4BF"),
        surface = Color.argb(145, 255, 255, 255),
        surfaceBorder = Color.argb(85, 255, 255, 255),
        chipBg = Color.argb(56, 139, 92, 246),
        chipText = Color.parseColor("#F5F3FF"),
        title = Color.parseColor("#FFFFFF"),
        subtitle = Color.parseColor("#E0E7FF"),
        muted = Color.parseColor("#C7D2FE"),
        accent = Color.parseColor("#A78BFA"),
        accentSecondary = Color.parseColor("#2DD4BF"),
    )
}

/**
 * Curated priority order so the Setup Card highlights the user's most recognizable
 * visual & flagship OriginHooks tweaks first.
 */
val SETUP_CARD_SIGNATURE_PRIORITY: List<String> = listOf(
    FeatureRegistry.FEATURE_FREESTYLE_CONTROL_CENTER,
    FeatureRegistry.FEATURE_IOS26_CONTROL_CENTER,
    FeatureRegistry.FEATURE_LOCKSCREEN_LIQUID_THEME,
    FeatureRegistry.FEATURE_LOCKSCREEN_CLOCK_TEMPLATES,
    FeatureRegistry.FEATURE_CUSTOM_FINGERPRINT_ICON,
    FeatureRegistry.FEATURE_TOUCHDOT_CUSTOM_POINTER,
    FeatureRegistry.FEATURE_ISLAND_LYRIC_STRIP,
    FeatureRegistry.FEATURE_MUSIC_ISLAND_VISUALIZER,
    FeatureRegistry.FEATURE_ISLAND_GLOW,
    FeatureRegistry.FEATURE_ROG_REALTIME_HUD,
    FeatureRegistry.FEATURE_AUTO_BYPASS_CHARGE,
    FeatureRegistry.FEATURE_GAMECUBE_UNLOCK,
    FeatureRegistry.FEATURE_SYSTEM_FONT,
    FeatureRegistry.FEATURE_CIRCLE_TO_SEARCH,
    FeatureRegistry.FEATURE_CUSTOM_STATUS_BAR,
    FeatureRegistry.FEATURE_MATERIAL_NOTIFICATIONS,
    FeatureRegistry.FEATURE_AOSP_VOLUME_BAR,
    FeatureRegistry.FEATURE_LAUNCHER_GENIE_ANIM,
    FeatureRegistry.FEATURE_CRT_SCREEN_OFF,
    FeatureRegistry.FEATURE_FCM_FIX,
    FeatureRegistry.FEATURE_REFRESH_RATE_LOCK,
    FeatureRegistry.FEATURE_UNLOCK_CN_GMS,
)

/**
 * Renders a high-resolution PNG poster showcasing the user's OriginHooks setup.
 * Scales all coordinates linearly from a 1080×1480 logical canvas so preview and export match 1:1.
 */
fun renderSetupCardBitmap(
    data: SetupCardData,
    width: Int = 1080,
    height: Int = 1480,
    ellenBitmap: Bitmap? = null,
): Bitmap {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val sx = width / 1080f
    val sy = height / 1480f
    canvas.save()
    canvas.scale(sx, sy)

    val p = paletteFor(data.theme)
    val W = 1080f
    val H = 1480f
    val pad = 64f

    // 1. Background vertical gradient
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(0f, 0f, W * 0.4f, H, p.bgTop, p.bgBottom, Shader.TileMode.CLAMP)
    }
    canvas.drawRect(0f, 0f, W, H, bgPaint)

    // 2. Ambient radial glow orbs
    val orbAlpha = if (data.theme == SetupCardTheme.CLEAN_LIGHT) 48 else 95
    val orbPaintA = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(
            W * 0.86f,
            H * 0.14f,
            460f,
            intArrayOf(
                Color.argb(orbAlpha, Color.red(p.orbA), Color.green(p.orbA), Color.blue(p.orbA)),
                Color.TRANSPARENT,
            ),
            null,
            Shader.TileMode.CLAMP,
        )
    }
    canvas.drawCircle(W * 0.86f, H * 0.14f, 460f, orbPaintA)

    val orbPaintB = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(
            W * 0.14f,
            H * 0.82f,
            480f,
            intArrayOf(
                Color.argb(orbAlpha, Color.red(p.orbB), Color.green(p.orbB), Color.blue(p.orbB)),
                Color.TRANSPARENT,
            ),
            null,
            Shader.TileMode.CLAMP,
        )
    }
    canvas.drawCircle(W * 0.14f, H * 0.82f, 480f, orbPaintB)

    // For AURORA_GLASS use darker translucent glass panels for high contrast
    val cardFill = if (data.theme == SetupCardTheme.AURORA_GLASS) {
        Color.argb(120, 15, 23, 52)
    } else {
        p.surface
    }
    val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = cardFill
        style = Paint.Style.FILL
    }
    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = p.surfaceBorder
        style = Paint.Style.STROKE
        strokeWidth = 2.4f
    }

    // 3. Outer subtle frame
    val outerRect = RectF(28f, 28f, W - 28f, H - 28f)
    canvas.drawRoundRect(outerRect, 48f, 48f, borderPaint)

    // 4. Top Brand Strip
    var cursorY = 104f
    val brandPillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(46, Color.red(p.accent), Color.green(p.accent), Color.blue(p.accent))
    }
    val brandTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = p.accent
        textSize = 26f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        letterSpacing = 0.08f
    }
    val brandLabel = "ORIGINHOOKS · v${data.appVersion}"
    val brandW = brandTextPaint.measureText(brandLabel) + 46f
    val brandRect = RectF(pad, cursorY - 36f, pad + brandW, cursorY + 18f)
    canvas.drawRoundRect(brandRect, 27f, 27f, brandPillPaint)
    canvas.drawText(brandLabel, pad + 23f, cursorY + 1f, brandTextPaint)

    // Right status pill (ACTIVE / STANDBY)
    val statusColor = if (data.isLsposedActive) Color.parseColor("#10B981") else Color.parseColor("#F59E0B")
    val statusText = if (data.isLsposedActive) data.statusActiveText else data.statusStandbyText
    val statusTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = statusColor
        textSize = 24f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val statusPillW = statusTextPaint.measureText(statusText) + 64f
    val statusRect = RectF(W - pad - statusPillW, cursorY - 36f, W - pad, cursorY + 18f)
    val statusBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(42, Color.red(statusColor), Color.green(statusColor), Color.blue(statusColor))
    }
    canvas.drawRoundRect(statusRect, 27f, 27f, statusBgPaint)
    val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = statusColor }
    canvas.drawCircle(statusRect.left + 24f, statusRect.centerY(), 7.5f, dotPaint)
    canvas.drawText(statusText, statusRect.left + 42f, cursorY + 1f, statusTextPaint)

    // 5. Hero Headline + Device Info + Optional Mascot
    cursorY = 180f
    val heroCardH = 264f
    val heroRect = RectF(pad, cursorY, W - pad, cursorY + heroCardH)
    canvas.drawRoundRect(heroRect, 38f, 38f, cardPaint)
    canvas.drawRoundRect(heroRect, 38f, 38f, borderPaint)

    val textMaxW = if (data.includeMascot) heroRect.width() - 290f else heroRect.width() - 72f
    val headlinePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = p.title
        textSize = 52f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val ellipsizedHeadline = TextUtils.ellipsize(
        data.headline.ifBlank { "My OriginOS Setup" },
        headlinePaint,
        textMaxW,
        TextUtils.TruncateAt.END,
    ).toString()
    canvas.drawText(ellipsizedHeadline, heroRect.left + 38f, heroRect.top + 88f, headlinePaint)

    val devicePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = p.subtitle
        textSize = 31f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val ellipsizedDevice = TextUtils.ellipsize(
        data.deviceModel,
        devicePaint,
        textMaxW,
        TextUtils.TruncateAt.END,
    ).toString()
    canvas.drawText(ellipsizedDevice, heroRect.left + 38f, heroRect.top + 148f, devicePaint)

    val osPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = p.muted
        textSize = 25f
    }
    val osLine = TextUtils.ellipsize(
        "${data.originOsVersion}  ·  Android ${data.androidVersion}",
        osPaint,
        textMaxW,
        TextUtils.TruncateAt.END,
    ).toString()
    canvas.drawText(osLine, heroRect.left + 38f, heroRect.top + 196f, osPaint)

    val fwLine = TextUtils.ellipsize(
        data.frameworkBanner,
        osPaint,
        textMaxW,
        TextUtils.TruncateAt.END,
    ).toString()
    canvas.drawText(fwLine, heroRect.left + 38f, heroRect.top + 234f, osPaint)

    if (data.includeMascot) {
        drawMascotOnAndroidCanvas(
            canvas = canvas,
            style = data.mascotStyle,
            mood = data.companionMood,
            cx = heroRect.right - 126f,
            cy = heroRect.centerY() + 6f,
            radius = 74f,
            ellenBitmap = ellenBitmap,
        )
    }

    // 6. Three KPI Stat Tiles (Hooks Active · Verified · Framework)
    cursorY = heroRect.bottom + 28f
    val kpiGap = 20f
    val kpiW = (W - pad * 2f - kpiGap * 2f) / 3f
    val kpiH = 148f

    drawKpiTile(
        canvas = canvas,
        rect = RectF(pad, cursorY, pad + kpiW, cursorY + kpiH),
        label = data.labelHooksActive,
        value = "${data.enabledCount}/${data.totalCount}",
        valueColor = p.accent,
        cardPaint = cardPaint,
        borderPaint = borderPaint,
        labelColor = p.muted,
    )
    drawKpiTile(
        canvas = canvas,
        rect = RectF(pad + kpiW + kpiGap, cursorY, pad + kpiW * 2f + kpiGap, cursorY + kpiH),
        label = data.labelVerified,
        value = data.confirmedCount.toString(),
        valueColor = p.accentSecondary,
        cardPaint = cardPaint,
        borderPaint = borderPaint,
        labelColor = p.muted,
    )
    val shortFw = data.frameworkBanner.substringBefore(' ').ifBlank { "LSPosed" }.take(12)
    drawKpiTile(
        canvas = canvas,
        rect = RectF(pad + (kpiW + kpiGap) * 2f, cursorY, W - pad, cursorY + kpiH),
        label = data.labelFramework,
        value = shortFw,
        valueColor = p.title,
        cardPaint = cardPaint,
        borderPaint = borderPaint,
        labelColor = p.muted,
    )
    cursorY += kpiH + 28f

    // 7. Signature Features Card (Optional)
    if (data.includeFeatures) {
        val featCardH = if (data.includeImpactStats) 420f else 590f
        val featRect = RectF(pad, cursorY, W - pad, cursorY + featCardH)
        canvas.drawRoundRect(featRect, 36f, 36f, cardPaint)
        canvas.drawRoundRect(featRect, 36f, 36f, borderPaint)

        val secPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.muted
            textSize = 23f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.09f
        }
        canvas.drawText(data.labelHighlights, featRect.left + 36f, featRect.top + 58f, secPaint)

        val chipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = p.chipBg }
        val chipStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(65, Color.red(p.accent), Color.green(p.accent), Color.blue(p.accent))
            style = Paint.Style.STROKE
            strokeWidth = 1.8f
        }
        val chipTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.chipText
            textSize = 26f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        val chips = buildList {
            addAll(data.highlightFeatures)
            if (data.remainingFeatureCount > 0) {
                add(String.format(Locale.US, data.labelMoreFmt, data.remainingFeatureCount))
            }
        }

        if (chips.isEmpty()) {
            val emptyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = p.muted
                textSize = 28f
            }
            canvas.drawText("OriginOS Stock + OriginHooks Ready", featRect.left + 36f, featRect.top + 132f, emptyPaint)
        } else {
            val startX = featRect.left + 36f
            val maxRight = featRect.right - 36f
            var x = startX
            var y = featRect.top + 96f
            val chipH = 58f
            val chipGapX = 16f
            val chipGapY = 16f
            val maxChipW = maxRight - startX

            for (rawChip in chips) {
                val label = TextUtils.ellipsize(
                    rawChip,
                    chipTextPaint,
                    maxChipW - 44f,
                    TextUtils.TruncateAt.END,
                ).toString()
                val cw = (chipTextPaint.measureText(label) + 44f).coerceAtMost(maxChipW)
                if (x + cw > maxRight && x > startX) {
                    x = startX
                    y += chipH + chipGapY
                }
                if (y + chipH > featRect.bottom - 24f) break

                val cRect = RectF(x, y, x + cw, y + chipH)
                canvas.drawRoundRect(cRect, 29f, 29f, chipPaint)
                canvas.drawRoundRect(cRect, 29f, 29f, chipStrokePaint)
                val baseline = cRect.centerY() - (chipTextPaint.descent() + chipTextPaint.ascent()) / 2f
                canvas.drawText(label, cRect.left + 22f, baseline, chipTextPaint)
                x += cw + chipGapX
            }
        }
        cursorY = featRect.bottom + 28f
    }

    // 8. Impact Stats Strip (Optional)
    if (data.includeImpactStats) {
        val impH = 196f
        val impRect = RectF(pad, cursorY, W - pad, cursorY + impH)
        canvas.drawRoundRect(impRect, 36f, 36f, cardPaint)
        canvas.drawRoundRect(impRect, 36f, 36f, borderPaint)

        val secPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.muted
            textSize = 23f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.09f
        }
        canvas.drawText(data.labelImpact, impRect.left + 36f, impRect.top + 54f, secPaint)

        val colW = (impRect.width() - 72f) / 3f
        val baseX = impRect.left + 36f
        val valY = impRect.top + 124f
        val lblY = impRect.top + 162f

        val cols = listOf(
            Triple(data.impactTodayTotal.toString(), data.labelToday, p.title),
            Triple(data.impactAllTimeTotal.toString(), data.labelTotal, p.accent),
            Triple(data.bypassDurationText, data.labelBypass, p.accentSecondary),
        )
        val valPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 46f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val lblPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.muted
            textSize = 24f
        }
        cols.forEachIndexed { idx, (value, label, color) ->
            valPaint.color = color
            val cx = baseX + colW * idx
            canvas.drawText(value, cx, valY, valPaint)
            canvas.drawText(label, cx, lblY, lblPaint)
        }
    }

    // 9. Footer Signature
    val footerY = H - 96f
    val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(pad, footerY - 46f, W - pad, footerY - 46f, p.accent, p.accentSecondary, Shader.TileMode.CLAMP)
        strokeWidth = 3f
    }
    canvas.drawLine(pad, footerY - 46f, W - pad, footerY - 46f, linePaint)

    val footerBold = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = p.title
        textSize = 26f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val footerMuted = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = p.muted
        textSize = 23f
    }
    val dateStamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    canvas.drawText("OriginHooks · OriginOS 5 / 6 / 7", pad, footerY, footerBold)
    val rightText = "github.com/Doctor1911/OriginHooks  ·  $dateStamp"
    val rightW = footerMuted.measureText(rightText)
    canvas.drawText(rightText, W - pad - rightW, footerY, footerMuted)

    canvas.restore()
    return bmp
}

private fun drawKpiTile(
    canvas: Canvas,
    rect: RectF,
    label: String,
    value: String,
    valueColor: Int,
    cardPaint: Paint,
    borderPaint: Paint,
    labelColor: Int,
) {
    canvas.drawRoundRect(rect, 32f, 32f, cardPaint)
    canvas.drawRoundRect(rect, 32f, 32f, borderPaint)

    val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = labelColor
        textSize = 21f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        letterSpacing = 0.06f
    }
    val valuePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = valueColor
        textSize = 44f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val safeValue = TextUtils.ellipsize(value, valuePaint, rect.width() - 44f, TextUtils.TruncateAt.END).toString()
    canvas.drawText(label, rect.left + 26f, rect.top + 48f, labelPaint)
    canvas.drawText(safeValue, rect.left + 26f, rect.top + 114f, valuePaint)
}

/**
 * Saves the Setup Card PNG to `/sdcard/Originhooks/` (with timestamped filename),
 * automatically falling back to MediaStore (`Pictures/OriginHooks/`) on scoped storage.
 */
fun saveSetupCardPng(context: Context, bitmap: Bitmap): Result<String> = runCatching {
    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    val fileName = "OriginHooks_Setup_$stamp.png"

    val directDir = File("/sdcard/Originhooks")
    val directResult = runCatching {
        if (!directDir.exists()) directDir.mkdirs()
        if (directDir.exists() && directDir.canWrite()) {
            val outFile = File(directDir, fileName)
            FileOutputStream(outFile).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
            outFile.absolutePath
        } else {
            null
        }
    }.getOrNull()
    if (directResult != null) return@runCatching directResult

    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(
                MediaStore.Images.Media.RELATIVE_PATH,
                "${Environment.DIRECTORY_PICTURES}/OriginHooks",
            )
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
    }
    val resolver = context.contentResolver
    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        ?: error("MediaStore insert returned null")
    resolver.openOutputStream(uri)?.use { os ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, os)
    } ?: error("Cannot open output stream")
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
        resolver.update(uri, done, null, null)
    }
    "Pictures/OriginHooks/$fileName"
}

/**
 * Exports the Setup Card PNG to cache and opens the system Android Share Sheet via FileProvider.
 */
fun shareSetupCardPng(
    context: Context,
    bitmap: Bitmap,
    chooserTitle: String,
): Result<Unit> = runCatching {
    val dir = File(context.cacheDir, "setup_cards").apply { mkdirs() }
    val outFile = File(dir, "originhooks_setup_card.png")
    FileOutputStream(outFile).use { fos ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
    }
    val uri = FileProvider.getUriForFile(
        context,
        "${BuildConfig.APPLICATION_ID}.fileprovider",
        outFile,
    )
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = Intent.createChooser(shareIntent, chooserTitle).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(chooser)
}
