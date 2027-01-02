package com.originhooks.app.xposed.handlers.sysui

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.AnimatedVectorDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.Icon
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.TransitionDrawable
import android.graphics.drawable.VectorDrawable
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.util.Collections
import java.util.Locale
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Full-bleed album art backdrop for the OriginOS Control Center media tile across
 * OriginOS 5 (API 35), OriginOS 6 (API 36), and OriginOS 7 (API 37), China & Global ROMs.
 *
 * Inspired by OriginMediaFill (MIT License, Copyright (c) MallKeyyy), redesigned cleanly for
 * OriginHooks (`libxposed` API 102 + Hot Reload):
 * - Hooks the exact Control Center media tile containers (`VivoQsMixMusicContainer` on OS 6/7,
 *   `ControlCenterMediaPlayerView` on OS 5/6 Global, and `VivoSuperQSTileCustomViewImpl` fallback)
 *   instead of running heavy heuristic tree scans on every `ImageView` in SystemUI.
 * - Uses an O(1) pointer-identity fast path on `ImageView.setImage*` that only inspects the 1–2
 *   bound cover `ImageView`s (`siv_cover_img` / `albumImg`).
 * - Enhances artwork with higher-resolution `MediaSession` album art matching (3x3 color check)
 *   and automatic 4:3 YouTube black-bar letterbox trimming with safe bitmap lifecycle hygiene.
 * - Compatible with Freestyle / iOS 26 Control Center (including resized media tiles) and clean
 *   LSPosed Hot Reload without SystemUI restart.
 */
@SuppressLint("PrivateApi", "BlockedPrivateApi", "DiscouragedPrivateApi")
class ControlCenterMediaArtFillHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_CC_MEDIA_ART_FILL)
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile private var cleanedUp: Boolean = false
    @Volatile private var enabled: Boolean = false
    @Volatile private var hideThumbnail: Boolean = true
    @Volatile private var dimPercent: Int = HookPreferences.CC_MEDIA_FILL_DIM_DEFAULT
    @Volatile private var blurPercent: Int = HookPreferences.CC_MEDIA_FILL_BLUR_DEFAULT
    @Volatile private var cornerRadiusDp: Int = HookPreferences.CC_MEDIA_FILL_CORNER_DEFAULT
    @Volatile private var crossfadeEnabled: Boolean = true
    @Volatile private var hiResEnabled: Boolean = true
    @Volatile private var trimBarsEnabled: Boolean = true

    private val hookedClasses: MutableSet<Class<*>> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    private val trackedCards: MutableMap<ViewGroup, TrackedCard> =
        Collections.synchronizedMap(WeakHashMap())
    private val watchedContainers: MutableMap<ViewGroup, ViewGroup.OnHierarchyChangeListener> =
        Collections.synchronizedMap(WeakHashMap())
    private val trimCache: MutableMap<Bitmap, Bitmap> =
        Collections.synchronizedMap(WeakHashMap())

    @Volatile private var trackedCardsSnapshot: Array<TrackedCard> = emptyArray()
    @Volatile private var imageViewHooksInstalled: Boolean = false
    @Volatile private var mediaSessionManager: MediaSessionManager? = null
    @Volatile private var sessionsListenerRegistered: Boolean = false
    private val activeControllers: MutableList<MediaController> = Collections.synchronizedList(ArrayList())

    private val inSetImageResource = ThreadLocal<Boolean>()

    private val mediaControllerCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            if (!cleanedUp && enabled && hiResEnabled) {
                scheduleRefreshAll(delayMs = 60L)
            }
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            if (!cleanedUp && enabled) {
                scheduleRefreshAll(delayMs = 80L)
            }
        }

        override fun onSessionDestroyed() {
            if (!cleanedUp) {
                rebindMediaSessions()
            }
        }
    }

    private val sessionsChangedListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        if (!cleanedUp) {
            updateRegisteredControllers(controllers)
            if (enabled) scheduleRefreshAll(delayMs = 80L)
        }
    }

    private class TrackedCard(
        val hostRef: WeakReference<ViewGroup>,
        val artViewRef: WeakReference<ImageView>,
        val hideTargetRef: WeakReference<View>,
        val titleViewRef: WeakReference<TextView?>,
        val authorViewRef: WeakReference<TextView?>,
        val legacyPlayerViewRef: WeakReference<ViewGroup?>,
        val bgViewRef: WeakReference<View?>,
    ) {
        var layoutListener: View.OnLayoutChangeListener? = null
        var textWatcher: TextWatcher? = null
        var isDefaultResource: Boolean = false
        var lastShownBitmapRef: WeakReference<Bitmap?> = WeakReference(null)
        var lastRawBitmapRef: WeakReference<Bitmap?> = WeakReference(null)
        var lastUpgradedBitmapRef: WeakReference<Bitmap?> = WeakReference(null)
        var savedTitleColors: ColorStateList? = null
        var savedAuthorColors: ColorStateList? = null
        var contrastOverridden: Boolean = false
        var pendingLayoutPosted: Boolean = false
    }

    @SuppressLint("ViewConstructor")
    private class NoExpandBackdropLayout(context: Context) : FrameLayout(context) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val w = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY) {
                MeasureSpec.getSize(widthMeasureSpec)
            } else {
                0
            }
            val h = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) {
                MeasureSpec.getSize(heightMeasureSpec)
            } else {
                0
            }
            val exactW = MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY)
            val exactH = MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)
            for (i in 0 until childCount) {
                getChildAt(i).measure(exactW, exactH)
            }
            setMeasuredDimension(w, h)
        }
    }

    fun installSystemUi(cl: ClassLoader) {
        cleanedUp = false
        reloadConfig()
        installImageViewHooks()
        // Hot Reload recovery: find any already-attached Control Center media tile immediately
        mainHandler.postDelayed({
            if (!cleanedUp) discoverLiveCards()
        }, 120L)
        module.log(Log.INFO, TAG, "Installed ControlCenterMediaArtFillHook in SystemUI (enabled=$enabled)")
    }

    fun installPlugin(pluginCl: ClassLoader) {
        if (cleanedUp) return
        var hooked = 0

        // OriginOS 6 & OriginOS 7 (China ROM MixCard host container)
        loadClass(pluginCl, CLASS_MIX_MUSIC_CONTAINER)?.let { cls ->
            if (hookedClasses.add(cls)) {
                hooked += hookContainerLifecycle(cls, isLegacyPlayer = false)
            }
        }

        // OriginOS 5 (China & Global) & OriginOS 6 Global Control Center media tile
        loadClass(pluginCl, CLASS_LEGACY_MEDIA_PLAYER_VIEW)?.let { cls ->
            if (hookedClasses.add(cls)) {
                hooked += hookContainerLifecycle(cls, isLegacyPlayer = true)
                hookLegacyStateMethods(cls)
            }
        }

        // Fallback: VivoSuperQSTileCustomViewImpl (catches ROM variants wrapping mix_music_container)
        loadClass(pluginCl, CLASS_SUPER_QS_CUSTOM_TILE)?.let { cls ->
            if (hookedClasses.add(cls)) {
                hooked += hookCustomTileFallback(cls)
            }
        }

        if (hooked > 0) {
            mainHandler.postDelayed({
                if (!cleanedUp) discoverLiveCards()
            }, 150L)
            module.log(Log.INFO, TAG, "Hooked SystemUIPlugin media containers (hooks=$hooked, enabled=$enabled)")
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key != null &&
            key != enabledKey &&
            !key.startsWith(HookPreferences.CC_MEDIA_FILL_KEY_PREFIX)
        ) {
            return
        }
        reloadConfig()
        mainHandler.post {
            if (cleanedUp) return@post
            if (enabled && trackedCardsSnapshot.isEmpty()) {
                discoverLiveCards()
            }
            refreshAllCards()
        }
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        enabled = false
        mainHandler.removeCallbacksAndMessages(null)
        unregisterMediaSessions()

        val cardsToClean = synchronized(trackedCards) {
            trackedCards.values.toList().also { trackedCards.clear() }
        }
        trackedCardsSnapshot = emptyArray()

        val containersToClean = synchronized(watchedContainers) {
            watchedContainers.entries.map { it.key to it.value }.also { watchedContainers.clear() }
        }
        trimCache.clear()

        val tearDown = Runnable {
            for ((container, _) in containersToClean) {
                runCatching { container.setOnHierarchyChangeListener(null) }
            }
            for (card in cardsToClean) {
                teardownTrackedCard(card)
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            tearDown.run()
        } else {
            Handler(Looper.getMainLooper()).post(tearDown)
        }
    }

    private fun reloadConfig() {
        val prefs = runCatching { prefsProvider() }.getOrNull() ?: return
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        hideThumbnail = runCatching {
            prefs.getBoolean(HookPreferences.KEY_CC_MEDIA_FILL_HIDE_THUMB, true)
        }.getOrDefault(true)
        dimPercent = runCatching {
            prefs.getInt(
                HookPreferences.KEY_CC_MEDIA_FILL_DIM_PERCENT,
                HookPreferences.CC_MEDIA_FILL_DIM_DEFAULT,
            )
        }.getOrDefault(HookPreferences.CC_MEDIA_FILL_DIM_DEFAULT)
            .coerceIn(HookPreferences.CC_MEDIA_FILL_DIM_MIN, HookPreferences.CC_MEDIA_FILL_DIM_MAX)
        blurPercent = runCatching {
            prefs.getInt(
                HookPreferences.KEY_CC_MEDIA_FILL_BLUR_PERCENT,
                HookPreferences.CC_MEDIA_FILL_BLUR_DEFAULT,
            )
        }.getOrDefault(HookPreferences.CC_MEDIA_FILL_BLUR_DEFAULT)
            .coerceIn(HookPreferences.CC_MEDIA_FILL_BLUR_MIN, HookPreferences.CC_MEDIA_FILL_BLUR_MAX)
        cornerRadiusDp = runCatching {
            prefs.getInt(
                HookPreferences.KEY_CC_MEDIA_FILL_CORNER_DP,
                HookPreferences.CC_MEDIA_FILL_CORNER_DEFAULT,
            )
        }.getOrDefault(HookPreferences.CC_MEDIA_FILL_CORNER_DEFAULT)
            .coerceIn(HookPreferences.CC_MEDIA_FILL_CORNER_MIN, HookPreferences.CC_MEDIA_FILL_CORNER_MAX)
        crossfadeEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_CC_MEDIA_FILL_CROSSFADE, true)
        }.getOrDefault(true)
        hiResEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_CC_MEDIA_FILL_HIRES, true)
        }.getOrDefault(true)
        trimBarsEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_CC_MEDIA_FILL_TRIM_BARS, true)
        }.getOrDefault(true)
    }

    // ---- Hooks ----

    private fun installImageViewHooks() {
        if (imageViewHooksInstalled) return
        imageViewHooksInstalled = true

        val ivCls = ImageView::class.java
        hookImageSetter(ivCls, "setImageDrawable", Drawable::class.java, isResource = false)
        hookImageSetter(ivCls, "setImageBitmap", Bitmap::class.java, isResource = false)
        hookImageSetter(ivCls, "setImageIcon", Icon::class.java, isResource = false)
        hookImageSetter(ivCls, "setImageResource", Int::class.javaPrimitiveType!!, isResource = true)
    }

    private fun hookImageSetter(
        ivCls: Class<*>,
        methodName: String,
        paramType: Class<*>,
        isResource: Boolean,
    ) {
        val m = runCatching { ivCls.getDeclaredMethod(methodName, paramType) }.getOrNull() ?: return
        runCatching {
            module.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (cleanedUp || !enabled) {
                        return@intercept chain.proceed()
                    }
                    val snapshot = trackedCardsSnapshot
                    if (snapshot.isEmpty()) {
                        return@intercept chain.proceed()
                    }
                    val iv = chain.thisObject as? ImageView ?: return@intercept chain.proceed()
                    val matched = findTrackedForArtView(snapshot, iv) ?: return@intercept chain.proceed()

                    if (isResource) {
                        val prev = inSetImageResource.get() == true
                        inSetImageResource.set(true)
                        try {
                            val res = chain.proceed()
                            matched.isDefaultResource = true
                            dispatchApplyOrClear(matched)
                            return@intercept res
                        } finally {
                            if (prev) inSetImageResource.set(true) else inSetImageResource.remove()
                        }
                    }

                    val res = chain.proceed()
                    if (inSetImageResource.get() != true) {
                        matched.isDefaultResource = false
                        dispatchApplyOrClear(matched)
                    }
                    res
                }
        }.onFailure {
            module.log(Log.WARN, TAG, "Failed hooking ImageView.$methodName", it)
        }
    }

    private fun hookContainerLifecycle(cls: Class<*>, isLegacyPlayer: Boolean): Int {
        var count = 0
        for (methodName in listOf("onAttachedToWindow", "onFinishInflate")) {
            val m = findMethodNoArgs(cls, methodName) ?: continue
            val ok = runCatching {
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        if (!cleanedUp) {
                            val vg = chain.thisObject as? ViewGroup
                            if (vg != null) {
                                onMediaContainerDiscovered(vg, isLegacyPlayer)
                            }
                        }
                        res
                    }
            }.isSuccess
            if (ok) count++
        }
        return count
    }

    private fun hookLegacyStateMethods(cls: Class<*>) {
        cls.declaredMethods
            .filter {
                it.name == "notPlayStyle" ||
                    it.name == "updateResource" ||
                    it.name == "primaryColorChange"
            }
            .forEach { method ->
                runCatching {
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (!cleanedUp && enabled) {
                                val vg = chain.thisObject as? ViewGroup
                                val card = vg?.let { synchronized(trackedCards) { trackedCards[it] } }
                                if (card != null) {
                                    dispatchApplyOrClear(card)
                                }
                            }
                            res
                        }
                }.onFailure {
                    module.log(Log.WARN, TAG, "Failed hooking legacy method ${method.name}", it)
                }
            }
    }

    private fun hookCustomTileFallback(cls: Class<*>): Int {
        val m = findMethodNoArgs(cls, "onAttachedToWindow") ?: return 0
        return if (runCatching {
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        if (!cleanedUp) {
                            val vg = chain.thisObject as? ViewGroup
                            if (vg != null) {
                                val mix = findViewByIdName(vg, "mix_music_container") as? ViewGroup
                                if (mix != null) {
                                    onMediaContainerDiscovered(mix, isLegacyPlayer = false)
                                } else if (findViewByIdName(vg, "siv_cover_img") is ImageView) {
                                    onMediaContainerDiscovered(vg, isLegacyPlayer = false)
                                }
                            }
                        }
                        res
                    }
            }.isSuccess
        ) {
            1
        } else {
            0
        }
    }

    // ---- Card Discovery & Binding ----

    private fun discoverLiveCards() {
        if (cleanedUp) return
        val roots = getWindowManagerViews()
        for (root in roots) {
            val vg = root as? ViewGroup ?: continue
            scanTreeForMediaContainers(vg, depth = 0)
        }
    }

    private fun scanTreeForMediaContainers(vg: ViewGroup, depth: Int) {
        if (depth > 14 || cleanedUp) return
        val clsName = vg.javaClass.name
        when {
            clsName == CLASS_MIX_MUSIC_CONTAINER -> {
                onMediaContainerDiscovered(vg, isLegacyPlayer = false)
                return
            }
            clsName == CLASS_LEGACY_MEDIA_PLAYER_VIEW -> {
                onMediaContainerDiscovered(vg, isLegacyPlayer = true)
                return
            }
            getViewEntryName(vg) == "mix_music_container" -> {
                onMediaContainerDiscovered(vg, isLegacyPlayer = false)
                return
            }
        }
        val n = vg.childCount
        for (i in 0 until n) {
            val child = vg.getChildAt(i) as? ViewGroup ?: continue
            scanTreeForMediaContainers(child, depth + 1)
        }
    }

    private fun onMediaContainerDiscovered(container: ViewGroup, isLegacyPlayer: Boolean) {
        if (cleanedUp) return
        ensureMediaSessionsRegistered(container.context)

        if (tryBindContainer(container, isLegacyPlayer)) return

        // VivoQsMixMusicContainer often inflates VivoMusicMixCard asynchronously after attach;
        // watch its direct hierarchy and do two quick fallback checks (cancelled on Hot Reload).
        if (!isLegacyPlayer) {
            val containerRef = WeakReference(container)
            synchronized(watchedContainers) {
                if (!watchedContainers.containsKey(container)) {
                    val listener = object : ViewGroup.OnHierarchyChangeListener {
                        override fun onChildViewAdded(parent: View?, child: View?) {
                            if (cleanedUp) return
                            val c = containerRef.get() ?: return
                            mainHandler.post {
                                if (!cleanedUp) tryBindContainer(c, isLegacyPlayer = false)
                            }
                        }

                        override fun onChildViewRemoved(parent: View?, child: View?) = Unit
                    }
                    watchedContainers[container] = listener
                    runCatching { container.setOnHierarchyChangeListener(listener) }
                }
            }
            mainHandler.postDelayed({
                val c = containerRef.get()
                if (!cleanedUp && c != null && c.isAttachedToWindow) {
                    tryBindContainer(c, isLegacyPlayer = false)
                }
            }, 350L)
            mainHandler.postDelayed({
                val c = containerRef.get()
                if (!cleanedUp && c != null && c.isAttachedToWindow) {
                    tryBindContainer(c, isLegacyPlayer = false)
                }
            }, 1200L)
        }
    }

    private fun tryBindContainer(container: ViewGroup, isLegacyPlayer: Boolean): Boolean {
        if (cleanedUp) return false
        val bound = if (isLegacyPlayer) {
            bindLegacyPlayerView(container)
        } else {
            bindMixCardContainer(container)
        }
        if (bound) {
            val hadListener = synchronized(watchedContainers) {
                watchedContainers.remove(container) != null
            }
            if (hadListener) {
                runCatching { container.setOnHierarchyChangeListener(null) }
            }
        }
        return bound
    }

    private fun bindMixCardContainer(container: ViewGroup): Boolean {
        val artView = (findViewByIdName(container, "siv_cover_img") as? ImageView)
            ?: (findViewByIdName(container, "album_cover") as? ImageView)
            ?: (findViewByIdName(container, "music_cover") as? ImageView)
            ?: return false

        val host = (findViewByIdName(container, "media_parent") as? ViewGroup)
            ?: findBestHostAncestor(artView, container)
        val titleView = (findViewByIdName(host, "tv_music_name") as? TextView)
            ?: (findViewByIdName(host, "music_name") as? TextView)
        val authorView = (findViewByIdName(host, "tv_music_author") as? TextView)
            ?: (findViewByIdName(host, "music_author") as? TextView)

        registerTrackedCard(
            host = host,
            artView = artView,
            hideTarget = artView,
            titleView = titleView,
            authorView = authorView,
            legacyPlayerView = null,
            bgView = null,
        )
        return true
    }

    private fun bindLegacyPlayerView(playerView: ViewGroup): Boolean {
        val artView = (readField(playerView, "albumImg") as? ImageView)
            ?: (findViewByIdName(playerView, "album_cover") as? ImageView)
            ?: (findViewByIdName(playerView, "music_cover") as? ImageView)
            ?: return false
        val albumContainer = readField(playerView, "albumContainer") as? View
        val bgView = readField(playerView, "bg") as? View
        val titleView = (readField(playerView, "musicName") as? TextView)
            ?: (findViewByIdName(playerView, "music_name") as? TextView)
        val authorView = (readField(playerView, "musicAuthor") as? TextView)
            ?: (findViewByIdName(playerView, "music_author") as? TextView)

        registerTrackedCard(
            host = playerView,
            artView = artView,
            hideTarget = albumContainer ?: artView,
            titleView = titleView,
            authorView = authorView,
            legacyPlayerView = playerView,
            bgView = bgView,
        )
        return true
    }

    private fun registerTrackedCard(
        host: ViewGroup,
        artView: ImageView,
        hideTarget: View,
        titleView: TextView?,
        authorView: TextView?,
        legacyPlayerView: ViewGroup?,
        bgView: View?,
    ) {
        val existing = synchronized(trackedCards) { trackedCards[host] }
        if (existing != null && existing.artViewRef.get() === artView) {
            if (enabled) applyOrClearCard(existing)
            return
        }
        if (existing != null) {
            teardownTrackedCard(existing)
        }

        val card = TrackedCard(
            hostRef = WeakReference(host),
            artViewRef = WeakReference(artView),
            hideTargetRef = WeakReference(hideTarget),
            titleViewRef = WeakReference(titleView),
            authorViewRef = WeakReference(authorView),
            legacyPlayerViewRef = WeakReference(legacyPlayerView),
            bgViewRef = WeakReference(bgView),
        )

        if (titleView != null) {
            val cardRef = WeakReference(card)
            val watcher = object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    if (cleanedUp || !enabled) return
                    val tracked = cardRef.get() ?: return
                    applyOrClearCard(tracked)
                }
            }
            card.textWatcher = watcher
            runCatching { titleView.addTextChangedListener(watcher) }
        }

        val cardRef = WeakReference(card)
        val layoutListener = View.OnLayoutChangeListener { _, l, t, r, b, oldL, oldT, oldR, oldB ->
            if (cleanedUp) return@OnLayoutChangeListener
            val tracked = cardRef.get() ?: return@OnLayoutChangeListener
            val hView = tracked.hostRef.get() ?: return@OnLayoutChangeListener
            val w = r - l
            val h = b - t
            val bgLayer = hView.findViewWithTag<View>(BG_LAYER_TAG)
            if (bgLayer != null && w > 0 && h > 0 && (bgLayer.width != w || bgLayer.height != h)) {
                bgLayer.measure(
                    View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY),
                )
                bgLayer.layout(0, 0, w, h)
                applyCornerOutline(bgLayer, hView, tracked.legacyPlayerViewRef.get() != null)
            }
            if ((w != oldR - oldL || h != oldB - oldT) && enabled) {
                applyOrClearCard(tracked)
            }
        }
        card.layoutListener = layoutListener
        runCatching { host.addOnLayoutChangeListener(layoutListener) }

        synchronized(trackedCards) {
            trackedCards[host] = card
            trackedCardsSnapshot = trackedCards.values.toTypedArray()
        }

        if (enabled) {
            applyOrClearCard(card)
        }
    }

    // ---- Rendering & Artwork Processing ----

    private fun scheduleRefreshAll(delayMs: Long) {
        mainHandler.removeCallbacks(refreshAllRunnable)
        mainHandler.postDelayed(refreshAllRunnable, delayMs)
    }

    private val refreshAllRunnable = Runnable {
        if (!cleanedUp) refreshAllCards()
    }

    private fun dispatchApplyOrClear(card: TrackedCard) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            applyOrClearCard(card)
        } else {
            val cardRef = WeakReference(card)
            mainHandler.post {
                val c = cardRef.get()
                if (!cleanedUp && c != null) applyOrClearCard(c)
            }
        }
    }

    private fun refreshAllCards() {
        val snapshot = trackedCardsSnapshot
        for (card in snapshot) {
            applyOrClearCard(card)
        }
    }

    private fun applyOrClearCard(card: TrackedCard) {
        if (cleanedUp) return
        val host = card.hostRef.get() ?: return
        val artView = card.artViewRef.get() ?: return

        if (!enabled) {
            clearCardBackdrop(card, removeLayer = true)
            return
        }

        if (card.isDefaultResource || isCardNotPlaying(card)) {
            clearCardBackdrop(card, removeLayer = false)
            return
        }

        val cw = host.width
        val ch = host.height
        if (cw <= 0 || ch <= 0) {
            if (!card.pendingLayoutPosted) {
                card.pendingLayoutPosted = true
                val cardRef = WeakReference(card)
                host.post {
                    val c = cardRef.get() ?: return@post
                    c.pendingLayoutPosted = false
                    if (!cleanedUp) applyOrClearCard(c)
                }
            }
            return
        }

        val rawBitmap = extractArtworkBitmap(artView.drawable)
        if (rawBitmap == null) {
            clearCardBackdrop(card, removeLayer = false)
            return
        }

        val sourceForMatch = if (trimBarsEnabled) trimBlackBarsCached(rawBitmap) else rawBitmap
        val upgraded = if (hiResEnabled) {
            val cachedRaw = card.lastRawBitmapRef.get()
            val cachedUpgraded = card.lastUpgradedBitmapRef.get()
            if (rawBitmap === cachedRaw && cachedUpgraded != null && !cachedUpgraded.isRecycled) {
                cachedUpgraded
            } else {
                val found = findHiResSessionBitmap(host.context, rawBitmap, sourceForMatch)
                if (rawBitmap !== cachedRaw) {
                    card.lastRawBitmapRef = WeakReference(rawBitmap)
                    card.lastUpgradedBitmapRef = WeakReference(found)
                } else if (found != null) {
                    card.lastUpgradedBitmapRef = WeakReference(found)
                }
                found
            }
        } else {
            null
        }
        val finalBitmap = if (upgraded != null) {
            if (trimBarsEnabled) trimBlackBarsCached(upgraded) else upgraded
        } else {
            sourceForMatch
        }

        val bgLayer = ensureBackdropLayer(host, card.bgViewRef.get()) ?: return
        val bgImage = bgLayer.getChildAt(0) as? ImageView ?: return
        val scrimView = bgLayer.getChildAt(1) ?: return

        applyCornerOutline(bgLayer, host, card.legacyPlayerViewRef.get() != null)
        if (bgLayer.width != cw || bgLayer.height != ch) {
            bgLayer.measure(
                View.MeasureSpec.makeMeasureSpec(cw, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(ch, View.MeasureSpec.EXACTLY),
            )
            bgLayer.layout(0, 0, cw, ch)
        }

        val prevShown = card.lastShownBitmapRef.get()
        if (prevShown !== finalBitmap || bgImage.drawable == null) {
            if (crossfadeEnabled &&
                bgLayer.visibility == View.VISIBLE &&
                prevShown != null &&
                !prevShown.isRecycled
            ) {
                // Always wrap the flat previous BitmapDrawable instead of nesting TransitionDrawables
                val prevDrawable = BitmapDrawable(host.resources, prevShown)
                val nextDrawable = BitmapDrawable(host.resources, finalBitmap)
                val transition = TransitionDrawable(arrayOf(prevDrawable, nextDrawable))
                // Keep the previous frame fully opaque underneath the incoming
                // one. Cross-fade mode fades both layers at once, briefly
                // lowering combined opacity and letting the native tile bleed
                // through as a bright pulse on every refresh.
                transition.isCrossFadeEnabled = false
                bgImage.setImageDrawable(transition)
                transition.startTransition(CROSSFADE_DURATION_MS)
            } else {
                bgImage.setImageBitmap(finalBitmap)
            }
            card.lastShownBitmapRef = WeakReference(finalBitmap)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (blurPercent > 0) {
                val radius = max(1f, (blurPercent / 100f) * MAX_BLUR_RADIUS_PX)
                bgImage.setRenderEffect(RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP))
            } else {
                bgImage.setRenderEffect(null)
            }
        }

        scrimView.background = createScrimDrawable(dimPercent)
        if (bgLayer.visibility != View.VISIBLE) {
            bgLayer.visibility = View.VISIBLE
            bgLayer.alpha = 1f
        }

        card.hideTargetRef.get()?.alpha = if (hideThumbnail) 0f else 1f
        applyLegacyContrastIfNeeded(card, active = true)
    }

    private fun clearCardBackdrop(card: TrackedCard, removeLayer: Boolean) {
        card.hideTargetRef.get()?.alpha = 1f
        card.lastShownBitmapRef = WeakReference(null)
        applyLegacyContrastIfNeeded(card, active = false)

        val host = card.hostRef.get() ?: return
        val bgLayer = host.findViewWithTag<View>(BG_LAYER_TAG) ?: return
        val bgImage = (bgLayer as? ViewGroup)?.getChildAt(0) as? ImageView
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            bgImage?.setRenderEffect(null)
        }
        bgImage?.setImageDrawable(null)
        if (removeLayer) {
            runCatching { host.removeView(bgLayer) }
        } else {
            bgLayer.visibility = View.GONE
        }
    }

    private fun teardownTrackedCard(card: TrackedCard) {
        clearCardBackdrop(card, removeLayer = true)
        card.hostRef.get()?.let { host ->
            card.layoutListener?.let { listener ->
                runCatching { host.removeOnLayoutChangeListener(listener) }
            }
        }
        card.titleViewRef.get()?.let { tv ->
            card.textWatcher?.let { watcher ->
                runCatching { tv.removeTextChangedListener(watcher) }
            }
        }
        card.layoutListener = null
        card.textWatcher = null
    }

    private fun ensureBackdropLayer(host: ViewGroup, legacyBgView: View?): FrameLayout? {
        val existing = host.findViewWithTag<View>(BG_LAYER_TAG)
        if (existing is FrameLayout) return existing

        val ctx = host.context
        val bgLayer = NoExpandBackdropLayout(ctx).apply {
            tag = BG_LAYER_TAG
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        val bgImage = ImageView(ctx).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            isClickable = false
            isFocusable = false
        }
        val scrimView = View(ctx).apply {
            isClickable = false
            isFocusable = false
        }
        bgLayer.addView(
            bgImage,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        bgLayer.addView(
            scrimView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )

        val insertIdx = if (legacyBgView != null) {
            val bgIdx = host.indexOfChild(legacyBgView)
            if (bgIdx >= 0) (bgIdx + 1).coerceAtMost(host.childCount) else 0
        } else {
            0
        }
        val lp = createMatchingLayoutParams(host)
        return runCatching {
            host.addView(bgLayer, insertIdx, lp)
            bgLayer
        }.getOrNull()
    }

    private fun applyCornerOutline(bgLayer: View, host: ViewGroup, isLegacyPlayer: Boolean) {
        if (cornerRadiusDp <= 0) {
            // Both MixCard `media_parent` (clipToOutline + Vivo fillet) and ControlCenterMediaPlayerView
            // (G2 superellipse drawChild clipPath) already clip children to the exact system tile radius.
            if (isLegacyPlayer || host.clipToOutline) {
                bgLayer.clipToOutline = false
                bgLayer.outlineProvider = ViewOutlineProvider.BACKGROUND
                return
            }
            val fallbackPx = detectCardCornerRadiusPx(host, 22f * host.resources.displayMetrics.density)
            setRoundOutline(bgLayer, fallbackPx)
            return
        }
        val customPx = cornerRadiusDp * host.resources.displayMetrics.density
        setRoundOutline(bgLayer, customPx)
    }

    private fun setRoundOutline(view: View, radiusPx: Float) {
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                outline.setRoundRect(0, 0, v.width, v.height, radiusPx)
            }
        }
        view.clipToOutline = true
        view.invalidateOutline()
    }

    private fun detectCardCornerRadiusPx(host: ViewGroup, fallbackPx: Float): Float {
        val bg = host.background
        if (bg is GradientDrawable) {
            val r = runCatching { bg.cornerRadius }.getOrDefault(0f)
            if (r > 4f) return r
        }
        return fallbackPx
    }

    private fun applyLegacyContrastIfNeeded(card: TrackedCard, active: Boolean) {
        if (card.legacyPlayerViewRef.get() == null) return
        val titleTv = card.titleViewRef.get()
        val authorTv = card.authorViewRef.get()
        if (!active) {
            if (card.contrastOverridden) {
                card.savedTitleColors?.let { titleTv?.setTextColor(it) }
                card.savedAuthorColors?.let { authorTv?.setTextColor(it) }
                card.savedTitleColors = null
                card.savedAuthorColors = null
                card.contrastOverridden = false
            }
            return
        }
        if (titleTv != null && !card.contrastOverridden) {
            val lum = colorLuminance(titleTv.currentTextColor)
            if (lum < 0.45f) {
                card.savedTitleColors = titleTv.textColors
                card.savedAuthorColors = authorTv?.textColors
                titleTv.setTextColor(Color.WHITE)
                authorTv?.setTextColor(COLOR_WHITE_MUTED)
                card.contrastOverridden = true
            }
        }
    }

    private fun isCardNotPlaying(card: TrackedCard): Boolean {
        val legacy = card.legacyPlayerViewRef.get()
        if (legacy != null) {
            val noMusic = readField(legacy, "noMusicPlaying") as? Boolean
            if (noMusic == true) return true
            val defaultDrawable = readField(legacy, "defaultAlbumImg") as? Drawable
            val curDrawable = card.artViewRef.get()?.drawable
            if (defaultDrawable != null && curDrawable === defaultDrawable) return true
        }
        val title = card.titleViewRef.get()?.text?.toString()?.trim()?.lowercase(Locale.US).orEmpty()
        if (title.isNotEmpty() && title in NOT_PLAYING_TEXTS) return true
        return false
    }

    // ---- MediaSession Hi-Res Art & 4:3 Black Bar Trimmer ----

    private fun ensureMediaSessionsRegistered(context: Context) {
        if (sessionsListenerRegistered || cleanedUp) return
        val msm = mediaSessionManager ?: runCatching {
            context.applicationContext.getSystemService(MediaSessionManager::class.java)
        }.getOrNull().also { mediaSessionManager = it } ?: return

        sessionsListenerRegistered = true
        runCatching {
            msm.addOnActiveSessionsChangedListener(sessionsChangedListener, null, mainHandler)
            updateRegisteredControllers(msm.getActiveSessions(null))
        }.onFailure {
            sessionsListenerRegistered = false
        }
    }

    private fun rebindMediaSessions() {
        val msm = mediaSessionManager ?: return
        val list = runCatching { msm.getActiveSessions(null) }.getOrNull()
        updateRegisteredControllers(list)
    }

    private fun updateRegisteredControllers(controllers: List<MediaController>?) {
        synchronized(activeControllers) {
            for (c in activeControllers) {
                runCatching { c.unregisterCallback(mediaControllerCallback) }
            }
            activeControllers.clear()
            if (cleanedUp || controllers.isNullOrEmpty()) return
            for (c in controllers) {
                if (runCatching { c.registerCallback(mediaControllerCallback, mainHandler) }.isSuccess) {
                    activeControllers.add(c)
                }
            }
        }
    }

    private fun unregisterMediaSessions() {
        synchronized(activeControllers) {
            for (c in activeControllers) {
                runCatching { c.unregisterCallback(mediaControllerCallback) }
            }
            activeControllers.clear()
        }
        if (sessionsListenerRegistered) {
            runCatching { mediaSessionManager?.removeOnActiveSessionsChangedListener(sessionsChangedListener) }
            sessionsListenerRegistered = false
        }
        mediaSessionManager = null
    }

    private fun findHiResSessionBitmap(
        context: Context,
        rawThumb: Bitmap,
        trimmedThumb: Bitmap,
    ): Bitmap? {
        val msm = mediaSessionManager ?: runCatching {
            context.applicationContext.getSystemService(MediaSessionManager::class.java)
        }.getOrNull().also { mediaSessionManager = it } ?: return null

        val sessions = runCatching { msm.getActiveSessions(null) }.getOrNull() ?: return null
        var best: Bitmap? = null
        val sorted = sessions.sortedByDescending {
            val st = it.playbackState?.state
            if (st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING) 1 else 0
        }
        for (ctrl in sorted) {
            val md = runCatching { ctrl.metadata }.getOrNull() ?: continue
            val candidate = pickLargestMetadataBitmap(md) ?: continue
            if (candidate.isRecycled) continue
            if (candidate.width <= rawThumb.width && candidate.height <= rawThumb.height) continue
            val compareCandidate = if (trimBarsEnabled) trimBlackBarsCached(candidate) else candidate
            if (bitmapsLookSimilar(compareCandidate, trimmedThumb)) {
                if (best == null || candidate.width * candidate.height > best.width * best.height) {
                    best = candidate
                }
            }
        }
        return best
    }

    private fun pickLargestMetadataBitmap(md: MediaMetadata): Bitmap? {
        val candidates = listOfNotNull(
            md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART),
            md.getBitmap(MediaMetadata.METADATA_KEY_ART),
            md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON),
        ).filter { !it.isRecycled && it.width >= MIN_ART_PX && it.height >= MIN_ART_PX }
        return candidates.maxByOrNull { it.width * it.height }
    }

    private fun trimBlackBarsCached(source: Bitmap): Bitmap {
        if (source.isRecycled) return source
        trimCache[source]?.let { cached ->
            if (!cached.isRecycled) return cached
        }
        val trimmed = trimBlackBars(source)
        trimCache[source] = trimmed
        return trimmed
    }

    private fun trimBlackBars(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        // Only trim 4:3 letterboxed thumbnails (e.g. YouTube hqdefault 480x360)
        if (h < MIN_TRIM_HEIGHT_PX || abs(w * 3 - h * 4) > w / 10) return source
        val bar = h / 8
        if (bar < 4 || h - (bar + 1) * 2 < 24) return source

        val readable = ensureReadableSoftwareBitmap(source) ?: return source
        val allocatedCopy = readable !== source
        try {
            for (i in 1..7) {
                val x = (w * i) / 8
                if (!isNearBlack(readable.getPixel(x, 1))) return source
                if (!isNearBlack(readable.getPixel(x, bar - 3))) return source
                if (!isNearBlack(readable.getPixel(x, h - 2))) return source
                if (!isNearBlack(readable.getPixel(x, h - bar + 2))) return source
            }
            val y = bar + 1
            return runCatching {
                Bitmap.createBitmap(readable, 0, y, w, h - y * 2)
            }.getOrDefault(source)
        } finally {
            if (allocatedCopy && !readable.isRecycled) {
                readable.recycle()
            }
        }
    }

    private fun bitmapsLookSimilar(a: Bitmap, b: Bitmap): Boolean {
        if (a.isRecycled || b.isRecycled || a.width < 8 || a.height < 8 || b.width < 8 || b.height < 8) {
            return false
        }
        val readA = ensureReadableSoftwareBitmap(a) ?: return false
        val readB = ensureReadableSoftwareBitmap(b) ?: run {
            if (readA !== a && !readA.isRecycled) readA.recycle()
            return false
        }
        try {
            var totalDiff = 0
            for (ix in 1..3) {
                val ax = (readA.width * ix) / 4
                val bx = (readB.width * ix) / 4
                for (iy in 1..3) {
                    val pa = readA.getPixel(ax, (readA.height * iy) / 4)
                    val pb = readB.getPixel(bx, (readB.height * iy) / 4)
                    totalDiff += abs(Color.red(pa) - Color.red(pb)) +
                        abs(Color.green(pa) - Color.green(pb)) +
                        abs(Color.blue(pa) - Color.blue(pb))
                }
            }
            return totalDiff <= HIRES_COLOR_DIFF_THRESHOLD
        } catch (_: Throwable) {
            return false
        } finally {
            if (readA !== a && !readA.isRecycled) readA.recycle()
            if (readB !== b && !readB.isRecycled) readB.recycle()
        }
    }

    private fun extractArtworkBitmap(drawable: Drawable?): Bitmap? {
        if (drawable == null ||
            drawable is ColorDrawable ||
            drawable is GradientDrawable ||
            drawable is VectorDrawable ||
            drawable is RippleDrawable ||
            drawable is AnimatedVectorDrawable
        ) {
            return null
        }
        if (drawable is BitmapDrawable) {
            val bmp = drawable.bitmap
            return if (isValidArtworkBitmap(bmp)) bmp else null
        }
        if (drawable is LayerDrawable) {
            for (i in drawable.numberOfLayers - 1 downTo 0) {
                extractArtworkBitmap(drawable.getDrawable(i))?.let { return it }
            }
            return null
        }
        val reflected = runCatching {
            val m = drawable.javaClass.getMethod("getBitmap")
            m.invoke(drawable) as? Bitmap
        }.getOrNull()
        if (reflected != null && isValidArtworkBitmap(reflected)) return reflected

        val w = drawable.intrinsicWidth
        val h = drawable.intrinsicHeight
        if (w >= 64 && h >= 64) {
            val tw = min(w, 512)
            val th = min(h, 512)
            return runCatching {
                val bmp = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                drawable.setBounds(0, 0, tw, th)
                drawable.draw(canvas)
                if (isValidArtworkBitmap(bmp)) {
                    bmp
                } else {
                    bmp.recycle()
                    null
                }
            }.getOrNull()
        }
        return null
    }

    private fun isValidArtworkBitmap(bmp: Bitmap?): Boolean {
        if (bmp == null || bmp.isRecycled || bmp.width < MIN_ART_PX || bmp.height < MIN_ART_PX) {
            return false
        }
        val readable = ensureReadableSoftwareBitmap(bmp) ?: return true
        val allocatedCopy = readable !== bmp
        return try {
            var transparentCount = 0
            val w = readable.width
            val h = readable.height
            for (ix in 1..5) {
                val x = (w * ix) / 6
                for (iy in 1..5) {
                    if (Color.alpha(readable.getPixel(x, (h * iy) / 6)) < 128) {
                        transparentCount++
                        if (transparentCount >= 10) return false
                    }
                }
            }
            true
        } catch (_: Throwable) {
            true
        } finally {
            if (allocatedCopy && !readable.isRecycled) readable.recycle()
        }
    }

    private fun ensureReadableSoftwareBitmap(source: Bitmap): Bitmap? {
        if (source.isRecycled) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && source.config == Bitmap.Config.HARDWARE) {
            return runCatching { source.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()
        }
        return source
    }

    private fun createScrimDrawable(dimPct: Int): Drawable {
        val base = dimPct.coerceIn(0, 90) / 100f
        val topA = clampAlpha(0.50f * base)
        val midA = clampAlpha(0.85f * base)
        val botA = clampAlpha(1.20f * base)
        return GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.argb(topA, 0, 0, 0),
                Color.argb(midA, 0, 0, 0),
                Color.argb(botA, 0, 0, 0),
            ),
        )
    }

    // ---- View & Reflection Helpers ----

    private fun findTrackedForArtView(snapshot: Array<TrackedCard>, iv: ImageView): TrackedCard? {
        for (entry in snapshot) {
            if (entry.artViewRef.get() === iv) return entry
        }
        return null
    }

    private fun findBestHostAncestor(artView: View, boundary: ViewGroup): ViewGroup {
        var cur: View? = artView.parent as? View
        var candidate: ViewGroup = boundary
        var depth = 0
        while (cur is ViewGroup && depth < 5) {
            if (cur === boundary) return candidate
            val name = getViewEntryName(cur)
            if (name == "media_parent" || name == "mix_music_container") return cur
            candidate = cur
            cur = cur.parent as? View
            depth++
        }
        return boundary
    }

    private fun createMatchingLayoutParams(parent: ViewGroup): ViewGroup.LayoutParams {
        val lp = runCatching {
            val m = ViewGroup::class.java.getDeclaredMethod("generateDefaultLayoutParams")
            m.isAccessible = true
            m.invoke(parent) as? ViewGroup.LayoutParams
        }.getOrNull() ?: ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
        lp.width = ViewGroup.LayoutParams.MATCH_PARENT
        lp.height = ViewGroup.LayoutParams.MATCH_PARENT
        if (lp is ViewGroup.MarginLayoutParams) {
            lp.setMargins(0, 0, 0, 0)
        }
        return lp
    }

    private fun getWindowManagerViews(): List<View> = runCatching {
        val wmgCls = Class.forName("android.view.WindowManagerGlobal")
        val wmg = wmgCls.getMethod("getInstance").invoke(null) ?: return@runCatching emptyList()
        val f = wmgCls.getDeclaredField("mViews").apply { isAccessible = true }
        val raw = f.get(wmg)
        when (raw) {
            is List<*> -> synchronized(raw) { raw.filterIsInstance<View>() }
            is Array<*> -> raw.filterIsInstance<View>()
            else -> emptyList()
        }
    }.getOrDefault(emptyList())

    private fun findViewByIdName(root: View, targetName: String): View? {
        if (getViewEntryName(root) == targetName) return root
        if (root !is ViewGroup) return null
        val n = root.childCount
        for (i in 0 until n) {
            val child = root.getChildAt(i) ?: continue
            findViewByIdName(child, targetName)?.let { return it }
        }
        return null
    }

    private fun getViewEntryName(v: View): String {
        val id = v.id
        if (id == View.NO_ID || id == 0) return ""
        return try {
            v.resources.getResourceEntryName(id)
        } catch (_: Resources.NotFoundException) {
            ""
        } catch (_: Throwable) {
            ""
        }
    }

    private fun loadClass(cl: ClassLoader, name: String): Class<*>? =
        runCatching { Class.forName(name, false, cl) }.getOrNull()

    private fun findMethodNoArgs(cls: Class<*>, name: String): java.lang.reflect.Method? {
        var cur: Class<*>? = cls
        while (cur != null && cur != Any::class.java) {
            cur.declaredMethods.firstOrNull { it.name == name && it.parameterCount == 0 }?.let { return it }
            cur = cur.superclass
        }
        return null
    }

    private fun readField(target: Any, name: String): Any? = runCatching {
        findField(target.javaClass, name)?.get(target)
    }.getOrNull()

    private fun findField(cls: Class<*>, name: String): Field? {
        var cur: Class<*>? = cls
        while (cur != null && cur != Any::class.java) {
            runCatching { cur.getDeclaredField(name) }.getOrNull()?.let { f ->
                f.isAccessible = true
                return f
            }
            cur = cur.superclass
        }
        return null
    }

    private fun isNearBlack(pixel: Int): Boolean = (pixel and 0x00E0E0E0) == 0

    private fun clampAlpha(fraction: Float): Int = (255f * fraction).roundToInt().coerceIn(0, 235)

    private fun colorLuminance(color: Int): Float =
        (0.299f * Color.red(color) + 0.587f * Color.green(color) + 0.114f * Color.blue(color)) / 255f

    companion object {
        private const val TAG = "OriginHooks/CcMediaFill"
        private const val BG_LAYER_TAG = "originhooks_cc_media_art_fill_bg"

        private const val CLASS_MIX_MUSIC_CONTAINER =
            "com.vivo.systemuiplugin.systemui.vivoqscenter.view.VivoQsMixMusicContainer"
        private const val CLASS_LEGACY_MEDIA_PLAYER_VIEW =
            "com.vivo.systemuiplugin.systemui.qs.music.ControlCenterMediaPlayerView"
        private const val CLASS_SUPER_QS_CUSTOM_TILE =
            "com.vivo.systemuiplugin.systemui.vivoqscenter.view.VivoSuperQSTileCustomViewImpl"

        private const val MIN_ART_PX = 48
        private const val MIN_TRIM_HEIGHT_PX = 40
        private const val CROSSFADE_DURATION_MS = 280
        private const val MAX_BLUR_RADIUS_PX = 36f
        private const val HIRES_COLOR_DIFF_THRESHOLD = 1500
        private const val COLOR_WHITE_MUTED = 0xCCFFFFFF.toInt()

        private val NOT_PLAYING_TEXTS = setOf(
            "not playing",
            "nothing playing",
            "no media",
            "no music",
            "未播放",
            "未在播放",
            "未有播放",
            "暂无播放",
            "暂未播放",
            "chưa phát",
            "chưa phát nhạc",
            "không phát",
            "không phát nhạc",
            "đang không phát",
            "не воспроизводится",
            "нет медиа",
            "tiada media",
            "tidak dimainkan",
            "click to authorize",
            "点击授权",
        )
    }
}
