package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.provider.Settings
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.util.Collections
import java.util.WeakHashMap

/**
 * Feature #6 (OriginOS 5 & OriginOS 6):
 * Replaces the top-right Notification Center AI Reminder button
 * (OS 6: VivoQSHeader.handleAiLauncherClick / OS 5: VivoAILauncherView.startAI inside SystemUIPlugin)
 * with Notification History, system settings shortcuts, OriginHooks, or any user-selected app.
 */
class SystemUiAiToHistoryHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(
        FeatureRegistry.FEATURE_SYSTEMUI_AI_TO_HISTORY,
    )

    private val hookedLoaders = Collections.synchronizedSet(
        Collections.newSetFromMap(WeakHashMap<ClassLoader, Boolean>()),
    )
    @Volatile
    private var lastPluginClassLoader: ClassLoader? = null

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(systemUiClassLoader: ClassLoader) {
        tryHookPluginClassLoader(systemUiClassLoader)
    }

    fun tryHookPluginClassLoader(cl: ClassLoader?) {
        if (cl == null) return
        if (!hookedLoaders.add(cl)) return

        // OriginOS 6: VivoQSHeader.handleAiLauncherClick()
        val hookedOs6 = runCatching {
            val headerCls = Class.forName(VIVO_QS_HEADER_CLASS, false, cl)
            val clickMethod = headerCls.getDeclaredMethod("handleAiLauncherClick")
            val dismissMethod = runCatching {
                headerCls.getDeclaredMethod(
                    "dismissKeyguardThenStartActivity",
                    Intent::class.java,
                    Long::class.javaPrimitiveType,
                ).apply { isAccessible = true }
            }.getOrNull()
            val getContextMethod = runCatching {
                headerCls.getMethod("getContext")
            }.getOrNull()

            lastPluginClassLoader = cl

            module.hook(clickMethod)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (!isEnabled()) {
                        return@intercept chain.proceed()
                    }
                    val target = chain.thisObject
                    val ctx = if (target != null) {
                        runCatching { getContextMethod?.invoke(target) as? Context }.getOrNull()
                    } else {
                        null
                    }
                    val intent = buildTargetIntent(ctx)
                    val launched = if (target != null && dismissMethod != null) {
                        runCatching {
                            dismissMethod.invoke(target, intent, 0L)
                            true
                        }.getOrDefault(false)
                    } else {
                        false
                    }
                    if (!launched && ctx != null) {
                        runCatching { ctx.startActivity(intent) }
                    }
                    module.log(Log.INFO, TAG, "Redirected AI button click (OS 6) -> ${intent.action ?: intent.component}")
                    null
                }

            module.log(Log.INFO, TAG, "Hooked VivoQSHeader.handleAiLauncherClick() (OS 6)")
            true
        }.getOrDefault(false)

        if (hookedOs6) return

        // OriginOS 5: VivoAILauncherView.startAI()
        val hookedOs5 = runCatching {
            val aiViewCls = Class.forName(VIVO_AI_LAUNCHER_VIEW_CLASS, false, cl)
            val startAiMethod = aiViewCls.getDeclaredMethod("startAI")
            val starterField = runCatching {
                aiViewCls.getDeclaredField("mActivityStarter").apply { isAccessible = true }
            }.getOrNull()
            val contextField = runCatching {
                aiViewCls.getDeclaredField("mContext").apply { isAccessible = true }
            }.getOrNull()
            val getContextMethod = runCatching {
                aiViewCls.getMethod("getContext")
            }.getOrNull()

            lastPluginClassLoader = cl

            module.hook(startAiMethod)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (!isEnabled()) {
                        return@intercept chain.proceed()
                    }
                    val target = chain.thisObject
                    val ctx = if (target != null) {
                        runCatching {
                            (contextField?.get(target) as? Context)
                                ?: (getContextMethod?.invoke(target) as? Context)
                        }.getOrNull()
                    } else {
                        null
                    }
                    val intent = buildTargetIntent(ctx)
                    val launched = if (target != null && starterField != null) {
                        runCatching {
                            val starter = starterField.get(target) ?: return@runCatching false
                            val startM = starter.javaClass.getMethod(
                                "start",
                                Intent::class.java,
                                Long::class.javaPrimitiveType,
                            )
                            startM.invoke(starter, intent, 0L)
                            true
                        }.getOrDefault(false)
                    } else {
                        false
                    }
                    if (!launched && ctx != null) {
                        runCatching { ctx.startActivity(intent) }
                    }
                    module.log(Log.INFO, TAG, "Redirected AI button click (OS 5) -> ${intent.action ?: intent.component}")
                    null
                }

            module.log(Log.INFO, TAG, "Hooked VivoAILauncherView.startAI() (OS 5)")
            true
        }.getOrDefault(false)

        if (!hookedOs5) {
            hookedLoaders.remove(cl)
        }
    }

    private fun buildTargetIntent(context: Context?): Intent {
        val prefs = prefsProvider()
        val actionMode = runCatching {
            prefs?.getString(HookPreferences.KEY_AI_BTN_ACTION, HookPreferences.AI_ACTION_NOTIF_HISTORY)
        }.getOrNull() ?: HookPreferences.AI_ACTION_NOTIF_HISTORY

        val intent: Intent = when (actionMode) {
            HookPreferences.AI_ACTION_SETTINGS -> Intent(Settings.ACTION_SETTINGS)
            HookPreferences.AI_ACTION_WIFI -> Intent(Settings.ACTION_WIFI_SETTINGS)
            HookPreferences.AI_ACTION_BLUETOOTH -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            HookPreferences.AI_ACTION_APPS -> Intent(Settings.ACTION_APPLICATION_SETTINGS)
            HookPreferences.AI_ACTION_DEV_OPTIONS -> Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
            HookPreferences.AI_ACTION_BATTERY -> Intent(Intent.ACTION_POWER_USAGE_SUMMARY)
            HookPreferences.AI_ACTION_ORIGINHOOKS -> {
                val appId = com.originhooks.app.BuildConfig.APPLICATION_ID
                resolveLaunchIntent(context, appId)
                    ?: Intent(Intent.ACTION_MAIN).apply {
                        addCategory(Intent.CATEGORY_LAUNCHER)
                        component = ComponentName(appId, "com.originhooks.app.MainActivity")
                    }
            }
            HookPreferences.AI_ACTION_CUSTOM_APP -> {
                val customTarget = runCatching {
                    prefs?.getString(HookPreferences.KEY_AI_BTN_CUSTOM_PKG, "")
                }.getOrNull().orEmpty().trim()
                resolveCustomTargetIntent(context, customTarget)
                    ?: Intent(ACTION_NOTIFICATION_HISTORY)
            }
            else -> Intent(ACTION_NOTIFICATION_HISTORY)
        }

        return intent.apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED,
            )
        }
    }

    private fun resolveCustomTargetIntent(context: Context?, rawTarget: String): Intent? {
        if (rawTarget.isEmpty()) return null
        val slash = rawTarget.indexOf('/')
        val pkg = if (slash > 0) rawTarget.substring(0, slash).trim() else rawTarget
        val rawCls = if (slash > 0) rawTarget.substring(slash + 1).trim() else ""
        if (pkg.isEmpty()) return null

        if (rawCls.isNotEmpty()) {
            val fullCls = if (rawCls.startsWith(".")) pkg + rawCls else rawCls
            return Intent().apply {
                component = ComponentName(pkg, fullCls)
            }
        }

        return resolveLaunchIntent(context, pkg)
    }

    private fun resolveLaunchIntent(context: Context?, pkg: String): Intent? {
        if (context == null || pkg.isEmpty()) return null
        val pm = context.packageManager
        return runCatching { pm.getLaunchIntentForPackage(pkg) }.getOrNull()
            ?: runCatching {
                val mainIntent = Intent(Intent.ACTION_MAIN).setPackage(pkg)
                val ri = pm.queryIntentActivities(mainIntent, 0)
                    .firstOrNull { it.activityInfo != null && it.activityInfo.exported }
                ri?.activityInfo?.let { ai ->
                    Intent(Intent.ACTION_MAIN).apply {
                        component = ComponentName(ai.packageName, ai.name)
                    }
                }
            }.getOrNull()
    }

    fun exportState(out: MutableMap<String, Any>) {
        lastPluginClassLoader?.let { out["ai_plugin_cl"] = it }
    }

    fun restoreState(saved: Map<*, *>) {
        val pluginCl = saved["ai_plugin_cl"] as? ClassLoader ?: return
        tryHookPluginClassLoader(pluginCl)
    }

    private fun isEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(enabledKey, false) == true
    }.getOrDefault(false)

    companion object {
        private const val TAG = "OriginHooks/AiToHistory"
        private const val VIVO_QS_HEADER_CLASS =
            "com.vivo.systemuiplugin.systemui.statusbar.header.VivoQSHeader"
        private const val VIVO_AI_LAUNCHER_VIEW_CLASS =
            "com.vivo.systemuiplugin.systemui.statusbar.header.VivoAILauncherView"
        private const val ACTION_NOTIFICATION_HISTORY = "android.settings.NOTIFICATION_HISTORY"
    }
}
