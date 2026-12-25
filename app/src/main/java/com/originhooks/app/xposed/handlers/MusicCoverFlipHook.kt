package com.originhooks.app.xposed.handlers

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateInterpolator
import android.view.animation.LinearInterpolator
import android.widget.ImageView
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow

/**
 * 3D Y-axis album cover flip animation with damped spring settle when switching tracks
 * in the expanded Origin Island music card (verified on OriginOS 5, 6 & 7).
 */
class MusicCoverFlipHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_MUSIC_COVER_FLIP)

    private val hookedLoaders = Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap<ClassLoader, Boolean>()))
    private val hookedClasses = Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap<Class<*>, Boolean>()))

    @Volatile private var currentCoverRef: WeakReference<ImageView>? = null
    @Volatile private var currentWidgetRef: WeakReference<View>? = null
    @Volatile private var lastKnownTrackKey: String? = null
    @Volatile private var islandOpenTime: Long = 0L
    @Volatile private var islandExpanded: Boolean = false
    @Volatile private var flipState: Int = STATE_IDLE
    @Volatile private var pendingDirection: Int = 0
    @Volatile private var pendingBitmap: Bitmap? = null
    @Volatile private var pendingDrawable: Drawable? = null
    @Volatile private var pendingResId: Int = 0
    @Volatile private var hasPendingCover: Boolean = false
    @Volatile private var applyingPendingCover: Boolean = false
    @Volatile private var safetyTimeoutRunnable: Runnable? = null
    @Volatile private var exitAnimator: ValueAnimator? = null
    @Volatile private var enterAnimator: ValueAnimator? = null

    private fun isEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(enabledKey, false) == true
    }.getOrDefault(false)

    fun install(classLoader: ClassLoader?) {
        if (classLoader == null || !hookedLoaders.add(classLoader)) return
        var hooked = 0

        hookImageViewSetters(ImageView::class.java)

        runCatching {
            val widgetCls = Class.forName(CLASS_ISLAND_MUSIC_WIDGET, false, classLoader)
            hooked += hookIslandMusicWidget(widgetCls)
            // Dynamically discover inner listener & Glide target classes across OS 5, OS 6 & OS 7
            for (inner in widgetCls.declaredClasses) {
                hooked += hookInnerClassIfRelevant(inner)
            }
        }

        for (panelName in CLASS_MUSIC_CONTROL_PANELS) {
            runCatching {
                val panelCls = Class.forName(panelName, false, classLoader)
                hooked += hookControlPanel(panelCls)
            }
        }

        // SystemUIPlugin side: discover remote IslandMusicWidget instances via RemoteMusicManager
        runCatching {
            val remoteMgr = Class.forName(CLASS_REMOTE_MUSIC_MANAGER, false, classLoader)
            if (hookedClasses.add(remoteMgr)) {
                remoteMgr.declaredMethods.filter { it.name == "getIslandMusicWidget" }.forEach { m ->
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            val v = res as? View
                            if (v != null) {
                                currentWidgetRef = WeakReference(v)
                                hookIslandMusicWidget(v.javaClass)
                                for (inner in v.javaClass.declaredClasses) {
                                    hookInnerClassIfRelevant(inner)
                                }
                            }
                            res
                        }
                    hooked++
                }
            }
        }

        if (hooked > 0) {
            module.log(Log.INFO, TAG, "Installed 3D music cover flip hooks ($hooked)")
        }
    }

    fun cleanupForHotReload() {
        cancelActiveAnimators()
        val cover = currentCoverRef?.get()
        safetyTimeoutRunnable?.let { cover?.removeCallbacks(it) }
        safetyTimeoutRunnable = null
        flipState = STATE_IDLE
        pendingBitmap = null
        pendingDrawable = null
        pendingResId = 0
        hasPendingCover = false
    }

    private fun hookIslandMusicWidget(cls: Class<*>): Int {
        if (!hookedClasses.add(cls)) return 0
        var count = 0

        runCatching {
            val mNext = cls.getDeclaredMethod("onPlayNextClicked").apply { isAccessible = true }
            module.hook(mNext)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    handleButtonTrackSwitch(chain.thisObject, 1)
                    chain.proceed()
                }
            count++
        }

        runCatching {
            val mPrev = cls.getDeclaredMethod("onPlayPrevClicked").apply { isAccessible = true }
            module.hook(mPrev)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    handleButtonTrackSwitch(chain.thisObject, -1)
                    chain.proceed()
                }
            count++
        }

        runCatching {
            val mAlbum = cls.getDeclaredMethod("updateAlbumPath", String::class.java).apply { isAccessible = true }
            module.hook(mAlbum)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    onTrackOrAlbumChanged(chain.thisObject, chain.getArg(0) as? String)
                    chain.proceed()
                }
            count++
        }

        runCatching {
            val mShow = cls.getDeclaredMethod(
                "onMusicCardShowingStateChange",
                Boolean::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
            ).apply { isAccessible = true }
            module.hook(mShow)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val res = chain.proceed()
                    val shown = chain.getArg(0) as? Boolean ?: false
                    if (shown) onIslandCardOpened(chain.thisObject) else resetFlipState(chain.thisObject)
                    res
                }
            count++
        }

        runCatching {
            val mInit = cls.getDeclaredMethod("initView").apply { isAccessible = true }
            module.hook(mInit)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val res = chain.proceed()
                    val widget = chain.thisObject
                    (getObjField(widget, "albumImageView") as? ImageView)?.let { iv ->
                        currentCoverRef = WeakReference(iv)
                        hookImageViewSetters(iv.javaClass)
                    }
                    (getObjField(widget, "trackNameText") as? View)?.let { tv ->
                        hookTrackNameSetText(tv.javaClass)
                    }
                    res
                }
            count++
        }

        return count
    }

    private fun hookTrackNameSetText(tvCls: Class<*>) {
        if (!hookedClasses.add(tvCls)) return
        runCatching {
            val mSetText = findMethod(tvCls, "setText", CharSequence::class.java) ?: return
            module.hook(mSetText)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val res = chain.proceed()
                    val parentWidget = findParentWidget(chain.thisObject as? View)
                    if (parentWidget != null) {
                        onTrackOrAlbumChanged(parentWidget, null)
                    }
                    res
                }
        }
    }

    private fun hookInnerClassIfRelevant(cls: Class<*>): Int {
        if (!hookedClasses.add(cls)) return 0
        var count = 0
        for (m in cls.declaredMethods) {
            when {
                m.name == "onPlayNextClicked" && m.parameterCount == 0 -> {
                    m.isAccessible = true
                    runCatching {
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                handleButtonTrackSwitch(getOuterIslandWidget(chain.thisObject), 1)
                                chain.proceed()
                            }
                        count++
                    }
                }
                m.name == "onPlayPrevClicked" && m.parameterCount == 0 -> {
                    m.isAccessible = true
                    runCatching {
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                handleButtonTrackSwitch(getOuterIslandWidget(chain.thisObject), -1)
                                chain.proceed()
                            }
                        count++
                    }
                }
                // Glide target callback taking a single Bitmap (e.g. OS7 $h.d(Bitmap))
                m.parameterCount == 1 && m.parameterTypes[0] == Bitmap::class.java -> {
                    m.isAccessible = true
                    runCatching {
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val bmp = chain.getArg(0) as? Bitmap
                                val cover = currentCoverRef?.get()
                                if (cover != null && handleIncomingCover(cover, bmp, null, 0)) {
                                    return@intercept null
                                }
                                chain.proceed()
                            }
                        count++
                    }
                }
            }
        }
        return count
    }

    private fun hookControlPanel(cls: Class<*>): Int {
        if (!hookedClasses.add(cls)) return 0
        var count = 0
        for (m in cls.declaredMethods) {
            if (m.name == "onNextItemClick") {
                m.isAccessible = true
                runCatching {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            handleButtonTrackSwitch(findParentWidget(chain.thisObject as? View), 1)
                            chain.proceed()
                        }
                    count++
                }
            } else if (m.name == "onPreItemClick") {
                m.isAccessible = true
                runCatching {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            handleButtonTrackSwitch(findParentWidget(chain.thisObject as? View), -1)
                            chain.proceed()
                        }
                    count++
                }
            }
        }
        return count
    }

    private fun hookImageViewSetters(cls: Class<*>) {
        if (!hookedClasses.add(cls)) return
        runCatching {
            val mBmp = cls.getDeclaredMethod("setImageBitmap", Bitmap::class.java).apply { isAccessible = true }
            module.hook(mBmp)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (handleIncomingCover(chain.thisObject, chain.getArg(0) as? Bitmap, null, 0)) {
                        return@intercept null
                    }
                    chain.proceed()
                }
        }
        runCatching {
            val mDrw = cls.getDeclaredMethod("setImageDrawable", Drawable::class.java).apply { isAccessible = true }
            module.hook(mDrw)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (handleIncomingCover(chain.thisObject, null, chain.getArg(0) as? Drawable, 0)) {
                        return@intercept null
                    }
                    chain.proceed()
                }
        }
        runCatching {
            val mRes = cls.getDeclaredMethod("setImageResource", Int::class.javaPrimitiveType).apply { isAccessible = true }
            module.hook(mRes)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val resId = chain.getArg(0) as? Int ?: 0
                    if (handleIncomingCover(chain.thisObject, null, null, resId)) {
                        return@intercept null
                    }
                    chain.proceed()
                }
        }
    }

    private fun handleButtonTrackSwitch(widgetObj: Any?, direction: Int) {
        if (widgetObj == null || !isEnabled()) return
        runCatching {
            val view = widgetObj as? View ?: return
            currentWidgetRef = WeakReference(view)
            val cover = getCoverView(widgetObj) ?: return
            currentCoverRef = WeakReference(cover)
            pendingDirection = direction
            start3DFlipWithWobble(cover, direction)
        }
    }

    private fun handleIncomingCover(target: Any?, bmp: Bitmap?, drw: Drawable?, resId: Int): Boolean {
        if (applyingPendingCover) return false
        val cover = currentCoverRef?.get() ?: return false
        if (target !== cover) return false
        return when (flipState) {
            STATE_EXITING -> {
                pendingBitmap = bmp
                pendingDrawable = drw
                pendingResId = resId
                hasPendingCover = true
                true
            }
            STATE_WAITING_AT_90 -> {
                pendingBitmap = bmp
                pendingDrawable = drw
                pendingResId = resId
                hasPendingCover = true
                cover.post { applyPendingCoverAndLaunchEnter() }
                true
            }
            else -> false
        }
    }

    private fun onIslandCardOpened(widgetObj: Any?) {
        islandExpanded = true
        islandOpenTime = SystemClock.uptimeMillis()
        pendingDirection = 0
        lastKnownTrackKey = getTrackKey(widgetObj)
        if (widgetObj is View) {
            currentWidgetRef = WeakReference(widgetObj)
        }
        resetFlipState(widgetObj)
    }

    private fun onTrackOrAlbumChanged(widgetObj: Any?, albumPath: String?) {
        if (widgetObj == null || !isEnabled()) return
        runCatching {
            var key = getTrackKey(widgetObj)
            if (!albumPath.isNullOrEmpty()) key = "$key|||p:$albumPath"
            if (lastKnownTrackKey == null) {
                lastKnownTrackKey = key
                return
            }
            if (key == lastKnownTrackKey) return
            lastKnownTrackKey = key
            if (flipState == STATE_IDLE) {
                val now = SystemClock.uptimeMillis()
                if (!islandExpanded || now - islandOpenTime < 3_500L) return
                if (!isWidgetExpandedAndVisible(widgetObj)) return
                val cover = getCoverView(widgetObj) ?: return
                start3DFlipWithWobble(cover, 1)
            }
        }
    }

    private fun start3DFlipWithWobble(imageView: ImageView, direction: Int) {
        imageView.post {
            runCatching {
                cancelActiveAnimators()
                safetyTimeoutRunnable?.let { imageView.removeCallbacks(it) }
                safetyTimeoutRunnable = null

                val density = imageView.resources.displayMetrics.density.takeIf { it > 0f } ?: 1f
                imageView.cameraDistance = density * 4800f
                imageView.rotation = 0f
                (imageView.parent as? ViewGroup)?.let { p ->
                    p.clipChildren = false
                    p.clipToPadding = false
                }
                if (imageView.width > 0 && imageView.height > 0) {
                    imageView.pivotX = imageView.width * 0.5f
                    imageView.pivotY = imageView.height * 0.5f
                }

                currentCoverRef = WeakReference(imageView)
                pendingDirection = direction
                pendingBitmap = null
                pendingDrawable = null
                pendingResId = 0
                hasPendingCover = false
                flipState = STATE_EXITING

                val targetAngle = (if (direction <= 0) -1f else 1f) * 90f
                val anim = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 200L
                    interpolator = AccelerateInterpolator(1.2f)
                    addUpdateListener { va ->
                        val t = va.animatedValue as Float
                        imageView.rotationY = targetAngle * t
                        val scale = 1f - 0.08f * t
                        imageView.scaleX = scale
                        imageView.scaleY = scale
                        imageView.alpha = 1f - 0.15f * t
                    }
                    addListener(object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            exitAnimator = null
                            imageView.rotationY = targetAngle
                            if (hasPendingCover) {
                                applyPendingCoverAndLaunchEnter()
                                return
                            }
                            flipState = STATE_WAITING_AT_90
                            val timeout = Runnable {
                                if (flipState == STATE_WAITING_AT_90) {
                                    applyPendingCoverAndLaunchEnter()
                                }
                            }
                            safetyTimeoutRunnable = timeout
                            imageView.postDelayed(timeout, 900L)
                        }
                    })
                }
                exitAnimator = anim
                anim.start()
            }
        }
    }

    private fun applyPendingCoverAndLaunchEnter() {
        val cover = currentCoverRef?.get()
        if (cover == null) {
            flipState = STATE_IDLE
            return
        }
        safetyTimeoutRunnable?.let { cover.removeCallbacks(it) }
        safetyTimeoutRunnable = null

        applyingPendingCover = true
        try {
            when {
                pendingBitmap != null -> cover.setImageBitmap(pendingBitmap)
                pendingDrawable != null -> cover.setImageDrawable(pendingDrawable)
                pendingResId != 0 -> cover.setImageResource(pendingResId)
            }
        } catch (_: Throwable) {
        } finally {
            applyingPendingCover = false
            pendingBitmap = null
            pendingDrawable = null
            pendingResId = 0
            hasPendingCover = false
        }

        val dirSign = if (pendingDirection != 0 && pendingDirection <= 0) -1f else 1f
        completeEnterWithWobble(cover, -dirSign * 90f)
    }

    private fun completeEnterWithWobble(imageView: ImageView, startAngle: Float) {
        imageView.post {
            runCatching {
                flipState = STATE_ENTERING
                imageView.rotationY = startAngle
                imageView.rotation = 0f
                imageView.scaleX = 0.92f
                imageView.scaleY = 0.92f
                imageView.alpha = 0.85f

                val overshoot = -startAngle * 0.052f
                val anim = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 340L
                    interpolator = LinearInterpolator()
                    addUpdateListener { va ->
                        val t = va.animatedValue as Float
                        val angle: Float
                        val scale: Float
                        val alpha: Float
                        if (t < 0.45f) {
                            val p = 1f - (1f - t / 0.45f).toDouble().pow(2.2).toFloat()
                            angle = overshoot * p + (1f - p) * startAngle
                            scale = 0.92f + 0.10f * p
                            alpha = 0.85f + 0.15f * p
                        } else {
                            val d = (t - 0.45f) / 0.55f
                            val decay = exp(-4.5 * d).toFloat()
                            angle = (cos(2.2 * d * Math.PI) * overshoot * decay).toFloat()
                            scale = 1f + (decay * 0.02f * cos(d * 2.5 * Math.PI).toFloat())
                            alpha = 1f
                        }
                        imageView.rotationY = angle
                        imageView.rotation = 0f
                        imageView.scaleX = scale
                        imageView.scaleY = scale
                        imageView.alpha = alpha
                    }
                    addListener(object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            enterAnimator = null
                            flipState = STATE_IDLE
                            imageView.rotationY = 0f
                            imageView.rotation = 0f
                            imageView.scaleX = 1f
                            imageView.scaleY = 1f
                            imageView.alpha = 1f
                        }
                    })
                }
                enterAnimator = anim
                anim.start()
            }.onFailure {
                flipState = STATE_IDLE
            }
        }
    }

    private fun resetFlipState(widgetObj: Any?) {
        runCatching {
            cancelActiveAnimators()
            safetyTimeoutRunnable?.let { currentCoverRef?.get()?.removeCallbacks(it) }
            safetyTimeoutRunnable = null
            getCoverView(widgetObj)?.let { iv ->
                iv.rotationY = 0f
                iv.rotation = 0f
                iv.scaleX = 1f
                iv.scaleY = 1f
                iv.alpha = 1f
            }
            flipState = STATE_IDLE
            pendingBitmap = null
            pendingDrawable = null
            pendingResId = 0
            hasPendingCover = false
            pendingDirection = 0
        }
    }

    private fun cancelActiveAnimators() {
        exitAnimator?.cancel()
        exitAnimator = null
        enterAnimator?.cancel()
        enterAnimator = null
    }

    private fun isWidgetExpandedAndVisible(widgetObj: Any?): Boolean {
        val view = widgetObj as? View ?: return false
        if (!view.isShown || view.visibility != View.VISIBLE) return false
        val mIsShow = getObjField(widgetObj, "mIsShow") as? Boolean
        return mIsShow == null || mIsShow
    }

    private fun getCoverView(widgetObj: Any?): ImageView? {
        if (widgetObj == null) return currentCoverRef?.get()
        (getObjField(widgetObj, "albumImageView") as? ImageView)?.let {
            currentCoverRef = WeakReference(it)
            return it
        }
        return currentCoverRef?.get()
    }

    private fun getTrackKey(widgetObj: Any?): String {
        if (widgetObj == null) return ""
        val track = getObjField(widgetObj, "mTrackName") as? String ?: ""
        val artist = getObjField(widgetObj, "mArtistName") as? String ?: ""
        val path = getObjField(widgetObj, "albumImagePath") as? String ?: ""
        val id = getObjField(widgetObj, "mMusicId") as? String ?: ""
        return "$track:::$artist:::$path:::$id"
    }

    private fun findParentWidget(view: View?): Any? {
        if (view == null) return currentWidgetRef?.get()
        var p = view.parent
        while (p != null) {
            if (p.javaClass.name.contains("IslandMusicWidget")) return p
            p = p.parent
        }
        return currentWidgetRef?.get()
    }

    private fun getOuterIslandWidget(innerObj: Any?): Any? {
        if (innerObj == null) return currentWidgetRef?.get()
        for (f in innerObj.javaClass.declaredFields) {
            if (f.type.name.contains("IslandMusicWidget")) {
                f.isAccessible = true
                runCatching { f.get(innerObj) }.getOrNull()?.let { return it }
            }
        }
        return currentWidgetRef?.get()
    }

    private fun findField(cls: Class<*>, name: String): Field? {
        var cur: Class<*>? = cls
        while (cur != null) {
            runCatching { return cur.getDeclaredField(name).apply { isAccessible = true } }
            cur = cur.superclass
        }
        return null
    }

    private fun findMethod(cls: Class<*>, name: String, vararg params: Class<*>) = run {
        var cur: Class<*>? = cls
        var found: java.lang.reflect.Method? = null
        while (cur != null && found == null) {
            found = runCatching { cur.getDeclaredMethod(name, *params).apply { isAccessible = true } }.getOrNull()
            cur = cur.superclass
        }
        found
    }

    private fun getObjField(target: Any?, name: String): Any? =
        if (target == null) null else runCatching { findField(target.javaClass, name)?.get(target) }.getOrNull()

    companion object {
        private const val TAG = "OriginHooks/MusicCoverFlip"
        private const val CLASS_ISLAND_MUSIC_WIDGET =
            "com.vivo.musicwidgetmix.view.steep.island.IslandMusicWidget"
        private const val CLASS_REMOTE_MUSIC_MANAGER =
            "com.vivo.island.music.RemoteMusicManager"
        private val CLASS_MUSIC_CONTROL_PANELS = arrayOf(
            "com.vivo.musicwidgetmix.view.MusicControlPanelView",
            "com.vivo.musicwidgetmix.view.steep.MusicControlPanelView",
        )
        private const val STATE_IDLE = 0
        private const val STATE_EXITING = 1
        private const val STATE_WAITING_AT_90 = 2
        private const val STATE_ENTERING = 3
    }
}
