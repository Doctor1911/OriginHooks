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
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Field

/**
 * Feature #9 (SystemUI side): Hooks 3-button Home long-press in NavigationBar / KeyButtonView
 * to launch Circle to Search natively (supports both OriginOS 6 `.views.*` and OriginOS 5 packages).
 */
class CtsSystemUiHomeHook(
    private val module: XposedModule,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(
        FeatureRegistry.FEATURE_CIRCLE_TO_SEARCH,
    )

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader) {
        if (Build.VERSION.SDK_INT < 35) return

        runCatching {
            val kbvRunCls = loadFirstClass(
                classLoader,
                "com.android.systemui.navigationbar.views.buttons.KeyButtonView\$1",
                "com.android.systemui.navigationbar.buttons.KeyButtonView\$1",
            ) ?: throw ClassNotFoundException("KeyButtonView$1")
            val kbvCls = loadFirstClass(
                classLoader,
                "com.android.systemui.navigationbar.views.buttons.KeyButtonView",
                "com.android.systemui.navigationbar.buttons.KeyButtonView",
            ) ?: throw ClassNotFoundException("KeyButtonView")
            val fieldOuter = kbvRunCls.getDeclaredField("this$0").apply { isAccessible = true }
            val fieldCode = kbvCls.getDeclaredField("mCode").apply { isAccessible = true }
            val fieldLongClicked = kbvCls.getDeclaredField("mLongClicked").apply { isAccessible = true }
            val abortGesture = kbvCls.getDeclaredMethod("abortCurrentGesture").apply { isAccessible = true }

            val runMethod = kbvRunCls.getDeclaredMethod("run")
            module.hook(runMethod)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (isEnabled() && isGestureHoldEnabled()) {
                        val view = fieldOuter.get(chain.thisObject) as? View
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
                                runCatching { abortGesture.invoke(view) }
                            }
                            if (launched) {
                                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                return@intercept null
                            }
                        }
                    }
                    chain.proceed()
                }
            module.log(Log.INFO, TAG, "Hooked ${kbvRunCls.name}.run()")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "KeyButtonView hook skipped", err)
        }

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
            module.log(Log.INFO, TAG, "Installed SystemUI $navBarName Home CTS hook")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "NavigationBar Home CTS hook skipped", err)
        }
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
