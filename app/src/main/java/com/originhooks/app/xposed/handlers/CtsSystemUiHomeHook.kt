package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.os.Build
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.View
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Feature #9 (SystemUI side): Hooks 3-button Home long-press in NavigationBar / KeyButtonView
 * to launch Circle to Search natively (supports OriginOS 5, OriginOS 6, and OriginOS 7 / Android 17).
 */
class CtsSystemUiHomeHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(
        FeatureRegistry.FEATURE_CIRCLE_TO_SEARCH,
    )
    private val hookedDynamicLongPressRunnable = AtomicBoolean(false)

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader) {
        if (Build.VERSION.SDK_INT < 35) return

        var navBarHooked = false
        runCatching {
            val navBarCls = loadFirstClass(
                classLoader,
                "com.android.systemui.navigationbar.views.NavigationBar",
                "com.android.systemui.navigationbar.NavigationBar",
            ) ?: throw ClassNotFoundException("NavigationBar")
            val navBarName = navBarCls.name
            for (i in 0..15) {
                runCatching {
                    val lambdaCls = Class.forName(
                        "$navBarName\$\$ExternalSyntheticLambda$i",
                        false,
                        classLoader,
                    )
                    val onLongClick = lambdaCls.getDeclaredMethod("onLongClick", View::class.java)
                    module.deoptimize(onLongClick)
                }
            }
            val fieldPinning = findFieldInHierarchy(navBarCls, "mScreenPinningActive")
                ?: throw NoSuchFieldException("mScreenPinningActive")
            val fieldDisabled = findFieldInHierarchy(navBarCls, "mDisabledFlags1")
                ?: throw NoSuchFieldException("mDisabledFlags1")
            val fieldView = findFieldInHierarchy(navBarCls, "mView")
            val getViewMethod = runCatching { navBarCls.getMethod("getView") }.getOrNull()

            val onHomeLongClick = navBarCls.getDeclaredMethod("onHomeLongClick", View::class.java)
            module.hook(onHomeLongClick)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (isEnabled() && isGestureHoldEnabled()) {
                        val view = chain.getArg(0) as? View
                        val navBar = chain.thisObject
                        if (view != null &&
                            navBar != null &&
                            view.display?.displayId == 0 &&
                            !fieldPinning.getBoolean(navBar) &&
                            (fieldDisabled.getInt(navBar) and 33554432) == 0
                        ) {
                            val launched = CtsNativeLauncher.launchFromNavigation(
                                view.context,
                                classLoader,
                                CtsNativeLauncher.ENTRYPOINT_LONG_PRESS_HOME,
                                delayMs = getTriggerDelayMs(),
                            ) {
                                runCatching {
                                    val navView = fieldView?.get(navBar) ?: getViewMethod?.invoke(navBar)
                                    navView?.javaClass?.getMethod("abortCurrentGesture")?.invoke(navView)
                                }
                            }
                            if (launched) {
                                return@intercept true
                            }
                        }
                    }
                    chain.proceed()
                }
            navBarHooked = true
            module.log(Log.INFO, TAG, "Installed SystemUI $navBarName Home CTS hook")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "NavigationBar Home CTS hook skipped", err)
        }

        // Secondary 3-button fallback: dynamically resolve KeyButtonView's mCheckLongPress Runnable
        // (supports OS 5/6 KeyButtonView$1 AND OS 7 / Android 17 desugared/reindexed lambdas)
        installKeyButtonViewHook(classLoader, navBarHooked)
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun installKeyButtonViewHook(classLoader: ClassLoader, navBarHooked: Boolean) {
        val kbvCls = loadFirstClass(
            classLoader,
            "com.android.systemui.navigationbar.views.buttons.KeyButtonView",
            "com.android.systemui.navigationbar.buttons.KeyButtonView",
        )
        if (kbvCls == null) {
            if (!navBarHooked) {
                module.log(Log.WARN, TAG, "KeyButtonView class not found")
            }
            return
        }

        val fieldCode = findFieldInHierarchy(kbvCls, "mCode") ?: return
        val fieldLongClicked = findFieldInHierarchy(kbvCls, "mLongClicked") ?: return
        val abortGesture = runCatching {
            kbvCls.getDeclaredMethod("abortCurrentGesture").apply { isAccessible = true }
        }.getOrNull()

        // 1. Try static inner Runnable scan ($1..$8 and declaredClasses)
        val candidates = LinkedHashSet<Class<*>>()
        kbvCls.declaredClasses.forEach { candidates.add(it) }
        for (i in 1..8) {
            runCatching { Class.forName("${kbvCls.name}\$$i", false, classLoader) }
                .getOrNull()
                ?.let { candidates.add(it) }
        }
        for (cand in candidates) {
            if (hookKeyButtonLongPressRunnable(cand, kbvCls, classLoader, fieldCode, fieldLongClicked, abortGesture)) {
                return
            }
        }

        // 2. Android 17 / R8 lambda fallback: inspect actual runtime `mCheckLongPress` Runnable once on init
        val checkLongPressField = findFieldInHierarchy(kbvCls, "mCheckLongPress")
        if (checkLongPressField != null) {
            val ctor = kbvCls.declaredConstructors.maxByOrNull { it.parameterCount }
            if (ctor != null) {
                runCatching {
                    module.hook(ctor)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (hookedDynamicLongPressRunnable.compareAndSet(false, true)) {
                                val r = runCatching { checkLongPressField.get(chain.thisObject) }.getOrNull()
                                if (r != null) {
                                    hookKeyButtonLongPressRunnable(
                                        r.javaClass,
                                        kbvCls,
                                        classLoader,
                                        fieldCode,
                                        fieldLongClicked,
                                        abortGesture,
                                    )
                                }
                            }
                            res
                        }
                    module.log(Log.INFO, TAG, "Installed dynamic KeyButtonView mCheckLongPress watcher")
                    return
                }
            }
        }

        if (navBarHooked) {
            module.log(Log.INFO, TAG, "KeyButtonView inner Runnable not needed (NavigationBar Home hook active)")
        } else {
            module.log(Log.WARN, TAG, "KeyButtonView long-press runnable not found")
        }
    }

    private fun hookKeyButtonLongPressRunnable(
        runnableCls: Class<*>,
        kbvCls: Class<*>,
        classLoader: ClassLoader,
        fieldCode: Field,
        fieldLongClicked: Field,
        abortGesture: java.lang.reflect.Method?,
    ): Boolean {
        if (!Runnable::class.java.isAssignableFrom(runnableCls)) return false
        val fieldOuter = runnableCls.declaredFields.firstOrNull { kbvCls.isAssignableFrom(it.type) }
            ?.apply { isAccessible = true }
            ?: return false
        val runMethod = runCatching { runnableCls.getDeclaredMethod("run") }.getOrNull() ?: return false

        return runCatching {
            module.hook(runMethod)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (isEnabled() && isGestureHoldEnabled()) {
                        val view = runCatching { fieldOuter.get(chain.thisObject) as? View }.getOrNull()
                        if (view != null &&
                            fieldCode.getInt(view) == KeyEvent.KEYCODE_HOME &&
                            view.isPressed &&
                            view.display?.displayId == 0
                        ) {
                            val launched = CtsNativeLauncher.launchFromNavigation(
                                view.context,
                                classLoader,
                                CtsNativeLauncher.ENTRYPOINT_LONG_PRESS_HOME,
                                delayMs = getTriggerDelayMs(),
                            ) {
                                fieldLongClicked.setBoolean(view, true)
                                runCatching { abortGesture?.invoke(view) }
                            }
                            if (launched) {
                                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                return@intercept null
                            }
                        }
                    }
                    chain.proceed()
                }
            module.log(Log.INFO, TAG, "Hooked ${runnableCls.name}.run()")
            true
        }.getOrDefault(false)
    }

    private fun loadFirstClass(cl: ClassLoader, vararg names: String): Class<*>? {
        for (name in names) {
            val cls = runCatching { Class.forName(name, false, cl) }.getOrNull()
            if (cls != null) return cls
        }
        return null
    }

    private fun findFieldInHierarchy(startCls: Class<*>, name: String): Field? {
        var cur: Class<*>? = startCls
        while (cur != null && cur != Any::class.java) {
            val f = runCatching { cur.getDeclaredField(name).apply { isAccessible = true } }.getOrNull()
            if (f != null) return f
            cur = cur.superclass
        }
        return null
    }

    private fun isEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(enabledKey, false) == true
    }.getOrDefault(false)

    private fun isGestureHoldEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(HookPreferences.KEY_CTS_GESTURE_HOLD, true) ?: true
    }.getOrDefault(true)

    private fun getTriggerDelayMs(): Long = runCatching {
        (prefsProvider()?.getInt(HookPreferences.KEY_CTS_TRIGGER_DELAY_MS, 0) ?: 0)
            .coerceIn(0, 1000)
            .toLong()
    }.getOrDefault(0L)

    companion object {
        private const val TAG = "OriginHooks/CtsSystemUiHome"
    }
}
