package com.originhooks.app.ui.miuix

import android.annotation.SuppressLint
import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.data.RootShellHelper
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.adaptive.Card
import com.originhooks.app.ui.adaptive.HorizontalDivider
import com.originhooks.app.ui.adaptive.Scaffold
import com.originhooks.app.ui.adaptive.Slider
import com.originhooks.app.ui.adaptive.SmallTitle
import com.originhooks.app.ui.adaptive.SwitchPreference
import com.originhooks.app.ui.adaptive.TextButton
import com.originhooks.app.ui.adaptive.TopAppBar
import com.originhooks.app.ui.theme.originTopBarColor
import com.originhooks.app.xposed.handlers.LockscreenLiquidConfig
import com.originhooks.app.xposed.handlers.LockscreenLiquidPhysics
import com.originhooks.app.xposed.handlers.LockscreenLiquidShader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val PREVIEW_PHOTO_FILENAME = "lockscreen_liquid_preview.jpg"
private val LIQUID_SCOPE_GREEN = Color(0xFF2E9E5B)
private val LIQUID_SCOPE_WARN = Color(0xFFD97706)

@Composable
private fun LiquidChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    val bg = if (selected) {
        MiuixTheme.colorScheme.primary.copy(alpha = 0.22f)
    } else {
        MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f)
    }
    val border = if (selected) {
        MiuixTheme.colorScheme.primary
    } else {
        MiuixTheme.colorScheme.onSurface.copy(alpha = 0.14f)
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(bg)
            .border(if (selected) 1.5.dp else 1.dp, border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.body2,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * Native View hosting the exact same AGSL RuntimeShader + 2D Damped Spring / Water Ripple
 * physics used inside SystemUI, allowing users to test-squish & tune parameters live inside
 * settings before locking the screen.
 */
@SuppressLint("ViewConstructor")
private class LiveLiquidPreviewView(context: Context) : FrameLayout(context) {

    private val imageView = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
    }
    private val physics = LockscreenLiquidPhysics()
    private val shader = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        LockscreenLiquidShader()
    } else {
        null
    }
    private var settings = LockscreenLiquidConfig.Settings(enabled = true)
    private var defaultBitmap: Bitmap? = null
    private var lastAppliedBitmap: Bitmap? = null
    private var choreographerRunning = false
    private var lastFrameNs = 0L
    private var autoBouncePulseIdx = 0
    private var isUserTouching = false

    private val autoBounceRunnable = object : Runnable {
        override fun run() {
            if (!isAttachedToWindow || !settings.autoBounceEnabled) return
            if (!isUserTouching) {
                if (physics.triggerAutoBounce(autoBouncePulseIdx++, SystemClock.uptimeMillis())) {
                    startLoop()
                }
            }
            postDelayed(this, (settings.autoBounceIntervalDs * 100L).coerceAtLeast(1000L))
        }
    }

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!choreographerRunning) return
            val dt = if (lastFrameNs > 0L) {
                ((frameTimeNanos - lastFrameNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
            } else {
                1f / 120f
            }
            lastFrameNs = frameTimeNanos

            val alive = physics.step(dt)
            if (alive) {
                applyShader()
                Choreographer.getInstance().postFrameCallback(this)
            } else {
                choreographerRunning = false
                lastFrameNs = 0L
                clearShader()
            }
        }
    }

    init {
        addView(imageView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        isClickable = true
        setPreviewBitmap(null)
    }

    fun setPreviewBitmap(bitmap: Bitmap?) {
        val target = bitmap ?: (defaultBitmap ?: createDefaultArtworkBitmap().also { defaultBitmap = it })
        if (lastAppliedBitmap === target) return
        lastAppliedBitmap = target
        imageView.setImageBitmap(target)
    }

    fun updateSettings(next: LockscreenLiquidConfig.Settings) {
        val prevAuto = settings.autoBounceEnabled
        val prevInterval = settings.autoBounceIntervalDs
        settings = next
        val w = width.toFloat().coerceAtLeast(360f)
        val h = height.toFloat().coerceAtLeast(680f)
        physics.configure(next, w, h)
        if (!next.autoBounceEnabled) {
            removeCallbacks(autoBounceRunnable)
        } else if (!prevAuto || prevInterval != next.autoBounceIntervalDs) {
            removeCallbacks(autoBounceRunnable)
            postDelayed(autoBounceRunnable, if (!prevAuto) 350L else (next.autoBounceIntervalDs * 100L))
        }
    }

    fun triggerShakeTest() {
        val now = SystemClock.uptimeMillis()
        if (physics.onLinearAcceleration(11.5f, -7.5f, 4.0f, now)) {
            startLoop()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 10 && h > 10) {
            physics.updateSurfaceSize(w.toFloat(), h.toFloat())
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val now = SystemClock.uptimeMillis()
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isUserTouching = true
                parent?.requestDisallowInterceptTouchEvent(true)
                if (physics.onTouchDown(event.x, event.y, now)) {
                    startLoop()
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (physics.onTouchMove(event.x, event.y, now)) {
                    startLoop()
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isUserTouching = false
                parent?.requestDisallowInterceptTouchEvent(false)
                if (physics.onTouchUp(now)) {
                    startLoop()
                }
                if (settings.autoBounceEnabled) {
                    removeCallbacks(autoBounceRunnable)
                    postDelayed(autoBounceRunnable, (settings.autoBounceIntervalDs * 100L).coerceAtLeast(1000L))
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        stopAndRelease()
    }

    fun stopAndRelease() {
        isUserTouching = false
        removeCallbacks(autoBounceRunnable)
        choreographerRunning = false
        lastFrameNs = 0L
        runCatching { Choreographer.getInstance().removeFrameCallback(frameCallback) }
        clearShader()
        physics.reset()
        shader?.release()
    }

    private fun startLoop() {
        if (choreographerRunning) return
        choreographerRunning = true
        lastFrameNs = 0L
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    private fun applyShader() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val s = shader ?: return
        val w = imageView.width.toFloat()
        val h = imageView.height.toFloat()
        if (w < 2f || h < 2f) return
        val effect = s.buildRenderEffect(
            physics = physics,
            mode = settings.mode,
            viewWidth = w,
            viewHeight = h,
            viewOriginX = 0f,
            viewOriginY = 0f,
            clampEdges = true,
        )
        imageView.setRenderEffect(effect)
    }

    private fun clearShader() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            imageView.setRenderEffect(null)
        }
    }
}

private fun createDefaultArtworkBitmap(): Bitmap {
    val w = 540
    val h = 1020
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            0f,
            0f,
            w.toFloat(),
            h.toFloat(),
            intArrayOf(
                AndroidColor.parseColor("#1D2645"),
                AndroidColor.parseColor("#3B2F63"),
                AndroidColor.parseColor("#7E467A"),
                AndroidColor.parseColor("#2A486B"),
            ),
            floatArrayOf(0f, 0.35f, 0.72f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

    // Soft glossy spheres so jelly distortion & water ripples are unmistakable
    val orbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    orbPaint.shader = LinearGradient(
        100f,
        280f,
        440f,
        660f,
        AndroidColor.parseColor("#FF9EC4"),
        AndroidColor.parseColor("#7CE8FF"),
        Shader.TileMode.CLAMP,
    )
    c.drawCircle(w * 0.50f, h * 0.48f, w * 0.30f, orbPaint)

    orbPaint.shader = LinearGradient(
        180f,
        520f,
        490f,
        850f,
        AndroidColor.parseColor("#FFD180"),
        AndroidColor.parseColor("#FF7597"),
        Shader.TileMode.CLAMP,
    )
    orbPaint.alpha = 210
    c.drawCircle(w * 0.68f, h * 0.67f, w * 0.19f, orbPaint)

    orbPaint.shader = LinearGradient(
        40f,
        540f,
        280f,
        780f,
        AndroidColor.parseColor("#80D8FF"),
        AndroidColor.parseColor("#A78BFA"),
        Shader.TileMode.CLAMP,
    )
    orbPaint.alpha = 200
    c.drawCircle(w * 0.28f, h * 0.64f, w * 0.16f, orbPaint)

    // Subtle geometric grid lines to make refraction/warp pop visually
    val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.argb(38, 255, 255, 255)
        strokeWidth = 2f
    }
    var x = 54f
    while (x < w) {
        c.drawLine(x, 0f, x, h.toFloat(), gridPaint)
        x += 54f
    }
    var y = 54f
    while (y < h) {
        c.drawLine(0f, y, w.toFloat(), y, gridPaint)
        y += 54f
    }

    // Specular highlight arc on central jelly orb
    val specPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.argb(110, 255, 255, 255)
        style = Paint.Style.FILL
    }
    c.drawOval(RectF(w * 0.34f, h * 0.37f, w * 0.56f, h * 0.43f), specPaint)
    return bmp
}

private fun loadSavedPreviewBitmap(context: Context): Bitmap? {
    val file = File(context.filesDir, PREVIEW_PHOTO_FILENAME)
    if (!file.isFile) return null
    return runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
}

private fun decodeDownsampledAndSavePreview(context: Context, srcFile: File): Bitmap? {
    if (!srcFile.isFile || srcFile.length() <= 0L) return null
    return runCatching {
        val optsBounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(srcFile.absolutePath, optsBounds)
        if (optsBounds.outWidth <= 0 || optsBounds.outHeight <= 0) return@runCatching null
        val maxDim = max(optsBounds.outWidth, optsBounds.outHeight).coerceAtLeast(1)
        var sample = 1
        while (maxDim / sample > 1280) {
            sample *= 2
        }
        val optsDecode = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = BitmapFactory.decodeFile(srcFile.absolutePath, optsDecode) ?: return@runCatching null
        val outFile = File(context.filesDir, PREVIEW_PHOTO_FILENAME)
        FileOutputStream(outFile).use { fos ->
            decoded.compress(Bitmap.CompressFormat.JPEG, 92, fos)
        }
        decoded
    }.getOrNull()
}

/**
 * Reads the device's current lockscreen wallpaper directly so the user can align zones without
 * manually exporting/re-importing an image.
 *
 * Strategy:
 * 1. Try Android's `WallpaperManager.getWallpaperFile(FLAG_LOCK)` (and `FLAG_SYSTEM` fallback).
 * 2. Fall back to root copy via [RootShellHelper] reading the active lockscreen wallpaper files
 *    (`/data/system/users/<uid>/wallpaper_lock`, `wallpaper_lock_orig`, Vivo `/data/bbkcore/background`,
 *    or shared home/lock `wallpaper`).
 */
@SuppressLint("MissingPermission")
private suspend fun loadCurrentLockscreenWallpaper(context: Context): Bitmap? = withContext(Dispatchers.IO) {
    val tmpFile = File(context.cacheDir, "lockscreen_liquid_sys_wall.tmp")
    try {
        // Tier 1: WallpaperManager API (works if permission is granted)
        val wm = runCatching { WallpaperManager.getInstance(context) }.getOrNull()
        if (wm != null) {
            for (flag in intArrayOf(WallpaperManager.FLAG_LOCK, WallpaperManager.FLAG_SYSTEM)) {
                val decoded = runCatching {
                    wm.getWallpaperFile(flag)?.use { pfd ->
                        FileInputStream(pfd.fileDescriptor).use { fis ->
                            FileOutputStream(tmpFile).use { fos -> fis.copyTo(fos) }
                        }
                        decodeDownsampledAndSavePreview(context, tmpFile)
                    }
                }.getOrNull()
                if (decoded != null) return@withContext decoded
            }
        }

        // Tier 2: Root copy from system lockscreen wallpaper storage (OriginOS 5 & 6)
        val userId = Process.myUid() / 100_000
        val dstPath = tmpFile.absolutePath.replace("'", "'\\''")
        val script = """
            U=$userId
            DST='$dstPath'
            SRC=""
            for f in \
              "/data/system/users/${'$'}U/wallpaper_lock" \
              "/data/system/users/${'$'}U/wallpaper_lock_orig" \
              "/data/bbkcore/background/user_lock.jpg" \
              "/data/bbkcore/background/background_lock.jpg" \
              "/data/bbkcore/background/suck_lock.png" \
              "/data/bbkcore/background/suck_lock.jpg" \
              "/data/system/users/${'$'}U/wallpaper" \
              "/data/system/users/${'$'}U/wallpaper_orig"; do
              if [ -s "${'$'}f" ]; then
                SRC="${'$'}f"
                break
              fi
            done
            if [ -z "${'$'}SRC" ]; then
              exit 2
            fi
            cp -f "${'$'}SRC" "${'$'}DST" && chmod 644 "${'$'}DST"
        """.trimIndent()
        val res = RootShellHelper.execScript(script, timeoutSec = 10L)
        if (!res.isSuccess) return@withContext null
        decodeDownsampledAndSavePreview(context, tmpFile)
    } finally {
        runCatching { if (tmpFile.exists()) tmpFile.delete() }
    }
}

private suspend fun importPreviewBitmap(context: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
    runCatching {
        val optsBounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, optsBounds)
        }
        val maxDim = max(optsBounds.outWidth, optsBounds.outHeight).coerceAtLeast(1)
        var sample = 1
        while (maxDim / sample > 1280) {
            sample *= 2
        }
        val optsDecode = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, optsDecode)
        } ?: return@runCatching null

        val outFile = File(context.filesDir, PREVIEW_PHOTO_FILENAME)
        FileOutputStream(outFile).use { fos ->
            decoded.compress(Bitmap.CompressFormat.JPEG, 90, fos)
        }
        decoded
    }.getOrNull()
}

@Suppress("LongMethod")
@Composable
fun LockscreenLiquidSettingsScreen(
    isFeatureEnabled: Boolean,
    onToggleFeature: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val scope = rememberCoroutineScope()
    val service = OriginHooksApplication.currentService
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    val isOriginOs7Plus = remember { Build.VERSION.SDK_INT >= 37 }
    val hasSystemUiScope = remember(service) {
        HookPreferences.getGrantedScopes(service).contains(FeatureRegistry.PKG_SYSTEMUI)
    }

    var mode by remember {
        mutableStateOf(HookPreferences.getLockscreenLiquidMode(context, service))
    }
    var areaMode by remember {
        mutableStateOf(HookPreferences.getLockscreenLiquidArea(context, service))
    }
    var zones by remember {
        mutableStateOf(
            LockscreenLiquidConfig.parseZones(
                HookPreferences.getLockscreenLiquidZones(context, service),
            ),
        )
    }
    var selectedZoneIdx by remember { mutableIntStateOf(0) }
    var strengthPct by remember {
        mutableIntStateOf(HookPreferences.getLockscreenLiquidStrength(context, service))
    }
    var bouncePct by remember {
        mutableIntStateOf(HookPreferences.getLockscreenLiquidBounce(context, service))
    }
    var fullRadiusPct by remember {
        mutableIntStateOf(HookPreferences.getLockscreenLiquidRadius(context, service))
    }
    var shakeEnabled by remember {
        mutableStateOf(HookPreferences.isLockscreenLiquidShakeEnabled(context, service))
    }
    var shakeSensPct by remember {
        mutableIntStateOf(HookPreferences.getLockscreenLiquidShakeSens(context, service))
    }
    var touchCapture by remember {
        mutableStateOf(HookPreferences.isLockscreenLiquidTouchCapture(context, service))
    }
    var autoBounceEnabled by remember {
        mutableStateOf(HookPreferences.isLockscreenLiquidAutoBounceEnabled(context, service))
    }
    var autoBounceIntervalDs by remember {
        mutableIntStateOf(HookPreferences.getLockscreenLiquidAutoBounceInterval(context, service))
    }
    var autoBouncePowerPct by remember {
        mutableIntStateOf(HookPreferences.getLockscreenLiquidAutoBouncePower(context, service))
    }

    // Preview canvas sub-mode: true = edit hotspot positions, false = live touch/squish test
    var editZonesMode by remember { mutableStateOf(false) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var loadingSystemWallpaper by remember { mutableStateOf(false) }
    var livePreviewView by remember { mutableStateOf<LiveLiquidPreviewView?>(null) }

    val deviceAspectRatio = remember(context) {
        val dm = context.resources.displayMetrics
        val shortSide = min(dm.widthPixels, dm.heightPixels).toFloat().coerceAtLeast(1f)
        val longSide = max(dm.widthPixels, dm.heightPixels).toFloat().coerceAtLeast(1f)
        (shortSide / longSide).coerceIn(0.42f, 0.58f)
    }

    LaunchedEffect(Unit) {
        val saved = withContext(Dispatchers.IO) { loadSavedPreviewBitmap(context) }
        if (saved != null) {
            previewBitmap = saved
        } else {
            loadingSystemWallpaper = true
            val sysBmp = loadCurrentLockscreenWallpaper(context)
            loadingSystemWallpaper = false
            if (sysBmp != null) {
                previewBitmap = sysBmp
            }
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val bmp = importPreviewBitmap(context, uri)
                if (bmp != null) {
                    previewBitmap = bmp
                }
            }
        }
    }

    val currentSettings = remember(
        mode,
        areaMode,
        zones,
        strengthPct,
        bouncePct,
        fullRadiusPct,
        shakeEnabled,
        shakeSensPct,
        touchCapture,
        autoBounceEnabled,
        autoBounceIntervalDs,
        autoBouncePowerPct,
    ) {
        LockscreenLiquidConfig.Settings(
            enabled = true,
            mode = mode,
            areaMode = areaMode,
            zones = zones,
            strengthPct = strengthPct,
            bouncePct = bouncePct,
            fullRadiusPct = fullRadiusPct,
            shakeEnabled = shakeEnabled,
            shakeSensPct = shakeSensPct,
            touchCaptureInZones = touchCapture,
            autoBounceEnabled = autoBounceEnabled,
            autoBounceIntervalDs = autoBounceIntervalDs,
            autoBouncePowerPct = autoBouncePowerPct,
        )
    }

    LaunchedEffect(currentSettings, livePreviewView) {
        livePreviewView?.updateSettings(currentSettings)
    }

    LaunchedEffect(previewBitmap, livePreviewView) {
        livePreviewView?.setPreviewBitmap(previewBitmap)
    }

    DisposableEffect(Unit) {
        onDispose {
            livePreviewView?.stopAndRelease()
            livePreviewView = null
        }
    }

    fun persistZones(next: List<LockscreenLiquidConfig.LiquidZone>) {
        val safe = if (next.isEmpty()) LockscreenLiquidConfig.defaultZones() else next.take(LockscreenLiquidConfig.MAX_ZONES)
        zones = safe
        if (selectedZoneIdx >= safe.size) selectedZoneIdx = safe.lastIndex
        HookPreferences.setLockscreenLiquidZones(
            context,
            service,
            LockscreenLiquidConfig.formatZones(safe),
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = strings.featLockscreenLiquidTitle,
                color = originTopBarColor(),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.padding(start = 8.dp)) {
                        Icon(AppIcons.Back, contentDescription = strings.back)
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 28.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Master toggle + SystemUI scope status
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.featLockscreenLiquidTitle,
                        summary = if (isOriginOs7Plus) {
                            strings.featOs7NativeRestriction
                        } else {
                            strings.featLockscreenLiquidDesc
                        },
                        checked = !isOriginOs7Plus && isFeatureEnabled,
                        enabled = !isOriginOs7Plus,
                        onCheckedChange = { checked ->
                            if (!isOriginOs7Plus) onToggleFeature(checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "System UI (com.android.systemui)",
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Text(
                            text = if (hasSystemUiScope) strings.liquidScopeReady else strings.liquidScopeMissing,
                            style = MiuixTheme.textStyles.footnote1,
                            fontWeight = FontWeight.SemiBold,
                            color = if (hasSystemUiScope) LIQUID_SCOPE_GREEN else LIQUID_SCOPE_WARN,
                        )
                    }
                }
            }

            // 2. Interactive Live Preview + Hotspot Editor
            item {
                SmallTitle(text = strings.liquidPreviewSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        // Top bar inside preview card: Test Live / Edit Zones / Shake Test
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            LiquidChip(
                                label = strings.liquidPreviewTestTab,
                                selected = !editZonesMode,
                                onClick = { editZonesMode = false },
                                modifier = Modifier.weight(1f),
                            )
                            if (areaMode == LockscreenLiquidConfig.AREA_ZONES) {
                                LiquidChip(
                                    label = strings.liquidPreviewEditZonesTab,
                                    selected = editZonesMode,
                                    onClick = { editZonesMode = true },
                                    modifier = Modifier.weight(1f),
                                )
                            } else {
                                LaunchedEffect(areaMode) {
                                    editZonesMode = false
                                }
                            }
                            if (!editZonesMode && shakeEnabled) {
                                LiquidChip(
                                    label = strings.liquidShakeTestBtn,
                                    selected = false,
                                    onClick = { livePreviewView?.triggerShakeTest() },
                                    modifier = Modifier.weight(0.85f),
                                )
                            }
                        }

                        // Phone-aspect lockscreen mockup (matches actual device aspect ratio for 1:1 zone alignment)
                        val frameShape = RoundedCornerShape(24.dp)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.66f)
                                .aspectRatio(deviceAspectRatio)
                                .clip(frameShape)
                                .border(2.dp, MiuixTheme.colorScheme.onSurface.copy(alpha = 0.20f), frameShape)
                                .background(Color(0xFF141824)),
                        ) {
                            if (!editZonesMode) {
                                AndroidView(
                                    modifier = Modifier.fillMaxSize(),
                                    factory = { ctx ->
                                        LiveLiquidPreviewView(ctx).apply {
                                            setPreviewBitmap(previewBitmap)
                                            updateSettings(currentSettings)
                                            livePreviewView = this
                                        }
                                    },
                                    update = { view ->
                                        livePreviewView = view
                                        view.setPreviewBitmap(previewBitmap)
                                        view.updateSettings(currentSettings)
                                    },
                                    onRelease = { view ->
                                        view.stopAndRelease()
                                        if (livePreviewView === view) livePreviewView = null
                                    },
                                )
                            } else {
                                // Static wallpaper preview + draggable hotspot ellipses
                                val imgBmp = remember(previewBitmap) {
                                    (previewBitmap ?: createDefaultArtworkBitmap()).asImageBitmap()
                                }
                                androidx.compose.foundation.Image(
                                    bitmap = imgBmp,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }

                            // Faux OriginOS lockscreen clock overlay (non-interactive, shows depth framing)
                            Column(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = 26.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    text = "Mon, Sep 14",
                                    color = Color.White.copy(alpha = 0.85f),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = "00:22",
                                    color = Color.White.copy(alpha = 0.92f),
                                    fontSize = 44.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = (-1).sp,
                                )
                            }

                            // Subtle hotspot outline indicator in Test mode (when Local Zones selected)
                            // and full drag-handle editor in Edit Zones mode.
                            if (areaMode == LockscreenLiquidConfig.AREA_ZONES) {
                                val accent = MiuixTheme.colorScheme.primary
                                val latestZones by rememberUpdatedState(zones)
                                val latestSelectedIdx by rememberUpdatedState(selectedZoneIdx)
                                ComposeCanvas(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .then(
                                            if (editZonesMode) {
                                                Modifier
                                                    .pointerInput(editZonesMode) {
                                                        detectTapGestures { pos ->
                                                            val curZones = latestZones
                                                            val w = size.width.toFloat().coerceAtLeast(1f)
                                                            val h = size.height.toFloat().coerceAtLeast(1f)
                                                            val nx = pos.x / w
                                                            val ny = pos.y / h
                                                            var best = -1
                                                            var bestD = Float.MAX_VALUE
                                                            curZones.forEachIndexed { idx, z ->
                                                                val d = hypot((nx - z.nx) / z.rx, (ny - z.ny) / z.ry)
                                                                if (d <= 1.35f && d < bestD) {
                                                                    bestD = d
                                                                    best = idx
                                                                }
                                                            }
                                                            if (best >= 0) {
                                                                selectedZoneIdx = best
                                                            } else {
                                                                // Tap empty spot moves currently selected zone there
                                                                val curIdx = latestSelectedIdx.coerceIn(0, curZones.lastIndex)
                                                                val cur = curZones[curIdx]
                                                                val updated = curZones.toMutableList()
                                                                updated[curIdx] = cur.copy(nx = nx, ny = ny).normalized()
                                                                persistZones(updated)
                                                            }
                                                        }
                                                    }
                                                    .pointerInput(editZonesMode) {
                                                        var draggingIdx = -1
                                                        detectDragGestures(
                                                            onDragStart = { start ->
                                                                val curZones = latestZones
                                                                val w = size.width.toFloat().coerceAtLeast(1f)
                                                                val h = size.height.toFloat().coerceAtLeast(1f)
                                                                val nx = start.x / w
                                                                val ny = start.y / h
                                                                var best = -1
                                                                var bestD = Float.MAX_VALUE
                                                                curZones.forEachIndexed { idx, z ->
                                                                    val d = hypot((nx - z.nx) / z.rx, (ny - z.ny) / z.ry)
                                                                    if (d <= 1.45f && d < bestD) {
                                                                        bestD = d
                                                                        best = idx
                                                                    }
                                                                }
                                                                draggingIdx = if (best >= 0) {
                                                                    best
                                                                } else {
                                                                    latestSelectedIdx.coerceIn(0, curZones.lastIndex)
                                                                }
                                                                selectedZoneIdx = draggingIdx
                                                            },
                                                            onDragEnd = { draggingIdx = -1 },
                                                            onDragCancel = { draggingIdx = -1 },
                                                            onDrag = { change, dragAmount ->
                                                                change.consume()
                                                                val curZones = latestZones
                                                                val idx = draggingIdx
                                                                if (idx in curZones.indices) {
                                                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                                                    val h = size.height.toFloat().coerceAtLeast(1f)
                                                                    val z = curZones[idx]
                                                                    val updated = curZones.toMutableList()
                                                                    updated[idx] = z.copy(
                                                                        nx = z.nx + dragAmount.x / w,
                                                                        ny = z.ny + dragAmount.y / h,
                                                                    ).normalized()
                                                                    persistZones(updated)
                                                                }
                                                            },
                                                        )
                                                    }
                                            } else {
                                                Modifier
                                            },
                                        ),
                                ) {
                                    val w = size.width
                                    val h = size.height
                                    val dash = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
                                    zones.forEachIndexed { idx, z ->
                                        val isSel = editZonesMode && idx == selectedZoneIdx
                                        val cx = z.nx * w
                                        val cy = z.ny * h
                                        val rx = z.rx * w
                                        val ry = z.ry * h
                                        val topLeft = Offset(cx - rx, cy - ry)
                                        val ovalSize = Size(rx * 2f, ry * 2f)
                                        val fillAlpha = when {
                                            isSel -> 0.24f
                                            editZonesMode -> 0.14f
                                            else -> 0.05f
                                        }
                                        val strokeAlpha = when {
                                            isSel -> 0.95f
                                            editZonesMode -> 0.65f
                                            else -> 0.35f
                                        }
                                        drawOval(
                                            color = (if (isSel) accent else Color.White).copy(alpha = fillAlpha),
                                            topLeft = topLeft,
                                            size = ovalSize,
                                        )
                                        drawOval(
                                            color = (if (isSel) accent else Color.White).copy(alpha = strokeAlpha),
                                            topLeft = topLeft,
                                            size = ovalSize,
                                            style = Stroke(
                                                width = if (isSel) 3.dp.toPx() else 1.5.dp.toPx(),
                                                pathEffect = if (isSel) null else dash,
                                            ),
                                        )
                                        if (editZonesMode) {
                                            drawCircle(
                                                color = if (isSel) accent else Color.White.copy(alpha = 0.85f),
                                                radius = 5.dp.toPx(),
                                                center = Offset(cx, cy),
                                            )
                                        }
                                    }
                                }
                            }

                            // Bottom hint pill inside preview
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 14.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.Black.copy(alpha = 0.48f))
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = if (editZonesMode) {
                                        strings.liquidPreviewDragHint
                                    } else {
                                        strings.liquidPreviewTouchHint
                                    },
                                    color = Color.White.copy(alpha = 0.92f),
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        // Preview wallpaper actions: load live lockscreen / pick gallery / reset
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TextButton(
                                text = if (loadingSystemWallpaper) {
                                    strings.liquidLoadLockscreenLoading
                                } else {
                                    strings.liquidLoadLockscreenBtn
                                },
                                enabled = !loadingSystemWallpaper,
                                onClick = {
                                    scope.launch {
                                        loadingSystemWallpaper = true
                                        val bmp = loadCurrentLockscreenWallpaper(context)
                                        loadingSystemWallpaper = false
                                        if (bmp != null) {
                                            previewBitmap = bmp
                                            Toast.makeText(
                                                context,
                                                strings.liquidLoadLockscreenOk,
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        } else {
                                            Toast.makeText(
                                                context,
                                                strings.liquidLoadLockscreenFailed,
                                                Toast.LENGTH_SHORT,
                                            ).show()
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1.3f),
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                            )
                            TextButton(
                                text = strings.liquidPickPhotoBtn,
                                onClick = { photoPicker.launch("image/*") },
                                modifier = Modifier.weight(0.85f),
                            )
                            if (previewBitmap != null) {
                                TextButton(
                                    text = strings.liquidResetPhotoBtn,
                                    onClick = {
                                        previewBitmap = null
                                        scope.launch(Dispatchers.IO) {
                                            runCatching {
                                                File(context.filesDir, PREVIEW_PHOTO_FILENAME).delete()
                                            }
                                        }
                                    },
                                    modifier = Modifier.weight(0.65f),
                                )
                            }
                        }

                        // Zone editor controls when Area = Local Zones
                        if (areaMode == LockscreenLiquidConfig.AREA_ZONES) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                zones.forEachIndexed { idx, _ ->
                                    LiquidChip(
                                        label = "#${idx + 1}",
                                        selected = idx == selectedZoneIdx,
                                        onClick = {
                                            selectedZoneIdx = idx
                                            editZonesMode = true
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (zones.size < LockscreenLiquidConfig.MAX_ZONES) {
                                    LiquidChip(
                                        label = "+ ${strings.liquidAddZoneBtn}",
                                        selected = false,
                                        onClick = {
                                            val offset = when (zones.size) {
                                                1 -> LockscreenLiquidConfig.LiquidZone(0.66f, 0.52f, 0.16f, 0.14f)
                                                2 -> LockscreenLiquidConfig.LiquidZone(0.34f, 0.52f, 0.16f, 0.14f)
                                                else -> LockscreenLiquidConfig.LiquidZone(0.50f, 0.66f, 0.16f, 0.14f)
                                            }
                                            val next = zones + offset
                                            selectedZoneIdx = next.lastIndex
                                            editZonesMode = true
                                            persistZones(next)
                                        },
                                        modifier = Modifier.weight(1.2f),
                                    )
                                }
                                if (zones.size > 1) {
                                    LiquidChip(
                                        label = strings.liquidRemoveZoneBtn,
                                        selected = false,
                                        onClick = {
                                            val idx = selectedZoneIdx.coerceIn(0, zones.lastIndex)
                                            val next = zones.toMutableList().apply { removeAt(idx) }
                                            persistZones(next)
                                        },
                                        modifier = Modifier.weight(0.95f),
                                    )
                                }
                            }

                            val selIdx = selectedZoneIdx.coerceIn(0, zones.lastIndex)
                            val selZone = zones[selIdx]
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "${strings.liquidZoneWidthTitle} (#${selIdx + 1})",
                                        style = MiuixTheme.textStyles.body2,
                                    )
                                    Text(
                                        text = "${(selZone.rx * 100f).roundToInt()}%",
                                        style = MiuixTheme.textStyles.body2,
                                        color = MiuixTheme.colorScheme.primary,
                                    )
                                }
                                Slider(
                                    value = selZone.rx,
                                    onValueChange = { v ->
                                        val updated = zones.toMutableList()
                                        updated[selIdx] = selZone.copy(rx = v).normalized()
                                        persistZones(updated)
                                    },
                                    valueRange = LockscreenLiquidConfig.ZONE_RADIUS_MIN..LockscreenLiquidConfig.ZONE_RADIUS_MAX,
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "${strings.liquidZoneHeightTitle} (#${selIdx + 1})",
                                        style = MiuixTheme.textStyles.body2,
                                    )
                                    Text(
                                        text = "${(selZone.ry * 100f).roundToInt()}%",
                                        style = MiuixTheme.textStyles.body2,
                                        color = MiuixTheme.colorScheme.primary,
                                    )
                                }
                                Slider(
                                    value = selZone.ry,
                                    onValueChange = { v ->
                                        val updated = zones.toMutableList()
                                        updated[selIdx] = selZone.copy(ry = v).normalized()
                                        persistZones(updated)
                                    },
                                    valueRange = LockscreenLiquidConfig.ZONE_RADIUS_MIN..LockscreenLiquidConfig.ZONE_RADIUS_MAX,
                                )
                            }
                        }
                    }
                }
            }

            // 3. Mode & Area Selection
            item {
                SmallTitle(text = strings.liquidModeSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = strings.liquidEffectStyleTitle,
                            style = MiuixTheme.textStyles.body1,
                            fontWeight = FontWeight.Medium,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            LiquidChip(
                                label = strings.liquidModeSquishy,
                                selected = mode == LockscreenLiquidConfig.MODE_SQUISHY,
                                onClick = {
                                    mode = LockscreenLiquidConfig.MODE_SQUISHY
                                    HookPreferences.setLockscreenLiquidMode(context, service, mode)
                                },
                                modifier = Modifier.weight(1f),
                            )
                            LiquidChip(
                                label = strings.liquidModeWater,
                                selected = mode == LockscreenLiquidConfig.MODE_WATER,
                                onClick = {
                                    mode = LockscreenLiquidConfig.MODE_WATER
                                    HookPreferences.setLockscreenLiquidMode(context, service, mode)
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }

                        HorizontalDivider()

                        Text(
                            text = strings.liquidAreaModeTitle,
                            style = MiuixTheme.textStyles.body1,
                            fontWeight = FontWeight.Medium,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            LiquidChip(
                                label = strings.liquidAreaFull,
                                selected = areaMode == LockscreenLiquidConfig.AREA_FULL,
                                onClick = {
                                    areaMode = LockscreenLiquidConfig.AREA_FULL
                                    editZonesMode = false
                                    HookPreferences.setLockscreenLiquidArea(context, service, areaMode)
                                },
                                modifier = Modifier.weight(1f),
                            )
                            LiquidChip(
                                label = strings.liquidAreaZones,
                                selected = areaMode == LockscreenLiquidConfig.AREA_ZONES,
                                onClick = {
                                    areaMode = LockscreenLiquidConfig.AREA_ZONES
                                    HookPreferences.setLockscreenLiquidArea(context, service, areaMode)
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            // 4. Physics Sliders
            item {
                SmallTitle(text = strings.liquidPhysicsSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(text = strings.liquidStrengthTitle, style = MiuixTheme.textStyles.body1)
                            Text(
                                text = "$strengthPct%",
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.primary,
                            )
                        }
                        Slider(
                            value = strengthPct.toFloat(),
                            onValueChange = { v ->
                                val next = (v / 5f).roundToInt() * 5
                                if (next != strengthPct) {
                                    strengthPct = next
                                    HookPreferences.setLockscreenLiquidStrength(context, service, next)
                                }
                            },
                            valueRange = LockscreenLiquidConfig.STRENGTH_MIN.toFloat()..LockscreenLiquidConfig.STRENGTH_MAX.toFloat(),
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(text = strings.liquidBounceTitle, style = MiuixTheme.textStyles.body1)
                            Text(
                                text = "$bouncePct%",
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.primary,
                            )
                        }
                        Slider(
                            value = bouncePct.toFloat(),
                            onValueChange = { v ->
                                val next = (v / 5f).roundToInt() * 5
                                if (next != bouncePct) {
                                    bouncePct = next
                                    HookPreferences.setLockscreenLiquidBounce(context, service, next)
                                }
                            },
                            valueRange = LockscreenLiquidConfig.BOUNCE_MIN.toFloat()..LockscreenLiquidConfig.BOUNCE_MAX.toFloat(),
                        )

                        if (areaMode == LockscreenLiquidConfig.AREA_FULL) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(text = strings.liquidFullRadiusTitle, style = MiuixTheme.textStyles.body1)
                                Text(
                                    text = "$fullRadiusPct%",
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                            }
                            Slider(
                                value = fullRadiusPct.toFloat(),
                                onValueChange = { v ->
                                    val next = v.roundToInt()
                                    if (next != fullRadiusPct) {
                                        fullRadiusPct = next
                                        HookPreferences.setLockscreenLiquidRadius(context, service, next)
                                    }
                                },
                                valueRange = LockscreenLiquidConfig.RADIUS_MIN.toFloat()..LockscreenLiquidConfig.RADIUS_MAX.toFloat(),
                            )
                        }
                    }
                }
            }

            // 5. Auto-Bounce, Sensor & Touch Interaction
            item {
                SmallTitle(text = strings.liquidInteractionSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.liquidAutoBounceTitle,
                        summary = strings.liquidAutoBounceDesc,
                        checked = autoBounceEnabled,
                        onCheckedChange = { checked ->
                            autoBounceEnabled = checked
                            HookPreferences.setLockscreenLiquidAutoBounceEnabled(context, service, checked)
                        },
                    )
                    if (autoBounceEnabled) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(text = strings.liquidAutoBounceIntervalTitle, style = MiuixTheme.textStyles.body1)
                                Text(
                                    text = String.format(Locale.US, "%.1fs", autoBounceIntervalDs / 10f),
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                            }
                            Slider(
                                value = autoBounceIntervalDs.toFloat(),
                                onValueChange = { v ->
                                    val next = ((v / 5f).roundToInt() * 5).coerceIn(
                                        LockscreenLiquidConfig.AUTO_BOUNCE_INTERVAL_MIN,
                                        LockscreenLiquidConfig.AUTO_BOUNCE_INTERVAL_MAX,
                                    )
                                    if (next != autoBounceIntervalDs) {
                                        autoBounceIntervalDs = next
                                        HookPreferences.setLockscreenLiquidAutoBounceInterval(context, service, next)
                                    }
                                },
                                valueRange = LockscreenLiquidConfig.AUTO_BOUNCE_INTERVAL_MIN.toFloat()..LockscreenLiquidConfig.AUTO_BOUNCE_INTERVAL_MAX.toFloat(),
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(text = strings.liquidAutoBouncePowerTitle, style = MiuixTheme.textStyles.body1)
                                Text(
                                    text = "$autoBouncePowerPct%",
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                            }
                            Slider(
                                value = autoBouncePowerPct.toFloat(),
                                onValueChange = { v ->
                                    val next = (v / 5f).roundToInt() * 5
                                    if (next != autoBouncePowerPct) {
                                        autoBouncePowerPct = next
                                        HookPreferences.setLockscreenLiquidAutoBouncePower(context, service, next)
                                    }
                                },
                                valueRange = LockscreenLiquidConfig.AUTO_BOUNCE_POWER_MIN.toFloat()..LockscreenLiquidConfig.AUTO_BOUNCE_POWER_MAX.toFloat(),
                            )
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.liquidShakeEnableTitle,
                        summary = strings.liquidShakeEnableDesc,
                        checked = shakeEnabled,
                        onCheckedChange = { checked ->
                            shakeEnabled = checked
                            HookPreferences.setLockscreenLiquidShakeEnabled(context, service, checked)
                        },
                    )
                    if (shakeEnabled) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(text = strings.liquidShakeSensTitle, style = MiuixTheme.textStyles.body1)
                                Text(
                                    text = "$shakeSensPct%",
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                            }
                            Slider(
                                value = shakeSensPct.toFloat(),
                                onValueChange = { v ->
                                    val next = (v / 5f).roundToInt() * 5
                                    if (next != shakeSensPct) {
                                        shakeSensPct = next
                                        HookPreferences.setLockscreenLiquidShakeSens(context, service, next)
                                    }
                                },
                                valueRange = LockscreenLiquidConfig.SHAKE_SENS_MIN.toFloat()..LockscreenLiquidConfig.SHAKE_SENS_MAX.toFloat(),
                            )
                        }
                    }
                    if (areaMode == LockscreenLiquidConfig.AREA_ZONES &&
                        mode == LockscreenLiquidConfig.MODE_SQUISHY
                    ) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SwitchPreference(
                            title = strings.liquidTouchCaptureTitle,
                            summary = strings.liquidTouchCaptureDesc,
                            checked = touchCapture,
                            onCheckedChange = { checked ->
                                touchCapture = checked
                                HookPreferences.setLockscreenLiquidTouchCapture(context, service, checked)
                            },
                        )
                    }
                }
            }

            // 6. Compatibility note
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = strings.liquidCompatibilityNote,
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }
    }
}
