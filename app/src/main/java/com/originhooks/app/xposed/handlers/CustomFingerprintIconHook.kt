package com.originhooks.app.xposed.handlers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.Base64
import android.util.Log
import android.view.View
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.fingerprinticon.FingerprintIconConfig
import com.originhooks.app.fingerprinticon.FingerprintIconRenderer
import com.originhooks.app.fingerprinticon.FingerprintIconStorage
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.matchers.MethodMatcher
import org.luckypray.dexkit.result.MethodData
import java.io.ByteArrayOutputStream
import java.io.FileInputStream
import java.lang.ref.WeakReference
import java.lang.reflect.Executable
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * Replaces the lockscreen & AOD fingerprint icon inside com.vivo.fingerprintui with a user-chosen
 * image, animated GIF, or rich vector preset.
 *
 * Uses 100% dynamic reflection on public / JNI-preserved Vulkan renderer classes (VkImageView,
 * VkRootView, and the transaction class returned by VkRootView.getGlobalTransaction()) so it stays
 * resilient to R8 obfuscation across OriginOS 5 (API 35), OriginOS 6 (API 36), and OriginOS 7 (API 37).
 */
class CustomFingerprintIconHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(
        FeatureRegistry.FEATURE_CUSTOM_FINGERPRINT_ICON,
    )

    @Volatile private var serviceContext: Context? = null
    @Volatile private var latestRootView: WeakReference<Any>? = null
    @Volatile private var latestIconView: WeakReference<Any>? = null
    @Volatile private var tornDown = false
    @Volatile private var screenInteractiveHint: Boolean? = null

    // Weak sets of VkImageView instances: track both "icon" and known non-icon layers ("pressed-anim", "face-anim")
    private val iconViews: MutableSet<Any> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    private val nonIconViews: MutableSet<Any> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    @Volatile private var lastLoggedApplyToken: Long = -1L
    @Volatile private var loggedCtorNames: MutableSet<String> =
        Collections.synchronizedSet(HashSet())
    private val deoptimizedExecutables: MutableSet<Executable> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    private val deoptimizedClasses: MutableSet<Class<*>> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    @Volatile private var dexkitDeoptCount: Int = 0
    @Volatile private var runtimeFallbackChecks: Int = 0
    private val receiverLock = Any()

    // Preserved original state so toggling off or switching to AOD_STOCK restores cleanly without force-stop
    @Volatile private var lastBaseDstRect: Rect? = null
    @Volatile private var lastOrigResName: String? = null
    @Volatile private var lastOrigBitmap: Bitmap? = null
    @Volatile private var lastSourceWasResource: Boolean = false

    // Dynamically resolved Vulkan methods (no hardcoded R8 names)
    @Volatile private var getGlobalTxMethod: Method? = null
    @Volatile private var applyTxMethod: Method? = null
    @Volatile private var setContentBitmapMethod: Method? = null
    @Volatile private var setContentResourceMethod: Method? = null
    @Volatile private var setGeometryMethod: Method? = null
    @Volatile private var nativePtrField: Field? = null

    // Render cache
    private val cacheLock = Any()
    @Volatile private var cachedKey: String = ""
    @Volatile private var cachedConfig: FingerprintIconConfig = FingerprintIconConfig()
    @Volatile private var cachedLockFrames: Array<Bitmap>? = null
    @Volatile private var cachedAodBitmap: Bitmap? = null
    @Volatile private var gifFrameIdx: Int = 0
    @Volatile private var gifTickerActive: Boolean = false

    private val internalApplying = ThreadLocal.withInitial { false }
    private val mainHandler = Handler(Looper.getMainLooper())
    private val renderExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "OriginHooks-FpIcon").apply { isDaemon = true }
    }

    @Volatile private var reloadReceiver: BroadcastReceiver? = null
    @Volatile private var screenReceiver: BroadcastReceiver? = null

    private val reloadRunnable = Runnable {
        if (tornDown || renderExecutor.isShutdown) return@Runnable
        runCatching {
            renderExecutor.execute {
                if (tornDown) return@execute
                runCatching {
                    ensureBitmapsReady(forceRebuild = true)
                }.onFailure { err ->
                    module.log(Log.ERROR, TAG, "ensureBitmapsReady failed in reloadRunnable", err)
                }
                mainHandler.post {
                    if (!tornDown) reapplyToLiveView()
                }
            }
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "reloadRunnable submit failed: ${err.message}")
        }
    }

    private val gifTickRunnable = object : Runnable {
        override fun run() {
            if (tornDown || !gifTickerActive) {
                gifTickerActive = false
                return
            }
            val frames = cachedLockFrames
            if (!isEnabled() || frames == null || frames.size <= 1) {
                gifTickerActive = false
                return
            }
            if (isAodState()) {
                // Pause GIF animation while screen is off / AOD to preserve battery & OLED
                gifTickerActive = false
                return
            }
            val root = latestRootView?.get()
            val icon = latestIconView?.get()
            if (root == null || icon == null || !isRootViewAttached(root) || !isNativeViewAlive(icon)) {
                gifTickerActive = false
                return
            }
            gifFrameIdx = (gifFrameIdx + 1) % frames.size
            pushBitmapToLiveView(root, icon, frames[gifFrameIdx], cachedConfig)
            val delay = cachedConfig.gifDelayMs.coerceIn(70, 350).toLong()
            mainHandler.postDelayed(this, delay)
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (tornDown) return
        if (key == null || key == enabledKey || key.startsWith(FingerprintIconConfig.KEY_PREFIX)) {
            module.log(Log.INFO, TAG, "RemotePrefs changed ($key) -> live reload")
            scheduleLiveReload()
        }
    }

    fun install(classLoader: ClassLoader, appInfo: ApplicationInfo? = null) {
        tornDown = false
        dexkitDeoptCount = 0
        runtimeFallbackChecks = 0
        hookFingerprintUiService(classLoader)
        val vkOk = hookVulkanRenderer(classLoader, appInfo)
        if (!vkOk) {
            module.log(Log.WARN, TAG, "VkRootView/VkImageView not found in this ROM build; fingerprint icon hook idle")
        } else if (isEnabled()) {
            // Pre-warm rendered bitmaps off the main thread so the first lockscreen draw is instant
            runCatching {
                renderExecutor.execute {
                    if (!tornDown) runCatching { ensureBitmapsReady(forceRebuild = false) }
                }
            }
        }
    }

    fun exportState(out: MutableMap<String, Any>) {
        serviceContext?.let { out["fp_icon_ctx"] = it }
        latestRootView?.get()?.let { out["fp_icon_root"] = it }
        latestIconView?.get()?.let { out["fp_icon_view"] = it }
        lastBaseDstRect?.let { out["fp_icon_dst"] = Rect(it) }
        lastOrigResName?.let { out["fp_icon_res"] = it }
        out["fp_icon_was_res"] = lastSourceWasResource
    }

    fun restoreState(saved: Map<*, *>) {
        serviceContext = saved["fp_icon_ctx"] as? Context
        saved["fp_icon_root"]?.let { latestRootView = WeakReference(it) }
        saved["fp_icon_view"]?.let { view ->
            iconViews.add(view)
            latestIconView = WeakReference(view)
        }
        (saved["fp_icon_dst"] as? Rect)?.let { lastBaseDstRect = Rect(it) }
        lastOrigResName = saved["fp_icon_res"] as? String
        lastSourceWasResource = saved["fp_icon_was_res"] as? Boolean ?: false
        registerReceivers()
        scheduleLiveReload()
    }

    fun cleanupForHotReload() {
        tornDown = true
        screenInteractiveHint = null
        stopGifTicker()
        mainHandler.removeCallbacksAndMessages(null)
        runCatching { renderExecutor.shutdownNow() }
        synchronized(receiverLock) {
            val ctx = serviceContext
            val rRx = reloadReceiver
            val sRx = screenReceiver
            reloadReceiver = null
            screenReceiver = null
            if (ctx != null) {
                if (rRx != null) runCatching { ctx.unregisterReceiver(rRx) }
                if (sRx != null) runCatching { ctx.unregisterReceiver(sRx) }
            }
        }
    }

    private fun hookFingerprintUiService(cl: ClassLoader) {
        runCatching {
            val svcCls = Class.forName("com.vivo.fingerprintui.FingerprintUiService", false, cl)
            val onCreate = svcCls.getDeclaredMethod("onCreate")
            module.hook(onCreate)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val res = chain.proceed()
                    val ctx = (chain.thisObject as? Context)?.applicationContext ?: chain.thisObject as? Context
                    if (ctx != null) {
                        serviceContext = ctx
                        registerReceivers()
                    }
                    res
                }
            module.log(Log.INFO, TAG, "Hooked FingerprintUiService.onCreate")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "FingerprintUiService.onCreate hook skipped: ${err.message}")
        }
    }

    private fun resolveVulkanPackage(cl: ClassLoader): String? {
        for (pkg in VK_RENDERER_PACKAGES) {
            val found = runCatching {
                Class.forName("$pkg.VkRootView", false, cl)
                Class.forName("$pkg.VkImageView", false, cl)
                Class.forName("$pkg.VkView", false, cl)
                true
            }.getOrDefault(false)
            if (found) return pkg
        }
        return null
    }

    private fun hookVulkanRenderer(cl: ClassLoader, appInfo: ApplicationInfo?): Boolean {
        return runCatching {
            val vkPkg = resolveVulkanPackage(cl) ?: return@runCatching false
            val vkViewCls = Class.forName("$vkPkg.VkView", false, cl)
            val vkImageViewCls = Class.forName("$vkPkg.VkImageView", false, cl)
            val vkRootViewCls = Class.forName("$vkPkg.VkRootView", false, cl)

            nativePtrField = runCatching {
                vkViewCls.getDeclaredField("mNativePtr").apply { isAccessible = true }
            }.getOrNull()

            // 1. Track every VkImageView instance by name ("icon" vs "pressed-anim" / "face-anim")
            val imgCtor = vkImageViewCls.getDeclaredConstructor(String::class.java)
            module.hook(imgCtor)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val name = chain.getArg(0) as? String
                    val res = chain.proceed()
                    val view = chain.thisObject
                    if (view != null) {
                        if (name == "icon") {
                            iconViews.add(view)
                            latestIconView = WeakReference(view)
                        } else if (!name.isNullOrEmpty()) {
                            nonIconViews.add(view)
                        }
                        if (name != null && loggedCtorNames.add(name)) {
                            module.log(Log.INFO, TAG, "Tracked VkImageView ctor name='$name'")
                        }
                    }
                    res
                }

            // 2. Track VkRootView instances for Live Reload & fallback Context capture
            for (ctor in vkRootViewCls.declaredConstructors) {
                module.hook(ctor)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        val root = chain.thisObject
                        if (root != null) {
                            captureRootView(root)
                        }
                        if (serviceContext == null && chain.args.isNotEmpty()) {
                            val ctx = (chain.args[0] as? Context)?.applicationContext
                                ?: chain.args[0] as? Context
                            if (ctx != null) {
                                serviceContext = ctx
                                registerReceivers()
                            }
                        }
                        res
                    }
            }

            // 3. Dynamically discover the Vulkan transaction class & apply method
            val getTx = vkRootViewCls.getMethod("getGlobalTransaction").apply { isAccessible = true }
            val txClass = getTx.returnType
            val applyTx = vkRootViewCls.declaredMethods.firstOrNull { m ->
                m.parameterCount == 1 && m.parameterTypes[0] == txClass && m.returnType == Void.TYPE
            }?.apply { isAccessible = true }

            getGlobalTxMethod = getTx
            applyTxMethod = applyTx

            // Hook VkRootView.getGlobalTransaction() to guarantee latestRootView & serviceContext
            // capture even when VkRootView was inflated before Hot Reload, plus runtime fallback deopt.
            module.hook(getTx)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val root = chain.thisObject
                    if (root != null) captureRootView(root)
                    if (dexkitDeoptCount == 0 && runtimeFallbackChecks < 8) {
                        runtimeFallbackChecks++
                        deoptimizeCallersFromStackTrace(cl)
                    }
                    chain.proceed()
                }

            // Hook VkRootView.setEventCallback(VkEventCallback) as a zero-DexKit fallback that
            // discovers the obfuscated dialog class (e.g. U0.b0) and deoptimizes its methods.
            runCatching {
                val vkCbCls = Class.forName("$vkPkg.VkEventCallback", false, cl)
                val setCb = vkRootViewCls.getMethod("setEventCallback", vkCbCls)
                module.hook(setCb)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val root = chain.thisObject
                        if (root != null) captureRootView(root)
                        val cb = chain.getArg(0)
                        if (cb != null && cb.javaClass != vkRootViewCls) {
                            deoptimizeClassMethods(cb.javaClass)
                        }
                        chain.proceed()
                    }
            }

            // 4. Discover transaction methods purely by parameter signature (100% R8-proof)
            val txMethods = txClass.declaredMethods
            val mSetBitmap = txMethods.firstOrNull { m ->
                m.parameterCount == 2 &&
                    m.parameterTypes[0] == vkImageViewCls &&
                    m.parameterTypes[1] == Bitmap::class.java
            }?.apply { isAccessible = true }

            val mSetResource = txMethods.firstOrNull { m ->
                m.parameterCount == 2 &&
                    m.parameterTypes[0] == vkImageViewCls &&
                    m.parameterTypes[1] == String::class.java
            }?.apply { isAccessible = true }

            val mSetGeometry = txMethods.firstOrNull { m ->
                m.parameterCount == 3 &&
                    m.parameterTypes[0] == vkViewCls &&
                    m.parameterTypes[1] == Rect::class.java &&
                    m.parameterTypes[2] == Rect::class.java
            }?.apply { isAccessible = true }

            val mPlayAnim = txMethods.firstOrNull { m ->
                m.parameterCount == 2 &&
                    m.parameterTypes[0] == vkViewCls &&
                    m.parameterTypes[1] == Int::class.javaPrimitiveType
            }?.apply { isAccessible = true }

            val mSetAnim = txMethods.firstOrNull { m ->
                m.parameterCount == 4 &&
                    m.parameterTypes[0] == vkViewCls &&
                    m.parameterTypes[1] == Int::class.javaPrimitiveType &&
                    m.parameterTypes[2] == Array<String>::class.java &&
                    m.parameterTypes[3] == Long::class.javaPrimitiveType
            }?.apply { isAccessible = true }

            val mSetAtlasAnim = txMethods.firstOrNull { m ->
                m.parameterCount == 5 &&
                    m.parameterTypes[0] == vkViewCls &&
                    m.parameterTypes[1] == Int::class.javaPrimitiveType &&
                    m.parameterTypes[2] == Array<String>::class.java &&
                    m.parameterTypes[3] == Array<String>::class.java &&
                    m.parameterTypes[4] == Long::class.javaPrimitiveType
            }?.apply { isAccessible = true }

            setContentBitmapMethod = mSetBitmap
            setContentResourceMethod = mSetResource
            setGeometryMethod = mSetGeometry

            if (mSetBitmap == null || mSetResource == null || mSetGeometry == null) {
                module.log(
                    Log.ERROR,
                    TAG,
                    "Incomplete Vulkan transaction discovery: bmp=${mSetBitmap != null} res=${mSetResource != null} geo=${mSetGeometry != null}",
                )
                return@runCatching false
            }

            // Hook setContentBitmap(VkImageView, Bitmap)
            // Note: In Vivo FingerprintUI, ONLY the main fingerprint icon view ever calls setContentBitmap().
            // Accepting any view not explicitly marked as pressed-anim/face-anim guarantees resilience even
            // if the view was constructed before hooks attached or via an alternate constructor.
            module.hook(mSetBitmap)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (internalApplying.get() == true) return@intercept chain.proceed()
                    val view = chain.getArg(0)
                    if (view != null && !nonIconViews.contains(view)) {
                        iconViews.add(view)
                        latestIconView = WeakReference(view)
                        val origBmp = chain.getArg(1) as? Bitmap
                        if (origBmp != null && !origBmp.isRecycled) {
                            lastOrigBitmap = origBmp
                            lastSourceWasResource = false
                        }
                        val customBmp = resolveActiveCustomBitmap()
                        val tok = cachedConfig.updateToken
                        if (lastLoggedApplyToken != tok) {
                            lastLoggedApplyToken = tok
                            module.log(
                                Log.INFO,
                                TAG,
                                "setBitmap intercepted: enabled=${isEnabled()} aod=${isAodState()} custom=${customBmp?.width}x${customBmp?.height} orig=${origBmp?.width}x${origBmp?.height}",
                            )
                        }
                        if (customBmp != null) {
                            syncGifTickerState()
                            return@intercept chain.proceed(arrayOf(view, customBmp))
                        }
                    }
                    chain.proceed()
                }

            // Hook setContentResource(VkImageView, String) -> redirect stock theme icon to our Bitmap
            module.hook(mSetResource)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (internalApplying.get() == true) return@intercept chain.proceed()
                    val view = chain.getArg(0)
                    val resName = chain.getArg(1) as? String
                    if (view != null &&
                        !nonIconViews.contains(view) &&
                        (iconViews.contains(view) || !isNonIconResource(resName))
                    ) {
                        iconViews.add(view)
                        latestIconView = WeakReference(view)
                        if (!resName.isNullOrEmpty()) {
                            lastOrigResName = resName
                            lastSourceWasResource = true
                        }
                        val customBmp = resolveActiveCustomBitmap()
                        val tok = cachedConfig.updateToken
                        if (lastLoggedApplyToken != tok) {
                            lastLoggedApplyToken = tok
                            module.log(
                                Log.INFO,
                                TAG,
                                "setResource intercepted: res=$resName enabled=${isEnabled()} aod=${isAodState()} custom=${customBmp?.width}x${customBmp?.height}",
                            )
                        }
                        if (customBmp != null) {
                            syncGifTickerState()
                            val tx = chain.thisObject
                            if (tx != null) {
                                runInternal { mSetBitmap.invoke(tx, view, customBmp) }
                                return@intercept null
                            }
                        }
                    }
                    chain.proceed()
                }

            // Hook setGeometry(VkView, Rect src, Rect dst) -> NEVER mutate original Rect objects!
            module.hook(mSetGeometry)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (internalApplying.get() == true) return@intercept chain.proceed()
                    val view = chain.getArg(0)
                    val dst = chain.getArg(2) as? Rect
                    if (view != null && dst != null && !dst.isEmpty && isIconView(view)) {
                        latestIconView = WeakReference(view)
                        lastBaseDstRect = Rect(dst)
                        val customBmp = resolveActiveCustomBitmap()
                        if (customBmp != null) {
                            val (newSrc, newDst) = computeAdjustedRects(dst, customBmp, cachedConfig)
                            return@intercept chain.proceed(arrayOf(view, newSrc, newDst))
                        }
                    }
                    chain.proceed()
                }

            // Suppress stock ENTRANCE frame animations on iconView so they never overwrite our custom Bitmap
            if (mSetAnim != null) {
                module.hook(mSetAnim)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val view = chain.getArg(0)
                        if (view != null && isIconView(view) && shouldSuppressEntrance()) {
                            return@intercept null
                        }
                        chain.proceed()
                    }
            }
            if (mSetAtlasAnim != null) {
                module.hook(mSetAtlasAnim)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val view = chain.getArg(0)
                        if (view != null && isIconView(view) && shouldSuppressEntrance()) {
                            return@intercept null
                        }
                        chain.proceed()
                    }
            }
            if (mPlayAnim != null) {
                module.hook(mPlayAnim)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val view = chain.getArg(0)
                        val repeat = chain.getArg(1) as? Int ?: 0
                        if (view != null && repeat != 0 && isIconView(view) && shouldSuppressEntrance()) {
                            return@intercept null
                        }
                        chain.proceed()
                    }
            }

            // FingerprintUI.odex is prebuilt with ART speed-profile AOT compilation, which inlines
            // tiny final methods (a.h/i/j/b/d/e and VkImageView.<init>) directly into obfuscated
            // callers (e.g. U0.a0.setIcon, U0.a0.W, U0.a0.P, U0.b0.z). Deoptimize all callers via
            // DexKit so our hooks always execute across OriginOS 5, 6, and 7.
            val deoptCount = deoptimizeVulkanCallers(
                cl = cl,
                apkPath = appInfo?.sourceDir,
                txClassName = txClass.name,
                vkImageViewClassName = vkImageViewCls.name,
                vkRootViewClassName = vkRootViewCls.name,
            )
            dexkitDeoptCount = deoptCount

            module.log(
                Log.INFO,
                TAG,
                "Hooked Vulkan FingerprintUI renderer cleanly (pkg=$vkPkg, tx=${txClass.simpleName}, apply=${applyTx?.name}, deopt=$deoptCount)",
            )
            true
        }.getOrElse { err ->
            module.log(Log.ERROR, TAG, "Failed to hook Vulkan FingerprintUI renderer", err)
            false
        }
    }

    private fun captureRootView(root: Any) {
        if (latestRootView?.get() !== root) {
            latestRootView = WeakReference(root)
        }
        if (serviceContext == null) {
            val ctx = (root as? View)?.context?.applicationContext ?: (root as? View)?.context
            if (ctx != null) {
                serviceContext = ctx
                registerReceivers()
            }
        }
    }

    private fun openDexKitBridge(cl: ClassLoader, apkPath: String?): DexKitBridge? {
        if (!apkPath.isNullOrBlank()) {
            runCatching { return DexKitBridge.create(apkPath) }
        }
        runCatching {
            val baseDexCls = Class.forName("dalvik.system.BaseDexClassLoader")
            if (baseDexCls.isInstance(cl)) {
                return DexKitBridge.create(cl, true)
            }
        }
        return null
    }

    private fun deoptimizeVulkanCallers(
        cl: ClassLoader,
        apkPath: String?,
        txClassName: String,
        vkImageViewClassName: String,
        vkRootViewClassName: String,
    ): Int {
        val libLoaded = runCatching { System.loadLibrary("dexkit") }.isSuccess
        if (!libLoaded) {
            module.log(Log.WARN, TAG, "libdexkit.so unavailable; relying on runtime fallback deoptimize")
            return 0
        }
        val bridge = openDexKitBridge(cl, apkPath) ?: run {
            module.log(Log.WARN, TAG, "DexKitBridge open failed (apk=$apkPath); relying on runtime fallback")
            return 0
        }
        return runCatching {
            bridge.use { b ->
                val directCallers = LinkedHashMap<String, MethodData>()
                val targetClasses = listOf(txClassName, vkImageViewClassName, vkRootViewClassName)
                for (clsName in targetClasses) {
                    val methods = b.findMethod(
                        FindMethod.create().matcher(MethodMatcher.create().declaredClass(clsName)),
                    )
                    for (m in methods) {
                        val callers = runCatching { m.callers }.getOrNull() ?: continue
                        for (c in callers) {
                            if (c.declaredClassName == txClassName) continue
                            directCallers.putIfAbsent(c.descriptor, c)
                        }
                    }
                }

                // Include 1 transitive hop for non-overridden final helper methods (e.g. b0.K / b0.L)
                val allCallers = LinkedHashMap<String, MethodData>(directCallers)
                for (direct in directCallers.values) {
                    if (direct.declaredClassName == vkRootViewClassName ||
                        direct.declaredClassName == vkImageViewClassName
                    ) {
                        continue
                    }
                    val parents = runCatching { direct.callers }.getOrNull() ?: continue
                    for (p in parents) {
                        allCallers.putIfAbsent(p.descriptor, p)
                    }
                }

                var count = 0
                for (caller in allCallers.values) {
                    val name = caller.name
                    if (name == "<clinit>") continue
                    val mods = caller.modifiers
                    if (Modifier.isAbstract(mods) || Modifier.isNative(mods)) continue
                    val exec: Executable? = runCatching {
                        if (caller.isConstructor) {
                            caller.getConstructorInstance(cl)
                        } else {
                            caller.getMethodInstance(cl)
                        }
                    }.getOrNull()
                    if (exec != null && deoptimizedExecutables.add(exec)) {
                        runCatching {
                            module.deoptimize(exec)
                            count++
                        }
                    }
                }
                count
            }
        }.getOrElse { err ->
            module.log(Log.WARN, TAG, "DexKit deoptimizeVulkanCallers failed: ${err.message}")
            0
        }
    }

    private fun deoptimizeClassMethods(cls: Class<*>) {
        if (!deoptimizedClasses.add(cls)) return
        var count = 0
        for (m in cls.declaredMethods) {
            val mods = m.modifiers
            if (Modifier.isAbstract(mods) || Modifier.isNative(mods)) continue
            if (deoptimizedExecutables.add(m)) {
                runCatching {
                    module.deoptimize(m)
                    count++
                }
            }
        }
        if (count > 0) {
            module.log(Log.INFO, TAG, "Fallback deoptimized $count methods on ${cls.name}")
        }
    }

    private fun deoptimizeCallersFromStackTrace(cl: ClassLoader) {
        val stack = Thread.currentThread().stackTrace
        for (frame in stack) {
            val cn = frame.className
            if (cn.startsWith("java.") ||
                cn.startsWith("android.") ||
                cn.startsWith("dalvik.") ||
                cn.startsWith("com.originhooks.") ||
                cn.startsWith("io.github.") ||
                cn.startsWith("com.vivo.fingerprint.vkrenderer.") ||
                cn.startsWith("com.vivo.fingerprint.fswappy.")
            ) {
                continue
            }
            val callerCls = runCatching { Class.forName(cn, false, cl) }.getOrNull() ?: continue
            deoptimizeClassMethods(callerCls)
        }
    }

    private inline fun runInternal(block: () -> Unit) {
        val prev = internalApplying.get() == true
        internalApplying.set(true)
        try {
            block()
        } finally {
            internalApplying.set(prev)
        }
    }

    private fun isIconView(view: Any): Boolean = iconViews.contains(view)

    private fun isNonIconResource(resName: String?): Boolean {
        if (resName.isNullOrEmpty()) return false
        val lower = resName.lowercase()
        return lower.contains("press") || lower.contains("face") || lower.contains("anim_bg")
    }

    private fun isRootViewAttached(root: Any): Boolean =
        (root as? View)?.isAttachedToWindow ?: true

    private fun isNativeViewAlive(view: Any): Boolean {
        val field = nativePtrField ?: return true
        return runCatching { field.getLong(view) != 0L }.getOrDefault(false)
    }

    private fun isEnabled(): Boolean {
        val prefs = prefsProvider() ?: return false
        return runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
    }

    private fun isAodState(): Boolean {
        screenInteractiveHint?.let { return !it }
        val ctx = serviceContext ?: return false
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return !pm.isInteractive
    }

    private fun shouldSuppressEntrance(): Boolean {
        if (!isEnabled()) return false
        val cfg = readLiveConfig()
        if (!cfg.suppressEntranceAnim) return false
        if (isAodState() && cfg.aodMode == FingerprintIconConfig.AOD_STOCK) return false
        return true
    }

    private fun readLiveConfig(): FingerprintIconConfig {
        val prefs = prefsProvider() ?: return cachedConfig
        return runCatching { FingerprintIconStorage.readConfigFrom(prefs) }.getOrDefault(cachedConfig)
    }

    private fun currentDensity(): Float =
        serviceContext?.resources?.displayMetrics?.density?.takeIf { it > 0f } ?: 3.0f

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
        append(config.aodMode).append('_')
        append(config.aodAlpha).append('_')
        append(config.aodTintEnabled).append('_')
        append(config.aodTintColor).append('_')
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
                module.log(Log.WARN, TAG, "openRemoteFile fallback to base64: ${err.message}")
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

    private fun ensureBitmapsReady(forceRebuild: Boolean = false) {
        val prefs = prefsProvider() ?: return
        if (!runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)) {
            stopGifTicker()
            return
        }
        val config = runCatching { FingerprintIconStorage.readConfigFrom(prefs) }.getOrNull() ?: return
        val density = currentDensity()
        val iconSizePx = (config.sizeDp.coerceIn(
            FingerprintIconConfig.MIN_SIZE_DP,
            FingerprintIconConfig.MAX_SIZE_DP,
        ) * density).roundToInt().coerceAtLeast(48)
        val key = computeCacheKey(config, iconSizePx)

        if (!forceRebuild && cachedKey == key && cachedLockFrames != null) {
            cachedConfig = config
            return
        }

        synchronized(cacheLock) {
            if (!forceRebuild && cachedKey == key && cachedLockFrames != null) {
                cachedConfig = config
                return
            }
            val rawBytes = loadMediaBytes(prefs, config)
            if (rawBytes == null || rawBytes.isEmpty()) {
                module.log(Log.WARN, TAG, "ensureBitmapsReady: rawBytes empty (preset=${config.presetId})")
                return
            }
            val decoded = FingerprintIconStorage.decodeSourceFrames(rawBytes)
            if (decoded == null || decoded.first.isEmpty()) {
                module.log(Log.WARN, TAG, "ensureBitmapsReady: decodeSourceFrames failed (bytes=${rawBytes.size})")
                return
            }
            val srcFrames = decoded.first

            val renderedLock = ArrayList<Bitmap>(srcFrames.size)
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
                        renderedLock.add(imm)
                    } else {
                        renderedLock.add(out)
                    }
                }
            }

            val renderedAod = if (config.aodMode == FingerprintIconConfig.AOD_SAME) {
                renderedLock.firstOrNull()
            } else if (config.aodMode == FingerprintIconConfig.AOD_STOCK) {
                null
            } else {
                val outAod = FingerprintIconRenderer.applyEffects(
                    source = srcFrames[0],
                    iconSizePx = iconSizePx,
                    density = density,
                    config = config,
                    forAod = true,
                )
                if (outAod != null) {
                    val immAod = outAod.copy(Bitmap.Config.ARGB_8888, false)
                    if (immAod != null) {
                        outAod.recycle()
                        immAod
                    } else {
                        outAod
                    }
                } else {
                    null
                }
            }

            // Recycle temporary decoded source frames (rendered outputs are independent immutable copies)
            srcFrames.forEach { if (!it.isRecycled) it.recycle() }

            if (renderedLock.isEmpty()) {
                module.log(Log.WARN, TAG, "ensureBitmapsReady: renderedLock empty")
                return
            }

            // Note: Do NOT immediately recycle previous cached bitmaps because Vulkan's render thread
            // may still hold an asynchronous reference to the last submitted Bitmap; let GC collect safely.
            cachedLockFrames = renderedLock.toTypedArray()
            cachedAodBitmap = renderedAod
            cachedConfig = config
            cachedKey = key
            gifFrameIdx = 0
            module.log(
                Log.INFO,
                TAG,
                "Built fp icon: preset=${config.presetId} size=${renderedLock[0].width}x${renderedLock[0].height} aod=${renderedAod?.width}x${renderedAod?.height} frames=${renderedLock.size} bytes=${rawBytes.size}",
            )
        }
    }

    private fun resolveActiveCustomBitmap(): Bitmap? {
        if (!isEnabled()) return null
        ensureBitmapsReady(forceRebuild = false)
        val cfg = cachedConfig
        if (isAodState()) {
            if (cfg.aodMode == FingerprintIconConfig.AOD_STOCK) return null
            return cachedAodBitmap ?: cachedLockFrames?.firstOrNull()
        }
        val frames = cachedLockFrames ?: return null
        if (frames.isEmpty()) return null
        return frames[gifFrameIdx % frames.size]
    }

    private fun computeAdjustedRects(
        baseDst: Rect,
        bmp: Bitmap,
        config: FingerprintIconConfig,
    ): Pair<Rect, Rect> {
        val density = currentDensity()
        val ox = (config.posOffsetXdp.coerceIn(-24, 24) * density).roundToInt()
        val oy = (config.posOffsetYdp.coerceIn(-24, 24) * density).roundToInt()
        var dstW = bmp.width
        var dstH = bmp.height
        val rootView = latestRootView?.get() as? View
        val surfW = rootView?.width ?: 0
        val surfH = rootView?.height ?: 0
        if (surfW > 0 && surfH > 0 && (dstW > surfW || dstH > surfH)) {
            val fit = minOf(surfW.toFloat() / dstW, surfH.toFloat() / dstH)
            dstW = (dstW * fit).roundToInt().coerceAtLeast(16)
            dstH = (dstH * fit).roundToInt().coerceAtLeast(16)
        }
        val cx = baseDst.centerX() + ox
        val cy = baseDst.centerY() + oy
        val hw = dstW / 2
        val hh = dstH / 2
        val newSrc = Rect(0, 0, bmp.width, bmp.height)
        val newDst = Rect(cx - hw, cy - hh, cx + (dstW - hw), cy + (dstH - hh))
        return newSrc to newDst
    }

    private fun pushBitmapToLiveView(root: Any, icon: Any, bmp: Bitmap, config: FingerprintIconConfig) {
        val getTx = getGlobalTxMethod ?: return
        val applyTx = applyTxMethod ?: return
        val mSetBmp = setContentBitmapMethod ?: return
        val mSetGeo = setGeometryMethod ?: return
        if (!isRootViewAttached(root) || !isNativeViewAlive(icon) || bmp.isRecycled) return

        runCatching {
            val tx = getTx.invoke(root) ?: return
            runInternal {
                mSetBmp.invoke(tx, icon, bmp)
                lastBaseDstRect?.let { baseDst ->
                    val (newSrc, newDst) = computeAdjustedRects(baseDst, bmp, config)
                    mSetGeo.invoke(tx, icon, newSrc, newDst)
                }
                applyTx.invoke(root, tx)
            }
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "pushBitmapToLiveView failed: ${err.message}")
        }
    }

    private fun restoreOriginalToLiveView(root: Any, icon: Any) {
        val getTx = getGlobalTxMethod ?: return
        val applyTx = applyTxMethod ?: return
        val mSetGeo = setGeometryMethod ?: return
        if (!isRootViewAttached(root) || !isNativeViewAlive(icon)) return

        runCatching {
            val tx = getTx.invoke(root) ?: return
            runInternal {
                if (lastSourceWasResource) {
                    val resName = lastOrigResName
                    val mSetRes = setContentResourceMethod
                    if (!resName.isNullOrEmpty() && mSetRes != null) {
                        mSetRes.invoke(tx, icon, resName)
                        lastBaseDstRect?.let { baseDst ->
                            mSetGeo.invoke(tx, icon, Rect(0, 0, baseDst.width(), baseDst.height()), Rect(baseDst))
                        }
                        applyTx.invoke(root, tx)
                    }
                } else {
                    val origBmp = lastOrigBitmap
                    val mSetBmp = setContentBitmapMethod
                    if (origBmp != null && !origBmp.isRecycled && mSetBmp != null) {
                        mSetBmp.invoke(tx, icon, origBmp)
                        lastBaseDstRect?.let { baseDst ->
                            val cx = baseDst.centerX()
                            val cy = baseDst.centerY()
                            val hw = origBmp.width / 2
                            val hh = origBmp.height / 2
                            mSetGeo.invoke(
                                tx,
                                icon,
                                Rect(0, 0, origBmp.width, origBmp.height),
                                Rect(cx - hw, cy - hh, cx + (origBmp.width - hw), cy + (origBmp.height - hh)),
                            )
                        }
                        applyTx.invoke(root, tx)
                    }
                }
            }
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "restoreOriginalToLiveView failed: ${err.message}")
        }
    }

    private fun reapplyToLiveView() {
        val root = latestRootView?.get() ?: return
        val icon = latestIconView?.get() ?: return
        if (!isRootViewAttached(root) || !isNativeViewAlive(icon)) return

        if (!isEnabled()) {
            stopGifTicker()
            restoreOriginalToLiveView(root, icon)
            return
        }

        val cfg = cachedConfig
        if (isAodState() && cfg.aodMode == FingerprintIconConfig.AOD_STOCK) {
            stopGifTicker()
            restoreOriginalToLiveView(root, icon)
            return
        }

        val bmp = resolveActiveCustomBitmap() ?: return
        pushBitmapToLiveView(root, icon, bmp, cfg)
        syncGifTickerState()
    }

    private fun syncGifTickerState() {
        val frames = cachedLockFrames
        val shouldAnimate = !tornDown &&
            isEnabled() &&
            !isAodState() &&
            frames != null &&
            frames.size > 1
        if (shouldAnimate) {
            if (!gifTickerActive) {
                gifTickerActive = true
                mainHandler.removeCallbacks(gifTickRunnable)
                mainHandler.postDelayed(
                    gifTickRunnable,
                    cachedConfig.gifDelayMs.coerceIn(70, 350).toLong(),
                )
            }
        } else {
            stopGifTicker()
        }
    }

    private fun stopGifTicker() {
        gifTickerActive = false
        mainHandler.removeCallbacks(gifTickRunnable)
    }

    private fun scheduleLiveReload() {
        if (tornDown) return
        mainHandler.removeCallbacks(reloadRunnable)
        mainHandler.postDelayed(reloadRunnable, 80L)
    }

    private fun registerReceivers() {
        synchronized(receiverLock) {
            if (tornDown) return
            val ctx = serviceContext ?: return
            if (reloadReceiver == null) {
                val rx = object : BroadcastReceiver() {
                    override fun onReceive(context: Context?, intent: Intent?) {
                        if (intent?.action == ACTION_RELOAD_FP_ICON) {
                            module.log(Log.INFO, TAG, "Received ACTION_RELOAD_FP_ICON -> live reload")
                            scheduleLiveReload()
                        }
                    }
                }
                val filter = IntentFilter(ACTION_RELOAD_FP_ICON)
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        ctx.registerReceiver(rx, filter, Context.RECEIVER_EXPORTED)
                    } else {
                        @Suppress("DEPRECATION")
                        ctx.registerReceiver(rx, filter)
                    }
                    reloadReceiver = rx
                }
            }
            if (screenReceiver == null) {
                val sRx = object : BroadcastReceiver() {
                    override fun onReceive(context: Context?, intent: Intent?) {
                        if (tornDown) return
                        when (intent?.action) {
                            Intent.ACTION_SCREEN_OFF -> {
                                screenInteractiveHint = false
                                stopGifTicker()
                                if (isEnabled()) {
                                    mainHandler.post { if (!tornDown) reapplyToLiveView() }
                                }
                            }
                            Intent.ACTION_SCREEN_ON -> {
                                screenInteractiveHint = true
                                if (isEnabled()) {
                                    mainHandler.post { if (!tornDown) reapplyToLiveView() }
                                }
                            }
                        }
                    }
                }
                val filter = IntentFilter().apply {
                    addAction(Intent.ACTION_SCREEN_OFF)
                    addAction(Intent.ACTION_SCREEN_ON)
                }
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        ctx.registerReceiver(sRx, filter, Context.RECEIVER_NOT_EXPORTED)
                    } else {
                        @Suppress("DEPRECATION")
                        ctx.registerReceiver(sRx, filter)
                    }
                    screenReceiver = sRx
                }
            }
        }
    }

    companion object {
        private const val TAG = "OriginHooks/FpIcon"
        const val ACTION_RELOAD_FP_ICON = "com.originhooks.ACTION_RELOAD_FP_ICON"
        private val VK_RENDERER_PACKAGES = arrayOf(
            "com.vivo.fingerprint.vkrenderer", // OriginOS 6 & 7
            "com.vivo.fingerprint.fswappy",    // OriginOS 5
        )
    }
}
