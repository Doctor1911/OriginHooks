package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.Collections
import java.util.Locale
import java.util.WeakHashMap

/**
 * Android (AOSP) power menu (OriginOS 5 / 6 / 7, live toggle without restarting SystemUI).
 *
 * - Intercepts `GlobalActionsComponent.handleShowGlobalActionsMenu()` to open stock AOSP
 *   `GlobalActionsImpl.showGlobalActions(this)` when enabled, falling back cleanly to Vivo's
 *   power menu when disabled.
 * - Centers `ActionsDialogLite` on screen (overriding Vivo `VDialog`'s `Gravity.BOTTOM`).
 * - Replaces the red Emergency button with a TempRoot-safe Soft Reboot action (dispatches
 *   [PowerMenuHook.ACTION_SOFT_REBOOT] to `SoftRebootFrameworkHook`).
 * - Replaces `LockDownAction` (which triggers `requireStrongAuth` and blocks fingerprint/face)
 *   with a normal screen lock (`PowerManager.goToSleep`) so biometrics keep working.
 */
class AospPowerMenuHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val masterEnabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_POWER_MENU_PLUS)
    private val legacyAospEnabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_AOSP_POWER_MENU)
    private val aospStyleKey = HookPreferences.KEY_POWER_AOSP_MENU_ENABLED
    private val mainHandler = Handler(Looper.getMainLooper())
    private val aospInstances = WeakHashMap<Any, Any>()

    @Volatile private var enabled: Boolean = false
    @Volatile private var cleanedUp: Boolean = false

    fun install(classLoader: ClassLoader) {
        cleanedUp = false
        activeInstance = this
        reloadConfig()

        val cls = runCatching { Class.forName(GLOBAL_ACTIONS_COMPONENT, false, classLoader) }.getOrNull()
        if (cls == null) {
            module.log(Log.WARN, TAG, "CLASS_MISSING $GLOBAL_ACTIONS_COMPONENT")
            return
        }

        val methods = cls.declaredMethods.filter {
            it.name == "handleShowGlobalActionsMenu" || it.name == "handleShowOrHideGlobalActionsMenu"
        }
        if (methods.isEmpty()) {
            module.log(Log.WARN, TAG, "UNSUPPORTED_SIGNATURE $GLOBAL_ACTIONS_COMPONENT#handleShow*GlobalActionsMenu")
            return
        }

        var hooked = 0
        for (method in methods) {
            if (!hookedMethods.add(method)) continue
            val isToggleEntry = method.name == "handleShowOrHideGlobalActionsMenu"
            runCatching {
                method.isAccessible = true
                module.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val inst = activeInstance
                        if (inst == null || inst.cleanedUp || !inst.enabled) {
                            return@intercept chain.proceed()
                        }
                        val component = chain.thisObject ?: return@intercept chain.proceed()
                        if (inst.showAospGlobalActions(component, preferToggle = isToggleEntry)) {
                            null
                        } else {
                            chain.proceed()
                        }
                    }
                hooked++
            }.onFailure {
                module.log(Log.WARN, TAG, "HOOK_ERROR ${method.name}: ${it.message}")
            }
        }

        val dialogHooks = installDialogEnhancements(classLoader)
        module.log(
            Log.INFO,
            TAG,
            "AOSP power menu live hook installed (entryHooks=$hooked, dialogHooks=$dialogHooks, enabled=$enabled)",
        )
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key == null ||
            key == masterEnabledKey ||
            key == legacyAospEnabledKey ||
            key == aospStyleKey ||
            key == HookPreferences.KEY_POWER_MENU_STYLE
        ) {
            val wasEnabled = enabled
            reloadConfig()
            if (wasEnabled && !enabled) {
                destroyCachedAospInstances()
            }
            module.log(Log.INFO, TAG, "AOSP power menu config updated (enabled=$enabled)")
        }
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        enabled = false
        mainHandler.removeCallbacksAndMessages(null)
        destroyCachedAospInstances()
        if (activeInstance === this) {
            activeInstance = null
        }
    }

    private fun reloadConfig() {
        if (cleanedUp) {
            enabled = false
            return
        }
        val prefs = runCatching { prefsProvider() }.getOrNull()
        enabled = HookPreferences.isPowerMenuFeatureEnabled(prefs) &&
            HookPreferences.resolvePowerMenuStyle(prefs) == HookPreferences.POWER_MENU_STYLE_AOSP
    }

    /* ------------------------------------------------------------------------------------ */
    /* Dialog centering, Soft Reboot button (replacing Emergency), and normal Lock Now      */
    /* ------------------------------------------------------------------------------------ */

    private fun installDialogEnhancements(cl: ClassLoader): Int {
        var count = 0
        count += hookActionsDialogCentering(cl)
        count += hookEmergencyToSoftReboot(cl)
        count += hookLockDownNormalSleep(cl)
        return count
    }

    private fun hookActionsDialogCentering(cl: ClassLoader): Int {
        var count = 0

        // OS 5 / OS 6: ActionsDialogLite extends SystemUIDialog directly
        val dlgCls = runCatching { Class.forName(ACTIONS_DIALOG_LITE, false, cl) }.getOrNull()
        if (dlgCls != null) {
            for (name in arrayOf("onCreate", "show")) {
                val candidates = dlgCls.declaredMethods.filter { m ->
                    m.name == name && (
                        (name == "onCreate" && m.parameterCount == 1 && m.parameterTypes[0] == Bundle::class.java) ||
                            (name == "show" && m.parameterCount == 0)
                        )
                }
                for (m in candidates) {
                    if (!hookedMethods.add(m)) continue
                    runCatching {
                        m.isAccessible = true
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val res = chain.proceed()
                                val inst = activeInstance
                                val dialog = chain.thisObject as? Dialog
                                if (inst != null && !inst.cleanedUp && inst.enabled && dialog != null) {
                                    inst.centerActionsDialog(dialog, clearWindowAnim = (name == "onCreate"))
                                }
                                res
                            }
                        count++
                    }.onFailure { module.log(Log.WARN, TAG, "HOOK_ERROR ActionsDialogLite.$name: ${it.message}") }
                }
            }
        }

        // OS 7 (Android 17): refactored into ActionsDialogLiteDelegate wrapping SystemUIDialog mCurrentDialog.
        // Hook onCreate + onStart (both run synchronously inside mCurrentDialog.show() before
        // ActionsDialogLiteDelegate.startAnimation() begins fading dimAmount).
        val delegateCls = runCatching { Class.forName(ACTIONS_DIALOG_LITE_DELEGATE, false, cl) }.getOrNull()
        if (delegateCls != null) {
            for (m in delegateCls.declaredMethods) {
                val isOnCreate = m.name == "onCreate" && m.parameterCount == 2 &&
                    Dialog::class.java.isAssignableFrom(m.parameterTypes[0]) &&
                    m.parameterTypes[1] == Bundle::class.java
                val isOnStart = m.name == "onStart" && m.parameterCount == 1 &&
                    Dialog::class.java.isAssignableFrom(m.parameterTypes[0])
                if (!isOnCreate && !isOnStart) continue
                if (!hookedMethods.add(m)) continue
                runCatching {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            val inst = activeInstance
                            val delegate = chain.thisObject
                            val dialog = chain.getArg(0) as? Dialog
                            if (inst != null && !inst.cleanedUp && inst.enabled && delegate != null && dialog != null) {
                                inst.centerActionsDialog(dialog, clearWindowAnim = isOnCreate)
                                if (isOnCreate) {
                                    inst.syncDelegateDimAmount(delegate, dialog)
                                }
                            }
                            res
                        }
                    count++
                }.onFailure {
                    module.log(Log.WARN, TAG, "HOOK_ERROR ActionsDialogLiteDelegate.${m.name}: ${it.message}")
                }
            }
        }

        return count
    }

    private fun syncDelegateDimAmount(delegate: Any, dialog: Dialog) {
        runCatching {
            val dim = dialog.window?.attributes?.dimAmount ?: return
            val f = findField(delegate.javaClass, "mInitialWindowDimAmount") ?: return
            if (f.type == Float::class.javaPrimitiveType) {
                f.setFloat(delegate, dim)
            }
        }
    }

    private fun centerActionsDialog(dialog: Dialog, clearWindowAnim: Boolean) {
        runCatching {
            val win = dialog.window ?: return
            win.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            win.setGravity(Gravity.CENTER)
            win.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            win.decorView.setPadding(0, 0, 0, 0)
            val lp = win.attributes
            lp.gravity = Gravity.CENTER
            lp.y = 0
            lp.verticalMargin = 0f
            lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_DIM_BEHIND
            if (lp.dimAmount < 0.45f) {
                lp.dimAmount = 0.60f
            }
            if (clearWindowAnim) {
                lp.windowAnimations = 0
            }
            win.attributes = lp

            // Ensure VDialog's content wrapper expands to full window so ConstraintLayout centers the card
            var cur: View? = dialog.findViewById(android.R.id.content)
            val decor = win.decorView
            var hops = 0
            while (cur != null && cur !== decor && hops < 6) {
                cur.setPadding(0, 0, 0, 0)
                val vlp = cur.layoutParams
                if (vlp != null && (vlp.width != ViewGroup.LayoutParams.MATCH_PARENT || vlp.height != ViewGroup.LayoutParams.MATCH_PARENT)) {
                    vlp.width = ViewGroup.LayoutParams.MATCH_PARENT
                    vlp.height = ViewGroup.LayoutParams.MATCH_PARENT
                    cur.layoutParams = vlp
                }
                cur = cur.parent as? View
                hops++
            }
        }.onFailure { module.log(Log.WARN, TAG, "centerActionsDialog failed: ${it.message}") }
    }

    private fun hookEmergencyToSoftReboot(cl: ClassLoader): Int {
        var count = 0

        // 1. Restyle EmergencyAction tile -> Soft Reboot tile (matching dark Material You circle)
        val emergencyBase = runCatching { Class.forName(EMERGENCY_ACTION, false, cl) }.getOrNull()
        val createMethod = emergencyBase?.declaredMethods?.firstOrNull { m ->
            m.name == "create" &&
                m.parameterCount == 4 &&
                m.parameterTypes[0] == Context::class.java &&
                m.parameterTypes[1] == View::class.java &&
                m.parameterTypes[2] == ViewGroup::class.java &&
                m.parameterTypes[3] == LayoutInflater::class.java
        }
        if (createMethod != null && hookedMethods.add(createMethod)) {
            runCatching {
                createMethod.isAccessible = true
                module.hook(createMethod)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val view = chain.proceed() as? View
                        val inst = activeInstance
                        val ctx = chain.getArg(0) as? Context
                        if (inst != null && !inst.cleanedUp && inst.enabled && view != null && ctx != null) {
                            inst.restyleEmergencyAsSoftReboot(ctx, view)
                        }
                        view
                    }
                count++
            }.onFailure { module.log(Log.WARN, TAG, "HOOK_ERROR EmergencyAction.create: ${it.message}") }
        }

        // 2. Intercept press on both EmergencyAffordanceAction and EmergencyDialerAction
        for (actionClsName in arrayOf(EMERGENCY_AFFORDANCE_ACTION, EMERGENCY_DIALER_ACTION)) {
            val actionCls = runCatching { Class.forName(actionClsName, false, cl) }.getOrNull()
                ?: continue
            val onPress = actionCls.declaredMethods.firstOrNull { it.name == "onPress" && it.parameterCount == 0 }
                ?: continue
            if (!hookedMethods.add(onPress)) continue
            runCatching {
                onPress.isAccessible = true
                module.hook(onPress)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val inst = activeInstance
                        if (inst == null || inst.cleanedUp || !inst.enabled) {
                            return@intercept chain.proceed()
                        }
                        val actionObj = chain.thisObject
                        val ctx = inst.extractOuterContext(actionObj) ?: inst.resolveAppContext()
                        inst.dismissEnclosingDialog(actionObj)
                        inst.executeSoftReboot(ctx)
                        null
                    }
                count++
            }.onFailure { module.log(Log.WARN, TAG, "HOOK_ERROR $actionClsName.onPress: ${it.message}") }
        }
        return count
    }

    private fun restyleEmergencyAsSoftReboot(ctx: Context, itemView: View) {
        runCatching {
            val textColor = resolveColorByName(ctx, "global_actions_lite_text", DEFAULT_TEXT_COLOR)
            val buttonBg = resolveColorByName(ctx, "global_actions_lite_button_background", DEFAULT_BUTTON_BG)

            val tv = itemView.findViewById<TextView>(android.R.id.message)
            if (tv != null) {
                tv.text = resolveSoftRebootLabel(ctx)
                tv.setTextColor(textColor)
                tv.isSelected = true
            }

            val iv = itemView.findViewById<ImageView>(android.R.id.icon)
            if (iv != null) {
                iv.setImageDrawable(SoftRebootIconDrawable(SOFT_REBOOT_ICON_COLOR))
                iv.imageTintList = null
                iv.clearColorFilter()
                iv.backgroundTintList = ColorStateList.valueOf(buttonBg)
            }
            itemView.backgroundTintList = null
        }.onFailure { module.log(Log.WARN, TAG, "restyleEmergencyAsSoftReboot failed: ${it.message}") }
    }

    private fun hookLockDownNormalSleep(cl: ClassLoader): Int {
        val lockCls = runCatching { Class.forName(LOCKDOWN_ACTION, false, cl) }.getOrNull()
            ?: return 0
        val onPress = lockCls.declaredMethods.firstOrNull { it.name == "onPress" && it.parameterCount == 0 }
            ?: return 0
        if (!hookedMethods.add(onPress)) return 0
        return runCatching {
            onPress.isAccessible = true
            module.hook(onPress)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val inst = activeInstance
                    if (inst == null || inst.cleanedUp || !inst.enabled) {
                        return@intercept chain.proceed()
                    }
                    val actionObj = chain.thisObject
                    val ctx = inst.extractOuterContext(actionObj) ?: inst.resolveAppContext()
                    inst.dismissEnclosingDialog(actionObj)
                    inst.lockScreenKeepingBiometrics(actionObj, ctx)
                    null
                }
            1
        }.onFailure { module.log(Log.WARN, TAG, "HOOK_ERROR LockDownAction.onPress: ${it.message}") }.getOrDefault(0)
    }

    /**
     * Locks/sleeps the screen without calling `LockPatternUtils.requireStrongAuth(USER_LOCKDOWN)`,
     * so fingerprint & face unlock remain usable.
     */
    private fun lockScreenKeepingBiometrics(actionObj: Any?, ctx: Context?) {
        val slept = runCatching {
            val pm = ctx?.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return@runCatching false
            val now = SystemClock.uptimeMillis()
            val m1 = runCatching {
                PowerManager::class.java.getMethod("goToSleep", Long::class.javaPrimitiveType)
            }.getOrNull()
            if (m1 != null) {
                m1.invoke(pm, now)
                return@runCatching true
            }
            val m3 = runCatching {
                PowerManager::class.java.getMethod(
                    "goToSleep",
                    Long::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                )
            }.getOrNull()
            if (m3 != null) {
                m3.invoke(pm, now, 0, 0)
                return@runCatching true
            }
            false
        }.getOrDefault(false)

        if (slept) {
            module.log(Log.INFO, TAG, "Locked screen normally (biometrics preserved)")
            return
        }

        // Fallback: call IWindowManager.lockNow(null) directly without requireStrongAuth
        runCatching {
            val outer = extractOuterDialogLite(actionObj) ?: return
            val wm = findField(outer.javaClass, "mIWindowManager")?.get(outer) ?: return
            wm.javaClass.getMethod("lockNow", Bundle::class.java).invoke(wm, null)
            module.log(Log.INFO, TAG, "Locked screen via IWindowManager.lockNow (biometrics preserved)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "lockScreenKeepingBiometrics fallback failed: ${err.message}")
        }
    }

    private fun executeSoftReboot(context: Context?) {
        Thread {
            val ctx = context ?: resolveAppContext()
            if (ctx != null) {
                runCatching {
                    val intent = Intent(PowerMenuHook.ACTION_SOFT_REBOOT).apply {
                        addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                    }
                    ctx.sendBroadcast(intent)
                    module.log(Log.INFO, TAG, "Dispatched ACTION_SOFT_REBOOT from AOSP power menu")
                }.onFailure { err ->
                    module.log(Log.WARN, TAG, "Soft reboot broadcast failed: ${err.message}")
                }
            }
            runCatching { Thread.sleep(600L) }
            if (ctx != null) {
                runCatching {
                    val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
                    pm?.reboot("userspace")
                }
            }
        }.start()
    }

    private fun extractOuterDialogLite(actionObj: Any?): Any? {
        if (actionObj == null) return null
        return runCatching {
            var cur: Class<*>? = actionObj.javaClass
            while (cur != null && cur != Any::class.java) {
                for (f in cur.declaredFields) {
                    if (f.name.startsWith("this$") && f.type.name == GLOBAL_ACTIONS_DIALOG_LITE) {
                        f.isAccessible = true
                        return@runCatching f.get(actionObj)
                    }
                }
                cur = cur.superclass
            }
            null
        }.getOrNull()
    }

    private fun extractOuterContext(actionObj: Any?): Context? {
        val outer = extractOuterDialogLite(actionObj) ?: return null
        return runCatching {
            findField(outer.javaClass, "mContext")?.get(outer) as? Context
        }.getOrNull()
    }

    private fun dismissEnclosingDialog(actionObj: Any?) {
        val outer = extractOuterDialogLite(actionObj) ?: return
        // OS 5 / OS 6: mDialog
        val dialog = runCatching { findField(outer.javaClass, "mDialog")?.get(outer) as? Dialog }.getOrNull()
        if (dialog != null && dialog.isShowing) {
            runCatching { dialog.dismiss() }
            return
        }
        // OS 7 (Android 17): mDelegate (ActionsDialogLiteDelegate) -> dismiss() / mCurrentDialog
        val delegate = runCatching { findField(outer.javaClass, "mDelegate")?.get(outer) }.getOrNull() ?: return
        val dismissed = runCatching {
            val m = delegate.javaClass.getMethod("dismiss")
            m.invoke(delegate)
            true
        }.getOrDefault(false)
        if (!dismissed) {
            runCatching {
                val cur = findField(delegate.javaClass, "mCurrentDialog")?.get(delegate) as? Dialog
                if (cur != null && cur.isShowing) cur.dismiss()
            }
        }
    }

    private fun resolveColorByName(ctx: Context, name: String, fallback: Int): Int = runCatching {
        val id = ctx.resources.getIdentifier(name, "color", ctx.packageName)
        if (id != 0) ctx.getColor(id) else fallback
    }.getOrDefault(fallback)

    private fun resolveSoftRebootLabel(ctx: Context): String {
        val custom = runCatching {
            prefsProvider()?.getString(HookPreferences.KEY_POWER_SLIDER_TEXT, null)
        }.getOrNull()?.trim()
        if (!custom.isNullOrEmpty() && custom != HookPreferences.DEFAULT_POWER_SLIDER_TEXT) {
            return custom
        }
        val locale = runCatching { ctx.resources.configuration.locales[0] }.getOrNull()
            ?: Locale.getDefault()
        return when (locale.language.lowercase(Locale.US)) {
            "vi" -> "Khởi động lại mềm"
            "zh" -> if (locale.country.equals("TW", true) || locale.country.equals("HK", true)) {
                "軟重啟"
            } else {
                "软重启"
            }
            "ru" -> "Мягкая перезагрузка"
            "uk" -> "М'яке перезавантаження"
            "ja" -> "ソフト再起動"
            "ko" -> "소프트 재부팅"
            "es" -> "Reinicio suave"
            "pt" -> "Reinício rápido"
            "id" -> "Mulai ulang lunak"
            "th" -> "รีบูตแบบเร็ว"
            else -> "Soft Reboot"
        }
    }

    @SuppressLint("PrivateApi")
    private fun resolveAppContext(): Context? = runCatching {
        val at = Class.forName("android.app.ActivityThread")
        val cur = at.getMethod("currentActivityThread").invoke(null)
        at.getMethod("getApplication").invoke(cur) as? Context
    }.getOrNull()

    /* ------------------------------------------------------------------------------------ */
    /* Stock AOSP GlobalActionsImpl invocation                                              */
    /* ------------------------------------------------------------------------------------ */

    private fun showAospGlobalActions(component: Any, preferToggle: Boolean): Boolean {
        val impl = getOrCreateAospImpl(component) ?: return false
        return runCatching {
            val showMethod = findShowMethod(impl.javaClass, preferToggle)
                ?: error("show*GlobalActions(GlobalActionsManager) not found on ${impl.javaClass.name}")
            showMethod.invoke(impl, component)
            module.log(
                Log.INFO,
                TAG,
                "Opened stock AOSP power menu (${impl.javaClass.simpleName}.${showMethod.name})",
            )
            true
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "AOSP showGlobalActions failed, falling back to Vivo: ${err.message}")
            evictAndDestroy(component, impl)
        }.getOrDefault(false)
    }

    private fun getOrCreateAospImpl(component: Any): Any? {
        synchronized(aospInstances) {
            aospInstances[component]?.let { return it }
        }
        val created = runCatching {
            val providerField = findProviderField(component.javaClass)
                ?: error("mGlobalActionsProvider field not found on ${component.javaClass.name}")
            val provider = providerField.get(component)
                ?: error("mGlobalActionsProvider is null")
            val getMethod = provider.javaClass.getMethod("get")
            val instance = getMethod.invoke(provider)
                ?: error("mGlobalActionsProvider.get() returned null")
            if (instance.javaClass.name.contains("Vivo", ignoreCase = true)) {
                error("Provider returned Vivo implementation (${instance.javaClass.name})")
            }
            instance
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Failed to create AOSP GlobalActionsImpl: ${err.message}")
        }.getOrNull() ?: return null

        synchronized(aospInstances) {
            if (cleanedUp || !enabled) {
                destroyOnMain(created)
                return null
            }
            val existing = aospInstances[component]
            if (existing != null) {
                destroyOnMain(created)
                return existing
            }
            aospInstances[component] = created
        }
        return created
    }

    private fun evictAndDestroy(component: Any, impl: Any) {
        synchronized(aospInstances) {
            if (aospInstances[component] === impl) {
                aospInstances.remove(component)
            }
        }
        destroyOnMain(impl)
    }

    private fun destroyCachedAospInstances() {
        val snapshot: List<Any> = synchronized(aospInstances) {
            val list = aospInstances.values.toList()
            aospInstances.clear()
            list
        }
        for (impl in snapshot) {
            destroyOnMain(impl)
        }
    }

    private fun destroyOnMain(impl: Any) {
        val task = Runnable {
            runCatching {
                impl.javaClass.getMethod("destroy").invoke(impl)
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            task.run()
        } else {
            mainHandler.post(task)
        }
    }

    private fun findField(cls: Class<*>, name: String): Field? {
        var cur: Class<*>? = cls
        while (cur != null && cur != Any::class.java) {
            runCatching {
                return cur.getDeclaredField(name).apply { isAccessible = true }
            }
            cur = cur.superclass
        }
        return null
    }

    private fun findProviderField(cls: Class<*>): Field? {
        var cur: Class<*>? = cls
        while (cur != null && cur != Any::class.java) {
            runCatching { cur.getDeclaredField("mGlobalActionsProvider") }.getOrNull()?.let { f ->
                f.isAccessible = true
                return f
            }
            cur = cur.superclass
        }
        cur = cls
        while (cur != null && cur != Any::class.java) {
            for (f in cur.declaredFields) {
                val typeName = f.type.name
                if (typeName.contains("GlobalActionsImpl", ignoreCase = true) ||
                    (f.name.contains("GlobalActions", ignoreCase = true) &&
                        runCatching { f.type.getMethod("get") }.isSuccess)
                ) {
                    f.isAccessible = true
                    return f
                }
            }
            cur = cur.superclass
        }
        return null
    }

    private fun findShowMethod(cls: Class<*>, preferToggle: Boolean): Method? {
        val preferred = if (preferToggle) {
            arrayOf("showOrHideGlobalActions", "showGlobalActions")
        } else {
            arrayOf("showGlobalActions", "showOrHideGlobalActions")
        }
        for (targetName in preferred) {
            var cur: Class<*>? = cls
            while (cur != null && cur != Any::class.java) {
                for (m in cur.declaredMethods) {
                    if (m.name == targetName && m.parameterTypes.size == 1) {
                        m.isAccessible = true
                        return m
                    }
                }
                cur = cur.superclass
            }
        }
        return null
    }

    /** Crisp vector-drawn circular reload + lightning bolt icon for Soft Reboot. */
    private class SoftRebootIconDrawable(color: Int) : Drawable() {
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.FILL
        }
        private val arcRect = RectF()
        private val arrowPath = Path()
        private val boltPath = Path()

        override fun draw(canvas: Canvas) {
            val b = bounds
            val size = minOf(b.width(), b.height()).toFloat()
            if (size <= 0f) return
            val cx = b.exactCenterX()
            val cy = b.exactCenterY()
            val r = size * 0.36f
            strokePaint.strokeWidth = (size * 0.085f).coerceAtLeast(2f)

            // Open circular arrow sweeping clockwise from +30 deg by 290 deg -> ends at -40 deg (top-right)
            arcRect.set(cx - r, cy - r, cx + r, cy + r)
            canvas.drawArc(arcRect, 30f, 290f, false, strokePaint)

            // Tangential arrowhead at end angle (-40 deg) pointing clockwise
            val rad = Math.toRadians(-40.0)
            val rx = kotlin.math.cos(rad).toFloat()
            val ry = kotlin.math.sin(rad).toFloat()
            val tx = -ry
            val ty = rx
            val px = cx + r * rx
            val py = cy + r * ry
            val head = size * 0.145f
            arrowPath.reset()
            arrowPath.moveTo(px + tx * head * 0.62f, py + ty * head * 0.62f)
            arrowPath.lineTo(px - tx * head * 0.45f - rx * head * 0.62f, py - ty * head * 0.45f - ry * head * 0.62f)
            arrowPath.lineTo(px - tx * head * 0.45f + rx * head * 0.62f, py - ty * head * 0.45f + ry * head * 0.62f)
            arrowPath.close()
            canvas.drawPath(arrowPath, fillPaint)

            // Centered lightning bolt inside the ring (signifying Soft / Fast Reboot)
            val bw = size * 0.15f
            val bh = size * 0.22f
            boltPath.reset()
            boltPath.moveTo(cx + bw * 0.25f, cy - bh)
            boltPath.lineTo(cx - bw * 0.95f, cy + bh * 0.12f)
            boltPath.lineTo(cx - bw * 0.05f, cy + bh * 0.12f)
            boltPath.lineTo(cx - bw * 0.25f, cy + bh)
            boltPath.lineTo(cx + bw * 0.95f, cy - bh * 0.12f)
            boltPath.lineTo(cx + bw * 0.05f, cy - bh * 0.12f)
            boltPath.close()
            canvas.drawPath(boltPath, fillPaint)
        }

        override fun setAlpha(alpha: Int) {
            strokePaint.alpha = alpha
            fillPaint.alpha = alpha
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            strokePaint.colorFilter = colorFilter
            fillPaint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    companion object {
        private const val TAG = "OriginHooks/AospPowerMenu"
        private const val GLOBAL_ACTIONS_COMPONENT =
            "com.android.systemui.globalactions.GlobalActionsComponent"
        private const val GLOBAL_ACTIONS_DIALOG_LITE =
            "com.android.systemui.globalactions.GlobalActionsDialogLite"
        private const val ACTIONS_DIALOG_LITE =
            "com.android.systemui.globalactions.GlobalActionsDialogLite\$ActionsDialogLite"
        private const val ACTIONS_DIALOG_LITE_DELEGATE =
            "com.android.systemui.globalactions.GlobalActionsDialogLite\$ActionsDialogLiteDelegate"
        private const val EMERGENCY_ACTION =
            "com.android.systemui.globalactions.GlobalActionsDialogLite\$EmergencyAction"
        private const val EMERGENCY_AFFORDANCE_ACTION =
            "com.android.systemui.globalactions.GlobalActionsDialogLite\$EmergencyAffordanceAction"
        private const val EMERGENCY_DIALER_ACTION =
            "com.android.systemui.globalactions.GlobalActionsDialogLite\$EmergencyDialerAction"
        private const val LOCKDOWN_ACTION =
            "com.android.systemui.globalactions.GlobalActionsDialogLite\$LockDownAction"

        private const val DEFAULT_TEXT_COLOR = 0xFFF0F0F0.toInt()
        private const val DEFAULT_BUTTON_BG = 0xFF303030.toInt()
        private const val SOFT_REBOOT_ICON_COLOR = 0xFF38BDF8.toInt()

        @Volatile private var activeInstance: AospPowerMenuHook? = null
        private val hookedMethods: MutableSet<Method> =
            Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    }
}
