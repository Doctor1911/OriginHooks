package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.graphics.ColorSpace
import android.graphics.SurfaceTexture
import android.hardware.HardwareBuffer
import android.opengl.GLES20
import android.provider.Settings
import android.util.Log
import android.view.Surface
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.WeakHashMap

/**
 * CRT screen-off animation (system_server, OriginOS 5).
 *
 * Faithful port of AOSP/Evolution X `ElectronBeam` mode 1 (the CRT screen
 * off animation):
 *  - phase 1: the captured screenshot collapses vertically into a line
 *    while stretching horizontally; each colour channel uses a slightly
 *    different shrink curve (chromatic aberration) and an additive grey
 *    pass washes the picture out to white;
 *  - phase 2: a 1-pixel-high bright horizontal line contracts horizontally
 *    into the centre and dims.
 * Outside the collapsing geometry the framebuffer is opaque black (alpha
 * 1.0), matching ElectronBeam's black background; Vivo's ColorFade layer
 * is a translucent BLAST buffer whose per-pixel alpha is honoured by
 * SurfaceFlinger, so non-opaque pixels would expose the live desktop.
 * The screen-on animation is the exact reverse.
 *
 * Vivo ships `ColorFade` with a pluggable `VivoColorFadeImpl` whose style
 * 4002 is supposed to be the CRT collapse, but OriginOS 5's shader raw
 * resources are not GLSL text, so the shader never compiles on this build.
 * We hook `ColorFade.loadShader()` and supply our own GLSL ES 1.00
 * fragment shader. Because Vivo's version skips the AOSP screenshot
 * capture (its capture hook is a no-op), we also hook
 * `VivoColorFadeImpl.captureScreenshotTextureAndSetViewportMod()` to
 * capture the display through `ColorFade.captureScreen()`, upload it to a
 * `GL_TEXTURE_EXTERNAL_OES` texture bound on unit 0 and publish its
 * SurfaceTexture transform matrix into `ColorFade.mTexMatrix`.
 *
 * Stock behaviour problem: on a plain power-button press the fade animator
 * never starts — `animateScreenStateChange` only calls
 * `mColorFadeOffAnimator.start()` when the PowerManager sleep reason is
 * one of {0,2,4,102}, and a physical power key reports reason 1. So we
 * also intercept `DisplayPowerController.animateScreenStateChange` for
 * screen-off transitions (target=OFF, displayId=0) and only spoof
 * `PowerManagerInternal.getSleepReason()` to 0 for the duration of the
 * stock call, letting stock run its own prepare/start/mPendingScreenOff
 * path. `handleSettingsChange` is used to select style 4002 and lengthen
 * the off-animator duration.
 *
 * Everything is reflection-based and fully guarded: any failure falls
 * back to the stock transition.
 */
class CrtScreenOffHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(
        FeatureRegistry.FEATURE_CRT_SCREEN_OFF,
    )

    @Volatile
    private var enabled: Boolean = false

    /** Selected CRT effect style (see HookPreferences.CRT_EFFECT_*). */
    @Volatile
    private var crtStyle: String = HookPreferences.CRT_EFFECT_BEAM

    /** Screen-off animation speed in percent (50..200, 100 = default). */
    @Volatile
    private var crtSpeedOffPercent: Int = HookPreferences.CRT_SPEED_DEFAULT

    /** Screen-on animation speed in percent (50..200, 100 = default). */
    @Volatile
    private var crtSpeedOnPercent: Int = HookPreferences.CRT_SPEED_DEFAULT

    /** Chromatic aberration strength (0..200, 100 = original look). */
    @Volatile
    private var crtChromaStrength: Int = HookPreferences.CRT_CHROMA_DEFAULT

    @Volatile
    private var appCtx: Context? = null

    /** Set only while our intercepted `animateScreenStateChange` runs. */
    private val spoofSleepReason = ThreadLocal<Boolean>()

    /** GL texture names created for each VivoColorFadeImpl instance. */
    private val fadeTextures = WeakHashMap<Any, Int>()

    /** ColorFade.prepare() mode per ColorFade instance (0=warm-up, 1=cool-down). */
    private val fadeModes = WeakHashMap<Any, Int>()

    fun install(classLoader: ClassLoader) {
        reloadConfig()
        hookColorFadeShader(classLoader)
        hookColorFadePrepare(classLoader)
        hookVivoColorFadeScreenshot(classLoader)
        hookAnimationDuration(classLoader)
        hookSleepReason(classLoader)
        hookAnimateScreenStateChange(classLoader)
        module.log(
            Log.INFO,
            TAG,
            "CRT screen-off hook installed (enabled=$enabled, style=$crtStyle, off=$crtSpeedOffPercent%, on=$crtSpeedOnPercent%, chroma=$crtChromaStrength)",
        )
    }

    fun cleanupForHotReload() {
        enabled = false
        spoofSleepReason.remove()
        synchronized(fadeTextures) { fadeTextures.clear() }
        synchronized(fadeModes) { fadeModes.clear() }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key != null && key != enabledKey &&
            key != HookPreferences.KEY_CRT_EFFECT_STYLE &&
            key != HookPreferences.KEY_CRT_EFFECT_SPEED &&
            key != HookPreferences.KEY_CRT_EFFECT_SPEED_OFF &&
            key != HookPreferences.KEY_CRT_EFFECT_SPEED_ON &&
            key != HookPreferences.KEY_CRT_CHROMA_STRENGTH
        ) return
        reloadConfig()
        module.log(
            Log.INFO,
            TAG,
            "CRT screen-off enabled=$enabled style=$crtStyle off=$crtSpeedOffPercent% on=$crtSpeedOnPercent% chroma=$crtChromaStrength",
        )
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        enabled = runCatching {
            prefs?.getBoolean(enabledKey, false) == true
        }.getOrDefault(false)
        crtStyle = runCatching {
            val raw = prefs?.getString(
                HookPreferences.KEY_CRT_EFFECT_STYLE,
                HookPreferences.CRT_EFFECT_BEAM,
            )
            if (raw == HookPreferences.CRT_EFFECT_LINES) {
                HookPreferences.CRT_EFFECT_LINES
            } else {
                HookPreferences.CRT_EFFECT_BEAM
            }
        }.getOrDefault(HookPreferences.CRT_EFFECT_BEAM)

        fun readSpeed(key: String): Int {
            val raw = when {
                prefs == null -> HookPreferences.CRT_SPEED_DEFAULT
                prefs.contains(key) -> prefs.getInt(key, HookPreferences.CRT_SPEED_DEFAULT)
                // migration: legacy single speed
                prefs.contains(HookPreferences.KEY_CRT_EFFECT_SPEED) ->
                    prefs.getInt(
                        HookPreferences.KEY_CRT_EFFECT_SPEED,
                        HookPreferences.CRT_SPEED_DEFAULT,
                    )
                else -> HookPreferences.CRT_SPEED_DEFAULT
            }
            return raw.coerceIn(HookPreferences.CRT_SPEED_MIN, HookPreferences.CRT_SPEED_MAX)
        }

        crtSpeedOffPercent = runCatching { readSpeed(HookPreferences.KEY_CRT_EFFECT_SPEED_OFF) }
            .getOrDefault(HookPreferences.CRT_SPEED_DEFAULT)
        crtSpeedOnPercent = runCatching { readSpeed(HookPreferences.KEY_CRT_EFFECT_SPEED_ON) }
            .getOrDefault(HookPreferences.CRT_SPEED_DEFAULT)
        crtChromaStrength = runCatching {
            prefs?.getInt(
                HookPreferences.KEY_CRT_CHROMA_STRENGTH,
                HookPreferences.CRT_CHROMA_DEFAULT,
            ) ?: HookPreferences.CRT_CHROMA_DEFAULT
        }.getOrDefault(HookPreferences.CRT_CHROMA_DEFAULT)
            .coerceIn(HookPreferences.CRT_CHROMA_MIN, HookPreferences.CRT_CHROMA_MAX)
    }

    // ---------------- hooks ----------------

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookAnimateScreenStateChange(classLoader: ClassLoader) {
        runCatching {
            val cls = Class.forName(
                "com.android.server.display.DisplayPowerController",
                false,
                classLoader,
            )
            var hooked = 0
            for (method in cls.declaredMethods) {
                if (method.name != "animateScreenStateChange") continue
                if (method.parameterTypes.size != 3) continue
                if (method.parameterTypes[0] != Integer.TYPE) continue
                if (method.parameterTypes[1] != Integer.TYPE) continue
                if (method.parameterTypes[2] != java.lang.Boolean.TYPE) continue
                method.isAccessible = true
                module.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val target = (chain.args.getOrNull(0) as? Int) ?: -1
                        val self = chain.thisObject
                        if (!enabled || target != DISPLAY_STATE_OFF ||
                            readIntField(self, "mDisplayId", -1) != 0
                        ) {
                            return@intercept chain.proceed()
                        }
                        // Completion pass (animator end -> sendUpdatePower
                        // State) and mid-fade re-entries must run stock
                        // untouched: mPendingScreenOff=true plus a zero
                        // color-fade level is exactly what makes stock
                        // finish the transition.
                        if (readBoolField(self, "mPendingScreenOff", false)) {
                            return@intercept chain.proceed()
                        }
                        forceCrtStyle(self)
                        // A power-button press reports sleep reason 1,
                        // which makes stock end() the animator instead of
                        // starting it. Spoof the reason only for this
                        // thread/call so stock takes its normal animator
                        // path (prepare + start + mPendingScreenOff).
                        spoofSleepReason.set(true)
                        val res = try {
                            chain.proceed()
                        } finally {
                            spoofSleepReason.remove()
                        }
                        val started = runCatching {
                            (readField(self, "mColorFadeOffAnimator")
                                as? android.animation.Animator)?.isStarted == true
                        }.getOrDefault(false)
                        if (started) {
                            module.log(Log.INFO, TAG, "CRT off: stock fade path forced (animatorStarted=true)")
                        }
                        return@intercept res
                    }
                hooked++
            }
            if (hooked == 0) {
                module.log(Log.WARN, TAG, "animateScreenStateChange not found")
            } else {
                module.log(Log.INFO, TAG, "Hooked DisplayPowerController.animateScreenStateChange ($hooked)")
            }
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "CRT hook skipped: ${err.message}")
        }
    }

    /**
     * Replace the color-fade fragment shader with our ElectronBeam port.
     * `ColorFade.prepare()` attaches its EGL context before calling
     * `loadShader()`, so compiling here is safe.
     */
    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookColorFadeShader(classLoader: ClassLoader) {
        runCatching {
            val cls = Class.forName(
                "com.android.server.display.ColorFade",
                false,
                classLoader,
            )
            val method = cls.getDeclaredMethod(
                "loadShader",
                Context::class.java,
                Integer.TYPE,
                Integer.TYPE,
            )
            method.isAccessible = true
            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val type = (chain.args.getOrNull(2) as? Int) ?: 0
                    if (enabled && type == GL_FRAGMENT_SHADER) {
                        val shader = compileCrtShader(chain.thisObject)
                        if (shader != 0) {
                            return@intercept shader
                        }
                    }
                    chain.proceed()
                }
            module.log(Log.INFO, TAG, "Hooked ColorFade.loadShader")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "shader hook skipped: ${err.message}")
        }
    }

    /**
     * Remember which animation mode `ColorFade.prepare()` was called with.
     * ElectronBeam only applies the additive white wash pass on cool-down
     * (screen off, mode 1); the warm-up (screen on, mode 0) reverse
     * animation is the pure per-channel collapse.
     */
    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookColorFadePrepare(classLoader: ClassLoader) {
        runCatching {
            val cls = Class.forName(
                "com.android.server.display.ColorFade",
                false,
                classLoader,
            )
            val method = cls.getDeclaredMethod(
                "prepare",
                Context::class.java,
                Integer.TYPE,
            )
            method.isAccessible = true
            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val mode = (chain.args.getOrNull(1) as? Int) ?: 1
                    val cf = chain.thisObject
                    if (cf != null) {
                        synchronized(fadeModes) { fadeModes[cf] = mode }
                    }
                    chain.proceed()
                }
            module.log(Log.INFO, TAG, "Hooked ColorFade.prepare")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "prepare hook skipped: ${err.message}")
        }
    }

    /**
     * Vivo's `captureScreenshotTextureAndSetViewportMod()` is a no-op, so
     * the color fade context never gets the screenshot texture. Capture the
     * display here, upload the buffer to an external OES texture, bind it
     * on unit 0 and publish the SurfaceTexture transform matrix into
     * `ColorFade.mTexMatrix` (used by the vertex shader as `tex_matrix`).
     */
    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookVivoColorFadeScreenshot(classLoader: ClassLoader) {
        runCatching {
            val cls = loadVivoColorFadeImpl(classLoader) ?: return
            val capture = cls.getDeclaredMethod("captureScreenshotTextureAndSetViewportMod")
            capture.isAccessible = true
            module.hook(capture)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (enabled) {
                        runCatching { captureScreenshotForFade(chain.thisObject) }
                            .onFailure { err ->
                                module.log(Log.WARN, TAG, "CRT capture failed: ${err.message}")
                            }
                    }
                    chain.proceed()
                }

            val drawMethod = cls.getDeclaredMethod("draw", java.lang.Float.TYPE)
            drawMethod.isAccessible = true
            module.hook(drawMethod)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val level = (chain.args.getOrNull(0) as? Float) ?: 1.0f
                    if (enabled && level <= BLACK_FRAME_LEVEL) {
                        // ElectronBeam's last frame: the collapse has finished,
                        // so present a fully opaque black frame and skip the
                        // shader draw. The ColorFade BLAST layer honours
                        // per-pixel alpha; letting the normal draw run here
                        // would expose the live desktop for the final frame.
                        runCatching {
                            GLES20.glClearColor(0.0f, 0.0f, 0.0f, 1.0f)
                            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
                        }.onFailure { err ->
                            module.log(Log.WARN, TAG, "CRT black frame failed: ${err.message}")
                        }
                        return@intercept null
                    }
                    if (enabled) {
                        runCatching { applyWashUniform(chain.thisObject) }
                            .onFailure { err ->
                                module.log(Log.WARN, TAG, "CRT wash uniform failed: ${err.message}")
                            }
                    }
                    chain.proceed()
                }

            val initParms = cls.getDeclaredMethod("initGLShadersParms", Integer.TYPE)
            initParms.isAccessible = true
            module.hook(initParms)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val res = chain.proceed()
                    if (enabled) {
                        runCatching {
                            val program = (chain.args.getOrNull(0) as? Int) ?: 0
                            if (program != 0) {
                                GLES20.glUseProgram(program)
                                val loc = GLES20.glGetUniformLocation(program, "texUnit")
                                if (loc >= 0) GLES20.glUniform1i(loc, 0)
                            }
                        }
                    }
                    res
                }

            for (name in listOf("dismissResources", "destroyScreenshotTextureMod")) {
                runCatching {
                    val m = cls.getDeclaredMethod(name)
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            runCatching { deleteFadeTexture(chain.thisObject) }
                            res
                        }
                }
            }
            module.log(Log.INFO, TAG, "Hooked VivoColorFadeImpl screenshot/draw/uniform/texture")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "VivoColorFade hook skipped: ${err.message}")
        }
    }

    private fun loadVivoColorFadeImpl(classLoader: ClassLoader): Class<*>? {
        val name = "com.android.server.display.VivoColorFadeImpl"
        val loaders = ArrayList<ClassLoader?>()
        loaders.add(classLoader)
        runCatching {
            loaders.add(Class.forName("com.android.server.display.ColorFade", false, classLoader).classLoader)
        }
        runCatching { loaders.add(ClassLoader.getSystemClassLoader()) }
        for (cl in loaders) {
            val c = runCatching { Class.forName(name, false, cl) }.getOrNull()
            if (c != null) return c
        }
        return null
    }

    private fun captureScreenshotForFade(vivo: Any) {
        val colorFade = readField(vivo, "mColorFade") ?: return
        val captureMethod = findMethod(colorFade, "captureScreen", emptyArray()) ?: run {
            module.log(Log.WARN, TAG, "ColorFade.captureScreen not found")
            return
        }
        val captured = runCatching { captureMethod.invoke(colorFade) }.getOrNull()
        if (captured == null) {
            module.log(Log.WARN, TAG, "CRT screenshot capture returned null")
            return
        }
        val buffer = runCatching {
            findMethod(captured, "getHardwareBuffer", emptyArray())?.invoke(captured)
        }.getOrNull() as? HardwareBuffer
        val colorSpace = runCatching {
            findMethod(captured, "getColorSpace", emptyArray())?.invoke(captured)
        }.getOrNull() as? ColorSpace
        if (buffer == null) {
            module.log(Log.WARN, TAG, "CRT screenshot has no HardwareBuffer")
            return
        }

        deleteFadeTexture(vivo)
        val tex = IntArray(1)
        GLES20.glGenTextures(1, tex, 0)
        val texName = tex[0]
        if (texName == 0) {
            module.log(Log.WARN, TAG, "CRT glGenTextures failed")
            return
        }
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GL_TEXTURE_EXTERNAL_OES, texName)
        GLES20.glTexParameteri(
            GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR,
        )
        GLES20.glTexParameteri(
            GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR,
        )
        GLES20.glTexParameteri(
            GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE,
        )
        GLES20.glTexParameteri(
            GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE,
        )

        val transform = FloatArray(16)
        val st = SurfaceTexture(texName)
        val surface = Surface(st)
        try {
            val attach = findClassMethod(
                surface.javaClass,
                "attachAndQueueBufferWithColorSpace",
                arrayOf(HardwareBuffer::class.java, ColorSpace::class.java),
            ) ?: throw IllegalStateException("attachAndQueueBufferWithColorSpace not found")
            attach.invoke(surface, buffer, colorSpace)
            st.updateTexImage()
            st.getTransformMatrix(transform)
        } finally {
            runCatching { surface.release() }
            runCatching { st.release() }
        }

        // Publish texture name + transform matrix into ColorFade.
        val names = findField(colorFade, "mTexNames")?.get(colorFade) as? IntArray
        if (names != null && names.isNotEmpty()) {
            names[0] = texName
        }
        val matrixField = findField(colorFade, "mTexMatrix")
        if (matrixField != null) {
            val existing = matrixField.get(colorFade) as? FloatArray
            if (existing != null && existing.size >= 16) {
                System.arraycopy(transform, 0, existing, 0, 16)
            } else {
                matrixField.set(colorFade, transform)
            }
        }
        findField(colorFade, "mTexNamesGenerated")?.let { f ->
            runCatching { f.setBoolean(colorFade, true) }
        }

        // Make sure the texture stays bound on unit 0 for our shader.
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GL_TEXTURE_EXTERNAL_OES, texName)
        synchronized(fadeTextures) { fadeTextures[vivo] = texName }
        val bw = runCatching { buffer.width }.getOrDefault(0)
        val bh = runCatching { buffer.height }.getOrDefault(0)
        module.log(Log.INFO, TAG, "CRT screenshot texture ready tex=$texName (${bw}x$bh)")
    }

    /**
     * Set the additive wash amount per frame: ElectronBeam only draws its
     * grey wash quad on cool-down (mode 1). Runs with ColorFade's EGL
     * context already current, right before Vivo's draw call.
     */
    private fun applyWashUniform(vivo: Any) {
        val colorFade = readField(vivo, "mColorFade") ?: return
        val program = readIntField(colorFade, "mProgram", 0)
        if (program == 0) return
        val mode = synchronized(fadeModes) { fadeModes[colorFade] } ?: 1
        GLES20.glUseProgram(program)
        val loc = GLES20.glGetUniformLocation(program, "uWash")
        if (loc >= 0) {
            GLES20.glUniform1f(loc, if (mode == 1) 1.0f else 0.0f)
        }
    }

    private fun deleteFadeTexture(vivo: Any) {
        val tex = synchronized(fadeTextures) { fadeTextures.remove(vivo) } ?: return
        runCatching {
            GLES20.glDeleteTextures(1, intArrayOf(tex), 0)
            GLES20.glBindTexture(GL_TEXTURE_EXTERNAL_OES, 0)
        }
    }

    private fun compileCrtShader(colorFade: Any? = null): Int {
        val fallback = resolveDisplaySize()
        val w = colorFade?.let { readIntField(it, "mDisplayWidth", 0) } ?: 0
        val h = colorFade?.let { readIntField(it, "mDisplayHeight", 0) } ?: 0
        val displayW = if (w > 0) w else fallback.first
        val displayH = if (h > 0) h else fallback.second
        val vivo = colorFade?.let { readField(it, "mVivoColorFade") }
        val rotation = vivo?.let { readIntField(it, "rot", 0) } ?: 0
        val isVivo = if (vivo != null) 1 else 0
        val template = if (crtStyle == HookPreferences.CRT_EFFECT_LINES) {
            LINES_FRAGMENT_SHADER
        } else {
            CRT_FRAGMENT_SHADER
        }
        val chroma = (crtChromaStrength.coerceIn(
            HookPreferences.CRT_CHROMA_MIN,
            HookPreferences.CRT_CHROMA_MAX,
        ) / 100.0f)
        val chromaLiteral = "%.2f".format(java.util.Locale.US, chroma)
        val src = template
            .replace("U_DISPLAY_W", "$displayW.0")
            .replace("U_DISPLAY_H", "$displayH.0")
            .replace("U_ROTATION", (rotation and 3).toString())
            .replace("U_IS_VIVO", isVivo.toString())
            .replace("U_CHROMA", chromaLiteral)
        val primary = compileShaderSource(src)
        if (primary != 0) return primary
        module.log(Log.WARN, TAG, "CRT shader failed to compile; using plain fade fallback")
        return compileShaderSource(FALLBACK_FRAGMENT_SHADER)
    }

    private fun compileShaderSource(src: String): Int {
        return try {
            val shader = GLES20.glCreateShader(GL_FRAGMENT_SHADER)
            if (shader == 0) {
                module.log(Log.WARN, TAG, "CRT glCreateShader returned 0")
                0
            } else {
                GLES20.glShaderSource(shader, src)
                GLES20.glCompileShader(shader)
                val status = IntArray(1)
                GLES20.glGetShaderiv(shader, GL_COMPILE_STATUS, status, 0)
                if (status[0] == GLES20.GL_TRUE) {
                    shader
                } else {
                    module.log(
                        Log.WARN, TAG,
                        "CRT shader compile failed: ${GLES20.glGetShaderInfoLog(shader)}",
                    )
                    GLES20.glDeleteShader(shader)
                    0
                }
            }
        } catch (err: Throwable) {
            module.log(Log.WARN, TAG, "CRT shader compile exception: ${err.message}")
            0
        }
    }

    /**
     * Vivo's `handleSettingsChange` resets the off-animator duration and
     * forces a linear interpolator. Restore Evolution X's timing: the stock
     * `ObjectAnimator.ofFloat(..., 1.0f, 0.0f)` with a 400 ms base duration
     * and the default AccelerateDecelerateInterpolator, and scale the
     * screen-off and screen-on durations by their user-selected speeds.
     */
    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookAnimationDuration(classLoader: ClassLoader) {
        runCatching {
            val cls = Class.forName(
                "com.android.server.display.VivoDisplayPowerControllerImpl",
                false,
                classLoader,
            )
            val method = cls.getDeclaredMethod(
                "handleSettingsChange",
                java.lang.Boolean.TYPE,
            )
            method.isAccessible = true
            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    chain.proceed()
                    if (enabled) {
                        val dpc = readField(chain.thisObject, "mDisplayPowerController")
                        if (dpc != null && readIntField(dpc, "mDisplayId", -1) == 0) {
                            runCatching {
                                val off = readField(dpc, "mColorFadeOffAnimator")
                                    as? android.animation.ValueAnimator
                                if (off != null && !off.isStarted) {
                                    off.duration = scaledDuration(
                                        CRT_OFF_DURATION_MS,
                                        crtSpeedOffPercent,
                                    )
                                    // Evolution X's ObjectAnimator keeps the
                                    // default AccelerateDecelerateInterpolator.
                                    off.interpolator =
                                        android.view.animation.AccelerateDecelerateInterpolator()
                                }
                                val on = readField(dpc, "mColorFadeOnAnimator")
                                    as? android.animation.ValueAnimator
                                if (on != null && !on.isStarted) {
                                    on.duration = scaledDuration(
                                        CRT_ON_DURATION_MS,
                                        crtSpeedOnPercent,
                                    )
                                }
                            }
                        }
                    }
                    null
                }
            module.log(Log.INFO, TAG, "Hooked Vivo handleSettingsChange duration")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "duration hook skipped: ${err.message}")
        }
    }

    private fun scaledDuration(baseMs: Long, speedPercent: Int): Long {
        val speed = speedPercent.coerceIn(
            HookPreferences.CRT_SPEED_MIN,
            HookPreferences.CRT_SPEED_MAX,
        )
        return ((baseMs * 100L) / speed).coerceAtLeast(40L)
    }

    /**
     * `DisplayPowerController` only starts the fade-off animator when
     * `PowerManagerInternal.getSleepReason()` is one of {0,2,4,102}.
     * A power-button press reports 1, so the animator never runs even
     * though style 4002 is selected. Returning 0 while
     * [spoofSleepReason] is set (only inside our intercepted call on
     * the display thread) makes stock take its normal animator branch.
     */
    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookSleepReason(classLoader: ClassLoader) {
        runCatching {
            val cls = Class.forName(
                "com.android.server.power.PowerManagerService\$LocalService",
                false,
                classLoader,
            )
            val method = cls.getDeclaredMethod("getSleepReason")
            method.isAccessible = true
            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (spoofSleepReason.get() == true) 0 else chain.proceed()
                }
            module.log(Log.INFO, TAG, "Hooked PowerManagerService.getSleepReason")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "sleep-reason hook skipped: ${err.message}")
        }
    }

    /**
     * Force the CRT style before stock runs. Stock itself prepares the
     * color fade and starts the animator once the sleep reason check
     * is bypassed; doing that here as well would double-prepare or
     * skip setting `mPendingScreenOff`, which is what caused the
     * animator restart loop (flicker).
     */
    private fun forceCrtStyle(dpc: Any) {
        runCatching {
            val ctx = readField(dpc, "mContext") as? Context ?: return
            appCtx = ctx
            val current = runCatching {
                Settings.System.getInt(
                    ctx.contentResolver,
                    SETTING_COLOR_FADE_STYLE,
                    -1,
                )
            }.getOrDefault(-1)
            if (current != CRT_STYLE_VERTICAL) {
                runCatching {
                    Settings.System.putInt(
                        ctx.contentResolver,
                        SETTING_COLOR_FADE_STYLE,
                        CRT_STYLE_VERTICAL,
                    )
                }
            }
            val vivo = readField(dpc, "mVivoDisplayPowerController")
            if (vivo != null) {
                invoke(
                    vivo, "handleSettingsChange",
                    arrayOf(java.lang.Boolean.TYPE), true,
                )
            }
        }
    }

    // ---------------- reflection helpers ----------------

    private fun findField(any: Any, name: String): Field? {
        var cls: Class<*>? = any.javaClass
        while (cls != null) {
            try {
                val f = cls.getDeclaredField(name)
                f.isAccessible = true
                return f
            } catch (_: NoSuchFieldException) {
                cls = cls.superclass
            }
        }
        return null
    }

    private fun readField(any: Any, name: String): Any? {
        val f = findField(any, name) ?: return null
        return runCatching { f.get(any) }.getOrNull()
    }

    private fun readIntField(any: Any, name: String, default: Int): Int {
        val f = findField(any, name) ?: return default
        return runCatching { f.getInt(any) }.getOrDefault(default)
    }

    private fun readBoolField(any: Any, name: String, default: Boolean): Boolean {
        val f = findField(any, name) ?: return default
        return runCatching { f.getBoolean(any) }.getOrDefault(default)
    }

    private fun findClassMethod(
        cls: Class<*>,
        name: String,
        paramTypes: Array<Class<*>>,
    ): Method? {
        var c: Class<*>? = cls
        while (c != null) {
            try {
                val m = c.getDeclaredMethod(name, *paramTypes)
                m.isAccessible = true
                return m
            } catch (_: NoSuchMethodException) {
                c = c.superclass
            }
        }
        return null
    }

    private fun findMethod(any: Any, name: String, paramTypes: Array<Class<*>>): Method? =
        findClassMethod(any.javaClass, name, paramTypes)

    private fun invoke(any: Any, name: String, paramTypes: Array<Class<*>>, vararg args: Any?) {
        val m = findMethod(any, name, paramTypes) ?: return
        runCatching { m.invoke(any, *args) }
    }

    private fun resolveDisplaySize(): Pair<Int, Int> {
        val ctx = appCtx ?: return displaySize
        return try {
            val metrics = ctx.resources.displayMetrics
            Pair(metrics.widthPixels, metrics.heightPixels)
        } catch (_: Exception) {
            displaySize
        }
    }

    companion object {
        private const val TAG = "OriginHooks/CrtScreenOff"
        // Display.STATE_OFF
        private const val DISPLAY_STATE_OFF = 1
        // VivoDisplayPowerControllerImpl styles
        private const val CRT_STYLE_VERTICAL = 4002
        private const val BLACK_FRAME_LEVEL = 0.02f
        private const val SETTING_COLOR_FADE_STYLE = "global_animation_color_fade_style"
        private const val GL_FRAGMENT_SHADER = 35632 // GLES20.GL_FRAGMENT_SHADER
        private const val GL_COMPILE_STATUS = 35713
        private const val GL_TEXTURE_EXTERNAL_OES = 36197
        private const val CRT_OFF_DURATION_MS = 400L
        private const val CRT_ON_DURATION_MS = 500L

        /** Fallback display size in pixels when ColorFade fields are unreadable. */
        @Volatile
        var displaySize: Pair<Int, Int> = Pair(1440, 3168)

        /**
         * GLSL ES 1.00 port of AOSP/Evolution X `ElectronBeam` mode 1.
         *
         * Placeholders substituted at compile time:
         *  U_DISPLAY_W / U_DISPLAY_H - framebuffer size in pixels
         *  U_ROTATION                - display rotation used for the
         *                              texcoord corner assignment and the
         *                              landscape geometry swap
         *  U_IS_VIVO                 - 1 when driven by Vivo's
         *                              `progress` uniform, 0 for AOSP's
         *                              `opacity` uniform
         *
         * `uWash` (0 or 1) is set per draw from ColorFade.prepare()'s mode:
         * only cool-down (mode 1, screen off) gets ElectronBeam's additive
         * grey wash pass.
         *
         * `gl_FragCoord` gives the pixel in the ColorFade framebuffer
         * (natural display orientation, origin bottom-left). The
         * screenshot is bound as a GL_TEXTURE_EXTERNAL_OES on unit 0.
         * Sampling a source point `src` in normalised display coordinates
         * applies the same raw-UV rotation as
         * `ColorFade.setScreenshotTextureAndSetViewport()` and then the
         * SurfaceTexture transform matrix stored in `tex_matrix`.
         */
        private const val CRT_FRAGMENT_SHADER = """
#extension GL_OES_EGL_image_external : require
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif

uniform samplerExternalOES texUnit;
uniform mat4 tex_matrix;
uniform float progress;
uniform float opacity;
uniform float uWash;

const vec2 uRes = vec2(U_DISPLAY_W, U_DISPLAY_H);
const int uRot = U_ROTATION;
const int uIsVivo = U_IS_VIVO;

float sigmoid(float x, float k) {
    return 1.0 / (1.0 + exp(-x * k));
}

float scurve(float x, float k) {
    return ((sigmoid(x - 0.5, k) - 0.5) /
            (sigmoid(0.5, k) - 0.5)) * 0.5 + 0.5;
}

vec2 rawUV(vec2 p) {
    if (uRot == 1) return vec2(1.0 - p.y, p.x);
    if (uRot == 2) return vec2(1.0 - p.x, 1.0 - p.y);
    if (uRot == 3) return vec2(p.y, 1.0 - p.x);
    return p;
}

vec3 beamSample(vec2 src) {
    vec2 r = rawUV(clamp(src, 0.0, 1.0));
    vec4 t = tex_matrix * vec4(r.x, r.y, 1.0, 1.0);
    return texture2D(texUnit, t.st / t.q).rgb;
}

vec2 quadPoint(vec2 p, float q) {
    return vec2(
        (p.x + q * 0.5) / (1.0 + q),
        (p.y - q * 0.5) / max(1.0 - q, 1e-5)
    );
}

void main() {
    vec2 frag = gl_FragCoord.xy;
    vec2 p = frag / uRes;
    float f = progress;
    if (uIsVivo == 0) {
        f = 1.0 - sqrt(max(1.0 - opacity, 0.0));
    }
    f = clamp(f, 0.0, 1.0);

    // Vivo's ColorFade layer is a translucent BLAST buffer; the renderer
    // blends it over the live desktop per-pixel. Output alpha 1.0 for
    // every pixel so that outside the collapsing geometry the frame is
    // opaque black instead of a half-transparent window on the desktop.
    if (f >= 0.5) {
        // Phase 1 - ElectronBeam.drawVStretch(): the screenshot quad is
        // compressed along Y and magnified along X (setVStretchQuad);
        // quadPoint() applies that same geometry to the sampled UVs in
        // reverse. R/G/B passes use slightly different shrink curves
        // (chromatic aberration) and are accumulated additively; the
        // final grey pass (value qG, quad qB) is the white glow of the
        // collapsing strip and is only drawn on cool-down (screen off).
        // The collapse/line runs along the effect Y axis and stretches
        // along effect X. In landscape (odd rotation) the natural
        // framebuffer axes are swapped so the scanlines start from the
        // physical side edges (left/right in landscape) and contract to
        // the centre, matching the portrait look.
        bool land = (uRot == 1 || uRot == 3);
        vec2 pa = land ? vec2(p.y, p.x) : p;
        // U_CHROMA (0..2) scales RGB split: 1.0 = original, 2.0 = double,
        // 0.0 = none.
        float s = clamp(2.0 - 2.0 * f, 0.0, 1.0);
        float qG = scurve(s, 8.0);
        float chroma = clamp(U_CHROMA, 0.0, 2.0);
        float qR = clamp(qG + chroma * (scurve(s, 7.5) - qG), 0.0, 1.0);
        float qB = clamp(qG + chroma * (scurve(s, 8.5) - qG), 0.0, 1.0);
        float dy = abs(pa.y - 0.5);
        float inR = 1.0 - step(0.5 * (1.0 - qR), dy);
        float inG = 1.0 - step(0.5 * (1.0 - qG), dy);
        float inB = 1.0 - step(0.5 * (1.0 - qB), dy);
        vec2 sR = quadPoint(pa, qR);
        vec2 sG = quadPoint(pa, qG);
        vec2 sB = quadPoint(pa, qB);
        if (land) {
            sR = vec2(sR.y, sR.x);
            sG = vec2(sG.y, sG.x);
            sB = vec2(sB.y, sB.x);
        }
        vec3 cR = beamSample(sR);
        vec3 cG = beamSample(sG);
        vec3 cB = beamSample(sB);
        float wash = uWash * qG;
        float r = inR * cR.r + inB * wash;
        float g = inG * cG.g + inB * wash;
        float b = inB * (cB.b + wash);
        gl_FragColor = vec4(clamp(vec3(r, g, b), 0.0, 1.0), 1.0);
    } else {
        // Phase 2 - ElectronBeam.drawHStretch(): 1-pixel-high bright
        // horizontal line that contracts along X toward the centre and
        // dims. Everything outside the line is opaque black.
        bool land = (uRot == 1 || uRot == 3);
        vec2 eRes = land ? vec2(uRes.y, uRes.x) : uRes;
        vec2 eFrag = land ? vec2(frag.y, frag.x) : frag;
        float s = clamp(1.0 - 2.0 * f, 0.0, 1.0);
        float q = scurve(s, 8.0);
        float rowY = floor(0.5 * eRes.y) + 0.5;
        float inRow = 1.0 - step(0.5, abs(eFrag.y - rowY));
        float inCol = 1.0 - step(1.0 - q, abs(eFrag.x / eRes.x - 0.5));
        float inside = inRow * inCol;
        float c = 1.0 - 0.75 * q;
        gl_FragColor = vec4(vec3(c * inside), 1.0);
    }
}
        """.trimIndent()

        /**
         * Previous CRT style: a procedural collapsing band that brightens
         * to two white lines and then closes into a single line at the
         * centre. Opaque black everywhere else (alpha 1.0) and opaque
         * black on the final frame, matching the Electron Beam path's
         * handling of Vivo's translucent ColorFade BLAST layer.
         */
        private const val LINES_FRAGMENT_SHADER = """
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
uniform float opacity;
uniform float level;
uniform float progress;
varying vec2 UV;

float sigmoid(float x, float k) {
    return 1.0 / (1.0 + exp(-x * k));
}
float scurve(float x, float k) {
    return ((sigmoid(x - 0.5, k) - 0.5) /
            (sigmoid(0.5, k) - 0.5)) * 0.5 + 0.5;
}

void main() {
    float o = max(opacity, max(level, progress));
    float p = clamp(1.0 - o, 0.0, 1.0);
    float pa = clamp(p / 0.5, 0.0, 1.0);
    float pb = clamp((p - 0.5) / 0.5, 0.0, 1.0);
    // UV is already in display orientation (rotated by the vertex
    // stage), so the same screen-space collapse works in both portrait
    // and landscape: the band/line starts from the side edges and
    // contracts to the centre.
    float h = mix(0.5, 0.0025, scurve(pa, 7.5));
    float w = mix(0.5, 0.0005, scurve(pb, 8.0));
    float dy = abs(UV.y - 0.5);
    float dx = abs(UV.x - 0.5);
    float inY = 1.0 - smoothstep(h, h + 0.002, dy);
    float inX = 1.0 - smoothstep(w, w + 0.003, dx);
    float second = step(0.5, p);
    float through = mix(1.0, inX, second);
    // The picture washes out to white early in the collapse, then the
    // remaining line dims as it contracts horizontally.
    float gainA = min(0.95, pa * 2.2);
    float gainB = 1.0 - 0.75 * scurve(pb, 8.0);
    float gain = mix(gainA, gainB, second);
    float line = inY * through * gain;
    float rgb = clamp(line, 0.0, 1.0);
    if (p >= 0.995) {
        rgb = 0.0;
    }
    gl_FragColor = vec4(vec3(rgb), 1.0);
}
        """.trimIndent()

        /**
         * Last-resort shader if the CRT shader fails to compile: solid
         * opaque black so the transition still hides the desktop instead
         * of snapping to stock or exposing translucent frames.
         */
        private const val FALLBACK_FRAGMENT_SHADER = """
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
uniform float progress;
void main() {
    gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
}
        """.trimIndent()
    }
}
