package com.originhooks.app.xposed.handlers

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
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
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.min

/**
 * OriginOS 5 NightPearl (`com.vivo.nightpearl`) AOD music bridge.
 *
 * OriginOS 5 renders third-party AOD music through `v4.a` ("AodMusicManager") instead of the
 * `com.vivo.aod` package used by OriginOS 6. This hook:
 *  - bypasses NightPearl's package whitelist (`v4.a.y`) while the feature is enabled;
 *  - feeds `EVENT_ALBUM_PATH_CHANGED` into NightPearl's MWM subscription by extending the
 *    listener list in `MusicWidgetMixService` (`b.K`);
 *  - optionally widens MWM's third-party player whitelist (`utils.d.P`) to any package with an
 *    active MediaSession;
 *  - injects the current album cover into `ll_aod_music_container` / `aod_music_icon` while the
 *    AOD music view is visible, restoring the original icon when paused/hidden/disabled.
 *
 * All hooks are PROTECTIVE and guarded; when the feature is off or classes are missing the
 * original behavior is kept untouched.
 */
class NightPearlAodMusicHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_ISLAND_AOD_MUSIC)

    @Volatile private var enabled: Boolean = false
    @Volatile private var lastPkg: String = ""
    @Volatile private var playState: Int = 0
    @Volatile private var albumPath: String = ""
    @Volatile private var lastAlbumEventAt: Long = 0L
    @Volatile private var currentBitmap: Bitmap? = null
    @Volatile private var loadToken: Int = 0

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "OriginHooks-NightPearlCover").apply { isDaemon = true }
    }
    private val bitmapCache = LruCache<String, Bitmap>(8)
    private val containers: MutableSet<ViewGroup> = Collections.synchronizedSet(
        Collections.newSetFromMap(WeakHashMap()),
    )
    private val bindings = Collections.synchronizedMap(WeakHashMap<ViewGroup, ContainerBinding>())
    private val injectedViews = Collections.synchronizedMap(WeakHashMap<ViewGroup, ImageView>())

    private data class ContainerBinding(
        val icon: ImageView?,
        val tv: TextView?,
        val originalIconDrawable: Drawable?,
        val originalIconWidth: Int,
        val originalIconHeight: Int,
        val originalScaleType: ImageView.ScaleType?,
    )

    /** Process `com.vivo.nightpearl` (AOD views + v4.a AodMusicManager). */
    fun installNightPearl(cl: ClassLoader) {
        activeInstance = this
        reloadConfig()

        val mgr = findAodManagerClass(cl)
        if (mgr != null) {
            hookManagerWhitelist(mgr)
            hookManagerUi(mgr)
            hookManagerEvents(mgr, cl)
            module.log(Log.INFO, TAG, "NightPearl: hooked ${mgr.name}")
        } else {
            module.log(Log.WARN, TAG, "NightPearl: v4.a (AodMusicManager) not found; UI fallback only")
        }
        hookScreenOffFallback(cl)
        hookGradientOverlay(cl)
    }

    /** Process `com.vivo.musicwidgetmix`. */
    fun installMusicWidgetMix(cl: ClassLoader) {
        activeInstance = this
        reloadConfig()
        runCatching {
            val inner = Class.forName("com.vivo.musicwidgetmix.service.MusicWidgetMixService\$b", false, cl)
            hookMwmExpandEvents(inner)
        }.onFailure { module.log(Log.WARN, TAG, "MWM: hook b.K failed: ${it.message}") }
        runCatching {
            val d = Class.forName("com.vivo.musicwidgetmix.utils.d", false, cl)
            hookMwmWhitelist(d)
        }.onFailure { module.log(Log.WARN, TAG, "MWM: hook d.P failed: ${it.message}") }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key != null && key != enabledKey) return
        reloadConfig()
        syncAllSoon()
    }

    fun cleanupForHotReload() {
        enabled = false
        currentBitmap = null
        albumPath = ""
        loadToken++
        lastPkg = ""
        playState = 0
        lastAlbumEventAt = 0L
        val snapshot = synchronized(containers) { containers.toList() }
        for (c in snapshot) bindings[c]?.let { restoreBinding(c, it) }
        synchronized(containers) { containers.clear() }
        bindings.clear()
        injectedViews.clear()
        bitmapCache.evictAll()
        if (activeInstance === this) activeInstance = null
    }

    private fun reloadConfig() {
        val p = runCatching { prefsProvider() }.getOrNull() ?: return
        enabled = runCatching { p.getBoolean(enabledKey, false) }.getOrDefault(false)
    }

    private fun logError(where: String, t: Throwable) {
        module.log(Log.WARN, TAG, "$where: ${t.javaClass.simpleName}: ${t.message}")
    }

    /* ------------------------------------------------------------------------------------ */
    /* NightPearl v4.a hooks                                                                */
    /* ------------------------------------------------------------------------------------ */

    private fun findAodManagerClass(cl: ClassLoader): Class<*>? {
        val direct = runCatching { Class.forName("v4.a", false, cl) }.getOrNull()
        if (direct != null && looksLikeAodManager(direct)) return direct

        // Fallback: scan short obfuscated class names in the NightPearl APK. Best effort only.
        val ctx = appContext() ?: return null
        val apk = runCatching { ctx.packageCodePath }.getOrNull() ?: return null
        return runCatching {
            val dexCls = Class.forName("dalvik.system.DexFile")
            val ctor = dexCls.getDeclaredConstructor(String::class.java).apply { isAccessible = true }
            val dex = ctor.newInstance(apk)
            val entries = dexCls.getMethod("entries").invoke(dex) as? java.util.Enumeration<*>
            while (entries != null && entries.hasMoreElements()) {
                val name = entries.nextElement() as? String ?: continue
                if (!Regex("[a-z0-9]{1,3}\\.[a-z]").matches(name)) continue
                val c = runCatching { Class.forName(name, false, cl) }.getOrNull() ?: continue
                if (looksLikeAodManager(c)) return@runCatching c
            }
            null
        }.getOrNull()
    }

    private fun looksLikeAodManager(cls: Class<*>): Boolean {
        if (cls.isInterface) return false
        val ms = cls.declaredMethods
        fun has(name: String, vararg params: Class<*>): Boolean =
            ms.any { it.name == name && it.parameterTypes.size == params.size && it.parameterTypes.contentEquals(params) }
        if (!has("p", ViewGroup::class.java)) return false
        if (!has("G") || !has("D") || !has("C") || !has("u")) return false
        return cls.declaredFields.any { f ->
            if (f.type != List::class.java) return@any false
            runCatching {
                f.isAccessible = true
                (f.get(null) as? List<*>)?.contains("EVENT_MUSIC_INFO_INIT") == true
            }.getOrDefault(false)
        }
    }

    private fun hookManagerWhitelist(cls: Class<*>) {
        val y = cls.declaredMethods.firstOrNull {
            it.name == "y" && it.parameterCount == 1 &&
                it.parameterTypes[0] == String::class.java &&
                it.returnType == Boolean::class.javaPrimitiveType
        } ?: run { module.log(Log.WARN, TAG, "v4.a.y not found"); return }
        runCatching {
            y.isAccessible = true
            module.hook(y)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val inst = activeInstance
                    if (inst != null && inst.enabled) return@intercept false
                    chain.proceed()
                }
        }.onFailure { logError("hook v4.a.y", it) }
    }

    private fun hookManagerUi(cls: Class<*>) {
        val ms = cls.declaredMethods
        val p = ms.firstOrNull {
            it.name == "p" && it.parameterCount == 1 && ViewGroup::class.java.isAssignableFrom(it.parameterTypes[0])
        }
        if (p != null) {
            runCatching {
                p.isAccessible = true
                module.hook(p)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        val inst = activeInstance
                        if (inst != null && inst.enabled) {
                            runCatching {
                                (chain.getArg(0) as? ViewGroup)?.let { inst.bindCover(it) }
                                inst.syncAllSoon()
                            }.onFailure { inst.logError("v4.a.p sync", it) }
                        }
                        res
                    }
            }.onFailure { logError("hook v4.a.p", it) }
        }

        for (name in arrayOf("G", "C", "D")) {
            val m = ms.firstOrNull { it.name == name && it.parameterCount == 0 } ?: continue
            runCatching {
                m.isAccessible = true
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        val inst = activeInstance
                        if (inst != null && inst.enabled) {
                            runCatching {
                                inst.findMusicContainer(chain.thisObject)?.let { inst.bindCover(it) }
                                inst.syncAllSoon()
                            }.onFailure { inst.logError("v4.a.$name sync", it) }
                        }
                        res
                    }
            }.onFailure { logError("hook v4.a.$name", it) }
        }
    }

    private fun hookManagerEvents(cls: Class<*>, cl: ClassLoader) {
        val inner = cls.declaredClasses.firstOrNull { c ->
            c.declaredMethods.any {
                it.name == "z" && it.parameterCount == 2 &&
                    it.parameterTypes[0] == String::class.java &&
                    Bundle::class.java.isAssignableFrom(it.parameterTypes[1])
            }
        } ?: runCatching { Class.forName("${cls.name}\$b", false, cl) }.getOrNull() ?: return
        val z = inner.declaredMethods.firstOrNull {
            it.name == "z" && it.parameterCount == 2 &&
                it.parameterTypes[0] == String::class.java &&
                Bundle::class.java.isAssignableFrom(it.parameterTypes[1])
        } ?: run { module.log(Log.WARN, TAG, "v4.a\$b.z not found"); return }
        runCatching {
            z.isAccessible = true
            module.hook(z)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val inst = activeInstance
                    val event = chain.getArg(0) as? String
                    val bundle = chain.getArg(1) as? Bundle
                    if (inst != null && inst.enabled && event != null && bundle != null) {
                        runCatching { inst.onMwmEvent(event, bundle) }.onFailure { inst.logError("onMwmEvent", it) }
                    }
                    val res = chain.proceed()
                    if (inst != null && inst.enabled) {
                        runCatching { inst.syncAllSoon() }.onFailure { inst.logError("z sync", it) }
                    }
                    res
                }
        }.onFailure { logError("hook v4.a\$b.z", it) }
    }

    /**
     * AOD clock layouts apply a monochrome `SRC_IN` gradient foreground over all child views
     * (clock digits, battery, music row). That would paint the album cover as a flat silhouette,
     * so cut the cover rect out of the gradient pass while our bitmap is on screen.
     */
    private fun hookGradientOverlay(cl: ClassLoader) {
        val targets = listOf(
            "com.vivo.nightpearl.view.GradientRelativeLayout",
            "com.vivo.nightpearl.view.GradientFrameLayout",
            "com.vivo.nightpearl.view.GradientLinearLayout",
        )
        for (className in targets) {
            val c = runCatching { Class.forName(className, false, cl) }.getOrNull() ?: continue
            if (!hookedClasses.add(c)) continue
            val m = c.declaredMethods.firstOrNull {
                it.name == "onDrawForeground" && it.parameterCount == 1 &&
                    it.parameterTypes[0] == Canvas::class.java
            } ?: continue
            runCatching {
                m.isAccessible = true
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val inst = activeInstance
                        val canvas = chain.getArg(0) as? Canvas
                        val view = chain.thisObject as? View
                        if (inst != null && inst.enabled && canvas != null && view != null) {
                            val rect = runCatching { inst.coverRectIn(view) }.getOrNull()
                            if (rect != null && !rect.isEmpty) {
                                canvas.save()
                                canvas.clipOutRect(rect)
                                val res = chain.proceed()
                                canvas.restore()
                                return@intercept res
                            }
                        }
                        chain.proceed()
                    }
            }.onFailure { logError("hook $className.onDrawForeground", it) }
        }
    }

    private fun coverRectIn(ancestor: View): Rect? {
        if (!enabled || currentBitmap == null) return null
        val snapshot = synchronized(containers) { containers.toList() }
        for (c in snapshot) {
            val b = bindings[c] ?: continue
            if (!isCoverShown(c, b)) continue
            val icon = b.icon ?: continue
            if (icon.visibility != View.VISIBLE || icon.width <= 0 || icon.height <= 0) continue
            if (!isDescendantOf(icon, ancestor)) continue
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
        val bmp = if (enabled) currentBitmap else null
        return bmp != null && !bmp.isRecycled &&
            container.visibility == View.VISIBLE &&
            binding.tv?.text?.isNotEmpty() == true
    }

    /** Public fallback that picks up the container in ScreenOffClockView/ScreenOffLargeClockView. */
    private fun hookScreenOffFallback(cl: ClassLoader) {
        val targets = listOf(
            "com.vivo.nightpearl.view.ScreenOffClockView" to "x",
            "com.vivo.nightpearl.view.LargeClockView.ScreenOffLargeClockView" to "j",
        )
        for ((className, methodName) in targets) {
            val c = runCatching { Class.forName(className, false, cl) }.getOrNull() ?: continue
            if (!hookedClasses.add(c)) continue
            val m = c.declaredMethods.firstOrNull { it.name == methodName && it.parameterCount == 0 } ?: continue
            runCatching {
                m.isAccessible = true
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        val inst = activeInstance
                        if (inst != null && inst.enabled) {
                            runCatching {
                                inst.findMusicContainer(chain.thisObject)?.let {
                                    inst.bindCover(it)
                                    inst.syncAllSoon()
                                }
                            }.onFailure { inst.logError("$className.$methodName sync", it) }
                        }
                        res
                    }
            }.onFailure { logError("hook $className.$methodName", it) }
        }
    }

    /* ------------------------------------------------------------------------------------ */
    /* MWM hooks                                                                            */
    /* ------------------------------------------------------------------------------------ */

    private fun hookMwmExpandEvents(inner: Class<*>) {
        val candidates = inner.declaredMethods.filter {
            it.parameterCount == 2 &&
                List::class.java.isAssignableFrom(it.parameterTypes[0]) &&
                it.returnType == Void.TYPE
        }
        val k = candidates.firstOrNull { it.name == "K" } ?: candidates.firstOrNull() ?: return
        runCatching {
            k.isAccessible = true
            module.hook(k)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val inst = activeInstance
                    if (inst == null || !inst.enabled) return@intercept chain.proceed()
                    val raw = chain.getArg(0) as? List<*> ?: return@intercept chain.proceed()
                    val list = ArrayList<String>(raw.size + 1)
                    for (e in raw) if (e is String) list.add(e)
                    val isMusicListener = list.contains("EVENT_MUSIC_INFO_INIT") || list.contains("EVENT_PLAY_STATE_CHANGED")
                    if (isMusicListener && !list.contains("EVENT_ALBUM_PATH_CHANGED")) {
                        list.add("EVENT_ALBUM_PATH_CHANGED")
                        val args = chain.args.toTypedArray()
                        args[0] = list
                        return@intercept chain.proceed(args)
                    }
                    chain.proceed()
                }
        }.onFailure { logError("MWM hook b.K", it) }
    }

    private fun hookMwmWhitelist(d: Class<*>) {
        val p = d.declaredMethods.firstOrNull {
            it.name == "P" && it.parameterCount == 2 &&
                it.parameterTypes[0] == Context::class.java &&
                it.parameterTypes[1] == String::class.java &&
                it.returnType == Boolean::class.javaPrimitiveType
        } ?: run { module.log(Log.WARN, TAG, "MWM d.P not found"); return }
        runCatching {
            p.isAccessible = true
            module.hook(p)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val orig = chain.proceed() as? Boolean ?: false
                    if (orig) return@intercept true
                    val inst = activeInstance
                    if (inst == null || !inst.enabled) return@intercept false
                    val ctx = chain.getArg(0) as? Context ?: return@intercept false
                    val pkg = chain.getArg(1) as? String ?: return@intercept false
                    pkg.isNotEmpty() && inst.hasActiveMediaSession(ctx, pkg)
                }
        }.onFailure { logError("MWM hook d.P", it) }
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
        when (event) {
            "EVENT_PLAY_STATE_CHANGED" -> {
                playState = b.getInt("playState", playState)
            }
            "EVENT_PLAYING_APP_CHANGED" -> {
                val pkg = b.getString("packageName").orEmpty()
                if (pkg != lastPkg) {
                    lastPkg = pkg
                    playState = 0
                    // MWM can deliver EVENT_ALBUM_PATH_CHANGED for the new track just before this
                    // event; keep that freshly loaded cover instead of clearing it immediately.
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
                setAlbumPath(b.getString("albumPath").orEmpty())
            }
            "EVENT_SONG_INFO_CHANGED" -> {
                // Metadata can arrive after EVENT_ALBUM_PATH_CHANGED for the new track, so do not
                // drop the cover here; MWM sends an explicit empty albumPath when art is absent.
            }
            "EVENT_ALBUM_PATH_CHANGED" -> {
                setAlbumPath(b.getString("albumPath").orEmpty())
            }
        }
    }

    private fun clearCover() {
        loadToken++
        albumPath = ""
        currentBitmap = null
        syncAllSoon()
    }

    private fun setAlbumPath(path: String) {
        val p = path.trim()
        lastAlbumEventAt = SystemClock.elapsedRealtime()
        if (p == albumPath && (p.isEmpty() || currentBitmap != null)) return
        albumPath = p
        loadToken++
        if (p.isEmpty()) {
            currentBitmap = null
            syncAllSoon()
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
        executor.execute {
            val decoded = decodeCover(ctx, p)
            mainHandler.post {
                if (token != loadToken || albumPath != p) return@post
                currentBitmap = decoded
                if (decoded != null) bitmapCache.put(p, decoded)
                syncAllContainers()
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
            roundBitmap(raw, ctx.resources.displayMetrics.density * 5f)
        } catch (t: Throwable) {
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
        )
        bindings[container] = binding
        applyToContainer(container, binding, currentBitmap)
    }

    private fun applyToContainer(container: ViewGroup, binding: ContainerBinding, bmp: Bitmap?) {
        val ctx = container.context
        if (bmp == null || !isCoverShown(container, binding)) {
            restoreBinding(container, binding)
            return
        }
        val target: ImageView = binding.icon ?: ensureInjectedIcon(container) ?: return
        val size = dp(ctx, 22f)
        val lp = target.layoutParams
        if (lp != null && (lp.width != size || lp.height != size)) {
            lp.width = size
            lp.height = size
            target.layoutParams = lp
        }
        target.scaleType = ImageView.ScaleType.CENTER_CROP
        target.setImageBitmap(bmp)
        target.visibility = View.VISIBLE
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
        mainHandler.post { syncAllContainers() }
    }

    private fun syncAllContainers() {
        val snapshot = synchronized(containers) { containers.toList() }
        val bmp = if (enabled) currentBitmap else null
        for (c in snapshot) {
            val b = bindings[c] ?: continue
            if (bmp != null && isCoverShown(c, b)) {
                applyToContainer(c, b, bmp)
            } else {
                restoreBinding(c, b)
            }
        }
    }

    private fun restoreBinding(container: ViewGroup, binding: ContainerBinding) {
        injectedViews[container]?.let { it.visibility = View.GONE }
        val icon = binding.icon ?: return
        runCatching {
            if (binding.originalScaleType != null) icon.scaleType = binding.originalScaleType
            icon.setImageDrawable(binding.originalIconDrawable)
            val lp = icon.layoutParams
            if (lp != null) {
                lp.width = binding.originalIconWidth
                lp.height = binding.originalIconHeight
                icon.layoutParams = lp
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

        @Volatile private var activeInstance: NightPearlAodMusicHook? = null
        private val hookedClasses: MutableSet<Class<*>> =
            Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    }
}
