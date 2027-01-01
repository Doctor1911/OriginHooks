package com.originhooks.app.xposed.handlers

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.os.Parcelable
import android.os.Process
import android.os.UserManager
import android.os.RemoteException
import android.util.Log
import android.view.WindowManager
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.lang.reflect.Proxy
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Feature: Google Feed (Discover) instead of the Vivo HiBoard smart desktop.
 *
 * Port of the ZeroXWare approach:
 *  - Hook `HiboardOverlayClient.getServiceIntent()` to redirect the binder to the Google app's
 *    `ILauncherOverlay` service (action `com.android.launcher3.WINDOW_OVERLAY`,
 *    package `com.google.android.googlequicksearchbox`).
 *  - Hook `ILauncherOverlay$Stub.asInterface()` so when the launcher binds and gets a binder
 *    whose descriptor is `com.google.android.libraries.launcherclient.ILauncherOverlay`, we
 *    return a dynamic `Proxy` that translates the Vivo `ILauncherOverlay` RPC calls into
 *    Google's `ILauncherOverlay` transact codes.
 *  - `FeedCallback` (a `Binder`) is passed back to the Google app; the Google app calls
 *    `scrolled(progress)` / `status(value)` on it, and we translate those into the Vivo
 *    `ILauncherOverlayCallback` methods (`overlayScrollChanged`, `overlayStatusChanged`,
 *    `startScrollFromHiboard`, `endScrollFromHiboard`, `endScrollFromLauncher`).
 *  - `forFeed(layoutParams)` clears `PRIVATE_FLAG_INTERCEPT_GLOBAL_DRAG_AND_DROP` and
 *    `PRIVATE_FLAG_TRUSTED_OVERLAY` so the Google overlay window can show on top.
 *  - `deoptimize(onServiceConnected)` so the `getServiceIntent` hook runs before the client
 *    caches the original binder.
 *
 * Requires the Google app to expose the launcher-client overlay service;
 * if `resolveService` returns null we log and leave HiBoard untouched.
 */
class GoogleFeedLauncherHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_GOOGLE_FEED)
    private val providerKey = HookPreferences.KEY_GOOGLE_FEED_PROVIDER

    @Volatile private var installed: Boolean = false
    @Volatile private var cleanedUp: Boolean = false
    @Volatile private var enabledState: AtomicBoolean = AtomicBoolean(false)
    @Volatile private var targetPackage: String = GOOGLE_PKG
    @Volatile private var bound = false
    @Volatile private var api: Int = 0

    private var enabled: Boolean
        get() = enabledState.get()
        set(value) {
            enabledState.set(value)
        }

    @Volatile private var homeRef: WeakReference<Activity>? = null
    @Volatile private var clientRef: WeakReference<Any>? = null
    @Volatile private var appContext: Context? = null
    @Volatile private var activeBridge: Bridge? = null
    @Volatile private var pendingRebind: Boolean = false
    @Volatile private var providerUnavailable: Boolean = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private val rebindScheduled = AtomicBoolean(false)
    private val rebindRunnable = Runnable { runPendingRebind() }

    private var overlayClientCls: Class<*>? = null
    private var overlayIfaceCls: Class<*>? = null
    private var overlayStubCls: Class<*>? = null
    private var callbackCls: Class<*>? = null

    private var scrollChangedMethod: Method? = null
    private var statusChangedMethod: Method? = null
    private var dataPreparedMethod: Method? = null
    private var startFromFeedMethod: Method? = null
    private var endFromFeedMethod: Method? = null
    private var endFromLauncherMethod: Method? = null

    private var hookServiceIntent = false
    private var hookAsInterface = false
    private var hookConstructors = false

    fun install(classLoader: ClassLoader) {
        if (installed || cleanedUp) return
        installed = true
        reloadConfig()
        var ok = false
        try {
            ok = installInternal(classLoader)
        } catch (t: Throwable) {
            module.log(Log.WARN, TAG, "Google Feed install failed: ${t.message}")
        }
        module.log(
            Log.INFO,
            TAG,
            "Google Feed hook ready (installed=$ok, " +
                "serviceIntent=$hookServiceIntent, asInterface=$hookAsInterface, " +
                "constructors=$hookConstructors, enabled=$enabled)"
        )
        if (ok && clientRef?.get() != null) {
            scheduleRebind()
        }
    }

    fun exportState(out: MutableMap<String, Any>) {
        // AtomicBoolean & WeakReference live in the boot class loader, and referents live
        // in the host launcher class loader — safe to pass across Hot Reload.
        out[STATE_KEY] = enabledState
        clientRef?.let { out[STATE_CLIENT_KEY] = it }
        homeRef?.let { out[STATE_HOME_KEY] = it }
    }

    @Suppress("UNCHECKED_CAST")
    fun restoreState(saved: Map<*, *>) {
        (saved[STATE_KEY] as? AtomicBoolean)?.let { enabledState = it }
        (saved[STATE_CLIENT_KEY] as? WeakReference<Any>)?.let { clientRef = it }
        (saved[STATE_HOME_KEY] as? WeakReference<Activity>)?.let { homeRef = it }
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        bound = false
        pendingRebind = false
        providerUnavailable = false
        rebindScheduled.set(false)
        mainHandler.removeCallbacks(rebindRunnable)
        // Keep activeBridge alive: the launcher keeps the dynamic proxy installed in
        // HiboardOverlayClient across hot reload, and the new hook instance cannot
        // replace it until the service binds again. The new hook instance shares
        // enabledState via exportState/restoreState so live toggle-off still works.
        if (!enabled) {
            activeBridge?.cancelPending()
        }
    }

    private fun installInternal(classLoader: ClassLoader): Boolean {
        val clientCls = findClass(CLIENT, classLoader) ?: return false
        val overlayCls = findClass(OVERLAY, classLoader) ?: return false
        val stubCls = findClass(OVERLAY_STUB, classLoader) ?: return false
        val callbackCls = findClass(CALLBACK, classLoader) ?: return false

        overlayClientCls = clientCls
        overlayIfaceCls = overlayCls
        overlayStubCls = stubCls
        this.callbackCls = callbackCls

        scrollChangedMethod = callbackCls.getMethod("overlayScrollChanged", Float::class.javaPrimitiveType)
        statusChangedMethod = callbackCls.getMethod("overlayStatusChanged", Int::class.javaPrimitiveType)
        dataPreparedMethod = callbackCls.getMethod("hiboardDataPrepared")
        startFromFeedMethod = callbackCls.getMethod("startScrollFromHiboard")
        endFromFeedMethod = callbackCls.getMethod("endScrollFromHiboard")
        endFromLauncherMethod = callbackCls.getMethod("endScrollFromLauncher", Int::class.javaPrimitiveType)

        hookConstructors = hookAllConstructors(clientCls)
        hookServiceIntent = hookMethod(clientCls, "getServiceIntent")
        hookAsInterface = hookMethod(stubCls, "asInterface", IBinder::class.java)
        hookClientObservers(clientCls)

        deoptimizeServiceConnection(clientCls)
        deoptimizeConnectSafely(clientCls)

        return hookServiceIntent || hookAsInterface
    }

    private fun findClass(name: String, classLoader: ClassLoader): Class<*>? =
        runCatching { Class.forName(name, false, classLoader) }.getOrNull()

    private fun hookAllConstructors(cls: Class<*>): Boolean {
        var ok = true
        for (ctor in cls.declaredConstructors) {
            runCatching {
                ctor.isAccessible = true
                module.hook(ctor)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        if (cleanedUp) return@intercept res
                        chain.thisObject?.let { clientRef = WeakReference(it) }
                        val arg0 = (chain.args.firstOrNull() as? Activity)
                        if (arg0 != null) homeRef = WeakReference(arg0)
                        res
                    }
            }.onFailure { ok = false }
        }
        return ok
    }

    private fun hookClientObservers(clientCls: Class<*>) {
        for (methodName in listOf("onResume", "onPause", "reconnect", "startMove")) {
            val method = runCatching {
                clientCls.getDeclaredMethod(methodName).apply { isAccessible = true }
            }.getOrNull() ?: continue
            runCatching {
                module.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (!cleanedUp) {
                            onClientSeen(chain.thisObject)
                        }
                        chain.proceed()
                    }
            }
        }
    }

    private fun onClientSeen(client: Any?) {
        if (client == null || cleanedUp) return
        if (clientRef?.get() !== client) {
            clientRef = WeakReference(client)
        }
        val wantGoogle = enabled
        if (pendingRebind || intentMismatch(client, wantGoogle)) {
            pendingRebind = false
            scheduleRebind()
        }
    }

    private fun hookMethod(cls: Class<*>, name: String, vararg paramTypes: Class<*>): Boolean {
        val method = runCatching {
            cls.getDeclaredMethod(name, *paramTypes).apply { isAccessible = true }
        }.getOrNull() ?: return false

        val isServiceIntent = name == "getServiceIntent"
        val isAsInterface = name == "asInterface"

        module.hook(method)
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept { chain ->
                if (cleanedUp || !enabled) return@intercept chain.proceed()
                when {
                    isServiceIntent -> handleServiceIntent(chain)
                    isAsInterface -> handleAsInterface(chain)
                    else -> chain.proceed()
                }
            }
        return true
    }

    private fun handleServiceIntent(chain: XposedInterface.Chain): Any? {
        bound = false
        val ctx = resolveContext(chain.thisObject)
        if (ctx == null) {
            module.log(Log.WARN, TAG, "No launcher context for Feed overlay; falling back to HiBoard")
            return chain.proceed()
        }
        val pkg = resolveTargetPackage()
        val binding = resolveOverlayBinding(ctx, pkg)
        if (binding == null) {
            module.log(Log.INFO, TAG, "$pkg has no launcher overlay service; HiBoard stays")
            return chain.proceed()
        }
        api = binding.apiVersion
        bound = true
        module.log(Log.INFO, TAG, "Redirecting HiBoard binder to $pkg overlay service, api=$api")
        return binding.intent
    }

    private fun resolveService(ctx: Context, intent: Intent): ResolveInfo? =
        runCatching {
            @Suppress("DEPRECATION")
            ctx.packageManager.resolveService(
                intent,
                android.content.pm.PackageManager.GET_META_DATA or
                    android.content.pm.PackageManager.MATCH_DIRECT_BOOT_AWARE or
                    android.content.pm.PackageManager.MATCH_DIRECT_BOOT_UNAWARE,
            )
        }.getOrNull()

    private fun resolveApiVersion(): Int {
        val ctx = resolveContext() ?: return 0
        val pkg = resolveTargetPackage()
        val withUri = resolveService(ctx, serviceIntent(ctx, pkg, includeAppUri = true))
        val info = withUri ?: if (pkg != GOOGLE_PKG) {
            resolveService(ctx, serviceIntent(ctx, pkg, includeAppUri = false))
        } else {
            null
        }
        return info?.serviceInfo?.metaData?.getInt("service.api.version", 1) ?: 0
    }

    private fun handleAsInterface(chain: XposedInterface.Chain): Any? {
        val binder = chain.getArg(0) as? IBinder ?: return chain.proceed()
        val descriptor = runCatching { binder.interfaceDescriptor }.getOrNull() ?: return chain.proceed()
        if (descriptor != GOOGLE_OVERLAY) return chain.proceed()

        val overlayCls = overlayIfaceCls ?: return chain.proceed()
        if (api <= 0) {
            api = resolveApiVersion().takeIf { it > 0 } ?: 11
            module.log(Log.INFO, TAG, "Resolved Google Feed api=$api at connect")
        }
        val bridge = Bridge(binder, api)
        activeBridge = bridge
        val proxy = Proxy.newProxyInstance(
            overlayCls.classLoader,
            arrayOf(overlayCls),
            bridge
        )
        module.log(Log.INFO, TAG, "Installed Google Feed bridge proxy (api=$api)")
        return proxy
    }

    private fun resolveContext(client: Any? = null): Context? {
        homeRef?.get()?.let { return it }
        clientContext(client)?.let {
            appContext = it
            return it
        }
        appContext?.let { return it }
        return currentApplicationContext()
    }

    private fun clientContext(client: Any?): Context? {
        if (client == null) return null
        return runCatching {
            var cls: Class<*>? = client.javaClass
            var field: java.lang.reflect.Field? = null
            while (cls != null && field == null) {
                field = runCatching { cls.getDeclaredField("mApplicationContext") }.getOrNull()
                cls = cls.superclass
            }
            val f = field ?: return@runCatching null
            f.isAccessible = true
            f.get(client) as? Context
        }.getOrNull()
    }

    private fun currentApplicationContext(): Context? = runCatching {
        val at = Class.forName("android.app.ActivityThread")
        (at.getMethod("currentApplication").invoke(null) as? Context)?.applicationContext
    }.getOrNull()

    private data class OverlayBinding(
        val intent: Intent,
        val apiVersion: Int,
    )

    private fun resolveTargetPackage(): String {
        val custom = runCatching {
            prefsProvider()?.getString(providerKey, "")?.trim()
        }.getOrNull().orEmpty()
        val resolved = if (custom.isNotEmpty() && custom != HIBOARD_PKG) custom else GOOGLE_PKG
        targetPackage = resolved
        return resolved
    }

    private fun serviceIntent(
        ctx: Context,
        pkg: String = targetPackage,
        includeAppUri: Boolean = true,
    ): Intent {
        val intent = Intent(ACTION).setPackage(pkg)
        if (includeAppUri) {
            // Standard LauncherClient / ZeroXWare URI: app://<launcher package>:<uid>?v=7&cv=9
            val data = Uri.parse("app://${ctx.packageName}:${Process.myUid()}")
                .buildUpon()
                .appendQueryParameter("v", "7")
                .appendQueryParameter("cv", "9")
                .build()
            intent.setData(data)
        }
        return intent
    }

    private fun resolveOverlayBinding(ctx: Context, pkg: String): OverlayBinding? {
        val primary = serviceIntent(ctx, pkg, includeAppUri = true)
        val primaryInfo = resolveService(ctx, primary)
        if (primaryInfo != null && primaryInfo.serviceInfo?.exported != false) {
            val ver = primaryInfo.serviceInfo?.metaData?.getInt("service.api.version", 1) ?: 1
            return OverlayBinding(primary, ver)
        }

        // Some 3rd-party WINDOW_OVERLAY services omit <data android:scheme="app" />.
        if (pkg != GOOGLE_PKG) {
            val fallback = serviceIntent(ctx, pkg, includeAppUri = false)
            val fallbackInfo = resolveService(ctx, fallback)
            if (fallbackInfo != null && fallbackInfo.serviceInfo?.exported != false) {
                val ver = fallbackInfo.serviceInfo?.metaData?.getInt("service.api.version", 1) ?: 1
                return OverlayBinding(fallback, ver)
            }
        }

        // At boot the launcher starts before the user is unlocked. Credential-encrypted
        // overlay services do not resolve yet; keep the target intent and resolve API
        // version lazily in asInterface().
        val locked = runCatching {
            ctx.getSystemService(UserManager::class.java)?.isUserUnlocked == false
        }.getOrDefault(false)
        val installed = runCatching {
            ctx.packageManager.getApplicationInfo(pkg, 0)
        }.isSuccess
        if (locked || (pkg == GOOGLE_PKG && installed)) {
            module.log(
                Log.INFO,
                TAG,
                "Overlay $pkg not resolvable yet (locked=$locked); deferring bind"
            )
            return OverlayBinding(primary, 0)
        }
        return null
    }

    private fun deoptimizeServiceConnection(clientCls: Class<*>) {
        runCatching {
            val connField = clientCls.getDeclaredField("mServiceConnection")
            val connType = connField.type
            val onConnected = connType.getDeclaredMethod(
                "onServiceConnected",
                ComponentName::class.java,
                IBinder::class.java,
            )
            val deoptimized = module.deoptimize(onConnected)
            if (!deoptimized) {
                module.log(Log.WARN, TAG, "deoptimize(onServiceConnected) returned false")
            }
        }.onFailure {
            module.log(Log.WARN, TAG, "deoptimize onServiceConnected failed: ${it.message}")
        }
    }

    private fun deoptimizeConnectSafely(clientCls: Class<*>) {
        runCatching {
            val connectSafely = clientCls.declaredMethods.firstOrNull { it.name == "connectSafely" }
            if (connectSafely != null) {
                module.deoptimize(connectSafely)
            }
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key == null || key == enabledKey || key == providerKey) {
            providerUnavailable = false
            resolveTargetPackage()
            val wantFeed = isEnabledInPrefs()
            val client = clientRef?.get()
            if (client == null) {
                enabled = wantFeed
                pendingRebind = true
                return
            }
            if (wantFeed) {
                enabled = true
            }
            scheduleRebind()
        }
    }

    private fun scheduleRebind() {
        if (cleanedUp) return
        if (rebindScheduled.compareAndSet(false, true)) {
            mainHandler.post(rebindRunnable)
        }
    }

    private fun runPendingRebind() {
        rebindScheduled.set(false)
        if (cleanedUp) return
        val wantFeed = isEnabledInPrefs()
        val desiredPkg = resolveTargetPackage()
        val client = clientRef?.get()
        if (client == null) {
            enabled = wantFeed
            pendingRebind = true
            return
        }
        if (isClientDestroyed(client)) {
            enabled = wantFeed
            clientRef = null
            return
        }
        val desiredIntent = resolveDesiredIntent(client, wantFeed, desiredPkg)
        val currentIntent = readIntentField(client)
        if (currentIntent?.`package` == desiredIntent.`package` &&
            currentIntent?.action == desiredIntent.action
        ) {
            enabled = wantFeed
            return
        }

        // Detach old overlay before flipping enabled=false so Bridge can transmit
        // TRANSCODE_WINDOW_DETACHED cleanly when switching providers or back to HiBoard.
        detachCurrentOverlay(client)
        activeBridge?.cancelPending()
        activeBridge = null
        if (!wantFeed) {
            bound = false
        }
        enabled = wantFeed

        if (!writeIntentField(client, desiredIntent)) {
            module.log(Log.WARN, TAG, "Failed to update mServiceIntent for live rebind")
            return
        }
        clearOverlayField(client)
        invokeRebind(client)
        module.log(
            Log.INFO,
            TAG,
            "Live-rebound overlay client to ${desiredIntent.`package`} (enabled=$wantFeed, api=$api)"
        )
    }

    private fun intentMismatch(client: Any, wantFeed: Boolean): Boolean {
        if (wantFeed && providerUnavailable) return false
        val currentPkg = readIntentField(client)?.`package` ?: return false
        val expectedPkg = if (wantFeed) resolveTargetPackage() else HIBOARD_PKG
        return currentPkg != expectedPkg
    }

    private fun resolveDesiredIntent(client: Any, wantFeed: Boolean, pkg: String): Intent {
        if (!wantFeed) {
            providerUnavailable = false
            return stockHiBoardIntent()
        }
        val ctx = resolveContext(client) ?: return stockHiBoardIntent()
        val binding = resolveOverlayBinding(ctx, pkg)
        if (binding != null) {
            providerUnavailable = false
            api = binding.apiVersion
            bound = true
            return binding.intent
        }
        providerUnavailable = true
        module.log(Log.INFO, TAG, "$pkg has no launcher overlay service; keeping HiBoard")
        return stockHiBoardIntent()
    }

    private fun stockHiBoardIntent(): Intent =
        Intent(HIBOARD_ACTION).setPackage(HIBOARD_PKG)

    private fun findField(obj: Any, name: String): java.lang.reflect.Field? {
        var cls: Class<*>? = obj.javaClass
        while (cls != null) {
            val f = runCatching { cls.getDeclaredField(name) }.getOrNull()
            if (f != null) {
                f.isAccessible = true
                return f
            }
            cls = cls.superclass
        }
        return null
    }

    private fun isClientDestroyed(client: Any): Boolean = runCatching {
        findField(client, "mDestroyed")?.getBoolean(client) == true
    }.getOrDefault(false)

    private fun readIntentField(client: Any): Intent? = runCatching {
        findField(client, "mServiceIntent")?.get(client) as? Intent
    }.getOrNull()

    private fun writeIntentField(client: Any, intent: Intent): Boolean = runCatching {
        val field = findField(client, "mServiceIntent") ?: return@runCatching false
        field.set(client, intent)
        true
    }.getOrDefault(false)

    private fun detachCurrentOverlay(client: Any) {
        runCatching {
            val overlay = findField(client, "mOverlay")?.get(client) ?: return@runCatching
            val detach = overlay.javaClass.getMethod("windowDetached", Boolean::class.javaPrimitiveType)
            detach.invoke(overlay, false)
        }
    }

    private fun clearOverlayField(client: Any) {
        runCatching {
            findField(client, "mOverlay")?.set(client, null)
        }
    }

    private fun invokeRebind(client: Any) {
        val called = runCatching {
            val method = client.javaClass.getMethod("reBindService")
            method.invoke(client)
            true
        }.getOrDefault(false)
        if (called) return

        // Fallback if a ROM variant omits reBindService()
        runCatching {
            val ctx = resolveContext(client)
            val connField = findField(client, "mServiceConnection")
            val connectedField = findField(client, "mIsServiceConnected")
            val stateField = findField(client, "mState")
            val conn = connField?.get(client) as? android.content.ServiceConnection
            if (ctx != null && conn != null && connectedField?.getBoolean(client) == true) {
                runCatching { ctx.unbindService(conn) }
                connectedField.setBoolean(client, false)
            }
            stateField?.setInt(client, 0)
            client.javaClass.getMethod("reconnect").invoke(client)
        }.onFailure {
            module.log(Log.WARN, TAG, "Fallback rebind failed: ${it.message}")
        }
    }

    private fun reloadConfig() {
        enabled = isEnabledInPrefs()
        resolveTargetPackage()
    }

    private fun isEnabledInPrefs(): Boolean = runCatching {
        prefsProvider()?.getBoolean(enabledKey, false) == true
    }.getOrDefault(false)

    // ---------------------------------------------------------------------------
    // Dynamic proxy that translates Vivo ILauncherOverlay RPC → Google transact codes
    // ---------------------------------------------------------------------------
    private inner class Bridge(
        private val remote: IBinder,
        private val api: Int,
    ) : InvocationHandler {
        private var callback: FeedCallback? = null
        private var scrolling = false
        private var state = STATE_STARTED // bit 0 = started, bit 1 = resumed

        override fun invoke(proxy: Any, method: Method, args: Array<out Any?>?): Any? {
            // Keep the proxy that survived a hot reload functional and still honor live
            // toggle-off: the next hook instance updates the shared enabledState on
            // onRemotePrefsChanged, and this survivor reads that same AtomicBoolean.
            if (!enabled) {
                callback?.cancelQuiet()
                return idleValue(method.returnType)
            }
            val a = args ?: emptyArray<Any>()
            val name = method.name
            try {
                when (name) {
                    "toString" -> return "GoogleFeed bridge $remote"
                    "hashCode" -> return System.identityHashCode(proxy)
                    "equals" -> return proxy === a.firstOrNull()
                    "asBinder" -> return remote

                    "startScroll" -> {
                        begin()
                        return Unit
                    }
                    "onScroll" -> {
                        val progress = (a.firstOrNull() as? Number)?.toFloat() ?: 0f
                        if (progress > 0f) begin()
                        send(TRANSCODE_ON_SCROLL) { it ->
                            it.writeFloat((progress / pageWidth()).coerceIn(0f, 1f))
                        }
                        return Unit
                    }
                    "endScroll" -> {
                        release()
                        return Unit
                    }
                    "onScrollEvent" -> {
                        val type = (a.getOrNull(0) as? Number)?.toInt()
                        if (type == 2) release()
                        return Unit
                    }
                    "openOverlay" -> {
                        send(TRANSCODE_OPEN_OVERLAY) { it ->
                            it.writeInt((a.getOrNull(0) as? Number)?.toInt() ?: 0)
                        }
                        return Unit
                    }
                    "hideOverlay" -> {
                        send(TRANSCODE_CLOSE_OVERLAY) { it ->
                            it.writeInt(0)
                        }
                        return Unit
                    }
                    "closeOverlay" -> {
                        send(TRANSCODE_CLOSE_OVERLAY) { it ->
                            it.writeInt((a.getOrNull(0) as? Number)?.toInt() ?: 0)
                        }
                        return Unit
                    }
                    "getHiboardScale" -> return 1.0f

                    "windowAttached" -> {
                        attach(a.getOrNull(0), a.getOrNull(1))
                        return Unit
                    }
                    "windowDetached" -> {
                        send(TRANSCODE_WINDOW_DETACHED) { it ->
                            it.writeInt(if (a.getOrNull(0) == true) 1 else 0)
                        }
                        return Unit
                    }

                    "onPause" -> {
                        activity(state and 2.inv())
                        return Unit
                    }
                    "onResume" -> {
                        activity(state or 2)
                        return Unit
                    }
                    "getHomeExitIntercept" -> {
                        val cb = callback
                        if (cb != null && cb.isOpen) {
                            send(TRANSCODE_CLOSE_OVERLAY) { it -> it.writeInt(1) }
                        }
                        return false
                    }
                }
            } catch (e: RemoteException) {
                throw e
            } catch (t: Throwable) {
                module.log(Log.WARN, TAG, "Bridge error on $name: ${t.message}")
            }
            return idleValue(method.returnType)
        }

        private fun begin() {
            if (scrolling) return
            scrolling = true
            callback?.dragged()
            send(TRANSCODE_START_SCROLL) {}
        }

        private fun release() {
            if (!scrolling) return
            scrolling = false
            callback?.lifted()
            send(TRANSCODE_END_SCROLL) {}
        }

        private fun attach(windowParams: Any?, vivoCallback: Any?) {
            val layout = runCatching {
                val field = windowParams?.javaClass?.getField("mLayoutParams")
                (field?.get(windowParams) as? WindowManager.LayoutParams)
            }.getOrNull()
                ?: runCatching {
                    homeRef?.get()?.window?.attributes
                }.getOrNull()

            if (layout == null || vivoCallback == null) {
                module.log(Log.WARN, TAG, "windowAttached with null params or callback; skip")
                return
            }
            val feedParams = forFeed(layout)
            if (feedParams == null) {
                module.log(Log.WARN, TAG, "forFeed returned null; skip attach")
                return
            }
            val cb = FeedCallback(vivoCallback)
            callback = cb
            if (api < 3) {
                send(TRANSCODE_WINDOW_ATTACHED) { it ->
                    writeTyped(it, feedParams)
                    it.writeStrongBinder(cb)
                    it.writeInt(5)
                }
            } else {
                val bundle = Bundle().apply {
                    putParcelable("layout_params", feedParams)
                    val ctx = resolveContext()
                    if (ctx != null) {
                        val config = ctx.resources.configuration
                        putParcelable("configuration", config)
                    }
                    putInt("client_options", 5)
                }
                send(TRANSCODE_WINDOW_ATTACHED_2) { it ->
                    writeTyped(it, bundle)
                    it.writeStrongBinder(cb)
                }
            }
            module.log(Log.INFO, TAG, "Google Feed window attached, api=$api")
        }

        private fun activity(next: Int) {
            state = next
            if (api >= 4) {
                send(TRANSCODE_SET_ACTIVITY_STATE) { it -> it.writeInt(state) }
            } else {
                val code = if (next and 2 != 0) TRANSCODE_ON_RESUME else TRANSCODE_ON_PAUSE
                send(code) {}
            }
        }

        fun cancelPending() {
            callback?.cancelQuiet()
        }

        private fun send(code: Int, write: (Parcel) -> Unit) {
            val parcel = Parcel.obtain()
            try {
                parcel.writeInterfaceToken(GOOGLE_OVERLAY)
                write(parcel)
                remote.transact(code, parcel, null, 1 /* FLAG_ASYNC_REQUEST */)
            } finally {
                parcel.recycle()
            }
        }
    }

    // ---------------------------------------------------------------------------
    // Callback Binder that the Google app calls back into
    // ---------------------------------------------------------------------------
    private inner class FeedCallback(private val vivo: Any) : Binder() {
        private val main = Handler(Looper.getMainLooper())
        private var lastProgress = 0f
        private var fromFeed = false
        private var prepared = false
        private var dragState = 0 // 0 idle, 1 dragging, 2 settling
        private val quiet: Runnable = Runnable { settled() }

        init {
            attachInterface(null, GOOGLE_CALLBACK)
        }

        val isOpen: Boolean
            get() = synchronized(this) { lastProgress >= 0.999f }

        fun cancelQuiet() {
            main.removeCallbacks(quiet)
        }

        @Suppress("OverridePublic")
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            when (code) {
                1 -> {
                    data.enforceInterface(GOOGLE_CALLBACK)
                    scrolled(data.readFloat())
                }
                2 -> {
                    data.enforceInterface(GOOGLE_CALLBACK)
                    status(data.readInt())
                }
                else -> return super.onTransact(code, data, reply, flags)
            }
            return true
        }

        fun dragged() = synchronized(this) {
            dragState = 1
            main.removeCallbacks(quiet)
        }

        fun lifted() = synchronized(this) {
            dragState = 2
            main.removeCallbacks(quiet)
            main.postDelayed(quiet, 400)
        }

        private fun scrolled(progress: Float) = synchronized(this) {
            val clamped = progress.coerceIn(0f, 1f)
            if (dragState == 0 && !fromFeed && lastProgress >= 0.999f && clamped < 0.999f) {
                fromFeed = true
                invokeMethod(vivo, startFromFeedMethod)
            }
            invokeMethod(vivo, scrollChangedMethod, pageWidth() * clamped)
            if (fromFeed && (clamped <= 0.001f || clamped >= 0.999f)) {
                fromFeed = false
                invokeMethod(vivo, endFromFeedMethod)
            }
            lastProgress = clamped
            if (dragState == 2) {
                main.removeCallbacks(quiet)
                if (clamped >= 0.999f || clamped <= 0.001f) {
                    settled()
                } else {
                    main.postDelayed(quiet, 400)
                }
            }
        }

        private fun settled() {
            if (dragState != 2) return
            dragState = 0
            main.removeCallbacks(quiet)
            invokeMethod(vivo, endFromLauncherMethod, if (lastProgress >= 0.999f) 1 else 0)
        }

        private fun status(value: Int) {
            invokeMethod(vivo, statusChangedMethod, value)
            val attached = value and 1 != 0
            if (attached && !prepared) {
                invokeMethod(vivo, dataPreparedMethod)
            }
            if (attached != prepared) {
                module.log(Log.INFO, TAG, "Google Feed ${if (attached) "attached" else "detached"}")
            }
            prepared = attached
        }

        private fun invokeMethod(target: Any?, method: Method?, vararg args: Any?) {
            if (target == null || method == null) return
            runCatching {
                method.isAccessible = true
                method.invoke(target, *args)
            }.onFailure {
                module.log(Log.WARN, TAG, "FeedCallback invoke ${method.name} failed: ${it.message}")
            }
        }
    }

    // ---------------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------------
    private fun pageWidth(): Float {
        homeRef?.get()?.let { act ->
            act.window?.decorView?.let { view ->
                if (view.width > 0) return view.width.toFloat()
            }
        }
        val ctx = resolveContext()
        ctx?.resources?.displayMetrics?.widthPixels?.let {
            if (it > 0) return it.toFloat()
        }
        return 1f
    }

    private fun forFeed(params: WindowManager.LayoutParams): WindowManager.LayoutParams? {
        return try {
            val copy = WindowManager.LayoutParams().also { it.copyFrom(params) }
            val privateFlagsField = WindowManager.LayoutParams::class.java.getField("privateFlags")
            var mask = 0
            GATED_FLAGS.forEach { (fieldName, fallback) ->
                val value = runCatching {
                    WindowManager.LayoutParams::class.java.getField(fieldName).getInt(null)
                }.getOrDefault(fallback)
                mask = mask or value
            }
            val current = privateFlagsField.getInt(copy)
            if (current and mask != 0) {
                privateFlagsField.setInt(copy, current and mask.inv())
            }
            copy
        } catch (t: Throwable) {
            module.log(Log.WARN, TAG, "forFeed failed: ${t.message}")
            null
        }
    }

    private fun writeTyped(parcel: Parcel, value: Parcelable?) {
        if (value == null) {
            parcel.writeInt(0)
        } else {
            parcel.writeInt(1)
            value.writeToParcel(parcel, 0)
        }
    }

    private fun idleValue(type: Class<*>): Any? = when (type) {
        Boolean::class.javaPrimitiveType -> false
        Int::class.javaPrimitiveType -> 0
        Long::class.javaPrimitiveType -> 0L
        Float::class.javaPrimitiveType -> 0f
        Double::class.javaPrimitiveType -> 0.0
        Short::class.javaPrimitiveType -> 0.toShort()
        Byte::class.javaPrimitiveType -> 0.toByte()
        Char::class.javaPrimitiveType -> '\u0000'
        List::class.java -> ArrayList<Any>()
        Collection::class.java -> ArrayList<Any>()
        Map::class.java -> HashMap<Any, Any>()
        else -> null
    }

    companion object {
        private const val TAG = "OriginHooks/GoogleFeed"
        const val STATE_KEY = "google_feed_enabled_state"
        private const val STATE_CLIENT_KEY = "google_feed_client_ref"
        private const val STATE_HOME_KEY = "google_feed_home_ref"

        private const val CLIENT = "com.vivo.jovi.remoteservice.launcherclient.HiboardOverlayClient"
        private const val OVERLAY = "com.vivo.jovi.remoteservice.launcherclient.ILauncherOverlay"
        private const val OVERLAY_STUB = "com.vivo.jovi.remoteservice.launcherclient.ILauncherOverlay\$Stub"
        private const val CALLBACK = "com.vivo.jovi.remoteservice.launcherclient.ILauncherOverlayCallback"
        private const val GOOGLE_PKG = FeatureRegistry.PKG_GOOGLE_APP
        private const val HIBOARD_PKG = "com.vivo.hiboard"
        private const val HIBOARD_ACTION = "com.vivo.hiboard.LauncherOverlayService"
        private const val ACTION = "com.android.launcher3.WINDOW_OVERLAY"
        private const val GOOGLE_OVERLAY = "com.google.android.libraries.launcherclient.ILauncherOverlay"
        private const val GOOGLE_CALLBACK = "com.google.android.libraries.launcherclient.ILauncherOverlayCallback"

        // transact codes
        private const val TRANSCODE_START_SCROLL = 1
        private const val TRANSCODE_ON_SCROLL = 2
        private const val TRANSCODE_END_SCROLL = 3
        private const val TRANSCODE_WINDOW_ATTACHED = 4
        private const val TRANSCODE_WINDOW_DETACHED = 5
        private const val TRANSCODE_CLOSE_OVERLAY = 6
        private const val TRANSCODE_ON_PAUSE = 7
        private const val TRANSCODE_ON_RESUME = 8
        private const val TRANSCODE_OPEN_OVERLAY = 9
        private const val TRANSCODE_WINDOW_ATTACHED_2 = 14
        private const val TRANSCODE_SET_ACTIVITY_STATE = 16

        private const val STATE_STARTED = 1

        private val GATED_FLAGS = listOf(
            "PRIVATE_FLAG_INTERCEPT_GLOBAL_DRAG_AND_DROP" to Int.MIN_VALUE,
            "PRIVATE_FLAG_TRUSTED_OVERLAY" to 0x00000002,
        )
    }
}