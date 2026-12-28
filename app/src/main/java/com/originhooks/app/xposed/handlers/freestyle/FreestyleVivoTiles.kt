package com.originhooks.app.xposed.handlers.freestyle

import android.content.Context
import android.graphics.drawable.Drawable
import android.view.ViewGroup
import java.lang.reflect.Proxy
import java.util.concurrent.ConcurrentHashMap

/**
 * Reflection bridge to Vivo's `VivoTileQueryHelper` inside `SystemUIPlugin` to retrieve
 * native Quick Settings tile icons, labels, and available system tile specs for the
 * Freestyle Control Center gallery.
 */
internal class FreestyleVivoTiles(
    private val panel: ViewGroup,
    private val onUpdate: () -> Unit,
) {
    val icons = ConcurrentHashMap<String, Drawable>()
    val labels = ConcurrentHashMap<String, String>()
    val available: MutableSet<String> = java.util.Collections.synchronizedSet(LinkedHashSet())

    @Volatile
    var systemDone: Boolean = false
        private set

    private var helper: Any? = null
    private var ownsHelper = false
    private var listenerProxy: Any? = null
    private var started = false

    fun start() {
        if (started) return
        started = true
        runCatching {
            val cl = panel.javaClass.classLoader ?: return
            val helperCls = loadFirst(
                cl,
                "com.vivo.systemuiplugin.android.systemui.qs.customize.VivoTileQueryHelper",
                "com.vivo.systemui.qs.customize.VivoTileQueryHelper",
            ) ?: return
            val depCls = loadFirst(
                cl,
                "com.vivo.systemuiplugin.LocalDependency",
                "com.vivo.systemui.LocalDependency",
            )
            val depGet = depCls?.methods?.firstOrNull {
                it.name == "get" && it.parameterTypes.size == 1 && it.parameterTypes[0] == Class::class.java
            }

            var instance = runCatching { depGet?.invoke(null, helperCls) }.getOrNull()
            var createdLocally = false
            if (instance == null) {
                val hostMgrCls = loadFirst(
                    cl,
                    "com.vivo.systemuiplugin.android.systemui.qs.VivoQsHostManagerInterface",
                    "com.vivo.systemuiplugin.systemui.qs.controllers.VivoQsHostManagerInterface",
                    "com.vivo.systemui.qs.VivoQsHostManagerInterface",
                )
                val hostMgr = if (hostMgrCls != null) {
                    runCatching { depGet?.invoke(null, hostMgrCls) }.getOrNull()
                } else {
                    null
                }
                instance = createHelper(helperCls, panel.context, hostMgr) ?: return
                createdLocally = true
            }

            val host = readField(panel, "mHost") ?: resolveFallbackHost(cl) ?: return
            val listenerCls = runCatching {
                Class.forName("${helperCls.name}\$TileStateListener", false, cl)
            }.getOrNull() ?: return

            var proxyRef: Any? = null
            val proxy = Proxy.newProxyInstance(cl, arrayOf(listenerCls)) { _, method, args ->
                when (method.name) {
                    "toString" -> "OriginHooksFreestyleGalleryListener"
                    "hashCode" -> System.identityHashCode(proxyRef)
                    "equals" -> args?.firstOrNull() === proxyRef
                    "onTilesChanged" -> {
                        val list = args?.firstOrNull() as? List<*>
                        if (list != null) handleTiles(panel.context, list)
                        null
                    }
                    "updateItem" -> {
                        val spec = args?.getOrNull(0) as? String
                        val state = args?.getOrNull(1)
                        if (spec != null && state != null) {
                            readState(panel.context, spec, state)
                            onUpdate()
                        }
                        null
                    }
                    else -> null
                }
            }
            proxyRef = proxy

            val registerMethod = helperCls.methods.firstOrNull {
                (it.name == "addListener" || it.name == "setListener") && it.parameterTypes.size == 1
            }
            registerMethod?.invoke(instance, proxy)
            helper = instance
            ownsHelper = createdLocally
            listenerProxy = proxy

            val queryMethod = helperCls.methods.firstOrNull {
                it.name == "queryTiles" && it.parameterTypes.size == 1
            } ?: return
            queryMethod.invoke(instance, host)
        }
    }

    fun stop() {
        val h = helper ?: return
        val listener = listenerProxy
        val owned = ownsHelper
        helper = null
        ownsHelper = false
        listenerProxy = null
        runCatching {
            if (listener != null) {
                val removed = h.javaClass.methods.firstOrNull {
                    it.name == "removeListener" && it.parameterTypes.size == 1
                }?.let { m ->
                    m.invoke(h, listener)
                    true
                } ?: false
                if (!removed && owned) {
                    h.javaClass.methods.firstOrNull {
                        it.name == "setListener" && it.parameterTypes.size == 1
                    }?.invoke(h, null)
                }
            }
            if (owned) {
                h.javaClass.methods.firstOrNull {
                    it.name == "removeAllTileCallbacksAndClearTiles" && it.parameterTypes.isEmpty()
                }?.invoke(h)
            }
        }
    }

    private fun loadFirst(cl: ClassLoader, vararg names: String): Class<*>? {
        for (n in names) {
            val cls = runCatching { Class.forName(n, false, cl) }.getOrNull()
            if (cls != null) return cls
        }
        return null
    }

    private fun resolveFallbackHost(cl: ClassLoader): Any? {
        var c: Class<*>? = panel.javaClass
        while (c != null && c != Any::class.java) {
            for (f in runCatching { c.declaredFields }.getOrNull().orEmpty()) {
                if (f.name.contains("Host", ignoreCase = true)) {
                    val v = runCatching {
                        f.isAccessible = true
                        f.get(panel)
                    }.getOrNull()
                    if (v != null) return v
                }
            }
            c = c.superclass
        }
        val depCls = loadFirst(cl, "com.vivo.systemuiplugin.LocalDependency", "com.vivo.systemui.LocalDependency")
            ?: return null
        val hostIface = loadFirst(
            cl,
            "com.vivo.systemuiplugin.systemui.qs.controllers.VivoQsHostManagerInterface",
            "com.vivo.systemuiplugin.android.systemui.qs.VivoQsHostManagerInterface",
        ) ?: return null
        return runCatching {
            depCls.methods.firstOrNull {
                it.name == "get" && it.parameterTypes.size == 1 && it.parameterTypes[0] == Class::class.java
            }?.invoke(null, hostIface)
        }.getOrNull()
    }

    private fun createHelper(helperCls: Class<*>, ctx: Context, hostMgr: Any?): Any? {
        for (ctor in helperCls.constructors) {
            val types = ctor.parameterTypes
            runCatching {
                when (types.size) {
                    2 -> if (types[0].isAssignableFrom(ctx.javaClass)) {
                        return ctor.newInstance(ctx, hostMgr)
                    }
                    1 -> if (types[0].isAssignableFrom(ctx.javaClass)) {
                        return ctor.newInstance(ctx)
                    }
                    3 -> if (types[0].isAssignableFrom(ctx.javaClass)) {
                        return ctor.newInstance(ctx, hostMgr, null)
                    }
                }
            }
        }
        return null
    }

    private fun handleTiles(ctx: Context, tileInfos: List<*>) {
        for (info in tileInfos) {
            if (info == null) continue
            val spec = readField(info, "spec") as? String ?: continue
            val isSystem = readField(info, "isSystem") as? Boolean ?: false
            if (isSystem) {
                available.add(spec)
            }
            val state = readField(info, "state") ?: continue
            readState(ctx, spec, state)
        }
        if (!systemDone) {
            val finished = runCatching {
                helper?.javaClass?.getMethod("isSystemTileFinished")?.invoke(helper) as? Boolean
            }.getOrNull()
            systemDone = finished ?: true
        }
        onUpdate()
    }

    private fun readState(ctx: Context, spec: String, state: Any) {
        val label = (readField(state, "label") as? CharSequence)?.toString()?.takeIf { it.isNotBlank() }
        if (label != null) {
            labels[spec] = label
        }
        val iconObj = readField(state, "icon") ?: runCatching {
            val supplier = readField(state, "iconSupplier")
            supplier?.javaClass?.getMethod("get")?.invoke(supplier)
        }.getOrNull()
        val drawable = iconObj?.let { extractIconDrawable(ctx, it) }
        if (drawable != null) {
            icons[spec] = drawable
        }
    }

    private fun extractIconDrawable(ctx: Context, iconObj: Any): Drawable? = runCatching {
        val getDrawable = iconObj.javaClass.methods.firstOrNull {
            it.name == "getDrawable" && it.parameterTypes.size == 1 &&
                it.parameterTypes[0].isAssignableFrom(Context::class.java)
        }
        val d = getDrawable?.invoke(iconObj, ctx) as? Drawable
        d?.constantState?.newDrawable()?.mutate() ?: d?.mutate()
    }.getOrNull()

    private fun readField(obj: Any, name: String): Any? {
        var c: Class<*>? = obj.javaClass
        while (c != null && c != Any::class.java) {
            val f = runCatching { c.getDeclaredField(name) }.getOrNull()
            if (f != null) {
                return runCatching {
                    f.isAccessible = true
                    f.get(obj)
                }.getOrNull()
            }
            c = c.superclass
        }
        return null
    }
}
