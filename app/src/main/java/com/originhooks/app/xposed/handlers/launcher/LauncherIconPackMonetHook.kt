package com.originhooks.app.xposed.handlers.launcher

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Modifier

/**
 * Third-Party Icon Packs (`appfilter.xml`) + Material You Monet Themed Icons
 * for OriginOS Launcher (`com.bbk.launcher2`, OriginOS 5 / 6 / 7).
 *
 * Uses [LauncherCompatResolver.resolveIconTargets] (DexKit-backed) so obfuscated
 * rasterizer classes (`a9.a`/`l6.a` on OS 6 `717`, `x8.a`/`y8.a` on `771`, etc.)
 * resolve automatically across every BBKLauncher2 version.
 */
class LauncherIconPackMonetHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_LAUNCHER_ICON_PACK)

    @Volatile private var enabled: Boolean = false
    @Volatile private var cleanedUp: Boolean = false
    @Volatile private var packConfig: LauncherIconPackEngine.Config = LauncherIconPackEngine.Config()
    @Volatile private var monetEnabled: Boolean = true
    @Volatile private var monetScale: Float = 1f
    @Volatile private var monetInvert: Boolean = false
    @Volatile private var monetColor: Int = 0

    @Volatile private var engine: LauncherIconPackEngine? = null
    private val rasterizerDepth = ThreadLocal<Int>()

    fun install(classLoader: ClassLoader) {
        cleanedUp = false
        refreshPrefs()
        val liveApp = LauncherCompatResolver.currentApplication()
        if (liveApp != null) {
            markLauncherIconDbDirtyIfNeeded(liveApp)
        } else {
            runCatching {
                val onCreate = Application::class.java.getDeclaredMethod("onCreate")
                module.hook(onCreate).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                    if (!cleanedUp) {
                        (chain.thisObject as? Context)?.let { markLauncherIconDbDirtyIfNeeded(it) }
                    }
                    chain.proceed()
                }
            }
        }
        val iconTargets = LauncherCompatResolver.resolveIconTargets(classLoader)
        var hookCount = 0

        hookCount += hookNativeAospThemedFlag(classLoader)
        hookCount += hookRasterizers(classLoader, iconTargets.rasterizerClasses)
        hookCount += hookDynamicIcons(classLoader, iconTargets.dynamicIconClasses)
        hookCount += hookRedrawnIcons(classLoader)
        hookCount += hookHotseatIcons(classLoader, iconTargets.rasterizerClasses)

        module.log(
            Log.INFO,
            TAG,
            "Installed LauncherIconPackMonetHook ($hookCount hooks, dexkit=${iconTargets.resolvedViaDexKit}, " +
                "rasterizers=${iconTargets.rasterizerClasses.joinToString(",") { it.substringAfterLast('.') }}, " +
                "enabled=$enabled, pack='${packConfig.packPackage}', monet=$monetEnabled)",
        )
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key == null ||
            key == enabledKey ||
            key.startsWith("launcher_icon_pack_") ||
            key.startsWith("launcher_monet_")
        ) {
            refreshPrefs()
            engine?.invalidate()
            LauncherCompatResolver.currentApplication()?.let { markLauncherIconDbDirtyIfNeeded(it, sync = false) }
        }
    }

    private fun currentConfigSignature(): String =
        "v2|$enabled|${packConfig.packPackage}|${packConfig.scalePct}|${packConfig.monochrome}|" +
            "${packConfig.invert}|${packConfig.tintColor}|${packConfig.recolor}|${packConfig.applyMask}|" +
            "$monetEnabled|$monetScale|$monetInvert|$monetColor"

    private fun markLauncherIconDbDirtyIfNeeded(ctx: Context, sync: Boolean = true) {
        runCatching {
            val deCtx = ctx.createDeviceProtectedStorageContext()
            val sp = deCtx.getSharedPreferences(LAUNCHER_PREFS_NAME, Context.MODE_PRIVATE)
            val sig = currentConfigSignature()
            val prev = sp.getString(KEY_SAVED_ICON_SIG, null)
            if (prev == sig) return
            // Only mark dirty on first install if the feature is actually enabled, or on any subsequent change.
            if (prev != null || enabled) {
                val editor = sp.edit()
                    .putBoolean(KEY_ICON_DB_DIRTY, true)
                    .putString(KEY_SAVED_ICON_SIG, sig)
                if (sync) editor.commit() else editor.apply()
                module.log(Log.INFO, TAG, "Marked BBKLauncher2 icon_in_db_dirty=true (sig changed)")
            } else {
                sp.edit().putString(KEY_SAVED_ICON_SIG, sig).apply()
            }
        }
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        enabled = false
        engine?.invalidate()
        engine = null
        rasterizerDepth.remove()
        LauncherCompatResolver.resetCache()
    }

    private fun refreshPrefs() {
        val prefs = prefsProvider()
        enabled = prefs?.getBoolean(enabledKey, false) == true
        packConfig = LauncherIconPackEngine.Config(
            packPackage = prefs?.getString(HookPreferences.KEY_LAUNCHER_ICON_PACK_PKG, "")?.trim().orEmpty(),
            scalePct = (prefs?.getInt(HookPreferences.KEY_LAUNCHER_ICON_PACK_SCALE, HookPreferences.LAUNCHER_ICON_PACK_SCALE_DEFAULT)
                ?: HookPreferences.LAUNCHER_ICON_PACK_SCALE_DEFAULT)
                .coerceIn(HookPreferences.LAUNCHER_ICON_PACK_SCALE_MIN, HookPreferences.LAUNCHER_ICON_PACK_SCALE_MAX),
            monochrome = prefs?.getBoolean(HookPreferences.KEY_LAUNCHER_ICON_PACK_MONO, false) == true,
            invert = prefs?.getBoolean(HookPreferences.KEY_LAUNCHER_ICON_PACK_INVERT, false) == true,
            tintColor = prefs?.getInt(HookPreferences.KEY_LAUNCHER_ICON_PACK_TINT, 0) ?: 0,
            recolor = prefs?.getBoolean(HookPreferences.KEY_LAUNCHER_ICON_PACK_RECOLOR, false) == true,
            applyMask = prefs?.getBoolean(HookPreferences.KEY_LAUNCHER_ICON_PACK_MASK, true) != false,
        )
        // Default Monet ON when feature is enabled and no third-party icon pack is chosen
        monetEnabled = prefs?.getBoolean(HookPreferences.KEY_LAUNCHER_MONET_ENABLED, true) != false
        monetScale = (prefs?.getInt(HookPreferences.KEY_LAUNCHER_MONET_SCALE, HookPreferences.LAUNCHER_MONET_SCALE_DEFAULT)
            ?: HookPreferences.LAUNCHER_MONET_SCALE_DEFAULT)
            .coerceIn(HookPreferences.LAUNCHER_MONET_SCALE_MIN, HookPreferences.LAUNCHER_MONET_SCALE_MAX) / 100f
        monetInvert = prefs?.getBoolean(HookPreferences.KEY_LAUNCHER_MONET_INVERT, false) == true
        monetColor = prefs?.getInt(HookPreferences.KEY_LAUNCHER_MONET_COLOR, 0) ?: 0
    }

    private fun isMonetActive(): Boolean = enabled && monetEnabled && packConfig.packPackage.isBlank()

    private fun isPackActive(): Boolean = enabled && packConfig.packPackage.isNotBlank()

    private fun getOrCreateEngine(app: Context): LauncherIconPackEngine {
        return engine ?: synchronized(this) {
            engine ?: LauncherIconPackEngine(app.applicationContext).also { engine = it }
        }
    }

    private fun hookNativeAospThemedFlag(classLoader: ClassLoader): Int {
        val cls = runCatching {
            Class.forName("com.android.launcher3.icons.BitmapInfo", false, classLoader)
        }.getOrNull() ?: return 0
        val method = runCatching {
            cls.getDeclaredMethod("newIcon", Context::class.java, Int::class.javaPrimitiveType)
        }.getOrNull() ?: return 0

        module.hook(method).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
            if (!cleanedUp && isMonetActive() && chain.args.size >= 2 && chain.args[1] is Int) {
                val args = chain.args.toTypedArray()
                args[1] = (args[1] as Int) or 1
                chain.proceed(args)
            } else {
                chain.proceed()
            }
        }
        return 1
    }

    private fun isItemModelClass(cls: Class<*>): Boolean {
        val name = cls.name
        if (name == "com.bbk.launcher2.launcherCommon.mode.e") return true
        if (cls.isPrimitive || name.startsWith("java.") || name.startsWith("android.")) return false
        if (name.contains("ItemInfo", ignoreCase = true) || name.contains("AppInfo", ignoreCase = true)) return true
        return LauncherCompatResolver.componentGetters.any { g ->
            runCatching { cls.getMethod(g).returnType == ComponentName::class.java }.getOrDefault(false)
        }
    }

    private fun hookRasterizers(classLoader: ClassLoader, rasterizers: List<String>): Int {
        var count = 0
        for (clsName in rasterizers) {
            val cls = runCatching { Class.forName(clsName, false, classLoader) }.getOrNull() ?: continue
            for (method in cls.declaredMethods) {
                if (Modifier.isAbstract(method.modifiers)) continue
                if (method.returnType != Bitmap::class.java) continue
                if (method.name in HOTSEAT_METHODS) continue
                val params = method.parameterTypes

                val ctxIdx = params.indexOfFirst { Context::class.java.isAssignableFrom(it) }
                val drawableIdx = params.indexOfFirst { Drawable::class.java.isAssignableFrom(it) }
                val strIdx = params.indexOfFirst { it == String::class.java }
                val modeIdx = params.indexOfFirst { isItemModelClass(it) }
                val hasPackArg = modeIdx >= 0 || params.any {
                    it == String::class.java || it == ComponentName::class.java
                }

                val wantMonet = params.size >= 3 && drawableIdx >= 0
                if (!wantMonet && !hasPackArg) continue

                module.hook(method).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                    if (cleanedUp || !enabled) return@intercept chain.proceed()
                    val prevDepth = rasterizerDepth.get() ?: 0
                    rasterizerDepth.set(prevDepth + 1)
                    val res = try {
                        chain.proceed()
                    } finally {
                        if (prevDepth == 0) rasterizerDepth.remove() else rasterizerDepth.set(prevDepth)
                    }
                    if (prevDepth > 0 || cleanedUp || !enabled) return@intercept res
                    val bitmap = res as? Bitmap ?: return@intercept res
                    val app = LauncherCompatResolver.currentApplication() ?: return@intercept res

                    // 1. Third-Party Icon Pack (takes precedence when configured)
                    if (hasPackArg && isPackActive()) {
                        val compAndPkg = extractComponentAndPackage(chain.args, modeIdx)
                        if (compAndPkg != null) {
                            val srcDrawable = chain.args.firstOrNull { it is Drawable } as? Drawable
                            val replaced = getOrCreateEngine(app).renderIcon(
                                config = packConfig,
                                component = compAndPkg.first,
                                packageName = compAndPkg.second,
                                original = bitmap,
                                sourceDrawable = srcDrawable,
                            )
                            if (replaced != null) return@intercept replaced
                        }
                    }

                    // 2. Material You Monet Themed Icon
                    if (wantMonet && isMonetActive()) {
                        val drawable = chain.args.getOrNull(drawableIdx) as? Drawable ?: return@intercept res
                        val ctx = (if (ctxIdx >= 0) chain.args.getOrNull(ctxIdx) as? Context else null) ?: app
                        val dialer = chain.args.firstOrNull { it == LauncherMonetFactory.VIVO_DIALER_CLASS } as? String
                        val pkg = dialer ?: (if (strIdx >= 0) chain.args.getOrNull(strIdx) as? String else null)
                        val moodStyle = LauncherMonetFactory.moodCubeStyle(ctx)
                        val rendered = LauncherMonetFactory.renderMonetLive(
                            context = ctx,
                            drawable = drawable,
                            packageName = pkg,
                            targetSize = bitmap.width,
                            scale = monetScale,
                            customColor = monetColor,
                            inverted = monetInvert,
                            originalBitmap = bitmap,
                        )
                        if (rendered != null) {
                            return@intercept LauncherMonetFactory.applyMoodTintIfNeeded(rendered, moodStyle, monetColor)
                        }
                    }

                    res
                }
                count++
            }
        }
        return count
    }

    private fun hookDynamicIcons(classLoader: ClassLoader, classes: List<String>): Int {
        var count = 0
        for (clsName in classes) {
            val cls = runCatching { Class.forName(clsName, false, classLoader) }.getOrNull() ?: continue
            for (method in cls.declaredMethods) {
                if (Modifier.isAbstract(method.modifiers)) continue
                if (method.returnType != Bitmap::class.java) continue
                if (method.parameterTypes.firstOrNull() != Context::class.java) continue

                module.hook(method).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                    val res = chain.proceed()
                    if (cleanedUp || !isMonetActive()) return@intercept res
                    val bitmap = res as? Bitmap ?: return@intercept res
                    val app = LauncherCompatResolver.currentApplication() ?: return@intercept res
                    val ctx = (chain.args.firstOrNull() as? Context) ?: app
                    val moodStyle = LauncherMonetFactory.moodCubeStyle(ctx)
                    val recolored = LauncherMonetFactory.recolorVivoThemeIcon(ctx, bitmap, monetColor, monetInvert)
                        ?: return@intercept res
                    LauncherMonetFactory.applyMoodTintIfNeeded(recolored, moodStyle, monetColor)
                }
                count++
            }
        }
        return count
    }

    private fun hookRedrawnIcons(classLoader: ClassLoader): Int {
        var count = 0
        val classes = listOf(
            "com.vivo.content.IconRedrawManger",
            "com.example.iconredrawmanager.IconRedrawManager",
        )
        val prefixes = listOf("create", "get", "redraw")
        for (clsName in classes) {
            val cls = runCatching { Class.forName(clsName, false, classLoader) }.getOrNull() ?: continue
            for (method in cls.declaredMethods) {
                if (Modifier.isAbstract(method.modifiers)) continue
                if (method.returnType != Bitmap::class.java) continue
                if (method.name in EXCLUDED_REDRAW_METHODS) continue
                if (prefixes.none { method.name.startsWith(it) }) continue

                module.hook(method).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                    val res = chain.proceed()
                    if (cleanedUp || !isMonetActive()) return@intercept res
                    val bitmap = res as? Bitmap ?: return@intercept res
                    val app = LauncherCompatResolver.currentApplication() ?: return@intercept res
                    val moodStyle = LauncherMonetFactory.moodCubeStyle(app)
                    val recolored = LauncherMonetFactory.recolorVivoThemeIcon(app, bitmap, monetColor, monetInvert)
                        ?: return@intercept res
                    LauncherMonetFactory.applyMoodTintIfNeeded(recolored, moodStyle, monetColor)
                }
                count++
            }
        }
        return count
    }

    private fun hookHotseatIcons(classLoader: ClassLoader, rasterizers: List<String>): Int {
        var count = 0
        for (clsName in rasterizers) {
            val cls = runCatching { Class.forName(clsName, false, classLoader) }.getOrNull() ?: continue
            for (method in cls.declaredMethods) {
                if (Modifier.isAbstract(method.modifiers)) continue
                if (method.returnType != Bitmap::class.java) continue
                if (method.name !in HOTSEAT_METHODS) continue

                module.hook(method).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                    if (cleanedUp || !enabled) return@intercept chain.proceed()
                    val prevDepth = rasterizerDepth.get() ?: 0
                    rasterizerDepth.set(prevDepth + 1)
                    val res = try {
                        chain.proceed()
                    } finally {
                        if (prevDepth == 0) rasterizerDepth.remove() else rasterizerDepth.set(prevDepth)
                    }
                    if (prevDepth > 0 || cleanedUp || !enabled) return@intercept res
                    val bitmap = res as? Bitmap ?: return@intercept res
                    val app = LauncherCompatResolver.currentApplication() ?: return@intercept res
                    val pkg = extractHotseatPackage(chain.args)
                    val srcDrawable = chain.args.firstOrNull { it is Drawable } as? Drawable

                    if (isPackActive() && !pkg.isNullOrBlank()) {
                        val replaced = getOrCreateEngine(app).renderIcon(
                            config = packConfig,
                            component = null,
                            packageName = pkg,
                            original = bitmap,
                            sourceDrawable = srcDrawable,
                        )
                        if (replaced != null) return@intercept replaced
                    }

                    if (!isMonetActive()) return@intercept res
                    val moodStyle = LauncherMonetFactory.moodCubeStyle(app)
                    val drawable = srcDrawable ?: BitmapDrawable(app.resources, bitmap)
                    val rendered = LauncherMonetFactory.renderMonetLive(
                        context = app,
                        drawable = drawable,
                        packageName = pkg,
                        targetSize = bitmap.width,
                        scale = monetScale,
                        customColor = monetColor,
                        inverted = monetInvert,
                        originalBitmap = bitmap,
                    ) ?: LauncherMonetFactory.recolorVivoThemeIcon(app, bitmap, monetColor, monetInvert)
                        ?: return@intercept res
                    LauncherMonetFactory.applyMoodTintIfNeeded(rendered, moodStyle, monetColor)
                }
                count++
            }
        }
        return count
    }

    private fun extractComponentAndPackage(args: List<Any?>, modeIdx: Int): Pair<ComponentName?, String>? {
        var fromMode: ComponentName? = null
        if (modeIdx >= 0) {
            val modeObj = args.getOrNull(modeIdx)
            if (modeObj != null) {
                for (getter in LauncherCompatResolver.componentGetters) {
                    val comp = runCatching { modeObj.javaClass.getMethod(getter).invoke(modeObj) as? ComponentName }
                        .getOrNull()
                    if (comp != null) {
                        fromMode = comp
                        break
                    }
                }
            }
        }
        val directComp = args.firstOrNull { it is ComponentName } as? ComponentName
        val chosenComp = directComp ?: fromMode

        val dotStr = args.firstOrNull { it is String && it.contains('.') } as? String
        val parsedComp = dotStr
            ?.removePrefix("ComponentInfo{")
            ?.removeSuffix("}")
            ?.let { runCatching { ComponentName.unflattenFromString(it) }.getOrNull() }

        val pkg = chosenComp?.packageName
            ?: parsedComp?.packageName
            ?: dotStr?.takeIf { !it.contains('/') }
            ?: return null
        if (pkg.isBlank()) return null

        return Pair(chosenComp ?: parsedComp, pkg)
    }

    private fun extractHotseatPackage(args: List<Any?>): String? {
        for (obj in args) {
            if (obj == null || obj is Context || obj is Drawable || obj is Boolean || obj is Int) continue
            for (getter in LauncherCompatResolver.componentGetters) {
                val comp = runCatching { obj.javaClass.getMethod(getter).invoke(obj) as? ComponentName }.getOrNull()
                if (comp != null) {
                    return if (comp.className == LauncherMonetFactory.VIVO_DIALER_CLASS) {
                        comp.className
                    } else {
                        comp.packageName
                    }
                }
            }
        }
        return null
    }

    companion object {
        private const val TAG = "OriginHooks/LauncherIconPack"
        private const val LAUNCHER_PREFS_NAME = "com.bbk.launcher2.prefs"
        private const val KEY_ICON_DB_DIRTY = "icon_in_db_dirty"
        private const val KEY_SAVED_ICON_SIG = "originhooks_icon_pack_sig"
        private val HOTSEAT_METHODS = setOf("getExploreHotseatIcon", "getExploreIcon")
        private val EXCLUDED_REDRAW_METHODS = setOf(
            "createIconMask",
            "createIconBg",
            "createIconBorder",
            "getBackgroundBitmap",
            "getMonochromeBitmap",
        )
    }
}
