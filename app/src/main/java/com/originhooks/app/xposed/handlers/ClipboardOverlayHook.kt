package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.Executor

/**
 * Feature #11 (com.android.systemui): Restores the native AOSP / Global ROM Clipboard Overlay
 * (bottom-left floating preview, EditTextActivity, Share, and sensitive-content masking)
 * and fixes two OriginOS CN regressions on both OriginOS 5 (Android 15) and OriginOS 6 (Android 16):
 *
 * 1. Dark Mode contrast & stripped drawables:
 *    OriginOS CN sets `style/FloatingOverlay (night)` `overlayButtonTextColor` to
 *    `?android:attr/textColorPrimaryInverse` (black) on top of dark surface cards, and on OS 6
 *    strips `<solid>` colors from `overlay_border`, `shelf_action_chip_container_background`,
 *    and `shelf_action_chip_background`. We dynamically style ClipboardOverlayView and
 *    EditTextActivity with crisp high-contrast surfaces, borders, text, and icon tints for both
 *    Dark Mode and Light Mode.
 * 2. Dismiss-on-IME-hide regression:
 *    AOSP's `ClipboardOverlayController` listens for any outside `ACTION_DOWN` and immediately
 *    dismisses the overlay (`CLIPBOARD_OVERLAY_TAP_OUTSIDE`) — so tapping the keyboard-hide button
 *    or swiping back to close the keyboard kills the overlay before it can drop down. We suppress
 *    outside-tap dismissal while the IME is visible/minimized or closing (900ms grace window),
 *    and automatically expand the minimized pill into the full preview card + reset timeout when
 *    the keyboard hides.
 */
class ClipboardOverlayHook(
    private val module: XposedModule,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_CLIPBOARD_OVERLAY)

    @Volatile private var listenerInstance: Any? = null
    @Volatile private var isRegistered: Boolean = false

    @Volatile private var clipboardMgrField: Field? = null
    @Volatile private var userTrackerField: Field? = null
    @Volatile private var callbackField: Field? = null
    @Volatile private var mainExecutorField: Field? = null

    private data class OverlayImeState(
        var imeVisible: Boolean = false,
        var minimized: Boolean = false,
        var lastImeVisibleMs: Long = 0L,
        var lastImeHiddenMs: Long = 0L,
    )

    private val overlayStates: MutableMap<View, OverlayImeState> =
        Collections.synchronizedMap(WeakHashMap())

    private class OverlayViewFields(cls: Class<*>) {
        val previewBorder = fieldOrNull(cls, "mPreviewBorder")
        val clipboardPreview = fieldOrNull(cls, "mClipboardPreview")
        val textPreview = fieldOrNull(cls, "mTextPreview")
        val hiddenPreview = fieldOrNull(cls, "mHiddenPreview")
        val minimizedPreview = fieldOrNull(cls, "mMinimizedPreview")
        val actionContainerBg = fieldOrNull(cls, "mActionContainerBackground")
        val actionContainer = fieldOrNull(cls, "mActionContainer")
        val shareChip = fieldOrNull(cls, "mShareChip")
        val remoteCopyChip = fieldOrNull(cls, "mRemoteCopyChip")
        val dismissButton = fieldOrNull(cls, "mDismissButton")
        val indicationContainer = fieldOrNull(cls, "mIndicationContainer")
        val indicationText = fieldOrNull(cls, "mIndicationText")
        val callbacks = fieldOrNull(cls, "mClipboardCallbacks")
    }

    @Volatile private var viewFields: OverlayViewFields? = null
    @Volatile private var editTextField: Field? = null
    @Volatile private var attributionField: Field? = null

    private val mainHandler = Handler(Looper.getMainLooper())

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader) {
        installListenerHook(classLoader)
        installOverlayViewHooks(classLoader)
        installEditTextActivityHook(classLoader)
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun installListenerHook(classLoader: ClassLoader) {
        runCatching {
            val cls = Class.forName(
                "com.android.systemui.clipboardoverlay.ClipboardListener",
                false,
                classLoader,
            )
            // OriginOS 6 (Android 16) uses mClipboardManagerForUser + UserTracker;
            // OriginOS 5 (Android 15) uses mClipboardManager directly without UserTracker.
            clipboardMgrField = fieldOrNull(cls, "mClipboardManagerForUser")
                ?: fieldOrNull(cls, "mClipboardManager")
                ?: throw NoSuchFieldException("mClipboardManagerForUser / mClipboardManager")

            userTrackerField = fieldOrNull(cls, "mUserTracker")
            callbackField = fieldOrNull(cls, "mCallback")
            mainExecutorField = fieldOrNull(cls, "mMainExecutor")

            val startMethod = cls.getDeclaredMethod("start")
            module.hook(startMethod)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    listenerInstance = chain.thisObject
                    val res = chain.proceed()
                    mainHandler.post { syncRegistration() }
                    res
                }

            module.log(Log.INFO, TAG, "Hooked ClipboardListener.start()")
        }.onFailure { err ->
            module.log(Log.ERROR, TAG, "Failed to hook ClipboardListener", err)
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun installOverlayViewHooks(classLoader: ClassLoader) {
        runCatching {
            val viewCls = Class.forName(
                "com.android.systemui.clipboardoverlay.ClipboardOverlayView",
                false,
                classLoader,
            )
            val fields = OverlayViewFields(viewCls)
            viewFields = fields

            // 1. Style inflated overlay + attach listener for dynamically added smart action chips.
            runCatching {
                val onFinishInflate = viewCls.getDeclaredMethod("onFinishInflate")
                module.hook(onFinishInflate)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        val view = chain.thisObject as? View
                        if (view != null && isEnabled()) {
                            applyOverlayTheme(view, fields)
                            attachActionContainerWatcher(view, fields)
                        }
                        res
                    }
            }

            // 2. Track minimized state & refresh Dark/Light colors whenever visibility mode flips.
            runCatching {
                val setMinimized = viewCls.getDeclaredMethod("setMinimized", Boolean::class.javaPrimitiveType)
                module.hook(setMinimized)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        val view = chain.thisObject as? View
                        val minimized = chain.args.getOrNull(0) as? Boolean ?: false
                        if (view != null && isEnabled()) {
                            stateFor(view).minimized = minimized
                            applyOverlayTheme(view, fields)
                        }
                        res
                    }
            }

            // 2b. Re-apply text colors after showTextPreview / showImagePreview (OS 5: CharSequence, OS 6: String)
            viewCls.declaredMethods
                .filter { it.name == "showTextPreview" || it.name == "showImagePreview" }
                .forEach { method ->
                    method.isAccessible = true
                    runCatching {
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val res = chain.proceed()
                                val view = chain.thisObject as? View
                                if (view != null && isEnabled()) {
                                    applyOverlayTheme(view, fields)
                                }
                                res
                            }
                    }
                }

            // 3. Track IME visibility in setInsets; when IME closes, keep overlay alive,
            //    auto-expand from minimized pill, and reset the dismiss timeout.
            runCatching {
                val setInsets = viewCls.getDeclaredMethod(
                    "setInsets",
                    WindowInsets::class.java,
                    Int::class.javaPrimitiveType,
                )
                module.hook(setInsets)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val view = chain.thisObject as? View
                        val insets = chain.args.getOrNull(0) as? WindowInsets
                        val now = SystemClock.uptimeMillis()
                        var imeJustClosed = false
                        if (view != null && insets != null && isEnabled()) {
                            val st = stateFor(view)
                            val imeNow = insets.getInsets(WindowInsets.Type.ime()).bottom > 0 ||
                                insets.isVisible(WindowInsets.Type.ime())
                            if (imeNow) {
                                st.imeVisible = true
                                st.lastImeVisibleMs = now
                            } else if (st.imeVisible) {
                                st.imeVisible = false
                                st.lastImeHiddenMs = now
                                imeJustClosed = true
                            }
                        }

                        val res = chain.proceed()

                        if (view != null && imeJustClosed && isEnabled()) {
                            view.post {
                                if (!view.isAttachedToWindow) return@post
                                handleImeClosed(view, fields)
                            }
                        }
                        res
                    }
            }

            // 4. Prevent CLIPBOARD_OVERLAY_TAP_OUTSIDE from killing the overlay when the user
            //    hides the keyboard (back edge swipe, keyboard hide chevron, or IME transition).
            runCatching {
                val isInTouchRegion = viewCls.getDeclaredMethod(
                    "isInTouchRegion",
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                )
                module.hook(isInTouchRegion)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val view = chain.thisObject as? View
                        if (view != null && isEnabled()) {
                            val st = stateFor(view)
                            val now = SystemClock.uptimeMillis()
                            val liveImeVisible = runCatching {
                                view.rootWindowInsets?.isVisible(WindowInsets.Type.ime()) == true ||
                                    (view.rootWindowInsets?.getInsets(WindowInsets.Type.ime())?.bottom ?: 0) > 0
                            }.getOrDefault(false)
                            if (liveImeVisible) {
                                st.imeVisible = true
                                st.lastImeVisibleMs = now
                            }
                            val withinImeGrace =
                                (now - st.lastImeVisibleMs) < IME_DISMISS_GRACE_MS ||
                                    (now - st.lastImeHiddenMs) < IME_DISMISS_GRACE_MS
                            if (liveImeVisible || st.imeVisible || st.minimized || withinImeGrace) {
                                return@intercept true
                            }
                        }
                        chain.proceed()
                    }
            }

            module.log(Log.INFO, TAG, "Hooked ClipboardOverlayView theme & IME lifecycle")
        }.onFailure { err ->
            module.log(Log.ERROR, TAG, "Failed to hook ClipboardOverlayView", err)
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun installEditTextActivityHook(classLoader: ClassLoader) {
        runCatching {
            val actCls = Class.forName(
                "com.android.systemui.clipboardoverlay.EditTextActivity",
                false,
                classLoader,
            )
            editTextField = fieldOrNull(actCls, "mEditText")
            attributionField = fieldOrNull(actCls, "mAttribution")

            val onCreate = actCls.getDeclaredMethod("onCreate", Bundle::class.java)
            module.hook(onCreate)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val res = chain.proceed()
                    val activity = chain.thisObject as? Activity
                    if (activity != null && isEnabled()) {
                        applyEditActivityTheme(activity)
                    }
                    res
                }

            module.log(Log.INFO, TAG, "Hooked EditTextActivity.onCreate()")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Could not hook EditTextActivity", err)
        }
    }

    private fun handleImeClosed(view: View, fields: OverlayViewFields) {
        runCatching {
            val callbacks = fields.callbacks?.get(view) ?: return
            val minimizedView = fields.minimizedPreview?.get(view) as? View
            if (minimizedView != null && minimizedView.visibility == View.VISIBLE) {
                findMethod(callbacks.javaClass, "onMinimizedViewTapped", 0)?.invoke(callbacks)
            }
            findMethod(callbacks.javaClass, "onInteraction", 0)?.invoke(callbacks)
            applyOverlayTheme(view, fields)
        }
    }

    private fun attachActionContainerWatcher(root: View, fields: OverlayViewFields) {
        val container = fields.actionContainer?.get(root) as? ViewGroup ?: return
        container.setOnHierarchyChangeListener(object : ViewGroup.OnHierarchyChangeListener {
            override fun onChildViewAdded(parent: View?, child: View?) {
                if (child == null) return
                val isNight = isNightMode(root.context)
                val shareChip = fields.shareChip?.get(root) as? View
                val remoteChip = fields.remoteCopyChip?.get(root) as? View
                val tintIcon = (child === shareChip || child === remoteChip)
                child.post {
                    styleActionChip(child, isNight, tintIcon)
                }
            }

            override fun onChildViewRemoved(parent: View?, child: View?) = Unit
        })
    }

    private fun applyOverlayTheme(root: View, fields: OverlayViewFields) {
        runCatching {
            val ctx = root.context
            val isNight = isNightMode(ctx)

            val outerSurface = if (isNight) 0xFF26262C.toInt() else 0xFFF5F6FA.toInt()
            val outerStroke = if (isNight) 0x42FFFFFF else 0x20000000
            val previewBg = if (isNight) 0xFF1B1B20.toInt() else 0xFFFFFFFF.toInt()
            val minimizedBg = if (isNight) 0xFF2C2C34.toInt() else 0xFFFFFFFF.toInt()
            val primaryText = if (isNight) 0xFFF5F5F7.toInt() else 0xFF16161A.toInt()
            val secondaryText = if (isNight) 0xFFB8B8C4.toInt() else 0xFF555562.toInt()
            val dismissBg = if (isNight) 0xFF3A3A44.toInt() else 0xFFE4E6EE.toInt()

            val strokePx = dp(ctx, 1f).coerceAtLeast(1)

            // 1. Preview outer border card — DO NOT raise elevation above mClipboardPreview (7dp in XML),
            //    otherwise mPreviewBorder draws on top of mClipboardPreview and hides the text/image preview!
            (fields.previewBorder?.get(root) as? View)?.let { border ->
                border.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dpF(ctx, 16f)
                    setColor(outerSurface)
                    setStroke(strokePx, outerStroke)
                }
            }

            // 2. Preview inner frame
            (fields.clipboardPreview?.get(root) as? View)?.let { preview ->
                preview.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dpF(ctx, 12f)
                    setColor(previewBg)
                }
                preview.clipToOutline = true
            }

            // 3. Text & hidden previews
            (fields.textPreview?.get(root) as? TextView)?.let { tv ->
                tv.setBackgroundColor(previewBg)
                tv.setTextColor(primaryText)
                tv.setLinkTextColor(primaryText)
            }
            (fields.hiddenPreview?.get(root) as? TextView)?.let { tv ->
                tv.setBackgroundColor(previewBg)
                tv.setTextColor(secondaryText)
            }

            // 4. Minimized pill above keyboard — keep native XML elevation (7dp, below 10dp dismiss button)
            (fields.minimizedPreview?.get(root) as? LinearLayout)?.let { mini ->
                val insetPx = dp(ctx, 4f)
                val pill = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dpF(ctx, 12f)
                    setColor(minimizedBg)
                    setStroke(strokePx, outerStroke)
                }
                mini.background = InsetDrawable(pill, insetPx, insetPx, insetPx, insetPx)
                for (i in 0 until mini.childCount) {
                    when (val child = mini.getChildAt(i)) {
                        is ImageView -> {
                            child.imageTintList = ColorStateList.valueOf(primaryText)
                            child.setColorFilter(primaryText, PorterDuff.Mode.SRC_IN)
                        }
                        is TextView -> child.setTextColor(primaryText)
                    }
                }
            }

            // 5. Action shelf background — DO NOT raise elevation above mActionContainer (4dp in XML),
            //    otherwise mActionContainerBackground covers the Share & action chips!
            (fields.actionContainerBg?.get(root) as? View)?.let { shelfBg ->
                val insetX = dp(ctx, 12f)
                val pill = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dpF(ctx, 999f)
                    setColor(outerSurface)
                    setStroke(strokePx, outerStroke)
                }
                shelfBg.background = InsetDrawable(pill, insetX, 0, insetX, 0)
            }

            // 6. Action chips (Share, Remote Copy, and any Smart Action chips)
            val shareChip = fields.shareChip?.get(root) as? View
            val remoteChip = fields.remoteCopyChip?.get(root) as? View
            shareChip?.let { styleActionChip(it, isNight, tintIcon = true) }
            remoteChip?.let { styleActionChip(it, isNight, tintIcon = true) }
            (fields.actionContainer?.get(root) as? ViewGroup)?.let { container ->
                for (i in 0 until container.childCount) {
                    val child = container.getChildAt(i)
                    if (child !== shareChip && child !== remoteChip) {
                        styleActionChip(child, isNight, tintIcon = false)
                    }
                }
            }

            // 7. Dismiss X button
            (fields.dismissButton?.get(root) as? ViewGroup)?.let { dismiss ->
                for (i in 0 until dismiss.childCount) {
                    val child = dismiss.getChildAt(i)
                    if (child is ImageView) {
                        child.background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(dismissBg)
                            setStroke(strokePx, outerStroke)
                        }
                        child.imageTintList = ColorStateList.valueOf(primaryText)
                    }
                }
            }

            // 8. Optional OS 6 indication pill ("Copied" / attribution)
            (fields.indicationContainer?.get(root) as? View)?.let { ind ->
                ind.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dpF(ctx, 16f)
                    setColor(outerSurface)
                    setStroke(strokePx, outerStroke)
                }
            }
            (fields.indicationText?.get(root) as? TextView)?.setTextColor(secondaryText)
        }
    }

    private fun styleActionChip(chip: View, isNight: Boolean, tintIcon: Boolean) {
        runCatching {
            val ctx = chip.context
            val chipBg = if (isNight) 0xFF383842.toInt() else 0xFFE6E8F0.toInt()
            val rippleColor = if (isNight) 0x33FFFFFF else 0x22000000
            val fgColor = if (isNight) 0xFFF5F5F7.toInt() else 0xFF16161A.toInt()

            val shape = GradientDrawable().apply {
                this.shape = GradientDrawable.RECTANGLE
                cornerRadius = dpF(ctx, 999f)
                setColor(chipBg)
            }
            chip.background = RippleDrawable(ColorStateList.valueOf(rippleColor), shape, null)

            if (chip is ViewGroup) {
                for (i in 0 until chip.childCount) {
                    when (val child = chip.getChildAt(i)) {
                        is TextView -> child.setTextColor(fgColor)
                        is ImageView -> {
                            if (tintIcon) {
                                child.imageTintList = ColorStateList.valueOf(fgColor)
                                child.setColorFilter(fgColor, PorterDuff.Mode.SRC_IN)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun applyEditActivityTheme(activity: Activity) {
        runCatching {
            val isNight = isNightMode(activity)
            val bgColor = if (isNight) 0xFF141418.toInt() else 0xFFF7F7FA.toInt()
            val primaryText = if (isNight) 0xFFF5F5F7.toInt() else 0xFF16161A.toInt()
            val secondaryText = if (isNight) 0xFFA4A4B2.toInt() else 0xFF555562.toInt()
            val accentBg = if (isNight) 0xFF3482FF.toInt() else 0xFF2B6FF2.toInt()

            val window = activity.window
            window.decorView.setBackgroundColor(bgColor)
            val lightMask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(
                if (isNight) 0 else lightMask,
                lightMask,
            )

            val editText = editTextField?.get(activity) as? EditText
            editText?.let { et ->
                et.setTextColor(primaryText)
                et.setHintTextColor(secondaryText)
                // Default AOSP clipboard EditText uses 24sp which looks oversized; refine to 16sp
                et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                et.layoutParams?.let { lp ->
                    if (lp.width != ViewGroup.LayoutParams.MATCH_PARENT) {
                        lp.width = ViewGroup.LayoutParams.MATCH_PARENT
                        et.layoutParams = lp
                    }
                }
            }
            val attributionView = attributionField?.get(activity) as? TextView
            attributionView?.setTextColor(secondaryText)

            val content = activity.findViewById<ViewGroup>(android.R.id.content)
            findFirstButton(content)?.let { btn ->
                val shape = GradientDrawable().apply {
                    this.shape = GradientDrawable.RECTANGLE
                    cornerRadius = dpF(activity, 20f)
                    setColor(accentBg)
                }
                btn.backgroundTintList = null
                btn.background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), shape, null)
                btn.setTextColor(Color.WHITE)
                moveDoneButtonToTopRight(activity, btn, attributionView, editText)
            }
        }
    }

    /**
     * Moves EditTextActivity's "Done" button from top-left to top-right (both OS 5 & OS 6)
     * and re-anchors sibling views (`attribution` & `ScrollView`) back to PARENT_ID start/end.
     *
     * Without re-anchoring siblings, AOSP's `clipboard_edit_text_activity.xml` has
     * `attribution.startToStart = @id/done_button` and `ScrollView.startToStart = @id/attribution`,
     * which would squish the entire editor into a narrow column below the moved Done button!
     */
    private fun moveDoneButtonToTopRight(
        activity: Activity,
        btn: Button,
        attribution: TextView?,
        editText: EditText?,
    ) {
        runCatching {
            val lp = btn.layoutParams ?: return
            val lpCls = lp.javaClass
            val marginPx = dp(activity, 16f)
            val isConstraintLp = lpCls.name.contains("ConstraintLayout\$LayoutParams")

            if (isConstraintLp) {
                // 1. Move Done button to top-right
                setIntField(lpCls, lp, "startToStart", -1)
                setIntField(lpCls, lp, "leftToLeft", -1)
                setIntField(lpCls, lp, "endToEnd", 0)
                setIntField(lpCls, lp, "rightToRight", 0)
                if (lp is ViewGroup.MarginLayoutParams) {
                    lp.marginStart = 0
                    lp.marginEnd = marginPx
                }
                btn.layoutParams = lp

                // 2. Re-anchor siblings inside the same ConstraintLayout back to full-width left/right edges
                val parent = btn.parent as? ViewGroup
                val btnId = btn.id
                val scrollView = (editText?.parent as? View)
                    ?: parent?.let { findFirstScrollView(it) }

                if (parent != null) {
                    for (i in 0 until parent.childCount) {
                        val child = parent.getChildAt(i)
                        if (child === btn) continue
                        val clp = child.layoutParams ?: continue
                        val clpCls = clp.javaClass
                        if (!clpCls.name.contains("ConstraintLayout\$LayoutParams")) continue

                        val startRef = getIntField(clpCls, clp, "startToStart")
                        val leftRef = getIntField(clpCls, clp, "leftToLeft")
                        val isAttribution = (child === attribution) ||
                            (btnId != View.NO_ID && (startRef == btnId || leftRef == btnId))
                        val isEditorContainer = (child === scrollView) || (child is android.widget.ScrollView)

                        if (isAttribution) {
                            setIntField(clpCls, clp, "startToStart", 0)
                            setIntField(clpCls, clp, "leftToLeft", -1)
                            setIntField(clpCls, clp, "endToEnd", 0)
                            setIntField(clpCls, clp, "rightToRight", -1)
                            clp.width = 0 // MATCH_CONSTRAINT so long attribution text wraps cleanly
                            if (clp is ViewGroup.MarginLayoutParams) {
                                clp.marginStart = marginPx
                                clp.marginEnd = marginPx
                                clp.topMargin = dp(activity, 16f)
                            }
                            child.layoutParams = clp
                        } else if (isEditorContainer) {
                            setIntField(clpCls, clp, "startToStart", 0)
                            setIntField(clpCls, clp, "leftToLeft", -1)
                            setIntField(clpCls, clp, "endToEnd", 0)
                            setIntField(clpCls, clp, "rightToRight", -1)
                            clp.width = 0 // MATCH_CONSTRAINT full width between start & end margins
                            if (clp is ViewGroup.MarginLayoutParams) {
                                clp.marginStart = marginPx
                                clp.marginEnd = marginPx
                                clp.topMargin = dp(activity, 8f)
                            }
                            child.layoutParams = clp
                        }
                    }
                    parent.requestLayout()
                }
            } else if (lp is android.widget.FrameLayout.LayoutParams) {
                lp.gravity = android.view.Gravity.TOP or android.view.Gravity.END
                lp.marginStart = 0
                lp.marginEnd = marginPx
                btn.layoutParams = lp
            } else if (lp is android.widget.RelativeLayout.LayoutParams) {
                lp.removeRule(android.widget.RelativeLayout.ALIGN_PARENT_START)
                lp.removeRule(android.widget.RelativeLayout.ALIGN_PARENT_LEFT)
                lp.addRule(android.widget.RelativeLayout.ALIGN_PARENT_END)
                lp.marginStart = 0
                lp.marginEnd = marginPx
                btn.layoutParams = lp
            } else if (lp is LinearLayout.LayoutParams) {
                lp.gravity = android.view.Gravity.END
                lp.marginStart = 0
                lp.marginEnd = marginPx
                btn.layoutParams = lp
            }
        }
    }

    private fun setIntField(cls: Class<*>, obj: Any, name: String, value: Int) {
        runCatching { cls.getField(name).setInt(obj, value) }
    }

    private fun getIntField(cls: Class<*>, obj: Any, name: String): Int =
        runCatching { cls.getField(name).getInt(obj) }.getOrDefault(-1)

    private fun findFirstScrollView(vg: ViewGroup): View? {
        for (i in 0 until vg.childCount) {
            val child = vg.getChildAt(i)
            if (child is android.widget.ScrollView) return child
        }
        return null
    }

    private fun findFirstButton(vg: ViewGroup?): Button? {
        if (vg == null) return null
        for (i in 0 until vg.childCount) {
            val child = vg.getChildAt(i)
            if (child is Button) return child
            if (child is ViewGroup) {
                val found = findFirstButton(child)
                if (found != null) return found
            }
        }
        return null
    }

    private fun stateFor(view: View): OverlayImeState =
        overlayStates.getOrPut(view) { OverlayImeState() }

    private fun isNightMode(context: Context): Boolean {
        val uiMode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return uiMode == Configuration.UI_MODE_NIGHT_YES
    }

    private fun dpF(context: Context, dp: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, context.resources.displayMetrics)

    private fun dp(context: Context, dp: Float): Int = dpF(context, dp).toInt()

    fun onRemotePrefsChanged(key: String?) {
        if (key != null && key != enabledKey) return
        mainHandler.post { syncRegistration() }
    }

    fun exportState(out: MutableMap<String, Any>) {
        listenerInstance?.let { out["clip_listener"] = it }
        out["clip_registered"] = isRegistered
    }

    fun restoreState(saved: Map<*, *>) {
        listenerInstance = saved["clip_listener"]
        isRegistered = saved["clip_registered"] as? Boolean ?: false
        mainHandler.post { syncRegistration() }
    }

    @Synchronized
    private fun syncRegistration() {
        val listener = listenerInstance ?: return
        val shouldEnable = isEnabled()
        if (shouldEnable == isRegistered) return

        val clipListener = listener as? ClipboardManager.OnPrimaryClipChangedListener ?: return
        val clipMgr = runCatching { clipboardMgrField?.get(listener) as? ClipboardManager }.getOrNull() ?: return
        val userTracker = runCatching { userTrackerField?.get(listener) }.getOrNull()
        val callback = runCatching { callbackField?.get(listener) }.getOrNull()
        val mainExecutor = runCatching { mainExecutorField?.get(listener) as? Executor }.getOrNull()

        if (shouldEnable) {
            runCatching {
                clipMgr.addPrimaryClipChangedListener(clipListener)
                if (userTracker != null && callback != null && mainExecutor != null) {
                    val addCb = findMethod(userTracker.javaClass, "addCallback", 2)
                    addCb?.invoke(userTracker, callback, mainExecutor)
                }
                isRegistered = true
                module.log(Log.INFO, TAG, "Registered native AOSP ClipboardOverlay listener")
            }.onFailure { err ->
                module.log(Log.ERROR, TAG, "Failed to register ClipboardListener", err)
            }
        } else {
            runCatching {
                clipMgr.removePrimaryClipChangedListener(clipListener)
                if (userTracker != null && callback != null) {
                    val removeCb = findMethod(userTracker.javaClass, "removeCallback", 1)
                    removeCb?.invoke(userTracker, callback)
                }
                isRegistered = false
                module.log(Log.INFO, TAG, "Unregistered ClipboardOverlay listener")
            }.onFailure { err ->
                module.log(Log.ERROR, TAG, "Failed to unregister ClipboardListener", err)
            }
        }
    }

    private fun findMethod(cls: Class<*>, name: String, paramCount: Int): Method? {
        return cls.methods.firstOrNull { it.name == name && it.parameterTypes.size == paramCount }
            ?: cls.declaredMethods.firstOrNull { it.name == name && it.parameterTypes.size == paramCount }
                ?.apply { isAccessible = true }
    }

    private fun isEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(enabledKey, false) == true
    }.getOrDefault(false)

    companion object {
        private const val TAG = "OriginHooks/Clipboard"
        private const val IME_DISMISS_GRACE_MS = 900L

        private fun fieldOrNull(cls: Class<*>, name: String): Field? = runCatching {
            cls.getDeclaredField(name).apply { isAccessible = true }
        }.getOrNull()
    }
}
