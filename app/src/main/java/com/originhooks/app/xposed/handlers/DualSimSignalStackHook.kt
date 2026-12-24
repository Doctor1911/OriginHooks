package com.originhooks.app.xposed.handlers

import android.content.Context
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.content.res.Resources
import android.graphics.BlendMode
import android.graphics.BlendModeColorFilter
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.util.Log
import android.util.SparseArray
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.Locale
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Dual-SIM Stacked Signal Bars in the Status Bar & Keyguard Status Bar.
 *
 * Combines 2 active SIM mobile signal icons into a single native-style stacked icon
 * (top 4 ascending bars = SIM 1, bottom 4 horizontal bars = SIM 2) with a crisp vector
 * network type badge (5G/5G+/5GA/4G+/4G/LTE/3G...) that auto-hides cleanly when Atom Island
 * expands.
 *
 * Verified across OriginOS 5, OriginOS 6, and OriginOS 7 (handles all VivoMobileSignal.setLevel
 * overloads dynamically: 2-arg on OS 6, 4-arg on OS 5, 3-arg on OS 7).
 */
class DualSimSignalStackHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_DUAL_SIM_SIGNAL_STACK)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val mainThread = Looper.getMainLooper().thread

    @Volatile private var enabled = false
    @Volatile private var hideType = false
    @Volatile private var typeScale = TYPE_SCALE_DEFAULT

    private var clsSic: Class<*>? = null
    private var clsModernView: Class<*>? = null
    private var clsMobileView: Class<*>? = null
    private var clsStatusIconDisplayable: Class<*>? = null
    private var clsStatusBarIconView: Class<*>? = null

    private var fIsTopStatusBar: Field? = null
    private var fIsKeyguardStatusBar: Field? = null
    private var fIgnoredSlots: Field? = null
    private var fIconSpacing: Field? = null
    private var fAtomIslandWidth: Field? = null
    private var fAvoidTranslationX: Field? = null
    private var fIslandSafetyMargin: Field? = null
    private var fBatteryWidth: Field? = null
    private var fTriggerId: Field? = null
    private var fStatusIslandPolicy: Field? = null
    private var fCenterCutoutWidth: Field? = null
    private var fStateVisibleState: Field? = null
    private var fStateIslandAnim: Field? = null
    private var fSubId: Field? = null
    private var fDisplayLevel: Field? = null
    private var fTargetLevel: Field? = null
    private var fIsVirtual: Field? = null
    private var fDrawableId: Field? = null
    private var fImageViewResource: Field? = null

    private var mShouldShowByPolicy: Method? = null
    private var mGetViewState: Method? = null
    private var mDispGetSlot: Method? = null
    private var mDispIsIconVisible: Method? = null
    private var mDispIsIconBlocked: Method? = null
    private var mGetStaticIconWidth: Method? = null
    private var mGetSlot: Method? = null
    private var mIsIconVisible: Method? = null
    private var mIsIconBlocked: Method? = null
    private var mGetSubId: Method? = null
    private var primarySetLevelMethod: Method? = null

    private var idsResolved = false
    private var idMobileSignal = 0
    private var idMobileType = 0
    private var idMobileHd = 0
    private var idMobileRoaming = 0
    private var idMobileRoamingSpace = 0
    private var idInoutContainer = 0
    private var idMobileIn = 0
    private var idMobileOut = 0
    private var idStatusBarViewStateTag = 0

    private var baseTm: TelephonyManager? = null
    private var cachedSubTm: TelephonyManager? = null
    private var cachedSubTmId = Int.MIN_VALUE
    private var connMgr: ConnectivityManager? = null
    private var defaultNetwork: Network? = null
    private var netCallback: ConnectivityManager.NetworkCallback? = null
    private var netMonitorTried = false
    private var netMonitorRegistered = false
    @Volatile private var cellularDefaultNet = false

    private var bypassVisibleCheck = false
    private var inInternalSetLevel = false
    private var inInternalAuxUpdate = false
    private var inInternalVisUpdate = false
    private var inSqueezeRetry = false
    @Volatile private var hasBlockedInout = false
    @Volatile private var hasTrackedAux = false
    @Volatile private var hasTrackedTypeVis = false

    private val containers = WeakHashMap<ViewGroup, ContainerState>()
    private val hiddenSecondary = Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap<View, Boolean>()))
    private val signalRecords = WeakHashMap<View, SignalRecord>()
    private val trackedAuxViews = WeakHashMap<ImageView, WeakReference<ViewGroup>>()
    private val typeResIds = WeakHashMap<ImageView, Int>()
    private val typeLabelCache = SparseArray<String>()
    private val blockedInoutViews = WeakHashMap<View, InoutRecord>()
    private val trackedTypeViews = WeakHashMap<View, TypeViewBinding>()

    private class SignalRecord {
        var level: Int = 0
        var isVirtual: Boolean = false
        var recorded: Boolean = false
    }

    private class InoutRecord(var origVisibility: Int)

    private class TypeViewBinding(
        container: ViewGroup,
        val state: ContainerState,
        val isPrimary: Boolean,
    ) {
        val containerRef = WeakReference(container)
    }

    private class ContainerState {
        var active = false
        var layoutSaved = false
        var syncPending = false
        var relayoutPending = false
        var lastAllowType = false
        var squeezeHideType = false
        var squeezeFallbackMinAvailW = 0f
        var lastAvailW = Float.NaN
        var typeDrawableReplaced = false
        var roamingMirrored = false

        var primaryView: View? = null
        var secondaryView: View? = null
        var primarySignal: ImageView? = null
        var secondarySignal: ImageView? = null
        var signalRow: View? = null
        var primaryType: ImageView? = null
        var secondaryType: ImageView? = null
        var primaryHd: ImageView? = null
        var primaryRoaming: ImageView? = null
        var secondaryRoaming: ImageView? = null
        var primaryRoamingSpace: View? = null
        var secondaryRoamingSpace: View? = null
        var primaryInoutContainer: View? = null
        var primaryMobileIn: View? = null
        var primaryMobileOut: View? = null
        var secondaryInoutContainer: View? = null
        var secondaryMobileIn: View? = null
        var secondaryMobileOut: View? = null

        var stackedDrawable: StackedSignalDrawable? = null
        var networkTypeDrawable: NetworkTypeDrawable? = null
        var origSignalDrawable: Drawable? = null
        var origPrimaryTypeDrawable: Drawable? = null
        var origPrimaryTypeResId = 0
        var origPrimaryTypeVis = View.GONE
        var origPrimaryRoamingDrawable: Drawable? = null
        var origPrimaryRoamingVis = View.GONE
        var origPrimaryRoamingSpaceVis = View.GONE
        var mirroredTypeSource: Drawable? = null
        var mirroredTypeClone: Drawable? = null
        var mirroredRoamingSource: Drawable? = null
        var mirroredRoamingClone: Drawable? = null

        var origSignalRowGravity = -1
        var origSignalRowMarginStart = 0
        var origTypeWidth = ViewGroup.LayoutParams.WRAP_CONTENT
        var origTypeHeight = ViewGroup.LayoutParams.WRAP_CONTENT
        var origTypeGravity = -1
        var origTypeMarginStart = 0
        var origTypeScaleType: ImageView.ScaleType? = null
        var origHdGravity = -1
        var origHdMarginStart = 0
    }

    private fun loadPrefs() {
        val p = prefsProvider()
        enabled = runCatching { p?.getBoolean(enabledKey, false) == true }.getOrDefault(false)
        hideType = runCatching {
            p?.getBoolean(HookPreferences.KEY_SIGNAL_STACK_HIDE_TYPE, false) == true
        }.getOrDefault(false)
        typeScale = runCatching {
            (p?.getInt(HookPreferences.KEY_SIGNAL_STACK_TYPE_SCALE, TYPE_SCALE_DEFAULT) ?: TYPE_SCALE_DEFAULT)
                .coerceIn(TYPE_SCALE_MIN, TYPE_SCALE_MAX)
        }.getOrDefault(TYPE_SCALE_DEFAULT)
    }

    fun onPrefsChanged(key: String?) {
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_SIGNAL_STACK_HIDE_TYPE ||
            key == HookPreferences.KEY_SIGNAL_STACK_TYPE_SCALE
        ) {
            mainHandler.post {
                loadPrefs()
                refreshAll()
            }
        }
    }

    fun cleanupForHotReload() {
        mainHandler.removeCallbacksAndMessages(null)
        runCatching {
            val cb = netCallback
            if (cb != null && netMonitorRegistered) {
                connMgr?.unregisterNetworkCallback(cb)
            }
        }
        netMonitorRegistered = false
        netCallback = null
        enabled = false
        if (Thread.currentThread() === mainThread) {
            refreshAll()
        } else {
            mainHandler.post { refreshAll() }
        }
    }

    fun install(classLoader: ClassLoader) {
        runCatching {
            loadPrefs()
            val sicCls = classLoader.loadClass(CLS_SIC)
            val modernCls = classLoader.loadClass(CLS_MODERN_VIEW)
            val mobileCls = classLoader.loadClass(CLS_MOBILE_VIEW)
            val signalCls = classLoader.loadClass(CLS_VIVO_SIGNAL)
            clsSic = sicCls
            clsModernView = modernCls
            clsMobileView = mobileCls

            fIsTopStatusBar = findField(sicCls, "mIsTopStatusBar")
            fIsKeyguardStatusBar = findField(sicCls, "mIsKeyguardStatusBar")
            fIgnoredSlots = findField(sicCls, "mIgnoredSlots")
            if (fIgnoredSlots == null || (fIsTopStatusBar == null && fIsKeyguardStatusBar == null)) {
                error("StatusIconContainer required fields missing")
            }

            fIconSpacing = findField(sicCls, "mIconSpacing")
            fAtomIslandWidth = findField(sicCls, "mAtomIslandWidth")
            fAvoidTranslationX = findField(sicCls, "mAvoidTranslationX")
            fIslandSafetyMargin = findField(sicCls, "mIslandSafetyMargin")
            fBatteryWidth = findField(sicCls, "mBatteryWidth")
            fTriggerId = findField(sicCls, "mTriggerId")
            fStatusIslandPolicy = findField(sicCls, "mStatusIslandPolicy")?.also { f ->
                fCenterCutoutWidth = findField(f.type, "mCenterCutoutWidth")
            }
            mShouldShowByPolicy = findMethod(sicCls, "shouldShowByPolicy", String::class.java)
            mGetViewState = findMethod(sicCls, "getViewStateFromChild", View::class.java)

            runCatching {
                val stateCls = classLoader.loadClass("$CLS_SIC\$StatusIconState")
                fStateVisibleState = findField(stateCls, "visibleState")
                fStateIslandAnim = findField(stateCls, "islandAnimationStatus")
            }
            runCatching {
                val dispCls = classLoader.loadClass(CLS_ICON_DISPLAYABLE)
                clsStatusIconDisplayable = dispCls
                mDispGetSlot = dispCls.getMethod("getSlot")
                mDispIsIconVisible = dispCls.getMethod("isIconVisible")
                mDispIsIconBlocked = runCatching { dispCls.getMethod("isIconBlocked") }.getOrNull()
            }
            runCatching {
                val iconViewCls = classLoader.loadClass(CLS_ICON_VIEW)
                clsStatusBarIconView = iconViewCls
                mGetStaticIconWidth = findMethod(iconViewCls, "getStaticIconWidth")
            }

            mGetSlot = findMethod(modernCls, "getSlot")
            mIsIconVisible = findMethod(modernCls, "isIconVisible")
            mIsIconBlocked = findMethod(modernCls, "isIconBlocked")
            val isVisibleMethod = mIsIconVisible ?: error("ModernStatusBarView.isIconVisible missing")
            if (mGetSlot == null) error("ModernStatusBarView.getSlot missing")

            mGetSubId = findMethod(mobileCls, "getSubId")
            fSubId = findField(mobileCls, "subId")
            fDisplayLevel = findField(signalCls, "mDisplayLevel")
            fTargetLevel = findField(signalCls, "mTargetLevel")
            fIsVirtual = findField(signalCls, "mIsVirtual")
            fDrawableId = runCatching { findField(classLoader.loadClass(CLS_ANIM_IV), "mDrawableId") }.getOrNull()
                ?: findField(signalCls, "mDrawableId")
            fImageViewResource = findField(ImageView::class.java, "mResource")

            // Hook StatusIconContainer.onMeasure
            val mOnMeasure = sicCls.getDeclaredMethod(
                "onMeasure",
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
            ).apply { isAccessible = true }
            module.hook(mOnMeasure)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain -> handleOnMeasure(chain) }

            // Hook StatusIconContainer.calculateIconTranslations
            findMethod(sicCls, "calculateIconTranslations")?.let { mCalc ->
                module.hook(mCalc)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain -> handleCalculateTranslations(chain) }
            }

            // Hook ModernStatusBarView.isIconVisible
            module.hook(isVisibleMethod)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val target = chain.thisObject
                    if (!bypassVisibleCheck && target is View && hiddenSecondary.contains(target)) {
                        false
                    } else {
                        chain.proceed()
                    }
                }

            // Hook ALL VivoMobileSignal.setLevel overloads dynamically (OS 5: 4-arg, OS 6: 2-arg, OS 7: 3-arg)
            val setLevelMethods = signalCls.declaredMethods.filter { m ->
                m.name == "setLevel" &&
                    m.parameterCount >= 2 &&
                    m.parameterTypes[0] == Int::class.javaPrimitiveType
            }
            if (setLevelMethods.isEmpty()) {
                error("VivoMobileSignal.setLevel not found")
            }
            // Pick the canonical overload with the most parameters (or 2-arg on OS 6) for restoreNativeSignal
            primarySetLevelMethod = setLevelMethods.maxByOrNull { it.parameterCount }?.apply { isAccessible = true }
            for (m in setLevelMethods) {
                m.isAccessible = true
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain -> handleSetLevel(chain, m) }
            }

            // Hook ImageView.setImageResource (track network type drawable resource IDs)
            runCatching {
                val mSetRes = ImageView::class.java.getDeclaredMethod("setImageResource", Int::class.javaPrimitiveType)
                    .apply { isAccessible = true }
                module.hook(mSetRes)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain -> handleSetImageResource(chain) }
            }

            // Hook View.setVisibility (hide inout arrows & control network type visibility)
            runCatching {
                val mSetVis = View::class.java.getDeclaredMethod("setVisibility", Int::class.javaPrimitiveType)
                    .apply { isAccessible = true }
                module.hook(mSetVis)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain -> handleSetVisibility(chain) }
            }

            module.log(
                Log.INFO,
                TAG,
                "DualSimSignalStackHook installed (enabled=$enabled, setLevelOverloads=${setLevelMethods.size})",
            )
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "DualSimSignalStackHook install failed: ${err.message}")
        }
    }

    private fun handleOnMeasure(chain: XposedInterface.Chain): Any? {
        val vg = chain.thisObject as? ViewGroup
        val isTarget = vg != null && isTargetContainer(vg)
        if (isTarget) {
            runCatching {
                val widthSpec = chain.getArg(0) as? Int ?: 0
                syncContainer(vg!!, resolveMeasureContainerWidth(widthSpec))
            }
        }
        val res = chain.proceed()
        if (isTarget) {
            runCatching {
                val state = containers[vg]
                if (state != null && state.active && isMobileIgnored(vg!!)) {
                    restoreContainer(vg, state, "ignored-post-measure")
                    scheduleSync(vg)
                }
            }
        }
        return res
    }

    private fun handleCalculateTranslations(chain: XposedInterface.Chain): Any? {
        val vg = chain.thisObject as? ViewGroup ?: return chain.proceed()
        val isTarget = isTargetContainer(vg)
        val isTop = isTarget && isTopBar(vg)
        var state: ContainerState? = null
        var prevIslandAnim = 0
        var trackSqueeze = false

        if (isTarget && !inSqueezeRetry) {
            runCatching {
                val changed = syncContainer(vg, vg.width)
                state = containers[vg]
                if (changed && state != null && state!!.active) {
                    state!!.primaryView?.let { remeasureAndRelayoutPrimary(vg, it) }
                }
            }
            if (state == null) state = containers[vg]
            val st = state
            if (isTop && st != null && st.active && !st.squeezeHideType &&
                st.primaryView != null && st.primaryType?.visibility == View.VISIBLE
            ) {
                val vs = getViewState(vg, st.primaryView)
                if (vs != null) {
                    prevIslandAnim = readFieldInt(vs, fStateIslandAnim, 0)
                    trackSqueeze = true
                }
            }
        }

        var res = chain.proceed()

        if (trackSqueeze && !inSqueezeRetry && state != null) {
            runCatching {
                val st = state!!
                val vs = getViewState(vg, st.primaryView)
                if (vs != null && isPrimaryHiddenBySystem(vs)) {
                    st.squeezeHideType = true
                    st.lastAllowType = false
                    if (!st.lastAvailW.isNaN()) {
                        st.squeezeFallbackMinAvailW = max(st.squeezeFallbackMinAvailW, st.lastAvailW)
                    }
                    hidePrimaryTypeForSqueeze(vg, st)
                    st.primaryView?.let { remeasureAndRelayoutPrimary(vg, it) }
                    runCatching { fStateIslandAnim?.setInt(vs, prevIslandAnim) }
                    inSqueezeRetry = true
                    try {
                        res = chain.proceed()
                        scheduleRelayout(vg)
                    } finally {
                        inSqueezeRetry = false
                    }
                }
            }
        }
        return res
    }

    private fun handleSetLevel(chain: XposedInterface.Chain, method: Method): Any? {
        val res = chain.proceed()
        if (inInternalSetLevel) return res
        val iv = chain.thisObject as? ImageView ?: return res
        runCatching {
            val level = chain.getArg(0) as? Int ?: 0
            val pCount = method.parameterCount
            val forTheme = when (pCount) {
                2 -> chain.getArg(1) == true
                3 -> chain.getArg(1) == true
                4 -> chain.getArg(3) == true
                else -> false
            }
            val isVirtual = pCount == 3 && chain.getArg(2) == true
            onSignalLevelChanged(iv, level, forTheme, isVirtual)
        }
        return res
    }

    private fun handleSetImageResource(chain: XposedInterface.Chain): Any? {
        val res = chain.proceed()
        if (inInternalAuxUpdate || Thread.currentThread() !== mainThread) return res
        val iv = chain.thisObject as? ImageView ?: return res
        val resId = chain.getArg(0) as? Int ?: 0

        if (idMobileType != 0 && iv.id == idMobileType) {
            if (resId != 0) typeResIds[iv] = resId else typeResIds.remove(iv)
        }
        if (hasTrackedTypeVis) {
            val binding = trackedTypeViews[iv]
            if (binding != null && binding.state.active) {
                if (resId != 0) typeResIds[iv] = resId else typeResIds.remove(iv)
                if (binding.isPrimary) {
                    binding.state.origPrimaryTypeResId = resId
                    binding.state.origPrimaryTypeDrawable = iv.drawable
                    binding.state.typeDrawableReplaced = false
                }
            }
        }
        if (hasTrackedAux) {
            trackedAuxViews[iv]?.get()?.let { scheduleSync(it) }
        }
        return res
    }

    private fun handleSetVisibility(chain: XposedInterface.Chain): Any? {
        if ((!hasBlockedInout && !hasTrackedTypeVis) || inInternalVisUpdate || inInternalAuxUpdate ||
            Thread.currentThread() !== mainThread
        ) {
            return chain.proceed()
        }
        val view = chain.thisObject as? View ?: return chain.proceed()
        val vis = chain.getArg(0) as? Int ?: View.GONE

        if (hasBlockedInout) {
            val rec = blockedInoutViews[view]
            if (rec != null) {
                rec.origVisibility = vis
                if (vis == View.GONE) return chain.proceed()
                if (view.visibility == View.GONE) return null
                return chain.proceed(arrayOf<Any>(View.GONE))
            }
        }
        if (hasTrackedTypeVis) {
            val binding = trackedTypeViews[view]
            if (binding != null && binding.state.active) {
                val vg = binding.containerRef.get()
                if (!binding.isPrimary) {
                    val res = chain.proceed()
                    vg?.let { scheduleSync(it) }
                    return res
                }
                binding.state.origPrimaryTypeVis = vis
                if (!binding.state.lastAllowType && vis != View.GONE) {
                    if (view.visibility == View.GONE) return null
                    return chain.proceed(arrayOf<Any>(View.GONE))
                }
                val res = chain.proceed()
                vg?.let { scheduleSync(it) }
                return res
            }
        }
        return chain.proceed()
    }

    private fun onSignalLevelChanged(iv: ImageView, level: Int, forTheme: Boolean, isVirtual: Boolean) {
        val rec = signalRecords.getOrPut(iv) { SignalRecord() }
        if (!forTheme || !rec.recorded) {
            rec.level = level
            rec.isVirtual = isVirtual
            rec.recorded = true
        }
        val vg = findOwningContainer(iv) ?: return
        if (!isTargetContainer(vg)) return
        val state = containers[vg]
        if (state == null || !state.active) {
            if (enabled) scheduleSync(vg)
        } else if (iv === state.primarySignal || iv === state.secondarySignal) {
            applyStackedDrawable(state, readSignalLevel(state.primarySignal), readSignalLevel(state.secondarySignal))
        }
    }

    private fun syncContainer(vg: ViewGroup, containerWidth: Int = vg.width): Boolean {
        val state = containers.getOrPut(vg) { ContainerState() }
        resolveIdsIfNeeded(vg)
        ensureNetMonitor(vg.context)

        if (!enabled) return restoreContainer(vg, state, "disabled")
        if (isMobileIgnored(vg)) return restoreContainer(vg, state, "ignored")

        val mobileCls = clsMobileView ?: return false
        var first: View? = null
        var second: View? = null
        var count = 0
        for (i in 0 until vg.childCount) {
            val child = vg.getChildAt(i)
            if (mobileCls.isInstance(child) && SLOT_MOBILE == getSlot(child) &&
                origIconVisible(child) && !isIconBlocked(child)
            ) {
                count++
                if (count == 1) first = child
                else if (count == 2) second = child
                else break
            }
        }

        if (count != 2 || first == null || second == null) {
            return restoreContainer(vg, state, "count=$count")
        }

        var primary = first
        var secondary = second
        if (shouldSwapOrder(primary, secondary)) {
            primary = second
            secondary = first
        }

        var changed = false
        if (state.active && (state.primaryView !== primary || state.secondaryView !== secondary)) {
            changed = restoreContainer(vg, state, "views-changed")
        }
        if (state.active) {
            if (hiddenSecondary.add(secondary)) changed = true
        } else {
            if (!bindViews(vg, state, primary, secondary)) return changed
            state.active = true
            hiddenSecondary.add(secondary)
            changed = true
        }
        applyStackedDrawable(state, readSignalLevel(state.primarySignal), readSignalLevel(state.secondarySignal))
        if (syncAuxViews(vg, state, containerWidth)) changed = true
        return changed
    }

    private fun bindViews(vg: ViewGroup, state: ContainerState, primary: View, secondary: View): Boolean {
        val pSig = findImageView(primary, idMobileSignal) ?: return false
        val sSig = findImageView(secondary, idMobileSignal) ?: return false
        val sigRow = pSig.parent as? View ?: return false

        state.primaryView = primary
        state.secondaryView = secondary
        state.primarySignal = pSig
        state.secondarySignal = sSig
        state.signalRow = sigRow
        state.primaryType = findImageView(primary, idMobileType)
        state.secondaryType = findImageView(secondary, idMobileType)
        state.primaryHd = findImageView(primary, idMobileHd)
        state.primaryRoaming = findImageView(primary, idMobileRoaming)
        state.secondaryRoaming = findImageView(secondary, idMobileRoaming)
        state.primaryRoamingSpace = if (idMobileRoamingSpace != 0) primary.findViewById(idMobileRoamingSpace) else null
        state.secondaryRoamingSpace = if (idMobileRoamingSpace != 0) secondary.findViewById(idMobileRoamingSpace) else null
        state.primaryInoutContainer = if (idInoutContainer != 0) primary.findViewById(idInoutContainer) else null
        state.primaryMobileIn = if (idMobileIn != 0) primary.findViewById(idMobileIn) else null
        state.primaryMobileOut = if (idMobileOut != 0) primary.findViewById(idMobileOut) else null
        state.secondaryInoutContainer = if (idInoutContainer != 0) secondary.findViewById(idInoutContainer) else null
        state.secondaryMobileIn = if (idMobileIn != 0) secondary.findViewById(idMobileIn) else null
        state.secondaryMobileOut = if (idMobileOut != 0) secondary.findViewById(idMobileOut) else null

        state.origSignalDrawable = pSig.drawable
        val rowLp = sigRow.layoutParams
        state.origSignalRowMarginStart = (rowLp as? ViewGroup.MarginLayoutParams)?.marginStart ?: 0
        state.origSignalRowGravity = (rowLp as? FrameLayout.LayoutParams)?.gravity ?: -1

        state.primaryType?.let { pt ->
            val lp = pt.layoutParams
            state.origTypeWidth = lp?.width ?: ViewGroup.LayoutParams.WRAP_CONTENT
            state.origTypeHeight = lp?.height ?: ViewGroup.LayoutParams.WRAP_CONTENT
            state.origTypeGravity = (lp as? FrameLayout.LayoutParams)?.gravity ?: -1
            state.origTypeMarginStart = (lp as? ViewGroup.MarginLayoutParams)?.marginStart ?: 0
            state.origTypeScaleType = pt.scaleType
            state.origPrimaryTypeVis = pt.visibility
            state.origPrimaryTypeResId = readTypeResId(pt)
            val drw = pt.drawable
            state.origPrimaryTypeDrawable = if (drw is NetworkTypeDrawable) null else drw
            state.typeDrawableReplaced = false
        }
        state.primaryHd?.let { hd ->
            val lp = hd.layoutParams
            state.origHdGravity = (lp as? FrameLayout.LayoutParams)?.gravity ?: -1
            state.origHdMarginStart = (lp as? ViewGroup.MarginLayoutParams)?.marginStart ?: 0
        }
        state.layoutSaved = true

        registerAuxView(state.primaryType, vg)
        registerAuxView(state.secondaryType, vg)
        registerAuxView(state.primaryRoaming, vg)
        registerAuxView(state.secondaryRoaming, vg)

        state.primaryType?.let {
            trackedTypeViews[it] = TypeViewBinding(vg, state, isPrimary = true)
            hasTrackedTypeVis = true
        }
        state.secondaryType?.let {
            trackedTypeViews[it] = TypeViewBinding(vg, state, isPrimary = false)
            hasTrackedTypeVis = true
        }

        hideAndBlockInout(state.primaryInoutContainer)
        hideAndBlockInout(state.primaryMobileIn)
        hideAndBlockInout(state.primaryMobileOut)
        hideAndBlockInout(state.secondaryInoutContainer)
        hideAndBlockInout(state.secondaryMobileIn)
        hideAndBlockInout(state.secondaryMobileOut)
        return true
    }

    private fun applyStackedDrawable(state: ContainerState, l1: Int, l2: Int) {
        val iv = state.primarySignal ?: return
        val density = iv.resources.displayMetrics.density
        val drw = state.stackedDrawable?.also { it.updateDensity(density) }
            ?: StackedSignalDrawable(density).also { state.stackedDrawable = it }
        val levelChanged = drw.setLevels(l1, l2)
        if (iv.drawable === drw) {
            if (levelChanged) iv.invalidate()
        } else {
            resetAnimatedDrawableId(iv)
            iv.setImageDrawable(drw)
            iv.imageTintList?.let { drw.setTintList(it) }
        }
    }

    private fun syncAuxViews(vg: ViewGroup, state: ContainerState, containerWidth: Int): Boolean {
        val res = vg.resources
        val density = res.displayMetrics.density
        var changed = hideAndBlockInout(state.primaryInoutContainer) or
            hideAndBlockInout(state.primaryMobileIn) or
            hideAndBlockInout(state.primaryMobileOut) or
            hideAndBlockInout(state.secondaryInoutContainer) or
            hideAndBlockInout(state.secondaryMobileIn) or
            hideAndBlockInout(state.secondaryMobileOut) or
            applyFrameGravityAndMarginStart(state.signalRow, Gravity.START or Gravity.CENTER_VERTICAL, 0)

        // Mirror secondary roaming icon onto primary if primary is not roaming
        val pRoam = state.primaryRoaming
        val sRoam = state.secondaryRoaming
        if (pRoam != null) {
            if (state.roamingMirrored && pRoam.drawable !== state.mirroredRoamingClone) {
                state.roamingMirrored = false
                state.mirroredRoamingSource = null
                state.mirroredRoamingClone = null
                state.origPrimaryRoamingDrawable = null
            }
            val primaryRoamHidden = if (state.roamingMirrored) state.origPrimaryRoamingVis != View.VISIBLE else pRoam.visibility != View.VISIBLE
            val secondaryRoamVisible = sRoam != null && sRoam.visibility == View.VISIBLE
            if (primaryRoamHidden && secondaryRoamVisible) {
                val srcDrw = sRoam!!.drawable
                if (!state.roamingMirrored) {
                    state.origPrimaryRoamingVis = pRoam.visibility
                    state.origPrimaryRoamingDrawable = pRoam.drawable
                    state.origPrimaryRoamingSpaceVis = state.primaryRoamingSpace?.visibility ?: View.GONE
                    state.roamingMirrored = true
                }
                if (srcDrw != null && (state.mirroredRoamingSource !== srcDrw || state.mirroredRoamingClone == null)) {
                    state.mirroredRoamingSource = srcDrw
                    state.mirroredRoamingClone = cloneDrawable(srcDrw, res)
                }
                inInternalAuxUpdate = true
                try {
                    state.mirroredRoamingClone?.let { clone ->
                        if (pRoam.drawable !== clone) {
                            pRoam.setImageDrawable(clone)
                            changed = true
                        }
                    }
                    if (pRoam.visibility != View.VISIBLE) {
                        pRoam.visibility = View.VISIBLE
                        changed = true
                    }
                    state.primaryRoamingSpace?.let { prs ->
                        val want = state.secondaryRoamingSpace?.visibility ?: View.VISIBLE
                        if (prs.visibility != want) {
                            prs.visibility = want
                            changed = true
                        }
                    }
                } finally {
                    inInternalAuxUpdate = false
                }
            } else if (state.roamingMirrored) {
                changed = changed or restoreMirroredRoaming(state)
            }
        }

        val stackedW = state.stackedDrawable?.intrinsicWidth ?: (14.8f * density).roundToInt()
        val stackedH = state.stackedDrawable?.intrinsicHeight ?: (12.0f * density).roundToInt()
        var contentEndPx = stackedW
        var showingType = false

        val pType = state.primaryType
        val sType = state.secondaryType
        if (pType != null) {
            val curDrw = pType.drawable
            if (state.typeDrawableReplaced && curDrw !== state.networkTypeDrawable && curDrw !== state.mirroredTypeClone) {
                state.origPrimaryTypeDrawable = if (curDrw is NetworkTypeDrawable) null else curDrw
                state.origPrimaryTypeResId = readTypeResId(pType)
                state.typeDrawableReplaced = false
            } else if (!state.typeDrawableReplaced) {
                if (curDrw != null && curDrw !is NetworkTypeDrawable) state.origPrimaryTypeDrawable = curDrw
                val rid = readTypeResId(pType)
                if (rid != 0) state.origPrimaryTypeResId = rid
            }

            val sub1 = getSubId(state.primaryView)
            val sub2 = getSubId(state.secondaryView)
            val dataSub = safeDefaultDataSubId()

            if (hideType || !isCellularDataActive(vg, dataSub)) {
                state.squeezeHideType = false
                state.squeezeFallbackMinAvailW = 0f
                state.lastAvailW = Float.NaN
                state.lastAllowType = false
                if (pType.visibility != View.GONE) {
                    inInternalAuxUpdate = true
                    try {
                        pType.visibility = View.GONE
                        changed = true
                    } finally {
                        inInternalAuxUpdate = false
                    }
                }
            } else {
                val pResId = state.origPrimaryTypeResId
                val pOrigDrw = state.origPrimaryTypeDrawable
                val primaryHas = state.origPrimaryTypeVis == View.VISIBLE && (pResId != 0 || pOrigDrw != null)
                val sResId = readTypeResId(sType)
                val sDrw = sType?.drawable
                val secondaryHas = sType != null && sType.visibility == View.VISIBLE && (sResId != 0 || sDrw != null)

                if (primaryHas || secondaryHas) {
                    val useSecondary = if (dataSub >= 0 && sub2 == dataSub && sub1 != dataSub) {
                        secondaryHas
                    } else {
                        !primaryHas && secondaryHas
                    }
                    val chosenResId = if (useSecondary) sResId else pResId
                    val label = resolveNetworkLabel(res, chosenResId)
                    val typeStart = stackedW + (TYPE_GAP_DP * density).roundToInt()

                    var badgeW: Int
                    var badgeH: Int
                    var netDrw: NetworkTypeDrawable? = null
                    var netStyleChanged = false
                    if (label != null) {
                        val nd = state.networkTypeDrawable?.also { it.updateDensity(density) }
                            ?: NetworkTypeDrawable(density).also { state.networkTypeDrawable = it }
                        netStyleChanged = nd.setLabel(label) or nd.setStyle(typeScale)
                        badgeW = nd.intrinsicWidth
                        badgeH = stackedH
                        netDrw = nd
                    } else {
                        val fallbackDrw = if (useSecondary) sDrw else pOrigDrw ?: curDrw
                        badgeH = max(1, (11.0f * density).roundToInt())
                        val iw = fallbackDrw?.intrinsicWidth ?: 0
                        val ih = fallbackDrw?.intrinsicHeight ?: 0
                        badgeW = if (iw > 0 && ih > 0) max(1, ((badgeH * iw).toFloat() / ih).roundToInt())
                        else (14.0f * density).roundToInt()
                    }

                    if (isTopBar(vg)) {
                        updateSqueezeState(vg, state, containerWidth, stackedW, typeStart, badgeW, density)
                    } else {
                        state.squeezeHideType = false
                        state.squeezeFallbackMinAvailW = 0f
                        state.lastAvailW = Float.NaN
                    }
                    state.lastAllowType = !state.squeezeHideType

                    if (!state.squeezeHideType) {
                        if (netDrw != null) {
                            inInternalAuxUpdate = true
                            try {
                                if (pType.drawable !== netDrw) {
                                    pType.setImageDrawable(netDrw)
                                    pType.imageTintList?.let { netDrw.setTintList(it) }
                                    pType.colorFilter?.let { netDrw.colorFilter = it }
                                    changed = true
                                } else if (netStyleChanged) {
                                    pType.invalidate()
                                }
                                if (pType.visibility != View.VISIBLE) {
                                    pType.visibility = View.VISIBLE
                                    changed = true
                                }
                            } finally {
                                inInternalAuxUpdate = false
                            }
                            state.typeDrawableReplaced = true
                            if (pType.scaleType != ImageView.ScaleType.FIT_XY) {
                                pType.scaleType = ImageView.ScaleType.FIT_XY
                                changed = true
                            }
                            contentEndPx = typeStart + badgeW
                            changed = changed or applyTypeLayout(
                                pType,
                                badgeW,
                                badgeH,
                                Gravity.START or Gravity.CENTER_VERTICAL,
                                typeStart,
                            )
                            showingType = true
                        } else if (useSecondary && sDrw != null) {
                            if (state.mirroredTypeSource !== sDrw || state.mirroredTypeClone == null) {
                                state.mirroredTypeSource = sDrw
                                state.mirroredTypeClone = cloneDrawable(sDrw, res)
                            }
                            inInternalAuxUpdate = true
                            try {
                                state.mirroredTypeClone?.let { clone ->
                                    if (pType.drawable !== clone) {
                                        pType.setImageDrawable(clone)
                                        changed = true
                                    }
                                }
                                if (pType.drawable != null && pType.visibility != View.VISIBLE) {
                                    pType.visibility = View.VISIBLE
                                    changed = true
                                }
                            } finally {
                                inInternalAuxUpdate = false
                            }
                            state.typeDrawableReplaced = true
                            if (pType.visibility == View.VISIBLE && pType.drawable != null) {
                                if (pType.scaleType != ImageView.ScaleType.FIT_XY) {
                                    pType.scaleType = ImageView.ScaleType.FIT_XY
                                    changed = true
                                }
                                contentEndPx = typeStart + badgeW
                                changed = changed or applyTypeLayout(
                                    pType,
                                    badgeW,
                                    badgeH,
                                    Gravity.START or Gravity.CENTER_VERTICAL,
                                    typeStart,
                                )
                                showingType = true
                            }
                        } else {
                            if (state.typeDrawableReplaced) {
                                inInternalAuxUpdate = true
                                try {
                                    if (state.origPrimaryTypeResId != 0) {
                                        pType.setImageResource(state.origPrimaryTypeResId)
                                    } else if (state.origPrimaryTypeDrawable != null) {
                                        pType.setImageDrawable(state.origPrimaryTypeDrawable)
                                    }
                                    state.typeDrawableReplaced = false
                                    changed = true
                                } finally {
                                    inInternalAuxUpdate = false
                                }
                            }
                            if (pType.drawable != null && pType.visibility != View.VISIBLE) {
                                inInternalAuxUpdate = true
                                try {
                                    pType.visibility = View.VISIBLE
                                    changed = true
                                } finally {
                                    inInternalAuxUpdate = false
                                }
                            }
                            if (pType.visibility == View.VISIBLE && pType.drawable != null) {
                                contentEndPx = typeStart + badgeW
                                changed = changed or applyTypeLayout(
                                    pType,
                                    badgeW,
                                    badgeH,
                                    Gravity.START or Gravity.CENTER_VERTICAL,
                                    typeStart,
                                )
                                showingType = true
                            }
                        }
                    } else if (pType.visibility != View.GONE) {
                        inInternalAuxUpdate = true
                        try {
                            pType.visibility = View.GONE
                            changed = true
                        } finally {
                            inInternalAuxUpdate = false
                        }
                    }
                } else {
                    state.squeezeHideType = false
                    state.squeezeFallbackMinAvailW = 0f
                    state.lastAvailW = Float.NaN
                    state.lastAllowType = false
                    if (pType.visibility != View.GONE) {
                        inInternalAuxUpdate = true
                        try {
                            pType.visibility = View.GONE
                            changed = true
                        } finally {
                            inInternalAuxUpdate = false
                        }
                    }
                }
            }
        }

        val hd = state.primaryHd
        if (hd != null && hd.visibility == View.VISIBLE) {
            val hdMargin = contentEndPx + ((if (showingType) 1.5f else 1.0f) * density).roundToInt()
            changed = changed or applyFrameGravityAndMarginStart(hd, Gravity.START or Gravity.CENTER_VERTICAL, hdMargin)
        }
        return changed
    }

    private fun updateSqueezeState(
        vg: ViewGroup,
        state: ContainerState,
        containerWidth: Int,
        stackedW: Int,
        typeStart: Int,
        badgeW: Int,
        density: Float,
    ) {
        val pv = state.primaryView ?: return
        if (containerWidth <= 0) return

        val hdW = measureVisibleViewWidth(state.primaryHd)
        val hdWithType = if (hdW > 0) hdW + (1.5f * density).roundToInt() else 0
        val hdNoType = if (hdW > 0) hdW + density.roundToInt() else 0
        val fullInner = typeStart + badgeW + hdWithType
        val compactInner = stackedW + hdNoType
        val extraForType = max(0, fullInner - compactInner)
        val roamW = max(measureVisibleViewWidth(state.primaryRoaming), measureVisibleViewWidth(state.primaryRoamingSpace))
        val padH = pv.paddingStart + pv.paddingEnd
        var compactTotal = compactInner + roamW + padH
        var fullTotal = fullInner + roamW + padH

        val measured = pv.measuredWidth.takeIf { it > 0 } ?: pv.width
        if (measured > 0) {
            val pt = state.primaryType
            if (pt == null || pt.visibility != View.VISIBLE) {
                compactTotal = max(compactTotal, measured)
                fullTotal = max(fullTotal, compactTotal + extraForType)
            } else {
                val curBadgeW = pt.layoutParams?.width?.takeIf { it > 0 } ?: badgeW
                fullTotal = max(fullTotal, (measured - curBadgeW) + badgeW)
                compactTotal = max(compactTotal, fullTotal - extraForType)
            }
        }

        val needFull = fullTotal + padH
        var rightEdge = (containerWidth - vg.paddingEnd).toFloat()
        val spacing = readFieldInt(vg, fIconSpacing, 0)
        for (i in (vg.childCount - 1) downTo 0) {
            val child = vg.getChildAt(i)
            if (child === pv) break
            if (child !== state.secondaryView && isSiblingCountedBySic(vg, child)) {
                rightEdge -= (readChildSicWidth(child) + spacing)
            }
        }
        var leftEdge = max(0f, vg.paddingStart.toFloat())
        val islandW = readFieldFloat(vg, fAtomIslandWidth, 0f)
        val islandActive = islandW > 0.5f
        if (islandActive) {
            val cutoutW = readCenterCutoutWidth(vg)
            val avoidX = readFieldFloat(vg, fAvoidTranslationX, 0f)
            val margin = readFieldFloat(vg, fIslandSafetyMargin, 0f)
            val trigger = readFieldString(vg, fTriggerId)
            val battW = if (trigger == "battery_charging" || trigger == "battery_low") {
                readFieldFloat(vg, fBatteryWidth, 0f)
            } else 0f
            val islandEnd = ((islandW - cutoutW) / 2f - battW) + margin + avoidX
            if (islandEnd > leftEdge) leftEdge = islandEnd
        } else {
            state.squeezeFallbackMinAvailW = 0f
        }

        val avail = rightEdge - leftEdge
        state.lastAvailW = avail
        if (state.squeezeHideType) {
            val hyst = if (islandActive) density * SQUEEZE_RECOVER_HYST_DP else 1f
            if (avail >= max(needFull.toFloat(), state.squeezeFallbackMinAvailW) + hyst) {
                state.squeezeHideType = false
                state.squeezeFallbackMinAvailW = 0f
            }
        } else if (avail < needFull + 1f) {
            state.squeezeHideType = true
        }
    }

    private fun restoreContainer(vg: ViewGroup, state: ContainerState, reason: String): Boolean {
        if (!state.active) {
            state.squeezeHideType = false
            state.squeezeFallbackMinAvailW = 0f
            state.lastAvailW = Float.NaN
            val sec = state.secondaryView
            if (sec != null && hiddenSecondary.remove(sec)) {
                state.secondaryView = null
                return true
            }
            return false
        }
        var changed = state.secondaryView?.let { hiddenSecondary.remove(it) } ?: false
        state.primaryType?.let { trackedTypeViews.remove(it) }
        state.secondaryType?.let { trackedTypeViews.remove(it) }
        hasTrackedTypeVis = trackedTypeViews.isNotEmpty()

        changed = changed or
            restoreInoutView(state.primaryInoutContainer) or
            restoreInoutView(state.primaryMobileIn) or
            restoreInoutView(state.primaryMobileOut) or
            restoreInoutView(state.secondaryInoutContainer) or
            restoreInoutView(state.secondaryMobileIn) or
            restoreInoutView(state.secondaryMobileOut)
        hasBlockedInout = blockedInoutViews.isNotEmpty()

        changed = changed or restorePrimaryType(state) or restoreMirroredRoaming(state)

        if (state.layoutSaved) {
            state.signalRow?.let {
                changed = changed or applyFrameGravityAndMarginStart(it, state.origSignalRowGravity, state.origSignalRowMarginStart)
            }
            state.primaryType?.let { pt ->
                state.origTypeScaleType?.let { origScale ->
                    if (pt.scaleType != origScale) {
                        pt.scaleType = origScale
                        changed = true
                    }
                }
                changed = changed or applyTypeLayout(
                    pt,
                    state.origTypeWidth,
                    state.origTypeHeight,
                    state.origTypeGravity,
                    state.origTypeMarginStart,
                )
            }
            state.primaryHd?.let {
                changed = changed or applyFrameGravityAndMarginStart(it, state.origHdGravity, state.origHdMarginStart)
            }
        }

        state.primarySignal?.let {
            restoreNativeSignal(it, state.origSignalDrawable)
            changed = true
        }

        state.active = false
        state.layoutSaved = false
        state.lastAllowType = false
        state.squeezeHideType = false
        state.squeezeFallbackMinAvailW = 0f
        state.lastAvailW = Float.NaN
        state.typeDrawableReplaced = false
        state.origPrimaryTypeResId = 0
        state.origPrimaryTypeDrawable = null
        state.mirroredTypeSource = null
        state.mirroredTypeClone = null
        state.primaryView = null
        state.secondaryView = null
        state.primarySignal = null
        state.secondarySignal = null
        state.signalRow = null
        state.primaryType = null
        state.secondaryType = null
        state.primaryHd = null
        state.primaryRoaming = null
        state.secondaryRoaming = null
        state.primaryRoamingSpace = null
        state.secondaryRoamingSpace = null
        state.primaryInoutContainer = null
        state.primaryMobileIn = null
        state.primaryMobileOut = null
        state.secondaryInoutContainer = null
        state.secondaryMobileIn = null
        state.secondaryMobileOut = null
        state.origSignalDrawable = null
        state.origTypeScaleType = null
        return changed
    }

    private fun restoreNativeSignal(iv: ImageView, origDrawable: Drawable?) {
        val m = primarySetLevelMethod
        val rec = signalRecords[iv]
        val level = if (rec != null && rec.recorded) rec.level
        else readFieldInt(iv, fDisplayLevel, readFieldInt(iv, fTargetLevel, 0))
        val isVirt = if (rec != null && rec.recorded) rec.isVirtual else readFieldBool(iv, fIsVirtual)

        val invoked = if (m != null) {
            runCatching {
                resetAnimatedDrawableId(iv)
                inInternalSetLevel = true
                try {
                    when (m.parameterCount) {
                        2 -> m.invoke(iv, level, false)
                        3 -> {
                            if (m.parameterTypes[2] == Int::class.javaPrimitiveType) {
                                m.invoke(iv, level, false, -1)
                            } else {
                                m.invoke(iv, level, false, isVirt)
                            }
                        }
                        4 -> m.invoke(iv, level, false, -1, false)
                        else -> return@runCatching false
                    }
                    true
                } finally {
                    inInternalSetLevel = false
                }
            }.getOrDefault(false)
        } else false

        if (!invoked && origDrawable != null && origDrawable !is StackedSignalDrawable) {
            runCatching {
                resetAnimatedDrawableId(iv)
                iv.setImageDrawable(origDrawable)
            }
        }
    }

    private fun restorePrimaryType(state: ContainerState): Boolean {
        val pt = state.primaryType ?: return false
        var changed = false
        inInternalAuxUpdate = true
        try {
            if (state.typeDrawableReplaced) {
                if (state.origPrimaryTypeResId != 0) {
                    pt.setImageResource(state.origPrimaryTypeResId)
                } else {
                    val drw = state.origPrimaryTypeDrawable
                    pt.setImageDrawable(if (drw is NetworkTypeDrawable) null else drw)
                }
                changed = true
            }
            if (pt.visibility != state.origPrimaryTypeVis &&
                !(state.origPrimaryTypeVis == View.VISIBLE && pt.drawable == null)
            ) {
                pt.visibility = state.origPrimaryTypeVis
                changed = true
            }
        } finally {
            inInternalAuxUpdate = false
        }
        state.typeDrawableReplaced = false
        state.mirroredTypeSource = null
        state.mirroredTypeClone = null
        state.origPrimaryTypeDrawable = null
        return changed
    }

    private fun restoreMirroredRoaming(state: ContainerState): Boolean {
        if (!state.roamingMirrored) return false
        var changed = false
        val pRoam = state.primaryRoaming
        if (pRoam != null) {
            val clone = state.mirroredRoamingClone
            val stillOurs = clone == null || pRoam.drawable === clone
            if (stillOurs) {
                inInternalAuxUpdate = true
                try {
                    if (clone != null) pRoam.setImageDrawable(state.origPrimaryRoamingDrawable)
                    if (pRoam.visibility != state.origPrimaryRoamingVis) {
                        pRoam.visibility = state.origPrimaryRoamingVis
                    }
                    state.primaryRoamingSpace?.let { prs ->
                        if (prs.visibility != state.origPrimaryRoamingSpaceVis) {
                            prs.visibility = state.origPrimaryRoamingSpaceVis
                        }
                    }
                    changed = true
                } finally {
                    inInternalAuxUpdate = false
                }
            }
        }
        state.roamingMirrored = false
        state.mirroredRoamingSource = null
        state.mirroredRoamingClone = null
        state.origPrimaryRoamingDrawable = null
        return changed
    }

    private fun hideAndBlockInout(view: View?): Boolean {
        if (view == null) return false
        if (!blockedInoutViews.containsKey(view)) {
            blockedInoutViews[view] = InoutRecord(view.visibility)
            hasBlockedInout = true
        }
        if (view.visibility == View.GONE) return false
        inInternalVisUpdate = true
        try {
            view.visibility = View.GONE
            return true
        } finally {
            inInternalVisUpdate = false
        }
    }

    private fun restoreInoutView(view: View?): Boolean {
        if (view == null) return false
        val rec = blockedInoutViews.remove(view) ?: return false
        if (view.visibility == rec.origVisibility) return false
        inInternalVisUpdate = true
        try {
            view.visibility = rec.origVisibility
            return true
        } finally {
            inInternalVisUpdate = false
        }
    }

    private fun hidePrimaryTypeForSqueeze(vg: ViewGroup, state: ContainerState) {
        val pt = state.primaryType
        if (pt != null && pt.visibility != View.GONE) {
            inInternalAuxUpdate = true
            try {
                pt.visibility = View.GONE
            } finally {
                inInternalAuxUpdate = false
            }
        }
        val hd = state.primaryHd
        if (hd != null && hd.visibility == View.VISIBLE) {
            val d = vg.resources.displayMetrics.density
            val sw = state.stackedDrawable?.intrinsicWidth ?: (14.8f * d).roundToInt()
            applyFrameGravityAndMarginStart(hd, Gravity.START or Gravity.CENTER_VERTICAL, sw + d.roundToInt())
        }
    }

    private fun refreshAll() {
        val snapshot = containers.keys.toList()
        for (vg in snapshot) {
            runCatching {
                syncContainer(vg)
                vg.requestLayout()
                vg.invalidate()
            }
        }
    }

    private fun scheduleSync(vg: ViewGroup) {
        val state = containers[vg] ?: return
        if (state.syncPending) return
        state.syncPending = true
        mainHandler.post {
            state.syncPending = false
            if (vg.isAttachedToWindow) {
                runCatching {
                    if (syncContainer(vg)) vg.requestLayout()
                    vg.invalidate()
                }
            }
        }
    }

    private fun scheduleRelayout(vg: ViewGroup) {
        val state = containers[vg] ?: return
        if (state.relayoutPending) return
        state.relayoutPending = true
        mainHandler.post {
            state.relayoutPending = false
            if (vg.isAttachedToWindow) vg.requestLayout()
        }
    }

    private fun ensureNetMonitor(ctx: Context?) {
        if (netMonitorTried || ctx == null) return
        netMonitorTried = true
        val appCtx = ctx.applicationContext ?: ctx
        baseTm = runCatching { appCtx.getSystemService(TelephonyManager::class.java) }.getOrNull()
        runCatching {
            val cm = appCtx.getSystemService(ConnectivityManager::class.java) ?: return
            connMgr = cm
            val active = cm.activeNetwork
            defaultNetwork = active
            cellularDefaultNet = isCellularOnlyCaps(active?.let { cm.getNetworkCapabilities(it) })
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    defaultNetwork = network
                    val caps = runCatching { cm.getNetworkCapabilities(network) }.getOrNull()
                    onNetCapsUpdated(caps)
                }
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    defaultNetwork = network
                    onNetCapsUpdated(caps)
                }
                override fun onLost(network: Network) {
                    if (network == defaultNetwork) {
                        defaultNetwork = null
                        onNetCapsUpdated(null)
                    }
                }
                override fun onUnavailable() {
                    defaultNetwork = null
                    onNetCapsUpdated(null)
                }
            }
            netCallback = cb
            cm.registerDefaultNetworkCallback(cb, mainHandler)
            netMonitorRegistered = true
        }
    }

    private fun onNetCapsUpdated(caps: NetworkCapabilities?) {
        val cell = isCellularOnlyCaps(caps)
        if (cell != cellularDefaultNet) {
            cellularDefaultNet = cell
            if (enabled) refreshAll()
        }
    }

    private fun isCellularDataActive(vg: ViewGroup, dataSubId: Int): Boolean {
        val isCell = if (netMonitorRegistered) {
            cellularDefaultNet
        } else {
            runCatching {
                val cm = connMgr
                val active = cm?.activeNetwork
                isCellularOnlyCaps(active?.let { cm.getNetworkCapabilities(it) })
            }.getOrDefault(false)
        }
        return isCell && !hasVisibleWifiSlot(vg) && isMobileDataSettingEnabled(vg.context, dataSubId)
    }

    private fun isCellularOnlyCaps(caps: NetworkCapabilities?): Boolean =
        caps != null &&
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) &&
            !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)

    private fun hasVisibleWifiSlot(vg: ViewGroup): Boolean {
        val modernCls = clsModernView ?: return false
        for (i in 0 until vg.childCount) {
            val child = vg.getChildAt(i)
            if (modernCls.isInstance(child) && SLOT_WIFI == getSlot(child) &&
                origIconVisible(child) && !isIconBlocked(child)
            ) return true
        }
        return false
    }

    private fun isMobileDataSettingEnabled(ctx: Context?, subId: Int): Boolean {
        val tm = baseTm
        if (tm != null) {
            val subTm = if (subId >= 0) {
                runCatching {
                    if (cachedSubTm == null || cachedSubTmId != subId) {
                        cachedSubTm = tm.createForSubscriptionId(subId)
                        cachedSubTmId = subId
                    }
                    cachedSubTm
                }.getOrNull() ?: tm
            } else tm
            return runCatching { subTm.isDataEnabled }.getOrDefault(true)
        }
        if (ctx == null) return true
        return runCatching {
            val cr = ctx.contentResolver
            if (subId >= 0) {
                val v = Settings.Global.getInt(cr, "mobile_data$subId", -1)
                if (v >= 0) return@runCatching v != 0
            }
            Settings.Global.getInt(cr, "mobile_data", 1) != 0
        }.getOrDefault(true)
    }

    private fun resolveIdsIfNeeded(view: View) {
        if (idsResolved) return
        val res = view.resources
        idMobileSignal = res.getIdentifier("mobile_signal", "id", PKG_SYSUI)
        idMobileType = res.getIdentifier("mobile_type", "id", PKG_SYSUI)
        idMobileHd = res.getIdentifier("vivo_mobile_hd", "id", PKG_SYSUI)
        idMobileRoaming = res.getIdentifier("mobile_roaming", "id", PKG_SYSUI)
        idMobileRoamingSpace = res.getIdentifier("mobile_roaming_space", "id", PKG_SYSUI)
        idInoutContainer = res.getIdentifier("inout_container", "id", PKG_SYSUI)
        idMobileIn = res.getIdentifier("mobile_in", "id", PKG_SYSUI)
        idMobileOut = res.getIdentifier("mobile_out", "id", PKG_SYSUI)
        idStatusBarViewStateTag = res.getIdentifier("status_bar_view_state_tag", "id", PKG_SYSUI)
        idsResolved = idMobileSignal != 0
    }

    private fun registerAuxView(iv: ImageView?, vg: ViewGroup) {
        if (iv == null) return
        if (trackedAuxViews[iv]?.get() !== vg) {
            trackedAuxViews[iv] = WeakReference(vg)
            hasTrackedAux = true
        }
    }

    private fun findOwningContainer(view: View): ViewGroup? {
        val sicCls = clsSic ?: return null
        var p = view.parent
        var depth = 0
        while (p != null && depth < 8) {
            if (sicCls.isInstance(p) && p is ViewGroup) return p
            p = p.parent
            depth++
        }
        return null
    }

    private fun isTargetContainer(vg: ViewGroup): Boolean = isTopBar(vg) || isKeyguardBar(vg)
    private fun isTopBar(vg: ViewGroup): Boolean = readFieldBool(vg, fIsTopStatusBar)
    private fun isKeyguardBar(vg: ViewGroup): Boolean = readFieldBool(vg, fIsKeyguardStatusBar)

    private fun isMobileIgnored(vg: ViewGroup): Boolean = isSlotIgnored(vg, SLOT_MOBILE)
    private fun isSlotIgnored(vg: ViewGroup, slot: String): Boolean {
        val col = runCatching { fIgnoredSlots?.get(vg) as? Collection<*> }.getOrNull()
        return col?.contains(slot) == true
    }

    private fun getSlot(view: View): String? =
        runCatching { mGetSlot?.invoke(view) as? String }.getOrNull()

    private fun origIconVisible(view: View): Boolean {
        val prev = bypassVisibleCheck
        bypassVisibleCheck = true
        return try {
            mIsIconVisible?.invoke(view) == true
        } catch (_: Throwable) {
            false
        } finally {
            bypassVisibleCheck = prev
        }
    }

    private fun isIconBlocked(view: View): Boolean =
        runCatching { mIsIconBlocked?.invoke(view) == true }.getOrDefault(false)

    private fun getSubId(view: View?): Int {
        if (view == null) return -1
        runCatching { (mGetSubId?.invoke(view) as? Int)?.let { return it } }
        return readFieldInt(view, fSubId, -1)
    }

    private fun shouldSwapOrder(v1: View, v2: View): Boolean {
        val sub1 = getSubId(v1)
        val sub2 = getSubId(v2)
        val slot1 = safeSlotIndex(sub1)
        val slot2 = safeSlotIndex(sub2)
        return if (slot1 >= 0 && slot2 >= 0 && slot1 != slot2) {
            slot1 > slot2
        } else {
            sub1 >= 0 && sub2 >= 0 && sub1 > sub2
        }
    }

    private fun getViewState(vg: ViewGroup, child: View?): Any? {
        if (child == null) return null
        if (idStatusBarViewStateTag != 0) {
            child.getTag(idStatusBarViewStateTag)?.let { return it }
        }
        val m = mGetViewState ?: return null
        return runCatching {
            if (Modifier.isStatic(m.modifiers)) m.invoke(null, child) else m.invoke(vg, child)
        }.getOrNull()
    }

    private fun isPrimaryHiddenBySystem(vs: Any): Boolean =
        readFieldInt(vs, fStateVisibleState, 0) != 0 || readFieldInt(vs, fStateIslandAnim, 0) == ISLAND_ANIM_DISAPPEAR

    private fun isSiblingCountedBySic(vg: ViewGroup, child: View?): Boolean {
        if (child == null) return false
        val dispCls = clsStatusIconDisplayable
        if (dispCls != null && !dispCls.isInstance(child)) return false
        val visible = if (mDispIsIconVisible != null) {
            runCatching { mDispIsIconVisible!!.invoke(child) == true }.getOrDefault(false)
        } else child.visibility == View.VISIBLE
        if (!visible) return false
        if (mDispIsIconBlocked != null && runCatching { mDispIsIconBlocked!!.invoke(child) == true }.getOrDefault(false)) {
            return false
        }
        val slot = runCatching { mDispGetSlot?.invoke(child) as? String }.getOrNull()
        if (slot != null) {
            if (isSlotIgnored(vg, slot)) return false
            if (mShouldShowByPolicy != null &&
                runCatching { mShouldShowByPolicy!!.invoke(vg, slot) == true }.getOrDefault(true).not()
            ) return false
        }
        return true
    }

    private fun readChildSicWidth(child: View): Int {
        var w = -1
        if (clsStatusBarIconView?.isInstance(child) == true && mGetStaticIconWidth != null) {
            w = runCatching { (mGetStaticIconWidth!!.invoke(child) as? Number)?.toInt() ?: -1 }.getOrDefault(-1)
        }
        if (w < 0) w = child.width.takeIf { it > 0 } ?: child.measuredWidth
        return max(0, w) + child.paddingStart + child.paddingEnd
    }

    private fun readCenterCutoutWidth(vg: ViewGroup): Int {
        val policy = runCatching { fStatusIslandPolicy?.get(vg) }.getOrNull() ?: return 0
        return readFieldInt(policy, fCenterCutoutWidth, 0)
    }

    private fun readSignalLevel(iv: ImageView?): Int {
        if (iv == null) return 0
        val rec = signalRecords[iv]
        if (rec != null && rec.recorded) return rec.level
        val disp = readFieldInt(iv, fDisplayLevel, Int.MIN_VALUE)
        return if (disp != Int.MIN_VALUE) disp else readFieldInt(iv, fTargetLevel, 0)
    }

    private fun readTypeResId(iv: ImageView?): Int {
        if (iv == null) return 0
        typeResIds[iv]?.let { return it }
        val r = readFieldInt(iv, fImageViewResource, 0)
        if (r != 0) typeResIds[iv] = r
        return r
    }

    private fun resetAnimatedDrawableId(iv: ImageView) {
        runCatching { fDrawableId?.setInt(iv, 0) }
    }

    private fun resolveNetworkLabel(res: Resources, resId: Int): String? {
        if (resId == 0) return null
        typeLabelCache[resId]?.let { return it.ifEmpty { null } }
        val label = runCatching { mapEntryNameToLabel(res.getResourceEntryName(resId)) }.getOrNull()
        typeLabelCache.put(resId, label ?: "")
        return label
    }

    private fun mapEntryNameToLabel(entryName: String?): String? {
        if (entryName.isNullOrEmpty()) return null
        var s = entryName.lowercase(Locale.ROOT)
        if (!s.contains("mobiledata")) return null
        if (s.startsWith("vivo_")) s = s.substring(5)
        if (s.startsWith("ic_")) s = s.substring(3)
        return when {
            s.startsWith("5g_a_") || s.startsWith("5ga_") -> "5GA"
            s.startsWith("5g_plus_") -> "5G+"
            s.startsWith("5g_e_") -> "5GE"
            s.startsWith("5g_mobiledata") -> "5G"
            s.startsWith("4_5g_plus_") -> "4.5G+"
            s.startsWith("4_5g_") -> "4.5G"
            s.startsWith("4g_plus_") || s.startsWith("4g_lte_plus_") -> "4G+"
            s.startsWith("4g_mobiledata") || s.startsWith("4g_lte_mobiledata") -> "4G"
            s.startsWith("lte_plus_") -> "LTE+"
            s.startsWith("lte_mobiledata") -> "LTE"
            s.startsWith("3g_mobiledata") -> "3G"
            s.startsWith("2g_mobiledata") -> "2G"
            s.startsWith("h_plus_") -> "H+"
            s.startsWith("h_mobiledata") -> "H"
            s.startsWith("e_mobiledata") -> "E"
            s.startsWith("g_mobiledata") -> "G"
            s.startsWith("1x_mobiledata") -> "1X"
            else -> null
        }
    }

    private fun remeasureAndRelayoutPrimary(vg: ViewGroup, primary: View) {
        val h = vg.height.takeIf { it > 0 } ?: vg.measuredHeight
        val wSpec = View.MeasureSpec.makeMeasureSpec(max(0, vg.width), View.MeasureSpec.UNSPECIFIED)
        val hSpec = if (h > 0) View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY) else 0
        primary.measure(wSpec, hSpec)
        val mw = primary.measuredWidth
        val mh = primary.measuredHeight
        val top = if (h > 0) ((h - mh) / 2) else primary.top
        primary.layout(0, top, mw, top + mh)
    }

    private fun resolveMeasureContainerWidth(widthSpec: Int): Int =
        if (View.MeasureSpec.getMode(widthSpec) == View.MeasureSpec.EXACTLY) {
            max(0, View.MeasureSpec.getSize(widthSpec))
        } else 0

    private fun applyFrameGravityAndMarginStart(view: View?, gravity: Int, marginStart: Int): Boolean {
        if (view == null) return false
        val lp = view.layoutParams ?: return false
        if (lp is FrameLayout.LayoutParams) {
            if (lp.gravity == gravity && lp.marginStart == marginStart) return false
            lp.gravity = gravity
            lp.marginStart = marginStart
            view.layoutParams = lp
            return true
        }
        if (lp is ViewGroup.MarginLayoutParams) {
            if (lp.marginStart == marginStart) return false
            lp.marginStart = marginStart
            view.layoutParams = lp
            return true
        }
        return false
    }

    private fun applyTypeLayout(view: View, w: Int, h: Int, gravity: Int, marginStart: Int): Boolean {
        val lp = view.layoutParams ?: return false
        if (lp is FrameLayout.LayoutParams) {
            if (lp.width == w && lp.height == h && lp.gravity == gravity && lp.marginStart == marginStart) return false
            lp.width = w
            lp.height = h
            lp.gravity = gravity
            lp.marginStart = marginStart
            view.layoutParams = lp
            return true
        }
        if (lp is ViewGroup.MarginLayoutParams) {
            if (lp.width == w && lp.height == h && lp.marginStart == marginStart) return false
            lp.width = w
            lp.height = h
            lp.marginStart = marginStart
            view.layoutParams = lp
            return true
        }
        if (lp.width == w && lp.height == h) return false
        lp.width = w
        lp.height = h
        view.layoutParams = lp
        return true
    }

    private fun measureVisibleViewWidth(view: View?): Int {
        if (view == null || view.visibility != View.VISIBLE) return 0
        var w = view.measuredWidth.takeIf { it > 0 } ?: view.width
        if (w <= 0 && view is ImageView) {
            w = max(0, view.drawable?.intrinsicWidth ?: 0)
        }
        return max(0, w)
    }

    private fun cloneDrawable(src: Drawable, res: Resources): Drawable =
        runCatching { src.constantState?.newDrawable(res)?.mutate() ?: src }.getOrDefault(src)

    private fun findImageView(root: View, id: Int): ImageView? =
        if (id != 0) root.findViewById<View>(id) as? ImageView else null

    private fun safeDefaultDataSubId(): Int =
        runCatching { SubscriptionManager.getDefaultDataSubscriptionId() }.getOrDefault(-1)

    private fun safeSlotIndex(subId: Int): Int =
        if (subId < 0) -1 else runCatching { SubscriptionManager.getSlotIndex(subId) }.getOrDefault(-1)

    private fun findField(cls: Class<*>?, name: String): Field? {
        var cur = cls
        while (cur != null) {
            runCatching { return cur.getDeclaredField(name).apply { isAccessible = true } }
            cur = cur.superclass
        }
        return null
    }

    private fun findMethod(cls: Class<*>?, name: String, vararg params: Class<*>): Method? {
        var cur = cls
        while (cur != null) {
            runCatching { return cur.getDeclaredMethod(name, *params).apply { isAccessible = true } }
            cur = cur.superclass
        }
        return null
    }

    private fun readFieldBool(obj: Any?, f: Field?): Boolean =
        if (obj != null && f != null) runCatching { f.getBoolean(obj) }.getOrDefault(false) else false

    private fun readFieldInt(obj: Any?, f: Field?, def: Int): Int =
        if (obj != null && f != null) runCatching { f.getInt(obj) }.getOrDefault(def) else def

    private fun readFieldFloat(obj: Any?, f: Field?, def: Float): Float {
        if (obj == null || f == null) return def
        return runCatching {
            val v = (f.get(obj) as? Number)?.toFloat()
            if (v != null && v.isFinite()) v else def
        }.getOrDefault(def)
    }

    private fun readFieldString(obj: Any?, f: Field?): String? =
        if (obj != null && f != null) runCatching { f.get(obj) as? String }.getOrNull() else null

    /** Native-style stacked 2-SIM signal icon (4 ascending bars on top + 4 flat bars on bottom). */
    internal class StackedSignalDrawable(density: Float) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = 0xFFFFFFFF.toInt()
        }
        private val rect = RectF()
        private var density = 0f
        private var intrinsicW = 1
        private var intrinsicH = 1
        private var alphaVal = 255
        private var level1 = 0
        private var level2 = 0
        private var tintList: ColorStateList? = null
        private var tintBlendMode: BlendMode = BlendMode.SRC_IN
        private var tintFilter: ColorFilter? = null
        private var userFilter: ColorFilter? = null
        private var hasTintFilter = false
        private var lastTintColor = 0
        private var lastTintMode: BlendMode? = null

        init {
            updateDensity(density)
        }

        fun updateDensity(d: Float) {
            val eff = if (d > 0f) d else 3.5f
            if (eff == density) return
            density = eff
            intrinsicW = (WIDTH_DP * eff).roundToInt()
            intrinsicH = (HEIGHT_DP * eff).roundToInt()
        }

        fun setLevels(l1: Int, l2: Int): Boolean {
            val c1 = l1.coerceIn(0, 4)
            val c2 = l2.coerceIn(0, 4)
            if (c1 == level1 && c2 == level2) return false
            level1 = c1
            level2 = c2
            invalidateSelf()
            return true
        }

        override fun draw(canvas: Canvas) {
            val b = bounds
            if (b.isEmpty) return
            val left = b.left.toFloat()
            val top = b.top.toFloat()
            val sx = b.width() / WIDTH_DP
            val sy = b.height() / HEIGHT_DP
            val rx = 0.8f * sx
            val ry = 0.8f * sy
            val dimAlpha = (alphaVal * 51 + 127) / 255
            paint.color = 0xFFFFFFFF.toInt()
            for (i in 0 until 4) {
                paint.alpha = if (i < level1) alphaVal else dimAlpha
                val x = left + BAR_X[i] * sx
                rect.set(x, top + TOP_Y[i] * sy, x + BAR_W * sx, top + TOP_BOTTOM * sy)
                canvas.drawRoundRect(rect, rx, ry, paint)
            }
            val botTop = top + BOT_TOP * sy
            val botBottom = top + BOT_BOTTOM * sy
            for (i in 0 until 4) {
                paint.alpha = if (i < level2) alphaVal else dimAlpha
                val x = left + BAR_X[i] * sx
                rect.set(x, botTop, x + BAR_W * sx, botBottom)
                canvas.drawRoundRect(rect, rx, ry, paint)
            }
        }

        private fun applyFilter() {
            paint.colorFilter = userFilter ?: tintFilter
        }

        private fun updateTintFilter(): Boolean {
            val tl = tintList
            if (tl == null) {
                val had = hasTintFilter
                tintFilter = null
                hasTintFilter = false
                applyFilter()
                return had
            }
            val color = tl.getColorForState(state, tl.defaultColor)
            val mode = tintBlendMode
            if (hasTintFilter && color == lastTintColor && mode == lastTintMode) {
                applyFilter()
                return false
            }
            lastTintColor = color
            lastTintMode = mode
            tintFilter = BlendModeColorFilter(color, mode)
            hasTintFilter = true
            applyFilter()
            return true
        }

        override fun getIntrinsicWidth(): Int = intrinsicW
        override fun getIntrinsicHeight(): Int = intrinsicH
        override fun getAlpha(): Int = alphaVal
        override fun setAlpha(alpha: Int) {
            val clamped = alpha.coerceIn(0, 255)
            if (clamped != alphaVal) {
                alphaVal = clamped
                invalidateSelf()
            }
        }
        override fun getColorFilter(): ColorFilter? = userFilter
        override fun setColorFilter(cf: ColorFilter?) {
            userFilter = cf
            applyFilter()
            invalidateSelf()
        }
        override fun setTintList(tint: ColorStateList?) {
            tintList = tint
            updateTintFilter()
            invalidateSelf()
        }
        override fun setTintBlendMode(blendMode: BlendMode?) {
            tintBlendMode = blendMode ?: BlendMode.SRC_IN
            updateTintFilter()
            invalidateSelf()
        }
        override fun isStateful(): Boolean = tintList?.isStateful == true || super.isStateful()
        override fun onStateChange(state: IntArray): Boolean {
            if (tintList != null && updateTintFilter()) {
                invalidateSelf()
                return true
            }
            return false
        }
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

        companion object {
            const val WIDTH_DP = 14.8f
            const val HEIGHT_DP = 12.0f
            private const val BAR_W = 2.2f
            private const val TOP_BOTTOM = 8.0f
            private const val BOT_TOP = 9.4f
            private const val BOT_BOTTOM = 11.8f
            private val BAR_X = floatArrayOf(1.0f, 4.7f, 8.4f, 12.1f)
            private val TOP_Y = floatArrayOf(5.2f, 3.9f, 2.5f, 0.8f)
        }
    }

    /** Crisp optically-centered vector badge for network type (5G / 5G+ / 5GA / 4G+ / LTE). */
    internal class NetworkTypeDrawable(density: Float) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = DEFAULT_TYPEFACE
            letterSpacing = -0.02f
            style = Paint.Style.FILL
            textAlign = Paint.Align.LEFT
            color = 0xFFFFFFFF.toInt()
        }
        private val measurePath = Path()
        private val fallbackRect = Rect()
        private val mainBounds = RectF()
        private val suffixBounds = RectF()

        private var density = 0f
        private var label = ""
        private var mainPart = ""
        private var suffixPart = ""
        private var suffixMode = 0
        private var scalePct = TYPE_SCALE_DEFAULT
        private var intrinsicW = 1
        private var intrinsicH = 1
        private var alphaVal = 255

        private var cachedMeasureLabel: String? = null
        private var cachedMeasureBoxH = -1f
        private var cachedMeasureScale = -1
        private var cachedMainTextSize = 0f
        private var cachedMainLeft = 0f
        private var cachedMainTop = 0f
        private var cachedMainBottom = 0f
        private var cachedMainWidth = 1f
        private var cachedSuffixTextSize = 0f
        private var cachedSuffixLeft = 0f
        private var cachedSuffixTop = 0f
        private var cachedSuffixBottom = 0f
        private var cachedSuffixGap = 0f
        private var cachedTotalInkWidth = 1f

        private var tintList: ColorStateList? = null
        private var tintBlendMode: BlendMode = BlendMode.SRC_IN
        private var tintFilter: ColorFilter? = null
        private var userFilter: ColorFilter? = null
        private var hasTintFilter = false
        private var lastTintColor = 0
        private var lastTintMode: BlendMode? = null

        init {
            updateDensity(density)
        }

        fun updateDensity(d: Float) {
            val eff = if (d > 0f) d else 3.5f
            if (eff == density) return
            density = eff
            cachedMeasureBoxH = -1f
            recomputeIntrinsics()
        }

        fun setLabel(newLabel: String): Boolean {
            if (label == newLabel) return false
            label = newLabel
            splitLabel(newLabel)
            cachedMeasureLabel = null
            recomputeIntrinsics()
            invalidateSelf()
            return true
        }

        fun setStyle(newScale: Int): Boolean {
            val clamped = newScale.coerceIn(TYPE_SCALE_MIN, TYPE_SCALE_MAX)
            if (clamped == scalePct) return false
            scalePct = clamped
            cachedMeasureLabel = null
            recomputeIntrinsics()
            invalidateSelf()
            return true
        }

        private fun splitLabel(s: String) {
            when {
                s == "5GA" || s == "5GE" -> {
                    mainPart = s.substring(0, 2)
                    suffixPart = s.substring(2)
                    suffixMode = 1
                }
                s.length > 1 && s.endsWith("+") -> {
                    mainPart = s.substring(0, s.length - 1)
                    suffixPart = "+"
                    suffixMode = 2
                }
                else -> {
                    mainPart = s
                    suffixPart = ""
                    suffixMode = 0
                }
            }
        }

        private fun measureInkBounds(text: String, textSize: Float, out: RectF): Boolean {
            paint.textSize = textSize
            measurePath.rewind()
            paint.getTextPath(text, 0, text.length, 0f, 0f, measurePath)
            measurePath.computeBounds(out, true)
            if (out.isEmpty || out.height() <= 0.01f || out.width() <= 0.01f) {
                paint.getTextBounds(text, 0, text.length, fallbackRect)
                out.set(fallbackRect)
            }
            return out.height() > 0.01f && out.width() > 0.01f
        }

        private fun solveTextSize(text: String, targetH: Float, out: RectF): Float {
            val guess = max(1f, targetH * 1.4f)
            if (measureInkBounds(text, guess, out)) {
                val h = out.height()
                if (h > 0.01f) {
                    val refined = (targetH / h) * guess
                    if (measureInkBounds(text, refined, out)) {
                        val h2 = out.height()
                        if (h2 > 0.01f && abs(h2 - targetH) > 0.05f) {
                            val finalSz = (targetH / h2) * refined
                            measureInkBounds(text, finalSz, out)
                            return finalSz
                        }
                    }
                    return refined
                }
            }
            return guess
        }

        private fun ensureMeasured(boxH: Float) {
            if (label.isEmpty() || boxH <= 0f) return
            if (label == cachedMeasureLabel && abs(boxH - cachedMeasureBoxH) < 0.01f && scalePct == cachedMeasureScale) {
                return
            }
            var targetH = (scalePct / 100f) * 9.0f * (boxH / 12.0f)
            val mainSz = solveTextSize(mainPart, targetH, mainBounds)
            if (mainBounds.height() > 0.01f) targetH = mainBounds.height()
            val mainW = max(1f, mainBounds.width())
            cachedMainTextSize = mainSz
            cachedMainLeft = mainBounds.left
            cachedMainTop = mainBounds.top
            cachedMainBottom = mainBounds.bottom
            cachedMainWidth = mainW

            if (suffixMode == 0 || suffixPart.isEmpty()) {
                cachedSuffixTextSize = 0f
                cachedSuffixLeft = 0f
                cachedSuffixTop = 0f
                cachedSuffixBottom = 0f
                cachedSuffixGap = 0f
                cachedTotalInkWidth = mainW
            } else {
                val ratio = if (suffixMode == 1) 0.6666667f else 0.6f
                val gapRatio = if (suffixMode == 1) 0.06f else 0.05f
                val sufSz = solveTextSize(suffixPart, targetH * ratio, suffixBounds)
                val sufW = max(1f, suffixBounds.width())
                val gap = max(0.5f, targetH * gapRatio)
                cachedSuffixTextSize = sufSz
                cachedSuffixLeft = suffixBounds.left
                cachedSuffixTop = suffixBounds.top
                cachedSuffixBottom = suffixBounds.bottom
                cachedSuffixGap = gap
                cachedTotalInkWidth = mainW + gap + sufW
            }
            cachedMeasureLabel = label
            cachedMeasureBoxH = boxH
            cachedMeasureScale = scalePct
        }

        private fun recomputeIntrinsics() {
            intrinsicH = max(1, (12.0f * density).roundToInt())
            if (label.isEmpty()) {
                intrinsicW = 1
                return
            }
            ensureMeasured(intrinsicH.toFloat())
            val pad = max(1, (0.25f * density).roundToInt())
            intrinsicW = max(1, ceil(cachedTotalInkWidth).toInt() + pad * 2)
        }

        override fun draw(canvas: Canvas) {
            if (label.isEmpty() || bounds.isEmpty) return
            val boxH = bounds.height().toFloat()
            ensureMeasured(boxH)
            paint.color = 0xFFFFFFFF.toInt()
            paint.alpha = alphaVal
            val midY = bounds.top + (boxH / 12.0f) * 6.3f
            val baseY = midY - (cachedMainTop + cachedMainBottom) * 0.5f
            val startX = bounds.left + (bounds.width() - cachedTotalInkWidth) * 0.5f
            paint.textSize = cachedMainTextSize
            canvas.drawText(mainPart, startX - cachedMainLeft, baseY, paint)
            if (suffixMode != 0 && suffixPart.isNotEmpty()) {
                val sufY = if (suffixMode == 1) {
                    (baseY + cachedMainBottom) - cachedSuffixBottom
                } else {
                    (baseY + cachedMainTop) - cachedSuffixTop
                }
                val sufX = (startX + cachedMainWidth + cachedSuffixGap) - cachedSuffixLeft
                paint.textSize = cachedSuffixTextSize
                canvas.drawText(suffixPart, sufX, sufY, paint)
            }
        }

        private fun applyFilter() {
            paint.colorFilter = userFilter ?: tintFilter
        }

        private fun updateTintFilter(): Boolean {
            val tl = tintList
            if (tl == null) {
                val had = hasTintFilter
                tintFilter = null
                hasTintFilter = false
                applyFilter()
                return had
            }
            val color = tl.getColorForState(state, tl.defaultColor)
            val mode = tintBlendMode
            if (hasTintFilter && color == lastTintColor && mode == lastTintMode) {
                applyFilter()
                return false
            }
            lastTintColor = color
            lastTintMode = mode
            tintFilter = BlendModeColorFilter(color, mode)
            hasTintFilter = true
            applyFilter()
            return true
        }

        override fun getIntrinsicWidth(): Int = intrinsicW
        override fun getIntrinsicHeight(): Int = intrinsicH
        override fun getAlpha(): Int = alphaVal
        override fun setAlpha(alpha: Int) {
            val clamped = alpha.coerceIn(0, 255)
            if (clamped != alphaVal) {
                alphaVal = clamped
                invalidateSelf()
            }
        }
        override fun getColorFilter(): ColorFilter? = userFilter
        override fun setColorFilter(cf: ColorFilter?) {
            userFilter = cf
            applyFilter()
            invalidateSelf()
        }
        override fun setTintList(tint: ColorStateList?) {
            tintList = tint
            updateTintFilter()
            invalidateSelf()
        }
        override fun setTintBlendMode(blendMode: BlendMode?) {
            tintBlendMode = blendMode ?: BlendMode.SRC_IN
            updateTintFilter()
            invalidateSelf()
        }
        override fun isStateful(): Boolean = tintList?.isStateful == true || super.isStateful()
        override fun onStateChange(state: IntArray): Boolean {
            if (tintList != null && updateTintFilter()) {
                invalidateSelf()
                return true
            }
            return false
        }
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

        companion object {
            val DEFAULT_TYPEFACE: Typeface = runCatching {
                Typeface.create(Typeface.SANS_SERIF, 540, false)
            }.getOrDefault(Typeface.SANS_SERIF)
        }
    }

    companion object {
        private const val TAG = "OriginHooks/SignalStack"
        private const val PKG_SYSUI = "com.android.systemui"
        private const val CLS_SIC = "com.android.systemui.statusbar.phone.StatusIconContainer"
        private const val CLS_MODERN_VIEW = "com.android.systemui.statusbar.pipeline.shared.ui.view.ModernStatusBarView"
        private const val CLS_MOBILE_VIEW = "com.android.systemui.statusbar.pipeline.mobile.ui.view.ModernStatusBarMobileView"
        private const val CLS_VIVO_SIGNAL = "com.vivo.systemui.statusbar.network.VivoMobileSignal"
        private const val CLS_ANIM_IV = "com.android.systemui.statusbar.AnimatedImageView"
        private const val CLS_ICON_DISPLAYABLE = "com.android.systemui.statusbar.StatusIconDisplayable"
        private const val CLS_ICON_VIEW = "com.android.systemui.statusbar.StatusBarIconView"
        private const val SLOT_MOBILE = "mobile"
        private const val SLOT_WIFI = "wifi"
        private const val ISLAND_ANIM_DISAPPEAR = 2
        private const val SQUEEZE_RECOVER_HYST_DP = 4.0f
        private const val TYPE_GAP_DP = 2.0f
        const val TYPE_SCALE_DEFAULT = 100
        const val TYPE_SCALE_MIN = 80
        const val TYPE_SCALE_MAX = 120
    }
}
