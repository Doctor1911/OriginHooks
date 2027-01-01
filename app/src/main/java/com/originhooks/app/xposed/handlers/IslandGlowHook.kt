package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import android.view.Choreographer
import android.view.View
import android.view.ViewGroup
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Unified Atomic Island Visual & Styling Engine (`com.vivo.systemuiplugin` & dynamic plugin
 * ClassLoader in `com.android.systemui`, Dual OriginOS 5 + OriginOS 6 + OriginOS 7).
 *
 * Edge glow presets, interior aura/spot glow shaders, progress ring customization, and expanded
 * island background adapted from NeOrigin (https://github.com/NeFaniZzz/NeOrigin,
 * Copyright (c) 2026 NeFaniZzz — NeOrigin Non-Commercial License).
 *
 * Consolidates all island visual hooks into a single zero-duplication, 30fps-capped engine:
 * 1. Edge Glow Border: OriginHooks classic modes (Breathing / Flowing / Static + Auto / RGB / Custom)
 *    + all 8 NeOrigin presets (Rainbow, Comet, Neon Cyberpunk, Pulse Aura, Golden Aurora,
 *    Music Beat Pulse, Twin Comets, Prism Crystal).
 * 2. Dynamic Island Aura / Spot Glow: all 13 NeOrigin interior visual effects (Aurora, Sunset Haze,
 *    Deep Space, Moonlight Opal, Dynamic Album Glow, Prism Mist, Neon Liquid Wave, Dynamic Music Wave,
 *    Cosmic Stardust, Cyber Laser Beam, Aurora Curtains, Holographic Prism, Solar Plasma).
 * 3. Progress Ring Customization (`CircleProgressBar`): 5 styles + 3 thicknesses + Download % Outside Ring.
 * 4. Expanded Island Custom Background: loads user photo via libxposed `openRemoteFile` (+ Base64 fallback)
 *    with adjustable opacity and rounded clipping behind expanded card controls.
 * 5. Cross-process geometry sync for [IslandLyricStripHook].
 */
class IslandGlowHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_ISLAND_GLOW)
    private val islandAllAppsKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_ISLAND_ALL_APPS)
    private val lyricEnabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_ISLAND_LYRIC_STRIP)

    @Volatile private var enabled: Boolean = false
    @Volatile private var allAppsEnabled: Boolean = false
    @Volatile private var lyricEnabled: Boolean = false
    @Volatile private var cleanedUp: Boolean = false

    // Edge glow config
    @Volatile private var style: String = HookPreferences.ISLAND_GLOW_STYLE_BREATHING
    @Volatile private var colorMode: String = HookPreferences.ISLAND_GLOW_COLOR_AUTO
    @Volatile private var customColorInt: Int = Color.parseColor("#38BDF8")
    @Volatile private var widthDp: Int = 2
    @Volatile private var intensityPct: Int = 75
    @Volatile private var speed: Int = 5
    @Volatile private var glowExpanded: Boolean = true

    // Aura / Spot glow config
    @Volatile private var spotStyle: Int = 0
    @Volatile private var spotSize: Int = 0
    @Volatile private var spotSpeed: Int = 1
    @Volatile private var spotAlpha: Int = 75
    @Volatile private var spotOnlyMusic: Boolean = false
    @Volatile private var spotExpanded: Boolean = true

    // Progress ring config
    @Volatile private var ringStyle: Int = 0
    @Volatile private var ringThickness: Int = 0
    @Volatile private var downloadPercentOutside: Boolean = false

    // Expanded background config
    @Volatile private var expandedBgEnabled: Boolean = false
    @Volatile private var expandedBgAlpha: Int = 80
    @Volatile private var expandedBgToken: Long = 0L
    @Volatile private var cachedBgToken: Long = -1L
    @Volatile private var cachedBgBitmap: Bitmap? = null
    @Volatile private var lastBgDrawMs: Long = 0L

    private val trackedContainers: MutableSet<View> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    @Volatile private var lastBroadcastState: Int = -1
    @Volatile private var lastBroadcastBottomPx: Int = -1
    @Volatile private var lastCollapsedBottomPx: Int = 0
    @Volatile private var lastObservedState: Int = 0
    private val geometryReceiverRegistered = AtomicBoolean(false)
    @Volatile private var receiverAppCtx: Context? = null

    private val geometryRequestReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (cleanedUp || !lyricEnabled) return
            if (intent?.action != ACTION_ISLAND_GEOMETRY_REQUEST) return
            val ctx = receiverAppCtx ?: context?.applicationContext ?: return
            broadcastGeometryNow(ctx, lastObservedState, lastCollapsedBottomPx)
        }
    }

    // Reflection caches
    private var animatorField: Field? = null
    private var strokePathMainField: Field? = null
    private var mainCapsuleField: Field? = null
    private var capsuleBoundsPathField: Field? = null
    private var capsuleGetBoundsPathMethod: Method? = null
    private var stateControllerField: Field? = null
    private var getStateMethod: Method? = null
    private var getMainBoundsMethod: Method? = null
    private var getLeftMethod: Method? = null
    private var getTopMethod: Method? = null
    private var getRightMethod: Method? = null
    private var getBottomMethod: Method? = null
    private var getWindowTopPaddingMethod: Method? = null
    private var pbProgressPaintField: Field? = null
    private var pbBgPaintField: Field? = null
    private var pbContentField: Field? = null
    private var pbRectField: Field? = null
    private var waveMusicStartField: Field? = null
    private var waveValuesField: Field? = null
    private var waveColorsField: Field? = null
    private var animStateControllerField: Field? = null
    private var displayControllerField: Field? = null
    private var getMainIslandMethod: Method? = null
    private var getBeanIdMethod: Method? = null
    private var mainIslandInfoField: Field? = null
    private var smallViewEffectField: Field? = null
    private var smallEffectViewField: Field? = null
    private var smallEffectOpenField: Field? = null
    private var smallEffectPlayField: Field? = null
    private var getEffectIsLightMethod: Method? = null
    private var hideDiffuseEffectMethod: Method? = null
    private var stopSosEffectMethod: Method? = null

    // Reusable drawing objects (UI thread only)
    private val drawRect = RectF()
    private val auraRect = RectF()
    private val clipPath = Path()
    private val wavePath1 = Path()
    private val wavePath2 = Path()
    private val waveCrest = Path()
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val crestPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val cometPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.WHITE
    }
    private val outsideTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        color = Color.WHITE
    }
    private val drawMatrix = Matrix()
    private var cachedSweepColors: IntArray? = null
    private var cachedSweepShader: SweepGradient? = null
    private var cachedSweepCx: Float = -1f
    private var cachedSweepCy: Float = -1f

    @Volatile private var animScheduled = false
    private var lastInvalidateMs: Long = 0L
    private var lastInteractiveCheckMs: Long = 0L
    private var cachedInteractive: Boolean = true

    // OriginOS 7-style Gyroscope Edge Light state (registered strictly while Island is visible
    // and screen is interactive; automatically unregisters on hide/screen-off/Hot Reload).
    private val mainHandler = Handler(Looper.getMainLooper())
    private val gyroLock = Any()
    @Volatile private var gyroSensorManager: SensorManager? = null
    @Volatile private var gyroRegistered: Boolean = false
    @Volatile private var gyroTargetDeg: Float = -35f
    @Volatile private var gyroCurrentDeg: Float = -35f
    @Volatile private var gyroShimmer: Float = 0f
    private val gyroRotMatrix = FloatArray(9)
    private var gyroAccelGx: Float = 0f
    private var gyroAccelGy: Float = 0.55f
    private var gyroAccelInit: Boolean = false

    private val gyroSensorListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (!enabled || style != HookPreferences.ISLAND_GLOW_STYLE_GYRO_GLASS || IslandLiveBridge.islandState == 0) {
                unregisterGyroSensor()
                return
            }
            val gx: Float
            val gy: Float
            when (event.sensor.type) {
                Sensor.TYPE_GAME_ROTATION_VECTOR,
                Sensor.TYPE_ROTATION_VECTOR -> {
                    SensorManager.getRotationMatrixFromVector(gyroRotMatrix, event.values)
                    // Row 3 of rotation matrix is the unit gravity vector in device screen coords:
                    // smooth across all postures (upright, tilted, lying flat) with zero gimbal lock.
                    gx = gyroRotMatrix[6].coerceIn(-1f, 1f)
                    gy = gyroRotMatrix[7].coerceIn(-1f, 1f)
                }
                Sensor.TYPE_GRAVITY -> {
                    gx = (event.values[0] / SensorManager.STANDARD_GRAVITY).coerceIn(-1f, 1f)
                    gy = (event.values[1] / SensorManager.STANDARD_GRAVITY).coerceIn(-1f, 1f)
                }
                else -> {
                    val nx = (event.values[0] / SensorManager.STANDARD_GRAVITY).coerceIn(-1f, 1f)
                    val ny = (event.values[1] / SensorManager.STANDARD_GRAVITY).coerceIn(-1f, 1f)
                    if (!gyroAccelInit) {
                        gyroAccelGx = nx
                        gyroAccelGy = ny
                        gyroAccelInit = true
                    } else {
                        gyroAccelGx += (nx - gyroAccelGx) * 0.25f
                        gyroAccelGy += (ny - gyroAccelGy) * 0.25f
                    }
                    gx = gyroAccelGx
                    gy = gyroAccelGy
                }
            }

            val sensitivity = 0.75f + speed * 0.18f
            val nextTarget = normalizeDeg(-35f + gx * 260f * sensitivity + (gy - 0.50f) * 200f * sensitivity)
            val prevTarget = gyroTargetDeg
            val targetDelta = abs(shortestAngleDelta(prevTarget, nextTarget))
            gyroTargetDeg = nextTarget
            if (targetDelta >= 0.35f) {
                val boost = (targetDelta / 14f).coerceIn(0f, 0.45f)
                if (boost > gyroShimmer) gyroShimmer = boost
            }

            val drawGap = abs(shortestAngleDelta(gyroCurrentDeg, nextTarget))
            if (drawGap >= 0.30f && !animScheduled) {
                scheduleNextFrame()
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            animScheduled = false
            if (!enabled) {
                unregisterGyroSensor()
                return
            }
            if (IslandLiveBridge.islandState == 0) {
                unregisterGyroSensor()
                return
            }
            val now = SystemClock.uptimeMillis()
            if (now - lastInvalidateMs < 32L) { // Cap at ~30fps
                scheduleNextFrame()
                return
            }
            lastInvalidateMs = now

            if (style == HookPreferences.ISLAND_GLOW_STYLE_GYRO_GLASS) {
                stepGyroSmoothing()
            }

            val views = synchronized(trackedContainers) { trackedContainers.toList() }
            var anyActive = false
            var anyInteractive = false
            for (v in views) {
                if (v.isAttachedToWindow && v.visibility == View.VISIBLE && isInteractiveCached(v, now)) {
                    v.invalidate()
                    anyActive = true
                    anyInteractive = true
                }
            }
            if (!anyInteractive) {
                unregisterGyroSensor()
                return
            }
            if (anyActive && needsContinuousAnimation()) {
                scheduleNextFrame()
            }
        }
    }

    fun install(cl: ClassLoader) {
        activeInstance = this
        reloadConfig()
        tryHookIn(cl)
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        enabled = false
        lyricEnabled = false
        animScheduled = false
        mainHandler.removeCallbacksAndMessages(null)
        unregisterGyroSensor()
        gyroSensorManager = null
        gyroAccelInit = false
        gyroShimmer = 0f
        runCatching { Choreographer.getInstance().removeFrameCallback(frameCallback) }
        if (geometryReceiverRegistered.compareAndSet(true, false)) {
            runCatching { receiverAppCtx?.unregisterReceiver(geometryRequestReceiver) }
        }
        receiverAppCtx = null
        lastBroadcastState = -1
        lastBroadcastBottomPx = -1
        lastCollapsedBottomPx = 0
        lastObservedState = 0
        synchronized(trackedContainers) { trackedContainers.clear() }
        cachedBgBitmap?.let { if (!it.isRecycled) runCatching { it.recycle() } }
        cachedBgBitmap = null
        cachedBgToken = -1L
        if (activeInstance === this) {
            activeInstance = null
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key != null &&
            key != enabledKey &&
            key != islandAllAppsKey &&
            key != lyricEnabledKey &&
            key != HookPreferences.KEY_LYRIC_STRIP_SHOW_STRIP &&
            key != HookPreferences.KEY_ISLAND_GLOW_STYLE &&
            key != HookPreferences.KEY_ISLAND_GLOW_COLOR_MODE &&
            key != HookPreferences.KEY_ISLAND_GLOW_COLOR_HEX &&
            key != HookPreferences.KEY_ISLAND_GLOW_WIDTH_DP &&
            key != HookPreferences.KEY_ISLAND_GLOW_INTENSITY &&
            key != HookPreferences.KEY_ISLAND_GLOW_SPEED &&
            key != HookPreferences.KEY_ISLAND_GLOW_EXPANDED &&
            key != HookPreferences.KEY_ISLAND_SPOT_STYLE &&
            key != HookPreferences.KEY_ISLAND_SPOT_SIZE &&
            key != HookPreferences.KEY_ISLAND_SPOT_SPEED &&
            key != HookPreferences.KEY_ISLAND_SPOT_ALPHA &&
            key != HookPreferences.KEY_ISLAND_SPOT_ONLY_MUSIC &&
            key != HookPreferences.KEY_ISLAND_SPOT_EXPANDED &&
            key != HookPreferences.KEY_ISLAND_RING_STYLE &&
            key != HookPreferences.KEY_ISLAND_RING_THICKNESS &&
            key != HookPreferences.KEY_ISLAND_DOWNLOAD_PERCENT_OUTSIDE &&
            key != HookPreferences.KEY_ISLAND_EXPANDED_BG_ENABLED &&
            key != HookPreferences.KEY_ISLAND_EXPANDED_BG_ALPHA &&
            key != HookPreferences.KEY_ISLAND_EXPANDED_BG_TOKEN &&
            key != HookPreferences.KEY_ISLAND_EXPANDED_BG_BASE64
        ) {
            return
        }
        reloadConfig()
        if (key == null || key == lyricEnabledKey || key == HookPreferences.KEY_LYRIC_STRIP_SHOW_STRIP) {
            lastBroadcastState = -1
            lastBroadcastBottomPx = -1
            if (lyricEnabled) {
                receiverAppCtx?.let { ctx ->
                    broadcastGeometryNow(ctx, lastObservedState, lastCollapsedBottomPx)
                }
            }
        }
        if (!enabled || style != HookPreferences.ISLAND_GLOW_STYLE_GYRO_GLASS) {
            unregisterGyroSensor()
        }
        cachedSweepColors = null
        val views = synchronized(trackedContainers) { trackedContainers.toList() }
        for (v in views) {
            v.post { v.invalidate() }
        }
    }

    private fun reloadConfig() {
        val prefs = runCatching { prefsProvider() }.getOrNull() ?: return
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        allAppsEnabled = runCatching { prefs.getBoolean(islandAllAppsKey, false) }.getOrDefault(false)
        val lyricMaster = runCatching { prefs.getBoolean(lyricEnabledKey, false) }.getOrDefault(false)
        val lyricShowStrip = runCatching {
            prefs.getBoolean(HookPreferences.KEY_LYRIC_STRIP_SHOW_STRIP, true)
        }.getOrDefault(true)
        lyricEnabled = lyricMaster && lyricShowStrip

        style = runCatching {
            prefs.getString(HookPreferences.KEY_ISLAND_GLOW_STYLE, HookPreferences.ISLAND_GLOW_STYLE_BREATHING)
        }.getOrNull().takeIf { it in HookPreferences.VALID_ISLAND_GLOW_STYLES }
            ?: HookPreferences.ISLAND_GLOW_STYLE_BREATHING
        colorMode = runCatching {
            prefs.getString(HookPreferences.KEY_ISLAND_GLOW_COLOR_MODE, HookPreferences.ISLAND_GLOW_COLOR_AUTO)
        }.getOrNull().takeIf {
            it == HookPreferences.ISLAND_GLOW_COLOR_AUTO ||
                it == HookPreferences.ISLAND_GLOW_COLOR_RGB ||
                it == HookPreferences.ISLAND_GLOW_COLOR_CUSTOM
        } ?: HookPreferences.ISLAND_GLOW_COLOR_AUTO
        val rawHex = runCatching {
            prefs.getString(HookPreferences.KEY_ISLAND_GLOW_COLOR_HEX, "#38BDF8")
        }.getOrNull().orEmpty()
        customColorInt = runCatching { Color.parseColor(HookPreferences.normalizeColorHex(rawHex).ifEmpty { "#38BDF8" }) }
            .getOrDefault(Color.parseColor("#38BDF8"))
        widthDp = runCatching { prefs.getInt(HookPreferences.KEY_ISLAND_GLOW_WIDTH_DP, 2) }
            .getOrDefault(2).coerceIn(1, 5)
        intensityPct = runCatching { prefs.getInt(HookPreferences.KEY_ISLAND_GLOW_INTENSITY, 75) }
            .getOrDefault(75).coerceIn(20, 100)
        speed = runCatching { prefs.getInt(HookPreferences.KEY_ISLAND_GLOW_SPEED, 5) }
            .getOrDefault(5).coerceIn(1, 10)
        glowExpanded = runCatching { prefs.getBoolean(HookPreferences.KEY_ISLAND_GLOW_EXPANDED, true) }
            .getOrDefault(true)

        spotStyle = runCatching { prefs.getInt(HookPreferences.KEY_ISLAND_SPOT_STYLE, 0) }
            .getOrDefault(0).coerceIn(0, 13)
        spotSize = runCatching { prefs.getInt(HookPreferences.KEY_ISLAND_SPOT_SIZE, 0) }
            .getOrDefault(0).coerceIn(0, 2)
        spotSpeed = runCatching { prefs.getInt(HookPreferences.KEY_ISLAND_SPOT_SPEED, 1) }
            .getOrDefault(1).coerceIn(0, 2)
        spotAlpha = runCatching { prefs.getInt(HookPreferences.KEY_ISLAND_SPOT_ALPHA, 75) }
            .getOrDefault(75).coerceIn(10, 100)
        spotOnlyMusic = runCatching { prefs.getBoolean(HookPreferences.KEY_ISLAND_SPOT_ONLY_MUSIC, false) }
            .getOrDefault(false)
        spotExpanded = runCatching { prefs.getBoolean(HookPreferences.KEY_ISLAND_SPOT_EXPANDED, true) }
            .getOrDefault(true)

        ringStyle = runCatching { prefs.getInt(HookPreferences.KEY_ISLAND_RING_STYLE, 0) }
            .getOrDefault(0).coerceIn(0, 4)
        ringThickness = runCatching { prefs.getInt(HookPreferences.KEY_ISLAND_RING_THICKNESS, 0) }
            .getOrDefault(0).coerceIn(0, 2)
        downloadPercentOutside = runCatching {
            prefs.getBoolean(HookPreferences.KEY_ISLAND_DOWNLOAD_PERCENT_OUTSIDE, false)
        }.getOrDefault(false)

        expandedBgEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_ISLAND_EXPANDED_BG_ENABLED, false)
        }.getOrDefault(false)
        expandedBgAlpha = runCatching {
            prefs.getInt(HookPreferences.KEY_ISLAND_EXPANDED_BG_ALPHA, 80)
        }.getOrDefault(80).coerceIn(10, 100)
        expandedBgToken = runCatching {
            prefs.getLong(HookPreferences.KEY_ISLAND_EXPANDED_BG_TOKEN, 0L)
        }.getOrDefault(0L)
    }

    private fun needsContinuousAnimation(): Boolean {
        val edgeAnimated = when (style) {
            HookPreferences.ISLAND_GLOW_STYLE_OFF,
            HookPreferences.ISLAND_GLOW_STYLE_STATIC -> false
            HookPreferences.ISLAND_GLOW_STYLE_GYRO_GLASS ->
                abs(shortestAngleDelta(gyroCurrentDeg, gyroTargetDeg)) >= 0.25f || gyroShimmer >= 0.01f
            else -> true
        }
        val spotAnimated = spotStyle > 0 && (!spotOnlyMusic || IslandLiveBridge.isMusicActiveRecently())
        return edgeAnimated || spotAnimated
    }

    private fun ensureGyroSensorRegistered(ctx: Context) {
        if (!enabled || style != HookPreferences.ISLAND_GLOW_STYLE_GYRO_GLASS) return
        if (gyroRegistered) return
        synchronized(gyroLock) {
            if (gyroRegistered) return
            val appCtx = ctx.applicationContext ?: ctx
            val sm = gyroSensorManager ?: (appCtx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager)
                ?: (ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager)
                ?: return
            gyroSensorManager = sm
            val sensor = sm.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
                ?: sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
                ?: sm.getDefaultSensor(Sensor.TYPE_GRAVITY)
                ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
                ?: run {
                    module.log(Log.WARN, TAG, "No gyro/gravity/accel sensor available for Gyro Glass")
                    return
                }
            val ok = runCatching {
                sm.registerListener(gyroSensorListener, sensor, SensorManager.SENSOR_DELAY_UI, mainHandler)
            }.getOrDefault(false)
            if (ok) {
                gyroRegistered = true
                module.log(Log.INFO, TAG, "Registered Gyro Glass sensor: ${sensor.name} (type=${sensor.type})")
            } else {
                module.log(Log.WARN, TAG, "Failed to register Gyro Glass sensor: ${sensor.name}")
            }
        }
    }

    private fun unregisterGyroSensor() {
        if (!gyroRegistered) return
        synchronized(gyroLock) {
            if (!gyroRegistered) return
            gyroRegistered = false
            runCatching { gyroSensorManager?.unregisterListener(gyroSensorListener) }
        }
    }

    private fun stepGyroSmoothing() {
        val alpha = (0.14f + speed * 0.018f).coerceIn(0.14f, 0.34f)
        val delta = shortestAngleDelta(gyroCurrentDeg, gyroTargetDeg)
        gyroCurrentDeg = if (abs(delta) < 0.20f) {
            gyroTargetDeg
        } else {
            normalizeDeg(gyroCurrentDeg + delta * alpha)
        }
        gyroShimmer = (gyroShimmer * 0.86f).let { if (it < 0.008f) 0f else it }
    }

    private fun normalizeDeg(deg: Float): Float {
        var d = deg % 360f
        if (d < 0f) d += 360f
        return d
    }

    private fun shortestAngleDelta(fromDeg: Float, toDeg: Float): Float =
        ((toDeg - fromDeg + 540f) % 360f) - 180f

    private fun tryHookIn(cl: ClassLoader) {
        val containerCls = runCatching { Class.forName(CLASS_CAPSULE_CONTAINER, false, cl) }.getOrNull()
        val animatorCls = runCatching { Class.forName(CLASS_CONTAINER_ANIMATOR, false, cl) }.getOrNull()
        val beanCls = runCatching { Class.forName(CLASS_ATOM_ISLANDS_BEAN, false, cl) }.getOrNull()
        val pbCls = runCatching { Class.forName(CLASS_CIRCLE_PROGRESS_BAR, false, cl) }.getOrNull()
        val baseLayoutCls = runCatching { Class.forName(CLASS_BASE_LINEAR_LAYOUT, false, cl) }.getOrNull()
        val contentViewCls = runCatching { Class.forName(CLASS_CAPSULE_CONTENT_VIEW, false, cl) }.getOrNull()
        val waveCls = runCatching { Class.forName(CLASS_ISLAND_MUSIC_WAVE_VIEW, false, cl) }.getOrNull()

        if (containerCls == null && animatorCls == null && beanCls == null && pbCls == null && baseLayoutCls == null && contentViewCls == null && waveCls == null) {
            return
        }

        if (beanCls != null && hookedBeanClasses.add(beanCls)) hookWaveColorSource(beanCls)
        if (waveCls != null && hookedWaveClasses.add(waveCls)) hookMusicWaveBeatFeed(waveCls)
        if (containerCls != null && hookedContainerClasses.add(containerCls)) hookCapsuleContainer(containerCls)
        if (animatorCls != null && hookedAnimatorClasses.add(animatorCls)) hookContainerAnimatorEffectLight(animatorCls)
        if (pbCls != null && hookedProgressClasses.add(pbCls)) hookProgressBar(pbCls)
        if (baseLayoutCls != null && hookedBaseLayoutClasses.add(baseLayoutCls)) hookExpandedCardBgView(baseLayoutCls)
        if (contentViewCls != null && hookedContentViewClasses.add(contentViewCls)) hookExpandedCardBgView(contentViewCls)
    }

    private fun hookWaveColorSource(beanCls: Class<*>) {
        val m = beanCls.declaredMethods.firstOrNull {
            it.name == "setWaveColor" && it.parameterCount == 1
        } ?: return
        runCatching {
            m.isAccessible = true
            module.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val res = chain.proceed()
                    val inst = activeInstance
                    if (inst != null && (inst.enabled || inst.lyricEnabled)) {
                        val list = chain.getArg(0) as? List<*>
                        val c1 = list?.getOrNull(0) as? Int ?: 0
                        val c2 = list?.getOrNull(1) as? Int ?: c1
                        if (c1 != 0 || c2 != 0) {
                            IslandLiveBridge.updateAccent(c1, c2)
                        }
                    }
                    res
                }
        }
    }

    private fun hookMusicWaveBeatFeed(waveCls: Class<*>) {
        val onDraw = waveCls.declaredMethods.firstOrNull {
            it.name == "onDraw" && it.parameterCount == 1 && it.parameterTypes[0] == Canvas::class.java
        } ?: return
        runCatching {
            onDraw.isAccessible = true
            module.hook(onDraw)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val inst = activeInstance
                    if (inst != null && inst.enabled) {
                        inst.sampleMusicWaveBeat(chain.thisObject)
                    }
                    chain.proceed()
                }
        }
    }

    private fun sampleMusicWaveBeat(waveView: Any?) {
        if (waveView == null) return
        val cls = waveView.javaClass
        val playing = runCatching {
            val f = waveMusicStartField ?: findField(cls, "mMusicStart").also { waveMusicStartField = it }
            f?.getBoolean(waveView) ?: true
        }.getOrDefault(true)
        val vals = runCatching {
            val f = waveValuesField ?: findField(cls, "mWaveValue").also { waveValuesField = it }
            f?.get(waveView) as? FloatArray
        }.getOrNull()
        val colors = runCatching {
            val f = waveColorsField ?: findField(cls, "mColors").also { waveColorsField = it }
            f?.get(waveView) as? IntArray
        }.getOrNull()
        val energy = if (vals != null && vals.isNotEmpty()) {
            var sum = 0f
            for (v in vals) sum += max(0f, v)
            (sum / vals.size).coerceIn(0f, 1f)
        } else {
            (sin(SystemClock.uptimeMillis() / 160.0).toFloat() * 0.3f + 0.5f)
        }
        val color = colors?.firstOrNull { it != 0 } ?: 0
        IslandLiveBridge.updateMusicBeat(playing, energy, color)
    }

    private fun hookCapsuleContainer(containerCls: Class<*>) {
        val onDraw = containerCls.declaredMethods.firstOrNull {
            it.name == "onDraw" && it.parameterCount == 1 && it.parameterTypes[0] == Canvas::class.java
        } ?: run {
            module.log(Log.WARN, TAG, "DynamicCapsuleContainer.onDraw not found")
            return
        }

        runCatching {
            onDraw.isAccessible = true
            module.hook(onDraw)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val inst = activeInstance ?: return@intercept chain.proceed()
                    val view = chain.thisObject as? View
                    val canvas = chain.getArg(0) as? Canvas
                    if (view != null) {
                        synchronized(inst.trackedContainers) { inst.trackedContainers.add(view) }
                        inst.ensureGeometryReceiver(view.context.applicationContext)
                    }
                    if (view == null || canvas == null || (!inst.enabled && !inst.lyricEnabled)) {
                        return@intercept chain.proceed()
                    }
                    inst.handleCapsuleOnDraw(view, canvas) { chain.proceed() }
                }
            module.log(Log.INFO, TAG, "Hooked DynamicCapsuleContainer.onDraw for unified Island Styling")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Failed to hook DynamicCapsuleContainer.onDraw: ${err.message}")
        }

        val dispatchDraw = containerCls.declaredMethods.firstOrNull {
            it.name == "dispatchDraw" && it.parameterCount == 1 && it.parameterTypes[0] == Canvas::class.java
        } ?: runCatching {
            ViewGroup::class.java.getDeclaredMethod("dispatchDraw", Canvas::class.java)
        }.getOrNull()
        if (dispatchDraw != null && dispatchDraw.declaringClass == containerCls) {
            runCatching {
                dispatchDraw.isAccessible = true
                module.hook(dispatchDraw)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        val inst = activeInstance ?: return@intercept res
                        val view = chain.thisObject as? View
                        val canvas = chain.getArg(0) as? Canvas
                        if (view != null && canvas != null && inst.enabled) {
                            inst.handleCapsuleAfterDispatchDraw(view, canvas)
                        }
                        res
                    }
                hasContainerDispatchDrawHook = true
                module.log(Log.INFO, TAG, "Hooked DynamicCapsuleContainer.dispatchDraw for expanded Island effects")
            }
        }
    }

    private fun hookContainerAnimatorEffectLight(animatorCls: Class<*>) {
        val updateEffectLight = animatorCls.declaredMethods.firstOrNull {
            it.name == "updateEffectLight" && it.parameterCount == 0
        } ?: return
        runCatching {
            updateEffectLight.isAccessible = true
            module.hook(updateEffectLight)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val res = chain.proceed()
                    val inst = activeInstance
                    val animator = chain.thisObject
                    if (inst != null && animator != null) {
                        inst.handleAfterUpdateEffectLight(animator)
                    }
                    res
                }
            module.log(Log.INFO, TAG, "Hooked ContainerAnimatorCommon.updateEffectLight to clear stale diffuse light")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Failed to hook ContainerAnimatorCommon.updateEffectLight: ${err.message}")
        }
    }

    /**
     * Fixes an OriginOS 6 stock bug in `ContainerAnimatorCommon.updateEffectLight()`:
     * when transitioning in state 1/2/3 from a diffuse-lighted capsule (e.g. screen recorder,
     * `effectIsLight == 1`) to an unlighted capsule (e.g. native Charging pill, `effectIsLight == 0`),
     * stock code forgets to call `mSmallViewEffect.hideDiffuseAmbientEffect(...)`, leaving the old
     * narrow cyan diffuse light flickering across the left half of the wider charging capsule.
     */
    private fun handleAfterUpdateEffectLight(animator: Any) {
        if (!enabled && !allAppsEnabled) return
        val cls = animator.javaClass
        val ctrl = runCatching {
            val f = animStateControllerField ?: findField(cls, "mStateController").also {
                animStateControllerField = it
            }
            f?.get(animator)
        }.getOrNull() ?: return
        val state = runCatching {
            val m = getStateMethod ?: ctrl.javaClass.methods.firstOrNull {
                it.name == "getState" && it.parameterCount == 0
            }?.also {
                it.isAccessible = true
                getStateMethod = it
            }
            (m?.invoke(ctrl) as? Int) ?: 0
        }.getOrDefault(0)

        if (state != 1 && state != 2 && state != 3) return

        val smallView = runCatching {
            val f = smallEffectViewField ?: findField(cls, "smallEffectLightView").also {
                smallEffectViewField = it
            }
            f?.get(animator) as? View
        }.getOrNull() ?: return

        val mainBean = runCatching {
            val f = mainIslandInfoField ?: findField(cls, "mainIslandInfo").also {
                mainIslandInfoField = it
            }
            f?.get(animator)
        }.getOrNull()

        val effectIsLight = if (mainBean != null) {
            runCatching {
                val m = getEffectIsLightMethod ?: mainBean.javaClass.methods.firstOrNull {
                    it.name == "getEffectIsLight" && it.parameterCount == 0
                }?.also {
                    it.isAccessible = true
                    getEffectIsLightMethod = it
                }
                (m?.invoke(mainBean) as? Int) ?: 0
            }.getOrDefault(0)
        } else {
            0
        }

        if (effectIsLight == 1 || effectIsLight == 2) {
            if (smallView.visibility != View.VISIBLE) {
                smallView.visibility = View.VISIBLE
            }
            return
        }

        val smallEffect = runCatching {
            val f = smallViewEffectField ?: findField(cls, "mSmallViewEffect").also {
                smallViewEffectField = it
            }
            f?.get(animator)
        }.getOrNull()
        val isOpenField = smallEffectOpenField ?: findField(cls, "isSmallEffectLightIsOpen").also {
            smallEffectOpenField = it
        }
        val isPlayField = smallEffectPlayField ?: findField(cls, "isSmallEffectIsPlayAnim").also {
            smallEffectPlayField = it
        }
        val wasOpen = runCatching { isOpenField?.getBoolean(animator) == true }.getOrDefault(false)
        val wasPlaying = runCatching { isPlayField?.getBoolean(animator) == true }.getOrDefault(false)
        if (!wasOpen && !wasPlaying && smallView.visibility != View.VISIBLE) return

        val viewId = smallView.id
        if (smallEffect != null) {
            if (wasPlaying) {
                try {
                    val m = stopSosEffectMethod ?: smallEffect.javaClass.methods.firstOrNull {
                        it.name == "stopSosEffectAnimation" && it.parameterCount == 2
                    }?.also {
                        it.isAccessible = true
                        stopSosEffectMethod = it
                    }
                    m?.invoke(smallEffect, viewId, false)
                } catch (_: Throwable) {
                    // Best-effort cleanup across OS revisions.
                }
            }
            try {
                val m = hideDiffuseEffectMethod ?: smallEffect.javaClass.methods.firstOrNull {
                    it.name == "hideDiffuseAmbientEffect" && it.parameterCount == 1
                }?.also {
                    it.isAccessible = true
                    hideDiffuseEffectMethod = it
                }
                m?.invoke(smallEffect, viewId)
            } catch (_: Throwable) {
                // Best-effort cleanup across OS revisions.
            }
        }
        try {
            isOpenField?.setBoolean(animator, false)
            isPlayField?.setBoolean(animator, false)
        } catch (_: Throwable) {
            // Ignore if field is absent on OS 5.
        }
        if (smallView.visibility == View.VISIBLE) {
            smallView.visibility = View.INVISIBLE
        }
    }

    private fun handleCapsuleOnDraw(view: View, canvas: Canvas, proceed: () -> Any?): Any? {
        synchronized(trackedContainers) { trackedContainers.add(view) }
        val state = readCapsuleState(view)
        val isNativeCharging = state != 0 && state != 4 && isNativeChargingCapsule(view)
        // Before proceed(), prefer mMainCapsule.getBoundsPath() (already updated for the current
        // frame) instead of mStrokePathMain (which drawBounds() only rebuilds inside proceed()).
        val prePath = readPreDrawCapsulePath(view, state)
        val preBoundsOk = if (prePath != null && !prePath.isEmpty) {
            prePath.computeBounds(drawRect, true)
            !drawRect.isEmpty
        } else {
            readMainBounds(view, drawRect)
        }

        val preMeaningful = enabled && !isNativeCharging && state != 0 && preBoundsOk && isMeaningfulPill(view, drawRect)
        if (preMeaningful) {
            val preExpanded = state == 4 || drawRect.height() > 180f
            val preDrawEdge = style != HookPreferences.ISLAND_GLOW_STYLE_OFF && (!preExpanded || glowExpanded)
            if (preDrawEdge) {
                val preRadius = resolveCornerRadius(view, drawRect, state)
                val exactPrePath = resolveCapsulePath(prePath, drawRect, preRadius)
                drawOuterGlow(view, canvas, exactPrePath, drawRect, preRadius)
            }
        }

        // 2. Let stock Atomic Island rebuild mStrokePathMain and draw the black pill background
        val res = proceed()

        // 3. Re-read mStrokePathMain and recompute drawRect AFTER proceed() so Spot Glow,
        // Expanded Background, and Inner Rim always match the exact current-frame geometry.
        val postPath = readNativeStrokePath(view)
        val boundsOk = if (postPath != null && !postPath.isEmpty) {
            postPath.computeBounds(drawRect, true)
            !drawRect.isEmpty
        } else {
            readMainBounds(view, drawRect)
        }
        ensureGeometryReceiver(view.context.applicationContext)
        lastObservedState = state
        val topPad = readParentWindowTopPadding(view)
        // Only record collapsed pill bottom so expanded cards (state == 4) or expand/collapse
        // transition frames never poison the Karaoke Lyric Strip vertical anchor.
        val collapsedBottomPx = if (state in 1..3 && boundsOk && drawRect.height() in 20f..180f) {
            (drawRect.bottom + topPad).toInt().also { if (it > 0) lastCollapsedBottomPx = it }
        } else {
            lastCollapsedBottomPx
        }
        IslandLiveBridge.updateIslandGeometry(state = state, bottomPx = collapsedBottomPx)
        maybeBroadcastGeometry(view, state, collapsedBottomPx)

        val meaningful = enabled && !isNativeCharging && state != 0 && boundsOk && isMeaningfulPill(view, drawRect)
        if (!meaningful) {
            if (state == 0 || !enabled || style != HookPreferences.ISLAND_GLOW_STYLE_GYRO_GLASS) {
                unregisterGyroSensor()
            }
            return res
        }

        val isExpanded = state == 4 || drawRect.height() > 180f
        val radius = resolveCornerRadius(view, drawRect, state)
        val exactPath = resolveCapsulePath(postPath, drawRect, radius)
        val drawEdge = style != HookPreferences.ISLAND_GLOW_STYLE_OFF && (!isExpanded || glowExpanded)
        if (drawEdge && style == HookPreferences.ISLAND_GLOW_STYLE_GYRO_GLASS && isInteractiveCached(view, SystemClock.uptimeMillis())) {
            ensureGyroSensorRegistered(view.context)
        } else if (style != HookPreferences.ISLAND_GLOW_STYLE_GYRO_GLASS) {
            unregisterGyroSensor()
        }
        val drawSpot = spotStyle > 0 &&
            (!isExpanded || spotExpanded) &&
            (!spotOnlyMusic || IslandLiveBridge.isMusicActiveRecently())
        val drawBg = expandedBgEnabled && isExpanded

        // 4. Draw Expanded Custom Background ON TOP of black pill & BEHIND child views
        if (drawBg) {
            getExpandedBgBitmap()?.let { bmp ->
                drawExpandedIslandBackground(canvas, exactPath, drawRect, bmp, expandedBgAlpha)
                lastBgDrawMs = SystemClock.uptimeMillis()
            }
        }

        // 5. For collapsed pill (or if dispatchDraw wasn't overridden on container), draw Aura & Rim here.
        // Note: native `battery_charging` / `battery_low` pills already returned early above because
        // Vivo's `IslandPAGView` (`assets://battery_charging.pag`, 190dp TextureView in `mCapContentRight`)
        // renders its own full-pill border animation and slices any `onDraw()` interior glow with a
        // sharp vertical seam while laying out.
        if (!isExpanded || !hasContainerDispatchDrawHook) {
            if (drawSpot) {
                drawIslandSpotGlow(canvas, exactPath, drawRect, spotStyle, spotSize, spotSpeed, spotAlpha)
            }
            if (drawEdge) {
                drawInnerRim(view, canvas, exactPath, drawRect, radius)
            }
        }

        if (needsContinuousAnimation()) {
            scheduleNextFrame()
        }
        return res
    }

    private fun handleCapsuleAfterDispatchDraw(view: View, canvas: Canvas) {
        val state = readCapsuleState(view)
        if (state == 0) return
        val nativePath = readNativeStrokePath(view)
        val boundsOk = if (nativePath != null && !nativePath.isEmpty) {
            nativePath.computeBounds(drawRect, true)
            !drawRect.isEmpty
        } else {
            readMainBounds(view, drawRect)
        }
        if (!boundsOk || !isMeaningfulPill(view, drawRect)) return
        val isExpanded = state == 4 || drawRect.height() > 180f
        if (!isExpanded) return

        val radius = resolveCornerRadius(view, drawRect, state)
        val exactPath = resolveCapsulePath(nativePath, drawRect, radius)
        val drawEdge = style != HookPreferences.ISLAND_GLOW_STYLE_OFF && glowExpanded
        val drawSpot = spotStyle > 0 &&
            spotExpanded &&
            (!spotOnlyMusic || IslandLiveBridge.isMusicActiveRecently())

        // Drawn AFTER child views (IslandMusicWidget / AtomIslandBaseLinearLayout) so expanded
        // card opaque backgrounds never hide the Aura / Spot Glow or the crisp Edge Glow rim!
        if (drawSpot) {
            drawIslandSpotGlow(canvas, exactPath, drawRect, spotStyle, spotSize, spotSpeed, spotAlpha)
        }
        if (drawEdge) {
            drawInnerRim(view, canvas, exactPath, drawRect, radius)
        }
        if (needsContinuousAnimation()) {
            scheduleNextFrame()
        }
    }

    private fun hookExpandedCardBgView(cls: Class<*>) {
        val dispatchDraw = cls.declaredMethods.firstOrNull {
            it.name == "dispatchDraw" && it.parameterCount == 1 && it.parameterTypes[0] == Canvas::class.java
        } ?: return
        runCatching {
            dispatchDraw.isAccessible = true
            module.hook(dispatchDraw)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val inst = activeInstance
                    val view = chain.thisObject as? View
                    val canvas = chain.getArg(0) as? Canvas
                    val validExpanded = inst != null && inst.enabled && view != null && canvas != null &&
                        view.width > 0 && view.height >= 120
                    if (validExpanded && inst!!.expandedBgEnabled && SystemClock.uptimeMillis() - inst.lastBgDrawMs > 40L) {
                        inst.getExpandedBgBitmap()?.let { bmp ->
                            var corner = view!!.resources.displayMetrics.density * 28f
                            (view.background as? GradientDrawable)?.let { gd ->
                                if (gd.cornerRadius > 0f) corner = gd.cornerRadius
                            }
                            val r = min(corner, view.height * 0.5f)
                            val rect = RectF(0f, 0f, view.width.toFloat(), view.height.toFloat())
                            val path = Path().apply { addRoundRect(rect, r, r, Path.Direction.CW) }
                            inst.drawExpandedIslandBackground(canvas!!, path, rect, bmp, inst.expandedBgAlpha)
                            inst.lastBgDrawMs = SystemClock.uptimeMillis()
                        }
                    }
                    val res = chain.proceed()
                    // Fallback for ROMs where DynamicCapsuleContainer doesn't override dispatchDraw:
                    // draw Aura + Edge Glow on expanded AtomIslandBaseLinearLayout / CapsuleContentView.
                    if (validExpanded && !hasContainerDispatchDrawHook) {
                        inst!!.drawExpandedOverlayFallback(view!!, canvas!!)
                    }
                    res
                }
        }
    }

    private fun drawExpandedOverlayFallback(view: View, canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        if (now - lastExpandedOverlayDrawMs < 12L) return
        val drawEdge = style != HookPreferences.ISLAND_GLOW_STYLE_OFF && glowExpanded
        val drawSpot = spotStyle > 0 && spotExpanded && (!spotOnlyMusic || IslandLiveBridge.isMusicActiveRecently(now))
        if (!drawEdge && !drawSpot) return
        lastExpandedOverlayDrawMs = now

        var corner = view.resources.displayMetrics.density * 32f
        (view.background as? GradientDrawable)?.let { gd ->
            if (gd.cornerRadius > 0f) corner = gd.cornerRadius
        }
        val w = view.width.toFloat()
        val h = view.height.toFloat()
        val r = min(corner, h * 0.5f)
        drawRect.set(0f, 0f, w, h)
        clipPath.reset()
        clipPath.addRoundRect(drawRect, r, r, Path.Direction.CW)
        if (drawSpot) {
            drawIslandSpotGlow(canvas, clipPath, drawRect, spotStyle, spotSize, spotSpeed, spotAlpha)
        }
        if (drawEdge) {
            drawInnerRim(view, canvas, clipPath, drawRect, r)
        }
        if (needsContinuousAnimation()) {
            view.postInvalidateOnAnimation()
        }
    }

    private fun hookProgressBar(cls: Class<*>) {
        val onDraw = cls.declaredMethods.firstOrNull {
            it.name == "onDraw" && it.parameterCount == 1 && it.parameterTypes[0] == Canvas::class.java
        } ?: return
        runCatching {
            onDraw.isAccessible = true
            module.hook(onDraw)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val inst = activeInstance ?: return@intercept chain.proceed()
                    val view = chain.thisObject as? View ?: return@intercept chain.proceed()
                    val canvas = chain.getArg(0) as? Canvas ?: return@intercept chain.proceed()
                    val wantOutside = inst.allAppsEnabled && inst.downloadPercentOutside
                    val wantRingStyle = inst.enabled && (inst.ringStyle > 0 || inst.ringThickness > 0)
                    if (!wantOutside && !wantRingStyle) {
                        return@intercept chain.proceed()
                    }
                    inst.handleProgressBarDraw(view, canvas, wantOutside, wantRingStyle) { chain.proceed() }
                }
            module.log(Log.INFO, TAG, "Hooked CircleProgressBar.onDraw for Progress Ring & Outside %")
        }
    }

    private fun handleProgressBarDraw(
        view: View,
        canvas: Canvas,
        wantOutside: Boolean,
        wantRingStyle: Boolean,
        proceed: () -> Any?,
    ): Any? {
        val cls = view.javaClass
        var savedContent: String? = null
        if (wantOutside) {
            runCatching {
                val f = pbContentField ?: findField(cls, "mProgressContent").also { pbContentField = it }
                val str = f?.get(view) as? String
                if (!str.isNullOrEmpty()) {
                    savedContent = str
                    f.set(view, "")
                }
                var p = view.parent
                repeat(2) {
                    if (p is ViewGroup) {
                        p.clipChildren = false
                        p.clipToPadding = false
                        p = p.parent
                    }
                }
            }
        }

        if (wantRingStyle) {
            runCatching {
                val pf = pbProgressPaintField ?: findField(cls, "mProgressPaint").also { pbProgressPaintField = it }
                val bf = pbBgPaintField ?: findField(cls, "mBgPaint").also { pbBgPaintField = it }
                val paint = pf?.get(view) as? Paint
                val bgP = bf?.get(view) as? Paint
                if (paint != null) {
                    val stroke = when (ringThickness) {
                        1 -> 4.5f
                        2 -> 10.0f
                        else -> 7.0f
                    }
                    paint.strokeWidth = stroke
                    bgP?.strokeWidth = (stroke - 0.5f).coerceAtLeast(1f)
                    val w = view.width
                    val h = view.height
                    if (w > 0 && h > 0) {
                        val cx = w * 0.5f
                        val cy = h * 0.5f
                        when (ringStyle) {
                            1 -> { // Rainbow Sweep
                                val sweep = SweepGradient(cx, cy, RAINBOW_COLORS, null)
                                drawMatrix.reset()
                                drawMatrix.postRotate((SystemClock.uptimeMillis() / 6f) % 360f, cx, cy)
                                sweep.setLocalMatrix(drawMatrix)
                                paint.shader = sweep
                                paint.alpha = 255
                            }
                            2 -> { // Chasing Comet
                                paint.shader = null
                                paint.alpha = 255
                            }
                            3 -> { // Neon Cyberpunk
                                val sweep = SweepGradient(cx, cy, NEON_COLORS, null)
                                drawMatrix.reset()
                                drawMatrix.postRotate((SystemClock.uptimeMillis() / 8f) % 360f, cx, cy)
                                sweep.setLocalMatrix(drawMatrix)
                                paint.shader = sweep
                                paint.alpha = 255
                            }
                            4 -> { // Pulse Glow
                                paint.shader = null
                                paint.alpha = (140f + 115f * ((sin(SystemClock.uptimeMillis() / 220.0).toFloat() + 1f) * 0.5f)).toInt()
                            }
                            else -> {
                                paint.shader = null
                                paint.alpha = 255
                            }
                        }
                    }
                }
            }
        }

        val res = proceed()

        if (savedContent != null) {
            runCatching {
                pbContentField?.set(view, savedContent)
                val rf = pbRectField ?: findField(cls, "mProgressRect").also { pbRectField = it }
                val rect = rf?.get(view) as? RectF
                if (rect != null) {
                    val refH = when {
                        rect.height() > 0f -> rect.height()
                        view.height > 0 -> view.height.toFloat()
                        else -> 44f
                    }
                    outsideTextPaint.textSize = refH * 0.42f
                    val tw = outsideTextPaint.measureText(savedContent!!)
                    val fm = outsideTextPaint.fontMetrics
                    canvas.drawText(
                        savedContent!!,
                        rect.left - tw - 8f,
                        rect.centerY() - (fm.ascent + fm.descent) * 0.5f,
                        outsideTextPaint,
                    )
                }
            }
        }

        if (wantRingStyle && ringStyle == 2 && view.width > 0 && view.height > 0) {
            runCatching {
                val paint = pbProgressPaintField?.get(view) as? Paint
                val sw = paint?.strokeWidth ?: 7f
                val half = sw * 0.5f
                auraRect.set(half, half, view.width - half, view.height - half)
                val startAngle = ((SystemClock.uptimeMillis() % 1300L) / 1300f) * 360f - 90f
                cometPaint.strokeWidth = sw * 1.25f
                canvas.drawArc(auraRect, startAngle, 40f, false, cometPaint)
            }
        }

        if (wantRingStyle && ringStyle > 0) {
            view.postInvalidateOnAnimation()
        }
        return res
    }

    // ---- Edge Glow Drawing (Classic + 8 NeOrigin Styles) ----

    private fun drawOuterGlow(view: View, canvas: Canvas, path: Path, rect: RectF, radius: Float) {
        val dp = view.resources.displayMetrics.density
        val pulse = computePulseFactor()
        val isGyroGlass = style == HookPreferences.ISLAND_GLOW_STYLE_GYRO_GLASS
        val baseAlpha = (intensityPct / 100f) * pulse * if (isGyroGlass) (0.72f + gyroShimmer) else 1f
        val strokeBase = widthDp * dp
        configureEdgePaint(auraPaint, rect)

        // Draw multi-pass soft outer glow following the exact native capsule path
        val spread = if (isGyroGlass) 2.1f * dp else 3.2f * dp
        for (i in 3 downTo 1) {
            auraPaint.strokeWidth = strokeBase + i * spread
            auraPaint.alpha = (baseAlpha * (0.28f / i) * 255f).toInt().coerceIn(0, 255)
            canvas.drawPath(path, auraPaint)
        }
    }

    private fun drawInnerRim(view: View, canvas: Canvas, path: Path, rect: RectF, radius: Float) {
        val dp = view.resources.displayMetrics.density
        val pulse = computePulseFactor()
        val isGyroGlass = style == HookPreferences.ISLAND_GLOW_STYLE_GYRO_GLASS
        val strokeW = (widthDp * 0.95f * dp).coerceAtLeast(1.2f * dp)
        configureEdgePaint(rimPaint, rect)
        rimPaint.strokeWidth = strokeW
        val shimmerBoost = if (isGyroGlass) (0.85f + gyroShimmer).coerceAtMost(1.15f) else (0.72f + 0.28f * pulse)
        rimPaint.alpha = ((intensityPct / 100f) * shimmerBoost * 255f).toInt().coerceIn(0, 255)
        canvas.drawPath(path, rimPaint)
    }

    private fun resolveCapsulePath(nativePath: Path?, rect: RectF, radius: Float): Path {
        if (nativePath != null && !nativePath.isEmpty) {
            return nativePath
        }
        clipPath.reset()
        clipPath.addRoundRect(rect, radius, radius, Path.Direction.CW)
        return clipPath
    }

    private fun readPreDrawCapsulePath(container: View, state: Int): Path? {
        val animField = animatorField ?: findField(container.javaClass, "mContainerAnimator").also {
            animatorField = it
        }
        val anim = runCatching { animField?.get(container) }.getOrNull() ?: return null
        if (state != 3) {
            readMainCapsuleBoundsPath(anim)?.let { return it }
        }
        val spf = strokePathMainField ?: findField(anim.javaClass, "mStrokePathMain").also {
            strokePathMainField = it
        }
        val strokePath = runCatching { spf?.get(anim) as? Path }.getOrNull()
        if (strokePath != null && !strokePath.isEmpty) return strokePath
        return readMainCapsuleBoundsPath(anim)
    }

    private fun readNativeStrokePath(container: View): Path? {
        val animField = animatorField ?: findField(container.javaClass, "mContainerAnimator").also {
            animatorField = it
        }
        val anim = runCatching { animField?.get(container) }.getOrNull() ?: return null
        // 1. OriginOS native ContainerAnimatorCommon.mStrokePathMain (exact squircle contour)
        val spf = strokePathMainField ?: findField(anim.javaClass, "mStrokePathMain").also {
            strokePathMainField = it
        }
        val strokePath = runCatching { spf?.get(anim) as? Path }.getOrNull()
        if (strokePath != null && !strokePath.isEmpty) return strokePath

        // 2. Fallback: mMainCapsule.mBounds / mMainCapsule.getBoundsPath()
        return readMainCapsuleBoundsPath(anim)
    }

    private fun readMainCapsuleBoundsPath(anim: Any): Path? {
        val mcf = mainCapsuleField ?: findField(anim.javaClass, "mMainCapsule").also {
            mainCapsuleField = it
        }
        val mainCap = runCatching { mcf?.get(anim) }.getOrNull() ?: return null
        val gm = capsuleGetBoundsPathMethod ?: mainCap.javaClass.methods.firstOrNull {
            it.name == "getBoundsPath" && it.parameterCount == 0
        }?.also {
            it.isAccessible = true
            capsuleGetBoundsPathMethod = it
        }
        val methodPath = runCatching { gm?.invoke(mainCap) as? Path }.getOrNull()?.takeIf { !it.isEmpty }
        if (methodPath != null) return methodPath

        val bf = capsuleBoundsPathField ?: findField(mainCap.javaClass, "mBounds").also {
            capsuleBoundsPathField = it
        }
        return runCatching { bf?.get(mainCap) as? Path }.getOrNull()?.takeIf { !it.isEmpty }
    }

    private fun configureEdgePaint(paint: Paint, rect: RectF) {
        val nowMs = SystemClock.uptimeMillis()
        val nowSec = nowMs / 1000f
        val rate = 0.25f + speed * 0.14f
        val cx = rect.centerX()
        val cy = rect.centerY()

        val sweepColors: IntArray? = when (style) {
            HookPreferences.ISLAND_GLOW_STYLE_RAINBOW -> RAINBOW_COLORS
            HookPreferences.ISLAND_GLOW_STYLE_COMET -> COMET_COLORS
            HookPreferences.ISLAND_GLOW_STYLE_NEON -> NEON_COLORS
            HookPreferences.ISLAND_GLOW_STYLE_AURORA -> AURORA_COLORS
            HookPreferences.ISLAND_GLOW_STYLE_DUAL_COMETS -> DUAL_COMETS_COLORS
            HookPreferences.ISLAND_GLOW_STYLE_PRISM_CRYSTAL -> PRISM_CRYSTAL_COLORS
            HookPreferences.ISLAND_GLOW_STYLE_GYRO_GLASS -> buildGyroGlassColors(nowMs)
            HookPreferences.ISLAND_GLOW_STYLE_MUSIC_BEAT -> {
                val c = IslandLiveBridge.animatedPrimaryColor(nowMs)
                val r = Color.red(c)
                val g = Color.green(c)
                val b = Color.blue(c)
                val mid = Color.argb(145, r, g, b)
                val soft = Color.argb(38, r, g, b)
                val zero = Color.argb(0, r, g, b)
                intArrayOf(zero, zero, soft, mid, Color.WHITE, mid, zero)
            }
            HookPreferences.ISLAND_GLOW_STYLE_PULSE -> null
            else -> {
                if (colorMode == HookPreferences.ISLAND_GLOW_COLOR_RGB ||
                    style == HookPreferences.ISLAND_GLOW_STYLE_FLOWING
                ) {
                    when (colorMode) {
                        HookPreferences.ISLAND_GLOW_COLOR_RGB -> RGB_SPECTRUM
                        HookPreferences.ISLAND_GLOW_COLOR_CUSTOM -> {
                            val dim = (customColorInt and 0x00FFFFFF) or 0x33000000
                            intArrayOf(dim, customColorInt, Color.WHITE, customColorInt, dim)
                        }
                        else -> {
                            val c1 = IslandLiveBridge.primaryColor
                            val c2 = IslandLiveBridge.secondaryColor
                            val dim = (c1 and 0x00FFFFFF) or 0x33000000
                            intArrayOf(dim, c1, Color.WHITE, c2, dim)
                        }
                    }
                } else {
                    null
                }
            }
        }

        if (sweepColors != null) {
            var shader = cachedSweepShader
            if (shader == null ||
                cachedSweepColors == null ||
                !sweepColors.contentEquals(cachedSweepColors) ||
                abs(cx - cachedSweepCx) > 4f ||
                abs(cy - cachedSweepCy) > 4f
            ) {
                shader = SweepGradient(cx, cy, sweepColors, null)
                cachedSweepShader = shader
                cachedSweepColors = sweepColors.copyOf()
                cachedSweepCx = cx
                cachedSweepCy = cy
            }
            val deg = when (style) {
                HookPreferences.ISLAND_GLOW_STYLE_GYRO_GLASS -> gyroCurrentDeg
                HookPreferences.ISLAND_GLOW_STYLE_COMET,
                HookPreferences.ISLAND_GLOW_STYLE_MUSIC_BEAT -> (nowSec * rate * 240f) % 360f
                HookPreferences.ISLAND_GLOW_STYLE_DUAL_COMETS -> (nowSec * rate * 260f) % 360f
                HookPreferences.ISLAND_GLOW_STYLE_AURORA -> (nowSec * rate * 130f) % 360f
                else -> (nowSec * rate * 180f) % 360f
            }
            drawMatrix.reset()
            drawMatrix.setRotate(deg, cx, cy)
            shader.setLocalMatrix(drawMatrix)
            paint.shader = shader
        } else {
            paint.shader = null
            paint.color = when {
                style == HookPreferences.ISLAND_GLOW_STYLE_PULSE && colorMode == HookPreferences.ISLAND_GLOW_COLOR_AUTO ->
                    0xFF00D4FF.toInt()
                colorMode == HookPreferences.ISLAND_GLOW_COLOR_CUSTOM -> customColorInt
                else -> IslandLiveBridge.primaryColor
            }
        }
    }

    private fun computePulseFactor(): Float {
        if (style != HookPreferences.ISLAND_GLOW_STYLE_BREATHING &&
            style != HookPreferences.ISLAND_GLOW_STYLE_PULSE
        ) return 1f
        val nowSec = SystemClock.uptimeMillis() / 1000f
        val freq = 0.35f + speed * 0.16f
        return 0.55f + 0.45f * ((sin(nowSec * freq * Math.PI * 2.0).toFloat() + 1f) * 0.5f)
    }

    // ---- Aura / Spot Glow (All 13 NeOrigin Effects) ----

    private fun drawIslandSpotGlow(
        canvas: Canvas,
        path: Path,
        rect: RectF,
        styleId: Int,
        sizeMode: Int,
        speedMode: Int,
        alphaPct: Int,
    ) {
        val w = rect.width()
        val h = rect.height()
        if (w <= 0f || h <= 0f) return
        val alphaFactor = (alphaPct / 100f).coerceIn(0f, 1f)
        if (alphaFactor <= 0f) return

        val nowMs = SystemClock.uptimeMillis()
        val musicActive = IslandLiveBridge.isMusicActiveRecently(nowMs)
        val beat = if (musicActive) IslandLiveBridge.beatEnergy.coerceIn(0.2f, 1f) else 0.35f

        canvas.save()
        try {
            canvas.clipPath(path)
            if (styleId >= 7) {
                drawAdvancedSpotVisuals(canvas, rect, styleId, sizeMode, speedMode, alphaFactor, nowMs, beat)
                return
            }

            val spd = when (speedMode) {
                1 -> 2.8f
                2 -> 4.2f
                else -> 1.0f
            }
            val beatScale = beat * 0.4f + 1.0f
            val beatShiftY = (beat - 0.35f) * h * 0.4f
            val baseR = when (sizeMode) {
                1 -> max(1.35f * h, min(w * 0.42f, 220f))
                2 -> max(1.8f * h, min(w * 0.55f, 300f))
                else -> max(0.95f * h, min(w * 0.32f, 150f))
            }
            val t1 = (nowMs * spd) / 720.0
            val x1 = rect.left + (sin((nowMs * spd) / 1100.0).toFloat() * 0.16f + 0.22f + cos(t1).toFloat() * 0.08f) * w
            val y1 = rect.top + (sin(t1).toFloat() * 0.3f + 0.5f) * h - beatShiftY
            val r1 = (sin((nowMs * spd) / 600.0).toFloat() * 0.18f + 0.92f) * baseR * beatScale

            val t2 = (nowMs * spd) / 840.0
            val x2 = rect.right - (cos((nowMs * spd) / 1250.0).toFloat() * 0.15f + 0.2f - sin(t2).toFloat() * 0.07f) * w
            val y2 = rect.top + (cos(t2).toFloat() * 0.3f + 0.5f) * h + beatShiftY
            val r2 = baseR * 0.88f * beatScale * (cos((nowMs * spd) / 700.0).toFloat() * 0.2f + 0.9f)

            val x3 = rect.centerX() + 0.1f * w * sin((nowMs * spd) / 950.0).toFloat()
            val y3 = rect.centerY() - 1.25f * beatShiftY
            val r3 = baseR * 0.75f * (0.45f * beat + 0.85f)

            val palette = resolveSpotPalette(styleId, nowMs)
            drawRadialOrb(canvas, x1, y1, r1, scaleAlpha(palette[0], alphaFactor), scaleAlpha(palette[1], alphaFactor), 0.55f)
            drawRadialOrb(canvas, x2, y2, r2, scaleAlpha(palette[2], alphaFactor), scaleAlpha(palette[3], alphaFactor), 0.55f)
            drawRadialOrb(canvas, x3, y3, r3, scaleAlpha(palette[4], alphaFactor), scaleAlpha(palette[5], alphaFactor), 0.50f)
        } finally {
            canvas.restore()
        }
    }

    private fun drawRadialOrb(canvas: Canvas, cx: Float, cy: Float, radius: Float, c0: Int, c1: Int, midStop: Float) {
        if (radius <= 4f) return
        fillPaint.shader = RadialGradient(cx, cy, radius, intArrayOf(c0, c1, 0), floatArrayOf(0f, midStop, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, radius, fillPaint)
    }

    private fun resolveSpotPalette(styleId: Int, nowMs: Long): IntArray = when (styleId) {
        1 -> intArrayOf( // Northern Lights (Aurora)
            0xDD00E676.toInt(), 0x5500BFA5, 0xDDAA00FF.toInt(),
            0x557C4DFF, 0xDD00E5FF.toInt(), 0x4400E676,
        )
        2 -> intArrayOf( // Sunset Haze
            0xDDFF7043.toInt(), 0x55FF8A65, 0xDDFF4081.toInt(),
            0x55F48FB1, 0xDDFFD54F.toInt(), 0x44FF8A65,
        )
        3 -> intArrayOf( // Deep Space (Nebula)
            0xDD00E5FF.toInt(), 0x5500B0FF, 0xDD536DFE.toInt(),
            0x553D5AFE, 0xDD7C4DFF.toInt(), 0x4400E5FF,
        )
        4 -> intArrayOf( // Moonlight Opal
            0xDDE0E0E0.toInt(), 0x5590A4AE, 0xDDD1C4E9.toInt(),
            0x55B39DDB, 0xDDF5F5F5.toInt(), 0x44B0BEC5,
        )
        5 -> { // Dynamic Album Glow
            val base = IslandLiveBridge.animatedPrimaryColor(nowMs)
            val r = Color.red(base); val g = Color.green(base); val b = Color.blue(base)
            val hsv1 = FloatArray(3).also { Color.colorToHSV(base, it) }
            hsv1[1] = (hsv1[1] * 0.92f).coerceIn(0.35f, 1f)
            hsv1[2] = (hsv1[2] * 0.88f).coerceIn(0.4f, 1f)
            val c2 = Color.HSVToColor(hsv1)
            val hsv2 = FloatArray(3).also { Color.colorToHSV(base, it) }
            hsv2[1] = (hsv2[1] * 0.75f).coerceIn(0.25f, 1f)
            hsv2[2] = (hsv2[2] * 1.15f).coerceAtMost(1f)
            val c3 = Color.HSVToColor(hsv2)
            intArrayOf(
                Color.argb(221, r, g, b), Color.argb(85, r, g, b),
                Color.argb(208, Color.red(c2), Color.green(c2), Color.blue(c2)),
                Color.argb(80, Color.red(c2), Color.green(c2), Color.blue(c2)),
                Color.argb(200, Color.red(c3), Color.green(c3), Color.blue(c3)),
                Color.argb(64, Color.red(c3), Color.green(c3), Color.blue(c3)),
            )
        }
        else -> { // 6 = Prism Mist
            val h0 = (nowMs / 28f) % 360f
            val c1 = Color.HSVToColor(floatArrayOf(h0, 0.85f, 1f))
            val c2 = Color.HSVToColor(floatArrayOf((h0 + 75f) % 360f, 0.85f, 1f))
            val c3 = Color.HSVToColor(floatArrayOf((h0 + 150f) % 360f, 0.85f, 1f))
            intArrayOf(
                Color.argb(216, Color.red(c1), Color.green(c1), Color.blue(c1)),
                Color.argb(85, Color.red(c1), Color.green(c1), Color.blue(c1)),
                Color.argb(208, Color.red(c2), Color.green(c2), Color.blue(c2)),
                Color.argb(80, Color.red(c2), Color.green(c2), Color.blue(c2)),
                Color.argb(200, Color.red(c3), Color.green(c3), Color.blue(c3)),
                Color.argb(64, Color.red(c3), Color.green(c3), Color.blue(c3)),
            )
        }
    }

    private fun drawAdvancedSpotVisuals(
        canvas: Canvas,
        rect: RectF,
        styleId: Int,
        sizeMode: Int,
        speedMode: Int,
        alphaFactor: Float,
        nowMs: Long,
        beat: Float,
    ) {
        val w = rect.width()
        val h = rect.height()
        val spd = when (speedMode) {
            1 -> 2.2f
            2 -> 3.6f
            else -> 1.0f
        }
        when (styleId) {
            7, 8 -> { // Neon Liquid Wave / Dynamic Music Wave
                val (topC, midC, crestC, backC) = if (styleId == 8) {
                    val base = IslandLiveBridge.animatedPrimaryColor(nowMs)
                    val r = Color.red(base); val g = Color.green(base); val b = Color.blue(base)
                    QuadInt(
                        scaleAlpha(Color.argb(221, r, g, b), alphaFactor),
                        scaleAlpha(Color.argb(102, r, g, b), alphaFactor),
                        scaleAlpha(Color.WHITE, alphaFactor * 0.9f),
                        scaleAlpha(0x56FFFFFF, alphaFactor * 0.6f),
                    )
                } else {
                    QuadInt(
                        scaleAlpha(0xDD00E5FF.toInt(), alphaFactor),
                        scaleAlpha(0x777C4DFF, alphaFactor),
                        scaleAlpha(0xEE80D8FF.toInt(), alphaFactor * 0.95f),
                        scaleAlpha(0x66FF007F, alphaFactor * 0.65f),
                    )
                }
                val level = when (sizeMode) {
                    1 -> 0.65f
                    2 -> 0.85f
                    else -> 0.50f
                }
                val baseY = rect.bottom - h * level
                val amp = 0.18f * h * (0.5f * beat + 0.8f)
                val amp2 = amp * 0.65f
                val ph1 = (nowMs * spd) / 600f
                val ph2 = (nowMs * spd) / 450f
                val steps = 28
                val dx = w / steps
                wavePath1.reset()
                waveCrest.reset()
                wavePath1.moveTo(rect.left, rect.bottom + 5f)
                for (i in 0..steps) {
                    val x = rect.left + i * dx
                    val p = i.toFloat() / steps
                    val y = baseY + sin(6.28f * p * 1.5f + ph1) * amp + cos(6.28f * p * 2.8f - ph2) * amp * 0.35f
                    wavePath1.lineTo(x, y)
                    if (i == 0) waveCrest.moveTo(x, y) else waveCrest.lineTo(x, y)
                }
                wavePath1.lineTo(rect.right, rect.bottom + 5f)
                wavePath1.close()
                fillPaint.shader = LinearGradient(
                    rect.left, baseY - amp, rect.left, rect.bottom,
                    intArrayOf(topC, midC, 0), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP,
                )
                canvas.drawPath(wavePath1, fillPaint)
                crestPaint.shader = null
                crestPaint.color = crestC
                crestPaint.strokeWidth = 3.5f * (0.3f * beat + 1f)
                canvas.drawPath(waveCrest, crestPaint)

                wavePath2.reset()
                wavePath2.moveTo(rect.left, rect.bottom + 5f)
                for (i in 0..steps) {
                    val x = rect.left + i * dx
                    val p = i.toFloat() / steps
                    val y = baseY + 0.08f * h + cos(6.28f * p * 2.0f - ph1 * 1.3f) * amp2
                    wavePath2.lineTo(x, y)
                }
                wavePath2.lineTo(rect.right, rect.bottom + 5f)
                wavePath2.close()
                fillPaint.shader = null
                fillPaint.color = backC
                canvas.drawPath(wavePath2, fillPaint)
            }
            9 -> { // Cosmic Stardust (Fireflies)
                fillPaint.shader = null
                for (i in 0 until 16) {
                    val phase = (nowMs * spd * ((i % 5) * 0.22f + 0.55f)) / 1000f + i * 1.618f
                    val px = rect.left + ((sin(phase * 0.8f + i * 1.3f) * 0.46f + 0.5f) * 0.84f + 0.08f) * w
                    val py = rect.top + ((cos(phase * 1.25f + i * 0.7f) * 0.42f + 0.5f) * 0.76f + 0.12f) * h
                    val a = (255f * alphaFactor * (abs(sin(phase * 2.5f + i * 2f)) * 0.65f + 0.35f)).roundToInt().coerceIn(0, 255)
                    val r = ((i % 4) * 1.3f + 1.8f) * (beat * 0.35f + 1f)
                    val c = when (i % 4) {
                        0 -> 0xFF00D4FF.toInt()
                        1 -> 0xFFFFD700.toInt()
                        2 -> 0xFFE040FB.toInt()
                        else -> Color.WHITE
                    }
                    fillPaint.color = c
                    fillPaint.alpha = a / 4
                    canvas.drawCircle(px, py, r * 2.6f, fillPaint)
                    fillPaint.alpha = a
                    canvas.drawCircle(px, py, r, fillPaint)
                }
            }
            10 -> { // Cyber Laser Beam
                val beamY = rect.top + ((sin((nowMs * spd) / 700f) * 0.5f + 0.5f) * 0.44f + 0.28f) * h
                val beamH = max(14f, h * 0.35f)
                fillPaint.shader = LinearGradient(
                    rect.left, beamY - beamH * 0.5f, rect.left, beamY + beamH * 0.5f,
                    intArrayOf(0, scaleAlpha(0xBB00D4FF.toInt(), alphaFactor), 0),
                    floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP,
                )
                canvas.drawRect(rect.left, beamY - beamH * 0.5f, rect.right, beamY + beamH * 0.5f, fillPaint)
                val flareX = rect.left + ((sin((nowMs * spd) / 480f) * 0.5f + 0.5f) * 0.76f + 0.12f) * w
                val flareR = max(35f, 0.85f * h * (0.3f * beat + 1f))
                fillPaint.shader = RadialGradient(
                    flareX, beamY, flareR,
                    intArrayOf(scaleAlpha(Color.WHITE, alphaFactor), scaleAlpha(0x8800D4FF.toInt(), alphaFactor), 0),
                    floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP,
                )
                canvas.drawCircle(flareX, beamY, flareR, fillPaint)
                fillPaint.shader = null
                fillPaint.color = scaleAlpha(Color.WHITE, alphaFactor * 0.9f)
                canvas.drawRect(rect.left, beamY - 1.2f, rect.right, beamY + 1.2f, fillPaint)
            }
            11 -> { // Aurora Curtains
                val ribbonW = w * 0.28f
                for (i in 0 until 5) {
                    val ph = (nowMs * spd) / 800f + i * 1.15f
                    val rx = rect.left + (i * 0.2f + 0.1f) * w + sin(ph) * w * 0.12f
                    val colors = if (i % 2 == 0) {
                        intArrayOf(
                            scaleAlpha(0xCC00E676.toInt(), alphaFactor),
                            scaleAlpha(0x991DE9B6.toInt(), alphaFactor),
                            scaleAlpha(0x22AA00FF, alphaFactor),
                            0,
                        )
                    } else {
                        intArrayOf(
                            scaleAlpha(0xCC7C4DFF.toInt(), alphaFactor),
                            scaleAlpha(0x9900E5FF.toInt(), alphaFactor),
                            scaleAlpha(0x1100E676, alphaFactor),
                            0,
                        )
                    }
                    fillPaint.shader = LinearGradient(
                        rx, rect.top, rx, rect.bottom, colors,
                        floatArrayOf(0f, 0.45f, 0.85f, 1f), Shader.TileMode.CLAMP,
                    )
                    val halfW = (ribbonW * 0.5f) * (cos(ph * 1.3f) * 0.25f + 0.85f)
                    canvas.drawRoundRect(rx - halfW, rect.top, rx + halfW, rect.bottom, halfW, halfW, fillPaint)
                }
            }
            12 -> { // Holographic Prism
                val span = w * 1.4f
                drawMatrix.reset()
                drawMatrix.postRotate(32f, rect.centerX(), rect.centerY())
                drawMatrix.postTranslate(((nowMs * spd * 0.22f) % span) - 0.2f * span - 0.3f * w, 0f)
                val grad = LinearGradient(
                    rect.left, rect.centerY(), rect.left + span, rect.centerY(),
                    intArrayOf(
                        0,
                        scaleAlpha(0x6680D8FF, alphaFactor),
                        scaleAlpha(0x88EA80FC.toInt(), alphaFactor),
                        scaleAlpha(0x99FFE57F.toInt(), alphaFactor),
                        scaleAlpha(0x88B9F6CA.toInt(), alphaFactor),
                        scaleAlpha(0xDDFFFFFF.toInt(), alphaFactor),
                        scaleAlpha(0x6680D8FF, alphaFactor),
                        0,
                    ),
                    floatArrayOf(0f, 0.18f, 0.35f, 0.5f, 0.65f, 0.78f, 0.88f, 1f),
                    Shader.TileMode.CLAMP,
                )
                grad.setLocalMatrix(drawMatrix)
                fillPaint.shader = grad
                canvas.drawRect(rect, fillPaint)
            }
            13 -> { // Solar Plasma
                val colW = w * 0.26f
                for (i in 0 until 4) {
                    val ph = i * 1.4f + (nowMs * spd) / 500f
                    val px = rect.left + (i * 0.22f + 0.16f) * w + sin(ph * 1.2f) * 0.05f * w
                    val topY = rect.bottom - (0.78f * h * (sin(ph) * 0.35f + 0.65f)) * (0.45f * beat + 1f)
                    fillPaint.shader = LinearGradient(
                        px, rect.bottom, px, topY,
                        intArrayOf(
                            scaleAlpha(-575202276, alphaFactor),
                            scaleAlpha(-285250304, alphaFactor),
                            scaleAlpha(-10752, alphaFactor),
                            0x00FFD600,
                        ),
                        floatArrayOf(0f, 0.45f, 0.85f, 1f), Shader.TileMode.CLAMP,
                    )
                    val halfW = (colW * 0.5f) * (cos(ph * 0.9f) * 0.3f + 0.8f)
                    canvas.drawRoundRect(px - halfW, topY, px + halfW, rect.bottom, halfW, halfW, fillPaint)
                }
            }
        }
    }

    private data class QuadInt(val a: Int, val b: Int, val c: Int, val d: Int)

    private fun scaleAlpha(color: Int, factor: Float): Int =
        (color and 0x00FFFFFF) or ((Color.alpha(color) * factor).roundToInt().coerceIn(0, 255) shl 24)

    // ---- Expanded Island Custom Background ----

    private fun getExpandedBgBitmap(): Bitmap? {
        val tok = expandedBgToken
        if (tok <= 0L) {
            cachedBgBitmap?.let { if (!it.isRecycled) runCatching { it.recycle() } }
            cachedBgBitmap = null
            cachedBgToken = 0L
            return null
        }
        val existing = cachedBgBitmap
        if (existing != null && !existing.isRecycled && cachedBgToken == tok) {
            return existing
        }
        cachedBgToken = tok
        var decoded: Bitmap? = null
        // 1. Prefer libxposed RemoteFile (SELinux-safe, no root required)
        runCatching {
            module.openRemoteFile(HookPreferences.ISLAND_EXPANDED_BG_FILE).use { pfd ->
                ParcelFileDescriptor.AutoCloseInputStream(pfd).use { input ->
                    decoded = BitmapFactory.decodeStream(input)
                }
            }
        }
        // 2. Base64 fallback from RemotePreferences
        if (decoded == null) {
            val b64 = runCatching {
                prefsProvider()?.getString(HookPreferences.KEY_ISLAND_EXPANDED_BG_BASE64, "")
            }.getOrNull().orEmpty()
            if (b64.isNotEmpty()) {
                runCatching {
                    val bytes = Base64.decode(b64, Base64.DEFAULT)
                    decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }
            }
        }
        cachedBgBitmap?.let { if (it !== decoded && !it.isRecycled) runCatching { it.recycle() } }
        cachedBgBitmap = decoded
        return decoded
    }

    private fun drawExpandedIslandBackground(
        canvas: Canvas,
        path: Path,
        rect: RectF,
        bitmap: Bitmap,
        alphaPct: Int,
    ) {
        if (bitmap.isRecycled || rect.width() <= 0f || rect.height() <= 0f) return
        canvas.save()
        try {
            canvas.clipPath(path)
            val bw = bitmap.width.toFloat()
            val bh = bitmap.height.toFloat()
            val scale: Float
            var dx = 0f
            var dy = 0f
            if (rect.height() * bw > rect.width() * bh) {
                scale = rect.height() / bh
                dx = (rect.width() - bw * scale) * 0.5f
            } else {
                scale = rect.width() / bw
                dy = (rect.height() - bh * scale) * 0.5f
            }
            drawMatrix.reset()
            drawMatrix.setScale(scale, scale)
            drawMatrix.postTranslate(rect.left + dx, rect.top + dy)
            bgPaint.alpha = ((alphaPct / 100f) * 255f).roundToInt().coerceIn(0, 255)
            canvas.drawBitmap(bitmap, drawMatrix, bgPaint)
        } catch (_: Throwable) {
        } finally {
            canvas.restore()
        }
    }

    // ---- Capsule Geometry & Animation Pacing ----

    private fun resolveCornerRadius(view: View, rect: RectF, state: Int): Float {
        val halfMin = min(rect.width(), rect.height()) * 0.5f
        return if (state == 4) {
            (28f * view.resources.displayMetrics.density).coerceAtMost(halfMin)
        } else {
            halfMin
        }
    }

    private fun isMeaningfulPill(view: View, rect: RectF): Boolean {
        val dp = view.resources.displayMetrics.density
        return rect.width() > 36f * dp && rect.height() > 14f * dp
    }

    private fun isNativeChargingCapsule(container: View): Boolean {
        val bean = runCatching {
            val dcf = displayControllerField ?: findField(container.javaClass, "mAtomIslandDisplayController").also {
                displayControllerField = it
            }
            val dc = dcf?.get(container)
            if (dc != null) {
                val gm = getMainIslandMethod ?: dc.javaClass.methods.firstOrNull {
                    it.name == "getMainIsland" && it.parameterCount == 0
                }?.also {
                    it.isAccessible = true
                    getMainIslandMethod = it
                }
                gm?.invoke(dc)
            } else {
                val af = animatorField ?: findField(container.javaClass, "mContainerAnimator").also {
                    animatorField = it
                }
                val anim = af?.get(container)
                if (anim != null) {
                    val mif = mainIslandInfoField ?: findField(anim.javaClass, "mainIslandInfo").also {
                        mainIslandInfoField = it
                    }
                    mif?.get(anim)
                } else {
                    null
                }
            }
        }.getOrNull() ?: return false

        val id = runCatching {
            val gm = getBeanIdMethod ?: bean.javaClass.methods.firstOrNull {
                it.name == "getId" && it.parameterCount == 0
            }?.also {
                it.isAccessible = true
                getBeanIdMethod = it
            }
            gm?.invoke(bean) as? String
        }.getOrNull()
        return id == "battery_charging" || id == "battery_low"
    }

    private fun readCapsuleState(container: View): Int {
        val field = stateControllerField ?: findField(container.javaClass, "mStateController").also {
            stateControllerField = it
        }
        val ctrl = runCatching { field?.get(container) }.getOrNull() ?: return 0
        val m = getStateMethod ?: ctrl.javaClass.methods.firstOrNull {
            it.name == "getState" && it.parameterCount == 0
        }?.also {
            it.isAccessible = true
            getStateMethod = it
        } ?: return 0
        return runCatching { (m.invoke(ctrl) as? Int) ?: 0 }.getOrDefault(0)
    }

    private fun readMainBounds(container: View, out: RectF): Boolean {
        val field = animatorField ?: findField(container.javaClass, "mContainerAnimator").also {
            animatorField = it
        }
        val anim = runCatching { field?.get(container) }.getOrNull() ?: return false
        val gm = getMainBoundsMethod ?: anim.javaClass.methods.firstOrNull {
            it.name == "getMainBounds" && it.parameterCount == 0
        }?.also {
            it.isAccessible = true
            getMainBoundsMethod = it
        } ?: return false
        val bounds = runCatching { gm.invoke(anim) }.getOrNull() ?: return false
        val bc = bounds.javaClass
        val ml = getLeftMethod ?: bc.methods.firstOrNull { it.name == "getLeftBounds" && it.parameterCount == 0 }?.also { getLeftMethod = it } ?: return false
        val mt = getTopMethod ?: bc.methods.firstOrNull { it.name == "getTopBounds" && it.parameterCount == 0 }?.also { getTopMethod = it } ?: return false
        val mr = getRightMethod ?: bc.methods.firstOrNull { it.name == "getRightBounds" && it.parameterCount == 0 }?.also { getRightMethod = it } ?: return false
        val mb = getBottomMethod ?: bc.methods.firstOrNull { it.name == "getBottomBounds" && it.parameterCount == 0 }?.also { getBottomMethod = it } ?: return false
        return runCatching {
            val l = (ml.invoke(bounds) as? Number)?.toFloat() ?: return@runCatching false
            val t = (mt.invoke(bounds) as? Number)?.toFloat() ?: return@runCatching false
            val r = (mr.invoke(bounds) as? Number)?.toFloat() ?: return@runCatching false
            val b = (mb.invoke(bounds) as? Number)?.toFloat() ?: return@runCatching false
            if (r <= l || b <= t) return@runCatching false
            out.set(l, t, r, b)
            true
        }.getOrDefault(false)
    }

    private fun readParentWindowTopPadding(container: View): Int {
        val parent = container.parent ?: return 0
        val m = getWindowTopPaddingMethod ?: parent.javaClass.methods.firstOrNull {
            it.name == "getWindowTopPadding" && it.parameterCount == 0
        }?.also {
            it.isAccessible = true
            getWindowTopPaddingMethod = it
        } ?: return 0
        return runCatching { (m.invoke(parent) as? Int) ?: 0 }.getOrDefault(0)
    }

    private fun isInteractiveCached(view: View, nowMs: Long): Boolean {
        if (nowMs - lastInteractiveCheckMs >= 1500L) {
            lastInteractiveCheckMs = nowMs
            val pm = view.context.getSystemService(android.content.Context.POWER_SERVICE) as? PowerManager
            cachedInteractive = pm?.isInteractive != false
        }
        return cachedInteractive
    }

    private fun scheduleNextFrame() {
        if (animScheduled) return
        animScheduled = true
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    private fun findField(cls: Class<*>, name: String): Field? {
        var cur: Class<*>? = cls
        while (cur != null) {
            val f = runCatching { cur.getDeclaredField(name).apply { isAccessible = true } }.getOrNull()
            if (f != null) return f
            cur = cur.superclass
        }
        return null
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun ensureGeometryReceiver(appCtx: Context?) {
        if (cleanedUp || appCtx == null) return
        if (!geometryReceiverRegistered.compareAndSet(false, true)) return
        receiverAppCtx = appCtx
        val filter = IntentFilter(ACTION_ISLAND_GEOMETRY_REQUEST)
        runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                appCtx.registerReceiver(geometryRequestReceiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                appCtx.registerReceiver(geometryRequestReceiver, filter)
            }
        }.onFailure {
            receiverAppCtx = null
            geometryReceiverRegistered.set(false)
        }
    }

    private fun maybeBroadcastGeometry(view: View, state: Int, bottomPx: Int) {
        if (!lyricEnabled) return
        val bottomChanged = bottomPx > 0 && abs(bottomPx - lastBroadcastBottomPx) > 6
        if (state == lastBroadcastState && !bottomChanged) return
        lastBroadcastState = state
        if (bottomPx > 0) lastBroadcastBottomPx = bottomPx
        broadcastGeometryNow(view.context.applicationContext, state, bottomPx)
    }

    private fun broadcastGeometryNow(appCtx: Context, state: Int, bottomPx: Int) {
        runCatching {
            val intent = Intent(ACTION_ISLAND_GEOMETRY_SYNC).apply {
                setPackage(FeatureRegistry.PKG_SYSTEMUI)
                putExtra(EXTRA_ISLAND_STATE, state)
                putExtra(EXTRA_ISLAND_BOTTOM_PX, bottomPx)
                if (IslandLiveBridge.hasCustomAccent) {
                    putExtra(EXTRA_ISLAND_COLOR, IslandLiveBridge.primaryColor)
                }
            }
            appCtx.sendBroadcast(intent)
        }
    }

    companion object {
        private const val TAG = "OriginHooks/IslandGlow"
        private const val CLASS_CAPSULE_CONTAINER = "com.vivo.island.view.DynamicCapsuleContainer"
        private const val CLASS_CONTAINER_ANIMATOR = "com.vivo.island.animation.ContainerAnimatorCommon"
        private const val CLASS_ATOM_ISLANDS_BEAN = "com.vivo.island.data.AtomIslandsBean"
        private const val CLASS_CIRCLE_PROGRESS_BAR = "com.vivo.island.widget.CircleProgressBar"
        private const val CLASS_BASE_LINEAR_LAYOUT = "com.vivo.island.template.AtomIslandBaseLinearLayout"
        private const val CLASS_CAPSULE_CONTENT_VIEW = "com.vivo.island.view.CapsuleContentView"
        private const val CLASS_ISLAND_MUSIC_WAVE_VIEW = "com.vivo.island.widget.music.IslandMusicWaveView"

        const val ACTION_ISLAND_GEOMETRY_SYNC = "com.originhooks.action.ISLAND_GEOMETRY_SYNC"
        const val ACTION_ISLAND_GEOMETRY_REQUEST = "com.originhooks.action.ISLAND_GEOMETRY_REQUEST"
        const val EXTRA_ISLAND_STATE = "state"
        const val EXTRA_ISLAND_BOTTOM_PX = "bottom_px"
        const val EXTRA_ISLAND_COLOR = "accent_color"

        @Volatile private var activeInstance: IslandGlowHook? = null
        private val hookedContainerClasses: MutableSet<Class<*>> =
            Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
        private val hookedAnimatorClasses: MutableSet<Class<*>> =
            Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
        private val hookedBeanClasses: MutableSet<Class<*>> =
            Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
        private val hookedProgressClasses: MutableSet<Class<*>> =
            Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
        private val hookedBaseLayoutClasses: MutableSet<Class<*>> =
            Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
        private val hookedContentViewClasses: MutableSet<Class<*>> =
            Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
        private val hookedWaveClasses: MutableSet<Class<*>> =
            Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
        @Volatile private var hasContainerDispatchDrawHook: Boolean = false
        @Volatile private var lastExpandedOverlayDrawMs: Long = 0L

        private val RGB_SPECTRUM = intArrayOf(
            0xFFFF4D6D.toInt(), 0xFFFFBE0B.toInt(), 0xFF34D399.toInt(),
            0xFF38BDF8.toInt(), 0xFFA855F7.toInt(), 0xFFFF4D6D.toInt(),
        )
        private val RAINBOW_COLORS = intArrayOf(
            0xFFFF1A1A.toInt(), 0xFFFF8800.toInt(), 0xFFFFFF00.toInt(), 0xFF00FF66.toInt(),
            0xFF00E5FF.toInt(), 0xFF2979FF.toInt(), 0xFFAA00FF.toInt(), 0xFFFF1A1A.toInt(),
        )
        private val NEON_COLORS = intArrayOf(
            0xFF00F0FF.toInt(), 0xFFFF007F.toInt(), 0xFF7000FF.toInt(), 0xFF00F0FF.toInt(),
        )
        private val COMET_COLORS = intArrayOf(
            0x00FFFFFF, 0x00FFFFFF, 0x2200E5FF, 0x8800E5FF.toInt(),
            Color.WHITE, 0x8800E5FF.toInt(), 0x00FFFFFF,
        )
        private val AURORA_COLORS = intArrayOf(
            0xFFFFD700.toInt(), 0xFF00E676.toInt(), 0xFF1DE9B6.toInt(),
            0xFFFFAB00.toInt(), 0xFFFFD700.toInt(),
        )
        private val DUAL_COMETS_COLORS = intArrayOf(
            0x00000000, 0x2200E5FF, 0xAA00E5FF.toInt(), Color.WHITE, 0x8800E5FF.toInt(), 0x00000000,
            0x00000000, 0x22FF007F, 0xAAFF007F.toInt(), Color.WHITE, 0x88FF007F.toInt(), 0x00000000,
        )
        private val PRISM_CRYSTAL_COLORS = intArrayOf(
            Color.WHITE, 0xFF80D8FF.toInt(), 0xFFEA80FC.toInt(),
            0xFFFFD180.toInt(), 0xFFA7FFEB.toInt(), Color.WHITE,
        )
        private val GYRO_GLASS_RGB_COLORS = intArrayOf(
            Color.WHITE,
            0xFF7DD3FC.toInt(),
            0xB8C084FC.toInt(),
            0x55FFFFFF,
            0x44FFFFFF,
            0xC0F472B6.toInt(),
            Color.WHITE,
            0xF0FDE68A.toInt(),
            0x55FFFFFF,
            0x44FFFFFF,
            0xD87DD3FC.toInt(),
            Color.WHITE,
        )
    }

    private fun buildGyroGlassColors(nowMs: Long): IntArray {
        if (colorMode == HookPreferences.ISLAND_GLOW_COLOR_RGB) {
            return GYRO_GLASS_RGB_COLORS
        }
        val accent = if (colorMode == HookPreferences.ISLAND_GLOW_COLOR_CUSTOM) {
            customColorInt
        } else {
            IslandLiveBridge.animatedPrimaryColor(nowMs)
        }
        val r = Color.red(accent)
        val g = Color.green(accent)
        val b = Color.blue(accent)
        val tintStrong = Color.argb(245, (r + 255) / 2, (g + 255) / 2, (b + 255) / 2)
        val tintMid = Color.argb(185, r, g, b)
        val tintSoft = Color.argb(82, r, g, b)
        val glassHairline = 0x52FFFFFF
        val counterSpec = Color.argb(235, (r + 510) / 3, (g + 510) / 3, (b + 510) / 3)
        // High-contrast beveled glass specular highlights at 0° & 180° connected by a crisp frosted rim.
        return intArrayOf(
            Color.WHITE,
            tintStrong,
            tintMid,
            glassHairline,
            tintSoft,
            tintMid,
            counterSpec,
            tintMid,
            glassHairline,
            tintSoft,
            tintStrong,
            Color.WHITE,
        )
    }
}
