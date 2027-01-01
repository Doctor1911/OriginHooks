package com.originhooks.app.xposed.handlers

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.os.Binder
import android.os.Build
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
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindClass
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.matchers.ClassMatcher
import org.luckypray.dexkit.query.matchers.MethodMatcher
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.min

/**
 * NightPearl (`com.vivo.nightpearl`) AOD third-party music bridge (OriginOS 5 / 6 / 7).
 *
 * OriginOS CN renders AOD music inside `com.vivo.nightpearl` (`AodMusicManager`: `v4.a` on OS 5,
 * `j6.a` on OS 6, `s9.a` on OS 7) rather than `com.vivo.aod`. This hook resolves obfuscated
 * NightPearl & `com.vivo.musicwidgetmix` targets dynamically via DexKit (with signature-based
 * reflection fallbacks) and:
 *  - bypasses NightPearl's package whitelist (`isNotShowAodMusicByPkg`) while enabled;
 *  - appends `EVENT_ALBUM_PATH_CHANGED` to NightPearl's MWM state-listener registration in
 *    `MusicWidgetMixService`;
 *  - widens MWM's third-party player whitelist predicates to packages with an active MediaSession;
 *  - injects the current album cover into `ll_aod_music_container` / `aod_music_icon` while the
 *    AOD music view is visible (clipping the monochrome gradient foreground over the cover),
 *    restoring the stock icon cleanly when paused, hidden, disabled, or during LSPosed Hot Reload.
 *
 * All hooks use `ExceptionMode.PROTECTIVE` and are guarded by `cleanedUp` / `enabled`.
 */
class NightPearlAodMusicHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_ISLAND_AOD_MUSIC)

    @Volatile private var enabled: Boolean = false
    @Volatile private var cleanedUp: Boolean = false
    @Volatile private var lastPkg: String = ""
    @Volatile private var playState: Int = 0
    @Volatile private var albumPath: String = ""
    @Volatile private var lastAlbumEventAt: Long = 0L
    @Volatile private var currentBitmap: Bitmap? = null
    @Volatile private var loadToken: Int = 0

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executorLock = Any()
    @Volatile private var executor: ExecutorService? = null
    private val bitmapCache = LruCache<String, Bitmap>(8)
    private val containers: MutableSet<ViewGroup> = Collections.synchronizedSet(
        Collections.newSetFromMap(WeakHashMap()),
    )
    private val bindings = Collections.synchronizedMap(WeakHashMap<ViewGroup, ContainerBinding>())
    private val injectedViews = Collections.synchronizedMap(WeakHashMap<ViewGroup, ImageView>())
    private val hookedMethods: MutableSet<Method> = Collections.synchronizedSet(
        Collections.newSetFromMap(WeakHashMap()),
    )

    private data class ContainerBinding(
        val icon: ImageView?,
        val tv: TextView?,
        val originalIconDrawable: Drawable?,
        val originalIconWidth: Int,
        val originalIconHeight: Int,
        val originalScaleType: ImageView.ScaleType?,
    )

    private data class NightPearlTargets(
        val mgrClass: Class<*>,
        val whitelistMethod: Method? = null,
        val addViewMethod: Method? = null,
        val refreshMethods: List<Method> = emptyList(),
        val screenOffFallbackMethods: List<Method> = emptyList(),
    )

    /** Process `com.vivo.nightpearl` (AOD views + AodMusicManager). */
    fun installNightPearl(cl: ClassLoader, apkPath: String? = null) {
        cleanedUp = false
        activeInstance = this
        reloadConfig()

        val targets = resolveNightPearlTargets(cl, apkPath)
        if (targets != null) {
            hookManagerWhitelist(targets.mgrClass, targets.whitelistMethod)
            hookManagerUi(targets.mgrClass, targets.addViewMethod, targets.refreshMethods)
            hookManagerEvents(targets.mgrClass, cl)
            module.log(Log.INFO, TAG, "NightPearl: hooked ${targets.mgrClass.name}")
        } else {
            module.log(Log.WARN, TAG, "NightPearl: AodMusicManager not found; UI fallback only")
        }
        hookScreenOffFallback(cl, targets?.screenOffFallbackMethods.orEmpty())
        hookGradientOverlay(cl)
    }

    /** Process `com.vivo.musicwidgetmix`. */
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

        if (!expandHooked) {
            expandHooked = hookMwmExpandEventsFallback(cl)
        }
        if (whitelistCount == 0) {
            whitelistCount = hookMwmWhitelistFallback(cl)
        }
        module.log(
            Log.INFO,
            TAG,
            "MWM: expandEvents=$expandHooked whitelistHooks=$whitelistCount",
        )
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key != null && key != enabledKey) return
        reloadConfig()
        syncAllSoon()
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        enabled = false
        currentBitmap = null
        albumPath = ""
        loadToken++
        lastPkg = ""
        playState = 0
        lastAlbumEventAt = 0L

        synchronized(executorLock) {
            executor?.shutdownNow()
            executor = null
        }
        mainHandler.removeCallbacksAndMessages(null)

        val containerSnapshot = synchronized(containers) {
            containers.toList().also { containers.clear() }
        }
        val bindingSnapshot = ArrayList<Pair<ViewGroup, ContainerBinding>>(containerSnapshot.size)
        val injectedSnapshot = ArrayList<Pair<ViewGroup, ImageView>>(containerSnapshot.size)
        for (c in containerSnapshot) {
            bindings.remove(c)?.let { bindingSnapshot.add(c to it) }
            injectedViews.remove(c)?.let { injectedSnapshot.add(c to it) }
        }
        bindings.clear()
        injectedViews.clear()
        bitmapCache.evictAll()

        if (bindingSnapshot.isNotEmpty() || injectedSnapshot.isNotEmpty()) {
            val restoreTask = Runnable {
                for ((c, b) in bindingSnapshot) restoreBinding(c, b, removeInjected = true)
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
        val libLoaded = runCatching { System.loadLibrary("dexkit") }.isSuccess
        if (!libLoaded) return
        val bridge = openDexKitBridge(cl, apkPath) ?: return
        runCatching {
            bridge.use(block)
        }.onFailure { logError("DexKit scan", it) }
    }

    private fun openDexKitBridge(cl: ClassLoader, apkPath: String?): DexKitBridge? {
        runCatching {
            val baseDexCls = Class.forName("dalvik.system.BaseDexClassLoader")
            if (baseDexCls.isInstance(cl)) {
                DexKitBridge.create(cl, true)
            } else {
                null
            }
        }.getOrNull()?.let { return it }
        val path = apkPath?.takeIf { it.isNotBlank() } ?: runCatching { appContext()?.packageCodePath }.getOrNull()
        if (!path.isNullOrBlank()) {
            return runCatching { DexKitBridge.create(path) }.getOrNull()
        }
        return null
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

            val wlMethod = runCatching {
                bridge.findMethod(
                    FindMethod.create().matcher(
                        MethodMatcher.create()
                            .declaredClass(mgrData.name)
                            .returnType(Boolean::class.javaPrimitiveType!!)
                            .paramTypes(String::class.java)
                            .usingStrings(listOf("isNotShowAodMusicByPkg")),
                    ),
                ).firstOrNull()?.getMethodInstance(cl)
            }.getOrNull()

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
            val removeMethodData = runCatching {
                bridge.findMethod(
                    FindMethod.create().matcher(
                        MethodMatcher.create()
                            .declaredClass(mgrData.name)
                            .paramCount(0)
                            .usingStrings(listOf("removeAodMusicView")),
                    ),
                ).firstOrNull()
            }.getOrNull()

            val refreshMethods = LinkedHashSet<Method>()
            updateMethodData?.let { runCatching { it.getMethodInstance(cl) }.getOrNull() }?.let { refreshMethods.add(it) }
            removeMethodData?.let { runCatching { it.getMethodInstance(cl) }.getOrNull() }?.let { refreshMethods.add(it) }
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
                            runCatching { md.getMethodInstance(cl) }.getOrNull()?.let { refreshMethods.add(it) }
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
                                runCatching { md.getMethodInstance(cl) }.getOrNull()?.let { fallbackMethods.add(it) }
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
            )
        }
        if (resolved != null) return resolved

        val fallbackCls = findAodManagerClassFallback(cl) ?: return null
        return NightPearlTargets(mgrClass = fallbackCls)
    }

    private fun findAodManagerClassFallback(cl: ClassLoader): Class<*>? {
        for (known in KNOWN_AOD_MANAGER_CLASSES) {
            val direct = runCatching { Class.forName(known, false, cl) }.getOrNull()
            if (direct != null && looksLikeAodManager(direct)) return direct
        }

        // Last-resort fallback: scan short obfuscated class names in the NightPearl APK.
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
        val hasEventCallback = cls.declaredClasses.any { inner ->
            inner.declaredMethods.any { isMwmEventCallbackMethod(it) }
        }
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
                Modifier.isPublic(it.modifiers) &&
                it.parameterCount == 1 &&
                it.parameterTypes[0] == String::class.java &&
                it.returnType == Boolean::class.javaPrimitiveType
        } ?: cls.declaredMethods.firstOrNull {
            it.name == "y" &&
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
                                (chain.getArg(0) as? ViewGroup)?.let { inst.bindCover(it) }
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
                                inst.findMusicContainer(chain.thisObject)?.let { inst.bindCover(it) }
                                inst.syncAllSoon()
                            }.onFailure { inst.logError("${cls.name}.${m.name} sync", it) }
                        }
                        res
                    }
            }.onFailure { logError("hook ${cls.name}.${m.name}", it) }
        }
    }

    private fun hookManagerEvents(cls: Class<*>, cl: ClassLoader) {
        // Inner Binder callback class varies in method name across OS versions:
        // OS 5: v4.a$b.z(String, Bundle), OS 6: j6.a$b.y(String, Bundle), OS 7: s9.a$b.F(String, Bundle).
        // Some ROM builds strip the InnerClasses attribute, so `declaredClasses` can be empty;
        // fall back to a DexKit lookup of the (String, Bundle) callback referencing the music event keys.
        val callbackMethods = LinkedHashSet<Method>()
        for (inner in cls.declaredClasses) {
            for (m in inner.declaredMethods) {
                if (isMwmEventCallbackMethod(m)) {
                    callbackMethods.add(m)
                }
            }
        }
        if (callbackMethods.isEmpty()) {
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
                                inst.findMusicContainer(chain.thisObject)?.let {
                                    inst.bindCover(it)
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
    /* MWM hooks (OS 5 / OS 6 / OS 7)                                                       */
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
                }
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
        if (cleanedUp) return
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
        val exec = getOrCreateExecutor() ?: return
        runCatching {
            exec.execute {
                if (cleanedUp || token != loadToken) return@execute
                val decoded = decodeCover(ctx, p)
                if (cleanedUp) return@execute
                mainHandler.post {
                    if (cleanedUp || token != loadToken || albumPath != p) return@post
                    currentBitmap = decoded
                    if (decoded != null) bitmapCache.put(p, decoded)
                    syncAllContainers()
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
        }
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
        val bmp = if (enabled) currentBitmap else null
        for (c in snapshot) {
            val b = bindings[c] ?: continue
            if (bmp != null && isCoverShown(c, b)) {
                applyToContainer(c, b, bmp)
            } else {
                restoreBinding(c, b, removeInjected = false)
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
        private val OBF_CLASS_REGEX = Regex("[a-z0-9]{1,3}\\.[a-z]")
        private val KNOWN_AOD_MANAGER_CLASSES = listOf("v4.a", "j6.a", "s9.a")
        private val SCREEN_OFF_CLOCK_CLASSES = listOf(
            "com.vivo.nightpearl.view.ScreenOffClockView",
            "com.vivo.nightpearl.view.LargeClockView.ScreenOffLargeClockView",
        )

        @Volatile private var activeInstance: NightPearlAodMusicHook? = null
    }
}
