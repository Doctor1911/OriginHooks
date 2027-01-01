package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.util.Log
import android.util.LruCache
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindClass
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.matchers.ClassMatcher
import org.luckypray.dexkit.query.matchers.MethodMatcher
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.min

/**
 * NightPearl (`com.vivo.nightpearl`) + Integrated AOD (`AodPluginImpl` inside `com.android.systemui`)
 * + `com.vivo.musicwidgetmix` (standalone & `com.vivo.sps`) third-party AOD music cover bridge
 * (OriginOS 5 / 6 / 7).
 *
 * Covers both OriginOS AOD rendering paths:
 *  1. Classic AOD (`com.vivo.nightpearl`, `styleId != 352`):
 *     - bypasses `isNotShowAodMusicByPkg` and `aod_show_music_switch == 0` while enabled;
 *     - preserves artist-less track titles in `AodMusicManager.u()`;
 *     - auto-binds `AodMusicManager` if AOD is enabled;
 *     - injects rounded full-color album cover (MWM `albumPath` + `MediaSessionManager` fallback)
 *       and clips it out of `com.vivo.nightpearl.view.Gradient*Layout.onDrawForeground`.
 *  2. Integrated / Wallpaper AOD (`NightPearlUI.apk` plugin inside `com.android.systemui`, `styleId == 352`):
 *     - hooks `AodKeyguardViewContainer`'s `(boolean, String)` update method (`U` OS 5 / `W` OS 6 / `Z` OS 7);
 *     - falls back to SystemUI's `MediaSessionManager.getActiveSessions(null)` for track text and
 *       full-color album artwork (including delayed artwork updates via `MediaController.Callback`);
 *     - clips the cover rect out of `com.vivo.aod_keyguard.view.GradientFrameLayout.onDrawForeground`;
 *     - live-discovers already-attached `AodKeyguardViewContainer` views via `WindowManagerGlobal`
 *       so LSPosed Hot Reload takes effect immediately without restarting SystemUI.
 *  3. MusicWidgetMix (`com.vivo.musicwidgetmix` & `com.vivo.sps`):
 *     - appends `EVENT_ALBUM_PATH_CHANGED` to NightPearl's listener registration;
 *     - widens third-party player whitelist predicates to packages with an active MediaSession.
 */
class NightPearlAodMusicHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_ISLAND_AOD_MUSIC)

    @Volatile private var enabled: Boolean = false
    @Volatile private var cleanedUp: Boolean = false
    @Volatile private var isSystemUiHost: Boolean = false
    @Volatile private var lastPkg: String = ""
    @Volatile private var lastTrackName: String = ""
    @Volatile private var lastArtistName: String = ""
    @Volatile private var playState: Int = 0
    @Volatile private var albumPath: String = ""
    @Volatile private var lastAlbumEventAt: Long = 0L
    @Volatile private var lastMediaArtKey: String = ""
    @Volatile private var lastMediaTrackKey: String = ""
    @Volatile private var currentBitmap: Bitmap? = null
    @Volatile private var loadToken: Int = 0

    @Volatile private var aodMgrSingletonMethod: Method? = null
    @Volatile private var aodMgrInitMethod: Method? = null
    @Volatile private var aodMgrAddViewMethod: Method? = null
    @Volatile private var aodMgrBoundField: Field? = null
    @Volatile private var aodMgrContainerField: Field? = null
    @Volatile private var aodMgrServiceBinderField: Field? = null
    @Volatile private var aodMgrListenerField: Field? = null
    @Volatile private var aodMgrEventsListField: Field? = null
    @Volatile private var aodMgrRegisterMethod: Method? = null
    @Volatile private var aodMgrUnregisterMethod: Method? = null
    @Volatile private var lastReRegisterAtMs: Long = 0L
    @Volatile private var lastFallbackLogKey: String = ""

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executorLock = Any()
    @Volatile private var executor: ExecutorService? = null
    private val bitmapCache = LruCache<String, Bitmap>(8)
    private val containers: MutableSet<ViewGroup> = Collections.synchronizedSet(
        Collections.newSetFromMap(WeakHashMap()),
    )
    private val bindings = Collections.synchronizedMap(WeakHashMap<ViewGroup, ContainerBinding>())
    private val injectedViews = Collections.synchronizedMap(WeakHashMap<ViewGroup, ImageView>())
    private val containerOwners = Collections.synchronizedMap(WeakHashMap<ViewGroup, View>())
    private val systemUiForcedVisible = Collections.synchronizedMap(WeakHashMap<ViewGroup, Boolean>())
    private val classicForcedVisible = Collections.synchronizedMap(WeakHashMap<ViewGroup, Boolean>())
    private val hookedMethods: MutableSet<Method> = Collections.synchronizedSet(
        Collections.newSetFromMap(WeakHashMap()),
    )

    private val mediaListenerLock = Any()
    private var mediaSessionManagerRef: MediaSessionManager? = null
    private var sessionsListener: MediaSessionManager.OnActiveSessionsChangedListener? = null
    private val trackedControllers = ArrayList<MediaController>()
    private var pendingCoverRetryRunnable: Runnable? = null

    private val controllerCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            if (cleanedUp || !enabled) return
            mainHandler.post { if (!cleanedUp && enabled) refreshSystemUiAodContainers() }
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            if (cleanedUp || !enabled) return
            mainHandler.post { if (!cleanedUp && enabled) refreshSystemUiAodContainers() }
        }
    }

    private data class ContainerBinding(
        val icon: ImageView?,
        val tv: TextView?,
        val originalIconDrawable: Drawable?,
        val originalIconWidth: Int,
        val originalIconHeight: Int,
        val originalScaleType: ImageView.ScaleType?,
        val originalTintList: ColorStateList?,
        val originalColorFilter: ColorFilter?,
    )

    private data class NightPearlTargets(
        val mgrClass: Class<*>,
        val whitelistMethod: Method? = null,
        val addViewMethod: Method? = null,
        val refreshMethods: List<Method> = emptyList(),
        val screenOffFallbackMethods: List<Method> = emptyList(),
        val musicSwitchMethods: List<Method> = emptyList(),
        val isMusicEnabledMethod: Method? = null,
        val eventCallbackMethods: List<Method> = emptyList(),
        val showServiceUpdateMusicMethod: Method? = null,
        val deoptTargets: List<Method> = emptyList(),
        val formatInfoMethod: Method? = null,
        val initMusicMethod: Method? = null,
    )

    private data class ActiveMediaSnapshot(
        val packageName: String,
        val title: String,
        val artist: String,
        val displayLine: String,
        val artKey: String,
        val artBitmap: Bitmap?,
        val artUri: String?,
    )

    /** Primary `com.android.systemui` host setup before NightPearl plugin is discovered. */
    fun prepareSystemUiHost() {
        cleanedUp = false
        isSystemUiHost = true
        activeInstance = this
        reloadConfig()
        if (enabled) ensureSystemUiMediaListener()
    }

    /** Called when `NightPearlUI.apk` is loaded (or live-discovered) inside `com.android.systemui`. */
    fun installSystemUiNightPearlPlugin(pluginCl: ClassLoader, apkPath: String? = null) {
        cleanedUp = false
        isSystemUiHost = true
        activeInstance = this
        reloadConfig()

        val containerHooked = hookKeyguardAodContainer(pluginCl)
        hookGradientOverlay(pluginCl)
        if (enabled) ensureSystemUiMediaListener()
        module.log(
            Log.INFO,
            TAG,
            "SystemUI NightPearl plugin: containerHooked=$containerHooked apk=${apkPath ?: "live"}",
        )
    }

    /**
     * Walks already-attached SystemUI root views once so LSPosed Hot Reload hooks an
     * already-loaded `NightPearlUI.apk` plugin without restarting SystemUI.
     */
    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun discoverLiveNightPearlPlugin(onPluginFound: (ClassLoader) -> Unit) {
        if (cleanedUp) return
        runCatching {
            val wmgCls = Class.forName("android.view.WindowManagerGlobal")
            val wmg = wmgCls.getMethod("getInstance").invoke(null) ?: return
            val mViewsField = wmgCls.getDeclaredField("mViews").apply { isAccessible = true }
            val rawViews = mViewsField.get(wmg) as? List<*> ?: return
            val roots = synchronized(wmg) { rawViews.filterIsInstance<View>() }
            var foundCl: ClassLoader? = null
            val foundContainers = ArrayList<ViewGroup>()
            for (root in roots) {
                scanForAodKeyguardViews(root, foundContainers) { cl ->
                    if (foundCl == null) foundCl = cl
                }
            }
            foundCl?.let { onPluginFound(it) }
            if (foundContainers.isNotEmpty()) {
                mainHandler.post {
                    if (cleanedUp) return@post
                    for (owner in foundContainers) {
                        findContainerInTree(owner)?.let { mc ->
                            containerOwners[mc] = owner
                            bindCover(mc)
                        }
                    }
                    if (enabled) refreshSystemUiAodContainers()
                }
            }
        }.onFailure { logError("discoverLiveNightPearlPlugin", it) }
    }

    /** Process `com.vivo.nightpearl` (Classic AOD views + AodMusicManager). */
    fun installNightPearl(cl: ClassLoader, apkPath: String? = null) {
        cleanedUp = false
        isSystemUiHost = false
        activeInstance = this
        reloadConfig()

        val targets = resolveNightPearlTargets(cl, apkPath)
        if (targets != null) {
            cacheNightPearlManagerRefs(targets.mgrClass, targets.initMusicMethod, targets.addViewMethod)
            hookManagerWhitelist(targets.mgrClass, targets.whitelistMethod)
            hookMusicSwitchSettings(targets.musicSwitchMethods)
            hookIsAodMusicEnabled(targets.mgrClass, targets.isMusicEnabledMethod)
            hookManagerFormatInfo(targets.mgrClass, targets.formatInfoMethod)
            hookManagerUi(targets.mgrClass, targets.addViewMethod, targets.refreshMethods)
            hookManagerEvents(targets.mgrClass, targets.eventCallbackMethods)
            hookShowServiceUpdateMusic(targets.showServiceUpdateMusicMethod)
            val deoptCount = deoptimizeMethods(targets.deoptTargets)
            if (enabled) ensureNightPearlMusicBoundSoon(forceRefresh = true)
            module.log(
                Log.INFO,
                TAG,
                "NightPearl: hooked ${targets.mgrClass.name} switchHooks=${targets.musicSwitchMethods.size} " +
                    "enabledHook=${targets.isMusicEnabledMethod != null} " +
                    "eventCallbacks=${targets.eventCallbackMethods.size} " +
                    "showSvcHook=${targets.showServiceUpdateMusicMethod != null} deopt=$deoptCount",
            )
        } else {
            module.log(Log.WARN, TAG, "NightPearl: AodMusicManager not found; UI fallback only")
        }
        hookScreenOffFallback(cl, targets?.screenOffFallbackMethods.orEmpty())
        hookGradientOverlay(cl)
    }

    /** Process `com.vivo.musicwidgetmix` (standalone or inside `com.vivo.sps`). */
    fun installMusicWidgetMix(cl: ClassLoader, apkPath: String? = null) {
        cleanedUp = false
        activeInstance = this
        reloadConfig()

        var expandHooked = false
        var whitelistCount = 0

        withDexKitBridge(cl, apkPath) { bridge ->
            val regMethods = runCatching {
                bridge.findMethod(
                    FindMethod.create()
                        .searchPackages(listOf("com.vivo.musicwidgetmix.service"))
                        .matcher(
                            MethodMatcher.create()
                                .returnType(Void.TYPE)
                                .paramCount(2)
                                .usingStrings(listOf("registerMusicStateListener")),
                        ),
                )
            }.getOrNull().orEmpty()
            for (md in regMethods) {
                val m = runCatching { md.getMethodInstance(cl) }.getOrNull() ?: continue
                if (List::class.java.isAssignableFrom(m.parameterTypes[0])) {
                    if (hookMwmExpandEventsMethod(m)) expandHooked = true
                }
            }

            val appUtilsClsName = runCatching {
                bridge.findClass(
                    FindClass.create()
                        .searchPackages(listOf("com.vivo.musicwidgetmix.utils"))
                        .matcher(ClassMatcher.create().usingStrings(listOf("AppUtils", "supportList:"))),
                ).firstOrNull { !it.name.contains('$') }?.name
            }.getOrNull() ?: "com.vivo.musicwidgetmix.utils.d"

            val wlMethods = runCatching {
                bridge.findMethod(
                    FindMethod.create()
                        .matcher(
                            MethodMatcher.create()
                                .declaredClass(appUtilsClsName)
                                .returnType(Boolean::class.javaPrimitiveType!!)
                                .paramTypes(Context::class.java, String::class.java),
                        ),
                ).filter { md ->
                    val strs = runCatching { md.usingStrings }.getOrNull().orEmpty()
                    strs.any { it == ":" } && strs.none { it.contains("black", ignoreCase = true) }
                }
            }.getOrNull().orEmpty()
            for (md in wlMethods) {
                val m = runCatching { md.getMethodInstance(cl) }.getOrNull() ?: continue
                if (Modifier.isStatic(m.modifiers) && hookMwmWhitelistMethod(m)) {
                    whitelistCount++
                }
            }
        }

        if (!expandHooked) expandHooked = hookMwmExpandEventsFallback(cl)
        if (whitelistCount == 0) whitelistCount = hookMwmWhitelistFallback(cl)
        module.log(Log.INFO, TAG, "MWM: expandEvents=$expandHooked whitelistHooks=$whitelistCount")
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key != null && key != enabledKey) return
        reloadConfig()
        if (isSystemUiHost) {
            if (enabled) {
                ensureSystemUiMediaListener()
                mainHandler.post { if (!cleanedUp && enabled) refreshSystemUiAodContainers() }
            } else {
                unregisterMediaListeners()
                syncAllSoon()
            }
        } else {
            if (enabled) ensureNightPearlMusicBoundSoon(forceRefresh = true)
            syncAllSoon()
        }
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        enabled = false
        currentBitmap = null
        albumPath = ""
        lastMediaArtKey = ""
        lastMediaTrackKey = ""
        loadToken++
        lastPkg = ""
        lastTrackName = ""
        lastArtistName = ""
        playState = 0
        lastAlbumEventAt = 0L

        unregisterMediaListeners()
        synchronized(executorLock) {
            executor?.shutdownNow()
            executor = null
        }
        pendingCoverRetryRunnable = null
        mainHandler.removeCallbacksAndMessages(null)

        val containerSnapshot = synchronized(containers) {
            containers.toList().also { containers.clear() }
        }
        val bindingSnapshot = ArrayList<Pair<ViewGroup, ContainerBinding>>(containerSnapshot.size)
        val forcedSnapshot = ArrayList<ViewGroup>()
        val injectedSnapshot = ArrayList<Pair<ViewGroup, ImageView>>(containerSnapshot.size)
        for (c in containerSnapshot) {
            bindings.remove(c)?.let { bindingSnapshot.add(c to it) }
            injectedViews.remove(c)?.let { injectedSnapshot.add(c to it) }
            if (systemUiForcedVisible.remove(c) == true) forcedSnapshot.add(c)
            if (classicForcedVisible.remove(c) == true) forcedSnapshot.add(c)
            containerOwners.remove(c)
        }
        bindings.clear()
        injectedViews.clear()
        containerOwners.clear()
        systemUiForcedVisible.clear()
        classicForcedVisible.clear()
        bitmapCache.evictAll()

        if (bindingSnapshot.isNotEmpty() || injectedSnapshot.isNotEmpty() || forcedSnapshot.isNotEmpty()) {
            val restoreTask = Runnable {
                for ((c, b) in bindingSnapshot) restoreBinding(c, b, removeInjected = true)
                for (c in forcedSnapshot) runCatching { c.visibility = View.GONE }
                for ((_, iv) in injectedSnapshot) {
                    runCatching { (iv.parent as? ViewGroup)?.removeView(iv) }
                }
            }
            if (Looper.myLooper() == Looper.getMainLooper()) {
                restoreTask.run()
            } else {
                mainHandler.post(restoreTask)
            }
        }

        if (activeInstance === this) activeInstance = null
    }

    private fun reloadConfig() {
        val p = runCatching { prefsProvider() }.getOrNull() ?: return
        enabled = runCatching { p.getBoolean(enabledKey, false) }.getOrDefault(false)
    }

    private fun logError(where: String, t: Throwable) {
        module.log(Log.WARN, TAG, "$where: ${t.javaClass.simpleName}: ${t.message}")
    }

    private fun getOrCreateExecutor(): ExecutorService? = synchronized(executorLock) {
        if (cleanedUp) return null
        val cur = executor
        if (cur != null && !cur.isShutdown) return cur
        Executors.newSingleThreadExecutor { r ->
            Thread(r, "OriginHooks-NightPearlCover").apply { isDaemon = true }
        }.also { executor = it }
    }

    private inline fun withDexKitBridge(
        cl: ClassLoader,
        apkPath: String?,
        block: (DexKitBridge) -> Unit,
    ) {
        if (runCatching { System.loadLibrary("dexkit") }.isFailure) return
        val bridge = openDexKitBridge(cl, apkPath) ?: return
        runCatching { bridge.use(block) }.onFailure { logError("DexKit scan", it) }
    }

    private fun openDexKitBridge(cl: ClassLoader, apkPath: String?): DexKitBridge? {
        runCatching {
            val baseDexCls = Class.forName("dalvik.system.BaseDexClassLoader")
            if (baseDexCls.isInstance(cl)) DexKitBridge.create(cl, true) else null
        }.getOrNull()?.let { return it }
        val path = apkPath?.takeIf { it.isNotBlank() } ?: runCatching { appContext()?.packageCodePath }.getOrNull()
        if (!path.isNullOrBlank()) {
            return runCatching { DexKitBridge.create(path) }.getOrNull()
        }
        return null
    }

    /* ------------------------------------------------------------------------------------ */
    /* Integrated / Wallpaper AOD hooks inside com.android.systemui (OS 5 / 6 / 7)          */
    /* ------------------------------------------------------------------------------------ */

    private fun scanForAodKeyguardViews(
        view: View,
        outContainers: MutableList<ViewGroup>,
        onClassLoader: (ClassLoader) -> Unit,
    ) {
        val name = view.javaClass.name
        if (name.startsWith(AOD_KEYGUARD_PKG_PREFIX)) {
            view.javaClass.classLoader?.let(onClassLoader)
            if (name == AOD_KEYGUARD_CONTAINER_CLASS && view is ViewGroup) {
                outContainers.add(view)
            }
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                val c = view.getChildAt(i) ?: continue
                scanForAodKeyguardViews(c, outContainers, onClassLoader)
            }
        }
    }

    private fun hookKeyguardAodContainer(pluginCl: ClassLoader): Boolean {
        val containerCls = runCatching {
            Class.forName(AOD_KEYGUARD_CONTAINER_CLASS, false, pluginCl)
        }.getOrNull() ?: return false

        // Unique (boolean, String) -> void method across OS 5 (U), OS 6 (W), OS 7 (Z).
        val updateMethod = containerCls.declaredMethods.firstOrNull { m ->
            !Modifier.isStatic(m.modifiers) &&
                m.returnType == Void.TYPE &&
                m.parameterCount == 2 &&
                m.parameterTypes[0] == Boolean::class.javaPrimitiveType &&
                m.parameterTypes[1] == String::class.java
        } ?: return false

        if (!hookedMethods.add(updateMethod)) return true
        return runCatching {
            updateMethod.isAccessible = true
            module.hook(updateMethod)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val inst = activeInstance
                    val owner = chain.thisObject as? ViewGroup
                    val show = chain.getArg(0) as? Boolean ?: false
                    val rawText = chain.getArg(1) as? String
                    if (inst == null || inst.cleanedUp || !inst.enabled || owner == null) {
                        return@intercept chain.proceed()
                    }
                    var effectiveText = rawText
                    var mediaSnap: ActiveMediaSnapshot? = null
                    if (show) {
                        mediaSnap = inst.queryActiveMedia(owner.context)
                        if (effectiveText.isNullOrBlank() && mediaSnap != null && mediaSnap.displayLine.isNotEmpty()) {
                            effectiveText = mediaSnap.displayLine
                        }
                    }
                    val injectedText = effectiveText != rawText
                    val res = if (injectedText) {
                        val args = chain.args.toTypedArray()
                        args[1] = effectiveText
                        chain.proceed(args)
                    } else {
                        chain.proceed()
                    }
                    runCatching {
                        inst.onKeyguardAodMusicUpdated(owner, show, effectiveText, mediaSnap, injectedText)
                    }.onFailure { inst.logError("onKeyguardAodMusicUpdated", it) }
                    res
                }
            module.log(Log.INFO, TAG, "Hooked $AOD_KEYGUARD_CONTAINER_CLASS.${updateMethod.name}(boolean, String)")
            true
        }.onFailure { logError("hook $AOD_KEYGUARD_CONTAINER_CLASS.${updateMethod.name}", it) }.getOrDefault(false)
    }

    private fun onKeyguardAodMusicUpdated(
        owner: ViewGroup,
        show: Boolean,
        effectiveText: String?,
        preQueriedMedia: ActiveMediaSnapshot?,
        injectedText: Boolean,
    ) {
        if (cleanedUp) return
        val musicContainer = findContainerInTree(owner) ?: return
        containerOwners[musicContainer] = owner
        systemUiForcedVisible[musicContainer] = injectedText && show && !effectiveText.isNullOrBlank()
        bindCover(musicContainer)

        if (!show || effectiveText.isNullOrBlank()) {
            cancelPendingCoverRetry()
            bindings[musicContainer]?.let { restoreBinding(musicContainer, it, removeInjected = false) }
            return
        }

        ensureSystemUiMediaListener()
        val snap = preQueriedMedia ?: queryActiveMedia(owner.context)
        if (snap != null) {
            applyMediaSnapshotCover(owner.context, snap)
        } else {
            scheduleCoverRetry(owner.context)
        }
        syncAllContainers()
    }

    private fun refreshSystemUiAodContainers() {
        if (cleanedUp || !isSystemUiHost) return
        val snapshot = synchronized(containers) { containers.toList() }
        if (snapshot.isEmpty()) return

        var anyOwnerVisible = false
        for (c in snapshot) {
            val owner = containerOwners[c]
            if (owner != null && owner.isAttachedToWindow && owner.visibility == View.VISIBLE) {
                anyOwnerVisible = true
                break
            }
        }
        if (!anyOwnerVisible) return

        val ctx = snapshot.firstOrNull()?.context ?: appContext() ?: return
        val media = if (enabled) queryActiveMedia(ctx) else null
        if (media != null) {
            applyMediaSnapshotCover(ctx, media)
        }

        for (c in snapshot) {
            val b = bindings[c] ?: continue
            val owner = containerOwners[c]
            if (owner != null && owner.visibility != View.VISIBLE) continue

            val forced = systemUiForcedVisible[c] == true
            if (enabled && media != null && media.displayLine.isNotEmpty()) {
                if (forced || c.visibility != View.VISIBLE) {
                    if (c.visibility != View.VISIBLE) {
                        systemUiForcedVisible[c] = true
                        c.visibility = View.VISIBLE
                    }
                    if (b.tv != null && b.tv.text?.toString() != media.displayLine) {
                        b.tv.text = media.displayLine
                    }
                }
                applyToContainer(c, b, currentBitmap)
            } else if (!enabled || forced) {
                restoreBinding(c, b, removeInjected = false)
                if (forced) {
                    c.visibility = View.GONE
                    systemUiForcedVisible[c] = false
                }
            } else {
                syncContainerBitmap(c, b)
            }
        }
    }

    private fun ensureSystemUiMediaListener() {
        if (cleanedUp || !enabled || !isSystemUiHost) return
        synchronized(mediaListenerLock) {
            if (sessionsListener != null) return
            val ctx = appContext() ?: return
            val msm = ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return
            val listener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
                if (cleanedUp || !enabled) return@OnActiveSessionsChangedListener
                rebindTrackedControllers(controllers.orEmpty())
                mainHandler.post { if (!cleanedUp && enabled) refreshSystemUiAodContainers() }
            }
            val registered = runCatching {
                msm.addOnActiveSessionsChangedListener(listener, null, mainHandler)
                true
            }.getOrDefault(false)
            if (registered) {
                mediaSessionManagerRef = msm
                sessionsListener = listener
                val current = runCatching { msm.getActiveSessions(null) }.getOrNull().orEmpty()
                rebindTrackedControllers(current)
            }
        }
    }

    private fun rebindTrackedControllers(controllers: List<MediaController>) {
        synchronized(mediaListenerLock) {
            for (old in trackedControllers) {
                runCatching { old.unregisterCallback(controllerCallback) }
            }
            trackedControllers.clear()
            if (cleanedUp || !enabled) return
            for (mc in controllers.take(6)) {
                runCatching {
                    mc.registerCallback(controllerCallback, mainHandler)
                    trackedControllers.add(mc)
                }
            }
        }
    }

    private fun unregisterMediaListeners() {
        synchronized(mediaListenerLock) {
            for (old in trackedControllers) {
                runCatching { old.unregisterCallback(controllerCallback) }
            }
            trackedControllers.clear()
            val listener = sessionsListener
            val msm = mediaSessionManagerRef
            if (listener != null && msm != null) {
                runCatching { msm.removeOnActiveSessionsChangedListener(listener) }
            }
            sessionsListener = null
            mediaSessionManagerRef = null
        }
    }

    private fun scheduleCoverRetry(ctx: Context) {
        cancelPendingCoverRetry()
        if (cleanedUp || !enabled) return
        val appCtx = ctx.applicationContext ?: ctx
        val task = Runnable {
            pendingCoverRetryRunnable = null
            if (cleanedUp || !enabled) return@Runnable
            val snap = queryActiveMedia(appCtx) ?: return@Runnable
            applyMediaSnapshotCover(appCtx, snap)
            syncAllContainers()
        }
        pendingCoverRetryRunnable = task
        mainHandler.postDelayed(task, COVER_RETRY_DELAY_MS)
    }

    private fun cancelPendingCoverRetry() {
        pendingCoverRetryRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingCoverRetryRunnable = null
    }

    /* ------------------------------------------------------------------------------------ */
    /* Shared MediaSession active-track & album-art reader                                  */
    /* ------------------------------------------------------------------------------------ */

    private fun queryActiveMedia(ctx: Context): ActiveMediaSnapshot? {
        return runCatching {
            val app = ctx.applicationContext ?: ctx
            val msm = app.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
                ?: return null
            val sessions: List<MediaController> = runCatching { msm.getActiveSessions(null) }.getOrNull()
                ?: runCatching {
                    msm.getActiveSessions(ComponentName(app, NotificationListenerService::class.java))
                }.getOrNull()
                ?: return null

            var active: MediaController? = null
            for (mc in sessions) {
                val st = mc.playbackState?.state
                if (st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING) {
                    active = mc
                    break
                }
            }
            val mc = active ?: return null
            val meta = mc.metadata ?: return null
            val title = (meta.getString(MediaMetadata.METADATA_KEY_TITLE)
                ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE))
                .orEmpty().trim()
            val artist = (meta.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                ?: meta.getString(MediaMetadata.METADATA_KEY_AUTHOR)
                ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE))
                .orEmpty().trim()
            val rawArt = extractBitmapFromMetadata(meta)
            val artUri = (meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
                ?: meta.getString(MediaMetadata.METADATA_KEY_ART_URI)
                ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI))
                ?.trim()?.takeIf { it.isNotEmpty() }
            val genId = rawArt?.let { runCatching { it.generationId }.getOrDefault(0) } ?: 0
            val artKey = "${mc.packageName}|$title|$artist|${rawArt?.width ?: 0}x${rawArt?.height ?: 0}|$genId|${artUri.orEmpty()}"
            ActiveMediaSnapshot(
                packageName = mc.packageName.orEmpty(),
                title = title,
                artist = artist,
                displayLine = formatAodTrackLine(title, artist),
                artKey = artKey,
                artBitmap = rawArt,
                artUri = artUri,
            )
        }.getOrNull()
    }

    private fun extractBitmapFromMetadata(meta: MediaMetadata): Bitmap? {
        val candidates = arrayOf(
            MediaMetadata.METADATA_KEY_ALBUM_ART,
            MediaMetadata.METADATA_KEY_ART,
            MediaMetadata.METADATA_KEY_DISPLAY_ICON,
        )
        for (key in candidates) {
            val bmp = runCatching { meta.getBitmap(key) }.getOrNull()
            if (bmp != null && !bmp.isRecycled && bmp.width > 0 && bmp.height > 0) {
                return bmp
            }
        }
        return null
    }

    private fun formatAodTrackLine(title: String, artist: String): String {
        val t = title.trim()
        val a = artist.trim()
        return when {
            t.isNotEmpty() && a.isNotEmpty() -> "$t｜$a"
            t.isNotEmpty() -> t
            a.isNotEmpty() -> a
            else -> ""
        }
    }

    private fun applyMediaSnapshotCover(ctx: Context, snap: ActiveMediaSnapshot) {
        if (cleanedUp || !enabled) return
        val trackKey = "${snap.packageName}|${snap.title}|${snap.artist}"
        if (snap.artKey == lastMediaArtKey && currentBitmap?.isRecycled == false) return
        val cached = bitmapCache.get(snap.artKey)
        if (cached != null && !cached.isRecycled) {
            lastMediaTrackKey = trackKey
            lastMediaArtKey = snap.artKey
            currentBitmap = cached
            syncAllSoon()
            return
        }
        val raw = snap.artBitmap
        if (raw != null && !raw.isRecycled) {
            val density = ctx.resources.displayMetrics.density
            val rounded = runCatching { roundBitmap(raw, density * 5f) }.getOrNull()
            if (rounded != null) {
                lastMediaTrackKey = trackKey
                lastMediaArtKey = snap.artKey
                currentBitmap = rounded
                bitmapCache.put(snap.artKey, rounded)
                syncAllSoon()
                return
            }
        }
        val uri = snap.artUri
        if (!uri.isNullOrBlank()) {
            lastMediaTrackKey = trackKey
            setAlbumPath(uri)
        } else {
            if (trackKey != lastMediaTrackKey) {
                lastMediaTrackKey = trackKey
                lastMediaArtKey = ""
                currentBitmap = null
                syncAllSoon()
            }
            if (isSystemUiHost) {
                scheduleCoverRetry(ctx)
            }
        }
    }

    /* ------------------------------------------------------------------------------------ */
    /* NightPearl AodMusicManager hooks (OS 5 v4.a / OS 6 j6.a / OS 7 s9.a / dynamic)       */
    /* ------------------------------------------------------------------------------------ */

    private fun resolveNightPearlTargets(cl: ClassLoader, apkPath: String?): NightPearlTargets? {
        var resolved: NightPearlTargets? = null
        withDexKitBridge(cl, apkPath) { bridge ->
            val mgrData = bridge.findClass(
                FindClass.create().matcher(
                    ClassMatcher.create().usingStrings(
                        listOf("AodMusicManager", "EVENT_MUSIC_INFO_INIT", "com.android.bbkmusic"),
                    ),
                ),
            ).firstOrNull { !it.name.contains('$') } ?: return@withDexKitBridge

            val mgrCls = runCatching { Class.forName(mgrData.name, false, cl) }.getOrNull()
                ?: return@withDexKitBridge

            val wlMethod = findSingleMethod(bridge, cl, mgrData.name) {
                returnType(Boolean::class.javaPrimitiveType!!)
                    .paramTypes(String::class.java)
                    .usingStrings(listOf("isNotShowAodMusicByPkg"))
            }
            val addMethodData = runCatching {
                bridge.findMethod(
                    FindMethod.create().matcher(
                        MethodMatcher.create()
                            .declaredClass(mgrData.name)
                            .paramTypes(ViewGroup::class.java)
                            .usingStrings(listOf("addAodMusicView")),
                    ),
                ).firstOrNull()
            }.getOrNull()
            val addMethod = addMethodData?.let { runCatching { it.getMethodInstance(cl) }.getOrNull() }

            val updateMethodData = runCatching {
                bridge.findMethod(
                    FindMethod.create().matcher(
                        MethodMatcher.create()
                            .declaredClass(mgrData.name)
                            .paramCount(0)
                            .usingStrings(listOf("updateAodMusicView")),
                    ),
                ).firstOrNull()
            }.getOrNull()
            val removeMethod = findSingleMethod(bridge, cl, mgrData.name) {
                paramCount(0).usingStrings(listOf("removeAodMusicView"))
            }
            val formatMethod = findSingleMethod(bridge, cl, mgrData.name) {
                paramCount(0).returnType(String::class.java).usingStrings(listOf("music data is null"))
            }
            val initMethod = findSingleMethod(bridge, cl, mgrData.name) {
                paramCount(0).returnType(Void.TYPE).usingStrings(listOf("initAodMusic"))
            }
            val musicSwitchData = runCatching {
                bridge.findMethod(
                    FindMethod.create().matcher(
                        MethodMatcher.create()
                            .returnType(Int::class.javaPrimitiveType!!)
                            .usingStrings(listOf("aod_show_music_switch")),
                    ),
                ).firstOrNull()
            }.getOrNull()
            val musicSwitchMethods = LinkedHashSet<Method>()
            val deoptTargets = LinkedHashSet<Method>()
            musicSwitchData?.let { runCatching { it.getMethodInstance(cl) }.getOrNull() }?.let {
                musicSwitchMethods.add(it)
            }
            var switchWrapperData: org.luckypray.dexkit.result.MethodData? = null
            if (musicSwitchData != null) {
                runCatching {
                    val wrappers = bridge.findMethod(
                        FindMethod.create().matcher(
                            MethodMatcher.create()
                                .declaredClass(musicSwitchData.declaredClassName)
                                .returnType(Int::class.javaPrimitiveType!!)
                                .paramTypes(Context::class.java),
                        ),
                    )
                    for (md in wrappers) {
                        if (md.invokes.any { it.descriptor == musicSwitchData.descriptor }) {
                            switchWrapperData = md
                            runCatching { md.getMethodInstance(cl) }.getOrNull()?.let {
                                musicSwitchMethods.add(it)
                                deoptTargets.add(it)
                            }
                            break
                        }
                    }
                }
            }

            val isMusicEnabledData = runCatching {
                val ctxBoolMethods = bridge.findMethod(
                    FindMethod.create().matcher(
                        MethodMatcher.create()
                            .declaredClass(mgrData.name)
                            .returnType(Boolean::class.javaPrimitiveType!!)
                            .paramTypes(Context::class.java),
                    ),
                )
                val targetDesc = switchWrapperData?.descriptor ?: musicSwitchData?.descriptor
                ctxBoolMethods.firstOrNull { md ->
                    targetDesc != null && md.invokes.any { it.descriptor == targetDesc }
                } ?: ctxBoolMethods.firstOrNull { it.name == "x" }
            }.getOrNull()
            val isMusicEnabledMethod = isMusicEnabledData?.let {
                runCatching { it.getMethodInstance(cl) }.getOrNull()
            }
            isMusicEnabledMethod?.let { deoptTargets.add(it) }

            val eventCallbackMethods = LinkedHashSet<Method>()
            runCatching {
                val cbs = bridge.findMethod(
                    FindMethod.create().matcher(
                        MethodMatcher.create()
                            .paramTypes(String::class.java, Bundle::class.java)
                            .usingStrings(listOf("EVENT_PLAY_STATE_CHANGED", "EVENT_MUSIC_INFO_INIT")),
                    ),
                )
                for (md in cbs) {
                    runCatching { md.getMethodInstance(cl) }.getOrNull()?.let {
                        eventCallbackMethods.add(it)
                        deoptTargets.add(it)
                    }
                }
            }

            if (isMusicEnabledData != null) {
                runCatching {
                    val callers = bridge.findMethod(
                        FindMethod.create().matcher(
                            MethodMatcher.create().addInvoke(isMusicEnabledData.descriptor),
                        ),
                    )
                    for (md in callers) {
                        runCatching { md.getMethodInstance(cl) }.getOrNull()?.let { deoptTargets.add(it) }
                    }
                }
            }

            val showServiceUpdateMusicMethod = runCatching {
                bridge.findMethod(
                    FindMethod.create().matcher(
                        MethodMatcher.create()
                            .declaredClass("com.vivo.nightpearl.NightPearlShowService")
                            .paramCount(0)
                            .returnType(Void.TYPE)
                            .usingStrings(listOf("updateMusic")),
                    ),
                ).firstOrNull()?.getMethodInstance(cl)
            }.getOrNull()
            showServiceUpdateMusicMethod?.let { deoptTargets.add(it) }
            wlMethod?.let { deoptTargets.add(it) }
            addMethod?.let { deoptTargets.add(it) }
            formatMethod?.let { deoptTargets.add(it) }

            val refreshMethods = LinkedHashSet<Method>()
            updateMethodData?.let { runCatching { it.getMethodInstance(cl) }.getOrNull() }?.let {
                refreshMethods.add(it)
                deoptTargets.add(it)
            }
            removeMethod?.let { refreshMethods.add(it) }
            if (updateMethodData != null) {
                runCatching {
                    val zeroArgMethods = bridge.findMethod(
                        FindMethod.create().matcher(
                            MethodMatcher.create()
                                .declaredClass(mgrData.name)
                                .paramCount(0)
                                .returnType(Void.TYPE),
                        ),
                    )
                    for (md in zeroArgMethods) {
                        if (md.name == updateMethodData.name || md.name.startsWith("<")) continue
                        if (md.invokes.any { it.descriptor == updateMethodData.descriptor }) {
                            runCatching { md.getMethodInstance(cl) }.getOrNull()?.let {
                                refreshMethods.add(it)
                                deoptTargets.add(it)
                            }
                        }
                    }
                }
            }

            val fallbackMethods = ArrayList<Method>()
            if (addMethodData != null) {
                for (clockClassName in SCREEN_OFF_CLOCK_CLASSES) {
                    runCatching {
                        val callers = bridge.findMethod(
                            FindMethod.create().matcher(
                                MethodMatcher.create()
                                    .declaredClass(clockClassName)
                                    .paramCount(0),
                            ),
                        )
                        for (md in callers) {
                            if (md.invokes.any { it.descriptor == addMethodData.descriptor }) {
                                runCatching { md.getMethodInstance(cl) }.getOrNull()?.let {
                                    fallbackMethods.add(it)
                                    deoptTargets.add(it)
                                }
                            }
                        }
                    }
                }
            }

            resolved = NightPearlTargets(
                mgrClass = mgrCls,
                whitelistMethod = wlMethod,
                addViewMethod = addMethod,
                refreshMethods = refreshMethods.toList(),
                screenOffFallbackMethods = fallbackMethods,
                musicSwitchMethods = musicSwitchMethods.toList(),
                isMusicEnabledMethod = isMusicEnabledMethod,
                eventCallbackMethods = eventCallbackMethods.toList(),
                showServiceUpdateMusicMethod = showServiceUpdateMusicMethod,
                deoptTargets = deoptTargets.toList(),
                formatInfoMethod = formatMethod,
                initMusicMethod = initMethod,
            )
        }
        if (resolved != null) return resolved

        val fallbackCls = findAodManagerClassFallback(cl) ?: return null
        return NightPearlTargets(mgrClass = fallbackCls)
    }

    private inline fun findSingleMethod(
        bridge: DexKitBridge,
        cl: ClassLoader,
        declaredClass: String,
        configure: MethodMatcher.() -> Unit,
    ): Method? = runCatching {
        val matcher = MethodMatcher.create().declaredClass(declaredClass).apply(configure)
        bridge.findMethod(FindMethod.create().matcher(matcher)).firstOrNull()?.getMethodInstance(cl)
    }.getOrNull()

    private fun cacheNightPearlManagerRefs(
        mgrCls: Class<*>,
        resolvedInit: Method?,
        resolvedAddView: Method?,
    ) {
        aodMgrSingletonMethod = mgrCls.declaredMethods.firstOrNull { m ->
            Modifier.isStatic(m.modifiers) && m.parameterCount == 0 && m.returnType == mgrCls
        }?.apply { isAccessible = true }
        aodMgrInitMethod = (resolvedInit ?: mgrCls.declaredMethods.firstOrNull {
            !Modifier.isStatic(it.modifiers) && it.name == "s" && it.parameterCount == 0 && it.returnType == Void.TYPE
        })?.apply { isAccessible = true }
        aodMgrAddViewMethod = (resolvedAddView ?: mgrCls.declaredMethods.firstOrNull {
            !Modifier.isStatic(it.modifiers) &&
                it.parameterCount == 1 &&
                ViewGroup::class.java.isAssignableFrom(it.parameterTypes[0])
        })?.apply { isAccessible = true }
        aodMgrBoundField = mgrCls.declaredFields.firstOrNull { f ->
            !Modifier.isStatic(f.modifiers) && f.type == Boolean::class.javaPrimitiveType
        }?.apply { isAccessible = true }
        aodMgrContainerField = mgrCls.declaredFields.firstOrNull { f ->
            !Modifier.isStatic(f.modifiers) && ViewGroup::class.java.isAssignableFrom(f.type)
        }?.apply { isAccessible = true }
        aodMgrEventsListField = mgrCls.declaredFields.firstOrNull { f ->
            if (!Modifier.isStatic(f.modifiers) || !List::class.java.isAssignableFrom(f.type)) {
                return@firstOrNull false
            }
            runCatching {
                f.isAccessible = true
                (f.get(null) as? List<*>)?.contains("EVENT_MUSIC_INFO_INIT") == true
            }.getOrDefault(false)
        }?.apply { isAccessible = true }

        // Resolve MWM AIDL service binder (o3.a OS5 / x4.a OS6 / t7.a OS7) & listener (o3.b / x4.b / t7.b)
        val ifaceFields = mgrCls.declaredFields.filter { f ->
            !Modifier.isStatic(f.modifiers) &&
                f.type.isInterface &&
                android.os.IInterface::class.java.isAssignableFrom(f.type)
        }
        for (f in ifaceFields) {
            val reg = f.type.methods.firstOrNull { m ->
                m.parameterCount == 2 &&
                    List::class.java.isAssignableFrom(m.parameterTypes[0]) &&
                    android.os.IInterface::class.java.isAssignableFrom(m.parameterTypes[1])
            } ?: continue
            val listenerIface = reg.parameterTypes[1]
            val unreg = f.type.methods.firstOrNull { m ->
                m.parameterCount == 1 && m.parameterTypes[0] == listenerIface
            }
            val lField = ifaceFields.firstOrNull { it.type == listenerIface }
            if (lField != null) {
                f.isAccessible = true
                lField.isAccessible = true
                reg.isAccessible = true
                unreg?.isAccessible = true
                aodMgrServiceBinderField = f
                aodMgrListenerField = lField
                aodMgrRegisterMethod = reg
                aodMgrUnregisterMethod = unreg
                break
            }
        }
    }

    private fun hookShowServiceUpdateMusic(method: Method?) {
        val target = method ?: return
        if (!hookedMethods.add(target)) return
        runCatching {
            target.isAccessible = true
            module.hook(target)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val res = chain.proceed()
                    val inst = activeInstance
                    if (inst != null && !inst.cleanedUp && inst.enabled) {
                        inst.mainHandler.postDelayed({
                            if (!inst.cleanedUp && inst.enabled) {
                                inst.ensureNightPearlMusicBoundSoon(forceRefresh = false)
                            }
                        }, 100L)
                    }
                    res
                }
        }.onFailure { logError("hook ${target.declaringClass.name}.${target.name}", it) }
    }

    private fun ensureNightPearlMusicBoundSoon(forceRefresh: Boolean = false) {
        if (cleanedUp || !enabled || isSystemUiHost) return
        mainHandler.post {
            if (cleanedUp || !enabled || isSystemUiHost) return@post
            runCatching {
                val ctx = appContext() ?: return@runCatching
                val aodOn = Settings.System.getInt(ctx.contentResolver, "screen_off_remind", 0) == 1
                if (!aodOn) return@runCatching
                val mgr = aodMgrSingletonMethod?.invoke(null) ?: return@runCatching
                val isBound = aodMgrBoundField?.getBoolean(mgr) == true
                val binder = aodMgrServiceBinderField?.get(mgr)
                if (!isBound || binder == null) {
                    // Fix Vivo's onServiceDisconnected() bug where binder becomes null while isBound stays true.
                    if (isBound && binder == null) {
                        runCatching { aodMgrBoundField?.setBoolean(mgr, false) }
                    }
                    aodMgrInitMethod?.invoke(mgr)
                    module.log(
                        Log.INFO,
                        TAG,
                        "NightPearl: auto-triggered initAodMusic() (wasBound=$isBound binderNull=${binder == null})",
                    )
                } else if (forceRefresh || (playState != 3 && lastTrackName.isEmpty())) {
                    val now = SystemClock.uptimeMillis()
                    if (now - lastReRegisterAtMs < 3_000L) return@runCatching
                    val listener = aodMgrListenerField?.get(mgr) ?: return@runCatching
                    val events = aodMgrEventsListField?.get(null) as? List<*> ?: return@runCatching
                    val reg = aodMgrRegisterMethod ?: return@runCatching
                    lastReRegisterAtMs = now
                    runCatching { aodMgrUnregisterMethod?.invoke(binder, listener) }
                    reg.invoke(binder, events, listener)
                    module.log(Log.INFO, TAG, "NightPearl: re-registered MWM listener for fresh music state")
                }
            }.onFailure { logError("ensureNightPearlMusicBound", it) }
        }
    }

    private fun deoptimizeMethods(methods: List<Method>): Int {
        var count = 0
        for (m in methods) {
            if (runCatching { module.deoptimize(m) }.getOrDefault(false)) {
                count++
            }
        }
        return count
    }

    private fun hookMusicSwitchSettings(methods: List<Method>) {
        for (target in methods) {
            if (!hookedMethods.add(target)) continue
            runCatching {
                target.isAccessible = true
                module.hook(target)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val inst = activeInstance
                        if (inst != null && !inst.cleanedUp && inst.enabled) return@intercept 1
                        chain.proceed()
                    }
                module.log(Log.INFO, TAG, "NightPearl: hooked aod_show_music_switch ${target.declaringClass.name}.${target.name}")
            }.onFailure { logError("hook ${target.declaringClass.name}.${target.name}", it) }
        }
    }

    private fun hookIsAodMusicEnabled(cls: Class<*>, resolvedMethod: Method?) {
        val target = resolvedMethod ?: cls.declaredMethods.firstOrNull {
            !Modifier.isStatic(it.modifiers) &&
                it.name == "x" &&
                it.parameterCount == 1 &&
                it.parameterTypes[0] == Context::class.java &&
                it.returnType == Boolean::class.javaPrimitiveType
        } ?: return
        if (!hookedMethods.add(target)) return
        runCatching {
            target.isAccessible = true
            module.hook(target)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val inst = activeInstance
                    if (inst != null && !inst.cleanedUp && inst.enabled) {
                        val ctx = chain.getArg(0) as? Context ?: inst.appContext()
                        if (ctx != null) {
                            val aodOn = runCatching {
                                Settings.System.getInt(ctx.contentResolver, "screen_off_remind", 0) == 1
                            }.getOrDefault(false)
                            return@intercept aodOn
                        }
                    }
                    chain.proceed()
                }
            module.log(Log.INFO, TAG, "NightPearl: hooked isAodMusicEnabled ${cls.name}.${target.name}")
        }.onFailure { logError("hook ${cls.name}.${target.name}", it) }
    }

    private fun hookManagerFormatInfo(cls: Class<*>, resolvedMethod: Method?) {
        val target = resolvedMethod ?: cls.declaredMethods.firstOrNull {
            !Modifier.isStatic(it.modifiers) &&
                it.parameterCount == 0 &&
                it.returnType == String::class.java &&
                it.name != "toString"
        } ?: return
        if (!hookedMethods.add(target)) return
        runCatching {
            target.isAccessible = true
            module.hook(target)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val orig = chain.proceed() as? String
                    val inst = activeInstance
                    if (inst != null && !inst.cleanedUp && inst.enabled && orig.isNullOrEmpty()) {
                        val fallback = inst.formatAodTrackLine(inst.lastTrackName, inst.lastArtistName)
                        if (fallback.isNotEmpty()) return@intercept fallback
                    }
                    orig
                }
        }.onFailure { logError("hook ${cls.name}.${target.name}", it) }
    }

    private fun findAodManagerClassFallback(cl: ClassLoader): Class<*>? {
        for (known in KNOWN_AOD_MANAGER_CLASSES) {
            val direct = runCatching { Class.forName(known, false, cl) }.getOrNull()
            if (direct != null && looksLikeAodManager(direct)) return direct
        }
        val ctx = appContext() ?: return null
        val apk = runCatching { ctx.packageCodePath }.getOrNull() ?: return null
        return runCatching {
            val dexCls = Class.forName("dalvik.system.DexFile")
            val ctor = dexCls.getDeclaredConstructor(String::class.java).apply { isAccessible = true }
            val dex = ctor.newInstance(apk)
            try {
                val entries = dexCls.getMethod("entries").invoke(dex) as? java.util.Enumeration<*>
                while (entries != null && entries.hasMoreElements()) {
                    val name = entries.nextElement() as? String ?: continue
                    if (!OBF_CLASS_REGEX.matches(name)) continue
                    val c = runCatching { Class.forName(name, false, cl) }.getOrNull() ?: continue
                    if (looksLikeAodManager(c)) return@runCatching c
                }
                null
            } finally {
                runCatching { dexCls.getMethod("close").invoke(dex) }
            }
        }.getOrNull()
    }

    private fun looksLikeAodManager(cls: Class<*>): Boolean {
        if (cls.isInterface) return false
        val hasAddView = cls.declaredMethods.any {
            it.parameterCount == 1 && ViewGroup::class.java.isAssignableFrom(it.parameterTypes[0])
        }
        if (!hasAddView) return false
        val hasEventCallback = findEventCallbackMethodsFallback(cls).isNotEmpty()
        if (!hasEventCallback) return false
        return cls.declaredFields.any { f ->
            if (!Modifier.isStatic(f.modifiers) || !List::class.java.isAssignableFrom(f.type)) {
                return@any false
            }
            runCatching {
                f.isAccessible = true
                (f.get(null) as? List<*>)?.contains("EVENT_MUSIC_INFO_INIT") == true
            }.getOrDefault(false)
        }
    }

    private fun isMwmEventCallbackMethod(m: Method): Boolean =
        !Modifier.isStatic(m.modifiers) &&
            m.parameterCount == 2 &&
            m.parameterTypes[0] == String::class.java &&
            Bundle::class.java.isAssignableFrom(m.parameterTypes[1])

    private fun hookManagerWhitelist(cls: Class<*>, resolvedMethod: Method?) {
        val target = resolvedMethod ?: cls.declaredMethods.firstOrNull {
            !Modifier.isStatic(it.modifiers) &&
                it.name == "y" &&
                it.parameterCount == 1 &&
                it.parameterTypes[0] == String::class.java &&
                it.returnType == Boolean::class.javaPrimitiveType
        } ?: cls.declaredMethods.firstOrNull {
            !Modifier.isStatic(it.modifiers) &&
                it.parameterCount == 1 &&
                it.parameterTypes[0] == String::class.java &&
                it.returnType == Boolean::class.javaPrimitiveType
        } ?: run {
            module.log(Log.WARN, TAG, "${cls.name} whitelist method not found")
            return
        }
        if (!hookedMethods.add(target)) return
        runCatching {
            target.isAccessible = true
            module.hook(target)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val inst = activeInstance
                    if (inst != null && !inst.cleanedUp && inst.enabled) return@intercept false
                    chain.proceed()
                }
        }.onFailure { logError("hook ${cls.name}.${target.name}", it) }
    }

    private fun hookManagerUi(
        cls: Class<*>,
        resolvedAddMethod: Method?,
        resolvedRefreshMethods: List<Method>,
    ) {
        val ms = cls.declaredMethods
        val addMethod = resolvedAddMethod ?: ms.firstOrNull {
            it.parameterCount == 1 && ViewGroup::class.java.isAssignableFrom(it.parameterTypes[0])
        }
        if (addMethod != null && hookedMethods.add(addMethod)) {
            runCatching {
                addMethod.isAccessible = true
                module.hook(addMethod)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        val inst = activeInstance
                        if (inst != null && !inst.cleanedUp && inst.enabled) {
                            runCatching {
                                (chain.getArg(0) as? ViewGroup)?.let {
                                    inst.bindCover(it)
                                    inst.refreshCoverFallbackIfNeeded(it.context)
                                }
                                inst.syncAllSoon()
                            }.onFailure { inst.logError("${cls.name}.${addMethod.name} sync", it) }
                        }
                        res
                    }
            }.onFailure { logError("hook ${cls.name}.${addMethod.name}", it) }
        }

        val refreshTargets = if (resolvedRefreshMethods.isNotEmpty()) {
            resolvedRefreshMethods
        } else {
            arrayOf("G", "C", "D").mapNotNull { name ->
                ms.firstOrNull { it.name == name && it.parameterCount == 0 }
            }
        }
        for (m in refreshTargets) {
            if (!hookedMethods.add(m)) continue
            runCatching {
                m.isAccessible = true
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        val inst = activeInstance
                        if (inst != null && !inst.cleanedUp && inst.enabled) {
                            runCatching {
                                inst.findMusicContainer(chain.thisObject)?.let {
                                    inst.bindCover(it)
                                    inst.refreshCoverFallbackIfNeeded(it.context)
                                }
                                inst.syncAllSoon()
                            }.onFailure { inst.logError("${cls.name}.${m.name} sync", it) }
                        }
                        res
                    }
            }.onFailure { logError("hook ${cls.name}.${m.name}", it) }
        }
    }

    private fun findEventCallbackMethodsFallback(cls: Class<*>): List<Method> {
        val found = LinkedHashSet<Method>()
        for (inner in cls.declaredClasses) {
            for (m in inner.declaredMethods) {
                if (isMwmEventCallbackMethod(m)) found.add(m)
            }
        }
        val cl = cls.classLoader
        if (found.isEmpty() && cl != null) {
            // R8 strips InnerClasses metadata, leaving cls.declaredClasses empty at runtime.
            for (suffix in arrayOf("b", "a", "c", "d", "1", "2")) {
                val inner = runCatching { Class.forName("${cls.name}\$$suffix", false, cl) }.getOrNull()
                    ?: continue
                for (m in inner.declaredMethods) {
                    if (isMwmEventCallbackMethod(m)) found.add(m)
                }
            }
        }
        return found.toList()
    }

    private fun hookManagerEvents(cls: Class<*>, resolvedCallbacks: List<Method>) {
        val callbackMethods = LinkedHashSet<Method>().apply {
            if (resolvedCallbacks.isNotEmpty()) {
                addAll(resolvedCallbacks)
            } else {
                addAll(findEventCallbackMethodsFallback(cls))
            }
        }
        val cl = cls.classLoader
        if (callbackMethods.isEmpty() && cl != null) {
            withDexKitBridge(cl, null) { bridge ->
                val found = runCatching {
                    bridge.findMethod(
                        FindMethod.create().matcher(
                            MethodMatcher.create()
                                .returnType(Void.TYPE)
                                .usingStrings(listOf("EVENT_SONG_INFO_CHANGED")),
                        ),
                    )
                }.getOrNull().orEmpty()
                for (md in found) {
                    val m = runCatching { md.getMethodInstance(cl) }.getOrNull() ?: continue
                    if (!isMwmEventCallbackMethod(m)) continue
                    val owner = m.declaringClass.name
                    if (owner == cls.name || owner.startsWith("${cls.name}$")) {
                        callbackMethods.add(m)
                    }
                }
            }
        }
        if (callbackMethods.isEmpty()) {
            module.log(Log.WARN, TAG, "${cls.name} inner (String, Bundle) callback not found")
            return
        }
        for (cb in callbackMethods) {
            if (!hookedMethods.add(cb)) continue
            runCatching {
                cb.isAccessible = true
                runCatching { module.deoptimize(cb) }
                module.hook(cb)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val inst = activeInstance
                        val event = chain.getArg(0) as? String
                        val bundle = chain.getArg(1) as? Bundle
                        if (inst != null && !inst.cleanedUp && inst.enabled && event != null && bundle != null) {
                            runCatching { inst.onMwmEvent(event, bundle) }
                                .onFailure { inst.logError("onMwmEvent", it) }
                        }
                        val res = chain.proceed()
                        if (inst != null && !inst.cleanedUp && inst.enabled) {
                            runCatching { inst.syncAllSoon() }
                                .onFailure { inst.logError("${cb.name} sync", it) }
                        }
                        res
                    }
                module.log(Log.INFO, TAG, "NightPearl: hooked event callback ${cb.declaringClass.name}.${cb.name}")
            }.onFailure { logError("hook ${cb.declaringClass.name}.${cb.name}", it) }
        }
    }

    /**
     * Both Classic AOD (`com.vivo.nightpearl.view.Gradient*Layout`) and Integrated AOD
     * (`com.vivo.aod_keyguard.view.GradientFrameLayout`) apply a monochrome `SRC_IN` gradient
     * foreground over child views. Cut out the album cover rect while our bitmap is shown.
     */
    private fun hookGradientOverlay(cl: ClassLoader) {
        val targets = listOf(
            "com.vivo.nightpearl.view.GradientRelativeLayout",
            "com.vivo.nightpearl.view.GradientFrameLayout",
            "com.vivo.nightpearl.view.GradientLinearLayout",
            "com.vivo.aod_keyguard.view.GradientFrameLayout",
        )
        for (className in targets) {
            val c = runCatching { Class.forName(className, false, cl) }.getOrNull() ?: continue
            val m = c.declaredMethods.firstOrNull {
                it.name == "onDrawForeground" &&
                    it.parameterCount == 1 &&
                    it.parameterTypes[0] == Canvas::class.java
            } ?: continue
            if (!hookedMethods.add(m)) continue
            runCatching {
                m.isAccessible = true
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val inst = activeInstance
                        val canvas = chain.getArg(0) as? Canvas
                        val view = chain.thisObject as? View
                        if (inst != null && !inst.cleanedUp && inst.enabled && canvas != null && view != null) {
                            val rect = runCatching { inst.coverRectIn(view) }.getOrNull()
                            if (rect != null && !rect.isEmpty) {
                                canvas.save()
                                try {
                                    canvas.clipOutRect(rect)
                                    return@intercept chain.proceed()
                                } finally {
                                    canvas.restore()
                                }
                            }
                        }
                        chain.proceed()
                    }
            }.onFailure { logError("hook $className.onDrawForeground", it) }
        }
    }

    private fun coverRectIn(ancestor: View): Rect? {
        if (cleanedUp || !enabled || currentBitmap == null) return null
        val snapshot = synchronized(containers) { containers.toList() }
        for (c in snapshot) {
            val b = bindings[c] ?: continue
            if (!isCoverShown(c, b)) continue
            val icon = b.icon ?: injectedViews[c] ?: continue
            if (icon.visibility != View.VISIBLE || icon.width <= 0 || icon.height <= 0) continue
            if (!isDescendantOf(icon, ancestor)) continue
            if (ancestor is ViewGroup) {
                val localRect = Rect(0, 0, icon.width, icon.height)
                val mapped = runCatching {
                    ancestor.offsetDescendantRectToMyCoords(icon, localRect)
                    true
                }.getOrDefault(false)
                if (mapped && !localRect.isEmpty) return localRect
            }
            val ancestorLoc = IntArray(2)
            val iconLoc = IntArray(2)
            ancestor.getLocationInWindow(ancestorLoc)
            icon.getLocationInWindow(iconLoc)
            val left = iconLoc[0] - ancestorLoc[0]
            val top = iconLoc[1] - ancestorLoc[1]
            return Rect(left, top, left + icon.width, top + icon.height)
        }
        return null
    }

    private fun isDescendantOf(view: View, ancestor: View): Boolean {
        var p = view.parent
        while (p is View) {
            if (p === ancestor) return true
            p = p.parent
        }
        return false
    }

    private fun isCoverShown(container: ViewGroup, binding: ContainerBinding): Boolean {
        val bmp = if (!cleanedUp && enabled) currentBitmap else null
        val hasTrackText = binding.tv?.text?.isNotEmpty() == true
        val hasActiveTrack = lastPkg.isNotBlank() && albumPath.isNotBlank()
        return bmp != null && !bmp.isRecycled &&
            container.visibility == View.VISIBLE &&
            (hasTrackText || hasActiveTrack)
    }

    /** Public fallback that picks up the container in ScreenOffClockView/ScreenOffLargeClockView. */
    private fun hookScreenOffFallback(cl: ClassLoader, resolvedMethods: List<Method>) {
        val methods = if (resolvedMethods.isNotEmpty()) {
            resolvedMethods
        } else {
            val fallbackPairs = listOf(
                "com.vivo.nightpearl.view.ScreenOffClockView" to "x",
                "com.vivo.nightpearl.view.LargeClockView.ScreenOffLargeClockView" to "j",
            )
            fallbackPairs.mapNotNull { (className, methodName) ->
                val c = runCatching { Class.forName(className, false, cl) }.getOrNull() ?: return@mapNotNull null
                c.declaredMethods.firstOrNull { it.name == methodName && it.parameterCount == 0 }
            }
        }
        for (m in methods) {
            if (!hookedMethods.add(m)) continue
            runCatching {
                m.isAccessible = true
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        val inst = activeInstance
                        if (inst != null && !inst.cleanedUp && inst.enabled) {
                            runCatching {
                                val container = inst.findMusicContainer(chain.thisObject)
                                val logKey = "${m.declaringClass.simpleName}.${m.name}:${container != null}:${inst.playState}:${inst.lastTrackName.isNotEmpty()}"
                                if (logKey != inst.lastFallbackLogKey) {
                                    inst.lastFallbackLogKey = logKey
                                    inst.module.log(
                                        Log.INFO,
                                        TAG,
                                        "NightPearl clock ${m.declaringClass.simpleName}.${m.name}: " +
                                            "container=${container != null} playState=${inst.playState} " +
                                            "hasTrack=${inst.lastTrackName.isNotEmpty()}",
                                    )
                                }
                                if (container != null) {
                                    inst.bindCover(container)
                                    val mgr = inst.aodMgrSingletonMethod?.invoke(null)
                                    val attached = mgr?.let { inst.aodMgrContainerField?.get(it) }
                                    if (mgr != null && attached !== container) {
                                        runCatching { inst.aodMgrAddViewMethod?.invoke(mgr, container) }
                                    }
                                    if (inst.playState != 3 || inst.lastTrackName.isEmpty()) {
                                        inst.ensureNightPearlMusicBoundSoon(forceRefresh = true)
                                    }
                                    inst.refreshCoverFallbackIfNeeded(container.context)
                                    inst.syncAllSoon()
                                }
                            }.onFailure { inst.logError("${m.declaringClass.simpleName}.${m.name} sync", it) }
                        }
                        res
                    }
            }.onFailure { logError("hook ${m.declaringClass.name}.${m.name}", it) }
        }
    }

    /* ------------------------------------------------------------------------------------ */
    /* MWM hooks (OS 5 / OS 6 / OS 7 — standalone & com.vivo.sps)                           */
    /* ------------------------------------------------------------------------------------ */

    private fun hookMwmExpandEventsFallback(cl: ClassLoader): Boolean {
        val svcCls = runCatching {
            Class.forName("com.vivo.musicwidgetmix.service.MusicWidgetMixService", false, cl)
        }.getOrNull() ?: return false
        var hooked = false
        for (inner in svcCls.declaredClasses) {
            if (!Binder::class.java.isAssignableFrom(inner)) continue
            val candidates = inner.declaredMethods.filter {
                !Modifier.isStatic(it.modifiers) &&
                    it.parameterCount == 2 &&
                    List::class.java.isAssignableFrom(it.parameterTypes[0]) &&
                    it.parameterTypes[1].isInterface &&
                    it.returnType == Void.TYPE
            }
            for (m in candidates) {
                if (hookMwmExpandEventsMethod(m)) hooked = true
            }
        }
        return hooked
    }

    private fun hookMwmExpandEventsMethod(m: Method): Boolean {
        if (!hookedMethods.add(m)) return true
        return runCatching {
            m.isAccessible = true
            module.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val inst = activeInstance
                    if (inst == null || inst.cleanedUp || !inst.enabled) return@intercept chain.proceed()
                    val raw = chain.getArg(0) as? List<*> ?: return@intercept chain.proceed()
                    val list = ArrayList<String>(raw.size + 1)
                    for (e in raw) if (e is String) list.add(e)
                    val isMusicListener = list.contains("EVENT_MUSIC_INFO_INIT") ||
                        list.contains("EVENT_PLAY_STATE_CHANGED")
                    if (isMusicListener && !list.contains("EVENT_ALBUM_PATH_CHANGED")) {
                        list.add("EVENT_ALBUM_PATH_CHANGED")
                        val args = chain.args.toTypedArray()
                        args[0] = list
                        return@intercept chain.proceed(args)
                    }
                    chain.proceed()
                }
            true
        }.onFailure { logError("MWM hook ${m.declaringClass.name}.${m.name}", it) }.getOrDefault(false)
    }

    private fun hookMwmWhitelistFallback(cl: ClassLoader): Int {
        val d = runCatching { Class.forName("com.vivo.musicwidgetmix.utils.d", false, cl) }.getOrNull()
            ?: return 0
        val names = when {
            Build.VERSION.SDK_INT <= 35 -> listOf("P", "Q")
            Build.VERSION.SDK_INT == 36 -> listOf("Z", "W", "a0", "d0")
            else -> listOf("Z", "d0", "e0")
        }
        var count = 0
        for (name in names) {
            val m = d.declaredMethods.firstOrNull {
                it.name == name &&
                    Modifier.isStatic(it.modifiers) &&
                    it.parameterCount == 2 &&
                    it.parameterTypes[0] == Context::class.java &&
                    it.parameterTypes[1] == String::class.java &&
                    it.returnType == Boolean::class.javaPrimitiveType
            } ?: continue
            if (hookMwmWhitelistMethod(m)) count++
        }
        return count
    }

    private fun hookMwmWhitelistMethod(m: Method): Boolean {
        if (!hookedMethods.add(m)) return true
        return runCatching {
            m.isAccessible = true
            module.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val orig = chain.proceed() as? Boolean ?: false
                    if (orig) return@intercept true
                    val inst = activeInstance
                    if (inst == null || inst.cleanedUp || !inst.enabled) return@intercept false
                    val ctx = chain.getArg(0) as? Context ?: return@intercept false
                    val pkg = chain.getArg(1) as? String ?: return@intercept false
                    pkg.isNotEmpty() && inst.hasActiveMediaSession(ctx, pkg)
                }
            true
        }.onFailure { logError("MWM hook ${m.declaringClass.name}.${m.name}", it) }.getOrDefault(false)
    }

    private fun hasActiveMediaSession(ctx: Context, pkg: String): Boolean {
        return runCatching {
            val app = ctx.applicationContext
            val msm = app.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return false
            val sessions: List<MediaController>? = runCatching { msm.getActiveSessions(null) }.getOrNull()
                ?: runCatching {
                    msm.getActiveSessions(ComponentName(app, NotificationListenerService::class.java))
                }.getOrNull()
            sessions?.any { it.packageName == pkg } == true
        }.getOrDefault(false)
    }

    /* ------------------------------------------------------------------------------------ */
    /* Track state / cover loading                                                          */
    /* ------------------------------------------------------------------------------------ */

    private fun onMwmEvent(event: String, b: Bundle) {
        if (cleanedUp) return
        when (event) {
            "EVENT_PLAY_STATE_CHANGED" -> {
                playState = b.getInt("playState", playState)
                if (playState == 0) {
                    lastPkg = ""
                    syncAllSoon()
                } else if (playState == 3 && currentBitmap == null) {
                    appContext()?.let { refreshCoverFallbackIfNeeded(it) }
                }
            }
            "EVENT_PLAYING_APP_CHANGED" -> {
                val pkg = b.getString("packageName").orEmpty()
                if (pkg != lastPkg) {
                    lastPkg = pkg
                    lastTrackName = ""
                    lastArtistName = ""
                    playState = 0
                    val albumJustArrived = SystemClock.elapsedRealtime() - lastAlbumEventAt < 1500L
                    if (albumJustArrived) {
                        syncAllSoon()
                    } else {
                        clearCover()
                    }
                }
            }
            "EVENT_MUSIC_INFO_INIT" -> {
                lastPkg = b.getString("packageName").orEmpty()
                playState = b.getInt("playState", playState)
                lastTrackName = b.getString("trackName").orEmpty()
                lastArtistName = b.getString("artistName").orEmpty()
                val path = b.getString("albumPath").orEmpty()
                if (path.isNotBlank()) {
                    setAlbumPath(path)
                } else {
                    appContext()?.let { refreshCoverFallbackIfNeeded(it) }
                }
            }
            "EVENT_SONG_INFO_CHANGED" -> {
                lastTrackName = b.getString("trackName").orEmpty()
                lastArtistName = b.getString("artistName").orEmpty()
                if (currentBitmap == null || albumPath.isEmpty()) {
                    appContext()?.let { refreshCoverFallbackIfNeeded(it) }
                }
            }
            "EVENT_ALBUM_PATH_CHANGED" -> {
                val path = b.getString("albumPath").orEmpty()
                if (path.isNotBlank()) {
                    setAlbumPath(path)
                } else {
                    appContext()?.let { refreshCoverFallbackIfNeeded(it) }
                }
            }
        }
    }

    private fun refreshCoverFallbackIfNeeded(ctx: Context) {
        if (cleanedUp || !enabled) return
        val snap = queryActiveMedia(ctx) ?: return
        applyMediaSnapshotCover(ctx, snap)
    }

    private fun clearCover() {
        loadToken++
        albumPath = ""
        lastMediaArtKey = ""
        lastMediaTrackKey = ""
        currentBitmap = null
        syncAllSoon()
    }

    private fun setAlbumPath(path: String) {
        if (cleanedUp) return
        val p = path.trim()
        lastAlbumEventAt = SystemClock.elapsedRealtime()
        if (p == albumPath && (p.isEmpty() || currentBitmap != null)) return
        albumPath = p
        loadToken++
        if (p.isEmpty()) {
            val ctx = appContext()
            val fallback = ctx?.let { queryActiveMedia(it) }
            if (fallback?.artBitmap != null) {
                applyMediaSnapshotCover(ctx, fallback)
            } else {
                currentBitmap = null
                syncAllSoon()
            }
            return
        }
        val cached = bitmapCache.get(p)
        if (cached != null && !cached.isRecycled) {
            currentBitmap = cached
            syncAllSoon()
            return
        }
        val token = loadToken
        val ctx = appContext()
        if (ctx == null) {
            currentBitmap = null
            syncAllSoon()
            return
        }
        val exec = getOrCreateExecutor() ?: return
        runCatching {
            exec.execute {
                if (cleanedUp || token != loadToken) return@execute
                val decoded = decodeCover(ctx, p)
                if (cleanedUp) return@execute
                mainHandler.post {
                    if (cleanedUp || token != loadToken || albumPath != p) return@post
                    if (decoded != null) {
                        currentBitmap = decoded
                        bitmapCache.put(p, decoded)
                        syncAllContainers()
                    } else {
                        val fallback = queryActiveMedia(ctx)
                        if (fallback?.artBitmap != null) {
                            applyMediaSnapshotCover(ctx, fallback)
                        } else {
                            currentBitmap = null
                            syncAllContainers()
                        }
                    }
                }
            }
        }
    }

    private fun decodeCover(ctx: Context, path: String): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            openCoverStream(ctx, path)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / sample > 128 || bounds.outHeight / sample > 128) sample *= 2
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = openCoverStream(ctx, path)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
            val rounded = roundBitmap(raw, ctx.resources.displayMetrics.density * 5f)
            if (raw !== rounded && !raw.isRecycled) raw.recycle()
            rounded
        } catch (_: Throwable) {
            null
        }
    }

    private fun openCoverStream(ctx: Context, path: String): InputStream? {
        return when {
            path.startsWith("content://") -> ctx.contentResolver.openInputStream(android.net.Uri.parse(path))
            path.startsWith("file://") -> android.net.Uri.parse(path).path?.let { FileInputStream(File(it)) }
            else -> FileInputStream(File(path))
        }
    }

    private fun roundBitmap(src: Bitmap, radiusPx: Float): Bitmap {
        val side = min(src.width, src.height).coerceAtLeast(1)
        val outSize = min(side, 128).coerceAtLeast(1)
        val out = Bitmap.createBitmap(outSize, outSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val rect = RectF(0f, 0f, outSize.toFloat(), outSize.toFloat())
        val r = min(radiusPx, outSize / 2f)
        val path = android.graphics.Path().apply {
            addRoundRect(rect, r, r, android.graphics.Path.Direction.CW)
        }
        canvas.clipPath(path)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val sx = ((src.width - side) / 2).coerceAtLeast(0)
        val sy = ((src.height - side) / 2).coerceAtLeast(0)
        canvas.drawBitmap(src, Rect(sx, sy, sx + side, sy + side), Rect(0, 0, outSize, outSize), paint)
        return out
    }

    /* ------------------------------------------------------------------------------------ */
    /* Container binding / cover injection                                                  */
    /* ------------------------------------------------------------------------------------ */

    private fun idName(v: View): String? = runCatching {
        if (v.id == View.NO_ID) null else v.resources.getResourceEntryName(v.id)
    }.getOrNull()

    private fun isMusicContainer(v: View): Boolean = idName(v) == "ll_aod_music_container"

    private fun findMusicContainer(obj: Any?): ViewGroup? {
        if (obj == null) return null
        for (f in obj.javaClass.declaredFields) {
            if (!View::class.java.isAssignableFrom(f.type)) continue
            val v = runCatching { f.isAccessible = true; f.get(obj) as? View }.getOrNull() ?: continue
            if (v is ViewGroup) {
                if (isMusicContainer(v)) return v
                findContainerInTree(v)?.let { return it }
                if (looksLikeMusicContainer(v)) return v
            }
        }
        if (obj is ViewGroup) {
            findContainerInTree(obj)?.let { return it }
            for (f in obj.javaClass.declaredFields) {
                if (!ViewGroup::class.java.isAssignableFrom(f.type)) continue
                val vg = runCatching { f.isAccessible = true; f.get(obj) as? ViewGroup }.getOrNull() ?: continue
                if (looksLikeMusicContainer(vg)) return vg
            }
            if (looksLikeMusicContainer(obj) && obj.childCount <= 4) return obj
        }
        return null
    }

    private fun findContainerInTree(root: View): ViewGroup? {
        if (root is ViewGroup && isMusicContainer(root)) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val c = root.getChildAt(i) ?: continue
                findContainerInTree(c)?.let { return it }
            }
        }
        return null
    }

    private fun looksLikeMusicContainer(vg: ViewGroup): Boolean {
        if (vg.childCount !in 2..4) return false
        var hasText = false
        var hasImage = false
        for (i in 0 until vg.childCount) {
            val c = vg.getChildAt(i)
            if (c is TextView) hasText = true
            if (c is ImageView && c.tag != COVER_TAG) hasImage = true
        }
        return hasText && hasImage
    }

    private fun findMusicViews(root: ViewGroup): Pair<ImageView?, TextView?> {
        var icon: ImageView? = null
        var tv: TextView? = null
        fun walk(v: View) {
            if (v !== root) {
                val name = idName(v)
                if (v is ImageView && v.tag != COVER_TAG) {
                    if (name == "aod_music_icon") icon = v
                    else if (icon == null) icon = v
                }
                if (v is TextView) {
                    if (name == "tv_track_and_artist_name") tv = v
                    else if (tv == null) tv = v
                }
            }
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) {
                    val c = v.getChildAt(i) ?: continue
                    walk(c)
                }
            }
        }
        walk(root)
        return icon to tv
    }

    private fun bindCover(container: ViewGroup) {
        if (cleanedUp) return
        containers.add(container)
        if (bindings.containsKey(container)) return
        val (icon, tv) = findMusicViews(container)
        if (icon == null && tv == null) return
        val iconLp = icon?.layoutParams
        val binding = ContainerBinding(
            icon = icon,
            tv = tv,
            originalIconDrawable = icon?.drawable,
            originalIconWidth = iconLp?.width ?: ViewGroup.LayoutParams.WRAP_CONTENT,
            originalIconHeight = iconLp?.height ?: ViewGroup.LayoutParams.WRAP_CONTENT,
            originalScaleType = icon?.scaleType,
            originalTintList = icon?.imageTintList,
            originalColorFilter = icon?.colorFilter,
        )
        bindings[container] = binding
        applyToContainer(container, binding, currentBitmap)
    }

    private fun applyToContainer(container: ViewGroup, binding: ContainerBinding, bmp: Bitmap?) {
        val ctx = container.context
        if (cleanedUp || bmp == null || !isCoverShown(container, binding)) {
            restoreBinding(container, binding, removeInjected = false)
            return
        }
        val target: ImageView = binding.icon ?: ensureInjectedIcon(container) ?: return
        val size = dp(ctx, 22f)
        val lp = target.layoutParams
        if (lp != null && (lp.width != size || lp.height != size)) {
            lp.width = size
            lp.height = size
            target.layoutParams = lp
            target.requestLayout()
        }
        target.imageTintList = null
        target.clearColorFilter()
        target.scaleType = ImageView.ScaleType.CENTER_CROP
        target.setImageBitmap(bmp)
        target.visibility = View.VISIBLE
        container.invalidate()
    }

    private fun ensureInjectedIcon(container: ViewGroup): ImageView? {
        injectedViews[container]?.let { return it }
        return runCatching {
            val ctx = container.context
            val size = dp(ctx, 22f)
            val iv = ImageView(ctx).apply {
                tag = COVER_TAG
                scaleType = ImageView.ScaleType.CENTER_CROP
                visibility = View.VISIBLE
            }
            val lp: ViewGroup.LayoutParams = when (container) {
                is LinearLayout -> LinearLayout.LayoutParams(size, size)
                is FrameLayout -> FrameLayout.LayoutParams(size, size)
                else -> ViewGroup.LayoutParams(size, size)
            }
            injectedViews[container] = iv
            container.addView(iv, 0, lp)
            iv
        }.getOrNull()
    }

    private fun syncAllSoon() {
        if (cleanedUp) return
        mainHandler.post {
            if (!cleanedUp) syncAllContainers()
        }
    }

    private fun syncAllContainers() {
        if (cleanedUp) return
        val snapshot = synchronized(containers) { containers.toList() }
        for (c in snapshot) {
            val b = bindings[c] ?: continue
            syncContainerBitmap(c, b)
        }
    }

    private fun syncContainerBitmap(container: ViewGroup, binding: ContainerBinding) {
        if (!isSystemUiHost) {
            if (enabled && playState == 3) {
                val line = formatAodTrackLine(lastTrackName, lastArtistName)
                if (line.isNotEmpty()) {
                    val forced = classicForcedVisible[container] == true
                    if (binding.tv != null && (forced || binding.tv.text.isNullOrEmpty()) &&
                        binding.tv.text?.toString() != line
                    ) {
                        binding.tv.text = line
                    }
                    if (container.visibility != View.VISIBLE) {
                        container.visibility = View.VISIBLE
                        classicForcedVisible[container] = true
                    }
                }
            } else if (classicForcedVisible.remove(container) == true) {
                container.visibility = View.GONE
            }
        }
        val bmp = if (enabled) currentBitmap else null
        if (bmp != null && isCoverShown(container, binding)) {
            applyToContainer(container, binding, bmp)
        } else {
            restoreBinding(container, binding, removeInjected = false)
            if (!enabled && systemUiForcedVisible[container] == true) {
                container.visibility = View.GONE
                systemUiForcedVisible[container] = false
            }
        }
    }

    private fun restoreBinding(
        container: ViewGroup,
        binding: ContainerBinding,
        removeInjected: Boolean,
    ) {
        injectedViews[container]?.let { iv ->
            if (removeInjected) {
                runCatching { (iv.parent as? ViewGroup)?.removeView(iv) }
            } else {
                iv.visibility = View.GONE
            }
        }
        val icon = binding.icon ?: return
        runCatching {
            if (binding.originalScaleType != null) icon.scaleType = binding.originalScaleType
            icon.imageTintList = binding.originalTintList
            icon.colorFilter = binding.originalColorFilter
            icon.setImageDrawable(binding.originalIconDrawable)
            val lp = icon.layoutParams
            if (lp != null) {
                lp.width = binding.originalIconWidth
                lp.height = binding.originalIconHeight
                icon.layoutParams = lp
                icon.requestLayout()
            }
            icon.visibility = View.VISIBLE
        }.onFailure { logError("restoreBinding", it) }
    }

    private fun dp(ctx: Context, value: Float): Int = (value * ctx.resources.displayMetrics.density + 0.5f).toInt()

    private fun appContext(): Context? = runCatching {
        val at = Class.forName("android.app.ActivityThread")
        (at.getMethod("currentApplication").invoke(null) as? Application)?.applicationContext
    }.getOrNull()

    companion object {
        private const val TAG = "OriginHooks/NightPearlAod"
        private const val COVER_TAG = "originhooks_np_cover"
        private const val AOD_KEYGUARD_PKG_PREFIX = "com.vivo.aod_keyguard."
        private const val AOD_KEYGUARD_CONTAINER_CLASS = "com.vivo.aod_keyguard.view.AodKeyguardViewContainer"
        private const val COVER_RETRY_DELAY_MS = 900L
        private val OBF_CLASS_REGEX = Regex("[a-z0-9]{1,3}\\.[a-z]")
        private val KNOWN_AOD_MANAGER_CLASSES = listOf("v4.a", "j6.a", "s9.a")
        private val SCREEN_OFF_CLOCK_CLASSES = listOf(
            "com.vivo.nightpearl.view.ScreenOffClockView",
            "com.vivo.nightpearl.view.LargeClockView.ScreenOffLargeClockView",
        )

        @Volatile private var activeInstance: NightPearlAodMusicHook? = null
    }
}
