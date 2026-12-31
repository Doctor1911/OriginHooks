package com.originhooks.app.xposed.handlers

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
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap

/**
 * Shared coordinator for injecting custom native tiles into GameCube's Game Tools grid
 * (`EdgeFunctionsAdapter`). Ensures multiple OriginHooks features (e.g. ROG Info & Extinguish)
 * share a single adapter hook and receive distinct unused enum sentinel items without colliding.
 */
object GameCubeSidebarInjector {
    private const val TAG = "OriginHooks/GcSidebar"

    interface TileProvider {
        val id: String
        fun isVisible(): Boolean
        fun bindTile(adapter: Any, itemView: View, bgOn: Drawable?, bgOff: Drawable?)
        fun clearTile(itemView: View)
    }

    private val lock = Any()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val providers = LinkedHashMap<String, TileProvider>()
    private val sentinelItems = ConcurrentHashMap<String, Any>()
    private val boundViewOwner = Collections.synchronizedMap(WeakHashMap<View, String>())
    private val trackedAdapters = Collections.newSetFromMap(WeakHashMap<Any, Boolean>())
    private val inSyncNotify = ThreadLocal<Boolean>()

    @Volatile private var hookedClassLoader: ClassLoader? = null
    @Volatile private var itemModelClass: Class<*>? = null
    @Volatile private var adapterBgFields: Pair<Field, Field>? = null
    @Volatile private var adapterInitBgMethod: Method? = null
    @Volatile private var adapterNotifyMethod: Method? = null
    @Volatile private var adapterGetDataMethod: Method? = null
    @Volatile private var adapterDataField: Field? = null
    @Volatile private var holderItemViewField: Field? = null

    fun register(module: XposedInterface, cl: ClassLoader, provider: TileProvider) {
        synchronized(lock) {
            providers[provider.id] = provider
            if (hookedClassLoader !== cl) {
                sentinelItems.clear()
                boundViewOwner.clear()
                synchronized(trackedAdapters) { trackedAdapters.clear() }
                itemModelClass = null
                adapterBgFields = null
                adapterInitBgMethod = null
                adapterNotifyMethod = null
                adapterGetDataMethod = null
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
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runCleanup.run()
        } else {
            mainHandler.post(runCleanup)
        }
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
            iv.setOnLongClickListener(null)
            iv.isLongClickable = false
        }
    }

    private fun installAdapterHook(module: XposedInterface, cl: ClassLoader): Boolean {
        return runCatching {
            val adapterCls = Class.forName(
                "com.vivo.gameassistant.homegui.sideslide.controlcenter.switches.view.EdgeFunctionsAdapter",
                false,
                cl,
            )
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
            adapterDataField = findFieldInHierarchy(adapterCls, "mData")
            val getItemMethod = findMethodInHierarchy(adapterCls, "getItem", Int::class.javaPrimitiveType!!)

            for (m in adapterCls.declaredMethods) {
                val p = m.parameterTypes
                if (p.size == 2 && m.returnType == Void.TYPE && p[0].simpleName.contains("ViewHolder")) {
                    if (p[1] != Any::class.java) {
                        itemModelClass = p[1]
                        break
                    }
                }
            }

            // IMPORTANT: GameCube's SwitchContentView (`wa.b`) passes its own mutable ArrayList
            // (`f37027d`) into `new EdgeFunctionsAdapter(list)` and later mutates THAT SAME list
            // in-place when the user customizes/hides tools in "Tùy chỉnh" (`clear()` + `addAll()`
            // + `notifyDataSetChanged()`). Replacing `rawList` with a copy detaches the adapter's
            // `mData` from `SwitchContentView`, causing hidden items (e.g. Voice Changer) to remain
            // stuck in the Game Tools panel! Always mutate `rawList` in-place to preserve identity.
            for (ctor in adapterCls.declaredConstructors) {
                if (ctor.parameterCount == 1 && List::class.java.isAssignableFrom(ctor.parameterTypes[0])) {
                    module.hook(ctor)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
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

            // Re-sync sentinels right before `notifyDataSetChanged()` so when `SwitchContentView`
            // clears & rebuilds its shared `f37027d` list after "Tùy chỉnh" (or when user toggles
            // ROG Info / Extinguish live in OriginHooks), our tiles stay appended cleanly while
            // every customization change (hide/add/reorder) takes effect immediately!
            adapterNotifyMethod?.let { notifyM ->
                runCatching {
                    notifyM.isAccessible = true
                    module.hook(notifyM)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val adapter = chain.thisObject
                            if (adapter != null && adapterCls.isInstance(adapter) && inSyncNotify.get() != true) {
                                inSyncNotify.set(true)
                                try {
                                    synchronized(trackedAdapters) { trackedAdapters.add(adapter) }
                                    val data = extractAdapterData(adapter)
                                    if (data != null) {
                                        syncSentinelsInPlace(module, data)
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
                                if (adapter != null && adapterCls.isInstance(adapter)) {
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
                                if (adapter != null && adapterCls.isInstance(adapter)) {
                                    synchronized(trackedAdapters) { trackedAdapters.add(adapter) }
                                    val holder = chain.getArg(0)
                                    val pos = chain.getArg(1) as? Int ?: -1
                                    val item = if (pos >= 0 && getItemMethod != null) {
                                        runCatching { getItemMethod.invoke(adapter, pos) }.getOrNull()
                                    } else {
                                        null
                                    }
                                    val itemView = extractHolderItemView(holder)
                                    val matchedProvider = if (item != null) findProviderForSentinel(item) else null
                                    if (matchedProvider != null && itemView != null) {
                                        runCatching { adapterInitBgMethod?.invoke(adapter) }
                                        val bgOn = runCatching { adapterBgFields?.first?.get(adapter) as? Drawable }.getOrNull()
                                        val bgOff = runCatching { adapterBgFields?.second?.get(adapter) as? Drawable }.getOrNull()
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
                                }
                                chain.proceed()
                            }
                        hookedBind++
                    }
                }
                cur = cur.superclass
            }

            module.log(Log.INFO, TAG, "Hooked GameCube EdgeFunctionsAdapter (shared, bindHooks=$hookedBind)")
            true
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "EdgeFunctionsAdapter shared hook failed: ${err.message}")
        }.getOrDefault(false)
    }

    private fun findProviderForSentinel(item: Any): TileProvider? {
        for ((id, sentinel) in sentinelItems) {
            if (sentinel === item) {
                return synchronized(lock) { providers[id] }
            }
        }
        return null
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
                syncSentinelsInPlace(module, source as MutableList<Any?>)
                true
            }.getOrDefault(false)
            if (mutated) return source
        }
        return injectSentinelsIntoCopy(module, source)
    }

    private fun syncSentinelsInPlace(module: XposedInterface, list: MutableList<Any?>) {
        val snapshotProviders = synchronized(lock) { providers.values.toList() }
        val allSentinels = sentinelItems.values.toList()
        val desiredSentinels = ArrayList<Any>(snapshotProviders.size)
        for (p in snapshotProviders) {
            if (p.isVisible()) {
                ensureSentinelItem(module, p.id, list)?.let { desiredSentinels.add(it) }
            }
        }
        // Remove any hidden or stale sentinels in-place (preserving exact list identity)
        val iter = list.iterator()
        while (iter.hasNext()) {
            val el = iter.next()
            val isHiddenSentinel = el != null &&
                allSentinels.any { it === el } &&
                desiredSentinels.none { it === el }
            if (isHiddenSentinel) {
                iter.remove()
            }
        }
        // Append any missing desired sentinels to the end (after "Tùy chỉnh")
        for (s in desiredSentinels) {
            if (list.none { it === s }) {
                list.add(s)
            }
        }
    }

    private fun injectSentinelsIntoCopy(module: XposedInterface, source: Collection<*>?): Any? {
        if (source == null) return null
        val snapshotProviders = synchronized(lock) { providers.values.toList() }
        if (snapshotProviders.isEmpty()) return source

        val allSentinels = sentinelItems.values.toSet()
        val desiredSentinels = ArrayList<Any>(snapshotProviders.size)
        for (p in snapshotProviders) {
            if (p.isVisible()) {
                ensureSentinelItem(module, p.id, source)?.let { desiredSentinels.add(it) }
            }
        }

        // Remove any currently hidden sentinels, then append any missing desired sentinels
        val out = ArrayList<Any?>(source.size + desiredSentinels.size)
        var changed = false
        for (el in source) {
            val isHiddenSentinel = el != null &&
                allSentinels.any { it === el } &&
                desiredSentinels.none { it === el }
            if (isHiddenSentinel) {
                changed = true
            } else {
                out.add(el)
            }
        }
        for (s in desiredSentinels) {
            if (out.none { it === s }) {
                out.add(s)
                changed = true
            }
        }
        return if (changed) out else source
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
                val enumField = modelCls.declaredFields.firstOrNull { it.type == enumCls }?.apply {
                    isAccessible = true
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
                val sample = existingItems.firstOrNull { it != null && modelCls.isInstance(it) }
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
                        }
                    }
                }
                sentinelItems[id] = instance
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
