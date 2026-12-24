package com.originhooks.app.xposed.handlers

import android.content.SharedPreferences
import android.util.Log
import android.view.View
import android.view.ViewGroup
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.lang.reflect.Method

/**
 * Fixes excessive empty vertical gap below the 4x2 Mix Widget / Media container
 * inside the OriginOS Notification Shade (supports OriginOS 5, 6 & 7).
 */
class NotificationGapFixHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_NOTIF_GAP_FIX)
    @Volatile
    private var loggedFix = false

    private fun isEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(enabledKey, false) == true
    }.getOrDefault(false)

    fun install(classLoader: ClassLoader) {
        runCatching {
            val algoCls = runCatching {
                Class.forName("com.vivo.systemui.statusbar.notification.stack.VivoStackScrollAlgorithm", false, classLoader)
            }.getOrNull() ?: Class.forName(
                "com.android.systemui.statusbar.notification.stack.StackScrollAlgorithm",
                false,
                classLoader,
            )
            val ambientCls = Class.forName(
                "com.android.systemui.statusbar.notification.stack.AmbientState",
                false,
                classLoader,
            )
            val mReset = findMethod(algoCls, "resetViewStates", ambientCls, Int::class.javaPrimitiveType!!)
                ?: error("resetViewStates not found on ${algoCls.name}")
            val fHostView = findField(algoCls, "mHostView")
                ?: error("mHostView not found on ${algoCls.name}")
            val expViewCls = Class.forName(
                "com.android.systemui.statusbar.notification.row.ExpandableView",
                false,
                classLoader,
            )
            val mGetViewState = expViewCls.getMethod("getViewState")
            val stateCls = mGetViewState.returnType
            val fHeight = findField(stateCls, "height")
            val fYTrans = findField(stateCls, "mYTranslation")

            module.hook(mReset)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val res = chain.proceed()
                    if (isEnabled()) {
                        runCatching {
                            val host = fHostView.get(chain.thisObject) as? ViewGroup ?: return@runCatching
                            fixGap(host, mGetViewState, fHeight, fYTrans)
                        }
                    }
                    res
                }
            module.log(Log.INFO, TAG, "Hooked ${algoCls.simpleName}.resetViewStates")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "NotificationGapFixHook install failed: ${err.message}")
        }
    }

    private fun fixGap(
        host: ViewGroup,
        mGetViewState: Method,
        fHeight: Field?,
        fYTrans: Field?,
    ) {
        if (fHeight == null) return
        var targetIndex = -1
        var targetChild: View? = null
        for (i in 0 until host.childCount) {
            val child = host.getChildAt(i)
            if (child.javaClass.name == MEDIA_CONTAINER_CLASS && hasMixCard(child)) {
                targetIndex = i
                targetChild = child
                break
            }
        }
        val child = targetChild ?: return
        val actualH = child.height.takeIf { it > 0 } ?: child.measuredHeight
        if (actualH <= 0) return

        val state = runCatching { mGetViewState.invoke(child) }.getOrNull() ?: return
        val stateH = fHeight.getInt(state)
        if (stateH <= actualH) return

        val deltaY = (actualH - stateH).toFloat()
        fHeight.setInt(state, actualH)
        if (fYTrans != null) {
            for (i in (targetIndex + 1) until host.childCount) {
                val nextChild = host.getChildAt(i) ?: continue
                val nextState = runCatching { mGetViewState.invoke(nextChild) }.getOrNull() ?: continue
                fYTrans.setFloat(nextState, fYTrans.getFloat(nextState) + deltaY)
            }
        }
        if (!loggedFix) {
            loggedFix = true
            module.log(Log.INFO, TAG, "Adjusted mix card ViewState height $stateH -> $actualH (shift=$deltaY)")
        }
    }

    private fun hasMixCard(view: View): Boolean {
        if (view.javaClass.name == MIX_CARD_CLASS) return true
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                if (hasMixCard(view.getChildAt(i))) return true
            }
        }
        return false
    }

    private fun findField(cls: Class<*>?, name: String): Field? {
        var cur = cls
        while (cur != null) {
            runCatching {
                return cur.getDeclaredField(name).apply { isAccessible = true }
            }
            cur = cur.superclass
        }
        return null
    }

    private fun findMethod(cls: Class<*>?, name: String, vararg params: Class<*>): Method? {
        var cur = cls
        while (cur != null) {
            runCatching {
                return cur.getDeclaredMethod(name, *params).apply { isAccessible = true }
            }
            cur = cur.superclass
        }
        return null
    }

    companion object {
        private const val TAG = "OriginHooks/NotifGapFix"
        private const val MEDIA_CONTAINER_CLASS =
            "com.android.systemui.statusbar.notification.stack.MediaContainerView"
        private const val MIX_CARD_CLASS =
            "com.vivo.systemuiplugin.systemui.vivoqscenter.view.Vivo4x2MixWidgetContainer"
    }
}
