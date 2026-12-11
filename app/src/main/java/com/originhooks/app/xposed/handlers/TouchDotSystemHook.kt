package com.originhooks.app.xposed.handlers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.util.Base64
import android.util.Log
import android.util.SparseArray
import android.view.PointerIcon
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.touchdot.TouchDotConfig
import com.originhooks.app.touchdot.TouchDotGifDecoder
import com.originhooks.app.touchdot.TouchDotRenderer
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.io.ByteArrayOutputStream
import java.io.FileInputStream
import kotlin.math.abs

/**
 * Feature #2: System-level custom touch pointer (TouchDot) using Modern libxposed API 101.
 * Reads settings from RemotePreferences and raw PNG/GIF media via openRemoteFile() with
 * automatic live reload on preference change (no reboot needed).
 */
class TouchDotSystemHook(
    private val module: XposedModule,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(
        FeatureRegistry.FEATURE_TOUCHDOT_CUSTOM_POINTER,
    )

    @Volatile private var inputManagerService: Any? = null
    @Volatile private var pointerIconCache: Any? = null
    @Volatile private var systemContext: Context? = null
    @Volatile private var receiverRegistered = false
    @Volatile private var reloadReceiver: BroadcastReceiver? = null

    private val cacheLock = Any()
    @Volatile private var cachedKey = ""
    @Volatile private var cachedIcons: Array<PointerIcon>? = null
    @Volatile private var gifFrameIdx = 0
    @Volatile private var gifDelayMs = TouchDotConfig.DEFAULT_GIF_DELAY_MS
    @Volatile private var gifTickerActive = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private val reloadRunnable = Runnable { performLiveReload() }
    private val gifTickRunnable = object : Runnable {
        override fun run() {
            val icons = cachedIcons
            if (!gifTickerActive || icons == null || icons.size <= 1) {
                gifTickerActive = false
                return
            }
            val interactiveAndShown = runCatching {
                val ctx = systemContext ?: return@runCatching false
                val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
                val interactive = pm == null || pm.isInteractive
                interactive && Settings.System.getInt(ctx.contentResolver, "show_touches", 0) == 1
            }.getOrDefault(false)

            if (interactiveAndShown) {
                gifFrameIdx = (gifFrameIdx + 1) % icons.size
                clearCacheAndReloadPointerIconsOnly()
                mainHandler.postDelayed(this, gifDelayMs.coerceIn(70, 500).toLong())
            } else {
                mainHandler.postDelayed(this, 1500L)
            }
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null || key == enabledKey || key.startsWith("td_")) {
            module.log(Log.INFO, TAG, "RemotePrefs changed ($key) -> live reload")
            scheduleLiveReload()
        }
    }

    fun install(classLoader: ClassLoader) {
        hookPointerIconCache(classLoader)
        hookInputManagerService(classLoader)
        hookPointerIconFallback(classLoader)
    }

    fun exportState(out: MutableMap<String, Any>) {
        inputManagerService?.let { out["td_ims"] = it }
        pointerIconCache?.let { out["td_pic"] = it }
        systemContext?.let { out["td_ctx"] = it }
    }

    fun restoreState(saved: Map<*, *>) {
        inputManagerService = saved["td_ims"]
        pointerIconCache = saved["td_pic"]
        systemContext = saved["td_ctx"] as? Context
        registerReloadReceiver()
        scheduleLiveReload()
    }

    fun cleanupForHotReload() {
        stopGifTicker()
        mainHandler.removeCallbacks(reloadRunnable)
        mainHandler.removeCallbacks(gifTickRunnable)
        val rx = reloadReceiver
        val ctx = systemContext
        reloadReceiver = null
        receiverRegistered = false
        if (rx != null && ctx != null) {
            runCatching { ctx.unregisterReceiver(rx) }
        }
    }

    private fun hookPointerIconCache(cl: ClassLoader) {
        runCatching {
            val cls = Class.forName("com.android.server.input.PointerIconCache", false, cl)
            for (ctor in cls.declaredConstructors) {
                module.hook(ctor)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        pointerIconCache = chain.thisObject
                        captureContextFrom(pointerIconCache)
                        res
                    }
            }
            runCatching {
                module.hook(cls.getDeclaredMethod("systemRunning"))
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        pointerIconCache = chain.thisObject
                        captureContextFrom(pointerIconCache)
                        chain.proceed()
                    }
            }
            module.hook(
                cls.getDeclaredMethod(
                    "getLoadedPointerIcon",
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                ),
            ).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    pointerIconCache = chain.thisObject
                    val displayId = chain.getArg(0) as Int
                    val type = chain.getArg(1) as Int
                    if (isSpotType(type)) {
                        val icon = buildCustomPointerIcon(resolveDisplayContext(pointerIconCache, displayId), type)
                        if (icon != null) return@intercept icon
                    }
                    chain.proceed()
                }
            module.log(Log.INFO, TAG, "Hooked PointerIconCache")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "PointerIconCache hook skipped", err)
        }
    }

    private fun hookInputManagerService(cl: ClassLoader) {
        runCatching {
            val cls = Class.forName("com.android.server.input.InputManagerService", false, cl)
            for (method in cls.declaredMethods) {
                if (method.name == "systemRunning") {
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            inputManagerService = chain.thisObject
                            val res = chain.proceed()
                            captureContextFrom(inputManagerService)
                            registerReloadReceiver()
                            res
                        }
                } else if (
                    method.name == "getLoadedPointerIcon" &&
                    method.parameterCount == 2 &&
                    method.parameterTypes[0] == Int::class.javaPrimitiveType &&
                    method.parameterTypes[1] == Int::class.javaPrimitiveType
                ) {
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            inputManagerService = chain.thisObject
                            val displayId = chain.getArg(0) as Int
                            val type = chain.getArg(1) as Int
                            if (isSpotType(type)) {
                                var ctx = resolveDisplayContext(pointerIconCache, displayId)
                                if (ctx == null) {
                                    captureContextFrom(inputManagerService)
                                    ctx = systemContext
                                }
                                val icon = buildCustomPointerIcon(ctx, type)
                                if (icon != null) return@intercept icon
                            }
                            chain.proceed()
                        }
                }
            }
            module.log(Log.INFO, TAG, "Hooked InputManagerService")
        }.onFailure { err ->
            module.log(Log.ERROR, TAG, "Failed to hook InputManagerService", err)
        }
    }

    private fun hookPointerIconFallback(cl: ClassLoader) {
        runCatching {
            val cls = Class.forName("android.view.PointerIcon", false, cl)
            for (method in cls.declaredMethods) {
                if (method.name == "getLoadedSystemIcon" || method.name == "getSystemIcon") {
                    val types = method.parameterTypes
                    if (types.size >= 2 && Context::class.java.isAssignableFrom(types[0]) && types[1] == Int::class.javaPrimitiveType) {
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val ctx = chain.getArg(0) as? Context
                                val type = chain.getArg(1) as Int
                                if (isSpotType(type)) {
                                    val icon = buildCustomPointerIcon(ctx, type)
                                    if (icon != null) return@intercept icon
                                }
                                chain.proceed()
                            }
                    }
                }
            }
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Failed to hook PointerIcon fallback", err)
        }
    }

    private fun isSpotType(type: Int): Boolean =
        type == TYPE_SPOT_TOUCH || type == TYPE_SPOT_HOVER || type == TYPE_SPOT_ANCHOR

    private fun shouldReplaceType(type: Int, replaceAll: Boolean): Boolean =
        type == TYPE_SPOT_TOUCH || ((type == TYPE_SPOT_HOVER || type == TYPE_SPOT_ANCHOR) && replaceAll)

    private fun loadMediaBytes(prefs: SharedPreferences, config: TouchDotConfig): ByteArray? {
        if (config.isCustomMedia) {
            // 1. Primary: libxposed openRemoteFile (works cleanly across SELinux up to 8 MB)
            runCatching {
                module.openRemoteFile(TouchDotConfig.MEDIA_FILE_NAME).use { pfd ->
                    FileInputStream(pfd.fileDescriptor).use { input ->
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(16384)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                            if (out.size() > TouchDotConfig.MAX_MEDIA_BYTES) break
                        }
                        if (out.size() > 0) return out.toByteArray()
                    }
                }
            }.onFailure { err ->
                module.log(Log.WARN, TAG, "openRemoteFile fallback to base64: ${err.message}")
            }

            // 2. Fallback: base64 stored in RemotePreferences
            val b64 = prefs.getString(TouchDotConfig.KEY_MEDIA_BASE64, "") ?: ""
            if (b64.isNotEmpty()) {
                runCatching { return Base64.decode(b64, Base64.DEFAULT) }
            }
        }

        val preset = TouchDotRenderer.createPresetBitmap(config.presetId, 192, config.dotColor)
            ?: TouchDotRenderer.createPresetBitmap(TouchDotConfig.PRESET_NEON, 192, config.dotColor)
            ?: return null
        val png = TouchDotRenderer.encodePng(preset)
        preset.recycle()
        return png
    }

    private fun createCleanPointerIcon(bitmap: Bitmap): PointerIcon {
        val icon = PointerIcon.create(bitmap, bitmap.width / 2f, bitmap.height / 2f)
        runCatching {
            val m = PointerIcon::class.java.getDeclaredMethod("setDrawNativeDropShadow", Boolean::class.javaPrimitiveType)
            m.isAccessible = true
            m.invoke(icon, false)
        }
        return icon
    }

    private fun buildCustomPointerIcon(context: Context?, type: Int): PointerIcon? {
        return runCatching {
            val prefs = prefsProvider() ?: return null
            if (!prefs.getBoolean(enabledKey, false)) {
                stopGifTicker()
                return null
            }
            val config = TouchDotConfig(
                presetId = prefs.getInt(TouchDotConfig.KEY_PRESET_ID, TouchDotConfig.PRESET_NEON),
                sizeDp = prefs.getInt(TouchDotConfig.KEY_SIZE_DP, TouchDotConfig.DEFAULT_SIZE_DP),
                alpha = prefs.getInt(TouchDotConfig.KEY_ALPHA, TouchDotConfig.DEFAULT_ALPHA),
                circleCrop = prefs.getBoolean(TouchDotConfig.KEY_CIRCLE_CROP, false),
                replaceAllSpots = prefs.getBoolean(TouchDotConfig.KEY_REPLACE_ALL, true),
                tintEnabled = prefs.getBoolean(TouchDotConfig.KEY_TINT_ENABLED, false),
                dotColor = prefs.getInt(TouchDotConfig.KEY_DOT_COLOR, TouchDotConfig.DEFAULT_DOT_COLOR),
                cropScale = prefs.getFloat(TouchDotConfig.KEY_CROP_SCALE, 1.0f),
                cropOffsetX = prefs.getFloat(TouchDotConfig.KEY_CROP_OFFSET_X, 0.0f),
                cropOffsetY = prefs.getFloat(TouchDotConfig.KEY_CROP_OFFSET_Y, 0.0f),
                removeBg = prefs.getBoolean(TouchDotConfig.KEY_REMOVE_BG, false),
                bgTolerance = prefs.getInt(TouchDotConfig.KEY_BG_TOLERANCE, TouchDotConfig.DEFAULT_BG_TOLERANCE),
                bgExtraSeeds = prefs.getString(TouchDotConfig.KEY_BG_EXTRA_SEEDS, "") ?: "",
                isGif = prefs.getBoolean(TouchDotConfig.KEY_IS_GIF, false),
                gifDelayMs = prefs.getInt(TouchDotConfig.KEY_GIF_DELAY_MS, TouchDotConfig.DEFAULT_GIF_DELAY_MS),
                updateToken = prefs.getLong(TouchDotConfig.KEY_UPDATE_TOKEN, 0L),
            )
            if (!shouldReplaceType(type, config.replaceAllSpots)) return null

            val density = context?.resources?.displayMetrics?.density
                ?: systemContext?.resources?.displayMetrics?.density
                ?: 3.0f
            val targetPx = (config.sizeDp * density).toInt().coerceAtLeast(16)
            val cacheKey = buildString {
                append(config.updateToken).append('_')
                append(config.presetId).append('_')
                append(targetPx).append('_')
                append(config.alpha).append('_')
                append(config.circleCrop).append('_')
                append(config.tintEnabled).append('_')
                append(config.dotColor).append('_')
                append((config.cropScale * 100f).toInt()).append('_')
                append((config.cropOffsetX * 100f).toInt()).append('_')
                append((config.cropOffsetY * 100f).toInt()).append('_')
                append(config.removeBg).append('_')
                append(config.bgTolerance).append('_')
                append(config.bgExtraSeeds.hashCode()).append('_')
                append(config.gifDelayMs)
            }

            var icons = cachedIcons
            if (icons == null || cacheKey != cachedKey) {
                synchronized(cacheLock) {
                    icons = cachedIcons
                    if (icons == null || cacheKey != cachedKey) {
                        val bytes = loadMediaBytes(prefs, config)
                        if (bytes == null || bytes.isEmpty()) {
                            stopGifTicker()
                            return null
                        }
                        if (TouchDotGifDecoder.isGifBytes(bytes)) {
                            val decoded = TouchDotGifDecoder.decode(bytes, TouchDotConfig.MAX_GIF_FRAMES)
                            if (decoded == null || decoded.frames.isEmpty()) {
                                stopGifTicker()
                                return null
                            }
                            val renderedBitmaps = ArrayList<Bitmap>(decoded.frames.size)
                            val builtIcons = ArrayList<PointerIcon>(decoded.frames.size)
                            for (frame in decoded.frames) {
                                val processed = TouchDotRenderer.applyEffects(frame, targetPx, config)
                                if (processed !== frame && !frame.isRecycled) frame.recycle()
                                if (processed != null) {
                                    renderedBitmaps.add(processed)
                                    builtIcons.add(createCleanPointerIcon(processed))
                                }
                            }
                            if (builtIcons.isEmpty()) {
                                stopGifTicker()
                                return null
                            }
                            val iconArr = builtIcons.toTypedArray()
                            if (renderedBitmaps.size > 1) {
                                runCatching {
                                    val extraFrames = renderedBitmaps.subList(1, renderedBitmaps.size).toTypedArray()
                                    PointerIcon::class.java.getDeclaredField("mBitmapFrames").apply {
                                        isAccessible = true
                                        set(iconArr[0], extraFrames)
                                    }
                                    PointerIcon::class.java.getDeclaredField("mDurationPerFrame").apply {
                                        isAccessible = true
                                        setInt(iconArr[0], config.gifDelayMs.coerceAtLeast(50))
                                    }
                                }
                            }
                            gifDelayMs = config.gifDelayMs.coerceAtLeast(70)
                            gifFrameIdx = 0
                            cachedIcons = iconArr
                            cachedKey = cacheKey
                            if (iconArr.size > 1) startGifTicker() else stopGifTicker()
                            icons = iconArr
                        } else {
                            val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: run {
                                stopGifTicker()
                                return null
                            }
                            val processed = TouchDotRenderer.applyEffects(raw, targetPx, config)
                            if (processed !== raw && !raw.isRecycled) raw.recycle()
                            if (processed == null) return null
                            val iconArr = arrayOf(createCleanPointerIcon(processed))
                            cachedIcons = iconArr
                            cachedKey = cacheKey
                            stopGifTicker()
                            icons = iconArr
                        }
                    }
                }
            }

            val finalIcons = icons ?: return null
            if (finalIcons.isEmpty()) return null
            finalIcons[if (finalIcons.size == 1) 0 else abs(gifFrameIdx) % finalIcons.size]
        }.onFailure { err ->
            module.log(Log.ERROR, TAG, "buildCustomPointerIcon failed", err)
        }.getOrNull()
    }

    private fun startGifTicker() {
        gifTickerActive = true
        mainHandler.removeCallbacks(gifTickRunnable)
        mainHandler.postDelayed(gifTickRunnable, gifDelayMs.coerceAtLeast(70).toLong())
    }

    private fun stopGifTicker() {
        gifTickerActive = false
        mainHandler.removeCallbacks(gifTickRunnable)
    }

    private fun captureContextFrom(obj: Any?) {
        if (obj == null || systemContext != null) return
        runCatching {
            val f = obj.javaClass.getDeclaredField("mContext")
            f.isAccessible = true
            val v = f.get(obj)
            if (v is Context) systemContext = v
        }
    }

    private fun resolveDisplayContext(cacheObj: Any?, displayId: Int): Context? {
        if (cacheObj != null) {
            runCatching {
                val f = cacheObj.javaClass.getDeclaredField("mDisplayContexts")
                f.isAccessible = true
                val arr = f.get(cacheObj) as? SparseArray<*>
                val c = arr?.get(displayId)
                if (c is Context) return c
            }
            captureContextFrom(cacheObj)
        }
        return systemContext
    }

    private fun registerReloadReceiver() {
        if (receiverRegistered) return
        val ctx = systemContext ?: return
        receiverRegistered = true
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == Intent.ACTION_SCREEN_ON) {
                    if (gifTickerActive) {
                        mainHandler.removeCallbacks(gifTickRunnable)
                        mainHandler.postDelayed(gifTickRunnable, 120L)
                    }
                } else {
                    module.log(Log.INFO, TAG, "Received ACTION_RELOAD_TOUCHDOT broadcast")
                    scheduleLiveReload()
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(ACTION_RELOAD_TOUCHDOT)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                ctx.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                ctx.registerReceiver(receiver, filter)
            }
            reloadReceiver = receiver
        }.onFailure { err ->
            receiverRegistered = false
            reloadReceiver = null
            module.log(Log.WARN, TAG, "Failed to register reload receiver", err)
        }
    }

    private fun scheduleLiveReload() {
        synchronized(cacheLock) {
            cachedKey = ""
            cachedIcons = null
        }
        stopGifTicker()
        mainHandler.removeCallbacks(reloadRunnable)
        mainHandler.postDelayed(reloadRunnable, 60L)
    }

    private fun resolveNativeService(): Any? {
        pointerIconCache?.let { cache ->
            runCatching {
                val f = cache.javaClass.getDeclaredField("mNative")
                f.isAccessible = true
                f.get(cache)?.let { return it }
            }
        }
        inputManagerService?.let { ims ->
            runCatching {
                val f = ims.javaClass.getDeclaredField("mNative")
                f.isAccessible = true
                f.get(ims)?.let { return it }
            }
        }
        return null
    }

    private fun clearCacheAndReloadPointerIconsOnly() {
        runCatching {
            pointerIconCache?.let { cache ->
                val f = cache.javaClass.getDeclaredField("mLoadedPointerIconsByDisplayAndType")
                f.isAccessible = true
                val map = f.get(cache) as? SparseArray<*>
                if (map != null) {
                    synchronized(map) { map.clear() }
                }
            }
            val nativeSvc = resolveNativeService() ?: return
            nativeSvc.javaClass.getMethod("reloadPointerIcons").invoke(nativeSvc)
        }
    }

    private fun performLiveReload() {
        runCatching {
            clearCacheAndReloadPointerIconsOnly()
            val nativeSvc = resolveNativeService() ?: return
            val ctx = systemContext ?: return
            if (Settings.System.getInt(ctx.contentResolver, "show_touches", 0) == 1) {
                val setShowTouches = nativeSvc.javaClass.getMethod("setShowTouches", Boolean::class.javaPrimitiveType)
                setShowTouches.invoke(nativeSvc, false)
                mainHandler.postDelayed({
                    runCatching { setShowTouches.invoke(nativeSvc, true) }
                }, 60L)
            }
        }.onFailure { err ->
            module.log(Log.ERROR, TAG, "performLiveReload error", err)
        }
    }

    companion object {
        private const val TAG = "OriginHooks/TouchDot"
        const val ACTION_RELOAD_TOUCHDOT = "com.originhooks.app.ACTION_RELOAD_TOUCHDOT"
        private const val TYPE_SPOT_HOVER = 2000
        private const val TYPE_SPOT_TOUCH = 2001
        private const val TYPE_SPOT_ANCHOR = 2002
    }
}
