package com.originhooks.app.xposed.handlers

import android.animation.ArgbEvaluator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.media.audiofx.Visualizer
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Choreographer
import android.view.View
import android.view.ViewGroup
import android.widget.RelativeLayout
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.data.MusicWaveTuning
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.util.Collections
import java.util.Locale
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Music visualizer for Origin Island (runs inside com.vivo.systemuiplugin / :island process).
 *
 *  - Collapsed island: hooks com.vivo.island.widget.music.IslandMusicWaveView and replaces the
 *    stock fake WaveAnimator values (mWaveValue) with real audio spectrum bars. Drawing, colors
 *    and line widths stay stock.
 *  - Expanded island: the IslandMusicWidget is inflated inside this same process via
 *    RemoteMusicManager (musicwidgetmix package context classloader), so we add a compact
 *    5-bar visualizer view on top of it.
 *
 *  Audio source: a single process-wide android.media.audiofx.Visualizer(0) instance. It is
 *    created once and never released until the feature is disabled, so tapping the island does
 *    not rebuild the audio effect chain (which caused ViperFX volume dips).
 */
class IslandMusicWaveRealHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> android.content.SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_MUSIC_ISLAND_VISUALIZER)
    private val barCountKey = HookPreferences.KEY_MUSIC_WAVE_BAR_COUNT
    private val freqsKey = HookPreferences.KEY_MUSIC_WAVE_BAR_FREQS
    private val colorKey = HookPreferences.KEY_MUSIC_WAVE_BAR_COLOR
    private val exactModeKey = HookPreferences.KEY_MUSIC_WAVE_EXACT_MODE
    private val bandwidthKey = HookPreferences.KEY_MUSIC_WAVE_BANDWIDTH_PCT
    private val sensitivityKey = HookPreferences.KEY_MUSIC_WAVE_SENSITIVITY_PCT
    private val styleKey = HookPreferences.KEY_MUSIC_WAVE_STYLE
    private val delayKey = HookPreferences.KEY_MUSIC_WAVE_DELAY_MS
    private val minBrightnessKey = HookPreferences.KEY_MUSIC_WAVE_MIN_BRIGHTNESS_PCT
    @Volatile private var enabled: Boolean = false
    @Volatile private var minBrightnessPct: Int = MusicWaveTuning.DEFAULT_BRIGHTNESS_PCT
    @Volatile private var sensitivity: Float = 1f
    @Volatile private var waveStyle: Int = MusicWaveTuning.STYLE_BARS
    @Volatile private var manualBarColor: Int? = null
    @Volatile private var loader: ClassLoader? = null
    @Volatile private var pluginLoader: ClassLoader? = null

    private val hookedCollapsedClasses: MutableSet<Class<*>> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    private val hookedColorClasses: MutableSet<Class<*>> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    private val hookedExpandedClasses: MutableSet<Class<*>> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))

    private val controllers: MutableMap<View, WaveController> = Collections.synchronizedMap(WeakHashMap())
    private val feed = MusicWaveCapture.feed()

    fun install(classLoader: ClassLoader) {
        loader = classLoader
        reloadConfig()
        if (!enabled) return
        installHooks(classLoader)
    }

    fun cleanupForHotReload() {
        enabled = false
        synchronized(controllers) {
            controllers.values.forEach { it.stop() }
            controllers.clear()
        }
        runCatching { MusicWaveCapture.release() }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key != null && key != enabledKey && key != barCountKey && key != freqsKey &&
            key != colorKey && key != exactModeKey && key != bandwidthKey &&
            key != sensitivityKey && key != styleKey && key != delayKey && key != minBrightnessKey
        ) {
            return
        }
        val was = enabled
        reloadConfig()
        if (enabled && !was) {
            (pluginLoader ?: loader)?.let { installHooks(it) }
        }
        if (!enabled) {
            synchronized(controllers) {
                controllers.values.forEach { it.stop() }
                controllers.clear()
            }
            MusicWaveCapture.release()
            WaveColorBus.reset()
        } else if (was) {
            synchronized(controllers) {
                controllers.values.forEach { it.onConfigChanged() }
            }
        }
    }

    private fun reloadConfig() {
        val prefs = runCatching { prefsProvider() }.getOrNull()
        enabled = runCatching { prefs?.getBoolean(enabledKey, false) == true }.getOrDefault(false)
        val count = MusicWaveTuning.sanitizeBarCount(
            runCatching {
                prefs?.getInt(barCountKey, MusicWaveTuning.DEFAULT_BARS)
                    ?: MusicWaveTuning.DEFAULT_BARS
            }.getOrDefault(MusicWaveTuning.DEFAULT_BARS),
        )
        val rawFreqs = runCatching { prefs?.getString(freqsKey, "") }.getOrNull()
        val freqs = MusicWaveTuning.parseFrequencies(rawFreqs, count)
        val exactMode = runCatching {
            prefs?.getBoolean(exactModeKey, false) == true
        }.getOrDefault(false)
        val bandwidth = runCatching {
            prefs?.getInt(bandwidthKey, 8) ?: 8
        }.getOrDefault(8).coerceIn(0, 50)
        val delayMs = MusicWaveTuning.sanitizeDelayMs(
            runCatching {
                prefs?.getInt(delayKey, MusicWaveTuning.DEFAULT_DELAY_MS)
                    ?: MusicWaveTuning.DEFAULT_DELAY_MS
            }.getOrDefault(MusicWaveTuning.DEFAULT_DELAY_MS),
        )
        minBrightnessPct = MusicWaveTuning.sanitizeMinBrightnessPct(
            runCatching {
                prefs?.getInt(minBrightnessKey, MusicWaveTuning.DEFAULT_BRIGHTNESS_PCT)
                    ?: MusicWaveTuning.DEFAULT_BRIGHTNESS_PCT
            }.getOrDefault(MusicWaveTuning.DEFAULT_BRIGHTNESS_PCT),
        )
        val rawColor = runCatching { prefs?.getString(colorKey, "") }.getOrNull()
        val cleanColor = HookPreferences.normalizeColorHex(rawColor.orEmpty())
        manualBarColor = if (cleanColor.isEmpty()) null else {
            runCatching { Color.parseColor(cleanColor) }.getOrNull()
        }
        sensitivity = MusicWaveTuning.sanitizeSensitivity(
            runCatching { prefs?.getInt(sensitivityKey, 100) ?: 100 }.getOrDefault(100),
        ) / 100f
        waveStyle = MusicWaveTuning.sanitizeStyle(
            runCatching { prefs?.getInt(styleKey, MusicWaveTuning.STYLE_BARS) ?: MusicWaveTuning.STYLE_BARS }
                .getOrDefault(MusicWaveTuning.STYLE_BARS),
        )
        MusicWaveCapture.configure(count, freqs, exactMode, bandwidth, delayMs)
        if (enabled) {
            module.log(
                Log.INFO,
                TAG,
                "config bars=$count freqs=" + freqs.joinToString(",") +
                    " color=" + (manualBarColor?.let { String.format(Locale.US, "#%08X", it) } ?: "auto") +
                    " style=$waveStyle sensitivity=${(sensitivity * 100).roundToInt()}%" +
                    " exact=$exactMode bandwidth=$bandwidth% delay=${delayMs}ms minBright=$minBrightnessPct%",
            )
        }
    }

    private fun usesCustomCollapsedDraw(): Boolean =
        MusicWaveCapture.currentBarCount() != MusicWaveTuning.DEFAULT_BARS ||
            manualBarColor != null || waveStyle != MusicWaveTuning.STYLE_BARS

    private fun installHooks(cl: ClassLoader) {
        val waveCls = runCatching {
            Class.forName("com.vivo.island.widget.music.IslandMusicWaveView", false, cl)
        }.getOrNull()
        val beanCls = runCatching {
            Class.forName("com.vivo.island.data.AtomIslandsBean", false, cl)
        }.getOrNull()
        val remoteCls = runCatching {
            Class.forName("com.vivo.island.music.RemoteMusicManager", false, cl)
        }.getOrNull()

        // Base com.android.systemui ClassLoader does not host com.vivo.island.* classes
        // (they live in com.vivo.systemuiplugin / dynamically loaded plugin ClassLoader).
        // Skip silently so we neither emit false warnings nor lock out the real plugin ClassLoader!
        if (waveCls == null && beanCls == null && remoteCls == null) return
        pluginLoader = cl

        var installedAny = false
        if (waveCls != null && hookedCollapsedClasses.add(waveCls)) {
            hookCollapsed(waveCls)
            installedAny = true
        }
        if (beanCls != null && hookedColorClasses.add(beanCls)) {
            hookColorSource(beanCls)
            installedAny = true
        }
        if (remoteCls != null && hookedExpandedClasses.add(remoteCls)) {
            hookExpanded(remoteCls)
            installedAny = true
        }
        if (installedAny) {
            module.log(Log.INFO, TAG, "hooks installed")
        }
    }

    /**
     * On track change inside the expanded island the collapsed wave template is not re-bound,
     * so prepareColors() is not called again and the expanded view kept the previous track color.
     * AtomIslandsDataReceiver updates the existing bean in place via copyFrom() -> setWaveColor(),
     * which fires for every new waveColor bundle (album palette from musicwidgetmix). Mirror the
     * 5-step gradient into WaveColorBus so the expanded bars recolor immediately.
     */
    private fun hookColorSource(cls: Class<*>) {
        val m = cls.declaredMethods.firstOrNull {
            it.name == "setWaveColor" && it.parameterTypes.size == 1
        } ?: run {
            module.log(Log.WARN, TAG, "AtomIslandsBean.setWaveColor not found")
            return
        }
        val evaluator = ArgbEvaluator()
        runCatching {
            m.isAccessible = true
            module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                val res = chain.proceed()
                if (enabled) {
                    runCatching {
                        val list = chain.getArg(0) as? List<*> ?: return@runCatching
                        val first = list.getOrNull(0) as? Int ?: return@runCatching
                        val second = if (list.size >= 2) (list[1] as? Int) ?: first else first
                        val arr = IntArray(5)
                        for (i in 0 until 5) {
                            arr[i] = if (list.size == 1) first
                            else (evaluator.evaluate(i / 4f, first, second) as Int)
                        }
                        WaveColorBus.set(brightenAutoColors(arr))
                    }
                }
                res
            }
            module.log(Log.INFO, TAG, "hooked AtomIslandsBean.setWaveColor")
        }.onFailure { module.log(Log.WARN, TAG, "setWaveColor hook failed: ${it.message}") }
    }

    // ---------------------------------------------------------------- collapsed wave

    private fun hookCollapsed(cls: Class<*>) {
        val startMethod = cls.declaredMethods.firstOrNull {
            it.name == "startMusicRhythmAnim" && it.parameterTypes.size == 1
        }
        if (startMethod == null) {
            module.log(Log.WARN, TAG, "startMusicRhythmAnim not found; methods=" + cls.declaredMethods.joinToString {
                it.name + "(" + it.parameterTypes.joinToString { p -> p.simpleName } + ")"
            })
            return
        }
        val waveField = findField(cls, "mWaveValue")
        val startField = findField(cls, "mMusicStart")
        val transitionField = findField(cls, "mPercentTransition")
        val animatorField = findField(cls, "mWaveAnimator")
        val colorsField = findField(cls, "mColors")
        val lastColorsField = findField(cls, "mLastColors")
        val paintField = findField(cls, "mPaint")
        val lineWidthField = findField(cls, "mMusicLineWidth")
        val lineSpaceField = findField(cls, "mMusicLineWidthSpace")
        val totalWidthField = findField(cls, "mMusicTotalWidth")
        val collapsedFields = arrayOf(
            waveField,
            startField,
            transitionField,
            animatorField,
            colorsField,
            lastColorsField,
            paintField,
            lineWidthField,
            lineSpaceField,
            totalWidthField,
        )
        module.log(Log.INFO, TAG, "collapsed fields wave=" + (waveField != null) + " start=" + (startField != null) +
            " trans=" + (transitionField != null) + " anim=" + (animatorField != null) +
            " colors=" + (colorsField != null) + " lastColors=" + (lastColorsField != null) +
            " paint=" + (paintField != null) + " lineWidth=" + (lineWidthField != null) +
            " lineSpace=" + (lineSpaceField != null) + " totalWidth=" + (totalWidthField != null) +
            " count=" + collapsedFields.count { it != null })

        runCatching {
            startMethod.isAccessible = true
            module.hook(startMethod).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                val view = chain.thisObject as? View
                val wantStart = runCatching { chain.getArg(0) as? Boolean ?: false }.getOrDefault(false)
                if (!enabled || view == null || waveField == null) return@intercept chain.proceed()

                if (wantStart) {
                    // Take over completely: never let the stock fake animator run.
                    runCatching { startField?.setBoolean(view, false) }
                    stopStockAnimators(view, animatorField)
                    runCatching { transitionField?.setFloat(view, 1f) }
                    applyColors(view, cls, animatorField, colorsField)
                    MusicWaveCapture.setPlaying(true)
                    MusicWaveCapture.ensure({ msg -> module.log(Log.INFO, TAG, msg) }, view.context)
                    val ctrl = synchronized(controllers) {
                        controllers.getOrPut(view) {
                            WaveController(
                                view = view,
                                waveField = waveField,
                                startField = startField,
                                transitionField = transitionField,
                                colorsField = colorsField,
                                lastColorsField = lastColorsField,
                                paintField = paintField,
                                lineWidthField = lineWidthField,
                                lineSpaceField = lineSpaceField,
                                totalWidthField = totalWidthField,
                            )
                        }
                    }
                    ctrl.onConfigChanged(forceLayout = true)
                    ctrl.start()
                    null
                } else {
                    runCatching { startField?.setBoolean(view, false) }
                    controllers[view]?.stop()
                    MusicWaveCapture.setPlaying(false)
                    chain.proceed()
                }
            }
        }.onFailure { module.log(Log.WARN, TAG, "hook startMusicRhythmAnim failed: ${it.message}") }

        // The stock view hard-codes 5 lines in onDraw. For any other bar count we draw our own
        // lines (same paint, palette and geometry) instead of letting the stock 5-line draw run.
        val onDrawMethod = cls.declaredMethods.firstOrNull {
            it.name == "onDraw" && it.parameterTypes.size == 1 &&
                it.parameterTypes[0] == Canvas::class.java
        }
        if (onDrawMethod != null) {
            runCatching {
                onDrawMethod.isAccessible = true
                module.hook(onDrawMethod).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                    val view = chain.thisObject as? View
                    val canvas = runCatching { chain.getArg(0) as? Canvas }.getOrNull()
                    if (enabled && view != null && canvas != null && usesCustomCollapsedDraw()) {
                        val ctrl = synchronized(controllers) { controllers[view] }
                        if (ctrl != null && ctrl.drawCustom(canvas)) return@intercept null
                    }
                    chain.proceed()
                }
            }.onFailure { module.log(Log.WARN, TAG, "hook onDraw failed: ${it.message}") }
        } else {
            module.log(Log.WARN, TAG, "IslandMusicWaveView.onDraw not found")
        }

        // Apply island colors as soon as they are prepared (stock applied them in the animator start callback).
        cls.declaredMethods.firstOrNull { it.name == "prepareColors" && it.parameterTypes.size == 1 }?.let { m ->
            runCatching {
                m.isAccessible = true
                module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                    val res = chain.proceed()
                    val view = chain.thisObject as? View
                    val colors = runCatching { chain.getArg(0) as? IntArray }.getOrNull()
                    if (enabled && view != null && colors != null && colors.size >= 5 && colors.any { it != 0 }) {
                        val bright = brightenAutoColors(colors)
                        WaveColorBus.set(bright)
                        runCatching { cls.getMethod("setColors", IntArray::class.java).invoke(view, bright) }
                    }
                    res
                }
            }
        }
        // Track every color array that reaches the stock wave view (gradient from album art).
        cls.declaredMethods.firstOrNull { it.name == "setColors" && it.parameterTypes.size == 1 }?.let { m ->
            runCatching {
                m.isAccessible = true
                module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                    val res = chain.proceed()
                    if (enabled) {
                        val colors = runCatching { chain.getArg(0) as? IntArray }.getOrNull()
                        if (colors != null) {
                            val bright = brightenAutoColors(colors)
                            WaveColorBus.set(bright)
                            runCatching {
                                val v = chain.thisObject as? View
                                if (v != null) colorsField?.set(v, bright)
                            }
                        }
                    }
                    res
                }
            }
        }
        module.log(Log.INFO, TAG, "hooked IslandMusicWaveView")
    }

    private fun stopStockAnimators(view: View, animatorField: Field?) {
        runCatching {
            val anim = animatorField?.get(view) ?: return
            for (name in arrayOf("mStartAnimator", "mStopAnimator", "mTimeAnimator")) {
                val f = findField(anim.javaClass, name) ?: continue
                val a = runCatching { f.get(anim) }.getOrNull() ?: continue
                runCatching { a.javaClass.getMethod("cancel").invoke(a) }
            }
        }
    }

    // Auto colors come from album art; dark covers yield near-black bars that vanish
    // on the black island. Raise HSL lightness to the configured floor (hue and
    // saturation preserved, alpha kept). Manual colors and a 0% floor pass through.
    private fun brightenAutoColors(colors: IntArray): IntArray {
        if (manualBarColor != null || minBrightnessPct <= 0) return colors
        val floor = minBrightnessPct / 100f
        return IntArray(colors.size) { i ->
            val c = colors[i]
            if (c == 0 || Color.alpha(c) == 0) c else brightenColor(c, floor)
        }
    }

    // Manual RGB<->HSL (android.graphics.Color.RGBToHSL/HSLToColor are hidden APIs).
    private fun brightenColor(color: Int, minLightness: Float): Int {
        val r = Color.red(color) / 255f
        val g = Color.green(color) / 255f
        val b = Color.blue(color) / 255f
        val maxC = maxOf(r, g, b)
        val minC = minOf(r, g, b)
        val delta = maxC - minC
        var lightness = (maxC + minC) / 2f
        if (lightness >= minLightness) return color
        val saturation = when {
            delta == 0f -> 0f
            lightness < 0.5f -> delta / (maxC + minC)
            else -> delta / (2f - maxC - minC)
        }
        val hue = when {
            delta == 0f -> 0f
            maxC == r -> ((g - b) / delta % 6f + 6f) % 6f * 60f
            maxC == g -> ((b - r) / delta + 2f) * 60f
            else -> ((r - g) / delta + 4f) * 60f
        }
        lightness = minLightness
        val chroma = (1f - kotlin.math.abs(2f * lightness - 1f)) * saturation
        val x = chroma * (1f - kotlin.math.abs((hue / 60f) % 2f - 1f))
        val m = lightness - chroma / 2f
        val (rr, gg, bb) = when {
            hue < 60f -> Triple(chroma, x, 0f)
            hue < 120f -> Triple(x, chroma, 0f)
            hue < 180f -> Triple(0f, chroma, x)
            hue < 240f -> Triple(0f, x, chroma)
            hue < 300f -> Triple(x, 0f, chroma)
            else -> Triple(chroma, 0f, x)
        }
        val alpha = Color.alpha(color)
        return Color.argb(
            alpha,
            ((rr + m) * 255f).roundToInt().coerceIn(0, 255),
            ((gg + m) * 255f).roundToInt().coerceIn(0, 255),
            ((bb + m) * 255f).roundToInt().coerceIn(0, 255),
        )
    }

    private fun applyColors(view: View, cls: Class<*>, animatorField: Field?, colorsField: Field?) {
        runCatching {
            val anim = animatorField?.get(view)
            val colors = (anim?.let { findField(it.javaClass, "mColors")?.get(it) } as? IntArray)
                ?: (colorsField?.get(view) as? IntArray)
                ?: return
            if (colors.size >= 5 && colors.any { it != 0 }) {
                val bright = brightenAutoColors(colors)
                WaveColorBus.set(bright)
                cls.getMethod("setColors", IntArray::class.java).invoke(view, bright)
            }
        }
    }

    private fun findField(cls: Class<*>, name: String): Field? {
        var c: Class<*>? = cls
        while (c != null && c != Any::class.java) {
            val f = runCatching { c!!.getDeclaredField(name) }.getOrNull()
            if (f != null) {
                f.isAccessible = true
                return f
            }
            c = c.superclass
        }
        return null
    }

    private inner class WaveController(
        private val view: View,
        private val waveField: Field,
        private val startField: Field?,
        private val transitionField: Field?,
        private val colorsField: Field?,
        private val lastColorsField: Field?,
        private val paintField: Field?,
        private val lineWidthField: Field?,
        private val lineSpaceField: Field?,
        private val totalWidthField: Field?,
    ) {
        private val handler = Handler(Looper.getMainLooper())
        private var running = false
        private var bars = FloatArray(MusicWaveCapture.currentBarCount()) { 0f }
        private val barsLock = Any()
        private val density = view.resources.displayMetrics.density
        private val colorEvaluator = ArgbEvaluator()
        private val wavePath = Path()
        private val choreographer = Choreographer.getInstance()
        private var lastFrameNanos = 0L
        private var lastRequestedFps = -1f
        private var lastVoteNanos = 0L
        private val frameCallback = Choreographer.FrameCallback { frameTimeNanos ->
            onFrame(frameTimeNanos)
        }

        fun start() {
            if (Looper.myLooper() != Looper.getMainLooper()) {
                handler.post { start() }
                return
            }
            if (running) return
            onConfigChanged(forceLayout = true)
            running = true
            lastFrameNanos = 0L
            choreographer.removeFrameCallback(frameCallback)
            choreographer.postFrameCallback(frameCallback)
        }

        fun stop() {
            if (Looper.myLooper() != Looper.getMainLooper()) {
                handler.post { stop() }
                return
            }
            running = false
            choreographer.removeFrameCallback(frameCallback)
            lastFrameNanos = 0L
            lastRequestedFps = -1f
            runCatching { view.setRequestedFrameRate(View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT) }
            applySurfaceFrameRate(view, 0f)
            runCatching { startField?.setBoolean(view, false) }
            synchronized(barsLock) { bars.fill(0f) }
            writeBars()
        }

        private fun requestCurrentDisplayRate() {
            val fps = runCatching { view.display?.refreshRate ?: 0f }.getOrDefault(0f)
            if (fps > 0f && fps != lastRequestedFps) {
                lastRequestedFps = fps
                runCatching { view.setRequestedFrameRate(fps) }
                applySurfaceFrameRate(view, fps)
            }
        }

        private fun onFrame(frameTimeNanos: Long) {
            if (!running) return
            requestCurrentDisplayRate()
            val dtSec = if (lastFrameNanos == 0L) {
                1f / 60f
            } else {
                (frameTimeNanos - lastFrameNanos) / 1_000_000_000f
            }
            lastFrameNanos = frameTimeNanos
            // The system keeps re-voting the window frame rate, so re-assert ours periodically;
            // without this the island settles back to 60 fps after a moment.
            if (frameTimeNanos - lastVoteNanos >= 100_000_000L) {
                lastVoteNanos = frameTimeNanos
                val fps = lastRequestedFps
                if (fps > 0f) applySurfaceFrameRate(view, fps)
            }
            step(dtSec.coerceIn(0.001f, 0.1f))
            if (running) choreographer.postFrameCallback(frameCallback)
        }

        fun onConfigChanged(forceLayout: Boolean = false) {
            if (Looper.myLooper() != Looper.getMainLooper()) {
                handler.post { onConfigChanged(forceLayout) }
                return
            }
            val count = MusicWaveCapture.currentBarCount()
            var resized = false
            synchronized(barsLock) {
                if (bars.size != count) {
                    bars = FloatArray(count)
                    resized = true
                }
            }
            applyLayoutForBars(count, forceLayout || resized)
            if (running) view.postInvalidateOnAnimation() else writeBars()
        }

        private fun applyLayoutForBars(count: Int, force: Boolean) {
            runCatching {
                val n = count.coerceIn(MusicWaveTuning.MIN_BARS, MusicWaveTuning.MAX_BARS)
                val lineWidthPx = runCatching { lineWidthField?.getInt(view) }
                    .getOrNull()
                    ?.takeIf { it > 0 }
                    ?: (2f * density).roundToInt()
                val spacePx = runCatching { lineSpaceField?.getInt(view) }
                    .getOrNull()
                    ?.takeIf { it > 0 }
                    ?: (4f * density).roundToInt()
                val stockWidth = runCatching { totalWidthField?.getInt(view) }
                    .getOrNull()
                    ?.takeIf { it > 0 }
                    ?: ((18f * density + 0.5f).toInt())
                val targetWidth = if (n <= MusicWaveTuning.DEFAULT_BARS) {
                    stockWidth
                } else {
                    max(stockWidth, lineWidthPx + (n - 1) * spacePx)
                }
                val lp = view.layoutParams
                if (lp != null) {
                    if (force || lp.width != targetWidth) {
                        lp.width = targetWidth
                        view.layoutParams = lp
                        view.requestLayout()
                    }
                } else {
                    view.layoutParams = ViewGroup.LayoutParams(
                        targetWidth,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    )
                    view.requestLayout()
                }
            }
        }

        private fun step(dtSec: Float) {
            val count = MusicWaveCapture.currentBarCount()
            var resized = false
            synchronized(barsLock) {
                if (bars.size != count) {
                    bars = FloatArray(count)
                    resized = true
                }
            }
            if (resized) onConfigChanged(forceLayout = true)

            val lv = feed.get(900L)
            val half = if (view.height > 0) view.height / 2f else density * 12f
            val maxHalf = (half * 0.74f).coerceAtLeast(3f)
            val t = (System.currentTimeMillis() % 2000L) / 2000f
            // Frame-rate independent smoothing: alpha 0.42 per 40 ms step -> tau ~73 ms.
            val blend = (1f - exp(-dtSec / SMOOTH_TAU_SEC)).coerceIn(0f, 1f)
            synchronized(barsLock) {
                if (bars.size != count) bars = FloatArray(count)
                for (i in 0 until count) {
                    val level = if (lv != null && lv.size == count) {
                        (lv[i] * sensitivity).coerceIn(0f, 1f)
                    } else {
                        // No real data: small quiet breathing (not the stock fake sequence).
                        (0.07f + 0.07f * sin((t * Math.PI * 2.0).toFloat() + i * 0.7f))
                            .coerceAtLeast(0.03f)
                    }
                    val target = maxHalf * (0.14f + 0.86f * level)
                    bars[i] += (target - bars[i]) * blend
                }
            }
            writeBars()
        }

        private fun writeBars() {
            runCatching {
                if (MusicWaveCapture.currentBarCount() == MusicWaveTuning.DEFAULT_BARS) {
                    val arr = (waveField.get(view) as? FloatArray) ?: return@runCatching
                    synchronized(barsLock) {
                        for (i in 0 until min(arr.size, bars.size)) arr[i] = bars[i]
                        if (arr.size > bars.size) {
                            for (i in bars.size until arr.size) arr[i] = 0f
                        }
                    }
                }
                view.postInvalidateOnAnimation()
            }
        }

        /** @return true when the custom multi-bar waveform was drawn. */
        fun drawCustom(canvas: Canvas): Boolean {
            val count = MusicWaveCapture.currentBarCount()
            val snapshot = synchronized(barsLock) {
                if (bars.size == count) bars.copyOf() else FloatArray(count)
            }
            val paint = runCatching { paintField?.get(view) as? Paint }.getOrNull() ?: return false
            val colors = runCatching { colorsField?.get(view) as? IntArray }.getOrNull() ?: return false
            if (colors.isEmpty()) return false
            val w = view.width.toFloat()
            val h = view.height.toFloat()
            if (w <= 0f || h <= 0f) return false
            val lineWidth = runCatching { lineWidthField?.getInt(view) }
                .getOrNull()
                ?.takeIf { it > 0 }
                ?.toFloat()
                ?: (2f * density)
            val left = lineWidth / 2f
            val right = (w - lineWidth / 2f).coerceAtLeast(left)
            val pitch = if (count > 1) (right - left) / (count - 1) else 0f
            val lastColors = runCatching { lastColorsField?.get(view) as? IntArray }.getOrNull()
            val transition = runCatching { transitionField?.getFloat(view) }.getOrNull() ?: 1f
            val cy = h / 2f
            val maxHalf = (cy * 0.74f).coerceAtLeast(3f)
            val manual = manualBarColor
            val colorAt: (Int) -> Int = { i ->
                val color = if (manual != null) {
                    manual
                } else {
                    val colorIndex = if (colors.size <= 1) 0 else {
                        ((i.toFloat() / max(1, count - 1)) * (colors.size - 1))
                            .roundToInt()
                            .coerceIn(0, colors.size - 1)
                    }
                    val targetColor = colors[colorIndex]
                    val fromColor = lastColors?.getOrNull(colorIndex) ?: targetColor
                    if (transition >= 1f || transition <= 0f) {
                        targetColor
                    } else {
                        colorEvaluator.evaluate(transition, fromColor, targetColor) as Int
                    }
                }
                if (Color.alpha(color) != 0) color else 0xFFFFFFFF.toInt()
            }
            val style = waveStyle
            val savedStyle = paint.style
            val savedStrokeWidth = paint.strokeWidth
            try {
                if (style == MusicWaveTuning.STYLE_BARS) {
                    paint.style = Paint.Style.STROKE
                    for (i in 0 until count) {
                        val x = if (count == 1) w / 2f else left + i * pitch
                        // WaveController stores already-scaled half-lengths (pixels), matching stock mWaveValue.
                        val half = snapshot.getOrElse(i) { 0f }
                            .coerceIn(0f, maxHalf)
                            .coerceAtLeast(lineWidth / 2f)
                        paint.color = colorAt(i)
                        canvas.drawLine(x, cy - half, x, cy + half, paint)
                    }
                } else {
                    // WaveController stores already-scaled half-lengths (pixels), matching stock mWaveValue.
                    val levels = FloatArray(count) { i ->
                        (snapshot.getOrElse(i) { 0f } / maxHalf).coerceIn(0f, 1f)
                    }
                    paint.strokeWidth = lineWidth
                    drawWaveStyle(canvas, paint, levels, colorAt, style, w, h, wavePath)
                }
            } finally {
                paint.style = savedStyle
                paint.strokeWidth = savedStrokeWidth
            }
            return true
        }
    }

    // ---------------------------------------------------------------- expanded widget

    private fun hookExpanded(cls: Class<*>) {
        val m = cls.declaredMethods.firstOrNull {
            it.name == "getIslandMusicWidget" && it.parameterTypes.isEmpty()
        } ?: run {
            module.log(Log.WARN, TAG, "RemoteMusicManager.getIslandMusicWidget not found")
            return
        }
        runCatching {
            m.isAccessible = true
            module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                val res = chain.proceed()
                if (enabled) runCatching { (res as? ViewGroup)?.let { attachExpanded(it) } }
                res
            }
            module.log(Log.INFO, TAG, "hooked RemoteMusicManager.getIslandMusicWidget")
        }.onFailure { module.log(Log.WARN, TAG, "expanded hook failed: ${it.message}") }
    }

    private val relayoutHooked: MutableSet<Class<*>> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))

    private fun attachExpanded(widget: ViewGroup) {
        val ctx = widget.context ?: return
        val density = ctx.resources.displayMetrics.density
        fun px(dp: Float) = (dp * density + 0.5f).toInt()

        var existing: IslandVisualizerView? = null
        for (i in 0 until widget.childCount) {
            val c = widget.getChildAt(i)
            if (c is IslandVisualizerView) {
                existing = c
                break
            }
        }
        if (existing == null) {
            val vizView = IslandVisualizerView(
                ctx,
                feed,
                {
                    val manual = manualBarColor
                    if (manual != null) IntArray(5) { manual } else WaveColorBus.get()
                },
                { sensitivity },
                { waveStyle },
            )
            vizView.layoutParams = RelativeLayout.LayoutParams(px(EXP_W_DP), px(EXP_H_DP))
            widget.addView(vizView)
            module.log(Log.INFO, TAG, "expanded visualizer attached to " + widget.javaClass.simpleName)
        }
        hookRelayout(widget)
        applyExpandedOverrides(widget)
    }

    /** Re-applies our layout after stock initView/reLayoutView (they reset text margins). */
    private fun applyExpandedOverrides(widget: ViewGroup) {
        val ctx = widget.context ?: return
        val density = ctx.resources.displayMetrics.density
        fun px(dp: Float) = (dp * density + 0.5f).toInt()

        for (i in 0 until widget.childCount) {
            val c = widget.getChildAt(i)
            if (c is IslandVisualizerView) {
                val lp = c.layoutParams as? RelativeLayout.LayoutParams
                if (lp != null) {
                    val w = px(EXP_W_DP)
                    val h = px(EXP_H_DP)
                    val me = px(EXP_MARGIN_END_DP)
                    val top = px(EXP_TOP_DP)
                    if (lp.width != w || lp.height != h || lp.marginEnd != me || lp.topMargin != top ||
                        lp.width == 0 || lp.height == 0) {
                        lp.width = w
                        lp.height = h
                        lp.marginEnd = me
                        lp.topMargin = top
                        lp.addRule(RelativeLayout.ALIGN_PARENT_END)
                        lp.addRule(RelativeLayout.ALIGN_PARENT_TOP)
                        c.layoutParams = lp
                    }
                }
                break
            }
        }

        // Keep title/artist/lyrics clear of the bars on the right.
        val textEnd = px(EXP_TEXT_END_DP)
        for (name in arrayOf("track_name", "artist_name", "tv_lrc")) {
            runCatching {
                var id = ctx.resources.getIdentifier(name, "id", ctx.packageName)
                if (id == 0) id = ctx.resources.getIdentifier(name, "id", "com.vivo.musicwidgetmix")
                if (id == 0) return@runCatching
                val tv = widget.findViewById<View>(id) ?: return@runCatching
                val tlp = tv.layoutParams as? ViewGroup.MarginLayoutParams ?: return@runCatching
                if (tlp.marginEnd != textEnd) {
                    tlp.marginEnd = textEnd
                    tv.layoutParams = tlp
                }
            }
        }
    }

    private fun hookRelayout(widget: ViewGroup) {
        val wcls = widget.javaClass
        synchronized(relayoutHooked) {
            if (!relayoutHooked.add(wcls)) return
        }
        runCatching {
            val m = wcls.getDeclaredMethod("reLayoutView")
            m.isAccessible = true
            module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                val res = chain.proceed()
                val w = chain.thisObject as? ViewGroup
                if (enabled && w != null) runCatching { applyExpandedOverrides(w) }
                res
            }
            module.log(Log.INFO, TAG, "hooked " + wcls.simpleName + ".reLayoutView")
        }.onFailure { module.log(Log.WARN, TAG, "reLayoutView hook failed: ${it.message}") }
    }

    private class IslandVisualizerView(
        context: Context,
        private val feed: WaveFeed,
        private val colorProvider: () -> IntArray,
        private val sensitivityProvider: () -> Float,
        private val styleProvider: () -> Int,
    ) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        private val density = context.resources.displayMetrics.density
        private val wavePath = Path()
        private var bars = FloatArray(MusicWaveCapture.currentBarCount()) { 0.08f }
        private val choreographer = Choreographer.getInstance()
        private var running = false
        private var lastFrameNanos = 0L
        private var lastRequestedFps = -1f
        private val frameCallback = Choreographer.FrameCallback { frameTimeNanos ->
            onFrame(frameTimeNanos)
        }

        init {
            paint.strokeWidth = 3.8f * density
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            updateRunning()
        }

        override fun onDetachedFromWindow() {
            super.onDetachedFromWindow()
            stop()
        }

        override fun onVisibilityChanged(changedView: View, visibility: Int) {
            super.onVisibilityChanged(changedView, visibility)
            updateRunning()
        }

        override fun onWindowVisibilityChanged(visibility: Int) {
            super.onWindowVisibilityChanged(visibility)
            updateRunning()
        }

        private fun updateRunning() {
            if (isAttachedToWindow && visibility == View.VISIBLE && windowVisibility == View.VISIBLE) {
                start()
            } else {
                stop()
            }
        }

        private fun start() {
            if (running) return
            running = true
            lastFrameNanos = 0L
            choreographer.removeFrameCallback(frameCallback)
            choreographer.postFrameCallback(frameCallback)
        }

        private fun stop() {
            if (!running) return
            running = false
            choreographer.removeFrameCallback(frameCallback)
            lastFrameNanos = 0L
            lastRequestedFps = -1f
            runCatching { setRequestedFrameRate(View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT) }
            applySoftFrameRate(this, false, 0f, "OriginHooksExpanded")
        }

        private fun requestCurrentDisplayRate() {
            val fps = runCatching { display?.refreshRate ?: 0f }.getOrDefault(0f)
            if (fps > 0f && fps != lastRequestedFps) {
                lastRequestedFps = fps
                runCatching { setRequestedFrameRate(fps) }
            }
        }

        private fun onFrame(frameTimeNanos: Long) {
            if (!running) return
            requestCurrentDisplayRate()
            val dtSec = if (lastFrameNanos == 0L) {
                1f / 60f
            } else {
                (frameTimeNanos - lastFrameNanos) / 1_000_000_000f
            }
            lastFrameNanos = frameTimeNanos
            step(dtSec.coerceIn(0.001f, 0.1f))
            if (running) choreographer.postFrameCallback(frameCallback)
        }

        private fun step(dtSec: Float) {
            val count = MusicWaveCapture.currentBarCount()
            if (bars.size != count) bars = FloatArray(count) { 0.08f }
            val lv = feed.get(900L)
            val t = (System.currentTimeMillis() % 2000L) / 2000f
            val blend = (1f - exp(-dtSec / SMOOTH_TAU_SEC)).coerceIn(0f, 1f)
            for (i in 0 until count) {
                val level = if (lv != null && lv.size == count) {
                    (lv[i] * sensitivityProvider()).coerceIn(0f, 1f)
                } else {
                    (0.07f + 0.07f * sin((t * Math.PI * 2.0).toFloat() + i * 0.7f)).coerceAtLeast(0.02f)
                }
                bars[i] += (level - bars[i]) * blend
            }
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val colors = colorProvider()
            val n = bars.size.coerceAtLeast(1)
            val slot = w / n
            val stroke = min(3.8f * density, slot * 0.62f).coerceAtLeast(0.9f * density)
            paint.strokeWidth = stroke
            val cy = h / 2f
            val maxHalf = (h * 0.47f).coerceAtLeast(stroke)
            val colorAt: (Int) -> Int = { i ->
                val c = if (colors.isEmpty()) 0 else {
                    val idx = if (colors.size <= 1) 0 else {
                        ((i.toFloat() / max(1, n - 1)) * (colors.size - 1))
                            .roundToInt()
                            .coerceIn(0, colors.size - 1)
                    }
                    colors[idx]
                }
                if (c != 0 && Color.alpha(c) != 0) c else 0xFFFFFFFF.toInt()
            }
            val style = styleProvider()
            if (style == MusicWaveTuning.STYLE_BARS) {
                paint.style = Paint.Style.STROKE
                for (i in 0 until n) {
                    val x = slot * (i + 0.5f)
                    val lvl = bars.getOrElse(i) { 0f }.coerceIn(0f, 1f)
                    val half = (maxHalf * (0.16f + 0.84f * lvl)).coerceAtLeast(stroke / 2f)
                    paint.color = colorAt(i)
                    canvas.drawLine(x, cy - half, x, cy + half, paint)
                }
            } else {
                val levels = FloatArray(n) { i ->
                    val lvl = bars.getOrElse(i) { 0f }.coerceIn(0f, 1f)
                    (0.16f + 0.84f * lvl).coerceIn(0f, 1f)
                }
                drawWaveStyle(canvas, paint, levels, colorAt, style, w, h, wavePath)
            }
        }
    }

    companion object {
        private const val TAG = "OriginHooks.MusicWaveReal"
        private const val SMOOTH_TAU_SEC = 0.0734f
        private const val EXP_W_DP = 50f
        private const val EXP_H_DP = 49f
        private const val EXP_MARGIN_END_DP = 20f
        private const val EXP_TOP_DP = 27f
        private const val EXP_TEXT_END_DP = 82f
    }
}

/** Album-art gradient captured from the stock collapsed wave (5 ARGB colors), shared with the expanded widget. */
private object WaveColorBus {
    private val white = IntArray(5) { 0xFFFFFFFF.toInt() }
    @Volatile private var colors: IntArray = white

    fun set(arr: IntArray?) {
        if (arr == null || arr.size < 5) return
        val copy = IntArray(5) { i -> arr[i] }
        if (copy.all { it == 0 || Color.alpha(it) == 0 }) return
        colors = copy
    }

    fun get(): IntArray = colors

    fun reset() {
        colors = white
    }
}

/**
 * Votes a frame rate directly on the window's SurfaceControl transaction (the same call the
 * framework makes internally), bypassing feature-flag gated View APIs. fps <= 0 clears the vote.
 */
private fun applySurfaceFrameRate(target: View, fps: Float): String = runCatching {
    val vri = View::class.java.getMethod("getViewRootImpl").invoke(target)
        ?: return@runCatching "no vri"
    val sc = vri.javaClass.getDeclaredField("mSurfaceControl").apply { isAccessible = true }
        .get(vri) ?: return@runCatching "no sc"
    val scCls = Class.forName("android.view.SurfaceControl")
    val txCls = Class.forName("android.view.SurfaceControl\$Transaction")
    val tx = txCls.getConstructor().newInstance()
    if (fps > 0f) {
        txCls.getMethod(
            "setFrameRate",
            scCls,
            Float::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
        ).invoke(tx, sc, fps, 1)
    } else {
        txCls.getMethod("clearFrameRate", scCls).invoke(tx, sc)
    }
    txCls.getMethod("apply").invoke(tx)
    "ok"
}.getOrElse { it.javaClass.simpleName + ": " + it.message }

/**
 * Asks Vivo's SoftVRR manager (the same API the stock island wave uses with a 30 fps cap) to
 * raise the frame-rate limit of the window region that hosts [target]. Best effort only: on
 * non-Vivo builds or when app VRR is disabled this silently does nothing.
 */
private fun applySoftFrameRate(target: View?, enable: Boolean, fps: Float, tag: String): String {
    if (target == null) return "no view"
    val group: View = if (target is ViewGroup) target else (target.parent as? ViewGroup ?: target)
    return runCatching {
        val appVrr = runCatching {
            Class.forName("com.vivo.softopt.SoftFPSUtils", false, group.javaClass.classLoader)
                .getMethod("isEnableAppVRR")
                .invoke(null) as? Boolean
        }.getOrNull()
        val m = View::class.java.getMethod(
            "setSoftFrameParam",
            Boolean::class.javaPrimitiveType,
            Float::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
            Boolean::class.javaPrimitiveType,
            Boolean::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
            String::class.java,
        )
        m.invoke(group, enable, fps, 0, false, false, 0, tag)
        "ok appVrr=$appVrr on " + group.javaClass.simpleName + (if (group is ViewGroup) "(group)" else "(view)")
    }.getOrElse { it.javaClass.simpleName + ": " + it.message }
}

/**
 * Draws one visualizer frame in the selected style. [levels] are normalized 0..1 values,
 * [colorAt] resolves the gradient color for a bar index.
 */
private fun drawWaveStyle(
    canvas: Canvas,
    paint: Paint,
    levels: FloatArray,
    colorAt: (Int) -> Int,
    style: Int,
    w: Float,
    h: Float,
    linePath: Path,
) {
    if (w <= 0f || h <= 0f) return
    val n = levels.size.coerceAtLeast(1)
    val slot = w / n
    val cy = h / 2f
    val stroke = paint.strokeWidth.coerceAtLeast(1f)
    val maxHalf = (h * 0.44f).coerceAtLeast(stroke)
    val maxAmp = (h * 0.40f).coerceAtLeast(stroke)
    fun levelAt(i: Int): Float = levels.getOrElse(i) { 0f }.coerceIn(0f, 1f)
    fun halfAt(i: Int): Float =
        (maxHalf * levelAt(i)).coerceAtLeast(stroke * 0.5f)
    fun xAt(i: Int): Float = slot * (i + 0.5f)
    // Single-row styles grow upward from the horizontal center line.
    fun yAt(i: Int): Float = cy - maxAmp * levelAt(i)

    when (style) {
        MusicWaveTuning.STYLE_LINE -> {
            paint.style = Paint.Style.STROKE
            paint.color = colorAt(0)
            if (n == 1) {
                val r = (slot * 0.35f).coerceAtLeast(stroke)
                canvas.drawLine(w / 2f - r, yAt(0), w / 2f + r, yAt(0), paint)
            } else {
                linePath.reset()
                linePath.moveTo(xAt(0), yAt(0))
                for (i in 1 until n - 1) {
                    val midX = (xAt(i) + xAt(i + 1)) * 0.5f
                    val midY = (yAt(i) + yAt(i + 1)) * 0.5f
                    linePath.quadTo(xAt(i), yAt(i), midX, midY)
                }
                linePath.lineTo(xAt(n - 1), yAt(n - 1))
                canvas.drawPath(linePath, paint)
            }
        }
        MusicWaveTuning.STYLE_CIRCLE -> {
            paint.style = Paint.Style.STROKE
            val cx = w / 2f
            val base = min(w, h) * 0.16f
            val maxR = min(w, h) * 0.46f
            for (i in 0 until n) {
                val angle = -Math.PI / 2.0 + 2.0 * Math.PI * i / n
                val r1 = base + (maxR - base) * levelAt(i)
                paint.color = colorAt(i)
                canvas.drawLine(
                    cx + (base * cos(angle)).toFloat(),
                    cy + (base * sin(angle)).toFloat(),
                    cx + (r1 * cos(angle)).toFloat(),
                    cy + (r1 * sin(angle)).toFloat(),
                    paint,
                )
            }
        }
        MusicWaveTuning.STYLE_DOTS -> {
            paint.style = Paint.Style.FILL
            val radius = (stroke * 1.05f).coerceAtMost(slot * 0.36f).coerceAtLeast(1f)
            for (i in 0 until n) {
                paint.color = colorAt(i)
                canvas.drawCircle(xAt(i), yAt(i), radius, paint)
            }
        }
        else -> {
            paint.style = Paint.Style.STROKE
            for (i in 0 until n) {
                val x = xAt(i)
                paint.color = colorAt(i)
                canvas.drawLine(x, cy - halfAt(i), x, cy + halfAt(i), paint)
            }
        }
    }
}

private class WaveFeed {
    @Volatile private var levels: FloatArray = FloatArray(MusicWaveTuning.DEFAULT_BARS)
    @Volatile private var at: Long = 0L

    fun set(arr: FloatArray) {
        levels = arr.copyOf()
        at = System.currentTimeMillis()
    }

    fun get(maxAgeMs: Long): FloatArray? {
        val t = at
        if (t == 0L || System.currentTimeMillis() - t > maxAgeMs) return null
        return levels
    }

    fun clear(count: Int = MusicWaveTuning.DEFAULT_BARS) {
        at = 0L
        levels = FloatArray(MusicWaveTuning.sanitizeBarCount(count))
    }
}

/**
 * Process-wide audio capture. One Visualizer for the whole process lifetime so the audio
 * effect chain is not rebuilt on UI events (no ViperFX dips on island taps).
 *
 * Strategy (same as MilkyWave AudioTap): FFT-only capture, normalized scaling, log bands with
 * auto gain control. Primary session 0, fallback to active player sessions if session 0 stalls
 * or stays silent while music is playing.
 */
private object MusicWaveCapture {
    private val feed = WaveFeed()
    @Volatile private var logSink: ((String) -> Unit)? = null
    @Volatile private var viz: Visualizer? = null
    @Volatile private var playing = false
    @Volatile private var session = -1
    @Volatile private var lastCallbackAt = 0L
    @Volatile private var lastSoundAt = 0L
    @Volatile private var openedAt = 0L
    @Volatile private var lastOpenAttempt = 0L
    @Volatile private var lastFailureLog = 0L
    @Volatile private var lastLog = 0L
    private var frames = 0L
    private var sessionCursor = 0
    private var backoff = 400L
    private var lastReopenAt = 0L
    private var appContext: android.content.Context? = null
    private var watchdogStarted = false
    private const val AGC_INITIAL = 14f
    private const val AGC_MIN = 4.5f
    private const val AGC_DECAY = 0.978f
    private const val NOISE_FLOOR = 0.8f
    private const val SILENCE_THRESHOLD = 0.6f
    private const val EXACT_BAND_POINTS = 5
    private const val SILENCE_DECAY = 0.55f
    private const val MAX_FRAME_DT_MS = 100L

    private val mainHandler = Handler(Looper.getMainLooper())
    private val agcHolder = floatArrayOf(AGC_INITIAL)

    private data class CaptureConfig(
        val count: Int,
        val frequencies: IntArray,
        val exactMode: Boolean,
        val bandwidthPercent: Int,
        val delayMs: Int,
        val edges: Array<FloatArray>,
    )

    @Volatile private var config: CaptureConfig = createConfig(
        MusicWaveTuning.DEFAULT_BARS,
        MusicWaveTuning.defaultFrequencies(MusicWaveTuning.DEFAULT_BARS),
        false,
        8,
    )
    private var bands = FloatArray(MusicWaveTuning.DEFAULT_BARS)
    private var lastPublishAt = 0L
    private val mags = FloatArray(512)
    private val scratch = FloatArray(MusicWaveTuning.MAX_BARS)
    private val hannCache = mutableMapOf<Int, FloatArray>()

    fun feed(): WaveFeed = feed

    fun currentBarCount(): Int = config.count

    fun configure(
        count: Int,
        frequencies: IntArray,
        exactMode: Boolean,
        bandwidthPercent: Int,
        delayMs: Int,
    ) {
        val safeCount = MusicWaveTuning.sanitizeBarCount(count)
        val safeFreqs = MusicWaveTuning.parseFrequencies(
            MusicWaveTuning.encodeFrequencies(frequencies),
            safeCount,
        )
        val safeBandwidth = bandwidthPercent.coerceIn(0, 50)
        val safeDelayMs = MusicWaveTuning.sanitizeDelayMs(delayMs)
        synchronized(this) {
            val old = config
            if (old.count == safeCount && old.frequencies.contentEquals(safeFreqs) &&
                old.exactMode == exactMode && old.bandwidthPercent == safeBandwidth &&
                old.delayMs == safeDelayMs
            ) {
                return
            }
            config = createConfig(safeCount, safeFreqs, exactMode, safeBandwidth, safeDelayMs)
            bands = FloatArray(safeCount)
            lastPublishAt = 0L
            agcHolder[0] = AGC_INITIAL
            feed.clear(safeCount)
        }
    }

    private fun createConfig(
        count: Int,
        frequencies: IntArray,
        exactMode: Boolean,
        bandwidthPercent: Int,
        delayMs: Int = MusicWaveTuning.DEFAULT_DELAY_MS,
    ): CaptureConfig {
        val safeCount = MusicWaveTuning.sanitizeBarCount(count)
        val safeFreqs = MusicWaveTuning.parseFrequencies(
            MusicWaveTuning.encodeFrequencies(frequencies),
            safeCount,
        )
        val edges = when {
            exactMode -> MusicWaveTuning.narrowBandEdges(safeFreqs, bandwidthPercent)
            MusicWaveTuning.isDefaultFrequencies(safeFreqs) ->
                MusicWaveTuning.defaultBandEdges(safeCount)
            else -> MusicWaveTuning.bandEdges(safeFreqs)
        }
        return CaptureConfig(
            count = safeCount,
            frequencies = safeFreqs,
            exactMode = exactMode,
            bandwidthPercent = bandwidthPercent,
            delayMs = MusicWaveTuning.sanitizeDelayMs(delayMs),
            edges = edges,
        )
    }

    fun setPlaying(p: Boolean) {
        playing = p
        if (p) lastOpenAttempt = 0L
    }

    fun ensure(log: (String) -> Unit, ctx: android.content.Context? = null) {
        logSink = log
        if (ctx != null && appContext == null) {
            appContext = runCatching { ctx.applicationContext ?: ctx }.getOrNull()
        }
        synchronized(this) {
            if (!watchdogStarted) {
                watchdogStarted = true
                mainHandler.postDelayed(watchdog, 1000L)
            }
        }
        openIfNeeded()
    }

    fun release() {
        synchronized(this) {
            playing = false
            watchdogStarted = false
            mainHandler.removeCallbacks(watchdog)
            runCatching { viz?.enabled = false }
            runCatching { viz?.release() }
            viz = null
            session = -1
            sessionCursor = 0
            agcHolder[0] = AGC_INITIAL
            feed.clear(config.count)
            frames = 0L
            lastCallbackAt = 0L
            lastSoundAt = 0L
            openedAt = 0L
            lastFailureLog = 0L
            logSink = null
        }
    }

    private val watchdog = object : Runnable {
        override fun run() {
            if (!watchdogStarted) return
            runCatching {
                if (playing || viz != null) {
                    val now = System.currentTimeMillis()
                    val v = viz
                    if (v == null) {
                        openIfNeeded()
                    } else if (playing) {
                        val stalled = now - lastCallbackAt > 1500L
                        val silent = now - maxOf(lastSoundAt, openedAt) > 5000L
                        if ((stalled || silent) && now - lastReopenAt > 3000L) {
                            lastReopenAt = now
                            logSink?.invoke("capture " + (if (stalled) "stalled" else "silent") + " on session " + session + ", rotating")
                            rotateOpen()
                        }
                    }
                }
            }
            if (watchdogStarted) {
                mainHandler.postDelayed(this, 1000L)
            }
        }
    }

    private fun candidateSessions(): IntArray {
        val players = playerSessions()
        val out = IntArray(players.size + 1)
        out[0] = 0
        System.arraycopy(players, 0, out, 1, players.size)
        return out
    }

    private fun playerSessions(): IntArray {
        val c = appContext ?: return IntArray(0)
        return runCatching {
            val am = c.getSystemService(android.content.Context.AUDIO_SERVICE) as? android.media.AudioManager
                ?: return IntArray(0)
            val list = am.activePlaybackConfigurations ?: return IntArray(0)
            if (list.isEmpty()) return IntArray(0)
            val stateM = android.media.AudioPlaybackConfiguration::class.java.getMethod("getPlayerState")
            val idM = android.media.AudioPlaybackConfiguration::class.java.getMethod("getSessionId")
            val tmp = IntArray(list.size)
            var n = 0
            for (p in list) {
                val usage = p.audioAttributes?.usage ?: 0
                if (usage != 1 && usage != 14 && usage != 0) continue
                if ((stateM.invoke(p) as? Int) != 2) continue
                val s = (idM.invoke(p) as? Int) ?: 0
                if (s <= 0) continue
                var dup = false
                for (i in 0 until n) if (tmp[i] == s) dup = true
                if (!dup) tmp[n++] = s
            }
            tmp.copyOf(n)
        }.getOrDefault(IntArray(0))
    }

    private fun openIfNeeded() {
        if (viz != null) return
        val now = System.currentTimeMillis()
        if (now - lastOpenAttempt < backoff) return
        lastOpenAttempt = now
        val sessions = candidateSessions()
        val s = sessions[sessionCursor % sessions.size]
        open(s)
    }

    private fun rotateOpen() {
        closeVisualizer()
        sessionCursor++
        val sessions = candidateSessions()
        val s = sessions[sessionCursor % sessions.size]
        lastOpenAttempt = 0L
        open(s)
    }

    private fun open(s: Int) {
        val v = runCatching { Visualizer(s) }.getOrElse { e ->
            onOpenFailed(s, e)
            return
        }
        runCatching { v.captureSize = Visualizer.getCaptureSizeRange()[1] }
        runCatching {
            // SCALING_MODE_NORMALIZED (0) normalizes capture independently of playback volume;
            // passing 1 was SCALING_MODE_AS_PLAYED, which crushed FFT amplitude at low volume.
            v.scalingMode = Visualizer.SCALING_MODE_NORMALIZED
        }
        val res = runCatching {
            v.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                override fun onWaveFormDataCapture(visualizer: Visualizer?, waveform: ByteArray?, samplingRate: Int) {
                    // Feeds exact-mode bars via the Goertzel path; ignored otherwise.
                    if (waveform != null && waveform.size >= 16) onWaveform(waveform, samplingRate)
                }

                override fun onFftDataCapture(visualizer: Visualizer?, fft: ByteArray?, samplingRate: Int) {
                    if (fft != null && fft.size >= 16) onFft(fft, samplingRate)
                }
            }, Visualizer.getMaxCaptureRate(), true, true)
        }
        if (res.isFailure || res.getOrNull() != 0) {
            runCatching { v.release() }
            onOpenFailed(s, res.exceptionOrNull() ?: IllegalStateException("listener error " + res.getOrNull()))
            return
        }
        val en = runCatching { v.setEnabled(true) }
        if (en.isFailure || en.getOrNull() != 0) {
            runCatching { v.release() }
            onOpenFailed(s, en.exceptionOrNull() ?: IllegalStateException("enable error " + en.getOrNull()))
            return
        }
        val now = System.currentTimeMillis()
        viz = v
        session = s
        openedAt = now
        lastCallbackAt = now
        lastSoundAt = 0L
        backoff = 400L
        agcHolder[0] = AGC_INITIAL
        val scaling = runCatching { v.scalingMode }.getOrDefault(-1)
        logSink?.invoke("visualizer opened session=$s size=${v.captureSize} scaling=$scaling")
    }

    private fun onOpenFailed(s: Int, e: Throwable) {
        backoff = min(backoff * 2, 8000L)
        val now = System.currentTimeMillis()
        if (now - lastFailureLog > 5000L) {
            lastFailureLog = now
            logSink?.invoke("visualizer open failed session=$s: " + e.javaClass.simpleName + ": " + e.message)
        }
    }

    private fun closeVisualizer() {
        val old = viz
        viz = null
        session = -1
        if (old != null) {
            runCatching { old.setEnabled(false) }
            runCatching { old.release() }
        }
    }

    private fun onFft(fft: ByteArray, samplingRateMilliHz: Int) {
        val n = fft.size
        if (n < 16) return
        val bins = n / 2
        if (mags.size < bins) return
        val cfg = config
        // Exact bars are fed by the waveform Goertzel path below, not by FFT bins.
        if (cfg.exactMode) return
        val count = cfg.count
        val sr = if (samplingRateMilliHz > 0) samplingRateMilliHz / 1000f else 44100f
        val binHz = sr / n
        if (binHz <= 0f) return
        val maxResolvableHz = (sr / 2f) * 0.95f
        for (k in 1 until bins) {
            val re = fft[k * 2].toFloat()
            val im = fft[k * 2 + 1].toFloat()
            mags[k] = sqrt(re * re + im * im)
        }
        for (j in 0 until count) {
            val edge = cfg.edges.getOrNull(j)
            val f0 = (edge?.getOrNull(0) ?: MusicWaveTuning.DEFAULT_MIN_HZ)
                .coerceIn(20f, maxResolvableHz)
            val f1 = (edge?.getOrNull(1) ?: MusicWaveTuning.DEFAULT_MAX_HZ)
                .coerceIn(f0, maxResolvableHz)
            val b0 = f0 / binHz
            val b1 = f1 / binHz
            val s = max(1, Math.ceil(b0.toDouble()).toInt())
            val e = min(bins - 1, Math.floor(b1.toDouble()).toInt())
            val gain = MusicWaveTuning.tilt(j, count)
            val rawMag = if (e < s) {
                val mid = max(1, min(bins - 1, ((b0 + b1) / 2f).toInt()))
                mags[mid]
            } else {
                var sum = 0f
                var cnt = 0
                var k = s
                while (k <= e) {
                    sum += mags[k]
                    cnt++
                    k++
                }
                if (cnt > 0) sum / cnt else 0f
            }
            // Subtract ~1-LSB FFT quantization floor before tilt so low-volume AGC boost
            // does not lift silent high-frequency bands into a flat wall.
            val eff = max(0f, rawMag - NOISE_FLOOR) * gain
            scratch[j] = eff
        }
        publishScratch(count)
    }

    // Exact mode: measure each configured frequency directly on the waveform with a
    // Hann-windowed Goertzel filter. The platform FFT uses a rectangular window, so a
    // strong tone leaks across the whole spectrum (sidelobes only ~-13 dB) and single
    // FFT bins react to frequencies far from their own. The windowed Goertzel at the
    // exact center frequency only picks up energy at that frequency (Hann sidelobes
    // fall off steeply), so a bar stays silent for tones at other frequencies.
    private fun onWaveform(waveform: ByteArray, samplingRateMilliHz: Int) {
        val cfg = config
        if (!cfg.exactMode) return
        val count = cfg.count
        if (count <= 0) return
        val sr = if (samplingRateMilliHz > 0) samplingRateMilliHz / 1000f else 44100f
        if (sr <= 0f) return
        val window = hannWindow(waveform.size)
        for (j in 0 until count) {
            val edge = cfg.edges.getOrNull(j)
            val f0 = edge?.getOrNull(0) ?: cfg.frequencies[j].toFloat()
            val f1 = edge?.getOrNull(1) ?: f0
            val mag = exactBandMagnitude(waveform, window, sr, f0, f1)
            val gain = MusicWaveTuning.tilt(j, count)
            scratch[j] = max(0f, mag - NOISE_FLOOR) * gain
        }
        publishScratch(count)
    }

    // Average Goertzel magnitude over the bar's exact band (a single frequency when the
    // configured bandwidth is 0%). Returns an amplitude in waveform sample units.
    private fun exactBandMagnitude(
        waveform: ByteArray,
        window: FloatArray,
        sampleRate: Float,
        f0: Float,
        f1: Float,
    ): Float {
        val low = min(f0, f1).coerceIn(0f, sampleRate / 2f)
        val high = max(f0, f1).coerceIn(low, sampleRate / 2f)
        if (high <= low) {
            return goertzelMagnitude(waveform, window, sampleRate, low)
        }
        var sum = 0f
        for (p in 0 until EXACT_BAND_POINTS) {
            val freq = low + (high - low) * p / (EXACT_BAND_POINTS - 1f)
            sum += goertzelMagnitude(waveform, window, sampleRate, freq)
        }
        return sum / EXACT_BAND_POINTS
    }

    private fun goertzelMagnitude(
        waveform: ByteArray,
        window: FloatArray,
        sampleRate: Float,
        frequency: Float,
    ): Float {
        if (frequency <= 0f || frequency >= sampleRate / 2f) return 0f
        val omega = 2.0 * PI * frequency.toDouble() / sampleRate.toDouble()
        val coeff = 2.0 * cos(omega)
        var sPrev = 0.0
        var sPrev2 = 0.0
        var windowSum = 0.0
        for (i in waveform.indices) {
            val w = window[i].toDouble()
            // Waveform samples are unsigned 8-bit with 128 as the silence center.
            val x = ((waveform[i].toInt() and 0xFF) - 128).toDouble() * w
            windowSum += w
            val s = x + coeff * sPrev - sPrev2
            sPrev2 = sPrev
            sPrev = s
        }
        if (windowSum <= 0.0) return 0f
        val power = sPrev * sPrev + sPrev2 * sPrev2 - coeff * sPrev * sPrev2
        val magnitude = sqrt(max(0.0, power))
        // For a sine of amplitude A at this frequency, magnitude ~= A * windowSum / 2.
        return (2.0 * magnitude / windowSum).toFloat()
    }

    private fun hannWindow(size: Int): FloatArray {
        synchronized(hannCache) {
            hannCache[size]?.let { return it }
            val window = FloatArray(size) { i ->
                (0.5 - 0.5 * cos(2.0 * PI * i / (size - 1f))).toFloat()
            }
            hannCache[size] = window
            return window
        }
    }

    private fun publishScratch(count: Int) {
        var frameMax = 0f
        for (j in 0 until count) {
            if (scratch[j] > frameMax) frameMax = scratch[j]
        }
        val now = System.currentTimeMillis()
        lastCallbackAt = now
        frames++
        // Response delay: exponential smoothing of both attack and release. A delay of
        // 0 keeps the legacy instant behaviour; dt is clamped so a long pause does not
        // suddenly snap the bars on the next frame.
        val delayMs = config.delayMs
        val dtMs = synchronized(this) {
            val dt = if (lastPublishAt > 0L) {
                (now - lastPublishAt).coerceIn(0L, MAX_FRAME_DT_MS)
            } else {
                0L
            }
            lastPublishAt = now
            dt
        }
        if (frameMax < SILENCE_THRESHOLD) {
            synchronized(this) {
                if (bands.size != count) bands = FloatArray(count)
                if (delayMs <= 0) {
                    for (j in 0 until count) bands[j] *= SILENCE_DECAY
                } else {
                    val keep = exp(-dtMs.toDouble() / delayMs).toFloat()
                    for (j in 0 until count) bands[j] *= keep
                }
                feed.set(bands)
            }
            return
        }
        lastSoundAt = now
        val agc = max(frameMax, agcHolder[0] * AGC_DECAY)
        agcHolder[0] = agc
        val norm = max(agc, AGC_MIN)
        synchronized(this) {
            if (bands.size != count) bands = FloatArray(count)
            val alpha = if (delayMs <= 0 || dtMs <= 0L) {
                1f
            } else {
                (1.0 - exp(-dtMs.toDouble() / delayMs)).toFloat()
            }
            for (j in 0 until count) {
                val x = min(1f, scratch[j] / norm)
                val target = Math.pow(x.toDouble(), 0.72).toFloat()
                bands[j] += alpha * (target - bands[j])
            }
            feed.set(bands)
        }
        if (now - lastLog > 5000L) {
            lastLog = now
            logSink?.invoke("capture session=$session frames=$frames bars=$count frameMax=" +
                String.format(Locale.US, "%.1f", frameMax) + " agc=" + String.format(Locale.US, "%.1f", norm) +
                " bands=[" + (0 until count).joinToString(",") { String.format(Locale.US, "%.2f", bands[it]) } + "]")
        }
    }
}
