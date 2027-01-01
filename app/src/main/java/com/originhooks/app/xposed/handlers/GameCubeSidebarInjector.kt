package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap

/**
 * Shared coordinator for injecting custom native tiles into GameCube's Game Tools grid
 * (`EdgeFunctionsAdapter`) AND registering them inside GameCube's native "Customize" ("Tùy chỉnh")
 * drag-and-drop reorder & add/remove screen (`SwitchCustomManager` / `CustomItemAdapter`).
 *
 * Works across OriginOS 5 (Android 15), OriginOS 6 (Android 16), and OriginOS 7 (Android 17)
 * without polluting GameCube's own persistent tool lists or database:
 *  - Custom tile placement (position relative to stock neighbors + hidden/shown state) is persisted
 *    locally in `originhooks_gc_sidebar_layout` SharedPreferences inside `com.vivo.gamecube`.
 *  - In "Tùy chỉnh", working list copies + a dynamic `Proxy` around `SwitchCustomManager`'s listener
 *    interface let users drag our tiles anywhere (including position #1 at the very top) or move
 *    them to/from "Chưa được thêm vào" cleanly, while stripping fake sentinels before GameCube
 *    saves its own stock tool list.
 */
object GameCubeSidebarInjector {
    private const val TAG = "OriginHooks/GcSidebar"

    private const val EDGE_ADAPTER_CLASS =
        "com.vivo.gameassistant.homegui.sideslide.controlcenter.switches.view.EdgeFunctionsAdapter"
    private const val CUSTOM_ADAPTER_CLASS =
        "com.vivo.gameassistant.homegui.sideslide.panels.switches.switchcustom.CustomItemAdapter"
    private const val CUSTOM_MANAGER_CLASS =
        "com.vivo.gameassistant.homegui.sideslide.panels.switches.switchcustom.a"
    private const val CUSTOM_LISTENER_CLASS =
        "com.vivo.gameassistant.homegui.sideslide.panels.switches.switchcustom.a\$g"
    private const val ITEM_MODEL_CLASS =
        "com.vivo.gameassistant.homegui.sideslide.controlcenter.switches.model.j"

    private const val LAYOUT_PREFS_NAME = "originhooks_gc_sidebar_layout"
    private const val PREF_HIDDEN_PREFIX = "hidden_"
    private const val PREF_ORDER_PREFIX = "order_"
    private const val PREF_AFTER_PREFIX = "after_"
    private const val PREF_BEFORE_PREFIX = "before_"
    private const val PREF_RANK_PREFIX = "rank_"

    interface TileProvider {
        val id: String
        fun isVisible(): Boolean
        fun bindTile(adapter: Any, itemView: View, bgOn: Drawable?, bgOff: Drawable?)
        fun clearTile(itemView: View)
        fun customizeTitle(ctx: Context): String
        fun createCustomizeIcon(ctx: Context): Drawable
    }

    private data class TilePlacement(
        val hidden: Boolean = false,
        val orderIndex: Int = -1,
        val afterStock: String = "",
        val beforeStock: String = "",
        val rank: Int = 0,
    )

    private val lock = Any()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val providers = LinkedHashMap<String, TileProvider>()
    private val sentinelItems = ConcurrentHashMap<String, Any>()
    private val allCreatedSentinels = Collections.newSetFromMap(WeakHashMap<Any, Boolean>())
    private val placementCache = ConcurrentHashMap<String, TilePlacement>()
    private val boundViewOwner = Collections.synchronizedMap(WeakHashMap<View, String>())
    private val trackedAdapters = Collections.newSetFromMap(WeakHashMap<Any, Boolean>())
    private val inSyncNotify = ThreadLocal<Boolean>()

    @Volatile private var appContext: Context? = null
    @Volatile private var hookedClassLoader: ClassLoader? = null
    @Volatile private var customAdapterClass: Class<*>? = null
    @Volatile private var itemModelClass: Class<*>? = null
    @Volatile private var itemEnumField: Field? = null
    @Volatile private var adapterBgFields: Pair<Field, Field>? = null
    @Volatile private var adapterInitBgMethod: Method? = null
    @Volatile private var adapterNotifyMethod: Method? = null
    @Volatile private var adapterGetDataMethod: Method? = null
    @Volatile private var adapterHeaderCountMethod: Method? = null
    @Volatile private var adapterDataField: Field? = null
    @Volatile private var holderItemViewField: Field? = null

    fun register(module: XposedInterface, cl: ClassLoader, provider: TileProvider) {
        synchronized(lock) {
            providers[provider.id] = provider
            if (hookedClassLoader !== cl) {
                sentinelItems.clear()
                placementCache.clear()
                boundViewOwner.clear()
                synchronized(trackedAdapters) { trackedAdapters.clear() }
                customAdapterClass = null
                itemModelClass = null
                itemEnumField = null
                adapterBgFields = null
                adapterInitBgMethod = null
                adapterNotifyMethod = null
                adapterGetDataMethod = null
                adapterHeaderCountMethod = null
                adapterDataField = null
                holderItemViewField = null
                if (installAdapterHook(module, cl)) {
                    hookedClassLoader = cl
                }
            }
            GameCubePanelHost.ensureHooked(module, cl)
        }
        notifyAllAdapters()
    }

    fun unregister(id: String) {
        val removedSentinel: Any?
        val noProvidersLeft: Boolean
        synchronized(lock) {
            providers.remove(id)
            removedSentinel = sentinelItems.remove(id)
            noProvidersLeft = providers.isEmpty()
            if (noProvidersLeft) {
                placementCache.clear()
                boundViewOwner.clear()
                hookedClassLoader = null
                customAdapterClass = null
            }
        }
        if (noProvidersLeft) {
            GameCubePanelHost.cleanupForHotReload()
        }
        val notify = adapterNotifyMethod
        val runCleanup = Runnable {
            val snapshot = synchronized(trackedAdapters) { trackedAdapters.toList() }
            for (adapter in snapshot) {
                if (removedSentinel != null) {
                    extractAdapterData(adapter)?.let { list ->
                        runCatching { list.removeAll { it === removedSentinel } }
                    }
                }
                notify?.let { runCatching { it.invoke(adapter) } }
            }
            if (noProvidersLeft) {
                synchronized(trackedAdapters) { trackedAdapters.clear() }
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runCleanup.run()
        } else {
            mainHandler.post(runCleanup)
        }
    }

    /**
     * Clears the "removed in GameCube Customize" flag for [id] (e.g. when the user explicitly
     * re-enables the GameCube button switch inside OriginHooks settings), keeping its saved order.
     */
    fun unhideInCustomize(id: String) {
        val current = loadPlacement(id)
        if (!current.hidden) return
        val updated = current.copy(hidden = false)
        placementCache[id] = updated
        val ctx = ensureAppContext() ?: return
        runCatching {
            ctx.getSharedPreferences(LAYOUT_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(PREF_HIDDEN_PREFIX + id, false)
                .apply()
        }
        notifyAllAdapters()
    }

    fun notifyAllAdapters() {
        val notify = adapterNotifyMethod ?: return
        val runNotify = Runnable {
            val snapshot = synchronized(trackedAdapters) { trackedAdapters.toList() }
            for (adapter in snapshot) {
                runCatching { notify.invoke(adapter) }
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runNotify.run()
        } else {
            mainHandler.post(runNotify)
        }
    }

    fun collectTileViews(
        root: View,
        imagesOut: MutableList<ImageView>,
        onText: (TextView) -> Unit,
    ) {
        when (root) {
            is ImageView -> imagesOut.add(root)
            is TextView -> onText(root)
            is ViewGroup -> {
                for (i in 0 until root.childCount) {
                    collectTileViews(root.getChildAt(i), imagesOut, onText)
                }
            }
        }
    }

    fun clearDefaultTileListeners(itemView: View) {
        val imgs = ArrayList<ImageView>(3)
        collectTileViews(itemView, imgs) { tv ->
            tv.setOnClickListener(null)
            tv.setOnLongClickListener(null)
            tv.isClickable = false
            tv.isLongClickable = false
        }
        for (iv in imgs) {
            iv.setOnClickListener(null)
            iv.setOnLongClickListener(null)
            iv.isLongClickable = false
        }
    }

    private fun installAdapterHook(module: XposedInterface, cl: ClassLoader): Boolean {
        return runCatching {
            val adapterCls = Class.forName(EDGE_ADAPTER_CLASS, false, cl)
            customAdapterClass = runCatching { Class.forName(CUSTOM_ADAPTER_CLASS, false, cl) }.getOrNull()
            itemModelClass = runCatching { Class.forName(ITEM_MODEL_CLASS, false, cl) }.getOrNull()

            val baseAdapterCls = adapterCls.superclass
            if (baseAdapterCls != null) {
                val drawFields = baseAdapterCls.declaredFields
                    .filter { Drawable::class.java.isAssignableFrom(it.type) }
                    .onEach { it.isAccessible = true }
                if (drawFields.size >= 2) {
                    adapterBgFields = drawFields[0] to drawFields[1]
                }
                adapterInitBgMethod = baseAdapterCls.declaredMethods.firstOrNull {
                    it.parameterCount == 0 && it.returnType == Void.TYPE
                }?.apply { isAccessible = true }
            }
            adapterNotifyMethod = findMethodInHierarchy(adapterCls, "notifyDataSetChanged")
            adapterGetDataMethod = findMethodInHierarchy(adapterCls, "getData")
            adapterHeaderCountMethod = findMethodInHierarchy(adapterCls, "getHeaderLayoutCount")
            adapterDataField = findFieldInHierarchy(adapterCls, "mData")
            val getItemMethod = findMethodInHierarchy(adapterCls, "getItem", Int::class.javaPrimitiveType!!)

            if (itemModelClass == null) {
                for (m in adapterCls.declaredMethods) {
                    val p = m.parameterTypes
                    if (p.size == 2 && m.returnType == Void.TYPE && p[0].simpleName.contains("ViewHolder")) {
                        if (p[1] != Any::class.java) {
                            itemModelClass = p[1]
                            break
                        }
                    }
                }
            }
            resolveItemEnumField()

            // IMPORTANT: GameCube's SwitchContentView passes its own mutable ArrayList into
            // `new EdgeFunctionsAdapter(list)` and mutates THAT SAME list in-place on updates.
            // Always mutate `rawList` in-place to preserve identity.
            for (ctor in adapterCls.declaredConstructors) {
                if (ctor.parameterCount == 1 && List::class.java.isAssignableFrom(ctor.parameterTypes[0])) {
                    module.hook(ctor)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (synchronized(lock) { providers.isEmpty() }) {
                                return@intercept chain.proceed()
                            }
                            val rawList = chain.getArg(0) as? List<*>
                            val modified = syncOrCopySentinels(module, rawList)
                            val res = if (modified !== rawList) {
                                chain.proceed(arrayOf<Any?>(modified))
                            } else {
                                chain.proceed()
                            }
                            chain.thisObject?.let { synchronized(trackedAdapters) { trackedAdapters.add(it) } }
                            res
                        }
                }
            }

            // Re-sync sentinels right before `notifyDataSetChanged()` so every customization change
            // (reorder/hide/add) or live OriginHooks toggle applies immediately at the exact slot.
            adapterNotifyMethod?.let { notifyM ->
                runCatching {
                    notifyM.isAccessible = true
                    module.hook(notifyM)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val adapter = chain.thisObject
                            if (adapter != null &&
                                adapterCls.isInstance(adapter) &&
                                inSyncNotify.get() != true &&
                                synchronized(lock) { providers.isNotEmpty() }
                            ) {
                                inSyncNotify.set(true)
                                try {
                                    synchronized(trackedAdapters) { trackedAdapters.add(adapter) }
                                    val data = extractAdapterData(adapter)
                                    if (data != null) {
                                        syncSentinelsInPlace(module, data, keepCustomBtnLast = true)
                                    }
                                } finally {
                                    inSyncNotify.set(false)
                                }
                            }
                            chain.proceed()
                        }
                }
            }

            var cur: Class<*>? = adapterCls
            val hookedMethods = HashSet<String>()
            var hookedBind = 0
            while (cur != null && cur != Any::class.java) {
                for (m in cur.declaredMethods) {
                    val p = m.parameterTypes
                    if ((m.name == "setNewData" || m.name == "replaceData" || m.name == "setList") &&
                        p.size == 1 &&
                        Collection::class.java.isAssignableFrom(p[0])
                    ) {
                        val sig = "${cur.name}#${m.name}"
                        if (!hookedMethods.add(sig)) continue
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val adapter = chain.thisObject
                                if (adapter != null &&
                                    adapterCls.isInstance(adapter) &&
                                    synchronized(lock) { providers.isNotEmpty() }
                                ) {
                                    synchronized(trackedAdapters) { trackedAdapters.add(adapter) }
                                    val rawCol = chain.getArg(0) as? Collection<*>
                                    val modified = syncOrCopySentinels(module, rawCol)
                                    if (modified !== rawCol) {
                                        return@intercept chain.proceed(arrayOf<Any?>(modified))
                                    }
                                }
                                chain.proceed()
                            }
                    } else if (m.name == "onBindViewHolder" &&
                        p.size >= 2 &&
                        p[0].simpleName.contains("BaseViewHolder") &&
                        p[1] == Int::class.javaPrimitiveType
                    ) {
                        val sig = "${cur.name}#onBindViewHolder#${p.size}"
                        if (!hookedMethods.add(sig)) continue
                        m.isAccessible = true
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val adapter = chain.thisObject
                                val isEdge = adapter != null && adapterCls.isInstance(adapter)
                                val isCustom = adapter != null && customAdapterClass?.isInstance(adapter) == true
                                if ((isEdge || isCustom) && synchronized(lock) { providers.isNotEmpty() }) {
                                    val holder = chain.getArg(0)
                                    val pos = chain.getArg(1) as? Int ?: -1
                                    val headerCount = adapterHeaderCountMethod?.let { hm ->
                                        runCatching { hm.invoke(adapter) as? Int }.getOrDefault(0)
                                    } ?: 0
                                    val dataPos = pos - headerCount
                                    val item = if (dataPos >= 0 && getItemMethod != null) {
                                        runCatching { getItemMethod.invoke(adapter, dataPos) }.getOrNull()
                                    } else {
                                        null
                                    }
                                    val itemView = extractHolderItemView(holder)
                                    itemView?.context?.let { ensureAppContext(it) }
                                    val matchedProvider = if (item != null) findProviderForSentinel(item) else null

                                    if (isEdge) {
                                        synchronized(trackedAdapters) { trackedAdapters.add(adapter) }
                                        if (matchedProvider != null && itemView != null) {
                                            runCatching { adapterInitBgMethod?.invoke(adapter) }
                                            val bgOn = runCatching {
                                                adapterBgFields?.first?.get(adapter) as? Drawable
                                            }.getOrNull()
                                            val bgOff = runCatching {
                                                adapterBgFields?.second?.get(adapter) as? Drawable
                                            }.getOrNull()
                                            boundViewOwner[itemView] = matchedProvider.id
                                            matchedProvider.bindTile(adapter, itemView, bgOn, bgOff)
                                            return@intercept null
                                        }
                                        if (itemView != null) {
                                            val prevOwner = boundViewOwner.remove(itemView)
                                            if (prevOwner != null) {
                                                val prevProvider = synchronized(lock) { providers[prevOwner] }
                                                if (prevProvider != null) {
                                                    prevProvider.clearTile(itemView)
                                                } else {
                                                    clearDefaultTileListeners(itemView)
                                                }
                                            }
                                        }
                                    } else if (isCustom) {
                                        // Let stock CustomItemAdapter.convert() set up red `-` / blue `+`,
                                        // drag handle on cl_edge_func_root, and dark card background first,
                                        // then replace only the icon drawable and label text for our tiles.
                                        val res = chain.proceed()
                                        if (matchedProvider != null && itemView != null) {
                                            runCatching { bindCustomizeTile(itemView, matchedProvider) }
                                        }
                                        return@intercept res
                                    }
                                }
                                chain.proceed()
                            }
                        hookedBind++
                    }
                }
                cur = cur.superclass
            }

            val customHooked = installCustomizeManagerHook(module, cl)
            module.log(
                Log.INFO,
                TAG,
                "Hooked GameCube EdgeFunctionsAdapter (shared, bindHooks=$hookedBind, customizeHook=$customHooked)",
            )
            true
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "EdgeFunctionsAdapter shared hook failed: ${err.message}")
        }.getOrDefault(false)
    }

    @Suppress("UNCHECKED_CAST")
    private fun installCustomizeManagerHook(module: XposedInterface, cl: ClassLoader): Boolean {
        return runCatching {
            val managerCls = Class.forName(CUSTOM_MANAGER_CLASS, false, cl)
            val listenerCls = Class.forName(CUSTOM_LISTENER_CLASS, false, cl)
            if (!listenerCls.isInterface) return@runCatching false

            val ctxField = managerCls.declaredFields.firstOrNull {
                Context::class.java.isAssignableFrom(it.type)
            }?.apply { isAccessible = true }

            // Unobfuscated signature across OriginOS 5 (`o`), 6, and 7 (`r`):
            // void <method>(List<j> applied, List<j> unapplied, a$g listener)
            val enterMethod = managerCls.declaredMethods.firstOrNull { m ->
                val p = m.parameterTypes
                p.size == 3 &&
                    List::class.java.isAssignableFrom(p[0]) &&
                    List::class.java.isAssignableFrom(p[1]) &&
                    p[2] == listenerCls
            }?.apply { isAccessible = true } ?: return@runCatching false

            module.hook(enterMethod)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (synchronized(lock) { providers.isEmpty() }) {
                        return@intercept chain.proceed()
                    }
                    val origApplied = chain.getArg(0) as? MutableList<Any?>
                    val origUnapplied = chain.getArg(1) as? MutableList<Any?>
                    val origListener = chain.getArg(2)
                    if (origApplied == null || origUnapplied == null || origListener == null) {
                        return@intercept chain.proceed()
                    }

                    chain.thisObject?.let { mgr ->
                        runCatching { ctxField?.get(mgr) as? Context }.getOrNull()?.let { ensureAppContext(it) }
                    }

                    val snapshotProviders = synchronized(lock) { providers.values.toList() }
                    val visibleProviders = snapshotProviders.filter { it.isVisible() }
                    if (visibleProviders.isEmpty()) {
                        return@intercept chain.proceed()
                    }

                    // Work on clean copies so cancelling or screen-rotation NEVER pollutes GameCube's
                    // stock presenter lists with synthetic sentinels.
                    val workingApplied = ArrayList<Any?>(origApplied.size + visibleProviders.size)
                    for (el in origApplied) {
                        if (!isAnyCreatedSentinel(el)) {
                            workingApplied.add(el)
                        }
                    }
                    val workingUnapplied = ArrayList<Any?>(origUnapplied.size + visibleProviders.size)
                    for (el in origUnapplied) {
                        if (!isAnyCreatedSentinel(el)) {
                            workingUnapplied.add(el)
                        }
                    }

                    val stockPool = ArrayList<Any?>(workingApplied.size + workingUnapplied.size).apply {
                        addAll(workingApplied)
                        addAll(workingUnapplied)
                    }
                    avoidEnumCollisionsWithStock(module, stockPool)

                    // Inject visible non-hidden providers at their exact saved slots in applied
                    syncSentinelsInPlace(
                        module = module,
                        list = workingApplied,
                        keepCustomBtnLast = false,
                        referencePool = stockPool,
                    )

                    // Inject visible hidden-in-customize providers into unapplied ("Chưa được thêm vào")
                    for (p in visibleProviders) {
                        if (loadPlacement(p.id).hidden) {
                            val sentinel = ensureSentinelItem(module, p.id, stockPool)
                            if (sentinel != null && workingUnapplied.none { it === sentinel }) {
                                workingUnapplied.add(sentinel)
                            }
                        }
                    }

                    val wrappedListener = Proxy.newProxyInstance(
                        cl,
                        arrayOf(listenerCls),
                    ) { proxy, method, args ->
                        when (method.name) {
                            "equals" -> proxy === args?.firstOrNull()
                            "hashCode" -> System.identityHashCode(proxy)
                            "toString" -> "OriginHooksCustomListenerProxy"
                            "b" -> {
                                // User tapped "Xong" (Done): SwitchCustomManager has already copied
                                // the edited order into `workingApplied` and `workingUnapplied`.
                                runCatching {
                                    savePlacementsFromCustomize(workingApplied, workingUnapplied)
                                    origApplied.clear()
                                    for (el in workingApplied) {
                                        if (!isAnyCreatedSentinel(el)) {
                                            origApplied.add(el)
                                        }
                                    }
                                    origUnapplied.clear()
                                    for (el in workingUnapplied) {
                                        if (!isAnyCreatedSentinel(el)) {
                                            origUnapplied.add(el)
                                        }
                                    }
                                }
                                if (args != null) {
                                    method.invoke(origListener, *args)
                                } else {
                                    method.invoke(origListener)
                                }
                            }
                            else -> {
                                if (args != null) {
                                    method.invoke(origListener, *args)
                                } else {
                                    method.invoke(origListener)
                                }
                            }
                        }
                    }

                    chain.proceed(arrayOf<Any?>(workingApplied, workingUnapplied, wrappedListener))
                }
            true
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "SwitchCustomManager hook failed: ${err.message}")
        }.getOrDefault(false)
    }

    private fun bindCustomizeTile(itemView: View, provider: TileProvider) {
        val ctx = itemView.context ?: return
        val res = ctx.resources
        val pkg = ctx.packageName
        val iconId = res.getIdentifier("iv_edge_func_icon", "id", pkg)
        val nameId = res.getIdentifier("tv_edge_func_name", "id", pkg)

        val iconView = if (iconId != 0) {
            itemView.findViewById<ImageView>(iconId)
        } else {
            findSwitchImageView(itemView)
        }
        val nameTv = if (nameId != 0) {
            itemView.findViewById<TextView>(nameId)
        } else {
            null
        }
        val title = provider.customizeTitle(ctx)
        iconView?.apply {
            visibility = View.VISIBLE
            alpha = 1.0f
            foreground = null
            setImageDrawable(provider.createCustomizeIcon(ctx))
            isEnabled = false
        }
        nameTv?.apply {
            text = title
            visibility = View.VISIBLE
        }
        itemView.contentDescription = title
    }

    private fun findSwitchImageView(root: View): ImageView? {
        if (root is ImageView && root.javaClass.simpleName.contains("SwitchImage", ignoreCase = true)) {
            return root
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                findSwitchImageView(root.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    private fun isAnyCreatedSentinel(item: Any?): Boolean {
        if (item == null) return false
        if (sentinelItems.values.any { it === item }) return true
        return synchronized(allCreatedSentinels) { allCreatedSentinels.any { it === item } }
    }

    private fun findProviderForSentinel(item: Any): TileProvider? {
        for ((id, sentinel) in sentinelItems) {
            if (sentinel === item) {
                return synchronized(lock) { providers[id] }
            }
        }
        return null
    }

    private fun findProviderIdForSentinel(item: Any?): String? {
        if (item == null) return null
        for ((id, sentinel) in sentinelItems) {
            if (sentinel === item) return id
        }
        return null
    }

    private fun resolveItemEnumField() {
        val modelCls = itemModelClass ?: return
        itemEnumField = modelCls.declaredFields.firstOrNull { it.type.isEnum }?.apply {
            isAccessible = true
        }
    }

    private fun extractItemType(item: Any?): Any? {
        if (item == null) return null
        val f = itemEnumField ?: run {
            if (itemModelClass == null) itemModelClass = item.javaClass
            resolveItemEnumField()
            itemEnumField
        } ?: return null
        return runCatching { f.get(item) }.getOrNull()
    }

    private fun extractItemTypeName(item: Any?): String? =
        (extractItemType(item) as? Enum<*>)?.name

    @SuppressLint("PrivateApi")
    private fun ensureAppContext(hint: Context? = null): Context? {
        if (hint != null) {
            val app = hint.applicationContext ?: hint
            appContext = app
            return app
        }
        appContext?.let { return it }
        val resolved = runCatching {
            val atCls = Class.forName("android.app.ActivityThread")
            val currentApp = atCls.getDeclaredMethod("currentApplication").invoke(null) as? Application
            currentApp?.applicationContext ?: currentApp
        }.getOrNull()
        if (resolved != null) {
            appContext = resolved
        }
        return resolved
    }

    private fun loadPlacement(id: String): TilePlacement {
        placementCache[id]?.let { return it }
        val ctx = ensureAppContext() ?: return TilePlacement()
        val loaded = runCatching {
            val prefs = ctx.getSharedPreferences(LAYOUT_PREFS_NAME, Context.MODE_PRIVATE)
            TilePlacement(
                hidden = prefs.getBoolean(PREF_HIDDEN_PREFIX + id, false),
                orderIndex = prefs.getInt(PREF_ORDER_PREFIX + id, -1),
                afterStock = prefs.getString(PREF_AFTER_PREFIX + id, "").orEmpty(),
                beforeStock = prefs.getString(PREF_BEFORE_PREFIX + id, "").orEmpty(),
                rank = prefs.getInt(PREF_RANK_PREFIX + id, 0),
            )
        }.getOrDefault(TilePlacement())
        placementCache[id] = loaded
        return loaded
    }

    private fun savePlacementsFromCustomize(workingApplied: List<*>, workingUnapplied: List<*>) {
        val updates = LinkedHashMap<String, TilePlacement>()

        for (el in workingUnapplied) {
            val id = findProviderIdForSentinel(el) ?: continue
            updates[id] = TilePlacement(
                hidden = true,
                orderIndex = -1,
                afterStock = "",
                beforeStock = "",
                rank = 0,
            )
        }

        for (idx in workingApplied.indices) {
            val el = workingApplied[idx]
            val id = findProviderIdForSentinel(el) ?: continue

            var afterStock = ""
            for (back in idx - 1 downTo 0) {
                val cand = workingApplied[back]
                if (findProviderIdForSentinel(cand) != null) continue
                val name = extractItemTypeName(cand)
                if (!name.isNullOrEmpty()) {
                    afterStock = name
                    break
                }
            }
            var beforeStock = ""
            for (fwd in idx + 1 until workingApplied.size) {
                val cand = workingApplied[fwd]
                if (findProviderIdForSentinel(cand) != null) continue
                val name = extractItemTypeName(cand)
                if (!name.isNullOrEmpty()) {
                    beforeStock = name
                    break
                }
            }
            updates[id] = TilePlacement(
                hidden = false,
                orderIndex = idx,
                afterStock = afterStock,
                beforeStock = beforeStock,
                rank = idx,
            )
        }

        if (updates.isEmpty()) return
        for ((id, pl) in updates) {
            placementCache[id] = pl
        }
        val ctx = ensureAppContext() ?: return
        runCatching {
            val editor = ctx.getSharedPreferences(LAYOUT_PREFS_NAME, Context.MODE_PRIVATE).edit()
            for ((id, pl) in updates) {
                editor.putBoolean(PREF_HIDDEN_PREFIX + id, pl.hidden)
                editor.putInt(PREF_ORDER_PREFIX + id, pl.orderIndex)
                editor.putString(PREF_AFTER_PREFIX + id, pl.afterStock)
                editor.putString(PREF_BEFORE_PREFIX + id, pl.beforeStock)
                editor.putInt(PREF_RANK_PREFIX + id, pl.rank)
            }
            editor.apply()
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun extractAdapterData(adapter: Any): MutableList<Any?>? {
        val fromMethod = adapterGetDataMethod?.let { m ->
            runCatching { m.invoke(adapter) as? MutableList<Any?> }.getOrNull()
        }
        if (fromMethod != null) return fromMethod
        return adapterDataField?.let { f ->
            runCatching { f.get(adapter) as? MutableList<Any?> }.getOrNull()
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun syncOrCopySentinels(module: XposedInterface, source: Collection<*>?): Any? {
        if (source == null) return null
        if (source is MutableList<*>) {
            val mutated = runCatching {
                syncSentinelsInPlace(module, source as MutableList<Any?>, keepCustomBtnLast = true)
                true
            }.getOrDefault(false)
            if (mutated) return source
        }
        val copy = ArrayList<Any?>(source.size + 4).apply { addAll(source) }
        syncSentinelsInPlace(module, copy, keepCustomBtnLast = true)
        return copy
    }

    private fun syncSentinelsInPlace(
        module: XposedInterface,
        list: MutableList<Any?>,
        keepCustomBtnLast: Boolean,
        referencePool: Collection<*> = list,
    ) {
        val snapshotProviders = synchronized(lock) { providers.values.toList() }

        // Strip any existing or retired sentinels in-place so placement always reflects the latest saved order
        val iter = list.iterator()
        while (iter.hasNext()) {
            val el = iter.next()
            if (isAnyCreatedSentinel(el)) {
                iter.remove()
            }
        }

        val activeProviders = snapshotProviders.filter { p ->
            p.isVisible() && !loadPlacement(p.id).hidden
        }
        if (activeProviders.isEmpty()) return

        // Keep GameCube's "Tùy chỉnh" (Customize) tile (`QuickSwitchItemType == null`) at the end
        val customBtnIdx = if (keepCustomBtnLast) {
            list.indexOfFirst { it != null && extractItemType(it) == null }
        } else {
            -1
        }
        val insertCeiling = if (customBtnIdx >= 0) customBtnIdx else list.size

        val stockNames = ArrayList<String?>(insertCeiling)
        for (i in 0 until insertCeiling) {
            stockNames.add(extractItemTypeName(list[i]))
        }

        data class PlannedInsert(val slot: Int, val sortRank: Int, val sentinel: Any)
        val planned = ArrayList<PlannedInsert>(activeProviders.size)

        activeProviders.forEachIndexed { regIdx, provider ->
            val sentinel = ensureSentinelItem(module, provider.id, referencePool) ?: return@forEachIndexed
            val pl = loadPlacement(provider.id)
            val slot = when {
                pl.orderIndex < 0 -> insertCeiling
                pl.afterStock.isEmpty() -> 0
                pl.beforeStock.isNotEmpty() && stockNames.indexOf(pl.beforeStock) >= 0 ->
                    stockNames.indexOf(pl.beforeStock)
                stockNames.indexOf(pl.afterStock) >= 0 ->
                    (stockNames.indexOf(pl.afterStock) + 1).coerceAtMost(insertCeiling)
                else -> pl.orderIndex.coerceIn(0, insertCeiling)
            }
            val sortRank = if (pl.orderIndex >= 0) pl.rank else 10000 + regIdx
            planned.add(PlannedInsert(slot = slot, sortRank = sortRank, sentinel = sentinel))
        }

        planned.sortWith(compareBy<PlannedInsert> { it.slot }.thenBy { it.sortRank })
        var inserted = 0
        for (entry in planned) {
            val pos = (entry.slot + inserted).coerceIn(0, list.size)
            list.add(pos, entry.sentinel)
            inserted++
        }
    }

    /**
     * Ensures none of our existing sentinels share a `QuickSwitchItemType` enum with any stock
     * item in `applied ∪ unapplied` (important on Global ROMs where oversea app enums may exist
     * inside the unapplied pool, since `j.equals()` compares enum values).
     */
    private fun avoidEnumCollisionsWithStock(module: XposedInterface, stockPool: Collection<*>) {
        val stockEnums = HashSet<Any>()
        for (el in stockPool) {
            extractItemType(el)?.let { stockEnums.add(it) }
        }
        if (stockEnums.isEmpty()) return
        val collidingIds = ArrayList<String>()
        for ((id, sentinel) in sentinelItems) {
            val enumVal = extractItemType(sentinel)
            if (enumVal != null && enumVal in stockEnums) {
                collidingIds.add(id)
            }
        }
        for (id in collidingIds) {
            sentinelItems.remove(id)
            ensureSentinelItem(module, id, stockPool)
        }
    }

    private fun ensureSentinelItem(
        module: XposedInterface,
        id: String,
        existingItems: Collection<*>,
    ): Any? {
        sentinelItems[id]?.let { return it }
        val modelCls = itemModelClass ?: return null
        return synchronized(lock) {
            sentinelItems[id]?.let { return@synchronized it }
            runCatching {
                val ctor = modelCls.declaredConstructors.firstOrNull {
                    it.parameterCount == 1 && it.parameterTypes[0].isEnum
                } ?: return@runCatching null
                ctor.isAccessible = true
                val enumCls = ctor.parameterTypes[0]
                val constants = enumCls.enumConstants ?: return@runCatching null
                val usedEnums = HashSet<Any>()
                val enumField = itemEnumField ?: modelCls.declaredFields.firstOrNull { it.type == enumCls }?.apply {
                    isAccessible = true
                    itemEnumField = this
                }
                if (enumField != null) {
                    for (it in existingItems) {
                        if (it != null && modelCls.isInstance(it)) {
                            runCatching { enumField.get(it) }.getOrNull()?.let { usedEnums.add(it) }
                        }
                    }
                    for (s in sentinelItems.values) {
                        if (modelCls.isInstance(s)) {
                            runCatching { enumField.get(s) }.getOrNull()?.let { usedEnums.add(it) }
                        }
                    }
                }
                val chosenEnum = constants.lastOrNull { it !in usedEnums }
                    ?: constants.firstOrNull { it !in usedEnums }
                    ?: constants.lastOrNull()
                    ?: return@runCatching null
                val instance = ctor.newInstance(chosenEnum)
                val sample = existingItems.firstOrNull {
                    it != null && modelCls.isInstance(it) && extractItemType(it) != null
                } ?: existingItems.firstOrNull { it != null && modelCls.isInstance(it) }
                if (sample != null) {
                    for (f in modelCls.declaredFields) {
                        if (f.type == Int::class.javaPrimitiveType) {
                            runCatching {
                                f.isAccessible = true
                                val sampleVal = f.getInt(sample)
                                if (sampleVal > 0 && f.getInt(instance) <= 0) {
                                    f.setInt(instance, sampleVal)
                                }
                            }
                        } else if (Drawable::class.java.isAssignableFrom(f.type)) {
                            runCatching {
                                f.isAccessible = true
                                if (f.get(instance) == null) {
                                    f.get(sample)?.let { f.set(instance, it) }
                                }
                            }
                        }
                    }
                }
                sentinelItems[id] = instance
                synchronized(allCreatedSentinels) { allCreatedSentinels.add(instance) }
                instance
            }.onFailure { err ->
                module.log(Log.WARN, TAG, "Failed to construct GameTools sentinel ($id): ${err.message}")
            }.getOrNull()
        }
    }

    private fun extractHolderItemView(holder: Any?): View? {
        if (holder == null) return null
        val f = holderItemViewField ?: findFieldInHierarchy(holder.javaClass, "itemView")?.also {
            holderItemViewField = it
        } ?: return null
        return runCatching { f.get(holder) as? View }.getOrNull()
    }

    private fun findFieldInHierarchy(cls: Class<*>, name: String): Field? {
        var cur: Class<*>? = cls
        while (cur != null) {
            val f = runCatching { cur.getDeclaredField(name).apply { isAccessible = true } }.getOrNull()
            if (f != null) return f
            cur = cur.superclass
        }
        return null
    }

    private fun findMethodInHierarchy(cls: Class<*>, name: String, vararg params: Class<*>): Method? {
        var cur: Class<*>? = cls
        while (cur != null) {
            val m = runCatching { cur.getDeclaredMethod(name, *params).apply { isAccessible = true } }.getOrNull()
            if (m != null) return m
            cur = cur.superclass
        }
        return null
    }
}
