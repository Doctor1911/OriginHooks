package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.PorterDuff
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.ImageView
import android.widget.TextView
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.util.Collections
import java.util.WeakHashMap

/**
 * Power Menu+ (OriginOS 5, 6 & 7):
 * - Repurposes the built-in "Update & Shutdown" slider in VivoShutdownActionDialog into a
 *   Soft Reboot slider (preserves kernel & Temp Root).
 * - Optional: place slider below Reboot, balance spacing, long-press Reboot icon to Soft Reboot,
 *   and hide the SOS / forced-restart hint.
 */
class PowerMenuHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_POWER_MENU_PLUS)
    private val hookedClasses = Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap<Class<*>, Boolean>()))
    @Volatile private var cleanedUp = false

    private fun isEnabled(): Boolean = runCatching {
        val prefs = prefsProvider()
        HookPreferences.isPowerMenuFeatureEnabled(prefs) &&
            HookPreferences.resolvePowerMenuStyle(prefs) == HookPreferences.POWER_MENU_STYLE_PLUS
    }.getOrDefault(false)

    private fun isSliderEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(HookPreferences.KEY_POWER_SLIDER_ENABLED, true) ?: true
    }.getOrDefault(true)

    private fun getSliderText(): String = runCatching {
        prefsProvider()?.getString(
            HookPreferences.KEY_POWER_SLIDER_TEXT,
            HookPreferences.DEFAULT_POWER_SLIDER_TEXT,
        )?.takeIf { it.isNotBlank() } ?: HookPreferences.DEFAULT_POWER_SLIDER_TEXT
    }.getOrDefault(HookPreferences.DEFAULT_POWER_SLIDER_TEXT)

    private fun isSliderBelowReboot(): Boolean = runCatching {
        prefsProvider()?.getBoolean(HookPreferences.KEY_POWER_SLIDER_BELOW_REBOOT, false) ?: false
    }.getOrDefault(false)

    private fun isSpacingEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(HookPreferences.KEY_POWER_SPACING_ENABLED, true) ?: true
    }.getOrDefault(true)

    private fun isLongPressEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(HookPreferences.KEY_POWER_LONG_PRESS_ENABLED, true) ?: true
    }.getOrDefault(true)

    private fun isHideSosEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(HookPreferences.KEY_POWER_HIDE_SOS, false) ?: false
    }.getOrDefault(false)

    fun install(classLoader: ClassLoader) {
        val dialogCls = runCatching {
            Class.forName(TARGET_DIALOG_CLASS, false, classLoader)
        }.getOrNull() ?: return
        hookShutdownDialog(dialogCls)
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_AOSP_POWER_MENU) ||
            key == HookPreferences.KEY_POWER_AOSP_MENU_ENABLED ||
            key == HookPreferences.KEY_POWER_MENU_STYLE
        ) {
            module.log(Log.INFO, TAG, "Power menu config updated (enabled=${isEnabled()})")
        }
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        hookedClasses.clear()
    }

    private fun hookShutdownDialog(cls: Class<*>) {
        if (!hookedClasses.add(cls)) return
        var hooked = 0

        runCatching {
            val mEnter = cls.getDeclaredMethod("enterAnimator")
            mEnter.isAccessible = true
            module.hook(mEnter)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (cleanedUp) return@intercept chain.proceed()
                    val active = isEnabled()
                    val dialog = chain.thisObject
                    val sliderOn = if (active) isSliderEnabled() else false
                    if (active) {
                        hideSosIfAsked(dialog)
                        hideBottomTexts(dialog, getObjField(dialog, "mRootView") as? View)
                        setBoolField(dialog, "mShowUpdate", sliderOn)
                    }
                    val res = chain.proceed()
                    if (active && sliderOn && dialog != null) {
                        schedulePostEnterTextGuard(dialog)
                    }
                    res
                }
            hooked++
        }

        runCatching {
            val mInit = cls.getDeclaredMethod("initDialogView")
            mInit.isAccessible = true
            module.hook(mInit)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val res = chain.proceed()
                    if (!cleanedUp && isEnabled()) {
                        applyDialogCustomizations(chain.thisObject)
                    }
                    res
                }
            hooked++
        }

        runCatching {
            val mUpdate = cls.getDeclaredMethod("updateAndShutdown")
            mUpdate.isAccessible = true
            module.hook(mUpdate)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (!cleanedUp && isEnabled() && isSliderEnabled()) {
                        val dialog = chain.thisObject as? Dialog
                        val ctx = dialog?.context
                        runCatching { dialog?.dismiss() }
                        executeSoftReboot(ctx)
                        return@intercept null
                    }
                    chain.proceed()
                }
            hooked++
        }

        if (hooked > 0) {
            module.log(Log.INFO, TAG, "Hooked VivoShutdownActionDialog ($hooked)")
        }
    }

    private fun applyDialogCustomizations(dialogObj: Any?) {
        if (dialogObj == null) return
        val sliderOn = isSliderEnabled()
        val longPressOn = isLongPressEnabled()
        val sliderText = getSliderText()
        val belowReboot = isSliderBelowReboot()
        val spacingOn = isSpacingEnabled()
        val hideSos = isHideSosEnabled()

        val rootView = getObjField(dialogObj, "mRootView") as? View
        hideSosIfAsked(dialogObj)
        hideBottomTexts(dialogObj, rootView)

        if (!sliderOn) {
            (getObjField(dialogObj, "mUpdateRoot") as? View)?.visibility = View.GONE
            resolveUpdateDesc(dialogObj, rootView)?.visibility = View.GONE
        } else {
            val updateDesc = resolveUpdateDesc(dialogObj, rootView)
            val rebootDesc = resolveRebootDesc(dialogObj, rootView)
            updateDesc?.text = sliderText
            // OriginOS 7 adds VivoSweepLightTextView (mAboutToUpdateView) inside mUpdateRoot,
            // shown while sliding right; replace its "About to update and power off" text too.
            resolveAboutToUpdateView(dialogObj, rootView)?.text = sliderText
            tintUpdateIcon(getObjField(dialogObj, "mUpdateImageView"))

            val updateRoot = getObjField(dialogObj, "mUpdateRoot") as? View
            val shutdownRoot = getObjField(dialogObj, "mShutdownRoot") as? View
            val rebootRoot = getObjField(dialogObj, "mRebootRoot") as? View
            if (rootView != null && updateRoot != null && shutdownRoot != null && rebootRoot != null) {
                rootView.viewTreeObserver.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
                    override fun onGlobalLayout() {
                        hideBottomTexts(dialogObj, rootView)
                        val sosRoot = findByName(rootView, "vivo_sos_view_root")
                        if (hideSos && sosRoot != null && sosRoot.visibility != View.GONE) {
                            sosRoot.visibility = View.GONE
                        }
                        if (shutdownRoot.height <= 0 || rebootRoot.height <= 0 || updateRoot.height <= 0) {
                            return
                        }
                        val gap = rebootRoot.top - shutdownRoot.bottom
                        val descInsideRoot = updateDesc != null && isDescendantOf(updateDesc, updateRoot)
                        if (belowReboot) {
                            val effectiveGap = if (sosRoot == null || sosRoot.visibility != View.VISIBLE || sosRoot.height <= 0) {
                                gap
                            } else {
                                val avail = (sosRoot.top - rebootRoot.bottom) - updateRoot.height
                                val minPad = updateRoot.height / 10
                                if (avail < gap + minPad) maxOf(minPad, avail / 2) else gap
                            }
                            val ty = ((rebootRoot.bottom + effectiveGap) - updateRoot.top).toFloat()
                            updateRoot.translationY = ty
                            if (updateDesc != null && !descInsideRoot) {
                                updateDesc.translationY = ty
                            }
                        } else if (spacingOn) {
                            val ty = ((shutdownRoot.top - updateRoot.bottom) - gap).toFloat()
                            if (ty > 0f) {
                                updateRoot.translationY = ty
                                if (updateDesc != null && !descInsideRoot) {
                                    updateDesc.translationY = ty
                                }
                            }
                        }
                        if (updateDesc != null && !descInsideRoot) {
                            ensureDescAboveRoot(updateDesc, updateRoot, rebootDesc)
                        }
                        if (sosRoot != null && sosRoot.visibility == View.VISIBLE && updateRoot.visibility == View.VISIBLE) {
                            val pushY = ((gap / 4f) + (updateRoot.translationY + updateRoot.bottom)) - sosRoot.top
                            sosRoot.translationY = maxOf(0f, pushY)
                        }
                    }
                })
            }
        }

        if (longPressOn) {
            val rebootIcon = getObjField(dialogObj, "mRebootImageView") as? View
            rebootIcon?.setOnLongClickListener { v ->
                executeSoftReboot(v.context)
                true
            }
        }
    }

    private fun resolveUpdateDesc(dialogObj: Any?, rootView: View?): TextView? =
        (getObjField(dialogObj, "mUpdateDesc") as? TextView)
            ?: (findByName(rootView, "vivo_update_view_description") as? TextView)

    private fun resolveRebootDesc(dialogObj: Any?, rootView: View?): TextView? =
        (getObjField(dialogObj, "mRebootDesc") as? TextView)
            ?: (findByName(rootView, "vivo_reboot_view_description") as? TextView)

    private fun resolveAboutToUpdateView(dialogObj: Any?, rootView: View?): TextView? =
        (getObjField(dialogObj, "mAboutToUpdateView") as? TextView)
            ?: (findByName(rootView, "vivo_about_to_update_view") as? TextView)

    private fun tintUpdateIcon(updateIconObj: Any?) {
        if (updateIconObj == null) return
        @Suppress("DEPRECATION")
        when (updateIconObj) {
            // OriginOS 5 & 6: mUpdateImageView is a direct ImageView
            is ImageView -> updateIconObj.setColorFilter(SOFT_REBOOT_TINT, PorterDuff.Mode.SRC_ATOP)
            // OriginOS 7: mUpdateImageView is VivoSlideAnimFrameLayout containing CircleBgView + LottieAnimationView
            is ViewGroup -> {
                val lottie = getObjField(updateIconObj, "mLottieAnimationView") as? ImageView
                    ?: findFirstImageView(updateIconObj)
                lottie?.setColorFilter(SOFT_REBOOT_TINT, PorterDuff.Mode.SRC_ATOP)
            }
        }
    }

    private fun findFirstImageView(group: ViewGroup): ImageView? {
        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i)
            if (child is ImageView) return child
            if (child is ViewGroup) findFirstImageView(child)?.let { return it }
        }
        return null
    }

    private fun isDescendantOf(child: View, ancestor: View): Boolean {
        var cur = child.parent
        while (cur is View) {
            if (cur === ancestor) return true
            cur = cur.parent
        }
        return false
    }

    private fun ensureDescAboveRoot(desc: TextView, root: View, rebootDesc: TextView?) {
        val targetZ = maxOf(root.z, rebootDesc?.z ?: 0f)
        if (desc.z <= root.z && Build.VERSION.SDK_INT >= 36) {
            // Keep sibling description text strictly in front of OS 7 Liquid Glass material
            // without exceeding the exclude-area dim overlay when sliding other pills.
            desc.translationZ = (targetZ - desc.elevation) + 0.5f
        }
    }

    private fun schedulePostEnterTextGuard(dialogObj: Any) {
        val rootView = getObjField(dialogObj, "mRootView") as? View ?: return
        val sliderText = getSliderText()
        val checkTask = Runnable {
            if (!rootView.isAttachedToWindow) return@Runnable
            val updateRoot = getObjField(dialogObj, "mUpdateRoot") as? View ?: return@Runnable
            val updateDesc = resolveUpdateDesc(dialogObj, rootView) ?: return@Runnable
            val rebootDesc = resolveRebootDesc(dialogObj, rootView)
            if (updateRoot.visibility != View.VISIBLE) return@Runnable

            if (updateDesc.text?.toString() != sliderText) {
                updateDesc.text = sliderText
            }
            resolveAboutToUpdateView(dialogObj, rootView)?.let { about ->
                if (about.text?.toString() != sliderText) about.text = sliderText
            }
            if (updateDesc.visibility != View.VISIBLE) {
                updateDesc.visibility = View.VISIBLE
            }
            if (rebootDesc != null) {
                if (updateDesc.currentTextColor != rebootDesc.currentTextColor) {
                    updateDesc.setTextColor(rebootDesc.currentTextColor)
                }
                if (updateDesc.alpha < 0.5f && rebootDesc.alpha >= 0.8f) {
                    updateDesc.alpha = rebootDesc.alpha
                }
            } else if (updateDesc.alpha < 0.1f) {
                updateDesc.alpha = 1.0f
            }
            if (!isDescendantOf(updateDesc, updateRoot)) {
                ensureDescAboveRoot(updateDesc, updateRoot, rebootDesc)
            }
        }
        // OS 7 enter animation: 250ms translateX + 167ms delay + 250ms alpha fade = 667ms
        rootView.postDelayed(checkTask, 520L)
        rootView.postDelayed(checkTask, 900L)
    }

    private fun hideSosIfAsked(dialogObj: Any?) {
        if (!isHideSosEnabled() || dialogObj == null) return
        runCatching {
            val rootView = getObjField(dialogObj, "mRootView") as? View
            findByName(rootView, "vivo_sos_view_root")?.visibility = View.GONE
            hideBottomTexts(dialogObj, rootView)
        }
    }

    private fun hideBottomTexts(dialogObj: Any?, rootView: View?) {
        runCatching {
            findByName(rootView, "vivo_forced_restart")?.visibility = View.GONE
            findByName(rootView, "vivo_forced_restart_desc")?.visibility = View.GONE
            findByName(rootView, "vivo_sos_view_description")?.visibility = View.GONE
            (getObjField(dialogObj, "mForcedRestartRoot") as? View)?.visibility = View.GONE
            (getObjField(dialogObj, "mForcedRestartDesc") as? View)?.visibility = View.GONE
            (getObjField(dialogObj, "mSosDesc") as? View)?.visibility = View.GONE
        }
    }

    private fun executeSoftReboot(context: Context?) {
        Thread {
            val ctx = context ?: resolveAppContext()
            if (ctx != null) {
                runCatching {
                    val intent = Intent(ACTION_SOFT_REBOOT).apply {
                        addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                    }
                    ctx.sendBroadcast(intent)
                    module.log(Log.INFO, TAG, "Dispatched ACTION_SOFT_REBOOT broadcast")
                }.onFailure { err ->
                    module.log(Log.WARN, TAG, "Soft reboot broadcast failed: ${err.message}")
                }
            }
            // Give system_server receiver time to restart userspace cleanly.
            runCatching { Thread.sleep(600L) }
            // Non-root fallback if system_server scope wasn't active.
            if (ctx != null) {
                runCatching {
                    val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
                    pm?.reboot("userspace")
                }
            }
        }.start()
    }

    @SuppressLint("PrivateApi")
    private fun resolveAppContext(): Context? = runCatching {
        val at = Class.forName("android.app.ActivityThread")
        val cur = at.getMethod("currentActivityThread").invoke(null)
        at.getMethod("getApplication").invoke(cur) as? Context
    }.getOrNull()

    private fun findByName(view: View?, name: String): View? {
        if (view == null) return null
        val pkgs = arrayOf(
            view.context.packageName,
            FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN,
            FeatureRegistry.PKG_SYSTEMUI,
        )
        for (pkg in pkgs) {
            val id = runCatching { view.resources.getIdentifier(name, "id", pkg) }.getOrDefault(0)
            if (id != 0) {
                view.findViewById<View>(id)?.let { return it }
            }
        }
        if (view.id != View.NO_ID) {
            val entry = runCatching { view.resources.getResourceEntryName(view.id) }.getOrNull()
            if (entry == name) return view
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findByName(view.getChildAt(i), name)?.let { return it }
            }
        }
        return null
    }

    private fun findField(cls: Class<*>, name: String): Field? {
        var cur: Class<*>? = cls
        while (cur != null) {
            runCatching {
                return cur.getDeclaredField(name).apply { isAccessible = true }
            }
            cur = cur.superclass
        }
        return null
    }

    private fun getObjField(target: Any?, name: String): Any? {
        if (target == null) return null
        return runCatching { findField(target.javaClass, name)?.get(target) }.getOrNull()
    }

    private fun setBoolField(target: Any?, name: String, value: Boolean) {
        if (target == null) return
        runCatching { findField(target.javaClass, name)?.setBoolean(target, value) }
    }

    companion object {
        private const val TAG = "OriginHooks/PowerMenu"
        private const val TARGET_DIALOG_CLASS =
            "com.vivo.systemuiplugin.systemui.statusbar.globalactions.VivoShutdownActionDialog"
        const val ACTION_SOFT_REBOOT = "io.github.doctor1911.originhooks.ACTION_SOFT_REBOOT"
        private const val SOFT_REBOOT_TINT = 0xFF38BDF8.toInt()
    }
}

/**
 * Companion system_server hook for [PowerMenuHook]: receives [PowerMenuHook.ACTION_SOFT_REBOOT]
 * (protected by STATUS_BAR_SERVICE permission) and cleanly restarts system_server / userspace
 * while keeping the kernel and Temp Root intact.
 */
class SoftRebootFrameworkHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_POWER_MENU_PLUS)
    @Volatile
    private var cleanedUp: Boolean = false
    @Volatile
    private var registeredContext: Context? = null
    @Volatile
    private var receiver: BroadcastReceiver? = null

    private fun isEnabled(): Boolean = runCatching {
        // Active for BOTH Power Menu+ and AOSP Power Menu (which also replaces Emergency with Soft Reboot).
        HookPreferences.isPowerMenuFeatureEnabled(prefsProvider())
    }.getOrDefault(false)

    fun install(classLoader: ClassLoader) {
        if (cleanedUp) return
        tryRegister(resolveFrameworkContext())
        var hooked = 0

        runCatching {
            val ams = Class.forName("com.android.server.am.ActivityManagerService", false, classLoader)
            for (m in ams.declaredMethods) {
                if (m.name == "systemReady") {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            val ctx = runCatching {
                                val f = ams.getDeclaredField("mContext").apply { isAccessible = true }
                                f.get(chain.thisObject) as? Context
                            }.getOrNull()
                            if (!cleanedUp) tryRegister(ctx)
                            res
                        }
                    hooked++
                }
            }
        }

        runCatching {
            val pwm = Class.forName("com.android.server.policy.PhoneWindowManager", false, classLoader)
            for (m in pwm.declaredMethods) {
                if (m.name == "init" && m.parameterTypes.isNotEmpty() && m.parameterTypes[0] == Context::class.java) {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (!cleanedUp) tryRegister(chain.getArg(0) as? Context)
                            res
                        }
                    hooked++
                }
            }
        }

        if (hooked > 0 || receiver != null) {
            module.log(Log.INFO, TAG, "SoftRebootFrameworkHook installed (hooks=$hooked, rx=${receiver != null})")
        }
    }

    @Synchronized
    private fun tryRegister(context: Context?) {
        if (cleanedUp || receiver != null || context == null) return
        val rx = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (cleanedUp) return
                if (intent?.action != PowerMenuHook.ACTION_SOFT_REBOOT) return
                if (!isEnabled()) return
                module.log(Log.INFO, TAG, "Received ACTION_SOFT_REBOOT in system_server, restarting userspace...")
                Thread {
                    runCatching { Thread.sleep(100L) }
                    Process.killProcess(Process.myPid())
                    System.exit(0)
                }.start()
            }
        }
        val filter = IntentFilter(PowerMenuHook.ACTION_SOFT_REBOOT)
        val ok = runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                context.registerReceiver(
                    rx,
                    filter,
                    "android.permission.STATUS_BAR_SERVICE",
                    null,
                    Context.RECEIVER_EXPORTED,
                )
            } else {
                @Suppress("DEPRECATION")
                context.registerReceiver(rx, filter, "android.permission.STATUS_BAR_SERVICE", null)
            }
            true
        }.getOrDefault(false)
        if (ok) {
            receiver = rx
            registeredContext = context
            module.log(Log.INFO, TAG, "Registered ACTION_SOFT_REBOOT receiver in system_server")
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_AOSP_POWER_MENU) ||
            key == HookPreferences.KEY_POWER_AOSP_MENU_ENABLED ||
            key == HookPreferences.KEY_POWER_MENU_STYLE
        ) {
            tryRegister(resolveFrameworkContext())
        }
    }

    @Synchronized
    fun cleanupForHotReload() {
        cleanedUp = true
        val ctx = registeredContext
        val rx = receiver
        registeredContext = null
        receiver = null
        if (ctx != null && rx != null) {
            runCatching { ctx.unregisterReceiver(rx) }
        }
    }

    @SuppressLint("PrivateApi")
    private fun resolveFrameworkContext(): Context? = runCatching {
        val at = Class.forName("android.app.ActivityThread")
        val cur = at.getMethod("currentActivityThread").invoke(null)
        at.getMethod("getSystemContext").invoke(cur) as? Context
    }.getOrNull()

    companion object {
        private const val TAG = "OriginHooks/PowerMenu"
    }
}
