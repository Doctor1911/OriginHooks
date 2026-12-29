package com.originhooks.app.xposed.handlers.sysui

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Unified AOSP Volume Bar & Material You Expressive Volume Dialog for `com.android.systemui`
 * (OriginOS 5, 6 & 7).
 *
 * - **AOSP Volume Bar** (`aosp_volume_bar`): replaces Vivo's proprietary volume plugin dialog
 *   with Android's built-in `VolumeDialogImpl` tinted with the system Monet accent.
 * - **Material Volume Dialog** (`material_volume_dialog`): enables `VolumeDialogImpl` and styles
 *   the dialog container, 17 dimension tokens, surface colors, and sliders with a segmented
 *   Material 3 Expressive pill drawable (`ExpressiveVolumeDrawable`).
 *
 * Supports **live switching** between Vivo stock, AOSP, and Material volume dialogs without
 * restarting SystemUI (avoiding repeated SystemUI kills that can trigger LSPosed Safe Mode),
 * plus Hot Reload state preservation and OriginOS 5 / 6 / 7 compatibility.
 */
class VolumeDialogStyleHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_AOSP_VOLUME_BAR)
    private val styleKey = HookPreferences.KEY_VOLUME_DIALOG_STYLE
    private val perAppModeKey = HookPreferences.KEY_VOLUME_PER_APP_MODE
    private val legacyMatEnabledKey = HookPreferences.featureEnabledKey("material_volume_dialog")

    @Volatile private var aospEnabled: Boolean = false
    @Volatile private var materialEnabled: Boolean = false
    @Volatile private var perAppMode: String = HookPreferences.VOLUME_PER_APP_EXPAND
    @Volatile private var perAppExpanded: Boolean = false
    @Volatile private var cleanedUp: Boolean = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private val hookedImplClasses = Collections.synchronizedSet(HashSet<Class<*>>())
    private val progressHookInstalled = AtomicBoolean(false)

    @Volatile private var componentRef: WeakReference<Any>? = null
    @Volatile private var aospLazyRef: WeakReference<Any>? = null
    @Volatile private var aospDialogRef: WeakReference<Any>? = null
    @Volatile private var vivoDialogRef: WeakReference<Any>? = null

    private val aospDialogs = Collections.synchronizedMap(WeakHashMap<Any, Any>())
    private val styledSeekBars = Collections.synchronizedMap(WeakHashMap<SeekBar, ExpressiveVolumeDrawable>())
    private val appIconCache = Collections.synchronizedMap(LinkedHashMap<String, Drawable>(16, 0.75f, true))
    private val appLastNonZeroLevel = Collections.synchronizedMap(HashMap<String, Int>())
    private val attachedAppSeekBars = Collections.synchronizedMap(WeakHashMap<View, Pair<String, SeekBar>>())
    @Volatile private var attachedPerAppStyleMat: Boolean? = null
    @Volatile private var aospCachedSurfaceColor: Int = 0
    @Volatile private var audioBlacklistCache: Set<String>? = null
    @Volatile private var getAppMediaVolMethod: Method? = null
    @Volatile private var cachedActiveApps: List<ActiveAudioApp> = emptyList()
    @Volatile private var lastActiveAppsQueryMs: Long = 0L

    private data class ActiveAudioApp(
        val uid: Int,
        val pkgName: String,
    )

    private val isAospActive: Boolean
        get() = aospEnabled || materialEnabled

    fun install(classLoader: ClassLoader) {
        refreshPrefs()
        var hookCount = 0

        hookCount += hookAospVolumeComponent(classLoader)
        hookCount += hookMaterialVolumeResources()
        hookCount += hookProgressBarSetter()
        hookCount += hookMediaOutputDialog(classLoader)
        runCatching { Class.forName(VOLUME_DIALOG_IMPL_CLASS, false, classLoader) }.getOrNull()?.let { cls ->
            hookCount += hookVolumeDialogImplClass(cls)
        }
        aospDialogRef?.get()?.let { existingAosp ->
            hookCount += hookVolumeDialogImplClass(existingAosp.javaClass)
        }
        if (componentRef?.get() == null) {
            discoverLiveVolumeComponent()
        }
        if (isAospActive) {
            aospDialogRef?.get()?.let { allowAospShowImmediately(it) }
            // Hot Reload recovery: re-apply live dialog switch/styling immediately so updated
            // Material 3 / AOSP styling takes effect without toggling off & on.
            mainHandler.post {
                if (!cleanedUp && isAospActive) applyLiveDialogSwitch()
            }
        }

        module.log(
            Log.INFO,
            TAG,
            "Installed VolumeDialogStyleHook ($hookCount hooks, aosp=$aospEnabled, material=$materialEnabled)",
        )
    }

    fun exportState(out: MutableMap<String, Any>) {
        componentRef?.get()?.let { out[STATE_COMP] = it }
        aospLazyRef?.get()?.let { out[STATE_LAZY] = it }
        aospDialogRef?.get()?.let { out[STATE_AOSP] = it }
        vivoDialogRef?.get()?.let { out[STATE_VIVO] = it }
    }

    fun restoreState(saved: Map<*, *>) {
        saved[STATE_COMP]?.let { comp ->
            componentRef = WeakReference(comp)
            saved[STATE_AOSP]?.let { aosp ->
                aospDialogRef = WeakReference(aosp)
                aospDialogs[comp] = aosp
            }
        }
        saved[STATE_LAZY]?.let { aospLazyRef = WeakReference(it) }
        saved[STATE_VIVO]?.let { vivoDialogRef = WeakReference(it) }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key == null || key == enabledKey || key == styleKey || key == perAppModeKey || key == legacyMatEnabledKey) {
            val prevAosp = aospEnabled
            val prevMat = materialEnabled
            val prevPerApp = perAppMode
            refreshPrefs()
            val explicitVolumeChange = key == enabledKey || key == styleKey
            if (prevAosp != aospEnabled || prevMat != materialEnabled || explicitVolumeChange) {
                mainHandler.post {
                    if (!cleanedUp) applyLiveDialogSwitch()
                }
            } else if (prevPerApp != perAppMode || key == perAppModeKey) {
                perAppExpanded = false
                mainHandler.post {
                    if (!cleanedUp && isAospActive) {
                        aospDialogRef?.get()?.let { syncPerAppUi(it, forceQuery = true) }
                    }
                }
            }
        }
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        aospEnabled = false
        materialEnabled = false
        perAppExpanded = false
        mainHandler.removeCallbacksAndMessages(null)
        val seekBars = synchronized(styledSeekBars) { styledSeekBars.keys.toList() }
        val pairIcons = synchronized(tintedPairIcons) { tintedPairIcons.toList() }
        val aospDlg = aospDialogRef?.get()
        aospDialogs.clear()
        styledSeekBars.clear()
        tintedPairIcons.clear()
        hookedImplClasses.clear()
        resDimenCache.clear()
        resColorCache.clear()
        appIconCache.clear()
        appLastNonZeroLevel.clear()
        attachedAppSeekBars.clear()
        attachedPerAppStyleMat = null
        aospCachedSurfaceColor = 0
        audioBlacklistCache = null
        cachedActiveApps = emptyList()
        inUpdateBgGuard.remove()
        progressHookInstalled.set(false)
        val detachDrawables = {
            for (sb in seekBars) {
                if (sb.progressDrawable is ExpressiveVolumeDrawable) {
                    runCatching { sb.progressDrawable = null }
                }
            }
            for (iv in pairIcons) {
                runCatching { iv.clearColorFilter() }
            }
            if (aospDlg != null) {
                removePerAppViews(aospDlg)
                (readField(aospDlg, "mRingerAndDrawerContainer") as? View)?.let { v ->
                    if (v.background is ExpressiveRingerLayerDrawable) {
                        runCatching { v.background = null }
                    }
                }
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            detachDrawables()
        } else {
            mainHandler.post(detachDrawables)
        }
    }

    private fun refreshPrefs() {
        val prefs = prefsProvider()
        val active = prefs?.getBoolean(enabledKey, false) == true
        val style = runCatching {
            prefs?.getString(styleKey, HookPreferences.VOLUME_STYLE_MATERIAL)
        }.getOrNull() ?: HookPreferences.VOLUME_STYLE_MATERIAL
        val rawPerApp = runCatching {
            prefs?.getString(perAppModeKey, HookPreferences.VOLUME_PER_APP_EXPAND)
        }.getOrNull() ?: HookPreferences.VOLUME_PER_APP_EXPAND
        perAppMode = if (rawPerApp in HookPreferences.VALID_VOLUME_PER_APP_MODES) {
            rawPerApp
        } else {
            HookPreferences.VOLUME_PER_APP_EXPAND
        }
        aospEnabled = active && style == HookPreferences.VOLUME_STYLE_AOSP
        materialEnabled = active && style != HookPreferences.VOLUME_STYLE_AOSP
    }

    // -------------------------------------------------------------------------
    // Live switching between Vivo plugin dialog, AOSP dialog, and Material dialog
    // -------------------------------------------------------------------------
    private fun applyLiveDialogSwitch() {
        var comp = componentRef?.get()
        if (comp == null || (isAospActive && aospDialogRef?.get() == null && aospLazyRef?.get() == null)) {
            discoverLiveVolumeComponent()
            comp = componentRef?.get()
        }
        if (comp == null) return
        if (isAospActive) {
            val aosp = resolveOrCreateAospDialog(comp) ?: return
            hookVolumeDialogImplClass(aosp.javaClass)
            styledSeekBars.clear()
            activateDialog(comp, aosp, forceReinit = true)
            allowAospShowImmediately(aosp)
            module.log(
                Log.INFO,
                TAG,
                "Live-switched VolumeDialog -> AOSP/Material (aosp=$aospEnabled, material=$materialEnabled)",
            )
        } else {
            val vivo = vivoDialogRef?.get()
            if (vivo != null) {
                styledSeekBars.clear()
                restoreVivoDialogWithoutReinit(comp, vivo)
                module.log(Log.INFO, TAG, "Live-switched VolumeDialog -> Vivo native plugin")
            }
        }
    }

    /**
     * Vivo's `VolumeDialogImpl` starts with `mIsAllowShowDialog = false` and posts msg 1001
     * with a 40,000ms delay inside `init()`. Force it true immediately so pressing hardware
     * volume buttons responds right away after toggling or Hot Reload.
     */
    private fun allowAospShowImmediately(dialog: Any) {
        if (dialog.javaClass.name != VOLUME_DIALOG_IMPL_CLASS) return
        writeField(dialog, "mIsAllowShowDialog", true)
        (readField(dialog, "mHandler") as? Handler)?.removeMessages(1001)
    }

    private fun suspendVivoDialog(vivoDialog: Any) {
        runCatching {
            vivoDialog.javaClass.methods
                .firstOrNull { it.name == "dismissForOldDalog" && it.parameterCount == 0 }
                ?.invoke(vivoDialog)
        }
        val controller = readField(vivoDialog, "mController")
        val cb = readField(vivoDialog, "mControllerCallbackH")
        val handler = readField(vivoDialog, "mHandler") as? Handler
        if (controller != null && cb != null) {
            runCatching {
                controller.javaClass.methods
                    .firstOrNull { it.name == "removeCallback" && it.parameterCount == 1 }
                    ?.invoke(controller, cb)
            }
            runCatching { handler?.removeCallbacksAndMessages(null) }
        } else {
            runCatching {
                vivoDialog.javaClass.methods
                    .firstOrNull { it.name == "destroy" && it.parameterCount == 0 }
                    ?.invoke(vivoDialog)
            }
        }
    }

    private fun restoreVivoDialogWithoutReinit(component: Any, vivoDialog: Any) {
        runCatching {
            val existing = readField(component, "mDialog")
            if (existing != null && existing !== vivoDialog) {
                runCatching {
                    existing.javaClass.methods
                        .firstOrNull { it.name == "destroy" && it.parameterCount == 0 }
                        ?.invoke(existing)
                }
                (readField(existing, "mDialog") as? android.app.Dialog)?.let { dlg ->
                    runCatching { if (dlg.isShowing) dlg.dismiss() }
                }
            }
            writeField(component, "mDialog", vivoDialog)
            val controller = readField(vivoDialog, "mController")
            val cb = readField(vivoDialog, "mControllerCallbackH")
            val handler = readField(vivoDialog, "mHandler") as? Handler
            val nativeWindow = readField(vivoDialog, "mDialog")
            if (nativeWindow != null && controller != null && cb != null && handler != null) {
                // Re-attach controller callback without re-running Vivo's initDialog() so
                // VivoVolumeDialogImpl's window, rows, and offsets remain completely intact.
                controller.javaClass.methods
                    .firstOrNull { it.name == "addCallback" && it.parameterCount == 2 }
                    ?.invoke(controller, cb, handler)
                controller.javaClass.methods
                    .firstOrNull { it.name == "getState" && it.parameterCount == 0 }
                    ?.invoke(controller)
            } else {
                val callback = readField(component, "mVolumeDialogCallback") ?: return
                vivoDialog.javaClass.methods
                    .firstOrNull { it.name == "init" && it.parameterCount == 2 }
                    ?.invoke(vivoDialog, 2020, callback)
            }
        }
    }

    private fun resolveOrCreateAospDialog(component: Any): Any? {
        aospDialogs[component]?.let { return it }
        aospDialogRef?.get()?.let {
            aospDialogs[component] = it
            return it
        }
        val lazy = aospLazyRef?.get() ?: return null
        val created = runCatching {
            lazy.javaClass.methods.firstOrNull { it.name == "get" && it.parameterCount == 0 }?.invoke(lazy)
        }.getOrNull() ?: return null
        aospDialogs[component] = created
        aospDialogRef = WeakReference(created)
        return created
    }

    private fun isVivoPluginDialog(dialog: Any?): Boolean {
        if (dialog == null) return false
        val name = dialog.javaClass.name
        if (name.contains("VivoEmptyVolumeDialog") || name == VOLUME_DIALOG_IMPL_CLASS) return false
        if (dialog === aospDialogRef?.get()) return false
        return name.contains("VolumeDialog", ignoreCase = true) || name.startsWith("com.vivo.")
    }

    /**
     * Recovers live [VolumeDialogComponent], Vivo plugin dialog, and AOSP [VolumeDialogImpl]
     * (or its Dagger provider) from `SystemUIApplication` after a first-time Hot Reload
     * where constructors had already run before the hook was installed.
     */
    private fun discoverLiveVolumeComponent() {
        runCatching {
            val app = currentApplication() ?: return
            val services = readField(app, "mServices") as? Array<*>
            if (services != null) {
                for (svc in services) {
                    if (svc == null) continue
                    if (svc.javaClass.name == VOLUME_COMPONENT_CLASS) {
                        componentRef = WeakReference(svc)
                        break
                    }
                    if (svc.javaClass.name.endsWith(".VolumeUI")) {
                        val comp = readField(svc, "mVolumeComponent")
                        if (comp != null) {
                            componentRef = WeakReference(comp)
                            break
                        }
                    }
                }
            }
            val comp = componentRef?.get() ?: return
            val curDialog = readField(comp, "mDialog")
            if (isVivoPluginDialog(curDialog) && vivoDialogRef?.get() == null) {
                vivoDialogRef = WeakReference(curDialog!!)
            } else if (curDialog != null && curDialog.javaClass.name == VOLUME_DIALOG_IMPL_CLASS && aospDialogRef?.get() == null) {
                aospDialogRef = WeakReference(curDialog)
                aospDialogs[comp] = curDialog
            }

            if (aospDialogRef?.get() == null && aospLazyRef?.get() == null) {
                val sysUiComp = readField(app, "mSysUIComponent")
                    ?: readField(app, "mInitializer")?.let { readField(it, "mSysUIComponent") }
                if (sysUiComp != null) {
                    discoverAospProviderFromComponent(sysUiComp, comp)
                }
            }

            aospDialogRef?.get()?.let { hookVolumeDialogImplClass(it.javaClass) }
            module.log(
                Log.INFO,
                TAG,
                "Live-discovered VolumeDialogComponent (vivo=${vivoDialogRef?.get() != null}, " +
                    "aosp=${aospDialogRef?.get() != null}, lazy=${aospLazyRef?.get() != null})",
            )
        }
    }

    private fun discoverAospProviderFromComponent(sysUiComp: Any, volumeComp: Any) {
        // 1. Check DumpManager dumpables for an existing VolumeDialogImpl instance and
        //    scan Dagger providers (`provideVolumeDialogProvider` on OS 5/6, `volumeDialogProvider`
        //    on OS 5/6/7) so live toggle works immediately without restarting SystemUI.
        var dumpManager: Any? = null
        var fallbackProvider: Any? = null
        var c: Class<*>? = sysUiComp.javaClass
        while (c != null && c != Any::class.java) {
            for (f in c.declaredFields) {
                val fn = f.name.lowercase()
                if (dumpManager == null && fn.contains("dumpmanager")) {
                    f.isAccessible = true
                    val v = runCatching { f.get(sysUiComp) }.getOrNull()
                    if (v != null) {
                        dumpManager = resolveProviderIfNeeded(v)
                    }
                }
                if (aospLazyRef?.get() == null && fn.contains("provider")) {
                    val isExact = fn == "providevolumedialogprovider" || fn == "volumedialogprovider"
                    val isFallback = fn.contains("volumedialogimpl")
                    if (isExact || (isFallback && fallbackProvider == null)) {
                        f.isAccessible = true
                        val prov = runCatching { f.get(sysUiComp) }.getOrNull()
                        if (prov != null && prov.javaClass.methods.any { it.name == "get" && it.parameterCount == 0 }) {
                            if (isExact) {
                                aospLazyRef = WeakReference(prov)
                            } else {
                                fallbackProvider = prov
                            }
                        }
                    }
                }
            }
            c = c.superclass
        }
        if (aospLazyRef?.get() == null && fallbackProvider != null) {
            aospLazyRef = WeakReference(fallbackProvider)
        }

        if (aospDialogRef?.get() == null && dumpManager != null) {
            val dumpables = readField(dumpManager, "dumpables") as? Map<*, *>
            val entry = dumpables?.get("VolumeDialogImpl")
            val impl = entry?.let { readField(it, "dumpable") } ?: entry
            if (impl != null && impl.javaClass.name == VOLUME_DIALOG_IMPL_CLASS) {
                aospDialogRef = WeakReference(impl)
                aospDialogs[volumeComp] = impl
            }
        }
    }

    private fun resolveProviderIfNeeded(obj: Any): Any? {
        if (obj.javaClass.name.contains("DumpManager")) return obj
        val getM = obj.javaClass.methods.firstOrNull { it.name == "get" && it.parameterCount == 0 } ?: return null
        val inner = runCatching { getM.invoke(obj) }.getOrNull() ?: return null
        return if (inner.javaClass.name.contains("DumpManager")) inner else null
    }

    // -------------------------------------------------------------------------
    // AOSP Volume Dialog activation (OS 5 / 6 / 7)
    // -------------------------------------------------------------------------
    private fun hookAospVolumeComponent(classLoader: ClassLoader): Int {
        var count = 0

        // 1. VolumeDialogComponent constructor (universal across OS 5, OS 6, and OS 7)
        runCatching {
            val compCls = Class.forName(VOLUME_COMPONENT_CLASS, false, classLoader)
            for (ctor in compCls.declaredConstructors) {
                module.hook(ctor).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                    val res = chain.proceed()
                    if (cleanedUp) return@intercept res
                    val comp = chain.thisObject ?: return@intercept res
                    componentRef = WeakReference(comp)
                    val lazyArg = chain.args.lastOrNull()
                    if (lazyArg != null) {
                        aospLazyRef = WeakReference(lazyArg)
                    }
                    val currentDialog = readField(comp, "mDialog")
                    if (isVivoPluginDialog(currentDialog)) {
                        vivoDialogRef = WeakReference(currentDialog!!)
                    }
                    if (isAospActive) {
                        val aosp = resolveOrCreateAospDialog(comp)
                        if (aosp != null) {
                            hookVolumeDialogImplClass(aosp.javaClass)
                            activateDialog(comp, aosp, forceReinit = false)
                        }
                    }
                    res
                }
                count++
            }
        }

        // 2. VolumeDialogComponent_Factory.get() fallback (OS 5 & OS 6)
        runCatching {
            val factoryCls = Class.forName("com.android.systemui.volume.VolumeDialogComponent_Factory", false, classLoader)
            for (m in factoryCls.declaredMethods) {
                if (m.name != "get" || m.parameterCount != 0 || Modifier.isAbstract(m.modifiers)) continue
                module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                    val res = chain.proceed()
                    if (!cleanedUp && res != null && res.javaClass.name == VOLUME_COMPONENT_CLASS) {
                        componentRef = WeakReference(res)
                        val provider = chain.thisObject?.let { readField(it, "volumeDialogProvider") }
                        if (provider != null && aospLazyRef?.get() == null) {
                            aospLazyRef = WeakReference(provider)
                        }
                        if (isAospActive) {
                            val aosp = resolveOrCreateAospDialog(res)
                            if (aosp != null) {
                                hookVolumeDialogImplClass(aosp.javaClass)
                                if (readField(res, "mDialog") !== aosp) {
                                    activateDialog(res, aosp, forceReinit = false)
                                }
                            }
                        }
                    }
                    res
                }
                count++
            }
        }

        // 3. Intercept plugin override on OS 5 & OS 6 synthetic lambda (and capture Vivo plugin dialog!)
        runCatching {
            val lambdaCls = Class.forName(
                "com.android.systemui.volume.VolumeDialogComponent\$\$ExternalSyntheticLambda1",
                false,
                classLoader,
            )
            for (m in lambdaCls.declaredMethods) {
                if (m.name != "accept" || Modifier.isAbstract(m.modifiers)) continue
                module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                    if (!cleanedUp) {
                        val self = chain.thisObject
                        val classId = self?.let { readField(it, "\$r8\$classId") as? Int }
                        if (classId == 0) {
                            val comp = readField(self, "f\$0")
                            val incoming = chain.args.firstOrNull()
                            val isVolComp = comp != null && comp.javaClass.name == VOLUME_COMPONENT_CLASS
                            val isDialogArg = incoming == null ||
                                isVivoPluginDialog(incoming) ||
                                incoming.javaClass.name == VOLUME_DIALOG_IMPL_CLASS ||
                                incoming.javaClass.interfaces.any { it.name.endsWith(".VolumeDialog") }
                            if (isVolComp) componentRef = WeakReference(comp!!)
                            if (isVivoPluginDialog(incoming)) {
                                vivoDialogRef = WeakReference(incoming!!)
                            }
                            if (isAospActive && isVolComp && isDialogArg) {
                                val aosp = resolveOrCreateAospDialog(comp!!)
                                if (aosp != null) {
                                    hookVolumeDialogImplClass(aosp.javaClass)
                                    if (readField(comp, "mDialog") !== aosp) {
                                        activateDialog(comp, aosp, forceReinit = false)
                                    }
                                    return@intercept null
                                }
                            }
                        }
                    }
                    chain.proceed()
                }
                count++
            }
        }

        // 4. Universal ExtensionImpl.notifyChanged guard (OS 7 + fallback when plugin connects)
        runCatching {
            val extImplCls = Class.forName(
                "com.android.systemui.statusbar.policy.ExtensionControllerImpl\$ExtensionImpl",
                false,
                classLoader,
            )
            for (m in extImplCls.declaredMethods) {
                if (Modifier.isAbstract(m.modifiers)) continue
                if (m.name != "notifyChanged" && !m.name.contains("notifyChanged")) continue
                module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                    val res = chain.proceed()
                    if (!cleanedUp) {
                        val ext = chain.thisObject
                        val item = ext?.let { readField(it, "mItem") }
                        if (isVivoPluginDialog(item)) {
                            vivoDialogRef = WeakReference(item!!)
                            val comp = componentRef?.get()
                            if (isAospActive && comp != null) {
                                val aosp = resolveOrCreateAospDialog(comp)
                                if (aosp != null && readField(comp, "mDialog") !== aosp) {
                                    hookVolumeDialogImplClass(aosp.javaClass)
                                    activateDialog(comp, aosp, forceReinit = false)
                                }
                            }
                        }
                    }
                    res
                }
                count++
            }
        }

        return count
    }

    private fun activateDialog(component: Any, targetDialog: Any, forceReinit: Boolean) {
        runCatching {
            val existing = readField(component, "mDialog")
            if (!forceReinit && existing === targetDialog) {
                allowAospShowImmediately(targetDialog)
                return
            }
            if (existing != null) {
                if (isVivoPluginDialog(existing)) {
                    // Never destroy() VivoVolumeDialogImpl so toggling back to Stock Vivo
                    // preserves its original views and layout without misalignment.
                    suspendVivoDialog(existing)
                } else {
                    runCatching {
                        existing.javaClass.methods
                            .firstOrNull { it.name == "destroy" && it.parameterCount == 0 }
                            ?.invoke(existing)
                    }
                    (readField(existing, "mDialog") as? android.app.Dialog)?.let { dlg ->
                        runCatching { if (dlg.isShowing) dlg.dismiss() }
                    }
                }
            }
            writeField(component, "mDialog", targetDialog)
            val callback = readField(component, "mVolumeDialogCallback") ?: return
            val initMethod = targetDialog.javaClass.methods
                .firstOrNull { it.name == "init" && it.parameterCount == 2 } ?: return
            initMethod.invoke(targetDialog, 2020, callback)
            allowAospShowImmediately(targetDialog)
        }
    }

    // -------------------------------------------------------------------------
    // Material You Expressive Volume Dialog (Resources + VolumeDialogImpl)
    // -------------------------------------------------------------------------
    private fun hookMaterialVolumeResources(): Int {
        var count = 0
        count += hookResDimen("getDimension") { it }
        count += hookResDimen("getDimensionPixelSize") { px ->
            val r = px.roundToInt()
            when {
                r != 0 -> r
                px > 0f -> 1
                px < 0f -> -1
                else -> 0
            }
        }
        count += hookResDimen("getDimensionPixelOffset") { it.toInt() }
        count += hookResColor("getColor", stateList = false)
        count += hookResColor("getColorStateList", stateList = true)
        return count
    }

    private fun hookResDimen(methodName: String, convert: (Float) -> Any): Int {
        val m = runCatching {
            Resources::class.java.getDeclaredMethod(methodName, Int::class.javaPrimitiveType)
        }.getOrNull() ?: return 0
        module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
            val res = chain.proceed()
            if (cleanedUp || !materialEnabled) return@intercept res
            val resources = chain.thisObject as? Resources ?: return@intercept res
            val id = chain.args.firstOrNull() as? Int ?: return@intercept res
            val dp = materialVolumeDp(resources, id) ?: return@intercept res
            convert(dp * resources.displayMetrics.density)
        }
        return 1
    }

    private fun hookResColor(methodName: String, stateList: Boolean): Int {
        var count = 0
        for (m in Resources::class.java.declaredMethods) {
            if (m.name != methodName || Modifier.isAbstract(m.modifiers)) continue
            if (m.parameterTypes.size != 2 || m.parameterTypes[0] != Int::class.javaPrimitiveType) continue
            module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                val res = chain.proceed()
                if (cleanedUp || !materialEnabled) return@intercept res
                val resources = chain.thisObject as? Resources ?: return@intercept res
                val id = chain.args.firstOrNull() as? Int ?: return@intercept res
                val color = materialVolumeColor(resources, id) ?: return@intercept res
                if (stateList) ColorStateList.valueOf(color) else color
            }
            count++
        }
        return count
    }

    private val resDimenCache = java.util.concurrent.ConcurrentHashMap<Int, String>()
    private val resColorCache = java.util.concurrent.ConcurrentHashMap<Int, Boolean>()

    private fun materialVolumeDp(resources: Resources, id: Int): Float? {
        if (id ushr 24 != 0x7f) return null
        val entry = resDimenCache.getOrPut(id) {
            val pkg = runCatching { resources.getResourcePackageName(id) }.getOrNull()
            if (pkg != FeatureRegistry.PKG_SYSTEMUI) {
                ""
            } else {
                runCatching { resources.getResourceEntryName(id) }.getOrNull().orEmpty()
            }
        }
        if (entry.isEmpty()) return null
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        return when (entry) {
            "volume_dialog_background_corner_radius" -> 24f
            "volume_dialog_slider_height", "volume_row_slider_height" -> if (landscape) 240f else 260f
            "volume_dialog_button_size", "volume_dialog_ringer_size", "volume_dialog_tap_target_size" -> 42f
            "volume_dialog_ringer_rows_padding" -> 6f
            "volume_dialog_components_spacing", "volume_dialog_row_margin_bottom", "volume_dialog_spacer" -> 6f
            "volume_dialog_slider_corner_radius" -> 10f
            "volume_dialog_slider_width_legacy", "volume_dialog_track_width" -> 38f
            "volume_dialog_width", "volume_dialog_slider_width", "volume_dialog_panel_width" -> 48f
            "volume_dialog_panel_width_half" -> 24f
            else -> null
        }
    }

    private fun materialVolumeColor(resources: Resources, id: Int): Int? {
        if (id ushr 24 != 0x7f) return null
        val match = resColorCache.getOrPut(id) {
            val pkg = runCatching { resources.getResourcePackageName(id) }.getOrNull()
            if (pkg != FeatureRegistry.PKG_SYSTEMUI) {
                false
            } else {
                val entry = runCatching { resources.getResourceEntryName(id) }.getOrNull()
                entry == "volume_dialog_background_color" || entry == "volume_dialog_background_color_above_blur"
            }
        }
        if (!match) return null
        val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        return if (night) COLOR_SURFACE_DARK else COLOR_SURFACE_LIGHT
    }

    private fun hookProgressBarSetter(): Int {
        if (!progressHookInstalled.compareAndSet(false, true)) return 0
        return runCatching {
            val m = ProgressBar::class.java.getDeclaredMethod("setProgressDrawable", Drawable::class.java)
            module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                val res = chain.proceed()
                if (cleanedUp || !materialEnabled) return@intercept res
                if (chain.args.firstOrNull() is ExpressiveVolumeDrawable) return@intercept res
                val sb = chain.thisObject as? SeekBar ?: return@intercept res
                if (sb.id ushr 24 != 0x7f) return@intercept res
                val entry = runCatching { sb.resources.getResourceEntryName(sb.id) }.getOrNull()
                if (entry == "volume_row_slider") {
                    styleSlider(sb, null)
                }
                res
            }
            1
        }.getOrDefault(0)
    }

    /**
     * Ensures AOSP's `MediaOutputDialog` (opened from the expanded Volume Panel) renders with an
     * opaque Material 3 surface card and dim backdrop instead of a transparent Vivo blur shell
     * bleeding over the Volume Panel sliders underneath (OriginOS 5, 6 & 7).
     */
    private val tintedPairIcons: MutableSet<ImageView> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))

    private fun hookMediaOutputDialog(classLoader: ClassLoader): Int {
        var count = 0
        // OS 6 / OS 7: MediaOutputDialogDelegate.onCreate + updateButtonBackgroundColorFilter
        runCatching {
            val cls = Class.forName("com.android.systemui.media.dialog.MediaOutputDialogDelegate", false, classLoader)
            for (m in cls.declaredMethods) {
                if (Modifier.isAbstract(m.modifiers)) continue
                when (m.name) {
                    "onCreate" -> {
                        module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                            val res = chain.proceed()
                            if (!cleanedUp && isAospActive) {
                                val delegate = chain.thisObject
                                val dlg = chain.args.firstOrNull { it is android.app.Dialog } as? android.app.Dialog
                                    ?: delegate?.let { readField(it, "currentDialog") as? android.app.Dialog }
                                val contentView = delegate?.let { readField(it, "mDialogView") as? View }
                                applyOpaqueMediaOutputSurface(dlg, contentView, delegate)
                            }
                            res
                        }
                        count++
                    }
                    "updateButtonBackgroundColorFilter" -> {
                        module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                            val res = chain.proceed()
                            if (!cleanedUp && isAospActive) {
                                tintMediaOutputQuickAccessIcons(chain.thisObject)
                            }
                            res
                        }
                        count++
                    }
                }
            }
        }
        // OS 5 / OS 6: MediaOutputBaseDialog.onCreate + updateButtonBackgroundColorFilter
        runCatching {
            val cls = Class.forName("com.android.systemui.media.dialog.MediaOutputBaseDialog", false, classLoader)
            for (m in cls.declaredMethods) {
                if (Modifier.isAbstract(m.modifiers)) continue
                when (m.name) {
                    "onCreate" -> {
                        module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                            val res = chain.proceed()
                            if (!cleanedUp && isAospActive) {
                                val dlg = chain.thisObject as? android.app.Dialog
                                val contentView = dlg?.let { readField(it, "mDialogView") as? View }
                                applyOpaqueMediaOutputSurface(dlg, contentView, dlg)
                            }
                            res
                        }
                        count++
                    }
                    "updateButtonBackgroundColorFilter" -> {
                        module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                            val res = chain.proceed()
                            if (!cleanedUp && isAospActive) {
                                tintMediaOutputQuickAccessIcons(chain.thisObject)
                            }
                            res
                        }
                        count++
                    }
                }
            }
        }
        // OS 5 / OS 6: TYPE_PAIR_NEW_DEVICE ("Connect a device") "+" icon in RecyclerView adapter
        for (adapterName in listOf(
            "com.android.systemui.media.dialog.MediaOutputAdapterLegacy",
            "com.android.systemui.media.dialog.MediaOutputAdapter",
        )) {
            runCatching {
                val cls = Class.forName(adapterName, false, classLoader)
                for (m in cls.declaredMethods) {
                    if (m.name != "onBindViewHolder" || Modifier.isAbstract(m.modifiers)) continue
                    if (m.parameterTypes.size != 2 || m.parameterTypes[1] != Int::class.javaPrimitiveType) continue
                    module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                        val res = chain.proceed()
                        if (!cleanedUp && isAospActive) {
                            fixPairNewDeviceIconTint(
                                adapter = chain.thisObject,
                                viewHolder = chain.args.getOrNull(0),
                                position = chain.args.getOrNull(1) as? Int ?: -1,
                            )
                        }
                        res
                    }
                    count++
                }
            }
        }
        return count
    }

    private fun fixPairNewDeviceIconTint(adapter: Any?, viewHolder: Any?, position: Int) {
        if (adapter == null || viewHolder == null || position < 0) return
        runCatching {
            val icon = readField(viewHolder, "mTitleIcon") as? android.widget.ImageView ?: return@runCatching
            val items = readField(adapter, "mMediaItemList") as? List<*> ?: return@runCatching
            if (position >= items.size) return@runCatching
            val item = items[position] ?: return@runCatching
            val itemType = readField(item, "mMediaItemType") as? Int
            if (itemType == 2) {
                val iconColor = if (isNight(icon.context)) 0xFFE8EAF6.toInt() else 0xFF1E1F25.toInt()
                icon.setColorFilter(iconColor, PorterDuff.Mode.SRC_IN)
                tintedPairIcons.add(icon)
            } else if (tintedPairIcons.remove(icon)) {
                icon.clearColorFilter()
            }
        }
    }

    private fun tintMediaOutputQuickAccessIcons(owner: Any?) {
        if (owner == null) return
        runCatching {
            val dialogView = readField(owner, "mDialogView") as? View
            val connectIcon = readField(owner, "mConnectDeviceIcon") as? android.widget.ImageView
            val sharingIcon = readField(owner, "mAudioSharingIcon") as? android.widget.ImageView
            val connectBtn = readField(owner, "mConnectDeviceButton") as? View
            val ctx = dialogView?.context ?: connectIcon?.context ?: connectBtn?.context ?: return@runCatching
            val iconColor = if (isNight(ctx)) 0xFFE8EAF6.toInt() else 0xFF1E1F25.toInt()
            val tint = ColorStateList.valueOf(iconColor)
            connectIcon?.let { iv ->
                iv.clearColorFilter()
                iv.imageTintList = tint
            }
            sharingIcon?.let { iv ->
                iv.clearColorFilter()
                iv.imageTintList = tint
            }
            connectBtn?.let { btn ->
                runCatching {
                    btn.javaClass.getMethod("setIconTint", ColorStateList::class.java).invoke(btn, tint)
                }
            }
        }
    }

    private fun applyOpaqueMediaOutputSurface(
        dialog: android.app.Dialog?,
        dialogView: View?,
        owner: Any?,
    ) {
        val target = dialogView ?: dialog?.window?.decorView ?: return
        val applyNow = {
            if (!cleanedUp && isAospActive) {
                runCatching {
                    val ctx = target.context
                    val density = ctx.resources.displayMetrics.density
                    val night = isNight(ctx)
                    val bgColor = if (night) COLOR_SURFACE_DARK else COLOR_SURFACE_LIGHT
                    val strokeColor = if (night) 0x29FFFFFF else 0x1F000000
                    val cardBg = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = 28f * density
                        setColor(bgColor)
                        setStroke((1f * density).roundToInt().coerceAtLeast(1), strokeColor)
                    }
                    target.background = cardBg
                    target.clipToOutline = true
                    target.elevation = 16f * density
                    tintMediaOutputQuickAccessIcons(owner)
                    dialog?.window?.let { win ->
                        win.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
                        win.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                        win.setDimAmount(0.50f)
                    }
                }
            }
        }
        applyNow()
        target.post { applyNow() }
    }

    private fun hookVolumeDialogImplClass(implCls: Class<*>): Int {
        if (!hookedImplClasses.add(implCls)) return 0
        val methods = runCatching { implCls.declaredMethods }.getOrNull() ?: return 0
        var count = 0

        val dialogMethods = setOf(
            "initDialog",
            "initSettingsH",
            "updateRowsH",
            "recheckH",
            "updateRingerH",
            "updateBackgroundForDrawerClosedAmount",
        )
        val rowMethods = setOf("updateVolumeRowTintH", "updateVolumeRowH")
        for (m in methods) {
            if (Modifier.isAbstract(m.modifiers)) continue
            when {
                m.name == "init" && m.parameterCount == 2 -> {
                    module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                        val res = chain.proceed()
                        if (!cleanedUp && isAospActive) {
                            chain.thisObject?.let { allowAospShowImmediately(it) }
                        }
                        res
                    }
                    count++
                }
                m.name == "showH" || m.name.endsWith("\$\$Nest\$mshowH") -> {
                    module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                        val target = chain.thisObject ?: chain.args.firstOrNull()
                        if (!cleanedUp && isAospActive && target != null && target.javaClass.name == VOLUME_DIALOG_IMPL_CLASS) {
                            allowAospShowImmediately(target)
                        }
                        val res = chain.proceed()
                        if (!cleanedUp && isAospActive && target != null && target.javaClass.name == VOLUME_DIALOG_IMPL_CLASS) {
                            if (aospEnabled) polishAospDialogChrome(target)
                            syncPerAppUi(target, forceQuery = true)
                        }
                        res
                    }
                    count++
                }
                m.name == "dismissH" || m.name.endsWith("\$\$Nest\$mdismissH") -> {
                    module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                        val res = chain.proceed()
                        if (!cleanedUp) {
                            perAppExpanded = false
                            cachedActiveApps = emptyList()
                            lastActiveAppsQueryMs = 0L
                        }
                        res
                    }
                    count++
                }
                m.name in dialogMethods -> {
                    module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                        val res = chain.proceed()
                        if (!cleanedUp && isAospActive) {
                            chain.thisObject?.let { dlg ->
                                if (materialEnabled) {
                                    if (m.name == "updateBackgroundForDrawerClosedAmount" && inUpdateBgGuard.get() == true) {
                                        return@intercept res
                                    }
                                    if (m.name == "updateBackgroundForDrawerClosedAmount") {
                                        inUpdateBgGuard.set(true)
                                        try {
                                            styleDialog(dlg)
                                        } finally {
                                            inUpdateBgGuard.remove()
                                        }
                                    } else {
                                        styleDialog(dlg)
                                    }
                                    if (m.name == "initDialog") {
                                        (readField(dlg, "mDialogView") as? View)?.post {
                                            if (!cleanedUp && materialEnabled) styleDialog(dlg)
                                        }
                                        // Clear mTopContainer AFTER VolumeDialogImpl's own posted lambda
                                        // ($r8$lambda$P3QRSDL9BBQ7_Fv8W9crBtPQ3qs) attaches layerDrawable2.
                                        (readField(dlg, "mRingerAndDrawerContainer") as? View)?.post {
                                            if (!cleanedUp && materialEnabled) styleDialog(dlg)
                                        }
                                    }
                                } else if (aospEnabled) {
                                    polishAospDialogChrome(dlg)
                                    if (m.name == "initDialog") {
                                        (readField(dlg, "mRingerAndDrawerContainer") as? View)?.post {
                                            if (!cleanedUp && aospEnabled) {
                                                polishAospDialogChrome(dlg)
                                                syncPerAppUi(dlg, forceQuery = false)
                                            }
                                        }
                                    }
                                }
                                if (m.name == "initDialog" || m.name == "updateRowsH") {
                                    syncPerAppUi(dlg, forceQuery = false)
                                }
                            }
                        }
                        res
                    }
                    count++
                }
                m.name in rowMethods -> {
                    module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                        val res = chain.proceed()
                        if (!cleanedUp) {
                            val row = chain.args.firstOrNull {
                                it?.javaClass?.name?.endsWith("\$VolumeRow") == true
                            }
                            if (row != null) {
                                if (materialEnabled) {
                                    styleRow(row)
                                } else if (aospEnabled && m.name == "updateVolumeRowTintH") {
                                    applyAospRowAccent(row)
                                }
                            }
                        }
                        res
                    }
                    count++
                }
            }
        }
        return count
    }

    private fun applyAospRowAccent(row: Any) {
        val app = currentApplication() ?: return
        val tint = ColorStateList.valueOf(resolveSystemAccent(app))
        (readField(row, "sliderProgressSolid") as? Drawable)?.setTintList(tint)
        (readField(row, "slider") as? SeekBar)?.let { sb ->
            sb.progressTintList = tint
            sb.thumbTintList = tint
        }
        (readField(row, "number") as? TextView)?.setTextColor(tint)
    }

    private fun styleDialog(dialog: Any) {
        val app = currentApplication() ?: return
        val active = activeColor(app)
        val surface = surfaceColor(app)
        val onActive = if (isNight(app)) COLOR_SURFACE_DARK else Color.WHITE
        val density = app.resources.displayMetrics.density
        val pillWidthPx = (48f * density).roundToInt()
        val itemSizePx = (42f * density).roundToInt()
        val circlePadPx = ((pillWidthPx - itemSizePx) / 2).coerceAtLeast(0)
        val gapPx = (6f * density).roundToInt()
        val pillRadius = pillWidthPx / 2f

        for (field in listOf("mDialogView", "mDialogRowsViewContainer", "mTopContainer")) {
            (readField(dialog, field) as? View)?.clipToOutline = false
        }
        // Clear container backgrounds (mTopContainer's rectangular LayerDrawable, mDialogRowsViewContainer,
        // mDialogView, and XML volume_dialog_background) so rounded pills have zero square seams.
        (readField(dialog, "mTopContainer") as? View)?.background = null
        (readField(dialog, "mDialogRowsViewContainer") as? View)?.let { container ->
            container.background = null
            (container.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                if (lp.topMargin != gapPx) {
                    lp.topMargin = gapPx
                    container.layoutParams = lp
                }
            }
        }
        (readField(dialog, "mDialogView") as? ViewGroup)?.let { dv ->
            dv.background = null
            for (i in 0 until dv.childCount) {
                val child = dv.getChildAt(i)
                if (child.id ushr 24 == 0x7f) {
                    val entry = runCatching { child.resources.getResourceEntryName(child.id) }.getOrNull()
                    if (entry == "volume_dialog_background") {
                        child.background = null
                        child.visibility = View.GONE
                    }
                }
            }
        }

        (readField(dialog, "mDialogRowsView") as? ViewGroup)?.let { vg ->
            applyRoundedPillBg(vg, surface, pillRadius)
            for (i in 0 until vg.childCount) {
                val rowView = vg.getChildAt(i)
                if (rowView.tag == APP_ROW_TAG) continue
                rowView.background = null
                rowView.setPadding(0, 0, 0, 0)
                enforceWidth(rowView, pillWidthPx)
                if (rowView is ViewGroup && rowView.childCount > 0) {
                    enforceWidth(rowView.getChildAt(0), pillWidthPx)
                }
            }
        }
        (readField(dialog, "mRingerAndDrawerContainer") as? View)?.let { v ->
            // Enforce crisp 48dp symmetric padding around 42dp ringer items so the top ringer
            // circle matches the exact 48dp width of the slider pill and bottom settings circle.
            if (v.paddingLeft != circlePadPx || v.paddingTop != circlePadPx ||
                v.paddingRight != circlePadPx || v.paddingBottom != circlePadPx
            ) {
                v.setPadding(circlePadPx, circlePadPx, circlePadPx, circlePadPx)
            }
            // Keep WRAP_CONTENT width/height so portrait is 48dp wide and landscape drawer
            // can still expand horizontally without clipping; sync internal drawer size field.
            writeField(dialog, "mRingerDrawerItemSize", itemSizePx)
            // Replace Vivo's flat-bottom `volume_background_top_rounded` LayerDrawable with a
            // fully-rounded pill wrapped inside a LayerDrawable so VolumeDialogImpl's posted
            // lambda cast `(LayerDrawable) getBackground()` succeeds cleanly with zero square seams.
            val cur = v.background
            val layer = if (cur is ExpressiveRingerLayerDrawable) {
                cur.pill.setColor(surface)
                cur.pill.cornerRadius = pillRadius
                cur
            } else {
                val pill = makeRoundedPill(surface, pillRadius)
                ExpressiveRingerLayerDrawable(pill).also { created ->
                    v.background = created
                    if (v.width > 0 && v.height > 0) {
                        created.setBounds(0, 0, v.width, v.height)
                    }
                    writeField(dialog, "mRingerAndDrawerContainerBackground", pill)
                }
            }
            if (readField(dialog, "mRingerAndDrawerContainerBackground") !== layer.pill) {
                writeField(dialog, "mRingerAndDrawerContainerBackground", layer.pill)
            }
            v.clipToOutline = false
            // Always synchronize collapsed/animated drawer bounds once view has size so
            // the top ringer pill stays a crisp 1x circle when the drawer is closed.
            if (inUpdateBgGuard.get() != true) {
                val syncClosedBounds = {
                    if (!cleanedUp && materialEnabled && inUpdateBgGuard.get() != true) {
                        inUpdateBgGuard.set(true)
                        try {
                            if (v.width > 0 && v.height > 0 && layer.bounds.isEmpty) {
                                layer.setBounds(0, 0, v.width, v.height)
                            }
                            runCatching {
                                dialog.javaClass.declaredMethods
                                    .firstOrNull { it.name == "updateBackgroundForDrawerClosedAmount" && it.parameterCount == 0 }
                                    ?.apply { isAccessible = true }
                                    ?.invoke(dialog)
                            }
                            v.invalidate()
                        } finally {
                            inUpdateBgGuard.remove()
                        }
                    }
                }
                if (v.width > 0 && v.height > 0) {
                    syncClosedBounds()
                } else {
                    v.post { syncClosedBounds() }
                }
            }
        }
        for (drawerField in listOf("mRingerDrawerMute", "mRingerDrawerVibrate", "mRingerDrawerNormal")) {
            (readField(dialog, drawerField) as? View)?.let { item ->
                enforceSquare(item, itemSizePx)
            }
        }
        (readField(dialog, "mSelectedRingerContainer") as? View)?.let { v ->
            applyRoundedPillBg(v, active, 999f)
            enforceSquare(v, itemSizePx)
        }
        (readField(dialog, "mSelectedRingerIcon") as? android.widget.ImageView)?.let { iv ->
            iv.imageTintList = ColorStateList.valueOf(onActive)
        }
        (readField(dialog, "mRingerIcon") as? ImageButton)?.let { ib ->
            ib.imageTintList = ColorStateList.valueOf(onActive)
        }
        (readField(dialog, "mRingerDrawerNewSelectionBg") as? View)?.let { v ->
            applyRoundedPillBg(v, active, 999f)
            enforceSquare(v, itemSizePx)
        }
        (readField(dialog, "mSettingsView") as? View)?.let { v ->
            applyRoundedPillBg(v, surface, 999f)
            // Reset XML's asymmetric padding (paddingTop=0, paddingBottom=6dp) to symmetric 3dp
            // and enforce a 48x48dp circle right-aligned with the 48dp slider & ringer pills.
            if (v.paddingLeft != circlePadPx || v.paddingTop != circlePadPx ||
                v.paddingRight != circlePadPx || v.paddingBottom != circlePadPx
            ) {
                v.setPadding(circlePadPx, circlePadPx, circlePadPx, circlePadPx)
            }
            val lp = v.layoutParams
            var lpChanged = false
            if (lp != null) {
                if (lp.width != pillWidthPx || lp.height != pillWidthPx) {
                    lp.width = pillWidthPx
                    lp.height = pillWidthPx
                    lpChanged = true
                }
                if (lp is ViewGroup.MarginLayoutParams && lp.topMargin != gapPx) {
                    lp.topMargin = gapPx
                    lpChanged = true
                }
                if (lp is LinearLayout.LayoutParams && lp.gravity != Gravity.END) {
                    lp.gravity = Gravity.END
                    lpChanged = true
                } else if (lp is FrameLayout.LayoutParams && lp.gravity != Gravity.END) {
                    lp.gravity = Gravity.END
                    lpChanged = true
                }
                if (lpChanged) v.layoutParams = lp
            }
        }
        (readField(dialog, "mSettingsIcon") as? ImageButton)?.let { ib ->
            ib.imageTintList = ColorStateList.valueOf(active)
            enforceSquare(ib, itemSizePx)
        }
        for (field in listOf("mODICaptionsView", "mODICaptionsTooltipView")) {
            (readField(dialog, field) as? View)?.visibility = View.GONE
        }
    }

    private fun enforceWidth(v: View, widthPx: Int) {
        val lp = v.layoutParams ?: return
        if (lp.width != widthPx) {
            lp.width = widthPx
            v.layoutParams = lp
        }
    }

    private fun enforceSquare(v: View, sizePx: Int) {
        val lp = v.layoutParams ?: return
        if (lp.width != sizePx || lp.height != sizePx) {
            lp.width = sizePx
            lp.height = sizePx
            v.layoutParams = lp
        }
    }

    private val inUpdateBgGuard = ThreadLocal<Boolean>()

    private class ExpressiveRingerLayerDrawable(
        val pill: GradientDrawable,
    ) : LayerDrawable(arrayOf(pill)) {
        override fun onBoundsChange(bounds: android.graphics.Rect) {
            // Only initialize pill bounds if empty; otherwise preserve the collapsed/animated
            // bounds managed by VolumeDialogImpl.updateBackgroundForDrawerClosedAmount().
            if (pill.bounds.isEmpty) {
                super.onBoundsChange(bounds)
            }
        }
    }

    private fun applyRoundedPillBg(v: View, color: Int, radiusPx: Float) {
        val cur = v.background as? GradientDrawable
        if (cur != null && cur.shape == GradientDrawable.RECTANGLE) {
            cur.cornerRadius = radiusPx
            cur.setColor(color)
        } else {
            v.background = makeRoundedPill(color, radiusPx)
        }
    }

    private fun makeRoundedPill(color: Int, radiusPx: Float): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(color)
        }

    private fun styleRow(row: Any) {
        val app = currentApplication() ?: return
        val density = app.resources.displayMetrics.density
        val pillWidthPx = (48f * density).roundToInt()
        val slider = readField(row, "slider") as? SeekBar ?: return
        val icon = readField(row, "sliderProgressIcon") as? Drawable
        styleSlider(slider, icon)
        (readField(row, "view") as? View)?.let { rowView ->
            rowView.background = null
            rowView.setPadding(0, 0, 0, 0)
            enforceWidth(rowView, pillWidthPx)
            if (rowView is ViewGroup && rowView.childCount > 0) {
                enforceWidth(rowView.getChildAt(0), pillWidthPx)
            }
        }
        slider.invalidate()
    }

    private fun styleSlider(slider: SeekBar, icon: Drawable?) {
        val app = currentApplication() ?: return
        val active = activeColor(app)
        val inactive = inactiveColor(app)
        val iconTint = if (isNight(app)) COLOR_SURFACE_DARK else Color.WHITE
        icon?.mutate()?.setTint(iconTint)

        val prevBounds = slider.progressDrawable?.bounds?.takeIf { !it.isEmpty }
        val range = (slider.max - slider.min).coerceAtLeast(1)
        val curLevel = (((slider.progress - slider.min).toFloat() / range) * 10000f).roundToInt().coerceIn(0, 10000)

        val existing = styledSeekBars[slider]
        val effectiveIcon = icon ?: existing?.icon
        if (existing == null || existing.icon !== effectiveIcon) {
            val drawable = ExpressiveVolumeDrawable(app.resources.displayMetrics.density, active, inactive, effectiveIcon)
            if (prevBounds != null) {
                drawable.bounds = prevBounds
            }
            drawable.level = curLevel
            styledSeekBars[slider] = drawable
            slider.progressDrawable = drawable
            // Re-apply bounds after ProgressBar.setProgressDrawable() because ProgressBar resets
            // bounds to (0, 0, w, h) instead of AbsSeekBar's vertically centered trackOffset.
            if (prevBounds != null) {
                drawable.bounds = prevBounds
            } else if (slider.width > 0 && slider.height > 0) {
                val trackH = min((app.resources.displayMetrics.density * 38f).roundToInt(), slider.height)
                val trackTop = (slider.height - trackH) / 2
                drawable.setBounds(0, trackTop, slider.width, trackTop + trackH)
            }
        } else {
            existing.setColors(active, inactive)
            if (slider.progressDrawable !== existing) {
                slider.progressDrawable = existing
            }
            if (prevBounds != null && existing.bounds.isEmpty) {
                existing.bounds = prevBounds
            }
            if (existing.level != curLevel) {
                existing.level = curLevel
            }
        }
    }

    private fun activeColor(app: Application): Int =
        androidColor(app, if (isNight(app)) "system_accent1_200" else "system_accent1_600", if (isNight(app)) 0xFFCBC3FF.toInt() else 0xFF5C60B7.toInt())

    private fun inactiveColor(app: Application): Int =
        if (isNight(app)) 0xFF2B2C36.toInt() else 0xFFE8E6EE.toInt()

    private fun surfaceColor(app: Application): Int =
        if (isNight(app)) COLOR_SURFACE_DARK else COLOR_SURFACE_LIGHT

    private fun isNight(context: Context): Boolean =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    private fun androidColor(context: Context, name: String, fallback: Int): Int {
        val id = context.resources.getIdentifier(name, "color", "android")
        if (id == 0) return fallback
        return runCatching { context.resources.getColor(id, null) }.getOrDefault(fallback)
    }

    private fun resolveSystemAccent(context: Context): Int {
        val json = runCatching {
            Settings.Secure.getString(context.contentResolver, "theme_customization_overlay_packages")
        }.getOrNull().orEmpty()
        val hex = ACCENT_REGEX.find(json)?.groupValues?.getOrNull(1)
        if (!hex.isNullOrBlank()) {
            val normalized = if (hex.length <= 6) "ff$hex" else hex.takeLast(8)
            normalized.toLongOrNull(16)?.let { return it.toInt() }
        }
        return androidColor(context, if (isNight(context)) "system_accent1_200" else "system_accent1_600", 0xFF567EA8.toInt())
    }

    private fun currentApplication(): Application? = runCatching {
        Class.forName("android.app.ActivityThread").getDeclaredMethod("currentApplication").invoke(null) as? Application
    }.getOrNull()

    private fun readField(obj: Any, name: String): Any? {
        var cls: Class<*>? = obj.javaClass
        while (cls != null && cls != Any::class.java) {
            val f = runCatching { cls.getDeclaredField(name) }.getOrNull()
            if (f != null) {
                return runCatching {
                    f.isAccessible = true
                    f.get(obj)
                }.getOrNull()
            }
            cls = cls.superclass
        }
        return null
    }

    private fun writeField(obj: Any, name: String, value: Any?) {
        var cls: Class<*>? = obj.javaClass
        while (cls != null && cls != Any::class.java) {
            val f = runCatching { cls.getDeclaredField(name) }.getOrNull()
            if (f != null) {
                runCatching {
                    f.isAccessible = true
                    f.set(obj, value)
                }
                return
            }
            cls = cls.superclass
        }
    }

    private class ExpressiveVolumeDrawable(
        private val density: Float,
        active: Int,
        inactive: Int,
        val icon: Drawable?,
    ) : Drawable() {
        private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = active }
        private val inactivePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = inactive }
        private val rect = RectF()

        fun setColors(active: Int, inactive: Int) {
            activePaint.color = active
            inactivePaint.color = inactive
            invalidateSelf()
        }

        override fun getIntrinsicHeight(): Int = (density * 38f).roundToInt().coerceAtLeast(1)

        override fun draw(canvas: Canvas) {
            val w = bounds.width().toFloat()
            val h = bounds.height().toFloat()
            if (w <= 0f || h <= 0f) return

            canvas.save()
            canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
            try {
                val pad = density * 5f
                val trackH = min(density * 38f, h)
                val top = (h - trackH) / 2f
                val bottom = top + trackH
                val endX = max(pad, w - pad)
                val progressX = pad + (endX - pad) * (level / 10000f).coerceIn(0f, 1f)

                val corner = 16f * density
                val innerCorner = 3f * density
                val halfGap = 2.5f * density
                val activeEnd = min(endX, max(pad, progressX - halfGap))
                val inactiveStart = max(pad, min(endX, progressX + halfGap))

                if (activeEnd > pad) {
                    val segW = activeEnd - pad
                    val rOut = min(corner, segW / 2f)
                    val rIn = min(innerCorner, segW / 2f)
                    drawAsymmetricRoundRect(canvas, pad, top, activeEnd, bottom, rOut, rIn, activePaint)
                }

                if (endX > inactiveStart) {
                    val segW = endX - inactiveStart
                    val rIn = min(innerCorner, segW / 2f)
                    val rOut = min(corner, segW / 2f)
                    drawAsymmetricRoundRect(canvas, inactiveStart, top, endX, bottom, rIn, rOut, inactivePaint)
                }

                if (icon != null) {
                    val iconSize = min(density * 22f, trackH)
                    val halfIcon = iconSize / 2f
                    val cx = (activeEnd - density * 11f).coerceIn(pad + halfIcon, endX - halfIcon)
                    icon.setBounds(
                        (cx - halfIcon).toInt(),
                        ((h - iconSize) / 2f).toInt(),
                        (cx + halfIcon).toInt(),
                        ((h + iconSize) / 2f).toInt(),
                    )
                    canvas.save()
                    canvas.rotate(90f, cx, h / 2f)
                    icon.draw(canvas)
                    canvas.restore()
                }
            } finally {
                canvas.restore()
            }
        }

        private val segPath = android.graphics.Path()
        private val radii = FloatArray(8)

        private fun drawAsymmetricRoundRect(
            canvas: Canvas,
            l: Float,
            t: Float,
            r: Float,
            b: Float,
            leftRadius: Float,
            rightRadius: Float,
            paint: Paint,
        ) {
            rect.set(l, t, r, b)
            radii[0] = leftRadius; radii[1] = leftRadius
            radii[2] = rightRadius; radii[3] = rightRadius
            radii[4] = rightRadius; radii[5] = rightRadius
            radii[6] = leftRadius; radii[7] = leftRadius
            segPath.reset()
            segPath.addRoundRect(rect, radii, android.graphics.Path.Direction.CW)
            canvas.drawPath(segPath, paint)
        }

        override fun onLevelChange(level: Int): Boolean {
            invalidateSelf()
            return true
        }

        override fun setAlpha(alpha: Int) {
            activePaint.alpha = alpha
            inactivePaint.alpha = alpha
            icon?.alpha = alpha
        }

        override fun setTint(tintColor: Int) = Unit

        override fun setTintList(tint: ColorStateList?) = Unit

        override fun setColorFilter(colorFilter: ColorFilter?) = Unit

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    // -------------------------------------------------------------------------
    // Per-App Volume (Vivo AudioManager API -> AOSP & Material 3 VolumeDialogImpl)
    // -------------------------------------------------------------------------
    private fun syncPerAppUi(dialog: Any, forceQuery: Boolean) {
        if (cleanedUp || !isAospActive) return
        val app = currentApplication() ?: return
        val rowsView = readField(dialog, "mDialogRowsView") as? ViewGroup ?: return

        if (perAppMode == HookPreferences.VOLUME_PER_APP_OFF) {
            removePerAppViews(dialog)
            return
        }

        val now = SystemClock.uptimeMillis()
        val apps = if (forceQuery || (now - lastActiveAppsQueryMs) > 250L) {
            queryActiveMediaApps(app).also {
                cachedActiveApps = it
                lastActiveAppsQueryMs = now
            }
        } else {
            cachedActiveApps
        }

        val showExpandBtn = perAppMode == HookPreferences.VOLUME_PER_APP_EXPAND && apps.isNotEmpty()
        updatePerAppExpandButton(dialog, app, showExpandBtn)

        val shouldShowRows = apps.isNotEmpty() && (
            perAppMode == HookPreferences.VOLUME_PER_APP_AUTO ||
                (perAppMode == HookPreferences.VOLUME_PER_APP_EXPAND && perAppExpanded)
            )
        if (!shouldShowRows) {
            removeAppRowsOnly(rowsView)
            return
        }

        // Preserve live app sliders if the active app list & style are unchanged so an
        // in-progress finger drag is never interrupted by VolumeDialogImpl.updateRowsH().
        val existingRows = ArrayList<View>(MAX_PER_APP_SLIDERS)
        val existingPkgs = ArrayList<String>(MAX_PER_APP_SLIDERS)
        for (i in 0 until rowsView.childCount) {
            val child = rowsView.getChildAt(i)
            if (child.tag == APP_ROW_TAG) {
                existingRows.add(child)
                attachedAppSeekBars[child]?.first?.let { existingPkgs.add(it) }
            }
        }
        val desiredPkgs = apps.map { it.pkgName }
        if (existingPkgs == desiredPkgs && attachedPerAppStyleMat == materialEnabled) {
            for (rowView in existingRows) {
                val (pkg, sb) = attachedAppSeekBars[rowView] ?: continue
                if (!sb.isPressed) {
                    val lvl = readAppMediaVolume(app, pkg)
                    val targetProg = lvl * 100
                    if (sb.progress != targetProg) {
                        sb.progress = targetProg
                    }
                    updateTrackProgress(sb.progressDrawable, lvl * 1000)
                }
            }
            return
        }

        // Remove stale app rows and rebuild fresh columns at index 0..n-1 (left of main slider)
        removeAppRowsOnly(rowsView)
        attachedPerAppStyleMat = materialEnabled
        val density = app.resources.displayMetrics.density
        val landscape = app.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val colWidthPx = if (materialEnabled) {
            (48f * density).roundToInt()
        } else {
            (readField(dialog, "mDialogWidth") as? Int)?.takeIf { it > 0 }
                ?: (56f * density).roundToInt()
        }
        val rowHeightPx = resolveAppRowHeightPx(rowsView, density, landscape)
        val activeCol = if (materialEnabled) activeColor(app) else resolveSystemAccent(app)
        val inactiveCol = inactiveColor(app)
        val aospPillBg = if (materialEnabled) 0 else resolveAospSurfaceColor(rowsView.context, app)

        apps.forEachIndexed { idx, info ->
            val col = buildPerAppColumnView(
                dialog = dialog,
                context = rowsView.context,
                app = app,
                info = info,
                colWidthPx = colWidthPx,
                rowHeightPx = rowHeightPx,
                activeCol = activeCol,
                inactiveCol = inactiveCol,
                aospPillBg = aospPillBg,
            )
            rowsView.addView(col, idx)
        }
        rowsView.requestLayout()
    }

    private fun resolveAppRowHeightPx(rowsView: ViewGroup, density: Float, landscape: Boolean): Int {
        for (i in 0 until rowsView.childCount) {
            val child = rowsView.getChildAt(i)
            if (child.tag != APP_ROW_TAG && child.visibility == View.VISIBLE && child.height > 0) {
                return child.height
            }
        }
        val fallbackDp = if (materialEnabled) {
            if (landscape) 240f else 260f
        } else {
            if (landscape) 216f else 248f
        }
        return (fallbackDp * density).roundToInt()
    }

    private fun buildPerAppColumnView(
        dialog: Any,
        context: Context,
        app: Application,
        info: ActiveAudioApp,
        colWidthPx: Int,
        rowHeightPx: Int,
        activeCol: Int,
        inactiveCol: Int,
        aospPillBg: Int,
    ): View {
        val density = app.resources.displayMetrics.density
        val isAosp = !materialEnabled
        val topPadPx = if (isAosp) (8f * density).roundToInt() else 0
        val bottomPadPx = if (isAosp) (6f * density).roundToInt() else 0
        val iconSlotPx = (40f * density).roundToInt()
        val trackHeightPx = (rowHeightPx - iconSlotPx - topPadPx - bottomPadPx)
            .coerceAtLeast((96f * density).roundToInt())
        val currentLevel = readAppMediaVolume(app, info.pkgName)
        if (currentLevel > 0) {
            appLastNonZeroLevel[info.pkgName] = currentLevel
        }

        val col = LinearLayout(context).apply {
            tag = APP_ROW_TAG
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            clipChildren = false
            clipToPadding = false
            if (isAosp) {
                setPadding(0, topPadPx, 0, bottomPadPx)
                applyRoundedPillBg(this, aospPillBg, colWidthPx / 2f)
            }
            layoutParams = LinearLayout.LayoutParams(colWidthPx, rowHeightPx).apply {
                if (isAosp) {
                    marginEnd = (8f * density).roundToInt()
                }
            }
        }

        val sliderHolder = FrameLayout(context).apply {
            clipChildren = false
            clipToPadding = false
            layoutParams = LinearLayout.LayoutParams(colWidthPx, trackHeightPx)
        }

        val iconView = ImageView(context).apply {
            val iconSizePx = (26f * density).roundToInt()
            layoutParams = FrameLayout.LayoutParams(iconSizePx, iconSizePx, Gravity.CENTER)
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageDrawable(loadAppIcon(app, info.pkgName))
            alpha = if (currentLevel == 0) 0.35f else 1.0f
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, view.width * 0.28f)
                }
            }
            clipToOutline = true
        }

        val trackDrawable: Drawable = if (materialEnabled) {
            ExpressiveVolumeDrawable(density, activeCol, inactiveCol, null)
        } else {
            AospAppVolumeTrackDrawable(density, activeCol, inactiveCol, currentLevel / 10f)
        }
        val initialDrawableLevel = (currentLevel * 1000).coerceIn(0, 10000)

        val seekBar = SeekBar(context).apply {
            rotation = -90f
            thumb = ColorDrawable(Color.TRANSPARENT)
            splitTrack = false
            setPadding(0, 0, 0, 0)
            minHeight = colWidthPx
            maxHeight = colWidthPx
            layoutParams = FrameLayout.LayoutParams(trackHeightPx, colWidthPx, Gravity.CENTER)
            // Assign progressDrawable BEFORE max/progress so ProgressBar never clobbers level to 0.
            progressDrawable = trackDrawable
            max = 1000
            progress = currentLevel * 100
            updateTrackProgress(trackDrawable, initialDrawableLevel)
            post { updateTrackProgress(progressDrawable, (progress * 10).coerceIn(0, 10000)) }
        }
        attachedAppSeekBars[col] = Pair(info.pkgName, seekBar)

        var lastSentLevel = currentLevel
        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                updateTrackProgress(sb?.progressDrawable, (progress * 10).coerceIn(0, 10000))
                if (!fromUser) return
                rescheduleDialogTimeout(dialog)
                val level = progressToAppLevel(progress)
                if (level != lastSentLevel) {
                    lastSentLevel = level
                    if (level > 0) appLastNonZeroLevel[info.pkgName] = level
                    writeAppMediaVolume(app, info.pkgName, level)
                    iconView.alpha = if (level == 0) 0.35f else 1.0f
                }
            }

            override fun onStartTrackingTouch(sb: SeekBar?) {
                rescheduleDialogTimeout(dialog)
            }

            override fun onStopTrackingTouch(sb: SeekBar?) {
                rescheduleDialogTimeout(dialog)
            }
        })

        sliderHolder.addView(seekBar)
        col.addView(sliderHolder)

        val iconHolder = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(colWidthPx, iconSlotPx)
            setOnClickListener {
                rescheduleDialogTimeout(dialog)
                val cur = lastSentLevel
                val next = if (cur > 0) {
                    appLastNonZeroLevel[info.pkgName] = cur
                    0
                } else {
                    (appLastNonZeroLevel[info.pkgName] ?: 6).coerceIn(1, 10)
                }
                lastSentLevel = next
                seekBar.progress = next * 100
                updateTrackProgress(seekBar.progressDrawable, (next * 1000).coerceIn(0, 10000))
                iconView.alpha = if (next == 0) 0.35f else 1.0f
                writeAppMediaVolume(app, info.pkgName, next)
            }
        }
        iconHolder.addView(iconView)
        col.addView(iconHolder)

        return col
    }

    private fun updateTrackProgress(drawable: Drawable?, level10k: Int) {
        if (drawable == null) return
        val clamped = level10k.coerceIn(0, 10000)
        if (drawable is AospAppVolumeTrackDrawable) {
            drawable.setFraction(clamped / 10000f)
        }
        drawable.level = clamped
        drawable.invalidateSelf()
    }

    private fun resolveAospSurfaceColor(viewContext: Context, app: Application): Int {
        val cached = aospCachedSurfaceColor
        if (cached != 0 && Color.alpha(cached) > 200) return cached
        val ta = runCatching {
            viewContext.obtainStyledAttributes(intArrayOf(android.R.attr.colorBackgroundFloating))
        }.getOrNull()
        if (ta != null) {
            val c = runCatching { ta.getColor(0, 0) }.getOrDefault(0)
            ta.recycle()
            if (c != 0 && Color.alpha(c) > 200) return c
        }
        return if (isNight(app)) 0xFF1F2026.toInt() else 0xFFF5F3FA.toInt()
    }

    /**
     * Rounds the flat square bottom of AOSP `mTopContainer`'s `LayerDrawable` so it mirrors
     * the smooth semicircle at the top (`mRingerAndDrawerContainer`), and aligns `mSettingsView`
     * with matching pill shape & spacing below.
     */
    private fun polishAospDialogChrome(dialog: Any) {
        if (!aospEnabled || cleanedUp) return
        val app = currentApplication() ?: return
        val density = app.resources.displayMetrics.density
        val dialogWidth = (readField(dialog, "mDialogWidth") as? Int)?.takeIf { it > 0 }
            ?: (56f * density).roundToInt()
        val bottomRadius = dialogWidth / 2f

        (readField(dialog, "mTopContainer") as? View)?.let { topContainer ->
            val bg = topContainer.background
            if (bg is LayerDrawable && bg.numberOfLayers > 0) {
                val layer0 = bg.getDrawable(0)
                if (layer0 is ColorDrawable) {
                    val color = layer0.color
                    if (Color.alpha(color) > 200) {
                        aospCachedSurfaceColor = color
                    }
                    val rounded = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        setColor(color)
                        cornerRadii = floatArrayOf(
                            0f, 0f, 0f, 0f,
                            bottomRadius, bottomRadius, bottomRadius, bottomRadius,
                        )
                    }
                    bg.setDrawable(0, rounded)
                    topContainer.invalidate()
                } else if (layer0 is GradientDrawable) {
                    layer0.cornerRadii = floatArrayOf(
                        0f, 0f, 0f, 0f,
                        bottomRadius, bottomRadius, bottomRadius, bottomRadius,
                    )
                }
            }
        }

        val surface = resolveAospSurfaceColor(
            (readField(dialog, "mDialogView") as? View)?.context ?: app,
            app,
        )
        (readField(dialog, "mSettingsView") as? View)?.let { settingsView ->
            applyRoundedPillBg(settingsView, surface, 999f)
            if (settingsView.paddingLeft != 0 || settingsView.paddingTop != 0 ||
                settingsView.paddingRight != 0 || settingsView.paddingBottom != 0
            ) {
                settingsView.setPadding(0, 0, 0, 0)
            }
            val gapPx = (8f * density).roundToInt()
            (settingsView.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                var changed = false
                if (lp.width != dialogWidth || lp.height != dialogWidth) {
                    lp.width = dialogWidth
                    lp.height = dialogWidth
                    changed = true
                }
                if (lp.topMargin != gapPx) {
                    lp.topMargin = gapPx
                    changed = true
                }
                if (lp is LinearLayout.LayoutParams && lp.gravity != Gravity.END) {
                    lp.gravity = Gravity.END
                    changed = true
                }
                if (changed) settingsView.layoutParams = lp
            }
        }
        (readField(dialog, "mSettingsIcon") as? View)?.let { icon ->
            (icon.layoutParams as? FrameLayout.LayoutParams)?.let { ilp ->
                if (ilp.gravity != Gravity.CENTER) {
                    ilp.gravity = Gravity.CENTER
                    icon.layoutParams = ilp
                }
            }
        }
    }

    private fun updatePerAppExpandButton(dialog: Any, app: Application, show: Boolean) {
        val settingsView = readField(dialog, "mSettingsView") as? View ?: return
        val rawParent = settingsView.parent as? ViewGroup
        val dialogView = readField(dialog, "mDialogView") as? ViewGroup
        val parent: ViewGroup = when {
            rawParent is LinearLayout -> rawParent
            dialogView is LinearLayout -> dialogView
            rawParent != null -> rawParent
            else -> return
        }
        var btn = parent.findViewWithTag<View>(APP_EXPAND_BTN_TAG)
        if (!show) {
            if (btn != null) parent.removeView(btn)
            return
        }

        val density = app.resources.displayMetrics.density
        val dialogWidth = (readField(dialog, "mDialogWidth") as? Int)?.takeIf { it > 0 }
            ?: (56f * density).roundToInt()
        val btnW = if (materialEnabled) (48f * density).roundToInt() else dialogWidth
        val btnH = btnW
        val topGapPx = (if (materialEnabled) 6f else 8f) * density
        val topMarginPx = topGapPx.roundToInt()
        val surface = if (materialEnabled) surfaceColor(app) else resolveAospSurfaceColor(parent.context, app)
        val iconTint = if (materialEnabled) activeColor(app) else resolveSystemAccent(app)

        if (btn == null) {
            val chevronDrawable = ExpandChevronDrawable(density, iconTint, perAppExpanded)
            val created = ImageView(parent.context).apply {
                tag = APP_EXPAND_BTN_TAG
                scaleType = ImageView.ScaleType.CENTER
                setImageDrawable(chevronDrawable)
                setOnClickListener {
                    perAppExpanded = !perAppExpanded
                    rescheduleDialogTimeout(dialog)
                    syncPerAppUi(dialog, forceQuery = false)
                }
            }
            val insertIdx = if (parent === rawParent) {
                parent.indexOfChild(settingsView).coerceAtLeast(0)
            } else {
                parent.childCount
            }
            val lp: ViewGroup.LayoutParams = if (parent is LinearLayout) {
                LinearLayout.LayoutParams(btnW, btnH).apply {
                    topMargin = topMarginPx
                    gravity = Gravity.END
                }
            } else {
                FrameLayout.LayoutParams(btnW, btnH, Gravity.END or Gravity.BOTTOM).apply {
                    bottomMargin = btnH + topMarginPx
                }
            }
            parent.addView(created, insertIdx, lp)
            btn = created
        } else {
            val iv = btn as? ImageView
            val existing = iv?.drawable as? ExpandChevronDrawable
            if (existing != null) {
                existing.update(iconTint, perAppExpanded)
            } else {
                iv?.setImageDrawable(ExpandChevronDrawable(density, iconTint, perAppExpanded))
            }
            (btn.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                if (lp.width != btnW || lp.height != btnH || lp.topMargin != topMarginPx || lp.bottomMargin != 0) {
                    lp.width = btnW
                    lp.height = btnH
                    lp.topMargin = topMarginPx
                    lp.bottomMargin = 0
                    btn.layoutParams = lp
                }
            }
        }

        applyRoundedPillBg(btn, surface, 999f)
        btn.visibility = View.VISIBLE
        btn.invalidate()
    }

    private fun removeAppRowsOnly(rowsView: ViewGroup) {
        for (i in rowsView.childCount - 1 downTo 0) {
            val child = rowsView.getChildAt(i)
            if (child.tag == APP_ROW_TAG) {
                attachedAppSeekBars.remove(child)
                rowsView.removeViewAt(i)
            }
        }
    }

    private fun removePerAppViews(dialog: Any) {
        (readField(dialog, "mDialogRowsView") as? ViewGroup)?.let { removeAppRowsOnly(it) }
        val settingsView = readField(dialog, "mSettingsView") as? View
        (settingsView?.parent as? ViewGroup)?.let { p ->
            p.findViewWithTag<View>(APP_EXPAND_BTN_TAG)?.let { p.removeView(it) }
        }
        (readField(dialog, "mDialogView") as? ViewGroup)?.let { dv ->
            dv.findViewWithTag<View>(APP_EXPAND_BTN_TAG)?.let { dv.removeView(it) }
        }
        attachedPerAppStyleMat = null
    }

    private fun rescheduleDialogTimeout(dialog: Any) {
        runCatching {
            dialog.javaClass.declaredMethods
                .firstOrNull { it.name == "rescheduleTimeoutH" && it.parameterCount == 0 }
                ?.apply { isAccessible = true }
                ?.invoke(dialog)
        }
    }

    private fun queryActiveMediaApps(app: Application): List<ActiveAudioApp> {
        val am = app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return emptyList()
        val raw = runCatching { am.getParameters(PARAM_GET_PLAYBACK_UIDS) }.getOrNull().orEmpty()
        if (raw.isBlank()) return emptyList()
        val parts = raw.split(':')
        val uidStr = if (parts.size > 1) parts.last() else raw
        if (uidStr.isBlank()) return emptyList()

        val blacklist = loadAudioBlacklist(am)
        val pm = app.packageManager
        val seenPkgs = LinkedHashSet<String>()
        val result = ArrayList<ActiveAudioApp>(MAX_PER_APP_SLIDERS)
        for (token in uidStr.split(';')) {
            val uid = token.trim().toIntOrNull() ?: continue
            if (uid <= 0) continue
            val rawPkg = runCatching { pm.getPackagesForUid(uid)?.firstOrNull() }.getOrNull() ?: continue
            val pkg = filterAppPkgName(rawPkg)
            if (pkg.isBlank() || pkg in blacklist || pkg in INTERNAL_IGNORED_PKGS) continue
            if (seenPkgs.add(pkg)) {
                result.add(ActiveAudioApp(uid, pkg))
                if (result.size >= MAX_PER_APP_SLIDERS) break
            }
        }
        return result
    }

    private fun loadAudioBlacklist(am: AudioManager): Set<String> {
        audioBlacklistCache?.let { return it }
        val raw = runCatching { am.getParameters(PARAM_GET_BLACKLIST) }.getOrNull().orEmpty()
        val set = raw.split(';').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        audioBlacklistCache = set
        return set
    }

    private fun filterAppPkgName(pkg: String): String =
        if (pkg == "com.vivo.gallery.sharedId") "com.vivo.gallery" else pkg

    private fun readAppMediaVolume(app: Application, pkgName: String): Int {
        val am = app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return 10
        return runCatching {
            val m = getAppMediaVolMethod ?: AudioManager::class.java
                .getDeclaredMethod("getAppMediaVolume", String::class.java)
                .also {
                    it.isAccessible = true
                    getAppMediaVolMethod = it
                }
            ((m.invoke(am, filterAppPkgName(pkgName)) as? Int) ?: 10).coerceIn(0, 10)
        }.getOrDefault(10)
    }

    private fun writeAppMediaVolume(app: Application, pkgName: String, level: Int) {
        val am = app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val clamped = level.coerceIn(0, 10)
        runCatching {
            am.setParameters("appMediaVol_${filterAppPkgName(pkgName)}=$clamped")
        }
    }

    private fun progressToAppLevel(progress: Int): Int = when {
        progress <= 0 -> 0
        progress >= 1000 -> 10
        else -> (((progress / 1000f) * 9f).toInt() + 1).coerceIn(1, 9)
    }

    private fun loadAppIcon(app: Application, pkgName: String): Drawable? {
        synchronized(appIconCache) {
            appIconCache[pkgName]?.let { return it }
        }
        val loaded = runCatching { app.packageManager.getApplicationIcon(pkgName) }.getOrNull() ?: return null
        synchronized(appIconCache) {
            if (appIconCache.size >= 24) {
                val firstKey = appIconCache.keys.firstOrNull()
                if (firstKey != null) appIconCache.remove(firstKey)
            }
            appIconCache[pkgName] = loaded
        }
        return loaded
    }

    private class AospAppVolumeTrackDrawable(
        private val density: Float,
        active: Int,
        inactive: Int,
        initialFraction: Float,
    ) : Drawable() {
        private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = active }
        private val inactivePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = inactive }
        private val rect = RectF()
        private var fraction: Float = initialFraction.coerceIn(0f, 1f)

        fun setFraction(frac: Float) {
            fraction = frac.coerceIn(0f, 1f)
            invalidateSelf()
        }

        override fun getIntrinsicHeight(): Int = (density * 36f).roundToInt().coerceAtLeast(1)

        override fun draw(canvas: Canvas) {
            val w = bounds.width().toFloat()
            val h = bounds.height().toFloat()
            if (w <= 0f || h <= 0f) return
            canvas.save()
            canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
            try {
                val pad = density * 5f
                val trackH = min(density * 36f, h)
                val top = (h - trackH) / 2f
                val bottom = top + trackH
                val radius = trackH / 2f
                val endX = max(pad, w - pad)
                rect.set(pad, top, endX, bottom)
                canvas.drawRoundRect(rect, radius, radius, inactivePaint)

                val activeW = (endX - pad) * fraction
                if (activeW > 1f) {
                    val activeEnd = max(pad + trackH * 0.55f, pad + activeW).coerceAtMost(endX)
                    rect.set(pad, top, activeEnd, bottom)
                    canvas.drawRoundRect(rect, radius, radius, activePaint)
                }
            } finally {
                canvas.restore()
            }
        }

        override fun onLevelChange(level: Int): Boolean {
            invalidateSelf()
            return true
        }

        override fun setAlpha(alpha: Int) {
            activePaint.alpha = alpha
            inactivePaint.alpha = alpha
        }

        override fun setTint(tintColor: Int) = Unit

        override fun setTintList(tint: ColorStateList?) = Unit

        override fun setColorFilter(colorFilter: ColorFilter?) = Unit

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    private class ExpandChevronDrawable(
        private val density: Float,
        color: Int,
        private var expanded: Boolean,
    ) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = 2.2f * density
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val path = android.graphics.Path()

        fun update(color: Int, expanded: Boolean) {
            paint.color = color
            this.expanded = expanded
            invalidateSelf()
        }

        override fun getIntrinsicWidth(): Int = (24f * density).roundToInt()
        override fun getIntrinsicHeight(): Int = (24f * density).roundToInt()

        override fun draw(canvas: Canvas) {
            val cx = bounds.exactCenterX()
            val cy = bounds.exactCenterY()
            val halfW = 3.5f * density
            val halfH = 6.5f * density
            path.reset()
            if (expanded) {
                // › collapse right
                path.moveTo(cx - halfW, cy - halfH)
                path.lineTo(cx + halfW, cy)
                path.lineTo(cx - halfW, cy + halfH)
            } else {
                // ‹ expand left
                path.moveTo(cx + halfW, cy - halfH)
                path.lineTo(cx - halfW, cy)
                path.lineTo(cx + halfW, cy + halfH)
            }
            canvas.drawPath(path, paint)
        }

        override fun setAlpha(alpha: Int) {
            paint.alpha = alpha
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            paint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    companion object {
        private const val TAG = "OriginHooks/VolumeStyle"
        private const val VOLUME_COMPONENT_CLASS = "com.android.systemui.volume.VolumeDialogComponent"
        private const val VOLUME_DIALOG_IMPL_CLASS = "com.android.systemui.volume.VolumeDialogImpl"
        private const val APP_ROW_TAG = "originhooks_per_app_vol_row"
        private const val APP_EXPAND_BTN_TAG = "originhooks_per_app_expand_btn"
        private const val MAX_PER_APP_SLIDERS = 4
        private const val PARAM_GET_PLAYBACK_UIDS = "audiofeature:getPlaybackUidLists:streamtype=3;"
        private const val PARAM_GET_BLACKLIST = "audiofeature:getFeatureList,tag:vivo_audio_media_vol_app_blacklist"
        private val INTERNAL_IGNORED_PKGS = setOf("android", "com.android.systemui", "com.android.shell")
        private const val COLOR_SURFACE_DARK = 0xFF111217.toInt()
        private const val COLOR_SURFACE_LIGHT = 0xFFFCF9FF.toInt()
        private const val STATE_COMP = "vol_comp"
        private const val STATE_LAZY = "vol_lazy"
        private const val STATE_AOSP = "vol_aosp"
        private const val STATE_VIVO = "vol_vivo"
        private val ACCENT_REGEX = Regex("\\\"android\\.theme\\.customization\\.accent_color\\\"\\s*:\\s*\\\"([0-9a-fA-F]+)\\\"")
    }
}
