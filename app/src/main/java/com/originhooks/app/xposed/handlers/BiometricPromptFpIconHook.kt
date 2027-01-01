package com.originhooks.app.xposed.handlers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.ImageView
import android.widget.RelativeLayout
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.fingerprinticon.FingerprintIconConfig
import com.originhooks.app.fingerprinticon.FingerprintIconRenderer
import com.originhooks.app.fingerprinticon.FingerprintIconStorage
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.io.ByteArrayOutputStream
import java.io.FileInputStream
import java.lang.reflect.Field
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

/**
 * Replaces the in-app BiometricPrompt & Vivo global security fingerprint icon inside
 * com.android.systemui (BaseFpAnimActionView -> OpticalFpActionView / LargeAreaFpActionView /
 * LargeAreaDoubleFpActionView) using the user's Custom Fingerprint Icon configuration.
 *
 * Compatible with OriginOS 5 (com.android.keyguard.vivo.global.bio.widget.fp.BaseFpAnimActionView),
 * OriginOS 6 & 7 (com.android.keyguard.vivo.bouncer.global.bio.widget.fp.BaseFpAnimActionView),
 * plus dynamic package discovery via VivoGlobalAuthFpView.
 */
class BiometricPromptFpIconHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(
        FeatureRegistry.FEATURE_CUSTOM_FINGERPRINT_ICON,
    )
    private val mainHandler = Handler(Looper.getMainLooper())
    private val workerExecutor: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "OriginHooks-BpFpIcon").apply { isDaemon = true }
    }

    @Volatile
    private var cleanedUp = false

    @Volatile
    private var appContext: Context? = null

    private val receiverLock = Any()
    private var reloadReceiver: BroadcastReceiver? = null

    private val cacheLock = Any()
    private val buildGeneration = AtomicLong(0L)

    @Volatile
    private var cachedKey: String? = null

    @Volatile
    private var cachedFrames: Array<Bitmap>? = null

    @Volatile
    private var cachedConfig: FingerprintIconConfig = FingerprintIconConfig()

    private val viewsLock = Any()
    private val activeActionViews: MutableMap<ViewGroup, Long> = WeakHashMap()
    private val allInjectedActionViews: MutableSet<ViewGroup> =
        Collections.newSetFromMap(WeakHashMap())

    private val fpFieldCache = ConcurrentHashMap<Class<*>, Pair<Field?, Field?>>()
    private var gifFrameIdx = 0
    private var gifTickerRunning = false

    private val reloadRunnable = Runnable {
        if (cleanedUp) return@Runnable
        if (!isActive()) {
            clearCache()
            stopGifTicker()
            restoreAllActiveViews()
            return@Runnable
        }
        rebuildCacheAsync(forceRebuild = true, playEntranceOnReady = false)
    }

    private val gifTickRunnable: Runnable = object : Runnable {
        override fun run() {
            if (cleanedUp || !gifTickerRunning) return
            if (!isActive()) {
                stopGifTicker()
                restoreAllActiveViews()
                return
            }
            val frames = cachedFrames
            if (frames == null || frames.size <= 1) {
                stopGifTicker()
                return
            }
            val live = snapshotActiveViewsForGif()
            if (live.isEmpty()) {
                stopGifTicker()
                return
            }
            gifFrameIdx = (gifFrameIdx + 1) % frames.size
            val frame = frames[gifFrameIdx]
            if (!frame.isRecycled) {
                for (actionView in live) {
                    if (actionView.isAttachedToWindow) {
                        updateCustomImageBitmaps(actionView, frame)
                    }
                }
            }
            val delay = cachedConfig.gifDelayMs.coerceIn(70, 350).toLong()
            mainHandler.postDelayed(this, delay)
        }
    }

    fun install(classLoader: ClassLoader) {
        val targetClasses = resolveBaseFpAnimClasses(classLoader)
        if (targetClasses.isEmpty()) {
            module.log(Log.WARN, TAG, "BiometricPrompt BaseFpAnimActionView not found in SystemUI")
            return
        }

        deoptimizeHostViews(classLoader)

        var hookedCount = 0
        for (cls in targetClasses) {
            runCatching {
                val onAppear = cls.getDeclaredMethod("onAppear")
                module.hook(onAppear)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        if (!cleanedUp) {
                            (chain.thisObject as? ViewGroup)?.let { view ->
                                runCatching { handleOnAppear(view) }.onFailure { err ->
                                    module.log(Log.WARN, TAG, "BP onAppear error: ${err.message}")
                                }
                            }
                        }
                        res
                    }
                hookedCount++
            }.onFailure { err ->
                module.log(Log.WARN, TAG, "Failed hooking ${cls.name}.onAppear: ${err.message}")
            }

            runCatching {
                val onCancel = cls.getDeclaredMethod("onCancel")
                module.hook(onCancel)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        if (!cleanedUp) {
                            (chain.thisObject as? ViewGroup)?.let { view ->
                                runCatching { handleOnCancel(view) }.onFailure { err ->
                                    module.log(Log.WARN, TAG, "BP onCancel error: ${err.message}")
                                }
                            }
                        }
                        res
                    }
                hookedCount++
            }.onFailure { err ->
                module.log(Log.WARN, TAG, "Failed hooking ${cls.name}.onCancel: ${err.message}")
            }
        }

        if (hookedCount > 0) {
            module.log(
                Log.INFO,
                TAG,
                "Installed BiometricPrompt FP icon hook ($hookedCount hooks on ${targetClasses.joinToString { it.simpleName }})",
            )
            captureCurrentApplicationContext()
            if (isActive()) {
                rebuildCacheAsync(forceRebuild = false, playEntranceOnReady = false)
            }
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key == null || key == enabledKey || key.startsWith(FingerprintIconConfig.KEY_PREFIX)) {
            scheduleLiveReload()
        }
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        buildGeneration.incrementAndGet()
        mainHandler.removeCallbacks(gifTickRunnable)
        mainHandler.removeCallbacks(reloadRunnable)
        gifTickerRunning = false

        synchronized(receiverLock) {
            val ctx = appContext
            val rx = reloadReceiver
            reloadReceiver = null
            if (ctx != null && rx != null) {
                runCatching { ctx.unregisterReceiver(rx) }
            }
        }

        runCatching { workerExecutor.shutdownNow() }

        val toRestore: List<Pair<ViewGroup, Boolean>>
        synchronized(viewsLock) {
            toRestore = allInjectedActionViews.map { it to activeActionViews.containsKey(it) }
            activeActionViews.clear()
            allInjectedActionViews.clear()
        }

        val restoreBlock = {
            for ((view, wasActive) in toRestore) {
                runCatching {
                    restoreActionView(view, replayStock = wasActive && view.isAttachedToWindow)
                }
            }
            clearCache()
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            restoreBlock()
        } else {
            mainHandler.post(restoreBlock)
        }
    }

    private fun resolveBaseFpAnimClasses(cl: ClassLoader): List<Class<*>> {
        val names = LinkedHashSet<String>()
        for (candidate in CANDIDATE_BASE_FP_ANIM_CLASSES) {
            names.add(candidate)
        }
        // Future-proof discovery via VivoGlobalAuthFpView.mFpActionView field package
        runCatching {
            val hostCls = Class.forName(VIVO_GLOBAL_AUTH_FP_VIEW, false, cl)
            val field = hostCls.declaredFields.firstOrNull {
                it.name == "mFpActionView" || it.type.simpleName == "BaseFpActionView"
            }
            val pkg = field?.type?.`package`?.name
            if (!pkg.isNullOrEmpty()) {
                names.add("$pkg.BaseFpAnimActionView")
            }
        }
        val resolved = ArrayList<Class<*>>(names.size)
        for (name in names) {
            runCatching {
                Class.forName(name, false, cl)
            }.getOrNull()?.let { cls ->
                if (!resolved.contains(cls)) resolved.add(cls)
            }
        }
        return resolved
    }

    private fun deoptimizeHostViews(cl: ClassLoader) {
        for (hostName in HOST_VIEW_CLASSES) {
            runCatching {
                val cls = Class.forName(hostName, false, cl)
                cls.declaredMethods.firstOrNull {
                    it.name == "showFpContent" && it.parameterCount == 0
                }?.let { m ->
                    runCatching { module.deoptimize(m) }
                }
            }
        }
    }

    private fun captureCurrentApplicationContext() {
        if (appContext != null) {
            registerReloadReceiver()
            return
        }
        val ctx = runCatching {
            val atCls = Class.forName("android.app.ActivityThread")
            atCls.getDeclaredMethod("currentApplication").invoke(null) as? Context
        }.getOrNull()?.applicationContext
        if (ctx != null) {
            appContext = ctx
            registerReloadReceiver()
        }
    }

    private fun registerReloadReceiver() {
        synchronized(receiverLock) {
            if (cleanedUp || reloadReceiver != null) return
            val ctx = appContext ?: return
            val rx = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    if (cleanedUp) return
                    if (intent?.action == CustomFingerprintIconHook.ACTION_RELOAD_FP_ICON) {
                        scheduleLiveReload()
                    }
                }
            }
            val filter = IntentFilter(CustomFingerprintIconHook.ACTION_RELOAD_FP_ICON)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    ctx.registerReceiver(rx, filter, Context.RECEIVER_EXPORTED)
                } else {
                    @Suppress("DEPRECATION")
                    ctx.registerReceiver(rx, filter)
                }
                reloadReceiver = rx
            }.onFailure { err ->
                module.log(Log.WARN, TAG, "BP reloadReceiver register failed: ${err.message}")
            }
        }
    }

    private fun isActive(): Boolean {
        val prefs = prefsProvider() ?: return false
        val featureOn = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        if (!featureOn) return false
        return runCatching {
            prefs.getBoolean(FingerprintIconConfig.KEY_APPLY_BIOMETRIC_PROMPT, true)
        }.getOrDefault(true)
    }

    private fun readLiveConfig(): FingerprintIconConfig {
        val prefs = prefsProvider() ?: return cachedConfig
        return runCatching { FingerprintIconStorage.readConfigFrom(prefs) }.getOrDefault(cachedConfig)
    }

    private fun currentDensity(fallbackView: View? = null): Float {
        val d = fallbackView?.resources?.displayMetrics?.density
            ?: appContext?.resources?.displayMetrics?.density
        return if (d != null && d > 0f) d else 3.0f
    }

    private fun resolveStockViews(actionView: ViewGroup): Pair<View?, View?> {
        var primary: View? = null
        var secondary: View? = null

        val fields = fpFieldCache.computeIfAbsent(actionView.javaClass) { cls ->
            var cur: Class<*>? = cls
            var f1: Field? = null
            var f2: Field? = null
            while (cur != null && cur != ViewGroup::class.java && cur != Object::class.java) {
                if (f1 == null) {
                    f1 = runCatching { cur.getDeclaredField("mFpView").apply { isAccessible = true } }.getOrNull()
                }
                if (f2 == null) {
                    f2 = runCatching { cur.getDeclaredField("mFpView2").apply { isAccessible = true } }.getOrNull()
                }
                if (f1 != null && f2 != null) break
                cur = cur.superclass
            }
            f1 to f2
        }

        primary = runCatching { fields.first?.get(actionView) as? View }.getOrNull()
        secondary = runCatching { fields.second?.get(actionView) as? View }.getOrNull()

        if (primary == null) {
            val res = actionView.resources
            val pkg = actionView.context.packageName
            val id1 = res.getIdentifier("vivo_keyguard_global_fp_view", "id", pkg)
            val id2 = res.getIdentifier("vivo_keyguard_global_fp_view_2", "id", pkg)
            if (id1 != 0) primary = actionView.findViewById(id1)
            if (id2 != 0) secondary = actionView.findViewById(id2)
        }

        if (primary == null) {
            val found = ArrayList<View>(2)
            collectLottieViews(actionView, found)
            primary = found.getOrNull(0)
            secondary = found.getOrNull(1)
        }
        return primary to secondary
    }

    private fun collectLottieViews(root: ViewGroup, out: MutableList<View>) {
        for (i in 0 until root.childCount) {
            val child = root.getChildAt(i)
            val tag = child.tag
            if (tag == TAG_PRIMARY || tag == TAG_SECONDARY) continue
            if (child is ImageView && child.javaClass.name.contains("Lottie", ignoreCase = true)) {
                out.add(child)
            } else if (child is ViewGroup) {
                collectLottieViews(child, out)
            }
        }
    }

    private fun handleOnAppear(actionView: ViewGroup) {
        if (appContext == null) {
            appContext = actionView.context.applicationContext ?: actionView.context
        }
        registerReloadReceiver()

        synchronized(viewsLock) {
            activeActionViews[actionView] = SystemClock.uptimeMillis()
        }

        if (!isActive()) {
            restoreActionView(actionView, replayStock = false)
            return
        }

        val (primary, secondary) = resolveStockViews(actionView)
        if (primary == null) return

        hideStockLottie(primary)
        if (secondary != null) hideStockLottie(secondary)

        val config = readLiveConfig()
        val density = currentDensity(actionView)
        val iconSizePx = computeIconSizePx(config, density)
        val expectedKey = computeCacheKey(config, iconSizePx)

        val frames = cachedFrames
        if (frames != null && frames.isNotEmpty() && cachedKey == expectedKey && !frames[0].isRecycled) {
            gifFrameIdx = 0
            applyFramesToActionView(
                actionView = actionView,
                primary = primary,
                secondary = secondary,
                bmp = frames[0],
                density = density,
                playEntrance = !config.suppressEntranceAnim,
            )
            syncGifTickerState()
        } else {
            // Show stale cached frame immediately if available while rebuilding on background thread
            val fallbackBmp = frames?.firstOrNull()?.takeIf { !it.isRecycled }
            if (fallbackBmp != null) {
                applyFramesToActionView(
                    actionView = actionView,
                    primary = primary,
                    secondary = secondary,
                    bmp = fallbackBmp,
                    density = density,
                    playEntrance = !config.suppressEntranceAnim,
                )
            }
            rebuildCacheAsync(
                forceRebuild = false,
                playEntranceOnReady = fallbackBmp == null && !config.suppressEntranceAnim,
                densityOverride = density,
            )
        }
    }

    private fun handleOnCancel(actionView: ViewGroup) {
        val remainingEmpty: Boolean
        synchronized(viewsLock) {
            activeActionViews.remove(actionView)
            remainingEmpty = activeActionViews.isEmpty()
        }
        hideCustomImages(actionView)
        if (remainingEmpty) {
            stopGifTicker()
        }
    }

    private fun applyFramesToActionView(
        actionView: ViewGroup,
        primary: View,
        secondary: View?,
        bmp: Bitmap,
        density: Float,
        playEntrance: Boolean,
    ) {
        synchronized(viewsLock) {
            allInjectedActionViews.add(actionView)
        }
        val isDouble = secondary != null
        actionView.clipChildren = false
        actionView.clipToPadding = false
        attachOrUpdateCustomImage(
            stockView = primary,
            tag = TAG_PRIMARY,
            bmp = bmp,
            density = density,
            isDouble = isDouble,
            playEntrance = playEntrance,
        )
        if (secondary != null) {
            attachOrUpdateCustomImage(
                stockView = secondary,
                tag = TAG_SECONDARY,
                bmp = bmp,
                density = density,
                isDouble = true,
                playEntrance = playEntrance,
            )
        }
    }

    private fun attachOrUpdateCustomImage(
        stockView: View,
        tag: String,
        bmp: Bitmap,
        density: Float,
        isDouble: Boolean,
        playEntrance: Boolean,
    ) {
        val parent = stockView.parent as? ViewGroup ?: return
        parent.clipChildren = false
        parent.clipToPadding = false

        val existing = findTaggedImageView(parent, tag)
        val imageView = existing ?: ImageView(stockView.context).apply {
            this.tag = tag
            scaleType = ImageView.ScaleType.FIT_CENTER
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        val stockSizePx = stockView.layoutParams?.width?.takeIf { it > 0 }
            ?: stockView.width.takeIf { it > 0 }
            ?: (DEFAULT_STOCK_BP_SIZE_DP * density).roundToInt()

        val desiredLp: ViewGroup.LayoutParams
        if (isDouble) {
            val pad = ((stockSizePx - bmp.width) / 2).coerceAtLeast(0)
            imageView.setPadding(pad, pad, pad, pad)
            desiredLp = buildMatchingLayoutParams(stockView, stockSizePx, stockSizePx)
        } else {
            imageView.setPadding(0, 0, 0, 0)
            val maxBoxPx = maxOf(stockSizePx, (MAX_SINGLE_BP_BOX_DP * density).roundToInt())
            val targetBoxPx = bmp.width.coerceIn(1, maxBoxPx)
            desiredLp = if (parent is RelativeLayout) {
                RelativeLayout.LayoutParams(targetBoxPx, targetBoxPx).apply {
                    addRule(RelativeLayout.CENTER_IN_PARENT, RelativeLayout.TRUE)
                }
            } else {
                buildMatchingLayoutParams(stockView, targetBoxPx, targetBoxPx)
            }
        }

        if (existing == null) {
            parent.addView(imageView, desiredLp)
        } else {
            imageView.layoutParams = desiredLp
        }

        imageView.animate().cancel()
        imageView.setImageBitmap(bmp)
        imageView.visibility = View.VISIBLE
        if (playEntrance) {
            imageView.scaleX = 0.72f
            imageView.scaleY = 0.72f
            imageView.alpha = 0f
            imageView.animate()
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(ENTRANCE_DURATION_MS)
                .setInterpolator(OvershootInterpolator(1.05f))
                .start()
        } else {
            imageView.scaleX = 1f
            imageView.scaleY = 1f
            imageView.alpha = 1f
        }
    }

    private fun buildMatchingLayoutParams(
        stockView: View,
        width: Int,
        height: Int,
    ): ViewGroup.LayoutParams {
        val srcLp = stockView.layoutParams
        if (srcLp is RelativeLayout.LayoutParams) {
            return RelativeLayout.LayoutParams(width, height).apply {
                leftMargin = srcLp.leftMargin
                topMargin = srcLp.topMargin
                rightMargin = srcLp.rightMargin
                bottomMargin = srcLp.bottomMargin
                if (srcLp.marginStart != 0) marginStart = srcLp.marginStart
                if (srcLp.marginEnd != 0) marginEnd = srcLp.marginEnd
                val rules = srcLp.rules
                for (verb in rules.indices) {
                    val anchor = rules[verb]
                    if (anchor != 0) addRule(verb, anchor)
                }
            }
        }
        return ViewGroup.LayoutParams(width, height)
    }

    private fun findTaggedImageView(parent: ViewGroup, tag: String): ImageView? {
        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i)
            if (child is ImageView && child.tag == tag) return child
        }
        return null
    }

    private fun updateCustomImageBitmaps(actionView: ViewGroup, frame: Bitmap) {
        val (primary, secondary) = resolveStockViews(actionView)
        (primary?.parent as? ViewGroup)?.let { p ->
            findTaggedImageView(p, TAG_PRIMARY)?.setImageBitmap(frame)
        }
        (secondary?.parent as? ViewGroup)?.let { p ->
            findTaggedImageView(p, TAG_SECONDARY)?.setImageBitmap(frame)
        }
    }

    private fun hideCustomImages(actionView: ViewGroup) {
        val (primary, secondary) = resolveStockViews(actionView)
        (primary?.parent as? ViewGroup)?.let { p ->
            findTaggedImageView(p, TAG_PRIMARY)?.apply {
                animate().cancel()
                visibility = View.INVISIBLE
            }
        }
        (secondary?.parent as? ViewGroup)?.let { p ->
            findTaggedImageView(p, TAG_SECONDARY)?.apply {
                animate().cancel()
                visibility = View.INVISIBLE
            }
        }
    }

    private fun restoreActionView(actionView: ViewGroup, replayStock: Boolean) {
        val (primary, secondary) = resolveStockViews(actionView)
        if (primary != null) {
            (primary.parent as? ViewGroup)?.let { p ->
                findTaggedImageView(p, TAG_PRIMARY)?.let { iv ->
                    iv.animate().cancel()
                    iv.setImageDrawable(null)
                    p.removeView(iv)
                }
            }
            restoreStockLottie(primary, replayStock)
        }
        if (secondary != null) {
            (secondary.parent as? ViewGroup)?.let { p ->
                findTaggedImageView(p, TAG_SECONDARY)?.let { iv ->
                    iv.animate().cancel()
                    iv.setImageDrawable(null)
                    p.removeView(iv)
                }
            }
            restoreStockLottie(secondary, replayStock)
        }
    }

    private fun restoreAllActiveViews() {
        val views = snapshotActiveViews()
        for (view in views) {
            runCatching {
                restoreActionView(view, replayStock = view.isAttachedToWindow)
            }
        }
    }

    private fun hideStockLottie(view: View) {
        runCatching {
            view.javaClass.getMethod("cancelAnimation").invoke(view)
        }
        view.clearAnimation()
        view.visibility = View.INVISIBLE
        view.alpha = 0f
    }

    private fun restoreStockLottie(view: View, replay: Boolean) {
        view.alpha = 1f
        if (replay) {
            view.visibility = View.VISIBLE
            runCatching {
                view.javaClass.getMethod("playAnimation").invoke(view)
            }
        }
    }

    private fun computeIconSizePx(config: FingerprintIconConfig, density: Float): Int =
        (config.sizeDp.coerceIn(
            FingerprintIconConfig.MIN_SIZE_DP,
            FingerprintIconConfig.MAX_SIZE_DP,
        ) * density).roundToInt().coerceAtLeast(48)

    private fun computeCacheKey(config: FingerprintIconConfig, iconSizePx: Int): String = buildString {
        append(config.updateToken).append('_')
        append(config.presetId).append('_')
        append(iconSizePx).append('_')
        append(config.lockscreenAlpha).append('_')
        append(config.shapeMode).append('_')
        append((config.cropScale * 100f).roundToInt()).append('_')
        append((config.cropOffsetX * 100f).roundToInt()).append('_')
        append((config.cropOffsetY * 100f).roundToInt()).append('_')
        append(config.rotationDeg).append('_')
        append(config.flipHorizontal).append('_')
        append(config.removeBg).append('_')
        append(config.bgTolerance).append('_')
        append(config.bgExtraSeeds.hashCode()).append('_')
        append(config.tintEnabled).append('_')
        append(config.accentColor).append('_')
        append(config.borderEnabled).append('_')
        append(config.borderWidthDp).append('_')
        append(config.borderColor).append('_')
        append(config.glowEnabled).append('_')
        append(config.glowIntensity).append('_')
        append(config.glowColor).append('_')
        append(config.backdropEnabled).append('_')
        append(config.backdropAlpha).append('_')
        append(config.gifDelayMs)
    }

    private fun loadMediaBytes(prefs: SharedPreferences, config: FingerprintIconConfig): ByteArray? {
        if (config.isCustomMedia) {
            runCatching {
                module.openRemoteFile(FingerprintIconConfig.MEDIA_FILE_NAME).use { pfd ->
                    FileInputStream(pfd.fileDescriptor).use { input ->
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(16384)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                            if (out.size() > FingerprintIconConfig.MAX_MEDIA_BYTES) break
                        }
                        if (out.size() > 0) return out.toByteArray()
                    }
                }
            }.onFailure { err ->
                module.log(Log.WARN, TAG, "BP openRemoteFile fallback to base64: ${err.message}")
            }

            val b64 = prefs.getString(FingerprintIconConfig.KEY_MEDIA_BASE64, "") ?: ""
            if (b64.isNotEmpty()) {
                val decoded = runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrNull()
                if (decoded != null && decoded.isNotEmpty()) return decoded
            }
        }

        val preset = FingerprintIconRenderer.createPresetBitmap(config.presetId, 256, config.accentColor)
            ?: FingerprintIconRenderer.createPresetBitmap(FingerprintIconConfig.PRESET_CYBER_RING, 256, config.accentColor)
            ?: return null
        val png = FingerprintIconRenderer.encodePng(preset)
        preset.recycle()
        return png
    }

    private fun rebuildCacheAsync(
        forceRebuild: Boolean,
        playEntranceOnReady: Boolean,
        densityOverride: Float? = null,
    ) {
        if (cleanedUp) return
        val gen = buildGeneration.incrementAndGet()
        runCatching {
            workerExecutor.execute {
                if (cleanedUp || buildGeneration.get() != gen) return@execute
                val built = buildBitmapsLocked(forceRebuild, densityOverride)
                if (cleanedUp || buildGeneration.get() != gen) return@execute
                mainHandler.post {
                    if (cleanedUp || buildGeneration.get() != gen) return@post
                    if (!isActive()) {
                        clearCache()
                        stopGifTicker()
                        restoreAllActiveViews()
                        return@post
                    }
                    if (!built) {
                        restoreAllActiveViews()
                        return@post
                    }
                    val frames = cachedFrames ?: return@post
                    if (frames.isEmpty() || frames[0].isRecycled) return@post
                    gifFrameIdx = 0
                    val live = snapshotActiveViews()
                    for (actionView in live) {
                        val (primary, secondary) = resolveStockViews(actionView)
                        if (primary != null) {
                            hideStockLottie(primary)
                            if (secondary != null) hideStockLottie(secondary)
                            applyFramesToActionView(
                                actionView = actionView,
                                primary = primary,
                                secondary = secondary,
                                bmp = frames[0],
                                density = currentDensity(actionView),
                                playEntrance = playEntranceOnReady,
                            )
                        }
                    }
                    syncGifTickerState()
                }
            }
        }
    }

    private fun buildBitmapsLocked(forceRebuild: Boolean, densityOverride: Float? = null): Boolean {
        val prefs = prefsProvider() ?: return false
        if (!isActive()) return false
        val config = runCatching { FingerprintIconStorage.readConfigFrom(prefs) }.getOrNull() ?: return false
        val density = densityOverride?.takeIf { it > 0f } ?: currentDensity()
        val iconSizePx = computeIconSizePx(config, density)
        val key = computeCacheKey(config, iconSizePx)

        if (!forceRebuild && cachedKey == key && cachedFrames != null) {
            cachedConfig = config
            return true
        }

        synchronized(cacheLock) {
            if (!forceRebuild && cachedKey == key && cachedFrames != null) {
                cachedConfig = config
                return true
            }
            val rawBytes = loadMediaBytes(prefs, config) ?: return false
            if (rawBytes.isEmpty()) return false
            val decoded = FingerprintIconStorage.decodeSourceFrames(rawBytes) ?: return false
            val srcFrames = decoded.first
            if (srcFrames.isEmpty()) return false

            val rendered = ArrayList<Bitmap>(srcFrames.size)
            for (frame in srcFrames) {
                val out = FingerprintIconRenderer.applyEffects(
                    source = frame,
                    iconSizePx = iconSizePx,
                    density = density,
                    config = config,
                    forAod = false,
                )
                if (out != null) {
                    val imm = out.copy(Bitmap.Config.ARGB_8888, false)
                    if (imm != null) {
                        out.recycle()
                        rendered.add(imm)
                    } else {
                        rendered.add(out)
                    }
                }
            }
            srcFrames.forEach { if (!it.isRecycled) it.recycle() }

            if (rendered.isEmpty()) return false

            cachedFrames = rendered.toTypedArray()
            cachedConfig = config
            cachedKey = key
            module.log(
                Log.INFO,
                TAG,
                "Built BP fp icon: preset=${config.presetId} size=${rendered[0].width}x${rendered[0].height} frames=${rendered.size}",
            )
            return true
        }
    }

    private fun clearCache() {
        synchronized(cacheLock) {
            cachedFrames = null
            cachedKey = null
        }
    }

    private fun snapshotActiveViews(): List<ViewGroup> = synchronized(viewsLock) {
        activeActionViews.keys.toList()
    }

    private fun snapshotActiveViewsForGif(): List<ViewGroup> = synchronized(viewsLock) {
        val now = SystemClock.uptimeMillis()
        val it = activeActionViews.entries.iterator()
        val live = ArrayList<ViewGroup>()
        while (it.hasNext()) {
            val (view, appearTime) = it.next()
            if (view.isAttachedToWindow || (now - appearTime) < ATTACH_GRACE_MS) {
                live.add(view)
            } else {
                it.remove()
            }
        }
        live
    }

    private fun syncGifTickerState() {
        if (cleanedUp) return
        val frames = cachedFrames
        val shouldTick = isActive() &&
            frames != null &&
            frames.size > 1 &&
            snapshotActiveViewsForGif().isNotEmpty()
        if (shouldTick && !gifTickerRunning) {
            gifTickerRunning = true
            mainHandler.removeCallbacks(gifTickRunnable)
            val delay = cachedConfig.gifDelayMs.coerceIn(70, 350).toLong()
            mainHandler.postDelayed(gifTickRunnable, delay)
        } else if (!shouldTick && gifTickerRunning) {
            stopGifTicker()
        }
    }

    private fun stopGifTicker() {
        gifTickerRunning = false
        mainHandler.removeCallbacks(gifTickRunnable)
    }

    private fun scheduleLiveReload() {
        if (cleanedUp) return
        mainHandler.removeCallbacks(reloadRunnable)
        mainHandler.postDelayed(reloadRunnable, 80L)
    }

    companion object {
        private const val TAG = "OriginHooks/FpIcon"
        private const val TAG_PRIMARY = "originhooks_bp_fp_primary"
        private const val TAG_SECONDARY = "originhooks_bp_fp_secondary"
        private const val DEFAULT_STOCK_BP_SIZE_DP = 80f
        private const val MAX_SINGLE_BP_BOX_DP = 112f
        private const val ENTRANCE_DURATION_MS = 200L
        private const val ATTACH_GRACE_MS = 2000L

        private const val VIVO_GLOBAL_AUTH_FP_VIEW =
            "com.android.systemui.biometrics.vivo.VivoGlobalAuthFpView"

        private val CANDIDATE_BASE_FP_ANIM_CLASSES = arrayOf(
            "com.android.keyguard.vivo.bouncer.global.bio.widget.fp.BaseFpAnimActionView", // OriginOS 6 & 7
            "com.android.keyguard.vivo.global.bio.widget.fp.BaseFpAnimActionView",         // OriginOS 5 & 6
        )

        private val HOST_VIEW_CLASSES = arrayOf(
            VIVO_GLOBAL_AUTH_FP_VIEW,
            "com.android.systemui.biometrics.vivo.VivoGlobalAuthUdfpHorizonView",
            "com.android.systemui.biometrics.vivo.VivoGlobalAuthFpLargeHorizonView",
            "com.android.systemui.biometrics.vivo.VivoFoldGlobalAuthFpInsideView",
            "com.android.systemui.biometrics.vivo.VivoFoldGlobalAuthFpInsideHorizonView",
            "com.android.systemui.biometrics.vivo.VivoFoldGlobalAuthFpOutsideView",
            "com.android.systemui.biometrics.vivo.VivoFoldGlobalAuthFpOutsideHorizonView",
        )
    }
}
