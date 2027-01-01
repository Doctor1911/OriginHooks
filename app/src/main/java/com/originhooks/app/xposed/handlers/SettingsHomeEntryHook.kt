package com.originhooks.app.xposed.handlers

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.widget.ImageView
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindClass
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.enums.StringMatchType
import org.luckypray.dexkit.query.matchers.ClassMatcher
import org.luckypray.dexkit.query.matchers.MethodMatcher
import java.lang.ref.WeakReference
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.Locale
import java.util.Objects
import java.util.WeakHashMap

/**
 * Injects an "OriginHooks" shortcut tile at the top of the native System Settings home screen.
 *
 * Multi-path target resolution:
 * - Path A (Unobfuscated — verified on live OriginOS 6 & OriginOS 5 Settings.apk):
 *   `DashboardRecyclerAdapter`, `DashboardData`, `DashboardData$Item`, `Tile` named fields.
 * - Path A2 (Neo10 OriginOS 5): `DashboardAdapter` + plain `DashboardItemHolder`,
 *   binding via `Adapter.bindViewHolder(holder, position)`.
 * - Path B (Obfuscated — OriginOS 7 fallback via DexKit):
 *   `com.vivo.settings.dashboard.*` obfuscated classes & fields.
 */
class SettingsHomeEntryHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_SETTINGS_HOME_ENTRY)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val decoratedViews = Collections.newSetFromMap(WeakHashMap<View, Boolean>())

    @Volatile private var targets: Targets? = null
    @Volatile private var tileObj: Any? = null
    @Volatile private var adapterRef: WeakReference<Any>? = null

    private data class Targets(
        val tileCls: Class<*>,
        val itemCtor: Constructor<*>,
        val fItems: Field,
        val fItemObj: Field,
        val fVList: Field,
        val fItemView: Field,
        val fAdapterData: Field,
        val setCats: Method,
        val bind: Method,
        val cardStyle: Method?,
        val notifyMethodName: String?,
        val fContext: Field?,
        val fLayoutField: Field?,
        val obfuscatedTile: Boolean,
        @Volatile var layoutTileId: Int = 0,
    )

    private fun isEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(enabledKey, false) == true
    }.getOrDefault(false)

    fun install(classLoader: ClassLoader, appInfo: ApplicationInfo?) {
        runCatching {
            val resolved = resolveUnobfuscated(classLoader)
                ?: resolveNeoOs5(classLoader)
                ?: resolveObfuscated(classLoader, appInfo)
                ?: error("Settings dashboard targets not found")
            targets = resolved

            module.hook(resolved.setCats)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val res = chain.proceed()
                    val adapter = chain.thisObject ?: return@intercept res
                    adapterRef = WeakReference(adapter)
                    runCatching {
                        ensureLayoutId(resolved, adapter)
                        val injected = synchronized(adapter) {
                            val data = resolved.fAdapterData.get(adapter)
                            data != null && injectTile(resolved, data)
                        }
                        if (injected) {
                            module.log(Log.INFO, TAG, "Injected OriginHooks entry into Settings home")
                            notifyAdapter(resolved, adapter)
                        }
                    }.onFailure { err ->
                        module.log(Log.WARN, TAG, "inject failed: ${err.message}")
                    }
                    res
                }

            module.hook(resolved.bind)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val curTile = tileObj
                    val holderObj: Any?
                    val isOurTile: Boolean
                    if (resolved.bind.name == "bindViewHolder") {
                        // Neo OS5 variant: Adapter.bindViewHolder(holder, position) — the
                        // tile is the entity stored at that position, not an argument.
                        holderObj = chain.getArg(0)
                        val position = chain.getArg(1) as? Int
                        val entity = if (position != null && curTile != null) {
                            runCatching {
                                val data = resolved.fAdapterData.get(chain.thisObject)
                                data?.let { invokeMethod(it, "getItemEntityByPosition", position) }
                            }.getOrNull()
                        } else {
                            null
                        }
                        isOurTile = curTile != null && entity === curTile
                    } else {
                        holderObj = chain.thisObject
                        val arg0 = chain.getArg(0)
                        isOurTile = arg0 != null && curTile != null && arg0 === curTile
                    }
                    if (!isOurTile) {
                        resetIfDecorated(resolved, holderObj)
                        return@intercept chain.proceed()
                    }
                    val nativeOk = runCatching {
                        chain.proceed()
                        true
                    }.getOrDefault(false)
                    runCatching { decorate(resolved, holderObj, nativeOk) }
                    null
                }

            module.log(
                Log.INFO,
                TAG,
                "SettingsHomeEntryHook installed (obfuscated=${resolved.obfuscatedTile}, " +
                    "adapter=${resolved.setCats.declaringClass.simpleName})",
            )
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "SettingsHomeEntryHook skipped: ${err.message}")
        }
    }

    fun onPrefsChanged(key: String?) {
        if (key == null || key == enabledKey) {
            mainHandler.post { applyLiveToggle() }
        }
    }

    fun cleanupForHotReload() {
        mainHandler.removeCallbacksAndMessages(null)
    }

    private fun applyLiveToggle() {
        val t = targets ?: return
        val adapter = adapterRef?.get() ?: return
        runCatching {
            ensureLayoutId(t, adapter)
            val changed = synchronized(adapter) {
                val data = t.fAdapterData.get(adapter) ?: return@synchronized false
                if (isEnabled()) injectTile(t, data) else removeTile(t, data)
            }
            if (changed) {
                callMethod(adapter, "notifyDataSetChanged")
                module.log(Log.INFO, TAG, "Live toggled Settings entry (enabled=${isEnabled()})")
            }
        }
    }

    private fun ensureLayoutId(t: Targets, adapter: Any) {
        if (t.layoutTileId != 0) return
        t.fLayoutField?.let { f ->
            runCatching {
                val id = f.getInt(null)
                if (id != 0) {
                    t.layoutTileId = id
                    return
                }
            }
        }
        val ctx = runCatching { t.fContext?.get(adapter) as? Context }.getOrNull()
        if (ctx != null) {
            val id = ctx.resources.getIdentifier("vivo_dashboard_tile", "layout", PKG_SETTINGS)
            if (id != 0) {
                t.layoutTileId = id
                return
            }
        }
        runCatching {
            val rLayout = Class.forName("com.android.settings.R\$layout", false, adapter.javaClass.classLoader)
            val id = rLayout.getField("vivo_dashboard_tile").getInt(null)
            if (id != 0) t.layoutTileId = id
        }
    }

    private fun injectTile(t: Targets, dataObj: Any): Boolean {
        if (!isEnabled() || t.layoutTileId == 0) return false
        @Suppress("UNCHECKED_CAST")
        val list = t.fItems.get(dataObj) as? MutableList<Any> ?: return false
        val tile = getOrCreateTile(t) ?: return false
        for (item in list) {
            if (t.fItemObj.get(item) === tile) return false
        }
        val entry = t.itemCtor.newInstance(tile, t.layoutTileId, Objects.hash(TITLE))
        list.add(0, entry)
        return true
    }

    private fun removeTile(t: Targets, dataObj: Any): Boolean {
        val tile = tileObj ?: return false
        @Suppress("UNCHECKED_CAST")
        val list = t.fItems.get(dataObj) as? MutableList<Any> ?: return false
        var removed = false
        val it = list.iterator()
        while (it.hasNext()) {
            val item = it.next()
            if (t.fItemObj.get(item) === tile) {
                it.remove()
                removed = true
            }
        }
        return removed
    }

    private fun notifyAdapter(t: Targets, adapter: Any) {
        if (t.notifyMethodName != null) {
            if (callMethod(adapter, t.notifyMethodName, "OriginHooks entry")) return
        }
        callMethod(adapter, "notifyDataSetChanged")
    }

    private fun decorate(t: Targets, holderObj: Any?, nativeOk: Boolean) {
        if (holderObj == null) return
        val itemView = t.fItemView.get(holderObj) as? View ?: return
        decoratedViews.add(itemView)
        val vList = runCatching { t.fVList.get(holderObj) }.getOrNull()
        val sum = localizedSummary()
        if (vList != null) {
            if (!nativeOk) {
                callMethod(vList, "setTitle", TITLE)
                runCatching { t.cardStyle?.invoke(holderObj, vList, tileObj) }
            }
            callMethod(vList, "setPriorityWidthStates", 1)
            callMethod(vList, "setShowSummary", true)
            callMethod(vList, "setSummary", sum)
            val icon = EntryIconDrawable()
            if (!callMethod(vList, "setIcon", icon)) {
                val iv = invokeMethod(vList, "getIconView") as? ImageView
                iv?.setImageDrawable(icon)
            }
            callMethod(vList, "setContentDescription", "$TITLE, $sum")
        }
        itemView.isEnabled = true
        itemView.isClickable = true
        itemView.setOnClickListener { v -> launchOriginHooks(v.context) }
    }

    private fun resetIfDecorated(t: Targets, holderObj: Any?) {
        if (holderObj == null) return
        runCatching {
            val itemView = t.fItemView.get(holderObj) as? View ?: return
            if (!decoratedViews.remove(itemView)) return
            val vList = t.fVList.get(holderObj) ?: return
            callMethod(vList, "setShowSummary", false)
            callMethod(vList, "setSummary", "")
            callMethod(vList, "setContentDescription", null)
        }
    }

    private fun getOrCreateTile(t: Targets): Any? {
        tileObj?.let { return it }
        synchronized(this) {
            tileObj?.let { return it }
            return runCatching {
                val obj = t.tileCls.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
                val sum = localizedSummary()
                val bmp = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
                val iconDrw = EntryIconDrawable()
                iconDrw.setBounds(0, 0, 96, 96)
                iconDrw.draw(Canvas(bmp))
                val icon = Icon.createWithBitmap(bmp)

                if (!t.obfuscatedTile) {
                    setFieldIfPresent(t.tileCls, obj, "title", TITLE)
                    setFieldIfPresent(t.tileCls, obj, "summary", sum)
                    setFieldIfPresent(t.tileCls, obj, "priority", TILE_ID)
                    setFieldIfPresent(t.tileCls, obj, "enabled", true)
                    setFieldIfPresent(t.tileCls, obj, "intent", buildLaunchIntent())
                    setFieldIfPresent(t.tileCls, obj, "icon", icon)
                } else {
                    setFieldIfPresent(t.tileCls, obj, "a", TITLE)
                    setFieldIfPresent(t.tileCls, obj, "e", sum)
                    setFieldIfPresent(t.tileCls, obj, "n", TILE_ID)
                    setFieldIfPresent(t.tileCls, obj, "r", true)
                    setFieldIfPresent(t.tileCls, obj, "i", buildLaunchIntent())
                    setFieldIfPresent(t.tileCls, obj, "g", icon)
                }
                tileObj = obj
                obj
            }.onFailure { err ->
                module.log(Log.WARN, TAG, "create Tile failed: ${err.message}")
            }.getOrNull()
        }
    }

    /** Path A: Unobfuscated OriginOS 5 & OriginOS 6 Settings.apk */
    private fun resolveUnobfuscated(cl: ClassLoader): Targets? = runCatching {
        val tileCls = Class.forName(CLS_TILE, false, cl)
        val dataCls = Class.forName("com.vivo.settings.dashboard.DashboardData", false, cl)
        val itemCls = Class.forName("com.vivo.settings.dashboard.DashboardData\$Item", false, cl)
        val adapterCls = Class.forName("com.vivo.settings.dashboard.DashboardRecyclerAdapter", false, cl)
        val baseHolderCls = Class.forName("com.vivo.settings.dashboard.DashboardRecyclerAdapter\$BaseViewHolder", false, cl)
        val tileHolderCls = Class.forName("com.vivo.settings.dashboard.DashboardRecyclerAdapter\$DashboardTileViewHolder", false, cl)

        val itemCtor = itemCls.getDeclaredConstructor(Any::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
            .apply { isAccessible = true }
        val fItems = findField(dataCls, "mItems") ?: return null
        val fItemObj = findField(itemCls, "entity") ?: return null
        val fVList = findField(baseHolderCls, "vListContent") ?: return null
        val fItemView = findField(baseHolderCls, "itemView") ?: return null
        val fAdapterData = findField(adapterCls, "mDashboardData") ?: return null
        val fContext = findField(adapterCls, "mContext")

        val setCats = adapterCls.declaredMethods.firstOrNull { m ->
            m.name == "setCategoriesAndVivoSuggestions" &&
                m.parameterCount == 2 &&
                m.parameterTypes[0] == List::class.java &&
                m.parameterTypes[1] == List::class.java
        }?.apply { isAccessible = true } ?: return null

        val bind = tileHolderCls.declaredMethods.firstOrNull { m ->
            m.name == "bind" &&
                m.parameterCount >= 1 &&
                m.parameterTypes[0] == tileCls
        }?.apply { isAccessible = true } ?: return null

        val cardStyle = baseHolderCls.declaredMethods.firstOrNull { m ->
            m.name == "setCardStyle" && m.parameterCount == 2 && m.parameterTypes[1] == tileCls
        }?.apply { isAccessible = true }

        val obfuscatedTile = findField(tileCls, "title") == null
        Targets(
            tileCls = tileCls,
            itemCtor = itemCtor,
            fItems = fItems,
            fItemObj = fItemObj,
            fVList = fVList,
            fItemView = fItemView,
            fAdapterData = fAdapterData,
            setCats = setCats,
            bind = bind,
            cardStyle = cardStyle,
            notifyMethodName = "notifyDashboardDataChanged",
            fContext = fContext,
            fLayoutField = null,
            obfuscatedTile = obfuscatedTile,
        )
    }.getOrNull()

    /**
     * Path A2: OriginOS 5 (Neo10) DashboardAdapter variant. Same Tile/Data/Item field
     * names as Path A, but the adapter is DashboardAdapter (not DashboardRecyclerAdapter),
     * the holder is a plain class (not a RecyclerView.ViewHolder), binding happens in
     * Adapter.bindViewHolder(holder, position), and card styling lives on the adapter.
     */
    private fun resolveNeoOs5(cl: ClassLoader): Targets? = runCatching {
        val tileCls = Class.forName(CLS_TILE, false, cl)
        val dataCls = Class.forName("com.vivo.settings.dashboard.DashboardData", false, cl)
        val itemCls = Class.forName("com.vivo.settings.dashboard.DashboardData\$Item", false, cl)
        val adapterCls = Class.forName("com.vivo.settings.dashboard.DashboardAdapter", false, cl)
        val holderCls = Class.forName("com.vivo.settings.dashboard.DashboardAdapter\$DashboardItemHolder", false, cl)

        val itemCtor = itemCls.getDeclaredConstructor(Any::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
            .apply { isAccessible = true }
        val fItems = findField(dataCls, "mItems") ?: return null
        val fItemObj = findField(itemCls, "entity") ?: return null
        val fVList = findField(holderCls, "vListContent") ?: return null
        val fItemView = findField(holderCls, "itemView") ?: return null
        val fAdapterData = findField(adapterCls, "mDashboardData") ?: return null
        val fContext = findField(adapterCls, "mContext")

        val setCats = adapterCls.declaredMethods.firstOrNull { m ->
            m.name == "setCategoriesAndVivoSuggestions" &&
                m.parameterCount == 2 &&
                m.parameterTypes[0] == List::class.java &&
                m.parameterTypes[1] == List::class.java
        }?.apply { isAccessible = true } ?: return null

        val bind = adapterCls.declaredMethods.firstOrNull { m ->
            m.name == "bindViewHolder" &&
                m.parameterCount == 2 &&
                m.parameterTypes[0] == holderCls &&
                m.parameterTypes[1] == Int::class.javaPrimitiveType
        }?.apply { isAccessible = true } ?: return null

        Targets(
            tileCls = tileCls,
            itemCtor = itemCtor,
            fItems = fItems,
            fItemObj = fItemObj,
            fVList = fVList,
            fItemView = fItemView,
            fAdapterData = fAdapterData,
            setCats = setCats,
            bind = bind,
            cardStyle = null,
            notifyMethodName = null,
            fContext = fContext,
            fLayoutField = null,
            obfuscatedTile = findField(tileCls, "title") == null,
        )
    }.getOrNull()

    /** Path B: Obfuscated OriginOS 7 Settings.apk (direct + DexKit fallback) */
    private fun resolveObfuscated(cl: ClassLoader, appInfo: ApplicationInfo?): Targets? {
        resolveObfuscatedDirect(cl)?.let { return it }
        val apkPath = appInfo?.sourceDir ?: return null
        return runCatching {
            System.loadLibrary("dexkit")
            DexKitBridge.create(apkPath).use { bridge ->
                val tileCls = Class.forName(CLS_TILE, false, cl)
                val itemMethods = bridge.findMethod(
                    FindMethod.create()
                        .searchPackages(PKG_DASH)
                        .matcher(MethodMatcher().paramTypes(Any::class.java, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!)),
                )
                val ctorData = itemMethods.firstOrNull { it.isConstructor && it.declaredClassName.endsWith("\$b") }
                    ?: itemMethods.singleOrNull { it.isConstructor }
                    ?: return null
                val itemCls = cl.loadClass(ctorData.declaredClassName)
                val itemCtor = itemCls.getDeclaredConstructor(Any::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
                    .apply { isAccessible = true }
                val fItemObj = pickField(itemCls, "a", Any::class.java, isStatic = false) ?: return null

                val dataClsName = itemCls.name.substringBefore('$')
                val dataCls = cl.loadClass(dataClsName)
                val fItems = pickField(dataCls, "a", List::class.java, isStatic = false) ?: return null

                val catMethods = bridge.findMethod(
                    FindMethod.create()
                        .searchPackages(PKG_DASH)
                        .matcher(MethodMatcher().paramTypes(List::class.java, List::class.java)),
                )
                val setCatsData = catMethods.firstOrNull { !Modifier.isStatic(it.modifiers) && it.methodName == "B" }
                    ?: catMethods.singleOrNull { !Modifier.isStatic(it.modifiers) }
                    ?: return null
                val setCats = setCatsData.getMethodInstance(cl).apply { isAccessible = true }
                val adapterCls = setCats.declaringClass
                val fAdapterData = pickField(adapterCls, "i", dataCls, isStatic = false)
                    ?: pickField(adapterCls, "i", null, isStatic = false)
                    ?: return null
                val fLayoutField = pickField(adapterCls, "l", Int::class.javaPrimitiveType, isStatic = true)

                val bindMethods = bridge.findMethod(
                    FindMethod.create()
                        .searchPackages(PKG_DASH)
                        .matcher(MethodMatcher().paramCount(6)),
                )
                val bindData = bindMethods.firstOrNull { m ->
                    !Modifier.isStatic(m.modifiers) &&
                        m.paramTypeNames.firstOrNull() == tileCls.name &&
                        m.methodName == "e"
                } ?: bindMethods.singleOrNull { m ->
                    !Modifier.isStatic(m.modifiers) &&
                        m.paramTypeNames.firstOrNull() == tileCls.name
                } ?: return null
                val bind = bindData.getMethodInstance(cl).apply { isAccessible = true }

                val holderCandidates = bridge.findClass(
                    FindClass.create()
                        .searchPackages(PKG_DASH)
                        .matcher(ClassMatcher().className("${adapterCls.name}\$", StringMatchType.StartsWith, false)),
                )
                var baseHolderCls: Class<*>? = null
                var cardStyle: Method? = null
                for (cd in holderCandidates) {
                    val c = runCatching { cl.loadClass(cd.name) }.getOrNull() ?: continue
                    val styleM = c.declaredMethods.firstOrNull {
                        it.parameterCount == 2 && it.parameterTypes[1] == tileCls
                    }?.apply { isAccessible = true }
                    if (styleM != null) {
                        baseHolderCls = c
                        cardStyle = styleM
                        break
                    }
                }
                val eCls = baseHolderCls ?: return null
                val fVList = pickField(eCls, "h", null, isStatic = false) ?: return null
                val fItemView = findField(eCls, "itemView") ?: return null
                val layoutTileId = runCatching { fLayoutField?.getInt(null) ?: 0 }.getOrDefault(0)

                Targets(
                    tileCls = tileCls,
                    itemCtor = itemCtor,
                    fItems = fItems,
                    fItemObj = fItemObj,
                    fVList = fVList,
                    fItemView = fItemView,
                    fAdapterData = fAdapterData,
                    setCats = setCats,
                    bind = bind,
                    cardStyle = cardStyle,
                    notifyMethodName = "x",
                    fContext = pickField(adapterCls, null, Context::class.java, isStatic = false),
                    fLayoutField = fLayoutField,
                    obfuscatedTile = findField(tileCls, "title") == null,
                    layoutTileId = layoutTileId,
                )
            }
        }.getOrNull()
    }

    private fun resolveObfuscatedDirect(cl: ClassLoader): Targets? = runCatching {
        val tileCls = Class.forName(CLS_TILE, false, cl)
        val aCls = Class.forName("com.vivo.settings.dashboard.a", false, cl)
        val bCls = Class.forName("com.vivo.settings.dashboard.a\$b", false, cl)
        val h0Cls = Class.forName("com.vivo.settings.dashboard.h0", false, cl)
        val eCls = Class.forName("com.vivo.settings.dashboard.h0\$e", false, cl)
        val hCls = Class.forName("com.vivo.settings.dashboard.h0\$h", false, cl)

        val itemCtor = bCls.getDeclaredConstructor(Any::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
            .apply { isAccessible = true }
        val fItems = aCls.getDeclaredField("a").apply { isAccessible = true }
        val fItemObj = bCls.getDeclaredField("a").apply { isAccessible = true }
        val fVList = eCls.getDeclaredField("h").apply { isAccessible = true }
        val fItemView = findField(eCls, "itemView") ?: return null
        val fAdapterData = h0Cls.getDeclaredField("i").apply { isAccessible = true }
        val fLayoutField = h0Cls.getDeclaredField("l").apply { isAccessible = true }
        val setCats = h0Cls.getDeclaredMethod("B", List::class.java, List::class.java).apply { isAccessible = true }
        val cardStyle = eCls.declaredMethods.firstOrNull {
            it.name == "c" && it.parameterCount == 2 && it.parameterTypes[1] == tileCls
        }?.apply { isAccessible = true }
        val bind = hCls.declaredMethods.firstOrNull {
            it.name == "e" && it.parameterCount == 6 && it.parameterTypes[0] == tileCls
        }?.apply { isAccessible = true } ?: return null

        Targets(
            tileCls = tileCls,
            itemCtor = itemCtor,
            fItems = fItems,
            fItemObj = fItemObj,
            fVList = fVList,
            fItemView = fItemView,
            fAdapterData = fAdapterData,
            setCats = setCats,
            bind = bind,
            cardStyle = cardStyle,
            notifyMethodName = "x",
            fContext = pickField(h0Cls, null, Context::class.java, isStatic = false),
            fLayoutField = fLayoutField,
            obfuscatedTile = findField(tileCls, "title") == null,
            layoutTileId = runCatching { fLayoutField.getInt(null) }.getOrDefault(0),
        )
    }.getOrNull()

    private fun launchOriginHooks(context: Context) {
        runCatching {
            val intent = buildLaunchIntent()
            if (!isActivityContext(context)) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "launch OriginHooks failed: ${err.message}")
        }
    }

    private fun buildLaunchIntent(): Intent =
        Intent(Intent.ACTION_MAIN).setComponent(ComponentName(MODULE_PKG, MODULE_ACT))

    private fun isActivityContext(ctx: Context): Boolean {
        var cur: Context? = ctx
        while (cur is ContextWrapper) {
            if (cur is Activity) return true
            cur = cur.baseContext
        }
        return cur is Activity
    }

    private fun localizedSummary(): String {
        val loc = Locale.getDefault() ?: Locale.ENGLISH
        val lang = loc.language.lowercase(Locale.ROOT)
        return when {
            lang == "vi" -> "Cài đặt module"
            lang == "zh" && (loc.country.equals("TW", true) || loc.country.equals("HK", true)) -> "模組設定"
            lang == "zh" -> "模块设置"
            lang == "ru" -> "Настройки модуля"
            lang == "uk" -> "Налаштування модуля"
            lang == "id" || lang == "in" -> "Pengaturan modul"
            lang == "th" -> "ตั้งค่าโมดูล"
            lang == "es" -> "Ajustes del módulo"
            lang == "pt" -> "Configurações do módulo"
            lang == "ja" -> "モジュール設定"
            lang == "ko" -> "모듈 설정"
            else -> "Module settings"
        }
    }

    private fun findField(cls: Class<*>?, name: String): Field? {
        var cur = cls
        while (cur != null) {
            runCatching { return cur.getDeclaredField(name).apply { isAccessible = true } }
            cur = cur.superclass
        }
        return null
    }

    private fun pickField(cls: Class<*>, preferredName: String?, type: Class<*>?, isStatic: Boolean): Field? {
        var single: Field? = null
        var count = 0
        for (f in cls.declaredFields) {
            if (Modifier.isStatic(f.modifiers) != isStatic) continue
            if (type != null && f.type != type) continue
            if (preferredName != null && f.name == preferredName) {
                f.isAccessible = true
                return f
            }
            single = f.apply { isAccessible = true }
            count++
        }
        return if (count == 1) single else null
    }

    private fun setFieldIfPresent(cls: Class<*>, obj: Any, name: String, value: Any?) {
        runCatching { findField(cls, name)?.set(obj, value) }
    }

    private fun callMethod(target: Any, name: String, vararg args: Any?): Boolean =
        runCatching { invokeMethod(target, name, *args); true }.getOrDefault(false)

    private fun invokeMethod(target: Any, name: String, vararg args: Any?): Any? {
        var cur: Class<*>? = target.javaClass
        while (cur != null) {
            for (m in cur.declaredMethods) {
                if (m.name == name && m.parameterCount == args.size) {
                    val types = m.parameterTypes
                    var ok = true
                    for (i in types.indices) {
                        if (!fits(types[i], args[i])) {
                            ok = false
                            break
                        }
                    }
                    if (ok) {
                        m.isAccessible = true
                        return m.invoke(target, *args)
                    }
                }
            }
            cur = cur.superclass
        }
        throw NoSuchMethodException("${target.javaClass.name}.$name")
    }

    private fun fits(param: Class<*>, arg: Any?): Boolean {
        if (arg == null) return !param.isPrimitive
        return when (param) {
            Int::class.javaPrimitiveType -> arg is Int
            Boolean::class.javaPrimitiveType -> arg is Boolean
            Float::class.javaPrimitiveType -> arg is Float
            Long::class.javaPrimitiveType -> arg is Long
            else -> param.isInstance(arg)
        }
    }

    private class EntryIconDrawable : Drawable() {
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val fgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        private val rect = RectF()
        private val textBounds = Rect()

        override fun onBoundsChange(bounds: Rect) {
            val side = minOf(bounds.width(), bounds.height()).toFloat()
            if (side <= 0f) return
            val half = side / 2f
            val left = bounds.exactCenterX() - half
            val top = bounds.exactCenterY() - half
            bgPaint.shader = LinearGradient(
                left, top, left + side, top + side,
                0xFF6E8BFF.toInt(), 0xFF3A52E0.toInt(),
                Shader.TileMode.CLAMP,
            )
        }

        override fun draw(canvas: Canvas) {
            val side = minOf(bounds.width(), bounds.height()).toFloat()
            if (side <= 0f) return
            val half = side / 2f
            val left = bounds.exactCenterX() - half
            val top = bounds.exactCenterY() - half
            rect.set(left, top, left + side, top + side)
            val radius = side * 0.30f
            canvas.drawRoundRect(rect, radius, radius, bgPaint)
            fgPaint.textSize = side * 0.58f
            fgPaint.getTextBounds("O", 0, 1, textBounds)
            canvas.drawText(
                "O",
                rect.centerX(),
                rect.centerY() - (textBounds.top + textBounds.bottom) / 2f,
                fgPaint,
            )
        }

        override fun getIntrinsicWidth(): Int = 96
        override fun getIntrinsicHeight(): Int = 96
        override fun setAlpha(alpha: Int) {
            bgPaint.alpha = alpha
            fgPaint.alpha = alpha
            invalidateSelf()
        }
        override fun setColorFilter(colorFilter: ColorFilter?) {
            bgPaint.colorFilter = colorFilter
            fgPaint.colorFilter = colorFilter
            invalidateSelf()
        }
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    companion object {
        private const val TAG = "OriginHooks/SettingsEntry"
        private const val PKG_SETTINGS = "com.android.settings"
        private const val PKG_DASH = "com.vivo.settings.dashboard"
        private const val CLS_TILE = "com.vivo.settings.settingslib.drawer.Tile"
        private const val MODULE_PKG = "io.github.doctor1911.originhooks"
        private const val MODULE_ACT = "com.originhooks.app.MainActivity"
        private const val TITLE = "OriginHooks"
        private const val TILE_ID = -1179866456
    }
}
